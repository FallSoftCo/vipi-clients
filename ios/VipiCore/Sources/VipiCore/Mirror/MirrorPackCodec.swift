import CryptoKit
import Foundation
import zlib

/// Compact wire codecs (`MirrorIdentityDescriptor` `~250 B`, `MirrorRigDelta` `~12–40 B`),
/// SHA-256 content-addressed `.vipiavatarpack` validation (`vipi-avatar-pack-v1`), and local-only
/// `AccountDeletion` hygiene.
public enum MirrorPackCodec: Sendable {
    private static let hexChars: [Character] = Array("0123456789abcdef")

    public static func sha256Hex(_ utf8Text: String) -> String {
        let digest = SHA256.hash(data: Data(utf8Text.utf8))
        var out = ""
        out.reserveCapacity(64)
        for b in digest {
            out.append(hexChars[Int(b >> 4)])
            out.append(hexChars[Int(b & 0x0F)])
        }
        return out
    }

    public static func gzipBytes(_ utf8Text: String) -> Data {
        let input = Array(utf8Text.utf8)
        var stream = z_stream()
        let initStatus = deflateInit2_(
            &stream,
            Z_DEFAULT_COMPRESSION,
            Z_DEFLATED,
            MAX_WBITS + 16,
            8,
            Z_DEFAULT_STRATEGY,
            ZLIB_VERSION,
            Int32(MemoryLayout<z_stream>.size)
        )
        guard initStatus == Z_OK else { return Data() }
        defer { deflateEnd(&stream) }

        var output = Data()
        let chunkSize = 16_384
        var buffer = [UInt8](repeating: 0, count: chunkSize)
        input.withUnsafeBufferPointer { inPtr in
            stream.next_in = UnsafeMutablePointer(mutating: inPtr.baseAddress)
            stream.avail_in = uInt(inPtr.count)
            repeat {
                buffer.withUnsafeMutableBufferPointer { outPtr in
                    stream.next_out = outPtr.baseAddress
                    stream.avail_out = uInt(chunkSize)
                    _ = deflate(&stream, Z_FINISH)
                    let produced = chunkSize - Int(stream.avail_out)
                    if produced > 0, let base = outPtr.baseAddress {
                        output.append(base, count: produced)
                    }
                }
            } while stream.avail_out == 0
        }
        return output
    }

    public static func computeContentAddressedPartId(_ part: MirrorPartDefinition) -> String {
        "vp1:" + sha256Hex(partToJsonObj(part, includePartId: false).canonicalJSONString)
    }

    public static func computeContentAddressedPackId(
        _ envelope: MirrorAvatarPackEnvelope
    ) -> String {
        "vpack1:" + sha256Hex(packToJsonObj(envelope, includePackId: false).canonicalJSONString)
    }

    public static func encodeIdentityJson(_ identity: MirrorIdentityDescriptor) -> String {
        identityToJsonObj(identity).canonicalJSONString
    }

    public static func decodeIdentityJson(_ rawJson: String) -> MirrorIdentityDecodeResult {
        if rawJson.utf8.count > MirrorPolicy.maxIdentityWireBytes {
            return MirrorIdentityDecodeResult(
                identity: nil,
                errorReason: "identity_exceeds_max_bytes"
            )
        }
        if let issue = MirrorPathSandbox.containsForbiddenPayload(rawJson) {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: issue)
        }
        guard let parsed = parseCollabJson(rawJson), let root = parsed.objectValue else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "malformed_json")
        }
        return decodeIdentityFromMap(root)
    }

    public static func shouldAcceptIdentityUpdate(
        current: MirrorIdentityDescriptor?,
        incoming: MirrorIdentityDescriptor
    ) -> MirrorIdentityUpdateDecision {
        if incoming.version != MirrorPolicy.schemaVersion {
            return MirrorIdentityUpdateDecision(accepted: false, reason: "unsupported_version")
        }
        if incoming.revision <= 0 {
            return MirrorIdentityUpdateDecision(
                accepted: false,
                reason: "invalid_non_positive_revision"
            )
        }
        guard let current else {
            return MirrorIdentityUpdateDecision(accepted: true, reason: "accepted_initial_identity")
        }
        if incoming.revision < current.revision {
            return MirrorIdentityUpdateDecision(accepted: false, reason: "stale_revision")
        }
        if incoming.revision == current.revision {
            return MirrorIdentityUpdateDecision(accepted: false, reason: "duplicate_revision")
        }
        return MirrorIdentityUpdateDecision(accepted: true, reason: "accepted_newer_revision")
    }

    public static func encodeRigDeltaJson(_ delta: MirrorRigDelta) -> String {
        var map: [String: CollabJsonValue] = ["c": .string(delta.clipId)]
        if let l = delta.layer { map["l"] = .int(Int64(l)) }
        if let w = delta.weight { map["w"] = .double(w) }
        if let s = delta.seed { map["s"] = .int(s) }
        return CollabJsonValue.object(map).canonicalJSONString
    }

    public static func decodeRigDeltaJson(_ rawJson: String) -> MirrorRigDeltaDecodeResult {
        if rawJson.utf8.count > 256 {
            return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "rig_delta_too_large")
        }
        if let issue = MirrorPathSandbox.containsForbiddenPayload(rawJson) {
            return MirrorRigDeltaDecodeResult(delta: nil, errorReason: issue)
        }
        guard let parsed = parseCollabJson(rawJson), let root = parsed.objectValue else {
            return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "malformed_json")
        }
        guard let clipId = root["c"]?.stringValue else {
            return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "missing_clip_id")
        }
        if !MirrorPolicy.isValidIdentifier(clipId, minLen: 2, maxLen: 48) {
            return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "invalid_clip_id")
        }
        return decodeRigDeltaFields(clipId: clipId, root: root)
    }

    private static func decodeRigDeltaFields(
        clipId: String,
        root: [String: CollabJsonValue]
    ) -> MirrorRigDeltaDecodeResult {
        var layer: Int?
        if let rawL = root["l"], rawL != .null {
            guard let v = rawL.intValue else {
                return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "invalid_layer")
            }
            if !(0...8).contains(v) {
                return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "layer_out_of_bounds")
            }
            layer = Int(v)
        }
        var weight: Double?
        if let rawW = root["w"], rawW != .null {
            guard let w = rawW.doubleValue else {
                return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "invalid_weight")
            }
            if !w.isFinite || !(0.0...1.0).contains(w) {
                return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "weight_out_of_bounds")
            }
            weight = w
        }
        var seed: Int64?
        if let rawS = root["s"], rawS != .null {
            guard let s = rawS.intValue else {
                return MirrorRigDeltaDecodeResult(delta: nil, errorReason: "invalid_seed")
            }
            seed = s
        }
        return MirrorRigDeltaDecodeResult(
            delta: MirrorRigDelta(clipId: clipId, layer: layer, weight: weight, seed: seed),
            errorReason: nil
        )
    }

    public static func encodePackJson(_ envelope: MirrorAvatarPackEnvelope) -> String {
        packToJsonObj(envelope, includePackId: true).canonicalJSONString
    }

    public static func validateAndDecodePackJson(
        _ rawJson: String,
        isTrustedSender: Bool = true,
        baseSkeleton: [MirrorBoneDefinition] = MirrorStarterAnimalPack.defaultSkeleton
    ) -> MirrorPackValidationResult {
        if !isTrustedSender {
            return invalidPack("untrusted_sender")
        }
        if rawJson.utf8.count > MirrorPolicy.maxPackBytes {
            return invalidPack("pack_exceeds_256kib")
        }
        if let issue = MirrorPathSandbox.containsForbiddenPayload(rawJson) {
            return invalidPack(issue)
        }
        guard let parsed = parseCollabJson(rawJson), let root = parsed.objectValue else {
            return invalidPack("malformed_json")
        }
        return decodeAndVerifyPackEntries(root: root, baseSkeleton: baseSkeleton)
    }

    public static func eraseLocalMirrorState(
        state: MirrorLocalVaultState,
        trigger: MirrorErasureTrigger,
        peerId: String? = nil
    ) -> MirrorErasureResult {
        switch trigger {
        case .accountDeletion, .signOut, .deviceReplacement:
            return MirrorErasureResult(
                trigger: trigger,
                wipedVaultKinds: MirrorPolicy.localOnlyVaultKinds.sorted(),
                wipedVaultKeys: MirrorPolicy.localOnlyVaultKeys,
                remainingState: MirrorLocalVaultState()
            )
        case .peerBlockedOrRemoved:
            let targetPeer = peerId?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            let nextPeers = state.peerIdentities.filter { $0.key != targetPeer }
            let removedPacks = Set(
                state.giftSenderByPackId.filter { $0.value == targetPeer }.map(\.key)
            )
            let nextInstalled = state.installedPackIds.subtracting(removedPacks)
            let nextGiftSenders = state.giftSenderByPackId.filter {
                !removedPacks.contains($0.key)
            }
            return MirrorErasureResult(
                trigger: trigger,
                wipedVaultKinds: ["mirror-peer-identities", "mirror-gift-inbox"],
                wipedVaultKeys: targetPeer.isEmpty ? [] : ["peer:\(targetPeer)"],
                remainingState: MirrorLocalVaultState(
                    activeIdentity: state.activeIdentity,
                    peerIdentities: nextPeers,
                    customPartsById: state.customPartsById,
                    installedPackIds: nextInstalled,
                    giftSenderByPackId: nextGiftSenders
                )
            )
        }
    }

    static func identityToJsonObj(_ identity: MirrorIdentityDescriptor) -> CollabJsonValue {
        var partsObj: [String: CollabJsonValue] = [:]
        for (slot, partId) in identity.parts {
            let wireKey = MirrorPolicy.slotToWireShort[slot] ?? slot
            partsObj[wireKey] = .string(partId)
        }
        var tintsObj: [String: CollabJsonValue] = [:]
        for (role, color) in identity.tints {
            let wireKey = MirrorPolicy.tintToWireShort[role] ?? role
            tintsObj[wireKey] = .string(color)
        }
        var map: [String: CollabJsonValue] = [
            "c": .object(tintsObj),
            "m": .string(identity.mode.rawValue),
            "p": .object(partsObj),
            "rev": .int(identity.revision),
            "sp": .string(identity.speciesId),
            "v": .int(Int64(identity.version))
        ]
        if !identity.fallbacks.isEmpty {
            var fbObj: [String: CollabJsonValue] = [:]
            for (slot, fbId) in identity.fallbacks {
                let wireKey = MirrorPolicy.slotToWireShort[slot] ?? slot
                fbObj[wireKey] = .string(fbId)
            }
            map["fb"] = .object(fbObj)
        }
        if let seed = identity.phaseSeed?.trimmingCharacters(in: .whitespacesAndNewlines),
            !seed.isEmpty
        {
            map["s"] = .string(seed)
        }
        return .object(map)
    }

    private static func decodeIdentityFromMap(
        _ root: [String: CollabJsonValue]
    ) -> MirrorIdentityDecodeResult {
        guard let v = root["v"]?.intValue else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "missing_version")
        }
        if v != Int64(MirrorPolicy.schemaVersion) {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "unsupported_version")
        }
        guard let rev = root["rev"]?.intValue else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "missing_revision")
        }
        if rev <= 0 {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "invalid_revision")
        }
        guard let modeRaw = root["m"]?.stringValue,
            let mode = MirrorIdentityMode.fromWireName(modeRaw)
        else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "invalid_mode")
        }
        guard let speciesId = root["sp"]?.stringValue else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "missing_species")
        }
        if !MirrorPolicy.isValidIdentifier(speciesId, minLen: 3, maxLen: 40) {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "invalid_species")
        }
        return decodeIdentityMapsAndSeed(
            v: Int(v),
            rev: rev,
            mode: mode,
            speciesId: speciesId,
            root: root
        )
    }

    private static func decodeIdentityMapsAndSeed(
        v: Int,
        rev: Int64,
        mode: MirrorIdentityMode,
        speciesId: String,
        root: [String: CollabJsonValue]
    ) -> MirrorIdentityDecodeResult {
        guard let parts = decodeWireSlotMap(root["p"], allowEmpty: true) else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "invalid_parts_map")
        }
        guard let tints = decodeWireTintMap(root["c"]) else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "invalid_tints_map")
        }
        let fallbacks: [String: String]
        if root["fb"] == nil || root["fb"] == .null {
            fallbacks = [:]
        } else if let decodedFb = decodeWireSlotMap(root["fb"], allowEmpty: true) {
            fallbacks = decodedFb
        } else {
            return MirrorIdentityDecodeResult(identity: nil, errorReason: "invalid_fallbacks_map")
        }
        var phaseSeed: String?
        if let rawS = root["s"], rawS != .null {
            guard let s = rawS.stringValue, s.count <= 64 else {
                return MirrorIdentityDecodeResult(identity: nil, errorReason: "invalid_phase_seed")
            }
            let trimmed = s.trimmingCharacters(in: .whitespacesAndNewlines)
            phaseSeed = trimmed.isEmpty ? nil : s
        }
        return MirrorIdentityDecodeResult(
            identity: MirrorIdentityDescriptor(
                version: v,
                revision: rev,
                mode: mode,
                speciesId: speciesId,
                parts: parts,
                tints: tints,
                fallbacks: fallbacks,
                phaseSeed: phaseSeed
            ),
            errorReason: nil
        )
    }

    private static func decodeWireSlotMap(
        _ raw: CollabJsonValue?,
        allowEmpty: Bool
    ) -> [String: String]? {
        guard let entries = raw?.objectValue else { return nil }
        if !allowEmpty && entries.isEmpty { return nil }
        var out: [String: String] = [:]
        for (wireKey, rawVal) in entries {
            let slot = MirrorPolicy.wireShortToSlot[wireKey] ?? wireKey
            if !MirrorPolicy.isValidOpenSlotName(slot) { return nil }
            guard let partId = rawVal.stringValue else { return nil }
            if partId != MirrorPolicy.removedPartSentinel
                && !MirrorPolicy.isValidIdentifier(partId, minLen: 3, maxLen: 72)
            {
                return nil
            }
            out[slot] = partId
        }
        return out
    }

    private static func decodeWireTintMap(_ raw: CollabJsonValue?) -> [String: String]? {
        guard let entries = raw?.objectValue else { return nil }
        var out: [String: String] = [:]
        for (wireKey, rawVal) in entries {
            let role = MirrorPolicy.wireShortToTint[wireKey] ?? wireKey
            if !MirrorPolicy.isValidIdentifier(role, minLen: 2, maxLen: 32) { return nil }
            guard let token = rawVal.stringValue?.trimmingCharacters(in: .whitespacesAndNewlines)
            else { return nil }
            let validBgSlot =
                role == "bg" && token.hasPrefix("slot:") && Int(token.dropFirst(5)) != nil
            let normHex = MirrorGuavaPalette.normalizeHexColor(token)
            if !validBgSlot && normHex == nil { return nil }
            out[role] = normHex ?? token
        }
        return out
    }

    static func partToJsonObj(
        _ part: MirrorPartDefinition,
        includePartId: Bool
    ) -> CollabJsonValue {
        var map: [String: CollabJsonValue] = [
            "anchorPoint": .array([.double(part.anchorPoint.x), .double(part.anchorPoint.y)]),
            "boneId": .string(part.boneId),
            "clipMaskIds": .array(part.clipMaskIds.map { .string($0) }),
            "name": .string(part.name),
            "paths": .array(
                part.paths.map { prim in
                    var pm: [String: CollabJsonValue] = [
                        "d": .string(prim.d),
                        "fillRole": prim.fillRole.map { .string($0) } ?? .null,
                        "fillRule": .string(prim.fillRule.rawValue),
                        "lineCap": .string(prim.lineCap.rawValue),
                        "opacity": .double(prim.opacity),
                        "strokeRole": prim.strokeRole.map { .string($0) } ?? .null,
                        "strokeWidth": .double(prim.strokeWidth)
                    ]
                    if let grad = prim.fillGradient { pm["fillGradient"] = gradientToJsonObj(grad) }
                    if let sh = prim.shadow { pm["shadow"] = shadowToJsonObj(sh) }
                    return .object(pm)
                }
            ),
            "slot": .string(part.slot),
            "tintRoles": .object(part.tintRoles.mapValues { .string($0) }),
            "zOffset": .int(Int64(part.zOffset))
        ]
        if let baseZ = part.baseZIndex { map["baseZIndex"] = .int(Int64(baseZ)) }
        if let fb = part.fallbackPartId { map["fallbackPartId"] = .string(fb) }
        if includePartId { map["partId"] = .string(part.partId) }
        if !part.speciesCompatibility.isEmpty {
            map["speciesCompatibility"] = .array(
                part.speciesCompatibility.sorted().map { .string($0) }
            )
        }
        return .object(map)
    }

    static func clipToJsonObj(_ clip: MirrorAnimationClip) -> CollabJsonValue {
        let boneTracks: [CollabJsonValue] = clip.boneTracks.map { bt in
            .object([
                "boneId": .string(bt.boneId),
                "keyframes": .array(
                    bt.keyframes.map { kf in
                        .object([
                            "easing": .string(kf.easing.rawValue),
                            "timeMs": .int(kf.timeMs),
                            "value": .double(kf.value)
                        ])
                    }
                ),
                "property": .string(bt.property.rawValue)
            ])
        }
        let slotTracks: [CollabJsonValue] = clip.slotOverrides.map { st in
            .object([
                "channel": .string(st.channel),
                "keyframes": .array(
                    st.keyframes.map { kf in
                        .object([
                            "partId": kf.partId.map { .string($0) } ?? .null,
                            "timeMs": .int(kf.timeMs)
                        ])
                    }
                )
            ])
        }
        return .object([
            "blendMode": .string(clip.blendMode.rawValue),
            "boneTracks": .array(boneTracks),
            "clipId": .string(clip.clipId),
            "durationMs": .int(clip.durationMs),
            "layer": .int(Int64(clip.layer)),
            "playbackMode": .string(clip.playbackMode.rawValue),
            "priority": .int(Int64(clip.priority)),
            "slotOverrides": .array(slotTracks),
            "staticHeroMs": .int(clip.staticHeroMs),
            "suppressWhenReducedMotion": .bool(clip.suppressWhenReducedMotion),
            "usePhaseOffset": .bool(clip.usePhaseOffset)
        ])
    }

    private static func packToJsonObj(
        _ env: MirrorAvatarPackEnvelope,
        includePackId: Bool
    ) -> CollabJsonValue {
        var map: [String: CollabJsonValue] = [
            "createdAtMs": .int(env.createdAtMs),
            "format": .string(env.format),
            "kind": .string(env.kind.rawValue),
            "parts": .array(env.parts.map { partToJsonObj($0, includePartId: true) }),
            "schemaVersion": .int(Int64(env.schemaVersion)),
            "title": .string(env.title)
        ]
        if let author = env.authorLabel { map["authorLabel"] = .string(author) }
        if !env.customBones.isEmpty {
            map["customBones"] = .array(
                env.customBones.map { b in
                    .object([
                        "boneId": .string(b.boneId),
                        "parentBoneId": b.parentBoneId.map { .string($0) } ?? .null,
                        "pivot": .array([.double(b.pivot.x), .double(b.pivot.y)])
                    ])
                }
            )
        }
        if !env.customClipMasks.isEmpty {
            map["customClipMasks"] = .array(
                env.customClipMasks.map { m in
                    .object([
                        "clipPathD": .string(m.clipPathD),
                        "maskId": .string(m.maskId),
                        "targetSlots": .array(m.targetSlots.sorted().map { .string($0) })
                    ])
                }
            )
        }
        if !env.customClips.isEmpty {
            map["customClips"] = .array(env.customClips.map(clipToJsonObj))
        }
        if let gifted = env.giftedIdentity { map["giftedIdentity"] = identityToJsonObj(gifted) }
        if includePackId { map["packId"] = .string(env.packId) }
        if let preview = env.previewClipId { map["previewClipId"] = .string(preview) }
        return .object(map)
    }

    private struct DecodedPackHeader {
        let format: String
        let schemaVersion: Int
        let packId: String
        let kind: MirrorPackKind
        let title: String
        let authorLabel: String?
        let createdAtMs: Int64
        let previewClipId: String?
    }

    private static func decodePackHeader(
        _ root: [String: CollabJsonValue]
    ) -> (DecodedPackHeader?, String?) {
        guard root["format"]?.stringValue == MirrorPolicy.packFormatId else {
            return (nil, "unsupported_pack_format")
        }
        guard root["schemaVersion"]?.intValue == Int64(MirrorPolicy.schemaVersion) else {
            return (nil, "unsupported_schema_version")
        }
        guard let packId = root["packId"]?.stringValue else {
            return (nil, "missing_pack_id")
        }
        guard let kindRaw = root["kind"]?.stringValue,
            let kind = MirrorPackKind.fromWireName(kindRaw)
        else {
            return (nil, "invalid_pack_kind")
        }
        let title = root["title"]?.stringValue?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if title.isEmpty || title.count > 80 { return (nil, "invalid_pack_title") }
        guard let authorBox = optBoundedString(root["authorLabel"], maxLen: 64) else {
            return (nil, "invalid_author_label")
        }
        guard let createdAtMs = root["createdAtMs"]?.intValue else {
            return (nil, "missing_created_at")
        }
        if createdAtMs < 0 { return (nil, "invalid_created_at") }
        guard let previewBox = optBoundedString(root["previewClipId"], maxLen: 48) else {
            return (nil, "invalid_preview_clip_id")
        }
        if let p = previewBox.value, !MirrorPolicy.isValidIdentifier(p, minLen: 2, maxLen: 48) {
            return (nil, "invalid_preview_clip_id")
        }
        return (
            DecodedPackHeader(
                format: MirrorPolicy.packFormatId,
                schemaVersion: MirrorPolicy.schemaVersion,
                packId: packId,
                kind: kind,
                title: title,
                authorLabel: authorBox.value,
                createdAtMs: createdAtMs,
                previewClipId: previewBox.value
            ),
            nil
        )
    }

    private static func decodeOptionalGiftedIdentity(
        _ raw: CollabJsonValue?
    ) -> (MirrorIdentityDescriptor?, String?) {
        if raw == nil || raw == .null { return (nil, nil) }
        guard let obj = raw?.objectValue else { return (nil, "invalid_gifted_identity") }
        let res = decodeIdentityFromMap(obj)
        if let id = res.identity { return (id, nil) }
        return (nil, res.errorReason ?? "invalid_gifted_identity")
    }

    private static func decodeAndVerifyPackEntries(
        root: [String: CollabJsonValue],
        baseSkeleton: [MirrorBoneDefinition]
    ) -> MirrorPackValidationResult {
        let (hdrOpt, hdrErr) = decodePackHeader(root)
        guard let hdr = hdrOpt else { return invalidPack(hdrErr ?? "invalid_pack_header") }

        guard let rawParts = root["parts"]?.arrayValue else {
            return invalidPack("missing_parts_array")
        }
        if rawParts.count > MirrorPolicy.maxPartsPerPack {
            return invalidPack("too_many_parts_in_pack")
        }
        let decodedParts = decodeAndVerifyPackParts(rawParts)
        if let partErr = decodedParts.errorReason { return invalidPack(partErr) }

        guard let customBones = decodeCustomBones(root["customBones"]) else {
            return invalidPack("invalid_custom_bones")
        }
        let boneCheck = MirrorAnimationRig.validateAndOrderBones(
            baseSkeleton: baseSkeleton,
            customBones: customBones
        )
        if !boneCheck.valid {
            return invalidPack(boneCheck.errorReason ?? "invalid_bone_hierarchy")
        }
        guard let customMasks = decodeCustomClipMasks(root["customClipMasks"]) else {
            return invalidPack("invalid_custom_clip_masks")
        }
        guard let customClips = decodeCustomClips(root["customClips"]) else {
            return invalidPack("invalid_custom_clips")
        }
        let (giftedIdentity, giftErr) = decodeOptionalGiftedIdentity(root["giftedIdentity"])
        if let giftErr { return invalidPack(giftErr) }

        if let kindErr = validatePackKindConstraints(
            kind: hdr.kind,
            parts: decodedParts.uniqueParts,
            clips: customClips,
            giftedIdentity: giftedIdentity
        ) {
            return invalidPack(kindErr)
        }
        let wireCandidate = MirrorAvatarPackEnvelope(
            format: hdr.format,
            schemaVersion: hdr.schemaVersion,
            packId: hdr.packId,
            kind: hdr.kind,
            title: hdr.title,
            authorLabel: hdr.authorLabel,
            createdAtMs: hdr.createdAtMs,
            parts: decodedParts.wireParts,
            customBones: customBones,
            customClipMasks: customMasks,
            customClips: customClips,
            giftedIdentity: giftedIdentity,
            previewClipId: hdr.previewClipId
        )
        let expectedPackId = computeContentAddressedPackId(wireCandidate)
        if hdr.packId != expectedPackId {
            return MirrorPackValidationResult(
                valid: false,
                envelope: nil,
                errorReason: "pack_sha256_mismatch",
                computedPackId: expectedPackId
            )
        }
        let dedupedEnvelope = MirrorAvatarPackEnvelope(
            format: hdr.format,
            schemaVersion: hdr.schemaVersion,
            packId: hdr.packId,
            kind: hdr.kind,
            title: hdr.title,
            authorLabel: hdr.authorLabel,
            createdAtMs: hdr.createdAtMs,
            parts: decodedParts.uniqueParts,
            customBones: customBones,
            customClipMasks: customMasks,
            customClips: customClips,
            giftedIdentity: giftedIdentity,
            previewClipId: hdr.previewClipId
        )
        return MirrorPackValidationResult(
            valid: true,
            envelope: dedupedEnvelope,
            errorReason: nil,
            computedPackId: expectedPackId,
            deduplicatedPartIds: decodedParts.deduplicatedIds
        )
    }

    private static func validatePackKindConstraints(
        kind: MirrorPackKind,
        parts: [MirrorPartDefinition],
        clips: [MirrorAnimationClip],
        giftedIdentity: MirrorIdentityDescriptor?
    ) -> String? {
        switch kind {
        case .singlePartGift:
            return parts.count == 1 ? nil : "single_part_gift_requires_exactly_one_part"
        case .fullAvatarGift:
            return giftedIdentity != nil ? nil : "full_avatar_gift_requires_identity"
        case .communityPack:
            return (!parts.isEmpty || !clips.isEmpty) ? nil : "empty_community_pack"
        }
    }

    private struct DecodedPackParts {
        let wireParts: [MirrorPartDefinition]
        let uniqueParts: [MirrorPartDefinition]
        let deduplicatedIds: [String]
        let errorReason: String?
    }

    private static func decodeAndVerifyPackParts(_ rawParts: [CollabJsonValue]) -> DecodedPackParts {
        var wireParts: [MirrorPartDefinition] = []
        var uniqueParts: [MirrorPartDefinition] = []
        var seen = Set<String>()
        var deduped: [String] = []

        for raw in rawParts {
            let partBytes = raw.canonicalJSONString.utf8.count
            guard let entries = raw.objectValue else {
                return DecodedPackParts(
                    wireParts: [],
                    uniqueParts: [],
                    deduplicatedIds: [],
                    errorReason: "malformed_part_object"
                )
            }
            guard let part = decodePartFromMap(entries) else {
                return DecodedPackParts(
                    wireParts: [],
                    uniqueParts: [],
                    deduplicatedIds: [],
                    errorReason: "invalid_part_schema"
                )
            }
            let sandbox = MirrorPathSandbox.validatePart(part, serializedByteCount: partBytes)
            if !sandbox.valid {
                return DecodedPackParts(
                    wireParts: [],
                    uniqueParts: [],
                    deduplicatedIds: [],
                    errorReason: sandbox.errorReason ?? "part_sandbox_rejected"
                )
            }
            if !part.partId.hasPrefix("vp1:") {
                return DecodedPackParts(
                    wireParts: [],
                    uniqueParts: [],
                    deduplicatedIds: [],
                    errorReason: "custom_part_requires_vp1_sha256_id"
                )
            }
            if part.partId != computeContentAddressedPartId(part) {
                return DecodedPackParts(
                    wireParts: [],
                    uniqueParts: [],
                    deduplicatedIds: [],
                    errorReason: "part_sha256_mismatch"
                )
            }
            wireParts.append(part)
            if seen.contains(part.partId) {
                deduped.append(part.partId)
            } else {
                seen.insert(part.partId)
                uniqueParts.append(part)
            }
        }
        return DecodedPackParts(
            wireParts: wireParts,
            uniqueParts: uniqueParts,
            deduplicatedIds: deduped,
            errorReason: nil
        )
    }

    private static func decodePartFromMap(
        _ e: [String: CollabJsonValue]
    ) -> MirrorPartDefinition? {
        guard let partId = e["partId"]?.stringValue,
            let name = e["name"]?.stringValue,
            let slot = e["slot"]?.stringValue,
            let baseZBox = optInt(e["baseZIndex"]),
            let rawPaths = e["paths"]?.arrayValue
        else { return nil }
        let boneId = e["boneId"]?.stringValue ?? "head"
        let zOffset = Int(e["zOffset"]?.intValue ?? 0)
        let anchor = decodePoint(e["anchorPoint"]) ?? MirrorPoint(x: 128.0, y: 128.0)
        let clipMaskIds = decodeStringList(e["clipMaskIds"]) ?? []
        let speciesCompat: Set<String>
        if e["speciesCompatibility"] == nil {
            speciesCompat = []
        } else if let list = decodeStringList(e["speciesCompatibility"]) {
            speciesCompat = Set(list)
        } else {
            return nil
        }
        let fallbackId = optBoundedString(e["fallbackPartId"], maxLen: 72)?.value
        let tintRoles = decodeStringMap(e["tintRoles"]) ?? [:]
        var paths: [MirrorVectorPrimitive] = []
        paths.reserveCapacity(rawPaths.count)
        for item in rawPaths {
            guard let prim = decodePrimitive(item) else { return nil }
            paths.append(prim)
        }
        return MirrorPartDefinition(
            partId: partId,
            name: name,
            slot: slot,
            speciesCompatibility: speciesCompat,
            baseZIndex: baseZBox.value,
            zOffset: zOffset,
            boneId: boneId,
            anchorPoint: anchor,
            clipMaskIds: clipMaskIds,
            tintRoles: tintRoles,
            fallbackPartId: fallbackId,
            paths: paths
        )
    }

    private static func gradientToJsonObj(_ grad: MirrorGradientSpec) -> CollabJsonValue {
        var m: [String: CollabJsonValue] = [
            "kind": .string(grad.kind.rawValue),
            "stops": .array(
                grad.stops.map { s in
                    .object([
                        "c": .string(s.colorRef),
                        "o": .double(s.offset),
                        "op": .double(s.opacity)
                    ])
                }
            ),
            "x0": .double(grad.x0),
            "y0": .double(grad.y0)
        ]
        if grad.kind == .radial { m["r"] = .double(grad.radius) }
        if grad.kind == .linear {
            m["x1"] = .double(grad.x1)
            m["y1"] = .double(grad.y1)
        }
        return .object(m)
    }

    private static func shadowToJsonObj(_ sh: MirrorShadowSpec) -> CollabJsonValue {
        .object([
            "b": .double(sh.blur),
            "c": .string(sh.colorRef),
            "dx": .double(sh.dx),
            "dy": .double(sh.dy),
            "op": .double(sh.opacity)
        ])
    }

    private static func decodeGradient(_ raw: CollabJsonValue?) -> MirrorGradientSpec? {
        guard let m = raw?.objectValue,
            let kindStr = m["kind"]?.stringValue,
            let kind = MirrorGradientKind.fromWireName(kindStr),
            let x0 = m["x0"]?.doubleValue,
            let y0 = m["y0"]?.doubleValue,
            let rawStops = m["stops"]?.arrayValue
        else { return nil }
        let x1 = m["x1"]?.doubleValue ?? 0.0
        let y1 = m["y1"]?.doubleValue ?? 0.0
        let radius = m["r"]?.doubleValue ?? 0.0
        var stops: [MirrorGradientStop] = []
        stops.reserveCapacity(rawStops.count)
        for item in rawStops {
            guard let sm = item.objectValue,
                let offset = sm["o"]?.doubleValue,
                let colorRef = sm["c"]?.stringValue
            else { return nil }
            let opacity = sm["op"]?.doubleValue ?? 1.0
            stops.append(MirrorGradientStop(offset: offset, colorRef: colorRef, opacity: opacity))
        }
        return MirrorGradientSpec(
            kind: kind,
            x0: x0,
            y0: y0,
            x1: x1,
            y1: y1,
            radius: radius,
            stops: stops
        )
    }

    private static func decodeShadow(_ raw: CollabJsonValue?) -> MirrorShadowSpec? {
        guard let m = raw?.objectValue,
            let dx = m["dx"]?.doubleValue,
            let dy = m["dy"]?.doubleValue,
            let blur = m["b"]?.doubleValue
        else { return nil }
        let colorRef = m["c"]?.stringValue ?? "line_ink"
        let opacity = m["op"]?.doubleValue ?? 0.24
        return MirrorShadowSpec(dx: dx, dy: dy, blur: blur, colorRef: colorRef, opacity: opacity)
    }

    private static func decodePrimitive(_ raw: CollabJsonValue) -> MirrorVectorPrimitive? {
        guard let m = raw.objectValue,
            let d = m["d"]?.stringValue,
            let fillRule = MirrorFillRule.fromWireName(m["fillRule"]?.stringValue ?? "nonzero"),
            let lineCap = MirrorLineCap.fromWireName(m["lineCap"]?.stringValue ?? "round")
        else { return nil }
        let fillRole = optBoundedString(m["fillRole"], maxLen: 32)?.value
        let strokeRole = optBoundedString(m["strokeRole"], maxLen: 32)?.value
        let strokeWidth = m["strokeWidth"]?.doubleValue ?? 0.0
        let opacity = m["opacity"]?.doubleValue ?? 1.0
        let fillGradient: MirrorGradientSpec?
        if let rawGrad = m["fillGradient"], rawGrad != .null {
            guard let decoded = decodeGradient(rawGrad) else { return nil }
            fillGradient = decoded
        } else {
            fillGradient = nil
        }
        let shadow: MirrorShadowSpec?
        if let rawSh = m["shadow"], rawSh != .null {
            guard let decoded = decodeShadow(rawSh) else { return nil }
            shadow = decoded
        } else {
            shadow = nil
        }
        return MirrorVectorPrimitive(
            d: d,
            fillRole: fillRole,
            strokeRole: strokeRole,
            strokeWidth: strokeWidth,
            fillRule: fillRule,
            lineCap: lineCap,
            opacity: opacity,
            fillGradient: fillGradient,
            shadow: shadow
        )
    }

    private static func decodeCustomBones(_ raw: CollabJsonValue?) -> [MirrorBoneDefinition]? {
        if raw == nil || raw == .null { return [] }
        guard let items = raw?.arrayValue, items.count <= MirrorPolicy.maxCustomBonesPerPack else {
            return nil
        }
        var out: [MirrorBoneDefinition] = []
        for item in items {
            guard let m = item.objectValue,
                let boneId = m["boneId"]?.stringValue,
                let parentBox = optBoundedString(m["parentBoneId"], maxLen: 40),
                let pivot = decodePoint(m["pivot"])
            else { return nil }
            out.append(
                MirrorBoneDefinition(boneId: boneId, parentBoneId: parentBox.value, pivot: pivot)
            )
        }
        return out
    }

    private static func decodeCustomClipMasks(
        _ raw: CollabJsonValue?
    ) -> [MirrorClipMaskDefinition]? {
        if raw == nil || raw == .null { return [] }
        guard let items = raw?.arrayValue, items.count <= 16 else { return nil }
        var out: [MirrorClipMaskDefinition] = []
        for item in items {
            guard let m = item.objectValue,
                let maskId = m["maskId"]?.stringValue,
                MirrorPolicy.isValidIdentifier(maskId, minLen: 3, maxLen: 48),
                let targets = decodeStringList(m["targetSlots"]),
                !targets.isEmpty,
                targets.allSatisfy(MirrorPolicy.isValidOpenSlotName),
                let pathD = m["clipPathD"]?.stringValue,
                MirrorPathSandbox.parsePathData(pathD).valid
            else { return nil }
            out.append(
                MirrorClipMaskDefinition(
                    maskId: maskId,
                    targetSlots: Set(targets),
                    clipPathD: pathD
                )
            )
        }
        return out
    }

    private static func decodeCustomClips(_ raw: CollabJsonValue?) -> [MirrorAnimationClip]? {
        if raw == nil || raw == .null { return [] }
        guard let items = raw?.arrayValue, items.count <= MirrorPolicy.maxClipsPerPack else {
            return nil
        }
        var out: [MirrorAnimationClip] = []
        for item in items {
            guard let clip = decodeSingleClip(item) else { return nil }
            out.append(clip)
        }
        return out
    }

    private static func decodeSingleClip(_ raw: CollabJsonValue) -> MirrorAnimationClip? {
        guard let m = raw.objectValue,
            let clipId = m["clipId"]?.stringValue,
            MirrorPolicy.isValidIdentifier(clipId, minLen: 2, maxLen: 48),
            let blendMode = MirrorBlendMode.fromWireName(m["blendMode"]?.stringValue ?? "override"),
            let playback = MirrorPlaybackMode.fromWireName(m["playbackMode"]?.stringValue ?? "loop"),
            let durationMs = m["durationMs"]?.intValue,
            (1...60_000).contains(durationMs)
        else { return nil }
        let layer = Int(m["layer"]?.intValue ?? 1)
        if !(0...8).contains(layer) { return nil }
        let priority = Int(m["priority"]?.intValue ?? 0)
        let staticHeroMs = m["staticHeroMs"]?.intValue ?? 0
        if !(0...durationMs).contains(staticHeroMs) { return nil }
        let usePhase = m["usePhaseOffset"]?.boolValue ?? false
        let suppressReduced = m["suppressWhenReducedMotion"]?.boolValue ?? false
        guard let boneTracks = decodeBoneTracks(m["boneTracks"], durationMs: durationMs),
            let slotOverrides = decodeSlotOverrides(m["slotOverrides"], durationMs: durationMs)
        else { return nil }
        return MirrorAnimationClip(
            clipId: clipId,
            layer: layer,
            priority: priority,
            blendMode: blendMode,
            playbackMode: playback,
            durationMs: durationMs,
            staticHeroMs: staticHeroMs,
            usePhaseOffset: usePhase,
            suppressWhenReducedMotion: suppressReduced,
            boneTracks: boneTracks,
            slotOverrides: slotOverrides
        )
    }

    private static func decodeBoneTracks(
        _ raw: CollabJsonValue?,
        durationMs: Int64
    ) -> [MirrorBoneTrack]? {
        if raw == nil || raw == .null { return [] }
        guard let items = raw?.arrayValue, items.count <= 64 else { return nil }
        var out: [MirrorBoneTrack] = []
        for item in items {
            guard let m = item.objectValue,
                let boneId = m["boneId"]?.stringValue,
                MirrorPolicy.isValidIdentifier(boneId, minLen: 2, maxLen: 40),
                let propRaw = m["property"]?.stringValue,
                let prop = MirrorAnimProperty.fromWireName(propRaw),
                let rawKfs = m["keyframes"]?.arrayValue,
                (1...64).contains(rawKfs.count)
            else { return nil }
            var kfs: [MirrorKeyframe] = []
            for kfRaw in rawKfs {
                guard let km = kfRaw.objectValue,
                    let t = km["timeMs"]?.intValue,
                    (0...durationMs).contains(t),
                    let v = km["value"]?.doubleValue,
                    v.isFinite,
                    (-360.0...360.0).contains(v),
                    let easing = MirrorEasing.fromWireName(km["easing"]?.stringValue ?? "linear")
                else { return nil }
                kfs.append(MirrorKeyframe(timeMs: t, value: v, easing: easing))
            }
            out.append(MirrorBoneTrack(boneId: boneId, property: prop, keyframes: kfs))
        }
        return out
    }

    private static func decodeSlotOverrides(
        _ raw: CollabJsonValue?,
        durationMs: Int64
    ) -> [MirrorSlotOverrideTrack]? {
        if raw == nil || raw == .null { return [] }
        guard let items = raw?.arrayValue, items.count <= 32 else { return nil }
        var out: [MirrorSlotOverrideTrack] = []
        for item in items {
            guard let m = item.objectValue,
                let channel = m["channel"]?.stringValue,
                MirrorPolicy.isValidOpenSlotName(MirrorPolicy.resolveOverrideSlot(channel)),
                let rawKfs = m["keyframes"]?.arrayValue,
                (1...64).contains(rawKfs.count)
            else { return nil }
            var kfs: [MirrorSlotOverrideKeyframe] = []
            for kfRaw in rawKfs {
                guard let km = kfRaw.objectValue,
                    let t = km["timeMs"]?.intValue,
                    (0...durationMs).contains(t),
                    let pidBox = optBoundedString(km["partId"], maxLen: 72)
                else { return nil }
                if let pid = pidBox.value,
                    pid != MirrorPolicy.removedPartSentinel,
                    !MirrorPolicy.isValidIdentifier(pid, minLen: 3, maxLen: 72)
                {
                    return nil
                }
                kfs.append(MirrorSlotOverrideKeyframe(timeMs: t, partId: pidBox.value))
            }
            out.append(MirrorSlotOverrideTrack(channel: channel, keyframes: kfs))
        }
        return out
    }

    private struct BoxedOptString {
        let value: String?
    }

    private struct BoxedOptInt {
        let value: Int?
    }

    private static func optBoundedString(_ raw: CollabJsonValue?, maxLen: Int) -> BoxedOptString? {
        guard let raw, raw != .null else { return BoxedOptString(value: nil) }
        guard let s = raw.stringValue else { return nil }
        let trimmed = s.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.count > maxLen { return nil }
        return BoxedOptString(value: trimmed.isEmpty ? nil : trimmed)
    }

    private static func optInt(_ raw: CollabJsonValue?) -> BoxedOptInt? {
        guard let raw, raw != .null else { return BoxedOptInt(value: nil) }
        guard let v = raw.intValue else { return nil }
        return BoxedOptInt(value: Int(v))
    }

    private static func decodePoint(_ raw: CollabJsonValue?) -> MirrorPoint? {
        guard let arr = raw?.arrayValue, arr.count == 2,
            let x = arr[0].doubleValue, let y = arr[1].doubleValue
        else { return nil }
        let pt = MirrorPoint(x: x, y: y)
        return pt.isFiniteAndInBounds ? pt : nil
    }

    private static func decodeStringList(_ raw: CollabJsonValue?) -> [String]? {
        guard let arr = raw?.arrayValue else { return nil }
        var out: [String] = []
        out.reserveCapacity(arr.count)
        for item in arr {
            guard let s = item.stringValue else { return nil }
            out.append(s)
        }
        return out
    }

    private static func decodeStringMap(_ raw: CollabJsonValue?) -> [String: String]? {
        guard let entries = raw?.objectValue else { return nil }
        var out: [String: String] = [:]
        for (k, v) in entries {
            guard let s = v.stringValue else { return nil }
            out[k] = s
        }
        return out
    }

    private static func parseCollabJson(_ rawJson: String) -> CollabJsonValue? {
        guard let data = rawJson.data(using: .utf8) else { return nil }
        return try? JSONDecoder().decode(CollabJsonValue.self, from: data)
    }

    private static func invalidPack(_ reason: String) -> MirrorPackValidationResult {
        MirrorPackValidationResult(
            valid: false,
            envelope: nil,
            errorReason: reason,
            computedPackId: nil
        )
    }
}
