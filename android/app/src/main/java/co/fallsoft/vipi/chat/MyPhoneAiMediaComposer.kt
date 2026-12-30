package co.fallsoft.vipi.chat

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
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
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.CameraCaptureOverlay
import co.fallsoft.vipi.media.MicCapture
import co.fallsoft.vipi.media.VideoCirclePlaybackMath
import co.fallsoft.vipi.media.VoiceLevels
import co.fallsoft.vipi.media.VoiceWaveformBuffer
import co.fallsoft.vipi.media.stopInlineVoicePlayback
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.walkieflow.VideoCircleCameraLens
import co.fallsoft.vipi.walkieflow.VideoCircleCameraPolicy
import co.fallsoft.vipi.walkieflow.WalkieFlowPolicy
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dispatches picked/captured photos, voice notes, and videos/video circles to `MyPhoneAiStore`. */
internal class MyPhoneAiComposerMediaActions(
    val onSendPhotoBytes: (bytes: ByteArray, mimeType: String) -> Unit,
    val onSendVoiceFile: (file: File, durationMs: Long) -> Unit,
    val onSendVideoFile: (file: File, isVideoCircle: Boolean, durationHintMs: Long?) -> Unit,
    val onReportError: (String) -> Unit,
)

@Composable
internal fun MyPhoneAiLeadingMediaControls(
    enabled: Boolean,
    actions: MyPhoneAiComposerMediaActions,
    onOpenVideoCircle: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showAttachMenu by remember { mutableStateOf(false) }
    var showCamera by remember { mutableStateOf(false) }

    val handlePickedUri: (Uri, Boolean) -> Unit = { uri, expectVideo ->
        scope.launch {
            val mime = context.contentResolver.getType(uri)
            val isVideo = expectVideo || (mime?.startsWith("video/") == true)
            if (isVideo) {
                val staged = withContext(Dispatchers.IO) { copyUriToTempFile(context, uri, "mp4") }
                if (staged != null) actions.onSendVideoFile(staged, false, null)
                else actions.onReportError("That video couldn't be opened on this phone.")
            } else {
                val bytes =
                    withContext(Dispatchers.IO) {
                        try {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        } catch (_: Throwable) {
                            null
                        }
                    }
                if (bytes != null && bytes.isNotEmpty()) {
                    actions.onSendPhotoBytes(bytes, mime ?: "image/jpeg")
                } else {
                    actions.onReportError("That photo couldn't be opened on this phone.")
                }
            }
        }
    }

    val photoPicker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) handlePickedUri(uri, false)
        }
    val videoPicker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) handlePickedUri(uri, true)
        }
    val mixedPicker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) handlePickedUri(uri, false)
        }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            IconButton(
                enabled = enabled,
                onClick = { showAttachMenu = true },
                modifier = Modifier.size(40.dp).testTag("my-phone-attach-button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Attach media")
            }
            DropdownMenu(
                expanded = showAttachMenu,
                onDismissRequest = { showAttachMenu = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Photo") },
                    leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                    modifier = Modifier.testTag("my-phone-pick-photo"),
                    onClick = {
                        showAttachMenu = false
                        photoPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly))
                    },
                )
                DropdownMenuItem(
                    text = { Text("Video") },
                    leadingIcon = { Icon(Icons.Outlined.Videocam, contentDescription = null) },
                    modifier = Modifier.testTag("my-phone-pick-video"),
                    onClick = {
                        showAttachMenu = false
                        videoPicker.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly))
                    },
                )
                DropdownMenuItem(
                    text = { Text("Video circle") },
                    leadingIcon = { Icon(Icons.Outlined.PhotoCamera, contentDescription = null) },
                    modifier = Modifier.testTag("my-phone-record-circle"),
                    onClick = {
                        showAttachMenu = false
                        onOpenVideoCircle()
                    },
                )
            }
        }
        IconButton(
            enabled = enabled,
            onClick = { showCamera = true },
            modifier = Modifier.size(40.dp).testTag("my-phone-camera-button"),
        ) {
            Icon(
                Icons.Outlined.PhotoCamera,
                contentDescription = stringResource(R.string.media_attach),
            )
        }
    }

    if (showCamera) {
        CameraCaptureOverlay(
            account = MY_PHONE_PEER_UUID,
            onCaptured = { _, kind, file ->
                showCamera = false
                if (kind == AttachmentKind.VIDEO) {
                    actions.onSendVideoFile(file, false, null)
                } else {
                    scope.launch {
                        val bytes =
                            withContext(Dispatchers.IO) {
                                try {
                                    file.readBytes()
                                } catch (_: Throwable) {
                                    null
                                } finally {
                                    file.delete()
                                }
                            }
                        if (bytes != null && bytes.isNotEmpty()) {
                            actions.onSendPhotoBytes(bytes, "image/jpeg")
                        } else {
                            actions.onReportError("That photo couldn't be captured.")
                        }
                    }
                }
            },
            onOpenGallery = {
                showCamera = false
                mixedPicker.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo))
            },
            onError = {
                showCamera = false
                actions.onReportError("Camera unavailable on this phone.")
            },
            onDismiss = { showCamera = false },
        )
    }
}

@Composable
internal fun MyPhoneAiTrailingActionButton(
    draftNotBlank: Boolean,
    enabled: Boolean,
    isGenerating: Boolean,
    isPreparingMedia: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    onStartVoice: () -> Unit,
) {
    val stateKey =
        when {
            isGenerating -> "stop"
            isPreparingMedia -> "busy"
            draftNotBlank -> "send"
            else -> "mic"
        }
    AnimatedContent(targetState = stateKey, label = "my-phone-trailing-morph") { key ->
        when (key) {
            "stop" ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier =
                        Modifier.size(48.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onStop)
                            .testTag("my-phone-stop-button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Stop reply")
                    }
                }
            "busy" ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    modifier = Modifier.size(48.dp).testTag("my-phone-preparing-indicator"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                }
            "send" ->
                Surface(
                    shape = CircleShape,
                    color =
                        if (enabled) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    contentColor =
                        if (enabled) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    modifier =
                        Modifier.size(48.dp)
                            .clip(CircleShape)
                            .clickable(enabled = enabled, role = Role.Button, onClick = onSend)
                            .testTag("my-phone-send-button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.send_message),
                        )
                    }
                }
            else ->
                Surface(
                    shape = CircleShape,
                    color =
                        if (enabled) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                    contentColor =
                        if (enabled) MaterialTheme.colorScheme.onSecondaryContainer
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                    modifier =
                        Modifier.size(48.dp)
                            .clip(CircleShape)
                            .clickable(
                                enabled = enabled,
                                role = Role.Button,
                                onClick = onStartVoice,
                            )
                            .testTag("my-phone-mic-button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Outlined.Mic,
                            contentDescription = stringResource(R.string.media_record),
                        )
                    }
                }
        }
    }
}

@Composable
internal fun MyPhoneAiVoiceRecordingStrip(
    onFinished: (File, Long) -> Unit,
    onCancel: () -> Unit,
    onSwitchToVideoCircle: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mic = remember(context) { MicCapture(context, MY_PHONE_PEER_UUID) }
    val waveform = remember { VoiceWaveformBuffer() }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var started by remember { mutableStateOf(false) }

    val beginRecording: () -> Unit = {
        started =
            startMicCaptureSafe(
                mic = mic,
                onLimit = {
                    val dur = SystemClock.elapsedRealtime() - mic.startedAt
                    mic.finish(dur >= 350L)?.let { onFinished(it, dur) } ?: onCancel()
                },
                onFailure = {
                    onError(context.getString(R.string.media_recorder_error))
                    onCancel()
                },
            )
        if (!started) {
            onError(context.getString(R.string.media_recorder_error))
            onCancel()
        }
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                onError(context.getString(R.string.media_permission))
                onCancel()
            } else {
                beginRecording()
            }
        }

    LaunchedEffect(Unit) {
        val hasMic =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (hasMic) beginRecording()
        else permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    LaunchedEffect(started) {
        if (!started) return@LaunchedEffect
        var tick = 0
        while (isActive) {
            elapsedMs = (SystemClock.elapsedRealtime() - mic.startedAt).coerceAtLeast(0L)
            val amp = mic.amplitude()
            if (tick % 3 == 0) waveform.pushSample(amp, true) else waveform.refineLatest(amp)
            waveform.stepSmoothing(true)
            tick++
            delay(32L)
        }
    }

    DisposableEffect(lifecycle, mic) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                mic.finish(false)
                onCancel()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mic.finish(false)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().testTag("my-phone-voice-recording-strip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        IconButton(
            onClick = {
                mic.finish(false)
                onCancel()
            }
        ) {
            Icon(
                Icons.Outlined.DeleteOutline,
                contentDescription = stringResource(R.string.voice_discard),
            )
        }
        Icon(
            Icons.Outlined.Mic,
            contentDescription = stringResource(R.string.media_recording),
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Text(
            DateUtils.formatElapsedTime(elapsedMs / 1_000L),
            style = MaterialTheme.typography.labelLarge,
        )
        VoiceLevels(waveform.displayed, Modifier.weight(1f))
        IconButton(
            onClick = {
                mic.finish(false)
                onSwitchToVideoCircle()
            },
            modifier = Modifier.testTag("my-phone-video-circle-toggle"),
        ) {
            Icon(Icons.Outlined.Videocam, contentDescription = "Switch to video circle")
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier =
                Modifier.size(48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = started, role = Role.Button) {
                        val dur = (SystemClock.elapsedRealtime() - mic.startedAt).coerceAtLeast(0L)
                        val file = mic.finish(dur >= 350L)
                        if (file != null) onFinished(file, dur)
                        else {
                            onError("Hold a little longer to send a voice note.")
                            onCancel()
                        }
                    }
                    .testTag("my-phone-voice-send"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Rounded.Send,
                    contentDescription = stringResource(R.string.voice_send_recording),
                )
            }
        }
    }
}

private fun startMicCaptureSafe(
    mic: MicCapture,
    onLimit: () -> Unit,
    onFailure: () -> Unit,
): Boolean =
    try {
        stopInlineVoicePlayback()
        mic.start(onLimit = onLimit, onFailure = onFailure)
        true
    } catch (_: Throwable) {
        false
    }

@SuppressLint("MissingPermission")
@Composable
internal fun MyPhoneAiVideoCircleRecorder(
    onCaptured: (File, Long) -> Unit,
    onCancel: () -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = vipiPalette()
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var activeFile by remember { mutableStateOf<File?>(null) }
    var providerRef by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var committing by remember { mutableStateOf(false) }

    val permissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasCamera = granted
            if (!granted) {
                onError(WalkieVideoCircleMath.CAMERA_PERMISSION_ERROR)
                onCancel()
            }
        }

    LaunchedEffect(Unit) {
        if (!hasCamera) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    LaunchedEffect(hasCamera, lifecycleOwner) {
        if (!hasCamera) return@LaunchedEffect
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            providerRef = provider
            val frontOk = runCatching {
                provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
            }
                .getOrDefault(false)
            val backOk = runCatching {
                provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
            }
                .getOrDefault(false)
            val selector =
                when (VideoCircleCameraPolicy.selectLens(frontOk, backOk)) {
                    VideoCircleCameraLens.FRONT -> CameraSelector.DEFAULT_FRONT_CAMERA
                    VideoCircleCameraLens.BACK -> CameraSelector.DEFAULT_BACK_CAMERA
                    VideoCircleCameraLens.NONE -> {
                        onError(WalkieVideoCircleMath.NO_CAMERA_ERROR)
                        onCancel()
                        return@LaunchedEffect
                    }
                }
            val preview =
                Preview.Builder().build().apply { setSurfaceProvider { surfaceRequest = it } }
            val recorder =
                Recorder.Builder()
                    .setQualitySelector(
                        QualitySelector.from(
                            Quality.SD,
                            FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                        )
                    )
                    .build()
            val capture = VideoCapture.withOutput(recorder)
            provider.unbindAll()
            provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            val file = WalkieVideoCircleMath.newTempFile(context.cacheDir)
            activeFile = file
            val outputOptions =
                FileOutputOptions.Builder(file)
                    .setDurationLimitMillis(WalkieFlowPolicy.VIDEO_CIRCLE_MAX_DURATION_MS)
                    .build()
            var pending = recorder.prepareRecording(context, outputOptions)
            if (
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            ) {
                pending = pending.withAudioEnabled()
            }
            val startMono = SystemClock.elapsedRealtime()
            activeRecording =
                pending.start(ContextCompat.getMainExecutor(context)) { event ->
                    if (event is VideoRecordEvent.Finalize) {
                        val recorded =
                            (event.recordingStats.recordedDurationNanos / 1_000_000L).takeIf {
                                it > 0L
                            } ?: (SystemClock.elapsedRealtime() - startMono)
                        if (
                            committing &&
                                WalkieVideoCircleMath.isAcceptableFinalizeError(event.error) &&
                                file.isFile &&
                                file.length() > 0L
                        ) {
                            onCaptured(file, recorded.coerceAtLeast(0L))
                        } else {
                            file.delete()
                            if (committing) {
                                onError(WalkieVideoCircleMath.TOO_SHORT_ERROR)
                                onCancel()
                            }
                        }
                    }
                }
            while (isActive && !committing) {
                elapsedMs =
                    (SystemClock.elapsedRealtime() - startMono).coerceIn(
                        0L,
                        WalkieFlowPolicy.VIDEO_CIRCLE_MAX_DURATION_MS,
                    )
                delay(50L)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            activeFile?.delete()
            onError("Unable to start video circle camera.")
            onCancel()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                committing = false
                runCatching { activeRecording?.stop() }
                runCatching { providerRef?.unbindAll() }
                onCancel()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (!committing) {
                runCatching { activeRecording?.stop() }
                activeFile?.delete()
            }
            runCatching { providerRef?.unbindAll() }
        }
    }

    val progress =
        VideoCirclePlaybackMath.progressFraction(
            elapsedMs,
            WalkieFlowPolicy.VIDEO_CIRCLE_MAX_DURATION_MS,
        )
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(vertical = 4.dp)
                .testTag("my-phone-video-circle-recorder"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = {
                committing = false
                runCatching { activeRecording?.stop() }
                activeFile?.delete()
                onCancel()
            }
        ) {
            Icon(Icons.Outlined.Close, contentDescription = "Cancel video circle")
        }
        VideoCirclePreviewRing(
            surfaceRequest,
            progress,
            elapsedMs,
            palette.surface,
            palette.ink,
            palette.action,
        )
        Box(modifier = Modifier.weight(1f))
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier =
                Modifier.size(48.dp)
                    .clip(CircleShape)
                    .clickable(enabled = activeRecording != null, role = Role.Button) {
                        committing = true
                        runCatching { activeRecording?.stop() }
                    }
                    .testTag("my-phone-video-circle-send"),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send video circle")
            }
        }
    }
}

@Composable
private fun VideoCirclePreviewRing(
    surfaceRequest: SurfaceRequest?,
    progress: Float,
    elapsedMs: Long,
    surfaceColor: Color,
    inkColor: Color,
    actionColor: Color,
) {
    Box(modifier = Modifier.size(116.dp), contentAlignment = Alignment.Center) {
        if (surfaceRequest != null) {
            CameraXViewfinder(
                surfaceRequest = surfaceRequest,
                modifier = Modifier.fillMaxSize().padding(5.dp).clip(CircleShape),
            )
        } else {
            Box(Modifier.fillMaxSize().padding(5.dp).clip(CircleShape).background(surfaceColor))
        }
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = 3.5.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = inkColor.copy(alpha = 0.25f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(strokePx, cap = StrokeCap.Round),
            )
            drawArc(
                color = actionColor,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(strokePx, cap = StrokeCap.Round),
            )
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color.Black.copy(alpha = 0.6f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
        ) {
            Text(
                VideoCirclePlaybackMath.formatDurationLabel(elapsedMs, 0L, true),
                color = Color.White,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
            )
        }
    }
}

private fun copyUriToTempFile(context: Context, uri: Uri, ext: String): File? {
    val dir = File(context.cacheDir, "my_phone_pick").apply { mkdirs() }
    val out = File(dir, "pick_${UUID.randomUUID()}.$ext")
    return try {
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        stream.use { input ->
            FileOutputStream(out).use { output ->
                input.copyTo(output)
                output.fd.sync()
            }
        }
        out.takeIf { it.isFile && it.length() > 0L }
            ?: run {
                out.delete()
                null
            }
    } catch (_: Throwable) {
        out.delete()
        null
    }
}
