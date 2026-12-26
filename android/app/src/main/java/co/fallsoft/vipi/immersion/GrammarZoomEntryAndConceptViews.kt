package co.fallsoft.vipi.immersion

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.HorizontalDivider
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
