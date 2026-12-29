package co.fallsoft.vipi.media

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private enum class RecordingPhase {
    IDLE,
    TIP,
    HELD,
    LOCKED,
    SAVING,
    PREVIEW,
    SENDING,
}

@Composable
private fun rememberVoiceMicPermissionLauncher(
    context: android.content.Context,
    onDenied: (MediaActionFailure) -> Unit,
): androidx.activity.compose.ManagedActivityResultLauncher<String, Boolean> {
    var showMicSettingsDialog by remember { mutableStateOf(false) }
    if (showMicSettingsDialog) {
        MicPermissionSettingsDialog(
            messageRes = R.string.media_permission,
            onOpenSettings = { openAppDetailsSettings(context) },
            onDismiss = { showMicSettingsDialog = false },
        )
    }
    return rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted
        ->
        if (!granted) {
            if (isMicPermissionPermanentlyDenied(context)) showMicSettingsDialog = true
            onDenied(MediaActionFailure(R.string.media_permission))
        }
    }
}

@Composable
private fun VoiceActionOrbContent(
    phase: RecordingPhase,
    iconColor: androidx.compose.ui.graphics.Color,
) {
    if (phase == RecordingPhase.SENDING) {
        CircularProgressIndicator(Modifier.size(20.dp), color = iconColor, strokeWidth = 2.dp)
    } else {
        Icon(
            when (phase) {
                RecordingPhase.LOCKED,
                RecordingPhase.PREVIEW -> Icons.AutoMirrored.Outlined.Send
                RecordingPhase.TIP -> Icons.Outlined.Lock
                else -> Icons.Outlined.Mic
            },
            null,
            tint = iconColor,
        )
    }
}

private fun initialRecordingPhase(clip: AttachmentManifest?, restoring: Any?): RecordingPhase =
    when {
        clip != null -> RecordingPhase.PREVIEW
        restoring != null -> RecordingPhase.SAVING
        else -> RecordingPhase.IDLE
    }

@Composable
private fun ObserveHandsFreeVoiceRequest(
    drafts: VoiceDrafts,
    peer: UUID,
    enabled: Boolean,
    phase: RecordingPhase,
    onStartLocked: () -> Unit,
) {
    LaunchedEffect(drafts.handsFreeRequestToken, drafts.handsFreeRequestPeer, enabled) {
        if (drafts.handsFreeRequestPeer == peer && enabled) {
            drafts.consumeHandsFree(peer)
            if (phase in setOf(RecordingPhase.IDLE, RecordingPhase.TIP)) onStartLocked()
        }
    }
}

@Composable
internal fun VoiceComposer(
    drafts: VoiceDrafts,
    peer: UUID,
    enabled: Boolean,
    checkPeer: suspend () -> Unit,
    send: suspend (AttachmentManifest, () -> Unit) -> Unit,
    onActive: (Boolean) -> Unit,
    onError: (Exception) -> Unit,
    motionEnabled: Boolean = defaultMediaMotionEnabled(),
    motionSpecs: MediaMotionSpecs = MediaMotionSpecs(),
    haptics: VoiceRecorderHaptics = remember { VoiceRecorderHaptics() },
    transcriptLanguages: List<String> = emptyList(),
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val activeChanged by rememberUpdatedState(onActive)
    val report by rememberUpdatedState(onError)
    val checkLatest by rememberUpdatedState(checkPeer)
    val sendLatest by rememberUpdatedState(send)
    val mic = remember(drafts, peer) { MicCapture(context, drafts.repository.account) }
    val restoring = remember(drafts, peer) { drafts.pending(peer) }
    var clip by remember(drafts, peer) { mutableStateOf(drafts.current(peer)) }
    var phase by remember(drafts, peer) { mutableStateOf(initialRecordingPhase(clip, restoring)) }
    var gestureGeneration by remember { mutableIntStateOf(0) }
    var duration by remember { mutableLongStateOf(clip?.durationMillis ?: 0L) }
    var sending by remember { mutableStateOf<Job?>(null) }
    val waveform = remember { VoiceWaveformBuffer() }
    var dragHorizontalPx by remember { mutableFloatStateOf(0f) }
    var dragUpwardPx by remember { mutableFloatStateOf(0f) }
    fun show(next: RecordingPhase) {
        if (next != RecordingPhase.HELD) {
            dragHorizontalPx = 0f
            dragUpwardPx = 0f
        }
        phase = next
        activeChanged(next != RecordingPhase.IDLE)
    }
    fun review(item: AttachmentManifest) {
        clip = item
        duration = requireNotNull(item.durationMillis)
        show(RecordingPhase.PREVIEW)
    }
    LaunchedEffect(drafts, peer) {
        activeChanged(phase != RecordingPhase.IDLE)
        try {
            restoring?.let { review(it.await()) }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            show(RecordingPhase.IDLE)
            report(error)
        }
    }
    fun discard() {
        if (phase == RecordingPhase.SAVING) return
        if (phase in setOf(RecordingPhase.HELD, RecordingPhase.LOCKED, RecordingPhase.PREVIEW)) {
            haptics.onDiscard(view)
        }
        gestureGeneration++
        sending?.cancel()
        sending = null
        mic.finish(false)
        try {
            clip?.let { drafts.discard(peer, it) }
            clip = null
            waveform.clear()
            show(RecordingPhase.IDLE)
        } catch (error: Exception) {
            report(error)
        }
    }
    fun dispatch() {
        val item = clip ?: return
        if (phase != RecordingPhase.PREVIEW || !enabled) return
        val issued = gestureGeneration
        show(RecordingPhase.SENDING)
        sending =
            scope.launch(Dispatchers.Main.immediate) {
                try {
                    checkLatest()
                    currentCoroutineContext().ensureActive()
                    check(
                        gestureGeneration == issued &&
                            phase == RecordingPhase.SENDING &&
                            clip == item &&
                            view.hasWindowFocus() &&
                            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    )
                    sendLatest(item) {
                        clip = null
                        sending = null
                        show(RecordingPhase.IDLE)
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    if (clip == item) {
                        show(RecordingPhase.PREVIEW)
                        report(error)
                    }
                }
            }
    }
    fun stop(sendImmediately: Boolean) {
        if (phase != RecordingPhase.HELD && phase != RecordingPhase.LOCKED) return
        duration = SystemClock.elapsedRealtime() - mic.startedAt
        val capturedWaveform = mic.consumeRecordedWaveform()
        val path = mic.finish(duration >= 350)
        if (path == null) {
            show(if (duration < 350 && sendImmediately) RecordingPhase.TIP else RecordingPhase.IDLE)
            if (duration >= 350) report(MediaActionFailure(R.string.media_recorder_error))
            return
        }
        val generation = gestureGeneration
        show(RecordingPhase.SAVING)
        val save =
            try {
                drafts.save(
                    peer = peer,
                    recording = path,
                    context = context.applicationContext,
                    candidateLanguageCodes = transcriptLanguages,
                )
            } catch (error: Exception) {
                path.delete()
                show(RecordingPhase.IDLE)
                report(error)
                return
            }
        scope.launch {
            try {
                val saved = save.await()
                if (capturedWaveform.isNotEmpty()) {
                    VoiceWaveformCache.put(saved.id.toString(), capturedWaveform)
                }
                review(saved)
                if (
                    sendImmediately &&
                        gestureGeneration == generation &&
                        view.hasWindowFocus() &&
                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                )
                    dispatch()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                show(RecordingPhase.IDLE)
                report(error)
            }
        }
    }
    fun interrupt() {
        gestureGeneration++
        if (phase == RecordingPhase.HELD || phase == RecordingPhase.LOCKED) stop(false)
        else if (phase == RecordingPhase.SENDING) {
            sending?.cancel()
            sending = null
            if (clip != null) show(RecordingPhase.PREVIEW)
        } else if (phase == RecordingPhase.TIP) show(RecordingPhase.IDLE)
    }
    val permission = rememberVoiceMicPermissionLauncher(context) { report(it) }
    fun permitted(): Boolean {
        if (!enabled || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return false
        if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
            return true
        permission.launch(Manifest.permission.RECORD_AUDIO)
        return false
    }
    fun begin(locked: Boolean) {
        if (phase !in setOf(RecordingPhase.IDLE, RecordingPhase.TIP) || !permitted()) return
        try {
            stopInlineVoicePlayback()
            mic.start(
                onLimit = { stop(false) },
                onFailure = {
                    interrupt()
                    report(MediaActionFailure(R.string.media_recorder_error))
                },
            )
            duration = 0
            waveform.clear()
            haptics.onRecordStart(view)
            show(if (locked) RecordingPhase.LOCKED else RecordingPhase.HELD)
        } catch (_: Exception) {
            discard()
            report(MediaActionFailure(R.string.media_recorder_error))
        }
    }
    LaunchedEffect(enabled) { if (!enabled) interrupt() }
    ObserveHandsFreeVoiceRequest(drafts, peer, enabled, phase) { begin(locked = true) }
    DisposableEffect(lifecycle, view) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) interrupt()
        }
        val focus =
            android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused ->
                if (!focused) interrupt()
            }
        view.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (view.viewTreeObserver.isAlive)
                view.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
            interrupt()
            activeChanged(false)
        }
    }
    BackHandler(
        enabled =
            phase == RecordingPhase.HELD ||
                phase == RecordingPhase.LOCKED ||
                phase == RecordingPhase.TIP
    ) {
        interrupt()
    }
    val live = phase == RecordingPhase.HELD || phase == RecordingPhase.LOCKED
    LaunchedEffect(live, motionEnabled) {
        if (!live) return@LaunchedEffect
        var tick = 0
        while (isActive) {
            duration = SystemClock.elapsedRealtime() - mic.startedAt
            val amplitude = mic.amplitude()
            if (tick % 3 == 0) {
                waveform.pushSample(amplitude, motionEnabled)
            } else {
                waveform.refineLatest(amplitude)
            }
            waveform.stepSmoothing(motionEnabled)
            tick++
            delay(32)
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val cancelThresholdPx = with(density) { VOICE_CANCEL_THRESHOLD_DP.dp.toPx() }
    val lockThresholdPx = with(density) { VOICE_LOCK_THRESHOLD_DP.dp.toPx() }
    val gestureProgress =
        if (phase == RecordingPhase.HELD) {
            computeVoiceGestureProgress(
                horizontalPx = dragHorizontalPx,
                upwardPx = dragUpwardPx,
                cancelThresholdPx = cancelThresholdPx,
                lockThresholdPx = lockThresholdPx,
            )
        } else {
            VoiceGestureProgress(0f, 0f, shouldCancel = false, shouldLock = false)
        }
    val anchor =
        when (phase) {
            RecordingPhase.LOCKED,
            RecordingPhase.PREVIEW -> R.string.voice_send_recording
            RecordingPhase.TIP -> R.string.voice_handsfree
            else -> R.string.media_record
        }
    val label = stringResource(anchor)
    fun activate() {
        when (phase) {
            RecordingPhase.IDLE,
            RecordingPhase.TIP -> begin(true)
            RecordingPhase.LOCKED -> stop(true)
            RecordingPhase.PREVIEW -> dispatch()
            else -> Unit
        }
    }
    val clock = android.text.format.DateUtils.formatElapsedTime(duration / 1000)
    Row(
        if (phase == RecordingPhase.IDLE) Modifier
        else Modifier.fillMaxWidth().testTag("voice-composer-active"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (phase != RecordingPhase.IDLE) {
            val trashScale = 1f + 0.18f * gestureProgress.cancelProgress
            val trashTint by
                animateColorAsState(
                    targetValue =
                        if (gestureProgress.cancelProgress >= 0.6f) MaterialTheme.colorScheme.error
                        else LocalContentColor.current,
                    animationSpec = motionSpecs.resolveFadeColor(motionEnabled),
                    label = "VoiceTrashTint",
                )
            IconButton(
                onClick = ::discard,
                enabled = phase != RecordingPhase.SAVING,
                modifier =
                    Modifier.graphicsLayer {
                            scaleX = trashScale
                            scaleY = trashScale
                        }
                        .testTag("voice-discard"),
            ) {
                Icon(
                    if (phase == RecordingPhase.TIP) Icons.Outlined.Close
                    else Icons.Outlined.DeleteOutline,
                    stringResource(
                        if (phase == RecordingPhase.TIP) R.string.photo_close
                        else R.string.voice_discard
                    ),
                    tint = trashTint,
                )
            }
            Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
                when (phase) {
                    RecordingPhase.HELD,
                    RecordingPhase.LOCKED -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                if (phase == RecordingPhase.LOCKED) Icons.Outlined.Lock
                                else Icons.Outlined.Mic,
                                stringResource(R.string.media_recording),
                                Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Text(clock, style = MaterialTheme.typography.labelLarge)
                            VoiceLevels(waveform.displayed, Modifier.weight(1f))
                        }
                        val cancelShiftPx = with(density) { 20.dp.toPx() }
                        Row(
                            modifier =
                                if (phase == RecordingPhase.HELD) {
                                    Modifier.graphicsLayer {
                                        translationX =
                                            (if (rtl) 1 else -1) *
                                                gestureProgress.cancelProgress *
                                                cancelShiftPx
                                        alpha =
                                            (1f - gestureProgress.cancelProgress * 0.85f).coerceIn(
                                                0.15f,
                                                1f,
                                            )
                                    }
                                } else Modifier,
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (phase == RecordingPhase.HELD) {
                                Icon(
                                    Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                            Text(
                                stringResource(
                                    if (phase == RecordingPhase.LOCKED) R.string.voice_locked
                                    else R.string.voice_gestures
                                ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    RecordingPhase.TIP ->
                        Text(
                            stringResource(R.string.voice_tap_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    RecordingPhase.PREVIEW ->
                        clip?.let { item ->
                            key(item.id) {
                                InlineVoicePlayer(
                                    duration = duration,
                                    motionEnabled = motionEnabled,
                                    attachmentId = item.id.toString(),
                                ) {
                                    drafts.open(item)
                                }
                            }
                        }
                    RecordingPhase.SAVING ->
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    RecordingPhase.SENDING ->
                        Text(
                            stringResource(R.string.photo_sending),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    else -> Unit
                }
            }
        }
        if (phase == RecordingPhase.LOCKED) {
            IconButton(
                onClick = { stop(false) },
                modifier = Modifier.size(48.dp).testTag("voice-stop"),
            ) {
                Icon(Icons.Outlined.Stop, stringResource(R.string.media_stop))
            }
        }
        val actionEnabled =
            enabled && phase != RecordingPhase.SAVING && phase != RecordingPhase.SENDING
        val sendAction = phase == RecordingPhase.LOCKED || phase == RecordingPhase.PREVIEW
        val activeColor =
            if (sendAction) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.secondaryContainer
        val iconColor =
            if (sendAction) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSecondaryContainer
        val orbScale by
            animateFloatAsState(
                targetValue = if (phase == RecordingPhase.HELD) VOICE_HOLD_ORB_SCALE else 1f,
                animationSpec = motionSpecs.resolveSnappy(motionEnabled),
                label = "VoiceOrbHoldScale",
            )
        val haloSample =
            rememberVoiceHaloSample(
                active = phase == RecordingPhase.HELD,
                motionEnabled = motionEnabled,
            )
        val haloColor = MaterialTheme.colorScheme.primary
        val orbMaxShiftX = with(density) { 18.dp.toPx() }
        val orbMaxShiftY = with(density) { 10.dp.toPx() }
        val orbShiftX =
            if (phase == RecordingPhase.HELD) {
                (if (rtl) 1 else -1) * gestureProgress.cancelProgress * orbMaxShiftX
            } else 0f
        val orbShiftY =
            if (phase == RecordingPhase.HELD) {
                -gestureProgress.lockProgress * orbMaxShiftY
            } else 0f
        Box(
            Modifier.size(48.dp)
                .testTag("voice-action")
                .semantics {
                    role = Role.Button
                    contentDescription = label
                    if (!actionEnabled) disabled()
                    onClick(label) {
                        if (actionEnabled) activate()
                        actionEnabled
                    }
                }
                .onKeyEvent { event ->
                    val activation =
                        event.key in
                            setOf(Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.DirectionCenter)
                    if (activation && actionEnabled && event.type == KeyEventType.KeyUp) activate()
                    activation && actionEnabled
                }
                .focusable(actionEnabled)
                .pointerInput(enabled, rtl) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        if (phase != RecordingPhase.IDLE) {
                            if (waitForUpOrCancellation() != null) activate()
                            return@awaitEachGesture
                        }
                        if (!permitted()) return@awaitEachGesture
                        // Match the physical finger's clock, including when the view is otherwise
                        // idle.
                        val generation = gestureGeneration
                        val startRecording = Runnable {
                            if (generation == gestureGeneration && view.hasWindowFocus())
                                begin(false)
                        }
                        view.postDelayed(startRecording, 220L)
                        try {
                            while (
                                generation == gestureGeneration &&
                                    (phase == RecordingPhase.IDLE || phase == RecordingPhase.HELD)
                            ) {
                                val event = awaitPointerEvent()
                                if (generation != gestureGeneration) break
                                val change = event.changes.singleOrNull { it.id == down.id }
                                if (change == null || change.isConsumed || event.changes.size > 1) {
                                    interrupt()
                                    break
                                }
                                val horizontal =
                                    (change.position.x - down.position.x) * (if (rtl) -1 else 1)
                                val upward = down.position.y - change.position.y
                                dragHorizontalPx = horizontal
                                dragUpwardPx = upward
                                change.consume()
                                val progress =
                                    computeVoiceGestureProgress(
                                        horizontalPx = horizontal,
                                        upwardPx = upward,
                                        cancelThresholdPx = cancelThresholdPx,
                                        lockThresholdPx = lockThresholdPx,
                                    )
                                if (progress.shouldCancel) {
                                    discard()
                                    break
                                }
                                if (phase == RecordingPhase.HELD && progress.shouldLock) {
                                    haptics.onLockSnap(view)
                                    show(RecordingPhase.LOCKED)
                                    break
                                }
                                if (!change.pressed) {
                                    if (phase == RecordingPhase.HELD) stop(true)
                                    else show(RecordingPhase.TIP)
                                    break
                                }
                            }
                        } finally {
                            view.removeCallbacks(startRecording)
                            dragHorizontalPx = 0f
                            dragUpwardPx = 0f
                            if (phase == RecordingPhase.HELD) interrupt()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            VoiceRisingLockBadge(
                visible = phase == RecordingPhase.HELD,
                lockProgress = gestureProgress.lockProgress,
                motionEnabled = motionEnabled,
                motionSpecs = motionSpecs,
            )
            Box(
                Modifier.matchParentSize()
                    .graphicsLayer {
                        translationX = orbShiftX
                        translationY = orbShiftY
                        scaleX = orbScale
                        scaleY = orbScale
                    }
                    .drawBehind {
                        if (haloSample.alpha > 0f) {
                            drawCircle(
                                color = haloColor.copy(alpha = haloSample.alpha),
                                radius = (size.minDimension / 2f) * haloSample.scale,
                            )
                        }
                    }
                    .clip(CircleShape)
                    .background(activeColor),
                contentAlignment = Alignment.Center,
            ) {
                VoiceActionOrbContent(phase = phase, iconColor = iconColor)
            }
        }
    }
}
