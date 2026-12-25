package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.PlGrammarRules.BYC_FORMS_PL
import co.fallsoft.vipi.immersion.PlGrammarRules.CASE_SUFFIXES_PL
import co.fallsoft.vipi.immersion.PlGrammarRules.CLOSED_EXACT_PL
import co.fallsoft.vipi.immersion.PlGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.PlGrammarRules.MOBILE_HOST_CLITICS_PL
import co.fallsoft.vipi.immersion.PlGrammarRules.PAN_PANI_FORMS
import co.fallsoft.vipi.immersion.PlGrammarRules.PREP_CASES_PL
import co.fallsoft.vipi.immersion.PlGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.PlGrammarRules.RAW_CHUNK_RE
import co.fallsoft.vipi.immersion.PlGrammarRules.VERB_MOBILE_ENDINGS_PL
import co.fallsoft.vipi.immersion.PlGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.PlGrammarRules.foldPl
import co.fallsoft.vipi.immersion.PlGrammarRules.humanPlFeats
import java.io.File
import java.util.Locale

/** Offline Polish (`pl`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class PlGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("pl", dbFile))

    private fun plLex(norm: String): List<GrammarLexRow> = queryLexWave4(norm, closedFreqCap = 700)

    private fun plInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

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

        for (piece in rawPieces) {
            when (piece.kind) {
                "protected",
                "punct",
                "other" ->
                    tokens +=
                        UniversalToken(piece.kind, piece.raw, piece.startUtf16, piece.endUtf16)
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "pl:pos:propn_num")
                else -> {
                    val norm = foldPl(piece.raw)
                    var rm = support.regMarkers[norm]
                    if (
                        rm != null && norm == "dobra" && piece.raw.lowercase(Locale.ROOT) == "dobrą"
                    ) {
                        rm = null
                    }
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val sentStart = isSentenceStart(tokens, END_PUNCTS)
                    val prim = analyzeWord(piece.raw, sentStart, depth = 0)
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

        val wToks = tokens.filter { it.kind == "word" }
        val joined = wToks.joinToString(" ") { foldPl(it.raw) }
        val phrases = matchPhrases(joined)
        val (constructions, hasPanPani) = detectConstructions(wToks)
        val lemsSeen = wToks.mapNotNull { it.primary?.lemma }.toSet()
        val regStatus =
            when {
                regFlags.isNotEmpty() -> "chat_slang_detected"
                hasPanPani -> "formal_pan_pani"
                "ty" in lemsSeen || "twój" in lemsSeen -> "informal_ty"
                else -> "standard"
            }
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(
        base: List<UniversalCard>,
        low: String,
        norm: String,
        pos: String,
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        fun push(cid: String) {
            val card = support.cards[cid] ?: return
            if (seen.add(cid)) out += card
        }
        if (low == "się" || norm == "sie") push("pl:refl:sie")
        if (out.isNotEmpty()) return out
        when {
            pos == "prep" -> push("pl:prep:core")
            pos in setOf("conj", "conj_sub") -> push("pl:conj:core")
            pos == "part" -> push("pl:part:core")
            pos == "pron" -> push("pl:pron:core")
            pos in setOf("adj", "det") -> push("pl:pos:adj")
            pos in setOf("adv", "intj") -> push("pl:pos:adv")
            pos in setOf("propn", "num") -> push("pl:pos:propn_num")
            pos in setOf("verb", "aux") ->
                push(if (low.endsWith("ć") || low.endsWith("c")) "pl:form:NFIN" else "pl:tense:PRS")
            else -> {
                push("pl:pos:noun")
                push("pl:case:NOM")
            }
        }
        return out
    }

    private fun analyzeWord(raw: String, isSentStart: Boolean, depth: Int): UniversalEntry? {
        val low = raw.lowercase(Locale.ROOT)
        val norm = foldPl(raw)
        analyzeHostOrPoliteOrByc(raw, low, isSentStart)?.let {
            return it
        }
        tryMobileCliticVerb(raw, low)?.let {
            return it
        }
        analyzeClosedExact(raw, low, norm)?.let {
            return it
        }
        analyzeLexOrInfl(raw, low, norm)?.let {
            return it
        }
        tryPrefixOrFallback(raw, low, norm, depth)?.let {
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
                    cards = cardsForIds("pl:pos:propn_num"),
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw.take(18), "propn")),
                )
            )
        }
        return null
    }

    private fun analyzeHostOrPoliteOrByc(
        raw: String,
        low: String,
        isSentStart: Boolean,
    ): UniversalEntry? {
        MOBILE_HOST_CLITICS_PL[low]?.let { spec ->
            val secondCid = if (spec.features["mood"] == "cond") "pl:mood:COND" else "pl:conj:core"
            val basePart = raw.dropLast(spec.cliticSuffix.length)
            val perNum = "${spec.features["per"].orEmpty()}${spec.features["num"].orEmpty()}"
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = spec.lemma,
                    pos = spec.pos,
                    shortGloss = spec.gloss,
                    senses =
                        listOf(
                            "${spec.lemma} + mobile person/conditional clitic -${spec.cliticSuffix} (${spec.gloss})"
                        ),
                    cards = cardsForIds("pl:clitic:mobile", secondCid),
                    subpos = "+-${spec.cliticSuffix} clitic",
                    morphemes =
                        listOf(
                            MorphemePiece(basePart, spec.lemma, spec.pos),
                            MorphemePiece(spec.cliticSuffix, perNum, "clitic"),
                        ),
                    features = spec.features + ("mobile_clitic" to "yes"),
                    meta =
                        V2NotesConcepts(
                            extraNote =
                                "Mobile clitic -${spec.cliticSuffix} hopped forward onto “$basePart”, leaving the following -ł verb stem bare.",
                            extraConcepts = listOf("pl:mobile_clitics"),
                        ),
                )
            )
        }
        val pan = PAN_PANI_FORMS[low]
        if (
            pan != null &&
                raw.isNotEmpty() &&
                raw[0].isUpperCase() &&
                (!isSentStart || low in setOf("pani", "panią", "państwo", "pana", "panu", "panie"))
        ) {
            val cids =
                if (low == "panie") listOf("pl:reg:pan_pani", "pl:case:VOC")
                else listOf("pl:reg:pan_pani")
            val unote = firstUsageNote(plLex(foldPl(pan.lemma)))
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = pan.lemma.lowercase(Locale.ROOT),
                    pos = "pron",
                    shortGloss = pan.gloss,
                    senses =
                        listOf("polite 3rd-person Polish address ${pan.lemma} (${pan.caseTag})"),
                    cards = cardsForIds(cids),
                    subpos = "polite (${pan.caseTag})",
                    morphemes = listOf(MorphemePiece(raw, pan.gloss, "pron")),
                    features =
                        mapOf(
                            "case" to pan.caseTag.substringBefore('/'),
                            "politeness" to "pan_pani",
                        ),
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            extraConcepts = listOf("pl:pan_pani_register", "pl:seven_cases"),
                        ),
                )
            )
        }
        BYC_FORMS_PL[low]?.let { spec ->
            val tCid =
                when {
                    spec.features["tense"] == "past" -> "pl:tense:PST"
                    spec.features["tense"] == "fut" -> "pl:tense:FUT"
                    spec.features["mood"] == "imp" -> "pl:mood:IMP"
                    else -> "pl:tense:PRS"
                }
            val isMobPast =
                "past" in spec.subpos &&
                    listOf("em", "am", "eś", "aś", "śmy", "ście").any { low.endsWith(it) }
            val cids = if (isMobPast) listOf(tCid, "pl:clitic:mobile") else listOf(tCid)
            val unote = firstUsageNote(plLex("byc"))
            val short =
                when {
                    "fut" in spec.subpos -> "will be"
                    "past" in spec.subpos -> "was / were"
                    else -> "am / is / are"
                }
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = "być",
                    pos = "aux",
                    shortGloss = short,
                    senses = listOf("być (‘to be’) — ${spec.subpos}"),
                    cards = cardsForIds(cids),
                    subpos = spec.subpos,
                    morphemes = listOf(MorphemePiece(raw, "be (${spec.subpos})", "aux")),
                    features = spec.features,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote = unote,
                            conceptPos = "verb",
                            extraConcepts =
                                if (isMobPast) listOf("pl:mobile_clitics") else emptyList(),
                        ),
                )
            )
        }
        return null
    }

    private fun tryMobileCliticVerb(raw: String, low: String): UniversalEntry? {
        for (rule in VERB_MOBILE_ENDINGS_PL) {
            if (!low.endsWith(rule.suffix) || low.length - rule.suffix.length < 3) continue
            val stemL = low.dropLast(rule.suffix.length)
            if (listOf("ł", "ła", "ło", "li", "ły").none { stemL.endsWith(it) }) continue
            val infl = plInfl(foldPl(stemL)).filter { it.pos == "verb" }
            if (infl.isEmpty()) continue
            val exact = infl.firstOrNull { it.surf.lowercase(Locale.ROOT) == stemL } ?: infl.first()
            val lem = exact.lemma
            val lemRows = plLex(foldPl(lem))
            val base = lemRows.firstOrNull { it.pos == "verb" } ?: lemRows.firstOrNull()
            val short = base?.shortGloss ?: lem
            val unote = base?.usageNotes.orEmpty()
            val asp = if (base != null) extractJsonField(base.extraJson, "asp") else ""
            val cids =
                mutableListOf(
                    if (rule.features["mood"] == "cond") "pl:mood:COND" else "pl:tense:PST",
                    "pl:clitic:mobile",
                )
            if (asp == "pfv") cids += "pl:asp:PFV" else if (asp == "impf") cids += "pl:asp:IPFV"
            val fOut = LinkedHashMap(rule.features)
            when {
                stemL.endsWith("li") -> fOut["gen"] = "m.pers"
                stemL.endsWith("ła") -> fOut["gen"] = "f"
                stemL.endsWith("ł") -> fOut["gen"] = "m"
                stemL.endsWith("ło") -> fOut["gen"] = "n"
            }
            if (asp.isNotEmpty()) fOut["asp"] = asp
            val lbl =
                listOf(
                        "${fOut["per"].orEmpty()}${fOut["num"].orEmpty()}",
                        fOut["gen"].orEmpty(),
                        fOut["tense"].orEmpty(),
                        fOut["mood"].orEmpty(),
                        asp,
                    )
                    .filter(String::isNotEmpty)
                    .joinToString(" ")
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = lem,
                    pos = "verb",
                    shortGloss = short,
                    senses = if (base != null) base.senses.split(" | ").take(3) else listOf(lem),
                    cards = cardsForIds(cids),
                    subpos = lbl,
                    morphemes =
                        listOf(
                            MorphemePiece(
                                raw.dropLast(rule.suffix.length),
                                "$short (-ł stem)",
                                "verb",
                            )
                        ) + rule.morphemes,
                    features = fOut,
                    meta =
                        V2NotesConcepts(
                            usageNotes = unote,
                            extraNote =
                                unote.ifEmpty {
                                    "Gendered -ł stem + Polish mobile clitic (-${rule.suffix})."
                                },
                            extraConcepts =
                                listOf(
                                    "pl:mobile_clitics",
                                    if (fOut["gen"] == "m.pers") "pl:virile_gender"
                                    else "pl:aspect_pairs",
                                ),
                        ),
                )
            )
        }
        return null
    }

    private fun analyzeClosedExact(raw: String, low: String, norm: String): UniversalEntry? {
        val spec = CLOSED_EXACT_PL[low] ?: return null
        val prepGov = PREP_CASES_PL[low]
        val unote = firstUsageNote(plLex(foldPl(spec.lemma)))
        val extraC =
            when {
                low == "się" -> listOf("pl:reflexive_sie")
                spec.pos in setOf("prep", "pron", "det") -> listOf("pl:seven_cases")
                else -> emptyList()
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = spec.lemma,
                pos = spec.pos,
                shortGloss = spec.gloss,
                senses =
                    listOf(
                        "${spec.gloss} (${spec.lemma})" +
                            if (prepGov != null) " — governs $prepGov" else ""
                    ),
                cards = enrichCards(emptyList(), low, norm, spec.pos),
                subpos = if (prepGov != null) "+${prepGov.substringBefore(' ')}" else spec.subpos,
                morphemes = listOf(MorphemePiece(raw, spec.gloss, spec.pos)),
                meta =
                    V2NotesConcepts(usageNotes = unote, extraNote = unote, extraConcepts = extraC),
            )
        )
    }

    private fun analyzeLexOrInfl(raw: String, low: String, norm: String): UniversalEntry? {
        val bestLex =
            plLex(norm)
                .sortedWith(
                    compareBy(
                        { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val bestInfl = pickBestPlInfl(low, norm)
        if (bestInfl != null && shouldUsePlInfl(low, bestLex, bestInfl)) {
            return buildInflEntry(raw, low, norm, bestInfl)
        }
        if (bestLex != null) return buildLexEntry(raw, low, norm, bestLex, bestInfl)
        return null
    }

    private fun pickBestPlInfl(low: String, norm: String): GrammarInflRow? =
        plInfl(norm)
            .sortedWith(
                compareBy(
                    { if (it.surf.lowercase(Locale.ROOT) == low) 0 else 1 },
                    { if (it.pos == "verb") 0 else 1 },
                    {
                        if (
                            "NOM" in it.features ||
                                "ACC" in it.features ||
                                "PRS" in it.features ||
                                "PST" in it.features
                        )
                            0
                        else 1
                    },
                )
            )
            .firstOrNull()

    private fun shouldUsePlInfl(
        low: String,
        bestLex: GrammarLexRow?,
        bestInfl: GrammarInflRow,
    ): Boolean {
        val lexExact =
            bestLex != null &&
                bestLex.surf.lowercase(Locale.ROOT) == low &&
                !(bestLex.pos == "intj" && bestLex.freqRank > 5000)
        val inflExact = bestInfl.surf.lowercase(Locale.ROOT) == low
        if (!inflExact && lexExact) return false
        if (bestLex != null && lexExact) {
            if (
                bestInfl.pos != "verb" &&
                    bestLex.pos in setOf("prep", "conj", "part", "adv", "intj")
            )
                return false
            if (
                bestInfl.pos != "verb" &&
                    bestLex.pos in setOf("noun", "adj", "adv", "part") &&
                    bestLex.lemma.lowercase(Locale.ROOT) == low
            ) {
                return false
            }
        }
        return true
    }

    private fun buildInflEntry(
        raw: String,
        low: String,
        norm: String,
        row: GrammarInflRow,
    ): UniversalEntry {
        val allLem = plLex(foldPl(row.lemma))
        val lemRows = allLem.filter { it.pos == row.pos || it.pos == "propn" }.ifEmpty { allLem }
        val base =
            lemRows
                .sortedWith(
                    compareBy(
                        {
                            if (it.surf.lowercase(Locale.ROOT) == row.lemma.lowercase(Locale.ROOT))
                                0
                            else 1
                        },
                        { it.freqRank },
                    )
                )
                .firstOrNull()
        val pos =
            if (
                (base != null && base.pos == "propn") ||
                    (row.lemma.isNotEmpty() && row.lemma[0].isUpperCase())
            )
                "propn"
            else row.pos
        val asp = if (base != null) extractJsonField(base.extraJson, "asp") else ""
        val fr = humanPlFeats(row.features, asp)
        val cards = enrichCards(cardsForIds(fr.cardIds), low, norm, pos)
        val short = base?.shortGloss ?: row.lemma
        val unote = base?.usageNotes.orEmpty()
        val extraC = mutableListOf<String>()
        if (fr.features["case"] != null) extraC += "pl:seven_cases"
        else if (asp.isNotEmpty()) extraC += "pl:aspect_pairs"
        if (fr.features["gen"] == "m.pers") extraC += "pl:virile_gender"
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
                features = fr.features,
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
        low: String,
        norm: String,
        row: GrammarLexRow,
        bestInfl: GrammarInflRow?,
    ): UniversalEntry {
        val gen = extractJsonField(row.extraJson, "gen")
        val asp = extractJsonField(row.extraJson, "asp")
        var fDict = LinkedHashMap<String, String>()
        var cards = mutableListOf<UniversalCard>()
        var fLbl = row.subpos
        if (gen.isNotEmpty()) fDict["gen"] = gen
        if (asp.isNotEmpty()) {
            fDict["asp"] = asp
            support.cards[if (asp == "pfv") "pl:asp:PFV" else "pl:asp:IPFV"]?.let { cards += it }
        }
        if (row.pos == "verb" && bestInfl != null && bestInfl.surf.lowercase(Locale.ROOT) == low) {
            val fr = humanPlFeats(bestInfl.features, asp)
            fDict = LinkedHashMap(fr.features)
            cards = cardsForIds(fr.cardIds).toMutableList()
            fLbl = fr.label
        }
        val enriched = enrichCards(cards, low, norm, row.pos)
        val extraC =
            if (row.pos == "noun") listOf("pl:seven_cases")
            else if (asp.isNotEmpty()) listOf("pl:aspect_pairs") else emptyList()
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
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun tryPrefixOrFallback(
        raw: String,
        low: String,
        norm: String,
        depth: Int,
    ): UniversalEntry? {
        if (depth < 2 && low.startsWith("naj") && low.length >= 6) {
            val inner = analyzeWord(raw.substring(3), isSentStart = false, depth = depth + 1)
            if (inner != null && inner.pos in setOf("adj", "adv")) {
                return inner.copy(
                    surface = raw,
                    subpos = "sup",
                    shortGloss = ("most " + inner.shortGloss).take(18),
                    morphemes =
                        listOf(MorphemePiece("naj", "most (sup.)", "prefix")) + inner.morphemes,
                )
            }
        }
        if (depth < 2 && low.startsWith("nie") && low.length >= 6) {
            val inner = analyzeWord(raw.substring(3), isSentStart = false, depth = depth + 1)
            if (inner != null && inner.pos in setOf("adj", "adv", "noun", "verb")) {
                return inner.copy(
                    surface = raw,
                    lemma = "nie" + inner.lemma,
                    shortGloss = ("un-" + inner.shortGloss).take(18),
                    morphemes = listOf(MorphemePiece("nie", "not/un-", "prefix")) + inner.morphemes,
                )
            }
        }
        if (low.length >= 5 && (low.endsWith("no") || low.endsWith("to"))) {
            for (infEnd in listOf("ć", "ać", "ić", "yć")) {
                val b =
                    plLex(foldPl(low.dropLast(2) + infEnd)).firstOrNull { it.pos == "verb" }
                        ?: continue
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = b.lemma,
                        pos = "verb",
                        shortGloss = b.shortGloss,
                        senses =
                            listOf(
                                "impersonal past (-${low.takeLast(2)}) of ${b.lemma} (${b.shortGloss})"
                            ),
                        cards = cardsForIds("pl:form:PTCP"),
                        subpos = "impers. past",
                        morphemes =
                            listOf(
                                MorphemePiece(raw.dropLast(2), b.shortGloss, "verb"),
                                MorphemePiece(low.takeLast(2), "was ~ed", "suffix"),
                            ),
                        features = mapOf("form" to "impers", "tense" to "past"),
                        meta =
                            V2NotesConcepts(
                                extraNote =
                                    "Impersonal Polish past (-${low.takeLast(2)}) of ${b.lemma}.",
                                extraConcepts = listOf("core:passive"),
                            ),
                    )
                )
            }
        }
        return tryDeclensionFallback(raw, low, norm)
    }

    private fun tryDeclensionFallback(raw: String, low: String, norm: String): UniversalEntry? {
        if (norm.length < 5) return null
        val extraDecl = mutableListOf<Triple<String, String, String>>()
        if (low.endsWith("ości") && low.length >= 6)
            extraDecl += Triple(norm.dropLast(4) + "osc", "pl:case:GEN", "gen/dat/loc f (-ość)")
        if ((norm.endsWith("ii") || norm.endsWith("ji")) && norm.length >= 5)
            extraDecl += Triple(norm.dropLast(1) + "a", "pl:case:GEN", "gen/dat/loc f (-ia/-ja)")
        if (norm.endsWith("ej") && norm.length >= 5) {
            extraDecl += Triple(norm.dropLast(2) + "y", "pl:case:GEN", "gen/dat/loc f")
            extraDecl += Triple(norm.dropLast(2) + "i", "pl:case:GEN", "gen/dat/loc f")
        }
        for ((candN, caseCid, lbl) in extraDecl) {
            val b = plLex(candN).firstOrNull { it.pos in setOf("noun", "adj", "propn") } ?: continue
            return buildDeclEntry(raw, low, norm, b, caseCid, lbl, "gen")
        }
        for ((suf, caseCid, lbl) in CASE_SUFFIXES_PL) {
            val check = if (suf == "ą" || suf == "ę") low else norm
            if (!check.endsWith(suf) || check.length - suf.length < 3) continue
            val st = norm.dropLast(suf.length)
            for (add in listOf("", "y", "i", "a", "o", "ek")) {
                val b =
                    plLex(st + add).firstOrNull { it.pos in setOf("noun", "adj", "propn") }
                        ?: continue
                return buildDeclEntry(
                    raw,
                    low,
                    norm,
                    b,
                    caseCid,
                    lbl,
                    caseCid.substringAfterLast(':').lowercase(Locale.ROOT),
                )
            }
        }
        return null
    }

    private fun buildDeclEntry(
        raw: String,
        low: String,
        norm: String,
        b: GrammarLexRow,
        caseCid: String,
        lbl: String,
        caseVal: String,
    ): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cards = enrichCards(cardsForIds(caseCid), low, norm, b.pos),
                subpos = lbl,
                morphemes = listOf(MorphemePiece(raw, "${b.shortGloss} ($lbl)", b.pos)),
                features = mapOf("case" to caseVal),
                meta =
                    V2NotesConcepts(
                        extraNote = "Declined form ($lbl) of ${b.lemma}.",
                        extraConcepts = listOf("pl:seven_cases"),
                    ),
            )
        )

    companion object {
        private val END_PUNCTS = setOf(".", "!", "?", "„", "\"")
    }
}
