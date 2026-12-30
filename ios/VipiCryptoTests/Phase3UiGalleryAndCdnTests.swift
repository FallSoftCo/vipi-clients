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
        let outDir = docs.appendingPathComponent("phase3-ui-gallery", isDirectory: true)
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

        // 1. Global Triple-Tap Listening Overlay (Light)
        ViewportVoiceMirrorController.shared.applyPreviewState(
            phase: .listening, liveRms: 0.085, activeHighlight: nil)
        try await renderToPng(
            GalleryChatContainerView(),
            style: .light,
            output: outDir.appendingPathComponent("ios_01_viewport_listening_light.png")
        )

        // 2. Global Triple-Tap In-Place Amber Polish Highlight (Light)
        ViewportVoiceMirrorController.shared.applyPreviewState(
            phase: .idle, liveRms: 0, activeHighlight: polishSpanishHighlight)
        try await renderToPng(
            GalleryChatContainerView(),
            style: .light,
            output: outDir.appendingPathComponent("ios_02_viewport_polish_light.png")
        )

        // 3. Paper-and-Ink Living Sound Mirror — Clear Spanish Take (Light)
        ViewportVoiceMirrorController.shared.applyPreviewState()
        try await renderToPng(
            GalleryMirrorSheetBackdrop {
                ProsodyMirrorPracticeSheet(
                    phraseText: "¿Qué tal el fin de semana?",
                    targetLanguage: "es",
                    loadReferenceAudio: { refSpanishURL },
                    onPracticed: { _ in },
                    initialCoachFeedback: clearSpanishFeedback,
                    initialLearnerProsody: spanishLearner
                )
            },
            style: .light,
            output: outDir.appendingPathComponent("ios_03_mirror_clear_light.png"),
            settleMs: 550
        )

        // 4. Paper-and-Ink Living Sound Mirror — Vietnamese Glottal Polish (Light)
        try await renderToPng(
            GalleryMirrorSheetBackdrop {
                ProsodyMirrorPracticeSheet(
                    phraseText: "con mã đẹp quá",
                    targetLanguage: "vi",
                    loadReferenceAudio: { refVietURL },
                    onPracticed: { _ in },
                    initialCoachFeedback: vietGlottalFeedback,
                    initialLearnerProsody: vietLearner
                )
            },
            style: .light,
            output: outDir.appendingPathComponent("ios_04_mirror_glottal_polish_light.png"),
            settleMs: 550
        )

        // 5. Paper-and-Ink Living Sound Mirror — Vietnamese Glottal Polish (Dark)
        try await renderToPng(
            GalleryMirrorSheetBackdrop {
                ProsodyMirrorPracticeSheet(
                    phraseText: "con mã đẹp quá",
                    targetLanguage: "vi",
                    loadReferenceAudio: { refVietURL },
                    onPracticed: { _ in },
                    initialCoachFeedback: vietGlottalFeedback,
                    initialLearnerProsody: vietLearner
                )
            },
            style: .dark,
            output: outDir.appendingPathComponent("ios_05_mirror_glottal_polish_dark.png"),
            settleMs: 550
        )

        // 6. Global Triple-Tap In-Place Sage Clear Highlight (Dark)
        ViewportVoiceMirrorController.shared.applyPreviewState(
            phase: .idle, liveRms: 0, activeHighlight: clearSpanishHighlight)
        try await renderToPng(
            GalleryChatContainerView(),
            style: .dark,
            output: outDir.appendingPathComponent("ios_06_viewport_clear_dark.png")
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
        host.view.backgroundColor = VipiPalette.uiColor(.canvas)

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

private struct GalleryChatContainerView: View {
    private let controller = ViewportVoiceMirrorController.shared

    var body: some View {
        ZStack {
            VipiDesign.canvas.ignoresSafeArea()
            VStack(alignment: .leading, spacing: 12) {
                HStack(spacing: 10) {
                    Circle()
                        .fill(VipiDesign.accent.opacity(0.18))
                        .frame(width: 34, height: 34)
                        .overlay(Text("S").font(.subheadline.weight(.semibold)).foregroundStyle(VipiDesign.accent))
                    VStack(alignment: .leading, spacing: 1) {
                        Text("Sofía").font(.headline).foregroundStyle(VipiDesign.ink)
                        Text("Spanish · Deep immersion").font(.caption).foregroundStyle(VipiDesign.secondary)
                    }
                    Spacer()
                }
                .padding(.top, 54)
                .padding(.bottom, 6)

                galleryBubble(
                    id: "msg-1", text: "¿Qué tal el fin de semana?", time: "10:14 AM", outgoing: false,
                    highlight: controller.activeHighlight?.candidateID == "msg-1" ? controller.activeHighlight : nil
                )
                galleryBubble(
                    id: "msg-out-1", text: "¡Genial! Fuimos al parque temprano.", time: "10:15 AM",
                    outgoing: true, highlight: nil
                )
                galleryBubble(
                    id: "msg-2", text: "Me encanta ese perro pequeño", time: "10:16 AM", outgoing: false,
                    highlight: controller.activeHighlight?.candidateID == "msg-2" ? controller.activeHighlight : nil
                )
                galleryBubble(
                    id: "msg-3", text: "Vamos a tomar un café luego", time: "10:17 AM", outgoing: false,
                    highlight: nil
                )
                Spacer()
            }
            .padding(.horizontal, 16)

            ViewportVoiceMirrorHost()
        }
    }

    @ViewBuilder
    private func galleryBubble(
        id: String, text: String, time: String, outgoing: Bool, highlight: ViewportActiveHighlight?
    ) -> some View {
        let isPolish = highlight?.feedback.tone == .polishOne
        let accent: Color =
            isPolish ? Color(red: 0.85, green: 0.54, blue: 0.17) : Color(red: 0.30, green: 0.60, blue: 0.42)
        let bg: Color = {
            if highlight != nil { return accent.opacity(0.14) }
            return outgoing ? VipiPalette.color(.outgoing) : VipiPalette.color(.incoming)
        }()
        let fg: Color = (outgoing && highlight == nil) ? VipiPalette.color(.outgoingInk) : VipiDesign.ink
        let sec: Color = (outgoing && highlight == nil) ? VipiPalette.color(.outgoingSecondary) : VipiDesign.secondary
        HStack {
            if outgoing { Spacer(minLength: 48) }
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: text).font(.body).foregroundStyle(fg)
                Text(verbatim: time).font(.caption2).foregroundStyle(sec)
            }
            .padding(.horizontal, 15)
            .padding(.vertical, 11)
            .background(bg, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .strokeBorder(highlight != nil ? accent : .clear, lineWidth: 1.5)
            )
            if !outgoing { Spacer(minLength: 48) }
        }
    }
}

private struct GalleryMirrorSheetBackdrop<Sheet: View>: View {
    @ViewBuilder let sheet: () -> Sheet

    var body: some View {
        ZStack(alignment: .bottom) {
            GalleryChatContainerView()
            Color.black.opacity(0.28).ignoresSafeArea()
            sheet()
                .frame(maxWidth: .infinity)
                .frame(height: 510)
                .clipShape(UnevenRoundedRectangle(topLeadingRadius: 28, topTrailingRadius: 28))
                .shadow(color: .black.opacity(0.22), radius: 24, y: -4)
        }
    }
}
