import VipiCore
import XCTest
@testable import Vipi

@MainActor final class ImmersionBrowserModelTests: XCTestCase {
    private let sampleURL = URL(string: "https://en.wikipedia.org/wiki/Moon")!

    private func makeImmersion(
        status: LocalLanguageAvailability = .installed,
        translations: [String: String] = [:],
        onTranslate: (@MainActor (String) -> Void)? = nil
    ) -> ConversationImmersion {
        ConversationImmersion(
            modelStatus: { _ in status },
            fullTranslationTimeout: .seconds(5),
            nativeTranslation: { text, _ in
                await MainActor.run { onTranslate?(text) }
                return translations[text] ?? "ES(\(text))"
            })
    }

    private func decodeJson(_ raw: String) throws -> [String: Any] {
        try XCTUnwrap(JSONSerialization.jsonObject(with: Data(raw.utf8)) as? [String: Any])
    }

    func testBundledDomScriptLoadsWithReaderExtractionSupport() {
        let script = ImmersionBrowserModel.loadDomScript()
        XCTAssertFalse(script.isEmpty, "vipi-immersion-dom.js must be bundled in Vipi resources")
        XCTAssertTrue(script.contains("extractReader"))
        XCTAssertTrue(script.contains("readerArticle"))
        XCTAssertTrue(script.contains("skipNavChrome"))
    }

    func testLiveWebViewUsesShallowOnlyPolicyAndTranslatesBatch() async throws {
        let immersion = makeImmersion(translations: ["coffee": "café", "Coffee": "Café"])
        let speech = SpeechPlayback()
        defer { speech.close() }
        let model = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental)
        defer { model.teardown() }

        var outbound: [String] = []
        model.handlePageFinished(url: sampleURL, title: "Moon", canGoBack: false) { outbound.append($0) }

        XCTAssertEqual(model.mode, .shallow)
        XCTAssertEqual(outbound.count, 1)
        let initObj = try decodeJson(outbound[0])
        XCTAssertEqual(initObj["type"] as? String, "init")
        let cfg = try XCTUnwrap(initObj["config"] as? [String: Any])
        XCTAssertEqual(cfg["mode"] as? String, "shallow")
        XCTAssertEqual(cfg["mutationStrategy"] as? String, "inplace-text")
        XCTAssertEqual(cfg["skipButtons"] as? Bool, true)
        XCTAssertEqual(cfg["skipNavChrome"] as? Bool, true)

        model.handleInbound(
            .translateBatch(
                batchId: "batch_1",
                mode: .shallow,
                sourceLanguage: "en",
                targetLanguage: "es",
                segments: [BrowserSegment(id: "t1", text: "Coffee is warm", kind: "textNode")]
            )
        ) { outbound.append($0) }

        let deadline = Date().addingTimeInterval(3)
        while outbound.count < 2 && Date() < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertEqual(outbound.count, 2)
        let reply = try decodeJson(outbound[1])
        XCTAssertEqual(reply["type"] as? String, "translations")
        XCTAssertEqual(reply["batchId"] as? String, "batch_1")
        XCTAssertEqual(reply["mode"] as? String, "shallow")
        let results = try XCTUnwrap(reply["results"] as? [[String: Any]])
        XCTAssertEqual(results.count, 1)
        XCTAssertNotEqual(results[0]["immersedText"] as? String, "Coffee is warm")
    }

    func testReaderModeExtractsTranslatesAndReusesCache() async throws {
        var translateCalls = 0
        let immersion = makeImmersion(
            translations: [
                "Lunar Tides": "Mareas lunares",
                "The Moon pulls on Earth's oceans every day.": "La Luna atrae los océanos de la Tierra cada día.",
                "High tide arrives twice daily.": "La marea alta llega dos veces al día."
            ],
            onTranslate: { _ in translateCalls += 1 })
        let speech = SpeechPlayback()
        defer { speech.close() }
        let model = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .fullMessages)
        defer { model.teardown() }

        var outbound: [String] = []
        model.handlePageFinished(url: sampleURL, title: "Moon", canGoBack: false) { outbound.append($0) }

        // Hybrid policy: init sends live DOM "off" (NEVER "deep") and immediately requests extractReader.
        XCTAssertEqual(outbound.count, 2)
        let initCfg = try XCTUnwrap(try decodeJson(outbound[0])["config"] as? [String: Any])
        XCTAssertEqual(initCfg["mode"] as? String, "off")
        let extractObj = try decodeJson(outbound[1])
        XCTAssertEqual(extractObj["type"] as? String, "extractReader")
        let requestID = try XCTUnwrap(extractObj["requestId"] as? String)
        XCTAssertTrue(model.readerExtracting)

        let article = BrowserReaderArticle(
            requestId: requestID,
            title: "Lunar Tides",
            byline: "Ada",
            siteName: "Wikipedia",
            url: sampleURL.absoluteString,
            isReaderable: true,
            paragraphs: [
                BrowserReaderParagraph(
                    id: "r_1", kind: .paragraph, text: "The Moon pulls on Earth's oceans every day."),
                BrowserReaderParagraph(id: "r_2", kind: .listItem, text: "High tide arrives twice daily.")
            ])
        model.handleInbound(.readerArticle(article)) { outbound.append($0) }

        let deadline = Date().addingTimeInterval(3)
        while model.readerTranslatedCount < 2 && Date() < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }

        XCTAssertTrue(model.isShowingReader)
        XCTAssertFalse(model.readerExtracting)
        XCTAssertNil(model.readerFallbackHint)
        XCTAssertEqual(model.readerTranslatedTitle, "Mareas lunares")
        XCTAssertEqual(
            model.readerParagraphTranslations["r_1"], "La Luna atrae los océanos de la Tierra cada día.")
        XCTAssertEqual(model.readerParagraphTranslations["r_2"], "La marea alta llega dos veces al día.")
        let callsAfterFirstPass = translateCalls
        XCTAssertEqual(callsAfterFirstPass, 3)

        // Switching Shallow -> Reader reuses cached article & cached paragraph translations cleanly.
        model.selectMode(.shallow) { outbound.append($0) }
        XCTAssertFalse(model.isShowingReader)
        model.selectMode(.reader) { outbound.append($0) }
        XCTAssertTrue(model.isShowingReader)
        XCTAssertEqual(model.readerTranslatedTitle, "Mareas lunares")
        XCTAssertEqual(model.readerTranslatedCount, 2)
        XCTAssertEqual(translateCalls, callsAfterFirstPass)

        // Hold-to-Reveal & visible paragraph tracking update Reader speech text cleanly.
        XCTAssertTrue(model.activeReaderSpeechText().contains("Mareas lunares"))
        model.setReaderParagraphVisible("r_2", visible: true)
        XCTAssertEqual(model.activeReaderSpeechText(), "La marea alta llega dos veces al día.")
        model.readerRevealingOriginal = true
        XCTAssertEqual(model.activeReaderSpeechText(), "High tide arrives twice daily.")
    }

    func testNonReaderablePageFallsBackToShallowWithNonBlockingHint() throws {
        let immersion = makeImmersion()
        let speech = SpeechPlayback()
        defer { speech.close() }
        let model = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .incremental)
        defer { model.teardown() }

        var outbound: [String] = []
        model.handlePageFinished(url: sampleURL, title: "App Login", canGoBack: false) { outbound.append($0) }
        outbound.removeAll()

        model.selectMode(.reader) { outbound.append($0) }
        XCTAssertEqual(outbound.count, 1)
        let requestID = try XCTUnwrap(try decodeJson(outbound[0])["requestId"] as? String)

        let nonReaderable = BrowserReaderArticle(
            requestId: requestID,
            title: "Sign In",
            byline: "",
            siteName: "example.com",
            url: sampleURL.absoluteString,
            isReaderable: false,
            paragraphs: [])
        model.handleInbound(.readerArticle(nonReaderable)) { outbound.append($0) }

        XCTAssertFalse(model.isShowingReader)
        XCTAssertFalse(model.readerExtracting)
        XCTAssertEqual(model.mode, .shallow)
        XCTAssertNotNil(model.readerFallbackHint)

        let setModeObj = try decodeJson(try XCTUnwrap(outbound.last))
        XCTAssertEqual(setModeObj["type"] as? String, "setMode")
        XCTAssertEqual(setModeObj["mode"] as? String, "shallow")

        // Switching to Off clears hint and disables Speaker.
        model.selectMode(.off) { outbound.append($0) }
        XCTAssertNil(model.readerFallbackHint)
        XCTAssertFalse(model.canTapSpeak)
    }

    func testOfflinePackNotReadyReportsNonBlockingBanner() async throws {
        let immersion = makeImmersion(status: .downloadable)
        let speech = SpeechPlayback()
        defer { speech.close() }
        let model = ImmersionBrowserModel(
            initialURL: sampleURL,
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            initialMode: .fullMessages)
        defer { model.teardown() }

        var outbound: [String] = []
        model.handlePageFinished(url: sampleURL, title: "Moon", canGoBack: false) { outbound.append($0) }
        let requestID = try XCTUnwrap(try decodeJson(outbound[1])["requestId"] as? String)

        let article = BrowserReaderArticle(
            requestId: requestID,
            title: "Lunar Tides",
            byline: "",
            siteName: "Wikipedia",
            url: sampleURL.absoluteString,
            isReaderable: true,
            paragraphs: [
                BrowserReaderParagraph(id: "r_1", kind: .paragraph, text: "First paragraph."),
                BrowserReaderParagraph(id: "r_2", kind: .paragraph, text: "Second paragraph.")
            ])
        model.handleInbound(.readerArticle(article)) { outbound.append($0) }

        let deadline = Date().addingTimeInterval(3)
        while !model.modelNotReady && Date() < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        XCTAssertTrue(model.modelNotReady)
        XCTAssertTrue(model.isShowingReader)
        XCTAssertEqual(model.readerTranslatedCount, 0)
    }
}
