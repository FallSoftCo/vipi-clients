package co.fallsoft.vipi

import co.fallsoft.vipi.chat.LiveComposerLensController
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.LiveComposerLensPhase
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import co.fallsoft.vipi.immersion.previewLiveDraft
import co.fallsoft.vipi.readings.FullMessageReading
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveComposerLensTest {
    private class RecordingVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false
        val putCalls = mutableListOf<Pair<String, String>>()
        val removeCalls = mutableListOf<Pair<String, String>>()

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested vault transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (error: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw error
            } finally {
                inTx = false
            }
        }

        private fun checkTx() = check(inTx) { "Transaction required" }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            putCalls += kind to id
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            checkTx()
            removeCalls += kind to id
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> {
            checkTx()
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    private class FakeTranslator(
        var readyDirections: Set<Pair<String, String>> = setOf("en" to "es", "es" to "en"),
        var onTranslate: suspend (String, String, String) -> String = { text, src, dst ->
            "$dst:$text"
        },
        var onWordInContext: suspend (String, String, String, String) -> String =
            { word, _, _, dst ->
                "$dst:$word"
            },
    ) : LanguageTranslation {
        val translateCalls = mutableListOf<Triple<String, String, String>>()
        val prepareCalls = AtomicInteger(0)

        override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) {
            prepareCalls.incrementAndGet()
        }

        override suspend fun isReady(source: String, target: String): Boolean =
            source == target || (source to target) in readyDirections

        override suspend fun translate(text: String, source: String, target: String): String {
            translateCalls += Triple(text, source, target)
            return onTranslate(text, source, target)
        }

        override suspend fun translateWordInContext(
            word: String,
            sentence: String,
            source: String,
            target: String,
        ): String {
            translateCalls += Triple(word, source, target)
            return onWordInContext(word, sentence, source, target)
        }

        override fun close() = Unit
    }

    private class MapDetector(private val byText: Map<String, String>) :
        MessageTranslationLanguage {
        override suspend fun identify(text: String): String? = byText[text]

        override fun close() = Unit
    }

    private fun testTranslation(
        mode: ImmersionMode,
        vault: VaultStore? = null,
        translator: LanguageTranslation = FakeTranslator(),
        detector: MessageTranslationLanguage = MapDetector(emptyMap()),
    ): ConversationTranslation =
        ConversationTranslation(
            context = null,
            source = "en",
            target = "es",
            store = vault?.let(::FullMessageTranslationStore),
            translator = translator,
            language = detector,
            reading = { _, _ -> FullMessageReading.notNeeded() },
            mode = mode,
            romanizedNormalizer = null,
            mainDispatcher = Dispatchers.Unconfined,
        )

    private suspend fun awaitCondition(timeoutMs: Long = 2_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!predicate()) {
            if (System.currentTimeMillis() >= deadline) {
                error("Timed out awaiting condition")
            }
            delay(10)
        }
    }

    @Test
    fun controllerDebouncesCancelsStaleKeystrokesAndHonorsTapToReveal(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val translator = FakeTranslator(onTranslate = { text, _, _ -> "es:$text" })
        val owner = testTranslation(ImmersionMode.FULL_MESSAGES, translator = translator)
        val controller =
            LiveComposerLensController(
                scope = scope,
                isPairReady = { owner.translator.isReady(owner.source, owner.target) },
                resolvePreview = { owner.previewLiveDraft(it) },
                debounceMs = 60L,
            )
        try {
            controller.refreshReadiness()
            awaitCondition { controller.state.pairReady }

            // Single character never triggers translation.
            controller.onEditorChanged("H", selectionCollapsed = true, cursorAtEnd = true)
            delay(120)
            assertFalse(controller.state.lensVisible)
            assertTrue(translator.translateCalls.isEmpty())

            // Rapid typing cancels earlier drafts and resolves only the final one after idle pause.
            controller.onEditorChanged("He", selectionCollapsed = true, cursorAtEnd = true)
            delay(20)
            controller.onEditorChanged("Hel", selectionCollapsed = true, cursorAtEnd = true)
            delay(20)
            controller.onEditorChanged("Hello", selectionCollapsed = true, cursorAtEnd = true)
            awaitCondition { controller.state.lensVisible }
            assertEquals("es:Hello", controller.state.preview?.displayText)
            assertEquals(listOf(Triple("Hello", "en", "es")), translator.translateCalls)

            // Tapping to reveal drops lens immediately and stays revealed past another idle window.
            controller.onTapToReveal()
            assertFalse(controller.state.lensVisible)
            assertEquals("Hello", controller.state.revealedDraftText)
            delay(120)
            assertFalse(controller.state.lensVisible)
            assertEquals(1, translator.translateCalls.size)

            // New edit re-arms after pause.
            controller.onEditorChanged("Hello!", selectionCollapsed = true, cursorAtEnd = true)
            awaitCondition { controller.state.lensVisible }
            assertEquals("es:Hello!", controller.state.preview?.displayText)
            assertEquals(LiveComposerLensPhase.LENS_VISIBLE, controller.state.phase)

            // Mid-sentence cursor or range selection immediately exits LENS_VISIBLE.
            controller.onEditorChanged("Hello!", selectionCollapsed = true, cursorAtEnd = false)
            assertFalse(controller.state.lensVisible)
            controller.onEditorChanged("Hello!", selectionCollapsed = true, cursorAtEnd = true)
            awaitCondition { controller.state.lensVisible }
            controller.onEditorChanged("Hello!", selectionCollapsed = false, cursorAtEnd = false)
            assertFalse(controller.state.lensVisible)
            assertEquals(0, translator.prepareCalls.get())
        } finally {
            controller.close()
            scope.cancel()
            owner.close()
        }
    }

    @Test
    fun controllerDiscardsInFlightTranslationWhenKeystrokeOrUnreadyOccurs(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val translator =
            FakeTranslator(
                onTranslate = { text, _, _ ->
                    if (text == "First") {
                        started.complete(Unit)
                        gate.await()
                    }
                    "es:$text"
                }
            )
        val owner = testTranslation(ImmersionMode.FULL_MESSAGES, translator = translator)
        val controller =
            LiveComposerLensController(
                scope = scope,
                isPairReady = { owner.translator.isReady(owner.source, owner.target) },
                resolvePreview = { owner.previewLiveDraft(it) },
                debounceMs = 20L,
            )
        try {
            controller.refreshReadiness()
            awaitCondition { controller.state.pairReady }

            controller.onEditorChanged("First", selectionCollapsed = true, cursorAtEnd = true)
            withTimeout(2_000) { started.await() }

            // Edit arrives while "First" translation is in flight; stale result must never appear.
            controller.onEditorChanged("Second", selectionCollapsed = true, cursorAtEnd = true)
            gate.complete(Unit)
            awaitCondition { controller.state.lensVisible }
            assertEquals("Second", controller.state.preview?.sourceText)
            assertEquals("es:Second", controller.state.preview?.displayText)

            // Unready pair blocks all preview translation.
            translator.readyDirections = emptySet()
            translator.translateCalls.clear()
            controller.onTranslationContextChanged()
            awaitCondition { !controller.state.pairReady }
            controller.onEditorChanged(
                "Blocked draft",
                selectionCollapsed = true,
                cursorAtEnd = true,
            )
            delay(80)
            assertFalse(controller.state.lensVisible)
            assertTrue(translator.translateCalls.isEmpty())
        } finally {
            controller.close()
            scope.cancel()
            owner.close()
        }
    }

    @Test
    fun deepModeSupportsBidirectionalMeaningAndSuppressesEqualOutput(): Unit = runBlocking {
        val vault = RecordingVaultStore()
        val translator =
            FakeTranslator(
                readyDirections = setOf("en" to "es", "es" to "en"),
                onTranslate = { text, src, dst ->
                    when {
                        src == "en" && dst == "es" && text == "Coffee tonight?" ->
                            "¿Café esta noche?"
                        src == "es" && dst == "en" && text == "¿Café esta noche?" ->
                            "Coffee tonight?"
                        src == "en" && dst == "es" && text == "OK" -> "ok"
                        else -> text
                    }
                },
            )
        val detector =
            MapDetector(
                mapOf(
                    "Coffee tonight?" to "en",
                    "¿Café esta noche?" to "es",
                    "OK" to "en",
                )
            )
        val owner = testTranslation(ImmersionMode.FULL_MESSAGES, vault, translator, detector)
        try {
            // Forward source -> target
            val forward = owner.previewLiveDraft("Coffee tonight?")
            assertNotNull(forward)
            assertEquals("¿Café esta noche?", forward!!.preview.displayText)
            assertEquals("¿Café esta noche?", forward.preview.spokenText)
            assertEquals("es", forward.preview.spokenLanguage)
            assertFalse(forward.preview.isReverseMeaning)

            // Reverse target -> source sanity check keeps original target text speakable
            val reverse = owner.previewLiveDraft("¿Café esta noche?")
            assertNotNull(reverse)
            assertEquals("Coffee tonight?", reverse!!.preview.displayText)
            assertEquals("¿Café esta noche?", reverse.preview.spokenText)
            assertEquals("es", reverse.preview.spokenLanguage)
            assertTrue(reverse.preview.isReverseMeaning)

            // Output matching input (case-insensitive) suppresses preview cleanly
            assertNull(owner.previewLiveDraft("OK"))

            // Reverse direction missing -> suppressed quietly without failing preparation
            translator.readyDirections = setOf("en" to "es")
            assertNull(owner.previewLiveDraft("¿Café esta noche?"))
            assertFalse(owner.preparationFailed)
            assertTrue(vault.putCalls.isEmpty())
        } finally {
            owner.close()
        }
    }

    @Test
    fun shallowModeProducesReadOnlyPreviewWithZeroVaultMutation(): Unit = runBlocking {
        val vault = RecordingVaultStore()
        val translator =
            FakeTranslator(
                readyDirections = setOf("en" to "es", "es" to "en"),
                onTranslate = { text, src, dst ->
                    when {
                        src == "en" && dst == "es" && text == "Let us drink coffee" ->
                            "Bebamos café"
                        src == "en" && dst == "es" && text == "Good morning" -> "Buenos días"
                        src == "es" && dst == "en" && text == "Buenos días" -> "Good morning"
                        else -> text
                    }
                },
                onWordInContext = { word, _, _, _ ->
                    when (word.lowercase()) {
                        "coffee" -> "café"
                        "drink" -> "beber"
                        "let" -> "dejar"
                        "us" -> "nos"
                        else -> word
                    }
                },
            )
        val detector =
            MapDetector(
                mapOf(
                    "Let us drink coffee" to "en",
                    "Good morning" to "en",
                    "Buenos días" to "es",
                )
            )
        val owner = testTranslation(ImmersionMode.NEW_WORD, vault, translator, detector)
        try {
            // Shallow mode replaces an attested target word (or falls back quietly) with zero vault
            // writes.
            val shallow = owner.previewLiveDraft("Let us drink coffee")
            assertNotNull(shallow)
            assertTrue(shallow!!.preview.displayText != "Let us drink coffee")
            assertEquals("es", shallow.preview.spokenLanguage)
            assertTrue(shallow.preview.spokenText.isNotBlank())
            assertTrue(
                "Shallow drafting must NEVER mutate IntroducedWords or message store",
                vault.putCalls.isEmpty() && vault.removeCalls.isEmpty(),
            )

            // If word-in-context echoes original word (unhelpful), quiet source->target fallback
            // displays cleanly.
            val fallback = owner.previewLiveDraft("Good morning")
            assertNotNull(fallback)
            assertEquals("Buenos días", fallback!!.preview.displayText)
            assertEquals("Buenos días", fallback.preview.spokenText)
            assertNull(fallback.prepared)
            assertTrue(vault.putCalls.isEmpty())

            // Target-language draft in shallow mode shows reverse meaning while staying speakable
            // in target.
            val reverse = owner.previewLiveDraft("Buenos días")
            assertNotNull(reverse)
            assertEquals("Good morning", reverse!!.preview.displayText)
            assertEquals("Buenos días", reverse.preview.spokenText)
            assertEquals("es", reverse.preview.spokenLanguage)
            assertTrue(reverse.preview.isReverseMeaning)
            assertTrue(vault.putCalls.isEmpty())

            // Even after an earlier message initialized word-index and IntroducedWords,
            // drafting in Shallow mode must perform zero vault writes while reusing known words.
            owner.resolve("prior-msg", "coffee")
            assertTrue(vault.putCalls.isNotEmpty())
            vault.putCalls.clear()
            vault.removeCalls.clear()

            val withKnown = owner.previewLiveDraft("Let us drink coffee")
            assertNotNull(withKnown)
            assertTrue(withKnown!!.preview.targetHighlights.isNotEmpty())
            assertTrue(withKnown.preview.displayText.contains("café"))
            assertTrue(vault.putCalls.isEmpty() && vault.removeCalls.isEmpty())
            assertEquals(0, translator.prepareCalls.get())
        } finally {
            owner.close()
        }
    }

    @Test
    fun sendHandoffSeedsWarmCacheAndAvoidsDuplicateTranslation(): Unit = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val translator =
            FakeTranslator(
                onTranslate = { text, src, dst ->
                    if (src == "en" && dst == "es" && text == "See you soon") "Hasta pronto"
                    else text
                }
            )
        val owner =
            testTranslation(
                ImmersionMode.FULL_MESSAGES,
                translator = translator,
                detector = MapDetector(mapOf("See you soon" to "en")),
            )
        val controller =
            LiveComposerLensController(
                scope = scope,
                isPairReady = { owner.translator.isReady(owner.source, owner.target) },
                resolvePreview = { owner.previewLiveDraft(it) },
                debounceMs = 20L,
            )
        try {
            controller.refreshReadiness()
            awaitCondition { controller.state.pairReady }

            val draft = "See you soon"
            controller.onEditorChanged(draft, selectionCollapsed = true, cursorAtEnd = true)
            awaitCondition { controller.state.lensVisible }
            assertEquals("Hasta pronto", controller.state.preview?.displayText)
            val translateCallsBeforeSend = translator.translateCalls.size

            // Send handoff preserves authentic original draft and warms the timeline cache by
            // message ID.
            val prepared = controller.consumePreparedForSend(draft)
            assertNotNull(prepared)
            assertEquals(draft, prepared!!.original)
            assertEquals("Hasta pronto", prepared.practiceText)

            val sentId = UUID.randomUUID().toString()
            owner.seedPreparedTranslation(sentId, draft, prepared)

            val immediateState = owner.state(sentId, draft)
            assertEquals(MessageTranslationPhase.READY, immediateState?.phase)
            assertEquals("Hasta pronto", immediateState?.value?.practiceText)

            // Resolving the newly committed bubble reuses the seeded entry with zero extra model
            // calls.
            val resolved = owner.resolve(sentId, draft)
            assertEquals("Hasta pronto", resolved.practiceText)
            assertEquals(translateCallsBeforeSend, translator.translateCalls.size)

            // Also verify stagePreparedTranslation -> consumeStagedTranslation path used by media
            // captions.
            val stagedCopy: FullMessageTranslation = prepared
            owner.stagePreparedTranslation(draft, stagedCopy)
            assertEquals(stagedCopy, owner.consumeStagedTranslation(draft))
            assertNull(owner.consumeStagedTranslation(draft))
        } finally {
            controller.close()
            scope.cancel()
            owner.close()
        }
    }
}
