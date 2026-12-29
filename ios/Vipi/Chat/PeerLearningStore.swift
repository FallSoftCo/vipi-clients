import Foundation
import VipiCore

/// Vault-backed persistence, trust gating, and receipt tracking for E2EE peer learning contexts.
enum PeerLearningStore {
    private static let peerContextKind = "peer-learning-context"
    private static let sentReceiptKind = "sent-learning-context"
    private static let localSnapshotKind = "learning-context-local"
    private static let chatShareKind = "learning-context-chat-share"
    private static let chatGentleRecastKind = "learning-context-recasts"
    private static let privacyKind = "privacy"
    private static let privacyGlobalShareID = "share-learning-context"
    private static let localKind = "local"
    private static let localBaseDefaultsID = "learning-context-base"
    private static let localMaxRevisionID = "learning-context-max-rev"

    struct BaseDefaults: Codable, Equatable, Sendable {
        let known: String
        let practice: String
        let mode: LearningContextMode
    }

    private struct LocalSnapshot: Codable, Equatable {
        let revision: Int64
        let fingerprint: String
        let context: PeerLearningContext
    }

    private struct SentReceipt: Codable, Equatable {
        let revision: Int64
        let fingerprint: String
    }

    private struct NotificationLanguageProbe: Decodable {
        let source: String
        let target: String
        let full: Bool
    }

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    #if !VIPI_NOTIFICATION_EXTENSION
    private static var allowedCodes: Set<String>? { LocalLanguageCatalog.codes }
    #else
    private static var allowedCodes: Set<String>? { nil }
    #endif

    private static func key(_ id: UUID) -> String { id.uuidString.lowercased() }

    static func peerContextKey(for ref: ConversationRef, peer: UUID) -> String {
        switch ref {
        case .direct(let directPeer):
            let resolved = directPeer == peer ? peer : directPeer
            return "direct:" + key(resolved)
        case .group(let groupID):
            return "group:" + key(groupID) + ":" + key(peer)
        }
    }

    private static func receiptKey(ref: ConversationRef, peer: UUID, deviceKey: String) -> String {
        "\(ref.storageKey)/\(key(peer))/\(deviceKey)"
    }

    // MARK: - Privacy & Local Defaults

    static func isGlobalSharingEnabledInTransaction(_ vault: MessageVault) throws -> Bool {
        guard let data = try vault.get(privacyKind, privacyGlobalShareID) else { return true }
        return data != Data([0])
    }

    static func isGlobalSharingEnabled(in vault: MessageVault?) -> Bool {
        guard let vault else { return true }
        return (try? vault.transaction { try isGlobalSharingEnabledInTransaction(vault) }) ?? true
    }

    static func isChatSharingEnabledInTransaction(_ vault: MessageVault, ref: ConversationRef) throws -> Bool {
        guard let data = try vault.get(chatShareKind, ref.storageKey) else { return true }
        return data != Data([0])
    }

    static func isChatSharingEnabled(in vault: MessageVault?, ref: ConversationRef) -> Bool {
        guard let vault else { return true }
        return (try? vault.transaction { try isChatSharingEnabledInTransaction(vault, ref: ref) }) ?? true
    }

    static func isEffectiveSharingEnabled(in vault: MessageVault?, ref: ConversationRef) -> Bool {
        isGlobalSharingEnabled(in: vault) && isChatSharingEnabled(in: vault, ref: ref)
    }

    /// Per-conversation opt-in for E2EE gentle phrasing tips (strictly default OFF).
    static func isGentleRecastsAllowedInTransaction(_ vault: MessageVault, ref: ConversationRef) throws -> Bool {
        guard let data = try vault.get(chatGentleRecastKind, ref.storageKey) else { return false }
        return data == Data([1])
    }

    static func isGentleRecastsAllowed(in vault: MessageVault?, ref: ConversationRef) -> Bool {
        guard let vault else { return false }
        return (try? vault.transaction { try isGentleRecastsAllowedInTransaction(vault, ref: ref) }) ?? false
    }

    static func setGentleRecastsAllowed(
        in vault: MessageVault,
        ref: ConversationRef,
        enabled: Bool,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws {
        try vault.transaction {
            let previous = try isGentleRecastsAllowedInTransaction(vault, ref: ref)
            try vault.put(chatGentleRecastKind, ref.storageKey, Data([enabled ? 1 : 0]))
            if previous != enabled {
                _ = try reconcileLocalSnapshotInTransaction(vault, ref: ref, now: now)
            }
        }
    }

    static func setGlobalSharing(
        in vault: MessageVault,
        enabled: Bool,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws {
        try vault.transaction {
            let previous = try isGlobalSharingEnabledInTransaction(vault)
            try vault.put(privacyKind, privacyGlobalShareID, Data([enabled ? 1 : 0]))
            if previous != enabled {
                try refreshAllLocalSnapshotsInTransaction(vault, now: now)
            }
        }
    }

    static func setChatSharing(
        in vault: MessageVault,
        ref: ConversationRef,
        enabled: Bool,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws {
        try vault.transaction {
            let previous = try isChatSharingEnabledInTransaction(vault, ref: ref)
            try vault.put(chatShareKind, ref.storageKey, Data([enabled ? 1 : 0]))
            if previous != enabled {
                _ = try reconcileLocalSnapshotInTransaction(vault, ref: ref, now: now, createClearedIfNoBase: !enabled)
            }
        }
    }

    static func syncLocalDefaultsInTransaction(
        _ vault: MessageVault,
        known: String,
        practice: String,
        mode: LearningContextMode
    ) throws {
        guard let normalizedKnown = PeerLearningContext.normalizeLanguageCode(known),
            let normalizedPractice = PeerLearningContext.normalizeLanguageCode(practice)
        else { return }
        let defaults = BaseDefaults(known: normalizedKnown, practice: normalizedPractice, mode: mode)
        let bytes = try encoder.encode(defaults)
        if try vault.get(localKind, localBaseDefaultsID) != bytes {
            try vault.put(localKind, localBaseDefaultsID, bytes)
        }
    }

    static func syncLocalDefaults(
        in vault: MessageVault,
        known: String,
        practice: String,
        mode: LearningContextMode
    ) throws {
        try vault.transaction {
            try syncLocalDefaultsInTransaction(vault, known: known, practice: practice, mode: mode)
        }
    }

    private static func loadBaseDefaultsInTransaction(_ vault: MessageVault) throws -> BaseDefaults? {
        if let bytes = try vault.get(localKind, localBaseDefaultsID),
            let saved = try? decoder.decode(BaseDefaults.self, from: bytes)
        {
            return saved
        }
        if let bytes = try vault.get(localKind, "notification-language"),
            let probe = try? decoder.decode(NotificationLanguageProbe.self, from: bytes)
        {
            return BaseDefaults(
                known: probe.source,
                practice: probe.target,
                mode: probe.full ? .deep : .shallow
            )
        }
        return nil
    }

    // MARK: - Outbound Context & Receipts

    private static func bumpRevisionInTransaction(_ vault: MessageVault, now: Int64) throws -> Int64 {
        let current =
            try vault.get(localKind, localMaxRevisionID)
            .flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
        let safeNow = max(1, now)
        let next = current < Int64.max ? max(current + 1, safeNow) : Int64.max
        try vault.put(localKind, localMaxRevisionID, Data(String(next).utf8))
        return next
    }

    private static func refreshAllLocalSnapshotsInTransaction(_ vault: MessageVault, now: Int64) throws {
        let globalEnabled = try isGlobalSharingEnabledInTransaction(vault)
        for storageKey in try vault.ids(localSnapshotKind) {
            guard let ref = parseConversationRef(storageKey) else { continue }
            _ = try reconcileLocalSnapshotInTransaction(
                vault, ref: ref, now: now, createClearedIfNoBase: !globalEnabled)
        }
    }

    private static func parseConversationRef(_ storageKey: String) -> ConversationRef? {
        if storageKey.hasPrefix("direct:"),
            let id = UUID(uuidString: String(storageKey.dropFirst("direct:".count)))
        {
            return .direct(id)
        }
        if storageKey.hasPrefix("group:"),
            let id = UUID(uuidString: String(storageKey.dropFirst("group:".count)))
        {
            return .group(id)
        }
        return nil
    }

    private static func reconcileLocalSnapshotInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        now: Int64,
        createClearedIfNoBase: Bool = false
    ) throws -> LocalSnapshot? {
        let effectiveShare =
            try isGlobalSharingEnabledInTransaction(vault)
            && isChatSharingEnabledInTransaction(vault, ref: ref)
        let existing = try vault.get(localSnapshotKind, ref.storageKey).flatMap {
            try? decoder.decode(LocalSnapshot.self, from: $0)
        }

        if effectiveShare {
            guard let base = try loadBaseDefaultsInTransaction(vault) else { return nil }
            let override = try? ConversationLanguageStore(vault: vault).target(ref)
            let practice =
                override.flatMap { candidate -> String? in
                    guard candidate != base.known,
                        allowedCodes?.contains(candidate) ?? true
                    else { return nil }
                    return candidate
                } ?? base.practice
            let allowRecasts = try isGentleRecastsAllowedInTransaction(vault, ref: ref)
            let desiredContext = try PeerLearningContext(
                revision: 1,
                practice: practice,
                known: base.known,
                mode: base.mode,
                allowGentleRecasts: allowRecasts
            )
            let fingerprint = desiredContext.fingerprint
            if let existing, existing.fingerprint == fingerprint {
                return existing
            }
            let revision = try bumpRevisionInTransaction(vault, now: now)
            let updatedContext = try PeerLearningContext(
                revision: revision,
                practice: desiredContext.practice,
                known: desiredContext.known,
                mode: desiredContext.mode,
                allowGentleRecasts: allowRecasts
            )
            let snapshot = LocalSnapshot(revision: revision, fingerprint: fingerprint, context: updatedContext)
            try vault.put(localSnapshotKind, ref.storageKey, encoder.encode(snapshot))
            return snapshot
        } else {
            let cleared = try PeerLearningContext.cleared(revision: 1)
            let fingerprint = cleared.fingerprint
            if let existing, existing.fingerprint == fingerprint {
                return existing
            }
            let hasBase = try loadBaseDefaultsInTransaction(vault) != nil
            let hasBaseOrPrior = createClearedIfNoBase || existing != nil || hasBase
            guard hasBaseOrPrior else { return nil }
            let revision = try bumpRevisionInTransaction(vault, now: now)
            let clearedContext = try PeerLearningContext.cleared(revision: revision)
            let snapshot = LocalSnapshot(revision: revision, fingerprint: fingerprint, context: clearedContext)
            try vault.put(localSnapshotKind, ref.storageKey, encoder.encode(snapshot))
            return snapshot
        }
    }

    /// Resolves whether a `learning_context` payload should be piggybacked for `(ref, peer, peerDevice)`.
    /// Enforces the Hard Trust Gate: never attaches on unaccepted Message Requests, blocked peers,
    /// or pending identity-change reviews.
    static func outboundContextIfNeededInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        peer: UUID,
        peerDevice: UUID? = nil,
        now: Int64
    ) throws -> PeerLearningContext? {
        guard peer != vault.account else { return nil }
        let peerKey = key(peer)
        guard try vault.get("blocked", peerKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
        else { return nil }

        if case .direct(let directPeer) = ref {
            guard directPeer == peer,
                try MessageRequests.isTrustedInTransaction(vault, peer: peer)
            else { return nil }
        }

        let resolvedDeviceKey: String
        if let peerDevice {
            resolvedDeviceKey = key(peerDevice)
        } else if let target = try vault.get("peer-device", peerKey) {
            resolvedDeviceKey = String(decoding: target, as: UTF8.self)
        } else {
            return nil
        }

        guard let snapshot = try reconcileLocalSnapshotInTransaction(vault, ref: ref, now: now) else {
            return nil
        }
        let receiptID = receiptKey(ref: ref, peer: peer, deviceKey: resolvedDeviceKey)
        if let bytes = try vault.get(sentReceiptKind, receiptID),
            let receipt = try? decoder.decode(SentReceipt.self, from: bytes),
            receipt.revision >= snapshot.revision,
            receipt.fingerprint == snapshot.fingerprint
        {
            return nil
        }
        return snapshot.context
    }

    static func markSentReceiptInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        peer: UUID,
        peerDeviceKey: String,
        revision: Int64,
        fingerprint: String
    ) throws {
        let receiptID = receiptKey(ref: ref, peer: peer, deviceKey: peerDeviceKey)
        if let bytes = try vault.get(sentReceiptKind, receiptID),
            let existing = try? decoder.decode(SentReceipt.self, from: bytes),
            existing.revision >= revision
        {
            return
        }
        try vault.put(
            sentReceiptKind, receiptID, encoder.encode(SentReceipt(revision: revision, fingerprint: fingerprint)))
    }

    // MARK: - Inbound Storage & Read APIs

    static func receiveInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        peer: UUID,
        context: PeerLearningContext?
    ) throws {
        guard let context, peer != vault.account else { return }
        let peerKey = key(peer)
        guard try vault.get("blocked", peerKey) == nil,
            !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
        else { return }
        if case .direct(let directPeer) = ref {
            guard directPeer == peer,
                try MessageRequests.isTrustedInTransaction(vault, peer: peer)
            else { return }
        }
        guard let validated = context.validated(allowedLanguageCodes: allowedCodes) else { return }
        let storageKey = peerContextKey(for: ref, peer: peer)
        if let existingBytes = try vault.get(peerContextKind, storageKey),
            let existing = try? decoder.decode(PeerLearningContext.self, from: existingBytes),
            validated.revision <= existing.revision
        {
            return
        }
        try vault.put(peerContextKind, storageKey, encoder.encode(validated))
    }

    static func storedPeerContext(
        in vault: MessageVault,
        ref: ConversationRef,
        peer: UUID
    ) throws -> PeerLearningContext? {
        try vault.transaction {
            try storedPeerContextInTransaction(vault, ref: ref, peer: peer)
        }
    }

    static func storedPeerContextInTransaction(
        _ vault: MessageVault,
        ref: ConversationRef,
        peer: UUID
    ) throws -> PeerLearningContext? {
        let storageKey = peerContextKey(for: ref, peer: peer)
        guard let bytes = try vault.get(peerContextKind, storageKey),
            let decoded = try? decoder.decode(PeerLearningContext.self, from: bytes)
        else { return nil }
        return decoded.validated(allowedLanguageCodes: allowedCodes)
    }

    // MARK: - Deletion & Block Cleanup

    static func wipeDirectInTransaction(_ vault: MessageVault, peer: UUID) throws {
        let peerKey = key(peer)
        let directStorageKey = ConversationRef.direct(peer).storageKey
        try vault.remove(peerContextKind, peerContextKey(for: .direct(peer), peer: peer))
        try vault.remove(chatShareKind, directStorageKey)
        try vault.remove(chatGentleRecastKind, directStorageKey)
        try vault.remove(localSnapshotKind, directStorageKey)
        try removePrefixedKeysInTransaction(vault, kind: sentReceiptKind, prefix: directStorageKey + "/")
        // Also ensure no stale direct receipt remains under peer prefix.
        _ = peerKey
    }

    static func wipeGroupInTransaction(_ vault: MessageVault, group: UUID) throws {
        let groupStorageKey = ConversationRef.group(group).storageKey
        try removePrefixedKeysInTransaction(vault, kind: peerContextKind, prefix: groupStorageKey + ":")
        try vault.remove(chatShareKind, groupStorageKey)
        try vault.remove(chatGentleRecastKind, groupStorageKey)
        try vault.remove(localSnapshotKind, groupStorageKey)
        try removePrefixedKeysInTransaction(vault, kind: sentReceiptKind, prefix: groupStorageKey + "/")
    }

    static func wipeBlockedPeerInTransaction(_ vault: MessageVault, peer: UUID) throws {
        try wipeBlockedPeersBatchInTransaction(vault, peers: [peer])
    }

    /// Single-pass O(M + N) batch wipe of blocked peers' learning contexts and sent receipts.
    static func wipeBlockedPeersBatchInTransaction(
        _ vault: MessageVault,
        peers: Set<UUID>,
        shouldAbort: (() -> Bool)? = nil
    ) throws {
        guard !peers.isEmpty else { return }
        let peerKeys = Set(peers.map(key))
        for peer in peers.sorted(by: { $0.uuidString < $1.uuidString }) {
            if shouldAbort?() == true { throw CancellationError() }
            try wipeDirectInTransaction(vault, peer: peer)
        }
        for id in try vault.ids(peerContextKind) {
            if shouldAbort?() == true { throw CancellationError() }
            guard let colon = id.lastIndex(of: ":") else { continue }
            let suffix = String(id[id.index(after: colon)...])
            if peerKeys.contains(suffix) {
                try vault.remove(peerContextKind, id)
            }
        }
        for id in try vault.ids(sentReceiptKind) {
            if shouldAbort?() == true { throw CancellationError() }
            let parts = id.split(separator: "/")
            if parts.count >= 2 && peerKeys.contains(String(parts[1])) {
                try vault.remove(sentReceiptKind, id)
            }
        }
    }

    private static func removePrefixedKeysInTransaction(
        _ vault: MessageVault,
        kind: String,
        prefix: String
    ) throws {
        var before: String? = nil
        while true {
            let page = try vault.pageIDs(kind, prefix: prefix, before: before, limit: 100)
            if page.isEmpty { break }
            for id in page { try vault.remove(kind, id) }
            if page.count < 100 { break }
            before = page.last
        }
    }
}

#if !VIPI_NOTIFICATION_EXTENSION
struct GroupLanguagePillItem: Identifiable, Equatable {
    var id: String { code }
    let code: String
    let name: String
    let count: Int
}

struct GroupLanguageSummary: Equatable {
    let peerContexts: [UUID: PeerLearningContext]
    let selfContext: PeerLearningContext?
    let pills: [GroupLanguagePillItem]

    var hasSharedLanguages: Bool { !peerContexts.isEmpty }
    var distinctLanguageCount: Int { pills.count }
}

extension PeerLearningStore {
    static func activePeerContext(
        in vault: MessageVault,
        ref: ConversationRef,
        peer: UUID
    ) -> PeerLearningContext? {
        guard let stored = try? storedPeerContext(in: vault, ref: ref, peer: peer),
            let practice = stored.practice,
            LocalLanguageCatalog.codes.contains(practice)
        else { return nil }
        return stored
    }
}

extension ChatSession {
    func peerLearningContext(direct peer: UUID) -> PeerLearningContext? {
        _ = revision
        guard !closed, !blockedPeers.contains(peer), !changedIdentities.contains(peer),
            isTrustedLive(peer), let vault
        else { return nil }
        return PeerLearningStore.activePeerContext(in: vault, ref: .direct(peer), peer: peer)
    }

    func peerLearningContext(group groupID: UUID, member: UUID) -> PeerLearningContext? {
        _ = revision
        _ = groups?.revision
        guard !closed, !blockedPeers.contains(member), !changedIdentities.contains(member), let vault else {
            return nil
        }
        return PeerLearningStore.activePeerContext(in: vault, ref: .group(groupID), peer: member)
    }

    func isGlobalLearningSharingEnabled() -> Bool {
        _ = revision
        return PeerLearningStore.isGlobalSharingEnabled(in: vault)
    }

    func setGlobalLearningSharing(_ enabled: Bool) {
        guard let vault else { return }
        try? PeerLearningStore.setGlobalSharing(in: vault, enabled: enabled, now: now)
        revision += 1
    }

    func isChatLearningSharingEnabled(for ref: ConversationRef) -> Bool {
        _ = revision
        return PeerLearningStore.isChatSharingEnabled(in: vault, ref: ref)
    }

    func setChatLearningSharing(_ enabled: Bool, for ref: ConversationRef) {
        guard let vault else { return }
        try? PeerLearningStore.setChatSharing(in: vault, ref: ref, enabled: enabled, now: now)
        revision += 1
    }

    func isGentleRecastsAllowed(for ref: ConversationRef) -> Bool {
        _ = revision
        return PeerLearningStore.isGentleRecastsAllowed(in: vault, ref: ref)
    }

    func setGentleRecastsAllowed(_ enabled: Bool, for ref: ConversationRef) {
        guard let vault else { return }
        try? PeerLearningStore.setGentleRecastsAllowed(in: vault, ref: ref, enabled: enabled, now: now)
        revision += 1
    }

    func effectiveOwnLearningContext(for ref: ConversationRef, mode: ImmersionMode? = nil) -> PeerLearningContext? {
        _ = revision
        _ = translationGeneration
        guard let vault,
            PeerLearningStore.isEffectiveSharingEnabled(in: vault, ref: ref)
        else { return nil }
        let resolvedMode = mode ?? translationMode
        let allowRecasts = PeerLearningStore.isGentleRecastsAllowed(in: vault, ref: ref)
        return try? PeerLearningContext(
            revision: 1,
            practice: targetLanguage(ref),
            known: translationSource,
            mode: resolvedMode == .fullMessages ? .deep : .shallow,
            allowGentleRecasts: allowRecasts
        )
    }

    func groupLanguageSummary(group: GroupSnapshot?, mode: ImmersionMode? = nil) -> GroupLanguageSummary {
        _ = revision
        _ = groups?.revision
        guard let group, let account = profile?.id ?? groups?.account else {
            return GroupLanguageSummary(peerContexts: [:], selfContext: nil, pills: [])
        }
        var peers: [UUID: PeerLearningContext] = [:]
        for member in group.members where member.id != account {
            if let ctx = peerLearningContext(group: group.id, member: member.id) {
                peers[member.id] = ctx
            }
        }
        let selfCtx = effectiveOwnLearningContext(for: .group(group.id), mode: mode)
        guard !peers.isEmpty else {
            return GroupLanguageSummary(peerContexts: [:], selfContext: selfCtx, pills: [])
        }
        var counts: [String: Int] = [:]
        for ctx in peers.values {
            if let code = ctx.practice {
                counts[code, default: 0] += 1
            }
        }
        if let selfCode = selfCtx?.practice {
            counts[selfCode, default: 0] += 1
        }
        let pills = counts.map { code, count in
            GroupLanguagePillItem(
                code: code,
                name: VipiLanguage.named(code).localizedName,
                count: count
            )
        }.sorted {
            if $0.count != $1.count { return $0.count > $1.count }
            return $0.name.localizedStandardCompare($1.name) == .orderedAscending
        }
        return GroupLanguageSummary(peerContexts: peers, selfContext: selfCtx, pills: pills)
    }
}
#endif
