package co.fallsoft.vipi.groups

import co.fallsoft.vipi.TestVaultStore
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.ServiceFailure
import java.time.Instant
import java.util.Base64
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsV2UnitTest {

    private data class RecordedCall(
        val method: String,
        val path: String,
        val body: JSONObject?,
        val query: Map<String, String>,
    )

    private class RecordingTransport(private val responder: (RecordedCall) -> JSONObject) :
        ChatTransport {
        val calls = mutableListOf<RecordedCall>()

        override suspend fun request(
            method: String,
            path: String,
            body: JSONObject?,
            device: DeviceCredential?,
            query: Map<String, String>,
        ): JSONObject {
            val call = RecordedCall(method, path, body, query)
            calls += call
            return responder(call)
        }
    }

    private fun testDevice() = DeviceCredential(UUID.randomUUID(), "secret-token")

    private fun member(
        id: UUID = UUID.randomUUID(),
        role: GroupRole = GroupRole.MEMBER,
        device: UUID? = UUID.randomUUID(),
    ) =
        GroupMember(
            id = id,
            name = "Member-${id.toString().take(6)}",
            username = "m_${id.toString().take(6)}",
            role = role,
            joinedEpoch = 1,
            device = device,
        )

    private fun snapshot(
        id: UUID = UUID.randomUUID(),
        members: List<GroupMember>,
        epoch: Int = 1,
        protocolVersion: Int = 2,
        maxMembers: Int = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
        isCompactSummary: Boolean = false,
        memberCount: Int = members.size,
        pushLevel: GroupPushLevel = GroupsV2Policy.behaviorFor(memberCount).defaultPushLevel,
        broadcastSeq: Long = 0L,
        lastAckedSeq: Long = 0L,
    ) =
        GroupSnapshot(
            id = id,
            title = "Study Room",
            epoch = epoch,
            state = "active",
            members = members,
            invitations = emptyList(),
            protocolVersion = protocolVersion,
            maxMembers = maxMembers,
            memberCount = memberCount,
            broadcastSeq = broadcastSeq,
            lastAckedSeq = lastAckedSeq,
            pushLevel = pushLevel,
            isCompactSummary = isCompactSummary,
        )

    @Test
    fun largeRoomPolicyGuardBoundariesMatchCorePolicy() {
        val owner = member(role = GroupRole.OWNER)
        val group16 = snapshot(members = listOf(owner) + List(15) { member() })
        val group17 = snapshot(members = listOf(owner) + List(16) { member() })
        val group25 = snapshot(members = listOf(owner) + List(24) { member() })
        val group26 = snapshot(members = listOf(owner) + List(25) { member() })
        val group250 = snapshot(members = listOf(owner) + List(249) { member() })

        // <= 16: full interactive behavior
        assertTrue(GroupsV2LargeRoomGuard.allowsContinuousTtsAutoplay(group16))
        assertTrue(GroupsV2LargeRoomGuard.allowsPaymentProfileBroadcast(group16))
        assertTrue(GroupsV2LargeRoomGuard.behavior(group16).ringAllOnVoiceCall)
        assertTrue(GroupsV2LargeRoomGuard.allowsPerMemberReadReceipts(group16))
        assertTrue(GroupsV2LargeRoomGuard.allowsPerMemberDeliveryReceipts(group16))
        assertTrue(GroupsV2LargeRoomGuard.allowsTypingIndicators(group16))
        assertFalse(GroupsV2LargeRoomGuard.requiresThumbnailFirstMedia(group16))
        assertEquals(GroupPushLevel.ALL, GroupsV2LargeRoomGuard.behavior(group16).defaultPushLevel)

        // 17: continuous TTS autoplay, ring-all calls & PaymentProfile broadcast turn off; receipts
        // stay on
        assertFalse(GroupsV2LargeRoomGuard.allowsContinuousTtsAutoplay(group17))
        assertFalse(GroupsV2LargeRoomGuard.allowsPaymentProfileBroadcast(group17))
        assertFalse(GroupsV2LargeRoomGuard.behavior(group17).ringAllOnVoiceCall)
        assertTrue(GroupsV2LargeRoomGuard.allowsPerMemberReadReceipts(group17))

        // 25: still standard small-room receipts/typing/push
        assertTrue(GroupsV2LargeRoomGuard.allowsPerMemberReadReceipts(group25))
        assertTrue(GroupsV2LargeRoomGuard.allowsPerMemberDeliveryReceipts(group25))
        assertTrue(GroupsV2LargeRoomGuard.allowsTypingIndicators(group25))
        assertFalse(GroupsV2LargeRoomGuard.requiresThumbnailFirstMedia(group25))
        assertEquals(GroupPushLevel.ALL, GroupsV2LargeRoomGuard.behavior(group25).defaultPushLevel)

        // 26 & 250: large-room mode active
        for (large in listOf(group26, group250)) {
            assertFalse(GroupsV2LargeRoomGuard.allowsPerMemberReadReceipts(large))
            assertFalse(GroupsV2LargeRoomGuard.allowsPerMemberDeliveryReceipts(large))
            assertFalse(GroupsV2LargeRoomGuard.allowsTypingIndicators(large))
            assertTrue(GroupsV2LargeRoomGuard.requiresThumbnailFirstMedia(large))
            assertEquals(
                GroupPushLevel.MENTIONS,
                GroupsV2LargeRoomGuard.behavior(large).defaultPushLevel,
            )
            assertEquals(
                minOf(large.effectiveMemberCount, 32),
                GroupsV2LargeRoomGuard.maxTabSplitParticipants(large),
            )
            assertEquals(500, GroupsV2LargeRoomGuard.maxPollOrRsvpActors())
        }
        assertEquals(32, GroupsV2LargeRoomGuard.maxTabSplitParticipants(group250))

        // Member caps: v1 = 16, v2 = 250 (hard cap 500)
        assertEquals(16, GroupsUpgrade.maximumPeople)
        assertEquals(16, GroupsUpgrade.maximumPeopleFor(1))
        assertEquals(250, GroupsUpgrade.maximumPeopleFor(2))
        assertEquals(500, GroupsUpgrade.maximumPeopleHardCap)

        // GroupSelection supports 249 invitees + creator = 250 in v2 and rejects 250th invitee
        val creator = UUID.randomUUID()
        var selected = emptySet<UUID>()
        repeat(249) {
            selected = GroupSelection.toggle(UUID.randomUUID(), selected, creator, maxMembers = 250)
        }
        assertEquals(249, selected.size)
        assertThrows(IllegalArgumentException::class.java) {
            GroupSelection.toggle(UUID.randomUUID(), selected, creator, maxMembers = 250)
        }
    }

    @Test
    fun protocolHeaderAdvertisementCoversV2EndpointsAndNegotiatedInbox() {
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/groups"))
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/groups/${UUID.randomUUID()}/broadcast"))
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/groups/${UUID.randomUUID()}/skdm"))
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/devices"))
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/devices/${UUID.randomUUID()}"))
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/keys"))
        assertTrue(GroupInboxProtocol.advertisesV2("/v1/keys/claim"))
        assertFalse(GroupInboxProtocol.advertisesV2("/v1/health"))
        assertFalse(GroupInboxProtocol.advertisesV2("/v1/messages/pending"))
        assertTrue(GroupInboxProtocol.supports("GET", "/v1/messages/pending"))
    }

    @Test
    fun groupsV2ApiSerializesAndParsesAllRoutesV2Endpoints() = runBlocking {
        val groupId = UUID.randomUUID()
        val peer1 = UUID.randomUUID()
        val peer2 = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val attId = UUID.randomUUID()
        val joinReqId = UUID.randomUUID()
        val reqId = UUID.randomUUID()
        val device = testDevice()
        val nowIso = "2026-12-15T07:00:00Z"
        val expIso = "2027-01-14T07:00:00Z"
        val ciphertext = ByteArray(96) { (it + 7).toByte() }
        val ciphertextB64 = Base64.getEncoder().encodeToString(ciphertext)

        val transport = RecordingTransport { call ->
            when {
                call.method == "POST" && call.path == "/v1/groups/$groupId/keys/claim" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put(
                            "bundles",
                            JSONArray()
                                .put(
                                    JSONObject()
                                        .put("user_id", peer1.toString())
                                        .put("one_time", false)
                                        .put(
                                            "last_resort_kem",
                                            JSONObject()
                                                .put("key_id", 1_000_000_001)
                                                .put("public_key", "AAAA")
                                                .put("signature", "BBBB"),
                                        )
                                ),
                        )
                        .put(
                            "skipped",
                            JSONArray()
                                .put(
                                    JSONObject()
                                        .put("user_id", peer2.toString())
                                        .put("reason", "blocked")
                                ),
                        )
                call.method == "POST" && call.path == "/v1/groups/$groupId/broadcast" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put("seq", 42L)
                        .put("message_id", msgId.toString())
                        .put("epoch", 5)
                        .put("kind", "message")
                        .put("created_at", nowIso)
                        .put("expires_at", expIso)
                        .put("admitted", true)
                call.method == "GET" && call.path == "/v1/groups/$groupId/broadcast" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put("latest_seq", 42L)
                        .put("joined_seq", 1L)
                        .put("last_acked_seq", 41L)
                        .put("has_more", false)
                        .put(
                            "messages",
                            JSONArray()
                                .put(
                                    JSONObject()
                                        .put("seq", 42L)
                                        .put("message_id", msgId.toString())
                                        .put("sender_id", peer1.toString())
                                        .put("sender_device_id", device.id.toString())
                                        .put("epoch", 5)
                                        .put("kind", "message")
                                        .put("cipher_type", 7)
                                        .put("ciphertext", ciphertextB64)
                                        .put("attachment_ids", JSONArray().put(attId.toString()))
                                        .put("silent", true)
                                        .put("created_at", nowIso)
                                        .put("expires_at", expIso)
                                ),
                        )
                call.method == "POST" && call.path == "/v1/groups/$groupId/broadcast/ack" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put("last_acked_seq", 42L)
                        .put("latest_seq", 42L)
                call.method == "PUT" && call.path == "/v1/groups/$groupId/push-level" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put("push_level", call.body!!.getString("push_level"))
                call.method == "POST" && call.path == "/v1/groups/$groupId/skdm" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put("epoch", 5)
                        .put("delivered", JSONArray().put(peer1.toString()))
                        .put("skipped_blocked", JSONArray().put(peer2.toString()))
                        .put("skipped_stale_device", JSONArray())
                call.method == "POST" && call.path == "/v1/groups/$groupId/skdm-request" ->
                    JSONObject()
                        .put("group_id", groupId.toString())
                        .put("requester_id", peer2.toString())
                        .put("requester_device_id", device.id.toString())
                        .put("notified", JSONArray().put(peer1.toString()))
                        .put("skipped", JSONArray())
                call.method == "POST" && call.path == "/v1/groups/$groupId/upgrade-v2" ->
                    groupSnapshotJson(
                        groupId,
                        epoch = 6,
                        protocolVersion = 2,
                        members = listOf(peer1, peer2),
                    )
                call.method == "POST" && call.path == "/v1/groups/$groupId/join-requests/approve" ->
                    groupSnapshotJson(
                        groupId,
                        epoch = 7,
                        protocolVersion = 2,
                        members = listOf(peer1, peer2),
                    )
                call.method == "POST" &&
                    call.path == "/v1/groups/$groupId/join-requests/$joinReqId/decline" ->
                    JSONObject().put("declined", true).put("epoch", 8)
                call.method == "GET" && call.path == "/v1/groups/$groupId" ->
                    if (call.query["since_epoch"] == "7") {
                        JSONObject()
                            .put("id", groupId.toString())
                            .put("unchanged", true)
                            .put("epoch", 7)
                            .put("protocol_version", 2)
                            .put("broadcast_seq", 42L)
                            .put("last_acked_seq", 42L)
                            .put("push_level", "mentions")
                            .put("member_count", 120)
                    } else {
                        groupSnapshotJson(
                            groupId,
                            epoch = 8,
                            protocolVersion = 2,
                            members = listOf(peer1, peer2),
                        )
                    }
                else -> error("Unexpected route: ${call.method} ${call.path}")
            }
        }

        val v2 = GroupsV2Api(transport, device)

        // 1. Batch key claim (with last_resort_kem + non-blocking skipped)
        val claimed = v2.claimGroupKeys(groupId, listOf(peer1 to reqId, peer2 to UUID.randomUUID()))
        assertEquals(1, claimed.bundles.size)
        assertFalse(claimed.bundles.single().getBoolean("one_time"))
        assertEquals(
            1_000_000_001,
            claimed.bundles.single().getJSONObject("last_resort_kem").getInt("key_id"),
        )
        assertEquals(listOf(GroupKeyClaimSkipped(peer2, "blocked")), claimed.skipped)

        // 2. Single-ciphertext broadcast send (with attachment_ids + mention_user_ids + silent)
        val receipt =
            v2.sendBroadcast(
                groupId,
                BroadcastSendRequest(
                    messageId = msgId,
                    expectedEpoch = 5,
                    kind = "message",
                    ciphertext = ciphertext,
                    attachmentIds = listOf(attId),
                    mentionUserIds = listOf(peer1),
                    silent = true,
                ),
            )
        assertEquals(42L, receipt.seq)
        assertTrue(receipt.admitted)
        val sendBody = transport.calls.last().body!!
        assertEquals(7, sendBody.getInt("cipher_type"))
        assertEquals(ciphertextB64, sendBody.getString("ciphertext"))
        assertEquals(
            attId.toString().lowercase(Locale.ROOT),
            sendBody.getJSONArray("attachment_ids").getString(0),
        )
        assertEquals(
            peer1.toString().lowercase(Locale.ROOT),
            sendBody.getJSONArray("mention_user_ids").getString(0),
        )

        // 3. Paginated broadcast fetch & ACK
        val page = v2.fetchBroadcast(groupId, afterSeq = 41L, limit = 100)
        assertEquals(1, page.messages.size)
        assertEquals(42L, page.messages.single().seq)
        assertEquals(listOf(attId), page.messages.single().attachmentIds)
        assertEquals("41", transport.calls.last().query["after_seq"])
        assertEquals("100", transport.calls.last().query["limit"])

        val ack = v2.ackBroadcast(groupId, 42L)
        assertEquals(42L, ack.lastAckedSeq)
        assertEquals(42L, transport.calls.last().body!!.getLong("seq"))

        // 4. Push level
        assertEquals(GroupPushLevel.MENTIONS, v2.setPushLevel(groupId, GroupPushLevel.MENTIONS))
        assertEquals("mentions", transport.calls.last().body!!.getString("push_level"))
        assertEquals(GroupPushLevel.MUTED, v2.setPushLevel(groupId, GroupPushLevel.MUTED))

        // 5. Batch SKDM & skdm-request
        val skdmRes =
            v2.sendSkdmBatch(
                groupId = groupId,
                epoch = 5,
                envelopes = listOf(JSONObject().put("id", UUID.randomUUID().toString())),
            )
        assertEquals(listOf(peer1), skdmRes.delivered)
        assertEquals(listOf(peer2), skdmRes.skippedBlocked)

        val skdmReqRes = v2.requestSkdm(groupId, listOf(peer1, peer1))
        assertEquals(listOf(peer1), skdmReqRes.notified)
        assertEquals(1, transport.calls.last().body!!.getJSONArray("sender_user_ids").length())

        // 6. Upgrade v1 -> v2
        val upgraded = v2.upgradeToV2(groupId)
        assertEquals(2, upgraded.protocolVersion)
        assertEquals(6, upgraded.epoch)

        // 7. Batch join-request approve & decline
        val approved = v2.approveJoinRequests(groupId, reqId, 6, listOf(joinReqId))
        assertEquals(7, approved.epoch)
        val declinedEpoch = v2.declineJoinRequest(groupId, joinReqId, UUID.randomUUID(), 7)
        assertEquals(8, declinedEpoch)

        // 8. Delta roster sync: unchanged vs full
        val unchanged = v2.detailDelta(groupId, sinceEpoch = 7)
        assertTrue(unchanged is GroupDetailDeltaResult.Unchanged)
        unchanged as GroupDetailDeltaResult.Unchanged
        assertEquals(120, unchanged.memberCount)
        assertEquals(GroupPushLevel.MENTIONS, unchanged.pushLevel)

        val full = v2.detailDelta(groupId, sinceEpoch = 6)
        assertTrue(full is GroupDetailDeltaResult.Full)
        assertEquals(8, (full as GroupDetailDeltaResult.Full).snapshot.epoch)
    }

    @Test
    fun inviteLinkInstantJoinAndPendingApprovalWireRoundTrip() = runBlocking {
        val groupId = UUID.randomUUID()
        val reqId = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val device = testDevice()
        var pendingMode = true

        val transport = RecordingTransport { call ->
            when {
                call.method == "POST" && call.path == "/v1/groups/$groupId/invite-links" ->
                    JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("group_id", groupId.toString())
                        .put("created_by", ownerId.toString())
                        .put("created_at", "2026-12-15T07:00:00Z")
                        .put("expires_at", "2026-12-22T07:00:00Z")
                        .put("use_count", 0)
                        .put("instant_join", call.body!!.getBoolean("instant_join"))
                call.method == "POST" && call.path == "/v1/groups/invite-links/join" ->
                    if (pendingMode) {
                        JSONObject()
                            .put("status", "pending_approval")
                            .put("group_id", groupId.toString())
                            .put("request_id", reqId.toString())
                    } else {
                        groupSnapshotJson(
                            groupId,
                            epoch = 3,
                            protocolVersion = 2,
                            members = listOf(ownerId),
                        )
                    }
                else -> error("Unexpected ${call.method} ${call.path}")
            }
        }

        val api = GroupsAPI(transport, device)
        val link =
            api.createInviteLink(
                group = groupId,
                claimTokenHash = "sha256-hash-hex",
                encryptedPreview = null,
                instantJoin = true,
            )
        assertTrue(link.instantJoin)
        assertTrue(transport.calls.last().body!!.getBoolean("instant_join"))

        val pending = api.joinInviteLinkV2("tok-instant-123", UUID.randomUUID())
        assertTrue(pending is GroupInviteLinkJoinResult.PendingApproval)
        pending as GroupInviteLinkJoinResult.PendingApproval
        assertEquals(groupId, pending.groupId)
        assertEquals(reqId, pending.requestId)

        pendingMode = false
        val joined = api.joinInviteLinkV2("tok-instant-123", UUID.randomUUID())
        assertTrue(joined is GroupInviteLinkJoinResult.Joined)
        assertEquals(2, (joined as GroupInviteLinkJoinResult.Joined).snapshot.protocolVersion)
    }

    @Test
    fun compactSummaryMergesWithoutWipingCachedFullRosterInGroupsStore() {
        val vault = TestVaultStore()
        val store = GroupsStore(vault)
        val groupId = UUID.randomUUID()
        val members = listOf(member(role = GroupRole.OWNER), member(), member())
        val full =
            snapshot(
                id = groupId,
                members = members,
                epoch = 4,
                protocolVersion = 2,
                broadcastSeq = 10L,
                lastAckedSeq = 9L,
                pushLevel = GroupPushLevel.ALL,
            )
        store.save(full)

        // Parse compact GET /v1/groups summary (no "members" key on wire!)
        val compactWire =
            JSONObject()
                .put("id", groupId.toString())
                .put("title", "Study Room")
                .put("epoch", 4)
                .put("state", "active")
                .put("protocol_version", 2)
                .put("max_members", 250)
                .put("member_count", 3)
                .put("broadcast_seq", 15L)
                .put("last_acked_seq", 12L)
                .put("push_level", "mentions")
        val compactParsed = GroupSnapshot.parse(compactWire)
        assertTrue(compactParsed.isCompactSummary)
        assertTrue(compactParsed.members.isEmpty())
        assertEquals(3, compactParsed.effectiveMemberCount)

        // Saving compact summary at equal epoch preserves cached members while updating counters
        store.save(compactParsed)
        val merged = store.snapshots().single()
        assertFalse(merged.isCompactSummary)
        assertEquals(3, merged.members.size)
        assertEquals(15L, merged.broadcastSeq)
        assertEquals(12L, merged.lastAckedSeq)
        assertEquals(GroupPushLevel.MENTIONS, merged.pushLevel)
    }

    @Test
    fun senderKeyRotationPolicyTriggersOnRemoveCountAgeAndDeviceReplace() {
        val created = 1_700_000_000_000L

        // Fresh key: no rotation
        val healthy =
            SenderKeyRotationPolicy.evaluate(
                SenderKeyRotationState(
                    keyGeneration = 1,
                    serverKeyGeneration = 1,
                    createdAtMs = created,
                    messagesSent = 100,
                    memberRemovedSinceLastSend = false,
                    deviceReplaced = false,
                ),
                nowMs = created + 60_000L,
            )
        assertFalse(healthy.mustRotate)

        // Member removed: mandatory immediate rotation
        val onRemove =
            SenderKeyRotationPolicy.evaluate(
                SenderKeyRotationState(
                    keyGeneration = 1,
                    serverKeyGeneration = 1,
                    createdAtMs = created,
                    messagesSent = 1,
                    memberRemovedSinceLastSend = true,
                    deviceReplaced = false,
                ),
                nowMs = created + 1_000L,
            )
        assertTrue(onRemove.mustRotate)
        assertTrue(SenderKeyRotationReason.MEMBER_REMOVED in onRemove.reasons)

        // 2,000 messages threshold
        val onCount =
            SenderKeyRotationPolicy.evaluate(
                SenderKeyRotationState(
                    keyGeneration = 1,
                    serverKeyGeneration = 1,
                    createdAtMs = created,
                    messagesSent = 2_000,
                    memberRemovedSinceLastSend = false,
                    deviceReplaced = false,
                ),
                nowMs = created + 1_000L,
            )
        assertTrue(onCount.mustRotate)
        assertTrue(SenderKeyRotationReason.MESSAGE_LIMIT_REACHED in onCount.reasons)

        // 7-day max age threshold
        val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L
        val onAge =
            SenderKeyRotationPolicy.evaluate(
                SenderKeyRotationState(
                    keyGeneration = 1,
                    serverKeyGeneration = 1,
                    createdAtMs = created,
                    messagesSent = 5,
                    memberRemovedSinceLastSend = false,
                    deviceReplaced = false,
                ),
                nowMs = created + sevenDaysMs,
            )
        assertTrue(onAge.mustRotate)
        assertTrue(SenderKeyRotationReason.KEY_AGE_EXPIRED in onAge.reasons)

        // Device replacement
        val onReplace =
            SenderKeyRotationPolicy.evaluate(
                SenderKeyRotationState(
                    keyGeneration = 1,
                    serverKeyGeneration = 1,
                    createdAtMs = created,
                    messagesSent = 5,
                    memberRemovedSinceLastSend = false,
                    deviceReplaced = true,
                ),
                nowMs = created + 1_000L,
            )
        assertTrue(onReplace.mustRotate)
        assertTrue(SenderKeyRotationReason.DEVICE_REPLACED in onReplace.reasons)

        // GroupSenderKeyMeta JSON round-trip preserves partial-skip delivered map
        val gid = UUID.randomUUID()
        val u1 = UUID.randomUUID()
        val d1 = UUID.randomUUID()
        val meta =
            GroupSenderKeyMeta(
                groupId = gid,
                keyGeneration = 3,
                createdAtMs = created,
                messagesSent = 47,
                distributedToDevices = mapOf(u1 to d1),
                needsRotation = false,
                hasLocalKey = true,
                lastRotationReason = SenderKeyRotationReason.MEMBER_REMOVED.wire,
            )
        assertEquals(meta, GroupSenderKeyMeta.parse(meta.json()))
    }

    @Test
    fun membershipCompactControlHashChainAnd250MemberBootstrapRoundTrip() {
        val groupId = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val otherIds = List(249) { UUID.randomUUID() }
        val localMemberId = otherIds.last()
        val vault = TestVaultStore(account = localMemberId)
        val membership = GroupsMembership(vault)
        val all250 =
            (listOf(GroupsV2Member(ownerId.toString().lowercase(Locale.ROOT), GroupsV2Role.OWNER)) +
                    otherIds.map {
                        GroupsV2Member(it.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER)
                    })
                .sortedBy { it.canonicalUserId }
        val hash250 =
            GroupsV2RosterHash.compute(groupId.toString().lowercase(Locale.ROOT), 10, 5, all250)
        val packet =
            BootstrapRosterPacket(
                groupId = groupId.toString().lowercase(Locale.ROOT),
                epoch = 10,
                revision = 5,
                keyGeneration = 2,
                maxMembers = 250,
                rosterHash = hash250,
                members = all250,
                titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 9 }),
            )
        val compressed = packet.encodeZlib()
        assertTrue(
            "250-member zlib bootstrap should stay compact (< 6 KB), was ${compressed.size}",
            compressed.size < 6_144,
        )

        val decodedPacket = BootstrapRosterPacket.decodeAndVerify(compressed)
        // Security invariant: an outsider whose account is absent from the roster MUST be rejected
        val outsiderVault = TestVaultStore(account = UUID.randomUUID())
        assertThrows(IllegalArgumentException::class.java) {
            outsiderVault.transaction {
                GroupsMembership(outsiderVault).bootstrapFromPacketInTransaction(decodedPacket)
            }
        }
        val bootstrapped = vault.transaction {
            membership.bootstrapFromPacketInTransaction(decodedPacket)
        }
        assertEquals(250, bootstrapped.members.size)
        assertEquals(5, bootstrapped.revision)
        assertNotNull(GroupTitleCrypto.loadRecord(groupId, vault))

        // Apply compact REMOVE control on the 250-member roster
        val removedUser = otherIds.first()
        val remaining249 = all250.filter {
            it.canonicalUserId != removedUser.toString().lowercase(Locale.ROOT)
        }
        val nextHash =
            GroupsV2RosterHash.compute(
                groupId.toString().lowercase(Locale.ROOT),
                11,
                6,
                remaining249,
            )
        val removeControl =
            CompactGroupControl(
                groupId = groupId.toString().lowercase(Locale.ROOT),
                action = CompactGroupControlAction.REMOVE,
                epoch = 11,
                fromRevision = 5,
                toRevision = 6,
                prevRosterHash = hash250,
                nextRosterHash = nextHash,
                delta =
                    CompactGroupControlDelta(
                        removed = listOf(removedUser.toString().lowercase(Locale.ROOT))
                    ),
                actorId = ownerId.toString().lowercase(Locale.ROOT),
                rotateSenderKey = true,
            )
        val encodedControlBytes = removeControl.toCanonicalJson().toByteArray(Charsets.UTF_8)
        assertTrue(
            "CompactGroupControl should stay < 512 B, was ${encodedControlBytes.size}",
            encodedControlBytes.size < 512,
        )

        val updated = vault.transaction {
            membership.applyCompactControlInTransaction(
                control = removeControl,
                group = groupId,
                currentEpoch = 10,
                authenticatedSender = ownerId,
                maxMembers = 250,
            )
        }
        assertEquals(249, updated.members.size)
        assertEquals(6, updated.revision)
        assertFalse(updated.contains(removedUser))
    }

    @Test
    fun skdmIncomingKindAndPreKeyScaleConstants() {
        val groupId = UUID.randomUUID()
        val senderId = UUID.randomUUID()
        val recipientId = UUID.randomUUID()
        val msgId = UUID.randomUUID()
        val wire =
            JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("sender_id", senderId.toString())
                .put("sender_device_id", UUID.randomUUID().toString())
                .put("recipient_id", recipientId.toString())
                .put("recipient_device_id", UUID.randomUUID().toString())
                .put("cipher_type", 2)
                .put("ciphertext", Base64.getEncoder().encodeToString(ByteArray(40) { 3 }))
                .put("created_at", Instant.ofEpochMilli(1_700_000_000_000L).toString())
                .put("group_id", groupId.toString())
                .put("group_epoch", 3)
                .put("group_message_id", msgId.toString())
                .put("group_kind", "skdm")
        val parsed = GroupIncoming.parse(wire, recipientId)
        assertEquals("skdm", parsed.kind)
        assertEquals(groupId, parsed.group)

        // PreKey scale constants matching backend 50/batch, 100 max batch, 500 pool
        assertEquals(50, SignalKeys.DEFAULT_PREKEY_BATCH)
        assertEquals(100, SignalKeys.MAX_PREKEY_BATCH)
        assertEquals(500, SignalKeys.MAX_PREKEY_POOL)
        assertEquals(1_000_000_000, SignalKeys.LAST_RESORT_KEM_ID_BASE)

        // All Groups v2 MessageVault kind identifiers MUST satisfy MessageVault's strict
        // [a-z-]{1,48}
        val kindRegex = Regex("[a-z-]{1,48}")
        for (kind in
            listOf(
                GroupsStore.GROUP_V2_CURSOR_KIND,
                GroupsV2SenderKeys.KIND_SK_META,
                GroupsV2SenderKeys.KIND_SK_PEER,
                GroupsV2SenderKeys.KIND_SKDM_ENVELOPE,
                GroupsV2SenderKeys.KIND_V2_QUARANTINE,
            )) {
            assertTrue("Vault kind '$kind' must match [a-z-]{1,48}", kind.matches(kindRegex))
        }
    }

    @Test
    fun collabStoreSupports300ActorPollWhileRejectingTamperedDigest() {
        val vault = TestVaultStore()
        val ref = ConversationRef.Group(UUID.randomUUID())
        val hlc = CollabHlc(epochMs = 1_700_000_000_000L, seq = 1, actor8 = "dev00001")
        val actors = LinkedHashMap<String, Map<String, CollabLwwRegister>>(300)
        repeat(300) { idx ->
            val actorId = "user-${idx.toString().padStart(3, '0')}"
            actors[actorId] =
                mapOf("vote" to CollabLwwRegister(CollabJsonValue.Str("opt_${idx % 3}"), hlc))
        }
        val poll =
            CollabWireObject(
                    version = CollabWireObject.VERSION,
                    id = UUID.randomUUID().toString(),
                    kind = CollabKind.DECISION,
                    op = CollabOp.SNAPSHOT,
                    hlc = hlc,
                    title = "Best meetup time?",
                    actorState = actors,
                )
                .withComputedDigest()

        val encoded = poll.encodeJson()
        val parsed = VipiCollabStore.parseJson(encoded)
        assertNotNull("300-actor poll must parse cleanly in Groups v2", parsed)
        assertEquals(300, parsed!!.actorState.size)
        assertEquals(poll.digest, parsed.digest)

        // Tampered digest must be rejected
        val tampered = encoded.replace("\"digest\":\"${poll.digest}\"", "\"digest\":\"deadbeef\"")
        assertNull(VipiCollabStore.parseJson(tampered))

        // Persist in vault and read back cleanly
        VipiCollabStore.applyLocal(vault, ref, parsed)
        val stored = VipiCollabStore.listForConversation(vault, ref).single()
        assertEquals(300, stored.actorState.size)
    }

    @Test
    fun upgradeV2GracefullyHandles409NotReady() = runBlocking {
        val groupId = UUID.randomUUID()
        val device = testDevice()
        val transport = RecordingTransport {
            throw ServiceFailure(409, "group_upgrade_not_ready")
        }
        val v2 = GroupsV2Api(transport, device)
        val result = runCatching { v2.upgradeToV2(groupId) }
        assertTrue(result.isFailure)
        assertEquals("group_upgrade_not_ready", (result.exceptionOrNull() as ServiceFailure).code)
    }

    private fun groupSnapshotJson(
        groupId: UUID,
        epoch: Int,
        protocolVersion: Int,
        members: List<UUID>,
    ): JSONObject =
        JSONObject()
            .put("id", groupId.toString())
            .put("title", "Study Room")
            .put("epoch", epoch)
            .put("state", "active")
            .put("protocol_version", protocolVersion)
            .put("max_members", 250)
            .put("member_count", members.size)
            .put("broadcast_seq", 0L)
            .put("last_acked_seq", 0L)
            .put("push_level", "all")
            .put(
                "members",
                JSONArray().apply {
                    members.forEachIndexed { idx, uid ->
                        put(
                            JSONObject()
                                .put("user_id", uid.toString())
                                .put("display_name", "User $idx")
                                .put("username", "user_$idx")
                                .put("role", if (idx == 0) "owner" else "member")
                                .put("joined_epoch", 1)
                                .put("device_id", UUID.randomUUID().toString())
                        )
                    }
                },
            )
            .put("invitations", JSONArray())
}
