package co.fallsoft.vipi.notifications

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import co.fallsoft.vipi.MainActivity
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.ReminderPreset
import co.fallsoft.vipi.chat.ReminderScheduleCalculator
import co.fallsoft.vipi.chat.SavedMessageWorkName
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.ConversationRef
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Returns the shared [WorkManager] instance when WorkManager is initialized OR the application
 * implements [Configuration.Provider] (allowing WorkManager's lazy initialization when
 * `WorkManagerInitializer` is disabled in the manifest). Never swallows `SecurityException`,
 * `NullPointerException`, serialization errors, or unrelated runtime faults.
 */
internal fun workManagerIfInitialized(
    context: Context,
    isInitialized: () -> Boolean = WorkManager::isInitialized,
    provider: (Context) -> WorkManager = WorkManager::getInstance,
): WorkManager? {
    val app = context.applicationContext ?: context
    if (!isInitialized() && app !is Configuration.Provider) return null
    return try {
        provider(app)
    } catch (error: IllegalStateException) {
        if (error.message?.contains("WorkManager is not initialized", ignoreCase = true) == true) {
            null
        } else {
            throw error
        }
    }
}

/**
 * Local-only WorkManager worker for private "Remind me" message notifications.
 *
 * Security/privacy invariants:
 * - Zero server state or network calls.
 * - Zero message plaintext or contact names in WorkManager `InputData` or on the lock screen.
 * - Verifies the active signed-in account and absence of pending account deletion before posting.
 */
class MessageReminderWorker(context: Context, parameters: WorkerParameters) :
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
            val conversationType =
                inputData.getString(KEY_CONVERSATION_TYPE)?.takeIf {
                    it == TYPE_DIRECT || it == TYPE_GROUP
                } ?: return@withContext Result.success()
            val targetId =
                inputData.getString(KEY_TARGET_ID)?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.success()
            val messageId =
                inputData.getString(KEY_MESSAGE_ID)?.takeIf { it.isNotBlank() }
                    ?: return@withContext Result.success()
            if (
                conversationType == TYPE_DIRECT &&
                    isPeerBlockedInLocalVault(app, expectedAccount, targetId)
            ) {
                return@withContext Result.success()
            }
            if (!PushDelivery.allowed(app)) {
                return@withContext Result.success()
            }
            postReminderNotification(app, expectedAccount, conversationType, targetId, messageId)
            Result.success()
        }

    companion object {
        internal fun isPeerBlockedInLocalVault(
            context: Context,
            userID: String,
            peerId: String,
        ): Boolean {
            val profileKey =
                "profile-" +
                    MessageDigest.getInstance("SHA-256")
                        .digest(userID.toByteArray(Charsets.UTF_8))
                        .joinToString("") { "%02x".format(it) }
            val profileJson =
                runCatching { PrivateRecords(context).read(profileKey) }
                    .onFailure { error ->
                        logReminderWarn("profile_read_failed:${error.javaClass.simpleName}")
                    }
                    .getOrNull() ?: return false
            val accountId =
                runCatching { UUID.fromString(profileJson.optString("id")) }
                    .onFailure { error ->
                        logReminderWarn("profile_id_invalid:${error.javaClass.simpleName}")
                    }
                    .getOrNull() ?: return false
            val dbFile = File(context.noBackupFilesDir, "messages/$accountId/messages.sqlite")
            if (!dbFile.exists()) return false
            // Fail closed if an existing encrypted vault cannot be read.
            return runCatching {
                    MessageVault(context, accountId).use { vault ->
                        vault.transaction { vault.get("blocked", peerId) != null }
                    }
                }
                .onFailure { error ->
                    logReminderWarn("vault_block_check_failed:${error.javaClass.simpleName}")
                }
                .getOrDefault(true)
        }

        private const val TAG = "MessageReminderWorker"

        private fun logReminderWarn(detail: String) {
            runCatching { Log.w(TAG, detail) }
        }

        const val ACTION_OPEN_REMINDER = "co.fallsoft.vipi.OPEN_REMINDER"
        const val EXTRA_ACCOUNT = "notification_account"
        const val EXTRA_CONVERSATION_TYPE = "reminder_conversation_type"
        const val EXTRA_TARGET_ID = "reminder_target_id"
        const val EXTRA_MESSAGE_ID = "reminder_message_id"

        internal const val TYPE_DIRECT = "direct"
        internal const val TYPE_GROUP = "group"

        private const val KEY_ACCOUNT_USER_ID = "account_user_id"
        private const val KEY_CONVERSATION_TYPE = "conversation_type"
        private const val KEY_TARGET_ID = "target_id"
        private const val KEY_MESSAGE_ID = "message_id"
        private const val REMINDER_ALERT_ID = 2
        private const val REMINDER_TAG_PREFIX = "vipi-reminder-"

        internal fun notificationTag(
            conversationType: String,
            targetId: String,
            messageId: String,
        ): String =
            "$REMINDER_TAG_PREFIX$conversationType:$targetId:" +
                UUID.nameUUIDFromBytes(messageId.toByteArray())

        internal fun buildIntent(
            context: Context,
            accountUserId: String,
            conversationType: String,
            targetId: String,
            messageId: String,
        ): Intent =
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_REMINDER)
                .setIdentifier(notificationTag(conversationType, targetId, messageId))
                .putExtra(EXTRA_ACCOUNT, accountUserId)
                .putExtra(EXTRA_CONVERSATION_TYPE, conversationType)
                .putExtra(EXTRA_TARGET_ID, targetId)
                .putExtra(EXTRA_MESSAGE_ID, messageId)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        private fun postReminderNotification(
            context: Context,
            accountUserId: String,
            conversationType: String,
            targetId: String,
            messageId: String,
        ) {
            val tag = notificationTag(conversationType, targetId, messageId)
            val intent = buildIntent(context, accountUserId, conversationType, targetId, messageId)
            val requestCode = tag.hashCode()
            val pending =
                PendingIntent.getActivity(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            NotificationTaxonomy.ensureTypedChannels(context)
            val channelId =
                if (conversationType == TYPE_GROUP) {
                    NotificationTaxonomy.CHANNEL_GROUP_MESSAGES
                } else {
                    NotificationTaxonomy.CHANNEL_DM_MESSAGES
                }
            val title = context.getString(R.string.reminder_notification_title)
            val body = context.getString(R.string.reminder_notification_body)
            val publicVersion =
                NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.vipi_notification)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .build()
            val notification =
                NotificationCompat.Builder(context, channelId)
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
                NotificationManagerCompat.from(context).notify(tag, REMINDER_ALERT_ID, notification)
            } catch (error: SecurityException) {
                logReminderWarn("post_permission_revoked:${error.javaClass.simpleName}")
            }
        }

        internal fun schedule(
            context: Context,
            accountUserId: String,
            ref: ConversationRef,
            messageId: UUID,
            preset: ReminderPreset,
            nowMs: Long = System.currentTimeMillis(),
        ): Long {
            val triggerAtMs = ReminderScheduleCalculator.computeTriggerEpochMs(preset, nowMs)
            val delayMs = (triggerAtMs - nowMs).coerceAtLeast(1_000L)
            val (convType, targetId) =
                when (ref) {
                    is ConversationRef.Direct -> TYPE_DIRECT to ref.peer.toString()
                    is ConversationRef.Group -> TYPE_GROUP to ref.groupID.toString()
                }
            val workName = SavedMessageWorkName.uniqueWorkName(ref.storageKey, messageId.toString())
            val request =
                OneTimeWorkRequestBuilder<MessageReminderWorker>()
                    .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
                    .setInputData(
                        workDataOf(
                            KEY_ACCOUNT_USER_ID to accountUserId,
                            KEY_CONVERSATION_TYPE to convType,
                            KEY_TARGET_ID to targetId,
                            KEY_MESSAGE_ID to messageId.toString(),
                        )
                    )
                    .addTag(SavedMessageWorkName.GLOBAL_TAG)
                    .addTag(SavedMessageWorkName.conversationTag(ref.storageKey))
                    .build()
            workManagerIfInitialized(context)
                ?.enqueueUniqueWork(workName, ExistingWorkPolicy.REPLACE, request)
            return triggerAtMs
        }

        internal fun cancelMessage(context: Context, ref: ConversationRef, messageId: UUID) {
            val workName = SavedMessageWorkName.uniqueWorkName(ref.storageKey, messageId.toString())
            workManagerIfInitialized(context)?.cancelUniqueWork(workName)
            val (convType, targetId) =
                when (ref) {
                    is ConversationRef.Direct -> TYPE_DIRECT to ref.peer.toString()
                    is ConversationRef.Group -> TYPE_GROUP to ref.groupID.toString()
                }
            runCatching {
                NotificationManagerCompat.from(context)
                    .cancel(
                        notificationTag(convType, targetId, messageId.toString()),
                        REMINDER_ALERT_ID,
                    )
            }
                .onFailure { error ->
                    logReminderWarn("cancel_message_active_failed:${error.javaClass.simpleName}")
                }
        }

        internal fun cancelConversation(context: Context, ref: ConversationRef) {
            val tag = SavedMessageWorkName.conversationTag(ref.storageKey)
            workManagerIfInitialized(context)?.cancelAllWorkByTag(tag)
            val (convType, targetId) =
                when (ref) {
                    is ConversationRef.Direct -> TYPE_DIRECT to ref.peer.toString()
                    is ConversationRef.Group -> TYPE_GROUP to ref.groupID.toString()
                }
            val convPrefix = "$REMINDER_TAG_PREFIX$convType:$targetId:"
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val compat = NotificationManagerCompat.from(context)
                nm.activeNotifications
                    .filter {
                        it.id == REMINDER_ALERT_ID && it.tag?.startsWith(convPrefix) == true
                    }
                    .forEach { compat.cancel(it.tag, it.id) }
            }
                .onFailure { error ->
                    logReminderWarn(
                        "cancel_conversation_active_failed:${error.javaClass.simpleName}"
                    )
                }
        }

        internal fun cancelAll(context: Context) {
            workManagerIfInitialized(context)?.cancelAllWorkByTag(SavedMessageWorkName.GLOBAL_TAG)
            clearPostedReminders(context)
        }

        internal fun clearPostedReminders(context: Context) {
            runCatching {
                val nm = context.getSystemService(NotificationManager::class.java) ?: return
                val compat = NotificationManagerCompat.from(context)
                nm.activeNotifications
                    .filter {
                        it.id == REMINDER_ALERT_ID &&
                            it.tag?.startsWith(REMINDER_TAG_PREFIX) == true
                    }
                    .forEach { compat.cancel(it.tag, it.id) }
            }
                .onFailure { error ->
                    logReminderWarn("clear_posted_failed:${error.javaClass.simpleName}")
                }
        }
    }
}
