import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class UxAuditFixesTests: XCTestCase {

    // MARK: - P0-2: Dark & Light Call End / Destructive Contrast (WCAG >= 4.5:1 / >= 5.0:1)

    func testCallEndBackgroundMeetsWcagContrastWithWhiteInLightAndDarkMode() {
        let lightTraits = UITraitCollection(userInterfaceStyle: .light)
        let darkTraits = UITraitCollection(userInterfaceStyle: .dark)
        let lightBg = UIColor(VipiDesign.callEndBackground).resolvedColor(with: lightTraits)
        let darkBg = UIColor(VipiDesign.callEndBackground).resolvedColor(with: darkTraits)

        let lightRatio = wcagContrastRatio(lightBg, .white)
        let darkRatio = wcagContrastRatio(darkBg, .white)

        XCTAssertGreaterThanOrEqual(lightRatio, 5.0, "Light mode End/Decline button contrast must be >= 5.0:1")
        XCTAssertGreaterThanOrEqual(darkRatio, 5.0, "Dark mode End/Decline button contrast must be >= 5.0:1")
    }

    func testDestructiveTextMeetsContrastAndDiffersFromPrimaryAccentInDarkMode() {
        let darkTraits = UITraitCollection(userInterfaceStyle: .dark)
        let surface = UIColor(VipiDesign.surface).resolvedColor(with: darkTraits)
        let destructive = UIColor(VipiDesign.destructiveText).resolvedColor(with: darkTraits)
        let accent = UIColor(VipiDesign.highlight).resolvedColor(with: darkTraits)

        let ratio = wcagContrastRatio(destructive, surface)
        XCTAssertGreaterThanOrEqual(ratio, 4.5, "Dark mode destructive text must meet WCAG AA >= 4.5:1 on surface")

        let dist = rgbDistance(destructive, accent)
        XCTAssertGreaterThan(dist, 0.25, "Dark mode destructive text must be visually distinct from primary accent")
    }

    // MARK: - P1-4: Pronunciation Settings Dynamic Catalog Size & Coming Soon

    func testHumanPronunciationIdleCopyUsesDynamicCatalogBytesWithoutHardcoded15MB() {
        let withCatalog = HumanPronunciationSettingsSection.summaryText(
            for: .idle, name: "Spanish", catalogBytes: 6_781_128
        )
        XCTAssertTrue(withCatalog.contains("~6 MB"), "Expected live catalog size ~6 MB, got: \(withCatalog)")
        XCTAssertFalse(withCatalog.contains("~15 MB"))

        let withoutCatalog = HumanPronunciationSettingsSection.summaryText(
            for: .idle, name: "Spanish", catalogBytes: nil
        )
        XCTAssertTrue(withoutCatalog.contains("~6–20 MB"), "Expected range fallback, got: \(withoutCatalog)")
        XCTAssertFalse(withoutCatalog.contains("~15 MB"))

        let comingSoon = HumanPronunciationSettingsSection.summaryText(for: .unavailable, name: "Japanese")
        XCTAssertTrue(comingSoon.localizedCaseInsensitiveContains("coming soon"))
    }

    // MARK: - P1-5: Viewport Voice Mirror Host Token Lifecycle & Regional Variant Integrity

    @MainActor
    func testViewportVoiceMirrorHostTokenPreventsStaleDisappearReset() {
        let controller = ViewportVoiceMirrorController.shared
        defer { controller.dismissAll() }

        let oldHost = UUID()
        let newHost = UUID()
        controller.registerHost(oldHost)
        controller.applyPreviewState(phase: .listening, liveRms: 0.12)
        XCTAssertEqual(controller.phase, .listening)

        // New host takes ownership before old host's onDisappear fires.
        controller.registerHost(newHost)
        controller.unregisterHost(oldHost)
        XCTAssertEqual(controller.phase, .listening, "Stale host onDisappear must not wipe active host listening state")

        // Active host disappearing cleanly stops listening.
        controller.unregisterHost(newHost)
        XCTAssertEqual(controller.phase, .idle)
    }

    // MARK: - P1-6: Group Header Subtitle Preserves Member Count When languageCount == 0

    func testGroupHeaderSubtitleShowsMemberCountEvenWithZeroSharedLanguages() {
        XCTAssertEqual(
            PeerLearningCopy.groupHeaderSubtitle(memberCount: 200, languageCount: 0, compact: false),
            "200 people"
        )
        XCTAssertEqual(
            PeerLearningCopy.groupHeaderSubtitle(memberCount: 200, languageCount: 0, compact: true),
            "200 people"
        )
        XCTAssertEqual(
            PeerLearningCopy.groupHeaderSubtitle(memberCount: 1, languageCount: 0, compact: false),
            "1 person"
        )
        XCTAssertEqual(
            PeerLearningCopy.groupHeaderSubtitle(memberCount: 200, languageCount: 3, compact: false),
            "200 people · 3 languages"
        )
        XCTAssertEqual(
            PeerLearningCopy.groupHeaderSubtitle(memberCount: 200, languageCount: 3, compact: true),
            "3 languages"
        )
        XCTAssertNil(PeerLearningCopy.groupHeaderSubtitle(memberCount: 0, languageCount: 3, compact: false))
    }

    // MARK: - P1-11: Human-Readable Trip Date Range Formatting

    func testTripDateRangeFormatterFormatsIsoDatesHumanReadably() {
        let usLocale = Locale(identifier: "en_US")
        XCTAssertEqual(
            TripDateRangeFormatter.format(startISO: "2026-12-20", endISO: "2026-12-22", locale: usLocale),
            "Dec 20 – Dec 22"
        )
        XCTAssertEqual(
            TripDateRangeFormatter.formatDateRangeString("2026-12-20 – 2026-12-22", locale: usLocale),
            "Dec 20 – Dec 22"
        )
        XCTAssertEqual(
            TripDateRangeFormatter.format(startISO: "2026-12-20", endISO: "2026-12-20", locale: usLocale),
            "Dec 20"
        )
        XCTAssertEqual(
            TripDateRangeFormatter.format(startISO: "2026-12-28", endISO: "2027-01-02", locale: usLocale),
            "Dec 28, 2026 – Jan 2, 2027"
        )
        XCTAssertEqual(TripDateRangeFormatter.formatDateRangeString("Pinned", locale: usLocale), "Pinned")
    }

    // MARK: - P1-13: Karaoke Highlight Excludes Leading/Trailing Punctuation

    func testImmersionHighlightRangeTrimsSurroundingPunctuation() {
        let deep = "¡Sí, trae agua y el libro!" as NSString
        let rawSi = deep.range(of: "¡Sí,")
        let trimmedSi = ImmersionHighlightRange.trimmedWordRange(rawSi, in: deep)
        XCTAssertEqual(deep.substring(with: trimmedSi), "Sí")

        let rawLibro = deep.range(of: "libro!")
        let trimmedLibro = ImmersionHighlightRange.trimmedWordRange(rawLibro, in: deep)
        XCTAssertEqual(deep.substring(with: trimmedLibro), "libro")

        let quoted = "\"¿Café?\"" as NSString
        let trimmedCafe = ImmersionHighlightRange.trimmedWordRange(
            NSRange(location: 0, length: quoted.length), in: quoted)
        XCTAssertEqual(quoted.substring(with: trimmedCafe), "Café")

        let punctOnly = "...?!" as NSString
        let empty = ImmersionHighlightRange.trimmedWordRange(
            NSRange(location: 0, length: punctOnly.length), in: punctOnly)
        XCTAssertEqual(empty.location, NSNotFound)
        XCTAssertEqual(empty.length, 0)
    }

    // MARK: - Half-Duplex Mutual Exclusion (No Speaker Bleed Into Mic)

    func testVoicePracticeHalfDuplexMutualExclusionAndTailGate() {
        defer { VoiceAudioHandoff.stopCurrent() }

        // 1. Acoustic tail gate drops exact 150ms @ 16 kHz = 2,400 samples before keeping speech.
        let gate = RamPcm16Recorder.tailGateSampleCount(sampleRate: 16_000, tailMs: 150)
        XCTAssertEqual(gate, 2_400)
        let synthetic = (0..<2_600).map { Double($0) }
        let kept = RamPcm16Recorder.dropLeadingSamples(synthetic, dropCount: gate)
        XCTAssertEqual(kept.count, 200)
        XCTAssertEqual(kept.first, 2_400.0)
        XCTAssertEqual(RamPcm16Recorder.dropLeadingSamples([1.0, 2.0], dropCount: gate), [])

        // 2. Rapid phrase -> waveform -> phrase -> waveform -> teardown transitions never overlap.
        let owner = ProsodyMirrorAudioOwner()
        var states: [(Bool, Bool)] = []
        owner.onStateChanged = { playing, recording in
            XCTAssertFalse(playing && recording, "Playback and recording must never be active simultaneously")
            states.append((playing, recording))
        }

        let play1 = owner.beginPlaybackClaim()
        XCTAssertTrue(owner.isPlaybackActive)
        XCTAssertFalse(owner.isRecordingActive)
        XCTAssertTrue(VoiceAudioHandoff.owns(owner))

        let (rec1, stoppedPrior1) = owner.beginRecordingClaim()
        XCTAssertTrue(stoppedPrior1, "Switching from playback to recording must flag prior active audio")
        XCTAssertFalse(owner.isPlaybackActive)
        XCTAssertTrue(owner.isRecordingActive)
        XCTAssertNotEqual(play1, owner.playbackGeneration)

        // Stale playback completion must not clear newer recording state.
        owner.finishPlayback(expectedGeneration: play1)
        XCTAssertTrue(owner.isRecordingActive)

        let play2 = owner.beginPlaybackClaim()
        XCTAssertTrue(owner.isPlaybackActive)
        XCTAssertFalse(owner.isRecordingActive)
        XCTAssertNotEqual(rec1, owner.recordGeneration)
        XCTAssertNotEqual(play1, play2)

        // External SpeechPlayback/chat-bubble audio claiming VoiceAudioHandoff must yield Deep dive cleanly.
        let rivalBubblePlayer = NSObject()
        var rivalStopped = false
        VoiceAudioHandoff.claim(rivalBubblePlayer) { rivalStopped = true }
        XCTAssertFalse(owner.isPlaybackActive)
        XCTAssertFalse(owner.isRecordingActive)
        XCTAssertTrue(VoiceAudioHandoff.owns(rivalBubblePlayer))

        // ViewportVoiceMirrorController stopping clears any active state & releases safely.
        let mirror = ViewportVoiceMirrorController.shared
        mirror.applyPreviewState(phase: .listening, liveRms: 0.4)
        VoiceAudioHandoff.claim(mirror) { mirror.stopListening(clearHighlight: false) }
        XCTAssertTrue(rivalStopped, "Claiming VoiceAudioHandoff for listening must stop rival playback")
        VoiceAudioHandoff.claim(rivalBubblePlayer) {}
        XCTAssertEqual(mirror.phase, .idle, "Chat bubble playback claiming VoiceAudioHandoff must stop listening")

        owner.teardown()
        VoiceAudioHandoff.release(rivalBubblePlayer)
        XCTAssertFalse(VoiceAudioHandoff.hasActiveOwner)
        XCTAssertFalse(states.isEmpty)
    }

    // MARK: - Helpers

    private func relativeLuminance(_ color: UIColor) -> Double {
        var r: CGFloat = 0
        var g: CGFloat = 0
        var b: CGFloat = 0
        var a: CGFloat = 0
        color.getRed(&r, green: &g, blue: &b, alpha: &a)
        func linear(_ c: CGFloat) -> Double {
            let v = Double(c)
            return v <= 0.03928 ? v / 12.92 : pow((v + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * linear(r) + 0.7152 * linear(g) + 0.0722 * linear(b)
    }

    private func wcagContrastRatio(_ first: UIColor, _ second: UIColor) -> Double {
        let l1 = relativeLuminance(first)
        let l2 = relativeLuminance(second)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private func rgbDistance(_ first: UIColor, _ second: UIColor) -> Double {
        var r1: CGFloat = 0
        var g1: CGFloat = 0
        var b1: CGFloat = 0
        var a1: CGFloat = 0
        var r2: CGFloat = 0
        var g2: CGFloat = 0
        var b2: CGFloat = 0
        var a2: CGFloat = 0
        first.getRed(&r1, green: &g1, blue: &b1, alpha: &a1)
        second.getRed(&r2, green: &g2, blue: &b2, alpha: &a2)
        let dr = Double(r1 - r2)
        let dg = Double(g1 - g2)
        let db = Double(b1 - b2)
        return sqrt(dr * dr + dg * dg + db * db)
    }
}
