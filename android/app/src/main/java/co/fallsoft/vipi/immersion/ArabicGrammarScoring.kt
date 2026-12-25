package co.fallsoft.vipi.immersion

import java.util.Locale
import kotlin.math.log10
import kotlin.math.max

internal data class ArPrefRow(
    val cat: String,
    val diac: String,
    val gloss: String,
    val prc3: String,
    val prc2: String,
    val prc1: String,
    val prc0: String,
)

internal data class ArSuffRow(
    val cat: String,
    val diac: String,
    val gloss: String,
    val enc0: String,
    val cas: String,
    val stt: String,
    val mod: String,
    val gen: String,
    val num: String,
    val bw: String,
)

internal data class ArStemRow(
    val cat: String,
    val diac: String,
    val lex: String,
    val lexNorm: String,
    val pos: String,
    val ud: String,
    val gloss: String,
    val root: String,
    val pattern: String,
    val patAbs: String,
    val asp: String,
    val vox: String,
    val mod: String,
    val per: String,
    val gen: String,
    val num: String,
    val stt: String,
    val cas: String,
    val rat: String,
    val lp: Double,
)

internal data class ArWiktRow(
    val pos: String,
    val root: String,
    val verbForm: String,
    val verbInfo: String,
    val derivType: String,
    val glosses: String,
    val usageNotes: String,
    val etymology: String,
    val exampleText: String,
    val plurals: String,
    val register: String,
    val isColloquial: Boolean,
)

internal data class ArPatternRow(
    val key: String,
    val template: String,
    val category: String,
    val conceptId: String,
    val title: String,
    val explanation: String,
)

internal data class ArWordQuery(
    val wordNorm: String,
    val wordUnfolded: String,
    val userVoc: String,
    val trailingTanween: String,
    val nextStartsWithAl: Boolean,
)

internal data class ArScoreInput(
    val query: ArWordQuery,
    val stem: ArStemRow,
    val prefix: ArPrefRow,
    val suffix: ArSuffRow,
    val wordDiac: String,
    val casEff: String,
    val stt: String,
    val wikt: WiktionaryInfo,
    val freq: Int,
)

/**
 * Pure scoring, orthographic/diacritic penalty, governor reranking, and construction detection
 * helpers for [ArabicGrammarEngine].
 */
internal object ArabicGrammarScoring {
    fun scoreCandidate(input: ArScoreInput, oPen: Double, dPen: Double): Double {
        val s = input.stem
        val q = input.query
        var base = max(s.lp, -22.0) * 0.55 - oPen * 1.4 - dPen * 1.5
        if (s.lp <= -90.0) base -= 3.5
        base += tanweenAdjustment(q.trailingTanween, s.pos, input.casEff, input.stt)
        base +=
            cliticAndPosAdjustment(
                input.prefix,
                input.suffix.enc0,
                s.pos,
                input.suffix.bw,
                q.userVoc,
                s.vox,
            )
        if (
            q.wordUnfolded.endsWith("ا") &&
                s.pos in setOf("noun", "adj", "adv") &&
                input.casEff == "a" &&
                input.stt == "i" &&
                (input.wordDiac.endsWith("\u064B") || input.wordDiac.endsWith("\u064Bا"))
        ) {
            base += 1.4
        }
        if (input.freq > 0) base += minOf(log10(input.freq + 1.0) * 0.35, 2.2)
        if (input.wikt.glosses.isNotEmpty() && !input.wikt.isColloquial) base += 0.9
        base += casualBoostFor(q.wordUnfolded, input.wordDiac, s.pos, s.lexNorm)
        return base
    }

    private fun tanweenAdjustment(
        trailingTanween: String,
        pos: String,
        cas: String,
        stt: String,
    ): Double {
        if (trailingTanween.isEmpty()) return 0.0
        val wantCas =
            when (trailingTanween[0]) {
                ArabicGrammarNormalizer.FATHATAN -> "a"
                ArabicGrammarNormalizer.DAMMATAN -> "n"
                else -> "g"
            }
        var delta = if (pos == "verb") -10.0 else if (cas == wantCas) 2.2 else 0.0
        if (stt == "i") delta += 0.6
        return delta
    }

    private fun cliticAndPosAdjustment(
        p: ArPrefRow,
        enc0: String,
        pos: String,
        bw: String,
        userVoc: String,
        vox: String,
    ): Double {
        var delta = -listOf(p.prc3, p.prc2, p.prc1, p.prc0, enc0).count { it != "0" } * 0.35
        if (p.prc3 != "0") {
            delta -= 3.0
            if (p.prc2 != "0" || p.prc1 != "0") delta -= 1.8
        }
        when (p.prc1) {
            "la_rc",
            "ta_prep" -> delta -= 3.2
            "la_emph" -> delta -= 2.2
            "bi_part" -> delta -= 2.5
        }
        if (p.prc2 in setOf("fa_conn", "fa_rc", "fa_sub", "wa_part", "wa_sub")) delta -= 0.15
        if (pos == "abbrev") delta -= 1.5
        if (pos == "noun_prop") delta -= 0.8
        if (bw.contains("IVSUFF_SUBJ:FP") || bw.contains("IVSUFF_SUBJ:3FP")) delta -= 2.5
        if (
            userVoc.isEmpty() &&
                (bw.contains("NSUFF_MASC_DU_ACC_POSS") || bw.contains("NSUFF_MASC_DU_GEN_POSS"))
        ) {
            delta -= 0.65
        }
        if (pos == "verb" && vox == "p" && userVoc.isEmpty()) delta -= 1.6
        return delta
    }

    private fun casualBoostFor(
        userUnfolded: String,
        wordDiac: String,
        pos: String,
        lemmaNorm: String,
    ): Double {
        val rules =
            ArabicGrammarConstants.CASUAL_BOOST[ArabicGrammarNormalizer.normAr(userUnfolded)]
                ?: return 0.0
        for ((wantLem, wantPos, bonus) in rules) {
            if (pos != wantPos || lemmaNorm != ArabicGrammarNormalizer.normAr(wantLem)) continue
            if (
                userUnfolded.startsWith('إ') &&
                    wordDiac.isNotEmpty() &&
                    wordDiac[0] !in setOf('إ', 'ٱ')
            ) {
                continue
            }
            if (
                userUnfolded.startsWith('أ') &&
                    wordDiac.isNotEmpty() &&
                    wordDiac[0] !in setOf('أ', 'ٱ')
            ) {
                continue
            }
            if (wantLem.contains('\u0670') && !wordDiac.contains("لَٰكِ")) continue
            return bonus
        }
        return 0.0
    }

    fun orthoPenalty(userUnfolded: String, candDiac: String): Pair<Double, List<String>> {
        val cc = ArabicGrammarNormalizer.stripAll(candDiac)
        if (userUnfolded.length != cc.length) return 3.0 to emptyList()
        var pen = 0.0
        val notes = LinkedHashSet<String>()
        for (i in userUnfolded.indices) {
            val u = userUnfolded[i]
            val c = cc[i]
            if (u == c) continue
            when {
                u == 'ا' && c in "أإآ" -> {
                    pen += 0.35
                    notes += "Hamza omitted (“$u” for “$c”)."
                }
                u in "أإآ" && c in "أإآ" -> pen += 4.5
                u in "أإآ" && c == 'ا' -> pen += 3.0
                u == 'ي' && c == 'ى' && i == userUnfolded.lastIndex -> {
                    pen += 0.45
                    notes += "ي written for final ى."
                }
                u == 'ى' && c == 'ي' && i == userUnfolded.lastIndex -> pen += 1.2
                u == 'ه' && c == 'ة' && i == userUnfolded.lastIndex -> {
                    pen += 0.4
                    notes += "ه written for final ة."
                }
                u == 'ة' && c == 'ه' && i == userUnfolded.lastIndex -> pen += 2.5
                else -> pen += 1.5
            }
        }
        return pen to notes.toList()
    }

    fun diacMismatchPenalty(
        userVoc: String,
        candDiac: String,
        nextStartsWithAl: Boolean,
    ): Double {
        if (userVoc.isEmpty()) return 0.0
        val up = extractMarks(userVoc)
        val cp = extractMarks(candDiac)
        if (up.size != cp.size) return 0.0
        var pen = 0.0
        val vowels =
            setOf(
                ArabicGrammarNormalizer.FATHA,
                ArabicGrammarNormalizer.DAMMA,
                ArabicGrammarNormalizer.KASRA,
            )
        for (i in up.indices) {
            val (ub, um) = up[i]
            val cm = cp[i].second
            if (um.isEmpty()) continue
            if (
                i == up.lastIndex &&
                    nextStartsWithAl &&
                    ub == 'ت' &&
                    ArabicGrammarNormalizer.KASRA in um &&
                    ArabicGrammarNormalizer.SUKUN in cm
            ) {
                continue
            }
            val uv = um.intersect(vowels)
            val cv = cm.intersect(vowels)
            if (uv.isNotEmpty() && cv.isNotEmpty() && uv != cv) pen += 5.0
            if (uv.isNotEmpty() && ArabicGrammarNormalizer.SUKUN in cm) pen += 4.5
            if (ArabicGrammarNormalizer.SHADDA in um && ArabicGrammarNormalizer.SHADDA !in cm) {
                pen += 3.5
            }
            if (ArabicGrammarNormalizer.SUKUN in um && cv.isNotEmpty()) pen += 2.5
        }
        return pen
    }

    private fun extractMarks(s: String): List<Pair<Char, Set<Char>>> {
        val out = mutableListOf<Pair<Char, MutableSet<Char>>>()
        for (ch in s) {
            if (ch == '\u0640' || ch == '#') continue
            if (ArabicGrammarNormalizer.isHarakat(ch)) {
                if (out.isNotEmpty()) out.last().second.add(ch)
            } else {
                out += (if (ch == 'ٱ') 'ا' else ch) to mutableSetOf()
            }
        }
        return out
    }

    fun governorBonus(c: MorphCandidate, prev: MorphCandidate?, eff: String): Double {
        if ((prev?.enc0 == "0" && prev.pos == "prep") || eff == "genitive_next") {
            return genitiveBonus(c, prev)
        }
        return when (eff) {
            "jussive_next" -> verbMoodBonus(c, "j", 2.4, 1.1)
            "subjunctive_next" -> verbMoodBonus(c, "s", 2.4, 1.1)
            "fut_ind" -> verbMoodBonus(c, "i", 2.4, 0.8)
            "verb_marker" -> if (c.pos == "verb") 1.8 else 0.0
            "sub_or_acc" -> subOrAccBonus(c)
            "acc_subject" ->
                if (c.pos in ArabicGrammarConstants.NOMINAL_POS || c.cas == "a") 0.8 else 0.0
            else -> 0.0
        }
    }

    private fun genitiveBonus(c: MorphCandidate, prev: MorphCandidate?): Double {
        if (prev != null && prev.enc0 != "0") return 0.0
        var b = 0.0
        if (c.pos in ArabicGrammarConstants.NOMINAL_POS || c.prc0 == "Al_det") b += 1.6
        if (c.cas == "g") b += 0.9
        if (c.pos == "verb") b -= 1.8
        return b
    }

    private fun verbMoodBonus(
        c: MorphCandidate,
        wantMood: String,
        verbBonus: Double,
        moodBonus: Double,
    ): Double {
        var b = 0.0
        if (c.pos == "verb" && c.asp == "i") b += verbBonus
        if (c.mod == wantMood) b += moodBonus
        return b
    }

    private fun subOrAccBonus(c: MorphCandidate): Double {
        if (c.pos == "verb" && c.asp == "i") return 1.2 + if (c.mod == "s") 0.9 else 0.0
        return if (c.pos in ArabicGrammarConstants.NOMINAL_POS || c.prc0 == "Al_det") 0.6 else 0.0
    }

    fun pairConstruction(
        a: MorphCandidate,
        b: MorphCandidate,
        ta: TokenSpan,
        tb: TokenSpan,
        positions: Pair<Int, Int>,
        eff: String,
    ): ConstructionNote? {
        val (pa, pb) = positions
        val surf = "${ta.raw} ${tb.raw}"
        val isNominalB = b.pos in ArabicGrammarConstants.NOMINAL_POS || b.prc0 == "Al_det"
        val isNounLikeB = b.pos in ArabicGrammarConstants.NOUN_LIKE_POS
        fun note(type: String, short: String, label: String, expl: String) =
            ConstructionNote(type, short, label, pa, pb, ta.startUtf16, tb.endUtf16, surf, expl)
        return verbGovernorNote(b, ta, eff, ::note)
            ?: nominalGovernorNote(a, b, ta, tb, isNominalB, isNounLikeB, eff, ::note)
    }

    private fun verbGovernorNote(
        b: MorphCandidate,
        ta: TokenSpan,
        eff: String,
        note: (String, String, String, String) -> ConstructionNote,
    ): ConstructionNote? =
        when {
            eff == "jussive_next" && b.pos == "verb" ->
                note(
                    "lam_jussive",
                    "juss",
                    "Past negation (لَمْ + jussive)",
                    "لَمْ negates the past using a present verb in the jussive mood.",
                )
            eff == "subjunctive_next" && b.pos == "verb" ->
                note(
                    "lan_subjunctive",
                    "subj",
                    "Future negation (لَنْ + subjunctive)",
                    "لَنْ negates the future and triggers subjunctive mood.",
                )
            ta.norm == "ان" && ta.cleanUnfolded != "إن" && b.pos == "verb" && b.asp == "i" ->
                note(
                    "an_subjunctive",
                    "subj",
                    "Infinitive clause (أَنْ + subjunctive)",
                    "أَنْ + present verb translates like English “to [verb]”.",
                )
            else -> null
        }

    private fun nominalGovernorNote(
        a: MorphCandidate,
        b: MorphCandidate,
        ta: TokenSpan,
        tb: TokenSpan,
        isNominalB: Boolean,
        isNounLikeB: Boolean,
        eff: String,
        note: (String, String, String, String) -> ConstructionNote,
    ): ConstructionNote? =
        when {
            a.enc0 == "0" && (a.pos == "prep" || eff == "genitive_next") && isNominalB ->
                note(
                    "prepositional_phrase",
                    "prep",
                    "Prepositional phrase (جَار وَمَجْرُور)",
                    "“${ta.raw}” puts “${tb.raw}” in the genitive case (majrūr).",
                )
            eff == "acc_subject" && isNominalB ->
                note(
                    "inna_sister",
                    "inna",
                    "Sister of إِنَّ + subject",
                    "“${ta.raw}” puts its following subject in the accusative case.",
                )
            eff == "kana_pred" && isNominalB ->
                note(
                    "kana_laysa_clause",
                    "cop",
                    "Copula clause (كَانَ / لَيْسَ)",
                    "“${ta.raw}” puts its predicate in the accusative case.",
                )
            ta.norm == "يا" && isNounLikeB ->
                note(
                    "vocative",
                    "voc",
                    "Vocative address (مُنَادَى)",
                    "Direct address using يَا (“O / hey”).",
                )
            isIdafaPair(a, b, ta, isNounLikeB) ->
                note(
                    "idafa_candidate",
                    "iḍāfa",
                    "Construct chain (إِضَافَة)",
                    "“${ta.raw}” + definite “${tb.raw}” likely forms “X of Y” (second noun genitive).",
                )
            a.pos == "noun" &&
                b.pos == "adj" &&
                a.prc0 == b.prc0 &&
                a.gen == b.gen &&
                a.gen in setOf("m", "f") ->
                note(
                    "noun_adj_agreement",
                    "adj",
                    "Noun + adjective (نَعْت)",
                    "Adjective matches noun in definiteness and gender.",
                )
            else -> null
        }

    private fun isIdafaPair(
        a: MorphCandidate,
        b: MorphCandidate,
        ta: TokenSpan,
        isNounLikeB: Boolean,
    ): Boolean =
        a.pos == "noun" &&
            a.prc0 == "0" &&
            a.enc0 == "0" &&
            a.stt in setOf("c", "i") &&
            isNounLikeB &&
            b.prc1 == "0" &&
            b.prc0 == "Al_det" &&
            ta.trailingTanween.isEmpty()

    fun collectCandidateCards(
        c: MorphCandidate,
        tokNorm: String,
        effMod: String,
        cards: Map<String, GrammarCard>,
        patterns: Map<String, ArPatternRow>,
    ): List<GrammarCard> {
        val cardList = mutableListOf<GrammarCard>()
        val seen = HashSet<String>()
        fun add(id: String) {
            if (seen.add(id)) cards[id]?.let { cardList += it }
        }
        addCliticAndGovernorCards(c, tokNorm, cards, ::add)
        addMorphFeatureCards(c, effMod, ::add)
        cardList.sortBy { ArabicGrammarConstants.CARD_PRIORITY[it.category] ?: 5 }
        if (c.patternAbstract.isNotEmpty() && c.pos != "verb" && c.root.split('.').size >= 3) {
            val pk = normPatternKey(c.patternAbstract)
            patterns[pk]?.let { pat ->
                val wid = "wazn:$pk"
                if (seen.add(wid)) {
                    cardList +=
                        GrammarCard(
                            wid,
                            "pattern",
                            pat.template,
                            pat.template,
                            pat.title,
                            pat.explanation,
                            "",
                            "vipi_curated",
                        )
                }
            }
        }
        return cardList
    }

    private fun addCliticAndGovernorCards(
        c: MorphCandidate,
        tokNorm: String,
        cards: Map<String, GrammarCard>,
        add: (String) -> Unit,
    ) {
        if (c.prc3 != "0") add("prc3:${c.prc3}")
        if (c.prc2 != "0") add("prc2:${c.prc2}")
        if (c.prc1 != "0") add("prc1:${c.prc1}")
        if (c.prc0 != "0") add("prc0:${c.prc0}")
        if (c.enc0 != "0") add("enc0:${c.enc0}")
        if (cards.containsKey("gov:$tokNorm")) add("gov:$tokNorm")
        else if (cards.containsKey("gov:${c.lemmaNorm}")) add("gov:${c.lemmaNorm}")
    }

    private fun addMorphFeatureCards(
        c: MorphCandidate,
        effMod: String,
        add: (String) -> Unit,
    ) {
        if (c.pos == "verb" && c.verbForm.isNotEmpty()) add("vform:${c.verbForm}")
        if (c.asp in setOf("p", "i", "c")) add("feat:asp:${c.asp}")
        if (c.vox == "p") add("feat:vox:p")
        if (c.pos == "verb" && c.asp == "i" && effMod in setOf("s", "j")) add("feat:mod:$effMod")
        if (c.pos == "verb" && c.asp == "i" && effMod == "i" && c.prc1 == "sa_fut") {
            add("feat:mod:i")
        }
        if (c.cas in setOf("n", "a", "g")) add("feat:cas:${c.cas}")
        if (c.stt in setOf("d", "i", "c")) add("feat:stt:${c.stt}")
        if (c.num in setOf("d", "p")) add("feat:num:${c.num}")
        if (c.udPos.isNotEmpty()) add("ud_pos:${c.udPos.uppercase(Locale.ROOT)}")
    }

    private fun normPatternKey(patAbs: String): String =
        patAbs
            .replace('ٱ', 'ا')
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace("+", "")
            .replace("\u0640", "")
            .replace(Regex("""([\u064B-\u0650])\u0651"""), "\u0651$1")
            .trim()
}
