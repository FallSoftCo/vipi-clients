import Foundation

/// Dimension 1 — Open, Extensible Z-Band-Indexed Layer Scene Graph (`MirrorLayerGraph`).
public enum MirrorLayerGraph: Sendable {
    public static func resolveSurfacePresentation(
        identity: MirrorIdentityDescriptor?,
        surface: MirrorRenderSurface,
        hasProfilePhoto: Bool
    ) -> MirrorSurfacePresentation {
        guard let identity else {
            return hasProfilePhoto ? .profilePhoto : .monogramFallback
        }
        if surface == .mirrorStudio { return .vectorAvatar }
        switch identity.mode {
        case .avatar:
            return .vectorAvatar
        case .photo:
            return hasProfilePhoto ? .profilePhoto : .monogramFallback
        case .hybrid:
            switch surface {
            case .chatList, .callHeader:
                return hasProfilePhoto ? .profilePhoto : .vectorAvatar
            case .horizon, .vipitown, .ritualBroadcast, .reactionSticker, .partyGame, .mirrorStudio:
                return .vectorAvatar
            }
        }
    }

    public static func compileScene(
        identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog,
        appearance: MirrorAppearance = .light,
        activeClips: [MirrorActiveClipInstance] = [],
        customBones: [MirrorBoneDefinition] = [],
        timeMs: Int64 = 0,
        reduceMotion: Bool = false,
        framing: MirrorFraming = .portrait,
        viewAngle: MirrorViewAngle = .front
    ) -> MirrorCompiledScene {
        guard let species = catalog.species[identity.speciesId] else {
            return failedScene(
                identity: identity,
                appearance: appearance,
                reason: "unknown_species",
                framing: framing,
                viewAngle: viewAngle
            )
        }
        let effectiveCatalog = applySpeciesBonePivots(catalog: catalog, species: species)
        let rig = MirrorAnimationRig.evaluateRig(
            identity: identity,
            catalog: effectiveCatalog,
            customBones: customBones,
            activeClips: activeClips,
            timeMs: timeMs,
            reduceMotion: reduceMotion
        )
        if !rig.valid {
            return failedScene(
                identity: identity,
                appearance: appearance,
                reason: rig.errorReason ?? "invalid_rig",
                rig: rig,
                framing: framing,
                viewAngle: viewAngle
            )
        }
        let angleSel = resolveAngleSelection(species: species, viewAngle: viewAngle)
        let merged = mergeSlotSelections(
            baseSlots: angleSel.baseSlots,
            identity: identity,
            rigOverrides: rig.slotPartOverrides,
            resolvedAngle: angleSel.resolvedAngle
        )
        let selection = resolvePartsForSlots(
            mergedSlots: merged.slots,
            angleBaseSlots: angleSel.baseSlots,
            inheritedAngleDefaultSlots: merged.inheritedAngleDefaultSlots,
            fallbacks: identity.fallbacks,
            catalog: effectiveCatalog,
            species: species,
            resolvedAngle: angleSel.resolvedAngle
        )
        if let hardErr = selection.hardError {
            return failedScene(
                identity: identity,
                appearance: appearance,
                reason: hardErr,
                rig: rig,
                framing: framing,
                viewAngle: viewAngle
            )
        }
        let tintPalette = buildTintPalette(species: species, identity: identity, appearance: appearance)
        let maskRes = resolveActiveClipMasks(
            equipped: selection.equipped, clipMasks: effectiveCatalog.clipMasks)
        if let maskErr = maskRes.errorReason {
            return failedScene(
                identity: identity,
                appearance: appearance,
                reason: maskErr,
                rig: rig,
                framing: framing,
                viewAngle: viewAngle
            )
        }
        let hiddenBones = Set(
            ["arm_l", "arm_r", "leg_l", "leg_r", "foot_l", "foot_r"].filter {
                rig.slotPartOverrides[$0] == MirrorPolicy.removedPartSentinel
            })
        let layers = buildCompiledLayers(
            equipped: selection.equipped,
            parsedByPartId: selection.parsedPathsByPartId,
            tintPalette: tintPalette,
            rig: rig,
            masksBySlot: maskRes.masksByTargetSlot,
            hiddenBones: hiddenBones
        )
        let vb = resolveViewBox(catalog: effectiveCatalog, species: species, framing: framing)
        return MirrorCompiledScene(
            valid: true,
            errorReason: nil,
            speciesId: identity.speciesId,
            mode: identity.mode,
            appearance: appearance,
            layers: layers,
            activeClipMaskIds: maskRes.activeMaskIds,
            degradedSlots: selection.degradedSlots,
            usedFallbackSlots: selection.usedFallbackSlots,
            rig: rig,
            framing: framing,
            viewBoxWidth: vb.0,
            viewBoxHeight: vb.1,
            portraitCrop: species.portraitCrop,
            appliedSpeciesFitSlots: selection.appliedSpeciesFits,
            viewAngle: viewAngle,
            resolvedViewAngle: angleSel.resolvedAngle,
            mirrorHorizontal: angleSel.mirrorHorizontal,
            usedAngleFallback: angleSel.usedFallback
        )
    }

    private struct AngleSelection {
        let baseSlots: [String: String]
        let resolvedAngle: MirrorViewAngle
        let mirrorHorizontal: Bool
        let usedFallback: Bool
    }

    private static func resolveAngleSelection(
        species: MirrorSpeciesProfile,
        viewAngle: MirrorViewAngle
    ) -> AngleSelection {
        let effAngle = viewAngle.effectiveAngle()
        let angleParts: [String: String]? =
            effAngle == .front ? nil : species.defaultPartsByAngle[effAngle.rawValue]
        let usedFallback = effAngle != .front && angleParts == nil
        let resolvedAngle: MirrorViewAngle = usedFallback ? .front : effAngle
        let mirrorHorizontal = !usedFallback && viewAngle.isMirroredHorizontal
        let baseSlots = angleParts ?? species.defaultParts
        return AngleSelection(
            baseSlots: baseSlots,
            resolvedAngle: resolvedAngle,
            mirrorHorizontal: mirrorHorizontal,
            usedFallback: usedFallback
        )
    }

    private static func applySpeciesBonePivots(
        catalog: MirrorCatalog,
        species: MirrorSpeciesProfile
    ) -> MirrorCatalog {
        guard !species.bonePivots.isEmpty else { return catalog }
        let nextSkel = catalog.skeleton.map { bone in
            species.bonePivots[bone.boneId].map {
                MirrorBoneDefinition(boneId: bone.boneId, parentBoneId: bone.parentBoneId, pivot: $0)
            } ?? bone
        }
        return MirrorCatalog(
            species: catalog.species,
            parts: catalog.parts,
            clips: catalog.clips,
            skeleton: nextSkel,
            clipMasks: catalog.clipMasks,
            fullBodyViewBox: catalog.fullBodyViewBox
        )
    }

    private static func resolveViewBox(
        catalog: MirrorCatalog,
        species: MirrorSpeciesProfile,
        framing: MirrorFraming
    ) -> (Double, Double) {
        if framing == .fullBody && species.fullBody {
            return catalog.fullBodyViewBox
                ?? (MirrorPolicy.fullBodyViewboxWidth, MirrorPolicy.fullBodyViewboxHeight)
        }
        return (MirrorPolicy.viewboxSize, MirrorPolicy.viewboxSize)
    }

    private static let backSuppressedRigSlots: Set<String> = [
        "eyes", "eyebrows", "mouth", "nose_muzzle", "glasses"
    ]
    private static let angledFacialSlots: Set<String> = ["eyes", "eyebrows", "mouth"]

    private struct MergedSlotSelection {
        let slots: [String: String]
        let inheritedAngleDefaultSlots: Set<String>
    }

    private static func mergeSlotSelections(
        baseSlots: [String: String],
        identity: MirrorIdentityDescriptor,
        rigOverrides: [String: String],
        resolvedAngle: MirrorViewAngle = .front
    ) -> MergedSlotSelection {
        var merged = baseSlots
        var inherited = Set(baseSlots.keys)
        for (slot, partId) in identity.parts {
            inherited.remove(slot)
            if partId == MirrorPolicy.removedPartSentinel {
                merged.removeValue(forKey: slot)
            } else {
                merged[slot] = partId
            }
        }
        for (slot, partId) in rigOverrides {
            if resolvedAngle == .back && backSuppressedRigSlots.contains(slot) {
                continue
            }
            if resolvedAngle != .front && angledFacialSlots.contains(slot),
                let baseId = baseSlots[slot],
                baseId.hasSuffix("_3q") || baseId.hasSuffix("_prof")
            {
                continue
            }
            inherited.remove(slot)
            if partId == MirrorPolicy.removedPartSentinel {
                merged.removeValue(forKey: slot)
            } else {
                merged[slot] = partId
            }
        }
        return MergedSlotSelection(slots: merged, inheritedAngleDefaultSlots: inherited)
    }

    private struct ResolvedPartEntry {
        let slot: String
        let part: MirrorPartDefinition
        let activePaths: [MirrorVectorPrimitive]
        let effectiveBoneId: String
        let effectiveZ: Int
        let effectiveClipMaskIds: [String]
        let fitTransform: MirrorTransform2D?
    }

    private struct SlotPartSelection {
        let equipped: [ResolvedPartEntry]
        let parsedPathsByPartId: [String: [[MirrorPathCommand]]]
        let degradedSlots: [String]
        let usedFallbackSlots: [String: String]
        let appliedSpeciesFits: [String: String]
        let hardError: String?
    }

    private static func resolveAngleVariantPart(
        catalog: MirrorCatalog,
        slot: String,
        requestedId: String,
        resolvedAngle: MirrorViewAngle
    ) -> MirrorPartDefinition? {
        let suffix: String
        switch resolvedAngle {
        case .threeQuarterRight:
            suffix = "__3q"
        case .profileRight:
            suffix = "__prof"
        case .back:
            suffix = "__back"
        default:
            suffix = ""
        }
        guard !suffix.isEmpty, !requestedId.hasSuffix(suffix) else { return nil }
        return catalog.parts[requestedId + suffix].flatMap { $0.slot == slot ? $0 : nil }
    }

    private static let aquaticOrWingedClasses: Set<String> = [
        "cetacean", "cephalopod", "amphibian", "reptile", "seabird", "bird"
    ]

    private static let aquaticWaveFramePaths: [String: String] = [
        "pose_wave_0": "M 155 170 C 175 164 191 173 191 167 C 187 185 181 199 155 190 Z",
        "pose_wave_1": "M 155 170 C 175 164 191 173 201 151 C 197 169 181 199 155 190 Z",
        "pose_wave_2": "M 155 170 C 175 164 191 173 192 148 C 188 166 181 199 155 190 Z",
        "pose_wave_3": "M 155 170 C 175 164 191 173 204 153 C 200 171 181 199 155 190 Z",
        "pose_wave_4": "M 155 170 C 175 164 191 173 195 161 C 191 179 181 199 155 190 Z"
    ]

    private static let aquaticWaveGradEndY: [String: Double] = [
        "pose_wave_0": 175.0,
        "pose_wave_1": 159.0,
        "pose_wave_2": 156.0,
        "pose_wave_3": 161.0,
        "pose_wave_4": 169.0
    ]

    private static let tanWaveRemap: [String: String] = [
        "#DFC49C": "fur_primary:+0.18",
        "#C4A276": "fur_primary",
        "#A48056": "fur_primary:-0.20",
        "#E8A4A0": "fur_secondary"
    ]

    private static func remapTanRole(_ rawRef: String?) -> String? {
        guard let rawRef else { return nil }
        return tanWaveRemap[rawRef.uppercased()] ?? rawRef
    }

    private static func resolveWaveFallbackPaths(
        candidate: MirrorPartDefinition,
        species: MirrorSpeciesProfile
    ) -> [MirrorVectorPrimitive]? {
        let partId = candidate.partId
        guard let pathD = aquaticWaveFramePaths[partId] else { return nil }
        let isAquaticOrWinged =
            species.family == .seaCreature
            || species.family == .bird
            || aquaticOrWingedClasses.contains(species.speciesClass)
        if isAquaticOrWinged {
            let endX: Double
            switch partId {
            case "pose_wave_1": endX = 195.0
            case "pose_wave_2": endX = 186.0
            case "pose_wave_3": endX = 198.0
            case "pose_wave_4": endX = 189.0
            default: endX = 185.0
            }
            let endY = aquaticWaveGradEndY[partId] ?? 175.0
            return [
                MirrorVectorPrimitive(
                    d: pathD,
                    fillGradient: MirrorGradientSpec(
                        kind: .linear,
                        x0: 157.0,
                        y0: 174.0,
                        x1: endX,
                        y1: endY,
                        stops: [
                            MirrorGradientStop(offset: 0.0, colorRef: "fur_primary:+0.18"),
                            MirrorGradientStop(offset: 0.5, colorRef: "fur_primary"),
                            MirrorGradientStop(offset: 1.0, colorRef: "fur_primary:-0.20")
                        ]
                    )
                )
            ]
        }
        return candidate.paths.map { prim in
            let remappedGradient = prim.fillGradient.map { grad in
                MirrorGradientSpec(
                    kind: grad.kind,
                    x0: grad.x0,
                    y0: grad.y0,
                    x1: grad.x1,
                    y1: grad.y1,
                    radius: grad.radius,
                    stops: grad.stops.map { stop in
                        MirrorGradientStop(
                            offset: stop.offset,
                            colorRef: remapTanRole(stop.colorRef) ?? stop.colorRef,
                            opacity: stop.opacity
                        )
                    }
                )
            }
            return MirrorVectorPrimitive(
                d: prim.d,
                fillRole: remapTanRole(prim.fillRole),
                strokeRole: remapTanRole(prim.strokeRole),
                strokeWidth: prim.strokeWidth,
                fillRule: prim.fillRule,
                lineCap: prim.lineCap,
                opacity: prim.opacity,
                fillGradient: remappedGradient,
                shadow: prim.shadow,
                boneId: prim.boneId
            )
        }
    }

    private static func resolvePartsForSlots(
        mergedSlots: [String: String],
        angleBaseSlots: [String: String],
        inheritedAngleDefaultSlots: Set<String>,
        fallbacks: [String: String],
        catalog: MirrorCatalog,
        species: MirrorSpeciesProfile,
        resolvedAngle: MirrorViewAngle = .front
    ) -> SlotPartSelection {
        let speciesId = species.speciesId
        var equipped: [ResolvedPartEntry] = []
        var parsedByPart: [String: [[MirrorPathCommand]]] = [:]
        var degraded: [String] = []
        var usedFallbacks: [String: String] = [:]
        var appliedFits: [String: String] = [:]

        for slot in mergedSlots.keys.sorted() {
            guard let requestedId = mergedSlots[slot] else { continue }
            if !MirrorPolicy.isValidOpenSlotName(slot) {
                degraded.append(slot)
                continue
            }
            let angleVariant = resolveAngleVariantPart(
                catalog: catalog, slot: slot, requestedId: requestedId, resolvedAngle: resolvedAngle)
            var candidate = angleVariant ?? catalog.parts[requestedId]
            if candidate == nil {
                if let fbId = fallbacks[slot], let fbPart = catalog.parts[fbId], fbPart.slot == slot {
                    candidate = fbPart
                    usedFallbacks[slot] = fbPart.partId
                } else {
                    degraded.append(slot)
                    continue
                }
            }
            guard let resolvedPart = candidate else { continue }
            if resolvedPart.slot != slot {
                return SlotPartSelection(
                    equipped: [],
                    parsedPathsByPartId: [:],
                    degradedSlots: [],
                    usedFallbackSlots: [:],
                    appliedSpeciesFits: [:],
                    hardError: "slot_mismatch_for_part"
                )
            }
            let angleFitKey = "\(speciesId)@\(resolvedAngle.rawValue)"
            let fit = resolvedPart.speciesFits[angleFitKey] ?? resolvedPart.speciesFits[speciesId]
            if let fit {
                appliedFits[slot] = speciesId
                if fit.hidden { continue }
            }
            let waveFallback =
                fit == nil ? resolveWaveFallbackPaths(candidate: resolvedPart, species: species) : nil
            let effPaths = fit?.paths ?? waveFallback ?? resolvedPart.paths
            if isEmptyAngleDefaultPlaceholder(
                resolvedAngle: resolvedAngle,
                effectivePaths: effPaths,
                angleBaseSlots: angleBaseSlots,
                inheritedAngleDefaultSlots: inheritedAngleDefaultSlots,
                slot: slot,
                partId: resolvedPart.partId
            ) {
                continue
            }
            let effBone = fit?.boneId ?? resolvedPart.boneId
            let effZ = resolvedPart.effectiveZ(zOffsetOverride: fit?.zOffset)
            let effMasks = fit?.clipMaskIds ?? resolvedPart.clipMaskIds
            let effPart =
                (fit == nil && waveFallback == nil)
                ? resolvedPart
                : MirrorPartDefinition(
                    partId: resolvedPart.partId,
                    name: resolvedPart.name,
                    slot: resolvedPart.slot,
                    speciesCompatibility: resolvedPart.speciesCompatibility,
                    baseZIndex: resolvedPart.baseZIndex,
                    zOffset: resolvedPart.zOffset,
                    boneId: effBone,
                    anchorPoint: resolvedPart.anchorPoint,
                    clipMaskIds: effMasks,
                    tintRoles: resolvedPart.tintRoles,
                    fallbackPartId: resolvedPart.fallbackPartId,
                    paths: effPaths,
                    speciesFits: resolvedPart.speciesFits
                )
            let fitTransform = buildFitTransform(part: resolvedPart, fit: fit)
            let sandbox = MirrorPathSandbox.validatePart(effPart)
            if !sandbox.valid {
                return SlotPartSelection(
                    equipped: [],
                    parsedPathsByPartId: [:],
                    degradedSlots: [],
                    usedFallbackSlots: [:],
                    appliedSpeciesFits: [:],
                    hardError: sandbox.errorReason ?? "invalid_part"
                )
            }
            equipped.append(
                ResolvedPartEntry(
                    slot: slot,
                    part: effPart,
                    activePaths: effPaths,
                    effectiveBoneId: effBone,
                    effectiveZ: effZ,
                    effectiveClipMaskIds: effMasks,
                    fitTransform: fitTransform
                )
            )
            parsedByPart[resolvedPart.partId] = sandbox.parsedPaths
        }
        return SlotPartSelection(
            equipped: equipped,
            parsedPathsByPartId: parsedByPart,
            degradedSlots: degraded.sorted(),
            usedFallbackSlots: usedFallbacks,
            appliedSpeciesFits: appliedFits,
            hardError: nil
        )
    }

    private static func buildFitTransform(
        part: MirrorPartDefinition,
        fit: MirrorSpeciesFit?
    ) -> MirrorTransform2D? {
        guard let fit,
            fit.tx != 0 || fit.ty != 0 || fit.scaleX != 1 || fit.scaleY != 1 || fit.rotationDeg != 0
        else { return nil }
        return MirrorTransform2D.aroundPivot(
            pivot: part.anchorPoint,
            dx: fit.tx,
            dy: fit.ty,
            rotationDeg: fit.rotationDeg,
            scaleX: fit.scaleX,
            scaleY: fit.scaleY
        )
    }

    private static func isEmptyAngleDefaultPlaceholder(
        resolvedAngle: MirrorViewAngle,
        effectivePaths: [MirrorVectorPrimitive],
        angleBaseSlots: [String: String],
        inheritedAngleDefaultSlots: Set<String>,
        slot: String,
        partId: String
    ) -> Bool {
        resolvedAngle != .front
            && effectivePaths.isEmpty
            && inheritedAngleDefaultSlots.contains(slot)
            && angleBaseSlots[slot] == partId
    }

    private struct MaskResolution {
        let activeMaskIds: [String]
        let masksByTargetSlot: [String: [MirrorResolvedClipMask]]
        let errorReason: String?
    }

    private static func resolveActiveClipMasks(
        equipped: [ResolvedPartEntry],
        clipMasks: [String: MirrorClipMaskDefinition]
    ) -> MaskResolution {
        var requested = Set<String>()
        for entry in equipped {
            for id in entry.effectiveClipMaskIds { requested.insert(id) }
        }
        if requested.isEmpty {
            return MaskResolution(activeMaskIds: [], masksByTargetSlot: [:], errorReason: nil)
        }
        var activeIds: [String] = []
        var bySlot: [String: [MirrorResolvedClipMask]] = [:]
        for maskId in requested.sorted() {
            guard let def = clipMasks[maskId] else { continue }
            let parsed = MirrorPathSandbox.parsePathData(def.clipPathD)
            if !parsed.valid {
                return MaskResolution(
                    activeMaskIds: [],
                    masksByTargetSlot: [:],
                    errorReason: parsed.errorReason ?? "invalid_clip_mask_path"
                )
            }
            activeIds.append(maskId)
            let resolved = MirrorResolvedClipMask(maskId: maskId, commands: parsed.commands)
            for targetSlot in def.targetSlots {
                bySlot[targetSlot, default: []].append(resolved)
            }
        }
        return MaskResolution(activeMaskIds: activeIds, masksByTargetSlot: bySlot, errorReason: nil)
    }

    private static func buildTintPalette(
        species: MirrorSpeciesProfile,
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance
    ) -> [String: String] {
        var palette: [String: String] = [
            "fur_primary": "#D96B43",
            "fur_secondary": "#FFF4E9",
            "inner_ear": "#F4BAAA",
            "eye": "#352233",
            "accent_primary": appearance == .increasedContrastLight
                ? MirrorGuavaPalette.highContrastLightAction
                : MirrorGuavaPalette.lightAction,
            "accent_secondary": MirrorGuavaPalette.practiceGoldLight,
            "line_ink": MirrorGuavaPalette.defaultLineInk(appearance),
            "bg": MirrorGuavaPalette.resolveBackgroundSlotHex(slotIndex: 0, appearance: appearance)
        ]
        for (role, rawColor) in species.defaultTints {
            if let hex = resolveColorToken(role: role, rawToken: rawColor, appearance: appearance) {
                palette[role] = hex
            }
        }
        if appearance == .increasedContrastLight || appearance == .increasedContrastDark {
            palette["line_ink"] = MirrorGuavaPalette.highContrastLightInk
        }
        for (role, rawColor) in identity.tints {
            if let hex = resolveColorToken(role: role, rawToken: rawColor, appearance: appearance) {
                palette[role] = hex
            }
        }
        return palette
    }

    private static func resolveColorToken(
        role: String,
        rawToken: String,
        appearance: MirrorAppearance
    ) -> String? {
        let trimmed = rawToken.trimmingCharacters(in: .whitespacesAndNewlines)
        if role == "bg", trimmed.hasPrefix("slot:") {
            let suffix = String(trimmed.dropFirst(5))
            guard let idx = Int(suffix) else { return nil }
            return MirrorGuavaPalette.resolveBackgroundSlotHex(slotIndex: idx, appearance: appearance)
        }
        return MirrorGuavaPalette.normalizeHexColor(trimmed)
    }

    private static func buildCompiledLayers(
        equipped: [ResolvedPartEntry],
        parsedByPartId: [String: [[MirrorPathCommand]]],
        tintPalette: [String: String],
        rig: MirrorRigEvaluationResult,
        masksBySlot: [String: [MirrorResolvedClipMask]],
        hiddenBones: Set<String> = []
    ) -> [MirrorCompiledLayer] {
        let sorted = equipped.sorted { lhs, rhs in
            if lhs.effectiveZ != rhs.effectiveZ { return lhs.effectiveZ < rhs.effectiveZ }
            if lhs.slot != rhs.slot { return lhs.slot < rhs.slot }
            return lhs.part.partId < rhs.part.partId
        }
        var layers: [MirrorCompiledLayer] = []
        layers.reserveCapacity(sorted.count)
        for entry in sorted {
            let part = entry.part
            let parsedPaths = parsedByPartId[part.partId] ?? []
            let slotMasks = masksBySlot[entry.slot] ?? []
            var groupBone = ""
            var groupPrims: [MirrorResolvedPrimitive] = []

            func flushGroup() {
                guard !groupPrims.isEmpty else { return }
                let bone = rig.bones[groupBone] ?? rig.bones["root"]
                let baseTransform = bone?.worldTransform ?? .identity
                let worldTransform = entry.fitTransform.map { baseTransform.multiply($0) } ?? baseTransform
                let worldOpacity = bone?.worldOpacity ?? 1.0
                layers.append(
                    MirrorCompiledLayer(
                        slot: entry.slot,
                        partId: part.partId,
                        effectiveZ: entry.effectiveZ,
                        boneId: groupBone,
                        anchorPoint: part.anchorPoint,
                        worldTransform: worldTransform,
                        worldOpacity: worldOpacity,
                        appliedClipMasks: slotMasks,
                        primitives: groupPrims
                    )
                )
            }

            for (idx, prim) in entry.activePaths.enumerated() {
                let primBone = prim.boneId ?? entry.effectiveBoneId
                if hiddenBones.contains(primBone) { continue }
                let bone = rig.bones[primBone] ?? rig.bones["root"]
                let worldOpacity = bone?.worldOpacity ?? 1.0
                if !groupPrims.isEmpty && primBone != groupBone {
                    flushGroup()
                    groupPrims = []
                }
                groupBone = primBone
                groupPrims.append(
                    resolvePrimitive(
                        prim, commands: parsedPaths[idx], tintRoles: part.tintRoles, tintPalette: tintPalette,
                        worldOpacity: worldOpacity)
                )
            }
            flushGroup()
        }
        return layers
    }

    private static func resolvePrimitive(
        _ prim: MirrorVectorPrimitive,
        commands: [MirrorPathCommand],
        tintRoles: [String: String],
        tintPalette: [String: String],
        worldOpacity: Double
    ) -> MirrorResolvedPrimitive {
        let resolvedGradient: MirrorResolvedGradient? = prim.fillGradient.map { grad in
            MirrorResolvedGradient(
                kind: grad.kind,
                x0: grad.x0,
                y0: grad.y0,
                x1: grad.x1,
                y1: grad.y1,
                radius: grad.radius,
                stops: grad.stops.map { stop in
                    MirrorResolvedGradientStop(
                        offset: stop.offset,
                        hex: resolvePaintHex(
                            stop.colorRef,
                            partTintRoles: tintRoles,
                            tintPalette: tintPalette
                        ) ?? MirrorGuavaPalette.lightInk,
                        opacity: min(1.0, max(0.0, stop.opacity * prim.opacity * worldOpacity))
                    )
                }
            )
        }
        let resolvedShadow: MirrorResolvedShadow? = prim.shadow.map { sh in
            MirrorResolvedShadow(
                dx: sh.dx,
                dy: sh.dy,
                blur: sh.blur,
                hex: resolvePaintHex(
                    sh.colorRef,
                    partTintRoles: tintRoles,
                    tintPalette: tintPalette
                ) ?? MirrorGuavaPalette.lightInk,
                opacity: min(1.0, max(0.0, sh.opacity * prim.opacity * worldOpacity))
            )
        }
        return MirrorResolvedPrimitive(
            commands: commands,
            fillHex: resolvePaintHex(prim.fillRole, partTintRoles: tintRoles, tintPalette: tintPalette),
            strokeHex: resolvePaintHex(
                prim.strokeRole, partTintRoles: tintRoles, tintPalette: tintPalette),
            strokeWidth: prim.strokeWidth,
            fillRule: prim.fillRule,
            lineCap: prim.lineCap,
            opacity: min(1.0, max(0.0, prim.opacity * worldOpacity)),
            fillGradient: resolvedGradient,
            shadow: resolvedShadow
        )
    }

    private static func resolvePaintHex(
        _ paintRef: String?,
        partTintRoles: [String: String],
        tintPalette: [String: String]
    ) -> String? {
        guard let paintRef else { return nil }
        let parts = MirrorPathSandbox.splitPaintShift(paintRef)
        let baseHex: String
        if let direct = MirrorGuavaPalette.normalizeHexColor(parts.base) {
            baseHex = direct
        } else {
            let mapped = partTintRoles[parts.base] ?? parts.base
            if let mappedHex = MirrorGuavaPalette.normalizeHexColor(mapped) {
                baseHex = mappedHex
            } else {
                baseHex = tintPalette[mapped] ?? MirrorGuavaPalette.lightInk
            }
        }
        guard let shift = parts.shift else { return baseHex }
        return shiftPaintTemperature(baseHex: baseHex, shift: shift)
    }

    static func shiftPaintTemperature(baseHex: String, shift: Double) -> String {
        let hexDigits = String(baseHex.dropFirst())
        guard let rgb = UInt32(hexDigits, radix: 16) else { return baseHex }
        let r = Double((rgb >> 16) & 0xFF)
        let g = Double((rgb >> 8) & 0xFF)
        let b = Double(rgb & 0xFF)
        let t = min(0.85, max(0.0, abs(shift)))
        let tr = shift >= 0.0 ? 255.0 : 46.0
        let tg = shift >= 0.0 ? 247.0 : 28.0
        let tb = shift >= 0.0 ? 236.0 : 38.0
        let nr = min(255, max(0, Int(floor(r + (tr - r) * t + 0.5))))
        let ng = min(255, max(0, Int(floor(g + (tg - g) * t + 0.5))))
        let nb = min(255, max(0, Int(floor(b + (tb - b) * t + 0.5))))
        return String(format: "#%02X%02X%02X", nr, ng, nb)
    }

    private static func failedScene(
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
        reason: String,
        rig: MirrorRigEvaluationResult? = nil,
        framing: MirrorFraming = .portrait,
        viewAngle: MirrorViewAngle = .front
    ) -> MirrorCompiledScene {
        let fallbackRig =
            rig
            ?? MirrorRigEvaluationResult(
                valid: false,
                errorReason: reason,
                reduceMotionApplied: false,
                evaluatedAtMs: 0,
                phaseOffsetsByClip: [:],
                bones: [:],
                slotPartOverrides: [:]
            )
        return MirrorCompiledScene(
            valid: false,
            errorReason: reason,
            speciesId: identity.speciesId,
            mode: identity.mode,
            appearance: appearance,
            layers: [],
            activeClipMaskIds: [],
            degradedSlots: [],
            usedFallbackSlots: [:],
            rig: fallbackRig,
            framing: framing,
            viewAngle: viewAngle,
            resolvedViewAngle: viewAngle.effectiveAngle(),
            mirrorHorizontal: viewAngle.isMirroredHorizontal
        )
    }
}
