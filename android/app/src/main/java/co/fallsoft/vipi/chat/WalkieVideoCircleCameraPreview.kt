package co.fallsoft.vipi.chat

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.walkieflow.ChatRowSwipePhase
import co.fallsoft.vipi.walkieflow.VideoCircleCameraLens
import co.fallsoft.vipi.walkieflow.VideoCircleCameraPermissionState
import co.fallsoft.vipi.walkieflow.VideoCircleCameraPolicy
import kotlinx.coroutines.CancellationException

internal fun resolveAndroidVideoCirclePermission(
    context: Context
): VideoCircleCameraPermissionState {
    val granted =
        try {
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    return if (granted) VideoCircleCameraPermissionState.AUTHORIZED
    else VideoCircleCameraPermissionState.NOT_DETERMINED
}

/**
 * Hardware-safe CameraX live front-camera viewfinder for the Floor `0` `172dp` morphing Video
 * Circle (`<= 15s`).
 *
 * - Never triggers a blocking system permission dialog mid-drag; falls back cleanly to the warm
 *   `Videocam` glyph when `CAMERA` permission is not yet granted or in headless/Robolectric tests.
 * - Immediately unbinds its CameraX [Preview] use case and releases its [SurfaceRequest] on finger
 *   release (`COMMITTED`), left-slide cancel (`CANCELLED`), lifecycle pause/stop, active voice
 *   calls, or composable disposal (`0` camera/surface leaks).
 */
@SuppressLint("MissingPermission")
@Composable
internal fun WalkieVideoCircleCameraPreview(
    swipePhase: ChatRowSwipePhase,
    morphFraction: Float,
    fallbackTint: Color,
    modifier: Modifier = Modifier,
) {
    val isInspection = LocalInspectionMode.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val voiceCallActive by CallAudioArbitration.voiceCallActive.collectAsState()

    var isAppForeground by
        remember(lifecycleOwner) {
            mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        }
    var permissionState by
        remember(context, swipePhase) {
            mutableStateOf(resolveAndroidVideoCirclePermission(context))
        }
    var hasFrontCamera by remember { mutableStateOf(true) }
    var hasBackCamera by remember { mutableStateOf(true) }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundPreview by remember { mutableStateOf<Preview?>(null) }
    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }

    fun unbindPreviewCleanly() {
        val prev = boundPreview
        boundPreview = null
        surfaceRequest = null
        if (prev != null) {
            try {
                prev.setSurfaceProvider(null)
            } catch (_: Exception) {
                surfaceRequest = null
            }
            try {
                cameraProvider?.unbind(prev)
            } catch (_: Exception) {
                surfaceRequest = null
            }
        }
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START,
                Lifecycle.Event.ON_RESUME -> {
                    isAppForeground = true
                    permissionState = resolveAndroidVideoCirclePermission(context)
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP,
                Lifecycle.Event.ON_DESTROY -> {
                    isAppForeground = false
                    unbindPreviewCleanly()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unbindPreviewCleanly()
        }
    }

    val decision =
        VideoCircleCameraPolicy.evaluate(
            swipePhase = swipePhase,
            permission = permissionState,
            isAppForeground = isAppForeground,
            isVoiceCallActive = voiceCallActive,
            isInspectionOrHeadless = isInspection,
            hasFrontCamera = hasFrontCamera,
            hasBackCamera = hasBackCamera,
            hasActiveSurfaceOrSession = surfaceRequest != null,
        )

    LaunchedEffect(
        decision.shouldRunSession,
        decision.selectedLens,
        lifecycleOwner,
    ) {
        if (!decision.shouldRunSession) {
            unbindPreviewCleanly()
            return@LaunchedEffect
        }
        try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            cameraProvider = provider
            val frontOk =
                try {
                    provider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
                } catch (_: Exception) {
                    false
                }
            val backOk =
                try {
                    provider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                } catch (_: Exception) {
                    false
                }
            hasFrontCamera = frontOk
            hasBackCamera = backOk
            val chosenLens =
                VideoCircleCameraPolicy.selectLens(hasFrontCamera = frontOk, hasBackCamera = backOk)
            val selector =
                when (chosenLens) {
                    VideoCircleCameraLens.FRONT -> CameraSelector.DEFAULT_FRONT_CAMERA
                    VideoCircleCameraLens.BACK -> CameraSelector.DEFAULT_BACK_CAMERA
                    VideoCircleCameraLens.NONE -> {
                        unbindPreviewCleanly()
                        return@LaunchedEffect
                    }
                }
            unbindPreviewCleanly()
            val preview =
                Preview.Builder().build().apply {
                    setSurfaceProvider { req -> surfaceRequest = req }
                }
            provider.bindToLifecycle(lifecycleOwner, selector, preview)
            boundPreview = preview
        } catch (cancel: CancellationException) {
            unbindPreviewCleanly()
            throw cancel
        } catch (_: Exception) {
            hasFrontCamera = false
            hasBackCamera = false
            unbindPreviewCleanly()
        }
    }

    val activeReq = surfaceRequest
    if (decision.showLivePreviewLayer && activeReq != null) {
        CameraXViewfinder(
            surfaceRequest = activeReq,
            modifier = modifier.fillMaxSize().testTag("video-circle-live-camerax"),
        )
    } else {
        Icon(
            imageVector = Icons.Outlined.Videocam,
            contentDescription = null,
            tint = fallbackTint,
            modifier =
                Modifier.size((28f * morphFraction).coerceAtLeast(18f).dp)
                    .testTag("video-circle-camera-fallback"),
        )
    }
}
