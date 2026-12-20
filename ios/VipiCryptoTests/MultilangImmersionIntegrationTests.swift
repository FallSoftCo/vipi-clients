import Foundation
import VipiCore
import XCTest
@testable import Vipi

@MainActor final class MultilangImmersionIntegrationTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let url = try XCTUnwrap(
            Bundle(for: Self.self).url(forResource: "multilang-immersion-vectors-v1", withExtension: "json")
        )
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testFullSentenceReadingsCoversAllFourNewLexiconsAndUyghur() throws {
        XCTAssertTrue(LocalLanguageCatalog.limitedReading.isEmpty)
        let root = try loadVectors()
        let forbidden = try XCTUnwrap(root["forbidden_artifacts"] as? [String])
        let reader = FullSentenceReadings(chinese: nil)
        for entry in try XCTUnwrap(root["reading_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let lang = try XCTUnwrap(entry["language"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected_reading"] as? String)
            let reading = try XCTUnwrap(reader.detailedReading(input, language: lang), name)
            XCTAssertNil(reading.failure, name)
            XCTAssertEqual(reading.text, expected, name)
            for artifact in forbidden {
                XCTAssertFalse(reading.text.contains(artifact), "\(name): \(reading.text)")
            }
            let aligned = FullSentenceReadings.alignment(text: input, reading: reading.text, language: lang)
            XCTAssertFalse(aligned.isEmpty, "Alignment missing for \(name)")
        }
    }

    func testKoreanJamoJapaneseTerminalTsuAndPlatformScriptFixes() throws {
        let root = try loadVectors()
        for entry in try XCTUnwrap(root["korean_jamo_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected_reading"] as? String)
            let result = KoreanFullReading.resolve(input)
            XCTAssertEqual(result.reading, expected, name)
        }
        for entry in try XCTUnwrap(root["japanese_terminal_tsu_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expected = try XCTUnwrap(entry["expected_reading"] as? String)
            let result = JapaneseFullReading.resolve(input)
            XCTAssertEqual(result.reading, expected, name)
        }
        let reader = FullSentenceReadings(chinese: nil)
        let ml = try XCTUnwrap(reader.detailedReading("അവൻൿ ൔൕൖഽ", language: "ml"))
        XCTAssertNil(ml.failure)
        XCTAssertFalse(ml.text.contains("\u{0D7F}"))
        let sr = try XCTUnwrap(reader.detailedReading("Љубав џеп", language: "sr"))
        XCTAssertNil(sr.failure)
        let bg = try XCTUnwrap(reader.detailedReading("ѝ Ѝ", language: "bg"))
        XCTAssertNil(bg.failure)
        let mk = try XCTUnwrap(reader.detailedReading("ѝ ѐ", language: "mk"))
        XCTAssertNil(mk.failure)
        let ka = try XCTUnwrap(reader.detailedReading("ᲗᲑᲘᲚᲘᲡᲘ", language: "ka"))
        XCTAssertNil(ka.failure)
    }

    func testMessageLanguageClassifiesNonLatinTargetsWithoutSourceFallback() async throws {
        let root = try loadVectors()
        let classifier = MessageLanguage()
        for entry in try XCTUnwrap(root["segment_classification_vectors"] as? [[String: Any]]) {
            let name = try XCTUnwrap(entry["name"] as? String)
            let actual = await classifier.classifySegment(
                try XCTUnwrap(entry["text"] as? String),
                source: try XCTUnwrap(entry["source"] as? String),
                target: try XCTUnwrap(entry["target"] as? String)
            )
            XCTAssertEqual(actual, try XCTUnwrap(entry["expected"] as? String), name)
        }
    }

    func testLiveComposerLensUsesReadingGuideAndDominantDirectionInShallowMode() {
        let original = "Coffee?"
        let words = [
            WordReplacement(start: 0, length: 6, source: "Coffee", target: "القهوة", reading: "al-qahwa")
        ]
        let attr = LiveComposerLensInput.shallowAttributedText(
            original: original,
            words: words,
            dominantLanguage: "en",
            practiceLanguage: "ar",
            showReadingGuide: true
        )
        let rendered = String(attr.characters)
        XCTAssertTrue(rendered.contains("al-qahwa"), "Expected reading guide, got: \(rendered)")
        XCTAssertFalse(rendered.contains("القهوة"), "Should not show raw Arabic when reading guide is active")
        XCTAssertEqual(
            ImmersionBidi.baseWritingDirection(for: "en", text: "القهوة?", preferDominantLanguage: true),
            .leftToRight
        )
    }

    func testNotificationImmersionIsolatesCrossDirectionSpansAfterSanitization() {
        let plan = NotificationImmersion(
            language: .init(source: "en", target: "ar", full: false),
            original: "Need coffee?\u{202E}\u{2068}spoof\u{2069}",
            input: "en",
            request: nil,
            replacements: [.init(range: NSRange(location: 5, length: 6), known: "القهوة")],
            cached: nil
        )
        let face = plan.face(prediction: nil)
        XCTAssertFalse(face.contains("\u{202E}"), "Untrusted override must be stripped")
        XCTAssertFalse(face.contains("\u{2068}spoof\u{2069}"), "Untrusted peer isolate must be stripped")
        XCTAssertTrue(face.contains("\u{2068}القهوة\u{2069}"), "Vipi span must be FSI/PDI isolated: \(face)")
    }
}
