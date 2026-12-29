import Foundation
import Observation
import VipiCore
import os

/// Ownership: Group conversation state machine owning active/departed snapshots,
/// pending invitations, control-plane approval transitions, and message fanout.
/// Threading: `@MainActor @Observable`; serializes mutating RPCs through `busy` and
/// persists durable operation/mutation plans inside `MessageVault` transactions.
/// Security: Never admits relay membership changes without authenticated control proofs
/// (`GroupsMembership` + `GroupsControlCrypto`) and verified peer identities.
@MainActor @Observable final class GroupsSession {
    let account: UUID
    let api: GroupsAPI
    let store: GroupsStore
    let crypto: GroupsCrypto
    let membership: GroupsMembership
    let controls: GroupsControlCrypto
    let recovery: GroupsRecoveryJournal
    let v2: GroupsV2Coordinator
    let vaultWork: VaultWorkRunner
    private let ownsVaultWork: Bool
    var negotiatedProtocolVersion: Int = GroupsUpgrade.protocolVersion
    let preparePeer: (UUID) async throws -> Void
    let identityReview: (UUID) -> Bool
    @ObservationIgnored let committed: (GroupMessage) -> Void
    private(set) var groups: [GroupSnapshot] = []
    private(set) var departedGroups: [GroupSnapshot] = []
    private(set) var invitations: [GroupInvitation] = []
    var recoveryReview: GroupRecoveryReview?
    private(set) var busy = false
    private(set) var loaded = false
    var revision = 0
    @ObservationIgnored private var performWaiters: [(id: UUID, continuation: CheckedContinuation<Bool, Never>)] = []
    @ObservationIgnored private var refreshAgain = false
    @ObservationIgnored var lastRefreshUptime: TimeInterval = 0
    @ObservationIgnored var lastSKDMPollUptime: TimeInterval = 0
    @ObservationIgnored var lastBroadcastSyncUptime: [UUID: TimeInterval] = [:]
    @ObservationIgnored var synchronizingGroups = false
    @ObservationIgnored var syncGroupsAgain = false
    static let backgroundSyncMinIntervalSeconds: TimeInterval = 15
    static let maxCachedMessageGroups = 6
    private final class WeakSessionRef {
        weak var value: GroupsSession?
        init(_ value: GroupsSession) { self.value = value }
    }
    private static var activeInstances: [ObjectIdentifier: WeakSessionRef] = [:]
    private static func registerActive(_ instance: GroupsSession) {
        if activeInstances.count > 16 {
            activeInstances = activeInstances.filter { $0.value.value != nil }
        }
        activeInstances[ObjectIdentifier(instance)] = WeakSessionRef(instance)
    }
    static func evictActiveMemoryCaches() {
        var live: [ObjectIdentifier: WeakSessionRef] = [:]
        for (id, ref) in activeInstances {
            guard let instance = ref.value else { continue }
            live[id] = ref
            instance.handleMemoryWarning(activeGroupID: instance.activeGroupIDProvider?())
        }
        activeInstances = live
    }
    @ObservationIgnored var activeGroupIDProvider: (() -> UUID?)?
    @ObservationIgnored var shouldAbortInboxRefresh: (@Sendable () -> Bool)?
    private(set) var inboxSummaries: [UUID: GroupInboxSummary] = [:]
    @ObservationIgnored private var inboxVersions: [UUID: Int] = [:]
    @ObservationIgnored var messageCache: [UUID: (version: Int, visible: [GroupMessage])] = [:]
    @ObservationIgnored private var messageCacheOrder: [UUID] = []
    @ObservationIgnored private var unreadCache: [UUID: (version: Int, count: Int)] = [:]
    @ObservationIgnored var unbootstrappedCache: [UUID: Bool] = [:]
    @ObservationIgnored var preferencesCache: [UUID: GroupLocalPreferences] = [:]
    @ObservationIgnored var preferencesVersion: [UUID: Int] = [:]

    func recordPreferencesWrite(_ id: UUID, _ value: GroupLocalPreferences) {
        preferencesVersion[id, default: 0] &+= 1
        preferencesCache[id] = value
    }

    func invalidatePreferencesCache(_ id: UUID) {
        preferencesVersion[id, default: 0] &+= 1
        preferencesCache.removeValue(forKey: id)
    }

    func applyPreferencesIfUnchanged(
        _ id: UUID, value: GroupLocalPreferences, expectedVersion: Int
    ) {
        guard preferencesVersion[id, default: 0] == expectedVersion else { return }
        preferencesCache[id] = value
    }

    func invalidatePreferencesIfUnchanged(_ id: UUID, expectedVersion: Int) {
        guard preferencesVersion[id, default: 0] == expectedVersion else { return }
        preferencesCache.removeValue(forKey: id)
    }

    func applyReloadedPreferences(
        _ next: [UUID: GroupLocalPreferences],
        expectedVersions: [UUID: Int],
        validIDs: Set<UUID>
    ) {
        for existingID in Array(preferencesCache.keys) where !validIDs.contains(existingID) {
            if preferencesVersion[existingID, default: 0] == expectedVersions[existingID, default: 0] {
                preferencesCache.removeValue(forKey: existingID)
            }
        }
        for (id, value) in next {
            if preferencesVersion[id, default: 0] == expectedVersions[id, default: 0] {
                preferencesCache[id] = value
            }
        }
    }
    @ObservationIgnored var inFlightSendTasks: [UUID: Task<Void, Never>] = [:]
    @ObservationIgnored var inFlightSendGroups: [UUID: UUID] = [:]
    @ObservationIgnored var pendingRetryChain: [UUID: (id: UUID, task: Task<Void, Never>)] = [:]
    nonisolated let closedState = OSAllocatedUnfairLock(initialState: false)
    nonisolated var isClosedAtomic: Bool { closedState.withLock { $0 } }
    /// Ensures `HomeView` picks up a newly committed group message preview promptly
    /// even when the message arrived via SKDM/broadcast replay before opening the group.
    func notifyInboxSummaryChanged(for groupID: UUID) {
        guard !closed, isActive(groupID), shouldAbortInboxRefresh?() != true else { return }
        if inboxVersions[groupID] != store.inboxVersion(groupID) || inboxSummaries[groupID] == nil {
            revision += 1
        }
    }

    func refreshInboxSummaries() async {
        guard !closed, shouldAbortInboxRefresh?() != true else { return }
        let joined = groups.filter { $0.role(for: account) != nil }
        let active = Set(joined.map(\.id))
        inboxSummaries = inboxSummaries.filter { active.contains($0.key) }
        inboxVersions = inboxVersions.filter { active.contains($0.key) }
        let shouldAbort = shouldAbortInboxRefresh
        for group in joined {
            guard !Task.isCancelled, !closed, shouldAbort?() != true else { return }
            for _ in 0..<3 {
                let version = store.inboxVersion(group.id)
                guard inboxVersions[group.id] != version || inboxSummaries[group.id] == nil else { break }
                do {
                    let summary = try await GroupInboxSummary.load(
                        store.vault, group: group.id, shouldAbort: shouldAbort)
                    guard !Task.isCancelled, !closed, shouldAbort?() != true else { return }
                    guard isActive(group.id) else { break }
                    if version == store.inboxVersion(group.id) {
                        inboxSummaries[group.id] = summary
                        inboxVersions[group.id] = version
                        break
                    }
                    // A new message landed mid-load; retry immediately instead of dropping the preview refresh.
                } catch is CancellationError {
                    return
                } catch {
                    if Task.isCancelled || closed || shouldAbort?() == true { return }
                    inboxSummaries.removeValue(forKey: group.id)
                    break
                }
            }
        }
    }
    var notice: String?
    var closed = false
    @ObservationIgnored var arrivals: [UUID: (GroupMessage) -> Void] = [:]
    func observe(_ callback: @escaping (GroupMessage) -> Void) -> UUID {
        let id = UUID()
        arrivals[id] = callback
        return id
    }
    func removeObserver(_ id: UUID) { arrivals.removeValue(forKey: id) }
    init(
        account: UUID, api: GroupsAPI, store: GroupsStore, crypto: GroupsCrypto,
        preparePeer: @escaping (UUID) async throws -> Void, identityReview: @escaping (UUID) -> Bool,
        committed: @escaping (GroupMessage) -> Void = { _ in },
        blockedPeersProvider: @escaping () -> Set<UUID> = { [] },
        uploadGroupAttachments: @escaping ([AttachmentManifest]) async throws -> Void = { _ in },
        vaultWork: VaultWorkRunner? = nil,
        ownsVaultWork: Bool = true
    ) throws {
        self.account = account
        self.api = api
        self.store = store
        self.crypto = crypto
        let resolvedRunner = vaultWork ?? VaultWorkRunner()
        self.vaultWork = resolvedRunner
        self.ownsVaultWork = (vaultWork == nil) ? true : ownsVaultWork
        let membershipStore = GroupsMembership(vault: store.vault)
        membership = membershipStore
        self.preparePeer = preparePeer
        self.identityReview = identityReview
        self.committed = committed
        controls = GroupsControlCrypto(vault: store.vault, core: crypto.messagingCore)
        recovery = GroupsRecoveryJournal(vault: store.vault)
        v2 = GroupsV2Coordinator(
            account: account, api: api, store: store, membership: membershipStore,
            core: crypto.messagingCore, blockedPeersProvider: blockedPeersProvider,
            uploadAttachments: uploadGroupAttachments, onCommitted: committed,
            vaultWork: resolvedRunner, ownsVaultWork: false)
        let cached = try store.snapshots(), active = try store.activeIDs()
        groups = cached.filter { active?.contains($0.id) ?? true }
        departedGroups = cached.filter { active?.contains($0.id) == false }
        unbootstrappedCache = Self.computeUnbootstrappedMap(
            groups: groups, membership: membershipStore, vault: store.vault)
        preferencesCache = Self.computePreferencesMap(groups: groups + departedGroups, vault: store.vault)
        v2.onRosterRefreshed = { [weak self] fresh in
            try? self?.put(fresh)
        }
        v2.onBootstrapStateChanged = { [weak self] groupID, unbootstrapped in
            self?.unbootstrappedCache[groupID] = unbootstrapped
        }
        Self.registerActive(self)
    }
    func reloadSavedGroups() throws {
        let cached = try store.snapshots(), active = try store.activeIDs()
        groups = cached.filter { active?.contains($0.id) ?? true }
        departedGroups = cached.filter { active?.contains($0.id) == false }
        unbootstrappedCache = Self.computeUnbootstrappedMap(
            groups: groups, membership: membership, vault: store.vault)
        preferencesCache = Self.computePreferencesMap(groups: groups + departedGroups, vault: store.vault)
        revision += 1
    }
    func applyReloadedGroups(
        groups nextGroups: [GroupSnapshot], departed: [GroupSnapshot], unbootstrapped: [UUID: Bool],
        preferences: [UUID: GroupLocalPreferences],
        expectedPrefVersions: [UUID: Int]? = nil
    ) {
        groups = nextGroups
        departedGroups = departed
        unbootstrappedCache = unbootstrapped
        if let expectedPrefVersions {
            applyReloadedPreferences(
                preferences,
                expectedVersions: expectedPrefVersions,
                validIDs: Set((nextGroups + departed).map(\.id)))
        } else {
            preferencesCache = preferences
        }
        revision += 1
    }
    func snapshot(_ id: UUID) -> GroupSnapshot? { (groups + departedGroups).first { $0.id == id } }
    func isActive(_ id: UUID) -> Bool { groups.contains { $0.id == id } }
    func hasMembershipConflict(_ id: UUID) -> Bool {
        _ = revision
        return
            (try? store.vault.readTransaction {
                try store.vault.get("group-membership-conflict", id.uuidString.lowercased()) != nil
            }) == true
    }
    /// Pure in-memory cache lookup safe for `View.body` (zero `vault.readTransaction`).
    /// Updated on init, `reloadSavedGroups`, `refresh`, `put`, bootstrap, leave, kick, and reset.
    func isUnbootstrapped(_ id: UUID) -> Bool {
        _ = revision
        guard isActive(id) else { return false }
        return unbootstrappedCache[id] ?? false
    }
    private func touchMessageCacheOrder(_ id: UUID) {
        messageCacheOrder.removeAll { $0 == id }
        messageCacheOrder.append(id)
        while messageCacheOrder.count > Self.maxCachedMessageGroups {
            let evicted = messageCacheOrder.removeFirst()
            messageCache.removeValue(forKey: evicted)
        }
    }
    private func cachedMessages(_ id: UUID) -> [GroupMessage]? {
        let version = store.inboxVersion(id)
        if let cached = messageCache[id], cached.version == version {
            touchMessageCacheOrder(id)
            return cached.visible
        }
        guard let loaded = try? store.messages(id) else { return nil }
        let visible = loaded.filter { !$0.isNonTimelineEvent }
        messageCache[id] = (version, visible)
        touchMessageCacheOrder(id)
        return visible
    }
    /// Pure in-memory lookup of already-cached visible messages (zero vault reads or writes).
    func cachedRecentMessages(_ id: UUID, limit: Int = 25) -> [GroupMessage] {
        _ = revision
        guard let cached = messageCache[id] else { return [] }
        return Array(cached.visible.suffix(limit))
    }
    func handleMemoryWarning(activeGroupID: UUID? = nil) {
        let liveGroupIDs = Set(groups.map(\.id))
        let retainedGroupIDs = Set((groups + departedGroups).map(\.id))
        unbootstrappedCache = unbootstrappedCache.filter { liveGroupIDs.contains($0.key) }
        preferencesCache = preferencesCache.filter { retainedGroupIDs.contains($0.key) }
        if let activeGroupID {
            messageCache = messageCache.filter { $0.key == activeGroupID }
            messageCacheOrder = messageCache[activeGroupID] != nil ? [activeGroupID] : []
            unreadCache = unreadCache.filter { $0.key == activeGroupID }
            inboxSummaries = inboxSummaries.filter { $0.key == activeGroupID }
            inboxVersions = inboxVersions.filter { $0.key == activeGroupID }
        } else {
            messageCache.removeAll()
            messageCacheOrder.removeAll()
            unreadCache.removeAll()
            inboxSummaries.removeAll()
            inboxVersions.removeAll()
        }
    }
    func messages(_ id: UUID) -> [GroupMessage] {
        _ = revision
        return cachedMessages(id) ?? []
    }
    /// Paginated newest-first reader backed by `group-history` (does not decrypt full group history).
    /// Synchronous backfill is bounded per call; UI callers should use `historyPageAsync`.
    func historyPage(
        _ id: UUID, before: String? = nil, limit: Int = 50
    ) -> (messages: [GroupMessage], nextCursor: String?, hasMore: Bool) {
        _ = revision
        var backfillDone =
            (try? store.vault.readTransaction {
                try GroupsStore.isHistoryBackfillDoneInTransaction(store.vault, group: id)
            }) == true
        if !backfillDone {
            do {
                var chunks = 0
                while !backfillDone && chunks < 8 {
                    chunks += 1
                    backfillDone = try GroupsStore.backfillHistoryChunk(store.vault, group: id, chunkSize: 100)
                }
            } catch {
                backfillDone = false
            }
        }
        if backfillDone, let page = try? store.historyPageWithCursor(group: id, before: before, limit: limit) {
            return page
        }
        let all = cachedMessages(id) ?? []
        return (Array(all.suffix(limit).reversed()), nil, !backfillDone || all.count > limit)
    }
    /// Returns up to `limit` newest visible messages in chronological order without decrypting older history.
    func recentMessages(_ id: UUID, limit: Int = 25) -> [GroupMessage] {
        Array(historyPage(id, before: nil, limit: limit).messages.reversed())
    }
    /// Pure in-memory preference lookup safe for `View.body` (zero SQLite reads).
    func cachedPreferences(_ id: UUID) -> GroupLocalPreferences {
        _ = revision
        return preferencesCache[id] ?? .init()
    }
    func preferences(_ id: UUID) -> GroupLocalPreferences {
        _ = revision
        if let cached = preferencesCache[id] { return cached }
        let loaded = (try? store.preferences(id)) ?? .init()
        preferencesCache[id] = loaded
        return loaded
    }
    func unread(_ id: UUID) -> Int {
        _ = revision
        let version = store.inboxVersion(id)
        if let cached = unreadCache[id], cached.version == version {
            return cached.count
        }
        let count = (try? store.unread(id, account: account)) ?? 0
        unreadCache[id] = (version, count)
        return count
    }
    func markRead(_ id: UUID, visible: Set<UUID>) {
        guard !closed else { return }
        do {
            let prefs = try store.preferences(id)
            let hasManual = prefs.manual_unread
            let hasHeld =
                (try? store.vault.readTransaction {
                    try EtiquetteHoldStore.hasHeldMessagesInTransaction(
                        store.vault, conversationKey: EtiquetteHoldStore.groupConversationKey(id))
                }) == true
            guard !visible.isEmpty || !prefs.legacyReadIDs.isEmpty || hasManual || hasHeld else { return }
            var eligible: Set<UUID> = []
            for msgID in visible {
                guard let msg = try store.message(id, id: msgID),
                    msg.sender != account, msg.delivery == .received,
                    !prefs.isRead(id: msg.id, createdAt: msg.createdAt)
                else { continue }
                eligible.insert(msgID)
            }
            guard !eligible.isEmpty || !prefs.legacyReadIDs.isEmpty || hasManual || hasHeld else { return }
            try store.markRead(id, visible: eligible)
            DeferredAlertScheduler.cancelForGroup(account: account, groupID: id)
            if let refreshed = try? store.preferences(id) {
                recordPreferencesWrite(id, refreshed)
            } else {
                invalidatePreferencesCache(id)
            }
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    func markAllRead(_ id: UUID) {
        guard !closed else { return }
        do {
            try store.markAllRead(id)
            DeferredAlertScheduler.cancelForGroup(account: account, groupID: id)
            if let refreshed = try? store.preferences(id) {
                recordPreferencesWrite(id, refreshed)
            } else {
                invalidatePreferencesCache(id)
            }
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    func applyLocalPushLevel(_ id: UUID, _ level: GroupPushLevel) {
        guard !closed else { return }
        if let idx = groups.firstIndex(where: { $0.id == id }) {
            var updated = groups[idx]
            updated.push_level = level.rawValue
            if let saved = try? store.save(updated) {
                groups[idx] = saved
            } else {
                groups[idx] = updated
            }
        } else if let idx = departedGroups.firstIndex(where: { $0.id == id }) {
            var updated = departedGroups[idx]
            updated.push_level = level.rawValue
            departedGroups[idx] = updated
        }
    }
    func setMuted(_ id: UUID, _ muted: Bool) {
        guard !closed else { return }
        do {
            let updated = try store.updatePreferences(id) { $0.muted = muted }
            recordPreferencesWrite(id, updated)
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    func setArchived(_ id: UUID, _ archived: Bool) {
        guard !closed else { return }
        do {
            let updated = try store.updatePreferences(id) { prefs in
                var listPrefs = prefs.chatListPrefs
                ChatListRules.applyArchive(to: &listPrefs, archived: archived)
                prefs.archived = listPrefs.archived
                prefs.pinned_at_ms = listPrefs.pinned_at_ms
            }
            recordPreferencesWrite(id, updated)
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    func setManualUnread(_ id: UUID, _ unread: Bool) {
        guard !closed else { return }
        do {
            let updated = try store.updatePreferences(id) { $0.manual_unread = unread }
            recordPreferencesWrite(id, updated)
            revision += 1
        } catch { notice = Self.explanation(error) }
    }
    @discardableResult
    func togglePin(_ id: UUID, existingPinnedCount: Int, nowMs: Int64) -> ChatListPinDecision {
        guard !closed else { return .ok }
        var decision: ChatListPinDecision = .ok
        do {
            let updated = try store.updatePreferences(id) { prefs in
                var listPrefs = prefs.chatListPrefs
                decision = ChatListRules.applyPinToggle(
                    to: &listPrefs,
                    existingPinned: existingPinnedCount,
                    nowMs: nowMs
                )
                prefs.pinned_at_ms = listPrefs.pinned_at_ms
                prefs.archived = listPrefs.archived
            }
            if decision != .pinLimitReached {
                recordPreferencesWrite(id, updated)
                revision += 1
            }
        } catch { notice = Self.explanation(error) }
        return decision
    }
    func saveDraft(_ id: UUID, _ value: String) {
        do {
            let updated = try store.updatePreferences(id) { $0.draft = value }
            recordPreferencesWrite(id, updated)
        } catch { notice = Self.explanation(error) }
    }
    private func acquirePerformSlot() async -> Bool {
        if closed { return false }
        if !busy {
            busy = true
            return true
        }
        let waiterID = UUID()
        return await withTaskCancellationHandler {
            await withCheckedContinuation { (continuation: CheckedContinuation<Bool, Never>) in
                if self.closed {
                    continuation.resume(returning: false)
                    return
                }
                if !self.busy {
                    self.busy = true
                    continuation.resume(returning: true)
                    return
                }
                self.performWaiters.append((id: waiterID, continuation: continuation))
            }
        } onCancel: {
            Task { @MainActor [weak self] in
                guard let self, let idx = self.performWaiters.firstIndex(where: { $0.id == waiterID }) else { return }
                let removed = self.performWaiters.remove(at: idx)
                removed.continuation.resume(returning: false)
            }
        }
    }

    private func releasePerformSlot() {
        while !performWaiters.isEmpty {
            let next = performWaiters.removeFirst()
            if closed {
                next.continuation.resume(returning: false)
            } else {
                next.continuation.resume(returning: true)
                return
            }
        }
        busy = false
        if !closed && refreshAgain {
            refreshAgain = false
            Task { @MainActor [weak self] in await self?.refresh() }
        }
    }

    func refreshIfStale(minIntervalSeconds: TimeInterval = 15) async {
        guard !closed else { return }
        let nowUptime = ProcessInfo.processInfo.systemUptime
        if loaded, lastRefreshUptime > 0, nowUptime >= lastRefreshUptime,
            nowUptime - lastRefreshUptime < minIntervalSeconds
        {
            return
        }
        await refresh()
    }

    func refresh() async {
        guard !closed else { return }
        if busy {
            refreshAgain = true
            return
        }
        busy = true
        defer { releasePerformSlot() }
        do {
            let previousActiveIDs = Set(groups.map(\.id))
            let previousDepartedIDs = Set(departedGroups.map(\.id))
            let cachedByID = Dictionary(
                (groups + departedGroups).map { ($0.id, $0) },
                uniquingKeysWith: { _, latest in latest })
            let expectedPrefVersions = preferencesVersion
            let result = try await api.list()
            try Task.checkCancellation()
            guard !closed else { return }
            let nowMs = ServerClock.shared.effectiveServerNowMs()
            let certNowMs = ServerClock.shared.sealedCertCheckNowMs()
            let outcome = try await reconcileRefreshOffMainActor(
                rawGroups: result.groups, rawInvitations: result.invitations,
                previousActiveIDs: previousActiveIDs, previousDepartedIDs: previousDepartedIDs,
                cachedByID: cachedByID, nowMs: nowMs, certNowMs: certNowMs)
            guard !closed else { return }
            for departedID in outcome.newlyDeparted {
                v2.clearBootstrapState(groupID: departedID)
            }
            departedGroups = outcome.departedGroups
            groups = outcome.groups
            invitations = outcome.invitations
            unbootstrappedCache = outcome.unbootstrappedByID
            applyReloadedPreferences(
                outcome.preferencesByID,
                expectedVersions: expectedPrefVersions,
                validIDs: Set((outcome.groups + outcome.departedGroups).map(\.id)))
            loaded = true
            lastRefreshUptime = ProcessInfo.processInfo.systemUptime
            notice = nil
            revision += 1
        } catch is CancellationError {
            return
        } catch {
            if !ChatSession.isTransientSyncError(error) {
                notice = Self.explanation(error)
            }
        }
    }
    func put(_ raw: GroupSnapshot) throws {
        var value = raw
        GroupTitleCrypto.resolve(&value, in: store.vault)
        if value.title.isEmpty, let cached = snapshot(value.id)?.title, !cached.isEmpty {
            value.title = cached
        }
        try value.validate()
        let saved = try store.save(value)
        if !saved.isCompactSummary, saved.invitations.contains(where: { $0.invited_by == account }) {
            try? store.vault.transaction {
                try GroupsV2InviteAuth.recordAuthorizedInvitesFromSnapshotInTransaction(
                    store.vault, snapshot: saved, account: account)
            }
        }
        groups.removeAll { $0.id == saved.id }
        groups.append(saved)
        departedGroups.removeAll { $0.id == saved.id }
        try store.saveActiveIDs(Set(groups.map(\.id)))
        if unbootstrappedCache[saved.id] == nil {
            unbootstrappedCache[saved.id] =
                (try? store.vault.readTransaction {
                    try membership.currentInTransaction(saved.id) == nil
                }) ?? false
        }
        if preferencesCache[saved.id] == nil {
            preferencesCache[saved.id] = (try? store.preferences(saved.id)) ?? .init()
        }
        revision += 1
    }
    /// Durable immutable admission identity survives uncertain network outcomes.
    func operation(_ scope: String, body: [String: String], preferred: UUID? = nil) throws -> UUID {
        try store.vault.transaction {
            if let bytes = try store.vault.get("group-operation", scope) {
                let value = try JSONDecoder().decode([String: String].self, from: bytes)
                guard value.filter({ $0.key != "request_id" }) == body,
                    let id = value["request_id"].flatMap(UUID.init(uuidString:))
                else { throw GroupsFailure.retryRequiresReview }
                return id
            }
            let id = preferred ?? UUID()
            var value = body
            value["request_id"] = id.uuidString.lowercased()
            try store.vault.put("group-operation", scope, JSONEncoder().encode(value))
            return id
        }
    }
    func completed(_ scope: String) throws {
        try store.vault.transaction { try store.vault.remove("group-operation", scope) }
    }
    func perform<T>(suppressTransientNotice: Bool = false, _ action: () async throws -> T) async -> T? {
        guard await acquirePerformSlot() else { return nil }
        if !suppressTransientNotice { notice = nil }
        defer { releasePerformSlot() }
        do {
            let result = try await action()
            guard !closed else { return nil }
            return result
        } catch is CancellationError { return nil } catch {
            if !suppressTransientNotice || !ChatSession.isTransientSyncError(error) {
                notice = Self.explanation(error)
            }
            return nil
        }
    }
    func create(title: String, invitees: Set<UUID>, expected: UUID?) async -> GroupSnapshot? {
        await perform {
            let name = try GroupSelection.name(title), scope = "create"
            let id = try operation(scope, body: ["title": name], preferred: expected)
            guard expected == nil || expected == id else { throw GroupsFailure.retryRequiresReview }
            try store.saveCreationDraft(.init(title: name, selected: invitees, groupID: id))
            let titleKey = try store.vault.transaction {
                if let existing = try GroupTitleCrypto.loadRecordInTransaction(for: id, in: store.vault) {
                    return existing.key
                }
                let created = GroupTitleCrypto.newKey()
                try GroupTitleCrypto.saveKeyInTransaction(created, epoch: 1, for: id, in: store.vault)
                return created
            }
            let encryptedTitle = try GroupTitleCrypto.encrypt(name, keyData: titleKey)
            let initialMembers = invitees.subtracting([account])
            let value = try await api.create(
                id, encryptedTitle: encryptedTitle, initialMemberIDs: initialMembers)
            try membership.createdLocally(value, expectedID: id)
            unbootstrappedCache[id] = false
            try put(value)
            try completed(scope)
            return snapshot(id) ?? value
        }
    }
    @discardableResult func change(
        _ group: GroupSnapshot, method: String, suffix: String = "", fields: [String: String] = [:],
        titleKey: Data? = nil
    ) async -> Bool {
        if group.isV2,
            (method == "PATCH" && suffix.isEmpty) || suffix.hasPrefix("/members/")
        {
            return await changeV2(group, method: method, suffix: suffix, fields: fields, titleKey: titleKey)
        }
        return await perform {
            let scope = group.id.uuidString.lowercased() + suffix + method
            let plan: GroupMutationPlan = try store.vault.transaction {
                if let data = try store.vault.get("group-mutation", scope) {
                    let saved = try JSONDecoder().decode(GroupMutationPlan.self, from: data)
                    guard saved.method == method, saved.suffix == suffix,
                        (method == "PATCH" && fields["encrypted_title"] != nil
                            && saved.fields["encrypted_title"] != nil)
                            || (suffix == "/invitations" && fields["user_id"] == saved.fields["user_id"]
                                && fields["encrypted_title"] != nil && saved.fields["encrypted_title"] != nil)
                            || saved.fields == fields
                    else {
                        throw GroupsFailure.retryRequiresReview
                    }
                    return saved
                }
                guard
                    try !store.vault.ids("group-mutation").contains(where: {
                        $0.contains(group.id.uuidString.lowercased()) && $0 != scope
                    }),
                    try !store.vault.ids("group-join-plan").contains(where: {
                        $0.hasPrefix(group.id.uuidString.lowercased() + "/")
                    })
                else { throw GroupsFailure.retryRequiresReview }
                let old = try membership.currentInTransaction(group.id)
                if suffix.hasPrefix("/members/") {
                    guard old?.matches(group) == true else { throw GroupsFailure.unapprovedMembership }
                }
                let value = GroupMutationPlan(
                    group: group, request: UUID(), control: UUID(), method: method, suffix: suffix, fields: fields,
                    previous: old, titleKey: titleKey, originalDevice: api.originalDeviceID)
                try store.vault.put("group-mutation", scope, JSONEncoder().encode(value))
                return value
            }
            try checkOriginalDevice(plan.originalDevice)
            var fanout: GroupFanout?
            if let change = try plan.transition(actor: account) {
                for person in plan.group.members where person.id != account && person.device_id != nil {
                    guard !identityReview(person.id) else { throw GroupsFailure.identityChanged }
                    try await preparePeer(person.id)
                }
                let value = try controls.prepare(
                    id: plan.control, roster: plan.group, change: change,
                    now: ServerClock.shared.effectiveServerNowMs())
                fanout = value
            }
            try rememberMutation(plan, scope: scope, fanout: fanout)
            let result = try await api.change(
                plan.group, method: plan.method, suffix: plan.suffix, request: plan.request, fields: plan.fields,
                control: fanout)
            try completeMutation(
                plan: plan, scope: scope, fanout: fanout, snapshot: result.snapshot,
                accepted: result.control_acceptance)
            return true
        } ?? false
    }
    func rename(_ group: GroupSnapshot, title: String) async -> Bool {
        do {
            let name = try GroupSelection.name(title)
            let newKey = GroupTitleCrypto.newKey()
            let encrypted = try GroupTitleCrypto.encrypt(name, keyData: newKey)
            return await change(
                group, method: "PATCH", fields: ["encrypted_title": encrypted.base64EncodedString()], titleKey: newKey)
        } catch {
            notice = Self.explanation(error)
            return false
        }
    }
    func invite(_ group: GroupSnapshot, person: UUID) async -> Bool {
        var fields = ["user_id": person.uuidString.lowercased()]
        do {
            if let record = try GroupTitleCrypto.loadRecord(for: group.id, in: store.vault) {
                try await preparePeer(person)
                let pkg = GroupInviteTitlePackage(
                    group_id: group.id, epoch: group.epoch, title: group.title, title_key: record.key)
                guard
                    let sealed = try crypto.messagingCore.encryptOpaqueSealed(
                        try JSONEncoder().encode(pkg), for: person,
                        now: ServerClock.shared.effectiveServerNowMs(),
                        certNow: ServerClock.shared.sealedCertCheckNowMs())
                else {
                    throw GroupsFailure.retryRequiresReview
                }
                fields["encrypted_title"] = sealed.base64EncodedString()
            }
        } catch {
            notice = Self.explanation(error)
            return false
        }
        let ok = await change(group, method: "POST", suffix: "/invitations", fields: fields)
        if ok {
            try? store.vault.transaction {
                try GroupsV2InviteAuth.recordAuthorizedInviteInTransaction(
                    store.vault, groupID: group.id, userID: person)
            }
        }
        return ok
    }
    func answer(_ invitation: GroupInvitation, accept: Bool) async {
        _ = await perform {
            let scope = "answer/" + invitation.id.uuidString.lowercased()
            let request = try operation(scope, body: ["accept": String(accept), "epoch": String(invitation.epoch)])
            if let value = try await api.answer(invitation, accept: accept, request: request) {
                if accept {
                    try store.vault.transaction {
                        try GroupsMembership.resetAuthorizationForRejoinInTransaction(
                            vault: store.vault, core: crypto.messagingCore, groupID: value.id)
                    }
                    v2.clearBootstrapState(groupID: value.id)
                    unbootstrappedCache[value.id] = true
                }
                try put(value)
                if accept && value.isV2 {
                    let sentBootstrap = await v2.requestBootstrapIfNeeded(for: value, force: true)
                    if sentBootstrap { revision += 1 }
                }
            }
            invitations.removeAll { $0.id == invitation.id }
            try completed(scope)
            return true
        }
    }
    func leave(_ group: GroupSnapshot) async -> Bool {
        let scope = "leave/" + group.id.uuidString.lowercased()
        let needsRecoverLeave =
            (try? store.vault.readTransaction {
                guard try store.vault.get("group-mutation", scope) == nil else { return false }
                let hasConflict =
                    try store.vault.get("group-membership-conflict", group.id.uuidString.lowercased()) != nil
                guard let approved = try membership.currentInTransaction(group.id) else { return true }
                if hasConflict { return true }
                return !group.isCompactSummary && !approved.matches(group)
            }) == true
        if needsRecoverLeave {
            return await recoverLeave(group)
        }
        if group.isV2 {
            return await leaveV2(group)
        }
        return await perform {
            let plan: GroupMutationPlan = try store.vault.transaction {
                if let data = try store.vault.get("group-mutation", scope) {
                    return try JSONDecoder().decode(GroupMutationPlan.self, from: data)
                }
                guard
                    try !store.vault.ids("group-mutation").contains(where: {
                        $0.contains(group.id.uuidString.lowercased()) && $0 != scope
                    }),
                    try !store.vault.ids("group-join-plan").contains(where: {
                        $0.hasPrefix(group.id.uuidString.lowercased() + "/")
                    })
                else { throw GroupsFailure.retryRequiresReview }
                guard let previous = try membership.currentInTransaction(group.id), previous.matches(group),
                    previous.members.first(where: { $0.user_id == account })?.role != .owner
                        || previous.members.count == 1
                else { throw GroupsFailure.noPermission }
                let value = GroupMutationPlan(
                    group: group, request: UUID(), control: UUID(), method: "POST", suffix: "/leave", fields: [:],
                    previous: previous, originalDevice: api.originalDeviceID)
                try store.vault.put("group-mutation", scope, JSONEncoder().encode(value))
                return value
            }
            try checkOriginalDevice(plan.originalDevice)
            guard let change = try plan.transition(actor: account) else { throw GroupsFailure.unapprovedMembership }
            for member in plan.group.members where member.id != account && member.device_id != nil {
                guard !identityReview(member.id) else { throw GroupsFailure.identityChanged }
                try await preparePeer(member.id)
            }
            let fanout = try controls.prepare(
                id: plan.control, roster: plan.group, change: change,
                now: ServerClock.shared.effectiveServerNowMs())
            try rememberMutation(plan, scope: scope, fanout: fanout)
            let accepted = try await api.leave(plan.group, request: plan.request, control: fanout)
            try completeMutation(plan: plan, scope: scope, fanout: fanout, snapshot: nil, accepted: accepted)
            DeferredAlertScheduler.cancelForGroup(account: account, groupID: group.id)
            cancelPendingSends(for: group.id)
            return true
        } ?? false
    }
    func recoverLeave(_ group: GroupSnapshot) async -> Bool {
        // Cancel any in-flight retry for this group before waiting on `perform()` so
        // explicit departure never stalls behind a doomed send to a mismatched epoch.
        cancelPendingSends(for: group.id)
        return await perform {
            let approved = try membership.current(group.id)
            let hasConflict = hasMembershipConflict(group.id)
            let mismatched = approved.map { !group.isCompactSummary && !$0.matches(group) } ?? false
            guard approved == nil || hasConflict || mismatched else {
                throw GroupsFailure.noPermission
            }
            let scope = "recover-leave/" + group.id.uuidString.lowercased()
            let requestID = try operation(scope, body: ["epoch": String(group.epoch)])
            try await api.recoverLeave(group, request: requestID)
            var active = Set(groups.map(\.id))
            active.remove(group.id)
            let cancelledReminders = try store.vault.transaction {
                try store.saveActiveIDsInTransaction(active)
                try store.vault.remove("group-operation", scope)
                try GroupsMembership.resetAuthorizationForRejoinInTransaction(
                    vault: store.vault, core: crypto.messagingCore, groupID: group.id)
                return try GroupsStore.purgeDerivedIndexesInTransaction(store.vault, group: group.id)
            }
            if !cancelledReminders.isEmpty {
                MessageReminderScheduler.cancel(identifiers: cancelledReminders)
            }
            DeferredAlertScheduler.cancelForGroup(account: account, groupID: group.id)
            v2.clearBootstrapState(groupID: group.id)
            cancelPendingSends(for: group.id)
            invalidatePreferencesCache(group.id)
            try reloadSavedGroups()
            return true
        } ?? false
    }
    func sendResyncToMember(group groupID: UUID, target: UUID) async -> Bool {
        if snapshot(groupID)?.isV2 == true {
            return await resyncMemberV2(group: groupID, target: target)
        }
        return await perform {
            guard target != account else { throw GroupsFailure.noPermission }
            let roster = try await api.detail(groupID)
            try put(roster)
            guard let previous = try membership.current(groupID), previous.matches(roster),
                previous.contains(target)
            else { throw GroupsFailure.unapprovedMembership }
            guard let targetMember = roster.members.first(where: { $0.id == target }),
                targetMember.device_id != nil
            else { throw GroupsFailure.membershipChanged }
            let titleKey = try GroupTitleCrypto.loadRecord(for: groupID, in: store.vault)?.key
            let change = GroupRosterTransition(
                actor_id: account, action: .resync, target_id: target, from_revision: previous.revision,
                to_revision: previous.revision, server_epoch: roster.epoch, previous_members: previous.members,
                members: previous.members, title_key: titleKey)
            _ = try change.validated(group: groupID, previous: previous, authenticatedSender: account)
            for member in roster.members where member.id != account && member.device_id != nil {
                guard !identityReview(member.id) else { throw GroupsFailure.identityChanged }
                try await preparePeer(member.id)
            }
            let fanout = try controls.prepare(
                id: UUID(), roster: roster, change: change, now: ServerClock.shared.effectiveServerNowMs())
            do {
                let accepted = try await api.sendControl(fanout)
                try store.vault.transaction {
                    try controls.acceptedInTransaction(accepted, fanout: fanout)
                    try controls.reconciledInTransaction(fanout)
                }
            } catch {
                try? controls.reconciled(fanout)
                throw error
            }
            revision += 1
            return true
        } ?? false
    }
    func cancelPendingSends(for groupID: UUID) {
        let matching = inFlightSendGroups.compactMap { msgID, gid in gid == groupID ? msgID : nil }
        for msgID in matching {
            inFlightSendTasks.removeValue(forKey: msgID)?.cancel()
            inFlightSendGroups.removeValue(forKey: msgID)
        }
        pendingRetryChain.removeValue(forKey: groupID)?.task.cancel()
    }

    func waitForPendingSends() async {
        while !inFlightSendTasks.isEmpty {
            let batch = Array(inFlightSendTasks.values)
            for task in batch { await task.value }
        }
    }

    func close() {
        closed = true
        closedState.withLock { $0 = true }
        if ownsVaultWork {
            vaultWork.invalidate()
        }
        refreshAgain = false
        syncGroupsAgain = false
        lastSKDMPollUptime = 0
        lastBroadcastSyncUptime.removeAll()
        for task in inFlightSendTasks.values { task.cancel() }
        inFlightSendTasks.removeAll()
        inFlightSendGroups.removeAll()
        for entry in pendingRetryChain.values { entry.task.cancel() }
        pendingRetryChain.removeAll()
        let waiting = performWaiters
        performWaiters.removeAll()
        for entry in waiting {
            entry.continuation.resume(returning: false)
        }
        recoveryReview = nil
        arrivals.removeAll()
        v2.close()
        messageCache.removeAll()
        messageCacheOrder.removeAll()
        unreadCache.removeAll()
        unbootstrappedCache.removeAll()
        preferencesCache.removeAll()
        preferencesVersion.removeAll()
        inboxSummaries.removeAll()
        inboxVersions.removeAll()
        Self.activeInstances.removeValue(forKey: ObjectIdentifier(self))
        groups = []
        departedGroups = []
        invitations = []
        notice = nil
    }
    static func explanation(_ error: Error) -> String {
        if let storageMessage = ChatSession.storageExplanation(error) {
            return storageMessage
        }
        if let failure = error as? ServiceFailure {
            if failure.code == "peer_identity_review_required" {
                return String(
                    localized: "Someone’s encryption identity changed. Review their encryption details before sending."
                )
            }
            if let shared = VipiErrorCopy.message(for: failure, context: .group) {
                return shared
            }
        }
        switch error {
        case GroupsFailure.reactionsUnavailable:
            return String(localized: "Everyone in the group needs an updated app to use reactions.")
        case GroupsFailure.unapprovedMembership:
            return String(
                localized:
                    "The people in this group haven’t been confirmed securely. Ask an existing admin to approve the change before sending."
            )
        case GroupsFailure.holdCapacity:
            return String(
                localized:
                    "Saved messages need review before more can be opened. Review waiting messages in Group info, then try again."
            )
        case GroupsFailure.noPermission:
            return String(
                localized:
                    "Review the group roles. If you’re the owner, transfer ownership before leaving. Resume any pending change before starting another."
            )
        case GroupsFailure.invalidName: return String(localized: "Give your group a name with 1–80 characters.")
        case GroupsFailure.groupFull: return String(localized: "This group has reached its member limit.")
        case GroupsFailure.membershipChanged:
            return String(
                localized: "The people or settings in this group changed. Review Group info and send again."
            )
        case GroupsFailure.identityChanged:
            return String(
                localized: "Someone’s encryption identity changed. Review their encryption details before sending."
            )
        case GroupsFailure.notMember:
            return String(localized: "You’re no longer in this group. Your saved messages remain on this device.")
        case GroupsFailure.invalidMessage: return String(localized: "Write a message up to 32 KB before sending.")
        case GroupsFailure.retryRequiresReview:
            return String(
                localized: "An earlier change hasn’t been confirmed. Retry that exact change before making another."
            )
        default:
            return String(
                localized:
                    "Couldn’t connect. Your messages and draft are saved on this device. Try again when you’re online."
            )
        }
    }
}
