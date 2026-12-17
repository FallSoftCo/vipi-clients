import Foundation
import VipiCore
import XCTest
@testable import Vipi

extension CrossPlatformLiveE2ETests {

    // MARK: - Scenario 6 Part A: 55-Member Live PG16 Group Fan-Out

    func runScenario6PartAScale55(
        chat: ChatSession,
        groups: GroupsSession,
        me: UUID,
        pixelID: UUID,
        groupID: UUID,
        scale: GroupsV2ScaleConfig
    ) async throws -> [String: Any] {
        log("Scenario 6 Part A: Waiting for Pixel 6 to promote iPhone SE to admin (rev == 4)")
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_ios_promoted_admin") {
            await groups.syncGroupDelta(groupID)
            let rev = (try? groups.membership.current(groupID))?.revision ?? 0
            let myRole = groups.snapshot(groupID)?.role(for: me)
            return rev >= 4 && myRole == .admin
        }

        // Wait for live PG16 sidecar to inject 53 real Curve25519+Kyber-1024 join_requested rows
        var detailWithReqs: GroupSnapshot?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_53_join_requests") {
            let detail = try await groups.api.detail(groupID)
            if (detail.join_requests?.count ?? 0) >= scale.seeded_peer_count {
                detailWithReqs = detail
                return true
            }
            return false
        }
        let snapWithReqs = try XCTUnwrap(detailWithReqs)
        try groups.put(snapWithReqs)
        let reqIDs = (snapWithReqs.join_requests ?? []).map(\.id)
        XCTAssertEqual(reqIDs.count, scale.seeded_peer_count, "Expected 53 real PG16 join requests")
        log("Scenario 6 Part A: Approving \(reqIDs.count) real PG16 peers (50 + 3 batches, >50 /keys/claim chunking)")

        let t0 = ContinuousClock.now
        let approvedAll = await groups.approvePendingJoinRequests(snapWithReqs, requestIDs: reqIDs)
        let elapsed = t0.duration(to: .now)
        let iosApproveMs = Int(
            elapsed.components.seconds * 1_000 + elapsed.components.attoseconds / 1_000_000_000_000_000)
        XCTAssertTrue(approvedAll, groups.notice ?? "Scenario 6 Part A approvePendingJoinRequests(53) failed")

        let fresh55 = try await groups.api.detail(groupID)
        try groups.put(fresh55)
        XCTAssertEqual(
            fresh55.members.count, scale.expected_large_group_size,
            "Expected \(scale.expected_large_group_size) members in live PG16 v2 group")
        XCTAssertTrue(fresh55.largeRoomBehavior.isLargeGroup, "55-member group must activate largeRoomBehavior")
        XCTAssertEqual(
            fresh55.resolvedPushLevel, .mentions,
            "55-member group must shift push_level to mentions")
        let revAfterScale = try XCTUnwrap(try groups.membership.current(groupID)).revision
        XCTAssertEqual(revAfterScale, 6, "Expected membership revision == 6 after 50 + 3 ADD batches")
        let iosDistCount = (try? groups.v2.senderKeys.meta(for: groupID)?.distributed_to_devices.count) ?? 0
        XCTAssertEqual(
            iosDistCount, scale.expected_large_group_size - 1,
            "iPhone SE Sender Key must be distributed to all 54 peers")
        log(
            "Scenario 6 Part A: Approved 53 peers in \(iosApproveMs)ms "
                + "(members=\(fresh55.members.count), rev=\(revAfterScale), distributed=\(iosDistCount))"
        )

        // Receive Pixel 6's 55-member broadcast (forces Pixel 6 50+3 chunked /keys/claim + 53 SKDMs!)
        var pixelScaleMsg: GroupMessage?
        try await waitUntil(timeoutSeconds: 180, pollIntervalMs: 400, label: "s6_scale55_pixel_msg") {
            await groups.syncGroupDelta(groupID)
            pixelScaleMsg = groups.messages(groupID).first {
                $0.sender == pixelID && $0.delivery == .received && $0.text == "E2E_S6_SCALE55_PIXEL"
            }
            return pixelScaleMsg != nil
        }

        let sentIosScale = await groups.send(fresh55, text: "E2E_S6_SCALE55_IOS", silent: false)
        XCTAssertTrue(sentIosScale, groups.notice ?? "Scenario 6 Part A iPhone SE 55-member broadcast failed")
        let iosScaleMsg = try XCTUnwrap(
            groups.messages(groupID).last { $0.sender == me && $0.text == "E2E_S6_SCALE55_IOS" })
        log("Scenario 6 Part A PASSED: 55-member bidirectional broadcasts verified")

        return [
            "member_count": fresh55.members.count,
            "is_large_group": fresh55.largeRoomBehavior.isLargeGroup,
            "push_level": fresh55.resolvedPushLevel.rawValue,
            "membership_revision_after_scale": revAfterScale,
            "ios_approve_53_and_skdm_ms": iosApproveMs,
            "ios_distributed_peer_count": iosDistCount,
            "pixel_scale55_msg_id": try XCTUnwrap(pixelScaleMsg).id.uuidString.lowercased(),
            "ios_scale55_msg_id": iosScaleMsg.id.uuidString.lowercased()
        ]
    }

    // MARK: - Scenario 6 Parts B (Re-Invite), C (Voluntary leaveV2 -> Re-Invite), D (3rd Admin DELETE /v1/me)

    func runScenario6PartsBCDReinviteAndAdminDelete(
        chat: ChatSession,
        groups: GroupsSession,
        vault: MessageVault,
        me: UUID,
        pixelID: UUID,
        groupID: UUID,
        scale: GroupsV2ScaleConfig
    ) async throws -> [String: Any] {
        let gidLower = groupID.uuidString.lowercased()

        // --- Part B (continued): Signal kick verification -> accept re-invite -> bidirectional messaging ---
        try chat.send("E2E_S6_KICK_VERIFIED:\(gidLower)", peer: pixelID, silent: true)
        await chat.synchronize()
        log("Scenario 6 Part B: Waiting for Pixel 6 post-kick re-invitation into same group \(gidLower)")

        var postKickInv: GroupInvitation?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400, label: "s6_post_kick_reinvite") {
            await groups.refresh()
            postKickInv = groups.invitations.first { $0.group_id == groupID }
            return postKickInv != nil
        }
        await groups.answer(try XCTUnwrap(postKickInv), accept: true)
        XCTAssertNil(groups.notice, groups.notice ?? "Scenario 6 Part B post-kick accept failed")

        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 450, label: "s6_post_kick_bootstrap") {
            await chat.synchronize()
            let rev = (try? groups.membership.current(groupID))?.revision ?? 0
            return rev >= 8 && groups.approved(groupID, person: me) && groups.approved(groupID, person: pixelID)
        }
        try chat.send("E2E_S6_REINVITED_AFTER_KICK:\(gidLower)", peer: pixelID, silent: true)
        await chat.synchronize()

        var postKickPixelMsg: GroupMessage?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_post_kick_pixel_msg") {
            await groups.syncGroupDelta(groupID)
            postKickPixelMsg = groups.messages(groupID).first {
                $0.sender == pixelID && $0.delivery == .received && $0.text == "E2E_S6_POST_KICK_REINVITE_PIXEL"
            }
            return postKickPixelMsg != nil
        }

        let snapAfterKickRejoin = try await groups.api.detail(groupID)
        try groups.put(snapAfterKickRejoin)
        let sentPostKickIos = await groups.send(
            snapAfterKickRejoin, text: "E2E_S6_POST_KICK_REINVITE_IOS", silent: false)
        XCTAssertTrue(sentPostKickIos, groups.notice ?? "Scenario 6 Part B post-kick iPhone SE reply failed")
        let postKickIosMsg = try XCTUnwrap(
            groups.messages(groupID).last { $0.sender == me && $0.text == "E2E_S6_POST_KICK_REINVITE_IOS" })
        log("Scenario 6 Part B PASSED: Kick->Re-Invite round-trip verified on iPhone SE")

        // --- Part C: Voluntary leaveV2 -> verify 404 -> accept re-invite -> bidirectional messaging ---
        let snapBeforeLeave = try await groups.api.detail(groupID)
        try groups.put(snapBeforeLeave)
        let leftV2 = await groups.leave(snapBeforeLeave)
        XCTAssertTrue(leftV2, groups.notice ?? "Scenario 6 Part C voluntary leaveV2 failed")
        XCTAssertFalse(groups.isActive(groupID), "Group must be inactive immediately after voluntary leaveV2")

        var leaveFetchStatus = 0
        var leaveFetchCode = ""
        do {
            _ = try await groups.api.fetchBroadcasts(groupID: groupID, afterSeq: 0)
            XCTFail("Expected HTTP 404 group_unavailable on fetchBroadcasts after leaveV2")
        } catch let failure as ServiceFailure {
            leaveFetchStatus = failure.status
            leaveFetchCode = failure.code
        }
        XCTAssertEqual(leaveFetchStatus, 404, "Expected HTTP 404 after voluntary leaveV2")
        XCTAssertEqual(leaveFetchCode, "group_unavailable", "Expected group_unavailable after voluntary leaveV2")

        try chat.send("E2E_S6_LEFT_V2:\(gidLower)", peer: pixelID, silent: true)
        await chat.synchronize()
        log("Scenario 6 Part C: Voluntary leaveV2 verified (404 \(leaveFetchCode)). Waiting for post-leave re-invite")

        var postLeaveInv: GroupInvitation?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 400, label: "s6_post_leave_reinvite") {
            await groups.refresh()
            postLeaveInv = groups.invitations.first { $0.group_id == groupID }
            return postLeaveInv != nil
        }
        await groups.answer(try XCTUnwrap(postLeaveInv), accept: true)
        XCTAssertNil(groups.notice, groups.notice ?? "Scenario 6 Part C post-leave accept failed")

        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 450, label: "s6_post_leave_bootstrap") {
            await chat.synchronize()
            let rev = (try? groups.membership.current(groupID))?.revision ?? 0
            return rev >= 10 && groups.approved(groupID, person: me) && groups.approved(groupID, person: pixelID)
        }
        try chat.send("E2E_S6_REINVITED_AFTER_LEAVE:\(gidLower)", peer: pixelID, silent: true)
        await chat.synchronize()

        var postLeavePixelMsg: GroupMessage?
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_post_leave_pixel_msg") {
            await groups.syncGroupDelta(groupID)
            postLeavePixelMsg = groups.messages(groupID).first {
                $0.sender == pixelID && $0.delivery == .received && $0.text == "E2E_S6_POST_LEAVE_REINVITE_PIXEL"
            }
            return postLeavePixelMsg != nil
        }

        let snapAfterLeaveRejoin = try await groups.api.detail(groupID)
        try groups.put(snapAfterLeaveRejoin)
        let sentPostLeaveIos = await groups.send(
            snapAfterLeaveRejoin, text: "E2E_S6_POST_LEAVE_REINVITE_IOS", silent: false)
        XCTAssertTrue(sentPostLeaveIos, groups.notice ?? "Scenario 6 Part C post-leave iPhone SE reply failed")
        let postLeaveIosMsg = try XCTUnwrap(
            groups.messages(groupID).last { $0.sender == me && $0.text == "E2E_S6_POST_LEAVE_REINVITE_IOS" })
        log("Scenario 6 Part C PASSED: Voluntary leaveV2->Re-Invite round-trip verified on iPhone SE")

        // --- Part D: Offline Member Chaining Retained kind="control" After 3rd Admin DELETE /v1/me (A-P1-2) ---
        let memberID = try XCTUnwrap(UUID(uuidString: scale.member_account_id))
        let memberPeerGenKey = "\(gidLower)/\(memberID.uuidString.lowercased())"
        log("Scenario 6 Part D: Waiting for 3rd Admin promotion (rev == 12) + 3rd Admin SKDM")
        try await waitUntil(timeoutSeconds: 90, pollIntervalMs: 400, label: "s6_third_admin_ready") {
            await chat.synchronize()
            await groups.syncGroupDelta(groupID)
            let rev = (try? groups.membership.current(groupID))?.revision ?? 0
            let hasMemberSkdm =
                (try? vault.readTransaction {
                    try vault.get("group-sk-peer-gen", memberPeerGenKey) != nil
                }) ?? false
            return rev >= 12 && hasMemberSkdm
        }
        let revBeforeDelete = try XCTUnwrap(try groups.membership.current(groupID)).revision

        // Signal Pixel 6 that iPhone SE is now going truly offline (stop ForegroundEvents + zero
        // chat/group broadcast sync until PG16 commits 3rd Admin DELETE /v1/me!)
        try chat.send("E2E_S6_OFFLINE_READY:\(gidLower)", peer: pixelID, silent: true)
        await chat.synchronize()
        chat.setForeground(false)
        defer { chat.setForeground(true) }
        log("Scenario 6 Part D: Truly offline (rev=\(revBeforeDelete)). Waiting for PG16 3rd Admin DELETE /v1/me")

        // Poll ONLY server roster membership (without touching broadcasts or running groups.synchronize())
        // so iPhone SE remains strictly offline across 3rd Admin's broadcasts AND DELETE /v1/me!
        try await waitUntil(timeoutSeconds: 90, pollIntervalMs: 400, label: "s6_admin_deleted_on_pg16") {
            let detail = try await groups.api.detail(groupID)
            return !detail.members.contains { $0.user_id == memberID }
        }
        chat.setForeground(true)

        // Wake up AFTER 3rd Admin is completely deleted on PG16: syncGroupDelta must preserve
        // deleted admin's inbound Sender Key during roster departure detection and chain rev 12 -> 13!
        try await waitUntil(timeoutSeconds: 60, pollIntervalMs: 350, label: "s6_chain_deleted_admin_control") {
            await groups.syncGroupDelta(groupID)
            let rev = (try? groups.membership.current(groupID))?.revision ?? 0
            return rev >= 13
        }
        let freshAfterDelete = try await groups.api.detail(groupID)
        try groups.put(freshAfterDelete)
        let resolvedSnap = try XCTUnwrap(groups.snapshot(groupID))
        let revAfterDelete = try XCTUnwrap(try groups.membership.current(groupID)).revision
        XCTAssertEqual(revAfterDelete, 13, "Offline iPhone SE must chain deleted admin retained control to rev 13")
        XCTAssertFalse(
            groups.hasMembershipConflict(groupID),
            "Offline iPhone SE must have zero membership conflict after deleted admin control")
        XCTAssertEqual(
            resolvedSnap.title, scale.deleted_admin_title,
            "Offline iPhone SE must resolve deleted admin TITLE_ROTATED encrypted title")
        let nonControlLeak = groups.messages(groupID).contains {
            $0.text.contains("E2E_S6_DELETED_ADMIN_NON_CONTROL_MSG")
        }
        XCTAssertFalse(nonControlLeak, "Deleted admin non-control message must NOT arrive after DELETE /v1/me")
        log(
            "Scenario 6 Part D PASSED on iPhone SE: chained rev=\(revBeforeDelete)->\(revAfterDelete) "
                + "title='\(resolvedSnap.title)' members=\(resolvedSnap.members.count)"
        )

        return [
            "post_kick_reinvite_pixel_msg_id": try XCTUnwrap(postKickPixelMsg).id.uuidString.lowercased(),
            "post_kick_reinvite_ios_msg_id": postKickIosMsg.id.uuidString.lowercased(),
            "leave_v2_succeeded": leftV2,
            "leave_v2_fetch_http_status": leaveFetchStatus,
            "leave_v2_fetch_error_code": leaveFetchCode,
            "post_leave_reinvite_pixel_msg_id": try XCTUnwrap(postLeavePixelMsg).id.uuidString.lowercased(),
            "post_leave_reinvite_ios_msg_id": postLeaveIosMsg.id.uuidString.lowercased(),
            "third_admin_id": memberID.uuidString.lowercased(),
            "rev_before_admin_delete": revBeforeDelete,
            "rev_after_admin_delete": revAfterDelete,
            "title_after_admin_delete": resolvedSnap.title,
            "membership_conflict_after_admin_delete": groups.hasMembershipConflict(groupID),
            "deleted_admin_non_control_leaked": nonControlLeak,
            "final_member_count": resolvedSnap.members.count
        ]
    }
}
