import Foundation

/// Context-sensitive clitic, auxiliary, modal, and closed-class disambiguator for English (`en`).
struct EnGrammarDisambiguator {
    let host: EnGrammarAnalyzer

    func resolveClosedOrClitic(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        if let hit = analyzeCliticContraction(ctx) { return hit }
        if let hit = analyzeSpokenOrModal(ctx) { return hit }
        if let hit = analyzePrimaryAux(ctx) { return hit }
        return analyzeMultiRoleClosed(ctx)
    }

    private func analyzeCliticContraction(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        switch ctx.low {
        case "n't":
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "not", pos: "part", shortGloss: "not (n’t)",
                    senses: ["contracted negative particle not"],
                    cards: host.helper.cards("en:contr:neg_nt"),
                    reading: "/nt/", subpos: "neg enclitic",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: "not", role: "neg")],
                    features: ["neg": "yes", "clitic": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Contracted not — moves with the auxiliary in questions (Don’t you…?).",
                        extraConcepts: ["en:contractions_possessive", "core:negation"]
                    )
                )
            )
        case "'m", "'re":
            let isM = ctx.low == "'m"
            let gl = isM ? "am" : "are"
            let feats =
                isM
                ? ["tense": "pres", "clitic": "yes", "per": "1", "num": "sg"]
                : ["tense": "pres", "clitic": "yes"]
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "be", pos: "aux", shortGloss: gl,
                    senses: ["contracted \(gl) (be)"],
                    cards: host.helper.cards("en:contr:aux_be"),
                    reading: isM ? "/m/" : "/ɹ/", subpos: "pres clitic",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: gl, role: "aux")],
                    features: feats, paradigm: host.enParadigm("be"),
                    meta: V2NotesConcepts(
                        extraNote: "Contraction of am/are.",
                        extraConcepts: ["en:contractions_possessive"]
                    )
                )
            )
        case "'ve":
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "have", pos: "aux", shortGloss: "have",
                    senses: ["contracted perfect auxiliary have"],
                    cards: host.helper.cards("en:contr:aux_have_will_would"),
                    reading: "/v/", subpos: "perf clitic",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: "have", role: "aux")],
                    features: ["tense": "pres", "clitic": "yes"], paradigm: host.enParadigm("have"),
                    meta: V2NotesConcepts(
                        extraNote: "Contraction of have (should’ve = should have, NEVER *should of!).",
                        extraConcepts: ["en:contractions_possessive", "en:present_perfect_vs_past"]
                    )
                )
            )
        case "'ll":
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "will", pos: "aux", shortGloss: "will",
                    senses: ["contracted future modal will"],
                    cards: host.helper.cards("en:contr:aux_have_will_would"),
                    reading: "/l/", subpos: "fut modal clitic",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: "will", role: "modal")],
                    features: ["tense": "fut", "clitic": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Contraction of future modal will.",
                        extraConcepts: ["en:contractions_possessive", "en:modals_semi_modals"]
                    )
                )
            )
        case "'d": return analyzeCliticD(ctx)
        case "'s", "'": return analyzeCliticS(ctx)
        default: return nil
        }
    }

    private func analyzeCliticD(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry {
        let midAdv = Set(["already", "never", "just", "ever", "always"]).contains(ctx.nextN)
        let isHad =
            ctx.nextN == "better"
            || EnGrammarRules.activePerfParticiples.contains(ctx.nextN)
            || (midAdv && host.isPastParticiple(ctx.next2Raw))
            || (host.isPastParticiple(ctx.nextRaw) && !host.canBeBaseVerb(ctx.nextRaw))
        let gl = isHad ? "had" : "would"
        let note =
            isHad
            ? "Disambiguated as ‘had’ (before past participle or ‘had better’)."
            : "Disambiguated as modal ‘would’ (+ bare verb)."
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: isHad ? "have" : "would", pos: "aux", shortGloss: gl,
                senses: ["contracted \(gl)"],
                cards: host.helper.cards("en:contr:aux_have_will_would"),
                reading: "/d/", subpos: isHad ? "past perf clitic" : "cond modal clitic",
                morphemes: [MorphemePiece(form: ctx.raw, gloss: gl, role: "aux")],
                features: isHad ? ["tense": "past", "clitic": "yes"] : ["mood": "cond", "clitic": "yes"],
                paradigm: isHad ? host.enParadigm("have") : [:],
                meta: V2NotesConcepts(
                    extraNote: note,
                    extraConcepts: ["en:contractions_possessive", "en:modals_semi_modals"]
                )
            )
        )
    }

    private func analyzeCliticS(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry {
        if ctx.low == "'" {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "'s", pos: "part", shortGloss: "possessive (s’)",
                    senses: ["plural possessive apostrophe on -s plural nouns"],
                    cards: host.helper.cards("en:clitic:poss_s"),
                    subpos: "pl. poss.",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: "of (possessive)", role: "clitic")],
                    features: ["case": "gen", "num": "pl"],
                    meta: V2NotesConcepts(
                        extraNote: "Regular -s plural nouns add only ’ for possession.",
                        extraConcepts: ["en:contractions_possessive", "core:genitive"]
                    )
                )
            )
        }
        if ctx.prevN == "let" {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "we", pos: "pron", shortGloss: "us (let’s)",
                    senses: ["contracted us in inclusive let’s (= let us)"],
                    cards: host.helper.cards("en:pron:core"),
                    reading: "/s/", subpos: "1pl hortative",
                    features: ["per": "1", "num": "pl"],
                    meta: V2NotesConcepts(
                        extraNote: "let’s = let us.",
                        extraConcepts: ["en:contractions_possessive"]
                    )
                )
            )
        }
        let midAdv = Set(["already", "never", "just", "ever"]).contains(ctx.nextN)
        let isHas =
            EnGrammarRules.activePerfParticiples.contains(ctx.nextN)
            || (midAdv && host.isPastParticiple(ctx.next2Raw))
        let isNounIs =
            Set(["gonna", "gotta", "been"]).contains(ctx.nextN)
            || (ctx.nextN.hasSuffix("ing") && ctx.nextN.utf16.count > 4 && !host.looksNominalHead(ctx.nextRaw))
        if EnGrammarRules.pronHostsForS.contains(ctx.prevN) || isNounIs {
            let useHas = isHas || Set(["been", "gotta", "got", "gotten"]).contains(ctx.nextN)
            let gl = useHas ? "has" : "is"
            let cid = useHas ? "en:contr:aux_have_will_would" : "en:contr:aux_be"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: useHas ? "have" : "be", pos: "aux", shortGloss: gl,
                    senses: ["contracted 3sg \(gl)"],
                    cards: host.helper.cards(cid),
                    reading: "/z/", subpos: "3sg clitic",
                    morphemes: [MorphemePiece(form: ctx.raw, gloss: gl, role: "aux")],
                    features: ["per": "3", "num": "sg", "tense": "pres", "clitic": "yes"],
                    paradigm: host.enParadigm(useHas ? "have" : "be"),
                    meta: V2NotesConcepts(
                        extraNote: "Disambiguated as ‘\(gl)’ (not possessive ’s!).",
                        extraConcepts: ["en:contractions_possessive"]
                    )
                )
            )
        }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "'s", pos: "part", shortGloss: "possessive (’s)",
                senses: ["possessive clitic ’s marking owner, author, or duration"],
                cards: host.helper.cards("en:clitic:poss_s"),
                reading: "/z/", subpos: "possessive",
                morphemes: [MorphemePiece(form: ctx.raw, gloss: "’s (of)", role: "clitic")],
                features: ["case": "gen"],
                meta: V2NotesConcepts(
                    extraNote: "Possessive clitic ’s (disambiguated from verb contraction ’s).",
                    extraConcepts: ["en:contractions_possessive", "core:genitive"]
                )
            )
        )
    }

    private func analyzeSpokenOrModal(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        if let sp = EnGrammarRules.spokenReductions[ctx.low] {
            let rmNote =
                host.helper.store.registerMarkers[ctx.low]?.note
                ?? "Informal spoken contraction (\(sp.gloss))."
            let par = Set(["go", "want", "get", "be"]).contains(sp.lemma) ? host.enParadigm(sp.lemma) : [:]
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: sp.lemma, pos: sp.pos,
                    shortGloss: String(sp.gloss.prefix(20)),
                    senses: [rmNote], cards: host.helper.cards("en:contr:spoken"),
                    subpos: "spoken contr.", morphemes: sp.morphemes,
                    features: ["register": "colloquial"], paradigm: par,
                    meta: V2NotesConcepts(
                        extraNote: rmNote,
                        extraConcepts: ["en:contractions_possessive", "core:register"]
                    )
                )
            )
        }
        if ctx.low == "cannot" {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "cannot", pos: "aux", shortGloss: "cannot (can + not)",
                    senses: ["single-word negative form of modal can"],
                    cards: host.helper.cards("en:modal:core", "en:contr:neg_nt"),
                    reading: "/ˈkæn.ɒt/", subpos: "neg modal",
                    morphemes: [
                        MorphemePiece(form: "can", gloss: "be able", role: "modal"),
                        MorphemePiece(form: "not", gloss: "not", role: "neg")
                    ],
                    features: ["neg": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Standard written form of can + not.",
                        extraConcepts: ["en:modals_semi_modals", "core:negation"]
                    )
                )
            )
        }
        guard let (mLem, mGl) = EnGrammarRules.modalGloss[ctx.low] else { return nil }
        let firstUpper = ctx.rawNfc.first?.isUppercase == true
        let nounModal =
            Set(["may", "will", "can"]).contains(ctx.low)
            && Set(["the", "a", "an", "his", "her", "their", "in"]).contains(ctx.prevN)
            && !(ctx.low == "may" && !firstUpper)
        let monthMay = ctx.low == "may" && firstUpper && !ctx.isSentStart
        guard !nounModal && !monthMay else { return nil }
        let unote = host.usageNoteFor(mLem)
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: mLem, pos: "aux", shortGloss: mGl,
                senses: ["modal auxiliary \(mLem) (\(mGl)) + bare infinitive"],
                cards: host.helper.cards("en:modal:core"),
                subpos: "modal",
                morphemes: [MorphemePiece(form: ctx.raw, gloss: mGl, role: "modal")],
                features: ["modal": "yes"],
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote, extraConcepts: ["en:modals_semi_modals"])
            )
        )
    }

    private func analyzePrimaryAux(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        if let sp = EnGrammarRules.beForms[ctx.low] { return buildBeEntry(ctx, spec: sp) }
        if let sp = EnGrammarRules.haveForms[ctx.low] { return buildHaveEntry(ctx, spec: sp) }
        if let sp = EnGrammarRules.doForms[ctx.low] { return buildDoEntry(ctx, spec: sp) }
        return nil
    }

    private func buildBeEntry(
        _ ctx: EnGrammarAnalyzer.EnWordCtx, spec: EnGrammarRules.AuxVerbSpec
    ) -> UniversalEntry {
        let isPass = host.isPastParticiple(ctx.nextRaw) && ctx.nextN != "been" && ctx.nextN != "gone"
        let unote = host.usageNoteFor("be")
        let bp = (ctx.prevN == "there" && !isPass && !ctx.nextN.hasSuffix("ing")) ? "verb" : "aux"
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "be", pos: bp, shortGloss: spec.gloss,
                senses: ["be — \(spec.subpos)"],
                cards: host.helper.cards(isPass ? "en:voice:PASSIVE" : "en:aux:be_prog_pass"),
                subpos: spec.subpos, features: spec.features, paradigm: host.enParadigm("be"),
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: [isPass ? "core:passive" : "core:progressive"]
                )
            )
        )
    }

    private func buildHaveEntry(
        _ ctx: EnGrammarAnalyzer.EnWordCtx, spec: EnGrammarRules.AuxVerbSpec
    ) -> UniversalEntry {
        let perfAdv = Set(["already", "never", "ever", "just", "also", "always", "often", "still", "only", "recently"])
            .contains(ctx.nextN)
        let isPerf =
            ((ctx.nextN == "n't" || ctx.nextN == "not")
                && (host.isPastParticiple(ctx.next2Raw) || ctx.next2N == "better"))
            || host.isPastParticiple(ctx.nextRaw)
            || (perfAdv && host.isPastParticiple(ctx.next2Raw))
            || (ctx.low == "had" && ctx.nextN == "better")
        let cid =
            (ctx.low == "had" && ctx.nextN == "better")
            ? "en:modal:semi" : (isPerf ? "en:aux:have_perf" : "en:tense:PRS")
        let unote = host.usageNoteFor("have")
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "have", pos: isPerf ? "aux" : "verb", shortGloss: spec.gloss,
                senses: ["\(isPerf ? "perfect auxiliary" : "possess / have to") (\(spec.subpos))"],
                cards: host.helper.cards(cid),
                subpos: spec.subpos, features: spec.features, paradigm: host.enParadigm("have"),
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: isPerf ? ["en:present_perfect_vs_past"] : []
                )
            )
        )
    }

    private func buildDoEntry(
        _ ctx: EnGrammarAnalyzer.EnWordCtx, spec: EnGrammarRules.AuxVerbSpec
    ) -> UniversalEntry {
        let nonVerbObj: Set<String> = [
            "homework", "business", "nothing", "something", "anything", "everything", "well", "good"
        ]
        let isAux =
            Set(["do", "does", "did"]).contains(ctx.low)
            && (ctx.nextN == "n't" || ctx.nextN == "not"
                || EnGrammarRules.subjPron.contains(ctx.nextN)
                || (host.canBeBaseVerb(ctx.nextRaw) && !nonVerbObj.contains(ctx.nextN))
                || (ctx.isSentStart && EnGrammarRules.detLike.contains(ctx.nextN)))
        let unote = host.usageNoteFor("do")
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "do", pos: isAux ? "aux" : "verb", shortGloss: spec.gloss,
                senses: ["\(isAux ? "do-support auxiliary" : "perform task/action") (\(spec.subpos))"],
                cards: host.helper.cards(isAux ? "en:aux:do_support" : "en:contrast:make_do"),
                subpos: spec.subpos, features: spec.features, paradigm: host.enParadigm("do"),
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: [isAux ? "en:aux_do_support" : "en:make_do_say_tell"]
                )
            )
        )
    }

    private func analyzeMultiRoleClosed(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        if let hit = analyzeToOrHer(ctx) { return hit }
        if let hit = analyzeDemRelOrThere(ctx) { return hit }
        if let hit = analyzeDegreeOrSuch(ctx) { return hit }
        if let hit = analyzeLikeUpOutOrBack(ctx) { return hit }
        if let hit = analyzeWellAboutNoAllOrTemporal(ctx) { return hit }
        return analyzeCardinalEraOrClosedExact(ctx)
    }

    private func analyzeToOrHer(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        if ctx.low == "to" {
            let prevPrep = Set([
                "forward", "according", "prior", "close", "next", "due", "thanks", "compared",
                "similar", "related", "married", "dedicated", "committed", "opposed", "addicted",
                "accustomed", "up", "down", "back", "out"
            ]).contains(ctx.prevN)
            let splitAdv = Set(["not", "never", "always", "quickly", "really", "also"]).contains(ctx.nextN)
            let isInf =
                !prevPrep
                && (host.canBeBaseVerb(ctx.nextRaw) || (splitAdv && host.canBeBaseVerb(ctx.next2Raw)))
                && !(ctx.nextRaw.first?.isUppercase == true)
            let tp = isInf ? "part" : "prep"
            let unote = host.usageNoteFor("to")
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "to", pos: tp,
                    shortGloss: isInf ? "to (+ verb)" : "to / toward",
                    senses: [isInf ? "infinitive marker" : "preposition (+ noun / -ing)"],
                    cards: host.helper.cards(isInf ? "en:form:TO_INF" : "en:prep:in_on_at"),
                    reading: "/tuː/", subpos: isInf ? "inf. marker" : "",
                    meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
                )
            )
        }
        if ctx.low == "her" {
            let nonHead: Set<String> = ["in", "on", "at", "to", "for", "with", "from", "by", "that", "who", "and", "or"]
            let isPoss = (host.looksNominalHead(ctx.nextRaw) && !nonHead.contains(ctx.nextN)) || ctx.nextN == "own"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: isPoss ? "her" : "she", pos: isPoss ? "det" : "pron",
                    shortGloss: isPoss ? "her (poss.)" : "her (obj.)",
                    senses: [isPoss ? "3sg feminine possessive" : "3sg feminine object pronoun"],
                    cards: host.helper.cards("en:pron:core"),
                    reading: "/hɝ/", subpos: "3sg f",
                    features: ["per": "3", "num": "sg", "gen": "f"]
                )
            )
        }
        return nil
    }

    private func analyzeDemRelOrThere(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        switch ctx.low {
        case "this", "these", "those":
            let dlem = (ctx.low == "this" || ctx.low == "these") ? "this" : "that"
            let copOrMod: Set<String> = [
                "is", "are", "was", "were", "has", "have", "had",
                "will", "can", "would", "could", "should", "may", "might"
            ]
            let isDet = host.looksNominalHead(ctx.nextRaw) && !copOrMod.contains(ctx.nextN)
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: dlem, pos: isDet ? "det" : "pron", shortGloss: ctx.low,
                    senses: ["demonstrative \(isDet ? "determiner" : "pronoun")"],
                    cards: host.helper.cards("en:det:quant_dem"),
                    subpos: "dem", features: ["num": ctx.low == "this" ? "sg" : "pl"]
                )
            )
        case "that": return analyzeThat(ctx)
        case "which", "what":
            let preps: Set<String> = ["in", "of", "on", "at", "for", "with", "by", "from", "to"]
            let isDet =
                host.looksNominalHead(ctx.nextRaw)
                && !EnGrammarRules.subjPron.contains(ctx.nextN)
                && !preps.contains(ctx.prevN)
                && (ctx.low == "what" || Set(["case", "point", "way", "time", "part"]).contains(ctx.nextN))
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.low, pos: isDet ? "det" : "pron", shortGloss: ctx.low,
                    senses: ["relative/interrogative \(ctx.low)"],
                    cards: host.helper.cards("en:pron:core"), subpos: "wh"
                )
            )
        case "there":
            let explNext: Set<String> = [
                "is", "are", "was", "were", "'s", "'re", "'ll", "has", "have", "had",
                "will", "would", "can", "could", "should", "may", "might", "must", "seems", "seemed"
            ]
            let isExpl = explNext.contains(ctx.nextN) || Set(["is", "are", "was", "were"]).contains(ctx.prevN)
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "there", pos: isExpl ? "pron" : "adv",
                    shortGloss: isExpl ? "there (existential)" : "there",
                    senses: [isExpl ? "existential there" : "locative adverb there"],
                    cards: host.helper.cards(isExpl ? "en:pron:core" : "en:pos:adv"),
                    reading: "/ðɛɹ/"
                )
            )
        default: return nil
        }
    }

    private func analyzeThat(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry {
        let tp: String
        let cid: String
        let gl: String
        if EnGrammarRules.sconjPrevVerbs.contains(ctx.prevN) || ctx.prevPos == "verb" {
            let isObjDet =
                ctx.prevPos == "verb"
                && !EnGrammarRules.sconjPrevVerbs.contains(ctx.prevN)
                && host.looksNominalHead(ctx.nextRaw)
                && !EnGrammarRules.subjPron.contains(ctx.nextN)
                && !host.canBeBaseVerb(ctx.next2Raw)
            (tp, cid, gl) =
                isObjDet
                ? ("det", "en:det:quant_dem", "that (dem.)")
                : ("conj_sub", "en:conj:core", "that (clause)")
        } else if !ctx.isSentStart && Set(["noun", "propn", "pron"]).contains(ctx.prevPos) {
            (tp, cid, gl) = ("pron", "en:pron:core", "that (who/which)")
        } else if host.looksNominalHead(ctx.nextRaw)
            && !EnGrammarRules.subjPron.contains(ctx.nextN)
            && !Set(["is", "was", "has", "will", "would", "can", "could"]).contains(ctx.nextN)
        {
            (tp, cid, gl) = ("det", "en:det:quant_dem", "that (dem.)")
        } else {
            (tp, cid, gl) = ("pron", "en:pron:core", "that")
        }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "that", pos: tp, shortGloss: gl,
                senses: ["English \(tp) ‘that’"],
                cards: host.helper.cards(cid), reading: "/ðæt/",
                meta: V2NotesConcepts(extraConcepts: tp == "pron" ? ["core:relative_clause"] : [])
            )
        )
    }

    private func analyzeDegreeOrSuch(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        switch ctx.low {
        case "more", "most", "less", "least":
            let nxtLex = host.helper.queryLexEn(ctx.nextN)
            let nxtAdjAdv =
                nxtLex.contains(where: { $0.pos == "adj" || $0.pos == "adv" })
                && !nxtLex.contains(where: {
                    $0.pos == "noun" && V2GrammarPackHelper.extractSenseCount($0.extraJson) > 10
                })
            let mp = (nxtAdjAdv || ctx.prevN == "at" || Set(["than", "of", ""]).contains(ctx.nextN)) ? "adv" : "adj"
            let degKind = (ctx.low == "more" || ctx.low == "less") ? "comparative" : "superlative"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.low, pos: mp, shortGloss: ctx.low,
                    senses: ["\(degKind) \(mp) ‘\(ctx.low)’"],
                    cards: host.helper.cards(mp == "adv" ? "en:pos:adv" : "en:pos:adj")
                )
            )
        case "such":
            let sp = (ctx.nextN == "a" || ctx.nextN == "an") ? "det" : "adj"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "such", pos: sp, shortGloss: "such",
                    senses: ["predeterminer/adjective such"],
                    cards: host.helper.cards(sp == "det" ? "en:det:quant_dem" : "en:pos:adj")
                )
            )
        default: return nil
        }
    }

    private func analyzeLikeUpOutOrBack(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        switch ctx.low {
        case "like":
            let vPrev: Set<String> = [
                "would", "'d", "do", "don't", "n't", "to", "will", "can", "could", "might", "should", "also", "really"
            ]
            let isV = EnGrammarRules.subjPron.contains(ctx.prevN) || vPrev.contains(ctx.prevN)
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "like", pos: isV ? "verb" : "prep",
                    shortGloss: isV ? "like (enjoy)" : "like (similar to)",
                    senses: [isV ? "enjoy / want" : "preposition ‘similar to / such as’"],
                    cards: host.helper.cards(isV ? "en:tense:PRS" : "en:prep:in_on_at")
                )
            )
        case "up", "out":
            let upP = (ctx.nextN == "to" || ctx.nextN == "of") ? "prep" : "adv"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.low, pos: upP, shortGloss: ctx.low,
                    senses: ["particle/adverb ‘\(ctx.low)’"], cards: host.helper.cards("en:pos:adv")
                )
            )
        case "back":
            let dets: Set<String> = ["the", "a", "my", "his", "her", "your", "our", "their", "its"]
            let bp = dets.contains(ctx.prevN) ? "noun" : "adv"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "back", pos: bp, shortGloss: "back",
                    senses: ["English \(bp) ‘back’"],
                    cards: host.helper.cards(bp == "noun" ? "en:pos:noun" : "en:pos:adv")
                )
            )
        default: return nil
        }
    }

    private func analyzeWellAboutNoAllOrTemporal(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        switch ctx.low {
        case "well":
            let wp: String
            if Set(["the", "a", "deep", "oil", "water"]).contains(ctx.prevN) {
                wp = "noun"
            } else if ctx.isSentStart && ctx.nextRaw == "," {
                wp = "intj"
            } else {
                wp = "adv"
            }
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "well", pos: wp, shortGloss: "well",
                    senses: [wp == "adv" ? "manner adverb of good (‘well’)" : "well"],
                    cards: host.helper.cards("en:pos:adv")
                )
            )
        case "about":
            let isNum = (ctx.nextRaw.first?.isNumber == true) || EnGrammarRules.cardinalNums.contains(ctx.nextN)
            let ap = isNum ? "adv" : "prep"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "about", pos: ap,
                    shortGloss: ap == "adv" ? "approximately" : "about",
                    senses: ["\(ap) ‘about’"],
                    cards: host.helper.cards(ap == "adv" ? "en:pos:adv" : "en:prep:in_on_at")
                )
            )
        case "no":
            let np =
                ((ctx.isSentStart && ctx.nextRaw.isEmpty) || Set([",", ".", "!"]).contains(ctx.nextRaw))
                ? "intj" : "det"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "no", pos: np, shortGloss: "no",
                    senses: ["negative determiner / interjection"],
                    cards: host.helper.cards("en:det:quant_dem"),
                    features: ["neg": "yes"],
                    meta: V2NotesConcepts(extraConcepts: ["core:negation"])
                )
            )
        case "all":
            let ap = Set(["of", "is", "are", "was", "were", "that", "who", ""]).contains(ctx.nextN) ? "pron" : "det"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "all", pos: ap, shortGloss: "all",
                    senses: ["universal quantifier ‘all’"], cards: host.helper.cards("en:det:quant_dem")
                )
            )
        case "as": return analyzeAsOrTemporal(ctx, isAs: true)
        case "before", "after", "until": return analyzeAsOrTemporal(ctx, isAs: false)
        default: return nil
        }
    }

    private func analyzeAsOrTemporal(_ ctx: EnGrammarAnalyzer.EnWordCtx, isAs: Bool) -> UniversalEntry {
        let fin2 = Set(["is", "are", "was", "were", "has", "have", "had", "did", "does", "can", "will", "would"])
            .contains(ctx.next2N)
        if isAs {
            let ap: String
            let cid: String
            if ctx.prevN == "as"
                || (!EnGrammarRules.detLike.contains(ctx.nextN)
                    && !EnGrammarRules.subjPron.contains(ctx.nextN) && ctx.next2N == "as")
            {
                (ap, cid) = ("adv", "en:pos:adv")
            } else if EnGrammarRules.subjPron.contains(ctx.nextN)
                || ctx.nextN.hasSuffix("ed") || ctx.nextN.hasSuffix("ing")
                || (!Set(["can", "will", "would"]).contains(ctx.next2N) && fin2)
            {
                (ap, cid) = ("conj_sub", "en:conj:core")
            } else {
                (ap, cid) = ("prep", "en:prep:in_on_at")
            }
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "as", pos: ap, shortGloss: "as",
                    senses: ["English \(ap) ‘as’"], cards: host.helper.cards(cid), reading: "/æz/"
                )
            )
        }
        let isSc =
            EnGrammarRules.subjPron.contains(ctx.nextN)
            || ctx.nextN.hasSuffix("ing")
            || (!ctx.nextRaw.isEmpty && ctx.next2N != "does" && fin2)
        let bp = isSc ? "conj_sub" : "prep"
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: ctx.low, pos: bp, shortGloss: ctx.low,
                senses: ["temporal \(bp) ‘\(ctx.low)’"],
                cards: host.helper.cards(isSc ? "en:conj:core" : "en:prep:in_on_at")
            )
        )
    }

    private func analyzeCardinalEraOrClosedExact(_ ctx: EnGrammarAnalyzer.EnWordCtx) -> UniversalEntry? {
        if EnGrammarRules.cardinalNums.contains(ctx.low) {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.low, pos: "num", shortGloss: ctx.low,
                    senses: ["cardinal number \(ctx.low)"],
                    cards: host.helper.cards("en:pos:propn_num"), subpos: "cardinal"
                )
            )
        }
        if Set(["BC", "AD", "BCE", "CE"]).contains(ctx.raw) {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.raw, pos: "noun", shortGloss: ctx.raw,
                    senses: ["calendar era \(ctx.raw)"],
                    cards: host.helper.cards("en:pos:propn_num"), subpos: "era"
                )
            )
        }
        guard let spec = EnGrammarRules.closedExact[ctx.low] else { return nil }
        var cp = spec.pos
        if Set(["since", "for", "than"]).contains(ctx.low)
            && (EnGrammarRules.subjPron.contains(ctx.nextN) || ctx.nextN.hasSuffix("ing"))
        {
            cp = "conj_sub"
        }
        let cl = host.enrichCardsEn(host.helper.cards(spec.cardId), low: ctx.low, lem: spec.lemma, pos: cp)
        let unote = host.usageNoteFor(EnGrammarRules.foldEn(spec.lemma))
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: spec.lemma, pos: cp, shortGloss: spec.gloss,
                senses: ["\(spec.gloss) (\(spec.lemma))"], cards: cl, subpos: spec.subpos,
                meta: V2NotesConcepts(usageNotes: unote, extraNote: unote)
            )
        )
    }
}
