package co.fallsoft.vipi.mirror

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette

/**
 * Floor `-1` leading room `Your Look` character editor (modeled on Snapchat Bitmoji, Reddit Avatar,
 * and Duolingo):
 * - Top ~47% full-bleed Horizon street vignette stage (zero boxed card) with floating circular edge
 *   tools (Close, Save, Randomize, Undo, Gift, toggleable vertical Color Rail, and 360° turnaround
 *   drag/button).
 * - Bottom ~53% rounded drawer with single icon category bar and 3-column visual preview grid.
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
    val undoStack = remember { mutableStateListOf<MirrorIdentityDescriptor>() }
    var randomSeed by remember { mutableIntStateOf(1) }
    var viewAngle by rememberSaveable { mutableStateOf(MirrorViewAngle.FRONT) }
    var previewClipId by rememberSaveable { mutableStateOf("idle_alive") }
    var bounceNonce by remember { mutableIntStateOf(0) }
    var selectedCategory by rememberSaveable { mutableStateOf(MirrorLookCategory.YOU) }
    var selectedTintChannel by rememberSaveable { mutableStateOf(MirrorTintChannel.ACCENT_PRIMARY) }
    var isColorRailOpen by rememberSaveable { mutableStateOf(false) }
    var bannerNotice by remember { mutableStateOf<String?>(null) }
    var giftSheetPackJson by remember(incomingGiftPackJson) { mutableStateOf(incomingGiftPackJson) }

    fun pushDraftChange(next: MirrorIdentityDescriptor) {
        if (next != draft) {
            if (undoStack.size >= 20) undoStack.removeAt(0)
            undoStack.add(draft)
            draft = next
            bannerNotice = null
        }
    }

    val activeClips =
        remember(previewClipId, bounceNonce, motionEnabled) {
            buildList {
                add(MirrorActiveClipInstance(clipId = previewClipId, weight = 1.0))
                if (bounceNonce > 0 && motionEnabled) {
                    add(MirrorActiveClipInstance(clipId = "happy_hop", startTimeMs = 0L))
                }
            }
        }
    val activeSpeciesTitle = resolveSpeciesDisplayName(draft.speciesId, catalog)

    Column(modifier = modifier.fillMaxSize().background(palette.canvas)) {
        MirrorFullBleedHorizonStage(
            state =
                MirrorStageUiState(
                    draft = draft,
                    catalog = catalog,
                    viewAngle = viewAngle,
                    activeClips = activeClips,
                    previewClipId = previewClipId,
                    profilePhoto = profilePhoto,
                    motionEnabled = motionEnabled,
                    canUndo = undoStack.isNotEmpty(),
                    isColorRailOpen = isColorRailOpen,
                    selectedTintChannel = selectedTintChannel,
                    bannerNotice = bannerNotice,
                ),
            actions =
                MirrorStageActions(
                    onClose = onClose,
                    onSave = {
                        draft = vault.saveActiveIdentity(draft)
                        VipiHaptics.sendCommit(view)
                        bannerNotice = context.getString(R.string.mirror_saved_short_notice)
                    },
                    onOpenGift = {
                        val exported =
                            vault.exportFullAvatarGiftPack(
                                identity = draft,
                                title = activeSpeciesTitle,
                                previewClipId = previewClipId,
                            )
                        giftSheetPackJson = exported.canonicalJson
                        onExportGiftPack?.invoke(exported)
                        VipiHaptics.selectionTick(view)
                    },
                    onRandomize = {
                        randomSeed += 1
                        pushDraftChange(
                            MirrorStudioCatalog.randomizeLook(draft, catalog, randomSeed)
                        )
                        VipiHaptics.selectionTick(view)
                    },
                    onUndo = {
                        if (undoStack.isNotEmpty()) {
                            draft = undoStack.removeAt(undoStack.lastIndex)
                            VipiHaptics.selectionTick(view)
                        }
                    },
                    onToggleColorRail = {
                        isColorRailOpen = !isColorRailOpen
                        VipiHaptics.selectionTick(view)
                    },
                    onCycleTintChannel = {
                        val channels = MirrorTintChannel.entries
                        val nextIdx = (channels.indexOf(selectedTintChannel) + 1) % channels.size
                        selectedTintChannel = channels[nextIdx]
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectTint = { role, token ->
                        pushDraftChange(draft.copy(tints = draft.tints + (role to token)))
                        VipiHaptics.selectionTick(view)
                    },
                    onResetTints = {
                        pushDraftChange(draft.copy(tints = emptyMap()))
                        VipiHaptics.selectionTick(view)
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
                ),
            modifier = Modifier.weight(0.47f).fillMaxWidth(),
        )

        MirrorLookDrawerSheet(
            state =
                MirrorLookDrawerUiState(
                    draft = draft,
                    catalog = catalog,
                    selectedCategory = selectedCategory,
                    previewClipId = previewClipId,
                ),
            actions =
                MirrorLookDrawerActions(
                    onSelectCategory = {
                        selectedCategory = it
                        VipiHaptics.selectionTick(view)
                    },
                    onRemoveCategorySelection = {
                        pushDraftChange(
                            MirrorStudioCatalog.clearCategorySelection(draft, selectedCategory)
                        )
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectSpecies = { speciesId ->
                        pushDraftChange(switchDraftSpecies(draft, speciesId))
                        VipiHaptics.selectionTick(view)
                    },
                    onTogglePart = { slot, partId ->
                        val equipped = MirrorStudioCatalog.equippedPartForSlot(draft, slot, catalog)
                        val target = if (equipped == partId) null else partId
                        pushDraftChange(updateDraftSlot(draft, slot, target))
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectExpression = { expr ->
                        pushDraftChange(MirrorStudioCatalog.applyExpressionPreset(draft, expr))
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectClip = { clipId ->
                        previewClipId = clipId
                        VipiHaptics.selectionTick(view)
                    },
                    onSelectMode = { mode ->
                        pushDraftChange(draft.copy(mode = mode))
                        VipiHaptics.selectionTick(view)
                    },
                ),
            modifier = Modifier.weight(0.53f).fillMaxWidth(),
        )
    }

    giftSheetPackJson?.let { rawPack ->
        MirrorGiftTryOnDialog(
            rawPackJson = rawPack,
            baseCatalog = catalog,
            onDismiss = { giftSheetPackJson = null },
            onPreviewOnStage = { giftedIdentity ->
                pushDraftChange(MirrorV3CatalogCodec.upgradeLegacyIdentity(giftedIdentity, catalog))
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

private data class MirrorStageUiState(
    val draft: MirrorIdentityDescriptor,
    val catalog: MirrorCatalog,
    val viewAngle: MirrorViewAngle,
    val activeClips: List<MirrorActiveClipInstance>,
    val previewClipId: String,
    val profilePhoto: ImageBitmap?,
    val motionEnabled: Boolean,
    val canUndo: Boolean,
    val isColorRailOpen: Boolean,
    val selectedTintChannel: MirrorTintChannel,
    val bannerNotice: String?,
)

private data class MirrorStageActions(
    val onClose: () -> Unit,
    val onSave: () -> Unit,
    val onOpenGift: () -> Unit,
    val onRandomize: () -> Unit,
    val onUndo: () -> Unit,
    val onToggleColorRail: () -> Unit,
    val onCycleTintChannel: () -> Unit,
    val onSelectTint: (String, String) -> Unit,
    val onResetTints: () -> Unit,
    val onSelectAngle: (MirrorViewAngle) -> Unit,
    val onStageTap: () -> Unit,
)

@Composable
private fun MirrorFullBleedHorizonStage(
    state: MirrorStageUiState,
    actions: MirrorStageActions,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val speciesName = resolveSpeciesDisplayName(state.draft.speciesId, state.catalog)
    val poseName = stringResource(MirrorStudioCatalog.clipLabelRes(state.previewClipId))
    val stageDesc = stringResource(R.string.mirror_studio_stage_description, speciesName, poseName)
    val isFullBody = state.catalog.species[state.draft.speciesId]?.fullBody == true
    var dragAccumDp by remember { mutableFloatStateOf(0f) }

    Box(
        modifier =
            modifier.pointerInput(state.viewAngle) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccumDp = 0f },
                    onHorizontalDrag = { change, dragAmountPx ->
                        change.consume()
                        dragAccumDp += dragAmountPx.toDp().value
                        val stepThresholdDp = 38f
                        if (dragAccumDp >= stepThresholdDp) {
                            dragAccumDp -= stepThresholdDp
                            actions.onSelectAngle(
                                MirrorStudioCatalog.stepTurnaroundAngle(state.viewAngle, 1)
                            )
                        } else if (dragAccumDp <= -stepThresholdDp) {
                            dragAccumDp += stepThresholdDp
                            actions.onSelectAngle(
                                MirrorStudioCatalog.stepTurnaroundAngle(state.viewAngle, -1)
                            )
                        }
                    },
                )
            }
    ) {
        MirrorHorizonStreetStageBackdrop(modifier = Modifier.fillMaxSize())

        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.fillMaxSize()
                    .padding(top = 34.dp, bottom = 26.dp)
                    .clickable(role = Role.Button, onClick = actions.onStageTap),
        ) {
            MirrorAvatarCanvas(
                identity = state.draft,
                catalog = state.catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                activeClips = state.activeClips,
                reduceMotion = !state.motionEnabled,
                profilePhoto = state.profilePhoto,
                stageOptions =
                    MirrorAvatarStageOptions(
                        borderless = isFullBody,
                        framing =
                            if (isFullBody) MirrorFraming.FULL_BODY else MirrorFraming.PORTRAIT,
                        viewAngle = state.viewAngle,
                    ),
                contentDescription = stageDesc,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Top floating close + gift + save controls
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MirrorStageCircleButton(
                contentDescription = stringResource(R.string.mirror_studio_back_action),
                onClick = actions.onClose,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = null,
                    tint = palette.ink,
                    modifier = Modifier.size(20.dp),
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MirrorStageCircleButton(
                    contentDescription = stringResource(R.string.mirror_share_gift_a11y),
                    onClick = actions.onOpenGift,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CardGiftcard,
                        contentDescription = null,
                        tint = palette.ink,
                        modifier = Modifier.size(19.dp),
                    )
                }

                Button(
                    onClick = actions.onSave,
                    shape = RoundedCornerShape(999.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.action,
                            contentColor = palette.onAction,
                        ),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                ) {
                    Text(
                        text = stringResource(R.string.mirror_save_short),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // Left floating edge tools: Randomize (dice) + Undo
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp),
        ) {
            MirrorStageCircleButton(
                contentDescription = stringResource(R.string.mirror_randomize_a11y),
                onClick = actions.onRandomize,
            ) {
                MirrorDiceGlyph(tint = palette.ink)
            }

            MirrorStageCircleButton(
                contentDescription = stringResource(R.string.mirror_undo_a11y),
                enabled = state.canUndo,
                onClick = actions.onUndo,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Undo,
                    contentDescription = null,
                    tint = palette.ink.copy(alpha = if (state.canUndo) 1f else 0.36f),
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        // Right floating edge tool: Color Palette toggle + Snapchat-style vertical color rail
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier =
                Modifier.align(Alignment.CenterEnd)
                    .padding(end = 16.dp, top = 44.dp, bottom = 44.dp),
        ) {
            MirrorStageCircleButton(
                contentDescription = stringResource(R.string.mirror_colors_a11y),
                highlighted = state.isColorRailOpen,
                onClick = actions.onToggleColorRail,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = if (state.isColorRailOpen) palette.onAction else palette.ink,
                    modifier = Modifier.size(19.dp),
                )
            }

            if (state.isColorRailOpen) {
                MirrorFloatingColorRail(
                    draft = state.draft,
                    selectedChannel = state.selectedTintChannel,
                    onCycleChannel = actions.onCycleTintChannel,
                    onSelectSwatch = actions.onSelectTint,
                    onResetTints = actions.onResetTints,
                    modifier = Modifier.heightIn(max = 176.dp),
                )
            }
        }

        // Quiet Horizon identity caption + single bottom-right turnaround button
        Text(
            text = state.bannerNotice ?: stringResource(R.string.mirror_horizon_identity_caption),
            color =
                if (state.bannerNotice != null) palette.action
                else palette.secondary.copy(alpha = 0.88f),
            fontSize = 12.sp,
            fontWeight = if (state.bannerNotice != null) FontWeight.SemiBold else FontWeight.Medium,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp),
        )

        MirrorStageCircleButton(
            contentDescription = stringResource(R.string.mirror_rotate_a11y),
            onClick = {
                actions.onSelectAngle(MirrorStudioCatalog.stepTurnaroundAngle(state.viewAngle, 1))
            },
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                tint = palette.ink,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun MirrorHorizonStreetStageBackdrop(modifier: Modifier = Modifier) {
    val palette = vipiPalette()
    val skyTop = palette.outgoing.copy(alpha = 0.42f)
    val skyMid = palette.surface.copy(alpha = 0.85f)
    val groundTone = palette.canvas
    val silhouetteTone = palette.ink.copy(alpha = 0.075f)
    val shadowTone = palette.ink.copy(alpha = 0.14f)

    Canvas(modifier = modifier) {
        drawRect(
            brush =
                Brush.verticalGradient(
                    0.0f to skyTop,
                    0.68f to skyMid,
                    1.0f to groundTone,
                )
        )
        // Soft sunlit Horizon orb glow
        drawCircle(
            brush =
                Brush.radialGradient(
                    listOf(Color(0xFFFFE5B8).copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(size.width * 0.74f, size.height * 0.28f),
                    radius = size.minDimension * 0.44f,
                ),
            radius = size.minDimension * 0.44f,
            center = Offset(size.width * 0.74f, size.height * 0.28f),
        )

        // Subtle atmospheric Horizon neighborhood roofline silhouette
        val horizonY = size.height * 0.73f
        val skyline =
            Path().apply {
                moveTo(0f, horizonY)
                lineTo(0f, horizonY - size.height * 0.10f)
                lineTo(size.width * 0.14f, horizonY - size.height * 0.10f)
                lineTo(size.width * 0.18f, horizonY - size.height * 0.17f)
                lineTo(size.width * 0.28f, horizonY - size.height * 0.17f)
                lineTo(size.width * 0.28f, horizonY - size.height * 0.08f)
                lineTo(size.width * 0.72f, horizonY - size.height * 0.08f)
                lineTo(size.width * 0.75f, horizonY - size.height * 0.15f)
                lineTo(size.width * 0.88f, horizonY - size.height * 0.15f)
                lineTo(size.width, horizonY - size.height * 0.09f)
                lineTo(size.width, horizonY)
                close()
            }
        drawPath(skyline, color = silhouetteTone)

        // Grounded oval shadow pedestal beneath character's feet
        val pedW = size.width * 0.36f
        val pedH = size.height * 0.065f
        drawOval(
            color = shadowTone,
            topLeft = Offset((size.width - pedW) * 0.5f, size.height * 0.825f),
            size = Size(pedW, pedH),
        )
    }
}

@Composable
private fun MirrorStageCircleButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = vipiPalette()
    Surface(
        color = if (highlighted) palette.action else palette.surface.copy(alpha = 0.84f),
        shape = CircleShape,
        shadowElevation = 3.dp,
        modifier =
            modifier
                .size(44.dp)
                .semantics { this.contentDescription = contentDescription }
                .clip(CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) { content() }
    }
}

@Composable
private fun MirrorDiceGlyph(tint: Color) {
    Canvas(modifier = Modifier.size(19.dp)) {
        val w = size.width
        drawRoundRect(
            color = tint,
            size = size,
            cornerRadius = CornerRadius(w * 0.24f, w * 0.24f),
            style = Stroke(width = 1.7.dp.toPx()),
        )
        val r = w * 0.085f
        drawCircle(tint, r, Offset(w * 0.30f, w * 0.30f))
        drawCircle(tint, r, Offset(w * 0.70f, w * 0.30f))
        drawCircle(tint, r, Offset(w * 0.50f, w * 0.50f))
        drawCircle(tint, r, Offset(w * 0.30f, w * 0.70f))
        drawCircle(tint, r, Offset(w * 0.70f, w * 0.70f))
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
