package co.fallsoft.vipi.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.MicCapture
import co.fallsoft.vipi.media.ShortVoiceTranscriptHelper
import co.fallsoft.vipi.media.VoiceWaveformCache
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Lifecycle state of a real walkie-talkie capture -> encrypt -> E2EE wire send. */
internal enum class WalkieSendState {
    IDLE,
    RECORDING,
    ENCRYPTING,
    SENT,
    FAILED,
}

/** Pure-JVM helpers shared by [WalkieAudioPipeline] and unit tests. */
internal object WalkieAudioMath {
    const val MIN_COMMIT_DURATION_MS = 350L
    const val VOICE_WALKIE_PLACEHOLDER = "Voice walkie"

    fun smoothAmplitude(previous: Float, raw: Float): Float {
        val clamped = raw.coerceIn(0f, 1f)
        val alpha = if (clamped > previous) 0.62f else 0.25f
        return (previous + (clamped - previous) * alpha).coerceIn(0f, 1f)
    }

    fun isDurationCommittable(durationMs: Long): Boolean = durationMs >= MIN_COMMIT_DURATION_MS

    fun formatDurationSeconds(durationMs: Long): String {
        val sec = (durationMs.coerceAtLeast(0L) + 500L) / 1_000L
        return "${sec.coerceAtLeast(1L)}s"
    }
}

/**
 * Real end-to-end Walkie-Talkie pipeline backed by [MicCapture] + [AttachmentRepository] +
 * `chat.sendAttachments` (1:1 DM) / `groups.send` (Group v2).
 *
 * Reuses existing `MicCapture` without modifying it and guarantees temp `.m4a` files are deleted in
 * `finally` on every path (commit, cancel, or error).
 */
internal class WalkieAudioPipeline(private val scope: CoroutineScope) {
    var state by mutableStateOf(WalkieSendState.IDLE)
        private set

    var activeTargetKey by mutableStateOf<String?>(null)
        private set

    var liveAmplitude by mutableFloatStateOf(0f)
        private set

    var elapsedMs by mutableLongStateOf(0L)
        private set

    var lastError by mutableStateOf<String?>(null)
        private set

    private var capture: MicCapture? = null
    private var lastAppContext: Context? = null
    private var meterJob: Job? = null
    private var startedAtMonoMs: Long = 0L
    private val sessionGeneration = AtomicLong(0L)
    @Volatile private var activeSessionGen: Long = 0L

    val isRecording: Boolean
        get() = state == WalkieSendState.RECORDING && capture != null

    fun hasMicPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun startRecording(
        context: Context,
        accountId: UUID,
        targetKey: String,
        onLimitReached: () -> Unit = {},
        onFailure: (String) -> Unit = {},
    ): Boolean {
        if (!hasMicPermission(context)) {
            val msg = "Microphone permission required for walkie-talkie"
            lastError = msg
            state = WalkieSendState.FAILED
            onFailure(msg)
            return false
        }
        cancel()
        val myGen = sessionGeneration.incrementAndGet()
        activeSessionGen = myGen
        val appContext = context.applicationContext
        lastAppContext = appContext
        val mic = MicCapture(appContext, accountId)
        return try {
            mic.start(
                onLimit = {
                    scope.launch {
                        if (isCurrentGeneration(myGen)) onLimitReached()
                    }
                },
                onFailure = {
                    scope.launch {
                        if (!isCurrentGeneration(myGen)) return@launch
                        cancel()
                        val msg = "Microphone interrupted"
                        lastError = msg
                        state = WalkieSendState.FAILED
                        onFailure(msg)
                    }
                },
            )
            capture = mic
            activeTargetKey = targetKey
            startedAtMonoMs = SystemClock.elapsedRealtime()
            elapsedMs = 0L
            liveAmplitude = 0f
            lastError = null
            state = WalkieSendState.RECORDING
            meterJob = scope.launch {
                while (isActive && capture === mic && isCurrentGeneration(myGen)) {
                    val raw = mic.amplitude()
                    liveAmplitude = WalkieAudioMath.smoothAmplitude(liveAmplitude, raw)
                    elapsedMs = (SystemClock.elapsedRealtime() - startedAtMonoMs).coerceAtLeast(0L)
                    delay(55L)
                }
            }
            true
        } catch (err: Exception) {
            mic.finish(keep = false)
            if (isCurrentGeneration(myGen)) {
                val msg = err.message ?: "Unable to start microphone"
                lastError = msg
                state = WalkieSendState.FAILED
                onFailure(msg)
            }
            false
        }
    }

    fun cancel() {
        sessionGeneration.incrementAndGet()
        meterJob?.cancel()
        meterJob = null
        capture?.finish(keep = false)
        capture = null
        activeTargetKey = null
        liveAmplitude = 0f
        elapsedMs = 0L
        if (state == WalkieSendState.RECORDING) {
            state = WalkieSendState.IDLE
        }
    }

    internal fun currentGeneration(): Long = sessionGeneration.get()

    internal fun isCurrentGeneration(gen: Long): Boolean = sessionGeneration.get() == gen

    internal fun markGenerationStartedForTest(gen: Long) {
        sessionGeneration.set(gen)
        activeSessionGen = gen
        state = WalkieSendState.ENCRYPTING
        activeTargetKey = "target-$gen"
    }

    internal fun completeGenerationForTest(gen: Long, targetFile: File? = null) {
        try {
            if (isCurrentGeneration(gen)) {
                state = WalkieSendState.SENT
                lastError = null
            }
        } finally {
            targetFile?.delete()
            if (isCurrentGeneration(gen)) {
                activeTargetKey = null
                liveAmplitude = 0f
            }
        }
    }

    private data class StoppedWalkieClip(
        val file: File,
        val durationMs: Long,
        val waveformPeaks: List<Float>,
    )

    private suspend fun prepareVoiceManifestWithTranscript(
        repository: AttachmentRepository,
        file: File,
        durationMs: Long,
        capturedWaveform: List<Float>,
        context: Context?,
        candidateLanguageCodes: List<String>,
    ): AttachmentManifest {
        val prepared =
            withContext(Dispatchers.IO) {
                repository.prepareFile(file, AttachmentKind.VOICE)
            }
        if (capturedWaveform.isNotEmpty()) {
            VoiceWaveformCache.put(prepared.id.toString(), capturedWaveform)
        }
        val effectiveDurationMs = prepared.durationMillis ?: durationMs
        val effectiveLangs = candidateLanguageCodes.ifEmpty { listOf(Locale.getDefault().language) }
        val snippet =
            if (context != null) {
                ShortVoiceTranscriptHelper.transcribeShortClipBestEffort(
                    context = context,
                    audioFile = file,
                    durationMs = effectiveDurationMs,
                    candidateLanguageCodes = effectiveLangs,
                )
            } else null
        return if (snippet != null) {
            prepared.copy(transcriptPreview = snippet.first, transcriptLang = snippet.second)
        } else prepared
    }

    fun finishAndSendToDirect(
        chat: ChatSession,
        peer: UUID,
        repository: AttachmentRepository,
        workScope: CoroutineScope = scope,
        onSent: (durationMs: Long) -> Unit = {},
        onError: (String) -> Unit = {},
        context: Context? = lastAppContext,
        candidateLanguageCodes: List<String> = emptyList(),
    ) {
        val commitGen = activeSessionGen
        val clip =
            stopAndExtract()
                ?: run {
                    onError("Hold a little longer to send a walkie")
                    return
                }
        val (file, durationMs, capturedWaveform) = clip
        state = WalkieSendState.ENCRYPTING
        val appContext = context?.applicationContext ?: lastAppContext
        workScope.launch {
            try {
                val manifest =
                    prepareVoiceManifestWithTranscript(
                        repository = repository,
                        file = file,
                        durationMs = durationMs,
                        capturedWaveform = capturedWaveform,
                        context = appContext,
                        candidateLanguageCodes = candidateLanguageCodes,
                    )
                chat.sendAttachments(
                    text = WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                    peer = peer,
                    attachments = listOf(manifest),
                )
                chat.requestSynchronize()
                if (isCurrentGeneration(commitGen)) {
                    state = WalkieSendState.SENT
                    lastError = null
                }
                onSent(durationMs)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                val msg = err.message ?: "Failed to send walkie"
                if (isCurrentGeneration(commitGen)) {
                    lastError = msg
                    state = WalkieSendState.FAILED
                }
                onError(msg)
            } finally {
                file.delete()
                if (isCurrentGeneration(commitGen)) {
                    activeTargetKey = null
                    liveAmplitude = 0f
                }
            }
        }
    }

    fun finishAndSendToGroup(
        session: GroupsSession,
        group: GroupSnapshot,
        repository: AttachmentRepository,
        workScope: CoroutineScope = scope,
        onSent: (durationMs: Long) -> Unit = {},
        onError: (String) -> Unit = {},
        context: Context? = lastAppContext,
        candidateLanguageCodes: List<String> = emptyList(),
    ) {
        val commitGen = activeSessionGen
        val clip =
            stopAndExtract()
                ?: run {
                    onError("Hold a little longer to send a walkie")
                    return
                }
        val (file, durationMs, capturedWaveform) = clip
        state = WalkieSendState.ENCRYPTING
        val appContext = context?.applicationContext ?: lastAppContext
        workScope.launch {
            try {
                val manifest =
                    prepareVoiceManifestWithTranscript(
                        repository = repository,
                        file = file,
                        durationMs = durationMs,
                        capturedWaveform = capturedWaveform,
                        context = appContext,
                        candidateLanguageCodes = candidateLanguageCodes,
                    )
                val sent =
                    session.send(
                        group = group,
                        text = WalkieAudioMath.VOICE_WALKIE_PLACEHOLDER,
                        attachments = listOf(manifest),
                    )
                if (sent) {
                    if (isCurrentGeneration(commitGen)) {
                        state = WalkieSendState.SENT
                        lastError = null
                    }
                    onSent(durationMs)
                } else {
                    val msg = "Group walkie could not be queued"
                    if (isCurrentGeneration(commitGen)) {
                        lastError = msg
                        state = WalkieSendState.FAILED
                    }
                    onError(msg)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                val msg = err.message ?: "Failed to send group walkie"
                if (isCurrentGeneration(commitGen)) {
                    lastError = msg
                    state = WalkieSendState.FAILED
                }
                onError(msg)
            } finally {
                file.delete()
                if (isCurrentGeneration(commitGen)) {
                    activeTargetKey = null
                    liveAmplitude = 0f
                }
            }
        }
    }

    private fun stopAndExtract(): StoppedWalkieClip? {
        meterJob?.cancel()
        meterJob = null
        val mic = capture ?: return null
        capture = null
        val durationMs = (SystemClock.elapsedRealtime() - startedAtMonoMs).coerceAtLeast(0L)
        val capturedWaveform = mic.consumeRecordedWaveform()
        if (!WalkieAudioMath.isDurationCommittable(durationMs)) {
            mic.finish(keep = false)
            activeTargetKey = null
            liveAmplitude = 0f
            elapsedMs = 0L
            state = WalkieSendState.IDLE
            return null
        }
        val file = mic.finish(keep = true)
        elapsedMs = durationMs
        if (file == null || !file.isFile || file.length() <= 0L) {
            activeTargetKey = null
            liveAmplitude = 0f
            state = WalkieSendState.FAILED
            return null
        }
        return StoppedWalkieClip(file, durationMs, capturedWaveform)
    }
}
