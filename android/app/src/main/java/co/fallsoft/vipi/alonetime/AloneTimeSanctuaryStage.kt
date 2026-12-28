package co.fallsoft.vipi.alonetime

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.ui.VipiHaptics
import kotlin.math.PI
import kotlin.math.cos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
            orbScale = 0.78f + expansion * 0.36f,
            horizonLift = expansion * 0.14f,
            glowAlpha = 0.24f + expansion * 0.32f,
            secondsRemainingInPhase = ((remainingMs + 999L) / 1_000L).toInt().coerceAtLeast(1),
        )
    }

    private fun smoothCosine(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        return (0.5 - 0.5 * cos(clamped * PI)).toFloat()
    }
}

/** Tactile quick duration pill options for the Sanctuary (`5m · 15m · 30m · 1h`). */
internal enum class SanctuaryQuickDuration(
    val label: String,
    val minutes: Int,
    val durationMs: Long,
) {
    M5("5m", 5, 5L * 60_000L),
    M15("15m", 15, 15L * 60_000L),
    M30("30m", 30, 30L * 60_000L),
    H1("1h", 60, 60L * 60_000L),
}

/** Full-bleed Living Breathing Horizon stage synced to the 4s-4s-6s breath wave. */
@Composable
internal fun SanctuaryBreathingHorizonStage(
    breathingActive: Boolean,
    motionEnabled: Boolean,
    isFloorActive: Boolean,
    displayTimeLabel: String,
    subtitleLabel: String,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    var breathElapsedMs by remember { mutableLongStateOf(0L) }
    var lastPhase by remember { mutableStateOf(SanctuaryBreathPhase.INHALE) }
    val backHillPath = remember { Path() }
    val frontHillPath = remember { Path() }

    val animateLoop = breathingActive && motionEnabled && isFloorActive
    LaunchedEffect(animateLoop) {
        if (!animateLoop) return@LaunchedEffect
        val startMs = System.currentTimeMillis() - breathElapsedMs
        while (true) {
            breathElapsedMs = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
            val currentPhase = SanctuaryBreathEngine.sample(breathElapsedMs).phase
            if (currentPhase != lastPhase) {
                lastPhase = currentPhase
                VipiHaptics.selectionTick(view)
            }
            delay(33L)
        }
    }

    val frame =
        if (breathingActive)
            SanctuaryBreathEngine.sample(if (animateLoop) breathElapsedMs else 2_000L)
        else SanctuaryBreathFrame(SanctuaryBreathPhase.INHALE, 0f, 0.92f, 0.04f, 0.28f, 4)

    val topSky = lerp(Color(0xFF19152AL), Color(0xFF2B2246L), frame.horizonLift * 4f)
    val midSky = lerp(Color(0xFF34274BL), Color(0xFF6B4263L), frame.horizonLift * 4.2f)
    val horizonGlow = lerp(Color(0xFF7B4D5EL), Color(0xFFE7A27CL), frame.horizonLift * 4.5f)
    val lunarGold = Color(0xFFF7D6A8L)

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush =
                    Brush.verticalGradient(
                        0.0f to topSky,
                        0.52f to midSky,
                        0.82f to horizonGlow,
                        1.0f to Color(0xFF1D1629L),
                    )
            )
            // Soft twilight stars
            val stars =
                listOf(
                    0.14f to 0.16f,
                    0.29f to 0.10f,
                    0.74f to 0.13f,
                    0.86f to 0.24f,
                    0.62f to 0.21f,
                    0.19f to 0.31f,
                )
            for ((fx, fy) in stars) {
                drawCircle(
                    color = lunarGold.copy(alpha = 0.28f + frame.horizonLift),
                    radius = 1.6.dp.toPx(),
                    center = Offset(size.width * fx, size.height * fy),
                )
            }

            // Rising / breathing sun-moon wave behind layered hills
            val orbCenterY = size.height * (0.50f - frame.horizonLift * 0.55f)
            val orbCenter = Offset(size.width * 0.5f, orbCenterY)
            val baseRadius = size.minDimension * 0.23f
            val r = baseRadius * frame.orbScale

            drawCircle(
                brush =
                    Brush.radialGradient(
                        listOf(
                            lunarGold.copy(alpha = frame.glowAlpha * 0.85f),
                            Color(0xFFEFA886L).copy(alpha = frame.glowAlpha * 0.42f),
                            Color.Transparent,
                        ),
                        center = orbCenter,
                        radius = r * 2.15f,
                    ),
                radius = r * 2.15f,
                center = orbCenter,
            )
            drawCircle(
                color = lunarGold.copy(alpha = 0.16f),
                radius = r * 1.28f,
                center = orbCenter,
                style = Stroke(width = 1.5.dp.toPx()),
            )
            drawCircle(
                brush =
                    Brush.radialGradient(
                        listOf(Color(0xFFFFF4E1L), lunarGold, Color(0xFFDDA17CL)),
                        center = Offset(orbCenter.x - r * 0.18f, orbCenter.y - r * 0.18f),
                        radius = r * 1.2f,
                    ),
                radius = r,
                center = orbCenter,
            )

            // Back rolling horizon ridge
            backHillPath.reset()
            backHillPath.apply {
                moveTo(0f, size.height * 0.78f)
                cubicTo(
                    size.width * 0.28f,
                    size.height * (0.64f - frame.horizonLift * 0.18f),
                    size.width * 0.68f,
                    size.height * (0.72f - frame.horizonLift * 0.12f),
                    size.width,
                    size.height * 0.66f,
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(backHillPath, color = Color(0xFF392745L).copy(alpha = 0.88f))

            // Front calm silhouette ridge
            frontHillPath.reset()
            frontHillPath.apply {
                moveTo(0f, size.height * 0.84f)
                cubicTo(
                    size.width * 0.34f,
                    size.height * 0.90f,
                    size.width * 0.66f,
                    size.height * 0.74f,
                    size.width,
                    size.height * 0.83f,
                )
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                close()
            }
            drawPath(frontHillPath, color = Color(0xFF1F182DL))
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(horizontal = 24.dp),
        ) {
            Text(
                text = displayTimeLabel,
                color = Color(0xFFFFF6ECL),
                fontFamily = FontFamily.Serif,
                fontSize = 48.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = (-1).sp,
            )
            Text(
                text =
                    if (breathingActive) {
                        "${frame.phase.label} · ${frame.secondsRemainingInPhase}s"
                    } else {
                        subtitleLabel
                    },
                color = Color(0xFFF5E6D6L),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * Opal-style "Hold to Enter Sanctuary" orb with animated circular progress ring + haptic commit.
 */
@Composable
internal fun SanctuaryHoldToEnterOrb(
    label: String,
    hint: String,
    lunarGold: Color,
    motionEnabled: Boolean,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val progress = remember { Animatable(0f) }
    var holding by remember { mutableStateOf(false) }
    val latestOnCommit by rememberUpdatedState(onCommit)
    val latestMotionEnabled by rememberUpdatedState(motionEnabled)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(124.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = label
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                holding = true
                                VipiHaptics.selectionTick(view)
                                val animJob = scope.launch {
                                    progress.snapTo(0f)
                                    progress.animateTo(
                                        targetValue = 1f,
                                        animationSpec =
                                            tween(
                                                durationMillis =
                                                    if (latestMotionEnabled) 900 else 250,
                                                easing = LinearEasing,
                                            ),
                                    )
                                    if (holding) {
                                        VipiHaptics.voiceLockSnap(view)
                                        latestOnCommit()
                                        progress.snapTo(0f)
                                        holding = false
                                    }
                                }
                                tryAwaitRelease()
                                holding = false
                                if (animJob.isActive) {
                                    animJob.cancel()
                                    scope.launch { progress.animateTo(0f, tween(180)) }
                                }
                            }
                        )
                    },
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 5.dp.toPx()
                val inset = stroke * 1.2f
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                drawCircle(
                    brush =
                        Brush.radialGradient(
                            listOf(
                                lunarGold.copy(alpha = if (holding) 0.36f else 0.20f),
                                Color.Transparent,
                            )
                        )
                )
                drawArc(
                    color = Color.White.copy(alpha = 0.20f),
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = stroke, cap = StrokeCap.Round),
                )
                if (progress.value > 0.01f) {
                    drawArc(
                        color = lunarGold,
                        startAngle = -90f,
                        sweepAngle = progress.value * 360f,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = stroke + 1.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(92.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                listOf(Color(0xFFFFF1D8L), lunarGold, Color(0xFFC98B68L))
                            )
                        ),
            ) {
                Text(
                    text = if (holding) "Breathing…" else label,
                    color = Color(0xFF23182EL),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
        Text(
            text = hint,
            color = Color(0xFFD9CBD8L),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/** Tactile ambient soundscape selector row backed by [SanctuaryAmbientAudioEngine]. */
@Composable
internal fun SanctuarySoundscapeStrip(
    selected: SanctuarySoundscape,
    onSelect: (SanctuarySoundscape) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (item in SanctuarySoundscape.entries) {
            val active = item == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.weight(1f)
                        .defaultMinSize(minHeight = 46.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (active) Color(0xFFF5D1A2L).copy(alpha = 0.24f)
                            else Color.White.copy(alpha = 0.08f)
                        )
                        .border(
                            width = 1.dp,
                            color =
                                if (active) Color(0xFFF5D1A2L).copy(alpha = 0.72f)
                                else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(16.dp),
                        )
                        .clickable(role = Role.Button) {
                            VipiHaptics.selectionTick(view)
                            onSelect(item)
                        }
                        .padding(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = item.glyph,
                        color = if (active) Color(0xFFFFF6ECL) else Color(0xFFD9CBD8L),
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = item.label,
                        color = if (active) Color(0xFFFFF6ECL) else Color(0xFFD9CBD8L),
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Quick tactile duration pills (`5m · 15m · 30m · 1h`). */
@Composable
internal fun SanctuaryDurationPillRow(
    selected: SanctuaryQuickDuration,
    onSelect: (SanctuaryQuickDuration) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (option in SanctuaryQuickDuration.entries) {
            val active = option == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(
                            if (active) Color(0xFFF5D1A2L) else Color.White.copy(alpha = 0.10f)
                        )
                        .border(
                            1.dp,
                            if (active) Color(0xFFF5D1A2L) else Color.White.copy(alpha = 0.20f),
                            RoundedCornerShape(999.dp),
                        )
                        .clickable(role = Role.Button) {
                            VipiHaptics.selectionTick(view)
                            onSelect(option)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = option.label,
                    color = if (active) Color(0xFF221A30L) else Color(0xFFFFF6ECL),
                    fontSize = 13.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

/** Real interactive quiet-idea card replacing dead no-op shelf rows. */
@Composable
internal fun SanctuaryInteractiveIdeaCard(
    glyph: String,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .defaultMinSize(minHeight = 58.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(accent.copy(alpha = 0.10f))
                .border(1.dp, accent.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text = glyph, color = accent, fontSize = 20.sp)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(text = subtitle, color = accent.copy(alpha = 0.78f), fontSize = 12.sp)
        }
        Text(text = "→", color = accent.copy(alpha = 0.8f), fontSize = 16.sp)
    }
}
