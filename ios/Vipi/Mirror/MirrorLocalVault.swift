import Foundation
import Observation
import VipiCore

/// Exported `.vipiavatarpack` gift result verified by `MirrorPackCodec`.
struct ExportedMirrorGiftPack: Sendable {
    let envelope: MirrorAvatarPackEnvelope
    let canonicalJson: String
    let packFileURL: URL
}

/// App-private, iCloud-backup-excluded local `Mirror` avatar vault (`Floor -1`).
///
/// Persists the user's active `MirrorIdentityDescriptor`, SHA-256-verified `.vipiavatarpack`
/// envelopes, gift sender receipts, and peer avatar revision cache inside
/// `Application Support/MirrorVaultV1`, wired into `AccountDeletion.eraseLocal` and sign-out /
/// account-switch cleanup so zero files survive local account erasure.
@MainActor
@Observable
final class MirrorLocalVault {
    static let shared = MirrorLocalVault()
    static let vaultFolderName = "MirrorVaultV1"
    static let giftExportFolderName = "MirrorGiftExports"

    enum VaultError: Error, Equatable {
        case invalidIdentity(String)
        case invalidGiftPack(String)
    }

    let vaultDirectory: URL
    let giftExportDirectory: URL

    private(set) var state = MirrorLocalVaultState()
    private var installedEnvelopes: [String: MirrorAvatarPackEnvelope] = [:]
    @ObservationIgnored private var pendingStarterIdentity: MirrorIdentityDescriptor?
    @ObservationIgnored private var pendingPersistTask: Task<Void, Never>?

    private var activeIdentityURL: URL {
        vaultDirectory.appendingPathComponent("mirror-active-identity-v1.json")
    }
    private var peerIdentitiesURL: URL {
        vaultDirectory.appendingPathComponent("mirror-peer-avatar-cache-v1.json")
    }
    private var giftReceiptsURL: URL {
        vaultDirectory.appendingPathComponent("mirror-gift-receipts-v1.json")
    }
    private var packsDirectoryURL: URL {
        vaultDirectory.appendingPathComponent("packs", isDirectory: true)
    }

    init(
        vaultDirectory: URL = URL.applicationSupportDirectory.appendingPathComponent(
            MirrorLocalVault.vaultFolderName,
            isDirectory: true
        ),
        giftExportDirectory: URL = FileManager.default.temporaryDirectory.appendingPathComponent(
            MirrorLocalVault.giftExportFolderName,
            isDirectory: true
        )
    ) {
        self.vaultDirectory = vaultDirectory
        self.giftExportDirectory = giftExportDirectory
        reloadFromDisk()
    }

    /// Picks a starter character uniformly from the full roster so new users and
    /// `1.1.2 → 1.1.3` upgraders aren't all defaulted to `red_fox`.
    static func randomStarterIdentity(
        catalog: MirrorCatalog = MirrorV3CatalogCodec.corePackV3,
        using generator: inout some RandomNumberGenerator
    ) -> MirrorIdentityDescriptor {
        let roster = catalog.species.keys.sorted()
        let pickedSpecies = roster.randomElement(using: &generator) ?? "red_fox"
        return MirrorIdentityDescriptor(
            version: MirrorPolicy.schemaVersion,
            revision: 1,
            mode: .hybrid,
            speciesId: pickedSpecies
        )
    }

    static func defaultStarterIdentity(
        catalog: MirrorCatalog = MirrorV3CatalogCodec.corePackV3
    ) -> MirrorIdentityDescriptor {
        var generator = SystemRandomNumberGenerator()
        return randomStarterIdentity(catalog: catalog, using: &generator)
    }

    func currentCatalog() -> MirrorCatalog {
        var merged = MirrorV3CatalogCodec.corePackV3
        for packId in installedEnvelopes.keys.sorted() {
            if let pack = installedEnvelopes[packId] {
                merged = merged.mergingPack(pack)
            }
        }
        return merged
    }

    /// Ensures the user has a persisted randomized character in the local vault
    /// so every launch and view renders the same character without flickering.
    @discardableResult
    func ensureActiveIdentity(catalog: MirrorCatalog? = nil) -> MirrorIdentityDescriptor {
        if let existing = state.activeIdentity {
            return existing
        }
        let starter = pendingStarterIdentity ?? Self.defaultStarterIdentity(catalog: catalog ?? currentCatalog())
        pendingPersistTask?.cancel()
        pendingPersistTask = nil
        pendingStarterIdentity = starter
        if let saved = try? saveActiveIdentity(starter) {
            return saved
        }
        return starter
    }

    /// Read-safe identity accessor for SwiftUI `body` evaluation: caches one random
    /// pick in memory and persists it on the next main-actor turn so view updates
    /// never mutate `@Observable` state synchronously or flicker between renders.
    func currentOrRandomIdentity() -> MirrorIdentityDescriptor {
        if let existing = state.activeIdentity {
            return existing
        }
        if let pending = pendingStarterIdentity {
            return pending
        }
        let starter = Self.defaultStarterIdentity(catalog: currentCatalog())
        pendingStarterIdentity = starter
        pendingPersistTask = Task { @MainActor [weak self] in
            guard let self, !Task.isCancelled,
                self.state.activeIdentity == nil,
                self.pendingStarterIdentity == starter
            else { return }
            _ = try? self.saveActiveIdentity(starter)
        }
        return starter
    }

    func loadOrDefaultIdentity() -> MirrorIdentityDescriptor {
        ensureActiveIdentity()
    }

    @discardableResult
    func saveActiveIdentity(
        _ identity: MirrorIdentityDescriptor
    ) throws -> MirrorIdentityDescriptor {
        pendingPersistTask?.cancel()
        pendingPersistTask = nil
        pendingStarterIdentity = nil
        let prevRev = state.activeIdentity?.revision ?? 0
        let nextRev = max(prevRev + 1, identity.revision, 1)
        let candidate = MirrorIdentityDescriptor(
            version: MirrorPolicy.schemaVersion,
            revision: nextRev,
            mode: identity.mode,
            speciesId: identity.speciesId,
            parts: identity.parts,
            tints: identity.tints,
            fallbacks: identity.fallbacks,
            phaseSeed: identity.phaseSeed
        )
        let encoded = MirrorPackCodec.encodeIdentityJson(candidate)
        let decoded = MirrorPackCodec.decodeIdentityJson(encoded)
        guard let verified = decoded.identity else {
            throw VaultError.invalidIdentity(decoded.errorReason ?? "invalid_identity")
        }
        try writeProtectedUTF8(encoded, to: activeIdentityURL)
        state = MirrorLocalVaultState(
            activeIdentity: verified,
            peerIdentities: state.peerIdentities,
            customPartsById: state.customPartsById,
            installedPackIds: state.installedPackIds,
            giftSenderByPackId: state.giftSenderByPackId
        )
        return verified
    }

    func installAvatarPack(
        _ rawPackJson: String,
        senderPeerId: String? = nil,
        isTrustedSender: Bool = true
    ) throws -> MirrorPackValidationResult {
        let validation = MirrorPackCodec.validateAndDecodePackJson(
            rawPackJson,
            isTrustedSender: isTrustedSender
        )
        guard validation.valid, let envelope = validation.envelope else {
            return validation
        }
        let canonical = MirrorPackCodec.encodePackJson(envelope)
        let fileName = try safePackFileName(for: envelope.packId)
        try writeProtectedUTF8(canonical, to: packsDirectoryURL.appendingPathComponent(fileName))

        installedEnvelopes[envelope.packId] = envelope
        var nextCustomParts = state.customPartsById
        for part in envelope.parts {
            nextCustomParts[part.partId] = part
        }
        var nextInstalledIds = state.installedPackIds
        nextInstalledIds.insert(envelope.packId)

        var nextGiftSenders = state.giftSenderByPackId
        if let cleanSender = senderPeerId?.trimmingCharacters(in: .whitespacesAndNewlines),
            !cleanSender.isEmpty
        {
            nextGiftSenders[envelope.packId] = cleanSender
            try persistStringDictionary(nextGiftSenders, to: giftReceiptsURL)
        }

        state = MirrorLocalVaultState(
            activeIdentity: state.activeIdentity,
            peerIdentities: state.peerIdentities,
            customPartsById: nextCustomParts,
            installedPackIds: nextInstalledIds,
            giftSenderByPackId: nextGiftSenders
        )
        return validation
    }

    func wearAvatarGiftPack(
        _ rawPackJson: String,
        senderPeerId: String? = nil,
        isTrustedSender: Bool = true
    ) throws -> MirrorPackValidationResult {
        let validation = try installAvatarPack(
            rawPackJson,
            senderPeerId: senderPeerId,
            isTrustedSender: isTrustedSender
        )
        guard validation.valid, let envelope = validation.envelope else {
            return validation
        }
        if let gifted = envelope.giftedIdentity {
            _ = try saveActiveIdentity(gifted)
        } else if envelope.parts.count == 1, let singlePart = envelope.parts.first {
            let current = loadOrDefaultIdentity()
            var nextParts = current.parts
            nextParts[singlePart.slot] = singlePart.partId
            _ = try saveActiveIdentity(
                MirrorIdentityDescriptor(
                    version: current.version,
                    revision: current.revision + 1,
                    mode: current.mode,
                    speciesId: current.speciesId,
                    parts: nextParts,
                    tints: current.tints,
                    fallbacks: current.fallbacks,
                    phaseSeed: current.phaseSeed
                )
            )
        }
        return validation
    }

    func exportFullAvatarGiftPack(
        identity: MirrorIdentityDescriptor,
        title: String,
        authorLabel: String? = nil,
        previewClipId: String = "wave_hi",
        createdAtMs: Int64 = Int64(Date().timeIntervalSince1970 * 1_000)
    ) throws -> ExportedMirrorGiftPack {
        var seenIds = Set<String>()
        var bundledParts: [MirrorPartDefinition] = []
        for partId in identity.parts.values.sorted() where !seenIds.contains(partId) {
            seenIds.insert(partId)
            guard let customPart = state.customPartsById[partId] else { continue }
            if customPart.partId.hasPrefix("vp1:") {
                bundledParts.append(customPart)
            } else {
                let addressedId = MirrorPackCodec.computeContentAddressedPartId(customPart)
                bundledParts.append(
                    MirrorPartDefinition(
                        partId: addressedId,
                        name: customPart.name,
                        slot: customPart.slot,
                        speciesCompatibility: customPart.speciesCompatibility,
                        baseZIndex: customPart.baseZIndex,
                        zOffset: customPart.zOffset,
                        boneId: customPart.boneId,
                        anchorPoint: customPart.anchorPoint,
                        clipMaskIds: customPart.clipMaskIds,
                        tintRoles: customPart.tintRoles,
                        fallbackPartId: customPart.fallbackPartId,
                        paths: customPart.paths
                    )
                )
            }
        }

        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanTitle = String((trimmedTitle.isEmpty ? "Mirror Character Gift" : trimmedTitle).prefix(80))
        let cleanAuthor = authorLabel?
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .prefix(64)
        let authorOrNil = (cleanAuthor?.isEmpty == false) ? String(cleanAuthor!) : nil

        let giftedIdentity = MirrorIdentityDescriptor(
            version: MirrorPolicy.schemaVersion,
            revision: max(identity.revision, 1),
            mode: identity.mode,
            speciesId: identity.speciesId,
            parts: identity.parts,
            tints: identity.tints,
            fallbacks: identity.fallbacks,
            phaseSeed: identity.phaseSeed
        )
        let unsigned = MirrorAvatarPackEnvelope(
            format: MirrorPolicy.packFormatId,
            schemaVersion: MirrorPolicy.schemaVersion,
            packId: "vpack1:pending",
            kind: .fullAvatarGift,
            title: cleanTitle,
            authorLabel: authorOrNil,
            createdAtMs: max(0, createdAtMs),
            parts: bundledParts,
            giftedIdentity: giftedIdentity,
            previewClipId: previewClipId
        )
        let computedPackId = MirrorPackCodec.computeContentAddressedPackId(unsigned)
        let signed = MirrorAvatarPackEnvelope(
            format: unsigned.format,
            schemaVersion: unsigned.schemaVersion,
            packId: computedPackId,
            kind: unsigned.kind,
            title: unsigned.title,
            authorLabel: unsigned.authorLabel,
            createdAtMs: unsigned.createdAtMs,
            parts: unsigned.parts,
            giftedIdentity: unsigned.giftedIdentity,
            previewClipId: unsigned.previewClipId
        )
        let canonicalJson = MirrorPackCodec.encodePackJson(signed)
        let verify = MirrorPackCodec.validateAndDecodePackJson(canonicalJson)
        guard verify.valid, let verifiedEnvelope = verify.envelope else {
            throw VaultError.invalidGiftPack(verify.errorReason ?? "export_verification_failed")
        }

        try ensureProtectedDirectory(giftExportDirectory)
        let shortHash = String(computedPackId.dropFirst("vpack1:".count).prefix(16))
        let outURL = giftExportDirectory.appendingPathComponent(
            "mirror-gift-\(shortHash)\(MirrorPolicy.packFileExtension)"
        )
        try writeProtectedUTF8(canonicalJson, to: outURL)
        return ExportedMirrorGiftPack(
            envelope: verifiedEnvelope,
            canonicalJson: canonicalJson,
            packFileURL: outURL
        )
    }

    func cachePeerIdentity(
        peerId: String,
        rawIdentityJson: String
    ) throws -> MirrorIdentityUpdateDecision {
        let cleanPeer = peerId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanPeer.isEmpty else {
            return MirrorIdentityUpdateDecision(accepted: false, reason: "empty_peer_id")
        }
        let decoded = MirrorPackCodec.decodeIdentityJson(rawIdentityJson)
        guard let incoming = decoded.identity else {
            return MirrorIdentityUpdateDecision(
                accepted: false,
                reason: decoded.errorReason ?? "malformed_json"
            )
        }
        let current = state.peerIdentities[cleanPeer]
        let decision = MirrorPackCodec.shouldAcceptIdentityUpdate(
            current: current,
            incoming: incoming
        )
        guard decision.accepted else { return decision }

        var nextPeers = state.peerIdentities
        nextPeers[cleanPeer] = incoming
        try persistPeerIdentities(nextPeers)
        state = MirrorLocalVaultState(
            activeIdentity: state.activeIdentity,
            peerIdentities: nextPeers,
            customPartsById: state.customPartsById,
            installedPackIds: state.installedPackIds,
            giftSenderByPackId: state.giftSenderByPackId
        )
        return decision
    }

    func reloadFromDisk() {
        installedEnvelopes.removeAll()
        let active = loadActiveIdentityFromDisk()
        let peers = loadPeerIdentitiesFromDisk()
        let rawReceipts = loadStringDictionary(from: giftReceiptsURL)

        var customParts: [String: MirrorPartDefinition] = [:]
        var installedIds = Set<String>()
        let entries =
            (try? FileManager.default.contentsOfDirectory(
                at: packsDirectoryURL,
                includingPropertiesForKeys: nil
            )) ?? []
        if !entries.isEmpty {
            let packFiles =
                entries
                .filter { $0.lastPathComponent.hasSuffix(MirrorPolicy.packFileExtension) }
                .sorted { $0.lastPathComponent < $1.lastPathComponent }
            for fileURL in packFiles {
                guard let raw = try? String(contentsOf: fileURL, encoding: .utf8) else { continue }
                let validation = MirrorPackCodec.validateAndDecodePackJson(raw, isTrustedSender: true)
                let expectedName = validation.envelope.flatMap { try? safePackFileName(for: $0.packId) }
                guard
                    validation.valid,
                    let envelope = validation.envelope,
                    fileURL.lastPathComponent == expectedName
                else {
                    try? FileManager.default.removeItem(at: fileURL)
                    continue
                }
                installedEnvelopes[envelope.packId] = envelope
                installedIds.insert(envelope.packId)
                for part in envelope.parts {
                    customParts[part.partId] = part
                }
            }
        }
        if active != nil {
            pendingPersistTask?.cancel()
            pendingPersistTask = nil
            pendingStarterIdentity = nil
        }
        let validReceipts = rawReceipts.filter { installedIds.contains($0.key) && !$0.value.isEmpty }
        state = MirrorLocalVaultState(
            activeIdentity: active,
            peerIdentities: peers,
            customPartsById: customParts,
            installedPackIds: installedIds,
            giftSenderByPackId: validReceipts
        )
    }

    @discardableResult
    func erase(trigger: MirrorErasureTrigger, peerId: String? = nil) -> MirrorErasureResult {
        let result = MirrorPackCodec.eraseLocalMirrorState(
            state: state,
            trigger: trigger,
            peerId: peerId
        )
        switch trigger {
        case .accountDeletion, .signOut, .deviceReplacement:
            pendingPersistTask?.cancel()
            pendingPersistTask = nil
            pendingStarterIdentity = nil
            installedEnvelopes.removeAll()
            try? FileManager.default.removeItem(at: vaultDirectory)
            try? FileManager.default.removeItem(at: giftExportDirectory)
            state = MirrorLocalVaultState()
        case .peerBlockedOrRemoved:
            let removedPacks = state.installedPackIds.subtracting(result.remainingState.installedPackIds)
            for packId in removedPacks {
                installedEnvelopes.removeValue(forKey: packId)
                if let fileName = try? safePackFileName(for: packId) {
                    try? FileManager.default.removeItem(
                        at: packsDirectoryURL.appendingPathComponent(fileName)
                    )
                }
            }
            var remainingParts: [String: MirrorPartDefinition] = [:]
            for env in installedEnvelopes.values {
                for part in env.parts { remainingParts[part.partId] = part }
            }
            try? persistPeerIdentities(result.remainingState.peerIdentities)
            try? persistStringDictionary(result.remainingState.giftSenderByPackId, to: giftReceiptsURL)
            state = MirrorLocalVaultState(
                activeIdentity: result.remainingState.activeIdentity,
                peerIdentities: result.remainingState.peerIdentities,
                customPartsById: remainingParts,
                installedPackIds: result.remainingState.installedPackIds,
                giftSenderByPackId: result.remainingState.giftSenderByPackId
            )
        }
        return result
    }

    func resetForAccountDeletion() {
        _ = erase(trigger: .accountDeletion)
    }

    func clearForAccountSwitch() {
        _ = erase(trigger: .signOut)
    }

    private func loadActiveIdentityFromDisk() -> MirrorIdentityDescriptor? {
        guard let raw = try? String(contentsOf: activeIdentityURL, encoding: .utf8) else {
            return nil
        }
        let decoded = MirrorPackCodec.decodeIdentityJson(raw)
        if decoded.identity == nil {
            try? FileManager.default.removeItem(at: activeIdentityURL)
        }
        return decoded.identity
    }

    private func loadPeerIdentitiesFromDisk() -> [String: MirrorIdentityDescriptor] {
        let rawMap = loadStringDictionary(from: peerIdentitiesURL)
        var out: [String: MirrorIdentityDescriptor] = [:]
        for (peerId, rawJson) in rawMap where !peerId.isEmpty {
            if let decoded = MirrorPackCodec.decodeIdentityJson(rawJson).identity {
                out[peerId] = decoded
            }
        }
        return out
    }

    private func persistPeerIdentities(_ peers: [String: MirrorIdentityDescriptor]) throws {
        var encodedMap: [String: String] = [:]
        for (peerId, identity) in peers {
            encodedMap[peerId] = MirrorPackCodec.encodeIdentityJson(identity)
        }
        try persistStringDictionary(encodedMap, to: peerIdentitiesURL)
    }

    private func loadStringDictionary(from url: URL) -> [String: String] {
        guard
            let data = try? Data(contentsOf: url),
            let dict = try? JSONDecoder().decode([String: String].self, from: data)
        else { return [:] }
        return dict
    }

    private func persistStringDictionary(_ dict: [String: String], to url: URL) throws {
        if dict.isEmpty {
            try? FileManager.default.removeItem(at: url)
            return
        }
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys]
        let data = try encoder.encode(dict)
        guard let text = String(data: data, encoding: .utf8) else { return }
        try writeProtectedUTF8(text, to: url)
    }

    private func safePackFileName(for packId: String) throws -> String {
        let prefix = "vpack1:"
        guard packId.hasPrefix(prefix) else {
            throw VaultError.invalidGiftPack("invalid_pack_id")
        }
        let hex = String(packId.dropFirst(prefix.count)).lowercased()
        let hasValidChars = hex.unicodeScalars.allSatisfy { s in
            (s.value >= 0x30 && s.value <= 0x39) || (s.value >= 0x61 && s.value <= 0x66)
        }
        let isValidHex = hex.count == 64 && hasValidChars
        guard isValidHex else {
            throw VaultError.invalidGiftPack("invalid_pack_id")
        }
        return hex + MirrorPolicy.packFileExtension
    }

    private func ensureProtectedDirectory(_ dir: URL) throws {
        try FileManager.default.createDirectory(
            at: dir,
            withIntermediateDirectories: true,
            attributes: [
                .posixPermissions: NSNumber(value: Int16(0o700)),
                .protectionKey: FileProtectionType.completeUntilFirstUserAuthentication
            ]
        )
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var mutableDir = dir
        try mutableDir.setResourceValues(values)
    }

    private func writeProtectedUTF8(_ text: String, to targetURL: URL) throws {
        let parent = targetURL.deletingLastPathComponent()
        try ensureProtectedDirectory(vaultDirectory)
        try ensureProtectedDirectory(parent)
        let data = Data(text.utf8)
        try data.write(to: targetURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        try FileManager.default.setAttributes(
            [.posixPermissions: NSNumber(value: Int16(0o600))],
            ofItemAtPath: targetURL.path
        )
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        var mutableFile = targetURL
        try mutableFile.setResourceValues(values)
    }
}
