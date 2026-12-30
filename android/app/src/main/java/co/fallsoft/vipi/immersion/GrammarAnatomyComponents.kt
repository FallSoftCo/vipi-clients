package co.fallsoft.vipi.immersion

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.OpenInFull
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

internal val LocalGrammarBackdrop = compositionLocalOf<Color?> { null }
internal val LocalGrammarDividerColor = compositionLocalOf<Color?> { null }

@Composable
internal fun effectiveGrammarBackdrop(palette: VipiPalette): Color =
    LocalGrammarBackdrop.current
        ?: if (palette.ink == palette.outgoingInk && palette.outgoing != palette.surface) {
            palette.outgoing
        } else {
            palette.surface
        }

@Composable
internal fun GrammarPosBadge(
    role: GrammarPosRole,
    isDark: Boolean,
    label: String = role.label,
    modifier: Modifier = Modifier,
    backdrop: Color = if (isDark) Color(0xFF14161A) else Color(0xFFFFFFFF),
    fallbackInk: Color = if (isDark) Color(0xFFF9ECE4) else Color(0xFF352233),
) {
    val accent = role.accent(isDark)
    val labelColor = role.editorialInkColor(isDark, backdrop, fallbackInk)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(accent))
        Text(
            text = label,
            color = labelColor,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrammarPosLegendRow(
    roles: List<GrammarPosRole>,
    isDark: Boolean,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
) {
    if (roles.isEmpty()) return
    FlowRow(
        modifier = modifier.testTag("grammar-pos-legend"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        roles.forEach { role ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier.size(6.dp).clip(CircleShape).background(role.accent(isDark))
                )
                Text(
                    text = role.label,
                    color = palette.secondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
internal fun GrammarLemmaTransformPill(
    lemma: String,
    surface: String,
    role: GrammarPosRole,
    isDark: Boolean,
    isRtl: Boolean,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
) {
    val lemmaColor = role.editorialInkColor(isDark, effectiveGrammarBackdrop(palette), palette.ink)
    val left = if (isRtl) isolateGrammarRtl(lemma) else lemma
    val right = if (isRtl) isolateGrammarRtl(surface) else surface
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier.testTag("grammar-lemma-transform"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = left,
                color = lemmaColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(text = "→", color = palette.secondary, fontSize = 11.5.sp)
            Text(
                text = right,
                color = palette.ink,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrammarFeatureChipRow(
    chips: List<GrammarFeatureChip>,
    isDark: Boolean,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
) {
    if (chips.isEmpty()) return
    val backdrop = effectiveGrammarBackdrop(palette)
    FlowRow(
        modifier = modifier.testTag("grammar-feature-chips"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        chips.forEachIndexed { idx, chip ->
            if (idx > 0) {
                Text(text = "·", color = palette.secondary.copy(alpha = 0.7f), fontSize = 12.sp)
            }
            Text(
                text = chip.label,
                color =
                    if (chip.role == GrammarPosRole.PHRASE) {
                        chip.role.editorialInkColor(isDark, backdrop, palette.secondary)
                    } else palette.secondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun GrammarMorphemeBlocksRow(
    morphemes: List<MorphemePiece>,
    isRtl: Boolean,
    isDark: Boolean,
    palette: VipiPalette,
    modifier: Modifier = Modifier,
) {
    if (morphemes.size <= 1) return
    val backdrop = effectiveGrammarBackdrop(palette)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier =
                modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("grammar-morpheme-blocks"),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            morphemes.forEachIndexed { idx, piece ->
                if (idx > 0) {
                    Text(
                        text = "+",
                        color = palette.secondary.copy(alpha = 0.75f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Normal,
                        modifier = Modifier.padding(bottom = 14.dp),
                    )
                }
                val pieceRole = posRoleFor(piece.role)
                val accent = pieceRole.accent(isDark)
                val inkColor = pieceRole.editorialInkColor(isDark, backdrop, palette.ink)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier =
                        Modifier.drawBehind {
                                val stroke = 1.5.dp.toPx()
                                drawRect(
                                    color = accent.copy(alpha = 0.55f),
                                    topLeft = Offset(0f, size.height - stroke),
                                    size = Size(size.width, stroke),
                                )
                            }
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (isRtl) isolateGrammarRtl(piece.form) else piece.form,
                        color = inkColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (piece.gloss.isNotEmpty()) {
                        Text(
                            text = piece.gloss,
                            color = palette.secondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                    if (piece.role.isNotEmpty()) {
                        Text(
                            text = piece.role,
                            color = palette.secondary.copy(alpha = 0.78f),
                            fontSize = 9.5.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private data class TokenDisplaySpec(
    val role: GrammarPosRole,
    val topWord: String,
    val readingSub: String,
    val gloss: String,
    val isWord: Boolean,
    val isDialectOverride: Boolean,
    val desc: String,
)

private fun resolveTokenDisplaySpec(
    lang: String,
    tok: UniversalToken,
    dial: UniversalRegisterFlag?,
): TokenDisplaySpec {
    val p = tok.primary
    val dialectEquiv =
        if (dial != null && (p == null || p.dialectTag.isEmpty())) {
            dial.stdEquiv.substringBefore('/').trim()
        } else null
    val isDialectOverride = dialectEquiv != null
    val role =
        if (isDialectOverride) GrammarPosRole.PHRASE else posRoleFor(p?.pos, p?.subpos.orEmpty())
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
    val isWord = tok.kind == "word"
    val gloss =
        when {
            !isWord -> ""
            dialectEquiv != null -> "≈ $dialectEquiv"
            p != null -> p.shortGloss
            else -> "?"
        }
    val desc = if (gloss.isNotEmpty()) "$topWord: $gloss (${role.label})" else topWord
    return TokenDisplaySpec(role, topWord, readingSub, gloss, isWord, isDialectOverride, desc)
}

/**
 * Box-free editorial interlinear word styled with crisp part-of-speech ink color, a subtle
 * underline directly beneath the word, and a lightweight gloss directly underneath on an open
 * background. Zero card borders or individual word boxes.
 */
@Composable
internal fun GrammarEditorialToken(
    lang: String,
    tok: UniversalToken,
    active: Boolean,
    dial: UniversalRegisterFlag?,
    isDark: Boolean,
    palette: VipiPalette,
    onClick: () -> Unit,
    tag: String,
    heroScale: Boolean = false,
) {
    val spec = resolveTokenDisplaySpec(lang, tok, dial)
    val backdrop = effectiveGrammarBackdrop(palette)
    val accent = spec.role.accent(isDark)
    val wordColor = spec.role.editorialInkColor(isDark, backdrop, palette.ink)
    val topFontSize =
        when {
            heroScale && lang in setOf("ar", "ja", "zh") -> 23.sp
            heroScale -> 19.sp
            lang in setOf("ar", "ja", "zh") -> 19.sp
            else -> 16.5.sp
        }
    val glossColor =
        when {
            spec.isDialectOverride -> palette.failed
            active -> wordColor
            else -> palette.secondary
        }
    val underlineAlpha = if (active) 0.95f else 0.45f
    val underlineHeight = if (active) 2.25.dp else 1.25.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier =
            Modifier.heightIn(min = 48.dp)
                .clip(RoundedCornerShape(6.dp))
                .then(
                    if (active)
                        Modifier.background(accent.copy(alpha = if (isDark) 0.16f else 0.08f))
                    else Modifier
                )
                .then(
                    if (spec.isWord) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                            .semantics { contentDescription = spec.desc }
                            .testTag(tag)
                    } else Modifier
                )
                .padding(horizontal = if (heroScale) 6.dp else 4.dp, vertical = 4.dp),
    ) {
        if (spec.readingSub.isNotEmpty()) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = spec.readingSub,
                    color = palette.secondary,
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = spec.topWord,
            color = wordColor,
            fontSize = topFontSize,
            lineHeight = if (lang == "ar") 28.sp else 23.sp,
            fontWeight = if (active || heroScale) FontWeight.SemiBold else FontWeight.Medium,
            modifier =
                Modifier.then(
                        if (spec.isWord) {
                            Modifier.drawBehind {
                                val strokePx = underlineHeight.toPx()
                                drawRect(
                                    color = accent.copy(alpha = underlineAlpha),
                                    topLeft = Offset(0f, size.height - strokePx * 0.5f),
                                    size = Size(size.width, strokePx),
                                )
                            }
                        } else Modifier
                    )
                    .padding(bottom = 2.dp),
        )
        if (spec.gloss.isNotEmpty()) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(
                    text = spec.gloss,
                    color = glossColor,
                    fontSize = if (heroScale) 11.sp else 10.5.sp,
                    lineHeight = 14.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
internal fun GrammarWordSpotlightStrip(
    tok: UniversalToken,
    isRtl: Boolean,
    isDark: Boolean,
    palette: VipiPalette,
    onSpeakWord: () -> Unit,
    onExpandFull: () -> Unit,
    messageId: String,
) {
    val entry = tok.primary ?: return
    val role = posRoleFor(entry.pos, entry.subpos)
    val backdrop = effectiveGrammarBackdrop(palette)
    val dividerColor = LocalGrammarDividerColor.current ?: palette.separator.copy(alpha = 0.65f)
    val accent = role.accent(isDark)
    val inkAccent = role.editorialInkColor(isDark, backdrop, palette.ink)
    val chips = formatFeatureChips(entry)
    val speakDesc = stringResource(R.string.grammar_speak)
    val expandDesc = stringResource(R.string.grammar_expand_2x)
    Column(
        modifier = Modifier.fillMaxWidth().testTag("grammar-spotlight-$messageId"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(color = dividerColor, thickness = 0.5.dp)
        Row(
            modifier =
                Modifier.fillMaxWidth().drawBehind {
                    drawRect(
                        color = accent.copy(alpha = 0.85f),
                        topLeft = Offset.Zero,
                        size = Size(2.5.dp.toPx(), size.height),
                    )
                },
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(start = 10.dp, end = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GrammarPosBadge(
                        role = role,
                        isDark = isDark,
                        label = displayPosLabel(entry.pos, entry.subpos, role),
                        backdrop = backdrop,
                        fallbackInk = palette.ink,
                    )
                    if (shouldShowLemmaTransform(entry)) {
                        GrammarLemmaTransformPill(
                            lemma = entry.lemma,
                            surface = entry.surface,
                            role = role,
                            isDark = isDark,
                            isRtl = isRtl,
                            palette = palette,
                        )
                    }
                }
                if (chips.isNotEmpty()) {
                    GrammarFeatureChipRow(
                        chips = chips.take(5),
                        isDark = isDark,
                        palette = palette,
                    )
                }
                val sense =
                    entry.senses.firstOrNull()?.takeIf { it.isNotBlank() && it != entry.shortGloss }
                if (sense != null) {
                    Text(
                        text = sense,
                        color = palette.ink,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier =
                        Modifier.heightIn(min = 36.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(role = Role.Button, onClick = onExpandFull)
                            .padding(end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = expandDesc,
                        color = inkAccent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Icon(
                        imageVector = Icons.Outlined.OpenInFull,
                        contentDescription = null,
                        tint = inkAccent,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            GrammarIconAction(
                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                description = "$speakDesc: ${tok.raw}",
                tint = inkAccent,
                onClick = onSpeakWord,
                tag = "grammar-spotlight-speak-$messageId",
            )
        }
    }
}

@Composable
internal fun GrammarPhraseAccentCard(
    title: String,
    subtitle: String,
    isDark: Boolean,
    palette: VipiPalette,
    onSpeak: () -> Unit,
    tag: String,
    speakTag: String,
    explanation: String = "",
) {
    val accent = GrammarPosRole.PHRASE.accent(isDark)
    val inkAccent =
        GrammarPosRole.PHRASE.editorialInkColor(
            isDark,
            effectiveGrammarBackdrop(palette),
            palette.ink,
        )
    val speakDesc = stringResource(R.string.grammar_speak)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .drawBehind {
                    drawRect(
                        color = accent.copy(alpha = 0.85f),
                        topLeft = Offset.Zero,
                        size = Size(2.5.dp.toPx(), size.height),
                    )
                }
                .padding(start = 10.dp)
                .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = inkAccent,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    color = palette.secondary,
                    fontSize = 12.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (explanation.isNotEmpty()) {
                Text(
                    text = explanation,
                    color = palette.secondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        GrammarIconAction(
            icon = Icons.AutoMirrored.Outlined.VolumeUp,
            description = "$speakDesc: $title",
            tint = inkAccent,
            onClick = onSpeak,
            tag = speakTag,
        )
    }
}

@Composable
internal fun GrammarDisclosureCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    palette: VipiPalette,
    tag: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
    ) {
        HorizontalDivider(color = palette.separator.copy(alpha = 0.7f), thickness = 0.5.dp)
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(vertical = 8.dp)
                    .testTag(tag),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = palette.ink,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector =
                    if (expanded) Icons.Outlined.KeyboardArrowUp
                    else Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
        HorizontalDivider(color = palette.separator.copy(alpha = 0.7f), thickness = 0.5.dp)
    }
}

/**
 * Open, box-free inline grammar view: flowing sentence words styled in part-of-speech ink with
 * subtle bottom underlines, lightweight interlinear glosses directly underneath, and an inline
 * hairline-separated word spotlight on tap.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GrammarInlineGlossCard(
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
    compactHeader: Boolean = false,
) {
    val isDark = effectiveGrammarBackdrop(palette).luminance() < 0.4f
    val dir = if (data.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val wordIndices = data.tokens.mapIndexedNotNull { i, t -> if (t.kind == "word") i else null }
    val truncated = wordIndices.size > GRAMMAR_MAX_INLINE_WORDS
    val lastIdx =
        if (truncated) wordIndices[GRAMMAR_MAX_INLINE_WORDS - 1] else data.tokens.lastIndex
    val presentRoles = presentPosRoles(data)
    val hdr =
        when {
            data.registerFlags.isNotEmpty() ->
                "${data.registerFlags.first().variety}: ${data.registerFlags.joinToString(", ") { it.localForm.substringBefore('/') }}"
            data.phrases.isNotEmpty() -> "“${data.phrases.first().meaning}”"
            else -> data.registerStatus
        }
    val speakDesc = stringResource(R.string.grammar_speak)
    val expandDesc = stringResource(R.string.grammar_expand_2x)
    val selectedTok =
        data.tokens.getOrNull(selectedTokIdx)?.takeIf { it.kind == "word" && it.primary != null }
    val explanation = remember(data) { GrammarSentenceExplainer.explain(data) }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("grammar-inline-zoom-$messageId"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!compactHeader) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = hdr,
                    color =
                        if (data.registerFlags.isNotEmpty()) palette.failed else palette.secondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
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
                data.phrases.take(2).forEachIndexed { pIdx, phrase ->
                    GrammarPhraseAccentCard(
                        title = phrase.displayForm,
                        subtitle = phrase.meaning,
                        isDark = isDark,
                        palette = palette,
                        onSpeak = { onSpeakPhrase(phrase.displayForm) },
                        tag = "grammar-inline-phrase-$messageId-$pIdx",
                        speakTag = "grammar-phrase-speak-$messageId-$pIdx",
                    )
                }
            }
        }
        CompositionLocalProvider(LocalLayoutDirection provides dir) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (idx in 0..lastIdx) {
                    val tok = data.tokens[idx]
                    if (tok.kind == "punct") continue
                    GrammarEditorialToken(
                        lang = lang,
                        tok = tok,
                        active = idx == selectedTokIdx,
                        dial =
                            data.registerFlags.firstOrNull {
                                it.surface == tok.raw && it.localForm != "ما ... ش"
                            },
                        isDark = isDark,
                        palette = palette,
                        onClick = { onSelectTok(idx) },
                        tag = "grammar-inline-tok-$messageId-$idx",
                    )
                }
            }
        }
        if (truncated && compactHeader) {
            Text(
                text = "…",
                color = palette.secondary,
                fontSize = 13.sp,
            )
        }
        if (compactHeader && explanation.summary.isNotBlank()) {
            val dividerColor =
                LocalGrammarDividerColor.current ?: palette.separator.copy(alpha = 0.5f)
            HorizontalDivider(
                color = dividerColor,
                thickness = 0.5.dp,
                modifier = Modifier.padding(top = 2.dp),
            )
            Text(
                text = explanation.summary,
                color = resolveInlineSecondaryInk(effectiveGrammarBackdrop(palette), palette),
                fontSize = 12.5.sp,
                lineHeight = 17.5.sp,
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(top = 2.dp)
                        .testTag("grammar-inline-summary-$messageId"),
            )
        }
        if (selectedTok != null) {
            if (compactHeader) {
                GrammarCompactWordNote(
                    tok = selectedTok,
                    palette = palette,
                    messageId = messageId,
                )
            } else {
                GrammarWordSpotlightStrip(
                    tok = selectedTok,
                    isRtl = data.isRtl,
                    isDark = isDark,
                    palette = palette,
                    onSpeakWord = {
                        val spoken =
                            selectedTok.primary?.reading?.ifEmpty { selectedTok.raw }
                                ?: selectedTok.raw
                        onSpeakPhrase(spoken)
                    },
                    onExpandFull = onExpandFull,
                    messageId = messageId,
                )
            }
        }
        if (!compactHeader && presentRoles.isNotEmpty()) {
            GrammarPosLegendRow(roles = presentRoles, isDark = isDark, palette = palette)
        }
        if (truncated && !compactHeader) {
            Box(
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onExpandFull)
                        .padding(horizontal = 2.dp)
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
        } else if (messageText.isNotBlank() && !compactHeader) {
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun GrammarCompactWordNote(
    tok: UniversalToken,
    palette: VipiPalette,
    messageId: String,
) {
    val entry = tok.primary ?: return
    val posLabel = displayPosLabel(entry.pos, entry.subpos, posRoleFor(entry.pos, entry.subpos))
    val gloss =
        entry.senses.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: entry.shortGloss.takeIf { it.isNotBlank() }
            ?: ""
    val line = if (gloss.isNotEmpty()) "$posLabel · $gloss" else posLabel
    Text(
        text = line,
        color = palette.secondary,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier.fillMaxWidth().padding(top = 2.dp).testTag("grammar-word-note-$messageId"),
    )
}
