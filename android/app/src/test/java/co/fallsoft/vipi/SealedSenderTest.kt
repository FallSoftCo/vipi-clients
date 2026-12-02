package co.fallsoft.vipi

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
    fun groupControlActionSupportsRename() {
        assertEquals("rename", GroupControlAction.RENAME.wire)
    }
}
