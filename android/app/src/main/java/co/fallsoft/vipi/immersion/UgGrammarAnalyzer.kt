package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.UgGrammarRules.CLOSED_EXACT_UG
import co.fallsoft.vipi.immersion.UgGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.UgGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.UgGrammarRules.TOKEN_RE_UG
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_ATTRIBUTION
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_BACK_V
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_CHAR_RE
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_FALLBACK_CHAR_RE
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_SLOT_CASE
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_SLOT_CLITIC
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_SLOT_PL
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_SLOT_POSS
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_VERB_ENDINGS
import co.fallsoft.vipi.immersion.UgGrammarRules.UG_VOWELS
import co.fallsoft.vipi.immersion.UgGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.UgGrammarRules.foldUg
import co.fallsoft.vipi.immersion.UgGrammarRules.romanizeUg
import java.io.File
import java.util.Locale

private data class UgPeeledSlot(
    val suf: String,
    val gloss: String,
    val code: String,
    val cardId: String,
)

private data class UgBestNominal(
    val score: Int,
    val row: GrammarLexRow,
    val isRaised: Boolean,
    val peeledRev: List<UgPeeledSlot>,
)

/**
 * Offline Uyghur (`ug`, RTL) Perso-Arabic + ULY romanization, vowel raising (`a/e → i`), & 6-case
 * Turkic grammar analyzer backed by `vipi-grammar-db-2`.
 */
internal class UgGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = true, attribution = UG_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("ug", dbFile))

    private fun ugLex(norm: String): List<GrammarLexRow> = queryLexWave6(norm, closedFreqCap = 0)

    private fun ugInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_UG) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        NUM_RE.matches(v) -> "num_tok"
                        UG_CHAR_RE.containsMatchIn(v) -> "word"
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
                "num_tok" -> tokens += buildUgNumberToken(piece)
                else -> tokens += resolveUgWordToken(piece, regFlags)
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldUg(tokens[it].raw) }
        val rawJoined = foldUg(collapseWhitespace(text))
        val phrases =
            matchPhrases(tokJoined = tokJoined, rawJoined = rawJoined, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun buildUgNumberToken(piece: V2RawPiece): UniversalToken {
        val entry =
            buildUgEntry(
                surface = piece.raw,
                lemma = piece.raw,
                pos = "num",
                shortGloss = piece.raw,
                senses = listOf("number ${piece.raw}"),
                cards = cardsForIds("ug:pos:noun_adj_adv"),
                reading = piece.raw,
                subpos = "digits",
            )
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startUtf16,
            endUtf16 = piece.endUtf16,
            resolved = true,
            primary = entry,
        )
    }

    private fun resolveUgWordToken(
        piece: V2RawPiece,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldUg(piece.raw)
        val rm = support.regMarkers[norm]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim = analyzeWord(piece.raw) ?: rm?.let { buildRegFallback(piece.raw, it) }
        return UniversalToken(
            kind = "word",
            raw = piece.raw,
            startUtf16 = piece.startUtf16,
            endUtf16 = piece.endUtf16,
            resolved = prim != null,
            chatNotes = if (rm != null) listOf(rm.note) else emptyList(),
            primary = prim,
        )
    }

    private fun buildUgEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cards: List<UniversalCard>,
        reading: String = "",
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses,
                cards = cards,
                reading = reading.ifEmpty { romanizeUg(surface) },
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm = emptyMap(),
                meta =
                    meta.copy(
                        conceptPos = meta.conceptPos ?: if (pos == "aux") "verb" else pos,
                        extraConcepts = meta.extraConcepts + "ug:perso_arabic_uly",
                    ),
            )
        )

    private fun enrichCardsUg(base: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (base.isNotEmpty()) return base
        val cid = FALLBACK_CARDS[pos] ?: "ug:pos:noun_adj_adv"
        return cardsForIds(cid)
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildUgEntry(
            surface = raw,
            lemma = rm.stdEquiv.substringBefore(" / "),
            pos = "intj",
            shortGloss = rm.stdEquiv.take(18),
            senses = listOf(rm.note),
            cards = cardsForIds("ug:script:kona_uly"),
            reading = romanizeUg(raw),
            subpos = vLow,
            features = mapOf("register" to vLow),
            meta = V2NotesConcepts(extraNote = rm.note),
        )
    }

    private fun restoreUgStemCandidates(st: String): List<Pair<String, Boolean>> {
        val out = mutableListOf(st to false)
        if (st.isEmpty()) return out
        if (st.endsWith("ى") && st.length >= 2) {
            val base = st.dropLast(1)
            out += (base + "ا") to true
            out += (base + "ە") to true
        }
        if (st.endsWith("ي") && st.length >= 3 && st[st.length - 2] in UG_VOWELS) {
            out += st.dropLast(1) to false
        }
        if (st.length >= 3 && st[st.length - 2] == 'ى' && st.last() !in UG_VOWELS) {
            val head = st.dropLast(2)
            val tail = st.last()
            out += (head + "ە" + tail) to true
            out += (head + "ا" + tail) to true
        }
        val eIdx = st.lastIndexOf('ې')
        if (eIdx >= 0) {
            val pre = st.substring(0, eIdx)
            val post = st.substring(eIdx + 1)
            out += (pre + "ا" + post) to true
            out += (pre + "ە" + post) to true
        }
        if (st.endsWith("ب") && st.length >= 3) {
            val pSt = st.dropLast(1) + "پ"
            out += pSt to false
            if (pSt.length >= 3 && pSt[pSt.length - 2] == 'ى') {
                val head = pSt.dropLast(2)
                val tail = pSt.last()
                out += (head + "ە" + tail) to true
                out += (head + "ا" + tail) to true
            }
        }
        return out
    }

    private fun lookupUgVerb(st: String): Pair<GrammarLexRow, Boolean>? {
        for ((cand, raised) in restoreUgStemCandidates(st)) {
            if (cand.isEmpty()) continue
            val lastV = cand.lastOrNull { it in UG_VOWELS }
            val infs = if (lastV != null && lastV in UG_BACK_V) BACK_INFS else FRONT_INFS
            for (inf in infs) {
                val probes = mutableListOf(cand + inf, cand)
                if (cand.endsWith("ا") || cand.endsWith("ە")) {
                    probes.add(1, cand.dropLast(1) + "ى" + inf)
                }
                for (pr in probes) {
                    val hit = ugLex(pr).firstOrNull { it.pos == "verb" }
                    if (hit != null) return hit to raised
                }
            }
        }
        return null
    }

    private fun peelVerbUg(raw: String, norm: String): UniversalEntry? {
        var qMu = false
        var work = norm
        if (work.endsWith("مۇ") && work.length >= 5) {
            qMu = true
            work = work.dropLast(2)
        }
        for (rule in UG_VERB_ENDINGS) {
            if (!work.endsWith(rule.suffix) || work.length <= rule.suffix.length) continue
            val st = work.dropLast(rule.suffix.length)
            val (b, raised) = lookupUgVerb(st) ?: continue
            val isRaised = raised || rule.features["raised"] == "yes"
            val allCids = rule.cardIds.toMutableList()
            if (isRaised) allCids += "ug:phon:raising"
            if (qMu) allCids += "ug:part:q_mu_chu"
            val cards = enrichCardsUg(cardsForIds(allCids), "verb")
            val feats = LinkedHashMap(rule.features)
            if (isRaised) feats["raised"] = "yes"
            if (qMu) feats["q"] = "yes"
            val morphs =
                mutableListOf(
                    MorphemePiece(st, b.shortGloss, "verb"),
                    MorphemePiece("-${rule.suffix}", rule.gloss, "suffix"),
                )
            if (qMu) morphs += MorphemePiece("-مۇ", "Q?", "particle")
            val exc = mutableListOf("core:agglutination")
            if (isRaised) exc += "ug:vowel_raising_umlaut"
            if (
                rule.features["tense"] in setOf("prog", "evid") || rule.features["form"] == "conv"
            ) {
                exc += "ug:aspect_converbs_evidential"
            }
            return buildUgEntry(
                surface = raw,
                lemma = b.lemma,
                pos = "verb",
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = cards,
                reading = romanizeUg(raw),
                subpos = rule.gloss,
                morphemes = morphs,
                features = feats,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraConcepts = exc),
            )
        }
        return null
    }

    private fun lookupNominalStem(st: String): Pair<GrammarLexRow, Boolean>? {
        for ((cand, raised) in restoreUgStemCandidates(st)) {
            if (cand.length < 2) continue
            val hit = ugLex(cand).firstOrNull { it.pos in NOMINAL_POS }
            if (hit != null) return hit to raised
        }
        return null
    }

    private fun peelNominalUg(raw: String, norm: String): UniversalEntry? {
        if (norm.length < 3) return null
        val bestRef = arrayOfNulls<UgBestNominal>(1)
        dfsNominal(norm, 0, emptyList(), false, bestRef)
        val best = bestRef[0] ?: return null
        val b = best.row
        val isRaised = best.isRaised
        val peeled = best.peeledRev.reversed()
        val sufLen = peeled.sumOf { it.suf.length }
        val stemSurf = norm.take(maxOf(1, norm.length - sufLen))
        val morphs =
            listOf(MorphemePiece(stemSurf, b.shortGloss, b.pos)) +
                peeled.map { MorphemePiece("-${it.suf}", it.gloss, "suffix") }
        val cids = peeled.map { it.cardId }.toMutableList()
        if (isRaised) cids += "ug:phon:raising"
        val cards = enrichCardsUg(cardsForIds(cids), b.pos)
        val feats = LinkedHashMap<String, String>()
        for (slot in peeled) {
            when {
                slot.code in CASE_CODES -> feats["case"] = slot.code
                slot.code == "pl" -> feats["num"] = "pl"
                slot.code == "poss" -> feats["poss"] = "yes"
                slot.code == "clitic" -> feats["clitic"] = "mu"
            }
        }
        if (isRaised) feats["raised"] = "yes"
        val exc = mutableListOf("ug:vowel_harmony_6_cases", "core:agglutination")
        if (isRaised) exc += "ug:vowel_raising_umlaut"
        val chain = peeled.joinToString(" + ") { "-${romanizeUg(it.suf)}" }
        val rNote = if (isRaised) " [vowel raised a/e → i!]" else ""
        return buildUgEntry(
            surface = raw,
            lemma = b.lemma,
            pos = b.pos,
            shortGloss = b.shortGloss,
            senses = splitSenses(b.senses),
            cards = cards,
            reading = romanizeUg(raw),
            subpos = feats.values.joinToString(" "),
            morphemes = morphs,
            features = feats,
            meta =
                V2NotesConcepts(
                    usageNotes = b.usageNotes,
                    extraNote = "${b.lemma} (${romanizeUg(b.lemma)}) + $chain$rNote",
                    extraConcepts = exc,
                ),
        )
    }

    private fun dfsNominal(
        rem: String,
        slotMin: Int,
        peeled: List<UgPeeledSlot>,
        plRaised: Boolean,
        bestRef: Array<UgBestNominal?>,
    ) {
        if (peeled.isNotEmpty()) {
            val hit = lookupNominalStem(rem)
            if (hit != null) {
                val (row, stRaised) = hit
                val isR = stRaised || plRaised
                val sc = row.lemma.length * 10 - peeled.size - (if (isR) 1 else 0)
                val prev = bestRef[0]
                if (prev == null || sc > prev.score) {
                    bestRef[0] = UgBestNominal(sc, row, isR, peeled)
                }
            }
        }
        if (peeled.size >= 5 || rem.length < 2) return
        if (slotMin <= 0) {
            dfsSimpleSlot(rem, UG_SLOT_CLITIC, "clitic", 1, peeled, plRaised, bestRef)
        }
        if (slotMin <= 1) {
            for (kr in UG_SLOT_CASE) {
                if (rem.endsWith(kr.suffix) && rem.length - kr.suffix.length >= 2) {
                    val next = peeled + UgPeeledSlot(kr.suffix, kr.gloss, kr.code, kr.cardId)
                    dfsNominal(rem.dropLast(kr.suffix.length), 2, next, plRaised, bestRef)
                }
            }
        }
        if (slotMin <= 2) {
            dfsSimpleSlot(rem, UG_SLOT_POSS, "poss", 3, peeled, plRaised, bestRef)
        }
        if (slotMin <= 3) {
            for (pr in UG_SLOT_PL) {
                if (rem.endsWith(pr.suffix) && rem.length - pr.suffix.length >= 2) {
                    val next = peeled + UgPeeledSlot(pr.suffix, pr.gloss, "pl", pr.cardId)
                    dfsNominal(
                        rem.dropLast(pr.suffix.length),
                        4,
                        next,
                        plRaised || pr.isRaised,
                        bestRef,
                    )
                }
            }
        }
    }

    private fun dfsSimpleSlot(
        rem: String,
        rules: List<UgSlotRule>,
        code: String,
        nextSlot: Int,
        peeled: List<UgPeeledSlot>,
        plRaised: Boolean,
        bestRef: Array<UgBestNominal?>,
    ) {
        for (r in rules) {
            if (rem.endsWith(r.suffix) && rem.length - r.suffix.length >= 2) {
                val next = peeled + UgPeeledSlot(r.suffix, r.gloss, code, r.cardId)
                dfsNominal(rem.dropLast(r.suffix.length), nextSlot, next, plRaised, bestRef)
            }
        }
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldUg(raw)
        CLOSED_EXACT_UG[norm]?.let {
            return buildClosedEntry(raw, it)
        }
        val lex = ugLex(norm)
        if (
            lex.isNotEmpty() &&
                foldUg(lex[0].lemma) == norm &&
                !(lex[0].pos == "verb" && !norm.endsWith("ماق") && !norm.endsWith("مەك"))
        ) {
            return buildDirectLexEntry(raw, lex[0], includeNote = true)
        }
        if (VERB_FIRST_SUFS.any(norm::endsWith)) {
            peelVerbUg(raw, norm)?.let {
                return it
            }
        }
        peelNominalUg(raw, norm)?.let {
            return it
        }
        peelVerbUg(raw, norm)?.let {
            return it
        }
        val infl = ugInfl(norm)
        if (infl.isNotEmpty()) return buildInflEntry(raw, infl[0])
        if (lex.isNotEmpty()) return buildDirectLexEntry(raw, lex[0], includeNote = false)
        return analyzeFallbackUg(raw, norm)
    }

    private fun buildClosedEntry(raw: String, spec: UgClosedSpec): UniversalEntry {
        val cards = enrichCardsUg(cardsForIds(spec.cardIds), spec.pos)
        val unote = ugLex(spec.lemma).firstOrNull()?.usageNotes.orEmpty()
        val sub = spec.features["case"] ?: spec.features["pol"] ?: ""
        return buildUgEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = spec.pos,
            shortGloss = spec.gloss,
            senses = listOf(spec.gloss),
            cards = cards,
            reading = romanizeUg(raw),
            subpos = sub,
            features = spec.features,
            meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
        )
    }

    private fun buildDirectLexEntry(
        raw: String,
        b: GrammarLexRow,
        includeNote: Boolean,
    ): UniversalEntry =
        buildUgEntry(
            surface = raw,
            lemma = b.lemma,
            pos = b.pos,
            shortGloss = b.shortGloss,
            senses = splitSenses(b.senses),
            cards = enrichCardsUg(emptyList(), b.pos),
            reading = romanizeUg(raw),
            subpos = b.subpos,
            meta =
                V2NotesConcepts(
                    usageNotes = b.usageNotes,
                    extraNote = if (includeNote) b.preferredNote else "",
                ),
        )

    private fun buildInflEntry(raw: String, row: GrammarInflRow): UniversalEntry {
        val lemAll = ugLex(foldUg(row.lemma))
        val b = lemAll.firstOrNull { it.pos == row.pos } ?: lemAll.firstOrNull()
        val ps = row.features.split(';').toSet()
        val fdict = LinkedHashMap<String, String>()
        val cids = mutableListOf<String>()
        for ((ctag, cc, cid) in INFL_CASE_TAGS) {
            if (ctag in ps) {
                fdict["case"] = cc
                cids += cid
                break
            }
        }
        if ("PL" in ps && (row.pos == "noun" || row.pos == "pron")) {
            fdict["num"] = "pl"
            cids += "ug:suff:plural"
        }
        val cards = enrichCardsUg(cardsForIds(cids), row.pos)
        val short = b?.shortGloss ?: romanizeUg(row.lemma)
        val senses = b?.let { splitSenses(it.senses) } ?: listOf(row.lemma)
        return buildUgEntry(
            surface = raw,
            lemma = row.lemma,
            pos = row.pos,
            shortGloss = short,
            senses = senses,
            cards = cards,
            reading = romanizeUg(raw),
            subpos = fdict.values.joinToString(" "),
            features = fdict,
            meta = V2NotesConcepts(usageNotes = b?.usageNotes.orEmpty()),
        )
    }

    private fun analyzeFallbackUg(raw: String, norm: String): UniversalEntry? {
        if (!UG_FALLBACK_CHAR_RE.containsMatchIn(norm)) return null
        for (kr in UG_SLOT_CASE) {
            if (norm.endsWith(kr.suffix) && norm.length > kr.suffix.length + 1) {
                val st = norm.dropLast(kr.suffix.length)
                val stRom = romanizeUg(st)
                return buildUgEntry(
                    surface = raw,
                    lemma = st,
                    pos = "noun",
                    shortGloss = stRom.take(18),
                    senses = listOf("${kr.gloss} of $st ($stRom)"),
                    cards = cardsForIds(kr.cardId),
                    reading = romanizeUg(raw),
                    subpos = kr.code,
                    morphemes =
                        listOf(
                            MorphemePiece(st, stRom, "noun"),
                            MorphemePiece("-${kr.suffix}", kr.gloss, "case"),
                        ),
                    features = mapOf("case" to kr.code),
                )
            }
        }
        val normRom = romanizeUg(norm)
        return buildUgEntry(
            surface = raw,
            lemma = norm,
            pos = "noun",
            shortGloss = normRom.take(18),
            senses = listOf("Uyghur term ($normRom)"),
            cards = cardsForIds("ug:pos:noun_adj_adv"),
            reading = romanizeUg(raw),
        )
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "noun" to "ug:pos:noun_adj_adv",
                "propn" to "ug:pos:noun_adj_adv",
                "adj" to "ug:pos:noun_adj_adv",
                "adv" to "ug:pos:noun_adj_adv",
                "verb" to "ug:tense:PRES_FUT",
                "aux" to "ug:tense:EVID",
                "pron" to "ug:pron:politeness",
                "det" to "ug:pos:noun_adj_adv",
                "prep" to "ug:postp:core",
                "conj" to "ug:conj:core",
                "conj_sub" to "ug:conj:core",
                "part" to "ug:part:q_mu_chu",
                "num" to "ug:pos:noun_adj_adv",
                "intj" to "ug:script:kona_uly",
            )
        private val BACK_INFS = listOf("ماق", "مەك")
        private val FRONT_INFS = listOf("مەك", "ماق")
        private val NOMINAL_POS = setOf("noun", "adj", "propn", "pron", "num", "adv")
        private val CASE_CODES = setOf("gen", "acc", "dat", "loc", "abl", "loc_rel")
        private val VERB_FIRST_SUFS =
            listOf(
                "ۋاتىمەن",
                "ۋاتىسىز",
                "ۋاتىدۇ",
                "پتۇ",
                "ايلى",
                "ەيلى",
                "الايمەن",
                "الايمىز",
                "ەلەيمەن",
                "ەلەيمىز",
                "ىپ",
                "ۇپ",
                "ۈپ",
                "دۇم",
                "دۈم",
                "دۇق",
                "دۈك",
                "مىدى",
            )
        private val INFL_CASE_TAGS =
            listOf(
                Triple("ACC", "acc", "ug:case:ACC"),
                Triple("GEN", "gen", "ug:case:GEN"),
                Triple("DAT", "dat", "ug:case:DAT"),
                Triple("LOC", "loc", "ug:case:LOC"),
                Triple("ABL", "abl", "ug:case:ABL"),
            )
    }
}
