import CoreGraphics
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class PhotoTextOverlayControllerTests: XCTestCase {
    private func makeTestImage(width: Int = 200, height: Int = 200, splitTopLightBottomDark: Bool = false) -> CGImage {
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: height))
        let uiImage = renderer.image { ctx in
            if splitTopLightBottomDark {
                UIColor(red: 1.0, green: 0.97, blue: 0.88, alpha: 1.0).setFill()
                ctx.fill(CGRect(x: 0, y: 0, width: width, height: height / 2))
                UIColor(red: 0.05, green: 0.04, blue: 0.06, alpha: 1.0).setFill()
                ctx.fill(CGRect(x: 0, y: height / 2, width: width, height: height / 2))
            } else {
                UIColor(red: 0.10, green: 0.10, blue: 0.12, alpha: 1.0).setFill()
                ctx.fill(CGRect(x: 0, y: 0, width: width, height: height))
            }
        }
        return uiImage.cgImage!
    }

    private func makeImmersion(
        status: LocalLanguageAvailability = .installed,
        detectedLanguage: String = "en",
        translations: [String: String] = [:]
    ) -> ConversationImmersion {
        ConversationImmersion(
            modelStatus: { _ in status },
            fullTranslationTimeout: .seconds(5),
            identify: { _ in detectedLanguage },
            nativeTranslation: { text, _ in
                translations[text] ?? text
            })
    }

    private func waitUntil(
        timeout: TimeInterval = 3.0,
        condition: @MainActor () -> Bool
    ) async throws {
        let deadline = ContinuousClock.now.advanced(by: .seconds(timeout))
        while !condition() && ContinuousClock.now < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }
    }

    func testDefaultInactiveStateAndCleanScreenshotInlineOverlayTranslationAndHoldReveal() async throws {
        let image = makeTestImage()
        let immersion = makeImmersion(
            detectedLanguage: "en",
            translations: [
                "Fresh coffee every morning": "Café fresco cada mañana",
                "Open until nine": "Abierto hasta las nueve"
            ])
        let speech = SpeechPlayback()
        defer { speech.close() }

        let lines = [
            OcrLineInput(
                id: "l0", text: "Fresh coffee every morning", confidence: 0.98,
                quad: OcrQuad.fromAxisAligned(x1: 60, y1: 180, x2: 640, y2: 225)),
            OcrLineInput(
                id: "l1", text: "Open until nine", confidence: 0.96,
                quad: OcrQuad.fromAxisAligned(x1: 60, y1: 310, x2: 460, y2: 350))
        ]
        let merged = PhotoTextOverlayLayout.mergeLines(lines)
        let darkStats = PhotoTextOverlayLayout.analyzeBackgroundSamples(Array(repeating: 0xFF14_1418, count: 16))
        let snapshot = PhotoTextOcrSnapshot(
            lines: lines,
            mergedBlocks: merged,
            backgroundStatsByBlockID: Dictionary(uniqueKeysWithValues: merged.map { ($0.id, darkStats) }),
            recognitionLanguages: ["es-ES", "en-US"])

        let ocrCounter = InvocationCounter()
        let controller = PhotoTextOverlayController(
            attachmentID: "photo-inline-1",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in
                ocrCounter.increment()
                return snapshot
            })
        defer { controller.teardown() }

        // Clean photo viewer by default: zero auto-overlay activity on open.
        XCTAssertFalse(controller.isActive)
        XCTAssertTrue(controller.resolvedBlocks.isEmpty)
        XCTAssertFalse(controller.isSheetPresented)
        XCTAssertEqual(ocrCounter.count, 0)

        controller.activate(image: image, viewportImageHeightPx: 900.0)
        try await waitUntil {
            !controller.isRecognizing && !controller.isTranslating && controller.translatedCount == 2
        }

        XCTAssertTrue(controller.isActive)
        XCTAssertEqual(ocrCounter.count, 1)
        XCTAssertEqual(controller.presentationMode, .inlineOverlay)
        XCTAssertFalse(controller.isSheetPresented)
        XCTAssertNil(controller.calmNotice)
        XCTAssertEqual(controller.resolvedBlocks.count, 2)
        XCTAssertEqual(controller.resolvedBlocks[0].translatedText, "Café fresco cada mañana")
        XCTAssertEqual(controller.resolvedBlocks[0].revealText, "Fresh coffee every morning")
        XCTAssertEqual(controller.resolvedBlocks[0].appearance.style, .inPlaceMatchedCard)
        XCTAssertGreaterThanOrEqual(controller.resolvedBlocks[0].appearance.contrastRatio, 4.5)

        // Hold-to-Reveal and tap-to-peek state transitions.
        let firstID = controller.resolvedBlocks[0].id
        controller.setRevealingBlock(firstID, active: true)
        XCTAssertEqual(controller.revealedBlockID, firstID)
        controller.setRevealingBlock(firstID, active: false)
        XCTAssertNil(controller.revealedBlockID)

        controller.setPeekingBlock(firstID)
        XCTAssertEqual(controller.activePeekBlock?.id, firstID)
        controller.deactivate()
        XCTAssertFalse(controller.isActive)
        XCTAssertNil(controller.peekingBlockID)

        // Re-activating reuses cached OCR snapshot without re-running Vision OCR.
        controller.activate(image: image, viewportImageHeightPx: 900.0)
        XCTAssertEqual(ocrCounter.count, 1)
        XCTAssertEqual(controller.resolvedBlocks.count, 2)
    }

    func testDenseMenuOverflowRoutesToTranslatedTextSheet() async throws {
        let image = makeTestImage()
        let immersion = makeImmersion(
            detectedLanguage: "fr",
            translations: [
                "Blanquette de veau à l'ancienne": "Traditionelles Kalbsragout in heller Rahmsauce nach alter Art",
                "Riz pilaf, champignons de Paris": "Pilaf-Reis mit frischen Pariser Champignons"
            ])
        let speech = SpeechPlayback()
        defer { speech.close() }

        let lines = [
            OcrLineInput(
                id: "d2", text: "Blanquette de veau à l'ancienne", confidence: 0.99,
                quad: OcrQuad.fromAxisAligned(x1: 64, y1: 533, x2: 388, y2: 551)),
            OcrLineInput(
                id: "p2", text: "23 €", confidence: 0.99,
                quad: OcrQuad.fromAxisAligned(x1: 430, y1: 533, x2: 473, y2: 547)),
            OcrLineInput(
                id: "s2", text: "Riz pilaf, champignons de Paris", confidence: 0.99,
                quad: OcrQuad.fromAxisAligned(x1: 64, y1: 554, x2: 297, y2: 568))
        ]
        let merged = PhotoTextOverlayLayout.mergeLines(lines)
        let lightStats = PhotoTextOverlayLayout.analyzeBackgroundSamples(Array(repeating: 0xFFFF_FBF2, count: 16))
        let snapshot = PhotoTextOcrSnapshot(
            lines: lines,
            mergedBlocks: merged,
            backgroundStatsByBlockID: Dictionary(uniqueKeysWithValues: merged.map { ($0.id, lightStats) }),
            recognitionLanguages: ["de-DE", "fr-FR", "en-US"])

        let controller = PhotoTextOverlayController(
            attachmentID: "photo-menu-1",
            immersion: immersion,
            speech: speech,
            knownLanguage: "fr",
            targetLanguage: "de",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in snapshot })
        defer { controller.teardown() }

        controller.activate(image: image, viewportImageHeightPx: 1440.0)
        try await waitUntil { !controller.isRecognizing && !controller.isTranslating && controller.isSheetPresented }

        XCTAssertEqual(controller.presentationMode, .sheet)
        XCTAssertTrue(controller.isSheetPresented)
        XCTAssertTrue(controller.resolvedBlocks.contains { $0.expansionFit.status == .overflowCollision })
    }

    func testBusyMemeRoutesToPeekCaptionWithoutOpaquePatches() async throws {
        let image = makeTestImage(splitTopLightBottomDark: true)
        let immersion = makeImmersion(
            detectedLanguage: "en",
            translations: [
                "WHEN THE ESPRESSO HITS": "CUANDO PEGA EL ESPRESSO",
                "AT SEVEN IN THE MORNING": "A LAS SIETE DE LA MAÑANA"
            ])
        let speech = SpeechPlayback()
        defer { speech.close() }

        let lines = [
            OcrLineInput(
                id: "top", text: "WHEN THE ESPRESSO HITS", confidence: 0.98,
                quad: OcrQuad.fromAxisAligned(x1: 100, y1: 50, x2: 900, y2: 140)),
            OcrLineInput(
                id: "bot", text: "AT SEVEN IN THE MORNING", confidence: 0.98,
                quad: OcrQuad.fromAxisAligned(x1: 80, y1: 840, x2: 920, y2: 930))
        ]
        let merged = PhotoTextOverlayLayout.mergeLines(lines)
        let busySamples = (0..<24).map { $0 < 12 ? UInt32(0xFFFF_F8E1) : UInt32(0xFF0C_0A0E) }
        let busyStats = PhotoTextOverlayLayout.analyzeBackgroundSamples(busySamples)
        let snapshot = PhotoTextOcrSnapshot(
            lines: lines,
            mergedBlocks: merged,
            backgroundStatsByBlockID: Dictionary(uniqueKeysWithValues: merged.map { ($0.id, busyStats) }),
            recognitionLanguages: ["es-ES", "en-US"])

        let controller = PhotoTextOverlayController(
            attachmentID: "photo-meme-1",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in snapshot })
        defer { controller.teardown() }

        controller.activate(image: image, viewportImageHeightPx: 1080.0)
        try await waitUntil {
            !controller.isRecognizing && !controller.isTranslating && controller.translatedCount == 2
        }

        XCTAssertEqual(controller.sceneMode, .memeOrCaptionedPhoto)
        XCTAssertEqual(controller.presentationMode, .peekCaption)
        XCTAssertFalse(controller.isSheetPresented)
        XCTAssertTrue(controller.resolvedBlocks.allSatisfy { $0.appearance.style == .minimalOutlineOrPeek })
    }

    func testHardFailScriptGateShowsCalmNoticeWithoutFalsePromises() async throws {
        let image = makeTestImage()
        let immersion = makeImmersion()
        let speech = SpeechPlayback()
        defer { speech.close() }

        // Both languages unsupported (hi + ta): zero Vision OCR runs, calm notice immediately shown.
        let counter = InvocationCounter()
        let unsupportedController = PhotoTextOverlayController(
            attachmentID: "photo-hi-ta",
            immersion: immersion,
            speech: speech,
            knownLanguage: "hi",
            targetLanguage: "ta",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in
                counter.increment()
                return .empty
            })
        defer { unsupportedController.teardown() }

        XCTAssertFalse(unsupportedController.scriptSupport.canRunOcr)
        unsupportedController.activate(image: image, viewportImageHeightPx: 900.0)
        XCTAssertEqual(counter.count, 0)
        XCTAssertNotNil(unsupportedController.calmNotice)
        XCTAssertFalse(unsupportedController.isRecognizing)

        // Mixed pair (en + hi): honestly notes Hindi isn't supported while still scoping OCR to en-US.
        let partialController = PhotoTextOverlayController(
            attachmentID: "photo-en-hi",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "hi",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in .empty })
        defer { partialController.teardown() }

        XCTAssertEqual(partialController.scriptSupport.status, .partial(unsupportedLanguages: ["hi"]))
        XCTAssertEqual(partialController.scriptSupport.recognitionLanguages, ["en-US"])
        partialController.activate(image: image, viewportImageHeightPx: 900.0)
        XCTAssertNotNil(partialController.calmNotice)
    }

    func testCoexistenceSuppressesGenericContainerPinsAndNudgesConcretePins() async throws {
        let image = makeTestImage()
        let immersion = makeImmersion(detectedLanguage: "fr")
        let speech = SpeechPlayback()
        defer { speech.close() }

        let lines = [
            OcrLineInput(
                id: "t0", text: "CAFÉ EN GRAINS", confidence: 0.99,
                quad: OcrQuad.fromAxisAligned(x1: 420, y1: 160, x2: 580, y2: 195)),
            OcrLineInput(
                id: "t1", text: "MENU DU JOUR", confidence: 0.99,
                quad: OcrQuad.fromAxisAligned(x1: 620, y1: 720, x2: 840, y2: 760))
        ]
        let merged = PhotoTextOverlayLayout.mergeLines(lines)
        let snapshot = PhotoTextOcrSnapshot(
            lines: lines,
            mergedBlocks: merged,
            backgroundStatsByBlockID: [:],
            recognitionLanguages: ["fr-FR", "en-US"])

        let controller = PhotoTextOverlayController(
            attachmentID: "photo-mixed-1",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "fr",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in snapshot })
        defer { controller.teardown() }

        let objectTags = [
            PhotoVisionTag(
                id: "doc", kind: .object, label: "document", score: 80,
                bbox: PhotoVisionBox(x1: 580, y1: 680, x2: 880, y2: 820)),
            PhotoVisionTag(
                id: "str", kind: .object, label: "structure", score: 85,
                bbox: PhotoVisionBox(x1: 380, y1: 120, x2: 640, y2: 260)),
            PhotoVisionTag(
                id: "book", kind: .object, label: "book", score: 77,
                bbox: PhotoVisionBox(x1: 600, y1: 700, x2: 860, y2: 800)),
            PhotoVisionTag(
                id: "sign", kind: .object, label: "sign", score: 78,
                bbox: PhotoVisionBox(x1: 400, y1: 140, x2: 600, y2: 210)),
            PhotoVisionTag(
                id: "paper", kind: .object, label: "paper", score: 75,
                bbox: PhotoVisionBox(x1: 600, y1: 700, x2: 860, y2: 800)),
            PhotoVisionTag(
                id: "poster", kind: .object, label: "poster", score: 74,
                bbox: PhotoVisionBox(x1: 400, y1: 140, x2: 600, y2: 210)),
            PhotoVisionTag(
                id: "menu", kind: .object, label: "menu", score: 76,
                bbox: PhotoVisionBox(x1: 600, y1: 700, x2: 860, y2: 800)),
            PhotoVisionTag(
                id: "coffee", kind: .object, label: "coffee", score: 95,
                bbox: PhotoVisionBox(x1: 120, y1: 460, x2: 340, y2: 700))
        ]

        controller.activate(image: image, viewportImageHeightPx: 720.0, objectTags: objectTags)
        try await waitUntil {
            !controller.isRecognizing && !controller.isTranslating && !controller.resolvedBlocks.isEmpty
        }

        let plan = controller.coexistencePlan(
            objectTags: objectTags,
            imageSize: PhotoVisionSize(width: 960, height: 720),
            containerSize: PhotoVisionSize(width: 400, height: 800),
            transform: .identity,
            safeBounds: PhotoVisionRect(x: 16, y: 80, width: 368, height: 640))

        XCTAssertEqual(plan.sceneMode, .mixedPhoto)
        XCTAssertEqual(plan.suppressedObjectIds, ["doc", "str", "book", "sign", "paper", "poster", "menu"])
        XCTAssertEqual(plan.keptObjects.map(\.id), ["coffee"])
        XCTAssertEqual(plan.resolvedPins.map(\.id), ["coffee"])
    }

    func testCGImageBackdropSamplingOrientationAndVisionFlip() {
        // Vision bottom-left (0.2, 0.8) flips cleanly to UIKit top-left (200, 200).
        let norm = LocalPhotoVision.visionToTopLeftNorm(CGPoint(x: 0.2, y: 0.8))
        XCTAssertEqual(norm.x, 200.0, accuracy: 0.01)
        XCTAssertEqual(norm.y, 200.0, accuracy: 0.01)

        // Two-tone image: top half light cream, bottom half near-black.
        let splitImage = makeTestImage(width: 200, height: 200, splitTopLightBottomDark: true)
        let topBlock = MergedOcrBlock(
            id: "top", text: "Top", role: .content, lineCount: 1, confidence: 1.0,
            quad: OcrQuad.fromAxisAligned(x1: 150, y1: 100, x2: 850, y2: 250),
            bounds: PhotoVisionBox(x1: 150, y1: 100, x2: 850, y2: 250),
            averageLineHeightNorm: 150)
        let bottomBlock = MergedOcrBlock(
            id: "bottom", text: "Bottom", role: .content, lineCount: 1, confidence: 1.0,
            quad: OcrQuad.fromAxisAligned(x1: 150, y1: 720, x2: 850, y2: 880),
            bounds: PhotoVisionBox(x1: 150, y1: 720, x2: 850, y2: 880),
            averageLineHeightNorm: 160)
        let straddleBlock = MergedOcrBlock(
            id: "straddle", text: "Split", role: .content, lineCount: 1, confidence: 1.0,
            quad: OcrQuad.fromAxisAligned(x1: 150, y1: 350, x2: 850, y2: 650),
            bounds: PhotoVisionBox(x1: 150, y1: 350, x2: 850, y2: 650),
            averageLineHeightNorm: 300)

        let stats = LocalPhotoVision.sampleBorderBackgroundStats(
            in: splitImage, blocks: [topBlock, bottomBlock, straddleBlock])
        XCTAssertGreaterThan(stats["top"]?.medianLuminance ?? 0, 0.85)
        XCTAssertFalse(stats["top"]?.isHeterogeneous ?? true)
        XCTAssertLessThan(stats["bottom"]?.medianLuminance ?? 1, 0.05)
        XCTAssertFalse(stats["bottom"]?.isHeterogeneous ?? true)
        XCTAssertTrue(stats["straddle"]?.isHeterogeneous ?? false)
    }

    func testOfflinePackNotInstalledShowsCalmNoticeAndPreservesReadableText() async throws {
        let image = makeTestImage()
        let immersion = makeImmersion(status: .downloadable, detectedLanguage: "en")
        let speech = SpeechPlayback()
        defer { speech.close() }

        let lines = [
            OcrLineInput(
                id: "l0", text: "Station exit", confidence: 0.95,
                quad: OcrQuad.fromAxisAligned(x1: 120, y1: 200, x2: 520, y2: 260))
        ]
        let merged = PhotoTextOverlayLayout.mergeLines(lines)
        let snapshot = PhotoTextOcrSnapshot(
            lines: lines,
            mergedBlocks: merged,
            backgroundStatsByBlockID: [:],
            recognitionLanguages: ["es-ES", "en-US"])

        let controller = PhotoTextOverlayController(
            attachmentID: "photo-offline-missing",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in snapshot })
        defer { controller.teardown() }

        controller.activate(image: image, viewportImageHeightPx: 900.0)
        try await waitUntil { !controller.isRecognizing && !controller.isTranslating && controller.calmNotice != nil }

        XCTAssertNotNil(controller.calmNotice)
        XCTAssertEqual(controller.resolvedBlocks.count, 1)
        XCTAssertEqual(controller.resolvedBlocks[0].translatedText, "Station exit")
    }

    func testOverlayViewsAndTranslatedSheetRenderInHostingController() async throws {
        let image = makeTestImage()
        let immersion = makeImmersion(detectedLanguage: "en", translations: ["Hello": "Hola"])
        let speech = SpeechPlayback()
        defer { speech.close() }

        let lines = [
            OcrLineInput(
                id: "l0", text: "Hello", confidence: 0.99,
                quad: OcrQuad.fromAxisAligned(x1: 120, y1: 200, x2: 460, y2: 270))
        ]
        let merged = PhotoTextOverlayLayout.mergeLines(lines)
        let snapshot = PhotoTextOcrSnapshot(
            lines: lines,
            mergedBlocks: merged,
            backgroundStatsByBlockID: [:],
            recognitionLanguages: ["es-ES", "en-US"])

        let controller = PhotoTextOverlayController(
            attachmentID: "photo-render-1",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es",
            supportedVisionLanguagesProvider: { PhotoTextOverlayLayout.defaultAppleVisionRev3Languages },
            ocrRunner: { _, _, _, _ in snapshot })
        defer { controller.teardown() }

        controller.activate(image: image, viewportImageHeightPx: 600.0)
        try await waitUntil {
            !controller.isRecognizing && !controller.isTranslating && controller.translatedCount == 1
        }

        let visionModel = PhotoVisionOverlayModel(
            attachmentID: "photo-render-1",
            immersion: immersion,
            speech: speech,
            knownLanguage: "en",
            targetLanguage: "es")
        defer { visionModel.teardown() }

        let viewport = PhotoViewportState(containerSize: CGSize(width: 390, height: 600))
        let host = UIHostingController(
            rootView: VStack(spacing: 12) {
                PhotoTextReadToggleButton(
                    isActive: true,
                    isLoading: false,
                    blockCount: 1,
                    canRunOcr: true,
                    onToggle: {})
                ZStack {
                    PhotoVisionOverlay(
                        image: image,
                        viewport: viewport,
                        model: visionModel,
                        labelsVisible: true,
                        textController: controller)
                    PhotoTextOverlayView(image: image, viewport: viewport, controller: controller)
                }
                .frame(width: 390, height: 320)
                PhotoTextTranslatedSheet(controller: controller)
                    .frame(width: 390, height: 320)
            })
        let fitted = host.sizeThatFits(in: CGSize(width: 390, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertGreaterThanOrEqual(fitted.width, 390)
        XCTAssertGreaterThanOrEqual(fitted.height, 640)
        XCTAssertEqual(controller.translatedCount, 1)
        XCTAssertEqual(controller.resolvedBlocks.first?.translatedText, "Hola")
    }
}

private final class InvocationCounter: @unchecked Sendable {
    private let lock = NSLock()
    private var value = 0

    var count: Int {
        lock.lock()
        defer { lock.unlock() }
        return value
    }

    func increment() {
        lock.lock()
        value += 1
        lock.unlock()
    }
}
