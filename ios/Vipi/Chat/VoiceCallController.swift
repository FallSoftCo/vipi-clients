import AVFoundation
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
    var localDtlsFingerprint: String? = nil
    var remoteDtlsFingerprint: String? = nil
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
    var hasPendingPushKitCall: Bool { !pendingPushKitCalls.isEmpty }
    var isLocalAudioEnabled: Bool { engine.isLocalAudioEnabled }
    var isRemotePlayoutEnabled: Bool { engine.isRemotePlayoutEnabled }

    /// Determines how call teardown synchronizes with CallKit without double-ending.
    enum CallKitEndAction: Equatable, Sendable {
        case none
        case requestLocalEnd
        case reportRemoteOrFailure
    }

    @ObservationIgnored var stateMachine = CallSessionStateMachine()
    @ObservationIgnored var healthClassifier = CallHealthClassifier()
    @ObservationIgnored var healthSeq: UInt32 = 0
    @ObservationIgnored var lastRemoteHealthSeq: UInt32 = 0
    @ObservationIgnored var lastRemoteHealthPacket: VipiHealthPacket?
    @ObservationIgnored var lastRemoteActivityMs: Int64?
    @ObservationIgnored var lastIceRestartMs: Int64 = 0
    @ObservationIgnored var pendingRemoteIce: [IceCandidatePayload] = []
    @ObservationIgnored var pendingLocalIceBeforeAnswer: [IceCandidatePayload] = []
    @ObservationIgnored var remoteOfferReady = false
    @ObservationIgnored var preRingWarmTask: Task<Void, Never>?
    @ObservationIgnored var backOnlineDismissTask: Task<Void, Never>?
    @ObservationIgnored var ringTimeoutTask: Task<Void, Never>?
    @ObservationIgnored var ringTimeoutDuration: Duration = .seconds(45)
    @ObservationIgnored var connectingTimeoutTask: Task<Void, Never>?
    @ObservationIgnored var connectingTimeoutDuration: Duration = .seconds(30)
    @ObservationIgnored var reconnectingTimeoutTask: Task<Void, Never>?
    @ObservationIgnored var reconnectingDeadPeerTimeoutDuration: Duration = .seconds(40)
    @ObservationIgnored var lastRemoteIceUfrag: String?
    @ObservationIgnored var activeAudioCallID: UUID?
    @ObservationIgnored var pendingGlareEndedCallIDs = Set<UUID>()
    @ObservationIgnored var callStartMonoMs: Int64 = 0
    @ObservationIgnored var isAnsweringCall = false
    @ObservationIgnored var clipRecordingIntentActive = false
    @ObservationIgnored var clipRecordStartTask: Task<Void, Never>?
    struct PendingPushKitCall: Equatable, Sendable {
        let provisionalUUID: UUID
        var callID: UUID?
        var peer: UUID?
        var pendingAnswer: Bool = false
        var pendingEnd: Bool = false
        var pendingMuted: Bool? = nil
        let createdAtMs: Int64
    }

    @ObservationIgnored var activeEngineCallID: UUID?
    @ObservationIgnored var activeCallKitUUID: UUID?
    @ObservationIgnored var pendingPushKitCalls: [UUID: PendingPushKitCall] = [:]
    @ObservationIgnored var orphanPendingCallKitAnswers = Set<UUID>()
    @ObservationIgnored var orphanPendingCallKitEnds = Set<UUID>()
    @ObservationIgnored var orphanPendingCallKitMutes: [UUID: Bool] = [:]
    @ObservationIgnored var recentlyEndedCallIDs: [UUID] = []
    @ObservationIgnored var turnFetchedAtMs: Int64 = 0
    @ObservationIgnored var turnTtlSeconds: Int?
    @ObservationIgnored var turnFromFallback = false
    @ObservationIgnored var iceFailedRestartAttempts = 0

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
        self.callKit = callKit ?? CallKitBridge.shared
        self.audioRouter = audioRouter ?? CallAudioRouter()
        self.clockMs = clockMs
        self.autoSync = autoSync
        wireDelegates()
    }

    func stageProvisionalPushKitCall(
        uuid: UUID,
        callID: UUID? = nil,
        peer: UUID? = nil,
        pendingAnswer: Bool = false,
        pendingEnd: Bool = false,
        pendingMuted: Bool? = nil
    ) {
        let mergedAnswer = pendingAnswer || orphanPendingCallKitAnswers.remove(uuid) != nil
        let mergedEnd = pendingEnd || orphanPendingCallKitEnds.remove(uuid) != nil
        let mergedMute = pendingMuted ?? orphanPendingCallKitMutes.removeValue(forKey: uuid)
        pendingPushKitCalls[uuid] = PendingPushKitCall(
            provisionalUUID: uuid,
            callID: callID,
            peer: peer,
            pendingAnswer: mergedAnswer,
            pendingEnd: mergedEnd,
            pendingMuted: mergedMute,
            createdAtMs: clockMs()
        )
    }

    /// Hands off a provisional CallKit call reported during cold launch before `ChatSession` attached.
    /// Replays any Lock-Screen Answer/Decline/Mute actions captured prior to handoff without double-ringing.
    func adoptColdLaunchPushKitCall(
        provisionalUUID: UUID,
        callID: UUID?,
        peer: UUID?,
        signal: CallSignalPayload?,
        pendingAnswer: Bool,
        pendingEnd: Bool,
        pendingMuted: Bool?
    ) {
        stageProvisionalPushKitCall(
            uuid: provisionalUUID,
            callID: callID,
            peer: peer,
            pendingAnswer: pendingAnswer,
            pendingEnd: pendingEnd,
            pendingMuted: pendingMuted
        )
        guard let signal, let peer else { return }
        handleIncomingSignal(signal, from: peer)
        if clearUnadoptedPushKitCall(uuid: provisionalUUID) {
            callKit.reportCallEnded(callUUID: provisionalUUID, reason: .completed)
        }
    }

    func clearUnadoptedPushKitCall(uuid: UUID) -> Bool {
        orphanPendingCallKitAnswers.remove(uuid)
        orphanPendingCallKitEnds.remove(uuid)
        orphanPendingCallKitMutes.removeValue(forKey: uuid)
        return pendingPushKitCalls.removeValue(forKey: uuid) != nil
    }

    private func claimPendingPushKitCall(for callID: UUID) -> PendingPushKitCall? {
        if let exact = pendingPushKitCalls.values.first(where: { $0.callID == callID }) {
            return pendingPushKitCalls.removeValue(forKey: exact.provisionalUUID)
        }
        let unresolved = pendingPushKitCalls.values
            .filter { $0.callID == nil }
            .sorted { $0.createdAtMs < $1.createdAtMs }
        if let oldest = unresolved.first {
            return pendingPushKitCalls.removeValue(forKey: oldest.provisionalUUID)
        }
        return nil
    }

    private func recordRecentlyEndedCallID(_ callID: UUID) {
        if !recentlyEndedCallIDs.contains(callID) {
            recentlyEndedCallIDs.append(callID)
            if recentlyEndedCallIDs.count > 32 {
                recentlyEndedCallIDs.removeFirst()
            }
        }
    }

    func matchesActiveCallKitUUID(_ uuid: UUID) -> Bool {
        guard let call = activeCall else { return false }
        return uuid == activeCallKitUUID || uuid == call.callID
    }

    var currentCallKitUUID: UUID? { activeCallKitUUID ?? activeCall?.callID }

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
        guard await audioRouter.requestRecordPermission() else {
            throw ServiceFailure(status: 0, code: "microphone_permission_denied")
        }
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

        activeCallKitUUID = callID
        activeCall = makeInitialCall(
            callID: callID, peer: peer, peerName: peerName, avatar: chat.avatar(peer),
            isOutgoing: true, state: stateMachine.state, preRingWarm: false
        )
        scheduleRingTimeout(for: callID, isOutgoing: true)

        do {
            let turn = await chat.api.fetchTurnCredentialsResult(device: device)
            recordTurnFetch(turn, nowMs: clockMs())
            guard activeCall?.callID == callID else {
                closeStaleEngineIfOwned(callID: callID)
                return
            }
            activeEngineCallID = callID
            let initialMuted = activeCall?.isMuted ?? false
            let sdp = try await engine.startOutgoingOffer(
                iceServers: turn.iceServers, forceRelay: false, initialMuted: initialMuted)
            guard activeCall?.callID == callID else {
                closeStaleEngineIfOwned(callID: callID)
                return
            }
            // Re-apply latest mute state in case user toggled Mute while TURN fetch or SDP creation ran.
            engine.setLocalAudioEnabled(!(activeCall?.isMuted ?? false))
            updateCallSas(localSdp: sdp)
            let signal = CallSignalPayload.makeOffer(
                callID: callID, sdp: sdp, sentAtMs: clockMs(), preRingWarm: true
            )
            try dispatchSignal(signal, to: peer)
            callKit.reportOutgoingCallConnecting(callUUID: callID)
        } catch {
            guard activeCall?.callID == callID else {
                closeStaleEngineIfOwned(callID: callID)
                return
            }
            lastError = ChatSession.explanation(error)
            teardownCall(reason: .failed, notifyPeer: false, callKitAction: .reportRemoteOrFailure)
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
            guard activeCall?.callID == callID, activeCall?.peer == peer,
                activeCall?.state != .incomingRinging, let sdp = validated.sdp
            else { return }
            guard engine.signalingStateAllowsRemoteAnswer else { return }
            ringTimeoutTask?.cancel()
            ringTimeoutTask = nil
            lastRemoteActivityMs = now
            if let ufrag = SdpAudioPolicy.extractIceUfrag(from: sdp) {
                lastRemoteIceUfrag = ufrag
            }
            if stateMachine.state == .outgoingDialing || stateMachine.state == .connecting {
                _ = stateMachine.apply(.receiveAnswer)
                activeCall?.state = stateMachine.state
                scheduleConnectingTimeout(for: callID)
            }
            updateCallSas(remoteSdp: sdp)
            Task { @MainActor [weak self] in
                guard let self, self.activeCall?.callID == callID else { return }
                guard self.engine.signalingStateAllowsRemoteAnswer else { return }
                do {
                    try await self.engine.applyRemoteAnswer(sdp: sdp)
                    guard self.activeCall?.callID == callID else { return }
                    await self.flushPendingRemoteIce()
                } catch {
                    guard self.activeCall?.callID == callID else { return }
                    self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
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
            handleIncomingIceRestart(validated, callID: callID, from: peer, nowMs: now)

        case .busy:
            guard activeCall?.callID == callID, activeCall?.peer == peer else { return }
            missedCallFollowUpPeer = peer
            teardownCall(reason: .busy, notifyPeer: false, callKitAction: .reportRemoteOrFailure)

        case .hangup:
            guard activeCall?.callID == callID, activeCall?.peer == peer else { return }
            let reason = validated.reason ?? .completed
            if activeCall?.isOutgoing == true, reason == .declined || reason == .missed {
                missedCallFollowUpPeer = peer
            }
            teardownCall(reason: reason, notifyPeer: false, callKitAction: .reportRemoteOrFailure)

        case .instantClip:
            guard activeCall?.callID == callID, activeCall?.peer == peer,
                let state = activeCall?.state,
                state == .connected || state == .reconnecting || state == .instantClips
            else { return }
            if let clipID = validated.clipID, let b64 = validated.clipDataBase64,
                let data = Data(base64Encoded: b64), let durationMs = validated.clipDurationMs
            {
                receiveInstantClip(
                    id: clipID, audioData: data, durationMs: durationMs,
                    mime: validated.clipMime ?? "audio/mp4", nowMs: now
                )
            } else if state != .instantClips {
                switchToInstantClips(notifyPeer: false)
            }

        case .resumeLive:
            guard activeCall?.callID == callID, activeCall?.peer == peer,
                activeCall?.state == .instantClips
            else { return }
            lastRemoteActivityMs = now
            applyRemoteResumeLive()
        }
    }

    private struct IncomingOfferGlareResolution {
        let proceed: Bool
        let autoAnswer: Bool
        let preservedMute: Bool
    }

    private func resolveIncomingOfferGlare(
        callID: UUID, from peer: UUID, nowMs: Int64
    ) -> IncomingOfferGlareResolution {
        guard let existing = activeCall else {
            return IncomingOfferGlareResolution(proceed: true, autoAnswer: false, preservedMute: false)
        }
        if existing.callID == callID {
            return IncomingOfferGlareResolution(proceed: false, autoAnswer: false, preservedMute: false)
        }
        if existing.state == .outgoingDialing && existing.peer == peer {
            let isPolite: Bool
            if let localUserID = chat?.profile?.id ?? chat?.vault?.account {
                isPolite = CallSessionStateMachine.isPolitePeer(localUserID: localUserID, peerUserID: peer)
            } else {
                isPolite = true
            }
            if !isPolite {
                // Impolite peer wins glare: ignore colliding offer silently without sending BUSY.
                return IncomingOfferGlareResolution(proceed: false, autoAnswer: false, preservedMute: false)
            }
            // Polite peer yields its outgoing offer silently and auto-answers the peer's offer.
            let preservedMute = existing.isMuted
            let yieldedCallKitUUID = activeCallKitUUID ?? existing.callID
            let yieldedAudioOwner = activeAudioCallID
            teardownCall(reason: .completed, notifyPeer: false, callKitAction: .requestLocalEnd)
            pendingGlareEndedCallIDs.insert(yieldedCallKitUUID)
            activeAudioCallID = yieldedAudioOwner
            return IncomingOfferGlareResolution(proceed: true, autoAnswer: true, preservedMute: preservedMute)
        }
        try? dispatchSignal(.makeBusy(callID: callID, sentAtMs: nowMs), to: peer)
        return IncomingOfferGlareResolution(proceed: false, autoAnswer: false, preservedMute: false)
    }

    private func startPreRingWarmUp(
        callID: UUID, peer: UUID, sdp: String, chat: ChatSession, device: DeviceCredential
    ) {
        preRingWarmTask?.cancel()
        preRingWarmTask = Task { @MainActor [weak self] in
            guard let self, self.activeCall?.callID == callID else { return }
            let turn = await chat.api.fetchTurnCredentialsResult(device: device)
            self.recordTurnFetch(turn, nowMs: self.clockMs())
            guard !Task.isCancelled, self.activeCall?.callID == callID else {
                self.closeStaleEngineIfOwned(callID: callID)
                return
            }
            do {
                self.activeEngineCallID = callID
                try await self.engine.prepareIncomingOffer(
                    sdp: sdp, iceServers: turn.iceServers, forceRelay: false)
                guard !Task.isCancelled, self.activeCall?.callID == callID else {
                    self.closeStaleEngineIfOwned(callID: callID)
                    return
                }
                self.remoteOfferReady = true
                await self.flushPendingRemoteIce()
                guard !Task.isCancelled, self.activeCall?.callID == callID else {
                    self.closeStaleEngineIfOwned(callID: callID)
                    return
                }
                try? self.dispatchSignal(
                    .makeRinging(callID: callID, sentAtMs: self.clockMs(), preRingWarm: true), to: peer
                )
            } catch {
                guard self.activeCall?.callID == callID else {
                    self.closeStaleEngineIfOwned(callID: callID)
                    return
                }
                self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
            }
        }
    }

    private func handleIncomingOffer(
        _ signal: CallSignalPayload, callID: UUID, from peer: UUID, nowMs: Int64
    ) {
        guard !signal.isOfferStale(nowMs: nowMs), !recentlyEndedCallIDs.contains(callID), let sdp = signal.sdp,
            Self.hasValidAudioOfferSdp(sdp)
        else { return }
        let glare = resolveIncomingOfferGlare(callID: callID, from: peer, nowMs: nowMs)
        guard glare.proceed else { return }
        guard let chat, let device = chat.core?.device else { return }

        lastError = nil
        missedCallFollowUpPeer = nil
        resetSessionTracking(nowMs: nowMs)
        lastRemoteActivityMs = nowMs
        if let ufrag = SdpAudioPolicy.extractIceUfrag(from: sdp) {
            lastRemoteIceUfrag = ufrag
        }

        // Pre-Ring ICE Warm-Up invariant: mic & remote playout stay strictly OFF until Answer.
        _ = stateMachine.apply(.receiveOffer(callID: callID, preRingWarm: true))
        let peerName = chat.name(peer)
        let callKitName = chat.previewsOutsideApp ? peerName : String(localized: "Incoming Vipi Call")
        let callKitHandle =
            chat.previewsOutsideApp
            ? (chat.contacts[peer]?.username ?? peer.uuidString.lowercased())
            : callID.uuidString.lowercased()

        // Synchronous CallKit incoming call report BEFORE any async work (or adopt provisional PushKit UUID).
        let adoptedPending = claimPendingPushKitCall(for: callID)
        var deferGlareAutoAnswerToReportCallback = false
        if let adoptedPending {
            activeCallKitUUID = adoptedPending.provisionalUUID
            callKit.updateIncomingCall(
                callUUID: adoptedPending.provisionalUUID, peerDisplayName: callKitName, peerHandle: callKitHandle)
        } else {
            activeCallKitUUID = callID
            let shouldAutoAnswer = glare.autoAnswer
            deferGlareAutoAnswerToReportCallback = shouldAutoAnswer
            callKit.reportIncomingCallSynchronously(
                callUUID: callID, peerDisplayName: callKitName, peerHandle: callKitHandle
            ) { [weak self] error in
                Task { @MainActor [weak self] in
                    guard let self, self.activeCall?.callID == callID else { return }
                    if error != nil {
                        self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .none)
                        return
                    }
                    if shouldAutoAnswer {
                        self.answerIncomingCall()
                    }
                }
            }
        }

        let remoteFingerprint = SdpAudioPolicy.normalizedDtlsFingerprint(from: sdp)
        var initialCall = makeInitialCall(
            callID: callID, peer: peer, peerName: peerName, avatar: chat.avatar(peer),
            isOutgoing: false, state: .incomingRinging, preRingWarm: true,
            remoteFingerprint: remoteFingerprint
        )
        initialCall.isMuted = adoptedPending?.pendingMuted ?? glare.preservedMute
        activeCall = initialCall
        chat.startEventsForActiveCallIfNeeded()

        if adoptedPending?.pendingEnd == true {
            declineIncomingCall(fromCallKit: true)
            return
        }

        scheduleRingTimeout(for: callID, isOutgoing: false)
        startPreRingWarmUp(callID: callID, peer: peer, sdp: sdp, chat: chat, device: device)
        if adoptedPending?.pendingAnswer == true {
            Task { @MainActor [weak self] in
                await self?.answerIncomingCallAsync()
            }
        } else if glare.autoAnswer && !deferGlareAutoAnswerToReportCallback {
            answerIncomingCall()
        }
    }

    // MARK: - User Actions (Answer, Decline, End, Mute, Route, BT Recovery)

    func answerIncomingCall() {
        guard let call = activeCall, call.state == .incomingRinging, !isAnsweringCall else { return }
        let callID = call.callID
        callKit.requestAnswerCall(callUUID: currentCallKitUUID ?? call.callID) { [weak self] error in
            guard error != nil else { return }
            Task { @MainActor [weak self] in
                guard let self, self.activeCall?.callID == callID else { return }
                await self.answerIncomingCallAsync(activateAudioDirectlyOnFallback: true)
            }
        }
    }

    func answerIncomingCallAsync(activateAudioDirectlyOnFallback: Bool = false) async {
        guard !isAnsweringCall, let call = activeCall, call.state == .incomingRinging else { return }
        let callID = call.callID
        isAnsweringCall = true
        defer { isAnsweringCall = false }

        let granted = await audioRouter.requestRecordPermission()
        guard activeCall?.callID == callID, activeCall?.state == .incomingRinging else { return }
        guard granted else {
            lastError = ChatSession.explanation(ServiceFailure(status: 0, code: "microphone_permission_denied"))
            teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
            return
        }
        if let warmTask = preRingWarmTask { await warmTask.value }
        guard activeCall?.callID == callID, activeCall?.state == .incomingRinging else { return }

        ringTimeoutTask?.cancel()
        ringTimeoutTask = nil
        if activateAudioDirectlyOnFallback {
            audioRouter.activateSessionDirectlyForFallback()
            activeAudioCallID = currentCallKitUUID
            engine.audioSessionDidActivate(AVAudioSession.sharedInstance())
        } else {
            audioRouter.prepareForCall()
            if let existingSession = callKit.activeAudioSession, activeAudioCallID != currentCallKitUUID {
                activeAudioCallID = currentCallKitUUID
                audioRouter.audioSessionActivatedByCallKit(existingSession)
                engine.audioSessionDidActivate(existingSession)
            }
        }
        _ = stateMachine.apply(.localAnswer)
        activeCall?.state = stateMachine.state
        activeCall?.isPreRingWarm = false
        scheduleConnectingTimeout(for: callID)

        do {
            let answerSdp = try await engine.acceptIncomingAndCreateAnswer()
            guard activeCall?.callID == callID else {
                closeStaleEngineIfOwned(callID: callID)
                return
            }
            updateCallSas(localSdp: answerSdp)
            engine.setLocalAudioEnabled(!(activeCall?.isMuted ?? false))
            engine.setRemotePlayoutEnabled(true)
            try dispatchSignal(
                .makeAnswer(callID: callID, sdp: answerSdp, sentAtMs: clockMs()), to: call.peer
            )
            flushPendingLocalIceBeforeAnswer(callID: callID, peer: call.peer)
        } catch {
            guard activeCall?.callID == callID else {
                closeStaleEngineIfOwned(callID: callID)
                return
            }
            lastError = ChatSession.explanation(error)
            teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
        }
    }

    func declineIncomingCall(fromCallKit: Bool = false) {
        guard let call = activeCall, call.state == .incomingRinging else { return }
        teardownCall(reason: .declined, notifyPeer: true, callKitAction: fromCallKit ? .none : .requestLocalEnd)
    }

    func endActiveCall(reason: CallHangupReason = .completed, fromCallKit: Bool = false) {
        guard let call = activeCall else { return }
        let resolvedReason: CallHangupReason
        if call.isOutgoing && call.state == .outgoingDialing && reason == .completed {
            resolvedReason = .missed
            missedCallFollowUpPeer = call.peer
        } else {
            resolvedReason = reason
        }
        teardownCall(reason: resolvedReason, notifyPeer: true, callKitAction: fromCallKit ? .none : .requestLocalEnd)
    }

    /// Immediately ends an active or ringing call with `peer` when trust is revoked
    /// (peer blocked or Signal identity key changed).
    func terminateCallIfPeer(_ peer: UUID, reason: CallHangupReason = .failed) {
        guard activeCall?.peer == peer else { return }
        teardownCall(reason: reason, notifyPeer: false, callKitAction: .reportRemoteOrFailure)
    }

    /// Terminates an active call when transport permanently rejects its offer (e.g. `403 call_conversation_required`).
    func terminateCallIfMatching(
        callID: UUID, reason: CallHangupReason = .failed, errorMessage: String? = nil
    ) {
        guard activeCall?.callID == callID else { return }
        if let errorMessage { lastError = errorMessage }
        teardownCall(reason: reason, notifyPeer: false, callKitAction: .reportRemoteOrFailure)
    }

    func toggleMute() {
        guard let call = activeCall else { return }
        setMuted(!call.isMuted)
        callKit.requestSetMuted(callUUID: currentCallKitUUID ?? call.callID, muted: !call.isMuted)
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
        ringTimeoutTask?.cancel()
        ringTimeoutTask = nil
        connectingTimeoutTask?.cancel()
        connectingTimeoutTask = nil
        reconnectingTimeoutTask?.cancel()
        reconnectingTimeoutTask = nil
        clipRecordStartTask?.cancel()
        clipRecordStartTask = nil
        clipRecordingIntentActive = false
        let remainingPending = Array(pendingPushKitCalls.keys)
        pendingPushKitCalls.removeAll()
        orphanPendingCallKitAnswers.removeAll()
        orphanPendingCallKitEnds.removeAll()
        orphanPendingCallKitMutes.removeAll()
        pendingGlareEndedCallIDs.removeAll()
        activeAudioCallID = nil
        for uuid in remainingPending {
            callKit.reportCallEnded(callUUID: uuid, reason: .completed)
        }
        teardownCall(reason: .completed, notifyPeer: false, callKitAction: .reportRemoteOrFailure)
    }

    func teardownCall(reason: CallHangupReason, notifyPeer: Bool, callKitAction: CallKitEndAction) {
        preRingWarmTask?.cancel()
        preRingWarmTask = nil
        backOnlineDismissTask?.cancel()
        backOnlineDismissTask = nil
        ringTimeoutTask?.cancel()
        ringTimeoutTask = nil
        connectingTimeoutTask?.cancel()
        connectingTimeoutTask = nil
        reconnectingTimeoutTask?.cancel()
        reconnectingTimeoutTask = nil
        clipRecordStartTask?.cancel()
        clipRecordStartTask = nil
        clipRecordingIntentActive = false
        isAnsweringCall = false

        let endedCallID = activeCall?.callID
        let endedCallKitUUID = activeCallKitUUID ?? activeCall?.callID
        if let call = activeCall {
            recordRecentlyEndedCallID(call.callID)
            if notifyPeer {
                let hangup = CallSignalPayload.makeHangup(callID: call.callID, reason: reason, sentAtMs: clockMs())
                try? dispatchSignal(hangup, to: call.peer)
            }
            let ckUUID = activeCallKitUUID ?? call.callID
            switch callKitAction {
            case .none:
                callKit.discardQueuedActions(for: ckUUID)
            case .requestLocalEnd:
                callKit.requestEndCall(callUUID: ckUUID)
            case .reportRemoteOrFailure:
                callKit.reportCallEnded(callUUID: ckUUID, reason: reason)
            }
        }
        clearStaleCallTracking(callID: endedCallID, callKitUUID: endedCallKitUUID)

        _ = stateMachine.apply(.end(reason))
        activeEngineCallID = nil
        activeCallKitUUID = nil
        activeAudioCallID = nil
        pendingGlareEndedCallIDs.removeAll()
        lastRemoteIceUfrag = nil
        engine.close()
        audioRouter.teardown()
        activeCall = nil
        pendingRemoteIce.removeAll()
        pendingLocalIceBeforeAnswer.removeAll()
        remoteOfferReady = false
        iceFailedRestartAttempts = 0
        lastRemoteHealthPacket = nil
        lastRemoteActivityMs = nil
        healthClassifier.reset()
        stateMachine.reset()
        if let endedCallID {
            _ = try? chat?.core?.journal.pruneCallSignals(forCallID: endedCallID)
        }
        PushKitBridge.shared.clearCallState(callID: endedCallID, provisionalUUID: endedCallKitUUID)
        chat?.stopEventsIfBackgroundedAndIdle()
        chat?.scheduleBackgroundSuspensionIfIdle()
    }

    private func clearStaleCallTracking(callID: UUID?, callKitUUID: UUID?) {
        let targets = Set([callID, callKitUUID].compactMap { $0 })
        guard !targets.isEmpty else { return }
        for uuid in targets {
            callKit.discardQueuedActions(for: uuid)
            pendingPushKitCalls.removeValue(forKey: uuid)
            orphanPendingCallKitAnswers.remove(uuid)
            orphanPendingCallKitEnds.remove(uuid)
            orphanPendingCallKitMutes.removeValue(forKey: uuid)
        }
        if let callID {
            let linked = pendingPushKitCalls.values
                .filter { $0.callID == callID }
                .map(\.provisionalUUID)
            for uuid in linked {
                pendingPushKitCalls.removeValue(forKey: uuid)
                orphanPendingCallKitAnswers.remove(uuid)
                orphanPendingCallKitEnds.remove(uuid)
                orphanPendingCallKitMutes.removeValue(forKey: uuid)
                callKit.discardQueuedActions(for: uuid)
            }
        }
    }

    func closeStaleEngineIfOwned(callID: UUID) {
        if activeEngineCallID == callID || activeCall == nil {
            engine.close()
            if activeEngineCallID == callID {
                activeEngineCallID = nil
            }
        }
    }

    private func resetSessionTracking(nowMs: Int64) {
        callStartMonoMs = nowMs
        stateMachine.reset()
        healthClassifier.reset()
        healthSeq = 0
        lastRemoteHealthSeq = 0
        lastRemoteHealthPacket = nil
        lastRemoteActivityMs = nil
        lastRemoteIceUfrag = nil
        pendingRemoteIce.removeAll()
        pendingLocalIceBeforeAnswer.removeAll()
        remoteOfferReady = false
        iceFailedRestartAttempts = 0
        turnFetchedAtMs = 0
        turnTtlSeconds = nil
        turnFromFallback = false
    }

    func updateCallSas(localSdp: String? = nil, remoteSdp: String? = nil) {
        guard var call = activeCall else { return }
        if let localSdp, let fp = SdpAudioPolicy.normalizedDtlsFingerprint(from: localSdp) {
            call.localDtlsFingerprint = fp
        }
        if let remoteSdp, let fp = SdpAudioPolicy.normalizedDtlsFingerprint(from: remoteSdp) {
            call.remoteDtlsFingerprint = fp
        }
        call.dtlsFingerprintPrefix = SdpAudioPolicy.resolveCallSasPrefix(
            localFingerprint: call.localDtlsFingerprint,
            remoteFingerprint: call.remoteDtlsFingerprint
        )
        activeCall = call
    }

    private func makeInitialCall(
        callID: UUID, peer: UUID, peerName: String, avatar: Data?,
        isOutgoing: Bool, state: CallSessionState, preRingWarm: Bool,
        localFingerprint: String? = nil, remoteFingerprint: String? = nil
    ) -> ActiveVoiceCall {
        ActiveVoiceCall(
            callID: callID, peer: peer, peerName: peerName, peerAvatarJPEG: avatar,
            isOutgoing: isOutgoing, state: state, isPreRingWarm: preRingWarm, connectedAtMs: nil,
            isMuted: false, isSpeakerOn: audioRouter.isSpeakerEnabled, audioRoute: audioRouter.currentRoute,
            healthState: .calm, tier1WeakSignal: false, showBackOnlineWhisper: false,
            missedSpeechSeconds: nil, canResumeLiveFromClips: false,
            localDtlsFingerprint: localFingerprint, remoteDtlsFingerprint: remoteFingerprint,
            dtlsFingerprintPrefix: SdpAudioPolicy.resolveCallSasPrefix(
                localFingerprint: localFingerprint, remoteFingerprint: remoteFingerprint
            ),
            instantClips: [], isRecordingClip: false, playingClipID: nil, clipPlaybackRate: 1.0,
            statusHint: nil
        )
    }
}
