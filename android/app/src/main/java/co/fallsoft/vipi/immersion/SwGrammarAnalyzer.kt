package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.SwGrammarRules.CORE_SUBJ_PREFIXES
import co.fallsoft.vipi.immersion.SwGrammarRules.LEX_PREFERRED_POS
import co.fallsoft.vipi.immersion.SwGrammarRules.MONO_KU_TENSES
import co.fallsoft.vipi.immersion.SwGrammarRules.POS_FALLBACK_CARDS
import co.fallsoft.vipi.immersion.SwGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_ADJ_PREFIXES
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_EXT_RULES
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_MONOSYLLABIC_ROOTS
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_OBJ_PREFIX
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_PLURAL_NOUN_RULES
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_REL_INFIX
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_SUBJ_AFF
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_SUBJ_NEG
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_TENSE_AFF
import co.fallsoft.vipi.immersion.SwGrammarRules.SW_TENSE_NEG
import co.fallsoft.vipi.immersion.SwGrammarRules.TOKEN_RE_SW
import co.fallsoft.vipi.immersion.SwGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.SwGrammarRules.foldSw
import co.fallsoft.vipi.immersion.SwGrammarRules.inferSwNounClass
import co.fallsoft.vipi.immersion.SwGrammarRules.matchStaticWord
import java.io.File

/**
 * Offline Swahili (`sw`) Bantu noun-class (ngeli 1–18), agglutinative verb prefix/extension peeler,
 * and East African chat grammar & concept-graph analyzer backed by `vipi-grammar-db-2`.
 */
internal class SwGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = SW_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("sw", dbFile))

    private fun swLex(norm: String): List<GrammarLexRow> = queryLexWave5(norm)

    private fun swInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 14)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_SW) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        v[0].isDigit() && v.none(Char::isLetter) -> "num_tok"
                        v.any(Char::isLetter) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "sw:pos:adj_num_dem")
                else -> {
                    val rm = support.regMarkers[foldSw(piece.raw)]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prevWTok = tokens.lastOrNull { it.kind == "word" && it.primary != null }
                    val prevWn = prevWTok?.raw?.let(::foldSw).orEmpty()
                    val prevPass =
                        (prevWTok?.primary?.morphemes?.any { "passive" in it.gloss } == true) ||
                            prevWn.endsWith("wa")
                    val prim = analyzeWord(piece.raw, prevNorm = prevWn, prevIsPassive = prevPass)
                    tokens +=
                        UniversalToken(
                            kind = "word",
                            raw = piece.raw,
                            startUtf16 = piece.startUtf16,
                            endUtf16 = piece.endUtf16,
                            resolved = prim != null,
                            chatNotes = if (rm != null) listOf(rm.note) else emptyList(),
                            primary = prim,
                        )
                }
            }
        }

        val folded = foldSw(text)
        val phrases =
            support.phrases
                .filter { it.pattern.isNotEmpty() && it.pattern in folded }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }
        val wToks = tokens.filter { it.kind == "word" && it.primary != null }
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(
            text,
            regStatus,
            regFlags,
            phrases,
            detectConstructions(wToks),
            tokens,
        )
    }

    private fun enrichCards(
        cards: List<UniversalCard>,
        norm: String,
        pos: String,
    ): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        if (pos == "noun") {
            support.cards[inferSwNounClass(norm).second]?.let {
                return listOf(it)
            }
        }
        val cid = POS_FALLBACK_CARDS[pos] ?: "sw:nc:9_10"
        return support.cards[cid]?.let(::listOf) ?: support.cards.values.take(1)
    }

    private fun prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cardIds: List<String>,
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry {
        val cleanSenses = senses.filter(String::isNotEmpty).take(3).ifEmpty { listOf(shortGloss) }
        val cards = enrichCards(cardsForIds(cardIds), foldSw(surface), pos)
        val paradigm =
            if (pos == "verb") mapOf("stem" to lemma, "inf" to "ku$lemma") else emptyMap()
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = cleanSenses,
                cards = cards,
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm = paradigm,
                meta = meta.copy(extraNote = meta.extraNote.ifEmpty { meta.usageNotes }),
            )
        )
    }

    private fun verbPrim(
        raw: String,
        row: GrammarLexRow,
        cardIds: List<String>,
        subpos: String,
        morphs: List<MorphemePiece>,
        features: Map<String, String>,
        lemma: String = row.lemma,
        meta: V2NotesConcepts = V2NotesConcepts(extraConcepts = VERB_TEMPLATE_CONCEPTS),
    ): UniversalEntry =
        prim(
            raw,
            lemma,
            "verb",
            row.shortGloss,
            splitSenses(row.senses),
            cardIds,
            subpos,
            morphs,
            features,
            meta,
        )

    private fun verbMeta(
        morphs: List<MorphemePiece>,
        usageNotes: String = "",
        extra: List<String> = VERB_TEMPLATE_CONCEPTS,
    ): V2NotesConcepts =
        V2NotesConcepts(
            usageNotes = usageNotes,
            extraNote = morphs.joinToString(" - ") { it.form },
            extraConcepts = extra,
        )

    private fun stripMonoKu(s: String): String =
        if (s.startsWith("ku") && s.substring(2) in SW_MONOSYLLABIC_ROOTS) s.substring(2) else s

    private fun fvGloss(fv: Char, isNegPres: Boolean, isSubj: Boolean, allowNegI: Boolean): String =
        when {
            isNegPres && fv == 'i' && allowNegI -> "neg pres. (-i)"
            isSubj && fv == 'e' -> "subjunctive (-e)"
            else -> "final vowel"
        }

    private fun verbCardIds(
        base: List<String>,
        hasObjOrRel: Boolean,
        extra: List<String>,
    ): List<String> = base + (if (hasObjOrRel) listOf("sw:v:obj_rel") else emptyList()) + extra

    private fun matchVerbStemSw(
        tail: String,
        isNegPres: Boolean = false,
        isSubj: Boolean = false,
    ): SwStemMatch? {
        if (tail.isEmpty()) return null
        matchMonosyllabicStemSw(tail, isNegPres, isSubj)?.let {
            return it
        }
        if (tail.length < 2) return null
        val fv = tail.last()
        if (fv !in "aeiu") return null
        val fvStr = fv.toString()
        val citeCands =
            when (fv) {
                'a' -> listOf(tail)
                'e',
                'i' ->
                    if (isNegPres || isSubj) listOf(tail.dropLast(1) + "a", tail)
                    else listOf(tail, tail.dropLast(1) + "a")
                else -> listOf(tail)
            }
        val subjCards = if (isSubj && fv == 'e') listOf("sw:v:subj_imp") else emptyList()

        for (cc in citeCands) {
            val b = swLex(cc).firstOrNull { it.pos == "verb" } ?: continue
            val fvGl = fvGloss(fv, isNegPres, isSubj, cc.endsWith("a"))
            splitExtensionsSw(cc, fvStr, fvGl)?.let { ext ->
                return SwStemMatch(
                    if (b.freqRank <= 8000) b else ext.row,
                    ext.morphemes,
                    ext.extraCardIds + subjCards,
                )
            }
            val rootPart = if (tail.length > 2) tail.dropLast(1) else tail
            val morphs =
                if (cc.endsWith("a"))
                    listOf(
                        MorphemePiece(rootPart, b.shortGloss, "root"),
                        MorphemePiece(fvStr, fvGl, "fv"),
                    )
                else listOf(MorphemePiece(tail, b.shortGloss, "root"))
            return SwStemMatch(b, morphs, subjCards)
        }
        for (cc in citeCands) {
            if (!cc.endsWith("a")) continue
            val fvGl = fvGloss(fv, isNegPres, isSubj, allowNegI = true)
            splitExtensionsSw(cc, fvStr, fvGl)?.let { ext ->
                return SwStemMatch(ext.row, ext.morphemes, ext.extraCardIds + subjCards)
            }
        }
        return null
    }

    private fun matchMonosyllabicStemSw(
        tail: String,
        isNegPres: Boolean,
        isSubj: Boolean,
    ): SwStemMatch? {
        val altRoot = if (tail.length >= 2) tail.dropLast(1) + "a" else ""
        val isMono =
            tail in SW_MONOSYLLABIC_ROOTS ||
                (tail.length >= 2 && altRoot in SW_MONOSYLLABIC_ROOTS && tail.last() in "ei")
        if (!isMono) return null
        val mroot = if (tail in SW_MONOSYLLABIC_ROOTS) tail else altRoot
        val fv = tail.last()
        val lr =
            swLex(mroot)
                .filter { it.pos == "verb" }
                .ifEmpty {
                    swLex("ku$mroot").filter { it.pos == "verb" }
                }
        val gl = SW_MONOSYLLABIC_ROOTS[mroot].orEmpty()
        val row =
            lr.firstOrNull()
                ?: GrammarLexRow(mroot, "", "verb", "", mroot, gl, gl, "", "", "", "", 100, "")
        val fvGl =
            when {
                isNegPres && fv == 'i' -> "neg pres. (-i)"
                isSubj || fv == 'e' -> "subjunctive (-e)"
                else -> "final vowel"
            }
        val morphs =
            listOf(
                MorphemePiece(mroot.dropLast(1).ifEmpty { mroot }, row.shortGloss, "root"),
                MorphemePiece(fv.toString(), fvGl, "fv"),
            )
        return SwStemMatch(row, morphs, if (fv == 'e') listOf("sw:v:subj_imp") else emptyList())
    }

    private fun splitExtensionsSw(citeA: String, fv: String, fvGl: String): SwStemMatch? {
        for (rule in SW_EXT_RULES) {
            if (!citeA.endsWith(rule.suffix) || citeA.length - rule.suffix.length < 2) continue
            val rootC = citeA.dropLast(rule.suffix.length)
            val b = swLex(rootC + rule.restoreA).firstOrNull { it.pos == "verb" } ?: continue
            val morphs =
                listOf(
                    MorphemePiece(rootC, b.shortGloss, "root"),
                    MorphemePiece(rule.suffix.dropLast(1), rule.gloss, "ext"),
                    MorphemePiece(fv, fvGl, "fv"),
                )
            return SwStemMatch(b, morphs, listOf("sw:v:ext"))
        }
        return null
    }

    private fun tryObjAndStemSw(
        rem: String,
        isNegPres: Boolean,
        isSubj: Boolean,
    ): SwObjStemMatch? {
        matchVerbStemSw(rem, isNegPres, isSubj)?.let { m0 ->
            return SwObjStemMatch(m0.row, emptyList(), m0.morphemes, m0.extraCardIds)
        }
        for ((opfx, ogl) in SW_OBJ_PREFIX) {
            if (!rem.startsWith(opfx) || rem.length <= opfx.length + 1) continue
            val m1 = matchVerbStemSw(rem.substring(opfx.length), isNegPres, isSubj) ?: continue
            return SwObjStemMatch(
                m1.row,
                listOf(MorphemePiece(opfx, ogl, "obj")),
                m1.morphemes,
                m1.extraCardIds,
            )
        }
        return null
    }

    private fun peelBantuVerbSw(raw: String, norm: String): UniversalEntry? {
        val hasJe = norm.endsWith("je") && norm.length >= 6
        val work = if (hasJe) norm.dropLast(2) else norm
        val tailMorphs = if (hasJe) listOf(MorphemePiece("je", "how?", "clitic")) else emptyList()
        return peelKuAndHuSw(raw, work, tailMorphs)
            ?: peelNegVerbSw(raw, work, tailMorphs)
            ?: peelSpokenNaSw(raw, work, tailMorphs)
            ?: peelAffVerbSw(raw, work, tailMorphs)
            ?: peelObjImperativeSw(raw, work, tailMorphs)
    }

    private fun peelKuAndHuSw(
        raw: String,
        work: String,
        tailMorphs: List<MorphemePiece>,
    ): UniversalEntry? {
        if (work.startsWith("ku") && work.length >= 4) {
            val afterKu = work.substring(2)
            matchVerbStemSw(afterKu)?.let { m ->
                val morphs =
                    listOf(MorphemePiece("ku", "inf. (cl.15)", "prefix")) + m.morphemes + tailMorphs
                val meta =
                    V2NotesConcepts(
                        usageNotes = m.row.usageNotes,
                        extraNote = "ku- + ${m.row.lemma}",
                        extraConcepts = VERB_TEMPLATE_CONCEPTS,
                    )
                return verbPrim(
                    raw,
                    m.row,
                    listOf("sw:nc:15_18_loc") + m.extraCardIds,
                    "infinitive (ku-)",
                    morphs,
                    mapOf("form" to "inf"),
                    meta = meta,
                )
            }
            for ((opfx, ogl) in SW_OBJ_PREFIX) {
                if (!afterKu.startsWith(opfx) || afterKu.length - opfx.length < 2) continue
                val m = matchVerbStemSw(afterKu.substring(opfx.length)) ?: continue
                val morphs =
                    listOf(MorphemePiece("ku", "inf.", "prefix"), MorphemePiece(opfx, ogl, "obj")) +
                        m.morphemes +
                        tailMorphs
                return verbPrim(
                    raw,
                    m.row,
                    listOf("sw:nc:15_18_loc", "sw:v:obj_rel") + m.extraCardIds,
                    "inf. + obj.",
                    morphs,
                    mapOf("form" to "inf"),
                )
            }
        }
        if (work.startsWith("hu") && work.length >= 5 && work.endsWith("a")) {
            matchVerbStemSw(work.substring(2))?.let { m ->
                val morphs =
                    listOf(MorphemePiece("hu", "habitual", "tense")) + m.morphemes + tailMorphs
                return verbPrim(
                    raw,
                    m.row,
                    listOf("sw:v:tense_aff") + m.extraCardIds,
                    "habitual (hu-)",
                    morphs,
                    mapOf("aspect" to "hab"),
                )
            }
        }
        return null
    }

    private fun peelNegVerbSw(
        raw: String,
        work: String,
        tailMorphs: List<MorphemePiece>,
    ): UniversalEntry? {
        for (sn in SW_SUBJ_NEG) {
            if (!work.startsWith(sn.prefix) || work.length <= sn.prefix.length + 1) continue
            val rem1 = work.substring(sn.prefix.length)
            for (tn in SW_TENSE_NEG) {
                if (!rem1.startsWith(tn.prefix) || rem1.length <= tn.prefix.length) continue
                val raw2 = rem1.substring(tn.prefix.length)
                val rem2 =
                    if (tn.code == "not_yet" || tn.code == "fut_neg") stripMonoKu(raw2) else raw2
                val hit = tryObjAndStemSw(rem2, isNegPres = false, isSubj = false) ?: continue
                val morphs =
                    listOf(
                        MorphemePiece(sn.prefix, sn.gloss, "subj_neg"),
                        MorphemePiece(tn.prefix, tn.gloss, "tense"),
                    ) + hit.objMorphs + hit.rootMorphs + tailMorphs
                return emitNegVerb(raw, hit, tn.cardId, sn.code, tn.code, morphs)
            }
            if (rem1.last() in "iue") {
                val hit = tryObjAndStemSw(rem1, isNegPres = true, isSubj = false) ?: continue
                val morphs =
                    listOf(MorphemePiece(sn.prefix, sn.gloss, "subj_neg")) +
                        hit.objMorphs +
                        hit.rootMorphs +
                        tailMorphs
                return emitNegVerb(raw, hit, "sw:v:neg", sn.code, "pres", morphs)
            }
        }
        return null
    }

    private fun emitNegVerb(
        raw: String,
        hit: SwObjStemMatch,
        tenseCard: String,
        subjCode: String,
        tenseCode: String,
        morphs: List<MorphemePiece>,
    ): UniversalEntry =
        verbPrim(
            raw,
            hit.row,
            verbCardIds(listOf(tenseCard), hit.objMorphs.isNotEmpty(), hit.extraCardIds),
            if (tenseCode == "pres") "$subjCode neg pres." else "$subjCode $tenseCode",
            morphs,
            mapOf("subj" to subjCode, "tense" to tenseCode, "neg" to "yes"),
            meta = verbMeta(morphs, hit.row.usageNotes, NEG_VERB_CONCEPTS),
        )

    private fun peelSpokenNaSw(
        raw: String,
        work: String,
        tailMorphs: List<MorphemePiece>,
    ): UniversalEntry? {
        if (!work.startsWith("na") || work.length < 5 || !work.endsWith("a")) return null
        val hit = tryObjAndStemSw(stripMonoKu(work.substring(2)), false, false) ?: return null
        val morphs =
            listOf(MorphemePiece("na", "I + pres. (= nina-)", "subj+tense")) +
                hit.objMorphs +
                hit.rootMorphs +
                tailMorphs
        return verbPrim(
            raw,
            hit.row,
            verbCardIds(listOf("sw:v:tense_aff"), hit.objMorphs.isNotEmpty(), hit.extraCardIds),
            "1sg pres. (spoken na-)",
            morphs,
            mapOf("subj" to "1sg", "tense" to "pres"),
        )
    }

    private fun peelAffVerbSw(
        raw: String,
        work: String,
        tailMorphs: List<MorphemePiece>,
    ): UniversalEntry? {
        for (sa in SW_SUBJ_AFF) {
            if (!work.startsWith(sa.prefix) || work.length <= sa.prefix.length + 1) continue
            val rem1 = work.substring(sa.prefix.length)
            peelAffTenseSw(raw, sa, rem1, tailMorphs)?.let {
                return it
            }
            peelSubjunctiveSw(raw, sa, rem1, tailMorphs)?.let {
                return it
            }
        }
        return null
    }

    private fun peelAffTenseSw(
        raw: String,
        sa: SwSubjRule,
        rem1: String,
        tailMorphs: List<MorphemePiece>,
    ): UniversalEntry? {
        for (ta in SW_TENSE_AFF) {
            if (!rem1.startsWith(ta.prefix) || rem1.length <= ta.prefix.length) continue
            var rem2 = rem1.substring(ta.prefix.length)
            var relM = emptyList<MorphemePiece>()
            for ((rpfx, rgl) in SW_REL_INFIX) {
                if (!rem2.startsWith(rpfx) || rem2.length <= rpfx.length + 1) continue
                val cand = stripMonoKu(rem2.substring(rpfx.length))
                if (tryObjAndStemSw(cand, false, false) != null) {
                    relM = listOf(MorphemePiece(rpfx, rgl, "rel"))
                    rem2 = rem2.substring(rpfx.length)
                    break
                }
            }
            val monoKu =
                ta.code in MONO_KU_TENSES &&
                    rem2.startsWith("ku") &&
                    rem2.substring(2) in SW_MONOSYLLABIC_ROOTS
            val monoKuM =
                if (monoKu) listOf(MorphemePiece("ku", "stem support", "inf_link")) else emptyList()
            if (monoKu) rem2 = rem2.substring(2)
            val hit = tryObjAndStemSw(rem2, false, false) ?: continue
            val lemOut = if (hit.row.lemma == "wa" && monoKu) "kuwa" else hit.row.lemma
            val morphs =
                listOf(
                    MorphemePiece(sa.prefix, sa.gloss, "subj"),
                    MorphemePiece(ta.prefix, ta.gloss, "tense"),
                ) + relM + monoKuM + hit.objMorphs + hit.rootMorphs + tailMorphs
            val feats = LinkedHashMap<String, String>()
            feats["subj"] = sa.code
            feats["tense"] = ta.code
            if (relM.isNotEmpty()) feats["rel"] = "yes"
            val extraC =
                if ("sw:v:ext" in hit.extraCardIds) EXT_VERB_CONCEPTS else VERB_TEMPLATE_CONCEPTS
            val hasObjOrRel = relM.isNotEmpty() || hit.objMorphs.isNotEmpty()
            val cids = verbCardIds(listOf(ta.cardId), hasObjOrRel, hit.extraCardIds)
            val meta = verbMeta(morphs, hit.row.usageNotes, extraC)
            val subpos = "${sa.code} ${ta.code}"
            return verbPrim(raw, hit.row, cids, subpos, morphs, feats, lemOut, meta)
        }
        return null
    }

    private fun peelSubjunctiveSw(
        raw: String,
        sa: SwSubjRule,
        rem1: String,
        tailMorphs: List<MorphemePiece>,
    ): UniversalEntry? {
        if (rem1.startsWith("si") && rem1.length >= 4) {
            var remSi = rem1.substring(2)
            var relSi = emptyList<MorphemePiece>()
            if (remSi.startsWith("po") && remSi.length >= 4) {
                relSi = listOf(MorphemePiece("po", "when/where", "rel"))
                remSi = stripMonoKu(remSi.substring(2))
            }
            tryObjAndStemSw(remSi, false, true)?.let { hit ->
                val morphs =
                    listOf(
                        MorphemePiece(sa.prefix, sa.gloss, "subj"),
                        MorphemePiece("si", "neg subjunctive", "neg"),
                    ) + relSi + hit.objMorphs + hit.rootMorphs + tailMorphs
                val cids = verbCardIds(NEG_SUBJ_CARDS, hit.objMorphs.isNotEmpty(), hit.extraCardIds)
                return verbPrim(
                    raw,
                    hit.row,
                    cids,
                    "${sa.code} neg subj.",
                    morphs,
                    mapOf("subj" to sa.code, "mood" to "subj", "neg" to "yes"),
                    meta = verbMeta(morphs, extra = NEG_VERB_CONCEPTS),
                )
            }
        }
        if (rem1.last() in "eiu") {
            val hit = tryObjAndStemSw(rem1, false, true)
            if (
                hit != null &&
                    (rem1.endsWith("e") || sa.prefix in CORE_SUBJ_PREFIXES) &&
                    (rem1.endsWith("e") || hit.objMorphs.isNotEmpty())
            ) {
                val morphs =
                    listOf(MorphemePiece(sa.prefix, sa.gloss, "subj")) +
                        hit.objMorphs +
                        hit.rootMorphs +
                        tailMorphs
                val cids = verbCardIds(SUBJ_CARDS, hit.objMorphs.isNotEmpty(), hit.extraCardIds)
                return verbPrim(
                    raw,
                    hit.row,
                    cids,
                    "${sa.code} subjunctive",
                    morphs,
                    mapOf("subj" to sa.code, "mood" to "subj"),
                    meta = verbMeta(morphs),
                )
            }
        }
        return null
    }

    private fun peelObjImperativeSw(
        raw: String,
        work: String,
        tailMorphs: List<MorphemePiece>,
    ): UniversalEntry? {
        if (!work.endsWith("e")) return null
        for ((opfx, ogl) in SW_OBJ_PREFIX) {
            if (!work.startsWith(opfx) || work.length <= opfx.length + 1) continue
            val m = matchVerbStemSw(work.substring(opfx.length), isSubj = true) ?: continue
            val morphs = listOf(MorphemePiece(opfx, ogl, "obj")) + m.morphemes + tailMorphs
            return verbPrim(
                raw,
                m.row,
                listOf("sw:v:subj_imp", "sw:v:obj_rel") + m.extraCardIds,
                "polite imp. (-e)",
                morphs,
                mapOf("mood" to "subj_imp"),
                meta = verbMeta(morphs),
            )
        }
        return null
    }

    private fun analyzeWord(
        raw: String,
        prevNorm: String = "",
        prevIsPassive: Boolean = false,
    ): UniversalEntry? {
        val norm = foldSw(raw)
        matchStaticWord(norm, prevNorm, prevIsPassive)?.let { st ->
            val un =
                st.usageLookupKeys
                    .firstNotNullOfOrNull { k -> firstUsageNote(swLex(k)).ifEmpty { null } }
                    .orEmpty()
            return prim(
                raw,
                st.lemma,
                st.pos,
                st.shortGloss,
                st.senses,
                st.cardIds,
                st.subpos,
                st.morphemes,
                st.features,
                V2NotesConcepts(usageNotes = un, extraConcepts = st.extraConcepts),
            )
        }
        val vhit = peelBantuVerbSw(raw, norm)
        val lex = swLex(norm)
        if (lex.isNotEmpty() && (vhit == null || lex[0].pos in LEX_PREFERRED_POS)) {
            val b = lex[0]
            if (!(norm.startsWith("ku") && vhit != null && b.pos == "verb" && norm != b.lemma)) {
                val extraC = if (b.pos == "noun") listOf("sw:noun_classes") else emptyList()
                return prim(
                    raw,
                    b.lemma.trimStart('-'),
                    b.pos,
                    b.shortGloss,
                    splitSenses(b.senses),
                    emptyList(),
                    subpos = b.subpos,
                    meta = V2NotesConcepts(b.usageNotes, b.preferredNote, extraConcepts = extraC),
                )
            }
        }
        return vhit ?: peelLocativeConcordAndFallbackSw(raw, norm)
    }

    private fun peelLocativeConcordAndFallbackSw(raw: String, norm: String): UniversalEntry? {
        if (norm.endsWith("ni") && norm.length >= 5) {
            val nBase = norm.dropLast(2)
            swLex(nBase)
                .firstOrNull { it.pos == "noun" }
                ?.let { b ->
                    val morphs =
                        listOf(
                            MorphemePiece(nBase, b.shortGloss, "noun"),
                            MorphemePiece("ni", "in/at/to (loc.)", "loc"),
                        )
                    val note =
                        "${b.lemma} + locative -ni (shifts agreement to Classes 16–18 pa-/ku-/mu-!)."
                    val meta =
                        V2NotesConcepts(
                            usageNotes = b.usageNotes,
                            extraNote = note,
                            extraConcepts = listOf("sw:locative_ni_associative", "sw:noun_classes"),
                        )
                    return prim(
                        raw,
                        b.lemma,
                        "noun",
                        "at/in ${b.shortGloss}".take(22),
                        listOf("locative (-ni) of ${b.lemma} (${b.shortGloss})"),
                        listOf("sw:nc:15_18_loc"),
                        "locative (-ni)",
                        morphs,
                        mapOf("case" to "loc", "cl" to "16/17/18"),
                        meta,
                    )
                }
        }
        for (rule in SW_ADJ_PREFIXES) {
            if (!norm.startsWith(rule.prefix) || norm.length <= rule.prefix.length + 1) continue
            val astem = norm.substring(rule.prefix.length)
            val b = swLex(astem).firstOrNull { it.pos == "adj" || it.pos == "num" } ?: continue
            val morphs =
                listOf(
                    MorphemePiece(rule.prefix, rule.gloss, "concord"),
                    MorphemePiece(astem, b.shortGloss, b.pos),
                )
            return prim(
                raw,
                b.lemma.trimStart('-'),
                if (norm == "vizuri") "adv" else b.pos,
                if (norm == "vizuri") "well / nicely" else b.shortGloss,
                splitSenses(b.senses),
                listOf("sw:pos:adj_num_dem", rule.cardId),
                "concord ${rule.prefix}-",
                morphs,
                meta = V2NotesConcepts(extraConcepts = listOf("sw:noun_classes")),
            )
        }
        for (rule in SW_PLURAL_NOUN_RULES) {
            if (!norm.startsWith(rule.plPrefix) || norm.length <= rule.plPrefix.length + 1) continue
            val rootN = norm.substring(rule.plPrefix.length)
            for (sp in rule.sgPrefixes) {
                val b = swLex(sp + rootN).firstOrNull { it.pos == "noun" } ?: continue
                val morphs =
                    listOf(
                        MorphemePiece(rule.plPrefix, rule.classLabel, "class"),
                        MorphemePiece(rootN, b.shortGloss, "noun"),
                    )
                return prim(
                    raw,
                    b.lemma,
                    "noun",
                    "${b.shortGloss} (pl.)".take(22),
                    splitSenses(b.senses),
                    listOf(rule.cardId),
                    rule.classLabel,
                    morphs,
                    mapOf("num" to "pl"),
                    V2NotesConcepts(extraConcepts = listOf("sw:noun_classes")),
                )
            }
        }
        swInfl(norm).firstOrNull()?.let { inf ->
            val cleanL = inf.lemma.trimStart('-')
            val base = swLex(foldSw(cleanL)).firstOrNull()
            return prim(
                raw,
                cleanL,
                inf.pos,
                base?.shortGloss ?: cleanL,
                base?.let { splitSenses(it.senses) } ?: listOf(cleanL),
                if (inf.pos == "verb") listOf("sw:v:tense_aff") else emptyList(),
            )
        }
        if (raw.any(Char::isDigit)) {
            return prim(
                raw,
                raw,
                "num",
                raw,
                listOf("number $raw"),
                listOf("sw:pos:adj_num_dem"),
                "digits",
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return prim(
                raw,
                raw,
                "propn",
                raw,
                listOf("proper noun ($raw)"),
                listOf("sw:nc:1_2"),
                "name",
            )
        }
        return null
    }

    companion object {
        private const val SW_ATTRIBUTION =
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0)"
        private val VERB_TEMPLATE_CONCEPTS = listOf("sw:verb_prefix_template")
        private val NEG_VERB_CONCEPTS = listOf("sw:negation_tenses", "sw:verb_prefix_template")
        private val EXT_VERB_CONCEPTS = listOf("sw:verb_prefix_template", "sw:verb_extensions")
        private val SUBJ_CARDS = listOf("sw:v:subj_imp")
        private val NEG_SUBJ_CARDS = listOf("sw:v:subj_imp", "sw:v:neg")
    }
}
