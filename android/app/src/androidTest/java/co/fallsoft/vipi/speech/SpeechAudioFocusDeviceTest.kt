package co.fallsoft.vipi

import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Real PCM and the Android 15 emulator's active audio-focus stack. */
class SpeechAudioFocusDeviceTest {
    @Test
    fun speechRequestsDuckingAndReleasesFocusOnCompletionAndStop(): Unit = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        assumeTrue(BuildConfig.APPLICATION_ID == "co.fallsoft.vipi.sourcecontextqa")
        assumeTrue(
            InstrumentationRegistry.getArguments().getString("vipiDedicatedEmulator") == "true"
        )

        fun activeFocus(): List<String> {
            val dump = inst.uiAutomation.executeShellCommand("dumpsys audio")
            return ParcelFileDescriptor.AutoCloseInputStream(dump).bufferedReader().use { reader ->
                val text = reader.readText()
                assertTrue(
                    "Android audio focus stack missing",
                    text.contains("Audio Focus stack entries"),
                )
                text
                    .lineSequence()
                    .filter {
                        it.trimStart().startsWith("source:") &&
                            it.contains(" -- pack: ${context.packageName} -- ")
                    }
                    .toList()
            }
        }

        val activity = ActivityScenario.launch(MainActivity::class.java)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val speech = withContext(Dispatchers.Main) { SpeechPlayback(context, "en", scope) }
        suspend fun awaitState(state: SpeechState) =
            withTimeout(90_000) {
                while (withContext(Dispatchers.Main) { speech.state } != state) {
                    assertNull(speech.error)
                    delay(20)
                }
            }
        try {
            withContext(Dispatchers.Main) { speech.prepare(mapOf("en" to "hello")) }
            awaitState(SpeechState.READY)
            assertTrue(activeFocus().isEmpty())
            for (id in listOf("completion", "stop")) {
                withContext(Dispatchers.Main) {
                    speech.toggle(
                        id,
                        listOf(
                            SpeechSpan(
                                "We can keep listening to music while this sentence plays.",
                                "en",
                            )
                        ),
                    )
                }
                awaitState(SpeechState.PLAYING)
                val entry = activeFocus().single()
                assertTrue(entry, entry.contains(" -- gain: GAIN_TRANSIENT_MAY_DUCK -- "))
                if (id == "stop") withContext(Dispatchers.Main) { speech.stop() }
                awaitState(SpeechState.READY)
                assertNull(speech.error)
                assertTrue(activeFocus().isEmpty())
            }
        } finally {
            withContext(Dispatchers.Main) {
                speech.close()
                scope.cancel()
            }
            activity.close()
        }
    }

    @Test
    fun prewarmAndWarmPoolYieldsFastPlaybackStart(): Unit = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        assumeTrue(BuildConfig.APPLICATION_ID == "co.fallsoft.vipi.sourcecontextqa")
        assumeTrue(
            InstrumentationRegistry.getArguments().getString("vipiDedicatedEmulator") == "true"
        )
        val activity = ActivityScenario.launch(MainActivity::class.java)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val first = withContext(Dispatchers.Main) { SpeechPlayback(context, "en", scope) }
        val second = withContext(Dispatchers.Main) { SpeechPlayback(context, "en", scope) }
        try {
            withContext(Dispatchers.Main) { first.prepare(mapOf("en" to "hello")) }
            withTimeout(90_000) {
                while (withContext(Dispatchers.Main) { first.state } != SpeechState.READY) {
                    assertNull(first.error)
                    delay(20)
                }
            }
            withContext(Dispatchers.Main) { first.close() }

            val warmStart = android.os.SystemClock.elapsedRealtimeNanos()
            withContext(Dispatchers.Main) { second.prepare(mapOf("en" to "hello")) }
            withTimeout(90_000) {
                while (withContext(Dispatchers.Main) { second.state } != SpeechState.READY) {
                    assertNull(second.error)
                    delay(10)
                }
            }
            val warmPrepareMs =
                (android.os.SystemClock.elapsedRealtimeNanos() - warmStart) / 1_000_000.0

            val value =
                FullMessageTranslation(
                    original = "Let's meet at the cafe.",
                    practiceText = "Let's meet at the cafe.",
                    meaningText = "Let's meet at the cafe.",
                    inputLanguage = "en",
                    practiceLanguage = "en",
                    meaningLanguage = "en",
                    mode = ImmersionMode.FULL_MESSAGES,
                )
            withContext(Dispatchers.Main) { second.prewarm("msg-1", value) }
            delay(500)

            val playStart = android.os.SystemClock.elapsedRealtimeNanos()
            withContext(Dispatchers.Main) { second.toggleTranslation("msg-1", value) }
            withTimeout(15_000) {
                while (withContext(Dispatchers.Main) { second.state } != SpeechState.PLAYING) {
                    assertNull(second.error)
                    delay(5)
                }
            }
            val startMs = (android.os.SystemClock.elapsedRealtimeNanos() - playStart) / 1_000_000.0
            android.util.Log.i(
                "VipiTtsLatency",
                "warm_prepare_ms=$warmPrepareMs start_ms=$startMs",
            )
            assertTrue(
                "Expected warm prepare under 1500ms, got $warmPrepareMs",
                warmPrepareMs < 1500.0,
            )
            assertTrue("Expected prewarmed start under 500ms, got $startMs", startMs < 500.0)
            withContext(Dispatchers.Main) { second.stop() }
        } finally {
            withContext(Dispatchers.Main) {
                first.close()
                second.close()
                scope.cancel()
            }
            activity.close()
        }
    }
}
