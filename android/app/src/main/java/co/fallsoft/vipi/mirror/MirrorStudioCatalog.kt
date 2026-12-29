package co.fallsoft.vipi.mirror

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import co.fallsoft.vipi.R

/**
 * Single horizontal icon category bar for Floor `-1` `Your Look` (modeled on Snapchat Bitmoji,
 * Reddit Avatar, and Duolingo — zero stacked text-pill rows).
 */
enum class MirrorLookCategory(@StringRes val titleRes: Int) {
    YOU(R.string.mirror_tab_you),
    OUTFITS(R.string.mirror_tab_outfits),
    TOPS(R.string.mirror_tab_tops),
    EYEWEAR(R.string.mirror_slot_glasses),
    HATS(R.string.mirror_tab_hats),
    SHOES(R.string.mirror_tab_shoes),
    PROPS(R.string.mirror_slot_prop_hand),
    MOOD(R.string.mirror_tab_mood),
}

/**
 * Exact optical zoom crop in `256 × 340` full-body viewBox units so every 3-column wardrobe tile
 * renders the illustrated item directly on the user's character without touching
 * `MirrorAvatarCanvas`.
 */
enum class MirrorPreviewCropZone(
    val zoom: Float,
    val focusX: Float,
    val focusY: Float,
) {
    FULL_BODY(zoom = 1.06f, focusX = 128f, focusY = 174f),
    HAT(zoom = 2.35f, focusX = 128f, focusY = 86f),
    FACE(zoom = 2.55f, focusX = 128f, focusY = 112f),
    TORSO(zoom = 2.15f, focusX = 128f, focusY = 206f),
    LOWER_BODY(zoom = 2.45f, focusX = 128f, focusY = 274f),
    PROP(zoom = 2.25f, focusX = 148f, focusY = 206f),
    FEET(zoom = 3.10f, focusX = 128f, focusY = 296f);

    fun computeTranslationPx(
        containerWidthPx: Float,
        containerHeightPx: Float,
    ): Pair<Float, Float> {
        val unitPx = minOf(containerWidthPx / 256f, containerHeightPx / 340f)
        val tx = -zoom * (focusX - 128f) * unitPx
        val ty = -zoom * (focusY - 170f) * unitPx
        return tx to ty
    }
}

enum class MirrorTintChannel(
    val roleKey: String,
    @StringRes val labelRes: Int,
    val swatches: List<String>,
) {
    FUR_PRIMARY(
        "fur_primary",
        R.string.mirror_tint_fur_primary,
        listOf("#D96B43", "#4A3A47", "#C69C72", "#EAD7C7", "#DF9A57", "#FFF5EA", "#8D5B4C"),
    ),
    FUR_SECONDARY(
        "fur_secondary",
        R.string.mirror_tint_fur_secondary,
        listOf("#FFF3E4", "#FFFDF8", "#F6DB8D", "#D97E54", "#E8D5C4", "#F4BAAA"),
    ),
    ACCENT_PRIMARY(
        "accent_primary",
        R.string.mirror_tint_accent_primary,
        listOf("#873852", "#D95B5B", "#64334E", "#41523B", "#3B5B6D", "#A14A3F"),
    ),
    ACCENT_SECONDARY(
        "accent_secondary",
        R.string.mirror_tint_accent_secondary,
        listOf("#F6DB8D", "#FFF4E9", "#F4BAAA", "#E4D4E6", "#D8DCB4"),
    ),
}

internal data class MirrorWardrobeTileItem(
    val slot: String,
    val part: MirrorPartDefinition,
    val cropZone: MirrorPreviewCropZone,
)

/**
 * Pure domain taxonomy, 5-angle turntable stepper, 36-species × 7-family grouping, angle-variant
 * wardrobe deduplication (`__3q` / `__prof` / `__back`), optical crop zone resolver, and
 * deterministic look randomizer for Floor `-1` `Your Look`.
 */
internal object MirrorStudioCatalog {
    val ANGLE_VARIANT_SUFFIXES: List<String> = listOf("__3q", "__prof", "__back")

    val ORDERED_FAMILIES: List<MirrorSpeciesFamily> =
        listOf(
            MirrorSpeciesFamily.WOODLAND,
            MirrorSpeciesFamily.COMPANION,
            MirrorSpeciesFamily.BIRD,
            MirrorSpeciesFamily.AMPHIBIAN,
            MirrorSpeciesFamily.SEA_CREATURE,
            MirrorSpeciesFamily.DINOSAUR,
            MirrorSpeciesFamily.WILD_EXOTIC,
        )

    /**
     * Physically continuous 360-degree 6-stop turntable ring (`Front <-> 3/4 R <-> Profile R <->
     * Back <-> Profile L <-> 3/4 L`).
     */
    val TURNAROUND_RING: List<MirrorViewAngle> =
        listOf(
            MirrorViewAngle.FRONT,
            MirrorViewAngle.THREE_QUARTER_RIGHT,
            MirrorViewAngle.PROFILE_RIGHT,
            MirrorViewAngle.BACK,
            MirrorViewAngle.PROFILE_LEFT,
            MirrorViewAngle.THREE_QUARTER_LEFT,
        )

    val STUDIO_POSE_CLIPS: List<String> =
        listOf(
            "idle_alive",
            "wave_hi",
            "sip_coffee",
            "reading_book",
            "listening_music",
            "walking_stroll",
            "happy_hop",
            "celebrate",
            "stargaze",
            "idle_breathe",
        )

    private val FAMILY_HERO_LEADS: Map<MirrorSpeciesFamily, List<String>> =
        mapOf(
            MirrorSpeciesFamily.WOODLAND to
                listOf("red_fox", "cottontail_rabbit", "grizzly_bear", "hedgehog"),
            MirrorSpeciesFamily.COMPANION to listOf("shiba_inu", "corgi", "tuxedo_cat"),
            MirrorSpeciesFamily.BIRD to listOf("barn_owl", "raven", "emperor_penguin"),
            MirrorSpeciesFamily.AMPHIBIAN to listOf("tree_frog"),
            MirrorSpeciesFamily.SEA_CREATURE to listOf("octopus", "sea_otter", "axolotl"),
            MirrorSpeciesFamily.DINOSAUR to listOf("triceratops", "t_rex", "brachiosaurus"),
            MirrorSpeciesFamily.WILD_EXOTIC to listOf("red_panda", "capybara", "fennec_fox"),
        )

    val ALL_CUSTOMIZABLE_WARDROBE_SLOTS: List<String> =
        listOf(
            "headwear",
            "outfit_base",
            "outfit_outer",
            "scarf",
            "bottoms",
            "shoes",
            "glasses",
            "prop_hand",
        )

    /**
     * Filters out internal multi-angle geometry companion parts (`__3q`, `__prof`, `__back`) so the
     * visual wardrobe grid never displays duplicate angle-variant tiles.
     */
    fun isInternalAngleVariantPart(partId: String): Boolean = ANGLE_VARIANT_SUFFIXES.any { suffix ->
        partId.endsWith(suffix)
    }

    fun speciesInFamily(
        catalog: MirrorCatalog,
        family: MirrorSpeciesFamily,
    ): List<MirrorSpeciesProfile> {
        val matching = catalog.species.values.filter { it.family == family }
        val leads = FAMILY_HERO_LEADS[family].orEmpty()
        val byId = matching.associateBy { it.speciesId }
        val orderedLeads = leads.mapNotNull { byId[it] }
        val leadIds = orderedLeads.map { it.speciesId }.toSet()
        val remainder = matching.filter { it.speciesId !in leadIds }.sortedBy { it.displayName }
        return orderedLeads + remainder
    }

    fun stepTurnaroundAngle(current: MirrorViewAngle, stepDelta: Int): MirrorViewAngle {
        if (stepDelta == 0) return current
        val idx = TURNAROUND_RING.indexOf(current).let { if (it >= 0) it else 0 }
        val nextIdx = Math.floorMod(idx + stepDelta, TURNAROUND_RING.size)
        return TURNAROUND_RING[nextIdx]
    }

    fun slotsForCategory(category: MirrorLookCategory): List<String> =
        when (category) {
            MirrorLookCategory.YOU -> emptyList()
            MirrorLookCategory.OUTFITS -> listOf("outfit_outer", "scarf", "bottoms")
            MirrorLookCategory.TOPS -> listOf("outfit_base")
            MirrorLookCategory.EYEWEAR -> listOf("glasses")
            MirrorLookCategory.HATS -> listOf("headwear")
            MirrorLookCategory.SHOES -> listOf("shoes")
            MirrorLookCategory.PROPS -> listOf("prop_hand")
            MirrorLookCategory.MOOD -> emptyList()
        }

    fun cropZoneForSlot(slot: String): MirrorPreviewCropZone =
        when (slot) {
            "headwear" -> MirrorPreviewCropZone.HAT
            "glasses" -> MirrorPreviewCropZone.FACE
            "outfit_base",
            "outfit_outer",
            "scarf" -> MirrorPreviewCropZone.TORSO
            "bottoms" -> MirrorPreviewCropZone.LOWER_BODY
            "prop_hand" -> MirrorPreviewCropZone.PROP
            "shoes" -> MirrorPreviewCropZone.FEET
            else -> MirrorPreviewCropZone.FULL_BODY
        }

    fun isAnatomyDefaultPart(partId: String, slot: String, catalog: MirrorCatalog): Boolean {
        if (
            partId == "eyes_blink_line" ||
                partId == "eyes_default" ||
                partId == "brows_default" ||
                partId == "mouth_default" ||
                partId.startsWith("mouth_talk_") ||
                partId.startsWith("expr_")
        ) {
            return true
        }
        return catalog.species.keys.any { sid ->
            partId == "${slot}_$sid" || partId.startsWith("${slot}_${sid}_")
        }
    }

    fun wardrobePartsForSlot(
        catalog: MirrorCatalog,
        slot: String,
        speciesId: String,
    ): List<MirrorPartDefinition> =
        catalog.parts.values
            .filter { part ->
                part.slot == slot &&
                    !isInternalAngleVariantPart(part.partId) &&
                    !isAnatomyDefaultPart(part.partId, slot, catalog) &&
                    (part.speciesCompatibility.isEmpty() || speciesId in part.speciesCompatibility)
            }
            .sortedBy { it.name }

    fun wardrobeTilesForCategory(
        catalog: MirrorCatalog,
        category: MirrorLookCategory,
        speciesId: String,
    ): List<MirrorWardrobeTileItem> =
        slotsForCategory(category).flatMap { slot ->
            val zone = cropZoneForSlot(slot)
            wardrobePartsForSlot(catalog, slot, speciesId).map { part ->
                MirrorWardrobeTileItem(slot = slot, part = part, cropZone = zone)
            }
        }

    fun countCustomizableWardrobeItems(catalog: MirrorCatalog): Int =
        ALL_CUSTOMIZABLE_WARDROBE_SLOTS.sumOf { slot ->
            catalog.parts.values.count { part ->
                part.slot == slot &&
                    !isInternalAngleVariantPart(part.partId) &&
                    !isAnatomyDefaultPart(part.partId, slot, catalog)
            }
        }

    fun equippedPartForSlot(
        identity: MirrorIdentityDescriptor,
        slot: String,
        catalog: MirrorCatalog,
    ): String? {
        val explicit = identity.parts[slot]
        return when {
            explicit == MirrorPolicy.REMOVED_PART_SENTINEL -> null
            explicit != null -> explicit
            else ->
                catalog.species[identity.speciesId]?.defaultParts?.get(slot)?.takeUnless {
                    isAnatomyDefaultPart(it, slot, catalog)
                }
        }
    }

    fun hasRemovableSelection(
        identity: MirrorIdentityDescriptor,
        category: MirrorLookCategory,
        catalog: MirrorCatalog,
    ): Boolean =
        when (category) {
            MirrorLookCategory.YOU -> false
            MirrorLookCategory.MOOD -> activeExpression(identity) != null
            else ->
                slotsForCategory(category).any { slot ->
                    equippedPartForSlot(identity, slot, catalog) != null
                }
        }

    fun clearCategorySelection(
        current: MirrorIdentityDescriptor,
        category: MirrorLookCategory,
    ): MirrorIdentityDescriptor =
        when (category) {
            MirrorLookCategory.YOU -> current
            MirrorLookCategory.MOOD -> applyExpressionPreset(current, null)
            else ->
                slotsForCategory(category).fold(current) { acc, slot ->
                    updateDraftSlot(acc, slot, null)
                }
        }

    fun randomizeLook(
        current: MirrorIdentityDescriptor,
        catalog: MirrorCatalog,
        seed: Int,
    ): MirrorIdentityDescriptor {
        var state =
            (seed.toLong() and 0xFFFFFFFFL) * 0x9E3779B97F4A7C15uL.toLong() + 0x517CC1B727220A95L
        fun nextIndex(bound: Int): Int {
            if (bound <= 1) return 0
            state = state * 6364136223846793005L + 1442695040888963407L
            return ((state ushr 33).toInt() and Int.MAX_VALUE) % bound
        }

        val allSpecies = catalog.species.keys.sorted()
        if (allSpecies.isEmpty()) return current
        var pickedSpecies = allSpecies[nextIndex(allSpecies.size)]
        if (pickedSpecies == current.speciesId && allSpecies.size > 1) {
            pickedSpecies = allSpecies[(allSpecies.indexOf(pickedSpecies) + 1) % allSpecies.size]
        }

        var next = switchDraftSpecies(current, pickedSpecies)
        fun pickOptional(slot: String, equipChancePercent: Int) {
            val candidates = wardrobePartsForSlot(catalog, slot, pickedSpecies)
            if (candidates.isNotEmpty() && nextIndex(100) < equipChancePercent) {
                next = updateDraftSlot(next, slot, candidates[nextIndex(candidates.size)].partId)
            } else {
                next = updateDraftSlot(next, slot, null)
            }
        }
        pickOptional("outfit_base", 75)
        pickOptional("outfit_outer", 70)
        pickOptional("scarf", 30)
        pickOptional("bottoms", 60)
        pickOptional("shoes", 80)
        pickOptional("glasses", 55)
        pickOptional("headwear", 55)
        pickOptional("prop_hand", 50)

        val accents = MirrorTintChannel.ACCENT_PRIMARY.swatches
        val nextTints = mapOf("accent_primary" to accents[nextIndex(accents.size)])
        return next.copy(tints = nextTints)
    }

    fun activeExpression(identity: MirrorIdentityDescriptor): MirrorExpression? =
        MirrorExpression.entries.firstOrNull { expr ->
            expr.slotOverrides().all { (slot, partId) -> identity.parts[slot] == partId }
        }

    fun applyExpressionPreset(
        current: MirrorIdentityDescriptor,
        expression: MirrorExpression?,
    ): MirrorIdentityDescriptor {
        val nextParts = LinkedHashMap(current.parts)
        if (expression == null) {
            nextParts.remove("eyes")
            nextParts.remove("eyebrows")
            nextParts.remove("mouth")
        } else {
            nextParts.putAll(expression.slotOverrides())
        }
        return current.copy(parts = nextParts)
    }

    @StringRes
    fun familyTitleRes(family: MirrorSpeciesFamily): Int =
        when (family) {
            MirrorSpeciesFamily.WOODLAND -> R.string.mirror_family_woodland
            MirrorSpeciesFamily.COMPANION -> R.string.mirror_family_companion
            MirrorSpeciesFamily.BIRD -> R.string.mirror_family_bird
            MirrorSpeciesFamily.AMPHIBIAN -> R.string.mirror_family_amphibian
            MirrorSpeciesFamily.SEA_CREATURE -> R.string.mirror_family_sea_creature
            MirrorSpeciesFamily.DINOSAUR -> R.string.mirror_family_dinosaur
            MirrorSpeciesFamily.WILD_EXOTIC -> R.string.mirror_family_wild_exotic
        }

    @StringRes
    fun expressionTitleRes(expression: MirrorExpression): Int =
        when (expression) {
            MirrorExpression.CALM_WARM -> R.string.mirror_expr_calm_warm
            MirrorExpression.JOYFUL_SMILE -> R.string.mirror_expr_joyful_smile
            MirrorExpression.LAUGHING_CRINKLE -> R.string.mirror_expr_laughing_crinkle
            MirrorExpression.CURIOUS_TILT -> R.string.mirror_expr_curious_tilt
            MirrorExpression.SLEEPY_COZY -> R.string.mirror_clip_alone_time_sleepy
            MirrorExpression.FOCUSED_READING -> R.string.mirror_expr_focused_reading
            MirrorExpression.SURPRISED_OH -> R.string.mirror_expr_surprised_oh
            MirrorExpression.SHY_BLUSH -> R.string.mirror_expr_shy_blush
            MirrorExpression.DETERMINED -> R.string.mirror_expr_determined
            MirrorExpression.PLAYFUL_WINK -> R.string.mirror_expr_playful_wink
        }

    @StringRes
    fun clipLabelRes(clipId: String): Int =
        when (clipId) {
            "idle_alive" -> R.string.mirror_clip_idle_alive
            "wave_hi",
            "wave_hello" -> R.string.mirror_clip_wave_hello
            "sip_coffee",
            "morning_coffee" -> R.string.mirror_clip_morning_coffee
            "reading_book" -> R.string.mirror_clip_reading_book
            "listening_music",
            "listening_vinyl" -> R.string.mirror_clip_listening_music
            "walking_stroll" -> R.string.mirror_clip_walking_stroll
            "happy_hop",
            "tickle_bounce" -> R.string.mirror_clip_happy_hop
            "celebrate" -> R.string.mirror_clip_celebrate
            "stargaze",
            "alone_time_sleepy" -> R.string.mirror_clip_stargaze
            "idle_breathe" -> R.string.mirror_clip_idle_breathe
            "walkie_talk" -> R.string.mirror_clip_walkie_talk
            else -> R.string.mirror_clip_idle_alive
        }
}

internal fun switchDraftSpecies(
    current: MirrorIdentityDescriptor,
    nextSpeciesId: String,
): MirrorIdentityDescriptor {
    if (current.speciesId == nextSpeciesId) return current
    val preservedSlots =
        setOf(
            "headwear",
            "outfit_base",
            "outfit_outer",
            "scarf",
            "bottoms",
            "shoes",
            "glasses",
            "prop_hand",
            "aura_back",
        )
    val keptParts =
        current.parts.filter { (slot, partId) ->
            slot in preservedSlots && !partId.startsWith("${slot}_${current.speciesId}")
        }
    return current.copy(speciesId = nextSpeciesId, parts = keptParts)
}

internal fun updateDraftSlot(
    current: MirrorIdentityDescriptor,
    slot: String,
    partId: String?,
): MirrorIdentityDescriptor {
    val nextParts = LinkedHashMap(current.parts)
    if (partId == null) {
        nextParts[slot] = MirrorPolicy.REMOVED_PART_SENTINEL
    } else {
        nextParts[slot] = partId
    }
    return current.copy(parts = nextParts)
}

@Composable
internal fun resolveSpeciesDisplayName(speciesId: String, catalog: MirrorCatalog): String =
    when (speciesId) {
        "red_fox" -> stringResource(R.string.mirror_species_red_fox)
        "moon_bear" -> stringResource(R.string.mirror_species_moon_bear)
        "calico_cat" -> stringResource(R.string.mirror_species_calico_cat)
        "barn_owl" -> stringResource(R.string.mirror_species_barn_owl)
        "lop_rabbit" -> stringResource(R.string.mirror_species_lop_rabbit)
        "shiba_inu" -> stringResource(R.string.mirror_species_shiba_inu)
        else -> catalog.species[speciesId]?.displayName ?: speciesId
    }
