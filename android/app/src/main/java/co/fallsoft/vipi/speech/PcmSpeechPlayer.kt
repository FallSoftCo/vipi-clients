package co.fallsoft.vipi.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import co.fallsoft.vipi.core.suspendRunCatching
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

internal class PlaybackSpeedUnsupportedException(
    val requestedSpeed: Float,
    cause: Throwable? = null,
) : IllegalStateException("AudioTrack rejected playback speed $requestedSpeed", cause)

/** One stream for all language spans. Native backpressure bounds queued PCM. */
internal class PcmSpeechPlayer(
    private val rate: Int,
    private val channels: Int,
    attributes: AudioAttributes,
    private val playbackSpeed: Float = SpeechCadencePolicy.NORMAL_RATE,
    private val requirePlaybackSpeed: Boolean = false,
    private val playbackParamsApplier: (AudioTrack, PlaybackParams) -> Unit =
        { audioTrack, params ->
            audioTrack.playbackParams = params
        },
) : AutoCloseable {
    private val channelMask =
        if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
    private val minimum =
        AudioTrack.getMinBufferSize(rate, channelMask, AudioFormat.ENCODING_PCM_16BIT).also {
            require(it > 0)
        }
    private val track =
        AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setChannelMask(channelMask)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(minimum * 4)
            .build()
    private val closed = AtomicBoolean(false)
    private var started = false
    private var frames = 0L
    private var lastSpeedError: Throwable? = null
    var playbackParamsApplied: Boolean = playbackSpeed == SpeechCadencePolicy.NORMAL_RATE
        private set

    val playedFrames
        get() = if (closed.get()) 0L else track.playbackHeadPosition.toLong() and 0xffffffffL

    val underruns
        get() = if (closed.get()) 0 else track.underrunCount

    init {
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED)
            applyPlaybackSpeed()
        } catch (error: Throwable) {
            closed.set(true)
            runCatching { track.release() }
            throw error
        }
    }

    private fun applyPlaybackSpeed(): Boolean {
        if (playbackSpeed == SpeechCadencePolicy.NORMAL_RATE) {
            playbackParamsApplied = true
            return true
        }
        val result = runCatching {
            val params = PlaybackParams().setSpeed(playbackSpeed).setPitch(1.0f)
            playbackParamsApplier(track, params)
        }
        playbackParamsApplied = result.isSuccess
        if (result.isFailure) lastSpeedError = result.exceptionOrNull()
        return result.isSuccess
    }

    suspend fun append(wave: PcmWave, onStart: suspend () -> Unit) {
        require(wave.sampleRate == track.sampleRate && wave.channels == channels)
        var offset = 0
        while (offset < wave.samples.size) {
            currentCoroutineContext().ensureActive()
            check(!closed.get())
            // Prime one minimum buffer before starting, then let the native 4x ring
            // apply backpressure. No independent players or inserted join gaps.
            val count = minOf(minimum, wave.samples.size - offset)
            val written = track.write(wave.samples, offset, count, AudioTrack.WRITE_BLOCKING)
            check(written > 0) { "PCM output failed" }
            offset += written
            frames += written / (channels * 2)
            if (!started) {
                track.play()
                if (!playbackParamsApplied) applyPlaybackSpeed()
                if (
                    requirePlaybackSpeed &&
                        playbackSpeed != SpeechCadencePolicy.NORMAL_RATE &&
                        !playbackParamsApplied
                ) {
                    suspendRunCatching { track.pause() }
                    suspendRunCatching { track.flush() }
                    close()
                    throw PlaybackSpeedUnsupportedException(playbackSpeed, lastSpeedError)
                }
                started = true
                onStart()
            }
        }
    }

    suspend fun finish() {
        val spokenFrames = frames
        var drainWaitFrames = 0L
        if (started && !closed.get()) {
            // Android AudioFlinger's WSOLA time-stretcher (PlaybackParams speed != 1.0) and
            // MODE_STREAM HAL buffers hold ~120-240 ms of output pipeline latency before audio
            // reaches the speaker. Always append a 240 ms zero-amplitude drain pad and wait for
            // the pipeline flush so AudioTrack.stop() never clips the final word of any utterance.
            val drainFrames = (rate * DRAIN_PAD_MS) / 1000L
            val drainBytes = ByteArray(drainFrames.toInt() * channels * 2)
            var drainOffset = 0
            while (drainOffset < drainBytes.size && !closed.get()) {
                currentCoroutineContext().ensureActive()
                val chunk = minOf(minimum, drainBytes.size - drainOffset)
                val written = track.write(drainBytes, drainOffset, chunk, AudioTrack.WRITE_BLOCKING)
                if (written <= 0) break
                drainOffset += written
            }
            val writtenDrainFrames = drainOffset.toLong() / (channels * 2)
            drainWaitFrames = minOf(writtenDrainFrames, (rate * DRAIN_WAIT_MS) / 1000L)
        }
        val targetFrames = spokenFrames + drainWaitFrames
        val effectiveRate = if (playbackParamsApplied) playbackSpeed.coerceIn(0.5f, 2.0f) else 1.0f
        val expectedMs = ((targetFrames * 1000L) / rate.coerceAtLeast(1) / effectiveRate).toLong()
        val timeoutMs = maxOf(10_000L, expectedMs + 5_000L)
        withTimeout(timeoutMs) {
            val startedAt = System.nanoTime()
            var lastHead = -1L
            var stalledSinceNs = startedAt
            while ((track.playbackHeadPosition.toLong() and 0xffffffffL) < targetFrames) {
                currentCoroutineContext().ensureActive()
                check(!closed.get())
                val head = track.playbackHeadPosition.toLong() and 0xffffffffL
                val now = System.nanoTime()
                if (head != lastHead) {
                    lastHead = head
                    stalledSinceNs = now
                } else if (
                    (now - startedAt) / 1_000_000L >= expectedMs + 400L &&
                        (now - stalledSinceNs) / 1_000_000L >= 400L
                ) {
                    break
                }
                delay(10)
            }
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
        track.release()
    }

    companion object {
        internal const val DRAIN_PAD_MS = 240L
        internal const val DRAIN_WAIT_MS = 200L
    }
}
