package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.GentleRecastCore
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GentleRecastStoreUnitTest {
    private class InMemoryVault(override val account: UUID = UUID.randomUUID()) : VaultStore {
        private val data = HashMap<Pair<String, String>, ByteArray>()

        override fun <T> transaction(block: () -> T): T = block()

        override fun <T> readTransaction(block: () -> T): T = block()

        override fun get(kind: String, id: String): ByteArray? = data[kind to id]?.copyOf()

        override fun put(kind: String, id: String, value: ByteArray) {
            data[kind to id] = value.copyOf()
        }

        override fun remove(kind: String, id: String) {
            data.remove(kind to id)
        }

        override fun ids(kind: String): List<String> =
            data.keys.filter { it.first == kind }.map { it.second }.sorted()

        override fun pageIDs(
            kind: String,
            prefix: String,
            before: String?,
            limit: Int,
        ): List<String> =
            ids(kind)
                .filter { it.startsWith(prefix) && (before == null || it < before) }
                .takeLast(limit)
    }

    @Test
    fun dropsRecastWhenDefaultOffOrUntrustedAndStoresOnlyWhenOptedIn() {
        val vault = InMemoryVault()
        val peer = UUID.randomUUID()
        val msgId = UUID.randomUUID().toString()
        val payload =
            GentleRecastCore.Payload.create(
                targetMessageId = msgId,
                suggestedText = "Fui al mercado ayer",
                note = "Past tense of ir is fui",
                language = "es",
            )!!
        val wire = GentleRecastStore.encodeAuxiliaryJson(payload)

        // 1. Default OFF -> silently dropped even for trusted peer
        assertFalse(
            GentleRecastStore.receiveDirectInTransaction(
                vault = vault,
                sender = peer,
                rawField = wire,
                isTrusted = true,
                isBlocked = false,
                hasUnreviewedIdentityChange = false,
                nowMs = 1_700_000_000_000L,
            )
        )
        assertNull(GentleRecastStore.readForMessage(vault, peer, msgId))

        // 2. Enable opt-in -> still blocked if peer is untrusted or blocked or identity changed
        PeerLearningContextStore.setGentleRecastsAllowed(
            vault = vault,
            ref = ConversationRef.Direct(peer),
            enabled = true,
            now = 1_700_000_000_500L,
        )
        assertFalse(
            GentleRecastStore.receiveDirectInTransaction(
                vault = vault,
                sender = peer,
                rawField = wire,
                isTrusted = false,
                isBlocked = false,
                hasUnreviewedIdentityChange = false,
                nowMs = 1_700_000_001_000L,
            )
        )
        assertFalse(
            GentleRecastStore.receiveDirectInTransaction(
                vault = vault,
                sender = peer,
                rawField = wire,
                isTrusted = true,
                isBlocked = true,
                hasUnreviewedIdentityChange = false,
                nowMs = 1_700_000_001_000L,
            )
        )
        assertFalse(
            GentleRecastStore.receiveDirectInTransaction(
                vault = vault,
                sender = peer,
                rawField = wire,
                isTrusted = true,
                isBlocked = false,
                hasUnreviewedIdentityChange = true,
                nowMs = 1_700_000_001_000L,
            )
        )

        // 3. Malformed payload is ignored gracefully without throwing
        assertFalse(
            GentleRecastStore.receiveDirectInTransaction(
                vault = vault,
                sender = peer,
                rawField = JSONObject().put("version", 99).put("target_message_id", "not-a-uuid"),
                isTrusted = true,
                isBlocked = false,
                hasUnreviewedIdentityChange = false,
                nowMs = 1_700_000_001_500L,
            )
        )

        // 4. Trusted + opted-in + valid payload -> stored and readable
        assertTrue(
            GentleRecastStore.receiveDirectInTransaction(
                vault = vault,
                sender = peer,
                rawField = wire,
                isTrusted = true,
                isBlocked = false,
                hasUnreviewedIdentityChange = false,
                nowMs = 1_700_000_002_000L,
            )
        )
        val stored = GentleRecastStore.readForMessage(vault, peer, msgId)
        assertNotNull(stored)
        assertEquals("Fui al mercado ayer", stored!!.suggestedText)
        assertEquals("Past tense of ir is fui", stored.note)
        assertEquals("es", stored.language)

        // 5. Clear peer leaves zero residue
        vault.transaction { GentleRecastStore.clearPeerInTransaction(vault, peer) }
        assertNull(GentleRecastStore.readForMessage(vault, peer, msgId))
    }
}
