package co.fallsoft.vipi.immersion

import java.io.File

/**
 * Production ALMOR-style Arabic (MSA + EGY fallback) offline grammar & concept-graph engine.
 *
 * Ownership: Delegates all SQLite and bounded LRU cache access to [ArabicGrammarDbRepository] and
 * performs pure morphological segmentation, contextual governor reranking, construction detection,
 * and universal entry serialization.
 */
internal class ArabicGrammarEngine(dbFile: File) : GrammarPackEngine {
    override val lang = "ar"
    override val isRtl = true
    override val attribution =
        "Camel Morph MSA & EGY (CC BY 4.0) · Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"

    private val repo = ArabicGrammarDbRepository(dbFile)

    val cards: Map<String, GrammarCard>
        get() = repo.cards

    override val concepts: Map<String, ConceptNode>
        get() = repo.concepts

    override val crossLang: Map<String, List<CrossLangRow>>
        get() = repo.crossLang

    private data class SplitSlice(val prefSurf: String, val stemSurf: String, val suffSurf: String)

    override fun close() = repo.close()

    override fun inspectLemma(lemma: String): UniversalToken? {
        val t = explainWord(lemma)
        val p = t.primary ?: return null
        return UniversalToken(
            "word",
            t.raw,
            0,
            t.raw.length,
            true,
            t.chatNotes,
            ArabicGrammarSerializer.convertCandidate(t, p, emptyList(), repo),
        )
    }

    override fun explain(text: String): UniversalMessage {
        val res = explainMessage(text, maxAlternatives = 3)
        val tokens =
            res.tokens.map { tok ->
                val prim = tok.primary
                when {
                    tok.kind != "arabic" ->
                        UniversalToken(tok.kind, tok.raw, tok.startUtf16, tok.endUtf16)
                    tok.resolved && prim != null ->
                        UniversalToken(
                            "word",
                            tok.raw,
                            tok.startUtf16,
                            tok.endUtf16,
                            true,
                            tok.chatNotes,
                            ArabicGrammarSerializer.convertCandidate(
                                tok,
                                prim,
                                tok.alternatives.map {
                                    ArabicGrammarSerializer.convertCandidate(
                                        tok,
                                        it,
                                        emptyList(),
                                        repo,
                                    )
                                },
                                repo,
                            ),
                        )
                    else -> resolveUnmatchedArabicToken(tok, res.dialectFlags)
                }
            }
        return UniversalMessage(
            lang = "ar",
            isRtl = true,
            input = text,
            registerStatus = res.msaStatus,
            registerFlags =
                res.dialectFlags.map {
                    UniversalRegisterFlag(it.surface, it.dialect, it.arabic, it.msaEquiv, it.note)
                },
            phrases =
                res.phrases.map {
                    UniversalPhrase(it.phraseId, it.arabicDiac, it.meaning, it.explanation)
                },
            constructions =
                res.constructions.map {
                    ClauseBracket(
                        it.type,
                        it.shortLabel,
                        it.label,
                        it.surface,
                        it.explanation,
                        it.firstTokenIndex,
                        it.secondTokenIndex,
                    )
                },
            conceptOccurrences = GrammarDbSupport.buildOcc(tokens),
            tokens = tokens,
        )
    }

    private fun resolveUnmatchedArabicToken(
        tok: ExplainedToken,
        dialectFlags: List<DialectFlag>,
    ): UniversalToken {
        repo.analyzeEgy(ArabicGrammarNormalizer.normAr(tok.raw))?.let {
            return UniversalToken(
                "word",
                tok.raw,
                tok.startUtf16,
                tok.endUtf16,
                true,
                tok.chatNotes + "Parsed via Camel Morph EGY.",
                it,
            )
        }
        val df = dialectFlags.firstOrNull { it.surface == tok.raw && it.arabic != "ما ... ش" }
        if (df != null) {
            val dGloss =
                Regex("""“([^”]+)”""")
                    .find(df.note)
                    ?.groupValues
                    ?.get(1)
                    ?.substringBefore("/")
                    ?.trim() ?: df.msaEquiv
            val dCard =
                UniversalCard(
                    "dialect:${tok.raw}",
                    "governor",
                    df.dialect,
                    df.arabic,
                    "${df.dialect} colloquial → MSA ${df.msaEquiv}",
                    df.note,
                    "",
                )
            val dEntry =
                UniversalEntry(
                    tok.raw,
                    df.arabic,
                    dGloss.take(20),
                    listOf(df.note),
                    df.msaEquiv,
                    "dialect",
                    df.dialect,
                    listOf(MorphemePiece(tok.raw, dGloss.take(20), "dialect")),
                    mapOf("dialect" to df.dialect),
                    emptyMap(),
                    emptyList(),
                    df.note,
                    listOf(dCard),
                    listOf("core:register"),
                    dialectTag = df.dialect,
                )
            return UniversalToken(
                "word",
                tok.raw,
                tok.startUtf16,
                tok.endUtf16,
                true,
                tok.chatNotes + "Colloquial (${df.dialect}) — MSA: ${df.msaEquiv}",
                dEntry,
            )
        }
        return UniversalToken("word", tok.raw, tok.startUtf16, tok.endUtf16, false, tok.chatNotes)
    }

    internal fun explainWord(word: String): ExplainedToken =
        explainMessage(word, maxAlternatives = 3).tokens.firstOrNull { it.kind == "arabic" }
            ?: ExplainedToken(kind = "arabic", raw = word, startUtf16 = 0, endUtf16 = word.length)

    internal fun explainMessage(text: String, maxAlternatives: Int = 3): ExplainedMessage {
        val spans = ArabicGrammarNormalizer.tokenize(text)
        val arTokens = spans.filter { it.kind == "arabic" }
        val phraseMatches = matchPhrases(arTokens)
        val dialectFlags = detectDialectFlags(arTokens)
        val allCands = arTokens.mapIndexed { idx, tok ->
            val nextAl = idx + 1 < arTokens.size && arTokens[idx + 1].norm.startsWith("ال")
            analyzeWord(
                ArWordQuery(
                    tok.norm,
                    tok.cleanUnfolded,
                    tok.userDiacSkeleton,
                    tok.trailingTanween,
                    nextAl,
                ),
                24,
            )
        }
        val chosen = rerankWithContext(allCands, arTokens)
        val constructions = detectConstructions(chosen, arTokens, spans)
        val tokens = mutableListOf<ExplainedToken>()
        val conceptOcc = HashMap<String, MutableList<Int>>()
        var arIdx = 0
        for (sp in spans) {
            if (sp.kind == "space") continue
            if (sp.kind != "arabic") {
                tokens += ExplainedToken(sp.kind, sp.raw, sp.startUtf16, sp.endUtf16)
                continue
            }
            val cands = chosen[arIdx++]
            if (cands.isEmpty()) {
                tokens +=
                    ExplainedToken(
                        "arabic",
                        sp.raw,
                        sp.startUtf16,
                        sp.endUtf16,
                        resolved = false,
                        chatNotes = sp.chatNotes,
                    )
                continue
            }
            val prim = ArabicGrammarSerializer.serializeCandidate(cands[0], sp.norm, repo)
            val alts =
                cands.drop(1).take(maxAlternatives).map {
                    ArabicGrammarSerializer.serializeCandidate(it, sp.norm, repo)
                }
            val ambig = alts.isNotEmpty() && (cands[0].score - cands[1].score < 1.2)
            val tokPos = tokens.size
            for (cid in prim.conceptIds) conceptOcc.getOrPut(cid) { mutableListOf() }.add(tokPos)
            tokens +=
                ExplainedToken(
                    "arabic",
                    sp.raw,
                    sp.startUtf16,
                    sp.endUtf16,
                    resolved = true,
                    ambiguous = ambig,
                    chatNotes = sp.chatNotes,
                    primary = prim,
                    alternatives = alts,
                )
        }
        val strongDialect = dialectFlags.any {
            it.dialect != "PAN" || it.arabic !in setOf("يعني", "حبيبي")
        }
        val status =
            when {
                strongDialect -> "colloquial_markers_detected"
                arTokens.any { it.hasDiacritics } -> "msa_vocalized"
                else -> "msa_unvocalized"
            }
        return ExplainedMessage(
            text,
            status,
            dialectFlags,
            phraseMatches,
            constructions,
            conceptOcc,
            tokens,
        )
    }

    private fun detectDialectFlags(arTokens: List<TokenSpan>): List<DialectFlag> {
        val out = mutableListOf<DialectFlag>()
        for (i in arTokens.indices) {
            val tok = arTokens[i]
            repo.dialectMarkers[tok.norm]?.let { dm ->
                out +=
                    DialectFlag(
                        tok.raw,
                        tok.startUtf16,
                        tok.endUtf16,
                        dm.dialect,
                        dm.arabic,
                        dm.msaEquiv,
                        dm.note,
                    )
            }
            if (
                i > 0 &&
                    arTokens[i - 1].norm == "ما" &&
                    tok.norm.endsWith("ش") &&
                    tok.norm.length >= 4
            ) {
                out +=
                    DialectFlag(
                        "${arTokens[i - 1].raw} ${tok.raw}",
                        arTokens[i - 1].startUtf16,
                        tok.endUtf16,
                        "EGY/LEV/MAG",
                        "ما ... ش",
                        "لَمْ / لَا",
                        "Colloquial circumfix negation wrapping a verb (MSA uses لَمْ + jussive or لَا).",
                    )
            }
        }
        return out
    }

    private fun matchPhrases(arTokens: List<TokenSpan>): List<PhraseMatch> {
        val out = mutableListOf<PhraseMatch>()
        val used = HashSet<Int>()
        val norms = arTokens.map { it.norm }
        var i = 0
        while (i < norms.size) {
            var hit = false
            for (phr in repo.phrases) {
                val n = phr.tokens.size
                if (
                    i + n <= norms.size &&
                        norms.subList(i, i + n) == phr.tokens &&
                        (i until i + n).none { it in used }
                ) {
                    for (k in i until i + n) used.add(k)
                    out +=
                        PhraseMatch(
                            phr.phraseId,
                            i,
                            i + n,
                            arTokens[i].startUtf16,
                            arTokens[i + n - 1].endUtf16,
                            arTokens.subList(i, i + n).joinToString(" ") { it.raw },
                            phr.arabicDiac,
                            phr.literalGloss,
                            phr.meaning,
                            phr.register,
                            phr.explanation,
                        )
                    i += n
                    hit = true
                    break
                }
            }
            if (!hit) i++
        }
        return out
    }

    private fun analyzeWord(query: ArWordQuery, maxCandidates: Int): List<MorphCandidate> {
        val wordNorm = query.wordNorm
        if (wordNorm.isEmpty()) return emptyList()
        val n = wordNorm.length
        val prefMap = LinkedHashMap<Int, List<ArPrefRow>>()
        for (plen in 0..minOf(5, n - 1)) {
            val rows = repo.getPrefs(wordNorm.substring(0, plen))
            if (rows.isNotEmpty()) prefMap[plen] = rows
        }
        val suffMap = LinkedHashMap<Int, List<ArSuffRow>>()
        for (slen in 0..minOf(7, n - 1)) {
            val ss = if (slen == 0) "" else wordNorm.substring(n - slen)
            val rows = repo.getSuffs(ss)
            if (rows.isNotEmpty()) suffMap[slen] = rows
        }
        val candidates = mutableListOf<MorphCandidate>()
        val seenKeys = HashSet<String>()
        for ((plen, pRows) in prefMap) {
            for ((slen, xRows) in suffMap) {
                if (plen + slen >= n) continue
                val slice =
                    SplitSlice(
                        wordNorm.substring(0, plen),
                        wordNorm.substring(plen, n - slen),
                        if (slen == 0) "" else wordNorm.substring(n - slen),
                    )
                val sRows = repo.getStems(slice.stemSurf)
                if (sRows.isEmpty()) continue
                collectWordCandidates(query, slice, pRows, sRows, xRows, seenKeys, candidates)
            }
        }
        if (candidates.isEmpty()) return wiktionaryFallbackCandidates(wordNorm, query.wordUnfolded)
        return collapseCandidates(candidates, maxCandidates)
    }

    private fun collectWordCandidates(
        query: ArWordQuery,
        slice: SplitSlice,
        pRows: List<ArPrefRow>,
        sRows: List<ArStemRow>,
        xRows: List<ArSuffRow>,
        seenKeys: MutableSet<String>,
        out: MutableList<MorphCandidate>,
    ) {
        for (p in pRows) {
            for (s in sRows) {
                for (x in xRows) {
                    if (!repo.isCompatible(p.cat, s.cat, x.cat)) continue
                    buildMorphCandidate(query, slice, p, s, x, seenKeys)?.let(out::add)
                }
            }
        }
    }

    private fun buildMorphCandidate(
        query: ArWordQuery,
        slice: SplitSlice,
        p: ArPrefRow,
        s: ArStemRow,
        x: ArSuffRow,
        seenKeys: MutableSet<String>,
    ): MorphCandidate? {
        val cas = if (x.cas !in setOf("na", "u", "")) x.cas else s.cas
        val sttRaw = if (x.stt !in setOf("na", "u", "")) x.stt else s.stt
        val stt = if (p.prc0 == "Al_det" && sttRaw in setOf("i", "na", "u", "")) "d" else sttRaw
        val mod =
            if (s.pos == "verb" && s.asp == "i") {
                if (x.mod !in setOf("na", "u", "")) x.mod else s.mod
            } else "na"
        val genRaw = if (x.gen !in setOf("na", "")) x.gen else s.gen
        val numRaw = if (x.num !in setOf("na", "")) x.num else s.num
        val (per, gen, num) =
            ArabicGrammarSerializer.resolveVerbPgn(
                s.pos,
                s.asp,
                p.gloss,
                x.bw,
                s.per,
                genRaw,
                numRaw,
            )
        val wordDiacRaw = "${p.diac}${s.diac}${x.diac}".replace("#", "").replace("\u0640", "")
        val isMaPrep =
            s.lexNorm == "مع" &&
                s.pos == "noun" &&
                (wordDiacRaw == "مَعٌ" || (wordDiacRaw == "مَع" && cas == "u"))
        val wordDiac = if (isMaPrep) "مَعَ" else wordDiacRaw
        val casEff = if (isMaPrep) "a" else cas
        val dk =
            "$wordDiac|${s.lexNorm}|${s.pos}|${p.prc3}|${p.prc2}|${p.prc1}|${p.prc0}|${x.enc0}|${s.asp}|${s.vox}|$mod|$casEff"
        if (!seenKeys.add(dk)) return null
        val lSkel = ArabicGrammarNormalizer.skelAr(s.lex)
        val wikt = repo.lookupWiktionary(s.pos, s.lexNorm, lSkel)
        val root = s.root.ifEmpty { wikt?.root?.replace('-', '.').orEmpty() }
        val vf =
            if (s.pos == "verb" && !wikt?.verbForm.isNullOrEmpty()) wikt.verbForm
            else ArabicGrammarSerializer.inferVerbForm(s.patAbs, lSkel, s.pos)
        val wInfo = toWiktionaryInfo(wikt)
        val (oPen, oNotes) = ArabicGrammarScoring.orthoPenalty(query.wordUnfolded, wordDiac)
        val dPen =
            ArabicGrammarScoring.diacMismatchPenalty(
                query.userVoc,
                wordDiac,
                query.nextStartsWithAl,
            )
        val score =
            ArabicGrammarScoring.scoreCandidate(
                ArScoreInput(
                    query,
                    s,
                    p,
                    x,
                    wordDiac,
                    casEff,
                    stt,
                    wInfo,
                    repo.getFreq(s.lexNorm),
                ),
                oPen,
                dPen,
            )
        return MorphCandidate(
            "camel_morph",
            slice.prefSurf,
            slice.stemSurf,
            slice.suffSurf,
            p.diac.replace("#", ""),
            s.diac.replace("#", ""),
            x.diac.replace("#", ""),
            wordDiac,
            s.lex,
            s.lexNorm,
            lSkel,
            s.pos,
            s.ud,
            s.gloss,
            p.gloss,
            x.gloss,
            root,
            s.pattern,
            s.patAbs,
            vf,
            p.prc3,
            p.prc2,
            p.prc1,
            p.prc0,
            x.enc0,
            s.asp,
            s.vox,
            mod,
            per,
            gen,
            num,
            stt,
            casEff,
            s.rat,
            x.bw,
            s.lp,
            score,
            "",
            wInfo,
            oNotes,
        )
    }

    private fun toWiktionaryInfo(wikt: ArWiktRow?): WiktionaryInfo =
        wikt?.let {
            WiktionaryInfo(
                it.glosses,
                it.usageNotes,
                it.verbInfo,
                it.derivType,
                it.etymology,
                it.exampleText,
                it.plurals,
                it.register,
                it.isColloquial,
            )
        } ?: WiktionaryInfo()

    private fun wiktionaryFallbackCandidates(
        wordNorm: String,
        wordUnfolded: String,
    ): List<MorphCandidate> =
        repo.getWiktByNorm(wordNorm).take(4).map { w ->
            MorphCandidate(
                "wiktionary_fallback",
                "",
                wordNorm,
                "",
                "",
                wordUnfolded,
                "",
                wordUnfolded,
                wordUnfolded,
                wordNorm,
                ArabicGrammarNormalizer.skelAr(wordUnfolded),
                w.pos,
                "",
                w.glosses,
                "",
                "",
                w.root.replace('-', '.'),
                "",
                "",
                if (w.pos == "verb") w.verbForm else "",
                "0",
                "0",
                "0",
                "0",
                "0",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "na",
                "",
                -10.0,
                if (w.isColloquial) -3.0 else -2.0,
                "",
                WiktionaryInfo(
                    w.glosses,
                    w.usageNotes,
                    w.verbInfo,
                    w.derivType,
                    w.etymology,
                    w.exampleText,
                    w.plurals,
                    w.register,
                    w.isColloquial,
                ),
            )
        }

    private fun collapseCandidates(
        candidates: MutableList<MorphCandidate>,
        maxCandidates: Int,
    ): List<MorphCandidate> {
        candidates.sortWith(
            compareByDescending<MorphCandidate> { it.score }
                .thenBy { it.pos }
                .thenBy { it.lemmaNorm }
        )
        val collapsed = mutableListOf<MorphCandidate>()
        val seenDistinct = HashSet<String>()
        for (c in candidates) {
            val prc2Grp =
                if (c.prc2.startsWith("fa_")) "fa"
                else if (c.prc2.startsWith("wa_")) "wa" else c.prc2
            val k =
                "${c.lemmaSkel}|${c.pos}|${c.prc3}|$prc2Grp|${c.prc1}|${c.prc0}|${c.enc0}|${c.asp}|${c.vox}|${c.verbForm}|${if (c.pos == "verb") "${c.per}:${c.gen}:${c.num}" else ""}"
            if (!seenDistinct.add(k)) continue
            collapsed += c
            if (collapsed.size >= maxCandidates) break
        }
        return collapsed
    }

    private fun rerankWithContext(
        allCands: List<List<MorphCandidate>>,
        arTokens: List<TokenSpan>,
    ): List<List<MorphCandidate>> {
        val out = mutableListOf<List<MorphCandidate>>()
        for (i in allCands.indices) {
            val cands = allCands[i]
            if (cands.isEmpty()) {
                out.add(emptyList())
                continue
            }
            val prev = if (i > 0) out[i - 1].firstOrNull() else null
            val prevNorm = if (i > 0) arTokens[i - 1].norm else ""
            val prevUnf = if (i > 0) arTokens[i - 1].cleanUnfolded else ""
            val eff = resolveGovernorEffect(prev, prevNorm)
            val nextTok = arTokens.getOrNull(i + 1)
            val nextTop = allCands.getOrNull(i + 1)?.firstOrNull()
            val ranked = cands.sortedByDescending { c ->
                c.score + contextBonus(c, prev, eff, arTokens[i], nextTok, nextTop)
            }
            val top = ranked.first()
            val govMod =
                if (top.pos == "verb" && top.asp == "i") {
                    when {
                        eff == "jussive_next" -> "j"
                        eff == "subjunctive_next" ||
                            (prevNorm == "ان" && prevUnf != "إن" && prev?.lemmaDiac != "أَنَّ") ->
                            "s"
                        else -> ""
                    }
                } else ""
            out.add(
                if (govMod.isNotEmpty()) listOf(top.copy(governedMod = govMod)) + ranked.drop(1)
                else ranked
            )
        }
        return out
    }

    private fun resolveGovernorEffect(prev: MorphCandidate?, prevNorm: String): String {
        val base = if (prevNorm.isNotEmpty()) repo.governorEffects[prevNorm].orEmpty() else ""
        if (prevNorm == "ان" && prev != null) {
            return when (prev.lemmaDiac) {
                "أَنْ" -> "subjunctive_next"
                "أَنَّ",
                "إِنَّ",
                "أَنّ",
                "إِنّ" -> "acc_subject"
                else -> base
            }
        }
        return base
    }

    private fun contextBonus(
        c: MorphCandidate,
        prev: MorphCandidate?,
        eff: String,
        tok: TokenSpan,
        nextTok: TokenSpan?,
        nextTop: MorphCandidate?,
    ): Double {
        var b = ArabicGrammarScoring.governorBonus(c, prev, eff)
        if (
            tok.norm == "علي" &&
                nextTok != null &&
                nextTok.norm != "ان" &&
                c.pos == "prep" &&
                c.enc0 == "0"
        ) {
            b += 1.0
        }
        if (
            tok.norm == "ان" &&
                tok.cleanUnfolded != "إن" &&
                !tok.userDiacSkeleton.contains(ArabicGrammarNormalizer.SHADDA) &&
                nextTop != null &&
                nextTop.pos == "verb" &&
                nextTop.asp == "i" &&
                c.lemmaDiac == "أَنْ"
        ) {
            b += 1.4
        }
        if (prev != null && prev.pos in ArabicGrammarConstants.NOUN_LIKE_POS && c.pos == "adj") {
            if (prev.stt == c.stt && c.stt in setOf("d", "i")) b += 0.6
            if (prev.gen == c.gen && c.gen in setOf("m", "f")) b += 0.4
        }
        return b
    }

    private fun detectConstructions(
        chosen: List<List<MorphCandidate>>,
        arTokens: List<TokenSpan>,
        spans: List<TokenSpan>,
    ): List<ConstructionNote> {
        val out = mutableListOf<ConstructionNote>()
        val arPositions =
            spans
                .filter { it.kind != "space" }
                .mapIndexedNotNull { idx, sp ->
                    if (sp.kind == "arabic") idx else null
                }
        for (i in 0 until chosen.size - 1) {
            val a = chosen[i].firstOrNull() ?: continue
            val b = chosen[i + 1].firstOrNull() ?: continue
            val ta = arTokens[i]
            val eff = repo.governorEffects[ta.norm] ?: repo.governorEffects[a.lemmaNorm].orEmpty()
            ArabicGrammarScoring.pairConstruction(
                    a,
                    b,
                    ta,
                    arTokens[i + 1],
                    arPositions[i] to arPositions[i + 1],
                    eff,
                )
                ?.let(out::add)
        }
        return out
    }
}
