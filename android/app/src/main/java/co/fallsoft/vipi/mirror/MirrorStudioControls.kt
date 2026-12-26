package co.fallsoft.vipi.mirror

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CardGiftcard
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiPalette

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MirrorWardrobeSection(
    draft: MirrorIdentityDescriptor,
    catalog: MirrorCatalog,
    selectedTab: MirrorWardrobeTab,
    previewClipId: String,
    onSelectTab: (MirrorWardrobeTab) -> Unit,
    onEquipPart: (String, String?) -> Unit,
    onSelectExpression: (MirrorExpression?) -> Unit,
    onSelectClip: (String) -> Unit,
) {
    val palette = vipiPalette()
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.mirror_slot_wardrobe_section),
            color = palette.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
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

        if (selectedTab == MirrorWardrobeTab.EXPRESSION) {
            val activeExpr = MirrorStudioCatalog.activeExpression(draft)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                MirrorSelectablePill(
                    label = stringResource(R.string.mirror_part_none),
                    selected = activeExpr == null,
                    onClick = { onSelectExpression(null) },
                )
                for (expr in MirrorExpression.entries) {
                    MirrorSelectablePill(
                        label = stringResource(MirrorStudioCatalog.expressionTitleRes(expr)),
                        selected = activeExpr == expr,
                        onClick = { onSelectExpression(expr) },
                    )
                }
            }
            Text(
                text = stringResource(R.string.mirror_pose_section_title),
                color = palette.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (clipId in MirrorStudioCatalog.STUDIO_POSE_CLIPS) {
                    if (clipId !in catalog.clips) continue
                    MirrorSelectablePill(
                        label = stringResource(MirrorStudioCatalog.clipLabelRes(clipId)),
                        selected = previewClipId == clipId,
                        onClick = { onSelectClip(clipId) },
                    )
                }
            }
            return@Column
        }

        val speciesDefaults = catalog.species[draft.speciesId]?.defaultParts.orEmpty()
        for (group in MirrorStudioCatalog.slotGroupsForTab(selectedTab)) {
            group.headingRes?.let { headingRes ->
                Text(
                    text = stringResource(headingRes),
                    color = palette.secondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            val explicit = draft.parts[group.slot]
            val currentPartId =
                when {
                    explicit == MirrorPolicy.REMOVED_PART_SENTINEL -> null
                    explicit != null -> explicit
                    else ->
                        speciesDefaults[group.slot]?.takeUnless {
                            MirrorStudioCatalog.isAnatomyDefaultPart(it, group.slot, catalog)
                        }
                }
            val partsForSlot =
                MirrorStudioCatalog.wardrobePartsForSlot(catalog, group.slot, draft.speciesId)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (group.allowNone) {
                    MirrorSelectablePill(
                        label = stringResource(R.string.mirror_part_none),
                        selected = currentPartId == null,
                        onClick = { onEquipPart(group.slot, null) },
                    )
                }
                for (part in partsForSlot) {
                    MirrorSelectablePill(
                        label = part.name,
                        selected = currentPartId == part.partId,
                        onClick = { onEquipPart(group.slot, part.partId) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MirrorTintPaletteSection(
    draft: MirrorIdentityDescriptor,
    selectedChannel: MirrorTintChannel,
    onSelectChannel: (MirrorTintChannel) -> Unit,
    onSelectTint: (String, String) -> Unit,
    onResetTints: () -> Unit,
) {
    val palette = vipiPalette()
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.mirror_tints_section_title),
                color = palette.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (draft.tints.isNotEmpty()) {
                TextButton(
                    onClick = onResetTints,
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                ) {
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
internal fun MirrorIdentityModeSection(
    selectedMode: MirrorIdentityMode,
    onSelectMode: (MirrorIdentityMode) -> Unit,
) {
    val palette = vipiPalette()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = stringResource(R.string.mirror_mode_section_title),
            color = palette.ink,
            fontSize = 16.sp,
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
                            .padding(horizontal = 8.dp, vertical = 10.dp),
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
internal fun MirrorGiftActionsBar(onExportGift: () -> Unit, onOpenTryOn: () -> Unit) {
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
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 13.dp),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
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
internal fun MirrorSelectablePill(
    label: String,
    selected: Boolean,
    role: Role = Role.RadioButton,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.defaultMinSize(minHeight = 44.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) palette.action else palette.surface.copy(alpha = 0.78f))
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
                .padding(horizontal = 15.dp, vertical = 10.dp),
    ) {
        Text(
            text = label,
            color = if (selected) palette.onAction else palette.ink,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}
