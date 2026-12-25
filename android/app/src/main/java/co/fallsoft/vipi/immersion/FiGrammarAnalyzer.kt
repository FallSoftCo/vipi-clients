package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.FiGrammarRules.CLOSED_FI
import co.fallsoft.vipi.immersion.FiGrammarRules.FI_CASE_SUFS
import co.fallsoft.vipi.immersion.FiGrammarRules.FI_ENCLITICS
import co.fallsoft.vipi.immersion.FiGrammarRules.FI_NEG_AUX
import co.fallsoft.vipi.immersion.FiGrammarRules.FI_POSS_SUFS
import co.fallsoft.vipi.immersion.FiGrammarRules.FI_VERB_SUFS
import co.fallsoft.vipi.immersion.FiGrammarRules.FI_VOWELS
import co.fallsoft.vipi.immersion.FiGrammarRules.PUHEKIELI_EXACT_FI
import co.fallsoft.vipi.immersion.FiGrammarRules.PUNCT_RE
import co.fallsoft.vipi.immersion.FiGrammarRules.TOKEN_RE_FI
import co.fallsoft.vipi.immersion.FiGrammarRules.detectConstructions
import co.fallsoft.vipi.immersion.FiGrammarRules.foldFi
import co.fallsoft.vipi.immersion.FiGrammarRules.harmonyFi
import co.fallsoft.vipi.immersion.FiGrammarRules.humanFiFeats
import co.fallsoft.vipi.immersion.FiGrammarRules.restoreGradationFi
import co.fallsoft.vipi.immersion.FiGrammarRules.vowelHarmonyOkFi
import java.io.File

/** Offline Finnish (`fi`) grammar & concept-graph analyzer backed by `vipi-grammar-db-2`. */
internal class FiGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false) {
    constructor(dbFile: File) : this(GrammarDbSupport("fi", dbFile))

    private fun fiLex(norm: String): List<GrammarLexRow> = queryLexWave5(norm)

    private fun fiInfl(norm: String): List<GrammarInflRow> = queryInfl(norm, limit = 14)

    override fun explain(text: String): UniversalMessage {
        val rawPieces =
            scanStandardChunks(text, TOKEN_RE_FI) { v, st, en ->
                val kind =
                    when {
                        PUNCT_RE.matches(v) -> "punct"
                        v.isNotEmpty() && v[0].isDigit() && v.none(Char::isLetter) -> "num_tok"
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
                "num_tok" -> tokens += buildNumberToken(piece, piece.raw, "fi:pos:adj_num")
                else -> {
                    val norm = foldFi(piece.raw)
                    val rm = support.regMarkers[norm]
                    if (rm != null) regFlags += rm.copy(surface = piece.raw)
                    val prim = analyzeWord(piece.raw)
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

        val folded = foldFi(text)
        val phrases = matchPhrases(tokJoined = "", rawJoined = folded, rawSubstringMatch = true)
        val wToks = tokens.filter { it.kind == "word" && it.primary != null }
        val constructions = detectConstructions(wToks)
        val regStatus = if (regFlags.isNotEmpty()) "chat_slang_detected" else "standard"
        return assembleMessage(text, regStatus, regFlags, phrases, constructions, tokens)
    }

    private fun enrichCards(cards: List<UniversalCard>, pos: String): List<UniversalCard> {
        if (cards.isNotEmpty()) return cards
        val cid = FALLBACK_CARDS[pos] ?: "fi:pos:noun"
        support.cards[cid]?.let {
            return listOf(it)
        }
        return support.cards.values.take(1)
    }

    private fun prim(
        surface: String,
        lemma: String,
        pos: String,
        shortGloss: String,
        senses: List<String>,
        cardIds: List<String>,
        reading: String = "",
        subpos: String = "",
        morphemes: List<MorphemePiece>? = null,
        features: Map<String, String> = emptyMap(),
        meta: V2NotesConcepts = V2NotesConcepts(),
    ): UniversalEntry {
        val resolvedCards = enrichCards(cardsForIds(cardIds), pos)
        val effMeta =
            if (meta.extraNote.isEmpty() && meta.usageNotes.isNotEmpty()) {
                meta.copy(extraNote = meta.usageNotes)
            } else {
                meta
            }
        return buildEntry(
            V2EntrySpec(
                surface = surface,
                lemma = lemma,
                pos = pos,
                shortGloss = shortGloss,
                senses = senses.take(3).ifEmpty { listOf(shortGloss) },
                cards = resolvedCards,
                reading = reading,
                subpos = subpos,
                morphemes = morphemes,
                features = features,
                paradigm =
                    if (pos == "verb" || pos == "aux") mapOf("dict" to lemma) else emptyMap(),
                meta = effMeta,
            )
        )
    }

    private fun peelPossessiveLayer(
        norm: String
    ): Triple<String, List<MorphemePiece>, List<String>> {
        for (rule in FI_POSS_SUFS) {
            if (
                norm.endsWith(rule.suffix) &&
                    norm.length - rule.suffix.length >= 3 &&
                    vowelHarmonyOkFi(norm.dropLast(rule.suffix.length), rule.suffix)
            ) {
                return Triple(
                    norm.dropLast(rule.suffix.length),
                    listOf(MorphemePiece(rule.suffix, rule.gloss, "poss")),
                    listOf(rule.cardId),
                )
            }
        }
        if (
            norm.length >= 6 &&
                norm.endsWith("n") &&
                norm[norm.length - 2] == norm[norm.length - 3] &&
                norm[norm.length - 2] in POSS_VN_VOWELS
        ) {
            val candPre = norm.dropLast(2)
            if (POSS_VN_CASE_ENDS.any { candPre.endsWith(it) }) {
                val rem = if (candPre.endsWith("kse")) candPre.dropLast(3) + "ksi" else candPre
                return Triple(
                    rem,
                    listOf(MorphemePiece(norm.takeLast(2), "his/her/their", "poss")),
                    listOf("fi:s:poss_clitic"),
                )
            }
        }
        return Triple(norm, emptyList(), emptyList())
    }

    private fun peelNominalFi(
        raw: String,
        norm: String,
        outerMorphs: List<MorphemePiece>,
        outerCids: List<String>,
        outerFeats: Map<String, String>,
    ): UniversalEntry? {
        val (rem, possM, possCids) = peelPossessiveLayer(norm)
        if (possM.isNotEmpty()) {
            tryPossInflMatch(raw, rem, possM, possCids, outerMorphs, outerCids, outerFeats)?.let {
                return it
            }
        }
        tryIllativeVnMatch(raw, rem, possM, possCids, outerMorphs, outerCids, outerFeats)?.let {
            return it
        }
        for (rule in FI_CASE_SUFS) {
            if (!rem.endsWith(rule.suffix) || rem.length - rule.suffix.length < 2) continue
            val stRaw = rem.dropLast(rule.suffix.length)
            if (!vowelHarmonyOkFi(stRaw, rule.suffix)) continue
            matchCaseStemFi(raw, stRaw, rule, possM, possCids, outerMorphs, outerCids, outerFeats)
                ?.let {
                    return it
                }
        }
        return null
    }

    private fun tryPossInflMatch(
        raw: String,
        rem: String,
        possM: List<MorphemePiece>,
        possCids: List<String>,
        outerMorphs: List<MorphemePiece>,
        outerCids: List<String>,
        outerFeats: Map<String, String>,
    ): UniversalEntry? {
        val inflPre = fiInfl(rem)
        if (inflPre.isEmpty()) return null
        val best =
            inflPre.minWithOrNull(
                compareBy({ if (it.pos == "noun") 0 else 1 }, { it.lemma.length })
            ) ?: return null
        val lexAll = fiLex(foldFi(best.lemma))
        val base = lexAll.firstOrNull { it.pos == best.pos } ?: lexAll.firstOrNull()
        val fr = humanFiFeats(best.features)
        val short = base?.shortGloss ?: best.lemma
        val morphLabel = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        val morphs = listOf(MorphemePiece(rem, morphLabel, best.pos)) + possM + outerMorphs
        val feats = LinkedHashMap(fr.features)
        feats["poss"] = "yes"
        feats.putAll(outerFeats)
        return prim(
            surface = raw,
            lemma = best.lemma,
            pos = best.pos,
            shortGloss = short,
            senses = base?.let { splitSenses(it.senses) } ?: listOf(best.lemma),
            cardIds = fr.cardIds + possCids + outerCids,
            subpos = fr.label,
            morphemes = morphs,
            features = feats,
            meta =
                V2NotesConcepts(
                    usageNotes = base?.usageNotes.orEmpty(),
                    extraConcepts =
                        listOf("fi:enclitics_possessive", "fi:cases_15", "fi:vowel_harmony"),
                ),
        )
    }

    private fun tryIllativeVnMatch(
        raw: String,
        rem: String,
        possM: List<MorphemePiece>,
        possCids: List<String>,
        outerMorphs: List<MorphemePiece>,
        outerCids: List<String>,
        outerFeats: Map<String, String>,
    ): UniversalEntry? {
        if (
            rem.length < 5 ||
                !rem.endsWith("n") ||
                rem[rem.length - 2] != rem[rem.length - 3] ||
                rem[rem.length - 2] !in FI_VOWELS
        ) {
            return null
        }
        val illStem = rem.dropLast(2)
        for ((candSt, isGrad) in restoreGradationFi(illStem)) {
            val b = fiLex(candSt).firstOrNull { it.pos in NOMINAL_POS } ?: continue
            val tail = rem.takeLast(2)
            val harm = harmonyFi(candSt)
            val morphs =
                listOf(
                    MorphemePiece(illStem, b.shortGloss, b.pos),
                    MorphemePiece(tail, "into (ill.)", "case"),
                ) + possM + outerMorphs
            val feats = LinkedHashMap<String, String>()
            feats["case"] = "ill"
            feats["harmony"] = harm
            feats.putAll(outerFeats)
            val exc = mutableListOf("fi:cases_15", "fi:vowel_harmony")
            if (isGrad) exc += "fi:consonant_gradation"
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = listOf("fi:c:ill") + possCids + outerCids,
                reading = b.reading,
                subpos = "ill",
                morphemes = morphs,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = "${b.lemma} + illative -$tail ($harm harmony)",
                        extraConcepts = exc,
                    ),
            )
        }
        return null
    }

    private fun matchCaseStemFi(
        raw: String,
        stRaw: String,
        rule: FiCaseRule,
        possM: List<MorphemePiece>,
        possCids: List<String>,
        outerMorphs: List<MorphemePiece>,
        outerCids: List<String>,
        outerFeats: Map<String, String>,
    ): UniversalEntry? {
        for ((candSt, isGrad) in restoreGradationFi(stRaw)) {
            val b = fiLex(candSt).firstOrNull { it.pos in NOMINAL_POS } ?: continue
            val morphs =
                listOf(
                    MorphemePiece(stRaw, b.shortGloss, b.pos),
                    MorphemePiece(rule.suffix, rule.gloss, "case"),
                ) + possM + outerMorphs
            val feats = LinkedHashMap<String, String>()
            feats["case"] = rule.code.substringBefore('_')
            feats["harmony"] = harmonyFi(candSt)
            feats.putAll(outerFeats)
            val exc = mutableListOf("fi:cases_15", "fi:vowel_harmony")
            if (isGrad) exc += "fi:consonant_gradation"
            if (rule.code == "par") exc += "fi:partitive_vs_total"
            val gradNote = if (isGrad) " · k-p-t gradated" else ""
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = listOf(rule.cardId) + possCids + outerCids,
                reading = b.reading,
                subpos = rule.code,
                morphemes = morphs,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = b.usageNotes,
                        extraNote = "${b.lemma} + -${rule.suffix} (${rule.gloss})$gradNote",
                        extraConcepts = exc,
                    ),
            )
        }
        return null
    }

    private fun peelVerbFi(
        raw: String,
        norm: String,
        outerMorphs: List<MorphemePiece>,
        outerCids: List<String>,
        outerFeats: Map<String, String>,
    ): UniversalEntry? {
        for (rule in FI_VERB_SUFS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val st = norm.dropLast(rule.suffix.length)
            if (!vowelHarmonyOkFi(st, rule.suffix)) continue
            matchVerbStemFi(raw, st, rule, outerMorphs, outerCids, outerFeats)?.let {
                return it
            }
        }
        return null
    }

    private fun matchVerbStemFi(
        raw: String,
        st: String,
        rule: FiVerbSufRule,
        outerMorphs: List<MorphemePiece>,
        outerCids: List<String>,
        outerFeats: Map<String, String>,
    ): UniversalEntry? {
        for ((candSt, isGrad) in restoreGradationFi(st)) {
            val found = probeVerbInfinitives(candSt) ?: continue
            val morphs =
                listOf(
                    MorphemePiece(st, found.shortGloss, "stem"),
                    MorphemePiece(rule.suffix, rule.gloss, "suffix"),
                ) + outerMorphs
            val exc = mutableListOf("fi:vowel_harmony")
            if (isGrad) exc += "fi:consonant_gradation"
            val feats = LinkedHashMap(rule.features)
            feats.putAll(outerFeats)
            return prim(
                surface = raw,
                lemma = found.lemma,
                pos = found.pos,
                shortGloss = found.shortGloss,
                senses = splitSenses(found.senses),
                cardIds = listOf(rule.cardId) + outerCids,
                reading = found.reading,
                subpos = rule.gloss,
                morphemes = morphs,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = found.usageNotes,
                        extraNote = "${found.lemma} + -${rule.suffix} (${rule.gloss})",
                        extraConcepts = exc,
                    ),
            )
        }
        return null
    }

    private fun probeVerbInfinitives(candSt: String): GrammarLexRow? {
        val trimLong = candSt.endsWith("aa") || candSt.endsWith("ää")
        for (ie in INF_ENDS) {
            val p1 = candSt + ie
            fiLex(p1)
                .firstOrNull { it.pos == "verb" || it.pos == "aux" }
                ?.let {
                    return it
                }
            if (trimLong) {
                val p2 = candSt.dropLast(1) + ie
                fiLex(p2)
                    .firstOrNull { it.pos == "verb" || it.pos == "aux" }
                    ?.let {
                        return it
                    }
            }
        }
        return null
    }

    private fun lookupCoreFi(
        raw: String,
        norm: String,
        preferNom: Boolean = false,
    ): UniversalEntry? {
        FI_NEG_AUX[norm]?.let { neg ->
            return prim(
                surface = raw,
                lemma = neg.lemma,
                pos = "aux",
                shortGloss = neg.gloss,
                senses = listOf("Finnish conjugated negative verb (${neg.gloss})"),
                cardIds = listOf("fi:v:neg"),
                subpos = "neg aux",
                features = neg.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = firstUsageNote(fiLex("ei")),
                        extraConcepts = listOf("fi:neg_verb_ei", "core:negation"),
                    ),
            )
        }
        PUHEKIELI_EXACT_FI[norm]?.let { puhe ->
            val rmNote = support.regMarkers[norm]?.note.orEmpty()
            val un = firstUsageNote(fiLex(puhe.lemma))
            return prim(
                surface = raw,
                lemma = puhe.lemma,
                pos = puhe.pos,
                shortGloss = puhe.shortGloss,
                senses = listOf(rmNote.ifEmpty { puhe.shortGloss }),
                cardIds = listOf(puhe.cardId),
                subpos = puhe.subpos,
                features = puhe.features,
                meta =
                    V2NotesConcepts(
                        usageNotes = un,
                        extraNote = rmNote.ifEmpty { un },
                        extraConcepts = listOf("fi:puhekieli", "core:register"),
                    ),
            )
        }
        CLOSED_FI[norm]?.let { cl ->
            val un = firstUsageNote(fiLex(cl.lemma)).ifEmpty { firstUsageNote(fiLex(norm)) }
            return prim(
                surface = raw,
                lemma = cl.lemma,
                pos = cl.pos,
                shortGloss = cl.shortGloss,
                senses = listOf(cl.shortGloss),
                cardIds = listOf(cl.cardId),
                meta =
                    V2NotesConcepts(
                        usageNotes = un,
                        extraConcepts =
                            if (norm == "se" || norm == "ne") listOf("fi:puhekieli")
                            else emptyList(),
                    ),
            )
        }
        return lookupLexOrInflFi(raw, norm, preferNom)
    }

    private fun lookupLexOrInflFi(
        raw: String,
        norm: String,
        preferNom: Boolean,
    ): UniversalEntry? {
        val lex = if (norm in HOMOGRAPH_SKIP_LEX) emptyList() else fiLex(norm)
        val infl = fiInfl(norm)
        if (lex.isNotEmpty() && (infl.isEmpty() || lex[0].freqRank <= 12_000 || preferNom)) {
            var b = lex[0]
            if (raw.isNotEmpty() && raw[0].isUpperCase() && !preferNom && b.pos == "noun") {
                lex.firstOrNull { it.pos == "propn" }?.let { b = it }
            }
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = emptyList(),
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        if (infl.isNotEmpty()) return buildInflEntryFi(raw, norm, infl)
        if (lex.isNotEmpty()) {
            val b = lex[0]
            return prim(
                surface = raw,
                lemma = b.lemma,
                pos = b.pos,
                shortGloss = b.shortGloss,
                senses = splitSenses(b.senses),
                cardIds = emptyList(),
                reading = b.reading,
                subpos = b.subpos,
                meta = V2NotesConcepts(usageNotes = b.usageNotes, extraNote = b.preferredNote),
            )
        }
        return null
    }

    private fun buildInflEntryFi(
        raw: String,
        norm: String,
        infl: List<GrammarInflRow>,
    ): UniversalEntry {
        val best =
            infl.minWithOrNull(compareBy({ if (it.pos == "verb") 0 else 1 }, { it.lemma.length }))
                ?: infl[0]
        var lem = best.lemma
        var feats = best.features
        val pos = best.pos
        var baseRows = fiLex(foldFi(lem)).filter { it.pos == pos }.ifEmpty { fiLex(foldFi(lem)) }
        if (baseRows.isEmpty()) {
            val hop = fiInfl(foldFi(lem))
            if (hop.isNotEmpty()) {
                lem = hop[0].lemma
                feats = "$feats;${hop[0].features}"
                baseRows =
                    fiLex(foldFi(lem)).filter { it.pos == pos }.ifEmpty { fiLex(foldFi(lem)) }
            }
        }
        val base = baseRows.firstOrNull()
        val fr = humanFiFeats(feats)
        val short = base?.shortGloss ?: lem
        val morphLabel = if (fr.label.isNotEmpty()) "$short (${fr.label})" else short
        val reading = if (base != null && foldFi(base.surf) == norm) base.reading else ""
        return prim(
            surface = raw,
            lemma = lem,
            pos = pos,
            shortGloss = short,
            senses = base?.let { splitSenses(it.senses) } ?: listOf(lem),
            cardIds = fr.cardIds,
            reading = reading,
            subpos = fr.label,
            morphemes = listOf(MorphemePiece(raw, morphLabel, pos)),
            features = fr.features,
            meta =
                V2NotesConcepts(
                    usageNotes = base?.usageNotes.orEmpty(),
                    extraConcepts =
                        if ("case" in fr.features) listOf("fi:cases_15") else emptyList(),
                ),
        )
    }

    private fun splitCompoundFi(
        raw: String,
        norm: String,
        outerMorphs: List<MorphemePiece>,
        outerCids: List<String>,
        outerFeats: Map<String, String>,
    ): UniversalEntry? {
        if (norm.length < 7) return null
        for (idx in (norm.length - 4) downTo 3) {
            val left = norm.substring(0, idx)
            val right = norm.substring(idx)
            val lb = fiLex(left).firstOrNull { it.pos in COMP_LEFT_POS } ?: continue
            val rHit =
                lookupCoreFi(right, right)
                    ?: peelNominalFi(right, right, outerMorphs, outerCids, outerFeats)
            if (rHit != null && rHit.pos in COMP_RIGHT_POS) {
                val compLem = left + rHit.lemma
                val morphs =
                    mutableListOf(MorphemePiece(left, lb.shortGloss, lb.pos)) + rHit.morphemes
                val finalMorphs =
                    if (outerMorphs.none { it in rHit.morphemes }) morphs + outerMorphs else morphs
                val cids = rHit.cards.map { it.cardId }.ifEmpty { listOf("fi:pos:noun") }
                return prim(
                    surface = raw,
                    lemma = compLem,
                    pos = rHit.pos,
                    shortGloss = "${lb.shortGloss} + ${rHit.shortGloss}".take(24),
                    senses =
                        listOf(
                            "compound: ${lb.lemma} (${lb.shortGloss}) + ${rHit.lemma} (${rHit.shortGloss})"
                        ),
                    cardIds = cids,
                    subpos = rHit.subpos.ifEmpty { "compound" },
                    morphemes = finalMorphs,
                    features = rHit.features.ifEmpty { outerFeats },
                    meta =
                        V2NotesConcepts(
                            extraNote = "Compound yhdyssana: ${lb.lemma} + ${rHit.lemma}",
                            extraConcepts = listOf("fi:vowel_harmony"),
                        ),
                )
            }
        }
        return null
    }

    private fun analyzeColonAcronym(raw: String): UniversalEntry? {
        if (':' !in raw && '\'' !in raw) return null
        val idx = raw.indexOfFirst { it == ':' || it == '\'' }
        if (idx <= 0 || idx >= raw.length - 1) return null
        val stem = raw.substring(0, idx)
        val suf = foldFi(raw.substring(idx + 1))
        val cs = FI_CASE_SUFS.firstOrNull { it.suffix == suf }
        val cid = cs?.cardId ?: "fi:pos:noun"
        val cgl = cs?.gloss ?: "-$suf"
        return prim(
            surface = raw,
            lemma = stem,
            pos = "propn",
            shortGloss = stem,
            senses = listOf("$stem + -$suf ($cgl)"),
            cardIds = listOf(cid),
            subpos = cs?.code ?: "-$suf",
            morphemes = listOf(MorphemePiece(stem, stem, "propn"), MorphemePiece(suf, cgl, "case")),
            features = mapOf("case" to (cs?.code ?: "")),
            meta =
                V2NotesConcepts(
                    extraNote = "Colon-inflected acronym/name ($stem + -$suf).",
                    extraConcepts = listOf("fi:cases_15", "fi:vowel_harmony"),
                ),
        )
    }

    private fun peelEncliticFi(raw: String, norm: String): UniversalEntry? {
        for (rule in FI_ENCLITICS) {
            if (!norm.endsWith(rule.suffix) || norm.length - rule.suffix.length < 2) continue
            val baseN = norm.dropLast(rule.suffix.length)
            if (!vowelHarmonyOkFi(baseN, rule.suffix)) continue
            val emorph = listOf(MorphemePiece(rule.suffix, rule.gloss, "clitic"))
            val efeat =
                if (rule.suffix in Q_ENCLITICS) mapOf("q" to "yes")
                else mapOf("clitic" to rule.suffix)
            val bhit =
                lookupCoreFi(baseN, baseN)
                    ?: peelNominalFi(raw, baseN, emorph, listOf(rule.cardId), efeat)
                    ?: peelVerbFi(raw, baseN, emorph, listOf(rule.cardId), efeat)
                    ?: continue
            val newMorphs =
                if (bhit.morphemes.lastOrNull()?.form != rule.suffix) bhit.morphemes + emorph
                else bhit.morphemes
            val newCards = bhit.cards.toMutableList()
            val ecCard = support.cards[rule.cardId]
            if (ecCard != null && newCards.none { it.cardId == rule.cardId }) newCards += ecCard
            val newFeats = LinkedHashMap(bhit.features)
            newFeats.putAll(efeat)
            val newConcepts =
                support.collectConcepts(
                    bhit.pos,
                    newCards,
                    listOf("fi:enclitics_possessive", "fi:vowel_harmony"),
                )
            return bhit.copy(
                surface = raw,
                morphemes = newMorphs,
                cards = newCards,
                features = newFeats,
                conceptIds = newConcepts,
            )
        }
        return null
    }

    private fun analyzeWord(raw: String): UniversalEntry? {
        val norm = foldFi(raw)
        analyzeColonAcronym(raw)?.let {
            return it
        }
        lookupCoreFi(raw, norm)?.let {
            return it
        }
        peelEncliticFi(raw, norm)?.let {
            return it
        }
        peelNominalFi(raw, norm, emptyList(), emptyList(), emptyMap())?.let {
            return it
        }
        peelVerbFi(raw, norm, emptyList(), emptyList(), emptyMap())?.let {
            return it
        }
        if (norm.endsWith("sti") && norm.length >= 6) {
            for ((candAdj, _) in restoreGradationFi(norm.dropLast(3))) {
                val b = fiLex(candAdj).firstOrNull { it.pos == "adj" } ?: continue
                return prim(
                    surface = raw,
                    lemma = norm,
                    pos = "adv",
                    shortGloss = "${b.shortGloss} (-ly)".take(22),
                    senses = listOf("manner adverb from ${b.lemma} + -sti"),
                    cardIds = listOf("fi:pos:conj_adv"),
                    subpos = "-sti",
                    morphemes =
                        listOf(
                            MorphemePiece(norm.dropLast(3), b.shortGloss, "adj"),
                            MorphemePiece("sti", "-ly", "suffix"),
                        ),
                )
            }
        }
        splitCompoundFi(raw, norm, emptyList(), emptyList(), emptyMap())?.let {
            return it
        }
        if (raw.any(Char::isDigit)) {
            return prim(
                raw,
                raw,
                "num",
                raw,
                listOf("number $raw"),
                listOf("fi:pos:adj_num"),
                subpos = "digits",
            )
        }
        if (raw.isNotEmpty() && raw[0].isUpperCase()) {
            return prim(
                raw,
                raw,
                "propn",
                raw,
                listOf("proper noun ($raw)"),
                listOf("fi:pos:noun"),
                subpos = "name",
            )
        }
        return null
    }

    companion object {
        private val FALLBACK_CARDS =
            mapOf(
                "noun" to "fi:pos:noun",
                "propn" to "fi:pos:noun",
                "adj" to "fi:pos:adj_num",
                "num" to "fi:pos:adj_num",
                "verb" to "fi:v:pres_past",
                "aux" to "fi:v:pres_past",
                "pron" to "fi:pos:pron_puhe",
                "det" to "fi:pos:pron_puhe",
                "prep" to "fi:pos:postp",
                "conj" to "fi:pos:conj_adv",
                "conj_sub" to "fi:pos:conj_adv",
                "adv" to "fi:pos:conj_adv",
                "part" to "fi:pos:conj_adv",
                "intj" to "fi:pos:conj_adv",
            )
        private val POSS_VN_CASE_ENDS =
            listOf("ssa", "ssä", "sta", "stä", "lla", "llä", "lta", "ltä", "lle", "na", "nä", "kse")
        private val POSS_VN_VOWELS = setOf('a', 'ä', 'e')
        private val NOMINAL_POS = setOf("noun", "propn", "adj", "pron", "num")
        private val COMP_LEFT_POS = setOf("noun", "adj", "num", "propn")
        private val COMP_RIGHT_POS = setOf("noun", "adj", "propn")
        private val INF_ENDS = listOf("a", "ä", "da", "dä", "ta", "tä", "la", "lä", "na", "nä")
        private val HOMOGRAPH_SKIP_LEX =
            setOf("vuonna", "aikana", "aikaan", "monet", "joiden", "olevan", "liittyen")
        private val Q_ENCLITICS = setOf("ko", "kö", "kaanko", "käänkö")
    }
}
