package co.fallsoft.vipi.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.transport.MediaAudioHandoff
import co.fallsoft.vipi.ui.vipiPalette
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** Pure playback math & geometry helpers for inline circular video bubbles (`~212dp`). */
internal object VideoCirclePlaybackMath {
    const val CIRCLE_DIAMETER_DP = 212f
    const val RING_STROKE_DP = 3.5f
    const val POLL_INTERVAL_MS = 33L
    const val REDUCED_POLL_INTERVAL_MS = 200L

    fun progressFraction(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun sweepAngleDegrees(positionMs: Long, durationMs: Long): Float =
        360f * progressFraction(positionMs, durationMs)

    fun centerPlayOverlayAlpha(isPlaying: Boolean, isLoading: Boolean): Float =
        if (isPlaying || isLoading) 0f else 1f

    fun formatDurationLabel(positionMs: Long, durationMs: Long, isPlaying: Boolean): String {
        val shownMs =
            if (isPlaying && positionMs >= 0L) positionMs
            else if (durationMs > 0L) durationMs else positionMs.coerceAtLeast(0L)
        val totalSeconds = (shownMs.coerceAtLeast(0L) / 1_000L).toInt()
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }

    /**
     * Computes `(scaleX, scaleY)` factors for center-crop scaling inside a circular `TextureView`
     * so video frames fill the entire circle edge-to-edge without letterboxing or distortion.
     */
    fun computeCenterCropScale(
        viewWidth: Int,
        viewHeight: Int,
        videoWidth: Int,
        videoHeight: Int,
    ): Pair<Float, Float> {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            return 1f to 1f
        }
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
        val videoAspect = videoWidth.toFloat() / videoHeight.toFloat()
        return if (videoAspect > viewAspect) {
            (videoAspect / viewAspect) to 1f
        } else {
            1f to (viewAspect / videoAspect)
        }
    }
}

/**
 * Shared inline media playback entrypoint (zero modal dialogs!):
 * - Videos render directly inside a WhatsApp-parity `212.dp` circular video bubble with animated
 *   perimeter progress arc, fading center play icon, bottom-rim duration pill, and live audio.
 * - Voices use an inline play/pause control (chat timelines already route voice notes to
 *   [InlineVoicePlayer]).
 */
@Composable
internal fun PrivateMediaPlayback(
    kind: AttachmentKind,
    durationHintMs: Long = 0L,
    loadThumbnail: (suspend () -> Bitmap?)? = null,
    open: suspend () -> File,
) {
    if (kind == AttachmentKind.VIDEO) {
        InlineCircularVideoPlayer(
            durationHintMs = durationHintMs,
            loadThumbnail = loadThumbnail,
            open = open,
        )
    } else {
        InlineAudioPreviewControl(open = open)
    }
}

/** Commands emitted by the pure [VideoCirclePlaybackMachine] state machine. */
internal enum class VideoCircleCommand {
    NONE,
    LOAD_AND_PREPARE,
    START_MEDIA,
    PAUSE_MEDIA,
    SEEK_ZERO_AND_START,
    RELEASE_MEDIA,
}

/** Pure immutable state backing [InlineCircularVideoPlayer] lifecycle transitions. */
internal data class VideoCircleMachineState(
    val loadRequested: Boolean = false,
    val prepared: Boolean = false,
    val surfaceAvailable: Boolean = false,
    val pendingStart: Boolean = false,
    val playing: Boolean = false,
    val failed: Boolean = false,
    val hasRenderedFrame: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val isLoading: Boolean
        get() = loadRequested && !failed && (!prepared || (pendingStart && !surfaceAvailable))
}

internal data class VideoCircleTransition(
    val state: VideoCircleMachineState,
    val command: VideoCircleCommand = VideoCircleCommand.NONE,
)

/**
 * Pure JVM state machine ensuring inline circular video playback reliably attaches `Surface` and
 * calls `start()` whether `onSurfaceTextureAvailable` arrives BEFORE or AFTER `onPrepared`.
 */
internal object VideoCirclePlaybackMachine {
    fun onTapToggle(
        state: VideoCircleMachineState,
        isResumed: Boolean,
        voiceCallActive: Boolean,
    ): VideoCircleTransition =
        when {
            state.playing ->
                VideoCircleTransition(
                    state = state.copy(playing = false, pendingStart = false),
                    command = VideoCircleCommand.PAUSE_MEDIA,
                )
            state.failed ->
                VideoCircleTransition(
                    state =
                        state.copy(
                            failed = false,
                            loadRequested = true,
                            prepared = false,
                            pendingStart = true,
                            hasRenderedFrame = false,
                            positionMs = 0L,
                        ),
                    command = VideoCircleCommand.LOAD_AND_PREPARE,
                )
            state.prepared && state.surfaceAvailable && isResumed && !voiceCallActive -> {
                val atEnd = state.durationMs > 0L && state.positionMs >= state.durationMs
                VideoCircleTransition(
                    state =
                        state.copy(
                            playing = true,
                            pendingStart = false,
                            positionMs = if (atEnd) 0L else state.positionMs,
                        ),
                    command =
                        if (atEnd) VideoCircleCommand.SEEK_ZERO_AND_START
                        else VideoCircleCommand.START_MEDIA,
                )
            }
            !state.loadRequested ->
                VideoCircleTransition(
                    state = state.copy(loadRequested = true, pendingStart = true),
                    command = VideoCircleCommand.LOAD_AND_PREPARE,
                )
            else ->
                VideoCircleTransition(
                    state = state.copy(pendingStart = true),
                    command = VideoCircleCommand.NONE,
                )
        }

    fun onPrepared(
        state: VideoCircleMachineState,
        durationMs: Long,
        isResumed: Boolean,
        voiceCallActive: Boolean,
    ): VideoCircleTransition {
        val nextDur = if (durationMs > 0L) durationMs else state.durationMs
        val readyState = state.copy(prepared = true, durationMs = nextDur, failed = false)
        return if (
            readyState.pendingStart && readyState.surfaceAvailable && isResumed && !voiceCallActive
        ) {
            val atEnd = readyState.durationMs > 0L && readyState.positionMs >= readyState.durationMs
            VideoCircleTransition(
                state =
                    readyState.copy(
                        playing = true,
                        pendingStart = false,
                        positionMs = if (atEnd) 0L else readyState.positionMs,
                    ),
                command =
                    if (atEnd) VideoCircleCommand.SEEK_ZERO_AND_START
                    else VideoCircleCommand.START_MEDIA,
            )
        } else {
            VideoCircleTransition(readyState, VideoCircleCommand.NONE)
        }
    }

    fun onSurfaceAvailable(
        state: VideoCircleMachineState,
        isResumed: Boolean,
        voiceCallActive: Boolean,
    ): VideoCircleTransition {
        val attached = state.copy(surfaceAvailable = true)
        return if (
            attached.prepared &&
                attached.pendingStart &&
                !attached.playing &&
                isResumed &&
                !voiceCallActive
        ) {
            val atEnd = attached.durationMs > 0L && attached.positionMs >= attached.durationMs
            VideoCircleTransition(
                state =
                    attached.copy(
                        playing = true,
                        pendingStart = false,
                        positionMs = if (atEnd) 0L else attached.positionMs,
                    ),
                command =
                    if (atEnd) VideoCircleCommand.SEEK_ZERO_AND_START
                    else VideoCircleCommand.START_MEDIA,
            )
        } else {
            VideoCircleTransition(attached, VideoCircleCommand.NONE)
        }
    }

    fun onSurfaceDestroyed(state: VideoCircleMachineState): VideoCircleTransition =
        if (state.playing) {
            VideoCircleTransition(
                state =
                    state.copy(
                        surfaceAvailable = false,
                        hasRenderedFrame = false,
                        playing = false,
                        pendingStart = true,
                    ),
                command = VideoCircleCommand.PAUSE_MEDIA,
            )
        } else {
            VideoCircleTransition(
                state = state.copy(surfaceAvailable = false, hasRenderedFrame = false),
                command = VideoCircleCommand.NONE,
            )
        }

    fun onStartRejectedOrFocusDenied(state: VideoCircleMachineState): VideoCircleMachineState =
        state.copy(playing = false, pendingStart = false)

    fun onPaused(state: VideoCircleMachineState): VideoCircleMachineState =
        state.copy(playing = false, pendingStart = false)

    fun onCompleted(state: VideoCircleMachineState): VideoCircleMachineState =
        state.copy(playing = false, pendingStart = false, positionMs = 0L)

    fun onError(state: VideoCircleMachineState): VideoCircleMachineState =
        state.copy(
            failed = true,
            playing = false,
            pendingStart = false,
            loadRequested = false,
            prepared = false,
        )

    fun onReleased(state: VideoCircleMachineState): VideoCircleTransition =
        VideoCircleTransition(
            state = VideoCircleMachineState(durationMs = state.durationMs),
            command = VideoCircleCommand.RELEASE_MEDIA,
        )
}

private class InlineVideoCircleState(
    initialDurationMs: Long,
    private val audio: AudioManager?,
    private val attributes: AudioAttributes,
    private val lifecycle: Lifecycle,
) {
    var player by mutableStateOf<MediaPlayer?>(null)
    var textureViewRef by mutableStateOf<TextureView?>(null)
    var videoSurface by mutableStateOf<Surface?>(null)
    private var attachedSurfaceTexture: SurfaceTexture? = null
    var thumbnail by mutableStateOf<Bitmap?>(null)
    var machine by
        mutableStateOf(VideoCircleMachineState(durationMs = initialDurationMs.coerceAtLeast(0L)))
    var videoWidth by mutableIntStateOf(0)
    var videoHeight by mutableIntStateOf(0)
    val handoffOwner = Any()

    val loadRequested: Boolean
        get() = machine.loadRequested

    val ready: Boolean
        get() = machine.prepared

    val playing: Boolean
        get() = machine.playing

    val failed: Boolean
        get() = machine.failed

    val hasRenderedFrame: Boolean
        get() = machine.hasRenderedFrame

    val isLoading: Boolean
        get() = machine.isLoading

    var positionMs: Long
        get() = machine.positionMs
        set(value) {
            machine = machine.copy(positionMs = value)
        }

    var durationMs: Long
        get() = machine.durationMs
        set(value) {
            machine = machine.copy(durationMs = value)
        }

    val focus: AudioFocusRequest =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(
                { change ->
                    if (change < 0 && machine.playing) {
                        pausePlayback()
                    }
                },
                android.os.Handler(android.os.Looper.getMainLooper()),
            )
            .build()

    fun applyCenterCrop(view: TextureView?, vw: Int, vh: Int) {
        if (view == null || view.width <= 0 || view.height <= 0 || vw <= 0 || vh <= 0) return
        val (sx, sy) =
            VideoCirclePlaybackMath.computeCenterCropScale(view.width, view.height, vw, vh)
        view.setTransform(
            Matrix().apply { setScale(sx, sy, view.width * 0.5f, view.height * 0.5f) }
        )
    }

    fun markRenderedFrame() {
        if (!machine.hasRenderedFrame && machine.playing) {
            machine = machine.copy(hasRenderedFrame = true)
        }
    }

    fun attachSurface(surfaceTexture: SurfaceTexture, view: TextureView) {
        textureViewRef = view
        if (attachedSurfaceTexture === surfaceTexture && videoSurface?.isValid == true) {
            player?.setSurface(videoSurface)
            applyCenterCrop(view, videoWidth, videoHeight)
            val transition =
                VideoCirclePlaybackMachine.onSurfaceAvailable(
                    state = machine,
                    isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                    voiceCallActive = CallAudioArbitration.isVoiceCallActive,
                )
            applyTransition(transition)
            return
        }
        val created = Surface(surfaceTexture)
        videoSurface?.let { runCatching { it.release() } }
        attachedSurfaceTexture = surfaceTexture
        videoSurface = created
        player?.setSurface(created)
        applyCenterCrop(view, videoWidth, videoHeight)
        val transition =
            VideoCirclePlaybackMachine.onSurfaceAvailable(
                state = machine,
                isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                voiceCallActive = CallAudioArbitration.isVoiceCallActive,
            )
        applyTransition(transition)
    }

    fun detachSurface() {
        player?.setSurface(null)
        videoSurface?.let { runCatching { it.release() } }
        videoSurface = null
        attachedSurfaceTexture = null
        val transition = VideoCirclePlaybackMachine.onSurfaceDestroyed(machine)
        machine = transition.state
        if (transition.command == VideoCircleCommand.PAUSE_MEDIA) {
            runCatching { player?.pause() }
            audio?.abandonAudioFocusRequest(focus)
        }
    }

    fun pausePlayback() {
        val wasPlaying = machine.playing
        machine = VideoCirclePlaybackMachine.onPaused(machine)
        if (!wasPlaying) return
        runCatching { player?.pause() }
        audio?.abandonAudioFocusRequest(focus)
    }

    fun releasePlayer() {
        if (machine.playing) {
            runCatching { player?.pause() }
        }
        runCatching { player?.release() }
        player = null
        videoSurface?.let { runCatching { it.release() } }
        videoSurface = null
        attachedSurfaceTexture = null
        machine = VideoCirclePlaybackMachine.onReleased(machine).state
        MediaAudioHandoff.unregister(handoffOwner)
        audio?.abandonAudioFocusRequest(focus)
    }

    private fun applyTransition(transition: VideoCircleTransition) {
        machine = transition.state
        when (transition.command) {
            VideoCircleCommand.START_MEDIA -> startMediaOnPlayer(seekToZero = false)
            VideoCircleCommand.SEEK_ZERO_AND_START -> startMediaOnPlayer(seekToZero = true)
            VideoCircleCommand.PAUSE_MEDIA -> {
                runCatching { player?.pause() }
                audio?.abandonAudioFocusRequest(focus)
            }
            VideoCircleCommand.RELEASE_MEDIA -> releasePlayer()
            VideoCircleCommand.LOAD_AND_PREPARE,
            VideoCircleCommand.NONE -> Unit
        }
    }

    private fun startMediaOnPlayer(seekToZero: Boolean) {
        val media = player
        val surface = videoSurface
        if (
            media == null ||
                surface == null ||
                !surface.isValid ||
                CallAudioArbitration.isVoiceCallActive
        ) {
            machine = VideoCirclePlaybackMachine.onStartRejectedOrFocusDenied(machine)
            return
        }
        MediaAudioHandoff.claim(handoffOwner) { pausePlayback() }
        if (audio?.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            machine = VideoCirclePlaybackMachine.onStartRejectedOrFocusDenied(machine)
            return
        }
        runCatching {
            media.setSurface(surface)
            if (seekToZero) {
                media.seekTo(0)
            }
            media.start()
        }
            .onFailure {
                machine = VideoCirclePlaybackMachine.onError(machine)
                audio?.abandonAudioFocusRequest(focus)
            }
    }

    fun togglePlayback() {
        val transition =
            VideoCirclePlaybackMachine.onTapToggle(
                state = machine,
                isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                voiceCallActive = CallAudioArbitration.isVoiceCallActive,
            )
        applyTransition(transition)
    }

    suspend fun loadAndPrepare(openFile: suspend () -> File) {
        try {
            val file = openFile()
            try {
                val media = MediaPlayer()
                player = media
                media.setAudioAttributes(attributes)
                file.inputStream().use { media.setDataSource(it.fd) }
                videoSurface?.takeIf { it.isValid }?.let { media.setSurface(it) }
                media.setOnVideoSizeChangedListener { _, w, h ->
                    if (w > 0 && h > 0) {
                        videoWidth = w
                        videoHeight = h
                        applyCenterCrop(textureViewRef, w, h)
                    }
                }
                media.setOnInfoListener { _, what, _ ->
                    if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                        machine = machine.copy(hasRenderedFrame = true)
                    }
                    false
                }
                media.setOnPreparedListener { prepared ->
                    applyCenterCrop(textureViewRef, prepared.videoWidth, prepared.videoHeight)
                    val transition =
                        VideoCirclePlaybackMachine.onPrepared(
                            state = machine,
                            durationMs = prepared.duration.toLong(),
                            isResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
                            voiceCallActive = CallAudioArbitration.isVoiceCallActive,
                        )
                    applyTransition(transition)
                }
                media.setOnCompletionListener {
                    machine = VideoCirclePlaybackMachine.onCompleted(machine)
                    audio?.abandonAudioFocusRequest(focus)
                }
                media.setOnErrorListener { _, _, _ ->
                    machine = VideoCirclePlaybackMachine.onError(machine)
                    audio?.abandonAudioFocusRequest(focus)
                    true
                }
                media.prepareAsync()
            } finally {
                file.delete()
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            machine = VideoCirclePlaybackMachine.onError(machine)
        }
    }
}

@Composable
internal fun InlineCircularVideoPlayer(
    durationHintMs: Long = 0L,
    modifier: Modifier = Modifier,
    diameter: Dp = VideoCirclePlaybackMath.CIRCLE_DIAMETER_DP.dp,
    motionEnabled: Boolean = defaultMediaMotionEnabled(),
    loadThumbnail: (suspend () -> Bitmap?)? = null,
    open: suspend () -> File,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestOpen by rememberUpdatedState(open)
    val latestLoadThumbnail by rememberUpdatedState(loadThumbnail)
    val state =
        remember(lifecycle) {
            InlineVideoCircleState(
                initialDurationMs = durationHintMs,
                audio = context.getSystemService(AudioManager::class.java),
                attributes =
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                        .build(),
                lifecycle = lifecycle,
            )
        }
    LaunchedEffect(durationHintMs) {
        if (!state.ready) state.durationMs = durationHintMs.coerceAtLeast(0L)
    }
    LaunchedEffect(loadThumbnail != null) {
        val loader = latestLoadThumbnail ?: return@LaunchedEffect
        state.thumbnail =
            try {
                loader()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
    }
    val voiceCallActive by CallAudioArbitration.voiceCallActive.collectAsState()
    LaunchedEffect(voiceCallActive) { if (voiceCallActive && state.playing) state.pausePlayback() }
    LaunchedEffect(state.loadRequested) {
        if (state.loadRequested && state.player == null) state.loadAndPrepare(latestOpen)
    }
    LaunchedEffect(state.playing, motionEnabled) {
        if (!state.playing) return@LaunchedEffect
        val stepMs =
            if (motionEnabled) VideoCirclePlaybackMath.POLL_INTERVAL_MS
            else VideoCirclePlaybackMath.REDUCED_POLL_INTERVAL_MS
        while (isActive && state.playing) {
            val cur = runCatching { state.player?.currentPosition?.toLong() }.getOrNull()
            if (cur != null) {
                state.positionMs =
                    if (state.durationMs > 0L) cur.coerceIn(0L, state.durationMs)
                    else cur.coerceAtLeast(0L)
            }
            delay(stepMs)
        }
    }
    InlineVideoCircleLifecycleEffect(context, lifecycle, state)
    InlineVideoCircleView(
        state = state,
        diameter = diameter,
        motionEnabled = motionEnabled,
        modifier = modifier,
    )
}

@Composable
private fun InlineVideoCircleLifecycleEffect(
    context: Context,
    lifecycle: Lifecycle,
    state: InlineVideoCircleState,
) {
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                state.releasePlayer()
            }
        }
        val noisyReceiver =
            object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                        state.pausePlayback()
                    }
                }
            }
        val app = context.applicationContext
        val registered = runCatching {
            ContextCompat.registerReceiver(
                app,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            true
        }
            .getOrDefault(false)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (registered) runCatching { app.unregisterReceiver(noisyReceiver) }
            state.releasePlayer()
        }
    }
}

@Composable
private fun InlineVideoCircleView(
    state: InlineVideoCircleState,
    diameter: Dp,
    motionEnabled: Boolean,
    modifier: Modifier,
) {
    val palette = vipiPalette()
    val isLoading = state.isLoading
    val animatedProgress by
        animateFloatAsState(
            targetValue =
                VideoCirclePlaybackMath.progressFraction(state.positionMs, state.durationMs),
            animationSpec = if (motionEnabled && state.playing) tween(60) else tween(0),
            label = "video-circle-progress",
        )
    val playOverlayAlpha by
        animateFloatAsState(
            targetValue = VideoCirclePlaybackMath.centerPlayOverlayAlpha(state.playing, isLoading),
            animationSpec = if (motionEnabled) tween(180) else tween(0),
            label = "video-circle-play-alpha",
        )
    val durationLabel =
        VideoCirclePlaybackMath.formatDurationLabel(
            state.positionMs,
            state.durationMs,
            state.playing,
        )
    val toggleA11y =
        stringResource(if (state.playing) R.string.media_pause else R.string.media_play)
    val ringInset = (VideoCirclePlaybackMath.RING_STROKE_DP + 2f).dp
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .size(diameter)
                .testTag("inline-video-circle")
                .semantics {
                    role = Role.Button
                    contentDescription = toggleA11y
                }
                .clickable(role = Role.Button) { state.togglePlayback() },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.fillMaxSize()
                    .padding(ringInset)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(palette.outgoing.copy(alpha = 0.90f), palette.spokenFill)
                        )
                    ),
        ) {
            InlineVideoCircleBackdrop(state = state, palette = palette)
            if (state.loadRequested && !state.failed) InlineVideoCircleTexture(state = state)
            InlineVideoCircleCenterOverlay(
                failed = state.failed,
                isLoading = isLoading,
                playOverlayAlpha = playOverlayAlpha,
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.58f),
                modifier =
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                        .testTag("inline-video-circle-duration"),
            ) {
                Text(
                    text = durationLabel,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        InlineVideoCircleProgressRing(
            progress = animatedProgress,
            isLoading = isLoading,
            motionEnabled = motionEnabled,
            trackColor = palette.ink.copy(alpha = 0.28f),
            activeColor = palette.action,
        )
    }
}

@Composable
private fun InlineVideoCircleBackdrop(
    state: InlineVideoCircleState,
    palette: co.fallsoft.vipi.ui.VipiPalette,
) {
    val thumb = state.thumbnail
    if (thumb != null) {
        Image(
            bitmap = thumb.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    } else if (!state.playing && !state.hasRenderedFrame && !state.failed) {
        Icon(
            imageVector = Icons.Outlined.Videocam,
            contentDescription = null,
            tint = palette.spokenInk.copy(alpha = 0.35f),
            modifier = Modifier.size(56.dp),
        )
    }
}

@Composable
private fun InlineVideoCircleTexture(state: InlineVideoCircleState) {
    AndroidView(
        factory = { ctx ->
            TextureView(ctx).also { tv ->
                state.textureViewRef = tv
                tv.isOpaque = false
                tv.surfaceTextureListener =
                    object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            state.attachSurface(surface, tv)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            surface: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            state.applyCenterCrop(tv, state.videoWidth, state.videoHeight)
                        }

                        override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                            state.detachSurface()
                            return true
                        }

                        override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
                            state.markRenderedFrame()
                        }
                    }
                if (tv.isAvailable) {
                    tv.surfaceTexture?.let { state.attachSurface(it, tv) }
                }
            }
        },
        update = { tv ->
            state.textureViewRef = tv
            if (tv.isAvailable) {
                tv.surfaceTexture?.let { state.attachSurface(it, tv) }
            }
        },
        modifier = Modifier.fillMaxSize().testTag("inline-video-circle-texture"),
    )
}

@Composable
private fun InlineVideoCircleCenterOverlay(
    failed: Boolean,
    isLoading: Boolean,
    playOverlayAlpha: Float,
) {
    when {
        failed ->
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.62f)) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = stringResource(R.string.media_open_error),
                    tint = Color.White,
                    modifier = Modifier.padding(12.dp).size(28.dp),
                )
            }
        isLoading ->
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.52f)) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.padding(12.dp).size(26.dp),
                )
            }
        else ->
            Surface(
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.48f),
                modifier =
                    Modifier.alpha(playOverlayAlpha).testTag("inline-video-circle-play-overlay"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(12.dp).size(32.dp),
                )
            }
    }
}

@Composable
private fun InlineVideoCircleProgressRing(
    progress: Float,
    isLoading: Boolean,
    motionEnabled: Boolean,
    trackColor: Color,
    activeColor: Color,
) {
    val loadingRotation =
        if (isLoading && motionEnabled) {
            val transition = rememberInfiniteTransition(label = "video-circle-loading-ring")
            transition
                .animateFloat(
                    initialValue = -90f,
                    targetValue = 270f,
                    animationSpec =
                        infiniteRepeatable(
                            animation = tween(durationMillis = 1_100, easing = LinearEasing),
                            repeatMode = RepeatMode.Restart,
                        ),
                    label = "video-circle-loading-angle",
                )
                .value
        } else {
            -90f
        }
    Canvas(modifier = Modifier.fillMaxSize().testTag("inline-video-circle-progress-ring")) {
        val strokePx = VideoCirclePlaybackMath.RING_STROKE_DP.dp.toPx()
        val inset = strokePx * 0.5f
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        drawArc(
            color = trackColor,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
        when {
            isLoading ->
                drawArc(
                    color = activeColor.copy(alpha = 0.86f),
                    startAngle = loadingRotation,
                    sweepAngle = 76f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            progress > 0f ->
                drawArc(
                    color = activeColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
        }
    }
}

@Composable
private fun InlineAudioPreviewControl(open: suspend () -> File) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestOpen by rememberUpdatedState(open)
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    val attributes = remember {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    var loadRequested by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val focus = remember {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(
                { change ->
                    if (change < 0 && playing) {
                        runCatching { player?.pause() }
                        playing = false
                    }
                },
                android.os.Handler(android.os.Looper.getMainLooper()),
            )
            .build()
    }
    fun releaseAll() {
        if (playing) {
            runCatching { player?.pause() }
            playing = false
        }
        runCatching { player?.release() }
        player = null
        ready = false
        loadRequested = false
        audio?.abandonAudioFocusRequest(focus)
    }
    LaunchedEffect(loadRequested) {
        if (!loadRequested || player != null) return@LaunchedEffect
        failed = false
        try {
            val file = latestOpen()
            try {
                val media = MediaPlayer()
                player = media
                media.setAudioAttributes(attributes)
                file.inputStream().use { media.setDataSource(it.fd) }
                media.setOnPreparedListener {
                    ready = true
                    if (
                        !CallAudioArbitration.isVoiceCallActive &&
                            audio?.requestAudioFocus(focus) ==
                                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    ) {
                        media.start()
                        playing = true
                    }
                }
                media.setOnCompletionListener {
                    playing = false
                    audio?.abandonAudioFocusRequest(focus)
                }
                media.setOnErrorListener { _, _, _ ->
                    failed = true
                    playing = false
                    loadRequested = false
                    audio?.abandonAudioFocusRequest(focus)
                    true
                }
                media.prepareAsync()
            } finally {
                file.delete()
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
            loadRequested = false
        }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                releaseAll()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            releaseAll()
        }
    }
    TextButton(
        onClick = {
            when {
                playing -> {
                    runCatching { player?.pause() }
                    playing = false
                    audio?.abandonAudioFocusRequest(focus)
                }
                ready && player != null -> {
                    if (
                        !CallAudioArbitration.isVoiceCallActive &&
                            audio?.requestAudioFocus(focus) ==
                                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    ) {
                        player?.start()
                        playing = true
                    }
                }
                !loadRequested -> loadRequested = true
            }
        }
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (loadRequested && !ready && !failed) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(
                    imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(6.dp))
            Text(
                stringResource(
                    when {
                        failed -> R.string.media_open_error
                        playing -> R.string.media_pause
                        else -> R.string.media_open_voice
                    }
                )
            )
        }
    }
}
