package co.fallsoft.vipi

import co.fallsoft.vipi.groups.GroupInviteLinkCrypto
import co.fallsoft.vipi.groups.GroupTitleCrypto
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupInviteLinkCryptoTest {
    @Test
    fun splitKeyDerivationAndZeroKnowledgePreviewRoundTrip() {
        val token = GroupInviteLinkCrypto.generateToken()
        assertEquals(43, token.length)
        assertTrue(Regex("[A-Za-z0-9_-]{43}").matches(token))

        val claim = GroupInviteLinkCrypto.claimToken(token)
        assertEquals(43, claim.length)
        assertNotEquals(token, claim)

        val claimHash = GroupInviteLinkCrypto.claimTokenHashHex(claim)
        assertEquals(64, claimHash.length)
        assertTrue(Regex("[0-9a-f]{64}").matches(claimHash))

        val groupId = UUID.randomUUID()
        val titleKey = GroupTitleCrypto.newKey()
        val ciphertext =
            GroupInviteLinkCrypto.encryptPreview(
                groupId = groupId,
                epoch = 4,
                title = "Coffee Club",
                titleKey = titleKey,
                linkToken = token,
            )

        val opened = GroupInviteLinkCrypto.decryptPreview(ciphertext, token)
        assertNotNull(opened)
        assertEquals(groupId, opened!!.groupId)
        assertEquals(4, opened.epoch)
        assertEquals("Coffee Club", opened.title)
        assertArrayEquals(titleKey, opened.titleKey)

        // Wrong token fails GCM authentication cleanly.
        val wrongToken = GroupInviteLinkCrypto.generateToken()
        assertNull(GroupInviteLinkCrypto.decryptPreview(ciphertext, wrongToken))
    }

    @Test
    fun deterministicCrossPlatformTestVector() {
        val token = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"
        val claim = GroupInviteLinkCrypto.claimToken(token)
        val claimHash = GroupInviteLinkCrypto.claimTokenHashHex(claim)
        // Matches Python hashlib.sha256(b"vipi-group-invite-claim-v1:" + b"A"*43)
        assertEquals("6TPNzoGr-VTKRVxzPod4n394HCA2ICoYdtc2Cwwz6RI", claim)
        assertEquals("b5a45186c898ec3b950028936de35b1126de08c039cb2a039751aea87d5b3472", claimHash)
    }
}
