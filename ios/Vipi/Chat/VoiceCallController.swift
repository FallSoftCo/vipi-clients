import Foundation
import Observation
import VipiCore

/// One compact push-to-talk clip exchanged during Instant Clips spotty-zone fallback.
struct InstantClipItem: Identifiable, Equatable, Sendable {
    let id: String
    let outgoing: Bool
    let durationMs: Int
    let mime: String
    let audioData: Data
    let createdAtMs: Int64

    var durationLabel: String {
        let secs = max(1, (durationMs + 500) / 1_000)
        return String(format: "%d:%02d", secs / 60, secs % 60)
    }
}

/// Snapshot of an active or ringing 1:1 E2EE voice call rendered by `CallScreenView`.
struct ActiveVoiceCall: Identifiable, Equatable {
    var id: UUID { callID }
    let callID: UUID
    let peer: UUID
    var peerName: String
    var peerAvatarJPEG: Data?
    let isOutgoing: Bool
    var state: CallSessionState
    var isPreRingWarm: Bool
    var connectedAtMs: Int64?
    var isMuted: Bool
    var isSpeakerOn: Bool
    var audioRoute: CallAudioRoute
    var healthState: CallHealthState
    var tier1WeakSignal: Bool
    var showBackOnlineWhisper: Bool
    var missedSpeechSeconds: Int?
    var canResumeLiveFromClips: Bool
    var dtlsFingerprintPrefix: String?
    var instantClips: [InstantClipItem]
    var isRecordingClip: Bool
    var playingClipID: String?
    var clipPlaybackRate: Float
    var statusHint: String?
}

/// Ownership: `@MainActor @Observable` coordinator for 1:1 E2EE WebRTC voice calls,
/// CallKit lifecycle, Pre-Ring ICE Warm-Up, bidirectional `vipi-health` anti-`"Can you hear me?"`
/// classification, eyes-free earcons, BT Zero-PCM recovery, Instant Clips fallback (`0.75×` replay),
/// and automatic `"Call Me"` ping resolution on connect.
///
/// Security: Strictly fails closed on unaccepted Message Requests (`!isTrustedLive`), blocked peers,
/// and unverified `identity-change` peers. Offers older than 45 seconds are silently dropped.
@MainActor @Observable final class VoiceCallController {
    weak var chat: ChatSession?
    let engine: any VoiceCallMediaEngine
    let callKit: any CallKitManaging
    let audioRouter: any CallAudioRouting
    let clockMs: () -> Int64
    let autoSync: Bool

    var activeCall: ActiveVoiceCall?
    var lastError: String?
    var missedCallFollowUpPeer: UUID?
    var lastHealthDecision: CallHealthDecision?

    var hasActiveOverlay: Bool { activeCall != nil }
    var isLocalAudioEnabled: Bool { engine.isLocalAudioEnabled }
    var isRemotePlayoutEnabled: Bool { engine.isRemotePlayoutEnabled }

    @ObservationIgnored var stateMachine = CallSessionStateMachine()
    @ObservationIgnored var healthClassifier = CallHealthClassifier()
    @ObservationIgnored var healthSeq: UInt32 = 0
    @ObservationIgnored var lastRemoteHealthSeq: UInt32 = 0
    @ObservationIgnored var lastRemoteHealthPacket: VipiHealthPacket?
    @ObservationIgnored var lastRemoteActivityMs: Int64?
    @ObservationIgnored var lastIceRestartMs: Int64 = 0
    @ObservationIgnored var pendingRemoteIce: [IceCandidatePayload] = []
    @ObservationIgnored var remoteOfferReady = false
    @ObservationIgnored var preRingWarmTask: Task<Void, Never>?
    @ObservationIgnored var backOnlineDismissTask: Task<Void, Never>?
    @ObservationIgnored var callStartMonoMs: Int64 = 0

    init(
        chat: ChatSession,
        engine: (any VoiceCallMediaEngine)? = nil,
        callKit: (any CallKitManaging)? = nil,
        audioRouter: (any CallAudioRouting)? = nil,
        clockMs: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1_000) },
        autoSync: Bool = true
    ) {
        self.chat = chat
        self.engine = engine ?? WebRtcVoiceEngine()
        self.callKit = callKit ?? CallKitBridge()
        self.audioRouter = audioRouter ?? CallAudioRouter()
        self.clockMs = clockMs
        self.autoSync = autoSync
        wireDelegates()
    }

    // MARK: - Trust & Security Gates

    func validatePeerForCall(_ peer: UUID) throws {
        guard let chat, !chat.closed, chat.ready, chat.vault != nil else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        guard !chat.blockedPeers.contains(peer) else {
            throw ServiceFailure(status: 0, code: "contact_blocked")
        }
        guard !chat.changedIdentities.contains(peer) else {
            throw ServiceFailure(status: 0, code: "peer_identity_review_required")
        }
        guard chat.isTrustedLive(peer) else {
            throw ServiceFailure(status: 0, code: "message_request_not_accepted")
        }
    }

    // MARK: - Outgoing Call

    func startOutgoingCall(peer: UUID) async throws {
        try validatePeerForCall(peer)
        guard activeCall == nil else {
            throw ServiceFailure(status: 0, code: "call_already_active")
        }
        guard let chat, let device = chat.core?.device else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }

        lastError = nil
        missedCallFollowUpPeer = nil
        let callID = UUID()
        let now = clockMs()
        resetSessionTracking(nowMs: now)

        _ = stateMachine.apply(.startOutgoing(callID: callID))
        audioRouter.prepareForCall()
        let peerName = chat.name(peer)
        let peerHandle = chat.contacts[peer]?.username ?? peer.uuidString.lowercased()
        callKit.requestStartOutgoingCall(callUUID: callID, peerDisplayName: peerName, peerHandle: peerHandle)

        activeCall = makeInitialCall(
            callID: callID, peer: peer, peerName: peerName, avatar: chat.avatar(peer),
            isOutgoing: true, state: stateMachine.state, preRingWarm: false, fingerprint: nil
        )

        do {
            let iceServers = await chat.api.fetchTurnCredentials(device: device)
            let sdp = try await engine.startOutgoingOffer(iceServers: iceServers, forceRelay: false)
            guard activeCall?.callID == callID else { return }
            activeCall?.dtlsFingerprintPrefix = SdpAudioPolicy.shortFingerprintPrefix(from: sdp)
            let signal = CallSignalPayload.makeOffer(
                callID: callID, sdp: sdp, sentAtMs: clockMs(), preRingWarm: true
            )
            try dispatchSignal(signal, to: peer)
            callKit.reportOutgoingCallConnecting(callUUID: callID)
        } catch {
            lastError = ChatSession.explanation(error)
            teardownCall(reason: .failed, notifyPeer: false, reportToCallKit: true)
            throw error
        }
    }

    // MARK: - Incoming Signaling

    func handleIncomingSignal(_ signal: CallSignalPayload, from peer: UUID, nowMs: Int64? = nil) {
        let now = nowMs ?? clockMs()
        guard let validated = signal.validated(), let callID = validated.callUUID else { return }
        do { try validatePeerForCall(peer) } catch { return }

        switch validated.type {
        case .offer:
            handleIncomingOffer(validated, callID: callID, from: peer, nowMs: now)

        case .ringing:
            guard activeCall?.callID == callID, activeCall?.peer == peer else { return }
            _ = stateMachine.apply(.receiveRinging)
            activeCall?.isPreRingWarm = validated.preRingWarm == true
            activeCall?.statusHint = String(localized: "Ringing…")

        case .answer:
            guard activeCall?.callID == callID, activeCall?.peer == peer, let sdp = validated.sdp else { return }
            _ = stateMachine.apply(.receiveAnswer)
            activeCall?.state = stateMachine.state
            activeCall?.dtlsFingerprintPrefix = SdpAudioPolicy.shortFingerprintPrefix(from: sdp)
            Task { @MainActor [weak self] in
                guard let self, self.activeCall?.callID == callID else { return }
                do {
                    try await self.engine.applyRemoteAnswer(sdp: sdp)
                    await self.flushPendingRemoteIce()
                } catch {
                    self.teardownCall(reason: .failed, notifyPeer: true, reportToCallKit: true)
                }
            }

        case .ice:
            guard activeCall?.callID == callID, activeCall?.peer == peer, let candidate = validated.ice else { return }
            if remoteOfferReady || activeCall?.isOutgoing == true {
                Task { @MainActor [weak self] in await self?.engine.addRemoteIceCandidate(candidate) }
            } else {
                pendingRemoteIce.append(candidate)
            }

        case .iceRestart:
            guard activeCall?.callID == callID, activeCall?.peer == peer, let sdp = validated.sdp else { return }
            _ = stateMachine.apply(.networkHandoffStarted)
            activeCall?.state = stateMachine.state
            Task { @MainActor [weak self] in
                guard let self, self.activeCall?.callID == callID else { return }
                do {
                    let answerSdp = try await self.engine.applyRemoteOfferAndCreateAnswer(sdp: sdp)
                    try self.dispatchSignal(
                        .makeAnswer(callID: callID, sdp: answerSdp, sentAtMs: self.clockMs()), to: peer
                    )
                } catch {
                    self.teardownCall(reason: .failed, notifyPeer: true, reportToCallKit: true)
                }
            }

        case .busy:
            guard activeCall?.callID == callID, activeCall?.peer == peer else { return }
            missedCallFollowUpPeer = peer
            teardownCall(reason: .busy, notifyPeer: false, reportToCallKit: true)

        case .hangup:
            guard activeCall?.callID == callID, activeCall?.peer == peer else { return }
            let reason = validated.reason ?? .completed
            if activeCall?.isOutgoing == true, reason == .declined || reason == .missed {
                missedCallFollowUpPeer = peer
            }
            teardownCall(reason: reason, notifyPeer: false, reportToCallKit: true)

        case .instantClip:
            guard activeCall?.callID == callID, activeCall?.peer == peer else { return }
            if let clipID = validated.clipID, let b64 = validated.clipDataBase64,
                let data = Data(base64Encoded: b64), let durationMs = validated.clipDurationMs
            {
                receiveInstantClip(
                    id: clipID, audioData: data, durationMs: durationMs,
                    mime: validated.clipMime ?? "audio/mp4", nowMs: now
                )
            } else if activeCall?.state != .instantClips {
                switchToInstantClips()
            }
        }
    }

    private func handleIncomingOffer(
        _ signal: CallSignalPayload, callID: UUID, from peer: UUID, nowMs: Int64
    ) {
        guard !signal.isOfferStale(nowMs: nowMs), let sdp = signal.sdp else { return }
        if let existing = activeCall {
            if existing.callID == callID { return }
            try? dispatchSignal(.makeBusy(callID: callID, sentAtMs: nowMs), to: peer)
            return
        }
        guard let chat, let device = chat.core?.device else { return }

        lastError = nil
        missedCallFollowUpPeer = nil
        resetSessionTracking(nowMs: nowMs)
        lastRemoteActivityMs = nowMs

        // Pre-Ring ICE Warm-Up invariant: mic & remote playout stay strictly OFF until Answer.
        _ = stateMachine.apply(.receiveOffer(callID: callID, preRingWarm: true))
        let peerName = chat.name(peer)
        let peerHandle = chat.contacts[peer]?.username ?? peer.uuidString.lowercased()

        // Synchronous CallKit incoming call report BEFORE any async work.
        callKit.reportIncomingCallSynchronously(
            callUUID: callID, peerDisplayName: peerName, peerHandle: peerHandle
        ) { _ in }

        activeCall = makeInitialCall(
            callID: callID, peer: peer, peerName: peerName, avatar: chat.avatar(peer),
            isOutgoing: false, state: .incomingRinging, preRingWarm: true,
            fingerprint: SdpAudioPolicy.shortFingerprintPrefix(from: sdp)
        )

        preRingWarmTask?.cancel()
        preRingWarmTask = Task { @MainActor [weak self] in
            guard let self, self.activeCall?.callID == callID else { return }
            let iceServers = await chat.api.fetchTurnCredentials(device: device)
            guard !Task.isCancelled, self.activeCall?.callID == callID else { return }
            do {
                try await self.engine.prepareIncomingOffer(sdp: sdp, iceServers: iceServers, forceRelay: false)
                self.remoteOfferReady = true
                await self.flushPendingRemoteIce()
                try? self.dispatchSignal(
                    .makeRinging(callID: callID, sentAtMs: self.clockMs(), preRingWarm: true), to: peer
                )
            } catch {
                self.teardownCall(reason: .failed, notifyPeer: true, reportToCallKit: true)
            }
        }
    }

    // MARK: - User Actions (Answer, Decline, End, Mute, Route, BT Recovery)

    func answerIncomingCall() {
        Task { @MainActor [weak self] in await self?.answerIncomingCallAsync() }
    }

    func answerIncomingCallAsync() async {
        guard let call = activeCall, call.state == .incomingRinging else { return }
        if let warmTask = preRingWarmTask { await warmTask.value }
        guard activeCall?.callID == call.callID, activeCall?.state == .incomingRinging else { return }

        audioRouter.prepareForCall()
        _ = stateMachine.apply(.localAnswer)
        activeCall?.state = stateMachine.state
        activeCall?.isPreRingWarm = false

        do {
            let answerSdp = try await engine.acceptIncomingAndCreateAnswer()
            engine.setLocalAudioEnabled(!(activeCall?.isMuted ?? false))
            engine.setRemotePlayoutEnabled(true)
            try dispatchSignal(
                .makeAnswer(callID: call.callID, sdp: answerSdp, sentAtMs: clockMs()), to: call.peer
            )
        } catch {
            lastError = ChatSession.explanation(error)
            teardownCall(reason: .failed, notifyPeer: true, reportToCallKit: true)
        }
    }

    func declineIncomingCall() {
        guard let call = activeCall, call.state == .incomingRinging else { return }
        teardownCall(reason: .declined, notifyPeer: true, reportToCallKit: true)
    }

    func endActiveCall(reason: CallHangupReason = .completed) {
        guard let call = activeCall else { return }
        let resolvedReason: CallHangupReason
        if call.isOutgoing && call.state == .outgoingDialing && reason == .completed {
            resolvedReason = .missed
            missedCallFollowUpPeer = call.peer
        } else {
            resolvedReason = reason
        }
        teardownCall(reason: resolvedReason, notifyPeer: true, reportToCallKit: true)
    }

    func toggleMute() {
        guard let call = activeCall else { return }
        setMuted(!call.isMuted)
        callKit.requestSetMuted(callUUID: call.callID, muted: !call.isMuted)
    }

    func setMuted(_ muted: Bool) {
        guard activeCall != nil else { return }
        activeCall?.isMuted = muted
        if stateMachine.microphoneEnabled { engine.setLocalAudioEnabled(!muted) }
    }

    func toggleSpeaker() {
        guard let call = activeCall else { return }
        setSpeakerEnabled(!call.isSpeakerOn)
    }

    func setSpeakerEnabled(_ enabled: Bool) {
        audioRouter.setSpeakerEnabled(enabled)
        activeCall?.isSpeakerOn = audioRouter.isSpeakerEnabled
        activeCall?.audioRoute = audioRouter.currentRoute
    }

    /// 1-tap BT Zero-PCM route recovery: switches input to the iPhone built-in mic without dropping the call.
    func switchToPhoneMic() {
        audioRouter.switchToPhoneMic()
        activeCall?.audioRoute = audioRouter.currentRoute
        activeCall?.isSpeakerOn = audioRouter.isSpeakerEnabled
        if activeCall?.healthState == .micRouteFault { activeCall?.healthState = .calm }
    }

    func dismissMissedCallFollowUp() { missedCallFollowUpPeer = nil }

    func close() {
        preRingWarmTask?.cancel()
        preRingWarmTask = nil
        backOnlineDismissTask?.cancel()
        backOnlineDismissTask = nil
        teardownCall(reason: .completed, notifyPeer: false, reportToCallKit: true)
    }

    // MARK: - Internal Helpers

    func handleCallFirstConnected(_ call: ActiveVoiceCall) {
        let now = clockMs()
        activeCall?.connectedAtMs = now
        activeCall?.statusHint = nil
        if call.isOutgoing { callKit.reportOutgoingCallConnected(callUUID: call.callID) }
        if let vault = chat?.vault {
            let cancelledIDs =
                (try? CallMeStore.resolveOnCallConnected(
                    vault: vault, peerKey: call.peer.uuidString.lowercased(), now: now
                )) ?? []
            CallMeSnoozeScheduler.cancel(identifiers: cancelledIDs)
            chat?.revision += 1
        }
    }

    func flushPendingRemoteIce() async {
        let queued = pendingRemoteIce
        pendingRemoteIce.removeAll()
        for candidate in queued { await engine.addRemoteIceCandidate(candidate) }
    }

    func dispatchSignal(_ signal: CallSignalPayload, to peer: UUID) throws {
        guard let chat else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        _ = try chat.send(
            signal.fallbackText(), peer: peer, silent: signal.shouldSendSilently, callSignal: signal
        )
        if autoSync {
            Task { @MainActor [weak chat] in await chat?.synchronize() }
        }
    }

    func teardownCall(reason: CallHangupReason, notifyPeer: Bool, reportToCallKit: Bool) {
        preRingWarmTask?.cancel()
        preRingWarmTask = nil
        backOnlineDismissTask?.cancel()
        backOnlineDismissTask = nil

        if let call = activeCall {
            if notifyPeer {
                let hangup = CallSignalPayload.makeHangup(callID: call.callID, reason: reason, sentAtMs: clockMs())
                try? dispatchSignal(hangup, to: call.peer)
            }
            if reportToCallKit {
                callKit.reportCallEnded(callUUID: call.callID, reason: reason)
                callKit.requestEndCall(callUUID: call.callID)
            }
        }

        _ = stateMachine.apply(.end(reason))
        engine.close()
        audioRouter.teardown()
        activeCall = nil
        pendingRemoteIce.removeAll()
        remoteOfferReady = false
        lastRemoteHealthPacket = nil
        lastRemoteActivityMs = nil
        healthClassifier.reset()
        stateMachine.reset()
    }

    private func resetSessionTracking(nowMs: Int64) {
        callStartMonoMs = nowMs
        stateMachine.reset()
        healthClassifier.reset()
        healthSeq = 0
        lastRemoteHealthSeq = 0
        lastRemoteHealthPacket = nil
        lastRemoteActivityMs = nil
        pendingRemoteIce.removeAll()
        remoteOfferReady = false
    }

    private func makeInitialCall(
        callID: UUID, peer: UUID, peerName: String, avatar: Data?,
        isOutgoing: Bool, state: CallSessionState, preRingWarm: Bool, fingerprint: String?
    ) -> ActiveVoiceCall {
        ActiveVoiceCall(
            callID: callID, peer: peer, peerName: peerName, peerAvatarJPEG: avatar,
            isOutgoing: isOutgoing, state: state, isPreRingWarm: preRingWarm, connectedAtMs: nil,
            isMuted: false, isSpeakerOn: audioRouter.isSpeakerEnabled, audioRoute: audioRouter.currentRoute,
            healthState: .calm, tier1WeakSignal: false, showBackOnlineWhisper: false,
            missedSpeechSeconds: nil, canResumeLiveFromClips: false, dtlsFingerprintPrefix: fingerprint,
            instantClips: [], isRecordingClip: false, playingClipID: nil, clipPlaybackRate: 1.0,
            statusHint: nil
        )
    }
}
