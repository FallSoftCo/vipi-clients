package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.GentleRecastCore
import java.util.UUID
import org.json.JSONObject

internal data class StoredGentleRecast(
    val senderId: String,
    val targetMessageId: String,
    val suggestedText: String,
    val note: String?,
    val language: String?,
    val receivedAtMs: Long,
)

/**
 * Encrypted SQLCipher vault store and strict E2EE receiver/encoder for Wave 2B Opt-In Gentle Friend
 * Recasts (`$0` server cost, strictly E2EE inside `ChatPayload`, zero `100/24h` quota).
 *
 * Security invariants:
 * - Default OFF: incoming `gentle_recast` fields are silently ignored unless the peer is directly
 *   trusted, unblocked, has no unreviewed identity change, AND the local user explicitly opted in
 *   for this conversation via [PeerLearningContextStore.isGentleRecastsAllowedInTransaction].
 * - Malformed auxiliary payloads return `false` and NEVER discard the parent chat message.
 * - Stored strictly inside the encrypted [VaultStore] so conversation delete/block and account
 *   erasure leave zero residue.
 */
internal object GentleRecastStore {
    const val WIRE_FIELD_NAME = "gentle_recast"
    const val VAULT_KIND = "gentle-recast"

    private fun recordKey(peer: UUID, targetMessageId: String): String =
        "${peer.toString().lowercase()}:${targetMessageId.lowercase()}"

    fun encodeAuxiliaryJson(payload: GentleRecastCore.Payload): JSONObject =
        JSONObject()
            .put("version", payload.version)
            .put("target_message_id", payload.targetMessageId)
            .put("suggested_text", payload.suggestedText)
            .apply {
                payload.note?.let { put("note", it) }
                payload.language?.let { put("language", it) }
            }

    fun parseWireObject(rawField: Any?): GentleRecastCore.Payload? {
        val obj = rawField as? JSONObject ?: return null
        val version = obj.optInt("version", -1)
        val targetId = obj.optString("target_message_id", "")
        val suggested = obj.optString("suggested_text", "")
        val note = if (obj.has("note") && !obj.isNull("note")) obj.optString("note", "") else null
        val language =
            if (obj.has("language") && !obj.isNull("language")) obj.optString("language", "")
            else null
        return GentleRecastCore.Payload.create(
            version = version,
            targetMessageId = targetId,
            suggestedText = suggested,
            note = note,
            language = language,
        )
    }

    fun receiveDirectInTransaction(
        vault: VaultStore,
        sender: UUID,
        rawField: Any?,
        isTrusted: Boolean,
        isBlocked: Boolean,
        hasUnreviewedIdentityChange: Boolean,
        nowMs: Long,
    ): Boolean {
        if (!isTrusted || isBlocked || hasUnreviewedIdentityChange) return false
        val allowed =
            PeerLearningContextStore.isGentleRecastsAllowedInTransaction(
                vault = vault,
                ref = ConversationRef.Direct(sender),
            )
        if (!allowed) return false
        val payload = parseWireObject(rawField) ?: return false
        val stored =
            JSONObject()
                .put("sender_id", sender.toString().lowercase())
                .put("target_message_id", payload.targetMessageId)
                .put("suggested_text", payload.suggestedText)
                .put("received_at_ms", nowMs)
                .apply {
                    payload.note?.let { put("note", it) }
                    payload.language?.let { put("language", it) }
                }
        vault.put(
            VAULT_KIND,
            recordKey(sender, payload.targetMessageId),
            stored.toString().toByteArray(Charsets.UTF_8),
        )
        return true
    }

    fun readForMessage(
        vault: VaultStore,
        peer: UUID,
        targetMessageId: String,
    ): StoredGentleRecast? {
        val cleanId = GentleRecastCore.canonicalUuid(targetMessageId) ?: return null
        val bytes =
            vault.readTransaction { vault.get(VAULT_KIND, recordKey(peer, cleanId)) } ?: return null
        return parseStoredRecord(bytes)
    }

    fun dismissForMessage(vault: VaultStore, peer: UUID, targetMessageId: String) {
        val cleanId = GentleRecastCore.canonicalUuid(targetMessageId) ?: return
        vault.transaction { vault.remove(VAULT_KIND, recordKey(peer, cleanId)) }
    }

    fun clearPeerInTransaction(vault: VaultStore, peer: UUID) {
        val prefix = "${peer.toString().lowercase()}:"
        for (id in vault.ids(VAULT_KIND)) {
            if (id.startsWith(prefix)) {
                vault.remove(VAULT_KIND, id)
            }
        }
    }

    fun wipeAll(vault: VaultStore) {
        vault.transaction {
            for (id in vault.ids(VAULT_KIND)) {
                vault.remove(VAULT_KIND, id)
            }
        }
    }

    private fun parseStoredRecord(bytes: ByteArray): StoredGentleRecast? = runCatching {
        val obj = JSONObject(String(bytes, Charsets.UTF_8))
        val senderId = obj.optString("sender_id", "").takeIf { it.isNotBlank() } ?: return null
        val targetId =
            GentleRecastCore.canonicalUuid(obj.optString("target_message_id", "")) ?: return null
        val suggested =
            obj.optString("suggested_text", "").takeIf { it.isNotBlank() } ?: return null
        val note =
            if (obj.has("note") && !obj.isNull("note")) {
                obj.optString("note", "").takeIf { it.isNotBlank() }
            } else null
        val language =
            if (obj.has("language") && !obj.isNull("language")) {
                obj.optString("language", "").takeIf { it.isNotBlank() }
            } else null
        StoredGentleRecast(
            senderId = senderId,
            targetMessageId = targetId,
            suggestedText = suggested,
            note = note,
            language = language,
            receivedAtMs = obj.optLong("received_at_ms", 0L),
        )
    }
        .getOrNull()
}
