package co.fallsoft.vipi

import co.fallsoft.vipi.chat.CallMeAction
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStateMachine
import co.fallsoft.vipi.chat.CallMeStatus
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PaymentProfileScope
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PaymentRequestPayload
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.TabSettlementState
import co.fallsoft.vipi.chat.TabSplitCollabCodec
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Wave6B1AppTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        fun rawKeys(kind: String): List<String> =
            records.keys.filter { it.first == kind }.map { it.second }.sorted()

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
            check(inTx) { "Vault requires an atomic transaction" }
        }

        override fun get(kind: String, id: String): ByteArray? {
            checkTx()
            return records[kind to id]?.copyOf()
        }

        override fun put(kind: String, id: String, value: ByteArray) {
            checkTx()
            require(kind.matches(Regex("[a-z-]{1,48}")) && id.length in 1..512 && '\u0000' !in id)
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
            require(limit in 1..100)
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

    @Test
    fun vipiCollabStorePersistsMergesEnforcesTrustGateAndAtomicallyPurges() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val directRef = ConversationRef.Direct(peer)
        val groupId = UUID.randomUUID()
        val groupRef = ConversationRef.Group(groupId)
        val objId = UUID.randomUUID().toString()
        val h1 = CollabHlc(1_765_670_400_000L, 0, CollabHlc.actor8FromId(peer.toString()))

        val incomingDirect =
            CollabWireObject(
                    id = objId,
                    kind = CollabKind.TRIP,
                    op = CollabOp.CREATE,
                    hlc = h1,
                    title = "Lisbon Trip",
                )
                .withComputedDigest()

        // Untrusted Message Request MUST fail closed and persist nothing
        val rejected = vault.transaction {
            VipiCollabStore.receiveInTransaction(vault, directRef, peer, incomingDirect)
        }
        assertNull(rejected)
        assertTrue(vault.rawKeys(VipiCollabStore.KIND_OBJECT).isEmpty())

        // Accept Message Request -> receive succeeds and persists under <scope_conv>/<obj_id>
        MessageRequests.accept(vault, peer)
        val saved = vault.transaction {
            VipiCollabStore.receiveInTransaction(vault, directRef, peer, incomingDirect)
        }
        assertNotNull(saved)
        assertEquals(
            listOf("${directRef.storageKey}/$objId"),
            vault.rawKeys(VipiCollabStore.KIND_OBJECT),
        )
        assertEquals("Lisbon Trip", VipiCollabStore.get(vault, directRef, objId)?.title)

        // Incoming PATCH with forged actor_state targeting vault.account must be sanitized away
        val h2 = CollabHlc(1_765_670_405_000L, 1, CollabHlc.actor8FromId(peer.toString()))
        val forgedPatch =
            CollabWireObject(
                id = objId,
                kind = CollabKind.TRIP,
                op = CollabOp.PATCH,
                hlc = h2,
                title = "Lisbon Trip",
                actorState =
                    mapOf(
                        peer.toString() to
                            mapOf("rsvp" to CollabLwwRegister(CollabJsonValue.Str("in"), h2)),
                        vault.account.toString() to
                            mapOf("rsvp" to CollabLwwRegister(CollabJsonValue.Str("forged"), h2)),
                    ),
            )
        val mergedDirect =
            vault.transaction {
                VipiCollabStore.receiveInTransaction(vault, directRef, peer, forgedPatch)
            }!!
        assertEquals(
            "in",
            mergedDirect.actorState[peer.toString()]?.get("rsvp")?.value?.asStringOrNull(),
        )
        assertNull(mergedDirect.actorState[vault.account.toString()])

        // Group collab object + atomic purge on direct delete vs group purge
        val groupSplitId = UUID.randomUUID().toString()
        val groupSplit =
            TabSplitCollabCodec.createSplitObject(
                splitId = groupSplitId,
                title = "Tapas Night",
                currency = "EUR",
                totalMinor = 6000L,
                creditorId = vault.account.toString(),
                sharesMinor = mapOf(vault.account.toString() to 3000L, peer.toString() to 3000L),
                groupId = groupId.toString(),
                nowMs = 20_000L,
            )
        VipiCollabStore.applyLocal(vault, groupRef, groupSplit)
        assertEquals(1, VipiCollabStore.listForConversation(vault, groupRef).size)

        // Deleting 1:1 conversation purges direct collab object while preserving group object
        MessageRequests.deleteConversation(vault, peer)
        assertNull(VipiCollabStore.get(vault, directRef, objId))
        assertEquals(1, VipiCollabStore.listForConversation(vault, groupRef).size)

        // Purging group derived indexes removes group collab object cleanly
        vault.transaction { GroupsStore.purgeGroupDerivedIndexesInTransaction(vault, groupId) }
        assertTrue(vault.rawKeys(VipiCollabStore.KIND_OBJECT).isEmpty())
    }

    @Test
    fun callMeStoreEnforcesUntrustedBlockingAutoClearsOnResolveCancelExpiryAndWipesAtomically() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val now = 1_765_670_400_000L

        val ping =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.FREE_FOR_30M,
                urgency = CallMeUrgency.SOON,
                topic = "Quick catchup",
                nowMs = now,
            )

        // Strictly blocked on unaccepted Message Request (!isTrusted)
        val untrustedResult = vault.transaction {
            CallMeStore.receiveInTransaction(vault, peer, ping, now)
        }
        assertNull(untrustedResult)
        assertNull(CallMeStore.activeForPeer(vault, peer, now))
        assertTrue(vault.rawKeys(CallMeStore.KIND_ACTIVE).isEmpty())

        // Accept Message Request -> receive persists active record
        MessageRequests.accept(vault, peer)
        val active = vault.transaction {
            CallMeStore.receiveInTransaction(vault, peer, ping, now + 1_000L)
        }
        assertNotNull(active)
        assertEquals(CallMeStatus.ACTIVE, active!!.status)
        assertEquals(1, CallMeStore.allActive(vault, now + 2_000L).size)

        // Auto-clears on resolveOnCallConnected(vault, peerKey) (Phase 6C hook)
        val resolved = CallMeStore.resolveOnCallConnected(vault, peer.toString(), now + 5_000L)
        assertNotNull(resolved)
        assertEquals(CallMeStatus.RESOLVED, resolved!!.status)
        assertNull(CallMeStore.activeForPeer(vault, peer, now + 5_000L))
        assertTrue(vault.rawKeys(CallMeStore.KIND_ACTIVE).isEmpty())

        // Re-receive a new ping -> clears on sender cancel
        val ping2 =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.WHEN_FREE,
                urgency = CallMeUrgency.CASUAL,
                topic = "Dinner plans",
                nowMs = now + 10_000L,
            )
        vault.transaction { CallMeStore.receiveInTransaction(vault, peer, ping2, now + 10_000L) }
        assertNotNull(CallMeStore.activeForPeer(vault, peer, now + 11_000L))
        val cancel = CallMePayload.createFollowUp(ping2, CallMeAction.CANCEL)
        vault.transaction { CallMeStore.receiveInTransaction(vault, peer, cancel, now + 12_000L) }
        assertNull(CallMeStore.activeForPeer(vault, peer, now + 12_000L))

        // Auto-clears on expiry (now >= expires_at_ms)
        val ping3 =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.FREE_FOR_30M,
                urgency = CallMeUrgency.URGENT,
                topic = "Airport pickup",
                nowMs = now + 20_000L,
            )
        vault.transaction { CallMeStore.receiveInTransaction(vault, peer, ping3, now + 20_000L) }
        assertNotNull(CallMeStore.activeForPeer(vault, peer, now + 25_000L))
        assertNull(CallMeStore.activeForPeer(vault, peer, ping3.expiresAtMs + 1L))
        assertTrue(vault.rawKeys(CallMeStore.KIND_ACTIVE).isEmpty())

        // Outgoing urgent ping sets 30-min cooldown and wipes atomically on conversation delete
        val outUrgent =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.IN_20_MIN,
                urgency = CallMeUrgency.URGENT,
                topic = "Urgent check-in",
                nowMs = now + 30_000L,
            )
        CallMeStore.recordOutgoing(vault, peer, outUrgent, now + 30_000L)
        assertFalse(CallMeStore.canSendUrgent(vault, peer, now + 35_000L))
        assertTrue(
            CallMeStore.canSendUrgent(vault, peer, now + 30_000L + CallMePayload.URGENT_COOLDOWN_MS)
        )
        assertNotNull(CallMeStore.activeForPeer(vault, peer, now + 35_000L))
        assertFalse(
            CallMeStateMachine.isInboxBadgeVisible(
                CallMeStore.activeForPeer(vault, peer, now + 35_000L),
                now + 35_000L,
            )
        )

        MessageRequests.deleteConversation(vault, peer)
        assertTrue(vault.rawKeys(CallMeStore.KIND_ACTIVE).isEmpty())
        assertTrue(vault.rawKeys(CallMeStore.KIND_META).isEmpty())
    }

    @Test
    fun peerPaymentProfileStoreEnforcesScopesTombstonesIdentityLockAndSplitSettlementFlow() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val directRef = ConversationRef.Direct(peer)
        val groupRef = ConversationRef.Group(groupId)
        val device = "dev-ios-1"

        // Default scope is OFF
        assertEquals(PaymentProfileScope.OFF, PeerPaymentProfileStore.readOwnConfig(vault).scope)
        assertTrue(PeerPaymentProfileStore.railsForOutboundSplit(vault).isEmpty())

        // Save rails with ON_SPLIT_ONLY: available on splits, NEVER piggybacked passively
        MessageRequests.accept(vault, peer)
        PeerPaymentProfileStore.saveOwnConfig(
            vault = vault,
            scope = PaymentProfileScope.ON_SPLIT_ONLY,
            defaultCurrency = "USD",
            rails =
                listOf(
                    PaymentRail(PaymentRailKind.VENMO, "maya-chen", "USD", 1),
                    PaymentRail(PaymentRailKind.ZELLE, "maya@example.com", "USD", 2),
                ),
            nowMs = 10_000L,
        )
        assertEquals(2, PeerPaymentProfileStore.railsForOutboundSplit(vault).size)
        val passiveBlocked = JSONObject().put("text", "hi")
        vault.transaction {
            PeerPaymentProfileStore.attachIfNeededInTransaction(
                vault,
                passiveBlocked,
                directRef,
                peer,
                device,
                UUID.randomUUID(),
                nowMs = 11_000L,
            )
        }
        assertFalse(passiveBlocked.has(PeerPaymentProfile.FIELD_NAME))

        // Switch to TRUSTED_CONTACTS -> passively piggybacks linkable rails only (excludes PII
        // Zelle)
        PeerPaymentProfileStore.saveOwnConfig(
            vault = vault,
            scope = PaymentProfileScope.TRUSTED_CONTACTS,
            defaultCurrency = "USD",
            rails =
                listOf(
                    PaymentRail(PaymentRailKind.VENMO, "maya-chen", "USD", 1),
                    PaymentRail(PaymentRailKind.ZELLE, "maya@example.com", "USD", 2),
                ),
            nowMs = 20_000L,
        )
        val msg1 = UUID.randomUUID()
        val p1 = JSONObject().put("text", "hello")
        vault.transaction {
            PeerPaymentProfileStore.attachIfNeededInTransaction(
                vault,
                p1,
                directRef,
                peer,
                device,
                msg1,
                nowMs = 21_000L,
            )
        }
        val wire1 = PeerPaymentProfileStore.parseJson(p1.opt(PeerPaymentProfile.FIELD_NAME))!!
        assertEquals(1, wire1.rails.size)
        assertEquals(PaymentRailKind.VENMO, wire1.rails.first().kind)

        // Confirm delivery -> subsequent message deduplicates
        vault.transaction {
            PeerPaymentProfileStore.recordOutgoingStatusInTransaction(vault, msg1, "delivered")
        }
        val p2 = JSONObject().put("text", "second")
        vault.transaction {
            PeerPaymentProfileStore.attachIfNeededInTransaction(
                vault,
                p2,
                directRef,
                peer,
                device,
                UUID.randomUUID(),
                nowMs = 22_000L,
            )
        }
        assertFalse(p2.has(PeerPaymentProfile.FIELD_NAME))

        // Clearing rails emits revision-bumped tombstone {"rails":[]} to delivered peer
        PeerPaymentProfileStore.clearOwnRails(vault, nowMs = 30_000L)
        val msgTomb = UUID.randomUUID()
        val pTomb = JSONObject().put("text", "cleared")
        vault.transaction {
            PeerPaymentProfileStore.attachIfNeededInTransaction(
                vault,
                pTomb,
                directRef,
                peer,
                device,
                msgTomb,
                nowMs = 31_000L,
            )
        }
        val wireTomb = PeerPaymentProfileStore.parseJson(pTomb.opt(PeerPaymentProfile.FIELD_NAME))!!
        assertTrue(wireTomb.isCleared)
        assertTrue(wireTomb.revision > wire1.revision)
        vault.transaction {
            PeerPaymentProfileStore.recordOutgoingStatusInTransaction(vault, msgTomb, "read")
        }
        assertTrue(vault.rawKeys(PeerPaymentProfileStore.KIND_SENT).isEmpty())

        // Identity-Change Safety Lock: unverified "identity-change" record hard-locks Pay & hides
        // peer profile
        vault.transaction {
            PeerPaymentProfileStore.receivePeerInTransaction(
                vault,
                peer,
                JSONObject(
                    PeerPaymentProfile(
                            revision = 100L,
                            defaultCurrency = "USD",
                            rails = listOf(PaymentRail(PaymentRailKind.VENMO, "alex-v", "USD", 1)),
                        )
                        .encodeJson()
                ),
                nowMs = 40_000L,
            )
        }
        assertFalse(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, peer))
        assertEquals(
            "alex-v",
            PeerPaymentProfileStore.peerProfile(vault, peer)?.rails?.first()?.handle,
        )

        vault.transaction { PeerPaymentProfileStore.markIdentityChangeInTransaction(vault, peer) }
        assertTrue(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, peer))
        assertNull(PeerPaymentProfileStore.peerProfile(vault, peer))

        vault.transaction { PeerPaymentProfileStore.clearIdentityChangeInTransaction(vault, peer) }
        assertFalse(PeerPaymentProfileStore.hasUnverifiedIdentityChange(vault, peer))
        assertEquals(
            "alex-v",
            PeerPaymentProfileStore.peerProfile(vault, peer)?.rails?.first()?.handle,
        )

        // End-to-end Group Tab Split + 1:1 DM Mark Sent + Creditor Confirm Paid mirroring
        vault.transaction {
            val approvedRoster =
                org.json
                    .JSONObject()
                    .put("group_id", groupId.toString())
                    .put("revision", 1)
                    .put(
                        "members",
                        org.json
                            .JSONArray()
                            .put(
                                org.json
                                    .JSONObject()
                                    .put("user_id", vault.account.toString())
                                    .put("role", "owner")
                            )
                            .put(
                                org.json
                                    .JSONObject()
                                    .put("user_id", peer.toString())
                                    .put("role", "member")
                            ),
                    )
            vault.put(
                "group-approved",
                groupId.toString(),
                approvedRoster.toString().toByteArray(Charsets.UTF_8),
            )
        }
        val splitId = UUID.randomUUID().toString()
        val split =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = "Ramen Dinner",
                currency = "USD",
                totalMinor = 6000L,
                creditorId = vault.account.toString(),
                sharesMinor = mapOf(vault.account.toString() to 3000L, peer.toString() to 3000L),
                groupId = groupId.toString(),
                nowMs = 50_000L,
            )
        VipiCollabStore.applyLocal(vault, groupRef, split)
        assertEquals(
            0 to 1,
            TabSplitCollabCodec.settlementProgress(VipiCollabStore.get(vault, groupRef, splitId)!!),
        )

        // Debtor sends 1:1 DM "Mark sent" patch -> mirrors into group split automatically!
        val markSent =
            TabSplitCollabCodec.buildMarkSentPatch(split, peer.toString(), "venmo", 55_000L)
        vault.transaction {
            VipiCollabStore.receiveInTransaction(vault, directRef, peer, markSent)
        }
        val groupAfterMark = VipiCollabStore.get(vault, groupRef, splitId)!!
        assertEquals(
            TabSettlementState.CLAIMED_PAID,
            TabSplitCollabCodec.settlementState(groupAfterMark, peer.toString()),
        )

        // Creditor confirms paid -> group summary card advances to 1 of 1 settled!
        val confirm =
            TabSplitCollabCodec.buildConfirmPaidPatch(
                groupAfterMark,
                vault.account.toString(),
                peer.toString(),
                60_000L,
            )
        VipiCollabStore.applyLocal(vault, directRef, confirm)
        val groupAfterConfirm = VipiCollabStore.get(vault, groupRef, splitId)!!
        assertEquals(
            TabSettlementState.CONFIRMED,
            TabSplitCollabCodec.settlementState(groupAfterConfirm, peer.toString()),
        )
        assertEquals(1 to 1, TabSplitCollabCodec.settlementProgress(groupAfterConfirm))

        // Atomic wipe clears peer payment profile
        MessageRequests.deleteConversation(vault, peer)
        assertTrue(vault.rawKeys(PeerPaymentProfileStore.KIND_PEER).isEmpty())
    }

    @Test
    fun additiveTopLevelWave6BFieldsRoundTripThroughChatFeaturesDraftStoredAndGroupMessage() {
        val peer = UUID.randomUUID()
        val self = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val splitId = UUID.randomUUID().toString()
        val collab =
            TabSplitCollabCodec.createSplitObject(
                splitId = splitId,
                title = "Brunch",
                currency = "USD",
                totalMinor = 4000L,
                creditorId = self.toString(),
                sharesMinor = mapOf(self.toString() to 2000L, peer.toString() to 2000L),
                groupId = null,
                nowMs = 1_765_670_400_000L,
            )
        val dmReq =
            PaymentRequestPayload(
                splitId = splitId,
                groupId = null,
                title = "Brunch",
                amountMinor = 2000L,
                currency = "USD",
                memo = "Brunch",
                creditorId = self.toString(),
                creditorRails = listOf(PaymentRail(PaymentRailKind.VENMO, "maya-chen", "USD", 1)),
            )
        val ping =
            CallMePayload.createRequest(
                preset = CallMeTimingPreset.WHEN_FREE,
                urgency = CallMeUrgency.CASUAL,
                topic = "Quick chat",
                nowMs = 1_765_670_400_000L,
            )

        val features = ChatFeatures(collabObj = collab, callMe = ping, paymentRequest = dmReq)
        val wireJson = JSONObject().put("text", "Split: Brunch")
        features.writeWire(wireJson)
        // Additive top-level fields must NOT emit an empty chat_features object
        assertFalse(wireJson.has("chat_features"))
        assertTrue(wireJson.has(CollabWireObject.FIELD_NAME))
        assertTrue(wireJson.has(CallMePayload.FIELD_NAME))
        assertTrue(wireJson.has(PaymentRequestPayload.FIELD_NAME))

        // Round-trip through DraftChat & StoredChat
        val draft = DraftChat(msgId, peer, "Split: Brunch", 1_765_670_400_000L, features = features)
        val parsedDraft = DraftChat.parse(draft.encode())
        assertEquals(collab.digest, parsedDraft.features.collabObj?.digest)
        assertEquals(ping, parsedDraft.features.callMe)
        assertEquals(dmReq, parsedDraft.features.paymentRequest)

        val env = ChatEnvelope(msgId, self, peer, 1_765_670_400_000L, 4, ByteArray(32) { 5 })
        val stored = StoredChat(env, "Split: Brunch", "delivered", features = features)
        val parsedStored = StoredChat.parse(stored.encode())
        assertEquals(collab.digest, parsedStored.features.collabObj?.digest)
        assertEquals(ping, parsedStored.features.callMe)
        assertEquals(dmReq, parsedStored.features.paymentRequest)

        // Round-trip through GroupMessage
        val gm =
            GroupMessage(
                id = UUID.randomUUID(),
                group = UUID.randomUUID(),
                epoch = 1,
                membershipRevision = 1,
                sender = self,
                text = "Split: Brunch",
                createdAt = 1_765_670_400_000L,
                delivery = GroupDelivery.ACCEPTED,
                features = ChatFeatures(collabObj = collab),
            )
        val parsedGm = GroupMessage.parse(JSONObject(gm.json().toString()))
        assertEquals(collab.digest, parsedGm.features.collabObj?.digest)

        // Fault-tolerant parse ignores unknown versions without crashing
        val futureJson =
            JSONObject()
                .put("text", "Hello")
                .put("collab_obj", JSONObject().put("version", 99))
                .put("call_me", JSONObject().put("version", 99))
                .put("payment_request", JSONObject().put("version", 99))
        val parsedFuture = ChatFeatures.parse(futureJson, "Hello")
        assertEquals(ChatFeatures.EMPTY, parsedFuture)
    }
}
