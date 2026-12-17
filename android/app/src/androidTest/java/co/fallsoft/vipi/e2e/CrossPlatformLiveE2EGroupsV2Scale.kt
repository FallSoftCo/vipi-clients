package co.fallsoft.vipi.e2e

import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupPushLevel
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

internal data class GroupsV2ScaleE2EConfig(
    val seededPeerCount: Int,
    val expectedLargeGroupSize: Int,
    val memberAccountId: UUID,
    val memberUsername: String,
    val deletedAdminTitle: String,
)

internal suspend fun CrossPlatformLiveE2EDeviceTest.syncFullV2Snapshot(
    groups: GroupsSession,
    groupId: UUID,
): GroupSnapshot {
    val cur = requireNotNull(groups.group(groupId)) { "Missing local group snapshot $groupId" }
    return groups.v2.syncRosterDelta(cur.copy(isCompactSummary = true)).also(groups::put)
}

/**
 * Scenario 6 Part A — 55-Member Live PG16 Group Fan-Out (Exceeding the 50-Peer `/keys/claim` Chunk
 * Boundary!):
 * 1. Promotes iPhone SE to `admin` (`rev 3 -> 4`), triggering sidecar injection of 53 real PG16
 *    Curve25519+Kyber-1024 `join_requested` peers (50 with one-time prekeys + 3 last-resort-only).
 * 2. Waits for iPhone SE to approve all 53 join requests (`50 + 3`, `rev 4 -> 5 -> 6`), crossing
 *    the `> 25` large-group `push_level == MENTIONS` threshold.
 * 3. Sends `"E2E_S6_SCALE55_PIXEL"`, forcing Pixel 6's `distributeMissingSkdms` to chunk
 *    `/keys/claim` (`50 + 3`), establish 53 real PQXDH sessions (including 3 `last_resort_kem`),
 *    deliver 53 SKDMs, and verify bidirectional encrypted broadcasts across the 55-member room.
 */
internal suspend fun CrossPlatformLiveE2EDeviceTest.runScenario6PartAScale55(
    chat: ChatSession,
    groups: GroupsSession,
    iosId: UUID,
    groupId: UUID,
    scale: GroupsV2ScaleE2EConfig,
): JSONObject {
    log("Scenario 6 Part A: Promoting iPhone SE to admin to trigger 55-member scale fan-out")
    val beforePromote = syncFullV2Snapshot(groups, groupId)
    check(groups.change(beforePromote, "PATCH", "/members/$iosId", mapOf("role" to "admin"))) {
        "Scenario 6 Part A promote iPhone SE to admin failed: ${groups.notice.orEmpty()}"
    }
    val revAfterPromote = requireNotNull(groups.membership.current(groupId)).revision
    assertEquals("Expected revision 4 after promoting iPhone SE", 4, revAfterPromote)

    // Wait for iPhone SE to approve all 53 real PG16 peers (50 + 3 batches -> rev 5 -> rev 6)
    withTimeout(180_000L) {
        while (true) {
            val fresh = syncFullV2Snapshot(groups, groupId)
            runCatching { groups.v2.syncGroupBroadcasts(fresh) }
            val rev = groups.membership.current(groupId)?.revision ?: 0
            if (rev >= 6 && fresh.members.size == scale.expectedLargeGroupSize) {
                break
            }
            delay(500L)
        }
    }

    val full55 = syncFullV2Snapshot(groups, groupId)
    assertEquals(
        "Expected ${scale.expectedLargeGroupSize} members in live PG16 v2 group",
        scale.expectedLargeGroupSize,
        full55.members.size,
    )
    assertTrue(
        "55-member group must activate largeRoomBehavior",
        full55.largeRoomBehavior.isLargeGroup,
    )
    assertEquals(
        "55-member group must shift pushLevel to MENTIONS",
        GroupPushLevel.MENTIONS,
        full55.pushLevel,
    )

    // Force Pixel 6 to chunk /keys/claim (50 + 3) + seal & post 53 SKDMs in one real groups.send()!
    val t0 = System.currentTimeMillis()
    var scalePixelMsgId: UUID? = null
    check(
        groups.send(
            group = full55,
            text = "E2E_S6_SCALE55_PIXEL",
            onCommitted = { scalePixelMsgId = it.id },
        )
    ) {
        "Scenario 6 Part A 55-member broadcast failed: ${groups.notice.orEmpty()}"
    }
    val pixelScaleSendMs = System.currentTimeMillis() - t0
    val skMeta55 = requireNotNull(groups.v2.senderKeys.meta(groupId))
    assertEquals(
        "Pixel 6 Sender Key must be distributed to all 54 peers (iPhone SE + 53 seeded PG16 peers)",
        scale.expectedLargeGroupSize - 1,
        skMeta55.distributedToDevices.size,
    )
    log(
        "Scenario 6 Part A: Sent 55-member broadcast + chunked /keys/claim & 53 SKDMs in " +
            "${pixelScaleSendMs}ms (distributed=${skMeta55.distributedToDevices.size})"
    )

    var iosScaleMsg: co.fallsoft.vipi.groups.GroupMessage? = null
    withTimeout(90_000L) {
        while (iosScaleMsg == null) {
            delay(400L)
            chat.synchronize()
            groups.group(groupId)?.let { cur -> runCatching { groups.v2.syncGroupBroadcasts(cur) } }
            iosScaleMsg =
                groups.messages(groupId).firstOrNull {
                    it.sender == iosId &&
                        it.delivery == GroupDelivery.RECEIVED &&
                        it.text == "E2E_S6_SCALE55_IOS"
                }
        }
    }

    return JSONObject()
        .put("member_count", full55.members.size)
        .put("is_large_group", full55.largeRoomBehavior.isLargeGroup)
        .put("push_level", full55.pushLevel.wire)
        .put(
            "membership_revision_after_scale",
            requireNotNull(groups.membership.current(groupId)).revision,
        )
        .put("pixel_chunked_skdm_and_broadcast_ms", pixelScaleSendMs)
        .put("pixel_distributed_peer_count", skMeta55.distributedToDevices.size)
        .put(
            "pixel_scale55_msg_id",
            requireNotNull(scalePixelMsgId).toString().lowercase(Locale.ROOT),
        )
        .put("ios_scale55_msg_id", requireNotNull(iosScaleMsg).id.toString().lowercase(Locale.ROOT))
}

/**
 * Scenario 6 Parts B (Re-Invite after Kick), C (Voluntary `leaveV2` -> Re-Invite), and D (3rd Admin
 * `DELETE /v1/me` Control Retention `A-P1-2`).
 */
internal suspend fun CrossPlatformLiveE2EDeviceTest.runScenario6PartsBCDReinviteAndAdminDelete(
    chat: ChatSession,
    groups: GroupsSession,
    vault: MessageVault,
    iosId: UUID,
    groupId: UUID,
    scale: GroupsV2ScaleE2EConfig,
): JSONObject {
    val gidLower = groupId.toString().lowercase(Locale.ROOT)

    // --- Part B (continued): Re-Invite iPhone SE after Kick into the EXACT SAME groupId (R4-P0-5)
    // ---
    log(
        "Scenario 6 Part B: Waiting for iPhone SE kick verification before re-inviting into $groupId"
    )
    withTimeout(90_000L) {
        while (
            chat.messages(iosId).none {
                !it.outgoing && it.text == "E2E_S6_KICK_VERIFIED:$gidLower"
            }
        ) {
            delay(350L)
            chat.synchronize()
        }
    }

    val beforePostKickInvite = syncFullV2Snapshot(groups, groupId)
    check(groups.invite(beforePostKickInvite, iosId)) {
        "Scenario 6 Part B post-kick re-invite failed: ${groups.notice.orEmpty()}"
    }
    withTimeout(60_000L) {
        while (syncFullV2Snapshot(groups, groupId).members.none { it.id == iosId }) {
            delay(400L)
        }
    }
    val afterKickRejoin = syncFullV2Snapshot(groups, groupId)
    groups.approveJoin(afterKickRejoin, iosId)
    check(groups.approved(groupId, iosId)) {
        "Scenario 6 Part B post-kick approveJoin failed: ${groups.notice.orEmpty()}"
    }
    log(
        "Scenario 6 Part B: Approved iPhone SE post-kick re-join (rev=${groups.membership.current(groupId)?.revision})"
    )

    withTimeout(60_000L) {
        while (
            chat.messages(iosId).none {
                !it.outgoing && it.text == "E2E_S6_REINVITED_AFTER_KICK:$gidLower"
            }
        ) {
            delay(350L)
            chat.synchronize()
        }
    }

    var postKickPixelMsgId: UUID? = null
    check(
        groups.send(
            group = syncFullV2Snapshot(groups, groupId),
            text = "E2E_S6_POST_KICK_REINVITE_PIXEL",
            onCommitted = { postKickPixelMsgId = it.id },
        )
    ) {
        "Scenario 6 Part B post-kick broadcast failed: ${groups.notice.orEmpty()}"
    }
    var postKickIosMsg: co.fallsoft.vipi.groups.GroupMessage? = null
    withTimeout(60_000L) {
        while (postKickIosMsg == null) {
            delay(400L)
            chat.synchronize()
            groups.group(groupId)?.let { cur -> runCatching { groups.v2.syncGroupBroadcasts(cur) } }
            postKickIosMsg =
                groups.messages(groupId).firstOrNull {
                    it.sender == iosId &&
                        it.delivery == GroupDelivery.RECEIVED &&
                        it.text == "E2E_S6_POST_KICK_REINVITE_IOS"
                }
        }
    }
    log(
        "Scenario 6 Part B PASSED: Kick->Re-Invite round-trip verified " +
            "(pixel=${postKickPixelMsgId}, ios=${postKickIosMsg!!.id})"
    )

    // --- Part C: Voluntary leaveV2 on iPhone SE -> Re-Invite -> Resume Messaging (R4-P0-5 /
    // R4-P0-3) ---
    log("Scenario 6 Part C: Waiting for iPhone SE voluntary leaveV2 signal")
    withTimeout(90_000L) {
        while (
            chat.messages(iosId).none { !it.outgoing && it.text == "E2E_S6_LEFT_V2:$gidLower" }
        ) {
            delay(350L)
            chat.synchronize()
        }
    }
    withTimeout(60_000L) {
        while (true) {
            chat.synchronize()
            val fresh = syncFullV2Snapshot(groups, groupId)
            runCatching { groups.v2.syncGroupBroadcasts(fresh) }
            val approved = groups.membership.current(groupId)
            if (
                approved != null &&
                    approved.revision >= 9 &&
                    approved.members.none { it.id == iosId }
            ) {
                break
            }
            delay(400L)
        }
    }

    val beforePostLeaveInvite = syncFullV2Snapshot(groups, groupId)
    check(groups.invite(beforePostLeaveInvite, iosId)) {
        "Scenario 6 Part C post-leave re-invite failed: ${groups.notice.orEmpty()}"
    }
    withTimeout(60_000L) {
        while (syncFullV2Snapshot(groups, groupId).members.none { it.id == iosId }) {
            delay(400L)
        }
    }
    val afterLeaveRejoin = syncFullV2Snapshot(groups, groupId)
    groups.approveJoin(afterLeaveRejoin, iosId)
    check(groups.approved(groupId, iosId)) {
        "Scenario 6 Part C post-leave approveJoin failed: ${groups.notice.orEmpty()}"
    }
    log(
        "Scenario 6 Part C: Approved iPhone SE post-leave re-join (rev=${groups.membership.current(groupId)?.revision})"
    )

    withTimeout(60_000L) {
        while (
            chat.messages(iosId).none {
                !it.outgoing && it.text == "E2E_S6_REINVITED_AFTER_LEAVE:$gidLower"
            }
        ) {
            delay(350L)
            chat.synchronize()
        }
    }

    var postLeavePixelMsgId: UUID? = null
    check(
        groups.send(
            group = syncFullV2Snapshot(groups, groupId),
            text = "E2E_S6_POST_LEAVE_REINVITE_PIXEL",
            onCommitted = { postLeavePixelMsgId = it.id },
        )
    ) {
        "Scenario 6 Part C post-leave broadcast failed: ${groups.notice.orEmpty()}"
    }
    var postLeaveIosMsg: co.fallsoft.vipi.groups.GroupMessage? = null
    withTimeout(60_000L) {
        while (postLeaveIosMsg == null) {
            delay(400L)
            chat.synchronize()
            groups.group(groupId)?.let { cur -> runCatching { groups.v2.syncGroupBroadcasts(cur) } }
            postLeaveIosMsg =
                groups.messages(groupId).firstOrNull {
                    it.sender == iosId &&
                        it.delivery == GroupDelivery.RECEIVED &&
                        it.text == "E2E_S6_POST_LEAVE_REINVITE_IOS"
                }
        }
    }
    log(
        "Scenario 6 Part C PASSED: Voluntary leaveV2->Re-Invite round-trip verified " +
            "(pixel=${postLeavePixelMsgId}, ios=${postLeaveIosMsg!!.id})"
    )

    // --- Part D: Real 3rd Admin DELETE /v1/me Retaining kind="control" Hash Chain (A-P1-2) ---
    val memberId = scale.memberAccountId
    val memberIdLower = memberId.toString().lowercase(Locale.ROOT)
    log(
        "Scenario 6 Part D: Inviting & promoting 3rd Admin ($memberIdLower) for DELETE /v1/me control retention proof"
    )
    check(groups.invite(syncFullV2Snapshot(groups, groupId), memberId)) {
        "Scenario 6 Part D invite 3rd admin failed: ${groups.notice.orEmpty()}"
    }
    withTimeout(60_000L) {
        while (syncFullV2Snapshot(groups, groupId).members.none { it.id == memberId }) {
            delay(400L)
        }
    }
    groups.approveJoin(syncFullV2Snapshot(groups, groupId), memberId)
    check(groups.approved(groupId, memberId)) {
        "Scenario 6 Part D approveJoin 3rd admin failed: ${groups.notice.orEmpty()}"
    }
    check(
        groups.change(
            syncFullV2Snapshot(groups, groupId),
            "PATCH",
            "/members/$memberId",
            mapOf("role" to "admin"),
        )
    ) {
        "Scenario 6 Part D promote 3rd admin failed: ${groups.notice.orEmpty()}"
    }
    val revBeforeDelete = requireNotNull(groups.membership.current(groupId)).revision
    assertEquals("Expected revision 12 after promoting 3rd admin", 12, revBeforeDelete)

    // Wait for BOTH Pixel 6 to receive 3rd Admin's SKDM AND iPhone SE to pause offline
    val memberPeerGenKey = "$gidLower/$memberIdLower"
    withTimeout(90_000L) {
        while (true) {
            chat.synchronize()
            val hasMemberSkdm = vault.transaction {
                vault.get("group-sk-peer-gen", memberPeerGenKey) != null
            }
            val iosOfflineReady =
                chat.messages(iosId).any {
                    !it.outgoing && it.text == "E2E_S6_OFFLINE_READY:$gidLower"
                }
            if (hasMemberSkdm && iosOfflineReady) break
            delay(350L)
        }
    }

    // Trigger 3rd Admin sidecar to broadcast kind="message" + kind="control" (TITLE_ROTATED) and
    // run DELETE /v1/me!
    chat.sendWithFeatures("E2E_S6_FIRE_ADMIN_DELETE", memberId, ChatFeatures.EMPTY, silent = true)
    chat.synchronize()
    log("Scenario 6 Part D: Fired E2E_S6_FIRE_ADMIN_DELETE trigger; waiting for PG16 DELETE /v1/me")

    withTimeout(90_000L) {
        while (syncFullV2Snapshot(groups, groupId).members.any { it.id == memberId }) {
            delay(400L)
        }
    }
    // Wake offline iPhone SE now that 3rd Admin is completely deleted on PG16
    chat.sendWithFeatures(
        "E2E_S6_ADMIN_DELETED:$gidLower",
        iosId,
        ChatFeatures.EMPTY,
        silent = true,
    )
    chat.synchronize()

    withTimeout(60_000L) {
        while ((groups.membership.current(groupId)?.revision ?: 0) < 13) {
            val fresh = syncFullV2Snapshot(groups, groupId)
            runCatching { groups.v2.syncGroupBroadcasts(fresh) }
            delay(350L)
        }
    }
    val afterDeleteSnap = syncFullV2Snapshot(groups, groupId)
    val revAfterDelete = requireNotNull(groups.membership.current(groupId)).revision
    assertEquals(
        "Expected revision 13 after chaining deleted admin's retained control",
        13,
        revAfterDelete,
    )
    assertFalse(
        "Must have zero membership conflict after deleted admin control",
        groups.hasMembershipConflict(groupId),
    )
    assertEquals(
        "Pixel 6 must resolve deleted admin's TITLE_ROTATED encrypted title",
        scale.deletedAdminTitle,
        afterDeleteSnap.title,
    )
    val nonControlLeak =
        groups.messages(groupId).any { it.text.contains("E2E_S6_DELETED_ADMIN_NON_CONTROL_MSG") }
    assertFalse(
        "Deleted admin non-control message must NOT be delivered after DELETE /v1/me",
        nonControlLeak,
    )
    log(
        "Scenario 6 Part D PASSED: Chained deleted admin retained control rev=$revBeforeDelete->$revAfterDelete " +
            "title='${afterDeleteSnap.title}' members=${afterDeleteSnap.members.size}"
    )

    return JSONObject()
        .put(
            "post_kick_reinvite_pixel_msg_id",
            requireNotNull(postKickPixelMsgId).toString().lowercase(Locale.ROOT),
        )
        .put(
            "post_kick_reinvite_ios_msg_id",
            requireNotNull(postKickIosMsg).id.toString().lowercase(Locale.ROOT),
        )
        .put(
            "post_leave_reinvite_pixel_msg_id",
            requireNotNull(postLeavePixelMsgId).toString().lowercase(Locale.ROOT),
        )
        .put(
            "post_leave_reinvite_ios_msg_id",
            requireNotNull(postLeaveIosMsg).id.toString().lowercase(Locale.ROOT),
        )
        .put("third_admin_id", memberIdLower)
        .put("rev_before_admin_delete", revBeforeDelete)
        .put("rev_after_admin_delete", revAfterDelete)
        .put("title_after_admin_delete", afterDeleteSnap.title)
        .put("membership_conflict_after_admin_delete", groups.hasMembershipConflict(groupId))
        .put("deleted_admin_non_control_leaked", nonControlLeak)
        .put("final_member_count", afterDeleteSnap.members.size)
}
