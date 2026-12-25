import Foundation

/// Pure Swift 6 ALMOR-style Arabic (MSA + EGY fallback) grammar & concept-graph engine.
/// Owns ONE read-only `GrammarSQLiteConnection` shared with `ArabicEgyFallback`.
final class ArabicGrammarEngine {
    struct PrefRow {
        let cat, diac, gloss, prc3, prc2, prc1, prc0: String
    }

    struct SuffRow {
        let cat, diac, gloss, enc0, cas, stt, mod, gen, num, bw: String
    }

    struct StemRow {
        let cat, diac, lex, lexNorm, pos, ud, gloss, root, pattern, patAbs: String
        let asp, vox, mod, per, gen, num, stt, cas, rat: String
        let lp: Double
    }

    struct WiktRow {
        let pos, root, verbForm, verbInfo, derivType, glosses: String
        let usageNotes, etymology, exampleText, plurals, register: String
        let isColloquial: Bool
    }

    struct PhraseRule {
        let phraseId: String
        let tokens: [String]
        let arabicDiac, literalGloss, meaning, register, explanation: String
    }

    struct DialectRule {
        let dialect, arabic, msaEquiv, note: String
    }

    struct PatternRow {
        let key, template, category, conceptId, title, explanation: String
    }

    struct MorphCandidate {
        let source, prefixSurf, stemSurf, suffixSurf: String
        let prefixDiac, stemDiac, suffixDiac, wordDiac: String
        let lemmaDiac, lemmaNorm, lemmaSkel: String
        let pos, udPos, gloss, prefixGloss, suffixGloss: String
        let root, pattern, patternAbstract, verbForm: String
        let prc3, prc2, prc1, prc0, enc0: String
        let asp, vox, mod, per, gen, num, stt, cas, rat, bw: String
        let posLexLogprob: Double
        var score: Double
        var governedMod: String
        let wikt: WiktRow?
        let orthoNotes: [String]
    }

    let db: GrammarSQLiteConnection
    let egy: ArabicEgyFallback

    var compatAb = Set<Int64>()
    var compatBc = Set<Int64>()
    var compatAc = Set<Int64>()
    private var catIds: [String: Int64] = [:]

    private(set) var cards: [String: UniversalCard] = [:]
    private(set) var concepts: [String: ConceptNode] = [:]
    private(set) var crossLang: [String: [CrossLangRow]] = [:]
    var patterns: [String: PatternRow] = [:]
    var governorEffects: [String: String] = [:]
    private var phrases: [PhraseRule] = []
    private var dialectMarkers: [String: DialectRule] = [:]

    private let prefCache = GrammarLRUCache<String, [PrefRow]>(capacity: 1024)
    private let suffCache = GrammarLRUCache<String, [SuffRow]>(capacity: 1024)
    private let stemCache = GrammarLRUCache<String, [StemRow]>(capacity: 1024)
    private let wiktSkelCache = GrammarLRUCache<String, [WiktRow]>(capacity: 1024)
    private let wiktNormCache = GrammarLRUCache<String, [WiktRow]>(capacity: 1024)
    private let freqCache = GrammarLRUCache<String, Int>(capacity: 1024)
    private let rootSibCache = GrammarLRUCache<String, [RootSibling]>(capacity: 512)

    static let cleanMRegex = try! NSRegularExpression(pattern: #"\[[^\]]*]"#)
    static let spaceCollapseRegex = try! NSRegularExpression(pattern: #"\s+"#)
    static let parenRegex = try! NSRegularExpression(pattern: #"\([^)]*\)"#)
    static let quotedRegex = try! NSRegularExpression(pattern: #"“([^”]+)”"#)
    static let shaddaOrderRegex = try! NSRegularExpression(pattern: #"([\u064B-\u0650])\u0651"#)
    static let pgnBwRegex = try! NSRegularExpression(pattern: #"(?:PV|IV|CV)SUFF_SUBJ:([123])([MF]?)([SDP])"#)
    static let nonPastRegex = try! NSRegularExpression(pattern: #"non-past\s+(\S+)"#)
    static let verbalNounRegex = try! NSRegularExpression(pattern: #"verbal noun\s+(\S+)"#)

    init(dbPath: String) throws {
        let conn = try GrammarSQLiteConnection(path: dbPath)
        self.db = conn
        self.egy = ArabicEgyFallback(db: conn)
        loadTables()
    }

    func close() {
        prefCache.removeAll()
        suffCache.removeAll()
        stemCache.removeAll()
        wiktSkelCache.removeAll()
        wiktNormCache.removeAll()
        freqCache.removeAll()
        rootSibCache.removeAll()
        db.close()
    }

    func catKey(_ a: String, _ b: String) -> Int64 {
        let idA =
            catIds[a]
            ?? {
                let next = Int64(catIds.count + 1)
                catIds[a] = next
                return next
            }()
        let idB =
            catIds[b]
            ?? {
                let next = Int64(catIds.count + 1)
                catIds[b] = next
                return next
            }()
        return (idA << 32) | (idB & 0xFFFF_FFFF)
    }

    private func loadTables() {
        db.forEachRow("SELECT p_cat, s_cat FROM compat_ab") { stmt in
            compatAb.insert(
                catKey(GrammarSQLiteConnection.columnText(stmt, 0), GrammarSQLiteConnection.columnText(stmt, 1)))
        }
        db.forEachRow("SELECT s_cat, x_cat FROM compat_bc") { stmt in
            compatBc.insert(
                catKey(GrammarSQLiteConnection.columnText(stmt, 0), GrammarSQLiteConnection.columnText(stmt, 1)))
        }
        db.forEachRow("SELECT p_cat, x_cat FROM compat_ac") { stmt in
            compatAc.insert(
                catKey(GrammarSQLiteConnection.columnText(stmt, 0), GrammarSQLiteConnection.columnText(stmt, 1)))
        }
        loadCardsAndLexicons()
        loadConceptsAndPatterns()
    }

    private func loadCardsAndLexicons() {
        db.forEachRow("SELECT card_id, category, code, arabic, title, explanation, example FROM grammar_cards") {
            stmt in
            let cid = GrammarSQLiteConnection.columnText(stmt, 0)
            let cat = GrammarSQLiteConnection.columnText(stmt, 1)
            let code = GrammarSQLiteConnection.columnText(stmt, 2)
            let ar = GrammarSQLiteConnection.columnText(stmt, 3)
            if cat == "governor_effect" {
                governorEffects[code] = ar
            } else {
                cards[cid] = UniversalCard(
                    cardId: cid, category: cat, code: code, localForm: ar,
                    title: GrammarSQLiteConnection.columnText(stmt, 4),
                    explanation: GrammarSQLiteConnection.columnText(stmt, 5),
                    example: GrammarSQLiteConnection.columnText(stmt, 6)
                )
            }
        }
        var loadedPhrases: [PhraseRule] = []
        let phraseSql =
            "SELECT phrase_id, pattern_norm, arabic_diac, literal_gloss, meaning, register, explanation"
            + " FROM chat_phrases"
        db.forEachRow(phraseSql) { stmt in
            loadedPhrases.append(
                PhraseRule(
                    phraseId: GrammarSQLiteConnection.columnText(stmt, 0),
                    tokens: GrammarSQLiteConnection.columnText(stmt, 1).split(separator: " ").map(String.init),
                    arabicDiac: GrammarSQLiteConnection.columnText(stmt, 2),
                    literalGloss: GrammarSQLiteConnection.columnText(stmt, 3),
                    meaning: GrammarSQLiteConnection.columnText(stmt, 4),
                    register: GrammarSQLiteConnection.columnText(stmt, 5),
                    explanation: GrammarSQLiteConnection.columnText(stmt, 6)
                )
            )
        }
        phrases = loadedPhrases.sorted { $0.tokens.count > $1.tokens.count }
        db.forEachRow("SELECT marker_norm, dialect, arabic, msa_equiv, note FROM dialect_markers") { stmt in
            dialectMarkers[GrammarSQLiteConnection.columnText(stmt, 0)] = DialectRule(
                dialect: GrammarSQLiteConnection.columnText(stmt, 1),
                arabic: GrammarSQLiteConnection.columnText(stmt, 2),
                msaEquiv: GrammarSQLiteConnection.columnText(stmt, 3),
                note: GrammarSQLiteConnection.columnText(stmt, 4)
            )
        }
    }

    private func loadConceptsAndPatterns() {
        var edgesByFrom: [String: [ConceptEdge]] = [:]
        db.forEachRow("SELECT from_id, rel, to_id FROM concept_edges") { stmt in
            edgesByFrom[GrammarSQLiteConnection.columnText(stmt, 0), default: []].append(
                ConceptEdge(
                    rel: GrammarSQLiteConnection.columnText(stmt, 1),
                    to: GrammarSQLiteConnection.columnText(stmt, 2)
                )
            )
        }
        db.forEachRow(
            "SELECT concept_id, lang, title, local_term, level, plain_def, example, extra_note FROM concepts"
        ) { stmt in
            let cid = GrammarSQLiteConnection.columnText(stmt, 0)
            concepts[cid] = ConceptNode(
                conceptId: cid,
                lang: GrammarSQLiteConnection.columnText(stmt, 1),
                title: GrammarSQLiteConnection.columnText(stmt, 2),
                localTerm: GrammarSQLiteConnection.columnText(stmt, 3),
                level: GrammarSQLiteConnection.columnInt(stmt, 4),
                plainDef: GrammarSQLiteConnection.columnText(stmt, 5),
                example: GrammarSQLiteConnection.columnText(stmt, 6),
                extraNote: GrammarSQLiteConnection.columnText(stmt, 7),
                edges: edgesByFrom[cid] ?? []
            )
        }
        if db.hasTable("concept_cross_lang") {
            db.forEachRow("SELECT concept_id, lang, form, gloss, note FROM concept_cross_lang") { stmt in
                let cid = GrammarSQLiteConnection.columnText(stmt, 0)
                crossLang[cid, default: []].append(
                    CrossLangRow(
                        lang: GrammarSQLiteConnection.columnText(stmt, 1),
                        form: GrammarSQLiteConnection.columnText(stmt, 2),
                        gloss: GrammarSQLiteConnection.columnText(stmt, 3),
                        note: GrammarSQLiteConnection.columnText(stmt, 4)
                    )
                )
            }
        }
        if db.hasTable("morph_patterns") {
            let patSql =
                "SELECT pattern_key, template, category, concept_id, title, explanation FROM morph_patterns"
            db.forEachRow(patSql) { stmt in
                let k = GrammarSQLiteConnection.columnText(stmt, 0)
                patterns[k] = PatternRow(
                    key: k,
                    template: GrammarSQLiteConnection.columnText(stmt, 1),
                    category: GrammarSQLiteConnection.columnText(stmt, 2),
                    conceptId: GrammarSQLiteConnection.columnText(stmt, 3),
                    title: GrammarSQLiteConnection.columnText(stmt, 4),
                    explanation: GrammarSQLiteConnection.columnText(stmt, 5)
                )
            }
        }
    }

    // MARK: - Cached Queries

    func getPrefs(_ surf: String) -> [PrefRow] {
        prefCache.getOrLoad(surf) {
            var out: [PrefRow] = []
            db.forEachRow(
                "SELECT cat, diac, gloss, prc3, prc2, prc1, prc0 FROM morph_prefixes WHERE surf = ?",
                bindings: [surf]
            ) { stmt in
                out.append(
                    PrefRow(
                        cat: GrammarSQLiteConnection.columnText(stmt, 0),
                        diac: GrammarSQLiteConnection.columnText(stmt, 1),
                        gloss: GrammarSQLiteConnection.columnText(stmt, 2),
                        prc3: GrammarSQLiteConnection.columnText(stmt, 3),
                        prc2: GrammarSQLiteConnection.columnText(stmt, 4),
                        prc1: GrammarSQLiteConnection.columnText(stmt, 5),
                        prc0: GrammarSQLiteConnection.columnText(stmt, 6)
                    ))
            }
            return out
        }
    }

    func getSuffs(_ surf: String) -> [SuffRow] {
        suffCache.getOrLoad(surf) {
            var out: [SuffRow] = []
            db.forEachRow(
                "SELECT cat, diac, gloss, enc0, cas, stt, mod, gen, num, bw FROM morph_suffixes WHERE surf = ?",
                bindings: [surf]
            ) { stmt in
                out.append(
                    SuffRow(
                        cat: GrammarSQLiteConnection.columnText(stmt, 0),
                        diac: GrammarSQLiteConnection.columnText(stmt, 1),
                        gloss: GrammarSQLiteConnection.columnText(stmt, 2),
                        enc0: GrammarSQLiteConnection.columnText(stmt, 3),
                        cas: GrammarSQLiteConnection.columnText(stmt, 4),
                        stt: GrammarSQLiteConnection.columnText(stmt, 5),
                        mod: GrammarSQLiteConnection.columnText(stmt, 6),
                        gen: GrammarSQLiteConnection.columnText(stmt, 7),
                        num: GrammarSQLiteConnection.columnText(stmt, 8),
                        bw: GrammarSQLiteConnection.columnText(stmt, 9)
                    ))
            }
            return out
        }
    }

    func getStems(_ surf: String) -> [StemRow] {
        stemCache.getOrLoad(surf) {
            var out: [StemRow] = []
            db.forEachRow(
                """
                SELECT cat, diac, lex, lex_norm, pos, ud, gloss, root, pattern,
                       pattern_abstract, asp, vox, mod, per, gen, num, stt, cas,
                       rat, pos_lex_logprob
                FROM morph_stems WHERE surf = ?
                """,
                bindings: [surf]
            ) { stmt in
                out.append(
                    StemRow(
                        cat: GrammarSQLiteConnection.columnText(stmt, 0),
                        diac: GrammarSQLiteConnection.columnText(stmt, 1),
                        lex: GrammarSQLiteConnection.columnText(stmt, 2),
                        lexNorm: GrammarSQLiteConnection.columnText(stmt, 3),
                        pos: GrammarSQLiteConnection.columnText(stmt, 4),
                        ud: GrammarSQLiteConnection.columnText(stmt, 5),
                        gloss: GrammarSQLiteConnection.columnText(stmt, 6),
                        root: GrammarSQLiteConnection.columnText(stmt, 7),
                        pattern: GrammarSQLiteConnection.columnText(stmt, 8),
                        patAbs: GrammarSQLiteConnection.columnText(stmt, 9),
                        asp: GrammarSQLiteConnection.columnText(stmt, 10),
                        vox: GrammarSQLiteConnection.columnText(stmt, 11),
                        mod: GrammarSQLiteConnection.columnText(stmt, 12),
                        per: GrammarSQLiteConnection.columnText(stmt, 13),
                        gen: GrammarSQLiteConnection.columnText(stmt, 14),
                        num: GrammarSQLiteConnection.columnText(stmt, 15),
                        stt: GrammarSQLiteConnection.columnText(stmt, 16),
                        cas: GrammarSQLiteConnection.columnText(stmt, 17),
                        rat: GrammarSQLiteConnection.columnText(stmt, 18),
                        lp: GrammarSQLiteConnection.columnDouble(stmt, 19)
                    ))
            }
            return out
        }
    }

    func getWikt(bySkel: Bool, key: String) -> [WiktRow] {
        let cache = bySkel ? wiktSkelCache : wiktNormCache
        let col = bySkel ? "word_skel" : "word_norm"
        return cache.getOrLoad(key) {
            var out: [WiktRow] = []
            db.forEachRow(
                """
                SELECT pos, root, verb_form, verb_info, deriv_type, glosses,
                       usage_notes, etymology, example_text, plurals, register, is_colloquial
                FROM wiktionary_entries WHERE \(col) = ?
                """,
                bindings: [key]
            ) { stmt in
                out.append(
                    WiktRow(
                        pos: GrammarSQLiteConnection.columnText(stmt, 0),
                        root: GrammarSQLiteConnection.columnText(stmt, 1),
                        verbForm: GrammarSQLiteConnection.columnText(stmt, 2),
                        verbInfo: GrammarSQLiteConnection.columnText(stmt, 3),
                        derivType: GrammarSQLiteConnection.columnText(stmt, 4),
                        glosses: GrammarSQLiteConnection.columnText(stmt, 5),
                        usageNotes: GrammarSQLiteConnection.columnText(stmt, 6),
                        etymology: GrammarSQLiteConnection.columnText(stmt, 7),
                        exampleText: GrammarSQLiteConnection.columnText(stmt, 8),
                        plurals: GrammarSQLiteConnection.columnText(stmt, 9),
                        register: GrammarSQLiteConnection.columnText(stmt, 10),
                        isColloquial: GrammarSQLiteConnection.columnInt(stmt, 11) != 0
                    ))
            }
            return out
        }
    }

    func getFreq(_ wordNorm: String) -> Int {
        freqCache.getOrLoad(wordNorm) {
            db.queryInt("SELECT freq FROM word_freq WHERE word_norm = ?", bindings: [wordNorm])
        }
    }

    func getRootSiblings(root: String, excludeLemmaNorm: String) -> [RootSibling] {
        guard !root.isEmpty, root.contains(".") else { return [] }
        return rootSibCache.getOrLoad("\(root)|\(excludeLemmaNorm)") {
            var out: [RootSibling] = []
            db.forEachRow(
                """
                SELECT lex, pos, gloss, MAX(pos_lex_logprob) AS lp
                FROM morph_stems
                WHERE root = ? AND pos_lex_logprob > -14 AND pos != 'noun_prop' AND lex_norm != ?
                GROUP BY lex_norm
                ORDER BY lp DESC
                LIMIT 5
                """,
                bindings: [root, excludeLemmaNorm]
            ) { stmt in
                let raw = GrammarSQLiteConnection.columnText(stmt, 2)
                let g = String(
                    raw.split(separator: ";").first.map(String.init)?.trimmingCharacters(in: .whitespaces) ?? ""
                ).prefix(24)
                out.append(
                    RootSibling(
                        lemma: GrammarSQLiteConnection.columnText(stmt, 0),
                        pos: GrammarSQLiteConnection.columnText(stmt, 1),
                        gloss: String(g)
                    ))
            }
            return out
        }
    }

    // MARK: - Public Entrypoints

    func inspectLemma(_ lemma: String) -> UniversalToken? {
        let message = explain(lemma)
        return message.tokens.first { $0.kind == "word" && $0.resolved }
    }

    func explain(_ text: String, maxAlternatives: Int = 3) -> UniversalMessage {
        let spans = ArabicGrammarNormalizer.tokenize(text)
        let arTokens = spans.filter { $0.kind == "arabic" }
        let phraseMatches = matchPhrases(arTokens)
        let dialectFlags = detectDialectFlags(arTokens)

        let allCands = arTokens.enumerated().map { idx, tok -> [MorphCandidate] in
            let nextAl = idx + 1 < arTokens.count && arTokens[idx + 1].norm.hasPrefix("ال")
            return analyzeWord(tok, nextStartsWithAl: nextAl, maxCandidates: 24)
        }
        let chosen = rerankWithContext(allCands, arTokens: arTokens)
        let constructions = detectConstructions(chosen, arTokens: arTokens, spans: spans)

        var tokens: [UniversalToken] = []
        var arIdx = 0
        for sp in spans where sp.kind != "space" {
            if sp.kind != "arabic" {
                tokens.append(
                    UniversalToken(kind: sp.kind, raw: sp.raw, startUtf16: sp.startUtf16, endUtf16: sp.endUtf16))
                continue
            }
            let cands = chosen[arIdx]
            arIdx += 1
            tokens.append(
                buildUniversalToken(
                    span: sp, cands: cands, maxAlternatives: maxAlternatives, dialectFlags: dialectFlags))
        }

        let strongDialect = dialectFlags.contains {
            $0.variety != "PAN" || ($0.localForm != "يعني" && $0.localForm != "حبيبي")
        }
        let status: String
        if strongDialect {
            status = "colloquial_markers_detected"
        } else if arTokens.contains(where: \.hasDiacritics) {
            status = "msa_vocalized"
        } else {
            status = "msa_unvocalized"
        }
        return UniversalMessage(
            lang: "ar",
            isRtl: true,
            input: text,
            registerStatus: status,
            registerFlags: dialectFlags,
            phrases: phraseMatches,
            constructions: constructions,
            conceptOccurrences: GrammarTextHelpers.buildConceptOccurrences(tokens),
            tokens: tokens
        )
    }

    private func buildUniversalToken(
        span sp: ArabicTokenSpan,
        cands: [MorphCandidate],
        maxAlternatives: Int,
        dialectFlags: [UniversalRegisterFlag]
    ) -> UniversalToken {
        if let primary = cands.first {
            let alts = cands.dropFirst().prefix(maxAlternatives).map {
                convertCandidate(raw: sp.raw, candidate: $0, tokNorm: sp.norm, altReadings: [])
            }
            let entry = convertCandidate(raw: sp.raw, candidate: primary, tokNorm: sp.norm, altReadings: alts)
            return UniversalToken(
                kind: "word", raw: sp.raw, startUtf16: sp.startUtf16, endUtf16: sp.endUtf16,
                resolved: true, chatNotes: sp.chatNotes, primary: entry
            )
        }
        if let egyEntry = egy.analyze(sp.norm) {
            return UniversalToken(
                kind: "word", raw: sp.raw, startUtf16: sp.startUtf16, endUtf16: sp.endUtf16,
                resolved: true, chatNotes: sp.chatNotes + ["Parsed via Camel Morph EGY."], primary: egyEntry
            )
        }
        if let df = dialectFlags.first(where: { $0.surface == sp.raw && $0.localForm != "ما ... ش" }) {
            let gloss =
                firstQuoted(in: df.note)?.split(separator: "/").first.map { $0.trimmingCharacters(in: .whitespaces) }
                ?? df.stdEquiv
            let short = String(gloss.prefix(20))
            let card = UniversalCard(
                cardId: "dialect:\(sp.raw)", category: "governor", code: df.variety,
                localForm: df.localForm, title: "\(df.variety) colloquial → MSA \(df.stdEquiv)",
                explanation: df.note, example: ""
            )
            let entry = UniversalEntry(
                surface: sp.raw, reading: df.localForm, shortGloss: short, senses: [df.note],
                lemma: df.stdEquiv, pos: "dialect", subpos: df.variety,
                morphemes: [MorphemePiece(form: sp.raw, gloss: short, role: "dialect")],
                features: ["dialect": df.variety], paradigm: [:], chars: [],
                extraNote: df.note, cards: [card], conceptIds: ["core:register"], dialectTag: df.variety
            )
            return UniversalToken(
                kind: "word", raw: sp.raw, startUtf16: sp.startUtf16, endUtf16: sp.endUtf16,
                resolved: true, chatNotes: sp.chatNotes + ["Colloquial (\(df.variety)) — MSA: \(df.stdEquiv)"],
                primary: entry
            )
        }
        return UniversalToken(
            kind: "word", raw: sp.raw, startUtf16: sp.startUtf16, endUtf16: sp.endUtf16,
            resolved: false, chatNotes: sp.chatNotes, primary: nil
        )
    }

    // MARK: - Phrase & Dialect Detection

    private func detectDialectFlags(_ arTokens: [ArabicTokenSpan]) -> [UniversalRegisterFlag] {
        var out: [UniversalRegisterFlag] = []
        for i in arTokens.indices {
            let tok = arTokens[i]
            if let dm = dialectMarkers[tok.norm] {
                out.append(
                    UniversalRegisterFlag(
                        surface: tok.raw, variety: dm.dialect, localForm: dm.arabic,
                        stdEquiv: dm.msaEquiv, note: dm.note
                    ))
            }
            if i > 0 && arTokens[i - 1].norm == "ما" && tok.norm.hasSuffix("ش") && tok.norm.count >= 4 {
                out.append(
                    UniversalRegisterFlag(
                        surface: "\(arTokens[i - 1].raw) \(tok.raw)",
                        variety: "EGY/LEV/MAG",
                        localForm: "ما ... ش",
                        stdEquiv: "لَمْ / لَا",
                        note: "Colloquial circumfix negation wrapping a verb (MSA uses لَمْ + jussive or لَا)."
                    ))
            }
        }
        return out
    }

    private func matchPhrases(_ arTokens: [ArabicTokenSpan]) -> [UniversalPhrase] {
        var out: [UniversalPhrase] = []
        var used = Set<Int>()
        let norms = arTokens.map(\.norm)
        var i = 0
        while i < norms.count {
            var matched = false
            for phr in phrases {
                let n = phr.tokens.count
                guard i + n <= norms.count,
                    Array(norms[i..<(i + n)]) == phr.tokens,
                    (i..<(i + n)).allSatisfy({ !used.contains($0) })
                else { continue }
                for k in i..<(i + n) { used.insert(k) }
                out.append(
                    UniversalPhrase(
                        phraseId: phr.phraseId, displayForm: phr.arabicDiac,
                        meaning: phr.meaning, explanation: phr.explanation
                    ))
                i += n
                matched = true
                break
            }
            if !matched { i += 1 }
        }
        return out
    }
}
