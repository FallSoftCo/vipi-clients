package co.fallsoft.vipi

import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatListPrefs
import co.fallsoft.vipi.chat.ChatListPrefsStore
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.EtiquetteSendSelection
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.etiquetteRowToSelection
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquetteMutationGuard
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.EtiquetteSheetRowKind
import co.fallsoft.vipi.etiquette.EtiquetteSlotResolver
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.etiquette.PushWakeScheduleMath
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.groups.BroadcastSendRequest
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupV2BroadcastPayload
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.notifications.shouldPostFallbackAlert
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EtiquetteAppTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested transaction" }
            val snapshot = records.entries.associate { it.key to it.value.copyOf() }
            inTx = true
            return try {
                block()
            } catch (error: Throwable) {
                records.clear()
                records.putAll(snapshot)
                throw error
            } finally {
                inTx = false
            }
        }

        private fun checkTx() {
            check(inTx) { "Vault requires transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            records[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            checkTx()
            records.remove(kind to id)
        }

        override fun ids(kind: String): List<String> {
            checkTx()
            return records.keys.filter { it.first == kind }.map { it.second }.sorted()
        }

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> {
            checkTx()
            val upper = prefix + '\uFFFF'
            val bound = before ?: upper
            return records.keys
                .asSequence()
                .filter { it.first == kind }
                .map { it.second }
                .filter { it >= prefix && it < upper && it < bound }
                .sortedDescending()
                .take(limit)
                .toList()
        }
    }

    private fun receiveDirectMessage(
        vault: VaultStore,
        journal: MessageJournal,
        sender: UUID,
        nowMs: Long,
        text: String,
        etiquette: EtiquettePayload?,
        transportSilent: Boolean = etiquette != null && etiquette.mode != EtiquetteMode.STANDARD,
    ): UUID {
        val msgId = UUID.randomUUID()
        val payload =
            JSONObject()
                .put("version", 1)
                .put("id", msgId.toString())
                .put("sender", sender.toString())
                .put("recipient", vault.account.toString())
                .put("createdAt", nowMs)
                .put("text", text)
        if (etiquette != null) {
            ChatFeatures(etiquette = etiquette).writeWire(payload)
        }
        val clear = payload.toString().toByteArray(Charsets.UTF_8)
        val env =
            ChatEnvelope(
                id = msgId,
                sender = sender,
                recipient = vault.account,
                createdAt = nowMs,
                type = 2,
                ciphertext = ByteArray(64) { 7 },
            )
        vault.transaction {
            journal.receiveInTransaction(
                envelope = env,
                now = nowMs,
                transportSilent = transportSilent,
            ) { _, _ ->
                clear
            }
        }
        return msgId
    }

    @Test
    fun directTwelveMessageBurstHoldsUnreadAndArchiveThenReleasesOneCollapsedAlert() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)
        val baseNow = 1_760_000_000_000L
        val releaseAt = baseNow + 3_600_000L

        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, peer)
            ChatListPrefsStore.putDirectInTransaction(vault, peer, ChatListPrefs(archived = true))
        }

        val deferred =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = releaseAt,
                targetTz = "UTC",
            )
        repeat(12) { idx ->
            receiveDirectMessage(
                vault = vault,
                journal = journal,
                sender = peer,
                nowMs = baseNow + idx * 1_000L,
                text = "Deferred #$idx",
                etiquette = deferred,
            )
        }

        // While HELD: unread stays 0, chat stays archived, and 12-message burst collapses to 1 meta
        // row.
        val threadWhileHeld = history.threads().single { it.peer == peer }
        assertEquals(0, threadWhileHeld.unread)
        assertTrue(
            vault.transaction { ChatListPrefsStore.getDirectInTransaction(vault, peer).archived }
        )
        val metas = EtiquetteHoldStore.allPendingConversationMetas(vault)
        assertEquals(1, metas.size)
        assertEquals(12, metas.single().heldCount)
        assertEquals(releaseAt, metas.single().nextReleaseAtMs)

        // Advance clock to releaseAt: promotes HELD -> RELEASED, unarchives, posts 1 collapsed
        // alert.
        val batch = EtiquetteHoldStore.releaseDue(vault, nowMs = releaseAt)
        assertEquals(1, batch.alerts.size)
        val alert = batch.alerts.single()
        assertEquals(peer, alert.conversationId)
        assertFalse(alert.isGroup)
        assertEquals(12, alert.releasedCount)
        assertTrue(alert.shouldNotify)
        assertEquals(12, history.threads().single { it.peer == peer }.unread)
        assertFalse(
            vault.transaction { ChatListPrefsStore.getDirectInTransaction(vault, peer).archived }
        )
        assertTrue(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())
    }

    @Test
    fun earlyOpenCancelsHeldDirectAlertsBeforeRelease() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)
        val nowMs = 1_760_000_000_000L
        val releaseAt = nowMs + 7_200_000L

        vault.transaction { MessageRequests.markAcceptedInTransaction(vault, peer) }
        receiveDirectMessage(
            vault = vault,
            journal = journal,
            sender = peer,
            nowMs = nowMs,
            text = "Check this tomorrow",
            etiquette =
                EtiquettePayload(
                    mode = EtiquetteMode.DEFER,
                    bucket = EtiquetteBucket.TOMORROW_MORNING,
                    deliverAlertAtMs = releaseAt,
                    targetTz = "UTC",
                ),
        )
        assertEquals(1, EtiquetteHoldStore.allPendingConversationMetas(vault).size)

        // User opens the conversation early -> cancels held release atomically.
        assertTrue(history.markRead(peer))
        assertTrue(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())

        // Release timer fires later -> zero alerts, unread stays 0.
        val batch = EtiquetteHoldStore.releaseDue(vault, nowMs = releaseAt + 60_000L)
        assertTrue(batch.alerts.isEmpty())
        assertEquals(0, history.threads().single { it.peer == peer }.unread)
    }

    @Test
    fun groupDeferredMessagesHideUnreadAndNotificationsUntilRelease() {
        val account = UUID.randomUUID()
        val sender = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = InMemoryVaultStore(account)
        val groupStore = GroupsStore(vault)
        val nowMs = 1_760_000_000_000L
        val releaseAt = nowMs + 5_400_000L

        val snapshot =
            GroupSnapshot(
                id = groupId,
                title = "Trip",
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
                            sender,
                            "Sam",
                            "sam",
                            GroupRole.MEMBER,
                            joinedEpoch = 1,
                            device = UUID.randomUUID(),
                            chatFeaturesVersion = 1,
                        ),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        groupStore.save(snapshot)
        groupStore.saveActiveIDs(setOf(groupId))
        groupStore.preferences(groupId) { it.copy(archived = true) }

        val msgId = UUID.randomUUID()
        val deferred =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = releaseAt,
                targetTz = "UTC",
            )
        vault.transaction {
            val outcome =
                EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                    vault = vault,
                    groupId = groupId,
                    sender = sender,
                    messageId = msgId,
                    createdAtMs = nowMs,
                    nowMs = nowMs,
                    etiquette = deferred,
                    transportSilent = true,
                )
            assertTrue(outcome.isHeld)
            groupStore.saveMessageInTransaction(
                GroupMessage(
                    id = msgId,
                    group = groupId,
                    epoch = 1,
                    membershipRevision = 1,
                    sender = sender,
                    text = "See you at lunch",
                    createdAt = nowMs,
                    delivery = GroupDelivery.RECEIVED,
                    features = ChatFeatures(etiquette = deferred),
                    silent = false,
                )
            )
        }

        // While HELD: unread == 0, still archived, and no immediate shade alert.
        assertEquals(0, groupStore.inboxSummary(groupId).second)
        assertTrue(groupStore.preferences(groupId).archived)
        assertNull(
            GroupNotificationSupport.latestAlertableUnread(
                groupStore,
                snapshot,
                account,
                "me",
                emptySet(),
            )
        )

        // Release at releaseAt: unarchives, counts unread == 1, emits 1 collapsed alert.
        val batch = EtiquetteHoldStore.releaseDue(vault, nowMs = releaseAt)
        assertEquals(1, batch.alerts.size)
        assertTrue(batch.alerts.single().isGroup)
        assertTrue(batch.alerts.single().shouldNotify)
        assertFalse(groupStore.preferences(groupId).archived)
        assertEquals(1, groupStore.inboxSummary(groupId).second)
    }

    @Test
    fun localRoutineStoreTrustGatesAndStripsLabels() {
        val vault = InMemoryVaultStore()
        val trustedPeer = UUID.randomUUID()
        val requestPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val recoveryPeer = UUID.randomUUID()

        val defaultConfig = LocalRoutineStore.readConfig(vault, "America/New_York")
        assertTrue(defaultConfig.schedule.shareRoutineHint)
        assertFalse(defaultConfig.schedule.serverQuietWindowEnabled)

        LocalRoutineStore.saveSchedule(
            vault,
            LocalRoutineSchedule(
                tz = "America/New_York",
                blocks =
                    listOf(
                        LocalRoutineBlock(
                            id = "secret-therapy-id",
                            kind = RoutineWindowKind.DOWNTIME,
                            zone = VipiTownZone.SLEEPING,
                            vibe = VipiTownVibe.QUIET,
                            days = WeekdayMask.ALL_DAYS,
                            startMin = 22 * 60 + 13,
                            endMin = 7 * 60 + 11,
                        )
                    ),
                shareRoutineHint = true,
                serverQuietWindowEnabled = false,
            ),
        )

        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, trustedPeer)
            MessageRequests.markAcceptedInTransaction(vault, blockedPeer)
            vault.put("blocked", blockedPeer.toString(), byteArrayOf(1))
            MessageRequests.markAcceptedInTransaction(vault, recoveryPeer)
            vault.put("peer-recovery-needed", recoveryPeer.toString(), byteArrayOf(1))
        }

        val trustedPayload = JSONObject()
        val requestPayload = JSONObject()
        val blockedPayload = JSONObject()
        val recoveryPayload = JSONObject()

        vault.transaction {
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                trustedPayload,
                trustedPeer,
                "dev-1",
                UUID.randomUUID(),
                "America/New_York",
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                requestPayload,
                requestPeer,
                "dev-2",
                UUID.randomUUID(),
                "America/New_York",
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                blockedPayload,
                blockedPeer,
                "dev-3",
                UUID.randomUUID(),
                "America/New_York",
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                recoveryPayload,
                recoveryPeer,
                "dev-4",
                UUID.randomUUID(),
                "America/New_York",
            )
        }

        assertTrue(trustedPayload.has(PeerRoutineHint.FIELD_NAME))
        val hintJson = trustedPayload.getJSONObject(PeerRoutineHint.FIELD_NAME).toString()
        assertFalse(hintJson.contains("secret-therapy-id"))
        assertFalse(requestPayload.has(PeerRoutineHint.FIELD_NAME))
        assertFalse(blockedPayload.has(PeerRoutineHint.FIELD_NAME))
        assertFalse(recoveryPayload.has(PeerRoutineHint.FIELD_NAME))
    }

    @Test
    fun backupPortableAndExportableKindsStripDeferredAlertAndRoutineHints() {
        val candidates =
            listOf(
                "incoming",
                "outgoing",
                EtiquetteHoldStore.KIND_HELD_ALERT,
                EtiquetteHoldStore.KIND_HELD_META,
                LocalRoutineStore.KIND_PEER,
                LocalRoutineStore.KIND_SENT,
            )
        val exportable = HistoryBackupStore.exportableKinds(candidates)
        assertEquals(listOf("incoming", "outgoing"), exportable)
        assertTrue(
            co.fallsoft.vipi.etiquette.DeferredThreadStateMachine.shouldStripVaultKindFromBackup(
                EtiquetteHoldStore.KIND_HELD_ALERT
            )
        )
        assertTrue(
            co.fallsoft.vipi.etiquette.DeferredThreadStateMachine.shouldStripVaultKindFromBackup(
                EtiquetteHoldStore.KIND_HELD_META
            )
        )
        assertTrue(
            co.fallsoft.vipi.etiquette.DeferredThreadStateMachine.shouldStripVaultKindFromBackup(
                LocalRoutineStore.KIND_PEER
            )
        )
        assertTrue(
            co.fallsoft.vipi.etiquette.DeferredThreadStateMachine.shouldStripVaultKindFromBackup(
                LocalRoutineStore.KIND_SENT
            )
        )
    }

    @Test
    fun wireContractKeepsRequiredFeaturesZeroAndSupportsWakeV1AndFiveRowSheet() {
        val nowMs = 1_760_000_000_000L
        val targetMs = nowMs + 3_600_000L
        val wakeBucket = PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs, nowMs)

        // Direct RoutedMessage: deferred emits silent=true + wake_bucket_at, keeps
        // required_chat_features_version omitted (0)
        val env =
            ChatEnvelope(
                id = UUID.randomUUID(),
                sender = UUID.randomUUID(),
                recipient = UUID.randomUUID(),
                createdAt = nowMs,
                type = 2,
                ciphertext = ByteArray(48) { 3 },
            )
        val routed =
            RoutedMessage(
                envelope = env,
                senderDevice = UUID.randomUUID(),
                recipientDevice = UUID.randomUUID(),
                attachmentIds = emptyList(),
                featureEvent = false,
                silent = true,
                wakeBucketAtMs = wakeBucket,
            )
        val wire = routed.sendJSON()
        assertTrue(wire.getBoolean("silent"))
        assertTrue(wire.has("wake_bucket_at"))
        assertFalse(wire.has("required_chat_features_version"))

        // Groups v2 broadcast payload & send request
        val etiquette =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.LUNCH,
                deliverAlertAtMs = targetMs,
                targetTz = "America/New_York",
            )
        val gv2 =
            GroupV2BroadcastPayload(
                messageId = UUID.randomUUID().toString(),
                groupId = UUID.randomUUID().toString(),
                senderId = UUID.randomUUID().toString(),
                senderDeviceId = UUID.randomUUID().toString(),
                epoch = 1,
                membershipRevision = 1,
                createdAtMs = nowMs,
                text = "Lunch check-in",
                etiquetteJson = etiquette.toCanonicalJson(),
            )
        val decodedGv2 = GroupV2BroadcastPayload.decode(gv2.encode())
        assertEquals(etiquette.toCanonicalJson(), decodedGv2.etiquetteJson)

        val broadcastReq =
            BroadcastSendRequest(
                messageId = UUID.randomUUID(),
                expectedEpoch = 1,
                ciphertext = ByteArray(48) { 9 },
                silent = true,
                createdAtMs = nowMs,
                wakeBucketAtMs = wakeBucket,
            )
        assertTrue(broadcastReq.toJson().has("wake_bucket_at"))
        val plainBroadcastReq =
            BroadcastSendRequest(
                messageId = UUID.randomUUID(),
                expectedEpoch = 1,
                ciphertext = ByteArray(48) { 9 },
            )
        assertFalse(plainBroadcastReq.toJson().has("wake_bucket_at"))

        // wake-v1 push handling & zero generic fallback leak
        assertTrue(VipiMessagingService.shouldHandlePushData(mapOf("kind" to "wake-v1")))
        assertTrue(VipiMessagingService.shouldHandlePushData(mapOf("kind" to "deferred_wake")))
        assertTrue(VipiMessagingService.shouldHandlePushData(mapOf("wake_version" to "wake-v1")))
        val gen = UUID.randomUUID()
        assertFalse(
            shouldPostFallbackAlert(
                synced = false,
                runAttemptCount = 1,
                urgency = "wake-v1",
                expectedUser = "user_1",
                startedGeneration = gen,
                currentGeneration = gen,
                notificationsAllowed = true,
                isCurrentAccount = { true },
                hasPendingDeletion = { false },
            )
        )

        // 5-row sheet selection + anti-pull-forward invariant
        val rows = EtiquetteSlotResolver.buildComposerSheetRows(nowMs, "America/New_York")
        assertEquals(5, rows.size)
        assertEquals(EtiquetteSheetRowKind.SILENT_NOW, rows[0].kind)
        assertEquals(EtiquetteSheetRowKind.NEXT_OPEN, rows[1].kind)
        assertEquals(EtiquetteSheetRowKind.PICK_A_TIME, rows[4].kind)
        assertEquals(EtiquetteSendSelection.SilentNow, etiquetteRowToSelection(rows[0]))
        val nextOpenSelection = etiquetteRowToSelection(rows[1]) as? EtiquetteSendSelection.Deferred
        assertNotNull(nextOpenSelection)
        assertEquals(EtiquetteBucket.NEXT_OPEN, nextOpenSelection!!.payload.bucket)
        assertNull(etiquetteRowToSelection(rows[4]))
        assertFalse(
            EtiquetteMutationGuard.isSenderPostSendEditAllowed(
                etiquette,
                EtiquettePayload(mode = EtiquetteMode.STANDARD),
            )
        )
    }
}
