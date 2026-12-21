package co.fallsoft.vipi.speech

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import co.fallsoft.vipi.core.suspendRunCatching
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

internal class PlaybackSpeedUnsupportedException(
    val requestedSpeed: Float,
    cause: Throwable? = null,
) : IllegalStateException("AudioTrack rejected playback speed $requestedSpeed", cause)

/** Thin hardware seam so IO single-ownership of stop/release is verifiable under concurrency. */
internal interface PcmAudioTrackOps {
    val sampleRate: Int
    val state: Int
    val playState: Int
    val playbackHeadPosition: Int
    val underrunCount: Int

    fun setPlaybackParams(params: PlaybackParams)

    fun writeBlocking(data: ByteArray, offset: Int, count: Int): Int

    fun play()

    fun pause()

    fun flush()

    fun stop()

    fun release()
}

private class AndroidAudioTrackOps(
    private val track: AudioTrack,
    private val playbackParamsApplier: (AudioTrack, PlaybackParams) -> Unit,
) : PcmAudioTrackOps {
    override val sampleRate: Int
        get() = track.sampleRate

    override val state: Int
        get() = track.state

    override val playState: Int
        get() = track.playState

    override val playbackHeadPosition: Int
        get() = track.playbackHeadPosition

    override val underrunCount: Int
        get() = track.underrunCount

    override fun setPlaybackParams(params: PlaybackParams) {
        playbackParamsApplier(track, params)
    }

    override fun writeBlocking(data: ByteArray, offset: Int, count: Int): Int =
        track.write(data, offset, count, AudioTrack.WRITE_BLOCKING)

    override fun play() = track.play()

    override fun pause() = track.pause()

    override fun flush() = track.flush()

    override fun stop() = track.stop()

    override fun release() = track.release()
}

/**
 * One stream for all language spans. Native backpressure bounds queued PCM. The IO playback
 * coroutine owns `stop()` and `release()` exclusively via [useOnOwnerThread]; cross-thread callers
 * signal [requestStop] without ever touching native `AudioTrack` teardown.
 */
internal class PcmSpeechPlayer
internal constructor(
    private val rate: Int,
    private val channels: Int,
    private val minimum: Int,
    private val track: PcmAudioTrackOps,
    private val playbackSpeed: Float = SpeechCadencePolicy.NORMAL_RATE,
    private val requirePlaybackSpeed: Boolean = false,
) : AutoCloseable {
    constructor(
        rate: Int,
        channels: Int,
        attributes: AudioAttributes,
        playbackSpeed: Float = SpeechCadencePolicy.NORMAL_RATE,
        requirePlaybackSpeed: Boolean = false,
        playbackParamsApplier: (AudioTrack, PlaybackParams) -> Unit = { audioTrack, params ->
            audioTrack.playbackParams = params
        },
    ) : this(
        rate = rate,
        channels = channels,
        minimum = minBufferBytes(rate, channels),
        track =
            AndroidAudioTrackOps(
                AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(rate)
                            .setChannelMask(channelMaskFor(channels))
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .setBufferSizeInBytes(minBufferBytes(rate, channels) * 4)
                    .build(),
                playbackParamsApplier,
            ),
        playbackSpeed = playbackSpeed,
        requirePlaybackSpeed = requirePlaybackSpeed,
    )

    private val stateLock = Any()
    private var ownerActive = false
    private var released = false
    private val stopRequested = AtomicBoolean(false)
    @Volatile private var cachedPlayedFrames = 0L
    @Volatile private var cachedUnderruns = 0
    private var started = false
    private var frames = 0L
    private var lastSpeedError: Throwable? = null
    @Volatile
    var playbackParamsApplied: Boolean = playbackSpeed == SpeechCadencePolicy.NORMAL_RATE
        private set

    val playedFrames: Long
        get() = cachedPlayedFrames

    val underruns: Int
        get() = cachedUnderruns

    init {
        try {
            check(track.state == AudioTrack.STATE_INITIALIZED)
            applyPlaybackSpeed()
        } catch (error: Throwable) {
            synchronized(stateLock) { released = true }
            stopRequested.set(true)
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
            track.setPlaybackParams(params)
        }
        playbackParamsApplied = result.isSuccess
        if (result.isFailure) lastSpeedError = result.exceptionOrNull()
        return result.isSuccess
    }

    private fun refreshMetricsOnOwner() {
        cachedPlayedFrames = track.playbackHeadPosition.toLong() and 0xffffffffL
        cachedUnderruns = track.underrunCount
    }

    private fun releaseTrackOnCurrentThread() {
        runCatching {
            if (started && track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.stop()
            }
        }
        runCatching { track.release() }
        cachedPlayedFrames = 0L
        cachedUnderruns = 0
    }

    private fun finishOwnerAndReleaseIfNeeded() {
        val shouldRelease =
            synchronized(stateLock) {
                ownerActive = false
                if (!released) {
                    released = true
                    true
                } else false
            }
        if (shouldRelease) {
            releaseTrackOnCurrentThread()
        }
    }

    /**
     * Marks the caller (the IO playback coroutine) as the sole owner of `AudioTrack.stop()` and
     * `AudioTrack.release()` for the duration of [block], guaranteeing teardown happens strictly on
     * this owner thread after all blocking writes and head-position reads exit.
     */
    suspend fun <T> useOnOwnerThread(block: suspend () -> T): T {
        val entered =
            synchronized(stateLock) {
                if (released || stopRequested.get() || ownerActive) {
                    false
                } else {
                    ownerActive = true
                    true
                }
            }
        if (!entered) {
            throw CancellationException("PCM playback stopped")
        }
        try {
            return block()
        } finally {
            finishOwnerAndReleaseIfNeeded()
        }
    }

    /** Non-blocking cancellation signal safe from Main or any other thread. */
    fun requestStop() {
        stopRequested.set(true)
    }

    suspend fun append(wave: PcmWave, onStart: suspend () -> Unit) {
        require(wave.sampleRate == track.sampleRate && wave.channels == channels)
        var offset = 0
        while (offset < wave.samples.size) {
            currentCoroutineContext().ensureActive()
            if (stopRequested.get()) throw CancellationException("PCM playback stopped")
            // Prime one minimum buffer before starting, then let the native 4x ring
            // apply backpressure. No independent players or inserted join gaps.
            val count = minOf(minimum, wave.samples.size - offset)
            val written = track.writeBlocking(wave.samples, offset, count)
            check(written > 0) { "PCM output failed" }
            offset += written
            frames += written / (channels * 2)
            refreshMetricsOnOwner()
            if (stopRequested.get()) throw CancellationException("PCM playback stopped")
            if (!started) {
                track.play()
                started = true
                if (!playbackParamsApplied) applyPlaybackSpeed()
                if (
                    requirePlaybackSpeed &&
                        playbackSpeed != SpeechCadencePolicy.NORMAL_RATE &&
                        !playbackParamsApplied
                ) {
                    suspendRunCatching { track.pause() }
                    suspendRunCatching { track.flush() }
                    stopRequested.set(true)
                    throw PlaybackSpeedUnsupportedException(playbackSpeed, lastSpeedError)
                }
                refreshMetricsOnOwner()
                onStart()
            }
        }
    }

    suspend fun finish() {
        val spokenFrames = frames
        var drainWaitFrames = 0L
        if (started && !stopRequested.get()) {
            // Android AudioFlinger's WSOLA time-stretcher (PlaybackParams speed != 1.0) and
            // MODE_STREAM HAL buffers hold ~120-240 ms of output pipeline latency before audio
            // reaches the speaker. Always append a 240 ms zero-amplitude drain pad and wait for
            // the pipeline flush so AudioTrack.stop() never clips the final word of any utterance.
            val drainFrames = (rate * DRAIN_PAD_MS) / 1000L
            val drainBytes = ByteArray(drainFrames.toInt() * channels * 2)
            var drainOffset = 0
            while (drainOffset < drainBytes.size && !stopRequested.get()) {
                currentCoroutineContext().ensureActive()
                val chunk = minOf(minimum, drainBytes.size - drainOffset)
                val written = track.writeBlocking(drainBytes, drainOffset, chunk)
                if (written <= 0) break
                drainOffset += written
                refreshMetricsOnOwner()
            }
            val writtenDrainFrames = drainOffset.toLong() / (channels * 2)
            drainWaitFrames = minOf(writtenDrainFrames, (rate * DRAIN_WAIT_MS) / 1000L)
        }
        if (stopRequested.get()) throw CancellationException("PCM playback stopped")
        val targetFrames = spokenFrames + drainWaitFrames
        val effectiveRate = if (playbackParamsApplied) playbackSpeed.coerceIn(0.5f, 2.0f) else 1.0f
        val expectedMs = ((targetFrames * 1000L) / rate.coerceAtLeast(1) / effectiveRate).toLong()
        val timeoutMs = maxOf(10_000L, expectedMs + 5_000L)
        withTimeout(timeoutMs) {
            val startedAt = System.nanoTime()
            var lastHead = -1L
            var stalledSinceNs = startedAt
            while (true) {
                currentCoroutineContext().ensureActive()
                if (stopRequested.get()) throw CancellationException("PCM playback stopped")
                val head = track.playbackHeadPosition.toLong() and 0xffffffffL
                cachedPlayedFrames = head
                cachedUnderruns = track.underrunCount
                if (head >= targetFrames) break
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
        val shouldReleaseNow =
            synchronized(stateLock) {
                stopRequested.set(true)
                if (!ownerActive && !released) {
                    released = true
                    true
                } else false
            }
        if (shouldReleaseNow) {
            releaseTrackOnCurrentThread()
        }
    }

    companion object {
        internal const val DRAIN_PAD_MS = 240L
        internal const val DRAIN_WAIT_MS = 200L

        private fun channelMaskFor(channels: Int): Int =
            if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO

        private fun minBufferBytes(rate: Int, channels: Int): Int =
            AudioTrack.getMinBufferSize(
                    rate,
                    channelMaskFor(channels),
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                .also { require(it > 0) }
    }
}
