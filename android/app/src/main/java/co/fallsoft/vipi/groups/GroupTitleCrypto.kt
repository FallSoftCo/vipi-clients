package co.fallsoft.vipi.groups

import co.fallsoft.vipi.crypto.MessageVault
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

internal data class GroupTitleKeyRecord(val epoch: Int, val key: ByteArray)

internal data class GroupInviteTitlePackage(
    val groupId: UUID,
    val epoch: Int,
    val title: String,
    val titleKey: ByteArray,
) {
    fun encode(): ByteArray =
        JSONObject()
            .put("group_id", groupId.toString())
            .put("epoch", epoch)
            .put("title", title)
            .put("title_key", Base64.getEncoder().encodeToString(titleKey))
            .toString()
            .toByteArray(Charsets.UTF_8)

    companion object {
        fun parse(bytes: ByteArray): GroupInviteTitlePackage {
            val o = JSONObject(bytes.toString(Charsets.UTF_8))
            return GroupInviteTitlePackage(
                UUID.fromString(o.getString("group_id")),
                o.getInt("epoch"),
                GroupSelection.name(o.getString("title")),
                Base64.getDecoder().decode(o.getString("title_key")),
            )
        }
    }
}

internal object GroupTitleCrypto {
    private val rng = SecureRandom()

    fun newKey(): ByteArray = ByteArray(32).also(rng::nextBytes)

    fun encrypt(title: String, keyData: ByteArray): ByteArray {
        require(keyData.size == 32)
        val iv = ByteArray(12).also(rng::nextBytes)
        val cipher =
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyData, "AES"), GCMParameterSpec(128, iv))
            }
        return iv + cipher.doFinal(title.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(combined: ByteArray, keyData: ByteArray): String? {
        if (keyData.size != 32 || combined.size < 29) return null
        return try {
            val iv = combined.copyOfRange(0, 12)
            val body = combined.copyOfRange(12, combined.size)
            val cipher =
                Cipher.getInstance("AES/GCM/NoPadding").apply {
                    init(
                        Cipher.DECRYPT_MODE,
                        SecretKeySpec(keyData, "AES"),
                        GCMParameterSpec(128, iv),
                    )
                }
            val clear = cipher.doFinal(body).toString(Charsets.UTF_8)
            GroupSelection.name(clear)
        } catch (_: Exception) {
            null
        }
    }

    fun saveKey(keyData: ByteArray, epoch: Int, group: UUID, vault: MessageVault) =
        vault.transaction {
            saveKeyInTransaction(keyData, epoch, group, vault)
        }

    fun saveKeyInTransaction(
        keyData: ByteArray,
        epoch: Int,
        group: UUID,
        vault: MessageVault,
    ) {
        require(keyData.size == 32)
        val existing = loadRecordInTransaction(group, vault)
        if (existing != null && existing.epoch > epoch) return
        val record =
            JSONObject()
                .put("epoch", epoch)
                .put("key", Base64.getEncoder().encodeToString(keyData))
                .toString()
                .toByteArray(Charsets.UTF_8)
        vault.put("group-title-key", group.toString(), record)
    }

    fun loadRecord(group: UUID, vault: MessageVault): GroupTitleKeyRecord? = vault.transaction {
        loadRecordInTransaction(group, vault)
    }

    fun loadRecordInTransaction(group: UUID, vault: MessageVault): GroupTitleKeyRecord? {
        val raw = vault.get("group-title-key", group.toString()) ?: return null
        val o = JSONObject(raw.toString(Charsets.UTF_8))
        return GroupTitleKeyRecord(
            o.getInt("epoch"),
            Base64.getDecoder().decode(o.getString("key")),
        )
    }

    fun resolveInTransaction(snapshot: GroupSnapshot, vault: MessageVault): GroupSnapshot {
        val enc = snapshot.encryptedTitle ?: return snapshot
        val record = loadRecordInTransaction(snapshot.id, vault) ?: return snapshot
        val decrypted = decrypt(enc, record.key) ?: return snapshot
        return snapshot.copy(title = decrypted)
    }

    fun resolve(snapshot: GroupSnapshot, vault: MessageVault): GroupSnapshot = vault.transaction {
        resolveInTransaction(snapshot, vault)
    }
}
