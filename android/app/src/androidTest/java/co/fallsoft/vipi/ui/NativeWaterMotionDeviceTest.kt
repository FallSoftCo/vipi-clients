package co.fallsoft.vipi

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.VipiTheme
import co.fallsoft.vipi.ui.WaterClock
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/**
 * Production Choreographer clock and Activity. The fixture controls only the local account and
 * service.
 */
class NativeWaterMotionDeviceTest {
    @Test
    fun captureFriendCrossingOnTheNativeFrameClock() {
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun isReady(source: String, target: String) = true

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) = "¿Nos vemos a las seis?"

                        override fun close() = Unit
                    }
                },
            )
        MainActivityJourneyFixture("native-friend-water", service::model).use { f ->
            val run =
                requireNotNull(InstrumentationRegistry.getArguments().getString("vipiJourneyRun"))
            try {
                f.instrumentation.runOnMainSync {
                    f.model.selectTarget("es")
                    f.model.selectImmersionMode(ImmersionMode.FULL_MESSAGES)
                }
                f.launch()
                val deadline = SystemClock.elapsedRealtime() + 12_000
                while (
                    f.model.chat?.ready != true && SystemClock.elapsedRealtime() < deadline
                ) SystemClock.sleep(50)
                runBlocking(Dispatchers.Main) {
                    val chat = requireNotNull(f.model.chat)
                    chat.find("journey_friend")
                    chat.send("Can we meet at six?", service.peer)
                    chat.synchronize()
                    f.model.openConversation(service.peer)
                }
                assertNotNull(f.device.wait(Until.findObject(By.text("Maya")), 8_000))
                val record = "/data/local/tmp/vipi-friend-swim-$run.mp4"
                check(
                    f.device
                        .executeShellCommand("test ! -e $record || echo exists")
                        .trim()
                        .isEmpty()
                )
                val command = "dumpsys gfxinfo ${f.base.packageName}"
                f.device.executeShellCommand("$command reset")
                val start = SystemClock.elapsedRealtimeNanos()
                val stream =
                    f.instrumentation.uiAutomation.executeShellCommand(
                        "screenrecord --size 720x1600 --bit-rate 4500000 --time-limit 11 $record"
                    )
                check(
                    ParcelFileDescriptor.AutoCloseInputStream(stream)
                        .use { it.readBytes() }
                        .isEmpty()
                )
                val end = SystemClock.elapsedRealtimeNanos()
                File(f.output, "recorded.txt")
                    .writeText(f.device.executeShellCommand("$command framestats"))
                f.device.executeShellCommand("$command reset")
                val idleStart = SystemClock.elapsedRealtimeNanos()
                SystemClock.sleep(4000)
                val idleEnd = SystemClock.elapsedRealtimeNanos()
                File(f.output, "unrecorded.txt")
                    .writeText(f.device.executeShellCommand("$command framestats"))
                File(f.output, "intervals-ns.txt").writeText("$start $end $idleStart $idleEnd")
                f.capture("friend")
            } finally {
                f.stopActivity()
                service.close()
            }
        }
    }

    @Test
    fun inboxPausesWaterAtZeroFpsEvenWithMotionEnabled() {
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
            )
        MainActivityJourneyFixture("native-water", service::model).use { f ->
            val device = f.device
            val originalScale =
                device.executeShellCommand("settings get global animator_duration_scale").trim()
            fun shell(cmd: String) = device.executeShellCommand(cmd)
            fun sample(name: String): IntArray {
                val bitmap = requireNotNull(f.instrumentation.uiAutomation.takeScreenshot())
                val pixels =
                    Bitmap.createBitmap(
                        bitmap,
                        bitmap.width / 10,
                        bitmap.height * 37 / 100,
                        bitmap.width * 7 / 10,
                        bitmap.height * 46 / 100,
                    )
                val data = IntArray(pixels.width * pixels.height)
                pixels.getPixels(data, 0, pixels.width, 0, 0, pixels.width, pixels.height)
                File(f.output, "$name.png").outputStream().use { stream ->
                    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                }
                pixels.recycle()
                bitmap.recycle()
                return data
            }
            fun screen(s: Screen) {
                val end = SystemClock.elapsedRealtime() + 12_000
                while (
                    (f.model.screen != s || f.model.chat?.ready != true) &&
                        SystemClock.elapsedRealtime() < end
                ) SystemClock.sleep(50)
                assertEquals(s, f.model.screen)
                assertTrue(f.model.chat?.ready == true)
            }
            try {
                shell("settings put global animator_duration_scale 1")
                f.launch()
                screen(Screen.HOME)
                assertTrue(f.model.animateConversationBackground)
                runBlocking(Dispatchers.Main) {
                    val chat = requireNotNull(f.model.chat)
                    chat.find("journey_friend")
                    chat.send("See you at six?", service.peer)
                    chat.synchronize()
                }
                assertNotNull(device.wait(Until.findObject(By.text("Maya")), 8_000))
                SystemClock.sleep(600)
                val first = sample("01-inbox-static")
                SystemClock.sleep(2000)
                val second = sample("02-inbox-still")
                assertArrayEquals(
                    "Floor 0 inbox (listSurface=true) MUST stay paused at a static cached layer",
                    first,
                    second,
                )
                requireNotNull(device.wait(Until.findObject(By.text("Maya")), 5_000)).click()
                screen(Screen.CONVERSATION)
                SystemClock.sleep(550)
                device.pressBack()
                screen(Screen.HOME)
                SystemClock.sleep(550)
                assertArrayEquals(
                    "Chat navigation preserves the exact cached inbox layer",
                    first,
                    sample("03-inbox-after-chat"),
                )
            } finally {
                if (originalScale == "null") shell("settings delete global animator_duration_scale")
                else shell("settings put global animator_duration_scale $originalScale")
                f.stopActivity()
                service.close()
            }
        }
    }

    @Test
    fun explicitOptInWaterMotionAnimatesAndRespectsSystemPause() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val device = UiDevice.getInstance(instrumentation)
        val originalScale =
            device.executeShellCommand("settings get global animator_duration_scale").trim()
        fun shell(cmd: String) = device.executeShellCommand(cmd)
        val clock = WaterClock(seed = 7, elapsed = 7f)
        fun sampleWater(): IntArray {
            val bitmap = requireNotNull(instrumentation.uiAutomation.takeScreenshot())
            val crop =
                Bitmap.createBitmap(
                    bitmap,
                    bitmap.width / 10,
                    bitmap.height * 20 / 100,
                    bitmap.width * 8 / 10,
                    bitmap.height * 60 / 100,
                )
            val data = IntArray(crop.width * crop.height)
            crop.getPixels(data, 0, crop.width, 0, 0, crop.width, crop.height)
            crop.recycle()
            bitmap.recycle()
            return data
        }
        try {
            shell("settings put global animator_duration_scale 1")
            ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContent {
                        VipiTheme(Appearance.LIGHT) {
                            ConversationWaterScene(
                                deep = false,
                                motionEnabled = true,
                                modifier = Modifier.fillMaxSize(),
                                clock = clock,
                                listSurface = false,
                                calmWatermark = false,
                                animateMotion = true,
                            )
                        }
                    }
                }
                SystemClock.sleep(450)
                val t0 = clock.seconds
                val frame0 = sampleWater()
                SystemClock.sleep(1600)
                val t1 = clock.seconds
                val frame1 = sampleWater()
                assertTrue("Explicit opt-in must advance WaterClock ($t0 -> $t1)", t1 > t0 + 0.5f)
                assertTrue(
                    "Explicit opt-in must change rendered pixels on the native Choreographer clock",
                    frame0.indices.count { frame0[it] != frame1[it] } > 500,
                )
                shell("settings put global animator_duration_scale 0")
                SystemClock.sleep(650)
                val pausedT0 = clock.seconds
                val paused0 = sampleWater()
                SystemClock.sleep(900)
                val pausedT1 = clock.seconds
                val paused1 = sampleWater()
                assertEquals(
                    "System reduced motion must pause WaterClock",
                    pausedT0,
                    pausedT1,
                    0.05f,
                )
                assertArrayEquals(
                    "System reduced motion must freeze the explicit opt-in water scene",
                    paused0,
                    paused1,
                )
            }
        } finally {
            if (originalScale == "null") shell("settings delete global animator_duration_scale")
            else shell("settings put global animator_duration_scale $originalScale")
        }
    }
}
