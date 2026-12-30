package co.fallsoft.vipi.immersion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.EmbeddedMessageVerticalPadding
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.media.LocalSwipeExclusionRegistry
import co.fallsoft.vipi.pronunciation.ViewportSpeechMatcherCore
import co.fallsoft.vipi.speech.ConversationSpeech
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.vipiPalette
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val GRAMMAR_MAX_INLINE_WORDS = 14

internal val LocalAllowCellularGrammarDownloads = compositionLocalOf { true }

internal fun grammarBubbleSizeSpring(motionEnabled: Boolean): FiniteAnimationSpec<IntSize> =
    if (motionEnabled) {
        spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
    } else {
        snap()
    }

internal fun grammarBubbleMorphTransition(motionEnabled: Boolean): ContentTransform =
    ContentTransform(
        targetContentEnter =
            if (motionEnabled) {
                fadeIn(animationSpec = tween(durationMillis = 180, delayMillis = 40)) +
                    scaleIn(initialScale = 0.96f, animationSpec = tween(durationMillis = 200))
            } else {
                EnterTransition.None
            },
        initialContentExit =
            if (motionEnabled) {
                fadeOut(animationSpec = tween(durationMillis = 120)) +
                    scaleOut(targetScale = 0.98f, animationSpec = tween(durationMillis = 120))
            } else {
                ExitTransition.None
            },
        sizeTransform = SizeTransform(clip = false),
    )

/** Identifies the message being inspected in the strictly offline Grammar overlay. */
@Immutable
internal data class GrammarSheetTarget(
    val messageId: String,
    val text: String,
    val language: String,
    val initialZoomLevel: Int = GrammarZoomLevel.FULL.value,
    val initialTokIdx: Int = -1,
    val reloadKey: Int = 0,
)

internal fun resolveGrammarTargetLanguage(
    detectedLanguage: String,
    supportedLanguages: List<String>,
): String {
    val resolvedTarget = GrammarCatalog.canonicalGrammarLanguage(detectedLanguage)
    return if (resolvedTarget in supportedLanguages) resolvedTarget
    else supportedLanguages.firstOrNull() ?: "es"
}

internal sealed interface GrammarInlinePackUiState {
    data class Downloading(val percent: Int, val determinate: Boolean) : GrammarInlinePackUiState

    data class ReadyToDownload(val spec: GrammarPackSpec, val sizeLabel: String) :
        GrammarInlinePackUiState

    data class Failed(val spec: GrammarPackSpec?, val sizeLabel: String) : GrammarInlinePackUiState
}

/**
 * Pure state machine driving in-context offline grammar pack activation right inside the grammar
 * view (zero bounce out to a separate "Grammar Packs" screen).
 */
internal class GrammarPackActivationState {
    var downloading by mutableStateOf(false)
        private set

    var progress by mutableFloatStateOf(0f)
        private set

    var downloadError by mutableStateOf(false)
        private set

    var packVersion by mutableIntStateOf(0)
        private set

    fun beginDownload(): Boolean {
        if (downloading) return false
        downloading = true
        downloadError = false
        progress = 0f
        return true
    }

    fun onProgress(done: Long, total: Long) {
        if (!downloading || total <= 0L) return
        progress = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    fun onDownloadSucceeded() {
        downloading = false
        downloadError = false
        progress = 1f
        packVersion++
    }

    fun onDownloadCancelled() {
        downloading = false
    }

    fun onDownloadFailed() {
        downloading = false
        downloadError = true
    }

    fun promptUiState(spec: GrammarPackSpec?, loadFailed: Boolean): GrammarInlinePackUiState {
        val sizeLabel = spec?.let { GrammarPackStore.formatSizeMiB(it.gzipBytes) }.orEmpty()
        return when {
            downloading ->
                GrammarInlinePackUiState.Downloading(
                    percent = (progress.coerceIn(0f, 1f) * 100f).toInt(),
                    determinate = progress > 0f,
                )
            loadFailed || downloadError || spec == null ->
                GrammarInlinePackUiState.Failed(spec = spec, sizeLabel = sizeLabel)
            else -> GrammarInlinePackUiState.ReadyToDownload(spec = spec, sizeLabel = sizeLabel)
        }
    }
}

private sealed interface GrammarLoadState {
    data object Loading : GrammarLoadState

    data class NotInstalled(val spec: GrammarPackSpec) : GrammarLoadState

    data class Ready(val engine: GrammarPackEngine, val message: UniversalMessage) :
        GrammarLoadState

    data class Error(val spec: GrammarPackSpec?) : GrammarLoadState
}

private class GrammarPackSession(
    val activeLang: String,
    val loadState: GrammarLoadState,
    val activation: GrammarPackActivationState,
    val startDownload: (GrammarPackSpec) -> Unit,
    val onSpeak: (String, String) -> Unit,
)

@Composable
private fun rememberGrammarPackSession(
    target: GrammarSheetTarget,
    conversationSpeech: ConversationSpeech?,
    conversationTarget: String?,
    allowCellularDownloads: Boolean,
    onPackInstalled: (() -> Unit)?,
    onBeforeSpeak: (() -> Unit)?,
    onSpeakOverride: ((text: String, language: String) -> Unit)?,
): GrammarPackSession {
    val context = LocalContext.current
    val supportedLangs = remember(context) { GrammarPackStore.supportedLanguages(context) }
    val activeLang =
        remember(target.messageId, target.text.hashCode(), target.language, supportedLangs) {
            resolveGrammarTargetLanguage(target.language, supportedLangs)
        }
    val activation = remember(activeLang) { GrammarPackActivationState() }
    val scope = rememberCoroutineScope()

    val canonicalConvTarget = conversationTarget?.let(GrammarCatalog::canonicalGrammarLanguage)
    val useConversationSpeech = conversationSpeech != null && canonicalConvTarget == activeLang
    val altSpeech =
        remember(context, activeLang, useConversationSpeech, onSpeakOverride) {
            if (onSpeakOverride != null || useConversationSpeech) null
            else SpeechPlayback(context, activeLang, scope)
        }
    DisposableEffect(altSpeech) {
        altSpeech?.prepare(emptyMap())
        onDispose { altSpeech?.close() }
    }
    val onSpeak: (String, String) -> Unit = { spokenText, lang ->
        val clean = spokenText.trim()
        if (clean.isNotEmpty()) {
            onBeforeSpeak?.invoke()
            if (onSpeakOverride != null) {
                onSpeakOverride(clean, lang)
            } else {
                val utteranceId = "grammar:${target.messageId}:${clean.hashCode()}"
                val spans = listOf(SpeechSpan(clean, lang))
                if (useConversationSpeech) conversationSpeech.toggle(utteranceId, spans)
                else altSpeech?.toggle(utteranceId, spans)
            }
        }
    }

    val loadState by
        produceState<GrammarLoadState>(
            initialValue = GrammarLoadState.Loading,
            key1 = Triple(target.messageId, target.text.hashCode(), activeLang),
            key2 = activation.packVersion to target.reloadKey,
        ) {
            value =
                withContext(Dispatchers.IO) {
                    val spec = GrammarPackStore.specFor(context, activeLang)
                    if (spec == null) {
                        GrammarLoadState.Error(null)
                    } else if (!GrammarPackStore.isInstalled(context, activeLang)) {
                        GrammarLoadState.NotInstalled(spec)
                    } else {
                        try {
                            val engine = GrammarPackStore.openEngine(context, activeLang)
                            if (engine == null) GrammarLoadState.NotInstalled(spec)
                            else GrammarLoadState.Ready(engine, engine.explain(target.text))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            GrammarLoadState.Error(spec)
                        }
                    }
                }
        }

    fun startDownload(spec: GrammarPackSpec) {
        if (!activation.beginDownload()) return
        scope.launch {
            try {
                GrammarPackStore.download(
                    context = context,
                    language = spec.language,
                    allowCellular = allowCellularDownloads,
                ) { done, total ->
                    scope.launch(Dispatchers.Main.immediate) { activation.onProgress(done, total) }
                }
                activation.onDownloadSucceeded()
                onPackInstalled?.invoke()
            } catch (cancelled: CancellationException) {
                activation.onDownloadCancelled()
                throw cancelled
            } catch (_: Exception) {
                activation.onDownloadFailed()
            }
        }
    }

    return GrammarPackSession(
        activeLang = activeLang,
        loadState = loadState,
        activation = activation,
        startDownload = ::startDownload,
        onSpeak = onSpeak,
    )
}

/** Styling applied when [GrammarZoomInlineSection] replaces text directly inside a chat bubble. */
@Immutable
internal data class GrammarInlineBubbleStyle(
    val backdrop: Color,
    val showTopDivider: Boolean = false,
)

internal val LocalGrammarInlineBubbleStyle = compositionLocalOf<GrammarInlineBubbleStyle?> { null }

internal fun buildGrammarInlineCustomActions(
    expandLabel: String,
    collapseLabel: String,
    canExpand: Boolean,
    onExpand: () -> Unit,
    onCollapse: () -> Unit,
): List<CustomAccessibilityAction> = buildList {
    if (canExpand) {
        add(
            CustomAccessibilityAction(expandLabel) {
                onExpand()
                true
            }
        )
    }
    add(
        CustomAccessibilityAction(collapseLabel) {
            onCollapse()
            true
        }
    )
}

/**
 * Editorial inline grammar breakdown. Inside DM and Group bubbles (when
 * [LocalGrammarInlineBubbleStyle] is provided), it replaces the resting message text inside the
 * bubble container with pure flat interlinear words and glosses — zero header bar, zero icon
 * buttons, zero POS legend — while exposing expand/collapse via pinch gestures and TalkBack custom
 * accessibility actions. Legacy non-bubble hosts retain the hairline-separated header layout.
 */
@Composable
internal fun GrammarZoomInlineSection(
    target: GrammarSheetTarget,
    onExpandFull: (Int) -> Unit,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    conversationSpeech: ConversationSpeech? = null,
    conversationTarget: String? = null,
    allowCellularDownloads: Boolean = LocalAllowCellularGrammarDownloads.current,
    onBeforeSpeak: (() -> Unit)? = null,
    onSpeakOverride: ((text: String, language: String) -> Unit)? = null,
    onInlineBoundsChanged: ((Rect?) -> Unit)? = null,
    onPackInstalled: (() -> Unit)? = null,
) {
    val bubbleStyle = LocalGrammarInlineBubbleStyle.current
    val inBubble = bubbleStyle != null
    val showTopDivider = bubbleStyle?.showTopDivider ?: true
    val palette = vipiPalette()
    val resolvedBackdrop = bubbleStyle?.backdrop ?: effectiveGrammarBackdrop(palette)
    val hairlineColor =
        if (inBubble) palette.ink.copy(alpha = 0.14f) else palette.separator.copy(alpha = 0.65f)
    val swipeExclusions = LocalSwipeExclusionRegistry.current
    val exclusionKey = "inline-grammar:${target.messageId}"
    DisposableEffect(swipeExclusions, exclusionKey) {
        onDispose {
            swipeExclusions?.unregister(exclusionKey)
            onInlineBoundsChanged?.invoke(null)
        }
    }
    val session =
        rememberGrammarPackSession(
            target = target,
            conversationSpeech = conversationSpeech,
            conversationTarget = conversationTarget,
            allowCellularDownloads = allowCellularDownloads,
            onPackInstalled = onPackInstalled,
            onBeforeSpeak = onBeforeSpeak,
            onSpeakOverride = onSpeakOverride,
        )
    var selectedTokIdx by remember(target.messageId, session.activeLang) { mutableIntStateOf(-1) }
    val closeDesc = stringResource(R.string.grammar_close)
    val expandDesc = stringResource(R.string.grammar_expand_2x)
    val langLabel = localizedGrammarLanguageName(session.activeLang)
    val readyState = session.loadState as? GrammarLoadState.Ready

    CompositionLocalProvider(
        LocalGrammarBackdrop provides resolvedBackdrop,
        LocalGrammarDividerColor provides hairlineColor,
    ) {
        Column(
            modifier =
                modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { coords ->
                        val bounds = if (coords.isAttached) coords.boundsInWindow() else null
                        if (bounds != null && bounds.width > 0f && bounds.height > 0f) {
                            swipeExclusions?.register(exclusionKey, bounds)
                            onInlineBoundsChanged?.invoke(bounds)
                        } else {
                            swipeExclusions?.unregister(exclusionKey)
                            onInlineBoundsChanged?.invoke(null)
                        }
                    }
                    .then(
                        if (inBubble) {
                            Modifier.padding(
                                    horizontal = 15.dp,
                                    vertical = EmbeddedMessageVerticalPadding,
                                )
                                .semantics {
                                    customActions =
                                        buildGrammarInlineCustomActions(
                                            expandLabel = expandDesc,
                                            collapseLabel = closeDesc,
                                            canExpand = readyState != null,
                                            onExpand = { onExpandFull(selectedTokIdx) },
                                            onCollapse = onCollapse,
                                        )
                                }
                        } else {
                            Modifier.animateContentSize(
                                    spring(stiffness = Spring.StiffnessMediumLow)
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp)
                        }
                    )
                    .registerViewportSpeech(
                        id = "grammar-inline:${target.messageId}",
                        text = target.text,
                        language = session.activeLang,
                        sourceKind = ViewportSpeechMatcherCore.SourceKind.GRAMMAR_STAGE,
                        onReplay = { session.onSpeak(target.text, session.activeLang) },
                    )
                    .testTag("grammar-inline-card-${target.messageId}"),
            verticalArrangement = Arrangement.spacedBy(if (inBubble) 4.dp else 6.dp),
        ) {
            if (showTopDivider) {
                HorizontalDivider(color = hairlineColor, thickness = 0.5.dp)
            }
            if (!inBubble) {
                val offlineLabel = stringResource(R.string.grammar_offline_badge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "$langLabel · $offlineLabel",
                        color = palette.secondary,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).testTag("grammar-inline-lang-label"),
                    )
                    GrammarIconAction(
                        icon = Icons.Outlined.Close,
                        description = closeDesc,
                        tint = palette.secondary,
                        onClick = onCollapse,
                        tag = "grammar-collapse-1x-${target.messageId}",
                    )
                }
            }
            when (val state = session.loadState) {
                GrammarLoadState.Loading -> GrammarLoadingBox(langLabel, palette)
                is GrammarLoadState.NotInstalled ->
                    GrammarDownloadPrompt(
                        uiState = session.activation.promptUiState(state.spec, loadFailed = false),
                        langLabel = langLabel,
                        palette = palette,
                        onDownload = { session.startDownload(state.spec) },
                    )
                is GrammarLoadState.Error ->
                    GrammarDownloadPrompt(
                        uiState = session.activation.promptUiState(state.spec, loadFailed = true),
                        langLabel = langLabel,
                        palette = palette,
                        onDownload = { state.spec?.let(session.startDownload) },
                    )
                is GrammarLoadState.Ready ->
                    GrammarInlineGlossCard(
                        messageId = target.messageId,
                        messageText = target.text,
                        lang = session.activeLang,
                        data = state.message,
                        selectedTokIdx = selectedTokIdx,
                        palette = palette,
                        onSelectTok = { idx ->
                            val next = if (selectedTokIdx == idx) -1 else idx
                            selectedTokIdx = next
                            if (inBubble && next >= 0) {
                                val tapped = state.message.tokens.getOrNull(next)
                                val spoken =
                                    tapped?.primary?.reading?.ifEmpty { tapped.raw } ?: tapped?.raw
                                if (!spoken.isNullOrBlank()) {
                                    session.onSpeak(spoken, session.activeLang)
                                }
                            }
                        },
                        onExpandFull = { onExpandFull(selectedTokIdx) },
                        onSpeak = { session.onSpeak(target.text, session.activeLang) },
                        onSpeakPhrase = { phraseText ->
                            session.onSpeak(phraseText, session.activeLang)
                        },
                        compactHeader = inBubble,
                    )
            }
        }
    }
}

/**
 * Strictly full-screen offline grammar overlay invoked on second zoom (`1× → 2×`), context menus,
 * Share translate, or Studio. Always renders inside an edge-to-edge full-screen `Dialog` (zero
 * `ModalBottomSheet` or drawer drag-handle chrome) and keeps all SQLite I/O off the main thread.
 */
@Composable
internal fun GrammarOverlayHost(
    target: GrammarSheetTarget?,
    onDismiss: () -> Unit,
    conversationSpeech: ConversationSpeech? = null,
    conversationTarget: String? = null,
    allowCellularDownloads: Boolean = LocalAllowCellularGrammarDownloads.current,
    onBeforeSpeak: (() -> Unit)? = null,
    onSpeakOverride: ((text: String, language: String) -> Unit)? = null,
    onShrinkToInline: (() -> Unit)? = null,
    onPackInstalled: (() -> Unit)? = null,
) {
    if (target == null) return
    val palette = vipiPalette()
    val session =
        rememberGrammarPackSession(
            target = target,
            conversationSpeech = conversationSpeech,
            conversationTarget = conversationTarget,
            allowCellularDownloads = allowCellularDownloads,
            onPackInstalled = onPackInstalled,
            onBeforeSpeak = onBeforeSpeak,
            onSpeakOverride = onSpeakOverride,
        )
    var selectedTokIdx by
        remember(target.messageId, session.activeLang, target.initialTokIdx) {
            mutableIntStateOf(target.initialTokIdx)
        }
    val langLabel = localizedGrammarLanguageName(session.activeLang)

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        co.fallsoft.vipi.ui.StatusBarHeaderAppearanceEffect(
            isDarkHeader = palette.surface.luminance() < 0.5f
        )
        val state = session.loadState
        if (state is GrammarLoadState.Ready) {
            GrammarFullScreenPane(
                engine = state.engine,
                messageId = target.messageId,
                messageText = target.text,
                data = state.message,
                palette = palette,
                initialTokIdx = selectedTokIdx,
                onShrinkToInline = onShrinkToInline,
                onClose = onDismiss,
                onSpeak = { text -> session.onSpeak(text, session.activeLang) },
            )
        } else {
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .background(palette.surface)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .testTag("grammar-fullscreen-loading-2x")
            ) {
                GrammarFullHeader(
                    palette = palette,
                    onClose = onDismiss,
                )
                HorizontalDivider(color = palette.separator.copy(alpha = 0.65f), thickness = 0.5.dp)
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    when (state) {
                        GrammarLoadState.Loading -> GrammarLoadingBox(langLabel, palette)
                        is GrammarLoadState.NotInstalled ->
                            GrammarDownloadPrompt(
                                uiState =
                                    session.activation.promptUiState(
                                        state.spec,
                                        loadFailed = false,
                                    ),
                                langLabel = langLabel,
                                palette = palette,
                                onDownload = { session.startDownload(state.spec) },
                            )
                        is GrammarLoadState.Error ->
                            GrammarDownloadPrompt(
                                uiState =
                                    session.activation.promptUiState(
                                        state.spec,
                                        loadFailed = true,
                                    ),
                                langLabel = langLabel,
                                palette = palette,
                                onDownload = { state.spec?.let(session.startDownload) },
                            )
                        is GrammarLoadState.Ready -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun GrammarLoadingBox(langLabel: String, palette: VipiPalette) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), color = palette.action)
        Text(
            text = stringResource(R.string.grammar_loading_pack, langLabel),
            color = palette.secondary,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun GrammarDownloadPrompt(
    uiState: GrammarInlinePackUiState,
    langLabel: String,
    palette: VipiPalette,
    onDownload: () -> Unit,
) {
    val spec =
        when (uiState) {
            is GrammarInlinePackUiState.ReadyToDownload -> uiState.spec
            is GrammarInlinePackUiState.Failed -> uiState.spec
            is GrammarInlinePackUiState.Downloading -> null
        }
    val sizeLabel =
        when (uiState) {
            is GrammarInlinePackUiState.ReadyToDownload -> uiState.sizeLabel
            is GrammarInlinePackUiState.Failed -> uiState.sizeLabel
            is GrammarInlinePackUiState.Downloading -> ""
        }
    Column(
        modifier =
            Modifier.fillMaxWidth().padding(vertical = 10.dp).testTag("grammar-download-prompt"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = stringResource(R.string.grammar_download_title, langLabel),
            color = palette.ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
        if (spec != null) {
            Text(
                text = stringResource(R.string.grammar_download_body, sizeLabel),
                color = palette.secondary,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
            )
            Text(
                text = spec.attributionSummary,
                color = palette.secondary.copy(alpha = 0.78f),
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        when (uiState) {
            is GrammarInlinePackUiState.Downloading -> {
                if (uiState.determinate) {
                    LinearProgressIndicator(
                        progress = { uiState.percent / 100f },
                        modifier = Modifier.fillMaxWidth().testTag("grammar-download-progress"),
                        color = palette.action,
                        trackColor = palette.separator.copy(alpha = 0.45f),
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().testTag("grammar-download-progress"),
                        color = palette.action,
                        trackColor = palette.separator.copy(alpha = 0.45f),
                    )
                }
                Text(
                    text = stringResource(R.string.grammar_downloading, uiState.percent),
                    color = palette.secondary,
                    fontSize = 12.5.sp,
                )
            }
            is GrammarInlinePackUiState.Failed -> {
                Text(
                    text = stringResource(R.string.grammar_download_failed),
                    color = palette.failed,
                    fontSize = 13.sp,
                )
                if (uiState.spec != null) {
                    GrammarInlineDownloadButton(
                        label = stringResource(R.string.grammar_retry),
                        palette = palette,
                        onClick = onDownload,
                    )
                }
            }
            is GrammarInlinePackUiState.ReadyToDownload ->
                GrammarInlineDownloadButton(
                    label = stringResource(R.string.grammar_download_action, uiState.sizeLabel),
                    palette = palette,
                    onClick = onDownload,
                )
        }
    }
}

@Composable
private fun GrammarInlineDownloadButton(
    label: String,
    palette: VipiPalette,
    onClick: () -> Unit,
) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = palette.action,
                contentColor = palette.onAction,
            ),
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("grammar-download-button"),
    ) {
        Icon(
            Icons.Outlined.Download,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(8.dp))
        Text(text = label, fontWeight = FontWeight.SemiBold)
    }
}
