package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.Surface
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mebot.MyPhoneAiAttachment
import co.fallsoft.vipi.mebot.MyPhoneAiAttachmentKind
import co.fallsoft.vipi.mebot.MyPhoneAiStore
import co.fallsoft.vipi.media.FullScreenPhotoViewer
import co.fallsoft.vipi.media.InlineCircularVideoPlayer
import co.fallsoft.vipi.media.InlineVoicePlayer
import co.fallsoft.vipi.media.VideoCirclePlaybackMath
import co.fallsoft.vipi.media.chatPhotoAspectRatio
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.ui.vipiPalette
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Composable
internal fun MyPhoneAiAttachmentBubbleContent(
    store: MyPhoneAiStore,
    attachment: MyPhoneAiAttachment,
    caption: String,
    modifier: Modifier = Modifier,
) {
    when (attachment.kind) {
        MyPhoneAiAttachmentKind.PHOTO ->
            MyPhoneAiPhotoAttachmentView(store, attachment, caption, modifier)
        MyPhoneAiAttachmentKind.VOICE_NOTE ->
            MyPhoneAiVoiceNoteAttachmentView(store, attachment, modifier)
        MyPhoneAiAttachmentKind.VIDEO_CIRCLE ->
            MyPhoneAiVideoCircleAttachmentView(store, attachment, modifier)
        MyPhoneAiAttachmentKind.VIDEO ->
            MyPhoneAiRectVideoAttachmentView(store, attachment, modifier)
    }
}

@Composable
private fun MyPhoneAiPhotoAttachmentView(
    store: MyPhoneAiStore,
    attachment: MyPhoneAiAttachment,
    caption: String,
    modifier: Modifier,
) {
    var showViewer by remember { mutableStateOf(false) }
    val bitmap by
        produceState<Bitmap?>(initialValue = null, store, attachment.relativePath) {
            value = store.decodePhotoBitmap(attachment, maxDimension = 1024)
        }
    val ratio = chatPhotoAspectRatio(bitmap?.width, bitmap?.height)
    Box(
        modifier =
            modifier
                .padding(start = 4.dp, end = 4.dp, top = 4.dp)
                .widthIn(min = 212.dp, max = 288.dp)
                .heightIn(min = 148.dp, max = 340.dp)
                .aspectRatio(ratio)
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .clickable(enabled = bitmap != null, role = Role.Image) { showViewer = true }
                .testTag("my-phone-photo-bubble-${attachment.relativePath}"),
        contentAlignment = Alignment.Center,
    ) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded.asImageBitmap(),
                contentDescription = stringResource(R.string.photo_message),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                Icons.Outlined.Image,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(30.dp),
            )
        }
    }
    if (showViewer && bitmap != null) {
        FullScreenPhotoViewer(
            placeholder = bitmap,
            senderName = "My Phone",
            timestampLabel = null,
            caption = caption.ifBlank { null },
            open = {
                store.decodePhotoBitmap(attachment, maxDimension = 2048)
                    ?: error("Photo unavailable")
            },
            onDismiss = { showViewer = false },
        )
    }
}

@Composable
private fun MyPhoneAiVoiceNoteAttachmentView(
    store: MyPhoneAiStore,
    attachment: MyPhoneAiAttachment,
    modifier: Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier =
            modifier
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("my-phone-voice-bubble-${attachment.relativePath}"),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        InlineVoicePlayer(
            duration = attachment.durationMs ?: 0L,
            attachmentId = attachment.relativePath,
            senderName = "My Phone",
            open = {
                val tmp =
                    store.writeScopedTempPlaybackFile(attachment, context.cacheDir)
                        ?: error("Voice note unavailable")
                val pfd = ParcelFileDescriptor.open(tmp, ParcelFileDescriptor.MODE_READ_ONLY)
                tmp.delete()
                pfd
            },
        )
        attachment.extractedContext
            ?.takeIf { it.isNotBlank() }
            ?.let { transcript ->
                Text(
                    text = transcript,
                    style = MaterialTheme.typography.bodyMedium,
                    color = vipiPalette().ink,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
    }
}

@Composable
private fun MyPhoneAiVideoCircleAttachmentView(
    store: MyPhoneAiStore,
    attachment: MyPhoneAiAttachment,
    modifier: Modifier,
) {
    val context = LocalContext.current
    Box(
        modifier =
            modifier
                .padding(4.dp)
                .testTag("my-phone-video-circle-bubble-${attachment.relativePath}")
    ) {
        InlineCircularVideoPlayer(
            durationHintMs = attachment.durationMs ?: 0L,
            diameter = VideoCirclePlaybackMath.CIRCLE_DIAMETER_DP.dp,
            loadThumbnail = { store.extractVideoThumbnail(attachment) },
            open = {
                store.writeScopedTempPlaybackFile(attachment, context.cacheDir)
                    ?: error("Video circle unavailable")
            },
        )
    }
}

private class RectVideoController(
    private val audio: AudioManager?,
    initialDurationMs: Long,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val attrs =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()
    private val focus =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(
                { change ->
                    if (change < 0) {
                        runCatching { player?.pause() }
                        playing = false
                    }
                },
                mainHandler,
            )
            .build()

    var player by mutableStateOf<MediaPlayer?>(null)
    var textureRef: TextureView? = null
    var surface: Surface? = null
    var playing by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var positionMs by mutableLongStateOf(0L)
    var durationMs by mutableLongStateOf(initialDurationMs)
    var videoDims by mutableStateOf(0 to 0)

    fun toggle(scope: CoroutineScope, openTempFile: suspend () -> File?) {
        val active = player
        if (playing && active != null) {
            runCatching { active.pause() }
            playing = false
            audio?.abandonAudioFocusRequest(focus)
            return
        }
        if (active != null) {
            startIfFocused(active)
            return
        }
        failed = false
        scope.launch { prepareAndPlay(openTempFile) }
    }

    private suspend fun prepareAndPlay(openTempFile: suspend () -> File?) {
        val tmp = openTempFile()
        if (tmp == null) {
            failed = true
            return
        }
        try {
            val media = MediaPlayer()
            player = media
            media.setAudioAttributes(attrs)
            tmp.inputStream().use { media.setDataSource(it.fd) }
            surface?.takeIf { it.isValid }?.let { media.setSurface(it) }
            media.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoDims = w to h
                    textureRef?.let { tv -> applyVideoAspectMatrix(tv, w, h) }
                }
            }
            media.setOnPreparedListener { prepared ->
                durationMs = prepared.duration.toLong().coerceAtLeast(durationMs)
                startIfFocused(prepared)
            }
            media.setOnCompletionListener {
                playing = false
                positionMs = 0L
                audio?.abandonAudioFocusRequest(focus)
            }
            media.setOnErrorListener { _, _, _ ->
                mainHandler.post {
                    failed = true
                    playing = false
                }
                audio?.abandonAudioFocusRequest(focus)
                true
            }
            media.prepareAsync()
        } catch (_: Throwable) {
            failed = true
            release()
        } finally {
            tmp.delete()
        }
    }

    private fun startIfFocused(media: MediaPlayer) {
        if (
            !CallAudioArbitration.isVoiceCallActive &&
                audio?.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        ) {
            runCatching { media.start() }
            playing = true
        }
    }

    fun pollPosition() {
        positionMs = runCatching { player?.currentPosition?.toLong() }.getOrNull() ?: positionMs
    }

    fun release() {
        runCatching { player?.release() }
        player = null
        playing = false
        audio?.abandonAudioFocusRequest(focus)
    }

    fun disposeSurface() {
        surface?.release()
        surface = null
    }
}

@Composable
private fun MyPhoneAiRectVideoAttachmentView(
    store: MyPhoneAiStore,
    attachment: MyPhoneAiAttachment,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val palette = vipiPalette()
    var thumbnail by remember(attachment.relativePath) { mutableStateOf<Bitmap?>(null) }
    val controller =
        remember(attachment.relativePath) {
            RectVideoController(
                audio = context.getSystemService(AudioManager::class.java),
                initialDurationMs = attachment.durationMs ?: 0L,
            )
        }

    LaunchedEffect(attachment.relativePath) {
        thumbnail = store.extractVideoThumbnail(attachment)
    }
    LaunchedEffect(controller.playing) {
        while (isActive && controller.playing) {
            controller.pollPosition()
            delay(80L)
        }
    }
    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                controller.release()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller.release()
            controller.disposeSurface()
        }
    }

    val ratio =
        chatPhotoAspectRatio(
            thumbnail?.width ?: controller.videoDims.first,
            thumbnail?.height ?: controller.videoDims.second,
        )
    Column(
        modifier =
            modifier
                .padding(start = 4.dp, end = 4.dp, top = 4.dp)
                .widthIn(min = 216.dp, max = 288.dp)
                .testTag("my-phone-video-bubble-${attachment.relativePath}"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 148.dp, max = 280.dp)
                    .aspectRatio(ratio)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.85f))
                    .clickable(role = Role.Button) {
                        controller.toggle(scope) {
                            store.writeScopedTempPlaybackFile(attachment, context.cacheDir)
                        }
                    },
            contentAlignment = Alignment.Center,
        ) {
            thumbnail?.let { thumb ->
                Image(
                    bitmap = thumb.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (controller.player != null && !controller.failed) {
                RectVideoTextureHost(controller)
            }
            RectVideoOverlayBadge(controller.failed, controller.playing)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
            ) {
                Text(
                    VideoCirclePlaybackMath.formatDurationLabel(
                        controller.positionMs,
                        controller.durationMs,
                        controller.playing,
                    ),
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
        if (controller.durationMs > 0L && (controller.playing || controller.positionMs > 0L)) {
            LinearProgressIndicator(
                progress = {
                    VideoCirclePlaybackMath.progressFraction(
                        controller.positionMs,
                        controller.durationMs,
                    )
                },
                color = palette.action,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
private fun RectVideoTextureHost(controller: RectVideoController) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { tv ->
                controller.textureRef = tv
                tv.isOpaque = false
                tv.surfaceTextureListener =
                    object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            st: SurfaceTexture,
                            w: Int,
                            h: Int,
                        ) {
                            controller.disposeSurface()
                            val next = Surface(st)
                            controller.surface = next
                            controller.player?.setSurface(next)
                            val (vw, vh) = controller.videoDims
                            if (vw > 0) applyVideoAspectMatrix(tv, vw, vh)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            st: SurfaceTexture,
                            w: Int,
                            h: Int,
                        ) {
                            val (vw, vh) = controller.videoDims
                            if (vw > 0) applyVideoAspectMatrix(tv, vw, vh)
                        }

                        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                            controller.player?.setSurface(null)
                            controller.disposeSurface()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                    }
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun androidx.compose.foundation.layout.BoxScope.RectVideoOverlayBadge(
    failed: Boolean,
    playing: Boolean,
) {
    when {
        failed ->
            Icon(
                Icons.Outlined.ErrorOutline,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(30.dp),
            )
        !playing ->
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.55f)) {
                Icon(
                    Icons.Outlined.PlayArrow,
                    contentDescription = stringResource(R.string.media_play),
                    tint = Color.White,
                    modifier = Modifier.padding(10.dp).size(28.dp),
                )
            }
        else ->
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.35f),
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            ) {
                Icon(
                    Icons.Outlined.Pause,
                    contentDescription = stringResource(R.string.media_pause),
                    tint = Color.White,
                    modifier = Modifier.padding(6.dp).size(18.dp),
                )
            }
    }
}

private fun applyVideoAspectMatrix(tv: TextureView, videoW: Int, videoH: Int) {
    val (sx, sy) =
        VideoCirclePlaybackMath.computeCenterCropScale(tv.width, tv.height, videoW, videoH)
    val matrix = Matrix()
    matrix.setScale(sx, sy, tv.width / 2f, tv.height / 2f)
    tv.setTransform(matrix)
}
