package co.fallsoft.vipi.alonetime

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.ui.VipiHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Breathing phase in the calm **4s Inhale · 4s Hold · 6s Exhale** cycle. */
enum class SanctuaryBreathPhase(val label: String, val durationMs: Long) {
    INHALE("Inhale", 4_000L),
    HOLD("Hold", 4_000L),
    EXHALE("Exhale", 6_000L),
}

internal data class SanctuaryBreathFrame(
    val phase: SanctuaryBreathPhase,
    val phaseProgress: Float,
    val orbScale: Float,
    val horizonLift: Float,
    val glowAlpha: Float,
    val secondsRemainingInPhase: Int,
)

/** Pure-JVM 4-4-6 breathing math so UI and unit tests share identical physics. */
internal object SanctuaryBreathEngine {
    const val INHALE_MS = 4_000L
    const val HOLD_MS = 4_000L
    const val EXHALE_MS = 6_000L
    const val TOTAL_CYCLE_MS = INHALE_MS + HOLD_MS + EXHALE_MS

    fun sample(elapsedMs: Long): SanctuaryBreathFrame {
        val mod = Math.floorMod(elapsedMs, TOTAL_CYCLE_MS)
        val (phase, rawProgress, expansion) =
            when {
                mod < INHALE_MS -> {
                    val p = mod.toFloat() / INHALE_MS.toFloat()
                    Triple(SanctuaryBreathPhase.INHALE, p, smoothCosine(p))
                }
                mod < INHALE_MS + HOLD_MS -> {
                    val p = (mod - INHALE_MS).toFloat() / HOLD_MS.toFloat()
                    Triple(SanctuaryBreathPhase.HOLD, p, 1f)
                }
                else -> {
                    val p = (mod - INHALE_MS - HOLD_MS).toFloat() / EXHALE_MS.toFloat()
                    Triple(SanctuaryBreathPhase.EXHALE, p, 1f - smoothCosine(p))
                }
            }
        val remainingMs =
            when (phase) {
                SanctuaryBreathPhase.INHALE -> INHALE_MS - mod
                SanctuaryBreathPhase.HOLD -> INHALE_MS + HOLD_MS - mod
                SanctuaryBreathPhase.EXHALE -> TOTAL_CYCLE_MS - mod
            }
        return SanctuaryBreathFrame(
            phase = phase,
            phaseProgress = rawProgress.coerceIn(0f, 1f),
            orbScale = 0.88f + expansion * 0.22f,
            horizonLift = expansion * 0.14f,
            glowAlpha = 0.22f + expansion * 0.30f,
            secondsRemainingInPhase = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1),
        )
    }

    private fun smoothCosine(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return (0.5 - 0.5 * cos(clamped * PI)).toFloat()
    }
}

/** Calm duration pills for Alone time (`15m · 30m · 1h · 2h`). */
internal enum class SanctuaryQuickDuration(
    val label: String,
    val minutes: Int,
    val durationMs: Long,
) {
    M15("15m", 15, 15L * 60_000L),
    M30("30m", 30, 30L * 60_000L),
    H1("1h", 60, 60L * 60_000L),
    H2("2h", 120, 120L * 60_000L),
}

/** Pure-JVM atmospheric twilight color set that shifts softly with each ambient sound. */
internal data class SanctuaryAtmospherePalette(
    val skyTopArgb: Long,
    val skyMidArgb: Long,
    val skyHorizonArgb: Long,
    val waveBackArgb: Long,
    val waveFrontArgb: Long,
    val haloAccentArgb: Long,
) {
    val skyTop: Color
        get() = Color(skyTopArgb)

    val skyMid: Color
        get() = Color(skyMidArgb)

    val skyHorizon: Color
        get() = Color(skyHorizonArgb)

    val waveBack: Color
        get() = Color(waveBackArgb)

    val waveFront: Color
        get() = Color(waveFrontArgb)

    val haloAccent: Color
        get() = Color(haloAccentArgb)
}

internal object SanctuaryAtmospherePalettes {
    private val RAIN =
        SanctuaryAtmospherePalette(
            skyTopArgb = 0xFF13192BL,
            skyMidArgb = 0xFF22334EL,
            skyHorizonArgb = 0xFF3E5974L,
            waveBackArgb = 0xFF1E2D45L,
            waveFrontArgb = 0xFF111928L,
            haloAccentArgb = 0xFFCDE0EFL,
        )
    private val HEARTH =
        SanctuaryAtmospherePalette(
            skyTopArgb = 0xFF1D131FL,
            skyMidArgb = 0xFF422533L,
            skyHorizonArgb = 0xFF8A5045L,
            waveBackArgb = 0xFF341C29L,
            waveFrontArgb = 0xFF170F19L,
            haloAccentArgb = 0xFFF7D4A8L,
        )
    private val BREEZE =
        SanctuaryAtmospherePalette(
            skyTopArgb = 0xFF111C1DL,
            skyMidArgb = 0xFF1F3638L,
            skyHorizonArgb = 0xFF3E635CL,
            waveBackArgb = 0xFF182C2EL,
            waveFrontArgb = 0xFF0E1718L,
            haloAccentArgb = 0xFFD0E5D9L,
        )
    private val SILENCE =
        SanctuaryAtmospherePalette(
            skyTopArgb = 0xFF171327L,
            skyMidArgb = 0xFF2E2448L,
            skyHorizonArgb = 0xFF604870L,
            waveBackArgb = 0xFF251B38L,
            waveFrontArgb = 0xFF130E20L,
            haloAccentArgb = 0xFFF3DBC4L,
        )

    fun forSoundscape(soundscape: SanctuarySoundscape): SanctuaryAtmospherePalette =
        when (soundscape) {
            SanctuarySoundscape.RAIN_ON_PAPER -> RAIN
            SanctuarySoundscape.WARM_HEARTH -> HEARTH
            SanctuarySoundscape.NIGHT_BREEZE -> BREEZE
            SanctuarySoundscape.STILL_SILENCE -> SILENCE
        }
}

/**
 * Full-bleed atmospheric canvas with slow-breathing organic waves and soft twilight shifts keyed to
 * the chosen ambient sound.
 */
@Composable
internal fun SanctuaryFullBleedAtmosphereCanvas(
    soundscape: SanctuarySoundscape,
    breathFrame: SanctuaryBreathFrame,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    val target = remember(soundscape) { SanctuaryAtmospherePalettes.forSoundscape(soundscape) }
    val spec = if (motionEnabled) tween<Color>(durationMillis = 900) else snap()
    val skyTop by animateColorAsState(target.skyTop, spec, label = "sanctuary-sky-top")
    val skyMid by animateColorAsState(target.skyMid, spec, label = "sanctuary-sky-mid")
    val skyHorizon by animateColorAsState(target.skyHorizon, spec, label = "sanctuary-sky-horizon")
    val waveBack by animateColorAsState(target.waveBack, spec, label = "sanctuary-wave-back")
    val waveFront by animateColorAsState(target.waveFront, spec, label = "sanctuary-wave-front")
    val accent by animateColorAsState(target.haloAccent, spec, label = "sanctuary-accent")
    val backPath = remember { Path() }
    val frontPath = remember { Path() }
    val starPoints = remember {
        listOf(
            0.14f to 0.14f,
            0.29f to 0.09f,
            0.73f to 0.12f,
            0.86f to 0.21f,
            0.61f to 0.19f,
            0.20f to 0.26f,
            0.48f to 0.07f,
        )
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush =
                Brush.verticalGradient(
                    0.0f to skyTop,
                    0.44f to skyMid,
                    0.76f to skyHorizon,
                    1.0f to waveFront,
                )
        )
        for ((fx, fy) in starPoints) {
            drawCircle(
                color = accent.copy(alpha = 0.20f + breathFrame.horizonLift * 0.65f),
                radius = 1.6.dp.toPx(),
                center = Offset(size.width * fx, size.height * fy),
            )
        }
        val lift = breathFrame.horizonLift
        val drift = sin(breathFrame.phaseProgress * PI * 2.0).toFloat() * 0.018f
        val haloCenter = Offset(size.width * 0.5f, size.height * (0.41f - lift * 0.12f))
        drawCircle(
            brush =
                Brush.radialGradient(
                    colors =
                        listOf(
                            accent.copy(alpha = breathFrame.glowAlpha * 0.44f),
                            skyHorizon.copy(alpha = breathFrame.glowAlpha * 0.24f),
                            Color.Transparent,
                        ),
                    center = haloCenter,
                    radius = size.minDimension * (0.72f * breathFrame.orbScale),
                ),
            radius = size.minDimension * (0.72f * breathFrame.orbScale),
            center = haloCenter,
        )

        backPath.reset()
        backPath.apply {
            val baseY = size.height * (0.78f - lift * 0.28f)
            moveTo(0f, baseY)
            cubicTo(
                size.width * 0.28f,
                size.height * (0.70f - lift * 0.34f + drift),
                size.width * 0.68f,
                size.height * (0.81f - lift * 0.20f - drift),
                size.width,
                size.height * (0.73f - lift * 0.26f),
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(backPath, color = waveBack.copy(alpha = 0.80f))

        frontPath.reset()
        frontPath.apply {
            val baseY = size.height * (0.85f - lift * 0.16f)
            moveTo(0f, baseY)
            cubicTo(
                size.width * 0.35f,
                size.height * (0.90f - lift * 0.12f - drift),
                size.width * 0.66f,
                size.height * (0.79f - lift * 0.20f + drift),
                size.width,
                size.height * (0.84f - lift * 0.16f),
            )
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(frontPath, color = waveFront.copy(alpha = 0.94f))
    }
}

/** Centered breathing halo and quiet countdown ring cradling the user's resting character pose. */
@Composable
internal fun SanctuaryFocalHalo(
    breathFrame: SanctuaryBreathFrame,
    isActive: Boolean,
    progressFraction: Float,
    accentColor: Color,
    avatarContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clampedProgress = progressFraction.coerceIn(0f, 1f)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(236.dp),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseHaloRadius = size.minDimension * 0.38f * breathFrame.orbScale
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors =
                            listOf(
                                accentColor.copy(alpha = breathFrame.glowAlpha * 0.72f),
                                accentColor.copy(alpha = breathFrame.glowAlpha * 0.20f),
                                Color.Transparent,
                            ),
                        center = center,
                        radius = baseHaloRadius * 1.38f,
                    ),
                radius = baseHaloRadius * 1.38f,
                center = center,
            )
            val ringStroke = if (isActive) 2.5.dp.toPx() else 1.25.dp.toPx()
            val inset = 18.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val topLeft = Offset(inset, inset)
            drawArc(
                color = accentColor.copy(alpha = if (isActive) 0.20f else 0.16f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = ringStroke, cap = StrokeCap.Round),
            )
            if (isActive && clampedProgress > 0.005f) {
                drawArc(
                    color = accentColor.copy(alpha = 0.88f),
                    startAngle = -90f,
                    sweepAngle = 360f * clampedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = ringStroke + 0.5.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(152.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.12f))
                    .border(1.dp, accentColor.copy(alpha = 0.22f), CircleShape),
        ) {
            avatarContent()
        }
    }
}

/** Compact calm duration pill selector (`15m · 30m · 1h · 2h`). */
@Composable
internal fun SanctuaryDurationPills(
    selected: SanctuaryQuickDuration,
    accentColor: Color,
    onSelect: (SanctuaryQuickDuration) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Row(
        modifier = modifier.testTag("alone-time-duration-pills"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (option in SanctuaryQuickDuration.entries) {
            val active = option == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (active) accentColor.copy(alpha = 0.24f) else Color.Transparent
                        )
                        .border(
                            width = 1.dp,
                            color =
                                if (active) accentColor.copy(alpha = 0.72f)
                                else Color.White.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(999.dp),
                        )
                        .semantics { this.selected = active }
                        .clickable(role = Role.Button) {
                            VipiHaptics.selectionTick(view)
                            onSelect(option)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text(
                    text = option.label,
                    color =
                        if (active) Color(0xFFFFF8EEL) else Color(0xFFFFF8EEL).copy(alpha = 0.68f),
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

/** Subtle ambient sound selector (`Rain · Hearth · Breeze · Silence`) without boxy cards. */
@Composable
internal fun SanctuarySoundSelector(
    selected: SanctuarySoundscape,
    accentColor: Color,
    onSelect: (SanctuarySoundscape) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Row(
        modifier = modifier.testTag("alone-time-sound-selector"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (item in SanctuarySoundscape.entries) {
            val active = item == selected
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier.defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (active) Color.White.copy(alpha = 0.12f) else Color.Transparent
                        )
                        .semantics { this.selected = active }
                        .clickable(role = Role.Button) {
                            VipiHaptics.selectionTick(view)
                            onSelect(item)
                        }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                if (active) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(accentColor))
                }
                Text(
                    text = item.label,
                    color =
                        if (active) Color(0xFFFFF8EEL) else Color(0xFFFFF8EEL).copy(alpha = 0.58f),
                    fontSize = 13.5.sp,
                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
    }
}
