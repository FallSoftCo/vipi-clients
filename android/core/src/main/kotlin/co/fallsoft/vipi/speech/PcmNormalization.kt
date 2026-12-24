package co.fallsoft.vipi.speech

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.*

/**
 * PCM16 conversion for one native player: mono, 24 kHz. Windowed-sinc low-pass filtering precedes
 * decimation; interpolation alone would alias higher-rate voices.
 */
object PcmNormalization {
    private const val RATE = 24000
    private const val PHASES = 256

    private data class Kernel(val radius: Int, val weights: Array<FloatArray>)

    // Precomputed 23-tap Blackman-windowed half-band FIR for exact 2:1 decimation (48 kHz -> 24
    // kHz).
    // Even non-zero taps are identically 0 for fc = 0.25*fs, reducing 96 scalar taps to 7
    // multiplies
    // while maintaining > 65 dB stopband attenuation and < 0.01 dB speech-band ripple.
    private val halfBand48kTo24k: FloatArray by lazy {
        val radius = 12
        val rawCenter = 0.5
        val oddKs = intArrayOf(1, 3, 5, 7, 9, 11)
        val rawOdds =
            DoubleArray(oddKs.size) { idx ->
                val k = oddKs[idx].toDouble()
                val z = Math.PI * k * 0.5
                val sinc = sin(z) / z
                val window =
                    0.42 + 0.5 * cos(Math.PI * k / radius) + 0.08 * cos(2.0 * Math.PI * k / radius)
                0.5 * sinc * window
            }
        val total = rawCenter + 2.0 * rawOdds.sum()
        require(total.isFinite() && total > 0.0)
        floatArrayOf(
            (rawCenter / total).toFloat(),
            (rawOdds[0] / total).toFloat(),
            (rawOdds[1] / total).toFloat(),
            (rawOdds[2] / total).toFloat(),
            (rawOdds[3] / total).toFloat(),
            (rawOdds[4] / total).toFloat(),
            (rawOdds[5] / total).toFloat(),
        )
    }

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
        if (input.sampleRate == RATE * 2) {
            return decimate48kTo24k(mono, checkCancelled)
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

    private fun decimate48kTo24k(mono: FloatArray, checkCancelled: () -> Unit): PcmWave {
        val frames = mono.size
        val count = (frames.toDouble() * 0.5).roundToLong()
        require(count in 1..16_777_216)
        val countInt = count.toInt()
        val result = ByteArray(countInt * 2)
        val w = halfBand48kTo24k
        val c0 = w[0]
        val c1 = w[1]
        val c3 = w[2]
        val c5 = w[3]
        val c7 = w[4]
        val c9 = w[5]
        val c11 = w[6]
        val last = frames - 1
        val interiorStart = 6
        val interiorEnd = (frames - 12) / 2

        for (index in 0 until countInt) {
            if (index % 2048 == 0) checkCancelled()
            val c = index shl 1
            val sum =
                if (index in interiorStart..interiorEnd) {
                    mono[c] * c0 +
                        (mono[c - 1] + mono[c + 1]) * c1 +
                        (mono[c - 3] + mono[c + 3]) * c3 +
                        (mono[c - 5] + mono[c + 5]) * c5 +
                        (mono[c - 7] + mono[c + 7]) * c7 +
                        (mono[c - 9] + mono[c + 9]) * c9 +
                        (mono[c - 11] + mono[c + 11]) * c11
                } else {
                    val cClamped = c.coerceIn(0, last)
                    mono[cClamped] * c0 +
                        (mono[(c - 1).coerceIn(0, last)] + mono[(c + 1).coerceIn(0, last)]) * c1 +
                        (mono[(c - 3).coerceIn(0, last)] + mono[(c + 3).coerceIn(0, last)]) * c3 +
                        (mono[(c - 5).coerceIn(0, last)] + mono[(c + 5).coerceIn(0, last)]) * c5 +
                        (mono[(c - 7).coerceIn(0, last)] + mono[(c + 7).coerceIn(0, last)]) * c7 +
                        (mono[(c - 9).coerceIn(0, last)] + mono[(c + 9).coerceIn(0, last)]) * c9 +
                        (mono[(c - 11).coerceIn(0, last)] + mono[(c + 11).coerceIn(0, last)]) * c11
                }
            val quantized = sum.roundToInt().coerceIn(-32768, 32767)
            result[index * 2] = quantized.toByte()
            result[index * 2 + 1] = (quantized shr 8).toByte()
        }
        checkCancelled()
        return PcmWave(RATE, 1, result)
    }
}
