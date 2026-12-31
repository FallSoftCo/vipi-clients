import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

final class Phase3UiGalleryAndCdnTests: XCTestCase {
    @MainActor
    func testLiveBunnyCdnDownloadsUniversalV3PackAndScores() async throws {
        let tmpDir = FileManager.default.temporaryDirectory.appendingPathComponent(
            "live-cdn-pron-v3-\(UUID().uuidString)", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tmpDir) }

        let store = PronunciationPackStore(storageRoot: tmpDir)
        let installed = try await store.ensureInstalled(allowCellular: true)
        XCTAssertTrue(installed, "Live CDN install from voices.mambovipi.app/pron-v3 must succeed")
        XCTAssertTrue(store.isInstalled)
        XCTAssertTrue(PronunciationPackStore.checkInstalled(in: tmpDir))

        let dhPack = try XCTUnwrap(PronunciationDualHeadOnnx.installedPack(in: tmpDir))
        XCTAssertTrue(PronunciationDualHeadOnnx.verifyPackFile(dhPack))
        let hcPack = try XCTUnwrap(PronunciationHeadCOnnx.installedPack(in: tmpDir))
        XCTAssertTrue(PronunciationHeadCOnnx.verifyPackFile(hcPack))

        let pcm = Self.synthesizeRisingPcmFloat(durationSec: 0.55)
        let dhRunner = PronunciationDualHeadOnnx()
        let raw = try await dhRunner.encodeRaw(samples: pcm, packOverride: dhPack, nowMs: 600_000)
        XCTAssertGreaterThan(raw.logProbs.count, 15)
        XCTAssertEqual(raw.clipEmbed.first?.count, PronunciationV3Core.headDEmbedDim)

        let tid = raw.tokenToID["a"] ?? 1
        let batch = PronunciationV3Core.buildHeadCFeatures(
            logProbs: raw.logProbs,
            prosody: raw.rawProsody,
            clipEmbed: raw.clipEmbed,
            xRms: raw.xRms,
            targetGroups: [[tid]],
            wordInitialFlags: [true]
        )
        let hcRunner = PronunciationHeadCOnnx()
        let rawScores = try await hcRunner.score(batch: batch, packOverride: hcPack, nowMs: 600_000)
        let scores = try XCTUnwrap(rawScores)
        XCTAssertGreaterThanOrEqual(scores.sentenceTotal, 0.0)
        XCTAssertLessThanOrEqual(scores.sentenceTotal, 10.0)

        hcRunner.clear()
        store.resetForAccountDeletion()
        XCTAssertFalse(FileManager.default.fileExists(atPath: tmpDir.path))
    }

    @MainActor
    func testCapturePhase3UiGalleryScreenshots() async throws {
        let docs = try XCTUnwrap(FileManager.default.urls(for: .documentDirectory, in: .userDomainMask).first)
        let outDir = docs.appendingPathComponent("phase3-ui-gallery-v3", isDirectory: true)
        try? FileManager.default.removeItem(at: outDir)
        try FileManager.default.createDirectory(at: outDir, withIntermediateDirectories: true)

        let refSpanishURL = FileManager.default.temporaryDirectory.appendingPathComponent("ios-gallery-es.wav")
        let refVietURL = FileManager.default.temporaryDirectory.appendingPathComponent("ios-gallery-vi.wav")
        try Self.writePcm16Wav(
            url: refSpanishURL, pcm: Self.synthesizeContourDouble(rising: true, glottalMid: false))
        try Self.writePcm16Wav(
            url: refVietURL, pcm: Self.synthesizeContourDouble(rising: true, glottalMid: true))
        defer {
            try? FileManager.default.removeItem(at: refSpanishURL)
            try? FileManager.default.removeItem(at: refVietURL)
            ViewportVoiceMirrorController.shared.dismissAll()
        }

        let spanishLearner = ProsodyMirrorCore.analyzePitchAndPhonation(
            pcm16k: Self.synthesizeContourDouble(rising: true, glottalMid: false, freqScale: 1.03)
        )
        let vietLearner = ProsodyMirrorCore.analyzePitchAndPhonation(
            pcm16k: Self.synthesizeContourDouble(rising: false, glottalMid: true, freqScale: 0.94)
        )

        let clearSpanishFeedback = PronunciationV3Core.CoachFeedback(
            tone: .clear,
            tipKind: .clearNativeEar,
            focusWordIndex: nil,
            focusWordText: nil,
            expectedIpa: nil,
            heardIpa: nil,
            wordStatuses: ["¿Qué", "tal", "el", "fin", "de", "semana?"].enumerated().map {
                .init(wordIndex: $0.offset, text: $0.element, status: .clear)
            },
            consumesImmersionQuota: false
        )
        let polishSpanishText = "Me encanta ese perro pequeño"
        let polishSpanishHighlight = ViewportActiveHighlight(
            candidateID: "msg-2",
            match: .init(
                candidateID: "msg-2",
                matchedText: polishSpanishText,
                wordStart: 0,
                wordEndInclusive: 4,
                charStart: 0,
                charEndExclusive: polishSpanishText.count,
                language: "es",
                confidence: 0.89,
                acousticSimilarity: 0.88,
                matchedWordTokens: ViewportSpeechMatcherCore.tokenizeWithIpa(text: polishSpanishText, language: "es"),
                hasReferenceAudio: true,
                sourceKind: .chatBubble
            ),
            feedback: .init(
                tone: .polishOne,
                tipKind: .soundContrast,
                focusWordIndex: 3,
                focusWordText: "perro",
                expectedIpa: "r",
                heardIpa: "ɾ",
                wordStatuses: ["Me", "encanta", "ese", "perro", "pequeño"].enumerated().map {
                    .init(wordIndex: $0.offset, text: $0.element, status: $0.offset == 3 ? .polish : .clear)
                },
                consumesImmersionQuota: false
            ),
            learnerProsody: spanishLearner,
            headDTrajectorySimilarity: 0.78,
            hasReplay: true,
            hasReferenceLoader: true
        )
        let clearSpanishText = "¿Qué tal el fin de semana?"
        let clearSpanishHighlight = ViewportActiveHighlight(
            candidateID: "msg-1",
            match: .init(
                candidateID: "msg-1",
                matchedText: clearSpanishText,
                wordStart: 0,
                wordEndInclusive: 5,
                charStart: 0,
                charEndExclusive: clearSpanishText.count,
                language: "es",
                confidence: 0.94,
                acousticSimilarity: 0.95,
                matchedWordTokens: ViewportSpeechMatcherCore.tokenizeWithIpa(text: clearSpanishText, language: "es"),
                hasReferenceAudio: true,
                sourceKind: .chatBubble
            ),
            feedback: clearSpanishFeedback,
            learnerProsody: spanishLearner,
            headDTrajectorySimilarity: 0.88,
            hasReplay: true,
            hasReferenceLoader: true
        )
        let vietGlottalFeedback = PronunciationV3Core.CoachFeedback(
            tone: .polishOne,
            tipKind: .glottalCreakAdd,
            focusWordIndex: 1,
            focusWordText: "mã",
            expectedIpa: "aˀ",
            heardIpa: "a",
            wordStatuses: ["con", "mã", "đẹp", "quá"].enumerated().map {
                .init(wordIndex: $0.offset, text: $0.element, status: $0.offset == 1 ? .polish : .clear)
            },
            consumesImmersionQuota: false
        )

        // Register real candidate reference loaders so ViewportVoiceMirrorHost loads real pitch contours.
        let controller = ViewportVoiceMirrorController.shared
        controller.registerCandidate(
            RegisteredViewportItem(
                candidate: .init(
                    id: "msg-1", text: clearSpanishText, language: "es", centerYNormalized: 0.30,
                    readingHint: nil, ipaHint: nil, hasReferenceAudio: true, sourceKind: .chatBubble),
                onReplay: {},
                loadReferenceAudio: { refSpanishURL },
                onPracticed: nil
            )
        )
        controller.registerCandidate(
            RegisteredViewportItem(
                candidate: .init(
                    id: "msg-2", text: polishSpanishText, language: "es", centerYNormalized: 0.48,
                    readingHint: nil, ipaHint: nil, hasReferenceAudio: true, sourceKind: .chatBubble),
                onReplay: {},
                loadReferenceAudio: { refSpanishURL },
                onPracticed: nil
            )
        )
        let vietText = "con mã đẹp quá"
        controller.registerCandidate(
            RegisteredViewportItem(
                candidate: .init(
                    id: "msg-vi", text: vietText, language: "vi", centerYNormalized: 0.50,
                    readingHint: nil, ipaHint: nil, hasReferenceAudio: true, sourceKind: .chatBubble),
                onReplay: {},
                loadReferenceAudio: { refVietURL },
                onPracticed: nil
            )
        )
        controller.registerCandidate(
            RegisteredViewportItem(
                candidate: .init(
                    id: "msg-es", text: clearSpanishText, language: "es", centerYNormalized: 0.30,
                    readingHint: nil, ipaHint: nil, hasReferenceAudio: true, sourceKind: .chatBubble),
                onReplay: {},
                loadReferenceAudio: { refSpanishURL },
                onPracticed: nil
            )
        )
        let entrySpanishHighlight = ViewportActiveHighlight(
            candidateID: "msg-es",
            match: clearSpanishHighlight.match,
            feedback: .init(
                tone: .retryQuiet, tipKind: .naturalRhythm, focusWordIndex: nil, focusWordText: nil,
                expectedIpa: nil, heardIpa: nil, wordStatuses: [], consumesImmersionQuota: false),
            learnerProsody: nil,
            headDTrajectorySimilarity: nil,
            hasReplay: true,
            hasReferenceLoader: true
        )
        let mirrorClearSpanishHighlight = ViewportActiveHighlight(
            candidateID: "msg-es",
            match: clearSpanishHighlight.match,
            feedback: clearSpanishFeedback,
            learnerProsody: spanishLearner,
            headDTrajectorySimilarity: 0.88,
            hasReplay: true,
            hasReferenceLoader: true
        )
        let vietGlottalHighlight = ViewportActiveHighlight(
            candidateID: "msg-vi",
            match: .init(
                candidateID: "msg-vi",
                matchedText: vietText,
                wordStart: 0,
                wordEndInclusive: 3,
                charStart: 0,
                charEndExclusive: vietText.count,
                language: "vi",
                confidence: 0.87,
                acousticSimilarity: 0.86,
                matchedWordTokens: ViewportSpeechMatcherCore.tokenizeWithIpa(text: vietText, language: "vi"),
                hasReferenceAudio: true,
                sourceKind: .chatBubble
            ),
            feedback: vietGlottalFeedback,
            learnerProsody: vietLearner,
            headDTrajectorySimilarity: 0.74,
            hasReplay: true,
            hasReferenceLoader: true
        )

        let prevTheme = VipiPalette.activeThemeId
        VipiPalette.setActiveTheme(.mambo)
        defer { VipiPalette.setActiveTheme(prevTheme) }

        // 1. Real Chat — Morphed Full-Width Live Waveform Bottom Bar (Light)
        controller.dismissAll()
        controller.applyPreviewState(phase: .listening, liveRms: 0.72, activeHighlight: nil)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .light,
            output: outDir.appendingPathComponent("ios_01_realchat_listening_light.png"),
            settleMs: 360
        )

        // 2. Real Chat — Morphed Full-Width Live Waveform Bottom Bar (Dark)
        controller.applyPreviewState(phase: .listening, liveRms: 0.78, activeHighlight: nil)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .dark,
            output: outDir.appendingPathComponent("ios_02_realchat_listening_dark.png"),
            settleMs: 360
        )

        // 3. Real Chat — Inline Handmade Highlighter on `perro` + Morphed Bottom Bar (Light)
        controller.applyPreviewState(phase: .idle, liveRms: 0, activeHighlight: polishSpanishHighlight)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .light,
            output: outDir.appendingPathComponent("ios_03_realchat_polish_light.png"),
            settleMs: 360
        )

        // 4. Real Chat — Inline Handmade Sage Highlighter + Morphed Bottom Bar (Dark)
        controller.applyPreviewState(phase: .idle, liveRms: 0, activeHighlight: clearSpanishHighlight)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .dark,
            output: outDir.appendingPathComponent("ios_04_realchat_clear_dark.png"),
            settleMs: 360
        )

        // 5. Deep dive — Fresh Entry with Breathing Full-Width Waveform Band (Light)
        controller.applyPreviewState(phase: .idle, liveRms: 0, activeHighlight: nil)
        controller.openExpandedMirror(entrySpanishHighlight)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .light,
            output: outDir.appendingPathComponent("ios_05_deepdive_entry_light.png"),
            settleMs: 680
        )

        // 6. Deep dive — Clear Spanish Take with Handmade Word Highlighter Strokes (Light)
        controller.openExpandedMirror(mirrorClearSpanishHighlight)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .light,
            output: outDir.appendingPathComponent("ios_06_deepdive_clear_light.png"),
            settleMs: 680
        )

        // 7. Deep dive — Clear Spanish Take with Handmade Word Highlighter Strokes (Dark)
        controller.openExpandedMirror(mirrorClearSpanishHighlight)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .dark,
            output: outDir.appendingPathComponent("ios_07_deepdive_clear_dark.png"),
            settleMs: 680
        )

        // 8. Deep dive — Active Surging Full-Width Waveform + Vivid Amber Stroke on `mã` (Light)
        controller.openExpandedMirror(vietGlottalHighlight)
        controller.applyPreviewExpandedRecording(isRecording: true, liveLevel: 0.78)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .light,
            output: outDir.appendingPathComponent("ios_08_deepdive_glottal_light.png"),
            settleMs: 680
        )

        // 9. Deep dive — Active Surging Full-Width Waveform + Vivid Amber Stroke on `mã` (Dark)
        controller.openExpandedMirror(vietGlottalHighlight)
        controller.applyPreviewExpandedRecording(isRecording: true, liveLevel: 0.82)
        try await renderToPng(
            RealVipiChatGalleryView(),
            style: .dark,
            output: outDir.appendingPathComponent("ios_09_deepdive_glottal_dark.png"),
            settleMs: 680
        )
    }

    @MainActor
    private func renderToPng<V: View>(
        _ view: V,
        style: UIUserInterfaceStyle,
        output: URL,
        settleMs: UInt64 = 250
    ) async throws {
        let size = CGSize(width: 393, height: 852)
        let host = UIHostingController(rootView: view)
        host.overrideUserInterfaceStyle = style
        host.view.frame = CGRect(origin: .zero, size: size)
        host.view.backgroundColor = VipiPalette.uiColor(.canvas, theme: .mambo)

        let windowScene = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.first
        let window: UIWindow
        if let windowScene {
            window = UIWindow(windowScene: windowScene)
        } else {
            window = UIWindow(frame: CGRect(origin: .zero, size: size))
        }
        window.frame = CGRect(origin: .zero, size: size)
        window.overrideUserInterfaceStyle = style
        window.rootViewController = host
        window.makeKeyAndVisible()
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()

        try await Task.sleep(for: .milliseconds(settleMs))
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()

        let format = UIGraphicsImageRendererFormat()
        format.scale = 3.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: size, format: format)
        let image = renderer.image { _ in
            window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
        }
        window.isHidden = true
        window.rootViewController = nil

        let png = try XCTUnwrap(image.pngData())
        try png.write(to: output, options: .atomic)
        XCTAssertGreaterThan(png.count, 10_000, "Rendered iOS screenshot \(output.lastPathComponent) must be non-empty")
    }

    private static func synthesizeRisingPcmFloat(durationSec: Double) -> [Float] {
        let sr = 16_000.0
        let n = Int(durationSec * sr)
        return (0..<n).map { i in
            let t = Double(i) / sr
            let phase = 2.0 * Double.pi * (120.0 * t + 0.5 * 45.0 / durationSec * t * t)
            let env = min(1.0, min(Double(i) / 320.0, Double(n - 1 - i) / 320.0))
            return Float((0.35 * sin(phase) + 0.2 * sin(2 * phase) + 0.12 * sin(3 * phase)) * env)
        }
    }

    private static func synthesizeContourDouble(
        rising: Bool,
        glottalMid: Bool,
        freqScale: Double = 1.0
    ) -> [Double] {
        let sr = 16_000.0
        let dur = 0.85
        let n = Int(dur * sr)
        var phase = 0.0
        return (0..<n).map { i in
            let frac = Double(i) / Double(n)
            let baseF0 =
                rising
                ? (125.0 + 48.0 * sin(frac * Double.pi * 0.82) + 18.0 * frac)
                : (158.0 - 38.0 * frac + 12.0 * sin(frac * Double.pi * 2.0))
            let creakDrop: Double =
                (glottalMid && frac >= 0.42 && frac <= 0.56) ? (0.22 + 0.35 * sin((frac - 0.42) * 90.0)) : 1.0
            let f0 = max(75.0, min(320.0, baseF0 * freqScale))
            phase += 2.0 * Double.pi * f0 / sr
            let env = min(1.0, min(Double(i) / 400.0, Double(n - 1 - i) / 400.0))
            return (0.42 * sin(phase) + 0.22 * sin(2.0 * phase) + 0.12 * sin(3.0 * phase)) * env * creakDrop
        }
    }

    private static func writePcm16Wav(url: URL, pcm: [Double], sampleRate: Int = 16_000) throws {
        var data = Data()
        func appendLE32(_ v: UInt32) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
        }
        func appendLE16(_ v: UInt16) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
        }
        let dataBytes = UInt32(pcm.count * 2)
        data.append(Data("RIFF".utf8))
        appendLE32(36 + dataBytes)
        data.append(Data("WAVE".utf8))
        data.append(Data("fmt ".utf8))
        appendLE32(16)
        appendLE16(1)
        appendLE16(1)
        appendLE32(UInt32(sampleRate))
        appendLE32(UInt32(sampleRate * 2))
        appendLE16(2)
        appendLE16(16)
        data.append(Data("data".utf8))
        appendLE32(dataBytes)
        for sample in pcm {
            let clamped = max(-1.0, min(1.0, sample))
            var s = Int16(clamped * 32_767.0).littleEndian
            withUnsafeBytes(of: &s) { data.append(contentsOf: $0) }
        }
        try data.write(to: url, options: .atomic)
    }
}

/// Renders Vipi's actual production conversation chrome, wallpaper, `MessageBubbleRow` +
/// `ImmersionBubble` bubbles, `ChatFooterModeBar`, `VipiConversationComposerDock`, and root
/// `ViewportVoiceMirrorHost` so gallery captures reflect real shipping UI pixel-for-pixel.
private struct RealVipiChatGalleryView: View {
    private static let peerID = UUID(uuidString: "11111111-2222-3333-4444-555555555555")!
    @State private var footerMode: ConversationFooterMode = .chat
    @State private var draftText = ""
    @State private var composerFocused = false
    @State private var lens = LiveComposerLensController()
    @State private var immersion = ConversationImmersion()
    @State private var speech = SpeechPlayback()
    @State private var voice = InlineVoiceComposer()
    @State private var reading = ChatReadingState()

    var body: some View {
        let mirrorExpanded = ViewportVoiceMirrorController.shared.expandedMirrorHighlight != nil
        ZStack {
            ConversationWallpaperBackdropView(
                mode: .fullMessages,
                motionEnabled: false,
                wallpaperOverride: .plain,
                themeIdOverride: .mambo
            )
            .ignoresSafeArea()

            VStack(spacing: 0) {
                headerChrome
                ScrollView(showsIndicators: false) {
                    VStack(spacing: 10) {
                        realBubbleRow(
                            id: "msg-1",
                            original: "How was the weekend?",
                            translation: "¿Qué tal el fin de semana?",
                            time: "10:14 AM",
                            outgoing: false
                        )
                        realBubbleRow(
                            id: "msg-out-1",
                            original: "Great! We went to the park early.",
                            translation: "¡Genial! Fuimos al parque temprano.",
                            time: "10:15 AM",
                            outgoing: true
                        )
                        realBubbleRow(
                            id: "msg-2",
                            original: "I love that little dog",
                            translation: "Me encanta ese perro pequeño",
                            time: "10:16 AM",
                            outgoing: false
                        )
                        realBubbleRow(
                            id: "msg-3",
                            original: "Let's grab coffee later",
                            translation: "Vamos a tomar un café luego",
                            time: "10:17 AM",
                            outgoing: false
                        )
                    }
                    .padding(.horizontal, 14)
                    .padding(.top, 16)
                    .padding(.bottom, 108)
                }

                let voicePractice = ViewportVoiceMirrorController.shared
                Group {
                    if voicePractice.isBottomBarVisible {
                        VoicePracticeBottomBar(controller: voicePractice, reduceMotion: false)
                    } else {
                        VStack(spacing: 6) {
                            ChatFooterModeBar(
                                mode: $footerMode,
                                plansCount: 0,
                                mediaCount: 0,
                                isHidden: false
                            )
                            VipiConversationComposerDock(
                                voiceActive: false,
                                voice: voice,
                                text: $draftText,
                                placeholder: String(localized: "Message"),
                                focus: $composerFocused,
                                maximumBytes: ConversationHistory.maximumDraftBytes,
                                onRejected: {},
                                controller: lens,
                                immersion: immersion,
                                speech: speech,
                                speechScopeID: Self.peerID.uuidString.lowercased(),
                                enabled: true,
                                accessibilityIdentifier: "gallery-composer"
                            ) {
                                Image(systemName: "camera")
                                    .font(.title2)
                                    .foregroundStyle(VipiDesign.ink)
                                    .frame(width: 46, height: 46)
                            } trailingAction: {
                                ComposerTrailingAction(
                                    showsSend: false,
                                    canSend: false,
                                    voice: voice,
                                    micEnabled: true,
                                    prepareMic: {},
                                    onSend: {}
                                )
                            }
                        }
                        .padding(.top, 6)
                        .background(VipiDesign.canvas)
                    }
                }
                .viewportMirrorComposerHost()
                .viewportMirrorBottomAvoidance()
            }
            .allowsHitTesting(!mirrorExpanded)
            .accessibilityHidden(mirrorExpanded)

            ViewportVoiceMirrorHost()
        }
        .environment(\.vipiThemeId, .mambo)
        .environment(\.vipiConversationWallpaper, .plain)
    }

    private var headerChrome: some View {
        HStack(spacing: 6) {
            HorizonFloatingBackButton {}
            HorizonFloatingIdentityPill {
            } content: {
                ContactAvatar(peer: Self.peerID, name: "Elena", size: 28)
                Text("Elena")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
            }
            Spacer(minLength: 4)
            HorizonFloatingPillCapsule {
                HorizonCompactThreadControlsView(
                    mode: .fullMessages,
                    autoplay: false,
                    toggleMode: {},
                    toggleAutoplay: {},
                    language: .init(
                        source: "en", target: "es", defaultTarget: "es",
                        usesDefault: true, select: { _ in }, useDefault: {})
                )
                Image(systemName: "phone")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
                Image(systemName: "ellipsis")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 28, height: 32)
            }
        }
        .padding(.horizontal, 12)
        .padding(.top, 6)
        .padding(.bottom, 8)
    }

    private func realBubbleRow(
        id: String, original: String, translation: String, time: String, outgoing: Bool
    ) -> some View {
        let presentation = ImmersionPresentation.complete(
            .init(original: original, translation: translation, spans: [])
        )
        let metadata = AnyView(
            HStack(spacing: 4) {
                Text(verbatim: time)
                    .font(.caption2)
                    .foregroundStyle(VipiDesign.messageSecondary(outgoing))
                if outgoing {
                    MessageDeliveryMark(state: "read")
                }
            }
        )
        return MessageBubbleRow(outgoing: outgoing) {
            ImmersionBubble(
                result: presentation,
                speech: speech,
                sourceLanguage: "en",
                targetLanguage: "es",
                messageID: id,
                embedded: true,
                metadata: metadata,
                originalMessage: original,
                meaningText: original,
                reading: reading,
                incremental: false
            )
        }
    }
}
