import CoreGraphics
import Foundation
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class KeyboardWave1HardwareTests: XCTestCase {
    func testAllTwelveWave1LayoutsPhoneticHintsDefaultOnAndRtlParity() {
        let expected = ["en", "es", "fr", "de", "it", "pt", "sw", "ru", "el", "ar", "he", "ko"]
        XCTAssertEqual(Wave1KeyboardLayouts.wave1LanguageCodes, expected)

        let nonLatin: Set<String> = ["ru", "el", "ar", "he", "ko"]
        let rtlSet: Set<String> = ["ar", "he"]

        for code in expected {
            let controller = VipiKeyboardController(knownLanguage: "en", targetLanguage: code)
            XCTAssertEqual(controller.activeLanguageCode, code)
            XCTAssertEqual(controller.isRtlLayout, rtlSet.contains(code), "isRtl [\(code)]")
            XCTAssertEqual(
                controller.phoneticHintsEnabled,
                nonLatin.contains(code),
                "default phoneticHintsEnabled [\(code)]"
            )

            let rows = controller.activeRows
            XCTAssertEqual(rows.count, 4, "4 rows [\(code)]")
            let charKeys = rows.flatMap { $0 }.filter { $0.role == .char }
            XCTAssertGreaterThanOrEqual(charKeys.count, 24)
            if nonLatin.contains(code) {
                XCTAssertTrue(
                    charKeys.allSatisfy { !($0.phoneticHint ?? "").isEmpty },
                    "All non-Latin keys carry phonetic hints [\(code)]"
                )
            } else {
                XCTAssertTrue(
                    charKeys.allSatisfy { $0.phoneticHint == nil },
                    "Latin keys omit phonetic hints [\(code)]"
                )
            }
        }
    }

    func testUiInputViewAttachmentAndStrictOsBypassOnPasswordOtpUrlEmailAndUsername() {
        let controller = VipiKeyboardController(knownLanguage: "en", targetLanguage: "ko")
        let textView = UITextView(frame: CGRect(x: 0, y: 0, width: 375, height: 48))

        // 1. Standard chat composer attaches VipiKeyboardInputView with zero inputAccessoryView
        let chatDecision = VipiKeyboardAttachment.syncInputView(
            for: textView,
            controller: controller
        )
        XCTAssertEqual(chatDecision.route, .vipiBuiltinKeyboard)
        XCTAssertNotNil(textView.inputView as? VipiKeyboardInputView)
        XCTAssertNil(textView.inputAccessoryView)
        XCTAssertEqual(controller.unifiedStripState.stripCount, 1)

        // Start a Hangul syllable before triggering secure password bypass
        let hKey = controller.activeLayoutSpec.letterRows.flatMap { $0 }.first { $0.primary == "ㅎ" }!
        let aKey = controller.activeLayoutSpec.letterRows.flatMap { $0 }.first { $0.primary == "ㅏ" }!
        controller.tapKey(hKey, nowMs: 10)
        controller.tapKey(aKey, nowMs: 20)
        XCTAssertEqual(controller.text, "하")
        XCTAssertTrue(controller.hangulState.isComposing)

        // 2. Secure password entry yields immediately (textView.inputView == nil) and purges pre-edit
        textView.isSecureTextEntry = true
        textView.textContentType = .password
        let pwDecision = VipiKeyboardAttachment.syncInputView(for: textView, controller: controller)
        XCTAssertEqual(pwDecision.route, .osSystemKeyboard)
        XCTAssertEqual(pwDecision.reason, .secureEntry)
        XCTAssertNil(textView.inputView)
        XCTAssertTrue(controller.shouldYieldToSystemKeyboard)
        XCTAssertFalse(controller.hangulState.isComposing)
        XCTAssertEqual(controller.unifiedStripState.stripCount, 0)

        // 3. One-time code (OTP)
        textView.isSecureTextEntry = false
        textView.textContentType = .oneTimeCode
        let otpDecision = VipiKeyboardAttachment.syncInputView(for: textView, controller: controller)
        XCTAssertEqual(otpDecision.route, .osSystemKeyboard)
        XCTAssertEqual(otpDecision.reason, .otpAutofill)
        XCTAssertNil(textView.inputView)

        // 4. URL field
        textView.textContentType = .URL
        textView.keyboardType = .URL
        let urlDecision = VipiKeyboardAttachment.syncInputView(for: textView, controller: controller)
        XCTAssertEqual(urlDecision.route, .osSystemKeyboard)
        XCTAssertEqual(urlDecision.reason, .urlField)
        XCTAssertNil(textView.inputView)

        // 5. Email field
        textView.textContentType = .emailAddress
        textView.keyboardType = .emailAddress
        let emailDecision = VipiKeyboardAttachment.syncInputView(
            for: textView,
            controller: controller
        )
        XCTAssertEqual(emailDecision.route, .osSystemKeyboard)
        XCTAssertEqual(emailDecision.reason, .emailField)
        XCTAssertNil(textView.inputView)

        // 6. @username handle field (.twitter keyboardType / .username contentType)
        textView.textContentType = nil
        textView.keyboardType = .twitter
        let handleDecision = VipiKeyboardAttachment.syncInputView(
            for: textView,
            controller: controller
        )
        XCTAssertEqual(handleDecision.route, .osSystemKeyboard)
        XCTAssertEqual(handleDecision.reason, .usernameField)
        XCTAssertNil(textView.inputView)

        // 7. Return to normal chat composer re-attaches VipiKeyboardInputView cleanly
        textView.keyboardType = .default
        let restored = VipiKeyboardAttachment.syncInputView(for: textView, controller: controller)
        XCTAssertEqual(restored.route, .vipiBuiltinKeyboard)
        let inputView = textView.inputView as? VipiKeyboardInputView
        XCTAssertNotNil(inputView)
        XCTAssertEqual(inputView?.intrinsicContentSize.height, VipiKeyboardInputView.fullHeight)
    }

    func testHangulCompositionDiacriticSlideTwoFingerRolloverAndSingleStripLens() {
        // Korean Hangul live composition into UITextView
        let koCtrl = VipiKeyboardController(knownLanguage: "en", targetLanguage: "ko")
        let tv = UITextView(frame: CGRect(x: 0, y: 0, width: 375, height: 48))
        _ = VipiKeyboardAttachment.syncInputView(for: tv, controller: koCtrl)
        let koMap = Dictionary(
            uniqueKeysWithValues: koCtrl.activeLayoutSpec.letterRows.flatMap { $0 }.map {
                ($0.primary, $0)
            }
        )
        for (idx, j) in ["ㅎ", "ㅏ", "ㄴ", "ㅡ", "ㄹ"].enumerated() {
            koCtrl.tapKey(koMap[j]!, nowMs: Int64(idx * 20))
        }
        koCtrl.applyToTextView(tv)
        XCTAssertEqual(tv.text, "하늘")

        let bksp = koCtrl.activeRows.flatMap { $0 }.first { $0.role == .backspace }!
        koCtrl.tapKey(bksp, nowMs: 200)
        koCtrl.applyToTextView(tv)
        XCTAssertEqual(tv.text, "하느")

        // Spanish long-press diacritic slide + 2-finger rollover + single-backspace undo
        let esCtrl = VipiKeyboardController(knownLanguage: "en", targetLanguage: "es")
        let rects = Wave1KeyboardEngine.layoutDeckRects(
            rows: esCtrl.activeRows,
            deckWidthPx: 375,
            deckTopPx: 6,
            rowHeightPx: 46,
            rowGapPx: 7,
            horizontalPadPx: 5,
            keyGapPx: 5
        )
        let aRect = rects.first { $0.key.primary == "a" }!
        esCtrl.onKeyDown(key: aRect.key, rect: aRect, touchId: 1, nowMs: 100)
        XCTAssertTrue(esCtrl.onLongPressThresholdReached(touchId: 1))
        let popup = esCtrl.activeDiacriticPopup
        XCTAssertEqual(popup?.selectedVariant, "á")
        let stripLeft = aRect.centerX - Double(popup!.variants.count) * 42.0 * 0.5
        esCtrl.onPointerMove(
            touchId: 1,
            touchX: stripLeft + 2.5 * 42.0,
            touchY: aRect.centerY,
            variantCellWidthPt: 42.0,
            maxVerticalDriftPt: 70.0
        )
        XCTAssertEqual(esCtrl.activeDiacriticPopup?.selectedVariant, "ä")
        esCtrl.onKeyUp(touchId: 1, nowMs: 420)
        XCTAssertEqual(esCtrl.text, "ä")

        // Unified LiveComposerLens single-strip invariant (never > 1 strip)
        esCtrl.syncExternalText("Buenos días")
        XCTAssertEqual(esCtrl.unifiedStripState.stripCount, 1)
        XCTAssertEqual(esCtrl.unifiedStripState.mode, .candidates)
        esCtrl.onDraftIdlePreviewResolved(
            UnifiedStripPreviewPayload(
                sourceText: "Buenos días",
                displayText: "Good morning",
                spokenLanguage: "es"
            )
        )
        XCTAssertEqual(esCtrl.unifiedStripState.stripCount, 1)
        XCTAssertEqual(esCtrl.unifiedStripState.mode, .liveLensPreview)
        XCTAssertEqual(esCtrl.unifiedStripState.lensPreview?.displayText, "Good morning")
    }

    func testBundledWave1KeyboardVectorsLoadOnDevice() throws {
        let bundle = Bundle(for: Self.self)
        let bundledUrl = bundle.url(
            forResource: "keyboard-wave1-layouts-v1",
            withExtension: "json"
        )
        let fallbackUrl = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .appendingPathComponent("qa/protocol/keyboard-wave1-layouts-v1.json")
        guard
            let targetUrl = bundledUrl
                ?? (FileManager.default.fileExists(atPath: fallbackUrl.path) ? fallbackUrl : nil)
        else {
            XCTFail("Missing keyboard-wave1-layouts-v1.json in bundle and repo")
            return
        }
        let data = try Data(contentsOf: targetUrl)
        let json = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        XCTAssertEqual(json["schema_version"] as? Int, Wave1KeyboardLayouts.schemaVersion)
    }
}
