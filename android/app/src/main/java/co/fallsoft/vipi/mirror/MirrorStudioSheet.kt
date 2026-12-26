package co.fallsoft.vipi.mirror

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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

/**
 * Floor `-1` Guava & Ink `Mirror` Studio editor sheet wired live to `core-pack-v3.json.gz` (`36`
 * species across `7` families × `38` zero-stroke wardrobe items + `z=104` per-angle glasses +
 * 5-perspective turnaround stage).
 *
 * Editorial restraint: open parchment sections separated by delicate hairline ink rules (zero
 * nested cards-in-cards, zero ALL-CAPS eyebrows, zero sparkle icons, `>= 44dp` tap targets).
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
        remember(vaultState.activeIdentity, catalog) {
            val raw = vaultState.activeIdentity ?: vault.loadOrDefaultIdentity()
            mutableStateOf(MirrorV3CatalogCodec.upgradeLegacyIdentity(raw, catalog))
        }
    var viewAngle by rememberSaveable { mutableStateOf(MirrorViewAngle.FRONT) }
    var selectedFamily by
        remember(draft.speciesId, catalog) {
            mutableStateOf(catalog.species[draft.speciesId]?.family ?: MirrorSpeciesFamily.WOODLAND)
        }
    var previewClipId by rememberSaveable { mutableStateOf("idle_alive") }
    var bounceNonce by remember { mutableIntStateOf(0) }
    var selectedTab by rememberSaveable { mutableStateOf(MirrorWardrobeTab.EYEWEAR) }
    var selectedTintChannel by rememberSaveable { mutableStateOf(MirrorTintChannel.ACCENT_PRIMARY) }
    var bannerNotice by remember { mutableStateOf<String?>(null) }
    var giftSheetPackJson by remember(incomingGiftPackJson) { mutableStateOf(incomingGiftPackJson) }

    val activeClips =
        remember(previewClipId, bounceNonce, motionEnabled) {
            val list = ArrayList<MirrorActiveClipInstance>(2)
            list.add(MirrorActiveClipInstance(clipId = previewClipId, weight = 1.0))
            if (bounceNonce > 0 && motionEnabled) {
                list.add(MirrorActiveClipInstance(clipId = "happy_hop", startTimeMs = 0L))
            }
            list
        }

    Surface(color = palette.canvas, modifier = modifier.fillMaxSize()) {
        MirrorStudioScrollableContent(
            uiState =
                MirrorStudioContentUiState(
                    draft = draft,
                    catalog = catalog,
                    viewAngle = viewAngle,
                    selectedFamily = selectedFamily,
                    selectedTab = selectedTab,
                    selectedTintChannel = selectedTintChannel,
                    activeClips = activeClips,
                    previewClipId = previewClipId,
                    profilePhoto = profilePhoto,
                    motionEnabled = motionEnabled,
                    bannerNotice = bannerNotice,
                ),
            actions =
                MirrorStudioContentActions(
                    onClose = onClose,
                    onSave = {
                        draft = vault.saveActiveIdentity(draft)
                        VipiHaptics.sendCommit(view)
                        bannerNotice = context.getString(R.string.mirror_saved_notice)
                    },
                    onSelectAngle = { nextAngle ->
                        if (viewAngle != nextAngle) {
                            viewAngle = nextAngle
                            VipiHaptics.selectionTick(view)
                        }
                    },
                    onStageTap = {
                        if (motionEnabled) {
                            bounceNonce += 1
                            VipiHaptics.selectionTick(view)
                        }
                    },
                    onSelectFamily = { family ->
                        selectedFamily = family
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectSpecies = { nextSpecies ->
                        draft = switchDraftSpecies(draft, nextSpecies)
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectTab = { selectedTab = it },
                    onEquipPart = { slot, partIdOrNull ->
                        draft = updateDraftSlot(draft, slot, partIdOrNull)
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectExpression = { expr ->
                        draft = MirrorStudioCatalog.applyExpressionPreset(draft, expr)
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectClip = { clipId ->
                        previewClipId = clipId
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectTintChannel = { selectedTintChannel = it },
                    onSelectTint = { role, token ->
                        draft = draft.copy(tints = draft.tints + (role to token))
                        VipiHaptics.selectionTick(view)
                    },
                    onResetTints = {
                        draft = draft.copy(tints = emptyMap())
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectMode = { mode ->
                        draft = draft.copy(mode = mode)
                        VipiHaptics.selectionTick(view)
                    },
                    onExportGift = { activeSpeciesTitle ->
                        val exported =
                            vault.exportFullAvatarGiftPack(
                                identity = draft,
                                title = activeSpeciesTitle,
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
                    onOpenTryOn = { activeSpeciesTitle ->
                        if (giftSheetPackJson == null) {
                            val exported =
                                vault.exportFullAvatarGiftPack(
                                    identity = draft,
                                    title = activeSpeciesTitle,
                                    previewClipId = previewClipId,
                                )
                            giftSheetPackJson = exported.canonicalJson
                        }
                        VipiHaptics.selectionTick(view)
                    },
                ),
        )
    }

    giftSheetPackJson?.let { rawPack ->
        MirrorGiftTryOnDialog(
            rawPackJson = rawPack,
            baseCatalog = catalog,
            onDismiss = { giftSheetPackJson = null },
            onPreviewOnStage = { giftedIdentity ->
                draft = MirrorV3CatalogCodec.upgradeLegacyIdentity(giftedIdentity, catalog)
                giftSheetPackJson = null
                VipiHaptics.selectionTick(view)
            },
            onWearNow = {
                val res = vault.wearAvatarGiftPack(rawPack)
                val wornEnv = res.envelope
                if (res.valid && wornEnv != null) {
                    draft =
                        MirrorV3CatalogCodec.upgradeLegacyIdentity(
                            vault.loadOrDefaultIdentity(),
                            catalog,
                        )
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

private data class MirrorStudioContentUiState(
    val draft: MirrorIdentityDescriptor,
    val catalog: MirrorCatalog,
    val viewAngle: MirrorViewAngle,
    val selectedFamily: MirrorSpeciesFamily,
    val selectedTab: MirrorWardrobeTab,
    val selectedTintChannel: MirrorTintChannel,
    val activeClips: List<MirrorActiveClipInstance>,
    val previewClipId: String,
    val profilePhoto: ImageBitmap?,
    val motionEnabled: Boolean,
    val bannerNotice: String?,
)

private data class MirrorStudioContentActions(
    val onClose: () -> Unit,
    val onSave: () -> Unit,
    val onSelectAngle: (MirrorViewAngle) -> Unit,
    val onStageTap: () -> Unit,
    val onSelectFamily: (MirrorSpeciesFamily) -> Unit,
    val onSelectSpecies: (String) -> Unit,
    val onSelectTab: (MirrorWardrobeTab) -> Unit,
    val onEquipPart: (String, String?) -> Unit,
    val onSelectExpression: (MirrorExpression?) -> Unit,
    val onSelectClip: (String) -> Unit,
    val onSelectTintChannel: (MirrorTintChannel) -> Unit,
    val onSelectTint: (String, String) -> Unit,
    val onResetTints: () -> Unit,
    val onSelectMode: (MirrorIdentityMode) -> Unit,
    val onExportGift: (String) -> Unit,
    val onOpenTryOn: (String) -> Unit,
)

@Composable
private fun MirrorStudioScrollableContent(
    uiState: MirrorStudioContentUiState,
    actions: MirrorStudioContentActions,
) {
    val palette = vipiPalette()
    val dividerColor = palette.separator.copy(alpha = 0.65f)
    Column(
        modifier =
            Modifier.fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        MirrorStudioTopBar(onClose = actions.onClose, onSave = actions.onSave)

        uiState.bannerNotice?.let { notice ->
            Text(
                text = notice,
                color = palette.practiceInk,
                fontSize = 14.sp,
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.practiceFill)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }

        MirrorFullBodyTurnaroundStage(
            draft = uiState.draft,
            catalog = uiState.catalog,
            viewAngle = uiState.viewAngle,
            activeClips = uiState.activeClips,
            previewClipId = uiState.previewClipId,
            profilePhoto = uiState.profilePhoto,
            motionEnabled = uiState.motionEnabled,
            onSelectAngle = actions.onSelectAngle,
            onStageTap = actions.onStageTap,
        )

        HorizontalDivider(thickness = 0.6.dp, color = dividerColor)

        MirrorSpeciesFamilySection(
            selectedFamily = uiState.selectedFamily,
            selectedSpeciesId = uiState.draft.speciesId,
            catalog = uiState.catalog,
            onSelectFamily = actions.onSelectFamily,
            onSelectSpecies = actions.onSelectSpecies,
        )

        HorizontalDivider(thickness = 0.6.dp, color = dividerColor)

        MirrorWardrobeSection(
            draft = uiState.draft,
            catalog = uiState.catalog,
            selectedTab = uiState.selectedTab,
            previewClipId = uiState.previewClipId,
            onSelectTab = actions.onSelectTab,
            onEquipPart = actions.onEquipPart,
            onSelectExpression = actions.onSelectExpression,
            onSelectClip = actions.onSelectClip,
        )

        HorizontalDivider(thickness = 0.6.dp, color = dividerColor)

        MirrorTintPaletteSection(
            draft = uiState.draft,
            selectedChannel = uiState.selectedTintChannel,
            onSelectChannel = actions.onSelectTintChannel,
            onSelectTint = actions.onSelectTint,
            onResetTints = actions.onResetTints,
        )

        HorizontalDivider(thickness = 0.6.dp, color = dividerColor)

        MirrorIdentityModeSection(
            selectedMode = uiState.draft.mode,
            onSelectMode = actions.onSelectMode,
        )

        HorizontalDivider(thickness = 0.6.dp, color = dividerColor)

        val activeSpeciesTitle = resolveSpeciesDisplayName(uiState.draft.speciesId, uiState.catalog)
        MirrorGiftActionsBar(
            onExportGift = { actions.onExportGift(activeSpeciesTitle) },
            onOpenTryOn = { actions.onOpenTryOn(activeSpeciesTitle) },
        )
        Spacer(Modifier.height(12.dp))
    }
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
        Text(
            text = stringResource(R.string.mirror_studio_title),
            color = palette.ink,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Button(
            onClick = onSave,
            shape = RoundedCornerShape(14.dp),
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = palette.action,
                    contentColor = palette.onAction,
                ),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            modifier = Modifier.defaultMinSize(minHeight = 44.dp),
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
private fun MirrorFullBodyTurnaroundStage(
    draft: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    viewAngle: MirrorViewAngle,
    activeClips: List<MirrorActiveClipInstance>,
    previewClipId: String,
    profilePhoto: ImageBitmap?,
    motionEnabled: Boolean,
    onSelectAngle: (MirrorViewAngle) -> Unit,
    onStageTap: () -> Unit,
) {
    val palette = vipiPalette()
    val speciesName = resolveSpeciesDisplayName(draft.speciesId, catalog)
    val poseName = stringResource(MirrorStudioCatalog.clipLabelRes(previewClipId))
    val stageDescription =
        stringResource(R.string.mirror_studio_stage_description, speciesName, poseName)
    val isFullBody = catalog.species[draft.speciesId]?.fullBody == true
    var dragAccumDp by remember { mutableFloatStateOf(0f) }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier =
            Modifier.fillMaxWidth().pointerInput(viewAngle) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccumDp = 0f },
                    onHorizontalDrag = { change, dragAmountPx ->
                        change.consume()
                        dragAccumDp += dragAmountPx.toDp().value
                        val stepThresholdDp = 42f
                        if (dragAccumDp >= stepThresholdDp) {
                            dragAccumDp -= stepThresholdDp
                            onSelectAngle(MirrorStudioCatalog.stepTurnaroundAngle(viewAngle, 1))
                        } else if (dragAccumDp <= -stepThresholdDp) {
                            dragAccumDp += stepThresholdDp
                            onSelectAngle(MirrorStudioCatalog.stepTurnaroundAngle(viewAngle, -1))
                        }
                    },
                )
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.size(width = 236.dp, height = 286.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                palette.surface.copy(alpha = 0.92f),
                                palette.outgoing.copy(alpha = 0.24f),
                                Color.Transparent,
                            )
                        )
                    )
                    .clickable(role = Role.Button, onClick = onStageTap),
        ) {
            MirrorAvatarCanvas(
                identity = draft,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                activeClips = activeClips,
                reduceMotion = !motionEnabled,
                profilePhoto = profilePhoto,
                stageOptions =
                    MirrorAvatarStageOptions(
                        borderless = isFullBody,
                        framing =
                            if (isFullBody) MirrorFraming.FULL_BODY else MirrorFraming.PORTRAIT,
                        viewAngle = viewAngle,
                    ),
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
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            for (angle in MirrorStudioCatalog.TURNAROUND_RING) {
                MirrorSelectablePill(
                    label = stringResource(MirrorStudioCatalog.angleTitleRes(angle)),
                    selected = angle == viewAngle,
                    onClick = { onSelectAngle(angle) },
                )
            }
        }
    }
}

@Composable
private fun MirrorSpeciesFamilySection(
    selectedFamily: MirrorSpeciesFamily,
    selectedSpeciesId: String,
    catalog: MirrorCatalog,
    onSelectFamily: (MirrorSpeciesFamily) -> Unit,
    onSelectSpecies: (String) -> Unit,
) {
    val palette = vipiPalette()
    val familySpecies =
        remember(catalog, selectedFamily) {
            MirrorStudioCatalog.speciesInFamily(catalog, selectedFamily)
        }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(R.string.mirror_species_section_title),
            color = palette.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            for (family in MirrorStudioCatalog.ORDERED_FAMILIES) {
                MirrorSelectablePill(
                    label = stringResource(MirrorStudioCatalog.familyTitleRes(family)),
                    selected = family == selectedFamily,
                    role = Role.Tab,
                    onClick = { onSelectFamily(family) },
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        ) {
            for (species in familySpecies) {
                val isSelected = species.speciesId == selectedSpeciesId
                val previewIdentity =
                    remember(species.speciesId) {
                        MirrorIdentityDescriptor(
                            revision = 1L,
                            mode = MirrorIdentityMode.AVATAR,
                            speciesId = species.speciesId,
                        )
                    }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier =
                        Modifier.width(100.dp)
                            .defaultMinSize(minHeight = 96.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(
                                if (isSelected) palette.outgoing
                                else palette.surface.copy(alpha = 0.72f)
                            )
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) palette.action else palette.separator,
                                shape = RoundedCornerShape(18.dp),
                            )
                            .semantics {
                                this.selected = isSelected
                                this.role = Role.RadioButton
                            }
                            .clickable { onSelectSpecies(species.speciesId) }
                            .padding(vertical = 10.dp, horizontal = 6.dp),
                ) {
                    MirrorAvatarCanvas(
                        identity = previewIdentity,
                        catalog = catalog,
                        surface = MirrorRenderSurface.MIRROR_STUDIO,
                        activeClips = emptyList(),
                        reduceMotion = true,
                        showHybridCornerBadge = false,
                        modifier = Modifier.size(54.dp),
                    )
                    Text(
                        text = resolveSpeciesDisplayName(species.speciesId, catalog),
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
                            MirrorActiveClipInstance(clipId = envelope.previewClipId ?: "wave_hi")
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
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.mirror_gift_wear_now_action))
                }
                OutlinedButton(
                    onClick = { onPreviewOnStage(previewIdentity) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Text(text = stringResource(R.string.mirror_gift_close_action), color = palette.ink)
            }
        }
    }
}
