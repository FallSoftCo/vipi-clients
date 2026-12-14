import Foundation
import VipiCore
import XCTest

final class PhotoTextOverlayLayoutTests: XCTestCase {
    func testTweetScreenshotMergesParagraphsAndFiltersChromeMetadata() {
        let lines = [
            OcrLineInput(
                id: "l0", text: "14:32", confidence: 1.0, quad: OcrQuad.fromAxisAligned(x1: 49, y1: 25, x2: 124, y2: 38)
            ),
            OcrLineInput(
                id: "l1", text: "5G 84%", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 863, y1: 23, x2: 961, y2: 38)),
            OcrLineInput(
                id: "l2", text: "Post", confidence: 1.0, quad: OcrQuad.fromAxisAligned(x1: 132, y1: 70, x2: 222, y2: 89)
            ),
            OcrLineInput(
                id: "l3", text: "LF", confidence: 0.30, quad: OcrQuad.fromAxisAligned(x1: 75, y1: 141, x2: 119, y2: 158)
            ),
            OcrLineInput(
                id: "l4", text: "Lucía Fernández", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 168, y1: 128, x2: 426, y2: 145)),
            OcrLineInput(
                id: "l5", text: "@lucia_madrid • 2h", confidence: 0.50,
                quad: OcrQuad.fromAxisAligned(x1: 168, y1: 153, x2: 401, y2: 169)),
            OcrLineInput(
                id: "p1_1", text: "Acabo de probar la nueva cafetería cerca", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 49, y1: 206, x2: 757, y2: 228)),
            OcrLineInput(
                id: "p1_2", text: "del Parque del Retiro. El espresso estaba", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 52, y1: 237, x2: 755, y2: 259)),
            OcrLineInput(
                id: "p1_3", text: "increíble, aunque tuvimos que esperar", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 47, y1: 267, x2: 721, y2: 289)),
            OcrLineInput(
                id: "p1_4", text: "veinte minutos en la fila.", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 49, y1: 296, x2: 478, y2: 317)),
            OcrLineInput(
                id: "p2_1", text: "Si vais mañana por la tarde, pedid el", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 49, y1: 340, x2: 685, y2: 364)),
            OcrLineInput(
                id: "p2_2", text: "bizcocho de almendra recién hecho.", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 52, y1: 371, x2: 682, y2: 392)),
            OcrLineInput(
                id: "q1_1", text: "¿Vale la pena ir el domingo por la mañana", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 78, y1: 478, x2: 700, y2: 499)),
            OcrLineInput(
                id: "q1_2", text: "o está demasiado lleno?", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 80, y1: 504, x2: 437, y2: 520)),
            OcrLineInput(
                id: "m1", text: "2:18 PM • Dec 12 • 4,820 Views", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 49, y1: 583, x2: 416, y2: 601)),
            OcrLineInput(
                id: "m2", text: "14 Replies 38 Reposts 418 Likes", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 57, y1: 625, x2: 470, y2: 642)),
            OcrLineInput(
                id: "comp", text: "Post your reply", confidence: 0.50,
                quad: OcrQuad.fromAxisAligned(x1: 88, y1: 953, x2: 284, y2: 969))
        ]

        let blocks = PhotoTextOverlayLayout.mergeLines(lines)
        let content = blocks.filter { $0.role == .content }
        XCTAssertEqual(content.count, 4)
        XCTAssertEqual(content[0].text, "Lucía Fernández")
        XCTAssertEqual(content[1].lineCount, 4)
        XCTAssertEqual(content[2].lineCount, 2)
        XCTAssertEqual(content[3].lineCount, 2)

        let fits = PhotoTextOverlayLayout.solveTextExpansionLayout(
            blocks: blocks,
            expansionRatios: [:],
            viewportImageHeightPx: 1440.0)
        XCTAssertEqual(
            PhotoTextOverlayLayout.routePresentationMode(blocks: blocks, fits: fits),
            .inlineOverlay)
    }

    func testDenseMenu40PctExpansionDetectsCollisionAndRoutesToSheet() {
        let menuLines = [
            OcrLineInput(
                id: "l_d2", text: "Blanquette de veau à l'ancienne", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 64, y1: 533, x2: 388, y2: 551)),
            OcrLineInput(
                id: "l_p2", text: "23 €", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 430, y1: 533, x2: 473, y2: 547)),
            OcrLineInput(
                id: "l_s2", text: "Riz pilaf, champignons de Paris", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 64, y1: 554, x2: 297, y2: 568))
        ]
        let blocks = PhotoTextOverlayLayout.mergeLines(menuLines)
        XCTAssertEqual(blocks.count, 3)

        let target = blocks.first { $0.text.hasPrefix("Blanquette") }!
        let fits = PhotoTextOverlayLayout.solveTextExpansionLayout(
            blocks: blocks,
            expansionRatios: [target.id: 1.45],
            viewportImageHeightPx: 1440.0)
        let res = fits.first { $0.blockId == target.id }!
        XCTAssertEqual(res.status, .overflowCollision)
        XCTAssertEqual(
            PhotoTextOverlayLayout.routePresentationMode(blocks: blocks, fits: fits),
            .sheet)
    }

    func testTiltedStreetSignQuadAvoidsFalseOverlapAndCoexistenceClearsText() {
        let q0 = OcrQuad(
            topLeft: NormPoint(x: 166, y: 250), topRight: NormPoint(x: 535, y: 196),
            bottomRight: NormPoint(x: 541, y: 260), bottomLeft: NormPoint(x: 172, y: 318))
        let q1 = OcrQuad(
            topLeft: NormPoint(x: 168, y: 350), topRight: NormPoint(x: 540, y: 295),
            bottomRight: NormPoint(x: 545, y: 340), bottomLeft: NormPoint(x: 173, y: 395))
        XCTAssertGreaterThan(q0.axisAlignedBounds.y2, q1.axisAlignedBounds.y1)
        XCTAssertGreaterThan(q0.perpendicularGap(to: q1), 25.0)

        let vpQuad = PhotoTextOverlayLayout.viewportQuad(
            for: q0,
            imageSize: PhotoVisionSize(width: 1000, height: 1000),
            containerSize: PhotoVisionSize(width: 400, height: 400),
            transform: .identity)
        XCTAssertEqual(vpQuad.angleRadians * 180.0 / Double.pi, q0.tiltAngleDegrees, accuracy: 0.05)

        let memeSamples = (0..<40).map { $0 < 20 ? UInt32(0xFFFF_F8E1) : UInt32(0xFF0C_0A0E) }
        let memeStats = PhotoTextOverlayLayout.analyzeBackgroundSamples(memeSamples)
        XCTAssertTrue(memeStats.isHeterogeneous)
        XCTAssertEqual(
            PhotoTextOverlayLayout.chooseOverlayStyle(stats: memeStats, isMemeCaption: true).style,
            .minimalOutlineOrPeek)

        let mixedText = [
            OcrLineInput(
                id: "t0", text: "CAFÉ EN GRAINS", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 421, y1: 164, x2: 560, y2: 189)),
            OcrLineInput(
                id: "t1", text: "LE PETIT PRINCE", confidence: 1.0,
                quad: OcrQuad.fromAxisAligned(x1: 652, y1: 736, x2: 827, y2: 761))
        ]
        let blocks = PhotoTextOverlayLayout.mergeLines(mixedText)
        let objects = [
            PhotoVisionTag(
                id: "obj-0", kind: .object, label: "structure", score: 91,
                bbox: PhotoVisionBox(x1: 310, y1: 64, x2: 673, y2: 647)),
            PhotoVisionTag(
                id: "obj-1", kind: .object, label: "coffee", score: 94,
                bbox: PhotoVisionBox(x1: 154, y1: 472, x2: 365, y2: 714)),
            PhotoVisionTag(
                id: "obj-2", kind: .object, label: "document", score: 76,
                bbox: PhotoVisionBox(x1: 533, y1: 594, x2: 917, y2: 922)),
            PhotoVisionTag(
                id: "obj-3", kind: .object, label: "paper", score: 72,
                bbox: PhotoVisionBox(x1: 610, y1: 700, x2: 880, y2: 810)),
            PhotoVisionTag(
                id: "obj-4", kind: .object, label: "menu", score: 70,
                bbox: PhotoVisionBox(x1: 390, y1: 140, x2: 600, y2: 220))
        ]
        let plan = PhotoTextOverlayLayout.resolveCoexistence(
            blocks: blocks,
            objectTags: objects,
            imageSize: PhotoVisionSize(width: 960, height: 720),
            containerSize: PhotoVisionSize(width: 400, height: 800),
            transform: .identity,
            safeBounds: PhotoVisionRect(x: 16, y: 80, width: 368, height: 640))
        XCTAssertEqual(plan.sceneMode, .mixedPhoto)
        XCTAssertEqual(plan.suppressedObjectIds, ["obj-0", "obj-2", "obj-3", "obj-4"])
        XCTAssertEqual(plan.keptObjects.map(\.label), ["coffee"])
    }

    func testBusyMemeRoutesToPeekCaptionAndWcagContrastHoldsAcrossMidtones() {
        let memeLines = [
            OcrLineInput(
                id: "top", text: "WHEN THE ESPRESSO HITS", confidence: 0.98,
                quad: OcrQuad.fromAxisAligned(x1: 100, y1: 60, x2: 900, y2: 140)),
            OcrLineInput(
                id: "bot", text: "AT SEVEN IN THE MORNING", confidence: 0.97,
                quad: OcrQuad.fromAxisAligned(x1: 80, y1: 830, x2: 920, y2: 910))
        ]
        let blocks = PhotoTextOverlayLayout.mergeLines(memeLines)
        let fits = PhotoTextOverlayLayout.solveTextExpansionLayout(
            blocks: blocks, expansionRatios: [:], viewportImageHeightPx: 1080.0)
        XCTAssertEqual(
            PhotoTextOverlayLayout.routePresentationMode(blocks: blocks, fits: fits),
            .peekCaption)

        // Verify WCAG AA (>= 4.5:1) ink contrast holds even on tricky mid-tone grays.
        for rgb: UInt32 in [0xFF00_0000, 0xFFFF_FFFF, 0xFF76_7676, 0xFF80_8080, 0xFF7A_6A72, 0xFF28_5088] {
            let stats = PhotoTextOverlayLayout.analyzeBackgroundSamples(Array(repeating: rgb, count: 16))
            let appearance = PhotoTextOverlayLayout.chooseOverlayStyle(stats: stats, isMemeCaption: false)
            XCTAssertGreaterThanOrEqual(
                appearance.contrastRatio,
                4.5,
                "Expected WCAG AA contrast for backdrop \(String(rgb, radix: 16))")
        }
    }

    func testAppleVisionRev3ScriptGateAndScopedRecognitionLanguages() {
        for code in ["bn", "el", "gu", "hi", "ka", "kn", "mr", "ta", "te", "he"] {
            XCTAssertFalse(PhotoTextOverlayLayout.isAppleVisionSupportedLanguage(code))
        }

        // Standard supported pair scopes tightly without 5-script auto-detect bloat.
        let esEn = PhotoTextOverlayLayout.assessScriptSupport(practiceLanguage: "es", nativeLanguage: "en")
        XCTAssertEqual(esEn.status, .supported)
        XCTAssertTrue(esEn.isFullySupported)
        XCTAssertEqual(esEn.recognitionLanguages, ["es-ES", "en-US"])

        // Chinese maps both scripts + en-US.
        let zhEn = PhotoTextOverlayLayout.assessScriptSupport(practiceLanguage: "zh", nativeLanguage: "en")
        XCTAssertEqual(zhEn.status, .supported)
        XCTAssertEqual(zhEn.recognitionLanguages, ["zh-Hans", "zh-Hant", "en-US"])

        // Cyrillic / Perso-Arabic fallback maps cleanly to ru-RU / ar-SA.
        let bgEn = PhotoTextOverlayLayout.assessScriptSupport(practiceLanguage: "bg", nativeLanguage: "en")
        XCTAssertEqual(bgEn.recognitionLanguages, ["ru-RU", "en-US"])
        let faEn = PhotoTextOverlayLayout.assessScriptSupport(practiceLanguage: "fa", nativeLanguage: "en")
        XCTAssertEqual(faEn.recognitionLanguages, ["ar-SA", "en-US"])

        // Mixed pair with one hard-fail script reports partial honesty and scopes to supported side.
        let hiEn = PhotoTextOverlayLayout.assessScriptSupport(practiceLanguage: "hi", nativeLanguage: "en")
        XCTAssertEqual(hiEn.status, .partial(unsupportedLanguages: ["hi"]))
        XCTAssertTrue(hiEn.canRunOcr)
        XCTAssertFalse(hiEn.isFullySupported)
        XCTAssertEqual(hiEn.recognitionLanguages, ["en-US"])

        // Pair where both languages are hard-fail scripts is fully gated (zero wasted OCR).
        let hiTa = PhotoTextOverlayLayout.assessScriptSupport(practiceLanguage: "hi", nativeLanguage: "ta")
        XCTAssertEqual(hiTa.status, .unsupported(unsupportedLanguages: ["hi", "ta"]))
        XCTAssertFalse(hiTa.canRunOcr)
        XCTAssertTrue(hiTa.recognitionLanguages.isEmpty)
    }
}
