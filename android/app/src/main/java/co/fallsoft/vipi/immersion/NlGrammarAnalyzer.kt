package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.NlGrammarRules.AFTER_DET_NL
import co.fallsoft.vipi.immersion.NlGrammarRules.AUX_MODAL_EXACT_NL
import co.fallsoft.vipi.immersion.NlGrammarRules.CLOSED_EXACT_NL
import co.fallsoft.vipi.immersion.NlGrammarRules.CONTR_NL
import co.fallsoft.vipi.immersion.NlGrammarRules.DAT_CL_SUBJ_NEXT
import co.fallsoft.vipi.immersion.NlGrammarRules.DAT_CONJ_PREV
import co.fallsoft.vipi.immersion.NlGrammarRules.HEBBEN_FORMS_NL
import co.fallsoft.vipi.immersion.NlGrammarRules.HET_NON_DET_NEXT
import co.fallsoft.vipi.immersion.NlGrammarRules.HET_VERB_ONLY_NEXT
import co.fallsoft.vipi.immersion.NlGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.NlGrammarRules.MODAL_PARTICLES_NL
import co.fallsoft.vipi.immersion.NlGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.NlGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.NlGrammarRules.ZIJN_FORMS_NL
import co.fallsoft.vipi.immersion.NlGrammarRules.diminutiveCandidatesNl
import co.fallsoft.vipi.immersion.NlGrammarRules.foldNl
import co.fallsoft.vipi.immersion.NlGrammarRules.humanNlFeats
import co.fallsoft.vipi.immersion.NlGrammarRules.parsePronominalAdverbNl
import co.fallsoft.vipi.immersion.NlGrammarRules.splitCompoundDpNl
import java.io.File
import java.util.Locale

/** Offline Dutch (`nl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class NlGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("nl", dbFile))

    private val sepPrefixes: List<String> = loadOrderedSepPrefixes()
    private val sepPrefixSet: Set<String> = sepPrefixes.toSet()

    private fun nlLex(norm: String): List<GrammarLexRow> = queryLexWave4(norm, closedFreqCap = 700)

    private fun nlInfl(norm: String): List<GrammarInflRow> = queryInflByFreq(norm, limit = 16)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, RAW_CHUNK_RE) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        isAsciiDigits(v) -> "num_tok"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }
        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        val wPieceIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val pieceToOrd = HashMap<Int, Int>(wPieceIdxs.size)
        wPieceIdxs.forEachIndexed { ord, pi -> pieceToOrd[pi] = ord }

        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "nl:pos:propn_num")
                else -> {
                    val ord = pieceToOrd[pi] ?: 0
                    val prevRaw = if (ord > 0) rawPieces[wPieceIdxs[ord - 1]].raw else ""
                    val nextRaw =
                        if (ord + 1 < wPieceIdxs.size) rawPieces[wPieceIdxs[ord + 1]].raw else ""
                    val prevTok = tokens.lastOrNull()
                    val sentStart =
                        prevTok == null || (prevTok.kind == "punct" && prevTok.raw in END_PUNCTS)
                    val norm = foldNl(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw, prevRaw, nextRaw, sentStart)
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

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val joined = wordIdxs.joinToString(" ") { foldNl(tokens[it].raw) }
        val phrases = matchPhrases(joined)
        val constructions =
            NlGrammarRules.detectConstructionsNl(
                tokens = tokens,
                sepPrefixSet = sepPrefixSet,
                sepCard = support.cards["nl:sep_verb"],
                getLex = ::nlLex,
            )
        val hasSpokenContr = wordIdxs.any {
            tokens[it].primary?.features?.get("contraction") == "yes"
        }
        val lemsSeen = wordIdxs.mapNotNull { tokens[it].primary?.lemma }.toSet()
        val regStatus =
            when {
                regFlags.isNotEmpty() || hasSpokenContr -> "chat_slang_detected"
                "u" in lemsSeen || "uw" in lemsSeen -> "formal_u"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        norm: String,
        lem: String,
        pos: String,
        subpos: String = "",
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String, front: Boolean = false) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) {
                if (front) out.add(0, card) else out.add(card)
            }
        }
        val ln = foldNl(lem)
        when {
            norm in MODAL_PARTICLES_NL && pos in setOf("part", "adv") ->
                push("nl:part:modal", front = true)
            ln in setOf("kunnen", "moeten", "willen", "mogen", "hoeven") ->
                push("nl:modal:verb", front = true)
            ln in setOf("zijn", "hebben", "worden", "zullen") && pos in setOf("aux", "verb") ->
                push("nl:aux:core", front = true)
            norm in setOf("niet", "nooit", "niets", "niemand") || ln == "geen" ->
                push("nl:neg:niet_geen", front = true)
        }
        if (out.isNotEmpty()) return out
        push(defaultNlCardId(norm, pos, subpos))
        return out
    }

    private fun defaultNlCardId(norm: String, pos: String, subpos: String): String =
        when {
            norm in setOf("de", "het", "een") -> "nl:det:de_het"
            pos == "det" -> "nl:det:dem_poss"
            pos == "pron" -> "nl:pron:core"
            pos == "prep" -> "nl:prep:core"
            pos == "conj_sub" -> "nl:conj:sub"
            pos == "conj" -> "nl:conj:coord"
            pos == "adj" -> "nl:pos:adj"
            pos in setOf("adv", "part", "intj") ->
                if (norm == "te") "nl:form:NFIN" else "nl:pos:adv"
            pos in setOf("propn", "num") -> "nl:pos:propn_num"
            pos in setOf("verb", "aux") ->
                if ("ptcp" in subpos) "nl:form:PTCP"
                else if (norm.endsWith("en")) "nl:form:NFIN" else "nl:tense:PRS"
            else -> "nl:pos:noun"
        }

    private fun analyzeWord(
        raw: String,
        prevRaw: String,
        nextRaw: String,
        isSentStart: Boolean,
    ): UniversalEntry? {
        val norm = foldNl(raw)
        val prevN = foldNl(prevRaw)
        val nextN = foldNl(nextRaw)
        analyzeContractionOrPronAdv(raw, norm, nextN)?.let {
            return it
        }
        analyzeContextDisambig(raw, norm, prevN, nextRaw, nextN, isSentStart)?.let {
            return it
        }
        analyzeCoreClosed(raw, norm)?.let {
            return it
        }
        analyzeLexOrInfl(raw, norm, prevN)?.let {
            return it
        }
        tryDiminutive(raw, norm)?.let {
            return it
        }
        trySeparableParticiple(raw, norm)?.let {
            return it
        }
        tryCompound(raw, norm)?.let {
            return it
        }
        tryMorphFallback(raw, norm)?.let {
            return it
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw.take(18),
                    senses = listOf("proper name ($raw)"),
                    cards = cardsForIds("nl:pos:propn_num"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeContractionOrPronAdv(
        raw: String,
        norm: String,
        nextN: String,
    ): UniversalEntry? {
        val contr = CONTR_NL[norm]
        if (contr != null) {
            var cpos = contr.pos
            var cgl = contr.gloss
            if (norm == "'t") {
                val nextLex = nlLex(nextN)
                val nextInfl = nlInfl(nextN)
                val isArt =
                    (nextLex.isNotEmpty() && nextLex[0].pos in setOf("noun", "adj")) ||
                        (nextInfl.isNotEmpty() && nextInfl[0].pos in setOf("noun", "adj")) ||
                        nextN.endsWith("je") ||
                        nextN.endsWith("jes")
                cpos = if (isArt) "det" else "pron"
                cgl = if (isArt) "the (n.)" else "it"
            }
            val feats = LinkedHashMap<String, String>()
            feats["contraction"] = "yes"
            if (contr.lemma == "het" && cpos == "det") feats["gen"] = "n"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = contr.lemma,
                    pos = cpos,
                    shortGloss = cgl,
                    senses = listOf("spoken Dutch contraction of ${contr.std} ($cgl)"),
                    cards = cardsForIds("nl:contr:spoken"),
                    subpos = "spoken contr.",
                    morphemes = listOf(MorphemePiece(raw, cgl, cpos)),
                    features = feats,
                    meta =
                        V2NotesConcepts(
                            extraNote = "Spoken & chat contraction of ${contr.std}.",
                            extraConcepts = listOf("core:clitic", "nl:de_vs_het"),
                        ),
                )
            )
        }
        val pa = parsePronominalAdverbNl(norm) ?: return null
        val unote = firstUsageNote(nlLex("er"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = norm,
                pos = "adv",
                shortGloss =
                    "${pa.prepGloss.substringBefore(' ')} + ${pa.baseGloss.substringBefore(' ')}",
                senses =
                    listOf(
                        "pronominal adverb (${pa.base} + ${pa.prepGloss}) replacing preposition + inanimate pronoun"
                    ),
                cards = cardsForIds("nl:er:pron_adv"),
                subpos = "pron.adv",
                morphemes =
                    listOf(
                        MorphemePiece(pa.base, pa.baseGloss, "adv"),
                        MorphemePiece(pa.rest, pa.prepGloss, "prep"),
                    ),
                features = mapOf("pron_adv" to "yes"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote =
                            unote.ifEmpty {
                                "Fused pronominal adverb: ${pa.base} + ${pa.prepGloss}."
                            },
                        extraConcepts = listOf("nl:er_pronominal"),
                    ),
            )
        )
    }

    private fun analyzeContextDisambig(
        raw: String,
        norm: String,
        prevN: String,
        nextRaw: String,
        nextN: String,
        isSentStart: Boolean,
    ): UniversalEntry? {
        if (norm == "het") return analyzeHet(raw, prevN, nextRaw, nextN)
        if (norm == "dat") return analyzeDat(raw, prevN, nextN)
        if (norm == "die") {
            val isDet = nlLex(nextN).any { it.pos in setOf("noun", "adj") }
            val dp = if (isDet) "det" else "pron"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "die",
                    pos = dp,
                    shortGloss = if (isDet) "that / those" else "who / which / that",
                    senses =
                        listOf(
                            if (isDet) "common-gender / plural demonstrative (‘that/those’)"
                            else "relative or demonstrative pronoun for de-words & plurals"
                        ),
                    cards = enrichCards(emptyList(), "die", "die", dp),
                    subpos = "dem/rel c/pl",
                    morphemes = listOf(MorphemePiece(raw, "that/who", dp)),
                    features = mapOf("gen" to "c"),
                    meta = V2NotesConcepts(extraConcepts = listOf("nl:de_vs_het")),
                )
            )
        }
        if (norm == "zijn") {
            val isPoss =
                nlLex(nextN).any { it.pos == "noun" } &&
                    prevN !in setOf("wij", "we", "zij", "ze", "jullie", "er", "dat", "dit")
            if (isPoss) {
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = "zijn",
                        pos = "det",
                        shortGloss = "his / its",
                        senses =
                            listOf(
                                "3rd-person masculine/neuter possessive determiner (‘his / its’)"
                            ),
                        cards = enrichCards(emptyList(), "zijn", "zijn", "det"),
                        subpos = "poss",
                        morphemes = listOf(MorphemePiece(raw, "his/its", "det")),
                        features = mapOf("per" to "3", "num" to "sg"),
                    )
                )
            }
        }
        if (norm == "maar" && !isSentStart && prevN.isNotEmpty() && prevN != ",") {
            val prevLex = nlLex(prevN)
            val prevInfl = nlInfl(prevN)
            if (
                (prevLex.isNotEmpty() && prevLex[0].pos == "verb") ||
                    (prevInfl.isNotEmpty() && prevInfl[0].pos == "verb") ||
                    prevN in setOf("laat", "zeg", "kom", "ga", "doe", "kijk")
            ) {
                val unote = firstUsageNote(nlLex("maar"))
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = "maar",
                        pos = "part",
                        shortGloss = "just / feel free",
                        senses =
                            listOf(
                                "Dutch modal particle softening an imperative or granting warm permission"
                            ),
                        cards = cardsForIds("nl:part:modal"),
                        subpos = "modal",
                        morphemes = listOf(MorphemePiece(raw, "just/go ahead", "part")),
                        features = mapOf("modal_particle" to "yes"),
                        meta =
                            V2NotesConcepts(
                                usageNotes = unote,
                                extraNote = unote,
                                extraConcepts = listOf("nl:modal_particles"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun analyzeHet(
        raw: String,
        prevN: String,
        nextRaw: String,
        nextN: String,
    ): UniversalEntry {
        val nextLex = nlLex(nextN)
        val nextInfl = nlInfl(nextN)
        val hasNomLex = nextLex.any { it.pos in setOf("noun", "adj", "num") }
        val hasNomInfl = nextInfl.any { it.pos in setOf("noun", "adj") }
        val nextIsVerbOnly =
            nextN in HET_VERB_ONLY_NEXT ||
                (!hasNomLex &&
                    !hasNomInfl &&
                    nextInfl.isNotEmpty() &&
                    nextInfl.all { it.pos == "verb" && "NFIN" !in it.features })
        val isDet =
            nextRaw.isNotEmpty() &&
                !nextIsVerbOnly &&
                nextN !in HET_NON_DET_NEXT &&
                (prevN == "aan" ||
                    hasNomLex ||
                    nextInfl.any { it.pos in setOf("noun", "adj") || "NFIN" in it.features } ||
                    (nextRaw.length >= 5 && (nextRaw[0].isUpperCase() || nextN.length >= 8)))
        val hp = if (isDet) "det" else "pron"
        val cid = if (isDet) "nl:det:de_het" else "nl:pron:core"
        val cards = if ("nl:det:de_het" in support.cards) cardsForIds(cid) else emptyList()
        val unote = firstUsageNote(nlLex("het"))
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "het",
                pos = hp,
                shortGloss = if (isDet) "the (n.)" else "it",
                senses =
                    listOf(
                        if (isDet) "neuter singular definite article"
                        else "3rd-person singular neuter pronoun (‘it’)"
                    ),
                cards = cards,
                reading = "/ɦɛt/",
                subpos = if (isDet) "n.sg" else "3sg n",
                morphemes = listOf(MorphemePiece(raw, if (isDet) "the (n.)" else "it", hp)),
                features = mapOf("gen" to "n", "num" to "sg"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf("nl:de_vs_het"),
                    ),
            )
        )
    }

    private fun analyzeDat(raw: String, prevN: String, nextN: String): UniversalEntry {
        val isConj = nextN in DAT_CL_SUBJ_NEXT || prevN in DAT_CONJ_PREV
        val isDet = !isConj && nlLex(nextN).any { it.pos in setOf("noun", "adj") }
        val dp = if (isConj) "conj_sub" else if (isDet) "det" else "pron"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = "dat",
                pos = dp,
                shortGloss = "that",
                senses =
                    listOf(
                        if (isConj) "subordinating conjunction (‘that’, pushes verb to end)"
                        else "neuter demonstrative (‘that’)"
                    ),
                cards = enrichCards(emptyList(), "dat", "dat", dp),
                subpos = if (isConj) "bijzin" else "dem n",
                morphemes = listOf(MorphemePiece(raw, "that", dp)),
                features = if (isConj) emptyMap() else mapOf("gen" to "n"),
                meta =
                    V2NotesConcepts(
                        extraConcepts = if (isConj) emptyList() else listOf("nl:de_vs_het")
                    ),
            )
        )
    }

    private fun analyzeCoreClosed(raw: String, norm: String): UniversalEntry? {
        ZIJN_FORMS_NL[norm]?.let { spec ->
            val tCid =
                when {
                    spec.features["tense"] == "past" -> "nl:tense:PST"
                    spec.features["form"] == "ptcp" -> "nl:form:PTCP"
                    else -> "nl:tense:PRS"
                }
            val unote = firstUsageNote(nlLex("zijn"))
            val short =
                when {
                    norm == "geweest" -> "been"
                    "past" in spec.subpos -> "was / were"
                    else -> "am / is / are"
                }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "zijn",
                    pos = "aux",
                    shortGloss = short,
                    senses = listOf("zijn (‘to be’) — ${spec.subpos}"),
                    cards = cardsForIds("nl:aux:core", tCid),
                    subpos = spec.subpos,
                    morphemes = listOf(MorphemePiece(raw, "be (${spec.subpos})", "aux")),
                    features = spec.features,
                    meta =
                        V2NotesConcepts(usageNotes = unote, extraNote = unote, conceptPos = "verb"),
                )
            )
        }
        HEBBEN_FORMS_NL[norm]?.let { spec ->
            val tCid =
                when {
                    spec.features["tense"] == "past" -> "nl:tense:PST"
                    spec.features["form"] == "ptcp" -> "nl:form:PTCP"
                    else -> "nl:tense:PRS"
                }
            val unote = firstUsageNote(nlLex("hebben"))
            val short = if ("past" in spec.subpos || norm == "gehad") "had" else "have / has"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "hebben",
                    pos = "aux",
                    shortGloss = short,
                    senses = listOf("hebben (‘to have’) — ${spec.subpos}"),
                    cards = cardsForIds("nl:aux:core", tCid),
                    subpos = spec.subpos,
                    morphemes = listOf(MorphemePiece(raw, "have (${spec.subpos})", "aux")),
                    features = spec.features,
                    meta =
                        V2NotesConcepts(usageNotes = unote, extraNote = unote, conceptPos = "verb"),
                )
            )
        }
        AUX_MODAL_EXACT_NL[norm]?.let { spec ->
            val unote = firstUsageNote(nlLex(spec.lemma))
            val feats =
                when {
                    "past" in spec.subpos -> mapOf("tense" to "past")
                    spec.subpos == "ptcp" -> mapOf("form" to "ptcp")
                    else -> mapOf("tense" to "pres")
                }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = spec.lemma,
                    pos = spec.pos,
                    shortGloss = spec.gloss,
                    senses = listOf("${spec.gloss} (${spec.lemma} — ${spec.subpos})"),
                    cards = enrichCards(emptyList(), norm, spec.lemma, spec.pos, spec.subpos),
                    subpos = spec.subpos,
                    morphemes = listOf(MorphemePiece(raw, spec.gloss, spec.pos)),
                    features = feats,
                    meta =
                        V2NotesConcepts(usageNotes = unote, extraNote = unote, conceptPos = "verb"),
                )
            )
        }
        CLOSED_EXACT_NL[norm]?.let { spec ->
            val unote = firstUsageNote(nlLex(foldNl(spec.lemma)))
            val extraC =
                when {
                    spec.subpos == "modal" -> listOf("nl:modal_particles")
                    norm in setOf("de", "deze", "dit", "ons", "onze") -> listOf("nl:de_vs_het")
                    norm == "er" -> listOf("nl:er_pronominal")
                    else -> emptyList()
                }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = spec.lemma,
                    pos = spec.pos,
                    shortGloss = spec.gloss,
                    senses = listOf("${spec.gloss} (${spec.lemma})"),
                    cards = enrichCards(emptyList(), norm, spec.lemma, spec.pos, spec.subpos),
                    subpos = spec.subpos,
                    morphemes = listOf(MorphemePiece(raw, spec.gloss, spec.pos)),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = extraC,
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeLexOrInfl(raw: String, norm: String, prevN: String): UniversalEntry? {
        val prevLexPos = if (prevN.isNotEmpty()) nlLex(prevN).map { it.pos }.toSet() else emptySet()
        val afterDet = prevN in AFTER_DET_NL || ("adj" in prevLexPos && "verb" !in prevLexPos)
        val lex = nlLex(norm)
        val infl = nlInfl(norm)
        val bestLex =
            lex.sortedWith(
                    compareBy(
                        { if (afterDet && it.pos in setOf("noun", "adj")) 0 else 1 },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val bestInfl =
            infl
                .sortedWith(
                    compareBy(
                        { if (afterDet && it.pos in setOf("noun", "adj")) 0 else 1 },
                        { if ("DIM" in it.features) 0 else 1 },
                        { if (it.pos == "verb" && !afterDet) 0 else 1 },
                    )
                )
                .firstOrNull()

        val useInfl =
            bestInfl != null &&
                ("DIM" in bestInfl.features ||
                    bestLex == null ||
                    (bestInfl.pos == "verb" &&
                        !afterDet &&
                        bestLex.pos !in
                            setOf("prep", "conj", "det", "pron", "adv", "intj", "verb")) ||
                    (afterDet && bestInfl.pos in setOf("noun", "adj") && bestLex.pos == "verb"))

        if (useInfl) {
            return buildInflEntry(raw, norm, bestInfl)
        }
        if (
            (norm.endsWith("je") || norm.endsWith("jes")) &&
                norm !in setOf("meisje", "meisjes", "beetje")
        ) {
            tryDiminutive(raw, norm)?.let {
                return it
            }
        }
        if (bestLex != null) {
            return buildLexEntry(raw, norm, bestLex, bestInfl)
        }
        return null
    }

    private fun buildInflEntry(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lemLex = nlLex(foldNl(row.lemma))
        val base = lemLex.firstOrNull { it.pos == row.pos } ?: lemLex.firstOrNull()
        val pos = if (base != null && base.pos == "propn") "propn" else row.pos
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val fr = humanNlFeats(row.features)
        val fDict = LinkedHashMap(fr.features)
        if (pos == "noun" && base != null && base.subpos in setOf("c", "n") && "gen" !in fDict) {
            fDict["gen"] = base.subpos
        }
        val cards = enrichCards(cardsForIds(fr.cardIds), norm, row.lemma, pos, fr.label)
        val extraC =
            when {
                fDict["dim"] != null -> listOf("nl:diminutive_je")
                pos == "noun" -> listOf("nl:de_vs_het")
                else -> emptyList()
            }
        val reading =
            if (base != null && row.surf.lowercase(Locale.ROOT) == base.surf.lowercase(Locale.ROOT))
                base.reading
            else ""
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = pos,
                shortGloss = short,
                senses = if (base != null) base.senses.split(" | ").take(3) else listOf(row.lemma),
                cards = cards,
                reading = reading,
                subpos = fr.label,
                morphemes =
                    listOf(
                        MorphemePiece(
                            raw,
                            if (fr.label.isNotEmpty()) "$short (${fr.label})" else short,
                            pos,
                        )
                    ),
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { base?.etymo.orEmpty() },
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun buildLexEntry(
        raw: String,
        norm: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        var fDict: Map<String, String> =
            if (row.subpos in setOf("c", "n")) {
                mapOf("gen" to row.subpos, "article" to if (row.subpos == "n") "het" else "de")
            } else emptyMap()
        var cards = mutableListOf<UniversalCard>()
        var fLbl =
            if (row.subpos in setOf("c", "n")) "${if (row.subpos == "n") "het" else "de"}-word"
            else row.subpos
        if (row.pos == "verb" && bestInfl != null && bestInfl.pos == "verb") {
            val fr = humanNlFeats(bestInfl.features)
            fDict = fr.features
            cards = cardsForIds(fr.cardIds).toMutableList()
            fLbl = fr.label
        }
        if (norm in setOf("meisje", "meisjes", "beetje")) {
            support.cards["nl:dim:je"]?.let { cards += it }
        }
        val enriched = enrichCards(cards, norm, row.lemma, row.pos, fLbl)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = row.lemma,
                pos = row.pos,
                shortGloss = row.shortGloss,
                senses = splitSenses(row.senses),
                cards = enriched,
                reading = row.reading,
                subpos = fLbl,
                morphemes = listOf(MorphemePiece(raw, row.shortGloss, row.pos)),
                features = fDict,
                meta =
                    V2NotesConcepts(
                        usageNotes = row.usageNotes,
                        extraNote = row.preferredNote,
                        extraConcepts =
                            if (row.pos == "noun") listOf("nl:de_vs_het") else emptyList(),
                    ),
            )
        )
    }

    private fun tryDiminutive(raw: String, norm: String): UniversalEntry? {
        val (isPl, cands) = diminutiveCandidatesNl(norm)
        for ((st, suf) in cands) {
            val b = nlLex(st).firstOrNull { it.pos in setOf("noun", "adv") } ?: continue
            val sufDisp = suf + if (isPl) "s" else ""
            val artHint = if (isPl) "de (pl.)" else "het (neuter!)"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = "little ${b.shortGloss}".take(18),
                    senses =
                        listOf(
                            "diminutive of ${b.lemma} (${b.shortGloss}) — always neuter het in singular"
                        ),
                    cards = cardsForIds("nl:dim:je"),
                    subpos = "dim. ($artHint)",
                    morphemes =
                        listOf(
                            MorphemePiece(st, b.shortGloss, b.pos),
                            MorphemePiece(sufDisp, "diminutive", "suffix"),
                        ),
                    features =
                        mapOf("gen" to "n", "dim" to "yes", "num" to if (isPl) "pl" else "sg"),
                    meta =
                        V2NotesConcepts(
                            extraNote = "Diminutive of ${b.lemma} (-$sufDisp) → takes $artHint.",
                            conceptPos = "noun",
                            extraConcepts = listOf("nl:diminutive_je", "nl:de_vs_het"),
                        ),
                )
            )
        }
        return null
    }

    private fun trySeparableParticiple(raw: String, norm: String): UniversalEntry? {
        for (pref in sepPrefixes) {
            if (
                norm.startsWith(pref + "ge") &&
                    norm.length > pref.length + 4 &&
                    (norm.endsWith("d") || norm.endsWith("t") || norm.endsWith("en"))
            ) {
                val restPtcp = norm.substring(pref.length)
                val pInfl = nlInfl(restPtcp).firstOrNull { it.pos == "verb" }
                val baseV =
                    pInfl?.lemma
                        ?: if (restPtcp.endsWith("en")) restPtcp.substring(2)
                        else restPtcp.substring(2, restPtcp.length - 1) + "en"
                val fullLem = pref + foldNl(baseV)
                val b =
                    nlLex(fullLem).firstOrNull { it.pos == "verb" }
                        ?: nlLex(foldNl(baseV)).firstOrNull { it.pos == "verb" }
                        ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = if (b.lemma == baseV) pref + baseV else b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses = splitSenses(b.senses),
                        cards = cardsForIds("nl:sep_verb", "nl:form:PTCP"),
                        subpos = "sep. ptcp",
                        morphemes =
                            listOf(
                                MorphemePiece(pref, pref, "prefix"),
                                MorphemePiece("ge", "ptcp.", "prefix"),
                                MorphemePiece(restPtcp.substring(2), b.shortGloss, "verb"),
                            ),
                        features = mapOf("form" to "ptcp", "separable" to "yes"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Past participle of separable verb $pref$baseV (ge- tucks between prefix and stem!).",
                                extraConcepts = listOf("nl:separable_verbs"),
                            ),
                    )
                )
            }
        }
        return null
    }

    private fun tryCompound(raw: String, norm: String): UniversalEntry? {
        val pieces = splitCompoundDpNl(norm, ::nlLex) ?: return null
        val head = pieces.last().second
        val hGen = if (head.subpos in setOf("c", "n")) head.subpos else "c"
        val art = if (hGen == "n") "het" else "de"
        val morphs = pieces.map { (s, r) -> MorphemePiece(s, r.shortGloss, r.pos) }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = norm,
                pos = "noun",
                shortGloss = "${pieces[0].second.shortGloss} ${head.shortGloss}".take(18),
                senses = pieces.map { (s, r) -> "$s: ${r.shortGloss}" },
                cards = cardsForIds("nl:pos:compound"),
                subpos = "compound ($art)",
                morphemes = morphs,
                features = mapOf("compound" to "yes", "gen" to hGen, "article" to art),
                meta =
                    V2NotesConcepts(
                        extraNote =
                            "Dutch compound: ${pieces.joinToString(" + ") { it.first }} (takes $art from head ${head.lemma}).",
                        extraConcepts = listOf("nl:compound_nouns", "nl:de_vs_het"),
                    ),
            )
        )
    }

    private fun tryMorphFallback(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 4) return null
        val cands = mutableListOf<Triple<String, String, Set<String>>>()
        if (norm.endsWith("'s")) cands += Triple(norm.dropLast(2), "pl (-’s)", setOf("noun"))
        if (norm.endsWith("e")) addDutchStemCands(cands, norm.dropLast(1), "attr. -e", setOf("adj"))
        if (norm.endsWith("en") && norm.length >= 5) {
            addDutchStemCands(cands, norm.dropLast(2), "pl (-en)", setOf("noun", "verb"))
        }
        if (norm.endsWith("s") && !norm.endsWith("'s")) {
            cands += Triple(norm.dropLast(1), "pl (-s)", setOf("noun"))
        }
        for ((st, slbl, wantPos) in cands) {
            val b = nlLex(st).firstOrNull { it.pos in wantPos } ?: continue
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = b.lemma,
                    pos = b.pos,
                    shortGloss = b.shortGloss,
                    senses = splitSenses(b.senses),
                    cards = enrichCards(emptyList(), norm, b.lemma, b.pos, slbl),
                    subpos = slbl,
                    morphemes = listOf(MorphemePiece(raw, "${b.shortGloss} ($slbl)", b.pos)),
                    features = if (slbl.startsWith("pl")) mapOf("num" to "pl") else emptyMap(),
                    meta = V2NotesConcepts(extraNote = "Inflected form ($slbl) of ${b.lemma}."),
                )
            )
        }
        return null
    }

    private fun addDutchStemCands(
        out: MutableList<Triple<String, String, Set<String>>>,
        st: String,
        label: String,
        wantPos: Set<String>,
    ) {
        out += Triple(st, label, wantPos)
        if (st.length >= 3 && st[st.lastIndex] == st[st.lastIndex - 1])
            out += Triple(st.dropLast(1), label, wantPos)
        val nounOrAdj = if ("noun" in wantPos) setOf("noun") else wantPos
        if (st.endsWith("v")) out += Triple(st.dropLast(1) + "f", label, nounOrAdj)
        if (st.endsWith("z")) out += Triple(st.dropLast(1) + "s", label, nounOrAdj)
        if (st.length >= 3 && st[st.lastIndex - 1] in "aeiou" && st[st.lastIndex] !in "aeiou") {
            out += Triple(st.dropLast(1) + st[st.lastIndex - 1] + st[st.lastIndex], label, wantPos)
        }
    }

    companion object {
        private val END_PUNCTS = setOf(".", "!", "?", ";")
    }
}
