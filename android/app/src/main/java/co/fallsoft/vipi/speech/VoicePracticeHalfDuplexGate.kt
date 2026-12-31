package co.fallsoft.vipi.speech

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * Strict half-duplex mutual-exclusion coordinator between native pronunciation speaker playback
 * (`SpeechPlayback`, `Deep dive` reference `MediaPlayer`) and Voice Practice mic capture
 * (`ViewportVoiceMirrorController`, `Deep dive` `RamPcm16MicCapture`).
 *
 * Invariants:
 * 1. Starting speaker playback immediately invokes every registered mic-stop hook BEFORE output
 *    begins, so speaker audio is never recorded by an active microphone.
 * 2. Starting mic capture immediately invokes every registered playback-stop hook AND returns a
 *    brief tail-guard delay (`150 ms`) when any playback was active so speaker tail decay cannot
 *    bleed into the mic PCM buffer.
 * 3. Every transition advances a monotonic [epoch] so rapid `tap-phrase -> tap-waveform ->
 *    tap-phrase` races cleanly cancel stale pending starts without crashing or leaving zombies.
 */
internal class VoicePracticeHalfDuplexCoordinator(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val lock = Any()
    private val micStopHooks = ConcurrentHashMap<Any, () -> Unit>()
    private val playbackStopHooks = ConcurrentHashMap<Any, () -> Unit>()
    private val activePlaybackOwners = ConcurrentHashMap.newKeySet<Any>()
    private val activeMicOwners = ConcurrentHashMap.newKeySet<Any>()
    private var lastPlaybackStopAtMs: Long = Long.MIN_VALUE
    private val transitionEpoch = AtomicLong(0L)

    fun currentEpoch(): Long = transitionEpoch.get()

    fun registerMicOwner(owner: Any, onForceStop: () -> Unit) {
        micStopHooks[owner] = onForceStop
    }

    fun unregisterMicOwner(owner: Any) {
        micStopHooks.remove(owner)
        synchronized(lock) { activeMicOwners.remove(owner) }
    }

    fun registerPlaybackOwner(owner: Any, onForceStop: () -> Unit) {
        playbackStopHooks[owner] = onForceStop
    }

    fun unregisterPlaybackOwner(owner: Any) {
        playbackStopHooks.remove(owner)
        synchronized(lock) {
            if (activePlaybackOwners.remove(owner)) {
                lastPlaybackStopAtMs = clockMs()
            }
        }
    }

    /**
     * Marks [owner] as about to begin speaker playback and immediately force-stops every active or
     * registered mic capture hook. Returns the monotonic epoch for this transition.
     */
    fun beginPlayback(owner: Any): Long {
        val hooksToStop: List<() -> Unit>
        val epoch: Long
        synchronized(lock) {
            epoch = transitionEpoch.incrementAndGet()
            activeMicOwners.clear()
            hooksToStop = micStopHooks.values.toList()
            activePlaybackOwners.add(owner)
        }
        hooksToStop.forEach { stop -> stop() }
        return epoch
    }

    /** Records that [owner]'s speaker playback ended or stopped (starting the tail-guard clock). */
    fun endPlayback(owner: Any) {
        synchronized(lock) {
            if (activePlaybackOwners.remove(owner)) {
                lastPlaybackStopAtMs = clockMs()
            }
        }
    }

    /**
     * Force-stops every registered playback owner and returns the remaining tail-guard milliseconds
     * (`0..150`) to discard/wait before opening the microphone, plus the transition [epoch].
     */
    fun prepareMicCapture(owner: Any): MicStartTicket {
        val hadActivePlayback: Boolean
        val hooksToStop: List<() -> Unit>
        val epoch: Long
        val remainingGuardMs: Long
        synchronized(lock) {
            epoch = transitionEpoch.incrementAndGet()
            hadActivePlayback = activePlaybackOwners.isNotEmpty()
            activePlaybackOwners.clear()
            hooksToStop = playbackStopHooks.values.toList()
            val now = clockMs()
            if (hadActivePlayback) {
                lastPlaybackStopAtMs = now
                remainingGuardMs = TAIL_GUARD_MS
            } else if (lastPlaybackStopAtMs != Long.MIN_VALUE) {
                val elapsed = (now - lastPlaybackStopAtMs).coerceAtLeast(0L)
                remainingGuardMs = (TAIL_GUARD_MS - elapsed).coerceAtLeast(0L)
            } else {
                remainingGuardMs = 0L
            }
            activeMicOwners.add(owner)
        }
        hooksToStop.forEach { stop -> stop() }
        return MicStartTicket(epoch = epoch, tailGuardMs = remainingGuardMs)
    }

    /**
     * True only if [epoch] is still the latest audio transition (no competing tap superseded it).
     */
    fun isEpochCurrent(epoch: Long): Boolean = transitionEpoch.get() == epoch

    fun endMicCapture(owner: Any) {
        synchronized(lock) { activeMicOwners.remove(owner) }
    }

    fun isAnyMicActive(): Boolean = synchronized(lock) { activeMicOwners.isNotEmpty() }

    fun isAnyPlaybackActive(): Boolean = synchronized(lock) { activePlaybackOwners.isNotEmpty() }

    fun resetForTest() {
        synchronized(lock) {
            micStopHooks.clear()
            playbackStopHooks.clear()
            activePlaybackOwners.clear()
            activeMicOwners.clear()
            lastPlaybackStopAtMs = Long.MIN_VALUE
            transitionEpoch.set(0L)
        }
    }

    data class MicStartTicket(
        val epoch: Long,
        val tailGuardMs: Long,
    )

    companion object {
        const val TAIL_GUARD_MS = 150L
    }
}

/** Process-wide shared half-duplex gate for Voice Practice & native pronunciation playback. */
internal object VoicePracticeHalfDuplexGate {
    private val coordinator = VoicePracticeHalfDuplexCoordinator()

    fun registerMicOwner(owner: Any, onForceStop: () -> Unit) =
        coordinator.registerMicOwner(owner, onForceStop)

    fun unregisterMicOwner(owner: Any) = coordinator.unregisterMicOwner(owner)

    fun registerPlaybackOwner(owner: Any, onForceStop: () -> Unit) =
        coordinator.registerPlaybackOwner(owner, onForceStop)

    fun unregisterPlaybackOwner(owner: Any) = coordinator.unregisterPlaybackOwner(owner)

    fun beginPlayback(owner: Any): Long = coordinator.beginPlayback(owner)

    fun endPlayback(owner: Any) = coordinator.endPlayback(owner)

    fun prepareMicCapture(owner: Any): VoicePracticeHalfDuplexCoordinator.MicStartTicket =
        coordinator.prepareMicCapture(owner)

    fun isEpochCurrent(epoch: Long): Boolean = coordinator.isEpochCurrent(epoch)

    fun endMicCapture(owner: Any) = coordinator.endMicCapture(owner)
}
