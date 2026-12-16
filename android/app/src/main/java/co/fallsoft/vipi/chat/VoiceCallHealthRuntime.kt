package co.fallsoft.vipi.chat

import co.fallsoft.vipi.media.CallAudioController
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallAudioRouteState
import co.fallsoft.vipi.media.CallHealthClassifier
import co.fallsoft.vipi.media.CallHealthPacket
import co.fallsoft.vipi.media.CallHealthSample
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.media.VoiceCallStatsSnapshot

internal data class VoiceCallHealthTickResult(
    val healthState: CallHealthState,
    val missedSpeechDurationMs: Long,
    val signalRecoveredInClipsMode: Boolean,
)

/**
 * Encapsulates the 500ms `vipi-health` telemetry tick, `CallHealthClassifier` transitions, dynamic
 * RFC 2198 RED escalation, ICE-restart cooldown, and 10-second Instant Clips signal-recovery probe.
 */
internal class VoiceCallHealthRuntime {
    private val classifier = CallHealthClassifier()
    private var localHealthSeq = 0L
    private var lastRemoteHealthSeq = 0L
    private var latestPeerPacket: CallHealthPacket? = null
    @Volatile private var latestStats = VoiceCallStatsSnapshot()
    @Volatile private var lastMediaOrHealthRxMs = 0L
    private val rxTimestampLock = Any()
    private var cleanClipsIntervals = 0
    private var lastIceRestartMonoMs = 0L

    private fun updateLastRxMs(candidateMs: Long, force: Boolean = false) {
        synchronized(rxTimestampLock) {
            if (force || candidateMs > lastMediaOrHealthRxMs) {
                lastMediaOrHealthRxMs = candidateMs
            }
        }
    }

    fun reset(nowMonoMs: Long) {
        classifier.reset()
        localHealthSeq = 0L
        lastRemoteHealthSeq = 0L
        latestPeerPacket = null
        latestStats = VoiceCallStatsSnapshot()
        updateLastRxMs(nowMonoMs, force = true)
        cleanClipsIntervals = 0
        lastIceRestartMonoMs = 0L
    }

    fun resetForRouteOrModeRecovery() {
        classifier.reset()
        cleanClipsIntervals = 0
    }

    fun onConnected(nowMonoMs: Long) {
        updateLastRxMs(nowMonoMs)
    }

    fun onRemoteHealthPacket(packet: CallHealthPacket, nowMonoMs: Long) {
        lastRemoteHealthSeq = packet.seq
        latestPeerPacket = packet
        updateLastRxMs(nowMonoMs)
    }

    fun runTick(
        call: ActiveVoiceCallState,
        engine: VoiceCallMediaEngine,
        audio: CallAudioController?,
        nowMonoMs: Long,
        networkTransition: Boolean,
        onRequestIceRestart: () -> Unit = { engine.restartIce() },
    ): VoiceCallHealthTickResult {
        val pcm = audio?.pcmSnapshot
        val route = audio?.routeState ?: CallAudioRouteState()

        engine.pollHealthStats { stats ->
            latestStats = stats
            updateLastRxMs(stats.lastMediaRxMs)
        }
        val statsSnapshot = latestStats
        val lastRxMs = lastMediaOrHealthRxMs

        val packet =
            CallHealthPacket(
                localVad = pcm?.localVad == true && !call.muted,
                localMuted = call.muted,
                btRoute = route.activeRoute == CallAudioRoute.BLUETOOTH,
                zeroPcmFault = pcm?.rawAllZero == true || pcm?.zeroPcmFault == true,
                seq = ++localHealthSeq,
                echoSeq = lastRemoteHealthSeq,
                rxAudioPkts500ms = statsSnapshot.rxAudioPkts500ms,
                rxLossPermille = statsSnapshot.rxLossPermille,
                concealedMs500ms = statsSnapshot.concealedMs500ms,
                rttMs = statsSnapshot.rttMs,
                sentMonoMs = nowMonoMs and 0xFFFF_FFFFL,
            )
        engine.sendHealthPacket(packet)

        if (call.sessionState == CallSessionState.INSTANT_CLIPS) {
            val clean =
                statsSnapshot.rxLossPermille < CallHealthClassifier.RECOVERY_MAX_LOSS_PERMILLE &&
                    statsSnapshot.concealedMs500ms == 0 &&
                    statsSnapshot.rttMs < CallHealthClassifier.SEVERE_RTT_MS
            cleanClipsIntervals = if (clean) cleanClipsIntervals + 1 else 0
            return VoiceCallHealthTickResult(
                healthState = CallHealthState.CALM,
                missedSpeechDurationMs = 0L,
                signalRecoveredInClipsMode =
                    call.signalRecoveredInClipsMode ||
                        cleanClipsIntervals >= CLIPS_RECOVERY_INTERVALS,
            )
        }

        val assessment =
            classifier.evaluate(
                CallHealthSample(
                    nowMs = nowMonoMs,
                    localVad = packet.localVad,
                    localMuted = packet.localMuted,
                    btRoute = packet.btRoute,
                    zeroPcmFault = packet.zeroPcmFault,
                    networkTransition = networkTransition,
                    lastMediaOrHealthRxMs = lastRxMs,
                    localRxAudioPkts500ms = statsSnapshot.rxAudioPkts500ms,
                    localRxLossPermille = statsSnapshot.rxLossPermille,
                    localConcealedMs500ms = statsSnapshot.concealedMs500ms,
                    rttMs = statsSnapshot.rttMs,
                    peerPacket = latestPeerPacket,
                )
            )
        assessment.earcon?.let { earcon -> audio?.playEarcon(earcon, assessment.hapticTick) }
        if (assessment.shouldEnableRed) {
            engine.setRedEnabled(true)
        }
        if (
            assessment.shouldTriggerIceRestart &&
                nowMonoMs - lastIceRestartMonoMs >= ICE_RESTART_COOLDOWN_MS
        ) {
            lastIceRestartMonoMs = nowMonoMs
            onRequestIceRestart()
        }
        return VoiceCallHealthTickResult(
            healthState = assessment.state,
            missedSpeechDurationMs = assessment.missedSpeechDurationMs,
            signalRecoveredInClipsMode = false,
        )
    }

    companion object {
        private const val CLIPS_RECOVERY_INTERVALS = 20 // 10 seconds of clean probes
        private const val ICE_RESTART_COOLDOWN_MS = 3_000L
    }
}
