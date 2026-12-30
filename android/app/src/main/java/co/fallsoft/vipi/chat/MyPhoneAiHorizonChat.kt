package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonHeader
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonPolicy
import co.fallsoft.vipi.broadcasts.ParticipantHorizonHeaderSlots
import co.fallsoft.vipi.broadcasts.ParticipantHorizonMember
import co.fallsoft.vipi.broadcasts.ParticipantHorizonSelfInfo
import co.fallsoft.vipi.broadcasts.topEdgeVerticalFade
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.immersion.AmbientChromeLocale
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.GrammarInlineBubbleStyle
import co.fallsoft.vipi.immersion.GrammarSheetTarget
import co.fallsoft.vipi.immersion.GrammarZoomInlineSection
import co.fallsoft.vipi.immersion.GrammarZoomLevel
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.LocalGrammarInlineBubbleStyle
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.immersion.grammarBubbleMorphTransition
import co.fallsoft.vipi.immersion.grammarBubbleSizeSpring
import co.fallsoft.vipi.immersion.grammarPinchZoom
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.immersion.translationCodes
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mebot.MyPhoneAiCharacterProfile
import co.fallsoft.vipi.mebot.MyPhoneAiMessage
import co.fallsoft.vipi.mebot.MyPhoneAiPromptPolicy
import co.fallsoft.vipi.mebot.MyPhoneAiRole
import co.fallsoft.vipi.mebot.MyPhoneAiStore
import co.fallsoft.vipi.mirror.MirrorLocalVault
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.ConversationWallpaperBackdrop
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

/**
 * Full immersive `"My Phone"` conversation screen matching Vipi's friend chats:
 * - Narrow `88dp` pull-down expandable `ParticipantChatHorizonHeader` (`248dp`) with the user's
 *   character and Android's bespoke `tree_frog` companion on the user's local neighborhood Horizon.
 * - Selected `ConversationWallpaperBackdrop` (all 6 themes & 7 wallpapers; Mambo fish only on
 *   `MAMBO`).
 * - Shared `ConversationMessageRow`, `ChatBubbleFrame`, `BubbleFooterColumn`, `FullMessageBubble`,
 *   timestamps, live Shallow/Deep translation, tap-to-hear speech, long-press peek, and `0×→2×`
 *   grammar.
 * - Themed pill composer matching `VipiComposerDock` with localized placeholder and circular
 *   send/stop button.
 */
@Composable
internal fun MyPhoneAiConversationScreen(
    store: MyPhoneAiStore,
    knownLanguage: String,
    defaultTargetLanguage: String,
    initialMode: ImmersionMode,
    translator: LanguageTranslation,
    waterClock: WaterClock,
    onBack: () -> Unit,
    selfUserId: String = "self",
    selfDisplayName: String = "You",
    onImmersionMode: ((ImmersionMode) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewDensity = LocalDensity.current
    val motionEnabled = rememberVipiMotionEnabled()
    val listState = rememberLazyListState()

    var draft by remember { mutableStateOf("") }
    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var immersionEnabled by remember { mutableStateOf(true) }
    var showMenu by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var inlineGrammarId by remember { mutableStateOf<String?>(null) }
    var fullGrammarTarget by remember { mutableStateOf<GrammarSheetTarget?>(null) }
    var horizonCollapseTrigger by remember { mutableIntStateOf(0) }
    val statusBarTopDp = with(viewDensity) { WindowInsets.statusBars.getTop(this).toDp() }
    val defaultTopBarHeightPx =
        with(viewDensity) {
            (statusBarTopDp + ParticipantChatHorizonPolicy.HEADER_CONTENT_HEIGHT_PT.dp).roundToPx()
        }
    var topBarHeightPx by remember { mutableIntStateOf(defaultTopBarHeightPx) }

    val effectiveTarget = store.effectiveTargetLanguage(defaultTargetLanguage)
    val canImmerse =
        immersionEnabled &&
            effectiveTarget != knownLanguage &&
            knownLanguage in translationCodes &&
            effectiveTarget in translationCodes
    val translation =
        remember(canImmerse, knownLanguage, effectiveTarget, mode, translator) {
            if (canImmerse) {
                ConversationTranslation(
                    context = context.applicationContext,
                    source = knownLanguage,
                    target = effectiveTarget,
                    store = null,
                    translator = translator,
                    mode = mode,
                )
            } else {
                null
            }
        }
    val gestures = remember(knownLanguage, effectiveTarget, mode) { FullMessageGestures() }
    val speech = remember(effectiveTarget) { SpeechPlayback(context, effectiveTarget, scope) }
    val audio =
        remember(translation, speech) {
            translation?.let { ConversationAutoplay(it, speech, scope) {} }
        }

    LaunchedEffect(gestures, mode) { gestures.mode = mode }
    LaunchedEffect(speech, effectiveTarget) { speech.prepare(mapOf(effectiveTarget to "1")) }
    LaunchedEffect(store) { store.refreshAvailability() }
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) horizonCollapseTrigger++
    }
    LaunchedEffect(store.messages.size, store.streamingText) {
        val total = store.messages.size + if (store.isGenerating) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

    MyPhoneAiLifecycleEffect(store, audio, gestures, speech, translation)

    val topBarHeightDp = with(viewDensity) { topBarHeightPx.toDp() }
    val overlapTopDp =
        (topBarHeightDp - ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp).coerceAtLeast(0.dp)
    val updateMode: (ImmersionMode) -> Unit = { next ->
        audio?.stopPlayback()
        immersionEnabled = true
        mode = next
        onImmersionMode?.invoke(next)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.systemBars.only(ConversationWindowInsets.scaffoldSides),
        bottomBar = {
            MyPhoneAiComposerBar(
                draft = draft,
                targetLanguage = effectiveTarget,
                isDeepMode = canImmerse && mode == ImmersionMode.FULL_MESSAGES,
                enabled = store.availability.canSendMessage,
                isGenerating = store.isGenerating,
                onDraftChange = { draft = it },
                onSend = {
                    val sent =
                        store.sendMessage(
                            rawText = draft,
                            knownLanguage = knownLanguage,
                            defaultTargetLanguage = defaultTargetLanguage,
                            immersionEnabled = canImmerse,
                        )
                    if (sent) draft = ""
                },
                onStop = store::cancelGeneration,
            )
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(bottom = padding.calculateBottomPadding())) {
            MyPhoneAiHorizonHeader(
                selfUserId = selfUserId,
                selfDisplayName = selfDisplayName,
                headerState =
                    MyPhoneAiHeaderState(
                        source = knownLanguage,
                        target = effectiveTarget,
                        defaultTarget = defaultTargetLanguage,
                        usesDefault = store.practiceLanguageOverride == null,
                        mode = mode,
                        hasContent = store.messages.isNotEmpty() || store.isGenerating,
                        showMenu = showMenu,
                        collapseTrigger = horizonCollapseTrigger,
                    ),
                actions =
                    MyPhoneAiHeaderActions(
                        onBack = onBack,
                        onOpenLanguageDialog = { showLanguageDialog = true },
                        onSelectLanguage = { selected ->
                            immersionEnabled = true
                            store.updatePracticeLanguageOverride(selected)
                        },
                        onUseDefaultLanguage = {
                            immersionEnabled = true
                            store.updatePracticeLanguageOverride(null)
                        },
                        onToggleMode = {
                            updateMode(
                                if (mode == ImmersionMode.FULL_MESSAGES) ImmersionMode.NEW_WORD
                                else ImmersionMode.FULL_MESSAGES
                            )
                        },
                        onMenuToggle = { showMenu = it },
                        onRequestClear = {
                            showMenu = false
                            showClearConfirm = true
                        },
                        onHeightChanged = { topBarHeightPx = it },
                    ),
                modifier = Modifier.align(Alignment.TopCenter).zIndex(0f),
            )
            MyPhoneAiTimelinePane(
                store = store,
                timeline =
                    MyPhoneAiTimelineState(
                        listState = listState,
                        translation = translation,
                        gestures = gestures,
                        audio = audio,
                        fallbackLanguage = effectiveTarget,
                        mode = mode,
                        waterClock = waterClock,
                        motionEnabled = motionEnabled,
                        inlineGrammarId = inlineGrammarId,
                    ),
                onSetInlineGrammar = { id, expanded ->
                    inlineGrammarId = if (expanded) id else null
                },
                onOpenFullGrammar = { fullGrammarTarget = it },
                modifier = Modifier.fillMaxSize().padding(top = overlapTopDp).zIndex(1f),
            )
        }
    }

    MyPhoneAiOverlays(
        env =
            MyPhoneAiOverlayEnv(
                store = store,
                knownLanguage = knownLanguage,
                defaultTargetLanguage = defaultTargetLanguage,
                effectiveTarget = effectiveTarget,
                immersionEnabled = immersionEnabled,
                mode = mode,
                showClearConfirm = showClearConfirm,
                showLanguageDialog = showLanguageDialog,
                fullGrammarTarget = fullGrammarTarget,
                speech = speech,
                audio = audio,
            ),
        actions =
            MyPhoneAiOverlayActions(
                onDismissClear = { showClearConfirm = false },
                onCleared = {
                    showClearConfirm = false
                    inlineGrammarId = null
                    fullGrammarTarget = null
                },
                onImmersionEnabledChange = { immersionEnabled = it },
                onModeChange = updateMode,
                onDismissLanguage = { showLanguageDialog = false },
                onDismissGrammar = { fullGrammarTarget = null },
            ),
    )
}

private data class MyPhoneAiHeaderState(
    val source: String,
    val target: String,
    val defaultTarget: String,
    val usesDefault: Boolean,
    val mode: ImmersionMode,
    val hasContent: Boolean,
    val showMenu: Boolean,
    val collapseTrigger: Int,
)

private data class MyPhoneAiHeaderActions(
    val onBack: () -> Unit,
    val onOpenLanguageDialog: () -> Unit,
    val onSelectLanguage: (String) -> Unit,
    val onUseDefaultLanguage: () -> Unit,
    val onToggleMode: () -> Unit,
    val onMenuToggle: (Boolean) -> Unit,
    val onRequestClear: () -> Unit,
    val onHeightChanged: (Int) -> Unit,
)

@Composable
private fun MyPhoneAiHorizonHeader(
    selfUserId: String,
    selfDisplayName: String,
    headerState: MyPhoneAiHeaderState,
    actions: MyPhoneAiHeaderActions,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val meStore = MeSpaceStore.activeInstanceOrNull()
    val rhythm = meStore?.horizonRhythm ?: MeHorizonRhythmConfig()
    val now = LocalTime.now()
    val isoDay = LocalDate.now().dayOfWeek.value
    val selfRoutine =
        MeRoutinePlacementResolver.resolve(
            config = rhythm,
            dayOfWeekIso1To7 = isoDay,
            localMinuteOfDay = now.hour * 60 + now.minute,
            nowMs = System.currentTimeMillis(),
            activeOverride = meStore?.activeDailyOverride,
        )
    val mirrorVault = remember(context) { MirrorLocalVault.instance(context) }
    val vaultState by mirrorVault.stateFlow.collectAsState()
    val selfIdentity =
        vaultState.activeIdentity ?: remember(mirrorVault) { mirrorVault.loadOrDefaultIdentity() }
    val androidPhoneIdentity = remember { MyPhoneAiCharacterProfile.android.toMirrorIdentity() }
    val participants =
        remember(selfRoutine.neighborhoodId, androidPhoneIdentity) {
            listOf(
                ParticipantHorizonMember(
                    userId = MyPhoneAiCharacterProfile.PEER_ID,
                    displayName = MyPhoneAiPromptPolicy.DEFAULT_DISPLAY_NAME,
                    explicitPlaceId = selfRoutine.neighborhoodId,
                    mirrorIdentity = androidPhoneIdentity,
                )
            )
        }
    Box(modifier = modifier.fillMaxWidth().onSizeChanged { actions.onHeightChanged(it.height) }) {
        ParticipantChatHorizonHeader(
            self =
                ParticipantHorizonSelfInfo(
                    userId = selfUserId,
                    displayName = selfDisplayName,
                    placeId = selfRoutine.neighborhoodId,
                    activeBuildingId = selfRoutine.buildingId,
                    mirrorIdentity = selfIdentity,
                ),
            participants = participants,
            minContentHeightPt = ParticipantChatHorizonPolicy.HEADER_CONTENT_HEIGHT_PT,
            collapseTrigger = headerState.collapseTrigger,
            slots =
                ParticipantHorizonHeaderSlots(
                    backControl = { HorizonBackPillButton(actions.onBack) },
                    identityControl = {
                        HorizonIdentityPillContent(
                            name = MyPhoneAiPromptPolicy.DEFAULT_DISPLAY_NAME,
                            peerId = MY_PHONE_PEER_UUID,
                            onClick = actions.onOpenLanguageDialog,
                            clickLabel = "Language and immersion",
                            avatar = { MyPhoneAiAvatar(size = 28.dp) },
                        )
                    },
                    trailingControls = {
                        HorizonCompactThreadControls(
                            language =
                                HorizonLanguageControlsState(
                                    source = headerState.source,
                                    target = headerState.target,
                                    defaultTarget = headerState.defaultTarget,
                                    usesDefault = headerState.usesDefault,
                                    onLanguage = actions.onSelectLanguage,
                                    onUseDefaultLanguage = actions.onUseDefaultLanguage,
                                ),
                            mode = headerState.mode,
                            onMode = actions.onToggleMode,
                            autoplay = false,
                            audioAvailable = false,
                            onAutoplay = {},
                        )
                        Box {
                            IconButton(
                                onClick = { actions.onMenuToggle(true) },
                                modifier = Modifier.size(32.dp).testTag("my-phone-more-button"),
                            ) {
                                Icon(
                                    Icons.Outlined.MoreVert,
                                    contentDescription =
                                        stringResource(R.string.chat_options_content_desc),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = headerState.showMenu,
                                onDismissRequest = { actions.onMenuToggle(false) },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Language & immersion") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Language, contentDescription = null)
                                    },
                                    modifier = Modifier.testTag("my-phone-language-button"),
                                    onClick = {
                                        actions.onMenuToggle(false)
                                        actions.onOpenLanguageDialog()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Clear chat") },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                        )
                                    },
                                    enabled = headerState.hasContent,
                                    onClick = actions.onRequestClear,
                                )
                            }
                        }
                    },
                ),
        )
    }
}

private data class MyPhoneAiTimelineState(
    val listState: LazyListState,
    val translation: ConversationTranslation?,
    val gestures: FullMessageGestures,
    val audio: ConversationAutoplay?,
    val fallbackLanguage: String,
    val mode: ImmersionMode,
    val waterClock: WaterClock,
    val motionEnabled: Boolean,
    val inlineGrammarId: String?,
)

@Composable
private fun MyPhoneAiTimelinePane(
    store: MyPhoneAiStore,
    timeline: MyPhoneAiTimelineState,
    onSetInlineGrammar: (String, Boolean) -> Unit,
    onOpenFullGrammar: (GrammarSheetTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    val locale = LocalConfiguration.current.locales[0]
    val blur =
        rememberOverlayBlurModifiers(
            timeline.gestures.actions.overlay != null,
            timeline.motionEnabled,
        )
    Box(modifier = modifier) {
        ConversationWallpaperBackdrop(
            deep = timeline.mode == ImmersionMode.FULL_MESSAGES,
            motionEnabled = timeline.motionEnabled,
            modifier =
                Modifier.matchParentSize()
                    .then(blur.backgroundModifier)
                    .topEdgeVerticalFade(ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp),
            clock = timeline.waterClock,
            plainBackground = prefersIncreasedContrast(),
        )
        LazyColumn(
            state = timeline.listState,
            modifier =
                Modifier.fillMaxSize()
                    .windowInsetsPadding(ConversationWindowInsets.horizontalContent())
                    .topEdgeVerticalFade(ParticipantChatHorizonPolicy.TIMELINE_TOP_FADE_DP.dp)
                    .fullMessageGestures(timeline.gestures)
                    .testTag("my-phone-timeline"),
            contentPadding =
                PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp + 12.dp,
                    bottom = 14.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!store.availability.canSendMessage) {
                item("availability") {
                    ConversationTranscriptItem(blur.rowModifier) {
                        MyPhoneAiAvailabilityBanner(store)
                    }
                }
            }
            store.statusNotice?.let { notice ->
                item("status-notice") {
                    ConversationTranscriptItem(blur.rowModifier) {
                        MyPhoneAiStatusBanner(
                            notice = notice,
                            onDismiss = store::dismissStatusNotice,
                        )
                    }
                }
            }
            if (store.messages.isEmpty() && !store.isGenerating) {
                item("empty") {
                    ConversationTranscriptItem(blur.rowModifier) { MyPhoneAiEmptyPrompt() }
                }
            }
            items(store.messages, key = { it.id }) { message ->
                ConversationTranscriptItem(blur.rowModifier) {
                    MyPhoneAiMessageRow(
                        message = message,
                        locale = locale,
                        translation = timeline.translation,
                        gestures = timeline.gestures,
                        audio = timeline.audio,
                        fallbackLanguage = timeline.fallbackLanguage,
                        inlineExpanded = timeline.inlineGrammarId == message.id,
                        motionEnabled = timeline.motionEnabled,
                        onSetInline = { expanded -> onSetInlineGrammar(message.id, expanded) },
                        onOpenFullGrammar = onOpenFullGrammar,
                    )
                }
            }
            if (store.isGenerating) {
                item("streaming") {
                    ConversationTranscriptItem(blur.rowModifier) {
                        MyPhoneAiStreamingRow(store.streamingText)
                    }
                }
            }
        }
    }
}

@Composable
private fun MyPhoneAiLifecycleEffect(
    store: MyPhoneAiStore,
    audio: ConversationAutoplay?,
    gestures: FullMessageGestures,
    speech: SpeechPlayback,
    translation: ConversationTranslation?,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, store, audio, gestures) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                audio?.setAutoplayEnabled(false)
                gestures.endTouchHold()
                store.cancelGeneration()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            gestures.endTouchHold()
            audio?.close()
            speech.close()
            translation?.close()
        }
    }
}

@Composable
private fun MyPhoneAiMessageRow(
    message: MyPhoneAiMessage,
    locale: Locale,
    translation: ConversationTranslation?,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay?,
    fallbackLanguage: String,
    inlineExpanded: Boolean,
    motionEnabled: Boolean,
    onSetInline: (Boolean) -> Unit,
    onOpenFullGrammar: (GrammarSheetTarget) -> Unit,
) {
    val outgoing = message.role == MyPhoneAiRole.USER
    val translationState = translation?.state(message.id, message.text)
    val grammarTarget =
        remember(message.id, message.text, translation, translationState?.value, fallbackLanguage) {
            buildGrammarSheetTarget(
                messageId = message.id,
                text = message.text,
                translationState = translation,
                renderId = message.id,
                fallbackLanguage = fallbackLanguage,
            )
        }
    val zoomLevel =
        if (inlineExpanded) GrammarZoomLevel.INLINE.value else GrammarZoomLevel.RESTING.value
    ConversationMessageRow(
        outgoing = outgoing,
        topPadding = 0.dp,
        bubbleModifier =
            Modifier.registerBubblePlayback(gestures, message.id)
                .testTag("message-row-${message.id}"),
        bubblePinchModifier =
            Modifier.animateContentSize(animationSpec = grammarBubbleSizeSpring(motionEnabled))
                .grammarPinchZoom(
                    currentLevel = zoomLevel,
                    enabled = true,
                    accessibilityLabel = stringResource(R.string.grammar_menu_action),
                    onZoomLevelChange = { next ->
                        when (next) {
                            GrammarZoomLevel.RESTING.value -> onSetInline(false)
                            GrammarZoomLevel.INLINE.value -> onSetInline(true)
                            else -> onOpenFullGrammar(grammarTarget)
                        }
                    },
                ),
    ) {
        val bubblePalette = vipiPalette()
        val bubbleBackdrop = if (outgoing) bubblePalette.outgoing else bubblePalette.incoming
        BubbleFooterColumn(
            body = {
                AnimatedContent(
                    targetState = inlineExpanded,
                    transitionSpec = { grammarBubbleMorphTransition(motionEnabled) },
                    label = "my-phone-grammar-morph",
                ) { expanded ->
                    if (expanded) {
                        CompositionLocalProvider(
                            LocalGrammarInlineBubbleStyle provides
                                GrammarInlineBubbleStyle(
                                    backdrop = bubbleBackdrop,
                                    showTopDivider = false,
                                )
                        ) {
                            GrammarZoomInlineSection(
                                target = grammarTarget,
                                onExpandFull = { tokIdx ->
                                    onOpenFullGrammar(grammarTarget.copy(initialTokIdx = tokIdx))
                                },
                                onCollapse = { onSetInline(false) },
                                conversationSpeech = audio?.speech,
                                conversationTarget = fallbackLanguage,
                            )
                        }
                    } else if (translation != null && audio != null) {
                        FullMessageBubble(
                            text = message.text,
                            id = message.id,
                            translation = translation,
                            gestures = gestures,
                            audio = audio,
                            metadata = {},
                        )
                    } else {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = bubblePalette.ink,
                            modifier =
                                Modifier.padding(
                                    horizontal = 15.dp,
                                    vertical = EmbeddedMessageVerticalPadding,
                                ),
                        )
                    }
                }
            },
            footer = {
                Box(Modifier.padding(start = 12.dp, end = 10.dp, top = 1.dp, bottom = 6.dp)) {
                    ChatMessageMetadata(
                        state = "delivered",
                        createdAt = message.timestampMs,
                        outgoing = outgoing,
                        locale = locale,
                        identifier = "message-meta-${message.id}",
                    )
                }
            },
        )
    }
}

@Composable
private fun MyPhoneAiStreamingRow(streamingText: String) {
    val palette = vipiPalette()
    ConversationMessageRow(
        outgoing = false,
        topPadding = 0.dp,
        bubbleModifier = Modifier.testTag("my-phone-streaming-bubble"),
    ) {
        if (streamingText.isEmpty()) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                CircularProgressIndicator(
                    modifier =
                        Modifier.size(18.dp).semantics {
                            contentDescription = "Thinking on this phone"
                        },
                    strokeWidth = 2.dp,
                )
            }
        } else {
            Text(
                text = streamingText,
                style = MaterialTheme.typography.bodyLarge,
                color = palette.ink,
                modifier =
                    Modifier.padding(
                        horizontal = 15.dp,
                        vertical = EmbeddedMessageVerticalPadding,
                    ),
            )
        }
    }
}

@Composable
private fun MyPhoneAiComposerBar(
    draft: String,
    targetLanguage: String,
    isDeepMode: Boolean,
    enabled: Boolean,
    isGenerating: Boolean,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val fallbackHint = stringResource(R.string.message_hint)
    val placeholderText =
        remember(targetLanguage, isDeepMode, fallbackHint) {
            AmbientChromeLocale.resolveComposerPlaceholder(
                targetLanguage = targetLanguage,
                isDeepMode = isDeepMode,
                fallback = fallbackHint,
            )
        }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(ConversationWindowInsets.horizontalContent())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        OutlinedTextField(
            value = draft,
            onValueChange = onDraftChange,
            enabled = enabled,
            maxLines = 6,
            shape = RoundedCornerShape(24.dp),
            colors = vipiTextFieldColors(),
            textStyle =
                MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
            placeholder = { Text(placeholderText) },
            modifier =
                Modifier.weight(1f)
                    .heightIn(min = OutlinedTextFieldDefaults.MinHeight)
                    .testTag("my-phone-composer-input"),
        )
        if (isGenerating) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier =
                    Modifier.size(48.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onStop)
                        .testTag("my-phone-stop-button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop reply")
                }
            }
        } else {
            val canSend = enabled && draft.isNotBlank()
            Surface(
                shape = CircleShape,
                color =
                    if (canSend) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                contentColor =
                    if (canSend) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
                modifier =
                    Modifier.size(48.dp)
                        .clip(CircleShape)
                        .clickable(enabled = canSend, role = Role.Button, onClick = onSend)
                        .testTag("my-phone-send-button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.send_message),
                    )
                }
            }
        }
    }
}
