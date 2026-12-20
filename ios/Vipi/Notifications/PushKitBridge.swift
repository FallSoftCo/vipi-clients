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

    private final class CompletionBox: @unchecked Sendable {
        private let lock = NSLock()
        private var handler: (() -> Void)?

        init(_ handler: @escaping () -> Void) {
            self.handler = handler
        }

        func finish() {
            lock.lock()
            let callback = handler
            handler = nil
            lock.unlock()
            callback?()
        }
    }

    static let shared = PushKitBridge()
    static let coldLaunchEntryMaxAgeMs: Int64 = 60_000
    static let serverPushRecoveryThrottle: TimeInterval = 60
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "pushkit")

    private let callKit: any CallKitManaging
    private let headlessOfferFetcher: (@Sendable (String) async -> HeadlessVoipOffer?)?
    private let headlessCancelChecker: (@Sendable () async -> Set<UUID>?)?
    private let pushEnvironmentProvider: () -> String?
    private let uptimeProvider: () -> TimeInterval
    private var lastServerPushRecoveryUptime: TimeInterval?
    private var registry: PKPushRegistry?
    private weak var chat: ChatSession?
    private(set) var voipToken: String?
    private(set) var registeredToken: String?
    private(set) var voipRegistrationAllowed = true
    private(set) var serviceBaseEndpoint: URL
    private(set) var pendingColdLaunchCalls: [UUID: PendingColdLaunchCall] = [:]
    private var publishing = false

    init(
        callKit: any CallKitManaging = CallKitBridge.shared,
        serviceBaseEndpoint: URL = ServiceClient.defaultBaseURL,
        headlessOfferFetcher: (@Sendable (String) async -> HeadlessVoipOffer?)? = nil,
        headlessCancelChecker: (@Sendable () async -> Set<UUID>?)? = nil,
        pushEnvironmentProvider: @escaping () -> String? = {
            Bundle.main.object(forInfoDictionaryKey: "VipiPushEnvironment") as? String
        },
        uptimeProvider: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) {
        self.callKit = callKit
        self.serviceBaseEndpoint = serviceBaseEndpoint
        self.headlessOfferFetcher = headlessOfferFetcher
        self.headlessCancelChecker = headlessCancelChecker
        self.pushEnvironmentProvider = pushEnvironmentProvider
        self.uptimeProvider = uptimeProvider
        super.init()
        if let bridge = callKit as? CallKitBridge {
            bridge.onUnboundAnswerCall = { [weak self] uuid in
                guard let self, var pending = self.pendingColdLaunchCalls[uuid] else { return }
                pending.pendingAnswer = true
                self.pendingColdLaunchCalls[uuid] = pending
            }
            bridge.onUnboundEndCall = { [weak self] uuid in
                guard let self, var pending = self.pendingColdLaunchCalls[uuid] else { return }
                pending.pendingEnd = true
                self.pendingColdLaunchCalls[uuid] = pending
            }
            bridge.onUnboundSetMuted = { [weak self] uuid, muted in
                guard let self, var pending = self.pendingColdLaunchCalls[uuid] else { return }
                pending.pendingMuted = muted
                self.pendingColdLaunchCalls[uuid] = pending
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
            self.chat = chat
            registeredToken = nil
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
        guard !pendingColdLaunchCalls.isEmpty, !chat.closed else { return }
        let calls = chat.ensureVoiceCalls()
        let ordered = pendingColdLaunchCalls.values.sorted { $0.createdAtMs < $1.createdAtMs }
        pendingColdLaunchCalls.removeAll()
        for entry in ordered {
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
        chat = nil
        registeredToken = nil
        let staleUUIDs = Array(pendingColdLaunchCalls.keys)
        pendingColdLaunchCalls.removeAll()
        for uuid in staleUUIDs {
            callKit.discardQueuedActions(for: uuid)
            callKit.reportCallEnded(callUUID: uuid, reason: .completed)
        }
    }

    /// Removes stale cold-launch provisional entries older than `maxAgeMs` and reports them ended to CallKit.
    @discardableResult
    func pruneStaleColdLaunchCalls(
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1_000),
        maxAgeMs: Int64 = PushKitBridge.coldLaunchEntryMaxAgeMs
    ) -> Int {
        let expired = pendingColdLaunchCalls.values
            .filter { nowMs - $0.createdAtMs >= maxAgeMs }
            .map(\.provisionalUUID)
        for uuid in expired {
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
            callKit.discardQueuedActions(for: uuid)
        }
        _ = pruneStaleColdLaunchCalls()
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
        guard !publishing, voipRegistrationAllowed,
            let chat, chat.ready, !chat.closed,
            let token = voipToken, registeredToken != token,
            let configured = pushEnvironmentProvider(),
            ["development", "production"].contains(configured)
        else { return }
        publishing = true
        defer {
            publishing = false
            if voipRegistrationAllowed && (self.voipToken != token || self.chat !== chat) {
                Task { await publishIfReady() }
            }
        }
        do {
            let env = configured == "production" ? "production" : "sandbox"
            try await chat.registerVoipPush(
                token: token,
                environment: env
            )
            guard self.chat === chat, self.voipToken == token, self.voipRegistrationAllowed else {
                if self.chat === chat && !self.voipRegistrationAllowed {
                    try? await chat.removePushRegistration()
                }
                return
            }
            registeredToken = token
            Self.logger.notice("pushkit_voip_token_registered environment=\(env, privacy: .public)")
        } catch {}
    }

    /// Handles silent `urgency: "call_cancel"` APNs pushes both when attached and headlessly
    /// during cold launch before `ChatSession` attaches, stopping ghost ringing immediately.
    func handleIncomingCallCancelPush(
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
        guard !pendingColdLaunchCalls.isEmpty else { return .noData }
        if let checker = headlessCancelChecker, let cancelledIDs = await checker() {
            var endedAny = false
            for (uuid, entry) in pendingColdLaunchCalls {
                if let resolvedID = entry.resolvedOffer?.callID {
                    if cancelledIDs.contains(resolvedID) {
                        pendingColdLaunchCalls.removeValue(forKey: uuid)
                        callKit.reportCallEnded(callUUID: uuid, reason: .completed)
                        endedAny = true
                    }
                } else if !cancelledIDs.isEmpty {
                    pendingColdLaunchCalls.removeValue(forKey: uuid)
                    callKit.reportCallEnded(callUUID: uuid, reason: .completed)
                    endedAny = true
                }
            }
            return endedAny ? .newData : .noData
        }
        let activeUUIDs = Array(pendingColdLaunchCalls.keys)
        pendingColdLaunchCalls.removeAll()
        for uuid in activeUUIDs {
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
            completion()
            return nil
        }
        _ = pruneStaleColdLaunchCalls()
        let provisionalUUID = UUID()

        // Strict Apple iOS 13+ PushKit invariant: ALWAYS report synchronously before returning.
        callKit.reportIncomingVoipCall(
            callUUID: provisionalUUID,
            placeholderName: String(localized: "Incoming Vipi Call")
        ) { _ in }
        let attachedChat = self.chat
        Self.logger.notice(
            "pushkit_voip_reported_sync hasTicket=\(ticket != nil, privacy: .public) chatAttached=\(attachedChat != nil, privacy: .public)"
        )
        if let attachedChat, !attachedChat.closed {
            attachedChat.ensureVoiceCalls().stageProvisionalPushKitCall(uuid: provisionalUUID)
        } else {
            pendingColdLaunchCalls[provisionalUUID] = PendingColdLaunchCall(
                provisionalUUID: provisionalUUID,
                createdAtMs: Int64(Date().timeIntervalSince1970 * 1_000)
            )
        }

        let completionBox = CompletionBox(completion)
        let fetcher = self.headlessOfferFetcher
        let baseEndpoint = self.serviceBaseEndpoint
        Task { @MainActor [weak self] in
            defer { completionBox.finish() }
            guard let self else { return }
            if let liveChat = self.chat, !liveChat.closed {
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
                if liveChat.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID) == true {
                    self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                }
                if liveChat.hasActiveVoiceCall {
                    liveChat.startEventsForActiveCallIfNeeded()
                }
                if UIApplication.shared.applicationState == .background {
                    liveChat.prepareForBackgroundSuspension()
                }
                return
            }
            if let ticket, (80...1024).contains(ticket.utf8.count) {
                let resolved: HeadlessVoipOffer?
                if let fetcher {
                    resolved = await fetcher(ticket)
                } else {
                    resolved = await Self.fetchHeadlessOffer(ticket: ticket, baseEndpoint: baseEndpoint)
                }
                if let liveChat = self.chat, !liveChat.closed {
                    let entry = self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
                    if let resolved {
                        liveChat.ensureVoiceCalls().adoptColdLaunchPushKitCall(
                            provisionalUUID: provisionalUUID,
                            callID: resolved.callID,
                            peer: resolved.peer,
                            signal: resolved.signal,
                            pendingAnswer: entry?.pendingAnswer ?? false,
                            pendingEnd: entry?.pendingEnd ?? false,
                            pendingMuted: entry?.pendingMuted
                        )
                    } else if liveChat.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID) == true
                        || entry != nil
                    {
                        self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                    }
                    return
                }
                guard var entry = self.pendingColdLaunchCalls[provisionalUUID] else {
                    // Already ended by a headless `call_cancel` push while the offer fetch was in flight.
                    return
                }
                if let resolved {
                    entry.resolvedOffer = resolved
                    self.pendingColdLaunchCalls[provisionalUUID] = entry
                    Self.logger.notice(
                        "pushkit_headless_resolved previewsAllowed=\(resolved.previewsAllowed, privacy: .public) pendingEnd=\(entry.pendingEnd, privacy: .public)"
                    )
                    if !entry.pendingEnd, resolved.previewsAllowed {
                        self.callKit.updateIncomingCall(
                            callUUID: provisionalUUID,
                            peerDisplayName: resolved.peerName,
                            peerHandle: resolved.peerHandle
                        )
                    }
                } else {
                    Self.logger.notice("pushkit_headless_rejected")
                    self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
                    self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                }
            } else {
                Self.logger.notice("pushkit_missing_ticket_ended")
                self.pendingColdLaunchCalls.removeValue(forKey: provisionalUUID)
                self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
            }
        }
        return provisionalUUID
    }

    private static func fetchHeadlessOffer(ticket: String, baseEndpoint: URL) async -> HeadlessVoipOffer? {
        let endpoint = NotificationServiceProcessor.envelopeEndpoint(for: baseEndpoint)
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
        let completionBox = CompletionBox(completion)
        MainActor.assumeIsolated {
            _ = self.handleIncomingVoipPush(ticket: ticket, type: type) {
                completionBox.finish()
            }
        }
    }
}
