import Foundation

public struct MirrorBoneHierarchyResult: Equatable, Sendable {
    public let valid: Bool
    public let orderedBones: [(MirrorBoneDefinition, Int)]
    public let errorReason: String?

    public static func == (lhs: MirrorBoneHierarchyResult, rhs: MirrorBoneHierarchyResult) -> Bool {
        guard lhs.valid == rhs.valid,
            lhs.errorReason == rhs.errorReason,
            lhs.orderedBones.count == rhs.orderedBones.count
        else { return false }
        for idx in lhs.orderedBones.indices {
            if lhs.orderedBones[idx].0 != rhs.orderedBones[idx].0
                || lhs.orderedBones[idx].1 != rhs.orderedBones[idx].1
            {
                return false
            }
        }
        return true
    }
}

/// Dimension 2 — Open, Extensible Hierarchical Animation Rig (`MirrorAnimationRig`).
public enum MirrorAnimationRig: Sendable {
    public static func validateAndOrderBones(
        baseSkeleton: [MirrorBoneDefinition],
        customBones: [MirrorBoneDefinition] = []
    ) -> MirrorBoneHierarchyResult {
        if customBones.count > MirrorPolicy.maxCustomBonesPerPack {
            return MirrorBoneHierarchyResult(
                valid: false,
                orderedBones: [],
                errorReason: "too_many_custom_bones"
            )
        }
        let all = baseSkeleton + customBones
        if all.isEmpty {
            return MirrorBoneHierarchyResult(
                valid: false,
                orderedBones: [],
                errorReason: "empty_skeleton"
            )
        }
        var byId: [String: MirrorBoneDefinition] = [:]
        for bone in all {
            if !MirrorPolicy.isValidIdentifier(bone.boneId, minLen: 2, maxLen: 40) {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "invalid_bone_id"
                )
            }
            if !bone.pivot.isFiniteAndInBounds {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "bone_pivot_out_of_bounds"
                )
            }
            if byId[bone.boneId] != nil {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "duplicate_bone_id"
                )
            }
            if bone.parentBoneId == bone.boneId {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "bone_cycle_detected"
                )
            }
            byId[bone.boneId] = bone
        }
        for bone in all {
            if let pid = bone.parentBoneId, byId[pid] == nil {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "unknown_parent_bone"
                )
            }
        }
        return computeTopologicalDepths(all: all, byId: byId)
    }

    private static func computeTopologicalDepths(
        all: [MirrorBoneDefinition],
        byId: [String: MirrorBoneDefinition]
    ) -> MirrorBoneHierarchyResult {
        var depthCache: [String: Int] = [:]
        var visiting = Set<String>()

        func computeDepth(_ id: String) -> Int? {
            if let cached = depthCache[id] { return cached }
            if visiting.contains(id) { return -1 }
            visiting.insert(id)
            guard let bone = byId[id] else { return nil }
            let d: Int
            if let pid = bone.parentBoneId {
                guard let pd = computeDepth(pid) else { return nil }
                if pd < 0 { return -1 }
                d = pd + 1
            } else {
                d = 1
            }
            visiting.remove(id)
            depthCache[id] = d
            return d
        }

        var withIndex: [(MirrorBoneDefinition, Int, Int)] = []
        withIndex.reserveCapacity(all.count)
        for (idx, bone) in all.enumerated() {
            guard let d = computeDepth(bone.boneId) else {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "unknown_parent_bone"
                )
            }
            if d < 0 {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "bone_cycle_detected"
                )
            }
            if d > MirrorPolicy.maxBoneDepth {
                return MirrorBoneHierarchyResult(
                    valid: false,
                    orderedBones: [],
                    errorReason: "bone_depth_exceeded"
                )
            }
            withIndex.append((bone, d, idx))
        }
        let sorted = withIndex.sorted { lhs, rhs in
            if lhs.1 != rhs.1 { return lhs.1 < rhs.1 }
            return lhs.2 < rhs.2
        }.map { ($0.0, $0.1) }
        return MirrorBoneHierarchyResult(valid: true, orderedBones: sorted, errorReason: nil)
    }

    public static func computeSplitMix64PhaseOffset(
        phaseSeed: String?,
        clipId: String,
        durationMs: Int64
    ) -> Int64 {
        let trimmed = phaseSeed?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if trimmed.isEmpty || durationMs <= 0 { return 0 }
        let keyBytes = Array("\(trimmed):\(clipId)".utf8)
        var hash: UInt64 = 0xCBF2_9CE4_8422_2325
        let fnvPrime: UInt64 = 0x0000_0100_0000_01B3
        for b in keyBytes {
            hash = (hash ^ UInt64(b)) &* fnvPrime
        }
        var z = hash &+ 0x9E37_79B9_7F4A_7C15
        z = (z ^ (z >> 30)) &* 0xBF58_476D_1CE4_E5B9
        z = (z ^ (z >> 27)) &* 0x94D0_49BB_1331_11EB
        z = z ^ (z >> 31)
        return Int64(z % UInt64(durationMs))
    }

    public static func applyEasing(_ easing: MirrorEasing, rawProgress: Double) -> Double {
        let u = min(1.0, max(0.0, rawProgress))
        switch easing {
        case .linear:
            return u
        case .step:
            return u >= 1.0 ? 1.0 : 0.0
        case .easeInOutSine:
            return 0.5 * (1.0 - cos(.pi * u))
        case .springSoft:
            if u <= 0.0 { return 0.0 }
            if u >= 1.0 { return 1.0 }
            return 1.0 - exp(-6.0 * u) * cos(2.5 * .pi * u)
        }
    }

    public static func evaluateRig(
        identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog,
        customBones: [MirrorBoneDefinition] = [],
        activeClips: [MirrorActiveClipInstance] = [],
        timeMs: Int64,
        reduceMotion: Bool = false
    ) -> MirrorRigEvaluationResult {
        let hierarchy = validateAndOrderBones(
            baseSkeleton: catalog.skeleton,
            customBones: customBones
        )
        if !hierarchy.valid {
            return MirrorRigEvaluationResult(
                valid: false,
                errorReason: hierarchy.errorReason,
                reduceMotionApplied: reduceMotion,
                evaluatedAtMs: timeMs,
                phaseOffsetsByClip: [:],
                bones: [:],
                slotPartOverrides: [:]
            )
        }
        var accumulators: [String: BoneAccumulator] = [:]
        for (bone, _) in hierarchy.orderedBones {
            accumulators[bone.boneId] = BoneAccumulator()
        }
        let resolvedClips = resolveOrderedClips(activeClips: activeClips, clipsById: catalog.clips)
        var phaseOffsets: [String: Int64] = [:]
        var slotOverrides: [String: String] = [:]

        for entry in resolvedClips {
            let clip = entry.clip
            let inst = entry.instance
            let weight = min(1.0, max(0.0, inst.weight))
            if weight <= 0.0 || clip.durationMs <= 0 { continue }
            if reduceMotion && clip.suppressWhenReducedMotion { continue }
            let phaseOffset =
                (!reduceMotion && clip.usePhaseOffset)
                ? computeSplitMix64PhaseOffset(
                    phaseSeed: identity.phaseSeed,
                    clipId: clip.clipId,
                    durationMs: clip.durationMs
                )
                : 0
            phaseOffsets[clip.clipId] = phaseOffset
            guard
                let localTime = resolveLocalClipTime(
                    clip: clip,
                    instance: inst,
                    timeMs: timeMs,
                    phaseOffsetMs: phaseOffset,
                    reduceMotion: reduceMotion
                )
            else { continue }
            applyClipToAccumulators(
                clip: clip,
                localTimeMs: localTime,
                weight: weight,
                accumulators: &accumulators,
                slotOverrides: &slotOverrides
            )
        }
        let evaluatedBones = computeForwardKinematics(
            orderedBones: hierarchy.orderedBones,
            accumulators: accumulators
        )
        return MirrorRigEvaluationResult(
            valid: true,
            errorReason: nil,
            reduceMotionApplied: reduceMotion,
            evaluatedAtMs: timeMs,
            phaseOffsetsByClip: phaseOffsets,
            bones: evaluatedBones,
            slotPartOverrides: slotOverrides
        )
    }

    private struct ResolvedClipEntry {
        let clip: MirrorAnimationClip
        let instance: MirrorActiveClipInstance
        let effectiveLayer: Int
        let effectivePriority: Int
        let orderIndex: Int
    }

    private static func resolveOrderedClips(
        activeClips: [MirrorActiveClipInstance],
        clipsById: [String: MirrorAnimationClip]
    ) -> [ResolvedClipEntry] {
        var list: [ResolvedClipEntry] = []
        list.reserveCapacity(activeClips.count)
        for (idx, inst) in activeClips.enumerated() {
            guard let clip = clipsById[inst.clipId] else { continue }
            list.append(
                ResolvedClipEntry(
                    clip: clip,
                    instance: inst,
                    effectiveLayer: inst.layerOverride ?? clip.layer,
                    effectivePriority: inst.priorityOverride ?? clip.priority,
                    orderIndex: idx
                )
            )
        }
        return list.sorted { lhs, rhs in
            if lhs.effectiveLayer != rhs.effectiveLayer {
                return lhs.effectiveLayer < rhs.effectiveLayer
            }
            if lhs.effectivePriority != rhs.effectivePriority {
                return lhs.effectivePriority < rhs.effectivePriority
            }
            if lhs.orderIndex != rhs.orderIndex {
                return lhs.orderIndex < rhs.orderIndex
            }
            return lhs.clip.clipId < rhs.clip.clipId
        }
    }

    private static func resolveLocalClipTime(
        clip: MirrorAnimationClip,
        instance: MirrorActiveClipInstance,
        timeMs: Int64,
        phaseOffsetMs: Int64,
        reduceMotion: Bool
    ) -> Int64? {
        if reduceMotion {
            return min(clip.durationMs, max(0, clip.staticHeroMs))
        }
        let rawElapsed = timeMs - instance.startTimeMs
        switch clip.playbackMode {
        case .oneShot:
            if rawElapsed < 0 { return nil }
            if rawElapsed >= clip.durationMs {
                return instance.holdEndFrame ? clip.durationMs : nil
            }
            return rawElapsed
        case .loop:
            let shifted = rawElapsed + phaseOffsetMs
            let rem = shifted % clip.durationMs
            return rem < 0 ? (rem + clip.durationMs) : rem
        case .pingPong:
            let cycle = clip.durationMs * 2
            let shifted = rawElapsed + phaseOffsetMs
            let rem0 = shifted % cycle
            let rem = rem0 < 0 ? (rem0 + cycle) : rem0
            return rem <= clip.durationMs ? rem : (cycle - rem)
        }
    }

    private static func applyClipToAccumulators(
        clip: MirrorAnimationClip,
        localTimeMs: Int64,
        weight: Double,
        accumulators: inout [String: BoneAccumulator],
        slotOverrides: inout [String: String]
    ) {
        for track in clip.boneTracks {
            guard var acc = accumulators[track.boneId], !track.keyframes.isEmpty else { continue }
            let sample = sampleKeyframes(track.keyframes, localTimeMs: localTimeMs)
            acc.blend(
                property: track.property,
                target: sample,
                weight: weight,
                mode: clip.blendMode
            )
            accumulators[track.boneId] = acc
        }
        if weight >= 0.5 {
            for slotTrack in clip.slotOverrides where !slotTrack.keyframes.isEmpty {
                let sorted = slotTrack.keyframes.sorted { $0.timeMs < $1.timeMs }
                guard let activeKf = sorted.last(where: { $0.timeMs <= localTimeMs }) else {
                    continue
                }
                let targetSlot = MirrorPolicy.resolveOverrideSlot(slotTrack.channel)
                if let pid = activeKf.partId {
                    slotOverrides[targetSlot] = pid
                } else {
                    slotOverrides.removeValue(forKey: targetSlot)
                }
            }
        }
    }

    static func sampleKeyframes(_ keyframes: [MirrorKeyframe], localTimeMs: Int64) -> Double {
        let sorted = keyframes.sorted { $0.timeMs < $1.timeMs }
        let first = sorted[0]
        if localTimeMs <= first.timeMs { return first.value }
        let last = sorted[sorted.count - 1]
        if localTimeMs >= last.timeMs { return last.value }

        var idx = 0
        while idx + 1 < sorted.count && sorted[idx + 1].timeMs <= localTimeMs {
            idx += 1
        }
        let k0 = sorted[idx]
        let k1 = sorted[idx + 1]
        let span = k1.timeMs - k0.timeMs
        if span <= 0 { return k1.value }
        let progress = Double(localTimeMs - k0.timeMs) / Double(span)
        let eased = applyEasing(k1.easing, rawProgress: progress)
        return k0.value + (k1.value - k0.value) * eased
    }

    private static func computeForwardKinematics(
        orderedBones: [(MirrorBoneDefinition, Int)],
        accumulators: [String: BoneAccumulator]
    ) -> [String: MirrorEvaluatedBone] {
        var evaluated: [String: MirrorEvaluatedBone] = [:]
        evaluated.reserveCapacity(orderedBones.count)
        for (bone, depth) in orderedBones {
            let acc = accumulators[bone.boneId] ?? BoneAccumulator()
            let clampedOpacity = min(1.0, max(0.0, acc.opacity))
            let localMatrix = MirrorTransform2D.aroundPivot(
                pivot: bone.pivot,
                dx: acc.tx,
                dy: acc.ty,
                rotationDeg: acc.rotationDeg,
                scaleX: acc.scaleX,
                scaleY: acc.scaleY
            )
            let parent = bone.parentBoneId.flatMap { evaluated[$0] }
            let worldMatrix = parent.map { $0.worldTransform.multiply(localMatrix) } ?? localMatrix
            let worldOpacity =
                parent.map { min(1.0, max(0.0, $0.worldOpacity * clampedOpacity)) }
                ?? clampedOpacity
            evaluated[bone.boneId] = MirrorEvaluatedBone(
                boneId: bone.boneId,
                parentBoneId: bone.parentBoneId,
                depth: depth,
                localTx: acc.tx,
                localTy: acc.ty,
                localRotationDeg: acc.rotationDeg,
                localScaleX: acc.scaleX,
                localScaleY: acc.scaleY,
                localOpacity: clampedOpacity,
                worldTransform: worldMatrix,
                worldOpacity: worldOpacity
            )
        }
        return evaluated
    }
}

private struct BoneAccumulator {
    var tx: Double = 0.0
    var ty: Double = 0.0
    var rotationDeg: Double = 0.0
    var scaleX: Double = 1.0
    var scaleY: Double = 1.0
    var opacity: Double = 1.0

    mutating func blend(
        property: MirrorAnimProperty,
        target: Double,
        weight: Double,
        mode: MirrorBlendMode
    ) {
        switch property {
        case .tx:
            tx = blendAdditiveZero(current: tx, target: target, w: weight, mode: mode)
        case .ty:
            ty = blendAdditiveZero(current: ty, target: target, w: weight, mode: mode)
        case .rotationDeg:
            rotationDeg = blendAdditiveZero(
                current: rotationDeg,
                target: target,
                w: weight,
                mode: mode
            )
        case .scaleX:
            scaleX = blendMultiplicativeOne(current: scaleX, target: target, w: weight, mode: mode)
        case .scaleY:
            scaleY = blendMultiplicativeOne(current: scaleY, target: target, w: weight, mode: mode)
        case .opacity:
            opacity = blendMultiplicativeOne(
                current: opacity,
                target: target,
                w: weight,
                mode: mode
            )
        }
    }

    private func blendAdditiveZero(
        current: Double,
        target: Double,
        w: Double,
        mode: MirrorBlendMode
    ) -> Double {
        switch mode {
        case .additive: return current + w * target
        case .override: return current * (1.0 - w) + target * w
        }
    }

    private func blendMultiplicativeOne(
        current: Double,
        target: Double,
        w: Double,
        mode: MirrorBlendMode
    ) -> Double {
        switch mode {
        case .additive: return current * (1.0 + w * (target - 1.0))
        case .override: return current * (1.0 - w) + target * w
        }
    }
}
