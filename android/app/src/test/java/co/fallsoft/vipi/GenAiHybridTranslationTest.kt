package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.GenAiBackend
import co.fallsoft.vipi.immersion.GenAiTranslationEngine
import co.fallsoft.vipi.immersion.GenAiTranslator
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.IncrementalWords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.LocalTranslation
import co.fallsoft.vipi.immersion.requiresStrictPrimaryReadiness
import co.fallsoft.vipi.immersion.selectAttestedNativeCandidate
import com.google.mlkit.genai.common.FeatureStatus
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GenAiHybridTranslationTest {
    private class FakeBackend(
        var status: Int = FeatureStatus.AVAILABLE,
        var generator: suspend (String, Int) -> String? = { _, _ -> null },
    ) : GenAiBackend {
        var statusCalls = 0
        var generateCalls = 0
        var closed = false

        override suspend fun checkStatus(): Int {
            statusCalls++
            return status
        }

        override suspend fun generate(prompt: String, maxOutputTokens: Int): String? {
            generateCalls++
            return generator(prompt, maxOutputTokens)
        }

        override fun close() {
            closed = true
        }
    }

    private class FakeFallback(
        var ready: Boolean = true,
        var onTranslate: suspend (String, String, String) -> String = { text, _, _ ->
            "mlkit:$text"
        },
    ) : LanguageTranslation {
        val translateCalls = mutableListOf<Triple<String, String, String>>()
        val prepareCalls = mutableListOf<Triple<String, String, Boolean>>()
        var closed = false

        override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) {
            prepareCalls += Triple(source, target, cellularAllowed)
            ready = true
        }

        override suspend fun isReady(source: String, target: String): Boolean =
            source == target || ready

        override suspend fun translate(text: String, source: String, target: String): String {
            translateCalls += Triple(text, source, target)
            return onTranslate(text, source, target)
        }

        override fun close() {
            closed = true
        }
    }

    @Test
    fun genAiEngineCachesAvailabilityAndNeverTreatsDownloadableAsReady(): Unit = runBlocking {
        var now = 1_000L
        val backend = FakeBackend(status = FeatureStatus.DOWNLOADABLE)
        val engine =
            GenAiTranslationEngine(
                backendFactory = { backend },
                nowMs = { now },
                availableCacheTtlMs = 300_000L,
                unavailableCacheTtlMs = 60_000L,
            )

        assertFalse(engine.isAvailableFor("en", "fr"))
        assertFalse(engine.isAvailableFor("en", "es"))
        assertEquals(1, backend.statusCalls) // cached across calls within TTL

        // Advance past unavailable TTL and flip AICore to AVAILABLE
        now += 61_000L
        backend.status = FeatureStatus.AVAILABLE
        assertTrue(engine.isAvailableFor("en", "fr"))
        assertTrue(engine.isAvailableFor("en", "ja"))
        assertEquals(2, backend.statusCalls) // cached for available TTL

        // DOWNLOADING must also report false
        now += 301_000L
        backend.status = FeatureStatus.DOWNLOADING
        assertFalse(engine.isAvailableFor("en", "fr"))
        assertEquals(3, backend.statusCalls)

        engine.close()
        assertTrue(backend.closed)
        assertFalse(engine.isAvailableFor("en", "fr"))
    }

    @Test
    fun genAiEngineCircuitBreakerOpensAfterThreeErrorsAndRecoversAfterCooldown(): Unit =
        runBlocking {
            var now = 10_000L
            var shouldFail = true
            val backend =
                FakeBackend(status = FeatureStatus.AVAILABLE) { _, _ ->
                    if (shouldFail) throw IOException("AICore transient failure")
                    "Bonjour tout le monde"
                }
            val engine =
                GenAiTranslationEngine(
                    backendFactory = { backend },
                    nowMs = { now },
                    failureThreshold = 3,
                    circuitCooldownMs = 120_000L,
                )

            // 3 consecutive failures trip the circuit breaker
            assertNull(engine.translateOrNull("Hello everyone", "en", "fr"))
            assertNull(engine.translateOrNull("Hello everyone", "en", "fr"))
            assertNull(engine.translateOrNull("Hello everyone", "en", "fr"))
            assertEquals(3, backend.generateCalls)

            // Circuit is now open: zero backend calls during cooldown
            assertFalse(engine.isAvailableFor("en", "fr"))
            assertNull(engine.translateOrNull("Hello everyone", "en", "fr"))
            assertEquals(3, backend.generateCalls)

            // Advance past cooldown: circuit closes and inference succeeds again
            now += 121_000L
            shouldFail = false
            assertTrue(engine.isAvailableFor("en", "fr"))
            assertEquals(
                "Bonjour tout le monde",
                engine.translateOrNull("Hello everyone", "en", "fr"),
            )
            assertEquals(4, backend.generateCalls)
            engine.close()
        }

    @Test
    fun genAiEngineEnforcesPerCallTimeoutAndMasksLiteralsEndToEnd(): Unit = runBlocking {
        var now = 0L
        val backend =
            FakeBackend(status = FeatureStatus.AVAILABLE) { prompt, _ ->
                if (prompt.contains("slow")) {
                    delay(500L)
                    "trop lent"
                } else {
                    assertTrue(prompt.contains("VURL0V"))
                    assertTrue(prompt.contains("VUSR0V"))
                    assertTrue(prompt.contains("VCOD0V"))
                    "Salut VUSR0V regarde VURL0V et VCOD0V"
                }
            }
        val engine =
            GenAiTranslationEngine(
                backendFactory = { backend },
                nowMs = { now },
                inferenceTimeoutMs = 100L,
            )

        assertNull(engine.translateOrNull("This is a slow message", "en", "fr"))
        val translated =
            engine.translateOrNull(
                "Hi @maya check https://vipi.app and `echo hi`",
                "en",
                "fr",
            )
        assertEquals("Salut @maya regarde https://vipi.app et `echo hi`", translated)
        engine.close()
    }

    @Test
    fun hybridUsesZeroStorageGenAiWhenAvailableAndNeverImplicitlyDownloadsFallback(): Unit =
        runBlocking {
            val fallback = FakeFallback(ready = false)
            var genAiResult: String? = "Je dois rendre l'invite plus évidente"
            var genAiWordResult: String? = "invite"
            var genAiClosed = false
            val genAi =
                object : GenAiTranslator {
                    override suspend fun isAvailableFor(source: String, target: String) = true

                    override suspend fun translateOrNull(
                        text: String,
                        source: String,
                        target: String,
                    ) = genAiResult

                    override suspend fun translateWordInContextOrNull(
                        word: String,
                        sentence: String,
                        source: String,
                        target: String,
                    ) = genAiWordResult

                    override fun close() {
                        genAiClosed = true
                    }
                }
            val hybrid = HybridLocalTranslation(fallback = fallback, genAi = genAi)

            // Even with ML Kit pack uninstalled, GenAI availability makes pair ready at 0 MB
            assertTrue(hybrid.requiresStrictPrimaryReadiness)
            assertTrue(LocalTranslation().requiresStrictPrimaryReadiness)
            assertFalse(fallback.requiresStrictPrimaryReadiness)
            assertTrue(hybrid.isReady("en", "fr"))

            assertEquals(
                "Je dois rendre l'invite plus évidente",
                hybrid.translate("I need to make the prompt more obvious", "en", "fr"),
            )
            assertEquals(
                "invite",
                hybrid.translateWordInContext(
                    "prompt",
                    "I need to make the prompt more obvious",
                    "en",
                    "fr",
                ),
            )
            assertTrue(fallback.translateCalls.isEmpty())

            // When GenAI declines at runtime and ML Kit fallback is NOT installed,
            // MUST fail cleanly without calling fallback.translate or triggering a download!
            genAiResult = null
            assertTrue(runCatching { hybrid.translate("Hello world", "en", "fr") }.isFailure)
            assertTrue(fallback.translateCalls.isEmpty())

            // Once fallback pack IS installed (via explicit prepare), fallback serves seamlessly
            hybrid.prepare("en", "fr", cellularAllowed = true)
            assertEquals(1, fallback.prepareCalls.size)
            assertEquals("mlkit:Hello world", hybrid.translate("Hello world", "en", "fr"))
            assertEquals(1, fallback.translateCalls.size)

            genAiWordResult = null
            assertEquals(
                "mlkit:prompt",
                hybrid.translateWordInContext("prompt", "Fix the prompt", "en", "fr"),
            )
            assertEquals(2, fallback.translateCalls.size)

            hybrid.close()
            assertTrue(genAiClosed)
            assertTrue(fallback.closed)
        }

    @Test
    fun shallowGate3SkipsPolysemousMistranslationAndAcceptsAttestedOrContextualWord(): Unit =
        runBlocking {
            val sentence = "I need to make the prompt more obvious"
            val tokens =
                listOf(
                    IncrementalWords.Token(19, 25, "prompt", "prompt"),
                    IncrementalWords.Token(31, 38, "obvious", "obvious"),
                )
            // Find an ID whose deterministic candidateStart picks "prompt" (index 0) first
            val idPickingPromptFirst =
                (0..100).map { "gate3-$it" }.first { IncrementalWords.candidateStart(it, 2) == 0 }

            // 1. ML Kit style isolated translation: "prompt" -> "rapide" fails Gate 3 against
            // "Je dois rendre l'invite plus évidente", so pipeline skips to "obvious" -> "évident".
            var sentenceCalls = 0
            val wordCalls = mutableListOf<String>()
            val mlKitResult =
                selectAttestedNativeCandidate(
                    id = idPickingPromptFirst,
                    text = sentence,
                    target = "fr",
                    distinctTokenCount = 7,
                    candidates = tokens,
                    mayIntroduce = true,
                    translateFullSentence = {
                        sentenceCalls++
                        "Je dois rendre l'invite plus évidente"
                    },
                    translateWordInContext = { word ->
                        wordCalls += word
                        when (word) {
                            "prompt" -> "rapide"
                            "obvious" -> "évident"
                            else -> error("unexpected $word")
                        }
                    },
                    normalizeForInput = { it.lowercase(Locale.ROOT) },
                )
            assertEquals(1, sentenceCalls) // computed lazily at most once!
            assertEquals(listOf("prompt", "obvious"), wordCalls)
            assertEquals("obvious", mlKitResult?.token?.text)
            assertEquals("évident", mlKitResult?.translated)

            // 2. Tier 0 GenAI contextual translation: "prompt" -> "invite" passes Gate 3
            // immediately!
            val genAiResult =
                selectAttestedNativeCandidate(
                    id = idPickingPromptFirst,
                    text = sentence,
                    target = "fr",
                    distinctTokenCount = 7,
                    candidates = tokens,
                    mayIntroduce = true,
                    translateFullSentence = { "Je dois rendre l'invite plus évidente" },
                    translateWordInContext = { word ->
                        if (word == "prompt") "invite" else "évident"
                    },
                    normalizeForInput = { it.lowercase(Locale.ROOT) },
                )
            assertEquals("prompt", genAiResult?.token?.text)
            assertEquals("invite", genAiResult?.translated)

            // 3. No new words / mayIntroduce == false / single-word message make zero sentence
            // calls
            var extraCalls = 0
            assertNull(
                selectAttestedNativeCandidate(
                    id = idPickingPromptFirst,
                    text = sentence,
                    target = "fr",
                    distinctTokenCount = 7,
                    candidates = tokens,
                    mayIntroduce = false,
                    translateFullSentence = {
                        extraCalls++
                        "should not run"
                    },
                    translateWordInContext = {
                        extraCalls++
                        "should not run"
                    },
                    normalizeForInput = { it.lowercase(Locale.ROOT) },
                )
            )
            assertEquals(0, extraCalls)

            val singleWord =
                selectAttestedNativeCandidate(
                    id = "single",
                    text = "water",
                    target = "es",
                    distinctTokenCount = 1,
                    candidates = listOf(IncrementalWords.Token(0, 5, "water", "water")),
                    mayIntroduce = true,
                    translateFullSentence = {
                        extraCalls++
                        "agua"
                    },
                    translateWordInContext = { "agua" },
                    normalizeForInput = { it.lowercase(Locale.ROOT) },
                )
            assertEquals(0, extraCalls)
            assertEquals("agua", singleWord?.translated)

            // 4. Stub returning echo, blank, or throwing on full sentence degrades gracefully
            for (stubBehavior in
                listOf<suspend () -> String>(
                    { sentence },
                    { "" },
                    { throw IOException("stub only handles words") },
                )) {
                val degraded =
                    selectAttestedNativeCandidate(
                        id = idPickingPromptFirst,
                        text = sentence,
                        target = "fr",
                        distinctTokenCount = 7,
                        candidates = tokens,
                        mayIntroduce = true,
                        translateFullSentence = stubBehavior,
                        translateWordInContext = { "rapide" },
                        normalizeForInput = { it.lowercase(Locale.ROOT) },
                    )
                assertEquals("prompt", degraded?.token?.text)
                assertEquals("rapide", degraded?.translated)
            }

            // 5. If NO candidate attests against a real full-sentence translation, abstain cleanly
            val noneAttest =
                selectAttestedNativeCandidate(
                    id = idPickingPromptFirst,
                    text = sentence,
                    target = "fr",
                    distinctTokenCount = 7,
                    candidates = tokens,
                    mayIntroduce = true,
                    translateFullSentence = { "Je dois rendre l'invite plus évidente" },
                    translateWordInContext = { "complètement faux" },
                    normalizeForInput = { it.lowercase(Locale.ROOT) },
                )
            assertNull(noneAttest)
        }
}
