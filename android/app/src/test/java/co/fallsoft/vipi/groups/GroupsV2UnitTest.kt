package co.fallsoft.vipi.groups

import co.fallsoft.vipi.TestVaultStore
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.CollabHlc
import co.fallsoft.vipi.chat.CollabJsonValue
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabLwwRegister
import co.fallsoft.vipi.chat.CollabOp
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.chat.VipiCollabStore
import co.fallsoft.vipi.crypto.SignalKeys
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.GroupInboxProtocol
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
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
            GroupsV2RosterHash.compute(groupId.toString().lowercase(Locale.ROOT), 5, all250)
        val serverSnap250 =
            snapshot(
                id = groupId,
                members =
                    listOf(member(id = ownerId, role = GroupRole.OWNER)) +
                        otherIds.map { member(id = it, role = GroupRole.MEMBER) },
                epoch = 10,
                protocolVersion = 2,
                maxMembers = 250,
            )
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
                GroupsMembership(outsiderVault)
                    .bootstrapFromPacketInTransaction(decodedPacket, ownerId, serverSnap250)
            }
        }
        val bootstrapped = vault.transaction {
            membership.bootstrapFromPacketInTransaction(decodedPacket, ownerId, serverSnap250)
        }
        assertEquals(250, bootstrapped.members.size)
        assertEquals(5, bootstrapped.revision)
        assertNotNull(GroupTitleCrypto.loadRecord(groupId, vault))

        // Apply compact REMOVE control on the 250-member roster even across server epoch bumps
        val removedUser = otherIds.first()
        val remaining249 = all250.filter {
            it.canonicalUserId != removedUser.toString().lowercase(Locale.ROOT)
        }
        val nextHash =
            GroupsV2RosterHash.compute(groupId.toString().lowercase(Locale.ROOT), 6, remaining249)
        val removeControl =
            CompactGroupControl(
                groupId = groupId.toString().lowercase(Locale.ROOT),
                action = CompactGroupControlAction.REMOVE,
                epoch = 14,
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
                currentEpoch = 14,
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
                GroupsMembership.KIND_APPROVED_EPOCH,
                GroupsV2SenderKeys.KIND_SK_META,
                GroupsV2SenderKeys.KIND_SK_COUNT,
                GroupsV2SenderKeys.KIND_SK_PEER,
                GroupsV2SenderKeys.KIND_SK_SKIP,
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

    private fun loadGroupsV2Vectors(): JSONObject {
        val candidates =
            listOf(
                File("../../qa/protocol/groups-v2-vectors-v1.json"),
                File("../qa/protocol/groups-v2-vectors-v1.json"),
                File("qa/protocol/groups-v2-vectors-v1.json"),
            )
        val file =
            candidates.firstOrNull { it.isFile }
                ?: error("Could not locate qa/protocol/groups-v2-vectors-v1.json")
        return JSONObject(file.readText(Charsets.UTF_8))
    }

    @Test
    fun canonicalSkdmAndBroadcastPayloadsMatchGoldenVectorsByteForByte() {
        val vectors = loadGroupsV2Vectors()

        // 1. SKDM wire vectors (P0-1A)
        val skdmVectors = vectors.getJSONObject("skdm_payload_vectors")
        assertEquals(GroupV2SKDMPayload.WIRE_KIND, GroupsV2SenderKeys.SKDM_PAYLOAD_KIND)
        assertEquals(skdmVectors.getString("wire_kind"), GroupsV2SenderKeys.SKDM_PAYLOAD_KIND)
        val validSkdms = skdmVectors.getJSONArray("valid_payloads")
        for (i in 0 until validSkdms.length()) {
            val vec = validSkdms.getJSONObject(i)
            val canonicalJson = vec.getString("canonical_json")
            val decoded = GroupV2SKDMPayload.decode(canonicalJson.toByteArray(Charsets.UTF_8))
            assertEquals(
                "SKDM vector '${vec.getString("name")}'",
                canonicalJson,
                decoded.encodeJson(),
            )
        }

        // 2. Broadcast wire vectors (P0-2A & P1-2A)
        val broadcastVectors = vectors.getJSONObject("broadcast_payload_vectors")
        assertEquals(broadcastVectors.getString("wire_kind"), GroupV2BroadcastPayload.WIRE_KIND)
        val validBroadcasts = broadcastVectors.getJSONArray("valid_payloads")
        val nowMs = 1_765_670_490_000L
        for (i in 0 until validBroadcasts.length()) {
            val vec = validBroadcasts.getJSONObject(i)
            val name = vec.getString("name")
            val canonicalJson = vec.getString("canonical_json")
            val expected = vec.getJSONObject("expected")
            val wire = GroupV2BroadcastPayload.decode(canonicalJson.toByteArray(Charsets.UTF_8))
            assertEquals("Broadcast vector '$name'", canonicalJson, wire.encodeJson())

            val groupId = UUID.fromString(expected.getString("group_id"))
            val senderId = UUID.fromString(expected.getString("sender_id"))
            val senderDeviceId = UUID.fromString(expected.getString("sender_device_id"))
            val messageId = UUID.fromString(expected.getString("message_id"))
            val epoch = expected.getInt("epoch")
            val createdAtMs = expected.getLong("created_at_ms")
            val snap =
                snapshot(
                    id = groupId,
                    members =
                        listOf(
                            member(id = senderId, role = GroupRole.OWNER, device = senderDeviceId)
                        ),
                    epoch = epoch,
                )
            val outerItem =
                BroadcastItem(
                    seq = (i + 1).toLong(),
                    messageId = messageId,
                    senderId = senderId,
                    senderDeviceId = senderDeviceId,
                    epoch = epoch,
                    kind = "message",
                    cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                    ciphertextB64 = "",
                    attachmentIds = emptyList(),
                    silent = false,
                    createdAtMs = createdAtMs,
                    expiresAt = "",
                )
            // Golden text vector round-trips byte-for-byte through app-level
            // GroupsV2BroadcastCodec.
            if (name == "minimal_text_message") {
                val decoded =
                    GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                        group = snap,
                        item = outerItem,
                        plaintext = canonicalJson.toByteArray(Charsets.UTF_8),
                        nowMs = nowMs,
                    )
                assertEquals(messageId, decoded.message.id)
                assertEquals(expected.getString("text"), decoded.message.text)
                assertEquals(
                    expected.getInt("membership_revision"),
                    decoded.message.membershipRevision,
                )
                assertEquals(createdAtMs, decoded.message.createdAt)

                val store = GroupsStore(TestVaultStore(account = senderId))
                val rebuilt =
                    GroupsV2BroadcastCodec.buildBroadcastPayload(
                        account = senderId,
                        deviceId = senderDeviceId,
                        store = store,
                        group = snap,
                        message = decoded.message,
                        approvedRevision = expected.getInt("membership_revision"),
                        nowMs = nowMs,
                    )
                assertEquals(
                    "Rebuilt '$name' must match golden vector",
                    canonicalJson,
                    rebuilt.encodeJson(),
                )
            }

            // Inner field binding rejection checks (P1-2A):
            if (name == "minimal_text_message") {
                assertThrows(IllegalArgumentException::class.java) {
                    GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                        group = snap,
                        item = outerItem.copy(senderId = UUID.randomUUID()),
                        plaintext = canonicalJson.toByteArray(Charsets.UTF_8),
                        nowMs = nowMs,
                    )
                }
                assertThrows(IllegalArgumentException::class.java) {
                    GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                        group = snap,
                        item = outerItem.copy(senderDeviceId = UUID.randomUUID()),
                        plaintext = canonicalJson.toByteArray(Charsets.UTF_8),
                        nowMs = nowMs,
                    )
                }
                assertThrows(IllegalArgumentException::class.java) {
                    GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                        group = snap,
                        item = outerItem.copy(messageId = UUID.randomUUID()),
                        plaintext = canonicalJson.toByteArray(Charsets.UTF_8),
                        nowMs = nowMs,
                    )
                }
                assertThrows(IllegalArgumentException::class.java) {
                    GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                        group = snap,
                        item = outerItem.copy(epoch = epoch + 1),
                        plaintext = canonicalJson.toByteArray(Charsets.UTF_8),
                        nowMs = nowMs,
                    )
                }
                assertThrows(IllegalArgumentException::class.java) {
                    GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                        group = snap,
                        item = outerItem,
                        plaintext = canonicalJson.toByteArray(Charsets.UTF_8),
                        nowMs = createdAtMs - 600_000L, // > 5 min in future
                    )
                }
            }
        }

        // 3. Invalid broadcast payload golden vectors must all fail GroupV2BroadcastPayload.decode
        val invalidBroadcasts = broadcastVectors.getJSONArray("invalid_payloads")
        for (i in 0 until invalidBroadcasts.length()) {
            val vec = invalidBroadcasts.getJSONObject(i)
            val rawJson = vec.getString("raw_json")
            assertThrows(IllegalArgumentException::class.java) {
                GroupV2BroadcastPayload.decode(rawJson.toByteArray(Charsets.UTF_8))
            }
        }

        // 4. Production AttachmentManifest single-object & multi-attachment array round-trip
        val attSender = UUID.randomUUID()
        val attDevice = UUID.randomUUID()
        val attGroup = UUID.randomUUID()
        val attSnap =
            snapshot(
                id = attGroup,
                members =
                    listOf(member(id = attSender, role = GroupRole.OWNER, device = attDevice)),
                epoch = 4,
            )
        val attStore = GroupsStore(TestVaultStore(account = attSender))
        val att1 =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.PHOTO,
                key = ByteArray(32) { it.toByte() },
                original = MediaPart(UUID.randomUUID(), "original", 1000L, 1028L, "a".repeat(64)),
                thumbnail = null,
                filename = "photo1.jpg",
                contentType = "image/jpeg",
                width = 800,
                height = 600,
                durationMillis = null,
            )
        val att2 =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.PHOTO,
                key = ByteArray(32) { (it + 1).toByte() },
                original = MediaPart(UUID.randomUUID(), "original", 2000L, 2028L, "b".repeat(64)),
                thumbnail = null,
                filename = "photo2.jpg",
                contentType = "image/jpeg",
                width = 1200,
                height = 900,
                durationMillis = null,
            )
        for (attList in listOf(listOf(att1), listOf(att1, att2))) {
            val msgId = UUID.randomUUID()
            val msg =
                GroupMessage(
                    id = msgId,
                    group = attGroup,
                    epoch = 4,
                    membershipRevision = 2,
                    sender = attSender,
                    text = "",
                    createdAt = nowMs,
                    delivery = GroupDelivery.QUEUED,
                    attachments = attList,
                )
            val wire =
                GroupsV2BroadcastCodec.buildBroadcastPayload(
                    account = attSender,
                    deviceId = attDevice,
                    store = attStore,
                    group = attSnap,
                    message = msg,
                    approvedRevision = 2,
                    nowMs = nowMs,
                )
            val wireJson = wire.encodeJson()
            val expectedChar = if (attList.size == 1) '{' else '['
            assertEquals(expectedChar, wire.attachmentJson!!.trim().first())
            val decoded =
                GroupsV2BroadcastCodec.decodeAndVerifyBroadcast(
                    group = attSnap,
                    item =
                        BroadcastItem(
                            seq = 1L,
                            messageId = msgId,
                            senderId = attSender,
                            senderDeviceId = attDevice,
                            epoch = 4,
                            kind = "message",
                            cipherType = GroupsV2SenderKeys.SENDER_KEY_CIPHER_TYPE,
                            ciphertextB64 = "",
                            attachmentIds = attList.flatMap { it.blobIds },
                            silent = false,
                            createdAtMs = nowMs,
                            expiresAt = "",
                        ),
                    plaintext = wireJson.toByteArray(Charsets.UTF_8),
                    nowMs = nowMs,
                )
            assertEquals(attList, decoded.message.attachments)
        }
    }

    @Test
    fun nonAdminAndRepeatBootstrapPacketHijackRejectedAndTitleKeyNeverOverwritten() {
        val groupId = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val regularMemberId = UUID.randomUUID()
        val victimId = UUID.randomUUID()
        val vault = TestVaultStore(account = victimId)
        val membership = GroupsMembership(vault)
        val members =
            listOf(
                    GroupsV2Member(ownerId.toString().lowercase(Locale.ROOT), GroupsV2Role.OWNER),
                    GroupsV2Member(
                        regularMemberId.toString().lowercase(Locale.ROOT),
                        GroupsV2Role.MEMBER,
                    ),
                    GroupsV2Member(victimId.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER),
                )
                .sortedBy { it.canonicalUserId }
        val serverSnap =
            snapshot(
                id = groupId,
                members =
                    listOf(
                        member(id = ownerId, role = GroupRole.OWNER),
                        member(id = regularMemberId, role = GroupRole.MEMBER),
                        member(id = victimId, role = GroupRole.MEMBER),
                    ),
                epoch = 3,
                protocolVersion = 2,
            )
        val existingTitleKey = ByteArray(32) { 0x42 }
        vault.transaction {
            GroupTitleCrypto.saveKeyInTransaction(existingTitleKey, 1, groupId, vault)
        }

        val packet =
            BootstrapRosterPacket(
                groupId = groupId.toString().lowercase(Locale.ROOT),
                epoch = 3,
                revision = 2,
                keyGeneration = 1,
                maxMembers = 250,
                rosterHash =
                    GroupsV2RosterHash.compute(
                        groupId.toString().lowercase(Locale.ROOT),
                        2,
                        members,
                    ),
                members = members,
                titleKeyB64 = Base64.getEncoder().encodeToString(ByteArray(32) { 0x77 }),
            )

        // 1. Regular non-admin member CANNOT bootstrap the group!
        assertThrows(IllegalArgumentException::class.java) {
            vault.transaction {
                membership.bootstrapFromPacketInTransaction(packet, regularMemberId, serverSnap)
            }
        }
        assertNull(membership.current(groupId))

        // 2. Packet mismatched against server roster MUST be rejected even from owner!
        val mismatchedSnap = serverSnap.copy(members = serverSnap.members.dropLast(1))
        assertThrows(IllegalArgumentException::class.java) {
            vault.transaction {
                membership.bootstrapFromPacketInTransaction(packet, ownerId, mismatchedSnap)
            }
        }
        assertNull(membership.current(groupId))

        // 3. Legitimate initial bootstrap from owner succeeds and updates rotated title_key at
        // serverGroup.epoch (3 >= existing 1, NOT max(epoch=3, revision=2) or poisoned revision).
        val rotatedTitleKey = ByteArray(32) { 0x77 }
        val approved = vault.transaction {
            membership.bootstrapFromPacketInTransaction(packet, ownerId, serverSnap)
        }
        assertEquals(2, approved.revision)
        val storedTitleRecord = GroupTitleCrypto.loadRecord(groupId, vault)!!
        assertEquals(3, storedTitleRecord.epoch)
        assertTrue(
            "Rotated title_key at matching serverGroup.epoch must be saved",
            rotatedTitleKey.contentEquals(storedTitleRecord.key),
        )

        // 3b. Valid re-join at joinedEpoch = 5 with revision = 10 stores title key at epoch 5 (NOT
        // poisoned revision 10) and applies the newly rotated title key over epoch 3!
        val rejoinSnap =
            serverSnap.copy(
                epoch = 5,
                members =
                    listOf(
                        member(id = ownerId, role = GroupRole.OWNER).copy(joinedEpoch = 1),
                        member(id = regularMemberId, role = GroupRole.MEMBER).copy(joinedEpoch = 1),
                        member(id = victimId, role = GroupRole.MEMBER).copy(joinedEpoch = 5),
                    ),
            )
        val rejoinTitleKey = ByteArray(32) { 0x5A }
        val rejoinPacket =
            packet.copy(
                epoch = 5,
                revision = 10,
                rosterHash =
                    GroupsV2RosterHash.compute(
                        groupId.toString().lowercase(Locale.ROOT),
                        10,
                        members,
                    ),
                titleKeyB64 = Base64.getEncoder().encodeToString(rejoinTitleKey),
            )
        val rejoined = vault.transaction {
            membership.bootstrapFromPacketInTransaction(rejoinPacket, ownerId, rejoinSnap)
        }
        assertEquals(10, rejoined.revision)
        val rejoinTitleRecord = GroupTitleCrypto.loadRecord(groupId, vault)!!
        assertEquals(5, rejoinTitleRecord.epoch)
        assertTrue(
            "Re-join rotated title_key must overwrite previous epoch key",
            rejoinTitleKey.contentEquals(rejoinTitleRecord.key),
        )

        // 3c. Forged/mismatched packet.epoch != serverGroup.epoch MUST be rejected!
        val badEpochGroupId = UUID.randomUUID()
        val badEpochSnap = serverSnap.copy(id = badEpochGroupId, epoch = 4)
        val badEpochPacket =
            packet.copy(
                groupId = badEpochGroupId.toString().lowercase(Locale.ROOT),
                epoch = 3,
                rosterHash =
                    GroupsV2RosterHash.compute(
                        badEpochGroupId.toString().lowercase(Locale.ROOT),
                        2,
                        members,
                    ),
            )
        assertThrows(IllegalArgumentException::class.java) {
            vault.transaction {
                membership.bootstrapFromPacketInTransaction(badEpochPacket, ownerId, badEpochSnap)
            }
        }
        assertNull(membership.current(badEpochGroupId))

        // 3d. GroupTitleCrypto rejects epoch < 1.
        assertThrows(IllegalArgumentException::class.java) {
            vault.transaction {
                GroupTitleCrypto.saveKeyInTransaction(
                    ByteArray(32) { 0x11 },
                    0,
                    badEpochGroupId,
                    vault,
                )
            }
        }

        // 3e. CompactGroupControl stores control.epoch (6), NOT poisoned toRevision (11).
        val controlTitleKey = ByteArray(32) { 0x6B }
        val addedMember =
            GroupsV2Member(UUID.randomUUID().toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER)
        val membersAfterAdd = (members + addedMember).sortedBy { it.canonicalUserId }
        val control =
            CompactGroupControl(
                groupId = groupId.toString().lowercase(Locale.ROOT),
                action = CompactGroupControlAction.ADD,
                epoch = 6,
                fromRevision = 10,
                toRevision = 11,
                prevRosterHash = rejoinPacket.rosterHash,
                nextRosterHash =
                    GroupsV2RosterHash.compute(
                        groupId.toString().lowercase(Locale.ROOT),
                        11,
                        membersAfterAdd,
                    ),
                delta = CompactGroupControlDelta(added = listOf(addedMember)),
                actorId = ownerId.toString().lowercase(Locale.ROOT),
                titleKeyB64 = Base64.getEncoder().encodeToString(controlTitleKey),
            )
        vault.transaction {
            membership.applyCompactControlInTransaction(
                control = control,
                group = groupId,
                currentEpoch = 6,
                authenticatedSender = ownerId,
                envelopeEpoch = 6,
            )
        }
        val controlTitleRecord = GroupTitleCrypto.loadRecord(groupId, vault)!!
        assertEquals(6, controlTitleRecord.epoch)
        assertTrue(controlTitleKey.contentEquals(controlTitleRecord.key))

        // 4. Subsequent bootstrap packet MUST be rejected once group is already bootstrapped!
        val hijackPacket =
            packet.copy(
                epoch = 5,
                revision = 99,
                rosterHash =
                    GroupsV2RosterHash.compute(
                        groupId.toString().lowercase(Locale.ROOT),
                        99,
                        members,
                    ),
            )
        assertThrows(IllegalArgumentException::class.java) {
            vault.transaction {
                membership.bootstrapFromPacketInTransaction(hijackPacket, ownerId, rejoinSnap)
            }
        }
        assertEquals(11, membership.current(groupId)!!.revision)
    }

    @Test
    fun equalEpochInviteTitleKeyProtectedAndBuildBootstrapRequiresAttestedMatchingRoster() {
        val groupId = UUID.randomUUID()
        val ownerId = UUID.randomUUID()
        val bobId = UUID.randomUUID()
        val vault = TestVaultStore(account = bobId)
        val membership = GroupsMembership(vault)
        val store = GroupsStore(vault)
        val members =
            listOf(
                    GroupsV2Member(ownerId.toString().lowercase(Locale.ROOT), GroupsV2Role.OWNER),
                    GroupsV2Member(bobId.toString().lowercase(Locale.ROOT), GroupsV2Role.MEMBER),
                )
                .sortedBy { it.canonicalUserId }
        val serverSnap =
            snapshot(
                id = groupId,
                members =
                    listOf(
                        member(id = ownerId, role = GroupRole.OWNER),
                        member(id = bobId, role = GroupRole.MEMBER),
                    ),
                epoch = 3,
                protocolVersion = 2,
            )
        // Invite title key saved at serverSnap.epoch (3) MUST NOT be overwritten by equal-epoch
        // bootstrap packet from an unsynced admin.
        val inviteKey = ByteArray(32) { 0xA1.toByte() }
        val staleAdminKey = ByteArray(32) { 0x22 }
        vault.transaction {
            GroupTitleCrypto.saveKeyInTransaction(inviteKey, 3, groupId, vault)
        }
        val packet =
            BootstrapRosterPacket(
                groupId = groupId.toString().lowercase(Locale.ROOT),
                epoch = 3,
                revision = 2,
                keyGeneration = 1,
                maxMembers = 250,
                rosterHash =
                    GroupsV2RosterHash.compute(
                        groupId.toString().lowercase(Locale.ROOT),
                        2,
                        members,
                    ),
                members = members,
                titleKeyB64 = Base64.getEncoder().encodeToString(staleAdminKey),
            )
        vault.transaction {
            membership.bootstrapFromPacketInTransaction(packet, ownerId, serverSnap)
        }
        val storedAfterBootstrap = GroupTitleCrypto.loadRecord(groupId, vault)!!
        assertEquals(3, storedAfterBootstrap.epoch)
        assertTrue(inviteKey.contentEquals(storedAfterBootstrap.key))

        // buildBootstrapZlib returns null when roster disagrees with server snapshot.
        val mismatchedSnap =
            serverSnap.copy(members = listOf(member(id = ownerId, role = GroupRole.OWNER)))
        assertNull(GroupsV2BroadcastCodec.buildBootstrapZlib(mismatchedSnap, membership, store, 1))

        // buildBootstrapZlib returns null when approved epoch is missing.
        vault.transaction { vault.remove(GroupsMembership.KIND_APPROVED_EPOCH, groupId.toString()) }
        assertNull(GroupsV2BroadcastCodec.buildBootstrapZlib(serverSnap, membership, store, 1))

        // buildBootstrapZlib succeeds when approved matches and approvedEpoch >= 1, even when
        // title_key epoch (3) < group.epoch (4) after a non-rotating member/role bump.
        vault.transaction {
            vault.put(
                GroupsMembership.KIND_APPROVED_EPOCH,
                groupId.toString(),
                "4".toByteArray(Charsets.UTF_8),
            )
        }
        val encoded =
            GroupsV2BroadcastCodec.buildBootstrapZlib(
                serverSnap.copy(epoch = 4),
                membership,
                store,
                keyGeneration = 2,
            )
        assertNotNull(encoded)
        val decoded = BootstrapRosterPacket.decodeAndVerify(encoded!!)
        assertEquals(4, decoded.epoch)
        assertNotNull(decoded.titleKeyB64)
    }

    @Test
    fun groupsStoreAllowsQueuedToAcceptedBroadcastSeqAndBlocksV2ToV1Downgrade() {
        val account = UUID.randomUUID()
        val vault = TestVaultStore(account = account)
        val store = GroupsStore(vault)
        val groupId = UUID.randomUUID()
        val owner = member(id = account, role = GroupRole.OWNER)

        // 1. 1 -> 2 upgrade allowed; 2 -> 1 downgrade strictly rejected (P1-3A)!
        val v1Snap = snapshot(id = groupId, members = listOf(owner), epoch = 1, protocolVersion = 1)
        store.save(v1Snap)
        val v2Snap = v1Snap.copy(epoch = 2, protocolVersion = 2)
        store.save(v2Snap)
        assertThrows(IllegalArgumentException::class.java) {
            store.save(v2Snap.copy(epoch = 3, protocolVersion = 1))
        }
        assertEquals(2, store.snapshots().single().protocolVersion)

        // 2. QUEUED (broadcastSeq=null) -> ACCEPTED (broadcastSeq=42) succeeds cleanly (P0-4B)!
        val msgId = UUID.randomUUID()
        val queued =
            GroupMessage(
                id = msgId,
                group = groupId,
                epoch = 2,
                membershipRevision = 1,
                sender = account,
                text = "Hello v2!",
                createdAt = 1_765_670_400_000L,
                delivery = GroupDelivery.QUEUED,
                features = ChatFeatures.EMPTY,
                broadcastSeq = null,
            )
        store.saveMessage(queued)
        val accepted = queued.copy(delivery = GroupDelivery.ACCEPTED, broadcastSeq = 42L)
        store.saveMessage(accepted)
        val saved = store.message(groupId, msgId)
        assertEquals(GroupDelivery.ACCEPTED, saved?.delivery)
        assertEquals(42L, saved?.broadcastSeq)

        // Mutating an already-assigned broadcastSeq to a different seq must still fail!
        assertThrows(IllegalArgumentException::class.java) {
            store.saveMessage(accepted.copy(broadcastSeq = 99L))
        }
    }

    @Test
    fun recoverLeaveBodyOmitsExpectedEpoch() = runBlocking {
        val groupId = UUID.randomUUID()
        val reqId = UUID.randomUUID()
        val device = testDevice()
        val transport = RecordingTransport { JSONObject().put("left", true) }
        val api = GroupsAPI(transport, device)
        val snap =
            snapshot(id = groupId, members = listOf(member(role = GroupRole.OWNER)), epoch = 7)
        api.recoverLeave(snap, reqId)
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertEquals("/v1/groups/$groupId/recover-leave", call.path)
        assertNotNull(call.body)
        val body = call.body!!
        assertEquals(reqId.toString(), body.getString("request_id"))
        assertFalse(
            "recover-leave body must NOT send expected_epoch",
            body.has("expected_epoch"),
        )
    }

    @Test
    fun createSerializesInitialMemberIdsDeterministicallyAndOmitsWhenEmpty() = runBlocking {
        val groupId = UUID.randomUUID()
        val device = testDevice()
        val memberA = UUID.fromString("00000000-0000-4000-8000-0000000000aa")
        val memberB = UUID.fromString("00000000-0000-4000-8000-0000000000bb")
        val owner = member(role = GroupRole.OWNER)
        val transport = RecordingTransport {
            JSONObject()
                .put("id", groupId.toString())
                .put("title", "Tri-Continent")
                .put("epoch", 1)
                .put("state", "active")
                .put("protocol_version", 2)
                .put("invitations", JSONArray())
                .put(
                    "members",
                    JSONArray()
                        .put(
                            JSONObject()
                                .put("user_id", owner.id.toString())
                                .put("display_name", owner.name)
                                .put("username", owner.username)
                                .put("role", "owner")
                                .put("joined_epoch", 1)
                        ),
                )
        }
        val api = GroupsAPI(transport, device)

        // Plaintext create with unsorted duplicate member IDs serializes sorted unique lowercase.
        api.create(groupId, "Tri-Continent", listOf(memberB, memberA, memberB))
        val plaintextBody = transport.calls.last().body!!
        assertEquals("POST", transport.calls.last().method)
        assertEquals("/v1/groups", transport.calls.last().path)
        val plaintextIds = plaintextBody.getJSONArray("initial_member_ids")
        assertEquals(2, plaintextIds.length())
        assertEquals(memberA.toString().lowercase(Locale.US), plaintextIds.getString(0))
        assertEquals(memberB.toString().lowercase(Locale.US), plaintextIds.getString(1))

        // Encrypted title create also serializes initial_member_ids.
        api.create(groupId, ByteArray(40) { 0x42 }, listOf(memberB, memberA))
        val encryptedBody = transport.calls.last().body!!
        assertTrue(encryptedBody.has("encrypted_title"))
        val encryptedIds = encryptedBody.getJSONArray("initial_member_ids")
        assertEquals(2, encryptedIds.length())
        assertEquals(memberA.toString().lowercase(Locale.US), encryptedIds.getString(0))
        assertEquals(memberB.toString().lowercase(Locale.US), encryptedIds.getString(1))

        // Empty initialMemberIds omits the key completely.
        api.create(groupId, ByteArray(40) { 0x42 })
        assertFalse(transport.calls.last().body!!.has("initial_member_ids"))

        // More than 64 IDs caps cleanly at backend max_length=64.
        val many = (1..70).map { UUID.fromString("00000000-0000-4000-8000-%012x".format(it)) }
        api.create(groupId, "Huge", many)
        assertEquals(64, transport.calls.last().body!!.getJSONArray("initial_member_ids").length())
    }

    @Test
    fun collabStore501stVoterCapsCleanlyAt500WithoutWipingPoll() {
        val localAccount = UUID.randomUUID()
        val vault = TestVaultStore(account = localAccount)
        val ref = ConversationRef.Group(UUID.randomUUID())
        val pollId = UUID.randomUUID().toString()
        val baseMs = 1_765_670_400_000L
        val actors = LinkedHashMap<String, Map<String, CollabLwwRegister>>(500)
        repeat(500) { idx ->
            val voterId = UUID(0L, idx.toLong() + 1L).toString()
            val hlc = CollabHlc(epochMs = baseMs + idx, seq = 1, actor8 = "dev00001")
            actors[voterId] =
                mapOf("vote" to CollabLwwRegister(CollabJsonValue.Str("opt_${idx % 3}"), hlc))
        }
        val initial500 =
            CollabWireObject(
                    version = CollabWireObject.VERSION,
                    id = pollId,
                    kind = CollabKind.DECISION,
                    op = CollabOp.CREATE,
                    hlc = CollabHlc(epochMs = baseMs, seq = 1, actor8 = "dev00001"),
                    title = "500-member poll",
                    actorState = actors,
                )
                .withComputedDigest()
        VipiCollabStore.applyLocal(vault, ref, initial500)
        assertEquals(500, VipiCollabStore.get(vault, ref, pollId)!!.actorState.size)

        // 501st voter arrives after member churn! Must NOT brick or wipe the poll!
        val voter501 = UUID.randomUUID()
        val patch501 =
            CollabWireObject(
                    version = CollabWireObject.VERSION,
                    id = pollId,
                    kind = CollabKind.DECISION,
                    op = CollabOp.PATCH,
                    hlc = CollabHlc(epochMs = baseMs + 10_000L, seq = 1, actor8 = "dev00501"),
                    title = "",
                    actorState =
                        mapOf(
                            voter501.toString() to
                                mapOf(
                                    "vote" to
                                        CollabLwwRegister(
                                            CollabJsonValue.Str("opt_2"),
                                            CollabHlc(baseMs + 10_000L, 1, "dev00501"),
                                        )
                                )
                        ),
                )
                .withComputedDigest()
        val merged = vault.transaction {
            VipiCollabStore.receiveInTransaction(vault, ref, voter501, patch501)
        }
        assertNotNull("501st voter merge must succeed", merged)
        assertEquals(500, merged!!.actorState.size)
        assertTrue(voter501.toString() in merged.actorState)

        // Re-reading from vault MUST succeed (poll NOT wiped!) with valid digest
        val reloaded = VipiCollabStore.get(vault, ref, pollId)
        assertNotNull("Poll must remain readable after 501st voter", reloaded)
        assertEquals(500, reloaded!!.actorState.size)
        assertTrue(voter501.toString() in reloaded.actorState)
    }

    @Test
    fun skdmSkipBackoffScheduleAndDeviceChangeInvalidation() {
        val dev1 = UUID.randomUUID()
        val dev2 = UUID.randomUUID()
        val now = 1_765_670_400_000L

        // Exponential backoff 60s -> 120s -> 240s -> ... -> 3600s cap
        assertEquals(60_000L, SkdmPeerSkipState.backoffMsForAttempt(1))
        assertEquals(120_000L, SkdmPeerSkipState.backoffMsForAttempt(2))
        assertEquals(240_000L, SkdmPeerSkipState.backoffMsForAttempt(3))
        assertEquals(3_600_000L, SkdmPeerSkipState.backoffMsForAttempt(7))
        assertEquals(3_600_000L, SkdmPeerSkipState.backoffMsForAttempt(20))

        // Blocked peer stays skipped indefinitely for same device, invalidated on new device
        val blocked =
            SkdmPeerSkipState.nextState(null, dev1, SkdmPeerSkipState.REASON_BLOCKED, true, now)
        assertTrue(blocked.isBlocked)
        assertTrue(blocked.shouldSkip(dev1, now + 86_400_000L))
        assertFalse(blocked.shouldSkip(dev2, now + 1_000L))

        // Transient failure backs off for 60s, then 120s on second failure, and retries after
        // expiry
        val fail1 =
            SkdmPeerSkipState.nextState(null, dev1, SkdmPeerSkipState.REASON_QUEUE_FULL, false, now)
        assertTrue(fail1.shouldSkip(dev1, now + 59_000L))
        assertFalse(fail1.shouldSkip(dev1, now + 60_000L))
        val fail2 =
            SkdmPeerSkipState.nextState(
                fail1,
                dev1,
                SkdmPeerSkipState.REASON_QUEUE_FULL,
                false,
                now + 60_000L,
            )
        assertEquals(2, fail2.attempts)
        assertTrue(fail2.shouldSkip(dev1, now + 179_000L))
        assertFalse(fail2.shouldSkip(dev1, now + 180_000L))
        assertEquals(fail2, SkdmPeerSkipState.parse(fail2.json()))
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
