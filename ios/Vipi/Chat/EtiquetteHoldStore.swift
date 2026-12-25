import Foundation
import VipiCore

/// Ownership: Vault-backed `HELD -> RELEASED` state store driven by `VipiCore`'s
/// `DeferredThreadStateMachine` and `EtiquettePolicy.resolve`.
/// Threading: Core vault operations execute synchronously inside `MessageVault` transactions;
/// OS notification scheduling/cancellation always executes outside SQLite locks.
/// Security: Vault kinds (`deferred-alert`, `deferred-alert-meta`) are strictly excluded from
/// `.vipihistory` backups and wiped fail-closed on open, block, identity change, or erasure.
enum EtiquetteHoldStore {
    static let heldKind = "deferred-alert"
    static let metaKind = "deferred-alert-meta"

    enum Scope: String, Codable, Equatable, Sendable {
        case direct
        case group
    }

    struct HeldRecord: Codable, Equatable, Sendable {
        let conversationKey: String
        let scope: Scope
        let targetID: UUID
        let messageID: UUID
        let releaseAtMs: Int64
    }

    struct ConversationMeta: Codable, Equatable, Sendable {
        let conversationKey: String
        let scope: Scope
        let targetID: UUID
        let earliestReleaseAtMs: Int64
        let heldCount: Int
    }

    struct HoldOutcome: Equatable, Sendable {
        let isHeld: Bool
        let earliestReleaseAtMs: Int64?
        let heldCount: Int
        let isMuted: Bool
    }

    struct ReleasedConversationBatch: Equatable, Sendable {
        let conversationKey: String
        let scope: Scope
        let targetID: UUID
        let releasedCount: Int
        let remainingNextReleaseAtMs: Int64?
        let remainingHeldCount: Int
        let shouldNotify: Bool
        let isMuted: Bool

        var schedulerConversationID: String {
            DeferredAlertScheduler.conversationIdentifier(scope: scope.rawValue, targetID: targetID)
        }
    }

    private struct GroupPrefsMirror: Codable {
        var muted: Bool = false
        var pinned_at_ms: Int64? = nil
        var archived: Bool = false
        var manual_unread: Bool = false
        var lastReadTimestamp: Int64? = nil
        var lastReadMessageID: UUID? = nil
        var outOfOrderReadIDs: [UUID]? = nil
        var explicitUnreadIDs: [UUID]? = nil
        var pendingLegacyReads: [UUID]? = nil
        var readIDs: [UUID]? = nil
        var draft: String = ""
    }

    private struct GroupRosterPushProbe: Decodable {
        let push_level: String?
        let member_count: Int?
        struct Member: Decodable { let user_id: UUID }
        let members: [Member]?

        var isPushMuted: Bool {
            let count = max(members?.count ?? 0, member_count ?? 0)
            let resolved =
                push_level.flatMap(GroupPushLevel.init(rawValue:))
                ?? GroupsV2Policy.behavior(for: count).defaultPushLevel
            return resolved == .muted
        }
    }

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    static func directConversationKey(_ peer: UUID) -> String {
        "direct:" + peer.uuidString.lowercased()
    }

    static func groupConversationKey(_ groupID: UUID) -> String {
        "group:" + groupID.uuidString.lowercased()
    }

    private static func recordKey(conversationKey: String, messageID: UUID) -> String {
        "\(conversationKey)/\(messageID.uuidString.lowercased())"
    }

    // MARK: - Policy Evaluation

    static func evaluateIncomingDirectPolicyInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        etiquette: EtiquettePayload?,
        transportSilent: Bool,
        createdAtMs: Int64,
        nowMs: Int64,
        isGuestAccount: Bool = false,
        isGuestPeer: Bool? = nil,
        isRepeatedBurst: Bool = false
    ) throws -> EtiquettePolicyDecision {
        let trust = try LocalRoutineStore.trustContextInTransaction(
            vault, peer: peer, isGuestAccount: isGuestAccount, isGuestPeer: isGuestPeer)
        let listPrefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer)
        let contactPolicy = try LocalRoutineStore.contactPolicyInTransaction(vault, peer: peer)
        let globalUrgent = try LocalRoutineStore.isGlobalUrgentKnockEnabledInTransaction(vault)
        let schedule = try LocalRoutineStore.loadScheduleInTransaction(vault)
        let senderMode = etiquette?.mode ?? EtiquettePayload.fallbackMode(transportSilent: transportSilent)
        let senderDeliver = etiquette?.deliverAlertAtMs

        let decision = EtiquettePolicy.resolve(
            EtiquettePolicyInput(
                nowMs: nowMs,
                createdAtMs: createdAtMs,
                accountState: .active,
                isBlocked: trust.isBlocked,
                hasUnreviewedIdentityChange: trust.hasUnreviewedIdentityChange,
                isNonTimelineControl: false,
                isChatMuted: listPrefs.muted,
                isTrusted: trust.isTrusted,
                isGuestPeer: trust.isGuest,
                contactOverride: contactPolicy.override,
                vipUrgentOnly: contactPolicy.vipUrgentOnly,
                globalUrgentKnockEnabled: globalUrgent,
                lastUrgentKnockAtMs: contactPolicy.lastUrgentKnockAtMs,
                receiverSchedule: schedule,
                senderMode: senderMode,
                senderDeliverAtMs: senderDeliver,
                isRepeatedBurst: isRepeatedBurst,
                allowCustomSound: contactPolicy.allowCustomSound
            )
        )
        if let knockTs = decision.recordUrgentKnockAtMs {
            try LocalRoutineStore.recordUrgentKnockInTransaction(vault, peer: peer, atMs: knockTs)
        }
        return decision
    }

    static func evaluateIncomingGroupV2PolicyInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        sender: UUID,
        etiquette: EtiquettePayload?,
        transportSilent: Bool,
        createdAtMs: Int64,
        nowMs: Int64,
        localTimeZoneID: String = TimeZone.current.identifier
    ) throws -> EtiquettePolicyDecision {
        let senderKey = sender.uuidString.lowercased()
        let blocked = try vault.get("blocked", senderKey) != nil
        let identityChanged = try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: senderKey)
        let groupMuted = try isGroupMutedInTransaction(vault, groupID: groupID)
        let schedule = try LocalRoutineStore.loadScheduleInTransaction(vault, fallbackTz: localTimeZoneID)
        let senderMode = etiquette?.mode ?? EtiquettePayload.fallbackMode(transportSilent: transportSilent)

        let resolvedSenderDeliver: Int64?
        if senderMode == .defer {
            if let bucket = etiquette?.bucket, bucket != .custom {
                resolvedSenderDeliver =
                    EtiquetteSlotResolver.resolveBucket(
                        bucket: bucket,
                        nowMs: createdAtMs,
                        senderTz: schedule.tz,
                        peerRoutineHint: nil,
                        peerTimezoneId: schedule.tz
                    ).deliverAlertAtMs
            } else {
                resolvedSenderDeliver = etiquette?.deliverAlertAtMs
            }
        } else {
            resolvedSenderDeliver = nil
        }

        return EtiquettePolicy.resolve(
            EtiquettePolicyInput(
                nowMs: nowMs,
                createdAtMs: createdAtMs,
                accountState: .active,
                isBlocked: blocked,
                hasUnreviewedIdentityChange: identityChanged,
                isNonTimelineControl: false,
                isChatMuted: groupMuted,
                isTrusted: true,
                isGuestPeer: false,
                contactOverride: .default,
                vipUrgentOnly: false,
                globalUrgentKnockEnabled: false,
                lastUrgentKnockAtMs: nil,
                receiverSchedule: schedule,
                senderMode: senderMode,
                senderDeliverAtMs: resolvedSenderDeliver,
                isRepeatedBurst: false,
                allowCustomSound: true
            )
        )
    }

    // MARK: - Held Record Persistence

    static func heldMessagesInTransaction(
        _ vault: MessageVault,
        conversationKey: String
    ) throws -> [HeldDeferredMessage] {
        let prefix = conversationKey + "/"
        var result: [HeldDeferredMessage] = []
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(heldKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for rowKey in page {
                guard let bytes = try vault.get(heldKind, rowKey),
                    let rec = try? decoder.decode(HeldRecord.self, from: bytes)
                else { continue }
                result.append(
                    HeldDeferredMessage(messageId: rec.messageID.uuidString.lowercased(), releaseAtMs: rec.releaseAtMs)
                )
            }
            if page.count < 100 { break }
            before = page.last
        }
        return result
    }

    static func heldMessageIDsInTransaction(
        _ vault: MessageVault,
        conversationKey: String
    ) throws -> Set<UUID> {
        let prefix = conversationKey + "/"
        var ids = Set<UUID>()
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(heldKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for rowKey in page {
                let raw = String(rowKey.dropFirst(prefix.count))
                if let uuid = UUID(uuidString: raw) { ids.insert(uuid) }
            }
            if page.count < 100 { break }
            before = page.last
        }
        return ids
    }

    static func isMessageHeldInTransaction(
        _ vault: MessageVault,
        conversationKey: String,
        messageID: UUID
    ) throws -> Bool {
        try vault.get(heldKind, recordKey(conversationKey: conversationKey, messageID: messageID)) != nil
    }

    static func hasHeldMessagesInTransaction(
        _ vault: MessageVault,
        conversationKey: String
    ) throws -> Bool {
        try vault.get(metaKind, conversationKey) != nil
    }

    static func metaInTransaction(
        _ vault: MessageVault,
        conversationKey: String
    ) throws -> ConversationMeta? {
        guard let bytes = try vault.get(metaKind, conversationKey) else { return nil }
        return try? decoder.decode(ConversationMeta.self, from: bytes)
    }

    @discardableResult
    static func recordHeldInTransaction(
        _ vault: MessageVault,
        scope: Scope,
        targetID: UUID,
        messageID: UUID,
        releaseAtMs: Int64,
        nowMs: Int64
    ) throws -> HoldOutcome {
        let convKey = scope == .direct ? directConversationKey(targetID) : groupConversationKey(targetID)
        let isMuted = try isConversationMutedInTransaction(vault, scope: scope, targetID: targetID)
        let existing = try heldMessagesInTransaction(vault, conversationKey: convKey)
        let initial = DeferredThreadState(muted: isMuted, heldMessages: existing)
        let next = DeferredThreadStateMachine.step(
            state: initial,
            event: .incomingDeferredHold(
                messageId: messageID.uuidString.lowercased(),
                releaseAtMs: releaseAtMs,
                nowMs: nowMs
            )
        )
        guard
            next.heldMessages.count > existing.count
                || existing.contains(where: {
                    $0.messageId == messageID.uuidString.lowercased()
                })
        else {
            return HoldOutcome(isHeld: false, earliestReleaseAtMs: nil, heldCount: 0, isMuted: isMuted)
        }
        let rec = HeldRecord(
            conversationKey: convKey, scope: scope, targetID: targetID,
            messageID: messageID, releaseAtMs: releaseAtMs)
        try vault.put(heldKind, recordKey(conversationKey: convKey, messageID: messageID), encoder.encode(rec))
        let earliest = next.heldMessages.map(\.releaseAtMs).min() ?? releaseAtMs
        let meta = ConversationMeta(
            conversationKey: convKey, scope: scope, targetID: targetID,
            earliestReleaseAtMs: earliest, heldCount: next.heldMessages.count)
        try vault.put(metaKind, convKey, encoder.encode(meta))
        return HoldOutcome(
            isHeld: true,
            earliestReleaseAtMs: earliest,
            heldCount: next.heldMessages.count,
            isMuted: isMuted
        )
    }

    @discardableResult
    static func clearConversationInTransaction(
        _ vault: MessageVault,
        conversationKey: String
    ) throws -> Bool {
        let hadMeta = try vault.get(metaKind, conversationKey) != nil
        try vault.remove(metaKind, conversationKey)
        let prefix = conversationKey + "/"
        var removedAny = hadMeta
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(heldKind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for rowKey in page {
                try vault.remove(heldKind, rowKey)
                removedAny = true
            }
            if page.count < 100 { break }
            before = page.last
        }
        return removedAny
    }

    static func removeMessageInTransaction(
        _ vault: MessageVault,
        conversationKey: String,
        messageID: UUID
    ) throws -> ConversationMeta? {
        try vault.remove(heldKind, recordKey(conversationKey: conversationKey, messageID: messageID))
        let remaining = try heldMessagesInTransaction(vault, conversationKey: conversationKey)
        guard !remaining.isEmpty,
            let bytes = try vault.get(metaKind, conversationKey),
            let old = try? decoder.decode(ConversationMeta.self, from: bytes),
            let earliest = remaining.map(\.releaseAtMs).min()
        else {
            try vault.remove(metaKind, conversationKey)
            return nil
        }
        let updated = ConversationMeta(
            conversationKey: old.conversationKey,
            scope: old.scope,
            targetID: old.targetID,
            earliestReleaseAtMs: earliest,
            heldCount: remaining.count
        )
        try vault.put(metaKind, conversationKey, encoder.encode(updated))
        return updated
    }

    static func clearAllInTransaction(_ vault: MessageVault) throws {
        for id in try vault.ids(heldKind) { try vault.remove(heldKind, id) }
        for id in try vault.ids(metaKind) { try vault.remove(metaKind, id) }
    }

    // MARK: - Release Reconciliation (`HELD -> RELEASED`)

    @discardableResult
    static func reconcileDueReleasesInTransaction(
        _ vault: MessageVault,
        nowMs: Int64,
        accountState: EtiquetteAccountState = .active
    ) throws -> [ReleasedConversationBatch] {
        var batches: [ReleasedConversationBatch] = []
        let metaKeys = try vault.ids(metaKind)
        for convKey in metaKeys {
            guard let bytes = try vault.get(metaKind, convKey),
                let meta = try? decoder.decode(ConversationMeta.self, from: bytes)
            else {
                try vault.remove(metaKind, convKey)
                continue
            }
            if let batch = try reconcileSingleConversationInTransaction(
                vault, meta: meta, nowMs: nowMs, accountState: accountState
            ) {
                batches.append(batch)
            }
        }
        return batches
    }

    private static func reconcileSingleConversationInTransaction(
        _ vault: MessageVault,
        meta: ConversationMeta,
        nowMs: Int64,
        accountState: EtiquetteAccountState
    ) throws -> ReleasedConversationBatch? {
        let held = try heldMessagesInTransaction(vault, conversationKey: meta.conversationKey)
        guard !held.isEmpty else {
            try vault.remove(metaKind, meta.conversationKey)
            return nil
        }
        let isBlocked: Bool
        let hasIdentityChange: Bool
        if meta.scope == .direct {
            let peerKey = meta.targetID.uuidString.lowercased()
            isBlocked = try vault.get("blocked", peerKey) != nil
            hasIdentityChange = try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)
        } else {
            isBlocked = false
            hasIdentityChange = false
        }
        let isActive = accountState == .active
        let (currentUnread, isArchived, isMuted) = try loadConversationFlagsInTransaction(
            vault, scope: meta.scope, targetID: meta.targetID)
        let before = DeferredThreadState(
            releasedUnreadCount: currentUnread,
            archived: isArchived,
            muted: isMuted,
            heldMessages: held
        )
        let after = DeferredThreadStateMachine.step(
            state: before,
            event: .advanceClock(
                nowMs: nowMs,
                isBlocked: isBlocked,
                hasUnreviewedIdentityChange: hasIdentityChange,
                isAccountActive: isActive
            )
        )
        if !isActive || isBlocked || hasIdentityChange {
            _ = try clearConversationInTransaction(vault, conversationKey: meta.conversationKey)
            return nil
        }
        let releasedCount = after.releasedUnreadCount - before.releasedUnreadCount
        guard releasedCount > 0 else { return nil }

        let remainingIDs = Set(after.heldMessages.map(\.messageId))
        for item in held where !remainingIDs.contains(item.messageId) {
            if let msgUUID = UUID(uuidString: item.messageId) {
                try vault.remove(heldKind, recordKey(conversationKey: meta.conversationKey, messageID: msgUUID))
            }
        }
        let nextEarliest = after.heldMessages.map(\.releaseAtMs).min()
        if let nextEarliest {
            let updatedMeta = ConversationMeta(
                conversationKey: meta.conversationKey,
                scope: meta.scope,
                targetID: meta.targetID,
                earliestReleaseAtMs: nextEarliest,
                heldCount: after.heldMessages.count
            )
            try vault.put(metaKind, meta.conversationKey, encoder.encode(updatedMeta))
        } else {
            try vault.remove(metaKind, meta.conversationKey)
        }

        try applyReleasedThreadStateInTransaction(
            vault,
            scope: meta.scope,
            targetID: meta.targetID,
            releasedCount: releasedCount,
            shouldUnarchive: before.archived && !after.archived
        )

        return ReleasedConversationBatch(
            conversationKey: meta.conversationKey,
            scope: meta.scope,
            targetID: meta.targetID,
            releasedCount: releasedCount,
            remainingNextReleaseAtMs: nextEarliest,
            remainingHeldCount: after.heldMessages.count,
            shouldNotify: !isMuted,
            isMuted: isMuted
        )
    }

    private static func isConversationMutedInTransaction(
        _ vault: MessageVault, scope: Scope, targetID: UUID
    ) throws -> Bool {
        switch scope {
        case .direct:
            return try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: targetID).muted
        case .group:
            return try isGroupMutedInTransaction(vault, groupID: targetID)
        }
    }

    static func isGroupMutedInTransaction(_ vault: MessageVault, groupID: UUID) throws -> Bool {
        let groupKey = groupID.uuidString.lowercased()
        let prefsMuted =
            (try? vault.get("group-preferences", groupKey))
            .flatMap { try? decoder.decode(GroupPrefsMirror.self, from: $0) }?.muted ?? false
        if prefsMuted { return true }
        return (try? vault.get("group-roster", groupKey))
            .flatMap { try? decoder.decode(GroupRosterPushProbe.self, from: $0) }?.isPushMuted ?? false
    }

    private static func loadConversationFlagsInTransaction(
        _ vault: MessageVault, scope: Scope, targetID: UUID
    ) throws -> (unread: Int, archived: Bool, muted: Bool) {
        switch scope {
        case .direct:
            let peerKey = targetID.uuidString.lowercased()
            let unread =
                try vault.get("thread", peerKey)
                .flatMap { try? decoder.decode(ConversationHistory.Summary.self, from: $0) }?.unread ?? 0
            let prefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: targetID)
            return (unread, prefs.archived, prefs.muted)
        case .group:
            let groupKey = targetID.uuidString.lowercased()
            let prefs =
                (try? vault.get("group-preferences", groupKey))
                .flatMap { try? decoder.decode(GroupPrefsMirror.self, from: $0) } ?? GroupPrefsMirror()
            let muted = try isGroupMutedInTransaction(vault, groupID: targetID)
            return (0, prefs.archived, muted)
        }
    }

    private static func applyReleasedThreadStateInTransaction(
        _ vault: MessageVault,
        scope: Scope,
        targetID: UUID,
        releasedCount: Int,
        shouldUnarchive: Bool
    ) throws {
        switch scope {
        case .direct:
            let peerKey = targetID.uuidString.lowercased()
            if let data = try vault.get("thread", peerKey),
                var summary = try? decoder.decode(ConversationHistory.Summary.self, from: data)
            {
                summary.unread += releasedCount
                try vault.put("thread", peerKey, encoder.encode(summary))
            }
            if shouldUnarchive {
                var prefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: targetID)
                prefs.archived = false
                try ChatListPreferencesStore.saveDirectInTransaction(vault, peer: targetID, prefs)
            }
        case .group:
            let groupKey = targetID.uuidString.lowercased()
            if shouldUnarchive,
                let data = try vault.get("group-preferences", groupKey),
                var prefs = try? decoder.decode(GroupPrefsMirror.self, from: data)
            {
                prefs.archived = false
                try vault.put("group-preferences", groupKey, encoder.encode(prefs))
            }
        }
    }
}

#if !VIPI_NOTIFICATION_EXTENSION
extension ChatSession {
    func reconcileDueDeferredAlerts() {
        guard let vault, !closed, !isInBackground, !backgroundGate.isInBackground else { return }
        let accountID = vault.account
        let nowMs = now
        let batches: [EtiquetteHoldStore.ReleasedConversationBatch]
        do {
            batches = try vault.transaction {
                try EtiquetteHoldStore.reconcileDueReleasesInTransaction(vault, nowMs: nowMs, accountState: .active)
            }
        } catch {
            return
        }
        guard !batches.isEmpty else { return }
        for batch in batches {
            if let nextRelease = batch.remainingNextReleaseAtMs, !batch.isMuted {
                Task {
                    await DeferredAlertScheduler.scheduleRelease(
                        account: accountID,
                        conversationID: batch.schedulerConversationID,
                        scope: batch.scope.rawValue,
                        targetID: batch.targetID,
                        releaseAtMs: nextRelease,
                        heldCount: batch.remainingHeldCount
                    )
                }
            } else {
                DeferredAlertScheduler.cancelForConversation(batch.schedulerConversationID)
            }
            if batch.scope == .group {
                groups?.store.invalidateInbox(batch.targetID)
                groups?.invalidatePreferencesCache(batch.targetID)
            }
        }
        if batches.contains(where: { $0.scope == .group }) {
            groups?.revision += 1
        }
        try? reload()
        scheduleBadgeReconciliation()
    }
}
#endif
