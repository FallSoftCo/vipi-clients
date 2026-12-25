package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.immersion.ViGrammarRules.ALLOWED_PARTICLE_COMPOUNDS_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.CHAT_ABBREV_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.CLASSIFIERS_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.CLOSED_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.KINSHIP_PRONOUNS_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.NON_MERGE_STARTERS_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.NUMERALS_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.PHRASE_PUNCT_RE
import co.fallsoft.vipi.immersion.ViGrammarRules.POS_FALLBACK_CARDS_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.PUNCT_RE_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.WORD_ATOM_RE_VI
import co.fallsoft.vipi.immersion.ViGrammarRules.detectConstructionsVi
import co.fallsoft.vipi.immersion.ViGrammarRules.detectViTones
import co.fallsoft.vipi.immersion.ViGrammarRules.foldVi
import co.fallsoft.vipi.immersion.ViGrammarRules.foldViAscii
import co.fallsoft.vipi.immersion.ViGrammarRules.normVi
import java.io.File
import java.util.Locale

/**
 * Dedicated offline Vietnamese (`vi`) analytic tonal + multi-syllable compound grammar analyzer
 * backed by `vietnamese-grammar-v1.sqlite`.
 */
internal class ViGrammarAnalyzer internal constructor(support: GrammarDbSupport) :
    V2GrammarPackEngine(support, isRtl = false, attribution = VI_ATTRIBUTION) {
    constructor(dbFile: File) : this(GrammarDbSupport("vi", dbFile))

    private val compounds: Set<String> =
        HashSet<String>(loadMultiWordLexiconNorms()).apply {
            addAll(KINSHIP_PRONOUNS_VI.keys)
            addAll(CLOSED_VI.keys)
            addAll(ALLOWED_PARTICLE_COMPOUNDS_VI)
        }

    private fun viLex(norm: String): List<GrammarLexRow> = queryLexSea(norm)

    private fun viLexAscii(asciiNorm: String): List<GrammarLexRow> =
        queryLexByReadingNorm(asciiNorm)

    override fun explain(text: String): UniversalMessage {
        val rawItems =
            scanProtectedAndChunks(text, WORD_ATOM_RE_VI) { seg, baseU16 ->
                tokenizeSpanCompounds(seg, baseU16)
            }

        val wordIndices = rawItems.indices.filter { rawItems[it].kind == "word" }
        val prevMap = HashMap<Int, String>(wordIndices.size)
        val nextMap = HashMap<Int, String>(wordIndices.size)
        for ((posI, wi) in wordIndices.withIndex()) {
            prevMap[wi] = if (posI > 0) rawItems[wordIndices[posI - 1]].raw else ""
            nextMap[wi] =
                if (posI + 1 < wordIndices.size) rawItems[wordIndices[posI + 1]].raw else ""
        }

        val tokens = ArrayList<UniversalToken>(rawItems.size)
        val regFlags = mutableListOf<UniversalRegisterFlag>()
        for ((idx, item) in rawItems.withIndex()) {
            if (item.kind != "word") {
                tokens += UniversalToken(item.kind, item.raw, item.startUtf16, item.endUtf16)
                continue
            }
            val sn = foldVi(item.raw)
            val rm = support.regMarkers[sn]
            if (rm != null) regFlags += rm.copy(surface = item.raw)
            val isStart =
                idx == 0 ||
                    (rawItems[idx - 1].kind == "punct" &&
                        rawItems[idx - 1].raw in SENT_START_PUNCTS)
            val (prim0, cnotes) =
                analyzeToken(item.raw, prevMap[idx].orEmpty(), nextMap[idx].orEmpty(), isStart)
            if (rm != null && rm.note !in cnotes) cnotes += rm.note
            val prim = prim0 ?: rm?.let { buildRegFallbackEntry(item.raw, it) }
            tokens +=
                UniversalToken(
                    kind = "word",
                    raw = item.raw,
                    startUtf16 = item.startUtf16,
                    endUtf16 = item.endUtf16,
                    resolved = prim != null,
                    chatNotes = cnotes,
                    primary = prim,
                )
        }

        val textNorm = " ${collapseWhitespace(PHRASE_PUNCT_RE.replace(foldVi(text), " "))} "
        val textAscii = " ${foldViAscii(textNorm)} "
        val phrases =
            support.phrases
                .filter { p ->
                    " ${p.pattern} " in textNorm || " ${foldViAscii(p.pattern)} " in textAscii
                }
                .map { UniversalPhrase(it.id, it.displayForm, it.meaning, it.explanation) }

        val wToks = tokens.filter { it.kind == "word" }
        val norms = wToks.map { foldVi(it.raw) }
        val hasPolite = norms.any { it in POLITE_MARKERS }
        val hasChatSlang = regFlags.any { it.variety == "CHAT" || it.variety == "SLANG" }
        val regStatus =
            when {
                hasChatSlang -> "chat_slang_detected"
                hasPolite -> "polite"
                else -> "standard"
            }
        return assembleMessage(
            text,
            regStatus,
            regFlags,
            phrases,
            detectConstructionsVi(wToks),
            tokens,
        )
    }

    private fun tokenizeSpanCompounds(seg: String, baseU16: Int): List<V2RawPiece> {
        val atoms = mutableListOf<V2RawPiece>()
        var u16 = baseU16
        for (m in WORD_ATOM_RE_VI.findAll(seg)) {
            val v = m.value
            val ul = v.length
            val kind =
                when {
                    v.all(Char::isWhitespace) -> "space"
                    PUNCT_RE_VI.matches(v) -> "punct"
                    v.isNotEmpty() && v[0].isLetterOrDigit() -> "word"
                    else -> "other"
                }
            atoms += V2RawPiece(kind, v, u16, u16 + ul)
            u16 += ul
        }

        val out = mutableListOf<V2RawPiece>()
        var i = 0
        val n = atoms.size
        while (i < n) {
            val atom = atoms[i]
            if (atom.kind == "space") {
                i += 1
                continue
            }
            if (atom.kind != "word") {
                out += atom
                i += 1
                continue
            }
            val mergedL = findLongestCompound(atoms, i)
            if (mergedL > 1) {
                val endIdx = i + 2 * (mergedL - 1)
                val spanRaw = buildString {
                    for (j in i..endIdx) append(atoms[j].raw)
                }
                out += V2RawPiece("word", spanRaw, atom.startUtf16, atoms[endIdx].endUtf16)
                i += 2 * mergedL - 1
            } else {
                out += atom
                i += 1
            }
        }
        return out
    }

    private fun findLongestCompound(atoms: List<V2RawPiece>, startIdx: Int): Int {
        val n = atoms.size
        for (len in 4 downTo 2) {
            val endIdx = startIdx + 2 * (len - 1)
            if (endIdx >= n) continue
            val rawSyls = ArrayList<String>(len)
            rawSyls += atoms[startIdx].raw
            var ok = true
            for (k in 1 until len) {
                val spAtom = atoms[startIdx + 2 * k - 1]
                val wAtom = atoms[startIdx + 2 * k]
                if (
                    spAtom.kind != "space" ||
                        '\n' in spAtom.raw ||
                        spAtom.raw.length > 1 ||
                        wAtom.kind != "word"
                ) {
                    ok = false
                    break
                }
                rawSyls += wAtom.raw
            }
            if (!ok) continue
            val sylNorms = rawSyls.map(::foldVi)
            val candNorm = sylNorms.joinToString(" ")
            val isRedup = len == 2 && sylNorms[0] == sylNorms[1] && viLex(sylNorms[0]).isNotEmpty()
            if (canMergeCompound(candNorm, sylNorms, rawSyls) || isRedup) return len
        }
        return 1
    }

    private fun canMergeCompound(
        candNorm: String,
        sylNorms: List<String>,
        rawSyls: List<String>,
    ): Boolean {
        if (candNorm !in compounds) return false
        if (
            rawSyls.size == 2 &&
                rawSyls[0].firstOrNull()?.isUpperCase() == true &&
                rawSyls[1].firstOrNull()?.isLowerCase() == true
        ) {
            if (
                sylNorms[0] !in KINSHIP_PRONOUNS_VI &&
                    sylNorms[0] !in CLOSED_VI &&
                    candNorm !in ALLOWED_PARTICLE_COMPOUNDS_VI
            ) {
                val rows = viLex(candNorm)
                if (rows.isEmpty() || rows[0].pos == "propn") return false
            }
        }
        if (sylNorms[0] in NON_MERGE_STARTERS_VI && candNorm !in ALLOWED_PARTICLE_COMPOUNDS_VI) {
            return false
        }
        return true
    }

    private fun cardsForVi(
        sn: String,
        pos: String,
        isCompound: Boolean,
        prevN: String,
        nextN: String,
    ): List<UniversalCard> {
        val cids = mutableListOf<String>()
        KINSHIP_PRONOUNS_VI[sn]?.cardId?.let { cids += it }
        CLASSIFIERS_VI[sn]?.second?.let { clCid ->
            if (prevN in NUMERALS_VI || prevN in CL_CARD_PREVS || nextN.isNotEmpty()) cids += clCid
        }
        CLOSED_VI[sn]?.cardId?.let { cids += it }
        if (sn == "đi" && prevN.isNotEmpty() && prevN !in DI_VERB_PREVS && nextN.isEmpty()) {
            cids.add(0, "vi:sfp:polite_mood")
        }
        if (sn == "được" && prevN.isNotEmpty() && prevN !in DUOC_CARD_PREVS) {
            if ("vi:modal:duoc" !in cids) cids.add(0, "vi:modal:duoc")
        }
        if (isCompound && "vi:comp:compound" !in cids) cids += "vi:comp:compound"
        if (cids.isEmpty()) cids += POS_FALLBACK_CARDS_VI[pos] ?: "vi:pos:noun"
        return cardsForIds(cids)
    }

    private fun buildRegFallbackEntry(raw: String, rm: UniversalRegisterFlag): UniversalEntry =
        buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = rm.stdEquiv,
                pos = "part",
                shortGloss = rm.stdEquiv,
                senses = listOf(rm.note),
                cards = cardsForVi(foldVi(rm.stdEquiv), "part", false, "", ""),
                reading = detectViTones(rm.stdEquiv),
                subpos = rm.variety.lowercase(Locale.ROOT),
                morphemes = listOf(MorphemePiece(raw, rm.stdEquiv, "part")),
                features = mapOf("register" to rm.variety),
                meta =
                    V2NotesConcepts(
                        extraNote = rm.note,
                        extraConcepts = listOf("core:register"),
                    ),
            )
        )

    private fun analyzeToken(
        raw: String,
        prevRaw: String,
        nextRaw: String,
        isSentStart: Boolean,
    ): Pair<UniversalEntry?, MutableList<String>> {
        val sn = foldVi(raw)
        val prevN = foldVi(prevRaw)
        val nextN = foldVi(nextRaw)
        val isCompound = ' ' in sn || '-' in sn
        val chatNotes = mutableListOf<String>()

        if (
            !isSentStart &&
                raw.firstOrNull()?.isUpperCase() == true &&
                raw.any(Char::isLetter) &&
                sn !in KINSHIP_PRONOUNS_VI &&
                sn !in CLOSED_VI &&
                sn !in CHAT_ABBREV_VI
        ) {
            val tones = detectViTones(raw)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = sn,
                    pos = "propn",
                    shortGloss = raw,
                    senses = listOf("proper noun / name ($raw)"),
                    cards = cardsForVi(sn, "propn", isCompound, prevN, nextN),
                    reading = tones,
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw, "propn")),
                    features = mapOf("tone" to tones),
                    meta = V2NotesConcepts(extraConcepts = listOf("vi:tone_diacritics")),
                )
            ) to chatNotes
        }

        CHAT_ABBREV_VI[sn]?.let { ab ->
            return buildChatAbbrevEntry(raw, ab, prevN, nextN, chatNotes) to chatNotes
        }
        KINSHIP_PRONOUNS_VI[sn]?.let { kin ->
            return buildKinshipEntry(raw, sn, kin, isCompound, prevN, nextN) to chatNotes
        }
        CLASSIFIERS_VI[sn]?.let { (clGl, _) ->
            return buildClassifierEntry(raw, sn, clGl, prevN, nextN) to chatNotes
        }
        CLOSED_VI[sn]?.let { cl ->
            return buildClosedEntry(raw, sn, cl, isCompound, prevN, nextN) to chatNotes
        }

        return analyzeLexAndFallback(raw, sn, isCompound, prevN, nextN, chatNotes) to chatNotes
    }

    private fun buildChatAbbrevEntry(
        raw: String,
        ab: ViChatSpec,
        prevN: String,
        nextN: String,
        chatNotes: MutableList<String>,
    ): UniversalEntry {
        chatNotes += ab.note
        val cards =
            support.cards[ab.cardId]?.let(::listOf)
                ?: cardsForVi(ab.canonicalSurface, ab.pos, ' ' in ab.canonicalSurface, prevN, nextN)
        val unote = firstUsageNote(viLex(ab.canonicalSurface))
        val tones = detectViTones(ab.canonicalSurface)
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = ab.canonicalSurface,
                pos = ab.pos,
                shortGloss = ab.shortGloss,
                senses = listOf(ab.note),
                cards = cards,
                reading = tones,
                subpos = "teencode",
                morphemes =
                    listOf(
                        MorphemePiece(raw, "= ${ab.canonicalSurface} (${ab.shortGloss})", ab.pos)
                    ),
                features = mapOf("tone" to tones, "register" to "chat"),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { ab.note },
                        extraConcepts = listOf("vi:tone_diacritics", "core:register"),
                    ),
            )
        )
    }

    private fun buildKinshipEntry(
        raw: String,
        sn: String,
        kin: ViKinshipSpec,
        isCompound: Boolean,
        prevN: String,
        nextN: String,
    ): UniversalEntry {
        val unote = firstUsageNote(viLex(sn))
        val tones = detectViTones(sn)
        val morphs =
            if (isCompound) {
                raw.trim().split(WS_SPLIT).mapIndexed { i, p ->
                    MorphemePiece(p, if (i == 0) kin.shortGloss else "3rd-person pointer", "pron")
                }
            } else {
                listOf(MorphemePiece(raw, kin.shortGloss, "pron"))
            }
        val feats = LinkedHashMap<String, String>()
        feats["tone"] = tones
        if (sn == "chúng ta" || sn == "chúng mình") feats["clusivity"] = "incl"
        else if (sn == "chúng tôi") feats["clusivity"] = "excl"
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = sn,
                pos = kin.pos,
                shortGloss = kin.shortGloss,
                senses = listOf(kin.note),
                cards = cardsForVi(sn, kin.pos, isCompound, prevN, nextN),
                reading = tones,
                subpos = "kinship",
                morphemes = morphs,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote.ifEmpty { kin.note },
                        extraConcepts = listOf("vi:kinship_pronouns", "vi:tone_diacritics"),
                    ),
            )
        )
    }

    private fun buildClassifierEntry(
        raw: String,
        sn: String,
        clGl: String,
        prevN: String,
        nextN: String,
    ): UniversalEntry {
        val isClCtx =
            prevN in NUMERALS_VI ||
                prevN in CL_CTX_PREVS ||
                (nextN.isNotEmpty() && sn in STRONG_CLASSIFIERS)
        val posOut = if (isClCtx || sn in ALWAYS_CLASSIFIERS) "classifier" else "noun"
        val unote = firstUsageNote(viLex(sn))
        val tones = detectViTones(sn)
        val head = clGl.substringBefore(" / ")
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = sn,
                pos = posOut,
                shortGloss = head.take(22),
                senses = listOf(clGl),
                cards = cardsForVi(sn, "classifier", false, prevN, nextN),
                reading = tones,
                subpos = "loại từ",
                morphemes = listOf(MorphemePiece(raw, head.take(18), "classifier")),
                features = mapOf("tone" to tones),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        conceptPos = "classifier",
                        extraConcepts = listOf("vi:classifiers_cai_con", "vi:tone_diacritics"),
                    ),
            )
        )
    }

    private fun buildClosedEntry(
        raw: String,
        sn: String,
        cl: ViClosedSpec,
        isCompound: Boolean,
        prevN: String,
        nextN: String,
    ): UniversalEntry {
        var cpos = cl.pos
        var cgl = cl.shortGloss
        if (sn == "được" && prevN.isNotEmpty() && prevN !in DUOC_MODAL_BLOCK_PREVS) {
            cgl = "can / able to"
            cpos = "adv"
        } else if (sn == "không" && nextN.isEmpty() && prevN.isNotEmpty()) {
            cgl = "yes/no Q? (or not)"
        } else if (sn == "cho" && (prevN.isEmpty() || prevN in CHO_VERB_PREVS)) {
            cpos = "verb"
            cgl = "give / allow"
        }
        val unote = firstUsageNote(viLex(cl.lemma))
        val tones = detectViTones(cl.lemma)
        val morphs =
            raw.trim().split(WS_SPLIT).mapIndexed { i, p ->
                MorphemePiece(p, if (i == 0) cgl else "part", cpos)
            }
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = cl.lemma,
                pos = cpos,
                shortGloss = cgl,
                senses = listOf(cgl),
                cards = cardsForVi(sn, cpos, isCompound, prevN, nextN),
                reading = tones,
                subpos = cl.subpos,
                morphemes = morphs,
                features = mapOf("tone" to tones),
                meta =
                    V2NotesConcepts(
                        usageNotes = unote,
                        extraNote = unote,
                        extraConcepts = listOf("vi:tone_diacritics"),
                    ),
            )
        )
    }

    private fun analyzeLexAndFallback(
        raw: String,
        sn: String,
        isCompound: Boolean,
        prevN: String,
        nextN: String,
        chatNotes: MutableList<String>,
    ): UniversalEntry? {
        var rows = viLex(sn)
        if (rows.isEmpty() && raw.firstOrNull()?.isUpperCase() == true) {
            rows = viLex(normVi(raw))
        }
        if (
            rows.isEmpty() && sn.all { it.code < 128 } && sn.any(Char::isLetter) && sn.length >= 2
        ) {
            val arows = viLexAscii(foldViAscii(sn))
            if (arows.isNotEmpty()) {
                rows = arows
                if (arows[0].surf.lowercase(Locale.ROOT) != sn) {
                    chatNotes += "Diacritic-free chat spelling matched ‘${arows[0].surf}’."
                }
            }
        }
        if (rows.isNotEmpty()) {
            return buildLexRowEntry(raw, rows[0], isCompound, prevN, nextN)
        }
        return buildRedupAndNumericFallback(raw, sn, isCompound, prevN, nextN)
    }

    private fun buildLexRowEntry(
        raw: String,
        top: GrammarLexRow,
        isCompound: Boolean,
        prevN: String,
        nextN: String,
    ): UniversalEntry {
        val tones = top.reading.ifEmpty { detectViTones(top.lemma) }
        val sylParts = raw.trim().split(WS_SPLIT).filter(String::isNotEmpty)
        val morphs =
            if (sylParts.size >= 2) {
                sylParts.map { sp ->
                    val spGl = viLex(foldVi(sp)).firstOrNull()?.shortGloss ?: top.shortGloss
                    MorphemePiece(sp, spGl, "syllable")
                }
            } else {
                listOf(MorphemePiece(raw, top.shortGloss, top.pos))
            }
        val feats = LinkedHashMap<String, String>()
        feats["tone"] = tones
        if (sylParts.size > 1) feats["syllables"] = sylParts.size.toString()
        val extraC =
            if (isCompound) listOf("vi:tone_diacritics", "vi:compound_words")
            else listOf("vi:tone_diacritics")
        return buildEntry(
            V2EntrySpec(
                surface = raw,
                lemma = if (top.pos != "propn") foldVi(top.lemma) else top.lemma,
                pos = top.pos,
                shortGloss = top.shortGloss,
                senses = splitSenses(top.senses),
                cards = cardsForVi(foldVi(top.lemma), top.pos, isCompound, prevN, nextN),
                reading = tones,
                subpos = top.subpos.ifEmpty { if (isCompound) "compound" else "" },
                morphemes = morphs,
                features = feats,
                meta =
                    V2NotesConcepts(
                        usageNotes = top.usageNotes,
                        extraNote = top.preferredNote,
                        extraConcepts = extraC,
                    ),
            )
        )
    }

    private fun buildRedupAndNumericFallback(
        raw: String,
        sn: String,
        isCompound: Boolean,
        prevN: String,
        nextN: String,
    ): UniversalEntry? {
        val parts = sn.split(' ')
        if (parts.size == 2 && parts[0] == parts[1]) {
            viLex(parts[0]).firstOrNull()?.let { b ->
                val tones = detectViTones(sn)
                return buildEntry(
                    V2EntrySpec(
                        surface = raw,
                        lemma = sn,
                        pos = b.pos,
                        shortGloss = "kind of ${b.shortGloss}".take(22),
                        senses =
                            listOf(
                                "reduplicated (từ láy) attenuated form of ${b.lemma} (‘somewhat ${b.shortGloss}’)"
                            ),
                        cards = cardsForVi(sn, b.pos, true, prevN, nextN),
                        reading = tones,
                        subpos = "redup",
                        morphemes =
                            listOf(
                                MorphemePiece(parts[0], b.shortGloss, b.pos),
                                MorphemePiece(parts[1], "redup (attenuated)", "redup"),
                            ),
                        features = mapOf("tone" to tones, "redup" to "full"),
                        meta =
                            V2NotesConcepts(
                                usageNotes = b.usageNotes,
                                extraNote =
                                    "Full syllable reduplication softens or extends ‘${b.lemma}’.",
                                extraConcepts = listOf("vi:compound_words", "vi:tone_diacritics"),
                            ),
                    )
                )
            }
        }
        if (isAsciiDigits(raw)) {
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "num",
                    shortGloss = raw,
                    senses = listOf("numeral $raw"),
                    cards = cardsForVi(sn, "num", false, prevN, nextN),
                    subpos = "digit",
                    morphemes = listOf(MorphemePiece(raw, raw, "num")),
                )
            )
        }
        if (raw.firstOrNull()?.isUpperCase() == true && raw.any(Char::isLetter)) {
            val tones = detectViTones(raw)
            return buildEntry(
                V2EntrySpec(
                    surface = raw,
                    lemma = raw,
                    pos = "propn",
                    shortGloss = raw,
                    senses = listOf("proper name $raw"),
                    cards = cardsForVi(sn, "propn", isCompound, prevN, nextN),
                    reading = tones,
                    subpos = "name",
                    morphemes = listOf(MorphemePiece(raw, raw, "propn")),
                    features = mapOf("tone" to tones),
                    meta = V2NotesConcepts(extraConcepts = listOf("vi:tone_diacritics")),
                )
            )
        }
        return null
    }

    companion object {
        private const val VI_ATTRIBUTION = "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"
        private val WS_SPLIT = Regex("""\s++""")
        private val SENT_START_PUNCTS = setOf(".", "!", "?", ":", "\"", "“")
        private val POLITE_MARKERS = setOf("ạ", "dạ", "vâng")
        private val CL_CARD_PREVS = setOf("những", "mấy", "các", "mỗi")
        private val CL_CTX_PREVS = setOf("những", "mấy", "các", "mỗi", "vài")
        private val STRONG_CLASSIFIERS = setOf("cái", "chiếc", "quyển", "cuốn", "bức")
        private val ALWAYS_CLASSIFIERS = setOf("quyển", "cuốn", "chiếc", "bức")
        private val DI_VERB_PREVS =
            setOf(
                "sẽ",
                "đang",
                "đã",
                "không",
                "chưa",
                "muốn",
                "cùng",
                "mình",
                "tôi",
                "bạn",
                "anh",
                "chị",
                "em",
            )
        private val DUOC_CARD_PREVS =
            setOf("tôi", "bạn", "anh", "chị", "em", "mình", "không", "chưa", "đã", "sẽ")
        private val DUOC_MODAL_BLOCK_PREVS =
            setOf("tôi", "bạn", "anh", "chị", "em", "mình", "họ", "nó", "đã", "sẽ", "vẫn", "cũng")
        private val CHO_VERB_PREVS =
            setOf("tôi", "bạn", "anh", "chị", "em", "mình", "đã", "sẽ", "hãy", "đừng")
    }
}
