import Foundation

/// Unified pure Swift 6 actor facade dispatching offline grammar analysis across all 65 flagship
/// languages (`ar, en, es, fr, pt, it, de, ru, tr, he, fa, hi, ur, ja, ko, zh, nl, pl, uk, sv, el,
/// cs, ro, ca, da, nb, sk, hr, sr, bg, sl, is, sq, fi, hu, et, lt, lv, sw, id, ms, vi, tl, af, az,
/// eu, be, bs, mk, gl, ga, cy, th, bn, ta, te, mr, gu, kn, ml, ka, ug, eo, ht, mt`). Each open
/// SQLite handle is strictly isolated inside this actor with deterministic cleanup on close/deinit.
public actor GrammarEngine {
    public static let shared = GrammarEngine()

    private enum LoadedPack {
        case arabic(ArabicGrammarEngine, path: String)
        case es(GrammarV2PackStore, EsGrammarAnalyzer, path: String)
        case fr(GrammarV2PackStore, FrGrammarAnalyzer, path: String)
        case pt(GrammarV2PackStore, PtGrammarAnalyzer, path: String)
        case ja(GrammarV2PackStore, JaGrammarAnalyzer, path: String)
        case ko(GrammarV2PackStore, KoGrammarAnalyzer, path: String)
        case zh(GrammarV2PackStore, ZhGrammarAnalyzer, path: String)
        case de(GrammarV2PackStore, DeGrammarAnalyzer, path: String)
        case ru(GrammarV2PackStore, RuGrammarAnalyzer, path: String)
        case tr(GrammarV2PackStore, TrGrammarAnalyzer, path: String)
        case v2(GrammarV2PackStore, any V2GrammarAnalyzing, path: String)

        var path: String {
            switch self {
            case .arabic(_, let path),
                .es(_, _, let path),
                .fr(_, _, let path),
                .pt(_, _, let path),
                .ja(_, _, let path),
                .ko(_, _, let path),
                .zh(_, _, let path),
                .de(_, _, let path),
                .ru(_, _, let path),
                .tr(_, _, let path),
                .v2(_, _, let path):
                path
            }
        }

        var concepts: [String: ConceptNode] {
            switch self {
            case .arabic(let engine, _): engine.concepts
            case .es(let store, _, _),
                .fr(let store, _, _),
                .pt(let store, _, _),
                .ja(let store, _, _),
                .ko(let store, _, _),
                .zh(let store, _, _),
                .de(let store, _, _),
                .ru(let store, _, _),
                .tr(let store, _, _),
                .v2(let store, _, _):
                store.concepts
            }
        }

        var crossLang: [String: [CrossLangRow]] {
            switch self {
            case .arabic(let engine, _): engine.crossLang
            case .es(let store, _, _),
                .fr(let store, _, _),
                .pt(let store, _, _),
                .ja(let store, _, _),
                .ko(let store, _, _),
                .zh(let store, _, _),
                .de(let store, _, _),
                .ru(let store, _, _),
                .tr(let store, _, _),
                .v2(let store, _, _):
                store.crossLang
            }
        }

        func explain(_ text: String) -> UniversalMessage {
            switch self {
            case .arabic(let engine, _): engine.explain(text)
            case .es(_, let analyzer, _): analyzer.explain(text)
            case .fr(_, let analyzer, _): analyzer.explain(text)
            case .pt(_, let analyzer, _): analyzer.explain(text)
            case .ja(_, let analyzer, _): analyzer.explain(text)
            case .ko(_, let analyzer, _): analyzer.explain(text)
            case .zh(_, let analyzer, _): analyzer.explain(text)
            case .de(_, let analyzer, _): analyzer.explain(text)
            case .ru(_, let analyzer, _): analyzer.explain(text)
            case .tr(_, let analyzer, _): analyzer.explain(text)
            case .v2(_, let analyzer, _): analyzer.explain(text)
            }
        }

        func inspectLemma(_ lemma: String) -> UniversalToken? {
            if case .arabic(let engine, _) = self {
                return engine.inspectLemma(lemma)
            }
            return explain(lemma).tokens.first { $0.kind == "word" && $0.resolved }
        }

        func close() {
            switch self {
            case .arabic(let engine, _): engine.close()
            case .es(let store, _, _),
                .fr(let store, _, _),
                .pt(let store, _, _),
                .ja(let store, _, _),
                .ko(let store, _, _),
                .zh(let store, _, _),
                .de(let store, _, _),
                .ru(let store, _, _),
                .tr(let store, _, _),
                .v2(let store, _, _):
                store.clearCachesAndClose()
            }
        }
    }

    private var packs: [GrammarLanguage: LoadedPack] = [:]

    public init() {}

    public func isLoaded(_ language: String) -> Bool {
        guard let lang = GrammarLanguage.resolve(language) else { return false }
        return packs[lang] != nil
    }

    public func openPack(language: String, databaseURL: URL) throws {
        guard let lang = GrammarLanguage.resolve(language) else {
            throw GrammarError.unsupportedLanguage(language)
        }
        let path = databaseURL.path
        if let existing = packs[lang], existing.path == path { return }
        if let old = packs.removeValue(forKey: lang) { old.close() }
        packs[lang] = try Self.makePack(lang: lang, path: path)
    }

    public func closePack(_ language: String) {
        guard let lang = GrammarLanguage.resolve(language) else { return }
        packs.removeValue(forKey: lang)?.close()
    }

    public func closeAll() {
        for pack in packs.values { pack.close() }
        packs.removeAll()
    }

    public func explain(text: String, language: String, databaseURL: URL? = nil) throws -> UniversalMessage {
        guard let lang = GrammarLanguage.resolve(language) else {
            throw GrammarError.unsupportedLanguage(language)
        }
        if let databaseURL {
            try openPack(language: lang.rawValue, databaseURL: databaseURL)
        }
        guard let pack = packs[lang] else {
            throw GrammarError.databaseOpenFailed(path: lang.defaultPackFileName, code: -1)
        }
        return pack.explain(text)
    }

    public func inspectLemma(lemma: String, language: String) throws -> UniversalToken? {
        guard let lang = GrammarLanguage.resolve(language) else {
            throw GrammarError.unsupportedLanguage(language)
        }
        guard let pack = packs[lang] else {
            throw GrammarError.databaseOpenFailed(path: lang.defaultPackFileName, code: -1)
        }
        return pack.inspectLemma(lemma)
    }

    public func concept(id conceptId: String, language: String) -> ConceptNode? {
        guard let lang = GrammarLanguage.resolve(language) else { return nil }
        return packs[lang]?.concepts[conceptId]
    }

    public func concepts(language: String) -> [String: ConceptNode] {
        guard let lang = GrammarLanguage.resolve(language) else { return [:] }
        return packs[lang]?.concepts ?? [:]
    }

    public func crossLanguageRows(conceptId: String, language: String) -> [CrossLangRow] {
        guard let lang = GrammarLanguage.resolve(language) else { return [] }
        let rows = packs[lang]?.crossLang[conceptId] ?? []
        return rows.sorted { $0.lang < $1.lang }
    }

    public func allCrossLanguageCount(language: String) -> Int {
        guard let lang = GrammarLanguage.resolve(language), let pack = packs[lang] else { return 0 }
        return pack.crossLang.values.reduce(0) { $0 + $1.count }
    }

    public func attribution(for language: String) -> String {
        GrammarLanguage.resolve(language)?.attribution ?? ""
    }

    private static func makePack(lang: GrammarLanguage, path: String) throws -> LoadedPack {
        if lang == .ar {
            return .arabic(try ArabicGrammarEngine(dbPath: path), path: path)
        }
        let db = try GrammarSQLiteConnection(path: path)
        let store = GrammarV2PackStore(lang: lang.rawValue, db: db)
        if let v2 = makeV2Analyzer(lang: lang, store: store) {
            return .v2(store, v2, path: path)
        }
        switch lang {
        case .es: return .es(store, EsGrammarAnalyzer(store: store), path: path)
        case .fr: return .fr(store, FrGrammarAnalyzer(store: store), path: path)
        case .pt: return .pt(store, PtGrammarAnalyzer(store: store), path: path)
        case .ja: return .ja(store, JaGrammarAnalyzer(store: store), path: path)
        case .ko: return .ko(store, KoGrammarAnalyzer(store: store), path: path)
        case .zh: return .zh(store, ZhGrammarAnalyzer(store: store), path: path)
        case .de: return .de(store, DeGrammarAnalyzer(store: store), path: path)
        case .ru: return .ru(store, RuGrammarAnalyzer(store: store), path: path)
        case .tr: return .tr(store, TrGrammarAnalyzer(store: store), path: path)
        default: throw GrammarError.unsupportedLanguage(lang.rawValue)
        }
    }

    private static let v2Factories: [GrammarLanguage: @Sendable (GrammarV2PackStore) -> any V2GrammarAnalyzing] = [
        .en: EnGrammarAnalyzer.init,
        .it: ItGrammarAnalyzer.init,
        .he: HeGrammarAnalyzer.init,
        .fa: FaGrammarAnalyzer.init,
        .hi: HiGrammarAnalyzer.init,
        .ur: UrGrammarAnalyzer.init,
        .nl: NlGrammarAnalyzer.init,
        .pl: PlGrammarAnalyzer.init,
        .uk: UkGrammarAnalyzer.init,
        .sv: SvGrammarAnalyzer.init,
        .el: ElGrammarAnalyzer.init,
        .cs: CsGrammarAnalyzer.init,
        .ro: RoGrammarAnalyzer.init,
        .ca: CaGrammarAnalyzer.init,
        .da: DaGrammarAnalyzer.init,
        .nb: NbGrammarAnalyzer.init,
        .sk: SkGrammarAnalyzer.init,
        .hr: HrGrammarAnalyzer.init,
        .sr: SrGrammarAnalyzer.init,
        .bg: BgGrammarAnalyzer.init,
        .sl: SlGrammarAnalyzer.init,
        .`is`: IsGrammarAnalyzer.init,
        .sq: SqGrammarAnalyzer.init,
        .fi: FiGrammarAnalyzer.init,
        .hu: HuGrammarAnalyzer.init,
        .et: EtGrammarAnalyzer.init,
        .lt: LtGrammarAnalyzer.init,
        .lv: LvGrammarAnalyzer.init,
        .sw: SwGrammarAnalyzer.init,
        .id: IdGrammarAnalyzer.init,
        .ms: MsGrammarAnalyzer.init,
        .vi: ViGrammarAnalyzer.init,
        .tl: TlGrammarAnalyzer.init,
        .af: AfGrammarAnalyzer.init,
        .az: AzGrammarAnalyzer.init,
        .eu: EuGrammarAnalyzer.init,
        .be: BeGrammarAnalyzer.init,
        .bs: BsGrammarAnalyzer.init,
        .mk: MkGrammarAnalyzer.init,
        .gl: GlGrammarAnalyzer.init,
        .ga: GaGrammarAnalyzer.init,
        .cy: CyGrammarAnalyzer.init,
        .th: ThGrammarAnalyzer.init,
        .bn: BnGrammarAnalyzer.init,
        .ta: TaGrammarAnalyzer.init,
        .te: TeGrammarAnalyzer.init,
        .mr: MrGrammarAnalyzer.init,
        .gu: GuGrammarAnalyzer.init,
        .kn: KnGrammarAnalyzer.init,
        .ml: MlGrammarAnalyzer.init,
        .ka: KaGrammarAnalyzer.init,
        .ug: UgGrammarAnalyzer.init,
        .eo: EoGrammarAnalyzer.init,
        .ht: HtGrammarAnalyzer.init,
        .mt: MtGrammarAnalyzer.init
    ]

    private static func makeV2Analyzer(lang: GrammarLanguage, store: GrammarV2PackStore) -> (any V2GrammarAnalyzing)? {
        v2Factories[lang]?(store)
    }
}
