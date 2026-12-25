import Foundation
import VipiCore

extension CustomSoundStore {
    /// Seals normalized `.caf` bytes using `MediaCryptography` + `AttachmentRepository`,
    /// writes the verified local `.caf` to both `Library/Sounds` and App Group `Library/Sounds`,
    /// uploads to Bunny storage when transport is available, and persists the own sound manifest.
    @MainActor
    static func saveAndUploadOwnSound(
        encoded: EncodedCustomSoundCaf,
        slot: CustomSoundSlot,
        groupID: UUID? = nil,
        chat: ChatSession,
        directories: [URL] = defaultCacheDirectories()
    ) async throws -> NotificationSoundWirePayload {
        guard let vault = chat.vault, let account = chat.profile?.id else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        let entityId =
            (slot == .group ? groupID?.uuidString.lowercased() : nil)
            ?? account.uuidString.lowercased()
        let cached = try writeVerifiedCaf(
            encoded.cafData,
            slot: slot,
            entityId: entityId,
            durationMs: encoded.durationMs,
            directories: directories
        )
        let mediaUUID = UUID().uuidString.lowercased()
        let mediaId = encoded.preset?.canonicalMediaId ?? mediaUUID
        var blobID: String? = nil
        var keyB64: String? = nil
        var cipherSha: String? = nil
        var cipherBytes: Int? = nil

        if encoded.preset == nil, let core = chat.core, let bytes = chat.mediaTransport {
            let repo = try AttachmentRepository(account: account)
            let stagingURL = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-upload-\(mediaUUID).caf")
            defer { try? FileManager.default.removeItem(at: stagingURL) }
            try encoded.cafData.write(to: stagingURL, options: .atomic)
            let key = MediaCryptography.freshKey()
            let (part, _) = try await MediaCryptography.shared.seal(
                source: stagingURL,
                directory: repo.ciphertext(
                    MediaPart(
                        blobID: mediaUUID,
                        role: "original",
                        plaintextBytes: Int(encoded.byteLength),
                        ciphertextBytes: Int(encoded.byteLength) + 28,
                        ciphertextSHA256: encoded.sha256
                    )
                ).deletingLastPathComponent(),
                key: key,
                attachment: mediaUUID,
                role: "original",
                maxBytes: Int(CustomSoundsPolicy.maxPayloadBytes)
            )
            let attachment = AttachmentManifest(
                version: 1,
                id: mediaUUID,
                kind: .file,
                key: key,
                original: part,
                thumbnail: nil,
                filename: "sound.caf",
                contentType: "audio/x-caf",
                width: nil,
                height: nil,
                durationMillis: Int(encoded.durationMs)
            )
            try await repo.ensureUploaded(attachment, api: chat.api, bytes: bytes, device: core.device)
            blobID = part.blobID
            keyB64 = key.base64EncodedString()
            cipherSha = part.ciphertextSHA256
            cipherBytes = part.ciphertextBytes
        }

        let prevTs = ownSound(in: vault, slot: slot, groupID: groupID)?.wire.updatedAtMs ?? 0
        let updatedAtMs = max(chat.now, prevTs + 1)
        let manifest = CustomSoundManifest(
            version: CustomSoundsPolicy.manifestVersion,
            slot: slot,
            mediaId: encoded.preset == nil ? mediaUUID : mediaId,
            sha256: encoded.sha256,
            durationMs: encoded.durationMs,
            byteLength: encoded.byteLength,
            mimeType: "audio/x-caf",
            updatedAtMs: updatedAtMs,
            removed: false
        )
        let wire = NotificationSoundWirePayload(
            manifest: manifest,
            preset: encoded.preset?.rawValue,
            blobID: blobID,
            keyBase64: keyB64,
            cipherSha256: cipherSha,
            cipherBytes: cipherBytes
        )
        try saveOwnSound(in: vault, wire: wire, localFilename: cached.filename, groupID: groupID)
        chat.revision += 1
        return wire
    }

    /// Foreground hydration for a received peer/group `NotificationSoundWirePayload`:
    /// synthesizes known built-in presets locally or downloads the E2EE Bunny blob via
    /// `AttachmentRepository`, verifies SHA-256 + container + `<= 256 KiB` + `<= 5.0s`, and
    /// writes `.caf` to both main-app and App Group `Library/Sounds/`. Never called from NSE.
    @MainActor
    static func hydrateReceivedSoundIfNeeded(
        wire: NotificationSoundWirePayload,
        entityId: String,
        chat: ChatSession,
        directories: [URL] = defaultCacheDirectories()
    ) async -> Bool {
        guard !wire.removed, let valid = wire.validated() else { return false }
        if isLocalSoundAlreadyReady(valid: valid, entityId: entityId, vault: chat.vault, directories: directories) {
            return true
        }
        if await hydratePresetIfApplicable(
            valid: valid, entityId: entityId, vault: chat.vault, directories: directories)
        {
            return true
        }
        return await downloadAndTranscodeReceivedSound(
            valid: valid, entityId: entityId, chat: chat, directories: directories)
    }

    private static func isLocalSoundAlreadyReady(
        valid: NotificationSoundWirePayload,
        entityId: String,
        vault: MessageVault?,
        directories: [URL]
    ) -> Bool {
        if valid.mimeType == "audio/x-caf",
            let filename = CustomSoundsCore.localCacheFilename(
                slot: valid.slot,
                entityId: entityId,
                soundSha256: valid.sha256,
                platformExtension: "caf"
            ),
            verifyCachedCaf(
                filename: filename,
                expectedSha256: valid.sha256,
                expectedBytes: valid.byteLength,
                directories: directories
            ).isReady
        {
            return true
        }
        guard valid.mimeType != "audio/x-caf", let vault,
            let existingAsset = try? vault.readTransaction({
                try localVerifiedAssetInTransaction(vault, slot: valid.slot, entityId: entityId)
            }),
            existingAsset.sourceSha256 == valid.sha256
        else { return false }
        return verifyCachedCaf(
            filename: existingAsset.localFilename,
            expectedSha256: existingAsset.localSha256,
            expectedBytes: existingAsset.localBytes,
            directories: directories
        ).isReady
    }

    private static func hydratePresetIfApplicable(
        valid: NotificationSoundWirePayload,
        entityId: String,
        vault: MessageVault?,
        directories: [URL]
    ) async -> Bool {
        guard let presetRaw = valid.preset, let preset = CustomSoundPreset(rawValue: presetRaw) else {
            return false
        }
        let synthesized = await Task.detached(priority: .utility) {
            try? CustomSoundAudioCodec.synthesizePresetCaf(preset)
        }.value
        guard let synthesized else { return false }
        if valid.mimeType == "audio/x-caf"
            && synthesized.sha256 == valid.sha256
            && synthesized.byteLength == valid.byteLength
        {
            return
                (try? writeVerifiedCaf(
                    synthesized.cafData,
                    slot: valid.slot,
                    entityId: entityId,
                    durationMs: synthesized.durationMs,
                    directories: directories
                )) != nil
        }
        guard valid.mimeType != "audio/x-caf", let vault,
            let cached = try? writeVerifiedCaf(
                synthesized.cafData,
                slot: valid.slot,
                entityId: entityId,
                durationMs: synthesized.durationMs,
                directories: directories
            )
        else { return false }
        let asset = LocalVerifiedCafAsset(
            sourceSha256: valid.sha256,
            localFilename: cached.filename,
            localSha256: cached.sha256,
            localBytes: cached.byteLength
        )
        try? vault.transaction {
            try saveLocalVerifiedAssetInTransaction(vault, slot: valid.slot, entityId: entityId, asset: asset)
        }
        return true
    }

    @MainActor
    private static func downloadAndTranscodeReceivedSound(
        valid: NotificationSoundWirePayload,
        entityId: String,
        chat: ChatSession,
        directories: [URL]
    ) async -> Bool {
        guard let attachment = valid.toAttachmentManifest(),
            let account = chat.profile?.id,
            let device = chat.core?.device,
            let bytes = chat.mediaTransport
        else { return false }
        do {
            let repo = try AttachmentRepository(account: account)
            let localURL = try await repo.open(attachment, thumbnail: false, bytes: bytes, device: device)
            defer { try? FileManager.default.removeItem(at: localURL) }
            let rawData = try Data(contentsOf: localURL)
            guard Int64(rawData.count) == valid.byteLength,
                Int64(rawData.count) <= CustomSoundsPolicy.maxPayloadBytes,
                sha256Hex(rawData) == valid.sha256
            else { return false }
            let canonicalMime = CustomSoundsCore.normalizeCanonicalAudioMime(valid.mimeType) ?? valid.mimeType
            let srcExt = canonicalMime == "audio/mp4" ? "m4a" : (canonicalMime == "audio/ogg" ? "opus" : "caf")
            let container = CustomSoundsCore.validateSoundContainer(
                filename: "sound.\(srcExt)",
                declaredMime: canonicalMime,
                headerBytes: rawData.prefix(64),
                byteLength: Int64(rawData.count),
                durationMs: valid.durationMs
            )
            guard container.valid else { return false }
            if canonicalMime == "audio/x-caf" {
                let decoded = try CustomSoundAudioCodec.decodeCafDataToMonoSamples(rawData)
                guard decoded.durationMs >= CustomSoundsPolicy.minDurationMs,
                    decoded.durationMs <= CustomSoundsPolicy.maxDurationMs
                else { return false }
                _ = try writeVerifiedCaf(
                    rawData,
                    slot: valid.slot,
                    entityId: entityId,
                    durationMs: decoded.durationMs,
                    directories: directories
                )
                return true
            }
            let tempSrc = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-transcode-\(UUID().uuidString.lowercased()).\(srcExt)")
            defer { try? FileManager.default.removeItem(at: tempSrc) }
            try rawData.write(to: tempSrc, options: .atomic)
            let decoded = try CustomSoundAudioCodec.decodeAudioFileToMonoSamples(at: tempSrc)
            guard decoded.durationMs >= CustomSoundsPolicy.minDurationMs,
                decoded.durationMs <= CustomSoundsPolicy.maxDurationMs
            else { return false }
            let transcoded = try CustomSoundAudioCodec.trimAndNormalize(
                sourceURL: tempSrc,
                trimStartSeconds: 0,
                trimEndSeconds: Double(decoded.durationMs) / 1_000.0
            )
            let cached = try writeVerifiedCaf(
                transcoded.cafData,
                slot: valid.slot,
                entityId: entityId,
                durationMs: transcoded.durationMs,
                directories: directories
            )
            if let vault = chat.vault {
                let asset = LocalVerifiedCafAsset(
                    sourceSha256: valid.sha256,
                    localFilename: cached.filename,
                    localSha256: cached.sha256,
                    localBytes: cached.byteLength
                )
                try? vault.transaction {
                    try saveLocalVerifiedAssetInTransaction(vault, slot: valid.slot, entityId: entityId, asset: asset)
                }
            }
            return true
        } catch {
            return false
        }
    }

    @MainActor
    static func scheduleGroupSoundHydration(groupID: UUID, chat: ChatSession) {
        guard !chat.isGuestAccount else { return }
        Task { @MainActor [weak chat] in
            guard let chat, !chat.closed else { return }
            await hydrateGroupSoundIfNeeded(groupID: groupID, chat: chat)
        }
    }

    @MainActor
    static func hydratePeerSoundsIfNeeded(peer: UUID, chat: ChatSession) async {
        guard !chat.isGuestAccount, let vault = chat.vault else { return }
        let entityId = peer.uuidString.lowercased()
        for slot in [CustomSoundSlot.message, .callMe] {
            if let wire = receivedWire(in: vault, slot: slot, entityId: entityId), !wire.removed {
                _ = await hydrateReceivedSoundIfNeeded(wire: wire, entityId: entityId, chat: chat)
            }
        }
    }

    @MainActor
    static func hydrateGroupSoundIfNeeded(groupID: UUID, chat: ChatSession) async {
        guard !chat.isGuestAccount, let vault = chat.vault else { return }
        let entityId = groupID.uuidString.lowercased()
        if let wire = receivedWire(in: vault, slot: .group, entityId: entityId), !wire.removed {
            _ = await hydrateReceivedSoundIfNeeded(wire: wire, entityId: entityId, chat: chat)
        }
    }
}

extension ChatSession {
    func customSoundGlobalPolicy() -> CustomSoundGlobalPolicy {
        _ = revision
        return CustomSoundStore.globalPolicy(in: vault)
    }

    func setCustomSoundGlobalPolicy(_ policy: CustomSoundGlobalPolicy) throws {
        guard let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try CustomSoundStore.setGlobalPolicy(in: vault, policy: policy)
        revision += 1
    }

    func customSoundPeerOverride(direct peer: UUID) -> CustomSoundPeerOverride {
        _ = revision
        return CustomSoundStore.peerOverride(in: vault, entityKey: CustomSoundStore.directEntityKey(peer))
    }

    func setCustomSoundPeerOverride(_ value: CustomSoundPeerOverride, direct peer: UUID) throws {
        guard let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try CustomSoundStore.setPeerOverride(
            in: vault,
            entityKey: CustomSoundStore.directEntityKey(peer),
            override: value
        )
        revision += 1
    }

    func customSoundGroupOverride(groupID: UUID) -> CustomSoundPeerOverride {
        _ = revision
        return CustomSoundStore.peerOverride(in: vault, entityKey: CustomSoundStore.groupEntityKey(groupID))
    }

    func setCustomSoundGroupOverride(_ value: CustomSoundPeerOverride, groupID: UUID) throws {
        guard let vault else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try CustomSoundStore.setPeerOverride(
            in: vault,
            entityKey: CustomSoundStore.groupEntityKey(groupID),
            override: value
        )
        revision += 1
    }

    func ownCustomSound(slot: CustomSoundSlot, groupID: UUID? = nil) -> CustomSoundStore.StoredOwnSound? {
        _ = revision
        return CustomSoundStore.ownSound(in: vault, slot: slot, groupID: groupID)
    }

    func receivedCustomSound(slot: CustomSoundSlot, entityId: String) -> NotificationSoundWirePayload? {
        _ = revision
        return CustomSoundStore.receivedWire(in: vault, slot: slot, entityId: entityId)
    }
}
