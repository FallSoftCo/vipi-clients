package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.MtGrammarRules.BROKEN_PL_RE
import co.fallsoft.vipi.immersion.MtGrammarRules.CLOSED_EXACT_MT
import co.fallsoft.vipi.immersion.MtGrammarRules.LETTER_RE
import co.fallsoft.vipi.immersion.MtGrammarRules.LOWER_LETTER_RE
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_APOS_PROCLITICS
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_ATTRIBUTION
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_DEF_ARTICLES
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_DUAL_NOUNS
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_ENCLITIC_PRONOUNS
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_FUSED_PREP_BASES
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_NEG_PREDICATES
import co.fallsoft.vipi.immersion.MtGrammarRules.MT_SUN_LETTERS
import co.fallsoft.vipi.immersion.MtGrammarRules.NUM_RE
import co.fallsoft.vipi.immersion.MtGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.MtGrammarRules.TOKEN_RE_MT
import co.fallsoft.vipi.immersion.MtGrammarRules.asciiFoldMt
import co.fallsoft.vipi.immersion.MtGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.MtGrammarRules.foldMt
import java.io.File
import java.util.Locale

/**
 * Offline Maltese (`mt`) sun-letter `il-` assimilation, `ma … -x` circumfix negation, dual `-ejn`,
 * enclitic pronoun, and Semitic root analyzer backed by `vipi-grammar-db-2`.
 */
internal class MtGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = MT_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("mt", dbFile))

    private fun mtLex(norm: String): List<GrammarLexRow> {
        val exact = queryLexWave6(norm, closedFreqCap = 0)
        if (exact.isNotEmpty()) return exact
        val asc = asciiFoldMt(norm)
        return if (asc != norm) queryLexWave6(asc, closedFreqCap = 0) else emptyList()
    }

    private fun mtInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 18)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_MT) { v, st, en ->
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "mt:pos:noun")
                else -> {
                    val wo = p2ord[pi] ?: 0
                    val prevNorm = if (wo > 0) foldMt(rawPieces[wIdxs[wo - 1]].raw) else ""
                    tokens += resolveMtWordToken(piece, prevNorm, regFlags)
                }
            }
        }

        val wordIdxs = tokens.indices.filter { tokens[it].kind == "word" }
        val rawAsc = asciiFoldMt(collapseWhitespace(text)).replace("'", "")
        val tokAsc = wordIdxs.joinToString(" ") { asciiFoldMt(tokens[it].raw).replace("'", "") }
        val phrases = matchPhrases(tokJoined = tokAsc, rawJoined = rawAsc, rawSubstringMatch = true)
        val constructions = detectConstructions(tokens, wordIdxs)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun resolveMtWordToken(
        piece: V2RawPiece,
        prevNorm: String,
        regFlags: MutableList<UniversalRegisterFlag>,
    ): UniversalToken {
        val norm = foldMt(piece.raw)
        val asc = asciiFoldMt(piece.raw)
        val rm = support.regMarkers[norm] ?: support.regMarkers[asc]
        if (rm != null) regFlags += rm.copy(surface = piece.raw)
        val prim = analyzeWord(piece.raw, prevNorm) ?: rm?.let { buildRegFallback(piece.raw, it) }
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

    private fun buildMtEntry(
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
        val effConceptPos =
            meta.conceptPos
                ?: when (pos) {
                    "aux" -> "verb"
                    "part_neg" -> "part"
                    else -> pos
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
                paradigm = emptyMap(),
                meta = meta.copy(conceptPos = effConceptPos),
            )
        )
    }

    private fun enrichCardsMt(
        base: List<UniversalCard>,
        pos: String,
        root: String = "",
    ): List<UniversalCard> {
        val out = base.toMutableList()
        val seen = out.mapTo(HashSet()) { it.cardId }
        if (root.isNotEmpty() && seen.add("mt:morph:root_pattern")) {
            support.cards["mt:morph:root_pattern"]?.let(out::add)
        }
        if (out.isNotEmpty()) return out
        val cid = FALLBACK_CARDS[pos] ?: "mt:pos:noun"
        if (seen.add(cid)) support.cards[cid]?.let(out::add)
        return out
    }

    private fun buildRegFallback(raw: String, rm: UniversalRegisterFlag): UniversalEntry {
        val vLow = rm.variety.lowercase(Locale.ROOT)
        return buildMtEntry(
            surface = raw,
            lemma = rm.stdEquiv.substringBefore(" / "),
            pos = "intj",
            shortGloss = rm.stdEquiv.take(18),
            senses = listOf(rm.note),
            cards = cardsForIds("mt:pos:adv"),
            subpos = vLow,
            features = mapOf("register" to vLow),
            meta = V2NotesConcepts(extraNote = rm.note),
        )
    }

    private fun analyzeWord(raw: String, prevNorm: String): UniversalEntry? {
        val norm = foldMt(raw)
        analyzeProcliticOrSpecialMt(raw, norm)?.let {
            return it
        }
        analyzeMorphPrefixedMt(raw, norm, prevNorm)?.let {
            return it
        }
        analyzeLexOrInflMt(raw, norm)?.let {
            return it
        }
        peelEncliticMt(raw, norm)?.let {
            return it
        }
        if (
            norm.startsWith("i") &&
                norm.length >= 4 &&
                norm[1] !in ASCII_VOWELS &&
                norm[2] !in ASCII_VOWELS
        ) {
            analyzeWord(norm.substring(1), "")?.let {
                return it
            }
        }
        return analyzeFallbackMt(raw, norm)
    }

    private fun analyzeProcliticOrSpecialMt(raw: String, norm: String): UniversalEntry? {
        MT_DEF_ARTICLES[norm]?.let { note ->
            val cons = norm.trimEnd('-').last()
            val isSun = cons in MT_SUN_LETTERS
            val feats =
                if (isSun) mapOf("def" to "def", "sun_letter" to cons.toString())
                else mapOf("def" to "def")
            return buildMtEntry(
                surface = raw,
                lemma = "il-",
                pos = "det",
                shortGloss = "the ($norm)",
                senses = listOf(note),
                cards = cardsForIds("mt:art:sun_il"),
                subpos = if (isSun) "sun art." else "def. art.",
                features = feats,
                meta =
                    V2NotesConcepts(
                        extraNote = note,
                        extraConcepts = listOf("mt:sun_letter_article_il", "core:definite"),
                    ),
            )
        }
        if (norm.endsWith("-") && norm.length >= 3) {
            analyzeFusedPrepArtMt(raw, norm)?.let {
                return it
            }
        }
        MT_APOS_PROCLITICS[norm]?.let { sp ->
            val exc =
                if (sp.pos == "part_neg") listOf("mt:circumfix_negation_ma_x") else emptyList()
            return buildMtEntry(
                surface = raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss,
                senses = listOf(sp.gloss),
                cards = cardsForIds(sp.cardId),
                subpos = "proclitic",
                features = sp.features,
                meta = V2NotesConcepts(extraConcepts = exc),
            )
        }
        MT_DUAL_NOUNS[norm]?.let { (lem, gl) ->
            val suf = if (norm.endsWith("ajn")) "ajn" else "ejn"
            return buildMtEntry(
                surface = raw,
                lemma = lem,
                pos = "noun",
                shortGloss = gl.take(18),
                senses = listOf("Semitic dual (-$suf) of $lem: $gl"),
                cards = cardsForIds("mt:num:DUAL"),
                subpos = "DUAL -$suf",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(3), lem, "noun"),
                        MorphemePiece("-$suf", "dual (two)", "suffix"),
                    ),
                features = mapOf("num" to "du"),
                meta =
                    V2NotesConcepts(
                        extraNote = "Live Maltese grammatical dual (-$suf) on $lem.",
                        extraConcepts = listOf("mt:dual_and_broken_plurals"),
                    ),
            )
        }
        MT_NEG_PREDICATES[norm]?.let { sp ->
            val unote = mtLex(sp.lemma).firstOrNull()?.usageNotes.orEmpty()
            return buildMtEntry(
                surface = raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss.take(18),
                senses = listOf("circumfix-negated form of ${sp.lemma} (${sp.gloss})"),
                cards = cardsForIds("mt:neg:ma_x"),
                subpos = "neg. -x",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(1), sp.lemma, sp.pos),
                        MorphemePiece("-x", "neg. circumfix", "suffix"),
                    ),
                features = sp.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraConcepts = listOf("mt:circumfix_negation_ma_x"),
                    ),
            )
        }
        CLOSED_EXACT_MT[norm]?.let { sp ->
            val cards =
                enrichCardsMt(cardsForIds(sp.cardIds), sp.pos, sp.features["root"].orEmpty())
            val unote = mtLex(foldMt(sp.lemma)).firstOrNull()?.usageNotes.orEmpty()
            return buildMtEntry(
                surface = raw,
                lemma = sp.lemma,
                pos = sp.pos,
                shortGloss = sp.gloss,
                senses = listOf(sp.gloss),
                cards = cards,
                subpos = sp.features["tense"].orEmpty(),
                features = sp.features,
                meta = V2NotesConcepts(usageNotes = unote, extraNote = unote),
            )
        }
        return null
    }

    private fun analyzeFusedPrepArtMt(raw: String, norm: String): UniversalEntry? {
        val cons = norm[norm.length - 2]
        val isSun = cons in MT_SUN_LETTERS && !norm.startsWith("fl-") && !norm.startsWith("bl-")
        val feats =
            if (isSun) mapOf("def" to "def", "sun_letter" to cons.toString())
            else mapOf("def" to "def")
        if (norm.startsWith("da")) {
            return buildMtEntry(
                surface = raw,
                lemma = "dan",
                pos = "det",
                shortGloss = "this the (dal-)",
                senses = listOf("contracted demonstrative dan/din + $cons-"),
                cards = cardsForIds("mt:pron:core", "mt:art:sun_il"),
                subpos = "dem.+art.",
                morphemes =
                    listOf(
                        MorphemePiece("da-", "this", "det"),
                        MorphemePiece("-$cons-", "the", "det"),
                    ),
                features = feats,
                meta = V2NotesConcepts(extraConcepts = listOf("mt:sun_letter_article_il")),
            )
        }
        val base = MT_FUSED_PREP_BASES.firstOrNull { norm.startsWith(it.prefix) } ?: return null
        val noteTail = if (isSun) " (assimilated to sun letter $cons!)" else "."
        return buildMtEntry(
            surface = raw,
            lemma = base.basePrep,
            pos = "prep",
            shortGloss = base.gloss,
            senses =
                listOf("fused preposition ${base.basePrep} + assimilated definite article ($norm)"),
            cards = cardsForIds("mt:prep:fused_art", "mt:art:sun_il"),
            subpos = "prep.+art.",
            morphemes =
                listOf(
                    MorphemePiece(base.basePrep, base.gloss.substringBefore(' '), "prep"),
                    MorphemePiece("-$cons-", "the", "det"),
                ),
            features = feats,
            meta =
                V2NotesConcepts(
                    extraNote = "Maltese fuses ${base.basePrep} + il- into $raw$noteTail",
                    extraConcepts = listOf("mt:sun_letter_article_il"),
                ),
        )
    }

    private fun analyzeMorphPrefixedMt(
        raw: String,
        norm: String,
        prevNorm: String,
    ): UniversalEntry? {
        if (norm in INALIENABLE_POSS) {
            val baseN = norm.dropLast(1)
            val bGl = mtLex(baseN).firstOrNull()?.shortGloss ?: baseN
            return buildMtEntry(
                surface = raw,
                lemma = baseN,
                pos = "noun",
                shortGloss = "my $bGl".take(18),
                senses = listOf("inalienable possessive: $baseN + -i (my $bGl)"),
                cards = cardsForIds("mt:clitic:enclitic_pron", "mt:pos:noun"),
                subpos = "+ -i (1sg.poss)",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(1), bGl, "noun"),
                        MorphemePiece("-i", "my", "pron"),
                    ),
                features = mapOf("obj" to "1sg.poss"),
                meta = V2NotesConcepts(extraConcepts = listOf("mt:suffixed_pronouns_lil")),
            )
        }
        if (norm.endsWith("tu") && norm.length >= 5 && prevNorm != "intom") {
            analyzeVerbTuEncliticMt(raw, norm)?.let {
                return it
            }
        }
        if (
            norm.endsWith("x") &&
                norm.length >= 4 &&
                (prevNorm == "ma" || prevNorm == "m'" || norm[0] in IMPF_STARTS)
        ) {
            analyzeCircumfixNegMt(raw, norm, prevNorm)?.let {
                return it
            }
        }
        return null
    }

    private fun analyzeVerbTuEncliticMt(raw: String, norm: String): UniversalEntry? {
        val v1s = norm.dropLast(1)
        val closedHit = CLOSED_EXACT_MT[v1s]
        val infl1s = mtInfl(v1s).filter { it.pos == "verb" }
        if (closedHit == null && infl1s.isEmpty()) return null
        val lemV = closedHit?.lemma ?: infl1s[0].lemma
        val lr = mtLex(foldMt(lemV)).firstOrNull()
        val bGl = lr?.shortGloss ?: lemV
        val rt = lr?.let { extractJsonField(it.extraJson, "root") }.orEmpty()
        val cids = mutableListOf("mt:clitic:enclitic_pron", "mt:tense:PFV")
        if (rt.isNotEmpty()) cids += "mt:morph:root_pattern"
        val feats = LinkedHashMap<String, String>()
        feats["tense"] = "pfv"
        feats["obj"] = "3sg.m"
        if (rt.isNotEmpty()) feats["root"] = rt
        return buildMtEntry(
            surface = raw,
            lemma = lemV,
            pos = "verb",
            shortGloss = "$bGl it (-u)".take(18),
            senses = listOf("1sg/2sg perfective $v1s + -u (‘him/it’, or 2pl ‘you wrote’) of $lemV"),
            cards = cardsForIds(cids),
            subpos = "pfv + -u (3sg.m obj)",
            morphemes =
                listOf(
                    MorphemePiece(raw.dropLast(1), "I/you $bGl", "verb"),
                    MorphemePiece("-u", "him / it", "pron"),
                ),
            features = feats,
            meta = V2NotesConcepts(extraConcepts = listOf("mt:suffixed_pronouns_lil")),
        )
    }

    private fun analyzeCircumfixNegMt(
        raw: String,
        norm: String,
        prevNorm: String,
    ): UniversalEntry? {
        val vbase = norm.dropLast(1)
        val cands = mutableListOf(vbase)
        if (vbase.endsWith("orr")) cands += vbase.dropLast(3) + "ur"
        if (vbase.endsWith("ie")) cands += vbase.dropLast(2) + "a"
        for (vc in cands) {
            if (vc !in CLOSED_EXACT_MT && mtLex(vc).isEmpty() && mtInfl(vc).isEmpty()) continue
            val sub = analyzeWord(vc, "") ?: continue
            if (sub.pos != "verb" && sub.pos != "aux") continue
            val isProhib = prevNorm != "ma" && prevNorm != "m'" && norm.startsWith("t")
            val cards =
                cardsForIds(
                    if (isProhib) listOf("mt:neg:ma_x", "mt:mood:IMP_PROHIB")
                    else listOf("mt:neg:ma_x")
                ) + sub.cards.take(1)
            val feats = LinkedHashMap(sub.features)
            feats["polarity"] = "neg"
            val label = if (isProhib) "prohibitive -x" else "ma … -x circumfix negation"
            return buildMtEntry(
                surface = raw,
                lemma = sub.lemma,
                pos = sub.pos,
                shortGloss = "not ${sub.shortGloss}".take(18),
                senses = listOf("$label on $vc (${sub.lemma})"),
                cards = cards,
                subpos = if (isProhib) "prohib. -x" else "neg. -x",
                morphemes =
                    listOf(
                        MorphemePiece(raw.dropLast(1), sub.shortGloss, sub.pos),
                        MorphemePiece("-x", "neg. circumfix", "suffix"),
                    ),
                features = feats,
                meta =
                    V2NotesConcepts(
                        extraNote = "Maltese circumfix negation closes the verb with -x!",
                        extraConcepts = listOf("mt:circumfix_negation_ma_x"),
                    ),
            )
        }
        return null
    }

    private fun analyzeLexOrInflMt(raw: String, norm: String): UniversalEntry? {
        val lex = mtLex(norm)
        val infl = mtInfl(norm)
        if (lex.isNotEmpty() && (foldMt(lex[0].lemma) == norm || infl.isEmpty())) {
            return buildDirectLexMt(raw, lex[0])
        }
        return infl.firstOrNull()?.let { buildInflMt(raw, norm, it) }
    }

    private fun buildDirectLexMt(raw: String, b: GrammarLexRow): UniversalEntry {
        val root = extractJsonField(b.extraJson, "root")
        val fdict = LinkedHashMap<String, String>()
        if (root.isNotEmpty()) fdict["root"] = root
        if (extractJsonField(b.extraJson, "num") == "pl") fdict["num"] = "pl"
        val baseCids =
            if (BROKEN_PL_RE.containsMatchIn(b.extraJson)) listOf("mt:num:broken_pl")
            else emptyList()
        val cards = enrichCardsMt(cardsForIds(baseCids), b.pos, root)
        val exc = if (root.isNotEmpty()) listOf("mt:semitic_roots_romance_hybrid") else emptyList()
        val extra =
            b.usageNotes.ifEmpty { if (root.isNotEmpty()) "Semitic root: $root" else b.etymo }
        return buildMtEntry(
            surface = raw,
            lemma = b.lemma,
            pos = b.pos,
            shortGloss = b.shortGloss,
            senses = splitSenses(b.senses),
            cards = cards,
            subpos = if (root.isNotEmpty()) "root $root" else b.subpos,
            features = fdict,
            meta =
                V2NotesConcepts(usageNotes = b.usageNotes, extraNote = extra, extraConcepts = exc),
        )
    }

    private fun buildInflMt(raw: String, norm: String, row: GrammarInflRow): UniversalEntry {
        val lr = mtLex(foldMt(row.lemma))
        val b = lr.firstOrNull { it.pos == row.pos } ?: lr.firstOrNull()
        val root = b?.let { extractJsonField(it.extraJson, "root") }.orEmpty()
        val ps = row.features.split(';').toSet()
        val fdict = LinkedHashMap<String, String>()
        if (root.isNotEmpty()) fdict["root"] = root
        val cids = mutableListOf<String>()
        if (row.pos == "verb") {
            when {
                "IPFV" in ps || "PRS" in ps || (norm.isNotEmpty() && norm[0] in IMPF_STARTS) -> {
                    fdict["tense"] = "impf"
                    cids += "mt:tense:IMPF"
                }
                "IMP" in ps -> {
                    fdict["mood"] = "imp"
                    cids += "mt:mood:IMP_PROHIB"
                }
                else -> {
                    fdict["tense"] = "pfv"
                    cids += "mt:tense:PFV"
                }
            }
        } else if ("PL" in ps) {
            fdict["num"] = "pl"
            cids += "mt:num:broken_pl"
        }
        val cards = enrichCardsMt(cardsForIds(cids), row.pos, root)
        val short = b?.shortGloss ?: row.lemma
        val unote = b?.usageNotes.orEmpty()
        return buildMtEntry(
            surface = raw,
            lemma = row.lemma,
            pos = row.pos,
            shortGloss = short,
            senses = b?.let { splitSenses(it.senses) } ?: listOf(row.lemma),
            cards = cards,
            subpos = fdict["tense"] ?: fdict["num"] ?: "",
            features = fdict,
            meta =
                V2NotesConcepts(
                    usageNotes = unote,
                    extraNote = if (root.isNotEmpty()) "Semitic root: $root" else unote,
                ),
        )
    }

    private fun peelEncliticMt(raw: String, norm: String): UniversalEntry? {
        for (enc in ALL_ENCLITICS) {
            if (!norm.endsWith(enc.suffix) || norm.length <= enc.suffix.length + 1) continue
            val st = norm.dropLast(enc.suffix.length)
            val cands = mutableListOf(st)
            if (st == "tagħ") cands += "ta"
            if (st == "idej") cands += "id"
            for (sc in cands) {
                if (enc.suffix == "i" && sc !in INALIENABLE_I_STEMS && !sc.endsWith("t")) continue
                if (sc !in CLOSED_EXACT_MT && mtLex(sc).isEmpty() && mtInfl(sc).isEmpty()) continue
                val sub = analyzeWord(sc, "") ?: continue
                if (sub.pos !in ENCLITIC_HOST_POS) continue
                val cards = cardsForIds("mt:clitic:enclitic_pron") + sub.cards.take(1)
                val feats = LinkedHashMap(sub.features)
                feats["obj"] = enc.tag
                return buildMtEntry(
                    surface = raw,
                    lemma = sub.lemma,
                    pos = sub.pos,
                    shortGloss = "${sub.shortGloss} (${enc.gloss})".take(18),
                    senses =
                        listOf("${sub.lemma} + enclitic pronoun -${enc.suffix} (${enc.gloss})"),
                    cards = cards,
                    subpos = "+ -${enc.suffix} (${enc.tag})",
                    morphemes =
                        listOf(
                            MorphemePiece(raw.dropLast(enc.suffix.length), sub.shortGloss, sub.pos),
                            MorphemePiece("-${enc.suffix}", enc.gloss, "pron"),
                        ),
                    features = feats,
                    meta =
                        V2NotesConcepts(
                            extraConcepts = listOf("mt:suffixed_pronouns_lil", "core:clitic")
                        ),
                )
            }
        }
        return null
    }

    private fun analyzeFallbackMt(raw: String, norm: String): UniversalEntry? {
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return buildMtEntry(
                surface = raw,
                lemma = raw,
                pos = "propn",
                shortGloss = raw.take(18),
                senses = listOf("proper noun ($raw)"),
                cards = cardsForIds("mt:pos:noun"),
                subpos = "name",
            )
        }
        if (ROMANCE_NOUN_SUFS.any(norm::endsWith)) {
            return buildMtEntry(
                surface = raw,
                lemma = norm,
                pos = "noun",
                shortGloss = norm.take(18),
                senses = listOf("Maltese Romance-origin noun ($norm)"),
                cards = cardsForIds("mt:pos:noun"),
            )
        }
        if (ROMANCE_ADJ_SUFS.any(norm::endsWith)) {
            return buildMtEntry(
                surface = raw,
                lemma = norm,
                pos = "adj",
                shortGloss = norm.take(18),
                senses = listOf("Maltese Romance-origin adjective ($norm)"),
                cards = cardsForIds("mt:pos:adj"),
            )
        }
        if (LOWER_LETTER_RE.containsMatchIn(norm) && norm.length >= 2) {
            return buildMtEntry(
                surface = raw,
                lemma = norm,
                pos = "noun",
                shortGloss = norm.take(18),
                senses = listOf("Maltese term ($norm)"),
                cards = cardsForIds("mt:pos:noun"),
            )
        }
        return null
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "noun" to "mt:pos:noun",
                "propn" to "mt:pos:noun",
                "adj" to "mt:pos:adj",
                "adv" to "mt:pos:adv",
                "verb" to "mt:tense:PFV",
                "aux" to "mt:tense:kien_aux",
                "pron" to "mt:pron:core",
                "det" to "mt:art:sun_il",
                "prep" to "mt:prep:proclitic",
                "conj" to "mt:conj:core",
                "conj_sub" to "mt:conj:core",
                "part_neg" to "mt:neg:ma_x",
                "num" to "mt:pos:noun",
                "intj" to "mt:pos:adv",
            )
        private val INALIENABLE_POSS = setOf("dari", "ommi", "missieri", "oħti")
        private val INALIENABLE_I_STEMS = setOf("dar", "omm", "missier", "ħu", "oħt", "iben")
        private val IMPF_STARTS = setOf('n', 't', 'j')
        private val ASCII_VOWELS = setOf('a', 'e', 'i', 'o', 'u')
        private val ENCLITIC_HOST_POS = setOf("verb", "noun", "prep")
        private val ALL_ENCLITICS =
            MT_ENCLITIC_PRONOUNS +
                listOf(
                    MtEncliticPron("i", "my", "1sg.poss"),
                    MtEncliticPron("h", "his / him", "3sg.m"),
                )
        private val ROMANCE_NOUN_SUFS = listOf("azzjoni", "azzjonijiet", "à", "ment")
        private val ROMANCE_ADJ_SUFS = listOf("enti", "ali", "iku", "ika", "iċi")
    }
}
