package co.fallsoft.vipi.immersion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

internal data class GrammarEntryCallbacks(
    val onCycleAlt: () -> Unit,
    val onToggleExtras: () -> Unit,
    val onOpenConcept: (String) -> Unit,
    val onInspectSibling: (String) -> Unit,
    val onSpeak: (String) -> Unit,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrammarEntryBody(
    engine: GrammarPackEngine,
    entry: UniversalEntry,
    tok: UniversalToken,
    altCount: Int,
    altIndex: Int,
    showExtras: Boolean,
    palette: VipiPalette,
    callbacks: GrammarEntryCallbacks,
) {
    val isDark = isDarkGrammarPalette(palette)
    val role = posRoleFor(entry.pos, entry.subpos)
    val accent = role.accent(isDark)
    val speakDesc = stringResource(R.string.grammar_speak)
    val chips = formatFeatureChips(entry)
    val mainCards = entry.cards.filter { it.category != "ud_pos" }
    val udCard = entry.cards.firstOrNull { it.category == "ud_pos" }
    val hasDisclosure =
        mainCards.isNotEmpty() ||
            entry.wiktUsageNotes.isNotEmpty() ||
            entry.wiktVerbInfo.isNotEmpty() ||
            entry.sunMoonNote.isNotEmpty() ||
            entry.paradigm.size >= 2 ||
            entry.wiktExample.isNotEmpty() ||
            entry.wiktEtymology.isNotEmpty() ||
            udCard != null ||
            entry.extraNote.isNotEmpty()

    Surface(
        color = palette.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, role.borderColor(isDark, active = false)),
        modifier = Modifier.fillMaxWidth().testTag("grammar-anatomy-studio-card"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.fillMaxWidth().height(3.dp).background(accent))
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text =
                                if (engine.isRtl && entry.dialectTag.isEmpty()) entry.reading
                                else entry.surface,
                            color = palette.ink,
                            fontSize = 26.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (!engine.isRtl && entry.reading.isNotEmpty()) {
                            Text(
                                text = entry.reading,
                                color = palette.secondary,
                                fontSize = 13.5.sp,
                            )
                        }
                    }
                    if (altCount > 1) {
                        val altDesc =
                            stringResource(R.string.grammar_alt_reading, altIndex + 1, altCount)
                        Box(
                            modifier =
                                Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button, onClick = callbacks.onCycleAlt)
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
                        accent,
                        onClick = { callbacks.onSpeak(entry.reading.ifEmpty { entry.surface }) },
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    GrammarPosBadge(role = role, isDark = isDark)
                    if (shouldShowLemmaTransform(entry)) {
                        GrammarLemmaTransformPill(
                            lemma = entry.lemma,
                            surface = entry.surface,
                            role = role,
                            isDark = isDark,
                            isRtl = engine.isRtl,
                            palette = palette,
                        )
                    }
                }
                if (entry.morphemes.size > 1) {
                    GrammarMorphemeBlocksRow(
                        morphemes = entry.morphemes,
                        isRtl = engine.isRtl,
                        isDark = isDark,
                        palette = palette,
                    )
                }
                if (entry.senses.isNotEmpty()) {
                    val txt =
                        if (entry.senses.size == 1) entry.senses[0]
                        else entry.senses.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("   ")
                    Text(
                        text = txt,
                        color = palette.ink,
                        fontSize = 15.5.sp,
                        lineHeight = 22.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (chips.isNotEmpty()) {
                    GrammarFeatureChipRow(chips = chips, isDark = isDark, palette = palette)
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
                    if (uniq.isNotEmpty()) {
                        CompositionLocalProvider(
                            LocalLayoutDirection provides LayoutDirection.Ltr
                        ) {
                            Text(
                                text = "pl. ${isolateGrammarRtl(uniq.joinToString("، "))}",
                                color = palette.secondary,
                                fontSize = 12.5.sp,
                            )
                        }
                    }
                }
                tok.chatNotes.forEach { Text(it, color = palette.secondary, fontSize = 12.sp) }
                if (entry.chars.isNotEmpty()) {
                    GrammarCharBreakdownRow(entry.chars, isDark, palette)
                }
                if (entry.rootSiblings.isNotEmpty() && entry.root.isNotEmpty()) {
                    GrammarRootFamilyRow(
                        entry.root,
                        entry.rootSiblings,
                        isDark,
                        palette,
                        callbacks.onOpenConcept,
                        callbacks.onInspectSibling,
                    )
                }
                if (entry.conceptIds.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        entry.conceptIds.take(6).forEach { cid ->
                            val c = engine.concepts[cid] ?: return@forEach
                            Box(
                                modifier =
                                    Modifier.heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(palette.subdued.copy(alpha = 0.68f))
                                        .clickable(role = Role.Button) {
                                            callbacks.onOpenConcept(cid)
                                        }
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
            }
        }
    }

    if (hasDisclosure) {
        GrammarEntryDisclosureSection(
            entry = entry,
            mainCards = mainCards,
            udCard = udCard,
            expanded = showExtras,
            palette = palette,
            onToggle = callbacks.onToggleExtras,
            onOpenConcept = callbacks.onOpenConcept,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarEntryDisclosureSection(
    entry: UniversalEntry,
    mainCards: List<UniversalCard>,
    udCard: UniversalCard?,
    expanded: Boolean,
    palette: VipiPalette,
    onToggle: () -> Unit,
    onOpenConcept: (String) -> Unit,
) {
    GrammarDisclosureCard(
        title = "Grammar note & examples",
        expanded = expanded,
        onToggle = onToggle,
        palette = palette,
        tag = "grammar-toggle-extras",
    ) {
        mainCards.forEach { card ->
            val lead = card.localForm.ifEmpty { card.title.substringBefore(" ") }
            ConceptLinkedText(
                raw = card.explanation,
                palette = palette,
                leadBold = lead,
                onConceptClick = onOpenConcept,
            )
        }
        if (entry.wiktUsageNotes.isNotEmpty()) {
            Text(entry.wiktUsageNotes, color = palette.secondary, fontSize = 12.5.sp)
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
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    entry.paradigm.forEach { (k, v) ->
                        Text(
                            "$k ${isolateGrammarRtl(v)}",
                            color = palette.secondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarCharBreakdownRow(
    chars: List<CharBreakdown>,
    isDark: Boolean,
    palette: VipiPalette,
) {
    val accent = GrammarPosRole.NOUN.accent(isDark)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        chars.forEach { ch ->
            val strokesLabel =
                if (ch.strokes > 0) stringResource(R.string.grammar_strokes_format, ch.strokes)
                else ""
            Surface(
                color = GrammarPosRole.NOUN.tintSurface(isDark, active = false),
                shape = RoundedCornerShape(12.dp),
                border =
                    BorderStroke(0.75.dp, GrammarPosRole.NOUN.borderColor(isDark, active = false)),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = ch.ch,
                        color = accent,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val reading = ch.readingAlt.ifEmpty { ch.reading }
                    if (reading.isNotEmpty()) {
                        Text(
                            text = reading,
                            color = palette.secondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = ch.meaning,
                        color = palette.ink,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val meta =
                        listOfNotNull(
                                strokesLabel.takeIf { it.isNotEmpty() },
                                ch.grade.takeIf { it.isNotEmpty() },
                            )
                            .joinToString(" · ")
                    if (meta.isNotEmpty()) {
                        Text(text = meta, color = palette.secondary, fontSize = 10.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrammarRootFamilyRow(
    root: String,
    siblings: List<RootSibling>,
    isDark: Boolean,
    palette: VipiPalette,
    onOpenConcept: (String) -> Unit,
    onInspectSibling: (String) -> Unit,
) {
    val accent = GrammarPosRole.NOUN.accent(isDark)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            color = GrammarPosRole.NOUN.tintSurface(isDark, active = true),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, GrammarPosRole.NOUN.borderColor(isDark, active = true)),
            modifier =
                Modifier.heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onOpenConcept("ar:root") }
                    .testTag("grammar-open-concept-root"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "ROOT",
                    color = accent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = root.replace('.', '-'),
                    color = accent,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        siblings.forEach { s ->
            Surface(
                color = palette.subdued.copy(alpha = if (isDark) 0.45f else 0.65f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(0.75.dp, palette.separator.copy(alpha = 0.7f)),
                modifier =
                    Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(
                        role = Role.Button
                    ) {
                        onInspectSibling(s.lemma)
                    },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = s.lemma,
                        color = palette.ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    if (s.gloss.isNotEmpty()) {
                        Text(
                            text = s.gloss,
                            color = palette.secondary,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrammarConceptBody(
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
internal fun GrammarBreadcrumbBar(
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
