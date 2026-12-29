import UIKit
import VipiCore

extension ChatSession {
    func previewTitle(_ preview: IncomingPreview) -> String {
        if preview.isMessageRequest { return String(localized: "Vipi") }
        if let title = preview.titleOverride, !title.isEmpty { return title }
        return name(preview.peer)
    }
    func previewText(_ preview: IncomingPreview) -> String {
        guard !preview.isRedacted, !preview.isMessageRequest, let original = preview.originalForImmersion else {
            return preview.text
        }
        let ref: ConversationRef
        switch preview.destination {
        case .direct(let peer): ref = .direct(peer)
        case .group(let groupID): ref = .group(groupID)
        }
        guard let owner = translationFor(ref),
            owner.mode == translationMode, owner.pair == pair(for: ref)
        else { return preview.text }
        _ = owner.revision
        let key = owner.identity(messageID: preview.id.uuidString, text: original)
        guard let face = owner.translation(for: key) else { return preview.text }
        return NotificationAccess.line(face.practiceReading ?? face.practiceText)
    }
    func notificationDestination(account: UUID?, peer: UUID?, message: UUID?) -> UUID? {
        guard ready, !needsReauthentication, !closed, let account, profile?.id == account, let peer, let message,
            !blockedPeers.contains(peer), !changedIdentities.contains(peer), let vault
        else { return nil }
        return try? vault.transaction {
            let peerKey = peer.uuidString.lowercased()
            guard try vault.get("blocked", peerKey) == nil,
                !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)),
                let row = try vault.get("incoming", message.uuidString.lowercased())
            else { return nil }
            let saved = try JSONDecoder().decode(StoredChat.self, from: row)
            return saved.envelope.recipient == account && saved.envelope.sender == peer ? peer : nil
        }
    }
    func groupNotificationDestination(account: UUID?, group: UUID?) -> UUID? {
        guard ready, !needsReauthentication, !closed, let group, let profile else { return nil }
        if let account, profile.id != account { return nil }
        guard let groups, groups.isActive(group),
            let snapshot = groups.snapshot(group),
            snapshot.role(for: profile.id) != nil
        else { return nil }
        return group
    }
    func setOutsidePreviews(_ enabled: Bool) throws {
        guard let vault, ready, !closed, !needsReauthentication else { throw MessageVault.Failure.missingKey }
        let consent = enabled ? NotificationConsent() : nil
        try vault.transaction {
            let data = try consent.map { try JSONEncoder().encode($0) } ?? Data([0])
            try vault.put("local", "outside-previews", data)
        }
        previewsOutsideApp = enabled
        if enabled {
            try reconcileOutsidePreviews(allowed: PushNotifications.shared.canShowAlerts)
        } else {
            PushNotifications.shared.clearOutsidePreviews()
        }
    }
    func reconcileOutsidePreviews(allowed: Bool) throws {
        guard allowed, ready, !closed, !needsReauthentication, let vault,
            let consent = try vault.transaction({ try vault.notificationConsent() })
        else {
            PushNotifications.shared.clearOutsidePreviews()
            return
        }
        try vault.authorizeNotifications(consent)
    }
    func setPreviewsWhileOpen(_ enabled: Bool) throws {
        guard let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try vault.transaction {
            if enabled {
                try vault.put("local", "foreground-previews", Data([1]))
            } else {
                try vault.remove("local", "foreground-previews")
            }
        }
        previewsWhileOpen = enabled
        if !enabled { incomingPreview = nil }
    }
    func clearPreview() { incomingPreview = nil }
    func offerPreview(
        id: UUID,
        peer: UUID,
        text: String,
        attachments: [AttachmentManifest] = [],
        applicationActive: Bool? = nil
    ) {
        let isActive =
            applicationActive
            ?? (UIApplication.shared.applicationState == .active && UIApplication.shared.isProtectedDataAvailable)
        guard ready, !closed, !needsReauthentication,
            !blockedPeers.contains(peer), !changedIdentities.contains(peer),
            !isDirectMuted(peer),
            AloneTimeLocalStore.currentSanctuaryGate().allowsIncomingRing(
                from: peer.uuidString.lowercased(), nowMs: now
            ),
            voiceCalls?.activeCall == nil, isActive
        else { return }
        if !isTrustedLive(peer) {
            incomingPreview = IncomingPreview(
                id: id, peer: peer, text: String(localized: "New message request"), originalForImmersion: nil,
                isMessageRequest: true, isRedacted: true)
            return
        }
        guard previewsWhileOpen else {
            incomingPreview = IncomingPreview(
                id: id, peer: peer, text: String(localized: "You have a new message."),
                originalForImmersion: nil, isMessageRequest: false, isRedacted: true)
            return
        }
        let isVoicePlaceholder =
            !attachments.isEmpty
            && attachments.contains(where: { $0.kind == .voice })
            && NotificationEnvelope.isVoicePlaceholderText(text)
        let line: String
        let originalForImmersion: String?
        if isVoicePlaceholder {
            line = NotificationEnvelope.attachmentPreviewLabel(for: attachments, allowTranscriptPreview: true)
            originalForImmersion = nil
        } else {
            let formatted = NotificationAccess.line(text)
            line =
                formatted.isEmpty && !attachments.isEmpty
                ? NotificationEnvelope.attachmentPreviewLabel(for: attachments, allowTranscriptPreview: true)
                : formatted
            originalForImmersion = text.utf8.count <= 512 ? text : nil
        }
        guard !line.isEmpty else { return }
        incomingPreview = IncomingPreview(
            id: id, peer: peer, text: line, originalForImmersion: originalForImmersion)
    }
    func offerGroupPreview(_ message: GroupMessage, applicationActive: Bool? = nil) {
        let isActive =
            applicationActive
            ?? (UIApplication.shared.applicationState == .active && UIApplication.shared.isProtectedDataAvailable)
        guard ready, !closed, !needsReauthentication, voiceCalls?.activeCall == nil, isActive,
            message.delivery == .received, message.features?.reaction == nil,
            message.sender != profile?.id, !blockedPeers.contains(message.sender),
            AloneTimeLocalStore.currentSanctuaryGate().allowsIncomingRing(
                from: message.sender.uuidString.lowercased(), nowMs: now
            ),
            let groups, groups.isActive(message.groupID),
            let snapshot = groups.snapshot(message.groupID),
            snapshot.resolvedPushLevel != .muted, !groups.preferences(message.groupID).muted
        else { return }
        let title = snapshot.title.isEmpty ? String(localized: "Group") : snapshot.title
        guard previewsWhileOpen else {
            incomingPreview = IncomingPreview(
                id: message.id, groupID: message.groupID, sender: message.sender, title: title,
                text: String(localized: "You have a new message."), originalForImmersion: nil, isRedacted: true)
            return
        }
        let attachments = message.attachments ?? []
        let isVoicePlaceholder =
            !attachments.isEmpty
            && attachments.contains(where: { $0.kind == .voice })
            && NotificationEnvelope.isVoicePlaceholderText(message.text)
        let bodyText: String
        let originalForImmersion: String?
        if isVoicePlaceholder {
            let label = NotificationEnvelope.attachmentPreviewLabel(for: attachments, allowTranscriptPreview: true)
            bodyText = label.isEmpty ? String(localized: "You have a new message.") : label
            originalForImmersion = nil
        } else {
            let line = NotificationAccess.line(message.text)
            if line.isEmpty && !attachments.isEmpty {
                let label = NotificationEnvelope.attachmentPreviewLabel(for: attachments, allowTranscriptPreview: true)
                bodyText = label.isEmpty ? String(localized: "You have a new message.") : label
                originalForImmersion = nil
            } else {
                bodyText = line.isEmpty ? String(localized: "You have a new message.") : line
                originalForImmersion = message.text.utf8.count <= 512 ? message.text : nil
            }
        }
        incomingPreview = IncomingPreview(
            id: message.id, groupID: message.groupID, sender: message.sender, title: title,
            text: bodyText, originalForImmersion: originalForImmersion)
    }
    var groupDraftStore: GroupsStore? {
        guard ready, !needsReauthentication, !closed, let vault else { return nil }
        return GroupsStore(vault: vault)
    }
    func isPeerTyping(_ peer: UUID) -> Bool { activity?.isTyping(peer) == true }
    func composerActivity(_ peer: UUID, active: Bool) { activity?.composer(peer, active: active) }
    func visibleMessages(_ peer: UUID, incoming: [UUID], outgoing: [UUID]) {
        activity?.visible(peer, incoming: incoming, outgoing: outgoing)
    }
    func observeInvitationsRevision(_ revision: Int64?) {
        guard let revision, revision >= 0, revision > lastSeenInvitationsRevision else { return }
        guard let groups else { return }
        lastSeenInvitationsRevision = revision
        Task { @MainActor [weak self] in
            guard let self, !self.closed else { return }
            await groups.refresh()
        }
    }
    func peerActivityEvent(_ event: ChatForegroundEvent) {
        switch event {
        case let .hello(invitationsRevision):
            observeInvitationsRevision(invitationsRevision)
        case let .groupInvitationsChanged(invitationsRevision):
            guard let groups else { return }
            if invitationsRevision > lastSeenInvitationsRevision {
                lastSeenInvitationsRevision = invitationsRevision
            }
            Task { @MainActor [weak self] in
                guard let self, !self.closed else { return }
                await groups.refresh()
            }
        case let .deliveryStatus(messageID, state, acceptedAtMs):
            guard let core, !closed,
                ["accepted", "delivered", "read", "expired", "unavailable", "failed"].contains(state)
            else { return }
            let mapped = state == "unavailable" ? "failed" : state
            let coreBox = VaultWorkBox(core)
            Task { @MainActor [weak self] in
                guard let self, !self.closed else { return }
                try? await self.runSyncVaultWork { _ in
                    try coreBox.value.journal.applyStatus(
                        messageID, state: mapped, serverAcceptedAtMs: acceptedAtMs)
                }
                if !self.isInBackground && !self.closed { try? self.reload() }
            }
        case let .groupChanged(groupID, seq, epoch):
            Task { @MainActor [weak self] in
                await self?.groups?.handleGroupChangedEvent(groupID: groupID, seq: seq, epoch: epoch)
            }
        case let .skdmRequested(groupID, requesterID, requesterDeviceID):
            Task { @MainActor [weak self] in
                await self?.groups?.handleSKDMRequestedEvent(
                    groupID: groupID, requesterID: requesterID, requesterDeviceID: requesterDeviceID)
            }
        default:
            activity?.event(event)
        }
    }
    func configureActivity(_ vault: MessageVault) {
        let gate = backgroundGate
        activity = ChatActivityEvents(
            vault: vault,
            eligible: { [weak self] peer in
                guard let self else { return false }
                return ready && !closed && !needsReauthentication && !blockedPeers.contains(peer)
                    && !changedIdentities.contains(peer) && isTrustedLive(peer)
            },
            sendTyping: { [weak self] peer, active in
                guard let self, let device = core?.device else { return }
                let _: PushResult = try await request(
                    "POST", "/v1/conversations/\(peer.uuidString.lowercased())/typing", body: body(["active": active]),
                    device: device)
            },
            receipts: { [weak self] peer, seen, check in
                guard let self, let core else { throw CancellationError() }
                return try await self.sendActivityReceipts(core: core, peer: peer, seen: seen, check: check)
            },
            changed: { [weak self] in
                guard let self, !self.isInBackground else { return }
                try? self.reload()
            },
            isBackgrounded: { gate.isInBackground })
    }
    private func sendSealedReadReceiptsIfReady(
        core: MessagingCore, peer: UUID, seen: [UUID]
    ) async throws -> (handled: Bool, acknowledged: [UUID]) {
        guard !seen.isEmpty else { return (false, []) }
        do {
            try await ensureSenderCertificate(core)
        } catch {
            if error is CancellationError || needsReauthentication || needsDeviceReplacement || closed
                || Self.isAuthOrFatalError(error)
            {
                throw error
            }
        }
        guard
            try await canSendSealedReceiptAsync(
                core: core, peer: peer, nowMs: now, certNowMs: certValidationNow)
        else { return (false, []) }
        // Never leak plaintext `seen` IDs to `/receipts` for Sealed Sender peers;
        // persist encrypted receipt bytes across transient retries and drop only on
        // success or terminal HTTP 400/403/404/409/410.
        guard
            let sealed = try await cachedOrQueueSealedReceiptAsync(
                core: core, ids: seen, kind: "read", peer: peer, nowMs: now, certNowMs: certValidationNow)
        else { return (true, []) }
        do {
            let _: Status = try await request("POST", "/v1/messages", body: sealed.body, device: core.device)
            try await completeSealedReceiptAsync(
                core: core, kind: "read", peer: peer, envelopeID: sealed.envelopeID, ids: sealed.messageIDs)
            return (true, sealed.messageIDs)
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as ServiceFailure {
            if needsReauthentication || needsDeviceReplacement || closed || Self.isAuthOrFatalError(error) {
                throw error
            }
            guard [400, 403, 404, 409, 410].contains(error.status) else { throw error }
            if error.status == 409 && error.code == "recipient_identity_changed" {
                try await recordIdentityChangeAsync(peer)
            }
            try await completeSealedReceiptAsync(
                core: core, kind: "read", peer: peer, envelopeID: sealed.envelopeID, ids: sealed.messageIDs)
            return (true, sealed.messageIDs)
        }
    }
    private func sendActivityReceipts(
        core: MessagingCore, peer: UUID, seen: [UUID], check: [UUID]
    ) async throws -> ChatReadReply {
        let sealed = try await sendSealedReadReceiptsIfReady(core: core, peer: peer, seen: seen)
        let legacySeen = sealed.handled ? [] : seen
        if legacySeen.isEmpty && check.isEmpty {
            return ChatReadReply(acknowledged: sealed.acknowledged, read: [])
        }
        let serverReply: ChatReadReply = try await request(
            "POST", "/v1/conversations/\(peer.uuidString.lowercased())/receipts",
            body: body([
                "seen": legacySeen.map { $0.uuidString.lowercased() },
                "check": check.map { $0.uuidString.lowercased() }
            ]), device: core.device)
        return ChatReadReply(
            acknowledged: Array(Set(sealed.acknowledged + serverReply.acknowledged)),
            read: serverReply.read)
    }
    func dismissFundingCard() {
        showingFundingSurvey = false
        showingImmersionTrendCard = false
    }
    func leftForeground() {
        feedbackSession = UUID()
        surveyUnavailable = false
        showingFundingSurvey = false
        showingImmersionTrendCard = false
    }
    var feedbackVault: MessageVault? {
        guard ready, !closed, !needsReauthentication, !needsDeviceReplacement, !needsProfile,
            profile?.id == vault?.account
        else { return nil }
        return vault
    }
    func considerChatIntervention(whileIdle: () -> Bool) async -> ChatIntervention? {
        guard let vault = feedbackVault, whileIdle(), !showingFundingSurvey,
            let usage = try? vault.transaction({ try ChatFeedback.load(vault) })
        else { return nil }
        let session = feedbackSession
        func claim(_ kind: ChatIntervention) -> Bool {
            guard !Task.isCancelled, feedbackVault === vault, session == feedbackSession, whileIdle() else {
                return false
            }
            return
                (try? vault.transaction {
                    var current = try ChatFeedback.load(vault)
                    guard current.claim(kind, now: Date(), session: session) else { return false }
                    try current.save(vault)
                    return true
                }) == true
        }
        if ChatFeedback.surveyEnabled, !surveyUnavailable, usage.eligible(.survey, now: Date(), session: session) {
            struct Availability: Decodable { let available: Bool }
            let result: Availability? = try? await api.request("GET", ChatFeedback.route)
            if session == feedbackSession, result?.available == false { surveyUnavailable = true }
            if result?.available == true, claim(.survey) {
                showingFundingSurvey = true
                return .survey
            }
        }
        if usage.eligible(.review, now: Date(), session: session), claim(.review) { return .review }
        if !showingImmersionTrendCard, !isGuestAccount, let quota = immersionQuota {
            let schedule = LocalRoutineStore.loadSchedule(in: vault)
            let routineEval = LocalRoutineEngine.evaluate(schedule: schedule, nowMs: now)
            let decision = quota.evaluateCalmTrendPrompt(
                isCalmIdleBreak: whileIdle(),
                isMidConversation: false,
                isDowntimeOrAloneTimeActive: routineEval.isAlertHolding,
                isOnboardingActive: false,
                isAccountDeletionInProgress: false,
                hasRecentErrorOrFailure: notice != nil
            )
            if decision.shouldShowCalmPrompt && whileIdle() && session == feedbackSession {
                immersionTrendActiveDays14d = decision.metrics.activeDays14d
                showingImmersionTrendCard = true
                return .immersionTrend
            }
        }
        return nil
    }
    func respondToImmersionTrendPrompt(_ response: TrendPromptResponse) {
        showingImmersionTrendCard = false
        _ = immersionQuota?.respondToTrendPrompt(response, hostTarget: .root)
    }
    func chooseFundingResponse(_ choice: FundingChoice) {
        guard showingFundingSurvey, let vault = feedbackVault else { return }
        do {
            try vault.transaction {
                var record = try ChatFeedback.load(vault)
                record.choose(choice)
                try record.save(vault)
            }
            showingFundingSurvey = false
            Task { await retryFundingResponse() }
        } catch { return }
    }
    func reconcileFeedbackHistory() async {
        guard let vault = feedbackVault else { return }
        for _ in 0..<4 {
            guard !Task.isCancelled, feedbackVault === vault, (try? ChatFeedback.backfillPage(vault)) == true else {
                return
            }
            await Task.yield()
        }
    }
    func retryFundingResponse() async {
        guard !uploadingFundingChoice, let vault = feedbackVault,
            let choice = try? vault.transaction({ try ChatFeedback.load(vault).pending })
        else { return }
        uploadingFundingChoice = true
        defer { uploadingFundingChoice = false }
        do {
            let _: NoContentResponse = try await api.request(
                "PUT", ChatFeedback.route, body: JSONEncoder().encode(["choice": choice.rawValue]))
            guard feedbackVault === vault else { return }
            try vault.transaction {
                var record = try ChatFeedback.load(vault)
                guard record.pending == choice else { return }
                record.acknowledged()
                try record.save(vault)
            }
        } catch { /* A later foreground or return to Chats retries the same account's explicit choice. */  }
    }
}
