package co.fallsoft.vipi

import co.fallsoft.vipi.immersion.BrowserBridgeInbound
import co.fallsoft.vipi.immersion.BrowserLiveDomMode
import co.fallsoft.vipi.immersion.BrowserSegment
import co.fallsoft.vipi.immersion.ImmersionBrowserBridge
import co.fallsoft.vipi.immersion.ImmersionBrowserReaderPolicy
import co.fallsoft.vipi.immersion.ImmersionBrowserTranslator
import co.fallsoft.vipi.immersion.IntroducedWord
import co.fallsoft.vipi.immersion.IntroducedWords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.ReaderArticle
import co.fallsoft.vipi.immersion.ReaderExtractionOutcome
import co.fallsoft.vipi.immersion.ReaderParagraph
import co.fallsoft.vipi.immersion.ReaderParagraphKind
import co.fallsoft.vipi.immersion.ReaderParagraphStatus
import co.fallsoft.vipi.immersion.ReaderTranslationUpdate
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImmersionBrowserTest {
    private class FakeTranslator(
        private val ready: Boolean = true,
        private val failContaining: String? = null,
    ) : LanguageTranslation {
        var calls = 0

        override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) =
            Unit

        override suspend fun isReady(source: String, target: String): Boolean = ready

        override suspend fun translate(text: String, source: String, target: String): String {
            calls++
            if (failContaining != null && text.contains(failContaining)) {
                throw IllegalStateException("simulated translation error")
            }
            return text
                .replace("coffee", "café")
                .replace("morning", "mañana")
                .replace("Good", "Buenos")
                .replace("Visit", "Visita")
                .replace("Story", "Historia")
                .replace("bread", "pan")
        }

        override suspend fun translateWordInContext(
            word: String,
            sentence: String,
            source: String,
            target: String,
        ): String {
            calls++
            return when (word.lowercase()) {
                "coffee" -> "café"
                "morning" -> "mañana"
                "fresh" -> "fresco"
                else -> "[$word]"
            }
        }

        override fun close() = Unit
    }

    @Test
    fun shallowModeNeverLeaksPrivateChatVaultWordsIntoLiveDom() = runBlocking {
        val vocab = IntroducedWords(null)
        vocab.commit(
            IntroducedWord(
                source = "en",
                target = "es",
                key = "coffee",
                translation = "vault-secret-café",
                reading = null,
                readingPolicy = "none",
            )
        )
        vocab.commit(
            IntroducedWord(
                source = "en",
                target = "es",
                key = "morning",
                translation = "vault-secret-mañana",
                reading = null,
                readingPolicy = "none",
            )
        )
        val translator = FakeTranslator(ready = true)
        val browserTranslator = ImmersionBrowserTranslator("en", "es", translator, vocab)

        val result =
            browserTranslator.translateLiveDomBatch(
                listOf(
                    BrowserSegment("t1", "Fresh coffee every morning"),
                    BrowserSegment("t2", "Fresh coffee every morning"),
                ),
                BrowserLiveDomMode.SHALLOW,
            )

        assertFalse(result.modelNotReady)
        assertEquals(2, result.segments.size)
        val first = result.segments[0]
        // C-P1-1: Private E2EE chat vault translations MUST NEVER appear in live DOM rewrites!
        assertFalse(first.immersedText.contains("vault-secret-"))
        // Exactly 1 stateless word selected per segment (never bulk-rewriting private vault hits).
        assertEquals(1, first.highlights.size)
        // t2 hits segment cache without calling translator again.
        assertEquals(1, translator.calls)
        // Vault itself remains untouched.
        assertNull(vocab.word("en", "es", "fresh"))
    }

    @Test
    fun bridgeParsesReaderArticlePayloadsAndHandlesNonReaderableFallback() {
        val articleJson =
            """
            {
              "type": "readerArticle",
              "requestId": "req-reader-1",
              "title": "Morning Coffee Story",
              "byline": "By Ana Silva",
              "siteName": "Cafe Journal",
              "url": "https://example.com/story",
              "isReaderable": true,
              "paragraphs": [
                {"id": "r_1", "kind": "heading", "text": "Why roasts matter"},
                {"id": "r_2", "kind": "paragraph", "text": "Fresh coffee every morning wakes the room."},
                {"id": "r_3", "kind": "quote", "text": "Good bread pairs with dark roast."},
                {"id": "r_4", "kind": "listItem", "text": "Use filtered water."},
                {"id": "r_5", "kind": "paragraph", "text": "   "}
              ]
            }
            """
                .trimIndent()
        val parsed =
            ImmersionBrowserBridge.parseInbound(articleJson)
                as BrowserBridgeInbound.ReaderArticleResult
        assertEquals("req-reader-1", parsed.requestId)
        assertEquals("Morning Coffee Story", parsed.article.title)
        assertEquals("By Ana Silva", parsed.article.byline)
        assertEquals("Cafe Journal", parsed.article.siteName)
        assertTrue(parsed.article.isReaderable)
        assertTrue(parsed.article.canDisplayReader)
        assertEquals(4, parsed.article.paragraphs.size)
        assertEquals(ReaderParagraphKind.HEADING, parsed.article.paragraphs[0].kind)
        assertEquals(ReaderParagraphKind.PARAGRAPH, parsed.article.paragraphs[1].kind)
        assertEquals(ReaderParagraphKind.QUOTE, parsed.article.paragraphs[2].kind)
        assertEquals(ReaderParagraphKind.LIST_ITEM, parsed.article.paragraphs[3].kind)

        val nonReaderableJson =
            """
            {
              "type": "readerArticle",
              "requestId": "req-reader-2",
              "title": "App Shell",
              "byline": "",
              "siteName": "app.example.com",
              "url": "https://app.example.com/",
              "isReaderable": false,
              "paragraphs": []
            }
            """
                .trimIndent()
        val parsedFallback =
            ImmersionBrowserBridge.parseInbound(nonReaderableJson)
                as BrowserBridgeInbound.ReaderArticleResult
        assertFalse(parsedFallback.article.isReaderable)
        assertEquals(
            ReaderExtractionOutcome.FallbackToShallow(showNotice = true),
            ImmersionBrowserReaderPolicy.resolveExtraction(
                parsedFallback.article,
                requestedByUser = true,
            ),
        )
    }

    @Test
    fun bridgeClampsLiveDomBatchToShallowOrOffAndParsesSpeech() {
        val hostileDeepBatch =
            """
            {
              "type": "translateBatch",
              "batchId": "batch_deep",
              "mode": "deep",
              "sourceLanguage": "en",
              "targetLanguage": "es",
              "segments": [{"id": "t1", "text": "Hello world", "kind": "textNode"}]
            }
            """
                .trimIndent()
        val parsedHostile =
            ImmersionBrowserBridge.parseInbound(hostileDeepBatch)
                as BrowserBridgeInbound.TranslateBatch
        assertEquals(BrowserLiveDomMode.OFF, parsedHostile.mode)

        val shallowBatch =
            """
            {
              "type": "translateBatch",
              "batchId": "batch_42",
              "mode": "shallow",
              "sourceLanguage": "en",
              "targetLanguage": "es",
              "segments": [{"id": "t1", "text": "Hello world", "kind": "textNode"}]
            }
            """
                .trimIndent()
        val parsedBatch =
            ImmersionBrowserBridge.parseInbound(shallowBatch) as BrowserBridgeInbound.TranslateBatch
        assertEquals("batch_42", parsedBatch.batchId)
        assertEquals(BrowserLiveDomMode.SHALLOW, parsedBatch.mode)
        assertEquals("t1", parsedBatch.segments.single().id)

        val speechJson =
            """{"type":"speechText","requestId":"r1","text":"Hola mundo","segmentCount":1}"""
        val parsedSpeech =
            ImmersionBrowserBridge.parseInbound(speechJson) as BrowserBridgeInbound.SpeechText
        assertEquals("r1", parsedSpeech.requestId)
        assertEquals("Hola mundo", parsedSpeech.text)
    }

    @Test
    fun readerTranslationStreamsProgressivelyPreservesUrlsAndCaches() = runBlocking {
        val translator = FakeTranslator(ready = true)
        val browserTranslator = ImmersionBrowserTranslator("en", "es", translator, null)
        val article =
            ReaderArticle(
                title = "Good Story",
                byline = "Ana",
                siteName = "example.com",
                url = "https://example.com/story",
                isReaderable = true,
                paragraphs =
                    listOf(
                        ReaderParagraph("r_1", ReaderParagraphKind.HEADING, "Good morning"),
                        ReaderParagraph(
                            "r_2",
                            ReaderParagraphKind.PARAGRAPH,
                            "Visit https://vipi.app for coffee",
                        ),
                        ReaderParagraph("r_3", ReaderParagraphKind.QUOTE, "Good bread"),
                    ),
            )

        val updates = browserTranslator.translateReaderArticle(article).toList()
        assertEquals(4, updates.size)
        assertEquals(ReaderTranslationUpdate.TitleReady("Buenos Historia"), updates[0])

        val p0 = updates[1] as ReaderTranslationUpdate.ParagraphReady
        assertEquals(0, p0.index)
        assertEquals(ReaderParagraphStatus.TRANSLATED, p0.paragraph.status)
        assertEquals("Buenos mañana", p0.paragraph.displayText(revealed = false))
        assertEquals("Good morning", p0.paragraph.displayText(revealed = true))

        val p1 = updates[2] as ReaderTranslationUpdate.ParagraphReady
        assertEquals(1, p1.index)
        assertEquals("Visita https://vipi.app for café", p1.paragraph.displayText(revealed = false))

        val p2 = updates[3] as ReaderTranslationUpdate.ParagraphReady
        assertEquals(2, p2.index)
        assertEquals("Buenos pan", p2.paragraph.displayText(revealed = false))

        val callsAfterFirstPass = translator.calls
        assertEquals(4, callsAfterFirstPass)

        // Second pass serves 100% from bounded session LRU cache.
        val cachedUpdates = browserTranslator.translateReaderArticle(article).toList()
        assertEquals(updates, cachedUpdates)
        assertEquals(callsAfterFirstPass, translator.calls)
        assertEquals("Buenos pan", browserTranslator.cachedReaderTranslation("Good bread"))
    }

    @Test
    fun readerAndShallowRespectModelNotReadyAndPerParagraphFailures() = runBlocking {
        val notReady = FakeTranslator(ready = false)
        val notReadyBrowser = ImmersionBrowserTranslator("en", "es", notReady, null)
        val article =
            ReaderArticle(
                title = "Good Story",
                byline = "",
                siteName = "example.com",
                url = "https://example.com/story",
                isReaderable = true,
                paragraphs =
                    listOf(
                        ReaderParagraph("r_1", ReaderParagraphKind.PARAGRAPH, "Good coffee"),
                        ReaderParagraph("r_2", ReaderParagraphKind.PARAGRAPH, "broken paragraph"),
                        ReaderParagraph("r_3", ReaderParagraphKind.PARAGRAPH, "Good bread"),
                    ),
            )

        val skippedReader = notReadyBrowser.translateReaderArticle(article).toList()
        assertEquals(listOf(ReaderTranslationUpdate.ModelNotReady), skippedReader)
        assertEquals(0, notReady.calls)

        val skippedShallow =
            notReadyBrowser.translateLiveDomBatch(
                listOf(BrowserSegment("t1", "Good coffee")),
                BrowserLiveDomMode.SHALLOW,
            )
        assertTrue(skippedShallow.modelNotReady)
        assertEquals("Good coffee", skippedShallow.segments.single().immersedText)

        // Partial failure: failing paragraph gracefully keeps original text while others stream.
        val flaky = FakeTranslator(ready = true, failContaining = "broken")
        val flakyBrowser = ImmersionBrowserTranslator("en", "es", flaky, null)
        val partialUpdates = flakyBrowser.translateReaderArticle(article).toList()
        val failedUpdate = partialUpdates[2] as ReaderTranslationUpdate.ParagraphReady
        assertEquals(1, failedUpdate.index)
        assertEquals(ReaderParagraphStatus.FAILED, failedUpdate.paragraph.status)
        assertEquals("broken paragraph", failedUpdate.paragraph.displayText(revealed = false))
        val thirdUpdate = partialUpdates[3] as ReaderTranslationUpdate.ParagraphReady
        assertEquals(ReaderParagraphStatus.TRANSLATED, thirdUpdate.paragraph.status)
        assertEquals("Buenos pan", thirdUpdate.paragraph.displayText(revealed = false))
    }
}
