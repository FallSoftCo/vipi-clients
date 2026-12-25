package co.fallsoft.vipi.mirror

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp

data class MirrorBoneHierarchyResult(
    val valid: Boolean,
    val orderedBones: List<Pair<MirrorBoneDefinition, Int>>,
    val errorReason: String?,
)

/**
 * Dimension 2 — Open, Extensible Hierarchical Animation Rig (`MirrorAnimationRig`).
 *
 * Evaluates hierarchical bone/pivot forward kinematics with strict cycle & depth (`<= 8`) checks,
 * declarative keyframe tracks (`tx, ty, rotationDeg, scaleX, scaleY, opacity`) + discrete slot
 * expression overrides, deterministic `splitmix64` phase offsets, multi-layer animation blending,
 * and `reduceMotion == true` calm static hero frame resolution.
 */
object MirrorAnimationRig {
    fun validateAndOrderBones(
        baseSkeleton: List<MirrorBoneDefinition>,
        customBones: List<MirrorBoneDefinition> = emptyList(),
    ): MirrorBoneHierarchyResult {
        if (customBones.size > MirrorPolicy.MAX_CUSTOM_BONES_PER_PACK) {
            return MirrorBoneHierarchyResult(false, emptyList(), "too_many_custom_bones")
        }
        val all = baseSkeleton + customBones
        if (all.isEmpty()) {
            return MirrorBoneHierarchyResult(false, emptyList(), "empty_skeleton")
        }
        val byId = LinkedHashMap<String, MirrorBoneDefinition>(all.size)
        for (bone in all) {
            if (!MirrorPolicy.isValidIdentifier(bone.boneId, minLen = 2, maxLen = 40)) {
                return MirrorBoneHierarchyResult(false, emptyList(), "invalid_bone_id")
            }
            if (!bone.pivot.isFiniteAndInBounds()) {
                return MirrorBoneHierarchyResult(false, emptyList(), "bone_pivot_out_of_bounds")
            }
            if (bone.boneId in byId) {
                return MirrorBoneHierarchyResult(false, emptyList(), "duplicate_bone_id")
            }
            if (bone.parentBoneId == bone.boneId) {
                return MirrorBoneHierarchyResult(false, emptyList(), "bone_cycle_detected")
            }
            byId[bone.boneId] = bone
        }
        for (bone in all) {
            val pid = bone.parentBoneId
            if (pid != null && pid !in byId) {
                return MirrorBoneHierarchyResult(false, emptyList(), "unknown_parent_bone")
            }
        }
        val depthCache = HashMap<String, Int>(all.size)
        val visiting = HashSet<String>()

        fun computeDepth(id: String): Int? {
            depthCache[id]?.let {
                return it
            }
            if (!visiting.add(id)) return -1
            val bone = byId[id] ?: return null
            val pid = bone.parentBoneId
            val d =
                if (pid == null) {
                    1
                } else {
                    val pd = computeDepth(pid) ?: return null
                    if (pd < 0) return -1
                    pd + 1
                }
            visiting.remove(id)
            depthCache[id] = d
            return d
        }

        val withIndex = ArrayList<Triple<MirrorBoneDefinition, Int, Int>>(all.size)
        for ((idx, bone) in all.withIndex()) {
            val d =
                computeDepth(bone.boneId)
                    ?: return MirrorBoneHierarchyResult(false, emptyList(), "unknown_parent_bone")
            if (d < 0) {
                return MirrorBoneHierarchyResult(false, emptyList(), "bone_cycle_detected")
            }
            if (d > MirrorPolicy.MAX_BONE_DEPTH) {
                return MirrorBoneHierarchyResult(false, emptyList(), "bone_depth_exceeded")
            }
            withIndex.add(Triple(bone, d, idx))
        }
        val sorted =
            withIndex
                .sortedWith(
                    compareBy<Triple<MirrorBoneDefinition, Int, Int>> { it.second }
                        .thenBy { it.third }
                )
                .map { it.first to it.second }
        return MirrorBoneHierarchyResult(true, sorted, null)
    }

    /**
     * Computes a deterministic `[0, durationMs)` phase offset using 64-bit FNV-1a + `splitmix64` so
     * friends in VipiTown never blink, breathe, or sway in unison while staying bit-identical on
     * Kotlin and Swift.
     */
    fun computeSplitMix64PhaseOffset(
        phaseSeed: String?,
        clipId: String,
        durationMs: Long,
    ): Long {
        val trimmed = phaseSeed?.trim().orEmpty()
        if (trimmed.isEmpty() || durationMs <= 0L) return 0L
        val keyBytes = "$trimmed:$clipId".encodeToByteArray()
        var hash = 0xCBF29CE484222325uL
        val fnvPrime = 0x100000001B3uL
        for (b in keyBytes) {
            hash = (hash xor (b.toInt() and 0xFF).toULong()) * fnvPrime
        }
        var z = hash + 0x9E3779B97F4A7C15uL
        z = (z xor (z shr 30)) * 0xBF58476D1CE4E5B9uL
        z = (z xor (z shr 27)) * 0x94D049BB133111EBuL
        z = z xor (z shr 31)
        return (z % durationMs.toULong()).toLong()
    }

    fun applyEasing(easing: MirrorEasing, rawProgress: Double): Double {
        val u = rawProgress.coerceIn(0.0, 1.0)
        return when (easing) {
            MirrorEasing.LINEAR -> u
            MirrorEasing.STEP -> if (u >= 1.0) 1.0 else 0.0
            MirrorEasing.EASE_IN_OUT_SINE -> 0.5 * (1.0 - cos(PI * u))
            MirrorEasing.SPRING_SOFT ->
                when {
                    u <= 0.0 -> 0.0
                    u >= 1.0 -> 1.0
                    else -> 1.0 - exp(-6.0 * u) * cos(2.5 * PI * u)
                }
        }
    }

    fun evaluateRig(
        identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog,
        customBones: List<MirrorBoneDefinition> = emptyList(),
        activeClips: List<MirrorActiveClipInstance> = emptyList(),
        timeMs: Long,
        reduceMotion: Boolean = false,
    ): MirrorRigEvaluationResult {
        val hierarchy = validateAndOrderBones(catalog.skeleton, customBones)
        if (!hierarchy.valid) {
            return MirrorRigEvaluationResult(
                valid = false,
                errorReason = hierarchy.errorReason,
                reduceMotionApplied = reduceMotion,
                evaluatedAtMs = timeMs,
                phaseOffsetsByClip = emptyMap(),
                bones = emptyMap(),
                slotPartOverrides = emptyMap(),
            )
        }

        val accumulators = LinkedHashMap<String, BoneAccumulator>(hierarchy.orderedBones.size)
        for ((bone, _) in hierarchy.orderedBones) {
            accumulators[bone.boneId] = BoneAccumulator()
        }

        val resolvedClips = resolveOrderedClips(activeClips, catalog.clips)
        val phaseOffsets = LinkedHashMap<String, Long>()
        val slotOverrides = LinkedHashMap<String, String>()

        for (resolved in resolvedClips) {
            val clip = resolved.clip
            val inst = resolved.instance
            val weight = inst.weight.coerceIn(0.0, 1.0)
            if (weight <= 0.0 || clip.durationMs <= 0L) continue
            if (reduceMotion && clip.suppressWhenReducedMotion) continue

            val phaseOffset =
                if (!reduceMotion && clip.usePhaseOffset) {
                    computeSplitMix64PhaseOffset(identity.phaseSeed, clip.clipId, clip.durationMs)
                } else {
                    0L
                }
            phaseOffsets[clip.clipId] = phaseOffset

            val localTime =
                resolveLocalClipTime(
                    clip = clip,
                    instance = inst,
                    timeMs = timeMs,
                    phaseOffsetMs = phaseOffset,
                    reduceMotion = reduceMotion,
                ) ?: continue

            applyClipToAccumulators(clip, localTime, weight, accumulators, slotOverrides)
        }

        val evaluatedBones = computeForwardKinematics(hierarchy.orderedBones, accumulators)
        return MirrorRigEvaluationResult(
            valid = true,
            errorReason = null,
            reduceMotionApplied = reduceMotion,
            evaluatedAtMs = timeMs,
            phaseOffsetsByClip = phaseOffsets,
            bones = evaluatedBones,
            slotPartOverrides = slotOverrides,
        )
    }

    private data class ResolvedClipEntry(
        val clip: MirrorAnimationClip,
        val instance: MirrorActiveClipInstance,
        val effectiveLayer: Int,
        val effectivePriority: Int,
        val orderIndex: Int,
    )

    private fun resolveOrderedClips(
        activeClips: List<MirrorActiveClipInstance>,
        clipsById: Map<String, MirrorAnimationClip>,
    ): List<ResolvedClipEntry> {
        val list = ArrayList<ResolvedClipEntry>(activeClips.size)
        for ((idx, inst) in activeClips.withIndex()) {
            val clip = clipsById[inst.clipId] ?: continue
            list.add(
                ResolvedClipEntry(
                    clip = clip,
                    instance = inst,
                    effectiveLayer = inst.layerOverride ?: clip.layer,
                    effectivePriority = inst.priorityOverride ?: clip.priority,
                    orderIndex = idx,
                )
            )
        }
        return list.sortedWith(
            compareBy<ResolvedClipEntry> { it.effectiveLayer }
                .thenBy { it.effectivePriority }
                .thenBy { it.orderIndex }
                .thenBy { it.clip.clipId }
        )
    }

    private fun resolveLocalClipTime(
        clip: MirrorAnimationClip,
        instance: MirrorActiveClipInstance,
        timeMs: Long,
        phaseOffsetMs: Long,
        reduceMotion: Boolean,
    ): Long? {
        if (reduceMotion) {
            return clip.staticHeroMs.coerceIn(0L, clip.durationMs)
        }
        val rawElapsed = timeMs - instance.startTimeMs
        return when (clip.playbackMode) {
            MirrorPlaybackMode.ONE_SHOT -> {
                if (rawElapsed < 0L) return null
                if (rawElapsed >= clip.durationMs) {
                    if (instance.holdEndFrame) clip.durationMs else null
                } else {
                    rawElapsed
                }
            }
            MirrorPlaybackMode.LOOP -> {
                val shifted = rawElapsed + phaseOffsetMs
                val rem = shifted % clip.durationMs
                if (rem < 0L) rem + clip.durationMs else rem
            }
            MirrorPlaybackMode.PING_PONG -> {
                val cycle = clip.durationMs * 2L
                val shifted = rawElapsed + phaseOffsetMs
                val rem0 = shifted % cycle
                val rem = if (rem0 < 0L) rem0 + cycle else rem0
                if (rem <= clip.durationMs) rem else cycle - rem
            }
        }
    }

    private fun applyClipToAccumulators(
        clip: MirrorAnimationClip,
        localTimeMs: Long,
        weight: Double,
        accumulators: Map<String, BoneAccumulator>,
        slotOverrides: MutableMap<String, String>,
    ) {
        for (track in clip.boneTracks) {
            val acc = accumulators[track.boneId] ?: continue
            if (track.keyframes.isEmpty()) continue
            val sample = sampleKeyframes(track.keyframes, localTimeMs)
            acc.blend(track.property, sample, weight, clip.blendMode)
        }
        if (weight >= 0.5) {
            for (slotTrack in clip.slotOverrides) {
                if (slotTrack.keyframes.isEmpty()) continue
                val sorted = slotTrack.keyframes.sortedBy { it.timeMs }
                val activeKf = sorted.lastOrNull { it.timeMs <= localTimeMs } ?: continue
                val targetSlot = MirrorPolicy.resolveOverrideSlot(slotTrack.channel)
                if (activeKf.partId == null) {
                    slotOverrides.remove(targetSlot)
                } else {
                    slotOverrides[targetSlot] = activeKf.partId
                }
            }
        }
    }

    internal fun sampleKeyframes(keyframes: List<MirrorKeyframe>, localTimeMs: Long): Double {
        val sorted = keyframes.sortedBy { it.timeMs }
        val first = sorted.first()
        if (localTimeMs <= first.timeMs) return first.value
        val last = sorted.last()
        if (localTimeMs >= last.timeMs) return last.value

        var idx = 0
        while (idx + 1 < sorted.size && sorted[idx + 1].timeMs <= localTimeMs) {
            idx++
        }
        val k0 = sorted[idx]
        val k1 = sorted[idx + 1]
        val span = k1.timeMs - k0.timeMs
        if (span <= 0L) return k1.value
        val progress = (localTimeMs - k0.timeMs).toDouble() / span.toDouble()
        val eased = applyEasing(k1.easing, progress)
        return k0.value + (k1.value - k0.value) * eased
    }

    private fun computeForwardKinematics(
        orderedBones: List<Pair<MirrorBoneDefinition, Int>>,
        accumulators: Map<String, BoneAccumulator>,
    ): Map<String, MirrorEvaluatedBone> {
        val evaluated = LinkedHashMap<String, MirrorEvaluatedBone>(orderedBones.size)
        for ((bone, depth) in orderedBones) {
            val acc = accumulators.getValue(bone.boneId)
            val clampedOpacity = acc.opacity.coerceIn(0.0, 1.0)
            val localMatrix =
                MirrorTransform2D.aroundPivot(
                    pivot = bone.pivot,
                    dx = acc.tx,
                    dy = acc.ty,
                    rotationDeg = acc.rotationDeg,
                    scaleX = acc.scaleX,
                    scaleY = acc.scaleY,
                )
            val parent = bone.parentBoneId?.let(evaluated::get)
            val worldMatrix =
                if (parent == null) localMatrix else parent.worldTransform.multiply(localMatrix)
            val worldOpacity =
                if (parent == null) {
                    clampedOpacity
                } else {
                    (parent.worldOpacity * clampedOpacity).coerceIn(0.0, 1.0)
                }
            evaluated[bone.boneId] =
                MirrorEvaluatedBone(
                    boneId = bone.boneId,
                    parentBoneId = bone.parentBoneId,
                    depth = depth,
                    localTx = acc.tx,
                    localTy = acc.ty,
                    localRotationDeg = acc.rotationDeg,
                    localScaleX = acc.scaleX,
                    localScaleY = acc.scaleY,
                    localOpacity = clampedOpacity,
                    worldTransform = worldMatrix,
                    worldOpacity = worldOpacity,
                )
        }
        return evaluated
    }
}

private class BoneAccumulator {
    var tx: Double = 0.0
    var ty: Double = 0.0
    var rotationDeg: Double = 0.0
    var scaleX: Double = 1.0
    var scaleY: Double = 1.0
    var opacity: Double = 1.0

    fun blend(
        property: MirrorAnimProperty,
        target: Double,
        weight: Double,
        mode: MirrorBlendMode,
    ) {
        when (property) {
            MirrorAnimProperty.TX -> tx = blendAdditiveZero(tx, target, weight, mode)
            MirrorAnimProperty.TY -> ty = blendAdditiveZero(ty, target, weight, mode)
            MirrorAnimProperty.ROTATION_DEG ->
                rotationDeg = blendAdditiveZero(rotationDeg, target, weight, mode)
            MirrorAnimProperty.SCALE_X ->
                scaleX = blendMultiplicativeOne(scaleX, target, weight, mode)
            MirrorAnimProperty.SCALE_Y ->
                scaleY = blendMultiplicativeOne(scaleY, target, weight, mode)
            MirrorAnimProperty.OPACITY ->
                opacity = blendMultiplicativeOne(opacity, target, weight, mode)
        }
    }

    private fun blendAdditiveZero(
        current: Double,
        target: Double,
        w: Double,
        mode: MirrorBlendMode,
    ): Double =
        when (mode) {
            MirrorBlendMode.ADDITIVE -> current + w * target
            MirrorBlendMode.OVERRIDE -> current * (1.0 - w) + target * w
        }

    private fun blendMultiplicativeOne(
        current: Double,
        target: Double,
        w: Double,
        mode: MirrorBlendMode,
    ): Double =
        when (mode) {
            MirrorBlendMode.ADDITIVE -> current * (1.0 + w * (target - 1.0))
            MirrorBlendMode.OVERRIDE -> current * (1.0 - w) + target * w
        }
}
