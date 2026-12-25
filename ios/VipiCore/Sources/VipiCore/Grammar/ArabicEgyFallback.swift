import Foundation

/// Egyptian Arabic verb fallback powered by Camel Morph EGY (SIGMORPHON 2022, CC BY 4.0).
/// Shares the parent `ArabicGrammarEngine`'s single read-only SQLite connection.
final class ArabicEgyFallback {
    private struct PrefRow {
        let cat: String
        let diac: String
        let gloss: String
        let prc1: String
        let prc15: String
    }

    private struct SuffRow {
        let cat: String
        let diac: String
        let gloss: String
        let per: String
        let num: String
        let enc2: String
    }

    private struct StemRow {
        let cat: String
        let diac: String
        let lex: String
        let gloss: String
        let root: String
    }

    private let db: GrammarSQLiteConnection
    private let available: Bool
    private let ab: Set<String>
    private let bc: Set<String>
    private let ac: Set<String>

    init(db: GrammarSQLiteConnection) {
        self.db = db
        let hasTable = db.hasTable("egy_compat_ab")
        self.available = hasTable
        var abSet = Set<String>()
        var bcSet = Set<String>()
        var acSet = Set<String>()
        if hasTable {
            db.forEachRow("SELECT p_cat, s_cat FROM egy_compat_ab") { stmt in
                abSet.insert(
                    "\(GrammarSQLiteConnection.columnText(stmt, 0))|\(GrammarSQLiteConnection.columnText(stmt, 1))")
            }
            db.forEachRow("SELECT s_cat, x_cat FROM egy_compat_bc") { stmt in
                bcSet.insert(
                    "\(GrammarSQLiteConnection.columnText(stmt, 0))|\(GrammarSQLiteConnection.columnText(stmt, 1))")
            }
            db.forEachRow("SELECT p_cat, x_cat FROM egy_compat_ac") { stmt in
                acSet.insert(
                    "\(GrammarSQLiteConnection.columnText(stmt, 0))|\(GrammarSQLiteConnection.columnText(stmt, 1))")
            }
        }
        self.ab = abSet
        self.bc = bcSet
        self.ac = acSet
    }

    func analyze(_ wordNorm: String) -> UniversalEntry? {
        let chars = Array(wordNorm)
        guard available, !chars.isEmpty else { return nil }
        let n = chars.count
        let prefs = loadPrefixes(chars)
        let suffs = loadSuffixes(chars)
        var bestScore = -999.0
        var best: UniversalEntry?

        for (plen, pRows) in prefs {
            for (slen, xRows) in suffs where plen + slen < n {
                let stemSurf = String(chars[plen..<(n - slen)])
                for stem in loadStems(stemSurf) {
                    guard
                        let candidate = bestCompatible(
                            wordNorm: wordNorm, stem: stem, pRows: pRows, xRows: xRows, minScore: bestScore
                        )
                    else { continue }
                    bestScore = candidate.score
                    best = candidate.entry
                }
            }
        }
        return best
    }

    private func loadPrefixes(_ chars: [Character]) -> [Int: [PrefRow]] {
        let maxLen = min(4, chars.count - 1)
        guard maxLen >= 0 else { return [:] }
        var out: [Int: [PrefRow]] = [:]
        for plen in 0...maxLen {
            let key = plen == 0 ? "" : String(chars[0..<plen])
            var rows: [PrefRow] = []
            db.forEachRow(
                "SELECT cat, diac, gloss, prc1, prc15 FROM egy_prefixes WHERE surf = ?",
                bindings: [key]
            ) { stmt in
                rows.append(
                    PrefRow(
                        cat: GrammarSQLiteConnection.columnText(stmt, 0),
                        diac: GrammarSQLiteConnection.columnText(stmt, 1),
                        gloss: GrammarSQLiteConnection.columnText(stmt, 2),
                        prc1: GrammarSQLiteConnection.columnText(stmt, 3),
                        prc15: GrammarSQLiteConnection.columnText(stmt, 4)
                    )
                )
            }
            if !rows.isEmpty { out[plen] = rows }
        }
        return out
    }

    private func loadSuffixes(_ chars: [Character]) -> [Int: [SuffRow]] {
        let n = chars.count
        let maxLen = min(6, n - 1)
        guard maxLen >= 0 else { return [:] }
        var out: [Int: [SuffRow]] = [:]
        for slen in 0...maxLen {
            let key = slen == 0 ? "" : String(chars[(n - slen)..<n])
            var rows: [SuffRow] = []
            db.forEachRow(
                "SELECT cat, diac, gloss, per, num, enc2 FROM egy_suffixes WHERE surf = ?",
                bindings: [key]
            ) { stmt in
                rows.append(
                    SuffRow(
                        cat: GrammarSQLiteConnection.columnText(stmt, 0),
                        diac: GrammarSQLiteConnection.columnText(stmt, 1),
                        gloss: GrammarSQLiteConnection.columnText(stmt, 2),
                        per: GrammarSQLiteConnection.columnText(stmt, 3),
                        num: GrammarSQLiteConnection.columnText(stmt, 4),
                        enc2: GrammarSQLiteConnection.columnText(stmt, 5)
                    )
                )
            }
            if !rows.isEmpty { out[slen] = rows }
        }
        return out
    }

    private func loadStems(_ stemSurf: String) -> [StemRow] {
        var rows: [StemRow] = []
        db.forEachRow(
            "SELECT cat, diac, lex, gloss, root FROM egy_stems WHERE surf = ?",
            bindings: [stemSurf]
        ) { stmt in
            rows.append(
                StemRow(
                    cat: GrammarSQLiteConnection.columnText(stmt, 0),
                    diac: GrammarSQLiteConnection.columnText(stmt, 1),
                    lex: GrammarSQLiteConnection.columnText(stmt, 2),
                    gloss: GrammarSQLiteConnection.columnText(stmt, 3).replacingOccurrences(of: "_", with: " "),
                    root: GrammarSQLiteConnection.columnText(stmt, 4)
                )
            )
        }
        return rows
    }

    private func bestCompatible(
        wordNorm: String,
        stem: StemRow,
        pRows: [PrefRow],
        xRows: [SuffRow],
        minScore: Double
    ) -> (score: Double, entry: UniversalEntry)? {
        var bestScore = minScore
        var best: UniversalEntry?
        for p in pRows where ab.contains("\(p.cat)|\(stem.cat)") {
            for x in xRows where bc.contains("\(stem.cat)|\(x.cat)") && ac.contains("\(p.cat)|\(x.cat)") {
                let score =
                    1.0
                    + (x.enc2 == "part_neg" ? 0.6 : 0.0)
                    + (p.prc1 == "bi_prog" || p.prc1 == "Ha_fut" ? 0.4 : 0.0)
                if score <= bestScore { continue }
                bestScore = score
                best = buildEntry(wordNorm: wordNorm, prefix: p, stem: stem, suffix: x)
            }
        }
        return best.map { (bestScore, $0) }
    }

    private func buildEntry(
        wordNorm: String,
        prefix p: PrefRow,
        stem s: StemRow,
        suffix x: SuffRow
    ) -> UniversalEntry {
        let short = String(
            s.gloss.split(separator: ";").first.map(String.init)?.trimmingCharacters(in: .whitespaces) ?? ""
        ).prefix(16)
        let shortStr = String(short)
        let wordDiac = (p.diac + s.diac + x.diac)
            .replacingOccurrences(of: "#", with: "")
            .replacingOccurrences(of: "\u{0640}", with: "")
        var morphs: [MorphemePiece] = []
        if !p.diac.isEmpty {
            morphs.append(
                MorphemePiece(
                    form: p.diac.replacingOccurrences(of: "#", with: ""),
                    gloss: p.gloss.replacingOccurrences(of: "_", with: " "), role: "prefix"))
        }
        morphs.append(
            MorphemePiece(form: s.diac.replacingOccurrences(of: "#", with: ""), gloss: shortStr, role: "stem"))
        if !x.diac.isEmpty {
            morphs.append(
                MorphemePiece(
                    form: x.diac.replacingOccurrences(of: "#", with: ""),
                    gloss: x.gloss.replacingOccurrences(of: "_", with: " "), role: "suffix"))
        }
        var feats: [String: String] = [:]
        if x.per != "na" { feats["per"] = x.per }
        if x.num != "na" { feats["num"] = x.num }
        if x.enc2 == "part_neg" { feats["neg"] = "ش" }
        let senses = s.gloss.split(separator: ";").map { $0.trimmingCharacters(in: .whitespaces) }.filter {
            !$0.isEmpty
        }
        return UniversalEntry(
            surface: wordNorm,
            reading: wordDiac,
            shortGloss: shortStr,
            senses: Array(senses.prefix(3)),
            lemma: s.lex,
            pos: "verb",
            subpos: "Egyptian",
            morphemes: morphs,
            features: feats,
            paradigm: [:],
            chars: [],
            extraNote: "Parsed via Camel Morph EGY (CC BY 4.0) colloquial verb analyzer.",
            cards: [],
            conceptIds: ["core:verb", "ar:msa_vs_dialect"],
            root: s.root,
            dialectTag: "EGY"
        )
    }
}
