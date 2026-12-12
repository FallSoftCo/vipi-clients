package co.fallsoft.vipi.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

internal data class TypingDotTransform(
    val alpha: Float,
    val scale: Float,
    val translationYDp: Float,
)

internal object TypingDotMotion {
    const val CYCLE_MS = 1200f
    const val STAGGER_MS = 160f
    val REDUCED_MOTION_ALPHAS = floatArrayOf(0.45f, 0.70f, 0.95f)

    fun sample(dotIndex: Int, elapsedMs: Float, motionEnabled: Boolean): TypingDotTransform {
        if (!motionEnabled) {
            return TypingDotTransform(
                alpha = REDUCED_MOTION_ALPHAS[dotIndex.coerceIn(0, 2)],
                scale = 1f,
                translationYDp = 0f,
            )
        }
        val shifted = elapsedMs - dotIndex * STAGGER_MS
        val phase = ((shifted / CYCLE_MS) * 2.0 * Math.PI).toFloat()
        val base = (0.5f * (1f + sin(phase))).coerceIn(0f, 1f)
        val wave = base.pow(1.5f)
        return TypingDotTransform(
            alpha = 0.38f + (0.95f - 0.38f) * wave,
            scale = 0.85f + (1.10f - 0.85f) * wave,
            translationYDp = -2.2f * wave,
        )
    }
}

@Composable
internal fun TypingIndicatorBubble(
    peerName: String,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val density = LocalDensity.current
    val typingLabel = stringResource(R.string.chat_typing, peerName)
    var elapsedMs by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(motionEnabled) {
        if (!motionEnabled) {
            elapsedMs = 0f
            return@LaunchedEffect
        }
        var startNanos = 0L
        while (isActive) {
            withFrameNanos { now ->
                if (startNanos == 0L) startNanos = now
                elapsedMs = ((now - startNanos) / 1_000_000f) % TypingDotMotion.CYCLE_MS
            }
            delay(16)
        }
    }
    ConversationTranscriptItem {
        Row(modifier = modifier.fillMaxWidth()) {
            ChatBubbleFrame(
                outgoing = false,
                modifier =
                    Modifier.testTag("conversation-typing").semantics(mergeDescendants = true) {
                        contentDescription = typingLabel
                        text = AnnotatedString(typingLabel)
                        liveRegion = LiveRegionMode.Polite
                    },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(3) { index ->
                        Box(
                            Modifier.size(7.dp)
                                .graphicsLayer {
                                    val sample =
                                        TypingDotMotion.sample(index, elapsedMs, motionEnabled)
                                    alpha = sample.alpha
                                    scaleX = sample.scale
                                    scaleY = sample.scale
                                    translationY = with(density) { sample.translationYDp.dp.toPx() }
                                }
                                .background(palette.secondary, CircleShape)
                        )
                    }
                }
            }
        }
    }
}
