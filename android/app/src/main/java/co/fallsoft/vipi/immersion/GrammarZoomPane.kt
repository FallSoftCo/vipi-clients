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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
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
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiPalette
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface GrammarNavEntry {
    data class Word(val tokenIndex: Int, val synthetic: UniversalToken? = null) : GrammarNavEntry

    data class Concept(val conceptId: String) : GrammarNavEntry
}

/**
 * Full-screen `2×` offline grammar & cross-language concept-graph view. Strictly offline (zero
 * external search links), with `>= 48dp` touch targets, `VipiPalette` theme tokens, pull-down `2× →
 * 1×`, right-swipe stack pop, sticky RTL/LTR rail, clause-bracket strip, and attribution footer.
 */
@Composable
internal fun GrammarFullScreenPane(
    engine: GrammarPackEngine,
    messageId: String,
    messageText: String,
    data: UniversalMessage,
    palette: VipiPalette,
    initialTokIdx: Int,
    onShrinkToInline: () -> Unit,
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
    LaunchedEffect(current) { scrollState.scrollTo(0) }

    val nested = remember {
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
                    if (pullAccum > 140f) {
                        pullAccum = 0f
                        onShrinkToInline()
                    }
                    return Offset(0f, available.y)
                } else if (consumed.y < 0f) {
                    pullAccum = 0f
                }
                return Offset.Zero
            }
        }
    }

    Column(
        modifier =
            Modifier.fillMaxSize()
                .background(palette.surface)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("grammar-fullscreen-2x")
    ) {
        GrammarFullHeader(
            lang = engine.lang,
            palette = palette,
            onClose = onClose,
            onShrinkToInline = onShrinkToInline,
            onSpeak = { onSpeak(messageText) },
        )
        GrammarSentenceRail(
            data = data,
            hiSet = hiSet,
            compact = scrollState.value > 60,
            palette = palette,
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
            )
        }
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)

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
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .testTag("grammar-entry-pane-2x"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when (current) {
            is GrammarNavEntry.Word -> {
                val tok = current.synthetic ?: data.tokens.getOrNull(current.tokenIndex)
                val base = tok?.primary
                if (tok == null || base == null) {
                    Text(tok?.raw.orEmpty(), color = palette.ink, fontSize = 22.sp)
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
        Spacer(Modifier.height(8.dp))
        Text(
            text = engine.attribution,
            color = palette.secondary.copy(alpha = 0.78f),
            fontSize = 10.5.sp,
            lineHeight = 14.sp,
            modifier = Modifier.testTag("grammar-attribution-footer"),
        )
        Spacer(Modifier.height(12.dp))
    }
}

private data class GrammarEntryCallbacks(
    val onCycleAlt: () -> Unit,
    val onToggleExtras: () -> Unit,
    val onOpenConcept: (String) -> Unit,
    val onInspectSibling: (String) -> Unit,
    val onSpeak: (String) -> Unit,
)

@Composable
private fun GrammarFullHeader(
    lang: String,
    palette: VipiPalette,
    onClose: () -> Unit,
    onShrinkToInline: () -> Unit,
    onSpeak: () -> Unit,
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
            lang.uppercase(Locale.ROOT),
            color = palette.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
        GrammarIconAction(Icons.AutoMirrored.Outlined.VolumeUp, speakDesc, palette.action, onSpeak)
        GrammarIconAction(
            Icons.Outlined.CloseFullscreen,
            shrinkDesc,
            palette.ink,
            onShrinkToInline,
            tag = "grammar-shrink-1x",
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarSentenceRail(
    data: UniversalMessage,
    hiSet: Set<Int>,
    compact: Boolean,
    palette: VipiPalette,
    onSelectToken: (Int) -> Unit,
) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(max = if (compact) 76.dp else 172.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .testTag("grammar-rail-2x")
    ) {
        CompositionLocalProvider(
            LocalLayoutDirection provides
                if (data.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                data.tokens.forEachIndexed { idx, tok ->
                    if (tok.kind == "punct") return@forEachIndexed
                    val hi = idx in hiSet
                    val p = tok.primary
                    val top =
                        if (data.isRtl && p != null && p.dialectTag.isEmpty()) p.reading
                        else tok.raw
                    val gloss = p?.shortGloss ?: "?"
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier =
                            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (hi) palette.practiceFill else palette.surface)
                                .then(
                                    if (tok.kind == "word") {
                                        Modifier.clickable(role = Role.Button) {
                                                onSelectToken(idx)
                                            }
                                            .semantics { contentDescription = "$top: $gloss" }
                                            .testTag("grammar-rail-tok-$idx")
                                    } else Modifier
                                )
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Text(
                            top,
                            color = if (hi) palette.practiceInk else palette.ink,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            fontWeight = if (hi) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        if (tok.kind == "word") {
                            CompositionLocalProvider(
                                LocalLayoutDirection provides LayoutDirection.Ltr
                            ) {
                                Text(
                                    gloss,
                                    color = if (hi) palette.practiceInk else palette.secondary,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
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
) {
    val active = constructions.getOrNull(activeIdx)
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 6.dp)
                .testTag("grammar-clause-strip-2x"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            constructions.take(5).forEachIndexed { ci, con ->
                val sel = ci == activeIdx
                val label = "${con.shortLabel}  ${con.surface}".trim()
                Box(
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (sel) palette.practiceFill else palette.subdued)
                            .clickable(role = Role.Button) { onToggle(ci) }
                            .semantics { contentDescription = con.label }
                            .padding(horizontal = 10.dp)
                            .testTag("grammar-clause-pill-${con.type}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        color = if (sel) palette.practiceInk else palette.action,
                        fontSize = 12.sp,
                        fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        if (active != null) {
            Text(
                text = active.explanation,
                color = palette.secondary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                modifier = Modifier.testTag("grammar-clause-expl-2x"),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarEntryBody(
    engine: GrammarPackEngine,
    entry: UniversalEntry,
    tok: UniversalToken,
    altCount: Int,
    altIndex: Int,
    showExtras: Boolean,
    palette: VipiPalette,
    callbacks: GrammarEntryCallbacks,
) {
    val onCycleAlt = callbacks.onCycleAlt
    val onToggleExtras = callbacks.onToggleExtras
    val onOpenConcept = callbacks.onOpenConcept
    val onInspectSibling = callbacks.onInspectSibling
    val onSpeak = callbacks.onSpeak
    val speakDesc = stringResource(R.string.grammar_speak)
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = if (engine.isRtl && entry.dialectTag.isEmpty()) entry.reading else entry.surface,
            color = palette.ink,
            fontSize = 24.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f),
        )
        if (altCount > 1) {
            val altDesc = stringResource(R.string.grammar_alt_reading, altIndex + 1, altCount)
            Box(
                modifier =
                    Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onCycleAlt)
                        .semantics { contentDescription = altDesc }
                        .padding(horizontal = 8.dp)
                        .testTag("grammar-alt-reading"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "${altIndex + 1}/$altCount ▾",
                    color = palette.action,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        GrammarIconAction(
            Icons.AutoMirrored.Outlined.VolumeUp,
            speakDesc,
            palette.action,
            onClick = { onSpeak(entry.reading.ifEmpty { entry.surface }) },
        )
    }
    if (!engine.isRtl && entry.reading.isNotEmpty()) {
        Text(entry.reading, color = palette.secondary, fontSize = 13.5.sp)
    }
    if (entry.morphemes.size > 1) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                entry.morphemes.joinToString("  ·  ") { m ->
                    if (engine.isRtl) "${isolateGrammarRtl(m.form)} ${m.gloss}"
                    else "${m.form} ${m.gloss}"
                },
                color = palette.secondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        }
    }
    if (entry.senses.isNotEmpty()) {
        val txt =
            if (entry.senses.size == 1) entry.senses[0]
            else entry.senses.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("   ")
        Text(txt, color = palette.ink, fontSize = 15.sp, lineHeight = 22.sp)
    }
    GrammarEntryMeta(entry, palette)
    tok.chatNotes.forEach { Text(it, color = palette.secondary, fontSize = 12.sp) }

    val mainCards = entry.cards.filter { it.category != "ud_pos" }
    val udCard = entry.cards.firstOrNull { it.category == "ud_pos" }
    if (mainCards.isNotEmpty()) {
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        mainCards.forEach { card ->
            val lead = card.localForm.ifEmpty { card.title.substringBefore(" ") }
            ConceptLinkedText(
                raw = card.explanation,
                palette = palette,
                leadBold = lead,
                onConceptClick = onOpenConcept,
            )
        }
    }
    if (entry.chars.isNotEmpty()) {
        GrammarCharBreakdownRow(entry.chars, palette)
    }
    if (entry.rootSiblings.isNotEmpty() && entry.root.isNotEmpty()) {
        GrammarRootFamilyRow(
            entry.root,
            entry.rootSiblings,
            palette,
            onOpenConcept,
            onInspectSibling,
        )
    }
    if (entry.conceptIds.isNotEmpty()) {
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            entry.conceptIds.take(6).forEach { cid ->
                val c = engine.concepts[cid] ?: return@forEach
                Box(
                    modifier =
                        Modifier.heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.subdued.copy(alpha = 0.6f))
                            .clickable(role = Role.Button) { onOpenConcept(cid) }
                            .padding(horizontal = 10.dp)
                            .testTag("grammar-chip-concept-$cid"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        c.title,
                        color = palette.action,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }
    }
    val hasExtras =
        entry.wiktExample.isNotEmpty() ||
            entry.wiktEtymology.isNotEmpty() ||
            udCard != null ||
            entry.extraNote.isNotEmpty()
    if (hasExtras) {
        val detailsLabel = stringResource(R.string.grammar_details)
        Box(
            modifier =
                Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button, onClick = onToggleExtras)
                    .padding(horizontal = 4.dp)
                    .testTag("grammar-toggle-extras"),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                "${if (showExtras) "▾" else "▸"} $detailsLabel",
                color = palette.secondary,
                fontSize = 13.sp,
            )
        }
        if (showExtras) {
            if (entry.extraNote.isNotEmpty()) {
                Text(entry.extraNote, color = palette.secondary, fontSize = 12.5.sp)
            }
            if (entry.wiktExample.isNotEmpty()) {
                Text(entry.wiktExample, color = palette.ink, fontSize = 13.sp)
            }
            if (entry.wiktEtymology.isNotEmpty()) {
                Text(entry.wiktEtymology, color = palette.secondary, fontSize = 12.sp)
            }
            if (udCard != null) {
                Text(
                    "${udCard.title}: ${udCard.explanation}",
                    color = palette.secondary,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarEntryMeta(entry: UniversalEntry, palette: VipiPalette) {
    val meta = buildList {
        if (entry.dialectTag.isNotEmpty()) add(entry.dialectTag)
        if (entry.root.isNotEmpty()) add(isolateGrammarRtl(entry.root.replace('.', '-')))
        if (entry.subpos.isNotEmpty() && !(entry.subpos.startsWith("prt") && entry.pos != "part")) {
            add(entry.subpos)
        }
        add(entry.pos)
        entry.features["per"]?.let { p ->
            val g = entry.features["gen"].orEmpty().takeIf { it in setOf("m", "f") }.orEmpty()
            val n =
                entry.features["num"]
                    .orEmpty()
                    .takeIf { it in setOf("s", "d", "p", "sg", "pl") }
                    .orEmpty()
            add("$p$g$n")
        }
        entry.features["cas"]?.let {
            add(
                when (it) {
                    "n" -> "nom"
                    "a" -> "acc"
                    "g" -> "gen"
                    else -> it
                }
            )
        }
        entry.features["stt"]?.let {
            add(
                when (it) {
                    "d" -> "def"
                    "i" -> "indef"
                    "c" -> "construct"
                    else -> it
                }
            )
        }
        entry.features["mod"]?.let {
            add(
                when (it) {
                    "i" -> "ind"
                    "s" -> "subj"
                    "j" -> "juss"
                    else -> it
                }
            )
        }
        if (entry.plurals.isNotEmpty() && entry.pos in setOf("noun", "adj")) {
            val uniq =
                entry.plurals
                    .split('|')
                    .map { it.trim() }
                    .filter { it.isNotEmpty() }
                    .distinctBy {
                        it.replace(Regex("""[\u064B-\u065F]"""), "").removePrefix("ال")
                    }
                    .take(2)
            if (uniq.isNotEmpty()) add("pl. ${isolateGrammarRtl(uniq.joinToString("، "))}")
        }
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Text(
            meta.joinToString(" · "),
            color = palette.secondary,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
        )
    }
    if (entry.sunMoonNote.isNotEmpty()) {
        Text(entry.sunMoonNote, color = palette.secondary, fontSize = 12.sp)
    }
    if (entry.wiktVerbInfo.isNotEmpty()) {
        Text(entry.wiktVerbInfo, color = palette.secondary, fontSize = 12.5.sp)
    }
    if (entry.paradigm.size >= 2) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                entry.paradigm.forEach { (k, v) ->
                    Text("$k ${isolateGrammarRtl(v)}", color = palette.secondary, fontSize = 12.sp)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarCharBreakdownRow(chars: List<CharBreakdown>, palette: VipiPalette) {
    HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        chars.forEach { ch ->
            val strokesLabel =
                if (ch.strokes > 0)
                    " · ${stringResource(R.string.grammar_strokes_format, ch.strokes)}"
                else ""
            Column {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        ch.ch,
                        color = palette.action,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        ch.readingAlt.ifEmpty { ch.reading },
                        color = palette.secondary,
                        fontSize = 11.5.sp,
                        modifier = Modifier.alignByBaseline(),
                    )
                }
                Text(
                    ch.meaning +
                        strokesLabel +
                        (if (ch.grade.isNotEmpty()) " · ${ch.grade}" else ""),
                    color = palette.ink,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarRootFamilyRow(
    root: String,
    siblings: List<RootSibling>,
    palette: VipiPalette,
    onOpenConcept: (String) -> Unit,
    onInspectSibling: (String) -> Unit,
) {
    HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier =
                Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { onOpenConcept("ar:root") }
                    .padding(horizontal = 8.dp)
                    .testTag("grammar-open-concept-root"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                root.replace('.', '-'),
                color = palette.action,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        siblings.forEach { s ->
            Box(
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { onInspectSibling(s.lemma) }
                        .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("${s.lemma} ${s.gloss}", color = palette.ink, fontSize = 13.sp)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarConceptBody(
    node: ConceptNode,
    engine: GrammarPackEngine,
    data: UniversalMessage,
    palette: VipiPalette,
    onOpenConcept: (String) -> Unit,
    onJumpToken: (Int) -> Unit,
) {
    val isArNode = engine.lang == "ar" || node.lang == engine.lang
    val showLocal =
        node.localTerm.isNotEmpty() &&
            (isArNode || node.localTerm.none { it.code in 0x0600..0x06FF })
    val showExample =
        node.example.isNotEmpty() && (isArNode || node.example.none { it.code in 0x0600..0x06FF })
    val showExtra = node.extraNote.isNotEmpty() && (isArNode || !node.extraNote.contains("Arabic"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            node.title,
            color = palette.ink,
            fontSize = 21.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.alignByBaseline().testTag("grammar-concept-title"),
        )
        if (showLocal) {
            Text(
                node.localTerm,
                color = palette.secondary,
                fontSize = 16.sp,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
    ConceptLinkedText(
        raw = node.plainDef,
        palette = palette,
        onConceptClick = onOpenConcept,
        fontSizeSp = 15f,
    )
    if (showExample) {
        Text(node.example, color = palette.secondary, fontSize = 13.5.sp, lineHeight = 20.sp)
    }
    val occ = data.conceptOccurrences[node.conceptId].orEmpty()
    if (occ.isNotEmpty()) {
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.grammar_here),
                color = palette.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.width(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                occ.distinct().take(8).forEach { idx ->
                    val t = data.tokens.getOrNull(idx) ?: return@forEach
                    Box(
                        modifier =
                            Modifier.heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onJumpToken(idx) }
                                .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(t.raw, color = palette.action, fontSize = 15.5.sp)
                    }
                }
            }
        }
    }
    val cross = engine.crossLang[node.conceptId].orEmpty()
    if (cross.isNotEmpty()) {
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        Text(
            stringResource(R.string.grammar_across_languages),
            color = palette.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("grammar-cross-lang-section"),
        )
        cross.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Text(
                    row.lang.uppercase(Locale.ROOT),
                    color = if (row.lang == engine.lang) palette.action else palette.secondary,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.width(32.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        val form = if (row.lang == "ar") isolateGrammarRtl(row.form) else row.form
                        Text(
                            "$form  —  ${row.gloss}",
                            color = palette.ink,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Text(
                        row.note,
                        color = palette.secondary,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
        }
    }
    GrammarConceptRelations(node, engine, palette, onOpenConcept)
    if (showExtra) {
        Text(node.extraNote, color = palette.secondary, fontSize = 12.5.sp, lineHeight = 18.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarConceptRelations(
    node: ConceptNode,
    engine: GrammarPackEngine,
    palette: VipiPalette,
    onOpenConcept: (String) -> Unit,
) {
    val grouped = node.edges.groupBy { it.rel }
    if (grouped.isEmpty()) return
    val relLabels =
        listOf(
            "is_a" to stringResource(R.string.grammar_rel_kind_of),
            "contrasts" to stringResource(R.string.grammar_rel_compare),
            "triggered_by" to stringResource(R.string.grammar_rel_triggered),
            "uses" to stringResource(R.string.grammar_rel_uses),
            "part_of" to stringResource(R.string.grammar_rel_part_of),
        )
    HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    relLabels.forEach { (rel, lbl) ->
        val edges = grouped[rel].orEmpty()
        if (edges.isEmpty()) return@forEach
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                lbl,
                color = palette.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.width(72.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                edges.forEach { edge ->
                    val target = engine.concepts[edge.to] ?: return@forEach
                    Box(
                        modifier =
                            Modifier.heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button) { onOpenConcept(edge.to) }
                                .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(target.title, color = palette.action, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun GrammarBreadcrumbBar(
    navStack: List<GrammarNavEntry>,
    data: UniversalMessage,
    engine: GrammarPackEngine,
    palette: VipiPalette,
    onPop: () -> Unit,
    onPopTo: (Int) -> Unit,
) {
    val backDesc = stringResource(R.string.grammar_breadcrumb_back)
    HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(palette.subdued)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("grammar-breadcrumb-bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        GrammarIconAction(
            Icons.AutoMirrored.Outlined.ArrowBack,
            backDesc,
            palette.action,
            onPop,
            tag = "grammar-breadcrumb-back",
        )
        val labels = navStack.mapIndexed { i, e ->
            i to
                when (e) {
                    is GrammarNavEntry.Word ->
                        (e.synthetic ?: data.tokens.getOrNull(e.tokenIndex))?.raw ?: "?"
                    is GrammarNavEntry.Concept -> engine.concepts[e.conceptId]?.title ?: e.conceptId
                }
        }
        val vis =
            if (labels.size > 3) listOf(labels.first(), -1 to "…") + labels.takeLast(2) else labels
        vis.forEachIndexed { pos, (si, lbl) ->
            if (pos > 0) Text("›", color = palette.secondary, fontSize = 13.sp)
            val clickable = si >= 0 && pos != vis.lastIndex
            Box(
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .then(
                            if (clickable) {
                                Modifier.clickable(role = Role.Button) { onPopTo(si) }
                            } else Modifier
                        )
                        .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    lbl,
                    color = if (pos == vis.lastIndex) palette.ink else palette.action,
                    fontSize = 13.sp,
                    fontWeight =
                        if (pos == vis.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
