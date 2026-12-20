package co.fallsoft.vipi.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import co.fallsoft.vipi.chat.VoiceCallController

/**
 * Non-exported receiver handling incoming-call notification Decline taps immediately without
 * launching a foreground Activity.
 */
class IncomingCallActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != PushDelivery.ACTION_DECLINE_CALL) return
        val callId = intent.getStringExtra("notification_call_id")
        PushDelivery.clearIncomingCall(context.applicationContext, callId)
        if (!callId.isNullOrBlank()) {
            VoiceCallController.declineIncomingCallFromNotification(callId)
        }
    }
}
