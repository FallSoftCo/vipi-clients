import SwiftUI
import UIKit
import XCTest

@testable import Vipi

final class ArabicTypographyTests: XCTestCase {
    func testDetectsArabicScriptBlocksAndIgnoresOtherScripts() {
        XCTAssertTrue(ArabicTypography.containsArabicScript("مرحبا"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("سلام خوبی؟"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("کل کافی؟"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("ياخشىمۇسىز"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("Coffee قَهْوَة tomorrow?"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("\u{0750}"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("\u{08A0}"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("\u{FB50}"))
        XCTAssertTrue(ArabicTypography.containsArabicScript("\u{FE70}"))

        XCTAssertFalse(ArabicTypography.containsArabicScript(nil))
        XCTAssertFalse(ArabicTypography.containsArabicScript(""))
        XCTAssertFalse(ArabicTypography.containsArabicScript("Coffee tomorrow?"))
        XCTAssertFalse(ArabicTypography.containsArabicScript("qahwa ghadan?"))
        XCTAssertFalse(ArabicTypography.containsArabicScript("שלום"))
        XCTAssertFalse(ArabicTypography.containsArabicScript("こんにちは"))
    }

    func testOpticalFontScaleFactorsAndReadingGuidePreservation() {
        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "قَهْوَة غَدًا؟", language: "ar"), 1.25, accuracy: 0.001)
        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "سلام", language: "fa"), 1.25, accuracy: 0.001)
        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "ياخشىمۇسىز", language: "ug"), 1.25, accuracy: 0.001)
        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "کل کافی؟", language: "ur"), 1.28, accuracy: 0.001)

        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "qahwa ghadan?", language: "ar"), 1.0, accuracy: 0.001)
        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "salaam", language: "fa"), 1.0, accuracy: 0.001)
        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "kal coffee?", language: "ur"), 1.0, accuracy: 0.001)
        XCTAssertEqual(ArabicTypography.opticalFontScale(for: "Café demain ?", language: "fr"), 1.0, accuracy: 0.001)
    }

    func testLineSpacingAndScaledFontsExpandForDiacriticsAndUrdu() {
        let base = UIFont.systemFont(ofSize: 18)
        XCTAssertEqual(ArabicTypography.scaledFont(base, for: "qahwa", language: "ar").pointSize, 18, accuracy: 0.01)
        XCTAssertEqual(ArabicTypography.scaledFont(base, for: "قَهْوَة", language: "ar").pointSize, 22.5, accuracy: 0.01)
        XCTAssertEqual(ArabicTypography.scaledFont(base, for: "کافی", language: "ur").pointSize, 23.0, accuracy: 0.01)

        let baseSpacing: CGFloat = 5
        let arSpacing = ArabicTypography.lineSpacing(base: baseSpacing, for: "قَهْوَة", language: "ar")
        let urSpacing = ArabicTypography.lineSpacing(base: baseSpacing, for: "کافی", language: "ur")
        XCTAssertEqual(ArabicTypography.lineSpacing(base: baseSpacing, for: "qahwa", language: "ar"), baseSpacing)
        XCTAssertGreaterThan(arSpacing, baseSpacing)
        XCTAssertGreaterThan(urSpacing, arSpacing)
    }

    @MainActor func testWordAttachmentAndReservedHeightStayStableAcrossFaces() {
        let base = UIFont.systemFont(ofSize: 17, weight: .semibold)
        let forms = ["coffee", "qahwa", "قَهْوَة"]
        let measureScale = ArabicTypography.maxOpticalFontScale(for: forms, language: "ar")
        XCTAssertEqual(measureScale, 1.25, accuracy: 0.001)

        let pad = ArabicTypography.extraPillVerticalPadding(for: forms, language: "ar")
        XCTAssertGreaterThan(pad, 0)

        let latinAttachment = ImmersionWordAttachment(
            displayed: "qahwa",
            forms: forms,
            font: base,
            measureFont: ArabicTypography.scaledFont(base, scale: measureScale),
            ink: .label,
            extraVerticalPadding: pad
        )
        let arabicAttachment = ImmersionWordAttachment(
            displayed: "قَهْوَة",
            forms: forms,
            font: ArabicTypography.scaledFont(base, scale: 1.25),
            measureFont: ArabicTypography.scaledFont(base, scale: measureScale),
            ink: .label,
            extraVerticalPadding: pad
        )
        let container = NSTextContainer(size: CGSize(width: 240, height: CGFloat.greatestFiniteMagnitude))
        let latinBounds = latinAttachment.attachmentBounds(
            for: container, proposedLineFragment: .zero, glyphPosition: .zero, characterIndex: 0)
        let arabicBounds = arabicAttachment.attachmentBounds(
            for: container, proposedLineFragment: .zero, glyphPosition: .zero, characterIndex: 0)

        XCTAssertEqual(latinBounds.height, arabicBounds.height, accuracy: 0.001)
        XCTAssertEqual(latinBounds.width, arabicBounds.width, accuracy: 0.001)
        XCTAssertGreaterThan(arabicBounds.height, base.lineHeight + 4)

        let textView = ImmersionNativeTextView(frame: .zero)
        textView.textContainerInset = .zero
        textView.textContainer.lineFragmentPadding = 0
        textView.isScrollEnabled = false
        let arParagraph = NSMutableParagraphStyle()
        arParagraph.lineSpacing = ArabicTypography.lineSpacing(base: 5, for: "قَهْوَة غَدًا؟", language: "ar")
        let arAttr = NSAttributedString(
            string: "قَهْوَة غَدًا؟",
            attributes: [
                .font: ArabicTypography.scaledFont(base, for: "قَهْوَة غَدًا؟", language: "ar"),
                .paragraphStyle: arParagraph
            ])
        let latParagraph = NSMutableParagraphStyle()
        latParagraph.lineSpacing = 5
        let latAttr = NSAttributedString(
            string: "Coffee tomorrow?",
            attributes: [.font: base, .paragraphStyle: latParagraph])
        textView.variants = [latAttr, arAttr]
        textView.attributedText = latAttr
        let latReserved = textView.reservedSize(width: 220)
        textView.attributedText = arAttr
        textView.reserveKey = ""
        let arReserved = textView.reservedSize(width: 220)
        XCTAssertEqual(latReserved.height, arReserved.height, accuracy: 0.001)
    }
}
