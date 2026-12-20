package co.fallsoft.vipi.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.sqrt

internal enum class CallAudioRoute {
    EARPIECE,
    SPEAKER,
    BLUETOOTH,
    WIRED_HEADSET,
}

internal data class CallAudioRouteState(
    val activeRoute: CallAudioRoute = CallAudioRoute.EARPIECE,
    val availableRoutes: Set<CallAudioRoute> =
        setOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER),
    val bluetoothDeviceName: String? = null,
    val speakerEnabled: Boolean = false,
)

internal data class PcmFrameSnapshot(
    val localVad: Boolean = false,
    val zeroPcmFault: Boolean = false,
    val rawAllZero: Boolean = false,
    val lastRms: Double = 0.0,
    val consecutiveZeroMs: Long = 0L,
)

/**
 * Inspects pre-encoder PCM16 microphone frames to compute local Voice Activity Detection (VAD) and
 * detect Bluetooth HFP zero-PCM lockups (`>= 800ms` of exact `0x0000` samples while unmuted).
 */
internal class AudioPcmFrameInspector {
    private var consecutiveZeroMs: Long = 0L
    private var lastSpeechAtMs: Long = -VAD_HANGOVER_MS
    @Volatile
    var latest: PcmFrameSnapshot = PcmFrameSnapshot()
        private set

    @Synchronized
    fun reset() {
        consecutiveZeroMs = 0L
        lastSpeechAtMs = -VAD_HANGOVER_MS
        latest = PcmFrameSnapshot()
    }

    @Synchronized
    fun onPcm16LeFrame(
        bytes: ByteArray,
        sampleRateHz: Int,
        channels: Int,
        muted: Boolean,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ): PcmFrameSnapshot {
        val sampleCount = bytes.size / 2
        if (sampleCount <= 0 || sampleRateHz <= 0 || channels <= 0) return latest

        var allZero = true
        var sumSq = 0.0
        var i = 0
        while (i + 1 < bytes.size) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            if (sample != 0) allZero = false
            val d = sample.toDouble()
            sumSq += d * d
            i += 2
        }
        val rms = sqrt(sumSq / sampleCount)
        val frameDurationMs =
            ((sampleCount.toLong() / channels.coerceAtLeast(1)) * 1000L) / sampleRateHz

        if (muted) {
            consecutiveZeroMs = 0L
        } else if (allZero) {
            consecutiveZeroMs += frameDurationMs.coerceAtLeast(10L)
        } else {
            consecutiveZeroMs = 0L
        }

        if (!muted && rms >= VAD_RMS_THRESHOLD) {
            lastSpeechAtMs = nowMs
        }
        val vad = !muted && (nowMs - lastSpeechAtMs <= VAD_HANGOVER_MS)
        val zeroFault = !muted && consecutiveZeroMs >= CallHealthClassifier.ZERO_PCM_FAULT_MS

        val snapshot =
            PcmFrameSnapshot(
                localVad = vad,
                zeroPcmFault = zeroFault,
                rawAllZero = !muted && allZero,
                lastRms = rms,
                consecutiveZeroMs = consecutiveZeroMs,
            )
        latest = snapshot
        return snapshot
    }

    companion object {
        const val VAD_RMS_THRESHOLD = 280.0
        const val VAD_HANGOVER_MS = 350L
    }
}

internal interface CallAudioController {
    val routeState: CallAudioRouteState
    val pcmSnapshot: PcmFrameSnapshot

    fun activateForCall(
        onRouteChanged: (CallAudioRouteState) -> Unit,
        onAudioFocusLost: (transient: Boolean) -> Unit = {},
        onAudioFocusGained: () -> Unit = {},
    )

    fun startNetworkMonitor(onNetworkTransition: () -> Unit)

    fun setSpeakerEnabled(enabled: Boolean)

    fun switchToPhoneMic()

    fun selectRoute(route: CallAudioRoute)

    fun playEarcon(kind: CallEarconKind, haptic: Boolean)

    fun onPreEncoderPcm(bytes: ByteArray, sampleRateHz: Int, channels: Int, muted: Boolean)

    fun release()
}

internal data class CommDeviceDescriptor(
    val type: Int,
    val productName: String? = null,
    val raw: AudioDeviceInfo? = null,
)

internal interface CallAudioSystemAdapter {
    fun getAudioMode(): Int

    fun setAudioMode(mode: Int)

    fun availableCommunicationDevices(): List<CommDeviceDescriptor>

    fun currentCommunicationDevice(): CommDeviceDescriptor?

    fun setCommunicationDevice(device: CommDeviceDescriptor): Boolean

    fun clearCommunicationDevice()

    fun outputDevices(): List<CommDeviceDescriptor>

    fun isLegacySpeakerphoneOn(): Boolean

    fun setLegacySpeakerphoneOn(enabled: Boolean)

    fun isLegacyBluetoothScoOn(): Boolean

    fun setLegacyBluetoothScoOn(enabled: Boolean)

    fun startLegacyBluetoothSco()

    fun stopLegacyBluetoothSco()

    fun setupForCall(
        onFocusChange: (Int) -> Unit,
        onCommDeviceChanged: () -> Unit,
        onScoStateChanged: () -> Unit,
        onDevicesAdded: (List<CommDeviceDescriptor>) -> Unit,
        onDevicesRemoved: (List<CommDeviceDescriptor>) -> Unit,
    )

    fun tearDown(restoreMode: Int)
}

private class AndroidCallAudioSystemAdapter(
    private val appContext: Context,
    private val audioManager: AudioManager,
) : CallAudioSystemAdapter {
    private var focusRequest: AudioFocusRequest? = null
    private var commDeviceListener: AudioManager.OnCommunicationDeviceChangedListener? = null
    private var scoStateReceiver: BroadcastReceiver? = null
    private var audioDeviceCallback: AudioDeviceCallback? = null

    override fun getAudioMode(): Int = audioManager.mode

    override fun setAudioMode(mode: Int) {
        audioManager.mode = mode
    }

    override fun availableCommunicationDevices(): List<CommDeviceDescriptor> =
        if (Build.VERSION.SDK_INT >= 31) {
            audioManager.availableCommunicationDevices.map {
                CommDeviceDescriptor(it.type, it.productName?.toString(), it)
            }
        } else emptyList()

    override fun currentCommunicationDevice(): CommDeviceDescriptor? =
        if (Build.VERSION.SDK_INT >= 31) {
            audioManager.communicationDevice?.let {
                CommDeviceDescriptor(it.type, it.productName?.toString(), it)
            }
        } else null

    override fun setCommunicationDevice(device: CommDeviceDescriptor): Boolean =
        if (Build.VERSION.SDK_INT >= 31 && device.raw != null) {
            audioManager.setCommunicationDevice(device.raw)
        } else false

    override fun clearCommunicationDevice() {
        if (Build.VERSION.SDK_INT >= 31) audioManager.clearCommunicationDevice()
    }

    override fun outputDevices(): List<CommDeviceDescriptor> =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map {
            CommDeviceDescriptor(it.type, it.productName?.toString(), it)
        }

    @Suppress("DEPRECATION")
    override fun isLegacySpeakerphoneOn(): Boolean = audioManager.isSpeakerphoneOn

    @Suppress("DEPRECATION")
    override fun setLegacySpeakerphoneOn(enabled: Boolean) {
        audioManager.isSpeakerphoneOn = enabled
    }

    @Suppress("DEPRECATION")
    override fun isLegacyBluetoothScoOn(): Boolean = audioManager.isBluetoothScoOn

    @Suppress("DEPRECATION")
    override fun setLegacyBluetoothScoOn(enabled: Boolean) {
        audioManager.isBluetoothScoOn = enabled
    }

    @Suppress("DEPRECATION")
    override fun startLegacyBluetoothSco() {
        audioManager.startBluetoothSco()
    }

    @Suppress("DEPRECATION")
    override fun stopLegacyBluetoothSco() {
        audioManager.stopBluetoothSco()
    }

    override fun setupForCall(
        onFocusChange: (Int) -> Unit,
        onCommDeviceChanged: () -> Unit,
        onScoStateChanged: () -> Unit,
        onDevicesAdded: (List<CommDeviceDescriptor>) -> Unit,
        onDevicesRemoved: (List<CommDeviceDescriptor>) -> Unit,
    ) {
        runCatching {
            val attrs =
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            val req =
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(onFocusChange, Handler(Looper.getMainLooper()))
                    .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        }
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                val listener = AudioManager.OnCommunicationDeviceChangedListener {
                    onCommDeviceChanged()
                }
                commDeviceListener = listener
                audioManager.addOnCommunicationDeviceChangedListener(
                    appContext.mainExecutor,
                    listener,
                )
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                val receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(context: Context, intent: Intent) {
                            if (intent.action == AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED) {
                                onScoStateChanged()
                            }
                        }
                    }
                scoStateReceiver = receiver
                appContext.registerReceiver(
                    receiver,
                    IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED),
                )
            }
        }
        runCatching {
            val callback =
                object : AudioDeviceCallback() {
                    override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                        onDevicesAdded(
                            addedDevices
                                ?.map {
                                    CommDeviceDescriptor(it.type, it.productName?.toString(), it)
                                }
                                .orEmpty()
                        )
                    }

                    override fun onAudioDevicesRemoved(
                        removedDevices: Array<out AudioDeviceInfo>?
                    ) {
                        onDevicesRemoved(
                            removedDevices
                                ?.map {
                                    CommDeviceDescriptor(it.type, it.productName?.toString(), it)
                                }
                                .orEmpty()
                        )
                    }
                }
            audioDeviceCallback = callback
            audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        }
    }

    override fun tearDown(restoreMode: Int) {
        audioDeviceCallback?.let { cb ->
            runCatching { audioManager.unregisterAudioDeviceCallback(cb) }
        }
        audioDeviceCallback = null
        if (Build.VERSION.SDK_INT >= 31) {
            commDeviceListener?.let { listener ->
                runCatching { audioManager.removeOnCommunicationDeviceChangedListener(listener) }
            }
            commDeviceListener = null
            runCatching { audioManager.clearCommunicationDevice() }
        } else {
            scoStateReceiver?.let { receiver ->
                runCatching { appContext.unregisterReceiver(receiver) }
            }
            scoStateReceiver = null
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
                audioManager.isSpeakerphoneOn = false
            }
        }
        focusRequest?.let { req -> runCatching { audioManager.abandonAudioFocusRequest(req) } }
        focusRequest = null
        runCatching { audioManager.mode = restoreMode }
    }
}

/**
 * Manages voice-call `AudioManager` routing (earpiece, speaker, wired headset, Bluetooth HFP SCO),
 * 1-tap `switchToPhoneMic()` BT zero-PCM recovery, synthesized `AudioTrack` earcon playback, and
 * `ConnectivityManager.NetworkCallback` make-before-break Wi-Fi↔cellular ICE restart triggers.
 */
internal class CallAudioRouter
internal constructor(
    private val appContext: Context?,
    private val adapter: CallAudioSystemAdapter,
    private val sdkInt: Int = Build.VERSION.SDK_INT,
    private val connectivityManager: ConnectivityManager? = null,
) : CallAudioController {
    constructor(
        context: Context
    ) : this(
        appContext = context.applicationContext,
        adapter =
            AndroidCallAudioSystemAdapter(
                context.applicationContext,
                context.applicationContext.getSystemService(AudioManager::class.java),
            ),
        sdkInt = Build.VERSION.SDK_INT,
        connectivityManager =
            context.applicationContext.getSystemService(ConnectivityManager::class.java),
    )

    private val earconExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "vipi-call-earcon").apply { isDaemon = true }
    }
    private val pcmInspector = AudioPcmFrameInspector()

    @Volatile
    override var routeState: CallAudioRouteState = CallAudioRouteState()
        private set

    override val pcmSnapshot: PcmFrameSnapshot
        get() = pcmInspector.latest

    @Volatile private var active = false
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var routeListener: ((CallAudioRouteState) -> Unit)? = null
    private var focusLostListener: ((Boolean) -> Unit)? = null
    private var focusGainedListener: (() -> Unit)? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var activeNetworkId: Long? = null
    @Volatile private var activeTransportKind: Int? = null
    private var forcedPhoneMic: Boolean = false
    private var explicitUserRoute: CallAudioRoute? = null

    override fun activateForCall(
        onRouteChanged: (CallAudioRouteState) -> Unit,
        onAudioFocusLost: (transient: Boolean) -> Unit,
        onAudioFocusGained: () -> Unit,
    ) {
        routeListener = onRouteChanged
        focusLostListener = onAudioFocusLost
        focusGainedListener = onAudioFocusGained
        if (active) {
            refreshRouteState()
            return
        }
        active = true
        forcedPhoneMic = false
        explicitUserRoute = null
        pcmInspector.reset()
        if (appContext != null) stopInlineVoicePlayback()

        runCatching { previousAudioMode = adapter.getAudioMode() }
        adapter.setupForCall(
            onFocusChange = ::handleAudioFocusChange,
            onCommDeviceChanged = { if (active) refreshRouteState() },
            onScoStateChanged = { if (active) refreshRouteState() },
            onDevicesAdded = ::handleAudioDevicesAdded,
            onDevicesRemoved = ::handleAudioDevicesRemoved,
        )
        refreshRouteState()
        if (!forcedPhoneMic && explicitUserRoute == null) {
            preferredExternalRoute(routeState.availableRoutes)?.let { preferred ->
                if (routeState.activeRoute != preferred) {
                    applyRouteInternal(preferred)
                    refreshRouteState()
                }
            }
        }
    }

    internal fun handleAudioDevicesAdded(addedDevices: List<CommDeviceDescriptor>) {
        if (!active) return
        if (!forcedPhoneMic && explicitUserRoute == null && addedDevices.isNotEmpty()) {
            when {
                addedDevices.any { isWiredCommType(it.type) } ->
                    applyRouteInternal(CallAudioRoute.WIRED_HEADSET)
                addedDevices.any { isBluetoothCommType(it.type) } ->
                    applyRouteInternal(CallAudioRoute.BLUETOOTH)
            }
        }
        refreshRouteState()
    }

    internal fun handleAudioDevicesRemoved(
        @Suppress("UNUSED_PARAMETER") removedDevices: List<CommDeviceDescriptor>
    ) {
        if (!active) return
        val priorActive = routeState.activeRoute
        val priorExplicit = explicitUserRoute
        val nextState = computeRouteState()
        val avail = nextState.availableRoutes
        val explicitRemoved = priorExplicit != null && priorExplicit !in avail
        if (explicitRemoved) explicitUserRoute = null
        if (!forcedPhoneMic && (explicitRemoved || priorActive !in avail)) {
            val fallback = preferredExternalRoute(avail) ?: CallAudioRoute.EARPIECE
            applyRouteInternal(fallback)
            refreshRouteState()
        } else {
            publishRouteState(nextState)
        }
    }

    private fun preferredExternalRoute(available: Set<CallAudioRoute>): CallAudioRoute? =
        when {
            CallAudioRoute.WIRED_HEADSET in available -> CallAudioRoute.WIRED_HEADSET
            CallAudioRoute.BLUETOOTH in available -> CallAudioRoute.BLUETOOTH
            else -> null
        }

    internal fun handleAudioFocusChange(focusChange: Int) {
        if (!active) return
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> focusLostListener?.invoke(true)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                // Never mute a live voice call for brief duckable chimes (e.g. navigation prompts).
            }
            AudioManager.AUDIOFOCUS_LOSS -> focusLostListener?.invoke(false)
            AudioManager.AUDIOFOCUS_GAIN,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT -> {
                runCatching { adapter.setAudioMode(AudioManager.MODE_IN_COMMUNICATION) }
                applyRouteInternal(routeState.activeRoute)
                refreshRouteState()
                focusGainedListener?.invoke()
            }
        }
    }

    override fun startNetworkMonitor(onNetworkTransition: () -> Unit) {
        stopNetworkMonitor()
        val cm = connectivityManager ?: return
        activeNetworkId = cm.activeNetwork?.networkHandle
        activeTransportKind = classifyTransport(cm.getNetworkCapabilities(cm.activeNetwork))
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (!active) return
                    val handle = network.networkHandle
                    val kind = classifyTransport(cm.getNetworkCapabilities(network))
                    val prevHandle = activeNetworkId
                    val prevKind = activeTransportKind
                    activeNetworkId = handle
                    activeTransportKind = kind
                    if (prevHandle != null && (prevHandle != handle || prevKind != kind)) {
                        onNetworkTransition()
                    }
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities,
                ) {
                    if (!active) return
                    val handle = network.networkHandle
                    val kind = classifyTransport(networkCapabilities)
                    val prevKind = activeTransportKind
                    if (handle == activeNetworkId && prevKind != null && prevKind != kind) {
                        activeTransportKind = kind
                        onNetworkTransition()
                    }
                }

                override fun onLost(network: Network) {
                    if (!active) return
                    if (network.networkHandle == activeNetworkId) {
                        activeNetworkId = cm.activeNetwork?.networkHandle
                        activeTransportKind =
                            classifyTransport(cm.getNetworkCapabilities(cm.activeNetwork))
                        onNetworkTransition()
                    }
                }
            }
        networkCallback = callback
        runCatching { cm.registerDefaultNetworkCallback(callback) }
    }

    override fun setSpeakerEnabled(enabled: Boolean) {
        val target =
            if (enabled) CallAudioRoute.SPEAKER
            else preferredNonSpeakerRoute(routeState.availableRoutes, forcedPhoneMic)
        selectRoute(target)
    }

    /**
     * 1-tap BT zero-PCM recovery: force built-in phone mic + earpiece/speaker without hanging up.
     */
    override fun switchToPhoneMic() {
        forcedPhoneMic = true
        pcmInspector.reset()
        val target =
            if (routeState.speakerEnabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE
        explicitUserRoute = target
        applyRouteInternal(target)
        refreshRouteState()
    }

    override fun selectRoute(route: CallAudioRoute) {
        explicitUserRoute = route
        if (route == CallAudioRoute.BLUETOOTH) forcedPhoneMic = false
        applyRouteInternal(route)
        refreshRouteState()
    }

    override fun playEarcon(kind: CallEarconKind, haptic: Boolean) {
        if (haptic) triggerHapticTick()
        if (earconExecutor.isShutdown) return
        runCatching {
            earconExecutor.execute {
                runCatching {
                    val samples = CallEarconSynthesizer.synthesize(kind)
                    if (samples.isEmpty()) return@runCatching
                    val byteSize = samples.size * 2
                    val attrs =
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    val format =
                        AudioFormat.Builder()
                            .setSampleRate(CallEarconSynthesizer.SAMPLE_RATE_HZ)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .build()
                    val track =
                        AudioTrack.Builder()
                            .setAudioAttributes(attrs)
                            .setAudioFormat(format)
                            .setBufferSizeInBytes(byteSize)
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build()
                    try {
                        track.write(samples, 0, samples.size)
                        track.play()
                        Thread.sleep((kind.durationMs + 40).toLong())
                    } finally {
                        runCatching { track.stop() }
                        runCatching { track.release() }
                    }
                }
            }
        }
    }

    override fun onPreEncoderPcm(
        bytes: ByteArray,
        sampleRateHz: Int,
        channels: Int,
        muted: Boolean,
    ) {
        pcmInspector.onPcm16LeFrame(bytes, sampleRateHz, channels, muted)
    }

    override fun release() {
        stopNetworkMonitor()
        runCatching { earconExecutor.shutdownNow() }
        if (!active) return
        active = false
        forcedPhoneMic = false
        explicitUserRoute = null
        routeListener = null
        focusLostListener = null
        focusGainedListener = null
        pcmInspector.reset()
        val restoreMode =
            if (previousAudioMode == AudioManager.MODE_IN_COMMUNICATION) {
                AudioManager.MODE_NORMAL
            } else {
                previousAudioMode
            }
        adapter.tearDown(restoreMode)
        routeState = CallAudioRouteState()
    }

    private fun stopNetworkMonitor() {
        val cb = networkCallback ?: return
        networkCallback = null
        activeNetworkId = null
        activeTransportKind = null
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    private fun applyLegacyRoute(route: CallAudioRoute): Boolean = runCatching {
        when (route) {
            CallAudioRoute.SPEAKER -> {
                adapter.stopLegacyBluetoothSco()
                adapter.setLegacyBluetoothScoOn(false)
                adapter.setLegacySpeakerphoneOn(true)
            }
            CallAudioRoute.EARPIECE,
            CallAudioRoute.WIRED_HEADSET -> {
                adapter.stopLegacyBluetoothSco()
                adapter.setLegacyBluetoothScoOn(false)
                adapter.setLegacySpeakerphoneOn(false)
            }
            CallAudioRoute.BLUETOOTH -> {
                adapter.setLegacySpeakerphoneOn(false)
                adapter.startLegacyBluetoothSco()
                adapter.setLegacyBluetoothScoOn(true)
            }
        }
    }
        .isSuccess

    private fun applyModernFallbackRoute(
        route: CallAudioRoute,
        devices: List<CommDeviceDescriptor>,
    ) {
        when (route) {
            CallAudioRoute.EARPIECE -> {
                runCatching { adapter.clearCommunicationDevice() }
                // Always clear legacy speaker/SCO flags so resolveModernRouteState never reports
                // a stale legacy SPEAKER route after clearCommunicationDevice() succeeds.
                applyLegacyRoute(CallAudioRoute.EARPIECE)
            }
            CallAudioRoute.SPEAKER -> {
                runCatching { adapter.clearCommunicationDevice() }
                if (!applyLegacyRoute(CallAudioRoute.SPEAKER)) {
                    applyLegacyRoute(CallAudioRoute.EARPIECE)
                }
            }
            CallAudioRoute.BLUETOOTH,
            CallAudioRoute.WIRED_HEADSET -> {
                val alt =
                    if (route == CallAudioRoute.BLUETOOTH) {
                        devices.firstOrNull { isWiredCommType(it.type) }
                    } else if (!forcedPhoneMic) {
                        devices.firstOrNull { isBluetoothCommType(it.type) }
                    } else null
                val altOk =
                    alt != null &&
                        runCatching { adapter.setCommunicationDevice(alt) }.getOrDefault(false)
                if (altOk) {
                    applyLegacyRoute(CallAudioRoute.EARPIECE)
                    return
                }
                // On API 31+, deprecated legacy setters do not throw when ignored; always clear
                // communicationDevice first so current != null never split-brains with legacy
                // flags.
                runCatching { adapter.clearCommunicationDevice() }
                if (!applyLegacyRoute(route)) applyLegacyRoute(CallAudioRoute.EARPIECE)
            }
        }
    }

    private fun applyRouteInternal(route: CallAudioRoute) {
        if (sdkInt < 31) {
            applyLegacyRoute(route)
            return
        }
        val devices = runCatching {
            adapter.availableCommunicationDevices()
        }
            .getOrDefault(emptyList())
        val targetDevice =
            when (route) {
                CallAudioRoute.SPEAKER ->
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                CallAudioRoute.EARPIECE ->
                    devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                CallAudioRoute.BLUETOOTH -> devices.firstOrNull { isBluetoothCommType(it.type) }
                CallAudioRoute.WIRED_HEADSET -> devices.firstOrNull { isWiredCommType(it.type) }
            }
        val accepted =
            targetDevice != null &&
                runCatching { adapter.setCommunicationDevice(targetDevice) }.getOrDefault(false)
        if (accepted) return
        applyModernFallbackRoute(route, devices)
    }

    private fun resolveModernRouteState(): CallAudioRouteState = runCatching {
        val devices = adapter.availableCommunicationDevices()
        val available = linkedSetOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER)
        val btDevice = devices.firstOrNull { isBluetoothCommType(it.type) }
        if (btDevice != null) available += CallAudioRoute.BLUETOOTH
        if (devices.any { isWiredCommType(it.type) }) {
            available += CallAudioRoute.WIRED_HEADSET
        }
        val current = adapter.currentCommunicationDevice()
        val activeRoute =
            when {
                current?.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> CallAudioRoute.SPEAKER
                current != null && isBluetoothCommType(current.type) && !forcedPhoneMic ->
                    CallAudioRoute.BLUETOOTH
                current != null && isWiredCommType(current.type) -> CallAudioRoute.WIRED_HEADSET
                current == null && adapter.isLegacySpeakerphoneOn() -> CallAudioRoute.SPEAKER
                current == null && adapter.isLegacyBluetoothScoOn() && !forcedPhoneMic ->
                    CallAudioRoute.BLUETOOTH
                else -> CallAudioRoute.EARPIECE
            }
        CallAudioRouteState(
            activeRoute = activeRoute,
            availableRoutes = available,
            bluetoothDeviceName = btDevice?.productName?.takeIf { it.isNotBlank() },
            speakerEnabled = activeRoute == CallAudioRoute.SPEAKER,
        )
    }
        .getOrDefault(CallAudioRouteState())

    private fun resolveLegacyRouteState(): CallAudioRouteState = runCatching {
        val outputs = adapter.outputDevices()
        val available = linkedSetOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER)
        val btDevice = outputs.firstOrNull { isBluetoothCommType(it.type) }
        if (btDevice != null) available += CallAudioRoute.BLUETOOTH
        val hasWired = outputs.any { isWiredCommType(it.type) }
        if (hasWired) available += CallAudioRoute.WIRED_HEADSET
        val activeRoute =
            when {
                adapter.isLegacyBluetoothScoOn() && !forcedPhoneMic -> CallAudioRoute.BLUETOOTH
                adapter.isLegacySpeakerphoneOn() -> CallAudioRoute.SPEAKER
                hasWired -> CallAudioRoute.WIRED_HEADSET
                else -> CallAudioRoute.EARPIECE
            }
        CallAudioRouteState(
            activeRoute = activeRoute,
            availableRoutes = available,
            bluetoothDeviceName = btDevice?.productName?.takeIf { it.isNotBlank() },
            speakerEnabled = activeRoute == CallAudioRoute.SPEAKER,
        )
    }
        .getOrDefault(CallAudioRouteState())

    private fun computeRouteState(): CallAudioRouteState =
        if (sdkInt >= 31) resolveModernRouteState() else resolveLegacyRouteState()

    private fun publishRouteState(state: CallAudioRouteState) {
        if (!active) return
        routeState = state
        routeListener?.invoke(state)
    }

    internal fun refreshRouteState() {
        if (!active) return
        publishRouteState(computeRouteState())
    }

    private fun isBluetoothCommType(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (sdkInt >= 31 && type == AudioDeviceInfo.TYPE_BLE_HEADSET)

    private fun isWiredCommType(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
            type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
            type == AudioDeviceInfo.TYPE_USB_HEADSET

    private fun classifyTransport(caps: NetworkCapabilities?): Int =
        when {
            caps == null -> 0
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 1
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 2
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 3
            else -> 4
        }

    private fun triggerHapticTick() {
        val ctx = appContext ?: return
        runCatching {
            val vibrator =
                if (Build.VERSION.SDK_INT >= 31) {
                    ctx.getSystemService(VibratorManager::class.java)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)
                }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            }
        }
    }

    companion object {
        internal fun preferredNonSpeakerRoute(
            availableRoutes: Set<CallAudioRoute>,
            forcedPhoneMic: Boolean = false,
        ): CallAudioRoute =
            when {
                !forcedPhoneMic && CallAudioRoute.BLUETOOTH in availableRoutes ->
                    CallAudioRoute.BLUETOOTH
                CallAudioRoute.WIRED_HEADSET in availableRoutes -> CallAudioRoute.WIRED_HEADSET
                else -> CallAudioRoute.EARPIECE
            }
    }
}
