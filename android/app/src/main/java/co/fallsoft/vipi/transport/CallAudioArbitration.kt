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
        if (active) stopAllTts()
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
