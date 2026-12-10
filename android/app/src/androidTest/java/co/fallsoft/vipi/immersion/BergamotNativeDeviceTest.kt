package co.fallsoft.vipi.immersion

import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BergamotNativeDeviceTest {
    private val tag = "BergamotNativeTest"

    @Test
    fun nativeIsSupportedMatchesAbiAndGuardsInvalidHandles() {
        val is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()
        assertEquals(is64Bit, BergamotNative.nativeIsSupported())
        // Destroying handle 0 must always be a safe no-op.
        BergamotNative.nativeDestroyModel(0L)
        if (BergamotNative.nativeIsSupported()) {
            try {
                BergamotNative.nativeTranslate(0L, "hello".toByteArray(Charsets.UTF_8))
                fail("Expected RuntimeException for handle 0")
            } catch (_: RuntimeException) {
                // Expected safe JNI exception without aborting the JVM.
            }
        }
    }

    @Test
    fun realMozillaV3FrenchModelsTranslateOfflineEndToEnd() {
        assertTrue(
            "Expected Bergamot native engine to be supported on 64-bit emulator",
            BergamotNative.nativeIsSupported(),
        )

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtureRoot = File(context.getExternalFilesDir(null), "bergamot/fr")
        val enToFrDir = File(fixtureRoot, "en_to_xx")
        val frToEnDir = File(fixtureRoot, "xx_to_en")

        assumeTrue(
            "Mozilla v3.0 fr model fixture not pushed to ${fixtureRoot.path}; skipping device translation test",
            enToFrDir.isDirectory && frToEnDir.isDirectory,
        )

        val enToFrConfig = buildConfigYaml(enToFrDir, "enfr")
        val frToEnConfig = buildConfigYaml(frToEnDir, "fren")

        val loadEnFrStart = SystemClock.elapsedRealtime()
        val enToFrHandle = BergamotNative.nativeCreateModel(enToFrConfig)
        val loadEnFrMs = SystemClock.elapsedRealtime() - loadEnFrStart
        assertTrue("Expected positive en->fr model handle", enToFrHandle > 0L)

        val loadFrEnStart = SystemClock.elapsedRealtime()
        val frToEnHandle = BergamotNative.nativeCreateModel(frToEnConfig)
        val loadFrEnMs = SystemClock.elapsedRealtime() - loadFrEnStart
        assertTrue("Expected positive fr->en model handle", frToEnHandle > 0L)

        Log.i(tag, "Loaded models: en->fr=${loadEnFrMs}ms, fr->en=${loadFrEnMs}ms")

        try {
            // Empty byte array returns empty byte array cleanly.
            val emptyResult = BergamotNative.nativeTranslate(enToFrHandle, ByteArray(0))
            assertNotNull(emptyResult)
            assertEquals(0, emptyResult!!.size)

            // 1. Prompt disambiguation ("prompt" -> "invite", NOT "rapide")
            val (promptFr, promptMs) =
                translateTimed(enToFrHandle, "I need to make the prompt more obvious")
            Log.i(tag, "en->fr [prompt] (${promptMs}ms): $promptFr")
            assertTrue(
                "Expected French translation of 'prompt' to contain 'invite', got: $promptFr",
                promptFr.contains("invite", ignoreCase = true),
            )
            assertFalse(
                "Expected French translation of 'prompt' NOT to contain 'rapide', got: $promptFr",
                promptFr.contains("rapide", ignoreCase = true),
            )

            // 2. Availability disambiguation ("free" -> "libre", NOT "gratuit")
            val (lunchFr, lunchMs) =
                translateTimed(enToFrHandle, "Are you free for lunch around noon tomorrow?")
            Log.i(tag, "en->fr [lunch] (${lunchMs}ms): $lunchFr")
            assertTrue(
                "Expected French translation of 'free' to contain 'libre', got: $lunchFr",
                lunchFr.contains("libre", ignoreCase = true),
            )
            assertFalse(
                "Expected French translation of 'free' NOT to contain 'gratuit', got: $lunchFr",
                lunchFr.contains("gratuit", ignoreCase = true),
            )

            // 3. URL + 4-byte UTF-8 emoji preservation
            val (urlEmojiFr, urlEmojiMs) =
                translateTimed(enToFrHandle, "Check this out https://mambovipi.app 👀")
            Log.i(tag, "en->fr [url+emoji] (${urlEmojiMs}ms): $urlEmojiFr")
            assertTrue(
                "Expected URL to be preserved, got: $urlEmojiFr",
                urlEmojiFr.contains("https://mambovipi.app"),
            )
            assertTrue(
                "Expected 4-byte UTF-8 emoji 👀 to be preserved, got: $urlEmojiFr",
                urlEmojiFr.contains("👀"),
            )

            // 4. Reverse direction fr -> en
            val (reverseEn, reverseMs) =
                translateTimed(
                    frToEnHandle,
                    "Tu es disponible pour déjeuner vers midi demain ?",
                )
            Log.i(tag, "fr->en [reverse] (${reverseMs}ms): $reverseEn")
            assertTrue(
                "Expected reverse translation to contain 'lunch', got: $reverseEn",
                reverseEn.contains("lunch", ignoreCase = true),
            )
            assertTrue(
                "Expected reverse translation to contain 'tomorrow', got: $reverseEn",
                reverseEn.contains("tomorrow", ignoreCase = true),
            )
        } finally {
            BergamotNative.nativeDestroyModel(enToFrHandle)
            BergamotNative.nativeDestroyModel(frToEnHandle)
        }

        // Double-destroy must be a safe no-op; translating a destroyed handle throws cleanly.
        BergamotNative.nativeDestroyModel(enToFrHandle)
        try {
            BergamotNative.nativeTranslate(enToFrHandle, "hello".toByteArray(Charsets.UTF_8))
            fail("Expected RuntimeException for destroyed handle")
        } catch (_: RuntimeException) {
            // Expected safe JNI exception.
        }
    }

    private fun translateTimed(handle: Long, text: String): Pair<String, Long> {
        val start = SystemClock.elapsedRealtime()
        val outBytes = BergamotNative.nativeTranslate(handle, text.toByteArray(Charsets.UTF_8))
        val elapsedMs = SystemClock.elapsedRealtime() - start
        assertNotNull("Expected non-null translation bytes for '$text'", outBytes)
        return outBytes!!.toString(Charsets.UTF_8) to elapsedMs
    }

    private fun buildConfigYaml(dir: File, pair: String): String {
        val model = File(dir, "model.$pair.intgemm.alphas.bin")
        val vocab = File(dir, "vocab.$pair.spm")
        val lex = File(dir, "lex.50.50.$pair.s2t.bin")
        assertTrue("Missing model file: ${model.path}", model.isFile)
        assertTrue("Missing vocab file: ${vocab.path}", vocab.isFile)
        assertTrue("Missing lex file: ${lex.path}", lex.isFile)
        return """
            models:
              - ${model.absolutePath}
            vocabs:
              - ${vocab.absolutePath}
              - ${vocab.absolutePath}
            shortlist:
              - ${lex.absolutePath}
              - false
            beam-size: 1
            normalize: 1.0
            word-penalty: 0
            max-length-break: 128
            mini-batch-words: 1024
            workspace: 128
            max-length-factor: 2.0
            skip-cost: true
            cpu-threads: 0
            quiet: true
            quiet-translation: true
            gemm-precision: int8shiftAlphaAll
            alignment: soft
        """
            .trimIndent()
    }
}
