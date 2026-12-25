package co.fallsoft.vipi.immersion

import java.util.Locale

/**
 * Pure serialization, gloss distillation, Sun/Moon assimilation, and [UniversalEntry] projection
 * helpers for [ArabicGrammarEngine].
 */
internal object ArabicGrammarSerializer {
    fun serializeCandidate(
        c: MorphCandidate,
        tokNorm: String,
        repo: ArabicGrammarDbRepository,
    ): AnalyzedCandidate {
        val effMod = c.governedMod.ifEmpty { if (c.pos == "verb" && c.asp == "i") c.mod else "" }
        val cardList =
            ArabicGrammarScoring.collectCandidateCards(
                c,
                tokNorm,
                effMod,
                repo.cards,
                repo.patterns,
            )
        val (shortGloss, senses) = buildGlossAndSenses(c)
        return AnalyzedCandidate(
            c,
            shortGloss,
            senses,
            cardList,
            collectCandidateConcepts(c, cardList, repo.concepts),
            repo.getRootSiblings(c.root, c.lemmaNorm),
            buildCandidateFeatures(c, effMod),
        )
    }

    fun convertCandidate(
        tok: ExplainedToken,
        c: AnalyzedCandidate,
        alts: List<UniversalEntry>,
        repo: ArabicGrammarDbRepository,
    ): UniversalEntry {
        val r = c.raw
        val morphs = buildList {
            val pg = cleanMorphGloss(r.prefixGloss)
            if (r.prefixDiac.isNotEmpty() && pg.isNotEmpty()) {
                add(MorphemePiece(r.prefixDiac, pg, "prefix"))
            }
            add(MorphemePiece(r.stemDiac.ifEmpty { tok.raw }, c.shortGloss, "stem"))
            val sg = cleanMorphGloss(r.suffixGloss)
            if (r.suffixDiac.isNotEmpty() && sg.isNotEmpty()) {
                add(MorphemePiece(r.suffixDiac, sg, "suffix"))
            }
        }
        val uCards =
            c.cards.map {
                UniversalCard(
                    it.cardId,
                    it.category,
                    it.code,
                    it.arabic,
                    it.title,
                    it.explanation,
                    it.example,
                )
            }
        val sm = detectSunMoon(c)
        val cids =
            (c.conceptIds +
                    if (sm.startsWith("Sun letter")) listOf("ar:sun_letters") else emptyList())
                .distinct()
        return UniversalEntry(
            surface = tok.raw,
            reading = r.wordDiac.ifEmpty { tok.raw },
            shortGloss = c.shortGloss,
            senses = c.senses,
            lemma = r.lemmaDiac,
            pos = r.pos,
            subpos = if (r.verbForm.isNotEmpty()) "Form ${r.verbForm}" else r.wikt.derivType,
            morphemes = morphs,
            features = c.features,
            paradigm = repo.getVerbParadigm(c),
            chars = emptyList(),
            extraNote = r.orthoNotes.joinToString(" "),
            cards = uCards,
            conceptIds = cids,
            root = r.root,
            rootSiblings = c.rootSiblings,
            altReadings = alts,
            sunMoonNote = sm,
            wiktVerbInfo = r.wikt.verbInfo,
            wiktUsageNotes = r.wikt.usageNotes,
            wiktExample = r.wikt.exampleText,
            wiktEtymology = r.wikt.etymology,
            plurals = r.wikt.plurals,
            registerTag = r.wikt.register,
        )
    }

    fun inferVerbForm(patAbs: String, lemmaSkel: String, pos: String): String {
        if (pos != "verb") return ""
        val pa = patAbs.replace('ٱ', 'ا').replace('أ', 'ا').replace('إ', 'ا')
        if (pa.startsWith("است") || (lemmaSkel.startsWith("است") && lemmaSkel.length >= 6)) {
            return "X"
        }
        if (lemmaSkel.contains(ArabicGrammarNormalizer.SHADDA) && lemmaSkel.startsWith("ت")) {
            return "V"
        }
        if (lemmaSkel.contains(ArabicGrammarNormalizer.SHADDA)) return "II"
        return ""
    }

    fun resolveVerbPgn(
        pos: String,
        asp: String,
        pGloss: String,
        bw: String,
        sPer: String,
        gen: String,
        num: String,
    ): Triple<String, String, String> {
        if (pos != "verb") return Triple(sPer, gen, num)
        Regex("""(?:PV|IV|CV)SUFF_SUBJ:([123])([MF]?)([SDP])""").find(bw)?.let { m ->
            val g = m.groupValues[2].lowercase(Locale.ROOT).ifEmpty { gen }
            return Triple(
                m.groupValues[1],
                if (g in setOf("m", "f")) g else "u",
                m.groupValues[3].lowercase(Locale.ROOT),
            )
        }
        if (asp != "i") return Triple(sPer, gen, num)
        val pg = pGloss.lowercase(Locale.ROOT)
        return when {
            "i_[sg.]" in pg || "+i_" in pg || pg == "i" -> Triple("1", "u", "s")
            "we_[pl.]" in pg || "+we_" in pg || pg == "we" -> Triple("1", "u", "p")
            "you_[fem.sg.]" in pg -> Triple("2", "f", "s")
            "you_[masc.sg.]" in pg -> Triple("2", "m", "s")
            "you_[du.]" in pg -> Triple("2", "u", "d")
            "you_[fem.pl.]" in pg -> Triple("2", "f", "p")
            "you_[masc.pl.]" in pg -> Triple("2", "m", "p")
            "you" in pg -> Triple("2", "u", "s")
            "she" in pg -> Triple("3", "f", "s")
            "they_[fem.pl.]" in pg -> Triple("3", "f", "p")
            "they_[masc.pl.]" in pg -> Triple("3", "m", "p")
            "they_[masc.du.]" in pg -> Triple("3", "m", "d")
            "they_[fem.du.]" in pg -> Triple("3", "f", "d")
            "he/it" in pg || "he_" in pg -> Triple("3", "m", "s")
            else -> Triple(sPer, gen, num)
        }
    }

    private fun buildGlossAndSenses(c: MorphCandidate): Pair<String, List<String>> {
        val cParts = c.gloss.split(';').map(::cleanGloss).filter { it.isNotEmpty() }
        val wPartsRaw =
            c.wikt.glosses
                .split('|')
                .map { it.trim().trimEnd('.') }
                .filter { it.isNotEmpty() }
                .distinctBy { it.lowercase(Locale.ROOT) }
        val wParts = wPartsRaw.sortedBy { if (isDerivGloss(it)) 1 else 0 }
        val senses =
            when {
                wParts.isNotEmpty() -> wParts.take(3)
                cParts.isNotEmpty() -> listOf(cParts.take(3).joinToString("; "))
                else -> emptyList()
            }
        val concreteW = wParts.filterNot(::isDerivGloss)
        val wTerms = concreteW.flatMap { ws ->
            ws.replace(Regex("""\([^)]*\)"""), "")
                .lowercase(Locale.ROOT)
                .split(',', ';', '/')
                .map { it.trim().removePrefix("to ").trim() }
                .filter { it.isNotEmpty() }
        }
        val wWords = wTerms.flatMap { it.split(' ') }.filter { it.isNotEmpty() }.toSet()
        val shared = cParts.filter { cp ->
            val cl = cp.lowercase(Locale.ROOT)
            cp.length <= 15 && !cp.contains('(') && (cl in wTerms || cl in wWords)
        }
        val wiktShort =
            concreteW
                .firstOrNull()
                ?.substringBefore(',')
                ?.substringBefore(';')
                ?.trim()
                ?.removePrefix("to ")
                ?.trim()
                ?.takeIf { it.length in 1..15 && !it.contains('(') }
        val shortGlossRaw =
            shared.minWithOrNull(compareBy({ it.count { ch -> ch == ' ' } }, { it.length }))
                ?: wiktShort
                ?: cParts.firstOrNull()?.take(18).orEmpty()
        val shortGloss =
            if (
                c.lemmaNorm == "عن" && c.pos == "prep" && "about" in c.gloss.lowercase(Locale.ROOT)
            ) {
                "about"
            } else shortGlossRaw
        return shortGloss to senses
    }

    private fun collectCandidateConcepts(
        c: MorphCandidate,
        cardList: List<GrammarCard>,
        concepts: Map<String, ConceptNode>,
    ): List<String> {
        val cIds = LinkedHashSet<String>()
        ArabicGrammarConstants.POS_TO_CONCEPT[c.pos]?.let { if (it in concepts) cIds += it }
        if (c.root.isNotEmpty() && "ar:root" in concepts) cIds += "ar:root"
        if (c.verbForm.isNotEmpty() && "ar:verb_form" in concepts) cIds += "ar:verb_form"
        if (c.prc3 != "0" || c.prc2 != "0" || c.prc1 != "0" || c.enc0 != "0") {
            cIds += "core:clitic"
        }
        for (gc in cardList) {
            ArabicGrammarConstants.CARD_TO_CONCEPT[gc.cardId]?.let {
                if (it in concepts) cIds += it
            }
            for (m in GrammarDbSupport.LINK_RE.findAll(gc.explanation)) {
                if (m.groupValues[1] in concepts) cIds += m.groupValues[1]
            }
        }
        return cIds.toList()
    }

    private fun buildCandidateFeatures(c: MorphCandidate, effMod: String): Map<String, String> =
        buildMap {
            if (c.asp !in setOf("", "na", "u")) put("asp", c.asp)
            if (c.vox !in setOf("", "na", "u")) put("vox", c.vox)
            if (effMod !in setOf("", "na", "u")) put("mod", effMod)
            if (c.per !in setOf("", "na", "u")) put("per", c.per)
            if (c.gen !in setOf("", "na", "u")) put("gen", c.gen)
            if (c.num !in setOf("", "na", "u")) put("num", c.num)
            if (c.stt !in setOf("", "na", "u")) put("stt", c.stt)
            if (c.cas !in setOf("", "na", "u")) put("cas", c.cas)
            if (c.prc3 != "0") put("prc3", c.prc3)
            if (c.prc2 != "0") put("prc2", c.prc2)
            if (c.prc1 != "0") put("prc1", c.prc1)
            if (c.prc0 != "0") put("prc0", c.prc0)
            if (c.enc0 != "0") put("enc0", c.enc0)
        }

    private fun detectSunMoon(cand: AnalyzedCandidate): String {
        val r = cand.raw
        if (r.prc0 != "Al_det") return ""
        val stemPlain =
            ArabicGrammarNormalizer.stripAll(r.stemDiac.replace("#", "").replace("\u0640", ""))
        if (stemPlain.isEmpty()) return ""
        val ch = stemPlain[0]
        return ArabicGrammarConstants.SUN_ROM[ch]?.let {
            "Sun letter $ch: ال assimilates (pronounced “a$it-$it…”)"
        } ?: "Moon letter $ch: ال pronounced clearly (“al-…”)"
    }

    private fun cleanMorphGloss(raw: String): String =
        raw.replace('+', ' ')
            .replace('_', ' ')
            .replace(Regex("""\[[^\]]*]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun isDerivGloss(s: String): Boolean =
        s.startsWith("verbal noun of", ignoreCase = true) ||
            s.startsWith("active participle of", ignoreCase = true) ||
            s.startsWith("passive participle of", ignoreCase = true)

    private fun cleanGloss(raw: String): String =
        raw.replace('_', ' ')
            .replace(Regex("""\[[^\]]*]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .removePrefix("to ")
            .trim()
}
