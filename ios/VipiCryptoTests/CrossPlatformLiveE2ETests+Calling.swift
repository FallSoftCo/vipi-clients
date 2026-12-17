import AVFoundation
import Foundation
import PushKit
import VipiCore
import XCTest
@testable import Vipi

extension CrossPlatformLiveE2ETests {
    private func statsToDictionary(_ stats: WebRtcCallStatsReport) -> [String: Any] {
        var out: [String: Any] = [
            "outbound_audio_packets_sent": stats.outboundAudioPacketsSent,
            "outbound_audio_bytes_sent": stats.outboundAudioBytesSent,
            "inbound_audio_packets_received": stats.inboundAudioPacketsReceived,
            "inbound_audio_bytes_received": stats.inboundAudioBytesReceived,
            "candidate_pair_state": stats.candidatePairState,
            "local_candidate_type": stats.localCandidateType,
            "remote_candidate_type": stats.remoteCandidateType,
            "dtls_state": stats.dtlsState
        ]
        if let rtt = stats.currentRoundTripTimeMs {
            out["current_round_trip_time_ms"] = rtt
        }
        return out
    }

    private func assertRealMediaStats(
        _ label: String, stats: WebRtcCallStatsReport, requireRelay: Bool
    ) {
        XCTAssertGreaterThan(
            stats.outboundAudioPacketsSent, 0,
            "\(label): outbound-rtp audio packetsSent must be > 0")
        XCTAssertGreaterThan(
            stats.outboundAudioBytesSent, 0,
            "\(label): outbound-rtp audio bytesSent must be > 0")
        XCTAssertGreaterThan(
            stats.inboundAudioPacketsReceived, 0,
            "\(label): inbound-rtp audio packetsReceived must be > 0")
        XCTAssertGreaterThan(
            stats.inboundAudioBytesReceived, 0,
            "\(label): inbound-rtp audio bytesReceived must be > 0")
        XCTAssertEqual(
            stats.candidatePairState, "succeeded",
            "\(label): nominated candidate-pair must succeed")
        XCTAssertNotNil(
            stats.currentRoundTripTimeMs,
            "\(label): real currentRoundTripTime must be measured")
        XCTAssertGreaterThanOrEqual(stats.currentRoundTripTimeMs ?? -1.0, 0.0)
        XCTAssertEqual(stats.dtlsState, "connected", "\(label): real DTLS transport must be connected")
        if requireRelay {
            XCTAssertTrue(
                stats.localCandidateType == "relay" || stats.remoteCandidateType == "relay",
                "\(label): relay-only call must use relay candidate (local=\(stats.localCandidateType), remote=\(stats.remoteCandidateType))"
            )
        }
    }

    private func captureAudioSessionSnapshot() -> [String: Any] {
        let session = AVAudioSession.sharedInstance()
        let opts = session.categoryOptions
        return [
            "category": session.category.rawValue,
            "mode": session.mode.rawValue,
            "has_allow_bluetooth_hfp": opts.contains(.allowBluetoothHFP),
            "has_allow_bluetooth_a2dp": opts.contains(.allowBluetoothA2DP),
            "is_play_and_record": session.category == .playAndRecord,
            "is_voice_chat": session.mode == .voiceChat
        ]
    }

    private func unbindSharedCallKitHandlers() {
        let shared = CallKitBridge.shared
        shared.onStartOutgoing = nil
        shared.onAnswerCall = nil
        shared.onEndCall = nil
        shared.onSetMuted = nil
        shared.onProviderDidReset = nil
        shared.onAudioSessionActivated = nil
        shared.onAudioSessionDeactivated = nil
    }

    func runScenario5LiveCalling(
        chat: ChatSession, api: ServiceClient, vault: MessageVault, device: DeviceCredential,
        me: UUID, pixelID: UUID, ids: SharedIDs
    ) async throws -> [String: Any] {
        _ = me
        log("Scenario 5: Starting real PushKitBridge.shared.start() and fetching real TURN credentials")
        PushKitBridge.shared.start()

        let recordPermRaw: String
        switch AVAudioApplication.shared.recordPermission {
        case .granted: recordPermRaw = "granted"
        case .denied: recordPermRaw = "denied"
        case .undetermined: recordPermRaw = "undetermined"
        @unknown default: recordPermRaw = "unknown"
        }
        log("Scenario 5: Physical iPhone SE AVAudioApplication.recordPermission = \(recordPermRaw)")
        XCTAssertNotEqual(
            AVAudioApplication.shared.recordPermission, .denied,
            "Microphone permission is denied on physical iPhone SE; enable Microphone for Vipi")

        let turnResp: TurnCredentialsResponse = try await api.request(
            "POST", "/v1/calls/turn-credentials", body: Data("{}".utf8), device: device)
        XCTAssertFalse(turnResp.iceServers.isEmpty, "TURN response must include ice_servers")
        XCTAssertTrue(
            turnResp.iceServers.contains { $0.username != nil && $0.credential != nil },
            "TURN response must contain Coturn HMAC-SHA1 username & credential")
        XCTAssertTrue(
            turnResp.iceServers.contains { srv in
                srv.urls.contains { $0.hasPrefix("turn:") && !$0.contains("127.0.0.1") }
            },
            "TURN response must point to real reachable Coturn (not 127.0.0.1)")
        XCTAssertGreaterThanOrEqual(turnResp.ttlSeconds ?? 0, 60)

        XCTAssertNotNil(
            CallMeStore.activePing(in: vault, peer: pixelID),
            "Active call_me must remain until WebRTC call connects")

        defer {
            chat.voiceCalls?.close()
            chat.voiceCalls = nil
            unbindSharedCallKitHandlers()
        }

        // Phase 5A: Wait for Pixel 6's pre-answer cancel (OFFER + HANGUP with urgency="call_cancel")
        let phase5a = try await runPhase5ACancelReceiver(chat: chat, pixelID: pixelID)

        // Phase 5B: Live Normal Call (Pixel 6 -> iPhone SE) using REAL CallKitBridge.shared + REAL CallAudioRouter
        let phase5b = try await runPhase5BNormalReceiver(
            chat: chat, vault: vault, pixelID: pixelID, ids: ids)

        // Phase 5C: Live Relay-Only TURN Call (iPhone SE -> Pixel 6, forceRelay = true) + iOS B-P0-1 Mute-During-TURN!
        let phase5c = try await runPhase5CRelayCaller(chat: chat, pixelID: pixelID)

        // Collect honest PushKit .voIP token result from real Apple PKPushRegistry on physical iPhone SE!
        let pushKitProof = await collectPushKitProof(chat: chat)

        var result: [String: Any] = [
            "call_id": ids.call_id,
            "turn_ttl_seconds": turnResp.ttlSeconds ?? 0,
            "turn_server_count": turnResp.iceServers.count,
            "record_permission": recordPermRaw,
            "phase5a_cancel": phase5a,
            "phase5c_relay": phase5c,
            "pushkit": pushKitProof
        ]
        for (k, v) in phase5b {
            result[k] = v
        }
        return result
    }

    private func runPhase5ACancelReceiver(
        chat: ChatSession, pixelID: UUID
    ) async throws -> [String: Any] {
        log("Scenario 5A: Waiting 4.5s for Pixel 6 pre-answer OFFER + call_cancel HANGUP + PG16 push capture")
        try await Task.sleep(for: .milliseconds(4_500))

        let realEngine = WebRtcVoiceEngine()
        let observingEngine = ObservingRealWebRtcEngine(real: realEngine)
        let audioRouter = CallAudioRouter()
        let controller = VoiceCallController(
            chat: chat,
            engine: observingEngine,
            callKit: CallKitBridge.shared,
            audioRouter: audioRouter,
            autoSync: true
        )
        chat.voiceCalls = controller
        defer {
            controller.close()
            chat.voiceCalls = nil
            unbindSharedCallKitHandlers()
        }

        var doneMarker: ChatItem?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400, label: "s5a_cancel_done") {
            await chat.synchronize()
            doneMarker = try chat.messages(pixelID).first {
                !$0.outgoing && $0.text.hasPrefix("E2E_S5A_CANCEL_DONE:")
            }
            return doneMarker != nil
        }
        let markerText = try XCTUnwrap(doneMarker).text
        let parts = markerText.dropFirst("E2E_S5A_CANCEL_DONE:".count).split(separator: ":").map(String.init)
        XCTAssertEqual(parts.count, 3, "Unexpected S5A marker: \(markerText)")
        let cancelCallID = parts[0]

        XCTAssertNil(
            controller.activeCall,
            "Pre-answer call_cancel must prevent ghost ringing on iPhone SE")
        XCTAssertFalse(
            observingEngine.preRingPrepared,
            "Batch-cancelled OFFER must never spin up Pre-Ring WebRTC PeerConnection")

        _ = try chat.send("E2E_S5A_ACK:\(cancelCallID)", peer: pixelID, silent: true)
        await chat.synchronize()
        log("Scenario 5A PASSED: Zero ghost ringing for pre-answer call_cancel (\(cancelCallID))")

        return [
            "cancel_call_id": cancelCallID,
            "offer_msg_id": parts[1],
            "hangup_msg_id": parts[2],
            "zero_ghost_ringing": controller.activeCall == nil
        ]
    }

    private func runPhase5BNormalReceiver(
        chat: ChatSession, vault: MessageVault, pixelID: UUID, ids: SharedIDs
    ) async throws -> [String: Any] {
        let realEngine = WebRtcVoiceEngine()
        let observingEngine = ObservingRealWebRtcEngine(real: realEngine)
        let audioRouter = CallAudioRouter()
        let controller = VoiceCallController(
            chat: chat,
            engine: observingEngine,
            callKit: CallKitBridge.shared,
            audioRouter: audioRouter,
            autoSync: true
        )
        chat.voiceCalls = controller
        defer {
            controller.close()
            chat.voiceCalls = nil
            unbindSharedCallKitHandlers()
        }

        // Wait 1.6s before polling Phase 5B so Pixel 6's urgency="call" OFFER is captured in push-events.jsonl!
        try await Task.sleep(for: .milliseconds(1_600))
        log("Scenario 5B: Polling for Pixel 6 E2EE OFFER and verifying Pre-Ring Warm-Up invariants")
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 700, label: "s5b_offer") {
            await chat.synchronize()
            return controller.activeCall?.state == .incomingRinging && observingEngine.preRingPrepared
        }

        XCTAssertTrue(observingEngine.isPreRingWarm, "Engine must be in pre-ring warm state")
        XCTAssertTrue(
            observingEngine.preRingLocalAudioWasDisabled
                && !observingEngine.isLocalAudioEnabled
                && !realEngine.isNativeLocalAudioTrackEnabled,
            "Pre-Ring invariant violated: local audio MUST be disabled before Answer!")
        XCTAssertTrue(
            observingEngine.preRingRemotePlayoutWasDisabled && !observingEngine.isRemotePlayoutEnabled,
            "Pre-Ring invariant violated: remote playout MUST be disabled before Answer!")
        let remoteOfferFp = try XCTUnwrap(observingEngine.currentRemoteSdpFingerprint)
        log("Scenario 5B: Pre-Ring invariants PASSED. Answering via REAL CallKitBridge.shared + CallAudioRouter!")

        // Answer via REAL CallKitBridge.shared (CXAnswerCallAction -> AVAudioSession activation)!
        controller.answerIncomingCall()
        try await waitUntil(timeoutSeconds: 12, pollIntervalMs: 150, label: "s5b_callkit_answer") {
            controller.activeCall?.state == .connecting || controller.activeCall?.state == .connected
        }
        try await waitUntil(timeoutSeconds: 10, pollIntervalMs: 150, label: "s5b_callkit_audio_active") {
            audioRouter.isCallKitAudioActive
                && realEngine.isCallKitAudioSessionActivated
                && observingEngine.currentLocalSdpFingerprint != nil
        }
        let audioSnapshot = captureAudioSessionSnapshot()
        XCTAssertEqual(
            audioSnapshot["is_play_and_record"] as? Bool, true,
            "Real AVAudioSession must be configured as .playAndRecord; got \(audioSnapshot)")
        XCTAssertEqual(
            audioSnapshot["is_voice_chat"] as? Bool, true,
            "Real AVAudioSession must be configured as .voiceChat; got \(audioSnapshot)")
        XCTAssertEqual(
            audioSnapshot["has_allow_bluetooth_hfp"] as? Bool, true,
            "Real AVAudioSession must include .allowBluetoothHFP; got \(audioSnapshot)")
        XCTAssertEqual(
            audioSnapshot["has_allow_bluetooth_a2dp"] as? Bool, false,
            "Real AVAudioSession must NOT include .allowBluetoothA2DP; got \(audioSnapshot)")
        XCTAssertTrue(observingEngine.isLocalAudioEnabled && realEngine.isNativeLocalAudioTrackEnabled)
        XCTAssertTrue(observingEngine.isRemotePlayoutEnabled)
        let localAnswerFp = try XCTUnwrap(observingEngine.currentLocalSdpFingerprint)
        await chat.synchronize()

        // Pump signaling until REAL DTLS-SRTP connection + both DataChannels open!
        try await waitUntil(timeoutSeconds: 45, pollIntervalMs: 400, label: "s5b_webrtc_connected") {
            await chat.synchronize()
            return observingEngine.connectedObserved
                && observingEngine.isHealthChannelOpen
                && observingEngine.isClipsChannelOpen
        }
        log(
            "Scenario 5B: LIVE DTLS-SRTP CONNECTED + CallKit AVAudioSession ACTIVE! (rxIce=\(observingEngine.addedRemoteIceCount), txIce=\(observingEngine.generatedLocalIceCount))"
        )

        XCTAssertNil(
            CallMeStore.activePing(in: vault, peer: pixelID),
            "Active call_me must auto-resolve on WebRTC connect")

        // Let real hardware SRTP audio flow for >= 3.5 seconds while real 500ms stats drive real vipi-health!
        let mediaStart = ContinuousClock.now
        var normalStats = WebRtcCallStatsReport.empty
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 400, label: "s5b_real_rtp_stats") {
            await chat.synchronize()
            normalStats = await realEngine.collectCallStats()
            let elapsed = mediaStart.duration(to: .now)
            return elapsed >= .milliseconds(3_500)
                && normalStats.outboundAudioPacketsSent > 0
                && normalStats.inboundAudioPacketsReceived > 0
                && normalStats.candidatePairState == "succeeded"
                && normalStats.currentRoundTripTimeMs != nil
                && normalStats.dtlsState == "connected"
                && !observingEngine.sentHealthPackets.isEmpty
                && !observingEngine.receivedHealthPackets.isEmpty
        }
        assertRealMediaStats("iPhone SE Normal Call", stats: normalStats, requireRelay: false)
        log(
            "Scenario 5B: REAL RTP stats verified: txPkts=\(normalStats.outboundAudioPacketsSent) txBytes=\(normalStats.outboundAudioBytesSent) rxPkts=\(normalStats.inboundAudioPacketsReceived) rxBytes=\(normalStats.inboundAudioBytesReceived) pair=\(normalStats.localCandidateType)/\(normalStats.remoteCandidateType) rttMs=\(normalStats.currentRoundTripTimeMs ?? -1) dtls=\(normalStats.dtlsState) txHealth=\(observingEngine.sentHealthPackets.count) rxHealth=\(observingEngine.receivedHealthPackets.count)"
        )

        // Real mid-call Mute / Unmute asserting real native RTCAudioTrack.isEnabled!
        controller.setMuted(true)
        let mutedUI = controller.activeCall?.isMuted == true
        let mutedEngine = !realEngine.isLocalAudioEnabled
        let mutedNativeTrack = !realEngine.isNativeLocalAudioTrackEnabled
        XCTAssertTrue(mutedUI && mutedEngine && mutedNativeTrack, "Mid-call mute must disable real RTCAudioTrack")
        try await Task.sleep(for: .milliseconds(150))
        controller.setMuted(false)
        let unmutedUI = controller.activeCall?.isMuted == false
        let unmutedEngine = realEngine.isLocalAudioEnabled
        let unmutedNativeTrack = realEngine.isNativeLocalAudioTrackEnabled
        XCTAssertTrue(
            unmutedUI && unmutedEngine && unmutedNativeTrack,
            "Mid-call unmute must re-enable real RTCAudioTrack")
        _ = try chat.send("E2E_S5B_IOS_MUTE_OK:\(ids.call_id)", peer: pixelID, silent: true)
        await chat.synchronize()

        // Handle Pixel 6's mid-call silent ICE_RESTART!
        try await waitUntil(timeoutSeconds: 30, pollIntervalMs: 400, label: "s5b_ice_restart_answer") {
            await chat.synchronize()
            return observingEngine.renegotiatedAnswerCount >= 1
        }
        await chat.synchronize()
        log("Scenario 5B: Handled mid-call silent ICE_RESTART and sent renegotiated ANSWER!")

        // Exchange real bidirectional vipi-clips DataChannel payloads over DTLS-SRTP!
        let expectedClipAData = Data((0..<256).map { UInt8(($0 * 31 + 7) & 0xFF) })
        let expectedClipASha = sha256Hex(expectedClipAData)
        var clipFromPixel: InstantClipWirePacket?
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 350, label: "s5b_vipi_clips_from_pixel") {
            await chat.synchronize()
            clipFromPixel = observingEngine.receivedClips.first { $0.clipID == ids.clip_id_a }
            return clipFromPixel != nil
        }
        let verifiedClipFromPixel = try XCTUnwrap(clipFromPixel)
        let actualClipASha = sha256Hex(try XCTUnwrap(verifiedClipFromPixel.decodedData))
        XCTAssertEqual(actualClipASha, expectedClipASha, "vipi-clips payload from Pixel 6 SHA-256 mismatch")
        XCTAssertEqual(verifiedClipFromPixel.durationMs, 1_400)
        XCTAssertEqual(verifiedClipFromPixel.mime, "audio/mp4")

        let clipBData = Data((0..<192).map { UInt8(($0 * 19 + 3) & 0xFF) })
        let clipBSha = sha256Hex(clipBData)
        let clipBPacket = InstantClipWirePacket(
            clipID: ids.clip_id_b,
            durationMs: 1_200,
            mime: "audio/mp4",
            audioBase64: clipBData.base64EncodedString()
        )
        XCTAssertTrue(observingEngine.sendInstantClip(clipBPacket), "iPhone SE must send vipi-clips packet")

        // Signal Pixel 6 that iPhone SE finished stats + clips and is ready for HANGUP!
        _ = try chat.send("E2E_S5B_IOS_READY_HANGUP:\(ids.call_id)", peer: pixelID, silent: true)
        await chat.synchronize()

        try await waitUntil(timeoutSeconds: 30, pollIntervalMs: 350, label: "s5b_e2ee_hangup") {
            await chat.synchronize()
            return controller.activeCall == nil
        }
        XCTAssertGreaterThanOrEqual(observingEngine.closeCount, 1)
        // Allow CallKit audio session teardown from 5B to settle cleanly before starting 5C.
        let deactivateDeadline = ContinuousClock.now.advanced(by: .seconds(3))
        while audioRouter.isCallKitAudioActive && ContinuousClock.now < deactivateDeadline {
            try await Task.sleep(for: .milliseconds(100))
        }
        try await Task.sleep(for: .milliseconds(400))
        log(
            "Scenario 5B PASSED: Real RTP + real CallKit/AVAudioSession + "
                + "real health + mid-call mute + ICE restart + clips + hangup"
        )

        return [
            "pre_ring_mic_disabled": observingEngine.preRingLocalAudioWasDisabled,
            "pre_ring_playout_disabled": observingEngine.preRingRemotePlayoutWasDisabled,
            "callkit_audio_session_activated": true,
            "av_audio_session": audioSnapshot,
            "local_dtls_fingerprint": localAnswerFp,
            "remote_dtls_fingerprint": remoteOfferFp,
            "added_remote_ice_candidates": observingEngine.addedRemoteIceCount,
            "generated_local_ice_candidates": observingEngine.generatedLocalIceCount,
            "webrtc_connected": observingEngine.connectedObserved,
            "call_me_auto_resolved": true,
            "real_health_packets_sent": observingEngine.sentHealthPackets.count,
            "real_health_packets_received": observingEngine.receivedHealthPackets.count,
            "real_stats": statsToDictionary(normalStats),
            "mid_call_mute_track_disabled": mutedNativeTrack,
            "mid_call_unmute_track_enabled": unmutedNativeTrack,
            "ice_restart_answers_sent": observingEngine.renegotiatedAnswerCount,
            "clip_a_sha256": actualClipASha,
            "clip_b_sha256": clipBSha,
            "hangup_received": true
        ]
    }

    private func runPhase5CRelayCaller(
        chat: ChatSession, pixelID: UUID
    ) async throws -> [String: Any] {
        log(
            "Scenario 5C: Starting relay-only TURN call (iPhone SE -> Pixel 6, forceRelay = true) "
                + "+ iOS B-P0-1 mute-during-TURN"
        )
        let relayEngine = WebRtcVoiceEngine()
        let observingRelay = ObservingRealWebRtcEngine(real: relayEngine, forceRelayOverride: true)
        let relayAudio = CallAudioRouter()
        let relayController = VoiceCallController(
            chat: chat,
            engine: observingRelay,
            callKit: CallKitBridge.shared,
            audioRouter: relayAudio,
            autoSync: true
        )
        chat.voiceCalls = relayController
        defer {
            relayController.close()
            chat.voiceCalls = nil
            unbindSharedCallKitHandlers()
        }

        // Exercise REAL iOS B-P0-1: start outgoing call, mute WHILE POST /v1/calls/turn-credentials is awaiting!
        let startTask = Task { @MainActor in
            try await relayController.startOutgoingCall(peer: pixelID)
        }
        var mutedBeforeOfferStart = false
        let deadline = ContinuousClock.now.advanced(by: .seconds(5))
        while ContinuousClock.now < deadline {
            if relayController.activeCall != nil {
                mutedBeforeOfferStart = !observingRelay.startOfferCalled
                relayController.setMuted(true)
                break
            }
            await Task.yield()
        }
        XCTAssertTrue(
            relayController.activeCall?.isMuted == true,
            "iOS B-P0-1: activeCall must be muted during TURN fetch")
        try await startTask.value

        let trackEnabledWhileMuted = relayEngine.isNativeLocalAudioTrackEnabled
        XCTAssertTrue(relayController.activeCall?.isMuted == true, "iOS B-P0-1: call must stay muted after OFFER")
        XCTAssertFalse(relayEngine.isLocalAudioEnabled, "iOS B-P0-1: engine.isLocalAudioEnabled must be false")
        XCTAssertFalse(trackEnabledWhileMuted, "iOS B-P0-1: real native RTCAudioTrack.isEnabled must be false")
        let relayCallID = try XCTUnwrap(relayController.activeCall?.callID).uuidString.lowercased()
        await chat.synchronize()

        // Wait for CallKit outgoing audio activation + Pixel 6 relay ANSWER + DTLS-SRTP connected through Coturn!
        try await waitUntil(timeoutSeconds: 45, pollIntervalMs: 350, label: "s5c_relay_connected") {
            await chat.synchronize()
            return observingRelay.connectedObserved && relayEngine.isCallKitAudioSessionActivated
        }
        log(
            "Scenario 5C: RELAY-ONLY DTLS-SRTP CONNECTED + CallKit Audio ACTIVE "
                + "(mutedBeforeOffer=\(mutedBeforeOfferStart))"
        )

        // Unmute iPhone SE so real bidirectional hardware SRTP audio flows through Coturn!
        relayController.setMuted(false)
        XCTAssertTrue(relayEngine.isLocalAudioEnabled && relayEngine.isNativeLocalAudioTrackEnabled)

        let mediaStart = ContinuousClock.now
        var relayStats = WebRtcCallStatsReport.empty
        try await waitUntil(timeoutSeconds: 20, pollIntervalMs: 400, label: "s5c_relay_rtp_stats") {
            await chat.synchronize()
            relayStats = await relayEngine.collectCallStats()
            let elapsed = mediaStart.duration(to: .now)
            return elapsed >= .milliseconds(3_500)
                && relayStats.outboundAudioPacketsSent > 0
                && relayStats.inboundAudioPacketsReceived > 0
                && relayStats.candidatePairState == "succeeded"
                && relayStats.currentRoundTripTimeMs != nil
                && relayStats.dtlsState == "connected"
                && (relayStats.localCandidateType == "relay" || relayStats.remoteCandidateType == "relay")
        }
        assertRealMediaStats("iPhone SE Relay-Only TURN Call", stats: relayStats, requireRelay: true)
        log(
            "Scenario 5C: REAL TURN RELAY RTP stats verified: txPkts=\(relayStats.outboundAudioPacketsSent) rxPkts=\(relayStats.inboundAudioPacketsReceived) pair=\(relayStats.localCandidateType)/\(relayStats.remoteCandidateType) rttMs=\(relayStats.currentRoundTripTimeMs ?? -1) dtls=\(relayStats.dtlsState)"
        )

        // Wait for Pixel 6 to confirm it collected its relay-only RTP stats before hanging up!
        try await waitUntil(timeoutSeconds: 25, pollIntervalMs: 350, label: "s5c_android_stats_ok") {
            await chat.synchronize()
            return try chat.messages(pixelID).contains {
                !$0.outgoing && $0.text == "E2E_S5C_ANDROID_STATS_OK:\(relayCallID)"
            }
        }

        relayController.endActiveCall(reason: .completed)
        await chat.synchronize()
        try await Task.sleep(for: .milliseconds(500))
        log("Scenario 5C PASSED: Real TURN relay SRTP + iOS B-P0-1 mute-during-TURN + clean hangup verified")

        return [
            "relay_call_id": relayCallID,
            "force_relay_enforced": true,
            "muted_before_offer_start": mutedBeforeOfferStart,
            "mute_during_turn_fetch_enforced": !trackEnabledWhileMuted,
            "callkit_outgoing_audio_activated": true,
            "webrtc_connected": observingRelay.connectedObserved,
            "hangup_sent": true,
            "real_stats": statsToDictionary(relayStats)
        ]
    }

    private func collectPushKitProof(chat: ChatSession) async -> [String: Any] {
        // Give real PKPushRegistry up to 3 extra seconds if Apple apsd hasn't delivered yet.
        let deadline = ContinuousClock.now.advanced(by: .seconds(3))
        while PushKitBridge.shared.voipToken == nil && ContinuousClock.now < deadline {
            try? await Task.sleep(for: .milliseconds(250))
        }
        let pushEnv = Bundle.main.object(forInfoDictionaryKey: "VipiPushEnvironment") as? String ?? ""
        let token = PushKitBridge.shared.voipToken
        let validHex =
            token.map { tok in
                tok.count >= 64 && tok.count.isMultiple(of: 2) && tok.allSatisfy(\.isHexDigit)
            } ?? false
        var registeredWithPG16 = false
        if let token, validHex {
            do {
                try await chat.registerVoipPush(
                    token: token, environment: pushEnv == "production" ? "production" : "sandbox")
                registeredWithPG16 = true
            } catch {
                log("Scenario 5 PushKit: registerVoipPush failed: \(error)")
            }
        }
        log(
            "Scenario 5 PushKit: started=true env=\(pushEnv) received=\(token != nil) hexLen=\(token?.count ?? 0) validHex=\(validHex) registeredPG16=\(registeredWithPG16)"
        )
        return [
            "started": true,
            "push_environment": pushEnv,
            "voip_token_received": token != nil,
            "voip_token_hex_length": token?.count ?? 0,
            "voip_token_valid_hex": validHex,
            "registered_with_pg16": registeredWithPG16
        ]
    }
}
