import Foundation
import VipiCore
import XCTest

final class Wave1KeyboardCoreTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let repoRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = repoRoot.appendingPathComponent("qa/protocol/keyboard-wave1-layouts-v1.json")
        let data = try Data(contentsOf: url)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    func testAllTwelveWave1LayoutsMatchCanonicalGoldenVectors() throws {
        let root = try Self.loadVectors()
        XCTAssertEqual(root["schema_version"] as? Int, Wave1KeyboardLayouts.schemaVersion)
        let expectedCodes = try XCTUnwrap(root["wave1_languages"] as? [String])
        XCTAssertEqual(expectedCodes, Wave1KeyboardLayouts.wave1LanguageCodes)

        let expectations = try XCTUnwrap(root["layout_expectations"] as? [[String: Any]])
        for item in expectations {
            let code = try XCTUnwrap(item["language"] as? String)
            XCTAssertTrue(Wave1KeyboardLayouts.isWave1Supported(code), "Wave 1 support [\(code)]")
            let spec = Wave1KeyboardLayouts.spec(for: code)
            XCTAssertEqual(spec.layoutId.rawValue, item["layout_id"] as? String, "layoutId [\(code)]")
            XCTAssertEqual(spec.isRtl, item["is_rtl"] as? Bool, "isRtl [\(code)]")
            XCTAssertEqual(spec.isNonLatinScript, item["is_non_latin"] as? Bool, "nonLatin [\(code)]")
            let expectedDefaultHints = try XCTUnwrap(item["phonetic_hints_default_on"] as? Bool)
            XCTAssertEqual(spec.phoneticHintsDefaultOn, expectedDefaultHints, "hintsDefault [\(code)]")
            XCTAssertEqual(
                Wave1KeyboardLayouts.effectivePhoneticHintsEnabled(spec: spec, userOverride: nil),
                expectedDefaultHints,
                "effectiveHints [\(code)]"
            )
            XCTAssertEqual(
                spec.usesHangulJamoAutomaton,
                item["uses_hangul_automaton"] as? Bool,
                "hangulAutomaton [\(code)]"
            )

            let expectedRow0 = try XCTUnwrap(item["row0_sample"] as? [String])
            XCTAssertEqual(spec.letterRows[0].map(\.primary), expectedRow0, "row0 [\(code)]")

            let allKeys = spec.letterRows.flatMap { $0 }
            if let reqKey = item["required_primary_key"] as? String {
                XCTAssertTrue(allKeys.contains { $0.primary == reqKey }, "missing \(reqKey) in \(code)")
            }
            if let hintKey = item["sample_hint_key"] as? String {
                let found = try XCTUnwrap(allKeys.first { $0.primary == hintKey })
                XCTAssertEqual(found.phoneticHint, item["expected_hint"] as? String)
            }
            let diacriticKey = try XCTUnwrap(item["sample_diacritic_key"] as? String)
            let expectedPrefix = try XCTUnwrap(item["expected_diacritics_prefix"] as? [String])
            let keySpec = try XCTUnwrap(allKeys.first { $0.primary == diacriticKey })
            XCTAssertEqual(Array(keySpec.longPressVariants.prefix(expectedPrefix.count)), expectedPrefix)
        }
    }

    func testHangulJamoCompositionAndStepBackMatchCanonicalGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["hangul_composition_cases"] as? [[String: Any]])
        for item in cases {
            let id = try XCTUnwrap(item["id"] as? String)
            let jamos = try XCTUnwrap(item["jamo_sequence"] as? [String])
            var buffer = ""
            var state = HangulCompositionState()
            for jamo in jamos {
                let scalar = try XCTUnwrap(jamo.unicodeScalars.first)
                let out = HangulJamoAutomaton.inputJamo(buffer: buffer, state: state, jamo: scalar)
                buffer = out.text
                state = out.state
            }
            XCTAssertEqual(buffer, item["expected_text"] as? String, "composed [\(id)]")

            let steps = try XCTUnwrap(item["backspace_steps"] as? [String])
            for (idx, expectedAfter) in steps.enumerated() {
                let out = HangulJamoAutomaton.backspace(buffer: buffer, state: state)
                buffer = out.text
                state = out.state
                XCTAssertEqual(buffer, expectedAfter, "backspace [\(id)#\(idx)]")
            }
        }
    }

    func testSecurityBypassAndSingleStripInvariantsMatchGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["security_bypass_cases"] as? [[String: Any]])
        for item in cases {
            let id = try XCTUnwrap(item["id"] as? String)
            let semRaw = try XCTUnwrap(item["semantic_type"] as? String)
            let semantic = try XCTUnwrap(KeyboardFieldSemanticType.fromWire(semRaw))
            let activeLang = try XCTUnwrap(item["active_language"] as? String)
            let draft = try XCTUnwrap(item["draft_before_cursor"] as? String)
            let ctx = KeyboardFieldContext(
                semanticType: semantic,
                isSecureTextEntry: try XCTUnwrap(item["secure_entry"] as? Bool),
                hasSystemAutofillCredentialHint: try XCTUnwrap(item["autofill_hint"] as? Bool),
                hasHardwareKeyboardAttached: try XCTUnwrap(item["hardware_keyboard"] as? Bool),
                activeLanguage: activeLang,
                draftTextBeforeCursor: draft
            )
            let decision = Wave1KeyboardEngine.evaluateSecurityGuard(ctx)
            XCTAssertEqual(decision.route.rawValue, item["expected_route"] as? String, "route [\(id)]")
            let yielded = decision.route == .osSystemKeyboard
            XCTAssertEqual(yielded, item["expected_yield_to_os"] as? Bool, "yield [\(id)]")

            let spec = Wave1KeyboardLayouts.spec(for: activeLang)
            let strip = Wave1KeyboardEngine.buildUnifiedStripState(
                fallbackDecision: decision,
                knownLanguage: "en",
                targetLanguage: activeLang,
                keyboardMode: .practiceNative,
                activeSpec: spec,
                userPhoneticHintsOverride: nil,
                session: MultilingualAutocorrectSession(buffer: draft)
            )
            XCTAssertEqual(strip.stripCount, item["expected_strip_count"] as? Int, "stripCount [\(id)]")
        }

        let builtIn = Wave1KeyboardEngine.evaluateSecurityGuard(
            KeyboardFieldContext(
                semanticType: .chatComposer,
                activeLanguage: "es",
                draftTextBeforeCursor: "Buenos días"
            )
        )
        let lensStrip = Wave1KeyboardEngine.buildUnifiedStripState(
            fallbackDecision: builtIn,
            knownLanguage: "en",
            targetLanguage: "es",
            keyboardMode: .practiceNative,
            activeSpec: Wave1KeyboardLayouts.spec(for: "es"),
            userPhoneticHintsOverride: nil,
            session: MultilingualAutocorrectSession(buffer: "Buenos días"),
            activeLensPreview: UnifiedStripPreviewPayload(
                sourceText: "Buenos días",
                displayText: "Good morning",
                spokenLanguage: "es"
            )
        )
        XCTAssertEqual(lensStrip.stripCount, 1)
        XCTAssertEqual(lensStrip.mode, .liveLensPreview)
        XCTAssertEqual(lensStrip.lensPreview?.displayText, "Good morning")
    }
}
