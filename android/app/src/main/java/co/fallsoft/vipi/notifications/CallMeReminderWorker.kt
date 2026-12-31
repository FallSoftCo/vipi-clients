package co.fallsoft.vipi.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import co.fallsoft.vipi.MainActivity
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.core.suspendRunCatching
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Local-only WorkManager worker for snoozed `"Call Me"` callback reminders (`Snooze 30m`).
 *
 * Security/privacy invariants:
 * - Zero server state or network calls.
 * - Zero callback topic plaintext or contact names in WorkManager `InputData` or lock-screen copy.
 * - Verifies active signed-in account and absence of pending account deletion before posting.
 */
class CallMeReminderWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val app = applicationContext
            if (
                suspendRunCatching { PrivateDeletionStore(app).load() }
                    .getOrElse { error ->
                        logReminderWarn("deletion_store_read_failed:${error.javaClass.simpleName}")
                        return@withContext Result.success()
                    } != null
            ) {
                return@withContext Result.success()
            }
            val expectedAccount =
                inputData.getString(KEY_ACCOUNT_USER_ID)?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.success()
            if (Authentication(app).userID != expectedAccount) {
                return@withContext Result.success()
            }
            val peerId =
                inputData.getString(KEY_PEER_ID)?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.success()
            val pingId =
                inputData.getString(KEY_PING_ID)?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.success()
            if (MessageReminderWorker.isPeerBlockedInLocalVault(app, expectedAccount, peerId)) {
                return@withContext Result.success()
            }
            if (!PushDelivery.allowed(app)) {
                return@withContext Result.success()
            }
            postSnoozeNotification(app, expectedAccount, peerId, pingId)
            Result.success()
        }

    companion object {
        const val GLOBAL_TAG = "vipi-callme-snooze"
        private const val TAG = "CallMeReminderWorker"
        private const val KEY_ACCOUNT_USER_ID = "account_user_id"
        private const val KEY_PEER_ID = "peer_id"
        private const val KEY_PING_ID = "ping_id"
        private const val CALLME_ALERT_ID = 3
        private const val TAG_PREFIX = "vipi-callme-"

        private fun logReminderWarn(detail: String) {
            runCatching { Log.w(TAG, detail) }
        }

        internal fun peerTag(peer: UUID): String = "$GLOBAL_TAG:$peer"

        internal fun workName(peer: UUID, pingId: String): String = "callme-snooze:$peer:$pingId"

        internal fun notificationTag(peerId: String, pingId: String): String =
            "$TAG_PREFIX$peerId:" + UUID.nameUUIDFromBytes(pingId.toByteArray())

        private fun postSnoozeNotification(
            context: Context,
            accountUserId: String,
            peerId: String,
            pingId: String,
        ) {
            val tag = notificationTag(peerId, pingId)
            val intent =
                Intent(context, MainActivity::class.java)
                    .setAction(MessageReminderWorker.ACTION_OPEN_REMINDER)
                    .setIdentifier(tag)
                    .putExtra(MessageReminderWorker.EXTRA_ACCOUNT, accountUserId)
                    .putExtra(
                        MessageReminderWorker.EXTRA_CONVERSATION_TYPE,
                        MessageReminderWorker.TYPE_DIRECT,
                    )
                    .putExtra(MessageReminderWorker.EXTRA_TARGET_ID, peerId)
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending =
                PendingIntent.getActivity(
                    context,
                    tag.hashCode(),
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            NotificationTaxonomy.ensureTypedChannels(context)
            val title = context.getString(R.string.callme_snooze_notification_title)
            val body = context.getString(R.string.callme_snooze_notification_body)
            val publicVersion =
                NotificationCompat.Builder(context, NotificationTaxonomy.CHANNEL_DM_MESSAGES)
                    .setSmallIcon(R.drawable.vipi_notification)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .build()
            val notification =
                NotificationCompat.Builder(context, NotificationTaxonomy.CHANNEL_DM_MESSAGES)
                    .setSmallIcon(R.drawable.vipi_notification)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setContentIntent(pending)
                    .setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(publicVersion)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .build()
            try {
                NotificationManagerCompat.from(context).notify(tag, CALLME_ALERT_ID, notification)
            } catch (error: SecurityException) {
                logReminderWarn("post_permission_revoked:${error.javaClass.simpleName}")
            }
        }

        internal fun scheduleSnooze(
            context: Context,
            accountUserId: String,
            peer: UUID,
            pingId: String,
            delayMs: Long = CallMePayload.SNOOZE_DURATION_MS,
        ) {
            val safeDelayMs = delayMs.coerceAtLeast(1_000L)
            val request =
                OneTimeWorkRequestBuilder<CallMeReminderWorker>()
                    .setInitialDelay(safeDelayMs, TimeUnit.MILLISECONDS)
                    .setInputData(
                        workDataOf(
                            KEY_ACCOUNT_USER_ID to accountUserId,
                            KEY_PEER_ID to peer.toString(),
                            KEY_PING_ID to pingId,
                        )
                    )
                    .addTag(GLOBAL_TAG)
                    .addTag(peerTag(peer))
                    .build()
            workManagerIfInitialized(context)
                ?.enqueueUniqueWork(workName(peer, pingId), ExistingWorkPolicy.REPLACE, request)
        }

        internal fun cancelPeer(context: Context, peer: UUID) {
            workManagerIfInitialized(context)?.cancelAllWorkByTag(peerTag(peer))
            val peerPrefix = "$TAG_PREFIX$peer:"
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val compat = NotificationManagerCompat.from(context)
                nm.activeNotifications
                    .filter {
                        it.id == CALLME_ALERT_ID && it.tag?.startsWith(peerPrefix) == true
                    }
                    .forEach { compat.cancel(it.tag, it.id) }
            }
                .onFailure { error ->
                    logReminderWarn("cancel_peer_active_failed:${error.javaClass.simpleName}")
                }
        }

        internal fun cancelAll(context: Context) {
            workManagerIfInitialized(context)?.cancelAllWorkByTag(GLOBAL_TAG)
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val compat = NotificationManagerCompat.from(context)
                nm.activeNotifications
                    .filter {
                        it.id == CALLME_ALERT_ID && it.tag?.startsWith(TAG_PREFIX) == true
                    }
                    .forEach { compat.cancel(it.tag, it.id) }
            }
                .onFailure { error ->
                    logReminderWarn("cancel_all_active_failed:${error.javaClass.simpleName}")
                }
        }
    }
}
