package co.fallsoft.vipi.horizon

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.mirror.MirrorV3CatalogCodec
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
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
fun rememberWatercolorSkyShaderHandle(layout: HorizonSceneLayout): WatercolorSkyShaderHandle? {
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
    val densityScale = LocalDensity.current.density.coerceAtLeast(1f)
    val atmo =
        remember(wash.phase, wash.isSanctuaryDesaturated) {
            HorizonArchitectureCatalog.atmosphereFor(wash.phase, false, wash.isSanctuaryDesaturated)
        }
    return remember(wash, layout.canvasWidthPt, layout.canvasHeightPt, densityScale) {
        val z = Color(wash.zenithArgb)
        val u = Color(wash.upperMidArgb)
        val l = Color(wash.lowerMidArgb)
        val h = Color(wash.horizonGlowArgb)
        val bA = Color(atmo.blooms[0].colorArgb)
        val bB = Color(atmo.blooms[1].colorArgb)
        shader.setFloatUniform(
            "uResolution",
            layout.canvasWidthPt.coerceAtLeast(1f) * densityScale,
            layout.canvasHeightPt.coerceAtLeast(1f) * densityScale,
        )
        shader.setFloatUniform("uZenith", z.red, z.green, z.blue, 1f)
        shader.setFloatUniform("uUpperMid", u.red, u.green, u.blue, 1f)
        shader.setFloatUniform("uLowerMid", l.red, l.green, l.blue, 1f)
        shader.setFloatUniform("uHorizon", h.red, h.green, h.blue, 1f)
        shader.setFloatUniform("uBloomA", bA.red, bA.green, bA.blue, atmo.blooms[0].alpha)
        shader.setFloatUniform("uBloomB", bB.red, bB.green, bB.blue, atmo.blooms[1].alpha)
        shader.setFloatUniform("uGrainAlpha", wash.paperGrainAlpha)
        shader.setFloatUniform("uTimePhase", 0.35f)
        WatercolorSkyShaderHandle(shader = shader, brush = ShaderBrush(shader))
    }
}

@Composable
fun rememberWatercolorSkyShaderBrush(layout: HorizonSceneLayout, phase: Float): ShaderBrush? =
    rememberWatercolorSkyShaderHandle(layout)?.updatePhase(phase)

/** Prevents drawing the daytime sun disk/rays inside a peer's dusk or night timezone sky band. */
internal object HorizonSolarVisibilityPolicy {
    fun shouldRenderSunDisk(
        isMoonLamp: Boolean,
        lampXPt: Float,
        canvasWidthPt: Float,
        timezoneStops: List<HorizonTimezoneStop>,
        localMinuteOfDay: Int,
        panOffsetPt: Float = 0f,
        worldCircumferencePt: Float = 0f,
    ): Boolean {
        if (isMoonLamp || timezoneStops.size < 2) return true
        val safeW = canvasWidthPt.coerceAtLeast(1f)
        val circPt = worldCircumferencePt.coerceAtLeast(safeW)
        val ringPt = HorizonForegroundBuildingPlanner.positiveMod(lampXPt + panOffsetPt, circPt)
        val frac = (ringPt / circPt).coerceIn(0f, 1f)
        val anchorUtc = localMinuteOfDay - timezoneStops.first().utcOffsetMinutes
        val sample = HorizonTimezonePanorama.sampleCyclicSkyColumn(frac, anchorUtc, timezoneStops)
        return sample.nightGlow < 0.45f && sample.sunElevation > 0f
    }
}

fun DrawScope.drawPainterlySolarArcAndLamp(
    layout: HorizonSceneLayout,
    ripplePhase: Float,
    activeRitualWindow: Boolean = false,
    timezoneStops: List<HorizonTimezoneStop> = emptyList(),
    localMinuteOfDay: Int = 0,
    panOffsetPt: Float = 0f,
    worldCircumferencePt: Float = 0f,
) {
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
    if (
        !HorizonSolarVisibilityPolicy.shouldRenderSunDisk(
            isMoonLamp = layout.lamp.isMoonLamp,
            lampXPt = layout.lamp.centerXPt,
            canvasWidthPt = layout.canvasWidthPt,
            timezoneStops = timezoneStops,
            localMinuteOfDay = localMinuteOfDay,
            panOffsetPt = panOffsetPt,
            worldCircumferencePt = worldCircumferencePt,
        )
    ) {
        return
    }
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
    if (layout.lamp.isMoonLamp) {
        val dx = if (layout.isRtl) -corePx * 0.34f else corePx * 0.34f
        val cutRadius = corePx * 0.78f
        val cutCenter = Offset(center.x + dx, center.y - corePx * 0.20f)
        val moonPath =
            Path.combine(
                PathOperation.Difference,
                Path().apply {
                    addOval(
                        Rect(
                            center.x - corePx,
                            center.y - corePx,
                            center.x + corePx,
                            center.y + corePx,
                        )
                    )
                },
                Path().apply {
                    addOval(
                        Rect(
                            cutCenter.x - cutRadius,
                            cutCenter.y - cutRadius,
                            cutCenter.x + cutRadius,
                            cutCenter.y + cutRadius,
                        )
                    )
                },
            )
        drawPath(moonPath, Color(wash.lampCoreArgb))
    } else {
        drawCircle(Color(wash.lampCoreArgb), corePx, center)
    }
    if (activeRitualWindow) {
        drawCelestialRitualShimmer(
            center = center,
            corePx = corePx,
            isMoonLamp = layout.lamp.isMoonLamp,
            ripplePhase = ripplePhase,
            reduceMotion = layout.reduceMotion,
        )
    }
}

private fun DrawScope.drawCelestialRitualShimmer(
    center: Offset,
    corePx: Float,
    isMoonLamp: Boolean,
    ripplePhase: Float,
    reduceMotion: Boolean,
) {
    val shimmerColor = if (isMoonLamp) Color(0xFFF6C66BL) else Color(0xFFFFB24FL)
    val pulse = if (reduceMotion) 0.5f else 0.5f + 0.5f * sin(ripplePhase * 2f * PI).toFloat()
    val ringRadius = corePx * (1.38f + 0.14f * pulse)
    val ringAlpha = 0.34f + 0.32f * pulse
    drawCircle(
        color = shimmerColor.copy(alpha = ringAlpha * 0.52f),
        radius = ringRadius + 3.dp.toPx(),
        center = center,
        style = Stroke(width = 3.2.dp.toPx()),
    )
    drawCircle(
        color = shimmerColor.copy(alpha = ringAlpha),
        radius = ringRadius,
        center = center,
        style = Stroke(width = 1.4.dp.toPx()),
    )
    val orbitAngle = if (reduceMotion) -PI / 4.0 else (ripplePhase * 2.0 * PI) - PI / 3.0
    val sparkCenter =
        Offset(
            center.x + cos(orbitAngle).toFloat() * (corePx * 1.46f),
            center.y + sin(orbitAngle).toFloat() * (corePx * 1.46f),
        )
    drawCircle(
        color = Color(0xFFFFF6D6L).copy(alpha = 0.48f),
        radius = 5.2.dp.toPx(),
        center = sparkCenter,
    )
    drawCircle(
        color = Color(0xFFFFFCEEL),
        radius = 2.2.dp.toPx(),
        center = sparkCenter,
    )
}

/** Pure gesture discriminator distinguishing a quick ritual tap from a horizontal routine drag. */
internal object HorizonLampGesturePolicy {
    enum class GestureOutcome {
        NONE,
        QUICK_TAP,
        HORIZONTAL_DRAG,
    }

    fun shouldStartHorizontalDrag(dxPx: Float, dyPx: Float, touchSlopPx: Float): Boolean {
        val safeSlop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else 12f
        return abs(dxPx) > safeSlop && abs(dxPx) >= abs(dyPx)
    }

    fun classifyRelease(
        startedDrag: Boolean,
        totalDistancePx: Float,
        touchSlopPx: Float,
    ): GestureOutcome {
        if (startedDrag) return GestureOutcome.HORIZONTAL_DRAG
        val safeSlop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else 12f
        return if (totalDistancePx.isFinite() && totalDistancePx <= safeSlop) {
            GestureOutcome.QUICK_TAP
        } else {
            GestureOutcome.NONE
        }
    }
}

@Composable
internal fun HorizonInteractiveLampNode(
    layout: HorizonSceneLayout,
    activeRitualWindow: Boolean = false,
    canvasWindowTopPxProvider: () -> Float = { 0f },
    onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Unit,
    onLampTapped: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val view = LocalView.current
    val lamp = layout.lamp
    var lastHapticMinute by remember { mutableIntStateOf(lamp.quantizedMinuteOfDay) }

    val lampA11y =
        if (activeRitualWindow) {
            if (lamp.isMoonLamp)
                stringResource(R.string.horizon_moon_ritual_a11y, lamp.formattedClock)
            else stringResource(R.string.horizon_sun_ritual_a11y, lamp.formattedClock)
        } else {
            if (lamp.isMoonLamp)
                stringResource(R.string.horizon_moon_lamp_a11y, lamp.formattedClock)
            else stringResource(R.string.horizon_sun_lamp_a11y, lamp.formattedClock)
        }
    val earlierLabel = stringResource(R.string.horizon_lamp_action_earlier)
    val laterLabel = stringResource(R.string.horizon_lamp_action_later)
    val openRitualLabel = stringResource(R.string.horizon_lamp_action_open_ritual)

    val hitDiameterDp = (lamp.haloRadiusPt * 2f).coerceAtLeast(48f)
    val statusTopPx = WindowInsets.safeDrawing.only(WindowInsetsSides.Top).getTop(density)
    Box(
        modifier =
            Modifier.absoluteOffset {
                    val minLampTopPx =
                        (statusTopPx - canvasWindowTopPxProvider()).coerceAtLeast(0f).roundToInt()
                    IntOffset(
                        with(density) { (lamp.centerXPt - hitDiameterDp * 0.5f).dp.roundToPx() },
                        with(density) { (lamp.centerYPt - hitDiameterDp * 0.5f).dp.roundToPx() }
                            .coerceAtLeast(minLampTopPx),
                    )
                }
                .size(hitDiameterDp.dp)
                .semantics {
                    contentDescription = lampA11y
                    role = Role.Button
                    customActions = buildList {
                        if (onLampTapped != null) {
                            add(
                                CustomAccessibilityAction(openRitualLabel) {
                                    onLampTapped()
                                    true
                                }
                            )
                        }
                        add(
                            CustomAccessibilityAction(earlierLabel) {
                                onRoutineAdjusted(
                                    HorizonSceneGeometry.stepRoutineMinute(
                                        lamp.quantizedMinuteOfDay,
                                        -30,
                                    )
                                )
                                true
                            }
                        )
                        add(
                            CustomAccessibilityAction(laterLabel) {
                                onRoutineAdjusted(
                                    HorizonSceneGeometry.stepRoutineMinute(
                                        lamp.quantizedMinuteOfDay,
                                        30,
                                    )
                                )
                                true
                            }
                        )
                    }
                }
                .pointerInput(layout.canvasWidthPt, layout.isRtl, lamp.centerXPt, onLampTapped) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var dragging = false
                        var maxDist = 0f
                        var pointerUp = false
                        while (!pointerUp) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            val dx = change.position.x - startPos.x
                            val dy = change.position.y - startPos.y
                            val dist = hypot(dx, dy)
                            if (dist > maxDist) maxDist = dist
                            if (!change.pressed) {
                                pointerUp = true
                                val outcome =
                                    HorizonLampGesturePolicy.classifyRelease(
                                        startedDrag = dragging,
                                        totalDistancePx = maxDist,
                                        touchSlopPx = touchSlop,
                                    )
                                if (
                                    dragging ||
                                        outcome == HorizonLampGesturePolicy.GestureOutcome.QUICK_TAP
                                ) {
                                    change.consume()
                                }
                                break
                            }
                            if (
                                !dragging &&
                                    HorizonLampGesturePolicy.shouldStartHorizontalDrag(
                                        dx,
                                        dy,
                                        touchSlop,
                                    )
                            ) {
                                dragging = true
                            }
                            if (dragging) {
                                change.consume()
                                val targetXPt = lamp.centerXPt + dx.toDp().value
                                val adj =
                                    HorizonSceneGeometry.mapDragXToRoutineAdjustment(
                                        touchXPt = targetXPt,
                                        canvasWidthPt = layout.canvasWidthPt,
                                        isRtl = layout.isRtl,
                                    )
                                if (adj.quantizedMinuteOfDay != lastHapticMinute) {
                                    lastHapticMinute = adj.quantizedMinuteOfDay
                                    VipiHaptics.selectionTick(view)
                                }
                                onRoutineAdjusted(adj)
                            }
                        }
                        if (
                            HorizonLampGesturePolicy.classifyRelease(
                                startedDrag = dragging,
                                totalDistancePx = maxDist,
                                touchSlopPx = touchSlop,
                            ) == HorizonLampGesturePolicy.GestureOutcome.QUICK_TAP
                        ) {
                            VipiHaptics.selectionTick(view)
                            if (onLampTapped != null) {
                                onLampTapped()
                            } else {
                                val touchXPt =
                                    lamp.centerXPt - hitDiameterDp * 0.5f + startPos.x.toDp().value
                                onRoutineAdjusted(
                                    HorizonSceneGeometry.mapDragXToRoutineAdjustment(
                                        touchXPt = touchXPt,
                                        canvasWidthPt = layout.canvasWidthPt,
                                        isRtl = layout.isRtl,
                                    )
                                )
                            }
                        }
                    }
                }
    )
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
            Modifier.absoluteOffset {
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
            Modifier.absoluteOffset {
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

internal object HorizonOverlayBounds {
    const val FRIEND_PILL_BOTTOM_MARGIN_PT: Float = 8f

    /**
     * Clamps the promenade friend hit-box (which aligns the name pill to `BottomCenter`) strictly
     * inside `[0, canvasHeightPt - bottomSafeInsetPt - marginPt]` so pills are never clipped in
     * short landscape viewports or behind the bottom navigation/home indicator.
     */
    fun clampedFriendHitTopYPt(
        groundYPt: Float,
        bobYPt: Float,
        charHeightPt: Float,
        hitHeightPt: Float,
        canvasHeightPt: Float,
        bottomSafeInsetPt: Float = 0f,
        marginPt: Float = FRIEND_PILL_BOTTOM_MARGIN_PT,
    ): Float {
        val rawTopY = groundYPt + bobYPt - charHeightPt - 4f
        val safeBottomInset =
            if (bottomSafeInsetPt.isFinite()) bottomSafeInsetPt.coerceAtLeast(0f) else 0f
        val safeCanvasH =
            if (canvasHeightPt.isFinite()) canvasHeightPt.coerceAtLeast(hitHeightPt)
            else hitHeightPt
        val maxBottomY = (safeCanvasH - safeBottomInset - marginPt).coerceAtLeast(hitHeightPt)
        val maxTopY = (maxBottomY - hitHeightPt).coerceAtLeast(0f)
        return rawTopY.coerceIn(0f, maxTopY)
    }
}

@Composable
internal fun HorizonPromenadeFriendHitNode(
    orb: HorizonPeerOrbLayout,
    layout: HorizonSceneLayout,
    palette: VipiPalette,
    ripplePhaseProvider: () -> Float,
    footYPtOverride: Float?,
    characterHeightPtOverride: Float?,
    isFocused: Boolean,
    bottomSafeInsetPt: Float = 0f,
    onTap: () -> Unit,
    avatarContent: (@Composable (HorizonPeerOrbLayout) -> Unit)?,
) {
    val density = LocalDensity.current
    val placeLabel = localizedStructureName(orb.structureId)
    val orbA11y =
        if (orb.isWalkieReady) {
            stringResource(R.string.horizon_peer_walkie_ready_a11y, orb.displayName, placeLabel)
        } else {
            stringResource(R.string.horizon_peer_orb_a11y, orb.displayName, placeLabel)
        }
    val metrics =
        HorizonArchitectureCatalog.promenadeMetrics(layout.canvasHeightPt, layout.expandFraction)
    val charHeightPt =
        (characterHeightPtOverride ?: metrics.characterHeightPt) * if (isFocused) 1.15f else 1f
    val groundYPt = (footYPtOverride ?: metrics.groundYPt) + if (isFocused) 2.5f else 0f
    val hitW = (charHeightPt * 0.88f).coerceAtLeast(44f)
    val hitH = (charHeightPt + 20f).coerceAtLeast(44f)

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier =
            Modifier.absoluteOffset {
                    val pose =
                        HorizonArchitectureCatalog.computeWalkPose(
                            orb.peerId,
                            layout.expandFraction,
                            ripplePhaseProvider(),
                            layout.reduceMotion,
                        )
                    val centerX = orb.centerXPt + pose.xOffsetPt
                    val topY =
                        HorizonOverlayBounds.clampedFriendHitTopYPt(
                            groundYPt = groundYPt,
                            bobYPt = pose.bobYPt,
                            charHeightPt = charHeightPt,
                            hitHeightPt = hitH,
                            canvasHeightPt = layout.canvasHeightPt,
                            bottomSafeInsetPt = bottomSafeInsetPt,
                        )
                    IntOffset(
                        with(density) { (centerX - hitW * 0.5f).dp.roundToPx() },
                        with(density) { topY.dp.roundToPx() },
                    )
                }
                .size(hitW.dp, hitH.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = orbA11y
                    role = Role.Button
                }
                .clickable(onClick = onTap),
    ) {
        if (avatarContent != null) {
            Box(modifier = Modifier.padding(bottom = 14.dp).size(charHeightPt.dp)) {
                avatarContent(orb)
            }
        }
        if (layout.expandFraction > 0.35f) {
            val pillBg = Color(0xFF241922L).copy(alpha = if (isFocused) 0.92f else 0.82f)
            val pillBorder =
                if (isFocused) palette.action.copy(alpha = 0.88f)
                else Color.White.copy(alpha = 0.28f)
            Box(
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(pillBg)
                        .border(
                            width = if (isFocused) 1.2.dp else 0.7.dp,
                            color = pillBorder,
                            shape = RoundedCornerShape(999.dp),
                        )
                        .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = orb.displayName.substringBefore(' '),
                    color = Color(0xFFFDF5E9L),
                    fontSize = if (isFocused) 10.sp else 9.sp,
                    fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Horizontally scrollable spatial thought-postcard strip floating in the mid-sky horizon band above
 * the streetscape (with live illustrated Mirror portraits + warm serif whispers, zero corporate
 * initial badges or corner boxes).
 */
@Composable
internal fun HorizonSpatialBroadcastStrip(
    items: List<HorizonBroadcastBubbleItem>,
    snippetsBySender: Map<String, String>,
    layout: HorizonSceneLayout,
    palette: VipiPalette,
    onItemTap: (String) -> Unit,
) {
    val clusterA11y =
        if (items.size == 1) stringResource(R.string.horizon_broadcast_cluster_a11y_one)
        else stringResource(R.string.horizon_broadcast_cluster_a11y, items.size)
    val midSkyTopDp =
        if (layout.expandFraction < 0.55f) 8.dp
        else (layout.canvasHeightPt * 0.18f).coerceIn(24f, 68f).dp
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier =
            Modifier.fillMaxWidth().padding(top = midSkyTopDp).semantics(mergeDescendants = false) {
                contentDescription = clusterA11y
            },
    ) {
        items(items.size) { idx ->
            val item = items[idx]
            val ensemble = HorizonFlattenedWorldPainter.promenadeEnsembleForSlot(item.avatarSlot)
            val identity =
                remember(ensemble) {
                    MirrorIdentityDescriptor(
                        revision = 1L,
                        speciesId = ensemble.speciesId,
                        parts = ensemble.parts,
                    )
                }
            val snippet = snippetsBySender[item.senderId]
            val staggerDp = if (idx % 2 == 1) 12.dp else 0.dp
            val ringCol =
                if (item.isFresh) palette.action.copy(alpha = 0.72f)
                else palette.ink.copy(alpha = 0.16f)

            Column(
                modifier =
                    Modifier.padding(top = staggerDp)
                        .semantics(mergeDescendants = true) {
                            contentDescription = item.senderName
                            role = Role.Button
                        }
                        .clickable { onItemTap(item.senderId) }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    modifier =
                        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 46.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xFFFFFCF7L).copy(alpha = 0.92f))
                            .border(1.dp, ringCol, RoundedCornerShape(22.dp))
                            .padding(start = 7.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                ) {
                    Box(
                        modifier =
                            Modifier.size(32.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, ringCol, CircleShape)
                    ) {
                        MirrorAvatarCanvas(
                            identity = identity,
                            catalog = MirrorV3CatalogCodec.CORE_PACK_V3,
                            surface = MirrorRenderSurface.MIRROR_STUDIO,
                            activeClips = emptyList(),
                            reduceMotion = true,
                            showHybridCornerBadge = false,
                            stageOptions =
                                MirrorAvatarStageOptions(
                                    borderless = true,
                                    framing = MirrorFraming.PORTRAIT,
                                ),
                            modifier = Modifier.size(32.dp),
                        )
                    }
                    Column {
                        Text(
                            text = item.senderName.substringBefore(' '),
                            color = Color(0xFF241720L),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                        if (!snippet.isNullOrBlank()) {
                            Text(
                                text = snippet,
                                color = Color(0xFF4F3B47L),
                                fontFamily = FontFamily.Serif,
                                fontStyle = FontStyle.Italic,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.padding(start = 20.dp, top = 3.dp),
                ) {
                    Box(
                        modifier =
                            Modifier.size(5.5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFFFCF7L).copy(alpha = 0.86f))
                    )
                    Box(
                        modifier =
                            Modifier.padding(top = 3.dp)
                                .size(3.5.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFFFCF7L).copy(alpha = 0.68f))
                    )
                }
            }
        }
    }
}
