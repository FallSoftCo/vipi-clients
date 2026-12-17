package co.fallsoft.vipi.media

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal tailrec fun Context.findActivityOrNull(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivityOrNull()
        else -> null
    }

internal inline fun <R> suspendRunCatching(block: () -> R): Result<R> =
    try {
        Result.success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (e: Throwable) {
        Result.failure(e)
    }

/**
 * ViewModel-hosted staging owner for [MediaComposer] so staged photos/videos and active staging
 * coroutines survive configuration changes (screen rotation, dark mode, font scale) without being
 * discarded on Composable disposal.
 */
internal class MediaComposerHost(val scope: CoroutineScope) {
    private var ownerKey: Pair<UUID, String>? = null
    internal var staging: AttachmentRepository? = null
    var cameraOpen by mutableStateOf(false)
    var chosen by mutableStateOf<AttachmentManifest?>(null)
    var busy by mutableStateOf(false)

    internal fun bind(repository: AttachmentRepository, recipient: String): AttachmentRepository {
        val key = repository.account to recipient
        val current = staging
        if (ownerKey == key && current != null) return current
        discardAndClose()
        ownerKey = key
        return repository.newPreview().also { staging = it }
    }

    internal fun discard() {
        val currentStaging = staging
        chosen?.let { item -> currentStaging?.discard(item) }
        chosen = null
    }

    internal fun discardAndClose() {
        discard()
        staging?.closePreview()
        staging = null
        ownerKey = null
        cameraOpen = false
        busy = false
    }
}

internal val LocalMediaComposerHost = staticCompositionLocalOf<MediaComposerHost?> { null }

/**
 * Pure aspect-ratio calculation for inline chat photo bubbles (clamped to WhatsApp/Signal portrait
 * and landscape bounds so tall screenshots or panoramas stay well proportioned in chat).
 */
internal fun chatPhotoAspectRatio(width: Int?, height: Int?): Float {
    if (width == null || height == null || width <= 0 || height <= 0) return 4f / 3f
    return (width.toFloat() / height.toFloat()).coerceIn(0.62f, 1.65f)
}

@Composable
internal fun MediaComposer(
    repository: AttachmentRepository,
    recipient: String,
    caption: String,
    enabled: Boolean,
    checkPeer: suspend () -> Unit,
    send: suspend (AttachmentManifest, String, () -> Unit) -> Unit,
    onError: (Exception) -> Unit,
    captionInput: MediaCaptionInput? = null,
) {
    val context = LocalContext.current
    val fallbackScope = rememberCoroutineScope()
    val host = LocalMediaComposerHost.current
    val effectiveScope = host?.scope ?: fallbackScope
    var localCameraOpen by remember { mutableStateOf(false) }
    var localChosen by remember { mutableStateOf<AttachmentManifest?>(null) }
    var localBusy by remember { mutableStateOf(false) }
    val sendLatest by rememberUpdatedState(send)
    val checkPeerLatest by rememberUpdatedState(checkPeer)
    val errorLatest by rememberUpdatedState(onError)
    val staging =
        remember(host, repository, recipient) {
            host?.bind(repository, recipient) ?: repository.newPreview()
        }

    fun getCameraOpen(): Boolean = host?.cameraOpen ?: localCameraOpen
    fun setCameraOpen(value: Boolean) {
        if (host != null) host.cameraOpen = value else localCameraOpen = value
    }

    fun getChosen(): AttachmentManifest? = host?.chosen ?: localChosen
    fun setChosen(value: AttachmentManifest?) {
        if (host != null) host.chosen = value else localChosen = value
    }

    fun getBusy(): Boolean = host?.busy ?: localBusy
    fun setBusy(value: Boolean) {
        if (host != null) host.busy = value else localBusy = value
    }

    fun discard() {
        if (host != null) {
            host.discard()
        } else {
            localChosen?.let(staging::discard)
            localChosen = null
        }
    }

    fun stageMedia(uri: Uri, kind: AttachmentKind, owned: File? = null) {
        if (getBusy() || getChosen() != null) {
            owned?.delete()
            return
        }
        setBusy(true)
        effectiveScope.launch {
            try {
                checkPeerLatest()
                setChosen(staging.prepare(uri, kind))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                errorLatest(
                    if (failure is IllegalArgumentException && failure !is PhotoTooLarge)
                        MediaActionFailure(R.string.media_invalid)
                    else failure
                )
            } finally {
                owned?.delete()
                setBusy(false)
            }
        }
    }

    DisposableEffect(host, staging) {
        onDispose {
            val changingConfig = context.findActivityOrNull()?.isChangingConfigurations == true
            if (!changingConfig) {
                if (host != null) {
                    host.discardAndClose()
                } else {
                    discard()
                    staging.closePreview()
                }
            }
        }
    }

    val picker =
        rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
            if (uri != null) {
                val kind =
                    if (context.contentResolver.getType(uri)?.startsWith("video/") == true)
                        AttachmentKind.VIDEO
                    else AttachmentKind.PHOTO
                stageMedia(uri, kind)
            }
        }

    val busy = getBusy()
    val chosen = getChosen()
    val cameraOpen = getCameraOpen()
    val available = enabled && !busy && chosen == null
    IconButton(
        enabled = available,
        onClick = { setCameraOpen(true) },
        modifier = Modifier.testTag("chat-camera-button"),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        else Icon(Icons.Outlined.PhotoCamera, stringResource(R.string.media_attach))
    }

    if (cameraOpen && chosen == null) {
        CameraCaptureOverlay(
            account = repository.account,
            onCaptured = { uri, kind, file ->
                setCameraOpen(false)
                stageMedia(uri, kind, file)
            },
            onOpenGallery = {
                setCameraOpen(false)
                try {
                    picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageAndVideo))
                } catch (failure: Exception) {
                    errorLatest(failure)
                }
            },
            onError = { failure ->
                setCameraOpen(false)
                errorLatest(failure)
            },
            onDismiss = { setCameraOpen(false) },
        )
    }

    chosen?.let { item ->
        MediaSendPreviewOverlay(
            staging = staging,
            item = item,
            recipient = recipient,
            initialCaption = caption,
            enabled = enabled,
            busy = busy,
            onDiscard = ::discard,
            captionInput = captionInput,
            onSend = { editedCaption ->
                if (getBusy() || getChosen() !== item) return@MediaSendPreviewOverlay
                setBusy(true)
                effectiveScope.launch {
                    try {
                        checkPeerLatest()
                        repository.adopt(staging, item) { committed ->
                            sendLatest(item, editedCaption) {
                                committed()
                                discard()
                            }
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (failure: Exception) {
                        errorLatest(failure)
                    } finally {
                        setBusy(false)
                    }
                }
            },
        )
    }
}

internal class MediaActionFailure(val label: Int) : Exception()

internal fun AttachmentKind.mediaLabel() =
    when (this) {
        AttachmentKind.VIDEO -> R.string.media_video
        AttachmentKind.VOICE -> R.string.media_voice
        else -> R.string.photo_message
    }

@Composable
internal fun ConversationPhoto(
    repository: AttachmentRepository,
    attachment: AttachmentManifest,
    enabled: Boolean,
    senderName: String? = null,
    timestampLabel: String? = null,
    caption: String? = null,
    loadThumbnail: (suspend () -> Bitmap?)? = null,
    motionEnabled: Boolean = defaultMediaMotionEnabled(),
    motionSpecs: MediaMotionSpecs = MediaMotionSpecs(),
    viewerHeaderAction: @Composable () -> Unit = {},
    viewerSecondaryHeaderAction: @Composable () -> Unit = {},
    viewerOverlay: @Composable (Bitmap, PhotoViewportState) -> Unit = { _, _ -> },
    open: suspend () -> Bitmap,
) {
    var refreshRevision by remember(attachment.id) { mutableIntStateOf(0) }
    val currentLoadThumbnail by rememberUpdatedState(loadThumbnail)
    val inlineState by
        produceState<Pair<Boolean, Bitmap?>>(
            initialValue = true to null,
            repository,
            attachment.id,
            enabled,
            refreshRevision,
        ) {
            val local =
                try {
                    repository.localPhotoPreview(attachment, maxDimension = 1024)
                        ?: repository.localPhotoThumbnail(attachment)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
            if (local != null) {
                value = false to local
                return@produceState
            }
            if (!enabled || currentLoadThumbnail == null) {
                value = false to null
                return@produceState
            }
            val remote =
                try {
                    currentLoadThumbnail?.invoke()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    null
                }
            value = false to remote
        }

    var showing by remember(enabled) { mutableStateOf(false) }
    var thumbnailBounds by remember(attachment.id) { mutableStateOf<Rect?>(null) }
    val (loadingPreview, preview) = inlineState
    val ratio =
        chatPhotoAspectRatio(
            attachment.width ?: preview?.width,
            attachment.height ?: preview?.height,
        )
    val photoShape = RoundedCornerShape(16.dp)

    Box(
        Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp)
            .widthIn(min = 228.dp, max = 300.dp)
            .heightIn(min = 156.dp, max = 360.dp)
            .aspectRatio(ratio)
            .clip(photoShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .onGloballyPositioned { coords ->
                if (coords.isAttached) thumbnailBounds = coords.boundsInWindow()
            }
            .clickable(
                enabled = enabled,
                role = Role.Image,
                onClickLabel = stringResource(R.string.photo_open),
            ) {
                showing = true
            }
            .testTag("chat-photo-${attachment.id}"),
        contentAlignment = Alignment.Center,
    ) {
        if (preview != null) {
            Image(
                preview.asImageBitmap(),
                stringResource(R.string.photo_message),
                Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else if (loadingPreview) {
            CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 2.5.dp)
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    Icons.Outlined.Photo,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp),
                )
                Text(
                    stringResource(R.string.photo_open),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    if (!showing || !enabled) return
    FullScreenPhotoViewer(
        placeholder = preview,
        senderName = senderName,
        timestampLabel = timestampLabel,
        caption = caption,
        open = open,
        sourceBounds = thumbnailBounds,
        motionEnabled = motionEnabled,
        motionSpecs = motionSpecs,
        onLoaded = { refreshRevision++ },
        headerAction = viewerHeaderAction,
        headerSecondaryAction = viewerSecondaryHeaderAction,
        viewportOverlay = viewerOverlay,
        onDismiss = { showing = false },
    )
}
