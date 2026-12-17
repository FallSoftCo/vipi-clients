package co.fallsoft.vipi.immersion

import java.util.Locale
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Normalized `0..1` proposal decoded from D-FINE-S Objects365 outputs. */
data class DfineProposal(
    val classIndex: Int,
    val rawLabel: String,
    val score: Float,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
) {
    val area: Float
        get() = max(0f, x2 - x1) * max(0f, y2 - y1)
}

/** Normalized `0..1` crop rectangle used for SigLIP2 visual embedding extraction. */
data class NormalizedCropRect(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

data class ScoredLabel(val index: Int, val label: String, val score: Float)

data class TopTwoScores(val best: ScoredLabel, val secondScore: Float)

/** Single domain sub-pack of L2-normalized SigLIP2 text embeddings. */
data class VisionSubPack(val name: String, val labels: List<String>, val embeddings: FloatArray)

/** Result of classifying one D-FINE proposal with hierarchical SigLIP2 guardrails. */
data class ClassifiedProposal(
    val label: String,
    val score: Int,
    val pack: String?,
    val source: String,
    val similarity: Float,
    val proposal: DfineProposal,
)

/** Raw OCR candidate before noise filtering, deduplication, and capping. */
data class OcrCandidate(
    val text: String,
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val confidence: Float? = null,
    val script: String? = null,
)

/**
 * Pure-JVM on-device photo vision math and Round-2 production guardrails shared between inference
 * and deterministic JVM unit tests.
 */
object PhotoVisionPipelineCore {
    const val EMBEDDING_DIM = 768
    const val DFINE_NUM_QUERIES = 300
    const val DFINE_MIN_SCORE = 0.35f
    const val DFINE_MIN_AREA = 0.0035f
    const val DFINE_NMS_IOU = 0.55f
    const val DFINE_MAX_PROPOSALS = 10

    const val CROP_MARGIN_WIDE = 0.12f
    const val CROP_MARGIN_TIGHT = 0.04f
    const val CROP_NEIGHBOR_IOU = 0.10f

    const val PROPOSAL_FLOOR_SOFT = 0.42f
    const val PROPOSAL_FLOOR_CORE_RESCUE_SIM = 0.130f

    const val PERSON_LOCK_DFINE_MIN = 0.75f
    const val HIGH_CONF_DFINE_MIN = 0.75f
    const val HIGH_CONF_OVERRIDE_MIN_SIM = 0.128f
    const val HIGH_CONF_OVERRIDE_MARGIN = 0.015f

    const val CORE_GATE_COARSE = 0.102f
    const val CORE_GATE_DEFAULT = 0.112f

    const val HYBRID_PET_DFINE_MIN = 0.65f
    const val SUBPACK_UPGRADE_MARGIN = 0.008f
    const val SUBPACK_UPGRADE_MIN_SIM = 0.115f
    const val SUBPACK_RUNNER_UP_MARGIN = 0.004f

    const val MAX_OBJECT_TAGS = PhotoVisionVocabRules.MAX_OBJECT_TAGS
    const val MAX_TEXT_TAGS = PhotoVisionVocabRules.MAX_TEXT_TAGS

    val HUMAN_ROLE_NOUNS: Set<String>
        get() = PhotoVisionVocabRules.HUMAN_ROLE_NOUNS

    val COARSE_DFINE: Set<String>
        get() = PhotoVisionVocabRules.COARSE_DFINE

    val BACKGROUND_FILLERS: Set<String>
        get() = PhotoVisionVocabRules.BACKGROUND_FILLERS

    fun cleanDfineLabel(raw: String): String = PhotoVisionVocabRules.cleanDfineLabel(raw)

    fun toVisionBox(x1: Float, y1: Float, x2: Float, y2: Float): PhotoVisionBox =
        PhotoVisionVocabRules.toVisionBox(x1, y1, x2, y2)

    fun selectObjectTags(
        classified: List<ClassifiedProposal>,
        maxObjects: Int = MAX_OBJECT_TAGS,
    ): List<PhotoVisionTag> = PhotoVisionVocabRules.selectObjectTags(classified, maxObjects)

    fun filterOcrCandidates(
        candidates: List<OcrCandidate>,
        maxText: Int = MAX_TEXT_TAGS,
    ): List<PhotoVisionTag> = PhotoVisionVocabRules.filterOcrCandidates(candidates, maxText)

    /** Converts IEEE-754 binary16 bit pattern (0..65535) to IEEE-754 Float. */
    fun fp16ToFloat(bits: Int): Float {
        val sign = (bits ushr 15) and 0x1
        val exp = (bits ushr 10) and 0x1F
        val mant = bits and 0x3FF
        val outBits =
            when (exp) {
                0 -> {
                    if (mant == 0) {
                        sign shl 31
                    } else {
                        var m = mant
                        var e = -14
                        while ((m and 0x400) == 0) {
                            m = m shl 1
                            e--
                        }
                        m = m and 0x3FF
                        (sign shl 31) or ((e + 127) shl 23) or (m shl 13)
                    }
                }
                31 -> {
                    if (mant == 0) (sign shl 31) or (0xFF shl 23)
                    else (sign shl 31) or (0xFF shl 23) or (mant shl 13) or 1
                }
                else -> (sign shl 31) or ((exp - 15 + 127) shl 23) or (mant shl 13)
            }
        return Float.fromBits(outBits)
    }

    /** Converts IEEE-754 Float to IEEE-754 binary16 (round-to-nearest-even) packed in a Short. */
    fun floatToFp16Bits(value: Float): Short {
        val bits = value.toRawBits()
        val sign = (bits ushr 16) and 0x8000
        val exp = ((bits ushr 23) and 0xFF) - 127 + 15
        val mant = bits and 0x007FFFFF
        if (((bits ushr 23) and 0xFF) == 0xFF) {
            return if (mant == 0) (sign or 0x7C00).toShort()
            else (sign or 0x7E00 or (mant ushr 13)).toShort()
        }
        if (exp <= 0) {
            if (exp < -10) return sign.toShort()
            val shifted = (mant or 0x00800000) ushr (1 - exp)
            val roundBit = 0x1000
            val rounded =
                if ((shifted and 0x1FFF) > roundBit || ((shifted and 0x3FFF) == 0x3000)) {
                    (shifted ushr 13) + 1
                } else {
                    shifted ushr 13
                }
            return (sign or rounded).toShort()
        }
        if (exp >= 31) return (sign or 0x7C00).toShort()
        val roundBit = 0x1000
        var outExp = exp
        var outMant = mant ushr 13
        val rem = mant and 0x1FFF
        if (rem > roundBit || (rem == roundBit && (outMant and 1) != 0)) {
            outMant++
            if (outMant == 0x400) {
                outMant = 0
                outExp++
                if (outExp >= 31) return (sign or 0x7C00).toShort()
            }
        }
        return (sign or (outExp shl 10) or outMant).toShort()
    }

    /** Decodes a contiguous little-endian IEEE-754 FP16 `[count, dim]` binary matrix to Float32. */
    fun decodeFp16Matrix(bytes: ByteArray, count: Int, dim: Int = EMBEDDING_DIM): FloatArray {
        require(count >= 0 && dim >= 0) { "Matrix dimensions must be non-negative" }
        val total = count.toLong() * dim.toLong()
        require(total <= Int.MAX_VALUE && bytes.size.toLong() == total * 2L) {
            "Expected ${total * 2L} FP16 bytes for [$count, $dim], got ${bytes.size}"
        }
        val size = total.toInt()
        val out = FloatArray(size)
        var byteOffset = 0
        for (i in 0 until size) {
            val lo = bytes[byteOffset].toInt() and 0xFF
            val hi = bytes[byteOffset + 1].toInt() and 0xFF
            out[i] = fp16ToFloat((hi shl 8) or lo)
            byteOffset += 2
        }
        return out
    }

    /** L2-normalizes [vec] in place; leaves zero-norm vectors unchanged without producing NaN. */
    fun l2NormalizeInPlace(vec: FloatArray): FloatArray {
        var sumSq = 0.0
        for (v in vec) sumSq += v.toDouble() * v.toDouble()
        val norm = sqrt(sumSq).toFloat()
        if (norm > 1e-12f && norm.isFinite()) {
            val inv = 1f / norm
            for (i in vec.indices) vec[i] *= inv
        }
        return vec
    }

    fun l2Normalize(vec: FloatArray): FloatArray = l2NormalizeInPlace(vec.copyOf())

    fun dotProduct(a: FloatArray, aOffset: Int, b: FloatArray, bOffset: Int, dim: Int): Float {
        var sum = 0f
        var i = 0
        val limit = dim - 3
        while (i < limit) {
            sum +=
                a[aOffset + i] * b[bOffset + i] +
                    a[aOffset + i + 1] * b[bOffset + i + 1] +
                    a[aOffset + i + 2] * b[bOffset + i + 2] +
                    a[aOffset + i + 3] * b[bOffset + i + 3]
            i += 4
        }
        while (i < dim) {
            sum += a[aOffset + i] * b[bOffset + i]
            i++
        }
        return sum
    }

    /**
     * Scores an L2-normalized [embedding] against rows of [matrix], returning the best match and
     * runner-up similarity score (or `Float.NEGATIVE_INFINITY` if only one candidate exists).
     */
    fun topTwoMatches(
        embedding: FloatArray,
        matrix: FloatArray,
        labels: List<String>,
        dim: Int = EMBEDDING_DIM,
        allowedIndices: IntArray? = null,
    ): TopTwoScores? {
        if (labels.isEmpty()) return null
        require(embedding.size >= dim) { "Embedding shorter than dim=$dim" }
        require(matrix.size >= labels.size * dim) { "Matrix shorter than labels.size * dim" }
        var bestIdx = -1
        var bestScore = Float.NEGATIVE_INFINITY
        var secondScore = Float.NEGATIVE_INFINITY

        if (allowedIndices != null) {
            for (idx in allowedIndices) {
                if (idx !in labels.indices) continue
                val sim = dotProduct(embedding, 0, matrix, idx * dim, dim)
                if (!sim.isFinite()) continue
                if (sim > bestScore) {
                    secondScore = bestScore
                    bestScore = sim
                    bestIdx = idx
                } else if (sim > secondScore) {
                    secondScore = sim
                }
            }
        } else {
            for (idx in labels.indices) {
                val sim = dotProduct(embedding, 0, matrix, idx * dim, dim)
                if (!sim.isFinite()) continue
                if (sim > bestScore) {
                    secondScore = bestScore
                    bestScore = sim
                    bestIdx = idx
                } else if (sim > secondScore) {
                    secondScore = sim
                }
            }
        }
        if (bestIdx < 0) return null
        return TopTwoScores(
            best = ScoredLabel(bestIdx, labels[bestIdx], bestScore),
            secondScore = secondScore,
        )
    }

    fun sigmoid(logit: Float): Float =
        when {
            !logit.isFinite() -> if (logit > 0f) 1f else 0f
            logit >= 0f -> 1f / (1f + exp(-logit))
            else -> {
                val e = exp(logit)
                e / (1f + e)
            }
        }

    fun boxIoU(
        ax1: Float,
        ay1: Float,
        ax2: Float,
        ay2: Float,
        bx1: Float,
        by1: Float,
        bx2: Float,
        by2: Float,
    ): Float {
        val ix1 = max(ax1, bx1)
        val iy1 = max(ay1, by1)
        val ix2 = min(ax2, bx2)
        val iy2 = min(ay2, by2)
        val iw = max(0f, ix2 - ix1)
        val ih = max(0f, iy2 - iy1)
        val inter = iw * ih
        if (inter <= 0f) return 0f
        val areaA = max(0f, ax2 - ax1) * max(0f, ay2 - ay1)
        val areaB = max(0f, bx2 - bx1) * max(0f, by2 - by1)
        val union = areaA + areaB - inter
        return if (union > 0f) inter / union else 0f
    }

    /**
     * Decodes D-FINE-S `[numQueries, numClasses]` logits and `[numQueries, 4]` `cx,cy,bw,bh` boxes
     * into filtered, class-agnostic NMS-deduplicated proposals.
     */
    fun decodeDfineProposals(
        logits: FloatArray,
        boxes: FloatArray,
        dfineLabels: List<String>,
        numQueries: Int = DFINE_NUM_QUERIES,
        numClasses: Int = dfineLabels.size,
        minScore: Float = DFINE_MIN_SCORE,
        minArea: Float = DFINE_MIN_AREA,
        iouThreshold: Float = DFINE_NMS_IOU,
        maxProposals: Int = DFINE_MAX_PROPOSALS,
    ): List<DfineProposal> {
        require(numQueries >= 0 && numClasses > 0 && dfineLabels.size >= numClasses)
        require(logits.size >= numQueries * numClasses) { "Logits buffer too small" }
        require(boxes.size >= numQueries * 4) { "Boxes buffer too small" }
        val candidates = ArrayList<DfineProposal>()
        for (q in 0 until numQueries) {
            val base = q * numClasses
            var bestClass = -1
            var bestLogit = Float.NEGATIVE_INFINITY
            for (c in 0 until numClasses) {
                val v = logits[base + c]
                if (!v.isFinite()) continue
                if (v > bestLogit) {
                    bestLogit = v
                    bestClass = c
                }
            }
            if (bestClass < 0) continue
            val rawLabel = dfineLabels[bestClass]
            if (rawLabel.equals("none", ignoreCase = true)) continue
            val score = sigmoid(bestLogit)
            if (!score.isFinite() || score < minScore) continue
            val bOff = q * 4
            val cx = boxes[bOff]
            val cy = boxes[bOff + 1]
            val bw = boxes[bOff + 2]
            val bh = boxes[bOff + 3]
            if (!cx.isFinite() || !cy.isFinite() || !bw.isFinite() || !bh.isFinite()) continue
            val x1 = (cx - bw * 0.5f).coerceIn(0f, 1f)
            val y1 = (cy - bh * 0.5f).coerceIn(0f, 1f)
            val x2 = (cx + bw * 0.5f).coerceIn(0f, 1f)
            val y2 = (cy + bh * 0.5f).coerceIn(0f, 1f)
            if (x2 <= x1 || y2 <= y1) continue
            if ((x2 - x1) * (y2 - y1) < minArea) continue
            candidates.add(DfineProposal(bestClass, rawLabel, score, x1, y1, x2, y2))
        }
        candidates.sortByDescending { it.score }
        val kept = ArrayList<DfineProposal>(min(maxProposals, candidates.size))
        for (cand in candidates) {
            if (kept.size >= maxProposals) break
            val suppressed = kept.any { prev ->
                boxIoU(
                    cand.x1,
                    cand.y1,
                    cand.x2,
                    cand.y2,
                    prev.x1,
                    prev.y1,
                    prev.x2,
                    prev.y2,
                ) > iouThreshold
            }
            if (!suppressed) kept.add(cand)
        }
        return kept
    }

    /**
     * Guardrail #3 — Neighbor-aware crop padding: uses `+12%` context margin by default, tightening
     * to `+4%` whenever any other kept proposal overlaps the `+12%` padded box with `IoU > 0.10`.
     */
    fun neighborAwareCropRect(proposals: List<DfineProposal>, index: Int): NormalizedCropRect {
        val target = proposals[index]
        val wide = padBox(target, CROP_MARGIN_WIDE)
        val crowded =
            proposals.indices.any { j ->
                if (j == index) return@any false
                val other = proposals[j]
                boxIoU(
                    wide.x1,
                    wide.y1,
                    wide.x2,
                    wide.y2,
                    other.x1,
                    other.y1,
                    other.x2,
                    other.y2,
                ) > CROP_NEIGHBOR_IOU
            }
        return if (crowded) padBox(target, CROP_MARGIN_TIGHT) else wide
    }

    private fun padBox(proposal: DfineProposal, margin: Float): NormalizedCropRect {
        val w = proposal.x2 - proposal.x1
        val h = proposal.y2 - proposal.y1
        val x1 = (proposal.x1 - w * margin).coerceIn(0f, 1f)
        val y1 = (proposal.y1 - h * margin).coerceIn(0f, 1f)
        val x2 = (proposal.x2 + w * margin).coerceIn(0f, 1f)
        val y2 = (proposal.y2 + h * margin).coerceIn(0f, 1f)
        return NormalizedCropRect(x1, y1, max(x2, x1), max(y2, y1))
    }

    /**
     * Applies all 4 Round-2 production guardrails to classify a single proposal given its
     * L2-normalized SigLIP2 crop embedding, Core word pack, and on-demand sub-pack provider.
     */
    fun classifyProposal(
        proposal: DfineProposal,
        embedding: FloatArray,
        coreLabels: List<String>,
        coreEmbeddings: FloatArray,
        coreIndexByLabel: Map<String, Int>,
        coreToSub: Map<String, String>,
        subPackProvider: (String) -> VisionSubPack?,
        dim: Int = EMBEDDING_DIM,
        personAllowedCoreIndices: IntArray? = null,
    ): ClassifiedProposal? {
        if (!proposal.score.isFinite() || proposal.score < DFINE_MIN_SCORE) return null
        val rawLower = proposal.rawLabel.trim().lowercase(Locale.ROOT)
        val cleanedDfine = cleanDfineLabel(proposal.rawLabel)
        val isPersonLocked = rawLower == "person" && proposal.score >= PERSON_LOCK_DFINE_MIN
        val allowedIndices =
            if (isPersonLocked) {
                personAllowedCoreIndices
                    ?: coreLabels.indices.filter { coreLabels[it] in HUMAN_ROLE_NOUNS }.toIntArray()
            } else {
                null
            }

        val coreTop = topTwoMatches(embedding, coreEmbeddings, coreLabels, dim, allowedIndices)
        val coreLabel = coreTop?.best?.label
        val coreSim = coreTop?.best?.score ?: Float.NEGATIVE_INFINITY

        // Guardrail #2: Proposal floor (drop < 0.42 unless SigLIP2 Core >= 0.130).
        if (proposal.score < PROPOSAL_FLOOR_SOFT && coreSim < PROPOSAL_FLOOR_CORE_RESCUE_SIM) {
            return null
        }

        val isCoarse = rawLower in COARSE_DFINE
        val coreGate = if (isCoarse) CORE_GATE_COARSE else CORE_GATE_DEFAULT
        var coreWins = coreLabel != null && coreSim >= coreGate

        val dfineCoreIdx = coreIndexByLabel[cleanedDfine]
        val dfineCoreSim =
            if (dfineCoreIdx != null) {
                dotProduct(embedding, 0, coreEmbeddings, dfineCoreIdx * dim, dim)
            } else {
                Float.NEGATIVE_INFINITY
            }

        // Guardrail #4: High-confidence D-FINE protection for unambiguous non-coarse classes.
        if (
            coreWins &&
                proposal.score >= HIGH_CONF_DFINE_MIN &&
                !isCoarse &&
                coreLabel != cleanedDfine
        ) {
            val beatsFloor = coreSim >= HIGH_CONF_OVERRIDE_MIN_SIM
            val beatsDfineMargin =
                dfineCoreIdx == null || coreSim >= dfineCoreSim + HIGH_CONF_OVERRIDE_MARGIN
            if (!beatsFloor || !beatsDfineMargin) {
                coreWins = false
            }
        }

        val baseLabel: String
        val baseSim: Float
        var finalPack: String?
        var finalSource: String
        if (coreWins && coreLabel != null) {
            baseLabel = coreLabel
            baseSim = coreSim
            finalPack = "core"
            finalSource = "siglip2_core"
        } else {
            baseLabel = cleanedDfine
            baseSim = if (dfineCoreSim.isFinite()) dfineCoreSim else 0f
            finalPack = null
            finalSource = "dfine"
        }

        // Scoped Core -> Zoom-In hierarchy + hybrid pet rescue for dog/cat.
        val triggerPack =
            when {
                coreWins && coreLabel != null -> coreToSub[coreLabel]
                (rawLower == "dog" || rawLower == "cat") &&
                    proposal.score >= HYBRID_PET_DFINE_MIN -> "animals_nature"
                else -> null
            }

        var finalLabel = baseLabel
        var finalSim = baseSim
        if (triggerPack != null) {
            val subPack = subPackProvider(triggerPack)
            if (subPack != null) {
                val subTop = topTwoMatches(embedding, subPack.embeddings, subPack.labels, dim)
                if (subTop != null) {
                    val subLabel = subTop.best.label
                    val subSim = subTop.best.score
                    val runnerUpGap =
                        if (subTop.secondScore.isFinite()) subSim - subTop.secondScore
                        else Float.POSITIVE_INFINITY
                    if (
                        subLabel != baseLabel &&
                            subSim >= baseSim + SUBPACK_UPGRADE_MARGIN &&
                            subSim >= SUBPACK_UPGRADE_MIN_SIM &&
                            runnerUpGap >= SUBPACK_RUNNER_UP_MARGIN
                    ) {
                        finalLabel = subLabel
                        finalSim = subSim
                        finalPack = triggerPack
                        finalSource = "siglip2_$triggerPack"
                    }
                }
            }
        }

        val scoreInt = computeFinalProposalScore(finalSource, proposal.score, finalSim)

        return ClassifiedProposal(
            label = finalLabel,
            score = scoreInt,
            pack = finalPack,
            source = finalSource,
            similarity = finalSim,
            proposal = proposal,
        )
    }

    private fun computeFinalProposalScore(
        finalSource: String,
        proposalScore: Float,
        finalSim: Float,
    ): Int {
        val rawScore =
            if (finalSource == "dfine") {
                proposalScore * 100f
            } else {
                val simNorm = if (finalSim.isFinite()) (finalSim / 0.20f).coerceIn(0f, 1f) else 0f
                (0.55f * proposalScore + 0.45f * simNorm) * 100f
            }
        return if (rawScore.isFinite()) rawScore.roundToInt().coerceIn(1, 100) else 1
    }
}
