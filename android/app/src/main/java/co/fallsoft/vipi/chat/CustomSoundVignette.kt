package co.fallsoft.vipi.chat

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.mebot.MeThemeResolvedColors
import co.fallsoft.vipi.mirror.MirrorActiveClipInstance
import co.fallsoft.vipi.mirror.MirrorAvatarCanvas
import co.fallsoft.vipi.mirror.MirrorAvatarStageOptions
import co.fallsoft.vipi.mirror.MirrorCatalog
import co.fallsoft.vipi.mirror.MirrorFraming
import co.fallsoft.vipi.mirror.MirrorIdentityDescriptor
import co.fallsoft.vipi.mirror.MirrorRenderSurface
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Pure JVM-testable state & wave math driving the animated character chime vignette inside Custom
 * Sounds (`#36`). Every preset tap or recording preview increments [pulseSequence] and animates
 * concentric chime arcs plus rising musical notes around the user's character.
 */
internal data class CustomSoundPreviewPulseState(
    val activePresetId: String? = null,
    val pulseSequence: Int = 0,
    val isAnimating: Boolean = false,
    val lastLabel: String? = null,
    val isRecording: Boolean = false,
) {
    fun triggerPreview(presetId: String, label: String): CustomSoundPreviewPulseState =
        copy(
            activePresetId = presetId,
            pulseSequence = pulseSequence + 1,
            isAnimating = true,
            lastLabel = label.trim().ifEmpty { null },
        )

    fun completePreview(): CustomSoundPreviewPulseState = copy(isAnimating = false)

    fun withRecording(recording: Boolean): CustomSoundPreviewPulseState =
        copy(
            isRecording = recording,
            pulseSequence = if (recording) pulseSequence + 1 else pulseSequence,
        )

    companion object {
        /** Normalized expanding ring progress in `[0f, 1f]` staggered across concentric arcs. */
        fun waveRingProgress(phase: Float, ringIndex: Int, ringCount: Int = 3): Float {
            val safeCount = ringCount.coerceAtLeast(1)
            val offset = ringIndex.toFloat() / safeCount.toFloat()
            val raw = (phase.coerceIn(0f, 1f) + offset) % 1f
            return raw.coerceIn(0f, 1f)
        }

        /** `(dxFraction, dyFraction)` floating curve for rising musical note glyphs. */
        fun noteFloatOffset(phase: Float, noteIndex: Int): Pair<Float, Float> {
            val p = ((phase.coerceIn(0f, 1f) + noteIndex * 0.27f) % 1f)
            val side = if (noteIndex % 2 == 0) -1f else 1f
            val sway = sin(p * PI.toFloat() * 2f) * 0.035f
            val dx = side * (0.24f + noteIndex * 0.04f) + sway
            val dy = 0.08f - p * 0.34f
            return dx to dy
        }
    }
}

/**
 * Large animated character vignette (`236dp` open-canvas stage) illustrating Custom Sounds
 * visually: renders the user's real [MirrorAvatarCanvas] surrounded by live expanding chime wave
 * arcs and rising musical notes whenever a sound is tapped, previewed, or recorded.
 */
@Composable
internal fun CustomSoundCharacterVignette(
    identity: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    colors: MeThemeResolvedColors,
    pulseState: CustomSoundPreviewPulseState,
    idleCaption: String,
    recordingCaption: String,
    modifier: Modifier = Modifier,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val pulseProgress = remember { Animatable(0f) }
    val characterBounce = remember { Animatable(1f) }
    val infinite = rememberInfiniteTransition(label = "custom-sound-ambient")
    val ambientPhase by
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(durationMillis = 2800, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "sound-ambient-phase",
        )

    LaunchedEffect(pulseState.pulseSequence, motionEnabled) {
        if (pulseState.pulseSequence == 0) return@LaunchedEffect
        if (!motionEnabled) {
            pulseProgress.snapTo(0.45f)
            characterBounce.snapTo(1f)
            return@LaunchedEffect
        }
        pulseProgress.snapTo(0f)
        characterBounce.snapTo(1.06f)
        characterBounce.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        )
        pulseProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 920, easing = FastOutSlowInEasing),
        )
    }

    val liveArcPhase =
        when {
            pulseState.isRecording && motionEnabled -> ambientPhase
            pulseState.isAnimating && motionEnabled -> pulseProgress.value
            pulseState.pulseSequence > 0 -> 0.38f
            else -> ambientPhase * 0.25f
        }
    val showReactive = pulseState.isAnimating || pulseState.isRecording
    val activeClips =
        remember(showReactive) {
            if (showReactive) listOf(MirrorActiveClipInstance(clipId = "wave_hi")) else emptyList()
        }
    val ringColor = if (pulseState.isRecording) Color(0xFFD96452) else colors.accentSwatch
    val caption =
        when {
            pulseState.isRecording -> recordingCaption
            pulseState.lastLabel != null && pulseState.isAnimating -> "♪ ${pulseState.lastLabel}"
            pulseState.lastLabel != null -> "♪ ${pulseState.lastLabel}"
            else -> idleCaption
        }

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = 258.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            colors.horizonSky.skyTop,
                            colors.horizonSky.skyMid,
                            colors.horizonSky.skyHorizon,
                        )
                    )
                )
                .border(1.dp, colors.separator.copy(alpha = 0.72f), RoundedCornerShape(28.dp))
                .testTag("custom-sound-character-vignette"),
    ) {
        // Concentric animated chime wave arcs radiating around the character
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(size.width * 0.5f, size.height * 0.42f)
            val baseRadius = size.minDimension * 0.22f
            val maxExtra = size.minDimension * 0.30f
            for (i in 0 until 3) {
                val p = CustomSoundPreviewPulseState.waveRingProgress(liveArcPhase, i, 3)
                val alpha = if (showReactive) (1f - p) * 0.52f else (1f - p) * 0.18f
                val radius = baseRadius + p * maxExtra
                drawCircle(
                    color = ringColor.copy(alpha = alpha.coerceIn(0f, 1f)),
                    radius = radius,
                    center = center,
                    style = Stroke(width = if (showReactive) 4.5f else 2.5f, cap = StrokeCap.Round),
                )
            }
            // Side sound-wave brackets flanking the avatar for immediate visual affordance
            val bracketAlpha = if (showReactive) 0.70f else 0.32f
            for (dir in listOf(-1f, 1f)) {
                for (waveIdx in 0 until 2) {
                    val spread = 78.dp.toPx() + waveIdx * 18.dp.toPx()
                    val r = 24.dp.toPx() + waveIdx * 10.dp.toPx()
                    val startAngle = if (dir > 0) -38f else 142f
                    drawArc(
                        color = ringColor.copy(alpha = bracketAlpha - waveIdx * 0.14f),
                        startAngle = startAngle,
                        sweepAngle = 76f,
                        useCenter = false,
                        topLeft = Offset(center.x + dir * spread - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }

        // Animated rising musical notes
        if (motionEnabled || pulseState.pulseSequence > 0) {
            val glyphs = listOf("♪", "♫", "♪")
            glyphs.forEachIndexed { idx, glyph ->
                val (dxFrac, dyFrac) =
                    CustomSoundPreviewPulseState.noteFloatOffset(
                        phase = if (showReactive) ambientPhase else 0.25f,
                        noteIndex = idx,
                    )
                val noteAlpha = if (showReactive) 0.92f else 0.48f
                Text(
                    text = glyph,
                    color = Color(0xFF2B1B24).copy(alpha = noteAlpha),
                    fontSize = if (idx == 1) 24.sp else 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier =
                        Modifier.offset {
                            IntOffset(
                                (dxFrac * 300.dp.toPx()).roundToInt(),
                                (dyFrac * 180.dp.toPx()).roundToInt(),
                            )
                        },
                )
            }
        }

        // User's live character stacked cleanly above the pill with 10.dp separation
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(top = 10.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MirrorAvatarCanvas(
                identity = identity,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                activeClips = activeClips,
                reduceMotion = !motionEnabled,
                stageOptions =
                    MirrorAvatarStageOptions(borderless = true, framing = MirrorFraming.FULL_BODY),
                modifier =
                    Modifier.size(196.dp).graphicsLayer {
                        scaleX = characterBounce.value
                        scaleY = characterBounce.value
                    },
            )

            // High-contrast status pill at bottom edge of the vignette
            Surface(
                shape = CircleShape,
                color = Color(0xFFFFFAF3).copy(alpha = 0.92f),
                border = BorderStroke(1.dp, Color(0xFF2B1B24).copy(alpha = 0.14f)),
                modifier = Modifier.testTag("custom-sound-vignette-caption"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier =
                            Modifier.size(8.dp)
                                .clip(CircleShape)
                                .background(if (showReactive) ringColor else Color(0xFF6B9C88))
                    )
                    Column {
                        Text(
                            text = caption,
                            color = Color(0xFF2B1B24),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
