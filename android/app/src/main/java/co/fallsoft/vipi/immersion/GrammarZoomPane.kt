package co.fallsoft.vipi.immersion

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.CloseFullscreen
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface GrammarNavEntry {
    data class Word(val tokenIndex: Int, val synthetic: UniversalToken? = null) : GrammarNavEntry

    data class Concept(val conceptId: String) : GrammarNavEntry
}

/**
 * Full-screen offline grammar & cross-language concept-graph editorial canvas. Zero nested cards,
 * zero language dropdown, strictly offline with `>= 48dp` touch targets, pull-down compact return,
 * right-swipe stack pop, sticky RTL/LTR interlinear sentence rail, and attribution footer.
 */
@Composable
internal fun GrammarFullScreenPane(
    engine: GrammarPackEngine,
    messageId: String,
    messageText: String,
    data: UniversalMessage,
    palette: VipiPalette,
    initialTokIdx: Int,
    onShrinkToInline: (() -> Unit)? = null,
    onClose: () -> Unit,
    onSpeak: (String) -> Unit,
) {
    val firstWord = data.tokens.indexOfFirst { it.kind == "word" && it.resolved }.coerceAtLeast(0)
    val startIdx =
        if (initialTokIdx in data.tokens.indices && data.tokens[initialTokIdx].kind == "word") {
            initialTokIdx
        } else firstWord
    val navStack =
        remember(engine.lang, messageId) {
            mutableStateListOf<GrammarNavEntry>(GrammarNavEntry.Word(startIdx))
        }
    val scrollState = rememberScrollState()
    var altIndex by remember(navStack.lastOrNull()) { mutableIntStateOf(0) }
    var showExtras by remember(navStack.lastOrNull()) { mutableStateOf(false) }
    var activeConstrIdx by remember(engine.lang, messageId) { mutableIntStateOf(-1) }
    var pullAccum by remember { mutableFloatStateOf(0f) }

    val current = navStack.last()
    val hiSet = computeHighlightSet(current, data, activeConstrIdx)
    val currentOnShrinkOrClose by rememberUpdatedState(onShrinkToInline ?: onClose)
    val pullThresholdPx = with(LocalDensity.current) { 64.dp.toPx() }
    LaunchedEffect(current) { scrollState.scrollTo(0) }

    val nested =
        remember(scrollState, pullThresholdPx) {
            object : NestedScrollConnection {
                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    if (
                        scrollState.value == 0 &&
                            available.y > 0f &&
                            source == NestedScrollSource.UserInput
                    ) {
                        pullAccum += available.y
                        if (pullAccum > pullThresholdPx) {
                            pullAccum = 0f
                            currentOnShrinkOrClose()
                        }
                        return Offset(0f, available.y)
                    } else if (consumed.y < 0f) {
                        pullAccum = 0f
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(
                    consumed: Velocity,
                    available: Velocity,
                ): Velocity {
                    pullAccum = 0f
                    return Velocity.Zero
                }
            }
        }

    val shrinkDesc = stringResource(R.string.grammar_shrink_1x)
    Column(
        modifier =
            Modifier.fillMaxSize()
                .background(palette.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .grammarPinchZoom(
                    currentLevel = GrammarZoomLevel.FULL.value,
                    enabled = true,
                    accessibilityLabel = shrinkDesc,
                    onZoomLevelChange = { next ->
                        if (next <= GrammarZoomLevel.INLINE.value) {
                            (onShrinkToInline ?: onClose)()
                        }
                    },
                )
                .testTag("grammar-fullscreen-2x")
    ) {
        GrammarFullHeader(
            lang = engine.lang,
            palette = palette,
            onClose = onClose,
            onShrinkToInline = onShrinkToInline,
            onSpeak = { onSpeak(messageText) },
        )
        HorizontalDivider(color = palette.separator.copy(alpha = 0.65f), thickness = 0.5.dp)
        GrammarSentenceRail(
            lang = engine.lang,
            data = data,
            hiSet = hiSet,
            compact = scrollState.value > 60,
            palette = palette,
            onSpeak = { onSpeak(messageText) },
            onSelectToken = { idx ->
                activeConstrIdx = -1
                navStack.clear()
                navStack.add(GrammarNavEntry.Word(idx))
            },
        )
        if (data.constructions.isNotEmpty()) {
            GrammarClauseStrip(
                constructions = data.constructions,
                activeIdx = activeConstrIdx,
                palette = palette,
                onToggle = { ci -> activeConstrIdx = if (activeConstrIdx == ci) -1 else ci },
                onSpeakClause = { clauseText ->
                    if (clauseText.isNotBlank()) onSpeak(clauseText)
                },
            )
        }
        HorizontalDivider(color = palette.separator.copy(alpha = 0.65f), thickness = 0.5.dp)

        GrammarPaneScrollBody(
            engine = engine,
            data = data,
            paneState =
                GrammarPaneScrollState(
                    current = current,
                    navStack = navStack,
                    scrollState = scrollState,
                    nested = nested,
                    altIndex = altIndex,
                    showExtras = showExtras,
                ),
            palette = palette,
            onCycleAlt = { size -> altIndex = (altIndex + 1) % size },
            onToggleExtras = { showExtras = !showExtras },
            onSpeak = onSpeak,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )

        if (navStack.size >= 2) {
            GrammarBreadcrumbBar(
                navStack = navStack,
                data = data,
                engine = engine,
                palette = palette,
                onPop = { navStack.removeAt(navStack.lastIndex) },
                onPopTo = { targetIdx ->
                    while (navStack.size > targetIdx + 1) {
                        navStack.removeAt(navStack.lastIndex)
                    }
                },
            )
        }
    }
}

private fun computeHighlightSet(
    current: GrammarNavEntry,
    data: UniversalMessage,
    activeConstrIdx: Int,
): Set<Int> {
    val activeConstr = data.constructions.getOrNull(activeConstrIdx)
    if (activeConstr != null && (activeConstr.startIdx >= 0 || activeConstr.endIdx >= 0)) {
        return buildSet {
            if (activeConstr.startIdx >= 0) add(activeConstr.startIdx)
            if (activeConstr.endIdx >= 0) add(activeConstr.endIdx)
        }
    }
    return when (current) {
        is GrammarNavEntry.Word ->
            if (current.synthetic == null) setOf(current.tokenIndex) else emptySet()
        is GrammarNavEntry.Concept -> data.conceptOccurrences[current.conceptId]?.toSet().orEmpty()
    }
}

private data class GrammarPaneScrollState(
    val current: GrammarNavEntry,
    val navStack: androidx.compose.runtime.snapshots.SnapshotStateList<GrammarNavEntry>,
    val scrollState: androidx.compose.foundation.ScrollState,
    val nested: NestedScrollConnection,
    val altIndex: Int,
    val showExtras: Boolean,
)

@Composable
private fun GrammarPaneScrollBody(
    engine: GrammarPackEngine,
    data: UniversalMessage,
    paneState: GrammarPaneScrollState,
    palette: VipiPalette,
    onCycleAlt: (Int) -> Unit,
    onToggleExtras: () -> Unit,
    onSpeak: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val current = paneState.current
    val navStack = paneState.navStack
    val scrollState = paneState.scrollState
    val nested = paneState.nested
    val altIndex = paneState.altIndex
    val showExtras = paneState.showExtras
    val scope = rememberCoroutineScope()
    val isDark = isDarkGrammarPalette(palette)
    Column(
        modifier =
            modifier
                .nestedScroll(nested)
                .pointerInput(navStack.size) {
                    var dx = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { dx = 0f },
                        onHorizontalDrag = { _, d -> dx += d },
                        onDragEnd = {
                            if (dx > 110f && navStack.size > 1) {
                                navStack.removeAt(navStack.lastIndex)
                            }
                        },
                    )
                }
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .testTag("grammar-entry-pane-2x"),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (data.phrases.isNotEmpty()) {
            data.phrases.forEachIndexed { pIdx, phrase ->
                GrammarPhraseAccentCard(
                    title = phrase.displayForm,
                    subtitle = phrase.meaning,
                    explanation = phrase.explanation,
                    isDark = isDark,
                    palette = palette,
                    onSpeak = { onSpeak(phrase.displayForm) },
                    tag = "grammar-2x-phrase-$pIdx",
                    speakTag = "grammar-2x-phrase-speak-$pIdx",
                )
            }
            HorizontalDivider(color = palette.separator.copy(alpha = 0.55f), thickness = 0.5.dp)
        }
        when (current) {
            is GrammarNavEntry.Word -> {
                val tok = current.synthetic ?: data.tokens.getOrNull(current.tokenIndex)
                val base = tok?.primary
                if (tok == null || base == null) {
                    Text(tok?.raw.orEmpty(), color = palette.ink, fontSize = 24.sp)
                    Text(
                        stringResource(R.string.grammar_no_entry),
                        color = palette.secondary,
                        fontSize = 14.sp,
                    )
                } else {
                    val all = listOf(base) + base.altReadings
                    val active = all.getOrElse(altIndex) { base }
                    val callbacks =
                        GrammarEntryCallbacks(
                            onCycleAlt = { onCycleAlt(all.size) },
                            onToggleExtras = onToggleExtras,
                            onOpenConcept = { cid ->
                                if (cid in engine.concepts) {
                                    navStack.add(GrammarNavEntry.Concept(cid))
                                }
                            },
                            onInspectSibling = { lem ->
                                scope.launch {
                                    val inspected =
                                        withContext(Dispatchers.IO) { engine.inspectLemma(lem) }
                                    if (inspected != null) {
                                        navStack.add(GrammarNavEntry.Word(-1, inspected))
                                    }
                                }
                            },
                            onSpeak = onSpeak,
                        )
                    GrammarEntryBody(
                        engine = engine,
                        entry = active,
                        tok = tok,
                        altCount = all.size,
                        altIndex = altIndex,
                        showExtras = showExtras,
                        palette = palette,
                        callbacks = callbacks,
                    )
                }
            }
            is GrammarNavEntry.Concept -> {
                engine.concepts[current.conceptId]?.let { node ->
                    GrammarConceptBody(
                        node = node,
                        engine = engine,
                        data = data,
                        palette = palette,
                        onOpenConcept = { cid ->
                            if (cid in engine.concepts && cid != node.conceptId) {
                                navStack.add(GrammarNavEntry.Concept(cid))
                            }
                        },
                        onJumpToken = { idx ->
                            navStack.clear()
                            navStack.add(GrammarNavEntry.Word(idx))
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = engine.attribution,
            color = palette.secondary.copy(alpha = 0.72f),
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            modifier = Modifier.testTag("grammar-attribution-footer"),
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
internal fun GrammarFullHeader(
    lang: String,
    palette: VipiPalette,
    onClose: () -> Unit,
    onShrinkToInline: (() -> Unit)? = null,
    onSpeak: (() -> Unit)? = null,
) {
    val backLabel = stringResource(R.string.grammar_back_to_chat)
    val speakDesc = stringResource(R.string.grammar_speak)
    val shrinkDesc = stringResource(R.string.grammar_shrink_1x)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier =
                Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onClose)
                    .semantics { contentDescription = backLabel }
                    .padding(horizontal = 8.dp)
                    .testTag("grammar-close-2x"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = null,
                tint = palette.action,
            )
            Text(
                backLabel,
                color = palette.action,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.weight(1f))
        Text(
            text = localizedGrammarLanguageName(lang),
            color = palette.secondary,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Medium,
            modifier =
                Modifier.padding(
                        end = if (onSpeak == null && onShrinkToInline == null) 12.dp else 4.dp
                    )
                    .testTag("grammar-language-label"),
        )
        if (onSpeak != null) {
            GrammarIconAction(
                Icons.AutoMirrored.Outlined.VolumeUp,
                speakDesc,
                palette.action,
                onSpeak,
            )
        }
        if (onShrinkToInline != null) {
            GrammarIconAction(
                Icons.Outlined.CloseFullscreen,
                shrinkDesc,
                palette.ink,
                onShrinkToInline,
                tag = "grammar-shrink-1x",
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarSentenceRail(
    lang: String,
    data: UniversalMessage,
    hiSet: Set<Int>,
    compact: Boolean,
    palette: VipiPalette,
    onSpeak: () -> Unit,
    onSelectToken: (Int) -> Unit,
) {
    val isDark = isDarkGrammarPalette(palette)
    val presentRoles = presentPosRoles(data)
    val speakDesc = stringResource(R.string.grammar_speak)
    val summary =
        when {
            data.registerFlags.isNotEmpty() ->
                data.registerFlags.first().let {
                    "${it.variety} · ≈ ${it.stdEquiv.substringBefore('/').trim()}"
                }
            data.phrases.isNotEmpty() -> "“${data.phrases.first().meaning}”"
            else -> ""
        }
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(palette.surface)
                .padding(horizontal = 20.dp, vertical = if (compact) 6.dp else 12.dp)
                .testTag("grammar-rail-2x"),
        verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 8.dp),
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(max = if (compact) 76.dp else 188.dp)
                    .verticalScroll(rememberScrollState())
        ) {
            CompositionLocalProvider(
                LocalLayoutDirection provides
                    if (data.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    data.tokens.forEachIndexed { idx, tok ->
                        if (tok.kind == "punct") return@forEachIndexed
                        GrammarEditorialToken(
                            lang = lang,
                            tok = tok,
                            active = idx in hiSet,
                            dial =
                                data.registerFlags.firstOrNull {
                                    it.surface == tok.raw && it.localForm != "ما ... ش"
                                },
                            isDark = isDark,
                            palette = palette,
                            onClick = { onSelectToken(idx) },
                            tag = "grammar-rail-tok-$idx",
                            heroScale = !compact,
                        )
                    }
                }
            }
        }
        if (!compact) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GrammarPosLegendRow(
                    roles = presentRoles,
                    isDark = isDark,
                    palette = palette,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    modifier =
                        Modifier.heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button, onClick = onSpeak)
                            .semantics { contentDescription = speakDesc }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = speakDesc,
                        color = palette.action,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    color = palette.secondary,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GrammarClauseStrip(
    constructions: List<ClauseBracket>,
    activeIdx: Int,
    palette: VipiPalette,
    onToggle: (Int) -> Unit,
    onSpeakClause: (String) -> Unit = {},
) {
    val isDark = isDarkGrammarPalette(palette)
    val plumRaw = GrammarPosRole.PHRASE.accent(isDark)
    val plum =
        GrammarPosRole.PHRASE.editorialInkColor(
            isDark,
            effectiveGrammarBackdrop(palette),
            palette.ink,
        )
    val active = constructions.getOrNull(activeIdx)
    val speakDesc = stringResource(R.string.grammar_speak)
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 4.dp)
                .testTag("grammar-clause-strip-2x"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            constructions.take(5).forEachIndexed { ci, con ->
                val sel = ci == activeIdx
                val label = "${con.shortLabel}  ${con.surface}".trim()
                Box(
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(role = Role.Button) { onToggle(ci) }
                            .semantics { contentDescription = con.label }
                            .drawBehind {
                                if (sel) {
                                    val stroke = 2.dp.toPx()
                                    drawRect(
                                        color = plumRaw,
                                        topLeft = Offset(0f, size.height - stroke),
                                        size = Size(size.width, stroke),
                                    )
                                }
                            }
                            .padding(horizontal = 2.dp)
                            .testTag("grammar-clause-pill-${con.type}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (sel) plum else palette.secondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        if (active != null) {
            HorizontalDivider(color = palette.separator.copy(alpha = 0.5f), thickness = 0.5.dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = active.explanation,
                    color = palette.secondary,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    modifier =
                        Modifier.weight(1f)
                            .padding(vertical = 6.dp)
                            .testTag("grammar-clause-expl-2x"),
                )
                if (active.surface.isNotBlank()) {
                    GrammarIconAction(
                        icon = Icons.AutoMirrored.Outlined.VolumeUp,
                        description = "$speakDesc: ${active.surface}",
                        tint = plum,
                        onClick = { onSpeakClause(active.surface) },
                        tag = "grammar-clause-speak-2x",
                    )
                }
            }
        }
    }
}
