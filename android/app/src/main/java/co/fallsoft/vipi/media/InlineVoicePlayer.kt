package co.fallsoft.vipi.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.ParcelFileDescriptor
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.transport.CallAudioArbitration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Stop speech from the active note before a new microphone capture starts. */
internal fun stopInlineVoicePlayback() {
    VoiceNotePlaybackController.stopCurrent()
    NotePlayback.stopCurrent()
}

internal enum class NoteState {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    FINISHED,
    FAILED,
}

/** Only the current row owns a decoder or requests audio focus. All callbacks run on main. */
internal class NotePlayback(
    context: Context,
    private val scope: CoroutineScope,
    initialPositionMs: Long = 0L,
    private val expectedDurationMs: Long = 0L,
) {
    companion object {
        @Volatile private var active: NotePlayback? = null
        @Volatile internal var sharedAutoAdvanceSpeed: Float = VoiceNoteSpeedPolicy.SPEED_NORMAL

        fun stopCurrent() {
            active?.yieldPlayback()
        }

        fun stopAndClearCurrent() {
            sharedAutoAdvanceSpeed = VoiceNoteSpeedPolicy.SPEED_NORMAL
            val target = active ?: return
            active = null
            val mainLooper = runCatching { android.os.Looper.getMainLooper() }.getOrNull()
            if (mainLooper == null || android.os.Looper.myLooper() == mainLooper) {
                target.stopAndClear()
            } else {
                val latch = java.util.concurrent.CountDownLatch(1)
                val posted =
                    android.os.Handler(mainLooper).post {
                        try {
                            target.stopAndClear()
                        } finally {
                            latch.countDown()
                        }
                    }
                if (posted) {
                    runCatching { latch.await(2L, java.util.concurrent.TimeUnit.SECONDS) }
                } else {
                    target.stopAndClear()
                }
            }
        }
    }

    var state by mutableStateOf(if (initialPositionMs > 0L) NoteState.PAUSED else NoteState.IDLE)
        private set

    var position by mutableLongStateOf(initialPositionMs.coerceAtLeast(0L))
        private set

    var actualDuration by mutableLongStateOf(0L)
        private set

    var speed by mutableFloatStateOf(VoiceNoteSpeedPolicy.SPEED_NORMAL)
        private set

    var onPersistPosition: ((Long, Long) -> Unit)? = null
    var onFinished: (() -> Unit)? = null

    private fun effectiveDuration(): Long =
        if (actualDuration > 0L) actualDuration else expectedDurationMs.coerceAtLeast(0L)

    private var appliedSpeed: Float = VoiceNoteSpeedPolicy.SPEED_NORMAL

    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var noisyRegistered = false
    private val noisyReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    yieldPlayback()
                }
            }
        }
    private val attributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    private val focus =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(
                { if (it < 0) yieldPlayback() },
                android.os.Handler(android.os.Looper.getMainLooper()),
            )
            .build()
    private var player: MediaPlayer? = null
    private var opening: Job? = null
    private var serial = 0

    fun samplePosition() {
        val current = player ?: return
        if (state == NoteState.PLAYING)
            position = current.currentPosition.toLong().coerceIn(0, actualDuration)
    }

    private fun applySpeedIfPlaying(media: MediaPlayer, targetSpeed: Float) {
        if (appliedSpeed == targetSpeed) return
        runCatching {
            media.playbackParams = PlaybackParams().setSpeed(targetSpeed).setPitch(1.0f)
            appliedSpeed = targetSpeed
        }
    }

    fun cycleSpeed() {
        val next = VoiceNoteSpeedPolicy.nextSpeed(speed)
        speed = next
        sharedAutoAdvanceSpeed = next
        val current = player
        if (current != null && state == NoteState.PLAYING) {
            applySpeedIfPlaying(current, next)
        }
    }

    fun applyInheritedSpeed(targetSpeed: Float) {
        speed = targetSpeed
        val current = player
        if (current != null && state == NoteState.PLAYING) {
            applySpeedIfPlaying(current, targetSpeed)
        }
    }

    private fun unregisterNoisyReceiver() {
        if (!noisyRegistered) return
        noisyRegistered = false
        runCatching { appContext.unregisterReceiver(noisyReceiver) }
    }

    private fun registerNoisyReceiver() {
        if (noisyRegistered) return
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                noisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            noisyRegistered = true
        }
    }

    private fun release() {
        serial++
        opening?.cancel()
        opening = null
        unregisterNoisyReceiver()
        player?.release()
        player = null
        appliedSpeed = VoiceNoteSpeedPolicy.SPEED_NORMAL
        audio?.abandonAudioFocusRequest(focus)
        co.fallsoft.vipi.transport.MediaAudioHandoff.unregister(this)
        if (active === this) active = null
    }

    internal fun stopAndClear() {
        onPersistPosition = null
        onFinished = null
        yieldPlayback()
        position = 0L
        actualDuration = 0L
        speed = VoiceNoteSpeedPolicy.SPEED_NORMAL
        state = NoteState.IDLE
        if (active === this) active = null
    }

    fun yieldPlayback() {
        if (state == NoteState.PLAYING) {
            samplePosition()
            state = NoteState.PAUSED
            onPersistPosition?.invoke(position, effectiveDuration())
        } else if (state == NoteState.PAUSED && position > 0L) {
            onPersistPosition?.invoke(position, effectiveDuration())
        } else if (state == NoteState.LOADING) {
            state = if (position > 0) NoteState.PAUSED else NoteState.IDLE
        }
        release()
    }

    private fun fail() {
        release()
        state = NoteState.FAILED
    }

    private fun play(media: MediaPlayer) {
        if (CallAudioArbitration.isVoiceCallActive) {
            yieldPlayback()
            return
        }
        try {
            co.fallsoft.vipi.transport.MediaAudioHandoff.claim(this) { yieldPlayback() }
            if (audio?.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                fail()
                return
            }
            registerNoisyReceiver()
            media.start()
            applySpeedIfPlaying(media, speed)
            state = NoteState.PLAYING
        } catch (_: IllegalStateException) {
            fail()
        }
    }

    fun seekToFraction(fraction: Float, fallbackDurationMs: Long): Boolean {
        val total = effectiveDuration().takeIf { it > 0L } ?: fallbackDurationMs.coerceAtLeast(0L)
        if (total <= 0L) return false
        val media = player ?: return false
        val clamped = fraction.coerceIn(0f, 1f)
        val targetMs = (total * clamped).toLong().coerceIn(0L, total)
        val sought = runCatching { media.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST) }.isSuccess
        if (!sought) return false
        position = targetMs
        onPersistPosition?.invoke(targetMs, total)
        return true
    }

    fun activate(open: suspend () -> ParcelFileDescriptor) {
        if (state == NoteState.LOADING) return
        if (CallAudioArbitration.isVoiceCallActive) {
            yieldPlayback()
            return
        }
        if (state == NoteState.PLAYING) {
            samplePosition()
            player?.pause()
            unregisterNoisyReceiver()
            state = NoteState.PAUSED
            audio?.abandonAudioFocusRequest(focus)
            onPersistPosition?.invoke(position, effectiveDuration())
            return
        }
        if (active !== this) active?.yieldPlayback()
        active = this
        if (state == NoteState.FINISHED) position = 0
        player?.let {
            play(it)
            return
        }
        val token = ++serial
        state = NoteState.LOADING
        opening = scope.launch {
            try {
                open().use { descriptor ->
                    if (token != serial) return@launch
                    val media = MediaPlayer()
                    player = media
                    appliedSpeed = VoiceNoteSpeedPolicy.SPEED_NORMAL
                    media.setAudioAttributes(attributes)
                    media.setDataSource(descriptor.fileDescriptor)
                    media.setOnPreparedListener {
                        if (token != serial) return@setOnPreparedListener
                        actualDuration = media.duration.toLong()
                        if (actualDuration <= 0) {
                            fail()
                            return@setOnPreparedListener
                        }
                        if (position > 0)
                            media.seekTo(
                                position.coerceAtMost(actualDuration),
                                MediaPlayer.SEEK_CLOSEST,
                            )
                        play(media)
                    }
                    media.setOnCompletionListener {
                        if (token == serial) {
                            val finishedDuration = actualDuration
                            position = finishedDuration
                            release()
                            state = NoteState.FINISHED
                            onPersistPosition?.invoke(0L, finishedDuration)
                            onFinished?.invoke()
                        }
                    }
                    media.setOnErrorListener { _, _, _ ->
                        if (token == serial) fail()
                        true
                    }
                    media.prepareAsync()
                }
            } catch (cancel: CancellationException) {
                if (token == serial) {
                    release()
                    state = NoteState.IDLE
                }
                throw cancel
            } catch (_: Exception) {
                if (token == serial) fail()
            }
        }
    }
}

internal class SwipeExclusionRegistry {
    val rects = mutableMapOf<Any, Rect>()

    fun register(key: Any, bounds: Rect) {
        rects[key] = bounds
    }

    fun unregister(key: Any) {
        rects.remove(key)
    }

    fun contains(windowPoint: Offset): Boolean = rects.values.any { it.contains(windowPoint) }
}

internal val LocalSwipeExclusionRegistry =
    staticCompositionLocalOf<SwipeExclusionRegistry?> { null }

internal const val VOICE_PLAYBACK_POLL_MS = 33L
internal const val VOICE_PLAYBACK_REDUCED_POLL_MS = 200L

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlineVoicePlayer(
    duration: Long,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = defaultMediaMotionEnabled(),
    initialPositionMs: Long = 0L,
    autoPlayTrigger: Int = 0,
    attachmentId: String? = null,
    senderName: String? = null,
    onSaveResumePosition: ((positionMs: Long, durationMs: Long) -> Unit)? = null,
    onCompleted: (() -> Unit)? = null,
    onPlaybackPositionChanged: ((Long) -> Unit)? = null,
    open: suspend () -> ParcelFileDescriptor,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val shared = LocalVoiceNotePlaybackController.current
    if (shared != null && attachmentId != null) {
        HoistedInlineVoicePlayer(
            controller = shared,
            spec =
                HoistedVoiceNoteSpec(
                    attachmentId = attachmentId,
                    senderName = senderName,
                    duration = duration,
                    motionEnabled = motionEnabled,
                    initialPositionMs = initialPositionMs,
                    autoPlayTrigger = autoPlayTrigger,
                ),
            callbacks =
                HoistedVoiceNoteCallbacks(
                    onSaveResumePosition = onSaveResumePosition,
                    onCompleted = onCompleted,
                    onPlaybackPositionChanged = onPlaybackPositionChanged,
                    open = open,
                ),
            modifier = modifier,
        )
        return
    }
    val scope = rememberCoroutineScope()
    val note =
        remember(context, scope) {
            NotePlayback(context.applicationContext, scope, initialPositionMs, duration)
        }
    val latestOpen by rememberUpdatedState(open)
    val latestOnPositionChanged by rememberUpdatedState(onPlaybackPositionChanged)
    val latestOnSaveResume by rememberUpdatedState(onSaveResumePosition)
    val latestOnCompleted by rememberUpdatedState(onCompleted)
    SideEffect {
        note.onPersistPosition = { pos, dur -> latestOnSaveResume?.invoke(pos, dur) }
        note.onFinished = { latestOnCompleted?.invoke() }
    }
    val motionSpecs = remember { MediaMotionSpecs() }
    LaunchedEffect(note.position) { latestOnPositionChanged?.invoke(note.position) }
    LaunchedEffect(autoPlayTrigger) {
        if (
            autoPlayTrigger > 0 &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                note.state != NoteState.PLAYING &&
                note.state != NoteState.LOADING
        ) {
            note.applyInheritedSpeed(NotePlayback.sharedAutoAdvanceSpeed)
            note.activate { latestOpen() }
        }
    }
    DisposableEffect(lifecycle, note) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) note.yieldPlayback()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            note.yieldPlayback()
        }
    }
    LaunchedEffect(note.state, motionEnabled) {
        if (note.state != NoteState.PLAYING) return@LaunchedEffect
        val pollDelayMs =
            if (motionEnabled) VOICE_PLAYBACK_POLL_MS else VOICE_PLAYBACK_REDUCED_POLL_MS
        var lastCheckpointMs = 0L
        while (isActive && note.state == NoteState.PLAYING) {
            note.samplePosition()
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastCheckpointMs >= 3_000L) {
                lastCheckpointMs = nowMs
                val dur = if (note.actualDuration > 0L) note.actualDuration else duration
                latestOnSaveResume?.invoke(note.position, dur)
            }
            delay(pollDelayMs)
        }
    }
    val total = if (note.actualDuration > 0) note.actualDuration else duration.coerceAtLeast(0)
    InlineVoicePlayerContent(
        state = note.state,
        position = note.position,
        total = total,
        speed = note.speed,
        motionEnabled = motionEnabled,
        motionSpecs = motionSpecs,
        modifier = modifier,
        onToggle = {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                note.activate { latestOpen() }
        },
        onSeekFraction = { fraction -> note.seekToFraction(fraction, total) },
        onCycleSpeed = note::cycleSpeed,
    )
}

private data class HoistedVoiceNoteSpec(
    val attachmentId: String,
    val senderName: String?,
    val duration: Long,
    val motionEnabled: Boolean,
    val initialPositionMs: Long,
    val autoPlayTrigger: Int,
)

private data class HoistedVoiceNoteCallbacks(
    val onSaveResumePosition: ((positionMs: Long, durationMs: Long) -> Unit)?,
    val onCompleted: (() -> Unit)?,
    val onPlaybackPositionChanged: ((Long) -> Unit)?,
    val open: suspend () -> ParcelFileDescriptor,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HoistedInlineVoicePlayer(
    controller: VoiceNotePlaybackController,
    spec: HoistedVoiceNoteSpec,
    callbacks: HoistedVoiceNoteCallbacks,
    modifier: Modifier,
) {
    val attachmentId = spec.attachmentId
    val senderName = spec.senderName
    val duration = spec.duration
    val motionEnabled = spec.motionEnabled
    val initialPositionMs = spec.initialPositionMs
    val autoPlayTrigger = spec.autoPlayTrigger
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestOpen by rememberUpdatedState(callbacks.open)
    val latestOnPositionChanged by rememberUpdatedState(callbacks.onPlaybackPositionChanged)
    val latestOnSaveResume by rememberUpdatedState(callbacks.onSaveResumePosition)
    val latestOnCompleted by rememberUpdatedState(callbacks.onCompleted)
    val state = controller.stateFor(attachmentId, initialPositionMs)
    val position = controller.positionFor(attachmentId, initialPositionMs)
    val total = controller.durationFor(attachmentId, duration)
    val speed = controller.speedFor(attachmentId)
    val motionSpecs = remember { MediaMotionSpecs() }
    DisposableEffect(controller, attachmentId) {
        controller.setVisible(attachmentId, true)
        onDispose { controller.setVisible(attachmentId, false) }
    }
    LaunchedEffect(position) { latestOnPositionChanged?.invoke(position) }
    LaunchedEffect(autoPlayTrigger) {
        if (
            autoPlayTrigger > 0 &&
                lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                state != VoiceNotePlayState.PLAYING &&
                state != VoiceNotePlayState.LOADING
        ) {
            controller.toggle(
                attachmentId = attachmentId,
                senderName = senderName,
                initialPositionMs = initialPositionMs,
                durationHintMs = duration,
                onPersistPosition = { pos, dur -> latestOnSaveResume?.invoke(pos, dur) },
                onFinished = { latestOnCompleted?.invoke() },
                open = { latestOpen() },
            )
            controller.applyInheritedSpeed(attachmentId, NotePlayback.sharedAutoAdvanceSpeed)
        }
    }
    val mappedState =
        when (state) {
            VoiceNotePlayState.IDLE -> NoteState.IDLE
            VoiceNotePlayState.LOADING -> NoteState.LOADING
            VoiceNotePlayState.PLAYING -> NoteState.PLAYING
            VoiceNotePlayState.PAUSED -> NoteState.PAUSED
            VoiceNotePlayState.FINISHED -> NoteState.FINISHED
            VoiceNotePlayState.FAILED -> NoteState.FAILED
        }
    InlineVoicePlayerContent(
        state = mappedState,
        position = position,
        total = total,
        speed = speed,
        motionEnabled = motionEnabled,
        motionSpecs = motionSpecs,
        modifier = modifier,
        onToggle = {
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                controller.toggle(
                    attachmentId = attachmentId,
                    senderName = senderName,
                    initialPositionMs = initialPositionMs,
                    durationHintMs = duration,
                    onPersistPosition = { pos, dur -> latestOnSaveResume?.invoke(pos, dur) },
                    onFinished = { latestOnCompleted?.invoke() },
                    open = { latestOpen() },
                )
            }
        },
        onSeekFraction = { fraction -> controller.seekToFraction(attachmentId, fraction, total) },
        onCycleSpeed = controller::cycleSpeed,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InlineVoicePlayerContent(
    state: NoteState,
    position: Long,
    total: Long,
    speed: Float,
    motionEnabled: Boolean,
    motionSpecs: MediaMotionSpecs,
    modifier: Modifier,
    onToggle: () -> Unit,
    onSeekFraction: (Float) -> Boolean,
    onCycleSpeed: () -> Unit,
) {
    val action =
        when (state) {
            NoteState.PLAYING -> R.string.media_pause
            NoteState.FAILED -> R.string.try_again
            else -> R.string.media_open_voice
        }
    val showSpeed =
        VoiceNoteSpeedPolicy.shouldShowControl(
            isPlaying = state == NoteState.PLAYING,
            isPaused = state == NoteState.PAUSED,
        )
    Column(modifier.widthIn(min = 150.dp, max = 216.dp).testTag("inline-voice-player")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onToggle,
                modifier = Modifier.size(48.dp),
                enabled = state != NoteState.LOADING,
            ) {
                if (state == NoteState.LOADING) {
                    val label = stringResource(R.string.media_voice)
                    CircularProgressIndicator(
                        Modifier.size(20.dp).semantics { contentDescription = label },
                        strokeWidth = 2.dp,
                    )
                } else
                    Icon(
                        when (state) {
                            NoteState.PLAYING -> Icons.Outlined.Pause
                            NoteState.FAILED -> Icons.Outlined.Refresh
                            else -> Icons.Outlined.PlayArrow
                        },
                        stringResource(action),
                    )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                VoiceNoteScrubTrack(
                    progress = if (total > 0) (position.toFloat() / total).coerceIn(0f, 1f) else 0f,
                    positionMs = position,
                    totalMs = total,
                    enabled = total > 0L,
                    onSeekFraction = onSeekFraction,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        DateUtils.formatElapsedTime(position / 1000) +
                            " / " +
                            DateUtils.formatElapsedTime(total / 1000),
                        modifier = Modifier.testTag("voice-playback-position"),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    AnimatedVisibility(
                        visible = showSpeed,
                        enter =
                            if (motionEnabled) {
                                fadeIn(motionSpecs.resolveFade(true)) +
                                    scaleIn(
                                        initialScale = 0.92f,
                                        animationSpec = motionSpecs.resolveSnappy(true),
                                    )
                            } else {
                                EnterTransition.None
                            },
                        exit =
                            if (motionEnabled) {
                                fadeOut(motionSpecs.resolveFade(true)) +
                                    scaleOut(
                                        targetScale = 0.92f,
                                        animationSpec = motionSpecs.resolveExitFast(true),
                                    )
                            } else {
                                ExitTransition.None
                            },
                    ) {
                        val speedLabel = VoiceNoteSpeedPolicy.label(speed)
                        val speedDesc =
                            stringResource(R.string.voice_playback_speed_desc, speedLabel)
                        val cycleSpeedAction = stringResource(R.string.voice_playback_speed_action)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier =
                                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("voice-playback-speed")
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = cycleSpeedAction,
                                        onClick = onCycleSpeed,
                                    )
                                    .semantics(mergeDescendants = true) {
                                        contentDescription = speedDesc
                                        customActions =
                                            listOf(
                                                CustomAccessibilityAction(cycleSpeedAction) {
                                                    onCycleSpeed()
                                                    true
                                                }
                                            )
                                    },
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            ) {
                                AnimatedContent(
                                    targetState = speedLabel,
                                    transitionSpec = {
                                        fadeIn(motionSpecs.resolveFade(motionEnabled)) togetherWith
                                            fadeOut(motionSpecs.resolveFade(motionEnabled))
                                    },
                                    label = "voice-note-speed",
                                ) { labelText ->
                                    Text(
                                        text = labelText,
                                        modifier =
                                            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        if (state == NoteState.FAILED)
            Text(
                stringResource(R.string.media_open_error),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelSmall,
            )
    }
}

internal fun clampScrubFraction(raw: Float): Float =
    if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0f

internal fun scrubFractionFromPointerX(pointerX: Float, widthPx: Float, rtl: Boolean): Float {
    if (!widthPx.isFinite() || widthPx <= 0f || !pointerX.isFinite()) return 0f
    val raw = (pointerX / widthPx).coerceIn(0f, 1f)
    return if (rtl) 1f - raw else raw
}

@Composable
private fun VoiceNoteScrubTrack(
    progress: Float,
    enabled: Boolean,
    onSeekFraction: (Float) -> Boolean,
    positionMs: Long = 0L,
    totalMs: Long = 0L,
) {
    val exclusions = LocalSwipeExclusionRegistry.current
    val exclusionKey = remember { Any() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val latestSeek by rememberUpdatedState(onSeekFraction)
    val clampedProgress = clampScrubFraction(progress)
    val scrubLabel = stringResource(R.string.voice_playback_scrub_label)
    val scrubState =
        if (totalMs > 0L) {
            "${DateUtils.formatElapsedTime(positionMs.coerceAtLeast(0L) / 1000)} / " +
                DateUtils.formatElapsedTime(totalMs / 1000)
        } else {
            "${(clampedProgress * 100f).toInt()}%"
        }
    DisposableEffect(exclusions, exclusionKey) {
        onDispose { exclusions?.unregister(exclusionKey) }
    }
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(24.dp)
                .semantics {
                    contentDescription = scrubLabel
                    stateDescription = scrubState
                    progressBarRangeInfo = ProgressBarRangeInfo(clampedProgress, 0f..1f)
                    if (enabled) {
                        setProgress { target -> latestSeek(clampScrubFraction(target)) }
                    }
                }
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        exclusions?.register(exclusionKey, coords.boundsInWindow())
                    }
                }
                .pointerInput(enabled, rtl) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { offset ->
                        latestSeek(scrubFractionFromPointerX(offset.x, size.width.toFloat(), rtl))
                    }
                }
                .pointerInput(enabled, rtl) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        latestSeek(
                            scrubFractionFromPointerX(change.position.x, size.width.toFloat(), rtl)
                        )
                    }
                }
                .testTag("voice-playback-track"),
        contentAlignment = Alignment.Center,
    ) {
        LinearProgressIndicator(
            progress = { clampedProgress },
            modifier = Modifier.fillMaxWidth(),
            trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .18f),
        )
    }
}
