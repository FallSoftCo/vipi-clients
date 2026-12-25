import Foundation

// MARK: - Supported Languages & Catalog

public enum GrammarLanguage: String, CaseIterable, Codable, Sendable {
    case ar, en, es, fr, pt, it, de, ru, tr, he, fa, hi, ur, ja, ko, zh, nl, pl, uk, sv, el, cs, ro, ca, da, nb
    case sk, hr, sr, bg, sl, `is`, sq, fi, hu, et, lt, lv, sw
    case id, ms, vi, tl, af, az, eu, be, bs, mk, gl, ga, cy
    case th, bn, ta, te, mr, gu, kn, ml, ka, ug, eo, ht, mt

    public static let supportedCodes: Set<String> = Set(allCases.map(\.rawValue))

    public static func resolve(_ code: String) -> GrammarLanguage? {
        let rawBase =
            code.trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
            .replacingOccurrences(of: "_", with: "-")
            .split(separator: "-")
            .first
            .map(String.init) ?? ""
        let base: String
        switch rawBase {
        case "iw": base = "he"
        case "cmn": base = "zh"
        case "no": base = "nb"
        case "in": base = "id"
        case "fil": base = "tl"
        default: base = rawBase
        }
        return GrammarLanguage(rawValue: base)
    }

    public var isRTL: Bool { self == .ar || self == .he || self == .fa || self == .ur || self == .ug }

    public var attribution: String {
        switch self {
        case .ar:
            "Camel Morph MSA & EGY (CC BY 4.0) · Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .en, .es, .fr, .pt, .it, .ko, .de, .ru, .tr, .hi, .nl, .pl, .uk, .sv, .el, .cs, .ro, .ca, .da, .nb,
            .bg, .fi, .hu, .et, .lt, .lv, .id, .tl, .bs, .mk:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT)"
        case .ms, .vi, .eu, .gl, .eo:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .th:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT) · Vipi Thai RTGS Reading Lexicon (CC0-1.0 / Apache-2.0 / Unicode-3.0)"
        case .bn, .te:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Tatoeba (CC BY 2.0 FR)"
        case .ta, .ml:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT) · Tatoeba (CC BY 2.0 FR)"
        case .mr:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · Tatoeba (CC BY 2.0 FR)"
        case .gu, .kn:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · Tatoeba (CC BY 2.0 FR)"
        case .ka:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Georgian-GLC (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .ug:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Uyghur-UDT (CC BY-SA 4.0)"
        case .ht:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Haitian_Creole-Adolphe (CC BY-SA 4.0)"
        case .mt:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Maltese-MUDT (CC BY-SA 4.0)"
        case .af:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Afrikaans-AfriBooms (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .az:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0)"
        case .be:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Belarusian-HSE (CC BY-SA 4.0)"
        case .ga:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Irish-IDT (CC BY-SA 3.0)"
        case .cy:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Welsh-CCG (CC BY-SA 4.0)"
        case .sk:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Slovak-SNK (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .hr:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Croatian-SET (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .sr:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Serbian-SET (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .sl:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UD_Slovenian-SSJ (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .`is`:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Icelandic-Modern (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .sq:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · UD_Albanian-STAF (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .sw:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0)"
        case .he:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Vipi Hebrew Reading Lexicon (CC BY 4.0 / CC BY-SA 4.0 / MIT)"
        case .fa:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Vipi Persian Reading Lexicon (CC0-1.0 / MIT / Apache-2.0)"
        case .ur:
            "Kaikki/Wiktionary (CC BY-SA 4.0) · UniMorph (CC BY-SA 3.0) · FrequencyWords (MIT) · Vipi Roman Urdu Reading Lexicon (Apache-2.0 / MIT / CC BY-SA 4.0)"
        case .ja:
            "JMdict & KANJIDIC2 (EDRDG, CC BY-SA 4.0) · Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"
        case .zh:
            "CC-CEDICT (CC BY-SA 4.0) · Kaikki/Wiktionary (CC BY-SA 4.0) · FrequencyWords (MIT)"
        }
    }

    public var defaultPackFileName: String {
        switch self {
        case .ar: "arabic-grammar-msa-v1.sqlite"
        case .en: "english-grammar-v1.sqlite"
        case .es: "spanish-grammar-v1.sqlite"
        case .fr: "french-grammar-v1.sqlite"
        case .pt: "portuguese-grammar-v1.sqlite"
        case .it: "italian-grammar-v1.sqlite"
        case .de: "german-grammar-v1.sqlite"
        case .ru: "russian-grammar-v1.sqlite"
        case .tr: "turkish-grammar-v1.sqlite"
        case .he: "hebrew-grammar-v1.sqlite"
        case .fa: "persian-grammar-v1.sqlite"
        case .hi: "hindi-grammar-v1.sqlite"
        case .ur: "urdu-grammar-v1.sqlite"
        case .ja: "japanese-grammar-v1.sqlite"
        case .ko: "korean-grammar-v1.sqlite"
        case .zh: "chinese-grammar-v1.sqlite"
        case .nl: "dutch-grammar-v1.sqlite"
        case .pl: "polish-grammar-v1.sqlite"
        case .uk: "ukrainian-grammar-v1.sqlite"
        case .sv: "swedish-grammar-v1.sqlite"
        case .el: "greek-grammar-v1.sqlite"
        case .cs: "czech-grammar-v1.sqlite"
        case .ro: "romanian-grammar-v1.sqlite"
        case .ca: "catalan-grammar-v1.sqlite"
        case .da: "danish-grammar-v1.sqlite"
        case .nb: "norwegian-grammar-v1.sqlite"
        case .sk: "slovak-grammar-v1.sqlite"
        case .hr: "croatian-grammar-v1.sqlite"
        case .sr: "serbian-grammar-v1.sqlite"
        case .bg: "bulgarian-grammar-v1.sqlite"
        case .sl: "slovenian-grammar-v1.sqlite"
        case .`is`: "icelandic-grammar-v1.sqlite"
        case .sq: "albanian-grammar-v1.sqlite"
        case .fi: "finnish-grammar-v1.sqlite"
        case .hu: "hungarian-grammar-v1.sqlite"
        case .et: "estonian-grammar-v1.sqlite"
        case .lt: "lithuanian-grammar-v1.sqlite"
        case .lv: "latvian-grammar-v1.sqlite"
        case .sw: "swahili-grammar-v1.sqlite"
        case .id: "indonesian-grammar-v1.sqlite"
        case .ms: "malay-grammar-v1.sqlite"
        case .vi: "vietnamese-grammar-v1.sqlite"
        case .tl: "tagalog-grammar-v1.sqlite"
        case .af: "afrikaans-grammar-v1.sqlite"
        case .az: "azerbaijani-grammar-v1.sqlite"
        case .eu: "basque-grammar-v1.sqlite"
        case .be: "belarusian-grammar-v1.sqlite"
        case .bs: "bosnian-grammar-v1.sqlite"
        case .mk: "macedonian-grammar-v1.sqlite"
        case .gl: "galician-grammar-v1.sqlite"
        case .ga: "irish-grammar-v1.sqlite"
        case .cy: "welsh-grammar-v1.sqlite"
        case .th: "thai-grammar-v1.sqlite"
        case .bn: "bengali-grammar-v1.sqlite"
        case .ta: "tamil-grammar-v1.sqlite"
        case .te: "telugu-grammar-v1.sqlite"
        case .mr: "marathi-grammar-v1.sqlite"
        case .gu: "gujarati-grammar-v1.sqlite"
        case .kn: "kannada-grammar-v1.sqlite"
        case .ml: "malayalam-grammar-v1.sqlite"
        case .ka: "georgian-grammar-v1.sqlite"
        case .ug: "uyghur-grammar-v1.sqlite"
        case .eo: "esperanto-grammar-v1.sqlite"
        case .ht: "haitian-creole-grammar-v1.sqlite"
        case .mt: "maltese-grammar-v1.sqlite"
        }
    }
}

public enum GrammarZoomLevel: Int, Codable, Sendable, Comparable {
    case resting = 0
    case inlineGloss = 1
    case fullSheet = 2

    public static func < (lhs: GrammarZoomLevel, rhs: GrammarZoomLevel) -> Bool {
        lhs.rawValue < rhs.rawValue
    }
}

public struct GrammarUpstream: Codable, Equatable, Sendable {
    public let name: String
    public let license: String
    public let attribution: String?
    public let url: String?

    public init(name: String, license: String, attribution: String? = nil, url: String? = nil) {
        self.name = name
        self.license = license
        self.attribution = attribution
        self.url = url
    }
}

public struct GrammarPackSpec: Codable, Equatable, Sendable, Identifiable {
    public var id: String { language }
    public let language: String
    public let variety: String?
    public let dbSchema: String
    public let runtimeData: String
    public let path: String
    public let bytes: Int64
    public let sha256: String
    public let gzipBytes: Int64
    public let gzipSha256: String
    public let license: String
    public let zeroGplLgplNc: Bool
    public let upstreams: [GrammarUpstream]

    enum CodingKeys: String, CodingKey {
        case language
        case variety
        case dbSchema = "db_schema"
        case runtimeData = "runtime_data"
        case path
        case bytes
        case sha256
        case gzipBytes = "gzip_bytes"
        case gzipSha256 = "gzip_sha256"
        case license
        case zeroGplLgplNc = "zero_gpl_lgpl_nc"
        case upstreams
    }

    public init(
        language: String,
        variety: String? = nil,
        dbSchema: String,
        runtimeData: String,
        path: String,
        bytes: Int64,
        sha256: String,
        gzipBytes: Int64,
        gzipSha256: String,
        license: String,
        zeroGplLgplNc: Bool,
        upstreams: [GrammarUpstream]
    ) {
        self.language = language
        self.variety = variety
        self.dbSchema = dbSchema
        self.runtimeData = runtimeData
        self.path = path
        self.bytes = bytes
        self.sha256 = sha256
        self.gzipBytes = gzipBytes
        self.gzipSha256 = gzipSha256
        self.license = license
        self.zeroGplLgplNc = zeroGplLgplNc
        self.upstreams = upstreams
    }
}

public struct GrammarCatalog: Codable, Equatable, Sendable {
    public let schema: String
    public let generatedAt: String
    public let packCount: Int
    public let totalGzipBytes: Int64
    public let totalRawBytes: Int64
    public let packs: [GrammarPackSpec]

    public init(
        schema: String,
        generatedAt: String,
        packCount: Int,
        totalGzipBytes: Int64,
        totalRawBytes: Int64,
        packs: [GrammarPackSpec]
    ) {
        self.schema = schema
        self.generatedAt = generatedAt
        self.packCount = packCount
        self.totalGzipBytes = totalGzipBytes
        self.totalRawBytes = totalRawBytes
        self.packs = packs
    }

    enum CodingKeys: String, CodingKey {
        case schema
        case generatedAt = "generated_at"
        case packCount = "pack_count"
        case totalGzipBytes = "total_gzip_bytes"
        case totalRawBytes = "total_raw_bytes"
        case packs
    }

    public func pack(for language: String) -> GrammarPackSpec? {
        guard let resolved = GrammarLanguage.resolve(language) else { return nil }
        return packs.first { $0.language == resolved.rawValue }
    }
}

public enum GrammarError: Error, Equatable, Sendable {
    case unsupportedLanguage(String)
    case invalidCatalog(String)
    case databaseOpenFailed(path: String, code: Int32)
    case databaseQueryFailed(code: Int32)
    case invalidGzipStream
    case sizeExceeded(actual: Int64, maxBytes: Int64)
}

public enum GrammarCatalogParser {
    public static let expectedSchema = "vipi-grammar-cdn-catalog-1"
    public static let defaultCdnBaseURL = "https://voices.mambovipi.app/"
    public static let defaultCatalogPath = "grammar-v1/catalog-v1.json"
    public static let maxCatalogBytes: Int64 = 256 * 1024
    public static let maxRawPackBytes: Int64 = 128 * 1024 * 1024

    public static func parse(_ data: Data) throws -> GrammarCatalog {
        guard Int64(data.count) <= maxCatalogBytes else {
            throw GrammarError.sizeExceeded(actual: Int64(data.count), maxBytes: maxCatalogBytes)
        }
        let catalog: GrammarCatalog
        do {
            catalog = try JSONDecoder().decode(GrammarCatalog.self, from: data)
        } catch {
            throw GrammarError.invalidCatalog("Failed to decode grammar catalog: \(error.localizedDescription)")
        }
        guard catalog.schema == expectedSchema else {
            throw GrammarError.invalidCatalog("Unexpected schema '\(catalog.schema)'")
        }
        guard !catalog.packs.isEmpty else {
            throw GrammarError.invalidCatalog("Catalog contains no packs")
        }
        var seen = Set<String>()
        for pack in catalog.packs {
            guard GrammarLanguage.supportedCodes.contains(pack.language) else {
                throw GrammarError.invalidCatalog("Unknown language '\(pack.language)'")
            }
            guard seen.insert(pack.language).inserted else {
                throw GrammarError.invalidCatalog("Duplicate language '\(pack.language)'")
            }
            guard pack.zeroGplLgplNc else {
                throw GrammarError.invalidCatalog("Pack '\(pack.language)' violates license gate")
            }
            guard isSafeRelativePath(pack.path), isSafeFileName(pack.runtimeData) else {
                throw GrammarError.invalidCatalog("Unsafe path in pack '\(pack.language)'")
            }
            guard pack.bytes > 0, pack.bytes <= maxRawPackBytes,
                pack.gzipBytes > 0, pack.gzipBytes <= pack.bytes,
                isHexSHA256(pack.sha256), isHexSHA256(pack.gzipSha256)
            else {
                throw GrammarError.invalidCatalog("Invalid size or SHA-256 in pack '\(pack.language)'")
            }
        }
        return catalog
    }

    private static func isSafeRelativePath(_ path: String) -> Bool {
        guard !path.isEmpty, !path.hasPrefix("/"),
            !path.contains(".."), !path.contains("//"),
            !path.contains("?"), !path.contains("#"),
            !path.contains("\\"), !path.contains("://")
        else { return false }
        return path.hasSuffix(".sqlite.gz")
    }

    private static func isSafeFileName(_ name: String) -> Bool {
        guard !name.isEmpty, !name.contains("/"), !name.contains("\\"),
            !name.contains(".."), name.hasSuffix(".sqlite")
        else { return false }
        return true
    }

    private static func isHexSHA256(_ value: String) -> Bool {
        guard value.count == 64 else { return false }
        return value.utf8.allSatisfy { byte in
            (byte >= 0x30 && byte <= 0x39)
                || (byte >= 0x61 && byte <= 0x66)
                || (byte >= 0x41 && byte <= 0x46)
        }
    }
}

// MARK: - Universal Grammar & Concept-Graph Models

public struct CrossLangRow: Codable, Equatable, Sendable {
    public let lang: String
    public let form: String
    public let gloss: String
    public let note: String

    public init(lang: String, form: String, gloss: String, note: String) {
        self.lang = lang
        self.form = form
        self.gloss = gloss
        self.note = note
    }
}

public struct CharBreakdown: Codable, Equatable, Sendable {
    public let ch: String
    public let reading: String
    public let meaning: String
    public let radical: String
    public let strokes: Int
    public let grade: String
    public let readingAlt: String

    public init(
        ch: String,
        reading: String,
        meaning: String,
        radical: String = "",
        strokes: Int = 0,
        grade: String = "",
        readingAlt: String = ""
    ) {
        self.ch = ch
        self.reading = reading
        self.meaning = meaning
        self.radical = radical
        self.strokes = strokes
        self.grade = grade
        self.readingAlt = readingAlt
    }
}

public struct MorphemePiece: Codable, Equatable, Sendable {
    public let form: String
    public let gloss: String
    public let role: String

    public init(form: String, gloss: String, role: String) {
        self.form = form
        self.gloss = gloss
        self.role = role
    }
}

public struct ConceptEdge: Codable, Equatable, Sendable {
    public let rel: String
    public let to: String

    public init(rel: String, to: String) {
        self.rel = rel
        self.to = to
    }
}

public struct ConceptNode: Codable, Equatable, Sendable, Identifiable {
    public var id: String { conceptId }
    public let conceptId: String
    public let lang: String
    public let title: String
    public let localTerm: String
    public let level: Int
    public let plainDef: String
    public let example: String
    public let extraNote: String
    public let edges: [ConceptEdge]

    public init(
        conceptId: String,
        lang: String,
        title: String,
        localTerm: String,
        level: Int,
        plainDef: String,
        example: String,
        extraNote: String,
        edges: [ConceptEdge]
    ) {
        self.conceptId = conceptId
        self.lang = lang
        self.title = title
        self.localTerm = localTerm
        self.level = level
        self.plainDef = plainDef
        self.example = example
        self.extraNote = extraNote
        self.edges = edges
    }
}

public struct RootSibling: Codable, Equatable, Sendable {
    public let lemma: String
    public let pos: String
    public let gloss: String

    public init(lemma: String, pos: String, gloss: String) {
        self.lemma = lemma
        self.pos = pos
        self.gloss = gloss
    }
}

public struct UniversalCard: Codable, Equatable, Sendable, Identifiable {
    public var id: String { cardId }
    public let cardId: String
    public let category: String
    public let code: String
    public let localForm: String
    public let title: String
    public let explanation: String
    public let example: String

    public init(
        cardId: String,
        category: String,
        code: String,
        localForm: String,
        title: String,
        explanation: String,
        example: String
    ) {
        self.cardId = cardId
        self.category = category
        self.code = code
        self.localForm = localForm
        self.title = title
        self.explanation = explanation
        self.example = example
    }
}

public struct UniversalEntry: Codable, Equatable, Sendable {
    public let surface: String
    public let reading: String
    public let shortGloss: String
    public let senses: [String]
    public let lemma: String
    public let pos: String
    public let subpos: String
    public let morphemes: [MorphemePiece]
    public let features: [String: String]
    public let paradigm: [String: String]
    public let chars: [CharBreakdown]
    public let extraNote: String
    public let cards: [UniversalCard]
    public let conceptIds: [String]
    public let root: String
    public let rootSiblings: [RootSibling]
    public let altReadings: [UniversalEntry]
    public let sunMoonNote: String
    public let dialectTag: String
    public let wiktVerbInfo: String
    public let wiktUsageNotes: String
    public let wiktExample: String
    public let wiktEtymology: String
    public let plurals: String
    public let registerTag: String

    public init(
        surface: String,
        reading: String,
        shortGloss: String,
        senses: [String],
        lemma: String,
        pos: String,
        subpos: String,
        morphemes: [MorphemePiece],
        features: [String: String],
        paradigm: [String: String],
        chars: [CharBreakdown],
        extraNote: String,
        cards: [UniversalCard],
        conceptIds: [String],
        root: String = "",
        rootSiblings: [RootSibling] = [],
        altReadings: [UniversalEntry] = [],
        sunMoonNote: String = "",
        dialectTag: String = "",
        wiktVerbInfo: String = "",
        wiktUsageNotes: String = "",
        wiktExample: String = "",
        wiktEtymology: String = "",
        plurals: String = "",
        registerTag: String = ""
    ) {
        self.surface = surface
        self.reading = reading
        self.shortGloss = shortGloss
        self.senses = senses
        self.lemma = lemma
        self.pos = pos
        self.subpos = subpos
        self.morphemes = morphemes
        self.features = features
        self.paradigm = paradigm
        self.chars = chars
        self.extraNote = extraNote
        self.cards = cards
        self.conceptIds = conceptIds
        self.root = root
        self.rootSiblings = rootSiblings
        self.altReadings = altReadings
        self.sunMoonNote = sunMoonNote
        self.dialectTag = dialectTag
        self.wiktVerbInfo = wiktVerbInfo
        self.wiktUsageNotes = wiktUsageNotes
        self.wiktExample = wiktExample
        self.wiktEtymology = wiktEtymology
        self.plurals = plurals
        self.registerTag = registerTag
    }
}

public struct UniversalToken: Codable, Equatable, Sendable {
    public let kind: String
    public let raw: String
    public let startUtf16: Int
    public let endUtf16: Int
    public let resolved: Bool
    public let chatNotes: [String]
    public let primary: UniversalEntry?

    public init(
        kind: String,
        raw: String,
        startUtf16: Int,
        endUtf16: Int,
        resolved: Bool = false,
        chatNotes: [String] = [],
        primary: UniversalEntry? = nil
    ) {
        self.kind = kind
        self.raw = raw
        self.startUtf16 = startUtf16
        self.endUtf16 = endUtf16
        self.resolved = resolved
        self.chatNotes = chatNotes
        self.primary = primary
    }
}

public struct ClauseBracket: Codable, Equatable, Sendable, Identifiable {
    public var id: String { "\(type):\(startIdx):\(endIdx):\(surface)" }
    public let type: String
    public let shortLabel: String
    public let label: String
    public let surface: String
    public let explanation: String
    public let startIdx: Int
    public let endIdx: Int

    public init(
        type: String,
        shortLabel: String,
        label: String,
        surface: String,
        explanation: String,
        startIdx: Int = -1,
        endIdx: Int = -1
    ) {
        self.type = type
        self.shortLabel = shortLabel
        self.label = label
        self.surface = surface
        self.explanation = explanation
        self.startIdx = startIdx
        self.endIdx = endIdx
    }

    public func coversToken(_ index: Int) -> Bool {
        if startIdx >= 0 && index == startIdx { return true }
        if endIdx >= 0 && index == endIdx { return true }
        return false
    }
}

public typealias UniversalConstruction = ClauseBracket

public struct UniversalPhrase: Codable, Equatable, Sendable, Identifiable {
    public var id: String { phraseId }
    public let phraseId: String
    public let displayForm: String
    public let meaning: String
    public let explanation: String

    public init(phraseId: String, displayForm: String, meaning: String, explanation: String) {
        self.phraseId = phraseId
        self.displayForm = displayForm
        self.meaning = meaning
        self.explanation = explanation
    }
}

public struct UniversalRegisterFlag: Codable, Equatable, Sendable {
    public let surface: String
    public let variety: String
    public let localForm: String
    public let stdEquiv: String
    public let note: String

    public init(surface: String, variety: String, localForm: String, stdEquiv: String, note: String) {
        self.surface = surface
        self.variety = variety
        self.localForm = localForm
        self.stdEquiv = stdEquiv
        self.note = note
    }
}

public struct UniversalMessage: Codable, Equatable, Sendable {
    public let lang: String
    public let isRtl: Bool
    public let input: String
    public let registerStatus: String
    public let registerFlags: [UniversalRegisterFlag]
    public let phrases: [UniversalPhrase]
    public let constructions: [ClauseBracket]
    public let conceptOccurrences: [String: [Int]]
    public let tokens: [UniversalToken]

    public init(
        lang: String,
        isRtl: Bool,
        input: String,
        registerStatus: String,
        registerFlags: [UniversalRegisterFlag],
        phrases: [UniversalPhrase],
        constructions: [ClauseBracket],
        conceptOccurrences: [String: [Int]],
        tokens: [UniversalToken]
    ) {
        self.lang = lang
        self.isRtl = isRtl
        self.input = input
        self.registerStatus = registerStatus
        self.registerFlags = registerFlags
        self.phrases = phrases
        self.constructions = constructions
        self.conceptOccurrences = conceptOccurrences
        self.tokens = tokens
    }
}

// MARK: - Shared Pure Text Helpers

enum GrammarTextHelpers {
    static let conceptLinkRegex = try! NSRegularExpression(pattern: #"\[\[([a-z]+:[a-z0-9_]+)\|([^\]]+)\]\]"#)
    static let protectedRegex = try! NSRegularExpression(
        pattern:
            #"https?://\S+|www\.\S+|[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}|@[A-Za-z0-9_.\-]+|#[A-Za-z0-9_]+|`[^`]+`"#
    )

    static let posToConcept: [String: String] = [
        "noun": "core:noun", "propn": "core:noun", "verb": "core:verb",
        "adj": "core:adjective", "adv": "core:adverb", "pron": "core:pronoun",
        "prep": "core:preposition", "conj": "core:conjunction", "part": "core:particle",
        "classifier": "core:classifier", "counter": "core:classifier", "det": "core:definite",
        "aux": "core:verb"
    ]

    static func splitProtected(_ text: String) -> [(isProtected: Bool, segment: String, startUtf16: Int)] {
        let ns = text as NSString
        let total = ns.length
        guard total > 0 else { return [] }
        let matches = protectedRegex.matches(in: text, range: NSRange(location: 0, length: total))
        if matches.isEmpty { return [(false, text, 0)] }
        var out: [(Bool, String, Int)] = []
        var pos = 0
        for match in matches {
            let r = match.range
            if r.location > pos {
                out.append((false, ns.substring(with: NSRange(location: pos, length: r.location - pos)), pos))
            }
            out.append((true, ns.substring(with: r), r.location))
            pos = NSMaxRange(r)
        }
        if pos < total {
            out.append((false, ns.substring(with: NSRange(location: pos, length: total - pos)), pos))
        }
        return out
    }

    static func extractConceptLinks(in text: String) -> [String] {
        let ns = text as NSString
        guard ns.length > 0 else { return [] }
        let matches = conceptLinkRegex.matches(in: text, range: NSRange(location: 0, length: ns.length))
        return matches.compactMap { match in
            guard match.numberOfRanges >= 2 else { return nil }
            let r = match.range(at: 1)
            return r.location != NSNotFound ? ns.substring(with: r) : nil
        }
    }

    static func collectConcepts(
        pos: String,
        cards: [UniversalCard],
        concepts: [String: ConceptNode],
        extra: [String] = []
    ) -> [String] {
        var ids: [String] = []
        var seen = Set<String>()
        func appendIfKnown(_ cid: String) {
            if concepts[cid] != nil && seen.insert(cid).inserted {
                ids.append(cid)
            }
        }
        if let mapped = posToConcept[pos] { appendIfKnown(mapped) }
        for cid in extra { appendIfKnown(cid) }
        for card in cards {
            for cid in extractConceptLinks(in: card.explanation) {
                appendIfKnown(cid)
            }
        }
        return ids
    }

    static func buildConceptOccurrences(_ tokens: [UniversalToken]) -> [String: [Int]] {
        var occ: [String: [Int]] = [:]
        for (idx, token) in tokens.enumerated() {
            guard let cids = token.primary?.conceptIds else { continue }
            for cid in cids {
                occ[cid, default: []].append(idx)
            }
        }
        return occ
    }

    static func jsonDict(_ raw: String) -> [String: Any] {
        guard raw.hasPrefix("{"),
            let data = raw.data(using: .utf8),
            let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return [:] }
        return obj
    }

    static func jsonString(_ dict: [String: Any], key: String) -> String {
        dict[key] as? String ?? ""
    }

    static func matchesEntire(_ string: String, regex: NSRegularExpression) -> Bool {
        let len = (string as NSString).length
        guard len > 0 else { return false }
        let match = regex.firstMatch(in: string, range: NSRange(location: 0, length: len))
        return match?.range.location == 0 && match?.range.length == len
    }

    static func utf16Substrings(_ text: String, regex: NSRegularExpression) -> [(value: String, startUtf16: Int)] {
        let ns = text as NSString
        guard ns.length > 0 else { return [] }
        return regex.matches(in: text, range: NSRange(location: 0, length: ns.length)).map { m in
            (ns.substring(with: m.range), m.range.location)
        }
    }

    static func utf16Slice(_ ns: NSString, location: Int, length: Int) -> String {
        guard location >= 0, length >= 0, location + length <= ns.length else { return "" }
        return ns.substring(with: NSRange(location: location, length: length))
    }

    static func splitPipe(_ text: String, limit: Int = 3) -> [String] {
        let parts = text.components(separatedBy: " | ")
        return Array(parts.prefix(limit))
    }

    static func isBlank(_ text: String) -> Bool {
        text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }
}

/// Public helper for extracting `[[concept_id|label]]` segments in UI prose renderers.
public enum GrammarProsePart: Equatable, Sendable {
    case text(String)
    case link(conceptId: String, label: String)
}

public func parseGrammarProse(_ text: String) -> [GrammarProsePart] {
    let ns = text as NSString
    let total = ns.length
    guard total > 0 else { return [] }
    let matches = GrammarTextHelpers.conceptLinkRegex.matches(
        in: text, range: NSRange(location: 0, length: total)
    )
    if matches.isEmpty { return [.text(text)] }
    var out: [GrammarProsePart] = []
    var pos = 0
    for match in matches {
        let full = match.range
        if full.location > pos {
            out.append(.text(ns.substring(with: NSRange(location: pos, length: full.location - pos))))
        }
        let cid = ns.substring(with: match.range(at: 1))
        let label = ns.substring(with: match.range(at: 2))
        out.append(.link(conceptId: cid, label: label))
        pos = NSMaxRange(full)
    }
    if pos < total {
        out.append(.text(ns.substring(with: NSRange(location: pos, length: total - pos))))
    }
    return out
}

/// Inline typography span parsed from offline grammar card / concept prose
/// (`**bold**`, `*italic*`, `***bold-italic***`, `` `code` ``, and `[[concept_id|label]]`).
public enum GrammarInlineSpan: Equatable, Sendable {
    case plain(String)
    case bold(String)
    case italic(String)
    case boldItalic(String)
    case code(String)
    case conceptLink(conceptId: String, label: String)
}

/// Lossless custom URL codec for inline `[[concept_id|label]]` taps inside SwiftUI `AttributedString`.
public enum GrammarConceptURL {
    public static let scheme = "vipi-concept"

    public static func makeURL(conceptId: String) -> URL? {
        let trimmed = conceptId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
            trimmed.unicodeScalars.allSatisfy({
                let v = $0.value
                return (v >= 0x30 && v <= 0x39)
                    || (v >= 0x61 && v <= 0x7A)
                    || (v >= 0x41 && v <= 0x5A)
                    || v == 0x3A || v == 0x5F || v == 0x2D
            })
        else { return nil }
        var components = URLComponents()
        components.scheme = scheme
        components.host = ""
        components.path = "/" + trimmed
        return components.url
    }

    public static func parseConceptID(from url: URL) -> String? {
        guard url.scheme?.lowercased() == scheme else { return nil }
        let raw = url.path.trimmingCharacters(in: CharacterSet(charactersIn: "/"))
        guard !raw.isEmpty else { return nil }
        return raw
    }
}

public func parseGrammarInlineMarkdown(_ text: String) -> [GrammarInlineSpan] {
    guard !text.isEmpty else { return [] }
    var spans: [GrammarInlineSpan] = []
    for part in parseGrammarProse(text) {
        switch part {
        case .link(let cid, let label):
            let cleanLabel = stripInlineAsterisks(label)
            spans.append(.conceptLink(conceptId: cid, label: cleanLabel.isEmpty ? label : cleanLabel))
        case .text(let chunk):
            appendMarkdownSpans(from: chunk, into: &spans)
        }
    }
    return spans
}

private func stripInlineAsterisks(_ label: String) -> String {
    var result = ""
    for span in parsePlainChunkMarkdown(label) {
        switch span {
        case .plain(let s), .bold(let s), .italic(let s), .boldItalic(let s), .code(let s):
            result.append(s)
        case .conceptLink(_, let s):
            result.append(s)
        }
    }
    return result
}

private func appendMarkdownSpans(from chunk: String, into out: inout [GrammarInlineSpan]) {
    for span in parsePlainChunkMarkdown(chunk) {
        if case .plain(let text) = span, case .plain(let prev)? = out.last {
            out[out.count - 1] = .plain(prev + text)
        } else {
            out.append(span)
        }
    }
}

private func parsePlainChunkMarkdown(_ chunk: String) -> [GrammarInlineSpan] {
    let chars = Array(chunk)
    let n = chars.count
    var out: [GrammarInlineSpan] = []
    var plain = ""
    var i = 0

    func flushPlain() {
        if !plain.isEmpty {
            out.append(.plain(plain))
            plain.removeAll(keepingCapacity: true)
        }
    }

    while i < n {
        if chars[i] == "`", let close = findClosingDelimiter(chars, from: i + 1, delimiter: ["`"]) {
            if close > i + 1 {
                flushPlain()
                out.append(.code(String(chars[(i + 1)..<close])))
                i = close + 1
                continue
            }
        }
        if i + 2 < n && chars[i] == "*" && chars[i + 1] == "*" && chars[i + 2] == "*",
            let close = findClosingDelimiter(chars, from: i + 3, delimiter: ["*", "*", "*"]),
            close > i + 3
        {
            flushPlain()
            out.append(.boldItalic(String(chars[(i + 3)..<close])))
            i = close + 3
            continue
        }
        if i + 1 < n && chars[i] == "*" && chars[i + 1] == "*",
            let close = findClosingDelimiter(chars, from: i + 2, delimiter: ["*", "*"]),
            close > i + 2
        {
            flushPlain()
            out.append(.bold(String(chars[(i + 2)..<close])))
            i = close + 2
            continue
        }
        if chars[i] == "*",
            i + 1 < n && !chars[i + 1].isWhitespace && chars[i + 1] != "*",
            let close = findSingleItalicClosing(chars, from: i + 1),
            close > i + 1
        {
            flushPlain()
            out.append(.italic(String(chars[(i + 1)..<close])))
            i = close + 1
            continue
        }
        plain.append(chars[i])
        i += 1
    }
    flushPlain()
    return out
}

private func findClosingDelimiter(_ chars: [Character], from start: Int, delimiter: [Character]) -> Int? {
    let dLen = delimiter.count
    guard dLen > 0, start + dLen <= chars.count else { return nil }
    var idx = start
    while idx + dLen <= chars.count {
        if chars[idx] == "\n" { return nil }
        var matched = true
        for k in 0..<dLen where chars[idx + k] != delimiter[k] {
            matched = false
            break
        }
        if matched { return idx }
        idx += 1
    }
    return nil
}

private func findSingleItalicClosing(_ chars: [Character], from start: Int) -> Int? {
    var idx = start
    while idx < chars.count {
        if chars[idx] == "\n" { return nil }
        if chars[idx] == "*" {
            let nextIsStar = (idx + 1 < chars.count && chars[idx + 1] == "*")
            let prevIsSpace = (idx > start && chars[idx - 1].isWhitespace)
            if !nextIsStar && !prevIsSpace {
                return idx
            }
            if nextIsStar {
                idx += 2
                continue
            }
        }
        idx += 1
    }
    return nil
}
