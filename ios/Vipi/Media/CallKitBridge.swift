import AVFoundation
import CallKit
import Foundation
import os
import VipiCore

/// Abstract interface over native iOS `CallKit` (`CXProvider` + `CXCallController`)
/// so `VoiceCallController` can enforce synchronous incoming reporting and be unit-tested cleanly.
@MainActor protocol CallKitManaging: AnyObject {
    var onStartOutgoing: ((UUID) -> Void)? { get set }
    var onAnswerCall: ((UUID) -> Void)? { get set }
    var onEndCall: ((UUID) -> Void)? { get set }
    var onSetMuted: ((UUID, Bool) -> Void)? { get set }
    var onProviderDidReset: (() -> Void)? { get set }
    var onAudioSessionActivated: ((AVAudioSession) -> Void)? { get set }
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)? { get set }
    var activeAudioSession: AVAudioSession? { get }
    var activeAudioCallID: UUID? { get }

    /// Synchronously reports an incoming call to CallKit before returning (mandatory PushKit/CallKit invariant).
    func reportIncomingCallSynchronously(
        callUUID: UUID,
        peerDisplayName: String,
        peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    )

    /// Synchronously reports a PushKit VoIP incoming call before decrypting the caller identity.
    func reportIncomingVoipCall(
        callUUID: UUID,
        placeholderName: String,
        completion: @escaping @Sendable (Error?) -> Void
    )

    /// Updates an already-reported CallKit incoming call once the E2EE offer decrypts.
    func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String)

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String)
    func requestStartOutgoingCall(
        callUUID: UUID, peerDisplayName: String, peerHandle: String, previewsAllowed: Bool
    )
    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void)
    func reportOutgoingCallConnecting(callUUID: UUID)
    func reportOutgoingCallConnected(callUUID: UUID)
    func requestEndCall(callUUID: UUID)
    func requestSetMuted(callUUID: UUID, muted: Bool)
    func reportCallEnded(callUUID: UUID, reason: CallHangupReason)
    func discardQueuedActions(for callUUID: UUID)
    func bindDelegateOwner(_ owner: AnyObject)
    func unbindDelegateOwner(_ owner: AnyObject, clearPendingSessionState: Bool)
    func resetTransientSessionState()
}

extension CallKitManaging {
    var activeAudioSession: AVAudioSession? { nil }
    var activeAudioCallID: UUID? { nil }
    func discardQueuedActions(for callUUID: UUID) {
        _ = callUUID
    }
    func bindDelegateOwner(_ owner: AnyObject) {
        _ = owner
    }
    func unbindDelegateOwner(_ owner: AnyObject, clearPendingSessionState: Bool) {
        _ = (owner, clearPendingSessionState)
    }
    func resetTransientSessionState() {}
    func requestStartOutgoingCall(
        callUUID: UUID, peerDisplayName: String, peerHandle: String, previewsAllowed: Bool
    ) {
        requestStartOutgoingCall(
            callUUID: callUUID,
            peerDisplayName: previewsAllowed ? peerDisplayName : "",
            peerHandle: previewsAllowed ? peerHandle : callUUID.uuidString.lowercased()
        )
    }
    func reportIncomingVoipCall(
        callUUID: UUID,
        placeholderName: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        reportIncomingCallSynchronously(
            callUUID: callUUID,
            peerDisplayName: placeholderName,
            peerHandle: callUUID.uuidString.lowercased(),
            completion: completion
        )
    }

    func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
        _ = (callUUID, peerDisplayName, peerHandle)
    }
}

private struct UncheckedSendableBox<T>: @unchecked Sendable {
    let value: T
}

/// Native CallKit integration (`CXProvider` + `CXCallController`).
///
/// Security & Privacy:
/// - `includesCallsInRecents = false` so E2EE Vipi calls stay private from system Recents / iCloud sync.
/// - `supportsVideo = false` (1:1 Opus audio only).
/// - `reportIncomingCallSynchronously` invokes `CXProvider.reportNewIncomingCall` synchronously
///   without awaiting any network round trip (honoring Apple's PushKit `SIGABRT` invariant).
@MainActor final class CallKitBridge: NSObject, CallKitManaging {
    /// Process-wide CallKit provider shared between `PushKitBridge` (terminated/background VoIP wakes)
    /// and `VoiceCallController` so provisional VoIP reports update seamlessly without double-ringing.
    static let shared = CallKitBridge()

    var onStartOutgoing: ((UUID) -> Void)?
    var onAnswerCall: ((UUID) -> Void)? {
        didSet { replayPendingAnswersIfBound() }
    }
    var onEndCall: ((UUID) -> Void)? {
        didSet { replayPendingEndsIfBound() }
    }
    var onSetMuted: ((UUID, Bool) -> Void)? {
        didSet { replayPendingMutesIfBound() }
    }
    var onProviderDidReset: (() -> Void)?
    var onAudioSessionActivated: ((AVAudioSession) -> Void)? {
        didSet { replayPendingAudioSessionActivationIfBound() }
    }
    var onAudioSessionDeactivated: ((AVAudioSession) -> Void)?

    /// Optional observer invoked when a Lock-Screen action arrives before `VoiceCallController` attaches.
    var onUnboundAnswerCall: ((UUID) -> Void)?
    var onUnboundEndCall: ((UUID) -> Void)?
    var onUnboundSetMuted: ((UUID, Bool) -> Void)?
    var onUnboundProviderDidReset: (() -> Void)?

    private weak var delegateOwner: AnyObject?
    nonisolated private let resetEpochLock = OSAllocatedUnfairLock<UInt64>(initialState: 0)
    private var queuedAnswerUUIDs: [UUID] = []
    private var queuedEndUUIDs: [UUID] = []
    private var queuedMuteActions: [(UUID, Bool)] = []
    private var queuedActivatedAudioSession: AVAudioSession?
    private(set) var activeAudioSession: AVAudioSession?
    private(set) var activeAudioCallID: UUID?
    private var pendingStaleDeactivationsFromSupersededCalls = 0

    nonisolated private func currentResetEpoch() -> UInt64 {
        resetEpochLock.withLock { $0 }
    }

    @discardableResult
    nonisolated private func bumpResetEpoch() -> UInt64 {
        resetEpochLock.withLock { epoch in
            epoch &+= 1
            return epoch
        }
    }

    func bindDelegateOwner(_ owner: AnyObject) {
        delegateOwner = owner
    }

    func unbindDelegateOwner(_ owner: AnyObject, clearPendingSessionState: Bool = true) {
        guard delegateOwner === owner else { return }
        delegateOwner = nil
        onStartOutgoing = nil
        onAnswerCall = nil
        onEndCall = nil
        onSetMuted = nil
        onProviderDidReset = nil
        onAudioSessionActivated = nil
        onAudioSessionDeactivated = nil
        if clearPendingSessionState {
            resetTransientSessionState()
        }
    }

    func resetTransientSessionState() {
        bumpResetEpoch()
        queuedAnswerUUIDs.removeAll()
        queuedEndUUIDs.removeAll()
        queuedMuteActions.removeAll()
        queuedActivatedAudioSession = nil
        activeAudioSession = nil
        activeAudioCallID = nil
        pendingStaleDeactivationsFromSupersededCalls = 0
    }

    nonisolated(unsafe) private let provider: CXProvider
    private let controller: CXCallController

    var providerConfiguration: CXProviderConfiguration { provider.configuration }
    var cxProvider: CXProvider { provider }
    #if DEBUG
    var hasQueuedActionsForTesting: Bool {
        !queuedAnswerUUIDs.isEmpty || !queuedEndUUIDs.isEmpty || !queuedMuteActions.isEmpty
            || queuedActivatedAudioSession != nil
    }
    #endif

    private func replayPendingAnswersIfBound() {
        guard let handler = onAnswerCall, !queuedAnswerUUIDs.isEmpty else { return }
        let pending = queuedAnswerUUIDs
        queuedAnswerUUIDs.removeAll()
        for uuid in pending { handler(uuid) }
    }

    private func replayPendingEndsIfBound() {
        guard let handler = onEndCall, !queuedEndUUIDs.isEmpty else { return }
        let pending = queuedEndUUIDs
        queuedEndUUIDs.removeAll()
        for uuid in pending { handler(uuid) }
    }

    private func replayPendingMutesIfBound() {
        guard let handler = onSetMuted, !queuedMuteActions.isEmpty else { return }
        let pending = queuedMuteActions
        queuedMuteActions.removeAll()
        for (uuid, muted) in pending { handler(uuid, muted) }
    }

    private func replayPendingAudioSessionActivationIfBound() {
        guard let handler = onAudioSessionActivated,
            let session = queuedActivatedAudioSession ?? activeAudioSession
        else { return }
        queuedActivatedAudioSession = nil
        handler(session)
    }

    func discardQueuedActions(for callUUID: UUID) {
        queuedAnswerUUIDs.removeAll { $0 == callUUID }
        queuedEndUUIDs.removeAll { $0 == callUUID }
        queuedMuteActions.removeAll { $0.0 == callUUID }
    }

    func recordIncomingAnswerAction(callUUID: UUID) {
        if let handler = onAnswerCall {
            handler(callUUID)
        } else {
            if !queuedAnswerUUIDs.contains(callUUID) {
                queuedAnswerUUIDs.append(callUUID)
                if queuedAnswerUUIDs.count > 16 { queuedAnswerUUIDs.removeFirst() }
            }
            onUnboundAnswerCall?(callUUID)
        }
    }

    func recordIncomingEndAction(callUUID: UUID) {
        if let handler = onEndCall {
            handler(callUUID)
        } else {
            if !queuedEndUUIDs.contains(callUUID) {
                queuedEndUUIDs.append(callUUID)
                if queuedEndUUIDs.count > 16 { queuedEndUUIDs.removeFirst() }
            }
            onUnboundEndCall?(callUUID)
        }
    }

    func recordIncomingMuteAction(callUUID: UUID, muted: Bool) {
        if let handler = onSetMuted {
            handler(callUUID, muted)
        } else {
            queuedMuteActions.removeAll { $0.0 == callUUID }
            queuedMuteActions.append((callUUID, muted))
            if queuedMuteActions.count > 16 { queuedMuteActions.removeFirst() }
            onUnboundSetMuted?(callUUID, muted)
        }
    }

    override init() {
        let config = CXProviderConfiguration()
        config.supportsVideo = false
        config.maximumCallsPerCallGroup = 1
        config.maximumCallGroups = 1
        config.supportedHandleTypes = [.generic]
        config.includesCallsInRecents = false
        self.provider = CXProvider(configuration: config)
        self.controller = CXCallController(queue: .main)
        super.init()
        provider.setDelegate(self, queue: nil)
    }

    deinit {
        provider.invalidate()
    }

    func reportIncomingCallSynchronously(
        callUUID: UUID,
        peerDisplayName: String,
        peerHandle: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        let update = CXCallUpdate()
        update.remoteHandle = CXHandle(type: .generic, value: peerHandle)
        update.localizedCallerName = peerDisplayName
        update.hasVideo = false
        update.supportsGrouping = false
        update.supportsUngrouping = false
        update.supportsHolding = false
        update.supportsDTMF = false
        provider.reportNewIncomingCall(with: callUUID, update: update, completion: completion)
    }

    func reportIncomingVoipCall(
        callUUID: UUID,
        placeholderName: String,
        completion: @escaping @Sendable (Error?) -> Void
    ) {
        reportIncomingCallSynchronously(
            callUUID: callUUID,
            peerDisplayName: placeholderName,
            peerHandle: callUUID.uuidString.lowercased(),
            completion: completion
        )
    }

    func updateIncomingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
        let update = CXCallUpdate()
        update.remoteHandle = CXHandle(type: .generic, value: peerHandle)
        update.localizedCallerName = peerDisplayName
        update.hasVideo = false
        update.supportsGrouping = false
        update.supportsUngrouping = false
        update.supportsHolding = false
        update.supportsDTMF = false
        provider.reportCall(with: callUUID, updated: update)
    }

    static func makeOutgoingStartCallAction(
        callUUID: UUID, peerDisplayName: String, peerHandle: String, previewsAllowed: Bool
    ) -> CXStartCallAction {
        let handle = CXHandle(
            type: .generic, value: previewsAllowed ? peerHandle : callUUID.uuidString.lowercased())
        let action = CXStartCallAction(call: callUUID, handle: handle)
        action.contactIdentifier = previewsAllowed ? peerDisplayName : nil
        action.isVideo = false
        return action
    }

    static let legacyOutgoingPreviewsAllowed = false

    func requestStartOutgoingCall(callUUID: UUID, peerDisplayName: String, peerHandle: String) {
        requestStartOutgoingCall(
            callUUID: callUUID, peerDisplayName: peerDisplayName, peerHandle: peerHandle,
            previewsAllowed: Self.legacyOutgoingPreviewsAllowed)
    }

    func requestStartOutgoingCall(
        callUUID: UUID, peerDisplayName: String, peerHandle: String, previewsAllowed: Bool
    ) {
        let action = Self.makeOutgoingStartCallAction(
            callUUID: callUUID, peerDisplayName: peerDisplayName, peerHandle: peerHandle,
            previewsAllowed: previewsAllowed)
        controller.request(CXTransaction(action: action)) { _ in }
    }

    func requestAnswerCall(callUUID: UUID, completion: @escaping @Sendable (Error?) -> Void) {
        let action = CXAnswerCallAction(call: callUUID)
        controller.request(CXTransaction(action: action), completion: completion)
    }

    func reportOutgoingCallConnecting(callUUID: UUID) {
        provider.reportOutgoingCall(with: callUUID, startedConnectingAt: Date())
    }

    func reportOutgoingCallConnected(callUUID: UUID) {
        provider.reportOutgoingCall(with: callUUID, connectedAt: Date())
    }

    func requestEndCall(callUUID: UUID) {
        discardQueuedActions(for: callUUID)
        let action = CXEndCallAction(call: callUUID)
        controller.request(CXTransaction(action: action)) { _ in }
    }

    func requestSetMuted(callUUID: UUID, muted: Bool) {
        let action = CXSetMutedCallAction(call: callUUID, muted: muted)
        controller.request(CXTransaction(action: action)) { _ in }
    }

    func reportCallEnded(callUUID: UUID, reason: CallHangupReason) {
        discardQueuedActions(for: callUUID)
        let cxReason: CXCallEndedReason
        switch reason {
        case .completed: cxReason = .remoteEnded
        case .declined: cxReason = .declinedElsewhere
        case .missed: cxReason = .unanswered
        case .busy: cxReason = .remoteEnded
        case .failed: cxReason = .failed
        }
        provider.reportCall(with: callUUID, endedAt: Date(), reason: cxReason)
    }
}

extension CallKitBridge: CXProviderDelegate {
    nonisolated func providerDidReset(_ provider: CXProvider) {
        _ = provider
        let capturedEpoch = currentResetEpoch()
        Task { @MainActor [weak self] in
            guard let self, self.currentResetEpoch() == capturedEpoch else { return }
            self.resetTransientSessionState()
            self.onUnboundProviderDidReset?()
            self.onProviderDidReset?()
            self.onAudioSessionDeactivated?(AVAudioSession.sharedInstance())
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXStartCallAction) {
        _ = provider
        let callUUID = action.callUUID
        let capturedEpoch = currentResetEpoch()
        // Configure AVAudioSession BEFORE fulfilling so CallKit activates `.voiceChat` cleanly.
        CallAudioRouter.configureVoiceChatSessionSynchronously()
        action.fulfill()
        Task { @MainActor [weak self] in
            guard let self, self.currentResetEpoch() == capturedEpoch else { return }
            self.activeAudioCallID = callUUID
            self.onStartOutgoing?(callUUID)
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXAnswerCallAction) {
        _ = provider
        let callUUID = action.callUUID
        let capturedEpoch = currentResetEpoch()
        // Configure AVAudioSession BEFORE fulfilling so iOS does not activate a stale `.playback`/`.ambient` session.
        CallAudioRouter.configureVoiceChatSessionSynchronously()
        action.fulfill()
        Task { @MainActor [weak self] in
            guard let self, self.currentResetEpoch() == capturedEpoch else { return }
            self.activeAudioCallID = callUUID
            self.recordIncomingAnswerAction(callUUID: callUUID)
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXEndCallAction) {
        _ = provider
        let callUUID = action.callUUID
        let capturedEpoch = currentResetEpoch()
        action.fulfill()
        Task { @MainActor [weak self] in
            guard let self, self.currentResetEpoch() == capturedEpoch else { return }
            if self.activeAudioCallID == callUUID {
                self.activeAudioCallID = nil
            } else if self.activeAudioCallID != nil {
                self.pendingStaleDeactivationsFromSupersededCalls += 1
            }
            self.recordIncomingEndAction(callUUID: callUUID)
        }
    }

    nonisolated func provider(_ provider: CXProvider, perform action: CXSetMutedCallAction) {
        _ = provider
        let callUUID = action.callUUID
        let muted = action.isMuted
        let capturedEpoch = currentResetEpoch()
        action.fulfill()
        Task { @MainActor [weak self] in
            guard let self, self.currentResetEpoch() == capturedEpoch else { return }
            self.recordIncomingMuteAction(callUUID: callUUID, muted: muted)
        }
    }

    nonisolated func provider(_ provider: CXProvider, didActivate audioSession: AVAudioSession) {
        _ = provider
        let box = UncheckedSendableBox(value: audioSession)
        let capturedEpoch = currentResetEpoch()
        Task { @MainActor [weak self] in
            guard let self, self.currentResetEpoch() == capturedEpoch else { return }
            self.activeAudioSession = box.value
            if let handler = self.onAudioSessionActivated {
                handler(box.value)
            } else {
                self.queuedActivatedAudioSession = box.value
            }
        }
    }

    nonisolated func provider(_ provider: CXProvider, didDeactivate audioSession: AVAudioSession) {
        _ = provider
        let box = UncheckedSendableBox(value: audioSession)
        let capturedEpoch = currentResetEpoch()
        Task { @MainActor [weak self] in
            guard let self, self.currentResetEpoch() == capturedEpoch else { return }
            if self.pendingStaleDeactivationsFromSupersededCalls > 0, self.activeAudioCallID != nil {
                self.pendingStaleDeactivationsFromSupersededCalls -= 1
                return
            }
            self.queuedActivatedAudioSession = nil
            self.activeAudioSession = nil
            self.activeAudioCallID = nil
            self.onAudioSessionDeactivated?(box.value)
        }
    }
}
