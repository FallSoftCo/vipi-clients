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
    ): MirrorCompiledScene {
        val species =
            catalog.species[identity.speciesId]
                ?: return failedScene(identity, appearance, "unknown_species")

        val rig =
            MirrorAnimationRig.evaluateRig(
                identity = identity,
                catalog = catalog,
                customBones = customBones,
                activeClips = activeClips,
                timeMs = timeMs,
                reduceMotion = reduceMotion,
            )
        if (!rig.valid) {
            return MirrorCompiledScene(
                valid = false,
                errorReason = rig.errorReason,
                speciesId = identity.speciesId,
                mode = identity.mode,
                appearance = appearance,
                layers = emptyList(),
                activeClipMaskIds = emptyList(),
                degradedSlots = emptyList(),
                usedFallbackSlots = emptyMap(),
                rig = rig,
            )
        }

        val resolvedSlots = mergeSlotSelections(species, identity, rig.slotPartOverrides)
        val selection = resolvePartsForSlots(resolvedSlots, identity.fallbacks, catalog)
        if (selection.hardError != null) {
            return failedScene(identity, appearance, selection.hardError, rig)
        }

        val tintPalette = buildTintPalette(species, identity, appearance)
        val maskResolution = resolveActiveClipMasks(selection.equipped, catalog.clipMasks)
        if (maskResolution.errorReason != null) {
            return failedScene(identity, appearance, maskResolution.errorReason, rig)
        }

        val compiledLayers =
            buildCompiledLayers(
                equipped = selection.equipped,
                parsedByPartId = selection.parsedPathsByPartId,
                tintPalette = tintPalette,
                rig = rig,
                masksBySlot = maskResolution.masksByTargetSlot,
            )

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
        )
    }

    private fun mergeSlotSelections(
        species: MirrorSpeciesProfile,
        identity: MirrorIdentityDescriptor,
        rigOverrides: Map<String, String>,
    ): Map<String, String> {
        val merged = LinkedHashMap<String, String>()
        for ((slot, partId) in species.defaultParts) {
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
            if (partId == MirrorPolicy.REMOVED_PART_SENTINEL) {
                merged.remove(slot)
            } else {
                merged[slot] = partId
            }
        }
        return merged
    }

    private data class SlotPartSelection(
        val equipped: List<Pair<String, MirrorPartDefinition>>,
        val parsedPathsByPartId: Map<String, List<List<MirrorPathCommand>>>,
        val degradedSlots: List<String>,
        val usedFallbackSlots: Map<String, String>,
        val hardError: String?,
    )

    private fun resolvePartsForSlots(
        mergedSlots: Map<String, String>,
        fallbacks: Map<String, String>,
        catalog: MirrorCatalog,
    ): SlotPartSelection {
        val equipped = ArrayList<Pair<String, MirrorPartDefinition>>()
        val parsedByPart = LinkedHashMap<String, List<List<MirrorPathCommand>>>()
        val degraded = ArrayList<String>()
        val usedFallbacks = LinkedHashMap<String, String>()

        for ((slot, requestedPartId) in mergedSlots) {
            if (!MirrorPolicy.isValidOpenSlotName(slot)) {
                degraded.add(slot)
                continue
            }
            var candidate = catalog.parts[requestedPartId]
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
                    "slot_mismatch_for_part",
                )
            }
            val sandbox = MirrorPathSandbox.validatePart(candidate)
            if (!sandbox.valid) {
                return SlotPartSelection(
                    emptyList(),
                    emptyMap(),
                    emptyList(),
                    emptyMap(),
                    sandbox.errorReason ?: "invalid_part",
                )
            }
            equipped.add(slot to candidate)
            parsedByPart[candidate.partId] = sandbox.parsedPaths
        }
        return SlotPartSelection(
            equipped = equipped,
            parsedPathsByPartId = parsedByPart,
            degradedSlots = degraded.sorted(),
            usedFallbackSlots = usedFallbacks,
            hardError = null,
        )
    }

    private data class MaskResolution(
        val activeMaskIds: List<String>,
        val masksByTargetSlot: Map<String, List<MirrorResolvedClipMask>>,
        val errorReason: String?,
    )

    private fun resolveActiveClipMasks(
        equipped: List<Pair<String, MirrorPartDefinition>>,
        clipMasks: Map<String, MirrorClipMaskDefinition>,
    ): MaskResolution {
        val requestedIds = LinkedHashSet<String>()
        for ((_, part) in equipped) {
            for (id in part.clipMaskIds) requestedIds.add(id)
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
        equipped: List<Pair<String, MirrorPartDefinition>>,
        parsedByPartId: Map<String, List<List<MirrorPathCommand>>>,
        tintPalette: Map<String, String>,
        rig: MirrorRigEvaluationResult,
        masksBySlot: Map<String, List<MirrorResolvedClipMask>>,
    ): List<MirrorCompiledLayer> {
        val sorted =
            equipped.sortedWith(
                compareBy<Pair<String, MirrorPartDefinition>> { it.second.effectiveZ() }
                    .thenBy { it.first }
                    .thenBy { it.second.partId }
            )
        return sorted.map { (slot, part) ->
            val bone = rig.bones[part.boneId] ?: rig.bones["root"]
            val worldTransform = bone?.worldTransform ?: MirrorTransform2D.IDENTITY
            val worldOpacity = bone?.worldOpacity ?: 1.0
            val parsedPaths = parsedByPartId[part.partId].orEmpty()
            val resolvedPrimitives =
                part.paths.mapIndexed { idx, prim ->
                    MirrorResolvedPrimitive(
                        commands = parsedPaths[idx],
                        fillHex = resolvePaintHex(prim.fillRole, part.tintRoles, tintPalette),
                        strokeHex = resolvePaintHex(prim.strokeRole, part.tintRoles, tintPalette),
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
                                                    resolvePaintHex(
                                                        stop.colorRef,
                                                        part.tintRoles,
                                                        tintPalette,
                                                    ) ?: MirrorGuavaPalette.LIGHT_INK,
                                                opacity =
                                                    (stop.opacity * prim.opacity * worldOpacity)
                                                        .coerceIn(0.0, 1.0),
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
                                        resolvePaintHex(sh.colorRef, part.tintRoles, tintPalette)
                                            ?: MirrorGuavaPalette.LIGHT_INK,
                                    opacity =
                                        (sh.opacity * prim.opacity * worldOpacity).coerceIn(
                                            0.0,
                                            1.0,
                                        ),
                                )
                            },
                    )
                }
            MirrorCompiledLayer(
                slot = slot,
                partId = part.partId,
                effectiveZ = part.effectiveZ(),
                boneId = part.boneId,
                anchorPoint = part.anchorPoint,
                worldTransform = worldTransform,
                worldOpacity = worldOpacity,
                appliedClipMasks = masksBySlot[slot].orEmpty(),
                primitives = resolvedPrimitives,
            )
        }
    }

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
        )
}
