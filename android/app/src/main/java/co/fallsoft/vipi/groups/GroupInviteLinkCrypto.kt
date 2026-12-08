package co.fallsoft.vipi.groups

import co.fallsoft.vipi.crypto.MessageVault
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

internal data class GroupInviteLinkPreviewPackage(
    val groupId: UUID,
    val epoch: Int,
    val title: String,
    val titleKey: ByteArray?,
)

internal data class StoredGroupInviteLink(
    val id: UUID,
    val groupId: UUID,
    val token: String,
    val expiresAt: String,
)

/**
 * Split-key zero-knowledge cryptography for revocable group invite links.
 *
 * A 256-bit URL bearer secret `T` (43-char base64url) derives two domain-separated keys:
 * - `claim_token = base64url(SHA-256("vipi-group-invite-claim-v1:" + T))` sent on preview/join
 * - `preview_key = SHA-256("vipi-group-invite-preview-v1:" + T)` used for AES-256-GCM title preview
 *
 * Only `SHA-256(claim_token)` and the opaque preview ciphertext are stored on the server.
 */
internal object GroupInviteLinkCrypto {
    private const val CLAIM_DOMAIN = "vipi-group-invite-claim-v1:"
    private const val PREVIEW_DOMAIN = "vipi-group-invite-preview-v1:"
    private const val VAULT_TABLE = "group-invite-link"
    private val rng = SecureRandom()

    fun generateToken(): String {
        val raw = ByteArray(32).also(rng::nextBytes)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw)
    }

    fun claimToken(linkToken: String): String {
        val digest = sha256((CLAIM_DOMAIN + linkToken).toByteArray(Charsets.US_ASCII))
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest)
    }

    fun claimTokenHashHex(claimToken: String): String {
        val digest = sha256(claimToken.toByteArray(Charsets.US_ASCII))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun previewKey(linkToken: String): ByteArray =
        sha256((PREVIEW_DOMAIN + linkToken).toByteArray(Charsets.US_ASCII))

    fun encryptPreview(
        groupId: UUID,
        epoch: Int,
        title: String,
        titleKey: ByteArray?,
        linkToken: String,
    ): ByteArray {
        val payload =
            JSONObject()
                .put("group_id", groupId.toString())
                .put("epoch", epoch)
                .put("title", GroupSelection.name(title))
                .also { obj ->
                    titleKey?.let {
                        require(it.size == 32)
                        obj.put("title_key", Base64.getEncoder().encodeToString(it))
                    }
                }
                .toString()
                .toByteArray(Charsets.UTF_8)
        val iv = ByteArray(12).also(rng::nextBytes)
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(previewKey(linkToken), "AES"),
                    GCMParameterSpec(128, iv),
                )
            }
        return iv + cipher.doFinal(payload)
    }

    fun decryptPreview(combined: ByteArray, linkToken: String): GroupInviteLinkPreviewPackage? {
        if (combined.size < 29) return null
        return try {
            val iv = combined.copyOfRange(0, 12)
            val body = combined.copyOfRange(12, combined.size)
            val cipher =
                Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(
                        Cipher.DECRYPT_MODE,
                        SecretKeySpec(previewKey(linkToken), "AES"),
                        GCMParameterSpec(128, iv),
                    )
                }
            val o = JSONObject(cipher.doFinal(body).toString(Charsets.UTF_8))
            val titleKey =
                o.optString("title_key", "")
                    .takeIf { it.isNotEmpty() }
                    ?.let(Base64.getDecoder()::decode)
                    ?.takeIf { it.size == 32 }
            GroupInviteLinkPreviewPackage(
                UUID.fromString(o.getString("group_id")),
                o.getInt("epoch"),
                GroupSelection.name(o.getString("title")),
                titleKey,
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveStoredLink(vault: MessageVault, record: StoredGroupInviteLink) = vault.transaction {
        val bytes =
            JSONObject()
                .put("id", record.id.toString())
                .put("group_id", record.groupId.toString())
                .put("token", record.token)
                .put("expires_at", record.expiresAt)
                .toString()
                .toByteArray(Charsets.UTF_8)
        vault.put(VAULT_TABLE, record.groupId.toString(), bytes)
    }

    fun loadStoredLink(vault: MessageVault, groupId: UUID): StoredGroupInviteLink? =
        vault.transaction {
            val raw = vault.get(VAULT_TABLE, groupId.toString()) ?: return@transaction null
            runCatching {
                val o = JSONObject(raw.toString(Charsets.UTF_8))
                StoredGroupInviteLink(
                    UUID.fromString(o.getString("id")),
                    UUID.fromString(o.getString("group_id")),
                    o.getString("token"),
                    o.getString("expires_at"),
                )
            }
                .getOrNull()
        }

    fun removeStoredLink(vault: MessageVault, groupId: UUID) = vault.transaction {
        vault.remove(VAULT_TABLE, groupId.toString())
    }

    private fun sha256(bytes: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(bytes)
}
