import CallKit
import Foundation
import PushKit
import UIKit
import VipiCore
import os

/// Bridges Apple PushKit (`PKPushRegistry`, `.voIP`) with `CallKitBridge` and `ChatSession`.
///
/// Apple iOS 13+ PushKit Contract:
/// - Inside `pushRegistry(_:didReceiveIncomingPushWith:for:completion:)`, `CXProvider.reportNewIncomingCall`
///   MUST be invoked **synchronously before returning** on every `.voIP` push, even if the encrypted
///   offer later turns out stale, cancelled, or blocked.
/// - Once the encrypted offer is fetched/decrypted asynchronously, this bridge either updates the
///   already-reported CallKit call (`reportCall(with:updated:)`) or ends it cleanly (`.remoteEnded`),
///   persisting cold-launch provisional state until `attach(chat)` hands it off to `VoiceCallController`.
/// - Registers the VoIP push token via `PUT /v1/devices/push` with `provider: "apns_voip"`.
@MainActor final class PushKitBridge: NSObject, PKPushRegistryDelegate {
    struct HeadlessVoipOffer: Equatable, Sendable {
        let callID: UUID
        let peerName: String
        let peerHandle: String
        let peer: UUID?
        let signal: CallSignalPayload?
        let previewsAllowed: Bool

        init(
            callID: UUID,
            peerName: String,
            peerHandle: String,
            peer: UUID? = nil,
            signal: CallSignalPayload? = nil,
            previewsAllowed: Bool = true
        ) {
            self.callID = callID
            self.peerName = peerName
            self.peerHandle = peerHandle
            self.peer = peer
            self.signal = signal
            self.previewsAllowed = previewsAllowed
        }
    }

    struct PendingColdLaunchCall: Equatable, Sendable {
        let provisionalUUID: UUID
        let createdAtMs: Int64
        var resolvedOffer: HeadlessVoipOffer?
        var pendingAnswer: Bool = false
        var pendingEnd: Bool = false
        var pendingMuted: Bool? = nil
    }

    private final class PushCompletionState: @unchecked Sendable {
        /// Safety: `PKPushRegistryDelegate`'s completion block is non-`@Sendable` in Obj-C headers
        /// because `PushKitBridge` creates `PKPushRegistry(queue: .main)`. `PushCompletionState`
        /// consumes it at most once under `lock` and invokes it exclusively on the main thread.
        private struct CompletionBox: @unchecked Sendable {
            let run: () -> Void
        }

        private let lock = NSLock()
        private var handler: CompletionBox?
        private var finished = false
        private var reportFailed = false
        private var timedOut = false

        init(_ handler: @escaping () -> Void) {
            self.handler = CompletionBox(run: handler)
        }

        var didReportFail: Bool {
            lock.lock()
            defer { lock.unlock() }
            return reportFailed
        }

        var isAborted: Bool {
            lock.lock()
            defer { lock.unlock() }
            return reportFailed || timedOut
        }

        private static func invokeOnMain(_ callback: CompletionBox?) {
            guard let callback else { return }
            if Thread.isMainThread {
                callback.run()
            } else {
                DispatchQueue.main.async {
                    callback.run()
                }
            }
        }

        func finish() {
            let callback: CompletionBox?
            lock.lock()
            finished = true
            callback = handler
            handler = nil
            lock.unlock()
            Self.invokeOnMain(callback)
        }

        func markReportFailed() {
            let callback: CompletionBox?
            lock.lock()
            reportFailed = true
            finished = true
            callback = handler
            handler = nil
            lock.unlock()
            Self.invokeOnMain(callback)
        }

        func markTimedOut() -> Bool {
            let callback: CompletionBox?
            lock.lock()
            guard !finished else {
                lock.unlock()
                return false
            }
            timedOut = true
            finished = true
            callback = handler
            handler = nil
            lock.unlock()
            Self.invokeOnMain(callback)
            return true
        }
    }

    private struct CancelledCallEntry: Sendable {
        let recordedAtMs: Int64
        let seq: UInt64
    }

    static let shared = PushKitBridge()
    static let coldLaunchEntryMaxAgeMs: Int64 = 60_000
    static let coldLaunchRingTimeoutMs: Int64 = CallSignalPayload.offerMaxAgeMs
    static let maxCancelledCallIDs = 64
    static let cancelledCallIDTTLMs: Int64 = 120_000
    static let defaultOfferFetchTimeout: Duration = .seconds(15)
    static let serverPushRecoveryThrottle: TimeInterval = 60
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "pushkit")

    private let callKit: any CallKitManaging
    private let headlessOfferFetcher: (@Sendable (String) async -> HeadlessVoipOffer?)?
    /// Optional headless per-`callID` cancel lookup. Production `PushKitBridge.shared` leaves this `nil`
    /// because `vipi-backend` delivers Sealed-Sender `urgency: "call_cancel"` pushes without a plaintext
    /// `call_id` server endpoint; when `chat == nil` and the APNs payload carries no `call_id`,
    /// `handleIncomingCallCancelPush` intentionally falls back to wildcard cold-launch cancellation so
    /// ghost ringing always stops.
    private let headlessCancelChecker: (@Sendable () async -> Set<UUID>?)?
    private let pushEnvironmentProvider: () -> String?
    private let uptimeProvider: () -> TimeInterval
    private let monotonicClockMs: () -> Int64
    private let wallClockMs: () -> Int64
    private let coldLaunchRingTimeoutMsLimit: Int64
    private let offerFetchTimeout: Duration
    private var lastServerPushRecoveryUptime: TimeInterval?
    private var registry: PKPushRegistry?
    private weak var chat: ChatSession?
    private var sessionEpoch: UInt64 = 0
    private var resetEpoch: UInt64 = 0
    private var pushEpoch: UInt64 = 0
    private var optOutEpoch: UInt64 = 0
    private var publishingTokenID: UUID?
    private var publishingEpoch: UInt64?
    private(set) var voipToken: String?
    private(set) var registeredToken: String?
    private(set) var voipRegistrationAllowed = true
    private(set) var serviceBaseEndpoint: URL
    private(set) var pendingColdLaunchCalls: [UUID: PendingColdLaunchCall] = [:]
    private var coldLaunchRingTimeouts: [UUID: Task<Void, Never>] = [:]
    private(set) var pendingCancelledCallIDs: [UUID: Int64] = [:]
    private var cancelledCallEntries: [UUID: CancelledCallEntry] = [:]
    private var nextCancelSeq: UInt64 = 0
    private var abortedProvisionalUUIDs: [UUID: Int64] = [:]

    #if DEBUG
    var attachedChatForTesting: ChatSession? { chat }
    var onDetachForTesting: ((ChatSession) -> Void)?
    var pendingColdLaunchRingTimeoutCountForTesting: Int { coldLaunchRingTimeouts.count }
    #endif

    init(
        callKit: any CallKitManaging = CallKitBridge.shared,
        serviceBaseEndpoint: URL = ServiceClient.defaultBaseURL,
        headlessOfferFetcher: (@Sendable (String) async -> HeadlessVoipOffer?)? = nil,
        headlessCancelChecker: (@Sendable () async -> Set<UUID>?)? = nil,
        pushEnvironmentProvider: @escaping () -> String? = {
            Bundle.main.object(forInfoDictionaryKey: "VipiPushEnvironment") as? String
        },
        uptimeProvider: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        clockMs: @escaping () -> Int64 = { Int64(ProcessInfo.processInfo.systemUptime * 1_000) },
        wallClockMs: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1_000) },
        coldLaunchRingTimeoutMs: Int64 = PushKitBridge.coldLaunchRingTimeoutMs,
        offerFetchTimeout: Duration = PushKitBridge.defaultOfferFetchTimeout
    ) {
        self.callKit = callKit
        self.serviceBaseEndpoint = serviceBaseEndpoint
        self.headlessOfferFetcher = headlessOfferFetcher
        self.headlessCancelChecker = headlessCancelChecker
        self.pushEnvironmentProvider = pushEnvironmentProvider
        self.uptimeProvider = uptimeProvider
        self.monotonicClockMs = clockMs
        self.wallClockMs = wallClockMs
        self.coldLaunchRingTimeoutMsLimit = max(0, min(coldLaunchRingTimeoutMs, Self.coldLaunchRingTimeoutMs))
        self.offerFetchTimeout = offerFetchTimeout
        super.init()
        if let bridge = callKit as? CallKitBridge {
            bridge.onUnboundAnswerCall = { [weak self] uuid in
                guard let self, var pending = self.pendingColdLaunchCalls[uuid] else { return }
                pending.pendingAnswer = true
                self.pendingColdLaunchCalls[uuid] = pending
                self.cancelColdLaunchRingTimeout(for: uuid)
            }
            bridge.onUnboundEndCall = { [weak self] uuid in
                guard let self, var pending = self.pendingColdLaunchCalls[uuid] else { return }
                pending.pendingEnd = true
                self.pendingColdLaunchCalls[uuid] = pending
                self.cancelColdLaunchRingTimeout(for: uuid)
            }
            bridge.onUnboundSetMuted = { [weak self] uuid, muted in
                guard let self, var pending = self.pendingColdLaunchCalls[uuid] else { return }
                pending.pendingMuted = muted
                self.pendingColdLaunchCalls[uuid] = pending
            }
            bridge.onUnboundProviderDidReset = { [weak self] in
                self?.handleCallKitProviderDidReset()
            }
        }
    }

    func start() {
        guard registry == nil else { return }
        let reg = PKPushRegistry(queue: .main)
        reg.delegate = self
        reg.desiredPushTypes = [.voIP]
        registry = reg
    }

    func attach(_ chat: ChatSession, allowRegistration: Bool = true) async {
        if self.chat !== chat {
            if self.chat != nil {
                sessionEpoch &+= 1
            }
            pushEpoch &+= 1
            self.chat = chat
            registeredToken = nil
            lastServerPushRecoveryUptime = nil
        }
        if let client = chat.api as? ServiceClient {
            serviceBaseEndpoint = client.endpoint
        }
        voipRegistrationAllowed = allowRegistration
        if !allowRegistration {
            registeredToken = nil
        }
        handoffColdLaunchCalls(to: chat)
        if allowRegistration {
            if chat.serverReportedVoipPushUnregistered {
                _ = await recoverRetiredRegistration(for: chat)
            } else {
                await publishIfReady()
            }
        }
    }

    private func handoffColdLaunchCalls(to chat: ChatSession) {
        let nowMs = monotonicClockMs()
        pruneExpiredCancelledCallIDs(nowMs: nowMs)
        guard !chat.closed else { return }
        if !cancelledCallEntries.isEmpty {
            chat.ensureVoiceCalls().recordPushKitCancelledCallIDs(Array(cancelledCallEntries.keys))
        }
        guard !pendingColdLaunchCalls.isEmpty else { return }
        let calls = chat.ensureVoiceCalls()
        let ordered = pendingColdLaunchCalls.values.sorted { $0.createdAtMs < $1.createdAtMs }
        pendingColdLaunchCalls.removeAll()
        for entry in ordered {
            cancelColdLaunchRingTimeout(for: entry.provisionalUUID)
            if abortedProvisionalUUIDs[entry.provisionalUUID] != nil {
                callKit.discardQueuedActions(for: entry.provisionalUUID)
                continue
            }
            if let resolved = entry.resolvedOffer, isCallIDCancelled(resolved.callID, nowMs: nowMs) {
                if let peer = resolved.peer {
                    calls.recordCallTombstone(peer: peer, callID: resolved.callID)
                }
                callKit.discardQueuedActions(for: entry.provisionalUUID)
                callKit.reportCallEnded(callUUID: entry.provisionalUUID, reason: .completed)
                continue
            }
            calls.adoptColdLaunchPushKitCall(
                provisionalUUID: entry.provisionalUUID,
                callID: entry.resolvedOffer?.callID,
                peer: entry.resolvedOffer?.peer,
                signal: entry.resolvedOffer?.signal,
                pendingAnswer: entry.pendingAnswer,
                pendingEnd: entry.pendingEnd,
                pendingMuted: entry.pendingMuted
            )
        }
    }

    func detach() {
        sessionEpoch &+= 1
        resetEpoch &+= 1
        pushEpoch &+= 1
        cancelAllColdLaunchRingTimeouts()
        #if DEBUG
        if let active = chat {
            onDetachForTesting?(active)
        }
        #endif
        chat = nil
        serviceBaseEndpoint = ServiceClient.defaultBaseURL
        registeredToken = nil
        lastServerPushRecoveryUptime = nil
        cancelledCallEntries.removeAll()
        pendingCancelledCallIDs.removeAll()
        abortedProvisionalUUIDs.removeAll()
        let staleUUIDs = Array(pendingColdLaunchCalls.keys)
        pendingColdLaunchCalls.removeAll()
        for uuid in staleUUIDs {
            callKit.discardQueuedActions(for: uuid)
            callKit.reportCallEnded(callUUID: uuid, reason: .completed)
        }
        if !AudioSessionCoordinator.isCallActive {
            callKit.resetTransientSessionState()
        }
    }

    func detachIfMatching(_ target: ChatSession) {
        guard chat === target else { return }
        detach()
    }

    /// Removes stale cold-launch provisional entries older than `maxAgeMs` and reports them ended to CallKit.
    @discardableResult
    func pruneStaleColdLaunchCalls(
        nowMs: Int64? = nil,
        maxAgeMs: Int64 = PushKitBridge.coldLaunchEntryMaxAgeMs
    ) -> Int {
        let currentMs = nowMs ?? monotonicClockMs()
        let expired = pendingColdLaunchCalls.values
            .filter { currentMs >= $0.createdAtMs && currentMs - $0.createdAtMs >= maxAgeMs }
            .map(\.provisionalUUID)
        for uuid in expired {
            cancelColdLaunchRingTimeout(for: uuid)
            pendingColdLaunchCalls.removeValue(forKey: uuid)
            callKit.discardQueuedActions(for: uuid)
            callKit.reportCallEnded(callUUID: uuid, reason: .completed)
        }
        return expired.count
    }

    /// Deterministically removes any pending cold-wake entries matching an ended call or provisional UUID
    /// right on hangup/teardown so immediate post-hangup cold-wake pushes start from clean state.
    func clearCallState(callID: UUID?, provisionalUUID: UUID? = nil) {
        var removed = Set<UUID>()
        if let provisionalUUID {
            if pendingColdLaunchCalls.removeValue(forKey: provisionalUUID) != nil {
                removed.insert(provisionalUUID)
            }
            cancelColdLaunchRingTimeout(for: provisionalUUID)
            callKit.discardQueuedActions(for: provisionalUUID)
        }
        if let callID {
            let matching = pendingColdLaunchCalls.values
                .filter { $0.provisionalUUID == callID || $0.resolvedOffer?.callID == callID }
                .map(\.provisionalUUID)
            for uuid in matching {
                pendingColdLaunchCalls.removeValue(forKey: uuid)
                removed.insert(uuid)
            }
            callKit.discardQueuedActions(for: callID)
        }
        for uuid in removed {
            cancelColdLaunchRingTimeout(for: uuid)
            callKit.discardQueuedActions(for: uuid)
        }
        _ = pruneStaleColdLaunchCalls(nowMs: monotonicClockMs())
    }

    func handleCallKitProviderDidReset() {
        resetEpoch &+= 1
        let nowMs = monotonicClockMs()
        let resetUUIDs = Array(pendingColdLaunchCalls.keys)
        cancelAllColdLaunchRingTimeouts()
        pendingColdLaunchCalls.removeAll()
        for uuid in resetUUIDs {
            recordAbortedProvisionalUUID(uuid, nowMs: nowMs)
            callKit.discardQueuedActions(for: uuid)
        }
    }

    private func cancelColdLaunchRingTimeout(for provisionalUUID: UUID) {
        coldLaunchRingTimeouts.removeValue(forKey: provisionalUUID)?.cancel()
    }

    private func cancelAllColdLaunchRingTimeouts() {
        let tasks = Array(coldLaunchRingTimeouts.values)
        coldLaunchRingTimeouts.removeAll()
        for task in tasks {
            task.cancel()
        }
    }

    private func remainingColdLaunchRingTimeoutMs(
        createdAtMs: Int64, nowMs: Int64, signal: CallSignalPayload?
    ) -> Int64 {
        let elapsedSincePushMs = max(0, nowMs - createdAtMs)
        var remainingMs = max(0, coldLaunchRingTimeoutMsLimit - elapsedSincePushMs)
        if let signal {
            let elapsedSinceOfferMs = max(0, wallClockMs() - signal.sentAtMs)
            let offerRemainingMs = max(0, CallSignalPayload.offerMaxAgeMs - elapsedSinceOfferMs)
            remainingMs = min(remainingMs, offerRemainingMs)
        }
        return remainingMs
    }

    private func scheduleColdLaunchRingTimeout(for provisionalUUID: UUID, remainingMs: Int64) {
        cancelColdLaunchRingTimeout(for: provisionalUUID)
        let capturedSessionEpoch = sessionEpoch
        let capturedResetEpoch = resetEpoch
        coldLaunchRingTimeouts[provisionalUUID] = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .milliseconds(remainingMs))
            guard !Task.isCancelled, let self,
                self.sessionEpoch == capturedSessionEpoch,
                self.resetEpoch == capturedResetEpoch,
                let current = self.pendingColdLaunchCalls[provisionalUUID],
                !current.pendingAnswer, !current.pendingEnd
            else { return }
            self.coldLaunchRingTimeouts.removeValue(forKey: provisionalUUID)
            self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
            self.callKit.discardQueuedActions(for: provisionalUUID)
            self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .missed)
        }
    }

    func clearRegisteredToken() {
        registeredToken = nil
    }

    /// Immediately clears any cached VoIP registration and re-publishes `apns_voip`
    /// (`PUT /v1/devices/push`) when `GET /v1/me` reports `voip_push_registered == false`,
    /// guarded by a 60-second retry throttle.
    @discardableResult
    func recoverRetiredRegistration(for targetChat: ChatSession) async -> Bool {
        if self.chat === targetChat {
            registeredToken = nil
        } else if self.chat == nil {
            pushEpoch &+= 1
            self.chat = targetChat
            registeredToken = nil
        } else {
            return false
        }
        targetChat.serverReportedVoipPushUnregistered = false
        guard voipRegistrationAllowed else { return false }
        let now = uptimeProvider()
        guard
            PushNotifications.shouldTriggerServerPushRecovery(
                lastUptime: lastServerPushRecoveryUptime, nowUptime: now, throttle: Self.serverPushRecoveryThrottle)
        else { return false }
        lastServerPushRecoveryUptime = now
        await publishIfReady()
        return true
    }

    func setRegistrationEnabled(_ allowed: Bool) async {
        voipRegistrationAllowed = allowed
        if !allowed {
            optOutEpoch &+= 1
            registeredToken = nil
            return
        }
        await publishIfReady()
    }

    func receivedVoipToken(_ hexToken: String) {
        let normalized = hexToken.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard (64...512).contains(normalized.count), normalized.count.isMultiple(of: 2),
            normalized.unicodeScalars.allSatisfy({
                ($0.value >= 48 && $0.value <= 57) || ($0.value >= 97 && $0.value <= 102)
            })
        else { return }
        voipToken = normalized
        Task { await publishIfReady() }
    }

    func invalidateVoipToken() {
        voipToken = nil
        registeredToken = nil
    }

    func publishIfReady() async {
        let startEpoch = pushEpoch
        let startOptOutEpoch = optOutEpoch
        guard publishingEpoch != startEpoch, voipRegistrationAllowed,
            let chat, chat.ready, !chat.closed, !chat.isGuestAccount,
            let token = voipToken, registeredToken != token,
            let configured = pushEnvironmentProvider(),
            ["development", "production"].contains(configured)
        else { return }
        let publishID = UUID()
        publishingTokenID = publishID
        publishingEpoch = startEpoch
        defer {
            if publishingTokenID == publishID {
                publishingTokenID = nil
                publishingEpoch = nil
            }
            if self.pushEpoch == startEpoch, voipRegistrationAllowed, self.chat === chat, !chat.closed,
                (self.voipToken != token
                    || (self.optOutEpoch != startOptOutEpoch && self.registeredToken != self.voipToken))
            {
                Task { await publishIfReady() }
            }
        }
        let env = configured == "production" ? "production" : "sandbox"
        do {
            try await chat.registerVoipPush(
                token: token,
                environment: env
            )
            guard self.pushEpoch == startEpoch, self.optOutEpoch == startOptOutEpoch,
                self.chat === chat, !chat.closed, self.voipToken == token, self.voipRegistrationAllowed
            else {
                if self.pushEpoch == startEpoch, self.chat === chat, !chat.closed, !self.voipRegistrationAllowed {
                    do {
                        try await chat.removePushRegistration()
                    } catch is CancellationError {
                        return
                    } catch {
                        let errSummary = MessageVault.nonPIILogDescription(error)
                        Self.logger.warning(
                            "pushkit_voip_optout_cleanup_failed error=\(errSummary, privacy: .public)"
                        )
                    }
                }
                return
            }
            registeredToken = token
            Self.logger.notice("pushkit_voip_token_registered environment=\(env, privacy: .public)")
        } catch is CancellationError {
            return
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.warning(
                "pushkit_voip_token_register_failed environment=\(env, privacy: .public) error=\(errSummary, privacy: .public)"
            )
        }
    }

    private static func extractCancelCallIDs(from userInfo: [AnyHashable: Any]) -> Set<UUID>? {
        let vipi = userInfo["vipi"] as? [AnyHashable: Any]
        if let raw = (userInfo["call_id"] as? String) ?? (vipi?["call_id"] as? String), let uuid = UUID(uuidString: raw)
        {
            return [uuid]
        }
        return nil
    }

    /// Handles silent `urgency: "call_cancel"` APNs pushes both when attached and headlessly
    /// during cold launch before `ChatSession` attaches, stopping ghost ringing immediately.
    /// When `chat == nil` and neither `headlessCancelChecker` nor a payload `call_id` is present
    /// (current `vipi-backend` Sealed-Sender pushes omit plaintext `call_id`), this intentionally
    /// wildcard-ends all pending cold-launch provisional calls.
    func handleIncomingCallCancelPush(
        userInfo: [AnyHashable: Any] = [:],
        backgroundInboxSync: @MainActor () async -> UIBackgroundFetchResult = {
            await PushNotifications.shared.inboxChanged()
        }
    ) async -> UIBackgroundFetchResult {
        Self.logger.notice(
            "pushkit_call_cancel_received chatAttached=\(self.chat != nil, privacy: .public) pendingCold=\(self.pendingColdLaunchCalls.count, privacy: .public)"
        )
        if let liveChat = self.chat, !liveChat.closed {
            return await backgroundInboxSync()
        }
        let requestEpoch = sessionEpoch
        let resolvedCancelledIDs: Set<UUID>?
        if let checker = headlessCancelChecker {
            resolvedCancelledIDs = await checker()
        } else {
            resolvedCancelledIDs = Self.extractCancelCallIDs(from: userInfo)
        }
        guard sessionEpoch == requestEpoch else { return .noData }
        if let cancelledIDs = resolvedCancelledIDs {
            let nowMs = monotonicClockMs()
            pruneExpiredCancelledCallIDs(nowMs: nowMs)
            var endedAny = false
            for (uuid, entry) in pendingColdLaunchCalls {
                if let resolvedID = entry.resolvedOffer?.callID, cancelledIDs.contains(resolvedID) {
                    cancelColdLaunchRingTimeout(for: uuid)
                    pendingColdLaunchCalls.removeValue(forKey: uuid)
                    callKit.discardQueuedActions(for: uuid)
                    callKit.reportCallEnded(callUUID: uuid, reason: .completed)
                    endedAny = true
                }
            }
            for cancelledID in cancelledIDs {
                recordCancelledCallID(cancelledID, nowMs: nowMs)
            }
            // If ChatSession attached while checker() was suspended, forward cancelled IDs immediately.
            if let liveChat = self.chat, !liveChat.closed, !cancelledIDs.isEmpty {
                liveChat.ensureVoiceCalls().recordPushKitCancelledCallIDs(Array(cancelledIDs))
                let syncResult = await backgroundInboxSync()
                return endedAny ? .newData : syncResult
            }
            return endedAny ? .newData : .noData
        }
        guard !pendingColdLaunchCalls.isEmpty else { return .noData }
        let activeUUIDs = Array(pendingColdLaunchCalls.keys)
        pendingColdLaunchCalls.removeAll()
        for uuid in activeUUIDs {
            cancelColdLaunchRingTimeout(for: uuid)
            callKit.discardQueuedActions(for: uuid)
            callKit.reportCallEnded(callUUID: uuid, reason: .completed)
        }
        return .newData
    }

    /// Synchronous PushKit entry point guaranteeing `reportIncomingVoipCall` runs BEFORE returning.
    @discardableResult
    func handleIncomingVoipPush(
        payloadDictionary: [AnyHashable: Any],
        type: PKPushType,
        completion: @escaping @Sendable () -> Void
    ) -> UUID? {
        let vipi = payloadDictionary["vipi"] as? [AnyHashable: Any]
        let ticket = vipi?["t"] as? String
        return handleIncomingVoipPush(ticket: ticket, type: type, completion: completion)
    }

    @discardableResult
    func handleIncomingVoipPush(
        ticket: String?,
        type: PKPushType,
        completion: @escaping @Sendable () -> Void
    ) -> UUID? {
        guard type == .voIP else {
            if Thread.isMainThread {
                completion()
            } else {
                DispatchQueue.main.async(execute: completion)
            }
            return nil
        }
        let nowMs = monotonicClockMs()
        let requestEpoch = sessionEpoch
        let requestResetEpoch = resetEpoch
        _ = pruneStaleColdLaunchCalls(nowMs: nowMs)
        pruneExpiredCancelledCallIDs(nowMs: nowMs)
        pruneAbortedProvisionalUUIDs(nowMs: nowMs)
        let provisionalUUID = UUID()
        let completionState = PushCompletionState(completion)

        // Strict Apple iOS 13+ PushKit invariant: ALWAYS report synchronously before returning.
        let attachedChat = self.chat
        callKit.reportIncomingVoipCall(
            callUUID: provisionalUUID,
            placeholderName: String(localized: "Incoming Vipi Call")
        ) { [weak self] error in
            guard error != nil else { return }
            completionState.markReportFailed()
            Task { @MainActor [weak self] in
                guard let self else { return }
                self.recordAbortedProvisionalUUID(provisionalUUID, nowMs: self.monotonicClockMs())
                self.cancelColdLaunchRingTimeout(for: provisionalUUID)
                self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
                _ = self.chat?.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID)
                self.callKit.discardQueuedActions(for: provisionalUUID)
            }
        }
        Self.logger.notice(
            "pushkit_voip_reported_sync hasTicket=\(ticket != nil, privacy: .public) chatAttached=\(attachedChat != nil, privacy: .public)"
        )
        if completionState.didReportFail {
            recordAbortedProvisionalUUID(provisionalUUID, nowMs: nowMs)
            return provisionalUUID
        }
        if let attachedChat, !attachedChat.closed {
            attachedChat.ensureVoiceCalls().stageProvisionalPushKitCall(uuid: provisionalUUID)
        } else {
            pendingColdLaunchCalls[provisionalUUID] = PendingColdLaunchCall(
                provisionalUUID: provisionalUUID,
                createdAtMs: nowMs
            )
        }

        let watchdog = startVoipWatchdog(
            provisionalUUID: provisionalUUID, requestEpoch: requestEpoch, requestResetEpoch: requestResetEpoch,
            completionState: completionState, timeout: self.offerFetchTimeout)
        startVoipResolutionTask(
            ticket: ticket, provisionalUUID: provisionalUUID, requestEpoch: requestEpoch,
            requestResetEpoch: requestResetEpoch, completionState: completionState, watchdog: watchdog,
            fetcher: self.headlessOfferFetcher, baseEndpoint: self.serviceBaseEndpoint)
        return provisionalUUID
    }

    private func startVoipWatchdog(
        provisionalUUID: UUID, requestEpoch: UInt64, requestResetEpoch: UInt64,
        completionState: PushCompletionState, timeout: Duration
    ) -> Task<Void, Never> {
        Task { @MainActor [weak self] in
            try? await Task.sleep(for: timeout)
            guard !Task.isCancelled, completionState.markTimedOut(), let self else { return }
            Self.logger.notice("pushkit_headless_timeout")
            self.recordAbortedProvisionalUUID(provisionalUUID, nowMs: self.monotonicClockMs())
            guard self.sessionEpoch == requestEpoch, self.resetEpoch == requestResetEpoch else { return }
            let removedCold = self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID) != nil
            self.cancelColdLaunchRingTimeout(for: provisionalUUID)
            let clearedLive = self.chat?.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID) == true
            if removedCold || clearedLive {
                self.callKit.discardQueuedActions(for: provisionalUUID)
                self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
            }
        }
    }

    private func startVoipResolutionTask(
        ticket: String?,
        provisionalUUID: UUID,
        requestEpoch: UInt64,
        requestResetEpoch: UInt64,
        completionState: PushCompletionState,
        watchdog: Task<Void, Never>,
        fetcher: (@Sendable (String) async -> HeadlessVoipOffer?)?,
        baseEndpoint: URL
    ) {
        Task { @MainActor [weak self] in
            defer {
                watchdog.cancel()
                completionState.finish()
            }
            guard let self, !completionState.isAborted,
                self.sessionEpoch == requestEpoch, self.resetEpoch == requestResetEpoch
            else { return }
            if let liveChat = self.chat, !liveChat.closed {
                self.cancelColdLaunchRingTimeout(for: provisionalUUID)
                if let entry = self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID) {
                    liveChat.ensureVoiceCalls().stageProvisionalPushKitCall(
                        uuid: provisionalUUID,
                        callID: entry.resolvedOffer?.callID,
                        peer: entry.resolvedOffer?.peer,
                        pendingAnswer: entry.pendingAnswer,
                        pendingEnd: entry.pendingEnd,
                        pendingMuted: entry.pendingMuted
                    )
                }
                await liveChat.synchronizeWaitingForCompletion()
                guard !completionState.isAborted,
                    self.sessionEpoch == requestEpoch, self.resetEpoch == requestResetEpoch
                else { return }
                if liveChat.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID) == true {
                    self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                }
                if liveChat.hasActiveVoiceCall { liveChat.startEventsForActiveCallIfNeeded() }
                if UIApplication.shared.applicationState == .background { liveChat.prepareForBackgroundSuspension() }
                return
            }
            guard let ticket, (80...1024).contains(ticket.utf8.count) else {
                Self.logger.notice("pushkit_missing_ticket_ended")
                self.cancelColdLaunchRingTimeout(for: provisionalUUID)
                self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
                self.callKit.discardQueuedActions(for: provisionalUUID)
                self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                return
            }
            let resolved =
                if let fetcher {
                    await fetcher(ticket)
                } else {
                    await Self.fetchHeadlessOffer(ticket: ticket, baseEndpoint: baseEndpoint)
                }
            guard !completionState.isAborted,
                self.sessionEpoch == requestEpoch, self.resetEpoch == requestResetEpoch
            else { return }
            self.handleResolvedHeadlessOffer(
                resolved, provisionalUUID: provisionalUUID, requestResetEpoch: requestResetEpoch)
        }
    }

    private func handleResolvedHeadlessOffer(
        _ resolved: HeadlessVoipOffer?, provisionalUUID: UUID, requestResetEpoch: UInt64
    ) {
        let nowMs = monotonicClockMs()
        pruneExpiredCancelledCallIDs(nowMs: nowMs)
        pruneAbortedProvisionalUUIDs(nowMs: nowMs)
        guard self.resetEpoch == requestResetEpoch, abortedProvisionalUUIDs[provisionalUUID] == nil else { return }
        if let liveChat = self.chat, !liveChat.closed {
            handoffResolvedOfferToLiveChat(resolved, liveChat: liveChat, provisionalUUID: provisionalUUID, nowMs: nowMs)
            return
        }
        resolveColdLaunchOffer(resolved, provisionalUUID: provisionalUUID, nowMs: nowMs)
    }

    private func handoffResolvedOfferToLiveChat(
        _ resolved: HeadlessVoipOffer?, liveChat: ChatSession, provisionalUUID: UUID, nowMs: Int64
    ) {
        cancelColdLaunchRingTimeout(for: provisionalUUID)
        let entry = self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
        if let resolved {
            if isCallIDCancelled(resolved.callID, nowMs: nowMs) {
                if let peer = resolved.peer {
                    liveChat.ensureVoiceCalls().recordCallTombstone(peer: peer, callID: resolved.callID)
                }
                _ = liveChat.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID)
                callKit.discardQueuedActions(for: provisionalUUID)
                callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                return
            }
            liveChat.ensureVoiceCalls().adoptColdLaunchPushKitCall(
                provisionalUUID: provisionalUUID, callID: resolved.callID, peer: resolved.peer,
                signal: resolved.signal, pendingAnswer: entry?.pendingAnswer ?? false,
                pendingEnd: entry?.pendingEnd ?? false, pendingMuted: entry?.pendingMuted)
        } else if liveChat.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID) == true || entry != nil {
            callKit.discardQueuedActions(for: provisionalUUID)
            callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
        }
    }

    private func resolveColdLaunchOffer(_ resolved: HeadlessVoipOffer?, provisionalUUID: UUID, nowMs: Int64) {
        guard var entry = self.pendingColdLaunchCalls[provisionalUUID] else { return }
        guard let resolved else {
            Self.logger.notice("pushkit_headless_rejected")
            cancelColdLaunchRingTimeout(for: provisionalUUID)
            pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
            callKit.discardQueuedActions(for: provisionalUUID)
            callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
            return
        }
        if isCallIDCancelled(resolved.callID, nowMs: nowMs) {
            cancelColdLaunchRingTimeout(for: provisionalUUID)
            pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
            callKit.discardQueuedActions(for: provisionalUUID)
            callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
            return
        }
        let remainingMs = remainingColdLaunchRingTimeoutMs(
            createdAtMs: entry.createdAtMs, nowMs: nowMs, signal: resolved.signal)
        if !entry.pendingEnd, !entry.pendingAnswer, remainingMs <= 0 {
            cancelColdLaunchRingTimeout(for: provisionalUUID)
            pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
            callKit.discardQueuedActions(for: provisionalUUID)
            callKit.reportCallEnded(callUUID: provisionalUUID, reason: .missed)
            return
        }
        let wallNowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let sanctuarySenderID = resolved.peer?.uuidString ?? ""
        let silencedBySanctuary =
            NotificationServiceProcessor.loadSanctuaryGate(root: NotificationAccess.root)?
            .silences(senderID: sanctuarySenderID, nowMs: wallNowMs) ?? false
        if !entry.pendingEnd, !entry.pendingAnswer, silencedBySanctuary {
            Self.logger.notice("pushkit_headless_suppressed_sanctuary")
            cancelColdLaunchRingTimeout(for: provisionalUUID)
            pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
            callKit.discardQueuedActions(for: provisionalUUID)
            callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
            return
        }
        entry.resolvedOffer = resolved
        pendingColdLaunchCalls[provisionalUUID] = entry
        Self.logger.notice(
            "pushkit_headless_resolved previewsAllowed=\(resolved.previewsAllowed, privacy: .public) pendingEnd=\(entry.pendingEnd, privacy: .public)"
        )
        if !entry.pendingEnd, resolved.previewsAllowed {
            callKit.updateIncomingCall(
                callUUID: provisionalUUID, peerDisplayName: resolved.peerName, peerHandle: resolved.peerHandle)
        }
        if !entry.pendingEnd, !entry.pendingAnswer {
            scheduleColdLaunchRingTimeout(for: provisionalUUID, remainingMs: remainingMs)
        } else {
            cancelColdLaunchRingTimeout(for: provisionalUUID)
        }
    }

    private func recordCancelledCallID(_ callID: UUID, nowMs: Int64) {
        nextCancelSeq &+= 1
        cancelledCallEntries[callID] = CancelledCallEntry(recordedAtMs: nowMs, seq: nextCancelSeq)
        pendingCancelledCallIDs[callID] = nowMs
        if cancelledCallEntries.count > Self.maxCancelledCallIDs {
            let overflow = cancelledCallEntries.count - Self.maxCancelledCallIDs
            let oldest = cancelledCallEntries.sorted {
                ($0.value.recordedAtMs, $0.value.seq) < ($1.value.recordedAtMs, $1.value.seq)
            }.prefix(overflow)
            for (id, _) in oldest {
                cancelledCallEntries.removeValue(forKey: id)
                pendingCancelledCallIDs.removeValue(forKey: id)
            }
        }
    }

    private func isCallIDCancelled(_ callID: UUID, nowMs: Int64) -> Bool {
        pruneExpiredCancelledCallIDs(nowMs: nowMs)
        return cancelledCallEntries[callID] != nil
    }

    private func pruneExpiredCancelledCallIDs(nowMs: Int64) {
        cancelledCallEntries = cancelledCallEntries.filter {
            nowMs >= $0.value.recordedAtMs && (nowMs - $0.value.recordedAtMs) < Self.cancelledCallIDTTLMs
        }
        pendingCancelledCallIDs = cancelledCallEntries.mapValues(\.recordedAtMs)
    }

    private func recordAbortedProvisionalUUID(_ uuid: UUID, nowMs: Int64) {
        pruneAbortedProvisionalUUIDs(nowMs: nowMs)
        abortedProvisionalUUIDs[uuid] = nowMs
        if abortedProvisionalUUIDs.count > Self.maxCancelledCallIDs {
            let overflow = abortedProvisionalUUIDs.count - Self.maxCancelledCallIDs
            for (id, _) in abortedProvisionalUUIDs.sorted(by: { $0.value < $1.value }).prefix(overflow) {
                abortedProvisionalUUIDs.removeValue(forKey: id)
            }
        }
    }

    private func pruneAbortedProvisionalUUIDs(nowMs: Int64) {
        abortedProvisionalUUIDs = abortedProvisionalUUIDs.filter {
            nowMs >= $0.value && (nowMs - $0.value) < Self.coldLaunchEntryMaxAgeMs
        }
    }

    private static func fetchHeadlessOffer(ticket: String, baseEndpoint: URL) async -> HeadlessVoipOffer? {
        let effectiveBase =
            baseEndpoint == ServiceClient.defaultBaseURL
            ? CellRoutingStore.effectiveAPIBaseURL(bootstrapBaseURL: baseEndpoint)
            : baseEndpoint
        let endpoint = NotificationServiceProcessor.envelopeEndpoint(for: effectiveBase)
        guard
            let result = await NotificationServiceProcessor.fetchDecryptedCallOffer(
                ticket: ticket,
                endpoint: endpoint
            )
        else {
            return nil
        }
        return HeadlessVoipOffer(
            callID: result.callID,
            peerName: result.sender,
            peerHandle: result.peerHandle,
            peer: result.peer,
            signal: result.signal,
            previewsAllowed: result.previewsAllowed
        )
    }

    // MARK: - PKPushRegistryDelegate

    nonisolated func pushRegistry(
        _ registry: PKPushRegistry,
        didUpdate pushCredentials: PKPushCredentials,
        for type: PKPushType
    ) {
        _ = registry
        guard type == .voIP else { return }
        let hex = pushCredentials.token.map { String(format: "%02x", $0) }.joined()
        Task { @MainActor [weak self] in
            self?.receivedVoipToken(hex)
        }
    }

    nonisolated func pushRegistry(
        _ registry: PKPushRegistry,
        didInvalidatePushTokenFor type: PKPushType
    ) {
        _ = registry
        guard type == .voIP else { return }
        Task { @MainActor [weak self] in
            self?.invalidateVoipToken()
        }
    }

    nonisolated func pushRegistry(
        _ registry: PKPushRegistry,
        didReceiveIncomingPushWith payload: PKPushPayload,
        for type: PKPushType,
        completion: @escaping () -> Void
    ) {
        _ = registry
        let vipi = payload.dictionaryPayload["vipi"] as? [AnyHashable: Any]
        let ticket = vipi?["t"] as? String
        let completionBox = PushCompletionState(completion)
        MainActor.assumeIsolated {
            _ = self.handleIncomingVoipPush(ticket: ticket, type: type) {
                completionBox.finish()
            }
        }
    }
}
