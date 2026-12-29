package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.LearningContextPayload
import co.fallsoft.vipi.chat.LearningRelationship
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.chat.ReactionCornerHintStore
import co.fallsoft.vipi.chat.classifyLearningRelationship
import co.fallsoft.vipi.chat.formatDirectHeaderSubtitle
import co.fallsoft.vipi.chat.formatGroupHeaderSubtitle
import co.fallsoft.vipi.chat.latestGroupReactionCornerHintMessageId
import co.fallsoft.vipi.chat.latestReactionCornerHintMessageId
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.formatGroupLanguageSummaryLine
import co.fallsoft.vipi.groups.summarizeGroupLanguages
import co.fallsoft.vipi.immersion.ConversationLanguageStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionMode
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeerLearningContextTest {
    private class InMemoryVaultStore(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val records =
            sortedMapOf<Pair<String, String>, ByteArray>(
                compareBy<Pair<String, String>> { it.first }.thenBy { it.second }
            )
        private var inTx = false

        override fun <T> transaction(block: () -> T): T {
            check(!inTx) { "Nested message transaction" }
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
            check(inTx) { "Message records require an atomic transaction" }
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
    fun jsonRoundTripMatchesCrossPlatformWireContract() {
        val deep =
            LearningContextPayload(
                version = 1,
                revision = 1_734_029_390_000L,
                practice = "es",
                known = "en",
                mode = ImmersionMode.FULL_MESSAGES,
            )
        val deepJson = deep.toJson()
        assertEquals(1, deepJson.getInt("version"))
        assertEquals(1_734_029_390_000L, deepJson.getLong("revision"))
        assertEquals("es", deepJson.getString("practice"))
        assertEquals("en", deepJson.getString("known"))
        assertEquals("deep", deepJson.getString("mode"))
        assertEquals(deep, LearningContextPayload.parse(JSONObject(deepJson.toString())))

        val shallow =
            LearningContextPayload(
                version = 1,
                revision = 1_734_029_391_000L,
                practice = "ja",
                known = null,
                mode = ImmersionMode.NEW_WORD,
            )
        val shallowJson = shallow.toJson()
        assertEquals("shallow", shallowJson.getString("mode"))
        assertTrue(shallowJson.isNull("known"))
        assertEquals(shallow, LearningContextPayload.parse(JSONObject(shallowJson.toString())))

        val cleared =
            LearningContextPayload(
                version = 1,
                revision = 1_734_029_392_000L,
                practice = null,
                known = null,
                mode = null,
            )
        val clearedJson = cleared.toJson()
        assertTrue(clearedJson.isNull("practice"))
        assertTrue(clearedJson.isNull("known"))
        assertTrue(clearedJson.isNull("mode"))
        assertEquals(cleared, LearningContextPayload.parse(JSONObject(clearedJson.toString())))
    }

    @Test
    fun independentDecodingHandlesMalformedAndUnknownFieldsSafely() {
        assertNull(LearningContextPayload.parse(null))
        assertNull(LearningContextPayload.parse("not-an-object"))
        assertNull(LearningContextPayload.parse(JSONArray().put("es")))
        assertNull(LearningContextPayload.parse(123))
        assertNull(
            LearningContextPayload.parse(
                JSONObject().put("version", 2).put("revision", 1000L).put("practice", "es")
            )
        )
        assertNull(
            LearningContextPayload.parse(
                JSONObject().put("version", "1").put("revision", 1000L).put("practice", "es")
            )
        )
        assertNull(
            LearningContextPayload.parse(
                JSONObject().put("version", 1).put("revision", 0L).put("practice", "es")
            )
        )
        assertNull(
            LearningContextPayload.parse(
                JSONObject().put("version", 1).put("revision", -10L).put("practice", "es")
            )
        )
        assertNull(
            LearningContextPayload.parse(
                JSONObject().put("version", 1).put("revision", 1000L).put("practice", "zz-unknown")
            )
        )
        assertNull(
            LearningContextPayload.parse(
                JSONObject().put("version", 1).put("revision", 1000L).put("practice", 42)
            )
        )

        // Unknown optional mode/known never fails decoding of a valid practice language or message.
        val futurePayload =
            JSONObject()
                .put("version", 1)
                .put("id", UUID.randomUUID().toString())
                .put("text", "Hola amigo")
                .put(
                    "learning_context",
                    JSONObject()
                        .put("version", 1)
                        .put("revision", 5000L)
                        .put("practice", "es-MX")
                        .put("known", "xx-future")
                        .put("mode", "hyper-future"),
                )
        assertEquals("Hola amigo", futurePayload.getString("text"))
        val decoded = LearningContextPayload.parse(futurePayload.opt("learning_context"))
        assertNotNull(decoded)
        assertEquals("es", decoded!!.practice)
        assertNull(decoded.known)
        assertNull(decoded.mode)
    }

    @Test
    fun monotonicRevisionRejectsStaleOrEqualAndPreservesClearTombstone() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val direct = ConversationRef.Direct(peer)
        vault.transaction { MessageRequests.markAcceptedInTransaction(vault, peer) }

        vault.transaction {
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                direct,
                peer,
                LearningContextPayload(1, 2000L, "es", "en", ImmersionMode.FULL_MESSAGES).toJson(),
            )
        }
        assertEquals("es", PeerLearningContextStore.peerContext(vault, direct, peer)?.practice)

        // Older or equal revision must be ignored.
        vault.transaction {
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                direct,
                peer,
                LearningContextPayload(1, 1500L, "fr", "en", ImmersionMode.NEW_WORD).toJson(),
            )
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                direct,
                peer,
                LearningContextPayload(1, 2000L, "fr", "en", ImmersionMode.NEW_WORD).toJson(),
            )
        }
        assertEquals("es", PeerLearningContextStore.peerContext(vault, direct, peer)?.practice)

        // Higher-revision clear clears active peer state while retaining tombstone revision.
        vault.transaction {
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                direct,
                peer,
                LearningContextPayload(1, 3000L, null, null, null).toJson(),
            )
        }
        assertNull(PeerLearningContextStore.peerContext(vault, direct, peer))

        // Out-of-order stale non-null arrival after a clear cannot resurrect old language.
        vault.transaction {
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                direct,
                peer,
                LearningContextPayload(1, 2500L, "de", "en", ImmersionMode.NEW_WORD).toJson(),
            )
        }
        assertNull(PeerLearningContextStore.peerContext(vault, direct, peer))

        // Higher revision re-enabling sharing succeeds.
        vault.transaction {
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                direct,
                peer,
                LearningContextPayload(1, 4000L, "ja", "en", ImmersionMode.NEW_WORD).toJson(),
            )
        }
        val active = PeerLearningContextStore.peerContext(vault, direct, peer)
        assertNotNull(active)
        assertEquals("ja", active!!.practice)
        assertEquals(ImmersionMode.NEW_WORD, active.mode)
    }

    @Test
    fun sharingDefaultsOnAndQueuesNullClearingPayloadWhenTurnedOff() {
        val vault = InMemoryVaultStore()
        val peerA = UUID.randomUUID()
        val peerB = UUID.randomUUID()
        val refA = ConversationRef.Direct(peerA)
        val refB = ConversationRef.Direct(peerB)
        assertTrue(PeerLearningContextStore.isGlobalSharingEnabled(vault))
        assertTrue(PeerLearningContextStore.isChatSharingEnabled(vault, refA))

        PeerLearningContextStore.syncGlobalConfig(
            vault,
            known = "en",
            defaultTarget = "es",
            mode = ImmersionMode.FULL_MESSAGES,
            now = 1000L,
        )
        val initialA = PeerLearningContextStore.effectiveLocalPayload(vault, refA)!!
        assertEquals("es", initialA.practice)
        assertEquals("en", initialA.known)
        assertEquals(ImmersionMode.FULL_MESSAGES, initialA.mode)

        // Pausing per-chat sharing in A only clears A while keeping B active.
        PeerLearningContextStore.setChatSharingEnabled(vault, refA, false, now = 2000L)
        assertFalse(PeerLearningContextStore.isChatSharingEnabled(vault, refA))
        assertTrue(PeerLearningContextStore.isChatSharingEnabled(vault, refB))
        val clearedA = PeerLearningContextStore.effectiveLocalPayload(vault, refA)!!
        assertNull(clearedA.practice)
        assertNull(clearedA.known)
        assertNull(clearedA.mode)
        assertTrue(clearedA.revision > initialA.revision)
        assertEquals("es", PeerLearningContextStore.effectiveLocalPayload(vault, refB)!!.practice)

        // Turning global sharing OFF clears B as well and bumps revision monotonically.
        PeerLearningContextStore.setGlobalSharingEnabled(vault, false, now = 3000L)
        assertFalse(PeerLearningContextStore.isGlobalSharingEnabled(vault))
        val clearedB = PeerLearningContextStore.effectiveLocalPayload(vault, refB)!!
        assertNull(clearedB.practice)
        assertNull(clearedB.known)
        assertNull(clearedB.mode)
        assertTrue(clearedB.revision > initialA.revision)

        // Turning global sharing back ON restores B while keeping per-chat-paused A off.
        PeerLearningContextStore.setGlobalSharingEnabled(vault, true, now = 4000L)
        assertEquals("es", PeerLearningContextStore.effectiveLocalPayload(vault, refB)!!.practice)
        assertNull(PeerLearningContextStore.effectiveLocalPayload(vault, refA)!!.practice)
    }

    @Test
    fun trustGateSuppressesMessageRequestsBlockedAndRecoveryPeersAndWipesCleanly() {
        val vault = InMemoryVaultStore()
        PeerLearningContextStore.syncGlobalConfig(
            vault,
            "en",
            "es",
            ImmersionMode.FULL_MESSAGES,
            1000L,
        )

        val requestPeer = UUID.randomUUID()
        val blockedPeer = UUID.randomUUID()
        val recoveryPeer = UUID.randomUUID()
        val trustedPeer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val deviceId = UUID.randomUUID().toString()

        vault.transaction {
            vault.put("blocked", blockedPeer.toString(), byteArrayOf(1))
            MessageRequests.markAcceptedInTransaction(vault, recoveryPeer)
            vault.put("peer-recovery-needed", recoveryPeer.toString(), byteArrayOf(1))
            MessageRequests.markAcceptedInTransaction(vault, trustedPeer)
        }

        // Unaccepted Message Request must NEVER attach outgoing learning_context or expose
        // incoming.
        val reqPayload = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                reqPayload,
                ConversationRef.Direct(requestPeer),
                requestPeer,
                deviceId,
                UUID.randomUUID(),
            )
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                ConversationRef.Direct(requestPeer),
                requestPeer,
                LearningContextPayload(1, 1200L, "fr", "en", ImmersionMode.NEW_WORD).toJson(),
            )
        }
        assertFalse(reqPayload.has("learning_context"))
        assertNull(
            PeerLearningContextStore.peerContext(
                vault,
                ConversationRef.Direct(requestPeer),
                requestPeer,
            )
        )

        // Accepting the request reveals the peer's stored context without waiting for another
        // message.
        MessageRequests.accept(vault, requestPeer)
        assertEquals(
            "fr",
            PeerLearningContextStore.peerContext(
                    vault,
                    ConversationRef.Direct(requestPeer),
                    requestPeer,
                )
                ?.practice,
        )

        // Blocked & recovery peers suppress both attach and receive/read.
        for (gatedPeer in listOf(blockedPeer, recoveryPeer)) {
            val p = JSONObject()
            vault.transaction {
                PeerLearningContextStore.attachIfNeededInTransaction(
                    vault,
                    p,
                    ConversationRef.Direct(gatedPeer),
                    gatedPeer,
                    deviceId,
                    UUID.randomUUID(),
                )
                PeerLearningContextStore.receivePeerInTransaction(
                    vault,
                    ConversationRef.Direct(gatedPeer),
                    gatedPeer,
                    LearningContextPayload(1, 1500L, "de", "en", ImmersionMode.FULL_MESSAGES)
                        .toJson(),
                )
            }
            assertFalse(p.has("learning_context"))
            assertNull(
                PeerLearningContextStore.peerContext(
                    vault,
                    ConversationRef.Direct(gatedPeer),
                    gatedPeer,
                )
            )
        }

        // Trusted peer receives, attaches, confirms, and wipes cleanly on delete/block.
        vault.transaction {
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                ConversationRef.Direct(trustedPeer),
                trustedPeer,
                LearningContextPayload(1, 2000L, "ja", "en", ImmersionMode.FULL_MESSAGES).toJson(),
            )
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                ConversationRef.Group(groupId),
                trustedPeer,
                LearningContextPayload(1, 2000L, "ko", "en", ImmersionMode.NEW_WORD).toJson(),
            )
        }
        val msgId = UUID.randomUUID()
        val trustedOut = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                trustedOut,
                ConversationRef.Direct(trustedPeer),
                trustedPeer,
                deviceId,
                msgId,
            )
            PeerLearningContextStore.recordOutgoingStatusInTransaction(
                vault,
                msgId,
                "delivered",
                acceptOnAccepted = false,
            )
        }
        assertTrue(trustedOut.has("learning_context"))

        // Delete direct conversation wipes direct peer state + sent receipts, preserving group
        // state.
        vault.transaction { PeerLearningContextStore.wipeDirectInTransaction(vault, trustedPeer) }
        assertNull(
            PeerLearningContextStore.peerContext(
                vault,
                ConversationRef.Direct(trustedPeer),
                trustedPeer,
            )
        )
        assertEquals(
            "ko",
            PeerLearningContextStore.peerContext(vault, ConversationRef.Group(groupId), trustedPeer)
                ?.practice,
        )

        // Block wipes direct and all group states for trustedPeer while keeping unrelated peers
        // intact.
        vault.transaction {
            PeerLearningContextStore.wipePeerEverywhereInTransaction(vault, trustedPeer)
        }
        assertNull(
            PeerLearningContextStore.peerContext(vault, ConversationRef.Group(groupId), trustedPeer)
        )
        vault.transaction {
            assertFalse(
                vault.ids(PeerLearningContextStore.KIND_PEER).any { trustedPeer.toString() in it }
            )
            assertTrue(vault.ids(PeerLearningContextStore.KIND_SENT).isEmpty())
            assertEquals(
                "fr",
                PeerLearningContextStore.peerContextInTransaction(
                        vault,
                        ConversationRef.Direct(requestPeer),
                        requestPeer,
                    )
                    ?.practice,
            )
            PeerLearningContextStore.wipeDirectInTransaction(vault, requestPeer)
            assertTrue(vault.ids(PeerLearningContextStore.KIND_PEER).isEmpty())
        }
    }

    @Test
    fun sentReceiptsDeduplicateUntilFingerprintOrDeviceChanges() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)
        val device1 = UUID.randomUUID().toString()
        val device2 = UUID.randomUUID().toString()
        vault.transaction { MessageRequests.markAcceptedInTransaction(vault, peer) }
        PeerLearningContextStore.syncGlobalConfig(
            vault,
            "en",
            "es",
            ImmersionMode.FULL_MESSAGES,
            1000L,
        )

        val msg1 = UUID.randomUUID()
        val p1 = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                p1,
                ref,
                peer,
                device1,
                msg1,
            )
        }
        assertTrue(p1.has("learning_context"))

        // Server "accepted" alone does NOT suppress direct piggyback until delivered/read.
        vault.transaction {
            PeerLearningContextStore.recordOutgoingStatusInTransaction(
                vault,
                msg1,
                "accepted",
                acceptOnAccepted = false,
            )
        }
        val msg2 = UUID.randomUUID()
        val p2 = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                p2,
                ref,
                peer,
                device1,
                msg2,
            )
        }
        assertTrue(p2.has("learning_context"))

        // Once delivered, identical fingerprint does NOT re-attach.
        vault.transaction {
            PeerLearningContextStore.recordOutgoingStatusInTransaction(
                vault,
                msg2,
                "delivered",
                acceptOnAccepted = false,
            )
        }
        val msg3 = UUID.randomUUID()
        val p3 = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                p3,
                ref,
                peer,
                device1,
                msg3,
            )
        }
        assertFalse(p3.has("learning_context"))

        // Changing peer device triggers attach again.
        val msg4 = UUID.randomUUID()
        val p4 = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                p4,
                ref,
                peer,
                device2,
                msg4,
            )
        }
        assertTrue(p4.has("learning_context"))

        // Changing conversation language triggers attach on device1 again.
        ConversationLanguageStore(vault).set(ref, "fr")
        PeerLearningContextStore.bumpConversationOverrideRevision(vault, ref, 2000L)
        val msg5 = UUID.randomUUID()
        val p5 = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                p5,
                ref,
                peer,
                device1,
                msg5,
            )
        }
        assertEquals("fr", p5.getJSONObject("learning_context").getString("practice"))

        // Group delivery confirms immediately upon "accepted" when acceptOnAccepted = true.
        val groupRef = ConversationRef.Group(UUID.randomUUID())
        val gMsg1 = UUID.randomUUID()
        val g1 = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                g1,
                groupRef,
                peer,
                device1,
                gMsg1,
            )
            PeerLearningContextStore.recordOutgoingStatusInTransaction(
                vault,
                gMsg1,
                "accepted",
                acceptOnAccepted = true,
            )
        }
        assertTrue(g1.has("learning_context"))
        val g2 = JSONObject()
        vault.transaction {
            PeerLearningContextStore.attachIfNeededInTransaction(
                vault,
                g2,
                groupRef,
                peer,
                device1,
                UUID.randomUUID(),
            )
        }
        assertFalse(g2.has("learning_context"))
    }

    @Test
    fun perConversationScopingIsolatesOverridesAndGroupPeers() {
        val vault = InMemoryVaultStore()
        val peer1 = UUID.randomUUID()
        val peer2 = UUID.randomUUID()
        val group1 = UUID.randomUUID()
        val direct1 = ConversationRef.Direct(peer1)
        val direct2 = ConversationRef.Direct(peer2)
        val groupRef = ConversationRef.Group(group1)

        PeerLearningContextStore.syncGlobalConfig(
            vault,
            known = "en",
            defaultTarget = "es",
            mode = ImmersionMode.FULL_MESSAGES,
            now = 1000L,
        )
        ConversationLanguageStore(vault).set(direct1, "fr")
        ConversationLanguageStore(vault).set(groupRef, "ja")

        assertEquals("fr", PeerLearningContextStore.effectiveLocalPayload(vault, direct1)?.practice)
        assertEquals(
            "ja",
            PeerLearningContextStore.effectiveLocalPayload(vault, groupRef)?.practice,
        )
        assertEquals("es", PeerLearningContextStore.effectiveLocalPayload(vault, direct2)?.practice)

        vault.transaction {
            MessageRequests.markAcceptedInTransaction(vault, peer1)
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                direct1,
                peer1,
                LearningContextPayload(1, 1000L, "de", "en", ImmersionMode.NEW_WORD).toJson(),
            )
            PeerLearningContextStore.receivePeerInTransaction(
                vault,
                groupRef,
                peer1,
                LearningContextPayload(1, 1000L, "ko", "en", ImmersionMode.FULL_MESSAGES).toJson(),
            )
        }
        assertEquals("de", PeerLearningContextStore.peerContext(vault, direct1, peer1)?.practice)
        assertEquals("ko", PeerLearningContextStore.peerContext(vault, groupRef, peer1)?.practice)
        assertNull(PeerLearningContextStore.peerContext(vault, direct2, peer1))
        assertNull(PeerLearningContextStore.peerContext(vault, direct2, peer2))
        assertNull(
            PeerLearningContextStore.peerContext(
                vault,
                ConversationRef.Group(UUID.randomUUID()),
                peer1,
            )
        )
    }

    @Test
    fun tandemSharedTargetAndOneWaySummariesFormatCorrectly() {
        val previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
        try {
            val tandemPeer =
                LearningContextPayload(1, 100L, "en", "es", ImmersionMode.FULL_MESSAGES)
            assertEquals(
                LearningRelationship.TANDEM,
                classifyLearningRelationship("en", "es", tandemPeer),
            )
            val tandemSub = formatDirectHeaderSubtitle("en", "es", tandemPeer)!!
            assertEquals("EN ⇄ ES · Learning English", tandemSub.full)
            assertEquals("EN ⇄ ES", tandemSub.compact)

            val sharedPeer =
                LearningContextPayload(1, 100L, "es", "fr", ImmersionMode.FULL_MESSAGES)
            assertEquals(
                LearningRelationship.SHARED_TARGET,
                classifyLearningRelationship("en", "es", sharedPeer),
            )
            val sharedSub = formatDirectHeaderSubtitle("en", "es", sharedPeer)!!
            assertEquals("Learning Spanish · Deep", sharedSub.full)
            assertEquals("ES · Deep", sharedSub.compact)

            val oneWayPeer = LearningContextPayload(1, 100L, "ja", "en", ImmersionMode.NEW_WORD)
            assertEquals(
                LearningRelationship.ONE_WAY,
                classifyLearningRelationship("en", "es", oneWayPeer),
            )
            val oneWaySub = formatDirectHeaderSubtitle("en", "es", oneWayPeer)!!
            assertEquals("Learning Japanese · Shallow", oneWaySub.full)
            assertEquals("JA · Shallow", oneWaySub.compact)

            assertEquals(
                LearningRelationship.UNSHARED,
                classifyLearningRelationship("en", "es", null),
            )
            assertNull(formatDirectHeaderSubtitle("en", "es", null))
            assertNull(
                formatDirectHeaderSubtitle(
                    "en",
                    "es",
                    LearningContextPayload(1, 200L, null, null, null),
                )
            )

            val stats =
                summarizeGroupLanguages(
                    listOf(
                        LearningContextPayload(1, 1L, "es", "en", ImmersionMode.FULL_MESSAGES),
                        LearningContextPayload(1, 2L, "ja", "en", ImmersionMode.NEW_WORD),
                        LearningContextPayload(1, 3L, "es", "fr", ImmersionMode.FULL_MESSAGES),
                    )
                )
            assertEquals(
                "2 practicing Spanish · 1 practicing Japanese",
                formatGroupLanguageSummaryLine(stats),
            )
            val groupSub =
                formatGroupHeaderSubtitle(memberCount = 4, sharedLanguageCount = stats.size)!!
            assertEquals("4 people · 2 languages", groupSub.full)
            assertEquals("2 languages", groupSub.compact)
            assertNull(formatGroupHeaderSubtitle(memberCount = 4, sharedLanguageCount = 0))
        } finally {
            Locale.setDefault(previousLocale)
        }
    }

    @Test
    fun reactionCornerHintRetiresPermanentlyAfterThreeOpensAndTargetsLatestUnreacted() {
        val vault = InMemoryVaultStore()
        assertEquals(0, ReactionCornerHintStore.openCount(vault))
        assertTrue(ReactionCornerHintStore.shouldShowRestingCue(vault))

        assertEquals(1, ReactionCornerHintStore.recordOpen(vault))
        assertTrue(ReactionCornerHintStore.shouldShowRestingCue(vault))

        assertEquals(2, ReactionCornerHintStore.recordOpen(vault))
        assertTrue(ReactionCornerHintStore.shouldShowRestingCue(vault))

        assertEquals(3, ReactionCornerHintStore.recordOpen(vault))
        assertFalse(ReactionCornerHintStore.shouldShowRestingCue(vault))

        assertEquals(4, ReactionCornerHintStore.recordOpen(vault))
        assertFalse(ReactionCornerHintStore.shouldShowRestingCue(vault))

        val peer = UUID.randomUUID()
        val olderUnreacted =
            ChatItem(UUID.randomUUID(), peer, "First", 1000L, false, "delivered", "1")
        val latestReacted = ChatItem(UUID.randomUUID(), peer, "Second", 2000L, true, "read", "2")
        val latestQueued = ChatItem(UUID.randomUUID(), peer, "Pending", 3000L, true, "queued", "3")
        val targetId =
            latestReactionCornerHintMessageId(
                messages = listOf(olderUnreacted, latestReacted, latestQueued),
                isMessageRequest = false,
                blocked = false,
                needsRecovery = false,
            ) { item ->
                item.id == latestReacted.id
            }
        assertEquals(olderUnreacted.id, targetId)
        assertNull(
            latestReactionCornerHintMessageId(
                messages = listOf(olderUnreacted, latestReacted),
                isMessageRequest = true,
                blocked = false,
                needsRecovery = false,
                hasReactions = { false },
            )
        )

        val gOlder =
            GroupMessage(
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                1,
                peer,
                "Hi",
                1000L,
                GroupDelivery.RECEIVED,
            )
        val gWithheld =
            GroupMessage(
                UUID.randomUUID(),
                gOlder.group,
                1,
                1,
                peer,
                "Held",
                2000L,
                GroupDelivery.WITHHELD,
            )
        assertEquals(
            gOlder.id,
            latestGroupReactionCornerHintMessageId(
                messages = listOf(gOlder, gWithheld),
                blockedPeers = emptySet(),
                hasReactions = { false },
            ),
        )
    }

    @Test
    fun gentleRecastsOptInDefaultsOffUpdatesFingerprintAndWipesCleanly() {
        val vault = InMemoryVaultStore()
        val peer = UUID.randomUUID()
        val ref = ConversationRef.Direct(peer)
        PeerLearningContextStore.syncGlobalConfig(
            vault,
            "en",
            "es",
            ImmersionMode.FULL_MESSAGES,
            1000L,
        )

        // Default OFF and wire JSON strictly omits allow_gentle_recasts.
        assertFalse(PeerLearningContextStore.isGentleRecastsAllowed(vault, ref))
        val baseline = requireNotNull(PeerLearningContextStore.effectiveLocalPayload(vault, ref))
        assertFalse(baseline.allowGentleRecasts)
        assertFalse(baseline.toJson().has("allow_gentle_recasts"))

        // Opting in changes fingerprint and emits allow_gentle_recasts: true.
        PeerLearningContextStore.setGentleRecastsAllowed(vault, ref, enabled = true, now = 2000L)
        assertTrue(PeerLearningContextStore.isGentleRecastsAllowed(vault, ref))
        val optedIn = requireNotNull(PeerLearningContextStore.effectiveLocalPayload(vault, ref))
        assertTrue(optedIn.allowGentleRecasts)
        assertTrue(optedIn.toJson().optBoolean("allow_gentle_recasts", false))
        assertTrue(optedIn.fingerprint != baseline.fingerprint)
        assertEquals(optedIn, LearningContextPayload.parse(JSONObject(optedIn.toJson().toString())))

        // Pausing chat sharing forces cleared tombstone with allowGentleRecasts == false.
        PeerLearningContextStore.setChatSharingEnabled(vault, ref, enabled = false, now = 3000L)
        val paused = requireNotNull(PeerLearningContextStore.effectiveLocalPayload(vault, ref))
        assertTrue(paused.isCleared)
        assertFalse(paused.allowGentleRecasts)
        assertFalse(paused.toJson().has("allow_gentle_recasts"))

        // Re-enabling sharing preserves opt-in until peer is wiped; wipe resets to default OFF.
        PeerLearningContextStore.setChatSharingEnabled(vault, ref, enabled = true, now = 4000L)
        assertTrue(PeerLearningContextStore.isGentleRecastsAllowed(vault, ref))
        vault.transaction { PeerLearningContextStore.wipeDirectInTransaction(vault, peer) }
        assertFalse(PeerLearningContextStore.isGentleRecastsAllowed(vault, ref))
    }
}
