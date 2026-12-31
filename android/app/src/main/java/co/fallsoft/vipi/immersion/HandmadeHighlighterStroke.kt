package co.fallsoft.vipi.immersion

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import kotlin.math.max

internal enum class HighlighterKind {
    POLISH,
    CLEAR,
}

internal data class HighlighterPalette(
    val washColor: Color,
    val coreColor: Color,
    val edgeColor: Color,
    val grainColor: Color,
)

internal object HandmadeHighlighterColors {
    // Rich goldenrod / ochre / amber focus highlight — unmistakable on cotton paper and dark ink.
    private val PolishWashLight = Color(0xFFF4AD32)
    private val PolishCoreLight = Color(0xFFE5921A)
    private val PolishEdgeLight = Color(0xFFC9750A)
    private val PolishWashDark = Color(0xFFEBA534)
    private val PolishCoreDark = Color(0xFFC97B18)
    private val PolishEdgeDark = Color(0xFFF5BE58)

    // Rich botanical watercolor sage for clear spoken phrases/words.
    private val ClearWashLight = Color(0xFF63AF82)
    private val ClearCoreLight = Color(0xFF4D9A6A)
    private val ClearEdgeLight = Color(0xFF367C52)
    private val ClearWashDark = Color(0xFF5BA87B)
    private val ClearCoreDark = Color(0xFF4D9A6A)
    private val ClearEdgeDark = Color(0xFF7EC99C)

    val PolishInkLight = Color(0xFF1D1206)
    val PolishInkDark = Color(0xFFFFF8EC)

    fun palette(
        kind: HighlighterKind,
        isDark: Boolean,
        emphasis: Float = 1f,
    ): HighlighterPalette =
        when (kind) {
            HighlighterKind.POLISH ->
                if (isDark) {
                    HighlighterPalette(
                        washColor =
                            PolishWashDark.copy(alpha = (0.44f * emphasis).coerceIn(0f, 1f)),
                        coreColor =
                            PolishCoreDark.copy(alpha = (0.42f * emphasis).coerceIn(0f, 1f)),
                        edgeColor =
                            PolishEdgeDark.copy(alpha = (0.30f * emphasis).coerceIn(0f, 1f)),
                        grainColor =
                            PolishWashDark.copy(alpha = (0.18f * emphasis).coerceIn(0f, 1f)),
                    )
                } else {
                    HighlighterPalette(
                        washColor =
                            PolishWashLight.copy(alpha = (0.50f * emphasis).coerceIn(0f, 1f)),
                        coreColor =
                            PolishCoreLight.copy(alpha = (0.38f * emphasis).coerceIn(0f, 1f)),
                        edgeColor =
                            PolishEdgeLight.copy(alpha = (0.28f * emphasis).coerceIn(0f, 1f)),
                        grainColor =
                            PolishEdgeLight.copy(alpha = (0.15f * emphasis).coerceIn(0f, 1f)),
                    )
                }
            HighlighterKind.CLEAR ->
                if (isDark) {
                    HighlighterPalette(
                        washColor = ClearWashDark.copy(alpha = (0.34f * emphasis).coerceIn(0f, 1f)),
                        coreColor = ClearCoreDark.copy(alpha = (0.28f * emphasis).coerceIn(0f, 1f)),
                        edgeColor = ClearEdgeDark.copy(alpha = (0.20f * emphasis).coerceIn(0f, 1f)),
                        grainColor =
                            ClearEdgeDark.copy(alpha = (0.12f * emphasis).coerceIn(0f, 1f)),
                    )
                } else {
                    HighlighterPalette(
                        washColor =
                            ClearWashLight.copy(alpha = (0.36f * emphasis).coerceIn(0f, 1f)),
                        coreColor =
                            ClearCoreLight.copy(alpha = (0.26f * emphasis).coerceIn(0f, 1f)),
                        edgeColor =
                            ClearEdgeLight.copy(alpha = (0.20f * emphasis).coerceIn(0f, 1f)),
                        grainColor =
                            ClearEdgeLight.copy(alpha = (0.11f * emphasis).coerceIn(0f, 1f)),
                    )
                }
        }

    fun inkArgb(kind: HighlighterKind, isDark: Boolean, fallbackArgb: Int): Int =
        if (kind == HighlighterKind.POLISH) {
            if (isDark) 0xFFFFF8EC.toInt() else 0xFF1D1206.toInt()
        } else {
            fallbackArgb
        }
}

/** Deterministic integer-avalanche PRNG so every word keeps a steady organic brush stroke. */
private class StrokePrng(seed: Int) {
    private var state: Int = seed xor 0x9E3779B9.toInt()

    fun nextUnit(): Float {
        state += 0x6D2B79F5
        var t = state
        t = (t xor (t ushr 15)) * (t or 1)
        t = t xor (t + (t xor (t ushr 7)) * (t or 61))
        val bits = (t xor (t ushr 14)) ushr 8
        return (bits and 0x00FF_FFFF) / 16_777_216f
    }

    fun range(lo: Float, hi: Float): Float = lo + (hi - lo) * nextUnit()
}

internal fun highlighterSeed(text: String, index: Int): Int = text.hashCode() * 31 + index

/**
 * Draws a bespoke 2-pass handmade chisel-tip marker / watercolor brush stroke behind text:
 * - Deterministic per-word seed (steady, zero flicker, unique per word).
 * - Slight organic tilt (`-1.2°` to `+1.2°`) with angled chisel-tip ends.
 * - Pass 1: broader soft watercolor bleed wash with subtly wavy quadratic Bezier edges.
 * - Pass 2: tighter, gently offset/divergent core stroke + faint brush grain & pooled bottom edge.
 */
internal fun DrawScope.drawHandmadeHighlighterStroke(
    rect: Rect,
    seed: Int,
    kind: HighlighterKind,
    isDark: Boolean,
    emphasis: Float = 1f,
    revealProgress: Float = 1f,
) {
    if (rect.width <= 1f || rect.height <= 1f || revealProgress <= 0.005f) return
    val d = density
    val prng = StrokePrng(seed)
    val isPolish = kind == HighlighterKind.POLISH
    val colors = HandmadeHighlighterColors.palette(kind, isDark, emphasis)

    // Keep rotation subtle (-1.2° to +1.2°) so strokes feel hand-swiped without skewing reading.
    val tiltDeg = prng.range(-1.2f, 1.2f)
    val coreTiltDelta = prng.range(-0.48f, 0.48f)

    // Angled chisel tip slant: nib tilts smoothly across the paper on left & right ends.
    val padX = (if (isPolish) 3.6f else 2.8f) * d
    val padTop = (if (isPolish) 1.6f else 1.2f) * d
    val padBottom = (if (isPolish) 2.6f else 1.8f) * d
    val left = rect.left - padX
    val right = rect.right + padX
    val top = rect.top - padTop
    val bottom = rect.bottom + padBottom
    val slantLeft = prng.range(2.6f, 5.4f) * d
    val slantRight = prng.range(2.8f, 5.8f) * d

    val pass1 =
        buildWavyChiselPath(
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            slantLeft = slantLeft,
            slantRight = slantRight,
            wobblePx = (if (isPolish) 1.6f else 1.25f) * d,
            segments = max(3, ((right - left) / (34f * d)).toInt().coerceAtMost(7)),
            prng = prng,
        )

    // Pass 2: tighter, slightly offset and path-divergent inner core stroke.
    val coreInsetY = (bottom - top) * prng.range(0.08f, 0.14f)
    val coreOffsetX = prng.range(-1.4f, 1.4f) * d
    val coreOffsetY = prng.range(-0.7f, 1.1f) * d
    val pass2 =
        buildWavyChiselPath(
            left = left + prng.range(1.2f, 3.0f) * d + coreOffsetX,
            top = top + coreInsetY + coreOffsetY,
            right = right - prng.range(1.2f, 3.2f) * d + coreOffsetX,
            bottom = bottom - coreInsetY * 0.55f + coreOffsetY,
            slantLeft = slantLeft * prng.range(0.75f, 1.15f),
            slantRight = slantRight * prng.range(0.75f, 1.15f),
            wobblePx = (if (isPolish) 1.35f else 1.0f) * d,
            segments = max(3, ((right - left) / (38f * d)).toInt().coerceAtMost(6)),
            prng = prng,
        )

    val center = Offset(rect.center.x, rect.center.y)
    val clampedReveal = revealProgress.coerceIn(0f, 1f)
    val drawStrokeBody: DrawScope.() -> Unit = {
        drawPath(path = pass1, color = colors.washColor)
        withTransform({ rotate(degrees = coreTiltDelta, pivot = center) }) {
            drawPath(path = pass2, color = colors.coreColor)
        }
        drawPooledPigmentEdge(
            left = left + slantLeft * 0.1f,
            right = right - slantRight * 0.08f,
            bottom = bottom,
            strokePx = (if (isPolish) 2.2f else 1.25f) * d,
            wobblePx = (if (isPolish) 0.9f else 0.65f) * d,
            color = colors.edgeColor,
            prng = prng,
        )
        drawDryBrushGrain(
            left = left + 3f * d,
            right = right - 3f * d,
            top = top + 2f * d,
            bottom = bottom - 2.5f * d,
            strokePx = 0.9f * d,
            color = colors.grainColor,
            count = if (isPolish) 3 else 2,
            prng = prng,
        )
    }
    withTransform({ rotate(degrees = tiltDeg, pivot = center) }) {
        if (clampedReveal < 0.999f) {
            val bleed = max(slantLeft, slantRight) + 3f * d
            val clipLeft = left - bleed
            val clipRight = clipLeft + (right + bleed - clipLeft) * clampedReveal
            clipRect(
                left = clipLeft,
                top = top - 8f * d,
                right = clipRight,
                bottom = bottom + 8f * d,
            ) {
                drawStrokeBody()
            }
        } else {
            drawStrokeBody()
        }
    }
}

private fun buildWavyChiselPath(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    slantLeft: Float,
    slantRight: Float,
    wobblePx: Float,
    segments: Int,
    prng: StrokePrng,
): Path {
    val tl = Offset(left + slantLeft, top + prng.range(-wobblePx * 0.6f, wobblePx * 0.5f))
    val tr = Offset(right + slantRight * 0.45f, top + prng.range(-wobblePx * 0.6f, wobblePx * 0.6f))
    val br =
        Offset(right - slantRight * 0.55f, bottom + prng.range(-wobblePx * 0.5f, wobblePx * 0.7f))
    val bl = Offset(left - slantLeft * 0.2f, bottom + prng.range(-wobblePx * 0.5f, wobblePx * 0.7f))

    return Path().apply {
        moveTo(tl.x, tl.y)
        val topSpan = tr.x - tl.x
        var prevX = tl.x
        var prevY = tl.y
        for (i in 1..segments) {
            val frac = i.toFloat() / segments.toFloat()
            val endX = tl.x + topSpan * frac
            val endY =
                if (i == segments) tr.y
                else tl.y + (tr.y - tl.y) * frac + prng.range(-wobblePx, wobblePx)
            val ctrlX = (prevX + endX) * 0.5f
            val ctrlY = (prevY + endY) * 0.5f + prng.range(-wobblePx, wobblePx)
            quadraticTo(ctrlX, ctrlY, endX, endY)
            prevX = endX
            prevY = endY
        }
        // Right chisel nib edge with subtle hand curl.
        quadraticTo(
            (tr.x + br.x) * 0.5f + prng.range(-wobblePx * 0.4f, wobblePx * 0.8f),
            (tr.y + br.y) * 0.5f,
            br.x,
            br.y,
        )
        // Organic wavy bottom edge sweeping back right-to-left.
        val botSpan = bl.x - br.x
        prevX = br.x
        prevY = br.y
        for (i in 1..segments) {
            val frac = i.toFloat() / segments.toFloat()
            val endX = br.x + botSpan * frac
            val endY =
                if (i == segments) bl.y
                else br.y + (bl.y - br.y) * frac + prng.range(-wobblePx, wobblePx)
            val ctrlX = (prevX + endX) * 0.5f
            val ctrlY = (prevY + endY) * 0.5f + prng.range(-wobblePx, wobblePx)
            quadraticTo(ctrlX, ctrlY, endX, endY)
            prevX = endX
            prevY = endY
        }
        // Left chisel nib edge closing cleanly.
        quadraticTo(
            (bl.x + tl.x) * 0.5f - prng.range(0f, wobblePx * 0.7f),
            (bl.y + tl.y) * 0.5f,
            tl.x,
            tl.y,
        )
        close()
    }
}

private fun DrawScope.drawPooledPigmentEdge(
    left: Float,
    right: Float,
    bottom: Float,
    strokePx: Float,
    wobblePx: Float,
    color: Color,
    prng: StrokePrng,
) {
    val span = right - left
    if (span <= 2f) return
    val y0 = bottom - strokePx * 0.45f + prng.range(-wobblePx * 0.5f, wobblePx * 0.4f)
    val y1 = bottom - strokePx * 0.40f + prng.range(-wobblePx * 0.5f, wobblePx * 0.4f)
    val y2 = bottom - strokePx * 0.55f + prng.range(-wobblePx * 0.4f, wobblePx * 0.5f)
    val path =
        Path().apply {
            moveTo(left, y0)
            quadraticTo(left + span * 0.34f, y1 + wobblePx * 0.4f, left + span * 0.55f, y1)
            quadraticTo(left + span * 0.78f, y2 - wobblePx * 0.3f, right, y2)
        }
    drawPath(path = path, color = color, style = Stroke(width = strokePx, cap = StrokeCap.Round))
}

private fun DrawScope.drawDryBrushGrain(
    left: Float,
    right: Float,
    top: Float,
    bottom: Float,
    strokePx: Float,
    color: Color,
    count: Int,
    prng: StrokePrng,
) {
    val span = right - left
    val h = bottom - top
    if (span <= 8f || h <= 4f) return
    repeat(count) {
        val startFrac = prng.range(0.02f, 0.25f)
        val endFrac = prng.range(0.68f, 0.98f)
        val yBase = top + h * prng.range(0.18f, 0.84f)
        val yEnd = yBase + prng.range(-1.4f, 1.4f)
        val x0 = left + span * startFrac
        val x1 = left + span * endFrac
        val path =
            Path().apply {
                moveTo(x0, yBase)
                quadraticTo(
                    (x0 + x1) * 0.5f,
                    (yBase + yEnd) * 0.5f + prng.range(-1.2f, 1.2f),
                    x1,
                    yEnd,
                )
            }
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
    }
}

internal data class VoiceMirrorInlineSpan(
    val charRange: IntRange,
    val word: PronunciationV3Core.WordFeedback,
    val kind: HighlighterKind,
    val seed: Int,
)

internal data class InlineHighlighterRun(
    val rect: Rect,
    val seed: Int,
    val kind: HighlighterKind,
)

/**
 * Matches [wordStatuses] sequentially onto [displayed] (ignoring optional Unicode FSI/PDI bidi
 * isolate chars and falling back to case-insensitive search so accents/punctuation match cleanly).
 */
internal fun mapWordStatusesToDisplayed(
    displayed: String,
    wordStatuses: List<PronunciationV3Core.WordFeedback>,
): List<VoiceMirrorInlineSpan> {
    if (displayed.isEmpty() || wordStatuses.isEmpty()) return emptyList()
    val result = ArrayList<VoiceMirrorInlineSpan>(wordStatuses.size)
    var cursor = 0
    wordStatuses.forEachIndexed { idx, wf ->
        val needle = wf.text.trim()
        if (needle.isEmpty()) return@forEachIndexed
        val kind =
            when (wf.status) {
                PronunciationV3Core.WordVisualStatus.POLISH -> HighlighterKind.POLISH
                PronunciationV3Core.WordVisualStatus.CLEAR -> HighlighterKind.CLEAR
                PronunciationV3Core.WordVisualStatus.NEUTRAL -> return@forEachIndexed
            }
        var found = findIgnoreBidi(displayed, needle, cursor, ignoreCase = false)
        if (found == null) {
            found = findIgnoreBidi(displayed, needle, cursor, ignoreCase = true)
        }
        if (found != null) {
            result.add(
                VoiceMirrorInlineSpan(
                    charRange = found,
                    word = wf,
                    kind = kind,
                    seed = highlighterSeed(needle, idx),
                )
            )
            cursor = (found.last + 1).coerceAtMost(displayed.length)
        }
    }
    return result
}

private fun findIgnoreBidi(
    haystack: String,
    needle: String,
    startIndex: Int,
    ignoreCase: Boolean,
): IntRange? {
    var i = startIndex
    while (i < haystack.length) {
        if (isBidiIsolate(haystack[i])) {
            i++
            continue
        }
        var h = i
        var n = 0
        while (h < haystack.length && n < needle.length) {
            val hc = haystack[h]
            if (isBidiIsolate(hc)) {
                h++
                continue
            }
            val nc = needle[n]
            val same = if (ignoreCase) hc.equals(nc, ignoreCase = true) else hc == nc
            if (!same) break
            h++
            n++
        }
        if (n == needle.length && h > i) return i until h
        i++
    }
    return null
}

private fun isBidiIsolate(c: Char): Boolean =
    c == ImmersionBidiText.FSI || c == ImmersionBidiText.PDI
