import Foundation

/// Pure Swift 6 ALMOR-style Arabic (MSA + EGY fallback) grammar & concept-graph engine.
/// Owns ONE read-only `GrammarSQLiteConnection` shared with `ArabicEgyFallback`.
final class ArabicGrammarEngine {
    private struct PrefRow {
        let cat, diac, gloss, prc3, prc2, prc1, prc0: String
    }

    private struct SuffRow {
        let cat, diac, gloss, enc0, cas, stt, mod, gen, num, bw: String
    }

    private struct StemRow {
        let cat, diac, lex, lexNorm, pos, ud, gloss, root, pattern, patAbs: String
        let asp, vox, mod, per, gen, num, stt, cas, rat: String
        let lp: Double
    }

    private struct WiktRow {
        let pos, root, verbForm, verbInfo, derivType, glosses: String
        let usageNotes, etymology, exampleText, plurals, register: String
        let isColloquial: Bool
    }

    private struct PhraseRule {
        let phraseId: String
        let tokens: [String]
        let arabicDiac, literalGloss, meaning, register, explanation: String
    }

    private struct DialectRule {
        let dialect, arabic, msaEquiv, note: String
    }

    private struct PatternRow {
        let key, template, category, conceptId, title, explanation: String
    }

    private struct MorphCandidate {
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

    private let db: GrammarSQLiteConnection
    private let egy: ArabicEgyFallback

    private var compatAb = Set<Int64>()
    private var compatBc = Set<Int64>()
    private var compatAc = Set<Int64>()
    private var catIds: [String: Int64] = [:]

    private(set) var cards: [String: UniversalCard] = [:]
    private(set) var concepts: [String: ConceptNode] = [:]
    private(set) var crossLang: [String: [CrossLangRow]] = [:]
    private var patterns: [String: PatternRow] = [:]
    private var governorEffects: [String: String] = [:]
    private var phrases: [PhraseRule] = []
    private var dialectMarkers: [String: DialectRule] = [:]

    private let prefCache = GrammarLRUCache<String, [PrefRow]>(capacity: 1024)
    private let suffCache = GrammarLRUCache<String, [SuffRow]>(capacity: 1024)
    private let stemCache = GrammarLRUCache<String, [StemRow]>(capacity: 1024)
    private let wiktSkelCache = GrammarLRUCache<String, [WiktRow]>(capacity: 1024)
    private let wiktNormCache = GrammarLRUCache<String, [WiktRow]>(capacity: 1024)
    private let freqCache = GrammarLRUCache<String, Int>(capacity: 1024)
    private let rootSibCache = GrammarLRUCache<String, [RootSibling]>(capacity: 512)

    private static let cleanMRegex = try! NSRegularExpression(pattern: #"\[[^\]]*]"#)
    private static let spaceCollapseRegex = try! NSRegularExpression(pattern: #"\s+"#)
    private static let parenRegex = try! NSRegularExpression(pattern: #"\([^)]*\)"#)
    private static let quotedRegex = try! NSRegularExpression(pattern: #"“([^”]+)”"#)
    private static let shaddaOrderRegex = try! NSRegularExpression(pattern: #"([\u064B-\u0650])\u0651"#)
    private static let pgnBwRegex = try! NSRegularExpression(pattern: #"(?:PV|IV|CV)SUFF_SUBJ:([123])([MF]?)([SDP])"#)
    private static let nonPastRegex = try! NSRegularExpression(pattern: #"non-past\s+(\S+)"#)
    private static let verbalNounRegex = try! NSRegularExpression(pattern: #"verbal noun\s+(\S+)"#)

    init(dbPath: String) throws {
        let conn = try GrammarSQLiteConnection(path: dbPath)
        self.db = conn
        self.egy = ArabicEgyFallback(db: conn)
        loadTables()
    }

    func close() {
        db.close()
    }

    private func catKey(_ a: String, _ b: String) -> Int64 {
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
        db.forEachRow(
            "SELECT phrase_id, pattern_norm, arabic_diac, literal_gloss, meaning, register, explanation FROM chat_phrases"
        ) { stmt in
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
            db.forEachRow("SELECT pattern_key, template, category, concept_id, title, explanation FROM morph_patterns")
            { stmt in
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

    private func getPrefs(_ surf: String) -> [PrefRow] {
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

    private func getSuffs(_ surf: String) -> [SuffRow] {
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

    private func getStems(_ surf: String) -> [StemRow] {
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

    private func getWikt(bySkel: Bool, key: String) -> [WiktRow] {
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

    private func getFreq(_ wordNorm: String) -> Int {
        freqCache.getOrLoad(wordNorm) {
            db.queryInt("SELECT freq FROM word_freq WHERE word_norm = ?", bindings: [wordNorm])
        }
    }

    private func getRootSiblings(root: String, excludeLemmaNorm: String) -> [RootSibling] {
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

    // MARK: - Morphology Analysis

    private func analyzeWord(_ tok: ArabicTokenSpan, nextStartsWithAl: Bool, maxCandidates: Int) -> [MorphCandidate] {
        let chars = Array(tok.norm)
        let n = chars.count
        guard n > 0 else { return [] }

        var prefMap: [(Int, [PrefRow])] = []
        for plen in 0...min(5, n - 1) {
            let rows = getPrefs(plen == 0 ? "" : String(chars[0..<plen]))
            if !rows.isEmpty { prefMap.append((plen, rows)) }
        }
        var suffMap: [(Int, [SuffRow])] = []
        for slen in 0...min(7, n - 1) {
            let rows = getSuffs(slen == 0 ? "" : String(chars[(n - slen)..<n]))
            if !rows.isEmpty { suffMap.append((slen, rows)) }
        }

        var candidates: [MorphCandidate] = []
        var seenKeys = Set<String>()
        for (plen, pRows) in prefMap {
            for (slen, xRows) in suffMap where plen + slen < n {
                let stemSurf = String(chars[plen..<(n - slen)])
                let sRows = getStems(stemSurf)
                guard !sRows.isEmpty else { continue }
                let prefSurf = plen == 0 ? "" : String(chars[0..<plen])
                let suffSurf = slen == 0 ? "" : String(chars[(n - slen)..<n])
                appendCompatible(
                    prefSurf: prefSurf, stemSurf: stemSurf, suffSurf: suffSurf,
                    pRows: pRows, sRows: sRows, xRows: xRows,
                    tok: tok, nextStartsWithAl: nextStartsWithAl,
                    seenKeys: &seenKeys, into: &candidates
                )
            }
        }

        if candidates.isEmpty {
            return wiktionaryFallback(tok)
        }
        candidates.sort {
            if $0.score != $1.score { return $0.score > $1.score }
            if $0.pos != $1.pos { return $0.pos < $1.pos }
            return $0.lemmaNorm < $1.lemmaNorm
        }
        return collapseDuplicates(candidates, limit: maxCandidates)
    }

    private func appendCompatible(
        prefSurf: String, stemSurf: String, suffSurf: String,
        pRows: [PrefRow], sRows: [StemRow], xRows: [SuffRow],
        tok: ArabicTokenSpan, nextStartsWithAl: Bool,
        seenKeys: inout Set<String>, into candidates: inout [MorphCandidate]
    ) {
        for p in pRows {
            for s in sRows where compatAb.contains(catKey(p.cat, s.cat)) {
                for x in xRows where compatBc.contains(catKey(s.cat, x.cat)) && compatAc.contains(catKey(p.cat, x.cat))
                {
                    let cand = buildCandidate(
                        prefSurf: prefSurf, stemSurf: stemSurf, suffSurf: suffSurf,
                        p: p, s: s, x: x, tok: tok, nextStartsWithAl: nextStartsWithAl,
                        seenKeys: &seenKeys
                    )
                    if let cand { candidates.append(cand) }
                }
            }
        }
    }

    private func nonEmptyFeature(_ primary: String, fallback: String, skipUnknown: Bool) -> String {
        if primary == "na" || primary.isEmpty || (skipUnknown && primary == "u") {
            return fallback
        }
        return primary
    }

    private func buildCandidate(
        prefSurf: String, stemSurf: String, suffSurf: String,
        p: PrefRow, s: StemRow, x: SuffRow,
        tok: ArabicTokenSpan, nextStartsWithAl: Bool,
        seenKeys: inout Set<String>
    ) -> MorphCandidate? {
        let cas = nonEmptyFeature(x.cas, fallback: s.cas, skipUnknown: true)
        let sttRaw = nonEmptyFeature(x.stt, fallback: s.stt, skipUnknown: true)
        let stt =
            (p.prc0 == "Al_det" && (sttRaw == "i" || sttRaw == "na" || sttRaw == "u" || sttRaw.isEmpty)) ? "d" : sttRaw
        let mod = (s.pos == "verb" && s.asp == "i") ? nonEmptyFeature(x.mod, fallback: s.mod, skipUnknown: true) : "na"
        let genRaw = nonEmptyFeature(x.gen, fallback: s.gen, skipUnknown: false)
        let numRaw = nonEmptyFeature(x.num, fallback: s.num, skipUnknown: false)
        let (per, gen, num) = resolveVerbPgn(
            pos: s.pos, asp: s.asp, pGloss: p.gloss, bw: x.bw, sPer: s.per, gen: genRaw, num: numRaw)
        let wordDiacRaw = stripHashAndTatweel(p.diac + s.diac + x.diac)
        let isMaPrep =
            s.lexNorm == "مع" && s.pos == "noun" && (wordDiacRaw == "مَعٌ" || (wordDiacRaw == "مَع" && cas == "u"))
        let wordDiac = isMaPrep ? "مَعَ" : wordDiacRaw
        let casEff = isMaPrep ? "a" : cas
        let dk =
            "\(wordDiac)|\(s.lexNorm)|\(s.pos)|\(p.prc3)|\(p.prc2)|\(p.prc1)|\(p.prc0)|\(x.enc0)|\(s.asp)|\(s.vox)|\(mod)|\(casEff)"
        guard seenKeys.insert(dk).inserted else { return nil }

        let lSkel = ArabicGrammarNormalizer.skelAr(s.lex)
        let wikt = lookupWiktionary(pos: s.pos, lemmaNorm: s.lexNorm, lemmaSkel: lSkel)
        let root = s.root.isEmpty ? (wikt?.root.replacingOccurrences(of: "-", with: ".") ?? "") : s.root
        let wf = wikt?.verbForm ?? ""
        let vf = (s.pos == "verb" && !wf.isEmpty) ? wf : inferVerbForm(patAbs: s.patAbs, lemmaSkel: lSkel, pos: s.pos)
        let (oPen, oNotes) = orthoPenalty(userUnfolded: tok.cleanUnfolded, candDiac: wordDiac)
        let dPen = diacMismatchPenalty(
            userVoc: tok.userDiacSkeleton, candDiac: wordDiac, nextStartsWithAl: nextStartsWithAl)
        let score = scoreCandidate(
            lp: s.lp, oPen: oPen, dPen: dPen, tok: tok, wordDiac: wordDiac,
            pos: s.pos, vox: s.vox, lemmaNorm: s.lexNorm, cas: casEff, stt: stt,
            p: p, enc0: x.enc0, bw: x.bw, wikt: wikt
        )
        return MorphCandidate(
            source: "camel_morph", prefixSurf: prefSurf, stemSurf: stemSurf, suffixSurf: suffSurf,
            prefixDiac: p.diac.replacingOccurrences(of: "#", with: ""),
            stemDiac: s.diac.replacingOccurrences(of: "#", with: ""),
            suffixDiac: x.diac.replacingOccurrences(of: "#", with: ""),
            wordDiac: wordDiac, lemmaDiac: s.lex, lemmaNorm: s.lexNorm, lemmaSkel: lSkel,
            pos: s.pos, udPos: s.ud, gloss: s.gloss, prefixGloss: p.gloss, suffixGloss: x.gloss,
            root: root, pattern: s.pattern, patternAbstract: s.patAbs, verbForm: vf,
            prc3: p.prc3, prc2: p.prc2, prc1: p.prc1, prc0: p.prc0, enc0: x.enc0,
            asp: s.asp, vox: s.vox, mod: mod, per: per, gen: gen, num: num,
            stt: stt, cas: casEff, rat: s.rat, bw: x.bw,
            posLexLogprob: s.lp, score: score, governedMod: "", wikt: wikt, orthoNotes: oNotes
        )
    }

    private func stripHashAndTatweel(_ value: String) -> String {
        value.replacingOccurrences(of: "#", with: "").replacingOccurrences(of: "\u{0640}", with: "")
    }

    private func wiktionaryFallback(_ tok: ArabicTokenSpan) -> [MorphCandidate] {
        getWikt(bySkel: false, key: tok.norm).prefix(4).map { w in
            MorphCandidate(
                source: "wiktionary_fallback", prefixSurf: "", stemSurf: tok.norm, suffixSurf: "",
                prefixDiac: "", stemDiac: tok.cleanUnfolded, suffixDiac: "", wordDiac: tok.cleanUnfolded,
                lemmaDiac: tok.cleanUnfolded, lemmaNorm: tok.norm,
                lemmaSkel: ArabicGrammarNormalizer.skelAr(tok.cleanUnfolded),
                pos: w.pos, udPos: "", gloss: w.glosses, prefixGloss: "", suffixGloss: "",
                root: w.root.replacingOccurrences(of: "-", with: "."), pattern: "", patternAbstract: "",
                verbForm: w.pos == "verb" ? w.verbForm : "",
                prc3: "0", prc2: "0", prc1: "0", prc0: "0", enc0: "0",
                asp: "na", vox: "na", mod: "na", per: "na", gen: "na", num: "na",
                stt: "na", cas: "na", rat: "na", bw: "",
                posLexLogprob: -10.0, score: w.isColloquial ? -3.0 : -2.0,
                governedMod: "", wikt: w, orthoNotes: []
            )
        }
    }

    private func collapseDuplicates(_ candidates: [MorphCandidate], limit: Int) -> [MorphCandidate] {
        var out: [MorphCandidate] = []
        var seen = Set<String>()
        for c in candidates {
            let prc2Grp = c.prc2.hasPrefix("fa_") ? "fa" : (c.prc2.hasPrefix("wa_") ? "wa" : c.prc2)
            let pgn = c.pos == "verb" ? "\(c.per):\(c.gen):\(c.num)" : ""
            let k =
                "\(c.lemmaSkel)|\(c.pos)|\(c.prc3)|\(prc2Grp)|\(c.prc1)|\(c.prc0)|\(c.enc0)|\(c.asp)|\(c.vox)|\(c.verbForm)|\(pgn)"
            guard seen.insert(k).inserted else { continue }
            out.append(c)
            if out.count >= limit { break }
        }
        return out
    }

    private func lookupWiktionary(pos: String, lemmaNorm: String, lemmaSkel: String) -> WiktRow? {
        var desired = Self.posWiktMap[pos] ?? [pos]
        if lemmaNorm == "مع" { desired.insert("prep") }
        var rows = getWikt(bySkel: true, key: lemmaSkel).filter { desired.contains($0.pos) }
        if rows.isEmpty {
            let normRows = getWikt(bySkel: false, key: lemmaNorm).filter { desired.contains($0.pos) }
            rows = (pos == "verb" && lemmaSkel.unicodeScalars.contains(ArabicGrammarNormalizer.shadda)) ? [] : normRows
        }
        return rows.min { a, b in
            wiktRank(a, pos: pos) < wiktRank(b, pos: pos)
        }
    }

    private func wiktRank(_ r: WiktRow, pos: String) -> Int {
        (r.isColloquial ? 100 : 0)
            + (r.usageNotes.isEmpty ? 20 : 0)
            + (pos == "verb" && !r.verbForm.isEmpty ? 0 : 5)
            + (r.derivType.isEmpty ? 2 : 0)
    }

    // MARK: - Scoring & Reranking

    private func scoreCandidate(
        lp: Double, oPen: Double, dPen: Double, tok: ArabicTokenSpan, wordDiac: String,
        pos: String, vox: String, lemmaNorm: String, cas: String, stt: String,
        p: PrefRow, enc0: String, bw: String, wikt: WiktRow?
    ) -> Double {
        var base = max(lp, -22.0) * 0.55 - oPen * 1.4 - dPen * 1.5
        if lp <= -90.0 { base -= 3.5 }
        if let firstTan = tok.trailingTanween.unicodeScalars.first {
            let wantCas =
                firstTan == ArabicGrammarNormalizer.fathatan
                ? "a"
                : (firstTan == ArabicGrammarNormalizer.dammatan ? "n" : "g")
            if pos == "verb" { base -= 10.0 } else if cas == wantCas { base += 2.2 }
            if stt == "i" { base += 0.6 }
        }
        let clitics = [p.prc3, p.prc2, p.prc1, p.prc0, enc0].filter { $0 != "0" }.count
        base -= Double(clitics) * 0.35
        base += cliticPenalty(p: p, pos: pos, vox: vox, bw: bw, hasVoc: !tok.userDiacSkeleton.isEmpty)
        if tok.cleanUnfolded.hasSuffix("ا") && ["noun", "adj", "adv"].contains(pos) && cas == "a" && stt == "i"
            && (wordDiac.hasSuffix("\u{064B}") || wordDiac.hasSuffix("\u{064B}ا"))
        {
            base += 1.4
        }
        let freq = getFreq(lemmaNorm)
        if freq > 0 { base += min(log10(Double(freq) + 1.0) * 0.35, 2.2) }
        if let wikt, !wikt.glosses.isEmpty, !wikt.isColloquial { base += 0.9 }
        base += casualBoost(userUnfolded: tok.cleanUnfolded, wordDiac: wordDiac, pos: pos, lemmaNorm: lemmaNorm)
        return base
    }

    private func cliticPenalty(p: PrefRow, pos: String, vox: String, bw: String, hasVoc: Bool) -> Double {
        var delta = 0.0
        if p.prc3 != "0" {
            delta -= 3.0
            if p.prc2 != "0" || p.prc1 != "0" { delta -= 1.8 }
        }
        if p.prc1 == "la_rc" || p.prc1 == "ta_prep" {
            delta -= 3.2
        } else if p.prc1 == "la_emph" {
            delta -= 2.2
        } else if p.prc1 == "bi_part" {
            delta -= 2.5
        }
        if Self.rarePrc2.contains(p.prc2) { delta -= 0.15 }
        if pos == "abbrev" { delta -= 1.5 }
        if pos == "noun_prop" { delta -= 0.8 }
        if bw.contains("IVSUFF_SUBJ:FP") || bw.contains("IVSUFF_SUBJ:3FP") { delta -= 2.5 }
        if !hasVoc && (bw.contains("NSUFF_MASC_DU_ACC_POSS") || bw.contains("NSUFF_MASC_DU_GEN_POSS")) { delta -= 0.65 }
        if pos == "verb" && vox == "p" && !hasVoc { delta -= 1.6 }
        return delta
    }

    private func casualBoost(userUnfolded: String, wordDiac: String, pos: String, lemmaNorm: String) -> Double {
        guard let rules = Self.casualBoosts[ArabicGrammarNormalizer.normAr(userUnfolded)] else { return 0 }
        let firstScalar = wordDiac.unicodeScalars.first
        for (wantLem, wantPos, bonus) in rules {
            guard pos == wantPos, lemmaNorm == ArabicGrammarNormalizer.normAr(wantLem) else { continue }
            if userUnfolded.hasPrefix("إ"), let firstScalar, firstScalar != "إ", firstScalar != "ٱ" { continue }
            if userUnfolded.hasPrefix("أ"), let firstScalar, firstScalar != "أ", firstScalar != "ٱ" { continue }
            if wantLem.contains("\u{0670}") && !wordDiac.contains("لَٰكِ") { continue }
            return bonus
        }
        return 0
    }

    private func orthoPenalty(userUnfolded: String, candDiac: String) -> (Double, [String]) {
        let uChars = Array(userUnfolded)
        let cChars = Array(ArabicGrammarNormalizer.stripAll(candDiac))
        guard uChars.count == cChars.count else { return (3.0, []) }
        var pen = 0.0
        var notes: [String] = []
        var seen = Set<String>()
        func addNote(_ s: String) {
            if seen.insert(s).inserted { notes.append(s) }
        }
        let hamzaAlif: Set<Character> = ["أ", "إ", "آ"]
        for i in uChars.indices where uChars[i] != cChars[i] {
            let u = uChars[i]
            let c = cChars[i]
            if u == "ا" && hamzaAlif.contains(c) {
                pen += 0.35
                addNote("Hamza omitted (“\(u)” for “\(c)”).")
            } else if hamzaAlif.contains(u) && hamzaAlif.contains(c) {
                pen += 4.5
            } else if hamzaAlif.contains(u) && c == "ا" {
                pen += 3.0
            } else if u == "ي" && c == "ى" && i == uChars.count - 1 {
                pen += 0.45
                addNote("ي written for final ى.")
            } else if u == "ى" && c == "ي" && i == uChars.count - 1 {
                pen += 1.2
            } else if u == "ه" && c == "ة" && i == uChars.count - 1 {
                pen += 0.4
                addNote("ه written for final ة.")
            } else if u == "ة" && c == "ه" && i == uChars.count - 1 {
                pen += 2.5
            } else {
                pen += 1.5
            }
        }
        return (pen, notes)
    }

    private func diacMismatchPenalty(userVoc: String, candDiac: String, nextStartsWithAl: Bool) -> Double {
        guard !userVoc.isEmpty else { return 0 }
        let up = extractMarks(userVoc)
        let cp = extractMarks(candDiac)
        guard up.count == cp.count else { return 0 }
        let vowels: Set<Unicode.Scalar> = [
            ArabicGrammarNormalizer.fatha, ArabicGrammarNormalizer.damma, ArabicGrammarNormalizer.kasra
        ]
        var pen = 0.0
        for i in up.indices {
            let (ub, um) = up[i]
            let cm = cp[i].marks
            guard !um.isEmpty else { continue }
            if i == up.count - 1 && nextStartsWithAl && ub == "ت"
                && um.contains(ArabicGrammarNormalizer.kasra)
                && cm.contains(ArabicGrammarNormalizer.sukun)
            {
                continue
            }
            let uv = um.intersection(vowels)
            let cv = cm.intersection(vowels)
            if !uv.isEmpty && !cv.isEmpty && uv != cv { pen += 5.0 }
            if !uv.isEmpty && cm.contains(ArabicGrammarNormalizer.sukun) { pen += 4.5 }
            if um.contains(ArabicGrammarNormalizer.shadda) && !cm.contains(ArabicGrammarNormalizer.shadda) {
                pen += 3.5
            }
            if um.contains(ArabicGrammarNormalizer.sukun) && !cv.isEmpty { pen += 2.5 }
        }
        return pen
    }

    private func extractMarks(_ s: String) -> [(base: Unicode.Scalar, marks: Set<Unicode.Scalar>)] {
        var out: [(Unicode.Scalar, Set<Unicode.Scalar>)] = []
        for scalar in s.unicodeScalars where scalar != "\u{0640}" && scalar != "#" {
            if ArabicGrammarNormalizer.isHarakat(scalar) {
                if !out.isEmpty { out[out.count - 1].1.insert(scalar) }
            } else {
                out.append((scalar == "\u{0671}" ? "\u{0627}" : scalar, []))
            }
        }
        return out
    }

    private func rerankWithContext(_ allCands: [[MorphCandidate]], arTokens: [ArabicTokenSpan]) -> [[MorphCandidate]] {
        var out: [[MorphCandidate]] = []
        for i in allCands.indices {
            let cands = allCands[i]
            guard !cands.isEmpty else {
                out.append([])
                continue
            }
            let prev = i > 0 ? out[i - 1].first : nil
            let prevNorm = i > 0 ? arTokens[i - 1].norm : ""
            let prevUnf = i > 0 ? arTokens[i - 1].cleanUnfolded : ""
            let eff = effectiveGovernor(prev: prev, prevNorm: prevNorm)
            let nextNorm = i + 1 < allCands.count ? arTokens[i + 1].norm : ""
            let nextFirst = i + 1 < allCands.count ? allCands[i + 1].first : nil

            let ranked = cands.sorted { a, b in
                let sa = contextScore(
                    a, tok: arTokens[i], prev: prev, eff: eff, nextNorm: nextNorm, nextFirst: nextFirst)
                let sb = contextScore(
                    b, tok: arTokens[i], prev: prev, eff: eff, nextNorm: nextNorm, nextFirst: nextFirst)
                return sa > sb
            }
            var top = ranked[0]
            if top.pos == "verb" && top.asp == "i" {
                if eff == "jussive_next" {
                    top.governedMod = "j"
                } else if eff == "subjunctive_next" || (prevNorm == "ان" && prevUnf != "إن" && prev?.lemmaDiac != "أَنَّ")
                {
                    top.governedMod = "s"
                }
            }
            out.append([top] + Array(ranked.dropFirst()))
        }
        return out
    }

    private func effectiveGovernor(prev: MorphCandidate?, prevNorm: String) -> String {
        var eff = prevNorm.isEmpty ? "" : (governorEffects[prevNorm] ?? "")
        if prevNorm == "ان", let prev {
            if prev.lemmaDiac == "أَنْ" {
                eff = "subjunctive_next"
            } else if prev.lemmaDiac == "أَنَّ" || prev.lemmaDiac == "إِنَّ" || prev.lemmaDiac == "أَنّ"
                || prev.lemmaDiac == "إِنّ"
            {
                eff = "acc_subject"
            }
        }
        return eff
    }

    private func contextScore(
        _ c: MorphCandidate, tok: ArabicTokenSpan, prev: MorphCandidate?,
        eff: String, nextNorm: String, nextFirst: MorphCandidate?
    ) -> Double {
        var b = c.score + prevRelationBonus(c, prev: prev, eff: eff)
        if tok.norm == "علي" && !nextNorm.isEmpty && nextNorm != "ان" && c.pos == "prep" && c.enc0 == "0" { b += 1.0 }
        if isAnSubjunctiveBoost(c, tok: tok, nextFirst: nextFirst) { b += 1.4 }
        b += adjAgreementBonus(c, prev: prev)
        return b
    }

    private func prevRelationBonus(_ c: MorphCandidate, prev: MorphCandidate?, eff: String) -> Double {
        let afterPrep = (prev?.enc0 == "0" && prev?.pos == "prep") || eff == "genitive_next"
        guard afterPrep else { return governorBonus(c, eff: eff) }
        guard prev == nil || prev?.enc0 == "0" else { return 0 }
        var delta = (Self.nominalPos.contains(c.pos) || c.prc0 == "Al_det") ? 1.6 : 0.0
        if c.cas == "g" { delta += 0.9 }
        if c.pos == "verb" { delta -= 1.8 }
        return delta
    }

    private func isAnSubjunctiveBoost(_ c: MorphCandidate, tok: ArabicTokenSpan, nextFirst: MorphCandidate?) -> Bool {
        guard tok.norm == "ان", tok.cleanUnfolded != "إن", c.lemmaDiac == "أَنْ" else { return false }
        let noShadda = !tok.userDiacSkeleton.unicodeScalars.contains(ArabicGrammarNormalizer.shadda)
        return noShadda && nextFirst?.pos == "verb" && nextFirst?.asp == "i"
    }

    private func adjAgreementBonus(_ c: MorphCandidate, prev: MorphCandidate?) -> Double {
        guard let prev, Self.nounLikePos.contains(prev.pos), c.pos == "adj" else { return 0 }
        var delta = (prev.stt == c.stt && (c.stt == "d" || c.stt == "i")) ? 0.6 : 0.0
        if prev.gen == c.gen && (c.gen == "m" || c.gen == "f") { delta += 0.4 }
        return delta
    }

    private func governorBonus(_ c: MorphCandidate, eff: String) -> Double {
        switch eff {
        case "jussive_next":
            return (c.pos == "verb" && c.asp == "i" ? 2.4 : 0) + (c.mod == "j" ? 1.1 : 0)
        case "subjunctive_next":
            return (c.pos == "verb" && c.asp == "i" ? 2.4 : 0) + (c.mod == "s" ? 1.1 : 0)
        case "fut_ind":
            return (c.pos == "verb" && c.asp == "i" ? 2.4 : 0) + (c.mod == "i" ? 0.8 : 0)
        case "verb_marker":
            return c.pos == "verb" ? 1.8 : 0
        case "sub_or_acc":
            if c.pos == "verb" && c.asp == "i" { return 1.2 + (c.mod == "s" ? 0.9 : 0) }
            if Self.nominalPos.contains(c.pos) || c.prc0 == "Al_det" { return 0.6 }
            return 0
        case "acc_subject":
            return (Self.nominalPos.contains(c.pos) || c.cas == "a") ? 0.8 : 0
        default:
            return 0
        }
    }

    // MARK: - Construction Brackets

    private func detectConstructions(
        _ chosen: [[MorphCandidate]], arTokens: [ArabicTokenSpan], spans: [ArabicTokenSpan]
    ) -> [ClauseBracket] {
        guard chosen.count >= 2 else { return [] }
        let arPositions = spans.filter { $0.kind != "space" }.enumerated().compactMap {
            $0.element.kind == "arabic" ? $0.offset : nil
        }
        var out: [ClauseBracket] = []
        for i in 0..<(chosen.count - 1) {
            guard let a = chosen[i].first, let b = chosen[i + 1].first else { continue }
            let ta = arTokens[i], tb = arTokens[i + 1]
            let pa = arPositions[i], pb = arPositions[i + 1]
            let eff = governorEffects[ta.norm] ?? governorEffects[a.lemmaNorm] ?? ""
            if let note = pairConstruction(a: a, b: b, ta: ta, tb: tb, pa: pa, pb: pb, eff: eff) {
                out.append(note)
            }
        }
        return out
    }

    private func pairConstruction(
        a: MorphCandidate, b: MorphCandidate, ta: ArabicTokenSpan, tb: ArabicTokenSpan,
        pa: Int, pb: Int, eff: String
    ) -> ClauseBracket? {
        let surface = "\(ta.raw) \(tb.raw)"
        let bNominal = Self.nominalPos.contains(b.pos) || b.prc0 == "Al_det"
        if let gov = governorConstruction(
            a: a, b: b, ta: ta, tb: tb, pa: pa, pb: pb, eff: eff, bNominal: bNominal, surface: surface)
        {
            return gov
        }
        return nominalConstruction(a: a, b: b, ta: ta, tb: tb, pa: pa, pb: pb, surface: surface)
    }

    private func governorConstruction(
        a: MorphCandidate, b: MorphCandidate, ta: ArabicTokenSpan, tb: ArabicTokenSpan,
        pa: Int, pb: Int, eff: String, bNominal: Bool, surface: String
    ) -> ClauseBracket? {
        if a.enc0 == "0" && (a.pos == "prep" || eff == "genitive_next") && bNominal {
            return ClauseBracket(
                type: "prepositional_phrase", shortLabel: "prep", label: "Prepositional phrase (جَار وَمَجْرُور)",
                surface: surface, explanation: "“\(ta.raw)” puts “\(tb.raw)” in the genitive case (majrūr).",
                startIdx: pa, endIdx: pb)
        }
        if eff == "jussive_next" && b.pos == "verb" {
            return ClauseBracket(
                type: "lam_jussive", shortLabel: "juss", label: "Past negation (لَمْ + jussive)", surface: surface,
                explanation: "لَمْ negates the past using a present verb in the jussive mood.", startIdx: pa, endIdx: pb)
        }
        if eff == "subjunctive_next" && b.pos == "verb" {
            return ClauseBracket(
                type: "lan_subjunctive", shortLabel: "subj", label: "Future negation (لَنْ + subjunctive)",
                surface: surface, explanation: "لَنْ negates the future and triggers subjunctive mood.", startIdx: pa,
                endIdx: pb)
        }
        if ta.norm == "ان" && ta.cleanUnfolded != "إن" && b.pos == "verb" && b.asp == "i" {
            return ClauseBracket(
                type: "an_subjunctive", shortLabel: "subj", label: "Infinitive clause (أَنْ + subjunctive)",
                surface: surface, explanation: "أَنْ + present verb translates like English “to [verb]”.", startIdx: pa,
                endIdx: pb)
        }
        if eff == "acc_subject" && bNominal {
            return ClauseBracket(
                type: "inna_sister", shortLabel: "inna", label: "Sister of إِنَّ + subject", surface: surface,
                explanation: "“\(ta.raw)” puts its following subject in the accusative case.", startIdx: pa, endIdx: pb)
        }
        if eff == "kana_pred" && bNominal {
            return ClauseBracket(
                type: "kana_laysa_clause", shortLabel: "cop", label: "Copula clause (كَانَ / لَيْسَ)", surface: surface,
                explanation: "“\(ta.raw)” puts its predicate in the accusative case.", startIdx: pa, endIdx: pb)
        }
        return nil
    }

    private func nominalConstruction(
        a: MorphCandidate, b: MorphCandidate, ta: ArabicTokenSpan, tb: ArabicTokenSpan,
        pa: Int, pb: Int, surface: String
    ) -> ClauseBracket? {
        if ta.norm == "يا" && Self.nounLikePos.contains(b.pos) {
            return ClauseBracket(
                type: "vocative", shortLabel: "voc", label: "Vocative address (مُنَادَى)", surface: surface,
                explanation: "Direct address using يَا (“O / hey”).", startIdx: pa, endIdx: pb)
        }
        let isIdafa =
            a.pos == "noun" && a.prc0 == "0" && a.enc0 == "0" && (a.stt == "c" || a.stt == "i")
            && Self.nounLikePos.contains(b.pos) && b.prc1 == "0" && b.prc0 == "Al_det" && ta.trailingTanween.isEmpty
        if isIdafa {
            return ClauseBracket(
                type: "idafa_candidate", shortLabel: "iḍāfa", label: "Construct chain (إِضَافَة)", surface: surface,
                explanation: "“\(ta.raw)” + definite “\(tb.raw)” likely forms “X of Y” (second noun genitive).",
                startIdx: pa, endIdx: pb)
        }
        if a.pos == "noun" && b.pos == "adj" && a.prc0 == b.prc0 && a.gen == b.gen && (a.gen == "m" || a.gen == "f") {
            return ClauseBracket(
                type: "noun_adj_agreement", shortLabel: "adj", label: "Noun + adjective (نَعْت)", surface: surface,
                explanation: "Adjective matches noun in definiteness and gender.", startIdx: pa, endIdx: pb)
        }
        return nil
    }

    // MARK: - Serialization & Helpers

    private func convertCandidate(
        raw: String, candidate c: MorphCandidate, tokNorm: String, altReadings: [UniversalEntry]
    ) -> UniversalEntry {
        let effMod = !c.governedMod.isEmpty ? c.governedMod : ((c.pos == "verb" && c.asp == "i") ? c.mod : "")
        var cardList = collectCards(c, tokNorm: tokNorm, effMod: effMod)
        let (shortGloss, senses) = computeGlossAndSenses(c)
        appendWaznCard(c, into: &cardList)
        let cIds = collectConceptIds(c, cards: cardList, sunMoon: detectSunMoon(c))
        let morphs = buildMorphemes(raw: raw, c: c, shortGloss: shortGloss)
        return UniversalEntry(
            surface: raw, reading: c.wordDiac.isEmpty ? raw : c.wordDiac,
            shortGloss: shortGloss, senses: senses, lemma: c.lemmaDiac, pos: c.pos,
            subpos: !c.verbForm.isEmpty ? "Form \(c.verbForm)" : (c.wikt?.derivType ?? ""),
            morphemes: morphs, features: buildFeatures(c, effMod: effMod),
            paradigm: getVerbParadigm(c), chars: [], extraNote: c.orthoNotes.joined(separator: " "),
            cards: cardList, conceptIds: cIds, root: c.root,
            rootSiblings: getRootSiblings(root: c.root, excludeLemmaNorm: c.lemmaNorm),
            altReadings: altReadings, sunMoonNote: detectSunMoon(c),
            wiktVerbInfo: c.wikt?.verbInfo ?? "", wiktUsageNotes: c.wikt?.usageNotes ?? "",
            wiktExample: c.wikt?.exampleText ?? "", wiktEtymology: c.wikt?.etymology ?? "",
            plurals: c.wikt?.plurals ?? "", registerTag: c.wikt?.register ?? ""
        )
    }

    private func candidateCardIds(_ c: MorphCandidate, tokNorm: String, effMod: String) -> [String] {
        var ids: [String] = []
        let clitics = [("prc3", c.prc3), ("prc2", c.prc2), ("prc1", c.prc1), ("prc0", c.prc0), ("enc0", c.enc0)]
        for (prefix, value) in clitics where value != "0" { ids.append("\(prefix):\(value)") }
        ids.append(cards["gov:\(tokNorm)"] != nil ? "gov:\(tokNorm)" : "gov:\(c.lemmaNorm)")
        if c.pos == "verb" && !c.verbForm.isEmpty { ids.append("vform:\(c.verbForm)") }
        if ["p", "i", "c"].contains(c.asp) { ids.append("feat:asp:\(c.asp)") }
        if c.vox == "p" { ids.append("feat:vox:p") }
        if c.pos == "verb" && c.asp == "i" {
            if effMod == "s" || effMod == "j" {
                ids.append("feat:mod:\(effMod)")
            } else if effMod == "i" && c.prc1 == "sa_fut" {
                ids.append("feat:mod:i")
            }
        }
        if ["n", "a", "g"].contains(c.cas) { ids.append("feat:cas:\(c.cas)") }
        if ["d", "i", "c"].contains(c.stt) { ids.append("feat:stt:\(c.stt)") }
        if c.num == "d" || c.num == "p" { ids.append("feat:num:\(c.num)") }
        if !c.udPos.isEmpty { ids.append("ud_pos:\(c.udPos.uppercased())") }
        return ids
    }

    private func collectCards(_ c: MorphCandidate, tokNorm: String, effMod: String) -> [UniversalCard] {
        var list: [UniversalCard] = []
        var seen = Set<String>()
        for id in candidateCardIds(c, tokNorm: tokNorm, effMod: effMod) {
            if seen.insert(id).inserted, let card = cards[id] { list.append(card) }
        }
        list.sort { (Self.cardPriority[$0.category] ?? 5) < (Self.cardPriority[$1.category] ?? 5) }
        return list
    }

    private func computeGlossAndSenses(_ c: MorphCandidate) -> (String, [String]) {
        let cParts = c.gloss.split(separator: ";").map { cleanGloss(String($0)) }.filter { !$0.isEmpty }
        var seenW = Set<String>()
        let wRaw = (c.wikt?.glosses ?? "").split(separator: "|").compactMap { part -> String? in
            let s = part.trimmingCharacters(in: .whitespaces).trimmingCharacters(in: CharacterSet(charactersIn: "."))
            guard !s.isEmpty, seenW.insert(s.lowercased()).inserted else { return nil }
            return s
        }
        let wParts = wRaw.sorted { (isDerivGloss($0) ? 1 : 0) < (isDerivGloss($1) ? 1 : 0) }
        let senses: [String] =
            !wParts.isEmpty
            ? Array(wParts.prefix(3))
            : (!cParts.isEmpty ? [cParts.prefix(3).joined(separator: "; ")] : [])
        let concreteW = wParts.filter { !isDerivGloss($0) }
        let wTerms = concreteW.flatMap { ws -> [String] in
            let noParen = replaceRegex(Self.parenRegex, in: ws.lowercased(), with: "")
            return noParen.components(separatedBy: CharacterSet(charactersIn: ",;/"))
                .map { stripLeadingTo($0.trimmingCharacters(in: .whitespaces)) }
                .filter { !$0.isEmpty }
        }
        let wWords = Set(wTerms.flatMap { $0.split(separator: " ").map(String.init) })
        let shared = cParts.filter { cp in
            let cl = cp.lowercased()
            return cp.count <= 15 && !cp.contains("(") && (wTerms.contains(cl) || wWords.contains(cl))
        }
        let wiktShort = concreteW.first
            .flatMap { $0.components(separatedBy: CharacterSet(charactersIn: ",;")).first }
            .map { stripLeadingTo($0.trimmingCharacters(in: .whitespaces)) }
            .flatMap { (!$0.isEmpty && $0.count <= 15 && !$0.contains("(")) ? $0 : nil }
        let shortRaw =
            shared.min {
                let s0 = $0.filter { $0 == " " }.count, s1 = $1.filter { $0 == " " }.count
                return s0 != s1 ? s0 < s1 : $0.count < $1.count
            } ?? wiktShort ?? String((cParts.first ?? "").prefix(18))
        let shortGloss =
            (c.lemmaNorm == "عن" && c.pos == "prep" && c.gloss.lowercased().contains("about")) ? "about" : shortRaw
        return (shortGloss, senses)
    }

    private func appendWaznCard(_ c: MorphCandidate, into cardList: inout [UniversalCard]) {
        guard !c.patternAbstract.isEmpty, c.pos != "verb", c.root.split(separator: ".").count >= 3 else { return }
        let pk = normPatternKey(c.patternAbstract)
        guard let pat = patterns[pk] else { return }
        let wid = "wazn:\(pk)"
        guard !cardList.contains(where: { $0.cardId == wid }) else { return }
        cardList.append(
            UniversalCard(
                cardId: wid, category: "pattern", code: pat.template, localForm: pat.template,
                title: pat.title, explanation: pat.explanation, example: ""
            ))
    }

    private func collectConceptIds(_ c: MorphCandidate, cards cardList: [UniversalCard], sunMoon: String) -> [String] {
        var ids: [String] = []
        var seen = Set<String>()
        func add(_ cid: String) {
            if concepts[cid] != nil && seen.insert(cid).inserted { ids.append(cid) }
        }
        if let mapped = Self.posToConcept[c.pos] { add(mapped) }
        if !c.root.isEmpty { add("ar:root") }
        if !c.verbForm.isEmpty { add("ar:verb_form") }
        if c.prc3 != "0" || c.prc2 != "0" || c.prc1 != "0" || c.enc0 != "0" { add("core:clitic") }
        for gc in cardList {
            if let mapped = Self.cardToConcept[gc.cardId] { add(mapped) }
            for cid in GrammarTextHelpers.extractConceptLinks(in: gc.explanation) { add(cid) }
        }
        if sunMoon.hasPrefix("Sun letter") { add("ar:sun_letters") }
        return ids
    }

    private func buildMorphemes(raw: String, c: MorphCandidate, shortGloss: String) -> [MorphemePiece] {
        var morphs: [MorphemePiece] = []
        let pg = cleanMorphemeGloss(c.prefixGloss)
        if !c.prefixDiac.isEmpty && !pg.isEmpty {
            morphs.append(MorphemePiece(form: c.prefixDiac, gloss: pg, role: "prefix"))
        }
        morphs.append(MorphemePiece(form: c.stemDiac.isEmpty ? raw : c.stemDiac, gloss: shortGloss, role: "stem"))
        let sg = cleanMorphemeGloss(c.suffixGloss)
        if !c.suffixDiac.isEmpty && !sg.isEmpty {
            morphs.append(MorphemePiece(form: c.suffixDiac, gloss: sg, role: "suffix"))
        }
        return morphs
    }

    private func buildFeatures(_ c: MorphCandidate, effMod: String) -> [String: String] {
        var f: [String: String] = [:]
        func put(_ k: String, _ v: String) { if !v.isEmpty && v != "na" && v != "u" { f[k] = v } }
        put("asp", c.asp)
        put("vox", c.vox)
        put("mod", effMod)
        put("per", c.per)
        put("gen", c.gen)
        put("num", c.num)
        put("stt", c.stt)
        put("cas", c.cas)
        if c.prc3 != "0" { f["prc3"] = c.prc3 }
        if c.prc2 != "0" { f["prc2"] = c.prc2 }
        if c.prc1 != "0" { f["prc1"] = c.prc1 }
        if c.prc0 != "0" { f["prc0"] = c.prc0 }
        if c.enc0 != "0" { f["enc0"] = c.enc0 }
        return f
    }

    private func getVerbParadigm(_ c: MorphCandidate) -> [String: String] {
        guard c.pos == "verb", !c.lemmaNorm.isEmpty else { return [:] }
        var out: [String: String] = ["past": c.lemmaDiac]
        if let vInfo = c.wikt?.verbInfo, !vInfo.isEmpty {
            if let pres = firstGroup(Self.nonPastRegex, in: vInfo) { out["present"] = pres }
            if let masdar = firstGroup(Self.verbalNounRegex, in: vInfo) { out["maṣdar"] = masdar }
        }
        db.forEachRow(
            "SELECT asp, vox, diac FROM morph_stems WHERE lex_norm = ? AND pos = 'verb' AND per IN ('3','2') AND num = 's' AND pos_lex_logprob > -16 LIMIT 24",
            bindings: [c.lemmaNorm]
        ) { stmt in
            let asp = GrammarSQLiteConnection.columnText(stmt, 0)
            let vox = GrammarSQLiteConnection.columnText(stmt, 1)
            let d = GrammarSQLiteConnection.columnText(stmt, 2)
                .replacingOccurrences(of: "#", with: "")
                .replacingOccurrences(of: "\u{0640}", with: "")
            if asp == "p" && vox == "p" && out["passive"] == nil {
                out["passive"] = d
            } else if asp == "c" && vox == "a" && out["imperative"] == nil {
                out["imperative"] = d
            }
        }
        return out
    }

    private func detectSunMoon(_ c: MorphCandidate) -> String {
        guard c.prc0 == "Al_det" else { return "" }
        let plain = ArabicGrammarNormalizer.stripAll(
            c.stemDiac.replacingOccurrences(of: "#", with: "").replacingOccurrences(of: "\u{0640}", with: "")
        )
        guard let ch = plain.first else { return "" }
        if let rom = Self.sunRom[ch] {
            return "Sun letter \(ch): ال assimilates (pronounced “a\(rom)-\(rom)…”)"
        }
        return "Moon letter \(ch): ال pronounced clearly (“al-…”)"
    }

    private func inferVerbForm(patAbs: String, lemmaSkel: String, pos: String) -> String {
        guard pos == "verb" else { return "" }
        let pa = patAbs.replacingOccurrences(of: "ٱ", with: "ا")
            .replacingOccurrences(of: "أ", with: "ا")
            .replacingOccurrences(of: "إ", with: "ا")
        if pa.hasPrefix("است") { return "X" }
        if lemmaSkel.hasPrefix("است") && lemmaSkel.count >= 6 { return "X" }
        if lemmaSkel.unicodeScalars.contains(ArabicGrammarNormalizer.shadda) {
            return lemmaSkel.hasPrefix("ت") ? "V" : "II"
        }
        return ""
    }

    private func normPatternKey(_ patAbs: String) -> String {
        let base = patAbs.replacingOccurrences(of: "ٱ", with: "ا")
            .replacingOccurrences(of: "أ", with: "ا")
            .replacingOccurrences(of: "إ", with: "ا")
            .replacingOccurrences(of: "+", with: "")
            .replacingOccurrences(of: "\u{0640}", with: "")
        return replaceRegex(Self.shaddaOrderRegex, in: base, with: "\u{0651}$1")
            .trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private func resolveVerbPgn(
        pos: String, asp: String, pGloss: String, bw: String, sPer: String, gen: String, num: String
    ) -> (String, String, String) {
        guard pos == "verb" else { return (sPer, gen, num) }
        let ns = bw as NSString
        if let m = Self.pgnBwRegex.firstMatch(in: bw, range: NSRange(location: 0, length: ns.length)) {
            let p = ns.substring(with: m.range(at: 1))
            let gRaw = ns.substring(with: m.range(at: 2)).lowercased()
            let gEff = gRaw.isEmpty ? gen : gRaw
            let n = ns.substring(with: m.range(at: 3)).lowercased()
            return (p, (gEff == "m" || gEff == "f") ? gEff : "u", n)
        }
        guard asp == "i" else { return (sPer, gen, num) }
        let pg = pGloss.lowercased()
        for (needle, result) in Self.imperfPgnTable where pg.contains(needle) { return result }
        if pg == "i" { return ("1", "u", "s") }
        if pg == "we" { return ("1", "u", "p") }
        return (sPer, gen, num)
    }

    private func isDerivGloss(_ s: String) -> Bool {
        let lower = s.lowercased()
        return lower.hasPrefix("verbal noun of")
            || lower.hasPrefix("active participle of")
            || lower.hasPrefix("passive participle of")
    }

    private func cleanMorphemeGloss(_ raw: String) -> String {
        let s = raw.replacingOccurrences(of: "+", with: " ").replacingOccurrences(of: "_", with: " ")
        return replaceRegex(Self.spaceCollapseRegex, in: replaceRegex(Self.cleanMRegex, in: s, with: ""), with: " ")
            .trimmingCharacters(in: .whitespaces)
    }

    private func cleanGloss(_ raw: String) -> String {
        stripLeadingTo(cleanMorphemeGloss(raw))
    }

    private func stripLeadingTo(_ s: String) -> String {
        s.hasPrefix("to ") ? String(s.dropFirst(3)).trimmingCharacters(in: .whitespaces) : s
    }

    private func replaceRegex(_ rx: NSRegularExpression, in value: String, with template: String) -> String {
        let len = (value as NSString).length
        guard len > 0 else { return value }
        return rx.stringByReplacingMatches(in: value, range: NSRange(location: 0, length: len), withTemplate: template)
    }

    private func firstGroup(_ rx: NSRegularExpression, in value: String) -> String? {
        let ns = value as NSString
        guard ns.length > 0, let m = rx.firstMatch(in: value, range: NSRange(location: 0, length: ns.length)),
            m.numberOfRanges >= 2
        else { return nil }
        return ns.substring(with: m.range(at: 1))
    }

    private func firstQuoted(in value: String) -> String? {
        firstGroup(Self.quotedRegex, in: value)
    }

    // MARK: - Static Tables

    private static let nominalPos: Set<String> = [
        "noun", "noun_prop", "noun_num", "adj", "adj_comp", "adj_num", "pron", "pron_dem", "pron_rel"
    ]
    private static let nounLikePos: Set<String> = ["noun", "noun_prop", "noun_num"]
    private static let rarePrc2: Set<String> = ["fa_conn", "fa_rc", "fa_sub", "wa_part", "wa_sub"]
    private static let cardPriority: [String: Int] = [
        "clitic_pre": 0, "clitic_enc": 1, "governor": 2, "verb_form": 3, "morph_feat": 4, "ud_pos": 9
    ]
    private static let sunRom: [Character: String] = [
        "ت": "t", "ث": "th", "د": "d", "ذ": "dh", "ر": "r", "ز": "z", "س": "s", "ش": "sh", "ص": "ṣ", "ض": "ḍ", "ط": "ṭ",
        "ظ": "ẓ", "ل": "l", "ن": "n"
    ]
    private static let imperfPgnTable: [(String, (String, String, String))] = [
        ("i_[sg.]", ("1", "u", "s")), ("+i_", ("1", "u", "s")),
        ("we_[pl.]", ("1", "u", "p")), ("+we_", ("1", "u", "p")),
        ("you_[fem.sg.]", ("2", "f", "s")), ("you_[masc.sg.]", ("2", "m", "s")),
        ("you_[du.]", ("2", "u", "d")), ("you_[fem.pl.]", ("2", "f", "p")),
        ("you_[masc.pl.]", ("2", "m", "p")), ("you", ("2", "u", "s")),
        ("she", ("3", "f", "s")), ("they_[fem.pl.]", ("3", "f", "p")),
        ("they_[masc.pl.]", ("3", "m", "p")), ("they_[masc.du.]", ("3", "m", "d")),
        ("they_[fem.du.]", ("3", "f", "d")), ("he/it", ("3", "m", "s")), ("he_", ("3", "m", "s"))
    ]
    private static let posWiktMap: [String: Set<String>] = [
        "verb": ["verb"], "verb_pseudo": ["particle", "conj", "verb"], "noun": ["noun"],
        "noun_prop": ["name", "noun"], "noun_num": ["num", "noun"], "noun_quant": ["noun", "det", "adj"],
        "adj": ["adj"], "adj_comp": ["adj"], "adj_num": ["num", "adj"], "adv": ["adv"],
        "adv_rel": ["adv", "conj"], "adv_interrog": ["adv", "pron"], "prep": ["prep"], "pron": ["pron"],
        "pron_dem": ["pron", "det"], "pron_rel": ["pron"], "pron_interrog": ["pron", "adv"],
        "conj": ["conj"], "conj_sub": ["conj", "particle"], "part": ["particle"],
        "part_neg": ["particle", "adv", "verb"], "part_interrog": ["particle", "adv"],
        "part_voc": ["particle", "intj"], "part_verb": ["particle"], "interj": ["intj"]
    ]
    private static let posToConcept: [String: String] = [
        "noun": "core:noun", "noun_prop": "core:noun", "noun_num": "core:noun", "noun_quant": "core:noun",
        "verb": "core:verb", "adj": "core:adjective", "adj_comp": "core:adjective", "adj_num": "core:adjective",
        "adv": "core:adverb", "pron": "core:pronoun", "pron_dem": "core:pronoun",
        "pron_rel": "core:relative_clause", "pron_interrog": "core:question", "prep": "core:preposition",
        "conj": "core:conjunction", "conj_sub": "core:conjunction", "part_neg": "core:negation",
        "part_interrog": "core:question", "part_voc": "core:vocative", "part_verb": "core:particle",
        "part": "core:particle"
    ]
    private static let cardToConcept: [String: String] = [
        "feat:asp:p": "core:perfective", "feat:asp:i": "core:imperfective", "feat:asp:c": "core:imperative",
        "feat:vox:p": "core:passive", "feat:vox:a": "core:active", "feat:mod:i": "core:indicative",
        "feat:mod:s": "core:subjunctive", "feat:mod:j": "core:jussive", "feat:cas:n": "core:nominative",
        "feat:cas:a": "core:accusative", "feat:cas:g": "core:genitive", "feat:stt:d": "core:definite",
        "feat:stt:i": "core:indefinite", "feat:stt:c": "ar:construct_state", "feat:num:d": "ar:dual",
        "feat:num:p": "core:plural", "prc0:Al_det": "core:definite", "prc1:bi_prep": "core:preposition",
        "prc1:li_prep": "core:preposition", "prc1:ka_prep": "core:preposition",
        "prc2:wa_conj": "core:conjunction", "prc2:fa_conj": "core:conjunction"
    ]
    private static let casualBoosts: [String: [(String, String, Double)]] = [
        "انا": [("أنا", "pron", 6.0)], "انت": [("أنت", "pron", 6.0)],
        "ان": [("أن", "conj_sub", 4.0), ("إن", "verb_pseudo", 4.0)],
        "الي": [("إلى", "prep", 6.0)], "علي": [("على", "prep", 6.0)],
        "في": [("في", "prep", 5.0)], "فى": [("في", "prep", 6.0)],
        "مرحبا": [("مرحبا", "interj", 5.0)], "اهلا": [("أهلا", "interj", 5.0)],
        "شكرا": [("شكر", "noun", 5.0)], "غدا": [("غد", "noun", 4.0)],
        "ايضا": [("أيضا", "adv", 4.0)], "جدا": [("جد", "noun", 4.5)],
        "ابدا": [("أبد", "noun", 4.5)], "كيف": [("كيف", "pron_interrog", 5.0)],
        "اين": [("أين", "pron_interrog", 5.0)], "هل": [("هل", "part_interrog", 5.0)],
        "لا": [("لا", "part_neg", 5.0)], "نعم": [("نعم", "part_interrog", 5.0)],
        "حسنا": [("حسن", "adj", 3.5)], "طبعا": [("طبعا", "adv", 4.0)],
        "مع": [("مع", "prep", 4.5), ("مع", "noun", 4.0)], "من": [("من", "prep", 5.0)],
        "لكن": [("لٰكن", "verb_pseudo", 5.5), ("لٰكن", "conj", 5.2)],
        "لكنه": [("لٰكن", "verb_pseudo", 5.5)], "لكنها": [("لٰكن", "verb_pseudo", 5.5)],
        "لكنهم": [("لٰكن", "verb_pseudo", 5.5)], "لكني": [("لٰكن", "verb_pseudo", 5.5)],
        "لكنك": [("لٰكن", "verb_pseudo", 5.5)], "لكننا": [("لٰكن", "verb_pseudo", 5.5)],
        "الله": [("الله", "noun_prop", 5.0)], "قبل": [("قبل", "noun", 2.0)], "بعد": [("بعد", "noun", 2.0)]
    ]
}
