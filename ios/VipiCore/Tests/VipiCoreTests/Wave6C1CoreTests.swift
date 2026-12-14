import Foundation
import Testing
@testable import VipiCore

@Suite("Wave 6C.1 Core — Calling Protocol, Health Classifier & Earcons")
struct Wave6C1CoreTests {
    // MARK: - 1. 24-Byte vipi-health Big-Endian Binary Codec

    @Test("vipi-health 24-byte big-endian binary packet round-trips byte-for-byte")
    func healthPacketBinaryRoundTrip() throws {
        let packet = VipiHealthPacket(
            flags: [.localVad, .localMuted, .btRoute, .zeroPcmFault],
            seq: 0x0102_0304,
            echoSeq: 0x0506_0708,
            rxAudioPkts500ms: 0x0019,
            rxLossPermille: 0x012C,  // 300 permille = 30.0%
            concealedMs500ms: 0x0190,  // 400 ms
            rttMs: 0x0078,  // 120 ms
            sentMonoMs: 0x1122_3344
        )
        let encoded = packet.encode()
        #expect(encoded.count == 24)

        let bytes = [UInt8](encoded)
        // Exact big-endian wire offsets matching Android byte-for-byte
        #expect(bytes[0] == 0x56)
        #expect(bytes[1] == 0x48)
        #expect(bytes[2] == 0x01)
        #expect(bytes[3] == 0x0F)
        #expect(Array(bytes[4..<8]) == [0x01, 0x02, 0x03, 0x04])
        #expect(Array(bytes[8..<12]) == [0x05, 0x06, 0x07, 0x08])
        #expect(Array(bytes[12..<14]) == [0x00, 0x19])
        #expect(Array(bytes[14..<16]) == [0x01, 0x2C])
        #expect(Array(bytes[16..<18]) == [0x01, 0x90])
        #expect(Array(bytes[18..<20]) == [0x00, 0x78])
        #expect(Array(bytes[20..<24]) == [0x11, 0x22, 0x33, 0x44])

        let decoded = try #require(VipiHealthPacket.decode(encoded))
        #expect(decoded == packet)
        #expect(decoded.rxLossPercent == 30.0)

        // Reject malformed length, magic, or version
        #expect(VipiHealthPacket.decode(Data(bytes.prefix(23))) == nil)
        #expect(VipiHealthPacket.decode(encoded + Data([0])) == nil)
        var badMagic = bytes
        badMagic[0] = 0x00
        #expect(VipiHealthPacket.decode(Data(badMagic)) == nil)
        var badVersion = bytes
        badVersion[2] = 2
        #expect(VipiHealthPacket.decode(Data(badVersion)) == nil)
    }

    // MARK: - 2. Golden Calm Invariant

    @Test("Golden Calm Invariant: zero banners and zero earcons when neither user speaks")
    func goldenCalmInvariantWhenSilent() {
        var classifier = CallHealthClassifier()
        let remoteSilent = VipiHealthPacket(
            flags: [],
            seq: 1,
            echoSeq: 1,
            rxAudioPkts500ms: 0,
            rxLossPermille: 180,
            concealedMs500ms: 400,
            rttMs: 900,
            sentMonoMs: 1_000
        )

        for tick in 0..<5 {
            let now = Int64(1_000 + tick * 500)
            let decision = classifier.evaluate(
                CallHealthSample(
                    nowMs: now,
                    localVad: false,
                    localMuted: false,
                    lastRemoteMediaOrHealthMs: now,
                    localConcealedMs500ms: 420,
                    localRxLossPermille: 180,
                    localRttMs: 900,
                    remotePacket: remoteSilent
                )
            )
            #expect(decision.state == .calm)
            #expect(decision.earcon == .none)
            #expect(decision.shouldEnableRed == true)
        }
    }

    // MARK: - 3. Asymmetric Uplink vs Downlink Stalls (>= 900 ms)

    @Test("Asymmetric UPLINK stall triggers after >= 900ms while speaking with Link Paused earcon")
    func asymmetricUplinkStall() {
        var classifier = CallHealthClassifier()
        let peerReceivesNothing = VipiHealthPacket(
            flags: [],
            seq: 10,
            echoSeq: 9,
            rxAudioPkts500ms: 0,
            rxLossPermille: 800,
            concealedMs500ms: 450,
            rttMs: 120,
            sentMonoMs: 1_000
        )

        // t = 1000 (0ms elapsed): stays calm
        let d0 = classifier.evaluate(
            CallHealthSample(
                nowMs: 1_000, localVad: true, lastRemoteMediaOrHealthMs: 1_000,
                remotePacket: peerReceivesNothing
            )
        )
        #expect(d0.state == .calm)
        #expect(d0.earcon == .none)

        // t = 1500 (500ms elapsed < 900ms): stays calm
        let d1 = classifier.evaluate(
            CallHealthSample(
                nowMs: 1_500, localVad: true, lastRemoteMediaOrHealthMs: 1_500,
                remotePacket: peerReceivesNothing
            )
        )
        #expect(d1.state == .calm)
        #expect(d1.earcon == .none)

        // t = 1950 (>= 900ms elapsed): triggers uplinkDegraded + linkPaused earcon once
        let d2 = classifier.evaluate(
            CallHealthSample(
                nowMs: 1_950, localVad: true, lastRemoteMediaOrHealthMs: 1_950,
                remotePacket: peerReceivesNothing
            )
        )
        #expect(d2.state == .uplinkDegraded)
        #expect(d2.earcon == .linkPaused)
        #expect(d2.shouldEnableRed == true)

        // Subsequent tick stays uplinkDegraded without spamming earcon
        let d3 = classifier.evaluate(
            CallHealthSample(
                nowMs: 2_450, localVad: true, lastRemoteMediaOrHealthMs: 2_450,
                remotePacket: peerReceivesNothing
            )
        )
        #expect(d3.state == .uplinkDegraded)
        #expect(d3.earcon == .none)
    }

    @Test("Asymmetric DOWNLINK stall triggers after >= 900ms when peer speaks and local concealment >= 350ms")
    func asymmetricDownlinkStall() {
        var classifier = CallHealthClassifier()
        let peerSpeakingClean = VipiHealthPacket(
            flags: [.localVad],
            seq: 20,
            echoSeq: 20,
            rxAudioPkts500ms: 25,
            rxLossPermille: 0,
            concealedMs500ms: 0,
            rttMs: 90,
            sentMonoMs: 2_000
        )

        let d0 = classifier.evaluate(
            CallHealthSample(
                nowMs: 2_000, localVad: false, lastRemoteMediaOrHealthMs: 2_000,
                localConcealedMs500ms: 380, localRxLossPermille: 120, localRttMs: 90,
                remotePacket: peerSpeakingClean
            )
        )
        #expect(d0.state == .calm)

        let d1 = classifier.evaluate(
            CallHealthSample(
                nowMs: 2_900, localVad: false, lastRemoteMediaOrHealthMs: 2_900,
                localConcealedMs500ms: 380, localRxLossPermille: 120, localRttMs: 90,
                remotePacket: peerSpeakingClean
            )
        )
        #expect(d1.state == .downlinkDegraded)
        #expect(d1.earcon == .none)
    }

    // MARK: - 4. Bluetooth Zero-PCM & Silent BT Route Fault

    @Test("BT zero-PCM >= 800ms unmuted and silent unmuted BT > 6s trigger micRouteFault")
    func bluetoothMicRouteFaults() {
        var classifier = CallHealthClassifier()
        let healthyPeer = VipiHealthPacket(
            flags: [.localVad],
            seq: 1,
            echoSeq: 1,
            rxAudioPkts500ms: 25,
            rxLossPermille: 0,
            concealedMs500ms: 0,
            rttMs: 40,
            sentMonoMs: 500
        )

        // Muted zero-PCM must NOT fault
        let muted = classifier.evaluate(
            CallHealthSample(
                nowMs: 1_000, localMuted: true, btRoute: true, zeroPcmFault: true,
                lastRemoteMediaOrHealthMs: 1_000, remotePacket: healthyPeer
            )
        )
        #expect(muted.state == .calm)

        // Unmuted zero-PCM at t=2000 (0ms) -> calm; t=2800 (800ms) -> micRouteFault + micFault earcon
        let z0 = classifier.evaluate(
            CallHealthSample(
                nowMs: 2_000, localMuted: false, btRoute: true, zeroPcmFault: true,
                lastRemoteMediaOrHealthMs: 2_000, remotePacket: healthyPeer
            )
        )
        #expect(z0.state == .calm)
        let z1 = classifier.evaluate(
            CallHealthSample(
                nowMs: 2_800, localMuted: false, btRoute: true, zeroPcmFault: true,
                lastRemoteMediaOrHealthMs: 2_800, remotePacket: healthyPeer
            )
        )
        #expect(z1.state == .micRouteFault)
        #expect(z1.earcon == .micFault)

        // Silent unmuted BT > 6s while peer speaks
        var btClassifier = CallHealthClassifier()
        let b0 = btClassifier.evaluate(
            CallHealthSample(
                nowMs: 10_000, localVad: false, localMuted: false, btRoute: true, zeroPcmFault: false,
                lastRemoteMediaOrHealthMs: 10_000, remotePacket: healthyPeer
            )
        )
        #expect(b0.state == .calm)
        let b1 = btClassifier.evaluate(
            CallHealthSample(
                nowMs: 16_000, localVad: false, localMuted: false, btRoute: true, zeroPcmFault: false,
                lastRemoteMediaOrHealthMs: 16_000, remotePacket: healthyPeer
            )
        )
        #expect(b1.state == .calm)
        let b2 = btClassifier.evaluate(
            CallHealthSample(
                nowMs: 16_100, localVad: false, localMuted: false, btRoute: true, zeroPcmFault: false,
                lastRemoteMediaOrHealthMs: 16_100, remotePacket: healthyPeer
            )
        )
        #expect(b2.state == .micRouteFault)
        #expect(b2.earcon == .micFault)
    }

    // MARK: - 5. Handoff Reconnecting, Offer Instant Clips & Post-Stall Recovery

    @Test("Handoff reconnecting triggers on >= 1200ms silence or NWPathMonitor transition, and recovers cleanly")
    func handoffReconnectingAndRecovery() {
        var classifier = CallHealthClassifier()
        let cleanPeer = VipiHealthPacket(
            flags: [.localVad],
            seq: 5,
            echoSeq: 5,
            rxAudioPkts500ms: 25,
            rxLossPermille: 10,  // 1.0% < 5%
            concealedMs500ms: 0,
            rttMs: 65,
            sentMonoMs: 5_000
        )

        // 1200ms without remote RTP/health -> handoffReconnecting + linkPaused + ICE restart
        let dropped = classifier.evaluate(
            CallHealthSample(
                nowMs: 3_200, localVad: true, lastRemoteMediaOrHealthMs: 2_000, remotePacket: cleanPeer
            )
        )
        #expect(dropped.state == .handoffReconnecting)
        #expect(dropped.earcon == .linkPaused)
        #expect(dropped.shouldRestartIce == true)

        // 1st clean 500ms interval: not yet recovered
        let clean1 = classifier.evaluate(
            CallHealthSample(
                nowMs: 3_700, localVad: true, lastRemoteMediaOrHealthMs: 3_700,
                localConcealedMs500ms: 0, localRxLossPermille: 10, localRttMs: 65, remotePacket: cleanPeer
            )
        )
        #expect(clean1.state == .calm)
        #expect(clean1.earcon == .none)

        // 2nd consecutive clean 500ms interval: recovered + backOnline earcon + missed speech hint!
        let clean2 = classifier.evaluate(
            CallHealthSample(
                nowMs: 4_200, localVad: true, lastRemoteMediaOrHealthMs: 4_200,
                localConcealedMs500ms: 0, localRxLossPermille: 10, localRttMs: 65, remotePacket: cleanPeer
            )
        )
        #expect(clean2.state == .recovered)
        #expect(clean2.earcon == .backOnline)
        #expect((clean2.missedSpeechSeconds ?? 0) >= 1)

        // 3rd clean tick settles back to calm with no repeated chime
        let clean3 = classifier.evaluate(
            CallHealthSample(
                nowMs: 4_700, localVad: true, lastRemoteMediaOrHealthMs: 4_700,
                localConcealedMs500ms: 0, localRxLossPermille: 10, localRttMs: 65, remotePacket: cleanPeer
            )
        )
        #expect(clean3.state == .calm)
        #expect(clean3.earcon == .none)

        // After 10s clean hold, Instant Clips auto-resume becomes available
        let cleanLong = classifier.evaluate(
            CallHealthSample(
                nowMs: 14_000, localVad: false, lastRemoteMediaOrHealthMs: 14_000,
                localConcealedMs500ms: 0, localRxLossPermille: 0, localRttMs: 50, remotePacket: cleanPeer
            )
        )
        #expect(cleanLong.canResumeLiveFromClips == true)
    }

    @Test("Offer Instant Clips triggers on sustained loss > 25%, RTT > 1500ms, or >= 3 stalls in 20s")
    func offerInstantClipsTriggers() {
        // Case A: RTT > 1500ms during active speech
        var rttClassifier = CallHealthClassifier()
        let highRttPeer = VipiHealthPacket(
            flags: [.localVad], seq: 1, echoSeq: 1, rxAudioPkts500ms: 20,
            rxLossPermille: 100, concealedMs500ms: 100, rttMs: 1_650, sentMonoMs: 1_000
        )
        let rttDecision = rttClassifier.evaluate(
            CallHealthSample(
                nowMs: 1_000, localVad: true, lastRemoteMediaOrHealthMs: 1_000,
                localConcealedMs500ms: 100, localRxLossPermille: 100, localRttMs: 1_650,
                remotePacket: highRttPeer
            )
        )
        #expect(rttDecision.state == .offerInstantClips)

        // Case B: Sustained loss > 25%
        var lossClassifier = CallHealthClassifier()
        let heavyLossPeer = VipiHealthPacket(
            flags: [.localVad], seq: 2, echoSeq: 2, rxAudioPkts500ms: 15,
            rxLossPermille: 300, concealedMs500ms: 200, rttMs: 200, sentMonoMs: 1_000
        )
        _ = lossClassifier.evaluate(
            CallHealthSample(
                nowMs: 1_000, localVad: true, lastRemoteMediaOrHealthMs: 1_000,
                localRxLossPermille: 300, localRttMs: 200, remotePacket: heavyLossPeer
            )
        )
        let sustained = lossClassifier.evaluate(
            CallHealthSample(
                nowMs: 2_100, localVad: true, lastRemoteMediaOrHealthMs: 2_100,
                localRxLossPermille: 300, localRttMs: 200, remotePacket: heavyLossPeer
            )
        )
        #expect(sustained.state == .offerInstantClips)

        // Case C: >= 3 stalls in 20s
        var stallClassifier = CallHealthClassifier()
        let badPeer = VipiHealthPacket(
            flags: [], seq: 3, echoSeq: 3, rxAudioPkts500ms: 0,
            rxLossPermille: 500, concealedMs500ms: 400, rttMs: 100, sentMonoMs: 1_000
        )
        let goodPeer = VipiHealthPacket(
            flags: [], seq: 4, echoSeq: 4, rxAudioPkts500ms: 25,
            rxLossPermille: 0, concealedMs500ms: 0, rttMs: 50, sentMonoMs: 2_000
        )
        // Stall 1 (t=1000..1950) -> clean
        _ = stallClassifier.evaluate(
            CallHealthSample(nowMs: 1_000, localVad: true, lastRemoteMediaOrHealthMs: 1_000, remotePacket: badPeer))
        let s1 = stallClassifier.evaluate(
            CallHealthSample(nowMs: 1_950, localVad: true, lastRemoteMediaOrHealthMs: 1_950, remotePacket: badPeer))
        #expect(s1.state == .uplinkDegraded)
        _ = stallClassifier.evaluate(
            CallHealthSample(nowMs: 2_500, localVad: false, lastRemoteMediaOrHealthMs: 2_500, remotePacket: goodPeer))
        // Stall 2 (t=4000..4950) -> clean
        _ = stallClassifier.evaluate(
            CallHealthSample(nowMs: 4_000, localVad: true, lastRemoteMediaOrHealthMs: 4_000, remotePacket: badPeer))
        let s2 = stallClassifier.evaluate(
            CallHealthSample(nowMs: 4_950, localVad: true, lastRemoteMediaOrHealthMs: 4_950, remotePacket: badPeer))
        #expect(s2.state == .uplinkDegraded)
        _ = stallClassifier.evaluate(
            CallHealthSample(nowMs: 5_500, localVad: false, lastRemoteMediaOrHealthMs: 5_500, remotePacket: goodPeer))
        // Stall 3 (t=7000..7950) within 20s -> offerInstantClips!
        _ = stallClassifier.evaluate(
            CallHealthSample(nowMs: 7_000, localVad: true, lastRemoteMediaOrHealthMs: 7_000, remotePacket: badPeer))
        let s3 = stallClassifier.evaluate(
            CallHealthSample(nowMs: 7_950, localVad: true, lastRemoteMediaOrHealthMs: 7_950, remotePacket: badPeer))
        #expect(s3.state == .offerInstantClips)
    }

    // MARK: - 6. Synthesized Eyes-Free Earcons (-18 dBFS RMS, 48 kHz PCM16)

    @Test("CallEarconSynthesizer produces bounded -18 dBFS RMS 48 kHz mono PCM16 waveforms")
    func earconSynthesizerBounds() {
        let expectedSamples: [(CallEarconKind, Int)] = [
            (.linkPaused, 5_760),  // 120 ms @ 48 kHz
            (.backOnline, 6_720),  // 140 ms @ 48 kHz
            (.micFault, 7_680)  // 160 ms @ 48 kHz
        ]
        for (kind, count) in expectedSamples {
            let pcm = CallEarconSynthesizer.synthesizePCM16(kind)
            #expect(pcm.count == count)
            let rmsDb = CallEarconSynthesizer.rmsDbFs(of: pcm)
            let peak = CallEarconSynthesizer.peakNormalized(of: pcm)
            #expect(rmsDb >= -20.5 && rmsDb <= -16.5)
            #expect(peak > 0.10 && peak <= 0.52)
        }
    }

    // MARK: - 7. CallSignalingCore: Wire Schema, 45s Staleness, SDP FEC/RED & State Machine

    @Test("CallSignalPayload wire schema, 45s offer staleness guard, and fault-tolerant EncodedCallSignal")
    func signalingWireSchemaAndStaleness() throws {
        let callID = UUID()
        let offer = CallSignalPayload.makeOffer(
            callID: callID, sdp: "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\n", sentAtMs: 100_000)
        #expect(offer.shouldSendSilently == false)
        #expect(offer.transportUrgency == "call")
        #expect(offer.isOfferStale(nowMs: 145_000) == false)
        #expect(offer.isOfferStale(nowMs: 145_001) == true)

        let data = try JSONEncoder().encode(offer)
        let json = try #require(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        #expect(json["version"] as? Int == 1)
        #expect(json["call_id"] as? String == callID.uuidString.lowercased())
        #expect(json["type"] as? String == "offer")
        #expect(json["sent_at_ms"] as? Int64 == 100_000)
        #expect(json["pre_ring_warm"] as? Bool == true)

        let decoded = try JSONDecoder().decode(CallSignalPayload.self, from: data)
        #expect(decoded.validated() == offer)

        // ICE candidate exact wire keys
        let ice = CallSignalPayload.makeIce(
            callID: callID,
            candidate: IceCandidatePayload(
                sdpMid: "0", sdpMLineIndex: 0, candidate: "candidate:1 1 udp 2122260223 192.0.2.1 54400 typ host"),
            sentAtMs: 100_500
        )
        let iceJson = try #require(
            try JSONSerialization.jsonObject(with: JSONEncoder().encode(ice)) as? [String: Any]
        )
        let iceDict = try #require(iceJson["ice"] as? [String: Any])
        #expect(iceDict["sdp_mid"] as? String == "0")
        #expect(iceDict["sdp_m_line_index"] as? Int == 0)
        #expect((iceDict["candidate"] as? String)?.hasPrefix("candidate:1") == true)
        #expect(ice.shouldSendSilently == true)
        #expect(ice.transportUrgency == nil)

        // Fault-tolerant EncodedCallSignal never throws on corrupt/future signal
        let corrupt = Data(#"{"version": 99, "type": "future_video_hologram"}"#.utf8)
        let wrapped = try JSONDecoder().decode(EncodedCallSignal.self, from: corrupt)
        #expect(wrapped.value == nil)
    }

    @Test("SdpAudioPolicy enforces Opus FEC, ptime=20, dynamic RFC 2198 RED (>3% loss), and RFC 4572 DTLS extraction")
    func sdpAudioPolicyMungingAndFingerprint() {
        let fullSha256 =
            "a1:b2:c3:d4:e5:f6:07:18:29:3a:4b:5c:6d:7e:8f:90:01:12:23:34:45:56:67:78:89:9a:ab:bc:cd:de:ef:f0"
        let baseSdp = [
            "v=0",
            "o=- 4611731400430051336 2 IN IP4 127.0.0.1",
            "s=-",
            "t=0 0",
            "m=audio 9 UDP/TLS/RTP/SAVPF 111 103 0",
            "a=fingerprint:sha-256 \(fullSha256)",
            "a=rtpmap:111 opus/48000/2",
            "a=fmtp:111 minptime=10",
            "a=rtpmap:103 ISAC/16000",
            ""
        ].joined(separator: "\r\n")

        // Clean link (loss 1% <= 3%): Opus stays first, FEC + ptime=20 + 32kbps added, no forced RED
        let clean = SdpAudioPolicy.configureAudioSdp(baseSdp, packetLossPercent: 1.0)
        #expect(clean.contains("a=ptime:20"))
        #expect(clean.contains("useinbandfec=1"))
        #expect(clean.contains("maxaveragebitrate=32000"))
        #expect(clean.contains("m=audio 9 UDP/TLS/RTP/SAVPF 111 "))
        #expect(!clean.contains("red/48000/2"))

        // Lossy link (loss 5% > 3%): RFC 2198 audio/red injected ahead of Opus with 48kbps RED bitrate!
        let lossy = SdpAudioPolicy.configureAudioSdp(baseSdp, packetLossPercent: 5.0)
        #expect(lossy.contains("a=rtpmap:63 red/48000/2"))
        #expect(lossy.contains("a=fmtp:63 111/111"))
        #expect(lossy.contains("maxaveragebitrate=48000"))
        #expect(lossy.contains("m=audio 9 UDP/TLS/RTP/SAVPF 63 111"))

        // Weak signal without RED drops to resilient 14kbps + DTX.
        let weakNoRed = SdpAudioPolicy.applyAudioPolicy(baseSdp, enableRed: false, weakSignal: true)
        #expect(weakNoRed.contains("maxaveragebitrate=14000"))
        #expect(weakNoRed.contains("usedtx=1"))

        // DTLS fingerprint normalization & compact display prefix (RFC 4572 32-octet SHA-256)
        #expect(SdpAudioPolicy.extractDtlsFingerprint(from: baseSdp) == "sha-256 \(fullSha256.uppercased())")
        #expect(SdpAudioPolicy.shortFingerprintPrefix(from: baseSdp) == "A1:B2:C3:D4")

        // Truncated/invalid fingerprint MUST be rejected
        let truncatedSdp = "v=0\r\na=fingerprint:sha-256 aa:bb:cc:dd\r\n"
        #expect(SdpAudioPolicy.extractDtlsFingerprint(from: truncatedSdp) == nil)
    }

    @Test("CallSessionStateMachine enforces Pre-Ring ICE Warm-Up mic-disabled-until-answer invariant")
    func callSessionStateMachinePreRingInvariant() {
        var sm = CallSessionStateMachine()
        let callID = UUID()

        #expect(sm.apply(.receiveOffer(callID: callID, preRingWarm: true)) == true)
        #expect(sm.state == .incomingRinging)
        #expect(sm.isPreRingWarm == true)
        #expect(sm.microphoneEnabled == false)
        #expect(sm.remotePlayoutEnabled == false)

        #expect(sm.apply(.localAnswer) == true)
        #expect(sm.state == .connecting)
        #expect(sm.microphoneEnabled == true)
        #expect(sm.remotePlayoutEnabled == true)

        #expect(sm.apply(.mediaConnected) == true)
        #expect(sm.state == .connected)

        #expect(sm.apply(.enterInstantClips) == true)
        #expect(sm.state == .instantClips)
        #expect(sm.microphoneEnabled == false)

        #expect(sm.apply(.resumeLiveAudio) == true)
        #expect(sm.state == .connected)
        #expect(sm.microphoneEnabled == true)

        #expect(sm.apply(.end(.completed)) == true)
        #expect(sm.state == .ended(.completed))
        #expect(sm.microphoneEnabled == false)
    }
}
