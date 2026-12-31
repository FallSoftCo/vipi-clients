import Foundation
import LibSignalClient
import UserNotifications
import VipiCore
import os

/// Refuses HTTP redirects for notification envelope fetches so device credentials never follow redirects.
final class NotificationServiceRefuseRedirects: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) {
        completionHandler(nil)
    }
}

/// Shared Notification Service Extension processor executed by `VipiNotificationService.NotificationService`
/// and directly unit-tested against real `NotificationEnvelope`, `NotificationGroupV2Envelope`, `URLProtocol`,
/// redirect refusal, 800 KB stream cap, grant revocation, wall-clock budget, and expiration handling.
final class NotificationServiceProcessor: @unchecked Sendable {
    static let replyCategoryIdentifier = "vipi.message.reply"
    static let sanctuaryGateFileName = "alone-time-sanctuary-gate.json"
    private static let maxSanctuaryGateBytes = 16_384
    static let maxEnvelopeBytes = 800_000

    struct SanctuaryGateSnapshot: Decodable, Sendable {
        let isActive: Bool
        let expiresAtMs: Int64?
        let vipPeerIds: [String]

        func silences(senderID: String, nowMs: Int64) -> Bool {
            guard isActive else { return false }
            if let expiresAtMs, nowMs >= expiresAtMs { return false }
            let normalized = senderID.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            guard !normalized.isEmpty else { return true }
            return !vipPeerIds.contains {
                $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() == normalized
            }
        }
    }

    static func loadSanctuaryGate(root: URL?) -> SanctuaryGateSnapshot? {
        guard let root else { return nil }
        let fileURL = root.appendingPathComponent(sanctuaryGateFileName, isDirectory: false)
        guard
            let values = try? fileURL.resourceValues(forKeys: [.isSymbolicLinkKey, .isRegularFileKey, .fileSizeKey]),
            values.isSymbolicLink != true,
            values.isRegularFile == true,
            let fileSize = values.fileSize,
            fileSize > 0,
            fileSize <= maxSanctuaryGateBytes,
            let data = try? Data(contentsOf: fileURL),
            data.count <= maxSanctuaryGateBytes
        else { return nil }
        return try? JSONDecoder().decode(SanctuaryGateSnapshot.self, from: data)
    }
    static let defaultEndpoint = URL(
        string: "/v1/notifications/envelope",
        relativeTo: URL(string: CellRoutingStore.activeBootstrapBaseURL)!
    )!.absoluteURL

    static func envelopeEndpoint(for baseEndpoint: URL) -> URL {
        URL(string: "/v1/notifications/envelope", relativeTo: baseEndpoint)?.absoluteURL ?? defaultEndpoint
    }
    static let defaultInvocationBudgetSeconds: TimeInterval = 28
    static let minimumRemainingBudgetSeconds: TimeInterval = 2
    static let expirationDrainBudgetMilliseconds: Int = 250
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "nse")

    enum FinishOutcome: String, Sendable {
        case decryptedDM = "decrypted_dm"
        case decryptedGroup = "decrypted_group"
        case suppressedCall = "suppressed_call"
        case suppressedMuted = "suppressed_muted"
        case suppressedSilent = "suppressed_silent"
        case deferredScheduled = "deferred_scheduled"
        case wakeFallback = "wake_fallback"
        case callUrgencyFallback = "call_urgency_fallback"
        case fallback
    }

    private enum DisplayTarget: Sendable {
        case direct(peer: UUID)
        case group(groupID: UUID)
    }

    private struct CommunicationMetadata: Sendable {
        let senderID: String
        let senderName: String
        let senderAvatarJPEG: Data?
        let isKnownSender: Bool
    }

    private struct Display: Sendable {
        let account: UUID
        let target: DisplayTarget
        let message: UUID
        let title: String
        let body: String
        let repeated: Bool
        let badgeCount: Int?
        let allowReply: Bool
        let resolvedSound: CustomSoundStore.NotificationSoundOutcome
        let communication: CommunicationMetadata?
        var isReply: Bool = false
        var isIncomingCall: Bool = false
        var sanctuarySenderID: String? = nil
    }

    private struct PendingInvocation {
        let original: UNNotificationContent
        let isCallUrgency: Bool
        let delivery: (UNNotificationContent) -> Void
        let cancelState = OSAllocatedUnfairLock(initialState: false)
        var operation: Task<Void, Never>?
    }

    private struct HTTPStatusFailure: Error {
        let status: Int
    }

    private final class StageBox: @unchecked Sendable {
        private let lock = NSLock()
        private var current: String

        init(_ initial: String) { self.current = initial }

        var value: String {
            lock.lock()
            defer { lock.unlock() }
            return current
        }

        func set(_ next: String) {
            lock.lock()
            current = next
            lock.unlock()
        }
    }

    private actor SerialGate {
        private var locked = false
        private var waiters: [CheckedContinuation<Void, Never>] = []

        func acquire() async {
            if !locked {
                locked = true
                return
            }
            await withCheckedContinuation { continuation in
                waiters.append(continuation)
            }
        }

        func release() {
            if waiters.isEmpty {
                locked = false
            } else {
                let next = waiters.removeFirst()
                next.resume()
            }
        }
    }

    private let endpoint: URL
    private let endpointProvider: @Sendable () -> URL
    private func resolvedEndpoint() -> URL { endpointProvider() }
    private let sessionFactory: @Sendable () -> URLSession
    private let grantProvider: @Sendable () throws -> NotificationGrant?
    private let rootProvider: @Sendable () -> URL?
    private let trustRoots: [PublicKey]
    private let nowMs: (@Sendable () -> Int64)?
    private let soundDirectories: [URL]
    private let invocationBudgetSeconds: TimeInterval
    private let expirationDrainBudgetMs: Int
    private let uptimeProvider: @Sendable () -> TimeInterval
    private let onVaultCommitted: @Sendable () -> Void
    private let onVaultCheckpointDecision: (@Sendable (_ skippedForCancellation: Bool) -> Void)?
    private let onFinish:
        (@Sendable (_ outcome: FinishOutcome, _ reason: String, _ decrypted: Bool, _ repeated: Bool) -> Void)?

    private let serialGate = SerialGate()
    private let lock = NSLock()
    private let vaultCriticalGroup = DispatchGroup()
    private var activeRequests: [UUID: PendingInvocation] = [:]

    init(
        endpoint: URL = NotificationServiceProcessor.defaultEndpoint,
        endpointProvider: (@Sendable () -> URL)? = nil,
        sessionFactory: @escaping @Sendable () -> URLSession = NotificationServiceProcessor.makeDefaultSession,
        grantProvider: @escaping @Sendable () throws -> NotificationGrant? = { try NotificationAccess.grant() },
        rootProvider: @escaping @Sendable () -> URL? = { NotificationAccess.root },
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: (@Sendable () -> Int64)? = nil,
        soundDirectories: [URL] = CustomSoundStore.defaultCacheDirectories(),
        invocationBudgetSeconds: TimeInterval = NotificationServiceProcessor.defaultInvocationBudgetSeconds,
        expirationDrainBudgetMs: Int = NotificationServiceProcessor.expirationDrainBudgetMilliseconds,
        uptimeProvider: @escaping @Sendable () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        onVaultCommitted: @escaping @Sendable () -> Void = { NotificationAccess.postNSECommittedNotification() },
        onVaultCheckpointDecision: (@Sendable (_ skippedForCancellation: Bool) -> Void)? = nil,
        onFinish:
            (@Sendable (_ outcome: FinishOutcome, _ reason: String, _ decrypted: Bool, _ repeated: Bool) -> Void)? =
            nil
    ) {
        self.endpoint = endpoint
        if let endpointProvider {
            self.endpointProvider = endpointProvider
        } else if endpoint == Self.defaultEndpoint {
            self.endpointProvider = {
                Self.envelopeEndpoint(for: CellRoutingStore.effectiveAPIBaseURL())
            }
        } else {
            self.endpointProvider = { endpoint }
        }
        self.sessionFactory = sessionFactory
        self.grantProvider = grantProvider
        self.rootProvider = rootProvider
        self.trustRoots = trustRoots
        self.nowMs = nowMs
        self.soundDirectories = soundDirectories
        self.invocationBudgetSeconds = invocationBudgetSeconds
        self.expirationDrainBudgetMs = max(0, expirationDrainBudgetMs)
        self.uptimeProvider = uptimeProvider
        self.onVaultCommitted = onVaultCommitted
        self.onVaultCheckpointDecision = onVaultCheckpointDecision
        self.onFinish = onFinish
    }

    static func makeDefaultSession() -> URLSession {
        makeBoundedSession(requestTimeout: 6, resourceTimeout: 9)
    }

    static func makeBoundedSession(
        requestTimeout: TimeInterval,
        resourceTimeout: TimeInterval
    ) -> URLSession {
        let config = URLSessionConfiguration.ephemeral
        config.httpShouldSetCookies = false
        config.urlCache = nil
        config.timeoutIntervalForRequest = requestTimeout
        config.timeoutIntervalForResource = resourceTimeout
        return URLSession(
            configuration: config,
            delegate: NotificationServiceRefuseRedirects(),
            delegateQueue: nil
        )
    }

    private func remainingBudgetSeconds(since startedAt: TimeInterval) -> TimeInterval {
        let elapsed = max(0, uptimeProvider() - startedAt)
        return invocationBudgetSeconds - elapsed
    }

    func didReceive(
        _ request: UNNotificationRequest,
        withContentHandler contentHandler: @escaping (UNNotificationContent) -> Void
    ) {
        let typedKind = VipiPushKind.parse(userInfo: request.content.userInfo)
        let wakeMeta = DeferredAlertScheduler.wakePushMetadata(request.content.userInfo)
        let isInbox = wakeMeta.isInboxChanged || typedKind != nil
        let isWakeV1 = wakeMeta.isWakeV1
        let isCallUrgency =
            (request.content.userInfo["urgency"] as? String) == "call" || typedKind == .incomingCall
        let candidateTicket = request.content.userInfo["preview"] as? String
        let validTicket = candidateTicket.flatMap { (80...1024).contains($0.utf8.count) ? $0 : nil }
        let rawHintedID =
            (request.content.userInfo["message_id"] as? String)
            ?? (request.content.userInfo["local_message"] as? String)
        let hintedMessageID = rawHintedID.flatMap(UUID.init(uuidString:))
        let rawEntityID = request.content.userInfo["entity_id"] as? String
        let entityID = rawEntityID.flatMap(UUID.init(uuidString:))
        Self.logger.notice(
            "nse_did_receive inbox=\(isInbox, privacy: .public) hasTicket=\(validTicket != nil, privacy: .public)")
        if isWakeV1, validTicket == nil {
            deliverWakeV1Fallback(
                request.content, typedKind: typedKind, wakeMeta: wakeMeta, contentHandler: contentHandler)
            return
        }
        if typedKind == .groupInvite, validTicket == nil {
            scheduleGroupInvite(
                content: request.content, entityID: entityID,
                startedAt: uptimeProvider(), delivery: contentHandler)
            return
        }
        guard isInbox, let ticket = validTicket else {
            deliverNonTicketFallback(
                request.content, isInbox: isInbox, isCallUrgency: isCallUrgency,
                typedKind: typedKind, contentHandler: contentHandler)
            return
        }
        let isHiddenPreview = NotificationCommunicationAvatar.isHiddenPreview(userInfo: request.content.userInfo)
        let captionsAllowed = NotificationAccess.isVoiceNoteCaptionsAllowed(root: rootProvider())
        let startedAt = uptimeProvider()
        let invocationID = UUID()
        let pending = PendingInvocation(
            original: request.content, isCallUrgency: isCallUrgency, delivery: contentHandler, operation: nil)
        let pendingCancel = pending.cancelState
        lock.lock()
        activeRequests[invocationID] = pending
        let task = Task { [weak self] in
            guard let self else { return }
            // Serialize NSE push bursts (`maxConcurrency = 1`) so parallel tasks never stack
            // `MessageVault` handles, 800 KB HTTP buffers, or `TranslationSession` over the 24 MB cap.
            await self.serialGate.acquire()
            defer { Task { await self.serialGate.release() } }
            await self.processSerializedInvocation(
                invocationID: invocationID, ticket: ticket, hintedMessageID: hintedMessageID,
                allowTranscriptPreview: !isHiddenPreview && captionsAllowed,
                startedAt: startedAt, cancelState: pendingCancel)
        }
        if activeRequests[invocationID] != nil {
            activeRequests[invocationID]?.operation = task
        } else {
            task.cancel()
        }
        lock.unlock()
    }

    private func deliverWakeV1Fallback(
        _ content: UNNotificationContent,
        typedKind: VipiPushKind?,
        wakeMeta: PushWakeNotificationMetadata,
        contentHandler: @escaping (UNNotificationContent) -> Void
    ) {
        // `wake-v1` server push wake without preview ticket: deliver privacy-safe typed copy
        // without opening `MessageVault` while suspended (`KB-IOS-I16.3` / `0xdead10cc`).
        let burstCount = wakeMeta.burstCount ?? 1
        let reason = wakeMeta.isHoldBurstWake ? "wake_v1_burst_no_vault" : "wake_v1_no_vault"
        guard let display = content.mutableCopy() as? UNMutableNotificationContent else {
            logFinish(outcome: .wakeFallback, reason: reason, decrypted: false, repeated: false)
            contentHandler(content)
            return
        }
        let kind = typedKind ?? .dmMessage
        display.title = String(localized: "Vipi")
        display.body =
            burstCount >= 2
            ? String(localized: "\(burstCount) new messages")
            : NotificationTaxonomy.fallbackBody(for: kind)
        display.categoryIdentifier = kind.rawValue
        VipiDefaultNotificationSound.applyIfNonCall(to: display, for: kind)
        logFinish(outcome: .wakeFallback, reason: reason, decrypted: false, repeated: false)
        contentHandler(display)
    }

    private func deliverNonTicketFallback(
        _ content: UNNotificationContent,
        isInbox: Bool,
        isCallUrgency: Bool,
        typedKind: VipiPushKind?,
        contentHandler: @escaping (UNNotificationContent) -> Void
    ) {
        if let typedKind, let display = content.mutableCopy() as? UNMutableNotificationContent {
            display.body = NotificationTaxonomy.fallbackBody(for: typedKind)
            display.categoryIdentifier = typedKind.rawValue
            VipiDefaultNotificationSound.applyIfNonCall(to: display, for: typedKind)
            let outcome: FinishOutcome = typedKind == .incomingCall ? .callUrgencyFallback : .fallback
            logFinish(
                outcome: outcome, reason: "typed_kind_no_ticket_\(typedKind.rawValue)",
                decrypted: false, repeated: false)
            contentHandler(display)
            return
        }
        if isInbox, isCallUrgency, content.body == "You have a new message.",
            let display = content.mutableCopy() as? UNMutableNotificationContent
        {
            display.body = NotificationTaxonomy.fallbackBody(for: .incomingCall)
            display.categoryIdentifier = VipiPushKind.incomingCall.rawValue
            logFinish(
                outcome: .callUrgencyFallback, reason: "call_urgency_missing_ticket", decrypted: false,
                repeated: false)
            contentHandler(display)
            return
        }
        let reason = !isInbox ? "non_inbox" : "missing_or_invalid_ticket"
        logFinish(outcome: .fallback, reason: reason, decrypted: false, repeated: false)
        contentHandler(content)
    }

    private func withVaultCriticalSection<T>(
        cancelState: OSAllocatedUnfairLock<Bool>,
        _ body: () throws -> T
    ) throws -> T {
        guard !Task.isCancelled, !cancelState.withLock({ $0 }) else { throw CancellationError() }
        vaultCriticalGroup.enter()
        defer { vaultCriticalGroup.leave() }
        return try body()
    }

    private func processSerializedInvocation(
        invocationID: UUID,
        ticket: String,
        hintedMessageID: UUID?,
        allowTranscriptPreview: Bool,
        startedAt: TimeInterval,
        cancelState: OSAllocatedUnfairLock<Bool>
    ) async {
        let stage = StageBox("budget")
        do {
            try Task.checkCancellation()
            guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
            guard remainingBudgetSeconds(since: startedAt) >= Self.minimumRemainingBudgetSeconds else {
                Self.logger.notice("nse_error stage=budget err=budget_exhausted")
                finish(invocationID: invocationID, outcome: .fallback, reason: "budget_exhausted")
                return
            }
            stage.set("grant")
            guard let grant = try grantProvider(), let root = rootProvider() else {
                Self.logger.notice("nse_error stage=grant err=missing_grant_or_root")
                finish(invocationID: invocationID, outcome: .fallback, reason: "missing_grant_or_root")
                return
            }
            let resolution = try await resolveNotificationCard(
                ticket: ticket, hintedMessageID: hintedMessageID,
                allowTranscriptPreview: allowTranscriptPreview,
                grant: grant, root: root,
                stage: stage, cancelState: cancelState)
            guard let card = resolution.card else {
                finish(invocationID: invocationID, outcome: .fallback, reason: resolution.reason)
                return
            }
            if card.didCommitNewMessage {
                onVaultCommitted()
                // Signal-iOS inline receipt flush: MessageVault is already CLOSED here.
                // Flush coalesced sealed delivery receipts + batch server ACK within budget.
                let flushNowMs = nowMs?() ?? Int64(Date().timeIntervalSince1970 * 1000)
                _ = await NotificationServiceReceiptFlush.flushInlineDeliveryReceipts(
                    grant: grant,
                    root: root,
                    baseEndpoint: resolvedEndpoint(),
                    remainingBudgetSeconds: remainingBudgetSeconds(since: startedAt),
                    trustRoots: trustRoots,
                    nowMs: flushNowMs,
                    sessionFactory: sessionFactory
                )
            }
            let body: String
            if card.immersion != nil,
                remainingBudgetSeconds(since: startedAt) >= Self.minimumRemainingBudgetSeconds
            {
                stage.set("immersion")
                body = try await applyBoundedImmersion(
                    for: card, grant: grant, root: root, cancelState: cancelState)
            } else {
                body = card.body
            }
            stage.set("grant_recheck")
            guard try grantProvider() == grant else {
                Self.logger.notice("nse_error stage=grant_recheck err=grant_changed")
                finish(invocationID: invocationID, outcome: .fallback, reason: "grant_changed")
                return
            }
            await finalizeCardDisplay(
                invocationID: invocationID, account: grant.account, card: card, body: body,
                allowPreview: allowTranscriptPreview, startedAt: startedAt,
                cancelState: cancelState, outcome: resolution.outcome, reason: resolution.reason)
        } catch let suppression as CallNotificationSuppression {
            let errLabel = Self.classifyNonPIIError(suppression)
            Self.logger.notice(
                "nse_error stage=\(stage.value, privacy: .public) err=\(errLabel, privacy: .public)")
            finish(invocationID: invocationID, suppressedCall: true, outcome: .suppressedCall, reason: errLabel)
        } catch let suppression as ChatNotificationSuppression {
            switch suppression {
            case .muted(let badge, let didCommit):
                if didCommit { onVaultCommitted() }
                finish(
                    invocationID: invocationID,
                    suppressedMuted: true,
                    mutedBadgeCount: badge,
                    outcome: .suppressedMuted,
                    reason: "conversation_muted"
                )
            case .silent(let badge, let didCommit):
                if didCommit { onVaultCommitted() }
                finish(
                    invocationID: invocationID,
                    suppressedMuted: true,
                    mutedBadgeCount: badge,
                    outcome: .suppressedSilent,
                    reason: "etiquette_silent"
                )
            case .deferred(
                let account, let convID, let scope, let targetID,
                let releaseAtMs, let heldCount, let badge, let didCommit):
                if didCommit { onVaultCommitted() }
                _ = await DeferredAlertScheduler.scheduleRelease(
                    account: account, conversationID: convID, scope: scope,
                    targetID: targetID, releaseAtMs: releaseAtMs, heldCount: heldCount)
                finish(
                    invocationID: invocationID,
                    suppressedMuted: true,
                    mutedBadgeCount: badge,
                    outcome: .deferredScheduled,
                    reason: "etiquette_deferred"
                )
            }
        } catch {
            let errLabel = Self.classifyNonPIIError(error)
            Self.logger.notice(
                "nse_error stage=\(stage.value, privacy: .public) err=\(errLabel, privacy: .public)")
            finish(invocationID: invocationID, outcome: .fallback, reason: "\(stage.value):\(errLabel)")
        }
    }

    private func scheduleGroupInvite(
        content: UNNotificationContent,
        entityID: UUID?,
        startedAt: TimeInterval,
        delivery: @escaping (UNNotificationContent) -> Void
    ) {
        let invocationID = UUID()
        let pending = PendingInvocation(
            original: content, isCallUrgency: false, delivery: delivery, operation: nil)
        let pendingCancel = pending.cancelState
        lock.lock()
        activeRequests[invocationID] = pending
        let task = Task { [weak self] in
            guard let self else { return }
            await self.serialGate.acquire()
            defer { Task { await self.serialGate.release() } }
            await self.processGroupInviteNotification(
                invocationID: invocationID, entityID: entityID,
                startedAt: startedAt, cancelState: pendingCancel)
        }
        if activeRequests[invocationID] != nil {
            activeRequests[invocationID]?.operation = task
        } else {
            task.cancel()
        }
        lock.unlock()
    }

    private func processGroupInviteNotification(
        invocationID: UUID,
        entityID: UUID?,
        startedAt: TimeInterval,
        cancelState: OSAllocatedUnfairLock<Bool>
    ) async {
        let original = lock.withLock { activeRequests[invocationID]?.original }
        guard let original else { return }
        var body = NotificationTaxonomy.fallbackBody(for: .groupInvite)
        var decrypted = false
        if !cancelState.withLock({ $0 }),
            remainingBudgetSeconds(since: startedAt) >= NotificationServiceReceiptFlush.minimumRemainingBudgetSeconds,
            let grant = try? grantProvider(),
            let root = rootProvider()
        {
            let flushNowMs = nowMs?() ?? Int64(Date().timeIntervalSince1970 * 1000)
            let enriched = await NotificationServiceReceiptFlush.enrichGroupInviteNotification(
                entityID: entityID,
                grant: grant,
                root: root,
                baseEndpoint: resolvedEndpoint(),
                trustRoots: trustRoots,
                nowMs: flushNowMs,
                sessionFactory: sessionFactory
            )
            body = enriched.body
            decrypted = enriched.decryptedTitle
        }
        let pending = lock.withLock { activeRequests.removeValue(forKey: invocationID) }
        guard let pending else { return }
        let delivered: UNNotificationContent
        if let display = original.mutableCopy() as? UNMutableNotificationContent {
            display.title = String(localized: "Invitations")
            display.body = body
            display.categoryIdentifier = VipiPushKind.groupInvite.rawValue
            display.sound = VipiDefaultNotificationSound.notificationSound(for: .groupInvite)
            delivered = display
        } else {
            delivered = original
        }
        logFinish(outcome: .fallback, reason: "group_invite", decrypted: decrypted, repeated: false)
        pending.delivery(delivered)
    }

    private struct ResolvedCard: Sendable {
        let id: UUID
        let target: DisplayTarget
        let acceptedAt: Double
        let title: String
        let body: String
        let repeated: Bool
        let immersion: NotificationImmersion?
        let device: DeviceCredential
        let didCommitNewMessage: Bool
        let badgeCount: Int?
        let allowReply: Bool
        let resolvedSound: CustomSoundStore.NotificationSoundOutcome
        let communication: CommunicationMetadata?
        var isReply: Bool = false
        var isIncomingCall: Bool = false
        var sanctuarySenderID: String? = nil
    }

    private struct CardResolution: Sendable {
        let card: ResolvedCard?
        let outcome: FinishOutcome
        let reason: String
    }

    private enum EnvelopeFetchResult {
        case direct(NotificationEnvelope)
        case groupV2(NotificationGroupV2Envelope)
        case notFound(hintedMessageID: UUID?)
    }

    private func fetchEnvelope(ticket: String, device: DeviceCredential) async throws -> EnvelopeFetchResult {
        var lookup = URLRequest(url: resolvedEndpoint())
        lookup.httpMethod = "POST"
        lookup.httpBody = try JSONEncoder().encode(["ticket": ticket])
        lookup.setValue("application/json", forHTTPHeaderField: "Content-Type")
        lookup.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        lookup.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        let session = sessionFactory()
        defer { session.invalidateAndCancel() }
        let (data, httpResponse) = try await BoundedHTTPClient.data(
            for: lookup,
            using: session,
            maxBytes: Self.maxEnvelopeBytes
        )
        if httpResponse.statusCode == 200 {
            struct KindProbe: Decodable { let kind: String? }
            let probe = try? JSONDecoder().decode(KindProbe.self, from: data)
            if probe?.kind == "group_v2" {
                return .groupV2(try JSONDecoder().decode(NotificationGroupV2Envelope.self, from: data))
            }
            return .direct(try JSONDecoder().decode(NotificationEnvelope.self, from: data))
        }
        if httpResponse.statusCode == 404 {
            struct NotFoundHint: Decodable {
                let id: UUID?
                let message_id: UUID?
            }
            let hint = try? JSONDecoder().decode(NotFoundHint.self, from: data)
            return .notFound(hintedMessageID: hint?.message_id ?? hint?.id)
        }
        throw HTTPStatusFailure(status: httpResponse.statusCode)
    }

    private func resolveNotificationCard(
        ticket: String, hintedMessageID: UUID?, allowTranscriptPreview: Bool,
        grant: NotificationGrant, root: URL,
        stage: StageBox, cancelState: OSAllocatedUnfairLock<Bool>
    ) async throws -> CardResolution {
        // Phase 1: Read registered device credentials and CLOSE MessageVault BEFORE HTTPS!
        stage.set("vault_open")
        let device: DeviceCredential = try withVaultCriticalSection(cancelState: cancelState) {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            return try DeviceCredential.registered(vault: vault)
        }
        try Task.checkCancellation()
        guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
        // Phase 2: Bounded HTTPS fetch with zero SQLite handles open.
        stage.set("fetch")
        let fetched = try await fetchEnvelope(ticket: ticket, device: device)
        try Task.checkCancellation()
        guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
        // Phase 3: Reopen MessageVault strictly for local Signal decrypt or local-vault fallback,
        // passively checkpoint WAL if > 2 MiB (skipped on cancellation/expiration),
        // then CLOSE MessageVault BEFORE TranslationSession!
        stage.set("vault_open")
        return try withVaultCriticalSection(cancelState: cancelState) {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer {
                let skipCheckpoint = Task.isCancelled || cancelState.withLock { $0 }
                onVaultCheckpointDecision?(skipCheckpoint)
                if !skipCheckpoint {
                    _ = vault.checkpointWalPassivelyIfNeeded()
                }
                try? vault.close()
            }
            switch fetched {
            case .direct(let match):
                return try resolveDirectMatch(
                    match, grant: grant, vault: vault, device: device,
                    allowTranscriptPreview: allowTranscriptPreview,
                    stage: stage, cancelState: cancelState)
            case .groupV2(let groupMatch):
                return try resolveGroupV2Match(
                    groupMatch, grant: grant, vault: vault, device: device,
                    allowTranscriptPreview: allowTranscriptPreview,
                    stage: stage, cancelState: cancelState)
            case .notFound(let responseHintID):
                stage.set("build_card")
                let fallback = try resolveDirectLocalFallback(
                    grant: grant, vault: vault, device: device,
                    hintedMessageID: responseHintID ?? hintedMessageID,
                    allowTranscriptPreview: allowTranscriptPreview,
                    cancelState: cancelState)
                if let card = fallback.card {
                    return CardResolution(card: card, outcome: .decryptedDM, reason: "local_fallback_404")
                }
                return CardResolution(
                    card: nil, outcome: .fallback,
                    reason: "http_404:\(fallback.dropReason ?? "fallback_nil")")
            }
        }
    }

    private func resolveDirectMatch(
        _ match: NotificationEnvelope,
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        allowTranscriptPreview: Bool,
        stage: StageBox,
        cancelState: OSAllocatedUnfairLock<Bool>
    ) throws -> CardResolution {
        if match.already_delivered == true || match.messages.isEmpty {
            stage.set("build_card")
            let fallback = try resolveDirectLocalFallback(
                grant: grant, vault: vault, device: device,
                hintedMessageID: match.effectiveMessageID,
                allowTranscriptPreview: allowTranscriptPreview,
                cancelState: cancelState)
            if let card = fallback.card {
                return CardResolution(
                    card: card, outcome: .decryptedDM, reason: "local_fallback_already_delivered")
            }
            return CardResolution(
                card: nil, outcome: .fallback,
                reason: "already_delivered:\(fallback.dropReason ?? "fallback_nil")")
        }
        let card = try match.previewCardWithPeer(
            grant: grant, vault: vault, device: device, trustRoots: trustRoots,
            nowMs: nowMs?(), soundDirectories: soundDirectories,
            allowTranscriptPreview: allowTranscriptPreview, onStage: { stage.set($0) }
        ) {
            try Task.checkCancellation()
            guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
            return try self.grantProvider()
        }
        let badge = try? vault.readTransaction {
            try NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: grant.account)
        }
        let directAvatar: Data? =
            card.allowReply
            ? (try? vault.readTransaction {
                NotificationCommunicationAvatar.readVaultAvatarJPEG(vault: vault, account: card.peer)
            }) ?? nil
            : nil
        let directComm: CommunicationMetadata? =
            card.allowReply
            ? CommunicationMetadata(
                senderID: card.peer.uuidString.lowercased(),
                senderName: card.sender,
                senderAvatarJPEG: directAvatar,
                isKnownSender: true
            )
            : nil
        return CardResolution(
            card: ResolvedCard(
                id: match.effectiveMessageID, target: .direct(peer: card.peer), acceptedAt: match.accepted_at,
                title: card.sender, body: card.body, repeated: card.repeated,
                immersion: card.immersion, device: device, didCommitNewMessage: true,
                badgeCount: badge, allowReply: card.allowReply, resolvedSound: card.resolvedSound,
                communication: directComm, isReply: card.isReply, isIncomingCall: card.isIncomingCall),
            outcome: .decryptedDM,
            reason: "ok")
    }

    private func resolveGroupV2Match(
        _ groupMatch: NotificationGroupV2Envelope,
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        allowTranscriptPreview: Bool,
        stage: StageBox,
        cancelState: OSAllocatedUnfairLock<Bool>
    ) throws -> CardResolution {
        let result = try groupMatch.previewWithDropReason(
            grant: grant, vault: vault, device: device, trustRoots: trustRoots,
            nowMs: nowMs?(), soundDirectories: soundDirectories,
            allowTranscriptPreview: allowTranscriptPreview, onStage: { stage.set($0) },
            checkGrant: {
                try Task.checkCancellation()
                guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
                return try self.grantProvider()
            })
        guard let card = result.card else {
            return CardResolution(
                card: nil, outcome: .fallback, reason: result.dropReason ?? "group_preview_nil")
        }
        let groupComm = Self.readGroupCommunicationMetadata(
            vault: vault,
            groupID: card.groupID,
            messageID: card.messageID,
            serverSenderNameByID: Dictionary(
                groupMatch.messages.compactMap { item in
                    guard let name = item.sender_display_name, !name.isEmpty else { return nil }
                    return (item.sender_id, name)
                },
                uniquingKeysWith: { _, latest in latest }
            )
        )
        let groupSenderID =
            groupComm?.senderID
            ?? groupMatch.messages.first(where: { $0.message_id == card.messageID })?.sender_id.uuidString
            .lowercased()
        return CardResolution(
            card: ResolvedCard(
                id: card.messageID, target: .group(groupID: card.groupID), acceptedAt: groupMatch.accepted_at,
                title: card.title, body: card.body, repeated: card.repeated,
                immersion: nil, device: device, didCommitNewMessage: card.didCommitNewMessage,
                badgeCount: card.badgeCount, allowReply: true, resolvedSound: card.resolvedSound,
                communication: groupComm, isReply: card.isReply,
                sanctuarySenderID: groupSenderID),
            outcome: .decryptedGroup,
            reason: "ok")
    }

    private func resolveDirectLocalFallback(
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        hintedMessageID: UUID?,
        allowTranscriptPreview: Bool,
        cancelState: OSAllocatedUnfairLock<Bool>
    ) throws -> (card: ResolvedCard?, dropReason: String?) {
        let result = try NotificationEnvelope.localVaultFallbackPreviewWithReason(
            grant: grant,
            vault: vault,
            device: device,
            hintedMessageID: hintedMessageID,
            nowMs: nowMs?(),
            soundDirectories: soundDirectories,
            allowTranscriptPreview: allowTranscriptPreview,
            checkGrant: {
                try Task.checkCancellation()
                guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
                return try self.grantProvider()
            }
        )
        guard let fallback = result.card else { return (nil, result.dropReason) }
        let badge = try? vault.readTransaction {
            try NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: grant.account)
        }
        let fallbackAvatar: Data? =
            fallback.allowReply
            ? (try? vault.readTransaction {
                NotificationCommunicationAvatar.readVaultAvatarJPEG(vault: vault, account: fallback.peer)
            }) ?? nil
            : nil
        let fallbackComm: CommunicationMetadata? =
            fallback.allowReply
            ? CommunicationMetadata(
                senderID: fallback.peer.uuidString.lowercased(),
                senderName: fallback.sender,
                senderAvatarJPEG: fallbackAvatar,
                isKnownSender: true
            )
            : nil
        return (
            ResolvedCard(
                id: fallback.id, target: .direct(peer: fallback.peer), acceptedAt: fallback.acceptedAt,
                title: fallback.sender, body: fallback.body, repeated: fallback.repeated,
                immersion: fallback.immersion, device: device, didCommitNewMessage: false,
                badgeCount: badge, allowReply: fallback.allowReply, resolvedSound: fallback.resolvedSound,
                communication: fallbackComm, isReply: fallback.isReply, isIncomingCall: fallback.isIncomingCall),
            nil
        )
    }

    private static func readGroupCommunicationMetadata(
        vault: MessageVault,
        groupID: UUID,
        messageID: UUID,
        serverSenderNameByID: [UUID: String]
    ) -> CommunicationMetadata? {
        let groupKey = groupID.uuidString.lowercased()
        let msgKey = messageID.uuidString.lowercased()
        return
            (try? vault.readTransaction {
                guard let msgBytes = try vault.get("group-message", groupKey + "/" + msgKey),
                    let saved = try? JSONDecoder().decode(
                        NotificationGroupV2Envelope.StoredGroupMessage.self, from: msgBytes)
                else { return nil }
                let senderKey = saved.sender.uuidString.lowercased()
                let senderName = try NotificationGroupV2Envelope.resolveGroupSenderNameInTransaction(
                    vault: vault,
                    groupKey: groupKey,
                    senderKey: senderKey,
                    serverDisplayName: serverSenderNameByID[saved.sender]
                )
                let avatar = NotificationCommunicationAvatar.readVaultAvatarJPEG(vault: vault, account: saved.sender)
                return CommunicationMetadata(
                    senderID: senderKey,
                    senderName: senderName,
                    senderAvatarJPEG: avatar,
                    isKnownSender: true
                )
            }) ?? nil
    }

    private func applyBoundedImmersion(
        for card: ResolvedCard, grant: NotificationGrant, root: URL,
        cancelState: OSAllocatedUnfairLock<Bool>
    ) async throws -> String {
        guard case .direct(let peer) = card.target, let plan = card.immersion else { return card.body }
        // Phase 4: Run bounded translation with zero SQLite locks held.
        let prediction =
            plan.request == nil
            ? nil
            : await NotificationImmersion.boundedPrediction {
                await plan.installedPrediction()
            }
        try Task.checkCancellation()
        guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
        let current: NotificationLanguage? = try withVaultCriticalSection(cancelState: cancelState) {
            let vault = try MessageVault(account: grant.account, directory: root, previewKey: grant.key)
            defer { try? vault.close() }
            return try NotificationEnvelope.currentLanguage(
                messageID: card.id, peer: peer, acceptedAt: card.acceptedAt,
                grant: grant, vault: vault, device: card.device
            ) {
                try Task.checkCancellation()
                guard !cancelState.withLock({ $0 }) else { throw CancellationError() }
                return try self.grantProvider()
            }
        }
        if current == plan.language {
            let line = NotificationAccess.line(plan.face(prediction: prediction), preserveIsolates: true)
            if !line.isEmpty { return line }
        }
        return card.body
    }

    private func logFinish(outcome: FinishOutcome, reason: String, decrypted: Bool, repeated: Bool) {
        Self.logger.notice(
            "nse_finish outcome=\(outcome.rawValue, privacy: .public) reason=\(reason, privacy: .public) decrypted=\(decrypted, privacy: .public) repeated=\(repeated, privacy: .public)"
        )
        onFinish?(outcome, reason, decrypted, repeated)
    }

    private func finalizeCardDisplay(
        invocationID: UUID,
        account: UUID,
        card: ResolvedCard,
        body: String,
        allowPreview: Bool,
        startedAt: TimeInterval,
        cancelState: OSAllocatedUnfairLock<Bool>,
        outcome: FinishOutcome,
        reason: String
    ) async {
        let displayCard = Display(
            account: account, target: card.target, message: card.id,
            title: card.title, body: body, repeated: card.repeated,
            badgeCount: card.badgeCount, allowReply: card.allowReply,
            resolvedSound: card.resolvedSound, communication: card.communication,
            isReply: card.isReply, isIncomingCall: card.isIncomingCall,
            sanctuarySenderID: card.sanctuarySenderID)
        let preparedContent = await prepareCommunicationContentIfAllowed(
            invocationID: invocationID, card: displayCard, allowPreview: allowPreview,
            startedAt: startedAt, cancelState: cancelState)
        finish(
            invocationID: invocationID, card: displayCard, preparedContent: preparedContent,
            outcome: outcome, reason: reason)
    }

    private func isSanctuarySilenced(
        target: DisplayTarget,
        communication: CommunicationMetadata?,
        sanctuarySenderID explicitSenderID: String?
    ) -> Bool {
        let sanctuarySenderID: String
        switch target {
        case .direct(let peer):
            sanctuarySenderID = peer.uuidString.lowercased()
        case .group:
            sanctuarySenderID = (explicitSenderID ?? communication?.senderID ?? "").lowercased()
        }
        let effectiveNowMs = nowMs?() ?? Int64(Date().timeIntervalSince1970 * 1_000)
        guard let gate = Self.loadSanctuaryGate(root: rootProvider()) else { return false }
        return gate.silences(senderID: sanctuarySenderID, nowMs: effectiveNowMs)
    }

    private func populateDisplayContent(_ display: UNMutableNotificationContent, for card: Display) -> Bool {
        let silenced = isSanctuarySilenced(
            target: card.target, communication: card.communication,
            sanctuarySenderID: card.sanctuarySenderID)
        if silenced {
            display.title = ""
            display.body = String(localized: "You have a new message.")
            display.categoryIdentifier = ""
            display.sound = nil
            display.interruptionLevel = .passive
        } else {
            display.title = card.title
            display.body = card.body
            display.categoryIdentifier = card.allowReply ? Self.replyCategoryIdentifier : ""
            if card.repeated {
                display.sound = nil
            } else {
                switch card.resolvedSound {
                case .custom(let filename):
                    display.sound = UNNotificationSound(named: UNNotificationSoundName(rawValue: filename))
                case .defaultSound:
                    display.sound =
                        card.isIncomingCall
                        ? .default
                        : VipiDefaultNotificationSound.notificationSound(
                            isReply: card.isReply, messageId: card.message.uuidString)
                case .silent:
                    display.sound = nil
                }
            }
        }
        if let badge = card.badgeCount, badge >= 0 {
            display.badge = NSNumber(value: badge)
        }
        switch card.target {
        case .direct(let peer):
            display.threadIdentifier = "vipi-direct-\(peer.uuidString.lowercased())"
            display.userInfo = [
                "kind": "inbox_changed", "local_account": card.account.uuidString,
                "local_peer": peer.uuidString, "local_message": card.message.uuidString
            ]
        case .group(let groupID):
            display.threadIdentifier = "vipi-group-\(groupID.uuidString.lowercased())"
            display.userInfo = [
                "kind": "inbox_changed", "local_account": card.account.uuidString,
                "vipi_group_id": groupID.uuidString.lowercased(), "local_message": card.message.uuidString
            ]
        }
        return silenced
    }

    private func activeOriginalContent(for invocationID: UUID) -> UNNotificationContent? {
        lock.lock()
        defer { lock.unlock() }
        return activeRequests[invocationID]?.original
    }

    private func prepareCommunicationContentIfAllowed(
        invocationID: UUID,
        card: Display,
        allowPreview: Bool,
        startedAt: TimeInterval,
        cancelState: OSAllocatedUnfairLock<Bool>
    ) async -> UNMutableNotificationContent? {
        guard !Task.isCancelled, !cancelState.withLock({ $0 }) else { return nil }
        guard let original = activeOriginalContent(for: invocationID),
            let display = original.mutableCopy() as? UNMutableNotificationContent
        else { return nil }
        let silenced = populateDisplayContent(display, for: card)
        guard !silenced, allowPreview, let comm = card.communication, comm.isKnownSender else {
            return display
        }
        let isGroup: Bool
        let conversationID: String
        switch card.target {
        case .direct(let peer):
            isGroup = false
            conversationID = peer.uuidString.lowercased()
        case .group(let groupID):
            isGroup = true
            conversationID = groupID.uuidString.lowercased()
        }
        guard
            let intent = NotificationCommunicationAvatar.buildCommunicationIntent(
                conversationID: conversationID,
                isGroup: isGroup,
                threadTitle: card.title,
                senderID: comm.senderID,
                senderName: comm.senderName,
                senderPhotoData: comm.senderAvatarJPEG,
                isKnownSender: comm.isKnownSender,
                allowPreview: allowPreview
            )
        else {
            return display
        }
        let remainingMs = Int64(max(0, remainingBudgetSeconds(since: startedAt) * 1_000.0))
        let donationTimeoutMs = min(1_500, max(200, remainingMs / 2))
        return await NotificationCommunicationAvatar.applyCommunicationIntent(
            to: display,
            intent: intent,
            donationTimeoutMilliseconds: donationTimeoutMs
        )
    }

    private func finish(
        invocationID: UUID,
        card: Display? = nil,
        preparedContent: UNMutableNotificationContent? = nil,
        suppressedCall: Bool = false,
        suppressedMuted: Bool = false,
        mutedBadgeCount: Int? = nil,
        outcome: FinishOutcome = .fallback,
        reason: String = "unspecified"
    ) {
        lock.lock()
        let pending = activeRequests.removeValue(forKey: invocationID)
        lock.unlock()
        guard let pending else { return }
        var result = pending.original
        var resolvedOutcome = outcome
        if let preparedContent {
            result = preparedContent
        } else if let card, let display = pending.original.mutableCopy() as? UNMutableNotificationContent {
            _ = populateDisplayContent(display, for: card)
            result = display
        } else if suppressedMuted,
            let display = pending.original.mutableCopy() as? UNMutableNotificationContent
        {
            display.title = ""
            display.body = String(localized: "You have a new message.")
            display.categoryIdentifier = ""
            display.sound = nil
            display.interruptionLevel = .passive
            if let badge = mutedBadgeCount, badge >= 0 {
                display.badge = NSNumber(value: badge)
            }
            result = display
            resolvedOutcome = outcome == .fallback ? .suppressedMuted : outcome
        } else if suppressedCall,
            pending.isCallUrgency || pending.original.body == "You have a new message.",
            let display = pending.original.mutableCopy() as? UNMutableNotificationContent
        {
            display.body = String(localized: "Call ended")
            display.sound = nil
            result = display
            resolvedOutcome = .suppressedCall
        } else if pending.isCallUrgency, pending.original.body == "You have a new message.",
            let display = pending.original.mutableCopy() as? UNMutableNotificationContent
        {
            display.body = String(localized: "Incoming voice call")
            result = display
            resolvedOutcome = .callUrgencyFallback
        }
        logFinish(outcome: resolvedOutcome, reason: reason, decrypted: card != nil, repeated: card?.repeated == true)
        pending.delivery(result)
    }

    static func classifyNonPIIError(_ error: Error) -> String {
        if let suppression = error as? CallNotificationSuppression {
            switch suppression {
            case .expiredOffer: return "call_offer_expired"
            case .nonOfferSignal: return "call_signal_non_offer"
            }
        }
        if let grantError = error as? NotificationAccess.GrantError {
            switch grantError {
            case .keychainInteractionNotAllowed: return "errSecInteractionNotAllowed"
            case .keychainStatus(let status): return "keychain(\(status))"
            }
        }
        if let vaultError = error as? MessageVault.Failure {
            return MessageVault.nonPIILogDescription(vaultError)
        }
        if MessageVault.classify(error) == .storageFull {
            return MessageVault.nonPIILogDescription(error)
        }
        if let httpError = error as? HTTPStatusFailure {
            return "http(\(httpError.status))"
        }
        if error is CancellationError { return "cancelled" }
        if let urlError = error as? URLError { return "url(\(urlError.code.rawValue))" }
        if let signalError = error as? SignalError {
            switch signalError {
            case .duplicatedMessage: return "signal_duplicate"
            case .untrustedIdentity: return "signal_untrusted_identity"
            case .invalidSignature: return "signal_invalid_signature"
            case .sessionNotFound: return "signal_session_not_found"
            default: return "signal_error"
            }
        }
        return String(describing: type(of: error))
    }

    func serviceExtensionTimeWillExpire() {
        lock.lock()
        let pending = Array(activeRequests.values)
        activeRequests.removeAll()
        lock.unlock()
        Self.logger.notice("nse_time_will_expire pending=\(pending.count, privacy: .public)")
        guard !pending.isEmpty else { return }
        for item in pending {
            item.cancelState.withLock { $0 = true }
            item.operation?.cancel()
        }
        // Bound the drain to <= 250ms so any in-flight SQLite transaction closes cleanly
        // without truncating WAL or hanging past the OS extension termination grace window.
        let started = uptimeProvider()
        let waitResult = vaultCriticalGroup.wait(timeout: .now() + .milliseconds(expirationDrainBudgetMs))
        let elapsedMs = Int(((max(0, uptimeProvider() - started)) * 1_000).rounded())
        let timedOut = waitResult == .timedOut
        Self.logger.notice(
            "nse_time_will_expire_drain timedOut=\(timedOut, privacy: .public) elapsedMs=\(elapsedMs, privacy: .public)"
        )
        for item in pending {
            logFinish(outcome: .fallback, reason: "extension_time_expired", decrypted: false, repeated: false)
            item.delivery(item.original)
        }
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    struct MainAppVaultAccess: Sendable {
        let account: UUID
        let directory: URL
        let key: Data
    }

    static func resolveMainAppVaultAccess(
        readKeychain: (String) throws -> Data? = KeychainStore.read(account:),
        sharedRoot: URL? = NotificationAccess.root,
        legacyRoot: URL = NotificationAccess.legacyRoot
    ) -> MainAppVaultAccess? {
        guard let sessionData = try? readKeychain("session"),
            let session = try? JSONDecoder().decode(VipiSession.self, from: sessionData),
            let profileData = try? readKeychain("profile-" + session.userID),
            let profile = try? JSONDecoder().decode(ChatProfile.self, from: profileData)
        else { return nil }
        let accountKey = profile.id.uuidString.lowercased()
        guard let vaultKey = try? readKeychain("messages-" + accountKey), vaultKey.count == 32 else {
            return nil
        }
        let fm = FileManager.default
        let candidates = [sharedRoot, legacyRoot].compactMap(\.self)
        guard
            let root = candidates.first(where: { candidate in
                fm.fileExists(
                    atPath: candidate.appendingPathComponent(accountKey, isDirectory: true)
                        .appendingPathComponent("messages.sqlite").path)
            })
        else {
            return nil
        }
        return MainAppVaultAccess(account: profile.id, directory: root, key: vaultKey)
    }

    /// Fetches and decrypts an incoming VoIP call offer ticket headlessly for `PushKitBridge`
    /// when the app is woken in the background before `ChatSession` attaches, using the main
    /// app's own Keychain credentials and encrypted vault (independent of NSE preview grants)
    /// while keeping SQLite strictly closed across the HTTPS round trip.
    static func fetchDecryptedCallOffer(
        ticket: String,
        endpoint: URL = NotificationServiceProcessor.defaultEndpoint,
        sessionFactory: @Sendable () -> URLSession = NotificationServiceProcessor.makeDefaultSession,
        vaultAccessProvider: @Sendable () -> MainAppVaultAccess? = { resolveMainAppVaultAccess() },
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: Int64? = nil
    ) async -> NotificationEnvelope.DecryptedCallOfferResult? {
        guard (80...1024).contains(ticket.utf8.count),
            let access = vaultAccessProvider()
        else { return nil }
        let device: DeviceCredential
        do {
            let vault = try MessageVault(account: access.account, directory: access.directory, previewKey: access.key)
            defer {
                try? vault.checkpointAndSuspend(skipCheckpoint: { Task.isCancelled })
                try? vault.close()
            }
            device = try DeviceCredential.registered(vault: vault)
        } catch {
            return nil
        }
        let resolvedURL =
            endpoint == Self.defaultEndpoint
            ? Self.envelopeEndpoint(for: CellRoutingStore.effectiveAPIBaseURL())
            : endpoint
        let match: NotificationEnvelope
        do {
            var lookup = URLRequest(url: resolvedURL)
            lookup.httpMethod = "POST"
            lookup.httpBody = try JSONEncoder().encode(["ticket": ticket])
            lookup.setValue("application/json", forHTTPHeaderField: "Content-Type")
            lookup.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
            lookup.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
            let session = sessionFactory()
            defer { session.invalidateAndCancel() }
            let (data, response) = try await BoundedHTTPClient.data(
                for: lookup, using: session, maxBytes: Self.maxEnvelopeBytes)
            guard response.statusCode == 200 else { return nil }
            match = try JSONDecoder().decode(NotificationEnvelope.self, from: data)
        } catch {
            return nil
        }
        do {
            let vault = try MessageVault(account: access.account, directory: access.directory, previewKey: access.key)
            defer {
                try? vault.checkpointAndSuspend(skipCheckpoint: { Task.isCancelled })
                try? vault.close()
            }
            return try match.decryptCallOfferForMainApp(
                account: access.account, vault: vault, device: device, trustRoots: trustRoots, nowMs: nowMs)
        } catch {
            return nil
        }
    }
    #endif
}
