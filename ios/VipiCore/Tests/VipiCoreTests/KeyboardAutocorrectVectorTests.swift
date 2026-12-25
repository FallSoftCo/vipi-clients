import Foundation
import VipiCore
import XCTest

/// Verifies 100% pass of all canonical cross-platform vectors in
/// `qa/protocol/keyboard-autocorrect-vectors-v1.json` (shared with Android `:core:test`).
final class KeyboardAutocorrectVectorTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/keyboard-autocorrect-vectors-v1.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private func assertEvaluationVector(_ entry: [String: Any]) throws {
        let name = try XCTUnwrap(entry["name"] as? String)
        let knownLang = try XCTUnwrap(entry["known_language"] as? String)
        let targetLang = try XCTUnwrap(entry["target_language"] as? String)
        let modeRaw = try XCTUnwrap(entry["keyboard_mode"] as? String)
        let layoutRaw = try XCTUnwrap(entry["layout"] as? String)
        let mode = try XCTUnwrap(KeyboardMode.fromWire(modeRaw), "mode [\(name)]")
        let layout = try XCTUnwrap(KeyboardLayoutId.fromWire(layoutRaw), "layout [\(name)]")
        let preceding = (entry["preceding_tokens"] as? [String]) ?? []
        let personalList = (entry["personal_lexicon"] as? [String]) ?? []
        var personalMap: [String: Int] = [:]
        for word in personalList {
            personalMap[KeyboardTextNormalizer.asciiLowercase(word)] = 5
        }

        let context = AutocorrectContext(
            knownLanguage: knownLang,
            targetLanguage: targetLang,
            keyboardMode: mode,
            layout: layout,
            precedingTokens: preceding,
            personalLexicon: personalMap
        )
        let inputToken = try XCTUnwrap(entry["input_token"] as? String)
        let actual = MultilingualAutocorrectEngine.evaluate(rawToken: inputToken, context: context)

        XCTAssertEqual(
            actual.committedToken,
            try XCTUnwrap(entry["expected_committed"] as? String),
            "committed [\(name)]"
        )
        XCTAssertEqual(
            actual.action.rawValue,
            try XCTUnwrap(entry["expected_action"] as? String),
            "action [\(name)]"
        )
        XCTAssertEqual(
            actual.reason.rawValue,
            try XCTUnwrap(entry["expected_reason"] as? String),
            "reason [\(name)]"
        )
        XCTAssertEqual(
            actual.effectiveLanguage,
            try XCTUnwrap(entry["expected_effective_language"] as? String),
            "effectiveLanguage [\(name)]"
        )
        if let expectedSuggestion = entry["expected_top_suggestion"] as? String {
            XCTAssertEqual(actual.suggestions.first, expectedSuggestion, "topSuggestion [\(name)]")
        }
    }

    func testBilingualPreservationVectorsPassWithZeroFalsePositiveMangling() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["bilingual_preservation_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 20)
        for entry in vectors {
            try assertEvaluationVector(entry)
        }
    }

    func testDiacriticRestorationVectorsHonorTargetLanguageInertiaWithoutClobberingEnglish() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["diacritic_restoration_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 15)
        for entry in vectors {
            try assertEvaluationVector(entry)
        }
    }

    func testSpatialLayoutVectorsWeightQwertyAzertyAndQwertzAdjacency() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["spatial_layout_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 12)
        for entry in vectors {
            try assertEvaluationVector(entry)
        }
    }

    func testSingleBackspaceUndoAndSessionSuppressionTranscriptsPass() throws {
        let root = try Self.loadVectors()
        let transcripts = try XCTUnwrap(root["undo_session_transcripts"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(transcripts.count, 5)
        for transcript in transcripts {
            let name = try XCTUnwrap(transcript["name"] as? String)
            let known = try XCTUnwrap(transcript["known_language"] as? String)
            let target = try XCTUnwrap(transcript["target_language"] as? String)
            let mode = try XCTUnwrap(KeyboardMode.fromWire(try XCTUnwrap(transcript["keyboard_mode"] as? String)))
            let layout = try XCTUnwrap(KeyboardLayoutId.fromWire(try XCTUnwrap(transcript["layout"] as? String)))
            let steps = try XCTUnwrap(transcript["steps"] as? [[String: Any]])
            var session = MultilingualAutocorrectSession()

            for (idx, step) in steps.enumerated() {
                let label = "\(name)#step\(idx)"
                let op = try XCTUnwrap(step["op"] as? String)
                switch op {
                case "type_and_commit":
                    let out = session.typeAndCommit(
                        word: try XCTUnwrap(step["text"] as? String),
                        delimiter: try XCTUnwrap(step["delimiter"] as? String),
                        knownLanguage: known,
                        targetLanguage: target,
                        keyboardMode: mode,
                        layout: layout
                    )
                    session = out.session
                    XCTAssertEqual(out.buffer, try XCTUnwrap(step["expected_buffer"] as? String), label)
                    XCTAssertEqual(
                        out.decision.action.rawValue,
                        try XCTUnwrap(step["expected_action"] as? String),
                        label
                    )
                    XCTAssertEqual(
                        out.decision.reason.rawValue,
                        try XCTUnwrap(step["expected_reason"] as? String),
                        label
                    )
                case "commit_delimiter":
                    let out = session.commitPendingWord(
                        delimiter: try XCTUnwrap(step["delimiter"] as? String),
                        knownLanguage: known,
                        targetLanguage: target,
                        keyboardMode: mode,
                        layout: layout
                    )
                    session = out.session
                    XCTAssertEqual(out.buffer, try XCTUnwrap(step["expected_buffer"] as? String), label)
                    XCTAssertEqual(
                        out.decision.action.rawValue,
                        try XCTUnwrap(step["expected_action"] as? String),
                        label
                    )
                    XCTAssertEqual(
                        out.decision.reason.rawValue,
                        try XCTUnwrap(step["expected_reason"] as? String),
                        label
                    )
                case "backspace":
                    let out = session.onBackspace()
                    session = out.session
                    XCTAssertEqual(out.buffer, try XCTUnwrap(step["expected_buffer"] as? String), label)
                    XCTAssertEqual(
                        out.didRevertAutocorrect,
                        try XCTUnwrap(step["expected_reverted"] as? Bool),
                        label
                    )
                    if let expectedTok = step["expected_reverted_token"] as? String {
                        XCTAssertEqual(out.revertedToToken, expectedTok, label)
                    }
                case "reset_session":
                    session = session.reset()
                    XCTAssertEqual(session.buffer, try XCTUnwrap(step["expected_buffer"] as? String), label)
                    XCTAssertTrue(session.suppressedWords.isEmpty, label)
                default:
                    XCTFail("Unknown transcript op '\(op)' in \(label)")
                }
            }
        }
    }

    func testContextGatedOsFallbackVectorsMatchExactRoutesAndInlineGuards() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["os_fallback_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 14)
        for entry in vectors {
            let name = try XCTUnwrap(entry["name"] as? String)
            let semRaw = try XCTUnwrap(entry["semantic_type"] as? String)
            let semantic = try XCTUnwrap(KeyboardFieldSemanticType.fromWire(semRaw))
            let ctx = KeyboardFieldContext(
                semanticType: semantic,
                isSecureTextEntry: try XCTUnwrap(entry["is_secure_text_entry"] as? Bool),
                hasSystemAutofillCredentialHint: try XCTUnwrap(entry["has_autofill_credential_hint"] as? Bool),
                hasHardwareKeyboardAttached: try XCTUnwrap(entry["has_hardware_keyboard"] as? Bool),
                activeLanguage: try XCTUnwrap(entry["active_language"] as? String),
                draftTextBeforeCursor: try XCTUnwrap(entry["draft_before_cursor"] as? String)
            )
            let actual = KeyboardFallbackPolicy.evaluate(ctx)
            XCTAssertEqual(actual.route.rawValue, try XCTUnwrap(entry["expected_route"] as? String), name)
            XCTAssertEqual(actual.reason.rawValue, try XCTUnwrap(entry["expected_reason"] as? String), name)
            XCTAssertEqual(
                actual.suppressAutocorrectForActiveToken,
                try XCTUnwrap(entry["expected_suppress_token_autocorrect"] as? Bool),
                name
            )
        }
    }

    func testScriptBackspaceVectorsPeelCombiningMarksAndDeleteFullEmojiGraphemes() throws {
        let root = try Self.loadVectors()
        let vectors = try XCTUnwrap(root["script_backspace_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(vectors.count, 10)
        for entry in vectors {
            let name = try XCTUnwrap(entry["name"] as? String)
            let actual = KeyboardBackspacePolicy.deleteBackward(
                try XCTUnwrap(entry["input"] as? String),
                isComposingHangulJamo: try XCTUnwrap(entry["composing_hangul"] as? Bool)
            )
            XCTAssertEqual(actual, try XCTUnwrap(entry["expected_after_backspace"] as? String), name)
        }
    }

    func testLocaleInvarianceCrossLanguageTieAndSeedParityHold() throws {
        let root = try Self.loadVectors()
        let counts = try XCTUnwrap(root["seed_lexicon_counts"] as? [String: Int])
        let seed = MultilingualLexicon.defaultSeed
        for lang in ["en", "es", "fr", "de"] {
            XCTAssertEqual(seed.words(for: lang).count, counts[lang], "seed count [\(lang)]")
        }
        for lang in ["ja", "ar", "hi", "ko", "ru", "el", "he"] {
            XCTAssertEqual(seed.romanized(for: lang).count, counts[lang], "romanized count [\(lang)]")
        }
        XCTAssertEqual(seed.chatSlangShield.count, counts["slang"], "slang count")

        XCTAssertEqual(KeyboardTextNormalizer.asciiLowercase("ISTANBUL"), "istanbul")
        XCTAssertEqual(
            KeyboardTextNormalizer.foldAsciiSkeleton("Español Café Über"),
            "espanol cafe uber"
        )
        XCTAssertEqual(KeyboardTextNormalizer.canonicalLanguage("cmn-Hans"), "zh")
        XCTAssertEqual(KeyboardTextNormalizer.canonicalLanguage("iw"), "he")
        XCTAssertEqual(KeyboardTextNormalizer.canonicalLanguage("in"), "id")
        XCTAssertEqual(KeyboardTextNormalizer.canonicalLanguage("nb-NO"), "no")
        XCTAssertEqual(KeyboardTextNormalizer.canonicalLanguage("fil"), "tl")

        let s1 = KeyboardBackspacePolicy.deleteBackward("몫", isComposingHangulJamo: true)
        XCTAssertEqual(s1, "목")
        let s2 = KeyboardBackspacePolicy.deleteBackward(s1, isComposingHangulJamo: true)
        XCTAssertEqual(s2, "모")
        let s3 = KeyboardBackspacePolicy.deleteBackward(s2, isComposingHangulJamo: true)
        XCTAssertEqual(s3, "ㅁ")
        let s4 = KeyboardBackspacePolicy.deleteBackward(s3, isComposingHangulJamo: true)
        XCTAssertEqual(s4, "")

        let customLexicon = MultilingualLexicon(
            languageWords: [
                "en": ["paso": 5],
                "es": ["paho": 9]
            ],
            unambiguousDiacritics: [:],
            minimalPairDiacritics: [:],
            romanizedWords: [:],
            chatSlangShield: []
        )
        let tieDecision = MultilingualAutocorrectEngine.evaluate(
            rawToken: "pafo",
            context: AutocorrectContext(
                knownLanguage: "en",
                targetLanguage: "es",
                keyboardMode: .known,
                layout: .qwerty
            ),
            lexicon: customLexicon
        )
        XCTAssertEqual(tieDecision.action, .noChange)
        XCTAssertEqual(tieDecision.reason, .ambiguousCrossLanguageTie)
        XCTAssertEqual(tieDecision.suggestions, ["paso", "paho"])
        XCTAssertNotEqual(tieDecision.committedToken, "paso")
    }
}
