import Foundation
import XCTest

@testable import VipiCore

final class LiveComposerLensPolicyTests: XCTestCase {
    func testPolicyConstantsMatchCrossPlatformSpec() {
        XCTAssertEqual(LiveComposerLensPolicy.idleDelayMilliseconds, 600)
        XCTAssertEqual(LiveComposerLensPolicy.minNonWhitespaceChars, 2)
    }

    func testEligibilityGuardsRejectIneligibleStatesAndAllowValidDraft() {
        XCTAssertTrue(
            LiveComposerLensPolicy.canEnterLens(
                text: "Hello",
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: nil,
                pairReady: true
            )
        )

        // Pair not ready
        XCTAssertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text: "Hello",
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: nil,
                pairReady: false
            )
        )

        // Empty, whitespace, single character, single char + trailing space
        for shortDraft in ["", "   ", "\n\t", "a", "y", "H", " a ", "👍🏽"] {
            XCTAssertFalse(
                LiveComposerLensPolicy.canEnterLens(
                    text: shortDraft,
                    selectionCollapsed: true,
                    cursorAtEnd: true,
                    revealedDraftText: nil,
                    pairReady: true
                ),
                "Short draft \(shortDraft.debugDescription) must stay in editing"
            )
        }

        // Exact two non-whitespace characters with surrounding whitespace
        XCTAssertTrue(
            LiveComposerLensPolicy.canEnterLens(
                text: "  hi ",
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: nil,
                pairReady: true
            )
        )

        // Mid-text cursor
        XCTAssertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text: "Hello",
                selectionCollapsed: true,
                cursorAtEnd: false,
                revealedDraftText: nil,
                pairReady: true
            )
        )

        // Active selection
        XCTAssertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text: "Hello",
                selectionCollapsed: false,
                cursorAtEnd: false,
                revealedDraftText: nil,
                pairReady: true
            )
        )

        // Active IME marked text composition
        XCTAssertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text: "にほん",
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: nil,
                pairReady: true,
                hasMarkedText: true
            )
        )

        // Oversized draft above FullMessageBudget.sourceBytes
        let oversized = String(repeating: "a", count: FullMessageBudget.sourceBytes + 1)
        XCTAssertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text: oversized,
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: nil,
                pairReady: true
            )
        )
    }

    func testUserRevealIsStickyUntilNextEdit() {
        let draft = "Coffee tomorrow?"
        XCTAssertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text: draft,
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: draft,
                pairReady: true
            )
        )

        // Moving cursor back to end without editing keeps reveal sticky
        XCTAssertFalse(
            LiveComposerLensPolicy.canEnterLens(
                text: draft,
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: draft,
                pairReady: true
            )
        )

        // Next edit diverges from revealedDraftText and re-enables eligibility
        XCTAssertTrue(
            LiveComposerLensPolicy.canEnterLens(
                text: draft + "!",
                selectionCollapsed: true,
                cursorAtEnd: true,
                revealedDraftText: draft,
                pairReady: true
            )
        )
    }

    func testSelectionStateChecksUTF16EndAndCollapse() {
        XCTAssertEqual(LiveComposerLensPolicy.selectionState(rangeLocation: 0, rangeLength: 0, in: "").collapsed, true)
        XCTAssertEqual(LiveComposerLensPolicy.selectionState(rangeLocation: 0, rangeLength: 0, in: "").atEnd, true)

        let emojiDraft = "Hi 👩🏽‍💻"
        let utf16Len = (emojiDraft as NSString).length
        let atEnd = LiveComposerLensPolicy.selectionState(rangeLocation: utf16Len, rangeLength: 0, in: emojiDraft)
        XCTAssertTrue(atEnd.collapsed && atEnd.atEnd)

        let mid = LiveComposerLensPolicy.selectionState(rangeLocation: 2, rangeLength: 0, in: emojiDraft)
        XCTAssertTrue(mid.collapsed)
        XCTAssertFalse(mid.atEnd)

        let selected = LiveComposerLensPolicy.selectionState(rangeLocation: 0, rangeLength: 2, in: emojiDraft)
        XCTAssertFalse(selected.collapsed)
        XCTAssertFalse(selected.atEnd)
    }

    func testShouldDisplayPreviewRejectsEmptyAndCaseInsensitiveCopies() {
        XCTAssertFalse(LiveComposerLensPolicy.shouldDisplayPreview(originalText: "Hello", translatedText: ""))
        XCTAssertFalse(LiveComposerLensPolicy.shouldDisplayPreview(originalText: "Hello", translatedText: "   \n"))
        XCTAssertFalse(LiveComposerLensPolicy.shouldDisplayPreview(originalText: "Hello", translatedText: "hello"))
        XCTAssertFalse(LiveComposerLensPolicy.shouldDisplayPreview(originalText: "  Hola ", translatedText: "hola"))
        XCTAssertFalse(
            LiveComposerLensPolicy.shouldDisplayPreview(originalText: "caf\u{0065}\u{0301}", translatedText: "CAFÉ")
        )
        XCTAssertTrue(LiveComposerLensPolicy.shouldDisplayPreview(originalText: "Hello", translatedText: "Hola"))
        XCTAssertTrue(
            LiveComposerLensPolicy.shouldDisplayPreview(originalText: "Buenos días", translatedText: "Good morning")
        )
    }
}
