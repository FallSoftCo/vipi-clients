package co.fallsoft.vipi.media

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import co.fallsoft.vipi.sounds.CustomSoundAudioNormalizer
import co.fallsoft.vipi.sounds.CustomSoundNormalizedAudio
import co.fallsoft.vipi.sounds.CustomSoundsCore
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.transport.MediaAudioHandoff
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class CustomSoundPreset(val id: String, val durationMs: Long) {
    DEFAULT("default", 0L),
    CHIME("chime", 900L),
    DROP("drop", 650L),
    PEBBLE("pebble", 750L),
    WOOD("wood", 600L);

    companion object {
        val BUILT_IN_TONES: List<CustomSoundPreset> = listOf(CHIME, DROP, PEBBLE, WOOD)

        fun fromId(raw: String?): CustomSoundPreset? = entries.firstOrNull { it.id == raw }
    }
}

internal data class EncodedCustomSoundFile(
    val file: File,
    val bytes: ByteArray,
    val durationMs: Long,
    val mimeType: String,
    val normalized: CustomSoundNormalizedAudio,
)

/**
 * Deterministic calm preset synthesizer, mono `24 kHz` `AudioRecord` capture (`<= 5.0s` hard cap),
 * inline PCM trimmer, `CustomSoundAudioNormalizer` mastering (`-16.0 LUFS`, `-1.0 dBTP`, `50 ms`
 * fade-in, `20 ms` fade-out), `MediaCodec`/`MediaMuxer` `.m4a` encoder, and `AudioTrack` preview
 * player for Phase 3 Recordable Custom Notification Sounds.
 */
internal object CustomSoundAudioEngine {
    const val SAMPLE_RATE_HZ: Int = 24_000
    const val RECOMMENDED_MIN_DURATION_MS: Long = 500L
    const val RECOMMENDED_MAX_DURATION_MS: Long = 4_000L
    const val MAX_DURATION_MS: Long = CustomSoundsPolicy.MAX_DURATION_MS
    private const val AAC_BITRATE_BPS: Int = 48_000
    private const val CODEC_TIMEOUT_US: Long = 10_000L

    fun synthesizePresetPcm(
        preset: CustomSoundPreset,
        sampleRateHz: Int = SAMPLE_RATE_HZ,
    ): FloatArray {
        if (preset == CustomSoundPreset.DEFAULT || preset.durationMs <= 0L) return FloatArray(0)
        val frameCount = ((sampleRateHz.toLong() * preset.durationMs) / 1000L).toInt()
        val out = FloatArray(frameCount)
        for (i in 0 until frameCount) {
            val t = i.toDouble() / sampleRateHz.toDouble()
            out[i] =
                when (preset) {
                    CustomSoundPreset.CHIME -> {
                        val env1 = exp(-3.4 * t)
                        val env2 = exp(-4.8 * (t - 0.14).coerceAtLeast(0.0))
                        val note1 =
                            (0.65 * sin(2.0 * PI * 523.25 * t) +
                                0.25 * sin(2.0 * PI * 1046.5 * t) +
                                0.10 * sin(2.0 * PI * 1567.98 * t)) * env1
                        val note2 =
                            if (t >= 0.14) {
                                (0.70 * sin(2.0 * PI * 783.99 * (t - 0.14)) +
                                    0.22 * sin(2.0 * PI * 1567.98 * (t - 0.14))) * env2
                            } else 0.0
                        (0.45 * note1 + 0.45 * note2).toFloat()
                    }
                    CustomSoundPreset.DROP -> {
                        val env = exp(-5.5 * t)
                        val phase = 2.0 * PI * (440.0 * t + 310.0 * t * t)
                        val overtone = sin(2.0 * PI * 1120.0 * t) * exp(-10.0 * t)
                        ((0.62 * sin(phase) * env) + (0.18 * overtone)).toFloat()
                    }
                    CustomSoundPreset.PEBBLE -> {
                        val env1 = exp(-7.0 * t)
                        val env2 = exp(-6.2 * (t - 0.12).coerceAtLeast(0.0))
                        val tap1 =
                            (0.60 * sin(2.0 * PI * 659.25 * t) +
                                0.30 * sin(2.0 * PI * 987.77 * t)) * env1
                        val tap2 =
                            if (t >= 0.12) {
                                (0.65 * sin(2.0 * PI * 880.0 * (t - 0.12)) +
                                    0.25 * sin(2.0 * PI * 1318.51 * (t - 0.12))) * env2
                            } else 0.0
                        (0.42 * tap1 + 0.42 * tap2).toFloat()
                    }
                    CustomSoundPreset.WOOD -> {
                        val attack = 1.0 - exp(-22.0 * t)
                        val env = attack * exp(-4.8 * t)
                        val body =
                            0.65 * sin(2.0 * PI * 392.0 * t) +
                                0.28 * sin(2.0 * PI * 784.0 * t) * exp(-3.5 * t) +
                                0.12 * sin(2.0 * PI * 1174.66 * t) * exp(-9.0 * t)
                        (0.55 * body * env).toFloat()
                    }
                    CustomSoundPreset.DEFAULT -> 0f
                }
        }
        return out
    }

    fun renderNormalizedPreset(
        preset: CustomSoundPreset,
        sampleRateHz: Int = SAMPLE_RATE_HZ,
    ): CustomSoundNormalizedAudio {
        val raw = synthesizePresetPcm(preset, sampleRateHz)
        return CustomSoundAudioNormalizer.normalize(raw, sampleRateHz, channels = 1)
    }

    fun trimAndNormalize(
        rawSamples: FloatArray,
        sampleRateHz: Int = SAMPLE_RATE_HZ,
        startFraction: Float = 0f,
        endFraction: Float = 1f,
    ): CustomSoundNormalizedAudio {
        if (rawSamples.isEmpty()) {
            return CustomSoundAudioNormalizer.normalize(FloatArray(0), sampleRateHz, channels = 1)
        }
        val clampedStart = startFraction.coerceIn(0f, 0.99f)
        val clampedEnd = endFraction.coerceIn(clampedStart + 0.01f, 1f)
        val startIdx = (rawSamples.size * clampedStart).toInt().coerceIn(0, rawSamples.size - 1)
        val endIdx = (rawSamples.size * clampedEnd).toInt().coerceIn(startIdx + 1, rawSamples.size)
        val maxFrames = ((sampleRateHz.toLong() * MAX_DURATION_MS) / 1000L).toInt()
        val boundedEnd = minOf(endIdx, startIdx + maxFrames)
        val sliced = rawSamples.copyOfRange(startIdx, boundedEnd)
        return CustomSoundAudioNormalizer.normalize(sliced, sampleRateHz, channels = 1)
    }

    fun buildWaveformBars(samples: FloatArray, barCount: Int = 36): List<Float> {
        if (samples.isEmpty() || barCount <= 0) return List(barCount.coerceAtLeast(0)) { 0.08f }
        val step = maxOf(1, samples.size / barCount)
        val rawLevels = FloatArray(barCount)
        var peak = 0.0001f
        for (b in 0 until barCount) {
            val start = b * step
            if (start >= samples.size) break
            val end = minOf(samples.size, start + step)
            var sumSq = 0.0
            for (i in start until end) {
                val v = samples[i].toDouble()
                sumSq += v * v
            }
            val rms = sqrt(sumSq / maxOf(1, end - start)).toFloat()
            rawLevels[b] = rms
            if (rms > peak) peak = rms
        }
        return rawLevels.map { level -> ((level / peak) * 0.92f + 0.08f).coerceIn(0.08f, 1f) }
    }

    fun floatToPcm16Le(samples: FloatArray): ByteArray {
        val out = ByteArray(samples.size * 2)
        val buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            val clamped = sample.coerceIn(-1f, 1f)
            val s16 = (clamped * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            buf.putShort(s16)
        }
        return out
    }

    fun pcm16LeToFloat(pcm: ShortArray, count: Int = pcm.size): FloatArray =
        FloatArray(count) { idx -> (pcm[idx].toFloat() / 32768f).coerceIn(-1f, 1f) }

    private data class CafPcmLayout(
        val sampleRateHz: Int,
        val channels: Int,
        val littleEndian: Boolean,
        val dataStart: Int,
        val dataLength: Int,
    )

    private fun parseCafPcmLayout(bytes: ByteArray): CafPcmLayout? {
        if (bytes.size < 44 || bytes.size.toLong() > CustomSoundsPolicy.MAX_PAYLOAD_BYTES) {
            return null
        }
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        if (String(bytes, 0, 4, Charsets.US_ASCII) != "caff" || buf.getShort(4).toInt() != 1) {
            return null
        }
        var offset = 8
        var sampleRateHz = 0
        var channels = 0
        var littleEndian = false
        var dataStart = -1
        var dataLength = -1
        while (offset + 12 <= bytes.size) {
            val tag = String(bytes, offset, 4, Charsets.US_ASCII)
            val chunkSize = buf.getLong(offset + 4)
            val bodyStart = offset + 12
            val len =
                if (tag == "data" && chunkSize == -1L) (bytes.size - bodyStart).toLong()
                else chunkSize
            if (len < 0L || bodyStart + len > bytes.size.toLong()) return null
            if (tag == "desc" && len >= 32L) {
                val sr = buf.getDouble(bodyStart)
                val fmt = String(bytes, bodyStart + 8, 4, Charsets.US_ASCII)
                val flags = buf.getInt(bodyStart + 12)
                val ch = buf.getInt(bodyStart + 24)
                val bits = buf.getInt(bodyStart + 28)
                val validDesc =
                    fmt == "lpcm" &&
                        sr.isFinite() &&
                        sr in 8_000.0..96_000.0 &&
                        ch in 1..2 &&
                        bits == 16 &&
                        (flags and 1) == 0
                if (!validDesc) return null
                sampleRateHz = sr.roundToInt()
                channels = ch
                littleEndian = (flags and 2) != 0
            } else if (tag == "data" && len > 4L) {
                dataStart = bodyStart + 4
                dataLength = (len - 4L).toInt()
            }
            offset = bodyStart + len.toInt()
        }
        if (sampleRateHz <= 0 || dataStart < 0 || dataLength <= 0) return null
        return CafPcmLayout(sampleRateHz, channels, littleEndian, dataStart, dataLength)
    }

    /**
     * Pure-JVM Apple CAF v1 (`caff`, Linear PCM 16-bit big/little endian) decoder so Android can
     * transcode iOS-recorded custom notification `.caf` files (`<= 256 KiB`, `<= 5.0s`) into local
     * `.m4a` files without external native dependencies.
     */
    fun decodeLinearPcmCaf(bytes: ByteArray): Pair<FloatArray, Int>? {
        val layout = parseCafPcmLayout(bytes) ?: return null
        val frameBytes = layout.channels * 2
        val frameCount = layout.dataLength / frameBytes
        if (frameCount <= 0) return null
        val durationMs = (frameCount.toLong() * 1000L) / layout.sampleRateHz.toLong()
        if (durationMs !in CustomSoundsPolicy.MIN_DURATION_MS..CustomSoundsPolicy.MAX_DURATION_MS) {
            return null
        }
        val pcmBuf =
            ByteBuffer.wrap(bytes, layout.dataStart, frameCount * frameBytes)
                .order(if (layout.littleEndian) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
        val mono = FloatArray(frameCount)
        for (i in 0 until frameCount) {
            var acc = 0f
            for (ch in 0 until layout.channels) {
                acc += (pcmBuf.short.toFloat() / 32768f).coerceIn(-1f, 1f)
            }
            mono[i] = (acc / layout.channels.toFloat()).coerceIn(-1f, 1f)
        }
        return mono to layout.sampleRateHz
    }

    /**
     * Patches the ISO BMFF `ftyp` major brand (`bytes[8..11]`) from Android's generic `mp42`/`isom`
     * to canonical `"M4A "` so `CustomSoundsCore.validateSoundContainer` and cross-platform Apple /
     * Android players recognize it deterministically as audio-only `.m4a`.
     */
    internal fun normalizeM4aMajorBrand(file: File): Boolean {
        if (!file.isFile || file.length() < 12L) return false
        return runCatching {
                RandomAccessFile(file, "rw").use { raf ->
                    val header = ByteArray(12)
                    raf.readFully(header)
                    val isFtyp =
                        header[4] == 'f'.code.toByte() &&
                            header[5] == 't'.code.toByte() &&
                            header[6] == 'y'.code.toByte() &&
                            header[7] == 'p'.code.toByte()
                    if (!isFtyp) return@use false
                    val brand = String(header, 8, 4, Charsets.US_ASCII)
                    if (brand != "M4A " && brand != "mp4a") {
                        raf.seek(8L)
                        raf.write("M4A ".toByteArray(Charsets.US_ASCII))
                    }
                    true
                }
            }
            .getOrDefault(false)
    }

    /**
     * Encodes normalized mono Float32 PCM into an AAC-LC `.m4a` file bounded to `<= 256 KiB` and
     * `<= 5.0s`, validating the final container against [CustomSoundsCore.validateSoundContainer].
     */
    fun encodeNormalizedToM4aFile(
        normalized: CustomSoundNormalizedAudio,
        outputFile: File,
    ): EncodedCustomSoundFile {
        require(normalized.accepted && normalized.outputSamples.isNotEmpty()) {
            "Audio must pass CustomSoundAudioNormalizer before encoding"
        }
        val pcmBytes = floatToPcm16Le(normalized.outputSamples)
        val format =
            MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_AAC,
                    normalized.sampleRateHz,
                    1,
                )
                .apply {
                    setInteger(
                        MediaFormat.KEY_AAC_PROFILE,
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC,
                    )
                    setInteger(MediaFormat.KEY_BIT_RATE, AAC_BITRATE_BPS)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
                }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxerStarted = pumpAacEncoder(codec, muxer, pcmBytes, normalized.sampleRateHz)
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            if (muxerStarted) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
        }
        require(normalizeM4aMajorBrand(outputFile)) { "Failed to normalize M4A ftyp header" }
        val bytes = outputFile.readBytes()
        require(bytes.size in 1..CustomSoundsPolicy.MAX_PAYLOAD_BYTES.toInt()) {
            "Encoded custom sound exceeds 256 KiB cap (${bytes.size} B)"
        }
        val header = if (bytes.size <= 256) bytes else bytes.copyOf(256)
        val validation =
            CustomSoundsCore.validateSoundContainer(
                filename = "sound.m4a",
                declaredMime = "audio/mp4",
                headerBytes = header,
                byteLength = bytes.size.toLong(),
                durationMs = normalized.durationMs,
            )
        require(validation.valid) { "Invalid encoded M4A container: ${validation.rejectedReason}" }
        return EncodedCustomSoundFile(
            file = outputFile,
            bytes = bytes,
            durationMs = normalized.durationMs,
            mimeType = "audio/mp4",
            normalized = normalized,
        )
    }

    private fun pumpAacEncoder(
        codec: MediaCodec,
        muxer: MediaMuxer,
        pcmBytes: ByteArray,
        sampleRateHz: Int,
    ): Boolean {
        val info = MediaCodec.BufferInfo()
        var trackIndex = -1
        var muxerStarted = false
        var offset = 0
        var eosQueued = false
        var eosSeen = false
        var totalSamplesQueued = 0L
        while (!eosSeen) {
            if (!eosQueued) {
                val inIdx = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                if (inIdx >= 0) {
                    val inBuf = codec.getInputBuffer(inIdx)!!
                    inBuf.clear()
                    val remaining = pcmBytes.size - offset
                    if (remaining <= 0) {
                        val ptsUs = (totalSamplesQueued * 1_000_000L) / sampleRateHz.toLong()
                        codec.queueInputBuffer(
                            inIdx,
                            0,
                            0,
                            ptsUs,
                            MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                        )
                        eosQueued = true
                    } else {
                        val chunk = minOf(remaining, inBuf.capacity()) and 0x7FFF_FFFE
                        inBuf.put(pcmBytes, offset, chunk)
                        val ptsUs = (totalSamplesQueued * 1_000_000L) / sampleRateHz.toLong()
                        codec.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                        offset += chunk
                        totalSamplesQueued += (chunk / 2).toLong()
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    trackIndex = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                    muxerStarted = true
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                    if (muxerStarted && !isConfig && info.size > 0 && outBuf != null) {
                        outBuf.position(info.offset)
                        outBuf.limit(info.offset + info.size)
                        muxer.writeSampleData(trackIndex, outBuf, info)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        eosSeen = true
                    }
                }
            }
        }
        return muxerStarted
    }
}

/**
 * Hardware `AudioRecord` microphone recorder (`<= 5.0s` hard cap) and post-normalized `AudioTrack`
 * preview player with guaranteed teardown of `AudioRecordingCallback` and `AudioFocusRequest`.
 */
internal class CustomSoundRecorder(context: Context) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val recordingFlag = AtomicBoolean(false)
    private var captureThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var focusRequest: AudioFocusRequest? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private var previewTrack: AudioTrack? = null
    private val capturedSamples = ArrayList<Float>(CustomSoundAudioEngine.SAMPLE_RATE_HZ * 5)

    val isRecording: Boolean
        get() = recordingFlag.get()

    @SuppressLint("MissingPermission")
    fun startRecording(
        onProgress: (elapsedMs: Long, level: Float) -> Unit,
        onAutoStopped: (FloatArray) -> Unit,
        onError: () -> Unit,
    ): Boolean {
        if (recordingFlag.get()) return false
        if (CallAudioArbitration.isVoiceCallActive) {
            onError()
            return false
        }
        stopPreview()
        CallAudioArbitration.stopAllTts()
        MediaAudioHandoff.stopAll()
        stopInlineVoicePlayback()

        val sampleRate = CustomSoundAudioEngine.SAMPLE_RATE_HZ
        val minBuf =
            AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        if (minBuf <= 0) {
            onError()
            return false
        }
        val req = buildFocusRequest(onLost = { stopRecordingInternal(notifyAutoStop = false) })
        focusRequest = req
        val granted = runCatching {
            audioManager?.requestAudioFocus(req)
        }
            .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            abandonFocus()
            onError()
            return false
        }
        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuf * 2, 4096),
            )
        }
            .getOrNull()
        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            abandonFocus()
            onError()
            return false
        }
        val monitor =
            object : AudioManager.AudioRecordingCallback() {
                override fun onRecordingConfigChanged(
                    configs: MutableList<AudioRecordingConfiguration>?
                ) {
                    if (record.activeRecordingConfiguration?.isClientSilenced == true) {
                        stopRecordingInternal(notifyAutoStop = false)
                        postMain { onError() }
                    }
                }
            }
        runCatching { record.registerAudioRecordingCallback(appContext.mainExecutor, monitor) }
        recordingCallback = monitor
        audioRecord = record
        synchronized(capturedSamples) { capturedSamples.clear() }
        recordingFlag.set(true)
        try {
            record.startRecording()
        } catch (_: Exception) {
            teardownRecorder()
            onError()
            return false
        }
        val maxFrames =
            ((sampleRate.toLong() * CustomSoundAudioEngine.MAX_DURATION_MS) / 1000L).toInt()
        captureThread =
            Thread(
                    {
                        val chunk = ShortArray(1024)
                        var totalFrames = 0
                        var hitCap = false
                        try {
                            while (recordingFlag.get() && totalFrames < maxFrames) {
                                val toRead = minOf(chunk.size, maxFrames - totalFrames)
                                val read = record.read(chunk, 0, toRead)
                                if (read <= 0) break
                                var peak = 0f
                                synchronized(capturedSamples) {
                                    for (i in 0 until read) {
                                        val f = (chunk[i].toFloat() / 32768f).coerceIn(-1f, 1f)
                                        capturedSamples.add(f)
                                        val a = abs(f)
                                        if (a > peak) peak = a
                                    }
                                }
                                totalFrames += read
                                val elapsedMs = (totalFrames.toLong() * 1000L) / sampleRate.toLong()
                                postMain { onProgress(elapsedMs, peak) }
                            }
                            if (totalFrames >= maxFrames) hitCap = true
                        } finally {
                            teardownRecorder()
                            if (hitCap) {
                                val result = snapshotCapturedSamples()
                                postMain { onAutoStopped(result) }
                            }
                        }
                    },
                    "vipi-custom-sound-rec",
                )
                .apply {
                    isDaemon = true
                    start()
                }
        return true
    }

    fun stopRecording(): FloatArray {
        stopRecordingInternal(notifyAutoStop = false)
        return snapshotCapturedSamples()
    }

    private fun stopRecordingInternal(notifyAutoStop: Boolean) {
        recordingFlag.set(false)
        val worker = captureThread
        if (worker != null && worker !== Thread.currentThread()) {
            runCatching { worker.join(500L) }
        }
        teardownRecorder()
        if (notifyAutoStop) {
            snapshotCapturedSamples()
        }
    }

    fun playNormalizedPreview(
        normalized: CustomSoundNormalizedAudio,
        onCompleted: () -> Unit = {},
    ): Boolean {
        stopPreview()
        if (!normalized.accepted || normalized.outputSamples.isEmpty()) {
            onCompleted()
            return false
        }
        if (CallAudioArbitration.isVoiceCallActive) {
            onCompleted()
            return false
        }
        val pcmBytes = CustomSoundAudioEngine.floatToPcm16Le(normalized.outputSamples)
        return try {
            val track =
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(normalized.sampleRateHz)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(pcmBytes.size, 4096))
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            previewTrack = track
            track.write(pcmBytes, 0, pcmBytes.size)
            track.notificationMarkerPosition = normalized.outputSamples.size
            track.setPlaybackPositionUpdateListener(
                object : AudioTrack.OnPlaybackPositionUpdateListener {
                    override fun onMarkerReached(t: AudioTrack?) {
                        postMain {
                            stopPreview()
                            onCompleted()
                        }
                    }

                    override fun onPeriodicNotification(t: AudioTrack?) = Unit
                },
                Handler(Looper.getMainLooper()),
            )
            track.play()
            true
        } catch (_: Exception) {
            stopPreview()
            onCompleted()
            false
        }
    }

    fun stopPreview() {
        val active = previewTrack
        previewTrack = null
        if (active != null) {
            runCatching { active.stop() }
            runCatching { active.release() }
        }
    }

    fun release() {
        stopRecordingInternal(notifyAutoStop = false)
        stopPreview()
    }

    private fun snapshotCapturedSamples(): FloatArray =
        synchronized(capturedSamples) {
            FloatArray(capturedSamples.size) { idx -> capturedSamples[idx] }
        }

    private fun teardownRecorder() {
        recordingFlag.set(false)
        val rec = audioRecord
        val cb = recordingCallback
        audioRecord = null
        recordingCallback = null
        captureThread = null
        teardownMicCapture(
            unregisterCallback =
                if (rec != null && cb != null) {
                    { rec.unregisterAudioRecordingCallback(cb) }
                } else null,
            stopRecorder = { rec?.stop() },
            releaseRecorder = { rec?.release() },
            abandonFocus = { abandonFocus() },
            hasRecorder = rec != null,
        )
    }

    private fun abandonFocus() {
        val req = focusRequest
        focusRequest = null
        if (req != null) {
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
    }

    private fun buildFocusRequest(onLost: () -> Unit): AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(
                { change -> if (change < 0) onLost() },
                Handler(Looper.getMainLooper()),
            )
            .build()

    private fun postMain(block: () -> Unit) {
        Handler(Looper.getMainLooper()).post(block)
    }
}
