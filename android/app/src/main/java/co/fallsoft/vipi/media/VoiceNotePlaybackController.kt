package co.fallsoft.vipi.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.transport.CallAudioArbitration
import co.fallsoft.vipi.transport.MediaAudioHandoff
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hardware adapter for proximity-sensor earpiece routing during voice-note playback. */
internal interface VoiceNoteProximityAdapter {
    val hasProximitySensor: Boolean

    fun hasExternalAudioOutput(): Boolean

    fun startMonitoring(onNearChanged: (Boolean) -> Unit)

    fun stopMonitoring()

    fun applyRoute(earpiece: Boolean)
}

/**
 * Production Android proximity adapter using [Sensor.TYPE_PROXIMITY],
 * [PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK], and [AudioManager] earpiece routing while
 * respecting connected Bluetooth/wired headsets.
 */
internal class SystemVoiceNoteProximityAdapter(context: Context) : VoiceNoteProximityAdapter {
    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val sensors = appContext.getSystemService(SensorManager::class.java)
    private val power = appContext.getSystemService(PowerManager::class.java)
    private val proximitySensor: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
    private var wakeLock: PowerManager.WakeLock? = null
    private var listener: SensorEventListener? = null
    private var routedEarpiece = false
    private var priorSpeakerphoneOn = false

    override val hasProximitySensor: Boolean
        get() = proximitySensor != null

    override fun hasExternalAudioOutput(): Boolean {
        val manager = audio ?: return false
        return runCatching {
                manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { info ->
                    info.type in EXTERNAL_DEVICE_TYPES
                }
            }
            .getOrDefault(false)
    }

    override fun startMonitoring(onNearChanged: (Boolean) -> Unit) {
        val sensor = proximitySensor ?: return
        val manager = sensors ?: return
        if (listener != null) return
        val threshold = min(sensor.maximumRange, 5f)
        val callback =
            object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    val value = event?.values?.firstOrNull() ?: return
                    onNearChanged(value < threshold)
                }

                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
            }
        val registered = runCatching {
            manager.registerListener(callback, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        }
            .getOrDefault(false)
        if (registered) listener = callback
    }

    override fun stopMonitoring() {
        listener?.let { active ->
            runCatching { sensors?.unregisterListener(active) }
            listener = null
        }
        applyRoute(earpiece = false)
    }

    @Suppress("DEPRECATION")
    override fun applyRoute(earpiece: Boolean) {
        val manager = audio ?: return
        applyVoiceNoteRouteGuarded(
            earpiece = earpiece,
            wasRoutedEarpiece = routedEarpiece,
            voiceCallActive = CallAudioArbitration.isVoiceCallActive,
            onEnterEarpiece = {
                routedEarpiece = true
                runCatching {
                    manager.mode = AudioManager.MODE_IN_COMMUNICATION
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val earpieceDevice =
                            manager.availableCommunicationDevices.firstOrNull {
                                it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                            }
                        if (earpieceDevice != null) {
                            manager.setCommunicationDevice(earpieceDevice)
                        }
                    } else {
                        priorSpeakerphoneOn = manager.isSpeakerphoneOn
                        manager.isSpeakerphoneOn = false
                    }
                }
            },
            onExitEarpiece = {
                routedEarpiece = false
                runCatching {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        manager.clearCommunicationDevice()
                    } else {
                        manager.isSpeakerphoneOn = priorSpeakerphoneOn
                    }
                    manager.mode = AudioManager.MODE_NORMAL
                }
            },
            onResetFlagOnly = { routedEarpiece = false },
            onAcquireWakeLock = ::acquireProximityWakeLock,
            onReleaseWakeLock = ::releaseProximityWakeLock,
        )
    }

    private fun acquireProximityWakeLock() {
        val pm = power ?: return
        if (!pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK)) {
            return
        }
        val lock =
            wakeLock
                ?: pm.newWakeLock(
                        PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                        "vipi:voice-note-proximity",
                    )
                    .also { wakeLock = it }
        if (!lock.isHeld) {
            runCatching { lock.acquire(MAX_WAKE_LOCK_MS) }
        }
    }

    private fun releaseProximityWakeLock() {
        val lock = wakeLock ?: return
        if (lock.isHeld) {
            runCatching {
                lock.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
            }
        }
    }

    private companion object {
        const val MAX_WAKE_LOCK_MS = 30L * 60L * 1000L
        val EXTERNAL_DEVICE_TYPES =
            setOf(
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_DEVICE,
                AudioDeviceInfo.TYPE_HEARING_AID,
            )
    }
}

internal fun applyVoiceNoteRouteGuarded(
    earpiece: Boolean,
    wasRoutedEarpiece: Boolean,
    voiceCallActive: Boolean,
    onEnterEarpiece: () -> Unit,
    onExitEarpiece: () -> Unit,
    onResetFlagOnly: () -> Unit,
    onAcquireWakeLock: () -> Unit,
    onReleaseWakeLock: () -> Unit,
) {
    // Never let voice-note proximity routing or teardown clobber an active WebRTC call's audio
    // mode back to MODE_NORMAL; still release the proximity wake lock so the screen stays usable.
    if (voiceCallActive) {
        onReleaseWakeLock()
        if (wasRoutedEarpiece) onResetFlagOnly()
        return
    }
    if (earpiece) {
        if (!wasRoutedEarpiece) onEnterEarpiece()
        onAcquireWakeLock()
    } else {
        onReleaseWakeLock()
        if (wasRoutedEarpiece) onExitEarpiece()
    }
}

internal fun canSeekVoiceAttachment(
    activeAttachmentId: String?,
    targetAttachmentId: String,
    totalDurationMs: Long,
): Boolean =
    activeAttachmentId != null && activeAttachmentId == targetAttachmentId && totalDurationMs > 0L

internal enum class VoiceNotePlayState {
    IDLE,
    LOADING,
    PLAYING,
    PAUSED,
    FINISHED,
    FAILED,
}

/**
 * Conversation-scoped voice-note playback controller that survives `LazyColumn` row recycling,
 * drives the pinned mini-player bar when the playing bubble scrolls off-screen, and routes active
 * playback to the earpiece via [VoiceNoteProximityAdapter] when held to the ear.
 */
internal class VoiceNotePlaybackController(
    context: Context,
    private val scope: CoroutineScope,
    private val proximityAdapter: VoiceNoteProximityAdapter =
        SystemVoiceNoteProximityAdapter(context),
) {
    companion object {
        @Volatile private var activeController: VoiceNotePlaybackController? = null

        fun stopCurrent() {
            activeController?.pauseAndRelease()
        }

        fun stopAndClearCurrent() {
            val target = activeController ?: return
            activeController = null
            val mainLooper = runCatching { android.os.Looper.getMainLooper() }.getOrNull()
            if (mainLooper == null || android.os.Looper.myLooper() == mainLooper) {
                target.stopAndClear(persistPosition = false)
            } else {
                val latch = java.util.concurrent.CountDownLatch(1)
                val posted =
                    android.os.Handler(mainLooper).post {
                        try {
                            target.stopAndClear(persistPosition = false)
                        } finally {
                            latch.countDown()
                        }
                    }
                if (posted) {
                    runCatching { latch.await(2L, java.util.concurrent.TimeUnit.SECONDS) }
                } else {
                    target.stopAndClear(persistPosition = false)
                }
            }
        }
    }

    var activeAttachmentId by mutableStateOf<String?>(null)
        private set

    var activeSenderName by mutableStateOf<String?>(null)
        private set

    var state by mutableStateOf(VoiceNotePlayState.IDLE)
        private set

    var positionMs by mutableLongStateOf(0L)
        private set

    var actualDurationMs by mutableLongStateOf(0L)
        private set

    var expectedDurationMs by mutableLongStateOf(0L)
        private set

    var speed by mutableFloatStateOf(VoiceNoteSpeedPolicy.SPEED_NORMAL)
        private set

    var isEarpieceRouted by mutableStateOf(false)
        private set

    var isProximityMonitoringActive by mutableStateOf(false)
        private set

    private val visibleIds = mutableStateSetOf<String>()

    val shouldShowMiniPlayer: Boolean
        get() {
            val activeId = activeAttachmentId ?: return false
            if (activeId in visibleIds) return false
            return state == VoiceNotePlayState.LOADING ||
                state == VoiceNotePlayState.PLAYING ||
                state == VoiceNotePlayState.PAUSED
        }

    val effectiveDurationMs: Long
        get() =
            if (actualDurationMs > 0L) actualDurationMs else expectedDurationMs.coerceAtLeast(0L)

    private val appContext = context.applicationContext
    private val audio = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var noisyRegistered = false
    private val noisyReceiver =
        object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                    pauseAndRelease()
                }
            }
        }
    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (change < 0) pauseAndRelease()
    }
    private var currentFocus: AudioFocusRequest? = null
    private var player: MediaPlayer? = null
    private var opening: Job? = null
    private var serial = 0
    private var appliedSpeed: Float = VoiceNoteSpeedPolicy.SPEED_NORMAL
    private var activeOpen: (suspend () -> ParcelFileDescriptor)? = null
    private var activePersistPosition: ((Long, Long) -> Unit)? = null
    private var activeOnFinished: (() -> Unit)? = null

    fun setVisible(attachmentId: String, visible: Boolean) {
        if (visible) visibleIds.add(attachmentId) else visibleIds.remove(attachmentId)
    }

    fun isActive(attachmentId: String): Boolean = activeAttachmentId == attachmentId

    fun stateFor(attachmentId: String, initialPositionMs: Long): VoiceNotePlayState =
        if (activeAttachmentId == attachmentId) state
        else if (initialPositionMs > 0L) VoiceNotePlayState.PAUSED else VoiceNotePlayState.IDLE

    fun positionFor(attachmentId: String, initialPositionMs: Long): Long =
        if (activeAttachmentId == attachmentId) positionMs else initialPositionMs.coerceAtLeast(0L)

    fun durationFor(attachmentId: String, fallbackDurationMs: Long): Long =
        if (activeAttachmentId == attachmentId && actualDurationMs > 0L) actualDurationMs
        else fallbackDurationMs.coerceAtLeast(0L)

    fun speedFor(attachmentId: String): Float =
        if (activeAttachmentId == attachmentId) speed else VoiceNoteSpeedPolicy.SPEED_NORMAL

    fun samplePosition() {
        val current = player ?: return
        if (state == VoiceNotePlayState.PLAYING && actualDurationMs > 0L) {
            positionMs = current.currentPosition.toLong().coerceIn(0L, actualDurationMs)
        }
    }

    fun toggle(
        attachmentId: String,
        senderName: String?,
        initialPositionMs: Long,
        durationHintMs: Long,
        onPersistPosition: ((Long, Long) -> Unit)?,
        onFinished: (() -> Unit)?,
        open: suspend () -> ParcelFileDescriptor,
    ) {
        if (CallAudioArbitration.isVoiceCallActive) {
            pauseAndRelease()
            return
        }
        if (activeAttachmentId == attachmentId) {
            activeSenderName = senderName
            activePersistPosition = onPersistPosition
            activeOnFinished = onFinished
            activeOpen = open
            if (state == VoiceNotePlayState.LOADING) return
            if (state == VoiceNotePlayState.PLAYING) {
                pausePlayback()
                return
            }
            if (state == VoiceNotePlayState.FINISHED) positionMs = 0L
            player?.let {
                playMedia(it, earpiece = isEarpieceRouted)
                return
            }
            startOpening(open, startAtMs = positionMs, earpiece = false)
            return
        }
        // Switching to a different voice note cleanly yields the previous one.
        stopAndClear()
        activeController = this
        activeAttachmentId = attachmentId
        activeSenderName = senderName
        expectedDurationMs = durationHintMs.coerceAtLeast(0L)
        actualDurationMs = 0L
        positionMs = initialPositionMs.coerceAtLeast(0L)
        speed = VoiceNoteSpeedPolicy.SPEED_NORMAL
        activeOpen = open
        activePersistPosition = onPersistPosition
        activeOnFinished = onFinished
        startOpening(open, startAtMs = positionMs, earpiece = false)
    }

    fun toggleActive() {
        val open = activeOpen ?: return
        val id = activeAttachmentId ?: return
        toggle(
            attachmentId = id,
            senderName = activeSenderName,
            initialPositionMs = positionMs,
            durationHintMs = expectedDurationMs,
            onPersistPosition = activePersistPosition,
            onFinished = activeOnFinished,
            open = open,
        )
    }

    fun cycleSpeed() {
        val next = VoiceNoteSpeedPolicy.nextSpeed(speed)
        speed = next
        NotePlayback.sharedAutoAdvanceSpeed = next
        val current = player
        if (current != null && state == VoiceNotePlayState.PLAYING) {
            applySpeedIfPlaying(current, next)
        }
    }

    fun applyInheritedSpeed(attachmentId: String, targetSpeed: Float) {
        if (activeAttachmentId == attachmentId) {
            speed = targetSpeed
            player
                ?.takeIf { state == VoiceNotePlayState.PLAYING }
                ?.let {
                    applySpeedIfPlaying(it, targetSpeed)
                }
        }
    }

    fun seekToFraction(attachmentId: String, fraction: Float, fallbackDurationMs: Long): Boolean {
        val total = effectiveDurationMs.takeIf { it > 0L } ?: fallbackDurationMs.coerceAtLeast(0L)
        if (!canSeekVoiceAttachment(activeAttachmentId, attachmentId, total)) return false
        val targetMs = (total * fraction.coerceIn(0f, 1f)).toLong().coerceIn(0L, total)
        positionMs = targetMs
        runCatching { player?.seekTo(targetMs, MediaPlayer.SEEK_CLOSEST) }
        activePersistPosition?.invoke(targetMs, total)
        return true
    }

    fun persistCheckpoint() {
        if (state == VoiceNotePlayState.PLAYING) {
            samplePosition()
            activePersistPosition?.invoke(positionMs, effectiveDurationMs)
        }
    }

    /** Called by [proximityAdapter] or unit tests when proximity sensor transitions near/far. */
    fun handleProximityChanged(near: Boolean) {
        if (state != VoiceNotePlayState.PLAYING) {
            if (isEarpieceRouted) {
                isEarpieceRouted = false
                proximityAdapter.applyRoute(earpiece = false)
            }
            return
        }
        val shouldUseEarpiece = near && !proximityAdapter.hasExternalAudioOutput()
        if (shouldUseEarpiece == isEarpieceRouted) return
        isEarpieceRouted = shouldUseEarpiece
        proximityAdapter.applyRoute(earpiece = shouldUseEarpiece)
        // Re-prepare decoder with matching AudioAttributes so Android routes cleanly between
        // earpiece (USAGE_VOICE_COMMUNICATION) and speaker (USAGE_MEDIA) at the exact offset.
        val open = activeOpen ?: return
        samplePosition()
        val resumeAt = positionMs
        val keepSpeed = speed
        releasePlayerOnly()
        speed = keepSpeed
        startOpening(open, startAtMs = resumeAt, earpiece = shouldUseEarpiece)
    }

    fun pauseAndRelease() {
        if (state == VoiceNotePlayState.PLAYING) {
            samplePosition()
            state = VoiceNotePlayState.PAUSED
            activePersistPosition?.invoke(positionMs, effectiveDurationMs)
        } else if (state == VoiceNotePlayState.PAUSED && positionMs > 0L) {
            activePersistPosition?.invoke(positionMs, effectiveDurationMs)
        } else if (state == VoiceNotePlayState.LOADING) {
            state = if (positionMs > 0L) VoiceNotePlayState.PAUSED else VoiceNotePlayState.IDLE
        }
        stopProximityMonitoring()
        releasePlayerOnly()
        abandonFocus()
        unregisterNoisyReceiver()
        MediaAudioHandoff.unregister(this)
    }

    fun stopAndClear(persistPosition: Boolean = true) {
        if (!persistPosition) {
            activeOpen = null
            activePersistPosition = null
            activeOnFinished = null
            visibleIds.clear()
        }
        pauseAndRelease()
        activeAttachmentId = null
        activeSenderName = null
        activeOpen = null
        activePersistPosition = null
        activeOnFinished = null
        positionMs = 0L
        actualDurationMs = 0L
        expectedDurationMs = 0L
        speed = VoiceNoteSpeedPolicy.SPEED_NORMAL
        state = VoiceNotePlayState.IDLE
        if (activeController === this) activeController = null
    }

    fun dispose() {
        stopAndClear()
    }

    private fun pausePlayback() {
        samplePosition()
        player?.pause()
        state = VoiceNotePlayState.PAUSED
        stopProximityMonitoring()
        unregisterNoisyReceiver()
        abandonFocus()
        activePersistPosition?.invoke(positionMs, effectiveDurationMs)
    }

    private fun startProximityMonitoring() {
        if (!proximityAdapter.hasProximitySensor || isProximityMonitoringActive) return
        isProximityMonitoringActive = true
        proximityAdapter.startMonitoring(::handleProximityChanged)
    }

    private fun stopProximityMonitoring() {
        isProximityMonitoringActive = false
        isEarpieceRouted = false
        proximityAdapter.stopMonitoring()
    }

    private fun audioAttributesFor(earpiece: Boolean): AudioAttributes =
        AudioAttributes.Builder()
            .setUsage(
                if (earpiece) AudioAttributes.USAGE_VOICE_COMMUNICATION
                else AudioAttributes.USAGE_MEDIA
            )
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

    private fun requestFocus(attrs: AudioAttributes): Boolean {
        val manager = audio ?: return false
        abandonFocus()
        val request =
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(
                    focusListener,
                    android.os.Handler(android.os.Looper.getMainLooper()),
                )
                .build()
        currentFocus = request
        return manager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        val req = currentFocus ?: return
        currentFocus = null
        audio?.abandonAudioFocusRequest(req)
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

    private fun unregisterNoisyReceiver() {
        if (!noisyRegistered) return
        noisyRegistered = false
        runCatching { appContext.unregisterReceiver(noisyReceiver) }
    }

    private fun applySpeedIfPlaying(media: MediaPlayer, targetSpeed: Float) {
        if (appliedSpeed == targetSpeed) return
        runCatching {
            media.playbackParams = PlaybackParams().setSpeed(targetSpeed).setPitch(1.0f)
            appliedSpeed = targetSpeed
        }
    }

    private fun releasePlayerOnly() {
        serial++
        opening?.cancel()
        opening = null
        player?.release()
        player = null
        appliedSpeed = VoiceNoteSpeedPolicy.SPEED_NORMAL
    }

    private fun playMedia(media: MediaPlayer, earpiece: Boolean) {
        if (CallAudioArbitration.isVoiceCallActive) {
            pauseAndRelease()
            return
        }
        try {
            MediaAudioHandoff.claim(this) { pauseAndRelease() }
            if (!requestFocus(audioAttributesFor(earpiece))) {
                fail()
                return
            }
            registerNoisyReceiver()
            startProximityMonitoring()
            media.start()
            applySpeedIfPlaying(media, speed)
            state = VoiceNotePlayState.PLAYING
        } catch (_: IllegalStateException) {
            fail()
        }
    }

    private fun fail() {
        stopProximityMonitoring()
        releasePlayerOnly()
        abandonFocus()
        unregisterNoisyReceiver()
        MediaAudioHandoff.unregister(this)
        state = VoiceNotePlayState.FAILED
    }

    private fun startOpening(
        open: suspend () -> ParcelFileDescriptor,
        startAtMs: Long,
        earpiece: Boolean,
    ) {
        val token = ++serial
        state = VoiceNotePlayState.LOADING
        opening = scope.launch {
            var handoffMedia: MediaPlayer? = null
            try {
                val preparedMedia =
                    open().use { descriptor ->
                        if (token != serial) return@launch
                        withContext(Dispatchers.IO) {
                            if (token != serial) return@withContext null
                            val media = MediaPlayer()
                            try {
                                media.setAudioAttributes(audioAttributesFor(earpiece))
                                media.setDataSource(descriptor.fileDescriptor)
                                handoffMedia = media
                                media
                            } catch (error: Throwable) {
                                handoffMedia = null
                                suspendRunCatching { media.release() }
                                throw error
                            }
                        }
                    } ?: return@launch
                if (token != serial) {
                    handoffMedia = null
                    withContext(NonCancellable + Dispatchers.IO) {
                        suspendRunCatching { preparedMedia.release() }
                    }
                    return@launch
                }
                player = preparedMedia
                handoffMedia = null
                appliedSpeed = VoiceNoteSpeedPolicy.SPEED_NORMAL
                preparedMedia.setOnPreparedListener {
                    if (token != serial) return@setOnPreparedListener
                    actualDurationMs = preparedMedia.duration.toLong()
                    if (actualDurationMs <= 0L) {
                        fail()
                        return@setOnPreparedListener
                    }
                    if (startAtMs > 0L) {
                        preparedMedia.seekTo(
                            startAtMs.coerceAtMost(actualDurationMs),
                            MediaPlayer.SEEK_CLOSEST,
                        )
                    }
                    playMedia(preparedMedia, earpiece)
                }
                preparedMedia.setOnCompletionListener {
                    if (token == serial) {
                        val finishedDuration = actualDurationMs
                        val persist = activePersistPosition
                        val finished = activeOnFinished
                        positionMs = finishedDuration
                        stopProximityMonitoring()
                        releasePlayerOnly()
                        abandonFocus()
                        unregisterNoisyReceiver()
                        MediaAudioHandoff.unregister(this@VoiceNotePlaybackController)
                        state = VoiceNotePlayState.FINISHED
                        persist?.invoke(0L, finishedDuration)
                        finished?.invoke()
                    }
                }
                preparedMedia.setOnErrorListener { _, _, _ ->
                    if (token == serial) fail()
                    true
                }
                preparedMedia.prepareAsync()
            } catch (cancel: CancellationException) {
                handoffMedia?.let { orphan ->
                    handoffMedia = null
                    withContext(NonCancellable + Dispatchers.IO) {
                        suspendRunCatching { orphan.release() }
                    }
                }
                if (token == serial) {
                    stopProximityMonitoring()
                    releasePlayerOnly()
                    abandonFocus()
                    unregisterNoisyReceiver()
                    state = VoiceNotePlayState.IDLE
                }
                throw cancel
            } catch (_: Exception) {
                handoffMedia?.let { orphan ->
                    handoffMedia = null
                    withContext(NonCancellable + Dispatchers.IO) {
                        suspendRunCatching { orphan.release() }
                    }
                }
                if (token == serial) fail()
            }
        }
    }
}

internal val LocalVoiceNotePlaybackController =
    staticCompositionLocalOf<VoiceNotePlaybackController?> { null }

@Composable
internal fun rememberVoiceNotePlaybackController(
    conversationKey: Any?,
    context: Context,
    motionEnabled: Boolean,
): VoiceNotePlaybackController {
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val controller =
        remember(conversationKey, context) {
            VoiceNotePlaybackController(context.applicationContext, scope)
        }
    DisposableEffect(lifecycle, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) controller.pauseAndRelease()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            controller.dispose()
        }
    }
    LaunchedEffect(controller, controller.state, motionEnabled) {
        if (controller.state != VoiceNotePlayState.PLAYING) return@LaunchedEffect
        val pollDelayMs =
            if (motionEnabled) VOICE_PLAYBACK_POLL_MS else VOICE_PLAYBACK_REDUCED_POLL_MS
        var lastCheckpointMs = 0L
        while (isActive && controller.state == VoiceNotePlayState.PLAYING) {
            controller.samplePosition()
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastCheckpointMs >= 3_000L) {
                lastCheckpointMs = nowMs
                controller.persistCheckpoint()
            }
            delay(pollDelayMs)
        }
    }
    return controller
}

@Composable
internal fun VoiceNoteMiniPlayerBar(
    controller: VoiceNotePlaybackController,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = controller.shouldShowMiniPlayer,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier,
    ) {
        val total = controller.effectiveDurationMs
        val progress =
            if (total > 0L) (controller.positionMs.toFloat() / total).coerceIn(0f, 1f) else 0f
        val isPlaying = controller.state == VoiceNotePlayState.PLAYING
        val speedLabel = VoiceNoteSpeedPolicy.label(controller.speed)
        val speedDesc = stringResource(R.string.voice_playback_speed_desc, speedLabel)
        val cycleSpeedAction = stringResource(R.string.voice_playback_speed_action)
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth().testTag("voice-mini-player"),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(
                        WindowInsets.systemBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Horizontal)
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = controller::toggleActive,
                        enabled = controller.state != VoiceNotePlayState.LOADING,
                        modifier = Modifier.size(48.dp),
                    ) {
                        if (controller.state == VoiceNotePlayState.LOADING) {
                            val label = stringResource(R.string.media_voice)
                            CircularProgressIndicator(
                                Modifier.size(18.dp).semantics { contentDescription = label },
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription =
                                    stringResource(
                                        if (isPlaying) R.string.media_pause
                                        else R.string.media_open_voice
                                    ),
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text =
                                controller.activeSenderName?.takeIf { it.isNotBlank() }
                                    ?: stringResource(R.string.media_voice),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text =
                                DateUtils.formatElapsedTime(controller.positionMs / 1000) +
                                    " / " +
                                    DateUtils.formatElapsedTime(total / 1000),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = cycleSpeedAction,
                                    onClick = controller::cycleSpeed,
                                )
                                .semantics(mergeDescendants = true) {
                                    contentDescription = speedDesc
                                },
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                        ) {
                            Text(
                                text = speedLabel,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    IconButton(
                        onClick = controller::stopAndClear,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.photo_close),
                        )
                    }
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f),
                )
            }
        }
    }
}
