package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.FrGrammarRules.AUX_PREV
import co.fallsoft.vipi.immersion.FrGrammarRules.AVOIR_FORMS
import co.fallsoft.vipi.immersion.FrGrammarRules.AuxFormSpec
import co.fallsoft.vipi.immersion.FrGrammarRules.CE_PRON_NEXT
import co.fallsoft.vipi.immersion.FrGrammarRules.CLITIC_PREV_SUBJECTS
import co.fallsoft.vipi.immersion.FrGrammarRules.CLOSED_EXACT
import co.fallsoft.vipi.immersion.FrGrammarRules.CLOSED_LEX_POS
import co.fallsoft.vipi.immersion.FrGrammarRules.CONTR_FR
import co.fallsoft.vipi.immersion.FrGrammarRules.DEM_PRON_STEMS
import co.fallsoft.vipi.immersion.FrGrammarRules.DET_PREV
import co.fallsoft.vipi.immersion.FrGrammarRules.ELIDED_D_ADJ_NEXT
import co.fallsoft.vipi.immersion.FrGrammarRules.ELIDED_D_NEG_PREV
import co.fallsoft.vipi.immersion.FrGrammarRules.ELIDED_STATIC_MAP
import co.fallsoft.vipi.immersion.FrGrammarRules.ELIDED_SUB_MAP
import co.fallsoft.vipi.immersion.FrGrammarRules.ELISION_PREFIX_RE
import co.fallsoft.vipi.immersion.FrGrammarRules.EST_COMPASS_PREV
import co.fallsoft.vipi.immersion.FrGrammarRules.ETRE_FORMS
import co.fallsoft.vipi.immersion.FrGrammarRules.FR_LETTER_RE
import co.fallsoft.vipi.immersion.FrGrammarRules.H_ASPIRE_NORMS
import co.fallsoft.vipi.immersion.FrGrammarRules.IMP_ENCLITIC_RE
import co.fallsoft.vipi.immersion.FrGrammarRules.INV_GLOSS_MAP
import co.fallsoft.vipi.immersion.FrGrammarRules.INV_PRON_SUFFIX_RE
import co.fallsoft.vipi.immersion.FrGrammarRules.KEEP_HYPHEN_COMPOUNDS
import co.fallsoft.vipi.immersion.FrGrammarRules.KEEP_WHOLE_APOS
import co.fallsoft.vipi.immersion.FrGrammarRules.LE_CLITIC_NORMS
import co.fallsoft.vipi.immersion.FrGrammarRules.LE_PREP_PREV
import co.fallsoft.vipi.immersion.FrGrammarRules.LIAISON_TRIGGERS
import co.fallsoft.vipi.immersion.FrGrammarRules.ME_TE_SE_NORMS
import co.fallsoft.vipi.immersion.FrGrammarRules.NEG_CARD_NORMS
import co.fallsoft.vipi.immersion.FrGrammarRules.NEG_SECOND
import co.fallsoft.vipi.immersion.FrGrammarRules.PARADIGM_TARGETS
import co.fallsoft.vipi.immersion.FrGrammarRules.PC_MID_ADVERBS
import co.fallsoft.vipi.immersion.FrGrammarRules.POS_DEFAULT_CARD
import co.fallsoft.vipi.immersion.FrGrammarRules.PREVERB_CLITICS
import co.fallsoft.vipi.immersion.FrGrammarRules.PTCP_ENDINGS
import co.fallsoft.vipi.immersion.FrGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.FrGrammarRules.QUE_CONJ_PREV
import co.fallsoft.vipi.immersion.FrGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.FrGrammarRules.SINGLE_CLITIC_TRIGGERS
import co.fallsoft.vipi.immersion.FrGrammarRules.TU_COLLOQ_BLOCK_PREV
import co.fallsoft.vipi.immersion.FrGrammarRules.TU_COLLOQ_NEXT
import co.fallsoft.vipi.immersion.FrGrammarRules.VERB_LOOKALIKE_HINTS
import co.fallsoft.vipi.immersion.FrGrammarRules.VOWEL_INITIAL_RE
import java.io.File
import java.text.Normalizer
import java.util.Locale
import org.json.JSONObject

/** Offline French (`fr`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class FrGrammarAnalyzer internal constructor(private val support: GrammarDbSupport) :
    GrammarPackEngine {
    constructor(dbFile: File) : this(GrammarDbSupport("fr", dbFile))

    override val lang = "fr"
    override val isRtl = false
    override val attribution =
        "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"

    override val concepts: Map<String, ConceptNode>
        get() = support.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = support.crossLang

    private val paradigmCache =
        GrammarBoundedCache<String, Map<String, String>>(GrammarCatalog.DEFAULT_CACHE_CAPACITY)

    override fun close() {
        try {
            paradigmCache.clear()
        } finally {
            support.close()
        }
    }

    private fun frLex(norm: String): List<GrammarLexRow> =
        support.queryLex(
            """SELECT surf, reading, pos, subpos, lemma, short_gloss, senses, etymology, example_text, register, extra_json, freq_rank, usage_notes
               FROM lexicon WHERE surf_norm = ?
               ORDER BY
                 CASE WHEN short_gloss LIKE 'The name of%' OR short_gloss LIKE 'letter %' THEN 2 ELSE 0 END,
                 CASE WHEN pos IN ('prep','det','pron','conj','part') AND freq_rank <= 600 THEN 0 ELSE 1 END,
                 is_colloquial ASC,
                 freq_rank ASC
               LIMIT 10""",
            arrayOf(norm),
            "fr:$norm",
        )

    private fun frInfl(norm: String): List<GrammarInflRow> = support.getInflByNorm(norm, limit = 16)

    private fun frParadigm(lemma: String): Map<String, String> =
        paradigmCache.getOrPut(lemma) {
            val out = LinkedHashMap<String, String>()
            support.backend
                .rawQuery(
                    "SELECT surf, features FROM inflections WHERE lemma = ? AND pos = 'verb'",
                    arrayOf(lemma),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        val surf = c.getString(0)
                        val feats = c.getString(1)
                        matchParadigmTarget(surf, feats, out)
                    }
                }
            out
        }

    private fun matchParadigmTarget(
        surf: String,
        feats: String,
        out: MutableMap<String, String>,
    ) {
        for ((key, want) in PARADIGM_TARGETS) {
            if (key in out) continue
            val isPtcpMatch =
                key == "participle" &&
                    "V.PTCP" in feats &&
                    "PST" in feats &&
                    "MASC" in feats &&
                    "SG" in feats
            if (feats == want || isPtcpMatch) out[key] = surf
        }
    }

    private fun looksLikeVerb(wordRaw: String): Boolean {
        if (wordRaw.isEmpty()) return false
        val wn = foldFr(wordRaw.trimEnd('\'', '’'))
        if (wn in VERB_LOOKALIKE_HINTS) return true
        val infl = frInfl(wn)
        if (infl.any { it.pos == "verb" && "V.PTCP" !in it.features }) {
            val lex = frLex(wn)
            if (lex.isEmpty() || lex[0].pos == "verb") return true
        }
        return false
    }

    private fun splitFrenchToken(chunk: String, startU16: Int): List<RawPiece> {
        val out = mutableListOf<RawPiece>()
        var rem = chunk
        var curStart = startU16
        while (rem.isNotEmpty()) {
            val normC = foldFr(rem)
            if (normC in KEEP_WHOLE_APOS || normC in KEEP_HYPHEN_COMPOUNDS) {
                out += RawPiece("word", rem, curStart, curStart + rem.length)
                return out
            }
            val mEl = ELISION_PREFIX_RE.find(rem)
            if (mEl != null && mEl.range.first == 0 && rem.length > mEl.range.last + 1) {
                val splitAt = mEl.range.last + 1
                val pref = rem.substring(0, splitAt)
                out += RawPiece("word", pref, curStart, curStart + pref.length)
                curStart += pref.length
                rem = rem.substring(splitAt)
                continue
            }
            if ('-' in rem && rem[0] !in '0'..'9') {
                splitHyphenatedVerb(rem, normC, curStart)?.let {
                    out += it
                    return out
                }
            }
            out += RawPiece("word", rem, curStart, curStart + rem.length)
            return out
        }
        return out
    }

    private fun splitHyphenatedVerb(chunk: String, normC: String, startU16: Int): List<RawPiece>? {
        if (normC in KEEP_HYPHEN_COMPOUNDS) return null
        val mInv = INV_PRON_SUFFIX_RE.matchEntire(chunk)
        if (mInv != null) {
            val stem = mInv.groupValues[1]
            val suf = mInv.groupValues[2]
            val stemN = foldFr(stem)
            val sufLow = foldFr(suf)
            val isDem = stemN in DEM_PRON_STEMS || sufLow == "-ci" || sufLow == "-la"
            if (isDem || looksLikeVerb(stem)) {
                return listOf(
                    RawPiece("word", stem, startU16, startU16 + stem.length),
                    RawPiece("word", suf, startU16 + stem.length, startU16 + chunk.length),
                )
            }
        }
        val mImp = IMP_ENCLITIC_RE.matchEntire(chunk)
        if (mImp != null) {
            val stem = mImp.groupValues[1]
            val midC = mImp.groupValues[2]
            val endC = mImp.groupValues[3]
            if (looksLikeVerb(stem)) {
                val out = mutableListOf<RawPiece>()
                var cur = startU16
                for (piece in listOf(stem, midC, endC)) {
                    if (piece.isEmpty()) continue
                    out += RawPiece("word", piece, cur, cur + piece.length)
                    cur += piece.length
                }
                return out
            }
        }
        return null
    }

    private fun enrichCardsFr(
        initialCards: List<UniversalCard>,
        norm: String,
        lem: String,
        pos: String,
    ): List<UniversalCard> {
        val cards = initialCards.toMutableList()
        val seen = cards.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) {
                if (front) cards.add(0, card) else cards.add(card)
            }
        }
        val ln = foldFr(lem)
        if ((ln == "etre" || ln == "avoir") && (pos == "aux" || pos == "verb")) {
            push("fr:aux:avoir_etre", front = true)
        }
        if (cards.isNotEmpty()) return cards
        push(defaultCardId(norm, pos))
        return cards
    }

    private fun defaultCardId(norm: String, pos: String): String {
        if (norm in NEG_CARD_NORMS) return "fr:neg:ne_pas"
        if (norm == "y") return "fr:clitic:y"
        if (norm == "en" && pos == "pron") return "fr:clitic:en"
        if ((norm == "lui" || norm == "leur") && pos == "pron") return "fr:clitic:lui_leur"
        if (norm in ME_TE_SE_NORMS && pos == "pron") return "fr:clitic:me_te_se"
        if (norm in LE_CLITIC_NORMS && pos == "pron") return "fr:clitic:le"
        if (pos == "verb" || pos == "aux") {
            return if (norm.endsWith("er") || norm.endsWith("ir") || norm.endsWith("re")) {
                "fr:form:NFIN"
            } else "fr:tense:PRS"
        }
        return POS_DEFAULT_CARD[pos] ?: "fr:pos:noun"
    }

    private fun tryAgreedParticiple(
        raw: String,
        low: String,
        norm: String,
        afterAux: Boolean,
    ): GrammarInflRow? {
        if (low.length < 3) return null
        val hasPtcpEnding =
            PTCP_ENDINGS.any { low.endsWith(it) } ||
                (afterAux && (low.endsWith("e") || low.endsWith("s") || low.endsWith("es")))
        if (!hasPtcpEnding) return null
        val cands = mutableListOf<Triple<String, String, String>>()
        if (low.endsWith("es") && low.length >= 4) {
            cands += Triple(low.dropLast(2), norm.dropLast(2), "V.PTCP;PST;FEM;PL")
        }
        if (low.endsWith("e") && !low.endsWith("es")) {
            cands += Triple(low.dropLast(1), norm.dropLast(1), "V.PTCP;PST;FEM;SG")
        }
        if (low.endsWith("s") && !low.endsWith("es")) {
            cands += Triple(low.dropLast(1), norm.dropLast(1), "V.PTCP;PST;MASC;PL")
        }
        for ((baseLow, baseNorm, synFeats) in cands) {
            for (r in frInfl(baseNorm)) {
                if (
                    r.pos == "verb" &&
                        "V.PTCP" in r.features &&
                        "PST" in r.features &&
                        r.surf.lowercase(Locale.ROOT) == baseLow
                ) {
                    return GrammarInflRow(raw, r.lemma, "verb", synFeats)
                }
            }
        }
        return null
    }

    private fun usageNoteFor(norm: String): String =
        frLex(norm).firstOrNull { it.usageNotes.isNotEmpty() }?.usageNotes.orEmpty()

    private fun analyzeWord(raw: String, prevRaw: String, nextRaw: String): UniversalEntry? {
        val rawNfc = Normalizer.normalize(raw, Normalizer.Form.NFC)
        val low = rawNfc.lowercase(Locale.ROOT).replace('’', '\'')
        val norm = foldFr(rawNfc)
        val prevN = foldFr(prevRaw)
        val nextN = foldFr(nextRaw)
        val nextIsVerb = looksLikeVerb(nextRaw)

        if (low.startsWith("-")) return buildInvertedTail(raw, low)
        if (low.endsWith("'") && low.length >= 2) {
            buildElidedProclitic(raw, norm, prevRaw, prevN, nextRaw, nextN, nextIsVerb)?.let {
                return it
            }
        }
        buildContractionOrDes(raw, low, norm)?.let {
            return it
        }
        buildClosedOrAux(raw, low, prevRaw, prevN, nextN, nextIsVerb)?.let {
            return it
        }
        return analyzeLexOrInfl(raw, low, norm, prevN)
            ?: analyzeProductiveFallback(raw, rawNfc, low, norm)
    }

    private fun buildInvertedTail(raw: String, low: String): UniversalEntry {
        val cleanP = low.replace("-t-", "").trimStart('-')
        val hasEuph = low.startsWith("-t-")
        val euphNote =
            if (hasEuph) {
                "Includes euphonic -t- inserted between two vowels in French verb-subject inversion."
            } else {
                "Hyphenated post-verbal pronoun / demonstrative clitic."
            }
        val isAdv = cleanP == "ci" || cleanP == "là" || cleanP == "la"
        val pLem = if (cleanP == "là" || cleanP == "la") "là" else cleanP
        val pPos = if (isAdv) "adv" else "pron"
        val cid =
            when {
                cleanP == "y" -> "fr:clitic:y"
                cleanP == "en" -> "fr:clitic:en"
                isAdv -> "fr:pos:adv"
                else -> "fr:pron:subj_tonic"
            }
        val cl = listOfNotNull(support.cards[cid])
        val gl = INV_GLOSS_MAP[cleanP] ?: cleanP
        val morphs =
            if (hasEuph) {
                listOf(MorphemePiece("t", "euphonic", "linker"), MorphemePiece(cleanP, gl, pPos))
            } else {
                listOf(MorphemePiece(cleanP, gl, pPos))
            }
        return UniversalEntry(
            surface = raw,
            reading = "",
            shortGloss = gl,
            senses = listOf(euphNote),
            lemma = pLem,
            pos = pPos,
            subpos = if (isAdv) "dem" else "inversion",
            morphemes = morphs,
            features = if (isAdv) emptyMap() else mapOf("inversion" to "yes"),
            paradigm = emptyMap(),
            chars = emptyList(),
            extraNote = euphNote,
            cards = cl,
            conceptIds =
                support.collectConcepts(
                    pPos,
                    cl,
                    if (isAdv) emptyList() else listOf("core:clitic", "core:question"),
                ),
        )
    }

    private fun buildElidedProclitic(
        raw: String,
        norm: String,
        prevRaw: String,
        prevN: String,
        nextRaw: String,
        nextN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry? {
        val stemE = norm.dropLast(1)
        if (stemE in ELIDED_SUB_MAP) return buildElidedSub(raw, stemE)
        if (stemE == "l") return buildElidedL(raw, nextIsVerb)
        if (stemE == "d") return buildElidedD(raw, prevN, nextN)
        if (stemE == "qu") return buildElidedQu(raw, prevRaw, prevN)
        if (stemE == "j") return buildElidedJ(raw, nextRaw)
        if (stemE == "s") return buildElidedS(raw, nextN)
        if (stemE == "t") return buildElidedT(raw, prevN, nextN)
        val staticSpec = ELIDED_STATIC_MAP[stemE] ?: return null
        val cl = listOfNotNull(support.cards[staticSpec.cardId])
        return UniversalEntry(
            surface = raw,
            reading = staticSpec.reading,
            shortGloss = staticSpec.gloss,
            senses = listOf(staticSpec.sense),
            lemma = staticSpec.lemma,
            pos = staticSpec.pos,
            subpos = staticSpec.subpos,
            morphemes = listOf(MorphemePiece(raw, staticSpec.morphGloss, staticSpec.morphRole)),
            features = staticSpec.features,
            paradigm = emptyMap(),
            chars = emptyList(),
            extraNote = staticSpec.note,
            cards = cl,
            conceptIds =
                support.collectConcepts(staticSpec.conceptPos, cl, staticSpec.extraConcepts),
        )
    }

    private fun buildElidedL(raw: String, nextIsVerb: Boolean): UniversalEntry {
        if (nextIsVerb) {
            val cl = listOfNotNull(support.cards["fr:clitic:le"])
            return UniversalEntry(
                raw,
                "/l/",
                "it / him / her",
                listOf("elided 3rd-person direct-object clitic le/la before vowel-initial verb"),
                "le",
                "pron",
                "elided clitic",
                listOf(MorphemePiece(raw, "it/him/her", "clitic")),
                mapOf("per" to "3", "num" to "sg", "elided" to "yes"),
                emptyMap(),
                emptyList(),
                "Elided object clitic le/la before a vowel or mute h.",
                cl,
                support.collectConcepts(
                    "pron",
                    cl,
                    listOf("fr:elision_liaison", "fr:clitic_order"),
                ),
            )
        }
        val cl = listOfNotNull(support.cards["fr:elision:art"])
        return UniversalEntry(
            raw,
            "/l/",
            "the",
            listOf("elided definite article le/la before a vowel or mute h"),
            "le",
            "det",
            "elided art.",
            listOf(MorphemePiece(raw, "the", "det")),
            mapOf("num" to "sg", "elided" to "yes"),
            emptyMap(),
            emptyList(),
            "Elided definite article (le or la) before a vowel or mute h.",
            cl,
            support.collectConcepts("det", cl, listOf("fr:elision_liaison", "core:definite")),
        )
    }

    private fun buildElidedD(raw: String, prevN: String, nextN: String): UniversalEntry {
        val isIndef = prevN in ELIDED_D_NEG_PREV || nextN in ELIDED_D_ADJ_NEXT
        val cl = listOfNotNull(support.cards["fr:elision:de"])
        return UniversalEntry(
            raw,
            "/d/",
            if (isIndef) "any / some" else "of / from",
            listOf(
                "elided de before vowel or mute h (reduced partitive/indefinite or preposition)"
            ),
            if (nextN == "autres") "un" else "de",
            if (isIndef) "det" else "prep",
            "elided",
            listOf(MorphemePiece(raw, "of/from", "prep")),
            mapOf("elided" to "yes"),
            emptyMap(),
            emptyList(),
            "Elided form of de before a vowel or mute h.",
            cl,
            support.collectConcepts(
                "prep",
                cl,
                listOf("fr:elision_liaison", "fr:partitive_article"),
            ),
        )
    }

    private fun buildElidedQu(raw: String, prevRaw: String, prevN: String): UniversalEntry {
        val isRel = prevN.isNotEmpty() && !looksLikeVerb(prevRaw) && prevN !in QUE_CONJ_PREV
        val cl = listOfNotNull(support.cards["fr:elision:que"])
        return UniversalEntry(
            raw,
            "/k/",
            "that / whom / what",
            listOf("elided que before vowel-initial word"),
            "que",
            if (isRel) "pron" else "conj_sub",
            "elided",
            listOf(MorphemePiece(raw, "that/which", "conj")),
            mapOf("elided" to "yes"),
            emptyMap(),
            emptyList(),
            "que elides to qu’ before any vowel (whereas subject qui never elides!).",
            cl,
            support.collectConcepts("conj", cl, listOf("fr:elision_liaison")),
        )
    }

    private fun buildElidedJ(raw: String, nextRaw: String): UniversalEntry {
        val cl = listOfNotNull(support.cards["fr:elision:je"])
        val colloqCons = nextRaw.isNotEmpty() && !VOWEL_INITIAL_RE.containsMatchIn(nextRaw)
        return UniversalEntry(
            raw,
            "/ʒ/",
            "I",
            listOf("elided 1st-person singular subject pronoun je"),
            "je",
            "pron",
            if (colloqCons) "spoken elision" else "1sg subj",
            listOf(MorphemePiece(raw, "I", "pron")),
            mapOf("per" to "1", "num" to "sg", "elided" to "yes"),
            emptyMap(),
            emptyList(),
            if (colloqCons) "Spoken French schwa-drop before a consonant (j’suis / j’sais)."
            else "je obligatorily elides to j’ before a vowel or mute h.",
            cl,
            support.collectConcepts("pron", cl, listOf("fr:elision_liaison")),
        )
    }

    private fun buildElidedS(raw: String, nextN: String): UniversalEntry {
        if (nextN == "il" || nextN == "ils") {
            val cl = listOfNotNull(support.cards["fr:elision:si"])
            return UniversalEntry(
                raw,
                "/s/",
                "if",
                listOf("elided conditional si before il / ils"),
                "si",
                "conj_sub",
                "elided if",
                listOf(MorphemePiece(raw, "if", "conj")),
                mapOf("elided" to "yes"),
                emptyMap(),
                emptyList(),
                "si (‘if’) elides ONLY before il and ils (never before elle or on!).",
                cl,
                support.collectConcepts(
                    "conj",
                    cl,
                    listOf("fr:elision_liaison", "core:conditional"),
                ),
            )
        }
        val cl = listOfNotNull(support.cards["fr:clitic:me_te_se"])
        return UniversalEntry(
            raw,
            "/s/",
            "oneself / each other",
            listOf("elided 3rd-person reflexive clitic se before vowel/mute h"),
            "se",
            "pron",
            "refl clitic",
            listOf(MorphemePiece(raw, "self", "clitic")),
            mapOf("per" to "3", "refl" to "yes", "elided" to "yes"),
            emptyMap(),
            emptyList(),
            "Reflexive clitic se elided before a vowel or mute h.",
            cl,
            support.collectConcepts("pron", cl, listOf("fr:clitic_order", "core:reflexive")),
        )
    }

    private fun buildElidedT(raw: String, prevN: String, nextN: String): UniversalEntry {
        val isColloqTu = nextN in TU_COLLOQ_NEXT && prevN !in TU_COLLOQ_BLOCK_PREV
        if (isColloqTu) {
            val cl = listOfNotNull(support.cards["fr:elision:tu_colloq"])
            return UniversalEntry(
                raw,
                "/t/",
                "you (tu)",
                listOf(
                    "colloquial spoken elision of subject pronoun tu before a vowel (t’as / t’es)"
                ),
                "tu",
                "pron",
                "spoken tu",
                listOf(MorphemePiece(raw, "you (tu)", "pron")),
                mapOf("per" to "2", "num" to "sg", "register" to "colloquial"),
                emptyMap(),
                emptyList(),
                "Spoken & texted French elides subject tu before vowels (standard writing: tu as / tu es).",
                cl,
                support.collectConcepts("pron", cl, listOf("fr:tu_vs_vous", "fr:elision_liaison")),
            )
        }
        val cl = listOfNotNull(support.cards["fr:clitic:me_te_se"])
        return UniversalEntry(
            raw,
            "/t/",
            "you / to you",
            listOf("elided 2nd-person singular object/reflexive clitic te"),
            "te",
            "pron",
            "2sg clitic",
            listOf(MorphemePiece(raw, "you", "clitic")),
            mapOf("per" to "2", "num" to "sg", "elided" to "yes"),
            emptyMap(),
            emptyList(),
            "Informal object/reflexive clitic te elided before a vowel or mute h.",
            cl,
            support.collectConcepts("pron", cl, listOf("fr:clitic_order", "fr:tu_vs_vous")),
        )
    }

    private fun buildElidedSub(raw: String, stemE: String): UniversalEntry {
        val glE = ELIDED_SUB_MAP[stemE] ?: stemE
        val fullLem = if (stemE == "jusqu") "jusqu'" else "${stemE}e"
        val pOut = if (stemE == "jusqu") "prep" else "conj_sub"
        val cl = listOfNotNull(support.cards["fr:elision:sub"])
        return UniversalEntry(
            raw,
            "",
            glE,
            listOf("elided form of ${stemE}e before vowel"),
            fullLem,
            pOut,
            "elided",
            listOf(MorphemePiece(raw, glE, pOut)),
            mapOf("elided" to "yes"),
            emptyMap(),
            emptyList(),
            "${stemE}e elides its final -e before vowel-initial words.",
            cl,
            support.collectConcepts(pOut, cl, listOf("fr:elision_liaison")),
        )
    }

    private fun buildContractionOrDes(raw: String, low: String, norm: String): UniversalEntry? {
        if (low != "dû") {
            CONTR_FR[norm]?.let { c ->
                val cl = listOfNotNull(support.cards[c.cardId])
                return UniversalEntry(
                    raw,
                    "",
                    c.gloss.substringBefore(" ("),
                    listOf("mandatory contraction of ${c.p1} + ${c.p2} (${c.gloss})"),
                    "${c.p1} + ${c.p2}",
                    "contraction",
                    "",
                    listOf(
                        MorphemePiece(c.p1, if (c.p1 == "à") "to/at" else "of/from", "prep"),
                        MorphemePiece(c.p2, "the", "det"),
                    ),
                    c.features,
                    emptyMap(),
                    emptyList(),
                    "Fused ${c.p1} + ${c.p2} (also partitive ‘some’ for du).",
                    cl,
                    support.collectConcepts(
                        "prep",
                        cl,
                        listOf(
                            "core:clitic",
                            if (c.p1 == "de") "fr:partitive_article" else "core:definite",
                        ),
                    ),
                )
            }
        }
        if (low == "des") {
            val cl = listOfNotNull(support.cards["fr:contr:du"])
            return UniversalEntry(
                raw,
                "/de/",
                "some / of the",
                listOf("plural indefinite article (‘some’) or contraction of de + les (‘of the’)"),
                "un",
                "det",
                "pl art. / de+les",
                listOf(
                    MorphemePiece("de", "of/some", "prep"),
                    MorphemePiece("les", "the (pl.)", "det"),
                ),
                mapOf("num" to "pl"),
                emptyMap(),
                emptyList(),
                "Plural of un/une (‘some’), or fused de + les (‘of the’). Drops to de after negation!",
                cl,
                support.collectConcepts("det", cl, listOf("fr:partitive_article", "core:plural")),
            )
        }
        return null
    }

    private fun buildClosedOrAux(
        raw: String,
        low: String,
        prevRaw: String,
        prevN: String,
        nextN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry? {
        if (low == "le" || low == "la" || low == "les") {
            return buildLeLaLes(raw, low, prevN, nextIsVerb)
        }
        if (low == "ce" || low == "en" || low == "leur" || low == "que") {
            return buildAmbiguousClosed(raw, low, prevRaw, prevN, nextN, nextIsVerb)
        }
        if (low in ETRE_FORMS && !(low == "est" && prevN in EST_COMPASS_PREV)) {
            return buildAuxEntry(raw, low, "être", ETRE_FORMS[low]!!)
        }
        if (low in AVOIR_FORMS) {
            return buildAuxEntry(raw, low, "avoir", AVOIR_FORMS[low]!!)
        }
        CLOSED_EXACT[low]?.let { spec ->
            val cl = enrichCardsFr(emptyList(), low, spec.lemma, spec.pos)
            val unote = usageNoteFor(foldFr(spec.lemma))
            val extraC =
                if (low == "tu" || low == "vous" || low == "on") listOf("fr:tu_vs_vous")
                else emptyList()
            val fd =
                when (spec.subpos) {
                    "m",
                    "f" -> mapOf("gen" to spec.subpos)
                    "pl" -> mapOf("num" to "pl")
                    else -> emptyMap()
                }
            return UniversalEntry(
                raw,
                "",
                spec.gloss,
                listOf("${spec.gloss} (${spec.lemma})"),
                spec.lemma,
                spec.pos,
                spec.subpos,
                listOf(MorphemePiece(raw, spec.gloss, spec.pos)),
                fd,
                emptyMap(),
                emptyList(),
                unote,
                cl,
                support.collectConcepts(spec.pos, cl, extraC),
                wiktUsageNotes = unote,
            )
        }
        return null
    }

    private fun buildLeLaLes(
        raw: String,
        low: String,
        prevN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry {
        val genMap =
            when (low) {
                "la" -> mapOf("gen" to "f")
                "le" -> mapOf("gen" to "m")
                else -> emptyMap()
            }
        val numVal = if (low == "les") "pl" else "sg"
        if (nextIsVerb && prevN !in LE_PREP_PREV) {
            val cl = listOfNotNull(support.cards["fr:clitic:le"])
            val gloss = if (low == "les") "them" else if (low == "la") "her / it" else "him / it"
            return UniversalEntry(
                raw,
                "",
                gloss,
                listOf("3rd-person direct-object clitic pronoun before verb"),
                "le",
                "pron",
                "obj clitic",
                listOf(MorphemePiece(raw, if (low == "les") "them" else "it/him/her", "clitic")),
                mapOf("per" to "3", "num" to numVal) + genMap,
                emptyMap(),
                emptyList(),
                "Stands before a verb as a direct-object clitic (unlike definite article le/la/les before a noun!).",
                cl,
                support.collectConcepts("pron", cl, listOf("fr:clitic_order")),
            )
        }
        val cl = listOfNotNull(support.cards["fr:det:core"])
        return UniversalEntry(
            raw,
            "",
            "the",
            listOf("definite article agreeing in gender and number with its noun"),
            "le",
            "det",
            if (low == "les") "pl" else if (low == "la") "f" else "m",
            listOf(MorphemePiece(raw, "the", "det")),
            mapOf("num" to numVal) + genMap,
            emptyMap(),
            emptyList(),
            "",
            cl,
            support.collectConcepts("det", cl, listOf("core:definite")),
        )
    }

    private fun buildAmbiguousClosed(
        raw: String,
        low: String,
        prevRaw: String,
        prevN: String,
        nextN: String,
        nextIsVerb: Boolean,
    ): UniversalEntry =
        when (low) {
            "ce" -> buildCeEntry(raw, nextN)
            "en" -> buildEnEntry(raw, nextN, nextIsVerb)
            "leur" -> buildLeurEntry(raw, nextIsVerb)
            else -> buildQueEntry(raw, prevRaw, prevN)
        }

    private fun buildCeEntry(raw: String, nextN: String): UniversalEntry {
        val isPron = nextN in CE_PRON_NEXT
        val cp = if (isPron) "pron" else "det"
        val cl = enrichCardsFr(emptyList(), "ce", "ce", cp)
        return UniversalEntry(
            raw,
            "/sə/",
            if (isPron) "it / that" else "this / that (m.)",
            listOf(
                if (isPron) "demonstrative pronoun (‘it/that’)"
                else "masculine singular demonstrative determiner (‘this/that’)"
            ),
            "ce",
            cp,
            "dem",
            listOf(MorphemePiece(raw, "this/that", cp)),
            if (isPron) emptyMap() else mapOf("gen" to "m", "num" to "sg"),
            emptyMap(),
            emptyList(),
            "",
            cl,
            support.collectConcepts(cp, cl),
        )
    }

    private fun buildEnEntry(raw: String, nextN: String, nextIsVerb: Boolean): UniversalEntry {
        val isClitic = nextIsVerb && !nextN.endsWith("ant")
        val ep = if (isClitic) "pron" else "prep"
        val cl = enrichCardsFr(emptyList(), "en", "en", ep)
        val unote = usageNoteFor("en")
        return UniversalEntry(
            raw,
            "/ɑ̃/",
            if (isClitic) "some / of it" else "in / by / while",
            listOf(
                if (isClitic) "partitive/ablative clitic pronoun replacing de + noun"
                else "preposition (‘in / to / made of’) or gérondif marker (en + -ant)"
            ),
            "en",
            ep,
            if (isClitic) "clitic" else "",
            listOf(MorphemePiece(raw, if (isClitic) "some/of it" else "in/by", ep)),
            emptyMap(),
            emptyMap(),
            emptyList(),
            unote,
            cl,
            support.collectConcepts(
                ep,
                cl,
                if (isClitic) listOf("fr:clitic_order") else emptyList(),
            ),
            wiktUsageNotes = unote,
        )
    }

    private fun buildLeurEntry(raw: String, nextIsVerb: Boolean): UniversalEntry {
        val lp = if (nextIsVerb) "pron" else "det"
        val cl = enrichCardsFr(emptyList(), "leur", "leur", lp)
        return UniversalEntry(
            raw,
            "/lœʁ/",
            if (lp == "pron") "to them" else "their (sg.)",
            listOf(
                if (lp == "pron")
                    "3rd-person plural indirect-object clitic (‘to them’ — never takes -s!)"
                else "possessive determiner (‘their’ before a singular noun)"
            ),
            "leur",
            lp,
            if (lp == "pron") "ind. clitic" else "poss.",
            listOf(MorphemePiece(raw, if (lp == "pron") "to them" else "their", lp)),
            mapOf("per" to "3", "num" to if (lp == "pron") "pl" else "sg"),
            emptyMap(),
            emptyList(),
            "",
            cl,
            support.collectConcepts(
                lp,
                cl,
                if (lp == "pron") listOf("fr:clitic_order") else emptyList(),
            ),
        )
    }

    private fun buildQueEntry(raw: String, prevRaw: String, prevN: String): UniversalEntry {
        val isRel =
            prevN.isNotEmpty() &&
                !looksLikeVerb(prevRaw) &&
                prevN !in QUE_CONJ_PREV &&
                prevN != "ne"
        val qp = if (isRel) "pron" else "conj_sub"
        val cl = listOfNotNull(support.cards["fr:conj:core"])
        return UniversalEntry(
            raw,
            "/kə/",
            if (isRel) "whom / which" else "that / than / only",
            listOf(
                if (isRel) "relative pronoun (direct object)"
                else "subordinating conjunction (‘that / than’) or restrictive ne … que (‘only’)"
            ),
            "que",
            qp,
            "",
            listOf(MorphemePiece(raw, "that/which", qp)),
            emptyMap(),
            emptyMap(),
            emptyList(),
            "",
            cl,
            support.collectConcepts(
                qp,
                cl,
                if (isRel) listOf("core:relative_clause") else emptyList(),
            ),
        )
    }

    private fun buildAuxEntry(
        raw: String,
        low: String,
        lemma: String,
        spec: AuxFormSpec,
    ): UniversalEntry {
        val fd = spec.features
        val secondCid =
            when {
                fd["mood"] == "subj" -> "fr:mood:SBJV"
                fd["tense"] == "impf" -> "fr:tense:IPFV"
                fd["tense"] == "fut" -> "fr:tense:FUT"
                fd["form"] == "ptcp" && lemma == "être" -> "fr:form:PTCP"
                else -> "fr:tense:PRS"
            }
        val cl = listOf("fr:aux:avoir_etre", secondCid).mapNotNull { support.cards[it] }
        val unote = usageNoteFor(foldFr(lemma))
        val isEtre = lemma == "être"
        val shortGloss =
            if (isEtre) {
                when {
                    low == "été" -> "been"
                    "impf" in spec.subpos || "past" in spec.subpos -> "was"
                    "fut" in spec.subpos -> "will be"
                    else -> "is / are"
                }
            } else {
                if ("impf" in spec.subpos || low == "eu") "had" else "has / have"
            }
        val engVerb = if (isEtre) "be" else "have"
        return UniversalEntry(
            raw,
            "",
            shortGloss,
            listOf("$lemma (‘to $engVerb’) — ${spec.subpos}"),
            lemma,
            "aux",
            spec.subpos,
            listOf(MorphemePiece(raw, "$engVerb (${spec.subpos})", "aux")),
            fd,
            frParadigm(lemma),
            emptyList(),
            unote,
            cl,
            support.collectConcepts("verb", cl, listOf("fr:passe_compose_aux")),
            wiktUsageNotes = unote,
        )
    }

    private fun analyzeLexOrInfl(
        raw: String,
        low: String,
        norm: String,
        prevN: String,
    ): UniversalEntry? {
        val afterDet = prevN in DET_PREV
        val afterAux = prevN in AUX_PREV
        val bestLex = pickBestFrLex(norm, low)
        val bestInfl = pickBestFrInfl(raw, low, norm, afterDet, afterAux)
        if (
            bestInfl != null && shouldPreferFrInfl(raw, low, bestLex, bestInfl, afterDet, afterAux)
        ) {
            return buildInflEntry(raw, norm, bestInfl)
        }
        return bestLex?.let { buildLexEntry(raw, low, norm, it, bestInfl) }
    }

    private fun pickBestFrLex(norm: String, low: String): GrammarLexRow? =
        frLex(norm)
            .sortedWith(
                compareBy({ if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 }, { it.freqRank })
            )
            .firstOrNull()

    private fun pickBestFrInfl(
        raw: String,
        low: String,
        norm: String,
        afterDet: Boolean,
        afterAux: Boolean,
    ): GrammarInflRow? {
        val inflAll = frInfl(norm)
        var best =
            inflAll
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { if (it.pos == "verb") 0 else 1 },
                        { if (isPreferredFrMood(it.features)) 0 else 1 },
                    )
                )
                .firstOrNull()
        if (best == null || (afterAux && "V.PTCP" !in best.features)) {
            val ag = tryAgreedParticiple(raw, low, norm, afterAux)
            if (ag != null && (afterAux || !afterDet)) best = ag
        }
        if (afterDet && best?.pos == "verb" && !afterAux) {
            inflAll
                .firstOrNull {
                    (it.pos == "noun" || it.pos == "adj") && it.surf.lowercase(Locale.ROOT) == low
                }
                ?.let { best = it }
        }
        return best
    }

    private fun isPreferredFrMood(feats: String): Boolean =
        "IND" in feats || "NFIN" in feats || "V.PTCP" in feats

    private fun shouldPreferFrInfl(
        raw: String,
        low: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
        afterDet: Boolean,
        afterAux: Boolean,
    ): Boolean {
        val preferLexNom =
            afterDet &&
                bestLex != null &&
                (bestLex.pos == "noun" || bestLex.pos == "adj") &&
                bestLex.surf.lowercase(Locale.ROOT) == low
        val inflAccOk = bestInfl.surf.lowercase(Locale.ROOT) == low || foldFr(raw) == low
        if (!inflAccOk || preferLexNom) return false
        if (bestLex == null) return true
        val lexAccMiss = foldFr(raw) != low && bestLex.surf.lowercase(Locale.ROOT) != low
        return lexAccMiss ||
            (afterAux && "V.PTCP" in bestInfl.features) ||
            bestLex.pos !in CLOSED_LEX_POS
    }

    private fun buildInflEntry(raw: String, norm: String, infl: GrammarInflRow): UniversalEntry {
        val lemRows = frLex(foldFr(infl.lemma))
        val base = lemRows.firstOrNull { it.pos == infl.pos } ?: lemRows.firstOrNull()
        val short = base?.shortGloss ?: infl.lemma
        val senses =
            base?.senses?.split(" | ")?.filter(String::isNotEmpty)?.take(3) ?: listOf(infl.lemma)
        val ipa =
            if (
                base != null && infl.surf.lowercase(Locale.ROOT) == base.surf.lowercase(Locale.ROOT)
            ) {
                base.reading
            } else ""
        val unote = base?.usageNotes.orEmpty()
        val (fDict, fCards, fLbl) = humanFrFeats(infl.features)
        val cards =
            enrichCardsFr(fCards.mapNotNull { support.cards[it] }, norm, infl.lemma, infl.pos)
        val extraC =
            when {
                fDict["form"] == "ptcp" -> listOf("fr:passe_compose_aux")
                infl.pos == "verb" -> listOf("core:verb_conjugation")
                else -> emptyList()
            }
        return UniversalEntry(
            raw,
            ipa,
            short,
            senses,
            infl.lemma,
            infl.pos,
            fLbl,
            listOf(
                MorphemePiece(raw, if (fLbl.isNotEmpty()) "$short ($fLbl)" else short, infl.pos)
            ),
            fDict,
            if (infl.pos == "verb") frParadigm(infl.lemma) else emptyMap(),
            emptyList(),
            unote.ifEmpty { base?.etymo.orEmpty() },
            cards,
            support.collectConcepts(infl.pos, cards, extraC),
            wiktUsageNotes = unote,
            wiktEtymology = base?.etymo.orEmpty(),
        )
    }

    private fun buildLexEntry(
        raw: String,
        low: String,
        norm: String,
        lex: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        var fDict: Map<String, String> =
            if (lex.subpos == "m" || lex.subpos == "f") mapOf("gen" to lex.subpos) else emptyMap()
        var fLbl = lex.subpos
        val initCards = mutableListOf<UniversalCard>()
        if (lex.pos == "verb" && bestInfl != null && bestInfl.surf.lowercase(Locale.ROOT) == low) {
            val (fd, fCards, lbl) = humanFrFeats(bestInfl.features)
            fDict = fd
            fLbl = lbl
            fCards.mapNotNullTo(initCards) { support.cards[it] }
        }
        val cards = enrichCardsFr(initCards, norm, lex.lemma, lex.pos)
        return UniversalEntry(
            raw,
            lex.reading,
            lex.shortGloss,
            lex.senses.split(" | ").filter(String::isNotEmpty).take(3),
            lex.lemma,
            lex.pos,
            fLbl,
            listOf(MorphemePiece(raw, lex.shortGloss, lex.pos)),
            fDict,
            if (lex.pos == "verb") frParadigm(lex.lemma) else emptyMap(),
            emptyList(),
            lex.preferredNote,
            cards,
            support.collectConcepts(lex.pos, cards),
            wiktUsageNotes = lex.usageNotes,
            wiktExample = lex.example,
            wiktEtymology = lex.etymo,
            registerTag = lex.register,
        )
    }

    private fun analyzeProductiveFallback(
        raw: String,
        rawNfc: String,
        low: String,
        norm: String,
    ): UniversalEntry? {
        if (norm.length >= 6 && norm.endsWith("ment") && rawNfc.length > 4) {
            val cands =
                listOfNotNull(
                    norm.dropLast(4),
                    if (norm.endsWith("ement")) norm.dropLast(5) else null,
                )
            for (adjCand in cands) {
                if (adjCand.length < 3) continue
                val b = frLex(adjCand).firstOrNull { it.pos == "adj" } ?: continue
                val ac = enrichCardsFr(emptyList(), norm, low, "adv")
                return UniversalEntry(
                    raw,
                    "",
                    "${b.shortGloss} (-ly)".take(18),
                    listOf("manner adverb formed from ${b.lemma} (${b.shortGloss}) + -ment"),
                    low,
                    "adv",
                    "-ment",
                    listOf(
                        MorphemePiece(rawNfc.dropLast(4), b.shortGloss, "adj"),
                        MorphemePiece("ment", "-ly", "suffix"),
                    ),
                    emptyMap(),
                    emptyMap(),
                    emptyList(),
                    "French adverb formed from ${b.lemma} + -ment.",
                    ac,
                    support.collectConcepts("adv", ac),
                )
            }
        }
        if (norm.length >= 4) {
            tryPluralOrFemFallback(raw, norm)?.let {
                return it
            }
        }
        if (rawNfc.isNotEmpty() && rawNfc[0].isUpperCase()) {
            val pc = listOfNotNull(support.cards["fr:pos:propn_num"])
            val short = rawNfc.take(18)
            return UniversalEntry(
                raw,
                "",
                short,
                listOf("proper name ($raw)"),
                raw,
                "propn",
                "name",
                listOf(MorphemePiece(raw, short, "propn")),
                emptyMap(),
                emptyMap(),
                emptyList(),
                "",
                pc,
                support.collectConcepts("propn", pc),
            )
        }
        return null
    }

    private fun tryPluralOrFemFallback(raw: String, norm: String): UniversalEntry? {
        val cands = mutableListOf<Triple<String, Map<String, String>, String>>()
        if (norm.endsWith("aux")) {
            cands +=
                Triple(norm.dropLast(3) + "al", mapOf("num" to "pl", "gen" to "m"), "pl (-aux→-al)")
        }
        if (norm.endsWith("s") || norm.endsWith("x")) {
            cands += Triple(norm.dropLast(1), mapOf("num" to "pl"), "pl")
            if (norm.endsWith("es")) {
                cands += Triple(norm.dropLast(2), mapOf("num" to "pl", "gen" to "f"), "f.pl")
            }
        } else if (norm.endsWith("e")) {
            cands += Triple(norm.dropLast(1), mapOf("gen" to "f"), "f")
        }
        for ((st, fd, slbl) in cands) {
            if (st.length < 3) continue
            val b = frLex(st).firstOrNull { it.pos == "noun" || it.pos == "adj" } ?: continue
            val pc = enrichCardsFr(emptyList(), norm, b.lemma, b.pos)
            return UniversalEntry(
                raw,
                "",
                b.shortGloss,
                b.senses.split(" | ").filter(String::isNotEmpty).take(3),
                b.lemma,
                b.pos,
                slbl,
                listOf(MorphemePiece(raw, "${b.shortGloss} ($slbl)", b.pos)),
                fd,
                emptyMap(),
                emptyList(),
                "Inflected form ($slbl) of ${b.lemma}.",
                pc,
                support.collectConcepts(
                    b.pos,
                    pc,
                    if ("num" in fd) listOf("core:plural") else listOf("core:gender"),
                ),
            )
        }
        return null
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces = collectRawPieces(text)
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        val wordPieceIdxs = rawPieces.mapIndexedNotNull { i, p ->
            if (p.kind == "word" || p.kind == "num_tok") i else null
        }
        val pieceToWordOrd = wordPieceIdxs.withIndex().associate { it.value to it.index }

        for ((pi, piece) in rawPieces.withIndex()) {
            if (piece.kind == "protected" || piece.kind == "punct" || piece.kind == "other") {
                tokens += UniversalToken(piece.kind, piece.raw, piece.startU16, piece.endU16)
                continue
            }
            if (piece.kind == "num_tok") {
                tokens += buildNumberToken(piece)
                continue
            }
            val wOrd = pieceToWordOrd.getValue(pi)
            val prevW = if (wOrd > 0) rawPieces[wordPieceIdxs[wOrd - 1]].raw else ""
            val nextW =
                if (wOrd + 1 < wordPieceIdxs.size) rawPieces[wordPieceIdxs[wOrd + 1]].raw else ""
            tokens += analyzePieceToken(piece, prevW, nextW, regFlags)
        }

        val wordIdxs = tokens.mapIndexedNotNull { i, t -> if (t.kind == "word") i else null }
        val tokJoined = wordIdxs.joinToString(" ") { foldFr(tokens[it].raw) }
        val paddedTok = " $tokJoined "
        val compactTok = " ${tokJoined.replace("' ", "'")} "
        val phrases =
            support.phrases
                .filter { " ${it.pattern} " in paddedTok || " ${it.pattern} " in compactTok }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }

        val (constructions, regStatus) =
            detectConstructionsAndRegister(tokens, wordIdxs, paddedTok, compactTok, regFlags)
        return UniversalMessage(
            lang = "fr",
            isRtl = false,
            input = text,
            registerStatus = regStatus,
            registerFlags = regFlags,
            phrases = phrases,
            constructions = constructions,
            conceptOccurrences = GrammarDbSupport.buildOcc(tokens),
            tokens = tokens,
        )
    }

    private fun collectRawPieces(text: String): List<RawPiece> {
        val rawPieces = mutableListOf<RawPiece>()
        for ((isProt, seg, basePos) in GrammarDbSupport.splitProtected(text)) {
            if (isProt) {
                rawPieces += RawPiece("protected", seg, basePos, basePos + seg.length)
                continue
            }
            for (m in RAW_CHUNK_RE.findAll(seg)) {
                val v = m.value
                if (v.isBlank()) continue
                val st = basePos + m.range.first
                val en = st + v.length
                when {
                    PUNCT_RE.matches(v) -> rawPieces += RawPiece("punct", v, st, en)
                    FR_LETTER_RE.containsMatchIn(v) -> rawPieces += splitFrenchToken(v, st)
                    v.all { it in '0'..'9' } -> rawPieces += RawPiece("num_tok", v, st, en)
                    else -> rawPieces += RawPiece("other", v, st, en)
                }
            }
        }
        return rawPieces
    }

    private fun buildNumberToken(piece: RawPiece): UniversalToken {
        val nc = listOfNotNull(support.cards["fr:pos:propn_num"])
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startU16,
            endUtf16 = piece.endU16,
            resolved = true,
            primary =
                UniversalEntry(
                    piece.raw,
                    "",
                    piece.raw,
                    listOf("number ${piece.raw}"),
                    piece.raw,
                    "num",
                    "digits",
                    listOf(MorphemePiece(piece.raw, piece.raw, "num")),
                    emptyMap(),
                    emptyMap(),
                    emptyList(),
                    "",
                    nc,
                    support.collectConcepts("num", nc),
                ),
        )
    }

    private fun analyzePieceToken(
        piece: RawPiece,
        prevW: String,
        nextW: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldFr(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        var prim = analyzeWord(piece.raw, prevW, nextW)
        if (prim == null && rm != null) {
            val rc = listOfNotNull(support.cards["fr:pos:adv"])
            prim =
                UniversalEntry(
                    piece.raw,
                    "",
                    rm.stdEquiv.take(18),
                    listOf(rm.note),
                    rm.stdEquiv,
                    "intj",
                    rm.variety.lowercase(Locale.ROOT),
                    listOf(MorphemePiece(piece.raw, rm.stdEquiv.take(18), "slang")),
                    mapOf("register" to rm.variety.lowercase(Locale.ROOT)),
                    emptyMap(),
                    emptyList(),
                    rm.note,
                    rc,
                    listOf("core:register", "core:discourse_marker"),
                )
        }
        val cNotes = mutableListOf<String>()
        if (rm != null) cNotes += rm.note
        val lowV =
            Normalizer.normalize(piece.raw, Normalizer.Form.NFC)
                .lowercase(Locale.ROOT)
                .replace('’', '\'')
        val liaison = LIAISON_TRIGGERS[lowV]
        if (
            liaison != null &&
                nextW.isNotEmpty() &&
                VOWEL_INITIAL_RE.containsMatchIn(nextW) &&
                !isHAspire(nextW)
        ) {
            val lNote = "Liaison: ${piece.raw}‿$nextW links across the word boundary as $liaison."
            cNotes += lNote
            if (prim != null) {
                val merged =
                    if (prim.extraNote.isNotEmpty()) "$lNote ${prim.extraNote}".trim() else lNote
                prim = prim.copy(extraNote = merged)
            }
        }
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startU16,
            endUtf16 = piece.endU16,
            resolved = prim != null,
            chatNotes = cNotes,
            primary = prim,
        )
    }

    private fun isHAspire(nextW: String): Boolean {
        val nextNorm = foldFr(nextW)
        if (nextNorm in H_ASPIRE_NORMS) return true
        val nxtLex = frLex(nextNorm).firstOrNull() ?: return false
        return nxtLex.extraJson.startsWith("{") &&
            JSONObject(nxtLex.extraJson).optBoolean("h_asp", false)
    }

    private fun detectConstructionsAndRegister(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        paddedTok: String,
        compactTok: String,
        regFlags: List<UniversalRegisterFlag>,
    ): Pair<List<ClauseBracket>, String> {
        val constrs = mutableListOf<ClauseBracket>()
        detectNegationBrackets(tokens, wordIdxs, constrs)
        detectCompoundPast(tokens, wordIdxs, constrs)
        detectCliticChain(tokens, wordIdxs, constrs)
        detectSubjunctiveTrigger(tokens, wordIdxs, paddedTok, compactTok, constrs)
        val lemsSeen = wordIdxs.mapNotNullTo(HashSet()) { tokens[it].primary?.lemma }
        val hasColloqElision = wordIdxs.any {
            val sub = tokens[it].primary?.subpos
            sub == "spoken tu" || sub == "spoken elision"
        }
        val hasNeDrop = constrs.any { it.type == "spoken_ne_drop" }
        if ("vous" in lemsSeen || "votre" in lemsSeen) {
            constrs +=
                ClauseBracket(
                    "register_vous",
                    "vous",
                    "Polite / plural register (vouvoiement)",
                    "vous",
                    "Uses vous (polite singular respect or plural ‘you all’).",
                )
        } else if ("tu" in lemsSeen || "ton" in lemsSeen || "te" in lemsSeen) {
            constrs +=
                ClauseBracket(
                    "register_tu",
                    "tu",
                    "Informal register (tutoiement)",
                    "tu",
                    "Uses informal tu among friends, family, or peers.",
                )
        }
        val regStatus =
            when {
                regFlags.isNotEmpty() || hasColloqElision || hasNeDrop -> "chat_slang_detected"
                "vous" in lemsSeen -> "formal_vous"
                "tu" in lemsSeen -> "informal_tu"
                else -> "standard"
            }
        return constrs to regStatus
    }

    private fun detectNegationBrackets(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        val usedNegSecond = HashSet<Int>()
        for ((k, wi) in wordIdxs.withIndex()) {
            val wn = foldFr(tokens[wi].raw)
            if (wn != "ne" && wn != "n'") continue
            val upper = minOf(k + 6, wordIdxs.size)
            for (mOff in (k + 1) until upper) {
                val wj = wordIdxs[mOff]
                val w2n = foldFr(tokens[wj].raw)
                if (w2n == "que") {
                    usedNegSecond += wj
                    out +=
                        ClauseBracket(
                            "restrictive_ne_que",
                            "ne…que",
                            "Restrictive “only” (ne … que)",
                            "${tokens[wi].raw} … ${tokens[wj].raw}",
                            "ne … que means “only” (not negation!) — restricting focus to what follows que.",
                            wi,
                            wj,
                        )
                    break
                }
                if (w2n in NEG_SECOND) {
                    usedNegSecond += wj
                    out +=
                        ClauseBracket(
                            "negation_bracket",
                            "ne…pas",
                            "Two-part negation (${tokens[wi].raw} … ${tokens[wj].raw})",
                            "${tokens[wi].raw} … ${tokens[wj].raw}",
                            "French wraps “${tokens[wi].raw} … ${tokens[wj].raw}” around the conjugated verb (and any pre-verbal clitics).",
                            wi,
                            wj,
                        )
                    break
                }
            }
        }
        for ((k, wi) in wordIdxs.withIndex()) {
            if (wi in usedNegSecond || k == 0 || foldFr(tokens[wi].raw) != "pas") continue
            val prevWi = wordIdxs[k - 1]
            val pPrev = tokens[prevWi].primary ?: continue
            val form = pPrev.features["form"]
            if ((pPrev.pos == "verb" || pPrev.pos == "aux") && form != "ptcp" && form != "inf") {
                out +=
                    ClauseBracket(
                        "spoken_ne_drop",
                        "Ø…pas",
                        "Spoken French ne-drop",
                        "${tokens[prevWi].raw} ${tokens[wi].raw}",
                        "Everyday spoken/chat French drops pre-verbal “ne”, negating “${tokens[prevWi].raw}” with “pas” alone.",
                        prevWi,
                        wi,
                    )
                break
            }
        }
    }

    private fun detectCompoundPast(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        for ((k, wi) in wordIdxs.withIndex()) {
            val p1 = tokens[wi].primary ?: continue
            if ((p1.lemma != "avoir" && p1.lemma != "être") || p1.features["form"] == "ptcp") {
                continue
            }
            val upper = minOf(k + 4, wordIdxs.size)
            for (mOff in (k + 1) until upper) {
                val wj = wordIdxs[mOff]
                if (foldFr(tokens[wj].raw) in PC_MID_ADVERBS) continue
                val p2 = tokens[wj].primary
                if (p2?.features?.get("form") == "ptcp") {
                    val isPqp = p1.features["tense"] == "impf"
                    val tName = if (isPqp) "Plus-que-parfait" else "Passé composé"
                    val whyEtre =
                        if (p1.lemma == "être") {
                            "Uses être because “${p2.lemma}” is a motion/state-change or reflexive verb (participle agrees with subject!)."
                        } else {
                            "Uses avoir + past participle (agrees only with a preceding direct object!)."
                        }
                    out +=
                        ClauseBracket(
                            if (isPqp) "plus_que_parfait" else "passe_compose",
                            if (isPqp) "PQP" else "P.Comp",
                            "$tName (${p1.lemma} + ${tokens[wj].raw})",
                            if (mOff > k + 1) "${tokens[wi].raw} … ${tokens[wj].raw}"
                            else "${tokens[wi].raw} ${tokens[wj].raw}",
                            "$tName: $whyEtre",
                            wi,
                            wj,
                        )
                }
                break
            }
        }
    }

    private fun detectCliticChain(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        out: MutableList<ClauseBracket>,
    ) {
        var k = 0
        while (k < wordIdxs.size) {
            val chainWis = mutableListOf<Int>()
            while (k < wordIdxs.size) {
                val wi = wordIdxs[k]
                val p = tokens[wi].primary
                val wn = foldFr(tokens[wi].raw)
                val isSubjectNousVous =
                    (wn == "nous" || wn == "vous") &&
                        (k == 0 || foldFr(tokens[wordIdxs[k - 1]].raw) !in CLITIC_PREV_SUBJECTS)
                if (
                    p?.pos == "pron" &&
                        wn in PREVERB_CLITICS &&
                        !(wn == "t'" && p.lemma == "tu") &&
                        !isSubjectNousVous
                ) {
                    chainWis += wi
                    k++
                } else {
                    break
                }
            }
            if (chainWis.isNotEmpty() && k < wordIdxs.size) {
                val vWi = wordIdxs[k]
                val pv = tokens[vWi].primary
                val firstNorm = foldFr(tokens[chainWis[0]].raw)
                if (
                    (pv?.pos == "verb" || pv?.pos == "aux") &&
                        (chainWis.size >= 2 || firstNorm in SINGLE_CLITIC_TRIGGERS)
                ) {
                    val cSurf = chainWis.joinToString(" ") { tokens[it].raw }
                    out +=
                        ClauseBracket(
                            "clitic_chain",
                            "clitics",
                            "Pre-verbal clitic chain ($cSurf)",
                            "$cSurf ${tokens[vWi].raw}",
                            "Object/adverbial clitic(s) “$cSurf” stack in fixed order directly before “${tokens[vWi].raw}”.",
                            chainWis[0],
                            vWi,
                        )
                    break
                }
            }
            k++
        }
    }

    private fun detectSubjunctiveTrigger(
        tokens: List<UniversalToken>,
        wordIdxs: List<Int>,
        paddedTok: String,
        compactTok: String,
        out: MutableList<ClauseBracket>,
    ) {
        for (trig in support.subjTriggers) {
            if (" $trig " !in paddedTok && " $trig " !in compactTok) continue
            val subjWi =
                wordIdxs.firstOrNull { tokens[it].primary?.features?.get("mood") == "subj" } ?: -1
            val surf = if (subjWi >= 0) "$trig … ${tokens[subjWi].raw}" else trig
            val tail = if (subjWi >= 0) " on “${tokens[subjWi].raw}”." else "."
            out +=
                ClauseBracket(
                    "subjunctive_trigger",
                    "subj",
                    "Subjunctive trigger ($trig)",
                    surf,
                    "“$trig” triggers the French subjunctive mood$tail",
                    wordIdxs.firstOrNull() ?: -1,
                    subjWi,
                )
            break
        }
    }

    private data class RawPiece(
        val kind: String,
        val raw: String,
        val startU16: Int,
        val endU16: Int,
    )

    companion object {
        internal fun foldFr(s: String): String {
            val t =
                s.lowercase(Locale.ROOT)
                    .trim()
                    .replace('’', '\'')
                    .replace("œ", "oe")
                    .replace("æ", "ae")
            val dec = Normalizer.normalize(t, Normalizer.Form.NFD)
            return buildString(dec.length) {
                for (c in dec) {
                    if (Character.getType(c) != Character.NON_SPACING_MARK.toInt()) append(c)
                }
            }
        }

        internal fun humanFrFeats(
            feats: String
        ): Triple<Map<String, String>, List<String>, String> {
            val parts = feats.split(';').toSet()
            if ("NFIN" in parts) {
                return Triple(mapOf("form" to "inf"), listOf("fr:form:NFIN"), "infinitive")
            }
            if ("V.CVB" in parts || ("V.PTCP" in parts && "PRS" in parts)) {
                return Triple(
                    mapOf("form" to "prs.ptcp"),
                    listOf("fr:form:PRS_PTCP"),
                    "pres. participle",
                )
            }
            if ("V.PTCP" in parts) {
                val f = LinkedHashMap<String, String>()
                f["form"] = "ptcp"
                if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
                if ("PL" in parts) f["num"] = "pl" else if ("SG" in parts) f["num"] = "sg"
                return Triple(f, listOf("fr:form:PTCP"), "past participle")
            }
            val f = LinkedHashMap<String, String>()
            val cards = mutableListOf<String>()
            decodeFrMoodAndTense(parts, f, cards)
            for (p in listOf("1", "2", "3")) if (p in parts) f["per"] = p
            if ("SG" in parts) f["num"] = "sg" else if ("PL" in parts) f["num"] = "pl"
            if ("FEM" in parts) f["gen"] = "f" else if ("MASC" in parts) f["gen"] = "m"
            val perNum = f["per"]?.let { "$it${f["num"].orEmpty()}" } ?: f["num"].orEmpty()
            val lbl =
                listOf(perNum, f["gen"].orEmpty(), f["tense"].orEmpty(), f["mood"].orEmpty())
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
            return Triple(f, cards, lbl)
        }

        private fun decodeFrMoodAndTense(
            parts: Set<String>,
            f: MutableMap<String, String>,
            cards: MutableList<String>,
        ) {
            when {
                "SBJV" in parts -> {
                    f["mood"] = "subj"
                    cards += "fr:mood:SBJV"
                }
                "IMP" in parts -> {
                    f["mood"] = "imp"
                    cards += "fr:mood:IMP"
                }
                "COND" in parts -> {
                    f["mood"] = "cond"
                    cards += "fr:mood:COND"
                }
                "IND" in parts -> f["mood"] = "ind"
            }
            val mood = f["mood"]
            when {
                "PST" in parts && "IPFV" in parts -> {
                    f["tense"] = "impf"
                    cards += "fr:tense:IPFV"
                }
                "PST" in parts -> {
                    f["tense"] = "past"
                    cards += "fr:tense:PST_PFV"
                }
                "FUT" in parts -> {
                    f["tense"] = "fut"
                    cards += "fr:tense:FUT"
                }
                "PRS" in parts && mood != "subj" && mood != "imp" && mood != "cond" -> {
                    f["tense"] = "pres"
                    cards += "fr:tense:PRS"
                }
            }
        }
    }
}
