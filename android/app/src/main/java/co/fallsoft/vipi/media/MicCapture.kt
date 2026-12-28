package co.fallsoft.vipi.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import co.fallsoft.vipi.transport.CallAudioArbitration
import java.io.File
import java.util.UUID
import kotlin.math.log10

internal fun teardownMicCapture(
    unregisterCallback: (() -> Unit)?,
    stopRecorder: () -> Unit,
    releaseRecorder: () -> Unit,
    abandonFocus: (() -> Unit)?,
    hasRecorder: Boolean,
): Boolean =
    try {
        if (!hasRecorder) {
            false
        } else {
            try {
                unregisterCallback?.let { runCatching { it() } }
                try {
                    stopRecorder()
                    true
                } catch (_: RuntimeException) {
                    false
                }
            } finally {
                runCatching { releaseRecorder() }
            }
        }
    } finally {
        abandonFocus?.let { runCatching { it() } }
    }

internal fun captureFile(context: Context, account: UUID, suffix: String): File {
    val dir =
        File(context.cacheDir, "media-capture/$account").apply { check(isDirectory || mkdirs()) }
    dir.listFiles()
        ?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000 }
        ?.forEach { it.delete() }
    return File.createTempFile("capture-", suffix, dir)
}

internal class MicCapture(private val context: Context, private val account: UUID) {
    private val audioManager = context.applicationContext.getSystemService(AudioManager::class.java)
    private var focusRequest: AudioFocusRequest? = null
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var recordingCallback: AudioManager.AudioRecordingCallback? = null
    private val peakLock = Any()
    private val recordedPeaks = ArrayList<Float>(256)
    var startedAt = 0L
        private set

    fun start(onLimit: () -> Unit, onFailure: () -> Unit) {
        check(recorder == null && file == null)
        check(!CallAudioArbitration.isVoiceCallActive) {
            "Microphone capture is disabled while a voice call is active"
        }
        CallAudioArbitration.stopAllTts()
        co.fallsoft.vipi.transport.MediaAudioHandoff.stopAll()
        stopInlineVoicePlayback()
        try {
            val attrs =
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            val req =
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(
                        { change -> if (change < 0 && recorder != null) onFailure() },
                        android.os.Handler(android.os.Looper.getMainLooper()),
                    )
                    .build()
            focusRequest = req
            val granted = runCatching {
                audioManager.requestAudioFocus(req)
            }
                .getOrDefault(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
            check(granted == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                "Audio focus required for voice recording"
            }
            val path = captureFile(context, account, ".m4a")
            file = path
            @Suppress("DEPRECATION")
            val active =
                if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
            recorder = active
            active.setAudioSource(MediaRecorder.AudioSource.MIC)
            active.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            active.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            active.setAudioEncodingBitRate(64_000)
            active.setAudioSamplingRate(44100)
            active.setMaxDuration(179_000)
            active.setOutputFile(path.path)
            active.setOnInfoListener { source, what, _ ->
                if (
                    source === recorder &&
                        what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED
                )
                    onLimit()
            }
            active.setOnErrorListener { source, _, _ -> if (source === recorder) onFailure() }
            val monitor =
                object : AudioManager.AudioRecordingCallback() {
                    override fun onRecordingConfigChanged(
                        configs: MutableList<AudioRecordingConfiguration>?
                    ) {
                        if (
                            recorder === active &&
                                active.activeRecordingConfiguration?.isClientSilenced == true
                        )
                            onFailure()
                    }
                }
            active.registerAudioRecordingCallback(context.mainExecutor, monitor)
            recordingCallback = monitor
            active.prepare()
            synchronized(peakLock) { recordedPeaks.clear() }
            active.start()
            startedAt = SystemClock.elapsedRealtime()
        } catch (failure: Exception) {
            finish(false)
            throw failure
        }
    }

    fun amplitude(): Float {
        val amplitude = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
        val normalized =
            ((20.0 * log10(maxOf(1, amplitude) / 32767.0) + 60.0) / 60.0)
                .coerceIn(0.0, 1.0)
                .toFloat()
        recordPeakSample(normalized)
        return normalized
    }

    private fun recordPeakSample(sample: Float) {
        synchronized(peakLock) {
            if (recordedPeaks.size >= 512) {
                // Keep memory bounded on long recordings by folding adjacent pairs via max.
                val compacted = ArrayList<Float>(256)
                var i = 0
                while (i < recordedPeaks.size) {
                    val a = recordedPeaks[i]
                    val b = if (i + 1 < recordedPeaks.size) recordedPeaks[i + 1] else a
                    compacted.add(maxOf(a, b))
                    i += 2
                }
                recordedPeaks.clear()
                recordedPeaks.addAll(compacted)
            }
            recordedPeaks.add(sample)
        }
    }

    /** Returns and clears the normalized real-time metering peaks captured during this session. */
    fun consumeRecordedWaveform(): List<Float> {
        val snapshot =
            synchronized(peakLock) {
                if (recordedPeaks.isEmpty()) return emptyList()
                val copy = ArrayList(recordedPeaks)
                recordedPeaks.clear()
                copy
            }
        return normalizeWaveformPeaks(snapshot, VOICE_NOTE_WAVEFORM_BARS)
    }

    fun finish(keep: Boolean): File? {
        val path = file
        val active = recorder
        val callback = recordingCallback
        val focus = focusRequest
        recorder = null
        recordingCallback = null
        file = null
        focusRequest = null
        val stopped =
            teardownMicCapture(
                unregisterCallback =
                    if (active != null && callback != null) {
                        { active.unregisterAudioRecordingCallback(callback) }
                    } else null,
                stopRecorder = { active?.stop() },
                releaseRecorder = { active?.release() },
                abandonFocus = focus?.let { req -> { audioManager.abandonAudioFocusRequest(req) } },
                hasRecorder = active != null,
            )
        if (stopped && keep && path != null && path.length() > 0) return path
        path?.delete()
        return null
    }
}
