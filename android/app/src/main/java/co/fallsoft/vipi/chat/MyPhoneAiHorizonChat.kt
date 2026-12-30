package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonPolicy
import co.fallsoft.vipi.broadcasts.topEdgeVerticalFade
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
import co.fallsoft.vipi.mebot.MyPhoneAiMessage
import co.fallsoft.vipi.mebot.MyPhoneAiRole
import co.fallsoft.vipi.mebot.MyPhoneAiStore
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.ConversationWallpaperBackdrop
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiTextFieldColors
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

    val mediaProcessor = remember(context) { MyPhoneAiMediaProcessor(context.applicationContext) }
    DisposableEffect(store, mediaProcessor) {
        store.setMediaPreprocessor(mediaProcessor)
        onDispose { store.setMediaPreprocessor(null) }
    }
    var mediaNotice by remember { mutableStateOf<String?>(null) }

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
            MyPhoneAiComposerBarHost(
                store = store,
                draft = draft,
                effectiveTarget = effectiveTarget,
                knownLanguage = knownLanguage,
                defaultTargetLanguage = defaultTargetLanguage,
                canImmerse = canImmerse,
                mode = mode,
                mediaNotice = mediaNotice,
                onDraftChange = { draft = it },
                onMediaNotice = { mediaNotice = it },
            )
        },
    ) { padding ->
        val hState =
            MyPhoneAiHeaderState(
                knownLanguage,
                effectiveTarget,
                defaultTargetLanguage,
                store.practiceLanguageOverride == null,
                mode,
                store.messages.isNotEmpty() || store.isGenerating,
                showMenu,
                horizonCollapseTrigger,
            )
        val hActions =
            MyPhoneAiHeaderActions(
                onBack,
                { showLanguageDialog = true },
                {
                    immersionEnabled = true
                    store.updatePracticeLanguageOverride(it)
                },
                {
                    immersionEnabled = true
                    store.updatePracticeLanguageOverride(null)
                },
                {
                    updateMode(
                        if (mode == ImmersionMode.FULL_MESSAGES) ImmersionMode.NEW_WORD
                        else ImmersionMode.FULL_MESSAGES
                    )
                },
                { showMenu = it },
                {
                    showMenu = false
                    showClearConfirm = true
                },
                { topBarHeightPx = it },
            )
        val tState =
            MyPhoneAiTimelineState(
                listState,
                translation,
                gestures,
                audio,
                effectiveTarget,
                mode,
                waterClock,
                motionEnabled,
                inlineGrammarId,
            )
        MyPhoneAiMainContent(
            store,
            selfUserId,
            selfDisplayName,
            hState,
            hActions,
            tState,
            overlapTopDp,
            padding.calculateBottomPadding(),
            { id, expanded -> inlineGrammarId = if (expanded) id else null },
            { fullGrammarTarget = it },
        )
    }

    MyPhoneAiOverlays(
        env =
            MyPhoneAiOverlayEnv(
                store,
                knownLanguage,
                defaultTargetLanguage,
                effectiveTarget,
                immersionEnabled,
                mode,
                showClearConfirm,
                showLanguageDialog,
                fullGrammarTarget,
                speech,
                audio,
            ),
        actions =
            MyPhoneAiOverlayActions(
                { showClearConfirm = false },
                {
                    showClearConfirm = false
                    inlineGrammarId = null
                    fullGrammarTarget = null
                },
                { immersionEnabled = it },
                updateMode,
                { showLanguageDialog = false },
                { fullGrammarTarget = null },
            ),
    )
}

@Composable
private fun MyPhoneAiComposerBarHost(
    store: MyPhoneAiStore,
    draft: String,
    effectiveTarget: String,
    knownLanguage: String,
    defaultTargetLanguage: String,
    canImmerse: Boolean,
    mode: ImmersionMode,
    mediaNotice: String?,
    onDraftChange: (String) -> Unit,
    onMediaNotice: (String?) -> Unit,
) {
    MyPhoneAiComposerBar(
        state =
            MyPhoneAiComposerUiState(
                draft = draft,
                targetLanguage = effectiveTarget,
                isDeepMode = canImmerse && mode == ImmersionMode.FULL_MESSAGES,
                enabled = store.availability.canSendMessage,
                isGenerating = store.isGenerating,
                isPreparingMedia = store.isPreparingMedia,
                mediaNotice = mediaNotice,
            ),
        callbacks =
            MyPhoneAiComposerCallbacks(
                onDismissMediaNotice = { onMediaNotice(null) },
                onDraftChange = onDraftChange,
                onSend = {
                    if (
                        store.sendMessage(draft, knownLanguage, defaultTargetLanguage, canImmerse)
                    ) {
                        onDraftChange("")
                    }
                },
                onStop = store::cancelGeneration,
            ),
        mediaActions =
            buildMyPhoneAiMediaActions(
                store,
                { draft },
                { onDraftChange("") },
                knownLanguage,
                defaultTargetLanguage,
                canImmerse,
                onMediaNotice,
            ),
    )
}

@Composable
private fun MyPhoneAiMainContent(
    store: MyPhoneAiStore,
    selfUserId: String,
    selfDisplayName: String,
    headerState: MyPhoneAiHeaderState,
    headerActions: MyPhoneAiHeaderActions,
    timeline: MyPhoneAiTimelineState,
    overlapTopDp: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onSetInlineGrammar: (String, Boolean) -> Unit,
    onOpenFullGrammar: (GrammarSheetTarget) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize().padding(bottom = bottomPadding)) {
        MyPhoneAiHorizonHeaderView(
            selfUserId = selfUserId,
            selfDisplayName = selfDisplayName,
            headerState = headerState,
            actions = headerActions,
            modifier = Modifier.align(Alignment.TopCenter).zIndex(0f),
        )
        MyPhoneAiTimelinePane(
            store = store,
            timeline = timeline,
            onSetInlineGrammar = onSetInlineGrammar,
            onOpenFullGrammar = onOpenFullGrammar,
            modifier = Modifier.fillMaxSize().padding(top = overlapTopDp).zIndex(1f),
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
                        store = store,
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
    store: MyPhoneAiStore,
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
    val attachment = message.attachment
    val hasText = message.text.isNotBlank()
    val translationState = if (hasText) translation?.state(message.id, message.text) else null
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
            if (hasText) {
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
                    )
            } else {
                Modifier
            },
    ) {
        val bubblePalette = vipiPalette()
        val bubbleBackdrop = if (outgoing) bubblePalette.outgoing else bubblePalette.incoming
        BubbleFooterColumn(
            body = {
                Column {
                    if (attachment != null) {
                        MyPhoneAiAttachmentBubbleContent(
                            store = store,
                            attachment = attachment,
                            caption = message.text,
                        )
                    }
                    if (hasText) {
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
                                            showTopDivider = attachment != null,
                                        )
                                ) {
                                    GrammarZoomInlineSection(
                                        target = grammarTarget,
                                        onExpandFull = { tokIdx ->
                                            onOpenFullGrammar(
                                                grammarTarget.copy(initialTokIdx = tokIdx)
                                            )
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

private data class MyPhoneAiComposerUiState(
    val draft: String,
    val targetLanguage: String,
    val isDeepMode: Boolean,
    val enabled: Boolean,
    val isGenerating: Boolean,
    val isPreparingMedia: Boolean,
    val mediaNotice: String?,
)

private data class MyPhoneAiComposerCallbacks(
    val onDismissMediaNotice: () -> Unit,
    val onDraftChange: (String) -> Unit,
    val onSend: () -> Unit,
    val onStop: () -> Unit,
)

private fun buildMyPhoneAiMediaActions(
    store: MyPhoneAiStore,
    draftProvider: () -> String,
    clearDraft: () -> Unit,
    knownLanguage: String,
    defaultTargetLanguage: String,
    canImmerse: Boolean,
    onError: (String) -> Unit,
): MyPhoneAiComposerMediaActions =
    MyPhoneAiComposerMediaActions(
        onSendPhotoBytes = { bytes, mime ->
            val sent =
                store.sendPhotoMessage(
                    rawBytes = bytes,
                    mimeType = mime,
                    caption = draftProvider(),
                    knownLanguage = knownLanguage,
                    defaultTargetLanguage = defaultTargetLanguage,
                    immersionEnabled = canImmerse,
                )
            if (sent) clearDraft()
        },
        onSendVoiceFile = { file, durationMs ->
            store.sendVoiceNoteMessage(
                audioFile = file,
                durationMs = durationMs,
                knownLanguage = knownLanguage,
                defaultTargetLanguage = defaultTargetLanguage,
                immersionEnabled = canImmerse,
                deleteSourceFile = true,
            )
        },
        onSendVideoFile = { file, isCircle, durationHint ->
            val caption = if (isCircle) "" else draftProvider()
            val sent =
                store.sendVideoMessage(
                    videoFile = file,
                    isVideoCircle = isCircle,
                    durationMsHint = durationHint,
                    caption = caption,
                    knownLanguage = knownLanguage,
                    defaultTargetLanguage = defaultTargetLanguage,
                    immersionEnabled = canImmerse,
                    deleteSourceFile = true,
                )
            if (sent && !isCircle) clearDraft()
        },
        onReportError = onError,
    )

@Composable
private fun MyPhoneAiComposerBar(
    state: MyPhoneAiComposerUiState,
    callbacks: MyPhoneAiComposerCallbacks,
    mediaActions: MyPhoneAiComposerMediaActions,
) {
    val fallbackHint = stringResource(R.string.message_hint)
    val placeholderText =
        remember(state.targetLanguage, state.isDeepMode, fallbackHint) {
            AmbientChromeLocale.resolveComposerPlaceholder(
                targetLanguage = state.targetLanguage,
                isDeepMode = state.isDeepMode,
                fallback = fallbackHint,
            )
        }
    var recordingVoice by remember { mutableStateOf(false) }
    var recordingVideoCircle by remember { mutableStateOf(false) }
    val composerEnabled = state.enabled && !state.isGenerating && !state.isPreparingMedia

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(ConversationWindowInsets.horizontalContent())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (state.mediaNotice != null) {
            MyPhoneAiStatusBanner(
                notice = state.mediaNotice,
                onDismiss = callbacks.onDismissMediaNotice,
            )
        }
        when {
            recordingVideoCircle ->
                MyPhoneAiVideoCircleRecorder(
                    onCaptured = { file, dur ->
                        recordingVideoCircle = false
                        mediaActions.onSendVideoFile(file, true, dur)
                    },
                    onCancel = { recordingVideoCircle = false },
                    onError = {
                        recordingVideoCircle = false
                        mediaActions.onReportError(it)
                    },
                )
            recordingVoice ->
                MyPhoneAiVoiceRecordingStrip(
                    onFinished = { file, dur ->
                        recordingVoice = false
                        mediaActions.onSendVoiceFile(file, dur)
                    },
                    onCancel = { recordingVoice = false },
                    onSwitchToVideoCircle = {
                        recordingVoice = false
                        recordingVideoCircle = true
                    },
                    onError = {
                        recordingVoice = false
                        mediaActions.onReportError(it)
                    },
                )
            else ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    MyPhoneAiLeadingMediaControls(
                        enabled = composerEnabled,
                        actions = mediaActions,
                        onOpenVideoCircle = { recordingVideoCircle = true },
                    )
                    OutlinedTextField(
                        value = state.draft,
                        onValueChange = callbacks.onDraftChange,
                        enabled = state.enabled,
                        maxLines = 6,
                        shape = RoundedCornerShape(24.dp),
                        colors = vipiTextFieldColors(),
                        textStyle =
                            MaterialTheme.typography.bodyLarge.copy(
                                textDirection = TextDirection.Content
                            ),
                        placeholder = { Text(placeholderText) },
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = OutlinedTextFieldDefaults.MinHeight)
                                .testTag("my-phone-composer-input"),
                    )
                    MyPhoneAiTrailingActionButton(
                        draftNotBlank = state.draft.isNotBlank(),
                        enabled = composerEnabled,
                        isGenerating = state.isGenerating,
                        isPreparingMedia = state.isPreparingMedia,
                        onSend = callbacks.onSend,
                        onStop = callbacks.onStop,
                        onStartVoice = { recordingVoice = true },
                    )
                }
        }
    }
}
