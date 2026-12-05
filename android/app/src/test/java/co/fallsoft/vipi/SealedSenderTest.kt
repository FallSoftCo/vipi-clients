package co.fallsoft.vipi

import co.fallsoft.vipi.crypto.VipiTrustRoot
import co.fallsoft.vipi.groups.GroupApprovedPerson
import co.fallsoft.vipi.groups.GroupApprovedRoster
import co.fallsoft.vipi.groups.GroupControlAction
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupRosterTransition
import co.fallsoft.vipi.groups.GroupTitleCrypto
import java.util.Base64
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SealedSenderTest {
    @Test
    fun pinnedProductionTrustRootHasExpectedCurve25519LengthAndPrefix() {
        val raw = Base64.getDecoder().decode(VipiTrustRoot.PRODUCTION_PUBLIC_KEY_BASE64)
        assertEquals(33, raw.size)
        assertEquals(0x05.toByte(), raw[0])
    }

    @Test
    fun groupTitleCryptoRoundTripsAndRejectsWrongKeyOrTampering() {
        val key1 = GroupTitleCrypto.newKey()
        val key2 = GroupTitleCrypto.newKey()
        assertEquals(32, key1.size)
        assertFalse(key1.contentEquals(key2))

        val sealed = GroupTitleCrypto.encrypt("Bilingual Lounge — ☕", key1)
        assertTrue(sealed.size >= 29)
        assertEquals("Bilingual Lounge — ☕", GroupTitleCrypto.decrypt(sealed, key1))
        assertNull(GroupTitleCrypto.decrypt(sealed, key2))

        val tampered = sealed.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xff).toByte()
        assertNull(GroupTitleCrypto.decrypt(tampered, key1))
    }

    @Test
    fun groupRosterTransitionComparesByteKeysByContent() {
        val actor = UUID.randomUUID()
        val k1 = GroupTitleCrypto.newKey()
        val k1Copy = k1.copyOf()
        val k2 = GroupTitleCrypto.newKey()
        val a =
            GroupRosterTransition(
                actor = actor,
                action = GroupControlAction.RENAME,
                target = actor,
                fromRevision = 1,
                toRevision = 2,
                serverEpoch = 2,
                previousMembers = emptyList(),
                members = emptyList(),
                titleKey = k1,
            )
        val b = a.copy(titleKey = k1Copy)
        val c = a.copy(titleKey = k2)
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
    }

    @Test
    fun groupRosterTransitionValidatesRenameAuthorization() {
        val owner = UUID.randomUUID()
        val admin = UUID.randomUUID()
        val member = UUID.randomUUID()
        val group = UUID.randomUUID()
        val key = GroupTitleCrypto.newKey()
        val roster =
            GroupApprovedRoster(
                group = group,
                revision = 1,
                members =
                    listOf(
                        GroupApprovedPerson(owner, GroupRole.OWNER),
                        GroupApprovedPerson(admin, GroupRole.ADMIN),
                        GroupApprovedPerson(member, GroupRole.MEMBER),
                    ),
            )

        val ownerRename =
            GroupRosterTransition(
                actor = owner,
                action = GroupControlAction.RENAME,
                target = owner,
                fromRevision = 1,
                toRevision = 2,
                serverEpoch = 2,
                previousMembers = roster.members,
                members = roster.members,
                titleKey = key,
            )
        assertEquals(2, ownerRename.validated(group, roster, owner).revision)

        val adminRename = ownerRename.copy(actor = admin, target = admin)
        assertEquals(2, adminRename.validated(group, roster, admin).revision)

        val memberRename = ownerRename.copy(actor = member, target = member)
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
            memberRename.validated(group, roster, member)
        }
    }
}
