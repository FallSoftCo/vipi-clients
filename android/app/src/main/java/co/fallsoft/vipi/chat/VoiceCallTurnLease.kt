package co.fallsoft.vipi.chat

import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.media.CallSignalType
import co.fallsoft.vipi.media.VoiceCallMediaEngine
import co.fallsoft.vipi.transport.IceServerConfig
import co.fallsoft.vipi.transport.TurnCredentialsClient
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Coordinates ephemeral TURN credential lifetime, background FCM incoming-offer warm-up leases, and
 * single-flight ICE-restart TURN refreshes for [VoiceCallController].
 */
internal class VoiceCallTurnLeaseCoordinator(
    private val scope: CoroutineScope,
    private val monoClockMs: () -> Long,
    private val wallClockMs: () -> Long,
) {
    internal var turnExpiresAtMonoMs = 0L
        private set

    internal var turnFromFallback = false
        private set

    private var turnRefreshInFlight = false
    private var turnRefreshJob: Job? = null
    private var lastFallbackRefreshAttemptMonoMs = Long.MIN_VALUE
    private var warmupJob: Job? = null
    @Volatile private var warmupDone: CompletableDeferred<Unit>? = null
    @Volatile private var warmupSession: CallSessionHandle? = null

    fun recordTurnCredentials(turn: TurnCredentialsResult) {
        turnFromFallback = turn.fromFallback
        turnExpiresAtMonoMs = monoClockMs() + (turn.ttlSeconds.toLong().coerceAtLeast(60L) * 1_000L)
        if (!turn.fromFallback) lastFallbackRefreshAttemptMonoMs = Long.MIN_VALUE
    }

    fun shouldRefreshTurnCredentials(nowMonoMs: Long = monoClockMs()): Boolean =
        turnFromFallback || turnExpiresAtMonoMs <= nowMonoMs + TURN_REFRESH_MARGIN_MS

    fun reset() {
        warmupJob?.cancel()
        warmupJob = null
        warmupDone?.complete(Unit)
        warmupDone = null
        warmupSession = null
        turnRefreshJob?.cancel()
        turnRefreshJob = null
        turnExpiresAtMonoMs = 0L
        turnFromFallback = false
        turnRefreshInFlight = false
        lastFallbackRefreshAttemptMonoMs = Long.MIN_VALUE
    }

    fun launchIncomingOfferWarmup(
        bridge: CallSignalingBridge,
        engine: VoiceCallMediaEngine,
        engineGen: Long,
        peer: UUID,
        signal: CallSignalPayload,
        isCallStillActive: (String) -> Boolean,
        closeStaleEngine: (String, VoiceCallMediaEngine, Long) -> Unit,
        onOfferPrepared:
            (VoiceCallMediaEngine, List<IceServerConfig>, CallSignalPayload, UUID) -> Boolean,
        onRingingFallbackBuffer: (UUID, CallSignalPayload) -> Unit,
    ) {
        warmupJob?.cancel()
        warmupDone?.complete(Unit)
        val done = CompletableDeferred<Unit>()
        warmupDone = done
        warmupSession = bridge.sessionHandle
        warmupJob = scope.launch {
            try {
                val turn =
                    suspendRunCatching {
                        withTimeoutOrNull(TURN_FETCH_TIMEOUT_MS) {
                            bridge.fetchTurnCredentials()
                        }
                    }
                        .getOrNull() ?: TurnCredentialsClient.fallbackResult()
                if (!isCallStillActive(signal.callId)) {
                    closeStaleEngine(signal.callId, engine, engineGen)
                    return@launch
                }
                recordTurnCredentials(turn)
                val shouldSendRinging = onOfferPrepared(engine, turn.iceServers, signal, peer)
                if (shouldSendRinging) {
                    val ringing =
                        CallSignalPayload(
                            callId = signal.callId,
                            type = CallSignalType.RINGING,
                            sentAtMs = wallClockMs(),
                            preRingWarm = true,
                        )
                    val sent =
                        try {
                            if (bridge.isUsable) bridge.sendSignalAndAwait(peer, ringing) else false
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        }
                    if (!sent) {
                        onRingingFallbackBuffer(peer, ringing)
                    }
                }
            } finally {
                if (warmupDone === done) {
                    warmupDone = null
                    warmupSession = null
                }
                done.complete(Unit)
            }
        }
    }

    suspend fun awaitWarmupForSession(session: CallSessionHandle, timeoutMs: Long) {
        val done = if (warmupSession === session) warmupDone else null
        if (done == null || done.isCompleted) return
        val boundedMs = timeoutMs.coerceIn(250L, MAX_WARMUP_LEASE_TIMEOUT_MS)
        withTimeoutOrNull(boundedMs) { done.await() }
    }

    private fun isFallbackCooldownActive(nowMonoMs: Long): Boolean {
        val last = lastFallbackRefreshAttemptMonoMs
        return last != Long.MIN_VALUE && nowMonoMs - last in 0L until FALLBACK_REFRESH_COOLDOWN_MS
    }

    fun triggerIceRestartWithTurnRefresh(
        callId: String,
        engine: VoiceCallMediaEngine,
        bridge: CallSignalingBridge?,
        isRecoveringOrFailed: Boolean = false,
        isStillOwned: (String, VoiceCallMediaEngine) -> Boolean,
    ) {
        val nowMono = monoClockMs()
        if (bridge == null || !shouldRefreshTurnCredentials(nowMono)) {
            engine.restartIce()
            return
        }
        val priorWasFallback = turnFromFallback
        if (priorWasFallback && !isRecoveringOrFailed && isFallbackCooldownActive(nowMono)) {
            return
        }
        if (turnRefreshInFlight) return
        turnRefreshInFlight = true
        if (priorWasFallback) lastFallbackRefreshAttemptMonoMs = nowMono
        turnRefreshJob = scope.launch {
            try {
                val fresh =
                    suspendRunCatching {
                        withTimeoutOrNull(TURN_FETCH_TIMEOUT_MS) {
                            bridge.fetchTurnCredentials()
                        }
                    }
                        .getOrNull() ?: TurnCredentialsClient.fallbackResult()
                if (!isStillOwned(callId, engine)) return@launch
                recordTurnCredentials(fresh)
                // Avoid needless ICE restarts when both prior and fresh configs remain fallback
                // STUN-only unless the call is already recovering or failed.
                if (priorWasFallback && fresh.fromFallback && !isRecoveringOrFailed) {
                    return@launch
                }
                engine.updateIceServersAndRestartIce(fresh.iceServers)
            } finally {
                turnRefreshInFlight = false
                turnRefreshJob = null
            }
        }
    }

    companion object {
        internal const val TURN_REFRESH_MARGIN_MS = 120_000L
        internal const val TURN_FETCH_TIMEOUT_MS = 4_000L
        internal const val MAX_WARMUP_LEASE_TIMEOUT_MS = 6_000L
        internal const val FALLBACK_REFRESH_COOLDOWN_MS = 15_000L
    }
}
