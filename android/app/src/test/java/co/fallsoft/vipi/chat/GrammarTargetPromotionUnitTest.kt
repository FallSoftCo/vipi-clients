package co.fallsoft.vipi.chat

import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.GrammarSheetTarget
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationLanguage
import co.fallsoft.vipi.readings.FullMessageReading
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GrammarTargetPromotionUnitTest {
    private class StubLanguageTranslation(
        private val translatedByText: Map<String, String> = emptyMap()
    ) : LanguageTranslation {
        override suspend fun isReady(source: String, target: String): Boolean = true

        override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) =
            Unit

        override suspend fun translate(text: String, source: String, target: String): String =
            translatedByText[text] ?: text

        override fun close() = Unit
    }

    private class StubLanguageDetector(private val byText: Map<String, String> = emptyMap()) :
        MessageTranslationLanguage {
        override suspend fun identify(text: String): String? = byText[text]

        override fun close() = Unit
    }

    private fun testTranslation(
        mode: ImmersionMode,
        target: String = "es",
        translatedByText: Map<String, String> = emptyMap(),
        languageByText: Map<String, String> = emptyMap(),
    ) =
        ConversationTranslation(
            context = null,
            source = "en",
            target = target,
            store = null,
            translator = StubLanguageTranslation(translatedByText),
            language = StubLanguageDetector(languageByText),
            reading = { _, _ -> FullMessageReading.notNeeded() },
            mode = mode,
            romanizedNormalizer = null,
            mainDispatcher = Dispatchers.Unconfined,
        )

    @Test
    fun promoteToFullGrammarWithExplicitTargetOverridesStaleFactory() {
        val actions = TranscriptActions()
        val messageId = "msg-42"
        val rawOriginal = "I'm on my way"
        val spanishTranslation = "Ya voy en camino"

        actions.registerGrammarTargetFactory(messageId) {
            GrammarSheetTarget(
                messageId = messageId,
                text = rawOriginal,
                language = "es",
            )
        }

        val inlineTarget =
            GrammarSheetTarget(
                messageId = messageId,
                text = spanishTranslation,
                language = "es",
                initialZoomLevel = 1,
                initialTokIdx = -1,
            )

        actions.promoteToFullGrammar(
            messageId = messageId,
            initialTokIdx = 2,
            explicitTarget = inlineTarget,
        )

        assertEquals(messageId, actions.inlineGrammarMessageId)
        val promoted = actions.grammarTarget
        assertNotNull(promoted)
        assertEquals(messageId, promoted?.messageId)
        assertEquals(spanishTranslation, promoted?.text)
        assertEquals("es", promoted?.language)
        assertEquals(2, promoted?.initialZoomLevel)
        assertEquals(2, promoted?.initialTokIdx)
    }

    @Test
    fun replacingFactoryForRecreatedTranslationSameTargetResolvesTranslatedPracticeText(): Unit =
        runBlocking {
            val actions = TranscriptActions()
            val messageId = "msg-99"
            val rawOriginal = "I'm on my way"
            val spanishTranslation = "Ya voy en camino"
            val shallowOwner = testTranslation(mode = ImmersionMode.NEW_WORD, target = "es")
            val deepOwner =
                testTranslation(
                    mode = ImmersionMode.FULL_MESSAGES,
                    target = "es",
                    translatedByText = mapOf(rawOriginal to spanishTranslation),
                    languageByText = mapOf(rawOriginal to "en"),
                )
            try {
                // Initially registered against the shallow owner before translation is ready.
                actions.registerGrammarTargetFactory(messageId) {
                    buildGrammarSheetTarget(
                        messageId = messageId,
                        text = rawOriginal,
                        translationState = shallowOwner,
                        renderId = messageId,
                        fallbackLanguage = shallowOwner.target,
                    )
                }
                assertEquals(rawOriginal, actions.grammarTargetFor(messageId)?.text)

                // Recreate ConversationTranslation for the SAME target ("es") and resolve it.
                val resolvedTranslation = deepOwner.resolve(messageId, rawOriginal)
                assertEquals(spanishTranslation, resolvedTranslation.practiceText)

                actions.registerGrammarTargetFactory(messageId) {
                    buildGrammarSheetTarget(
                        messageId = messageId,
                        text = rawOriginal,
                        translationState = deepOwner,
                        renderId = messageId,
                        fallbackLanguage = deepOwner.target,
                    )
                }

                val resolved = actions.grammarTargetFor(messageId, initialZoomLevel = 1)
                assertEquals(spanishTranslation, resolved?.text)
                assertEquals("es", resolved?.language)

                actions.promoteToFullGrammar(messageId, initialTokIdx = 1)
                val promoted = actions.grammarTarget
                assertNotNull(promoted)
                assertEquals(spanishTranslation, promoted?.text)
                assertEquals("es", promoted?.language)
                assertEquals(2, promoted?.initialZoomLevel)
                assertEquals(1, promoted?.initialTokIdx)
            } finally {
                shallowOwner.close()
                deepOwner.close()
            }
        }

    @Test
    fun buildGrammarSheetTargetUsesFallbackLanguageWhenTranslationMissing() {
        val target =
            buildGrammarSheetTarget(
                messageId = "msg-fallback",
                text = "Hola",
                translationState = null,
                renderId = "msg-fallback",
                fallbackLanguage = "es",
            )
        assertEquals("Hola", target.text)
        assertEquals("es", target.language)
    }
}
