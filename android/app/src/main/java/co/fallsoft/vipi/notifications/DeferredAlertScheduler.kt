package co.fallsoft.vipi.notifications

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.UserManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import co.fallsoft.vipi.MainActivity
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.PrivateDeletionStore
import co.fallsoft.vipi.chat.DueReleaseBatchResult
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.HeldConversationMeta
import co.fallsoft.vipi.chat.ReleasedConversationAlert
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.crypto.VaultStore
import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/*
 * DeferredAlertScheduler — Android Phase 1 Etiquette release scheduler combining AlarmManager
 * (`setAndAllowWhileIdle` / exact-when-permitted without restricted `USE_EXACT_ALARM`) + durable
 * `WorkManager` fallback + Direct-Boot-safe `BOOT_COMPLETED` / `MY_PACKAGE_REPLACED` re-arming.
 *
 * Security & privacy invariants:
 * - Zero message plaintext or sender names in PendingIntents, WorkManager InputData, or
 *   `PrivateRecords` schedule index.
 * - At most 1 pending alarm + 1 unique WorkManager job + 1 collapsed notification per conversation
 *   (even across a 12-message burst).
 * - Atomic `cancelForConversation(...)` and `cancelAll(...)` on early open, block, mute,
 *   identity-change, sign-out, and `AccountDeletion.eraseLocal`.
 */
internal data class DeferredAlertScheduleEntry(
    val accountUserId: String,
    val accountId: UUID,
    val conversationId: UUID,
    val isGroup: Boolean,
    val releaseAtMs: Long,
    val heldCount: Int,
) {
    val conversationKey: String
        get() = EtiquetteHoldStore.conversationKey(conversationId, isGroup)
}

internal object DeferredAlertScheduler {
    private const val TAG = "DeferredAlertSched"
    const val ACTION_FIRE_DEFERRED_ALERT = "co.fallsoft.vipi.FIRE_DEFERRED_ALERT"
    const val GLOBAL_WORK_TAG = "vipi-deferred-alerts"
    private const val PRIVATE_RECORD_KEY = "deferred-alert-schedule"
    private const val DEFERRED_ALERT_ID = 3
    private const val DEFERRED_TAG_PREFIX = "vipi-deferred-"
    internal const val KEY_ACCOUNT_USER_ID = "account_user_id"
    internal const val KEY_ACCOUNT_UUID = "account_uuid"
    internal const val KEY_CONVERSATION_KEY = "conversation_key"
    private val scheduleLock = Any()

    fun uniqueWorkName(conversationKey: String): String = "vipi-deferred-alert:$conversationKey"

    fun conversationWorkTag(conversationKey: String): String = "vipi-deferred-conv:$conversationKey"

    fun notificationTag(accountUserId: String, conversationKey: String): String =
        DEFERRED_TAG_PREFIX +
            UUID.nameUUIDFromBytes("$accountUserId/$conversationKey".toByteArray())

    fun alarmRequestCode(accountUserId: String, conversationKey: String): Int =
        ("deferred:$accountUserId:$conversationKey".hashCode() and 0x7FFF_FFFF).coerceAtLeast(1)

    internal fun isUserUnlocked(context: Context): Boolean =
        runCatching { context.getSystemService(UserManager::class.java)?.isUserUnlocked }
            .getOrNull() ?: true

    fun scheduleOrUpdate(
        context: Context,
        accountUserId: String,
        accountId: UUID,
        meta: HeldConversationMeta,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val app = context.applicationContext ?: context
        if (meta.muted || meta.heldCount <= 0) {
            cancelForConversation(app, meta.conversationKey, accountUserId)
            return false
        }
        val entry =
            DeferredAlertScheduleEntry(
                accountUserId = accountUserId,
                accountId = accountId,
                conversationId = meta.conversationId,
                isGroup = meta.isGroup,
                releaseAtMs = meta.nextReleaseAtMs,
                heldCount = meta.heldCount,
            )
        synchronized(scheduleLock) {
            val map = loadScheduleMapLocked(app)
            map[entry.conversationKey] = entry
            saveScheduleMapLocked(app, map)
            armOsTriggersLocked(app, entry, nowMs)
        }
        return true
    }

    fun syncFromVault(
        context: Context,
        accountUserId: String,
        accountId: UUID,
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val app = context.applicationContext ?: context
        val metas = EtiquetteHoldStore.allPendingConversationMetas(vault)
        val activeKeys = HashSet<String>(metas.size)
        for (meta in metas) {
            if (!meta.muted && meta.heldCount > 0) {
                activeKeys += meta.conversationKey
                scheduleOrUpdate(app, accountUserId, accountId, meta, nowMs)
            } else {
                cancelForConversation(app, meta.conversationKey, accountUserId)
            }
        }
        val staleKeys =
            synchronized(scheduleLock) {
                loadScheduleMapLocked(app)
                    .values
                    .filter {
                        it.accountUserId == accountUserId && it.conversationKey !in activeKeys
                    }
                    .map { it.conversationKey }
            }
        for (stale in staleKeys) {
            cancelForConversation(app, stale, accountUserId)
        }
    }

    fun cancelForConversation(
        context: Context,
        conversationId: UUID,
        isGroup: Boolean,
        accountUserId: String? = null,
    ) {
        cancelForConversation(
            context = context,
            conversationKey = EtiquetteHoldStore.conversationKey(conversationId, isGroup),
            accountUserId = accountUserId,
        )
    }

    fun cancelForConversation(
        context: Context,
        conversationKey: String,
        accountUserId: String? = null,
    ) {
        val app = context.applicationContext ?: context
        val resolvedAccount =
            synchronized(scheduleLock) {
                val map = loadScheduleMapLocked(app)
                val removed = map.remove(conversationKey)
                if (removed != null) saveScheduleMapLocked(app, map)
                accountUserId ?: removed?.accountUserId
            }
        if (resolvedAccount != null) {
            cancelAlarm(app, resolvedAccount, conversationKey)
            cancelPostedNotification(app, resolvedAccount, conversationKey)
        }
        workManagerIfInitialized(app)?.let { wm ->
            wm.cancelUniqueWork(uniqueWorkName(conversationKey))
            wm.cancelAllWorkByTag(conversationWorkTag(conversationKey))
        }
    }

    fun cancelAll(context: Context) {
        val app = context.applicationContext ?: context
        val entries =
            synchronized(scheduleLock) {
                val existing = loadScheduleMapLocked(app).values.toList()
                clearScheduleMapLocked(app)
                existing
            }
        for (entry in entries) {
            cancelAlarm(app, entry.accountUserId, entry.conversationKey)
        }
        workManagerIfInitialized(app)?.cancelAllWorkByTag(GLOBAL_WORK_TAG)
        clearAllPostedNotifications(app)
    }

    fun pendingEntries(context: Context): List<DeferredAlertScheduleEntry> {
        val app = context.applicationContext ?: context
        if (!isUserUnlocked(app)) return emptyList()
        return synchronized(scheduleLock) { loadScheduleMapLocked(app).values.toList() }
    }

    /** Direct-Boot safe reboot & package-replace re-arming of all persisted deferred releases. */
    fun rearmAllFromPersistedSchedule(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        val app = context.applicationContext ?: context
        if (!isUserUnlocked(app)) return 0
        val deletionPending = runCatching {
            PrivateDeletionStore(app).load() != null
        }
            .getOrDefault(true)
        if (deletionPending) {
            cancelAll(app)
            return 0
        }
        val activeUser = runCatching { Authentication(app).userID }.getOrNull()
        if (activeUser.isNullOrBlank()) {
            cancelAll(app)
            return 0
        }
        var armed = 0
        synchronized(scheduleLock) {
            val map = loadScheduleMapLocked(app)
            val iter = map.entries.iterator()
            var dirty = false
            while (iter.hasNext()) {
                val entry = iter.next().value
                if (entry.accountUserId != activeUser) {
                    cancelAlarm(app, entry.accountUserId, entry.conversationKey)
                    iter.remove()
                    dirty = true
                    continue
                }
                armOsTriggersLocked(app, entry, nowMs)
                armed++
            }
            if (dirty) saveScheduleMapLocked(app, map)
        }
        return armed
    }

    fun reconcileAndPostDue(
        context: Context,
        accountUserId: String,
        accountId: UUID,
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
        postNotifications: Boolean = true,
    ): DueReleaseBatchResult {
        val app = context.applicationContext ?: context
        val result = EtiquetteHoldStore.releaseDue(vault, nowMs, isAccountActive = true)
        for (clearedKey in result.clearedConversationKeys) {
            cancelForConversation(app, clearedKey, accountUserId)
        }
        for (meta in result.rearmConversations) {
            scheduleOrUpdate(app, accountUserId, accountId, meta, nowMs)
        }
        if (postNotifications) {
            for (alert in result.alerts) {
                if (alert.shouldNotify) {
                    postCollapsedDeferredNotification(app, accountUserId, alert)
                }
            }
        }
        return result
    }

    internal fun enqueueImmediateReleaseWork(
        context: Context,
        accountUserId: String,
        accountId: UUID,
        conversationKey: String,
    ) {
        val app = context.applicationContext ?: context
        val builder =
            OneTimeWorkRequestBuilder<DeferredAlertWorker>()
                .setInputData(
                    workDataOf(
                        KEY_ACCOUNT_USER_ID to accountUserId,
                        KEY_ACCOUNT_UUID to accountId.toString(),
                        KEY_CONVERSATION_KEY to conversationKey,
                    )
                )
                .addTag(GLOBAL_WORK_TAG)
                .addTag(conversationWorkTag(conversationKey))
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        workManagerIfInitialized(app)
            ?.enqueueUniqueWork(
                uniqueWorkName(conversationKey),
                ExistingWorkPolicy.REPLACE,
                builder.build(),
            )
    }

    private fun armOsTriggersLocked(
        app: Context,
        entry: DeferredAlertScheduleEntry,
        nowMs: Long,
    ) {
        val triggerAtMs = maxOf(entry.releaseAtMs, nowMs + 500L)
        armAlarmManager(app, entry, triggerAtMs)
        val delayMs = (entry.releaseAtMs - nowMs).coerceAtLeast(0L)
        val builder =
            OneTimeWorkRequestBuilder<DeferredAlertWorker>()
                .setInputData(
                    workDataOf(
                        KEY_ACCOUNT_USER_ID to entry.accountUserId,
                        KEY_ACCOUNT_UUID to entry.accountId.toString(),
                        KEY_CONVERSATION_KEY to entry.conversationKey,
                    )
                )
                .addTag(GLOBAL_WORK_TAG)
                .addTag(conversationWorkTag(entry.conversationKey))
        if (delayMs > 0L) {
            builder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        } else if (Build.VERSION.SDK_INT >= 31) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        workManagerIfInitialized(app)
            ?.enqueueUniqueWork(
                uniqueWorkName(entry.conversationKey),
                ExistingWorkPolicy.REPLACE,
                builder.build(),
            )
    }

    private fun armAlarmManager(
        app: Context,
        entry: DeferredAlertScheduleEntry,
        triggerAtMs: Long,
    ) {
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        val pending = buildAlarmPendingIntent(app, entry)
        runCatching {
            val canExact =
                Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    alarmManager.canScheduleExactAlarms()
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAtMs,
                    pending,
                )
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
            }
        }
            .onFailure { err ->
                runCatching {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pending)
                }
                logWarn("alarm_arm_fallback:${err.javaClass.simpleName}")
            }
    }

    private fun buildAlarmPendingIntent(
        app: Context,
        entry: DeferredAlertScheduleEntry,
    ): PendingIntent {
        val intent =
            Intent(app, DeferredAlertReceiver::class.java)
                .setAction(ACTION_FIRE_DEFERRED_ALERT)
                .putExtra(KEY_ACCOUNT_USER_ID, entry.accountUserId)
                .putExtra(KEY_ACCOUNT_UUID, entry.accountId.toString())
                .putExtra(KEY_CONVERSATION_KEY, entry.conversationKey)
        return PendingIntent.getBroadcast(
            app,
            alarmRequestCode(entry.accountUserId, entry.conversationKey),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancelAlarm(app: Context, accountUserId: String, conversationKey: String) {
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        val intent =
            Intent(app, DeferredAlertReceiver::class.java).setAction(ACTION_FIRE_DEFERRED_ALERT)
        val existing =
            PendingIntent.getBroadcast(
                app,
                alarmRequestCode(accountUserId, conversationKey),
                intent,
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            ) ?: return
        runCatching {
            alarmManager.cancel(existing)
            existing.cancel()
        }
            .onFailure { err -> logWarn("alarm_cancel_failed:${err.javaClass.simpleName}") }
    }

    internal fun postCollapsedDeferredNotification(
        context: Context,
        accountUserId: String,
        alert: ReleasedConversationAlert,
    ) {
        if (!PushDelivery.allowed(context) || PushDelivery.isUiActivelyVisible(context)) return
        val tag = notificationTag(accountUserId, alert.conversationKey)
        val openIntent =
            Intent(context, MainActivity::class.java)
                .setAction(PushDelivery.ACTION)
                .setIdentifier(tag)
                .putExtra("notification_account", accountUserId)
                .apply {
                    if (alert.isGroup)
                        putExtra("notification_group", alert.conversationId.toString())
                    else putExtra("notification_peer", alert.conversationId.toString())
                }
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending =
            PendingIntent.getActivity(
                context,
                alarmRequestCode(accountUserId, alert.conversationKey),
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val title = context.getString(R.string.app_brand_name)
        val body =
            if (alert.releasedCount <= 1) {
                context.getString(R.string.notification_new_message_body)
            } else {
                context.resources.getQuantityString(
                    R.plurals.etiquette_deferred_messages_count,
                    alert.releasedCount,
                    alert.releasedCount,
                )
            }
        val publicVersion =
            NotificationCompat.Builder(context, PushDelivery.CHANNEL)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.notification_new_message_body))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .build()
        val notification =
            NotificationCompat.Builder(context, PushDelivery.CHANNEL)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(title)
                .setContentText(body)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(publicVersion)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .build()
        try {
            NotificationManagerCompat.from(context).notify(tag, DEFERRED_ALERT_ID, notification)
        } catch (err: SecurityException) {
            logWarn("post_deferred_denied:${err.javaClass.simpleName}")
        }
    }

    private fun cancelPostedNotification(
        app: Context,
        accountUserId: String,
        conversationKey: String,
    ) {
        runCatching {
            NotificationManagerCompat.from(app)
                .cancel(notificationTag(accountUserId, conversationKey), DEFERRED_ALERT_ID)
        }
            .onFailure { err -> logWarn("cancel_posted_failed:${err.javaClass.simpleName}") }
    }

    private fun clearAllPostedNotifications(app: Context) {
        runCatching {
            val nm = app.getSystemService(NotificationManager::class.java) ?: return
            val compat = NotificationManagerCompat.from(app)
            nm.activeNotifications
                .filter {
                    it.id == DEFERRED_ALERT_ID && it.tag?.startsWith(DEFERRED_TAG_PREFIX) == true
                }
                .forEach { compat.cancel(it.tag, it.id) }
        }
            .onFailure { err -> logWarn("clear_all_posted_failed:${err.javaClass.simpleName}") }
    }

    private fun loadScheduleMapLocked(
        app: Context
    ): LinkedHashMap<String, DeferredAlertScheduleEntry> {
        val out = LinkedHashMap<String, DeferredAlertScheduleEntry>()
        if (!isUserUnlocked(app)) return out
        val json =
            runCatching { PrivateRecords(app).read(PRIVATE_RECORD_KEY) }.getOrNull() ?: return out
        val arr = json.optJSONArray("entries") ?: return out
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val entry =
                runCatching {
                    DeferredAlertScheduleEntry(
                        accountUserId = obj.getString("account_user_id"),
                        accountId = UUID.fromString(obj.getString("account_id")),
                        conversationId = UUID.fromString(obj.getString("conversation_id")),
                        isGroup = obj.optBoolean("is_group", false),
                        releaseAtMs = obj.getLong("release_at_ms"),
                        heldCount = obj.optInt("held_count", 1),
                    )
                }
                    .getOrNull() ?: continue
            out[entry.conversationKey] = entry
        }
        return out
    }

    private fun saveScheduleMapLocked(
        app: Context,
        map: Map<String, DeferredAlertScheduleEntry>,
    ) {
        if (!isUserUnlocked(app)) return
        if (map.isEmpty()) {
            clearScheduleMapLocked(app)
            return
        }
        val arr = JSONArray()
        for (entry in map.values) {
            arr.put(
                JSONObject()
                    .put("account_user_id", entry.accountUserId)
                    .put("account_id", entry.accountId.toString())
                    .put("conversation_id", entry.conversationId.toString())
                    .put("is_group", entry.isGroup)
                    .put("release_at_ms", entry.releaseAtMs)
                    .put("held_count", entry.heldCount)
            )
        }
        runCatching {
            PrivateRecords(app).write(PRIVATE_RECORD_KEY, JSONObject().put("entries", arr))
        }
            .onFailure { err -> logWarn("schedule_save_failed:${err.javaClass.simpleName}") }
    }

    private fun clearScheduleMapLocked(app: Context) {
        if (!isUserUnlocked(app)) return
        runCatching { PrivateRecords(app).remove(PRIVATE_RECORD_KEY) }
            .onFailure { err -> logWarn("schedule_clear_failed:${err.javaClass.simpleName}") }
    }

    private fun logWarn(detail: String) {
        runCatching { Log.w(TAG, detail) }
    }
}

class DeferredAlertWorker(context: Context, parameters: WorkerParameters) :
    CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val app = applicationContext
            if (!DeferredAlertScheduler.isUserUnlocked(app)) return@withContext Result.retry()
            val deletionPending = suspendRunCatching {
                PrivateDeletionStore(app).load() != null
            }
                .getOrElse {
                    return@withContext Result.success()
                }
            if (deletionPending) {
                DeferredAlertScheduler.cancelAll(app)
                return@withContext Result.success()
            }
            val expectedUser =
                inputData.getString(DeferredAlertScheduler.KEY_ACCOUNT_USER_ID)?.takeIf {
                    it.isNotBlank()
                } ?: return@withContext Result.success()
            val accountId =
                inputData.getString(DeferredAlertScheduler.KEY_ACCOUNT_UUID)?.let { raw ->
                    suspendRunCatching { UUID.fromString(raw) }.getOrNull()
                } ?: return@withContext Result.success()
            if (Authentication(app).userID != expectedUser) {
                DeferredAlertScheduler.cancelAll(app)
                return@withContext Result.success()
            }
            val dbFile = File(app.noBackupFilesDir, "messages/$accountId/messages.sqlite")
            if (!dbFile.exists()) return@withContext Result.success()
            suspendRunCatching {
                MessageVault(app, accountId).use { vault ->
                    DeferredAlertScheduler.reconcileAndPostDue(
                        context = app,
                        accountUserId = expectedUser,
                        accountId = accountId,
                        vault = vault,
                        nowMs = System.currentTimeMillis(),
                        postNotifications = true,
                    )
                }
            }
            Result.success()
        }
}

class DeferredAlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DeferredAlertScheduler.ACTION_FIRE_DEFERRED_ALERT) return
        val userId =
            intent.getStringExtra(DeferredAlertScheduler.KEY_ACCOUNT_USER_ID)?.takeIf {
                it.isNotBlank()
            } ?: return
        val accountId =
            intent.getStringExtra(DeferredAlertScheduler.KEY_ACCOUNT_UUID)?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()
            } ?: return
        val convKey =
            intent.getStringExtra(DeferredAlertScheduler.KEY_CONVERSATION_KEY)?.takeIf {
                it.isNotBlank()
            } ?: return
        DeferredAlertScheduler.enqueueImmediateReleaseWork(context, userId, accountId, convKey)
    }
}

class DeferredAlertBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in ALLOWED_ACTIONS) return
        if (!DeferredAlertScheduler.isUserUnlocked(context)) return
        val pendingResult = goAsync()
        val app = context.applicationContext ?: context
        bootExecutor.execute {
            try {
                DeferredAlertScheduler.rearmAllFromPersistedSchedule(app)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private companion object {
        val ALLOWED_ACTIONS =
            setOf(
                Intent.ACTION_BOOT_COMPLETED,
                Intent.ACTION_USER_UNLOCKED,
                Intent.ACTION_MY_PACKAGE_REPLACED,
            )
        val bootExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "vipi-deferred-boot").apply { isDaemon = true }
        }
    }
}
