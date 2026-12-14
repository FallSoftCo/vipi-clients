package co.fallsoft.vipi.media

import android.content.Context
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Stop speech from the active note before a new microphone capture starts. */
internal fun stopInlineVoicePlayback() {
    NotePlayback.stopCurrent()
}

private enum class NoteState {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    FINISHED,
    FAILED,
}

/** Only the current row owns a decoder or requests audio focus. All callbacks run on main. */
private class NotePlayback(context: Context, private val scope: CoroutineScope) {
    companion object {
        private var active: NotePlayback? = null

        fun stopCurrent() {
            active?.yieldPlayback()
        }
    }

    var state by mutableStateOf(NoteState.IDLE)
        private set

    var position by mutableLongStateOf(0L)
        private set

    var actualDuration by mutableLongStateOf(0L)
        private set

    var speed by mutableFloatStateOf(VoiceNoteSpeedPolicy.SPEED_NORMAL)
        private set

    private var appliedSpeed: Float = VoiceNoteSpeedPolicy.SPEED_NORMAL

    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes =
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    private val focus =
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener { if (it < 0) yieldPlayback() }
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
        val current = player
        if (current != null && state == NoteState.PLAYING) {
            applySpeedIfPlaying(current, next)
        }
    }

    private fun release() {
        serial++
        opening?.cancel()
        opening = null
        player?.release()
        player = null
        appliedSpeed = VoiceNoteSpeedPolicy.SPEED_NORMAL
        audio.abandonAudioFocusRequest(focus)
        if (active === this) active = null
    }

    fun yieldPlayback() {
        if (state == NoteState.PLAYING) {
            samplePosition()
            state = NoteState.PAUSED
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
        try {
            if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                fail()
                return
            }
            media.start()
            applySpeedIfPlaying(media, speed)
            state = NoteState.PLAYING
        } catch (_: IllegalStateException) {
            fail()
        }
    }

    fun activate(open: suspend () -> ParcelFileDescriptor) {
        if (state == NoteState.LOADING) return
        if (state == NoteState.PLAYING) {
            samplePosition()
            player?.pause()
            state = NoteState.PAUSED
            audio.abandonAudioFocusRequest(focus)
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
                            position = actualDuration
                            release()
                            state = NoteState.FINISHED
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

internal const val VOICE_PLAYBACK_POLL_MS = 33L
internal const val VOICE_PLAYBACK_REDUCED_POLL_MS = 200L

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InlineVoicePlayer(
    duration: Long,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = defaultMediaMotionEnabled(),
    onPlaybackPositionChanged: ((Long) -> Unit)? = null,
    open: suspend () -> ParcelFileDescriptor,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    val note = remember(context, scope) { NotePlayback(context.applicationContext, scope) }
    val latestOpen by rememberUpdatedState(open)
    val latestOnPositionChanged by rememberUpdatedState(onPlaybackPositionChanged)
    val motionSpecs = remember { MediaMotionSpecs() }
    LaunchedEffect(note.position) { latestOnPositionChanged?.invoke(note.position) }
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
        while (isActive && note.state == NoteState.PLAYING) {
            note.samplePosition()
            delay(pollDelayMs)
        }
    }
    val total = if (note.actualDuration > 0) note.actualDuration else duration.coerceAtLeast(0)
    val action =
        when (note.state) {
            NoteState.PLAYING -> R.string.media_pause
            NoteState.FAILED -> R.string.try_again
            else -> R.string.media_open_voice
        }
    val showSpeed =
        VoiceNoteSpeedPolicy.shouldShowControl(
            isPlaying = note.state == NoteState.PLAYING,
            isPaused = note.state == NoteState.PAUSED,
        )
    Column(modifier.widthIn(min = 150.dp, max = 216.dp).testTag("inline-voice-player")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
                        note.activate { latestOpen() }
                },
                modifier = Modifier.size(48.dp),
                enabled = note.state != NoteState.LOADING,
            ) {
                if (note.state == NoteState.LOADING) {
                    val label = stringResource(R.string.media_voice)
                    CircularProgressIndicator(
                        Modifier.size(20.dp).semantics { contentDescription = label },
                        strokeWidth = 2.dp,
                    )
                } else
                    Icon(
                        when (note.state) {
                            NoteState.PLAYING -> Icons.Outlined.Pause
                            NoteState.FAILED -> Icons.Outlined.Refresh
                            else -> Icons.Outlined.PlayArrow
                        },
                        stringResource(action),
                    )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LinearProgressIndicator(
                    progress = {
                        if (total > 0) (note.position.toFloat() / total).coerceIn(0f, 1f) else 0f
                    },
                    modifier = Modifier.fillMaxWidth().testTag("voice-playback-track"),
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .18f),
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        DateUtils.formatElapsedTime(note.position / 1000) +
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
                        val speedLabel = VoiceNoteSpeedPolicy.label(note.speed)
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                            modifier =
                                Modifier.testTag("voice-playback-speed")
                                    .pointerInput(note) { detectTapGestures { note.cycleSpeed() } }
                                    .semantics(mergeDescendants = true) {
                                        role = Role.Button
                                        contentDescription = "Playback speed $speedLabel"
                                        customActions =
                                            listOf(
                                                CustomAccessibilityAction("Cycle playback speed") {
                                                    note.cycleSpeed()
                                                    true
                                                }
                                            )
                                    },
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
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (note.state == NoteState.FAILED)
            Text(
                stringResource(R.string.media_open_error),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.labelSmall,
            )
    }
}
