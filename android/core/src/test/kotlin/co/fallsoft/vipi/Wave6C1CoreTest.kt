package co.fallsoft.vipi

import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallEarconSynthesizer
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthClassifier
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallHealthSample
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionEvent
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSessionStateMachine
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.SdpAudioPolicy
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6C1CoreTest {
    private val sampleSdp =
        listOf(
                "v=0",
                "o=- 4611731400430051336 2 IN IP4 127.0.0.1",
                "s=-",
                "t=0 0",
                "m=audio 9 UDP/TLS/RTP/SAVPF 111 103 0",
                "c=IN IP4 0.0.0.0",
                "a=ice-ufrag:vipiUfrag123",
                "a=ice-pwd:vipiPasswordLongEnoughForIce456",
                "a=fingerprint:sha-256 00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:01:23:45:67:89:AB:CD:EF:10:20:30:40:50:60:70:80",
                "a=rtpmap:111 opus/48000/2",
                "a=fmtp:111 minptime=10;stereo=0",
                "a=rtpmap:103 ISAC/16000",
            )
            .joinToString("\r\n") + "\r\n"

    @Test
    fun healthPacketExact24ByteBigEndianRoundTripAndRejection() {
        val original =
            CallHealthPacket(
                localVad = true,
                localMuted = false,
                btRoute = true,
                zeroPcmFault = true,
                seq = 0x8000_1234L, // Tests unsigned 32-bit high bit
                echoSeq = 0x7FFF_ABCDL,
                rxAudioPkts500ms = 25,
                rxLossPermille = 145,
                concealedMs500ms = 380,
                rttMs = 1_620,
                sentMonoMs = 0xFEDC_BA98L,
            )

        val bytes = original.encode()
        assertEquals(24, bytes.size)

        // Verify exact big-endian byte layout matching iOS byte-for-byte
        assertEquals(0x56.toByte(), bytes[0])
        assertEquals(0x48.toByte(), bytes[1])
        assertEquals(0x01.toByte(), bytes[2])
        // bit0(local_vad)=1 | bit1(muted)=0 | bit2(bt_route)=4 | bit3(zero_pcm_fault)=8 => 0x0D
        assertEquals(0x0D.toByte(), bytes[3])
        // seq = 0x80001234
        assertEquals(0x80.toByte(), bytes[4])
        assertEquals(0x00.toByte(), bytes[5])
        assertEquals(0x12.toByte(), bytes[6])
        assertEquals(0x34.toByte(), bytes[7])
        // echo_seq = 0x7FFFABCD
        assertEquals(0x7F.toByte(), bytes[8])
        assertEquals(0xFF.toByte(), bytes[9])
        assertEquals(0xAB.toByte(), bytes[10])
        assertEquals(0xCD.toByte(), bytes[11])
        // rx_audio_pkts_500ms = 25 (0x0019)
        assertEquals(0x00.toByte(), bytes[12])
        assertEquals(0x19.toByte(), bytes[13])
        // rx_loss_permille = 145 (0x0091)
        assertEquals(0x00.toByte(), bytes[14])
        assertEquals(0x91.toByte(), bytes[15])
        // concealed_ms_500ms = 380 (0x017C)
        assertEquals(0x01.toByte(), bytes[16])
        assertEquals(0x7C.toByte(), bytes[17])
        // rtt_ms = 1620 (0x0654)
        assertEquals(0x06.toByte(), bytes[18])
        assertEquals(0x54.toByte(), bytes[19])
        // sent_mono_ms = 0xFEDCBA98
        assertEquals(0xFE.toByte(), bytes[20])
        assertEquals(0xDC.toByte(), bytes[21])
        assertEquals(0xBA.toByte(), bytes[22])
        assertEquals(0x98.toByte(), bytes[23])

        val decoded = CallHealthPacket.decode(bytes)
        assertEquals(original, decoded)

        // Reject invalid size, wrong magic, wrong version
        assertNull(CallHealthPacket.decode(ByteArray(23)))
        assertNull(CallHealthPacket.decode(ByteArray(25)))
        assertNull(CallHealthPacket.decode(bytes.copyOf().also { it[0] = 0x00 }))
        assertNull(CallHealthPacket.decode(bytes.copyOf().also { it[2] = 0x02 }))
    }

    @Test
    fun goldenCalmInvariantProducesZeroBannersAndZeroEarconsDuringSilence() {
        val classifier = CallHealthClassifier()
        val peerQuietButNoisy =
            CallHealthPacket(
                localVad = false,
                localMuted = false,
                btRoute = false,
                zeroPcmFault = false,
                seq = 1L,
                echoSeq = 1L,
                rxAudioPkts500ms = 0,
                rxLossPermille = 180,
                concealedMs500ms = 420,
                rttMs = 300,
                sentMonoMs = 1_000L,
            )

        for (step in 0..5) {
            val t = 1_000L + step * 500L
            val result =
                classifier.evaluate(
                    CallHealthSample(
                        nowMs = t,
                        localVad = false,
                        localMuted = false,
                        btRoute = false,
                        zeroPcmFault = false,
                        networkTransition = false,
                        lastMediaOrHealthRxMs = t - 200L,
                        localRxAudioPkts500ms = 0,
                        localRxLossPermille = 180,
                        localConcealedMs500ms = 420,
                        rttMs = 300,
                        peerPacket = peerQuietButNoisy,
                    )
                )
            assertEquals(CallHealthState.CALM, result.state)
            assertFalse(result.showBanner)
            assertNull(result.earcon)
            assertFalse(result.hapticTick)
        }
    }

    @Test
    fun asymmetricUplinkAndDownlinkStallsRequire900MsDuringActiveSpeechAndRecoverCleanly() {
        val classifier = CallHealthClassifier()

        // Uplink stall: local_vad == true, peer reports rx_audio_pkts_500ms == 0
        val peerZeroRx =
            CallHealthPacket(
                localVad = false,
                localMuted = false,
                btRoute = false,
                zeroPcmFault = false,
                seq = 1L,
                echoSeq = 1L,
                rxAudioPkts500ms = 0,
                rxLossPermille = 150,
                concealedMs500ms = 400,
                rttMs = 80,
                sentMonoMs = 1_000L,
            )

        // t=1000ms (0ms elapsed): still CALM
        val t0 =
            classifier.evaluate(
                CallHealthSample(nowMs = 1_000L, localVad = true, peerPacket = peerZeroRx)
            )
        assertEquals(CallHealthState.CALM, t0.state)
        assertNull(t0.earcon)

        // t=1500ms (500ms elapsed < 900ms): still CALM
        val t500 =
            classifier.evaluate(
                CallHealthSample(nowMs = 1_500L, localVad = true, peerPacket = peerZeroRx)
            )
        assertEquals(CallHealthState.CALM, t500.state)

        // t=1950ms (>= 900ms): transitions to UPLINK_DEGRADED with one-shot LINK_PAUSED earcon
        val t950 =
            classifier.evaluate(
                CallHealthSample(nowMs = 1_950L, localVad = true, peerPacket = peerZeroRx)
            )
        assertEquals(CallHealthState.UPLINK_DEGRADED, t950.state)
        assertEquals(CallEarconKind.LINK_PAUSED, t950.earcon)
        assertTrue(t950.hapticTick)
        assertTrue(t950.shouldEnableRed)

        // Continued stall at t=2450ms: stays UPLINK_DEGRADED without repeating earcon
        val t1450 =
            classifier.evaluate(
                CallHealthSample(nowMs = 2_450L, localVad = true, peerPacket = peerZeroRx)
            )
        assertEquals(CallHealthState.UPLINK_DEGRADED, t1450.state)
        assertNull(t1450.earcon)

        // Caller pauses speaking after hearing earcon -> 2 consecutive clean 500ms intervals ->
        // RECOVERED + BACK_ONLINE earcon!
        val peerClean =
            peerZeroRx.copy(
                seq = 2L,
                rxAudioPkts500ms = 25,
                rxLossPermille = 10,
                concealedMs500ms = 0,
            )
        val clean1 =
            classifier.evaluate(
                CallHealthSample(nowMs = 3_000L, localVad = false, peerPacket = peerClean)
            )
        assertEquals(CallHealthState.UPLINK_DEGRADED, clean1.state)
        assertNull(clean1.earcon)

        val clean2 =
            classifier.evaluate(
                CallHealthSample(nowMs = 3_500L, localVad = false, peerPacket = peerClean)
            )
        assertEquals(CallHealthState.RECOVERED, clean2.state)
        assertEquals(CallEarconKind.BACK_ONLINE, clean2.earcon)
        assertTrue(clean2.missedSpeechDurationMs >= 900L)

        // After 3s whisper window -> returns silently to CALM
        val afterWhisper =
            classifier.evaluate(
                CallHealthSample(nowMs = 7_000L, localVad = false, peerPacket = peerClean)
            )
        assertEquals(CallHealthState.CALM, afterWhisper.state)
        assertNull(afterWhisper.earcon)

        // Now verify asymmetric DOWNLINK_DEGRADED when remote speaks and local concealed >= 350ms
        val peerSpeaking = peerClean.copy(seq = 3L, localVad = true)
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(
                    CallHealthSample(
                        nowMs = 10_000L,
                        localVad = false,
                        localConcealedMs500ms = 380,
                        peerPacket = peerSpeaking,
                    )
                )
                .state,
        )
        val downlink =
            classifier.evaluate(
                CallHealthSample(
                    nowMs = 10_950L,
                    localVad = false,
                    localConcealedMs500ms = 380,
                    peerPacket = peerSpeaking,
                )
            )
        assertEquals(CallHealthState.DOWNLINK_DEGRADED, downlink.state)
        assertNull(downlink.earcon)
    }

    @Test
    fun micRouteFaultDetectsZeroPcm800MsAndSilentBtAnomaly6Seconds() {
        val classifier = CallHealthClassifier()

        // Muted zero-PCM must NEVER fault
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(CallHealthSample(nowMs = 1_000L, localMuted = true, zeroPcmFault = true))
                .state,
        )
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(CallHealthSample(nowMs = 2_000L, localMuted = true, zeroPcmFault = true))
                .state,
        )

        // Unmuted zero-PCM for 500ms -> CALM; at 850ms -> MIC_ROUTE_FAULT + MIC_FAULT earcon
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(CallHealthSample(nowMs = 3_000L, localMuted = false, zeroPcmFault = true))
                .state,
        )
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(CallHealthSample(nowMs = 3_500L, localMuted = false, zeroPcmFault = true))
                .state,
        )
        val fault =
            classifier.evaluate(
                CallHealthSample(nowMs = 3_850L, localMuted = false, zeroPcmFault = true)
            )
        assertEquals(CallHealthState.MIC_ROUTE_FAULT, fault.state)
        assertEquals(CallEarconKind.MIC_FAULT, fault.earcon)

        // Silent unmuted BT route > 6s while remote speaks -> MIC_ROUTE_FAULT
        classifier.reset()
        val remoteSpeaking =
            CallHealthPacket(
                localVad = true,
                localMuted = false,
                btRoute = false,
                zeroPcmFault = false,
                seq = 1L,
                echoSeq = 0L,
                rxAudioPkts500ms = 25,
                rxLossPermille = 0,
                concealedMs500ms = 0,
                rttMs = 40,
                sentMonoMs = 1_000L,
            )
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(
                    CallHealthSample(
                        nowMs = 10_000L,
                        localVad = false,
                        localMuted = false,
                        btRoute = true,
                        peerPacket = remoteSpeaking,
                    )
                )
                .state,
        )
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(
                    CallHealthSample(
                        nowMs = 16_000L,
                        localVad = false,
                        localMuted = false,
                        btRoute = true,
                        peerPacket = remoteSpeaking,
                    )
                )
                .state,
        )
        val btAnomaly =
            classifier.evaluate(
                CallHealthSample(
                    nowMs = 16_500L,
                    localVad = false,
                    localMuted = false,
                    btRoute = true,
                    peerPacket = remoteSpeaking,
                )
            )
        assertEquals(CallHealthState.MIC_ROUTE_FAULT, btAnomaly.state)
        assertEquals(CallEarconKind.MIC_FAULT, btAnomaly.earcon)
    }

    @Test
    fun handoffReconnectingAndOfferInstantClipsThresholdsWorkDeterministically() {
        val classifier = CallHealthClassifier()

        // No RTP/health for >= 1200ms triggers HANDOFF_RECONNECTING + ICE restart + LINK_PAUSED
        val handoff =
            classifier.evaluate(CallHealthSample(nowMs = 5_000L, lastMediaOrHealthRxMs = 3_700L))
        assertEquals(CallHealthState.HANDOFF_RECONNECTING, handoff.state)
        assertEquals(CallEarconKind.LINK_PAUSED, handoff.earcon)
        assertTrue(handoff.shouldTriggerIceRestart)

        // Sustained severe loss > 25% (>250 permille) during active speech -> OFFER_INSTANT_CLIPS
        classifier.reset()
        val peerHighLoss =
            CallHealthPacket(
                localVad = false,
                localMuted = false,
                btRoute = false,
                zeroPcmFault = false,
                seq = 1L,
                echoSeq = 1L,
                rxAudioPkts500ms = 18,
                rxLossPermille = 320,
                concealedMs500ms = 120,
                rttMs = 180,
                sentMonoMs = 1_000L,
            )
        assertEquals(
            CallHealthState.CALM,
            classifier
                .evaluate(
                    CallHealthSample(
                        nowMs = 1_000L,
                        localVad = true,
                        localRxLossPermille = 320,
                        peerPacket = peerHighLoss,
                    )
                )
                .state,
        )
        val severeLoss =
            classifier.evaluate(
                CallHealthSample(
                    nowMs = 2_100L,
                    localVad = true,
                    localRxLossPermille = 320,
                    peerPacket = peerHighLoss,
                )
            )
        assertEquals(CallHealthState.OFFER_INSTANT_CLIPS, severeLoss.state)

        // Sustained RTT > 1500ms -> OFFER_INSTANT_CLIPS
        classifier.reset()
        val peerHighRtt = peerHighLoss.copy(rxLossPermille = 10, rttMs = 1_750)
        classifier.evaluate(
            CallHealthSample(
                nowMs = 1_000L,
                localVad = true,
                rttMs = 1_750,
                peerPacket = peerHighRtt,
            )
        )
        assertEquals(
            CallHealthState.OFFER_INSTANT_CLIPS,
            classifier
                .evaluate(
                    CallHealthSample(
                        nowMs = 2_100L,
                        localVad = true,
                        rttMs = 1_750,
                        peerPacket = peerHighRtt,
                    )
                )
                .state,
        )

        // >= 3 stalls within 20 seconds escalates to OFFER_INSTANT_CLIPS
        classifier.reset()
        val clean = peerHighLoss.copy(rxLossPermille = 0, concealedMs500ms = 0, rttMs = 40)
        // Stall 1 at t=1s..2s -> recover
        assertEquals(
            CallHealthState.HANDOFF_RECONNECTING,
            classifier.evaluate(CallHealthSample(nowMs = 1_500L, networkTransition = true)).state,
        )
        classifier.evaluate(CallHealthSample(nowMs = 2_500L, networkTransition = true))
        classifier.evaluate(CallHealthSample(nowMs = 3_000L, peerPacket = clean))
        classifier.evaluate(CallHealthSample(nowMs = 3_500L, peerPacket = clean))
        // Stall 2 at t=7s..8s -> recover
        assertEquals(
            CallHealthState.HANDOFF_RECONNECTING,
            classifier.evaluate(CallHealthSample(nowMs = 7_000L, networkTransition = true)).state,
        )
        classifier.evaluate(CallHealthSample(nowMs = 8_000L, networkTransition = true))
        classifier.evaluate(CallHealthSample(nowMs = 8_500L, peerPacket = clean))
        classifier.evaluate(CallHealthSample(nowMs = 9_000L, peerPacket = clean))
        // Stall 3 at t=12s (3 stalls in 20s window) -> OFFER_INSTANT_CLIPS
        val thirdStall =
            classifier.evaluate(CallHealthSample(nowMs = 12_000L, networkTransition = true))
        assertEquals(CallHealthState.OFFER_INSTANT_CLIPS, thirdStall.state)
    }

    @Test
    fun earconSynthesizerProducesBoundedMinus18Dbfs48kHzMonoPcmForAllKinds() {
        for (kind in CallEarconKind.entries) {
            val samples = CallEarconSynthesizer.synthesize(kind)
            val expectedSamples = (CallEarconSynthesizer.SAMPLE_RATE_HZ * kind.durationMs) / 1000
            assertEquals("Length mismatch for $kind", expectedSamples, samples.size)

            val peak = CallEarconSynthesizer.peakAbs(samples)
            assertTrue("Expected non-zero peak for $kind", peak > 1_000)
            assertTrue("Expected bounded non-clipping peak for $kind (got $peak)", peak < 20_000)

            val rmsDbfs = CallEarconSynthesizer.rmsDbfs(samples)
            assertTrue(
                "Expected RMS near -18 dBFS for $kind (got $rmsDbfs dBFS)",
                rmsDbfs in -20.5..-16.5,
            )

            val leBytes = CallEarconSynthesizer.synthesizeBytesLe(kind)
            assertEquals(samples.size * 2, leBytes.size)
        }
    }

    @Test
    fun callSignalingWireCodecStalenessGuardSdpFecRedMungingAndStateMachine() {
        val callId = UUID.randomUUID().toString()
        val now = 1_765_670_400_000L

        // Offer wire round-trip + 45s staleness guard
        val offer =
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.OFFER,
                sentAtMs = now,
                sdp = sampleSdp,
                preRingWarm = true,
            )
        assertTrue(offer.requiresCallUrgency)
        assertFalse(offer.isSilentOnWire)
        assertEquals(offer, CallSignalPayload.parseJson(offer.encodeJson()))
        assertFalse(offer.isStaleOffer(now + 45_000L))
        assertTrue(offer.isStaleOffer(now + 45_001L))
        assertFalse(offer.isAcceptableAt(now + 46_000L))

        // ICE candidate round-trip
        val ice =
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.ICE,
                sentAtMs = now + 500L,
                ice =
                    IceCandidatePayload(
                        "0",
                        0,
                        "candidate:1 1 UDP 2122252543 192.0.2.1 54321 typ host",
                    ),
            )
        assertFalse(ice.requiresCallUrgency)
        assertTrue(ice.isSilentOnWire)
        assertEquals(ice, CallSignalPayload.parseJson(ice.encodeJson()))

        // Hangup with reason round-trip
        val hangup =
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.HANGUP,
                sentAtMs = now + 10_000L,
                reason = CallEndReason.DECLINED,
            )
        assertEquals(hangup, CallSignalPayload.parseJson(hangup.encodeJson()))

        // Instant clip wire parity with iOS ("clip_data_b64") and nullable sdp_mid on ICE
        val clipSignal =
            CallSignalPayload(
                callId = callId,
                type = CallSignalType.INSTANT_CLIP,
                sentAtMs = now + 12_000L,
                clipId = UUID.randomUUID().toString(),
                clipBase64 = "AQIDBA==",
                clipDurationMs = 2_400,
                clipMime = "audio/mp4",
            )
        val clipJson = clipSignal.encodeJson()
        assertTrue(clipJson.contains("\"clip_data_b64\":\"AQIDBA==\""))
        assertEquals(clipSignal, CallSignalPayload.parseJson(clipJson))
        assertNotNull(
            CallSignalPayload.parseJson(
                """{"version":1,"call_id":"$callId","type":"ice","sent_at_ms":$now,"ice":{"sdp_m_line_index":0,"candidate":"candidate:1 1 UDP 1 192.0.2.1 5000 typ host"}}"""
            )
        )

        // Fault-tolerant rejections: bad version, missing SDP on offer, bad ICE index
        assertNull(
            CallSignalPayload.parseJson(
                offer.encodeJson().replace("\"version\":1", "\"version\":2")
            )
        )
        assertNull(
            CallSignalPayload.parseJson(
                """{"version":1,"call_id":"$callId","type":"offer","sent_at_ms":$now}"""
            )
        )
        assertNull(
            CallSignalPayload.parseJson(
                """{"version":1,"call_id":"$callId","type":"ice","sent_at_ms":$now,"ice":{"sdp_mid":"0","sdp_m_line_index":99,"candidate":"c"}}"""
            )
        )

        // SDP DTLS fingerprint extraction & validation
        assertTrue(SdpAudioPolicy.hasValidDtlsFingerprint(sampleSdp))
        val fps = SdpAudioPolicy.extractDtlsFingerprints(sampleSdp)
        assertEquals(1, fps.size)
        assertEquals("sha-256", fps.first().algorithm)
        assertFalse(SdpAudioPolicy.hasValidDtlsFingerprint(sampleSdp.replace("sha-256", "sha-1")))

        // SDP Opus FEC + ptime=20 baseline policy
        val baseline = SdpAudioPolicy.applyAudioPolicy(sampleSdp, enableRed = false)
        assertTrue(baseline.contains("a=ptime:20\r\n"))
        assertTrue(baseline.contains("useinbandfec=1"))
        assertTrue(baseline.contains("maxaveragebitrate=32000"))

        // Dynamic RFC 2198 RED munging when loss > 3%
        assertFalse(SdpAudioPolicy.shouldEnableRed(3.0))
        assertTrue(SdpAudioPolicy.shouldEnableRed(3.1))
        val withRed = SdpAudioPolicy.applyAudioPolicy(sampleSdp, enableRed = true)
        assertTrue(withRed.contains("a=rtpmap:63 red/48000/2\r\n"))
        assertTrue(withRed.contains("a=fmtp:63 111/111\r\n"))
        assertTrue(withRed.contains("m=audio 9 UDP/TLS/RTP/SAVPF 63 111 "))
        assertTrue(withRed.contains("maxaveragebitrate=48000"))

        // Session state machine + Pre-Ring warm-up mic safety invariant
        var st = CallSessionState.IDLE
        st = CallSessionStateMachine.reduce(st, CallSessionEvent.IncomingOffer(preRingWarm = true))
        assertEquals(CallSessionState.INCOMING_RINGING, st)
        assertTrue(CallSessionStateMachine.isPreRingWarmupState(st))
        assertFalse(CallSessionStateMachine.isMicCaptureAllowed(st))
        assertFalse(CallSessionStateMachine.isRemotePlayoutAllowed(st))

        st = CallSessionStateMachine.reduce(st, CallSessionEvent.LocalAnswer)
        assertEquals(CallSessionState.CONNECTING, st)
        assertTrue(CallSessionStateMachine.isMicCaptureAllowed(st))

        st = CallSessionStateMachine.reduce(st, CallSessionEvent.IceConnected)
        assertEquals(CallSessionState.CONNECTED, st)
        st = CallSessionStateMachine.reduce(st, CallSessionEvent.NetworkHandoff)
        assertEquals(CallSessionState.RECONNECTING, st)
        st = CallSessionStateMachine.reduce(st, CallSessionEvent.SwitchToInstantClips)
        assertEquals(CallSessionState.INSTANT_CLIPS, st)
        st = CallSessionStateMachine.reduce(st, CallSessionEvent.ResumeLiveCall)
        assertEquals(CallSessionState.CONNECTED, st)
        st = CallSessionStateMachine.reduce(st, CallSessionEvent.End(CallEndReason.COMPLETED))
        assertEquals(CallSessionState.ENDED, st)
    }
}
