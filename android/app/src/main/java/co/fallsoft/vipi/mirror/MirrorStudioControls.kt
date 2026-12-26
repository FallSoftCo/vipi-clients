package co.fallsoft.vipi.mirror

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiPalette

internal data class MirrorLookDrawerUiState(
    val draft: MirrorIdentityDescriptor,
    val catalog: MirrorCatalog,
    val selectedCategory: MirrorLookCategory,
    val previewClipId: String,
)

internal data class MirrorLookDrawerActions(
    val onSelectCategory: (MirrorLookCategory) -> Unit,
    val onRemoveCategorySelection: () -> Unit,
    val onSelectSpecies: (String) -> Unit,
    val onTogglePart: (String, String) -> Unit,
    val onSelectExpression: (MirrorExpression?) -> Unit,
    val onSelectClip: (String) -> Unit,
    val onSelectMode: (MirrorIdentityMode) -> Unit,
)

/** Bottom ~53% rounded customization drawer for Floor `-1` `Your Look`. */
@Composable
internal fun MirrorLookDrawerSheet(
    state: MirrorLookDrawerUiState,
    actions: MirrorLookDrawerActions,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val hasRemovable =
        remember(state.draft, state.selectedCategory, state.catalog) {
            MirrorStudioCatalog.hasRemovableSelection(
                state.draft,
                state.selectedCategory,
                state.catalog,
            )
        }

    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        shadowElevation = 10.dp,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(width = 36.dp, height = 4.dp)
                            .clip(CircleShape)
                            .background(palette.separator)
                )
            }

            MirrorCategoryIconTabBar(
                selectedCategory = state.selectedCategory,
                onSelectCategory = actions.onSelectCategory,
            )

            HorizontalDivider(thickness = 0.6.dp, color = palette.separator.copy(alpha = 0.65f))

            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .padding(horizontal = 18.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(state.selectedCategory.titleRes),
                    color = palette.ink,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (hasRemovable) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    role = Role.Button,
                                    onClick = actions.onRemoveCategorySelection,
                                )
                                .padding(horizontal = 10.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.mirror_remove_item),
                            color = palette.action,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding =
                    PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                when (state.selectedCategory) {
                    MirrorLookCategory.YOU ->
                        mirrorCharacterGridItems(
                            draft = state.draft,
                            catalog = state.catalog,
                            onSelectSpecies = actions.onSelectSpecies,
                        )
                    MirrorLookCategory.MOOD ->
                        mirrorMoodGridItems(
                            draft = state.draft,
                            catalog = state.catalog,
                            previewClipId = state.previewClipId,
                            onSelectExpression = actions.onSelectExpression,
                            onSelectClip = actions.onSelectClip,
                            onSelectMode = actions.onSelectMode,
                        )
                    else ->
                        mirrorWardrobeGridItems(
                            draft = state.draft,
                            catalog = state.catalog,
                            category = state.selectedCategory,
                            onTogglePart = actions.onTogglePart,
                        )
                }
            }
        }
    }
}

@Composable
private fun MirrorCategoryIconTabBar(
    selectedCategory: MirrorLookCategory,
    onSelectCategory: (MirrorLookCategory) -> Unit,
) {
    val palette = vipiPalette()
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for (category in MirrorLookCategory.entries) {
            val isSelected = category == selectedCategory
            val label = stringResource(category.titleRes)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
                modifier =
                    Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 46.dp)
                        .semantics {
                            this.contentDescription = label
                            this.selected = isSelected
                            this.role = Role.Tab
                        }
                        .clickable { onSelectCategory(category) }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(34.dp),
                ) {
                    MirrorCategoryVectorGlyph(
                        category = category,
                        tint = if (isSelected) palette.action else palette.secondary,
                    )
                }
                Box(
                    modifier =
                        Modifier.width(24.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) palette.action else Color.Transparent)
                )
            }
        }
    }
}

private fun LazyGridScope.mirrorCharacterGridItems(
    draft: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    onSelectSpecies: (String) -> Unit,
) {
    for (family in MirrorStudioCatalog.ORDERED_FAMILIES) {
        val members = MirrorStudioCatalog.speciesInFamily(catalog, family)
        if (members.isEmpty()) continue
        item(key = "family-${family.name}", span = { GridItemSpan(maxLineSpan) }) {
            val palette = vipiPalette()
            Text(
                text = stringResource(MirrorStudioCatalog.familyTitleRes(family)),
                color = palette.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 2.dp),
            )
        }
        items(members, key = { "species-${it.speciesId}" }) { species ->
            val isSelected = species.speciesId == draft.speciesId
            val previewIdentity =
                remember(species.speciesId, draft.parts) {
                    switchDraftSpecies(
                        draft.copy(mode = MirrorIdentityMode.AVATAR),
                        species.speciesId,
                    )
                }
            MirrorVisualPreviewTile(
                label = resolveSpeciesDisplayName(species.speciesId, catalog),
                isSelected = isSelected,
                identity = previewIdentity,
                catalog = catalog,
                cropZone = MirrorPreviewCropZone.FULL_BODY,
                showGroundCrescent = true,
                tileHeightDp = 128,
                onClick = { onSelectSpecies(species.speciesId) },
            )
        }
    }
}

private fun LazyGridScope.mirrorWardrobeGridItems(
    draft: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    category: MirrorLookCategory,
    onTogglePart: (String, String) -> Unit,
) {
    val tiles = MirrorStudioCatalog.wardrobeTilesForCategory(catalog, category, draft.speciesId)
    items(tiles, key = { "${it.slot}-${it.part.partId}" }) { tile ->
        val equipped = MirrorStudioCatalog.equippedPartForSlot(draft, tile.slot, catalog)
        val isSelected = equipped == tile.part.partId
        val candidateIdentity =
            remember(draft, tile.slot, tile.part.partId) {
                updateDraftSlot(
                    draft.copy(mode = MirrorIdentityMode.AVATAR),
                    tile.slot,
                    tile.part.partId,
                )
            }
        MirrorVisualPreviewTile(
            label = tile.part.name,
            isSelected = isSelected,
            identity = candidateIdentity,
            catalog = catalog,
            cropZone = tile.cropZone,
            showGroundCrescent = false,
            tileHeightDp = 118,
            onClick = { onTogglePart(tile.slot, tile.part.partId) },
        )
    }
}

private fun LazyGridScope.mirrorMoodGridItems(
    draft: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    previewClipId: String,
    onSelectExpression: (MirrorExpression?) -> Unit,
    onSelectClip: (String) -> Unit,
    onSelectMode: (MirrorIdentityMode) -> Unit,
) {
    val activeExpr = MirrorStudioCatalog.activeExpression(draft)
    items(MirrorExpression.entries, key = { "expr-${it.name}" }) { expr ->
        val isSelected = activeExpr == expr
        val candidate =
            remember(draft, expr) {
                MirrorStudioCatalog.applyExpressionPreset(
                    draft.copy(mode = MirrorIdentityMode.AVATAR),
                    expr,
                )
            }
        MirrorVisualPreviewTile(
            label = stringResource(MirrorStudioCatalog.expressionTitleRes(expr)),
            isSelected = isSelected,
            identity = candidate,
            catalog = catalog,
            cropZone = MirrorPreviewCropZone.FACE,
            showGroundCrescent = false,
            tileHeightDp = 114,
            onClick = { onSelectExpression(if (isSelected) null else expr) },
        )
    }

    val availableClips = MirrorStudioCatalog.STUDIO_POSE_CLIPS.filter { it in catalog.clips }
    if (availableClips.isNotEmpty()) {
        item(key = "mood-poses-heading", span = { GridItemSpan(maxLineSpan) }) {
            val palette = vipiPalette()
            Text(
                text = stringResource(R.string.mirror_pose_section_title),
                color = palette.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp, start = 2.dp),
            )
        }
        items(availableClips, key = { "clip-$it" }) { clipId ->
            MirrorVisualPreviewTile(
                label = stringResource(MirrorStudioCatalog.clipLabelRes(clipId)),
                isSelected = previewClipId == clipId,
                identity = draft.copy(mode = MirrorIdentityMode.AVATAR),
                catalog = catalog,
                cropZone = MirrorPreviewCropZone.FULL_BODY,
                showGroundCrescent = true,
                tileHeightDp = 116,
                previewClips = listOf(MirrorActiveClipInstance(clipId = clipId)),
                onClick = { onSelectClip(clipId) },
            )
        }
    }

    item(key = "mood-visibility-mode", span = { GridItemSpan(maxLineSpan) }) {
        MirrorCompactVisibilityModeRow(
            selectedMode = draft.mode,
            onSelectMode = onSelectMode,
        )
    }
}

@Composable
private fun MirrorVisualPreviewTile(
    label: String,
    isSelected: Boolean,
    identity: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    cropZone: MirrorPreviewCropZone,
    showGroundCrescent: Boolean,
    tileHeightDp: Int,
    previewClips: List<MirrorActiveClipInstance> = emptyList(),
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    val density = LocalDensity.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier.fillMaxWidth()
                .height(tileHeightDp.dp)
                .clip(shape)
                .background(
                    if (isSelected) palette.outgoing.copy(alpha = 0.55f) else palette.canvas
                )
                .border(
                    width = if (isSelected) 2.dp else 1.dp,
                    color =
                        if (isSelected) palette.action else palette.separator.copy(alpha = 0.7f),
                    shape = shape,
                )
                .semantics {
                    this.selected = isSelected
                    this.role = Role.RadioButton
                }
                .clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 7.dp),
    ) {
        BoxWithConstraints(
            contentAlignment = Alignment.Center,
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
        ) {
            if (showGroundCrescent) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val ovalW = size.width * 0.66f
                    val ovalH = size.height * 0.14f
                    drawOval(
                        color = palette.separator.copy(alpha = 0.55f),
                        topLeft = Offset((size.width - ovalW) * 0.5f, size.height * 0.81f),
                        size = Size(ovalW, ovalH),
                    )
                }
            }
            val wPx = with(density) { maxWidth.toPx() }
            val hPx = with(density) { maxHeight.toPx() }
            val (tx, ty) = cropZone.computeTranslationPx(wPx, hPx)
            MirrorAvatarCanvas(
                identity = identity,
                catalog = catalog,
                surface = MirrorRenderSurface.MIRROR_STUDIO,
                activeClips = previewClips,
                reduceMotion = true,
                showHybridCornerBadge = false,
                stageOptions =
                    MirrorAvatarStageOptions(
                        borderless = true,
                        framing = MirrorFraming.FULL_BODY,
                        viewAngle = MirrorViewAngle.FRONT,
                    ),
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = cropZone.zoom
                        scaleY = cropZone.zoom
                        translationX = tx
                        translationY = ty
                    },
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = if (isSelected) palette.action else palette.ink,
            fontSize = 11.5.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** Floating vertical color swatch rail overlaid along the right edge of the live stage. */
@Composable
internal fun MirrorFloatingColorRail(
    draft: MirrorIdentityDescriptor,
    selectedChannel: MirrorTintChannel,
    onCycleChannel: () -> Unit,
    onSelectSwatch: (String, String) -> Unit,
    onResetTints: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val channelName = stringResource(selectedChannel.labelRes)
    val activeToken = draft.tints[selectedChannel.roleKey]

    Surface(
        color = palette.surface.copy(alpha = 0.90f),
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 6.dp,
        modifier = modifier.width(48.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.padding(vertical = 6.dp).verticalScroll(rememberScrollState()),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onCycleChannel)
                        .semantics { contentDescription = channelName },
            ) {
                Text(
                    text = channelName.take(3),
                    color = palette.action,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
            }
            for (token in selectedChannel.swatches) {
                val swatchColor = MirrorVectorGraphics.parseComposeColor(token) ?: palette.subdued
                val isSelected = activeToken.equals(token, ignoreCase = true)
                val desc = stringResource(R.string.mirror_swatch_a11y, channelName, token)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .semantics {
                                this.contentDescription = desc
                                this.selected = isSelected
                                this.role = Role.RadioButton
                            }
                            .clickable { onSelectSwatch(selectedChannel.roleKey, token) },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier =
                            Modifier.size(28.dp)
                                .clip(CircleShape)
                                .background(swatchColor, CircleShape)
                                .border(
                                    width = if (isSelected) 2.5.dp else 1.dp,
                                    color = if (isSelected) palette.action else palette.outline,
                                    shape = CircleShape,
                                ),
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = palette.ink,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
            if (draft.tints.isNotEmpty()) {
                val resetDesc = stringResource(R.string.mirror_tint_reset)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier =
                        Modifier.size(44.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = onResetTints)
                            .semantics { contentDescription = resetDesc },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = null,
                        tint = palette.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MirrorCompactVisibilityModeRow(
    selectedMode: MirrorIdentityMode,
    onSelectMode: (MirrorIdentityMode) -> Unit,
) {
    val palette = vipiPalette()
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.mirror_mode_section_title),
            color = palette.secondary,
            fontSize = 13.sp,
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
                            .defaultMinSize(minHeight = 44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isSelected) palette.action else palette.canvas)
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
                            .padding(horizontal = 8.dp),
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) palette.onAction else palette.ink,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MirrorCategoryVectorGlyph(category: MirrorLookCategory, tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val stroke = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round)
        val w = size.width
        val h = size.height
        when (category) {
            MirrorLookCategory.YOU -> {
                drawCircle(
                    color = tint,
                    radius = w * 0.22f,
                    center = Offset(w * 0.5f, h * 0.34f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(w * 0.18f, h * 0.56f),
                    size = Size(w * 0.64f, h * 0.52f),
                    style = stroke,
                )
            }
            MirrorLookCategory.OUTFITS -> {
                val p =
                    Path().apply {
                        moveTo(w * 0.5f, h * 0.24f)
                        lineTo(w * 0.14f, h * 0.56f)
                        lineTo(w * 0.86f, h * 0.56f)
                        close()
                    }
                drawPath(p, color = tint, style = stroke)
                drawLine(
                    tint,
                    Offset(w * 0.5f, h * 0.14f),
                    Offset(w * 0.5f, h * 0.24f),
                    stroke.width,
                )
                drawLine(
                    tint,
                    Offset(w * 0.24f, h * 0.56f),
                    Offset(w * 0.24f, h * 0.84f),
                    stroke.width,
                )
                drawLine(
                    tint,
                    Offset(w * 0.76f, h * 0.56f),
                    Offset(w * 0.76f, h * 0.84f),
                    stroke.width,
                )
            }
            MirrorLookCategory.TOPS -> {
                val p =
                    Path().apply {
                        moveTo(w * 0.32f, h * 0.20f)
                        lineTo(w * 0.14f, h * 0.38f)
                        lineTo(w * 0.26f, h * 0.48f)
                        lineTo(w * 0.26f, h * 0.84f)
                        lineTo(w * 0.74f, h * 0.84f)
                        lineTo(w * 0.74f, h * 0.48f)
                        lineTo(w * 0.86f, h * 0.38f)
                        lineTo(w * 0.68f, h * 0.20f)
                        close()
                    }
                drawPath(p, color = tint, style = stroke)
            }
            MirrorLookCategory.EYEWEAR -> {
                drawCircle(
                    tint,
                    radius = w * 0.18f,
                    center = Offset(w * 0.28f, h * 0.54f),
                    style = stroke,
                )
                drawCircle(
                    tint,
                    radius = w * 0.18f,
                    center = Offset(w * 0.72f, h * 0.54f),
                    style = stroke,
                )
                drawLine(
                    tint,
                    Offset(w * 0.46f, h * 0.52f),
                    Offset(w * 0.54f, h * 0.52f),
                    stroke.width,
                )
            }
            MirrorLookCategory.HATS -> {
                drawArc(
                    color = tint,
                    startAngle = 180f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.22f, h * 0.28f),
                    size = Size(w * 0.56f, h * 0.52f),
                    style = stroke,
                )
                drawLine(
                    tint,
                    Offset(w * 0.10f, h * 0.56f),
                    Offset(w * 0.90f, h * 0.56f),
                    stroke.width,
                )
            }
            MirrorLookCategory.SHOES -> {
                val p =
                    Path().apply {
                        moveTo(w * 0.16f, h * 0.42f)
                        lineTo(w * 0.42f, h * 0.42f)
                        lineTo(w * 0.54f, h * 0.56f)
                        lineTo(w * 0.86f, h * 0.60f)
                        lineTo(w * 0.86f, h * 0.76f)
                        lineTo(w * 0.16f, h * 0.76f)
                        close()
                    }
                drawPath(p, color = tint, style = stroke)
            }
            MirrorLookCategory.PROPS -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(w * 0.22f, h * 0.30f),
                    size = Size(w * 0.46f, h * 0.48f),
                    cornerRadius = CornerRadius(w * 0.08f, w * 0.08f),
                    style = stroke,
                )
                drawArc(
                    color = tint,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(w * 0.58f, h * 0.38f),
                    size = Size(w * 0.24f, h * 0.28f),
                    style = stroke,
                )
            }
            MirrorLookCategory.MOOD -> {
                drawCircle(
                    tint,
                    radius = w * 0.38f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = stroke,
                )
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.38f, h * 0.42f))
                drawCircle(tint, radius = w * 0.045f, center = Offset(w * 0.62f, h * 0.42f))
                drawArc(
                    color = tint,
                    startAngle = 25f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(w * 0.34f, h * 0.42f),
                    size = Size(w * 0.32f, h * 0.26f),
                    style = stroke,
                )
            }
        }
    }
}
