package co.fallsoft.vipi.immersion

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal object AcousticRibbonColors {
    val Mulberry = Color(0xFF873852)
    val Guava = Color(0xFFE08E79)
    val Amber = Color(0xFFE89B2D)
    val Sage = Color(0xFF4D9A6A)
}

private data class HarmonicRibbonSpec(
    val color: Color,
    val frequency: Float,
    val harmonic: Float,
    val phaseOffset: Float,
    val speedMult: Float,
    val amplitudeWeight: Float,
    val baselineOffsetFraction: Float,
    val strokeDp: Float,
    val fillAlphaLight: Float,
    val fillAlphaDark: Float,
    val strokeAlphaLight: Float,
    val strokeAlphaDark: Float,
)

private val FOUR_LIVING_RIBBONS =
    listOf(
        HarmonicRibbonSpec(
            color = AcousticRibbonColors.Mulberry,
            frequency = 1.65f,
            harmonic = 3.1f,
            phaseOffset = 0.0f,
            speedMult = 1.0f,
            amplitudeWeight = 1.00f,
            baselineOffsetFraction = 0.04f,
            strokeDp = 2.6f,
            fillAlphaLight = 0.24f,
            fillAlphaDark = 0.30f,
            strokeAlphaLight = 0.86f,
            strokeAlphaDark = 0.90f,
        ),
        HarmonicRibbonSpec(
            color = AcousticRibbonColors.Guava,
            frequency = 2.05f,
            harmonic = 3.8f,
            phaseOffset = 1.65f,
            speedMult = -1.25f,
            amplitudeWeight = 0.86f,
            baselineOffsetFraction = 0.12f,
            strokeDp = 2.1f,
            fillAlphaLight = 0.22f,
            fillAlphaDark = 0.26f,
            strokeAlphaLight = 0.78f,
            strokeAlphaDark = 0.84f,
        ),
        HarmonicRibbonSpec(
            color = AcousticRibbonColors.Amber,
            frequency = 1.35f,
            harmonic = 2.7f,
            phaseOffset = 3.10f,
            speedMult = 0.82f,
            amplitudeWeight = 0.78f,
            baselineOffsetFraction = -0.02f,
            strokeDp = 1.9f,
            fillAlphaLight = 0.18f,
            fillAlphaDark = 0.24f,
            strokeAlphaLight = 0.74f,
            strokeAlphaDark = 0.82f,
        ),
        HarmonicRibbonSpec(
            color = AcousticRibbonColors.Sage,
            frequency = 2.40f,
            harmonic = 4.3f,
            phaseOffset = 4.55f,
            speedMult = -0.95f,
            amplitudeWeight = 0.70f,
            baselineOffsetFraction = 0.18f,
            strokeDp = 1.75f,
            fillAlphaLight = 0.18f,
            fillAlphaDark = 0.22f,
            strokeAlphaLight = 0.70f,
            strokeAlphaDark = 0.78f,
        ),
    )

/**
 * Full-width living ink-and-watercolor acoustic waveform shared by the morphed bottom practice bar
 * and the `Deep dive` edge-to-edge speak zone.
 *
 * - 4 layered flowing harmonic Bezier ribbons in Mulberry, Guava, Amber, and Sage.
 * - Gentle alive baseline breath even at silence, surging dramatically when [liveRms] rises.
 * - [settled] mode relaxes the ribbons into a calm tinted watercolor edge trace after a verdict.
 */
@Composable
internal fun LivingAcousticWaveform(
    liveRms: Float,
    isDark: Boolean,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
    settled: Boolean = false,
    centerYFraction: Float = 0.56f,
    restingAmplitudeFraction: Float = 0.18f,
    surgeBoost: Float = 1.0f,
    accentOverride: Color? = null,
) {
    val phase =
        if (motionEnabled && !settled) {
            val inf = rememberInfiniteTransition(label = "living-acoustic-waveform")
            val v by
                inf.animateFloat(
                    initialValue = 0f,
                    targetValue = (2.0 * PI).toFloat(),
                    animationSpec = infiniteRepeatable(tween(2900, easing = LinearEasing)),
                    label = "waveform-phase",
                )
            v
        } else {
            0.85f
        }
    val smoothedRms by
        animateFloatAsState(
            targetValue = if (settled) 0f else liveRms.coerceIn(0f, 1f),
            animationSpec =
                if (motionEnabled) {
                    spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
                } else {
                    snap()
                },
            label = "waveform-rms-envelope",
        )
    val clampedRms = smoothedRms.coerceIn(0f, 1f)
    Canvas(modifier = modifier) {
        if (size.width <= 1f || size.height <= 1f) return@Canvas
        val w = size.width
        val h = size.height
        val baseY = h * centerYFraction
        val energy =
            if (settled) {
                0.10f
            } else {
                (restingAmplitudeFraction + clampedRms * 0.48f * surgeBoost).coerceIn(0.10f, 0.54f)
            }
        val ampBase = h * energy
        val steps = 44

        // Faint watercolor under-wash uniting the ribbons into the warm cotton paper.
        if (!settled) {
            val glowColor = accentOverride ?: AcousticRibbonColors.Mulberry
            drawRect(
                brush =
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.38f to glowColor.copy(alpha = if (isDark) 0.10f else 0.06f),
                        1.0f to
                            AcousticRibbonColors.Guava.copy(alpha = if (isDark) 0.18f else 0.13f),
                    )
            )
        }

        // Draw back-to-front so Mulberry & Amber ink crests sit crisply on top.
        for (idx in FOUR_LIVING_RIBBONS.indices.reversed()) {
            val spec = FOUR_LIVING_RIBBONS[idx]
            val tint =
                if (settled && accentOverride != null && idx < 2) accentOverride else spec.color
            val amp = ampBase * spec.amplitudeWeight
            val axisY = baseY + h * spec.baselineOffsetFraction
            val t = phase * spec.speedMult + spec.phaseOffset

            val points =
                List(steps + 1) { s ->
                    val u = s.toFloat() / steps.toFloat()
                    // Smooth taper near the edges so ribbons rise organically across the full width
                    // while still reaching right off both screen edges.
                    val envelope =
                        0.28f + 0.72f * sin(u * PI.toFloat()).let { it * it * 0.55f + it * 0.45f }
                    val primary = sin(u * spec.frequency * 2f * PI.toFloat() + t)
                    val overtone =
                        0.38f * cos(u * spec.harmonic * 2f * PI.toFloat() - t * 1.15f + idx)
                    val swell =
                        if (settled) 0f
                        else clampedRms * 0.34f * sin(u * 5.2f * PI.toFloat() + t * 1.7f)
                    val y =
                        (axisY - (primary * 0.76f + overtone + swell) * amp * envelope).coerceIn(
                            4f,
                            h - 2f,
                        )
                    Offset(u * w, y)
                }

            val crestPath = buildSmoothRibbonPath(points)
            val fillPath =
                Path().apply {
                    addPath(crestPath)
                    lineTo(w, h)
                    lineTo(0f, h)
                    close()
                }
            val fillAlpha =
                (if (isDark) spec.fillAlphaDark else spec.fillAlphaLight) *
                    (if (settled) 0.45f else 0.78f + clampedRms * 0.45f)
            drawPath(
                path = fillPath,
                brush =
                    Brush.verticalGradient(
                        0.0f to tint.copy(alpha = fillAlpha.coerceIn(0f, 0.48f)),
                        1.0f to tint.copy(alpha = (fillAlpha * 0.30f).coerceIn(0f, 0.20f)),
                    ),
            )
            val strokeAlpha =
                (if (isDark) spec.strokeAlphaDark else spec.strokeAlphaLight) *
                    (if (settled) 0.40f else 0.85f + clampedRms * 0.15f)
            drawPath(
                path = crestPath,
                color = tint.copy(alpha = strokeAlpha.coerceIn(0f, 0.96f)),
                style =
                    Stroke(
                        width = (if (settled) spec.strokeDp * 0.65f else spec.strokeDp).dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
            )
        }
    }
}

private fun buildSmoothRibbonPath(pts: List<Offset>): Path {
    val path = Path()
    if (pts.isEmpty()) return path
    path.moveTo(pts[0].x, pts[0].y)
    if (pts.size == 2) {
        path.lineTo(pts[1].x, pts[1].y)
        return path
    }
    for (i in 1 until pts.size) {
        val prev = pts[i - 1]
        val curr = pts[i]
        path.quadraticTo(prev.x, prev.y, (prev.x + curr.x) * 0.5f, (prev.y + curr.y) * 0.5f)
    }
    path.lineTo(pts.last().x, pts.last().y)
    return path
}
