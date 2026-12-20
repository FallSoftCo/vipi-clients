package co.fallsoft.vipi

import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatItem
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.DrawerBucket
import co.fallsoft.vipi.chat.LinkSnapshot
import co.fallsoft.vipi.chat.LocalMessageSearch
import co.fallsoft.vipi.chat.SearchableMessage
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupApprovedRoster
import co.fallsoft.vipi.groups.GroupControlAction
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupFanout
import co.fallsoft.vipi.groups.GroupInvitation
import co.fallsoft.vipi.groups.GroupInviteLinkSummary
import co.fallsoft.vipi.groups.GroupJoinApprovalPlan
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupMutationPlan
import co.fallsoft.vipi.groups.GroupOperationResolution
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupTitleCrypto
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.PreparedGroupOperation
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.WordReplacement
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests exercising GroupMutationPlan / GroupJoinApprovalPlan transition semantics,
 * GroupsAPI REST wire contract, LocalMessageSearch bilingual/translation/cancellation scanning,
 * ChatMediaDrawerStore indexing/pagination/search/purge, and GroupsSession error mapping.
 */
class GroupsLifecycleAndSearchTest {
    private fun snapshot(
        groupId: UUID,
        owner: UUID,
        member: UUID,
        epoch: Int = 3,
        title: String = "Study Circle",
    ): GroupSnapshot =
        GroupSnapshot(
            id = groupId,
            title = title,
            epoch = epoch,
            state = "active",
            members =
                listOf(
                    GroupMember(owner, "Alice", "alice", GroupRole.OWNER, 1, UUID.randomUUID()),
                    GroupMember(member, "Bob", "bob", GroupRole.MEMBER, 1, UUID.randomUUID()),
                ),
            invitations = emptyList(),
        )

    private fun approvedRoster(groupId: UUID, owner: UUID, member: UUID, rev: Int = 2) =
        GroupApprovedRoster(
            group = groupId,
            revision = rev,
            members =
                listOf(
                    GroupApprovedPerson(owner, GroupRole.OWNER),
                    GroupApprovedPerson(member, GroupRole.MEMBER),
                ),
        )

    private fun invitationJson(inv: GroupInvitation): JSONObject =
        JSONObject()
            .put("id", inv.id.toString())
            .put("group_id", inv.group.toString())
            .put("title", inv.title)
            .put("invited_by", inv.invitedBy.toString())
            .put("expires_at", inv.expiresAt)
            .put("epoch", inv.epoch)

    @Test
    fun groupMutationPlanTransitionsAndJsonRoundTripCoverAllRosterActions() {
        val groupId = UUID.randomUUID()
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val dev = UUID.randomUUID()
        val snap = snapshot(groupId, alice, bob, epoch = 4)
        val prev = approvedRoster(groupId, alice, bob, rev = 2)

        // 1. LEAVE removes actor and increments revision + epoch
        val leavePlan =
            GroupMutationPlan(
                snap,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "POST",
                "/leave",
                emptyMap(),
                prev,
                dev,
            )
        val leaveTransition = requireNotNull(leavePlan.transition(bob))
        assertEquals(GroupControlAction.LEAVE, leaveTransition.action)
        assertEquals(listOf(GroupApprovedPerson(alice, GroupRole.OWNER)), leaveTransition.members)
        assertEquals(3, leaveTransition.toRevision)
        assertEquals(5, leaveTransition.serverEpoch)
        val leaveRoundTrip = GroupMutationPlan.parse(JSONObject(leavePlan.json().toString()))
        assertEquals(leavePlan.request, leaveRoundTrip.request)
        assertEquals(dev, leaveRoundTrip.originalDevice)

        // 2. RENAME with titleKey preserves members and embeds titleKey (Base64 round-trip)
        val titleKey = GroupTitleCrypto.newKey()
        val renamePlan =
            GroupMutationPlan(
                snap,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "PATCH",
                "",
                mapOf("encrypted_title" to "ZmFrZQ=="),
                prev,
                dev,
                titleKey,
            )
        val renameTransition = requireNotNull(renamePlan.transition(alice))
        assertEquals(GroupControlAction.RENAME, renameTransition.action)
        assertArrayEquals(titleKey, renameTransition.titleKey)
        val renameRoundTrip = GroupMutationPlan.parse(JSONObject(renamePlan.json().toString()))
        assertArrayEquals(titleKey, renameRoundTrip.titleKey)

        // 3. REMOVE deletes target
        val removePlan =
            GroupMutationPlan(
                snap,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "DELETE",
                "/members/$bob",
                emptyMap(),
                prev,
                dev,
            )
        val removeTransition = requireNotNull(removePlan.transition(alice))
        assertEquals(GroupControlAction.REMOVE, removeTransition.action)
        assertEquals(bob, removeTransition.target)
        assertEquals(1, removeTransition.members.size)

        // 4. ROLE promotes target to ADMIN
        val rolePlan =
            GroupMutationPlan(
                snap,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "PATCH",
                "/members/$bob",
                mapOf("role" to "admin"),
                prev,
                dev,
            )
        val roleTransition = requireNotNull(rolePlan.transition(alice))
        assertEquals(GroupControlAction.ROLE, roleTransition.action)
        assertEquals(GroupRole.ADMIN, roleTransition.newRole)
        assertEquals(GroupRole.ADMIN, roleTransition.members.first { it.id == bob }.role)

        // 5. TRANSFER promotes target to OWNER and demotes prior OWNER to ADMIN
        val transferPlan =
            GroupMutationPlan(
                snap,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "PATCH",
                "/members/$bob",
                mapOf("role" to "owner"),
                prev,
                dev,
            )
        val transferTransition = requireNotNull(transferPlan.transition(alice))
        assertEquals(GroupControlAction.TRANSFER, transferTransition.action)
        assertEquals(GroupRole.OWNER, transferTransition.members.first { it.id == bob }.role)
        assertEquals(GroupRole.ADMIN, transferTransition.members.first { it.id == alice }.role)

        // 6. Non-roster mutation (invitation) produces null transition
        val invitePlan =
            GroupMutationPlan(
                snap,
                UUID.randomUUID(),
                UUID.randomUUID(),
                "POST",
                "/invitations",
                mapOf("user_id" to UUID.randomUUID().toString()),
                prev,
                null,
            )
        assertNull(invitePlan.transition(alice))
        assertNull(GroupMutationPlan.parse(JSONObject(invitePlan.json().toString())).originalDevice)

        // 7. Int.MAX_VALUE epoch overflow fails closed
        val overflow = leavePlan.copy(group = snap.copy(epoch = Int.MAX_VALUE))
        assertThrows(IllegalArgumentException::class.java) { overflow.transition(bob) }

        // 8. GroupJoinApprovalPlan JSON round-trip (with and without originalDevice)
        val carol = UUID.randomUUID()
        val addTransition =
            GroupRosterTransition(
                alice,
                GroupControlAction.ADD,
                carol,
                2,
                3,
                5,
                prev.members,
                prev.members + GroupApprovedPerson(carol, GroupRole.MEMBER),
            )
        val joinPlan = GroupJoinApprovalPlan(UUID.randomUUID(), snap, addTransition, dev)
        val joinParsed = GroupJoinApprovalPlan.parse(JSONObject(joinPlan.json().toString()))
        assertEquals(joinPlan, joinParsed)
        val joinLegacy =
            GroupJoinApprovalPlan.parse(
                JSONObject(joinPlan.copy(originalDevice = null).json().toString())
            )
        assertNull(joinLegacy.originalDevice)
    }

    @Test
    fun groupsApiExercisesAllRestEndpointsAndRecoveryResolution() = runBlocking {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val device = DeviceCredential(UUID.randomUUID(), "dev-secret")
        val snap = snapshot(groupId, alice, bob, epoch = 2)
        val invId = UUID.randomUUID()
        val invite =
            GroupInvitation(
                id = invId,
                group = groupId,
                title = "Study Circle",
                invitedBy = alice,
                expiresAt = Instant.now().plusSeconds(3600).toString(),
                epoch = 2,
            )
        val recordedCalls = mutableListOf<Pair<String, String>>()
        val transport =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject {
                    recordedCalls += method to path
                    val rawResponse =
                        when {
                            method == "GET" && path == "/v1/groups" ->
                                JSONObject()
                                    .put("groups", JSONArray().put(snap.json()))
                                    .put("invitations", JSONArray().put(invitationJson(invite)))
                            method == "GET" && path == "/v1/groups/$groupId" -> snap.json()
                            method == "POST" && path == "/v1/groups" -> snap.json()
                            method == "PATCH" && path == "/v1/groups/$groupId" ->
                                snap
                                    .copy(epoch = 3)
                                    .json()
                                    .put("control_acceptance", JSONObject().put("accepted", true))
                            method == "POST" && path.endsWith("/accept") -> snap.json()
                            method == "POST" && path.endsWith("/decline") ->
                                JSONObject().put("declined", true)
                            method == "POST" && path == "/v1/groups/$groupId/leave" ->
                                JSONObject()
                                    .put("left", true)
                                    .put("control_acceptance", JSONObject().put("accepted", true))
                            method == "POST" && path == "/v1/groups/$groupId/controls" ->
                                JSONObject().put("accepted", true)
                            method == "POST" && path == "/v1/groups/$groupId/messages" ->
                                JSONObject().put("accepted", true)
                            method == "POST" && path.contains("/operations/") ->
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put(
                                        "request_id",
                                        path
                                            .substringAfter("/operations/")
                                            .substringBefore("/cancel"),
                                    )
                                    .put("status", "cancelled")
                                    .put("expected_epoch", 2)
                            method == "POST" && path == "/v1/groups/$groupId/invite-links" ->
                                GroupInviteLinkSummary(
                                        UUID.randomUUID(),
                                        groupId,
                                        alice,
                                        Instant.now().toString(),
                                        Instant.now().plusSeconds(3600).toString(),
                                        0,
                                    )
                                    .json()
                            method == "DELETE" && path == "/v1/groups/$groupId/invite-links" ->
                                JSONObject().put("revoked", true)
                            method == "POST" && path == "/v1/groups/invite-links/preview" ->
                                JSONObject()
                                    .put("group_id", groupId.toString())
                                    .put("member_count", 2)
                                    .put("max_members", 16)
                                    .put("expires_at", Instant.now().plusSeconds(3600).toString())
                                    .put("already_member", false)
                                    .put(
                                        "inviter",
                                        co.fallsoft.vipi.chat
                                            .ChatProfile(alice, "alice", "Alice")
                                            .json(),
                                    )
                            method == "POST" && path == "/v1/groups/invite-links/join" ->
                                snap.json()
                            else -> error("Unexpected $method $path")
                        }
                    return JSONObject(rawResponse.toString())
                }
            }

        val api = GroupsAPI(transport, device)
        assertEquals(device.id, api.originalDeviceID)
        val list = api.list()
        assertEquals(1, list.groups.size)
        assertEquals(1, list.invitations.size)
        assertEquals(groupId, api.detail(groupId).id)
        assertEquals(groupId, api.create(groupId, "Study Circle").id)
        assertEquals(groupId, api.create(groupId, byteArrayOf(1, 2, 3)).id)

        val fanout =
            GroupFanout(
                groupId,
                UUID.randomUUID(),
                2,
                JSONObject().put("id", UUID.randomUUID().toString()).toString(),
            )
        val changed =
            api.change(snap, "PATCH", "", UUID.randomUUID(), mapOf("title" to "Renamed"), fanout)
        assertEquals(3, changed.snapshot.epoch)
        assertNotNull(changed.control)

        assertNotNull(api.answer(invite, accept = true, request = UUID.randomUUID()))
        assertNull(api.answer(invite, accept = false, request = UUID.randomUUID()))
        assertTrue(api.leave(snap, UUID.randomUUID(), fanout).getBoolean("accepted"))
        assertTrue(api.sendControl(fanout).getBoolean("accepted"))
        assertTrue(api.send(fanout).getBoolean("accepted"))

        val op =
            PreparedGroupOperation.capture(
                groupId,
                UUID.randomUUID(),
                "rename",
                2,
                device.id,
                mapOf("title" to "New"),
            )
        val resolved = api.resolve(op)
        assertTrue(resolved is GroupOperationResolution.Cancelled)

        val summary = api.createInviteLink(groupId, "a".repeat(64), byteArrayOf(9, 8, 7))
        assertEquals(groupId, summary.groupId)
        api.revokeInviteLinks(groupId)
        val preview = api.previewInviteLink("claim-token")
        assertEquals(groupId, preview.groupId)
        assertEquals(groupId, api.joinInviteLink("claim-token", UUID.randomUUID()).id)
        assertTrue(recordedCalls.size >= 14)
    }

    @Test
    fun localMessageSearchScansTranslationsAttachmentsGroupsAndHonorsCancellation() {
        val account = UUID.randomUUID()
        val peerA = UUID.randomUUID()
        val peerB = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(account)

        val translation =
            FullMessageTranslation(
                original = "Habari za asubuhi rafiki",
                practiceText = "Buenos días amigo",
                meaningText = "Good morning friend",
                inputLanguage = "sw",
                practiceLanguage = "es",
                meaningLanguage = "en",
                practiceReading = "bue-nos di-as",
                words = null,
                mode = ImmersionMode.FULL_MESSAGES,
            )
        val cached2 =
            FullMessageTranslation(
                original = "Meeting at cafe",
                practiceText = "Reunión at cafe",
                meaningText = "Meeting at cafe",
                inputLanguage = "en",
                practiceLanguage = "es",
                meaningLanguage = "en",
                words = listOf(WordReplacement(0, 7, "Meeting", "Reunión")),
                mode = ImmersionMode.NEW_WORD,
            )
        vault.transaction {
            vault.put("incremental-message", "k1", translation.json().toString().toByteArray())
            vault.put("full-message-review", "k2", cached2.json().toString().toByteArray())
            vault.put("incremental-message", "k-corrupt", "not-json".toByteArray())
        }

        // 1. readCachedTranslationsByOriginal respects maxEntries cap and skips corrupt rows
        val capped = LocalMessageSearch.readCachedTranslationsByOriginal(vault, maxEntries = 1)
        assertEquals(1, capped.size)
        val allCached = LocalMessageSearch.readCachedTranslationsByOriginal(vault, maxEntries = 10)
        assertEquals(2, allCached.size)

        // 2. checkCancelled cancels cleanly via CancellationException
        var checks = 0
        assertThrows(CancellationException::class.java) {
            LocalMessageSearch.readCachedTranslationsByOriginal(vault) {
                if (++checks >= 2) throw CancellationException("User typed new query")
            }
        }

        // 3. searchMessages matches original, cached translation (diacritic-folded!), live
        // translation, and blank passthrough
        val searchable =
            listOf(
                SearchableMessage(peerA.toString(), "m1", "Habari za asubuhi rafiki", "Amina"),
                SearchableMessage(peerB.toString(), "m2", "See you Friday", "Ben"),
            )
        assertEquals(2, LocalMessageSearch.searchMessages(vault, "   ", searchable).size)
        val byTranslatedDiacritic =
            LocalMessageSearch.searchMessages(vault, "buenos dias", searchable)
        assertEquals(listOf("m1"), byTranslatedDiacritic.map { it.messageId })
        val byLive =
            LocalMessageSearch.searchMessages(vault, "vendredi", searchable) { id, orig ->
                if (id == "m2") FullMessageTranslation(orig, "À vendredi", orig, "en", "fr", "en")
                else null
            }
        assertEquals(listOf("m2"), byLive.map { it.messageId })

        // 4. matchingConversationKeys matches title short-circuit, direct message preview, direct
        // cached translation, and group messages!
        val directA =
            ChatItem(
                id = UUID.randomUUID(),
                peer = peerA,
                outgoing = false,
                text = "Habari za asubuhi rafiki",
                state = "delivered",
                createdAt = 1000L,
                cursor = "0001",
                features =
                    ChatFeatures(
                        preview = LinkSnapshot("https://example.org", "Tanzanian Coffee Roasters")
                    ),
            )
        val directB =
            ChatItem(
                id = UUID.randomUUID(),
                peer = peerB,
                outgoing = true,
                text = "Plain note",
                state = "delivered",
                createdAt = 2000L,
                cursor = "0002",
            )
        val groupMsg =
            GroupMessage(
                id = UUID.randomUUID(),
                group = groupId,
                epoch = 1,
                membershipRevision = 1,
                sender = peerA,
                text = "Meeting at cafe",
                createdAt = 3000L,
                delivery = GroupDelivery.RECEIVED,
            )
        val titles =
            mapOf(
                peerA.toString() to "Amina",
                peerB.toString() to "Tokyo Trip",
                "group-$groupId" to "Language Club",
            )

        assertEquals(
            setOf(peerB.toString()),
            LocalMessageSearch.matchingConversationKeys(
                vault,
                "tokyo",
                titles,
                mapOf(peerA to listOf(directA), peerB to listOf(directB)),
                mapOf(groupId to listOf(groupMsg)),
            ),
        )
        assertEquals(
            setOf("group-$groupId"),
            LocalMessageSearch.matchingConversationKeys(
                vault,
                "reunion",
                titles,
                mapOf(peerA to listOf(directA), peerB to listOf(directB)),
                mapOf(groupId to listOf(groupMsg)),
            ),
        )
        assertEquals(
            setOf(peerA.toString()),
            LocalMessageSearch.matchingConversationKeys(
                vault,
                "roasters",
                titles,
                mapOf(peerA to listOf(directA)),
                emptyMap(),
            ),
        )
    }

    @Test
    fun chatMediaDrawerStoreBackfillsPaginatesSearchesPurgesAndExplainsErrors() {
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val vault = TestVaultStore(account)
        val ref = ConversationRef.Direct(peer)
        val now = 1_710_000_000_000L

        fun makeManifest(kind: AttachmentKind, filename: String): AttachmentManifest {
            val id = UUID.randomUUID()
            return AttachmentManifest(
                id = id,
                kind = kind,
                key = ByteArray(32) { 5 },
                original = MediaPart(UUID.randomUUID(), "original", 1024, 1052, "a".repeat(64)),
                thumbnail = null,
                filename = filename,
                contentType = if (kind == AttachmentKind.PHOTO) "image/jpeg" else "audio/mp4",
            )
        }

        val photoMsgId = UUID.randomUUID()
        val linkMsgId = UUID.randomUUID()
        val voiceMsgId = UUID.randomUUID()
        val photoManifest = makeManifest(AttachmentKind.PHOTO, "beach.jpg")
        val voiceManifest = makeManifest(AttachmentKind.VOICE, "note.m4a")

        vault.transaction {
            val photoRow =
                StoredChat(
                    ChatEnvelope(photoMsgId, account, peer, now, 2, ByteArray(32)),
                    "Check this view",
                    "delivered",
                    attachments = listOf(photoManifest),
                )
            val linkRow =
                StoredChat(
                    ChatEnvelope(linkMsgId, peer, account, now + 1000L, 2, ByteArray(32)),
                    "Read https://example.org/guide",
                    "delivered",
                    features =
                        ChatFeatures(
                            preview = LinkSnapshot("https://example.org/guide", "Travel Guide")
                        ),
                )
            val voiceRow =
                StoredChat(
                    ChatEnvelope(voiceMsgId, peer, account, now + 2000L, 2, ByteArray(32)),
                    "Voice memo",
                    "delivered",
                    attachments = listOf(voiceManifest),
                )
            vault.put("outgoing", photoMsgId.toString(), photoRow.encode())
            vault.put("incoming", linkMsgId.toString(), linkRow.encode())
            vault.put("incoming", voiceMsgId.toString(), voiceRow.encode())
            ConversationHistory.record(vault, "outgoing", photoMsgId, peer, now)
            ConversationHistory.record(vault, "incoming", linkMsgId, peer, now + 1000L)
            ConversationHistory.record(vault, "incoming", voiceMsgId, peer, now + 2000L)
        }

        // Backfill direct conversation and check bucket counts
        val counts = runBlocking { ChatMediaDrawerStore.backfillAll(vault, ref) }
        assertTrue(counts.backfillComplete)
        assertEquals(1, counts.counts[DrawerBucket.PHOTOS])
        assertEquals(1, counts.counts[DrawerBucket.ARTICLES])
        assertEquals(1, counts.counts[DrawerBucket.VOICE])
        assertEquals(3, counts.totalCount)

        // Page single bucket, all buckets, search entries, and resolve manifests
        val photoPage =
            ChatMediaDrawerStore.pageEntries(vault, ref, DrawerBucket.PHOTOS, limit = 10)
        assertEquals(1, photoPage.entries.size)
        val allPage = ChatMediaDrawerStore.pageEntries(vault, ref, bucket = null, limit = 10)
        assertEquals(3, allPage.entries.size)
        val manifests =
            ChatMediaDrawerStore.resolveAttachmentManifests(vault, photoPage.entries, ref)
        assertEquals(photoManifest.id, manifests[photoManifest.id]?.id)
        val searchHits = ChatMediaDrawerStore.searchEntries(vault, ref, "Travel Guide")
        assertEquals(listOf(linkMsgId), searchHits.map { it.messageId })

        // Purge conversation resets counts cleanly
        vault.transaction { ChatMediaDrawerStore.purgeConversationInTransaction(vault, ref) }
        val afterPurge = ChatMediaDrawerStore.readCounts(vault, ref)
        assertEquals(0, afterPurge.totalCount)

        // GroupsSession.explanation covers all critical security & protocol codes
        assertTrue(
            GroupsSession.explanation(PeerIdentityChanged(peer)).contains("encryption identity")
        )
        assertTrue(
            GroupsSession.explanation(ServiceFailure(409, "group_epoch_changed"))
                .contains("changed")
        )
        assertTrue(
            GroupsSession.explanation(ServiceFailure(400, "group_full"))
                .contains("full", ignoreCase = true)
        )
        assertTrue(
            GroupsSession.explanation(ServiceFailure(404, "groups_not_available"))
                .contains("available")
        )
        assertTrue(
            GroupsSession.explanation(ServiceFailure(409, "recipient_identity_changed"))
                .contains("encryption identity")
        )
        assertTrue(
            GroupsSession.explanation(ServiceFailure(409, "group_member_device_unavailable"))
                .contains("reconnect")
        )
        // Raw internal exception messages must never leak to user-facing group notices.
        val sanitized = GroupsSession.explanation(IllegalArgumentException("Custom msg"))
        assertFalse(sanitized.contains("Custom msg"))
        assertTrue(sanitized.contains("couldn’t be updated"))
        assertTrue(
            GroupsSession.explanation(IOException("offline")).contains("saved on this device")
        )
    }
}
