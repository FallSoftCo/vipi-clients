package co.fallsoft.vipi.notifications

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.sounds.AndroidChannelRegistryState
import co.fallsoft.vipi.sounds.AndroidSoundChannelRecord
import co.fallsoft.vipi.sounds.CustomSoundGlobalPolicy
import co.fallsoft.vipi.sounds.CustomSoundManifest
import co.fallsoft.vipi.sounds.CustomSoundPeerOverride
import co.fallsoft.vipi.sounds.CustomSoundSlot
import co.fallsoft.vipi.sounds.CustomSoundsCore
import co.fallsoft.vipi.sounds.CustomSoundsPolicy
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal data class StoredSoundDescriptor(
    val manifest: CustomSoundManifest,
    val presetId: String? = null,
    val attachmentJson: String? = null,
    val blobId: String? = null,
    val keyB64: String? = null,
    val cipherSha256: String? = null,
    val cipherBytes: Long? = null,
)

internal data class LocalVerifiedSoundAsset(
    val sourceSha256: String,
    val filename: String,
    val localSha256: String,
    val localBytes: Long,
    val localMime: String,
)

internal data class VerifiedLocalSound(
    val file: File,
    val sha256: String,
    val byteLength: Long,
)

/**
 * Encrypted `MessageVault` store and validated `filesDir/notification_sounds/` LRU file cache for
 * Phase 3 Recordable Custom Notification Sounds (E2EE).
 *
 * Security & privacy invariants:
 * - Global default policy is locked to [CustomSoundGlobalPolicy.ALLOW_TRUSTED_FRIENDS].
 * - All vault kinds use prefix `"custom-sound-"` and are stripped from `.vipihistory` backups.
 * - Sound files are bounded to `<= 256 KiB`, `<= 5.0s`, validated for container magic and SHA-256
 *   on both write and read, and capped to LRU `20` files / `5 MiB`.
 * - Read-only `FileProvider` URIs strictly validate canonical containment inside
 *   `filesDir/notification_sounds/` so `noBackupFilesDir` vault files are never exposed.
 */
internal object CustomSoundStore {
    const val WIRE_FIELD_NAME: String = CustomSoundsPolicy.WIRE_FIELD_NAME
    const val KIND_POLICY: String = "custom-sound-policy"
    const val KIND_OVERRIDE: String = "custom-sound-override"
    const val KIND_PEER_MANIFEST: String = "custom-sound-manifest"
    const val KIND_OWN_MANIFEST: String = "custom-sound-own"
    const val KIND_SENT_LEDGER: String = "custom-sound-sent"
    const val KIND_BURST: String = "custom-sound-burst"
    const val KIND_CHANNEL_STATE: String = "custom-sound-channels"
    const val KIND_LOCAL_ASSET: String = "custom-sound-blob"

    const val SOUND_CACHE_DIR_NAME: String = "notification_sounds"
    const val MAX_CACHED_FILES: Int = CustomSoundsPolicy.ANDROID_MAX_CACHED_SOUNDS
    const val MAX_CACHE_BYTES: Long = CustomSoundsPolicy.ANDROID_MAX_CACHE_BYTES
    private const val GLOBAL_POLICY_ID: String = "global"
    private const val CHANNEL_REGISTRY_ID: String = "registry"
    private const val SYSTEM_UI_PACKAGE: String = "com.android.systemui"
    private const val ANDROID_SYSTEM_PACKAGE: String = "android"
    private val cacheLock = Any()

    fun directEntityId(peer: UUID): String = peer.toString().lowercase(Locale.ROOT)

    fun groupEntityId(groupId: UUID): String = groupId.toString().lowercase(Locale.ROOT)

    fun directOverrideKey(peer: UUID): String = "direct:${directEntityId(peer)}"

    fun groupOverrideKey(groupId: UUID): String = "group:${groupEntityId(groupId)}"

    fun manifestKey(slot: CustomSoundSlot, entityId: String): String =
        "${slot.wireName}:${entityId.trim().lowercase(Locale.ROOT)}"

    fun ownSlotKey(slot: CustomSoundSlot, groupId: UUID? = null): String =
        if (slot == CustomSoundSlot.GROUP && groupId != null) {
            "group:${groupEntityId(groupId)}"
        } else {
            slot.wireName
        }

    fun soundCacheDir(context: Context): File =
        File(context.applicationContext.filesDir, SOUND_CACHE_DIR_NAME)

    fun readGlobalPolicy(vault: VaultStore): CustomSoundGlobalPolicy = vault.transaction {
        readGlobalPolicyInTransaction(vault)
    }

    fun readGlobalPolicyInTransaction(vault: VaultStore): CustomSoundGlobalPolicy {
        val raw =
            vault.get(KIND_POLICY, GLOBAL_POLICY_ID)
                ?: return CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY
        val wire = runCatching {
            JSONObject(raw.toString(Charsets.UTF_8)).optString("policy", "")
        }
            .getOrDefault("")
        return CustomSoundGlobalPolicy.fromWireName(wire)
            ?: CustomSoundsPolicy.DEFAULT_GLOBAL_POLICY
    }

    fun setGlobalPolicy(vault: VaultStore, policy: CustomSoundGlobalPolicy) {
        vault.transaction { setGlobalPolicyInTransaction(vault, policy) }
    }

    fun setGlobalPolicyInTransaction(vault: VaultStore, policy: CustomSoundGlobalPolicy) {
        val bytes =
            JSONObject()
                .put("version", CustomSoundsPolicy.MANIFEST_VERSION)
                .put("policy", policy.wireName)
                .toString()
                .toByteArray(Charsets.UTF_8)
        vault.put(KIND_POLICY, GLOBAL_POLICY_ID, bytes)
    }

    fun readEntityOverride(vault: VaultStore, overrideKey: String): CustomSoundPeerOverride =
        vault.transaction {
            readEntityOverrideInTransaction(vault, overrideKey)
        }

    fun readEntityOverrideInTransaction(
        vault: VaultStore,
        overrideKey: String,
    ): CustomSoundPeerOverride {
        val raw = vault.get(KIND_OVERRIDE, overrideKey) ?: return CustomSoundPeerOverride.INHERIT
        val wire = runCatching {
            JSONObject(raw.toString(Charsets.UTF_8)).optString("override", "")
        }
            .getOrDefault("")
        return CustomSoundPeerOverride.fromWireName(wire) ?: CustomSoundPeerOverride.INHERIT
    }

    fun setEntityOverride(
        vault: VaultStore,
        overrideKey: String,
        override: CustomSoundPeerOverride,
    ) {
        vault.transaction { setEntityOverrideInTransaction(vault, overrideKey, override) }
    }

    fun setEntityOverrideInTransaction(
        vault: VaultStore,
        overrideKey: String,
        override: CustomSoundPeerOverride,
    ) {
        if (override == CustomSoundPeerOverride.INHERIT) {
            vault.remove(KIND_OVERRIDE, overrideKey)
            return
        }
        val bytes =
            JSONObject()
                .put("version", CustomSoundsPolicy.MANIFEST_VERSION)
                .put("override", override.wireName)
                .toString()
                .toByteArray(Charsets.UTF_8)
        vault.put(KIND_OVERRIDE, overrideKey, bytes)
    }

    fun readOwnDescriptor(
        vault: VaultStore,
        slot: CustomSoundSlot,
        groupId: UUID? = null,
    ): StoredSoundDescriptor? = vault.transaction {
        readOwnDescriptorInTransaction(vault, slot, groupId)
    }

    fun readOwnDescriptorInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        groupId: UUID? = null,
    ): StoredSoundDescriptor? {
        val raw = vault.get(KIND_OWN_MANIFEST, ownSlotKey(slot, groupId)) ?: return null
        return decodeStoredDescriptor(raw)
    }

    fun saveOwnDescriptor(
        vault: VaultStore,
        descriptor: StoredSoundDescriptor,
        groupId: UUID? = null,
    ) {
        vault.transaction { saveOwnDescriptorInTransaction(vault, descriptor, groupId) }
    }

    fun saveOwnDescriptorInTransaction(
        vault: VaultStore,
        descriptor: StoredSoundDescriptor,
        groupId: UUID? = null,
    ) {
        require(CustomSoundsCore.validateManifest(descriptor.manifest) == null) {
            "Invalid custom sound manifest"
        }
        val encoded = encodeStoredDescriptor(descriptor) ?: return
        vault.put(KIND_OWN_MANIFEST, ownSlotKey(descriptor.manifest.slot, groupId), encoded)
        if (descriptor.manifest.slot == CustomSoundSlot.GROUP && groupId != null) {
            val groupKey = manifestKey(CustomSoundSlot.GROUP, groupEntityId(groupId))
            vault.put(KIND_PEER_MANIFEST, groupKey, encoded)
            vault.remove(KIND_LOCAL_ASSET, groupKey)
        }
    }

    fun resetOwnSound(
        vault: VaultStore,
        slot: CustomSoundSlot,
        groupId: UUID? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): CustomSoundManifest = vault.transaction {
        resetOwnSoundInTransaction(vault, slot, groupId, nowMs)
    }

    fun resetOwnSoundInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        groupId: UUID? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): CustomSoundManifest {
        val prev = readOwnDescriptorInTransaction(vault, slot, groupId)?.manifest
        val nextTimestamp = maxOf(nowMs.coerceAtLeast(1L), (prev?.updatedAtMs ?: 0L) + 1L)
        val tombstone =
            CustomSoundManifest(
                version = CustomSoundsPolicy.MANIFEST_VERSION,
                slot = slot,
                mediaId = "",
                sha256 = "",
                durationMs = 0L,
                byteLength = 0L,
                mimeType = "",
                updatedAtMs = nextTimestamp,
                removed = true,
            )
        saveOwnDescriptorInTransaction(
            vault = vault,
            descriptor = StoredSoundDescriptor(manifest = tombstone),
            groupId = groupId,
        )
        return tombstone
    }

    fun readPeerDescriptor(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
    ): StoredSoundDescriptor? = vault.transaction {
        readPeerDescriptorInTransaction(vault, slot, entityId)
    }

    fun readPeerDescriptorInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
    ): StoredSoundDescriptor? {
        val raw = vault.get(KIND_PEER_MANIFEST, manifestKey(slot, entityId)) ?: return null
        return decodeStoredDescriptor(raw)
    }

    fun encodeWireDescriptor(descriptor: StoredSoundDescriptor): JSONObject? {
        val canonical = CustomSoundsCore.encodeManifestJson(descriptor.manifest) ?: return null
        val obj = JSONObject(canonical)
        if (!descriptor.manifest.removed) {
            descriptor.presetId?.takeIf { it.isNotBlank() }?.let { obj.put("preset", it) }
            val resolvedBlob = resolveFlatBlobFields(descriptor) ?: return null
            if (resolvedBlob.isPresent) {
                obj.put("blob_id", resolvedBlob.blobId)
                obj.put("key_b64", resolvedBlob.keyB64)
                obj.put("cipher_sha256", resolvedBlob.cipherSha256)
                obj.put("cipher_bytes", resolvedBlob.cipherBytes)
            }
        }
        return obj
    }

    fun decodeWireDescriptor(raw: Any?): StoredSoundDescriptor? {
        val obj =
            when (raw) {
                is JSONObject -> raw
                is String -> runCatching { JSONObject(raw) }.getOrNull()
                else -> null
            } ?: return null
        val decoded = CustomSoundsCore.decodeManifestJson(obj.toString())
        val manifest = decoded.manifest ?: return null
        if (manifest.removed) {
            return StoredSoundDescriptor(manifest = manifest)
        }
        val preset =
            obj.optString("preset", "").trim().takeIf { it.isNotEmpty() && it.length <= 32 }
        val legacyAttachment = obj.optJSONObject("attachment")
        val flat = parseFlatBlobFields(obj, manifest, legacyAttachment) ?: return null
        return StoredSoundDescriptor(
            manifest = manifest,
            presetId = preset,
            attachmentJson = legacyAttachment?.toString(),
            blobId = flat.blobId,
            keyB64 = flat.keyB64,
            cipherSha256 = flat.cipherSha256,
            cipherBytes = flat.cipherBytes,
        )
    }

    private data class FlatBlobFields(
        val blobId: String? = null,
        val keyB64: String? = null,
        val cipherSha256: String? = null,
        val cipherBytes: Long? = null,
    ) {
        val isPresent: Boolean
            get() = blobId != null && keyB64 != null && cipherSha256 != null && cipherBytes != null
    }

    private fun isCanonicalLowercaseUuid(raw: String): Boolean = runCatching {
        UUID.fromString(raw).toString().lowercase(Locale.ROOT) == raw
    }
        .getOrDefault(false)

    private fun isValid32ByteBase64Key(raw: String): Boolean = runCatching {
        Base64.getDecoder().decode(raw).size == 32
    }
        .getOrDefault(false)

    private fun validateBlobQuad(
        mediaId: String,
        byteLength: Long,
        blobId: String?,
        keyB64: String?,
        cipherSha256: String?,
        cipherBytes: Long?,
    ): FlatBlobFields? {
        val anyPresent =
            blobId != null || keyB64 != null || cipherSha256 != null || cipherBytes != null
        if (!anyPresent) return FlatBlobFields()
        if (blobId == null || keyB64 == null || cipherSha256 == null || cipherBytes == null) {
            return null
        }
        val valid =
            isCanonicalLowercaseUuid(mediaId) &&
                isCanonicalLowercaseUuid(blobId) &&
                isValid32ByteBase64Key(keyB64) &&
                CustomSoundsCore.isValidLowercaseSha256(cipherSha256) &&
                cipherBytes == byteLength + 28L
        return if (valid) FlatBlobFields(blobId, keyB64, cipherSha256, cipherBytes) else null
    }

    private fun resolveFlatBlobFields(descriptor: StoredSoundDescriptor): FlatBlobFields? {
        var blobId = descriptor.blobId?.takeIf { it.isNotBlank() }
        var keyB64 = descriptor.keyB64?.takeIf { it.isNotBlank() }
        var cipherSha = descriptor.cipherSha256?.takeIf { it.isNotBlank() }
        var cipherBytes = descriptor.cipherBytes
        if (blobId == null && keyB64 == null && cipherSha == null && cipherBytes == null) {
            val att =
                descriptor.attachmentJson?.let { raw ->
                    runCatching { JSONObject(raw) }.getOrNull()
                }
            if (att != null) {
                val orig = att.optJSONObject("original")
                blobId = orig?.optString("blob_id", "")?.takeIf { it.isNotBlank() }
                keyB64 = att.optString("key", "").takeIf { it.isNotBlank() }
                cipherSha = orig?.optString("ciphertext_sha256", "")?.takeIf { it.isNotBlank() }
                cipherBytes =
                    if (orig != null && orig.has("ciphertext_bytes")) {
                        orig.optLong("ciphertext_bytes", -1L).takeIf { it > 0L }
                    } else null
            }
        }
        return validateBlobQuad(
            mediaId = descriptor.manifest.mediaId,
            byteLength = descriptor.manifest.byteLength,
            blobId = blobId,
            keyB64 = keyB64,
            cipherSha256 = cipherSha,
            cipherBytes = cipherBytes,
        )
    }

    private fun parseFlatBlobFields(
        obj: JSONObject,
        manifest: CustomSoundManifest,
        legacyAttachment: JSONObject?,
    ): FlatBlobFields? {
        var blobId = obj.optString("blob_id", "").takeIf { it.isNotBlank() }
        var keyB64 = obj.optString("key_b64", "").takeIf { it.isNotBlank() }
        var cipherSha = obj.optString("cipher_sha256", "").takeIf { it.isNotBlank() }
        var cipherBytes =
            if (obj.has("cipher_bytes") && !obj.isNull("cipher_bytes")) {
                obj.optLong("cipher_bytes", -1L).takeIf { it > 0L }
            } else null
        if (
            blobId == null &&
                keyB64 == null &&
                cipherSha == null &&
                cipherBytes == null &&
                legacyAttachment != null
        ) {
            val orig = legacyAttachment.optJSONObject("original")
            blobId = orig?.optString("blob_id", "")?.takeIf { it.isNotBlank() }
            keyB64 = legacyAttachment.optString("key", "").takeIf { it.isNotBlank() }
            cipherSha = orig?.optString("ciphertext_sha256", "")?.takeIf { it.isNotBlank() }
            cipherBytes =
                if (orig != null && orig.has("ciphertext_bytes")) {
                    orig.optLong("ciphertext_bytes", -1L).takeIf { it > 0L }
                } else null
        }
        return validateBlobQuad(
            mediaId = manifest.mediaId,
            byteLength = manifest.byteLength,
            blobId = blobId,
            keyB64 = keyB64,
            cipherSha256 = cipherSha,
            cipherBytes = cipherBytes,
        )
    }

    fun attachDirectPiggybackInTransaction(
        vault: VaultStore,
        payload: JSONObject,
        recipient: UUID,
        peerDevice: String?,
        messageId: UUID,
        slot: CustomSoundSlot,
        isTrusted: Boolean,
        isBlocked: Boolean,
        hasRecovery: Boolean,
        maxPayloadBytes: Int,
        isGuest: Boolean = false,
    ) {
        if (slot == CustomSoundSlot.GROUP || !isTrusted || isBlocked || hasRecovery || isGuest) {
            return
        }
        val own = readOwnDescriptorInTransaction(vault, slot) ?: return
        val wire = encodeWireDescriptor(own) ?: return
        val entityId = directEntityId(recipient)
        val deviceKey = peerDevice?.takeIf { it.isNotBlank() } ?: "default"
        val deliveredKey = "delivered:${slot.wireName}:$entityId:$deviceKey"
        val fingerprint =
            "${own.manifest.updatedAtMs}:${own.manifest.sha256}:${own.manifest.removed}"
        val alreadyDelivered = vault.get(KIND_SENT_LEDGER, deliveredKey)?.toString(Charsets.UTF_8)
        if (alreadyDelivered == fingerprint) return
        val candidateBytes =
            payload.toString().toByteArray(Charsets.UTF_8).size +
                wire.toString().toByteArray(Charsets.UTF_8).size +
                32
        if (candidateBytes > maxPayloadBytes) return
        payload.put(WIRE_FIELD_NAME, wire)
        val pendingMeta =
            JSONObject()
                .put("delivered_key", deliveredKey)
                .put("fingerprint", fingerprint)
                .toString()
                .toByteArray(Charsets.UTF_8)
        vault.put(KIND_SENT_LEDGER, "outgoing:$messageId", pendingMeta)
    }

    fun recordOutgoingStatusInTransaction(vault: VaultStore, messageId: UUID, status: String) {
        val outgoingKey = "outgoing:$messageId"
        val raw = vault.get(KIND_SENT_LEDGER, outgoingKey) ?: return
        if (status in setOf("delivered", "read")) {
            runCatching { JSONObject(raw.toString(Charsets.UTF_8)) }
                .getOrNull()
                ?.let { meta ->
                    val deliveredKey = meta.optString("delivered_key", "")
                    val fingerprint = meta.optString("fingerprint", "")
                    if (deliveredKey.isNotEmpty() && fingerprint.isNotEmpty()) {
                        vault.put(
                            KIND_SENT_LEDGER,
                            deliveredKey,
                            fingerprint.toByteArray(Charsets.UTF_8),
                        )
                    }
                }
            vault.remove(KIND_SENT_LEDGER, outgoingKey)
        } else if (status in setOf("failed", "expired", "cancelled")) {
            vault.remove(KIND_SENT_LEDGER, outgoingKey)
        }
    }

    fun receiveDirectInTransaction(
        vault: VaultStore,
        sender: UUID,
        rawField: Any?,
        isTrusted: Boolean,
        isBlocked: Boolean,
        hasRecovery: Boolean,
        nowMs: Long,
        isGuest: Boolean = false,
    ): StoredSoundDescriptor? {
        if (!isTrusted || isBlocked || hasRecovery || isGuest) return null
        val incoming = decodeWireDescriptor(rawField) ?: return null
        if (incoming.manifest.slot == CustomSoundSlot.GROUP) return null
        return applyIncomingDescriptorInTransaction(
            vault = vault,
            entityId = directEntityId(sender),
            incoming = incoming,
            nowMs = nowMs,
        )
    }

    fun groupBroadcastDescriptorJsonInTransaction(vault: VaultStore, groupId: UUID): String? {
        val own =
            readOwnDescriptorInTransaction(vault, CustomSoundSlot.GROUP, groupId) ?: return null
        return encodeWireDescriptor(own)?.toString()
    }

    fun receiveGroupInTransaction(
        vault: VaultStore,
        groupId: UUID,
        rawField: Any?,
        nowMs: Long,
        isBlocked: Boolean = false,
        hasRecovery: Boolean = false,
    ): StoredSoundDescriptor? {
        if (isBlocked || hasRecovery) return null
        val incoming = decodeWireDescriptor(rawField) ?: return null
        if (incoming.manifest.slot != CustomSoundSlot.GROUP) return null
        return applyIncomingDescriptorInTransaction(
            vault = vault,
            entityId = groupEntityId(groupId),
            incoming = incoming,
            nowMs = nowMs,
        )
    }

    private fun applyIncomingDescriptorInTransaction(
        vault: VaultStore,
        entityId: String,
        incoming: StoredSoundDescriptor,
        nowMs: Long,
    ): StoredSoundDescriptor? {
        val key = manifestKey(incoming.manifest.slot, entityId)
        val current = vault.get(KIND_PEER_MANIFEST, key)?.let(::decodeStoredDescriptor)?.manifest
        val decision =
            CustomSoundsCore.shouldAcceptManifestUpdate(current, incoming.manifest, nowMs)
        if (!decision.accepted) return null
        val encoded = encodeStoredDescriptor(incoming) ?: return null
        vault.put(KIND_PEER_MANIFEST, key, encoded)
        vault.remove(KIND_LOCAL_ASSET, key)
        return incoming
    }

    fun saveLocalAssetInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        asset: LocalVerifiedSoundAsset,
    ) {
        val bytes =
            JSONObject()
                .put("source_sha256", asset.sourceSha256)
                .put("filename", asset.filename)
                .put("local_sha256", asset.localSha256)
                .put("local_bytes", asset.localBytes)
                .put("local_mime", asset.localMime)
                .toString()
                .toByteArray(Charsets.UTF_8)
        vault.put(KIND_LOCAL_ASSET, manifestKey(slot, entityId), bytes)
    }

    fun readLocalAssetInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
    ): LocalVerifiedSoundAsset? {
        val raw = vault.get(KIND_LOCAL_ASSET, manifestKey(slot, entityId)) ?: return null
        return runCatching {
            val obj = JSONObject(raw.toString(Charsets.UTF_8))
            val sourceSha = obj.optString("source_sha256", "")
            val filename = obj.optString("filename", "")
            val localSha = obj.optString("local_sha256", "")
            val localBytes = obj.optLong("local_bytes", 0L)
            val localMime = obj.optString("local_mime", "")
            if (
                CustomSoundsCore.isValidLowercaseSha256(sourceSha) &&
                    CustomSoundsCore.isValidLowercaseSha256(localSha) &&
                    filename.startsWith("vipi_") &&
                    localBytes in 1L..CustomSoundsPolicy.MAX_PAYLOAD_BYTES &&
                    CustomSoundsCore.normalizeCanonicalAudioMime(localMime) != null
            ) {
                LocalVerifiedSoundAsset(sourceSha, filename, localSha, localBytes, localMime)
            } else null
        }
            .getOrNull()
    }

    fun removeLocalAssetInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
    ) {
        vault.remove(KIND_LOCAL_ASSET, manifestKey(slot, entityId))
    }

    fun readLastCustomPlayAtMsInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
    ): Long? =
        vault.get(KIND_BURST, manifestKey(slot, entityId))?.toString(Charsets.UTF_8)?.toLongOrNull()

    fun recordCustomPlayAtMsInTransaction(
        vault: VaultStore,
        slot: CustomSoundSlot,
        entityId: String,
        nowMs: Long,
    ) {
        vault.put(
            KIND_BURST,
            manifestKey(slot, entityId),
            nowMs.toString().toByteArray(Charsets.UTF_8),
        )
    }

    fun readChannelRegistryStateInTransaction(vault: VaultStore): AndroidChannelRegistryState {
        val raw =
            vault.get(KIND_CHANNEL_STATE, CHANNEL_REGISTRY_ID)
                ?: return AndroidChannelRegistryState()
        return decodeChannelRegistryState(raw)
    }

    fun saveChannelRegistryStateInTransaction(
        vault: VaultStore,
        state: AndroidChannelRegistryState,
    ) {
        vault.put(KIND_CHANNEL_STATE, CHANNEL_REGISTRY_ID, encodeChannelRegistryState(state))
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xFF
            out.append("0123456789abcdef"[v ushr 4]).append("0123456789abcdef"[v and 0x0F])
        }
        return out.toString()
    }

    fun storeVerifiedSoundFile(
        context: Context,
        slot: CustomSoundSlot,
        entityId: String,
        bytes: ByteArray,
        declaredMime: String?,
        durationMs: Long,
        expectedSha256: String? = null,
    ): VerifiedLocalSound? =
        storeVerifiedSoundFile(
            cacheDir = soundCacheDir(context),
            slot = slot,
            entityId = entityId,
            bytes = bytes,
            declaredMime = declaredMime,
            durationMs = durationMs,
            expectedSha256 = expectedSha256,
        )

    fun storeVerifiedSoundFile(
        cacheDir: File,
        slot: CustomSoundSlot,
        entityId: String,
        bytes: ByteArray,
        declaredMime: String?,
        durationMs: Long,
        expectedSha256: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): VerifiedLocalSound? {
        if (bytes.isEmpty() || bytes.size.toLong() > CustomSoundsPolicy.MAX_PAYLOAD_BYTES) {
            return null
        }
        val actualSha = sha256Hex(bytes)
        val expectedNorm = expectedSha256?.trim()?.lowercase(Locale.ROOT)
        if (expectedNorm != null && actualSha != expectedNorm) return null
        val canonicalMime =
            CustomSoundsCore.normalizeCanonicalAudioMime(declaredMime) ?: return null
        val ext =
            when (canonicalMime) {
                "audio/mp4" -> "m4a"
                "audio/ogg" -> "opus"
                else -> return null
            }
        val filename =
            CustomSoundsCore.localCacheFilename(slot, entityId, actualSha, ext) ?: return null
        val header = if (bytes.size <= 256) bytes else bytes.copyOf(256)
        val container =
            CustomSoundsCore.validateSoundContainer(
                filename = filename,
                declaredMime = canonicalMime,
                headerBytes = header,
                byteLength = bytes.size.toLong(),
                durationMs = durationMs,
            )
        if (!container.valid) return null
        return synchronized(cacheLock) {
            if (!cacheDir.isDirectory && !cacheDir.mkdirs()) return@synchronized null
            val target = File(cacheDir, filename)
            if (!isStrictlyInsideDir(cacheDir, target)) return@synchronized null
            val temp = File.createTempFile("snd-", ".partial", cacheDir)
            try {
                FileOutputStream(temp).use { fos ->
                    fos.write(bytes)
                    fos.fd.sync()
                }
                if (target.exists() && !target.delete()) return@synchronized null
                if (!temp.renameTo(target)) return@synchronized null
                target.setLastModified(nowMs)
                enforceLruCapLocked(cacheDir, protectedName = target.name)
                VerifiedLocalSound(target, actualSha, bytes.size.toLong())
            } finally {
                if (temp.exists()) temp.delete()
            }
        }
    }

    fun resolveVerifiedSoundFile(
        context: Context,
        slot: CustomSoundSlot,
        entityId: String,
        manifest: CustomSoundManifest,
    ): VerifiedLocalSound? =
        resolveVerifiedSoundFile(soundCacheDir(context), slot, entityId, manifest)

    fun resolveVerifiedSoundFile(
        cacheDir: File,
        slot: CustomSoundSlot,
        entityId: String,
        manifest: CustomSoundManifest,
        nowMs: Long = System.currentTimeMillis(),
    ): VerifiedLocalSound? {
        if (manifest.removed || CustomSoundsCore.validateManifest(manifest) != null) return null
        val canonicalMime = CustomSoundsCore.normalizeCanonicalAudioMime(manifest.mimeType)
        val ext =
            when (canonicalMime) {
                "audio/mp4" -> "m4a"
                "audio/ogg" -> "opus"
                else -> return null
            }
        val filename =
            CustomSoundsCore.localCacheFilename(slot, entityId, manifest.sha256, ext) ?: return null
        return verifySoundFileOnDisk(
            cacheDir = cacheDir,
            filename = filename,
            expectedSha256 = manifest.sha256,
            expectedBytes = manifest.byteLength,
            declaredMime = canonicalMime,
            durationMs = manifest.durationMs,
            nowMs = nowMs,
        )
    }

    fun resolveVerifiedLocalAsset(
        context: Context,
        asset: LocalVerifiedSoundAsset,
        durationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): VerifiedLocalSound? =
        resolveVerifiedLocalAsset(soundCacheDir(context), asset, durationMs, nowMs)

    fun resolveVerifiedLocalAsset(
        cacheDir: File,
        asset: LocalVerifiedSoundAsset,
        durationMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): VerifiedLocalSound? =
        verifySoundFileOnDisk(
            cacheDir = cacheDir,
            filename = asset.filename,
            expectedSha256 = asset.localSha256,
            expectedBytes = asset.localBytes,
            declaredMime = asset.localMime,
            durationMs =
                durationMs.coerceIn(
                    CustomSoundsPolicy.MIN_DURATION_MS,
                    CustomSoundsPolicy.MAX_DURATION_MS,
                ),
            nowMs = nowMs,
        )

    private fun verifySoundFileOnDisk(
        cacheDir: File,
        filename: String,
        expectedSha256: String,
        expectedBytes: Long,
        declaredMime: String,
        durationMs: Long,
        nowMs: Long,
    ): VerifiedLocalSound? =
        synchronized(cacheLock) {
            val file = File(cacheDir, filename)
            if (!file.isFile || !isStrictlyInsideDir(cacheDir, file)) return@synchronized null
            val length = file.length()
            if (length != expectedBytes || length > CustomSoundsPolicy.MAX_PAYLOAD_BYTES) {
                file.delete()
                return@synchronized null
            }
            val bytes = runCatching { file.readBytes() }.getOrNull() ?: return@synchronized null
            val actualSha = sha256Hex(bytes)
            if (actualSha != expectedSha256) {
                file.delete()
                return@synchronized null
            }
            val header = if (bytes.size <= 256) bytes else bytes.copyOf(256)
            val container =
                CustomSoundsCore.validateSoundContainer(
                    filename = filename,
                    declaredMime = declaredMime,
                    headerBytes = header,
                    byteLength = length,
                    durationMs = durationMs,
                )
            if (!container.valid) {
                file.delete()
                return@synchronized null
            }
            file.setLastModified(nowMs)
            VerifiedLocalSound(file, actualSha, length)
        }

    fun enforceLruCap(
        cacheDir: File,
        maxFiles: Int = MAX_CACHED_FILES,
        maxBytes: Long = MAX_CACHE_BYTES,
        protectedName: String? = null,
    ): Int =
        synchronized(cacheLock) {
            enforceLruCapLocked(cacheDir, maxFiles, maxBytes, protectedName)
        }

    private fun enforceLruCapLocked(
        cacheDir: File,
        maxFiles: Int = MAX_CACHED_FILES,
        maxBytes: Long = MAX_CACHE_BYTES,
        protectedName: String? = null,
    ): Int {
        if (!cacheDir.isDirectory) return 0
        val files =
            cacheDir
                .listFiles()
                ?.filter { it.isFile && (it.name.endsWith(".m4a") || it.name.endsWith(".opus")) }
                ?.sortedWith(compareBy<File>({ it.lastModified() }, { it.name })) ?: return 0
        var count = files.size
        var totalBytes = files.sumOf { it.length() }
        var evicted = 0
        for (candidate in files) {
            if (count <= maxFiles && totalBytes <= maxBytes) break
            if (candidate.name == protectedName) continue
            val len = candidate.length()
            if (candidate.delete()) {
                count--
                totalBytes -= len
                evicted++
            }
        }
        return evicted
    }

    fun notificationSoundUri(context: Context, file: File): Uri? {
        val cacheDir = soundCacheDir(context)
        if (!file.isFile || !isStrictlyInsideDir(cacheDir, file)) return null
        val authority = "${context.packageName}.captures"
        val uri =
            runCatching { FileProvider.getUriForFile(context, authority, file) }.getOrNull()
                ?: return null
        runCatching {
            context.grantUriPermission(
                SYSTEM_UI_PACKAGE,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
            context.grantUriPermission(
                ANDROID_SYSTEM_PACKAGE,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        return uri
    }

    fun wipeDirectBatchInTransaction(vault: VaultStore, peers: Set<UUID>) {
        if (peers.isEmpty()) return
        val entityIds = peers.mapTo(HashSet()) { directEntityId(it) }
        for (peer in peers) {
            vault.remove(KIND_OVERRIDE, directOverrideKey(peer))
        }
        for (entityId in entityIds) {
            for (slot in listOf(CustomSoundSlot.MESSAGE, CustomSoundSlot.CALL_ME)) {
                val key = manifestKey(slot, entityId)
                vault.remove(KIND_PEER_MANIFEST, key)
                vault.remove(KIND_BURST, key)
                vault.remove(KIND_LOCAL_ASSET, key)
            }
        }
        for (sentId in vault.ids(KIND_SENT_LEDGER)) {
            if (entityIds.any { sentId.contains(":$it:") }) {
                vault.remove(KIND_SENT_LEDGER, sentId)
            }
        }
    }

    fun wipeGroupInTransaction(vault: VaultStore, groupId: UUID) {
        val entityId = groupEntityId(groupId)
        vault.remove(KIND_OVERRIDE, groupOverrideKey(groupId))
        vault.remove(KIND_OWN_MANIFEST, ownSlotKey(CustomSoundSlot.GROUP, groupId))
        val key = manifestKey(CustomSoundSlot.GROUP, entityId)
        vault.remove(KIND_PEER_MANIFEST, key)
        vault.remove(KIND_BURST, key)
        vault.remove(KIND_LOCAL_ASSET, key)
    }

    fun wipePeerFiles(context: Context, peer: UUID): Int =
        wipeEntityFiles(soundCacheDir(context), directEntityId(peer))

    fun wipeGroupFiles(context: Context, groupId: UUID): Int =
        wipeEntityFiles(soundCacheDir(context), groupEntityId(groupId), CustomSoundSlot.GROUP)

    fun wipeEntityFiles(
        cacheDir: File,
        entityId: String,
        slot: CustomSoundSlot? = null,
    ): Int {
        val entityHash8 = CustomSoundsCore.sha256Hex(entityId.trim().lowercase(Locale.ROOT)).take(8)
        val slotPrefix = slot?.let { "vipi_${it.wireName}_${entityHash8}_" }
        return synchronized(cacheLock) {
            if (!cacheDir.isDirectory) return@synchronized 0
            var removed = 0
            cacheDir.listFiles()?.forEach { file ->
                val matches =
                    if (slotPrefix != null) {
                        file.name.startsWith(slotPrefix)
                    } else {
                        file.name.contains("_${entityHash8}_")
                    }
                if (file.isFile && matches) {
                    if (file.delete()) removed++
                }
            }
            removed
        }
    }

    fun wipeAllLocalFiles(context: Context): Boolean = wipeAllLocalFiles(soundCacheDir(context))

    fun wipeAllLocalFiles(cacheDir: File): Boolean =
        synchronized(cacheLock) {
            !cacheDir.exists() || cacheDir.deleteRecursively()
        }

    private fun isStrictlyInsideDir(root: File, candidate: File): Boolean = runCatching {
        val canonicalRoot = root.canonicalPath.trimEnd(File.separatorChar) + File.separatorChar
        candidate.canonicalPath.startsWith(canonicalRoot)
    }
        .getOrDefault(false)

    private fun encodeStoredDescriptor(descriptor: StoredSoundDescriptor): ByteArray? =
        encodeWireDescriptor(descriptor)?.toString()?.toByteArray(Charsets.UTF_8)

    private fun decodeStoredDescriptor(bytes: ByteArray): StoredSoundDescriptor? =
        decodeWireDescriptor(bytes.toString(Charsets.UTF_8))

    private fun encodeChannelRegistryState(state: AndroidChannelRegistryState): ByteArray {
        val channelsArr = JSONArray()
        for (rec in state.activeChannels) {
            channelsArr.put(
                JSONObject()
                    .put("channel_id", rec.channelId)
                    .put("slot", rec.slot.wireName)
                    .put("entity_id", rec.entityId)
                    .put("sound_sha256", rec.soundSha256)
                    .put("created_at_ms", rec.createdAtMs)
                    .put("last_used_at_ms", rec.lastUsedAtMs)
                    .put("user_modified_os", rec.userModifiedOsSettings)
            )
        }
        val historyObj = JSONObject()
        for ((k, timestamps) in state.rotationHistory) {
            val arr = JSONArray()
            timestamps.forEach { arr.put(it) }
            historyObj.put(k, arr)
        }
        return JSONObject()
            .put("version", 1)
            .put("active_channels", channelsArr)
            .put("rotation_history", historyObj)
            .toString()
            .toByteArray(Charsets.UTF_8)
    }

    private fun decodeChannelRegistryState(bytes: ByteArray): AndroidChannelRegistryState =
        runCatching {
            val root = JSONObject(bytes.toString(Charsets.UTF_8))
            val channels = mutableListOf<AndroidSoundChannelRecord>()
            val arr = root.optJSONArray("active_channels")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val slot = CustomSoundSlot.fromWireName(o.optString("slot", "")) ?: continue
                    val id = o.optString("channel_id", "").takeIf { it.isNotBlank() } ?: continue
                    val entity = o.optString("entity_id", "").takeIf { it.isNotBlank() } ?: continue
                    val sha = o.optString("sound_sha256", "").takeIf { it.isNotBlank() } ?: continue
                    channels +=
                        AndroidSoundChannelRecord(
                            channelId = id,
                            slot = slot,
                            entityId = entity,
                            soundSha256 = sha,
                            createdAtMs = o.optLong("created_at_ms", 0L),
                            lastUsedAtMs = o.optLong("last_used_at_ms", 0L),
                            userModifiedOsSettings = o.optBoolean("user_modified_os", false),
                        )
                }
            }
            val history = LinkedHashMap<String, List<Long>>()
            val histObj = root.optJSONObject("rotation_history")
            if (histObj != null) {
                val keys = histObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val tArr = histObj.optJSONArray(key) ?: continue
                    val list = mutableListOf<Long>()
                    for (j in 0 until tArr.length()) {
                        list += tArr.optLong(j, 0L)
                    }
                    history[key] = list
                }
            }
            AndroidChannelRegistryState(activeChannels = channels, rotationHistory = history)
        }
        .getOrDefault(AndroidChannelRegistryState())
}
