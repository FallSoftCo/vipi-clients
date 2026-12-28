import AVFoundation
import Foundation
import VipiCore

/// Bidirectional `vipi-health` processing, eyes-free earcons, proactive ICE restart,
/// Instant Clips spotty-zone fallback (`0.75×` learner replay), and delegate wiring.
extension VoiceCallController {
    // MARK: - Instant Clips Fallback Mode & 0.75× Learner Replay

    func switchToInstantClips(notifyPeer: Bool = true) {
        guard let call = activeCall else { return }
        if stateMachine.apply(.enterInstantClips) {
            connectingTimeoutTask?.cancel()
            connectingTimeoutTask = nil
            reconnectingTimeoutTask?.cancel()
            reconnectingTimeoutTask = nil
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
            audioRouter.reconfigureForLiveCallAfterClips()
            engine.setLocalAudioEnabled(!call.isMuted)
            engine.setRemotePlayoutEnabled(true)
            activeCall?.state = .connected
            activeCall?.audioRoute = audioRouter.currentRoute
            activeCall?.isSpeakerOn = audioRouter.isSpeakerEnabled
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
            audioRouter.reconfigureForLiveCallAfterClips()
            engine.setLocalAudioEnabled(!call.isMuted)
            engine.setRemotePlayoutEnabled(true)
            activeCall?.state = .connected
            activeCall?.audioRoute = audioRouter.currentRoute
            activeCall?.isSpeakerOn = audioRouter.isSpeakerEnabled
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
                self.lastErrorIsFromClip = true
                self.lastErrorIsMicDenied = (error as? ServiceFailure)?.code == "microphone_permission_denied"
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
            connectingTimeoutTask?.cancel()
            connectingTimeoutTask = nil
            reconnectingTimeoutTask?.cancel()
            reconnectingTimeoutTask = nil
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
        // Pause health classification while audio session is interrupted or deactivated by CallKit
        // so Siri/alarms/media resets never trigger false MIC_ROUTE_FAULT or ICE restarts.
        guard audioRouter.isAudioSessionActiveForHealth else { return }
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

        if decision.state == .handoffReconnecting {
            if call.state == .connected {
                _ = stateMachine.apply(.networkHandoffStarted)
                activeCall?.state = stateMachine.state
            }
            if activeCall?.state == .reconnecting {
                let remoteSilenceMs = lastRemoteActivityMs.map { max(0, nowMs - $0) }
                if CallHealthClassifier.isDeadPeerTimeoutReached(remoteSilenceMs: remoteSilenceMs) {
                    teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
                    return
                }
                scheduleReconnectingDeadPeerTimeout(for: call.callID)
            }
        } else if decision.state == .recovered {
            reconnectingTimeoutTask?.cancel()
            reconnectingTimeoutTask = nil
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

    static func hasValidAudioOfferSdp(_ sdp: String) -> Bool {
        SdpAudioPolicy.hasValidDtlsFingerprint(in: sdp) && sdp.contains("m=audio")
    }

    func recordTurnFetch(_ result: TurnCredentialsResult, nowMs: Int64) {
        turnFetchedAtMs = nowMs
        turnTtlSeconds = result.ttlSeconds
        turnFromFallback = result.fromFallback
    }

    func needsTurnRefresh(nowMs: Int64) -> Bool {
        if turnFromFallback { return true }
        guard let ttl = turnTtlSeconds, ttl > 0 else { return false }
        let refreshMarginSec = max(30, ttl / 4)
        let refreshThresholdMs = Int64(max(15, ttl - refreshMarginSec)) * 1_000
        return (nowMs - turnFetchedAtMs) >= refreshThresholdMs
    }

    func scheduleRingTimeout(for callID: UUID, isOutgoing: Bool) {
        ringTimeoutTask?.cancel()
        let timeout = ringTimeoutDuration
        ringTimeoutTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: timeout)
            guard !Task.isCancelled, let self, let call = self.activeCall, call.callID == callID,
                call.state == .outgoingDialing || call.state == .incomingRinging
            else { return }
            if isOutgoing {
                self.missedCallFollowUpPeer = call.peer
            }
            self.teardownCall(
                reason: .missed,
                notifyPeer: isOutgoing,
                callKitAction: .reportRemoteOrFailure
            )
        }
    }

    func scheduleConnectingTimeout(for callID: UUID) {
        connectingTimeoutTask?.cancel()
        let timeout = connectingTimeoutDuration
        connectingTimeoutTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: timeout)
            guard !Task.isCancelled, let self, let call = self.activeCall, call.callID == callID,
                call.state == .connecting
            else { return }
            self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
        }
    }

    func scheduleReconnectingDeadPeerTimeout(for callID: UUID) {
        guard reconnectingTimeoutTask == nil else { return }
        let timeout = reconnectingDeadPeerTimeoutDuration
        reconnectingTimeoutTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: timeout)
            guard !Task.isCancelled, let self, let call = self.activeCall, call.callID == callID,
                call.state == .reconnecting
            else { return }
            self.reconnectingTimeoutTask = nil
            self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
        }
    }

    func handleIncomingCallKitReportError(_ error: Error, callID: UUID, shouldAutoAnswer: Bool) {
        let canFallbackInApp = (chat?.isInBackground == false)
        _ = error
        if canFallbackInApp {
            callKitReportFailed = true
            activeCallKitUUID = nil
            if shouldAutoAnswer {
                Task { @MainActor [weak self] in
                    await self?.answerIncomingCallAsync(activateAudioDirectlyOnFallback: true)
                }
            } else {
                startFallbackIncomingRingCue(for: callID)
            }
            return
        }
        teardownCall(reason: .failed, notifyPeer: true, callKitAction: .none)
    }

    // MARK: - Sanctuary VIP Gating & Live Audio Levels

    func isIncomingRingSilencedBySanctuary(
        peer: UUID,
        nowMs: Int64,
        gate: AloneTimeSanctuaryGate = AloneTimeLocalStore.currentSanctuaryGate()
    ) -> Bool {
        !gate.allowsIncomingRing(from: peer.uuidString.lowercased(), nowMs: nowMs)
    }

    func handleSanctuarySilencedOffer(
        callID: UUID, peer: UUID, nowMs: Int64, autoAnswer: Bool
    ) -> Bool {
        guard !autoAnswer, isIncomingRingSilencedBySanctuary(peer: peer, nowMs: nowMs) else {
            return false
        }
        let adoptedPending = claimPendingPushKitCall(for: callID)
        if let adoptedPending {
            callKit.reportCallEnded(callUUID: adoptedPending.provisionalUUID, reason: .missed)
        }
        preOfferIceBuffer.removeValue(forKey: CallTombstoneKey(peer: peer, callID: callID))
        recordCallTombstone(peer: peer, callID: callID)
        clearStaleCallTracking(callID: callID, callKitUUID: adoptedPending?.provisionalUUID)
        PushKitBridge.shared.clearCallState(callID: callID, provisionalUUID: adoptedPending?.provisionalUUID)
        isRingSilencedBySanctuary = false
        return true
    }

    func updateSmoothedAudioLevels(local: Double, remote: Double) {
        guard let call = activeCall, call.state == .connected || call.state == .reconnecting else {
            localAudioLevel = 0
            remoteAudioLevel = 0
            return
        }
        let targetRemote = min(1.0, max(0.0, remote))
        if call.isMuted {
            localAudioLevel = 0
        } else {
            let targetLocal = min(1.0, max(0.0, local))
            localAudioLevel = localAudioLevel * 0.35 + targetLocal * 0.65
        }
        remoteAudioLevel = remoteAudioLevel * 0.35 + targetRemote * 0.65
    }

    func startFallbackIncomingRingCue(for callID: UUID) {
        stopFallbackIncomingRingCue()
        guard !isRingSilencedBySanctuary else { return }
        fallbackRingCueTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                guard let self,
                    self.callKitReportFailed,
                    !self.isRingSilencedBySanctuary,
                    let call = self.activeCall,
                    call.callID == callID,
                    call.state == .incomingRinging
                else { return }
                self.audioRouter.playFallbackRingCue()
                try? await Task.sleep(for: .seconds(2))
            }
        }
    }

    func stopFallbackIncomingRingCue() {
        fallbackRingCueTask?.cancel()
        fallbackRingCueTask = nil
    }

    func clearStaleCallTracking(callID: UUID?, callKitUUID: UUID?) {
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

    func handleIncomingIceRestart(_ signal: CallSignalPayload, callID: UUID, from peer: UUID, nowMs: Int64) {
        guard activeCall?.callID == callID, activeCall?.peer == peer,
            let state = activeCall?.state,
            state == .connecting || state == .connected || state == .reconnecting || state == .instantClips,
            let sdp = signal.sdp
        else { return }
        let isPolite: Bool
        if let localUserID = chat?.profile?.id ?? chat?.vault?.account {
            isPolite = CallSessionStateMachine.isPolitePeer(localUserID: localUserID, peerUserID: peer)
        } else {
            isPolite = true
        }
        if engine.hasLocalOfferPending && !isPolite {
            return
        }
        lastRemoteActivityMs = nowMs
        let incomingUfrag = SdpAudioPolicy.extractIceUfrag(from: sdp)
        let iceUfragChanged: Bool
        if let incomingUfrag, let previousUfrag = lastRemoteIceUfrag {
            iceUfragChanged = incomingUfrag != previousUfrag
        } else {
            iceUfragChanged = false
        }
        if let incomingUfrag {
            lastRemoteIceUfrag = incomingUfrag
        }
        if state != .instantClips && iceUfragChanged {
            _ = stateMachine.apply(.networkHandoffStarted)
            activeCall?.state = stateMachine.state
            scheduleReconnectingDeadPeerTimeout(for: callID)
        }
        Task { @MainActor [weak self] in
            guard let self, self.activeCall?.callID == callID else { return }
            do {
                guard
                    let answerSdp = try await self.engine.applyRemoteOfferAndCreateAnswer(
                        sdp: sdp, polite: isPolite)
                else { return }
                guard self.activeCall?.callID == callID else { return }
                self.updateCallSas(localSdp: answerSdp, remoteSdp: sdp)
                await self.flushPendingRemoteIce()
                guard self.activeCall?.callID == callID else { return }
                try self.dispatchSignal(
                    .makeAnswer(callID: callID, sdp: answerSdp, sentAtMs: self.clockMs()), to: peer
                )
            } catch {
                guard self.activeCall?.callID == callID else { return }
                self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
            }
        }
    }

    func handleCallFirstConnected(_ call: ActiveVoiceCall) {
        ringTimeoutTask?.cancel()
        ringTimeoutTask = nil
        connectingTimeoutTask?.cancel()
        connectingTimeoutTask = nil
        reconnectingTimeoutTask?.cancel()
        reconnectingTimeoutTask = nil
        iceFailedRestartAttempts = 0
        let now = clockMs()
        activeCall?.connectedAtMs = now
        activeCall?.statusHint = nil
        if call.isOutgoing { callKit.reportOutgoingCallConnected(callUUID: currentCallKitUUID ?? call.callID) }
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

    func flushPendingLocalIceBeforeAnswer(callID: UUID, peer: UUID) {
        let queued = pendingLocalIceBeforeAnswer
        pendingLocalIceBeforeAnswer.removeAll()
        for candidate in queued {
            let signal = CallSignalPayload.makeIce(callID: callID, candidate: candidate, sentAtMs: clockMs())
            try? dispatchSignal(signal, to: peer)
        }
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

    func triggerProactiveIceRestartIfNeeded(
        nowMs: Int64,
        packetLossPercent: Double,
        spottyTier1: Bool,
        forceTurnRefresh: Bool = false
    ) {
        guard let call = activeCall,
            call.state == .connected || call.state == .reconnecting || call.state == .instantClips,
            forceTurnRefresh || nowMs - lastIceRestartMs >= 4_000
        else { return }
        lastIceRestartMs = nowMs
        let shouldRefreshTurn = forceTurnRefresh || needsTurnRefresh(nowMs: nowMs)
        Task { @MainActor [weak self] in
            guard let self, self.activeCall?.callID == call.callID else { return }
            if shouldRefreshTurn, let chat = self.chat, let device = chat.core?.device {
                let fresh = await chat.api.fetchTurnCredentialsResult(device: device)
                guard self.activeCall?.callID == call.callID else { return }
                self.recordTurnFetch(fresh, nowMs: self.clockMs())
                self.engine.updateIceServers(fresh.iceServers, forceRelay: false)
            }
            if let restartSdp = try? await self.engine.triggerIceRestart(
                packetLossPercent: packetLossPercent,
                spottyTier1: spottyTier1
            ) {
                guard self.activeCall?.callID == call.callID else { return }
                self.updateCallSas(localSdp: restartSdp)
                try? self.dispatchSignal(
                    .makeIceRestart(callID: call.callID, sdp: restartSdp, sentAtMs: self.clockMs()),
                    to: call.peer
                )
            }
        }
    }

    // MARK: - Delegate Wiring

    func wireDelegates() {
        wireEngineDelegates()
        wireCallKitDelegates()
        wireAudioRouterDelegates()
    }

    private func wireEngineDelegates() {
        engine.onLocalIceCandidate = { [weak self] candidate in
            guard let self, let call = self.activeCall else { return }
            // Never leak callee local ICE candidates before the user answers.
            guard call.state != .incomingRinging else {
                self.pendingLocalIceBeforeAnswer.append(candidate)
                return
            }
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
        if let webrtc = engine as? WebRtcVoiceEngine {
            webrtc.onAudioLevelsSample = { [weak self] local, remote in
                self?.updateSmoothedAudioLevels(local: local, remote: remote)
            }
        }
    }

    private func wireCallKitDelegates() {
        callKit.bindDelegateOwner(self)
        callKit.onAnswerCall = { [weak self] callUUID in
            guard let self else { return }
            if self.matchesActiveCallKitUUID(callUUID) {
                Task { @MainActor [weak self] in
                    await self?.answerIncomingCallAsync()
                }
            } else if var staged = self.pendingPushKitCalls[callUUID] {
                staged.pendingAnswer = true
                self.pendingPushKitCalls[callUUID] = staged
            } else {
                self.orphanPendingCallKitAnswers.insert(callUUID)
            }
        }
        callKit.onEndCall = { [weak self] callUUID in
            guard let self else { return }
            if self.matchesActiveCallKitUUID(callUUID) {
                if self.activeCall?.state == .incomingRinging {
                    self.declineIncomingCall(fromCallKit: true)
                } else {
                    self.endActiveCall(reason: .completed, fromCallKit: true)
                }
            } else if var staged = self.pendingPushKitCalls[callUUID] {
                staged.pendingEnd = true
                self.pendingPushKitCalls[callUUID] = staged
            } else {
                self.orphanPendingCallKitEnds.insert(callUUID)
            }
        }
        callKit.onSetMuted = { [weak self] callUUID, muted in
            guard let self else { return }
            if self.matchesActiveCallKitUUID(callUUID) {
                self.setMuted(muted)
            } else if var staged = self.pendingPushKitCalls[callUUID] {
                staged.pendingMuted = muted
                self.pendingPushKitCalls[callUUID] = staged
            } else {
                self.orphanPendingCallKitMutes[callUUID] = muted
            }
        }
        callKit.onProviderDidReset = { [weak self] in
            guard let self else { return }
            self.pendingPushKitCalls.removeAll()
            self.orphanPendingCallKitAnswers.removeAll()
            self.orphanPendingCallKitEnds.removeAll()
            self.orphanPendingCallKitMutes.removeAll()
            self.preOfferIceBuffer.removeAll()
            guard self.activeCall != nil else { return }
            self.teardownCall(reason: .failed, notifyPeer: true, callKitAction: .none)
        }
        callKit.onAudioSessionActivated = { [weak self] session in
            guard let self else { return }
            self.activeAudioCallID = self.currentCallKitUUID
            if let current = self.currentCallKitUUID {
                self.pendingGlareEndedCallIDs.remove(current)
            }
            self.audioRouter.audioSessionActivatedByCallKit(session)
            self.engine.audioSessionDidActivate(session)
        }
        callKit.onAudioSessionDeactivated = { [weak self] session in
            guard let self else { return }
            if let current = self.currentCallKitUUID {
                if let owner = self.activeAudioCallID, owner != current {
                    self.pendingGlareEndedCallIDs.remove(owner)
                    self.activeAudioCallID = nil
                    return
                }
                if !self.pendingGlareEndedCallIDs.isEmpty {
                    self.pendingGlareEndedCallIDs.removeAll()
                    return
                }
            }
            self.activeAudioCallID = nil
            self.engine.audioSessionDidDeactivate(session)
            self.audioRouter.audioSessionDeactivatedByCallKit(session)
        }
    }

    func unbindCallKitDelegates() {
        callKit.unbindDelegateOwner(self, clearPendingSessionState: activeCall == nil)
    }

    private func wireAudioRouterDelegates() {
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
                self.scheduleReconnectingDeadPeerTimeout(for: call.callID)
                self.audioRouter.playEarcon(.linkPaused)
                self.triggerProactiveIceRestartIfNeeded(
                    nowMs: self.clockMs(), packetLossPercent: 5.0, spottyTier1: false
                )
            }
        }
        audioRouter.onAudioInterruptionEnded = { [weak self] shouldResume in
            guard let self, shouldResume, self.audioRouter.isAudioSessionActiveForHealth,
                let call = self.activeCall,
                call.state == .connected || call.state == .reconnecting || call.state == .connecting
            else { return }
            self.engine.audioSessionDidActivate(AVAudioSession.sharedInstance())
            if self.stateMachine.microphoneEnabled {
                self.engine.setLocalAudioEnabled(!call.isMuted)
            }
            self.engine.setRemotePlayoutEnabled(true)
        }
    }

    func handleEngineConnectionState(_ connectionState: VoiceEngineConnectionState) {
        guard let call = activeCall else { return }
        switch connectionState {
        case .connected:
            connectingTimeoutTask?.cancel()
            connectingTimeoutTask = nil
            reconnectingTimeoutTask?.cancel()
            reconnectingTimeoutTask = nil
            let wasConnected = call.connectedAtMs != nil
            if call.state == .reconnecting {
                _ = stateMachine.apply(.mediaReconnected)
            } else if call.state != .instantClips {
                _ = stateMachine.apply(.mediaConnected)
            }
            activeCall?.state = stateMachine.state
            lastRemoteActivityMs = clockMs()
            iceFailedRestartAttempts = 0
            if !wasConnected { handleCallFirstConnected(call) }

        case .disconnected:
            if call.state == .connected {
                _ = stateMachine.apply(.networkHandoffStarted)
                activeCall?.state = stateMachine.state
                activeCall?.healthState = .handoffReconnecting
                scheduleReconnectingDeadPeerTimeout(for: call.callID)
                triggerProactiveIceRestartIfNeeded(nowMs: clockMs(), packetLossPercent: 5.0, spottyTier1: false)
            }

        case .failed:
            if call.state != .instantClips {
                if (call.state == .connected || call.state == .reconnecting), iceFailedRestartAttempts < 2 {
                    iceFailedRestartAttempts += 1
                    _ = stateMachine.apply(.networkHandoffStarted)
                    activeCall?.state = stateMachine.state
                    activeCall?.healthState = .handoffReconnecting
                    triggerProactiveIceRestartIfNeeded(
                        nowMs: clockMs(), packetLossPercent: 10.0, spottyTier1: true, forceTurnRefresh: true
                    )
                } else {
                    teardownCall(reason: .failed, notifyPeer: true, callKitAction: .reportRemoteOrFailure)
                }
            }

        case .connecting, .closed:
            break
        }
    }
}
