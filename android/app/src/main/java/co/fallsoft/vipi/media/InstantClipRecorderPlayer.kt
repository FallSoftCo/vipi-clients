package co.fallsoft.vipi.media

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.PlaybackParams
import android.os.Build
import android.os.SystemClock
import java.io.File
import java.util.UUID

internal data class RecordedInstantClip(
    val id: String,
    val bytes: ByteArray,
    val durationMs: Int,
    val mime: String,
)

/**
 * Compact hold-to-speak recorder and `0.75×` / `1.0×` learner-speed player for Instant Clips
 * fallback mode during severe spotty-zone calls.
 */
internal class InstantClipRecorderPlayer(private val context: Context) {
    private val appContext = context.applicationContext
    private var recorder: MediaRecorder? = null
    private var activeFile: File? = null
    private var startedAtMs: Long = 0L
    private var player: MediaPlayer? = null
    private var playingTempFile: File? = null

    fun startRecording(): Boolean {
        stopPlayback()
        stopRecording(keep = false)
        var mediaRecorder: MediaRecorder? = null
        var file: File? = null
        return try {
            val dir = File(appContext.cacheDir, "call-instant-clips").apply { mkdirs() }
            file = File.createTempFile("clip-", ".m4a", dir)
            @Suppress("DEPRECATION")
            mediaRecorder =
                if (Build.VERSION.SDK_INT >= 31) MediaRecorder(appContext) else MediaRecorder()
            mediaRecorder.setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
            mediaRecorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mediaRecorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mediaRecorder.setAudioChannels(1)
            mediaRecorder.setAudioSamplingRate(16_000)
            mediaRecorder.setAudioEncodingBitRate(16_000)
            mediaRecorder.setMaxDuration(MAX_CLIP_DURATION_MS)
            mediaRecorder.setOutputFile(file.absolutePath)
            mediaRecorder.prepare()
            mediaRecorder.start()
            recorder = mediaRecorder
            activeFile = file
            startedAtMs = SystemClock.elapsedRealtime()
            true
        } catch (_: Exception) {
            runCatching { mediaRecorder?.release() }
            file?.delete()
            stopRecording(keep = false)
            false
        }
    }

    fun stopRecording(keep: Boolean): RecordedInstantClip? {
        val current = recorder
        val file = activeFile
        recorder = null
        activeFile = null
        val elapsedMs = (SystemClock.elapsedRealtime() - startedAtMs).coerceAtLeast(250L).toInt()
        val stopped =
            current != null &&
                runCatching {
                        current.stop()
                        true
                    }
                    .getOrDefault(false)
        runCatching { current?.release() }
        if (!keep || !stopped || file == null || !file.isFile) {
            file?.delete()
            return null
        }
        return try {
            val bytes = file.readBytes()
            if (bytes.isEmpty() || bytes.size > MAX_CLIP_BYTES) null
            else
                RecordedInstantClip(
                    id = UUID.randomUUID().toString(),
                    bytes = bytes,
                    durationMs = elapsedMs.coerceIn(250, MAX_CLIP_DURATION_MS),
                    mime = "audio/mp4",
                )
        } catch (_: Exception) {
            null
        } finally {
            file.delete()
        }
    }

    fun playClip(bytes: ByteArray, slowSpeed: Boolean, onCompleted: () -> Unit) {
        stopPlayback()
        if (bytes.isEmpty() || bytes.size > MAX_CLIP_BYTES) {
            onCompleted()
            return
        }
        runCatching {
            val dir = File(appContext.cacheDir, "call-instant-clips").apply { mkdirs() }
            val temp = File.createTempFile("play-", ".m4a", dir)
            temp.writeBytes(bytes)
            playingTempFile = temp
            val mediaPlayer = MediaPlayer()
            player = mediaPlayer
            mediaPlayer.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mediaPlayer.setDataSource(temp.absolutePath)
            mediaPlayer.setOnPreparedListener { mp ->
                runCatching {
                    val speed = if (slowSpeed) LEARNER_SLOW_SPEED else NORMAL_SPEED
                    mp.playbackParams = PlaybackParams().setSpeed(speed).setPitch(1.0f)
                }
                mp.start()
            }
            mediaPlayer.setOnCompletionListener {
                stopPlayback()
                onCompleted()
            }
            mediaPlayer.setOnErrorListener { _, _, _ ->
                stopPlayback()
                onCompleted()
                true
            }
            mediaPlayer.prepareAsync()
        }
            .onFailure {
                stopPlayback()
                onCompleted()
            }
    }

    fun stopPlayback() {
        player?.let { mp ->
            runCatching { mp.stop() }
            runCatching { mp.release() }
        }
        player = null
        playingTempFile?.delete()
        playingTempFile = null
    }

    fun release() {
        stopRecording(keep = false)
        stopPlayback()
    }

    companion object {
        const val MAX_CLIP_DURATION_MS = 15_000
        const val MAX_CLIP_BYTES = 34_000
        const val NORMAL_SPEED = 1.0f
        const val LEARNER_SLOW_SPEED = 0.75f
    }
}
