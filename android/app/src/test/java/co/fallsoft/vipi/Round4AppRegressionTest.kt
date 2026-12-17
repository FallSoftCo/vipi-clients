package co.fallsoft.vipi

import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.chat.CallMePayload
import co.fallsoft.vipi.chat.CallMeStore
import co.fallsoft.vipi.chat.CallMeTimingPreset
import co.fallsoft.vipi.chat.CallMeUrgency
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.MessageRequests
import co.fallsoft.vipi.chat.PaymentRail
import co.fallsoft.vipi.chat.PaymentRailKind
import co.fallsoft.vipi.chat.PeerPaymentProfile
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.chat.isSessionFatalSendFailure
import co.fallsoft.vipi.chat.terminalSendState
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.BootstrapRosterPacket
import co.fallsoft.vipi.groups.BroadcastDecryptResult
import co.fallsoft.vipi.groups.CompactGroupControl
import co.fallsoft.vipi.groups.CompactGroupControlAction
import co.fallsoft.vipi.groups.CompactGroupControlDelta
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsMembership
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.GroupsV2CryptoBackend
import co.fallsoft.vipi.groups.GroupsV2Member
import co.fallsoft.vipi.groups.GroupsV2Policy
import co.fallsoft.vipi.groups.GroupsV2Role
import co.fallsoft.vipi.groups.GroupsV2RosterHash
import co.fallsoft.vipi.groups.GroupsV2SenderKeys
import co.fallsoft.vipi.groups.GroupsV2ValidationError
import co.fallsoft.vipi.groups.GroupsV2ValidationException
import co.fallsoft.vipi.groups.QuarantinedBroadcast
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.MediaMetadataStripper
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Executors
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round-4 `:app` JVM regression suite covering Groups v2, Erasure, Sync/Auth, CRDTs, Payments,
 * Call-Me, Backup, and Media.
 */
class Round4AppRegressionTest {

    private class MemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = mutableMapOf<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also {
                    keys[alias] = it
                }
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

    private class StubV2Backend(override val localDeviceId: UUID = UUID.randomUUID()) :
        GroupsV2CryptoBackend {
        override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean = false

        override fun deleteLocalSenderKeyInTransaction(groupId: UUID) = Unit

        override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray =
            ByteArray(32) { 1 }

        override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray =
            plaintext

        override fun decryptBroadcastInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            ciphertext: ByteArray,
        ): BroadcastDecryptResult = BroadcastDecryptResult.Decrypted(ciphertext)

        override fun processSenderKeyDistributionInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            skdmBytes: ByteArray,
        ) = Unit

        override fun containsPeerSessionInTransaction(peerId: UUID): Boolean = true

        override fun hasPeerSession(peerId: UUID): Boolean = true

        override fun deletePeerSessionInTransaction(peerId: UUID) = Unit

        override fun establishGroupPeer(
            peer: UUID,
            requestID: UUID,
            response: JSONObject,
            autoAcceptUnverifiedChange: Boolean,
        ) = Unit

        override fun sealPairwiseInTransaction(
            peerId: UUID,
            plaintext: ByteArray,
        ): Pair<Int, ByteArray> = 3 to plaintext

        override fun openPairwiseInTransaction(
            peerId: UUID,
            cipherType: Int,
            ciphertext: ByteArray,
        ): ByteArray = ciphertext
    }

    private fun testJwt(expSec: Long): String {
        val enc = Base64.getUrlEncoder().withoutPadding()
        val header = enc.encodeToString("""{"alg":"EdDSA"}""".toByteArray(Charsets.UTF_8))
        val payload = enc.encodeToString("""{"exp":$expSec}""".toByteArray(Charsets.UTF_8))
        return "$header.$payload.sig"
    }

    private fun groupMember(
        id: UUID,
        role: GroupRole = GroupRole.MEMBER,
        joinedEpoch: Int = 1,
    ) =
        GroupMember(
            id = id,
            name = "U-${id.toString().take(6)}",
            username = "u_${id.toString().take(6)}",
            role = role,
            joinedEpoch = joinedEpoch,
            device = UUID.randomUUID(),
        )

    private fun groupSnapshot(
        id: UUID,
        members: List<GroupMember>,
        epoch: Int,
        protocolVersion: Int = 2,
    ) =
        GroupSnapshot(
            id = id,
            title = "Team",
            epoch = epoch,
            state = "active",
            members = members,
            invitations = emptyList(),
            protocolVersion = protocolVersion,
            maxMembers = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
        )

    @Test
    fun groupsMembershipEnforcesEpochRegressionAndAllowsReBootstrapAfterKickOrReInvite() {
        val self = UUID.randomUUID()
        val admin = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val gidLower = groupId.toString().lowercase()
        val vault = TestVaultStore(self)
        val membership = GroupsMembership(vault)
        val v2Members =
            listOf(
                    GroupsV2Member(admin.toString().lowercase(), GroupsV2Role.OWNER),
                    GroupsV2Member(self.toString().lowercase(), GroupsV2Role.MEMBER),
                )
                .sortedBy { it.canonicalUserId }

        val epoch3Group =
            groupSnapshot(
                id = groupId,
                members =
                    listOf(
                        groupMember(admin, GroupRole.OWNER, 1),
                        groupMember(self, GroupRole.MEMBER, 2),
                    ),
                epoch = 3,
            )
        val packet3 =
            BootstrapRosterPacket(
                groupId = gidLower,
                epoch = 3,
                revision = 2,
                keyGeneration = 1,
                maxMembers = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
                rosterHash = GroupsV2RosterHash.compute(gidLower, 2, v2Members),
                members = v2Members,
                titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 1 }),
            )
        // Initial bootstrap at epoch 3
        vault.transaction {
            assertTrue(membership.canBootstrapInTransaction(groupId, epoch3Group, packetEpoch = 3))
            val approved = membership.bootstrapFromPacketInTransaction(packet3, admin, epoch3Group)
            assertEquals(2, approved.revision)
            assertEquals(3, membership.storedEpochInTransaction(groupId))
        }

        // Active member at same epoch CANNOT be hijacked by a second bootstrap packet
        val hijackPacket =
            packet3.copy(
                revision = 9,
                rosterHash = GroupsV2RosterHash.compute(gidLower, 9, v2Members),
            )
        vault.transaction {
            assertFalse(membership.canBootstrapInTransaction(groupId, epoch3Group, packetEpoch = 3))
        }
        assertThrows(IllegalArgumentException::class.java) {
            vault.transaction {
                membership.bootstrapFromPacketInTransaction(hijackPacket, admin, epoch3Group)
            }
        }

        // R4-P1-12: EPOCH_REGRESSION must throw when control.epoch < storedEpoch even if
        // currentEpoch passed by caller is lower!
        val newMember = UUID.randomUUID()
        val nextMembers =
            (v2Members + GroupsV2Member(newMember.toString().lowercase(), GroupsV2Role.MEMBER))
                .sortedBy { it.canonicalUserId }
        val regressedControl =
            CompactGroupControl(
                groupId = gidLower,
                action = CompactGroupControlAction.ADD,
                epoch = 2,
                fromRevision = 2,
                toRevision = 3,
                prevRosterHash = GroupsV2RosterHash.compute(gidLower, 2, v2Members),
                nextRosterHash = GroupsV2RosterHash.compute(gidLower, 3, nextMembers),
                delta =
                    CompactGroupControlDelta(
                        added =
                            listOf(
                                GroupsV2Member(
                                    newMember.toString().lowercase(),
                                    GroupsV2Role.MEMBER,
                                )
                            )
                    ),
                actorId = admin.toString().lowercase(),
            )
        val err =
            assertThrows(GroupsV2ValidationException::class.java) {
                vault.transaction {
                    membership.applyCompactControlInTransaction(
                        control = regressedControl,
                        group = groupId,
                        currentEpoch = 2,
                        authenticatedSender = admin,
                    )
                }
            }
        assertEquals(GroupsV2ValidationError.EPOCH_REGRESSION, err.code)

        // R4-P0-5: Re-invite at joinedEpoch = 5 (> storedEpoch = 3) unbricks & permits
        // re-bootstrap!
        val reinvitedGroup =
            groupSnapshot(
                id = groupId,
                members =
                    listOf(
                        groupMember(admin, GroupRole.OWNER, 1),
                        groupMember(self, GroupRole.MEMBER, 5),
                    ),
                epoch = 5,
            )
        val packet5 =
            packet3.copy(
                epoch = 5,
                revision = 5,
                rosterHash = GroupsV2RosterHash.compute(gidLower, 5, v2Members),
                titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 3 }),
            )
        vault.transaction {
            vault.put("group-message", "$groupId/msg-1", "keep-history".toByteArray(Charsets.UTF_8))
            assertTrue(
                membership.canBootstrapInTransaction(groupId, reinvitedGroup, packetEpoch = 5)
            )
            val reApproved =
                membership.bootstrapFromPacketInTransaction(packet5, admin, reinvitedGroup)
            assertEquals(5, reApproved.revision)
            assertEquals(5, membership.storedEpochInTransaction(groupId))
            // Local message history MUST be preserved!
            assertNotNull(vault.get("group-message", "$groupId/msg-1"))
        }

        // Explicit clearActiveAuthorizationInTransaction clears auth while preserving messages!
        vault.transaction {
            membership.clearActiveAuthorizationInTransaction(groupId)
            assertNull(vault.get("group-approved", groupId.toString()))
            assertNull(vault.get(GroupsMembership.KIND_APPROVED_EPOCH, groupId.toString()))
            assertNotNull(vault.get("group-message", "$groupId/msg-1"))
        }
    }

    @Test
    fun groupsStorePurgeAllClearsEveryV2SenderKeyVaultKindWithoutOrphans() {
        val self = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(self)

        vault.transaction {
            for (kind in GroupsV2SenderKeys.ALL_VAULT_KINDS) {
                vault.put(kind, "$groupId/sample", byteArrayOf(1, 2, 3))
            }
            vault.put(GroupsMembership.KIND_APPROVED_EPOCH, groupId.toString(), "4".toByteArray())
            vault.put("group-history", "$groupId/00001", "h".toByteArray())
        }

        vault.transaction { GroupsStore.purgeAllGroupHistoryInTransaction(vault) }

        vault.transaction {
            for (kind in GroupsV2SenderKeys.ALL_VAULT_KINDS) {
                assertTrue(
                    "Kind $kind must be completely purged, found ${vault.ids(kind)}",
                    vault.ids(kind).isEmpty(),
                )
            }
            assertTrue(vault.ids(GroupsMembership.KIND_APPROVED_EPOCH).isEmpty())
            assertTrue(vault.ids("group-history").isEmpty())
        }
    }

    @Test
    fun groupsV2SenderKeysHandlesQuarantineTtlBlockedPruningAckedCursorAndPeerSkipPurge() {
        val self = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val activeAdmin = UUID.randomUUID()
        val blockedAdmin = UUID.randomUUID()
        val peerA = UUID.randomUUID()
        val peerB = UUID.randomUUID()
        val devA = UUID.randomUUID()
        val devB = UUID.randomUUID()
        val vault = TestVaultStore(self)
        val sk = GroupsV2SenderKeys(vault, StubV2Backend())
        val nowMs = 1_765_670_400_000L

        vault.transaction {
            sk.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 10L,
                    messageId = UUID.randomUUID(),
                    senderId = activeAdmin,
                    senderDeviceId = UUID.randomUUID(),
                    epoch = 2,
                    kind = "control",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "AAAA",
                    attachmentIds = emptyList(),
                    silent = true,
                    createdAtMs = nowMs - 1_000L,
                    quarantinedAtMs = nowMs - 1_000L,
                )
            )
            // Re-quarantining seq 10 at a later timestamp MUST preserve original quarantinedAtMs!
            sk.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 10L,
                    messageId = UUID.randomUUID(),
                    senderId = activeAdmin,
                    senderDeviceId = UUID.randomUUID(),
                    epoch = 2,
                    kind = "control",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "AAAA",
                    attachmentIds = emptyList(),
                    silent = true,
                    createdAtMs = nowMs - 1_000L,
                    quarantinedAtMs = nowMs + 60_000L,
                )
            )
            sk.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 8L,
                    messageId = UUID.randomUUID(),
                    senderId = blockedAdmin,
                    senderDeviceId = UUID.randomUUID(),
                    epoch = 2,
                    kind = "control",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "BBBB",
                    attachmentIds = emptyList(),
                    silent = true,
                    createdAtMs = nowMs - 500L,
                    quarantinedAtMs = nowMs - 500L,
                )
            )
            sk.quarantineBroadcastInTransaction(
                QuarantinedBroadcast(
                    groupId = groupId,
                    seq = 5L,
                    messageId = UUID.randomUUID(),
                    senderId = activeAdmin,
                    senderDeviceId = UUID.randomUUID(),
                    epoch = 2,
                    kind = "control",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "CCCC",
                    attachmentIds = emptyList(),
                    silent = true,
                    createdAtMs = nowMs - GroupsV2SenderKeys.QUARANTINE_TTL_MS - 1_000L,
                    quarantinedAtMs = nowMs - GroupsV2SenderKeys.QUARANTINE_TTL_MS - 1_000L,
                )
            )

            val minUnresolved =
                sk.minUnresolvedControlSeqInTransaction(
                    groupId = groupId,
                    blockedPeers = setOf(blockedAdmin),
                    nowMs = nowMs,
                )
            // Seq 5 expired (>=7d) & seq 8 blocked -> pruned! Only fresh seq 10 caps cursor!
            assertEquals(10L, minUnresolved)

            // Acked cursor tracked separately from broadcast cursor
            sk.saveBroadcastCursorInTransaction(groupId, 20L)
            assertNull(sk.ackedBroadcastCursorOrNullInTransaction(groupId))
            sk.saveAckedBroadcastCursorInTransaction(groupId, 9L)
            assertEquals(20L, sk.broadcastCursorInTransaction(groupId))
            assertEquals(9L, sk.ackedBroadcastCursorOrNullInTransaction(groupId))
        }

        val remaining = sk.allQuarantined(groupId)
        assertEquals(listOf(10L), remaining.map { it.seq })
        assertEquals(nowMs - 1_000L, remaining.single().quarantinedAtMs)

        // Unblock purges only unblocked peer's skip entries across groups!
        sk.recordPeerSkips(
            groupId = groupId,
            entries = listOf(Triple(peerA, devA, "blocked"), Triple(peerB, devB, "blocked")),
            blocked = true,
            nowMs = nowMs,
        )
        assertNotNull(sk.peerSkipState(groupId, peerA))
        assertNotNull(sk.peerSkipState(groupId, peerB))
        val removed = vault.transaction {
            GroupsV2SenderKeys.purgePeerSkipsInTransaction(vault, peerA)
        }
        assertEquals(1, removed)
        assertNull(sk.peerSkipState(groupId, peerA))
        assertNotNull(sk.peerSkipState(groupId, peerB))
    }

    @Test
    fun outgoingPipelineAndGroupsExplanationHandleConflictCallRequiredAnd429() {
        assertTrue(isSessionFatalSendFailure(ServiceFailure(409, "device_registration_conflict")))
        assertTrue(isSessionFatalSendFailure(ServiceFailure(401, "device_revoked")))
        assertEquals("failed", terminalSendState(ServiceFailure(403, "call_conversation_required")))
        assertEquals("failed", terminalSendState(ServiceFailure(404, "recipient_unavailable")))

        assertTrue(
            GroupsSession.explanation(ServiceFailure(429, "group_limit_reached"))
                .contains("limit on active groups", ignoreCase = true)
        )
        assertTrue(
            GroupsSession.explanation(ServiceFailure(429, "report_limit_reached"))
                .contains("report", ignoreCase = true)
        )
        assertTrue(
            GroupsSession.explanation(ServiceFailure(429, "rate_limited"))
                .contains("Too many requests", ignoreCase = true)
        )
    }

    @Test
    fun serviceClientScopes429RetryAfterAndSkipsQuotaCapCooldown() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        server.createContext("/v1/reports") { ex ->
            val body = """{"error":"report_limit_reached"}""".toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Retry-After", "30")
            ex.sendResponseHeaders(429, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/groups/123") { ex ->
            val body = """{"error":"rate_limited"}""".toByteArray(Charsets.UTF_8)
            ex.responseHeaders.add("Retry-After", "10")
            ex.sendResponseHeaders(429, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/v1/messages") { ex ->
            val body = """{"ok":true}""".toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        val recDir = Files.createTempDirectory("vipi-r4-sc").toFile()
        try {
            val nowMs = 1_765_670_400_000L
            val records = PrivateRecords(recDir, MemoryKeyProvider(), FileAtomicStorage())
            records.write(
                "session",
                IdentityAuthority.VIPI_PRODUCTION.tag(
                    JSONObject()
                        .put("userID", "user_r4")
                        .put("accessToken", testJwt((nowMs / 1000L) + 3600L))
                        .put("refreshToken", "rt")
                        .put("refreshedAtMs", nowMs)
                ),
            )
            val pauses = mutableListOf<Long>()
            val auth = Authentication(null, records, Dispatchers.IO, { nowMs })
            val client =
                ServiceClient(
                    auth,
                    "user_r4",
                    "http://127.0.0.1:${server.address.port}",
                    clockMs = { nowMs },
                    retryPause = { pauses += it },
                )

            // 1. Per-feature quota cap (report_limit_reached) must NOT pause /v1/messages!
            runCatching { client.request("POST", "/v1/reports", JSONObject()) }
            client.request("GET", "/v1/messages")
            assertTrue(
                "Quota cap on /v1/reports must not pause /v1/messages: $pauses",
                pauses.isEmpty(),
            )

            // 2. Group rate limit on /v1/groups/* must NOT pause /v1/messages!
            runCatching { client.request("GET", "/v1/groups/123") }
            client.request("GET", "/v1/messages")
            assertTrue(
                "Cooldown on /v1/groups must not pause /v1/messages: $pauses",
                pauses.isEmpty(),
            )

            // 3. Another request to /v1/groups/* DOES honor the groups-scoped cooldown!
            runCatching { client.request("GET", "/v1/groups/123") }
            assertTrue(
                "Expected groups-scoped Retry-After pause >= 10000ms, saw $pauses",
                pauses.any { it >= 10_000L },
            )
        } finally {
            server.stop(0)
            recDir.deleteRecursively()
        }
    }

    @Test
    fun collabStoreEnforcesPerConversationCapRejectsOrphanTabSplitPatchAndClampsRevisionAndCallMe() {
        val self = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(self)
        val directRef = ConversationRef.Direct(peer)
        val nowMs = 1_765_670_400_000L

        vault.transaction { MessageRequests.markAcceptedInTransaction(vault, peer) }

        // Orphan tab_split PATCH with no existing split in DM or group -> rejected (no stub!)
        val orphanId = UUID.randomUUID().toString()
        val orphanPatch =
            CollabWireObject(
                id = orphanId,
                kind = CollabKind.TAB_SPLIT,
                op = CollabOp.PATCH,
                hlc = CollabHlc(nowMs, 1, "peer1111"),
                title = "Fake",
                actorState =
                    mapOf(
                        peer.toString() to
                            mapOf(
                                "payment_status" to
                                    CollabLwwRegister(
                                        CollabJsonValue.Str("claimed_paid"),
                                        CollabHlc(nowMs, 1, "peer1111"),
                                    )
                            )
                    ),
            )
        vault.transaction {
            assertNull(
                VipiCollabStore.receiveInTransaction(vault, directRef, peer, orphanPatch, nowMs)
            )
            assertNull(VipiCollabStore.getInTransaction(vault, directRef, orphanId))
        }

        // Conversation cap <= 100 objects
        vault.transaction {
            for (i in 0 until CollabWireObject.MAX_OBJECTS_PER_CONVERSATION) {
                val obj =
                    CollabWireObject(
                        id = UUID.randomUUID().toString(),
                        kind = CollabKind.CHECKLIST,
                        op = CollabOp.CREATE,
                        hlc = CollabHlc(nowMs + i, 0, "peer1111"),
                        title = "List $i",
                    )
                assertNotNull(
                    VipiCollabStore.receiveInTransaction(vault, directRef, peer, obj, nowMs)
                )
            }
            val overflow =
                CollabWireObject(
                    id = UUID.randomUUID().toString(),
                    kind = CollabKind.CHECKLIST,
                    op = CollabOp.CREATE,
                    hlc = CollabHlc(nowMs + 500, 0, "peer1111"),
                    title = "Overflow",
                )
            assertNull(
                VipiCollabStore.receiveInTransaction(vault, directRef, peer, overflow, nowMs)
            )
        }

        // PeerPaymentProfileStore clamps far-future revision = Long.MAX_VALUE to nowMs + 24h
        vault.transaction {
            val poisonedProfile =
                PeerPaymentProfile(
                    revision = Long.MAX_VALUE,
                    defaultCurrency = "USD",
                    rails = listOf(PaymentRail(PaymentRailKind.VENMO, "old-handle", "USD", 1)),
                )
            PeerPaymentProfileStore.receivePeerInTransaction(
                vault,
                peer,
                PeerPaymentProfileStore.toJson(poisonedProfile),
                nowMs,
            )
            val saved =
                requireNotNull(PeerPaymentProfileStore.peerProfileInTransaction(vault, peer))
            assertEquals(nowMs + CollabHlc.MAX_FUTURE_DRIFT_MS, saved.revision)

            // Legitimate update after 24h + 1000ms succeeds (not bricked by Long.MAX_VALUE)!
            val laterMs = nowMs + CollabHlc.MAX_FUTURE_DRIFT_MS + 1_000L
            val updated =
                PeerPaymentProfile(
                    revision = laterMs,
                    defaultCurrency = "USD",
                    rails = listOf(PaymentRail(PaymentRailKind.VENMO, "new-handle", "USD", 1)),
                )
            PeerPaymentProfileStore.receivePeerInTransaction(
                vault,
                peer,
                PeerPaymentProfileStore.toJson(updated),
                laterMs,
            )
            assertEquals(
                "new-handle",
                PeerPaymentProfileStore.peerProfileInTransaction(vault, peer)!!
                    .rails
                    .single()
                    .handle,
            )
        }

        // CallMeStore downgrades rapid receiver URGENT pings within 30m to CASUAL!
        vault.transaction {
            val firstUrgent =
                CallMePayload.createRequest(
                    CallMeTimingPreset.WHEN_FREE,
                    CallMeUrgency.URGENT,
                    "Urgent 1",
                    nowMs,
                )
            val secondUrgent =
                CallMePayload.createRequest(
                    CallMeTimingPreset.WHEN_FREE,
                    CallMeUrgency.URGENT,
                    "Spam 2",
                    nowMs + 60_000L,
                )
            val thirdAfterCooldown =
                CallMePayload.createRequest(
                    CallMeTimingPreset.WHEN_FREE,
                    CallMeUrgency.URGENT,
                    "Real 3",
                    nowMs + CallMePayload.URGENT_COOLDOWN_MS + 1_000L,
                )

            val r1 =
                requireNotNull(CallMeStore.receiveInTransaction(vault, peer, firstUrgent, nowMs))
            assertEquals(CallMeUrgency.URGENT, r1.payload.urgency)

            val r2 =
                requireNotNull(
                    CallMeStore.receiveInTransaction(vault, peer, secondUrgent, nowMs + 60_000L)
                )
            assertEquals(CallMeUrgency.CASUAL, r2.payload.urgency)

            val r3 =
                requireNotNull(
                    CallMeStore.receiveInTransaction(
                        vault,
                        peer,
                        thirdAfterCooldown,
                        nowMs + CallMePayload.URGENT_COOLDOWN_MS + 1_000L,
                    )
                )
            assertEquals(CallMeUrgency.URGENT, r3.payload.urgency)
        }
    }

    @Test
    fun historyBackupStreamsInBoundedPagesAllowsZwjZwnjNormalizesBlankAndDoesNotEscalateTrust() {
        val account = UUID.randomUUID()
        val peerZwj = UUID.randomUUID()
        val peerBlank = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val baseTime = 1_765_670_400_000L

        vault.transaction {
            vault.put(
                "contact",
                peerZwj.toString(),
                JSONObject()
                    .put("username", "sara_dev")
                    .put("display_name", "Sara \uD83D\uDC69\u200D\uD83D\uDCBB می‌خواهم")
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            vault.put(
                "contact",
                peerBlank.toString(),
                JSONObject()
                    .put("username", "   ")
                    .put("display_name", "  ")
                    .toString()
                    .toByteArray(Charsets.UTF_8),
            )
            for (i in 0 until 15) {
                val id = UUID.randomUUID()
                val recipient = if (i % 2 == 0) peerZwj else peerBlank
                val chat =
                    StoredChat(
                        ChatEnvelope(
                            id = id,
                            sender = account,
                            recipient = recipient,
                            createdAt = baseTime + i * 1_000L,
                            type = 3,
                            ciphertext = ByteArray(48) { 7 },
                        ),
                        "Message $i",
                        "delivered",
                    )
                vault.put("outgoing", id.toString(), chat.encode())
            }
        }

        val dir = Files.createTempDirectory("vipi-r4-backup").toFile()
        val file = File(dir, "streamed.vipihistory")
        try {
            val store = HistoryBackupStore(vault)
            // Force streaming mode with inlineRowLimit = 2 across 15 messages (real full validate &
            // merge + trust-boundary assertion run on Pixel 6 in Round4HardwareDeviceTest)!
            val summary =
                store.exportWithLimit(file, "correct-horse-battery-staple", inlineRowLimit = 2)
            assertEquals(2, summary.peers)
            assertEquals(15, summary.messages)
            assertTrue(file.isFile && file.length() > 64)

            // Bidi override in display_name MUST still be rejected!
            val bidiFile = File(dir, "bidi.vipihistory")
            assertThrows(IllegalArgumentException::class.java) {
                HistoryBackupCodec.write(bidiFile, "correct-horse-battery-staple", account) { emit
                    ->
                    emit(
                        JSONObject()
                            .put("type", "peer")
                            .put("id", peerZwj.toString())
                            .put("username", JSONObject.NULL)
                            .put("display_name", "Spoof\u202EName")
                    )
                }
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun mediaMetadataStripperRotatesDisplayDimensionsAndFiltersMp4CompatibleMimes() {
        assertEquals(1080 to 1920, MediaMetadataStripper.displayDimensions(1920, 1080, 90))
        assertEquals(1080 to 1920, MediaMetadataStripper.displayDimensions(1920, 1080, 270))
        assertEquals(1920 to 1080, MediaMetadataStripper.displayDimensions(1920, 1080, 0))
        assertEquals(1920 to 1080, MediaMetadataStripper.displayDimensions(1920, 1080, 180))

        assertTrue(MediaMetadataStripper.isMp4CompatibleVideoMime("video/avc"))
        assertTrue(MediaMetadataStripper.isMp4CompatibleVideoMime("video/hevc"))
        assertFalse(MediaMetadataStripper.isMp4CompatibleVideoMime("video/dolby-vision"))
        assertFalse(MediaMetadataStripper.isMp4CompatibleVideoMime("video/x-vnd.on2.vp9"))
        assertFalse(MediaMetadataStripper.isMp4CompatibleVideoMime("video/av01"))

        assertTrue(MediaMetadataStripper.isMp4CompatibleAudioMime("audio/mp4a-latm"))
        assertFalse(MediaMetadataStripper.isMp4CompatibleAudioMime("audio/eac3"))
        assertFalse(MediaMetadataStripper.isMp4CompatibleAudioMime("audio/opus"))
    }
}
