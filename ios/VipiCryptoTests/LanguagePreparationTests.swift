import XCTest
@preconcurrency import Translation
import VipiCore
@testable import Vipi

@MainActor final class LanguagePreparationTests: XCTestCase {
    private let spanish = TranslationPair(source: "en", target: "es")
    private let japanese = TranslationPair(source: "en", target: "ja")
    func testPracticePickerSeparatesDeviceOptionsFromSavedLanguageValidity() {
        let common: Set<String> = ["en", "es", "fr", "de", "it", "pt", "ja", "ko", "zh", "ar", "sw"]
        XCTAssertEqual(LocalLanguageCatalog.commonPractice, common)
        XCTAssertEqual(LocalLanguageCatalog.codes.count, 65)
        XCTAssertTrue(LocalLanguageCatalog.offersPractice("sw", source: "en", saved: "es", deviceOptions: []))
        XCTAssertFalse(LocalLanguageCatalog.offersPractice("nl", source: "en", saved: "es", deviceOptions: []))
        XCTAssertTrue(LocalLanguageCatalog.offersPractice("nl", source: "en", saved: "es", deviceOptions: ["nl"]))
        XCTAssertTrue(LocalLanguageCatalog.offersPractice("ru", source: "en", saved: "es", deviceOptions: ["ru"]))
        // RC4-C ships the 24,000-entry CC BY-SA/Apache/MIT Urdu reading lexicon so Urdu is now offered.
        XCTAssertTrue(LocalLanguageCatalog.offersPractice("ur", source: "en", saved: "es", deviceOptions: ["ur"]))
        XCTAssertTrue(LocalLanguageCatalog.offersPractice("ur", source: "en", saved: "ur", deviceOptions: []))
        XCTAssertFalse(LocalLanguageCatalog.offersPractice("en", source: "en", saved: "en", deviceOptions: ["en"]))
        XCTAssertTrue(TranslationPair(source: "hi", target: "ur").valid)
    }
    func testInstalledBergamotCatalogMatchesInternalTranslationCandidates() throws {
        XCTAssertEqual(BergamotCatalogParser.supportedLanguages.count, 64)
        XCTAssertTrue(BergamotCatalogParser.supportedLanguages.isSubset(of: LocalLanguageCatalog.codes))
        XCTAssertTrue(SwahiliTranslation.supports(TranslationPair(source: "en", target: "sw")))
        XCTAssertTrue(SwahiliTranslation.supports(TranslationPair(source: "es", target: "sw")))
        XCTAssertFalse(SwahiliTranslation.supports(TranslationPair(source: "en", target: "ka")))
        let url = try XCTUnwrap(Bundle.main.url(forResource: "bergamot-ios-catalog-v1", withExtension: "json"))
        let catalog = try BergamotCatalogParser.parse(try Data(contentsOf: url))
        XCTAssertEqual(catalog.languageCount, 64)
        XCTAssertEqual(catalog.packCount, 63)
    }
    func testSelectingDownloadsUsesTheResolvedProviderAndOnlyTheCurrentPair() async throws {
        for (pair, provider) in [
            (TranslationPair(source: "en", target: "hi"), LocalTranslationProvider.apple),
            (TranslationPair(source: "en", target: "el"), LocalTranslationProvider.bergamot)
        ] {
            let model = LanguagePreparation(status: { _ in .downloadable }, resolveProvider: { _ in provider })
            await model.downloadSelectedPair(pair)
            let request = try XCTUnwrap(model.request)
            XCTAssertEqual(request.pair, pair)
            XCTAssertEqual(request.provider, provider)
            XCTAssertTrue(model.busy)
            model.invalidate()
            model.finish(request, availability: .installed, prepared: true)
            XCTAssertFalse(model.prepared, "An abandoned provider must not finish another language's setup")
        }
    }
    func testChangingLanguagesDuringProviderDiscoveryCannotReplaceTheNewPair() async throws {
        var pending: CheckedContinuation<LocalTranslationProvider, Never>?
        let model = LanguagePreparation(
            status: { _ in .downloadable },
            resolveProvider: { pair in
                if pair.target == "el" { return await withCheckedContinuation { pending = $0 } }
                return .apple
            })
        let old = Task { await model.refresh(.init(source: "en", target: "el")) }
        let deadline = Date().addingTimeInterval(5)
        while pending == nil && Date() < deadline { await Task.yield() }
        let completion = try XCTUnwrap(pending)
        await model.refresh(japanese)
        completion.resume(returning: .bergamot)
        await old.value
        XCTAssertEqual(model.pair, japanese)
        XCTAssertEqual(model.provider, .apple)
        model.prepare()
        XCTAssertEqual(model.request?.provider, .apple)
    }
    func testMandarinVoiceLocaleMatchesTheDisplayedPinyin() {
        for tag in ["cmn", "cmn-HK", "zh-cmn-Hans-CN", "zh-CN", "zh-Hans-SG", "zh_TW", "zh-Hant-TW"] {
            XCTAssertEqual(LocalLanguageCatalog.practiceVoiceCode(tag), "zh", tag)
        }
        for tag in [
            "zh", "zh-Hant", "zh-Hans", "zh-HK", "zh-Hant-HK", "zh-MO",
            "yue", "zh-yue-CN", "wuu-CN", "zh-gan-CN", "zh-CN-x-regional"
        ] {
            XCTAssertNotEqual(LocalLanguageCatalog.practiceVoiceCode(tag), "zh", tag)
        }
        XCTAssertEqual(LocalLanguageCatalog.practiceVoiceCode("nb-NO"), "no")
    }
    func testPlatformLanguageAliasesKeepTheSameUserSelection() {
        for (native, canonical) in [
            ("nb-NO", "no"), ("iw-IL", "he"), ("in-ID", "id"), ("fil-PH", "tl"), ("zh-Hant", "zh")
        ] {
            XCTAssertEqual(LocalLanguageCatalog.canonicalCode(native), canonical)
            XCTAssertTrue(LocalLanguageCatalog.codes.contains(canonical))
        }
        XCTAssertEqual(TranslationPair(source: "no", target: "en").appleSource.languageCode?.identifier, "nb")
    }
    func testOnlyActualInstalledStatusReportsReadiness() async throws {
        let model = LanguagePreparation(status: { _ in .downloadable })
        await model.refresh(spanish)
        model.prepare()
        let request = try XCTUnwrap(model.request)
        XCTAssertTrue(model.busy)
        model.finish(request, availability: .downloadable, message: "Still downloading")
        XCTAssertEqual(model.availability, .downloadable)
        XCTAssertFalse(model.busy)
        model.prepare()
        let retry = try XCTUnwrap(model.request)
        XCTAssertNotEqual(retry.id, request.id)
        model.finish(retry, availability: .installed, prepared: true)
        XCTAssertEqual(model.availability, .installed)
        XCTAssertNil(model.message)
        model.prepare()
        XCTAssertFalse(model.busy)
    }
    func testOldDownloadCannotFinishAfterChangingAwayAndBack() async throws {
        let model = LanguagePreparation(status: { _ in .downloadable })
        await model.refresh(spanish)
        model.prepare()
        let old = try XCTUnwrap(model.request)
        model.invalidate()
        await model.refresh(japanese)
        await model.refresh(spanish)
        model.prepare()
        let current = try XCTUnwrap(model.request)
        model.finish(old, availability: .installed)
        XCTAssertTrue(model.busy)
        XCTAssertEqual(model.request?.id, current.id)
        XCTAssertEqual(model.availability, .downloadable)
        model.finish(current, availability: .installed)
        XCTAssertFalse(model.busy)
    }
    func testInvalidAndEqualLanguagesNeverStartAProviderOperation() async {
        var calls = 0
        let model = LanguagePreparation(status: { _ in
            calls += 1
            return .downloadable
        })
        for pair in [TranslationPair(source: "en", target: "en"), TranslationPair(source: "xx", target: "es")] {
            await model.refresh(pair)
            model.prepare()
            XCTAssertEqual(model.availability, .unsupported)
            XCTAssertFalse(model.busy)
            XCTAssertNil(model.request)
        }
        XCTAssertEqual(calls, 0)
    }
    func testLeavingInvalidatesAnOutstandingAvailabilityCheck() async throws {
        var continuation: CheckedContinuation<LocalLanguageAvailability, Never>?
        let model = LanguagePreparation(status: { _ in await withCheckedContinuation { continuation = $0 } })
        let check = Task { await model.refresh(spanish) }
        let deadline = Date().addingTimeInterval(5)
        while continuation == nil && Date() < deadline { await Task.yield() }
        let completion = try XCTUnwrap(continuation)
        model.invalidate()
        completion.resume(returning: .installed)
        await check.value
        XCTAssertEqual(model.availability, .checking)
        XCTAssertNil(model.request)
    }
    func testOlderAvailabilityCannotOverwriteNewSelection() async throws {
        var pending: CheckedContinuation<LocalLanguageAvailability, Never>?
        let model = LanguagePreparation(status: { pair in
            if pair.target == "es" { return await withCheckedContinuation { pending = $0 } }
            return .unsupported
        })
        let first = Task { await model.refresh(spanish) }
        let deadline = Date().addingTimeInterval(5)
        while pending == nil && Date() < deadline { await Task.yield() }
        let completion = try XCTUnwrap(pending)
        await model.refresh(japanese)
        completion.resume(returning: .installed)
        await first.value
        XCTAssertEqual(model.pair, japanese)
        XCTAssertEqual(model.availability, .unsupported)
    }
    func testLeavingDuringRemovalCannotOverwriteTheNewLanguage() async throws {
        var pending: CheckedContinuation<Void, Never>?
        let model = LanguagePreparation(
            remove: { _ in
                await withCheckedContinuation { pending = $0 }
            }, status: { pair in pair.target == "sw" ? .installed : .unsupported }, resolveProvider: { _ in .bergamot })
        await model.refresh(.init(source: "en", target: "sw"))
        let removal = Task { await model.removeDownloads() }
        let deadline = Date().addingTimeInterval(5)
        while pending == nil && Date() < deadline { await Task.yield() }
        let completion = try XCTUnwrap(pending)
        XCTAssertTrue(model.busy)
        model.invalidate()
        await model.refresh(japanese)
        completion.resume()
        await removal.value
        XCTAssertEqual(model.pair, japanese)
        XCTAssertEqual(model.availability, .unsupported)
        XCTAssertFalse(model.busy)
        XCTAssertNil(model.message)
    }

}
