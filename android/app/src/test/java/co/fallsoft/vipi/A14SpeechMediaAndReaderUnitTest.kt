package co.fallsoft.vipi

import android.content.Context
import android.content.ContextWrapper
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import co.fallsoft.vipi.chat.classifyTerminalDraftFailure
import co.fallsoft.vipi.chat.terminalSendState
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.ImmersionWebViewCallbacks
import co.fallsoft.vipi.immersion.PhotoTextOcrProgress
import co.fallsoft.vipi.immersion.PhotoTextRecognizer
import co.fallsoft.vipi.immersion.wrapDynamicWebViewCallbacks
import co.fallsoft.vipi.media.AndroidOfflineVoiceTranscriber
import co.fallsoft.vipi.media.MediaMetadataStripper
import co.fallsoft.vipi.media.applyVoiceNoteRouteGuarded
import co.fallsoft.vipi.media.teardownMicCapture
import co.fallsoft.vipi.speech.NeuralSpeech
import co.fallsoft.vipi.speech.NeuralVoiceCatalog
import co.fallsoft.vipi.speech.NeuralVoiceSpec
import co.fallsoft.vipi.speech.NeuralVoiceStore
import co.fallsoft.vipi.speech.PcmAudioTrackOps
import co.fallsoft.vipi.speech.PcmSpeechPlayer
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.speech.SpeechPrewarmQueue
import co.fallsoft.vipi.speech.readCachedPcmWaveOrPurgeCorrupt
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class A14SpeechMediaAndReaderUnitTest {
    private class FakeCacheContext(private val root: File) : ContextWrapper(null) {
        private val cache = File(root, "cache").apply { mkdirs() }
        private val noBackup = File(root, "no_backup").apply { mkdirs() }

        override fun getApplicationContext(): Context = this

        override fun getCacheDir(): File = cache

        override fun getNoBackupFilesDir(): File = noBackup
    }

    private class FakeAudioTrackOps(
        override val sampleRate: Int = 24_000,
        private val blockFirstWrite: CountDownLatch? = null,
        private val firstWriteEntered: CountDownLatch? = null,
    ) : PcmAudioTrackOps {
        override val state: Int = AudioTrack.STATE_INITIALIZED
        @Volatile override var playState: Int = AudioTrack.PLAYSTATE_STOPPED
        @Volatile override var playbackHeadPosition: Int = 0
        @Volatile override var underrunCount: Int = 0

        val stopCalls = AtomicInteger(0)
        val releaseCalls = AtomicInteger(0)
        val headReadThreads = mutableListOf<Thread>()
        val stopThreads = mutableListOf<Thread>()
        val releaseThreads = mutableListOf<Thread>()
        private val writeCount = AtomicInteger(0)

        override fun setPlaybackParams(params: PlaybackParams) = Unit

        override fun writeBlocking(data: ByteArray, offset: Int, count: Int): Int {
            if (writeCount.incrementAndGet() == 1) {
                firstWriteEntered?.countDown()
                blockFirstWrite?.await(5, TimeUnit.SECONDS)
            }
            return count
        }

        override fun play() {
            playState = AudioTrack.PLAYSTATE_PLAYING
        }

        override fun pause() {
            playState = AudioTrack.PLAYSTATE_PAUSED
        }

        override fun flush() = Unit

        override fun stop() {
            stopCalls.incrementAndGet()
            synchronized(stopThreads) { stopThreads += Thread.currentThread() }
            playState = AudioTrack.PLAYSTATE_STOPPED
        }

        override fun release() {
            releaseCalls.incrementAndGet()
            synchronized(releaseThreads) { releaseThreads += Thread.currentThread() }
        }
    }

    @Test
    fun privateSpeechCacheEraseRunsOutsideGateDispatchesMainAndClearsPoolAfterLeases() =
        runBlocking {
            val root = Files.createTempDirectory("a14-speech-cache-").toFile()
            val ctx = FakeCacheContext(root)
            val prevRunner = PrivateSpeechCache.mainThreadRunner
            val prevClear = PrivateSpeechCache.clearPoolAction
            val events = mutableListOf<String>()
            val pendingMain = mutableListOf<() -> Unit>()
            val gateHeldDuringFileLease = AtomicBoolean(true)
            val gateHeldDuringMainDispatch = AtomicBoolean(true)
            val gateHeldDuringMainCallback = AtomicBoolean(true)

            PrivateSpeechCache.mainThreadRunner = { action ->
                gateHeldDuringMainDispatch.set(PrivateSpeechCache.isGateHeldForTest())
                pendingMain += action
            }
            PrivateSpeechCache.clearPoolAction = {
                assertFalse(PrivateSpeechCache.isGateHeldForTest())
                events += "clear_pool"
            }

            val fileLease =
                PrivateSpeechCache.register(ctx, files = true, dispatchOnMain = false) {
                    gateHeldDuringFileLease.set(PrivateSpeechCache.isGateHeldForTest())
                    events += "close_file_lease"
                }
            val uiLease =
                PrivateSpeechCache.register(ctx, files = false, dispatchOnMain = true) {
                    gateHeldDuringMainCallback.set(PrivateSpeechCache.isGateHeldForTest())
                    events += "close_ui_lease"
                }
            val began = CountDownLatch(1)
            val trackedJob =
                async(Dispatchers.Default) {
                    fileLease.track {
                        fileLease.access { File(it, "sample.wav").writeText("private") }
                        began.countDown()
                        awaitCancellation()
                    }
                }
            try {
                assertTrue(began.await(5, TimeUnit.SECONDS))
                PrivateSpeechCache.erase(ctx)
                assertFalse(File(ctx.cacheDir, "vipi-speech").exists())
                assertFalse(gateHeldDuringFileLease.get())
                assertFalse(gateHeldDuringMainDispatch.get())
                assertEquals(listOf("close_file_lease", "clear_pool"), events)
                assertEquals(1, pendingMain.size)
                pendingMain.removeAt(0).invoke()
                assertFalse(gateHeldDuringMainCallback.get())
                assertEquals(listOf("close_file_lease", "clear_pool", "close_ui_lease"), events)

                try {
                    trackedJob.await()
                    fail("Tracked job should be cancelled on erase")
                } catch (_: CancellationException) {}

                try {
                    fileLease.access { it.exists() }
                    fail("Closed lease must reject access")
                } catch (_: CancellationException) {}
            } finally {
                trackedJob.cancel()
                fileLease.close()
                uiLease.close()
                PrivateSpeechCache.mainThreadRunner = prevRunner
                PrivateSpeechCache.clearPoolAction = prevClear
                root.deleteRecursively()
            }
        }

    @Test
    fun privateSpeechCacheEraseStillClearsPoolWhenInvalidateThrows() {
        val root = Files.createTempDirectory("a14-speech-throw-").toFile()
        val ctx = FakeCacheContext(root)
        val prevClear = PrivateSpeechCache.clearPoolAction
        val cleared = AtomicBoolean(false)
        PrivateSpeechCache.clearPoolAction = { cleared.set(true) }
        val lease =
            PrivateSpeechCache.register(ctx, files = true) {
                throw IllegalStateException("boom")
            }
        try {
            val thrown = runCatching { PrivateSpeechCache.erase(ctx) }.exceptionOrNull()
            assertTrue(thrown is IllegalStateException)
            assertTrue("Pool must still clear in finally", cleared.get())
        } finally {
            lease.close()
            PrivateSpeechCache.clearPoolAction = prevClear
            root.deleteRecursively()
        }
    }

    @Test
    fun pcmSpeechPlayerIoOwnerExclusivelyStopsAndReleasesWhileOtherThreadRequestsStop() {
        val blockWrite = CountDownLatch(1)
        val writeEntered = CountDownLatch(1)
        val ops = FakeAudioTrackOps(blockFirstWrite = blockWrite, firstWriteEntered = writeEntered)
        val player =
            PcmSpeechPlayer(
                rate = 24_000,
                channels = 1,
                minimum = 128,
                track = ops,
            )
        val ownerThreadRef = AtomicReference<Thread>()
        val ioOutcome = AtomicReference<Throwable?>()
        val ioThread =
            Thread(
                {
                    ownerThreadRef.set(Thread.currentThread())
                    try {
                        runBlocking {
                            player.useOnOwnerThread {
                                player.append(PcmWave(24_000, 1, ByteArray(256))) {}
                            }
                        }
                    } catch (t: Throwable) {
                        ioOutcome.set(t)
                    }
                },
                "fake-io-audio-owner",
            )
        ioThread.start()
        assertTrue(writeEntered.await(5, TimeUnit.SECONDS))

        // Calling requestStop() and close() while IO is blocked in writeBlocking must NOT invoke
        // stop() or release() on the caller thread.
        player.requestStop()
        player.close()
        assertEquals(0, ops.stopCalls.get())
        assertEquals(0, ops.releaseCalls.get())

        blockWrite.countDown()
        ioThread.join(5_000L)
        assertFalse("IO owner thread must finish cleanly", ioThread.isAlive)
        assertTrue(ioOutcome.get() is CancellationException)
        assertEquals(1, ops.releaseCalls.get())
        assertEquals(listOf(ownerThreadRef.get()), ops.releaseThreads)

        // Closing before owner enters releases once and rejects later owner entry.
        val opsBefore = FakeAudioTrackOps()
        val unstarted = PcmSpeechPlayer(24_000, 1, 128, opsBefore)
        unstarted.close()
        unstarted.close()
        assertEquals(1, opsBefore.releaseCalls.get())
        val enteredAfterClose = runCatching {
            runBlocking { unstarted.useOnOwnerThread {} }
        }
            .exceptionOrNull()
        assertTrue(enteredAfterClose is CancellationException)
    }

    @Test
    fun voiceNoteApplyRouteIsNoOpDuringVoiceCallWhileReleasingWakeLock() {
        var entered = 0
        var exited = 0
        var resetOnly = 0
        var acquiredWake = 0
        var releasedWake = 0

        applyVoiceNoteRouteGuarded(
            earpiece = false,
            wasRoutedEarpiece = true,
            voiceCallActive = true,
            onEnterEarpiece = { entered++ },
            onExitEarpiece = { exited++ },
            onResetFlagOnly = { resetOnly++ },
            onAcquireWakeLock = { acquiredWake++ },
            onReleaseWakeLock = { releasedWake++ },
        )
        assertEquals(0, entered)
        assertEquals(0, exited)
        assertEquals(1, resetOnly)
        assertEquals(0, acquiredWake)
        assertEquals(1, releasedWake)

        applyVoiceNoteRouteGuarded(
            earpiece = true,
            wasRoutedEarpiece = false,
            voiceCallActive = true,
            onEnterEarpiece = { entered++ },
            onExitEarpiece = { exited++ },
            onResetFlagOnly = { resetOnly++ },
            onAcquireWakeLock = { acquiredWake++ },
            onReleaseWakeLock = { releasedWake++ },
        )
        assertEquals(0, entered)
        assertEquals(0, acquiredWake)
        assertEquals(2, releasedWake)

        applyVoiceNoteRouteGuarded(
            earpiece = true,
            wasRoutedEarpiece = false,
            voiceCallActive = false,
            onEnterEarpiece = { entered++ },
            onExitEarpiece = { exited++ },
            onResetFlagOnly = { resetOnly++ },
            onAcquireWakeLock = { acquiredWake++ },
            onReleaseWakeLock = { releasedWake++ },
        )
        assertEquals(1, entered)
        assertEquals(1, acquiredWake)

        applyVoiceNoteRouteGuarded(
            earpiece = false,
            wasRoutedEarpiece = true,
            voiceCallActive = false,
            onEnterEarpiece = { entered++ },
            onExitEarpiece = { exited++ },
            onResetFlagOnly = { resetOnly++ },
            onAcquireWakeLock = { acquiredWake++ },
            onReleaseWakeLock = { releasedWake++ },
        )
        assertEquals(1, exited)
        assertEquals(3, releasedWake)
    }

    @Test
    fun localSpeechPurgesCorruptCacheOnlyAndPreservesOnTransientIoOrCancel() = runBlocking {
        val dir = Files.createTempDirectory("a14-local-speech-").toFile()
        try {
            val corruptWav = File(dir, "abc.wav").apply { writeBytes(ByteArray(64) { 0x11 }) }
            val corruptSidecar = File(dir, "abc.wav.json").apply { writeText("{}") }
            val purged = readCachedPcmWaveOrPurgeCorrupt(corruptWav)
            assertNull(purged)
            assertFalse(corruptWav.exists())
            assertFalse(corruptSidecar.exists())

            val validWav = File(dir, "ok.wav")
            val validSidecar = File(dir, "ok.wav.json").apply { writeText("{}") }
            PcmWave(24_000, 1, ByteArray(480) { 3 }).write(validWav)

            val ioError = runCatching {
                readCachedPcmWaveOrPurgeCorrupt(
                    file = validWav,
                    readWave = { throw IOException("transient EIO") },
                )
            }
                .exceptionOrNull()
            assertTrue(ioError is IOException)
            assertTrue("Valid cache MUST survive transient IOException", validWav.exists())
            assertTrue(validSidecar.exists())

            val secError = runCatching {
                readCachedPcmWaveOrPurgeCorrupt(
                    file = validWav,
                    readWave = { throw SecurityException("permission glitch") },
                )
            }
                .exceptionOrNull()
            assertTrue(secError is SecurityException)
            assertTrue("Valid cache MUST survive SecurityException", validWav.exists())

            val cancelError = runCatching {
                readCachedPcmWaveOrPurgeCorrupt(
                    file = validWav,
                    readWave = { throw CancellationException("cancelled") },
                )
            }
                .exceptionOrNull()
            assertTrue(cancelError is CancellationException)
            assertTrue("Valid cache MUST survive CancellationException", validWav.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun neuralSpeechTriStateSelfHealResetsOnlyOnExplicitMismatch() = runBlocking {
        val resets = AtomicInteger(0)
        val checks = AtomicInteger(0)

        // Explicit false -> reset pack and rethrow original error.
        val mismatchErr = runCatching {
            NeuralSpeech.handleModelLoadFailure(
                error = IllegalStateException("corrupt model"),
                verifyIntegrity = {
                    checks.incrementAndGet()
                    false
                },
                resetCorruptPack = { resets.incrementAndGet() },
            )
        }
            .exceptionOrNull()
        assertTrue(mismatchErr is IllegalStateException)
        assertEquals(1, resets.get())

        // Intact true -> preserve pack.
        val intactErr = runCatching {
            NeuralSpeech.handleModelLoadFailure(
                error = IllegalStateException("runtime init failed"),
                verifyIntegrity = { true },
                resetCorruptPack = { resets.incrementAndGet() },
            )
        }
            .exceptionOrNull()
        assertTrue(intactErr is IllegalStateException)
        assertEquals(1, resets.get())

        // Transient null -> preserve pack.
        val transientErr = runCatching {
            NeuralSpeech.handleModelLoadFailure(
                error = IOException("storage busy"),
                verifyIntegrity = { null },
                resetCorruptPack = { resets.incrementAndGet() },
            )
        }
            .exceptionOrNull()
        assertTrue(transientErr is IOException)
        assertEquals(1, resets.get())

        // CancellationException -> never verify or delete.
        val beforeChecks = checks.get()
        val cancelErr = runCatching {
            NeuralSpeech.handleModelLoadFailure(
                error = CancellationException("cancelled"),
                verifyIntegrity = {
                    checks.incrementAndGet()
                    false
                },
                resetCorruptPack = { resets.incrementAndGet() },
            )
        }
            .exceptionOrNull()
        assertTrue(cancelErr is CancellationException)
        assertEquals(beforeChecks, checks.get())
        assertEquals(1, resets.get())

        // Direct filesystem tri-state test on NeuralVoiceStore.verifyPackDirectoryIntegrity.
        val root = Files.createTempDirectory("a14-neural-store-").toFile()
        try {
            val neuralRoot = File(root, "speech/neural")
            val voiceDir = File(neuralRoot, "en-test").apply { mkdirs() }
            val modelBytes = "fake-onnx-model-bytes".toByteArray()
            val configBytes = """{"audio":{"sample_rate":22050}}""".toByteArray()
            val modelFile = File(voiceDir, "model.onnx").apply { writeBytes(modelBytes) }
            val configFile = File(voiceDir, "model.onnx.json").apply { writeBytes(configBytes) }
            val modelSha = VerifiedFileDownloader.sha256Hex(modelFile)
            val configSha = VerifiedFileDownloader.sha256Hex(configFile)
            val markerFile =
                File(voiceDir, "verified.sha256").apply { writeText("$modelSha:$configSha") }
            val spec =
                NeuralVoiceSpec(
                    language = "en",
                    id = "en-test",
                    phonemeType = "rule_ipa",
                    sampleRate = 22_050,
                    onnxPath = "en/model.onnx",
                    onnxBytes = modelBytes.size.toLong(),
                    onnxSha256 = modelSha,
                    configPath = "en/model.onnx.json",
                    configBytes = configBytes.size.toLong(),
                    configSha256 = configSha,
                    license = "MIT",
                )
            assertEquals(
                true,
                NeuralVoiceStore.verifyPackDirectoryIntegrity(neuralRoot, voiceDir, spec),
            )
            assertNull(
                NeuralVoiceStore.verifyPackDirectoryIntegrity(neuralRoot, voiceDir, spec) {
                    throw IOException("EIO")
                }
            )
            assertNull(
                NeuralVoiceStore.verifyPackDirectoryIntegrity(neuralRoot, voiceDir, spec) {
                    throw SecurityException("denied")
                }
            )

            // Same length, flipped byte -> explicit false (SHA-256 mismatch).
            modelFile.writeBytes(
                modelBytes.copyOf().apply { this[0] = (this[0].toInt() xor 1).toByte() }
            )
            assertEquals(
                false,
                NeuralVoiceStore.verifyPackDirectoryIntegrity(neuralRoot, voiceDir, spec),
            )

            // Restored model, bad marker -> explicit false.
            modelFile.writeBytes(modelBytes)
            markerFile.writeText("wrong:marker")
            assertEquals(
                false,
                NeuralVoiceStore.verifyPackDirectoryIntegrity(neuralRoot, voiceDir, spec),
            )

            // Restored marker, wrong size -> explicit false.
            markerFile.writeText("$modelSha:$configSha")
            configFile.writeBytes(configBytes + byteArrayOf(0))
            assertEquals(
                false,
                NeuralVoiceStore.verifyPackDirectoryIntegrity(neuralRoot, voiceDir, spec),
            )

            // Missing model -> explicit false.
            configFile.writeBytes(configBytes)
            assertTrue(modelFile.delete())
            assertEquals(
                false,
                NeuralVoiceStore.verifyPackDirectoryIntegrity(neuralRoot, voiceDir, spec),
            )
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun mediaMetadataStripperCapsPngAt2048AndPhotosAt2560PreservingAspect() {
        assertEquals(
            2048 to 2048,
            MediaMetadataStripper.targetDecodedDimensions(4096, 4096, "image/png"),
        )
        assertEquals(
            2048 to 1024,
            MediaMetadataStripper.targetDecodedDimensions(4096, 2048, "image/PNG"),
        )
        assertEquals(
            2560 to 2560,
            MediaMetadataStripper.targetDecodedDimensions(4096, 4096, "image/jpeg"),
        )
        assertEquals(
            1600 to 1200,
            MediaMetadataStripper.targetDecodedDimensions(1600, 1200, "image/png"),
        )
    }

    @Test
    fun transcriberDecodesPcmFloatAndPcm8BitSineWaveWithoutStatic() {
        val frames = 1600 // 100 ms @ 16 kHz
        val freq = 440.0
        val pcm16Buf = ByteBuffer.allocate(frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        val pcmFloatBuf = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        val pcm8Buf = ByteBuffer.allocate(frames)
        for (i in 0 until frames) {
            val s = 0.75 * sin(2.0 * Math.PI * freq * i / 16_000.0)
            pcm16Buf.putShort((s * 32767.0).roundToInt().toShort())
            pcmFloatBuf.putFloat(s.toFloat())
            pcm8Buf.put(((s * 128.0 + 128.0).roundToInt().coerceIn(0, 255)).toByte())
        }
        pcm16Buf.flip()
        pcmFloatBuf.flip()
        pcm8Buf.flip()

        val refOut = ByteArrayOutputStream()
        val floatOut = ByteArrayOutputStream()
        val eightOut = ByteArrayOutputStream()

        assertFalse(
            AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
                pcm16Buf,
                pcm16Buf.remaining(),
                16_000,
                1,
                refOut,
                pcmEncoding = AudioFormat.ENCODING_PCM_16BIT,
            )
        )
        assertFalse(
            AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
                pcmFloatBuf,
                pcmFloatBuf.remaining(),
                16_000,
                1,
                floatOut,
                pcmEncoding = AudioFormat.ENCODING_PCM_FLOAT,
            )
        )
        assertFalse(
            AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
                pcm8Buf,
                pcm8Buf.remaining(),
                16_000,
                1,
                eightOut,
                pcmEncoding = AudioFormat.ENCODING_PCM_8BIT,
            )
        )

        val refShorts = ShortArray(frames)
        val floatShorts = ShortArray(frames)
        val eightShorts = ShortArray(frames)
        ByteBuffer.wrap(refOut.toByteArray())
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(refShorts)
        ByteBuffer.wrap(floatOut.toByteArray())
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(floatShorts)
        ByteBuffer.wrap(eightOut.toByteArray())
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(eightShorts)

        for (i in 0 until frames) {
            assertTrue(
                "Float sample $i diverged: ref=${refShorts[i]} float=${floatShorts[i]}",
                abs(refShorts[i] - floatShorts[i]) <= 1,
            )
            assertTrue(
                "8-bit sample $i diverged: ref=${refShorts[i]} u8=${eightShorts[i]}",
                abs(refShorts[i] - eightShorts[i]) <= 300,
            )
        }

        // Non-finite float samples clamp cleanly to 0 without throwing.
        val nonFinite = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        nonFinite
            .putFloat(Float.NaN)
            .putFloat(Float.POSITIVE_INFINITY)
            .putFloat(Float.NEGATIVE_INFINITY)
        nonFinite.flip()
        val nfOut = ByteArrayOutputStream()
        AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
            nonFinite,
            nonFinite.remaining(),
            16_000,
            1,
            nfOut,
            pcmEncoding = AudioFormat.ENCODING_PCM_FLOAT,
        )
        val nfShorts = ShortArray(3)
        ByteBuffer.wrap(nfOut.toByteArray())
            .order(ByteOrder.LITTLE_ENDIAN)
            .asShortBuffer()
            .get(nfShorts)
        assertEquals(0, nfShorts[0].toInt())
        assertEquals(Short.MAX_VALUE.toInt(), nfShorts[1].toInt())
        assertEquals(-32767, nfShorts[2].toInt())

        val unsupportedErr = runCatching {
            AndroidOfflineVoiceTranscriber.appendDownsampledMono16k(
                ByteBuffer.allocate(16),
                16,
                16_000,
                1,
                ByteArrayOutputStream(),
                pcmEncoding = 999,
            )
        }
            .exceptionOrNull()
        assertTrue(unsupportedErr is IllegalArgumentException)
        assertTrue(AndroidOfflineVoiceTranscriber.SUPPORT_PROBE_TIMEOUT_MS >= 5_000L)
    }

    @Test
    fun micCaptureTeardownReleasesRecorderAndFocusEvenWhenUnregisterThrows() {
        var stopped = false
        var released = false
        var abandoned = false
        val ok =
            teardownMicCapture(
                unregisterCallback = { throw IllegalStateException("binder dead") },
                stopRecorder = { stopped = true },
                releaseRecorder = { released = true },
                abandonFocus = { abandoned = true },
                hasRecorder = true,
            )
        assertTrue(ok)
        assertTrue(stopped)
        assertTrue(released)
        assertTrue(abandoned)

        var releasedAfterStopThrow = false
        var abandonedAfterStopThrow = false
        val failed =
            teardownMicCapture(
                unregisterCallback = { throw RuntimeException("unregister fail") },
                stopRecorder = { throw RuntimeException("stop fail") },
                releaseRecorder = { releasedAfterStopThrow = true },
                abandonFocus = { abandonedAfterStopThrow = true },
                hasRecorder = true,
            )
        assertFalse(failed)
        assertTrue(releasedAfterStopThrow)
        assertTrue(abandonedAfterStopThrow)

        var abandonedNoRecorder = false
        assertFalse(
            teardownMicCapture(
                unregisterCallback = null,
                stopRecorder = {},
                releaseRecorder = {},
                abandonFocus = { abandonedNoRecorder = true },
                hasRecorder = false,
            )
        )
        assertTrue(abandonedNoRecorder)
    }

    @Test
    fun terminalSendAndDraftErrorsCoverAllA14BackendCodes() {
        val codes409 =
            listOf(
                "media_upload_cancelled",
                "media_already_sent",
                "chat_features_unsupported",
                "recipient_chat_features_unsupported",
            )
        val codes400 =
            listOf(
                "invalid_media_references",
                "clock_ahead",
                "invalid_chat_features",
                "invalid_urgency",
            )
        for (code in codes409) {
            assertEquals(code, "failed", terminalSendState(ServiceFailure(409, code)))
            assertEquals(code, "failed", classifyTerminalDraftFailure(ServiceFailure(409, code)))
            assertNull(
                "$code must not be terminal on 503",
                terminalSendState(ServiceFailure(503, code)),
            )
        }
        for (code in codes400) {
            assertEquals(code, "failed", terminalSendState(ServiceFailure(400, code)))
            assertEquals(code, "failed", classifyTerminalDraftFailure(ServiceFailure(400, code)))
            assertNull(
                "$code must not be terminal on 503",
                terminalSendState(ServiceFailure(503, code)),
            )
        }
        assertNull(terminalSendState(ServiceFailure(500, "internal_error")))
        assertNull(classifyTerminalDraftFailure(ServiceFailure(500, "internal_error")))
    }

    @Test
    fun speechPrewarmQueueReleasesIdsOnRejectEvictionAndDequeue() {
        val queue = SpeechPrewarmQueue(maxSize = 12)
        assertTrue(queue.reserve("cached-msg"))
        assertFalse(queue.reserve("cached-msg"))
        queue.release("cached-msg")
        assertFalse(queue.isQueued("cached-msg"))
        assertTrue(
            "Released ID must be re-queueable after cache eviction",
            queue.reserve("cached-msg"),
        )
        queue.release("cached-msg")

        for (i in 0 until 13) {
            val id = "m$i"
            assertTrue(queue.reserve(id))
            queue.enqueue(id, listOf(SpeechSpan("word $i", "en")))
        }
        assertFalse(
            "Oldest entry m0 must be released when evicted at capacity 12",
            queue.isQueued("m0"),
        )
        assertTrue(queue.reserve("m0"))
        val dequeued = queue.dequeue()
        assertNotNull(dequeued)
        assertEquals("m1", dequeued!!.first)
        queue.release(dequeued.first)
        assertFalse(queue.isQueued("m1"))
        queue.clear()
        assertFalse(queue.isQueued("m2"))
    }

    @Test
    fun photoTextRecognizerRoutesProgressThroughMainDispatcher() {
        val prev = PhotoTextRecognizer.progressMainDispatcher
        var dispatched = 0
        val received = mutableListOf<PhotoTextOcrProgress>()
        PhotoTextRecognizer.progressMainDispatcher = { action ->
            dispatched++
            action()
        }
        try {
            PhotoTextRecognizer.emitProgressOnMain(
                { received += it },
                PhotoTextOcrProgress.DownloadingModel(
                    script = co.fallsoft.vipi.immersion.MlKitOcrScript.LATIN,
                    progress = 0.5f,
                ),
            )
            PhotoTextRecognizer.emitProgressOnMain(
                { received += it },
                PhotoTextOcrProgress.Scanning,
            )
            assertEquals(2, dispatched)
            assertEquals(2, received.size)
            assertEquals(PhotoTextOcrProgress.Scanning, received.last())
        } finally {
            PhotoTextRecognizer.progressMainDispatcher = prev
        }
    }

    @Test
    fun privateSpeechCacheEraseCancelsAndInvalidatesBeforeDeleteAndSurvivesDeleteFailure() =
        runBlocking {
            val root = Files.createTempDirectory("a14-r2-cache-").toFile()
            val ctx = FakeCacheContext(root)
            val prevDelete = PrivateSpeechCache.deleteTreeAction
            val prevClear = PrivateSpeechCache.clearPoolAction
            val events = mutableListOf<String>()
            var replacementLease: PrivateSpeechCache.Lease? = null

            PrivateSpeechCache.clearPoolAction = { events += "clear_pool" }
            PrivateSpeechCache.deleteTreeAction = { target ->
                events += "delete:${target.name}"
                if (target.name == "vipi-speech") false
                else !target.exists() || target.deleteRecursively()
            }

            val lease =
                PrivateSpeechCache.register(ctx, files = true) {
                    events += "invalidate_old"
                    // Register a fresh lease after gate release; erase() must spare its directory.
                    replacementLease = PrivateSpeechCache.register(ctx, files = true) {}
                }
            val started = CountDownLatch(1)
            val trackedJob =
                async(Dispatchers.Default) {
                    lease.track {
                        started.countDown()
                        awaitCancellation()
                    }
                }
            try {
                assertTrue(started.await(5, TimeUnit.SECONDS))
                val thrown = runCatching { PrivateSpeechCache.erase(ctx) }.exceptionOrNull()
                try {
                    trackedJob.await()
                    fail("Old job must be cancelled even when delete fails")
                } catch (_: CancellationException) {}
                assertEquals("invalidate_old", events.first())
                assertTrue(
                    "Invalidation must execute strictly before any delete",
                    events.indexOf("invalidate_old") <
                        events.indexOfFirst { it.startsWith("delete:") },
                )
                assertEquals("clear_pool", events.last())
                assertNull("Single active replacement lease must spare root sweep", thrown)
                assertTrue(
                    "Replacement lease root must survive erase sweep",
                    requireNotNull(replacementLease?.root).exists(),
                )
            } finally {
                trackedJob.cancel()
                replacementLease?.close()
                lease.close()
                PrivateSpeechCache.deleteTreeAction = prevDelete
                PrivateSpeechCache.clearPoolAction = prevClear
                root.deleteRecursively()
            }

            // Now force an explicit lease-root delete failure and verify cancel + invalidate +
            // pool clear all still complete before rethrowing.
            val events2 = mutableListOf<String>()
            PrivateSpeechCache.clearPoolAction = { events2 += "clear_pool" }
            PrivateSpeechCache.deleteTreeAction = {
                events2 += "delete_fail"
                false
            }
            val failingLease =
                PrivateSpeechCache.register(ctx, files = true) { events2 += "invalidate_2" }
            val started2 = CountDownLatch(1)
            val job2 =
                async(Dispatchers.Default) {
                    failingLease.track {
                        started2.countDown()
                        awaitCancellation()
                    }
                }
            try {
                assertTrue(started2.await(5, TimeUnit.SECONDS))
                val thrown2 = runCatching { PrivateSpeechCache.erase(ctx) }.exceptionOrNull()
                assertTrue(thrown2 is IllegalStateException)
                try {
                    job2.await()
                    fail("Job2 must be cancelled even when delete fails")
                } catch (_: CancellationException) {}
                assertEquals("invalidate_2", events2.first())
                assertTrue(events2.contains("delete_fail"))
                assertEquals("clear_pool", events2.last())
            } finally {
                job2.cancel()
                failingLease.close()
                PrivateSpeechCache.deleteTreeAction = prevDelete
                PrivateSpeechCache.clearPoolAction = prevClear
                root.deleteRecursively()
            }
        }

    @Test
    fun neuralSpeechSelfHealLeavesActiveDownloadUntouched() = runBlocking {
        val root = Files.createTempDirectory("a14-r2-neural-").toFile()
        val ctx = FakeCacheContext(root)
        val spec = NeuralVoiceCatalog.all.first()
        val voiceDir = File(ctx.noBackupFilesDir, "speech/neural/${spec.id}").apply { mkdirs() }
        val partial = File(voiceDir, "model.onnx").apply { writeText("in-flight-partial") }
        val activeJob = async(Dispatchers.Default) { awaitCancellation() }
        val previous = NeuralVoiceStore.registerActiveJobForTest(spec.language, activeJob)
        try {
            assertNull(
                "Active download must yield tri-state null integrity",
                NeuralVoiceStore.verifyPackIntegrity(ctx, spec.language),
            )
            assertFalse(
                "Self-heal must refuse to remove pack during active download",
                NeuralVoiceStore.removeCorruptIfIdle(ctx, spec.language),
            )
            assertTrue("Active download job must stay active", activeJob.isActive)
            assertTrue("In-flight partial file must stay intact", partial.exists())
        } finally {
            NeuralVoiceStore.registerActiveJobForTest(spec.language, previous)
            activeJob.cancel()
            root.deleteRecursively()
        }
    }

    @Test
    fun photoTextRecognizerCompletionFenceDropsLateProgressCallbacks() {
        val prev = PhotoTextRecognizer.progressMainDispatcher
        val queued = mutableListOf<() -> Unit>()
        val received = mutableListOf<PhotoTextOcrProgress>()
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        PhotoTextRecognizer.progressMainDispatcher = { action -> queued += action }
        try {
            PhotoTextRecognizer.emitProgressOnMain(
                { received += it },
                PhotoTextOcrProgress.DownloadingModel(
                    script = co.fallsoft.vipi.immersion.MlKitOcrScript.LATIN,
                    progress = 0.7f,
                ),
                finished,
            )
            PhotoTextRecognizer.emitProgressOnMain(
                { received += it },
                PhotoTextOcrProgress.Scanning,
                finished,
            )
            // Completion fence flips before queued Main tasks execute.
            finished.set(true)
            queued.forEach { it() }
            assertTrue("Late callbacks after completion fence must be dropped", received.isEmpty())
        } finally {
            PhotoTextRecognizer.progressMainDispatcher = prev
        }
    }

    @Test
    fun immersionBrowserDynamicWebViewCallbacksAlwaysReadLatestProvider() {
        val calls = mutableListOf<String>()
        fun make(tag: String): ImmersionWebViewCallbacks =
            object : ImmersionWebViewCallbacks {
                override fun onProgress(value: Int) {
                    calls += "$tag:progress:$value"
                }

                override fun onTitle(title: String) {
                    calls += "$tag:title:$title"
                }

                override fun onNavigateHttps(url: String) {
                    calls += "$tag:nav:$url"
                }

                override fun onOpenExternalHttp(url: String) {
                    calls += "$tag:ext:$url"
                }

                override fun onOpenSchemeUri(url: String) {
                    calls += "$tag:scheme:$url"
                }

                override fun onPageFinishedHttps(webView: android.webkit.WebView, url: String) {
                    calls += "$tag:finished:$url"
                }

                override fun onLoadFailed() {
                    calls += "$tag:failed"
                }
            }

        var current = make("first")
        val proxy = wrapDynamicWebViewCallbacks { current }
        proxy.onProgress(25)
        current = make("second")
        proxy.onProgress(90)
        proxy.onTitle("Updated")
        proxy.onNavigateHttps("https://example.org")
        proxy.onOpenExternalHttp("http://example.org")
        proxy.onOpenSchemeUri("mailto:test@example.org")
        proxy.onLoadFailed()
        assertEquals(
            listOf(
                "first:progress:25",
                "second:progress:90",
                "second:title:Updated",
                "second:nav:https://example.org",
                "second:ext:http://example.org",
                "second:scheme:mailto:test@example.org",
                "second:failed",
            ),
            calls,
        )
    }
}
