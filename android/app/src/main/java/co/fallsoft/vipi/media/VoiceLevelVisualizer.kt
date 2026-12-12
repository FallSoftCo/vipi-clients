package co.fallsoft.vipi.media

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp

internal const val VOICE_WAVEFORM_BAR_COUNT = 28

internal fun smoothVoiceLevel(
    current: Float,
    target: Float,
    motionEnabled: Boolean,
    smoothing: Float = 0.35f,
): Float {
    val clampedTarget = target.coerceIn(0f, 1f)
    if (!motionEnabled) return clampedTarget
    return (current + (clampedTarget - current) * smoothing).coerceIn(0f, 1f)
}

internal class VoiceWaveformBuffer(private val capacity: Int = VOICE_WAVEFORM_BAR_COUNT) {
    val targets = mutableStateListOf<Float>()
    val displayed = mutableStateListOf<Float>()

    fun clear() {
        targets.clear()
        displayed.clear()
    }

    fun pushSample(amplitude: Float, motionEnabled: Boolean) {
        val clamped = amplitude.coerceIn(0f, 1f)
        if (targets.size >= capacity) targets.removeAt(0)
        targets.add(clamped)
        if (displayed.size >= capacity) displayed.removeAt(0)
        displayed.add(if (motionEnabled) clamped * 0.35f else clamped)
    }

    fun refineLatest(amplitude: Float) {
        if (targets.isEmpty()) return
        val last = targets.lastIndex
        val clamped = amplitude.coerceIn(0f, 1f)
        if (clamped > targets[last]) {
            targets[last] = clamped
        }
    }

    fun stepSmoothing(motionEnabled: Boolean) {
        for (i in targets.indices) {
            val target = targets[i]
            if (i < displayed.size) {
                displayed[i] = smoothVoiceLevel(displayed[i], target, motionEnabled)
            } else {
                displayed.add(if (motionEnabled) target * 0.35f else target)
            }
        }
    }
}

@Composable
internal fun VoiceLevels(levels: List<Float>, modifier: Modifier = Modifier) {
    val ink = MaterialTheme.colorScheme.primary
    Canvas(modifier.height(28.dp)) {
        val count = VOICE_WAVEFORM_BAR_COUNT
        val step = size.width / count
        val width = minOf(3.dp.toPx(), step * .55f)
        repeat(count) { i ->
            val value = levels.getOrNull(i - count + levels.size) ?: 0f
            val half = maxOf(1.dp.toPx(), value * size.height * .44f)
            val x = step * (i + .5f)
            drawLine(
                ink,
                Offset(x, size.height / 2 - half),
                Offset(x, size.height / 2 + half),
                width,
                StrokeCap.Round,
            )
        }
    }
}
