package co.fallsoft.vipi.immersion

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure-JVM layout, line-merging, background-contrast, text-expansion overflow, scene routing, and
 * object-pin coexistence engine for Phase 5B Photo Text OCR Immersion.
 */
object PhotoTextOverlayLayout {
    const val MIN_FONT_SCALE = 0.78f
    const val INLINE_FIT_SCALE_FLOOR = 0.85f
    const val MIN_READABLE_SCREEN_PX = 10f
    const val TEXT_HEAVY_BLOCK_THRESHOLD = 6
    const val TEXT_HEAVY_COVERAGE_THRESHOLD = 0.14f

    private val PRICE_OR_TIME_REGEX = Regex("""^[\d\s.,:/+\-–—€$£¥₩₹%°]+$""")
    private val CHROME_METADATA_REGEX =
        Regex(
            """^(?:@[\w.]+.*|\d{1,2}:\d{2}(?:\s?[AP]M)?|\d+G\s+\d+%|\d[\d,.]*\s*(?:Replies|Reposts|Likes|Views|comments|likes).*|Post(?:\s+your\s+reply)?)$""",
            RegexOption.IGNORE_CASE,
        )

    fun classifyLineRole(line: OcrLineInput): OcrTextRole {
        val trimmed = line.text.trim().replace(Regex("\\s+"), " ")
        if (trimmed.isEmpty()) return OcrTextRole.CHROME_METADATA
        val hasLetter = trimmed.any { Character.isLetter(it) }
        if (!hasLetter || PRICE_OR_TIME_REGEX.matches(trimmed)) {
            return OcrTextRole.PRICE_OR_NUMBER
        }
        if (CHROME_METADATA_REGEX.matches(trimmed)) {
            return OcrTextRole.CHROME_METADATA
        }
        if (trimmed.length <= 2 && trimmed.all { it.isUpperCase() } && line.confidence < 0.75f) {
            return OcrTextRole.CHROME_METADATA
        }
        if (
            trimmed.contains("•") &&
                trimmed.any { it == '@' || it.isDigit() } &&
                line.quad.lineHeight < 22f
        ) {
            return OcrTextRole.CHROME_METADATA
        }
        return OcrTextRole.CONTENT
    }

    /**
     * Groups raw OCR line observations into reading-order blocks, merging wrapped paragraph prose
     * while preserving column gutters, tilted street sign spacing, and menu item-vs-description
     * hierarchy (never merging across price-anchored rows or hard breaks).
     */
    fun mergeLines(lines: List<OcrLineInput>): List<MergedOcrBlock> {
        if (lines.isEmpty()) return emptyList()
        val roles = lines.map(::classifyLineRole)
        val sortedIndices =
            lines.indices.sortedWith(
                compareBy<Int> { (lines[it].quad.topLeft.y / 25f).roundToInt() }
                    .thenBy { lines[it].quad.topLeft.x }
            )

        val priceRows =
            lines.indices.filter { roles[it] == OcrTextRole.PRICE_OR_NUMBER }.map { lines[it] }

        fun hasPriceOnSameRow(line: OcrLineInput): Boolean {
            val cy = line.quad.center.y
            val halfH = line.quad.lineHeight * 0.9f
            return priceRows.any { price ->
                abs(price.quad.center.y - cy) <= halfH &&
                    price.quad.topLeft.x > line.quad.topRight.x
            }
        }

        val used = BooleanArray(lines.size)
        val out = ArrayList<MergedOcrBlock>()
        var blockIdx = 0

        for (i in sortedIndices) {
            if (used[i]) continue
            used[i] = true
            val first = lines[i]
            val role = roles[i]
            val group = mutableListOf(first)

            if (role == OcrTextRole.CONTENT) {
                var currentRightEdge = first.quad.lineWidth
                while (true) {
                    val last = group.last()
                    val lastH = last.quad.lineHeight
                    val lastHasPrice = hasPriceOnSameRow(last)
                    var mergedNext = false

                    for (j in sortedIndices) {
                        if (used[j] || roles[j] != OcrTextRole.CONTENT) continue
                        val cand = lines[j]
                        if (hasPriceOnSameRow(cand)) continue

                        val perpGap = last.quad.perpendicularGapTo(cand.quad)
                        val heightRatio = cand.quad.lineHeight / lastH
                        val angleDiff = abs(cand.quad.tiltAngleDegrees - last.quad.tiltAngleDegrees)
                        val leftDiff = abs(cand.quad.topLeft.x - group.first().quad.topLeft.x)
                        val rightDiff = abs(cand.quad.topRight.x - group.first().quad.topRight.x)
                        val xOverlap =
                            min(last.quad.axisAlignedBounds.x2, cand.quad.axisAlignedBounds.x2) -
                                max(last.quad.axisAlignedBounds.x1, cand.quad.axisAlignedBounds.x1)
                        val minW = min(last.quad.lineWidth, cand.quad.lineWidth)

                        val maxGap = lastH * 0.65f
                        val minGap = -lastH * 0.15f
                        val aligned = leftDiff <= 38f || rightDiff <= 38f
                        val tightWrap = perpGap <= lastH * 0.35f
                        val heightCompatible =
                            if (tightWrap) heightRatio in 0.72f..1.38f
                            else heightRatio in 0.78f..1.28f
                        val geometryCompatible =
                            perpGap in minGap..maxGap &&
                                heightCompatible &&
                                angleDiff <= 8f &&
                                aligned &&
                                xOverlap >= minW * 0.30f

                        if (!geometryCompatible) continue

                        val lastTrim = last.text.trim()
                        val terminalPunct =
                            lastTrim.lastOrNull() in setOf('.', '!', '?', '。', '！', '？')
                        if (terminalPunct && perpGap > lastH * 0.35f) continue
                        if (lastHasPrice) continue
                        if (
                            last.quad.lineWidth < cand.quad.lineWidth * 0.85f && heightRatio < 0.94f
                        ) {
                            continue
                        }
                        val firstWordLen =
                            cand.text
                                .trim()
                                .takeWhile { !it.isWhitespace() }
                                .length
                                .coerceAtLeast(2)
                        val estCharW =
                            cand.quad.lineWidth / cand.text.trim().length.coerceAtLeast(1)
                        val estFirstWordW = firstWordLen * estCharW
                        if (
                            group.size >= 2 &&
                                last.quad.lineWidth + estFirstWordW * 1.15f <
                                    currentRightEdge * 0.90f
                        ) {
                            continue
                        }

                        group.add(cand)
                        used[j] = true
                        currentRightEdge = max(currentRightEdge, cand.quad.lineWidth)
                        mergedNext = true
                        break
                    }
                    if (!mergedNext) break
                }
            }

            val minX = group.minOf { it.box.x1 }
            val minY = group.minOf { it.box.y1 }
            val maxX = group.maxOf { it.box.x2 }
            val maxY = group.maxOf { it.box.y2 }
            val combinedQuad =
                if (group.size == 1) {
                    group.first().quad
                } else {
                    OcrQuad.fromAxisAligned(
                        minX.toFloat(),
                        minY.toFloat(),
                        maxX.toFloat(),
                        maxY.toFloat(),
                    )
                }
            out.add(
                MergedOcrBlock(
                    id = "ocr-blk-${blockIdx++}",
                    text = group.joinToString(" ") { it.text.trim() },
                    role = role,
                    lineCount = group.size,
                    confidence = group.map { it.confidence }.average().toFloat(),
                    quad = combinedQuad,
                    bounds = PhotoVisionBox(minX, minY, maxX, maxY),
                    averageLineHeightNorm = group.map { it.quad.lineHeight }.average().toFloat(),
                    script = group.firstNotNullOfOrNull { it.script },
                )
            )
        }
        return out
    }

    /** Evaluates background sample statistics from ARGB border pixels around a text quad. */
    fun analyzeBackgroundSamples(argbSamples: IntArray): BackgroundSampleStats {
        if (argbSamples.isEmpty()) {
            return BackgroundSampleStats(
                medianRgb = 0xFF141418.toInt(),
                medianLuminance = 0.01f,
                luminanceStdDev = 0f,
                luminanceIqr = 0f,
                luminanceRange = 0f,
            )
        }
        val rs = IntArray(argbSamples.size)
        val gs = IntArray(argbSamples.size)
        val bs = IntArray(argbSamples.size)
        val lums = FloatArray(argbSamples.size)
        for (i in argbSamples.indices) {
            val c = argbSamples[i]
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            rs[i] = r
            gs[i] = g
            bs[i] = b
            lums[i] = relativeLuminance(r, g, b)
        }
        rs.sort()
        gs.sort()
        bs.sort()
        lums.sort()
        val mid = argbSamples.size / 2
        val medR = rs[mid]
        val medG = gs[mid]
        val medB = bs[mid]
        val medLum = relativeLuminance(medR, medG, medB)
        val q25 = lums[(argbSamples.size * 0.25f).toInt().coerceIn(0, lums.lastIndex)]
        val q75 = lums[(argbSamples.size * 0.75f).toInt().coerceIn(0, lums.lastIndex)]
        val meanLum = lums.average().toFloat()
        var sumSq = 0.0
        for (l in lums) {
            val d = l - meanLum
            sumSq += d * d
        }
        val std = kotlin.math.sqrt(sumSq / lums.size).toFloat()
        val rgb = (0xFF shl 24) or (medR shl 16) or (medG shl 8) or medB
        return BackgroundSampleStats(
            medianRgb = rgb,
            medianLuminance = medLum,
            luminanceStdDev = std,
            luminanceIqr = q75 - q25,
            luminanceRange = lums.last() - lums.first(),
        )
    }

    /** Picks a WCAG-AA-safe card style without painting solid patches onto busy memes/photos. */
    fun chooseOverlayStyle(
        stats: BackgroundSampleStats,
        isMemeCaption: Boolean = false,
    ): OverlayAppearance {
        if (isMemeCaption && stats.isHeterogeneous) {
            val scrim = 0xCF141418.toInt()
            return OverlayAppearance(
                style = OverlayRenderStyle.MINIMAL_OUTLINE_OR_PEEK,
                backdropArgb = scrim,
                inkArgb = 0xFFFFFFFF.toInt(),
                contrastRatio = contrastRatio(0.01f, 1.0f),
            )
        }
        if (stats.isHeterogeneous) {
            val frosted = 0xD1141418.toInt()
            return OverlayAppearance(
                style = OverlayRenderStyle.FROSTED_TRANSLUCENT_PILL,
                backdropArgb = frosted,
                inkArgb = 0xFFFFFFFF.toInt(),
                contrastRatio = contrastRatio(0.01f, 1.0f),
            )
        }
        val whiteContrast = contrastRatio(stats.medianLuminance, 1.0f)
        val darkInk = 0xFF141418.toInt()
        val darkContrast = contrastRatio(stats.medianLuminance, relativeLuminance(0x14, 0x14, 0x18))
        val (ink, ratio) =
            if (whiteContrast >= darkContrast) 0xFFFFFFFF.toInt() to whiteContrast
            else darkInk to darkContrast
        val matchedBackdrop = (0xF0 shl 24) or (stats.medianRgb and 0x00FFFFFF)
        return OverlayAppearance(
            style = OverlayRenderStyle.IN_PLACE_MATCHED_CARD,
            backdropArgb = matchedBackdrop,
            inkArgb = ink,
            contrastRatio = ratio,
        )
    }

    /**
     * Checks whether a translated string expanding by [expansionRatios] fits cleanly inside
     * horizontal & vertical slack before colliding with neighboring columns, prices, or lines.
     */
    fun solveTextExpansionLayout(
        blocks: List<MergedOcrBlock>,
        expansionRatios: Map<String, Float>,
        viewportImageWidthPx: Float,
        viewportImageHeightPx: Float,
        minFontScale: Float = MIN_FONT_SCALE,
        minReadablePx: Float = MIN_READABLE_SCREEN_PX,
    ): List<ExpansionFitResult> {
        val contentBlocks = blocks.filter { it.role == OcrTextRole.CONTENT }
        return contentBlocks.map { block ->
            val ratio = expansionRatios[block.id] ?: 1.0f
            val bw = block.bounds.width.toFloat().coerceAtLeast(1f)
            val bh = block.bounds.height.toFloat().coerceAtLeast(1f)
            val lineH = block.averageLineHeightNorm.coerceAtLeast(1f)
            val lineCount = block.lineCount.coerceAtLeast(1)

            var rightLimit = 980f
            for (other in blocks) {
                if (other.id == block.id) continue
                val yOverlap =
                    min(block.bounds.y2, other.bounds.y2) - max(block.bounds.y1, other.bounds.y1)
                if (yOverlap > 0 && other.bounds.x1 > block.bounds.x1) {
                    rightLimit = min(rightLimit, other.bounds.x1 - 8f)
                }
            }
            val availW = max(bw, rightLimit - block.bounds.x1.toFloat())

            var bottomLimit = 980f
            for (other in blocks) {
                if (other.id == block.id) continue
                val xOverlap =
                    min(block.bounds.x1 + availW, other.bounds.x2.toFloat()) -
                        max(block.bounds.x1.toFloat(), other.bounds.x1.toFloat())
                if (xOverlap > 0f && other.bounds.y1 >= block.bounds.y2 - 4) {
                    bottomLimit = min(bottomLimit, other.bounds.y1 - 4f)
                }
            }
            val availH = max(bh, bottomLimit - block.bounds.y1.toFloat())

            val requiredW = bw * ratio
            val exactScale = (availW / requiredW).coerceAtMost(1.0f)
            val renderedLinePxAtScale = { s: Float -> (lineH / 1000f) * viewportImageHeightPx * s }

            when {
                exactScale >= INLINE_FIT_SCALE_FLOOR -> {
                    ExpansionFitResult(
                        blockId = block.id,
                        status = ExpansionFitStatus.FITS_INLINE,
                        fontScale = exactScale,
                        renderedLines = lineCount,
                        availableWidthNorm = availW,
                        availableHeightNorm = availH,
                        requiredWidthAtUnity = requiredW,
                        readableOnScreen = renderedLinePxAtScale(exactScale) >= minReadablePx,
                    )
                }
                exactScale >= minFontScale -> {
                    ExpansionFitResult(
                        blockId = block.id,
                        status = ExpansionFitStatus.SHRUNK_TO_FIT,
                        fontScale = exactScale,
                        renderedLines = lineCount,
                        availableWidthNorm = availW,
                        availableHeightNorm = availH,
                        requiredWidthAtUnity = requiredW,
                        readableOnScreen = renderedLinePxAtScale(exactScale) >= minReadablePx,
                    )
                }
                else -> {
                    val totalLinearW = bw * lineCount * ratio * minFontScale
                    val neededLines = ceil(totalLinearW / availW).toInt().coerceAtLeast(lineCount)
                    val neededH = neededLines * lineH * minFontScale * 1.05f
                    val readable = renderedLinePxAtScale(minFontScale) >= minReadablePx
                    val status =
                        if (neededH <= availH + 1f && readable) {
                            ExpansionFitStatus.WRAPPED_IN_SLACK
                        } else {
                            ExpansionFitStatus.OVERFLOW_COLLISION
                        }
                    ExpansionFitResult(
                        blockId = block.id,
                        status = status,
                        fontScale = minFontScale,
                        renderedLines = neededLines,
                        availableWidthNorm = availW,
                        availableHeightNorm = availH,
                        requiredWidthAtUnity = requiredW,
                        readableOnScreen = readable,
                    )
                }
            }
        }
    }

    /** Classifies the photo to decide whether OCR suppresses or coexists with object pins. */
    fun classifyPhotoScene(
        blocks: List<MergedOcrBlock>,
        objectTags: List<PhotoVisionTag>,
    ): PhotoSceneMode {
        val contentBlocks = blocks.filter { it.role == OcrTextRole.CONTENT }
        if (contentBlocks.isEmpty()) return PhotoSceneMode.OBJECT_ONLY

        val totalCoverage =
            contentBlocks.sumOf { (it.bounds.area.toDouble() / 1_000_000.0) }.toFloat()

        val allEdgeCaptions =
            contentBlocks.size in 1..4 &&
                contentBlocks.all {
                    it.bounds.width >= 350 && (it.bounds.y2 <= 280 || it.bounds.y1 >= 720)
                }
        if (allEdgeCaptions) return PhotoSceneMode.MEME_OR_CAPTIONED_PHOTO

        if (
            contentBlocks.size >= TEXT_HEAVY_BLOCK_THRESHOLD ||
                totalCoverage >= TEXT_HEAVY_COVERAGE_THRESHOLD
        ) {
            return PhotoSceneMode.TEXT_DOCUMENT_OR_SCREENSHOT
        }
        return if (objectTags.isNotEmpty()) PhotoSceneMode.MIXED_PHOTO
        else PhotoSceneMode.TEXT_DOCUMENT_OR_SCREENSHOT
    }

    /** Computes full scene classification, expansion fits, card styles, and presentation route. */
    fun planScenePresentation(
        blocks: List<MergedOcrBlock>,
        expansionRatios: Map<String, Float>,
        backgroundStatsByBlockId: Map<String, BackgroundSampleStats>,
        viewportImageWidthPx: Float,
        viewportImageHeightPx: Float,
        objectTags: List<PhotoVisionTag> = emptyList(),
    ): PhotoTextScenePlan {
        val contentBlocks = blocks.filter { it.role == OcrTextRole.CONTENT }
        val sceneMode = classifyPhotoScene(blocks, objectTags)
        val fits =
            solveTextExpansionLayout(
                blocks = blocks,
                expansionRatios = expansionRatios,
                viewportImageWidthPx = viewportImageWidthPx,
                viewportImageHeightPx = viewportImageHeightPx,
            )
        val presentationMode =
            PhotoTextSceneRouter.routePresentationMode(
                sceneMode = sceneMode,
                contentBlocks = contentBlocks,
                fits = fits,
                backgroundStatsByBlockId = backgroundStatsByBlockId,
            )
        val isMeme = presentationMode == PhotoTextPresentationMode.PEEK_CAPTION
        val appearances = contentBlocks.associate { blk ->
            val stats = backgroundStatsByBlockId[blk.id] ?: analyzeBackgroundSamples(IntArray(0))
            blk.id to chooseOverlayStyle(stats, isMemeCaption = isMeme)
        }
        return PhotoTextScenePlan(
            sceneMode = sceneMode,
            presentationMode = presentationMode,
            contentBlocks = contentBlocks,
            fitsByBlockId = fits.associateBy { it.blockId },
            appearancesByBlockId = appearances,
            overflowCount = fits.count { it.status == ExpansionFitStatus.OVERFLOW_COLLISION },
            unreadableCount = fits.count { !it.readableOnScreen },
        )
    }

    /** Delegates object-pin coexistence resolution to [PhotoTextSceneRouter.resolveCoexistence]. */
    fun resolveCoexistence(
        blocks: List<MergedOcrBlock>,
        objectTags: List<PhotoVisionTag>,
        transform: PhotoViewportTransform,
        safeBounds: ViewportRect,
        pinSpacing: Float = 8f,
        measuredSizes: Map<String, Pair<Float, Float>> = emptyMap(),
    ): CoexistencePlan =
        PhotoTextSceneRouter.resolveCoexistence(
            blocks = blocks,
            objectTags = objectTags,
            transform = transform,
            safeBounds = safeBounds,
            pinSpacing = pinSpacing,
            measuredSizes = measuredSizes,
        )

    /** Returns whether an OCR block is large enough to render legibly at current viewport zoom. */
    fun isBlockReadableAtZoom(
        block: MergedOcrBlock,
        transform: PhotoViewportTransform,
        minScreenLineHeightPx: Float = MIN_READABLE_SCREEN_PX,
    ): Boolean {
        val fitted =
            PhotoVisionLayout.fittedImageRect(
                transform.containerWidth,
                transform.containerHeight,
                transform.imageWidth,
                transform.imageHeight,
            )
        if (fitted.height <= 0f) return false
        val renderedPx = (block.averageLineHeightNorm / 1000f) * fitted.height * transform.scale
        return renderedPx >= minScreenLineHeightPx
    }

    internal fun relativeLuminance(r: Int, g: Int, b: Int): Float {
        fun lin(c: Int): Float {
            val s = c / 255f
            return if (s <= 0.03928f) s / 12.92f else ((s + 0.055f) / 1.055f).pow(2.4f)
        }
        return 0.2126f * lin(r) + 0.7152f * lin(g) + 0.0722f * lin(b)
    }

    internal fun contrastRatio(l1: Float, l2: Float): Float {
        val hi = max(l1, l2)
        val lo = min(l1, l2)
        return (hi + 0.05f) / (lo + 0.05f)
    }
}
