package co.fallsoft.vipi.immersion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiPalette
import java.util.Locale

internal sealed interface GrammarPackTileState {
    data object Idle : GrammarPackTileState

    data class Downloading(val progress: Float) : GrammarPackTileState

    data object Installed : GrammarPackTileState

    data object Failed : GrammarPackTileState
}

internal data class OfflinePacksGridState(
    val orderedLangs: List<String>,
    val activeLang: String,
    val installedCodes: Set<String>,
    val showAllMenu: Boolean,
    val tileStateFor: (String) -> GrammarPackTileState,
    val sizeLabelFor: (String) -> String,
)

internal data class OfflinePacksGridActions(
    val onToggleAllMenu: () -> Unit,
    val onDismissAllMenu: () -> Unit,
    val onSelectLanguage: (String) -> Unit,
    val onTapPack: (String, GrammarPackTileState) -> Unit,
    val onRequestRemove: (String) -> Unit,
)

@Composable
internal fun ConfirmRemovePackDialog(
    code: String,
    palette: VipiPalette,
    onDismiss: () -> Unit,
    onConfirmRemove: () -> Unit,
) {
    val name = localizedGrammarLanguageName(code)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Text(
                text = stringResource(R.string.grammar_packs_remove_title),
                color = palette.ink,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Text(
                text = stringResource(R.string.grammar_packs_remove_action, name),
                color = palette.secondary,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmRemove) {
                Text(
                    text = stringResource(R.string.grammar_packs_remove_confirm),
                    color = palette.failed,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.grammar_packs_cancel), color = palette.ink)
            }
        },
    )
}

@Composable
internal fun StudioTopBar(palette: VipiPalette, onDismiss: () -> Unit) {
    val closeDesc = stringResource(R.string.grammar_close)
    Row(
        modifier =
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.grammar_packs_title),
                color = palette.ink,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Text(
                text = stringResource(R.string.grammar_offline_badge),
                color = palette.practiceInk,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(palette.practiceFill)
                        .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        GrammarIconAction(
            icon = Icons.Outlined.Close,
            description = closeDesc,
            tint = palette.secondary,
            onClick = onDismiss,
            tag = "grammar-packs-close-btn",
        )
    }
}

@Composable
internal fun TryAPinchStudioCard(
    activeLang: String,
    activeSentence: String,
    isRtl: Boolean,
    showInlineBreakdown: Boolean,
    palette: VipiPalette,
    onToggleInline: () -> Unit,
    onExpandInline: () -> Unit,
    onCollapseInline: () -> Unit,
    onOpenFull: () -> Unit,
) {
    val pinchA11y = stringResource(R.string.grammar_packs_pinch_a11y)
    val layoutDir = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, palette.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.TouchApp,
                    contentDescription = null,
                    tint = palette.ink,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.grammar_packs_try_pinch_title),
                    color = palette.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = localizedGrammarLanguageName(activeLang),
                    color = palette.action,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier =
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(palette.canvas)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            Surface(
                color = palette.incoming,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .grammarPinchZoom(
                            currentLevel =
                                if (showInlineBreakdown) GrammarZoomLevel.INLINE.value
                                else GrammarZoomLevel.RESTING.value,
                            enabled = true,
                            accessibilityLabel = pinchA11y,
                            onZoomLevelChange = { nextLevel ->
                                when (nextLevel) {
                                    GrammarZoomLevel.FULL.value -> onOpenFull()
                                    GrammarZoomLevel.INLINE.value -> onExpandInline()
                                    GrammarZoomLevel.RESTING.value -> onCollapseInline()
                                    else -> onCollapseInline()
                                }
                            },
                        )
                        .clickable(role = Role.Button, onClick = onToggleInline)
                        .testTag("grammar-lab-demo-bubble"),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDir) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = activeSentence,
                            color = palette.ink,
                            fontSize = 19.sp,
                            lineHeight = 26.sp,
                            fontFamily = if (isRtl) FontFamily.Default else FontFamily.Serif,
                            fontWeight = FontWeight.Medium,
                            textAlign = if (isRtl) TextAlign.End else TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.OpenInFull,
                                contentDescription = null,
                                tint = palette.secondary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(R.string.grammar_packs_pinch_hint),
                                color = palette.secondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedButton(
                    onClick = onExpandInline,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, palette.separator),
                    colors =
                        ButtonDefaults.outlinedButtonColors(
                            containerColor = palette.canvas,
                            contentColor = palette.ink,
                        ),
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("grammar-lab-inline-button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.grammar_packs_preview_1x),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Button(
                    onClick = onOpenFull,
                    shape = RoundedCornerShape(999.dp),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.action,
                            contentColor = palette.onAction,
                        ),
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("grammar-lab-full-button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInFull,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.grammar_packs_open_2x),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun CustomSentenceDisclosureCard(
    expanded: Boolean,
    draft: String,
    isRtl: Boolean,
    palette: VipiPalette,
    onToggle: () -> Unit,
    onDraftChange: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(0.9.dp, palette.separator),
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button, onClick = onToggle),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(R.string.grammar_packs_custom_sentence),
                    color = palette.secondary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector =
                        if (expanded) Icons.Outlined.KeyboardArrowUp
                        else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        if (expanded) {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = onDraftChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.grammar_packs_custom_placeholder),
                            color = palette.secondary,
                        )
                    },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = palette.surface,
                            unfocusedContainerColor = palette.surface,
                            focusedTextColor = palette.ink,
                            unfocusedTextColor = palette.ink,
                            focusedBorderColor = palette.action,
                            unfocusedBorderColor = palette.separator,
                        ),
                    modifier = Modifier.fillMaxWidth().testTag("grammar-lab-input"),
                )
            }
        }
    }
}

@Composable
internal fun OfflinePacksGridSection(
    state: OfflinePacksGridState,
    actions: OfflinePacksGridActions,
    palette: VipiPalette,
    isDark: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.grammar_packs_section_title),
                color = palette.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            Box {
                Row(
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(role = Role.Button, onClick = actions.onToggleAllMenu)
                            .padding(horizontal = 8.dp)
                            .testTag("grammar-lab-all-languages"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text =
                            stringResource(
                                R.string.grammar_packs_all_count,
                                state.orderedLangs.size,
                            ),
                        color = palette.action,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(16.dp),
                    )
                }
                DropdownMenu(
                    expanded = state.showAllMenu,
                    onDismissRequest = actions.onDismissAllMenu,
                    modifier = Modifier.heightIn(max = 360.dp),
                ) {
                    state.orderedLangs.forEach { code ->
                        val suffix = if (code in state.installedCodes) " ✓" else ""
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text =
                                        "${localizedGrammarLanguageName(code)} (${code.uppercase(Locale.ROOT)})$suffix",
                                    fontWeight =
                                        if (code == state.activeLang) FontWeight.Bold
                                        else FontWeight.Normal,
                                )
                            },
                            onClick = {
                                actions.onDismissAllMenu()
                                actions.onSelectLanguage(code)
                            },
                        )
                    }
                }
            }
        }

        val visibleRows = remember(state.orderedLangs) { state.orderedLangs.take(12).chunked(2) }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            visibleRows.forEach { rowCodes ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    rowCodes.forEach { code ->
                        val tileState = state.tileStateFor(code)
                        GrammarPackTile(
                            code = code,
                            isSelected = code == state.activeLang,
                            tileState = tileState,
                            sizeText = state.sizeLabelFor(code),
                            palette = palette,
                            isDark = isDark,
                            onTap = { actions.onTapPack(code, tileState) },
                            onRequestRemove = { actions.onRequestRemove(code) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (rowCodes.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun GrammarPackTile(
    code: String,
    isSelected: Boolean,
    tileState: GrammarPackTileState,
    sizeText: String,
    palette: VipiPalette,
    isDark: Boolean,
    onTap: () -> Unit,
    onRequestRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val installedAccent = GrammarPosRole.MODIFIER.accent(isDark)
    val subtitle =
        when (tileState) {
            GrammarPackTileState.Installed ->
                if (sizeText.isNotEmpty()) {
                    stringResource(R.string.grammar_packs_installed_size, sizeText)
                } else {
                    stringResource(R.string.grammar_packs_ready_offline)
                }
            is GrammarPackTileState.Downloading ->
                stringResource(
                    R.string.grammar_downloading,
                    (tileState.progress.coerceIn(0f, 1f) * 100f).toInt(),
                )
            GrammarPackTileState.Failed -> stringResource(R.string.grammar_retry)
            GrammarPackTileState.Idle ->
                if (sizeText.isNotEmpty()) {
                    stringResource(R.string.grammar_packs_download_size, sizeText)
                } else {
                    stringResource(R.string.grammar_packs_download_short)
                }
        }
    val displayName = localizedGrammarLanguageName(code)
    val removeDesc = stringResource(R.string.grammar_packs_remove_action, displayName)

    Box(modifier = modifier) {
        Surface(
            color = palette.surface,
            shape = RoundedCornerShape(16.dp),
            border =
                BorderStroke(
                    width = if (isSelected) 1.5.dp else 0.9.dp,
                    color = if (isSelected) palette.action else palette.separator,
                ),
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 96.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button, onClick = onTap)
                    .semantics { selected = isSelected }
                    .testTag("grammar-lab-lang-$code"),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = code.uppercase(Locale.ROOT),
                        color = if (isSelected) palette.action else palette.secondary,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier =
                            Modifier.clip(CircleShape)
                                .background(palette.canvas)
                                .padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                    Spacer(Modifier.weight(1f))
                    when (tileState) {
                        GrammarPackTileState.Installed ->
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = installedAccent,
                                modifier = Modifier.size(18.dp),
                            )
                        is GrammarPackTileState.Downloading ->
                            CircularProgressIndicator(
                                progress = { tileState.progress.coerceIn(0.05f, 1f) },
                                color = palette.action,
                                trackColor = palette.separator,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        GrammarPackTileState.Failed ->
                            Icon(
                                imageVector = Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = palette.failed,
                                modifier = Modifier.size(18.dp),
                            )
                        GrammarPackTileState.Idle ->
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = null,
                                tint = palette.action,
                                modifier = Modifier.size(18.dp),
                            )
                    }
                }
                Text(
                    text = displayName,
                    color = palette.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    color =
                        if (tileState == GrammarPackTileState.Installed) installedAccent
                        else if (tileState == GrammarPackTileState.Failed) palette.failed
                        else palette.secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier.padding(
                            end = if (tileState == GrammarPackTileState.Installed) 32.dp else 0.dp
                        ),
                )
            }
        }
        if (tileState == GrammarPackTileState.Installed) {
            Box(
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onRequestRemove)
                        .semantics { contentDescription = removeDesc }
                        .testTag("grammar-pack-remove-$code"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
