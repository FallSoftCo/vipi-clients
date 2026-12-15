package co.fallsoft.vipi

import android.Manifest
import android.content.Intent
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallAudioRouter
import co.fallsoft.vipi.media.CallEarconKind
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.IceCandidatePayload
import co.fallsoft.vipi.media.InstantClipRecorderPlayer
import co.fallsoft.vipi.media.VoiceCallEngineListener
import co.fallsoft.vipi.media.WebRtcVoiceEngine
import co.fallsoft.vipi.notifications.PushDelivery
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Real arm64-v8a WebRTC dual-engine loopback, `CallAudioRouter`, `InstantClipRecorderPlayer`, and
 * incoming-call notification / `MainActivity.ACTION_OPEN_CALL` hardware verification on Pixel 6.
 */
class WebRtcAndAudioHardwareDeviceTest {
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val context
        get() = instrumentation.targetContext

    @Before
    fun grantRuntimePermissions() {
        val pkg = context.packageName
        instrumentation.uiAutomation.grantRuntimePermission(pkg, Manifest.permission.RECORD_AUDIO)
        instrumentation.uiAutomation.grantRuntimePermission(
            pkg,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    }

    @Test
    fun realDualEngineLoopbackWebRtcVoiceCallExchangesHealthClipsAndRedRestart() {
        val caller = WebRtcVoiceEngine(context)
        val callee = WebRtcVoiceEngine(context)

        val initialOfferLatch = CountDownLatch(1)
        val initialOffer = AtomicReference<String>()
        val answerLatch = CountDownLatch(1)
        val answer = AtomicReference<String>()
        val callerConnectedLatch = CountDownLatch(1)
        val calleeConnectedLatch = CountDownLatch(1)
        val calleeGotHealthLatch = CountDownLatch(1)
        val calleeHealth = AtomicReference<CallHealthPacket>()
        val callerGotHealthLatch = CountDownLatch(1)
        val callerHealth = AtomicReference<CallHealthPacket>()
        val calleeGotClipLatch = CountDownLatch(1)
        val calleeClipId = AtomicReference<String>()
        val calleeClipBytes = AtomicReference<ByteArray>()
        val calleeClipDuration = AtomicReference<Int>()
        val calleeClipMime = AtomicReference<String>()
        val redIceRestartLatch = CountDownLatch(1)
        val redIceRestartOffer = AtomicReference<String>()
        val calleeIceBeforeAnswer = CopyOnWriteArrayList<IceCandidatePayload>()
        val answeredFlag = AtomicBoolean(false)

        val callerListener =
            object : VoiceCallEngineListener {
                override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) {
                    if (!isIceRestart) {
                        initialOffer.set(sdp)
                        initialOfferLatch.countDown()
                    } else {
                        redIceRestartOffer.set(sdp)
                        redIceRestartLatch.countDown()
                    }
                }

                override fun onLocalAnswerReady(sdp: String) = Unit

                override fun onLocalIceCandidate(candidate: IceCandidatePayload) {
                    callee.addRemoteIceCandidate(candidate)
                }

                override fun onConnectionStateChanged(
                    connected: Boolean,
                    disconnected: Boolean,
                    failed: Boolean,
                ) {
                    if (connected) callerConnectedLatch.countDown()
                }

                override fun onRemoteHealthPacket(packet: CallHealthPacket) {
                    callerHealth.set(packet)
                    callerGotHealthLatch.countDown()
                }

                override fun onRemoteInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) = Unit

                override fun onPreEncoderPcm(
                    bytes: ByteArray,
                    sampleRateHz: Int,
                    channels: Int,
                ) = Unit
            }

        val calleeListener =
            object : VoiceCallEngineListener {
                override fun onLocalOfferReady(sdp: String, isIceRestart: Boolean) = Unit

                override fun onLocalAnswerReady(sdp: String) {
                    answer.set(sdp)
                    answerLatch.countDown()
                }

                override fun onLocalIceCandidate(candidate: IceCandidatePayload) {
                    if (!answeredFlag.get()) {
                        // Track pre-ring ICE candidates gathered while mic & playout stay muted!
                        calleeIceBeforeAnswer += candidate
                    }
                    caller.addRemoteIceCandidate(candidate)
                }

                override fun onConnectionStateChanged(
                    connected: Boolean,
                    disconnected: Boolean,
                    failed: Boolean,
                ) {
                    if (connected) calleeConnectedLatch.countDown()
                }

                override fun onRemoteHealthPacket(packet: CallHealthPacket) {
                    calleeHealth.set(packet)
                    calleeGotHealthLatch.countDown()
                }

                override fun onRemoteInstantClip(
                    clipId: String,
                    bytes: ByteArray,
                    durationMs: Int,
                    mime: String,
                ) {
                    calleeClipId.set(clipId)
                    calleeClipBytes.set(bytes)
                    calleeClipDuration.set(durationMs)
                    calleeClipMime.set(mime)
                    calleeGotClipLatch.countDown()
                }

                override fun onPreEncoderPcm(
                    bytes: ByteArray,
                    sampleRateHz: Int,
                    channels: Int,
                ) = Unit
            }

        try {
            // 1. Caller creates real WebRTC SDP offer with Opus FEC.
            caller.startOutgoingCall(emptyList(), callerListener)
            assertTrue(
                "Caller must produce initial WebRTC offer",
                initialOfferLatch.await(15, TimeUnit.SECONDS),
            )
            val offerSdp = requireNotNull(initialOffer.get())
            assertTrue("Offer must negotiate opus", offerSdp.contains("opus/48000/2", true))
            assertTrue("Offer must negotiate useinbandfec=1", offerSdp.contains("useinbandfec=1"))

            // 2. Callee prepares incoming offer (Pre-Ring ICE warm-up): mic MUST stay disabled,
            //    remote playout MUST stay muted, AND zero outbound ICE candidates may leak before
            //    answerIncomingCall()!
            callee.prepareIncomingOffer(offerSdp, emptyList(), calleeListener)
            val preRingDeadline = System.currentTimeMillis() + 600L
            while (System.currentTimeMillis() < preRingDeadline) {
                assertFalse("Pre-ring mic MUST stay disabled while ringing", callee.isMicEnabled)
                assertTrue(
                    "Pre-ring remote playout MUST stay muted while ringing",
                    callee.isRemotePlayoutMuted,
                )
                assertTrue(
                    "Pre-ring callee MUST NOT leak outbound ICE candidates before answer",
                    calleeIceBeforeAnswer.isEmpty(),
                )
                Thread.sleep(25L)
            }
            assertFalse("Pre-ring mic MUST remain disabled before answer", callee.isMicEnabled)
            assertTrue(
                "Pre-ring remote playout MUST remain muted before answer",
                callee.isRemotePlayoutMuted,
            )
            assertTrue(
                "Pre-ring callee MUST NOT leak outbound ICE candidates before answer",
                calleeIceBeforeAnswer.isEmpty(),
            )

            // 3. Callee answers -> unmutes audio and emits cached/warmed SDP answer.
            answeredFlag.set(true)
            callee.answerIncomingCall()
            assertTrue(
                "Callee must emit SDP answer after answerIncomingCall()",
                answerLatch.await(15, TimeUnit.SECONDS),
            )
            val answerSdp = requireNotNull(answer.get())
            caller.applyRemoteAnswer(answerSdp)

            // 4. Wait for real DTLS-SRTP + ICE loopback connection on both engines!
            assertTrue(
                "Caller ICE/DTLS must connect on Pixel 6 loopback",
                callerConnectedLatch.await(15, TimeUnit.SECONDS),
            )
            assertTrue(
                "Callee ICE/DTLS must connect on Pixel 6 loopback",
                calleeConnectedLatch.await(15, TimeUnit.SECONDS),
            )
            assertTrue("Callee mic must be enabled after answering", callee.isMicEnabled)
            assertFalse(
                "Callee remote playout must be unmuted after answering",
                callee.isRemotePlayoutMuted,
            )

            // 5. Wait for both SCTP DataChannels (vipi-health & vipi-clips) to open and exchange
            //    real 24-byte CallHealthPacket bidirectionally + real Instant Clip payload!
            val outgoingPacket =
                CallHealthPacket(
                    localVad = true,
                    localMuted = false,
                    btRoute = false,
                    zeroPcmFault = false,
                    seq = 42L,
                    echoSeq = 0L,
                    rxAudioPkts500ms = 24,
                    rxLossPermille = 15,
                    concealedMs500ms = 20,
                    rttMs = 32,
                    sentMonoMs = 123_456L,
                )
            val returnPacket =
                CallHealthPacket(
                    localVad = false,
                    localMuted = true,
                    btRoute = false,
                    zeroPcmFault = false,
                    seq = 7L,
                    echoSeq = 42L,
                    rxAudioPkts500ms = 25,
                    rxLossPermille = 0,
                    concealedMs500ms = 0,
                    rttMs = 18,
                    sentMonoMs = 654_321L,
                )
            val channelDeadline = System.currentTimeMillis() + 10_000L
            while (
                (!caller.isClipsChannelOpen || !callee.isClipsChannelOpen) &&
                    System.currentTimeMillis() < channelDeadline
            ) {
                Thread.sleep(30L)
            }
            assertTrue("Caller vipi-clips DataChannel must open", caller.isClipsChannelOpen)
            assertTrue("Callee vipi-clips DataChannel must open", callee.isClipsChannelOpen)

            assertTrue(
                "Caller must send 24-byte health packet",
                caller.sendHealthPacket(outgoingPacket),
            )
            assertTrue(
                "Callee must send 24-byte health packet",
                callee.sendHealthPacket(returnPacket),
            )
            assertTrue(
                "Callee must receive caller's 24-byte vipi-health packet",
                calleeGotHealthLatch.await(10, TimeUnit.SECONDS),
            )
            assertTrue(
                "Caller must receive callee's 24-byte vipi-health packet",
                callerGotHealthLatch.await(10, TimeUnit.SECONDS),
            )
            assertEquals(outgoingPacket, calleeHealth.get())
            assertEquals(returnPacket, callerHealth.get())

            val syntheticClipPayload = ByteArray(128) { idx -> ((idx * 17) and 0xFF).toByte() }
            assertTrue(
                "Caller must send instant clip over vipi-clips DataChannel",
                caller.sendInstantClip("clip-loop-1", syntheticClipPayload, 1_500, "audio/mp4"),
            )
            assertTrue(
                "Callee must receive instant clip over vipi-clips DataChannel",
                calleeGotClipLatch.await(10, TimeUnit.SECONDS),
            )
            assertEquals("clip-loop-1", calleeClipId.get())
            assertArrayEquals(syntheticClipPayload, calleeClipBytes.get())
            assertEquals(1_500, calleeClipDuration.get())
            assertEquals("audio/mp4", calleeClipMime.get())

            // 6. Verify setRedEnabled(true) triggers silent ICE_RESTART renegotiation offer!
            caller.setRedEnabled(true)
            assertTrue(
                "setRedEnabled(true) on stable connected PeerConnection must emit ICE_RESTART offer",
                redIceRestartLatch.await(10, TimeUnit.SECONDS),
            )
            assertTrue(caller.isRedEnabled)
            assertNotNull(redIceRestartOffer.get())
            assertTrue(redIceRestartOffer.get()!!.contains("m=audio"))
        } finally {
            caller.close()
            callee.close()
        }
    }

    @Test
    fun realCallAudioRouterLifecycleRestoresModeNormal() {
        val audioManager = context.getSystemService(AudioManager::class.java)
        val router = CallAudioRouter(context)
        val routeUpdates = CopyOnWriteArrayList<CallAudioRouteState>()
        try {
            router.activateForCall(onRouteChanged = { state -> routeUpdates += state })
            assertEquals(AudioManager.MODE_IN_COMMUNICATION, audioManager.mode)
            assertTrue(routeUpdates.isNotEmpty())

            router.setSpeakerEnabled(true)
            router.setSpeakerEnabled(false)
            router.switchToPhoneMic()
            router.selectRoute(CallAudioRoute.EARPIECE)

            // Exercise real PCM frame inspector (speech + zero-PCM fault detection).
            val zeroFrame = ByteArray(1_600) // 50ms @ 16kHz mono
            repeat(18) { router.onPreEncoderPcm(zeroFrame, 16_000, 1, muted = false) }
            assertTrue(
                "18x50ms silent frames must flag zeroPcmFault",
                router.pcmSnapshot.zeroPcmFault,
            )
            router.switchToPhoneMic()
            assertFalse(
                "switchToPhoneMic() must reset zeroPcmFault",
                router.pcmSnapshot.zeroPcmFault,
            )

            // Synthesize & play real AudioTrack earcon.
            router.playEarcon(CallEarconKind.BACK_ONLINE, haptic = false)
            Thread.sleep(200L)
        } finally {
            router.release()
        }
        assertEquals(
            "CallAudioRouter.release() must restore AudioManager.MODE_NORMAL",
            AudioManager.MODE_NORMAL,
            audioManager.mode,
        )
    }

    @Test
    fun realInstantClipRecorderPlayerCreatesPlaysAndCleansTempFiles() {
        val clipDir = File(context.cacheDir, "call-instant-clips")
        clipDir.deleteRecursively()
        val player = InstantClipRecorderPlayer(context)
        try {
            // Synthesize a real valid ~0.4s AAC .m4a clip via Android MediaCodec + MediaMuxer so
            // playback is 100% deterministic even in a silent room.
            val m4aBytes = synthesizeValidAacM4aBytes(durationMs = 450)
            assertTrue(
                m4aBytes.isNotEmpty() && m4aBytes.size <= InstantClipRecorderPlayer.MAX_CLIP_BYTES
            )

            // Also verify real MediaRecorder start/stop lifecycle with RECORD_AUDIO granted.
            if (player.startRecording()) {
                Thread.sleep(350L)
                val recorded = player.stopRecording(keep = true)
                assertNotNull("Real Pixel 6 MediaRecorder must produce an instant clip", recorded)
                assertTrue(recorded!!.bytes.isNotEmpty())
                assertEquals("audio/mp4", recorded.mime)
            }

            val completedSlow = CountDownLatch(1)
            player.playClip(m4aBytes, slowSpeed = true) { completedSlow.countDown() }
            assertTrue(
                "InstantClipRecorderPlayer must finish 0.75x playback",
                completedSlow.await(8, TimeUnit.SECONDS),
            )

            val completedNormal = CountDownLatch(1)
            player.playClip(m4aBytes, slowSpeed = false) { completedNormal.countDown() }
            assertTrue(
                "InstantClipRecorderPlayer must finish 1.0x playback",
                completedNormal.await(8, TimeUnit.SECONDS),
            )
        } finally {
            player.release()
        }
        val leftover = clipDir.listFiles().orEmpty().filter { it.isFile }
        assertTrue(
            "InstantClipRecorderPlayer.release() must leave zero temp files, found: $leftover",
            leftover.isEmpty(),
        )
    }

    @Test
    fun incomingCallNotificationAndMainActivityOpenCallIntentRouteCleanly() {
        val account = "user_call_intent_${UUID.randomUUID().toString().take(8)}"
        val callId = "call-${UUID.randomUUID()}"

        // PushDelivery.notifyIncomingCall & clearIncomingCall must execute cleanly with
        // POST_NOTIFICATIONS granted on API 36.
        assertTrue(PushDelivery.permissionGranted(context))
        PushDelivery.notifyIncomingCall(context, account, callId)
        PushDelivery.clearIncomingCall(context)

        // Launch MainActivity with ACTION_OPEN_CALL and verify clean handling without crash.
        val openCallIntent =
            Intent(context, MainActivity::class.java)
                .setAction(PushDelivery.ACTION_OPEN_CALL)
                .putExtra("notification_account", account)
                .putExtra("notification_call_id", callId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        ActivityScenario.launch<MainActivity>(openCallIntent).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(PushDelivery.ACTION_OPEN_CALL, activity.intent.action)
                assertEquals(callId, activity.intent.getStringExtra("notification_call_id"))
            }
        }
    }

    companion object {
        internal fun synthesizeValidAacM4aBytes(
            durationMs: Int = 500,
            sampleRate: Int = 24_000,
        ): ByteArray {
            val tmp = File.createTempFile("vipi-test-aac-", ".m4a")
            val format =
                MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                    setInteger(
                        MediaFormat.KEY_AAC_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, 24_000)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                }
            val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            val muxer = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            var muxerStarted = false
            var trackIndex = -1
            try {
                encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoder.start()
                val totalSamples = (sampleRate * durationMs) / 1000
                var emittedSamples = 0
                var inputDone = false
                var outputDone = false
                val info = MediaCodec.BufferInfo()

                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = encoder.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = encoder.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            if (emittedSamples >= totalSamples) {
                                encoder.queueInputBuffer(
                                    inIdx,
                                    0,
                                    0,
                                    (emittedSamples * 1_000_000L) / sampleRate,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputDone = true
                            } else {
                                val chunkSamples =
                                    minOf(1024, totalSamples - emittedSamples, inBuf.capacity() / 2)
                                val pcm =
                                    ByteBuffer.allocate(chunkSamples * 2)
                                        .order(ByteOrder.LITTLE_ENDIAN)
                                for (i in 0 until chunkSamples) {
                                    val t = (emittedSamples + i).toDouble() / sampleRate.toDouble()
                                    val s = (sin(2.0 * PI * 440.0 * t) * 16_000.0).toInt().toShort()
                                    pcm.putShort(s)
                                }
                                inBuf.put(pcm.array())
                                val ptsUs = (emittedSamples * 1_000_000L) / sampleRate
                                emittedSamples += chunkSamples
                                encoder.queueInputBuffer(inIdx, 0, chunkSamples * 2, ptsUs, 0)
                            }
                        }
                    }
                    val outIdx = encoder.dequeueOutputBuffer(info, 10_000L)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        trackIndex = muxer.addTrack(encoder.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val outBuf = encoder.getOutputBuffer(outIdx)!!
                        if (
                            (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                info.size > 0 &&
                                muxerStarted
                        ) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, outBuf, info)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
                if (muxerStarted) muxer.stop()
                return tmp.readBytes()
            } finally {
                runCatching { encoder.stop() }
                runCatching { encoder.release() }
                runCatching { muxer.release() }
                tmp.delete()
            }
        }
    }
}
