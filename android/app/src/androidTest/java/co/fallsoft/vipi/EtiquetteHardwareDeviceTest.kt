package co.fallsoft.vipi

import android.app.PendingIntent
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkInfo
import androidx.work.WorkManager
import co.fallsoft.vipi.auth.AccountDeletion
import co.fallsoft.vipi.auth.DeletionRecord
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatListPrefs
import co.fallsoft.vipi.chat.ChatListPrefsStore
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.etiquette.RoutineHintWindow
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.notifications.DeferredAlertReceiver
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import java.io.File
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical Pixel 6 hardware verification for Phase 1 Server-Coordinated Etiquette covering real
 * AndroidKeyStore + SQLCipher `MessageVault`, real `AlarmManager`, real `WorkManager`, real
 * `HistoryBackupStore` `.vipihistory` export/import, and real `AccountDeletion.eraseLocal`.
 */
@RunWith(AndroidJUnit4::class)
class EtiquetteHardwareDeviceTest {
    private val context: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun isolatedContext(root: File): ContextWrapper {
        val noBackup = File(root, "nobackup").apply { mkdirs() }
        val cache = File(root, "cache").apply { mkdirs() }
        return object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = noBackup

            override fun getCacheDir(): File = cache

            override fun getApplicationContext(): Context = this
        }
    }

    private fun cleanupKeyStore(account: UUID) {
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    private fun receiveDirectDeferred(
        vault: MessageVault,
        journal: MessageJournal,
        sender: UUID,
        nowMs: Long,
        text: String,
        releaseAtMs: Long,
    ): UUID {
        val msgId = UUID.randomUUID()
        val etiquette =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = releaseAtMs,
                targetTz = "UTC",
            )
        val payload =
            JSONObject()
                .put("version", 1)
                .put("id", msgId.toString())
                .put("sender", sender.toString())
                .put("recipient", vault.account.toString())
                .put("createdAt", nowMs)
                .put("text", text)
        ChatFeatures(etiquette = etiquette).writeWire(payload)
        val clear = payload.toString().toByteArray(Charsets.UTF_8)
        val env =
            ChatEnvelope(
                id = msgId,
                sender = sender,
                recipient = vault.account,
                createdAt = nowMs,
                type = 2,
                ciphertext = ByteArray(64) { 11 },
            )
        vault.transaction {
            journal.receiveInTransaction(
                envelope = env,
                now = nowMs,
                transportSilent = true,
            ) { _, _ ->
                clear
            }
        }
        return msgId
    }

    private fun existingAlarmPendingIntent(
        appContext: Context,
        accountUserId: String,
        conversationKey: String,
    ): PendingIntent? {
        val intent =
            Intent(appContext, DeferredAlertReceiver::class.java)
                .setAction(DeferredAlertScheduler.ACTION_FIRE_DEFERRED_ALERT)
        val flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(
            appContext,
            DeferredAlertScheduler.alarmRequestCode(accountUserId, conversationKey),
            intent,
            flags,
        )
    }

    @Test
    fun deferredAlertSchedulerCollapsesBurstAndRegistersCancelsRealAlarmAndWorkManager() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val userId = "user_etiquette_$account"
        val root = File(context.cacheDir, "etq-sched-$account").apply { mkdirs() }
        val isolated = isolatedContext(root)
        val nowMs = System.currentTimeMillis()
        val releaseAtMs = nowMs + TimeUnit.HOURS.toMillis(2)
        val convKey = EtiquetteHoldStore.conversationKey(peer, isGroup = false)

        try {
            DeferredAlertScheduler.cancelAll(context)
            MessageVault(isolated, account).use { vault ->
                val journal = MessageJournal(vault)
                vault.transaction { MessageRequests.markAcceptedInTransaction(vault, peer) }
                repeat(12) { idx ->
                    receiveDirectDeferred(
                        vault = vault,
                        journal = journal,
                        sender = peer,
                        nowMs = nowMs + idx * 1_000L,
                        text = "Sensitive secret message #$idx",
                        releaseAtMs = releaseAtMs + idx * 60_000L,
                    )
                }

                // Sync to real AlarmManager + WorkManager + PrivateRecords on Pixel 6.
                DeferredAlertScheduler.syncFromVault(context, userId, account, vault, nowMs)

                val entries = DeferredAlertScheduler.pendingEntries(context)
                assertEquals(1, entries.size)
                assertEquals(peer, entries.single().conversationId)
                assertEquals(12, entries.single().heldCount)
                assertEquals(releaseAtMs, entries.single().releaseAtMs)

                // Verify real OS AlarmManager PendingIntent exists.
                assertNotNull(existingAlarmPendingIntent(context, userId, convKey))

                // Verify real WorkManager job is enqueued for this conversation.
                val infos =
                    WorkManager.getInstance(context)
                        .getWorkInfosByTag(DeferredAlertScheduler.conversationWorkTag(convKey))
                        .get(5, TimeUnit.SECONDS)
                assertTrue(
                    infos.any {
                        it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING
                    }
                )

                // Atomic cancellation clears schedule record, PendingIntent, and WorkManager work.
                DeferredAlertScheduler.cancelForConversation(
                    context,
                    peer,
                    isGroup = false,
                    accountUserId = userId,
                )
                assertTrue(DeferredAlertScheduler.pendingEntries(context).isEmpty())
                assertNull(existingAlarmPendingIntent(context, userId, convKey))
                val afterCancel =
                    WorkManager.getInstance(context)
                        .getWorkInfosByTag(DeferredAlertScheduler.conversationWorkTag(convKey))
                        .get(5, TimeUnit.SECONDS)
                assertTrue(
                    afterCancel.all { it.state == WorkInfo.State.CANCELLED || it.state.isFinished }
                )
            }
        } finally {
            DeferredAlertScheduler.cancelAll(context)
            cleanupKeyStore(account)
            root.deleteRecursively()
        }
    }

    @Test
    fun heldToReleasedUnreadArchiveAndEarlyOpenCancellationOnRealHardwareVault() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val groupSender = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val userId = "user_etq_state_$account"
        val root = File(context.cacheDir, "etq-state-$account").apply { mkdirs() }
        val isolated = isolatedContext(root)
        val nowMs = System.currentTimeMillis()
        val releaseAtMs = nowMs + TimeUnit.HOURS.toMillis(1)

        try {
            MessageVault(isolated, account).use { vault ->
                val journal = MessageJournal(vault)
                val history = ConversationHistory(vault)
                val groupStore = GroupsStore(vault)

                vault.transaction {
                    MessageRequests.markAcceptedInTransaction(vault, peer)
                    ChatListPrefsStore.putDirectInTransaction(
                        vault,
                        peer,
                        ChatListPrefs(archived = true),
                    )
                }
                repeat(12) { idx ->
                    receiveDirectDeferred(
                        vault = vault,
                        journal = journal,
                        sender = peer,
                        nowMs = nowMs + idx * 500L,
                        text = "Morning burst #$idx",
                        releaseAtMs = releaseAtMs,
                    )
                }

                // Group v2 setup (archived, 3 deferred messages)
                val groupSnap =
                    GroupSnapshot(
                        id = groupId,
                        title = "Pixel Hardware Group",
                        epoch = 1,
                        state = "active",
                        members =
                            listOf(
                                GroupMember(
                                    account,
                                    "Me",
                                    "me",
                                    GroupRole.OWNER,
                                    joinedEpoch = 1,
                                    device = UUID.randomUUID(),
                                    chatFeaturesVersion = 1,
                                ),
                                GroupMember(
                                    groupSender,
                                    "Alex",
                                    "alex",
                                    GroupRole.MEMBER,
                                    joinedEpoch = 1,
                                    device = UUID.randomUUID(),
                                    chatFeaturesVersion = 1,
                                ),
                            ),
                        invitations = emptyList(),
                        protocolVersion = 2,
                    )
                groupStore.save(groupSnap)
                groupStore.saveActiveIDs(setOf(groupId))
                groupStore.preferences(groupId) { it.copy(archived = true) }
                val groupMsgIds = mutableSetOf<UUID>()
                repeat(3) { idx ->
                    val gidMsg = UUID.randomUUID()
                    groupMsgIds += gidMsg
                    val deferred =
                        EtiquettePayload(
                            mode = EtiquetteMode.DEFER,
                            bucket = EtiquetteBucket.CUSTOM,
                            deliverAlertAtMs = releaseAtMs,
                            targetTz = "UTC",
                        )
                    vault.transaction {
                        EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                            vault = vault,
                            groupId = groupId,
                            sender = groupSender,
                            messageId = gidMsg,
                            createdAtMs = nowMs + idx * 500L,
                            nowMs = nowMs + idx * 500L,
                            etiquette = deferred,
                            transportSilent = true,
                        )
                        groupStore.saveMessageInTransaction(
                            GroupMessage(
                                id = gidMsg,
                                group = groupId,
                                epoch = 1,
                                membershipRevision = 1,
                                sender = groupSender,
                                text = "Group deferred #$idx",
                                createdAt = nowMs + idx * 500L,
                                delivery = GroupDelivery.RECEIVED,
                                features = ChatFeatures(etiquette = deferred),
                                silent = false,
                            )
                        )
                    }
                }

                // While HELD: both direct & group have unread == 0 and stay archived.
                assertEquals(0, history.threads().single { it.peer == peer }.unread)
                assertTrue(
                    vault.transaction {
                        ChatListPrefsStore.getDirectInTransaction(vault, peer).archived
                    }
                )
                assertEquals(0, groupStore.inboxSummary(groupId).second)
                assertTrue(groupStore.preferences(groupId).archived)
                assertNull(
                    GroupNotificationSupport.latestAlertableUnread(
                        groupStore,
                        groupSnap,
                        account,
                        "me",
                        emptySet(),
                    )
                )

                // Early-open the group before releaseAtMs -> cancels held release atomically.
                assertTrue(groupStore.markMessagesRead(groupId, groupMsgIds, account))
                DeferredAlertScheduler.cancelForConversation(
                    context,
                    groupId,
                    isGroup = true,
                    accountUserId = userId,
                )

                // Advance clock past releaseAtMs: direct promotes & emits 1 collapsed alert; group
                // emits 0.
                val batch =
                    DeferredAlertScheduler.reconcileAndPostDue(
                        context = context,
                        accountUserId = userId,
                        accountId = account,
                        vault = vault,
                        nowMs = releaseAtMs + 1_000L,
                        postNotifications = false,
                    )
                assertEquals(1, batch.alerts.size)
                assertEquals(peer, batch.alerts.single().conversationId)
                assertEquals(12, batch.alerts.single().releasedCount)
                assertTrue(batch.alerts.single().shouldNotify)
                assertEquals(12, history.threads().single { it.peer == peer }.unread)
                assertFalse(
                    vault.transaction {
                        ChatListPrefsStore.getDirectInTransaction(vault, peer).archived
                    }
                )
                assertEquals(0, groupStore.inboxSummary(groupId).second)
            }
        } finally {
            DeferredAlertScheduler.cancelAll(context)
            cleanupKeyStore(account)
            root.deleteRecursively()
        }
    }

    @Test
    fun blockMuteIdentityChangeAndAccountDeletionAtomicallyWipeDeferredAlerts() {
        val account = UUID.randomUUID()
        val mutedPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val recoveryPeer = UUID.randomUUID()
        val activePeer = UUID.randomUUID()
        val userId = "user_etq_wipe_$account"
        val root = File(context.cacheDir, "etq-wipe-$account").apply { mkdirs() }
        val isolated = isolatedContext(root)
        val nowMs = System.currentTimeMillis()
        val releaseAtMs = nowMs + TimeUnit.HOURS.toMillis(3)

        try {
            DeferredAlertScheduler.cancelAll(context)
            MessageVault(isolated, account).use { vault ->
                val journal = MessageJournal(vault)
                val peers = listOf(mutedPeer, blockedPeer, recoveryPeer, activePeer)
                vault.transaction {
                    for (p in peers) MessageRequests.markAcceptedInTransaction(vault, p)
                    ChatListPrefsStore.putDirectInTransaction(
                        vault,
                        mutedPeer,
                        ChatListPrefs(archived = true, muted = true),
                    )
                }
                for (p in peers) {
                    receiveDirectDeferred(vault, journal, p, nowMs, "Hold for $p", releaseAtMs)
                }
                DeferredAlertScheduler.syncFromVault(isolated, userId, account, vault, nowMs)

                // Block blockedPeer & flag recoveryPeer identity change.
                journal.setBlocked(true, blockedPeer)
                DeferredAlertScheduler.cancelForConversation(
                    context,
                    blockedPeer,
                    isGroup = false,
                    accountUserId = userId,
                )
                vault.transaction {
                    vault.put("peer-recovery-needed", recoveryPeer.toString(), byteArrayOf(1))
                }

                // Release mutedPeer, blockedPeer, recoveryPeer (keep activePeer in future).
                val batch =
                    DeferredAlertScheduler.reconcileAndPostDue(
                        context = context,
                        accountUserId = userId,
                        accountId = account,
                        vault = vault,
                        nowMs = releaseAtMs + 1_000L,
                        postNotifications = false,
                    )
                val alertsByPeer = batch.alerts.associateBy { it.conversationId }
                // Muted peer: no notification & stays archived!
                assertFalse(alertsByPeer[mutedPeer]?.shouldNotify == true)
                assertTrue(
                    vault.transaction {
                        ChatListPrefsStore.getDirectInTransaction(vault, mutedPeer).archived
                    }
                )
                // Blocked & identity-change peers: zero alerts!
                assertNull(alertsByPeer[blockedPeer])
                assertNull(alertsByPeer[recoveryPeer])
                // Active peer still fired normally.
                assertTrue(alertsByPeer[activePeer]?.shouldNotify == true)

                // Re-arm a future deferred alert, then verify AccountDeletion.eraseLocal wipes
                // everything atomically!
                receiveDirectDeferred(
                    vault,
                    journal,
                    activePeer,
                    nowMs + 10_000L,
                    "Future hold before erasure",
                    releaseAtMs + TimeUnit.HOURS.toMillis(4),
                )
                DeferredAlertScheduler.syncFromVault(
                    isolated,
                    userId,
                    account,
                    vault,
                    nowMs + 10_000L,
                )
                assertEquals(1, DeferredAlertScheduler.pendingEntries(isolated).size)
            }

            AccountDeletion.eraseLocal(
                isolated,
                DeletionRecord(account = account, userID = userId, secret = "s", createdAt = nowMs),
            )
            assertFalse(File(isolated.noBackupFilesDir, "messages/$account").exists())
            assertTrue(DeferredAlertScheduler.pendingEntries(isolated).isEmpty())
            val workAfterErase =
                WorkManager.getInstance(context)
                    .getWorkInfosByTag(DeferredAlertScheduler.GLOBAL_WORK_TAG)
                    .get(5, TimeUnit.SECONDS)
            assertTrue(
                workAfterErase.all { it.state == WorkInfo.State.CANCELLED || it.state.isFinished }
            )
        } finally {
            DeferredAlertScheduler.cancelAll(context)
            cleanupKeyStore(account)
            root.deleteRecursively()
        }
    }

    @Test
    fun vipiHistoryExportStripsHeldAlarmAndRoutineHintMetadataOnRealHardware() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val root = File(context.cacheDir, "etq-backup-$account").apply { mkdirs() }
        val isolated = isolatedContext(root)
        val isolatedRestore = isolatedContext(File(root, "restore").apply { mkdirs() })
        val backupFile = File(root, "etiquette-export.vipihistory")
        val nowMs = System.currentTimeMillis()
        val releaseAtMs = nowMs + TimeUnit.HOURS.toMillis(5)

        try {
            MessageVault(isolated, account).use { sourceVault ->
                val journal = MessageJournal(sourceVault)
                sourceVault.transaction {
                    MessageRequests.markAcceptedInTransaction(sourceVault, peer)
                    LocalRoutineStore.receivePeerInTransaction(
                        vault = sourceVault,
                        peer = peer,
                        raw =
                            PeerRoutineHint(
                                    revision = 42L,
                                    enabled = true,
                                    tz = "America/New_York",
                                    windows =
                                        listOf(
                                            RoutineHintWindow(
                                                kind = RoutineWindowKind.DOWNTIME,
                                                days = WeekdayMask.ALL_DAYS,
                                                startMin = 23 * 60,
                                                endMin = 7 * 60,
                                            )
                                        ),
                                )
                                .toCanonicalJson(),
                        nowMs = nowMs,
                    )
                }
                receiveDirectDeferred(
                    vault = sourceVault,
                    journal = journal,
                    sender = peer,
                    nowMs = nowMs,
                    text = "Portable message body",
                    releaseAtMs = releaseAtMs,
                )
                assertEquals(1, EtiquetteHoldStore.allPendingConversationMetas(sourceVault).size)
                assertNotNull(LocalRoutineStore.peerRoutineHint(sourceVault, peer))

                HistoryBackupStore(sourceVault).export(backupFile, "strong-backup-pass-123")
            }

            // Import into a brand-new encrypted vault for the same account on a new device.
            MessageVault(isolatedRestore, account).use { restoredVault ->
                val backupStore = HistoryBackupStore(restoredVault)
                val inspection = backupStore.validate(backupFile, "strong-backup-pass-123")
                backupStore.merge(backupFile, "strong-backup-pass-123", inspection)

                // Normal message survives, while local hold alarms & routine hints are strictly
                // stripped!
                val restoredHistory = ConversationHistory(restoredVault)
                assertTrue(
                    restoredHistory.messages(peer).any { it.text == "Portable message body" }
                )
                assertTrue(EtiquetteHoldStore.allPendingConversationMetas(restoredVault).isEmpty())
                restoredVault.transaction {
                    assertTrue(restoredVault.ids(EtiquetteHoldStore.KIND_HELD_ALERT).isEmpty())
                    assertTrue(restoredVault.ids(EtiquetteHoldStore.KIND_HELD_META).isEmpty())
                    assertTrue(restoredVault.ids(LocalRoutineStore.KIND_PEER).isEmpty())
                    assertTrue(restoredVault.ids(LocalRoutineStore.KIND_SENT).isEmpty())
                }
            }
        } finally {
            cleanupKeyStore(account)
            root.deleteRecursively()
        }
    }
}
