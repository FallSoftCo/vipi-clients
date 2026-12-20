package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.media.CallAudioRoute
import co.fallsoft.vipi.media.CallEndReason
import co.fallsoft.vipi.media.CallHealthState
import co.fallsoft.vipi.media.CallSessionState
import co.fallsoft.vipi.media.CallSignalPayload
import co.fallsoft.vipi.notifications.CallMeReminderWorker
import co.fallsoft.vipi.transport.TurnCredentialsClient
import co.fallsoft.vipi.transport.TurnCredentialsResult
import java.util.UUID
import kotlinx.coroutines.launch

internal enum class CallTrustGateResult {
    ALLOWED,
    SELF_CALL,
    BLOCKED_PEER,
    UNTRUSTED_MESSAGE_REQUEST,
    IDENTITY_CHANGED_UNVERIFIED,
}

internal data class InstantClipItem(
    val id: String,
    val outgoing: Boolean,
    val durationMs: Int,
    val bytes: ByteArray,
    val mime: String,
    val createdAtMs: Long,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is InstantClipItem) return false
        return id == other.id &&
            outgoing == other.outgoing &&
            durationMs == other.durationMs &&
            mime == other.mime &&
            createdAtMs == other.createdAtMs &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var r = id.hashCode()
        r = 31 * r + outgoing.hashCode()
        r = 31 * r + durationMs
        r = 31 * r + mime.hashCode()
        r = 31 * r + createdAtMs.hashCode()
        r = 31 * r + bytes.contentHashCode()
        return r
    }
}

internal data class ActiveVoiceCallState(
    val callId: String,
    val peer: UUID,
    val peerName: String,
    val sessionState: CallSessionState,
    val healthState: CallHealthState = CallHealthState.CALM,
    val muted: Boolean = false,
    val speakerEnabled: Boolean = false,
    val audioRoute: CallAudioRoute = CallAudioRoute.EARPIECE,
    val availableRoutes: Set<CallAudioRoute> =
        setOf(CallAudioRoute.EARPIECE, CallAudioRoute.SPEAKER),
    val bluetoothDeviceName: String? = null,
    val connectedAtMs: Long? = null,
    val missedSpeechDurationMs: Long = 0L,
    val isPreRingWarm: Boolean = false,
    val micEnabledOnEngine: Boolean = false,
    val instantClips: List<InstantClipItem> = emptyList(),
    val recordingInstantClip: Boolean = false,
    val playingClipId: String? = null,
    val clipSlowSpeed: Boolean = false,
    val signalRecoveredInClipsMode: Boolean = false,
    val showLeaveCallMeOffer: Boolean = false,
    val endReason: CallEndReason? = null,
    val localDtlsFingerprint: String? = null,
    val remoteDtlsFingerprint: String? = null,
    val dtlsFingerprintPrefix: String? = null,
)

internal interface CallSessionHandle {
    val sessionAccountId: UUID?
    val isSessionClosed: Boolean

    fun createCallSignalingBridge(): CallSignalingBridge
}

internal interface CallSignalingBridge {
    val accountId: UUID?
    val vault: VaultStore?
    val blockedPeers: Set<UUID>
    val peersNeedingRecovery: Set<UUID>
    val isUsable: Boolean
        get() = true

    val sessionHandle: CallSessionHandle?
        get() = null

    fun peerDisplayName(peer: UUID): String

    suspend fun fetchTurnCredentials(): TurnCredentialsResult

    fun sendSignal(peer: UUID, signal: CallSignalPayload)

    fun resolveCallMeOnConnected(peer: UUID, nowMs: Long)
}

internal class ChatSessionCallBridge(private val session: ChatSession) : CallSignalingBridge {
    override val accountId: UUID?
        get() = session.profile?.id

    override val vault: VaultStore?
        get() = session.sessionVault

    override val blockedPeers: Set<UUID>
        get() = session.blockedPeers

    override val peersNeedingRecovery: Set<UUID>
        get() = session.peersNeedingRecovery

    override val isUsable: Boolean
        get() = !session.isSessionClosed && session.ready

    override val sessionHandle: CallSessionHandle
        get() = session

    fun wraps(candidate: ChatSession): Boolean = session === candidate

    override fun peerDisplayName(peer: UUID): String = session.name(peer)

    override suspend fun fetchTurnCredentials(): TurnCredentialsResult {
        val device = session.eventDevice() ?: return TurnCredentialsClient.fallbackResult()
        return TurnCredentialsClient.fetch(session.sessionApi, device)
    }

    override fun sendSignal(peer: UUID, signal: CallSignalPayload) {
        if (session.isSessionClosed || !session.ready) return
        runCatching {
            session.enqueueCallSignal(peer, signal)
            session.sessionMediaScope.launch { session.synchronize() }
        }
    }

    override fun resolveCallMeOnConnected(peer: UUID, nowMs: Long) {
        val store = session.sessionVault ?: return
        val resolved = CallMeStore.resolveOnCallConnected(store, peer.toString(), nowMs)
        CallMeReminderWorker.cancelPeer(session.appContext, peer)
        if (resolved != null) {
            if (!resolved.outgoing && session.ready && !session.isSessionClosed) {
                val followUp = CallMePayload.createFollowUp(resolved.payload, CallMeAction.RESOLVED)
                runCatching {
                    session.sendWithFeatures(
                        text = followUp.plainTextFallback(),
                        peer = peer,
                        features = ChatFeatures(callMe = followUp),
                        silent = true,
                    )
                    session.sessionMediaScope.launch { session.synchronize() }
                }
            }
            session.bumpRevision()
        }
    }
}

internal fun evaluatePeerVoiceCallGate(
    bridge: CallSignalingBridge,
    peer: UUID,
): CallTrustGateResult {
    val vault = bridge.vault ?: return CallTrustGateResult.UNTRUSTED_MESSAGE_REQUEST
    if (peer == vault.account || peer == bridge.accountId) return CallTrustGateResult.SELF_CALL
    if (
        peer in bridge.blockedPeers ||
            vault.transaction { MessageRequests.isBlockedInTransaction(vault, peer) }
    ) {
        return CallTrustGateResult.BLOCKED_PEER
    }
    if (!MessageRequests.isTrusted(vault, peer)) {
        return CallTrustGateResult.UNTRUSTED_MESSAGE_REQUEST
    }
    if (
        peer in bridge.peersNeedingRecovery ||
            vault.transaction { vault.get("peer-recovery-needed", peer.toString()) != null }
    ) {
        return CallTrustGateResult.IDENTITY_CHANGED_UNVERIFIED
    }
    return CallTrustGateResult.ALLOWED
}
