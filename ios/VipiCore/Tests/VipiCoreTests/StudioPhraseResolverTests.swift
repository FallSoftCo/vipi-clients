import VipiCore
import XCTest

final class StudioPhraseResolverTests: XCTestCase {

    func testLicenseId7StrictlyExcludedFromOpenLicenses() {
        XCTAssertFalse(StudioPhraseResolver.isOpenLicenseEligible(.studioVoice))
        XCTAssertEqual(VpackLicense.studioVoice.rawValue, 7)
        XCTAssertTrue(StudioPhraseResolver.isOpenLicenseEligible(.cc0_1_0))
        XCTAssertTrue(StudioPhraseResolver.isOpenLicenseEligible(.ccBy4_0))
        XCTAssertTrue(StudioPhraseResolver.isOpenLicenseEligible(.ccBySa4_0))
    }

    func testHighBitsBucketRoutingHonorsDynamicCatalogBucketCounts() throws {
        let hash = VpackBucketKey.termKeyHash64(language: "en", canonicalKey: "have you seen it")
        let expected64 = String(format: "%02x", Int((hash >> 58) & 0x3F))
        let expected128 = String(format: "%02x", Int((hash >> 57) & 0x7F))
        let expected256 = String(format: "%02x", Int((hash >> 56) & 0xFF))
        XCTAssertEqual(
            try StudioPhraseResolver.routeBucketHex(
                language: "en-US", canonicalPhraseKey: "have you seen it", numBuckets: 64),
            expected64
        )
        XCTAssertEqual(
            try StudioPhraseResolver.routeBucketHex(
                language: "en", canonicalPhraseKey: "have you seen it", numBuckets: 128),
            expected128
        )
        XCTAssertEqual(
            try StudioPhraseResolver.routeBucketHex(
                language: "en", canonicalPhraseKey: "have you seen it", numBuckets: 256),
            expected256
        )
        XCTAssertThrowsError(
            try StudioPhraseResolver.routeBucketHex(
                language: "en", canonicalPhraseKey: "have you seen it", numBuckets: 100)
        )
    }

    func testResolveSelectedPhraseEnforcesTwoToSixWordsAndSurrogateSafety() throws {
        let draft = "Hey Maya 👋, ¿cómo estás hoy? Let me know if you can come!"
        let ns = draft as NSString
        let selStart = ns.range(of: "¿cómo").location
        let hoyRange = ns.range(of: "hoy?")
        let selEnd = hoyRange.location + hoyRange.length

        let resolved = try XCTUnwrap(
            StudioPhraseResolver.resolveSelectedPhrase(
                in: draft,
                selectionStartUTF16: selStart,
                selectionEndUTF16: selEnd,
                language: "es-MX"
            )
        )
        XCTAssertEqual(resolved.surfaceText, "¿cómo estás hoy?")
        XCTAssertEqual(resolved.canonicalKey, "cómo estás hoy")
        XCTAssertEqual(resolved.language, "es")
        XCTAssertEqual(resolved.wordCount, 3)

        // Reversed bounds resolve identically.
        XCTAssertEqual(
            StudioPhraseResolver.resolveSelectedPhrase(
                in: draft,
                selectionStartUTF16: selEnd,
                selectionEndUTF16: selStart,
                language: "es"
            ),
            resolved
        )

        // Collapsed cursor, 1-word selection, and 7-word selection must all return nil.
        XCTAssertNil(
            StudioPhraseResolver.resolveSelectedPhrase(
                in: draft, selectionStartUTF16: selStart, selectionEndUTF16: selStart, language: "es")
        )
        XCTAssertNil(
            StudioPhraseResolver.resolveSelectedPhrase(
                in: draft,
                selectionStartUTF16: selStart,
                selectionEndUTF16: selStart + ("¿cómo" as NSString).length,
                language: "es"
            )
        )
        let sevenWords = "uno dos tres cuatro cinco seis siete"
        XCTAssertNil(
            StudioPhraseResolver.resolveSelectedPhrase(
                in: sevenWords,
                selectionStartUTF16: 0,
                selectionEndUTF16: (sevenWords as NSString).length,
                language: "es"
            )
        )

        // Surrogate-split boundary on 👋 never crashes.
        let emojiLow = ns.range(of: "👋").location + 1
        let withEmoji = try XCTUnwrap(
            StudioPhraseResolver.resolveSelectedPhrase(
                in: draft,
                selectionStartUTF16: emojiLow,
                selectionEndUTF16: selEnd,
                language: "es"
            )
        )
        XCTAssertEqual(withEmoji.canonicalKey, "cómo estás hoy")
    }

    func testResolveFocusedPracticeRunMergesAdjacentConversationalPhraseRunsOnly() throws {
        let nonAdjacent = "I want pan and agua"
        let focusedAgua = try XCTUnwrap(
            StudioPhraseResolver.resolveFocusedPracticeRun(
                in: nonAdjacent,
                wordRangesUTF16: [7..<10, 15..<19],
                focusedWordIndex: 1,
                language: "es"
            )
        )
        XCTAssertEqual(focusedAgua.text, "agua")
        XCTAssertEqual(focusedAgua.startUTF16, 15)
        XCTAssertEqual(focusedAgua.wordIndices, [1])
        XCTAssertFalse(focusedAgua.isStudioPhraseEligible)

        let adjacent = "Hey, ¿cómo estás hoy? See you"
        let ns = adjacent as NSString
        let r0 = ns.range(of: "cómo")
        let r1 = ns.range(of: "estás")
        let r2 = ns.range(of: "hoy")
        let ranges = [
            r0.location..<(r0.location + r0.length),
            r1.location..<(r1.location + r1.length),
            r2.location..<(r2.location + r2.length)
        ]
        for tapIdx in 0...2 {
            let run = try XCTUnwrap(
                StudioPhraseResolver.resolveFocusedPracticeRun(
                    in: adjacent,
                    wordRangesUTF16: ranges,
                    focusedWordIndex: tapIdx,
                    language: "es"
                )
            )
            XCTAssertEqual(run.text, "cómo estás hoy")
            XCTAssertEqual(run.wordIndices, [0, 1, 2])
            XCTAssertEqual(run.practiceWordCount, 3)
            XCTAssertTrue(run.isStudioPhraseEligible)
        }
    }

    func testGreedySubPhrasePlannerPrefersLongestPhraseAndRespectsPunctuationBoundaries() {
        let localPhrases: Set<String> = ["have you", "have you seen it", "on the table", "it yes"]
        let spans1 = PronunciationTextNormalizer.tokenize("Have you seen it on the table?", language: "en")
        let segments1 = StudioPhraseResolver.planGreedySubPhraseSpans(spans1) { localPhrases.contains($0) }
        XCTAssertEqual(
            segments1,
            [
                .phrase(startSpanIndex: 0, endSpanIndexExclusive: 4, canonicalKey: "have you seen it"),
                .phrase(startSpanIndex: 4, endSpanIndexExclusive: 7, canonicalKey: "on the table")
            ]
        )

        let spans2 = PronunciationTextNormalizer.tokenize("I saw it, yes indeed", language: "en")
        let segments2 = StudioPhraseResolver.planGreedySubPhraseSpans(spans2) { localPhrases.contains($0) }
        XCTAssertEqual(
            segments2,
            [
                .singleWord(spanIndex: 0),
                .singleWord(spanIndex: 1),
                .singleWord(spanIndex: 2),
                .singleWord(spanIndex: 3),
                .singleWord(spanIndex: 4)
            ]
        )
    }
}
