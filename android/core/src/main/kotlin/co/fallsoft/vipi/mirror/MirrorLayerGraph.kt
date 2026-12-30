package co.fallsoft.vipi.mirror

/**
 * Dimension 1 — Open, Extensible Z-Band-Indexed Layer Scene Graph (`MirrorLayerGraph`).
 *
 * Resolves species defaults, user customizations, animation rig slot overrides, unknown-slot /
 * missing-part graceful fallbacks, active clip masks (`crop_top_hair`, etc.), Guava & Ink palette
 * tints, and deterministic Z-band sorting inside the canonical `256×256` coordinate space.
 */
object MirrorLayerGraph {
    fun resolveSurfacePresentation(
        identity: MirrorIdentityDescriptor?,
        surface: MirrorRenderSurface,
        hasProfilePhoto: Boolean,
    ): MirrorSurfacePresentation {
        if (identity == null) {
            return if (hasProfilePhoto) {
                MirrorSurfacePresentation.PROFILE_PHOTO
            } else {
                MirrorSurfacePresentation.MONOGRAM_FALLBACK
            }
        }
        if (surface == MirrorRenderSurface.MIRROR_STUDIO) {
            return MirrorSurfacePresentation.VECTOR_AVATAR
        }
        return when (identity.mode) {
            MirrorIdentityMode.AVATAR -> MirrorSurfacePresentation.VECTOR_AVATAR
            MirrorIdentityMode.PHOTO ->
                if (hasProfilePhoto) {
                    MirrorSurfacePresentation.PROFILE_PHOTO
                } else {
                    MirrorSurfacePresentation.MONOGRAM_FALLBACK
                }
            MirrorIdentityMode.HYBRID ->
                when (surface) {
                    MirrorRenderSurface.CHAT_LIST,
                    MirrorRenderSurface.CALL_HEADER ->
                        if (hasProfilePhoto) {
                            MirrorSurfacePresentation.PROFILE_PHOTO
                        } else {
                            MirrorSurfacePresentation.VECTOR_AVATAR
                        }
                    MirrorRenderSurface.HORIZON,
                    MirrorRenderSurface.VIPITOWN,
                    MirrorRenderSurface.RITUAL_BROADCAST,
                    MirrorRenderSurface.REACTION_STICKER,
                    MirrorRenderSurface.PARTY_GAME,
                    MirrorRenderSurface.MIRROR_STUDIO -> MirrorSurfacePresentation.VECTOR_AVATAR
                }
        }
    }

    fun compileScene(
        identity: MirrorIdentityDescriptor,
        catalog: MirrorCatalog,
        appearance: MirrorAppearance = MirrorAppearance.LIGHT,
        activeClips: List<MirrorActiveClipInstance> = emptyList(),
        customBones: List<MirrorBoneDefinition> = emptyList(),
        timeMs: Long = 0L,
        reduceMotion: Boolean = false,
        framing: MirrorFraming = MirrorFraming.PORTRAIT,
        viewAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
    ): MirrorCompiledScene {
        val species =
            catalog.species[identity.speciesId]
                ?: return failedScene(
                    identity,
                    appearance,
                    "unknown_species",
                    framing = framing,
                    viewAngle = viewAngle,
                )

        val effectiveCatalog = applySpeciesBonePivots(catalog, species)
        val rig =
            MirrorAnimationRig.evaluateRig(
                identity = identity,
                catalog = effectiveCatalog,
                customBones = customBones,
                activeClips = activeClips,
                timeMs = timeMs,
                reduceMotion = reduceMotion,
            )
        if (!rig.valid) {
            return failedScene(
                identity,
                appearance,
                rig.errorReason ?: "invalid_rig",
                rig,
                framing = framing,
                viewAngle = viewAngle,
            )
        }

        val angleSel = resolveAngleSelection(species, viewAngle)
        val mergedSlots =
            mergeSlotSelections(
                angleSel.baseSlots,
                identity,
                rig.slotPartOverrides,
                angleSel.resolvedAngle,
            )
        val selection =
            resolvePartsForSlots(
                mergedSlots,
                identity.fallbacks,
                effectiveCatalog,
                species,
                angleSel.resolvedAngle,
                angleSel.baseSlots,
            )
        if (selection.hardError != null) {
            return failedScene(
                identity,
                appearance,
                selection.hardError,
                rig,
                framing = framing,
                viewAngle = viewAngle,
            )
        }

        val tintPalette = buildTintPalette(species, identity, appearance)
        val maskResolution = resolveActiveClipMasks(selection.equipped, effectiveCatalog.clipMasks)
        if (maskResolution.errorReason != null) {
            return failedScene(
                identity,
                appearance,
                maskResolution.errorReason,
                rig,
                framing = framing,
                viewAngle = viewAngle,
            )
        }

        val hiddenBones = resolveHiddenBones(rig.slotPartOverrides)
        val compiledLayers =
            buildCompiledLayers(
                equipped = selection.equipped,
                parsedByPartId = selection.parsedPathsByPartId,
                tintPalette = tintPalette,
                rig = rig,
                masksBySlot = maskResolution.masksByTargetSlot,
                hiddenBones = hiddenBones,
            )
        val vb = resolveViewBox(effectiveCatalog, species, framing)

        return MirrorCompiledScene(
            valid = true,
            errorReason = null,
            speciesId = identity.speciesId,
            mode = identity.mode,
            appearance = appearance,
            layers = compiledLayers,
            activeClipMaskIds = maskResolution.activeMaskIds,
            degradedSlots = selection.degradedSlots,
            usedFallbackSlots = selection.usedFallbackSlots,
            rig = rig,
            framing = framing,
            viewBoxWidth = vb.first,
            viewBoxHeight = vb.second,
            portraitCrop = species.portraitCrop,
            appliedSpeciesFitSlots = selection.appliedSpeciesFits,
            viewAngle = viewAngle,
            resolvedViewAngle = angleSel.resolvedAngle,
            mirrorHorizontal = angleSel.mirrorHorizontal,
            usedAngleFallback = angleSel.usedFallback,
        )
    }

    private data class AngleSelection(
        val baseSlots: Map<String, String>,
        val resolvedAngle: MirrorViewAngle,
        val mirrorHorizontal: Boolean,
        val usedFallback: Boolean,
    )

    private fun resolveHiddenBones(overrides: Map<String, String>): Set<String> =
        linkedSetOf("arm_l", "arm_r", "leg_l", "leg_r", "foot_l", "foot_r").filterTo(
            LinkedHashSet()
        ) {
            overrides[it] == MirrorPolicy.REMOVED_PART_SENTINEL
        }

    private fun resolveAngleSelection(
        species: MirrorSpeciesProfile,
        viewAngle: MirrorViewAngle,
    ): AngleSelection {
        val effAngle = viewAngle.effectiveAngle()
        val angleParts =
            if (effAngle == MirrorViewAngle.FRONT) {
                null
            } else {
                species.defaultPartsByAngle[effAngle.wireName]
            }
        val usedAngleFallback = effAngle != MirrorViewAngle.FRONT && angleParts == null
        val resolvedAngle = if (usedAngleFallback) MirrorViewAngle.FRONT else effAngle
        val mirrorHorizontal = !usedAngleFallback && viewAngle.isMirroredHorizontal
        val baseSlots = angleParts ?: species.defaultParts
        return AngleSelection(baseSlots, resolvedAngle, mirrorHorizontal, usedAngleFallback)
    }

    private fun applySpeciesBonePivots(
        catalog: MirrorCatalog,
        species: MirrorSpeciesProfile,
    ): MirrorCatalog =
        if (species.bonePivots.isEmpty()) {
            catalog
        } else {
            catalog.copy(
                skeleton =
                    catalog.skeleton.map { bone ->
                        species.bonePivots[bone.boneId]?.let { overridePivot ->
                            bone.copy(pivot = overridePivot)
                        } ?: bone
                    }
            )
        }

    private fun resolveViewBox(
        catalog: MirrorCatalog,
        species: MirrorSpeciesProfile,
        framing: MirrorFraming,
    ): Pair<Double, Double> =
        if (framing == MirrorFraming.FULL_BODY && species.fullBody) {
            catalog.fullBodyViewBox
                ?: (MirrorPolicy.FULL_BODY_VIEWBOX_WIDTH to MirrorPolicy.FULL_BODY_VIEWBOX_HEIGHT)
        } else {
            MirrorPolicy.VIEWBOX_SIZE to MirrorPolicy.VIEWBOX_SIZE
        }

    private val BACK_SUPPRESSED_RIG_SLOTS: Set<String> =
        setOf("eyes", "eyebrows", "mouth", "nose_muzzle", "glasses")
    private val ANGLED_FACIAL_SLOTS: Set<String> = setOf("eyes", "eyebrows", "mouth")

    private fun mergeSlotSelections(
        baseSlots: Map<String, String>,
        identity: MirrorIdentityDescriptor,
        rigOverrides: Map<String, String>,
        resolvedAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
    ): Map<String, String> {
        val merged = LinkedHashMap<String, String>()
        for ((slot, partId) in baseSlots) {
            merged[slot] = partId
        }
        for ((slot, partId) in identity.parts) {
            if (partId == MirrorPolicy.REMOVED_PART_SENTINEL) {
                merged.remove(slot)
            } else {
                merged[slot] = partId
            }
        }
        for ((slot, partId) in rigOverrides) {
            if (resolvedAngle == MirrorViewAngle.BACK && slot in BACK_SUPPRESSED_RIG_SLOTS) {
                continue
            }
            if (resolvedAngle != MirrorViewAngle.FRONT && slot in ANGLED_FACIAL_SLOTS) {
                val baseId = baseSlots[slot]
                if (baseId != null && (baseId.endsWith("_3q") || baseId.endsWith("_prof"))) {
                    continue
                }
            }
            if (partId == MirrorPolicy.REMOVED_PART_SENTINEL) {
                merged.remove(slot)
            } else {
                merged[slot] = partId
            }
        }
        return merged
    }

    private data class ResolvedPartEntry(
        val slot: String,
        val part: MirrorPartDefinition,
        val activePaths: List<MirrorVectorPrimitive>,
        val effectiveBoneId: String,
        val effectiveZ: Int,
        val effectiveClipMaskIds: List<String>,
        val fitTransform: MirrorTransform2D?,
    )

    private data class SlotPartSelection(
        val equipped: List<ResolvedPartEntry>,
        val parsedPathsByPartId: Map<String, List<List<MirrorPathCommand>>>,
        val degradedSlots: List<String>,
        val usedFallbackSlots: Map<String, String>,
        val appliedSpeciesFits: Map<String, String>,
        val hardError: String?,
    )

    private fun resolveAngleVariantPart(
        catalog: MirrorCatalog,
        slot: String,
        requestedPartId: String,
        resolvedAngle: MirrorViewAngle,
    ): MirrorPartDefinition? {
        val suffix =
            when (resolvedAngle) {
                MirrorViewAngle.THREE_QUARTER_RIGHT -> "__3q"
                MirrorViewAngle.PROFILE_RIGHT -> "__prof"
                MirrorViewAngle.BACK -> "__back"
                else -> ""
            }
        if (suffix.isEmpty() || requestedPartId.endsWith(suffix)) return null
        return catalog.parts["$requestedPartId$suffix"]?.takeIf { it.slot == slot }
    }

    private val AQUATIC_OR_WINGED_CLASSES: Set<String> =
        setOf("cetacean", "cephalopod", "amphibian", "reptile", "seabird", "bird")

    private val AQUATIC_WAVE_FRAME_PATHS: Map<String, String> =
        mapOf(
            "pose_wave_0" to "M 155 170 C 175 164 191 173 191 167 C 187 185 181 199 155 190 Z",
            "pose_wave_1" to "M 155 170 C 175 164 191 173 201 151 C 197 169 181 199 155 190 Z",
            "pose_wave_2" to "M 155 170 C 175 164 191 173 192 148 C 188 166 181 199 155 190 Z",
            "pose_wave_3" to "M 155 170 C 175 164 191 173 204 153 C 200 171 181 199 155 190 Z",
            "pose_wave_4" to "M 155 170 C 175 164 191 173 195 161 C 191 179 181 199 155 190 Z",
        )

    private val AQUATIC_WAVE_GRAD_END_Y: Map<String, Double> =
        mapOf(
            "pose_wave_0" to 175.0,
            "pose_wave_1" to 159.0,
            "pose_wave_2" to 156.0,
            "pose_wave_3" to 161.0,
            "pose_wave_4" to 169.0,
        )

    private val TAN_WAVE_REMAP: Map<String, String> =
        mapOf(
            "#DFC49C" to "fur_primary:+0.18",
            "#C4A276" to "fur_primary",
            "#A48056" to "fur_primary:-0.20",
            "#4B343E" to "fur_primary:-0.28",
            "#E8A4A0" to "fur_secondary",
        )

    private fun remapTanRole(rawRef: String?): String? {
        if (rawRef == null) return null
        return TAN_WAVE_REMAP[rawRef.uppercase(java.util.Locale.ROOT)] ?: rawRef
    }

    private fun resolveWaveFallbackPaths(
        candidate: MirrorPartDefinition,
        species: MirrorSpeciesProfile,
    ): List<MirrorVectorPrimitive>? {
        val partId = candidate.partId
        val pathD = AQUATIC_WAVE_FRAME_PATHS[partId] ?: return null
        val isAquaticOrWinged =
            species.family == MirrorSpeciesFamily.SEA_CREATURE ||
                species.family == MirrorSpeciesFamily.BIRD ||
                species.speciesClass in AQUATIC_OR_WINGED_CLASSES
        if (isAquaticOrWinged) {
            val endX =
                when (partId) {
                    "pose_wave_1" -> 195.0
                    "pose_wave_2" -> 186.0
                    "pose_wave_3" -> 198.0
                    "pose_wave_4" -> 189.0
                    else -> 185.0
                }
            val endY = AQUATIC_WAVE_GRAD_END_Y[partId] ?: 175.0
            return listOf(
                MirrorVectorPrimitive(
                    d = pathD,
                    fillGradient =
                        MirrorGradientSpec(
                            kind = MirrorGradientKind.LINEAR,
                            x0 = 157.0,
                            y0 = 174.0,
                            x1 = endX,
                            y1 = endY,
                            stops =
                                listOf(
                                    MirrorGradientStop(0.0, "fur_primary:+0.18"),
                                    MirrorGradientStop(0.5, "fur_primary"),
                                    MirrorGradientStop(1.0, "fur_primary:-0.20"),
                                ),
                        ),
                )
            )
        }
        return candidate.paths.map { prim ->
            prim.copy(
                fillRole = remapTanRole(prim.fillRole),
                strokeRole = remapTanRole(prim.strokeRole),
                fillGradient =
                    prim.fillGradient?.let { grad ->
                        grad.copy(
                            stops =
                                grad.stops.map { stop ->
                                    stop.copy(
                                        colorRef = remapTanRole(stop.colorRef) ?: stop.colorRef
                                    )
                                }
                        )
                    },
            )
        }
    }

    private fun resolvePartsForSlots(
        mergedSlots: Map<String, String>,
        fallbacks: Map<String, String>,
        catalog: MirrorCatalog,
        species: MirrorSpeciesProfile,
        resolvedAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
        angleBaseSlots: Map<String, String> = emptyMap(),
    ): SlotPartSelection {
        val speciesId = species.speciesId
        val equipped = ArrayList<ResolvedPartEntry>()
        val parsedByPart = LinkedHashMap<String, List<List<MirrorPathCommand>>>()
        val degraded = ArrayList<String>()
        val usedFallbacks = LinkedHashMap<String, String>()
        val appliedFits = LinkedHashMap<String, String>()

        for ((slot, requestedPartId) in mergedSlots) {
            if (!MirrorPolicy.isValidOpenSlotName(slot)) {
                degraded.add(slot)
                continue
            }
            val angleVariant =
                resolveAngleVariantPart(catalog, slot, requestedPartId, resolvedAngle)
            var candidate = angleVariant ?: catalog.parts[requestedPartId]
            if (candidate == null) {
                val fbId = fallbacks[slot]
                val fbPart = if (fbId != null) catalog.parts[fbId] else null
                if (fbPart != null && fbPart.slot == slot) {
                    candidate = fbPart
                    usedFallbacks[slot] = fbPart.partId
                } else {
                    degraded.add(slot)
                    continue
                }
            }
            if (candidate.slot != slot) {
                return SlotPartSelection(
                    emptyList(),
                    emptyMap(),
                    emptyList(),
                    emptyMap(),
                    emptyMap(),
                    "slot_mismatch_for_part",
                )
            }
            val angleFitKey = "$speciesId@${resolvedAngle.wireName}"
            val fit = candidate.speciesFits[angleFitKey] ?: candidate.speciesFits[speciesId]
            if (fit != null) {
                appliedFits[slot] = speciesId
                if (fit.hidden) continue
            }
            val waveFallback =
                if (fit == null) resolveWaveFallbackPaths(candidate, species) else null
            val effectivePaths = fit?.paths ?: waveFallback ?: candidate.paths
            if (
                isEmptyAngleDefaultPlaceholder(
                    resolvedAngle,
                    effectivePaths,
                    angleBaseSlots,
                    slot,
                    candidate.partId,
                )
            ) {
                continue
            }
            val effectiveBoneId = fit?.boneId ?: candidate.boneId
            val effectiveZ = candidate.effectiveZ(fit?.zOffset)
            val effectiveMasks = fit?.clipMaskIds ?: candidate.clipMaskIds
            val effectiveCandidate =
                if (fit != null || waveFallback != null) {
                    candidate.copy(
                        paths = effectivePaths,
                        boneId = effectiveBoneId,
                        clipMaskIds = effectiveMasks,
                    )
                } else {
                    candidate
                }
            val fitTransform = buildFitTransform(candidate, fit)
            val sandbox = MirrorPathSandbox.validatePart(effectiveCandidate)
            if (!sandbox.valid) {
                return SlotPartSelection(
                    emptyList(),
                    emptyMap(),
                    emptyList(),
                    emptyMap(),
                    emptyMap(),
                    sandbox.errorReason ?: "invalid_part",
                )
            }
            equipped.add(
                ResolvedPartEntry(
                    slot = slot,
                    part = effectiveCandidate,
                    activePaths = effectivePaths,
                    effectiveBoneId = effectiveBoneId,
                    effectiveZ = effectiveZ,
                    effectiveClipMaskIds = effectiveMasks,
                    fitTransform = fitTransform,
                )
            )
            parsedByPart[candidate.partId] = sandbox.parsedPaths
        }
        return SlotPartSelection(
            equipped = equipped,
            parsedPathsByPartId = parsedByPart,
            degradedSlots = degraded.sorted(),
            usedFallbackSlots = usedFallbacks,
            appliedSpeciesFits = appliedFits,
            hardError = null,
        )
    }

    private fun isEmptyAngleDefaultPlaceholder(
        resolvedAngle: MirrorViewAngle,
        effectivePaths: List<MirrorVectorPrimitive>,
        angleBaseSlots: Map<String, String>,
        slot: String,
        partId: String,
    ): Boolean =
        resolvedAngle != MirrorViewAngle.FRONT &&
            effectivePaths.isEmpty() &&
            angleBaseSlots[slot] == partId

    private fun buildFitTransform(
        candidate: MirrorPartDefinition,
        fit: MirrorSpeciesFit?,
    ): MirrorTransform2D? {
        if (fit == null) return null
        val isIdentity =
            fit.tx == 0.0 &&
                fit.ty == 0.0 &&
                fit.scaleX == 1.0 &&
                fit.scaleY == 1.0 &&
                fit.rotationDeg == 0.0
        if (isIdentity) return null
        return MirrorTransform2D.aroundPivot(
            pivot = candidate.anchorPoint,
            dx = fit.tx,
            dy = fit.ty,
            rotationDeg = fit.rotationDeg,
            scaleX = fit.scaleX,
            scaleY = fit.scaleY,
        )
    }

    private data class MaskResolution(
        val activeMaskIds: List<String>,
        val masksByTargetSlot: Map<String, List<MirrorResolvedClipMask>>,
        val errorReason: String?,
    )

    private fun resolveActiveClipMasks(
        equipped: List<ResolvedPartEntry>,
        clipMasks: Map<String, MirrorClipMaskDefinition>,
    ): MaskResolution {
        val requestedIds = LinkedHashSet<String>()
        for (entry in equipped) {
            for (id in entry.effectiveClipMaskIds) requestedIds.add(id)
        }
        if (requestedIds.isEmpty()) {
            return MaskResolution(emptyList(), emptyMap(), null)
        }
        val activeIds = ArrayList<String>()
        val bySlot = LinkedHashMap<String, MutableList<MirrorResolvedClipMask>>()
        for (maskId in requestedIds.sorted()) {
            val def = clipMasks[maskId] ?: continue
            val parsed = MirrorPathSandbox.parsePathData(def.clipPathD)
            if (!parsed.valid) {
                return MaskResolution(
                    emptyList(),
                    emptyMap(),
                    parsed.errorReason ?: "invalid_clip_mask_path",
                )
            }
            activeIds.add(maskId)
            val resolved = MirrorResolvedClipMask(maskId = maskId, commands = parsed.commands)
            for (targetSlot in def.targetSlots) {
                bySlot.getOrPut(targetSlot) { ArrayList() }.add(resolved)
            }
        }
        return MaskResolution(activeIds, bySlot, null)
    }

    private fun buildTintPalette(
        species: MirrorSpeciesProfile,
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
    ): Map<String, String> {
        val palette = LinkedHashMap<String, String>()
        palette["fur_primary"] = "#D96B43"
        palette["fur_secondary"] = "#FFF4E9"
        palette["inner_ear"] = "#F4BAAA"
        palette["eye"] = "#352233"
        palette["accent_primary"] =
            when (appearance) {
                MirrorAppearance.INCREASED_CONTRAST_LIGHT ->
                    MirrorGuavaPalette.HIGH_CONTRAST_LIGHT_ACTION
                MirrorAppearance.LIGHT,
                MirrorAppearance.DARK,
                MirrorAppearance.INCREASED_CONTRAST_DARK -> MirrorGuavaPalette.LIGHT_ACTION
            }
        palette["accent_secondary"] = MirrorGuavaPalette.PRACTICE_GOLD_LIGHT
        palette["line_ink"] = MirrorGuavaPalette.defaultLineInk(appearance)
        palette["bg"] = MirrorGuavaPalette.resolveBackgroundSlotHex(0, appearance)

        for ((role, rawColor) in species.defaultTints) {
            resolveColorToken(role, rawColor, appearance)?.let { palette[role] = it }
        }
        if (
            appearance == MirrorAppearance.INCREASED_CONTRAST_LIGHT ||
                appearance == MirrorAppearance.INCREASED_CONTRAST_DARK
        ) {
            palette["line_ink"] = MirrorGuavaPalette.HIGH_CONTRAST_LIGHT_INK
        }
        for ((role, rawColor) in identity.tints) {
            resolveColorToken(role, rawColor, appearance)?.let { palette[role] = it }
        }
        return palette
    }

    private fun resolveColorToken(
        role: String,
        rawToken: String,
        appearance: MirrorAppearance,
    ): String? {
        val trimmed = rawToken.trim()
        if (role == "bg" && trimmed.startsWith("slot:")) {
            val idx = trimmed.removePrefix("slot:").toIntOrNull() ?: return null
            return MirrorGuavaPalette.resolveBackgroundSlotHex(idx, appearance)
        }
        return MirrorGuavaPalette.normalizeHexColor(trimmed)
    }

    private fun buildCompiledLayers(
        equipped: List<ResolvedPartEntry>,
        parsedByPartId: Map<String, List<List<MirrorPathCommand>>>,
        tintPalette: Map<String, String>,
        rig: MirrorRigEvaluationResult,
        masksBySlot: Map<String, List<MirrorResolvedClipMask>>,
        hiddenBones: Set<String> = emptySet(),
    ): List<MirrorCompiledLayer> {
        val sorted =
            equipped.sortedWith(
                compareBy<ResolvedPartEntry> { it.effectiveZ }
                    .thenBy { it.slot }
                    .thenBy { it.part.partId }
            )
        val layers = ArrayList<MirrorCompiledLayer>(sorted.size)
        for (entry in sorted) {
            val part = entry.part
            val parsedPaths = parsedByPartId[part.partId].orEmpty()
            val slotMasks = masksBySlot[entry.slot].orEmpty()
            // Group consecutive primitives by effective boneId so sleeves/pant legs/shoes swing
            // independently!
            var groupBone = ""
            var groupPrims = ArrayList<MirrorResolvedPrimitive>()

            fun flushGroup() {
                if (groupPrims.isEmpty()) return
                val bone = rig.bones[groupBone] ?: rig.bones["root"]
                val baseTransform = bone?.worldTransform ?: MirrorTransform2D.IDENTITY
                val worldTransform =
                    entry.fitTransform?.let { baseTransform.multiply(it) } ?: baseTransform
                val worldOpacity = bone?.worldOpacity ?: 1.0
                layers.add(
                    MirrorCompiledLayer(
                        slot = entry.slot,
                        partId = part.partId,
                        effectiveZ = entry.effectiveZ,
                        boneId = groupBone,
                        anchorPoint = part.anchorPoint,
                        worldTransform = worldTransform,
                        worldOpacity = worldOpacity,
                        appliedClipMasks = slotMasks,
                        primitives = groupPrims,
                    )
                )
            }

            for ((idx, prim) in entry.activePaths.withIndex()) {
                val primBone = prim.boneId ?: entry.effectiveBoneId
                if (primBone in hiddenBones) continue
                val bone = rig.bones[primBone] ?: rig.bones["root"]
                val worldOpacity = bone?.worldOpacity ?: 1.0
                if (groupPrims.isNotEmpty() && primBone != groupBone) {
                    flushGroup()
                    groupPrims = ArrayList()
                }
                groupBone = primBone
                groupPrims.add(
                    resolvePrimitive(
                        prim,
                        parsedPaths[idx],
                        part.tintRoles,
                        tintPalette,
                        worldOpacity,
                    )
                )
            }
            flushGroup()
        }
        return layers
    }

    private fun resolvePrimitive(
        prim: MirrorVectorPrimitive,
        commands: List<MirrorPathCommand>,
        tintRoles: Map<String, String>,
        tintPalette: Map<String, String>,
        worldOpacity: Double,
    ): MirrorResolvedPrimitive =
        MirrorResolvedPrimitive(
            commands = commands,
            fillHex = resolvePaintHex(prim.fillRole, tintRoles, tintPalette),
            strokeHex = resolvePaintHex(prim.strokeRole, tintRoles, tintPalette),
            strokeWidth = prim.strokeWidth,
            fillRule = prim.fillRule,
            lineCap = prim.lineCap,
            opacity = (prim.opacity * worldOpacity).coerceIn(0.0, 1.0),
            fillGradient =
                prim.fillGradient?.let { grad ->
                    MirrorResolvedGradient(
                        kind = grad.kind,
                        x0 = grad.x0,
                        y0 = grad.y0,
                        x1 = grad.x1,
                        y1 = grad.y1,
                        radius = grad.radius,
                        stops =
                            grad.stops.map { stop ->
                                MirrorResolvedGradientStop(
                                    offset = stop.offset,
                                    hex =
                                        resolvePaintHex(stop.colorRef, tintRoles, tintPalette)
                                            ?: MirrorGuavaPalette.LIGHT_INK,
                                    opacity =
                                        (stop.opacity * prim.opacity * worldOpacity).coerceIn(
                                            0.0,
                                            1.0,
                                        ),
                                )
                            },
                    )
                },
            shadow =
                prim.shadow?.let { sh ->
                    MirrorResolvedShadow(
                        dx = sh.dx,
                        dy = sh.dy,
                        blur = sh.blur,
                        hex =
                            resolvePaintHex(sh.colorRef, tintRoles, tintPalette)
                                ?: MirrorGuavaPalette.LIGHT_INK,
                        opacity = (sh.opacity * prim.opacity * worldOpacity).coerceIn(0.0, 1.0),
                    )
                },
        )

    private fun resolvePaintHex(
        paintRef: String?,
        partTintRoles: Map<String, String>,
        tintPalette: Map<String, String>,
    ): String? {
        if (paintRef == null) return null
        val (baseRef, shift) = MirrorPathSandbox.splitPaintShift(paintRef)
        val baseHex =
            MirrorGuavaPalette.normalizeHexColor(baseRef)
                ?: run {
                    val mapped = partTintRoles[baseRef] ?: baseRef
                    MirrorGuavaPalette.normalizeHexColor(mapped)
                        ?: tintPalette[mapped]
                        ?: MirrorGuavaPalette.LIGHT_INK
                }
        return if (shift == null) baseHex else shiftPaintTemperature(baseHex, shift)
    }

    /**
     * Deterministic watercolor color-temperature shift: positive values warm toward cream paper
     * (`#FFF7EC`), negative values deepen toward warm plum-espresso ink (`#2E1C26`).
     */
    internal fun shiftPaintTemperature(baseHex: String, shift: Double): String {
        val rgb = baseHex.substring(1).toInt(16)
        val r = ((rgb shr 16) and 0xFF).toDouble()
        val g = ((rgb shr 8) and 0xFF).toDouble()
        val b = (rgb and 0xFF).toDouble()
        val t = kotlin.math.abs(shift).coerceIn(0.0, 0.85)
        val (tr, tg, tb) =
            if (shift >= 0.0) Triple(255.0, 247.0, 236.0) else Triple(46.0, 28.0, 38.0)
        val nr = kotlin.math.floor(r + (tr - r) * t + 0.5).toInt().coerceIn(0, 255)
        val ng = kotlin.math.floor(g + (tg - g) * t + 0.5).toInt().coerceIn(0, 255)
        val nb = kotlin.math.floor(b + (tb - b) * t + 0.5).toInt().coerceIn(0, 255)
        return String.format(java.util.Locale.ROOT, "#%02X%02X%02X", nr, ng, nb)
    }

    private fun failedScene(
        identity: MirrorIdentityDescriptor,
        appearance: MirrorAppearance,
        reason: String,
        rig: MirrorRigEvaluationResult =
            MirrorRigEvaluationResult(
                valid = false,
                errorReason = reason,
                reduceMotionApplied = false,
                evaluatedAtMs = 0L,
                phaseOffsetsByClip = emptyMap(),
                bones = emptyMap(),
                slotPartOverrides = emptyMap(),
            ),
        framing: MirrorFraming = MirrorFraming.PORTRAIT,
        viewAngle: MirrorViewAngle = MirrorViewAngle.FRONT,
    ): MirrorCompiledScene =
        MirrorCompiledScene(
            valid = false,
            errorReason = reason,
            speciesId = identity.speciesId,
            mode = identity.mode,
            appearance = appearance,
            layers = emptyList(),
            activeClipMaskIds = emptyList(),
            degradedSlots = emptyList(),
            usedFallbackSlots = emptyMap(),
            rig = rig,
            framing = framing,
            viewAngle = viewAngle,
            resolvedViewAngle = viewAngle.effectiveAngle(),
            mirrorHorizontal = viewAngle.isMirroredHorizontal,
        )
}
