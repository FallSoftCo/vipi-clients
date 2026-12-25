import CryptoKit
import Foundation
import VipiCore

/// Compact (~220 B when manifest-only) fault-tolerant E2EE wire carrier for `notification_sound`
/// inside 1:1 `ChatPayload` and Groups v2 `GroupV2BroadcastPayload`.
/// Zero sound metadata is ever placed in outer APNs/FCM push payloads.
struct NotificationSoundWirePayload: Codable, Equatable, Sendable {
    let version: Int
    let slot: CustomSoundSlot
    let mediaId: String
    let sha256: String
    let durationMs: Int64
    let byteLength: Int64
    let mimeType: String
    let updatedAtMs: Int64
    let removed: Bool
    var preset: String? = nil
    var blob_id: String? = nil
    var key_b64: String? = nil
    var cipher_sha256: String? = nil
    var cipher_bytes: Int? = nil

    private enum CodingKeys: String, CodingKey {
        case version, slot, mediaId, sha256, durationMs, byteLength, mimeType, updatedAtMs, removed
        case preset, blob_id, key_b64, cipher_sha256, cipher_bytes, attachment
    }

    init(
        manifest: CustomSoundManifest,
        preset: String? = nil,
        blobID: String? = nil,
        keyBase64: String? = nil,
        cipherSha256: String? = nil,
        cipherBytes: Int? = nil
    ) {
        self.version = manifest.version
        self.slot = manifest.slot
        self.mediaId = manifest.mediaId
        self.sha256 = manifest.sha256
        self.durationMs = manifest.durationMs
        self.byteLength = manifest.byteLength
        self.mimeType = manifest.mimeType
        self.updatedAtMs = manifest.updatedAtMs
        self.removed = manifest.removed
        self.preset = preset
        self.blob_id = blobID
        self.key_b64 = keyBase64
        self.cipher_sha256 = cipherSha256
        self.cipher_bytes = cipherBytes
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        version = try c.decode(Int.self, forKey: .version)
        slot = try c.decode(CustomSoundSlot.self, forKey: .slot)
        mediaId = try c.decodeIfPresent(String.self, forKey: .mediaId) ?? ""
        sha256 = try c.decodeIfPresent(String.self, forKey: .sha256) ?? ""
        durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs) ?? 0
        byteLength = try c.decodeIfPresent(Int64.self, forKey: .byteLength) ?? 0
        mimeType = try c.decodeIfPresent(String.self, forKey: .mimeType) ?? ""
        updatedAtMs = try c.decode(Int64.self, forKey: .updatedAtMs)
        removed = try c.decodeIfPresent(Bool.self, forKey: .removed) ?? false
        preset = try c.decodeIfPresent(String.self, forKey: .preset)
        var parsedBlob = try c.decodeIfPresent(String.self, forKey: .blob_id)
        var parsedKey = try c.decodeIfPresent(String.self, forKey: .key_b64)
        var parsedCipherSha = try c.decodeIfPresent(String.self, forKey: .cipher_sha256)
        var parsedCipherBytes = try c.decodeIfPresent(Int.self, forKey: .cipher_bytes)
        if parsedBlob == nil, parsedKey == nil, parsedCipherSha == nil, parsedCipherBytes == nil,
            let nested = try? c.decodeIfPresent(AttachmentManifest.self, forKey: .attachment)
        {
            parsedBlob = nested.original.blobID
            parsedKey = nested.key.base64EncodedString()
            parsedCipherSha = nested.original.ciphertextSHA256
            parsedCipherBytes = nested.original.ciphertextBytes
        }
        blob_id = parsedBlob
        key_b64 = parsedKey
        cipher_sha256 = parsedCipherSha
        cipher_bytes = parsedCipherBytes
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(version, forKey: .version)
        try c.encode(slot, forKey: .slot)
        try c.encode(mediaId, forKey: .mediaId)
        try c.encode(sha256, forKey: .sha256)
        try c.encode(durationMs, forKey: .durationMs)
        try c.encode(byteLength, forKey: .byteLength)
        try c.encode(mimeType, forKey: .mimeType)
        try c.encode(updatedAtMs, forKey: .updatedAtMs)
        try c.encode(removed, forKey: .removed)
        try c.encodeIfPresent(preset, forKey: .preset)
        try c.encodeIfPresent(blob_id, forKey: .blob_id)
        try c.encodeIfPresent(key_b64, forKey: .key_b64)
        try c.encodeIfPresent(cipher_sha256, forKey: .cipher_sha256)
        try c.encodeIfPresent(cipher_bytes, forKey: .cipher_bytes)
    }

    var manifest: CustomSoundManifest {
        CustomSoundManifest(
            version: version,
            slot: slot,
            mediaId: mediaId,
            sha256: sha256,
            durationMs: durationMs,
            byteLength: byteLength,
            mimeType: mimeType,
            updatedAtMs: updatedAtMs,
            removed: removed
        )
    }

    func validated() -> NotificationSoundWirePayload? {
        guard CustomSoundsCore.validateManifest(manifest) == nil else { return nil }
        if removed {
            return NotificationSoundWirePayload(manifest: manifest)
        }
        let hasAnyBlobField =
            blob_id != nil || key_b64 != nil || cipher_sha256 != nil || cipher_bytes != nil
        if hasAnyBlobField {
            guard let blobID = blob_id,
                let keyB64 = key_b64,
                let cipherSha = cipher_sha256,
                let cipherBytes = cipher_bytes,
                UUID(uuidString: mediaId)?.uuidString.lowercased() == mediaId,
                UUID(uuidString: blobID)?.uuidString.lowercased() == blobID,
                Data(base64Encoded: keyB64)?.count == 32,
                CustomSoundsCore.isValidLowercaseSha256(cipherSha),
                Int64(cipherBytes) == byteLength + 28
            else { return nil }
        }
        return self
    }

    var canonicalJSONString: String? {
        guard let valid = validated() else { return nil }
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        guard let data = try? encoder.encode(valid) else { return nil }
        return String(decoding: data, as: UTF8.self)
    }

    static func decodeWire(json: String) -> NotificationSoundWirePayload? {
        guard let data = json.data(using: .utf8),
            let decoded = try? JSONDecoder().decode(NotificationSoundWirePayload.self, from: data)
        else { return nil }
        return decoded.validated()
    }

    func toAttachmentManifest() -> AttachmentManifest? {
        guard !removed,
            let blobID = blob_id,
            let keyB64 = key_b64,
            let key = Data(base64Encoded: keyB64),
            key.count == 32,
            let cipherSha = cipher_sha256,
            let cipherBytes = cipher_bytes,
            UUID(uuidString: mediaId)?.uuidString.lowercased() == mediaId
        else { return nil }
        let part = MediaPart(
            blobID: blobID,
            role: "original",
            plaintextBytes: Int(byteLength),
            ciphertextBytes: cipherBytes,
            ciphertextSHA256: cipherSha
        )
        let canonicalMime = CustomSoundsCore.normalizeCanonicalAudioMime(mimeType) ?? "audio/x-caf"
        let ext: String
        switch canonicalMime {
        case "audio/mp4": ext = "m4a"
        case "audio/ogg": ext = "opus"
        default: ext = "caf"
        }
        let manifest = AttachmentManifest(
            version: 1,
            id: mediaId,
            kind: .file,
            key: key,
            original: part,
            thumbnail: nil,
            filename: "sound.\(ext)",
            contentType: canonicalMime,
            width: nil,
            height: nil,
            durationMillis: Int(durationMs)
        )
        guard (try? manifest.validate()) != nil else { return nil }
        return manifest
    }
}

/// Fault-tolerant Codable wrapper so a malformed `notification_sound` field never drops a chat message.
struct EncodedNotificationSound: Codable, Equatable, Sendable {
    let value: NotificationSoundWirePayload?
    init(_ payload: NotificationSoundWirePayload) { value = payload }
    init(from decoder: Decoder) throws {
        value = (try? NotificationSoundWirePayload(from: decoder))?.validated()
    }
    func encode(to encoder: Encoder) throws { try value?.encode(to: encoder) }
}

/// Ownership: Encrypted vault store, dual-container `.caf` sound cache (`Library/Sounds` +
/// App Group `group.co.fallsoft.vipi.notifications/Library/Sounds`), LRU cap (`20` files / `5 MiB`),
/// Hard Safety Silencer NSE evaluator, and atomic erasure for Phase 3 Custom Notification Sounds.
/// Security: Vault kinds are strictly excluded from `.vipihistory` export; `.caf` files are written
/// with `0o600`, `completeUntilFirstUserAuthentication`, `isExcludedFromBackup = true`, and SHA-256
/// verified on every NSE resolution (zero network calls in NSE).
enum CustomSoundStore {
    static let policyKind = "custom-sound-policy"
    static let overrideKind = "custom-sound-override"
    static let manifestKind = "custom-sound-manifest"
    static let ownKind = "custom-sound-own"
    static let sentKind = "custom-sound-sent"
    static let burstKind = "custom-sound-burst"
    static let blobKind = "custom-sound-blob"
    static let globalPolicyID = "global"

    /// All vault kinds owned by Custom Sounds — strictly excluded from `.vipihistory` backups.
    static let historyBackupExcludedVaultKinds: [String] = [
        policyKind, overrideKind, manifestKind, ownKind, sentKind, burstKind, blobKind
    ]

    enum CacheError: Error, Equatable, Sendable {
        case invalidFilename
        case invalidContainer(String)
        case payloadTooLarge
        case noWritableDirectory
    }

    enum NotificationSoundOutcome: Equatable, Sendable {
        case custom(filename: String)
        case defaultSound
        case silent
    }

    struct CachedSoundFile: Equatable, Sendable {
        let filename: String
        let sha256: String
        let byteLength: Int64
        let writtenURLs: [URL]
    }

    struct VerifiedCafProbe: Equatable, Sendable {
        let isReady: Bool
        let verifiedSha256: String?
        let verifiedBytes: Int64?
        let tampered: Bool
    }

    struct StoredOwnSound: Codable, Equatable, Sendable {
        let wire: NotificationSoundWirePayload
        let localFilename: String?
    }

    struct LocalVerifiedCafAsset: Codable, Equatable, Sendable {
        let sourceSha256: String
        let localFilename: String
        let localSha256: String
        let localBytes: Int64
    }

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    static func directEntityKey(_ peer: UUID) -> String {
        "direct:" + peer.uuidString.lowercased()
    }

    static func groupEntityKey(_ groupID: UUID) -> String {
        "group:" + groupID.uuidString.lowercased()
    }

    static func slotEntityKey(slot: CustomSoundSlot, entityId: String) -> String {
        "\(slot.rawValue):\(entityId.lowercased())"
    }

    static func ownSlotKey(slot: CustomSoundSlot, groupID: UUID? = nil) -> String {
        if slot == .group, let groupID {
            return "group:\(groupID.uuidString.lowercased())"
        }
        return slot.rawValue
    }

    // MARK: - Dual-Container `.caf` Cache Directories

    static func defaultCacheDirectories() -> [URL] {
        var dirs: [URL] = []
        var seen = Set<String>()
        if let appGroup = FileManager.default.containerURL(
            forSecurityApplicationGroupIdentifier: NotificationAccess.group
        ) {
            let groupSounds = appGroup.appendingPathComponent("Library/Sounds", isDirectory: true)
            let path = groupSounds.standardizedFileURL.path
            if seen.insert(path).inserted { dirs.append(groupSounds) }
        }
        if let mainLib = FileManager.default.urls(for: .libraryDirectory, in: .userDomainMask).first {
            let appSounds = mainLib.appendingPathComponent("Sounds", isDirectory: true)
            let path = appSounds.standardizedFileURL.path
            if seen.insert(path).inserted { dirs.append(appSounds) }
        }
        return dirs
    }

    @discardableResult
    static func writeVerifiedCaf(
        _ data: Data,
        slot: CustomSoundSlot,
        entityId: String,
        durationMs: Int64,
        directories: [URL] = defaultCacheDirectories(),
        maxFiles: Int = CustomSoundsPolicy.iosMaxCachedSounds,
        maxBytes: Int64 = CustomSoundsPolicy.iosMaxCacheBytes
    ) throws -> CachedSoundFile {
        let byteLength = Int64(data.count)
        guard byteLength > 0, byteLength <= CustomSoundsPolicy.maxPayloadBytes else {
            throw CacheError.payloadTooLarge
        }
        let sha = sha256Hex(data)
        guard
            let filename = CustomSoundsCore.localCacheFilename(
                slot: slot,
                entityId: entityId,
                soundSha256: sha,
                platformExtension: "caf"
            )
        else {
            throw CacheError.invalidFilename
        }
        let validation = CustomSoundsCore.validateSoundContainer(
            filename: filename,
            declaredMime: "audio/x-caf",
            headerBytes: data.prefix(64),
            byteLength: byteLength,
            durationMs: durationMs
        )
        guard validation.valid else {
            throw CacheError.invalidContainer(validation.rejectedReason ?? "invalid")
        }
        let entityPrefix = "vipi_\(slot.rawValue)_\(CustomSoundsCore.sha256Hex(entityId).prefix(8))_"
        var written: [URL] = []
        for directory in directories {
            if let url = try? writeSingleContainerCaf(
                data,
                filename: filename,
                entityPrefix: entityPrefix,
                in: directory,
                maxFiles: maxFiles,
                maxBytes: maxBytes
            ) {
                written.append(url)
            }
        }
        guard !written.isEmpty else { throw CacheError.noWritableDirectory }
        return CachedSoundFile(filename: filename, sha256: sha, byteLength: byteLength, writtenURLs: written)
    }

    static func verifyCachedCaf(
        filename: String,
        expectedSha256: String,
        expectedBytes: Int64,
        directories: [URL] = defaultCacheDirectories()
    ) -> VerifiedCafProbe {
        guard filename.hasPrefix("vipi_"),
            filename.hasSuffix(".caf"),
            !filename.contains("/"),
            !filename.contains(".."),
            expectedBytes > 0,
            expectedBytes <= CustomSoundsPolicy.maxPayloadBytes,
            CustomSoundsCore.isValidLowercaseSha256(expectedSha256.lowercased())
        else {
            return VerifiedCafProbe(isReady: false, verifiedSha256: nil, verifiedBytes: nil, tampered: false)
        }
        let fm = FileManager.default
        let normalizedExpected = expectedSha256.lowercased()
        var sawTampered = false
        var firstValid: VerifiedCafProbe? = nil
        var validURLs: [URL] = []
        var lastActualSha: String? = nil
        var lastActualBytes: Int64? = nil
        for directory in directories {
            let fileURL = directory.appendingPathComponent(filename)
            guard fm.fileExists(atPath: fileURL.path) else { continue }
            // Check file size BEFORE allocating Data to protect NSE 24 MiB Jetsam ceiling.
            let meta = try? fileURL.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey])
            guard meta?.isRegularFile == true, let reportedSize = meta?.fileSize else {
                try? fm.removeItem(at: fileURL)
                sawTampered = true
                continue
            }
            let reportedBytes = Int64(reportedSize)
            if reportedBytes != expectedBytes || reportedBytes > CustomSoundsPolicy.maxPayloadBytes {
                try? fm.removeItem(at: fileURL)
                sawTampered = true
                lastActualBytes = reportedBytes
                continue
            }
            guard let data = try? Data(contentsOf: fileURL) else {
                try? fm.removeItem(at: fileURL)
                sawTampered = true
                continue
            }
            let actualBytes = Int64(data.count)
            let actualSha = sha256Hex(data)
            let headerOK =
                CustomSoundsCore.validateSoundContainer(
                    filename: filename,
                    declaredMime: "audio/x-caf",
                    headerBytes: data.prefix(64),
                    byteLength: actualBytes,
                    durationMs: CustomSoundsPolicy.minDurationMs
                ).valid
            if actualBytes == expectedBytes && actualSha == normalizedExpected && headerOK {
                validURLs.append(fileURL)
                if firstValid == nil {
                    firstValid = VerifiedCafProbe(
                        isReady: true,
                        verifiedSha256: actualSha,
                        verifiedBytes: actualBytes,
                        tampered: false
                    )
                }
            } else {
                // Fail closed: immediately purge tampered or corrupted sound file on disk.
                try? fm.removeItem(at: fileURL)
                sawTampered = true
                lastActualSha = actualSha
                lastActualBytes = actualBytes
            }
        }
        if sawTampered {
            // If any container held a tampered copy, purge all sibling copies so iOS cannot race
            // and load an inconsistent file from either container.
            for url in validURLs { try? fm.removeItem(at: url) }
            return VerifiedCafProbe(
                isReady: false,
                verifiedSha256: lastActualSha,
                verifiedBytes: lastActualBytes,
                tampered: true
            )
        }
        return firstValid
            ?? VerifiedCafProbe(
                isReady: false,
                verifiedSha256: lastActualSha,
                verifiedBytes: lastActualBytes,
                tampered: false
            )
    }

    static func readVerifiedCafData(
        filename: String,
        expectedSha256: String,
        expectedBytes: Int64,
        directories: [URL] = defaultCacheDirectories()
    ) -> Data? {
        let probe = verifyCachedCaf(
            filename: filename,
            expectedSha256: expectedSha256,
            expectedBytes: expectedBytes,
            directories: directories
        )
        guard probe.isReady else { return nil }
        for directory in directories {
            let fileURL = directory.appendingPathComponent(filename)
            let size = (try? fileURL.resourceValues(forKeys: [.fileSizeKey]).fileSize).map(Int64.init)
            guard size == expectedBytes, (size ?? 0) <= CustomSoundsPolicy.maxPayloadBytes else { continue }
            if let data = try? Data(contentsOf: fileURL),
                Int64(data.count) == expectedBytes,
                sha256Hex(data) == expectedSha256.lowercased()
            {
                return data
            }
        }
        return nil
    }

    static func removeCachedFiles(
        forEntityId entityId: String,
        slot: CustomSoundSlot? = nil,
        directories: [URL] = defaultCacheDirectories()
    ) {
        let entityHash8 = String(CustomSoundsCore.sha256Hex(entityId).prefix(8))
        let prefixes: [String]
        if let slot {
            prefixes = ["vipi_\(slot.rawValue)_\(entityHash8)_"]
        } else {
            prefixes = CustomSoundSlot.allCases.map { "vipi_\($0.rawValue)_\(entityHash8)_" }
        }
        let fm = FileManager.default
        for directory in directories {
            guard let items = try? fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil) else {
                continue
            }
            for item in items {
                let name = item.lastPathComponent
                if prefixes.contains(where: { name.hasPrefix($0) }) && name.hasSuffix(".caf") {
                    try? fm.removeItem(at: item)
                }
            }
        }
    }

    static func wipeAllCachedSoundFiles(directories: [URL] = defaultCacheDirectories()) {
        let fm = FileManager.default
        for directory in directories {
            guard let items = try? fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: nil) else {
                continue
            }
            for item in items {
                let name = item.lastPathComponent
                if name.hasPrefix("vipi_") && name.hasSuffix(".caf") {
                    try? fm.removeItem(at: item)
                }
            }
        }
    }

    // MARK: - Global Policy & Per-Entity Overrides (Vault-Backed)

    static func globalPolicyInTransaction(_ vault: MessageVault) throws -> CustomSoundGlobalPolicy {
        guard let bytes = try vault.get(policyKind, globalPolicyID),
            let decoded = try? decoder.decode(CustomSoundGlobalPolicy.self, from: bytes)
        else {
            return CustomSoundsPolicy.defaultGlobalPolicy
        }
        return decoded
    }

    static func globalPolicy(in vault: MessageVault?) -> CustomSoundGlobalPolicy {
        guard let vault else { return CustomSoundsPolicy.defaultGlobalPolicy }
        return (try? vault.readTransaction { try globalPolicyInTransaction(vault) })
            ?? CustomSoundsPolicy.defaultGlobalPolicy
    }

    static func setGlobalPolicy(in vault: MessageVault, policy: CustomSoundGlobalPolicy) throws {
        try vault.transaction {
            try vault.put(policyKind, globalPolicyID, encoder.encode(policy))
        }
    }

    static func peerOverrideInTransaction(
        _ vault: MessageVault,
        entityKey: String
    ) throws -> CustomSoundPeerOverride {
        guard let bytes = try vault.get(overrideKind, entityKey),
            let decoded = try? decoder.decode(CustomSoundPeerOverride.self, from: bytes)
        else {
            return .inherit
        }
        return decoded
    }

    static func peerOverride(in vault: MessageVault?, entityKey: String) -> CustomSoundPeerOverride {
        guard let vault else { return .inherit }
        return (try? vault.readTransaction { try peerOverrideInTransaction(vault, entityKey: entityKey) }) ?? .inherit
    }

    static func setPeerOverride(
        in vault: MessageVault,
        entityKey: String,
        override value: CustomSoundPeerOverride
    ) throws {
        try vault.transaction {
            if value == .inherit {
                try vault.remove(overrideKind, entityKey)
            } else {
                try vault.put(overrideKind, entityKey, encoder.encode(value))
            }
        }
    }

    // MARK: - Own Outgoing & Received Manifests (Vault-Backed)

    static func ownSoundInTransaction(
        _ vault: MessageVault,
        slot: CustomSoundSlot,
        groupID: UUID? = nil
    ) throws -> StoredOwnSound? {
        let recordKey = ownSlotKey(slot: slot, groupID: groupID)
        guard let bytes = try vault.get(ownKind, recordKey) else { return nil }
        return try? decoder.decode(StoredOwnSound.self, from: bytes)
    }

    static func ownSound(
        in vault: MessageVault?,
        slot: CustomSoundSlot,
        groupID: UUID? = nil
    ) -> StoredOwnSound? {
        guard let vault else { return nil }
        return (try? vault.readTransaction { try ownSoundInTransaction(vault, slot: slot, groupID: groupID) }) ?? nil
    }

    static func saveOwnSoundInTransaction(
        _ vault: MessageVault,
        wire: NotificationSoundWirePayload,
        localFilename: String?,
        groupID: UUID? = nil
    ) throws {
        guard let valid = wire.validated() else { throw MessageVault.Failure.invalidRecord }
        let recordKey = ownSlotKey(slot: valid.slot, groupID: groupID)
        let record = StoredOwnSound(wire: valid, localFilename: localFilename)
        try vault.put(ownKind, recordKey, encoder.encode(record))
        if valid.slot == .group, let groupID {
            let groupKey = groupID.uuidString.lowercased()
            let key = slotEntityKey(slot: .group, entityId: groupKey)
            try vault.put(manifestKind, key, encoder.encode(valid))
        }
    }

    static func saveOwnSound(
        in vault: MessageVault,
        wire: NotificationSoundWirePayload,
        localFilename: String?,
        groupID: UUID? = nil
    ) throws {
        try vault.transaction {
            try saveOwnSoundInTransaction(vault, wire: wire, localFilename: localFilename, groupID: groupID)
        }
    }

    @discardableResult
    static func resetOwnSound(
        in vault: MessageVault,
        slot: CustomSoundSlot,
        groupID: UUID? = nil,
        nowMs: Int64,
        directories: [URL] = defaultCacheDirectories()
    ) throws -> NotificationSoundWirePayload {
        let tombstone: NotificationSoundWirePayload = try vault.transaction {
            let existing = try ownSoundInTransaction(vault, slot: slot, groupID: groupID)
            let prevTs = existing?.wire.updatedAtMs ?? 0
            let nextTs = max(nowMs, prevTs + 1)
            let manifest = CustomSoundManifest(
                version: CustomSoundsPolicy.manifestVersion,
                slot: slot,
                mediaId: "",
                sha256: "",
                durationMs: 0,
                byteLength: 0,
                mimeType: "",
                updatedAtMs: nextTs,
                removed: true
            )
            let wire = NotificationSoundWirePayload(manifest: manifest)
            try saveOwnSoundInTransaction(vault, wire: wire, localFilename: nil, groupID: groupID)
            return wire
        }
        let entityId =
            (slot == .group ? groupID?.uuidString.lowercased() : nil)
            ?? vault.account.uuidString.lowercased()
        removeCachedFiles(forEntityId: entityId, slot: slot, directories: directories)
        return tombstone
    }

    static func receivedWireInTransaction(
        _ vault: MessageVault,
        slot: CustomSoundSlot,
        entityId: String
    ) throws -> NotificationSoundWirePayload? {
        let key = slotEntityKey(slot: slot, entityId: entityId)
        guard let bytes = try vault.get(manifestKind, key) else { return nil }
        return (try? decoder.decode(NotificationSoundWirePayload.self, from: bytes))?.validated()
    }

    static func receivedWire(
        in vault: MessageVault?,
        slot: CustomSoundSlot,
        entityId: String
    ) -> NotificationSoundWirePayload? {
        guard let vault else { return nil }
        return
            (try? vault.readTransaction {
                try receivedWireInTransaction(vault, slot: slot, entityId: entityId)
            }) ?? nil
    }

    @discardableResult
    static func receiveManifestInTransaction(
        _ vault: MessageVault,
        entityId: String,
        expectedSlot: CustomSoundSlot? = nil,
        incoming: NotificationSoundWirePayload,
        isTrusted: Bool,
        isBlocked: Bool,
        hasUnreviewedIdentityChange: Bool,
        nowMs: Int64,
        directories: [URL] = defaultCacheDirectories()
    ) throws -> CustomSoundManifestUpdateDecision {
        guard isTrusted, !isBlocked, !hasUnreviewedIdentityChange else {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: "untrusted_or_blocked")
        }
        guard let valid = incoming.validated() else {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: "invalid_manifest")
        }
        if let expectedSlot, valid.slot != expectedSlot {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: "slot_mismatch")
        }
        let existing = try receivedWireInTransaction(vault, slot: valid.slot, entityId: entityId)?.manifest
        let decision = CustomSoundsCore.shouldAcceptManifestUpdate(
            current: existing,
            incoming: valid.manifest,
            nowMs: nowMs
        )
        guard decision.accepted else { return decision }
        let key = slotEntityKey(slot: valid.slot, entityId: entityId)
        try vault.put(manifestKind, key, encoder.encode(valid))
        try vault.remove(blobKind, key)
        if valid.removed {
            removeCachedFiles(forEntityId: entityId, slot: valid.slot, directories: directories)
        }
        return decision
    }

    static func saveLocalVerifiedAssetInTransaction(
        _ vault: MessageVault,
        slot: CustomSoundSlot,
        entityId: String,
        asset: LocalVerifiedCafAsset
    ) throws {
        let key = slotEntityKey(slot: slot, entityId: entityId)
        try vault.put(blobKind, key, encoder.encode(asset))
    }

    static func localVerifiedAssetInTransaction(
        _ vault: MessageVault,
        slot: CustomSoundSlot,
        entityId: String
    ) throws -> LocalVerifiedCafAsset? {
        let key = slotEntityKey(slot: slot, entityId: entityId)
        guard let bytes = try vault.get(blobKind, key) else { return nil }
        return try? decoder.decode(LocalVerifiedCafAsset.self, from: bytes)
    }

    static func wipeEphemeralForDeviceReplacementInTransaction(_ vault: MessageVault) throws {
        for kind in [sentKind, burstKind, manifestKind, blobKind] {
            for id in try vault.ids(kind) { try vault.remove(kind, id) }
        }
    }

    // MARK: - Outbound E2EE Piggyback & Sent Receipts

    static func outboundDirectSoundIfNeededInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        slot: CustomSoundSlot,
        peerDeviceKey: String,
        isGuestAccount: Bool
    ) throws -> NotificationSoundWirePayload? {
        guard !isGuestAccount, slot == .message || slot == .callMe else { return nil }
        let trust = try LocalRoutineStore.trustContextInTransaction(
            vault, peer: peer, isGuestAccount: isGuestAccount
        )
        guard trust.canShareOrAcceptProfileHints else { return nil }
        guard let own = try ownSoundInTransaction(vault, slot: slot),
            let valid = own.wire.validated()
        else { return nil }
        let receiptKey = "\(slot.rawValue):\(peer.uuidString.lowercased())/\(peerDeviceKey)"
        let lastSent =
            try vault.get(sentKind, receiptKey).flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
        if valid.removed && lastSent == 0 { return nil }
        guard valid.updatedAtMs > lastSent else { return nil }
        return valid
    }

    static func markDirectSoundSentReceiptInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        slot: CustomSoundSlot,
        peerDeviceKey: String,
        updatedAtMs: Int64
    ) throws {
        let receiptKey = "\(slot.rawValue):\(peer.uuidString.lowercased())/\(peerDeviceKey)"
        let previous =
            try vault.get(sentKind, receiptKey).flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
        if updatedAtMs > previous {
            try vault.put(sentKind, receiptKey, Data(String(updatedAtMs).utf8))
        }
    }

    static func outboundGroupSoundIfNeededInTransaction(
        _ vault: MessageVault,
        groupID: UUID
    ) throws -> NotificationSoundWirePayload? {
        guard let own = try ownSoundInTransaction(vault, slot: .group, groupID: groupID),
            let valid = own.wire.validated(),
            valid.slot == .group
        else { return nil }
        return valid
    }

    // MARK: - Hard Safety Silencer NSE Evaluators (Zero Network, Strict Vault + Disk Verification)

    static func evaluateDirectNotificationSoundInTransaction(
        vault: MessageVault,
        peer: UUID,
        slot: CustomSoundSlot,
        nowMs: Int64,
        isSignedIn: Bool = true,
        isGuestAccount: Bool = false,
        isOsDndActive: Bool = false,
        directories: [URL] = defaultCacheDirectories()
    ) throws -> (outcome: NotificationSoundOutcome, decision: CustomSoundPlaybackDecision) {
        let peerKey = peer.uuidString.lowercased()
        let globalPolicy = try globalPolicyInTransaction(vault)
        let peerOverride = try peerOverrideInTransaction(vault, entityKey: directEntityKey(peer))
        let isBlocked = try vault.get("blocked", peerKey) != nil
        let identityChanged = try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey)
        let isTrusted = try MessageRequests.isTrustedInTransaction(vault, peer: peer)
        let isMessageRequest = !isBlocked && !isTrusted
        let isChatMuted = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: peer).muted
        let isPeerGuest = try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer)
        let schedule = try LocalRoutineStore.loadScheduleInTransaction(vault)
        let routineState = LocalRoutineEngine.evaluate(schedule: schedule, nowMs: nowMs)
        let isDowntimeActive = routineState.isAlertHolding && routineState.activeKind == .downtime
        let isEtiquetteQuietWindow = routineState.isAlertHolding
        let manifest = try receivedWireInTransaction(vault, slot: slot, entityId: peerKey)?.manifest
        let lastPlayMs = try lastBurstPlayMsInTransaction(vault, slot: slot, entityId: peerKey)

        return try finalizePlaybackEvaluationInTransaction(
            vault: vault,
            slot: slot,
            entityId: peerKey,
            globalPolicy: globalPolicy,
            peerOverride: peerOverride,
            isSignedIn: isSignedIn,
            isGuest: isGuestAccount || isPeerGuest,
            isTrustedSender: isTrusted,
            isMessageRequest: isMessageRequest,
            isBlocked: isBlocked,
            hasUnreviewedIdentityChange: identityChanged,
            isChatMuted: isChatMuted,
            isDowntimeActive: isDowntimeActive,
            isEtiquetteQuietWindow: isEtiquetteQuietWindow,
            isOsDndActive: isOsDndActive,
            nowMs: nowMs,
            lastCustomPlayAtMs: lastPlayMs,
            manifest: manifest,
            directories: directories
        )
    }

    static func evaluateGroupNotificationSoundInTransaction(
        vault: MessageVault,
        groupID: UUID,
        sender: UUID,
        nowMs: Int64,
        isSignedIn: Bool = true,
        isGuestAccount: Bool = false,
        isOsDndActive: Bool = false,
        directories: [URL] = defaultCacheDirectories()
    ) throws -> (outcome: NotificationSoundOutcome, decision: CustomSoundPlaybackDecision) {
        let groupKey = groupID.uuidString.lowercased()
        let senderKey = sender.uuidString.lowercased()
        let globalPolicy = try globalPolicyInTransaction(vault)
        let groupOverride = try peerOverrideInTransaction(vault, entityKey: groupEntityKey(groupID))
        let isBlocked = try vault.get("blocked", senderKey) != nil
        let identityChanged = try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: senderKey)
        let isGroupMuted = try EtiquetteHoldStore.isGroupMutedInTransaction(vault, groupID: groupID)
        let schedule = try LocalRoutineStore.loadScheduleInTransaction(vault)
        let routineState = LocalRoutineEngine.evaluate(schedule: schedule, nowMs: nowMs)
        let isDowntimeActive = routineState.isAlertHolding && routineState.activeKind == .downtime
        let isEtiquetteQuietWindow = routineState.isAlertHolding
        let manifest = try receivedWireInTransaction(vault, slot: .group, entityId: groupKey)?.manifest
        let lastPlayMs = try lastBurstPlayMsInTransaction(vault, slot: .group, entityId: groupKey)

        return try finalizePlaybackEvaluationInTransaction(
            vault: vault,
            slot: .group,
            entityId: groupKey,
            globalPolicy: globalPolicy,
            peerOverride: groupOverride,
            isSignedIn: isSignedIn,
            isGuest: isGuestAccount,
            isTrustedSender: true,
            isMessageRequest: false,
            isBlocked: isBlocked,
            hasUnreviewedIdentityChange: identityChanged,
            isChatMuted: isGroupMuted,
            isDowntimeActive: isDowntimeActive,
            isEtiquetteQuietWindow: isEtiquetteQuietWindow,
            isOsDndActive: isOsDndActive,
            nowMs: nowMs,
            lastCustomPlayAtMs: lastPlayMs,
            manifest: manifest,
            directories: directories
        )
    }

    // MARK: - Atomic Wipe (Peer Delete, Peer Block, Group Leave, Sign-Out, Account Deletion)

    static func wipeDirectInTransaction(
        _ vault: MessageVault,
        peer: UUID,
        directories: [URL] = defaultCacheDirectories()
    ) throws {
        let peerKey = peer.uuidString.lowercased()
        try vault.remove(overrideKind, directEntityKey(peer))
        for slot in [CustomSoundSlot.message, .callMe] {
            let key = slotEntityKey(slot: slot, entityId: peerKey)
            try vault.remove(manifestKind, key)
            try vault.remove(burstKind, key)
            try vault.remove(blobKind, key)
            let sentPrefix = "\(slot.rawValue):\(peerKey)/"
            var before: String? = nil
            while true {
                let page = try vault.pageIDs(sentKind, prefix: sentPrefix, before: before, limit: 100)
                if page.isEmpty { break }
                for id in page { try vault.remove(sentKind, id) }
                if page.count < 100 { break }
                before = page.last
            }
        }
        removeCachedFiles(forEntityId: peerKey, slot: nil, directories: directories)
    }

    static func wipeGroupInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        directories: [URL] = defaultCacheDirectories()
    ) throws {
        let groupKey = groupID.uuidString.lowercased()
        let key = slotEntityKey(slot: .group, entityId: groupKey)
        try vault.remove(overrideKind, groupEntityKey(groupID))
        try vault.remove(manifestKind, key)
        try vault.remove(burstKind, key)
        try vault.remove(blobKind, key)
        try vault.remove(ownKind, ownSlotKey(slot: .group, groupID: groupID))
        removeCachedFiles(forEntityId: groupKey, slot: .group, directories: directories)
    }

    // MARK: - Private Helpers

    private static func finalizePlaybackEvaluationInTransaction(
        vault: MessageVault,
        slot: CustomSoundSlot,
        entityId: String,
        globalPolicy: CustomSoundGlobalPolicy,
        peerOverride: CustomSoundPeerOverride,
        isSignedIn: Bool,
        isGuest: Bool,
        isTrustedSender: Bool,
        isMessageRequest: Bool,
        isBlocked: Bool,
        hasUnreviewedIdentityChange: Bool,
        isChatMuted: Bool,
        isDowntimeActive: Bool,
        isEtiquetteQuietWindow: Bool,
        isOsDndActive: Bool,
        nowMs: Int64,
        lastCustomPlayAtMs: Int64?,
        manifest: CustomSoundManifest?,
        directories: [URL]
    ) throws -> (outcome: NotificationSoundOutcome, decision: CustomSoundPlaybackDecision) {
        let candidateFilename: String?
        let probe: VerifiedCafProbe
        let verifiedShaForPolicy: String?
        let verifiedBytesForPolicy: Int64?
        if let manifest, !manifest.removed {
            if manifest.mimeType == "audio/x-caf",
                let filename = CustomSoundsCore.localCacheFilename(
                    slot: slot,
                    entityId: entityId,
                    soundSha256: manifest.sha256,
                    platformExtension: "caf"
                )
            {
                candidateFilename = filename
                probe = verifyCachedCaf(
                    filename: filename,
                    expectedSha256: manifest.sha256,
                    expectedBytes: manifest.byteLength,
                    directories: directories
                )
                verifiedShaForPolicy = probe.verifiedSha256
                verifiedBytesForPolicy = probe.verifiedBytes
            } else if let asset = try localVerifiedAssetInTransaction(vault, slot: slot, entityId: entityId),
                asset.sourceSha256 == manifest.sha256
            {
                candidateFilename = asset.localFilename
                probe = verifyCachedCaf(
                    filename: asset.localFilename,
                    expectedSha256: asset.localSha256,
                    expectedBytes: asset.localBytes,
                    directories: directories
                )
                verifiedShaForPolicy = probe.isReady ? manifest.sha256 : nil
                verifiedBytesForPolicy = probe.isReady ? manifest.byteLength : nil
            } else {
                candidateFilename = nil
                probe = VerifiedCafProbe(isReady: false, verifiedSha256: nil, verifiedBytes: nil, tampered: false)
                verifiedShaForPolicy = nil
                verifiedBytesForPolicy = nil
            }
        } else {
            candidateFilename = nil
            probe = VerifiedCafProbe(isReady: false, verifiedSha256: nil, verifiedBytes: nil, tampered: false)
            verifiedShaForPolicy = nil
            verifiedBytesForPolicy = nil
        }
        let ctx = CustomSoundEvaluationContext(
            eventSlot: slot,
            entityId: entityId,
            globalPolicy: globalPolicy,
            peerOverride: peerOverride,
            isSignedIn: isSignedIn,
            isGuest: isGuest,
            isTrustedSender: isTrustedSender,
            isMessageRequest: isMessageRequest,
            isBlocked: isBlocked,
            hasUnreviewedIdentityChange: hasUnreviewedIdentityChange,
            isChatMuted: isChatMuted,
            isDowntimeActive: isDowntimeActive,
            isEtiquetteQuietWindow: isEtiquetteQuietWindow,
            isOsDndActive: isOsDndActive,
            nowMs: nowMs,
            lastCustomPlayAtMs: lastCustomPlayAtMs,
            burstCooldownMs: CustomSoundsPolicy.burstCooldownMs,
            manifest: manifest,
            verifiedBlobSha256: verifiedShaForPolicy,
            verifiedBlobBytes: verifiedBytesForPolicy,
            isLocalAssetReady: probe.isReady
        )
        let decision = CustomSoundsCore.evaluatePlayback(ctx)
        switch decision.action {
        case .playCustom:
            if let updatedTs = decision.updatedLastCustomPlayAtMs {
                let burstKey = slotEntityKey(slot: slot, entityId: entityId)
                try vault.put(burstKind, burstKey, Data(String(updatedTs).utf8))
            }
            if let filename = candidateFilename, probe.isReady {
                return (.custom(filename: filename), decision)
            }
            return (.defaultSound, decision)
        case .silent:
            return (.silent, decision)
        case .fallbackDefault:
            return (.defaultSound, decision)
        }
    }

    private static func lastBurstPlayMsInTransaction(
        _ vault: MessageVault,
        slot: CustomSoundSlot,
        entityId: String
    ) throws -> Int64? {
        let key = slotEntityKey(slot: slot, entityId: entityId)
        return try vault.get(burstKind, key).flatMap { Int64(String(decoding: $0, as: UTF8.self)) }
    }

    private static func writeSingleContainerCaf(
        _ data: Data,
        filename: String,
        entityPrefix: String,
        in directory: URL,
        maxFiles: Int,
        maxBytes: Int64
    ) throws -> URL {
        let fm = FileManager.default
        var dirURL = directory
        try fm.createDirectory(
            at: dirURL,
            withIntermediateDirectories: true,
            attributes: [
                .posixPermissions: 0o700,
                .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication
            ]
        )
        var dirValues = URLResourceValues()
        dirValues.isExcludedFromBackup = true
        try? dirURL.setResourceValues(dirValues)

        if let existing = try? fm.contentsOfDirectory(at: dirURL, includingPropertiesForKeys: nil) {
            for item in existing {
                let name = item.lastPathComponent
                if name.hasPrefix(entityPrefix) && name.hasSuffix(".caf") && name != filename {
                    try? fm.removeItem(at: item)
                }
            }
        }

        let partial = dirURL.appendingPathComponent(".tmp-\(UUID().uuidString.lowercased()).caf")
        var target = dirURL.appendingPathComponent(filename)
        defer {
            if fm.fileExists(atPath: partial.path) { try? fm.removeItem(at: partial) }
        }
        try data.write(to: partial, options: .atomic)
        try fm.setAttributes(
            [
                .posixPermissions: 0o600,
                .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication
            ],
            ofItemAtPath: partial.path
        )
        if fm.fileExists(atPath: target.path) {
            _ = try fm.replaceItemAt(target, withItemAt: partial)
        } else {
            try fm.moveItem(at: partial, to: target)
        }
        try fm.setAttributes(
            [
                .posixPermissions: 0o600,
                .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication
            ],
            ofItemAtPath: target.path
        )
        var fileValues = URLResourceValues()
        fileValues.isExcludedFromBackup = true
        try target.setResourceValues(fileValues)
        enforceLRUCap(in: dirURL, preserving: filename, maxFiles: maxFiles, maxBytes: maxBytes)
        return target
    }

    static func enforceLRUCap(
        in directory: URL,
        preserving protectedFilename: String?,
        maxFiles: Int = CustomSoundsPolicy.iosMaxCachedSounds,
        maxBytes: Int64 = CustomSoundsPolicy.iosMaxCacheBytes
    ) {
        let fm = FileManager.default
        let keys: [URLResourceKey] = [.isRegularFileKey, .fileSizeKey, .contentModificationDateKey]
        guard let urls = try? fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: keys) else {
            return
        }
        var entries: [(url: URL, name: String, size: Int64, mtime: Date)] = []
        var totalBytes: Int64 = 0
        for url in urls {
            let name = url.lastPathComponent
            guard name.hasPrefix("vipi_") && name.hasSuffix(".caf") else { continue }
            guard let values = try? url.resourceValues(forKeys: Set(keys)),
                values.isRegularFile == true,
                let fileSize = values.fileSize
            else { continue }
            let size64 = Int64(fileSize)
            let mtime = values.contentModificationDate ?? .distantPast
            entries.append((url, name, size64, mtime))
            totalBytes += size64
        }
        guard entries.count > maxFiles || totalBytes > maxBytes else { return }
        entries.sort { lhs, rhs in
            if lhs.mtime != rhs.mtime { return lhs.mtime < rhs.mtime }
            return lhs.name < rhs.name
        }
        var remainingCount = entries.count
        for entry in entries {
            guard remainingCount > maxFiles || totalBytes > maxBytes else { break }
            if entry.name == protectedFilename { continue }
            if (try? fm.removeItem(at: entry.url)) != nil {
                remainingCount -= 1
                totalBytes -= entry.size
            }
        }
    }

    static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }
}
