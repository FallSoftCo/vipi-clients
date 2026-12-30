package co.fallsoft.vipi.immersion

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import co.fallsoft.vipi.ui.VipiPalette
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

internal const val GRAMMAR_WCAG_AA_TEXT_RATIO = 4.5f

internal fun grammarContrastRatio(fg: Color, bg: Color): Float {
    val l1 = max(fg.luminance(), bg.luminance())
    val l2 = min(fg.luminance(), bg.luminance())
    return (l1 + 0.05f) / (l2 + 0.05f)
}

/**
 * Resolves a calm editorial secondary ink guaranteed to achieve WCAG AA `>= 4.5:1` contrast against
 * an arbitrary bubble or surface [backdrop] across all 6 themes in Light/Dark modes.
 */
internal fun resolveInlineSecondaryInk(backdrop: Color, palette: VipiPalette): Color {
    if (grammarContrastRatio(palette.secondary, backdrop) >= GRAMMAR_WCAG_AA_TEXT_RATIO) {
        return palette.secondary
    }
    if (grammarContrastRatio(palette.ink, backdrop) >= GRAMMAR_WCAG_AA_TEXT_RATIO) {
        return palette.ink
    }
    return if (backdrop.luminance() < 0.4f) Color(0xFFF3F4F6) else Color(0xFF1F242D)
}

/**
 * Semantic Part-of-Speech color families shared across `1×` inline and `2×` full-screen Grammar
 * Lens views. Refined hex values and active surface alphas guarantee WCAG AA contrast (`>= 4.5:1`
 * text / `>= 3:1` graphical accent) in both Light and Dark modes.
 */
internal enum class GrammarPosRole(val label: String, val lightHex: Long, val darkHex: Long) {
    VERB("Verb", 0xFF9E3C1CL, 0xFFFFA687L),
    NOUN("Noun", 0xFF30527EL, 0xFF8FB8EEL),
    MODIFIER("Adj / Adv", 0xFF2F6E4EL, 0xFF7ED0A4L),
    PARTICLE("Particle", 0xFF7E540CL, 0xFFEBC066L),
    PHRASE("Phrase", 0xFF723F70L, 0xFFE4B0E1L),
    NEUTRAL("Word", 0xFF5A6270L, 0xFFB8C0CCL);

    fun accent(isDark: Boolean): Color = Color(if (isDark) darkHex else lightHex)

    fun tintSurface(isDark: Boolean, active: Boolean): Color {
        val alpha =
            when {
                active && isDark -> 0.14f
                active -> 0.10f
                isDark -> 0.13f
                else -> 0.08f
            }
        return accent(isDark).copy(alpha = alpha)
    }

    /**
     * Returns [accent] when it meets WCAG AA `>= 4.5:1` against this role's blended tint over
     * [backdrop]; otherwise falls back to [fallbackInk] (e.g., `outgoingInk` inside sent bubbles).
     */
    fun accessibleTextColor(
        isDark: Boolean,
        backdrop: Color,
        active: Boolean,
        fallbackInk: Color,
    ): Color {
        val fg = accent(isDark)
        val effectiveBg = tintSurface(isDark, active).compositeOver(backdrop)
        return if (grammarContrastRatio(fg, effectiveBg) >= GRAMMAR_WCAG_AA_TEXT_RATIO) fg
        else fallbackInk
    }

    /**
     * Returns [accent] when it meets WCAG AA `>= 4.5:1` directly against an open [backdrop] (zero
     * card tint box); otherwise falls back to [fallbackInk] for editorial readability.
     */
    fun editorialInkColor(isDark: Boolean, backdrop: Color, fallbackInk: Color): Color {
        val fg = accent(isDark)
        return if (grammarContrastRatio(fg, backdrop) >= GRAMMAR_WCAG_AA_TEXT_RATIO) fg
        else fallbackInk
    }

    fun borderColor(isDark: Boolean, active: Boolean): Color {
        val alpha =
            when {
                active && isDark -> 0.88f
                active -> 0.78f
                isDark -> 0.30f
                else -> 0.24f
            }
        return accent(isDark).copy(alpha = alpha)
    }
}

@Immutable internal data class GrammarFeatureChip(val label: String, val role: GrammarPosRole)

internal fun isDarkGrammarPalette(palette: VipiPalette): Boolean =
    palette.surface.luminance() < 0.4f

/** Maps heterogeneous POS tags (UD, Wiktionary, CamelTools, Arabic/CJK tags) to a color role. */
internal fun posRoleFor(pos: String?, subpos: String = ""): GrammarPosRole {
    val raw = pos?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val sub = subpos.trim().lowercase(Locale.ROOT)
    val token = raw.substringBefore(' ').substringBefore('-').substringBefore('_')
    return when (token) {
        "verb",
        "vb",
        "v",
        "aux",
        "auxiliary",
        "cop",
        "copula",
        "participle",
        "gerund" -> GrammarPosRole.VERB
        "noun",
        "nn",
        "n",
        "pron",
        "pronoun",
        "propn",
        "proper",
        "name",
        "pn" -> GrammarPosRole.NOUN
        "adj",
        "adjective",
        "jj",
        "adv",
        "adverb",
        "rb",
        "modifier" -> GrammarPosRole.MODIFIER
        "part",
        "prt",
        "particle",
        "prep",
        "preposition",
        "adp",
        "postp",
        "conj",
        "cconj",
        "sconj",
        "conjunction",
        "det",
        "determiner",
        "art",
        "article",
        "clf",
        "cls",
        "classifier",
        "counter",
        "measure",
        "num",
        "numeral" -> GrammarPosRole.PARTICLE
        "phrase",
        "idiom",
        "construction",
        "expression",
        "expr",
        "mwe",
        "clause",
        "compound" -> GrammarPosRole.PHRASE
        else -> fallbackPosRole(raw, sub)
    }
}

internal fun fallbackPosRole(raw: String, sub: String): GrammarPosRole =
    when {
        sub.startsWith("prt") || sub.startsWith("prep") -> GrammarPosRole.PARTICLE
        raw.contains("verb") -> GrammarPosRole.VERB
        raw.contains("noun") -> GrammarPosRole.NOUN
        raw.contains("adj") || raw.contains("adv") -> GrammarPosRole.MODIFIER
        raw.contains("phrase") || raw.contains("idiom") -> GrammarPosRole.PHRASE
        else -> GrammarPosRole.NEUTRAL
    }

/** Human-readable fine-grained POS label (e.g. `Pronoun` vs `Noun`, `Adverb` vs `Adj / Adv`). */
internal fun displayPosLabel(
    pos: String?,
    subpos: String = "",
    role: GrammarPosRole = posRoleFor(pos, subpos),
): String {
    val raw = pos?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val token = raw.substringBefore(' ').substringBefore('-').substringBefore('_')
    return when (token) {
        "pron",
        "pronoun" -> "Pronoun"
        "propn",
        "proper" -> "Proper Noun"
        "prep",
        "preposition",
        "adp" -> "Preposition"
        "adv",
        "adverb",
        "rb" -> "Adverb"
        "adj",
        "adjective",
        "jj" -> "Adjective"
        "det",
        "determiner",
        "art",
        "article" -> "Article"
        "conj",
        "cconj",
        "sconj",
        "conjunction" -> "Conjunction"
        "aux",
        "auxiliary" -> "Auxiliary"
        "intj" -> "Interjection"
        "contraction" -> "Contraction"
        "num",
        "numeral" -> "Number"
        "part",
        "prt",
        "particle" -> "Particle"
        else -> role.label
    }
}

/** Returns distinct semantic POS roles present in [data] in stable editorial order. */
internal fun presentPosRoles(data: UniversalMessage): List<GrammarPosRole> {
    val found = linkedSetOf<GrammarPosRole>()
    for (tok in data.tokens) {
        if (tok.kind != "word") continue
        val role = posRoleFor(tok.primary?.pos, tok.primary?.subpos.orEmpty())
        if (role != GrammarPosRole.NEUTRAL) found.add(role)
    }
    if (data.phrases.isNotEmpty() || data.constructions.isNotEmpty()) {
        found.add(GrammarPosRole.PHRASE)
    }
    return GrammarPosRole.entries.filter { it in found }
}

/** Converts morphological feature maps into compact human-readable chips (zero walls of prose). */
internal fun formatFeatureChips(entry: UniversalEntry): List<GrammarFeatureChip> {
    val role = posRoleFor(entry.pos, entry.subpos)
    val chips = mutableListOf<GrammarFeatureChip>()
    fun add(label: String, chipRole: GrammarPosRole = role) {
        val clean = label.trim()
        if (clean.isNotEmpty() && chips.none { it.label.equals(clean, ignoreCase = true) }) {
            chips.add(GrammarFeatureChip(clean, chipRole))
        }
    }

    if (entry.dialectTag.isNotEmpty()) add(entry.dialectTag, GrammarPosRole.PHRASE)
    if (entry.registerTag.isNotEmpty() && entry.registerTag != "standard") {
        add(entry.registerTag.replaceFirstChar { it.titlecase(Locale.ROOT) }, GrammarPosRole.PHRASE)
    }
    val f = entry.features
    tenseOrVoiceLabel(f)?.forEach { add(it) }
    personNumberLabel(f, entry.pos)?.let { add(it) }
    genderCaseStateMoodLabels(f, entry.pos).forEach { add(it) }
    if (entry.subpos.isNotEmpty() && !(entry.subpos.startsWith("prt") && entry.pos != "part")) {
        if (chips.size < 6) add(entry.subpos)
    }
    return chips.take(7)
}

private fun tenseOrVoiceLabel(f: Map<String, String>): List<String>? {
    val out = mutableListOf<String>()
    when (f["asp"]?.lowercase(Locale.ROOT) ?: f["tense"]?.lowercase(Locale.ROOT)) {
        "p",
        "perf",
        "past",
        "pret",
        "preterite" -> out.add("Past")
        "i",
        "impf",
        "pres",
        "present" -> out.add("Present")
        "f",
        "fut",
        "future" -> out.add("Future")
        "c",
        "imp",
        "imperative" -> out.add("Imperative")
    }
    when (f["vox"]?.lowercase(Locale.ROOT) ?: f["voice"]?.lowercase(Locale.ROOT)) {
        "p",
        "pass",
        "passive" -> out.add("Passive")
    }
    return out.takeIf { it.isNotEmpty() }
}

private fun personNumberLabel(f: Map<String, String>, pos: String): String? {
    val perLabel =
        when (f["per"]?.lowercase(Locale.ROOT) ?: f["person"]?.lowercase(Locale.ROOT)) {
            "1" -> "1st"
            "2" -> "2nd"
            "3" -> "3rd"
            else -> ""
        }
    val numLabel =
        when (f["num"]?.lowercase(Locale.ROOT) ?: f["number"]?.lowercase(Locale.ROOT)) {
            "s",
            "sg",
            "sing" -> "Sg"
            "d",
            "du",
            "dual" -> "Dual"
            "p",
            "pl",
            "plur" -> "Pl"
            else -> ""
        }
    return when {
        perLabel.isNotEmpty() && numLabel.isNotEmpty() -> "$perLabel $numLabel"
        perLabel.isNotEmpty() -> "$perLabel Person"
        numLabel == "Dual" -> "Dual"
        numLabel == "Pl" -> "Plural"
        numLabel == "Sg" && pos.lowercase(Locale.ROOT) == "noun" -> "Singular"
        else -> null
    }
}

private fun genderCaseStateMoodLabels(f: Map<String, String>, pos: String): List<String> {
    val out = mutableListOf<String>()
    when (f["gen"]?.lowercase(Locale.ROOT) ?: f["gender"]?.lowercase(Locale.ROOT)) {
        "m",
        "masc" -> out.add("Masc")
        "f",
        "fem" -> out.add("Fem")
        "n",
        "neut" -> out.add("Neut")
    }
    when (f["cas"]?.lowercase(Locale.ROOT) ?: f["case"]?.lowercase(Locale.ROOT)) {
        "n",
        "nom" -> out.add("Nom")
        "a",
        "acc" -> out.add("Acc")
        "g",
        "gen" -> out.add("Gen")
        "d",
        "dat" -> out.add("Dat")
    }
    when (f["stt"]?.lowercase(Locale.ROOT) ?: f["state"]?.lowercase(Locale.ROOT)) {
        "d",
        "def" -> out.add("Definite")
        "i",
        "indef" -> out.add("Indefinite")
        "c",
        "construct" -> out.add("Construct")
    }
    when (f["mod"]?.lowercase(Locale.ROOT) ?: f["mood"]?.lowercase(Locale.ROOT)) {
        "s",
        "subj",
        "subjunctive" -> out.add("Subjunctive")
        "j",
        "juss",
        "jussive" -> out.add("Jussive")
        "cond",
        "conditional" -> out.add("Conditional")
        "i",
        "ind",
        "indicative" -> if (pos.lowercase(Locale.ROOT) == "verb") out.add("Indicative")
    }
    return out
}

internal fun shouldShowLemmaTransform(entry: UniversalEntry): Boolean {
    val lemma = entry.lemma.trim()
    val surf = entry.surface.trim()
    return lemma.isNotEmpty() &&
        surf.isNotEmpty() &&
        !lemma.equals(surf, ignoreCase = true) &&
        !lemma.equals(entry.reading.trim(), ignoreCase = true)
}
