import Foundation

/// Canonical constants shared with Android `:core` via `qa/protocol/custom-sounds-vectors-v1.json`.
public enum CustomSoundsPolicy: Sendable {
    public static let manifestVersion: Int = 1
    public static let defaultGlobalPolicy: CustomSoundGlobalPolicy = .allowTrustedFriends
    public static let minDurationMs: Int64 = 1
    public static let maxDurationMs: Int64 = 5_000
    public static let maxPayloadBytes: Int64 = 262_144
    public static let targetLoudnessLufs: Double = -16.0
    public static let truePeakCeilingDbtp: Double = -1.0
    public static let maxLinearPeak: Double = 0.89125
    public static let silenceFloorLufs: Double = -60.0
    public static let fadeInMs: Int = 50
    public static let fadeOutMs: Int = 20
    public static let burstCooldownMs: Int64 = 15_000
    public static let manifestMaxAgeMs: Int64 = 90 * 24 * 60 * 60 * 1_000
    public static let futureClockSkewToleranceMs: Int64 = 300_000
    public static let maxFilenameLength: Int = 64
    public static let androidMaxRotationsPer24h: Int = 2
    public static let androidRotationWindowMs: Int64 = 24 * 60 * 60 * 1_000
    public static let androidMaxDynamicChannels: Int = 16
    public static let androidDefaultMessageChannelId: String = "vipi_messages_alerts"
    public static let androidDefaultCallMeChannelId: String = "vipi_call_me_alerts"
    public static let androidDefaultGroupChannelId: String = "vipi_groups_alerts"
    public static let iosMaxCachedSounds: Int = 20
    public static let iosMaxCacheBytes: Int64 = 5 * 1_024 * 1_024
}

public enum CustomSoundGlobalPolicy: String, Codable, Sendable, CaseIterable {
    case allowTrustedFriends = "allow_trusted_friends"
    case askPerFriend = "ask_per_friend"
    case alwaysDefault = "always_default"

    public static func fromWireName(_ raw: String) -> CustomSoundGlobalPolicy? {
        CustomSoundGlobalPolicy(rawValue: raw.lowercased())
    }
}

public enum CustomSoundPeerOverride: String, Codable, Sendable, CaseIterable {
    case inherit
    case allow
    case muteCustomUseDefault = "mute_custom_use_default"
    case silent

    public static func fromWireName(_ raw: String) -> CustomSoundPeerOverride? {
        CustomSoundPeerOverride(rawValue: raw.lowercased())
    }
}

public enum CustomSoundSlot: String, Codable, Sendable, CaseIterable {
    case message
    case callMe = "call_me"
    case group

    public static func fromWireName(_ raw: String) -> CustomSoundSlot? {
        CustomSoundSlot(rawValue: raw.lowercased())
    }
}

public enum CustomSoundPlaybackAction: String, Codable, Sendable, CaseIterable {
    case playCustom = "play_custom"
    case fallbackDefault = "fallback_default"
    case silent
}

public enum CustomSoundGcTrigger: String, Codable, Sendable, CaseIterable {
    case peerDeleted = "peer_deleted"
    case peerBlocked = "peer_blocked"
    case soundReset = "sound_reset"
    case accountErasure = "account_erasure"

    public static func fromWireName(_ raw: String) -> CustomSoundGcTrigger? {
        CustomSoundGcTrigger(rawValue: raw.lowercased())
    }
}

/// E2EE `custom_sound` v1 wire manifest carried strictly inside encrypted Signal/MLS payloads.
public struct CustomSoundManifest: Codable, Equatable, Sendable {
    public let version: Int
    public let slot: CustomSoundSlot
    public let mediaId: String
    public let sha256: String
    public let durationMs: Int64
    public let byteLength: Int64
    public let mimeType: String
    public let updatedAtMs: Int64
    public let removed: Bool

    public init(
        version: Int = CustomSoundsPolicy.manifestVersion,
        slot: CustomSoundSlot,
        mediaId: String,
        sha256: String,
        durationMs: Int64,
        byteLength: Int64,
        mimeType: String,
        updatedAtMs: Int64,
        removed: Bool = false
    ) {
        self.version = version
        self.slot = slot
        self.mediaId = mediaId
        self.sha256 = sha256
        self.durationMs = durationMs
        self.byteLength = byteLength
        self.mimeType = mimeType
        self.updatedAtMs = updatedAtMs
        self.removed = removed
    }
}

public struct CustomSoundManifestDecodeResult: Equatable, Sendable {
    public let manifest: CustomSoundManifest?
    public let errorReason: String?

    public init(manifest: CustomSoundManifest?, errorReason: String?) {
        self.manifest = manifest
        self.errorReason = errorReason
    }
}

public struct CustomSoundManifestUpdateDecision: Equatable, Sendable {
    public let accepted: Bool
    public let reason: String

    public init(accepted: Bool, reason: String) {
        self.accepted = accepted
        self.reason = reason
    }
}

public struct PushPrivacyCheckResult: Equatable, Sendable {
    public let isPrivacySafe: Bool
    public let leakedFields: [String]
    public let reason: String?

    public init(isPrivacySafe: Bool, leakedFields: [String], reason: String?) {
        self.isPrivacySafe = isPrivacySafe
        self.leakedFields = leakedFields
        self.reason = reason
    }
}

public struct SoundContainerValidationResult: Equatable, Sendable {
    public let valid: Bool
    public let canonicalMime: String?
    public let canonicalExtension: String?
    public let rejectedReason: String?

    public init(
        valid: Bool,
        canonicalMime: String?,
        canonicalExtension: String?,
        rejectedReason: String?
    ) {
        self.valid = valid
        self.canonicalMime = canonicalMime
        self.canonicalExtension = canonicalExtension
        self.rejectedReason = rejectedReason
    }
}

public struct CustomSoundEvaluationContext: Equatable, Sendable {
    public let eventSlot: CustomSoundSlot
    public let entityId: String
    public let globalPolicy: CustomSoundGlobalPolicy
    public let peerOverride: CustomSoundPeerOverride
    public let isSignedIn: Bool
    public let isGuest: Bool
    public let isTrustedSender: Bool
    public let isMessageRequest: Bool
    public let isBlocked: Bool
    public let hasUnreviewedIdentityChange: Bool
    public let isChatMuted: Bool
    public let isDowntimeActive: Bool
    public let isEtiquetteQuietWindow: Bool
    public let isOsDndActive: Bool
    public let nowMs: Int64
    public let lastCustomPlayAtMs: Int64?
    public let burstCooldownMs: Int64
    public let manifest: CustomSoundManifest?
    public let verifiedBlobSha256: String?
    public let verifiedBlobBytes: Int64?
    public let isLocalAssetReady: Bool

    public init(
        eventSlot: CustomSoundSlot,
        entityId: String,
        globalPolicy: CustomSoundGlobalPolicy = CustomSoundsPolicy.defaultGlobalPolicy,
        peerOverride: CustomSoundPeerOverride = .inherit,
        isSignedIn: Bool = true,
        isGuest: Bool = false,
        isTrustedSender: Bool = true,
        isMessageRequest: Bool = false,
        isBlocked: Bool = false,
        hasUnreviewedIdentityChange: Bool = false,
        isChatMuted: Bool = false,
        isDowntimeActive: Bool = false,
        isEtiquetteQuietWindow: Bool = false,
        isOsDndActive: Bool = false,
        nowMs: Int64,
        lastCustomPlayAtMs: Int64? = nil,
        burstCooldownMs: Int64 = CustomSoundsPolicy.burstCooldownMs,
        manifest: CustomSoundManifest? = nil,
        verifiedBlobSha256: String? = nil,
        verifiedBlobBytes: Int64? = nil,
        isLocalAssetReady: Bool = false
    ) {
        self.eventSlot = eventSlot
        self.entityId = entityId
        self.globalPolicy = globalPolicy
        self.peerOverride = peerOverride
        self.isSignedIn = isSignedIn
        self.isGuest = isGuest
        self.isTrustedSender = isTrustedSender
        self.isMessageRequest = isMessageRequest
        self.isBlocked = isBlocked
        self.hasUnreviewedIdentityChange = hasUnreviewedIdentityChange
        self.isChatMuted = isChatMuted
        self.isDowntimeActive = isDowntimeActive
        self.isEtiquetteQuietWindow = isEtiquetteQuietWindow
        self.isOsDndActive = isOsDndActive
        self.nowMs = nowMs
        self.lastCustomPlayAtMs = lastCustomPlayAtMs
        self.burstCooldownMs = burstCooldownMs
        self.manifest = manifest
        self.verifiedBlobSha256 = verifiedBlobSha256
        self.verifiedBlobBytes = verifiedBlobBytes
        self.isLocalAssetReady = isLocalAssetReady
    }
}

public struct CustomSoundPlaybackDecision: Equatable, Sendable {
    public let action: CustomSoundPlaybackAction
    public let reason: String
    public let resolvedMediaId: String?
    public let updatedLastCustomPlayAtMs: Int64?

    public init(
        action: CustomSoundPlaybackAction,
        reason: String,
        resolvedMediaId: String?,
        updatedLastCustomPlayAtMs: Int64?
    ) {
        self.action = action
        self.reason = reason
        self.resolvedMediaId = resolvedMediaId
        self.updatedLastCustomPlayAtMs = updatedLastCustomPlayAtMs
    }
}

public struct AndroidSoundChannelRecord: Codable, Equatable, Sendable {
    public let channelId: String
    public let slot: CustomSoundSlot
    public let entityId: String
    public let soundSha256: String
    public let createdAtMs: Int64
    public let lastUsedAtMs: Int64
    public let userModifiedOsSettings: Bool

    public init(
        channelId: String,
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        createdAtMs: Int64,
        lastUsedAtMs: Int64,
        userModifiedOsSettings: Bool = false
    ) {
        self.channelId = channelId
        self.slot = slot
        self.entityId = entityId
        self.soundSha256 = soundSha256
        self.createdAtMs = createdAtMs
        self.lastUsedAtMs = lastUsedAtMs
        self.userModifiedOsSettings = userModifiedOsSettings
    }
}

public struct AndroidChannelRegistryState: Codable, Equatable, Sendable {
    public let activeChannels: [AndroidSoundChannelRecord]
    public let rotationHistory: [String: [Int64]]

    public init(
        activeChannels: [AndroidSoundChannelRecord] = [],
        rotationHistory: [String: [Int64]] = [:]
    ) {
        self.activeChannels = activeChannels
        self.rotationHistory = rotationHistory
    }
}

public struct AndroidChannelResolution: Equatable, Sendable {
    public let resolvedChannelId: String
    public let usedFallbackDefault: Bool
    public let createdChannelId: String?
    public let deletedChannelIds: [String]
    public let rotationsUsedInWindow: Int
    public let remainingRotationBudget: Int
    public let reason: String
    public let updatedState: AndroidChannelRegistryState

    public init(
        resolvedChannelId: String,
        usedFallbackDefault: Bool,
        createdChannelId: String?,
        deletedChannelIds: [String],
        rotationsUsedInWindow: Int,
        remainingRotationBudget: Int,
        reason: String,
        updatedState: AndroidChannelRegistryState
    ) {
        self.resolvedChannelId = resolvedChannelId
        self.usedFallbackDefault = usedFallbackDefault
        self.createdChannelId = createdChannelId
        self.deletedChannelIds = deletedChannelIds
        self.rotationsUsedInWindow = rotationsUsedInWindow
        self.remainingRotationBudget = remainingRotationBudget
        self.reason = reason
        self.updatedState = updatedState
    }
}

public struct AndroidChannelGcResult: Equatable, Sendable {
    public let deletedChannelIds: [String]
    public let updatedState: AndroidChannelRegistryState

    public init(deletedChannelIds: [String], updatedState: AndroidChannelRegistryState) {
        self.deletedChannelIds = deletedChannelIds
        self.updatedState = updatedState
    }
}

enum CustomSoundManifestCodec {
    static func validate(_ manifest: CustomSoundManifest) -> String? {
        if manifest.version != CustomSoundsPolicy.manifestVersion { return "unsupported_version" }
        if manifest.updatedAtMs <= 0 { return "invalid_timestamp" }
        if manifest.removed {
            let clean =
                manifest.mediaId.isEmpty && manifest.sha256.isEmpty
                && manifest.durationMs == 0 && manifest.byteLength == 0
            return clean ? nil : "invalid_tombstone"
        }
        if !CustomSoundsCore.isValidMediaId(manifest.mediaId) { return "invalid_media_id" }
        if !CustomSoundsCore.isValidLowercaseSha256(manifest.sha256) { return "invalid_sha256" }
        if manifest.durationMs < CustomSoundsPolicy.minDurationMs { return "invalid_duration" }
        if manifest.durationMs > CustomSoundsPolicy.maxDurationMs { return "duration_too_long" }
        if manifest.byteLength <= 0 { return "invalid_byte_length" }
        if manifest.byteLength > CustomSoundsPolicy.maxPayloadBytes { return "payload_too_large" }
        return CustomSoundsCore.normalizeCanonicalAudioMime(manifest.mimeType) == nil
            ? "unsupported_mime" : nil
    }

    static func encode(_ manifest: CustomSoundManifest) -> String? {
        guard validate(manifest) == nil else { return nil }
        let mime: String
        if manifest.removed {
            mime = ""
        } else {
            guard let resolved = CustomSoundsCore.normalizeCanonicalAudioMime(manifest.mimeType) else {
                return nil
            }
            mime = resolved
        }
        return "{\"byteLength\":\(manifest.byteLength),\"durationMs\":\(manifest.durationMs),"
            + "\"mediaId\":\"\(manifest.mediaId)\",\"mimeType\":\"\(mime)\","
            + "\"removed\":\(manifest.removed ? "true" : "false"),\"sha256\":\"\(manifest.sha256)\","
            + "\"slot\":\"\(manifest.slot.rawValue)\",\"updatedAtMs\":\(manifest.updatedAtMs),"
            + "\"version\":\(manifest.version)}"
    }

    static func decode(_ rawJson: String) -> CustomSoundManifestDecodeResult {
        guard let data = rawJson.data(using: .utf8),
            let dict = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        else { return CustomSoundManifestDecodeResult(manifest: nil, errorReason: "malformed_json") }
        guard let version = jsonInt64(dict["version"]) else {
            return CustomSoundManifestDecodeResult(manifest: nil, errorReason: "missing_field")
        }
        if version != Int64(CustomSoundsPolicy.manifestVersion) {
            return CustomSoundManifestDecodeResult(manifest: nil, errorReason: "unsupported_version")
        }
        guard let slotRaw = dict["slot"] as? String, let updatedAtMs = jsonInt64(dict["updatedAtMs"]) else {
            return CustomSoundManifestDecodeResult(manifest: nil, errorReason: "missing_field")
        }
        guard let slot = CustomSoundSlot.fromWireName(slotRaw) else {
            return CustomSoundManifestDecodeResult(manifest: nil, errorReason: "invalid_slot")
        }
        let removed = jsonBool(dict["removed"]) ?? false
        func strField(_ k: String) -> String? {
            (dict[k] as? String) ?? (removed && dict[k] == nil ? "" : nil)
        }
        func intField(_ k: String) -> Int64? {
            jsonInt64(dict[k]) ?? (removed && dict[k] == nil ? 0 : nil)
        }
        guard let mediaId = strField("mediaId"), let sha256 = strField("sha256"),
            let dur = intField("durationMs"), let bytes = intField("byteLength"),
            let rawMime = strField("mimeType")
        else { return CustomSoundManifestDecodeResult(manifest: nil, errorReason: "missing_field") }
        let mime = removed ? "" : (CustomSoundsCore.normalizeCanonicalAudioMime(rawMime) ?? rawMime)
        let candidate = CustomSoundManifest(
            version: Int(version),
            slot: slot,
            mediaId: mediaId,
            sha256: sha256,
            durationMs: dur,
            byteLength: bytes,
            mimeType: mime,
            updatedAtMs: updatedAtMs,
            removed: removed
        )
        if let err = validate(candidate) {
            return CustomSoundManifestDecodeResult(manifest: nil, errorReason: err)
        }
        return CustomSoundManifestDecodeResult(manifest: candidate, errorReason: nil)
    }

    static func shouldAcceptUpdate(
        current: CustomSoundManifest?,
        incoming: CustomSoundManifest,
        nowMs: Int64
    ) -> CustomSoundManifestUpdateDecision {
        if let err = validate(incoming) {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: err)
        }
        if incoming.updatedAtMs > nowMs + CustomSoundsPolicy.futureClockSkewToleranceMs {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: "future_timestamp")
        }
        if !incoming.removed && nowMs > incoming.updatedAtMs
            && (nowMs - incoming.updatedAtMs) > CustomSoundsPolicy.manifestMaxAgeMs
        {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: "manifest_expired")
        }
        if let current, incoming.slot != current.slot {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: "slot_mismatch")
        }
        if let current, incoming.updatedAtMs <= current.updatedAtMs {
            return CustomSoundManifestUpdateDecision(accepted: false, reason: "stale_manifest_revision")
        }
        return CustomSoundManifestUpdateDecision(
            accepted: true,
            reason: incoming.removed ? "accepted_tombstone" : "accepted"
        )
    }

    private static func jsonBool(_ raw: Any?) -> Bool? {
        guard let num = raw as? NSNumber, type(of: num) == type(of: NSNumber(value: true)) else {
            return nil
        }
        return num.boolValue
    }

    private static func jsonInt64(_ raw: Any?) -> Int64? {
        guard let num = raw as? NSNumber, type(of: num) != type(of: NSNumber(value: true)) else {
            return nil
        }
        let d = num.doubleValue
        guard d.isFinite, d.rounded(.towardZero) == d, d >= Double(Int64.min), d < Double(Int64.max) else {
            return nil
        }
        return num.int64Value
    }
}
