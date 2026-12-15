import Foundation
import VipiCore

/// Ownership: Encrypted per-account cache of on-device photo vision metadata inside `MessageVault`.
/// Threading: Synchronous helpers backed by `MessageVault`'s locked transactions; safe to call
/// from actors or background tasks without capturing non-Sendable state.
/// Security: Plaintext tags live exclusively inside AES-GCM authenticated `MessageVault` records
/// (`kind = "photo-vision"`, `id = attachmentID`) and are purged when a conversation is deleted.
enum PhotoVisionCache {
    static let recordKind = "photo-vision"

    static func loadInTransaction(attachmentID: String, vault: MessageVault) -> PhotoVisionMetadata? {
        guard !attachmentID.isEmpty,
            let bytes = try? vault.get(recordKind, attachmentID),
            let decoded = try? JSONDecoder().decode(PhotoVisionMetadata.self, from: bytes),
            decoded.schema == PhotoVisionMetadata.currentSchema
        else { return nil }
        return decoded
    }

    static func load(attachmentID: String, vault: MessageVault) -> PhotoVisionMetadata? {
        guard !attachmentID.isEmpty else { return nil }
        return try? vault.readTransaction {
            loadInTransaction(attachmentID: attachmentID, vault: vault)
        }
    }

    static func save(_ metadata: PhotoVisionMetadata, attachmentID: String, vault: MessageVault) {
        guard !attachmentID.isEmpty else { return }
        guard let bytes = try? JSONEncoder().encode(metadata) else { return }
        try? vault.transaction {
            try vault.put(recordKind, attachmentID, bytes)
        }
    }

    static func remove(attachmentID: String, vault: MessageVault) {
        guard !attachmentID.isEmpty else { return }
        try? vault.transaction {
            try vault.remove(recordKind, attachmentID)
        }
    }

    /// Returns `true` when an Apple-Vision-only cache entry should be upgraded to the
    /// higher-precision CoreML `dfine-siglip2-v1` engine after the CoreML pack is installed.
    static func shouldUpgrade(cached: PhotoVisionMetadata, coreMLAvailable: Bool) -> Bool {
        coreMLAvailable && cached.engine == PhotoVisionMetadata.appleVisionEngine
    }
}
