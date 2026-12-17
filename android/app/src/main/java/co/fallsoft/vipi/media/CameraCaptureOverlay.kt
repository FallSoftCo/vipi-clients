package co.fallsoft.vipi.media

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceOrientedMeteringPointFactory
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
import androidx.camera.viewfinder.compose.MutableCoordinateTransformer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.transport.CallAudioArbitration
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay

private const val MAX_VIDEO_SECONDS = 175L

/**
 * Full-screen WhatsApp/Signal-style in-app camera view backed by CameraX Compose.
 *
 * Ownership: owns transient CameraX lifecycle binding, flash/lens/mode switching, and temporary
 * capture files until handed off to the staged encrypted AttachmentRepository preview.
 */
@SuppressLint("MissingPermission")
@Composable
internal fun CameraCaptureOverlay(
    account: UUID,
    onCaptured: (Uri, AttachmentKind, File) -> Unit,
    onOpenGallery: () -> Unit,
    onError: (Exception) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }
    val cameraPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            hasCameraPermission = granted
            permissionRequested = true
            if (!granted) {
                val activity = context.findActivity()
                permanentlyDenied =
                    activity != null &&
                        !ActivityCompat.shouldShowRequestPermissionRationale(
                            activity,
                            Manifest.permission.CAMERA,
                        )
            }
        }
    val audioPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !permissionRequested) {
            permissionRequested = true
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var mode by remember { mutableStateOf(CameraCaptureMode.PHOTO) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var hasMultipleCameras by remember { mutableStateOf(false) }
    var flashMode by remember { mutableIntStateOf(ImageCapture.FLASH_MODE_AUTO) }
    var cameraAvailable by remember { mutableStateOf(true) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var recordingFile by remember { mutableStateOf<File?>(null) }
    var recordingSeconds by remember { mutableLongStateOf(0L) }
    var capturingPhoto by remember { mutableStateOf(false) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var focusIndicator by remember { mutableStateOf<Offset?>(null) }
    val coordinateTransformer = remember { MutableCoordinateTransformer() }

    val isRecording = activeRecording != null
    val hasFlash = boundCamera?.cameraInfo?.hasFlashUnit() == true && !useFrontCamera

    val voiceCallActive by CallAudioArbitration.voiceCallActive.collectAsState()
    LaunchedEffect(voiceCallActive) {
        if (voiceCallActive) {
            suspendRunCatching { activeRecording?.stop() }
            activeRecording = null
            suspendRunCatching { cameraProvider?.unbindAll() }
            onDismiss()
        }
    }

    LaunchedEffect(focusIndicator) {
        if (focusIndicator != null) {
            delay(850)
            focusIndicator = null
        }
    }

    LaunchedEffect(isRecording) {
        if (!isRecording) {
            recordingSeconds = 0L
            return@LaunchedEffect
        }
        val startedAt = System.currentTimeMillis()
        while (activeRecording != null) {
            val elapsed = (System.currentTimeMillis() - startedAt) / 1000L
            recordingSeconds = elapsed
            if (elapsed >= MAX_VIDEO_SECONDS) {
                activeRecording?.stop()
                break
            }
            delay(250)
        }
    }

    LaunchedEffect(hasCameraPermission, useFrontCamera, mode) {
        if (!hasCameraPermission) return@LaunchedEffect
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            cameraProvider = provider
            val hasBack =
                try {
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                } catch (_: Exception) {
                    false
                }
            val hasFront =
                try {
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                } catch (_: Exception) {
                    false
                }
            hasMultipleCameras = hasBack && hasFront
            val selector =
                when {
                    useFrontCamera && hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                    !useFrontCamera && hasBack -> CameraSelector.DEFAULT_BACK_CAMERA
                    hasBack -> CameraSelector.DEFAULT_BACK_CAMERA
                    hasFront -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> {
                        cameraAvailable = false
                        return@LaunchedEffect
                    }
                }
            val preview =
                Preview.Builder().build().apply {
                    setSurfaceProvider { request -> surfaceRequest = request }
                }
            provider.unbindAll()
            zoomRatio = 1f
            if (mode == CameraCaptureMode.PHOTO) {
                val capture =
                    ImageCapture.Builder()
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                        .setFlashMode(flashMode)
                        .build()
                imageCapture = capture
                videoCapture = null
                boundCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            } else {
                val recorder =
                    Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.from(
                                Quality.HD,
                                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD),
                            )
                        )
                        .build()
                val capture = VideoCapture.withOutput(recorder)
                videoCapture = capture
                imageCapture = null
                boundCamera = provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
            }
            cameraAvailable = true
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) {
            cameraAvailable = false
        }
    }

    LaunchedEffect(flashMode, imageCapture, boundCamera, mode, isRecording) {
        imageCapture?.flashMode = flashMode
        if (mode == CameraCaptureMode.VIDEO) {
            boundCamera
                ?.cameraControl
                ?.enableTorch(hasFlash && flashMode == ImageCapture.FLASH_MODE_ON && isRecording)
        } else {
            boundCamera?.cameraControl?.enableTorch(false)
        }
    }

    var disposedForDismiss by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            val changingConfig = context.findActivityOrNull()?.isChangingConfigurations == true
            val clearFile =
                disposeCameraOverlayRecording(
                    changingConfig = changingConfig,
                    activeRecording = activeRecording,
                    recordingFile = recordingFile,
                    onMarkDismissed = { disposedForDismiss = true },
                    onClearActive = { activeRecording = null },
                )
            if (clearFile) recordingFile = null
            runCatching { cameraProvider?.unbindAll() }
        }
    }

    fun takePhoto() {
        val capture = imageCapture ?: return
        if (capturingPhoto) return
        capturingPhoto = true
        val file =
            try {
                captureFile(context, account, ".jpg")
            } catch (_: Exception) {
                capturingPhoto = false
                onError(MediaActionFailure(R.string.media_camera_error))
                return
            }
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(
            options,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    capturingPhoto = false
                    onCaptured(Uri.fromFile(file), AttachmentKind.PHOTO, file)
                }

                override fun onError(exception: ImageCaptureException) {
                    capturingPhoto = false
                    file.delete()
                    onError(MediaActionFailure(R.string.media_camera_error))
                }
            },
        )
    }

    fun toggleVideoRecording() {
        val existing = activeRecording
        if (existing != null) {
            existing.stop()
            return
        }
        val capture = videoCapture ?: return
        val file =
            try {
                captureFile(context, account, ".mp4")
            } catch (_: Exception) {
                onError(MediaActionFailure(R.string.media_camera_error))
                return
            }
        recordingFile = file
        val outputOptions = FileOutputOptions.Builder(file).build()
        var pending = capture.output.prepareRecording(context, outputOptions)
        val hasAudio =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (hasAudio) pending = pending.withAudioEnabled()
        activeRecording =
            pending.start(ContextCompat.getMainExecutor(context)) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    activeRecording = null
                    boundCamera?.cameraControl?.enableTorch(false)
                    val finalized = recordingFile
                    recordingFile = null
                    handleVideoFinalizeEvent(
                        event = event,
                        finalized = finalized,
                        disposedForDismiss = disposedForDismiss,
                        onCaptured = onCaptured,
                        onError = onError,
                    )
                }
            }
    }

    Dialog(
        onDismissRequest = { if (!isRecording && !capturingPhoto) onDismiss() },
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = !isRecording && !capturingPhoto,
                dismissOnClickOutside = false,
            ),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black).testTag("camera-capture-overlay")) {
            if (hasCameraPermission && cameraAvailable) {
                Box(
                    Modifier.fillMaxSize()
                        .pointerInput(boundCamera) {
                            detectTransformGestures { _, _, zoomChange, _ ->
                                val cam = boundCamera ?: return@detectTransformGestures
                                val state =
                                    cam.cameraInfo.zoomState.value ?: return@detectTransformGestures
                                val next =
                                    (zoomRatio * zoomChange).coerceIn(
                                        state.minZoomRatio,
                                        state.maxZoomRatio,
                                    )
                                zoomRatio = next
                                cam.cameraControl.setZoomRatio(next)
                            }
                        }
                        .pointerInput(boundCamera, surfaceRequest, coordinateTransformer) {
                            detectTapGestures { offset ->
                                val cam = boundCamera ?: return@detectTapGestures
                                val resolution =
                                    surfaceRequest?.resolution ?: return@detectTapGestures
                                val transformed = with(coordinateTransformer) { offset.transform() }
                                focusIndicator = offset
                                val factory =
                                    SurfaceOrientedMeteringPointFactory(
                                        resolution.width.toFloat(),
                                        resolution.height.toFloat(),
                                    )
                                val point = factory.createPoint(transformed.x, transformed.y)
                                val action =
                                    FocusMeteringAction.Builder(point, FocusMeteringAction.FLAG_AF)
                                        .setAutoCancelDuration(3, TimeUnit.SECONDS)
                                        .build()
                                cam.cameraControl.startFocusAndMetering(action)
                            }
                        }
                ) {
                    surfaceRequest?.let { req ->
                        CameraXViewfinder(
                            surfaceRequest = req,
                            coordinateTransformer = coordinateTransformer,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    focusIndicator?.let { pt ->
                        val ringPx = with(density) { 64.dp.roundToPx() }
                        Canvas(
                            Modifier.offset {
                                    IntOffset(
                                        pt.x.toInt() - ringPx / 2,
                                        pt.y.toInt() - ringPx / 2,
                                    )
                                }
                                .size(64.dp)
                        ) {
                            drawCircle(
                                color = Color(0xFFFFD54F),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }
                }
            } else {
                CameraUnavailableBody(
                    hasPermission = hasCameraPermission,
                    permanentlyDenied = permanentlyDenied,
                    onRequestPermission = {
                        if (permanentlyDenied) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    )
                                )
                            }
                        } else {
                            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    onOpenGallery = onOpenGallery,
                )
            }

            CameraTopBar(
                isRecording = isRecording,
                recordingSeconds = recordingSeconds,
                zoomRatio = zoomRatio,
                showFlash = hasCameraPermission && cameraAvailable && hasFlash,
                flashMode = flashMode,
                onCycleFlash = {
                    flashMode =
                        when (flashMode) {
                            ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                            ImageCapture.FLASH_MODE_ON -> ImageCapture.FLASH_MODE_OFF
                            else -> ImageCapture.FLASH_MODE_AUTO
                        }
                },
                onClose = {
                    if (isRecording) activeRecording?.stop()
                    onDismiss()
                },
                modifier = Modifier.align(Alignment.TopCenter),
            )

            if (hasCameraPermission && cameraAvailable) {
                CameraBottomControls(
                    mode = mode,
                    isRecording = isRecording,
                    capturingPhoto = capturingPhoto,
                    hasMultipleCameras = hasMultipleCameras,
                    onOpenGallery = onOpenGallery,
                    onShutter = {
                        if (mode == CameraCaptureMode.PHOTO) takePhoto() else toggleVideoRecording()
                    },
                    onFlipCamera = { useFrontCamera = !useFrontCamera },
                    onSelectMode = { nextMode ->
                        if (mode != nextMode) {
                            mode = nextMode
                            if (nextMode == CameraCaptureMode.VIDEO) {
                                requestAudioPermissionIfMissing(context, audioPermissionLauncher)
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

private fun requestAudioPermissionIfMissing(
    context: Context,
    launcher: androidx.activity.result.ActivityResultLauncher<String>,
) {
    val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    if (!granted) launcher.launch(Manifest.permission.RECORD_AUDIO)
}

private fun disposeCameraOverlayRecording(
    changingConfig: Boolean,
    activeRecording: Recording?,
    recordingFile: File?,
    onMarkDismissed: () -> Unit,
    onClearActive: () -> Unit,
): Boolean {
    if (activeRecording != null) {
        if (changingConfig) {
            // Gracefully finalize the active recording on configuration change so the
            // recorded MP4 is preserved and staged via VipiModel-hosted MediaComposerHost.
            activeRecording.stop()
            return false
        }
        onMarkDismissed()
        activeRecording.stop()
        onClearActive()
        recordingFile?.delete()
        return true
    }
    if (!changingConfig) {
        recordingFile?.delete()
        return true
    }
    return false
}

private fun handleVideoFinalizeEvent(
    event: VideoRecordEvent.Finalize,
    finalized: File?,
    disposedForDismiss: Boolean,
    onCaptured: (Uri, AttachmentKind, File) -> Unit,
    onError: (Exception) -> Unit,
) {
    val recoverableRotationStop =
        !disposedForDismiss &&
            event.error == VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE &&
            finalized != null &&
            finalized.length() > 0L
    if (
        disposedForDismiss ||
            (event.hasError() && !recoverableRotationStop) ||
            finalized == null ||
            finalized.length() == 0L
    ) {
        finalized?.delete()
        if (
            !disposedForDismiss &&
                event.error != VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE &&
                event.error != VideoRecordEvent.Finalize.ERROR_NO_VALID_DATA
        ) {
            onError(MediaActionFailure(R.string.media_camera_error))
        }
    } else {
        onCaptured(Uri.fromFile(finalized), AttachmentKind.VIDEO, finalized)
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
