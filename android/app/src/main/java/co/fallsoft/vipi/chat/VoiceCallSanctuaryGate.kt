package co.fallsoft.vipi.chat

import android.content.Context
import co.fallsoft.vipi.alonetime.AloneTimeSanctuaryGate
import co.fallsoft.vipi.alonetime.SanctuaryGateDecision
import java.util.UUID

/**
 * Connects [VoiceCallController] to the synchronous [AloneTimeSanctuaryGate] snapshot so active
 * Alone Time silently holds non-VIP incoming calls while letting up to 2 VIP friends break through.
 */
internal object VoiceCallSanctuaryGate {
    fun evaluateIncomingCall(
        context: Context?,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): SanctuaryGateDecision =
        AloneTimeSanctuaryGate.evaluateIncoming(
            context = context,
            peerId = peer.toString(),
            nowMs = nowMs,
        )

    fun isIncomingCallSilenced(
        context: Context?,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean =
        evaluateIncomingCall(context, peer, nowMs) == SanctuaryGateDecision.SUPPRESS_NON_VIP

    fun isIncomingCallSilenced(
        bridge: CallSignalingBridge,
        peer: UUID,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean =
        isIncomingCallSilenced((bridge as? ChatSessionCallBridge)?.sessionContext, peer, nowMs)
}
