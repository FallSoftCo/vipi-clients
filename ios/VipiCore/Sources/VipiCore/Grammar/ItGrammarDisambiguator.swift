import Foundation

/// Articulated preposition, elision, apocope, clitic, and auxiliary disambiguator for Italian (`it`).
struct ItGrammarDisambiguator {
    let host: ItGrammarAnalyzer

    func resolveClosedOrClitic(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        if let e = analyzeApocopeOrGlie(ctx) { return e }
        if let e = analyzeDaiContrOrElision(ctx) { return e }
        if let e = analyzeCliticClusterOrArticle(ctx) { return e }
        if let e = analyzeComeOrChe(ctx) { return e }
        if let e = analyzeSoloPrimaOrQuale(ctx) { return e }
        if let e = analyzeQuantifiersIt(ctx) { return e }
        if let e = analyzeDemonstrativesIt(ctx) { return e }
        if let e = analyzeNumSiaOrApocAdj(ctx) { return e }
        return analyzeEssereAvereOrClosed(ctx)
    }

    private func analyzeApocopeOrGlie(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        if ctx.low == "po'" {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "poco", pos: "adv", shortGloss: "a bit (poco)",
                    senses: ["apocopated poco (‘a little’ — po’ with apostrophe, never *pò!)"],
                    cards: host.helper.cards("it:elision:clitic_sub"), reading: "/ˈpɔ/",
                    subpos: "apocopated", features: ["apocope": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Apocope of poco (spelled po’, never *pò).",
                        extraConcepts: ["it:elision_apocope"]
                    )
                )
            )
        }
        if Set(["fa'", "da'", "di'", "va'", "sta'"]).contains(ctx.low),
            let pair = ItGrammarRules.monoImpStems[String(ctx.low.dropLast())]
        {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: pair.lemma, pos: "verb",
                    shortGloss: "\(pair.gloss)! (2sg imp.)",
                    senses: ["apocopated 2sg imperative of \(pair.lemma)"],
                    cards: host.helper.cards("it:mood:IMP"), subpos: "2sg imp.",
                    features: ["mood": "imp", "per": "2", "num": "sg"],
                    paradigm: host.itParadigm(pair.lemma),
                    meta: V2NotesConcepts(extraConcepts: ["it:elision_apocope"])
                )
            )
        }
        if GrammarTextHelpers.matchesEntire(ctx.raw, regex: ItGrammarRules.decadeAposRegex) {
            let tail = String(ctx.raw.dropFirst())
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.raw, pos: "num", shortGloss: "19\(tail)s",
                    senses: ["shortened decade \(ctx.raw)"],
                    cards: host.helper.cards("it:pos:propn_num"), subpos: "decade"
                )
            )
        }
        guard let sp = ItGrammarRules.combinedGlie[ctx.low] else { return nil }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: ctx.low == "gliel'" ? "glielo" : ctx.low, pos: "pron",
                shortGloss: sp.gloss, senses: ["combined clitic gli/le + \(sp.p2)"],
                cards: host.helper.cards("it:clitic:combined"), subpos: "combined clitic",
                morphemes: [
                    MorphemePiece(form: "glie", gloss: "to him/her/Lei", role: "clitic"),
                    MorphemePiece(form: sp.p2, gloss: sp.p2, role: "clitic")
                ],
                features: sp.features,
                meta: V2NotesConcepts(
                    extraNote: "Both gli and le merge into glie- before lo/la/li/le/ne!",
                    extraConcepts: ["it:clitic_clusters_ci_ne", "core:clitic"]
                )
            )
        )
    }

    private func analyzeDaiContrOrElision(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        if ctx.low == "dai" && (ctx.isSentStart || Set([",", "!", "?", "."]).contains(ctx.nextRaw) || ctx.nextIsVerb) {
            let rmNote = host.helper.store.registerMarkers["dai"]?.note ?? "Colloquial ‘come on! / really?!’."
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "dare",
                    pos: Set([",", "!", "?"]).contains(ctx.nextRaw) ? "intj" : "verb",
                    shortGloss: "come on! / give", senses: [rmNote],
                    cards: host.helper.cards("it:mood:IMP"), reading: "/ˈdai/",
                    subpos: "spoken marker", features: ["register": "colloquial"],
                    paradigm: host.itParadigm("dare"),
                    meta: V2NotesConcepts(
                        extraNote: rmNote,
                        extraConcepts: ["core:discourse_marker", "core:register"]
                    )
                )
            )
        }
        if let sp = ItGrammarRules.contrIt[ctx.low] {
            let firstPart = sp.gloss.components(separatedBy: " · ").first ?? sp.gloss
            let short = firstPart.components(separatedBy: " (").first ?? firstPart
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "\(sp.p1) + il", pos: "contraction", shortGloss: short,
                    senses: ["mandatory articulated preposition \(sp.p1) + \(sp.p2) (\(sp.gloss))"],
                    cards: host.helper.cards("it:contr:art_prep"), subpos: "preposizione articolata",
                    morphemes: [
                        MorphemePiece(form: sp.p1, gloss: sp.p1, role: "prep"),
                        MorphemePiece(form: sp.p2, gloss: "the", role: "det")
                    ],
                    features: sp.features,
                    meta: V2NotesConcepts(
                        extraNote: "Fused \(sp.p1) + \(sp.p2) (di + article also means partitive ‘some’!).",
                        conceptPos: "prep",
                        extraConcepts: ["it:articulated_preps", "core:clitic"]
                    )
                )
            )
        }
        return (ctx.low.hasSuffix("'") && ctx.low.count >= 2) ? analyzeElidedIt(ctx) : nil
    }

    private func analyzeElidedIt(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        let stE = String(ctx.norm.dropLast())
        if stE == "l" { return analyzeElidedL(ctx) }
        if stE == "un" {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "uno", pos: "det", shortGloss: "a / an (f.)",
                    senses: ["elided feminine indefinite article una before vowel"],
                    cards: host.helper.cards("it:elision:art"), reading: "/un/", subpos: "f. elided",
                    features: ["gen": "f", "num": "sg", "elided": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Always feminine (una → un’amica; masculine un takes NO apostrophe!).",
                        extraConcepts: ["it:elision_apocope", "core:indefinite"]
                    )
                )
            )
        }
        return analyzeElidedCliticOrWord(ctx, stE: stE)
    }

    private func analyzeElidedL(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry {
        let preps: Set<String> = ["di", "a", "da", "in", "con", "su", "per", "tra", "fra"]
        if ctx.nextIsVerb && !preps.contains(ctx.prevN) {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "il", pos: "pron", shortGloss: "him / her / it",
                    senses: ["elided 3sg direct-object clitic lo/la before vowel-initial verb"],
                    cards: host.helper.cards("it:clitic:direct_indirect"), reading: "/l/",
                    subpos: "elided clitic", features: ["per": "3", "num": "sg", "elided": "yes"],
                    meta: V2NotesConcepts(
                        extraNote: "Elided object clitic lo/la (triggers participle agreement: L’ho vista!).",
                        extraConcepts: ["it:clitic_clusters_ci_ne", "it:passato_prossimo_aux"]
                    )
                )
            )
        }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "il", pos: "det", shortGloss: "the",
                senses: ["elided singular definite article lo/la before vowel"],
                cards: host.helper.cards("it:elision:art"), reading: "/l/", subpos: "elided art.",
                features: ["num": "sg", "elided": "yes"],
                meta: V2NotesConcepts(
                    extraNote: "Both lo and la elide to l’ before vowels.",
                    extraConcepts: ["it:elision_apocope", "core:definite"]
                )
            )
        )
    }

    private func analyzeElidedCliticOrWord(_ ctx: ItGrammarAnalyzer.ItWordCtx, stE: String) -> UniversalEntry? {
        if Set(["c", "n", "d"]).contains(stE) {
            let (ep, elem, egl, ecid): (String, String, String, String) =
                stE == "c"
                ? ("pron", "ci", "there / us (ci)", "it:clitic:ci")
                : (stE == "n"
                    ? ("pron", "ne", "of it / any (ne)", "it:clitic:ne")
                    : ("prep", "di", "of / from", "it:elision:clitic_sub"))
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: elem, pos: ep, shortGloss: egl,
                    senses: ["elided \(elem) before vowel"], cards: host.helper.cards(ecid),
                    subpos: "elided", features: ["elided": "yes"],
                    meta: V2NotesConcepts(
                        extraConcepts: [ep == "pron" ? "it:clitic_clusters_ci_ne" : "it:elision_apocope"]
                    )
                )
            )
        }
        let clMap: [String: String] = ["m": "me / to me", "t": "you / to you", "s": "oneself", "v": "you all"]
        if let cGl = clMap[stE] {
            let cLem = "\(stE)i"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: cLem, pos: "pron", shortGloss: cGl,
                    senses: ["elided clitic \(cLem) before vowel"],
                    cards: host.helper.cards("it:clitic:direct_indirect"),
                    subpos: "elided clitic", features: ["elided": "yes"],
                    meta: V2NotesConcepts(extraConcepts: ["it:clitic_clusters_ci_ne"])
                )
            )
        }
        guard let sp = ItGrammarRules.elidedWordsIt[stE] else { return nil }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["elided form of \(sp.lemma) before vowel"],
                cards: host.helper.cards(sp.subpos), subpos: "elided", features: ["elided": "yes"],
                meta: V2NotesConcepts(extraConcepts: ["it:elision_apocope"])
            )
        )
    }

    private func analyzeCliticClusterOrArticle(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        if let baseCl = ItGrammarRules.cliticFirstEMap[ctx.low],
            ItGrammarRules.cliticSecondIt.contains(ctx.nextLow)
        {
            let glMap: [String: String] = [
                "mi": "to me / myself", "ti": "to you / yourself", "si": "oneself",
                "ci": "to us / there", "vi": "to you all"
            ]
            let gl = glMap[baseCl] ?? baseCl
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: baseCl, pos: "pron", shortGloss: gl,
                    senses: ["combined-cluster form of \(baseCl) before \(ctx.nextRaw)"],
                    cards: host.helper.cards("it:clitic:combined"), subpos: "combined clitic",
                    features: ["clitic": "combined"],
                    meta: V2NotesConcepts(
                        extraNote: "Clitic \(baseCl) shifts -i → -e before lo/la/li/le/ne!",
                        extraConcepts: ["it:clitic_clusters_ci_ne", "core:clitic"]
                    )
                )
            )
        }
        guard Set(["lo", "la", "li", "le", "gli"]).contains(ctx.low) else { return nil }
        let nonCliticPrev: Set<String> = [
            "di", "a", "da", "in", "con", "su", "per", "tra", "fra",
            "tutto", "tutta", "tutti", "tutte", "entrambi", "entrambe"
        ]
        let isClitic =
            ctx.low == "li"
            || ((ctx.nextIsVerb || ItGrammarRules.cliticFirstEMap[ctx.prevLow] != nil)
                && !nonCliticPrev.contains(ctx.prevN))
        if isClitic {
            let glMap: [String: String] = [
                "lo": "him / it (m.)", "la": "her / it (f.)", "li": "them (m.)",
                "le": "them (f.) / to her", "gli": "to him (or spoken to them)"
            ]
            let gl = glMap[ctx.low] ?? ctx.low
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.low, pos: "pron", shortGloss: gl,
                    senses: ["3rd-person pre-verbal clitic (\(gl))"],
                    cards: host.helper.cards("it:clitic:direct_indirect"), subpos: "obj clitic",
                    features: ["per": "3", "num": (ctx.low == "li" || ctx.low == "le") ? "pl" : "sg"],
                    meta: V2NotesConcepts(extraConcepts: ["it:clitic_clusters_ci_ne"])
                )
            )
        }
        let genD = (ctx.low == "la" || ctx.low == "le") ? "f" : "m"
        let numD = (ctx.low == "gli" || ctx.low == "le") ? "pl" : "sg"
        let note =
            (ctx.low == "lo" || ctx.low == "gli")
            ? "Used before s+consonant, z, gn, ps, x, y (or vowels for gli)!" : ""
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "il", pos: "det", shortGloss: "the",
                senses: ["definite article (\(genD).\(numD).)"], cards: host.helper.cards("it:det:core"),
                subpos: "\(genD).\(numD)", features: ["gen": genD, "num": numD],
                meta: V2NotesConcepts(
                    extraNote: note, extraConcepts: ["it:elision_apocope", "core:definite"]
                )
            )
        )
    }

    private func analyzeComeOrChe(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        if ctx.low == "come" {
            let cp = (ctx.nextIsVerb && !Set(["cosi", "tanto", "proprio"]).contains(ctx.prevN)) ? "conj_sub" : "prep"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "come", pos: cp, shortGloss: "as / like / how",
                    senses: ["Italian \(cp) ‘come’"],
                    cards: host.helper.cards(cp == "conj_sub" ? "it:conj:core" : "it:prep:core")
                )
            )
        }
        if ctx.low == "che" {
            let isRel =
                Set(["noun", "propn", "pron"]).contains(ctx.prevPos)
                && !Set(["peccato", "paura", "caso", "modo", "volta"]).contains(ctx.prevN)
            let cp = isRel ? "pron" : "conj_sub"
            let unote = host.usageNoteFor("che")
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "che", pos: cp,
                    shortGloss: isRel ? "who / which / that" : "that / what",
                    senses: [isRel ? "relative pronoun" : "subordinating conjunction ‘that’"],
                    cards: host.helper.cards("it:conj:core"), reading: "/ke/",
                    subpos: isRel ? "rel" : "sub",
                    meta: V2NotesConcepts(
                        usageNotes: unote, extraNote: unote,
                        extraConcepts: isRel ? ["core:relative_clause"] : []
                    )
                )
            )
        }
        return nil
    }

    private func analyzeSoloPrimaOrQuale(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        switch ctx.low {
        case "solo":
            let dets: Set<String> = ["il", "un", "una", "uno", "questo", "questa", "quel", "quella"]
            let sp = (dets.contains(ctx.prevLow) || ItGrammarRules.contrIt[ctx.prevLow] != nil) ? "adj" : "adv"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "solo", pos: sp,
                    shortGloss: sp == "adj" ? "alone / single" : "only / just",
                    senses: ["Italian \(sp) ‘solo’"],
                    cards: host.helper.cards(sp == "adj" ? "it:pos:adj" : "it:pos:adv")
                )
            )
        case "prima":
            let femPrev: Set<String> = ["la", "una", "questa", "quella", "della", "nella", "alla", "dalla", "sulla"]
            let isOrd = femPrev.contains(ctx.prevLow)
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: isOrd ? "primo" : "prima", pos: isOrd ? "adj" : "adv",
                    shortGloss: isOrd ? "first (f.)" : "before / earlier",
                    senses: [isOrd ? "feminine ordinal ‘first’" : "temporal adverb ‘before / earlier’"],
                    cards: host.helper.cards(isOrd ? "it:pos:adj" : "it:pos:adv")
                )
            )
        case "quale", "quali":
            let qp =
                (Set(["il", "la", "i", "le"]).contains(ctx.prevLow)
                    || ItGrammarRules.contrIt[ctx.prevLow] != nil) ? "pron" : "det"
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "quale", pos: qp, shortGloss: "which / who",
                    senses: ["\(qp == "pron" ? "relative pronoun" : "interrogative determiner") quale"],
                    cards: host.helper.cards(qp == "pron" ? "it:pron:tu_lei" : "it:det:core")
                )
            )
        default:
            return nil
        }
    }

    private func analyzeQuantifiersIt(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        let quants: Set<String> = [
            "altro", "altra", "altri", "altre", "molto", "molta", "molti", "molte",
            "tutto", "tutta", "tutti", "tutte", "diverso", "diversa", "diversi", "diverse",
            "vario", "varia", "vari", "varie"
        ]
        guard quants.contains(ctx.low) else { return nil }
        let qlem =
            ctx.low.hasPrefix("altr")
            ? "altro"
            : (ctx.low.hasPrefix("molt")
                ? "molto"
                : (ctx.low.hasPrefix("tutt") ? "tutto" : (ctx.low.hasPrefix("divers") ? "diverso" : "vario")))
        let arts: Set<String> = ["il", "lo", "la", "i", "gli", "le", "un", "una", "un'"]
        let qp: String
        if (ctx.low == "molto" || ctx.low == "tutto") && (ctx.nextIsVerb || ctx.prevPos == "verb") {
            qp = "adv"
        } else if arts.contains(ctx.prevLow) || ItGrammarRules.contrIt[ctx.prevLow] != nil {
            qp = Set(["altro", "diverso", "vario"]).contains(qlem) ? "adj" : "pron"
        } else if !ctx.nextRaw.isEmpty && !ctx.nextIsVerb
            && !Set([".", ",", "?", "!", ";", ":"]).contains(ctx.nextRaw)
        {
            qp = "det"
        } else {
            qp = "pron"
        }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: qlem, pos: qp, shortGloss: qlem,
                senses: ["Italian quantifier/modifier (\(qlem))"],
                cards: host.helper.cards((qp == "det" || qp == "pron") ? "it:det:core" : "it:pos:adj")
            )
        )
    }

    private func analyzeDemonstrativesIt(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        let dems: Set<String> = [
            "questo", "questa", "questi", "queste", "quello", "quella", "quelli", "quelle"
        ]
        guard dems.contains(ctx.low) else { return nil }
        let dlem = ctx.low.hasPrefix("quest") ? "questo" : "quello"
        let isPron =
            ctx.nextIsVerb
            || Set(["che", "di", "a", "da", "in", "per", "con", ""]).contains(ctx.nextN)
            || Set([".", ",", "?", "!"]).contains(ctx.nextRaw)
        let dp = isPron ? "pron" : "det"
        let lastC = ctx.low.last ?? "o"
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: dlem, pos: dp,
                shortGloss: dlem == "questo" ? "this / these" : "that / those",
                senses: ["demonstrative \(dp) (\(dlem))"], cards: host.helper.cards("it:det:core"),
                subpos: "dem",
                features: [
                    "gen": (lastC == "a" || lastC == "e") ? "f" : "m",
                    "num": (lastC == "i" || lastC == "e") ? "pl" : "sg"
                ]
            )
        )
    }

    private func analyzeNumSiaOrApocAdj(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        if ItGrammarRules.cardinalNums.contains(ctx.low) {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.low, pos: "num", shortGloss: ctx.low,
                    senses: ["Italian cardinal number (\(ctx.low))"],
                    cards: host.helper.cards("it:pos:propn_num"), subpos: "cardinal"
                )
            )
        }
        let seiUnits: Set<String> = ["anni", "mesi", "giorni", "ore", "minuti", "volte", "persone"]
        let isSix =
            ctx.low == "sei"
            && !Set(["tu", "non", "dove", "chi", "come"]).contains(ctx.prevN)
            && !host.isParticipleSurface(ctx.nextRaw) && !ctx.nextRaw.isEmpty && !ctx.nextIsVerb
            && (Set(["prep", "det", "contraction", "verb"]).contains(ctx.prevPos) || seiUnits.contains(ctx.nextN))
        if isSix {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "sei", pos: "num", shortGloss: "six (6)",
                    senses: ["cardinal number six (homograph of tu sei = you are)"],
                    cards: host.helper.cards("it:pos:propn_num"), subpos: "cardinal"
                )
            )
        }
        if ctx.low == "sia" && !ctx.inSubjCtx && !Set(["che", "non"]).contains(ctx.prevN) {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: "sia", pos: "conj",
                    shortGloss: "both / whether (sia … sia/che)",
                    senses: ["correlative conjunction sia … che / sia … sia (‘both … and’)"],
                    cards: host.helper.cards("it:conj:core")
                )
            )
        }
        guard let sp = ItGrammarRules.apocopeAdjDet[ctx.low] else { return nil }
        if ctx.rawNfc == "Gran" && ctx.nextRaw.first?.isUppercase == true {
            return host.helper.buildEntry(
                V2EntrySpec(
                    surface: ctx.raw, lemma: ctx.raw, pos: "propn", shortGloss: ctx.raw,
                    senses: ["proper name component (Gran Bretagna)"],
                    cards: host.helper.cards("it:pos:propn_num")
                )
            )
        }
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: sp.lemma, pos: sp.pos, shortGloss: sp.gloss,
                senses: ["apocopated pre-noun form of \(sp.lemma)"],
                cards: host.enrichCardsIt([], low: ctx.low, lem: sp.lemma, pos: sp.pos),
                subpos: sp.subpos, features: ["apocope": "yes"],
                meta: V2NotesConcepts(extraConcepts: ["it:elision_apocope"])
            )
        )
    }

    private func analyzeEssereAvereOrClosed(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        if let sp = ItGrammarRules.essereForms[ctx.low], let e = tryEssereEntry(ctx, sp: sp) {
            return e
        }
        if let sp = ItGrammarRules.avereForms[ctx.low] {
            return buildAvereEntry(ctx, sp: sp)
        }
        return analyzeClosedExactIt(ctx)
    }

    private func tryEssereEntry(_ ctx: ItGrammarAnalyzer.ItWordCtx, sp: ItGrammarRules.AuxItSpec) -> UniversalEntry? {
        let statoNounPrev: Set<String> = [
            "lo", "il", "gli", "uno", "questo", "ogni", "dello", "nello", "allo", "dal", "sul", "capo"
        ]
        let capStato =
            ctx.rawNfc.first?.isUppercase == true
            && (ctx.low == "stato" || ctx.low == "stati") && !ctx.isSentStart
        if capStato || (Set(["stato", "stati", "state"]).contains(ctx.low) && statoNounPrev.contains(ctx.prevN)) {
            return nil
        }
        let tCid = auxTenseCardIt(sp.features, includePastPtcp: true)
        let unote = host.usageNoteFor("essere")
        let ep = (ctx.prevLow == "c'" || ctx.prevLow == "ci") ? "verb" : "aux"
        let gl =
            sp.subpos.contains("ptcp")
            ? "been"
            : ((sp.subpos.contains("impf") || sp.subpos.contains("p.rem"))
                ? "was / were"
                : (sp.subpos.contains("fut") ? "will be" : "is / am / are"))
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "essere", pos: ep, shortGloss: gl,
                senses: ["essere (‘to be’) — \(sp.subpos)"],
                cards: host.helper.cards("it:aux:essere_avere", tCid),
                subpos: sp.subpos, features: sp.features,
                paradigm: host.itParadigm("essere"),
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, conceptPos: "verb",
                    extraConcepts: ["it:passato_prossimo_aux"]
                )
            )
        )
    }

    private func buildAvereEntry(_ ctx: ItGrammarAnalyzer.ItWordCtx, sp: ItGrammarRules.AuxItSpec) -> UniversalEntry {
        let isAuxAv = host.isParticipleSurface(ctx.nextRaw) || Set(["gia", "mai", "appena"]).contains(ctx.nextN)
        let tCid = auxTenseCardIt(sp.features, includePastPtcp: false)
        let unote = host.usageNoteFor("avere")
        let gl = (sp.subpos.contains("impf") || ctx.low == "avuto") ? "had" : "has / have"
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: "avere", pos: isAuxAv ? "aux" : "verb", shortGloss: gl,
                senses: ["avere (‘to have’) — \(sp.subpos)"],
                cards: host.helper.cards("it:aux:essere_avere", tCid),
                subpos: sp.subpos, features: sp.features,
                paradigm: host.itParadigm("avere"),
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote, conceptPos: "verb",
                    extraConcepts: isAuxAv ? ["it:passato_prossimo_aux"] : []
                )
            )
        )
    }

    private func analyzeClosedExactIt(_ ctx: ItGrammarAnalyzer.ItWordCtx) -> UniversalEntry? {
        guard let sp = ItGrammarRules.closedExact[ctx.low] else { return nil }
        var cp = sp.pos
        var cgl = sp.gloss
        var csub = sp.subpos
        if ctx.low == "ora"
            && Set(["l'", "un'", "mezz'", "ogni", "che", "questa", "quell'"]).contains(ctx.prevN)
        {
            cp = "noun"
            cgl = "hour / time"
            csub = "f"
        } else if ctx.low == "uno"
            && (ctx.prevPos == "prep" || Set(["dei", "degli", "delle"]).contains(ctx.nextN)
                || Set([".", ",", "?", "!"]).contains(ctx.nextRaw))
        {
            cp = "num"
        }
        let unote = host.usageNoteFor(ItGrammarRules.foldIt(sp.lemma))
        let feats: [String: String] = (csub == "f" || csub == "m") ? ["gen": csub] : [:]
        return host.helper.buildEntry(
            V2EntrySpec(
                surface: ctx.raw, lemma: sp.lemma, pos: cp, shortGloss: cgl,
                senses: ["\(cgl) (\(sp.lemma))"],
                cards: host.enrichCardsIt([], low: ctx.low, lem: sp.lemma, pos: cp),
                subpos: csub, features: feats,
                meta: V2NotesConcepts(
                    usageNotes: unote, extraNote: unote,
                    extraConcepts: Set(["tu", "lei", "voi"]).contains(ctx.low) ? ["it:tu_vs_lei"] : []
                )
            )
        )
    }

    private func auxTenseCardIt(_ fd: [String: String], includePastPtcp: Bool) -> String {
        if fd["mood"] == "subj" { return "it:mood:SBJV" }
        if fd["mood"] == "cond" { return "it:mood:COND" }
        if fd["tense"] == "impf" { return "it:tense:IPFV" }
        if fd["tense"] == "fut" { return "it:tense:FUT" }
        if includePastPtcp && fd["tense"] == "past" { return "it:tense:PST_PFV" }
        if includePastPtcp && fd["form"] == "ptcp" { return "it:form:PTCP" }
        return "it:tense:PRS"
    }
}
