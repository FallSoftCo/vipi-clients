import Foundation
import VipiCore
import XCTest

@testable import Vipi

final class GroupsV2InviteReconcileTests: XCTestCase {
    private func makeVault(account: UUID) throws -> MessageVault {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-gv2-invite-\(UUID().uuidString)")
        let vault = try MessageVault(account: account, directory: dir)
        addTeardownBlock {
            try? vault.close()
            KeychainStore.delete(account: "messages-" + account.uuidString.lowercased())
            try? FileManager.default.removeItem(at: dir)
        }
        return vault
    }

    private func makeCore(vault: MessageVault) throws -> MessagingCore {
        try MessagingCore(vault: vault)
    }

    private func member(_ id: UUID, role: GroupRole = .member, epoch: Int = 1) -> GroupMember {
        let short = String(id.uuidString.prefix(4))
        return GroupMember(
            user_id: id, display_name: "U-\(short)", username: "u\(short.lowercased())",
            role: role, joined_epoch: epoch, device_id: UUID())
    }

    func testAuthorizedDirectInviteJoinReconcilesAndUnlocksBootstrap() throws {
        let owner = UUID()
        let invitee = UUID()
        let groupID = UUID()
        let vault = try makeVault(account: owner)
        let core = try makeCore(vault: vault)
        let membership = GroupsMembership(vault: vault)
        let senderKeys = GroupsV2SenderKeys(vault: vault, core: core)
        let store = try GroupsStore(vault: vault)
        let worker = GroupsV2CryptoWorker(
            account: owner, deviceID: core.device.id, store: store,
            membership: membership, senderKeys: senderKeys)

        let initial = GroupSnapshot(
            id: groupID, title: "Prod Live QA", epoch: 1, state: "active",
            members: [member(owner, role: .owner, epoch: 1)], invitations: [], protocol_version: 2)
        try membership.createdLocally(initial, expectedID: groupID)
        try vault.transaction {
            try GroupsV2InviteAuth.recordAuthorizedInviteInTransaction(vault, groupID: groupID, userID: invitee)
        }

        let afterAccept = GroupSnapshot(
            id: groupID, title: "Prod Live QA", epoch: 3, state: "active",
            members: [member(owner, role: .owner, epoch: 1), member(invitee, role: .member, epoch: 3)],
            invitations: [], protocol_version: 2)

        // Before reconciliation, bootstrap packet cannot be built because approved != server.
        XCTAssertNil(try worker.buildBootstrapPacketZlib(for: afterAccept))

        let minted = try vault.transaction {
            try GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault: vault,
                membership: membership,
                senderKeys: senderKeys,
                group: afterAccept,
                account: owner,
                nowMs: 1_700_000_000_000)
        }
        let record = try XCTUnwrap(minted)
        XCTAssertEqual(record.control.action, .add)
        XCTAssertEqual(record.control.toRevision, 2)
        XCTAssertEqual(Set(record.newJoinerIDs), [invitee])

        // Approved roster now matches server, bootstrap packet succeeds, and authorized invite is cleared.
        let bootstrapBytes = try XCTUnwrap(worker.buildBootstrapPacketZlib(for: afterAccept))
        let packet = try BootstrapRosterPacket.decodeAndVerify(bootstrapBytes)
        XCTAssertEqual(packet.groupID, groupID.uuidString.lowercased())
        XCTAssertEqual(packet.epoch, 3)
        XCTAssertEqual(
            Set(packet.members.map(\.canonicalUserID)),
            [owner.uuidString.lowercased(), invitee.uuidString.lowercased()])

        let remainingInvites = try vault.readTransaction {
            try GroupsV2InviteAuth.authorizedInvitedPeersInTransaction(vault, groupID: groupID)
        }
        XCTAssertTrue(remainingInvites.isEmpty)

        // Outbox key matches canonical GroupsV2CryptoWorker format so flushPendingV2Controls picks it up.
        let pending = try worker.pendingControlOutbox(groupID: groupID)
        XCTAssertEqual(pending.count, 1)
        XCTAssertEqual(pending[0].id, record.id)
    }

    func testUnauthorizedServerInjectedMemberFailsClosed() throws {
        let owner = UUID()
        let mallory = UUID()
        let groupID = UUID()
        let vault = try makeVault(account: owner)
        let core = try makeCore(vault: vault)
        let membership = GroupsMembership(vault: vault)
        let senderKeys = GroupsV2SenderKeys(vault: vault, core: core)

        let initial = GroupSnapshot(
            id: groupID, title: "Secret", epoch: 1, state: "active",
            members: [member(owner, role: .owner, epoch: 1)], invitations: [], protocol_version: 2)
        try membership.createdLocally(initial, expectedID: groupID)

        let poisoned = GroupSnapshot(
            id: groupID, title: "Secret", epoch: 2, state: "active",
            members: [member(owner, role: .owner, epoch: 1), member(mallory, role: .member, epoch: 2)],
            invitations: [], protocol_version: 2)

        let minted = try vault.transaction {
            try GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault: vault,
                membership: membership,
                senderKeys: senderKeys,
                group: poisoned,
                account: owner,
                nowMs: 1_700_000_000_000)
        }
        XCTAssertNil(minted)
        let approved = try XCTUnwrap(try membership.current(groupID))
        XCTAssertEqual(approved.members.map(\.user_id), [owner])
    }

    func testRoleEscalationOrRemovalFailsClosed() throws {
        let owner = UUID()
        let invitee = UUID()
        let groupID = UUID()
        let vault = try makeVault(account: owner)
        let core = try makeCore(vault: vault)
        let membership = GroupsMembership(vault: vault)
        let senderKeys = GroupsV2SenderKeys(vault: vault, core: core)

        let initial = GroupSnapshot(
            id: groupID, title: "Escalation", epoch: 1, state: "active",
            members: [member(owner, role: .owner, epoch: 1)], invitations: [], protocol_version: 2)
        try membership.createdLocally(initial, expectedID: groupID)
        try vault.transaction {
            try GroupsV2InviteAuth.recordAuthorizedInviteInTransaction(vault, groupID: groupID, userID: invitee)
        }

        let escalated = GroupSnapshot(
            id: groupID, title: "Escalation", epoch: 2, state: "active",
            members: [member(owner, role: .owner, epoch: 1), member(invitee, role: .admin, epoch: 2)],
            invitations: [], protocol_version: 2)

        let minted = try vault.transaction {
            try GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault: vault,
                membership: membership,
                senderKeys: senderKeys,
                group: escalated,
                account: owner,
                nowMs: 1_700_000_000_000)
        }
        XCTAssertNil(minted)
    }

    func testLegacyCachedInvitationHealsPreFixGroup() throws {
        let owner = UUID()
        let invitee = UUID()
        let groupID = UUID()
        let vault = try makeVault(account: owner)
        let core = try makeCore(vault: vault)
        let membership = GroupsMembership(vault: vault)
        let senderKeys = GroupsV2SenderKeys(vault: vault, core: core)

        let initial = GroupSnapshot(
            id: groupID, title: "Prod Live QA", epoch: 2, state: "active",
            members: [member(owner, role: .owner, epoch: 1)],
            invitations: [
                GroupPendingInvitation(
                    id: UUID(), user_id: invitee, invited_by: owner,
                    expires_at: "2027-01-01T00:00:00Z", state: "pending")
            ],
            protocol_version: 2)
        try membership.createdLocally(initial, expectedID: groupID)

        let afterAccept = GroupSnapshot(
            id: groupID, title: "Prod Live QA", epoch: 3, state: "active",
            members: [member(owner, role: .owner, epoch: 1), member(invitee, role: .member, epoch: 3)],
            invitations: [], protocol_version: 2)

        let minted = try vault.transaction {
            try GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault: vault,
                membership: membership,
                senderKeys: senderKeys,
                group: afterAccept,
                account: owner,
                cachedSnapshot: initial,
                nowMs: 1_700_000_000_000)
        }
        XCTAssertNotNil(minted)
        let approved = try XCTUnwrap(try membership.current(groupID))
        XCTAssertTrue(approved.matches(afterAccept))
    }
}
