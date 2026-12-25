import CryptoKit
import Foundation

/// Pure Swift 6 policy engine, Hard Safety Silencer Matrix, container/manifest validator, and
/// Android `NotificationChannel` rolling-24h rotation budget mirror for Phase 3 Custom Sounds.
public enum CustomSoundsCore: Sendable {
    private static let windowsReservedNames: Set<String> = [
        "CON", "PRN", "AUX", "NUL",
        "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
        "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    ]

    private static let executableExtensions: Set<String> = [
        "exe", "dll", "bat", "cmd", "com", "msi", "ps1", "sh", "bash", "zsh",
        "apk", "dex", "so", "dylib", "app", "dmg", "pkg", "deb", "rpm", "jar",
        "class", "js", "mjs", "cjs", "vbs", "wsf", "hta", "scr", "pif", "cpl", "lnk"
    ]

    private static let illegalFilenameScalars: Set<Unicode.Scalar> = [
        "<", ">", ":", "\"", "|", "?", "*"
    ]

    private static let allowedOuterPushKeys: Set<String> = [
        "aps", "mutable-content", "content-available", "envelope",
        "envelope_id", "ciphertext", "wake_token", "wake_bucket", "version"
    ]

    private static let hexDigits: [UInt8] = Array("0123456789abcdef".utf8)

    private static func rejectContainer(_ reason: String) -> SoundContainerValidationResult {
        SoundContainerValidationResult(
            valid: false,
            canonicalMime: nil,
            canonicalExtension: nil,
            rejectedReason: reason
        )
    }

    public static func sha256Hex(_ utf8Text: String) -> String {
        let digest = SHA256.hash(data: Data(utf8Text.utf8))
        var bytes: [UInt8] = []
        bytes.reserveCapacity(64)
        for b in digest {
            bytes.append(hexDigits[Int(b >> 4)])
            bytes.append(hexDigits[Int(b & 0x0F)])
        }
        return String(decoding: bytes, as: UTF8.self)
    }

    public static func isValidLowercaseSha256(_ raw: String) -> Bool {
        raw.utf8.count == 64
            && raw.utf8.allSatisfy { ($0 >= 0x30 && $0 <= 0x39) || ($0 >= 0x61 && $0 <= 0x66) }
    }

    public static func isValidMediaId(_ raw: String) -> Bool {
        let c = raw.utf8.count
        return c >= 8 && c <= 64
            && raw.unicodeScalars.allSatisfy { isAsciiAlphanumeric($0) || $0 == "_" || $0 == "-" }
    }

    public static func normalizeCanonicalAudioMime(_ raw: String?) -> String? {
        switch raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() {
        case "audio/x-caf", "audio/caf": "audio/x-caf"
        case "audio/ogg", "audio/opus": "audio/ogg"
        case "audio/mp4", "audio/x-m4a", "audio/aac": "audio/mp4"
        default: nil
        }
    }

    public static func defaultAndroidChannelId(_ slot: CustomSoundSlot) -> String {
        switch slot {
        case .message: CustomSoundsPolicy.androidDefaultMessageChannelId
        case .callMe: CustomSoundsPolicy.androidDefaultCallMeChannelId
        case .group: CustomSoundsPolicy.androidDefaultGroupChannelId
        }
    }

    public static func deterministicAndroidChannelId(
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String
    ) -> String? {
        let trimmed = entityId.trimmingCharacters(in: .whitespacesAndNewlines)
        let sha = soundSha256.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !trimmed.isEmpty, isValidLowercaseSha256(sha) else { return nil }
        let prefix = slot == .message ? "vipi_peer" : (slot == .callMe ? "vipi_callme" : "vipi_group")
        return "\(prefix)_\(sha256Hex(trimmed).prefix(8))_\(sha.prefix(8))"
    }

    public static func localCacheFilename(
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        platformExtension: String
    ) -> String? {
        let trimmed = entityId.trimmingCharacters(in: .whitespacesAndNewlines)
        let sha = soundSha256.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let ext = platformExtension.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !trimmed.isEmpty, isValidLowercaseSha256(sha),
            ext == "caf" || ext == "opus" || ext == "m4a"
        else { return nil }
        return "vipi_\(slot.rawValue)_\(sha256Hex(trimmed).prefix(8))_\(sha.prefix(12)).\(ext)"
    }

    public static func validateManifest(_ manifest: CustomSoundManifest) -> String? {
        CustomSoundManifestCodec.validate(manifest)
    }

    public static func encodeManifestJson(_ manifest: CustomSoundManifest) -> String? {
        CustomSoundManifestCodec.encode(manifest)
    }

    public static func decodeManifestJson(_ rawJson: String) -> CustomSoundManifestDecodeResult {
        CustomSoundManifestCodec.decode(rawJson)
    }

    public static func shouldAcceptManifestUpdate(
        current: CustomSoundManifest?,
        incoming: CustomSoundManifest,
        nowMs: Int64
    ) -> CustomSoundManifestUpdateDecision {
        CustomSoundManifestCodec.shouldAcceptUpdate(
            current: current,
            incoming: incoming,
            nowMs: nowMs
        )
    }

    public static func validateOuterPushPayload(
        outerKeys: [String],
        apsSoundField: String?
    ) -> PushPrivacyCheckResult {
        var leakedSet: Set<String> = []
        for key in outerKeys {
            let trimmed = key.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty || !allowedOuterPushKeys.contains(trimmed.lowercased()) {
                leakedSet.insert(trimmed)
            }
        }
        if !leakedSet.isEmpty {
            return PushPrivacyCheckResult(
                isPrivacySafe: false,
                leakedFields: leakedSet.sorted(),
                reason: "outer_push_metadata_leak"
            )
        }
        if let snd = apsSoundField?.trimmingCharacters(in: .whitespacesAndNewlines),
            !snd.isEmpty && snd.lowercased() != "default"
        {
            return PushPrivacyCheckResult(
                isPrivacySafe: false,
                leakedFields: ["aps.sound"],
                reason: "aps_sound_plaintext_leak"
            )
        }
        return PushPrivacyCheckResult(isPrivacySafe: true, leakedFields: [], reason: nil)
    }

    public static func validateSoundContainer(
        filename: String,
        declaredMime: String?,
        headerBytes: Data,
        byteLength: Int64,
        durationMs: Int64
    ) -> SoundContainerValidationResult {
        if let filenameErr = validateStrictFilename(filename) { return rejectContainer(filenameErr) }
        let ext = String(filename.split(separator: ".").last ?? "").lowercased()
        if executableExtensions.contains(ext) { return rejectContainer("executable_payload") }
        if durationMs < CustomSoundsPolicy.minDurationMs { return rejectContainer("invalid_duration") }
        if durationMs > CustomSoundsPolicy.maxDurationMs { return rejectContainer("duration_too_long") }
        if byteLength <= 0 { return rejectContainer("invalid_byte_length") }
        if byteLength > CustomSoundsPolicy.maxPayloadBytes { return rejectContainer("payload_too_large") }
        let bytes = Array(headerBytes)
        if isExecutableOrActiveHeader(bytes) { return rejectContainer("executable_payload") }
        return inspectAudioContainerByExtension(ext: ext, declaredMime: declaredMime, header: bytes)
    }

    public static func evaluatePlayback(_ ctx: CustomSoundEvaluationContext) -> CustomSoundPlaybackDecision {
        func silent(_ r: String) -> CustomSoundPlaybackDecision {
            CustomSoundPlaybackDecision(
                action: .silent,
                reason: r,
                resolvedMediaId: nil,
                updatedLastCustomPlayAtMs: ctx.lastCustomPlayAtMs
            )
        }
        func fallback(_ r: String) -> CustomSoundPlaybackDecision {
            CustomSoundPlaybackDecision(
                action: .fallbackDefault,
                reason: r,
                resolvedMediaId: nil,
                updatedLastCustomPlayAtMs: ctx.lastCustomPlayAtMs
            )
        }
        if let reason = checkHardSilenceGates(ctx) { return silent(reason) }
        if let reason = checkHardFallbackGates(ctx) { return fallback(reason) }
        guard let manifest = ctx.manifest else { return fallback("no_custom_sound") }
        if let reason = checkManifestAndAssetGates(ctx: ctx, manifest: manifest) { return fallback(reason) }
        if let last = ctx.lastCustomPlayAtMs, ctx.burstCooldownMs > 0 {
            let delta = ctx.nowMs - last
            if delta >= -ctx.burstCooldownMs && delta < ctx.burstCooldownMs {
                return silent("burst_rate_limited")
            }
        }
        return CustomSoundPlaybackDecision(
            action: .playCustom,
            reason: "allowed",
            resolvedMediaId: manifest.mediaId,
            updatedLastCustomPlayAtMs: ctx.nowMs
        )
    }

    public static func resolveAndroidNotificationChannel(
        state: AndroidChannelRegistryState,
        slot: CustomSoundSlot,
        entityId: String,
        soundSha256: String,
        nowMs: Int64
    ) -> AndroidChannelResolution {
        let defaultId = defaultAndroidChannelId(slot)
        let trimmed = entityId.trimmingCharacters(in: .whitespacesAndNewlines)
        let sha = soundSha256.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard let candidateId = deterministicAndroidChannelId(slot: slot, entityId: trimmed, soundSha256: sha) else {
            return fallbackChannel(defaultId: defaultId, used: 0, reason: "invalid_channel_input", state: state)
        }
        let historyKey = "\(slot.rawValue):\(trimmed)"
        let recent = (state.rotationHistory[historyKey] ?? []).filter { ts in
            let d = nowMs - ts
            return d >= 0 && d < CustomSoundsPolicy.androidRotationWindowMs
        }
        var prunedHistory = state.rotationHistory
        prunedHistory[historyKey] = recent
        let prunedState = AndroidChannelRegistryState(
            activeChannels: state.activeChannels,
            rotationHistory: prunedHistory
        )
        let existing = state.activeChannels.first { $0.slot == slot && $0.entityId == trimmed }

        if let existing, existing.channelId == candidateId || existing.userModifiedOsSettings {
            let refreshed = state.activeChannels.map { rec -> AndroidSoundChannelRecord in
                guard rec.channelId == existing.channelId else { return rec }
                return AndroidSoundChannelRecord(
                    channelId: rec.channelId,
                    slot: rec.slot,
                    entityId: rec.entityId,
                    soundSha256: rec.soundSha256,
                    createdAtMs: rec.createdAtMs,
                    lastUsedAtMs: max(rec.lastUsedAtMs, nowMs),
                    userModifiedOsSettings: rec.userModifiedOsSettings
                )
            }
            let reason =
                existing.channelId == candidateId ? "reused_existing_channel" : "user_os_override_preserved"
            let rem = max(0, CustomSoundsPolicy.androidMaxRotationsPer24h - recent.count)
            return AndroidChannelResolution(
                resolvedChannelId: existing.channelId,
                usedFallbackDefault: false,
                createdChannelId: nil,
                deletedChannelIds: [],
                rotationsUsedInWindow: recent.count,
                remainingRotationBudget: rem,
                reason: reason,
                updatedState: AndroidChannelRegistryState(
                    activeChannels: refreshed,
                    rotationHistory: prunedHistory
                )
            )
        }
        if recent.count >= CustomSoundsPolicy.androidMaxRotationsPer24h {
            return fallbackChannel(
                defaultId: defaultId,
                used: recent.count,
                reason: "rotation_budget_exhausted",
                state: prunedState
            )
        }
        return allocateOrRotateChannel(
            prunedState: prunedState,
            historyKey: historyKey,
            recent: recent,
            existing: existing,
            candidateId: candidateId,
            slot: slot,
            trimmedEntity: trimmed,
            normalizedSha: sha,
            nowMs: nowMs
        )
    }

    public static func collectGarbageChannels(
        state: AndroidChannelRegistryState,
        trigger: CustomSoundGcTrigger,
        entityId: String? = nil,
        slot: CustomSoundSlot? = nil
    ) -> AndroidChannelGcResult {
        if trigger == .accountErasure {
            return AndroidChannelGcResult(
                deletedChannelIds: state.activeChannels.map(\.channelId).sorted(),
                updatedState: AndroidChannelRegistryState()
            )
        }
        let target = entityId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        guard !target.isEmpty else {
            return AndroidChannelGcResult(deletedChannelIds: [], updatedState: state)
        }
        let remove: (AndroidSoundChannelRecord) -> Bool = { rec in
            rec.entityId == target && (trigger != .soundReset || slot == nil || rec.slot == slot)
        }
        let deleted = state.activeChannels.filter(remove).map(\.channelId).sorted()
        let kept = state.activeChannels.filter { !remove($0) }
        return AndroidChannelGcResult(
            deletedChannelIds: deleted,
            updatedState: AndroidChannelRegistryState(
                activeChannels: kept,
                rotationHistory: state.rotationHistory
            )
        )
    }

    private static func fallbackChannel(
        defaultId: String,
        used: Int,
        reason: String,
        state: AndroidChannelRegistryState
    ) -> AndroidChannelResolution {
        let rem = max(0, CustomSoundsPolicy.androidMaxRotationsPer24h - used)
        return AndroidChannelResolution(
            resolvedChannelId: defaultId,
            usedFallbackDefault: true,
            createdChannelId: nil,
            deletedChannelIds: [],
            rotationsUsedInWindow: used,
            remainingRotationBudget: rem,
            reason: reason,
            updatedState: state
        )
    }

    private static func allocateOrRotateChannel(
        prunedState: AndroidChannelRegistryState,
        historyKey: String,
        recent: [Int64],
        existing: AndroidSoundChannelRecord?,
        candidateId: String,
        slot: CustomSoundSlot,
        trimmedEntity: String,
        normalizedSha: String,
        nowMs: Int64
    ) -> AndroidChannelResolution {
        var deleted: [String] = []
        var working = prunedState.activeChannels
        if let existing {
            deleted.append(existing.channelId)
            working.removeAll { $0.channelId == existing.channelId }
        } else if working.count >= CustomSoundsPolicy.androidMaxDynamicChannels {
            let victim = working.filter { !$0.userModifiedOsSettings }.min { a, b in
                a.lastUsedAtMs != b.lastUsedAtMs ? a.lastUsedAtMs < b.lastUsedAtMs : a.channelId < b.channelId
            }
            guard let victim else {
                return fallbackChannel(
                    defaultId: defaultAndroidChannelId(slot),
                    used: recent.count,
                    reason: "channel_cap_exhausted",
                    state: prunedState
                )
            }
            deleted.append(victim.channelId)
            working.removeAll { $0.channelId == victim.channelId }
        }
        let created = AndroidSoundChannelRecord(
            channelId: candidateId,
            slot: slot,
            entityId: trimmedEntity,
            soundSha256: normalizedSha,
            createdAtMs: nowMs,
            lastUsedAtMs: nowMs,
            userModifiedOsSettings: false
        )
        let updatedRecent = recent + [nowMs]
        var nextHistory = prunedState.rotationHistory
        nextHistory[historyKey] = updatedRecent
        let rem = max(0, CustomSoundsPolicy.androidMaxRotationsPer24h - updatedRecent.count)
        let nextState = AndroidChannelRegistryState(
            activeChannels: working + [created],
            rotationHistory: nextHistory
        )
        return AndroidChannelResolution(
            resolvedChannelId: candidateId,
            usedFallbackDefault: false,
            createdChannelId: candidateId,
            deletedChannelIds: deleted.sorted(),
            rotationsUsedInWindow: updatedRecent.count,
            remainingRotationBudget: rem,
            reason: existing != nil ? "rotated_channel" : "created_channel",
            updatedState: nextState
        )
    }

    private static func checkHardSilenceGates(_ ctx: CustomSoundEvaluationContext) -> String? {
        if !ctx.isSignedIn { return "signed_out" }
        if ctx.isBlocked { return "blocked_peer" }
        if ctx.isChatMuted || ctx.peerOverride == .silent { return "chat_muted" }
        if ctx.isDowntimeActive { return "recipient_downtime" }
        if ctx.isEtiquetteQuietWindow { return "etiquette_quiet_window" }
        return ctx.isOsDndActive ? "os_dnd_active" : nil
    }

    private static func checkHardFallbackGates(_ ctx: CustomSoundEvaluationContext) -> String? {
        if ctx.isGuest { return "guest_mode" }
        if ctx.isMessageRequest { return "message_request" }
        if !ctx.isTrustedSender { return "untrusted_sender" }
        if ctx.hasUnreviewedIdentityChange { return "identity_key_changed" }
        if ctx.peerOverride == .muteCustomUseDefault { return "peer_muted_custom" }
        if ctx.peerOverride == .inherit && ctx.globalPolicy == .alwaysDefault { return "global_policy_default" }
        if ctx.peerOverride == .inherit && ctx.globalPolicy == .askPerFriend { return "ask_per_friend_unapproved" }
        return nil
    }

    private static func checkManifestAndAssetGates(
        ctx: CustomSoundEvaluationContext,
        manifest: CustomSoundManifest
    ) -> String? {
        if manifest.removed { return "no_custom_sound" }
        if manifest.slot != ctx.eventSlot { return "slot_mismatch" }
        if let err = validateManifest(manifest) { return err }
        if ctx.nowMs > manifest.updatedAtMs
            && (ctx.nowMs - manifest.updatedAtMs) > CustomSoundsPolicy.manifestMaxAgeMs
        {
            return "manifest_expired"
        }
        if let vb = ctx.verifiedBlobBytes, vb > CustomSoundsPolicy.maxPayloadBytes { return "payload_too_large" }
        if let vb = ctx.verifiedBlobBytes, vb != manifest.byteLength { return "size_mismatch" }
        let sha = ctx.verifiedBlobSha256?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if sha != manifest.sha256 { return "hash_mismatch" }
        return ctx.isLocalAssetReady ? nil : "asset_not_ready"
    }

    private static func isForbiddenFilenameScalar(_ scalar: Unicode.Scalar) -> Bool {
        if illegalFilenameScalars.contains(scalar) { return true }
        let v = scalar.value
        if v <= 0x1F || (v >= 0x7F && v <= 0x9F) || v == 0x200E || v == 0x200F || v == 0xFEFF { return true }
        return (v >= 0x202A && v <= 0x202E) || (v >= 0x2066 && v <= 0x2069)
    }

    private static func isAsciiAlphanumeric(_ scalar: Unicode.Scalar) -> Bool {
        let v = scalar.value
        return (v >= 0x30 && v <= 0x39) || (v >= 0x41 && v <= 0x5A) || (v >= 0x61 && v <= 0x7A)
    }

    private static func isLeadingOrTrailingDotOrSpace(_ scalar: Unicode.Scalar) -> Bool {
        scalar == "." || CharacterSet.whitespacesAndNewlines.contains(scalar)
    }

    private static func validateStrictFilename(_ raw: String) -> String? {
        if raw.isEmpty || raw.count > CustomSoundsPolicy.maxFilenameLength { return "unsafe_filename" }
        if raw.contains("/") || raw.contains("\\") || raw.contains("..") { return "path_traversal" }
        if raw.unicodeScalars.contains(where: isForbiddenFilenameScalar) { return "unsafe_filename" }
        guard let first = raw.unicodeScalars.first, let last = raw.unicodeScalars.last,
            !isLeadingOrTrailingDotOrSpace(first), !isLeadingOrTrailingDotOrSpace(last),
            let dot = raw.lastIndex(of: "."), dot > raw.startIndex
        else { return "unsafe_filename" }
        let afterDot = raw.index(after: dot)
        guard afterDot < raw.endIndex else { return "unsafe_filename" }
        let stem = String(raw[..<dot])
        let ext = String(raw[afterDot...])
        if windowsReservedNames.contains(stem.uppercased()) { return "unsafe_filename" }
        return (ext.count <= 8 && ext.unicodeScalars.allSatisfy(isAsciiAlphanumeric)) ? nil : "unsafe_filename"
    }

    private static func inspectAudioContainerByExtension(
        ext: String,
        declaredMime: String?,
        header: [UInt8]
    ) -> SoundContainerValidationResult {
        let trimmed = declaredMime?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let mime = (trimmed?.isEmpty == false) ? trimmed : nil
        switch ext {
        case "caf":
            if let mime, mime != "audio/x-caf" && mime != "audio/caf" { return rejectContainer("mime_mismatch") }
            let ok = header.count >= 8 && matchesAt(header, 0, "caff") && header[4] == 0 && header[5] == 1
            return ok
                ? SoundContainerValidationResult(
                    valid: true, canonicalMime: "audio/x-caf", canonicalExtension: "caf", rejectedReason: nil)
                : rejectContainer("magic_mismatch")
        case "opus", "ogg":
            if let mime, mime != "audio/ogg" && mime != "audio/opus" { return rejectContainer("mime_mismatch") }
            guard header.count >= 36 && matchesAt(header, 0, "OggS") else { return rejectContainer("magic_mismatch") }
            guard matchesAt(header, 28, "OpusHead") else { return rejectContainer("unsupported_codec") }
            return SoundContainerValidationResult(
                valid: true, canonicalMime: "audio/ogg", canonicalExtension: "opus", rejectedReason: nil)
        case "m4a":
            if let mime, mime != "audio/mp4" && mime != "audio/x-m4a" && mime != "audio/aac" {
                return rejectContainer("mime_mismatch")
            }
            let ok =
                header.count >= 12 && matchesAt(header, 4, "ftyp")
                && (matchesAt(header, 8, "M4A ") || matchesAt(header, 8, "mp4a"))
            return ok
                ? SoundContainerValidationResult(
                    valid: true, canonicalMime: "audio/mp4", canonicalExtension: "m4a", rejectedReason: nil)
                : rejectContainer("magic_mismatch")
        default:
            return rejectContainer("unsupported_container")
        }
    }

    private static func isExecutableOrActiveHeader(_ bytes: [UInt8]) -> Bool {
        let binExec =
            startsWith(bytes, [0x4D, 0x5A]) || startsWith(bytes, [0x7F, 0x45, 0x4C, 0x46])
            || isMachO(bytes) || startsWith(bytes, [0x23, 0x21])
            || startsWith(bytes, [0x64, 0x65, 0x78, 0x0A]) || startsWith(bytes, [0x00, 0x61, 0x73, 0x6D])
        if binExec { return true }
        let ascii = String(decoding: bytes.prefix(256), as: UTF8.self)
            .trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        return ascii.hasPrefix("<!doctype html") || ascii.hasPrefix("<html") || ascii.hasPrefix("<script")
            || ascii.hasPrefix("<svg")
            || (ascii.hasPrefix("<?xml") && (ascii.contains("<svg") || ascii.contains("<html")))
    }

    private static func isMachO(_ bytes: [UInt8]) -> Bool {
        startsWith(bytes, [0xFE, 0xED, 0xFA, 0xCE]) || startsWith(bytes, [0xFE, 0xED, 0xFA, 0xCF])
            || startsWith(bytes, [0xCE, 0xFA, 0xED, 0xFE]) || startsWith(bytes, [0xCF, 0xFA, 0xED, 0xFE])
            || startsWith(bytes, [0xCA, 0xFE, 0xBA, 0xBE])
    }

    private static func startsWith(_ bytes: [UInt8], _ expected: [UInt8]) -> Bool {
        bytes.count >= expected.count && expected.indices.allSatisfy { bytes[$0] == expected[$0] }
    }

    private static func matchesAt(_ bytes: [UInt8], _ offset: Int, _ ascii: String) -> Bool {
        let exp = Array(ascii.utf8)
        return bytes.count >= offset + exp.count && exp.indices.allSatisfy { bytes[offset + $0] == exp[$0] }
    }
}
