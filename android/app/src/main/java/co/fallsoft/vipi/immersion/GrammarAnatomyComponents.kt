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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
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

private fun effectiveGrammarBackdrop(palette: VipiPalette): Color =
    if (palette.ink == palette.outgoingInk && palette.outgoing != palette.surface) {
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
    val labelColor =
        role.accessibleTextColor(
            isDark = isDark,
            backdrop = backdrop,
            active = true,
            fallbackInk = fallbackInk,
        )
    Row(
        modifier =
            modifier
                .clip(RoundedCornerShape(999.dp))
                .background(role.tintSurface(isDark, active = true))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(accent))
        Text(
            text = label,
            color = labelColor,
            fontSize = 10.5.sp,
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
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        roles.forEach { role ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier.size(7.dp).clip(CircleShape).background(role.accent(isDark))
                )
                Text(
                    text = role.label,
                    color = palette.secondary,
                    fontSize = 10.5.sp,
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
    val accent = role.accent(isDark)
    val pillTint = palette.subdued.copy(alpha = if (isDark) 0.55f else 0.72f)
    val pillBg = pillTint.compositeOver(effectiveGrammarBackdrop(palette))
    val lemmaColor =
        if (grammarContrastRatio(accent, pillBg) >= GRAMMAR_WCAG_AA_TEXT_RATIO) accent
        else palette.ink
    val left = if (isRtl) isolateGrammarRtl(lemma) else lemma
    val right = if (isRtl) isolateGrammarRtl(surface) else surface
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier =
                modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(pillTint)
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("grammar-lemma-transform"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = left,
                color = lemmaColor,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(text = "→", color = palette.secondary, fontSize = 11.sp)
            Text(
                text = right,
                color = palette.ink,
                fontSize = 11.5.sp,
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
    FlowRow(
        modifier = modifier.testTag("grammar-feature-chips"),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        chips.forEach { chip ->
            val accent = chip.role.accent(isDark)
            Surface(
                color = chip.role.tintSurface(isDark, active = false),
                shape = RoundedCornerShape(7.dp),
                border = BorderStroke(0.75.dp, chip.role.borderColor(isDark, active = false)),
            ) {
                Text(
                    text = chip.label,
                    color = if (isDark) accent else palette.ink,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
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
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier =
                modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("grammar-morpheme-blocks"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            morphemes.forEachIndexed { idx, piece ->
                if (idx > 0) {
                    Text(
                        text = "+",
                        color = palette.secondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val pieceRole = posRoleFor(piece.role)
                val accent = pieceRole.accent(isDark)
                Surface(
                    color = pieceRole.tintSurface(isDark, active = false),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, pieceRole.borderColor(isDark, active = false)),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = if (isRtl) isolateGrammarRtl(piece.form) else piece.form,
                            color = palette.ink,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (piece.gloss.isNotEmpty()) {
                            Text(
                                text = piece.gloss,
                                color = accent,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                            )
                        }
                        if (piece.role.isNotEmpty()) {
                            Text(
                                text = piece.role,
                                color = palette.secondary,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                            )
                        }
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

@Composable
internal fun GrammarAnatomyTokenPill(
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
    val accent = spec.role.accent(isDark)
    val topFontSize =
        when {
            heroScale && lang in setOf("ar", "ja", "zh") -> 21.sp
            heroScale || lang in setOf("ar", "ja", "zh") -> 18.sp
            else -> 15.5.sp
        }
    val glossColor =
        when {
            spec.isDialectOverride -> palette.failed
            active ->
                spec.role.accessibleTextColor(
                    isDark = isDark,
                    backdrop = effectiveGrammarBackdrop(palette),
                    active = true,
                    fallbackInk = palette.ink,
                )
            else -> palette.secondary
        }
    Surface(
        color = spec.role.tintSurface(isDark, active),
        shape = RoundedCornerShape(10.dp),
        border =
            BorderStroke(if (active) 1.5.dp else 0.75.dp, spec.role.borderColor(isDark, active)),
        modifier =
            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                .clip(RoundedCornerShape(10.dp))
                .then(
                    if (spec.isWord) {
                        Modifier.clickable(role = Role.Button, onClick = onClick)
                            .semantics { contentDescription = spec.desc }
                            .testTag(tag)
                    } else Modifier
                ),
    ) {
        val stripeColor = if (active) accent else accent.copy(alpha = 0.72f)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier =
                Modifier.drawBehind {
                        if (spec.isWord) {
                            val strokePx = 2.dp.toPx()
                            drawRect(
                                color = stripeColor,
                                topLeft = Offset(0f, size.height - strokePx),
                                size = Size(size.width, strokePx),
                            )
                        }
                    }
                    .padding(
                        horizontal = if (heroScale) 10.dp else 8.dp,
                        vertical = 5.dp,
                    ),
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
                color = palette.ink,
                fontSize = topFontSize,
                lineHeight = if (lang == "ar") 26.sp else 21.sp,
                fontWeight = if (active || heroScale) FontWeight.SemiBold else FontWeight.Medium,
            )
            if (spec.gloss.isNotEmpty()) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Text(
                        text = spec.gloss,
                        color = glossColor,
                        fontSize = if (heroScale) 11.sp else 10.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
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
    val accent = role.accent(isDark)
    val chips = formatFeatureChips(entry)
    val speakDesc = stringResource(R.string.grammar_speak)
    val expandDesc = stringResource(R.string.grammar_expand_2x)
    Surface(
        color = role.tintSurface(isDark, active = false),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, role.borderColor(isDark, active = false)),
        modifier = Modifier.fillMaxWidth().testTag("grammar-spotlight-$messageId"),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GrammarPosBadge(
                    role = role,
                    isDark = isDark,
                    backdrop = effectiveGrammarBackdrop(palette),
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
                Spacer(Modifier.weight(1f))
                GrammarIconAction(
                    icon = Icons.AutoMirrored.Outlined.VolumeUp,
                    description = "$speakDesc: ${tok.raw}",
                    tint = accent,
                    onClick = onSpeakWord,
                    tag = "grammar-spotlight-speak-$messageId",
                )
            }
            if (chips.isNotEmpty()) {
                GrammarFeatureChipRow(chips = chips.take(5), isDark = isDark, palette = palette)
            }
            val sense =
                entry.senses.firstOrNull()?.takeIf { it.isNotBlank() && it != entry.shortGloss }
            if (sense != null) {
                Text(
                    text = sense,
                    color = palette.ink,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                modifier =
                    Modifier.align(Alignment.End)
                        .heightIn(min = 32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button, onClick = onExpandFull)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = expandDesc,
                    color = accent,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Icon(
                    imageVector = Icons.Outlined.OpenInFull,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(13.dp),
                )
            }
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
    val speakDesc = stringResource(R.string.grammar_speak)
    Surface(
        color = GrammarPosRole.PHRASE.tintSurface(isDark, active = false),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.75.dp, GrammarPosRole.PHRASE.borderColor(isDark, active = false)),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.width(3.dp).heightIn(min = 48.dp).background(accent))
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    color = if (isDark) accent else palette.ink,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotEmpty()) {
                    Text(
                        text = subtitle,
                        color = palette.secondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (explanation.isNotEmpty()) {
                    Text(
                        text = explanation,
                        color = palette.secondary,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                    )
                }
            }
            GrammarIconAction(
                icon = Icons.AutoMirrored.Outlined.VolumeUp,
                description = "$speakDesc: $title",
                tint = accent,
                onClick = onSpeak,
                tag = speakTag,
            )
        }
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
    Surface(
        color = palette.subdued.copy(alpha = if (isDarkGrammarPalette(palette)) 0.35f else 0.55f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(0.75.dp, palette.separator.copy(alpha = 0.7f)),
        modifier =
            modifier
                .fillMaxWidth()
                .animateContentSize(spring(stiffness = Spring.StiffnessMediumLow)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClick = onToggle)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag(tag),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    color = palette.ink,
                    fontSize = 13.sp,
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
                    modifier =
                        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * Redesigned `1×` inline grammar lens: color-coded interlinear anatomy pills, dynamic POS legend,
 * and an on-tap scannable Word Spotlight Strip with zero walls of prose.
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
) {
    val isDark = isDarkGrammarPalette(palette)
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
            else -> "${lang.uppercase(Locale.ROOT)} · ${data.registerStatus}"
        }
    val speakDesc = stringResource(R.string.grammar_speak)
    val expandDesc = stringResource(R.string.grammar_expand_2x)
    val selectedTok =
        data.tokens.getOrNull(selectedTokIdx)?.takeIf { it.kind == "word" && it.primary != null }

    Column(
        modifier = Modifier.fillMaxWidth().testTag("grammar-inline-zoom-$messageId"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = hdr,
                color = if (data.registerFlags.isNotEmpty()) palette.failed else palette.secondary,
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
        CompositionLocalProvider(LocalLayoutDirection provides dir) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (idx in 0..lastIdx) {
                    val tok = data.tokens[idx]
                    if (tok.kind == "punct") continue
                    GrammarAnatomyTokenPill(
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
        if (selectedTok != null) {
            GrammarWordSpotlightStrip(
                tok = selectedTok,
                isRtl = data.isRtl,
                isDark = isDark,
                palette = palette,
                onSpeakWord = {
                    val spoken =
                        selectedTok.primary?.reading?.ifEmpty { selectedTok.raw } ?: selectedTok.raw
                    onSpeakPhrase(spoken)
                },
                onExpandFull = onExpandFull,
                messageId = messageId,
            )
        }
        if (presentRoles.isNotEmpty()) {
            GrammarPosLegendRow(roles = presentRoles, isDark = isDark, palette = palette)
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
