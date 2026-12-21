import XCTest
@testable import VipiCore

final class ImmersionBrowserCoreTests: XCTestCase {
    private let testPalette = BrowserPaletteColors(
        practiceFill: "#F6DB8D",
        practiceInk: "#56380C",
        highlightBorder: "#8C405E")

    func testUrlPolicyAllowsPublicHttpsOnly() {
        XCTAssertTrue(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://en.wikipedia.org/wiki/Moon"))
        XCTAssertTrue(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://www.example.com:443/path"))
        XCTAssertEqual(ImmersionBrowserUrlPolicy.displayHost("https://www.wikipedia.org/wiki/Moon"), "wikipedia.org")

        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("http://example.com"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("javascript:alert(1)"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("file:///etc/passwd"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://user:pass@example.com"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://localhost/test"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://192.168.1.1/admin"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://127.0.0.1/api"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://10.0.0.1/secret"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://169.254.169.254/latest"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://[::1]/loopback"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://[::ffff:127.0.0.1]/mapped"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://example.local/internal"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://example.com:8443/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://0177.0.0.1/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://0x7f000001/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://0x7f.0.0.1/"))
        XCTAssertFalse(ImmersionBrowserUrlPolicy.isAllowedHttpsUrl("https://127.1/"))
    }

    func testShallowOnlyLiveModePolicyNeverEncodesDeepToWebView() throws {
        XCTAssertEqual(ImmersionBrowserPolicy.liveWebViewMode(for: .off), .off)
        XCTAssertEqual(ImmersionBrowserPolicy.liveWebViewMode(for: .shallow), .shallow)
        XCTAssertEqual(ImmersionBrowserPolicy.liveWebViewMode(for: .reader), .off)

        for mode in BrowserImmersionMode.allCases {
            let initJson = try XCTUnwrap(
                ImmersionBrowserBridgeCodec.encodeInit(
                    mode: mode, sourceLanguage: "en", targetLanguage: "es", palette: testPalette))
            let initObj = try XCTUnwrap(
                JSONSerialization.jsonObject(with: Data(initJson.utf8)) as? [String: Any])
            let config = try XCTUnwrap(initObj["config"] as? [String: Any])
            XCTAssertEqual(config["mode"] as? String, mode.liveDomMode.rawValue)
            XCTAssertNotEqual(config["mode"] as? String, "deep")
            XCTAssertNotEqual(config["mode"] as? String, "reader")
            XCTAssertEqual(config["mutationStrategy"] as? String, "inplace-text")
            XCTAssertEqual(config["skipButtons"] as? Bool, true)
            XCTAssertEqual(config["skipNavChrome"] as? Bool, true)

            let setModeJson = try XCTUnwrap(
                ImmersionBrowserBridgeCodec.encodeSetMode(
                    mode: mode, sourceLanguage: "en", targetLanguage: "es", palette: testPalette))
            let setModeObj = try XCTUnwrap(
                JSONSerialization.jsonObject(with: Data(setModeJson.utf8)) as? [String: Any])
            XCTAssertEqual(setModeObj["mode"] as? String, mode.liveDomMode.rawValue)
            XCTAssertNotEqual(setModeObj["mode"] as? String, "deep")
        }

        // Untrusted "deep" wire mode in translateBatch clamps to shallow, never deep.
        let deepBatchJson = """
            {"type":"translateBatch","batchId":"batch_9","mode":"deep","sourceLanguage":"en",\
            "targetLanguage":"es","segments":[{"id":"t1","text":"Coffee is warm","kind":"textNode"}]}
            """
        let decoded = ImmersionBrowserBridgeCodec.decodeInbound(deepBatchJson)
        XCTAssertEqual(
            decoded,
            .translateBatch(
                batchId: "batch_9",
                mode: .shallow,
                sourceLanguage: "en",
                targetLanguage: "es",
                segments: [BrowserSegment(id: "t1", text: "Coffee is warm", kind: "textNode")]))
    }

    func testReaderArticleJsonDecodingAndExtractRequestEncoding() throws {
        let requestJson = try XCTUnwrap(ImmersionBrowserBridgeCodec.encodeExtractReader(requestId: "req_42"))
        let requestObj = try XCTUnwrap(
            JSONSerialization.jsonObject(with: Data(requestJson.utf8)) as? [String: Any])
        XCTAssertEqual(requestObj["type"] as? String, "extractReader")
        XCTAssertEqual(requestObj["requestId"] as? String, "req_42")

        let articleJson = """
            {
              "type": "readerArticle",
              "requestId": "req_42",
              "title": "  The Moon and Tides  ",
              "byline": "Ada Lovelace",
              "siteName": "Science Daily",
              "url": "https://example.org/moon",
              "isReaderable": true,
              "paragraphs": [
                {"id": "r_1", "kind": "heading", "text": "Lunar Gravity"},
                {"id": "r_2", "kind": "paragraph", "text": "The Moon pulls on Earth's oceans every day."},
                {"id": "r_3", "kind": "quote", "text": "Tides follow a steady rhythm."},
                {"id": "r_4", "kind": "listItem", "text": "High tide occurs roughly twice daily."},
                {"id": "r_5", "kind": "unknownFutureKind", "text": "Fallback kind stays readable."},
                {"id": "r_blank", "kind": "paragraph", "text": "   "}
              ]
            }
            """
        let decoded = try XCTUnwrap(ImmersionBrowserBridgeCodec.decodeInbound(articleJson))
        guard case .readerArticle(let article) = decoded else {
            return XCTFail("Expected .readerArticle, got \(decoded)")
        }
        XCTAssertEqual(article.requestId, "req_42")
        XCTAssertEqual(article.title, "The Moon and Tides")
        XCTAssertEqual(article.byline, "Ada Lovelace")
        XCTAssertEqual(article.siteName, "Science Daily")
        XCTAssertEqual(article.url, "https://example.org/moon")
        XCTAssertTrue(article.isReaderable)
        XCTAssertTrue(article.canPresentReader)
        XCTAssertEqual(article.paragraphs.count, 5)
        XCTAssertEqual(article.paragraphs.map(\.kind), [.heading, .paragraph, .quote, .listItem, .paragraph])
        XCTAssertEqual(ImmersionBrowserPolicy.resolveReaderArticle(article), .showReader(article))
    }

    func testReaderFallbackWhenNotReaderableOrEmpty() {
        let nonReaderableJson = """
            {
              "type": "readerArticle",
              "requestId": "req_7",
              "title": "Sign In",
              "byline": "",
              "siteName": "app.example.com",
              "url": "https://app.example.com/login",
              "isReaderable": false,
              "paragraphs": [{"id": "r_1", "kind": "paragraph", "text": "Enter password"}]
            }
            """
        guard case .readerArticle(let nonReaderable)? = ImmersionBrowserBridgeCodec.decodeInbound(nonReaderableJson)
        else {
            return XCTFail("Expected decoded readerArticle")
        }
        XCTAssertFalse(nonReaderable.canPresentReader)
        XCTAssertEqual(
            ImmersionBrowserPolicy.resolveReaderArticle(nonReaderable),
            .fallbackToShallow(reason: .notReaderable))

        let emptyReaderable = BrowserReaderArticle(
            requestId: "req_8",
            title: "Empty",
            byline: "",
            siteName: "example.com",
            url: "https://example.com/empty",
            isReaderable: true,
            paragraphs: [])
        XCTAssertFalse(emptyReaderable.canPresentReader)
        XCTAssertEqual(
            ImmersionBrowserPolicy.resolveReaderArticle(emptyReaderable),
            .fallbackToShallow(reason: .emptyContent))
    }

    func testReaderSpeechTextPrioritizesVisibleAndTranslatedBlocks() {
        let article = BrowserReaderArticle(
            requestId: "req_9",
            title: "Morning Coffee",
            byline: "",
            siteName: "example.com",
            url: "https://example.com/coffee",
            isReaderable: true,
            paragraphs: [
                BrowserReaderParagraph(id: "r_1", kind: .paragraph, text: "First paragraph."),
                BrowserReaderParagraph(id: "r_2", kind: .paragraph, text: "Second paragraph.")
            ])
        let translations = ["r_1": "Primer párrafo.", "r_2": "Segundo párrafo."]

        let fullTranslated = ImmersionBrowserPolicy.readerSpeechText(
            article: article,
            translatedTitle: "Café de la mañana",
            translations: translations)
        XCTAssertEqual(fullTranslated, "Café de la mañana\n\nPrimer párrafo.\n\nSegundo párrafo.")

        let fromSecondVisible = ImmersionBrowserPolicy.readerSpeechText(
            article: article,
            translatedTitle: "Café de la mañana",
            translations: translations,
            visibleParagraphIDs: ["r_2"])
        XCTAssertEqual(fromSecondVisible, "Segundo párrafo.")

        let originalRevealed = ImmersionBrowserPolicy.readerSpeechText(
            article: article,
            translatedTitle: "Café de la mañana",
            translations: translations,
            revealingOriginal: true)
        XCTAssertEqual(originalRevealed, "Morning Coffee\n\nFirst paragraph.\n\nSecond paragraph.")

        let missingTranslations = ImmersionBrowserPolicy.readerSpeechText(
            article: article,
            translatedTitle: nil,
            translations: [:])
        XCTAssertEqual(missingTranslations, "")

        let partialTranslations = ImmersionBrowserPolicy.readerSpeechText(
            article: article,
            translatedTitle: nil,
            translations: ["r_2": "Segundo párrafo."])
        XCTAssertEqual(partialTranslations, "Segundo párrafo.")
    }

    func testBridgeCodecEncodesShallowTranslationsAndCyclesModes() {
        let outbound = ImmersionBrowserBridgeCodec.encodeTranslations(
            batchId: "batch_9",
            mode: .shallow,
            results: [
                BrowserTranslatedSegment(
                    id: "t1",
                    originalText: "Coffee is warm",
                    immersedText: "Café is warm",
                    highlights: [BrowserHighlightSpan(start: 0, end: 4)])
            ])
        XCTAssertNotNil(outbound)
        XCTAssertTrue(outbound?.contains("\"batchId\":\"batch_9\"") == true)
        XCTAssertTrue(outbound?.contains("\"mode\":\"shallow\"") == true)
        XCTAssertTrue(outbound?.contains("\"Café is warm\"") == true)

        XCTAssertEqual(BrowserImmersionMode.off.next(), .shallow)
        XCTAssertEqual(BrowserImmersionMode.shallow.next(), .reader)
        XCTAssertEqual(BrowserImmersionMode.reader.next(), .off)
    }

    func testDecodeInboundEnforcesHardPayloadSegmentAndParagraphBounds() throws {
        // 1. Payload > 256_000 UTF-8 bytes is rejected before JSON parsing.
        let hugeText = String(repeating: "a", count: ImmersionBrowserBridgeCodec.maxInboundPayloadBytes + 64)
        let hugeJson = #"{"type":"speechText","requestId":"r1","text":"\#(hugeText)","segmentCount":1}"#
        XCTAssertGreaterThan(hugeJson.utf8.count, ImmersionBrowserBridgeCodec.maxInboundPayloadBytes)
        XCTAssertNil(ImmersionBrowserBridgeCodec.decodeInbound(hugeJson))

        // 2. translateBatch: 64 segments accepted; 65 segments rejected!
        func makeBatchJson(count: Int, text: String = "hello") -> String {
            let segs = (0..<count).map { i in #"{"id":"t\#(i)","text":"\#(text)","kind":"textNode"}"# }
                .joined(separator: ",")
            return """
                {"type":"translateBatch","batchId":"b1","mode":"shallow","sourceLanguage":"en",\
                "targetLanguage":"es","segments":[\(segs)]}
                """
        }
        let maxOk = ImmersionBrowserBridgeCodec.decodeInbound(
            makeBatchJson(count: ImmersionBrowserBridgeCodec.maxBatchSegments))
        guard case .translateBatch(_, _, _, _, let okSegs)? = maxOk else {
            return XCTFail("64-segment translateBatch should decode cleanly")
        }
        XCTAssertEqual(okSegs.count, ImmersionBrowserBridgeCodec.maxBatchSegments)
        XCTAssertNil(
            ImmersionBrowserBridgeCodec.decodeInbound(
                makeBatchJson(count: ImmersionBrowserBridgeCodec.maxBatchSegments + 1)),
            "65-segment translateBatch must be rejected"
        )

        // 3. Per-segment text cap (<= 4_000 chars): exact 4_000 kept, 4_001 dropped!
        let exact4k = String(repeating: "x", count: ImmersionBrowserBridgeCodec.maxSegmentCharacters)
        let over4k = String(repeating: "y", count: ImmersionBrowserBridgeCodec.maxSegmentCharacters + 1)
        let mixedBatch = """
            {"type":"translateBatch","batchId":"b2","mode":"shallow","sourceLanguage":"en","targetLanguage":"es",\
            "segments":[{"id":"ok","text":"\(exact4k)","kind":"textNode"},{"id":"too_big","text":"\(over4k)","kind":"textNode"}]}
            """
        let decodedMixed = try XCTUnwrap(ImmersionBrowserBridgeCodec.decodeInbound(mixedBatch))
        guard case .translateBatch(_, _, _, _, let mixedSegs) = decodedMixed else {
            return XCTFail("Expected translateBatch")
        }
        XCTAssertEqual(mixedSegs.map(\.id), ["ok"])
        XCTAssertEqual(mixedSegs.first?.text.count, ImmersionBrowserBridgeCodec.maxSegmentCharacters)

        // 4. readerArticle: 150 paragraphs accepted; 151 paragraphs rejected!
        func makeArticleJson(count: Int) -> String {
            let paras = (0..<count).map { i in #"{"id":"r_\#(i)","kind":"paragraph","text":"Line \#(i)."}"# }
                .joined(separator: ",")
            return """
                {"type":"readerArticle","requestId":"rq1","title":"Title","byline":"",\
                "siteName":"example.com","url":"https://example.com","isReaderable":true,"paragraphs":[\(paras)]}
                """
        }
        let okArticle = ImmersionBrowserBridgeCodec.decodeInbound(
            makeArticleJson(count: ImmersionBrowserBridgeCodec.maxReaderParagraphs))
        guard case .readerArticle(let parsedArticle)? = okArticle else {
            return XCTFail("150-paragraph readerArticle should decode cleanly")
        }
        XCTAssertEqual(parsedArticle.paragraphs.count, ImmersionBrowserBridgeCodec.maxReaderParagraphs)
        XCTAssertNil(
            ImmersionBrowserBridgeCodec.decodeInbound(
                makeArticleJson(count: ImmersionBrowserBridgeCodec.maxReaderParagraphs + 1)),
            "151-paragraph readerArticle must be rejected"
        )
    }
}
