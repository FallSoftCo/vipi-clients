package co.fallsoft.vipi.media

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real-hardware verification of [VoiceNotePlaybackController] on Android using a silent PCM WAV
 * file so the test device stays 100% quiet while exercising real [android.media.MediaPlayer],
 * [android.media.AudioManager], and [android.hardware.Sensor.TYPE_PROXIMITY] wiring.
 */
@RunWith(AndroidJUnit4::class)
class VoiceNotePlaybackControllerDeviceTest {
    private class FakeProximityAdapter(
        override val hasProximitySensor: Boolean = true,
        var externalOutput: Boolean = false,
    ) : VoiceNoteProximityAdapter {
        var monitoring = false
        var earpiece = false
        var stopCalls = 0
        val routeHistory = mutableListOf<Boolean>()

        override fun hasExternalAudioOutput(): Boolean = externalOutput

        override fun startMonitoring(onNearChanged: (Boolean) -> Unit) {
            monitoring = true
        }

        override fun stopMonitoring() {
            stopCalls++
            monitoring = false
            earpiece = false
        }

        override fun applyRoute(earpiece: Boolean) {
            this.earpiece = earpiece
            routeHistory += earpiece
        }
    }

    private fun writeSilentWav(context: Context, durationSeconds: Int = 3): File {
        val sampleRate = 16_000
        val numSamples = sampleRate * durationSeconds
        val dataBytes = numSamples * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataBytes)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataBytes)
        val file = File(context.cacheDir, "silent-voice-note-test.wav")
        file.outputStream().use { out ->
            out.write(header.array())
            out.write(ByteArray(dataBytes))
        }
        return file
    }

    private fun runOnMain(block: () -> Unit) {
        val latch = CountDownLatch(1)
        var failure: Throwable? = null
        Handler(Looper.getMainLooper()).post {
            try {
                block()
            } catch (t: Throwable) {
                failure = t
            } finally {
                latch.countDown()
            }
        }
        assertTrue("Main thread block timed out", latch.await(10, TimeUnit.SECONDS))
        failure?.let { throw it }
    }

    private fun awaitCondition(
        description: String,
        timeoutMs: Long = 5_000L,
        predicate: () -> Boolean,
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            var matched = false
            runOnMain { matched = predicate() }
            if (matched) return
            Thread.sleep(50L)
        }
        throw AssertionError("Timed out waiting for: $description")
    }

    @Test
    fun scrollSurvivalMiniPlayerAndProximityRoutingOnRealMediaPlayer() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val wav = writeSilentWav(context, durationSeconds = 4)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val adapter = FakeProximityAdapter()
        lateinit var controller: VoiceNotePlaybackController
        try {
            runOnMain {
                controller = VoiceNotePlaybackController(context, scope, adapter)
                controller.setVisible("att-1", true)
                assertFalse(controller.shouldShowMiniPlayer)
                controller.toggle(
                    attachmentId = "att-1",
                    senderName = "Maya",
                    initialPositionMs = 0L,
                    durationHintMs = 4_000L,
                    onPersistPosition = null,
                    onFinished = null,
                    open = { ParcelFileDescriptor.open(wav, ParcelFileDescriptor.MODE_READ_ONLY) },
                )
            }

            awaitCondition("MediaPlayer enters PLAYING") {
                controller.state == VoiceNotePlayState.PLAYING
            }

            runOnMain {
                assertTrue(controller.isProximityMonitoringActive)
                assertFalse(
                    "Visible bubble must not show mini-player",
                    controller.shouldShowMiniPlayer,
                )
                // Scrolling playing bubble off-screen keeps playback running and shows mini-player.
                controller.setVisible("att-1", false)
                assertTrue(controller.shouldShowMiniPlayer)
                assertEquals(VoiceNotePlayState.PLAYING, controller.state)

                // Speed cycles cleanly (1× -> 0.75× -> 1.5×) without interrupting playback.
                assertEquals(VoiceNoteSpeedPolicy.SPEED_NORMAL, controller.speed, 0.001f)
                controller.cycleSpeed()
                assertEquals(VoiceNoteSpeedPolicy.SPEED_SLOW, controller.speed, 0.001f)
                controller.cycleSpeed()
                assertEquals(VoiceNoteSpeedPolicy.SPEED_FAST, controller.speed, 0.001f)

                // Proximity near routes to earpiece; far restores speaker.
                controller.handleProximityChanged(near = true)
                assertTrue(controller.isEarpieceRouted)
                assertEquals(listOf(true), adapter.routeHistory)
            }

            awaitCondition("MediaPlayer resumes PLAYING on earpiece") {
                controller.state == VoiceNotePlayState.PLAYING
            }

            runOnMain {
                // External headset prevents earpiece hijacking.
                controller.handleProximityChanged(near = false)
                assertFalse(controller.isEarpieceRouted)
                adapter.externalOutput = true
            }

            awaitCondition("MediaPlayer resumes PLAYING after far transition") {
                controller.state == VoiceNotePlayState.PLAYING
            }

            runOnMain {
                controller.handleProximityChanged(near = true)
                assertFalse(controller.isEarpieceRouted)

                // Returning to viewport hides mini-player; stopAndClear releases proximity cleanly.
                controller.setVisible("att-1", true)
                assertFalse(controller.shouldShowMiniPlayer)
                controller.setVisible("att-1", false)
                controller.stopAndClear()
                assertFalse(controller.shouldShowMiniPlayer)
                assertFalse(controller.isProximityMonitoringActive)
                assertFalse(controller.isEarpieceRouted)
                assertTrue(adapter.stopCalls >= 1)
            }
        } finally {
            runOnMain { controller.dispose() }
            scope.cancel()
            wav.delete()
        }
    }

    @Test
    fun systemProximityAdapterDetectsHardwareAndRestoresNormalAudioMode() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val audio = context.getSystemService(AudioManager::class.java)
        val adapter = SystemVoiceNoteProximityAdapter(context)
        assertTrue(
            "Pixel 6 should expose TYPE_PROXIMITY sensor",
            adapter.hasProximitySensor,
        )
        runOnMain {
            adapter.startMonitoring {}
            adapter.applyRoute(earpiece = true)
            assertEquals(AudioManager.MODE_IN_COMMUNICATION, audio.mode)
            adapter.stopMonitoring()
            assertEquals(AudioManager.MODE_NORMAL, audio.mode)
        }
    }
}
