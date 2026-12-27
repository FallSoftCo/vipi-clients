package co.fallsoft.vipi.groups

import co.fallsoft.vipi.TestVaultStore
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsV2InviteReconcileUnitTest {
    private class UnusedCryptoBackend : GroupsV2CryptoBackend {
        override val localDeviceId: UUID = UUID.randomUUID()

        override fun hasLocalSenderKeyInTransaction(groupId: UUID): Boolean = error("unused")

        override fun deleteLocalSenderKeyInTransaction(groupId: UUID) = error("unused")

        override fun createLocalSenderKeySkdmInTransaction(groupId: UUID): ByteArray =
            error("unused")

        override fun encryptBroadcastInTransaction(groupId: UUID, plaintext: ByteArray): ByteArray =
            error("unused")

        override fun decryptBroadcastInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            ciphertext: ByteArray,
        ): BroadcastDecryptResult = error("unused")

        override fun processSenderKeyDistributionInTransaction(
            groupId: UUID,
            senderUserId: UUID,
            skdmBytes: ByteArray,
        ) = error("unused")

        override fun containsPeerSessionInTransaction(peerId: UUID): Boolean = error("unused")

        override fun hasPeerSession(peerId: UUID): Boolean = error("unused")

        override fun deletePeerSessionInTransaction(peerId: UUID) = error("unused")

        override fun establishGroupPeer(
            peer: UUID,
            requestID: UUID,
            response: JSONObject,
            autoAcceptUnverifiedChange: Boolean,
        ) = error("unused")

        override fun sealPairwiseInTransaction(
            peerId: UUID,
            plaintext: ByteArray,
        ): Pair<Int, ByteArray> = error("unused")

        override fun openPairwiseInTransaction(
            peerId: UUID,
            cipherType: Int,
            ciphertext: ByteArray,
        ): ByteArray = error("unused")
    }

    private fun member(id: UUID, role: GroupRole = GroupRole.MEMBER, epoch: Int = 1) =
        GroupMember(
            id = id,
            name = "U-${id.toString().take(4)}",
            username = "u${id.toString().take(4).lowercase()}",
            role = role,
            joinedEpoch = epoch,
            device = UUID.randomUUID(),
        )

    @Test
    fun authorizedDirectInviteJoinReconcilesAndUnlocksBootstrap() {
        val owner = UUID.randomUUID()
        val invitee = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(owner)
        val store = GroupsStore(vault)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, UnusedCryptoBackend())

        val initial =
            GroupSnapshot(
                id = groupId,
                title = "Prod Live QA",
                epoch = 1,
                state = "active",
                members = listOf(member(owner, GroupRole.OWNER, 1)),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        membership.createdLocally(initial, groupId)
        vault.transaction {
            GroupsV2InviteAuth.recordAuthorizedInviteInTransaction(vault, groupId, invitee)
        }

        val afterAccept =
            GroupSnapshot(
                id = groupId,
                title = "Prod Live QA",
                epoch = 3,
                state = "active",
                members =
                    listOf(member(owner, GroupRole.OWNER, 1), member(invitee, GroupRole.MEMBER, 3)),
                invitations = emptyList(),
                protocolVersion = 2,
            )

        // Before reconciliation, buildBootstrapZlib returns null because approved != server.
        assertNull(GroupsV2BroadcastCodec.buildBootstrapZlib(afterAccept, membership, store, 1))

        val control = vault.transaction {
            GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault = vault,
                membership = membership,
                senderKeys = senderKeys,
                group = afterAccept,
                account = owner,
                nowMs = 1_700_000_000_000L,
            )
        }
        assertNotNull(control)
        assertEquals(CompactGroupControlAction.ADD, control!!.action)
        assertEquals(2, control.toRevision)

        val bootstrapZlib =
            GroupsV2BroadcastCodec.buildBootstrapZlib(afterAccept, membership, store, 1)
        assertNotNull(bootstrapZlib)
        val packet = BootstrapRosterPacket.decodeAndVerify(bootstrapZlib!!)
        assertEquals(groupId.toString().lowercase(), packet.groupId)
        assertEquals(3, packet.epoch)
        assertEquals(
            setOf(owner.toString().lowercase(), invitee.toString().lowercase()),
            packet.members.map { it.canonicalUserId }.toSet(),
        )
        assertTrue(
            vault
                .transaction {
                    GroupsV2InviteAuth.authorizedInvitedPeersInTransaction(vault, groupId)
                }
                .isEmpty()
        )
        assertEquals(1, listPendingV2Controls(vault, groupId).size)
    }

    @Test
    fun unauthorizedServerInjectedMemberFailsClosed() {
        val owner = UUID.randomUUID()
        val mallory = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(owner)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, UnusedCryptoBackend())

        val initial =
            GroupSnapshot(
                id = groupId,
                title = "Secret",
                epoch = 1,
                state = "active",
                members = listOf(member(owner, GroupRole.OWNER, 1)),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        membership.createdLocally(initial, groupId)

        val poisoned =
            GroupSnapshot(
                id = groupId,
                title = "Secret",
                epoch = 2,
                state = "active",
                members =
                    listOf(member(owner, GroupRole.OWNER, 1), member(mallory, GroupRole.MEMBER, 2)),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        val control = vault.transaction {
            GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault = vault,
                membership = membership,
                senderKeys = senderKeys,
                group = poisoned,
                account = owner,
                nowMs = 1_700_000_000_000L,
            )
        }
        assertNull(control)
        assertEquals(listOf(owner), membership.current(groupId)!!.members.map { it.id })
    }

    @Test
    fun legacyCachedInvitationHealsPreFixGroup() {
        val owner = UUID.randomUUID()
        val invitee = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(owner)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, UnusedCryptoBackend())

        val initial =
            GroupSnapshot(
                id = groupId,
                title = "Prod Live QA",
                epoch = 2,
                state = "active",
                members = listOf(member(owner, GroupRole.OWNER, 1)),
                invitations =
                    listOf(
                        GroupPendingInvitation(
                            id = UUID.randomUUID(),
                            user = invitee,
                            invitedBy = owner,
                            expiresAt = "2027-01-01T00:00:00Z",
                            state = "pending",
                        )
                    ),
                protocolVersion = 2,
            )
        membership.createdLocally(initial, groupId)

        val afterAccept =
            GroupSnapshot(
                id = groupId,
                title = "Prod Live QA",
                epoch = 3,
                state = "active",
                members =
                    listOf(member(owner, GroupRole.OWNER, 1), member(invitee, GroupRole.MEMBER, 3)),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        val control = vault.transaction {
            GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault = vault,
                membership = membership,
                senderKeys = senderKeys,
                group = afterAccept,
                account = owner,
                cachedSnapshot = initial,
                nowMs = 1_700_000_000_000L,
            )
        }
        assertNotNull(control)
        assertTrue(membership.current(groupId)!!.matches(afterAccept))
    }

    @Test
    fun roleEscalationFailsClosed() {
        val owner = UUID.randomUUID()
        val invitee = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val vault = TestVaultStore(owner)
        val membership = GroupsMembership(vault)
        val senderKeys = GroupsV2SenderKeys(vault, UnusedCryptoBackend())

        val initial =
            GroupSnapshot(
                id = groupId,
                title = "Escalation",
                epoch = 1,
                state = "active",
                members = listOf(member(owner, GroupRole.OWNER, 1)),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        membership.createdLocally(initial, groupId)
        vault.transaction {
            GroupsV2InviteAuth.recordAuthorizedInviteInTransaction(vault, groupId, invitee)
        }

        val escalated =
            GroupSnapshot(
                id = groupId,
                title = "Escalation",
                epoch = 2,
                state = "active",
                members =
                    listOf(member(owner, GroupRole.OWNER, 1), member(invitee, GroupRole.ADMIN, 2)),
                invitations = emptyList(),
                protocolVersion = 2,
            )
        val control = vault.transaction {
            GroupsV2InviteAuth.reconcileAuthorizedInviteJoinersInTransaction(
                vault = vault,
                membership = membership,
                senderKeys = senderKeys,
                group = escalated,
                account = owner,
                nowMs = 1_700_000_000_000L,
            )
        }
        assertNull(control)
    }
}
