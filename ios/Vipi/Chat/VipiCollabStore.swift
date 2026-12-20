import Foundation
import VipiCore

/// Ownership: Encrypted local vault persistence and fail-closed trust gating for unified
/// `VipiCollab` CRDT objects (`kind = "collab-object"` keyed `"<scope_conv>/<obj_id>"`).
/// Threading: Core operations execute synchronously inside `MessageVault` transactions;
/// `ChatSession` / `GroupsSession` convenience accessors run on `@MainActor`.
/// Security: Strictly fail-closed on unaccepted Message Requests (`!isTrusted`), blocked peers,
/// and pending identity-change reviews; atomically purged on conversation/group/account deletion.
enum VipiCollabStore {
    static let objectKind = "collab-object"
    static let largeVoteKind = "collab-large-votes"
    static let maxPollOrRsvpActors = GroupsV2Policy.maxPollOrRsvpActors
    static let maxTabSplitParticipants = GroupsV2Policy.maxTabSplitParticipants
    static let maxObjectsPerConversation = 100
    static let maxSerializedBytes = VipiCollabPayload.maxSerializedBytes

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    private struct ApprovedGroupMembershipProbe: Decodable {
        struct Member: Decodable {
            let user_id: UUID
        }
        let members: [Member]
    }

    static func canReadScopeInTransaction(_ vault: MessageVault, ref: ConversationRef) throws -> Bool {
        if case .direct(let peer) = ref {
            let peerKey = peer.uuidString.lowercased()
            return try vault.get("blocked", peerKey) == nil
                && !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
                && MessageRequests.isTrustedInTransaction(vault, peer: peer)
        }
        return true
    }

    static func canReadScope(_ vault: MessageVault, ref: ConversationRef) -> Bool {
        (try? vault.readTransaction { try canReadScopeInTransaction(vault, ref: ref) }) ?? false
    }

    static func isApprovedGroupMemberInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        memberID: UUID
    ) throws -> Bool {
        let groupKey = groupID.uuidString.lowercased()
        if let activeBytes = try vault.get("group-active", "ids") {
            guard let activeIDs = try? decoder.decode([UUID].self, from: activeBytes),
                activeIDs.contains(groupID)
            else { return false }
        }
        guard try vault.get("group-membership-conflict", groupKey) == nil,
            let bytes = try vault.get("group-approved", groupKey),
            let roster = try? decoder.decode(ApprovedGroupMembershipProbe.self, from: bytes)
        else { return false }
        return roster.members.contains { $0.user_id == memberID }
            && roster.members.contains { $0.user_id == vault.account }
    }

    static func recordKey(scopeKey: String, objectID: String) -> String {
        "\(scopeKey)/\(objectID.lowercased())"
    }

    static func recordKey(ref: ConversationRef, objectID: String) -> String {
        recordKey(scopeKey: ref.storageKey, objectID: objectID)
    }

    // MARK: - Incoming & Outgoing Merge (Inside Transaction)

    @discardableResult
    static func applyIncomingInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        payload rawPayload: VipiCollabPayload,
        sender: UUID,
        now: Int64
    ) throws -> VipiCollabObject? {
        guard let payload = rawPayload.validated() else { return nil }
        let senderKey = sender.uuidString.lowercased()

        switch ref {
        case .direct(let peer):
            let peerKey = peer.uuidString.lowercased()
            guard try vault.get("blocked", peerKey) == nil,
                !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
            else { return nil }
            if sender != vault.account {
                guard try MessageRequests.isTrustedInTransaction(vault, peer: peer) else {
                    return nil
                }
            }
        case .group:
            guard try vault.get("blocked", senderKey) == nil,
                !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: senderKey))
            else { return nil }
        }

        let merged = try mergeAndSaveInTransaction(
            vault,
            scopeKey: ref.storageKey,
            payload: payload,
            authenticatedSenderID: senderKey,
            now: now
        )

        // Mirror settlement patches across linked group <-> direct scopes when both exist locally.
        if merged != nil, payload.kind == .tabSplit {
            try mirrorLinkedTabSplitInTransaction(
                vault,
                sourceRef: ref,
                payload: payload,
                authenticatedSenderID: senderKey,
                now: now
            )
        }
        return merged
    }

    @discardableResult
    static func applyOutgoingInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        payload rawPayload: VipiCollabPayload,
        now: Int64
    ) throws -> VipiCollabObject? {
        guard let payload = rawPayload.validated() else { return nil }
        let selfKey = vault.account.uuidString.lowercased()
        let merged = try mergeAndSaveInTransaction(
            vault,
            scopeKey: ref.storageKey,
            payload: payload,
            authenticatedSenderID: selfKey,
            now: now
        )
        if merged != nil, payload.kind == .tabSplit {
            try mirrorLinkedTabSplitInTransaction(
                vault,
                sourceRef: ref,
                payload: payload,
                authenticatedSenderID: selfKey,
                now: now
            )
        }
        return merged
    }

    private static func mergeAndSaveInTransaction(
        _ vault: MessageVault,
        scopeKey: String,
        payload: VipiCollabPayload,
        authenticatedSenderID: String,
        now: Int64
    ) throws -> VipiCollabObject? {
        if payload.kind == .tabSplit {
            let shareItemCount = payload.items.filter {
                $0.key.hasPrefix("share:") || $0.value.data["participant_id"] != nil
            }.count
            let effectiveShareCount =
                shareItemCount > 0
                ? shareItemCount
                : (payload.fields["shares_minor"]?.v.objectValue?.count ?? 0)
            if effectiveShareCount > maxTabSplitParticipants {
                return nil
            }
        }
        let key = recordKey(scopeKey: scopeKey, objectID: payload.id)
        let existing = try vault.get(objectKind, key).flatMap {
            try? decoder.decode(VipiCollabObject.self, from: $0)
        }
        if existing == nil {
            let existingForScope = try vault.pageIDs(
                objectKind, prefix: scopeKey + "/", before: nil, limit: Self.maxObjectsPerConversation)
            if existingForScope.count >= Self.maxObjectsPerConversation {
                return nil
            }
        }
        guard
            let merged = VipiCollabReducer.merge(
                local: existing,
                incoming: payload,
                authenticatedSenderID: authenticatedSenderID,
                nowMs: now
            )
        else { return existing }
        let encoded = try encoder.encode(merged)
        guard encoded.count <= Self.maxSerializedBytes else { return existing }
        try vault.put(objectKind, key, encoded)
        return merged
    }

    private static func mirrorLinkedTabSplitInTransaction(
        _ vault: MessageVault,
        sourceRef: ConversationRef,
        payload: VipiCollabPayload,
        authenticatedSenderID: String,
        now: Int64
    ) throws {
        switch sourceRef {
        case .direct:
            if let groupIDRaw = payload.fields["group_id"]?.v.stringValue,
                let groupUUID = UUID(uuidString: groupIDRaw),
                let senderUUID = UUID(uuidString: authenticatedSenderID),
                try isApprovedGroupMemberInTransaction(vault, groupID: groupUUID, memberID: senderUUID)
            {
                let groupScope = ConversationRef.group(groupUUID).storageKey
                let groupObjKey = recordKey(scopeKey: groupScope, objectID: payload.id)
                if try vault.get(objectKind, groupObjKey) != nil {
                    _ = try mergeAndSaveInTransaction(
                        vault,
                        scopeKey: groupScope,
                        payload: payload,
                        authenticatedSenderID: authenticatedSenderID,
                        now: now
                    )
                }
            }
        case .group:
            // If any trusted direct scope already tracks this split ID, keep it synchronized.
            let suffix = "/" + payload.id.lowercased()
            for existingKey in try vault.ids(objectKind)
            where existingKey.hasPrefix("direct:") && existingKey.hasSuffix(suffix) {
                let scopeKey = String(existingKey.dropLast(suffix.count))
                let peerRaw = String(scopeKey.dropFirst("direct:".count))
                guard let peerUUID = UUID(uuidString: peerRaw),
                    try canReadScopeInTransaction(vault, ref: .direct(peerUUID))
                else { continue }
                _ = try mergeAndSaveInTransaction(
                    vault,
                    scopeKey: scopeKey,
                    payload: payload,
                    authenticatedSenderID: authenticatedSenderID,
                    now: now
                )
            }
        }
    }

    // MARK: - Read Queries

    static func loadInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        objectID: String
    ) throws -> VipiCollabObject? {
        guard try canReadScopeInTransaction(vault, ref: ref) else { return nil }
        let key = recordKey(ref: ref, objectID: objectID)
        return try vault.get(objectKind, key).flatMap {
            try? decoder.decode(VipiCollabObject.self, from: $0)
        }
    }

    static func load(_ vault: MessageVault, ref: ConversationRef, objectID: String) -> VipiCollabObject? {
        try? vault.readTransaction {
            try loadInTransaction(vault, ref: ref, objectID: objectID)
        }
    }

    /// Resolves a split object from its primary scope, falling back to its linked group scope ONLY
    /// after `primaryRef` passes its own direct trust/block/identity-change check.
    static func loadTabSplit(
        _ vault: MessageVault,
        primaryRef: ConversationRef,
        groupID: UUID?,
        splitID: String
    ) -> VipiCollabObject? {
        try? vault.readTransaction {
            guard try canReadScopeInTransaction(vault, ref: primaryRef) else {
                return nil
            }
            if let directObj = try loadInTransaction(vault, ref: primaryRef, objectID: splitID) {
                return directObj
            }
            if let groupID {
                switch primaryRef {
                case .direct(let peer):
                    guard try isApprovedGroupMemberInTransaction(vault, groupID: groupID, memberID: peer) else {
                        return nil
                    }
                case .group(let existingGroup):
                    guard existingGroup == groupID else { return nil }
                }
                let groupKey = recordKey(ref: .group(groupID), objectID: splitID)
                return try vault.get(objectKind, groupKey).flatMap {
                    try? decoder.decode(VipiCollabObject.self, from: $0)
                }
            }
            return nil
        }
    }

    static func listInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        kind: VipiCollabKind? = nil
    ) throws -> [VipiCollabObject] {
        guard try canReadScopeInTransaction(vault, ref: ref) else { return [] }
        let prefix = ref.storageKey + "/"
        var results: [VipiCollabObject] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(objectKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                guard let raw = try vault.get(objectKind, key),
                    let decoded = try? decoder.decode(VipiCollabObject.self, from: raw)
                else { continue }
                if let kind, decoded.kind != kind { continue }
                results.append(decoded)
            }
            if page.count < 100 { break }
            before = page.last
        }
        return results.sorted { ($0.updatedAtMs, $0.id) > ($1.updatedAtMs, $1.id) }
    }

    static func list(
        _ vault: MessageVault,
        ref: ConversationRef,
        kind: VipiCollabKind? = nil
    ) -> [VipiCollabObject] {
        (try? vault.readTransaction { try listInTransaction(vault, ref: ref, kind: kind) }) ?? []
    }

    // MARK: - Atomic Cleanup

    static func purgeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws {
        try purgePrefixInTransaction(vault, prefix: ConversationRef.direct(peer).storageKey + "/")
    }

    static func purgeGroupInTransaction(_ vault: MessageVault, group: UUID) throws {
        try purgePrefixInTransaction(vault, prefix: ConversationRef.group(group).storageKey + "/")
        try purgeLargeVotesPrefixInTransaction(vault, prefix: ConversationRef.group(group).storageKey + "/")
    }

    /// Records a poll/RSVP actor vote inside `MessageVault`, supporting up to
    /// `GroupsV2Policy.maxPollOrRsvpActors` (`500`) distinct voters in Groups v2 rooms.
    @discardableResult
    static func recordLargeGroupVoteInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        objectID: String,
        actorID: UUID,
        choice: String,
        nowMs: Int64
    ) throws -> [String: String] {
        guard !choice.isEmpty, choice.utf8.count <= 64 else { return [:] }
        let key = recordKey(ref: ref, objectID: objectID)
        struct VoteEntry: Codable {
            var choice: String
            var updatedAtMs: Int64
        }
        var votes =
            try vault.get(largeVoteKind, key).flatMap {
                try? decoder.decode([String: VoteEntry].self, from: $0)
            } ?? [:]
        let actorKey = actorID.uuidString.lowercased()
        if votes[actorKey] == nil, votes.count >= maxPollOrRsvpActors {
            return votes.mapValues(\.choice)
        }
        if let existing = votes[actorKey], existing.updatedAtMs > nowMs {
            return votes.mapValues(\.choice)
        }
        votes[actorKey] = VoteEntry(choice: choice, updatedAtMs: nowMs)
        try vault.put(largeVoteKind, key, encoder.encode(votes))
        return votes.mapValues(\.choice)
    }

    static func loadLargeGroupVotes(
        _ vault: MessageVault, ref: ConversationRef, objectID: String
    ) -> [String: String] {
        struct VoteEntry: Codable {
            var choice: String
            var updatedAtMs: Int64
        }
        let key = recordKey(ref: ref, objectID: objectID)
        return
            (try? vault.readTransaction {
                try vault.get(largeVoteKind, key).flatMap {
                    try? decoder.decode([String: VoteEntry].self, from: $0).mapValues(\.choice)
                }
            }) ?? [:]
    }

    private static func purgeLargeVotesPrefixInTransaction(_ vault: MessageVault, prefix: String) throws {
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(largeVoteKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                try vault.remove(largeVoteKind, key)
            }
            if page.count < 100 { break }
            before = page.last
        }
    }

    private static func purgePrefixInTransaction(_ vault: MessageVault, prefix: String) throws {
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(objectKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for key in page {
                try vault.remove(objectKind, key)
            }
            if page.count < 100 { break }
            before = page.last
        }
    }
}
