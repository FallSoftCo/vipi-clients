package co.fallsoft.vipi.immersion

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import co.fallsoft.vipi.pronunciation.VpackReader
import co.fallsoft.vipi.speech.PcmNormalization
import co.fallsoft.vipi.speech.PcmWave
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/*
 * OggOpusDecoder — zero-dependency native Android Ogg Opus decoder (pure-Kotlin RFC 3533/7845
 * container demuxer + pooled `MediaCodec("audio/opus")`) producing 24 kHz mono PCM16 aligned with
 * Vipi's `PcmSpeechPlayer` and Piper neural TTS.
 *
 * Why pure-Kotlin Ogg demux + pooled `MediaCodec`:
 * - Eliminates per-clip `MediaExtractor` + `MediaDataSource` Binder IPC and `/dev/ashmem` shared
 *   memory allocations (which previously leaked ~4 `/dev/ashmem` FDs per tap and added ~90 ms
 *   latency on real Android devices).
 * - Configures a canonical 48 kHz `OpusHead` (`preSkip=0, gain=0`) keyed only by channel count
 *   (1 or 2), so Human `v1` and Studio `studio-v1` clips share one warm `MediaCodec` via
 *   `codec.flush()` while `preSkip`, `granulePosition`, and `outputGain` are applied
 *   deterministically in Kotlin (matching iOS `OggOpusDecoder.swift`).
 *
 * Security/failure invariants:
 * - Rejects non-OggS payloads, malformed pages/headers, and oversized compressed slices before
 *   instantiating platform codecs.
 * - Enforces hard output bounds (<= 8.0s and <= 384,000 decoded samples) against crafted Opus
 *   decompression bombs both prior to decoding and during output drain.
 * - Strictly releases pooled `MediaCodec` instances on error/cancellation and via
 *   `releaseCachedCodec()`.
 */
internal class OggOpusDecodeException(message: String, cause: Throwable? = null) :
    IllegalArgumentException(message, cause)

internal interface OpusAudioDecoder {
    fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray

    suspend fun decodeToPcm24kCancellable(oggOpusBytes: ByteArray): ShortArray {
        currentCoroutineContext().ensureActive()
        return decodeToPcm24k(oggOpusBytes)
    }

    fun decodeToWave24k(oggOpusBytes: ByteArray): PcmWave =
        PcmWave(
            sampleRate = OggOpusDecoder.TARGET_SAMPLE_RATE,
            channels = 1,
            samples = OggOpusDecoder.pcm16ShortsToBytes(decodeToPcm24k(oggOpusBytes)),
        )
}

/**
 * In-memory bounded [MediaDataSource] exposing a verified `.vpack` Ogg Opus byte range directly to
 * Android's native [MediaExtractor] with zero temporary disk I/O.
 */
internal class SliceMediaDataSource(
    private val bytes: ByteArray,
    private val sliceOffset: Int = 0,
    private val sliceLength: Int = bytes.size - sliceOffset,
) : MediaDataSource() {
    init {
        require(sliceOffset >= 0 && sliceLength >= 0 && sliceOffset + sliceLength <= bytes.size) {
            "Invalid Ogg Opus slice bounds: offset=$sliceOffset length=$sliceLength size=${bytes.size}"
        }
    }

    override fun getSize(): Long = sliceLength.toLong()

    override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        if (position < 0L || size < 0) return -1
        if (position >= sliceLength.toLong()) return -1
        if (size == 0) return 0
        val available = minOf(size.toLong(), sliceLength.toLong() - position).toInt()
        System.arraycopy(bytes, sliceOffset + position.toInt(), buffer, offset, available)
        return available
    }

    override fun close() = Unit
}

internal object OggOpusDecoder : OpusAudioDecoder {
    const val TARGET_SAMPLE_RATE = 24_000
    const val MAX_DURATION_SECONDS = 8.0
    const val MAX_DECODED_SAMPLES = 384_000
    const val MAX_OUTPUT_SAMPLES_24K = 192_000
    const val MIN_OGG_OPUS_BYTES = 28
    const val MAX_INPUT_BYTES = VpackReader.MAX_AUDIO_CLIP_BYTES

    private const val OPUS_INTERNAL_SAMPLE_RATE = 48_000
    private const val IDLE_WAIT_TIMEOUT_US = 1_000L
    private const val MAX_DECODE_ITERATIONS = 12_000
    private const val MAX_DECODE_WALL_MS = 4_000L
    private const val MAX_CACHED_CODECS = 2

    private val OGGS_MAGIC = byteArrayOf(0x4F, 0x67, 0x67, 0x53)

    private class DecodeLoopState(
        var outputSampleRate: Int,
        var outputChannels: Int,
        var outputEncoding: Int,
        val hardDecodedFrameLimit: Long,
    ) {
        val pcmOut = ByteArrayOutputStream(minOf(MAX_DECODED_SAMPLES * 2, 65_536))
        val bufferInfo = MediaCodec.BufferInfo()
        var packetIndex = 0
        var nextPtsUs = 0L
        var inputDone = false
        var outputDone = false
        var decodedFrames = 0L
    }

    private val codecLock = Any()
    // Keyed by channel count (1 = mono, 2 = stereo). Canonical OpusHead CSD means all mono clips
    // (both Human v1 and Studio studio-v1) reuse the exact same warm MediaCodec via `flush()`.
    private val cachedCodecs = LinkedHashMap<Int, MediaCodec>(MAX_CACHED_CODECS + 1, 0.75f, true)

    /**
     * Releases all pooled `MediaCodec` instances (e.g. under memory pressure or account erasure).
     */
    fun releaseCachedCodec() {
        synchronized(codecLock) {
            for (existing in cachedCodecs.values) {
                runCatching { existing.stop() }
                runCatching { existing.release() }
            }
            cachedCodecs.clear()
        }
    }

    private fun buildCanonicalOpusFormat(channels: Int): MediaFormat {
        val format =
            MediaFormat.createAudioFormat(
                MediaFormat.MIMETYPE_AUDIO_OPUS,
                OPUS_INTERNAL_SAMPLE_RATE,
                channels,
            )
        format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, OggOpusPacketReader.MAX_PACKET_BYTES)
        val opusHead =
            ByteBuffer.allocate(19)
                .order(ByteOrder.LITTLE_ENDIAN)
                .put("OpusHead".toByteArray(Charsets.US_ASCII))
                .put(1.toByte()) // version
                .put(channels.toByte())
                .putShort(0) // preSkip = 0 (trimmed deterministically in Kotlin)
                .putInt(OPUS_INTERNAL_SAMPLE_RATE)
                .putShort(0) // outputGain = 0 (applied deterministically in Kotlin)
                .put(0.toByte()) // channelMappingFamily = 0
        opusHead.flip()
        val zeroNs1 = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(0L)
        zeroNs1.flip()
        val zeroNs2 = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(0L)
        zeroNs2.flip()
        format.setByteBuffer("csd-0", opusHead)
        format.setByteBuffer("csd-1", zeroNs1)
        format.setByteBuffer("csd-2", zeroNs2)
        return format
    }

    private fun acquireCodecLocked(channels: Int): MediaCodec {
        val existing = cachedCodecs[channels]
        if (existing != null) {
            try {
                existing.flush()
                return existing
            } catch (_: Exception) {
                cachedCodecs.remove(channels)
                runCatching { existing.stop() }
                runCatching { existing.release() }
            }
        }
        while (cachedCodecs.size >= MAX_CACHED_CODECS) {
            val eldestKey = cachedCodecs.keys.firstOrNull() ?: break
            val evicted = cachedCodecs.remove(eldestKey)
            if (evicted != null) {
                runCatching { evicted.stop() }
                runCatching { evicted.release() }
            }
        }
        val fresh = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        try {
            fresh.configure(buildCanonicalOpusFormat(channels), null, null, 0)
            fresh.start()
        } catch (ex: Exception) {
            runCatching { fresh.release() }
            throw ex
        }
        cachedCodecs[channels] = fresh
        return fresh
    }

    private fun discardCodecLocked(channels: Int) {
        val existing = cachedCodecs.remove(channels) ?: return
        runCatching { existing.stop() }
        runCatching { existing.release() }
    }

    override fun decodeToPcm24k(oggOpusBytes: ByteArray): ShortArray =
        decodeSliceToPcm24k(oggOpusBytes, 0, oggOpusBytes.size)

    override suspend fun decodeToPcm24kCancellable(oggOpusBytes: ByteArray): ShortArray =
        decodeSliceToPcm24kCancellable(oggOpusBytes, 0, oggOpusBytes.size)

    fun decodeSliceToPcm24k(bytes: ByteArray, offset: Int, length: Int): ShortArray =
        decodeSliceCore(bytes, offset, length) {
            if (Thread.currentThread().isInterrupted) {
                throw CancellationException("Ogg Opus decode interrupted")
            }
        }

    suspend fun decodeSliceToPcm24kCancellable(
        bytes: ByteArray,
        offset: Int,
        length: Int,
    ): ShortArray =
        decodeSliceCore(bytes, offset, length) { currentCoroutineContext().ensureActive() }

    private inline fun decodeSliceCore(
        bytes: ByteArray,
        offset: Int,
        length: Int,
        checkActive: () -> Unit,
    ): ShortArray {
        checkActive()
        val stream = OggOpusPacketReader.parse(bytes, offset, length)
        val channels = stream.header.channelCount
        validateFormatParameters(OPUS_INTERNAL_SAMPLE_RATE, channels)

        synchronized(codecLock) {
            var discardCodecOnExit = false
            try {
                checkActive()
                val codec = acquireCodecLocked(channels)
                val state =
                    DecodeLoopState(
                        outputSampleRate = OPUS_INTERNAL_SAMPLE_RATE,
                        outputChannels = channels,
                        outputEncoding = AudioFormat.ENCODING_PCM_16BIT,
                        hardDecodedFrameLimit =
                            MAX_DECODED_SAMPLES.toLong() + stream.header.preSkip.toLong() + 8_192L,
                    )
                var iterations = 0
                val startedMs = System.nanoTime() / 1_000_000L

                while (!state.outputDone) {
                    checkActive()
                    iterations++
                    val elapsedMs = (System.nanoTime() / 1_000_000L) - startedMs
                    if (iterations > MAX_DECODE_ITERATIONS || elapsedMs > MAX_DECODE_WALL_MS) {
                        discardCodecOnExit = true
                        throw OggOpusDecodeException(
                            "Opus decoder exceeded iteration or time budget"
                        )
                    }
                    val fed = feedAvailableInputs(codec, stream, state)
                    checkActive()
                    val drained = drainAvailableOutputs(codec, state, timeoutUs = 0L)
                    if (!fed && !drained && !state.outputDone) {
                        drainAvailableOutputs(codec, state, timeoutUs = IDLE_WAIT_TIMEOUT_US)
                    }
                }

                checkActive()
                return trimAndNormalizeDecodedPcm(stream, state)
            } catch (cancelled: CancellationException) {
                discardCodecOnExit = true
                throw cancelled
            } catch (ex: OggOpusDecodeException) {
                discardCodecOnExit = true
                throw ex
            } catch (ex: Exception) {
                discardCodecOnExit = true
                throw OggOpusDecodeException("Ogg Opus decode failed: ${ex.message}", ex)
            } finally {
                if (discardCodecOnExit) {
                    discardCodecLocked(channels)
                }
            }
        }
    }

    private fun feedAvailableInputs(
        codec: MediaCodec,
        stream: OggOpusPacketStream,
        state: DecodeLoopState,
    ): Boolean {
        var progressed = false
        while (!state.inputDone) {
            val inIdx = codec.dequeueInputBuffer(0L)
            if (inIdx < 0) break
            progressed = true
            val inBuffer =
                codec.getInputBuffer(inIdx)
                    ?: throw OggOpusDecodeException("Missing MediaCodec input buffer")
            inBuffer.clear()
            if (state.packetIndex >= stream.packets.size) {
                codec.queueInputBuffer(
                    inIdx,
                    0,
                    0,
                    state.nextPtsUs,
                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                )
                state.inputDone = true
            } else {
                val packet = stream.packets[state.packetIndex]
                if (packet.size > inBuffer.capacity()) {
                    throw OggOpusDecodeException(
                        "Opus packet (${packet.size}B) exceeds MediaCodec buffer"
                    )
                }
                inBuffer.put(packet)
                val ptsUs = state.nextPtsUs
                state.nextPtsUs +=
                    (stream.packetSamples48k[state.packetIndex].toLong() * 1_000_000L) /
                        OPUS_INTERNAL_SAMPLE_RATE.toLong()
                state.packetIndex++
                codec.queueInputBuffer(inIdx, 0, packet.size, ptsUs, 0)
            }
        }
        return progressed
    }

    private fun drainAvailableOutputs(
        codec: MediaCodec,
        state: DecodeLoopState,
        timeoutUs: Long,
    ): Boolean {
        var progressed = false
        var waitUs = timeoutUs
        while (!state.outputDone) {
            val outIdx = codec.dequeueOutputBuffer(state.bufferInfo, waitUs)
            waitUs = 0L
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    progressed = true
                    applyOutputFormatChange(codec.outputFormat, state)
                }
                outIdx >= 0 -> {
                    progressed = true
                    consumeOutputBuffer(codec, outIdx, state)
                }
                else -> break
            }
        }
        return progressed
    }

    private fun applyOutputFormatChange(fmt: MediaFormat, state: DecodeLoopState) {
        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            state.outputSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        }
        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            state.outputChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        }
        if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
            state.outputEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
        }
        validateFormatParameters(state.outputSampleRate, state.outputChannels)
    }

    private fun consumeOutputBuffer(codec: MediaCodec, outIdx: Int, state: DecodeLoopState) {
        try {
            val info = state.bufferInfo
            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
            if (!isConfig && info.size > 0) {
                val outBuffer =
                    codec.getOutputBuffer(outIdx)
                        ?: throw OggOpusDecodeException("Missing MediaCodec output buffer")
                val chunkBytes = ByteArray(info.size)
                outBuffer.position(info.offset)
                outBuffer.limit(info.offset + info.size)
                outBuffer.get(chunkBytes)

                val pcm16Bytes = convertOutputChunkToPcm16(chunkBytes, state.outputEncoding)
                val bytesPerFrame = state.outputChannels * 2
                if (pcm16Bytes.size % bytesPerFrame != 0) {
                    throw OggOpusDecodeException("Unaligned PCM output frame size")
                }
                state.decodedFrames += (pcm16Bytes.size / bytesPerFrame).toLong()
                if (state.decodedFrames > state.hardDecodedFrameLimit) {
                    throw OggOpusDecodeException("Decoded Opus frames exceeded hard safety ceiling")
                }
                state.pcmOut.write(pcm16Bytes)
            }
            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                state.outputDone = true
            }
        } finally {
            codec.releaseOutputBuffer(outIdx, false)
        }
    }

    private fun trimAndNormalizeDecodedPcm(
        stream: OggOpusPacketStream,
        state: DecodeLoopState,
    ): ShortArray {
        val rawPcm = state.pcmOut.toByteArray()
        val bytesPerFrame = state.outputChannels * 2
        val totalFrames = rawPcm.size / bytesPerFrame
        if (totalFrames <= 0) {
            throw OggOpusDecodeException("Decoded Ogg Opus stream contained zero audio frames")
        }

        val preSkipScaled =
            ((stream.header.preSkip.toLong() * state.outputSampleRate.toLong()) /
                    OPUS_INTERNAL_SAMPLE_RATE.toLong())
                .toInt()
                .coerceIn(0, totalFrames)
        var endFrame = totalFrames
        val granule = stream.finalGranulePosition
        if (granule != null && granule > stream.header.preSkip.toLong()) {
            val granuleScaled =
                ((granule * state.outputSampleRate.toLong()) / OPUS_INTERNAL_SAMPLE_RATE.toLong())
                    .toInt()
            if (granuleScaled in (preSkipScaled + 1) until endFrame) {
                endFrame = granuleScaled
            }
        }
        if (endFrame <= preSkipScaled) {
            throw OggOpusDecodeException(
                "Decoded Ogg Opus stream contained zero frames after preSkip/granule trim"
            )
        }

        val trimmedFrames = (endFrame - preSkipScaled).toLong()
        validateDecodedBounds(
            decodedFrames = trimmedFrames,
            sampleRate = state.outputSampleRate,
            channels = state.outputChannels,
        )

        val trimmedBytes =
            rawPcm.copyOfRange(preSkipScaled * bytesPerFrame, endFrame * bytesPerFrame)
        val gain = stream.header.outputGainLinear
        if (gain != 1.0) {
            applyPcm16GainInPlace(trimmedBytes, gain)
        }

        val normalized =
            PcmNormalization.normalize(
                PcmWave(state.outputSampleRate, state.outputChannels, trimmedBytes)
            )
        val shorts = pcm16BytesToShorts(normalized.samples)
        if (shorts.size > MAX_OUTPUT_SAMPLES_24K) {
            throw OggOpusDecodeException(
                "Resampled 24 kHz Opus output exceeded $MAX_OUTPUT_SAMPLES_24K samples"
            )
        }
        return shorts
    }

    private fun applyPcm16GainInPlace(pcm16Bytes: ByteArray, gain: Double) {
        var i = 0
        while (i + 1 < pcm16Bytes.size) {
            val lo = pcm16Bytes[i].toInt() and 0xFF
            val hi = pcm16Bytes[i + 1].toInt() shl 8
            val sample = (lo or hi).toShort().toInt()
            val scaled = (sample.toDouble() * gain).roundToInt().coerceIn(-32768, 32767)
            pcm16Bytes[i] = (scaled and 0xFF).toByte()
            pcm16Bytes[i + 1] = ((scaled ushr 8) and 0xFF).toByte()
            i += 2
        }
    }

    internal fun translateExtractorSampleFlags(extractorSampleFlags: Int): Int =
        if ((extractorSampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            MediaCodec.BUFFER_FLAG_KEY_FRAME
        } else {
            0
        }

    internal fun validateCompressedInput(bytes: ByteArray, offset: Int, length: Int) {
        if (offset < 0 || length < MIN_OGG_OPUS_BYTES || offset + length > bytes.size) {
            throw OggOpusDecodeException("Compressed Ogg Opus slice too small or out of bounds")
        }
        if (length > MAX_INPUT_BYTES) {
            throw OggOpusDecodeException(
                "Compressed Ogg Opus slice exceeds $MAX_INPUT_BYTES bytes ($length)"
            )
        }
        for (i in OGGS_MAGIC.indices) {
            if (bytes[offset + i] != OGGS_MAGIC[i]) {
                throw OggOpusDecodeException("Missing OggS container header")
            }
        }
    }

    internal fun validateFormatParameters(sampleRate: Int, channels: Int) {
        if (sampleRate !in 8_000..96_000 || channels !in 1..2) {
            throw OggOpusDecodeException(
                "Unsupported decoded Opus audio format: sr=$sampleRate ch=$channels"
            )
        }
    }

    internal fun validateDecodedBounds(decodedFrames: Long, sampleRate: Int, channels: Int) {
        if (decodedFrames < 0L || sampleRate <= 0 || channels !in 1..2) {
            throw OggOpusDecodeException("Invalid decoded Opus frame state")
        }
        val totalSamples = decodedFrames * channels.toLong()
        val durationSec = decodedFrames.toDouble() / sampleRate.toDouble()
        if (
            decodedFrames > MAX_DECODED_SAMPLES.toLong() ||
                totalSamples > MAX_DECODED_SAMPLES.toLong() * 2L ||
                durationSec > MAX_DURATION_SECONDS
        ) {
            throw OggOpusDecodeException(
                "Decoded Opus audio exceeds safety ceiling " +
                    "(frames=$decodedFrames, duration=${"%.2f".format(durationSec)}s)"
            )
        }
    }

    internal fun convertOutputChunkToPcm16(chunkBytes: ByteArray, pcmEncoding: Int): ByteArray =
        when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_16BIT -> chunkBytes
            AudioFormat.ENCODING_PCM_FLOAT -> {
                if (chunkBytes.size % 4 != 0) {
                    throw OggOpusDecodeException("Unaligned float PCM buffer size")
                }
                val sampleCount = chunkBytes.size / 4
                val input = ByteBuffer.wrap(chunkBytes).order(ByteOrder.LITTLE_ENDIAN)
                val out = ByteArray(sampleCount * 2)
                for (i in 0 until sampleCount) {
                    val f = input.float.coerceIn(-1.0f, 1.0f)
                    val s = (f * 32767.0f).roundToInt().coerceIn(-32768, 32767)
                    out[i * 2] = (s and 0xFF).toByte()
                    out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
                }
                out
            }
            else -> throw OggOpusDecodeException("Unsupported MediaCodec PCM encoding $pcmEncoding")
        }

    fun pcm16BytesToShorts(bytes: ByteArray): ShortArray {
        require(bytes.size % 2 == 0) { "PCM16 byte array must have even length" }
        val count = bytes.size / 2
        return ShortArray(count) { i ->
            val lo = bytes[i * 2].toInt() and 0xFF
            val hi = bytes[i * 2 + 1].toInt() shl 8
            (lo or hi).toShort()
        }
    }

    fun pcm16ShortsToBytes(samples: ShortArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt()
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        return out
    }
}
