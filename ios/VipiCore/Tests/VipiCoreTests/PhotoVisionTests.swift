import Foundation
import VipiCore
import XCTest

final class PhotoVisionTests: XCTestCase {
    // MARK: - Model & JSON Round-Trip

    func testMetadataJSONRoundTripAndCoordinateClamping() throws {
        let clampedBox = PhotoVisionBox(x1: -20, y1: 1000, x2: 1200, y2: 1000)
        XCTAssertEqual(clampedBox.x1, 0)
        XCTAssertEqual(clampedBox.x2, 1000)
        XCTAssertEqual(clampedBox.y1, 999)
        XCTAssertEqual(clampedBox.y2, 1000)
        XCTAssertGreaterThan(clampedBox.x2, clampedBox.x1)
        XCTAssertGreaterThan(clampedBox.y2, clampedBox.y1)

        let clampedAnchor = PhotoVisionAnchor(x: -5, y: 1500)
        XCTAssertEqual(clampedAnchor, PhotoVisionAnchor(x: 0, y: 1000))

        let tag = PhotoVisionTag(
            id: "obj-1",
            kind: .object,
            label: "croissant",
            score: 140,
            bbox: PhotoVisionBox(x1: 120, y1: 200, x2: 420, y2: 500),
            pack: "food")
        XCTAssertEqual(tag.score, 100)
        XCTAssertEqual(tag.anchor, PhotoVisionAnchor(x: 270, y: 350))

        let ocrTag = PhotoVisionTag(
            id: "txt-1",
            kind: .text,
            label: "カフェ",
            score: 91,
            bbox: PhotoVisionBox(x1: 500, y1: 100, x2: 760, y2: 180),
            anchor: PhotoVisionAnchor(x: 630, y: 140),
            script: "kana")

        let meta = PhotoVisionMetadata(
            engine: PhotoVisionMetadata.coreMLDFineSigLIP2Engine,
            tags: [tag, ocrTag],
            generatedAtEpochMs: 1_735_000_000_000)
        let data = try JSONEncoder().encode(meta)
        let decoded = try JSONDecoder().decode(PhotoVisionMetadata.self, from: data)
        XCTAssertEqual(decoded, meta)
        XCTAssertEqual(decoded.schema, 1)
    }

    // MARK: - FP16 Decoding & Similarity

    func testFP16DecodingAndDotProductScoring() {
        // Little-endian IEEE-754 binary16: 0.0, -0.0, 1.0 (0x3C00),
        // -2.5 (0xC100), 0.5 (0x3800), and subnormal 2^-24 (0x0001).
        let bitPatterns: [UInt16] = [0x0000, 0x8000, 0x3C00, 0xC100, 0x3800, 0x0001]
        var bytes = Data()
        for bits in bitPatterns {
            bytes.append(UInt8(bits & 0xFF))
            bytes.append(UInt8((bits >> 8) & 0xFF))
        }
        let decoded = PhotoVisionPipelineCore.decodeFP16Matrix(data: bytes, count: 2, dim: 3)
        XCTAssertEqual(decoded.count, 6)
        XCTAssertEqual(decoded[0], 0.0, accuracy: 1e-6)
        XCTAssertEqual(decoded[1], 0.0, accuracy: 1e-6)
        XCTAssertEqual(decoded[2], 1.0, accuracy: 1e-6)
        XCTAssertEqual(decoded[3], -2.5, accuracy: 1e-6)
        XCTAssertEqual(decoded[4], 0.5, accuracy: 1e-6)
        XCTAssertEqual(decoded[5], pow(2.0, -24.0), accuracy: 1e-10)

        // Truncated input returns empty cleanly.
        XCTAssertTrue(PhotoVisionPipelineCore.decodeFP16Matrix(data: Data([0x00, 0x3C]), count: 2, dim: 3).isEmpty)

        // L2 normalization + top-K dot product.
        let normed = PhotoVisionPipelineCore.l2Normalize([3, 4, 0])
        XCTAssertEqual(normed[0], 0.6, accuracy: 1e-5)
        XCTAssertEqual(normed[1], 0.8, accuracy: 1e-5)
        let matrix: [Float] = [
            1, 0, 0,
            0.6, 0.8, 0,
            0, 0, 1
        ]
        let top = PhotoVisionPipelineCore.topMatches(
            embedding: [3, 4, 0], matrix: matrix, labels: ["a", "b", "c"], dim: 3, topK: 2)
        XCTAssertEqual(top.map(\.label), ["b", "a"])
        XCTAssertEqual(top[0].score, 1.0, accuracy: 1e-5)
        XCTAssertEqual(top[1].score, 0.6, accuracy: 1e-5)
    }

    // MARK: - D-FINE Decoder & NMS

    func testDFineDecoderExcludesNoneTinyBoxesAndAppliesNMS() {
        let labels = ["None", "Dog", "Cat", "Cup"]
        let numQueries = 5
        let numClasses = 4
        var logits = [Float](repeating: -8.0, count: numQueries * numClasses)
        var boxes = [Float](repeating: 0, count: numQueries * 4)

        // Query 0: "None" with high logit -> excluded.
        logits[0 * numClasses + 0] = 4.0
        setBox(&boxes, query: 0, cx: 0.5, cy: 0.5, w: 0.4, h: 0.4)

        // Query 1: "Dog" score ~0.95, large box -> kept.
        logits[1 * numClasses + 1] = 3.0
        setBox(&boxes, query: 1, cx: 0.5, cy: 0.5, w: 0.4, h: 0.4)

        // Query 2: "Cat" score ~0.88, almost identical box to Query 1 (IoU > 0.55) -> suppressed by class-agnostic NMS.
        logits[2 * numClasses + 2] = 2.0
        setBox(&boxes, query: 2, cx: 0.51, cy: 0.5, w: 0.4, h: 0.4)

        // Query 3: "Cup" tiny area (0.04 * 0.04 = 0.0016 < 0.0035) -> filtered out.
        logits[3 * numClasses + 3] = 3.0
        setBox(&boxes, query: 3, cx: 0.1, cy: 0.1, w: 0.04, h: 0.04)

        // Query 4: "Cup" separate box, score ~0.73 -> kept.
        logits[4 * numClasses + 3] = 1.0
        setBox(&boxes, query: 4, cx: 0.15, cy: 0.15, w: 0.15, h: 0.15)

        let proposals = PhotoVisionPipelineCore.decodeDFineProposals(
            logits: logits, predBoxes: boxes, dfineLabels: labels,
            numQueries: numQueries, numClasses: numClasses)
        XCTAssertEqual(proposals.count, 2)
        XCTAssertEqual(proposals[0].label, "dog")
        XCTAssertEqual(proposals[1].label, "cup")
    }

    private func setBox(_ boxes: inout [Float], query: Int, cx: Float, cy: Float, w: Float, h: Float) {
        let base = query * 4
        boxes[base] = cx
        boxes[base + 1] = cy
        boxes[base + 2] = w
        boxes[base + 3] = h
    }

    // MARK: - Neighbor-Aware Crop Padding

    func testNeighborAwareCropPaddingShrinksInCrowdedScenes() {
        let isolated = [PhotoVisionNormalizedRect(x1: 0.2, y1: 0.2, x2: 0.4, y2: 0.4)]
        let paddedIsolated = PhotoVisionPipelineCore.neighborAwareCropRect(for: 0, proposals: isolated)
        // +12% of width 0.2 = 0.024
        XCTAssertEqual(paddedIsolated.x1, 0.176, accuracy: 1e-4)
        XCTAssertEqual(paddedIsolated.x2, 0.424, accuracy: 1e-4)

        let crowded = [
            PhotoVisionNormalizedRect(x1: 0.20, y1: 0.20, x2: 0.40, y2: 0.40),
            PhotoVisionNormalizedRect(x1: 0.36, y1: 0.20, x2: 0.56, y2: 0.40)
        ]
        let paddedCrowded = PhotoVisionPipelineCore.neighborAwareCropRect(for: 0, proposals: crowded)
        // Overlaps neighbor at +12% (IoU > 0.10), so shrinks to +4% (0.008).
        XCTAssertEqual(paddedCrowded.x1, 0.192, accuracy: 1e-4)
        XCTAssertEqual(paddedCrowded.x2, 0.408, accuracy: 1e-4)
    }

    // MARK: - Round-2 Production Guardrails

    private func makeTestPacks() -> PhotoVisionWordPacks {
        // 4D unit basis vectors for deterministic cosine similarities.
        // dim = 4: [e0, e1, e2, e3]
        let coreLabels = ["person", "woman", "jacket", "bicycle", "dog", "potted plant"]
        let coreMatrix: [Float] = [
            1, 0, 0, 0,  // person
            0, 1, 0, 0,  // woman
            0, 0, 1, 0,  // jacket
            0, 0, 0, 1,  // bicycle
            0.9, 0.43589, 0, 0,  // dog (unit norm)
            0, 0, 0.6, 0.8  // potted plant (unit norm)
        ]
        let animalLabels = ["golden retriever", "beagle"]
        let animalMatrix: [Float] = [
            0.98, 0.198997, 0, 0,  // golden retriever
            0.2, 0.979796, 0, 0  // beagle
        ]
        let core = PhotoVisionPackMatrix(name: "core", labels: coreLabels, embeddings: coreMatrix, dim: 4)
        let animals = PhotoVisionPackMatrix(
            name: "animals_nature",
            labels: animalLabels,
            embeddings: animalMatrix,
            dim: 4,
            triggerCore: ["dog", "potted plant"],
            triggerDFine: ["dog", "cat"])
        return PhotoVisionWordPacks(
            embeddingDim: 4,
            dfineLabels: ["None", "Person", "Bicycle", "Dog", "Potted Plant"],
            core: core,
            subPacks: ["animals_nature": animals])
    }

    func testGuardrail1ProposalFloorAndRescue() {
        let packs = makeTestPacks()
        let rect = PhotoVisionNormalizedRect(x1: 0.1, y1: 0.1, x2: 0.4, y2: 0.4)

        // Score 0.30 rejected even with huge core similarity.
        let tooLow = DFineProposal(classIndex: 2, label: "bicycle", score: 0.30, rect: rect)
        XCTAssertNil(
            PhotoVisionPipelineCore.resolveObjectTag(
                proposal: tooLow, cropEmbedding: [0, 0, 0, 1], packs: packs, tagID: "t1"))

        // Score 0.38 rescued when siglip2CoreSim >= 0.130 (here dot=1.0).
        let rescued = DFineProposal(classIndex: 2, label: "bicycle", score: 0.38, rect: rect)
        let tag = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: rescued, cropEmbedding: [0, 0, 0, 1], packs: packs, tagID: "t2")
        XCTAssertEqual(tag?.label, "bicycle")

        // Score 0.38 rejected when siglip2CoreSim < 0.130.
        let lowSimPacks = PhotoVisionWordPacks(
            embeddingDim: 4,
            dfineLabels: ["None", "Bicycle"],
            core: PhotoVisionPackMatrix(name: "core", labels: ["bicycle"], embeddings: [0.10, 0, 0, 0], dim: 4),
            subPacks: [:])
        XCTAssertNil(
            PhotoVisionPipelineCore.resolveObjectTag(
                proposal: rescued, cropEmbedding: [1, 0, 0, 0], packs: lowSimPacks, tagID: "t3"))

        // Score 0.44 passes proposal floor even with low SigLIP2 similarity.
        let aboveFloor = DFineProposal(classIndex: 1, label: "bicycle", score: 0.44, rect: rect)
        let floorTag = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: aboveFloor, cropEmbedding: [1, 0, 0, 0], packs: lowSimPacks, tagID: "t4")
        XCTAssertEqual(floorTag?.label, "bicycle")
    }

    func testGuardrail2PersonSemanticLock() {
        let packs = makeTestPacks()
        let rect = PhotoVisionNormalizedRect(x1: 0.1, y1: 0.1, x2: 0.5, y2: 0.9)
        let personProposal = DFineProposal(classIndex: 1, label: "person", score: 0.86, rect: rect)

        // Embedding points 100% toward "jacket" (non-human) -> person lock keeps "person"!
        let locked = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: personProposal, cropEmbedding: [0, 0, 1, 0], packs: packs, tagID: "p1")
        XCTAssertEqual(locked?.label, "person")
        XCTAssertEqual(locked?.pack, "dfine")

        // Embedding points strongly toward "woman" (human role noun) -> upgrades to "woman".
        let refined = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: personProposal, cropEmbedding: [0, 1, 0, 0], packs: packs, tagID: "p2")
        XCTAssertEqual(refined?.label, "woman")
        XCTAssertEqual(refined?.pack, "core")
    }

    func testGuardrail3HighConfidenceDFineProtection() {
        // Core matrix with explicit dot products against unit query [1, 0, 0, 0].
        let core = PhotoVisionPackMatrix(
            name: "core",
            labels: ["bicycle", "scooter"],
            embeddings: [
                0.125, 0, 0, 0,  // own sim = 0.125
                0.135, 0, 0, 0  // alt sim = 0.135 (margin = 0.010 < 0.015)
            ],
            dim: 4)
        let packs = PhotoVisionWordPacks(
            embeddingDim: 4, dfineLabels: ["None", "Bicycle"], core: core, subPacks: [:])
        let rect = PhotoVisionNormalizedRect(x1: 0.1, y1: 0.2, x2: 0.6, y2: 0.7)
        let highConf = DFineProposal(classIndex: 1, label: "bicycle", score: 0.84, rect: rect)

        // Margin is only 0.010 (< 0.015) -> high-confidence D-FINE "bicycle" is protected!
        let protected = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: highConf, cropEmbedding: [1, 0, 0, 0], packs: packs, tagID: "b1")
        XCTAssertEqual(protected?.label, "bicycle")

        // Increase alt sim to 0.150 (margin = 0.025 >= 0.015 and >= 0.128) -> override allowed.
        let strongCore = PhotoVisionPackMatrix(
            name: "core",
            labels: ["bicycle", "scooter"],
            embeddings: [
                0.125, 0, 0, 0,
                0.150, 0, 0, 0
            ],
            dim: 4)
        let strongPacks = PhotoVisionWordPacks(
            embeddingDim: 4, dfineLabels: ["None", "Bicycle"], core: strongCore, subPacks: [:])
        let overridden = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: highConf, cropEmbedding: [1, 0, 0, 0], packs: strongPacks, tagID: "b2")
        XCTAssertEqual(overridden?.label, "scooter")
    }

    func testGuardrail4ScopedHierarchyAndHybridPetZoomIn() {
        let rect = PhotoVisionNormalizedRect(x1: 0.2, y1: 0.2, x2: 0.7, y2: 0.8)
        let core = PhotoVisionPackMatrix(
            name: "core",
            labels: ["dog", "potted plant", "monstera"],
            embeddings: [
                0.120, 0, 0, 0,  // dog base sim = 0.120
                0.105, 0, 0, 0,  // potted plant (coarse: >= 0.102 passes!)
                0.080, 0, 0, 0
            ],
            dim: 4)
        let animals = PhotoVisionPackMatrix(
            name: "animals_nature",
            labels: ["golden retriever", "labrador retriever"],
            embeddings: [
                0.135, 0, 0, 0,  // subSim = 0.135 (>= 0.120 + 0.008, >= 0.115, margin vs 2nd = 0.010 >= 0.004)
                0.125, 0, 0, 0
            ],
            dim: 4,
            triggerCore: ["dog", "potted plant"],
            triggerDFine: ["dog", "cat"])
        let packs = PhotoVisionWordPacks(
            embeddingDim: 4, dfineLabels: ["None", "Dog", "Potted Plant"], core: core,
            subPacks: ["animals_nature": animals])

        // Hybrid D-FINE dog >= 0.65 triggers animals_nature and upgrades to "golden retriever".
        let dogProposal = DFineProposal(classIndex: 1, label: "dog", score: 0.78, rect: rect)
        let zoomed = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: dogProposal, cropEmbedding: [1, 0, 0, 0], packs: packs, tagID: "d1")
        XCTAssertEqual(zoomed?.label, "golden retriever")
        XCTAssertEqual(zoomed?.pack, "animals_nature")

        // If secondBest is too close (margin < 0.004), do NOT upgrade.
        let ambiguousAnimals = PhotoVisionPackMatrix(
            name: "animals_nature",
            labels: ["golden retriever", "labrador retriever"],
            embeddings: [
                0.135, 0, 0, 0,
                0.133, 0, 0, 0  // margin 0.002 < 0.004
            ],
            dim: 4,
            triggerCore: ["dog"],
            triggerDFine: ["dog"])
        let ambiguousPacks = PhotoVisionWordPacks(
            embeddingDim: 4, dfineLabels: ["None", "Dog"], core: core,
            subPacks: ["animals_nature": ambiguousAnimals])
        let notZoomed = PhotoVisionPipelineCore.resolveObjectTag(
            proposal: dogProposal, cropEmbedding: [1, 0, 0, 0], packs: ambiguousPacks, tagID: "d2")
        XCTAssertEqual(notZoomed?.label, "dog")

        // Coarse D-FINE label ("potted plant") passes 0.102 coarse core_gate at 0.105,
        // while a non-coarse label ("cup") at 0.105 stays on D-FINE because 0.105 < 0.112.
        let gateCore = PhotoVisionPackMatrix(
            name: "core",
            labels: ["houseplant"],
            embeddings: [0.105, 0, 0, 0],
            dim: 4)
        let gatePacks = PhotoVisionWordPacks(
            embeddingDim: 4, dfineLabels: ["None", "Potted Plant", "Cup"], core: gateCore, subPacks: [:])
        let coarseProp = DFineProposal(classIndex: 1, label: "potted plant", score: 0.60, rect: rect)
        let normalProp = DFineProposal(classIndex: 2, label: "cup", score: 0.60, rect: rect)
        XCTAssertEqual(
            PhotoVisionPipelineCore.resolveObjectTag(
                proposal: coarseProp, cropEmbedding: [1, 0, 0, 0], packs: gatePacks, tagID: "g1")?.label,
            "houseplant")
        XCTAssertEqual(
            PhotoVisionPipelineCore.resolveObjectTag(
                proposal: normalProp, cropEmbedding: [1, 0, 0, 0], packs: gatePacks, tagID: "g2")?.label,
            "cup")
    }

    // MARK: - Deduplication, Filler Demotion, Capping

    func testFinalizeDeduplicatesDemotesBackgroundFillersAndCaps() {
        let box = PhotoVisionBox(x1: 100, y1: 100, x2: 300, y2: 300)
        var objects: [PhotoVisionTag] = [
            PhotoVisionTag(id: "bg1", kind: .object, label: "wall", score: 99, bbox: box),
            PhotoVisionTag(id: "bg2", kind: .object, label: "sky", score: 98, bbox: box),
            PhotoVisionTag(id: "dup1", kind: .object, label: "coffee", score: 70, bbox: box),
            PhotoVisionTag(id: "dup2", kind: .object, label: "Coffee", score: 90, bbox: box)
        ]
        for idx in 1...7 {
            objects.append(
                PhotoVisionTag(id: "o\(idx)", kind: .object, label: "item\(idx)", score: 80 - idx, bbox: box))
        }
        var texts: [PhotoVisionTag] = []
        for idx in 1...6 {
            texts.append(PhotoVisionTag(id: "t\(idx)", kind: .text, label: "sign\(idx)", score: 95 - idx, bbox: box))
        }

        let final = PhotoVisionPipelineCore.finalizeTags(objects: objects, texts: texts)
        let finalObjects = final.filter { $0.kind == .object }
        let finalTexts = final.filter { $0.kind == .text }
        XCTAssertEqual(finalObjects.count, 6)
        XCTAssertEqual(finalTexts.count, 4)
        XCTAssertEqual(finalObjects.first?.label, "Coffee")
        XCTAssertFalse(finalObjects.contains { $0.label == "wall" || $0.label == "sky" })
    }

    // MARK: - Layout & 2D Pill Collision Avoidance

    func testViewportMappingAnd2DPillCollisionAvoidance() {
        let fitted = PhotoVisionLayout.fittedImageRect(
            imageSize: PhotoVisionSize(width: 1000, height: 500),
            containerSize: PhotoVisionSize(width: 400, height: 800))
        XCTAssertEqual(fitted.x, 0, accuracy: 1e-4)
        XCTAssertEqual(fitted.y, 300, accuracy: 1e-4)
        XCTAssertEqual(fitted.width, 400, accuracy: 1e-4)
        XCTAssertEqual(fitted.height, 200, accuracy: 1e-4)

        let centerPt = PhotoVisionLayout.viewportPoint(
            for: PhotoVisionAnchor(x: 500, y: 500),
            imageSize: PhotoVisionSize(width: 1000, height: 500),
            containerSize: PhotoVisionSize(width: 400, height: 800),
            transform: PhotoVisionViewportTransform(scale: 2.0, offsetX: 25, offsetY: -10, dismissDragY: 15))
        XCTAssertEqual(centerPt.x, 225, accuracy: 1e-4)
        XCTAssertEqual(centerPt.y, 405, accuracy: 1e-4)

        let safeBounds = PhotoVisionRect(x: 16, y: 80, width: 368, height: 640)
        let overlappingPins = [
            PhotoVisionPinInput(
                id: "p1", anchor: PhotoVisionPoint(x: 200, y: 300),
                pillSize: PhotoVisionSize(width: 110, height: 36), priority: 10),
            PhotoVisionPinInput(
                id: "p2", anchor: PhotoVisionPoint(x: 205, y: 302),
                pillSize: PhotoVisionSize(width: 110, height: 36), priority: 8),
            PhotoVisionPinInput(
                id: "p3", anchor: PhotoVisionPoint(x: 198, y: 304),
                pillSize: PhotoVisionSize(width: 110, height: 36), priority: 6),
            PhotoVisionPinInput(
                id: "edge", anchor: PhotoVisionPoint(x: 5, y: 40),
                pillSize: PhotoVisionSize(width: 120, height: 36), priority: 5)
        ]
        let placed = PhotoVisionLayout.resolvePinLayout(pins: overlappingPins, safeBounds: safeBounds)
        XCTAssertEqual(placed.count, 4)

        // All pills stay strictly inside safe bounds and never overlap each other.
        for placement in placed {
            XCTAssertGreaterThanOrEqual(placement.pillRect.minX, safeBounds.minX - 0.5)
            XCTAssertLessThanOrEqual(placement.pillRect.maxX, safeBounds.maxX + 0.5)
            XCTAssertGreaterThanOrEqual(placement.pillRect.minY, safeBounds.minY - 0.5)
            XCTAssertLessThanOrEqual(placement.pillRect.maxY, safeBounds.maxY + 0.5)
        }
        for i in 0..<placed.count {
            for j in (i + 1)..<placed.count {
                XCTAssertFalse(
                    placed[i].pillRect.intersects(placed[j].pillRect),
                    "Pins \(placed[i].id) and \(placed[j].id) still overlap")
            }
        }
        let edgePlacement = placed.first { $0.id == "edge" }
        XCTAssertEqual(edgePlacement?.isNudged, true)
        XCTAssertEqual(edgePlacement?.anchor, PhotoVisionPoint(x: 5, y: 40))
    }

    func testZoomedInOffScreenPinsDoNotRepelVisiblePins() {
        let safeBounds = PhotoVisionRect(x: 16, y: 80, width: 368, height: 640)
        // Visible pin near the left edge of safeBounds; four zoomed-out off-screen pins far to
        // the left would clamp onto the left edge and push the visible pin inward if not skipped.
        let pins = [
            PhotoVisionPinInput(
                id: "visible",
                anchor: PhotoVisionPoint(x: 72, y: 300),
                pillSize: PhotoVisionSize(width: 100, height: 36),
                priority: 1),
            PhotoVisionPinInput(
                id: "ghost-1",
                anchor: PhotoVisionPoint(x: -420, y: 295),
                pillSize: PhotoVisionSize(width: 110, height: 36),
                priority: 10),
            PhotoVisionPinInput(
                id: "ghost-2",
                anchor: PhotoVisionPoint(x: -360, y: 300),
                pillSize: PhotoVisionSize(width: 110, height: 36),
                priority: 9),
            PhotoVisionPinInput(
                id: "ghost-3",
                anchor: PhotoVisionPoint(x: -280, y: 305),
                pillSize: PhotoVisionSize(width: 110, height: 36),
                priority: 8),
            PhotoVisionPinInput(
                id: "ghost-4",
                anchor: PhotoVisionPoint(x: -200, y: 310),
                pillSize: PhotoVisionSize(width: 110, height: 36),
                priority: 7)
        ]

        let placed = PhotoVisionLayout.resolvePinLayout(pins: pins, safeBounds: safeBounds)
        XCTAssertEqual(placed.count, 5)
        let visible = placed[0]
        XCTAssertTrue(visible.isVisibleInViewport)
        XCTAssertFalse(visible.isNudged)
        XCTAssertEqual(visible.pillCenter.x, 72, accuracy: 1e-4)
        XCTAssertEqual(visible.pillCenter.y, 300, accuracy: 1e-4)
        for idx in 1..<placed.count {
            XCTAssertFalse(placed[idx].isVisibleInViewport)
        }
    }
}
