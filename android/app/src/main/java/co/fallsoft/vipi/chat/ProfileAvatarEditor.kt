package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.media.PickedPhoto
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalAvatarChat = staticCompositionLocalOf<ChatSession?> { null }

private const val MAX_AVATAR_PREVIEW_PX = 256

private fun decodeSampledAvatarPreview(bytes: ByteArray, targetPx: Int): Bitmap? {
    val maxPx = targetPx.coerceIn(1, MAX_AVATAR_PREVIEW_PX)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sampleSize = 1
    while (
        bounds.outWidth / (sampleSize * 2) >= maxPx && bounds.outHeight / (sampleSize * 2) >= maxPx
    ) {
        sampleSize *= 2
    }
    val opts =
        BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

@Composable
internal fun ProfileAvatarEditor(chat: ChatSession, owner: UUID) {
    key(owner) {
        val context = LocalContext.current
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        var preview by remember { mutableStateOf<ByteArray?>(null) }
        var confirmRemoval by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(false) }
        var hasAvatar by remember(chat, owner) { mutableStateOf(false) }
        LaunchedEffect(chat, owner, chat.revision) {
            hasAvatar =
                withContext(chat.ioDispatcher) {
                    suspendRunCatching { chat.avatar(owner)?.jpeg != null }.getOrDefault(false)
                }
        }
        val targetPreviewPx = with(density) { 96.dp.roundToPx() }
        var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(preview, targetPreviewPx) {
            previewBitmap = preview?.let { bytes ->
                withContext(Dispatchers.Default) {
                    decodeSampledAvatarPreview(bytes, targetPreviewPx)
                }
            }
        }
        val picker =
            rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
                if (uri != null)
                    scope.launch {
                        loading = true
                        failed = false
                        try {
                            PickedPhoto.read(context, uri).use { photo ->
                                preview =
                                    withContext(Dispatchers.Default) {
                                        ProfileAvatar.crop(photo.preview)
                                    }
                            }
                        } catch (cancel: CancellationException) {
                            throw cancel
                        } catch (_: Exception) {
                            failed = true
                        } finally {
                            loading = false
                        }
                    }
            }
        TextButton(
            enabled = !loading,
            onClick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
        ) {
            Text(stringResource(if (hasAvatar) R.string.avatar_change else R.string.avatar_choose))
        }
        if (hasAvatar)
            TextButton(onClick = { confirmRemoval = true }) {
                Text(stringResource(R.string.avatar_remove))
            }
        if (failed) Text(stringResource(R.string.avatar_error))
        val bytes = preview
        if (bytes != null || confirmRemoval)
            AlertDialog(
                onDismissRequest = {
                    preview = null
                    confirmRemoval = false
                },
                title = {
                    Text(
                        stringResource(
                            if (confirmRemoval) R.string.avatar_remove else R.string.avatar_preview
                        )
                    )
                },
                text = {
                    Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                        previewBitmap?.let { bitmap ->
                            Image(
                                bitmap.asImageBitmap(),
                                stringResource(R.string.avatar_preview),
                                Modifier.size(96.dp).clip(CircleShape),
                            )
                        }
                        Text(stringResource(R.string.avatar_private))
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            try {
                                chat.setOwnAvatar(bytes)
                            } catch (_: Exception) {
                                failed = true
                            }
                            preview = null
                            confirmRemoval = false
                        }
                    ) {
                        Text(
                            stringResource(
                                if (confirmRemoval) R.string.avatar_remove else R.string.avatar_save
                            )
                        )
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            preview = null
                            confirmRemoval = false
                        }
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                },
            )
    }
}
