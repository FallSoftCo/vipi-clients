import Foundation
import UIKit
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class ArabicImmersionIntegrationTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let bundle = Bundle(for: ArabicImmersionIntegrationTests.self)
        let url = try XCTUnwrap(
            bundle.url(forResource: "arabic-immersion-vectors-v1", withExtension: "json"),
            "arabic-immersion-vectors-v1.json must be bundled in VipiCryptoTests resources")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func makeVault() throws -> MessageVault {
        let account = UUID()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(
            "arabic-immersion-" + UUID().uuidString)
        let vault = try MessageVault(account: account, directory: root)
        addTeardownBlock {
            try? vault.close()
            try? FileManager.default.removeItem(at: root)
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
        }
        return vault
    }

    func testAllCanonicalArabicReadingAndBidiVectorsMatchAppRuntimeAndLiveComposerLens() throws {
        let root = try loadVectors()
        let forbidden = try XCTUnwrap(root["forbidden_artifacts"] as? [String])

        // 1. Verify every Arabic reading vector through FullSentenceReadings + alignment
        let readingCases = try XCTUnwrap(root["arabic_reading_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(readingCases.count, 15)
        for entry in readingCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected_reading"] as? String)
            let resolved = try XCTUnwrap(FullSentenceReadings.resolve(input, language: "ar"), name)
            XCTAssertEqual(resolved.text, expected, "FullSentenceReadings mismatch for '\(name)'")
            let state = FullSentenceReadings.state(text: input, language: "ar", reading: resolved)
            XCTAssertEqual(state.status, .available, name)
            XCTAssertNil(state.failure, name)
            for artifact in forbidden {
                XCTAssertFalse(resolved.text.contains(artifact), "Artifact \(artifact) in \(name)")
            }
            let alignment = FullSentenceReadings.alignment(text: input, reading: resolved.text, language: "ar")
            XCTAssertFalse(alignment.isEmpty, "Expected non-empty karaoke alignment for '\(name)'")
        }

        // 2. Verify every Gate 3 Arabic vector
        let gate3Cases = try XCTUnwrap(root["gate3_arabic_attestation_vectors"] as? [[String: Any]])
        for entry in gate3Cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let isolated = try XCTUnwrap(entry["isolated"] as? String)
            let sentence = try XCTUnwrap(entry["sentence"] as? String)
            let expected = try XCTUnwrap(entry["expected"] as? Bool)
            XCTAssertEqual(
                TranslationIntegrityGuard.isContextuallyAttested(
                    isolatedWordTranslation: isolated, fullSentenceTranslation: sentence, targetLanguage: "ar"),
                expected,
                name)
        }

        // 3. Verify every Shallow Arabic BiDi vector on ImmersionBidi + LiveComposerLensInput
        let bidiCases = try XCTUnwrap(root["shallow_arabic_bidi_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(bidiCases.count, 5)
        for entry in bidiCases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let displayText = try XCTUnwrap(entry["display_text"] as? String)
            let dominant = try XCTUnwrap(entry["dominant_language"] as? String)
            let practice = try XCTUnwrap(entry["practice_language"] as? String)
            let expectedText = try XCTUnwrap(entry["expected_isolated_text"] as? String)
            let expectedDir: NSWritingDirection =
                (entry["expected_base_direction"] as? String) == "rtl" ? .rightToLeft : .leftToRight
            let rawHighlights = try XCTUnwrap(entry["highlights"] as? [[String: Any]])
            let highlights = try rawHighlights.map {
                NSRange(location: try XCTUnwrap($0["start"] as? Int), length: try XCTUnwrap($0["length"] as? Int))
            }
            let rawExpectedHighlights = try XCTUnwrap(entry["expected_highlights"] as? [[String: Any]])
            let expectedHighlights = try rawExpectedHighlights.map {
                NSRange(location: try XCTUnwrap($0["start"] as? Int), length: try XCTUnwrap($0["length"] as? Int))
            }

            XCTAssertEqual(
                ImmersionBidi.baseWritingDirection(for: dominant, text: displayText), expectedDir, name)
            let isolated = ImmersionBidi.isolateInsertedRanges(
                text: displayText, highlights: highlights, dominantLanguage: dominant, practiceLanguage: practice)
            XCTAssertEqual(isolated.text, expectedText, "ImmersionBidi text mismatch for '\(name)'")
            XCTAssertEqual(isolated.highlights, expectedHighlights, "ImmersionBidi ranges mismatch for '\(name)'")

            // Verify LiveComposerLensInput.shallowAttributedText wraps inserted Arabic spans identically
            let ns = displayText as NSString
            let words = highlights.map { r in
                WordReplacement(
                    start: r.location, length: r.length, source: ns.substring(with: r),
                    target: ns.substring(with: r), reading: nil)
            }
            let attr = LiveComposerLensInput.shallowAttributedText(
                original: displayText, words: words, dominantLanguage: dominant, practiceLanguage: practice)
            XCTAssertEqual(String(attr.characters), expectedText, "LiveComposerLens BiDi mismatch for '\(name)'")
        }
    }

    func testMultiWordEnToArShallowAndDeepIntroduceWordsAndProduceReadings() async throws {
        let vault = try makeVault()
        let translations: [String: String] = [
            "I want coffee tomorrow": "أنا أريد القهوة غدًا",
            "I": "أنا",
            "want": "يريد",
            "coffee": "قهوة",
            "tomorrow": "غدا"
        ]
        let translator: (String, TranslationPair) async throws -> String = { text, _ in
            translations[text] ?? translations[text.lowercased()] ?? text
        }

        // 1. Shallow mode introduces >= 1 Arabic word with .available reading and script-flip enabled
        let shallowOwner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: translator)
        defer { shallowOwner.close() }
        await shallowOwner.configure(pair: TranslationPair(source: "en", target: "ar"), mode: .incremental)
        shallowOwner.attachCache(vault)

        let shallowID = shallowOwner.identity(messageID: "ar-shallow-msg", text: "I want coffee tomorrow")
        let shallowRaw = await shallowOwner.translatedMessage(for: shallowID)
        let shallow = try XCTUnwrap(shallowRaw)
        XCTAssertGreaterThanOrEqual(shallow.words?.count ?? 0, 1)
        XCTAssertEqual(shallow.readingState?.status, .available)
        XCTAssertNil(shallow.readingState?.failure)
        let shallowReading = try XCTUnwrap(shallow.practiceReading)
        XCTAssertFalse(shallowReading.isEmpty)
        XCTAssertNotEqual(shallowReading, shallow.practiceText)
        let firstWord = try XCTUnwrap(shallow.words?.first)
        XCTAssertNotNil(firstWord.reading)

        // 2. Deep mode produces full Arabic reading with valid karaoke alignment
        let deepOwner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: translator)
        defer { deepOwner.close() }
        await deepOwner.configure(pair: TranslationPair(source: "en", target: "ar"), mode: .fullMessages)
        deepOwner.attachCache(vault)

        let deepID = deepOwner.identity(messageID: "ar-deep-msg", text: "I want coffee tomorrow")
        let deepRaw = await deepOwner.translatedMessage(for: deepID)
        let deep = try XCTUnwrap(deepRaw)
        XCTAssertEqual(deep.practiceText, "أنا أريد القهوة غدًا")
        XCTAssertEqual(deep.readingState?.status, .available)
        XCTAssertEqual(deep.practiceReading, "anā urīd al-qahwa ghadan")
        let align = FullSentenceReadings.alignment(
            text: deep.practiceText, reading: try XCTUnwrap(deep.practiceReading), language: "ar")
        XCTAssertEqual(align.count, 7)
    }

    func testStalePolicyShallowCacheRefreshesAndFrozenEmptyPlanHealsOnUpgrade() async throws {
        let vault = try makeVault()
        let translations: [String: String] = [
            "I want coffee tomorrow": "أنا أريد القهوة غدًا",
            "I": "أنا",
            "want": "يريد",
            "coffee": "قهوة",
            "tomorrow": "غدا"
        ]
        var translateCalls = 0
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in
                translateCalls += 1
                return translations[text] ?? translations[text.lowercased()] ?? text
            })
        defer { owner.close() }
        await owner.configure(pair: TranslationPair(source: "en", target: "ar"), mode: .incremental)
        owner.attachCache(vault)

        // Seed A: Build-24 Shallow message with stale ar-harakat-1 policy and nil reading
        let staleID = owner.identity(messageID: "build24-stale", text: "I want coffee")
        let staleWord = WordReplacement(start: 7, length: 6, source: "coffee", target: "قهوة", reading: nil)
        let staleValue = FullMessageTranslation(
            original: "I want coffee", practiceText: "I want قهوة", meaningText: "I want coffee",
            inputLanguage: "en", practiceLanguage: "ar", meaningLanguage: "en",
            practiceReading: nil,
            readingState: .init(status: .notNeeded, failure: nil, policy: "reading-status-4:ar-harakat-1"),
            words: [staleWord])
        let stalePlan = MessageTranslationCache.MessagePlan(
            originalSHA256: owner.originalHash(staleID), input: "en",
            spans: [.init(start: 7, length: 6, key: "coffee")])
        try owner.commit(
            staleValue, plan: stalePlan,
            introduced: IntroducedWord(source: "en", target: "ar", key: "coffee", translation: "قهوة", reading: nil),
            identity: staleID)

        // Seed B: Build-24 frozen empty Shallow plan (spans: [] with stale ar-harakat-1 policy)
        let frozenID = owner.identity(messageID: "build24-frozen", text: "I want coffee tomorrow")
        let frozenValue = FullMessageTranslation(
            original: "I want coffee tomorrow", practiceText: "I want coffee tomorrow",
            meaningText: "I want coffee tomorrow",
            inputLanguage: "en", practiceLanguage: "ar", meaningLanguage: "en",
            practiceReading: nil,
            readingState: .init(status: .notNeeded, failure: nil, policy: "reading-status-4:ar-harakat-1"),
            words: [])
        let frozenPlan = MessageTranslationCache.MessagePlan(
            originalSHA256: owner.originalHash(frozenID), input: "en", spans: [])
        try owner.commit(frozenValue, plan: frozenPlan, introduced: nil, identity: frozenID)

        // 1. Stale Shallow message refreshes its reading in-place with 0 translation calls
        let refreshedRaw = await owner.translatedMessage(for: staleID)
        let refreshed = try XCTUnwrap(refreshedRaw)
        XCTAssertEqual(translateCalls, 0)
        XCTAssertEqual(refreshed.practiceText, "I want قهوة")
        XCTAssertEqual(refreshed.practiceReading, "I want qahwa")
        XCTAssertEqual(refreshed.readingState?.status, .available)
        XCTAssertEqual(refreshed.readingState?.policy, FullSentenceReadings.statePolicy)
        XCTAssertEqual(refreshed.words?.first?.reading, "qahwa")

        // 2. Frozen empty Build-24 Shallow plan heals automatically and introduces an Arabic word
        let healedRaw = await owner.translatedMessage(for: frozenID)
        let healed = try XCTUnwrap(healedRaw)
        XCTAssertGreaterThanOrEqual(healed.words?.count ?? 0, 1)
        XCTAssertEqual(healed.readingState?.status, .available)
        XCTAssertNotNil(healed.practiceReading)
        XCTAssertGreaterThan(translateCalls, 0)

        // 3. Reopening hits healed cache with 0 extra translation calls
        let callsAfterHeal = translateCalls
        let reopened = ConversationImmersion(
            modelStatus: { _ in .installed },
            identify: { _ in "en" },
            nativeTranslation: { text, _ in
                translateCalls += 1
                return translations[text] ?? text
            })
        defer { reopened.close() }
        await reopened.configure(pair: TranslationPair(source: "en", target: "ar"), mode: .incremental)
        reopened.attachCache(vault)
        let reloadedRaw = await reopened.translatedMessage(
            for: reopened.identity(messageID: "build24-frozen", text: "I want coffee tomorrow"))
        let reloaded = try XCTUnwrap(reloadedRaw)
        XCTAssertEqual(translateCalls, callsAfterHeal)
        XCTAssertEqual(reloaded.practiceText, healed.practiceText)
        XCTAssertEqual(reloaded.practiceReading, healed.practiceReading)
    }

    func testRapidSequentialSamePairRequestsNeverStallOrTearDownSession() async throws {
        // Exercises ConversationImmersion.waitForNextRequest + persistent activeSessionPair across
        // 7 rapid sequential en -> ar Gate 3 style enqueue() probes with zero 30s timeouts.
        let owner = ConversationImmersion(
            modelStatus: { _ in .installed },
            fullTranslationTimeout: .seconds(5),
            identify: { _ in "en" })
        defer { owner.close() }
        let pair = TranslationPair(source: "en", target: "ar")
        await owner.configure(pair: pair, mode: .incremental)

        var handled = 0
        let worker = Task { @MainActor in
            while !Task.isCancelled, let active = await owner.waitForNextRequest(for: pair) {
                handled += 1
                owner.armDeadline(for: active)
                await owner.finish(active, translation: "ar:\(active.text)")
            }
        }

        let probes = [
            "I want coffee tomorrow morning",
            "coffee",
            "tomorrow",
            "morning",
            "want",
            "station",
            "train"
        ]
        let start = ContinuousClock.now
        for probe in probes {
            let result = try await owner.enqueue(probe, pair: pair, epoch: owner.epoch, timeout: .seconds(5))
            XCTAssertEqual(result, "ar:\(probe)")
            XCTAssertEqual(
                owner.activeSessionPair, pair, "Session pair must stay mounted across rapid sequential probes")
        }
        let elapsed = start.duration(to: ContinuousClock.now)
        XCTAssertEqual(handled, 7)
        XCTAssertLessThan(elapsed, .seconds(2), "7 sequential probes must complete quickly without stalling")
        worker.cancel()
        await worker.value
    }
}
