package co.fallsoft.vipi.immersion

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BergamotHybridDeviceTest {
    private val tag = "BergamotHybridTest"

    @Test
    fun hybridThreeTierRoutesDirectPivotInlineCodeAndNewlinesOffline() = runBlocking {
        assertTrue("Expected Bergamot support on 64-bit emulator", BergamotNative.isAvailable)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val frDir = File(context.noBackupFilesDir, "bergamot/fr")
        val esDir = File(context.noBackupFilesDir, "bergamot/es")
        assumeTrue(
            "Verified Bergamot fr/es fixtures not installed under ${context.noBackupFilesDir}/bergamot; skipping",
            frDir.isDirectory && esDir.isDirectory,
        )

        val store = PlayAssetBergamotPackStore(context)
        assertTrue("Expected SHA-256 verified fr pack", store.isInstalled("fr"))
        assertTrue("Expected SHA-256 verified es pack", store.isInstalled("es"))
        assertFalse("Uninstalled de pack must report false", store.isInstalled("de"))

        val engine =
            BergamotTranslationEngine(
                packRepo = store,
                runtime = RealBergamotNativeRuntime,
                health = SharedPrefsBergamotHealthStore(context),
            )
        val fakeMlKit =
            object : LanguageTranslation {
                var calls = 0

                override suspend fun prepare(
                    source: String,
                    target: String,
                    cellularAllowed: Boolean,
                ) = Unit

                override suspend fun isReady(source: String, target: String): Boolean =
                    source == target ||
                        (source == "en" && target == "sw") ||
                        (source == "sw" && target == "en")

                override suspend fun translate(
                    text: String,
                    source: String,
                    target: String,
                ): String {
                    calls++
                    return if (source == "sw" && target == "en")
                        "I need to make the prompt more obvious"
                    else "[mlkit:$source->$target]$text"
                }

                override fun close() = Unit
            }

        val hybrid = HybridLocalTranslation(fallback = fakeMlKit, genAi = null, bergamot = engine)
        try {
            assertTrue(hybrid.isReady("en", "fr"))
            assertTrue(hybrid.isReady("fr", "en"))
            assertTrue(hybrid.isReady("es", "fr"))
            assertTrue(hybrid.isReady("sw", "fr"))
            assertFalse(hybrid.isReady("en", "de"))

            // 1. Direct en -> fr (no ML Kit fallback invoked).
            val promptFr = hybrid.translate("I need to make the prompt more obvious", "en", "fr")
            Log.i(tag, "Direct en->fr: $promptFr")
            assertTrue(
                "Expected 'invite', got: $promptFr",
                promptFr.contains("invite", ignoreCase = true),
            )
            assertFalse(
                "Unexpected 'rapide' in: $promptFr",
                promptFr.contains("rapide", ignoreCase = true),
            )
            assertEquals(0, fakeMlKit.calls)

            // 2. Inline code, URL, @handle, emoji, and blank line preservation.
            val codeInput = "Run `git pull --rebase` now!\n\nCheck https://mambovipi.app @alice 👀"
            val codeFr = hybrid.translate(codeInput, "en", "fr")
            Log.i(tag, "Guarded en->fr: $codeFr")
            assertTrue(
                "Expected inline code preserved: $codeFr",
                codeFr.contains("`git pull --rebase`"),
            )
            assertTrue("Expected blank line preserved: $codeFr", codeFr.contains("\n\n"))
            assertTrue("Expected URL preserved: $codeFr", codeFr.contains("https://mambovipi.app"))
            assertTrue("Expected @handle preserved: $codeFr", codeFr.contains("@alice"))
            assertTrue("Expected emoji preserved: $codeFr", codeFr.contains("👀"))

            // 3. Two-hop Bergamot pivot es -> en -> fr.
            val pivotFr =
                hybrid.translate("¿Estás libre para almorzar mañana al mediodía?", "es", "fr")
            Log.i(tag, "Pivot es->fr: $pivotFr")
            assertTrue(
                "Expected French pivot output to mention 'libre' or 'déjeuner', got: $pivotFr",
                pivotFr.contains("libre", ignoreCase = true) ||
                    pivotFr.contains("déjeuner", ignoreCase = true),
            )
            assertEquals(0, fakeMlKit.calls)

            // 4. Cross-engine hybrid pivot sw (ML Kit) -> en -> fr (Bergamot).
            val crossFr = hybrid.translate("Nahitaji kufanya dokezo kuwa wazi zaidi", "sw", "fr")
            Log.i(tag, "Cross-engine sw->fr: $crossFr")
            assertEquals(1, fakeMlKit.calls)
            assertTrue(
                "Expected Bergamot French output on leg 2: $crossFr",
                crossFr.contains("invite", ignoreCase = true),
            )
        } finally {
            engine.evictAll()
            hybrid.close()
        }
    }
}
