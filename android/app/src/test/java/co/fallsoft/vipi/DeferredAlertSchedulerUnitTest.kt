package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.HeldConversationMeta
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.ReleasedConversationAlert
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.notifications.DeferredAlertOsBridge
import co.fallsoft.vipi.notifications.DeferredAlertScheduleEntry
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import java.io.File
import java.nio.file.Files
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Comprehensive JVM unit test suite for [DeferredAlertScheduler] exercising real AES-256-GCM
 * [PrivateRecords], real [EtiquetteHoldStore], `accountUserId` scoping, 12-message burst collapse,
 * muted / 0-held refusal (`M14`), `"posted-notification"` & `"posted-group-notification"` markers,
 * fallback cancellation when `accountUserId == null`, unmute re-arming, and Direct-Boot re-arming.
 */
class DeferredAlertSchedulerUnitTest {
    private class InMemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = mutableMapOf<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also { keys[alias] = it }
    }

    private class FileAtomicStorage : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

        override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
            baseFile.parentFile?.mkdirs()
            baseFile.writeBytes(bytes)
            syncDirectory()
        }

        override fun syncDirectory(directory: File) = Unit
    }

    private class TestDeferredOsBridge(
        private val recordsInstance: PrivateRecords,
        var userUnlocked: Boolean = true,
        var currentActiveUserId: String? = "user_alpha",
        var deletionPending: Boolean = false,
        var allowPostNotification: Boolean = true,
    ) : DeferredAlertOsBridge {
        val armedAlarms = LinkedHashMap<Pair<String, String>, Long>()
        val scheduledWorks = LinkedHashMap<String, Pair<DeferredAlertScheduleEntry, Long>>()
        val immediateWorks = mutableListOf<Triple<String, UUID, String>>()
        val postedNotifications = LinkedHashMap<String, ReleasedConversationAlert>()
        var cancelAllWorkCount = 0
        var clearAllNotificationsCount = 0

        override fun isUserUnlocked(): Boolean = userUnlocked

        override fun privateRecords(): PrivateRecords? = if (userUnlocked) recordsInstance else null

        override fun activeUserId(): String? = currentActiveUserId

        override fun hasDeletionPending(): Boolean = deletionPending

        override fun armAlarm(entry: DeferredAlertScheduleEntry, triggerAtMs: Long) {
            armedAlarms[entry.accountUserId to entry.conversationKey] = triggerAtMs
        }

        override fun cancelAlarm(accountUserId: String, conversationKey: String) {
            armedAlarms.remove(accountUserId to conversationKey)
        }

        override fun enqueueWork(entry: DeferredAlertScheduleEntry, delayMs: Long) {
            val unique =
                DeferredAlertScheduler.uniqueWorkName(entry.accountUserId, entry.conversationKey)
            scheduledWorks[unique] = entry to delayMs
        }

        override fun enqueueImmediateWork(
            accountUserId: String,
            accountId: UUID,
            conversationKey: String,
        ) {
            immediateWorks += Triple(accountUserId, accountId, conversationKey)
        }

        override fun cancelUniqueWork(accountUserId: String?, conversationKey: String) {
            if (!accountUserId.isNullOrBlank()) {
                scheduledWorks.remove(
                    DeferredAlertScheduler.uniqueWorkName(accountUserId, conversationKey)
                )
            } else {
                val keys =
                    scheduledWorks
                        .filterValues { it.first.conversationKey == conversationKey }
                        .keys
                        .toList()
                for (k in keys) scheduledWorks.remove(k)
            }
        }

        override fun cancelAllWork() {
            cancelAllWorkCount++
            scheduledWorks.clear()
        }

        override fun postNotification(
            accountUserId: String,
            alert: ReleasedConversationAlert,
        ): Boolean {
            if (!allowPostNotification) return false
            val tag = DeferredAlertScheduler.notificationTag(accountUserId, alert.conversationKey)
            postedNotifications[tag] = alert
            return true
        }

        override fun cancelPostedNotification(accountUserId: String, conversationKey: String) {
            postedNotifications.remove(
                DeferredAlertScheduler.notificationTag(accountUserId, conversationKey)
            )
        }

        override fun clearAllPostedNotifications() {
            clearAllNotificationsCount++
            postedNotifications.clear()
        }
    }

    private lateinit var tempDir: File
    private lateinit var records: PrivateRecords
    private lateinit var bridge: TestDeferredOsBridge

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("vipi-deferred-sched-unit").toFile()
        records = PrivateRecords(tempDir, InMemoryKeyProvider(), FileAtomicStorage())
        bridge = TestDeferredOsBridge(records)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun receiveDeferredDirect(
        vault: TestVaultStore,
        journal: MessageJournal,
        sender: UUID,
        nowMs: Long,
        releaseAtMs: Long,
        text: String,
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
                ciphertext = ByteArray(64) { 5 },
            )
        vault.transaction {
            journal.receiveInTransaction(envelope = env, now = nowMs, transportSilent = false) {
                _,
                _ ->
                clear
            }
        }
        return msgId
    }

    @Test
    fun m14_scheduleOrUpdateRefusesMutedOrZeroHeldAndCollapsesTwelveMessageBurst() {
        val accountId = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val userId = "user_alpha"
        val nowMs = 1_760_000_000_000L
        val releaseAt = nowMs + 3_600_000L
        val convKey = EtiquetteHoldStore.conversationKey(peer, isGroup = false)

        // 1. Valid active meta schedules 1 alarm + 1 unique work + 1 encrypted PrivateRecords row.
        val validMeta =
            HeldConversationMeta(
                conversationId = peer,
                isGroup = false,
                nextReleaseAtMs = releaseAt,
                heldCount = 1,
                muted = false,
            )
        assertTrue(
            DeferredAlertScheduler.scheduleOrUpdate(bridge, userId, accountId, validMeta, nowMs)
        )
        assertEquals(1, DeferredAlertScheduler.pendingEntries(bridge, userId).size)
        assertEquals(releaseAt, bridge.armedAlarms[userId to convKey])
        assertEquals(
            1,
            bridge.scheduledWorks.count {
                it.key == DeferredAlertScheduler.uniqueWorkName(userId, convKey)
            },
        )

        // 2. Muted meta MUST return false and cancel existing alarm, work, and persisted entry
        //    (empirically kills M14!).
        val mutedMeta = validMeta.copy(muted = true)
        assertFalse(
            DeferredAlertScheduler.scheduleOrUpdate(bridge, userId, accountId, mutedMeta, nowMs)
        )
        assertTrue(DeferredAlertScheduler.pendingEntries(bridge, userId).isEmpty())
        assertNull(bridge.armedAlarms[userId to convKey])
        assertTrue(bridge.scheduledWorks.isEmpty())

        // 3. Re-arm, then verify 0-held meta ALSO returns false and cancels cleanly (kills M14!).
        assertTrue(
            DeferredAlertScheduler.scheduleOrUpdate(bridge, userId, accountId, validMeta, nowMs)
        )
        val zeroHeldMeta = validMeta.copy(heldCount = 0)
        assertFalse(
            DeferredAlertScheduler.scheduleOrUpdate(bridge, userId, accountId, zeroHeldMeta, nowMs)
        )
        assertTrue(DeferredAlertScheduler.pendingEntries(bridge, userId).isEmpty())
        assertTrue(bridge.armedAlarms.isEmpty())
        assertTrue(bridge.scheduledWorks.isEmpty())

        // 4. 12-message burst collapses to 1 schedule entry with min(releaseAtMs) and heldCount=12.
        val vault = TestVaultStore(accountId)
        val journal = MessageJournal(vault)
        vault.transaction { MessageRequests.markAcceptedInTransaction(vault, peer) }
        repeat(12) { idx ->
            receiveDeferredDirect(
                vault = vault,
                journal = journal,
                sender = peer,
                nowMs = nowMs + idx * 500L,
                releaseAtMs = releaseAt + idx * 60_000L,
                text = "Burst #$idx",
            )
        }
        DeferredAlertScheduler.syncFromVault(bridge, userId, accountId, vault, nowMs)
        val pending = DeferredAlertScheduler.pendingEntries(bridge, userId)
        assertEquals(1, pending.size)
        assertEquals(12, pending.single().heldCount)
        assertEquals(releaseAt, pending.single().releaseAtMs)
        assertEquals(1, bridge.armedAlarms.size)
        assertEquals(1, bridge.scheduledWorks.size)
    }

    @Test
    fun p24_accountUserIdScopingIsolatesPrivateRecordsUniqueWorkAlarmsAndCancellations() {
        val sharedGroupId = UUID.randomUUID()
        val convKey = EtiquetteHoldStore.conversationKey(sharedGroupId, isGroup = true)
        val accountAlpha = UUID.randomUUID()
        val accountBeta = UUID.randomUUID()
        val nowMs = 1_760_000_000_000L

        assertNotEquals(
            DeferredAlertScheduler.uniqueWorkName("user_alpha", convKey),
            DeferredAlertScheduler.uniqueWorkName("user_beta", convKey),
        )
        assertNotEquals(
            DeferredAlertScheduler.privateRecordKey("user_alpha"),
            DeferredAlertScheduler.privateRecordKey("user_beta"),
        )
        assertNotEquals(
            DeferredAlertScheduler.alarmRequestCode("user_alpha", convKey),
            DeferredAlertScheduler.alarmRequestCode("user_beta", convKey),
        )
        assertNotEquals(
            DeferredAlertScheduler.notificationTag("user_alpha", convKey),
            DeferredAlertScheduler.notificationTag("user_beta", convKey),
        )

        val metaAlpha =
            HeldConversationMeta(
                conversationId = sharedGroupId,
                isGroup = true,
                nextReleaseAtMs = nowMs + 1_800_000L,
                heldCount = 2,
                muted = false,
            )
        val metaBeta =
            HeldConversationMeta(
                conversationId = sharedGroupId,
                isGroup = true,
                nextReleaseAtMs = nowMs + 3_600_000L,
                heldCount = 5,
                muted = false,
            )

        assertTrue(
            DeferredAlertScheduler.scheduleOrUpdate(
                bridge,
                "user_alpha",
                accountAlpha,
                metaAlpha,
                nowMs,
            )
        )
        assertTrue(
            DeferredAlertScheduler.scheduleOrUpdate(
                bridge,
                "user_beta",
                accountBeta,
                metaBeta,
                nowMs,
            )
        )

        assertEquals(2, DeferredAlertScheduler.pendingEntries(bridge).size)
        assertEquals(
            2,
            DeferredAlertScheduler.pendingEntries(bridge, "user_alpha").single().heldCount,
        )
        assertEquals(
            5,
            DeferredAlertScheduler.pendingEntries(bridge, "user_beta").single().heldCount,
        )
        assertNotNull(records.read(DeferredAlertScheduler.privateRecordKey("user_alpha")))
        assertNotNull(records.read(DeferredAlertScheduler.privateRecordKey("user_beta")))

        // Cancelling user_alpha's group conversation MUST NOT touch user_beta's schedule, alarm,
        // or unique WorkManager job!
        DeferredAlertScheduler.cancelForConversation(bridge, convKey, accountUserId = "user_alpha")
        assertTrue(DeferredAlertScheduler.pendingEntries(bridge, "user_alpha").isEmpty())
        assertEquals(1, DeferredAlertScheduler.pendingEntries(bridge, "user_beta").size)
        assertNull(bridge.armedAlarms["user_alpha" to convKey])
        assertNotNull(bridge.armedAlarms["user_beta" to convKey])
        assertTrue(
            DeferredAlertScheduler.uniqueWorkName("user_beta", convKey) in bridge.scheduledWorks
        )
    }

    @Test
    fun p13_reconcileAndPostDueRecordsPostedMarkersAndFallbackCancelDismissesGroupNotification() {
        val accountId = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val groupSender = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val userId = "user_alpha"
        bridge.currentActiveUserId = userId
        val vault = TestVaultStore(accountId)
        val journal = MessageJournal(vault)
        val groupStore = GroupsStore(vault)
        val nowMs = 1_760_000_000_000L
        val releaseAt = nowMs + 3_600_000L
        val laterReleaseAt = nowMs + 7_200_000L
        val laterPeer = UUID.randomUUID()

        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, peer)
            MessageRequests.markAcceptedInTransaction(vault, laterPeer)
        }
        var newestDirectId = UUID.randomUUID()
        repeat(3) { idx ->
            newestDirectId =
                receiveDeferredDirect(
                    vault = vault,
                    journal = journal,
                    sender = peer,
                    nowMs = nowMs + idx * 1_000L,
                    releaseAtMs = releaseAt,
                    text = "Direct due #$idx",
                )
        }
        receiveDeferredDirect(
            vault = vault,
            journal = journal,
            sender = laterPeer,
            nowMs = nowMs,
            releaseAtMs = laterReleaseAt,
            text = "Still future",
        )

        val groupSnap =
            GroupSnapshot(
                id = groupId,
                title = "Dinner",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(
                            accountId,
                            "Me",
                            "me",
                            GroupRole.OWNER,
                            joinedEpoch = 1,
                            device = UUID.randomUUID(),
                            chatFeaturesVersion = 1,
                        ),
                        GroupMember(
                            groupSender,
                            "Nia",
                            "nia",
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
        val groupMsgId = UUID.randomUUID()
        val deferred =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = releaseAt,
                targetTz = "UTC",
            )
        vault.transaction {
            EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                vault = vault,
                groupId = groupId,
                sender = groupSender,
                messageId = groupMsgId,
                createdAtMs = nowMs,
                nowMs = nowMs,
                etiquette = deferred,
            )
            groupStore.saveMessageInTransaction(
                GroupMessage(
                    id = groupMsgId,
                    group = groupId,
                    epoch = 1,
                    membershipRevision = 1,
                    sender = groupSender,
                    text = "Group deferred message",
                    createdAt = nowMs,
                    delivery = GroupDelivery.RECEIVED,
                    features = ChatFeatures(etiquette = deferred),
                    silent = false,
                )
            )
        }

        DeferredAlertScheduler.syncFromVault(bridge, userId, accountId, vault, nowMs)
        assertEquals(3, DeferredAlertScheduler.pendingEntries(bridge, userId).size)

        // Fire due release at releaseAt while backgrounded (postNotifications = true)
        val batch =
            DeferredAlertScheduler.reconcileAndPostDue(
                bridge = bridge,
                accountUserId = userId,
                accountId = accountId,
                vault = vault,
                nowMs = releaseAt,
                postNotifications = true,
            )
        assertEquals(2, batch.alerts.size)
        assertEquals(1, batch.rearmConversations.size)
        assertEquals(laterPeer, batch.rearmConversations.single().conversationId)
        assertEquals(2, bridge.postedNotifications.size)

        // Verify vault recorded "posted-notification" & "posted-group-notification" (renderID!)
        // so a subsequent InboxWorker sync does NOT double-notify!
        assertEquals(
            newestDirectId.toString(),
            vault.rawValue("posted-notification", peer.toString())?.toString(Charsets.UTF_8),
        )
        assertEquals(
            "group:$groupId:$groupMsgId",
            vault
                .rawValue(
                    GroupNotificationSupport.POSTED_GROUP_NOTIFICATION_KIND,
                    groupId.toString(),
                )
                ?.toString(Charsets.UTF_8),
        )
        val groupCandidateAfterPost =
            GroupNotificationSupport.latestAlertableUnread(
                groupStore,
                groupSnap,
                accountId,
                "me",
                emptySet(),
            )
        assertNotNull(groupCandidateAfterPost)
        assertFalse(
            "Group notification must not re-fire as pending",
            groupCandidateAfterPost!!.pending,
        )

        // Even after the group's schedule entry was already cleared on release, calling
        // cancelForConversation(..., accountUserId = null) falls back to activeUserId() and
        // dismisses the posted group notification!
        val groupNotifTag =
            DeferredAlertScheduler.notificationTag(
                userId,
                EtiquetteHoldStore.conversationKey(groupId, isGroup = true),
            )
        assertTrue(groupNotifTag in bridge.postedNotifications)
        DeferredAlertScheduler.cancelForConversation(
            bridge = bridge,
            conversationKey = EtiquetteHoldStore.conversationKey(groupId, isGroup = true),
            accountUserId = null,
        )
        assertFalse(groupNotifTag in bridge.postedNotifications)
    }

    @Test
    fun p14_unmuteRearmsBootRearmPurgesInactiveAccountsAndCancelAllWipesEverything() {
        val accountAlpha = UUID.randomUUID()
        val accountBeta = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val peerBeta = UUID.randomUUID()
        val nowMs = 1_760_000_000_000L
        val releaseAt = nowMs + 3_600_000L
        val vaultAlpha = TestVaultStore(accountAlpha)

        // Hold a message in a muted group -> syncFromVault arms 0 alarms; unmuting re-arms 1 alarm!
        val deferred =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = releaseAt,
                targetTz = "UTC",
            )
        val groupStore = GroupsStore(vaultAlpha)
        groupStore.preferences(groupId) { it.copy(muted = true) }
        vaultAlpha.transaction {
            val outcome =
                EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                    vault = vaultAlpha,
                    groupId = groupId,
                    sender = UUID.randomUUID(),
                    messageId = UUID.randomUUID(),
                    createdAtMs = nowMs,
                    nowMs = nowMs,
                    etiquette = deferred,
                )
            assertTrue(outcome.isHeld)
        }
        DeferredAlertScheduler.syncFromVault(bridge, "user_alpha", accountAlpha, vaultAlpha, nowMs)
        assertTrue(bridge.armedAlarms.isEmpty())

        // Unmute the group -> re-arms cleanly!
        groupStore.preferences(groupId) { it.copy(muted = false) }
        val unmutedMeta = vaultAlpha.transaction {
            EtiquetteHoldStore.setConversationMutedInTransaction(
                vaultAlpha,
                groupId,
                isGroup = true,
                muted = false,
            )
        }
        assertNotNull(unmutedMeta)
        assertTrue(
            DeferredAlertScheduler.scheduleOrUpdate(
                bridge,
                "user_alpha",
                accountAlpha,
                unmutedMeta!!,
                nowMs,
            )
        )
        assertEquals(1, bridge.armedAlarms.size)

        // Also persist an entry for user_beta, simulate reboot while locked, then unlock as
        // user_alpha -> user_beta is purged and user_alpha is re-armed!
        DeferredAlertScheduler.scheduleOrUpdate(
            bridge,
            "user_beta",
            accountBeta,
            HeldConversationMeta(
                peerBeta,
                isGroup = false,
                releaseAt,
                heldCount = 1,
                muted = false,
            ),
            nowMs,
        )
        bridge.armedAlarms.clear()
        bridge.scheduledWorks.clear()

        bridge.userUnlocked = false
        assertEquals(0, DeferredAlertScheduler.rearmAllFromPersistedSchedule(bridge, nowMs))
        assertTrue(DeferredAlertScheduler.pendingEntries(bridge).isEmpty())

        bridge.userUnlocked = true
        bridge.currentActiveUserId = "user_alpha"
        assertEquals(1, DeferredAlertScheduler.rearmAllFromPersistedSchedule(bridge, nowMs))
        assertEquals(1, DeferredAlertScheduler.pendingEntries(bridge).size)
        assertEquals(
            "user_alpha",
            DeferredAlertScheduler.pendingEntries(bridge).single().accountUserId,
        )
        assertEquals(1, bridge.armedAlarms.size)

        // Pending account deletion on boot wipes everything fail-closed!
        bridge.deletionPending = true
        assertEquals(0, DeferredAlertScheduler.rearmAllFromPersistedSchedule(bridge, nowMs))
        assertTrue(DeferredAlertScheduler.pendingEntries(bridge).isEmpty())
        assertTrue(bridge.armedAlarms.isEmpty())
        assertTrue(bridge.scheduledWorks.isEmpty())
    }
}
