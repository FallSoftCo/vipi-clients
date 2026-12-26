package co.fallsoft.vipi.horizon

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private const val WATERCOLOR_SKY_AGSL =
    """
    uniform float2 uResolution;
    uniform float4 uZenith;
    uniform float4 uUpperMid;
    uniform float4 uLowerMid;
    uniform float4 uHorizon;
    uniform float4 uBloomA;
    uniform float4 uBloomB;
    uniform float uGrainAlpha;
    uniform float uTimePhase;
    float hash21(float2 p) {
        p = fract(p * float2(123.34, 456.21));
        p += dot(p, p + 45.32);
        return fract(p.x * p.y);
    }
    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(uResolution, float2(1.0));
        float3 col = mix(uZenith.rgb, uUpperMid.rgb, smoothstep(0.0, 0.36, uv.y));
        col = mix(col, uLowerMid.rgb, smoothstep(0.32, 0.68, uv.y));
        col = mix(col, uHorizon.rgb, smoothstep(0.64, 1.0, uv.y));
        float wobble = sin(uv.x * 5.2 + uTimePhase * 6.28318) * 0.03;
        float dA = length((uv - float2(0.20, 0.22 + wobble)) * float2(1.0, 1.18));
        col = mix(col, uBloomA.rgb, smoothstep(0.56, 0.0, dA) * uBloomA.a);
        float dB = length((uv - float2(0.60, 0.18 - wobble * 0.6)) * float2(0.95, 1.2));
        col = mix(col, uBloomB.rgb, smoothstep(0.60, 0.0, dB) * uBloomB.a);
        float grain = (hash21(floor(fragCoord * 0.72)) - 0.5) * uGrainAlpha * 1.9;
        return half4(clamp(col + grain, 0.0, 1.0), 1.0);
    }
    """

@Composable
fun rememberWatercolorSkyShaderBrush(layout: HorizonSceneLayout, phase: Float): ShaderBrush? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    val shader =
        remember {
            try {
                RuntimeShader(WATERCOLOR_SKY_AGSL)
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: UnsatisfiedLinkError) {
                null
            }
        } ?: return null
    val wash = layout.skyWash
    val atmo =
        remember(wash.phase, wash.isSanctuaryDesaturated) {
            HorizonArchitectureCatalog.atmosphereFor(wash.phase, false, wash.isSanctuaryDesaturated)
        }
    return remember(wash, phase, layout.canvasWidthPt, layout.canvasHeightPt) {
        val z = Color(wash.zenithArgb)
        val u = Color(wash.upperMidArgb)
        val l = Color(wash.lowerMidArgb)
        val h = Color(wash.horizonGlowArgb)
        val bA = Color(atmo.blooms[0].colorArgb)
        val bB = Color(atmo.blooms[1].colorArgb)
        shader.setFloatUniform(
            "uResolution",
            layout.canvasWidthPt.coerceAtLeast(1f) * 3f,
            layout.canvasHeightPt.coerceAtLeast(1f) * 3f,
        )
        shader.setFloatUniform("uZenith", z.red, z.green, z.blue, 1f)
        shader.setFloatUniform("uUpperMid", u.red, u.green, u.blue, 1f)
        shader.setFloatUniform("uLowerMid", l.red, l.green, l.blue, 1f)
        shader.setFloatUniform("uHorizon", h.red, h.green, h.blue, 1f)
        shader.setFloatUniform("uBloomA", bA.red, bA.green, bA.blue, atmo.blooms[0].alpha)
        shader.setFloatUniform("uBloomB", bB.red, bB.green, bB.blue, atmo.blooms[1].alpha)
        shader.setFloatUniform("uGrainAlpha", wash.paperGrainAlpha)
        shader.setFloatUniform("uTimePhase", phase)
        ShaderBrush(shader)
    }
}

fun DrawScope.drawPainterlySolarArcAndLamp(layout: HorizonSceneLayout, ripplePhase: Float) {
    val wash = layout.skyWash
    val atmo =
        HorizonArchitectureCatalog.atmosphereFor(wash.phase, false, wash.isSanctuaryDesaturated)
    val arcPath = Path()
    for (step in 0..32) {
        val (xPt, yPt) =
            HorizonSceneGeometry.solarArcPoint(
                ((step / 32f) * 1439f).toInt(),
                layout.canvasWidthPt,
                layout.canvasHeightPt,
                layout.expandFraction,
                layout.isRtl,
            )
        if (step == 0) arcPath.moveTo(xPt.dp.toPx(), yPt.dp.toPx())
        else arcPath.lineTo(xPt.dp.toPx(), yPt.dp.toPx())
    }
    val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 7.dp.toPx()))
    drawPath(
        arcPath,
        Color(wash.structureInkArgb).copy(alpha = 0.13f),
        style = Stroke(1.0.dp.toPx(), cap = StrokeCap.Round, pathEffect = dash),
    )
    val center = Offset(layout.lamp.centerXPt.dp.toPx(), layout.lamp.centerYPt.dp.toPx())
    val haloPx = layout.lamp.haloRadiusPt.dp.toPx()
    val corePx = layout.lamp.radiusPt.dp.toPx()
    drawCircle(
        Brush.radialGradient(
            listOf(Color(wash.lampHaloArgb).copy(alpha = 0.56f), Color.Transparent),
            center,
            haloPx * 1.18f,
        ),
        haloPx * 1.18f,
        center,
    )
    if (!layout.lamp.isMoonLamp && atmo.showSunRays && layout.expandFraction > 0.22f) {
        val alpha =
            ((layout.expandFraction - 0.22f) / 0.78f) *
                (if (wash.isSanctuaryDesaturated) 0.28f else 0.58f)
        val drift = if (layout.reduceMotion) 0f else ripplePhase * (360f / atmo.rayCount)
        for (i in 0 until atmo.rayCount) {
            val rad = (i * (360f / atmo.rayCount) + drift) * (PI / 180.0)
            val r0 = corePx * 1.24f
            val r1 = corePx * (if (i % 2 == 0) 1.72f else 1.50f)
            drawLine(
                Color(wash.lampCoreArgb).copy(alpha = alpha),
                Offset(center.x + cos(rad).toFloat() * r0, center.y + sin(rad).toFloat() * r0),
                Offset(center.x + cos(rad).toFloat() * r1, center.y + sin(rad).toFloat() * r1),
                2.1.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
    drawCircle(Color(wash.lampCoreArgb), corePx, center)
    if (layout.lamp.isMoonLamp) {
        val dx = if (layout.isRtl) -corePx * 0.34f else corePx * 0.34f
        drawCircle(
            Color(wash.upperMidArgb),
            corePx * 0.78f,
            Offset(center.x + dx, center.y - corePx * 0.20f),
        )
    }
}

/** Tactile folded cream-paper envelope pebble with soft shadow and warm wax seal. */
@Composable
internal fun HorizonHeldPebbleNode(
    pebble: HorizonEnvelopePebbleLayout,
    palette: VipiPalette,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val pebbleA11y = stringResource(R.string.horizon_held_pebble_a11y, pebble.heldCount)
    val hitW = pebble.widthPt.coerceAtLeast(48f)
    val hitH = pebble.heightPt.coerceAtLeast(44f)

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) { (pebble.centerXPt - hitW * 0.5f).dp.roundToPx() },
                        with(density) { (pebble.centerYPt - hitH * 0.5f).dp.roundToPx() },
                    )
                }
                .size(hitW.dp, hitH.dp)
                .semantics {
                    contentDescription = pebbleA11y
                    role = Role.Button
                }
                .clickable(onClick = onTap),
    ) {
        Canvas(modifier = Modifier.size(pebble.widthPt.dp, pebble.heightPt.dp).rotate(-6f)) {
            val radius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            drawOval(
                color = palette.ink.copy(alpha = 0.14f),
                topLeft = Offset(size.width * 0.08f, size.height * 0.80f),
                size = Size(size.width * 0.84f, size.height * 0.28f),
            )
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(Color(0xFFFFFBF4L), palette.surface)),
                cornerRadius = radius,
            )
            drawRoundRect(
                color = palette.ink.copy(alpha = 0.28f),
                cornerRadius = radius,
                style = Stroke(width = 1.1.dp.toPx()),
            )
            val flap =
                Path().apply {
                    moveTo(size.width * 0.12f, size.height * 0.20f)
                    lineTo(size.width * 0.50f, size.height * 0.56f)
                    lineTo(size.width * 0.88f, size.height * 0.20f)
                }
            drawPath(
                path = flap,
                color = palette.ink.copy(alpha = 0.36f),
                style =
                    Stroke(width = 1.15.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawCircle(
                color = palette.action,
                radius = 4.2.dp.toPx(),
                center = Offset(size.width * 0.50f, size.height * 0.56f),
            )
            drawCircle(
                color = Color(0xFFFFE5A3L).copy(alpha = 0.72f),
                radius = 1.6.dp.toPx(),
                center = Offset(size.width * 0.48f, size.height * 0.53f),
            )
        }
    }
}

@Composable
internal fun HorizonWayfinderTouchTarget(
    shimmer: HorizonWayfinderShimmerLayout,
    onTap: () -> Unit,
) {
    val density = LocalDensity.current
    val leftPt = minOf(shimmer.startXPt, shimmer.endXPt)
    val widthPt = abs(shimmer.endXPt - shimmer.startXPt).coerceAtLeast(56f)
    val a11y = stringResource(R.string.horizon_wayfinder_shimmer_a11y, shimmer.delayMinutes)

    Box(
        modifier =
            Modifier.offset {
                    IntOffset(
                        with(density) { leftPt.dp.roundToPx() },
                        with(density) { (shimmer.baselineYPt - 22f).dp.roundToPx() },
                    )
                }
                .size(widthPt.dp, 44.dp)
                .semantics {
                    contentDescription = a11y
                    role = Role.Button
                }
                .clickable(onClick = onTap)
    )
}

@Composable
internal fun localizedStructureName(id: HorizonStructureId): String =
    when (id) {
        HorizonStructureId.HOME -> stringResource(R.string.horizon_place_home)
        HorizonStructureId.OFFICE -> stringResource(R.string.horizon_place_office)
        HorizonStructureId.CAFE_BAKERY -> stringResource(R.string.horizon_place_cafe)
        HorizonStructureId.PARK -> stringResource(R.string.horizon_place_park)
        HorizonStructureId.LIBRARY -> stringResource(R.string.horizon_place_library)
        HorizonStructureId.GYM_POOL -> stringResource(R.string.horizon_place_gym)
        HorizonStructureId.TRAIN_SUBWAY -> stringResource(R.string.horizon_place_transit)
        HorizonStructureId.MARKET_BAZAAR -> stringResource(R.string.horizon_place_market)
        HorizonStructureId.AIRPORT -> stringResource(R.string.horizon_place_airport)
        HorizonStructureId.SLEEPING -> stringResource(R.string.horizon_place_sleeping)
    }

internal fun DrawScope.drawWayfinderShimmer(
    shimmer: HorizonWayfinderShimmerLayout,
    layout: HorizonSceneLayout,
    ripplePhase: Float,
    baseYPtOverride: Float? = null,
) {
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val startX = shimmer.startXPt.dp.toPx()
    val endX = shimmer.endXPt.dp.toPx()
    val baseY = (baseYPtOverride ?: metrics.curbBottomYPt).dp.toPx()
    val midX = (startX + endX) * 0.5f
    val road =
        Path().apply {
            moveTo(startX, baseY + 2.dp.toPx())
            cubicTo(
                (startX + midX) * 0.5f,
                baseY - 4.dp.toPx(),
                (midX + endX) * 0.5f,
                baseY + 5.dp.toPx(),
                endX,
                baseY - 2.dp.toPx(),
            )
        }
    val glowAlpha = if (layout.reduceMotion) 0.62f else 0.42f + 0.32f * ripplePhase
    drawPath(
        path = road,
        color = Color(layout.skyWash.lampCoreArgb).copy(alpha = glowAlpha),
        style = Stroke(width = 3.8.dp.toPx(), cap = StrokeCap.Round),
    )
    drawPath(
        path = road,
        color = Color(layout.skyWash.structureInkArgb).copy(alpha = 0.38f),
        style =
            Stroke(
                width = 1.1.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
            ),
    )
}
