import CallKit
import Foundation
import PushKit
import VipiCore

/// Bridges Apple PushKit (`PKPushRegistry`, `.voIP`) with `CallKitBridge` and `ChatSession`.
///
/// Apple iOS 13+ PushKit Contract:
/// - Inside `pushRegistry(_:didReceiveIncomingPushWith:for:completion:)`, `CXProvider.reportNewIncomingCall`
///   MUST be invoked **synchronously before returning** on every `.voIP` push, even if the encrypted
///   offer later turns out stale, cancelled, or blocked.
/// - Once the encrypted offer is fetched/decrypted asynchronously, this bridge either updates the
///   already-reported CallKit call (`reportCall(with:updated:)`) or ends it cleanly (`.remoteEnded`).
/// - Registers the VoIP push token via `PUT /v1/devices/push` with `provider: "apns_voip"`.
@MainActor final class PushKitBridge: NSObject, PKPushRegistryDelegate {
    struct HeadlessVoipOffer: Equatable, Sendable {
        let callID: UUID
        let peerName: String
        let peerHandle: String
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

    private let callKit: any CallKitManaging
    private let headlessOfferFetcher: (@Sendable (String) async -> HeadlessVoipOffer?)?
    private var registry: PKPushRegistry?
    private weak var chat: ChatSession?
    private(set) var voipToken: String?
    private var registeredToken: String?
    private var publishing = false

    init(
        callKit: any CallKitManaging = CallKitBridge.shared,
        headlessOfferFetcher: (@Sendable (String) async -> HeadlessVoipOffer?)? = nil
    ) {
        self.callKit = callKit
        self.headlessOfferFetcher = headlessOfferFetcher
        super.init()
    }

    func start() {
        guard registry == nil else { return }
        let reg = PKPushRegistry(queue: .main)
        reg.delegate = self
        reg.desiredPushTypes = [.voIP]
        registry = reg
    }

    func attach(_ chat: ChatSession) async {
        if self.chat !== chat {
            self.chat = chat
            registeredToken = nil
        }
        await publishIfReady()
    }

    func detach() {
        chat = nil
        registeredToken = nil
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
        guard !publishing,
            let chat, chat.ready, !chat.closed,
            let token = voipToken, registeredToken != token,
            let configured = Bundle.main.object(forInfoDictionaryKey: "VipiPushEnvironment") as? String,
            ["development", "production"].contains(configured)
        else { return }
        publishing = true
        defer {
            publishing = false
            if self.voipToken != token || self.chat !== chat {
                Task { await publishIfReady() }
            }
        }
        do {
            try await chat.registerVoipPush(
                token: token,
                environment: configured == "production" ? "production" : "sandbox"
            )
            guard self.chat === chat, self.voipToken == token else { return }
            registeredToken = token
        } catch {}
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
        let provisionalUUID = UUID()

        // Strict Apple iOS 13+ PushKit invariant: ALWAYS report synchronously before returning.
        callKit.reportIncomingVoipCall(
            callUUID: provisionalUUID,
            placeholderName: String(localized: "Incoming voice call")
        ) { _ in }

        let attachedChat = self.chat
        if let attachedChat, !attachedChat.closed {
            attachedChat.ensureVoiceCalls().stageProvisionalPushKitCall(uuid: provisionalUUID)
        }

        let completionBox = CompletionBox(completion)
        let fetcher = self.headlessOfferFetcher
        Task { @MainActor [weak self] in
            defer { completionBox.finish() }
            guard let self else { return }
            if let liveChat = self.chat, !liveChat.closed {
                await liveChat.synchronize()
                if liveChat.voiceCalls?.clearUnadoptedPushKitCall(uuid: provisionalUUID) == true {
                    self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                }
                return
            }
            if let ticket, (80...1024).contains(ticket.utf8.count) {
                let resolved: HeadlessVoipOffer?
                if let fetcher {
                    resolved = await fetcher(ticket)
                } else {
                    resolved = await Self.fetchHeadlessOffer(ticket: ticket)
                }
                if let resolved {
                    self.callKit.updateIncomingCall(
                        callUUID: provisionalUUID,
                        peerDisplayName: resolved.peerName,
                        peerHandle: resolved.peerHandle
                    )
                } else {
                    self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
                }
            } else {
                self.callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
            }
        }
        return provisionalUUID
    }

    private static func fetchHeadlessOffer(ticket: String) async -> HeadlessVoipOffer? {
        guard let result = await NotificationServiceProcessor.fetchDecryptedCallOffer(ticket: ticket) else {
            return nil
        }
        return HeadlessVoipOffer(
            callID: result.callID,
            peerName: result.sender,
            peerHandle: result.peer.uuidString.lowercased()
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
