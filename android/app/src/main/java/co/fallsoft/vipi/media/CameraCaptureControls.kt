package co.fallsoft.vipi.media

import android.text.format.DateUtils
import androidx.camera.core.ImageCapture
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cameraswitch
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import java.util.Locale

internal enum class CameraCaptureMode {
    PHOTO,
    VIDEO,
}

@Composable
internal fun CameraTopBar(
    isRecording: Boolean,
    recordingSeconds: Long,
    zoomRatio: Float,
    showFlash: Boolean,
    flashMode: Int,
    onCycleFlash: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.58f), Color.Transparent))
            )
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        IconButton(
            onClick = onClose,
            modifier =
                Modifier.align(Alignment.CenterStart)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.36f)),
        ) {
            Icon(Icons.Outlined.Close, stringResource(R.string.photo_close), tint = Color.White)
        }
        if (isRecording) {
            Surface(
                color = Color(0xFFD93025),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White))
                    Text(
                        DateUtils.formatElapsedTime(recordingSeconds),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else if (zoomRatio > 1.05f || zoomRatio < 0.95f) {
            Surface(
                color = Color.Black.copy(alpha = 0.48f),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.align(Alignment.Center),
            ) {
                Text(
                    String.format(Locale.US, "%.1fx", zoomRatio),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        if (showFlash) {
            val (flashIcon, flashDesc) =
                when (flashMode) {
                    ImageCapture.FLASH_MODE_ON ->
                        Icons.Outlined.FlashOn to R.string.media_camera_flash_on
                    ImageCapture.FLASH_MODE_OFF ->
                        Icons.Outlined.FlashOff to R.string.media_camera_flash_off
                    else -> Icons.Outlined.FlashAuto to R.string.media_camera_flash_auto
                }
            IconButton(
                onClick = onCycleFlash,
                modifier =
                    Modifier.align(Alignment.CenterEnd)
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.36f)),
            ) {
                Icon(flashIcon, stringResource(flashDesc), tint = Color.White)
            }
        }
    }
}

@Composable
internal fun CameraBottomControls(
    mode: CameraCaptureMode,
    isRecording: Boolean,
    capturingPhoto: Boolean,
    hasMultipleCameras: Boolean,
    onOpenGallery: () -> Unit,
    onShutter: () -> Unit,
    onFlipCamera: () -> Unit,
    onSelectMode: (CameraCaptureMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))
            )
            .navigationBarsPadding()
            .padding(top = 20.dp, bottom = 18.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(
                enabled = !isRecording && !capturingPhoto,
                onClick = onOpenGallery,
                modifier =
                    Modifier.size(50.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.16f))
                        .border(
                            1.dp,
                            Color.White.copy(alpha = 0.35f),
                            RoundedCornerShape(14.dp),
                        )
                        .testTag("camera-open-gallery"),
            ) {
                Icon(
                    Icons.Outlined.PhotoLibrary,
                    stringResource(R.string.media_gallery),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp),
                )
            }

            CameraShutterButton(
                mode = mode,
                isRecording = isRecording,
                busy = capturingPhoto,
                onClick = onShutter,
            )

            if (hasMultipleCameras) {
                IconButton(
                    enabled = !isRecording && !capturingPhoto,
                    onClick = onFlipCamera,
                    modifier =
                        Modifier.size(50.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f))
                            .testTag("camera-flip-lens"),
                ) {
                    Icon(
                        Icons.Outlined.Cameraswitch,
                        stringResource(R.string.media_camera_flip),
                        tint = Color.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
            } else {
                Spacer(Modifier.size(50.dp))
            }
        }

        AnimatedVisibility(
            visible = !isRecording,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CameraModePill(
                    label = stringResource(R.string.media_camera_mode_video),
                    selected = mode == CameraCaptureMode.VIDEO,
                    onClick = { onSelectMode(CameraCaptureMode.VIDEO) },
                )
                CameraModePill(
                    label = stringResource(R.string.media_camera_mode_photo),
                    selected = mode == CameraCaptureMode.PHOTO,
                    onClick = { onSelectMode(CameraCaptureMode.PHOTO) },
                )
            }
        }
    }
}

@Composable
private fun CameraShutterButton(
    mode: CameraCaptureMode,
    isRecording: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val label =
        stringResource(
            when {
                mode == CameraCaptureMode.PHOTO -> R.string.media_camera_shutter
                isRecording -> R.string.media_camera_record_stop
                else -> R.string.media_camera_record_start
            }
        )
    Box(
        Modifier.size(76.dp)
            .clip(CircleShape)
            .border(4.dp, Color.White, CircleShape)
            .clickable(
                enabled = !busy,
                role = Role.Button,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .semantics { contentDescription = label }
            .testTag("camera-shutter"),
        contentAlignment = Alignment.Center,
    ) {
        when {
            busy ->
                CircularProgressIndicator(
                    Modifier.size(28.dp),
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                )
            mode == CameraCaptureMode.VIDEO && isRecording ->
                Box(
                    Modifier.size(28.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0xFFEA4335))
                )
            mode == CameraCaptureMode.VIDEO ->
                Box(Modifier.size(58.dp).clip(CircleShape).background(Color(0xFFEA4335)))
            else -> Box(Modifier.size(60.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
private fun CameraModePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            label,
            color = if (selected) Color.White else Color.White.copy(alpha = 0.65f),
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
        )
    }
}

@Composable
internal fun CameraUnavailableBody(
    hasPermission: Boolean,
    permanentlyDenied: Boolean,
    onRequestPermission: () -> Unit,
    onOpenGallery: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.Outlined.PhotoCamera,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier.size(48.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(
                if (hasPermission) R.string.media_camera_error
                else R.string.media_camera_permission_detail
            ),
            color = Color.White.copy(alpha = 0.9f),
            textAlign = TextAlign.Center,
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(22.dp))
        if (!hasPermission) {
            Button(onClick = onRequestPermission) {
                Text(
                    stringResource(
                        if (permanentlyDenied) R.string.media_camera_permission_settings
                        else R.string.media_camera_permission_allow
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        OutlinedButton(onClick = onOpenGallery) {
            Text(stringResource(R.string.media_gallery), color = Color.White)
        }
    }
}
