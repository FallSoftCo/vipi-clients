import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class Wave2FRecallAndKaraokeTests: XCTestCase {
    func testPhotoVisionRecallGradesExactDiacriticAndRetryAndGraduates() {
        let recall = PhotoVisionRecallModel()
        XCTAssertFalse(recall.recallMode)
        XCTAssertFalse(recall.isBlurred("tag-1"))

        recall.toggleRecallMode()
        XCTAssertTrue(recall.recallMode)
        XCTAssertTrue(recall.isBlurred("tag-1"))
        recall.selectForRecall("tag-1")

        recall.attemptText = "libro"
        XCTAssertEqual(recall.submitAttempt(tagID: "tag-1", targetText: "café"), .retry)
        XCTAssertTrue(recall.isBlurred("tag-1"))

        recall.attemptText = "cafe"
        XCTAssertEqual(recall.submitAttempt(tagID: "tag-1", targetText: "café"), .closeDiacritic)
        XCTAssertFalse(recall.isBlurred("tag-1"))

        recall.selectForRecall("tag-2")
        XCTAssertTrue(recall.isBlurred("tag-2"))
        var graduated: String? = nil
        recall.attemptText = "Cà phê"
        XCTAssertEqual(
            recall.submitAttempt(tagID: "tag-2", targetText: "cà phê") { graduated = $0 },
            .exact
        )
        XCTAssertFalse(recall.isBlurred("tag-2"))
        XCTAssertEqual(graduated, "cà phê")
    }

    func testReaderKaraokeAdvancesMonotonicallyAcrossParagraphAndCompletes() {
        let karaoke = ReaderKaraokeModel()
        XCTAssertFalse(karaoke.isActive)

        karaoke.start(paragraphText: "Hola buenos días amigo", index: 0)
        XCTAssertTrue(karaoke.isActive)
        XCTAssertEqual(karaoke.words.count, 4)
        XCTAssertEqual(karaoke.cursor, 0)

        let u1 = karaoke.applySpokenTranscript("hola buenos")
        XCTAssertEqual(u1.nextCursor, 2)
        XCTAssertEqual(u1.newlyClearedIndices, [0, 1])
        XCTAssertEqual(karaoke.completedFraction, 0.5, accuracy: 1e-6)
        XCTAssertFalse(karaoke.isParagraphComplete)

        karaoke.advanceOneWord()
        XCTAssertEqual(karaoke.cursor, 3)
        karaoke.applySpokenTranscript("amigo")
        XCTAssertEqual(karaoke.cursor, 4)
        XCTAssertTrue(karaoke.isParagraphComplete)
        XCTAssertEqual(karaoke.completedFraction, 1.0, accuracy: 1e-6)
    }
}
