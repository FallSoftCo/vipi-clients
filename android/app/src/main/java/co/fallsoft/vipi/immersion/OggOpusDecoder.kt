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
 * OggOpusDecoder — zero-dependency native Android Ogg Opus decoder (`MediaExtractor` + `MediaCodec`)
 * producing 24 kHz mono PCM16 aligned with Vipi's `PcmSpeechPlayer` and Piper neural TTS.
 *
 * Security/failure invariants:
 * - Rejects non-OggS payloads and oversized compressed slices before instantiating platform codecs.
 * - Enforces hard output bounds (<= 8.0s and <= 384,000 decoded samples) against crafted Opus
 *   decompression bombs.
 * - Strictly releases `MediaCodec` and `MediaExtractor` inside `finally` blocks on every path.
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

    private const val DEQUEUE_TIMEOUT_US = 10_000L
    private const val MAX_DECODE_ITERATIONS = 6_000
    private const val MAX_DECODE_WALL_MS = 4_000L

    private val OGGS_MAGIC = byteArrayOf(0x4F, 0x67, 0x67, 0x53)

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
        validateCompressedInput(bytes, offset, length)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var codecStarted = false
        try {
            extractor.setDataSource(SliceMediaDataSource(bytes, offset, length))
            val trackIndex = selectOpusTrack(extractor)
            val trackFormat = extractor.getTrackFormat(trackIndex)
            extractor.selectTrack(trackIndex)

            var outputSampleRate =
                if (trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else {
                    48_000
                }
            var outputChannels =
                if (trackFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else {
                    1
                }
            var outputEncoding =
                if (trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                    trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                } else {
                    AudioFormat.ENCODING_PCM_16BIT
                }
            validateFormatParameters(outputSampleRate, outputChannels)
            checkActive()

            codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
            codec.configure(trackFormat, null, null, 0)
            codec.start()
            codecStarted = true

            val pcmOut = ByteArrayOutputStream(minOf(MAX_DECODED_SAMPLES * 2, 65_536))
            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var decodedFrames = 0L
            var iterations = 0
            val startedMs = System.nanoTime() / 1_000_000L

            while (!outputDone) {
                checkActive()
                iterations++
                val elapsedMs = (System.nanoTime() / 1_000_000L) - startedMs
                if (iterations > MAX_DECODE_ITERATIONS || elapsedMs > MAX_DECODE_WALL_MS) {
                    throw OggOpusDecodeException("Opus decoder exceeded iteration or time budget")
                }

                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuffer =
                            codec.getInputBuffer(inIdx)
                                ?: throw OggOpusDecodeException("Missing MediaCodec input buffer")
                        inBuffer.clear()
                        val sampleSize = extractor.readSampleData(inBuffer, 0)
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                0L,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            inputDone = true
                        } else {
                            val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                            val flags = translateExtractorSampleFlags(extractor.sampleFlags)
                            codec.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, flags)
                            extractor.advance()
                        }
                    }
                }

                checkActive()
                val outIdx = codec.dequeueOutputBuffer(bufferInfo, DEQUEUE_TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = codec.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            outputSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            outputChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            outputEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        validateFormatParameters(outputSampleRate, outputChannels)
                    }
                    outIdx >= 0 -> {
                        try {
                            val isConfig =
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig && bufferInfo.size > 0) {
                                val outBuffer =
                                    codec.getOutputBuffer(outIdx)
                                        ?: throw OggOpusDecodeException(
                                            "Missing MediaCodec output buffer"
                                        )
                                val chunkBytes = ByteArray(bufferInfo.size)
                                outBuffer.position(bufferInfo.offset)
                                outBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                outBuffer.get(chunkBytes)

                                val pcm16Bytes =
                                    convertOutputChunkToPcm16(chunkBytes, outputEncoding)
                                val bytesPerFrame = outputChannels * 2
                                if (pcm16Bytes.size % bytesPerFrame != 0) {
                                    throw OggOpusDecodeException("Unaligned PCM output frame size")
                                }
                                decodedFrames += (pcm16Bytes.size / bytesPerFrame).toLong()
                                validateDecodedBounds(
                                    decodedFrames = decodedFrames,
                                    sampleRate = outputSampleRate,
                                    channels = outputChannels,
                                )
                                pcmOut.write(pcm16Bytes)
                            }
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        } finally {
                            codec.releaseOutputBuffer(outIdx, false)
                        }
                    }
                }
            }

            checkActive()
            val rawPcm = pcmOut.toByteArray()
            if (rawPcm.isEmpty()) {
                throw OggOpusDecodeException("Decoded Ogg Opus stream contained zero audio frames")
            }
            val normalized =
                PcmNormalization.normalize(PcmWave(outputSampleRate, outputChannels, rawPcm))
            val shorts = pcm16BytesToShorts(normalized.samples)
            if (shorts.size > MAX_OUTPUT_SAMPLES_24K) {
                throw OggOpusDecodeException(
                    "Resampled 24 kHz Opus output exceeded $MAX_OUTPUT_SAMPLES_24K samples"
                )
            }
            return shorts
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (ex: OggOpusDecodeException) {
            throw ex
        } catch (ex: Exception) {
            throw OggOpusDecodeException("Ogg Opus decode failed: ${ex.message}", ex)
        } finally {
            if (codec != null) {
                if (codecStarted) {
                    runCatching { codec.stop() }
                }
                runCatching { codec.release() }
            }
            runCatching { extractor.release() }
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

    private fun selectOpusTrack(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME)
            if (mime.equals(MediaFormat.MIMETYPE_AUDIO_OPUS, ignoreCase = true)) {
                return i
            }
        }
        throw OggOpusDecodeException("No audio/opus track found in Ogg container")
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
