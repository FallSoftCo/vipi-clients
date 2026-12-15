import Foundation
import VipiCore

/// Bidirectional `vipi-health` processing, eyes-free earcons, proactive ICE restart,
/// Instant Clips spotty-zone fallback (`0.75×` learner replay), and delegate wiring.
extension VoiceCallController {
    // MARK: - Instant Clips Fallback Mode & 0.75× Learner Replay

    func switchToInstantClips(notifyPeer: Bool = true) {
        guard let call = activeCall else { return }
        if stateMachine.apply(.enterInstantClips) {
            engine.setLocalAudioEnabled(false)
            activeCall?.state = .instantClips
            activeCall?.healthState = .calm
            activeCall?.statusHint = String(localized: "Instant Clips · Zero lost words")
            if notifyPeer {
                let signal = CallSignalPayload.makeInstantClipModeSwitch(callID: call.callID, sentAtMs: clockMs())
                try? dispatchSignal(signal, to: call.peer)
            }
        }
    }

    func resumeLiveCallFromClips() {
        guard let call = activeCall, call.state == .instantClips else { return }
        clipRecordingIntentActive = false
        clipRecordStartTask?.cancel()
        clipRecordStartTask = nil
        audioRouter.cancelInstantClipRecording()
        audioRouter.stopInstantClipPlayback()
        if stateMachine.apply(.resumeLiveAudio) {
            engine.setLocalAudioEnabled(!call.isMuted)
            engine.setRemotePlayoutEnabled(true)
            activeCall?.state = .connected
            activeCall?.isRecordingClip = false
            activeCall?.playingClipID = nil
            activeCall?.canResumeLiveFromClips = false
            activeCall?.statusHint = nil
            let now = clockMs()
            try? dispatchSignal(.makeResumeLive(callID: call.callID, sentAtMs: now), to: call.peer)
            triggerProactiveIceRestartIfNeeded(nowMs: now, packetLossPercent: 0, spottyTier1: false)
        }
    }

    func applyRemoteResumeLive() {
        guard let call = activeCall, call.state == .instantClips else { return }
        clipRecordingIntentActive = false
        clipRecordStartTask?.cancel()
        clipRecordStartTask = nil
        audioRouter.cancelInstantClipRecording()
        audioRouter.stopInstantClipPlayback()
        if stateMachine.apply(.resumeLiveAudio) {
            engine.setLocalAudioEnabled(!call.isMuted)
            engine.setRemotePlayoutEnabled(true)
            activeCall?.state = .connected
            activeCall?.isRecordingClip = false
            activeCall?.playingClipID = nil
            activeCall?.canResumeLiveFromClips = false
            activeCall?.statusHint = nil
        }
    }

    func startRecordingInstantClip() {
        guard activeCall?.state == .instantClips else { return }
        clipRecordingIntentActive = true
        clipRecordStartTask?.cancel()
        clipRecordStartTask = Task { @MainActor [weak self] in
            guard let self, self.clipRecordingIntentActive, self.activeCall?.state == .instantClips else { return }
            do {
                try await self.audioRouter.startInstantClipRecording()
                guard !Task.isCancelled, self.clipRecordingIntentActive, self.activeCall?.state == .instantClips else {
                    self.audioRouter.cancelInstantClipRecording()
                    self.activeCall?.isRecordingClip = false
                    return
                }
                self.activeCall?.isRecordingClip = true
            } catch {
                self.clipRecordingIntentActive = false
                self.lastError = ChatSession.explanation(error)
                self.activeCall?.isRecordingClip = false
            }
        }
    }

    func finishAndSendInstantClip() {
        clipRecordingIntentActive = false
        clipRecordStartTask?.cancel()
        clipRecordStartTask = nil
        guard activeCall?.state == .instantClips else {
            audioRouter.cancelInstantClipRecording()
            return
        }
        activeCall?.isRecordingClip = false
        guard let captured = audioRouter.stopInstantClipRecording() else { return }
        sendInstantClipData(captured.data, durationMs: captured.durationMs, mime: captured.mime)
    }

    func cancelRecordingInstantClip() {
        clipRecordingIntentActive = false
        clipRecordStartTask?.cancel()
        clipRecordStartTask = nil
        audioRouter.cancelInstantClipRecording()
        activeCall?.isRecordingClip = false
    }

    func sendInstantClipData(_ data: Data, durationMs: Int, mime: String = "audio/mp4") {
        guard let call = activeCall, !data.isEmpty, data.count <= CallAudioRouter.maxInstantClipBytes else { return }
        let clipID = UUID()
        let now = clockMs()
        let packet = InstantClipWirePacket(
            clipID: clipID.uuidString.lowercased(),
            durationMs: durationMs,
            mime: mime,
            audioBase64: data.base64EncodedString()
        )
        let sentOverDataChannel = engine.sendInstantClip(packet)
        if !sentOverDataChannel {
            let signal = CallSignalPayload.makeInstantClip(
                callID: call.callID,
                clipID: clipID,
                audioData: data,
                durationMs: durationMs,
                mime: mime,
                sentAtMs: now
            )
            try? dispatchSignal(signal, to: call.peer)
        }
        let item = InstantClipItem(
            id: clipID.uuidString.lowercased(),
            outgoing: true,
            durationMs: durationMs,
            mime: mime,
            audioData: data,
            createdAtMs: now
        )
        activeCall?.instantClips.append(item)
        if (activeCall?.instantClips.count ?? 0) > 24 {
            activeCall?.instantClips.removeFirst()
        }
    }

    func toggleClipPlaybackRate() {
        guard let current = activeCall?.clipPlaybackRate else { return }
        activeCall?.clipPlaybackRate = current < 0.9 ? 1.0 : 0.75
    }

    func playInstantClip(_ clip: InstantClipItem) {
        guard let call = activeCall else { return }
        if call.playingClipID == clip.id {
            audioRouter.stopInstantClipPlayback()
            activeCall?.playingClipID = nil
            return
        }
        activeCall?.playingClipID = clip.id
        let clipID = clip.id
        audioRouter.playInstantClip(data: clip.audioData, rate: call.clipPlaybackRate) { [weak self] in
            if self?.activeCall?.playingClipID == clipID {
                self?.activeCall?.playingClipID = nil
            }
        }
    }

    func receiveInstantClip(
        id: String,
        audioData: Data,
        durationMs: Int,
        mime: String,
        nowMs: Int64
    ) {
        guard let call = activeCall,
            call.state == .connected || call.state == .reconnecting || call.state == .instantClips
        else { return }
        if call.instantClips.contains(where: { $0.id == id }) { return }
        if call.state != .instantClips {
            _ = stateMachine.apply(.enterInstantClips)
            engine.setLocalAudioEnabled(false)
            activeCall?.state = .instantClips
        }
        let clip = InstantClipItem(
            id: id,
            outgoing: false,
            durationMs: durationMs,
            mime: mime,
            audioData: audioData,
            createdAtMs: nowMs
        )
        activeCall?.instantClips.append(clip)
        if (activeCall?.instantClips.count ?? 0) > 24 {
            activeCall?.instantClips.removeFirst()
        }
        playInstantClip(clip)
    }

    // MARK: - Bidirectional Health Tick

    func processHealthTick(stats: VoiceEngineStatsSnapshot, nowMs: Int64? = nil) {
        guard let call = activeCall,
            call.state == .connected || call.state == .reconnecting || call.state == .instantClips
        else { return }
        let now = nowMs ?? clockMs()
        if stats.receivedMediaNow {
            lastRemoteActivityMs = now
        }
        if stats.hasLocalAudioSourceStats {
            audioRouter.ingestMediaSourceTelemetry(
                audioLevel: stats.localAudioLevel,
                energyDelta: stats.localAudioEnergyDelta,
                durationDelta: stats.localAudioSamplesDurationDelta,
                isMuted: call.isMuted,
                nowMs: now
            )
        }

        healthSeq &+= 1
        var flags: VipiHealthPacket.Flags = []
        if audioRouter.localVad { flags.insert(.localVad) }
        if call.isMuted { flags.insert(.localMuted) }
        if audioRouter.currentRoute.isBluetooth { flags.insert(.btRoute) }
        if audioRouter.zeroPcmFault { flags.insert(.zeroPcmFault) }

        let outbound = VipiHealthPacket(
            flags: flags,
            seq: healthSeq,
            echoSeq: lastRemoteHealthSeq,
            rxAudioPkts500ms: stats.rxAudioPkts500ms,
            rxLossPermille: stats.rxLossPermille,
            concealedMs500ms: stats.concealedMs500ms,
            rttMs: stats.rttMs,
            sentMonoMs: UInt32(truncatingIfNeeded: max(0, now - callStartMonoMs))
        )
        engine.sendHealthPacket(outbound)

        let sample = CallHealthSample(
            nowMs: now,
            localVad: audioRouter.localVad,
            localMuted: call.isMuted,
            btRoute: audioRouter.currentRoute.isBluetooth,
            zeroPcmFault: audioRouter.zeroPcmFault,
            networkPathTransitioning: audioRouter.isNetworkTransitioning,
            lastRemoteMediaOrHealthMs: lastRemoteActivityMs,
            localConcealedMs500ms: stats.concealedMs500ms,
            localRxLossPermille: stats.rxLossPermille,
            localRttMs: stats.rttMs,
            remotePacket: lastRemoteHealthPacket
        )

        let decision = healthClassifier.evaluate(sample)
        lastHealthDecision = decision
        applyHealthDecision(decision, nowMs: now, lossPercent: sample.localRxLossPercent)
    }

    func applyHealthDecision(_ decision: CallHealthDecision, nowMs: Int64, lossPercent: Double) {
        guard let call = activeCall else { return }
        engine.setDynamicRedPolicy(enableRed: decision.shouldEnableRed, spottyTier1: decision.tier1WeakSignal)

        if decision.earcon != .none {
            audioRouter.playEarcon(decision.earcon)
        }
        if decision.shouldRestartIce {
            triggerProactiveIceRestartIfNeeded(
                nowMs: nowMs,
                packetLossPercent: lossPercent,
                spottyTier1: decision.tier1WeakSignal
            )
        }
        if call.state == .instantClips {
            activeCall?.canResumeLiveFromClips = decision.canResumeLiveFromClips
            return
        }

        activeCall?.tier1WeakSignal = decision.tier1WeakSignal
        activeCall?.healthState = decision.state

        if decision.state == .handoffReconnecting, call.state == .connected {
            _ = stateMachine.apply(.networkHandoffStarted)
            activeCall?.state = stateMachine.state
        } else if decision.state == .recovered {
            if call.state == .reconnecting {
                _ = stateMachine.apply(.mediaReconnected)
                activeCall?.state = stateMachine.state
            }
            activeCall?.showBackOnlineWhisper = true
            activeCall?.missedSpeechSeconds = decision.missedSpeechSeconds
            backOnlineDismissTask?.cancel()
            backOnlineDismissTask = Task { @MainActor [weak self] in
                try? await Task.sleep(for: .milliseconds(3_200))
                guard !Task.isCancelled else { return }
                self?.activeCall?.showBackOnlineWhisper = false
                self?.activeCall?.missedSpeechSeconds = nil
                if self?.activeCall?.healthState == .recovered {
                    self?.activeCall?.healthState = .calm
                }
            }
        }
    }

    func triggerProactiveIceRestartIfNeeded(
        nowMs: Int64,
        packetLossPercent: Double,
        spottyTier1: Bool
    ) {
        guard let call = activeCall,
            call.state == .connected || call.state == .reconnecting || call.state == .instantClips,
            nowMs - lastIceRestartMs >= 4_000
        else { return }
        lastIceRestartMs = nowMs
        Task { @MainActor [weak self] in
            guard let self, self.activeCall?.callID == call.callID else { return }
            if let restartSdp = try? await self.engine.triggerIceRestart(
                packetLossPercent: packetLossPercent,
                spottyTier1: spottyTier1
            ) {
                guard self.activeCall?.callID == call.callID else { return }
                try? self.dispatchSignal(
                    .makeIceRestart(callID: call.callID, sdp: restartSdp, sentAtMs: self.clockMs()),
                    to: call.peer
                )
            }
        }
    }

    // MARK: - Delegate Wiring

    func wireDelegates() {
        engine.onLocalIceCandidate = { [weak self] candidate in
            guard let self, let call = self.activeCall else { return }
            let signal = CallSignalPayload.makeIce(callID: call.callID, candidate: candidate, sentAtMs: self.clockMs())
            try? self.dispatchSignal(signal, to: call.peer)
        }
        engine.onConnectionStateChanged = { [weak self] connectionState in
            self?.handleEngineConnectionState(connectionState)
        }
        engine.onRemoteHealthPacket = { [weak self] packet in
            guard let self else { return }
            self.lastRemoteHealthPacket = packet
            self.lastRemoteHealthSeq = packet.seq
            self.lastRemoteActivityMs = self.clockMs()
        }
        engine.onLocalStatsSample = { [weak self] stats in
            self?.processHealthTick(stats: stats)
        }
        engine.onRemoteInstantClip = { [weak self] packet in
            guard let self, let data = packet.decodedData else { return }
            self.receiveInstantClip(
                id: packet.clipID,
                audioData: data,
                durationMs: packet.durationMs,
                mime: packet.mime,
                nowMs: self.clockMs()
            )
        }

        callKit.onAnswerCall = { [weak self] callUUID in
            guard let self, self.activeCall?.callID == callUUID else { return }
            Task { @MainActor [weak self] in
                await self?.answerIncomingCallAsync()
            }
        }
        callKit.onEndCall = { [weak self] callUUID in
            guard let self, self.activeCall?.callID == callUUID else { return }
            if self.activeCall?.state == .incomingRinging {
                self.declineIncomingCall(fromCallKit: true)
            } else {
                self.endActiveCall(reason: .completed, fromCallKit: true)
            }
        }
        callKit.onSetMuted = { [weak self] callUUID, muted in
            guard let self, self.activeCall?.callID == callUUID else { return }
            self.setMuted(muted)
        }
        callKit.onProviderDidReset = { [weak self] in
            guard let self, self.activeCall != nil else { return }
            self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .none)
        }
        callKit.onAudioSessionActivated = { [weak self] session in
            guard let self else { return }
            self.audioRouter.audioSessionActivatedByCallKit(session)
            self.engine.audioSessionDidActivate(session)
        }
        callKit.onAudioSessionDeactivated = { [weak self] session in
            guard let self else { return }
            self.engine.audioSessionDidDeactivate(session)
            self.audioRouter.audioSessionDeactivatedByCallKit(session)
        }

        audioRouter.onRouteChanged = { [weak self] route in
            guard let self, self.activeCall != nil else { return }
            self.activeCall?.audioRoute = route
            self.activeCall?.isSpeakerOn = self.audioRouter.isSpeakerEnabled
        }
        audioRouter.onNetworkPathTransition = { [weak self] transitioning, _ in
            guard let self, let call = self.activeCall, call.state == .connected || call.state == .reconnecting else {
                return
            }
            if transitioning {
                _ = self.stateMachine.apply(.networkHandoffStarted)
                self.activeCall?.state = self.stateMachine.state
                self.activeCall?.healthState = .handoffReconnecting
                self.audioRouter.playEarcon(.linkPaused)
                self.triggerProactiveIceRestartIfNeeded(
                    nowMs: self.clockMs(), packetLossPercent: 5.0, spottyTier1: false
                )
            }
        }
    }

    func handleEngineConnectionState(_ connectionState: VoiceEngineConnectionState) {
        guard let call = activeCall else { return }
        switch connectionState {
        case .connected:
            let wasConnected = call.connectedAtMs != nil
            if call.state == .reconnecting {
                _ = stateMachine.apply(.mediaReconnected)
            } else if call.state != .instantClips {
                _ = stateMachine.apply(.mediaConnected)
            }
            activeCall?.state = stateMachine.state
            lastRemoteActivityMs = clockMs()
            if !wasConnected { handleCallFirstConnected(call) }

        case .disconnected:
            if call.state == .connected {
                _ = stateMachine.apply(.networkHandoffStarted)
                activeCall?.state = stateMachine.state
                activeCall?.healthState = .handoffReconnecting
                triggerProactiveIceRestartIfNeeded(nowMs: clockMs(), packetLossPercent: 5.0, spottyTier1: false)
            }

        case .failed:
            if call.state != .instantClips {
                teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
            }

        case .connecting, .closed:
            break
        }
    }
}
