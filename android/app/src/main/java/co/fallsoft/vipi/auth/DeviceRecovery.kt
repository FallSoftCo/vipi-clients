package co.fallsoft.vipi.auth

import co.fallsoft.vipi.chat.DraftChat
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.GroupsVaultKinds
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import co.fallsoft.vipi.transport.DeviceCredential
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import org.json.JSONObject
import org.signal.libsignal.protocol.IdentityKeyPair

/** A takeover intent survives an uncertain HTTP response; it is never an automatic takeover. */
internal object DeviceRecovery {
    // Non-cryptographic local UX preferences that must survive own-device takeover.
    internal val PRESERVED_LOCAL_PREF_KEYS =
        listOf(
            "notification-previews",
            "auto-link-preview",
            "timezone-hint-global",
            LocalRoutineStore.ID_SCHEDULE,
            "chat-usage-complete",
            "group-protocol-version",
        )

    fun candidate(vault: VaultStore, previous: DeviceCredential): DeviceCredential =
        vault.transaction {
            vault.get("local", "replacement-device")?.let {
                val row = JSONObject(it.toString(Charsets.UTF_8))
                require(row.getString("from") == previous.id.toString())
                return@transaction DeviceCredential(
                    UUID.fromString(row.getString("id")),
                    row.getString("secret"),
                )
            }
            val secret =
                Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
            val next = DeviceCredential(UUID.randomUUID(), secret)
            vault.put(
                "local",
                "replacement-device",
                JSONObject()
                    .put("from", previous.id)
                    .put("id", next.id)
                    .put("secret", next.secret)
                    .toString()
                    .toByteArray(),
            )
            next
        }

    fun commit(vault: VaultStore, previous: DeviceCredential, next: DeviceCredential) =
        vault.transaction {
            val pending =
                JSONObject(
                    requireNotNull(vault.get("local", "replacement-device"))
                        .toString(Charsets.UTF_8)
                )
            require(
                pending.getString("from") == previous.id.toString() &&
                    pending.getString("id") == next.id.toString() &&
                    pending.getString("secret") == next.secret
            )
            val installed =
                JSONObject(
                    requireNotNull(vault.get("local", "service-device")).toString(Charsets.UTF_8)
                )
            require(installed.getString("id") == previous.id.toString())
            val identity = IdentityKeyPair.generate().serialize()
            val registration = (SecureRandom().nextInt(16380) + 1).toString().toByteArray()
            for (id in vault.ids("pending")) {
                val item = StoredChat.parse(requireNotNull(vault.get("outgoing", id)))
                if (item.state in setOf("queued", "accepted"))
                    vault.put("outgoing", id, item.copy(state = "failed").encode())
                vault.remove("pending", id)
            }
            for (id in vault.ids("draft")) {
                val item = DraftChat.parse(requireNotNull(vault.get("draft", id)))
                if (item.state == "queued")
                    vault.put("draft", id, item.copy(state = "cancelled").encode())
            }
            // Snapshot non-cryptographic UX preference keys before clearing all session/identity
            // state under "local". Unknown/new keys default to wiped (fail-closed).
            val preservedLocalPrefs = PRESERVED_LOCAL_PREF_KEYS.mapNotNull { key ->
                vault.get("local", key)?.let { key to it }
            }
            // Remote identity pins/device bindings also survive; our new keys do not reset peer
            // trust.
            for (kind in
                listOf(
                    "local",
                    "session",
                    "identity-verification",
                    "prekey",
                    "signed-prekey",
                    "kyber-prekey",
                    "kyber-last-resort",
                    "kyber-used",
                    "key-directory",
                    "pending-claim",
                    "pending-recovery",
                    "receipt",
                    EtiquetteHoldStore.KIND_HELD_ALERT,
                    EtiquetteHoldStore.KIND_HELD_META,
                    LocalRoutineStore.KIND_SENT,
                ) +
                    GroupsVaultKinds.ALL +
                    CustomSoundsPolicy.DEVICE_RECOVERY_WIPE_VAULT_KINDS) vault.ids(kind).forEach {
                vault.remove(kind, it)
            }
            for ((key, value) in preservedLocalPrefs) {
                vault.put("local", key, value)
            }
            vault.put(
                "local",
                "service-device",
                JSONObject().put("id", next.id).put("secret", next.secret).toString().toByteArray(),
            )
            vault.put("local", "registered-device", next.id.toString().toByteArray())
            vault.put("local", "identity", identity)
            vault.put("local", "registration", registration)
            vault.put("local", "initialized", byteArrayOf(1))
        }
}
