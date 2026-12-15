package co.fallsoft.vipi.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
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

/**
 * Manages voice-call `AudioManager` routing (earpiece, speaker, wired headset, Bluetooth HFP SCO),
 * 1-tap `switchToPhoneMic()` BT zero-PCM recovery, synthesized `AudioTrack` earcon playback, and
 * `ConnectivityManager.NetworkCallback` make-before-break Wi-Fi↔cellular ICE restart triggers.
 */
internal class CallAudioRouter(private val context: Context) : CallAudioController {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(AudioManager::class.java)
    private val connectivityManager = appContext.getSystemService(ConnectivityManager::class.java)
    private val earconExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "vipi-call-earcon").apply { isDaemon = true }
    }
    private val pcmInspector = AudioPcmFrameInspector()

    @Volatile
    override var routeState: CallAudioRouteState = CallAudioRouteState()
        private set

    override val pcmSnapshot: PcmFrameSnapshot
        get() = pcmInspector.latest

    private var active = false
    private var previousAudioMode: Int = AudioManager.MODE_NORMAL
    private var focusRequest: AudioFocusRequest? = null
    private var routeListener: ((CallAudioRouteState) -> Unit)? = null
    private var focusLostListener: ((Boolean) -> Unit)? = null
    private var focusGainedListener: (() -> Unit)? = null
    private var commDeviceListener: AudioManager.OnCommunicationDeviceChangedListener? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var activeNetworkId: Long? = null
    private var activeTransportKind: Int? = null
    private var forcedPhoneMic: Boolean = false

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
        pcmInspector.reset()
        stopInlineVoicePlayback()

        runCatching {
            previousAudioMode = audioManager.mode
            val attrs =
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            val req =
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener(::handleAudioFocusChange)
                    .build()
            focusRequest = req
            audioManager.requestAudioFocus(req)
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
        }

        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                val listener = AudioManager.OnCommunicationDeviceChangedListener {
                    refreshRouteState()
                }
                commDeviceListener = listener
                audioManager.addOnCommunicationDeviceChangedListener(
                    appContext.mainExecutor,
                    listener,
                )
            }
        }
        refreshRouteState()
    }

    internal fun handleAudioFocusChange(focusChange: Int) {
        if (!active) return
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> focusLostListener?.invoke(true)
            AudioManager.AUDIOFOCUS_LOSS -> focusLostListener?.invoke(false)
            AudioManager.AUDIOFOCUS_GAIN,
            AudioManager.AUDIOFOCUS_GAIN_TRANSIENT -> {
                runCatching { audioManager.mode = AudioManager.MODE_IN_COMMUNICATION }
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
                    val handle = network.networkHandle
                    val kind = classifyTransport(networkCapabilities)
                    val prevKind = activeTransportKind
                    if (handle == activeNetworkId && prevKind != null && prevKind != kind) {
                        activeTransportKind = kind
                        onNetworkTransition()
                    }
                }

                override fun onLost(network: Network) {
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
        selectRoute(if (enabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE)
    }

    /**
     * 1-tap BT zero-PCM recovery: force built-in phone mic + earpiece/speaker without hanging up.
     */
    override fun switchToPhoneMic() {
        forcedPhoneMic = true
        pcmInspector.reset()
        val target =
            if (routeState.speakerEnabled) CallAudioRoute.SPEAKER else CallAudioRoute.EARPIECE
        applyRouteInternal(target)
        refreshRouteState()
    }

    override fun selectRoute(route: CallAudioRoute) {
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
        routeListener = null
        focusLostListener = null
        focusGainedListener = null
        pcmInspector.reset()

        if (Build.VERSION.SDK_INT >= 31) {
            commDeviceListener?.let { listener ->
                runCatching { audioManager.removeOnCommunicationDeviceChangedListener(listener) }
            }
            commDeviceListener = null
            runCatching { audioManager.clearCommunicationDevice() }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                audioManager.stopBluetoothSco()
                audioManager.isBluetoothScoOn = false
                audioManager.isSpeakerphoneOn = false
            }
        }
        focusRequest?.let { req -> runCatching { audioManager.abandonAudioFocusRequest(req) } }
        focusRequest = null
        val restoreMode =
            if (previousAudioMode == AudioManager.MODE_IN_COMMUNICATION) {
                AudioManager.MODE_NORMAL
            } else {
                previousAudioMode
            }
        runCatching { audioManager.mode = restoreMode }
        routeState = CallAudioRouteState()
    }

    private fun stopNetworkMonitor() {
        val cb = networkCallback ?: return
        networkCallback = null
        activeNetworkId = null
        activeTransportKind = null
        runCatching { connectivityManager?.unregisterNetworkCallback(cb) }
    }

    private fun applyRouteInternal(route: CallAudioRoute) {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                val devices = audioManager.availableCommunicationDevices
                val targetDevice =
                    when (route) {
                        CallAudioRoute.SPEAKER ->
                            devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                        CallAudioRoute.EARPIECE ->
                            devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                        CallAudioRoute.BLUETOOTH ->
                            devices.firstOrNull { isBluetoothCommType(it.type) }
                        CallAudioRoute.WIRED_HEADSET ->
                            devices.firstOrNull { isWiredCommType(it.type) }
                    }
                if (targetDevice != null) {
                    audioManager.setCommunicationDevice(targetDevice)
                } else if (route == CallAudioRoute.EARPIECE) {
                    audioManager.clearCommunicationDevice()
                }
            }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                when (route) {
                    CallAudioRoute.SPEAKER -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = true
                    }
                    CallAudioRoute.EARPIECE,
                    CallAudioRoute.WIRED_HEADSET -> {
                        audioManager.stopBluetoothSco()
                        audioManager.isBluetoothScoOn = false
                        audioManager.isSpeakerphoneOn = false
                    }
                    CallAudioRoute.BLUETOOTH -> {
                        audioManager.isSpeakerphoneOn = false
                        audioManager.startBluetoothSco()
                        audioManager.isBluetoothScoOn = true
                    }
                }
            }
        }
    }

    private fun refreshRouteState() {
        val state =
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching {
                        val devices = audioManager.availableCommunicationDevices
                        val available = linkedSetOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER)
                        val btDevice = devices.firstOrNull { isBluetoothCommType(it.type) }
                        if (btDevice != null) available += CallAudioRoute.BLUETOOTH
                        if (devices.any { isWiredCommType(it.type) }) {
                            available += CallAudioRoute.WIRED_HEADSET
                        }
                        val current = audioManager.communicationDevice
                        val activeRoute =
                            when {
                                current == null -> CallAudioRoute.EARPIECE
                                current.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ->
                                    CallAudioRoute.SPEAKER
                                isBluetoothCommType(current.type) && !forcedPhoneMic ->
                                    CallAudioRoute.BLUETOOTH
                                isWiredCommType(current.type) -> CallAudioRoute.WIRED_HEADSET
                                else -> CallAudioRoute.EARPIECE
                            }
                        CallAudioRouteState(
                            activeRoute = activeRoute,
                            availableRoutes = available,
                            bluetoothDeviceName =
                                btDevice?.productName?.toString()?.takeIf { it.isNotBlank() },
                            speakerEnabled = activeRoute == CallAudioRoute.SPEAKER,
                        )
                    }
                    .getOrDefault(CallAudioRouteState())
            } else {
                @Suppress("DEPRECATION")
                runCatching {
                        val activeRoute =
                            when {
                                audioManager.isBluetoothScoOn && !forcedPhoneMic ->
                                    CallAudioRoute.BLUETOOTH
                                audioManager.isSpeakerphoneOn -> CallAudioRoute.SPEAKER
                                else -> CallAudioRoute.EARPIECE
                            }
                        CallAudioRouteState(
                            activeRoute = activeRoute,
                            availableRoutes =
                                setOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER),
                            bluetoothDeviceName = null,
                            speakerEnabled = activeRoute == CallAudioRoute.SPEAKER,
                        )
                    }
                    .getOrDefault(CallAudioRouteState())
            }
        routeState = state
        routeListener?.invoke(state)
    }

    private fun isBluetoothCommType(type: Int): Boolean =
        type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (Build.VERSION.SDK_INT >= 31 && type == AudioDeviceInfo.TYPE_BLE_HEADSET)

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
        runCatching {
            val vibrator =
                if (Build.VERSION.SDK_INT >= 31) {
                    appContext.getSystemService(VibratorManager::class.java)?.defaultVibrator
                } else {
                    @Suppress("DEPRECATION") appContext.getSystemService(Vibrator::class.java)
                }
            if (vibrator?.hasVibrator() == true) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
            }
        }
    }
}
