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
 * - Strictly scoped by `accountUserId` across `PrivateRecords` keys, `uniqueWorkName`,
 *   `alarmRequestCode`, and `notificationTag` so multi-account state never collides.
 * - At most 1 pending alarm + 1 unique WorkManager job + 1 collapsed notification per conversation
 *   (even across a 12-message burst).
 * - Atomic `cancelForConversation(...)` and `cancelAll(...)` on early open, block, mute, delete,
 *   device replacement, identity-change, sign-out, and `AccountDeletion.eraseLocal`.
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

internal interface DeferredAlertOsBridge {
    fun isUserUnlocked(): Boolean

    fun privateRecords(): PrivateRecords?

    fun activeUserId(): String?

    fun hasDeletionPending(): Boolean

    fun armAlarm(entry: DeferredAlertScheduleEntry, triggerAtMs: Long)

    fun cancelAlarm(accountUserId: String, conversationKey: String)

    fun enqueueWork(entry: DeferredAlertScheduleEntry, delayMs: Long)

    fun enqueueImmediateWork(accountUserId: String, accountId: UUID, conversationKey: String)

    fun cancelUniqueWork(accountUserId: String?, conversationKey: String)

    fun cancelAllWork()

    fun postNotification(accountUserId: String, alert: ReleasedConversationAlert): Boolean

    fun cancelPostedNotification(accountUserId: String, conversationKey: String)

    fun clearAllPostedNotifications()
}

internal object DeferredAlertScheduler {
    private const val TAG = "DeferredAlertSched"
    const val ACTION_FIRE_DEFERRED_ALERT = "co.fallsoft.vipi.FIRE_DEFERRED_ALERT"
    const val GLOBAL_WORK_TAG = "vipi-deferred-alerts"
    private const val LEGACY_PRIVATE_RECORD_KEY = "deferred-alert-schedule"
    private const val ACCOUNTS_INDEX_KEY = "deferred-alert-accounts"
    private const val POSTED_GROUP_NOTIFICATION_KIND = "posted-group-notification"
    internal const val DEFERRED_ALERT_ID = 3
    private const val DEFERRED_TAG_PREFIX = "vipi-deferred-"
    internal const val KEY_ACCOUNT_USER_ID = "account_user_id"
    internal const val KEY_ACCOUNT_UUID = "account_uuid"
    internal const val KEY_CONVERSATION_KEY = "conversation_key"
    private val scheduleLock = Any()

    fun accountScopeToken(accountUserId: String): String =
        UUID.nameUUIDFromBytes(accountUserId.toByteArray(Charsets.UTF_8)).toString()

    fun privateRecordKey(accountUserId: String): String =
        "$LEGACY_PRIVATE_RECORD_KEY-${accountScopeToken(accountUserId)}"

    fun uniqueWorkName(accountUserId: String, conversationKey: String): String =
        "vipi-deferred-alert:${accountScopeToken(accountUserId)}:$conversationKey"

    fun conversationWorkTag(conversationKey: String): String = "vipi-deferred-conv:$conversationKey"

    fun scopedConversationWorkTag(accountUserId: String, conversationKey: String): String =
        "vipi-deferred-conv:${accountScopeToken(accountUserId)}:$conversationKey"

    fun notificationTag(accountUserId: String, conversationKey: String): String =
        DEFERRED_TAG_PREFIX +
            UUID.nameUUIDFromBytes("$accountUserId/$conversationKey".toByteArray(Charsets.UTF_8))

    fun alarmRequestCode(accountUserId: String, conversationKey: String): Int =
        ("deferred:$accountUserId:$conversationKey".hashCode() and 0x7FFF_FFFF).coerceAtLeast(1)

    internal fun isUserUnlocked(context: Context): Boolean =
        runCatching { context.getSystemService(UserManager::class.java)?.isUserUnlocked }
            .getOrNull() ?: true

    internal fun androidBridge(context: Context): DeferredAlertOsBridge {
        val app = context.applicationContext ?: context
        return object : DeferredAlertOsBridge {
            override fun isUserUnlocked(): Boolean = isUserUnlocked(app)

            override fun privateRecords(): PrivateRecords? =
                if (isUserUnlocked()) runCatching { PrivateRecords(app) }.getOrNull() else null

            override fun activeUserId(): String? = runCatching {
                Authentication(app).userID
            }
                .getOrNull()

            override fun hasDeletionPending(): Boolean = runCatching {
                PrivateDeletionStore(app).load() != null
            }
                .getOrDefault(true)

            override fun armAlarm(entry: DeferredAlertScheduleEntry, triggerAtMs: Long) =
                armAlarmManager(app, entry, triggerAtMs)

            override fun cancelAlarm(accountUserId: String, conversationKey: String) =
                cancelAlarmManager(app, accountUserId, conversationKey)

            override fun enqueueWork(entry: DeferredAlertScheduleEntry, delayMs: Long) =
                enqueueScheduledWork(app, entry, delayMs)

            override fun enqueueImmediateWork(
                accountUserId: String,
                accountId: UUID,
                conversationKey: String,
            ) = enqueueExpeditedWork(app, accountUserId, accountId, conversationKey)

            override fun cancelUniqueWork(accountUserId: String?, conversationKey: String) {
                workManagerIfInitialized(app)?.let { wm ->
                    if (!accountUserId.isNullOrBlank()) {
                        wm.cancelUniqueWork(uniqueWorkName(accountUserId, conversationKey))
                        wm.cancelAllWorkByTag(
                            scopedConversationWorkTag(accountUserId, conversationKey)
                        )
                    } else {
                        wm.cancelAllWorkByTag(conversationWorkTag(conversationKey))
                    }
                }
            }

            override fun cancelAllWork() {
                workManagerIfInitialized(app)?.cancelAllWorkByTag(GLOBAL_WORK_TAG)
            }

            override fun postNotification(
                accountUserId: String,
                alert: ReleasedConversationAlert,
            ): Boolean = postCollapsedDeferredNotification(app, accountUserId, alert)

            override fun cancelPostedNotification(accountUserId: String, conversationKey: String) =
                cancelPostedDeferredNotification(app, accountUserId, conversationKey)

            override fun clearAllPostedNotifications() = clearAllPostedDeferredNotifications(app)
        }
    }

    fun scheduleOrUpdate(
        context: Context,
        accountUserId: String,
        accountId: UUID,
        meta: HeldConversationMeta,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean = scheduleOrUpdate(androidBridge(context), accountUserId, accountId, meta, nowMs)

    internal fun scheduleOrUpdate(
        bridge: DeferredAlertOsBridge,
        accountUserId: String,
        accountId: UUID,
        meta: HeldConversationMeta,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (meta.muted || meta.heldCount <= 0 || accountUserId.isBlank()) {
            cancelForConversation(bridge, meta.conversationKey, accountUserId)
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
            val records = bridge.privateRecords()
            if (records != null) {
                val map = loadAccountScheduleMapLocked(records, accountUserId)
                map[entry.conversationKey] = entry
                saveAccountScheduleMapLocked(records, accountUserId, map)
            }
            armOsTriggersLocked(bridge, entry, nowMs)
        }
        return true
    }

    fun syncFromVault(
        context: Context,
        accountUserId: String,
        accountId: UUID,
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
    ) = syncFromVault(androidBridge(context), accountUserId, accountId, vault, nowMs)

    internal fun syncFromVault(
        bridge: DeferredAlertOsBridge,
        accountUserId: String,
        accountId: UUID,
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        val metas = EtiquetteHoldStore.allPendingConversationMetas(vault)
        val activeKeys = HashSet<String>(metas.size)
        for (meta in metas) {
            if (!meta.muted && meta.heldCount > 0) {
                activeKeys += meta.conversationKey
                scheduleOrUpdate(bridge, accountUserId, accountId, meta, nowMs)
            } else {
                cancelForConversation(bridge, meta.conversationKey, accountUserId)
            }
        }
        val staleKeys =
            synchronized(scheduleLock) {
                val records = bridge.privateRecords() ?: return@synchronized emptyList()
                loadAccountScheduleMapLocked(records, accountUserId).keys.filter {
                    it !in activeKeys
                }
            }
        for (stale in staleKeys) {
            cancelForConversation(bridge, stale, accountUserId)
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
    ) = cancelForConversation(androidBridge(context), conversationKey, accountUserId)

    internal fun cancelForConversation(
        bridge: DeferredAlertOsBridge,
        conversationKey: String,
        accountUserId: String? = null,
    ) {
        val explicitAccount = accountUserId?.takeIf { it.isNotBlank() }
        val fallbackActive = bridge.activeUserId()?.takeIf { it.isNotBlank() }
        val resolvedAccount =
            synchronized(scheduleLock) {
                val records = bridge.privateRecords()
                val target = explicitAccount ?: fallbackActive
                if (records != null) {
                    if (target != null) {
                        val map = loadAccountScheduleMapLocked(records, target)
                        if (map.remove(conversationKey) != null) {
                            saveAccountScheduleMapLocked(records, target, map)
                        }
                        removeFromLegacyMapLocked(records, conversationKey, target)
                        target
                    } else {
                        removeAnyMatchingAccountEntryLocked(records, conversationKey)
                    }
                } else {
                    target
                }
            }
        if (resolvedAccount != null) {
            bridge.cancelAlarm(resolvedAccount, conversationKey)
            bridge.cancelPostedNotification(resolvedAccount, conversationKey)
        }
        bridge.cancelUniqueWork(resolvedAccount, conversationKey)
    }

    fun cancelAll(context: Context) = cancelAll(androidBridge(context))

    internal fun cancelAll(bridge: DeferredAlertOsBridge) {
        val entries =
            synchronized(scheduleLock) {
                val records = bridge.privateRecords()
                if (records != null) {
                    val existing = loadAllAccountsEntriesLocked(records)
                    clearAllScheduleMapsLocked(records)
                    existing
                } else {
                    emptyList()
                }
            }
        for (entry in entries) {
            bridge.cancelAlarm(entry.accountUserId, entry.conversationKey)
        }
        bridge.cancelAllWork()
        bridge.clearAllPostedNotifications()
    }

    fun pendingEntries(
        context: Context,
        accountUserId: String? = null,
    ): List<DeferredAlertScheduleEntry> = pendingEntries(androidBridge(context), accountUserId)

    internal fun pendingEntries(
        bridge: DeferredAlertOsBridge,
        accountUserId: String? = null,
    ): List<DeferredAlertScheduleEntry> {
        if (!bridge.isUserUnlocked()) return emptyList()
        return synchronized(scheduleLock) {
            val records = bridge.privateRecords() ?: return@synchronized emptyList()
            val cleanUser = accountUserId?.takeIf { it.isNotBlank() }
            if (cleanUser != null) {
                loadAccountScheduleMapLocked(records, cleanUser).values.toList()
            } else {
                loadAllAccountsEntriesLocked(records)
            }
        }
    }

    /** Direct-Boot safe reboot & package-replace re-arming of all persisted deferred releases. */
    fun rearmAllFromPersistedSchedule(
        context: Context,
        nowMs: Long = System.currentTimeMillis(),
    ): Int = rearmAllFromPersistedSchedule(androidBridge(context), nowMs)

    internal fun rearmAllFromPersistedSchedule(
        bridge: DeferredAlertOsBridge,
        nowMs: Long = System.currentTimeMillis(),
    ): Int {
        if (!bridge.isUserUnlocked()) return 0
        if (bridge.hasDeletionPending()) {
            cancelAll(bridge)
            return 0
        }
        val activeUser = bridge.activeUserId()?.takeIf { it.isNotBlank() }
        if (activeUser == null) {
            cancelAll(bridge)
            return 0
        }
        var armed = 0
        synchronized(scheduleLock) {
            val records = bridge.privateRecords() ?: return@synchronized
            migrateLegacyToScopedLocked(records)
            val accounts = loadRegisteredAccountsLocked(records)
            for (acc in accounts.toList()) {
                if (acc != activeUser) {
                    val staleMap = loadAccountScheduleMapLocked(records, acc)
                    for (entry in staleMap.values) {
                        bridge.cancelAlarm(entry.accountUserId, entry.conversationKey)
                        bridge.cancelUniqueWork(entry.accountUserId, entry.conversationKey)
                    }
                    saveAccountScheduleMapLocked(records, acc, emptyMap())
                }
            }
            val activeMap = loadAccountScheduleMapLocked(records, activeUser)
            for (entry in activeMap.values) {
                armOsTriggersLocked(bridge, entry, nowMs)
                armed++
            }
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
    ): DueReleaseBatchResult =
        reconcileAndPostDue(
            bridge = androidBridge(context),
            accountUserId = accountUserId,
            accountId = accountId,
            vault = vault,
            nowMs = nowMs,
            postNotifications = postNotifications,
        )

    internal fun reconcileAndPostDue(
        bridge: DeferredAlertOsBridge,
        accountUserId: String,
        accountId: UUID,
        vault: VaultStore,
        nowMs: Long = System.currentTimeMillis(),
        postNotifications: Boolean = true,
    ): DueReleaseBatchResult {
        val result = EtiquetteHoldStore.releaseDue(vault, nowMs, isAccountActive = true)
        for (clearedKey in result.clearedConversationKeys) {
            cancelForConversation(bridge, clearedKey, accountUserId)
        }
        for (meta in result.rearmConversations) {
            scheduleOrUpdate(bridge, accountUserId, accountId, meta, nowMs)
        }
        if (postNotifications) {
            val postedAlerts = ArrayList<ReleasedConversationAlert>()
            for (alert in result.alerts) {
                if (alert.shouldNotify && bridge.postNotification(accountUserId, alert)) {
                    postedAlerts += alert
                }
            }
            if (postedAlerts.isNotEmpty()) {
                recordPostedMarkersInVault(vault, postedAlerts)
            }
        }
        return result
    }

    private fun recordPostedMarkersInVault(
        vault: VaultStore,
        postedAlerts: List<ReleasedConversationAlert>,
    ) {
        vault.transaction {
            for (alert in postedAlerts) {
                if (alert.isGroup) {
                    val renderId = "group:${alert.conversationId}:${alert.newestMessageId}"
                    vault.put(
                        POSTED_GROUP_NOTIFICATION_KIND,
                        alert.conversationId.toString(),
                        renderId.toByteArray(Charsets.UTF_8),
                    )
                } else {
                    vault.put(
                        "posted-notification",
                        alert.conversationId.toString(),
                        alert.newestMessageId.toString().toByteArray(Charsets.UTF_8),
                    )
                }
            }
        }
    }

    internal fun enqueueImmediateReleaseWork(
        context: Context,
        accountUserId: String,
        accountId: UUID,
        conversationKey: String,
    ) = androidBridge(context).enqueueImmediateWork(accountUserId, accountId, conversationKey)

    internal fun clearPostedForConversation(
        context: Context,
        accountUserId: String,
        conversationId: UUID,
        isGroup: Boolean,
    ) {
        val app = context.applicationContext ?: context
        cancelPostedDeferredNotification(
            app,
            accountUserId,
            EtiquetteHoldStore.conversationKey(conversationId, isGroup),
        )
    }

    internal fun clearAllPostedForContext(context: Context) {
        clearAllPostedDeferredNotifications(context.applicationContext ?: context)
    }

    private fun armOsTriggersLocked(
        bridge: DeferredAlertOsBridge,
        entry: DeferredAlertScheduleEntry,
        nowMs: Long,
    ) {
        val triggerAtMs = maxOf(entry.releaseAtMs, nowMs + 500L)
        bridge.armAlarm(entry, triggerAtMs)
        val delayMs = (entry.releaseAtMs - nowMs).coerceAtLeast(0L)
        bridge.enqueueWork(entry, delayMs)
    }

    private fun enqueueExpeditedWork(
        app: Context,
        accountUserId: String,
        accountId: UUID,
        conversationKey: String,
    ) {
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
                .addTag(scopedConversationWorkTag(accountUserId, conversationKey))
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        workManagerIfInitialized(app)
            ?.enqueueUniqueWork(
                uniqueWorkName(accountUserId, conversationKey),
                ExistingWorkPolicy.REPLACE,
                builder.build(),
            )
    }

    private fun enqueueScheduledWork(
        app: Context,
        entry: DeferredAlertScheduleEntry,
        delayMs: Long,
    ) {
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
                .addTag(scopedConversationWorkTag(entry.accountUserId, entry.conversationKey))
        if (delayMs > 0L) {
            builder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        } else if (Build.VERSION.SDK_INT >= 31) {
            builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        workManagerIfInitialized(app)
            ?.enqueueUniqueWork(
                uniqueWorkName(entry.accountUserId, entry.conversationKey),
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

    private fun cancelAlarmManager(app: Context, accountUserId: String, conversationKey: String) {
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
    ): Boolean {
        if (!PushDelivery.allowed(context) || PushDelivery.isUiActivelyVisible(context)) {
            return false
        }
        val tag = notificationTag(accountUserId, alert.conversationKey)
        val openIntent =
            Intent(context, MainActivity::class.java)
                .setAction(PushDelivery.ACTION)
                .setIdentifier(tag)
                .putExtra("notification_account", accountUserId)
                .apply {
                    if (alert.isGroup) {
                        putExtra("notification_group", alert.conversationId.toString())
                    } else {
                        putExtra("notification_peer", alert.conversationId.toString())
                    }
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
        NotificationTaxonomy.ensureTypedChannels(context)
        val channelId =
            if (alert.isGroup) {
                NotificationTaxonomy.CHANNEL_GROUP_MESSAGES
            } else {
                NotificationTaxonomy.CHANNEL_DM_MESSAGES
            }
        val publicVersion =
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.vipi_notification)
                .setContentTitle(title)
                .setContentText(context.getString(R.string.notification_new_message_body))
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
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
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .build()
        return try {
            NotificationManagerCompat.from(context).notify(tag, DEFERRED_ALERT_ID, notification)
            true
        } catch (err: SecurityException) {
            logWarn("post_deferred_denied:${err.javaClass.simpleName}")
            false
        }
    }

    private fun cancelPostedDeferredNotification(
        app: Context,
        accountUserId: String,
        conversationKey: String,
    ) {
        runCatching {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            if (nm != null) {
                NotificationManagerCompat.from(app)
                    .cancel(notificationTag(accountUserId, conversationKey), DEFERRED_ALERT_ID)
            }
        }
            .onFailure { err -> logWarn("cancel_posted_failed:${err.javaClass.simpleName}") }
    }

    private fun clearAllPostedDeferredNotifications(app: Context) {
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

    private fun loadRegisteredAccountsLocked(records: PrivateRecords): LinkedHashSet<String> {
        val out = LinkedHashSet<String>()
        val json = runCatching { records.read(ACCOUNTS_INDEX_KEY) }.getOrNull() ?: return out
        val arr = json.optJSONArray("accounts") ?: return out
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let { out += it }
        }
        return out
    }

    private fun saveRegisteredAccountsLocked(records: PrivateRecords, accounts: Set<String>) {
        if (accounts.isEmpty()) {
            runCatching { records.remove(ACCOUNTS_INDEX_KEY) }
            return
        }
        val arr = JSONArray()
        for (acc in accounts) arr.put(acc)
        runCatching { records.write(ACCOUNTS_INDEX_KEY, JSONObject().put("accounts", arr)) }
            .onFailure { err -> logWarn("accounts_index_save_failed:${err.javaClass.simpleName}") }
    }

    private fun parseEntriesArray(arr: JSONArray?): List<DeferredAlertScheduleEntry> {
        if (arr == null) return emptyList()
        val out = ArrayList<DeferredAlertScheduleEntry>(arr.length())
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
            out += entry
        }
        return out
    }

    private fun migrateLegacyToScopedLocked(records: PrivateRecords) {
        val legacyJson =
            runCatching { records.read(LEGACY_PRIVATE_RECORD_KEY) }.getOrNull() ?: return
        val legacyEntries = parseEntriesArray(legacyJson.optJSONArray("entries"))
        for ((acc, accEntries) in legacyEntries.groupBy { it.accountUserId }) {
            val existing = loadAccountScheduleMapLocked(records, acc, includeLegacy = false)
            for (e in accEntries) existing.putIfAbsent(e.conversationKey, e)
            saveAccountScheduleMapLocked(records, acc, existing)
        }
        runCatching { records.remove(LEGACY_PRIVATE_RECORD_KEY) }
    }

    private fun loadAccountScheduleMapLocked(
        records: PrivateRecords,
        accountUserId: String,
        includeLegacy: Boolean = true,
    ): LinkedHashMap<String, DeferredAlertScheduleEntry> {
        if (includeLegacy) migrateLegacyToScopedLocked(records)
        val out = LinkedHashMap<String, DeferredAlertScheduleEntry>()
        val json =
            runCatching { records.read(privateRecordKey(accountUserId)) }.getOrNull() ?: return out
        for (entry in parseEntriesArray(json.optJSONArray("entries"))) {
            if (entry.accountUserId == accountUserId) {
                out[entry.conversationKey] = entry
            }
        }
        return out
    }

    private fun saveAccountScheduleMapLocked(
        records: PrivateRecords,
        accountUserId: String,
        map: Map<String, DeferredAlertScheduleEntry>,
    ) {
        val accounts = loadRegisteredAccountsLocked(records)
        if (map.isEmpty()) {
            runCatching { records.remove(privateRecordKey(accountUserId)) }
            if (accounts.remove(accountUserId)) {
                saveRegisteredAccountsLocked(records, accounts)
            }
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
            records.write(privateRecordKey(accountUserId), JSONObject().put("entries", arr))
        }
            .onFailure { err -> logWarn("schedule_save_failed:${err.javaClass.simpleName}") }
        if (accounts.add(accountUserId)) {
            saveRegisteredAccountsLocked(records, accounts)
        }
    }

    private fun removeFromLegacyMapLocked(
        records: PrivateRecords,
        conversationKey: String,
        accountUserId: String,
    ) {
        if (runCatching { records.read(LEGACY_PRIVATE_RECORD_KEY) }.getOrNull() != null) {
            migrateLegacyToScopedLocked(records)
            val map = loadAccountScheduleMapLocked(records, accountUserId, includeLegacy = false)
            if (map.remove(conversationKey) != null) {
                saveAccountScheduleMapLocked(records, accountUserId, map)
            }
        }
    }

    private fun removeAnyMatchingAccountEntryLocked(
        records: PrivateRecords,
        conversationKey: String,
    ): String? {
        migrateLegacyToScopedLocked(records)
        var matchedAccount: String? = null
        for (acc in loadRegisteredAccountsLocked(records).toList()) {
            val map = loadAccountScheduleMapLocked(records, acc, includeLegacy = false)
            val removed = map.remove(conversationKey)
            if (removed != null) {
                saveAccountScheduleMapLocked(records, acc, map)
                if (matchedAccount == null) matchedAccount = removed.accountUserId
            }
        }
        return matchedAccount
    }

    private fun loadAllAccountsEntriesLocked(
        records: PrivateRecords
    ): List<DeferredAlertScheduleEntry> {
        migrateLegacyToScopedLocked(records)
        val out = ArrayList<DeferredAlertScheduleEntry>()
        for (acc in loadRegisteredAccountsLocked(records)) {
            out += loadAccountScheduleMapLocked(records, acc, includeLegacy = false).values
        }
        return out
    }

    private fun clearAllScheduleMapsLocked(records: PrivateRecords) {
        for (acc in loadRegisteredAccountsLocked(records)) {
            runCatching { records.remove(privateRecordKey(acc)) }
        }
        runCatching { records.remove(ACCOUNTS_INDEX_KEY) }
        runCatching { records.remove(LEGACY_PRIVATE_RECORD_KEY) }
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
                DeferredAlertScheduler.cancelForConversation(
                    context = app,
                    conversationKey =
                        inputData.getString(DeferredAlertScheduler.KEY_CONVERSATION_KEY).orEmpty(),
                    accountUserId = expectedUser,
                )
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
