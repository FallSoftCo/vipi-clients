import Foundation
import XCTest
@testable import VipiCore

final class ShallowProductionKeyboardVectorTests: XCTestCase {
    private func loadVectors() throws -> [String: Any] {
        let candidates = [
            URL(fileURLWithPath: #filePath)
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .deletingLastPathComponent()
                .appendingPathComponent("qa/protocol/shallow-production-keyboard-v1.json"),
            URL(fileURLWithPath: FileManager.default.currentDirectoryPath)
                .appendingPathComponent("../../qa/protocol/shallow-production-keyboard-v1.json")
        ]
        guard let url = candidates.first(where: { FileManager.default.fileExists(atPath: $0.path) }) else {
            XCTFail("Missing qa/protocol/shallow-production-keyboard-v1.json")
            throw CancellationError()
        }
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testKeycapFadeAndMasteryVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        let fadeVectors = try XCTUnwrap(root["keycap_fade_vectors"] as? [[String: Any]])
        XCTAssertEqual(fadeVectors.count, 8)
        for v in fadeVectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let taps = try XCTUnwrap(v["correct_taps"] as? Int)
            let peek = try XCTUnwrap(v["holding_to_peek"] as? Bool)
            let expected = try XCTUnwrap(v["expected_alpha"] as? Double)
            let actual = ShallowProductionKeyboardCore.keycapHintAlpha(correctTaps: taps, holdingToPeek: peek)
            XCTAssertEqual(actual, expected, accuracy: 1e-6, name)
        }

        let tapVectors = try XCTUnwrap(root["keycap_tap_update_vectors"] as? [[String: Any]])
        XCTAssertEqual(tapVectors.count, 4)
        for v in tapVectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let cur = try XCTUnwrap(v["current_taps"] as? Int)
            let ok = try XCTUnwrap(v["was_correct"] as? Bool)
            let expected = try XCTUnwrap(v["expected_taps"] as? Int)
            XCTAssertEqual(
                ShallowProductionKeyboardCore.updateKeycapMasteryTaps(currentTaps: cur, wasCorrect: ok),
                expected,
                name
            )
        }
    }

    func testShallowProductionChipVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        let chipVectors = try XCTUnwrap(root["shallow_chip_vectors"] as? [[String: Any]])
        XCTAssertEqual(chipVectors.count, 4)
        for v in chipVectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let draft = try XCTUnwrap(v["draft"] as? String)
            let maxChips = try XCTUnwrap(v["max_chips"] as? Int)
            let rawCandidates = try XCTUnwrap(v["candidates"] as? [[String: Any]])
            let candidates = try rawCandidates.map { c in
                ShallowProductionKeyboardCore.ReadyWordCandidate(
                    knownLemma: try XCTUnwrap(c["known_lemma"] as? String),
                    targetLemma: try XCTUnwrap(c["target_lemma"] as? String),
                    receptiveCount: try XCTUnwrap(c["receptive_count"] as? Int),
                    producedCount: try XCTUnwrap(c["produced_count"] as? Int),
                    readingHint: c["reading_hint"] as? String
                )
            }
            let expectedRaw = try XCTUnwrap(v["expected"] as? [[String: Any]])
            let expected = try expectedRaw.map { e in
                ShallowProductionKeyboardCore.ShallowProductionChip(
                    targetText: try XCTUnwrap(e["target_text"] as? String),
                    sourceGloss: try XCTUnwrap(e["source_gloss"] as? String),
                    replaceStart: try XCTUnwrap(e["replace_start"] as? Int),
                    replaceEnd: try XCTUnwrap(e["replace_end"] as? Int),
                    isProductionNudge: try XCTUnwrap(e["is_production_nudge"] as? Bool),
                    isExactMatch: try XCTUnwrap(e["is_exact_match"] as? Bool)
                )
            }
            let actual = ShallowProductionKeyboardCore.suggestShallowProductionChips(
                draft: draft,
                candidates: candidates,
                maxChips: maxChips
            )
            XCTAssertEqual(actual, expected, name)
        }
    }

    func testCodeSwitchGapVectorsMatchCanonicalFixture() throws {
        let root = try loadVectors()
        let gapVectors = try XCTUnwrap(root["code_switch_gap_vectors"] as? [[String: Any]])
        XCTAssertEqual(gapVectors.count, 5)
        for v in gapVectors {
            let name = try XCTUnwrap(v["name"] as? String)
            let draft = try XCTUnwrap(v["draft"] as? String)
            let known = Set(try XCTUnwrap(v["known_lexicon"] as? [String]))
            let target = Set(try XCTUnwrap(v["target_lexicon"] as? [String]))
            let expectedRaw = try XCTUnwrap(v["expected_gaps"] as? [[String: Any]])
            let expected = try expectedRaw.map { g in
                ShallowProductionKeyboardCore.CodeSwitchGap(
                    token: try XCTUnwrap(g["token"] as? String),
                    start: try XCTUnwrap(g["start"] as? Int),
                    end: try XCTUnwrap(g["end"] as? Int)
                )
            }
            let actual = ShallowProductionKeyboardCore.detectCodeSwitchGapWords(
                draft: draft,
                knownLexicon: known,
                targetLexicon: target
            )
            XCTAssertEqual(actual, expected, name)
        }
    }
}
