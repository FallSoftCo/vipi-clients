package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.GrammarOverlayHost
import co.fallsoft.vipi.immersion.GrammarSheetTarget
import co.fallsoft.vipi.immersion.GrammarZoomInlineSection
import co.fallsoft.vipi.immersion.GrammarZoomLevel
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.VipiLanguage
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.immersion.grammarPinchZoom
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.immersion.translationCodes
import co.fallsoft.vipi.immersion.translationLanguages
import co.fallsoft.vipi.mebot.MyPhoneAiAvailability
import co.fallsoft.vipi.mebot.MyPhoneAiMessage
import co.fallsoft.vipi.mebot.MyPhoneAiPromptPolicy
import co.fallsoft.vipi.mebot.MyPhoneAiRole
import co.fallsoft.vipi.mebot.MyPhoneAiStore
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.text.DateFormat
import java.util.Date

/** Calm rounded-square on-device phone avatar for `"My Phone"` (zero AI sparkle chrome). */
@Composable
internal fun MyPhoneAiAvatar(size: Dp = 46.dp, modifier: Modifier = Modifier) {
    val palette = vipiPalette()
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(size * 0.28f),
        color = palette.action.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, palette.action.copy(alpha = 0.28f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Rounded.Smartphone,
                contentDescription = null,
                tint = palette.action,
                modifier = Modifier.size(size * 0.48f),
            )
        }
    }
}

/** Natural inbox row for the local on-device `"My Phone"` chat contact. */
@Composable
internal fun MyPhoneAiInboxRow(
    store: MyPhoneAiStore,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val latest = store.latestMessage
    val preview = latest?.text?.takeIf { it.isNotBlank() } ?: store.availability.inboxSubtitle
    val timeLabel =
        remember(latest?.timestampMs) {
            latest?.timestampMs?.let { ts ->
                DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(ts))
            }
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onOpen)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag("inbox-my-phone-row"),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MyPhoneAiAvatar(size = 46.dp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = MyPhoneAiPromptPolicy.DEFAULT_DISPLAY_NAME,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (timeLabel != null) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondary,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = preview,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Full native chat screen for `"My Phone"` — 100% on-device, zero network traffic, reusing Vipi's
 * real bubbles, immersion pipeline, tap-to-hear speech, long-press peek, and `0×→2×` grammar.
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val palette = vipiPalette()
    val motionEnabled = rememberVipiMotionEnabled()
    val listState = rememberLazyListState()

    var draft by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(initialMode) }
    var immersionEnabled by remember { mutableStateOf(true) }
    var showMenu by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var inlineGrammarId by remember { mutableStateOf<String?>(null) }
    var fullGrammarTarget by remember { mutableStateOf<GrammarSheetTarget?>(null) }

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
    LaunchedEffect(store.messages.size, store.streamingText) {
        val total = store.messages.size + if (store.isGenerating) 1 else 0
        if (total > 0) listState.animateScrollToItem(total - 1)
    }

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

    Box(modifier = Modifier.fillMaxSize()) {
        ConversationWaterScene(
            deep = mode == ImmersionMode.FULL_MESSAGES,
            motionEnabled = motionEnabled,
            modifier = Modifier.fillMaxSize(),
            clock = waterClock,
        )
        Column(
            modifier =
                Modifier.fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .fullMessageGestures(gestures)
        ) {
            MyPhoneAiTopBar(
                immersionActive = canImmerse,
                hasContent = store.messages.isNotEmpty() || store.isGenerating,
                showMenu = showMenu,
                onMenuToggle = { showMenu = it },
                onBack = onBack,
                onOpenLanguage = { showLanguageDialog = true },
                onRequestClear = {
                    showMenu = false
                    showClearConfirm = true
                },
            )
            HorizontalDivider(color = palette.separator.copy(alpha = 0.55f))
            if (!store.availability.canSendMessage) {
                MyPhoneAiAvailabilityBanner(store)
            }
            store.statusNotice?.let { notice ->
                MyPhoneAiStatusBanner(notice = notice, onDismiss = store::dismissStatusNotice)
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (store.messages.isEmpty() && !store.isGenerating) {
                    item("empty") { MyPhoneAiEmptyPrompt() }
                }
                items(store.messages, key = { it.id }) { message ->
                    MyPhoneAiMessageRow(
                        message = message,
                        translation = translation,
                        gestures = gestures,
                        audio = audio,
                        fallbackLanguage = effectiveTarget,
                        inlineExpanded = inlineGrammarId == message.id,
                        onSetInline = { expanded ->
                            inlineGrammarId = if (expanded) message.id else null
                        },
                        onOpenFullGrammar = { target -> fullGrammarTarget = target },
                    )
                }
                if (store.isGenerating) {
                    item("streaming") { MyPhoneAiStreamingRow(store.streamingText) }
                }
            }
            MyPhoneAiComposerBar(
                draft = draft,
                onDraftChange = { draft = it },
                enabled = store.availability.canSendMessage,
                isGenerating = store.isGenerating,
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
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear chat with My Phone?") },
            text = { Text("This removes your saved messages on this phone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        speech.stop()
                        inlineGrammarId = null
                        fullGrammarTarget = null
                        store.clearHistory()
                    }
                ) {
                    Text("Clear chat")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            },
        )
    }

    if (showLanguageDialog) {
        MyPhoneAiLanguageDialog(
            knownLanguage = knownLanguage,
            defaultTargetLanguage = defaultTargetLanguage,
            overrideLanguage = store.practiceLanguageOverride,
            immersionEnabled = immersionEnabled,
            mode = mode,
            languages = translationLanguages,
            onImmersionEnabledChange = { immersionEnabled = it },
            onModeChange = { mode = it },
            onSelectOverride = { store.updatePracticeLanguageOverride(it) },
            onDismiss = { showLanguageDialog = false },
        )
    }

    GrammarOverlayHost(
        target = fullGrammarTarget,
        onDismiss = { fullGrammarTarget = null },
        conversationSpeech = audio?.speech,
        conversationTarget = effectiveTarget,
    )
}

@Composable
private fun MyPhoneAiTopBar(
    immersionActive: Boolean,
    hasContent: Boolean,
    showMenu: Boolean,
    onMenuToggle: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenLanguage: () -> Unit,
    onRequestClear: () -> Unit,
) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
        }
        MyPhoneAiAvatar(size = 34.dp)
        Column(
            modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = MyPhoneAiPromptPolicy.DEFAULT_DISPLAY_NAME,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "Stays on this phone",
                style = MaterialTheme.typography.labelSmall,
                color = palette.secondary,
                maxLines = 1,
            )
        }
        IconButton(
            onClick = onOpenLanguage,
            modifier = Modifier.testTag("my-phone-language-button"),
        ) {
            Icon(
                imageVector = Icons.Outlined.Language,
                contentDescription = "Language and immersion",
                tint = if (immersionActive) palette.action else palette.secondary,
            )
        }
        Box {
            IconButton(
                onClick = { onMenuToggle(true) },
                modifier = Modifier.testTag("my-phone-more-button"),
            ) {
                Icon(Icons.Outlined.MoreVert, contentDescription = "More options")
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { onMenuToggle(false) }) {
                DropdownMenuItem(
                    text = { Text("Clear chat") },
                    leadingIcon = { Icon(Icons.Outlined.DeleteOutline, contentDescription = null) },
                    enabled = hasContent,
                    onClick = onRequestClear,
                )
            }
        }
    }
}

@Composable
private fun MyPhoneAiAvailabilityBanner(store: MyPhoneAiStore) {
    val palette = vipiPalette()
    Surface(
        color = palette.surface.copy(alpha = 0.94f),
        modifier = Modifier.fillMaxWidth().testTag("my-phone-availability-banner"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = store.availability.setupMessage,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.ink,
            )
            when {
                store.availability.canStartDownload -> {
                    Button(
                        onClick = store::startDownload,
                        modifier = Modifier.testTag("my-phone-download-button"),
                    ) {
                        Text("Download on this phone")
                    }
                }
                store.availability == MyPhoneAiAvailability.DOWNLOADING || store.isDownloading -> {
                    val fraction = store.downloadProgressFraction
                    if (fraction != null) {
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
    HorizontalDivider(color = palette.separator.copy(alpha = 0.5f))
}

@Composable
private fun MyPhoneAiStatusBanner(notice: String, onDismiss: () -> Unit) {
    val palette = vipiPalette()
    Surface(
        color = palette.surface.copy(alpha = 0.92f),
        modifier = Modifier.fillMaxWidth().testTag("my-phone-status-banner"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = notice,
                style = MaterialTheme.typography.bodySmall,
                color = palette.secondary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun MyPhoneAiEmptyPrompt() {
    val palette = vipiPalette()
    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 20.dp)) {
        Column(
            modifier = Modifier.align(Alignment.Center).widthIn(max = 320.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            MyPhoneAiAvatar(size = 56.dp)
            Text(
                text = "Chat privately on this phone",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.ink,
            )
            Text(
                text = "Messages stay right here and never leave your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.secondary,
            )
        }
    }
}

@Composable
private fun MyPhoneAiMessageRow(
    message: MyPhoneAiMessage,
    translation: ConversationTranslation?,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay?,
    fallbackLanguage: String,
    inlineExpanded: Boolean,
    onSetInline: (Boolean) -> Unit,
    onOpenFullGrammar: (GrammarSheetTarget) -> Unit,
) {
    val outgoing = message.role == MyPhoneAiRole.USER
    val palette = vipiPalette()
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        ChatBubbleFrame(
            outgoing = outgoing,
            modifier =
                Modifier.registerBubblePlayback(gestures, message.id)
                    .grammarPinchZoom(
                        currentLevel = zoomLevel,
                        enabled = true,
                        accessibilityLabel = "Grammar details",
                        onZoomLevelChange = { next ->
                            when (next) {
                                GrammarZoomLevel.RESTING.value -> onSetInline(false)
                                GrammarZoomLevel.INLINE.value -> onSetInline(true)
                                else -> onOpenFullGrammar(grammarTarget)
                            }
                        },
                    ),
        ) {
            Column {
                if (translation != null && audio != null) {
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
                        color = if (outgoing) palette.outgoingInk else palette.ink,
                        modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                    )
                }
                if (inlineExpanded) {
                    GrammarZoomInlineSection(
                        target = grammarTarget,
                        onExpandFull = { tokIdx ->
                            onOpenFullGrammar(grammarTarget.copy(initialTokIdx = tokIdx))
                        },
                        onCollapse = { onSetInline(false) },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        conversationSpeech = audio?.speech,
                        conversationTarget = fallbackLanguage,
                    )
                }
            }
        }
    }
}

@Composable
private fun MyPhoneAiStreamingRow(streamingText: String) {
    val palette = vipiPalette()
    Row(
        modifier = Modifier.fillMaxWidth().testTag("my-phone-streaming-bubble"),
        horizontalArrangement = Arrangement.Start,
    ) {
        ChatBubbleFrame(outgoing = false) {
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
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun MyPhoneAiComposerBar(
    draft: String,
    onDraftChange: (String) -> Unit,
    enabled: Boolean,
    isGenerating: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val palette = vipiPalette()
    Surface(color = palette.surface.copy(alpha = 0.94f), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.weight(1f).heightIn(min = 42.dp),
                shape = RoundedCornerShape(21.dp),
                color = palette.canvas,
                border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.6f)),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (draft.isEmpty()) {
                        Text(
                            text = "Message My Phone",
                            style = MaterialTheme.typography.bodyLarge,
                            color = palette.secondary,
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = onDraftChange,
                        enabled = enabled,
                        maxLines = 5,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
                        cursorBrush = SolidColor(palette.action),
                        modifier = Modifier.fillMaxWidth().testTag("my-phone-composer-input"),
                    )
                }
            }
            if (isGenerating) {
                Surface(
                    onClick = onStop,
                    shape = RoundedCornerShape(21.dp),
                    color = palette.action,
                    modifier = Modifier.size(42.dp).testTag("my-phone-stop-button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop reply",
                            tint = palette.onAction,
                        )
                    }
                }
            } else {
                val canSend = enabled && draft.isNotBlank()
                Surface(
                    onClick = onSend,
                    enabled = canSend,
                    shape = RoundedCornerShape(21.dp),
                    color = if (canSend) palette.action else palette.separator.copy(alpha = 0.4f),
                    modifier = Modifier.size(42.dp).testTag("my-phone-send-button"),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (canSend) palette.onAction else palette.secondary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MyPhoneAiLanguageDialog(
    knownLanguage: String,
    defaultTargetLanguage: String,
    overrideLanguage: String?,
    immersionEnabled: Boolean,
    mode: ImmersionMode,
    languages: List<VipiLanguage>,
    onImmersionEnabledChange: (Boolean) -> Unit,
    onModeChange: (ImmersionMode) -> Unit,
    onSelectOverride: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    val selectable =
        remember(languages, knownLanguage) { languages.filter { it.code != knownLanguage } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("My Phone language") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Immersion mode", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = immersionEnabled, onCheckedChange = onImmersionEnabledChange)
                }
                if (immersionEnabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { onModeChange(ImmersionMode.NEW_WORD) }) {
                            Text(
                                text = "New words",
                                fontWeight =
                                    if (mode == ImmersionMode.NEW_WORD) FontWeight.Bold
                                    else FontWeight.Normal,
                            )
                        }
                        TextButton(onClick = { onModeChange(ImmersionMode.FULL_MESSAGES) }) {
                            Text(
                                text = "Full messages",
                                fontWeight =
                                    if (mode == ImmersionMode.FULL_MESSAGES) FontWeight.Bold
                                    else FontWeight.Normal,
                            )
                        }
                    }
                }
                HorizontalDivider(color = palette.separator.copy(alpha = 0.5f))
                LazyColumn(modifier = Modifier.heightIn(max = 260.dp)) {
                    item("default") {
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { onSelectOverride(null) }
                                    .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "App default (${languageName(defaultTargetLanguage)})",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (overrideLanguage == null) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = palette.action,
                                )
                            }
                        }
                    }
                    items(selectable, key = { it.code }) { language ->
                        Row(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable { onSelectOverride(language.code) }
                                    .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${language.name} · ${language.localName}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            if (overrideLanguage == language.code) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = palette.action,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
