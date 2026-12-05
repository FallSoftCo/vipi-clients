import Foundation
import XCTest
@testable import VipiCore

final class SourceOrthographyTests: XCTestCase {
    func testArabicArticlesCannotBeSevered() {
        for (text, a, b) in [("أنا أشرب الماء الآن.", 11, 14), ("أنا أحب الموسيقى.", 10, 16)] {
            XCTAssertFalse(
                SourceOrthography.permitsReplacement(in: text, range: NSRange(location: a, length: b - a)))
        }
    }

    func testFullArabicTokenSurvivesWithVowelsTatweelAndJoinControls() {
        for text in ["الماء", "الْمَاءُ", "الـماء", "ال\u{200D}ماء", "ال\u{200C}ماء", "ماءـ"] {
            XCTAssertTrue(
                SourceOrthography.permitsReplacement(in: text, range: .init(location: 0, length: text.utf16.count)))
            XCTAssertFalse(
                SourceOrthography.permitsReplacement(in: text, range: .init(location: 0, length: text.utf16.count - 1)))
        }
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: "الـماء", range: .init(location: 0, length: 2)))
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: "الـماء", range: .init(location: 3, length: 3)))
    }

    func testSafeWholeWordAndOtherScriptsRemainAvailable() {
        let text = "الماء كتاب"
        XCTAssertFalse(SourceOrthography.permitsReplacement(in: text, range: .init(location: 2, length: 3)))
        XCTAssertTrue(SourceOrthography.permitsReplacement(in: text, range: .init(location: 6, length: 4)))
        for (text, end) in [("books", 4), ("책을", 1), ("私は", 1), ("中国", 1)] {
            XCTAssertTrue(SourceOrthography.permitsReplacement(in: text, range: .init(location: 0, length: end)))
        }
    }
}
