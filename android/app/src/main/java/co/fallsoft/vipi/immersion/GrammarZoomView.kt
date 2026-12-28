package co.fallsoft.vipi.immersion

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.SpeechSpan
import co.fallsoft.vipi.media.LocalSwipeExclusionRegistry
import co.fallsoft.vipi.speech.ConversationSpeech
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.VipiPalette
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val GRAMMAR_MAX_INLINE_WORDS = 14

internal val LocalAllowCellularGrammarDownloads = compositionLocalOf { true }

/** Identifies the message being inspected in the strictly offline Grammar `1× → 2×` overlay. */
@Immutable
internal data class GrammarSheetTarget(
    val messageId: String,
    val text: String,
    val language: String,
    val initialZoomLevel: Int = GrammarZoomLevel.INLINE.value,
    val initialTokIdx: Int = -1,
)

private sealed interface GrammarLoadState {
    data object Loading : GrammarLoadState

    data class NotInstalled(val spec: GrammarPackSpec) : GrammarLoadState

    data class Ready(val engine: GrammarPackEngine, val message: UniversalMessage) :
        GrammarLoadState

    data class Error(val spec: GrammarPackSpec?) : GrammarLoadState
}

private class GrammarPackSession(
    val supportedLangs: List<String>,
    val activeLang: String,
    val onSelectLang: (String) -> Unit,
    val loadState: GrammarLoadState,
    val downloading: Boolean,
    val downloadProgress: Float,
    val downloadError: Boolean,
    val startDownload: (GrammarPackSpec) -> Unit,
    val onSpeak: (String, String) -> Unit,
)

@Composable
private fun rememberGrammarPackSession(
    target: GrammarSheetTarget,
    conversationSpeech: ConversationSpeech?,
    conversationTarget: String?,
    allowCellularDownloads: Boolean,
    onBeforeSpeak: (() -> Unit)?,
    onSpeakOverride: ((text: String, language: String) -> Unit)?,
): GrammarPackSession {
    val context = LocalContext.current
    val supportedLangs = remember(context) { GrammarPackStore.supportedLanguages(context) }
    var activeLang by
        remember(target.messageId, target.text.hashCode(), target.language) {
            val resolvedTarget = GrammarCatalog.canonicalGrammarLanguage(target.language)
            mutableStateOf(
                if (resolvedTarget in supportedLangs) resolvedTarget
                else supportedLangs.firstOrNull() ?: "es"
            )
        }
    var packVersion by remember { mutableIntStateOf(0) }
    var downloading by remember(activeLang) { mutableStateOf(false) }
    var downloadProgress by remember(activeLang) { mutableFloatStateOf(0f) }
    var downloadError by remember(activeLang) { mutableStateOf(false) }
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
            key2 = packVersion,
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
        if (downloading) return
        downloading = true
        downloadError = false
        downloadProgress = 0f
        scope.launch {
            try {
                GrammarPackStore.download(
                    context = context,
                    language = spec.language,
                    allowCellular = allowCellularDownloads,
                ) { done, total ->
                    if (total > 0L)
                        downloadProgress = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                }
                downloading = false
                packVersion++
            } catch (cancelled: CancellationException) {
                downloading = false
                throw cancelled
            } catch (_: Exception) {
                downloading = false
                downloadError = true
            }
        }
    }

    return GrammarPackSession(
        supportedLangs = supportedLangs,
        activeLang = activeLang,
        onSelectLang = {
            activeLang = it
            downloadError = false
        },
        loadState = loadState,
        downloading = downloading,
        downloadProgress = downloadProgress,
        downloadError = downloadError,
        startDownload = ::startDownload,
        onSpeak = onSpeak,
    )
}

/**
 * True zero-Z-layer inline-in-bubble `1×` grammar section. Expands directly inside DM, Group v2,
 * and Floor `-1` `"Me"` journal items without presenting any modal sheet at `1×`.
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
) {
    val palette = vipiPalette()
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
            onBeforeSpeak = onBeforeSpeak,
            onSpeakOverride = onSpeakOverride,
        )
    var selectedTokIdx by remember(target.messageId, session.activeLang) { mutableIntStateOf(-1) }
    val closeDesc = stringResource(R.string.grammar_close)

    Surface(
        color = palette.surface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.75.dp, palette.separator.copy(alpha = 0.85f)),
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
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                .testTag("grammar-inline-card-${target.messageId}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GrammarLanguageSwitcherChip(
                    activeLang = session.activeLang,
                    supportedLangs = session.supportedLangs,
                    palette = palette,
                    onSelectLang = session.onSelectLang,
                )
                Text(
                    text = stringResource(R.string.grammar_offline_badge),
                    color = palette.secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.weight(1f))
                GrammarIconAction(
                    icon = Icons.Outlined.Close,
                    description = closeDesc,
                    tint = palette.secondary,
                    onClick = onCollapse,
                    tag = "grammar-collapse-1x-${target.messageId}",
                )
            }
            when (val state = session.loadState) {
                GrammarLoadState.Loading -> GrammarLoadingBox(session.activeLang, palette)
                is GrammarLoadState.NotInstalled ->
                    GrammarDownloadPrompt(
                        spec = state.spec,
                        downloading = session.downloading,
                        progress = session.downloadProgress,
                        failed = session.downloadError,
                        palette = palette,
                        onDownload = { session.startDownload(state.spec) },
                    )
                is GrammarLoadState.Error ->
                    GrammarDownloadPrompt(
                        spec = state.spec,
                        downloading = session.downloading,
                        progress = session.downloadProgress,
                        failed = true,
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
                            selectedTokIdx = if (selectedTokIdx == idx) -1 else idx
                        },
                        onExpandFull = { onExpandFull(selectedTokIdx) },
                        onSpeak = { session.onSpeak(target.text, session.activeLang) },
                        onSpeakPhrase = { phraseText ->
                            session.onSpeak(phraseText, session.activeLang)
                        },
                    )
            }
        }
    }
}

@Composable
internal fun GrammarLanguageSwitcherChip(
    activeLang: String,
    supportedLangs: List<String>,
    palette: VipiPalette,
    onSelectLang: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val desc = stringResource(R.string.grammar_language_label, activeLang.uppercase(Locale.ROOT))
    val canSwitch = supportedLangs.size > 1
    Box(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                    .background(palette.practiceFill)
                    .then(
                        if (canSwitch) {
                            Modifier.clickable(role = Role.Button) { expanded = true }
                                .semantics { contentDescription = desc }
                        } else Modifier
                    )
                    .padding(horizontal = 6.dp, vertical = 3.dp)
                    .testTag("grammar-lang-switcher"),
        ) {
            Text(
                text = activeLang.uppercase(Locale.ROOT),
                color = palette.practiceInk,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
            )
            if (canSwitch) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = palette.practiceInk,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            supportedLangs.forEach { code ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = code.uppercase(Locale.ROOT),
                            fontWeight =
                                if (code == activeLang) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelectLang(code)
                    },
                )
            }
        }
    }
}

/**
 * Strictly offline `1× → 2×` grammar overlay invoked from inline `1×` promotion (`⤢` / pinch-out),
 * context menus, or Atlas Grammar Lab. Never hijacks tap or long-press on resting `0×` bubbles,
 * never performs external web searches, and keeps all SQLite I/O and `explain()` work on
 * `Dispatchers.IO`.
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
) {
    if (target == null) return
    val palette = vipiPalette()
    val session =
        rememberGrammarPackSession(
            target = target,
            conversationSpeech = conversationSpeech,
            conversationTarget = conversationTarget,
            allowCellularDownloads = allowCellularDownloads,
            onBeforeSpeak = onBeforeSpeak,
            onSpeakOverride = onSpeakOverride,
        )
    var zoomLevel by
        remember(target.messageId, target.initialZoomLevel) {
            mutableIntStateOf(
                target.initialZoomLevel.coerceIn(
                    GrammarZoomLevel.INLINE.value,
                    GrammarZoomLevel.FULL.value,
                )
            )
        }
    var selectedTokIdx by
        remember(target.messageId, session.activeLang, target.initialTokIdx) {
            mutableIntStateOf(target.initialTokIdx)
        }
    val shrinkAction: () -> Unit = {
        if (onShrinkToInline != null) onShrinkToInline() else zoomLevel = 1
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val ready = session.loadState as? GrammarLoadState.Ready
        if (zoomLevel == 2 && session.loadState is GrammarLoadState.Loading) {
            Surface(
                color = palette.surface,
                modifier = Modifier.fillMaxSize().testTag("grammar-fullscreen-loading-2x"),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                ) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        GrammarIconAction(
                            icon = Icons.Outlined.Close,
                            description = stringResource(R.string.grammar_close),
                            tint = palette.ink,
                            onClick = onDismiss,
                            tag = "grammar-close-2x-loading",
                        )
                    }
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        GrammarLoadingBox(session.activeLang, palette)
                    }
                }
            }
        } else if (zoomLevel == 2 && ready != null) {
            GrammarFullScreenPane(
                engine = ready.engine,
                messageId = target.messageId,
                messageText = target.text,
                data = ready.message,
                palette = palette,
                initialTokIdx = selectedTokIdx,
                onShrinkToInline = shrinkAction,
                onClose = onDismiss,
                onSpeak = { text -> session.onSpeak(text, session.activeLang) },
                supportedLangs = session.supportedLangs,
                onSelectLang = session.onSelectLang,
            )
        } else {
            Box(
                modifier =
                    Modifier.fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.42f))
                        .clickable(onClick = onDismiss),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Surface(
                    color = palette.surface,
                    shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .clickable(enabled = false) {}
                            .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
                            .navigationBarsPadding()
                            .statusBarsPadding()
                            .testTag("grammar-sheet-1x"),
                ) {
                    Column(
                        modifier =
                            Modifier.fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        GrammarSheetHeader(
                            langs = session.supportedLangs,
                            activeLang = session.activeLang,
                            palette = palette,
                            onSelectLang = session.onSelectLang,
                            onClose = onDismiss,
                        )
                        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
                        when (val state = session.loadState) {
                            GrammarLoadState.Loading ->
                                GrammarLoadingBox(session.activeLang, palette)
                            is GrammarLoadState.NotInstalled ->
                                GrammarDownloadPrompt(
                                    spec = state.spec,
                                    downloading = session.downloading,
                                    progress = session.downloadProgress,
                                    failed = session.downloadError,
                                    palette = palette,
                                    onDownload = { session.startDownload(state.spec) },
                                )
                            is GrammarLoadState.Error ->
                                GrammarDownloadPrompt(
                                    spec = state.spec,
                                    downloading = session.downloading,
                                    progress = session.downloadProgress,
                                    failed = true,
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
                                        selectedTokIdx = if (selectedTokIdx == idx) -1 else idx
                                    },
                                    onExpandFull = { zoomLevel = 2 },
                                    onSpeak = { session.onSpeak(target.text, session.activeLang) },
                                    onSpeakPhrase = { phraseText ->
                                        session.onSpeak(phraseText, session.activeLang)
                                    },
                                )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GrammarSheetHeader(
    langs: List<String>,
    activeLang: String,
    palette: VipiPalette,
    onSelectLang: (String) -> Unit,
    onClose: () -> Unit,
) {
    val closeDesc = stringResource(R.string.grammar_close)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.grammar_title),
            color = palette.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.grammar_offline_badge),
            color = palette.practiceInk,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier.clip(RoundedCornerShape(6.dp))
                    .background(palette.practiceFill)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        Spacer(Modifier.weight(1f))
        Box(
            modifier =
                Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button, onClick = onClose)
                    .semantics { contentDescription = closeDesc }
                    .testTag("grammar-close-btn"),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Close, contentDescription = null, tint = palette.secondary)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        langs.forEach { code ->
            val selected = code == activeLang
            val desc = stringResource(R.string.grammar_language_label, code.uppercase(Locale.ROOT))
            Box(
                modifier =
                    Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.practiceFill else palette.subdued)
                        .clickable(role = Role.Button, onClick = { onSelectLang(code) })
                        .semantics { contentDescription = desc }
                        .padding(horizontal = 12.dp)
                        .testTag("grammar-lang-$code"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = code.uppercase(Locale.ROOT),
                    color = if (selected) palette.practiceInk else palette.ink,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
private fun GrammarLoadingBox(lang: String, palette: VipiPalette) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), color = palette.action)
        Text(
            text = stringResource(R.string.grammar_loading_pack, lang.uppercase(Locale.ROOT)),
            color = palette.secondary,
            fontSize = 14.sp,
        )
    }
}

@Composable
private fun GrammarDownloadPrompt(
    spec: GrammarPackSpec?,
    downloading: Boolean,
    progress: Float,
    failed: Boolean,
    palette: VipiPalette,
    onDownload: () -> Unit,
) {
    val sizeLabel = spec?.let { GrammarPackStore.formatSizeMiB(it.gzipBytes) }.orEmpty()
    val langLabel = spec?.language?.uppercase(Locale.ROOT).orEmpty()
    Column(
        modifier =
            Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("grammar-download-prompt"),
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
                color = palette.secondary.copy(alpha = 0.8f),
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }
        if (downloading) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = palette.action,
                trackColor = palette.subdued,
            )
            Text(
                text = stringResource(R.string.grammar_downloading, (progress * 100f).toInt()),
                color = palette.secondary,
                fontSize = 12.5.sp,
            )
        } else {
            if (failed) {
                Text(
                    text = stringResource(R.string.grammar_download_failed),
                    color = palette.failed,
                    fontSize = 13.sp,
                )
            }
            if (spec != null) {
                Button(
                    onClick = onDownload,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = palette.action,
                            contentColor = palette.onAction,
                        ),
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("grammar-download-button"),
                ) {
                    Icon(
                        Icons.Outlined.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text =
                            if (failed) stringResource(R.string.grammar_retry)
                            else stringResource(R.string.grammar_download_action, sizeLabel),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarInlineGlossCard(
    messageId: String,
    messageText: String,
    lang: String,
    data: UniversalMessage,
    selectedTokIdx: Int,
    palette: VipiPalette,
    onSelectTok: (Int) -> Unit,
    onExpandFull: () -> Unit,
    onSpeak: () -> Unit,
    onSpeakPhrase: (String) -> Unit = {},
) {
    val dir = if (data.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val wordIndices = data.tokens.mapIndexedNotNull { i, t -> if (t.kind == "word") i else null }
    val truncated = wordIndices.size > GRAMMAR_MAX_INLINE_WORDS
    val lastIdx =
        if (truncated) wordIndices[GRAMMAR_MAX_INLINE_WORDS - 1] else data.tokens.lastIndex
    val hdr =
        when {
            data.registerFlags.isNotEmpty() ->
                "${data.registerFlags.first().variety}: ${data.registerFlags.joinToString(", ") { it.localForm.substringBefore('/') }}"
            data.phrases.isNotEmpty() -> "“${data.phrases.first().meaning}”"
            else -> "${lang.uppercase(Locale.ROOT)} · ${data.registerStatus}"
        }
    val speakDesc = stringResource(R.string.grammar_speak)
    val expandDesc = stringResource(R.string.grammar_expand_2x)
    Column(
        modifier = Modifier.fillMaxWidth().testTag("grammar-inline-zoom-$messageId"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = hdr,
                color = if (data.registerFlags.isNotEmpty()) palette.failed else palette.secondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            GrammarIconAction(
                Icons.AutoMirrored.Outlined.VolumeUp,
                speakDesc,
                palette.action,
                onSpeak,
            )
            GrammarIconAction(
                Icons.Outlined.OpenInFull,
                expandDesc,
                palette.action,
                onExpandFull,
                tag = "grammar-expand-2x-$messageId",
            )
        }
        if (data.phrases.isNotEmpty()) {
            data.phrases.take(3).forEachIndexed { pIdx, phrase ->
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.practiceFill.copy(alpha = 0.42f))
                            .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp)
                            .testTag("grammar-inline-phrase-$messageId-$pIdx"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = phrase.displayForm,
                            color = palette.practiceInk,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = phrase.meaning,
                            color = palette.secondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GrammarIconAction(
                        icon = Icons.AutoMirrored.Outlined.VolumeUp,
                        description = "$speakDesc: ${phrase.displayForm}",
                        tint = palette.action,
                        onClick = { onSpeakPhrase(phrase.displayForm) },
                        tag = "grammar-phrase-speak-$messageId-$pIdx",
                    )
                }
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides dir) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (idx in 0..lastIdx) {
                    val tok = data.tokens[idx]
                    if (tok.kind == "punct") continue
                    GrammarInlineTokenChip(
                        lang = lang,
                        tok = tok,
                        active = idx == selectedTokIdx,
                        dial =
                            data.registerFlags.firstOrNull {
                                it.surface == tok.raw && it.localForm != "ما ... ش"
                            },
                        palette = palette,
                        onClick = { onSelectTok(idx) },
                        tag = "grammar-inline-tok-$messageId-$idx",
                    )
                }
            }
        }
        if (truncated) {
            Box(
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onExpandFull)
                        .padding(horizontal = 4.dp)
                        .testTag("grammar-full-breakdown-$messageId"),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(R.string.grammar_expand_2x_count, wordIndices.size),
                    color = palette.action,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        } else if (messageText.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun GrammarInlineTokenChip(
    lang: String,
    tok: UniversalToken,
    active: Boolean,
    dial: UniversalRegisterFlag?,
    palette: VipiPalette,
    onClick: () -> Unit,
    tag: String,
) {
    val p = tok.primary
    val topWord =
        when {
            lang == "ar" && p != null && p.dialectTag.isEmpty() && dial == null -> p.reading
            tok.kind == "word" -> tok.raw
            else -> isolateGrammarLtr(tok.raw)
        }
    val readingSub =
        if (lang in setOf("ja", "zh", "ko") && p != null && p.reading.isNotEmpty()) {
            p.reading.substringBefore(" (")
        } else ""
    val gloss =
        when {
            tok.kind != "word" -> ""
            dial != null && (p == null || p.dialectTag.isEmpty()) ->
                "≈ ${dial.stdEquiv.substringBefore('/').trim()}"
            p != null -> p.shortGloss
            else -> "?"
        }
    val isWord = tok.kind == "word"
    val desc = if (gloss.isNotEmpty()) "$topWord: $gloss" else topWord
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier =
            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (active) palette.practiceFill else palette.subdued.copy(alpha = 0.45f)
                )
                .then(
                    if (isWord) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                            .semantics { contentDescription = desc }
                            .testTag(tag)
                    } else Modifier
                )
                .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        if (readingSub.isNotEmpty()) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    readingSub,
                    color = palette.secondary,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    maxLines = 1,
                )
            }
        }
        Text(
            topWord,
            color = if (active) palette.practiceInk else palette.ink,
            fontSize = if (lang in setOf("ar", "ja", "zh")) 18.sp else 15.5.sp,
            lineHeight = if (lang == "ar") 24.sp else 20.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
        if (gloss.isNotEmpty()) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    gloss,
                    color =
                        when {
                            active -> palette.practiceInk
                            dial != null && (p == null || p.dialectTag.isEmpty()) -> palette.failed
                            else -> palette.secondary
                        },
                    fontSize = 10.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun GrammarIconAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    tint: Color,
    onClick: () -> Unit,
    tag: String? = null,
) {
    Box(
        modifier =
            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description }
                .then(if (tag != null) Modifier.testTag(tag) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}
