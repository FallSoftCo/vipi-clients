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
        reduceMotion: Bool = false
    ) -> MirrorCompiledScene {
        guard let species = catalog.species[identity.speciesId] else {
            return failedScene(identity: identity, appearance: appearance, reason: "unknown_species")
        }
        let rig = MirrorAnimationRig.evaluateRig(
            identity: identity,
            catalog: catalog,
            customBones: customBones,
            activeClips: activeClips,
            timeMs: timeMs,
            reduceMotion: reduceMotion
        )
        if !rig.valid {
            return MirrorCompiledScene(
                valid: false,
                errorReason: rig.errorReason,
                speciesId: identity.speciesId,
                mode: identity.mode,
                appearance: appearance,
                layers: [],
                activeClipMaskIds: [],
                degradedSlots: [],
                usedFallbackSlots: [:],
                rig: rig
            )
        }
        let mergedSlots = mergeSlotSelections(
            species: species,
            identity: identity,
            rigOverrides: rig.slotPartOverrides
        )
        let selection = resolvePartsForSlots(
            mergedSlots: mergedSlots,
            fallbacks: identity.fallbacks,
            catalog: catalog
        )
        if let hardErr = selection.hardError {
            return failedScene(identity: identity, appearance: appearance, reason: hardErr, rig: rig)
        }
        let tintPalette = buildTintPalette(species: species, identity: identity, appearance: appearance)
        let maskRes = resolveActiveClipMasks(equipped: selection.equipped, clipMasks: catalog.clipMasks)
        if let maskErr = maskRes.errorReason {
            return failedScene(identity: identity, appearance: appearance, reason: maskErr, rig: rig)
        }
        let layers = buildCompiledLayers(
            equipped: selection.equipped,
            parsedByPartId: selection.parsedPathsByPartId,
            tintPalette: tintPalette,
            rig: rig,
            masksBySlot: maskRes.masksByTargetSlot
        )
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
            rig: rig
        )
    }

    private static func mergeSlotSelections(
        species: MirrorSpeciesProfile,
        identity: MirrorIdentityDescriptor,
        rigOverrides: [String: String]
    ) -> [String: String] {
        var merged = species.defaultParts
        for (slot, partId) in identity.parts {
            if partId == MirrorPolicy.removedPartSentinel {
                merged.removeValue(forKey: slot)
            } else {
                merged[slot] = partId
            }
        }
        for (slot, partId) in rigOverrides {
            if partId == MirrorPolicy.removedPartSentinel {
                merged.removeValue(forKey: slot)
            } else {
                merged[slot] = partId
            }
        }
        return merged
    }

    private struct SlotPartSelection {
        let equipped: [(String, MirrorPartDefinition)]
        let parsedPathsByPartId: [String: [[MirrorPathCommand]]]
        let degradedSlots: [String]
        let usedFallbackSlots: [String: String]
        let hardError: String?
    }

    private static func resolvePartsForSlots(
        mergedSlots: [String: String],
        fallbacks: [String: String],
        catalog: MirrorCatalog
    ) -> SlotPartSelection {
        var equipped: [(String, MirrorPartDefinition)] = []
        var parsedByPart: [String: [[MirrorPathCommand]]] = [:]
        var degraded: [String] = []
        var usedFallbacks: [String: String] = [:]

        for slot in mergedSlots.keys.sorted() {
            guard let requestedId = mergedSlots[slot] else { continue }
            if !MirrorPolicy.isValidOpenSlotName(slot) {
                degraded.append(slot)
                continue
            }
            var candidate = catalog.parts[requestedId]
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
                    hardError: "slot_mismatch_for_part"
                )
            }
            let sandbox = MirrorPathSandbox.validatePart(resolvedPart)
            if !sandbox.valid {
                return SlotPartSelection(
                    equipped: [],
                    parsedPathsByPartId: [:],
                    degradedSlots: [],
                    usedFallbackSlots: [:],
                    hardError: sandbox.errorReason ?? "invalid_part"
                )
            }
            equipped.append((slot, resolvedPart))
            parsedByPart[resolvedPart.partId] = sandbox.parsedPaths
        }
        return SlotPartSelection(
            equipped: equipped,
            parsedPathsByPartId: parsedByPart,
            degradedSlots: degraded.sorted(),
            usedFallbackSlots: usedFallbacks,
            hardError: nil
        )
    }

    private struct MaskResolution {
        let activeMaskIds: [String]
        let masksByTargetSlot: [String: [MirrorResolvedClipMask]]
        let errorReason: String?
    }

    private static func resolveActiveClipMasks(
        equipped: [(String, MirrorPartDefinition)],
        clipMasks: [String: MirrorClipMaskDefinition]
    ) -> MaskResolution {
        var requested = Set<String>()
        for (_, part) in equipped {
            for id in part.clipMaskIds { requested.insert(id) }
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
        equipped: [(String, MirrorPartDefinition)],
        parsedByPartId: [String: [[MirrorPathCommand]]],
        tintPalette: [String: String],
        rig: MirrorRigEvaluationResult,
        masksBySlot: [String: [MirrorResolvedClipMask]]
    ) -> [MirrorCompiledLayer] {
        let sorted = equipped.sorted { lhs, rhs in
            if lhs.1.effectiveZ != rhs.1.effectiveZ { return lhs.1.effectiveZ < rhs.1.effectiveZ }
            if lhs.0 != rhs.0 { return lhs.0 < rhs.0 }
            return lhs.1.partId < rhs.1.partId
        }
        return sorted.map { slot, part in
            let bone = rig.bones[part.boneId] ?? rig.bones["root"]
            let worldTransform = bone?.worldTransform ?? .identity
            let worldOpacity = bone?.worldOpacity ?? 1.0
            let parsedPaths = parsedByPartId[part.partId] ?? []
            let primitives: [MirrorResolvedPrimitive] = part.paths.enumerated().map { idx, prim in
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
                                    partTintRoles: part.tintRoles,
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
                            partTintRoles: part.tintRoles,
                            tintPalette: tintPalette
                        ) ?? MirrorGuavaPalette.lightInk,
                        opacity: min(1.0, max(0.0, sh.opacity * prim.opacity * worldOpacity))
                    )
                }
                return MirrorResolvedPrimitive(
                    commands: parsedPaths[idx],
                    fillHex: resolvePaintHex(
                        prim.fillRole,
                        partTintRoles: part.tintRoles,
                        tintPalette: tintPalette
                    ),
                    strokeHex: resolvePaintHex(
                        prim.strokeRole,
                        partTintRoles: part.tintRoles,
                        tintPalette: tintPalette
                    ),
                    strokeWidth: prim.strokeWidth,
                    fillRule: prim.fillRule,
                    lineCap: prim.lineCap,
                    opacity: min(1.0, max(0.0, prim.opacity * worldOpacity)),
                    fillGradient: resolvedGradient,
                    shadow: resolvedShadow
                )
            }
            return MirrorCompiledLayer(
                slot: slot,
                partId: part.partId,
                effectiveZ: part.effectiveZ,
                boneId: part.boneId,
                anchorPoint: part.anchorPoint,
                worldTransform: worldTransform,
                worldOpacity: worldOpacity,
                appliedClipMasks: masksBySlot[slot] ?? [],
                primitives: primitives
            )
        }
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
        rig: MirrorRigEvaluationResult? = nil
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
            rig: fallbackRig
        )
    }
}
