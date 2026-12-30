package co.fallsoft.vipi.horizon

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.isActive

/** Time-of-day band mapping the Horizon world to its diegetic interactive ritual prop. */
enum class DiegeticRitualTimeOfDay(val wire: String) {
    DAWN("dawn"),
    DAY("day"),
    DUSK("dusk"),
    NIGHT("night"),
}

/** Tactile environmental object living directly inside the Horizon canvas (zero text banners). */
enum class DiegeticRitualObjectKind(val wire: String) {
    RISING_SUN_KETTLE("rising_sun_kettle"),
    WIND_CHIME_KITE("wind_chime_kite"),
    PAPER_LANTERN("paper_lantern"),
}

/** Resolved geometry, ritual binding, and completion state for the diegetic Horizon prop. */
data class DiegeticRitualObjectLayout(
    val kind: DiegeticRitualObjectKind,
    val timeOfDay: DiegeticRitualTimeOfDay,
    val ritualKindWire: String,
    val sceneId: String,
    val centerXPt: Float,
    val centerYPt: Float,
    val visualRadiusPt: Float,
    val hitRadiusPt: Float,
    val anchorTopYPt: Float,
    val isLit: Boolean,
)

/** Outcome emitted when the player taps the diegetic Horizon prop directly in the world. */
data class DiegeticRitualActivation(
    val kind: DiegeticRitualObjectKind,
    val timeOfDay: DiegeticRitualTimeOfDay,
    val ritualKindWire: String,
    val sceneId: String,
    val momentKey: String,
    val nextLit: Boolean,
    val shouldPublish: Boolean,
)

/**
 * Pure game-world policy for diegetic Horizon rituals: time-of-day prop selection, collision-free
 * sky placement opposite the solar clock lamp, circular hit-testing, and once-per-window publish
 * gating paired with tactile local lit/unlit toggling.
 */
object HorizonDiegeticRitualPolicy {
    const val DAWN_START_MIN = 270 // 04:30
    const val DAY_START_MIN = 600 // 10:00
    const val DUSK_START_MIN = 1_020 // 17:00
    const val NIGHT_START_MIN = 1_200 // 20:00
    const val MIN_HIT_RADIUS_PT = 24f
    const val LAMP_CLEARANCE_PT = 72f

    fun timeOfDayForMinute(localMinuteOfDay: Int): DiegeticRitualTimeOfDay {
        val m = HorizonSceneGeometry.normalizeMinuteOfDay(localMinuteOfDay)
        return when {
            m in DAWN_START_MIN until DAY_START_MIN -> DiegeticRitualTimeOfDay.DAWN
            m in DAY_START_MIN until DUSK_START_MIN -> DiegeticRitualTimeOfDay.DAY
            m in DUSK_START_MIN until NIGHT_START_MIN -> DiegeticRitualTimeOfDay.DUSK
            else -> DiegeticRitualTimeOfDay.NIGHT
        }
    }

    fun objectKindForTimeOfDay(timeOfDay: DiegeticRitualTimeOfDay): DiegeticRitualObjectKind =
        when (timeOfDay) {
            DiegeticRitualTimeOfDay.DAWN -> DiegeticRitualObjectKind.RISING_SUN_KETTLE
            DiegeticRitualTimeOfDay.DAY -> DiegeticRitualObjectKind.WIND_CHIME_KITE
            DiegeticRitualTimeOfDay.DUSK,
            DiegeticRitualTimeOfDay.NIGHT -> DiegeticRitualObjectKind.PAPER_LANTERN
        }

    fun ritualKindWireFor(timeOfDay: DiegeticRitualTimeOfDay): String =
        when (timeOfDay) {
            DiegeticRitualTimeOfDay.DAWN,
            DiegeticRitualTimeOfDay.DAY -> "morning"
            DiegeticRitualTimeOfDay.DUSK,
            DiegeticRitualTimeOfDay.NIGHT -> "goodnight"
        }

    fun sceneIdFor(timeOfDay: DiegeticRitualTimeOfDay): String =
        when (timeOfDay) {
            DiegeticRitualTimeOfDay.DAWN -> "sunrise_bloom"
            DiegeticRitualTimeOfDay.DAY -> "gentle_rain"
            DiegeticRitualTimeOfDay.DUSK,
            DiegeticRitualTimeOfDay.NIGHT -> "paper_lanterns"
        }

    /** Cross-midnight bucket key aligned with `DailyRitualMomentPolicy` (`YYYY-MM-DD:kind`). */
    fun momentKeyFor(localDateIso: String, localMinuteOfDay: Int): String {
        val m = HorizonSceneGeometry.normalizeMinuteOfDay(localMinuteOfDay)
        val tod = timeOfDayForMinute(m)
        val bucketDate =
            if (m < DAWN_START_MIN) {
                runCatching { LocalDate.parse(localDateIso).minusDays(1).toString() }
                    .getOrDefault(localDateIso)
            } else {
                localDateIso
            }
        val bucketKind =
            when (tod) {
                DiegeticRitualTimeOfDay.DAWN,
                DiegeticRitualTimeOfDay.DAY -> "morning_sunrise"
                DiegeticRitualTimeOfDay.DUSK,
                DiegeticRitualTimeOfDay.NIGHT -> "goodnight_lantern"
            }
        return "$bucketDate:$bucketKind"
    }

    /**
     * Resolves an open-sky pocket for the interactive prop that stays clear of top pills, bottom
     * docks, and the draggable solar clock lamp.
     */
    fun resolveObjectLayout(
        localMinuteOfDay: Int,
        canvasWidthPt: Float,
        canvasHeightPt: Float,
        expandFraction: Float,
        isRtl: Boolean,
        isLit: Boolean,
        lampCenterXPt: Float? = null,
        topInsetPt: Float = 0f,
    ): DiegeticRitualObjectLayout {
        val safeW = if (canvasWidthPt.isFinite()) canvasWidthPt.coerceAtLeast(160f) else 360f
        val safeH = if (canvasHeightPt.isFinite()) canvasHeightPt.coerceAtLeast(88f) else 140f
        val clampedExpand = if (expandFraction.isFinite()) expandFraction.coerceIn(0f, 1f) else 0f
        val tod = timeOfDayForMinute(localMinuteOfDay)
        val kind = objectKindForTimeOfDay(tod)
        val visualRadius =
            when (kind) {
                DiegeticRitualObjectKind.PAPER_LANTERN -> 16f + clampedExpand * 9f
                DiegeticRitualObjectKind.RISING_SUN_KETTLE -> 18f + clampedExpand * 9f
                DiegeticRitualObjectKind.WIND_CHIME_KITE -> 17f + clampedExpand * 9f
            }
        val hitRadius = maxOf(MIN_HIT_RADIUS_PT, visualRadius + 10f)
        val primaryX = if (isRtl) safeW * 0.22f else safeW * 0.78f
        val alternateX = if (isRtl) safeW * 0.78f else safeW * 0.22f
        val centerX =
            if (lampCenterXPt != null && abs(lampCenterXPt - primaryX) < LAMP_CLEARANCE_PT) {
                alternateX
            } else {
                primaryX
            }
        val safeTop = if (topInsetPt.isFinite()) topInsetPt.coerceAtLeast(0f) else 0f
        val anchorTop = (safeTop * 0.4f).coerceIn(0f, safeH * 0.25f)
        val yFraction =
            when (kind) {
                DiegeticRitualObjectKind.PAPER_LANTERN -> 0.46f - clampedExpand * 0.14f
                DiegeticRitualObjectKind.RISING_SUN_KETTLE -> 0.62f - clampedExpand * 0.18f
                DiegeticRitualObjectKind.WIND_CHIME_KITE -> 0.48f - clampedExpand * 0.16f
            }
        val minCenterY = (safeTop + visualRadius + 10f).coerceAtMost(safeH * 0.65f)
        val maxCenterY = (safeH - visualRadius - 12f).coerceAtLeast(minCenterY)
        val centerY = (safeH * yFraction).coerceIn(minCenterY, maxCenterY)
        return DiegeticRitualObjectLayout(
            kind = kind,
            timeOfDay = tod,
            ritualKindWire = ritualKindWireFor(tod),
            sceneId = sceneIdFor(tod),
            centerXPt = centerX.coerceIn(hitRadius, (safeW - hitRadius).coerceAtLeast(hitRadius)),
            centerYPt = centerY,
            visualRadiusPt = visualRadius,
            hitRadiusPt = hitRadius,
            anchorTopYPt = anchorTop,
            isLit = isLit,
        )
    }

    /** Circular hit-test against the diegetic prop; fails closed on NaN/Infinity coordinates. */
    fun hitTest(layout: DiegeticRitualObjectLayout, touchXPt: Float, touchYPt: Float): Boolean {
        if (!touchXPt.isFinite() || !touchYPt.isFinite()) return false
        val dx = touchXPt - layout.centerXPt
        val dy = touchYPt - layout.centerYPt
        return hypot(dx, dy) <= layout.hitRadiusPt
    }

    /**
     * Toggles the prop's local lit glow while ensuring a real E2EE Greeting Ritual broadcast is
     * dispatched at most once per window when transitioning into the lit state.
     */
    fun toggleActivation(
        currentlyLit: Boolean,
        alreadyPublishedForWindow: Boolean,
        localDateIso: String,
        localMinuteOfDay: Int,
    ): DiegeticRitualActivation {
        val tod = timeOfDayForMinute(localMinuteOfDay)
        val nextLit = !currentlyLit
        return DiegeticRitualActivation(
            kind = objectKindForTimeOfDay(tod),
            timeOfDay = tod,
            ritualKindWire = ritualKindWireFor(tod),
            sceneId = sceneIdFor(tod),
            momentKey = momentKeyFor(localDateIso, localMinuteOfDay),
            nextLit = nextLit,
            shouldPublish = nextLit && !alreadyPublishedForWindow,
        )
    }
}

/**
 * Interactive diegetic world prop mounted directly inside `LivingHorizonCanvas`: zero text banners,
 * zero modal drawers, `>= 48dp` invisible hit target with localized TalkBack description, gentle
 * unlit sway/pulse, and rich radial golden halo + rising firefly/sunbeam burst when lit.
 */
@Composable
internal fun HorizonDiegeticRitualSlot(
    state: LivingHorizonUiState,
    layout: HorizonSceneLayout,
    actions: LivingHorizonActions,
    reduceMotion: Boolean,
    ambientPhaseProvider: () -> Float,
) {
    if (!state.showDiegeticRitualObject) return
    val diegeticLayout =
        HorizonDiegeticRitualPolicy.resolveObjectLayout(
            localMinuteOfDay = state.localMinuteOfDay,
            canvasWidthPt = layout.canvasWidthPt,
            canvasHeightPt = layout.canvasHeightPt,
            expandFraction = layout.expandFraction,
            isRtl = layout.isRtl,
            isLit = state.diegeticRitualLit || state.diegeticRitualPublished,
            lampCenterXPt = layout.lamp.centerXPt,
            topInsetPt = state.diegeticRitualTopInsetPt,
        )
    HorizonDiegeticRitualOverlay(
        layout = diegeticLayout,
        localMinuteOfDay = state.localMinuteOfDay,
        alreadyPublishedForWindow = state.diegeticRitualPublished,
        reduceMotion = reduceMotion,
        ambientPhaseProvider = ambientPhaseProvider,
        onActivated = { act ->
            actions.onDiegeticRitualTapped?.invoke(act) ?: actions.onLampTapped?.invoke()
        },
    )
}

@Composable
internal fun HorizonDiegeticRitualOverlay(
    layout: DiegeticRitualObjectLayout,
    localMinuteOfDay: Int,
    alreadyPublishedForWindow: Boolean,
    reduceMotion: Boolean,
    ambientPhaseProvider: () -> Float,
    onActivated: (DiegeticRitualActivation) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    var burstSeq by remember { mutableIntStateOf(0) }
    val burstProgress = remember { Animatable(if (layout.isLit) 1f else 0f) }
    val localIdlePhase = rememberDiegeticLocalPhase(enabled = !reduceMotion && layout.isLit)
    val todayIso = remember { LocalDate.now().toString() }

    LaunchedEffect(burstSeq, layout.isLit, reduceMotion) {
        if (reduceMotion) {
            burstProgress.snapTo(if (layout.isLit) 1f else 0f)
        } else if (layout.isLit) {
            burstProgress.snapTo(0f)
            burstProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 1_150, easing = FastOutSlowInEasing),
            )
        } else {
            burstProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            )
        }
    }

    val a11yDescription =
        when (layout.kind) {
            DiegeticRitualObjectKind.PAPER_LANTERN ->
                if (layout.isLit) stringResource(R.string.horizon_lantern_lit_a11y)
                else stringResource(R.string.horizon_lantern_unlit_a11y)
            DiegeticRitualObjectKind.RISING_SUN_KETTLE ->
                if (layout.isLit) stringResource(R.string.horizon_kettle_lit_a11y)
                else stringResource(R.string.horizon_kettle_unlit_a11y)
            DiegeticRitualObjectKind.WIND_CHIME_KITE ->
                if (layout.isLit) stringResource(R.string.horizon_kite_lit_a11y)
                else stringResource(R.string.horizon_kite_unlit_a11y)
        }

    val hitDiameterDp = (layout.hitRadiusPt * 2f).coerceAtLeast(48f)
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val phase =
                if (reduceMotion) 0.25f
                else if (layout.isLit) localIdlePhase.value else ambientPhaseProvider()
            drawDiegeticRitualObject(
                layout = layout,
                phase = phase,
                litProgress = burstProgress.value,
                reduceMotion = reduceMotion,
            )
        }
        Box(
            modifier =
                Modifier.absoluteOffset {
                        IntOffset(
                            with(density) {
                                (layout.centerXPt - hitDiameterDp * 0.5f).dp.roundToPx()
                            },
                            with(density) {
                                (layout.centerYPt - hitDiameterDp * 0.5f).dp.roundToPx()
                            },
                        )
                    }
                    .size(hitDiameterDp.dp)
                    .testTag("horizon-diegetic-ritual-object-${layout.kind.wire}")
                    .semantics {
                        role = Role.Button
                        contentDescription = a11yDescription
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        val activation =
                            HorizonDiegeticRitualPolicy.toggleActivation(
                                currentlyLit = layout.isLit,
                                alreadyPublishedForWindow = alreadyPublishedForWindow,
                                localDateIso = todayIso,
                                localMinuteOfDay = localMinuteOfDay,
                            )
                        if (activation.nextLit) VipiHaptics.sendCommit(view)
                        else VipiHaptics.selectionTick(view)
                        burstSeq++
                        onActivated(activation)
                    }
        )
    }
}

@Composable
private fun rememberDiegeticLocalPhase(enabled: Boolean): State<Float> {
    val phase = remember { Animatable(0f) }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        var loops = 0
        // Settle gently after ~2 full drift cycles so the Horizon can rest calmly without burn.
        while (isActive && loops < 2) {
            phase.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 3_600, easing = LinearEasing),
            )
            phase.snapTo(0f)
            loops++
        }
    }
    return phase.asState()
}

private fun DrawScope.drawDiegeticRitualObject(
    layout: DiegeticRitualObjectLayout,
    phase: Float,
    litProgress: Float,
    reduceMotion: Boolean,
) {
    when (layout.kind) {
        DiegeticRitualObjectKind.PAPER_LANTERN ->
            drawPaperLantern(layout, phase, litProgress, reduceMotion)
        DiegeticRitualObjectKind.RISING_SUN_KETTLE ->
            drawMorningKettleGleam(layout, phase, litProgress, reduceMotion)
        DiegeticRitualObjectKind.WIND_CHIME_KITE ->
            drawStorybookKite(layout, phase, litProgress, reduceMotion)
    }
}

private fun DrawScope.drawPaperLantern(
    layout: DiegeticRitualObjectLayout,
    phase: Float,
    litProgress: Float,
    reduceMotion: Boolean,
) {
    val cx = layout.centerXPt.dp.toPx()
    val cy = layout.centerYPt.dp.toPx()
    val r = layout.visualRadiusPt.dp.toPx()
    val anchorY = layout.anchorTopYPt.dp.toPx()
    val swayDeg = if (reduceMotion) 0f else sin(phase * 2.0 * PI).toFloat() * 4.5f
    val pulse = if (reduceMotion) 0.6f else 0.5f + 0.5f * sin(phase * 2.0 * PI).toFloat()
    val glowStrength = litProgress.coerceIn(0f, 1f)
    drawLine(
        color = Color(0xFF281A22L).copy(alpha = 0.72f),
        start = Offset(cx, anchorY),
        end = Offset(cx, cy - r * 1.15f),
        strokeWidth = 1.4.dp.toPx(),
        cap = StrokeCap.Round,
    )
    withTransform({ rotate(degrees = swayDeg, pivot = Offset(cx, cy - r * 1.15f)) }) {
        drawPaperLanternBody(cx, cy, r, pulse, glowStrength, swayDeg)
    }
    if (glowStrength > 0.05f) {
        drawRisingSparkMotes(Offset(cx, cy), r, phase, glowStrength, Color(0xFFFFE9A3L))
    }
}

private fun DrawScope.drawPaperLanternBody(
    cx: Float,
    cy: Float,
    r: Float,
    pulse: Float,
    glowStrength: Float,
    swayDeg: Float,
) {
    val haloRadius = r * (1.85f + glowStrength * 2.15f + 0.14f * pulse)
    val haloAlpha = (0.14f + 0.10f * pulse) * (1f - glowStrength) + 0.62f * glowStrength
    drawCircle(
        brush =
            Brush.radialGradient(
                listOf(
                    Color(0xFFFFE596L).copy(alpha = haloAlpha),
                    Color(0xFFF39C4CL).copy(alpha = haloAlpha * 0.45f),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = haloRadius,
            ),
        radius = haloRadius,
        center = Offset(cx, cy),
    )
    val bodyW = r * 1.56f
    val bodyH = r * 1.92f
    val bodyTop = cy - bodyH * 0.5f
    val bodyLeft = cx - bodyW * 0.5f
    val bodyBrush =
        if (glowStrength > 0.05f) {
            Brush.radialGradient(
                listOf(Color(0xFFFFFCE2L), Color(0xFFFFCF6BL), Color(0xFFE97F43L)),
                center = Offset(cx, cy + bodyH * 0.04f),
                radius = bodyH * 0.72f,
            )
        } else {
            Brush.verticalGradient(
                listOf(Color(0xFFF2E2C9L), Color(0xFFDABEA0L)),
                startY = bodyTop,
                endY = bodyTop + bodyH,
            )
        }
    drawOval(bodyBrush, Offset(bodyLeft, bodyTop), Size(bodyW, bodyH))
    drawOval(
        Color(0xFF4A2524L).copy(alpha = if (glowStrength > 0.1f) 0.42f else 0.52f),
        Offset(bodyLeft, bodyTop),
        Size(bodyW, bodyH),
        style = Stroke(width = 1.1.dp.toPx()),
    )
    val ribColor =
        if (glowStrength > 0.1f) Color(0xFF8C4128L).copy(alpha = 0.46f)
        else Color(0xFF6B5046L).copy(alpha = 0.34f)
    for (i in 1..3) {
        val frac = i / 4f
        val ry = bodyTop + bodyH * frac
        val halfSpan = bodyW * (0.48f - abs(frac - 0.5f) * 0.34f)
        drawLine(
            ribColor,
            Offset(cx - halfSpan, ry),
            Offset(cx + halfSpan, ry),
            0.9.dp.toPx(),
            StrokeCap.Round,
        )
    }
    if (glowStrength > 0.04f) {
        drawOval(
            Color(0xFFFFFDF0L).copy(alpha = 0.72f * glowStrength),
            Offset(cx - r * 0.32f, cy - r * 0.34f),
            Size(r * 0.64f, r * 0.78f),
        )
    }
    val capW = r * 0.86f
    val capH = r * 0.24f
    drawRoundRect(
        Color(0xFF281A22L),
        Offset(cx - capW * 0.5f, bodyTop - capH * 0.35f),
        Size(capW, capH),
        CornerRadius(capH * 0.45f, capH * 0.45f),
    )
    drawRoundRect(
        Color(0xFF281A22L),
        Offset(cx - capW * 0.46f, bodyTop + bodyH - capH * 0.65f),
        Size(capW * 0.92f, capH),
        CornerRadius(capH * 0.45f, capH * 0.45f),
    )
    val tasselStart = Offset(cx, bodyTop + bodyH + capH * 0.3f)
    val tasselEnd = Offset(cx - swayDeg * 0.55f, tasselStart.y + r * 0.55f)
    drawLine(
        if (glowStrength > 0.1f) Color(0xFFD9643FL) else Color(0xFF9C6658L),
        tasselStart,
        tasselEnd,
        2.0.dp.toPx(),
        StrokeCap.Round,
    )
}

private fun DrawScope.drawMorningKettleGleam(
    layout: DiegeticRitualObjectLayout,
    phase: Float,
    litProgress: Float,
    reduceMotion: Boolean,
) {
    val cx = layout.centerXPt.dp.toPx()
    val cy = layout.centerYPt.dp.toPx()
    val r = layout.visualRadiusPt.dp.toPx()
    val glowStrength = litProgress.coerceIn(0f, 1f)
    val pulse = if (reduceMotion) 0.55f else 0.5f + 0.5f * sin(phase * 2.0 * PI).toFloat()
    drawKettleSunHalo(cx, cy, r, phase, pulse, glowStrength, reduceMotion)
    drawCircle(Color(0xFFFFF6E4L).copy(alpha = 0.90f), r * 0.92f, Offset(cx, cy))
    drawCircle(
        Color(0xFFD6824CL).copy(alpha = 0.55f + 0.35f * glowStrength),
        r * 0.92f,
        Offset(cx, cy),
        style = Stroke(width = 1.4.dp.toPx()),
    )
    drawKettleSilhouetteAndSteam(cx, cy, r, phase, glowStrength, reduceMotion)
    if (glowStrength > 0.05f) {
        drawRisingSparkMotes(Offset(cx, cy), r, phase, glowStrength, Color(0xFFFFF2B8L))
    }
}

private fun DrawScope.drawKettleSunHalo(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    pulse: Float,
    glowStrength: Float,
    reduceMotion: Boolean,
) {
    val haloRadius = r * (1.7f + glowStrength * 2.2f + 0.12f * pulse)
    drawCircle(
        brush =
            Brush.radialGradient(
                listOf(
                    Color(0xFFFFE6A0L).copy(alpha = 0.24f + 0.48f * glowStrength),
                    Color(0xFFF6B26BL).copy(alpha = 0.08f + 0.24f * glowStrength),
                    Color.Transparent,
                ),
                center = Offset(cx, cy),
                radius = haloRadius,
            ),
        radius = haloRadius,
        center = Offset(cx, cy),
    )
    if (glowStrength <= 0.05f) return
    val rippleFrac = if (reduceMotion) 0.65f else ((phase + glowStrength) % 1f)
    drawCircle(
        Color(0xFFFFDF8EL).copy(alpha = (1f - rippleFrac) * 0.55f * glowStrength),
        r * (1.15f + rippleFrac * 2.1f),
        Offset(cx, cy),
        style = Stroke(width = 1.6.dp.toPx()),
    )
    for (i in 0 until 8) {
        val angle = i * (PI / 4.0) + (if (reduceMotion) 0.0 else phase * 0.4)
        drawLine(
            Color(0xFFFFF0C2L).copy(alpha = 0.52f * glowStrength),
            Offset(cx + cos(angle).toFloat() * r * 1.15f, cy + sin(angle).toFloat() * r * 1.15f),
            Offset(cx + cos(angle).toFloat() * r * 1.85f, cy + sin(angle).toFloat() * r * 1.85f),
            1.8.dp.toPx(),
            StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawKettleSilhouetteAndSteam(
    cx: Float,
    cy: Float,
    r: Float,
    phase: Float,
    glowStrength: Float,
    reduceMotion: Boolean,
) {
    val bodyW = r * 0.96f
    val bodyH = r * 0.72f
    val bodyTop = cy - r * 0.14f
    val copper = if (glowStrength > 0.1f) Color(0xFFD96F3FL) else Color(0xFFB86C4BL)
    drawRoundRect(
        copper,
        Offset(cx - bodyW * 0.5f, bodyTop),
        Size(bodyW, bodyH),
        CornerRadius(r * 0.36f, r * 0.36f),
    )
    drawArc(
        Color(0xFF5D3428L),
        190f,
        160f,
        false,
        Offset(cx - r * 0.34f, bodyTop - r * 0.30f),
        Size(r * 0.68f, r * 0.52f),
        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
    )
    val spout =
        Path().apply {
            moveTo(cx + bodyW * 0.42f, bodyTop + bodyH * 0.48f)
            quadraticTo(
                cx + bodyW * 0.72f,
                bodyTop + bodyH * 0.25f,
                cx + bodyW * 0.66f,
                bodyTop - r * 0.04f,
            )
        }
    drawPath(spout, copper, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
    val steamAlpha = 0.45f + 0.45f * glowStrength
    for (s in -1..1) {
        val sx = cx + s * r * 0.20f
        val drift = if (reduceMotion) 0f else sin(phase * 2.0 * PI + s).toFloat() * 3.dp.toPx()
        val wisp =
            Path().apply {
                moveTo(sx, bodyTop - r * 0.06f)
                quadraticTo(sx + drift, bodyTop - r * 0.34f, sx - drift * 0.7f, bodyTop - r * 0.60f)
            }
        drawPath(
            wisp,
            Color(0xFFFFFDF6L).copy(alpha = steamAlpha),
            style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
        )
    }
}

private fun DrawScope.drawStorybookKite(
    layout: DiegeticRitualObjectLayout,
    phase: Float,
    litProgress: Float,
    reduceMotion: Boolean,
) {
    val cx = layout.centerXPt.dp.toPx()
    val cy = layout.centerYPt.dp.toPx()
    val r = layout.visualRadiusPt.dp.toPx()
    val glowStrength = litProgress.coerceIn(0f, 1f)
    val bobY = if (reduceMotion) 0f else sin(phase * 2.0 * PI).toFloat() * 4.dp.toPx()
    val tiltDeg = if (reduceMotion) -12f else -12f + cos(phase * 2.0 * PI).toFloat() * 6f
    val pivot = Offset(cx, cy + bobY)
    if (glowStrength > 0.04f) {
        val haloRadius = r * (2.2f + glowStrength * 1.4f)
        drawCircle(
            Brush.radialGradient(
                listOf(
                    Color(0xFFFFF4C8L).copy(alpha = 0.56f * glowStrength),
                    Color(0xFFF6A87AL).copy(alpha = 0.22f * glowStrength),
                    Color.Transparent,
                ),
                center = pivot,
                radius = haloRadius,
            ),
            haloRadius,
            pivot,
        )
    }
    withTransform({ rotate(degrees = tiltDeg, pivot = pivot) }) {
        drawKiteDiamondAndTail(pivot, r, phase, glowStrength, reduceMotion)
    }
    if (glowStrength > 0.05f) {
        drawRisingSparkMotes(pivot, r, phase, glowStrength, Color(0xFFFFF4C2L))
    }
}

private fun DrawScope.drawKiteDiamondAndTail(
    pivot: Offset,
    r: Float,
    phase: Float,
    glowStrength: Float,
    reduceMotion: Boolean,
) {
    val top = Offset(pivot.x, pivot.y - r * 1.05f)
    val right = Offset(pivot.x + r * 0.78f, pivot.y - r * 0.12f)
    val bottom = Offset(pivot.x, pivot.y + r * 1.08f)
    val left = Offset(pivot.x - r * 0.78f, pivot.y - r * 0.12f)
    val mid = Offset(pivot.x, pivot.y - r * 0.12f)
    val coral = if (glowStrength > 0.1f) Color(0xFFE5684CL) else Color(0xFFD47B68L)
    val cream = if (glowStrength > 0.1f) Color(0xFFFFF4D1L) else Color(0xFFF7ECE0L)
    val sage = if (glowStrength > 0.1f) Color(0xFF7CA47CL) else Color(0xFF8AA38BL)
    listOf(
            Triple(top, right, coral),
            Triple(top, left, cream),
            Triple(bottom, left, sage),
            Triple(bottom, right, cream),
        )
        .forEach { (a, b, fill) ->
            drawPath(
                Path().apply {
                    moveTo(a.x, a.y)
                    lineTo(b.x, b.y)
                    lineTo(mid.x, mid.y)
                    close()
                },
                fill,
            )
        }
    drawPath(
        Path().apply {
            moveTo(top.x, top.y)
            lineTo(right.x, right.y)
            lineTo(bottom.x, bottom.y)
            lineTo(left.x, left.y)
            close()
        },
        Color(0xFF4F342CL).copy(alpha = 0.56f),
        style = Stroke(width = 1.1.dp.toPx(), join = StrokeJoin.Round),
    )
    drawLine(Color(0xFF6B4838L).copy(alpha = 0.72f), top, bottom, 1.0.dp.toPx())
    drawLine(Color(0xFF6B4838L).copy(alpha = 0.72f), left, right, 1.0.dp.toPx())
    val flutter = if (reduceMotion) 0f else sin(phase * 4.0 * PI).toFloat() * 5.dp.toPx()
    val tail =
        Path().apply {
            moveTo(bottom.x, bottom.y)
            cubicTo(
                bottom.x + 8.dp.toPx() + flutter,
                bottom.y + r * 0.48f,
                bottom.x - 9.dp.toPx() - flutter,
                bottom.y + r * 0.96f,
                bottom.x + flutter * 0.7f,
                bottom.y + r * 1.45f,
            )
        }
    drawPath(
        tail,
        Color(0xFF6B4838L).copy(alpha = 0.62f),
        style = Stroke(width = 1.1.dp.toPx(), cap = StrokeCap.Round),
    )
    for (idx in 1..3) {
        val t = idx / 4f
        val bx = bottom.x + sin(t * PI * 2.0).toFloat() * 3.8.dp.toPx() + flutter * t * 0.5f
        val by = bottom.y + r * 1.4f * t
        drawCircle(if (idx % 2 == 0) cream else coral, 2.6.dp.toPx(), Offset(bx, by))
    }
}

private fun DrawScope.drawRisingSparkMotes(
    origin: Offset,
    radiusPx: Float,
    phase: Float,
    intensity: Float,
    moteColor: Color,
) {
    for (i in 0 until 7) {
        val seedAngle = (i * 51.4f + 22f) * (PI / 180.0)
        val drift = (phase + i * 0.143f) % 1f
        val lift = drift * radiusPx * 2.4f
        val spread = radiusPx * (0.65f + 0.55f * i / 7f) + sin(drift * 2.0 * PI + i).toFloat() * 6f
        val px = origin.x + cos(seedAngle).toFloat() * spread
        val py = origin.y - lift * 0.85f + sin(seedAngle).toFloat() * radiusPx * 0.25f
        val alpha = ((1f - drift) * 0.90f * intensity).coerceIn(0f, 1f)
        drawCircle(
            color = moteColor.copy(alpha = alpha * 0.42f),
            radius = 4.6.dp.toPx(),
            center = Offset(px, py),
        )
        drawCircle(
            color = Color(0xFFFFFDF0L).copy(alpha = alpha),
            radius = 1.9.dp.toPx(),
            center = Offset(px, py),
        )
    }
}
