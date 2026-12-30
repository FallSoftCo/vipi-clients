package co.fallsoft.vipi.mebot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NightlightRound
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.LocalVipiPalette
import co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect
import co.fallsoft.vipi.ui.ThemeAndWallpaperFullScreen
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiPalette
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Navigation & host callbacks for Floor `-1` `"Me"`. */
data class MeSpaceCallbacks(
    val onStepLeadingMirror: () -> Unit = {},
    val onStepTrailingAloneTime: () -> Unit = {},
    val onOpenPeerChat: (String) -> Unit = {},
    val onSelectDirectoryDestination: (MeDirectoryDestination) -> Unit = {},
    val onReturnToChats: (() -> Unit)? = null,
    val journalGrammarHooks: MeJournalGrammarHooks? = null,
    val productionReflection: MeProductionReflectionConfig? = null,
)

/** Host-injected Grammar pinch-zoom & inline `1×` hooks (keeps `mebot` strictly DAG-clean). */
data class MeJournalGrammarHooks(
    val inlineEntryId: String?,
    val wrapEntry:
        @Composable
        (
            entryId: String,
            text: String,
            inlineExpanded: Boolean,
            content: @Composable () -> Unit,
        ) -> Unit,
    val inlineContent: @Composable (entryId: String, text: String) -> Unit,
)

/** Optional composable slots injected into [MeSpaceScreen]. */
data class MeSpaceScreenSlots(
    val wizardContent: (@Composable () -> Unit)? = null,
    val portraitBadgeContent: (@Composable () -> Unit)? = null,
    val profileHeaderContent: (@Composable () -> Unit)? = null,
)

/**
 * Floor `-1` `"Me"` personal journal & braindump (modeled on Apple Journal & Insight Timer):
 * - Clean editorial serif `Me` header on left + 3 circular controls on right (`Your Look` live
 *   portrait badge slot, `Alone Time` crescent moon, and `⋯` quiet full-screen overlay).
 * - Insight Timer left date-margin (`MMM` + day + vertical hairline) + open unboxed editorial prose
 *   and inline checkboxes directly on warm paper.
 * - Single floating pill composer with inline checklist toggle (`☑`) and circular send button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeSpaceScreen(
    store: MeSpaceStore,
    sanctuaryActive: Boolean = false,
    callbacks: MeSpaceCallbacks = MeSpaceCallbacks(),
    modifier: Modifier = Modifier,
    slots: MeSpaceScreenSlots = MeSpaceScreenSlots(),
    timelineListState: LazyListState = rememberLazyListState(),
    nestedScrollConnection: NestedScrollConnection? = null,
    topPullOffsetPxProvider: () -> Float = { 0f },
    headerModifier: Modifier = Modifier,
    personalLabel: String = "You",
) {
    val wizardContent = slots.wizardContent
    val portraitBadgeContent = slots.portraitBadgeContent
    val profileHeaderContent = slots.profileHeaderContent
    val colors =
        remember(store.activeTheme, sanctuaryActive) {
            store.activeTheme.resolveColors(sanctuaryDesaturated = sanctuaryActive)
        }
    StatusBarHeaderAppearanceEffect(isDarkHeader = colors.isDark)
    val view = LocalView.current
    val density = LocalDensity.current
    val grainBrush =
        co.fallsoft.vipi.horizon.rememberHorizonPaperGrain(
            densityScale = density.density,
            ink = colors.ink,
            darkTheme = colors.isDark,
        )

    val showingWizard = store.shouldPresentSetupWizard && wizardContent != null
    Box(modifier = modifier.fillMaxSize().background(colors.canvas).background(grainBrush)) {
        if (showingWizard) {
            wizardContent()
        } else {
            val scrollModifier =
                if (nestedScrollConnection != null) Modifier.nestedScroll(nestedScrollConnection)
                else Modifier
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .navigationBarsPadding()
                        .imePadding()
                        .graphicsLayer { translationY = topPullOffsetPxProvider() }
                        .then(scrollModifier)
            ) {
                Box(modifier = Modifier.fillMaxWidth().then(headerModifier)) {
                    if (profileHeaderContent != null) {
                        profileHeaderContent()
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MeSpaceEditorialTopBar(
                                personalLabel = personalLabel,
                                colors = colors,
                                portraitBadgeContent = portraitBadgeContent,
                                onOpenYourLook = {
                                    VipiHaptics.selectionTick(view)
                                    callbacks.onStepLeadingMirror()
                                },
                                onOpenAloneTime = {
                                    VipiHaptics.selectionTick(view)
                                    callbacks.onStepTrailingAloneTime()
                                },
                                onOpenMore = {
                                    VipiHaptics.selectionTick(view)
                                    store.openDirectory()
                                },
                            )
                            MeSpaceHorizonAnchorPill(
                                store = store,
                                colors = colors,
                                onTap = {
                                    VipiHaptics.selectionTick(view)
                                    val initial =
                                        if (store.horizonRhythm.primaryPlaceId == null)
                                            MeWizardStep.PLACE_HORIZON
                                        else MeWizardStep.YOUR_RHYTHM
                                    store.openSetupWizard(initialStep = initial)
                                },
                            )
                        }
                    }
                }

                MeSpaceTimeline(
                    store = store,
                    colors = colors,
                    listState = timelineListState,
                    journalGrammarHooks = callbacks.journalGrammarHooks,
                    modifier = Modifier.weight(1f),
                )

                MeSpaceComposerFooter(
                    store = store,
                    colors = colors,
                    reflection = callbacks.productionReflection,
                    view = view,
                )
            }
        }
        val onReturn = callbacks.onReturnToChats
        if (
            !store.isThemePickerOpen &&
                shouldShowMeReturnToChatsPill(
                    hasProfileHeader = profileHeaderContent != null,
                    hasReturnCallback = onReturn != null,
                    showingWizard = showingWizard,
                ) &&
                onReturn != null
        ) {
            MeReturnToChatsPill(
                colors = colors,
                onClick = {
                    VipiHaptics.selectionTick(view)
                    onReturn()
                },
                modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp, top = 12.dp),
            )
        }

        if (store.isThemePickerOpen) {
            val isDark = vipiPalette().canvas.luminance() < 0.5f
            ThemeAndWallpaperFullScreen(
                activeThemeId = store.activeTheme.themeId,
                activeWallpaper = store.activeWallpaper,
                dark = isDark,
                onSelectTheme = { chosen -> store.selectThemeId(chosen) },
                onSelectWallpaper = { chosen -> store.selectWallpaper(chosen) },
                onBack = { store.dismissThemePicker() },
                applyStatusBarsPadding = false,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    if (store.isDirectoryOpen) {
        Box(
            modifier =
                Modifier.fillMaxSize()
                    .background(colors.canvas.copy(alpha = 0.98f))
                    .clickable(
                        interactionSource =
                            remember {
                                androidx.compose.foundation.interaction.MutableInteractionSource()
                            },
                        indication = null,
                    ) {
                        store.dismissDirectory()
                    }
                    .testTag("me-directory-fullscreen-overlay")
        ) {
            Surface(
                color = colors.canvas,
                contentColor = colors.ink,
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(top = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        androidx.compose.material3.TextButton(
                            onClick = { store.dismissDirectory() }
                        ) {
                            Text(
                                text = stringResource(R.string.inbox_select_done),
                                color = colors.accentSwatch,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    MeSpaceDirectorySheetContent(
                        colors = colors,
                        undoDepth = store.undoDepth,
                        onUndo = {
                            VipiHaptics.selectionTick(view)
                            store.undoLast()
                            store.dismissDirectory()
                        },
                        onReturnToChats =
                            callbacks.onReturnToChats?.let { jump ->
                                {
                                    VipiHaptics.selectionTick(view)
                                    store.dismissDirectory()
                                    jump()
                                }
                            },
                        onPick = { dest ->
                            VipiHaptics.selectionTick(view)
                            store.dismissDirectory()
                            when (dest) {
                                MeDirectoryDestination.SETUP_WIZARD -> store.openSetupWizard()
                                MeDirectoryDestination.APP_THEMES -> store.openThemePicker()
                                MeDirectoryDestination.MIRROR -> callbacks.onStepLeadingMirror()
                                MeDirectoryDestination.ALONE_TIME ->
                                    callbacks.onStepTrailingAloneTime()
                                else -> callbacks.onSelectDirectoryDestination(dest)
                            }
                        },
                    )
                }
            }
        }
    }
}

internal fun shouldShowMeReturnToChatsPill(
    hasProfileHeader: Boolean,
    hasReturnCallback: Boolean,
    showingWizard: Boolean,
): Boolean = hasProfileHeader && hasReturnCallback && !showingWizard

@Composable
private fun MeReturnToChatsPill(
    colors: MeThemeResolvedColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.nav_chats)
    val contentTint = if (colors.isDark) Color.White else colors.ink
    Surface(
        shape = CircleShape,
        color = colors.canvas.copy(alpha = if (colors.isDark) 0.56f else 0.78f),
        border = BorderStroke(0.75.dp, colors.separator.copy(alpha = 0.65f)),
        modifier =
            modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label }
                .testTag("floor-minus1-return-to-chats"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                color = contentTint,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun MeSpaceEditorialTopBar(
    personalLabel: String,
    colors: MeThemeResolvedColors,
    portraitBadgeContent: (@Composable () -> Unit)?,
    onOpenYourLook: () -> Unit,
    onOpenAloneTime: () -> Unit,
    onOpenMore: () -> Unit,
) {
    val lookA11y = stringResource(R.string.me_open_your_look_a11y)
    val aloneA11y = stringResource(R.string.me_space_step_alone_time)
    val moreA11y = stringResource(R.string.me_space_more_directory)

    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(start = 20.dp, end = 18.dp, top = 14.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = resolvePersonalFloorLabel(personalLabel),
            color = colors.ink,
            fontSize = 31.sp,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(colors.surface, CircleShape)
                        .border(1.5.dp, colors.accentSwatch.copy(alpha = 0.55f), CircleShape)
                        .semantics {
                            contentDescription = lookA11y
                            role = Role.Button
                        }
                        .clickable(onClick = onOpenYourLook),
            ) {
                if (portraitBadgeContent != null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(40.dp).clip(CircleShape),
                    ) {
                        portraitBadgeContent()
                    }
                } else {
                    Icon(
                        imageVector = Icons.Outlined.AccountCircle,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            MeTopCircleIconButton(
                colors = colors,
                contentDescription = aloneA11y,
                onClick = onOpenAloneTime,
            ) {
                Icon(
                    imageVector = Icons.Outlined.NightlightRound,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(19.dp),
                )
            }

            MeTopCircleIconButton(
                colors = colors,
                contentDescription = moreA11y,
                onClick = onOpenMore,
            ) {
                Icon(
                    imageVector = Icons.Outlined.MoreHoriz,
                    contentDescription = null,
                    tint = colors.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun MeTopCircleIconButton(
    colors: MeThemeResolvedColors,
    contentDescription: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Surface(
        color = colors.surface.copy(alpha = 0.86f),
        shape = CircleShape,
        shadowElevation = 1.dp,
        modifier =
            Modifier.size(44.dp)
                .border(1.dp, colors.separator.copy(alpha = 0.75f), CircleShape)
                .clip(CircleShape)
                .semantics {
                    this.contentDescription = contentDescription
                    this.role = Role.Button
                }
                .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) { content() }
    }
}

@Composable
private fun MeSpaceHorizonAnchorPill(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    onTap: () -> Unit,
) {
    val anchorLabel =
        when (store.horizonRhythm.daytimeAnchor) {
            MeDaytimeAnchor.WORK_FROM_HOME -> stringResource(R.string.me_wizard_day_wfh)
            MeDaytimeAnchor.OFFICE -> stringResource(R.string.me_wizard_day_office)
            MeDaytimeAnchor.SCHOOL_CAMPUS -> stringResource(R.string.me_wizard_day_school)
            MeDaytimeAnchor.STUDIO_WORKSHOP -> stringResource(R.string.me_wizard_day_studio)
            MeDaytimeAnchor.CAFE -> stringResource(R.string.me_wizard_day_cafe)
            MeDaytimeAnchor.CLINIC_SHIFT -> stringResource(R.string.me_wizard_day_clinic)
            MeDaytimeAnchor.OUTDOORS -> stringResource(R.string.me_wizard_day_outdoors)
        }
    val chipText =
        if (store.horizonRhythm.primaryPlaceId == null && store.activeDailyOverride == null) {
            stringResource(R.string.me_wizard_step3_title)
        } else {
            stringResource(
                R.string.me_horizon_chip_format,
                store.effectiveHorizonPlaceDisplayName(),
                anchorLabel,
            )
        }
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp)) {
        Surface(
            color = colors.surface.copy(alpha = 0.88f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, colors.separator.copy(alpha = 0.8f)),
            modifier =
                Modifier.defaultMinSize(minHeight = 36.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onTap),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Place,
                    contentDescription = null,
                    tint = colors.accentSwatch,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = chipText,
                    color = colors.secondaryInk,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MeSpaceTimeline(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    listState: LazyListState,
    journalGrammarHooks: MeJournalGrammarHooks?,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (store.timeline.isEmpty()) {
            item(key = "welcome-empty") {
                Text(
                    text = stringResource(R.string.me_empty_welcome),
                    color = colors.secondaryInk,
                    fontSize = 17.sp,
                    fontFamily = FontFamily.Serif,
                    lineHeight = 26.sp,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                )
            }
        }
        items(store.timeline, key = { it.id }) { entry ->
            MeSpaceEditorialTimelineRow(
                entry = entry,
                store = store,
                colors = colors,
                journalGrammarHooks = journalGrammarHooks,
            )
        }
    }
}

internal data class MeFormattedMarginDate(
    val monthUpper: String,
    val dayNumber: String,
    val timeText: String,
)

internal fun formatMeMarginDate(
    timestampMs: Long,
    zoneId: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): MeFormattedMarginDate {
    val safeMs = if (timestampMs > 0L) timestampMs else 1_766_651_400_000L
    val zdt = Instant.ofEpochMilli(safeMs).atZone(zoneId)
    val month = DateTimeFormatter.ofPattern("MMM", locale).format(zdt).uppercase(locale).take(4)
    val day = DateTimeFormatter.ofPattern("dd", locale).format(zdt)
    val time = DateTimeFormatter.ofPattern("HH:mm", locale).format(zdt)
    return MeFormattedMarginDate(monthUpper = month, dayNumber = day, timeText = time)
}

@Composable
private fun MeSpaceEditorialTimelineRow(
    entry: MeTimelineEntry,
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    journalGrammarHooks: MeJournalGrammarHooks?,
) {
    val formatted = remember(entry.timestampMs) { formatMeMarginDate(entry.timestampMs) }
    val hairlineColor = colors.separator.copy(alpha = 0.85f)
    val hooks = journalGrammarHooks?.takeIf {
        entry.kind == MeTimelineEntryKind.JOURNAL_NOTE && entry.text.isNotBlank()
    }
    val inlineExpanded = hooks != null && hooks.inlineEntryId == entry.id
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier.fillMaxWidth().drawBehind {
                    val offset = 42.dp.toPx() + 0.5.dp.toPx()
                    val x =
                        if (layoutDirection == LayoutDirection.Rtl) size.width - offset else offset
                    drawLine(
                        color = hairlineColor,
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1.dp.toPx(),
                    )
                },
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.width(42.dp).padding(top = 2.dp, end = 10.dp),
            ) {
                Text(
                    text = formatted.monthUpper,
                    color = colors.secondaryInk,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = formatted.dayNumber,
                    color = colors.ink,
                    fontSize = 19.sp,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.width(1.dp))

            Column(
                modifier = Modifier.weight(1f).padding(start = 14.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = formatted.timeText,
                    color = colors.secondaryInk.copy(alpha = 0.80f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )

                when (entry.kind) {
                    MeTimelineEntryKind.JOURNAL_NOTE -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = entry.text,
                                color = colors.ink,
                                fontSize = 17.sp,
                                fontFamily = FontFamily.Serif,
                                lineHeight = 26.sp,
                            )
                            if (hooks != null && inlineExpanded) {
                                val palette = remember(colors) { colors.toVipiPalette() }
                                CompositionLocalProvider(LocalVipiPalette provides palette) {
                                    hooks.inlineContent(entry.id, entry.text)
                                }
                            }
                        }
                    }
                    MeTimelineEntryKind.CHECKLIST -> {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
                                            if (item.checked) colors.accentSwatch
                                            else colors.secondaryInk,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(12.dp))
                                    Text(
                                        text = item.text,
                                        color =
                                            if (item.checked) colors.secondaryInk else colors.ink,
                                        textDecoration =
                                            if (item.checked) TextDecoration.LineThrough
                                            else TextDecoration.None,
                                        fontSize = 16.5.sp,
                                        fontFamily = FontFamily.Serif,
                                        lineHeight = 24.sp,
                                    )
                                }
                            }
                        }
                    }
                    MeTimelineEntryKind.PROMPT_CARD -> {
                        MeSpacePromptInlineBlock(entry = entry, store = store, colors = colors)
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
                                "horizon_rhythm_override" ->
                                    stringResource(R.string.me_receipt_horizon_override, entry.text)
                                MeBotIntent.UNDO_LAST.wire ->
                                    stringResource(R.string.me_receipt_undone)
                                else ->
                                    stringResource(R.string.me_receipt_action_applied, entry.text)
                            }
                        Text(
                            text = receiptLabel,
                            color = colors.secondaryInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
    if (hooks != null) {
        hooks.wrapEntry(entry.id, entry.text, inlineExpanded, rowContent)
    } else {
        rowContent()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MeSpacePromptInlineBlock(
    entry: MeTimelineEntry,
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = entry.text,
            color = colors.ink,
            fontSize = 16.sp,
            fontFamily = FontFamily.Serif,
            lineHeight = 24.sp,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val options =
                entry.disambiguationOptions.ifEmpty { listOfNotNull(entry.pendingConfirmIntent) }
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
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.defaultMinSize(minHeight = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .border(1.dp, colors.separator, RoundedCornerShape(999.dp))
                        .clickable { store.keepPromptAsJournalNote(entry.id, entry.text) }
                        .padding(horizontal = 16.dp),
            ) {
                Text(
                    text = stringResource(R.string.me_keep_as_note_action),
                    color = colors.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun MeSpaceComposerFooter(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    reflection: MeProductionReflectionConfig?,
    view: android.view.View,
) {
    var draftText by rememberSaveable { mutableStateOf("") }
    var dismissedProductionPrompt by rememberSaveable { mutableStateOf(false) }
    if (
        !dismissedProductionPrompt &&
            store.composerMode == MeComposerMode.NOTE &&
            reflection != null &&
            reflection.words.isNotEmpty()
    ) {
        MeProductionReflectionStrip(
            words = reflection.words,
            colors = colors,
            onSelectWord = { word -> draftText = insertMeReflectionWord(draftText, word) },
            onDismiss = { dismissedProductionPrompt = true },
        )
    }

    MeSpaceFloatingPillComposer(
        store = store,
        colors = colors,
        draftText = draftText,
        onDraftChange = { draftText = it },
        onToggleMode = {
            VipiHaptics.selectionTick(view)
            val next =
                if (store.composerMode == MeComposerMode.CHECKLIST) MeComposerMode.NOTE
                else MeComposerMode.CHECKLIST
            store.setComposerModeValue(next)
        },
        onNoteCommitted = { noteText -> reflection?.onNoteCommitted?.invoke(noteText) },
        onCommitted = { VipiHaptics.sendCommit(view) },
    )
}

@Composable
private fun MeSpaceFloatingPillComposer(
    store: MeSpaceStore,
    colors: MeThemeResolvedColors,
    draftText: String,
    onDraftChange: (String) -> Unit,
    onToggleMode: () -> Unit,
    onNoteCommitted: (String) -> Unit,
    onCommitted: () -> Unit,
) {
    val isChecklist = store.composerMode == MeComposerMode.CHECKLIST
    val toggleA11y = stringResource(R.string.me_toggle_checklist_a11y)
    val sendA11y = stringResource(R.string.me_composer_send_action)
    val canSend = draftText.isNotBlank()

    Surface(
        color = colors.surface.copy(alpha = 0.97f),
        shape = RoundedCornerShape(28.dp),
        shadowElevation = 6.dp,
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .border(1.dp, colors.separator.copy(alpha = 0.7f), RoundedCornerShape(28.dp)),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (isChecklist) colors.accentSwatch.copy(alpha = 0.16f)
                            else Color.Transparent
                        )
                        .semantics {
                            contentDescription = toggleA11y
                            selected = isChecklist
                            role = Role.Switch
                        }
                        .clickable(onClick = onToggleMode),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Checklist,
                    contentDescription = null,
                    tint = if (isChecklist) colors.accentSwatch else colors.secondaryInk,
                    modifier = Modifier.size(21.dp),
                )
            }

            val placeholderText =
                if (isChecklist) stringResource(R.string.me_composer_add_item)
                else stringResource(R.string.me_composer_note_placeholder)

            TextField(
                value = draftText,
                onValueChange = onDraftChange,
                placeholder = {
                    co.fallsoft.vipi.ui.VipiBrandText(
                        placeholderText,
                        color = colors.secondaryInk,
                    )
                },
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

            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(44.dp)
                        .clip(CircleShape)
                        .background(
                            if (canSend) colors.actionFill else colors.separator.copy(alpha = 0.45f)
                        )
                        .semantics {
                            contentDescription = sendA11y
                            role = Role.Button
                        }
                        .clickable(enabled = canSend) {
                            val current = draftText.trim()
                            if (current.isNotEmpty()) {
                                if (isChecklist) {
                                    val lines =
                                        current
                                            .split(Regex("[,\\n]+"))
                                            .map { it.removePrefix("-").removePrefix("[ ]").trim() }
                                            .filter { it.isNotEmpty() }
                                    store.submitChecklist(lines)
                                } else {
                                    store.processTurn(current)
                                    onNoteCommitted(current)
                                }
                                onDraftChange("")
                                onCommitted()
                            }
                        },
            ) {
                Icon(
                    imageVector = Icons.Outlined.ArrowUpward,
                    contentDescription = null,
                    tint = if (canSend) colors.onAction else colors.secondaryInk,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}
