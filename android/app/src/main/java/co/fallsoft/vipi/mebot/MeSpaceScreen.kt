package co.fallsoft.vipi.mebot

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled

/** Navigation & host callbacks for Floor `-1` `"Me"`. */
data class MeSpaceCallbacks(
    val onStepLeadingMirror: () -> Unit = {},
    val onStepTrailingAloneTime: () -> Unit = {},
    val onOpenPeerChat: (String) -> Unit = {},
    val onSelectDirectoryDestination: (MeDirectoryDestination) -> Unit = {},
)

/**
 * Floor `-1` `"Me"` personal endless-scroll chat, journal & braindump, 15-step Undo, free App
 * Themes switcher, and `⋯` directory fallback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeSpaceScreen(
    store: MeSpaceStore,
    sanctuaryActive: Boolean = false,
    callbacks: MeSpaceCallbacks = MeSpaceCallbacks(),
    modifier: Modifier = Modifier,
) {
    val colors =
        remember(store.activeTheme, sanctuaryActive) {
            store.activeTheme.resolveColors(sanctuaryDesaturated = sanctuaryActive)
        }
    val motionEnabled = rememberVipiMotionEnabled()
    val view = LocalView.current

    Column(
        modifier =
            modifier.fillMaxSize().background(colors.canvas).navigationBarsPadding().imePadding()
    ) {
        MeSpaceHeaderBar(
            store = store,
            colors = colors,
            onStepMirror = {
                VipiHaptics.selectionTick(view)
                callbacks.onStepLeadingMirror()
            },
            onStepAloneTime = {
                VipiHaptics.selectionTick(view)
                callbacks.onStepTrailingAloneTime()
            },
        )

        AnimatedVisibility(
            visible = store.undoDepth > 0,
            enter = VipiMotion.bannerEnter(motionEnabled),
            exit = VipiMotion.bannerExit(motionEnabled),
        ) {
            MeSpaceUndoBar(
                undoDepth = store.undoDepth,
                colors = colors,
                onUndo = {
                    VipiHaptics.selectionTick(view)
                    store.undoLast()
                },
            )
        }

        MeSpaceTimeline(
            store = store,
            colors = colors,
            onOpenPeerChat = callbacks.onOpenPeerChat,
            modifier = Modifier.weight(1f),
        )

        MeSpaceComposer(
            store = store,
            colors = colors,
            onCommitted = { VipiHaptics.sendCommit(view) },
        )
    }

    if (store.isThemePickerOpen) {
        ModalBottomSheet(
            onDismissRequest = { store.dismissThemePicker() },
            containerColor = colors.surface,
            contentColor = colors.ink,
        ) {
            MeSpaceThemePickerSheetContent(
                activeTheme = store.activeTheme,
                colors = colors,
                onSelectTheme = { chosen ->
                    VipiHaptics.selectionTick(view)
                    store.selectTheme(chosen)
                    store.dismissThemePicker()
                },
            )
        }
    }

    if (store.isDirectoryOpen) {
        ModalBottomSheet(
            onDismissRequest = { store.dismissDirectory() },
            containerColor = colors.surface,
            contentColor = colors.ink,
        ) {
            MeSpaceDirectorySheetContent(
                colors = colors,
                onPick = { dest ->
                    VipiHaptics.selectionTick(view)
                    store.dismissDirectory()
                    when (dest) {
                        MeDirectoryDestination.APP_THEMES -> store.openThemePicker()
                        MeDirectoryDestination.MIRROR -> callbacks.onStepLeadingMirror()
                        MeDirectoryDestination.ALONE_TIME -> callbacks.onStepTrailingAloneTime()
                        else -> callbacks.onSelectDirectoryDestination(dest)
                    }
                },
            )
        }
    }
}

@Composable
private fun MeSpaceHeaderBar(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    onStepMirror: () -> Unit,
    onStepAloneTime: () -> Unit,
) {
    val mirrorDesc = stringResource(R.string.me_space_step_mirror)
    val aloneDesc = stringResource(R.string.me_space_step_alone_time)
    val moreDesc = stringResource(R.string.me_space_more_directory)
    val themesDesc = stringResource(R.string.me_space_themes_title)

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            colors.horizonSky.skyTop.copy(alpha = 0.42f),
                            colors.horizonSky.skyMid.copy(alpha = 0.22f),
                            colors.canvas,
                        )
                    )
                )
                .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            OutlinedButton(
                onClick = onStepMirror,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.separator),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    mirrorDesc,
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.me_space_title),
                    color = colors.ink,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(store.activeTheme.titleRes),
                    color = colors.secondaryInk,
                    fontSize = 12.sp,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = onStepAloneTime,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.separator),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        aloneDesc,
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(16.dp),
                    )
                }

                IconButton(
                    onClick = { store.openThemePicker() },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = themesDesc },
                ) {
                    Icon(
                        Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = colors.accentSwatch,
                    )
                }

                IconButton(
                    onClick = { store.openDirectory() },
                    modifier = Modifier.size(48.dp).semantics { contentDescription = moreDesc },
                ) {
                    Icon(Icons.Outlined.MoreHoriz, contentDescription = null, tint = colors.ink)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.me_space_subtitle),
                color = colors.secondaryInk,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier =
                    Modifier.clip(RoundedCornerShape(12.dp))
                        .background(
                            if (store.isHoldingToReveal) colors.actionFill else colors.botCardFill
                        )
                        .pointerInput(store) {
                            detectTapGestures(
                                onPress = {
                                    store.setHoldingToRevealValue(true)
                                    tryAwaitRelease()
                                    store.setHoldingToRevealValue(false)
                                }
                            )
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.me_space_hold_to_reveal),
                    color = if (store.isHoldingToReveal) colors.onAction else colors.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MeSpaceUndoBar(
    undoDepth: Int,
    colors: MeThemeResolvedColors,
    onUndo: () -> Unit,
) {
    Surface(
        color = colors.botCardFill,
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.me_space_undo_count, undoDepth),
                color = colors.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            TextButton(
                onClick = onUndo,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Icon(
                    Icons.Outlined.Undo,
                    contentDescription = null,
                    tint = colors.accentSwatch,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.me_space_undo_count, undoDepth),
                    color = colors.accentSwatch,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun MeSpaceTimeline(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    onOpenPeerChat: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (store.timeline.isEmpty()) {
            item(key = "welcome-empty") {
                Surface(
                    color = colors.botCardFill,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, colors.separator),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.me_empty_welcome),
                        color = colors.secondaryInk,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        items(store.timeline, key = { it.id }) { entry ->
            MeSpaceTimelineRow(
                entry = entry,
                store = store,
                colors = colors,
                onOpenPeerChat = onOpenPeerChat,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeSpaceTimelineRow(
    entry: MeTimelineEntry,
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    onOpenPeerChat: (String) -> Unit,
) {
    when (entry.kind) {
        MeTimelineEntryKind.JOURNAL_NOTE -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.End,
            ) {
                Surface(
                    color = colors.noteBubbleFill,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, colors.separator),
                ) {
                    Text(
                        text = entry.text,
                        color = colors.ink,
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                    )
                }
                if (entry.cueChips.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (chip in entry.cueChips) {
                            OutlinedButton(
                                onClick = {
                                    store.activateCueChip(
                                        entry = entry,
                                        chip = chip,
                                        onOpenPeerChat = onOpenPeerChat,
                                    )
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, colors.separator),
                                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
                            ) {
                                Text(chip.label, color = colors.ink, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
        MeTimelineEntryKind.CHECKLIST -> {
            Surface(
                color = colors.surface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, colors.separator),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = stringResource(R.string.me_composer_mode_checklist),
                        color = colors.accentSwatch,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    entry.checklistItems.forEachIndexed { idx, item ->
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .defaultMinSize(minHeight = 44.dp)
                                    .clickable { store.toggleChecklistItem(entry.id, idx) }
                                    .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector =
                                    if (item.checked) Icons.Outlined.CheckBox
                                    else Icons.Outlined.CheckBoxOutlineBlank,
                                contentDescription = null,
                                tint =
                                    if (item.checked) colors.accentSwatch else colors.secondaryInk,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = item.text,
                                color = if (item.checked) colors.secondaryInk else colors.ink,
                                textDecoration =
                                    if (item.checked) TextDecoration.LineThrough
                                    else TextDecoration.None,
                                fontSize = 16.sp,
                            )
                        }
                    }
                }
            }
        }
        MeTimelineEntryKind.PROMPT_CARD -> {
            MeSpacePromptCard(entry = entry, store = store, colors = colors)
        }
        MeTimelineEntryKind.COMMAND_RECEIPT -> {
            val receiptLabel =
                when (entry.intentWire) {
                    "app_theme_switch" -> {
                        val theme = MeSpaceAppTheme.fromWire(entry.text)
                        stringResource(
                            R.string.me_receipt_theme_switched,
                            stringResource(theme.titleRes),
                        )
                    }
                    MeBotIntent.UNDO_LAST.wire -> stringResource(R.string.me_receipt_undone)
                    else -> stringResource(R.string.me_receipt_action_applied, entry.text)
                }
            Surface(
                color = colors.botCardFill,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, colors.separator),
            ) {
                Text(
                    text = receiptLabel,
                    color = colors.secondaryInk,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeSpacePromptCard(
    entry: MeTimelineEntry,
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
) {
    Surface(
        color = colors.botCardFill,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = entry.text,
                color = colors.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val options =
                    entry.disambiguationOptions.ifEmpty {
                        listOfNotNull(entry.pendingConfirmIntent)
                    }
                for (option in options) {
                    Button(
                        onClick = {
                            store.confirmStructuredIntent(
                                intent = option,
                                slotPatch = entry.pendingConfirmSlots ?: MeBotSlots(),
                            )
                        },
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = colors.actionFill,
                                contentColor = colors.onAction,
                            ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(
                            text =
                                if (entry.disambiguationOptions.isEmpty()) {
                                    stringResource(R.string.me_confirm_action)
                                } else {
                                    option.wire.replace('_', ' ')
                                }
                        )
                    }
                }
                OutlinedButton(
                    onClick = { store.keepPromptAsJournalNote(entry.id, entry.text) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.separator),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(stringResource(R.string.me_keep_as_note_action), color = colors.ink)
                }
            }
        }
    }
}

@Composable
private fun MeSpaceComposer(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    onCommitted: () -> Unit,
) {
    var draftText by rememberSaveable { mutableStateOf("") }

    Surface(
        color = colors.surface,
        border = BorderStroke(1.dp, colors.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = store.composerMode == MeComposerMode.NOTE,
                    onClick = { store.setComposerModeValue(MeComposerMode.NOTE) },
                    label = { Text(stringResource(R.string.me_composer_mode_note)) },
                )
                FilterChip(
                    selected = store.composerMode == MeComposerMode.CHECKLIST,
                    onClick = { store.setComposerModeValue(MeComposerMode.CHECKLIST) },
                    label = { Text(stringResource(R.string.me_composer_mode_checklist)) },
                )
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val placeholderText =
                    if (store.composerMode == MeComposerMode.CHECKLIST) {
                        stringResource(R.string.me_composer_add_item)
                    } else {
                        store.resolveChrome("composer")
                    }
                OutlinedTextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text(placeholderText, color = colors.secondaryInk) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    maxLines = 4,
                )
                Button(
                    onClick = {
                        val current = draftText.trim()
                        if (current.isNotEmpty()) {
                            if (store.composerMode == MeComposerMode.CHECKLIST) {
                                val lines =
                                    current
                                        .split(Regex("[,\\n]+"))
                                        .map { it.removePrefix("-").removePrefix("[ ]").trim() }
                                        .filter { it.isNotEmpty() }
                                store.submitChecklist(lines)
                            } else {
                                store.processTurn(current)
                            }
                            draftText = ""
                            onCommitted()
                        }
                    },
                    enabled = draftText.isNotBlank(),
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = colors.actionFill,
                            contentColor = colors.onAction,
                        ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(R.string.me_composer_send_action),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun MeSpaceThemePickerSheetContent(
    activeTheme: MeSpaceAppTheme,
    colors: MeThemeResolvedColors,
    onSelectTheme: (MeSpaceAppTheme) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.me_space_themes_title),
            color = colors.ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = stringResource(R.string.me_space_themes_subtitle),
            color = colors.secondaryInk,
            fontSize = 14.sp,
        )
        for (theme in MeSpaceAppTheme.entries) {
            val preview = theme.resolveColors(sanctuaryDesaturated = false)
            val isSelected = theme == activeTheme
            Surface(
                color = preview.canvas,
                shape = RoundedCornerShape(16.dp),
                border =
                    BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) preview.accentSwatch else preview.separator,
                    ),
                modifier =
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).clickable {
                        onSelectTheme(theme)
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(theme.titleRes),
                        color = preview.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier =
                                Modifier.size(width = 64.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                preview.horizonSky.skyTop,
                                                preview.horizonSky.skyMid,
                                                preview.horizonSky.skyHorizon,
                                            )
                                        )
                                    )
                                    .border(1.dp, preview.separator, RoundedCornerShape(12.dp))
                        )
                        Box(
                            modifier =
                                Modifier.size(20.dp)
                                    .clip(CircleShape)
                                    .background(preview.accentSwatch)
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun MeSpaceDirectorySheetContent(
    colors: MeThemeResolvedColors,
    onPick: (MeDirectoryDestination) -> Unit,
) {
    val entries =
        listOf(
            MeDirectoryDestination.APP_THEMES to R.string.me_space_themes_title,
            MeDirectoryDestination.MIRROR to R.string.me_space_step_mirror,
            MeDirectoryDestination.ALONE_TIME to R.string.me_space_step_alone_time,
            MeDirectoryDestination.ROUTINE_AND_ETIQUETTE to R.string.me_directory_routine,
            MeDirectoryDestination.CUSTOM_SOUNDS to R.string.me_directory_sounds,
            MeDirectoryDestination.LEARNED_PHRASES to R.string.me_directory_memory,
            MeDirectoryDestination.HISTORY_BACKUP to R.string.me_directory_backup,
            MeDirectoryDestination.DELETE_ACCOUNT to R.string.me_directory_delete_account,
        )
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.me_directory_title),
            color = colors.ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        for ((dest, labelRes) in entries) {
            val isDestructive = dest == MeDirectoryDestination.DELETE_ACCOUNT
            Surface(
                color = colors.botCardFill,
                shape = RoundedCornerShape(14.dp),
                modifier =
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 50.dp).clickable {
                        onPick(dest)
                    },
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(labelRes),
                        color = if (isDestructive) colors.accentSwatch else colors.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = colors.secondaryInk,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
