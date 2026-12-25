package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.EoGrammarRules.CLOSED_EXACT_EO
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_ATTRIBUTION
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_CORRELATIVES
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_CORR_ENDINGS
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_CORR_PREFIXES
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_PARTICIPLES
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_PREFIXES
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_PRONOUNS
import co.fallsoft.vipi.immersion.EoGrammarRules.EO_SUFFIXES
import co.fallsoft.vipi.immersion.EoGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.EoGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.EoGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.EoGrammarRules.TOKEN_RE_EO
import co.fallsoft.vipi.immersion.EoGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.EoGrammarRules.foldEo
import java.io.File
import java.util.Locale

private data class EoVerbEndingSpec(
    val suffix: String,
    val label: String,
    val features: Map<String, String>,
    val cardId: String,
)

private data class EoPtcpEndSpec(
    val end: String,
    val pos: String,
    val features: Map<String, String>,
)

private data class EoNominalEndSpec(
    val suffix: String,
    val pos: String,
    val lemEnd: String,
    val features: Map<String, String>,
    val baseCardId: String,
)

/**
 * Offline Esperanto (`eo`) 100% deterministic morphological, correlative (`tabelvortoj`),
 * 6-participle, and affix-decomposition analyzer backed by `vipi-grammar-db-2`.
 */
internal class EoGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = EO_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("eo", dbFile))

    private fun eoLex(norm: String): List<GrammarLexRow> =
        queryLexWave7(norm, limit = 8, matchTheLetter = true)

    private fun lookupRootGloss(root: String): Triple<String, List<String>, String> {
        for (end in ROOT_ENDS) {
            val lr = eoLex(root + end)
            if (lr.isNotEmpty()) {
                val b = lr[0]
                return Triple(b.shortGloss, splitSenses(b.senses), b.usageNotes)
            }
        }
        return Triple("", emptyList(), "")
    }

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_EO) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        NUM_RE.matches(v) -> "num_tok"
                        LETTER_RE.containsMatchIn(v) -> "word"
                        else -> "other"
                    }
                listOf(V2RawPiece(kind, v, st, en))
            }

        val wIdxs =
            rawPieces.indices.filter {
                rawPieces[it].kind == "word" || rawPieces[it].kind == "num_tok"
            }
        val p2ord = HashMap<Int, Int>(wIdxs.size)
        for ((ord, pi) in wIdxs.withIndex()) p2ord[pi] = ord

        val tokens = mutableListOf<UniversalToken>()
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((pi, piece) in rawPieces.withIndex()) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "eo:pos:noun_o")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val nextNorm =
                        if (wo + 1 < wIdxs.size) foldEo(rawPieces[wIdxs[wo + 1]].raw) else ""
                    tokens += resolveEoWordToken(piece, nextNorm, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val tokJoined = wordIdxs.joinToString(" ") { foldEo(tokens[it].raw) }
        val phrases = matchPhrases(tokJoined = tokJoined)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveEoWordToken(
        piece: V2RawPiece,
        nextNorm: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val lowRaw = piece.raw.lowercase(Locale.ROOT)
        val norm = foldEo(piece.raw)
        var rm = support.regMarkers[lowRaw] ?: support.regMarkers[norm]
        if (rm != null && rm.variety == "XSYS" && lowRaw == norm) rm = null
        if (rm == null && lowRaw != norm) rm = support.regMarkers["cxu"]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim = analyzeWord(piece.raw, nextNorm) ?: rm?.let { buildRegFallback(piece.raw, it) }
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

    private fun buildEoEntry(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cards: List<UniversalCard>,
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry {
        val par =
            if (pos == "verb" && lemma.endsWith("i")) {
                val base = lemma.dropLast(1)
                mapOf(
                    "inf" to lemma,
                    "pres" to "${base}as",
                    "past" to "${base}is",
                    "fut" to "${base}os",
                    "cond" to "${base}us",
                    "vol" to "${base}u",
                )
            } else {
                emptyMap()
            }
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses,
                cards = cards,
                reading = "",
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm = par,
                meta = meta.copy(conceptPos = meta.conceptPos ?: pos),
            )
        )
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildEoEntry(
            surface = raw,
            lemma = rm.stdEquiv.substringBefore(" / "),
            pos = "intj",
            shortGloss = rm.stdEquiv.take(18),
            senses = listOf(rm.note),
            cards = cardsForIds("eo:pos:adv_e"),
            subpos = vLow,
            features = mapOf("register" to vLow),
            meta = V2NotesConcepts(extraNote = rm.note),
        )
    }

    private fun decomposeAffixes(
        stem: String
    ): Triple<MutableList<MorphemePiece>, List<String>, String> {
        val prefs = mutableListOf<EoAffixRule>()
        val sufs = mutableListOf<EoAffixRule>()
        var cur = stem
        repeat(2) {
            val hit = findMatchingPrefix(cur) ?: return@repeat
            prefs += hit
            cur = cur.substring(hit.form.length)
        }
        repeat(2) {
            val hit =
                EO_SUFFIXES.firstOrNull { sf ->
                    cur.endsWith(sf.form) &&
                        cur.length - sf.form.length >= 2 &&
                        lookupRootGloss(cur.dropLast(sf.form.length)).first.isNotEmpty()
                } ?: return@repeat
            sufs += hit
            cur = cur.dropLast(hit.form.length)
        }
        sufs.reverse()
        val rGl = lookupRootGloss(cur).first
        val morphs = mutableListOf<MorphemePiece>()
        val cids = mutableListOf<String>()
        for (pf in prefs) {
            morphs += MorphemePiece("${pf.form}-", pf.gloss, "prefix")
            cids += pf.cardId
        }
        morphs += MorphemePiece(cur, rGl.ifEmpty { cur }, "root")
        for (sf in sufs) {
            morphs += MorphemePiece("-${sf.form}-", sf.gloss, "suffix")
            cids += sf.cardId
        }
        return Triple(morphs, cids, rGl)
    }

    private fun findMatchingPrefix(cur: String): EoAffixRule? {
        for (pf in EO_PREFIXES) {
            if (!cur.startsWith(pf.form) || cur.length - pf.form.length < 2) continue
            val rem = cur.substring(pf.form.length)
            if (lookupRootGloss(rem).first.isNotEmpty()) return pf
            val withSuf = EO_SUFFIXES.any { sf ->
                rem.endsWith(sf.form) &&
                    rem.length - sf.form.length >= 2 &&
                    lookupRootGloss(rem.dropLast(sf.form.length)).first.isNotEmpty()
            }
            if (withSuf) return pf
        }
        return null
    }

    private fun analyzeWord(raw: String, nextNorm: String): UniversalEntry? {
        val norm = foldEo(raw)
        CLOSED_EXACT_EO[norm]?.let {
            return buildClosedEntry(raw, it)
        }
        analyzePronounEo(raw, norm)?.let {
            return it
        }
        analyzeCorrelativeEo(raw, norm, nextNorm)?.let {
            return it
        }
        analyzeVerbEo(raw, norm)?.let {
            return it
        }
        analyzeParticipleEo(raw, norm)?.let {
            return it
        }
        analyzeNominalEo(raw, norm)?.let {
            return it
        }
        val lr = eoLex(norm)
        if (lr.isNotEmpty()) {
            val b = lr[0]
            return buildEoEntry(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = cardsForIds("eo:pos:noun_o"),
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes),
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildEoEntry(
                surface = raw,
                lemma = raw,
                pos = "propn",
                shortGloss = raw.take(18),
                senses = listOf("proper noun ($raw)"),
                cards = cardsForIds("eo:pos:noun_o"),
                subpos = "name",
            )
        }
        return null
    }

    private fun buildClosedEntry(raw: String, spec: EoClosedSpec): UniversalEntry {
        val unote = eoLex(spec.lemma).firstOrNull()?.usageNotes.orEmpty()
        return buildEoEntry(
            surface = raw,
            lemma = spec.lemma,
            pos = spec.pos,
            shortGloss = spec.gloss,
            senses = listOf(spec.gloss),
            cards = cardsForIds(spec.cardIds),
            subpos = spec.features["mood"].orEmpty(),
            features = spec.features,
            meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
        )
    }

    private fun analyzePronounEo(raw: String, norm: String): UniversalEntry? {
        val isAcc = norm.endsWith("n") && norm.dropLast(1) in EO_PRONOUNS
        val pbaseDirect = if (isAcc) norm.dropLast(1) else norm
        EO_PRONOUNS[pbaseDirect]?.let { (pgl, ptag) ->
            val cids =
                if (isAcc) listOf("eo:pron:core", "eo:case:ACC_N") else listOf("eo:pron:core")
            val unote = eoLex(pbaseDirect).firstOrNull()?.usageNotes.orEmpty()
            val morphs =
                listOf(MorphemePiece(pbaseDirect, pgl, "pron")) +
                    if (isAcc) listOf(MorphemePiece("-n", "acc.", "suffix")) else emptyList()
            val accSuffix = if (isAcc) ", acc." else ""
            val per = if (ptag[0].isDigit()) ptag[0].toString() else "3"
            return buildEoEntry(
                surface = raw,
                lemma = pbaseDirect,
                pos = "pron",
                shortGloss = pgl,
                senses = listOf("$pgl ($ptag$accSuffix)"),
                cards = cardsForIds(cids),
                subpos = "$ptag ${if (isAcc) "acc" else "nom"}".trim(),
                morphemes = morphs,
                features = mapOf("per" to per, "case" to if (isAcc) "acc" else "nom"),
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        }
        for ((asuf, afd, albl) in POSS_ENDINGS) {
            if (!norm.endsWith(asuf)) continue
            val pbase = norm.dropLast(asuf.length)
            val (pgl, _) = EO_PRONOUNS[pbase] ?: continue
            val cids = mutableListOf("eo:pron:core", "eo:pos:adj_a")
            val morphs =
                mutableListOf(
                    MorphemePiece(pbase, pgl, "pron"),
                    MorphemePiece("-a", "poss. adj.", "suffix"),
                )
            if ('j' in asuf) {
                cids += "eo:num:plural_j"
                morphs += MorphemePiece("-j", "plural", "suffix")
            }
            if ('n' in asuf) {
                cids += "eo:case:ACC_N"
                morphs += MorphemePiece("-n", "acc.", "suffix")
            }
            val exc = mutableListOf("eo:pos_endings")
            if (asuf.length > 1) exc += "eo:plural_j_accusative_n"
            return buildEoEntry(
                surface = raw,
                lemma = "${pbase}a",
                pos = "pron",
                shortGloss = "$pgl (poss.)",
                senses = listOf("possessive of $pbase ($albl)"),
                cards = cardsForIds(cids),
                subpos = albl,
                morphemes = morphs,
                features = mapOf("poss" to "yes") + afd,
                meta = V2NotesConcepts(extraConcepts = exc),
            )
        }
        return null
    }

    private fun analyzeCorrelativeEo(
        raw: String,
        norm: String,
        nextNorm: String,
    ): UniversalEntry? {
        var cBase = norm
        var hasJ = false
        var hasN = false
        when {
            cBase.endsWith("jn") && cBase.length >= 4 -> {
                cBase = cBase.dropLast(2)
                hasJ = true
                hasN = true
            }
            cBase.endsWith("n") &&
                EO_CORRELATIVES[cBase.dropLast(1)]?.endingPart in CORR_ACC_ENDS -> {
                cBase = cBase.dropLast(1)
                hasN = true
            }
            cBase.endsWith("j") &&
                EO_CORRELATIVES[cBase.dropLast(1)]?.endingPart in CORR_PL_ENDS -> {
                cBase = cBase.dropLast(1)
                hasJ = true
            }
        }
        val spec = EO_CORRELATIVES[cBase] ?: return null
        var cpos = spec.pos
        if (spec.endingPart == "u" && !looksLikeEoNominal(nextNorm)) {
            if (spec.prefixPart in STANDALONE_PRON_PREFS) cpos = "pron"
        }
        val (pRole, pMean) = EO_CORR_PREFIXES[spec.prefixPart] ?: ("" to "")
        val eRole = EO_CORR_ENDINGS[spec.endingPart]?.second.orEmpty()
        val morphs =
            mutableListOf(
                MorphemePiece("${spec.prefixPart}-", "$pMean ($pRole)", "corr_prefix"),
                MorphemePiece("-${spec.endingPart}", eRole, "corr_ending"),
            )
        val cids = mutableListOf("eo:corr:tabelvortoj")
        val feats = LinkedHashMap<String, String>()
        feats["correlative"] = "${spec.prefixPart}+${spec.endingPart}"
        if (hasJ) {
            morphs += MorphemePiece("-j", "plural", "suffix")
            cids += "eo:num:plural_j"
            feats["num"] = "pl"
        }
        if (hasN) {
            val nGl = if (spec.endingPart == "e") "direction (-ward)" else "acc."
            morphs += MorphemePiece("-n", nGl, "suffix")
            cids += "eo:case:ACC_N"
            feats["case"] = "acc"
        }
        val shortGl =
            (if (spec.endingPart == "e" && hasN) "to ${spec.gloss}" else spec.gloss).take(18)
        return buildEoEntry(
            surface = raw,
            lemma = cBase,
            pos = cpos,
            shortGloss = shortGl,
            senses =
                listOf(
                    "Esperanto correlative (${spec.prefixPart}- [$pRole] + -${spec.endingPart} [$eRole])"
                ),
            cards = cardsForIds(cids),
            subpos = "tabelvorto (${spec.prefixPart}-${spec.endingPart})",
            morphemes = morphs,
            features = feats,
            meta =
                V2NotesConcepts(
                    extraNote =
                        "45-cell tabelvortoj matrix: ${spec.prefixPart}- ($pMean) + -${spec.endingPart} ($eRole).",
                    extraConcepts = listOf("eo:correlatives_table"),
                ),
        )
    }

    private fun looksLikeEoNominal(nextNorm: String): Boolean =
        nextNorm.isNotEmpty() && CORR_NOMINAL_NEXT_ENDS.any(nextNorm::endsWith)

    private fun analyzeVerbEo(raw: String, norm: String): UniversalEntry? {
        for (v in VERB_ENDINGS) {
            if (!norm.endsWith(v.suffix) || norm.length <= v.suffix.length + 1) continue
            val vstem = norm.dropLast(v.suffix.length)
            val vlem = "${vstem}i"
            val lr = eoLex(vlem)
            val (morphs, afxCids, rGl) = decomposeAffixes(vstem)
            morphs += MorphemePiece("-${v.suffix}", v.label, "verb_ending")
            val b = lr.firstOrNull()
            val short = b?.shortGloss ?: rGl.ifEmpty { vlem }
            val senses = b?.let { splitSenses(it.senses) } ?: listOf("${v.label} of $vlem")
            val unote = b?.usageNotes.orEmpty()
            val exc = mutableListOf("eo:pos_endings", "eo:tense_mood_participles")
            if (afxCids.isNotEmpty()) exc += "eo:derivational_affixes"
            return buildEoEntry(
                surface = raw,
                lemma = vlem,
                pos = "verb",
                shortGloss = short,
                senses = senses,
                cards = cardsForIds(listOf(v.cardId) + afxCids),
                subpos = v.label,
                morphemes = morphs,
                features = v.features,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exc),
            )
        }
        return null
    }

    private fun analyzeParticipleEo(raw: String, norm: String): UniversalEntry? {
        for (pr in EO_PARTICIPLES) {
            for (pe in PTCP_ENDINGS) {
                val fullSuf = pr.tag + pe.end
                if (!norm.endsWith(fullSuf) || norm.length < fullSuf.length + 2) continue
                val vstem = norm.dropLast(fullSuf.length)
                val vLex = eoLex("${vstem}i").filter { it.pos == "verb" }
                if (vLex.isEmpty()) continue
                val stemNoEnd = norm.dropLast(pe.end.length)
                val nLex = eoLex(stemNoEnd + if (pe.pos == "noun") "o" else "a")
                if (pe.pos == "noun" && vstem.length <= 2 && nLex.isNotEmpty()) continue
                val lem = if (pe.pos == "noun") "${stemNoEnd}o" else "${vstem}i"
                val baseRow = if (pe.pos == "noun" && nLex.isNotEmpty()) nLex[0] else vLex[0]
                val (morphs, afxCids, _) = decomposeAffixes(vstem)
                morphs += MorphemePiece("-${pr.tag}-", pr.label, "participle")
                morphs += MorphemePiece("-${pe.end}", pe.pos, "ending")
                val cids = mutableListOf("eo:ptcp:six")
                cids += afxCids
                if ('j' in pe.end) cids += "eo:num:plural_j"
                if ('n' in pe.end) cids += "eo:case:ACC_N"
                val feats = LinkedHashMap<String, String>()
                feats["tense"] = pr.tense
                feats["voice"] = pr.voice
                feats.putAll(pe.features)
                return buildEoEntry(
                    surface = raw,
                    lemma = lem,
                    pos = pe.pos,
                    shortGloss = baseRow.shortGloss,
                    senses = splitSenses(baseRow.senses),
                    cards = cardsForIds(cids),
                    subpos = pr.label,
                    morphemes = morphs,
                    features = feats,
                    meta = V2NotesConcepts(extraConcepts = listOf("eo:tense_mood_participles")),
                )
            }
        }
        return null
    }

    private fun analyzeNominalEo(raw: String, norm: String): UniversalEntry? {
        for (ne in NOMINAL_ENDINGS) {
            if (!norm.endsWith(ne.suffix) || norm.length <= ne.suffix.length + 1) continue
            val stem = norm.dropLast(ne.suffix.length)
            var lem = stem + ne.lemEnd
            var epos = ne.pos
            val isPropn =
                epos == "noun" &&
                    raw.isNotEmpty() &&
                    raw[0].isUpperCase() &&
                    (lem in KNOWN_EO_PROPNS || eoLex(lem).any { it.pos == "propn" })
            if (isPropn) {
                epos = "propn"
                lem = raw.dropLast(minOf(ne.suffix.length, raw.length)) + "o"
            }
            val lr = eoLex(foldEo(lem))
            val (morphs, afxCids, rGl) = decomposeAffixes(stem)
            morphs += MorphemePiece("-${ne.lemEnd}", epos, "pos_ending")
            val cids = mutableListOf(ne.baseCardId)
            cids += afxCids
            if ('j' in ne.suffix) {
                morphs += MorphemePiece("-j", "plural", "suffix")
                cids += "eo:num:plural_j"
            }
            if ('n' in ne.suffix) {
                val nGl = if (ne.lemEnd == "e") "direction (-ward)" else "acc."
                morphs += MorphemePiece("-n", nGl, "suffix")
                cids += "eo:case:ACC_N"
            }
            val b = lr.firstOrNull()
            val short = b?.shortGloss ?: rGl.ifEmpty { lem }
            val senses = b?.let { splitSenses(it.senses) } ?: listOf("Esperanto $epos ($lem)")
            val unote = b?.usageNotes.orEmpty()
            val exc = mutableListOf("eo:pos_endings")
            if (ne.suffix.length > 1) exc += "eo:plural_j_accusative_n"
            if (afxCids.isNotEmpty()) exc += "eo:derivational_affixes"
            val sub =
                listOfNotNull(ne.features["case"], ne.features["num"])
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
            return buildEoEntry(
                surface = raw,
                lemma = lem,
                pos = epos,
                shortGloss = short,
                senses = senses,
                cards = cardsForIds(cids),
                subpos = sub,
                morphemes = morphs,
                features = ne.features,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = exc),
            )
        }
        return null
    }

    companion object {
        private val ROOT_ENDS = listOf("i", "o", "a", "e")
        private val CORR_ACC_ENDS = setOf("u", "o", "a", "e")
        private val CORR_PL_ENDS = setOf("u", "a")
        private val STANDALONE_PRON_PREFS = setOf("ki", "i", "neni")
        private val CORR_NOMINAL_NEXT_ENDS = listOf("o", "oj", "on", "ojn", "a", "aj", "an", "ajn")
        private val KNOWN_EO_PROPNS = setOf("esperanto", "prago", "eŭropo", "berlino", "parizo")

        private val POSS_ENDINGS =
            listOf(
                Triple("ajn", mapOf("num" to "pl", "case" to "acc"), "poss. acc.pl"),
                Triple("an", mapOf("num" to "sg", "case" to "acc"), "poss. acc.sg"),
                Triple("aj", mapOf("num" to "pl", "case" to "nom"), "poss. pl"),
                Triple("a", mapOf("num" to "sg", "case" to "nom"), "poss. sg"),
            )

        private val VERB_ENDINGS =
            listOf(
                EoVerbEndingSpec(
                    "as",
                    "present",
                    mapOf("tense" to "pres", "mood" to "ind"),
                    "eo:tense:PRES_AS",
                ),
                EoVerbEndingSpec(
                    "is",
                    "past",
                    mapOf("tense" to "past", "mood" to "ind"),
                    "eo:tense:PAST_IS",
                ),
                EoVerbEndingSpec(
                    "os",
                    "future",
                    mapOf("tense" to "fut", "mood" to "ind"),
                    "eo:tense:FUT_OS",
                ),
                EoVerbEndingSpec("us", "conditional", mapOf("mood" to "cond"), "eo:mood:COND_US"),
                EoVerbEndingSpec("i", "infinitive", mapOf("form" to "inf"), "eo:verb:INF_I"),
                EoVerbEndingSpec("u", "volitive / imp.", mapOf("mood" to "vol"), "eo:mood:VOL_U"),
            )

        private val PTCP_ENDINGS =
            listOf(
                EoPtcpEndSpec(
                    "ajn",
                    "verb",
                    mapOf("num" to "pl", "case" to "acc", "form" to "ptcp"),
                ),
                EoPtcpEndSpec(
                    "an",
                    "verb",
                    mapOf("num" to "sg", "case" to "acc", "form" to "ptcp"),
                ),
                EoPtcpEndSpec(
                    "aj",
                    "verb",
                    mapOf("num" to "pl", "case" to "nom", "form" to "ptcp"),
                ),
                EoPtcpEndSpec("a", "verb", mapOf("num" to "sg", "case" to "nom", "form" to "ptcp")),
                EoPtcpEndSpec("e", "adv", mapOf("form" to "ptcp_adv")),
                EoPtcpEndSpec("ojn", "noun", mapOf("num" to "pl", "case" to "acc")),
                EoPtcpEndSpec("on", "noun", mapOf("num" to "sg", "case" to "acc")),
                EoPtcpEndSpec("oj", "noun", mapOf("num" to "pl", "case" to "nom")),
                EoPtcpEndSpec("o", "noun", mapOf("num" to "sg", "case" to "nom")),
            )

        private val NOMINAL_ENDINGS =
            listOf(
                EoNominalEndSpec(
                    "ojn",
                    "noun",
                    "o",
                    mapOf("num" to "pl", "case" to "acc"),
                    "eo:pos:noun_o",
                ),
                EoNominalEndSpec(
                    "on",
                    "noun",
                    "o",
                    mapOf("num" to "sg", "case" to "acc"),
                    "eo:pos:noun_o",
                ),
                EoNominalEndSpec(
                    "oj",
                    "noun",
                    "o",
                    mapOf("num" to "pl", "case" to "nom"),
                    "eo:pos:noun_o",
                ),
                EoNominalEndSpec(
                    "o",
                    "noun",
                    "o",
                    mapOf("num" to "sg", "case" to "nom"),
                    "eo:pos:noun_o",
                ),
                EoNominalEndSpec(
                    "ajn",
                    "adj",
                    "a",
                    mapOf("num" to "pl", "case" to "acc"),
                    "eo:pos:adj_a",
                ),
                EoNominalEndSpec(
                    "an",
                    "adj",
                    "a",
                    mapOf("num" to "sg", "case" to "acc"),
                    "eo:pos:adj_a",
                ),
                EoNominalEndSpec(
                    "aj",
                    "adj",
                    "a",
                    mapOf("num" to "pl", "case" to "nom"),
                    "eo:pos:adj_a",
                ),
                EoNominalEndSpec(
                    "a",
                    "adj",
                    "a",
                    mapOf("num" to "sg", "case" to "nom"),
                    "eo:pos:adj_a",
                ),
                EoNominalEndSpec(
                    "en",
                    "adv",
                    "e",
                    mapOf("case" to "acc", "dir" to "motion"),
                    "eo:pos:adv_e",
                ),
                EoNominalEndSpec("e", "adv", "e", emptyMap(), "eo:pos:adv_e"),
            )
    }
}
