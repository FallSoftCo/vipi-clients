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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
    val density = LocalDensity.current
    val grainBrush =
        co.fallsoft.vipi.horizon.rememberHorizonPaperGrain(
            densityScale = density.density,
            ink = colors.ink,
            darkTheme = colors.isDark,
        )

    Box(modifier = modifier.fillMaxSize().background(colors.canvas).background(grainBrush)) {
        Column(modifier = Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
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
                            colors.horizonSky.skyTop.copy(alpha = 0.56f),
                            colors.horizonSky.skyMid.copy(alpha = 0.24f),
                            colors.canvas.copy(alpha = 0f),
                        )
                    )
                )
                .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Surface(
                color = colors.surface.copy(alpha = 0.72f),
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 2.dp,
                modifier =
                    Modifier.defaultMinSize(minHeight = 42.dp).clickable(onClick = onStepMirror),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        mirrorDesc,
                        color = colors.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.me_space_title),
                    color = colors.ink,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                )
                Text(
                    text = stringResource(store.activeTheme.titleRes),
                    color = colors.secondaryInk,
                    fontSize = 12.sp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Surface(
                    color = colors.surface.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(999.dp),
                    shadowElevation = 2.dp,
                    modifier =
                        Modifier.defaultMinSize(minHeight = 42.dp)
                            .clickable(onClick = onStepAloneTime),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                    ) {
                        Text(
                            aloneDesc,
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            tint = colors.ink,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }

                IconButton(
                    onClick = { store.openThemePicker() },
                    modifier = Modifier.size(42.dp).semantics { contentDescription = themesDesc },
                ) {
                    Icon(
                        Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = colors.accentSwatch,
                    )
                }

                IconButton(
                    onClick = { store.openDirectory() },
                    modifier = Modifier.size(42.dp).semantics { contentDescription = moreDesc },
                ) {
                    Icon(Icons.Outlined.MoreHoriz, contentDescription = null, tint = colors.ink)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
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
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(
                            if (store.isHoldingToReveal) colors.actionFill
                            else colors.surface.copy(alpha = 0.72f)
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
                        .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = stringResource(R.string.me_space_hold_to_reveal),
                    color = if (store.isHoldingToReveal) colors.onAction else colors.ink,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(thickness = 0.6.dp, color = colors.separator.copy(alpha = 0.55f))
    }
}

@Composable
private fun MeSpaceUndoBar(
    undoDepth: Int,
    colors: MeThemeResolvedColors,
    onUndo: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(R.string.me_space_undo_count, undoDepth),
                color = colors.secondaryInk,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
            TextButton(
                onClick = onUndo,
                modifier = Modifier.defaultMinSize(minHeight = 44.dp),
            ) {
                Icon(
                    Icons.Outlined.Undo,
                    contentDescription = null,
                    tint = colors.accentSwatch,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = stringResource(R.string.me_space_undo_count, undoDepth),
                    color = colors.accentSwatch,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = colors.separator.copy(alpha = 0.55f))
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
                Text(
                    text = stringResource(R.string.me_empty_welcome),
                    color = colors.secondaryInk,
                    fontSize = 16.sp,
                    lineHeight = 25.sp,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 20.dp),
                )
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
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Surface(
                    color = colors.noteBubbleFill,
                    shape =
                        RoundedCornerShape(
                            topStart = 20.dp,
                            topEnd = 20.dp,
                            bottomStart = 20.dp,
                            bottomEnd = 6.dp,
                        ),
                    shadowElevation = 3.dp,
                ) {
                    Text(
                        text = entry.text,
                        color = colors.ink,
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
                if (entry.cueChips.isNotEmpty()) {
                    FlowRow(
                        modifier = Modifier.padding(top = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (chip in entry.cueChips) {
                            Surface(
                                color = colors.surface.copy(alpha = 0.85f),
                                shape = RoundedCornerShape(999.dp),
                                shadowElevation = 1.dp,
                                modifier =
                                    Modifier.defaultMinSize(minHeight = 38.dp).clickable {
                                        store.activateCueChip(
                                            entry = entry,
                                            chip = chip,
                                            onOpenPeerChat = onOpenPeerChat,
                                        )
                                    },
                            ) {
                                Text(
                                    text = chip.label,
                                    color = colors.ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier =
                                        Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        MeTimelineEntryKind.CHECKLIST -> {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                HorizontalDivider(thickness = 0.6.dp, color = colors.separator.copy(alpha = 0.55f))
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.me_composer_mode_checklist).uppercase(),
                    color = colors.accentSwatch,
                    fontSize = 11.sp,
                    letterSpacing = 1.0.sp,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                entry.checklistItems.forEachIndexed { idx, item ->
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .defaultMinSize(minHeight = 44.dp)
                                .clickable { store.toggleChecklistItem(entry.id, idx) }
                                .padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector =
                                if (item.checked) Icons.Outlined.CheckBox
                                else Icons.Outlined.CheckBoxOutlineBlank,
                            contentDescription = null,
                            tint = if (item.checked) colors.accentSwatch else colors.secondaryInk,
                        )
                        Spacer(Modifier.width(12.dp))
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
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(thickness = 0.6.dp, color = colors.separator.copy(alpha = 0.55f))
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
            Box(
                modifier =
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(colors.botCardFill.copy(alpha = 0.78f))
                        .padding(horizontal = 14.dp, vertical = 7.dp)
            ) {
                Text(
                    text = receiptLabel,
                    color = colors.secondaryInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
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
        color = colors.botCardFill.copy(alpha = 0.72f),
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = entry.text,
                color = colors.ink,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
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
                        shape = RoundedCornerShape(999.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp),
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
                Surface(
                    color = colors.surface.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(999.dp),
                    modifier =
                        Modifier.defaultMinSize(minHeight = 44.dp).clickable {
                            store.keepPromptAsJournalNote(entry.id, entry.text)
                        },
                ) {
                    Text(
                        text = stringResource(R.string.me_keep_as_note_action),
                        color = colors.ink,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 11.dp),
                    )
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

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                    MeComposerMode.NOTE to R.string.me_composer_mode_note,
                    MeComposerMode.CHECKLIST to R.string.me_composer_mode_checklist,
                )
                .forEach { (mode, labelRes) ->
                    val selected = store.composerMode == mode
                    Box(
                        modifier =
                            Modifier.clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (selected) colors.actionFill
                                    else colors.botCardFill.copy(alpha = 0.72f)
                                )
                                .clickable { store.setComposerModeValue(mode) }
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(labelRes),
                            color = if (selected) colors.onAction else colors.ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
        }
        Surface(
            color = colors.surface.copy(alpha = 0.96f),
            shape = RoundedCornerShape(24.dp),
            shadowElevation = 8.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val placeholderText =
                    if (store.composerMode == MeComposerMode.CHECKLIST) {
                        stringResource(R.string.me_composer_add_item)
                    } else {
                        store.resolveChrome("composer")
                    }
                TextField(
                    value = draftText,
                    onValueChange = { draftText = it },
                    placeholder = { Text(placeholderText, color = colors.secondaryInk) },
                    modifier = Modifier.weight(1f),
                    colors =
                        TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = colors.ink,
                            unfocusedTextColor = colors.ink,
                        ),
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
                    shape = RoundedCornerShape(999.dp),
                    elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 46.dp),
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
