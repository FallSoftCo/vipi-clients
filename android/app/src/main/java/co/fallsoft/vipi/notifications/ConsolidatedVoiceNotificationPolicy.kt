package co.fallsoft.vipi.notifications

import java.util.concurrent.ConcurrentHashMap

/**
 * Enforces the single consolidated notification invariant for voice messages and walkies:
 * - Strictly ONE notification per conversation tag/ID (`ALERT_ID`), never a separate caption alert.
 * - Re-posting or updating the exact same `(tag, messageId)` always sets `onlyAlertOnce = true` and
 *   reuses the exact same notification ID so it never alerts twice.
 */
internal object ConsolidatedVoiceNotificationPolicy {
    fun resolveConsolidatedNotificationId(defaultAlertId: Int = PushDelivery.ALERT_ID): Int =
        defaultAlertId

    fun shouldOnlyAlertOnce(previousMessageId: String?, nextMessageId: String?): Boolean =
        !previousMessageId.isNullOrBlank() &&
            !nextMessageId.isNullOrBlank() &&
            previousMessageId == nextMessageId

    fun shouldSuppressDuplicateAlert(
        previousMessageId: String?,
        nextMessageId: String?,
        hasContentUpdate: Boolean = false,
    ): Boolean = shouldOnlyAlertOnce(previousMessageId, nextMessageId) && !hasContentUpdate

    fun consolidateVoiceBody(
        sanitizedTranscript: String?,
        fallbackLabel: String,
        formatWithTranscript: (String, String) -> String,
    ): String =
        if (!sanitizedTranscript.isNullOrBlank()) {
            formatWithTranscript(sanitizedTranscript, fallbackLabel)
        } else {
            fallbackLabel
        }
}

/**
 * Tracks the last alerted message ID per notification tag so overlapping push/WebSocket/worker
 * wakes or in-place updates for the same message ID always reuse `ALERT_ID` with
 * `setOnlyAlertOnce(true)` instead of double-alerting.
 */
internal class ConsolidatedNotificationTracker {
    private val lastAlertedByTag = ConcurrentHashMap<String, String>()

    fun isSameMessageUpdate(tag: String?, messageId: String?): Boolean {
        if (tag.isNullOrBlank() || messageId.isNullOrBlank()) return false
        return ConsolidatedVoiceNotificationPolicy.shouldOnlyAlertOnce(
            previousMessageId = lastAlertedByTag[tag],
            nextMessageId = messageId,
        )
    }

    fun recordPosted(tag: String?, messageId: String?): Boolean {
        if (tag.isNullOrBlank() || messageId.isNullOrBlank()) return false
        val previous = lastAlertedByTag.put(tag, messageId)
        return ConsolidatedVoiceNotificationPolicy.shouldOnlyAlertOnce(previous, messageId)
    }

    fun clearTag(tag: String?) {
        if (!tag.isNullOrBlank()) lastAlertedByTag.remove(tag)
    }

    fun clearAll() {
        lastAlertedByTag.clear()
    }
}
