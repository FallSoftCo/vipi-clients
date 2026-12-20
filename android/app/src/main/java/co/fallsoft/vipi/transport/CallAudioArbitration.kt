package co.fallsoft.vipi.transport

import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-scoped audio & camera arbitration registry shared across `chat`, `media`, and `speech`
 * without introducing cross-subsystem package dependencies.
 *
 * Guarantees active voice calls suppress chat autoplay, TTS, voice-note recording, and camera
 * capture, and lets microphone capture stop active TTS immediately.
 */
internal object CallAudioArbitration {
    private val _voiceCallActive = MutableStateFlow(false)
    val voiceCallActive: StateFlow<Boolean> = _voiceCallActive.asStateFlow()

    val isVoiceCallActive: Boolean
        get() = _voiceCallActive.value

    private val ttsStopHooks = ConcurrentHashMap<Any, () -> Unit>()

    fun setVoiceCallActive(active: Boolean) {
        _voiceCallActive.value = active
        if (active) {
            stopAllTts()
            MediaAudioHandoff.stopAll()
        }
    }

    fun registerTtsStopHook(owner: Any, stop: () -> Unit) {
        ttsStopHooks[owner] = stop
    }

    fun unregisterTtsStopHook(owner: Any) {
        ttsStopHooks.remove(owner)
    }

    fun stopAllTts() {
        val hooks = ttsStopHooks.values.toList()
        if (hooks.isEmpty()) return
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            hooks.forEach { runCatching { it() } }
        } else {
            Handler(mainLooper).post { hooks.forEach { runCatching { it() } } }
        }
    }
}

/**
 * Shared single-active-player audio handoff coordinator across TTS (`SpeechPlayback`), inline voice
 * notes (`InlineVoicePlayer`), private video playback (`PrivateMediaPlayback`), and microphone
 * recording (`MicCapture`) without creating cross-subsystem DAG back-edges.
 */
internal object MediaAudioHandoff {
    private val activeHooks = ConcurrentHashMap<Any, () -> Unit>()

    fun register(owner: Any, stop: () -> Unit) {
        activeHooks[owner] = stop
    }

    fun unregister(owner: Any) {
        activeHooks.remove(owner)
    }

    fun claim(owner: Any, stop: (() -> Unit)? = null) {
        if (stop != null) activeHooks[owner] = stop
        val others = activeHooks.entries.filter { it.key !== owner }.map { it.value }
        dispatchStops(others)
    }

    fun stopAll() {
        dispatchStops(activeHooks.values.toList())
    }

    private fun dispatchStops(hooks: List<() -> Unit>) {
        if (hooks.isEmpty()) return
        val mainLooper = runCatching { Looper.getMainLooper() }.getOrNull()
        if (mainLooper == null || Looper.myLooper() == mainLooper) {
            hooks.forEach { runCatching { it() } }
        } else {
            Handler(mainLooper).post { hooks.forEach { runCatching { it() } } }
        }
    }
}
