package co.fallsoft.vipi.chat

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.stopInlineVoicePlayback
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.transport.MediaAudioHandoff
import co.fallsoft.vipi.walkieflow.ExpressCaptureMode
import co.fallsoft.vipi.walkieflow.VideoCircleCameraLens
import co.fallsoft.vipi.walkieflow.VideoCircleCameraPolicy
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Lifecycle state of a Floor `0` `<= 15s` Video Circle capture -> finalize -> E2EE wire send. */
internal enum class WalkieVideoCircleState {
    IDLE,
    STARTING,
    RECORDING,
    FINALIZING,
    ENCRYPTING,
    SENT,
    FAILED,
}

/** Explicit dispatch target for Floor `0` express swipe commits. */
internal enum class ExpressCommitDispatch {
    AUDIO_PTT,
    VIDEO_CIRCLE,
}

/** Pure-JVM helpers shared by [WalkieVideoCirclePipeline], [InboxWalkieEntryRow], and tests. */
internal object WalkieVideoCircleMath {
    const val MAX_DURATION_MS = WalkieFlowPolicy.VIDEO_CIRCLE_MAX_DURATION_MS
    const val MIN_COMMIT_DURATION_MS = WalkieFlowPolicy.VIDEO_CIRCLE_MIN_DURATION_MS
    const val VIDEO_CIRCLE_PLACEHOLDER = "Video"
    const val TEMP_FILE_PREFIX = "walkie-video-circle-"
    const val TEMP_FILE_SUFFIX = ".mp4"
    const val STALE_TEMP_FILE_MAX_AGE_MS = 3_600_000L
    const val CAMERA_PERMISSION_ERROR = "Camera permission required for video circle"
    const val CALL_ACTIVE_ERROR = "Video circle is unavailable during a voice call"
    const val NO_CAMERA_ERROR = "No camera available for video circle"
    const val TOO_SHORT_ERROR = "Hold a little longer to send a video circle"
    const val FINALIZE_TIMEOUT_MS = 5_000L

    fun resolveCommitDispatch(mode: ExpressCaptureMode): ExpressCommitDispatch =
        when (mode) {
            ExpressCaptureMode.WALKIE_PTT -> ExpressCommitDispatch.AUDIO_PTT
            ExpressCaptureMode.VIDEO_CIRCLE -> ExpressCommitDispatch.VIDEO_CIRCLE
        }

    fun isDurationCommittable(durationMs: Long): Boolean = durationMs >= MIN_COMMIT_DURATION_MS

    fun clampDurationMs(durationMs: Long): Long = durationMs.coerceIn(0L, MAX_DURATION_MS)

    fun isTempVideoCircleFile(file: File): Boolean =
        file.name.startsWith(TEMP_FILE_PREFIX) && file.name.endsWith(TEMP_FILE_SUFFIX)

    fun newTempFile(cacheDir: File): File {
        if (!cacheDir.exists()) cacheDir.mkdirs()
        return File(cacheDir, "$TEMP_FILE_PREFIX${UUID.randomUUID()}$TEMP_FILE_SUFFIX")
    }

    fun cleanupTempFiles(
        cacheDir: File,
        maxAgeMs: Long = 0L,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val entries = cacheDir.listFiles() ?: return 0
        var removed = 0
        for (entry in entries) {
            if (!entry.isFile || !isTempVideoCircleFile(entry)) continue
            val shouldDelete = maxAgeMs <= 0L || (nowMs - entry.lastModified()) > maxAgeMs
            if (shouldDelete && entry.delete()) removed++
        }
        return removed
    }

    fun isAcceptableFinalizeError(errorCode: Int): Boolean =
        errorCode == VideoRecordEvent.Finalize.ERROR_NONE ||
            errorCode == VideoRecordEvent.Finalize.ERROR_DURATION_LIMIT_REACHED

    fun formatDurationSeconds(durationMs: Long): String =
        WalkieAudioMath.formatDurationSeconds(clampDurationMs(durationMs))
}

internal fun dispatchExpressCaptureCommit(
    mode: ExpressCaptureMode,
    onAudioPtt: () -> Unit,
    onVideoCircle: () -> Unit,
): ExpressCommitDispatch {
    val target = WalkieVideoCircleMath.resolveCommitDispatch(mode)
    when (target) {
        ExpressCommitDispatch.AUDIO_PTT -> onAudioPtt()
        ExpressCommitDispatch.VIDEO_CIRCLE -> onVideoCircle()
    }
    return target
}

internal fun validateVideoCircleStart(
    hasCameraPermission: Boolean,
    isVoiceCallActive: Boolean,
): String? =
    when {
        !hasCameraPermission -> WalkieVideoCircleMath.CAMERA_PERMISSION_ERROR
        isVoiceCallActive -> WalkieVideoCircleMath.CALL_ACTIVE_ERROR
        else -> null
    }

private data class VideoCircleFinalizeResult(
    val file: File,
    val durationMs: Long,
    val errorCode: Int,
)

/**
 * Real end-to-end Floor `0` `<= 15s` Video Circle pipeline backed by CameraX
 * (`ProcessCameraProvider`
 * + `Preview` + `VideoCapture<Recorder>` + `FileOutputOptions`) and the existing E2EE
 *   [AttachmentRepository] `AttachmentKind.VIDEO` pipeline.
 *
 * Guarantees:
 * - Never falls back silently to audio-only capture when `CAMERA` permission is missing or capture
 *   fails.
 * - Single atomic CameraX binding (`Preview` + `VideoCapture`) so the `172dp` live viewfinder shows
 *   the exact feed being recorded with zero competing camera sessions.
 * - Hard `15,000 ms` duration cap enforced both natively by CameraX `setDurationLimitMillis` and by
 *   the Compose elapsed countdown.
 * - Immediate cleanup of temp `.mp4` files and CameraX use cases on cancel, error, completion,
 *   lifecycle pause/stop, disposal, and account erasure.
 */
internal class WalkieVideoCirclePipeline(private val scope: CoroutineScope) {
    var state by mutableStateOf(WalkieVideoCircleState.IDLE)
        private set

    var activeTargetKey by mutableStateOf<String?>(null)
        private set

    var elapsedMs by mutableLongStateOf(0L)
        private set

    var surfaceRequest by mutableStateOf<SurfaceRequest?>(null)
        private set

    var lastError by mutableStateOf<String?>(null)
        private set

    private var cameraProvider: ProcessCameraProvider? = null
    private var boundPreview: Preview? = null
    private var boundUseCases: List<UseCase> = emptyList()
    private var activeRecording: Recording? = null
    private var activeTempFile: File? = null
    private var finalizeDeferred: CompletableDeferred<VideoCircleFinalizeResult?>? = null
    private var startJob: Job? = null
    private var timerJob: Job? = null
    private var lastAppContext: Context? = null
    private var startedAtMonoMs: Long = 0L
    private val sessionGeneration = AtomicLong(0L)
    @Volatile private var activeSessionGen: Long = 0L

    val isActive: Boolean
        get() =
            state == WalkieVideoCircleState.STARTING || state == WalkieVideoCircleState.RECORDING

    val isRecording: Boolean
        get() = state == WalkieVideoCircleState.RECORDING && activeRecording != null

    fun hasCameraPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun hasAudioPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun startRecording(
        context: Context,
        lifecycleOwner: LifecycleOwner,
        targetKey: String,
        onFailure: (String) -> Unit = {},
    ): Boolean {
        val guardError =
            validateVideoCircleStart(
                hasCameraPermission = hasCameraPermission(context),
                isVoiceCallActive = CallAudioArbitration.isVoiceCallActive,
            )
        if (guardError != null) {
            cancel()
            lastError = guardError
            state = WalkieVideoCircleState.FAILED
            onFailure(guardError)
            return false
        }
        cancel()
        val myGen = sessionGeneration.incrementAndGet()
        activeSessionGen = myGen
        val appContext = context.applicationContext
        lastAppContext = appContext
        WalkieVideoCircleMath.cleanupTempFiles(
            cacheDir = appContext.cacheDir,
            maxAgeMs = WalkieVideoCircleMath.STALE_TEMP_FILE_MAX_AGE_MS,
        )
        activeTargetKey = targetKey
        elapsedMs = 0L
        lastError = null
        state = WalkieVideoCircleState.STARTING
        CallAudioArbitration.stopAllTts()
        MediaAudioHandoff.stopAll()
        stopInlineVoicePlayback()
        startJob = scope.launch {
            bindAndBeginRecording(appContext, lifecycleOwner, myGen, onFailure)
        }
        return true
    }

    @SuppressLint("MissingPermission")
    private suspend fun bindAndBeginRecording(
        appContext: Context,
        lifecycleOwner: LifecycleOwner,
        myGen: Long,
        onFailure: (String) -> Unit,
    ) {
        var tempFile: File? = null
        try {
            val provider = ProcessCameraProvider.awaitInstance(appContext)
            if (!isCurrentGeneration(myGen)) return
            cameraProvider = provider
            val selector = resolveCameraSelector(provider)
            if (selector == null) {
                failSession(myGen, WalkieVideoCircleMath.NO_CAMERA_ERROR, onFailure)
                return
            }
            unbindCameraUseCases()
            val preview =
                Preview.Builder().build().apply {
                    setSurfaceProvider { req ->
                        if (isCurrentGeneration(myGen)) surfaceRequest = req
                        else req.willNotProvideSurface()
                    }
                }
            val recorder =
                Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(
                            Quality.SD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                        )
                    )
                    .build()
            val videoCapture = VideoCapture.withOutput(recorder)
            provider.bindToLifecycle(lifecycleOwner, selector, preview, videoCapture)
            boundPreview = preview
            boundUseCases = listOf(preview, videoCapture)

            val file = WalkieVideoCircleMath.newTempFile(appContext.cacheDir)
            tempFile = file
            activeTempFile = file
            val deferred = CompletableDeferred<VideoCircleFinalizeResult?>()
            finalizeDeferred = deferred
            val outputOptions =
                FileOutputOptions.Builder(file)
                    .setDurationLimitMillis(WalkieVideoCircleMath.MAX_DURATION_MS)
                    .build()
            var pending = recorder.prepareRecording(appContext, outputOptions)
            if (hasAudioPermission(appContext)) {
                pending = pending.withAudioEnabled()
            }
            activeRecording =
                pending.start(ContextCompat.getMainExecutor(appContext)) { event ->
                    handleRecordEvent(event, myGen, file, deferred, onFailure)
                }
        } catch (cancel: CancellationException) {
            tempFile?.delete()
            if (isCurrentGeneration(myGen)) unbindCameraUseCases()
            throw cancel
        } catch (err: Exception) {
            tempFile?.delete()
            failSession(
                myGen,
                err.message ?: "Unable to start camera for video circle",
                onFailure,
            )
        }
    }

    private fun resolveCameraSelector(provider: ProcessCameraProvider): CameraSelector? {
        val frontOk = runCatching {
            provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
        }
            .getOrDefault(false)
        val backOk = runCatching {
            provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
        }
            .getOrDefault(false)
        return when (
            VideoCircleCameraPolicy.selectLens(hasFrontCamera = frontOk, hasBackCamera = backOk)
        ) {
            VideoCircleCameraLens.FRONT -> CameraSelector.DEFAULT_FRONT_CAMERA
            VideoCircleCameraLens.BACK -> CameraSelector.DEFAULT_BACK_CAMERA
            VideoCircleCameraLens.NONE -> null
        }
    }

    private fun handleRecordEvent(
        event: VideoRecordEvent,
        myGen: Long,
        file: File,
        deferred: CompletableDeferred<VideoCircleFinalizeResult?>,
        onFailure: (String) -> Unit,
    ) {
        when (event) {
            is VideoRecordEvent.Start -> {
                if (!isCurrentGeneration(myGen)) return
                startedAtMonoMs = SystemClock.elapsedRealtime()
                state = WalkieVideoCircleState.RECORDING
                timerJob?.cancel()
                timerJob = scope.launch {
                    while (
                        isActive &&
                            isCurrentGeneration(myGen) &&
                            state == WalkieVideoCircleState.RECORDING
                    ) {
                        elapsedMs =
                            WalkieVideoCircleMath.clampDurationMs(
                                SystemClock.elapsedRealtime() - startedAtMonoMs
                            )
                        delay(50L)
                    }
                }
            }
            is VideoRecordEvent.Finalize -> {
                timerJob?.cancel()
                timerJob = null
                val recordedMs =
                    (event.recordingStats.recordedDurationNanos / 1_000_000L).takeIf { it > 0L }
                        ?: elapsedMs
                val result =
                    VideoCircleFinalizeResult(
                        file = file,
                        durationMs = WalkieVideoCircleMath.clampDurationMs(recordedMs),
                        errorCode = event.error,
                    )
                val delivered = deferred.complete(result)
                val isCurrent = isCurrentGeneration(myGen)
                if (isCurrent) {
                    activeRecording = null
                    unbindCameraUseCases()
                }
                if (!delivered || (isCurrent && state != WalkieVideoCircleState.FINALIZING)) {
                    file.delete()
                    if (isCurrent) {
                        activeTempFile = null
                        activeTargetKey = null
                        elapsedMs = 0L
                        if (!WalkieVideoCircleMath.isAcceptableFinalizeError(event.error)) {
                            val msg = "Video circle recording interrupted"
                            lastError = msg
                            state = WalkieVideoCircleState.FAILED
                            onFailure(msg)
                        } else if (state == WalkieVideoCircleState.RECORDING) {
                            state = WalkieVideoCircleState.IDLE
                        }
                    }
                }
            }
            else -> Unit
        }
    }

    private fun failSession(myGen: Long, message: String, onFailure: (String) -> Unit) {
        if (!isCurrentGeneration(myGen)) return
        timerJob?.cancel()
        timerJob = null
        activeRecording?.let { runCatching { it.stop() } }
        activeRecording = null
        unbindCameraUseCases()
        finalizeDeferred?.complete(null)
        finalizeDeferred = null
        activeTempFile?.delete()
        activeTempFile = null
        activeTargetKey = null
        elapsedMs = 0L
        lastError = message
        state = WalkieVideoCircleState.FAILED
        onFailure(message)
    }

    private fun unbindCameraUseCases() {
        val prev = boundPreview
        val useCases = boundUseCases
        boundPreview = null
        boundUseCases = emptyList()
        surfaceRequest = null
        if (prev != null) {
            runCatching { prev.setSurfaceProvider(null) }
        }
        if (useCases.isNotEmpty()) {
            runCatching { cameraProvider?.unbind(*useCases.toTypedArray()) }
        }
    }

    fun cancel() {
        sessionGeneration.incrementAndGet()
        startJob?.cancel()
        startJob = null
        timerJob?.cancel()
        timerJob = null
        val rec = activeRecording
        activeRecording = null
        runCatching { rec?.stop() }
        unbindCameraUseCases()
        finalizeDeferred?.complete(null)
        finalizeDeferred = null
        activeTempFile?.delete()
        activeTempFile = null
        activeTargetKey = null
        elapsedMs = 0L
        if (
            state == WalkieVideoCircleState.STARTING ||
                state == WalkieVideoCircleState.RECORDING ||
                state == WalkieVideoCircleState.FINALIZING
        ) {
            state = WalkieVideoCircleState.IDLE
        }
    }

    fun finishAndSendToDirect(
        chat: ChatSession,
        peer: UUID,
        repository: AttachmentRepository,
        workScope: CoroutineScope = scope,
        onSent: (durationMs: Long) -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        finishAndSend(
            repository = repository,
            workScope = workScope,
            defaultError = "Failed to send video circle",
            sendPrepared = { manifest ->
                chat.sendAttachments(
                    text = WalkieVideoCircleMath.VIDEO_CIRCLE_PLACEHOLDER,
                    peer = peer,
                    attachments = listOf(manifest),
                )
                chat.requestSynchronize()
                true
            },
            onSent = onSent,
            onError = onError,
        )
    }

    fun finishAndSendToGroup(
        session: GroupsSession,
        group: GroupSnapshot,
        repository: AttachmentRepository,
        workScope: CoroutineScope = scope,
        onSent: (durationMs: Long) -> Unit = {},
        onError: (String) -> Unit = {},
    ) {
        finishAndSend(
            repository = repository,
            workScope = workScope,
            defaultError = "Group video circle could not be queued",
            sendPrepared = { manifest ->
                session.send(
                    group = group,
                    text = WalkieVideoCircleMath.VIDEO_CIRCLE_PLACEHOLDER,
                    attachments = listOf(manifest),
                )
            },
            onSent = onSent,
            onError = onError,
        )
    }

    private fun finishAndSend(
        repository: AttachmentRepository,
        workScope: CoroutineScope,
        defaultError: String,
        sendPrepared: suspend (AttachmentManifest) -> Boolean,
        onSent: (durationMs: Long) -> Unit,
        onError: (String) -> Unit,
    ) {
        val commitGen = activeSessionGen
        val rec = activeRecording
        val file = activeTempFile
        val deferred = finalizeDeferred
        val recordedElapsed = elapsedMs
        if (rec == null || file == null || deferred == null) {
            val missingPerm =
                lastError == WalkieVideoCircleMath.CAMERA_PERMISSION_ERROR ||
                    lastAppContext?.let { !hasCameraPermission(it) } == true
            val msg =
                if (missingPerm) WalkieVideoCircleMath.CAMERA_PERMISSION_ERROR
                else WalkieVideoCircleMath.TOO_SHORT_ERROR
            cancel()
            lastError = msg
            state = WalkieVideoCircleState.FAILED
            onError(msg)
            return
        }
        state = WalkieVideoCircleState.FINALIZING
        timerJob?.cancel()
        timerJob = null
        activeRecording = null
        activeTempFile = null
        finalizeDeferred = null
        runCatching { rec.stop() }
        workScope.launch {
            try {
                val finalized =
                    withTimeoutOrNull(WalkieVideoCircleMath.FINALIZE_TIMEOUT_MS) {
                        deferred.await()
                    }
                if (
                    finalized == null ||
                        !WalkieVideoCircleMath.isAcceptableFinalizeError(finalized.errorCode) ||
                        !file.isFile ||
                        file.length() <= 0L
                ) {
                    val msg = WalkieVideoCircleMath.TOO_SHORT_ERROR
                    if (isCurrentGeneration(commitGen)) {
                        lastError = msg
                        state = WalkieVideoCircleState.FAILED
                    }
                    onError(msg)
                    return@launch
                }
                val durationMs =
                    WalkieVideoCircleMath.clampDurationMs(
                        if (finalized.durationMs > 0L) finalized.durationMs else recordedElapsed
                    )
                if (!WalkieVideoCircleMath.isDurationCommittable(durationMs)) {
                    val msg = WalkieVideoCircleMath.TOO_SHORT_ERROR
                    if (isCurrentGeneration(commitGen)) {
                        lastError = msg
                        state = WalkieVideoCircleState.FAILED
                    }
                    onError(msg)
                    return@launch
                }
                if (isCurrentGeneration(commitGen)) {
                    state = WalkieVideoCircleState.ENCRYPTING
                }
                val manifest =
                    withContext(Dispatchers.IO) {
                        repository.prepareFile(file, AttachmentKind.VIDEO)
                    }
                val sent = sendPrepared(manifest)
                if (sent) {
                    if (isCurrentGeneration(commitGen)) {
                        state = WalkieVideoCircleState.SENT
                        lastError = null
                    }
                    onSent(durationMs)
                } else {
                    if (isCurrentGeneration(commitGen)) {
                        lastError = defaultError
                        state = WalkieVideoCircleState.FAILED
                    }
                    onError(defaultError)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (err: Exception) {
                val msg = err.message ?: defaultError
                if (isCurrentGeneration(commitGen)) {
                    lastError = msg
                    state = WalkieVideoCircleState.FAILED
                }
                onError(msg)
            } finally {
                file.delete()
                if (isCurrentGeneration(commitGen)) {
                    unbindCameraUseCases()
                    activeTargetKey = null
                    elapsedMs = 0L
                }
            }
        }
    }

    internal fun currentGeneration(): Long = sessionGeneration.get()

    internal fun isCurrentGeneration(gen: Long): Boolean = sessionGeneration.get() == gen

    internal fun markGenerationStartedForTest(
        gen: Long,
        targetKey: String = "target-$gen",
        tempFile: File? = null,
    ) {
        sessionGeneration.set(gen)
        activeSessionGen = gen
        state = WalkieVideoCircleState.ENCRYPTING
        activeTargetKey = targetKey
        activeTempFile = tempFile
    }

    internal fun completeGenerationForTest(gen: Long, targetFile: File? = null) {
        try {
            if (isCurrentGeneration(gen)) {
                state = WalkieVideoCircleState.SENT
                lastError = null
            }
        } finally {
            targetFile?.delete()
            if (isCurrentGeneration(gen)) {
                activeTargetKey = null
                activeTempFile = null
                elapsedMs = 0L
            }
        }
    }

    companion object {
        fun cleanupTempFiles(context: Context): Int =
            WalkieVideoCircleMath.cleanupTempFiles(context.cacheDir)
    }
}
