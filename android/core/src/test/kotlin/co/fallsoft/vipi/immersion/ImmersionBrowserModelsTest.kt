package co.fallsoft.vipi.immersion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImmersionBrowserModelsTest {
    @Test
    fun liveDomModePolicyNeverEmitsDeepIntoLiveWebView() {
        assertEquals(BrowserLiveDomMode.OFF, BrowserImmersionMode.OFF.toLiveDomMode())
        assertEquals(BrowserLiveDomMode.SHALLOW, BrowserImmersionMode.SHALLOW.toLiveDomMode())
        assertEquals(BrowserLiveDomMode.SHALLOW, BrowserImmersionMode.READER.toLiveDomMode())

        assertEquals(BrowserLiveDomMode.SHALLOW, BrowserLiveDomMode.fromWire("shallow"))
        assertEquals(BrowserLiveDomMode.OFF, BrowserLiveDomMode.fromWire("deep"))
        assertEquals(BrowserLiveDomMode.OFF, BrowserLiveDomMode.fromWire("reader"))
        assertEquals(BrowserLiveDomMode.OFF, BrowserLiveDomMode.fromWire("off"))
        assertEquals(BrowserLiveDomMode.OFF, BrowserLiveDomMode.fromWire(null))

        val palette = BrowserPaletteColors("#F6DB8D", "#56380C", "#8C405E")
        val configJson =
            ImmersionBrowserJson.buildConfigObject(
                mode = BrowserImmersionMode.READER.toLiveDomMode(),
                sourceLanguage = "en",
                targetLanguage = "es",
                palette = palette,
            )
        assertTrue(configJson.contains("\"mode\":\"shallow\""))
        assertTrue(configJson.contains("\"mutationStrategy\":\"inplace-text\""))
        assertTrue(configJson.contains("\"skipButtons\":true"))
        assertTrue(configJson.contains("\"skipNavChrome\":true"))
        assertFalse(configJson.contains("\"deep\""))

        val setModeJson =
            ImmersionBrowserJson.buildSetModeMessage(
                mode = BrowserImmersionMode.READER.toLiveDomMode(),
                sourceLanguage = "en",
                targetLanguage = "es",
                palette = palette,
            )
        assertTrue(setModeJson.contains("\"type\":\"setMode\""))
        assertTrue(setModeJson.contains("\"mode\":\"shallow\""))
        assertFalse(setModeJson.contains("\"deep\""))

        val extractJson = ImmersionBrowserJson.buildExtractReaderMessage("req-9")
        assertEquals("{\"type\":\"extractReader\",\"requestId\":\"req-9\"}", extractJson)
    }

    @Test
    fun urlPolicyEnforcesHttpsInAppAndHttpHttpsExternalAllowlist() {
        assertTrue(
            ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://en.wikipedia.org/wiki/Moon")
        )
        assertTrue(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://www.example.com:443/a?b=1"))
        assertTrue(
            ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl("https://en.wikipedia.org/wiki/Moon")
        )
        assertTrue(ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl("http://example.com/article"))
        assertTrue(
            ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl("http://example.com:80/article")
        )
        assertEquals(
            "wikipedia.org",
            ImmersionBrowserUrlPolicy.displayHost("https://www.wikipedia.org/wiki/Moon"),
        )
        assertEquals(
            "https://en.wikipedia.org",
            ImmersionBrowserUrlPolicy.originFor("https://en.wikipedia.org/wiki/Moon"),
        )

        // In-app WebView enforces HTTPS-only (matching usesCleartextTraffic=false).
        assertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("http://example.com/article"))
        assertNull(ImmersionBrowserUrlPolicy.originFor("http://example.com/article"))

        // Dangerous schemes, credentials, non-standard ports, and private hosts are always blocked.
        val blockedUrls =
            listOf(
                "javascript:alert(1)",
                "JAVASCRIPT:void(0)",
                "file:///etc/passwd",
                "content://co.fallsoft.vipi.captures/photo.jpg",
                "data:text/html,<script>alert(1)</script>",
                "blob:https://example.com/550e8400",
                "intent://example.com#Intent;scheme=https;end",
                "about:blank",
                "https://user:pass@example.com",
                "http://user:pass@example.com",
                "https://localhost/test",
                "http://localhost/test",
                "https://printer.local/status",
                "https://router.lan/",
                "https://127.0.0.1/api",
                "http://192.168.1.10/admin",
                "https://10.0.0.1/internal",
                "https://172.16.0.5/app",
                "https://169.254.169.254/latest/meta-data",
                "https://[::1]/",
                "https://[::ffff:127.0.0.1]/",
                "https://example.com:8443/",
                "http://example.com:8080/",
            )
        for (url in blockedUrls) {
            assertFalse(
                "isAllowedHttpsUrl should block $url",
                ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(url),
            )
            assertFalse(
                "isAllowedExternalWebUrl should block $url",
                ImmersionBrowserUrlPolicy.isAllowedExternalWebUrl(url),
            )
        }
    }

    @Test
    fun readerExtractionPolicyFallsBackToShallowWhenNotReaderable() {
        val nonReaderable =
            ReaderArticle(
                title = "Dashboard",
                byline = "",
                siteName = "example.com",
                url = "https://example.com/app",
                isReaderable = false,
                paragraphs = listOf(ReaderParagraph("r_1", ReaderParagraphKind.PARAGRAPH, "Short")),
            )
        assertFalse(nonReaderable.canDisplayReader)
        assertEquals(
            ReaderExtractionOutcome.FallbackToShallow(showNotice = true),
            ImmersionBrowserReaderPolicy.resolveExtraction(nonReaderable, requestedByUser = true),
        )
        assertEquals(
            ReaderExtractionOutcome.FallbackToShallow(showNotice = false),
            ImmersionBrowserReaderPolicy.resolveExtraction(nonReaderable, requestedByUser = false),
        )

        val emptyReaderable = nonReaderable.copy(isReaderable = true, paragraphs = emptyList())
        assertFalse(emptyReaderable.canDisplayReader)
        assertEquals(
            ReaderExtractionOutcome.FallbackToShallow(showNotice = true),
            ImmersionBrowserReaderPolicy.resolveExtraction(emptyReaderable, requestedByUser = true),
        )

        val validArticle =
            nonReaderable.copy(
                isReaderable = true,
                paragraphs =
                    listOf(
                        ReaderParagraph(
                            "r_1",
                            ReaderParagraphKind.PARAGRAPH,
                            "Fresh coffee every morning makes reading calm.",
                        )
                    ),
            )
        assertTrue(validArticle.canDisplayReader)
        assertEquals(
            ReaderExtractionOutcome.ShowReader(validArticle),
            ImmersionBrowserReaderPolicy.resolveExtraction(validArticle, requestedByUser = true),
        )
    }

    @Test
    fun readerSpeechCollectorUsesVisibleParagraphsAndRespectsRevealAndBounds() {
        val p0 =
            TranslatedReaderParagraph(
                paragraph =
                    ReaderParagraph("r_1", ReaderParagraphKind.PARAGRAPH, "First paragraph."),
                translatedText = "Primer párrafo.",
                status = ReaderParagraphStatus.TRANSLATED,
            )
        val p1 =
            TranslatedReaderParagraph(
                paragraph =
                    ReaderParagraph("r_2", ReaderParagraphKind.PARAGRAPH, "Second paragraph."),
                translatedText = "Segundo párrafo.",
                status = ReaderParagraphStatus.TRANSLATED,
            )

        val fromTopTranslated =
            ImmersionBrowserReaderPolicy.collectSpeechText(
                title = "Morning Notes",
                translatedTitle = "Notas de la mañana",
                paragraphs = listOf(p0, p1),
                startParagraphIndex = 0,
                includeTitle = true,
                revealed = false,
            )
        assertEquals("Notas de la mañana\n\nPrimer párrafo.\n\nSegundo párrafo.", fromTopTranslated)

        val scrolledTranslated =
            ImmersionBrowserReaderPolicy.collectSpeechText(
                title = "Morning Notes",
                translatedTitle = "Notas de la mañana",
                paragraphs = listOf(p0, p1),
                startParagraphIndex = 1,
                includeTitle = false,
                revealed = false,
            )
        assertEquals("Segundo párrafo.", scrolledTranslated)

        val revealedOriginal =
            ImmersionBrowserReaderPolicy.collectSpeechText(
                title = "Morning Notes",
                translatedTitle = "Notas de la mañana",
                paragraphs = listOf(p0, p1),
                startParagraphIndex = 0,
                includeTitle = true,
                revealed = true,
            )
        assertEquals("Morning Notes\n\nFirst paragraph.\n\nSecond paragraph.", revealedOriginal)

        val bounded =
            ImmersionBrowserReaderPolicy.collectSpeechText(
                title = "",
                translatedTitle = null,
                paragraphs =
                    listOf(
                        TranslatedReaderParagraph(
                            ReaderParagraph(
                                "r_long",
                                ReaderParagraphKind.PARAGRAPH,
                                "One two three four five six seven eight",
                            ),
                            "Uno dos tres cuatro cinco seis siete ocho",
                            ReaderParagraphStatus.TRANSLATED,
                        )
                    ),
                startParagraphIndex = 0,
                includeTitle = false,
                revealed = false,
                maxChars = 18,
            )
        assertTrue(bounded.length <= 18)
        assertEquals("Uno dos tres", bounded)
    }

    @Test
    fun wordSelectorProtectsUrlsNumbersAndHandles() {
        val text = "Meet @maria at https://vipi.app/cafe at 10:30 for coffee and bread."
        val tokens = ImmersionBrowserWordSelector.tokens(text, "en")
        val words = tokens.map { it.text }
        assertFalse(words.contains("maria"))
        assertFalse(words.contains("vipi"))
        assertFalse(words.contains("10"))
        assertTrue(words.contains("coffee"))
        assertTrue(words.contains("bread"))

        val (composed, spans) =
            ImmersionBrowserWordSelector.composeShallow(
                text,
                tokens,
                mapOf("coffee" to "café", "bread" to "pan"),
            )
        assertEquals("Meet @maria at https://vipi.app/cafe at 10:30 for café and pan.", composed)
        assertEquals(2, spans.size)
        assertEquals("café", composed.substring(spans[0].start, spans[0].end))
        assertEquals("pan", composed.substring(spans[1].start, spans[1].end))
    }

    @Test
    fun jsonSerializerEscapesHtmlAndQuotes() {
        val json =
            ImmersionBrowserJson.buildTranslationsMessage(
                "batch_1",
                BrowserLiveDomMode.SHALLOW,
                listOf(
                    BrowserTranslatedSegment(
                        id = "t1",
                        originalText = "Hello <world> & \"friends\"",
                        immersedText = "Hola <mundo> & \"amigos\"",
                    )
                ),
            )
        assertTrue(json.contains("\"mode\":\"shallow\""))
        assertTrue(json.contains("\\u003cworld\\u003e"))
        assertTrue(json.contains("\\u0026"))
        assertTrue(json.contains("\\\"friends\\\""))
    }
}
