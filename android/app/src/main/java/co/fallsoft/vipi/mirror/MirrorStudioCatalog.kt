package co.fallsoft.vipi.mirror

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import co.fallsoft.vipi.R

enum class MirrorWardrobeTab(@StringRes val titleRes: Int) {
    HEADWEAR(R.string.mirror_tab_headwear),
    TOPS(R.string.mirror_tab_tops),
    OUTERWEAR(R.string.mirror_tab_outerwear),
    BOTTOMS(R.string.mirror_tab_bottoms),
    FOOTWEAR(R.string.mirror_tab_footwear),
    EYEWEAR(R.string.mirror_slot_glasses),
    PROPS(R.string.mirror_slot_prop_hand),
    EXPRESSION(R.string.mirror_tab_expression),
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
    BG(
        "bg",
        R.string.mirror_tint_bg,
        listOf("slot:0", "slot:1", "slot:2", "slot:3"),
    ),
}

internal data class MirrorSlotGroupSpec(
    val slot: String,
    @StringRes val headingRes: Int?,
    val allowNone: Boolean,
)

/**
 * Pure domain taxonomy, 5-angle turntable stepper, 36-species × 7-family grouping, and 38-item
 * zero-stroke wardrobe slot resolver for Floor `-1` `MirrorStudioSheet`.
 */
internal object MirrorStudioCatalog {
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
     * Physically continuous 360-degree 5-stop turntable ring (`3/4 L <-> Front <-> 3/4 R <->
     * Profile <-> Back`).
     */
    val TURNAROUND_RING: List<MirrorViewAngle> =
        listOf(
            MirrorViewAngle.THREE_QUARTER_LEFT,
            MirrorViewAngle.FRONT,
            MirrorViewAngle.THREE_QUARTER_RIGHT,
            MirrorViewAngle.PROFILE_RIGHT,
            MirrorViewAngle.BACK,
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
        val idx = TURNAROUND_RING.indexOf(current).let { if (it >= 0) it else 1 }
        val nextIdx = Math.floorMod(idx + stepDelta, TURNAROUND_RING.size)
        return TURNAROUND_RING[nextIdx]
    }

    fun slotGroupsForTab(tab: MirrorWardrobeTab): List<MirrorSlotGroupSpec> =
        when (tab) {
            MirrorWardrobeTab.HEADWEAR -> listOf(MirrorSlotGroupSpec("headwear", null, true))
            MirrorWardrobeTab.TOPS -> listOf(MirrorSlotGroupSpec("outfit_base", null, true))
            MirrorWardrobeTab.OUTERWEAR ->
                listOf(
                    MirrorSlotGroupSpec("outfit_outer", null, true),
                    MirrorSlotGroupSpec("scarf", R.string.mirror_slot_scarf, true),
                )
            MirrorWardrobeTab.BOTTOMS -> listOf(MirrorSlotGroupSpec("bottoms", null, true))
            MirrorWardrobeTab.FOOTWEAR -> listOf(MirrorSlotGroupSpec("shoes", null, true))
            MirrorWardrobeTab.EYEWEAR -> listOf(MirrorSlotGroupSpec("glasses", null, true))
            MirrorWardrobeTab.PROPS -> listOf(MirrorSlotGroupSpec("prop_hand", null, true))
            MirrorWardrobeTab.EXPRESSION -> emptyList()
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
                    !isAnatomyDefaultPart(part.partId, slot, catalog) &&
                    (part.speciesCompatibility.isEmpty() || speciesId in part.speciesCompatibility)
            }
            .sortedBy { it.name }

    fun countCustomizableWardrobeItems(catalog: MirrorCatalog): Int =
        ALL_CUSTOMIZABLE_WARDROBE_SLOTS.sumOf { slot ->
            catalog.parts.values.count { part ->
                part.slot == slot && !isAnatomyDefaultPart(part.partId, slot, catalog)
            }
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
    fun angleTitleRes(angle: MirrorViewAngle): Int =
        when (angle) {
            MirrorViewAngle.THREE_QUARTER_LEFT -> R.string.mirror_angle_three_quarter_left
            MirrorViewAngle.FRONT -> R.string.mirror_angle_front
            MirrorViewAngle.THREE_QUARTER_RIGHT -> R.string.mirror_angle_three_quarter_right
            MirrorViewAngle.PROFILE_RIGHT -> R.string.mirror_angle_profile
            MirrorViewAngle.BACK -> R.string.mirror_angle_back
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
