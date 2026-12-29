import Foundation
import XCTest

@testable import VipiCore

final class VoiceNoteTranscriptTests: XCTestCase {
    private let sampleSegments: [VoiceTranscriptSegment] = [
        VoiceTranscriptSegment(index: 0, text: "Hola", startMs: 100, durationMs: 350, confidence: 0.96),
        VoiceTranscriptSegment(index: 1, text: "buenos", startMs: 460, durationMs: 400, confidence: 0.93),
        VoiceTranscriptSegment(index: 2, text: "días", startMs: 880, durationMs: 520, confidence: 0.91),
        VoiceTranscriptSegment(index: 3, text: "¿café?", startMs: 2_000, durationMs: 600, confidence: 0.89)
    ]

    func testSyncHighlightsExactSegmentsAndBridgesShortGaps() {
        XCTAssertNil(VoiceTranscriptSync.activeSegmentIndex(segments: [], elapsedMs: 100))
        XCTAssertNil(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: -5))
        XCTAssertNil(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 20))
        XCTAssertEqual(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 80), 0)
        XCTAssertEqual(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 250), 0)
        XCTAssertEqual(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 460), 1)
        XCTAssertEqual(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 870), 1)
        XCTAssertEqual(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 1_050), 2)
        XCTAssertEqual(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 1_480), 2)
        XCTAssertNil(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 1_750))
        XCTAssertEqual(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 2_300), 3)
        XCTAssertNil(VoiceTranscriptSync.activeSegmentIndex(segments: sampleSegments, elapsedMs: 2_900))
        XCTAssertEqual(
            VoiceTranscriptSync.progressFraction(elapsedMs: 1_500, totalDurationMs: 3_000), 0.5, accuracy: 0.001)
        XCTAssertEqual(VoiceTranscriptSync.progressFraction(elapsedMs: 5_000, totalDurationMs: 0), 0.0, accuracy: 0.001)
    }

    func testCodableRoundTripSanitizationAndTruncationDetection() throws {
        let clamped = VoiceTranscriptSegment(index: -3, text: "test", startMs: -10, durationMs: -5, confidence: .nan)
        XCTAssertEqual(clamped.index, 0)
        XCTAssertEqual(clamped.startMs, 0)
        XCTAssertEqual(clamped.durationMs, 0)
        XCTAssertNil(clamped.confidence)

        let meta = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "es",
            localeIdentifier: "es-ES",
            audioDurationMs: 5_200,
            truncatedAtMs: nil,
            segments: sampleSegments,
            fullText: "Hola buenos días ¿café?",
            generatedAtEpochMs: 1_765_500_000_000
        )
        let data = try JSONEncoder().encode(meta)
        let decoded = try JSONDecoder().decode(VoiceTranscriptMetadata.self, from: data)
        XCTAssertEqual(decoded, meta)
        XCTAssertFalse(decoded.isTruncated)

        let clipped = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en",
            localeIdentifier: "en-US",
            audioDurationMs: 74_000,
            truncatedAtMs: 60_000,
            segments: sampleSegments,
            fullText: "Clipped sample",
            generatedAtEpochMs: 1_765_500_000_000
        )
        XCTAssertTrue(clipped.isTruncated)

        let toleranceClipped = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en",
            localeIdentifier: "en-US",
            audioDurationMs: 60_200,
            truncatedAtMs: 60_000,
            segments: sampleSegments,
            fullText: "Within tolerance",
            generatedAtEpochMs: 1_765_500_000_000
        )
        XCTAssertFalse(toleranceClipped.isTruncated)

        let clampedOverCap = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en",
            localeIdentifier: "en-US",
            audioDurationMs: 186_000,
            truncatedAtMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs,
            segments: sampleSegments,
            fullText: "Clamped over cap",
            generatedAtEpochMs: 1_765_500_000_000
        )
        XCTAssertEqual(clampedOverCap.audioDurationMs, 180_000)
        XCTAssertEqual(clampedOverCap.truncatedAtMs, 180_000)
        XCTAssertTrue(clampedOverCap.isTruncated)
        let clampedDecoded = try JSONDecoder().decode(
            VoiceTranscriptMetadata.self, from: JSONEncoder().encode(clampedOverCap))
        XCTAssertTrue(clampedDecoded.isTruncated)

        let clampedExactCap = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en",
            localeIdentifier: "en-US",
            audioDurationMs: 180_000,
            truncatedAtMs: 180_000,
            segments: sampleSegments,
            fullText: "Exact cap segment trimmed",
            generatedAtEpochMs: 1_765_500_000_000
        )
        XCTAssertTrue(clampedExactCap.isTruncated)

        let fullCapUntruncated = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en",
            localeIdentifier: "en-US",
            audioDurationMs: 180_000,
            truncatedAtMs: nil,
            segments: sampleSegments,
            fullText: "Full cap untruncated",
            generatedAtEpochMs: 1_765_500_000_000
        )
        XCTAssertFalse(fullCapUntruncated.isTruncated)

        let bogusShorterCap = VoiceTranscriptMetadata(
            engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
            languageCode: "en",
            localeIdentifier: "en-US",
            audioDurationMs: 120_000,
            truncatedAtMs: 180_000,
            segments: sampleSegments,
            fullText: "Invalid truncation marker",
            generatedAtEpochMs: 1_765_500_000_000
        )
        XCTAssertFalse(bogusShorterCap.isTruncated)
    }

    func testAppleSpeechTranscriberStrictlyIntersectsVerifiedAllowlistAndLiveLocales() {
        // Include false-positive locales (ar_SA, sw_KE, ru_RU) to verify allowlist intersection.
        let liveSupported = [
            "ar_SA", "sw_KE", "ru_RU",
            "de_DE", "en_US", "es_ES", "fr_FR", "it_IT", "ja_JP", "ko_KR", "pt_BR", "zh_CN"
        ]
        let liveInstalled = ["ar_SA", "sw_KE", "en_US", "es_ES", "zh_CN"]

        XCTAssertEqual(
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: "es",
                isTranscriberAvailable: false,
                supportedLocales: liveSupported,
                installedLocales: liveInstalled
            ),
            .unavailable(reason: .osUnsupported)
        )
        XCTAssertEqual(
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: "ar",
                isTranscriberAvailable: true,
                supportedLocales: liveSupported,
                installedLocales: liveInstalled
            ),
            .unavailable(reason: .languageUnsupported)
        )
        XCTAssertEqual(
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: "sw",
                isTranscriberAvailable: true,
                supportedLocales: liveSupported,
                installedLocales: liveInstalled
            ),
            .unavailable(reason: .languageUnsupported)
        )
        XCTAssertEqual(
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: "ja",
                isTranscriberAvailable: true,
                supportedLocales: liveSupported,
                installedLocales: liveInstalled
            ),
            .unavailable(reason: .offlineAssetMissing)
        )
        XCTAssertEqual(
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: "es",
                isTranscriberAvailable: true,
                supportedLocales: liveSupported,
                installedLocales: liveInstalled
            ),
            .availableOffline(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                localeIdentifier: "es-ES",
                maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
            )
        )
        XCTAssertEqual(
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: "cmn-Hans",
                isTranscriberAvailable: true,
                supportedLocales: liveSupported,
                installedLocales: liveInstalled
            ),
            .availableOffline(
                engine: VoiceTranscriptMetadata.engineAppleSpeechTranscriber,
                localeIdentifier: "zh-CN",
                maxAudioDurationMs: VoiceTranscriptMetadata.vipiMaxVoiceDurationMs
            )
        )

        // Missing from live supportedLocales fails closed even for allowlisted language.
        XCTAssertEqual(
            VoiceTranscriptCatalog.evaluateAppleSpeechTranscriberCapability(
                languageCode: "fr",
                isTranscriberAvailable: true,
                supportedLocales: ["en_US", "es_ES"],
                installedLocales: ["en_US", "es_ES", "fr_FR"]
            ),
            .unavailable(reason: .languageUnsupported)
        )

        XCTAssertFalse(VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: "ja"))
        XCTAssertFalse(VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: "zh-CN"))
        XCTAssertTrue(VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: "es"))
        XCTAssertTrue(VoiceTranscriptCatalog.usesSpacesBetweenSegments(languageCode: "ko"))
    }

    func testSanitizeTranscriptPreviewStripsBiDiControlCollapsesWhitespaceAndCaps() {
        XCTAssertEqual(VoiceNoteTranscriptCore.shortNotificationTranscriptMaxDurationMs, 30_000)
        XCTAssertEqual(VoiceNoteTranscriptCore.senderTranscriptBudgetSeconds, 2.8, accuracy: 0.001)
        XCTAssertEqual(VoiceNoteTranscriptCore.maxTranscriptPreviewChars, 220)

        XCTAssertNil(VoiceNoteTranscriptCore.sanitizeTranscriptPreview(nil))
        XCTAssertNil(VoiceNoteTranscriptCore.sanitizeTranscriptPreview(""))
        XCTAssertNil(VoiceNoteTranscriptCore.sanitizeTranscriptPreview("  \n\t\r\n  "))
        XCTAssertNil(
            VoiceNoteTranscriptCore.sanitizeTranscriptPreview(
                "\u{202E}\u{2066}\u{2067}\u{2068}\u{2069}\u{200E}\u{200F}\u{061C}\u{0000}\u{0007}\u{001B}"
            )
        )

        let dirty = "  Meet\u{202E} at\n\n\tthe\u{2066} cafe\u{2069}\u{0000} \u{061C}\u{200E}at\u{200F} 5pm!  "
        XCTAssertEqual(
            VoiceNoteTranscriptCore.sanitizeTranscriptPreview(dirty),
            "Meet at the cafe at 5pm!"
        )

        // Exact 220-char boundary is preserved without ellipsis.
        let exact220 = String(repeating: "a", count: 220)
        XCTAssertEqual(VoiceNoteTranscriptCore.sanitizeTranscriptPreview(exact220), exact220)

        // Over 220 grapheme clusters truncates to 219 + ellipsis (220 total).
        let over220 = String(repeating: "b", count: 250)
        let capped = VoiceNoteTranscriptCore.sanitizeTranscriptPreview(over220)
        XCTAssertEqual(capped?.count, 220)
        XCTAssertEqual(capped, String(repeating: "b", count: 219) + "…")

        // Extended grapheme clusters (combining accents) are never split mid-cluster.
        let accented = String(repeating: "e\u{0301}", count: 225)
        let cappedAccented = VoiceNoteTranscriptCore.sanitizeTranscriptPreview(accented)
        XCTAssertEqual(cappedAccented?.count, 220)
        XCTAssertTrue(cappedAccented?.hasSuffix("…") == true)
    }

    func testFormatVoiceNotificationBodyUsesSanitizedSnippetOrFallback() {
        XCTAssertEqual(
            VoiceNoteTranscriptCore.formatVoiceNotificationBody(
                transcriptPreview: "On\nmy\u{202E} way!",
                fallback: "Voice message"
            ),
            "🎤 \"On my way!\""
        )
        XCTAssertEqual(
            VoiceNoteTranscriptCore.formatVoiceNotificationBody(
                transcriptPreview: "   \u{202E}\u{0000}  ",
                fallback: "Voice message"
            ),
            "Voice message"
        )
        XCTAssertEqual(
            VoiceNoteTranscriptCore.formatVoiceNotificationBody(
                transcriptPreview: nil,
                fallback: "Voice message"
            ),
            "Voice message"
        )
        XCTAssertEqual(VoiceNoteTranscriptCore.sanitizeTranscriptLanguage(" ES_es "), "es-es")
        XCTAssertNil(VoiceNoteTranscriptCore.sanitizeTranscriptLanguage("x"))
        XCTAssertNil(VoiceNoteTranscriptCore.sanitizeTranscriptLanguage("en;drop table"))
    }
}
