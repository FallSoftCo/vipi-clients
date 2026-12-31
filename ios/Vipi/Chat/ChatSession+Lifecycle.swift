import Foundation
import os
import VipiCore

extension ChatSession {
    func openGroups(_ vault: MessageVault, core: MessagingCore) throws {
        guard groups == nil else { return }
        let store = GroupsStore(vault: vault)
        groups = try GroupsSession(
            account: vault.account, api: GroupsAPI(transport: GroupTransport(self), device: core.device), store: store,
            crypto: GroupsCrypto(vault: vault, core: core, store: store),
            preparePeer: { [weak self] peer in
                guard let self, self.ready, !self.closed, !self.blockedPeers.contains(peer),
                    !self.changedIdentities.contains(peer), let core = self.core
                else { throw GroupsFailure.identityChanged }
                try await self.establish(peer)
                try await self.ensureSenderCertificate(core)
            }, identityReview: { [weak self] peer in self?.changedIdentities.contains(peer) ?? true },
            committed: { [weak self] message in
                guard let self, !self.closed else { return }
                if !self.isInBackground && !self.backgroundGate.isInBackground {
                    self.translationFor(.group(message.groupID))?.warmStored(id: message.renderID) { [weak self] in
                        guard let self, !self.isInBackground, !self.backgroundGate.isInBackground else { return nil }
                        return self.groups?.messageOriginal(message.id, group: message.groupID)
                    }
                    CustomSoundStore.scheduleGroupSoundHydration(groupID: message.groupID, chat: self)
                }
                let isHeldGroupMessage = message.heldUntilMs.map { $0 > self.now } ?? false
                if let groups = self.groups,
                    message.sender != groups.account, message.delivery == .received,
                    !message.isNonTimelineEvent, message.silent != true, !isHeldGroupMessage,
                    !self.isInBackground, !self.backgroundGate.isInBackground
                {
                    let pushMuted = groups.snapshot(message.groupID)?.resolvedPushLevel == .muted
                    if var prefs = groups.preferencesCache[message.groupID]
                        ?? (try? groups.store.preferences(message.groupID)),
                        prefs.archived && !prefs.muted && !pushMuted
                    {
                        prefs.archived = false
                        groups.recordPreferencesWrite(message.groupID, prefs)
                        groups.revision += 1
                    }
                    if !message.isNonTimelineEvent {
                        groups.notifyInboxSummaryChanged(for: message.groupID)
                    }
                }
                if !isHeldGroupMessage && message.silent != true {
                    self.offerGroupPreview(message)
                }
            },
            blockedPeersProvider: { [weak self] in self?.blockedPeers ?? [] },
            uploadGroupAttachments: { [weak self] manifests in
                guard let self, let core = self.core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
                try await self.uploadAttachments(manifests, core: core)
            },
            vaultWork: vaultWork,
            ownsVaultWork: false)
        groups?.v2.onPeerIdentityChanged = { [weak self] peer in
            guard let self, !self.closed else { return }
            self.changedIdentities.insert(peer)
            self.invalidatePeerTrustDerivedCaches(peer)
            self.voiceCalls?.terminateCallIfPeer(peer, reason: .failed)
            if let vault = self.vault {
                _ = try? vault.transaction {
                    try EtiquetteHoldStore.clearConversationInTransaction(
                        vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
                }
                DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
            }
        }
        groups?.activeGroupIDProvider = { [weak self] in
            if case .group(let groupID) = self?.activeConversation { return groupID }
            return nil
        }
        let gate = backgroundGate
        groups?.shouldAbortInboxRefresh = { gate.isInBackground }
    }
    func open(_ value: ChatProfile) throws {
        try ensureOpen()
        if let profile, profile.id != value.id { throw AuthenticationManager.SessionFailure.accountChanged }
        if vault == nil {
            let store = try MessageVault(account: value.id)
            vault = store
            core = try MessagingCore(vault: store)
            history = try ConversationHistory(vault: store)
            configureActivity(store)
            let opened = try store.readTransaction {
                let deviceBytes = Data(core!.device.id.uuidString.lowercased().utf8)
                let previewsOut = try store.notificationConsent() != nil
                let previewsIn = try store.get("local", "foreground-previews") == Data([1])
                let isReady = try store.get("local", "registered-device") == deviceBytes
                let hasPendingReplace = try store.get("local", "replacement-consent") == deviceBytes
                var loadedContacts: [UUID: ChatProfile] = [:]
                for key in try store.ids("contact") {
                    guard let data = try store.get("contact", key) else { continue }
                    let contact = try JSONDecoder().decode(ChatProfile.self, from: data)
                    loadedContacts[contact.id] = contact
                }
                var loadedContactFetchedAt: [UUID: Int64] = [:]
                for key in try store.ids("contact-fetched-at") {
                    guard let peerID = UUID(uuidString: key),
                        let data = try store.get("contact-fetched-at", key),
                        let raw = String(data: data, encoding: .utf8),
                        let ts = Int64(raw)
                    else { continue }
                    loadedContactFetchedAt[peerID] = ts
                }
                var loadedImported: [UUID: HistoryBackupPeer] = [:]
                for key in try store.ids("imported-peer") {
                    guard let bytes = try store.get("imported-peer", key) else { continue }
                    let value = try JSONDecoder().decode(HistoryBackupPeer.self, from: bytes)
                    loadedImported[value.id] = value
                }
                let changed = Set(
                    try store.ids("identity-change").compactMap { id -> UUID? in
                        guard let marker = try store.get("identity-change", id),
                            marker != SignalKeys.acceptedUnverifiedMarker
                        else { return nil }
                        return UUID(uuidString: id)
                    })
                let blocked = Set(try store.ids("blocked").compactMap(UUID.init(uuidString:)))
                let listPrefs = try ChatListPreferencesStore.loadAllDirectInTransaction(store)
                return (
                    previewsOut, previewsIn, isReady, hasPendingReplace, loadedContacts, loadedContactFetchedAt,
                    loadedImported, changed, blocked, listPrefs
                )
            }
            previewsOutsideApp = opened.0
            previewsWhileOpen = opened.1
            ready = opened.2
            hasPendingDeviceReplacement = opened.3
            contacts = opened.4
            contactFetchedAtMs = opened.5
            importedPeers = opened.6
            changedIdentities = opened.7
            blockedPeers = opened.8
            directListPrefs = opened.9
        }
        if let vault {
            AttachmentRepository.registerProtectedBlobIDsProvider(for: value.id) { [weak vault] in
                guard let vault else { return [] }
                return ChatSession.protectedOutboxBlobIDs(in: vault)
            }
            let quota = immersionQuota ?? ImmersionQuotaCoordinator()
            let gate = backgroundGate
            quota.bind(
                vault: vault,
                accountID: value.id,
                transport: api,
                isGuest: isGuestAccount,
                shouldAbortVaultIO: { gate.isInBackground }
            )
            immersionQuota = quota
            try? saveNotificationLanguage(in: vault)
            translationOwner?.attachCache(vault)
            translationOwner?.attachQuotaCoordinator(quota)
            for owner in translationOwners.values {
                owner.attachCache(vault)
                owner.attachQuotaCoordinator(quota)
            }
            conversationLanguages = (try? ConversationLanguageStore(vault: vault).all()) ?? [:]
            installNSECommitObserverIfNeeded()
        }
        profile = value
        needsProfile = false
        try KeychainStore.save(JSONEncoder().encode(value), account: cacheKey)
        try reload()
        reconcileTimezoneTravelIfNeeded()
        reconcileDueDeferredAlerts()
        replayTranslations()
    }
    @discardableResult func ensureVoiceCalls() -> VoiceCallController {
        if let existing = voiceCalls { return existing }
        let created = VoiceCallController(chat: self)
        voiceCalls = created
        return created
    }
    func installNSECommitObserverIfNeeded() {
        guard nseCommitObserverToken == nil, !closed else { return }
        NotificationAccess.ensureNSECommitObserverRegistered()
        nseCommitObserverToken = NotificationCenter.default.addObserver(
            forName: NotificationAccess.nseCommittedNotificationName,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                await self?.handleNSEVaultCommit()
            }
        }
    }

    func handleNSEVaultCommit() async {
        guard !closed, !isInBackground, vault != nil else { return }
        let gate = backgroundGate
        try? await reloadAsync(abortIfBackgrounded: true)
        guard !closed, !isInBackground else { return }
        if let core {
            _ = try? await drainPendingSealedReceiptsIfPossible(core: core)
        }
        guard !closed, !isInBackground, let groups, !groups.closed else { return }
        await groups.reloadSavedGroupsAsync(shouldAbort: { gate.isInBackground })
        guard !closed, !isInBackground, !groups.closed else { return }
        for group in groups.groups {
            groups.store.invalidateInbox(group.id)
        }
        groups.revision += 1
    }

    func configureGuestSession(_ record: GuestSessionRecord?) {
        guard let record else {
            isGuestAccount = false
            guestOrigin = nil
            guestAllowedPeerID = nil
            guestCapReached = false
            guestExpired = false
            return
        }
        isGuestAccount = true
        guestOrigin = record.origin
        guestAllowedPeerID = record.allowedPeerID
        guestOutboundCount = max(0, record.outboundCount)
        guestOutboundCap = max(1, record.outboundCap)
        guestExpiresAt = record.expiresAt
        guestCapReached = guestOutboundCount >= guestOutboundCap
        guestExpired = record.isExpired()
    }

    func markGuestCapReachedLocally(count: Int? = nil) {
        guard isGuestAccount else { return }
        let safeCap = max(1, guestOutboundCap)
        guestOutboundCount = max(guestOutboundCount, count ?? safeCap)
        guestCapReached = true
        onGuestCapReached?(guestOutboundCount)
    }

    func refreshGuestOutboundCountAsync(peer: UUID) async {
        guard isGuestAccount, let vault, !closed else { return }
        guard
            let localCount = await GuestVaultStore.countNonFailedOutgoingMessagesAsync(
                vault: vault,
                peer: peer,
                runner: vaultWork,
                backgroundGate: backgroundGate
            ),
            !closed, self.vault === vault
        else { return }
        let effective = effectiveGuestOutboundCount(
            serverCount: guestOutboundCount,
            localNonFailedOutgoingCount: localCount,
            cap: guestOutboundCap
        )
        guestOutboundCount = effective
        if effective >= max(1, guestOutboundCap) {
            guestCapReached = true
            onGuestCapReached?(effective)
        }
    }

    func openAuthenticatedProfile(_ response: AuthenticatedChatProfile) throws {
        var resolvedProfile = response.profile
        resolvedProfile.onboarding_state = response.onboardingState.rawValue
        try open(resolvedProfile)
        onboardingState = response.onboardingState
        needsIdentitySetup = response.onboardingState.requiresIdentitySetup
        nextUsernameChangeAt = response.nextUsernameChangeAt
        if response.isGuest {
            isGuestAccount = true
            immersionQuota?.updateGuestState(true)
            if let origin = response.guestOrigin { guestOrigin = origin }
            if let peerID = response.guestAllowedPeerID { guestAllowedPeerID = peerID }
            if let cap = response.guestOutboundCap, cap > 0 { guestOutboundCap = cap }
            if let count = response.guestOutboundCount {
                guestOutboundCount = effectiveGuestOutboundCount(
                    serverCount: count,
                    localNonFailedOutgoingCount: guestOutboundCount,
                    cap: guestOutboundCap
                )
            }
            if let expires = response.guestExpiresAt { guestExpiresAt = expires }
            if guestOutboundCount >= max(1, guestOutboundCap) {
                guestCapReached = true
                onGuestCapReached?(guestOutboundCount)
            }
            onGuestMeUpdated?(response)
            closeGroups()
            return
        }
        isGuestAccount = false
        immersionQuota?.updateGuestState(false)
        guestCapReached = false
        guestExpired = false
        if response.pushRegistered == false {
            serverReportedPushUnregistered = true
            onPushRegistrationRetired?()
        }
        if response.voipPushRegistered == false {
            serverReportedVoipPushUnregistered = true
            onVoipPushRegistrationRetired?()
        }
        if response.supportsGroups, let vault, let core {
            let wasClosed = groups == nil
            (api as? ServiceClient)?.advertisedGroupProtocolVersion = response.groupProtocolVersion
            try openGroups(vault, core: core)
            groups?.negotiatedProtocolVersion = response.groupProtocolVersion
            if wasClosed, ready {
                Task { @MainActor [weak self] in
                    guard let self, !self.closed else { return }
                    await self.groups?.refresh()
                }
            }
        } else {
            closeGroups()
        }
    }
    func closeGroups() {
        groups?.close()
        groups = nil
    }
    func reload() throws {
        threads = try history?.threads() ?? []
        if let vault {
            let loadedState = try vault.readTransaction {
                let classified = try MessageRequests.classifyPeersInTransaction(
                    vault, threads: threads, blocked: blockedPeers, memoize: false)
                let listPrefs = try ChatListPreferencesStore.loadAllDirectInTransaction(vault)
                return (classified.accepted, classified.pending, listPrefs)
            }
            acceptedPeers = loadedState.0
            pendingRequestPeers = loadedState.1
            directListPrefs = loadedState.2
        } else {
            acceptedPeers = []
            pendingRequestPeers = []
            directListPrefs = [:]
        }
        revision += 1
    }

    /// Executes `reload()` read-only SQLite queries off the main thread so foreground resume
    /// and sync completion never block the UI thread behind WAL/NSE contention.
    func reloadAsync(abortIfBackgrounded: Bool = false) async throws {
        guard !closed, !(abortIfBackgrounded && isInBackground) else { return }
        let history = self.history
        let vault = self.vault
        let blocked = self.blockedPeers
        let runner = vaultWork
        let gate = backgroundGate
        let generation = runner.currentGeneration
        let loaded:
            (
                threads: [ChatThread], accepted: Set<UUID>, pending: Set<UUID>,
                listPrefs: [UUID: ChatListPrefs]
            )? = try await runner.run(
                expectedGeneration: generation
            ) {
                guard !(abortIfBackgrounded && gate.isInBackground) else { return nil }
                let loadedThreads = try history?.threads() ?? []
                if let vault {
                    guard !(abortIfBackgrounded && gate.isInBackground) else { return nil }
                    let snapshot = try vault.readTransaction {
                        let classified = try MessageRequests.classifyPeersInTransaction(
                            vault, threads: loadedThreads, blocked: blocked, memoize: false)
                        let prefs = try ChatListPreferencesStore.loadAllDirectInTransaction(vault)
                        return (classified.accepted, classified.pending, prefs)
                    }
                    return (loadedThreads, snapshot.0, snapshot.1, snapshot.2)
                }
                return (loadedThreads, [], [], [:])
            }
        guard !closed, !(abortIfBackgrounded && isInBackground), let loaded, self.vault === vault else { return }
        threads = loaded.threads
        acceptedPeers = loaded.accepted
        pendingRequestPeers = loaded.pending
        directListPrefs = loaded.listPrefs
        revision += 1
    }

    var hasActiveVoiceCall: Bool {
        voiceCalls?.activeCall != nil || voiceCalls?.hasPendingPushKitCall == true
    }

    /// Runs `PRAGMA wal_checkpoint(TRUNCATE)` and closes the main app's SQLite handle on
    /// `.background` when idle and no voice call is active, eliminating `0xdead10cc` kills
    /// and WAL/SHM bloat against NSE's 24 MB ceiling.
    func prepareForBackgroundSuspension() {
        isInBackground = true
        backgroundGate.isInBackground = true
        outboxRetryTask?.cancel()
        outboxRetryTask = nil
        badgeReconcileTask?.cancel()
        badgeReconcileTask = nil
        if translationReplay != nil {
            needsTranslationReplayResume = true
        }
        translationReplay?.cancel()
        translationReplay = nil
        for owner in translationOwners.values {
            owner.pauseForBackground()
        }
        if let translationOwner, !translationOwners.values.contains(where: { $0 === translationOwner }) {
            translationOwner.pauseForBackground()
        }
        activity?.pauseForBackground()
        stopNetworkMonitor()
        if !hasActiveVoiceCall {
            events?.stop()
        }
        scheduleBackgroundSuspensionIfIdle()
    }

    /// Stops `/v1/events` WebSocket once a call finishes while the app is still backgrounded.
    func stopEventsIfBackgroundedAndIdle() {
        guard isInBackground, !hasActiveVoiceCall else { return }
        events?.stop()
    }

    /// Keeps `/v1/events` WebSocket running for Lock-Screen / background PushKit calls so ICE
    /// candidates, hangup, and renegotiation signals arrive in real time.
    func startEventsForActiveCallIfNeeded() {
        guard hasActiveVoiceCall, ready, !needsReauthentication, !closed,
            let core, let api = api as? ServiceClient
        else { return }
        ensureEventsStream(core: core, api: api)
        events?.start()
    }

    func cancelPendingBackgroundSuspension() {
        isInBackground = false
        backgroundGate.isInBackground = false
        backgroundSuspendTask?.cancel()
        backgroundSuspendTask = nil
        activity?.resumeFromBackground()
        for owner in translationOwners.values {
            owner.resumeForegroundTranslations()
        }
        if let translationOwner, !translationOwners.values.contains(where: { $0 === translationOwner }) {
            translationOwner.resumeForegroundTranslations()
        }
        if needsTranslationReplayResume && !closed {
            needsTranslationReplayResume = false
            replayTranslations()
        }
        persistPendingChatFeaturesIfNeeded()
        reconcileTimezoneTravelIfNeeded()
        reconcileDueDeferredAlerts()
        if !closed, let quota = immersionQuota {
            quota.flushPendingVaultPersistIfNeeded()
            if ready, !isGuestAccount {
                Task { @MainActor [weak quota] in
                    await quota?.refreshEntitlements()
                }
            }
        }
    }

    func scheduleBackgroundSuspensionIfIdle(skipCheckpoint: Bool = false) {
        guard isInBackground, !closed, !syncing, !historyBusy, !quickReplyActive, !hasActiveVoiceCall,
            let vault, vault.isHandleOpen
        else { return }
        backgroundSuspendTask?.cancel()
        let leaseExpired = OSAllocatedUnfairLock(initialState: false)
        let lease =
            backgroundLeaseFactory?("vipi-vault-background-checkpoint")
            ?? BackgroundTaskLease(name: "vipi-vault-background-checkpoint")
        let gate = backgroundGate
        let logger = Logger(subsystem: "co.fallsoft.vipi", category: "vault")
        let created = Task { @MainActor [weak self] in
            defer {
                lease.end()
                if self?.backgroundSuspendTask?.isCancelled == false {
                    self?.backgroundSuspendTask = nil
                }
            }
            guard let self, !Task.isCancelled || leaseExpired.withLock({ $0 }),
                self.isInBackground, !self.closed, !self.syncing, !self.historyBusy,
                !self.hasActiveVoiceCall
            else { return }
            let checkpointTask = Task.detached(priority: .userInitiated) {
                guard gate.isInBackground else { return }
                do {
                    try vault.checkpointAndSuspend(
                        passive: true,
                        shouldAbort: { !gate.isInBackground },
                        skipCheckpoint: {
                            skipCheckpoint || Task.isCancelled || lease.hasExpired || lease.wasLeaseDenied
                                || leaseExpired.withLock { $0 }
                        })
                } catch {
                    let errSummary = MessageVault.nonPIILogDescription(error)
                    logger.error(
                        "background_suspend_checkpoint_failed error=\(errSummary, privacy: .public)")
                }
            }
            await withTaskCancellationHandler {
                await checkpointTask.value
            } onCancel: {
                checkpointTask.cancel()
            }
        }
        lease.setExpirationHandler {
            leaseExpired.withLock { $0 = true }
            created.cancel()
        }
        backgroundSuspendTask = created
    }
    func start() async {
        guard !busy, !closed else { return }
        busy = true
        notice = nil
        var didPreMeCellRefresh = false
        do {
            // Brand-new-device traveling sign-in: resolve home cell affinity BEFORE GET /v1/me,
            // PUT /v1/me, or device provisioning so the very first account call lands on home cell.
            if let client = api as? ServiceClient,
                client.endpoint == ServiceClient.defaultBaseURL,
                CellRoutingStore.pinnedHomeCellURL() == nil
            {
                didPreMeCellRefresh = true
                let nowUptime = ProcessInfo.processInfo.systemUptime
                cellRefreshInFlight = true
                lastCellRefreshUptime = nowUptime
                let outcome: ServiceClient.CellAffinityOutcome
                do {
                    defer { cellRefreshInFlight = false }
                    outcome = await client.refreshHomeCellAffinity(
                        device: core?.device,
                        shouldCommit: { [weak self] in self?.closed == false }
                    )
                }
                try Task.checkCancellation()
                guard !closed else {
                    busy = false
                    return
                }
                restartEventsStreamIfPinned(outcome, client: client)
            }
            let value: AuthenticatedChatProfile = try await request("GET", "/v1/me", device: core?.device)
            try openAuthenticatedProfile(value)
            authenticationRecovery.authenticated()
            try await provision()
        } catch let error as ServiceFailure where error.code == "profile_required" {
            closeGroups()
            if signInSeed.shouldAutoProvision {
                needsProfile = false
                await autoProvisionAppleProfile()
            } else {
                needsProfile = true
            }
        } catch is CancellationError {} catch { notice = Self.explanation(error) }
        busy = false
        if ready {
            if !didPreMeCellRefresh || CellRoutingStore.pinnedHomeCellURL() == nil {
                refreshHomeCellAffinityBestEffort()
            }
            if !isGuestAccount {
                if let quota = immersionQuota {
                    Task { @MainActor [weak quota] in
                        await quota?.refreshEntitlements()
                    }
                }
                if serverReportedPushUnregistered {
                    await PushNotifications.shared.recoverRetiredRegistration(for: self)
                }
                if serverReportedVoipPushUnregistered {
                    await PushKitBridge.shared.recoverRetiredRegistration(for: self)
                }
            }
            await synchronize()
        }
    }

    @MainActor
    func restartEventsStreamIfPinned(_ outcome: ServiceClient.CellAffinityOutcome, client: ServiceClient) {
        guard !closed, let core else { return }
        if case .pinned = outcome, let existing = events {
            existing.stop()
            events = nil
            if ready, !needsReauthentication, !isInBackground || hasActiveVoiceCall {
                ensureEventsStream(core: core, api: client)
                events?.start()
            }
        }
    }

    func refreshHomeCellAffinityBestEffort(
        nowUptime: TimeInterval = ProcessInfo.processInfo.systemUptime,
        ignoreCooldown: Bool = false
    ) {
        guard !closed, let core, let client = api as? ServiceClient,
            client.endpoint == ServiceClient.defaultBaseURL
        else { return }
        guard !cellRefreshInFlight else { return }
        if !ignoreCooldown,
            lastCellRefreshUptime.isFinite,
            nowUptime >= lastCellRefreshUptime,
            nowUptime - lastCellRefreshUptime < Self.cellRefreshRetryCooldownSeconds
        {
            return
        }
        cellRefreshInFlight = true
        lastCellRefreshUptime = nowUptime
        let device = core.device
        Task { @MainActor [weak self, weak client] in
            defer { self?.cellRefreshInFlight = false }
            guard let self, let client, !self.closed else { return }
            let outcome = await client.refreshHomeCellAffinity(
                device: device,
                shouldCommit: { [weak self] in
                    guard let self else { return false }
                    return !self.closed && self.core === core
                }
            )
            guard !self.closed, self.core === core else { return }
            self.restartEventsStreamIfPinned(outcome, client: client)
        }
    }

    /// Re-checks `GET /v1/me` on foreground resume so a server-side retired alert or VoIP push
    /// token (`push_registered == false` / `voip_push_registered == false`) triggers immediate self-heal.
    func verifyServerPushRegistration(
        notifications: PushNotifications = .shared,
        voip: PushKitBridge = .shared
    ) async {
        guard ready, !closed, !needsReauthentication, !needsDeviceReplacement, !isGuestAccount else { return }
        if CellRoutingStore.pinnedHomeCellURL() == nil {
            refreshHomeCellAffinityBestEffort()
        }
        do {
            let value: AuthenticatedChatProfile = try await request("GET", "/v1/me", device: core?.device)
            guard !closed else { return }
            nextUsernameChangeAt = value.nextUsernameChangeAt
            if value.pushRegistered == false {
                serverReportedPushUnregistered = true
                onPushRegistrationRetired?()
                await notifications.recoverRetiredRegistration(for: self)
            }
            if value.voipPushRegistered == false {
                serverReportedVoipPushUnregistered = true
                onVoipPushRegistrationRetired?()
                await voip.recoverRetiredRegistration(for: self)
            }
        } catch is CancellationError {
            return
        } catch {
            // Best-effort foreground push-registration probe; keep current UI notice untouched offline.
            _ = error
        }
    }

    private func relocateHomeCellForProfileConflict(hint: String?) async -> Bool {
        let client = api as? ServiceClient
        if let client, client.endpoint != ServiceClient.defaultBaseURL {
            return false
        }
        let bootstrap = client?.endpoint.absoluteString ?? CellRoutingStore.activeBootstrapBaseURL
        let previousPinned = CellRoutingStore.pinnedHomeCellURL(bootstrapBaseURL: bootstrap)
        if let hint,
            let saved = CellRoutingStore.savePinnedHomeCellURL(hint, bootstrapBaseURL: bootstrap),
            let savedURL = URL(string: saved)
        {
            if let client, previousPinned != saved {
                restartEventsStreamIfPinned(.pinned(savedURL), client: client)
            }
            return true
        }
        guard let client else { return false }
        let outcome = await client.refreshHomeCellAffinity(
            device: core?.device,
            shouldCommit: { [weak self] in self?.closed == false }
        )
        restartEventsStreamIfPinned(outcome, client: client)
        switch outcome {
        case .pinned, .unchanged:
            return true
        case .unavailable, .rejected:
            return false
        }
    }

    private func recoverExistingProfile(authenticate: Bool) async -> Bool {
        do {
            let existing: AuthenticatedChatProfile = try await request("GET", "/v1/me", device: core?.device)
            try openAuthenticatedProfile(existing)
            if authenticate { authenticationRecovery.authenticated() }
            try await provision()
            return true
        } catch is CancellationError {
            return false
        } catch {
            lastProfileErrorCode = (error as? ServiceFailure)?.code
            notice = Self.explanation(error)
            return false
        }
    }

    /// Provisions a new profile automatically after Sign in with Apple using the
    /// Apple-provided name (or a safe handle-derived fallback when Apple omits the
    /// name) and an allowlisted generated handle, avoiding any mandatory post-SIWA
    /// name or email form (App Store Guideline 4).
    private func autoProvisionAppleProfile() async {
        var username = HandleGenerator.generate()
        var preferredName = signInSeed.suggestedDisplayName
        var didRelocateCell = false
        for attempt in 0..<4 {
            let displayName = SignInProfilePolicy.resolveAutomaticDisplayName(
                preferredName: preferredName,
                generatedUsername: username)
            var profileSaved = false
            do {
                let value: AuthenticatedChatProfile = try await request(
                    "PUT", "/v1/me",
                    body: body([
                        "username": username,
                        "display_name": displayName
                    ]))
                profileSaved = true
                try openAuthenticatedProfile(value)
                authenticationRecovery.authenticated()
                try await provision()
                return
            } catch is CancellationError {
                return
            } catch let failure as ServiceFailure
                where !profileSaved && !didRelocateCell
                && failure.status == 409 && failure.code == "account_exists_on_other_cell"
            {
                didRelocateCell = true
                guard await relocateHomeCellForProfileConflict(hint: failure.homePublicURL) else {
                    notice = Self.explanation(failure)
                    return
                }
                _ = await recoverExistingProfile(authenticate: true)
                return
            } catch let failure as ServiceFailure
                where !profileSaved && failure.status == 409 && failure.code == "profile_already_exists"
            {
                _ = await recoverExistingProfile(authenticate: true)
                return
            } catch let failure as ServiceFailure
                where !profileSaved && attempt < 3
                && (failure.code == "username_unavailable" || failure.code == "username_taken"
                    || (failure.status == 409 && failure.code == "service_unavailable"))
            {
                username = HandleGenerator.generate(excluding: username)
                continue
            } catch let failure as ServiceFailure
                where !profileSaved && attempt < 3 && preferredName != nil
                && (failure.status == 422
                    || failure.code == "invalid_display_name"
                    || failure.code == "display_name_too_long")
            {
                preferredName = nil
                continue
            } catch {
                notice = Self.explanation(error)
                return
            }
        }
    }
    func clearProfileNotice() {
        notice = nil
        lastProfileErrorCode = nil
    }

    func createProfile(username: String, name: String) async {
        guard !busy, !closed else { return }
        busy = true
        notice = nil
        lastProfileErrorCode = nil
        var profileSaved = false
        var didRelocateCell = false
        do {
            let value: AuthenticatedChatProfile = try await request(
                "PUT", "/v1/me",
                body: body([
                    "username": username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                    "display_name": name
                ]))
            profileSaved = true
            try openAuthenticatedProfile(value)
            try await provision()
        } catch is CancellationError {} catch let failure as ServiceFailure
            where !profileSaved && !didRelocateCell
            && failure.status == 409 && failure.code == "account_exists_on_other_cell"
        {
            didRelocateCell = true
            let relocated = await relocateHomeCellForProfileConflict(hint: failure.homePublicURL)
            if relocated {
                profileSaved = await recoverExistingProfile(authenticate: false)
            } else {
                lastProfileErrorCode = failure.code
                notice = Self.explanation(failure)
            }
        } catch {
            let normalizedFailure: Error
            if !profileSaved, let failure = error as? ServiceFailure {
                if failure.code == "username_taken" || (failure.status == 409 && failure.code == "service_unavailable")
                {
                    normalizedFailure = ServiceFailure(status: failure.status, code: "username_unavailable")
                } else if failure.status == 422 && failure.code == "service_unavailable" {
                    normalizedFailure = ServiceFailure(status: failure.status, code: "invalid_username")
                } else {
                    normalizedFailure = error
                }
            } else {
                normalizedFailure = error
            }
            lastProfileErrorCode = (normalizedFailure as? ServiceFailure)?.code
            notice = Self.explanation(normalizedFailure)
        }
        busy = false
        if ready {
            if CellRoutingStore.pinnedHomeCellURL() == nil {
                refreshHomeCellAffinityBestEffort()
            }
            if serverReportedPushUnregistered {
                await PushNotifications.shared.recoverRetiredRegistration(for: self)
            }
            await synchronize()
        }
    }
    @discardableResult
    func completeIdentity(username: String, name: String) async -> Bool {
        guard !busy, !closed else { return false }
        busy = true
        notice = nil
        lastProfileErrorCode = nil
        var saved = false
        do {
            let value: AuthenticatedChatProfile = try await request(
                "POST", GuestProtocol.completeIdentityPath,
                body: body([
                    "username": username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
                    "display_name": name.trimmingCharacters(in: .whitespacesAndNewlines)
                ]))
            saved = true
            try openAuthenticatedProfile(value)
            if !ready { try await provision() }
        } catch is CancellationError {
            busy = false
            return false
        } catch let failure as ServiceFailure
            where !saved && failure.status == 409 && failure.code == "identity_already_completed"
        {
            do {
                let refreshed: AuthenticatedChatProfile = try await request(
                    "GET", "/v1/me", device: core?.device)
                saved = true
                try openAuthenticatedProfile(refreshed)
                if !ready { try await provision() }
            } catch is CancellationError {
                busy = false
                return false
            } catch {
                lastProfileErrorCode = (error as? ServiceFailure)?.code
                notice = Self.explanation(error)
                busy = false
                return false
            }
        } catch {
            let normalizedFailure: Error
            if !saved, let failure = error as? ServiceFailure {
                if failure.code == "username_taken" || (failure.status == 409 && failure.code == "service_unavailable")
                {
                    normalizedFailure = ServiceFailure(status: failure.status, code: "username_unavailable")
                } else if failure.status == 422 && failure.code == "service_unavailable" {
                    normalizedFailure = ServiceFailure(status: failure.status, code: "invalid_username")
                } else {
                    normalizedFailure = error
                }
            } else {
                normalizedFailure = error
            }
            lastProfileErrorCode = (normalizedFailure as? ServiceFailure)?.code
            notice = Self.explanation(normalizedFailure)
            busy = false
            return false
        }
        busy = false
        if ready {
            if serverReportedPushUnregistered {
                await PushNotifications.shared.recoverRetiredRegistration(for: self)
            }
            await synchronize()
        }
        return saved
    }

    func checkUsernameAvailability(_ username: String) async -> UsernameAvailabilityResult? {
        guard !closed else { return nil }
        var normalized = username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if normalized.hasPrefix("@") { normalized.removeFirst() }
        guard !normalized.isEmpty else { return nil }
        do {
            let result: UsernameAvailabilityResult = try await request(
                "GET", GuestProtocol.usernameAvailabilityPath,
                query: ["username": normalized])
            return result
        } catch is CancellationError {
            return nil
        } catch {
            return nil
        }
    }

    func changeDisplayName(_ name: String) async -> Bool {
        guard !busy, !closed else { return false }
        let validation = IdentityOnboardingPolicy.validateDisplayName(name)
        guard case .valid(let trimmed) = validation else {
            lastProfileErrorCode = "invalid_display_name"
            notice = Self.explanation(ServiceFailure(status: 422, code: "invalid_display_name"))
            return false
        }
        busy = true
        notice = nil
        lastProfileErrorCode = nil
        defer { busy = false }
        do {
            let value: AuthenticatedChatProfile = try await request(
                "PATCH", GuestProtocol.updateProfilePath,
                body: body(["display_name": trimmed]))
            try openAuthenticatedProfile(value)
            return true
        } catch is CancellationError {
            return false
        } catch {
            lastProfileErrorCode = (error as? ServiceFailure)?.code
            notice = Self.explanation(error)
            return false
        }
    }

    func changeUsername(_ username: String) async -> Bool {
        guard !busy, !closed else { return false }
        busy = true
        notice = nil
        lastProfileErrorCode = nil
        defer { busy = false }
        do {
            let value: AuthenticatedChatProfile = try await request(
                "PATCH", "/v1/me/username",
                body: body([
                    "username": username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
                ]))
            try openAuthenticatedProfile(value)
            return true
        } catch is CancellationError {
            return false
        } catch {
            if let failure = error as? ServiceFailure, failure.code == "username_change_cooldown",
                let raw = failure.nextChangeAt
            {
                nextUsernameChangeAt = AuthenticatedChatProfile.parseISO8601(raw)
            }
            lastProfileErrorCode = (error as? ServiceFailure)?.code
            notice = Self.explanation(error)
            return false
        }
    }
    func provision() async throws {
        guard let core, let vault else { return }
        if !ready {
            let replacement = try vault.transaction {
                try vault.get("local", "replacement-consent") == Data(core.device.id.uuidString.lowercased().utf8)
            }
            if needsDeviceReplacement && !replacement {
                throw ServiceFailure(status: 409, code: "device_replacement_confirmation_required")
            }
            var devicePayload: [String: Any] = [
                "device_id": core.device.id.uuidString.lowercased(),
                "secret": core.device.secret,
                "replace_active": replacement,
                "group_protocol_version": GroupsUpgrade.protocolVersion
            ]
            let value: DeviceResult
            do {
                value = try await request("POST", "/v1/devices", body: body(devicePayload))
            } catch let failure as ServiceFailure where failure.status == 422 {
                // Pre-v2 relays enforce strict schema validation and reject `group_protocol_version`.
                // Strip the v2 field and retry once cleanly without looping.
                devicePayload.removeValue(forKey: "group_protocol_version")
                value = try await request("POST", "/v1/devices", body: body(devicePayload))
            }
            guard value.active, value.id == core.device.id else { throw MessageJournal.Failure.invalidMessage }
            try vault.transaction {
                try vault.put("local", "registered-device", Data(core.device.id.uuidString.lowercased().utf8))
                try vault.remove("local", "replacement-consent")
            }
            ready = true
            needsDeviceReplacement = false
            needsRecentSignIn = false
            hasPendingDeviceReplacement = false
        }
        scheduleCapabilityRegistrationIfNeeded()
        try await replenish()
    }
    func scheduleCapabilityRegistrationIfNeeded() {
        guard ready, !needsReauthentication, !needsDeviceReplacement, !closed, !isGuestAccount, let core else { return }
        if (advertisedChatDevice != core.device.id || Date().timeIntervalSince(lastChatAdvertisement) > 86400),
            registeringChatFeatures == nil
        {
            registeringChatFeatures = Task { [weak self] in
                guard let self else { return false }
                defer { self.registeringChatFeatures = nil }
                do {
                    let value: MediaCapability = try await self.request(
                        "PUT", "/v1/devices/chat-features", body: self.body(["version": 1]), device: core.device)
                    guard !self.closed, self.core === core, value.version == 1 else { return false }
                    self.advertisedChatDevice = core.device.id
                    self.lastChatAdvertisement = Date()
                    let gate = self.backgroundGate
                    if self.isInBackground || gate.isInBackground {
                        self.pendingChatFeaturesPersistDevice = core.device.id
                        return true
                    }
                    if let vault = self.vault {
                        let runner = self.vaultWork
                        let generation = runner.currentGeneration
                        let deviceBytes = Data(core.device.id.uuidString.lowercased().utf8)
                        let persisted =
                            (try? await runner.run(expectedGeneration: generation) {
                                try vault.transaction(shouldAbort: { gate.isInBackground }) {
                                    guard !runner.isClosed, runner.currentGeneration == generation,
                                        !gate.isInBackground
                                    else {
                                        throw CancellationError()
                                    }
                                    try vault.put("local", "chat-features-device", deviceBytes)
                                }
                                return true
                            }) == true
                        if !persisted, !self.closed, self.core === core {
                            self.pendingChatFeaturesPersistDevice = core.device.id
                        }
                    }
                    return true
                } catch { return false }
            }
        }
        if mediaTransport != nil, advertisedMediaDevice != core.device.id, mediaRegistration == nil {
            mediaRegistration = Task { [weak self] in
                guard let self else { return false }
                defer { self.mediaRegistration = nil }
                do {
                    let result: MediaCapability = try await self.request(
                        "PUT", "/v1/media/capability", body: self.body(["version": 1]), device: core.device)
                    guard self.core === core, result.version == 1 else { return false }
                    self.advertisedMediaDevice = core.device.id
                    return true
                } catch { return false }
            }
        }
    }
    func persistPendingChatFeaturesIfNeeded() {
        guard !closed, !isInBackground, !backgroundGate.isInBackground,
            let deviceID = pendingChatFeaturesPersistDevice, let core, core.device.id == deviceID, let vault
        else { return }
        pendingChatFeaturesPersistDevice = nil
        let runner = vaultWork
        let gate = backgroundGate
        let generation = runner.currentGeneration
        let deviceBytes = Data(deviceID.uuidString.lowercased().utf8)
        Task { @MainActor [weak self] in
            let persisted =
                (try? await runner.run(expectedGeneration: generation) {
                    try vault.transaction(shouldAbort: { gate.isInBackground }) {
                        guard !runner.isClosed, runner.currentGeneration == generation, !gate.isInBackground else {
                            throw CancellationError()
                        }
                        try vault.put("local", "chat-features-device", deviceBytes)
                    }
                    return true
                }) == true
            if !persisted, let self, !self.closed, self.core === core, self.pendingChatFeaturesPersistDevice == nil {
                self.pendingChatFeaturesPersistDevice = deviceID
            }
        }
    }
    func deviceReplacementCandidate() throws -> OwnDeviceReplacement {
        guard needsDeviceReplacement, !busy, !syncing, !historyBusy, let core else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        return try core.replacementCandidate()
    }
    func confirmDeviceReplacement(_ candidate: OwnDeviceReplacement) async throws {
        guard needsDeviceReplacement, !busy, !syncing, !historyBusy, let core, let vault else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        busy = true
        defer { busy = false }
        stopNetworkMonitor()
        events?.stop()
        events = nil
        let reopenGroups = groups != nil
        closeGroups()
        try core.confirmDeviceReplacement(candidate)
        CustomSoundStore.wipeAllCachedSoundFiles()
        _ = immersionQuota?.wipeForErasure(trigger: .deviceReplacement, vault: vault)
        await DeferredAlertScheduler.cancelAll()
        let newCore = try MessagingCore(vault: vault)
        self.core = newCore
        nextKeyInventoryCheckUptime = 0
        if reopenGroups {
            try openGroups(vault, core: newCore)
        }
        ready = false
        needsDeviceReplacement = false
        hasPendingDeviceReplacement = true
        try reload()
        do {
            try await provision()
            notice = nil
        } catch {
            notice = Self.explanation(error)
            throw error
        }
    }
    /// A lost response or reauthentication resumes the exact persisted candidate;
    /// it must never create another identity or silently retry a displaced device.
    func resumeDeviceReplacement() async throws {
        guard hasPendingDeviceReplacement, !needsDeviceReplacement, !busy, !syncing, !historyBusy else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        busy = true
        defer { busy = false }
        if groups != nil, let vault, let core {
            closeGroups()
            try openGroups(vault, core: core)
        }
        nextKeyInventoryCheckUptime = 0
        do {
            try await provision()
            notice = nil
        } catch {
            notice = Self.explanation(error)
            throw error
        }
    }
    func identityLinkTarget(expectedUser: String) throws -> (accountID: UUID, device: DeviceCredential) {
        guard userID == expectedUser, !closed, ready, !needsReauthentication, let profile, let core else {
            throw AuthenticationManager.SessionFailure.signInRequired
        }
        return (profile.id, core.device)
    }
    func setForeground(_ active: Bool) {
        if active {
            cancelPendingBackgroundSuspension()
        } else {
            outboxRetryTask?.cancel()
            outboxRetryTask = nil
            stopNetworkMonitor()
        }
        guard active, ready, !needsReauthentication, !closed, let core, let api = api as? ServiceClient else {
            stopNetworkMonitor()
            if !hasActiveVoiceCall || !ready || needsReauthentication || closed {
                events?.stop()
            }
            return
        }
        ensureEventsStream(core: core, api: api)
        events?.start()
        startNetworkMonitorIfNeeded()
        scheduleForegroundOutboxRetryIfNeeded()
    }

    private func startNetworkMonitorIfNeeded() {
        guard networkMonitor == nil, !closed else { return }
        let monitor = OutboxNetworkMonitor { [weak self] in
            Task { @MainActor [weak self] in
                self?.handleNetworkReconnected()
            }
        }
        networkMonitor = monitor
        monitor.start()
    }

    private func stopNetworkMonitor() {
        networkMonitor?.stop()
        networkMonitor = nil
    }

    func handleNetworkReconnected() {
        guard !closed, !isInBackground, ready, !needsReauthentication, !needsDeviceReplacement else { return }
        outboxRetryAttempt = 0
        events?.wakeForNetworkRecovery()
        scheduleForegroundOutboxRetryIfNeeded(immediate: true)
    }

    func handleEventsConnected(
        nowUptime: TimeInterval = ProcessInfo.processInfo.systemUptime, sync: Bool = true
    ) async {
        outboxRetryAttempt = 0
        if CellRoutingStore.pinnedHomeCellURL() == nil { refreshHomeCellAffinityBestEffort(nowUptime: nowUptime) }
        await PushNotifications.shared.publish()
        await PushKitBridge.shared.publishIfReady()
        if sync { await synchronize() }
    }

    private func ensureEventsStream(core: MessagingCore, api: ServiceClient) {
        guard events == nil else { return }
        let device = core.device
        events = ForegroundEvents(
            connect: { try await api.openEvents(device: device) },
            hint: { [weak self] in await self?.synchronize() },
            onConnected: { [weak self] in
                await self?.handleEventsConnected(sync: false)
            },
            activity: { [weak self] in self?.peerActivityEvent($0) },
            authorizationEnded: {},
            verifyAuthorizationEnded: { [weak self] in
                guard let self, !self.closed, self.ready, self.core === core else { return true }
                do {
                    let _: Inventory = try await self.request("GET", "/v1/keys", device: device)
                    return false
                } catch let failure as ServiceFailure where failure.code == "device_revoked" {
                    // `self.request(...)` already marked `ready = false` & `needsDeviceReplacement = true`.
                    return true
                } catch {
                    // Keep `ready = true` and back off on captive-portal 403 / 5xx / network errors.
                    if self.closed || self.needsReauthentication || self.needsDeviceReplacement {
                        return true
                    }
                    return false
                }
            },
            onWrongCell: { [weak self] in
                self?.refreshHomeCellAffinityBestEffort(ignoreCooldown: true)
            },
            endpointProvider: { [weak api] in api?.currentEffectiveEndpoint }
        )
    }
    func registerPush(token: String, environment: String) async throws {
        guard !isGuestAccount else { return }
        guard ready, !closed, let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let _: PushResult = try await request(
            "PUT", "/v1/devices/push",
            body: body(["provider": "apns", "token": token, "environment": environment]), device: core.device)
    }
    func registerVoipPush(token: String, environment: String) async throws {
        guard !isGuestAccount else { return }
        guard ready, !closed, let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let _: PushResult = try await request(
            "PUT", "/v1/devices/push",
            body: body(["provider": "apns_voip", "token": token, "environment": environment]), device: core.device)
    }
    func removePushRegistration() async throws {
        guard ready, !closed, let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let _: PushResult = try await request("DELETE", "/v1/devices/push", device: core.device)
    }

    /// Best-effort bounded `DELETE /v1/devices/push` before local sign-out credential wipe.
    /// Uses a one-shot continuation gate so hanging transports that ignore cooperative cancellation
    /// never stall logout past `timeoutSeconds` (clamped to `0.25...5.0s`, default `2.5s`).
    func unregisterPushBestEffort(timeoutSeconds: TimeInterval = 2.5) async {
        guard ready, !closed, core != nil else { return }
        let clampedMs = Int64(max(250, min(5_000, timeoutSeconds * 1_000)))
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            let gate = OSAllocatedUnfairLock(initialState: (resumed: false, timer: Task<Void, Never>?.none))
            let finish: @Sendable () -> Void = {
                let outcome = gate.withLock { state -> (resume: Bool, timer: Task<Void, Never>?) in
                    guard !state.resumed else { return (false, nil) }
                    state.resumed = true
                    let timer = state.timer
                    state.timer = nil
                    return (true, timer)
                }
                outcome.timer?.cancel()
                if outcome.resume { continuation.resume() }
            }
            let requestTask = Task { @MainActor [weak self] in
                try? await self?.removePushRegistration()
                finish()
            }
            let timeoutTask = Task {
                try? await Task.sleep(for: .milliseconds(clampedMs))
                requestTask.cancel()
                finish()
            }
            let cancelImmediately = gate.withLock { state -> Bool in
                if state.resumed { return true }
                state.timer = timeoutTask
                return false
            }
            if cancelImmediately { timeoutTask.cancel() }
        }
    }

    func wipeImmersionQuotaForSignOut() {
        _ = immersionQuota?.wipeForErasure(trigger: .signOut, vault: vault)
    }

    func close() throws {
        ServerClock.shared.reset()
        if let accountID = vault?.account ?? profile?.id {
            AttachmentRepository.unregisterProtectedBlobIDsProvider(for: accountID)
        }
        outboxRetryTask?.cancel()
        outboxRetryTask = nil
        badgeReconcileTask?.cancel()
        badgeReconcileTask = nil
        outboxRetryAttempt = 0
        peerNotices.removeAll()
        if let token = nseCommitObserverToken {
            NotificationCenter.default.removeObserver(token)
            nseCommitObserverToken = nil
        }
        registeringChatFeatures?.cancel()
        registeringChatFeatures = nil
        pendingChatFeaturesPersistDevice = nil
        advertisedChatDevice = nil
        mediaRegistration?.cancel()
        mediaRegistration = nil
        advertisedMediaDevice = nil
        closeTranslationOwners()
        immersionQuota?.closeSession()
        immersionQuota = nil
        showingImmersionTrendCard = false
        activity?.close()
        activity = nil
        clearPreview()
        previewsWhileOpen = false
        previewsOutsideApp = false
        messageObservers.removeAll()
        stopNetworkMonitor()
        events?.stop()
        events = nil
        backgroundSuspendTask?.cancel()
        backgroundSuspendTask = nil
        isInBackground = false
        backgroundGate.isInBackground = false
        PushNotifications.shared.detachIfMatching(self)
        PushKitBridge.shared.detachIfMatching(self)
        vaultWork.invalidate()
        for entry in avatarLoadTasks.values { entry.task.cancel() }
        avatarLoadTasks.removeAll()
        onGuestMeUpdated = nil
        onGuestCapReached = nil
        onGuestExpired = nil
        onGuestAccountDeleted = nil
        cancelHistoryWork?()
        cancelHistoryWork = nil
        closed = true
        ready = false
        needsProfile = false
        syncAgain = false
        resumeSyncWaiters()
        voiceCalls?.close()
        voiceCalls = nil
        groups?.close()
        groups = nil
        clearAvatarCache()
        activeCallMePings.removeAll()
        cachedMediaCapablePeers.removeAll()
        mediaCapabilityEpochs.removeAll()
        try vault?.close()
        vault = nil
        VoiceTranscriptCoordinator.bumpPurgeEpochSync()
        ChatMediaDrawerThumbnailCache.bumpPurgeEpochSync()
        LocalPhotoVision.bumpPurgeEpochSync()
        Task {
            await VoiceTranscriptCoordinator.shared.evictStaleForEpoch()
            await ChatMediaDrawerThumbnailCache.shared.evictStaleForEpoch()
            await LocalPhotoVision.shared.evictStaleForEpoch()
        }
        core = nil
        history = nil
        profile = nil
        threads = []
        contacts = [:]
        importedPeers = [:]
        blockedPeers = []
        pendingRequestPeers = []
        acceptedPeers = []
    }

    func historyWork<T: Sendable>(_ operation: @escaping @Sendable (MessageVault) throws -> T) async throws -> T {
        try ensureOpen()
        guard !historyBusy, !syncing, !busy, let vault else { throw ServiceFailure(status: 0, code: "history_busy") }
        let leaseExpired = OSAllocatedUnfairLock(initialState: false)
        let lease = backgroundLeaseFactory?("vipi-history-work") ?? BackgroundTaskLease(name: "vipi-history-work")
        if lease.wasLeaseDenied && isInBackground && !hasActiveVoiceCall {
            lease.end()
            scheduleBackgroundSuspensionIfIdle(skipCheckpoint: true)
            throw CancellationError()
        }
        historyBusy = true
        let task = Task.detached(priority: .userInitiated) { try operation(vault) }
        lease.setExpirationHandler {
            leaseExpired.withLock { $0 = true }
            task.cancel()
        }
        cancelHistoryWork = { task.cancel() }
        defer {
            historyBusy = false
            cancelHistoryWork = nil
            lease.end()
            resumeSyncWaiters()
            if !leaseExpired.withLock({ $0 }) && syncAgain && !closed {
                Task { @MainActor [weak self] in await self?.synchronize() }
            } else {
                scheduleBackgroundSuspensionIfIdle(skipCheckpoint: leaseExpired.withLock { $0 })
            }
        }
        let result = try await withTaskCancellationHandler(
            operation: { try await task.value }, onCancel: { task.cancel() })
        try ensureOpen()
        return result
    }
    func exportHistory(password: String, to url: URL) async throws {
        try await historyWork { try HistoryBackupStore.export(vault: $0, password: password, to: url) }
    }
    func inspectHistory(selected: URL, password: String, staged: URL) async throws -> HistoryBackupCodec.Summary {
        try await historyWork { vault in
            _ = try HistoryBackupStore.stage(selected, to: staged)
            do { return try HistoryBackupCodec.inspect(url: staged, password: password, account: vault.account) } catch
            {
                try? FileManager.default.removeItem(at: staged)
                throw error
            }
        }
    }
    func importHistory(staged: URL, password: String, verified: HistoryBackupCodec.Summary) async throws
        -> HistoryBackupStore.ImportResult
    {
        let value = try await historyWork {
            try HistoryBackupStore.merge(vault: $0, staged: staged, password: password, verified: verified)
        }
        guard let vault else { throw CancellationError() }
        importedPeers = try vault.readTransaction {
            var result: [UUID: HistoryBackupPeer] = [:]
            for key in try vault.ids("imported-peer") {
                guard let bytes = try vault.get("imported-peer", key) else { continue }
                let peer = try JSONDecoder().decode(HistoryBackupPeer.self, from: bytes)
                result[peer.id] = peer
            }
            return result
        }
        clearAvatarCache()
        try reload()
        reconcileTimezoneTravelIfNeeded()
        reconcileDueDeferredAlerts()
        replayTranslations()
        return value
    }
}
