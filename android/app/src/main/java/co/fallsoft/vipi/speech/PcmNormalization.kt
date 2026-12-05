package co.fallsoft.vipi.speech

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

/**
 * PCM16 conversion for one native player: mono, 24 kHz. Windowed-sinc low-pass filtering precedes
 * decimation; interpolation alone would alias higher-rate voices.
 */
internal object PcmNormalization {
    private const val RATE = 24000
    private const val PHASES = 256

    private data class Kernel(val radius: Int, val weights: Array<FloatArray>)

    private val kernels = ConcurrentHashMap<Int, Kernel>()

    private fun kernel(rate: Int): Kernel =
        kernels.getOrPut(rate) {
            val radius = ceil(24.0 * max(1.0, rate.toDouble() / RATE)).toInt()
            val cutoff = min(1.0, RATE.toDouble() / rate) * .95
            Kernel(
                radius,
                Array(PHASES) { phase ->
                    val values =
                        DoubleArray(radius * 2) { index ->
                            val x = index - radius + 1 - phase.toDouble() / PHASES
                            if (abs(x) >= radius) 0.0
                            else {
                                val z = Math.PI * x * cutoff
                                val sinc = if (abs(z) < 1e-12) 1.0 else sin(z) / z
                                cutoff *
                                    sinc *
                                    (.42 +
                                        .5 * cos(Math.PI * x / radius) +
                                        .08 * cos(2 * Math.PI * x / radius))
                            }
                        }
                    val total = values.sum()
                    require(total.isFinite() && total > 0)
                    FloatArray(radius * 2) { index -> (values[index] / total).toFloat() }
                },
            )
        }

    fun normalize(input: PcmWave, checkCancelled: () -> Unit = {}): PcmWave {
        require(input.sampleRate in 8000..96000 && input.channels in 1..2)
        require(input.samples.isNotEmpty() && input.samples.size % (input.channels * 2) == 0)
        if (input.sampleRate == RATE && input.channels == 1) {
            checkCancelled()
            return input
        }
        val frames = input.samples.size / (2 * input.channels)
        val raw = input.samples
        val mono = FloatArray(frames)
        if (input.channels == 1) {
            for (i in 0 until frames) {
                val at = i * 2
                mono[i] =
                    ((raw[at].toInt() and 255) or (raw[at + 1].toInt() shl 8)).toShort().toFloat()
            }
        } else {
            for (i in 0 until frames) {
                val at = i * 4
                val left =
                    ((raw[at].toInt() and 255) or (raw[at + 1].toInt() shl 8)).toShort().toInt()
                val right =
                    ((raw[at + 2].toInt() and 255) or (raw[at + 3].toInt() shl 8)).toShort().toInt()
                mono[i] = (left + right) * 0.5f
            }
        }
        checkCancelled()
        if (input.sampleRate == RATE) {
            val result = ByteArray(frames * 2)
            for (i in 0 until frames) {
                val quantized = mono[i].roundToInt().coerceIn(-32768, 32767)
                result[i * 2] = quantized.toByte()
                result[i * 2 + 1] = (quantized shr 8).toByte()
            }
            return PcmWave(RATE, 1, result)
        }
        val count = (frames.toDouble() * RATE / input.sampleRate).roundToLong()
        require(count in 1..16_777_216)
        val countInt = count.toInt()
        val result = ByteArray(countInt * 2)
        val filter = kernel(input.sampleRate)
        val radius = filter.radius
        val tapCount = radius * 2
        val step = input.sampleRate.toDouble() / RATE
        val lastFrame = frames - 1
        for (index in 0 until countInt) {
            if (index % 2048 == 0) checkCancelled()
            val position = index * step
            var base = floor(position).toInt()
            var phase = ((position - base) * PHASES).roundToInt()
            if (phase == PHASES) {
                base++
                phase = 0
            }
            val weights = filter.weights[phase]
            var sum = 0f
            val firstTap = base - radius + 1
            if (firstTap >= 0 && firstTap + tapCount <= frames) {
                for (tap in 0 until tapCount) {
                    sum += mono[firstTap + tap] * weights[tap]
                }
            } else {
                for (tap in 0 until tapCount) {
                    val sampleIdx = (firstTap + tap).coerceIn(0, lastFrame)
                    sum += mono[sampleIdx] * weights[tap]
                }
            }
            val quantized = sum.roundToInt().coerceIn(-32768, 32767)
            result[index * 2] = quantized.toByte()
            result[index * 2 + 1] = (quantized shr 8).toByte()
        }
        checkCancelled()
        return PcmWave(RATE, 1, result)
    }
}
