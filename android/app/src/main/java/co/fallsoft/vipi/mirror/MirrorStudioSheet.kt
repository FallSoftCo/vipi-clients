package co.fallsoft.vipi.mirror

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette

enum class MirrorWardrobeTab(@StringRes val titleRes: Int) {
    HEADWEAR(R.string.mirror_tab_headwear),
    TOPS(R.string.mirror_tab_tops),
    ACCESSORIES(R.string.mirror_tab_accessories),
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

private val STUDIO_SPECIES_ORDER: List<String> =
    listOf("red_fox", "moon_bear", "calico_cat", "barn_owl", "lop_rabbit", "shiba_inu")

private val STUDIO_POSE_CLIPS: List<String> =
    listOf(
        "idle_alive",
        "wave_hello",
        "morning_coffee",
        "listening_vinyl",
        "alone_time_sleepy",
        "walkie_talk",
    )

/**
 * Floor `-1` Guava & Ink `Mirror` Studio editor sheet.
 *
 * Provides live 60fps vector character customization across all 6 starter humanoid animals, layered
 * wardrobe slots (`Headwear`, `Tops`, `Accessories`, `Expression`), multi-channel Guava & Ink tint
 * swatches, 3-way `Avatar | Photo | Hybrid` surface presentation toggle, 1-tap `.vipiavatarpack`
 * SHA-256 gift export + `Try On Gift` preview modal, edge-safe close/return isolation, full
 * TalkBack descriptions, and RTL mirroring.
 */
@Composable
fun MirrorStudioSheet(
    vault: MirrorLocalVault,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    profilePhoto: ImageBitmap? = null,
    incomingGiftPackJson: String? = null,
    onExportGiftPack: ((ExportedMirrorGiftPack) -> Unit)? = null,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val vaultState by vault.stateFlow.collectAsState()
    val catalog = remember(vaultState.installedPackIds) { vault.currentCatalog() }

    var draft by
        remember(vaultState.activeIdentity) {
            mutableStateOf(vaultState.activeIdentity ?: vault.loadOrDefaultIdentity())
        }
    var previewClipId by rememberSaveable { mutableStateOf("idle_alive") }
    var bounceNonce by remember { mutableIntStateOf(0) }
    var selectedTab by rememberSaveable { mutableStateOf(MirrorWardrobeTab.HEADWEAR) }
    var selectedTintChannel by rememberSaveable { mutableStateOf(MirrorTintChannel.ACCENT_PRIMARY) }
    var bannerNotice by remember { mutableStateOf<String?>(null) }
    var giftSheetPackJson by remember(incomingGiftPackJson) { mutableStateOf(incomingGiftPackJson) }

    val activeClips =
        remember(previewClipId, bounceNonce, motionEnabled) {
            buildStudioActiveClips(previewClipId, bounceNonce, motionEnabled)
        }

    Surface(color = palette.canvas, modifier = modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            MirrorStudioTopBar(
                onClose = onClose,
                onSave = {
                    draft = vault.saveActiveIdentity(draft)
                    VipiHaptics.sendCommit(view)
                    bannerNotice = context.getString(R.string.mirror_saved_notice)
                },
            )

            bannerNotice?.let { notice -> MirrorNoticeBanner(notice) }

            MirrorHeroStageCard(
                draft = draft,
                catalog = catalog,
                activeClips = activeClips,
                previewClipId = previewClipId,
                profilePhoto = profilePhoto,
                motionEnabled = motionEnabled,
                onStageTap = {
                    if (motionEnabled) {
                        bounceNonce += 1
                        VipiHaptics.selectionTick(view)
                    }
                },
                onSelectClip = { clipId ->
                    previewClipId = clipId
                    VipiHaptics.selectionTick(view)
                },
            )

            MirrorIdentityModeSection(
                selectedMode = draft.mode,
                onSelectMode = { mode ->
                    draft = draft.copy(mode = mode)
                    VipiHaptics.selectionTick(view)
                },
            )

            MirrorSpeciesSection(
                selectedSpeciesId = draft.speciesId,
                catalog = catalog,
                onSelectSpecies = { nextSpecies ->
                    draft = switchDraftSpecies(draft, nextSpecies)
                    VipiHaptics.selectionTick(view)
                },
            )

            MirrorWardrobeSection(
                draft = draft,
                catalog = catalog,
                selectedTab = selectedTab,
                onSelectTab = { selectedTab = it },
                onEquipPart = { slot, partIdOrNull ->
                    draft = updateDraftSlot(draft, slot, partIdOrNull)
                    VipiHaptics.selectionTick(view)
                },
            )

            MirrorTintPaletteSection(
                draft = draft,
                selectedChannel = selectedTintChannel,
                onSelectChannel = { selectedTintChannel = it },
                onSelectTint = { role, token ->
                    draft = draft.copy(tints = draft.tints + (role to token))
                    VipiHaptics.selectionTick(view)
                },
                onResetTints = {
                    draft = draft.copy(tints = emptyMap())
                    VipiHaptics.selectionTick(view)
                },
            )

            MirrorGiftActionsBar(
                onExportGift = {
                    val speciesTitle = context.getString(speciesLabelRes(draft.speciesId))
                    val exported =
                        vault.exportFullAvatarGiftPack(
                            identity = draft,
                            title = speciesTitle,
                            previewClipId = previewClipId,
                        )
                    giftSheetPackJson = exported.canonicalJson
                    onExportGiftPack?.invoke(exported)
                    VipiHaptics.sendCommit(view)
                    bannerNotice =
                        context.getString(
                            R.string.mirror_gift_exported_notice,
                            exported.packFile.name,
                        )
                },
                onOpenTryOn = {
                    if (giftSheetPackJson == null) {
                        val exported =
                            vault.exportFullAvatarGiftPack(
                                identity = draft,
                                title = context.getString(speciesLabelRes(draft.speciesId)),
                                previewClipId = previewClipId,
                            )
                        giftSheetPackJson = exported.canonicalJson
                    }
                    VipiHaptics.selectionTick(view)
                },
            )
            Spacer(Modifier.height(12.dp))
        }
    }

    giftSheetPackJson?.let { rawPack ->
        MirrorGiftTryOnDialog(
            rawPackJson = rawPack,
            baseCatalog = catalog,
            onDismiss = { giftSheetPackJson = null },
            onPreviewOnStage = { giftedIdentity ->
                draft = giftedIdentity
                giftSheetPackJson = null
                VipiHaptics.selectionTick(view)
            },
            onWearNow = {
                val res = vault.wearAvatarGiftPack(rawPack)
                val wornEnv = res.envelope
                if (res.valid && wornEnv != null) {
                    draft = vault.loadOrDefaultIdentity()
                    bannerNotice =
                        context.getString(R.string.mirror_gift_applied_notice, wornEnv.title)
                    VipiHaptics.sendCommit(view)
                } else {
                    bannerNotice = context.getString(R.string.mirror_gift_invalid_notice)
                }
                giftSheetPackJson = null
            },
        )
    }
}

private fun buildStudioActiveClips(
    previewClipId: String,
    bounceNonce: Int,
    motionEnabled: Boolean,
): List<MirrorActiveClipInstance> {
    val clips = ArrayList<MirrorActiveClipInstance>(3)
    if (previewClipId == "walkie_talk") {
        clips.add(MirrorActiveClipInstance(clipId = "idle_alive", weight = 1.0))
        clips.add(MirrorActiveClipInstance(clipId = "walkie_talk", weight = 1.0))
    } else {
        clips.add(MirrorActiveClipInstance(clipId = previewClipId, weight = 1.0))
    }
    if (bounceNonce > 0 && motionEnabled) {
        clips.add(MirrorActiveClipInstance(clipId = "tickle_bounce", startTimeMs = 0L))
    }
    return clips
}

internal fun switchDraftSpecies(
    current: MirrorIdentityDescriptor,
    nextSpeciesId: String,
): MirrorIdentityDescriptor {
    if (current.speciesId == nextSpeciesId) return current
    val preservedSlots = setOf("headwear", "outfit_base", "glasses", "prop_hand", "aura_back")
    val keptParts = current.parts.filterKeys { it in preservedSlots }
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
private fun MirrorStudioTopBar(onClose: () -> Unit, onSave: () -> Unit) {
    val palette = vipiPalette()
    val backLabel = stringResource(R.string.mirror_studio_back_action)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = backLabel,
                tint = palette.ink,
            )
        }
        Column(modifier = Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(
                text = stringResource(R.string.mirror_studio_title),
                color = palette.ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = stringResource(R.string.mirror_studio_subtitle),
                color = palette.secondary,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Button(
            onClick = onSave,
            shape = RoundedCornerShape(14.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.action,
                    contentColor = palette.onAction,
                ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Text(
                text = stringResource(R.string.mirror_save_action),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MirrorNoticeBanner(text: String) {
    val palette = vipiPalette()
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.practiceFill)
                .border(1.dp, palette.separator, RoundedCornerShape(14.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(text = text, color = palette.practiceInk, fontSize = 14.sp)
    }
}

@Composable
private fun MirrorHeroStageCard(
    draft: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    activeClips: List<MirrorActiveClipInstance>,
    previewClipId: String,
    profilePhoto: ImageBitmap?,
    motionEnabled: Boolean,
    onStageTap: () -> Unit,
    onSelectClip: (String) -> Unit,
) {
    val palette = vipiPalette()
    val speciesName = stringResource(speciesLabelRes(draft.speciesId))
    val poseName = stringResource(clipLabelRes(previewClipId))
    val stageDescription =
        stringResource(R.string.mirror_studio_stage_description, speciesName, poseName)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(palette.surface)
                .border(1.dp, palette.separator, RoundedCornerShape(24.dp))
                // Isolate 2D canvas drags on the Mirror stage so dragging never fights parent
                // horizontal floor gestures.
                .pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ -> change.consume() }
                }
                .padding(vertical = 18.dp, horizontal = 14.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(228.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = onStageTap),
        ) {
            MirrorAvatarCanvas(
                identity = draft,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                activeClips = activeClips,
                reduceMotion = !motionEnabled,
                profilePhoto = profilePhoto,
                contentDescription = stageDescription,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (!motionEnabled) {
            Text(
                text = stringResource(R.string.mirror_reduce_motion_badge),
                color = palette.secondary,
                fontSize = 12.sp,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            for (clipId in STUDIO_POSE_CLIPS) {
                val isSelected = clipId == previewClipId
                MirrorSelectablePill(
                    label = stringResource(clipLabelRes(clipId)),
                    selected = isSelected,
                    onClick = { onSelectClip(clipId) },
                )
            }
        }
    }
}

@Composable
private fun MirrorIdentityModeSection(
    selectedMode: MirrorIdentityMode,
    onSelectMode: (MirrorIdentityMode) -> Unit,
) {
    val palette = vipiPalette()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.mirror_mode_section_title),
            color = palette.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for (mode in MirrorIdentityMode.entries) {
                val label =
                    when (mode) {
                        MirrorIdentityMode.AVATAR -> stringResource(R.string.mirror_mode_avatar)
                        MirrorIdentityMode.PHOTO -> stringResource(R.string.mirror_mode_photo)
                        MirrorIdentityMode.HYBRID -> stringResource(R.string.mirror_mode_hybrid)
                    }
                val isSelected = mode == selectedMode
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) palette.action else palette.surface)
                            .border(
                                1.dp,
                                if (isSelected) palette.action else palette.separator,
                                RoundedCornerShape(14.dp),
                            )
                            .semantics {
                                this.selected = isSelected
                                this.role = Role.RadioButton
                            }
                            .clickable { onSelectMode(mode) }
                            .padding(vertical = 11.dp, horizontal = 8.dp),
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) palette.onAction else palette.ink,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val hintRes =
            when (selectedMode) {
                MirrorIdentityMode.AVATAR -> R.string.mirror_mode_avatar_hint
                MirrorIdentityMode.PHOTO -> R.string.mirror_mode_photo_hint
                MirrorIdentityMode.HYBRID -> R.string.mirror_mode_hybrid_hint
            }
        Text(text = stringResource(hintRes), color = palette.secondary, fontSize = 13.sp)
    }
}

@Composable
private fun MirrorSpeciesSection(
    selectedSpeciesId: String,
    catalog: MirrorCatalog,
    onSelectSpecies: (String) -> Unit,
) {
    val palette = vipiPalette()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.mirror_species_section_title),
            color = palette.ink,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            val orderedIds =
                STUDIO_SPECIES_ORDER.filter { it in catalog.species } +
                    (catalog.species.keys - STUDIO_SPECIES_ORDER.toSet())
            for (speciesId in orderedIds) {
                val isSelected = speciesId == selectedSpeciesId
                val label = stringResource(speciesLabelRes(speciesId))
                val previewIdentity =
                    remember(speciesId) {
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            mode = MirrorIdentityMode.AVATAR,
                            speciesId = speciesId,
                        )
                    }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier =
                        Modifier.width(96.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (isSelected) palette.outgoing else palette.surface)
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) palette.action else palette.separator,
                                shape = RoundedCornerShape(18.dp),
                            )
                            .semantics {
                                this.selected = isSelected
                                this.role = Role.RadioButton
                            }
                            .clickable { onSelectSpecies(speciesId) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                ) {
                    MirrorAvatarCanvas(
                        identity = previewIdentity,
                        catalog = catalog,
                        surface = MirrorRenderSurface.MIRROR_STUDIO,
                        activeClips = emptyList(),
                        reduceMotion = true,
                        showHybridCornerBadge = false,
                        modifier = Modifier.size(52.dp),
                    )
                    Text(
                        text = label,
                        color = if (isSelected) palette.outgoingInk else palette.ink,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MirrorWardrobeSection(
    draft: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    selectedTab: MirrorWardrobeTab,
    onSelectTab: (MirrorWardrobeTab) -> Unit,
    onEquipPart: (String, String?) -> Unit,
) {
    val palette = vipiPalette()
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surface)
                .border(1.dp, palette.separator, RoundedCornerShape(20.dp))
                .padding(14.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            for (tab in MirrorWardrobeTab.entries) {
                MirrorSelectablePill(
                    label = stringResource(tab.titleRes),
                    selected = tab == selectedTab,
                    role = Role.Tab,
                    onClick = { onSelectTab(tab) },
                )
            }
        }

        val slotGroups: List<Triple<String, Int?, Boolean>> =
            when (selectedTab) {
                MirrorWardrobeTab.HEADWEAR -> listOf(Triple("headwear", null, true))
                MirrorWardrobeTab.TOPS -> listOf(Triple("outfit_base", null, false))
                MirrorWardrobeTab.ACCESSORIES ->
                    listOf(
                        Triple("glasses", R.string.mirror_slot_glasses, true),
                        Triple("prop_hand", R.string.mirror_slot_prop_hand, true),
                        Triple("aura_back", R.string.mirror_slot_aura_back, true),
                    )
                MirrorWardrobeTab.EXPRESSION ->
                    listOf(
                        Triple("eyes", R.string.mirror_slot_eyes, false),
                        Triple("eyebrows", R.string.mirror_slot_eyebrows, false),
                        Triple("mouth", R.string.mirror_slot_mouth, false),
                    )
            }

        val speciesDefaults = catalog.species[draft.speciesId]?.defaultParts.orEmpty()
        for ((slot, headingRes, allowNone) in slotGroups) {
            if (headingRes != null) {
                Text(
                    text = stringResource(headingRes),
                    color = palette.secondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            val currentPartId =
                when (val explicit = draft.parts[slot]) {
                    MirrorPolicy.REMOVED_PART_SENTINEL -> null
                    null -> speciesDefaults[slot]
                    else -> explicit
                }
            val partsForSlot =
                catalog.parts.values.filter { part ->
                    part.slot == slot &&
                        part.partId != "eyes_blink_line" &&
                        !part.partId.startsWith("mouth_talk_") &&
                        (part.speciesCompatibility.isEmpty() ||
                            draft.speciesId in part.speciesCompatibility)
                }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (allowNone) {
                    MirrorSelectablePill(
                        label = stringResource(R.string.mirror_part_none),
                        selected = currentPartId == null,
                        onClick = { onEquipPart(slot, null) },
                    )
                }
                for (part in partsForSlot) {
                    val label = localizedPartName(part)
                    MirrorSelectablePill(
                        label = label,
                        selected = currentPartId == part.partId,
                        onClick = { onEquipPart(slot, part.partId) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MirrorTintPaletteSection(
    draft: MirrorIdentityDescriptor,
    selectedChannel: MirrorTintChannel,
    onSelectChannel: (MirrorTintChannel) -> Unit,
    onSelectTint: (String, String) -> Unit,
    onResetTints: () -> Unit,
) {
    val palette = vipiPalette()
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(palette.surface)
                .border(1.dp, palette.separator, RoundedCornerShape(20.dp))
                .padding(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.mirror_tints_section_title),
                color = palette.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (draft.tints.isNotEmpty()) {
                TextButton(onClick = onResetTints) {
                    Text(
                        text = stringResource(R.string.mirror_tint_reset),
                        color = palette.action,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            for (channel in MirrorTintChannel.entries) {
                MirrorSelectablePill(
                    label = stringResource(channel.labelRes),
                    selected = channel == selectedChannel,
                    onClick = { onSelectChannel(channel) },
                )
            }
        }
        val channelName = stringResource(selectedChannel.labelRes)
        val activeToken = draft.tints[selectedChannel.roleKey]
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            for (swatchToken in selectedChannel.swatches) {
                val resolvedHex =
                    if (swatchToken.startsWith("slot:")) {
                        val idx = swatchToken.removePrefix("slot:").toIntOrNull() ?: 0
                        MirrorGuavaPalette.resolveBackgroundSlotHex(idx, MirrorAppearance.LIGHT)
                    } else {
                        swatchToken
                    }
                val swatchColor =
                    MirrorVectorGraphics.parseComposeColor(resolvedHex) ?: palette.subdued
                val isSelected = activeToken.equals(swatchToken, ignoreCase = true)
                val desc = stringResource(R.string.mirror_swatch_a11y, channelName, swatchToken)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .background(swatchColor, CircleShape)
                            .border(
                                width = if (isSelected) 3.dp else 1.dp,
                                color = if (isSelected) palette.action else palette.outline,
                                shape = CircleShape,
                            )
                            .semantics {
                                this.contentDescription = desc
                                this.selected = isSelected
                                this.role = Role.RadioButton
                            }
                            .clickable { onSelectTint(selectedChannel.roleKey, swatchToken) },
                ) {
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = palette.ink,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MirrorGiftActionsBar(onExportGift: () -> Unit, onOpenTryOn: () -> Unit) {
    val palette = vipiPalette()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = onExportGift,
            shape = RoundedCornerShape(16.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.action,
                    contentColor = palette.onAction,
                ),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.CardGiftcard, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.mirror_export_gift_action),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        OutlinedButton(
            onClick = onOpenTryOn,
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Redeem, contentDescription = null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.mirror_try_on_gift_action),
                color = palette.action,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MirrorGiftTryOnDialog(
    rawPackJson: String,
    baseCatalog: MirrorCatalog,
    onDismiss: () -> Unit,
    onPreviewOnStage: (MirrorIdentityDescriptor) -> Unit,
    onWearNow: () -> Unit,
) {
    val palette = vipiPalette()
    val validation =
        remember(rawPackJson) { MirrorPackCodec.validateAndDecodePackJson(rawPackJson) }
    val envelope = validation.envelope
    val previewCatalog =
        remember(baseCatalog, envelope) {
            if (envelope != null) baseCatalog.mergingPack(envelope) else baseCatalog
        }
    val previewIdentity =
        envelope?.giftedIdentity ?: MirrorIdentityDescriptor(revision = 1L, speciesId = "red_fox")

    Dialog(onDismissRequest = onDismiss) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier =
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.separator, RoundedCornerShape(24.dp))
                    .padding(20.dp),
        ) {
            Text(
                text = stringResource(R.string.mirror_gift_sheet_title),
                color = palette.ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.mirror_gift_sheet_subtitle),
                color = palette.secondary,
                fontSize = 13.sp,
            )
            if (validation.valid && envelope != null) {
                MirrorAvatarCanvas(
                    identity = previewIdentity,
                    catalog = previewCatalog,
                    surface = MirrorRenderSurface.MIRROR_STUDIO,
                    activeClips =
                        listOf(
                            MirrorActiveClipInstance(
                                clipId = envelope.previewClipId ?: "wave_hello"
                            )
                        ),
                    modifier = Modifier.size(168.dp),
                )
                Text(
                    text = envelope.title,
                    color = palette.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Button(
                    onClick = onWearNow,
                    shape = RoundedCornerShape(14.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.action,
                            contentColor = palette.onAction,
                        ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.mirror_gift_wear_now_action))
                }
                OutlinedButton(
                    onClick = { onPreviewOnStage(previewIdentity) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.mirror_gift_try_on_only_action),
                        color = palette.action,
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.mirror_gift_invalid_notice),
                    color = palette.failed,
                    fontSize = 14.sp,
                )
            }
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.mirror_gift_close_action), color = palette.ink)
            }
        }
    }
}

@Composable
private fun MirrorSelectablePill(
    label: String,
    selected: Boolean,
    role: Role = Role.RadioButton,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.clip(RoundedCornerShape(999.dp))
                .background(if (selected) palette.action else palette.canvas)
                .border(
                    width = 1.dp,
                    color = if (selected) palette.action else palette.separator,
                    shape = RoundedCornerShape(999.dp),
                )
                .semantics {
                    this.selected = selected
                    this.role = role
                }
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        Text(
            text = label,
            color = if (selected) palette.onAction else palette.ink,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@StringRes
private fun speciesLabelRes(speciesId: String): Int =
    when (speciesId) {
        "red_fox" -> R.string.mirror_species_red_fox
        "moon_bear" -> R.string.mirror_species_moon_bear
        "calico_cat" -> R.string.mirror_species_calico_cat
        "barn_owl" -> R.string.mirror_species_barn_owl
        "lop_rabbit" -> R.string.mirror_species_lop_rabbit
        "shiba_inu" -> R.string.mirror_species_shiba_inu
        else -> R.string.mirror_species_red_fox
    }

@StringRes
private fun clipLabelRes(clipId: String): Int =
    when (clipId) {
        "idle_alive" -> R.string.mirror_clip_idle_alive
        "wave_hello" -> R.string.mirror_clip_wave_hello
        "morning_coffee" -> R.string.mirror_clip_morning_coffee
        "listening_vinyl" -> R.string.mirror_clip_listening_vinyl
        "alone_time_sleepy" -> R.string.mirror_clip_alone_time_sleepy
        "walkie_talk" -> R.string.mirror_clip_walkie_talk
        "tickle_bounce" -> R.string.mirror_clip_tickle_bounce
        else -> R.string.mirror_clip_idle_alive
    }

@Composable
private fun localizedPartName(part: MirrorPartDefinition): String {
    val resId =
        when (part.partId) {
            "beret" -> R.string.mirror_part_beret
            "beanie" -> R.string.mirror_part_beanie
            "hijab" -> R.string.mirror_part_hijab
            "sunhat" -> R.string.mirror_part_sunhat
            "turban" -> R.string.mirror_part_turban
            "sweater" -> R.string.mirror_part_sweater
            "hoodie" -> R.string.mirror_part_hoodie
            "kimono_collar" -> R.string.mirror_part_kimono_collar
            "glasses_round_wire" -> R.string.mirror_part_glasses_round_wire
            "glasses_sun_shades" -> R.string.mirror_part_glasses_sun_shades
            "matcha_cup" -> R.string.mirror_part_matcha_cup
            "headphones" -> R.string.mirror_part_headphones
            "lantern" -> R.string.mirror_part_lantern
            "crescent_moon" -> R.string.mirror_part_crescent_moon
            "aura_morning_halo" -> R.string.mirror_part_aura_morning_halo
            "eyes_warm_almond" -> R.string.mirror_part_eyes_warm_almond
            "eyes_happy_arc" -> R.string.mirror_part_eyes_happy_arc
            "eyes_chill_round" -> R.string.mirror_part_eyes_chill_round
            "eyes_sleepy_closed" -> R.string.mirror_part_eyes_sleepy_closed
            "brows_soft_arc" -> R.string.mirror_part_brows_soft_arc
            "brows_curious_tilt" -> R.string.mirror_part_brows_curious_tilt
            "brows_shiba_dots" -> R.string.mirror_part_brows_shiba_dots
            "mouth_warm_smile" -> R.string.mirror_part_mouth_warm_smile
            "mouth_sip_smile" -> R.string.mirror_part_mouth_sip_smile
            "mouth_calm_rest" -> R.string.mirror_part_mouth_calm_rest
            else -> 0
        }
    return if (resId != 0) stringResource(resId) else part.name
}
