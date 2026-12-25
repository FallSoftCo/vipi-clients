package co.fallsoft.vipi

import co.fallsoft.vipi.auth.DeviceRecovery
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
import co.fallsoft.vipi.chat.MessageReaction
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.etiquetteRowToSelection
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.RoutedMessage
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.etiquette.DeferredThreadStateMachine
import co.fallsoft.vipi.etiquette.EtiquetteBucket
import co.fallsoft.vipi.etiquette.EtiquetteDecisionAction
import co.fallsoft.vipi.etiquette.EtiquetteMode
import co.fallsoft.vipi.etiquette.EtiquetteMutationGuard
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.EtiquetteSheetRowKind
import co.fallsoft.vipi.etiquette.EtiquetteSlotResolver
import co.fallsoft.vipi.etiquette.LocalRoutineBlock
import co.fallsoft.vipi.etiquette.LocalRoutineSchedule
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.etiquette.PushWakeScheduleMath
import co.fallsoft.vipi.etiquette.RoutineHintWindow
import co.fallsoft.vipi.etiquette.RoutineWindowKind
import co.fallsoft.vipi.etiquette.VipiTownVibe
import co.fallsoft.vipi.etiquette.VipiTownZone
import co.fallsoft.vipi.etiquette.WeekdayMask
import co.fallsoft.vipi.groups.AtomicBroadcastOutcome
import co.fallsoft.vipi.groups.BroadcastItem
import co.fallsoft.vipi.groups.BroadcastSendRequest
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupApprovedRoster
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupNotificationSupport
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupV2BroadcastPayload
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2BroadcastCodec
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.notifications.VipiMessagingService
import co.fallsoft.vipi.notifications.shouldPostFallbackAlert
import java.nio.file.Files
import java.time.Instant
import java.util.Base64
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EtiquetteAppTest {
    private fun receiveDirectMessage(
        vault: VaultStore,
        journal: MessageJournal,
        sender: UUID,
        nowMs: Long,
        text: String,
        etiquette: EtiquettePayload?,
        transportSilent: Boolean = etiquette?.mode == EtiquetteMode.SILENT,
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

    private fun establishDirectSignalPair(
        nowMs: Long
    ): Pair<Pair<TestVaultStore, MessagingCore>, Pair<TestVaultStore, MessagingCore>> {
        val aliceId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val aliceVault = TestVaultStore(aliceId)
        val bobVault = TestVaultStore(bobId)
        val aliceCore = MessagingCore(aliceVault)
        val bobCore = MessagingCore(bobVault)

        val bobPub = bobCore.keys.publication(nowMs, count = 4, forceLastResortPublish = true)
        bobCore.keys.published(1)
        val spk = bobPub.getJSONObject("signed")
        val otpk = bobPub.getJSONArray("one_time").getJSONObject(0)
        val reqId = UUID.randomUUID()
        val claimResponse =
            JSONObject()
                .put("request_id", reqId.toString())
                .put("user_id", bobId.toString())
                .put("device_id", bobCore.device.id.toString())
                .put("signal_device_id", 1)
                .put("registration_id", bobPub.getInt("registration_id"))
                .put("identity_key", bobPub.getString("identity_key"))
                .put("signed", spk)
                .put("one_time", otpk)
        aliceVault.transaction {
            aliceVault.put(
                "pending-claim",
                bobId.toString(),
                reqId.toString().toByteArray(Charsets.UTF_8),
            )
        }
        aliceCore.keys.establish(bobId, reqId, claimResponse)
        return (aliceVault to aliceCore) to (bobVault to bobCore)
    }

    @Test
    fun directTwelveMessageBurstHoldsUnreadAndArchiveThenReleasesOneCollapsedAlert() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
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

        val threadWhileHeld = history.threads().single { it.peer == peer }
        assertEquals(0, threadWhileHeld.unread)
        assertTrue(
            vault.transaction { ChatListPrefsStore.getDirectInTransaction(vault, peer).archived }
        )
        val metas = EtiquetteHoldStore.allPendingConversationMetas(vault)
        assertEquals(1, metas.size)
        assertEquals(12, metas.single().heldCount)
        assertEquals(releaseAt, metas.single().nextReleaseAtMs)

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
        val vault = TestVaultStore()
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

        assertTrue(history.markRead(peer))
        assertTrue(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())

        val batch = EtiquetteHoldStore.releaseDue(vault, nowMs = releaseAt + 60_000L)
        assertTrue(batch.alerts.isEmpty())
        assertEquals(0, history.threads().single { it.peer == peer }.unread)
    }

    @Test
    fun m03_localRoutineStoreSuppressesGuestContactsAndSelfGuestAccounts() {
        val vault = TestVaultStore()
        val trustedPeer = UUID.randomUUID()
        val requestPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val recoveryPeer = UUID.randomUUID()
        val guestContactPeer = UUID.randomUUID()
        val nowMs = 1_760_000_000_000L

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
            nowMs = nowMs,
        )

        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, trustedPeer)
            MessageRequests.markAcceptedInTransaction(vault, blockedPeer)
            vault.put("blocked", blockedPeer.toString(), byteArrayOf(1))
            MessageRequests.markAcceptedInTransaction(vault, recoveryPeer)
            vault.put("peer-recovery-needed", recoveryPeer.toString(), byteArrayOf(1))
            // Guest contact who IS accepted in MessageRequests must STILL be blocked from
            // routine_hint sharing & ingestion (kills M03!).
            MessageRequests.markAcceptedInTransaction(vault, guestContactPeer)
            vault.put(
                "contact",
                guestContactPeer.toString(),
                JSONObject()
                    .put("id", guestContactPeer.toString())
                    .put("username", "guest_1")
                    .put("display_name", "Guest Visitor")
                    .put("is_guest", true)
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
        }

        val incomingHintJson =
            PeerRoutineHint(
                    revision = 99L,
                    enabled = true,
                    tz = "America/New_York",
                    windows =
                        listOf(
                            RoutineHintWindow(
                                kind = RoutineWindowKind.DOWNTIME,
                                days = WeekdayMask.ALL_DAYS,
                                startMin = 22 * 60,
                                endMin = 7 * 60,
                            )
                        ),
                )
                .toCanonicalJson()

        val trustedPayload = JSONObject()
        val requestPayload = JSONObject()
        val blockedPayload = JSONObject()
        val recoveryPayload = JSONObject()
        val guestContactPayload = JSONObject()

        vault.transaction {
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                trustedPayload,
                trustedPeer,
                "dev-1",
                UUID.randomUUID(),
                "America/New_York",
                nowMs = nowMs,
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                requestPayload,
                requestPeer,
                "dev-2",
                UUID.randomUUID(),
                "America/New_York",
                nowMs = nowMs,
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                blockedPayload,
                blockedPeer,
                "dev-3",
                UUID.randomUUID(),
                "America/New_York",
                nowMs = nowMs,
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                recoveryPayload,
                recoveryPeer,
                "dev-4",
                UUID.randomUUID(),
                "America/New_York",
                nowMs = nowMs,
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                vault,
                guestContactPayload,
                guestContactPeer,
                "dev-5",
                UUID.randomUUID(),
                "America/New_York",
                nowMs = nowMs,
            )
            LocalRoutineStore.receivePeerInTransaction(
                vault,
                guestContactPeer,
                incomingHintJson,
                nowMs = nowMs,
            )
            LocalRoutineStore.receivePeerInTransaction(
                vault,
                trustedPeer,
                incomingHintJson,
                nowMs = nowMs,
            )
        }

        assertTrue(trustedPayload.has(PeerRoutineHint.FIELD_NAME))
        val hintJson = trustedPayload.getJSONObject(PeerRoutineHint.FIELD_NAME).toString()
        assertFalse(hintJson.contains("secret-therapy-id"))
        assertFalse(requestPayload.has(PeerRoutineHint.FIELD_NAME))
        assertFalse(blockedPayload.has(PeerRoutineHint.FIELD_NAME))
        assertFalse(recoveryPayload.has(PeerRoutineHint.FIELD_NAME))
        assertFalse(guestContactPayload.has(PeerRoutineHint.FIELD_NAME))
        assertNull(LocalRoutineStore.peerRoutineHint(vault, guestContactPeer))
        assertNotNull(LocalRoutineStore.peerRoutineHint(vault, trustedPeer))

        // [P1-1] Self-guest account ("local"/"is-guest-account") must NEVER leak outbound or
        // store/expose inbound routine_hint even when talking to an accepted non-guest contact!
        val selfGuestVault = TestVaultStore()
        LocalRoutineStore.saveSchedule(
            selfGuestVault,
            LocalRoutineSchedule(
                tz = "UTC",
                blocks = listOf(LocalRoutineStore.defaultDowntimeBlock()),
                shareRoutineHint = true,
            ),
            nowMs = nowMs,
        )
        val selfGuestOutbound = JSONObject()
        selfGuestVault.transaction {
            LocalRoutineStore.setSelfGuestInTransaction(selfGuestVault, true)
            MessageRequests.markAcceptedInTransaction(selfGuestVault, trustedPeer)
            assertFalse(
                LocalRoutineStore.trustContextInTransaction(selfGuestVault, trustedPeer)
                    .canShareOrAcceptProfileHints
            )
            LocalRoutineStore.attachIfNeededInTransaction(
                selfGuestVault,
                selfGuestOutbound,
                trustedPeer,
                "dev-full",
                UUID.randomUUID(),
                "UTC",
                nowMs = nowMs,
            )
            LocalRoutineStore.receivePeerInTransaction(
                selfGuestVault,
                trustedPeer,
                incomingHintJson,
                nowMs = nowMs,
            )
        }
        assertFalse(selfGuestOutbound.has(PeerRoutineHint.FIELD_NAME))
        assertNull(LocalRoutineStore.peerRoutineHint(selfGuestVault, trustedPeer))
        assertTrue(
            selfGuestVault.transaction {
                LocalRoutineStore.allPeerRoutineHintsInTransaction(selfGuestVault).isEmpty()
            }
        )
    }

    @Test
    fun m06_m07_p02_p03_realMessagingCoreQueueAndNonSealedSilentFailClosed() {
        val nowMs = 1_760_000_000_000L
        val targetMs = nowMs + 3_700_000L
        val expectedWakeBucket = PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs, nowMs)
        val (alicePair, bobPair) = establishDirectSignalPair(nowMs)
        val (aliceVault, aliceCore) = alicePair
        val (bobVault, bobCore) = bobPair
        val alice = aliceVault.account
        val bob = bobVault.account

        LocalRoutineStore.saveSchedule(
            aliceVault,
            LocalRoutineSchedule(
                tz = "America/New_York",
                blocks = listOf(LocalRoutineStore.defaultDowntimeBlock()),
                shareRoutineHint = true,
            ),
            nowMs = nowMs,
        )

        // 1. Outgoing DEFER via real MessagingCore.queue (kills M06 + M07 + verifies P0-2):
        //    - EtiquetteSendSelection.Deferred.isSilent == false (no false muted-bell icon!)
        //    - outer silent == false (omitted on sendJSON()), wake_bucket_at == ISO-8601 UTC
        //    - required_chat_features_version omitted (0)
        val deferSelection =
            EtiquetteSendSelection.Deferred(
                EtiquettePayload(
                    mode = EtiquetteMode.DEFER,
                    bucket = EtiquetteBucket.CUSTOM,
                    deliverAlertAtMs = targetMs,
                    targetTz = "America/New_York",
                )
            )
        assertFalse(deferSelection.isSilent)
        val deferMsgId = UUID.randomUUID()
        val routedDefer =
            aliceCore.queue(
                id = deferMsgId,
                peer = bob,
                text = "Read whenever morning starts",
                createdAt = nowMs,
                now = nowMs,
                features = deferSelection.applyToFeatures(ChatFeatures.EMPTY),
                silent = deferSelection.isSilent,
            )
        assertFalse(routedDefer.silent)
        assertEquals(expectedWakeBucket, routedDefer.wakeBucketAtMs)
        val deferWire = routedDefer.sendJSON()
        assertFalse(deferWire.has("silent"))
        assertFalse(deferWire.optBoolean("silent", false))
        assertEquals(
            Instant.ofEpochMilli(expectedWakeBucket).toString(),
            deferWire.getString("wake_bucket_at"),
        )
        assertFalse(deferWire.has("required_chat_features_version"))

        // Named bucket DEFER with null deliverAlertAtMs also resolves wake_bucket_at!
        val namedBucketRouted =
            aliceCore.queue(
                id = UUID.randomUUID(),
                peer = bob,
                text = "Lunch catch-up",
                createdAt = nowMs,
                now = nowMs,
                features =
                    ChatFeatures(
                        etiquette =
                            EtiquettePayload(
                                mode = EtiquetteMode.DEFER,
                                bucket = EtiquetteBucket.LUNCH,
                                deliverAlertAtMs = null,
                                targetTz = "America/New_York",
                            )
                    ),
                silent = false,
            )
        assertNotNull(namedBucketRouted.wakeBucketAtMs)
        assertTrue(namedBucketRouted.sendJSON().has("wake_bucket_at"))
        assertFalse(namedBucketRouted.sendJSON().has("silent"))

        // 2. Outgoing SILENT_NOW via real MessagingCore.queue:
        //    - silent == true, wake_bucket_at omitted, required_chat_features_version omitted
        val silentSelection = EtiquetteSendSelection.SilentNow
        assertTrue(silentSelection.isSilent)
        val routedSilent =
            aliceCore.queue(
                id = UUID.randomUUID(),
                peer = bob,
                text = "No buzz needed",
                createdAt = nowMs + 1_000L,
                now = nowMs + 1_000L,
                features = silentSelection.applyToFeatures(ChatFeatures.EMPTY),
                silent = silentSelection.isSilent,
            )
        assertTrue(routedSilent.silent)
        assertNull(routedSilent.wakeBucketAtMs)
        val silentWire = routedSilent.sendJSON()
        assertTrue(silentWire.getBoolean("silent"))
        assertFalse(silentWire.has("wake_bucket_at"))
        assertFalse(silentWire.has("required_chat_features_version"))

        // 3. Non-timeline reaction via real MessagingCore.queue DOES emit
        //    required_chat_features_version == 1 and silent == true (kills M07!).
        aliceCore.journal.applyStatus(deferMsgId, "accepted")
        val reactionFeature =
            MessageReaction(message = deferMsgId, sender = alice, sequence = 1, emoji = null)
        val routedReaction =
            aliceCore.queue(
                id = UUID.randomUUID(),
                peer = bob,
                text = ChatFeatures.EVENT_BODY,
                createdAt = nowMs + 2_000L,
                now = nowMs + 2_000L,
                features = ChatFeatures(reaction = reactionFeature),
            )
        val reactionWire = routedReaction.sendJSON()
        assertEquals(1, reactionWire.getInt("required_chat_features_version"))
        assertTrue(reactionWire.getBoolean("silent"))

        // 4. [P1-1] Guest sender account calling MessagingCore.queue(..., isGuestAccount = true)
        //    must NEVER attach outbound routine_hint to decrypted inner payload!
        val (guestPair, hostPair) = establishDirectSignalPair(nowMs)
        val (guestVault, guestCore) = guestPair
        val (hostVault, hostCore) = hostPair
        LocalRoutineStore.saveSchedule(
            guestVault,
            LocalRoutineSchedule(
                tz = "UTC",
                blocks = listOf(LocalRoutineStore.defaultDowntimeBlock()),
                shareRoutineHint = true,
            ),
            nowMs = nowMs,
        )
        hostVault.transaction {
            MessageRequests.markAcceptedInTransaction(hostVault, guestVault.account)
        }
        val guestRouted =
            guestCore.queue(
                id = UUID.randomUUID(),
                peer = hostVault.account,
                text = "Hello from guest",
                createdAt = nowMs + 3_000L,
                now = nowMs + 3_000L,
                isGuestAccount = true,
            )
        val guestServerJson =
            JSONObject(guestRouted.sendJSON().toString())
                .put("sender_id", guestVault.account.toString())
                .put("sender_device_id", guestCore.device.id.toString())
        hostCore.receiveIncoming(guestServerJson, hostVault.account, nowMs + 3_000L)
        assertNull(LocalRoutineStore.peerRoutineHint(hostVault, guestVault.account))

        // 5. [P0-3] Non-sealed incoming message with unknown future etiquette + outer silent=true
        //    must parse silent on RoutedMessage.received and fail closed to SILENT on Bob!
        bobVault.transaction {
            MessageRequests.markAcceptedInTransaction(bobVault, alice)
            ChatListPrefsStore.putDirectInTransaction(
                bobVault,
                alice,
                ChatListPrefs(archived = true),
            )
        }
        // First deliver deferMsgId so Bob's Signal ratchet is initialized cleanly
        val firstIncomingJson =
            JSONObject(deferWire.toString())
                .put("sender_id", alice.toString())
                .put("sender_device_id", aliceCore.device.id.toString())
        val firstOutcome = bobCore.receiveIncoming(firstIncomingJson, bob, nowMs)
        assertNotNull(firstOutcome.chat)
        assertTrue(
            bobVault.transaction {
                EtiquetteHoldStore.isMessageHeldInTransaction(bobVault, alice, false, deferMsgId)
            }
        )
        // Clear that hold so we isolate the unknown future etiquette check
        EtiquetteHoldStore.cancelConversation(bobVault, alice, isGroup = false)

        // Encrypt a custom payload carrying unknown v2 etiquette JSON with outer silent = true
        val futureMsgId = UUID.randomUUID()
        val futureCreatedAt = nowMs + 5_000L
        val futureInner =
            JSONObject()
                .put("version", 1)
                .put("id", futureMsgId.toString())
                .put("sender", alice.toString())
                .put("recipient", bob.toString())
                .put("createdAt", futureCreatedAt)
                .put("text", "Future v2 quiet mode at 3 AM")
                .put(
                    EtiquettePayload.FIELD_NAME,
                    JSONObject().put("version", 2).put("mode", "future_quiet_mode"),
                )
                .toString()
                .toByteArray(Charsets.UTF_8)
        val futureCipher = aliceVault.transaction {
            org.signal.libsignal.protocol
                .SessionCipher(
                    aliceCore.store,
                    org.signal.libsignal.protocol.SignalProtocolAddress(alice.toString(), 1),
                    org.signal.libsignal.protocol.SignalProtocolAddress(bob.toString(), 1),
                )
                .encrypt(futureInner)
        }
        val rawNonSealedFuture =
            JSONObject()
                .put("id", futureMsgId.toString())
                .put("sender_id", alice.toString())
                .put("sender_device_id", aliceCore.device.id.toString())
                .put("recipient_device_id", bobCore.device.id.toString())
                .put("created_at", Instant.ofEpochMilli(futureCreatedAt).toString())
                .put("cipher_type", futureCipher.type)
                .put("ciphertext", Base64.getEncoder().encodeToString(futureCipher.serialize()))
                .put("silent", true)

        assertTrue(RoutedMessage.received(rawNonSealedFuture, bob).silent)
        val futureOutcome = bobCore.receiveIncoming(rawNonSealedFuture, bob, futureCreatedAt)
        assertNotNull(futureOutcome.chat)
        assertTrue(futureOutcome.chat!!.silent)
        // Archived thread stays archived because unknown quiet etiquette failed closed to SILENT!
        assertTrue(
            bobVault.transaction {
                ChatListPrefsStore.getDirectInTransaction(bobVault, alice).archived
            }
        )
    }

    @Test
    fun m09_historyBackupPortableAndFullExportMergeRoundTripStripHeldAndRoutineKinds() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val sourceVault = TestVaultStore(account)
        val journal = MessageJournal(sourceVault)
        val nowMs = 1_760_000_000_000L
        val releaseAt = nowMs + 7_200_000L

        sourceVault.transaction {
            MessageRequests.markAcceptedInTransaction(sourceVault, peer)
            LocalRoutineStore.receivePeerInTransaction(
                vault = sourceVault,
                peer = peer,
                raw =
                    PeerRoutineHint(
                            revision = 55L,
                            enabled = true,
                            tz = "Europe/London",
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
            LocalRoutineStore.saveScheduleInTransaction(
                sourceVault,
                LocalRoutineSchedule(
                    tz = "Europe/London",
                    blocks = listOf(LocalRoutineStore.defaultDowntimeBlock()),
                    shareRoutineHint = true,
                ),
                nowMs = nowMs,
            )
        }
        sourceVault.transaction {
            LocalRoutineStore.attachIfNeededInTransaction(
                sourceVault,
                JSONObject(),
                peer,
                "peer-dev-1",
                UUID.randomUUID(),
                "Europe/London",
                nowMs = nowMs,
            )
        }

        val incomingMsgId =
            receiveDirectMessage(
                vault = sourceVault,
                journal = journal,
                sender = peer,
                nowMs = nowMs,
                text = "Portable deferred message",
                etiquette =
                    EtiquettePayload(
                        mode = EtiquetteMode.DEFER,
                        bucket = EtiquetteBucket.CUSTOM,
                        deliverAlertAtMs = releaseAt,
                        targetTz = "UTC",
                    ),
            )

        val backupStore = HistoryBackupStore(sourceVault)
        val validIncomingBytes =
            requireNotNull(sourceVault.rawValue("incoming", incomingMsgId.toString()))

        // Direct HistoryBackupStore.portable(...) check (empirically kills M09!)
        assertNotNull(backupStore.portable("incoming", validIncomingBytes))
        for (strippedKind in
            listOf(
                EtiquetteHoldStore.KIND_HELD_ALERT,
                EtiquetteHoldStore.KIND_HELD_META,
                LocalRoutineStore.KIND_PEER,
                LocalRoutineStore.KIND_SENT,
            )) {
            assertTrue(DeferredThreadStateMachine.shouldStripVaultKindFromBackup(strippedKind))
            assertNull(
                "portable('$strippedKind') must return null",
                backupStore.portable(strippedKind, validIncomingBytes),
            )
        }
        assertEquals(
            listOf("incoming", "outgoing"),
            HistoryBackupStore.exportableKinds(
                listOf(
                    "incoming",
                    "outgoing",
                    EtiquetteHoldStore.KIND_HELD_ALERT,
                    EtiquetteHoldStore.KIND_HELD_META,
                    LocalRoutineStore.KIND_PEER,
                    LocalRoutineStore.KIND_SENT,
                )
            ),
        )

        // Full .vipihistory export() -> validate() -> merge() round-trip on JVM
        assertFalse(sourceVault.rawKeys(EtiquetteHoldStore.KIND_HELD_ALERT).isEmpty())
        assertFalse(sourceVault.rawKeys(EtiquetteHoldStore.KIND_HELD_META).isEmpty())
        assertFalse(sourceVault.rawKeys(LocalRoutineStore.KIND_PEER).isEmpty())
        assertFalse(sourceVault.rawKeys(LocalRoutineStore.KIND_SENT).isEmpty())

        val tempDir = Files.createTempDirectory("vipi-etq-backup-test").toFile()
        val archiveFile = java.io.File(tempDir, "etiquette-roundtrip.vipihistory")
        try {
            val summary = backupStore.export(archiveFile, "unit-test-backup-pass-123")
            assertEquals(1, summary.messages)

            val restoredVault = TestVaultStore(account)
            val restoredBackup = HistoryBackupStore(restoredVault)
            val inspection = restoredBackup.validate(archiveFile, "unit-test-backup-pass-123")
            val imported =
                restoredBackup.merge(archiveFile, "unit-test-backup-pass-123", inspection)
            assertEquals(1, imported.added)

            val restoredMessages = ConversationHistory(restoredVault).messages(peer)
            assertEquals(1, restoredMessages.size)
            assertEquals("Portable deferred message", restoredMessages.single().text)
            assertTrue(restoredVault.rawKeys(EtiquetteHoldStore.KIND_HELD_ALERT).isEmpty())
            assertTrue(restoredVault.rawKeys(EtiquetteHoldStore.KIND_HELD_META).isEmpty())
            assertTrue(restoredVault.rawKeys(LocalRoutineStore.KIND_PEER).isEmpty())
            assertTrue(restoredVault.rawKeys(LocalRoutineStore.KIND_SENT).isEmpty())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun m11_releaseDuePurgesHeldMessagesWithZeroAlertsOnRecoveryBlockedInactiveOrDepartedGroup() {
        val account = UUID.randomUUID()
        val recoveryPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val activePeer = UUID.randomUUID()
        val departedGroupId = UUID.randomUUID()
        val groupSender = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)
        val groupStore = GroupsStore(vault)
        val nowMs = 1_760_000_000_000L
        val releaseAt = nowMs + 3_600_000L

        vault.transaction {
            for (p in listOf(recoveryPeer, blockedPeer, activePeer)) {
                MessageRequests.markAcceptedInTransaction(vault, p)
                ChatListPrefsStore.putDirectInTransaction(vault, p, ChatListPrefs(archived = true))
            }
        }
        val deferred =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = releaseAt,
                targetTz = "UTC",
            )
        for (p in listOf(recoveryPeer, blockedPeer, activePeer)) {
            receiveDirectMessage(vault, journal, p, nowMs, "Held for $p", deferred)
        }

        // Also hold a message in a group that the user departs before releaseAt
        val groupSnap =
            GroupSnapshot(
                id = departedGroupId,
                title = "Departing Group",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(
                            account,
                            "Me",
                            "me",
                            GroupRole.MEMBER,
                            joinedEpoch = 1,
                            device = UUID.randomUUID(),
                            chatFeaturesVersion = 1,
                        ),
                        GroupMember(
                            groupSender,
                            "Owner",
                            "owner",
                            GroupRole.OWNER,
                            joinedEpoch = 1,
                            device = UUID.randomUUID(),
                            chatFeaturesVersion = 1,
                        ),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        groupStore.save(groupSnap)
        groupStore.saveActiveIDs(setOf(departedGroupId))
        val groupMsgId = UUID.randomUUID()
        vault.transaction {
            EtiquetteHoldStore.evaluateIncomingGroupInTransaction(
                vault = vault,
                groupId = departedGroupId,
                sender = groupSender,
                messageId = groupMsgId,
                createdAtMs = nowMs,
                nowMs = nowMs,
                etiquette = deferred,
            )
            groupStore.saveMessageInTransaction(
                GroupMessage(
                    id = groupMsgId,
                    group = departedGroupId,
                    epoch = 1,
                    membershipRevision = 1,
                    sender = groupSender,
                    text = "Before leaving",
                    createdAt = nowMs,
                    delivery = GroupDelivery.RECEIVED,
                    features = ChatFeatures(etiquette = deferred),
                    silent = false,
                )
            )
        }
        assertEquals(4, EtiquetteHoldStore.allPendingConversationMetas(vault).size)

        // Mutate state BEFORE releaseAt without calling cancel helpers directly so releaseDue's
        // own TOCTOU fail-closed guard is empirically tested (kills M11!):
        vault.transaction {
            vault.put("peer-recovery-needed", recoveryPeer.toString(), byteArrayOf(1))
            vault.put("blocked", blockedPeer.toString(), byteArrayOf(1))
        }
        groupStore.saveActiveIDs(emptySet())

        val batch = EtiquetteHoldStore.releaseDue(vault, nowMs = releaseAt + 1_000L)
        assertEquals(1, batch.alerts.size)
        assertEquals(activePeer, batch.alerts.single().conversationId)
        assertTrue(batch.alerts.single().shouldNotify)

        assertTrue("direct:$recoveryPeer" in batch.clearedConversationKeys)
        assertTrue("direct:$blockedPeer" in batch.clearedConversationKeys)
        assertTrue("group:$departedGroupId" in batch.clearedConversationKeys)
        assertEquals(0, history.threads().single { it.peer == recoveryPeer }.unread)
        assertEquals(0, history.threads().single { it.peer == blockedPeer }.unread)
        assertTrue(
            vault.transaction {
                ChatListPrefsStore.getDirectInTransaction(vault, recoveryPeer).archived &&
                    ChatListPrefsStore.getDirectInTransaction(vault, blockedPeer).archived
            }
        )
        assertTrue(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())
        assertTrue(vault.rawKeys(EtiquetteHoldStore.KIND_HELD_ALERT).isEmpty())

        // Also verify isAccountActive == false purges held messages with 0 alerts
        receiveDirectMessage(
            vault,
            journal,
            activePeer,
            nowMs + 2_000L,
            "Held before sign-out",
            deferred.copy(deliverAlertAtMs = releaseAt + 3_600_000L),
        )
        val inactiveBatch =
            EtiquetteHoldStore.releaseDue(
                vault,
                nowMs = releaseAt + 7_200_000L,
                isAccountActive = false,
            )
        assertTrue(inactiveBatch.alerts.isEmpty())
        assertTrue(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())
    }

    @Test
    fun m19_p02_p22_realGroupsV2BroadcastCodecHoldsBeforeDueAndNotifiesAtWakeTime() {
        val receiverAccount = UUID.randomUUID()
        val senderAccount = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val nowMs = 1_760_000_000_000L

        val receiverVault = TestVaultStore(receiverAccount)
        val senderVault = TestVaultStore(senderAccount)
        val receiverCore = MessagingCore(receiverVault)
        val senderCore = MessagingCore(senderVault)
        val receiverDevice = receiverCore.device.id
        val senderDevice = senderCore.device.id
        val receiverStore = GroupsStore(receiverVault)
        val receiverMembership = GroupsMembership(receiverVault)
        val receiverSenderKeys = GroupsV2SenderKeys(receiverVault, receiverCore.store, receiverCore)
        val senderSenderKeys = GroupsV2SenderKeys(senderVault, senderCore.store, senderCore)

        val snapshot =
            GroupSnapshot(
                id = groupId,
                title = "Language Crew",
                epoch = 1,
                state = "active",
                members =
                    listOf(
                        GroupMember(
                            receiverAccount,
                            "Me",
                            "me",
                            GroupRole.OWNER,
                            joinedEpoch = 1,
                            device = receiverDevice,
                            chatFeaturesVersion = 1,
                        ),
                        GroupMember(
                            senderAccount,
                            "Kenji",
                            "kenji",
                            GroupRole.MEMBER,
                            joinedEpoch = 1,
                            device = senderDevice,
                            chatFeaturesVersion = 1,
                        ),
                    ),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        receiverStore.save(snapshot)
        receiverStore.saveActiveIDs(setOf(groupId))
        val approvedRoster =
            GroupApprovedRoster(
                group = groupId,
                revision = 1,
                members =
                    listOf(
                        GroupApprovedPerson(receiverAccount, GroupRole.OWNER),
                        GroupApprovedPerson(senderAccount, GroupRole.MEMBER),
                    ),
            )
        receiverVault.transaction {
            val rosterBytes = GroupsStore.bytes(approvedRoster.json())
            receiverVault.put("group-approved", groupId.toString(), rosterBytes)
            receiverVault.put("group-approved-history", "$groupId/1", rosterBytes)
        }

        // Distribute real Signal SenderKey from sender -> receiver
        val skdm = senderSenderKeys.ensureLocalSenderKey(groupId, nowMs = nowMs)
        receiverVault.transaction {
            receiverSenderKeys.backend.processSenderKeyDistributionInTransaction(
                groupId,
                senderAccount,
                skdm.skdmBytes,
            )
        }
        val authState =
            GroupsV2BroadcastCodec.loadSyncAuthState(receiverStore, receiverMembership, groupId)

        fun encryptAndBuildBroadcastItem(
            seq: Long,
            createdAtMs: Long,
            text: String,
            etiquetteJson: String?,
            outerSilent: Boolean,
        ): BroadcastItem {
            val msgId = UUID.randomUUID()
            val wirePayload =
                GroupV2BroadcastPayload(
                    messageId = msgId.toString(),
                    groupId = groupId.toString(),
                    senderId = senderAccount.toString(),
                    senderDeviceId = senderDevice.toString(),
                    epoch = 1,
                    membershipRevision = 1,
                    createdAtMs = createdAtMs,
                    text = text,
                    etiquetteJson = etiquetteJson,
                )
            val ciphertext =
                senderSenderKeys.encryptOrLoadPendingBroadcast(
                    groupId = groupId,
                    messageId = msgId,
                    expectedEpoch = 1,
                    kind = "message",
                    plaintextProvider = { wirePayload.encode() },
                    nowMs = createdAtMs,
                )
            return BroadcastItem(
                seq = seq,
                messageId = msgId,
                senderId = senderAccount,
                senderDeviceId = senderDevice,
                epoch = 1,
                kind = "message",
                cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                ciphertextB64 = Base64.getEncoder().encodeToString(ciphertext),
                attachmentIds = emptyList(),
                silent = outerSilent,
                createdAtMs = createdAtMs,
                expiresAt = Instant.ofEpochMilli(createdAtMs + 86_400_000L).toString(),
            )
        }

        // Case 1 (M19): Future DEFER broadcast (nowMs < deliverAlertAtMs) -> HELD!
        receiverStore.preferences(groupId) { it.copy(archived = true) }
        val futureReleaseAt = nowMs + 5_400_000L
        val futureEtiquette =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = futureReleaseAt,
                targetTz = "UTC",
            )
        val heldItem =
            encryptAndBuildBroadcastItem(
                seq = 1L,
                createdAtMs = nowMs,
                text = "Morning standup notes",
                etiquetteJson = futureEtiquette.toCanonicalJson(),
                outerSilent = false,
            )
        val heldOutcome =
            GroupsV2BroadcastCodec.processIncomingBroadcast(
                account = receiverAccount,
                store = receiverStore,
                membership = receiverMembership,
                senderKeys = receiverSenderKeys,
                group = snapshot,
                item = heldItem,
                authState = authState,
                nowMs = nowMs,
            )
        assertTrue(heldOutcome is AtomicBroadcastOutcome.CommittedMessage)
        val heldMsg = (heldOutcome as AtomicBroadcastOutcome.CommittedMessage).message
        assertFalse(heldMsg.silent)
        assertEquals(0, receiverStore.inboxSummary(groupId).second)
        assertTrue(receiverStore.preferences(groupId).archived)
        assertNull(
            GroupNotificationSupport.latestAlertableUnread(
                receiverStore,
                snapshot,
                receiverAccount,
                "me",
                emptySet(),
            )
        )
        // Release at futureReleaseAt -> unarchives & notifies
        val releaseBatch = EtiquetteHoldStore.releaseDue(receiverVault, nowMs = futureReleaseAt)
        assertEquals(1, releaseBatch.alerts.size)
        assertFalse(receiverStore.preferences(groupId).archived)
        assertEquals(1, receiverStore.inboxSummary(groupId).second)
        assertNotNull(
            GroupNotificationSupport.latestAlertableUnread(
                receiverStore,
                snapshot,
                receiverAccount,
                "me",
                emptySet(),
            )
        )

        // Mark read and re-archive to test Case 2 (P0-2 + M19):
        // Wake-time arrival (nowMs >= deliverAlertAtMs) EVEN when item.silent == true!
        receiverStore.markAllCurrentRead(groupId, receiverAccount)
        receiverStore.preferences(groupId) { it.copy(archived = true) }
        val wakeCreatedAt = futureReleaseAt + 60_000L
        val wakeDeliverAt = wakeCreatedAt + 1_800_000L
        val wakeNowMs = wakeDeliverAt + 5_000L
        val wakeEtiquette =
            EtiquettePayload(
                mode = EtiquetteMode.DEFER,
                bucket = EtiquetteBucket.CUSTOM,
                deliverAlertAtMs = wakeDeliverAt,
                targetTz = "UTC",
            )
        val wakeItem =
            encryptAndBuildBroadcastItem(
                seq = 2L,
                createdAtMs = wakeCreatedAt,
                text = "Delivered via wake-v1 push!",
                etiquetteJson = wakeEtiquette.toCanonicalJson(),
                outerSilent = true,
            )
        val wakeOutcome =
            GroupsV2BroadcastCodec.processIncomingBroadcast(
                account = receiverAccount,
                store = receiverStore,
                membership = receiverMembership,
                senderKeys = receiverSenderKeys,
                group = snapshot,
                item = wakeItem,
                authState = authState,
                nowMs = wakeNowMs,
            )
        assertTrue(wakeOutcome is AtomicBroadcastOutcome.CommittedMessage)
        val wakeMsg = (wakeOutcome as AtomicBroadcastOutcome.CommittedMessage).message
        // Must NOT be permanently silenced by outerSilent = true!
        assertFalse(wakeMsg.silent)
        assertFalse(receiverStore.preferences(groupId).archived)
        assertEquals(1, receiverStore.inboxSummary(groupId).second)
        val wakeAlert =
            GroupNotificationSupport.latestAlertableUnread(
                receiverStore,
                snapshot,
                receiverAccount,
                "me",
                emptySet(),
            )
        assertNotNull(wakeAlert)
        assertEquals(wakeMsg.id, wakeAlert!!.message.id)

        // Case 3 (P2-2): Blank whitespace broadcast with etiquette MUST be rejected!
        val blankItem =
            encryptAndBuildBroadcastItem(
                seq = 3L,
                createdAtMs = wakeNowMs,
                text = "   \t\n  ",
                etiquetteJson = EtiquettePayload(mode = EtiquetteMode.SILENT).toCanonicalJson(),
                outerSilent = true,
            )
        val blankOutcome =
            GroupsV2BroadcastCodec.processIncomingBroadcast(
                account = receiverAccount,
                store = receiverStore,
                membership = receiverMembership,
                senderKeys = receiverSenderKeys,
                group = snapshot,
                item = blankItem,
                authState = authState,
                nowMs = wakeNowMs,
            )
        assertEquals(AtomicBroadcastOutcome.Ignored, blankOutcome)
        assertNull(receiverStore.message(groupId, blankItem.messageId))
    }

    @Test
    fun p01_p12_p15_p21_serverQuietWindowMutedAndGuestHoldsDeviceRecoveryAndSingleMessageDelete() {
        val account = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val nowMs = 1_760_000_000_000L

        // [P0-1] Enabling server quiet window on a fresh default schedule seeds 23:00-07:00
        // downtime and emits canonical {"enabled": true, "blocks_utc": [{"start_utc_min": ...,
        // "end_utc_min": ...}]}!
        val (savedQuietConfig, quietWindow) =
            LocalRoutineStore.setServerQuietWindowEnabled(
                vault = vault,
                enabled = true,
                nowMs = nowMs,
                currentZoneId = "America/New_York",
            )
        assertTrue(savedQuietConfig.schedule.serverQuietWindowEnabled)
        assertTrue(quietWindow.enabled)
        assertFalse(quietWindow.blocksUtc.isEmpty())
        val wireJson = LocalRoutineStore.buildServerQuietWindowPayload(quietWindow)
        assertTrue(wireJson.getBoolean("enabled"))
        assertFalse(wireJson.has("granularity_minutes"))
        val blocksUtc = wireJson.getJSONArray("blocks_utc")
        assertEquals(1, blocksUtc.length())
        assertTrue(blocksUtc.getJSONObject(0).has("start_utc_min"))
        assertTrue(blocksUtc.getJSONObject(0).has("end_utc_min"))

        // Timezone travel updates schedule.tz and recomputes UTC quiet blocks!
        val travel =
            LocalRoutineStore.applyTimezoneTravel(
                vault = vault,
                newTz = "Asia/Tokyo",
                nowMs = nowMs + 60_000L,
            )
        assertTrue(travel.tzChanged)
        assertEquals("Asia/Tokyo", travel.updatedSchedule.tz)
        assertTrue(travel.serverQuietWindow.enabled)
        assertFalse(travel.serverQuietWindow.blocksUtc.isEmpty())

        // Disable routine blocks so we isolate sender etiquette holds for P1-2
        LocalRoutineStore.saveSchedule(
            vault,
            LocalRoutineSchedule(
                tz = "UTC",
                blocks = emptyList(),
                shareRoutineHint = false,
                serverQuietWindowEnabled = false,
            ),
            nowMs = nowMs + 120_000L,
        )

        // [P1-2] Muted chat + DEFER holds in EtiquetteHoldStore (hidden unread, meta.muted = true);
        // unmuting before releaseAtMs flips meta.muted = false and notifies on release!
        val mutedPeer = UUID.randomUUID()
        val requestPeer = UUID.randomUUID()
        val journal = MessageJournal(vault)
        val history = ConversationHistory(vault)
        val releaseAt = nowMs + 7_200_000L
        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, mutedPeer)
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                mutedPeer,
                ChatListPrefs(muted = true, archived = true),
            )
        }
        receiveDirectMessage(
            vault = vault,
            journal = journal,
            sender = mutedPeer,
            nowMs = nowMs,
            text = "Deferred while muted",
            etiquette =
                EtiquettePayload(
                    mode = EtiquetteMode.DEFER,
                    bucket = EtiquetteBucket.CUSTOM,
                    deliverAlertAtMs = releaseAt,
                    targetTz = "UTC",
                ),
        )
        assertEquals(0, history.threads().single { it.peer == mutedPeer }.unread)
        val mutedMeta = vault.transaction {
            EtiquetteHoldStore.conversationMetaInTransaction(vault, mutedPeer, isGroup = false)
        }
        assertNotNull(mutedMeta)
        assertTrue(mutedMeta!!.muted)

        // Unmute before releaseAt -> meta.muted becomes false so OS alarm can re-arm!
        val unmutedMeta = vault.transaction {
            ChatListPrefsStore.putDirectInTransaction(
                vault,
                mutedPeer,
                ChatListPrefs(muted = false, archived = true),
            )
            EtiquetteHoldStore.setConversationMutedInTransaction(
                vault,
                mutedPeer,
                isGroup = false,
                muted = false,
            )
        }
        assertNotNull(unmutedMeta)
        assertFalse(unmutedMeta!!.muted)

        // Untrusted Message Request (GATE) with DEFER holds until releaseAt; SILENT request sets
        // StoredChat.silent == true!
        val reqDeferId =
            receiveDirectMessage(
                vault = vault,
                journal = journal,
                sender = requestPeer,
                nowMs = nowMs,
                text = "Deferred message request",
                etiquette =
                    EtiquettePayload(
                        mode = EtiquetteMode.DEFER,
                        bucket = EtiquetteBucket.CUSTOM,
                        deliverAlertAtMs = releaseAt,
                        targetTz = "UTC",
                    ),
            )
        assertTrue(
            vault.transaction {
                val meta =
                    EtiquetteHoldStore.conversationMetaInTransaction(
                        vault,
                        requestPeer,
                        isGroup = false,
                    )
                meta != null &&
                    EtiquetteHoldStore.isMessageHeldInTransaction(
                        vault,
                        requestPeer,
                        false,
                        reqDeferId,
                    )
            }
        )
        assertEquals(0, history.threads().single { it.peer == requestPeer }.unread)

        val silentReqPeer = UUID.randomUUID()
        val silentReqId =
            receiveDirectMessage(
                vault = vault,
                journal = journal,
                sender = silentReqPeer,
                nowMs = nowMs,
                text = "Quiet message request",
                etiquette = EtiquettePayload(mode = EtiquetteMode.SILENT),
                transportSilent = true,
            )
        val storedSilentReq = vault.transaction {
            StoredChat.parse(requireNotNull(vault.get("incoming", silentReqId.toString())))
        }
        assertEquals(
            EtiquetteDecisionAction.GATE,
            vault
                .transaction {
                    EtiquetteHoldStore.evaluateIncomingDirectInTransaction(
                        vault = vault,
                        sender = silentReqPeer,
                        messageId = UUID.randomUUID(),
                        createdAtMs = nowMs,
                        nowMs = nowMs,
                        etiquette = EtiquettePayload(mode = EtiquetteMode.SILENT),
                        transportSilent = true,
                    )
                }
                .decision
                .action,
        )
        assertTrue(storedSilentReq.silent)

        // [P2-1] Single-message delete & TTL expiry sweep clear held records via
        // onMessageDeletedOrExpiredInTransaction!
        assertNull(journal.deleteMessage(requestPeer, reqDeferId))
        assertNull(
            vault.transaction {
                EtiquetteHoldStore.conversationMetaInTransaction(
                    vault,
                    requestPeer,
                    isGroup = false,
                )
            }
        )

        // TTL expiry sweep via journal.pending(nowPastTtl) sweeps expired held alerts!
        assertTrue(journal.pending(nowMs + MessageJournal.TTL + 1_000L).isEmpty())
        assertTrue(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())

        // [P1-5] DeviceRecovery.commit preserves "routine-local" (shareRoutineHint == false
        // opt-out!) while wiping KIND_HELD_ALERT, KIND_HELD_META, and KIND_SENT!
        val coreBeforeTakeover = MessagingCore(vault)
        receiveDirectMessage(
            vault = vault,
            journal = journal,
            sender = mutedPeer,
            nowMs = nowMs + 1_000L,
            text = "Held before takeover",
            etiquette =
                EtiquettePayload(
                    mode = EtiquetteMode.DEFER,
                    bucket = EtiquetteBucket.CUSTOM,
                    deliverAlertAtMs = releaseAt + 3_600_000L,
                    targetTz = "UTC",
                ),
        )
        vault.transaction {
            vault.put(LocalRoutineStore.KIND_SENT, "outgoing:${UUID.randomUUID()}", byteArrayOf(1))
        }
        assertFalse(LocalRoutineStore.isShareRoutineHintEnabled(vault))
        assertFalse(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())

        val candidate = DeviceRecovery.candidate(vault, coreBeforeTakeover.device)
        DeviceRecovery.commit(vault, coreBeforeTakeover.device, candidate)

        // Privacy opt-out (shareRoutineHint == false) MUST survive own-device takeover!
        assertFalse(LocalRoutineStore.isShareRoutineHintEnabled(vault))
        assertTrue(EtiquetteHoldStore.allPendingConversationMetas(vault).isEmpty())
        assertTrue(vault.rawKeys(EtiquetteHoldStore.KIND_HELD_ALERT).isEmpty())
        assertTrue(vault.rawKeys(EtiquetteHoldStore.KIND_HELD_META).isEmpty())
        assertTrue(vault.rawKeys(LocalRoutineStore.KIND_SENT).isEmpty())
    }

    @Test
    fun wireContractKeepsRequiredFeaturesZeroAndSupportsWakeV1AndFiveRowSheet() {
        val nowMs = 1_760_000_000_000L
        val targetMs = nowMs + 3_600_000L
        val wakeBucket = PushWakeScheduleMath.quantizeTo30MinUtcBucket(targetMs, nowMs)

        // Unified contract: DEFER emits silent=false (omitted on direct wire) + wake_bucket_at,
        // keeps required_chat_features_version omitted (0).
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
                silent = false,
                wakeBucketAtMs = wakeBucket,
            )
        val wire = routed.sendJSON()
        assertFalse(wire.optBoolean("silent", false))
        assertTrue(wire.has("wake_bucket_at"))
        assertFalse(wire.has("required_chat_features_version"))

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
                silent = false,
                createdAtMs = nowMs,
                wakeBucketAtMs = wakeBucket,
            )
        assertFalse(broadcastReq.toJson().getBoolean("silent"))
        assertTrue(broadcastReq.toJson().has("wake_bucket_at"))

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

        val rows = EtiquetteSlotResolver.buildComposerSheetRows(nowMs, "America/New_York")
        assertEquals(5, rows.size)
        assertEquals(EtiquetteSheetRowKind.SILENT_NOW, rows[0].kind)
        assertEquals(EtiquetteSheetRowKind.NEXT_OPEN, rows[1].kind)
        assertEquals(EtiquetteSheetRowKind.PICK_A_TIME, rows[4].kind)
        assertEquals(EtiquetteSendSelection.SilentNow, etiquetteRowToSelection(rows[0]))
        val nextOpenSelection = etiquetteRowToSelection(rows[1]) as? EtiquetteSendSelection.Deferred
        assertNotNull(nextOpenSelection)
        assertFalse(nextOpenSelection!!.isSilent)
        assertEquals(EtiquetteBucket.NEXT_OPEN, nextOpenSelection.payload.bucket)
        assertNull(etiquetteRowToSelection(rows[4]))
        assertFalse(
            EtiquetteMutationGuard.isSenderPostSendEditAllowed(
                etiquette,
                EtiquettePayload(mode = EtiquetteMode.STANDARD),
            )
        )
    }
}
