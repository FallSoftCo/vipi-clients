import Foundation
import zlib

/// Pure-Foundation loader & decoder for the canonical Mirror v3 full-body per-species-fitted
/// catalog (`core-pack-v3.json.gz`, verified against `MirrorPolicy.corePackV3Sha256`).
public enum MirrorV3CatalogCodec: Sendable {
    public static let corePackV3: MirrorCatalog = {
        guard
            let url = Bundle.module.url(forResource: "core-pack-v3.json", withExtension: "gz")
                ?? Bundle.module.url(forResource: "core-pack-v3", withExtension: "json.gz"),
            let gzData = try? Data(contentsOf: url),
            gzData.count <= MirrorPolicy.maxStarterV3GzipBytes,
            let jsonData = gunzip(gzData),
            let jsonText = String(data: jsonData, encoding: .utf8),
            MirrorPackCodec.sha256Hex(jsonText) == MirrorPolicy.corePackV3Sha256,
            let catalog = decodeCatalogJson(jsonText)
        else {
            fatalError("Failed to load or verify Mirror v3 core-pack-v3.json.gz")
        }
        return catalog
    }()

    private static let legacySpeciesToV3: [String: String] = [
        "calico_cat": "tuxedo_cat",
        "moon_bear": "grizzly_bear",
        "lop_rabbit": "cottontail_rabbit"
    ]

    private static let legacyPartToV3: [String: String] = [
        "beret": "beret_guava",
        "beanie": "beanie_knit",
        "sunhat": "straw_sunhat",
        "turban": "dastar_turban",
        "sweater": "cozy_cardigan",
        "scarf_coat": "cozy_cardigan",
        "hoodie": "hoodie_cozy",
        "kimono_collar": "linen_tunic",
        "glasses_round_wire": "glasses_round",
        "glasses_sun_shades": "cat_eye_glasses",
        "matcha_cup": "coffee_cup",
        "headphones": "canvas_tote",
        "lantern": "umbrella",
        "crescent_moon": "open_book",
        "ramen_bowl": "boba_tea",
        "eyes_warm_almond": "expr_eyes_calm_warm",
        "eyes_chill_round": "expr_eyes_curious_tilt",
        "eyes_sleepy_closed": "expr_eyes_sleepy_cozy",
        "brows_soft_arc": "expr_brows_calm_warm",
        "brows_curious_tilt": "expr_brows_curious_tilt",
        "brows_shiba_dots": "brows_default",
        "mouth_warm_smile": "expr_mouth_joyful_smile",
        "mouth_sip_smile": "expr_mouth_calm_warm",
        "mouth_calm_rest": "expr_mouth_sleepy_cozy"
    ]

    private static let legacyClipToV3: [String: String] = [
        "wave_hello": "wave_hi",
        "morning_coffee": "sip_coffee",
        "listening_vinyl": "listening_music",
        "alone_time_sleepy": "stargaze",
        "walkie_talk": "wave_hi",
        "tickle_bounce": "happy_hop"
    ]

    /// Upgrades legacy starter v2 species and wardrobe IDs to their v3 zero-stroke counterparts when
    /// rendering or editing against `catalog`, while remaining a no-op if IDs already exist in `catalog`.
    public static func upgradeLegacyIdentity(
        _ identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog = corePackV3
    ) -> MirrorIdentityDescriptor {
        let nextSpecies: String
        if catalog.species[identity.speciesId] != nil {
            nextSpecies = identity.speciesId
        } else if let mapped = legacySpeciesToV3[identity.speciesId], catalog.species[mapped] != nil {
            nextSpecies = mapped
        } else {
            nextSpecies = identity.speciesId
        }
        var partsChanged = false
        var nextParts: [String: String] = [:]
        for (slot, partId) in identity.parts {
            if partId == MirrorPolicy.removedPartSentinel || catalog.parts[partId] != nil {
                nextParts[slot] = partId
            } else if let mapped = legacyPartToV3[partId], catalog.parts[mapped]?.slot == slot {
                nextParts[slot] = mapped
                partsChanged = true
            } else if partId == "aura_morning_halo" || partId.hasPrefix("fx_") {
                partsChanged = true
            } else {
                nextParts[slot] = partId
            }
        }
        if nextSpecies == identity.speciesId && !partsChanged {
            return identity
        }
        return MirrorIdentityDescriptor(
            version: identity.version,
            revision: identity.revision,
            mode: identity.mode,
            speciesId: nextSpecies,
            parts: nextParts,
            tints: identity.tints,
            fallbacks: identity.fallbacks,
            phaseSeed: identity.phaseSeed
        )
    }

    public static func upgradeLegacyClips(
        _ activeClips: [MirrorActiveClipInstance],
        catalog: MirrorCatalog = corePackV3
    ) -> [MirrorActiveClipInstance] {
        if activeClips.allSatisfy({ catalog.clips[$0.clipId] != nil }) {
            return activeClips
        }
        return activeClips.map { inst in
            if catalog.clips[inst.clipId] != nil {
                return inst
            }
            if let mapped = legacyClipToV3[inst.clipId], catalog.clips[mapped] != nil {
                return MirrorActiveClipInstance(
                    clipId: mapped,
                    startTimeMs: inst.startTimeMs,
                    weight: inst.weight,
                    layerOverride: inst.layerOverride,
                    priorityOverride: inst.priorityOverride,
                    holdEndFrame: inst.holdEndFrame
                )
            }
            return inst
        }
    }

    public static func gunzip(_ data: Data) -> Data? {
        guard !data.isEmpty else { return nil }
        var stream = z_stream()
        guard
            inflateInit2_(&stream, 16 + MAX_WBITS, ZLIB_VERSION, Int32(MemoryLayout<z_stream>.size))
                == Z_OK
        else {
            return nil
        }
        defer { inflateEnd(&stream) }
        var out = Data()
        let chunkSize = 32_768
        var buffer = [UInt8](repeating: 0, count: chunkSize)
        return data.withUnsafeBytes { rawBuf -> Data? in
            guard let basePtr = rawBuf.bindMemory(to: Bytef.self).baseAddress else { return nil }
            stream.next_in = UnsafeMutablePointer(mutating: basePtr)
            stream.avail_in = uInt(data.count)
            repeat {
                let status: Int32 = buffer.withUnsafeMutableBytes { outBuf in
                    guard let outPtr = outBuf.bindMemory(to: Bytef.self).baseAddress else {
                        return Z_MEM_ERROR
                    }
                    stream.next_out = outPtr
                    stream.avail_out = uInt(chunkSize)
                    return inflate(&stream, Z_NO_FLUSH)
                }
                let produced = chunkSize - Int(stream.avail_out)
                if produced > 0 { out.append(contentsOf: buffer[0..<produced]) }
                if status == Z_STREAM_END { return out }
                if status != Z_OK && status != Z_BUF_ERROR { return nil }
            } while out.count < 12_582_912
            return nil
        }
    }

    public static func decodeCatalogJson(_ rawJson: String, expectedSha256: String? = nil)
        -> MirrorCatalog?
    {
        if let expectedSha256, MirrorPackCodec.sha256Hex(rawJson) != expectedSha256 {
            return nil
        }
        guard
            let data = rawJson.data(using: .utf8),
            let root = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
            (root["format"] as? String) == "vipi-mirror-core-pack-v3",
            let skeleton = decodeSkeleton(root["skeleton"]),
            let clipMasks = decodeClipMasks(root["clipMasks"]),
            let species = decodeSpecies(root["species"]),
            let parts = decodeParts(root["parts"]),
            let clips = decodeClips(root["clips"])
        else {
            return nil
        }
        let vbArr = root["fullBodyViewBox"] as? [Any]
        let fullBodyVb: (Double, Double) =
            (vbArr?.count == 2)
            ? (
                jDouble(vbArr![0]) ?? MirrorPolicy.fullBodyViewboxWidth,
                jDouble(vbArr![1]) ?? MirrorPolicy.fullBodyViewboxHeight
            )
            : (MirrorPolicy.fullBodyViewboxWidth, MirrorPolicy.fullBodyViewboxHeight)
        return MirrorCatalog(
            species: species,
            parts: parts,
            clips: clips,
            skeleton: skeleton,
            clipMasks: clipMasks,
            fullBodyViewBox: fullBodyVb
        )
    }

    private static func decodeSkeleton(_ raw: Any?) -> [MirrorBoneDefinition]? {
        guard let items = raw as? [[String: Any]] else { return nil }
        var out: [MirrorBoneDefinition] = []
        out.reserveCapacity(items.count)
        for m in items {
            guard let bid = m["boneId"] as? String, let pv = decodePt(m["pivot"]) else { return nil }
            let pid = m["parentBoneId"] as? String
            out.append(MirrorBoneDefinition(boneId: bid, parentBoneId: pid, pivot: pv))
        }
        return out
    }

    private static func decodeClipMasks(_ raw: Any?) -> [String: MirrorClipMaskDefinition]? {
        guard let items = raw as? [[String: Any]] else { return [:] }
        var out: [String: MirrorClipMaskDefinition] = [:]
        for m in items {
            guard
                let id = m["maskId"] as? String,
                let d = m["clipPathD"] as? String,
                let targets = m["targetSlots"] as? [String]
            else { return nil }
            out[id] = MirrorClipMaskDefinition(maskId: id, targetSlots: Set(targets), clipPathD: d)
        }
        return out
    }

    private static func decodeSpecies(_ raw: Any?) -> [String: MirrorSpeciesProfile]? {
        guard let dict = raw as? [String: [String: Any]] else { return nil }
        var out: [String: MirrorSpeciesProfile] = [:]
        for (sid, m) in dict {
            guard
                let displayName = m["displayName"] as? String,
                let defaultParts = m["defaultParts"] as? [String: String],
                let defaultTints = m["defaultTints"] as? [String: String]
            else { return nil }
            let crop: MirrorPortraitCrop? = (m["portraitCrop"] as? [String: Any]).map { cm in
                MirrorPortraitCrop(
                    centerX: jDouble(cm["centerX"]) ?? 128.0,
                    centerY: jDouble(cm["centerY"]) ?? 116.0,
                    size: jDouble(cm["size"]) ?? 192.0
                )
            }
            var pivots: [String: MirrorPoint] = [:]
            if let rawPiv = m["bonePivots"] as? [String: Any] {
                for (bk, bv) in rawPiv {
                    if let pt = decodePt(bv) { pivots[bk] = pt }
                }
            }
            var byAngle: [String: [String: String]] = [:]
            if let rawAngles = m["defaultPartsByAngle"] as? [String: Any] {
                for (ang, rawMap) in rawAngles {
                    if let map = rawMap as? [String: String] { byAngle[ang] = map }
                }
            }
            let family = (m["family"] as? String).flatMap(MirrorSpeciesFamily.fromWireName) ?? .woodland
            let biome = (m["biome"] as? String).flatMap(MirrorOutfitBiome.fromWireName) ?? .universal
            out[sid] = MirrorSpeciesProfile(
                speciesId: sid,
                displayName: displayName,
                defaultParts: defaultParts,
                defaultTints: defaultTints,
                speciesClass: (m["speciesClass"] as? String) ?? "mammal",
                fullBody: (m["fullBody"] as? Bool) ?? false,
                portraitCrop: crop,
                bonePivots: pivots,
                defaultPartsByAngle: byAngle,
                family: family,
                biome: biome
            )
        }
        return out
    }

    private static func decodeParts(_ raw: Any?) -> [String: MirrorPartDefinition]? {
        guard let items = raw as? [[String: Any]] else { return nil }
        var out: [String: MirrorPartDefinition] = [:]
        for m in items {
            guard
                let partId = m["partId"] as? String,
                let name = m["name"] as? String,
                let slot = m["slot"] as? String,
                let rawPaths = m["paths"] as? [[String: Any]],
                let fits = decodeSpeciesFits(m["speciesFits"])
            else { return nil }
            var paths: [MirrorVectorPrimitive] = []
            paths.reserveCapacity(rawPaths.count)
            for rp in rawPaths {
                guard let prim = decodePrim(rp) else { return nil }
                paths.append(prim)
            }
            let biome = (m["biome"] as? String).flatMap(MirrorOutfitBiome.fromWireName) ?? .universal
            out[partId] = MirrorPartDefinition(
                partId: partId,
                name: name,
                slot: slot,
                baseZIndex: jInt(m["baseZIndex"]),
                zOffset: jInt(m["zOffset"]) ?? 0,
                boneId: (m["boneId"] as? String) ?? "head",
                anchorPoint: decodePt(m["anchorPoint"]) ?? MirrorPoint(x: 128.0, y: 128.0),
                clipMaskIds: (m["clipMaskIds"] as? [String]) ?? [],
                tintRoles: (m["tintRoles"] as? [String: String]) ?? [:],
                paths: paths,
                speciesFits: fits,
                biome: biome
            )
        }
        return out
    }

    private static func decodeSpeciesFits(_ raw: Any?) -> [String: MirrorSpeciesFit]? {
        guard let raw else { return [:] }
        if raw is NSNull { return [:] }
        guard let dict = raw as? [String: [String: Any]] else { return nil }
        var out: [String: MirrorSpeciesFit] = [:]
        for (sid, fm) in dict {
            var paths: [MirrorVectorPrimitive]?
            if let rawPaths = fm["paths"] as? [[String: Any]] {
                var parsed: [MirrorVectorPrimitive] = []
                parsed.reserveCapacity(rawPaths.count)
                for rp in rawPaths {
                    guard let p = decodePrim(rp) else { return nil }
                    parsed.append(p)
                }
                paths = parsed
            }
            out[sid] = MirrorSpeciesFit(
                paths: paths,
                boneId: fm["boneId"] as? String,
                zOffset: jInt(fm["zOffset"]),
                tx: jDouble(fm["tx"]) ?? 0.0,
                ty: jDouble(fm["ty"]) ?? 0.0,
                scaleX: jDouble(fm["scaleX"]) ?? 1.0,
                scaleY: jDouble(fm["scaleY"]) ?? 1.0,
                rotationDeg: jDouble(fm["rotationDeg"]) ?? 0.0,
                hidden: (fm["hidden"] as? Bool) ?? false,
                clipMaskIds: fm["clipMaskIds"] as? [String]
            )
        }
        return out
    }

    private static func decodePrim(_ m: [String: Any]) -> MirrorVectorPrimitive? {
        guard
            let d = m["d"] as? String,
            let fillRule = MirrorFillRule.fromWireName((m["fillRule"] as? String) ?? "nonzero"),
            let lineCap = MirrorLineCap.fromWireName((m["lineCap"] as? String) ?? "round")
        else { return nil }
        return MirrorVectorPrimitive(
            d: d,
            fillRole: m["fillRole"] as? String,
            strokeRole: m["strokeRole"] as? String,
            strokeWidth: jDouble(m["strokeWidth"]) ?? 0.0,
            fillRule: fillRule,
            lineCap: lineCap,
            opacity: jDouble(m["opacity"]) ?? 1.0,
            fillGradient: (m["fillGradient"] as? [String: Any]).flatMap(decodeGrad),
            shadow: (m["shadow"] as? [String: Any]).flatMap(decodeShadow),
            boneId: m["boneId"] as? String
        )
    }

    private static func decodeGrad(_ m: [String: Any]) -> MirrorGradientSpec? {
        guard
            let kindStr = m["kind"] as? String,
            let kind = MirrorGradientKind.fromWireName(kindStr),
            let x0 = jDouble(m["x0"]),
            let y0 = jDouble(m["y0"]),
            let rawStops = m["stops"] as? [[String: Any]]
        else { return nil }
        var stops: [MirrorGradientStop] = []
        for sm in rawStops {
            guard let off = jDouble(sm["o"]), let c = sm["c"] as? String else { return nil }
            stops.append(MirrorGradientStop(offset: off, colorRef: c, opacity: jDouble(sm["op"]) ?? 1.0))
        }
        return MirrorGradientSpec(
            kind: kind,
            x0: x0,
            y0: y0,
            x1: jDouble(m["x1"]) ?? 0.0,
            y1: jDouble(m["y1"]) ?? 0.0,
            radius: jDouble(m["r"]) ?? 0.0,
            stops: stops
        )
    }

    private static func decodeShadow(_ m: [String: Any]) -> MirrorShadowSpec? {
        guard let dx = jDouble(m["dx"]), let dy = jDouble(m["dy"]), let blur = jDouble(m["b"]) else {
            return nil
        }
        return MirrorShadowSpec(
            dx: dx,
            dy: dy,
            blur: blur,
            colorRef: (m["c"] as? String) ?? "line_ink",
            opacity: jDouble(m["op"]) ?? 0.24
        )
    }

    private static func decodeClips(_ raw: Any?) -> [String: MirrorAnimationClip]? {
        guard let items = raw as? [[String: Any]] else { return nil }
        var out: [String: MirrorAnimationClip] = [:]
        for m in items {
            guard let clip = decodeSingleClip(m) else { return nil }
            out[clip.clipId] = clip
        }
        return out
    }

    private static func decodeSingleClip(_ m: [String: Any]) -> MirrorAnimationClip? {
        guard
            let clipId = m["clipId"] as? String,
            let durationMs = jInt64(m["durationMs"]),
            let blend = MirrorBlendMode.fromWireName((m["blendMode"] as? String) ?? "override"),
            let playback = MirrorPlaybackMode.fromWireName((m["playbackMode"] as? String) ?? "loop"),
            let boneTracks = decodeClipBoneTracks(m["boneTracks"]),
            let slotTracks = decodeClipSlotTracks(m["slotOverrides"])
        else { return nil }
        return MirrorAnimationClip(
            clipId: clipId,
            layer: jInt(m["layer"]) ?? 1,
            priority: jInt(m["priority"]) ?? 0,
            blendMode: blend,
            playbackMode: playback,
            durationMs: durationMs,
            staticHeroMs: jInt64(m["staticHeroMs"]) ?? 0,
            usePhaseOffset: (m["usePhaseOffset"] as? Bool) ?? false,
            suppressWhenReducedMotion: (m["suppressWhenReducedMotion"] as? Bool) ?? false,
            boneTracks: boneTracks,
            slotOverrides: slotTracks
        )
    }

    private static func decodeClipBoneTracks(_ raw: Any?) -> [MirrorBoneTrack]? {
        guard let items = raw as? [[String: Any]] else { return [] }
        var out: [MirrorBoneTrack] = []
        for bt in items {
            guard
                let boneId = bt["boneId"] as? String,
                let propStr = bt["property"] as? String,
                let prop = MirrorAnimProperty.fromWireName(propStr),
                let kfs = decodeBoneKeyframes(bt["keyframes"])
            else { return nil }
            out.append(MirrorBoneTrack(boneId: boneId, property: prop, keyframes: kfs))
        }
        return out
    }

    private static func decodeBoneKeyframes(_ raw: Any?) -> [MirrorKeyframe]? {
        guard let items = raw as? [[String: Any]] else { return nil }
        var out: [MirrorKeyframe] = []
        for kf in items {
            guard
                let t = jInt64(kf["timeMs"]),
                let v = jDouble(kf["value"]),
                let e = MirrorEasing.fromWireName((kf["easing"] as? String) ?? "linear")
            else { return nil }
            out.append(MirrorKeyframe(timeMs: t, value: v, easing: e))
        }
        return out
    }

    private static func decodeClipSlotTracks(_ raw: Any?) -> [MirrorSlotOverrideTrack]? {
        guard let items = raw as? [[String: Any]] else { return [] }
        var out: [MirrorSlotOverrideTrack] = []
        for st in items {
            guard let chan = st["channel"] as? String, let rawKfs = st["keyframes"] as? [[String: Any]]
            else {
                return nil
            }
            var kfs: [MirrorSlotOverrideKeyframe] = []
            for kf in rawKfs {
                guard let t = jInt64(kf["timeMs"]) else { return nil }
                kfs.append(MirrorSlotOverrideKeyframe(timeMs: t, partId: kf["partId"] as? String))
            }
            out.append(MirrorSlotOverrideTrack(channel: chan, keyframes: kfs))
        }
        return out
    }

    private static func decodePt(_ raw: Any?) -> MirrorPoint? {
        guard let arr = raw as? [Any], arr.count == 2, let x = jDouble(arr[0]), let y = jDouble(arr[1])
        else {
            return nil
        }
        return MirrorPoint(x: x, y: y)
    }

    private static func jDouble(_ raw: Any?) -> Double? {
        if let d = raw as? Double { return d.isFinite ? d : nil }
        if let n = raw as? NSNumber {
            let v = n.doubleValue
            return v.isFinite ? v : nil
        }
        return nil
    }

    private static func jInt(_ raw: Any?) -> Int? {
        if let i = raw as? Int { return i }
        if let n = raw as? NSNumber { return n.intValue }
        return nil
    }

    private static func jInt64(_ raw: Any?) -> Int64? {
        if let i = raw as? Int64 { return i }
        if let i = raw as? Int { return Int64(i) }
        if let n = raw as? NSNumber { return n.int64Value }
        return nil
    }
}
