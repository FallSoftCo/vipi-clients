package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.GenAiBackend
import co.fallsoft.vipi.immersion.GenAiGeneration
import co.fallsoft.vipi.immersion.GenAiTranslationEngine
import co.fallsoft.vipi.immersion.GenAiTranslator
import co.fallsoft.vipi.immersion.HybridLocalTranslation
import co.fallsoft.vipi.immersion.IncrementalWords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.LocalTranslation
import co.fallsoft.vipi.immersion.requiresStrictPrimaryReadiness
import co.fallsoft.vipi.immersion.selectAttestedNativeCandidate
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class GenAiHybridTranslationTest {
    private class FakeBackend(
        var status: Int = FeatureStatus.AVAILABLE,
        var generator: suspend (String, Int) -> GenAiGeneration? = { _, _ -> null },
    ) : GenAiBackend {
        var statusCalls = 0
        var generateCalls = 0
        var closed = false

        override suspend fun checkStatus(): Int {
            statusCalls++
            return status
        }

        override suspend fun generate(prompt: String, maxOutputTokens: Int): GenAiGeneration? {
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
        var onClose: () -> Unit = {},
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
            onClose()
        }
    }

    @Test
    fun genAiEngineCachesNegativeStatusesOnlyAndReverifiesLiveBeforeGenerate(): Unit = runBlocking {
        var now = 1_000L
        val backend =
            FakeBackend(status = FeatureStatus.DOWNLOADABLE) { _, _ ->
                GenAiGeneration("Bonjour")
            }
        val engine =
            GenAiTranslationEngine(
                backendFactory = { backend },
                nowMs = { now },
                unavailableCacheTtlMs = 60_000L,
            )

        // DOWNLOADABLE is cached negatively for TTL so unsupported devices pay zero repeated IPC
        assertFalse(engine.isAvailableFor("en", "fr"))
        assertFalse(engine.isAvailableFor("en", "es"))
        assertNull(engine.translateOrNull("Hello my friend", "en", "fr"))
        assertEquals(1, backend.statusCalls)
        assertEquals(0, backend.generateCalls)

        // Advance past negative TTL and flip AICore to AVAILABLE
        now += 61_000L
        backend.status = FeatureStatus.AVAILABLE
        assertTrue(engine.isAvailableFor("en", "fr"))
        assertEquals(2, backend.statusCalls)

        // Now AICore transitions AVAILABLE -> DOWNLOADABLE before inference:
        // live pre-inference check MUST abort BEFORE calling generate (zero implicit download!).
        backend.status = FeatureStatus.DOWNLOADABLE
        assertNull(engine.translateOrNull("Hello my friend", "en", "fr"))
        assertEquals(3, backend.statusCalls)
        assertEquals(0, backend.generateCalls)

        // Transition cached negatively immediately -> next call skips IPC within TTL
        assertNull(engine.translateOrNull("Hello my friend", "en", "fr"))
        assertEquals(3, backend.statusCalls)
        assertEquals(0, backend.generateCalls)

        // DOWNLOADING after TTL also reports false and never generates
        now += 61_000L
        backend.status = FeatureStatus.DOWNLOADING
        assertFalse(engine.isAvailableFor("en", "fr"))
        assertEquals(4, backend.statusCalls)
        assertEquals(0, backend.generateCalls)

        engine.close()
        assertTrue(backend.closed)
        assertFalse(engine.isAvailableFor("en", "fr"))
    }

    @Test
    fun genAiEngineRejectsNonAllowlistedLanguagesWithoutIpcAndRejectsTruncatedOutputs(): Unit =
        runBlocking {
            val backend =
                FakeBackend(status = FeatureStatus.AVAILABLE) { _, _ ->
                    GenAiGeneration("Je dois rendre", truncated = true)
                }
            val engine = GenAiTranslationEngine(backendFactory = { backend })

            // Low-resource languages (sw, cy, eo, ht, ga, mt, is) bypass GenAI with 0 IPC calls
            for (lang in listOf("sw", "cy", "eo", "ht", "ga", "mt", "is")) {
                assertFalse(engine.isAvailableFor("en", lang))
                assertNull(engine.translateOrNull("Hello friend", "en", lang))
                assertNull(
                    engine.translateWordInContextOrNull("friend", "Hello friend", "en", lang)
                )
            }
            assertEquals(0, backend.statusCalls)
            assertEquals(0, backend.generateCalls)

            // MAX_TOKENS truncated outputs are rejected for both sentence & contextual word
            assertNull(engine.translateOrNull("I need to make the prompt more obvious", "en", "fr"))
            assertNull(
                engine.translateWordInContextOrNull(
                    "prompt",
                    "I need to make the prompt more obvious",
                    "en",
                    "fr",
                )
            )
            assertEquals(2, backend.generateCalls)
            engine.close()
        }

    @Test
    fun genAiEngineBackgroundBlockedAndFirstBusyNeverTripCircuitBreaker(): Unit = runBlocking {
        var now = 10_000L
        var mode = "bg"
        val backend =
            FakeBackend(status = FeatureStatus.AVAILABLE) { _, _ ->
                when (mode) {
                    "bg" ->
                        throw GenAiException(
                            "Background blocked",
                            null,
                            GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED,
                        )
                    "busy" ->
                        throw GenAiException(
                            "Engine busy",
                            null,
                            GenAiException.ErrorCode.BUSY,
                        )
                    "err" -> throw IOException("AICore crash")
                    else -> GenAiGeneration("Bonjour tout le monde")
                }
            }
        val engine =
            GenAiTranslationEngine(
                backendFactory = { backend },
                nowMs = { now },
                failureThreshold = 3,
                circuitCooldownMs = 120_000L,
            )

        // 5 consecutive BACKGROUND_USE_BLOCKED errors must NEVER trip circuit breaker
        repeat(5) { assertNull(engine.translateOrNull("Hello everyone today", "en", "fr")) }
        mode = "ok"
        assertEquals(
            "Bonjour tout le monde",
            engine.translateOrNull("Hello everyone today", "en", "fr"),
        )

        // Single transient BUSY does NOT trip or accumulate toward circuit breaker
        mode = "busy"
        assertNull(engine.translateOrNull("Hello everyone today", "en", "fr"))
        mode = "ok"
        assertEquals(
            "Bonjour tout le monde",
            engine.translateOrNull("Hello everyone today", "en", "fr"),
        )

        // 3 consecutive real IOExceptions trip circuit breaker and cool down cleanly
        mode = "err"
        val beforeErrCalls = backend.generateCalls
        repeat(3) { assertNull(engine.translateOrNull("Hello everyone today", "en", "fr")) }
        assertEquals(beforeErrCalls + 3, backend.generateCalls)

        // Circuit open: zero backend calls during cooldown
        assertFalse(engine.isAvailableFor("en", "fr"))
        assertNull(engine.translateOrNull("Hello everyone today", "en", "fr"))
        assertEquals(beforeErrCalls + 3, backend.generateCalls)

        // Advance past cooldown: circuit recovers
        now += 121_000L
        mode = "ok"
        assertTrue(engine.isAvailableFor("en", "fr"))
        assertEquals(
            "Bonjour tout le monde",
            engine.translateOrNull("Hello everyone today", "en", "fr"),
        )
        engine.close()

        // Short utterances (<= 2 words) bypass Tier 0 Gemini Nano with zero IPC calls
        val shortBypassBackend =
            FakeBackend(status = FeatureStatus.AVAILABLE) { _, _ -> GenAiGeneration("unused") }
        val shortEngine = GenAiTranslationEngine(backendFactory = { shortBypassBackend })
        for (shortText in listOf("ok", "omw", "got it", "Hello world")) {
            assertNull(shortEngine.translateOrNull(shortText, "en", "fr"))
        }
        assertEquals(0, shortBypassBackend.statusCalls)
        assertEquals(0, shortBypassBackend.generateCalls)
        shortEngine.close()
    }

    @Test
    fun genAiEngineEnforcesPerCallTimeoutAndMasksLiteralsEndToEnd(): Unit = runBlocking {
        val backend =
            FakeBackend(status = FeatureStatus.AVAILABLE) { prompt, _ ->
                if (prompt.contains("slow")) {
                    delay(500L)
                    GenAiGeneration("trop lent")
                } else {
                    assertTrue(prompt.contains("VURL0V"))
                    assertTrue(prompt.contains("VUSR0V"))
                    assertTrue(prompt.contains("VCOD0V"))
                    GenAiGeneration("Salut VUSR0V regarde VURL0V et VCOD0V")
                }
            }
        val engine =
            GenAiTranslationEngine(
                backendFactory = { backend },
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
    fun hybridEnforcesFallbackOfflineFloorHandlesLiteralsAndSuppressesDualCloseErrors(): Unit =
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

            assertTrue(hybrid.requiresStrictPrimaryReadiness)
            assertTrue(LocalTranslation().requiresStrictPrimaryReadiness)
            assertFalse(fallback.requiresStrictPrimaryReadiness)

            // Readiness requires installed ML Kit fallback pack (guaranteed universal offline
            // floor)
            assertFalse(hybrid.isReady("en", "fr"))
            assertTrue(hybrid.isReady("en", "en"))

            // Pure-literal / non-letter text returns verbatim without unnecessary fallback error
            assertEquals("123 😀!", hybrid.translate("123 😀!", "en", "fr"))
            assertTrue(fallback.translateCalls.isEmpty())

            // Explicit prepare installs fallback pack -> isReady becomes true
            hybrid.prepare("en", "fr", cellularAllowed = true)
            assertEquals(1, fallback.prepareCalls.size)
            assertTrue(hybrid.isReady("en", "fr"))

            // Tier 0 GenAI serves happy path with zero ML Kit fallback calls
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

            // When GenAI returns null, ML Kit fallback serves seamlessly
            genAiResult = null
            assertEquals("mlkit:Hello world", hybrid.translate("Hello world", "en", "fr"))
            genAiWordResult = null
            assertEquals(
                "mlkit:prompt",
                hybrid.translateWordInContext("prompt", "Fix the prompt", "en", "fr"),
            )
            assertEquals(2, fallback.translateCalls.size)

            // Never implicitly downloads if fallback becomes unready before runtime fallback
            fallback.ready = false
            assertTrue(runCatching { hybrid.translate("Hello world", "en", "fr") }.isFailure)
            assertEquals(2, fallback.translateCalls.size)

            hybrid.close()
            assertTrue(genAiClosed)
            assertTrue(fallback.closed)

            // Dual close failures preserve fallback exception via addSuppressed
            val primaryErr = IOException("genai close")
            val secondaryErr = IOException("fallback close")
            val dualFailHybrid =
                HybridLocalTranslation(
                    fallback = FakeFallback(onClose = { throw secondaryErr }),
                    genAi =
                        object : GenAiTranslator {
                            override suspend fun isAvailableFor(source: String, target: String) =
                                false

                            override suspend fun translateOrNull(
                                text: String,
                                source: String,
                                target: String,
                            ): String? = null

                            override suspend fun translateWordInContextOrNull(
                                word: String,
                                sentence: String,
                                source: String,
                                target: String,
                            ): String? = null

                            override fun close() {
                                throw primaryErr
                            }
                        },
                )
            val caught = runCatching { dualFailHybrid.close() }.exceptionOrNull()
            assertSame(primaryErr, caught)
            assertArrayEquals(arrayOf<Throwable>(secondaryErr), caught!!.suppressed)
        }

    @Test
    fun shallowGate3HoistsReadinessCapsRejectedProbesAndHandlesPolysemy(): Unit = runBlocking {
        val sentence = "I need to make the prompt more obvious"
        val tokens =
            listOf(
                IncrementalWords.Token(19, 25, "prompt", "prompt"),
                IncrementalWords.Token(31, 38, "obvious", "obvious"),
            )
        val idPickingPromptFirst =
            (0..100).map { "gate3-$it" }.first { IncrementalWords.candidateStart(it, 2) == 0 }

        // 1. ML Kit isolated translation: "prompt" -> "rapide" fails Gate 3, skips to "obvious" ->
        // "évident"; readiness checked ONCE and full sentence translated ONCE.
        var readyChecks = 0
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
                ensureReady = { readyChecks++ },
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
        assertEquals(1, readyChecks)
        assertEquals(1, sentenceCalls)
        assertEquals(listOf("prompt", "obvious"), wordCalls)
        assertEquals("obvious", mlKitResult?.token?.text)
        assertEquals("évident", mlKitResult?.translated)

        // 2. Tier 0 GenAI contextual translation: "prompt" -> "invite" passes Gate 3 immediately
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

        // 3. No new words / mayIntroduce == false / single-word message make zero sentence calls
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

        // 5. Idiomatic long message where NO candidate attests caps probes at 6 and abstains
        val manyTokens =
            (1..12).map { i ->
                val w = "word$i"
                IncrementalWords.Token(0, w.length, w, w)
            }
        var longReadyChecks = 0
        var longWordProbes = 0
        val capped =
            selectAttestedNativeCandidate(
                id = "idiomatic-long",
                text = manyTokens.joinToString(" ") { it.text },
                target = "fr",
                distinctTokenCount = manyTokens.size,
                candidates = manyTokens,
                mayIntroduce = true,
                ensureReady = { longReadyChecks++ },
                translateFullSentence = { "C'est une expression complètement différente" },
                translateWordInContext = {
                    longWordProbes++
                    "inexistant"
                },
                normalizeForInput = { it.lowercase(Locale.ROOT) },
            )
        assertNull(capped)
        assertEquals(1, longReadyChecks)
        assertEquals(6, longWordProbes)
    }
}
