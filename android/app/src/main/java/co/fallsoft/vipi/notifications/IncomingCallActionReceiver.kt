package co.fallsoft.vipi.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.core.suspendRunCatching
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Non-exported receiver handling incoming-call notification Decline taps immediately without
 * launching a foreground Activity. Uses `goAsync()` with a bounded timeout so `HANGUP(DECLINED)`
 * acquires a transient `DeliverySessions` lease and transmits even when `activeBridge == null`.
 */
class IncomingCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PushDelivery.ACTION_DECLINE_CALL) return
        val app = context.applicationContext
        val callId = intent.getStringExtra("notification_call_id")
        val expectedAccount = intent.getStringExtra("notification_account")
        val peerHint =
            intent.getStringExtra("notification_call_peer")?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()
            }
        PushDelivery.clearIncomingCall(app, callId)
        if (callId.isNullOrBlank()) return
        val pendingResult = goAsync()
        if (pendingResult == null) {
            VoiceCallController.declineIncomingCallFromNotification(callId)
            return
        }
        flushScope.launch {
            try {
                withTimeoutOrNull(RECEIVER_FLUSH_TIMEOUT_MS) {
                    suspendRunCatching {
                        VoiceCallController.declineIncomingCallFromNotificationAndFlush(
                            context = app,
                            callId = callId,
                            expectedAccount = expectedAccount,
                            peerHint = peerHint,
                        )
                    }
                }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    private companion object {
        const val RECEIVER_FLUSH_TIMEOUT_MS = 7_500L
        val flushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
