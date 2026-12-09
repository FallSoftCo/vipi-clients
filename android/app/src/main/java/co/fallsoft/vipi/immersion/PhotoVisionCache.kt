package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.crypto.VaultStore

/**
 * Per-account AES-GCM encrypted cache of on-device photo vision tags stored inside [VaultStore]
 * under `kind = "photo-vision"`, `id = attachmentId`.
 *
 * Plaintext photo tags never touch unencrypted disk or leave the device. Conversation deletion
 * purges all associated attachment entries atomically via [purgeAttachmentsInTransaction].
 */
internal object PhotoVisionCache {
    const val VAULT_KIND = "photo-vision"

    fun read(vault: VaultStore, attachmentId: String): PhotoVisionMetadata? = vault.transaction {
        readInTransaction(vault, attachmentId)
    }

    fun readInTransaction(vault: VaultStore, attachmentId: String): PhotoVisionMetadata? {
        if (attachmentId.isBlank()) return null
        val bytes = vault.get(VAULT_KIND, attachmentId) ?: return null
        return PhotoVisionMetadata.parseJsonOrNull(bytes.toString(Charsets.UTF_8))
    }

    fun write(vault: VaultStore, attachmentId: String, metadata: PhotoVisionMetadata) {
        if (attachmentId.isBlank()) return
        vault.transaction { writeInTransaction(vault, attachmentId, metadata) }
    }

    fun writeInTransaction(vault: VaultStore, attachmentId: String, metadata: PhotoVisionMetadata) {
        if (attachmentId.isBlank()) return
        vault.put(VAULT_KIND, attachmentId, metadata.encodeJson().toByteArray(Charsets.UTF_8))
    }

    fun removeInTransaction(vault: VaultStore, attachmentId: String) {
        if (attachmentId.isBlank()) return
        vault.remove(VAULT_KIND, attachmentId)
    }

    fun purgeAttachmentsInTransaction(vault: VaultStore, attachmentIds: Iterable<String>) {
        for (id in attachmentIds) {
            if (id.isNotBlank()) vault.remove(VAULT_KIND, id)
        }
    }

    /**
     * Returns true when a photo needs (re-)analysis: either no cache exists, or an OCR-only record
     * (`os-ocr-v1`) can now be upgraded after the full `dfine-siglip2-v1` object pack is installed.
     */
    fun needsUpgrade(cached: PhotoVisionMetadata?, fullVisionInstalled: Boolean): Boolean {
        if (cached == null) return true
        return fullVisionInstalled && cached.engine == PhotoVisionMetadata.ENGINE_OCR_ONLY
    }
}
