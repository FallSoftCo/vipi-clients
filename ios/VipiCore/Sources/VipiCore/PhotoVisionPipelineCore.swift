import Foundation

/// Normalized floating-point rectangle in `[0, 1]` top-left coordinates.
public struct PhotoVisionNormalizedRect: Equatable, Hashable, Sendable {
    public let x1: Float
    public let y1: Float
    public let x2: Float
    public let y2: Float

    public init(x1: Float, y1: Float, x2: Float, y2: Float) {
        let sx1 = x1.isFinite ? x1 : 0
        let sy1 = y1.isFinite ? y1 : 0
        let sx2 = x2.isFinite ? x2 : 0
        let sy2 = y2.isFinite ? y2 : 0
        self.x1 = min(max(sx1, 0), 1)
        self.y1 = min(max(sy1, 0), 1)
        self.x2 = min(max(sx2, self.x1), 1)
        self.y2 = min(max(sy2, self.y1), 1)
    }

    public var width: Float { max(0, x2 - x1) }
    public var height: Float { max(0, y2 - y1) }
    public var area: Float { width * height }

    public func toPhotoVisionBox() -> PhotoVisionBox {
        PhotoVisionBox(
            x1: Int((x1 * 1000.0).rounded()),
            y1: Int((y1 * 1000.0).rounded()),
            x2: Int((x2 * 1000.0).rounded()),
            y2: Int((y2 * 1000.0).rounded()))
    }
}

/// Single object proposal decoded from D-FINE-S outputs.
public struct DFineProposal: Equatable, Sendable {
    public let classIndex: Int
    public let label: String
    public let score: Float
    public let rect: PhotoVisionNormalizedRect

    public init(classIndex: Int, label: String, score: Float, rect: PhotoVisionNormalizedRect) {
        self.classIndex = classIndex
        self.label = label
        self.score = score
        self.rect = rect
    }
}

/// Scored vocabulary label match from a SigLIP2 embedding matrix.
public struct ScoredVisionLabel: Equatable, Sendable {
    public let index: Int
    public let label: String
    public let score: Float

    public init(index: Int, label: String, score: Float) {
        self.index = index
        self.label = label
        self.score = score
    }
}

/// Pre-decoded matrix and label table for a single SigLIP2 word pack.
public struct PhotoVisionPackMatrix: Sendable {
    public let name: String
    public let labels: [String]
    public let embeddings: [Float]
    public let dim: Int
    public let triggerCore: Set<String>
    public let triggerDFine: Set<String>
    public let indexByLabel: [String: Int]

    public init(
        name: String,
        labels: [String],
        embeddings: [Float],
        dim: Int = 768,
        triggerCore: Set<String> = [],
        triggerDFine: Set<String> = []
    ) {
        self.name = name
        self.labels = labels
        self.embeddings = embeddings
        self.dim = dim
        self.triggerCore = Set(triggerCore.map { $0.lowercased() })
        self.triggerDFine = Set(triggerDFine.map { $0.lowercased() })
        var map: [String: Int] = [:]
        map.reserveCapacity(labels.count)
        for (idx, label) in labels.enumerated() {
            let key = label.lowercased()
            if map[key] == nil { map[key] = idx }
        }
        self.indexByLabel = map
    }

    public func similarity(forLabel label: String, embedding: [Float]) -> Float? {
        guard let row = indexByLabel[label.lowercased()] else { return nil }
        return PhotoVisionPipelineCore.dotProduct(embedding, matrix: embeddings, row: row, dim: dim)
    }
}

/// Hierarchical SigLIP2 word pack bundle (D-FINE labels, Core pack, and domain zoom-in packs).
public struct PhotoVisionWordPacks: Sendable {
    public let embeddingDim: Int
    public let dfineLabels: [String]
    public let core: PhotoVisionPackMatrix
    public let subPacks: [String: PhotoVisionPackMatrix]

    public init(
        embeddingDim: Int = 768,
        dfineLabels: [String],
        core: PhotoVisionPackMatrix,
        subPacks: [String: PhotoVisionPackMatrix]
    ) {
        self.embeddingDim = embeddingDim
        self.dfineLabels = dfineLabels
        self.core = core
        self.subPacks = subPacks
    }
}

/// Pure Swift cross-platform vision math, D-FINE decoding, neighbor-aware cropping,
/// Round-2 production guardrails, and tag deduplication/capping shared across iOS and Android.
public enum PhotoVisionPipelineCore {
    // Round-2 Production Guardrail constants (shared with Android).
    public static let defaultEmbeddingDim = 768
    public static let dfineNumQueries = 300
    public static let dfineNumClasses = 366
    public static let minProposalArea: Float = 0.0035
    public static let nmsIoUThreshold: Float = 0.55
    public static let maxDFineProposals = 10

    public static let defaultCropPadding: Float = 0.12
    public static let shrunkCropPadding: Float = 0.04
    public static let neighborOverlapIoUThreshold: Float = 0.10

    public static let proposalFloorScore: Float = 0.42
    public static let proposalRescueFloorScore: Float = 0.35
    public static let proposalRescueCoreSim: Float = 0.130

    public static let highConfidenceDFineFloor: Float = 0.75
    public static let highConfidenceOverrideCoreSim: Float = 0.128
    public static let highConfidenceOverrideMargin: Float = 0.015

    public static let coreGateCoarse: Float = 0.102
    public static let coreGateNormal: Float = 0.112
    public static let hybridPetDFineFloor: Float = 0.65
    public static let subPackUpgradeMargin: Float = 0.008
    public static let subPackMinSim: Float = 0.115
    public static let subPackSecondBestMargin: Float = 0.004

    public static let maxObjectTags = 6
    public static let maxTextTags = 4

    public static let backgroundFillers: Set<String> = [
        "wall", "floor", "ceiling", "sky", "background", "indoor", "outdoor", "shadow"
    ]

    public static let humanRoleNouns: Set<String> = [
        "person", "man", "woman", "child", "baby", "boy", "girl", "elderly person",
        "crowd", "pedestrian", "cyclist", "hiker", "musician", "chef", "vendor", "skateboarder"
    ]

    private static let coarseDFineSet: Set<String> = [
        "potted plant", "wild bird", "green vegetables", "dessert", "canned",
        "cleaning products", "toiletry", "cosmetics", "machinery vehicle", "storage box",
        "stuffed toy", "flower", "tree", "bread", "cake", "fish", "meat", "fruit",
        "vegetable", "drink", "food", "clothing", "bag", "box", "plant", "animal",
        "bird", "furniture", "vehicle", "dish", "meal", "snack", "other shoes",
        "other fish", "other balls"
    ]

    private static let dfineCanonicalAliases: [String: String] = [
        "dinning table": "dining table",
        "noddles": "noodles",
        "head phone": "headphones",
        "trash bin can": "trash can",
        "tea pot": "teapot",
        "cell phone": "smartphone",
        "handbag/satchel": "handbag",
        "bowl/basin": "bowl",
        "monitor/tv": "computer monitor",
        "picture/frame": "picture frame",
        "cabinet/shelf": "cabinet",
        "pen/pencil": "pen",
        "wallet/purse": "wallet",
        "cutting/chopping board": "cutting board",
        "washing machine/drying machine": "washing machine",
        "blackboard/whiteboard": "whiteboard",
        "barrel/bucket": "bucket",
        "orange/tangerine": "orange",
        "router/modem": "router",
        "tape measure/ruler": "tape measure",
        "wild bird": "bird",
        "other fish": "fish",
        "other shoes": "shoe",
        "other balls": "ball",
        "earphone": "earbuds",
        "green vegetables": "vegetable",
        "meat ball": "meatball",
        "kiwi fruit": "kiwi",
        "hot-air balloon": "hot air balloon",
        "street lights": "street light",
        "table tennis paddle": "ping pong paddle",
        "cosmetics brush/eyeliner pencil": "cosmetics",
        "cosmetics mirror": "mirror",
        "couch": "sofa",
        "boots": "boot",
        "glasses": "eyeglasses",
        "tie": "necktie",
        "cookies": "cookie",
        "skating and skiing shoes": "ice skates"
    ]

    /// Decodes a single little-endian IEEE-754 binary16 bit pattern to `Float`
    /// portably across all CPU architectures without platform Float16 assumptions.
    public static func fp16BitsToFloat(_ bits: UInt16) -> Float {
        let sign = UInt32(bits & 0x8000) << 16
        let exp = Int((bits >> 10) & 0x1F)
        let mant = UInt32(bits & 0x03FF)
        if exp == 0 {
            if mant == 0 { return Float(bitPattern: sign) }
            var normalizedMant = mant
            var normalizedExp = -14
            while (normalizedMant & 0x0400) == 0 {
                normalizedMant <<= 1
                normalizedExp -= 1
            }
            normalizedMant &= 0x03FF
            let f32Exp = UInt32(normalizedExp + 127) << 23
            let f32Mant = normalizedMant << 13
            return Float(bitPattern: sign | f32Exp | f32Mant)
        }
        if exp == 31 {
            return Float(bitPattern: sign | 0x7F80_0000 | (mant << 13))
        }
        let f32Exp = UInt32(exp - 15 + 127) << 23
        let f32Mant = mant << 13
        return Float(bitPattern: sign | f32Exp | f32Mant)
    }

    /// Decodes a packed little-endian IEEE-754 FP16 `[count, dim]` binary matrix to row-major `[Float]`.
    public static func decodeFP16Matrix(data: Data, count: Int, dim: Int = defaultEmbeddingDim) -> [Float] {
        guard count > 0, dim > 0 else { return [] }
        let total = count * dim
        let requiredBytes = total * 2
        guard data.count >= requiredBytes else { return [] }
        var output = [Float](repeating: 0, count: total)
        data.withUnsafeBytes { raw in
            guard let bytes = raw.bindMemory(to: UInt8.self).baseAddress else { return }
            for idx in 0..<total {
                let offset = idx * 2
                let bits = UInt16(bytes[offset]) | (UInt16(bytes[offset + 1]) << 8)
                output[idx] = fp16BitsToFloat(bits)
            }
        }
        return output
    }

    /// L2-normalizes a vector. Returns a zero vector unchanged if norm is non-positive or non-finite.
    public static func l2Normalize(_ vector: [Float]) -> [Float] {
        guard !vector.isEmpty else { return [] }
        var sumSq: Double = 0
        for value in vector {
            guard value.isFinite else { return [Float](repeating: 0, count: vector.count) }
            let v = Double(value)
            sumSq += v * v
        }
        let norm = sqrt(sumSq)
        guard norm > 1e-12, norm.isFinite else { return vector }
        let inv = Float(1.0 / norm)
        return vector.map { $0 * inv }
    }

    /// Computes dot product between `vector` and row `row` of a row-major `[N, dim]` matrix.
    public static func dotProduct(_ vector: [Float], matrix: [Float], row: Int, dim: Int) -> Float {
        guard dim > 0, row >= 0, vector.count >= dim else { return 0 }
        let start = row * dim
        guard start + dim <= matrix.count else { return 0 }
        var acc: Float = 0
        for col in 0..<dim {
            let lhs = vector[col]
            let rhs = matrix[start + col]
            guard lhs.isFinite, rhs.isFinite else { return 0 }
            acc += lhs * rhs
        }
        return acc.isFinite ? acc : 0
    }

    /// Scores `embedding` against all rows of `matrix` and returns the top-K descending matches.
    public static func topMatches(
        embedding: [Float],
        matrix: [Float],
        labels: [String],
        dim: Int = defaultEmbeddingDim,
        topK: Int = 5,
        allowedLabels: Set<String>? = nil
    ) -> [ScoredVisionLabel] {
        guard dim > 0, topK > 0, !labels.isEmpty, embedding.count >= dim else { return [] }
        let rowCount = min(labels.count, matrix.count / dim)
        guard rowCount > 0 else { return [] }
        let unit = l2Normalize(embedding)
        var results: [ScoredVisionLabel] = []
        results.reserveCapacity(min(rowCount, topK + 1))
        for row in 0..<rowCount {
            let label = labels[row]
            if let allowedLabels, !allowedLabels.contains(label.lowercased()) { continue }
            let score = dotProduct(unit, matrix: matrix, row: row, dim: dim)
            if !score.isFinite { continue }
            if results.count < topK {
                results.append(ScoredVisionLabel(index: row, label: label, score: score))
                results.sort { lhs, rhs in
                    lhs.score != rhs.score ? lhs.score > rhs.score : lhs.index < rhs.index
                }
            } else if let worst = results.last, score > worst.score {
                results[results.count - 1] = ScoredVisionLabel(index: row, label: label, score: score)
                results.sort { lhs, rhs in
                    lhs.score != rhs.score ? lhs.score > rhs.score : lhs.index < rhs.index
                }
            }
        }
        return results
    }

    public static func sigmoid(_ logit: Float) -> Float {
        if logit >= 0 {
            let z = exp(-logit)
            return 1.0 / (1.0 + z)
        }
        let z = exp(logit)
        return z / (1.0 + z)
    }

    public static func iou(_ a: PhotoVisionNormalizedRect, _ b: PhotoVisionNormalizedRect) -> Float {
        let ix1 = max(a.x1, b.x1)
        let iy1 = max(a.y1, b.y1)
        let ix2 = min(a.x2, b.x2)
        let iy2 = min(a.y2, b.y2)
        let iw = max(0, ix2 - ix1)
        let ih = max(0, iy2 - iy1)
        let inter = iw * ih
        if inter <= 0 { return 0 }
        let union = a.area + b.area - inter
        return union > 0 ? inter / union : 0
    }

    /// Decodes D-FINE-S outputs (`logits` `[numQueries * numClasses]`, `predBoxes` `[numQueries * 4]`
    /// in `(cx, cy, w, h)`), applies sigmoid, area filtering, `"none"` exclusion, and class-agnostic NMS.
    public static func decodeDFineProposals(
        logits: [Float],
        predBoxes: [Float],
        dfineLabels: [String],
        numQueries: Int = dfineNumQueries,
        numClasses: Int = dfineNumClasses,
        minScore: Float = proposalRescueFloorScore,
        minArea: Float = minProposalArea,
        iouThreshold: Float = nmsIoUThreshold,
        maxProposals: Int = maxDFineProposals
    ) -> [DFineProposal] {
        guard numQueries > 0, numClasses > 0, maxProposals > 0,
            logits.count >= numQueries * numClasses, predBoxes.count >= numQueries * 4
        else { return [] }
        var candidates: [DFineProposal] = []
        candidates.reserveCapacity(32)
        for query in 0..<numQueries {
            let logitOffset = query * numClasses
            var bestClass = 0
            var bestLogit = -Float.greatestFiniteMagnitude
            for cls in 0..<numClasses {
                let value = logits[logitOffset + cls]
                if value.isFinite && value > bestLogit {
                    bestLogit = value
                    bestClass = cls
                }
            }
            guard bestClass < dfineLabels.count else { continue }
            let rawLabel = dfineLabels[bestClass].trimmingCharacters(in: .whitespacesAndNewlines)
            let lowered = rawLabel.lowercased()
            if lowered.isEmpty || lowered == "none" { continue }
            let score = sigmoid(bestLogit)
            guard score.isFinite, score >= minScore else { continue }
            let boxOffset = query * 4
            let cx = predBoxes[boxOffset]
            let cy = predBoxes[boxOffset + 1]
            let w = predBoxes[boxOffset + 2]
            let h = predBoxes[boxOffset + 3]
            guard cx.isFinite, cy.isFinite, w.isFinite, h.isFinite, w > 0, h > 0 else { continue }
            let rect = PhotoVisionNormalizedRect(
                x1: cx - w * 0.5, y1: cy - h * 0.5,
                x2: cx + w * 0.5, y2: cy + h * 0.5)
            guard rect.area >= minArea, rect.width > 0, rect.height > 0 else { continue }
            candidates.append(DFineProposal(classIndex: bestClass, label: lowered, score: score, rect: rect))
        }
        candidates.sort { lhs, rhs in
            lhs.score != rhs.score ? lhs.score > rhs.score : lhs.rect.area > rhs.rect.area
        }
        var kept: [DFineProposal] = []
        kept.reserveCapacity(min(candidates.count, maxProposals))
        for candidate in candidates {
            let overlapsExisting = kept.contains { iou($0.rect, candidate.rect) > iouThreshold }
            if overlapsExisting { continue }
            kept.append(candidate)
            if kept.count >= maxProposals { break }
        }
        return kept
    }

    /// Expands a proposal crop by `+12%` (`defaultPadding`), shrinking to `+4%` (`shrunkPadding`)
    /// whenever any neighboring proposal overlaps the `+12%` padded rect with `IoU > 0.10`.
    public static func neighborAwareCropRect(
        for index: Int,
        proposals: [PhotoVisionNormalizedRect],
        defaultPadding: Float = defaultCropPadding,
        shrunkPadding: Float = shrunkCropPadding,
        overlapIoUThreshold: Float = neighborOverlapIoUThreshold
    ) -> PhotoVisionNormalizedRect {
        guard index >= 0, index < proposals.count else {
            return PhotoVisionNormalizedRect(x1: 0, y1: 0, x2: 1, y2: 1)
        }
        let target = proposals[index]
        let padded = expandRect(target, fraction: defaultPadding)
        for otherIndex in proposals.indices where otherIndex != index {
            if iou(padded, proposals[otherIndex]) > overlapIoUThreshold {
                return expandRect(target, fraction: shrunkPadding)
            }
        }
        return padded
    }

    private static func expandRect(_ rect: PhotoVisionNormalizedRect, fraction: Float) -> PhotoVisionNormalizedRect {
        let padX = rect.width * fraction
        let padY = rect.height * fraction
        return PhotoVisionNormalizedRect(
            x1: rect.x1 - padX, y1: rect.y1 - padY,
            x2: rect.x2 + padX, y2: rect.y2 + padY)
    }

    public static func isCoarseDFineLabel(_ rawLabel: String) -> Bool {
        let lower = rawLabel.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        if lower.contains("/") || lower.hasPrefix("other ") { return true }
        return coarseDFineSet.contains(lower)
    }

    public static func canonicalDFineLabel(_ rawLabel: String) -> String {
        let lower = rawLabel.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        if let mapped = dfineCanonicalAliases[lower] { return mapped }
        if lower.contains("/"), let first = lower.split(separator: "/").first {
            return String(first).trimmingCharacters(in: .whitespacesAndNewlines)
        }
        return lower
    }

    /// Applies all 4 Round-2 Production Guardrails to refine a single D-FINE proposal
    /// using its SigLIP2 crop embedding and hierarchical word packs.
    public static func resolveObjectTag(
        proposal: DFineProposal,
        cropEmbedding: [Float],
        packs: PhotoVisionWordPacks,
        tagID: String
    ) -> PhotoVisionTag? {
        let dim = packs.embeddingDim
        let unitEmbedding = l2Normalize(cropEmbedding)
        let coreMatches = topMatches(
            embedding: unitEmbedding, matrix: packs.core.embeddings,
            labels: packs.core.labels, dim: dim, topK: 5)
        let bestCore = coreMatches.first
        let bestCoreSim = bestCore?.score ?? 0

        // Guardrail 1: Proposal floor (dfineScore >= 0.42, or >= 0.35 when siglip2CoreSim >= 0.130).
        let passesFloor =
            proposal.score >= proposalFloorScore
            || (proposal.score >= proposalRescueFloorScore && bestCoreSim >= proposalRescueCoreSim)
        guard passesFloor else { return nil }

        let rawDFine = proposal.label.lowercased().trimmingCharacters(in: .whitespacesAndNewlines)
        let canonicalDFine = canonicalDFineLabel(rawDFine)
        let isCoarse = isCoarseDFineLabel(rawDFine)
        let ownCoreSim = packs.core.similarity(forLabel: canonicalDFine, embedding: unitEmbedding) ?? 0

        var chosenLabel = canonicalDFine
        var chosenPack = "dfine"
        var baseSim = ownCoreSim

        // Guardrail 2: Person semantic lock (dfineLabel == "person" & dfineScore >= 0.75).
        if rawDFine == "person" && proposal.score >= highConfidenceDFineFloor {
            let humanMatches = topMatches(
                embedding: unitEmbedding, matrix: packs.core.embeddings,
                labels: packs.core.labels, dim: dim, topK: 3, allowedLabels: humanRoleNouns)
            if let bestHuman = humanMatches.first {
                let isSame = bestHuman.label.lowercased() == "person"
                let passesOverride =
                    bestHuman.score >= highConfidenceOverrideCoreSim
                    && (isSame || bestHuman.score >= ownCoreSim + highConfidenceOverrideMargin)
                if passesOverride {
                    chosenLabel = bestHuman.label.lowercased()
                    chosenPack = "core"
                    baseSim = bestHuman.score
                }
            }
        } else {
            let coreGate: Float = isCoarse ? coreGateCoarse : coreGateNormal
            if let bestCore {
                let bestLabel = bestCore.label.lowercased()
                if proposal.score >= highConfidenceDFineFloor && !isCoarse {
                    // Guardrail 3: High-confidence D-FINE protection.
                    let agrees = bestLabel == canonicalDFine
                    let passesMargin =
                        bestCore.score >= highConfidenceOverrideCoreSim
                        && (agrees || bestCore.score >= ownCoreSim + highConfidenceOverrideMargin)
                    if passesMargin {
                        chosenLabel = bestLabel
                        chosenPack = "core"
                        baseSim = bestCore.score
                    }
                } else if bestCore.score >= coreGate {
                    chosenLabel = bestLabel
                    chosenPack = "core"
                    baseSim = bestCore.score
                }
            }

            // Guardrail 4: Scoped Core -> Zoom-In Hierarchy.
            if let upgrade = bestSubPackUpgrade(
                unitEmbedding: unitEmbedding,
                rawDFine: rawDFine,
                proposalScore: proposal.score,
                chosenLabel: chosenLabel,
                chosenPack: chosenPack,
                baseSim: baseSim,
                packs: packs)
            {
                chosenLabel = upgrade.label
                chosenPack = upgrade.pack
                baseSim = upgrade.score
            }
        }

        let rawCombined = min(
            1.0, max(proposal.score.isFinite ? proposal.score : 0, baseSim.isFinite ? baseSim * 4.5 : 0))
        let combined = rawCombined.isFinite ? rawCombined : 0
        let scorePercent = min(max(Int((combined * 100.0).rounded()), 1), 100)
        return PhotoVisionTag(
            id: tagID, kind: .object, label: chosenLabel, score: scorePercent,
            bbox: proposal.rect.toPhotoVisionBox(), pack: chosenPack)
    }

    private static func bestSubPackUpgrade(
        unitEmbedding: [Float],
        rawDFine: String,
        proposalScore: Float,
        chosenLabel: String,
        chosenPack: String,
        baseSim: Float,
        packs: PhotoVisionWordPacks
    ) -> (pack: String, label: String, score: Float)? {
        let dim = packs.embeddingDim
        var triggeredPacks: [PhotoVisionPackMatrix] = []
        for packName in packs.subPacks.keys.sorted() {
            guard let pack = packs.subPacks[packName] else { continue }
            let coreTriggered = chosenPack == "core" && pack.triggerCore.contains(chosenLabel)
            let hybridPetTriggered =
                packName == "animals_nature"
                && (rawDFine == "dog" || rawDFine == "cat")
                && proposalScore >= hybridPetDFineFloor
            if coreTriggered || hybridPetTriggered {
                triggeredPacks.append(pack)
            }
        }

        var bestUpgrade: (pack: String, label: String, score: Float)?
        for subPack in triggeredPacks {
            let topSub = topMatches(
                embedding: unitEmbedding, matrix: subPack.embeddings,
                labels: subPack.labels, dim: dim, topK: 2)
            guard let first = topSub.first else { continue }
            let secondScore = topSub.count >= 2 ? topSub[1].score : 0
            let qualifies =
                first.score >= baseSim + subPackUpgradeMargin
                && first.score >= subPackMinSim
                && (first.score - secondScore) >= subPackSecondBestMargin
            if qualifies {
                if bestUpgrade == nil || first.score > bestUpgrade!.score {
                    bestUpgrade = (subPack.name, first.label.lowercased(), first.score)
                }
            }
        }
        return bestUpgrade
    }

    /// Deduplicates tags, demotes background fillers behind concrete objects,
    /// and caps output to top 6 objects + 4 OCR text tags.
    public static func finalizeTags(
        objects: [PhotoVisionTag],
        texts: [PhotoVisionTag],
        maxObjects: Int = maxObjectTags,
        maxTexts: Int = maxTextTags
    ) -> [PhotoVisionTag] {
        let dedupedObjects = deduplicateByLabel(objects.filter { $0.kind == .object })
        let rankedObjects = dedupedObjects.sorted { lhs, rhs in
            let leftFiller = backgroundFillers.contains(lhs.label.lowercased())
            let rightFiller = backgroundFillers.contains(rhs.label.lowercased())
            if leftFiller != rightFiller { return !leftFiller }
            if lhs.score != rhs.score { return lhs.score > rhs.score }
            if lhs.bbox.areaNormalized != rhs.bbox.areaNormalized {
                return lhs.bbox.areaNormalized > rhs.bbox.areaNormalized
            }
            return lhs.id < rhs.id
        }
        let cappedObjects = Array(rankedObjects.prefix(max(0, maxObjects)))

        let dedupedTexts = deduplicateByLabel(texts.filter { $0.kind == .text })
        let rankedTexts = dedupedTexts.sorted { lhs, rhs in
            if lhs.score != rhs.score { return lhs.score > rhs.score }
            if lhs.bbox.areaNormalized != rhs.bbox.areaNormalized {
                return lhs.bbox.areaNormalized > rhs.bbox.areaNormalized
            }
            return lhs.id < rhs.id
        }
        let cappedTexts = Array(rankedTexts.prefix(max(0, maxTexts)))
        return cappedObjects + cappedTexts
    }

    private static func deduplicateByLabel(_ tags: [PhotoVisionTag]) -> [PhotoVisionTag] {
        var bestByKey: [String: PhotoVisionTag] = [:]
        for tag in tags {
            let trimmed = tag.label.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty else { continue }
            let key = trimmed.lowercased()
            if let existing = bestByKey[key] {
                let replace =
                    tag.score > existing.score
                    || (tag.score == existing.score && tag.bbox.areaNormalized > existing.bbox.areaNormalized)
                if replace { bestByKey[key] = tag }
            } else {
                bestByKey[key] = tag
            }
        }
        return Array(bestByKey.values)
    }
}
