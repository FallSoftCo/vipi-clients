package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.BergamotHealthStore
import co.fallsoft.vipi.immersion.BergamotNativeRuntime
import co.fallsoft.vipi.immersion.BergamotPackException
import co.fallsoft.vipi.immersion.BergamotPackFailureKind
import co.fallsoft.vipi.immersion.BergamotPackRepository
import co.fallsoft.vipi.immersion.BergamotTranslationEngine
import co.fallsoft.vipi.immersion.GenAiTranslator
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.PlayAssetBergamotPackStore
import co.fallsoft.vipi.immersion.ResolvedBergamotDirection
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class BergamotHybridTranslationTest {
    private val sampleMlKitCodes = setOf("en", "es", "fr", "de", "sw", "cy")

    private class FakePackRepo(
        val installed: MutableSet<String> = mutableSetOf(),
        var downloadError: BergamotPackException? = null,
    ) : BergamotPackRepository {
        val downloadCalls = mutableListOf<Pair<String, Boolean>>()
        val removeCalls = mutableListOf<String>()

        override fun isInstalled(code: String): Boolean = code in installed

        override fun installedCodes(candidates: Collection<String>): Set<String> =
            candidates.filter { it in installed }.toSet()

        override fun resolveDirection(code: String, enToXx: Boolean): ResolvedBergamotDirection? {
            if (code !in installed) return null
            val dir = if (enToXx) "en_to_xx" else "xx_to_en"
            return ResolvedBergamotDirection(
                modelPath = "/packs/$code/$dir/model.bin",
                srcVocabPath = "/packs/$code/$dir/vocab.spm",
                trgVocabPath = "/packs/$code/$dir/vocab.spm",
                lexPath = "/packs/$code/$dir/lex.bin",
            )
        }

        override suspend fun download(code: String, cellularAllowed: Boolean) {
            downloadCalls += code to cellularAllowed
            downloadError?.let { throw it }
            installed += code
        }

        override suspend fun remove(code: String) {
            removeCalls += code
            installed -= code
        }
    }

    private class FakeNativeRuntime(
        var supported: Boolean = true,
        val onTranslate: (yaml: String, input: String) -> String = { yaml, input ->
            val tag =
                Regex("/packs/([a-z]+)/(en_to_xx|xx_to_en)/").find(yaml)?.let {
                    "${it.groupValues[1]}:${it.groupValues[2]}"
                } ?: "unknown"
            "[$tag]$input"
        },
    ) : BergamotNativeRuntime {
        private var nextHandle = 1L
        val liveHandles = linkedMapOf<Long, String>()
        val createdYamls = mutableListOf<String>()
        val destroyedHandles = mutableListOf<Long>()

        override fun isSupported(): Boolean = supported

        override fun createModel(configYaml: String): Long {
            val h = nextHandle++
            liveHandles[h] = configYaml
            createdYamls += configYaml
            return h
        }

        override fun translate(handle: Long, text: ByteArray): ByteArray {
            val yaml = requireNotNull(liveHandles[handle]) { "Handle $handle destroyed" }
            return onTranslate(yaml, text.toString(Charsets.UTF_8)).toByteArray(Charsets.UTF_8)
        }

        override fun destroyModel(handle: Long) {
            liveHandles.remove(handle)
            destroyedHandles += handle
        }
    }

    private class FakeHealthStore(var demoted: Boolean = false) : BergamotHealthStore {
        var starts = 0
        var clears = 0
        var successes = 0
        var inFlight = false

        override fun isDemoted(): Boolean = demoted

        override fun markNativeCriticalStarted() {
            starts++
            inFlight = true
        }

        override fun clearNativeCriticalInFlight() {
            clears++
            inFlight = false
        }

        override fun markNativeCriticalSucceeded() {
            successes++
            inFlight = false
        }
    }

    private class FakeMlKit(val readyCodes: MutableSet<String> = mutableSetOf()) :
        LanguageTranslation {
        val prepareCalls = mutableListOf<Triple<String, String, Boolean>>()
        val translateCalls = mutableListOf<Triple<String, String, String>>()

        override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) {
            prepareCalls += Triple(source, target, cellularAllowed)
            if (source != "en") readyCodes += source
            if (target != "en") readyCodes += target
        }

        override suspend fun isReady(source: String, target: String): Boolean =
            source == target ||
                ((source == "en" || source in readyCodes) &&
                    (target == "en" || target in readyCodes))

        override suspend fun translate(text: String, source: String, target: String): String {
            translateCalls += Triple(text, source, target)
            return "[mlkit:$source->$target]$text"
        }

        override fun close() = Unit
    }

    @Test
    fun threeTierRoutingCoversTier0Tier1PivotCrossEngineAndFallback() = runBlocking {
        val repo = FakePackRepo(mutableSetOf("fr", "es", "az"))
        val runtime = FakeNativeRuntime()
        val health = FakeHealthStore()
        val bergamot = BergamotTranslationEngine(repo, runtime, health)
        val mlKit = FakeMlKit(mutableSetOf("sw"))
        var genAiCalls = 0
        val genAi =
            object : GenAiTranslator {
                override suspend fun isAvailableFor(source: String, target: String): Boolean = true

                override suspend fun translateOrNull(
                    text: String,
                    source: String,
                    target: String,
                ): String? {
                    genAiCalls++
                    return if (text == "tier0") "[genai]$text" else null
                }

                override suspend fun translateWordInContextOrNull(
                    word: String,
                    sentence: String,
                    source: String,
                    target: String,
                ): String? = if (word == "prompt") "invite" else null

                override fun close() = Unit
            }

        val hybrid =
            HybridLocalTranslation(
                fallback = mlKit,
                genAi = genAi,
                bergamot = bergamot,
                mlKitSupportedCodesProvider = { sampleMlKitCodes },
            )

        // Tier 0 wins when available.
        assertEquals("[genai]tier0", hybrid.translate("tier0", "en", "fr"))
        assertEquals(1, genAiCalls)
        assertEquals(
            "invite",
            hybrid.translateWordInContext("prompt", "Make the prompt obvious", "en", "fr"),
        )

        // Tier 1 direct Bergamot en -> fr.
        assertTrue(hybrid.isReady("en", "fr"))
        assertEquals("[fr:en_to_xx]Hello", hybrid.translate("Hello", "en", "fr"))
        assertTrue(mlKit.translateCalls.isEmpty())

        // Tier 1 two-hop Bergamot pivot es -> en -> fr.
        assertTrue(hybrid.isReady("es", "fr"))
        assertEquals("[fr:en_to_xx][es:xx_to_en]Hola", hybrid.translate("Hola", "es", "fr"))

        // Cross-engine pivot sw (ML Kit) -> en -> fr (Bergamot).
        assertTrue(hybrid.isReady("sw", "fr"))
        assertEquals(
            "[fr:en_to_xx][mlkit:sw->en]Habari",
            hybrid.translate("Habari", "sw", "fr"),
        )

        // Bergamot-only language (az) works offline without ML Kit.
        assertTrue(hybrid.isReady("en", "az"))
        assertEquals("[az:en_to_xx]Hello", hybrid.translate("Hello", "en", "az"))

        // Uninstalled language is not ready and never triggers implicit download.
        assertFalse(hybrid.isReady("en", "de"))
        assertTrue(repo.downloadCalls.isEmpty())
    }

    @Test
    fun lru2EvictsLeastRecentlyUsedHandleAndHealthDemotionFallsBackToMlKit() = runBlocking {
        val repo = FakePackRepo(mutableSetOf("fr", "es", "de"))
        val runtime = FakeNativeRuntime()
        val health = FakeHealthStore()
        val bergamot = BergamotTranslationEngine(repo, runtime, health, maxLoadedModels = 2)
        val mlKit = FakeMlKit(mutableSetOf("fr"))
        val hybrid =
            HybridLocalTranslation(
                fallback = mlKit,
                genAi = null,
                bergamot = bergamot,
                mlKitSupportedCodesProvider = { sampleMlKitCodes },
            )

        hybrid.translate("One", "en", "fr")
        hybrid.translate("Two", "en", "es")
        assertEquals(2, bergamot.loadedModelCountForTest())
        assertTrue(runtime.destroyedHandles.isEmpty())

        // Touch fr so es becomes LRU, then load de -> es handle (2) should be evicted.
        hybrid.translate("Three", "en", "fr")
        hybrid.translate("Four", "en", "de")
        assertEquals(2, bergamot.loadedModelCountForTest())
        assertEquals(listOf(2L), runtime.destroyedHandles)
        // Each of the 3 models guards createModel + first translate (2 starts per model), while the
        // steady-state 2nd call to fr does not re-arm the sentinel.
        assertEquals(6, health.starts)
        assertEquals(3, health.clears)
        assertEquals(3, health.successes)
        assertFalse(health.inFlight)

        // Health demotion routes seamlessly to ML Kit fallback.
        health.demoted = true
        assertEquals("[mlkit:en->fr]Fallback", hybrid.translate("Fallback", "en", "fr"))

        bergamot.evictAll()
        assertEquals(0, bergamot.loadedModelCountForTest())
        assertTrue(runtime.liveHandles.isEmpty())
    }

    @Test
    fun recoverableNativeExceptionsClearCrashSentinelInFlightWithoutFalseStrike() = runBlocking {
        val repo = FakePackRepo(mutableSetOf("fr"))
        val health = FakeHealthStore()
        val failingRuntime =
            object : BergamotNativeRuntime {
                override fun isSupported(): Boolean = true

                override fun createModel(configYaml: String): Long = 1L

                override fun translate(handle: Long, text: ByteArray): ByteArray {
                    throw RuntimeException("Simulated corrupt model weight failure")
                }

                override fun destroyModel(handle: Long) = Unit
            }
        val bergamot = BergamotTranslationEngine(repo, failingRuntime, health)
        try {
            bergamot.translateLeg("Hello", "en", "fr")
            fail("Expected RuntimeException from failing runtime")
        } catch (_: RuntimeException) {
            // Expected.
        }
        assertFalse("Normal thrown exception must clear in_flight flag", health.inFlight)
        assertEquals(0, health.successes)
        assertEquals(2, health.clears)
    }

    @Test
    fun prepareFallsBackToMlKitOnlyOnDistributionUnavailableAndPropagatesWifiRequired() =
        runBlocking {
            val repo = FakePackRepo()
            val runtime = FakeNativeRuntime()
            val bergamot = BergamotTranslationEngine(repo, runtime)
            val mlKit = FakeMlKit()
            val hybrid =
                HybridLocalTranslation(
                    fallback = mlKit,
                    genAi = null,
                    bergamot = bergamot,
                    mlKitSupportedCodesProvider = { sampleMlKitCodes },
                )

            // Play Asset Delivery unavailable (e.g. sideloaded APK) -> falls back to ML Kit for fr.
            repo.downloadError =
                BergamotPackException(
                    BergamotPackFailureKind.DISTRIBUTION_UNAVAILABLE,
                    "APP_UNAVAILABLE",
                )
            hybrid.prepare("en", "fr", cellularAllowed = false)
            assertEquals(listOf(Triple("en", "fr", false)), mlKit.prepareCalls)

            // Wi-Fi required MUST propagate instead of silently downloading ML Kit on cellular.
            repo.downloadError =
                BergamotPackException(BergamotPackFailureKind.WIFI_REQUIRED, "Wi-Fi required")
            try {
                hybrid.prepare("en", "es", cellularAllowed = false)
                fail("Expected BergamotPackException(WIFI_REQUIRED)")
            } catch (error: BergamotPackException) {
                assertEquals(BergamotPackFailureKind.WIFI_REQUIRED, error.kind)
            }
            assertEquals(1, mlKit.prepareCalls.size)

            // ML Kit-only language (sw) prepares ML Kit directly without calling Bergamot PAD.
            repo.downloadCalls.clear()
            hybrid.prepare("en", "sw", cellularAllowed = true)
            assertTrue(repo.downloadCalls.isEmpty())
            assertEquals(Triple("en", "sw", true), mlKit.prepareCalls.last())
        }

    @Test
    fun bergamotEnginePreservesInlineCodeAndNewlines() = runBlocking {
        val repo = FakePackRepo(mutableSetOf("fr"))
        val runtime =
            FakeNativeRuntime(onTranslate = { _, input -> input.replace("Run", "Exécutez") })
        val bergamot = BergamotTranslationEngine(repo, runtime)
        val out = bergamot.translateLeg("Run `git pull --rebase`\n\nRun now", "en", "fr")
        assertEquals("Exécutez `git pull --rebase`\n\nExécutez now", out)
    }

    @Test
    fun bergamotEnginePreservesOriginalTextWhenPlaceholderIsGarbledWithoutRawFallback() =
        runBlocking {
            val repo = FakePackRepo(mutableSetOf("es"))
            val calls = mutableListOf<String>()
            val runtime =
                FakeNativeRuntime(
                    onTranslate = { _, input ->
                        calls += input
                        if (input.contains("VURL")) {
                            // Simulate SentencePiece mangling an opaque URL placeholder token.
                            "Visita VURX y escribe"
                        } else {
                            input
                                .replace("Visit", "Visita")
                                .replace("https://example.com/docs", "Https://ejemplo.com/docs")
                                .replace("@alice", "@alicia")
                        }
                    }
                )
            val bergamot = BergamotTranslationEngine(repo, runtime)
            val original = "Visit https://example.com/docs and ping @alice about `git status`"
            val out = bergamot.translateLeg(original, "en", "es")
            assertEquals(original, out)
            assertEquals(
                "Garbled placeholder must not trigger raw unmasked translation fallback",
                1,
                calls.size,
            )
        }

    @Test
    fun parseManifestJsonLoadsAll56PinnedLanguagesIncludingSplitVocabs() {
        val manifestFile =
            listOf(
                    File("../data/translation/bergamot-v3-manifest.json"),
                    File("../../data/translation/bergamot-v3-manifest.json"),
                    File("data/translation/bergamot-v3-manifest.json"),
                )
                .first { it.isFile }
        val parsed = PlayAssetBergamotPackStore.parseManifestJson(manifestFile.readText())
        assertEquals(56, parsed.languages.size)
        val ja = requireNotNull(parsed.languages["ja"])
        assertEquals("srcvocab.enja.spm", ja.enToXx.srcVocabFile.name)
        assertEquals("trgvocab.enja.spm", ja.enToXx.trgVocabFile.name)
        val fr = requireNotNull(parsed.languages["fr"])
        assertEquals("vocab.enfr.spm", fr.enToXx.srcVocabFile.name)
        assertEquals("vocab.enfr.spm", fr.enToXx.trgVocabFile.name)
    }
}
