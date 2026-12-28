import Foundation
import SQLite3
import XCTest
import zlib

@testable import VipiCore

final class GrammarVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private static let packFiles: [(lang: String, vectorFile: String, packFile: String)] = [
        ("ar", "arabic-grammar-vectors-v1.json", "arabic-grammar-msa-v1.sqlite"),
        ("de", "de-grammar-vectors-v1.json", "german-grammar-v1.sqlite"),
        ("es", "es-grammar-vectors-v1.json", "spanish-grammar-v1.sqlite"),
        ("fr", "french-grammar-vectors-v1.json", "french-grammar-v1.sqlite"),
        ("ja", "ja-grammar-vectors-v1.json", "japanese-grammar-v1.sqlite"),
        ("ko", "ko-grammar-vectors-v1.json", "korean-grammar-v1.sqlite"),
        ("pt", "portuguese-grammar-vectors-v1.json", "portuguese-grammar-v1.sqlite"),
        ("ru", "ru-grammar-vectors-v1.json", "russian-grammar-v1.sqlite"),
        ("tr", "tr-grammar-vectors-v1.json", "turkish-grammar-v1.sqlite"),
        ("zh", "zh-grammar-vectors-v1.json", "chinese-grammar-v1.sqlite")
    ]

    private static func gzipCompress(_ payload: Data) throws -> Data {
        var stream = z_stream()
        let initCode = deflateInit2_(
            &stream,
            Z_DEFAULT_COMPRESSION,
            Z_DEFLATED,
            16 + MAX_WBITS,
            8,
            Z_DEFAULT_STRATEGY,
            ZLIB_VERSION,
            Int32(MemoryLayout<z_stream>.size)
        )
        guard initCode == Z_OK else { throw GrammarError.invalidGzipStream }
        defer { deflateEnd(&stream) }

        var output = Data()
        let chunkSize = 16_384
        var outBuf = [UInt8](repeating: 0, count: chunkSize)
        try payload.withUnsafeBytes { rawIn in
            stream.next_in = UnsafeMutablePointer(mutating: rawIn.bindMemory(to: Bytef.self).baseAddress)
            stream.avail_in = uInt(payload.count)
            var status: Int32 = Z_OK
            while status != Z_STREAM_END {
                let produced: Int = outBuf.withUnsafeMutableBytes { rawOut in
                    stream.next_out = rawOut.bindMemory(to: Bytef.self).baseAddress
                    stream.avail_out = uInt(chunkSize)
                    status = deflate(&stream, Z_FINISH)
                    return chunkSize - Int(stream.avail_out)
                }
                guard status == Z_OK || status == Z_STREAM_END else {
                    throw GrammarError.invalidGzipStream
                }
                if produced > 0 {
                    output.append(contentsOf: outBuf[0..<produced])
                }
            }
        }
        return output
    }

    private static func createMinimalV2GrammarDatabase(
        at dbURL: URL,
        lexiconEntries: [(surf: String, reading: String, pos: String, lemma: String, gloss: String)]
    ) throws {
        var db: OpaquePointer?
        guard sqlite3_open(dbURL.path, &db) == SQLITE_OK, let handle = db else {
            if let db { sqlite3_close(db) }
            throw GrammarError.databaseOpenFailed(path: dbURL.path, code: -1)
        }
        defer { sqlite3_close(handle) }
        let schemaSQL = """
            CREATE TABLE concepts (
                concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT,
                level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT
            );
            CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT);
            CREATE TABLE concept_cross_lang (
                concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT
            );
            CREATE TABLE grammar_cards (
                card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT,
                title TEXT, explanation TEXT, example TEXT
            );
            CREATE TABLE chat_phrases (
                phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT
            );
            CREATE TABLE register_markers (
                marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT
            );
            CREATE TABLE morph_rules (kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER);
            CREATE TABLE lexicon (
                surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT,
                lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT,
                example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER,
                is_colloquial INTEGER NOT NULL DEFAULT 0,
                usage_notes TEXT NOT NULL DEFAULT ''
            );
            CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT);
            CREATE TABLE char_info (
                ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT,
                radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT
            );
            INSERT INTO grammar_cards VALUES (
                'ja:p:de', 'particle', 'で', 'で', 'Particle で', 'Location of action', ''
            );
            INSERT INTO grammar_cards VALUES (
                'ja:p:ni', 'particle', 'に', 'に', 'Particle に', 'Destination', ''
            );
            """
        guard sqlite3_exec(handle, schemaSQL, nil, nil, nil) == SQLITE_OK else {
            throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
        }
        var stmt: OpaquePointer?
        let insertSQL = "INSERT INTO lexicon VALUES (?, ?, ?, ?, '', ?, ?, ?, '', '', '', '{}', 10, 0, '')"
        guard sqlite3_prepare_v2(handle, insertSQL, -1, &stmt, nil) == SQLITE_OK, let ins = stmt else {
            throw GrammarError.databaseQueryFailed(code: -1)
        }
        defer { sqlite3_finalize(ins) }
        let transient = unsafeBitCast(-1, to: sqlite3_destructor_type.self)
        for row in lexiconEntries {
            sqlite3_reset(ins)
            sqlite3_bind_text(ins, 1, row.surf, -1, transient)
            sqlite3_bind_text(ins, 2, row.surf, -1, transient)
            sqlite3_bind_text(ins, 3, row.reading, -1, transient)
            sqlite3_bind_text(ins, 4, row.pos, -1, transient)
            sqlite3_bind_text(ins, 5, row.lemma, -1, transient)
            sqlite3_bind_text(ins, 6, row.gloss, -1, transient)
            sqlite3_bind_text(ins, 7, row.gloss, -1, transient)
            guard sqlite3_step(ins) == SQLITE_DONE else {
                throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
            }
        }
    }

    func testBundledCatalogParsesAndEnforcesSecurityGates() throws {
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let data = try Data(contentsOf: catalogURL)
        let catalog = try GrammarCatalogParser.parse(data)
        XCTAssertEqual(catalog.schema, "vipi-grammar-cdn-catalog-1")
        XCTAssertEqual(catalog.packCount, 65)
        XCTAssertEqual(catalog.packs.count, 65)
        for lang in GrammarLanguage.allCases {
            let pack = try XCTUnwrap(catalog.pack(for: lang.rawValue), "Missing pack for \(lang.rawValue)")
            XCTAssertTrue(pack.zeroGplLgplNc)
            XCTAssertEqual(pack.sha256.count, 64)
            XCTAssertEqual(pack.gzipSha256.count, 64)
            XCTAssertGreaterThan(pack.bytes, pack.gzipBytes)
            XCTAssertTrue(pack.path.hasSuffix(".sqlite.gz"))
            XCTAssertFalse(pack.path.contains(".."))
        }

        let badSchema = String(decoding: data, as: UTF8.self)
            .replacingOccurrences(of: "vipi-grammar-cdn-catalog-1", with: "vipi-grammar-bad-0")
        XCTAssertThrowsError(try GrammarCatalogParser.parse(Data(badSchema.utf8)))

        let traversal = String(decoding: data, as: UTF8.self)
            .replacingOccurrences(of: "grammar-v1/ar/", with: "../escape/")
        XCTAssertThrowsError(try GrammarCatalogParser.parse(Data(traversal.utf8)))
    }

    func testNormalizersInlineMarkdownAndConceptURLs() {
        XCTAssertEqual(GrammarLanguage.resolve("ar-EG"), .ar)
        XCTAssertEqual(GrammarLanguage.resolve("zh_Hans"), .zh)
        XCTAssertEqual(GrammarLanguage.resolve("JA-jp"), .ja)
        XCTAssertEqual(GrammarLanguage.resolve("fr-FR"), .fr)
        XCTAssertEqual(GrammarLanguage.resolve("pt-BR"), .pt)
        XCTAssertEqual(GrammarLanguage.resolve("iw-IL"), .he)
        XCTAssertEqual(GrammarLanguage.resolve("fa-IR"), .fa)
        XCTAssertEqual(GrammarLanguage.resolve("hi-IN"), .hi)
        XCTAssertEqual(GrammarLanguage.resolve("ur-PK"), .ur)
        XCTAssertEqual(GrammarLanguage.resolve("no"), .nb)
        XCTAssertEqual(GrammarLanguage.resolve("nb-NO"), .nb)
        XCTAssertEqual(GrammarLanguage.resolve("uk-UA"), .uk)
        XCTAssertEqual(GrammarLanguage.resolve("el-GR"), .el)
        XCTAssertEqual(GrammarLanguage.resolve("sr-RS"), .sr)
        XCTAssertEqual(GrammarLanguage.resolve("th-TH"), .th)
        XCTAssertEqual(GrammarLanguage.resolve("bn-BD"), .bn)
        XCTAssertEqual(GrammarLanguage.resolve("ta-IN"), .ta)
        XCTAssertEqual(GrammarLanguage.resolve("te-IN"), .te)
        XCTAssertEqual(GrammarLanguage.resolve("mr-IN"), .mr)
        XCTAssertEqual(GrammarLanguage.resolve("gu-IN"), .gu)
        XCTAssertEqual(GrammarLanguage.resolve("kn-IN"), .kn)
        XCTAssertEqual(GrammarLanguage.resolve("ml-IN"), .ml)
        XCTAssertEqual(GrammarLanguage.resolve("ka-GE"), .ka)
        XCTAssertEqual(GrammarLanguage.resolve("ug-CN"), .ug)
        XCTAssertEqual(GrammarLanguage.resolve("eo"), .eo)
        XCTAssertEqual(GrammarLanguage.resolve("ht-HT"), .ht)
        XCTAssertEqual(GrammarLanguage.resolve("mt-MT"), .mt)
        XCTAssertTrue(GrammarLanguage.ug.isRTL)
        XCTAssertFalse(GrammarLanguage.th.isRTL)
        XCTAssertEqual(GrammarLanguage.resolve("bg-BG"), .bg)
        XCTAssertEqual(GrammarLanguage.resolve("is-IS"), .`is`)
        XCTAssertEqual(GrammarLanguage.resolve("fi-FI"), .fi)
        XCTAssertEqual(GrammarLanguage.resolve("hu-HU"), .hu)
        XCTAssertEqual(GrammarLanguage.resolve("sw-KE"), .sw)
        XCTAssertEqual(GrammarLanguage.resolve("in-ID"), .id)
        XCTAssertEqual(GrammarLanguage.resolve("ms-MY"), .ms)
        XCTAssertEqual(GrammarLanguage.resolve("vi-VN"), .vi)
        XCTAssertEqual(GrammarLanguage.resolve("fil-PH"), .tl)
        XCTAssertEqual(GrammarLanguage.resolve("af-ZA"), .af)
        XCTAssertEqual(GrammarLanguage.resolve("az-AZ"), .az)
        XCTAssertEqual(GrammarLanguage.resolve("eu-ES"), .eu)
        XCTAssertEqual(GrammarLanguage.resolve("be-BY"), .be)
        XCTAssertEqual(GrammarLanguage.resolve("bs-BA"), .bs)
        XCTAssertEqual(GrammarLanguage.resolve("mk-MK"), .mk)
        XCTAssertEqual(GrammarLanguage.resolve("gl-ES"), .gl)
        XCTAssertEqual(GrammarLanguage.resolve("ga-IE"), .ga)
        XCTAssertEqual(GrammarLanguage.resolve("cy-GB"), .cy)
        XCTAssertNil(GrammarLanguage.resolve("xx"))
        XCTAssertTrue(GrammarLanguage.ar.isRTL)
        XCTAssertTrue(GrammarLanguage.he.isRTL)
        XCTAssertTrue(GrammarLanguage.fa.isRTL)
        XCTAssertTrue(GrammarLanguage.ur.isRTL)
        XCTAssertFalse(GrammarLanguage.en.isRTL)
        XCTAssertFalse(GrammarLanguage.it.isRTL)
        XCTAssertFalse(GrammarLanguage.hi.isRTL)
        XCTAssertFalse(GrammarLanguage.es.isRTL)
        XCTAssertFalse(GrammarLanguage.fr.isRTL)
        XCTAssertFalse(GrammarLanguage.pt.isRTL)

        XCTAssertEqual(ArabicGrammarNormalizer.normAr("أَرِيدُ"), "اريد")
        XCTAssertEqual(ArabicGrammarNormalizer.normAr("إِلَى"), "الي")
        XCTAssertEqual(ArabicGrammarNormalizer.normAr("مَحَطَّة"), "محطه")
        XCTAssertEqual(ArabicGrammarNormalizer.skelAr("عَلَّمَ"), "علّم")
        XCTAssertEqual(ArabicGrammarNormalizer.extractTrailingTanween("غدًا"), "\u{064B}")

        XCTAssertEqual(EsGrammarAnalyzer.foldEs("Español"), "español")
        XCTAssertEqual(EsGrammarAnalyzer.foldEs("está"), "esta")
        XCTAssertEqual(FrGrammarAnalyzer.foldFr("Cœur d’école"), "coeur d'ecole")
        XCTAssertEqual(PtGrammarAnalyzer.foldPt("Estação à manhã"), "estacao a manha")
        XCTAssertEqual(RuGrammarAnalyzer.foldRu("Ёлка\u{0301}"), "елка")
        XCTAssertEqual(TrGrammarAnalyzer.foldTr("İSTANBUL"), "istanbul")
        XCTAssertEqual(TrGrammarAnalyzer.foldTr("IŞIK"), "ışık")
        XCTAssertEqual(JaGrammarAnalyzer.kataToHira("トウキョウ"), "とうきょう")
        XCTAssertEqual(JaGrammarAnalyzer.kanaToRomaji("は", isParticle: true), "wa")
        XCTAssertEqual(KoGrammarAnalyzer.romHangul("한국어"), "hangugeo")

        let prose = parseGrammarProse("Takes [[ar:genitive|genitive case]] after [[core:preposition|preposition]].")
        XCTAssertEqual(prose.count, 5)
        XCTAssertEqual(prose[1], .link(conceptId: "ar:genitive", label: "genitive case"))

        let md = parseGrammarInlineMarkdown(
            "Marks **genitive** (*majrūr*) via [[ar:genitive|**genitive case**]] from proto *bayt-."
        )
        XCTAssertEqual(
            md,
            [
                .plain("Marks "),
                .bold("genitive"),
                .plain(" ("),
                .italic("majrūr"),
                .plain(") via "),
                .conceptLink(conceptId: "ar:genitive", label: "genitive case"),
                .plain(" from proto *bayt-.")
            ]
        )

        let url = GrammarConceptURL.makeURL(conceptId: "ar:construct_state")
        XCTAssertNotNil(url)
        XCTAssertEqual(url.flatMap(GrammarConceptURL.parseConceptID), "ar:construct_state")
    }

    func testGzipRejectsTrailingGarbageAndSupportsMultiMemberStreams() throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-gzip-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let part1 = Data(repeating: 0x41, count: 65_536)
        let part2 = Data("Vipi multi-member offline grammar pack".utf8)
        let gz1 = try Self.gzipCompress(part1)
        let gz2 = try Self.gzipCompress(part2)

        // 1. Valid multi-member gzip stream succeeds and concatenates both members cleanly
        let multiSrc = dir.appendingPathComponent("multi.gz")
        let multiDst = dir.appendingPathComponent("multi.out")
        try (gz1 + gz2).write(to: multiSrc)
        let written = try GrammarGzip.decompressFile(
            from: multiSrc,
            to: multiDst,
            maxOutputBytes: Int64(part1.count + part2.count)
        )
        XCTAssertEqual(written, Int64(part1.count + part2.count))
        XCTAssertEqual(try Data(contentsOf: multiDst), part1 + part2)

        // 2. Single trailing zero byte after Z_STREAM_END must fail closed
        let trailingByteSrc = dir.appendingPathComponent("trailing-zero.gz")
        let trailingByteDst = dir.appendingPathComponent("trailing-zero.out")
        try (gz1 + Data([0x00])).write(to: trailingByteSrc)
        XCTAssertThrowsError(
            try GrammarGzip.decompressFile(from: trailingByteSrc, to: trailingByteDst, maxOutputBytes: 200_000)
        ) { err in
            XCTAssertEqual(err as? GrammarError, .invalidGzipStream)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: trailingByteDst.path))

        // 3. Trailing garbage text after Z_STREAM_END must fail closed
        let trailingGarbageSrc = dir.appendingPathComponent("trailing-junk.gz")
        let trailingGarbageDst = dir.appendingPathComponent("trailing-junk.out")
        try (gz2 + Data("SMUGGLED_PAYLOAD".utf8)).write(to: trailingGarbageSrc)
        XCTAssertThrowsError(
            try GrammarGzip.decompressFile(from: trailingGarbageSrc, to: trailingGarbageDst, maxOutputBytes: 200_000)
        ) { err in
            XCTAssertEqual(err as? GrammarError, .invalidGzipStream)
        }
        XCTAssertFalse(FileManager.default.fileExists(atPath: trailingGarbageDst.path))
    }

    func testJapaneseAndChineseNonBmpAndNfdDakutenExactUtf16Offsets() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-utf16-test-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let jaDB = dir.appendingPathComponent("japanese-grammar-v1.sqlite")
        try Self.createMinimalV2GrammarDatabase(
            at: jaDB,
            lexiconEntries: [
                ("𠮷野家", "よしのや", "propn", "𠮷野家", "Yoshinoya"),
                ("がっこう", "がっこう", "noun", "学校", "school"),
                ("で", "で", "part", "で", "at"),
                ("に", "に", "part", "に", "to"),
                ("𠮟る", "しかる", "verb", "𠮟る", "scold"),
                ("行く", "いく", "verb", "行く", "go")
            ]
        )
        let zhDB = dir.appendingPathComponent("chinese-grammar-v1.sqlite")
        try Self.createMinimalV2GrammarDatabase(
            at: zhDB,
            lexiconEntries: [
                ("𠮷", "jí", "adj", "𠮷", "lucky"),
                ("野", "yě", "noun", "野", "field"),
                ("𠮟", "chì", "verb", "𠮟", "scold"),
                ("好", "hǎo", "adj", "好", "good")
            ]
        )

        let engine = GrammarEngine()

        // Japanese with supplementary-plane CJK (𠮷 U+20BB7 = 2 UTF-16 units, 𠮟 U+20B9F = 2 UTF-16 units)
        // AND NFD combining dakuten (か + U+3099 = 2 UTF-16 units in 1 Character)
        let jaText = "𠮷野家でか\u{3099}っこうに行く𠮟る"
        let jaNS = jaText as NSString
        let jaMsg = try await engine.explain(text: jaText, language: "ja", databaseURL: jaDB)
        XCTAssertGreaterThanOrEqual(jaMsg.tokens.count, 5)
        var cursor = 0
        for token in jaMsg.tokens {
            XCTAssertGreaterThanOrEqual(token.startUtf16, cursor)
            XCTAssertLessThan(token.startUtf16, token.endUtf16)
            XCTAssertLessThanOrEqual(token.endUtf16, jaNS.length)
            let sliced = jaNS.substring(
                with: NSRange(location: token.startUtf16, length: token.endUtf16 - token.startUtf16)
            )
            XCTAssertEqual(sliced, token.raw, "UTF-16 slice mismatch on JA token '\(token.raw)'")
            cursor = token.endUtf16
        }
        XCTAssertEqual(cursor, jaNS.length)
        XCTAssertEqual(jaMsg.tokens.first?.raw, "𠮷野家")
        XCTAssertEqual(jaMsg.tokens.first?.startUtf16, 0)
        XCTAssertEqual(jaMsg.tokens.first?.endUtf16, 4)  // 𠮷 (2) + 野 (1) + 家 (1) = 4 UTF-16 units

        // Chinese with multiple supplementary-plane Han characters
        let zhText = "𠮷野𠮟好"
        let zhNS = zhText as NSString
        let zhMsg = try await engine.explain(text: zhText, language: "zh", databaseURL: zhDB)
        XCTAssertEqual(zhMsg.tokens.map(\.raw), ["𠮷", "野", "𠮟", "好"])
        XCTAssertEqual(zhMsg.tokens.map(\.startUtf16), [0, 2, 3, 5])
        XCTAssertEqual(zhMsg.tokens.map(\.endUtf16), [2, 3, 5, 6])
        for token in zhMsg.tokens {
            let sliced = zhNS.substring(
                with: NSRange(location: token.startUtf16, length: token.endUtf16 - token.startUtf16)
            )
            XCTAssertEqual(sliced, token.raw)
        }

        await engine.closeAll()
    }

    func testCanonicalGoldenVectorsManifestContainsAll66Sentences() throws {
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        var total = 0
        for item in Self.packFiles {
            let url = grammarDir.appendingPathComponent(item.vectorFile)
            let data = try Data(contentsOf: url)
            let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
            let vectors = try XCTUnwrap(obj["vectors"] as? [[String: Any]])
            total += vectors.count
        }
        XCTAssertEqual(total, 66)
    }

    func testFrenchPortugueseAndUsageNotesFallbackWithMinimalV2Database() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-frpt-mini-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let frDB = dir.appendingPathComponent("french-grammar-v1.sqlite")
        try Self.createMinimalV2GrammarDatabase(at: frDB, lexiconEntries: [])
        var db: OpaquePointer?
        XCTAssertEqual(sqlite3_open(frDB.path, &db), SQLITE_OK)
        defer { if let db { sqlite3_close(db) } }
        let seedFrSQL = """
            INSERT INTO lexicon VALUES ('école','ecole','/e.kɔl/','noun','f','école','school','school','From Latin schola.','','','{}',10,0,'Always feminine: l''école.');
            INSERT INTO lexicon VALUES ('ami','ami','/a.mi/','noun','m','ami','friend','friend','From Latin amicus.','','','{}',20,0,'');
            INSERT INTO lexicon VALUES ('haricots','haricots','','noun','m','haricot','beans','beans','','','','{"h_asp":true}',30,0,'');
            INSERT INTO lexicon VALUES ('donner','donner','','verb','','donner','give','give','','','','{}',40,0,'');
            INSERT INTO inflections VALUES ('donné','donne','donner','verb','V.PTCP;PST;MASC;SG');
            """
        XCTAssertEqual(sqlite3_exec(db, seedFrSQL, nil, nil, nil), SQLITE_OK)

        let engine = GrammarEngine()
        let frMsg = try await engine.explain(
            text: "Avez-vous donné les amis, mon ami et les haricots à l'école?",
            language: "fr",
            databaseURL: frDB
        )
        XCTAssertEqual(frMsg.registerStatus, "formal_vous")
        let ecoleTok = try XCTUnwrap(frMsg.tokens.first { $0.raw == "école" })
        XCTAssertEqual(ecoleTok.primary?.extraNote, "Always feminine: l'école.")
        let amiTok = try XCTUnwrap(frMsg.tokens.first { $0.raw == "ami" })
        XCTAssertEqual(amiTok.primary?.extraNote, "From Latin amicus.")
        let lesToks = frMsg.tokens.filter { $0.raw == "les" }
        XCTAssertEqual(lesToks.count, 2)
        XCTAssertTrue(lesToks[0].chatNotes.contains { $0.contains("Liaison:") })
        XCTAssertFalse(lesToks[1].chatNotes.contains { $0.contains("Liaison:") })

        let ptDB = dir.appendingPathComponent("portuguese-grammar-v1.sqlite")
        try Self.createMinimalV2GrammarDatabase(at: ptDB, lexiconEntries: [])
        var ptHandle: OpaquePointer?
        XCTAssertEqual(sqlite3_open(ptDB.path, &ptHandle), SQLITE_OK)
        defer { if let ptHandle { sqlite3_close(ptHandle) } }
        let seedPtSQL = """
            INSERT INTO morph_rules VALUES ('fut_subj_trigger','quando','','',1);
            INSERT INTO morph_rules VALUES ('fut_subj_trigger','se','','',2);
            INSERT INTO lexicon VALUES ('dar','dar','','verb','','dar','give','give','','','','{}',10,0,'');
            INSERT INTO lexicon VALUES ('fazer','fazer','','verb','','fazer','do / make','do / make','From Latin facere.','','','{}',15,0,'Irregular future subjunctive: fizer.');
            INSERT INTO lexicon VALUES ('dizer','dizer','','verb','','dizer','say / tell','say / tell','','','','{}',20,0,'');
            INSERT INTO lexicon VALUES ('livro','livro','','noun','m','livro','book','book','From Latin liber.','','','{}',30,0,'');
            INSERT INTO inflections VALUES ('dar','dar','dar','verb','V;NFIN');
            INSERT INTO inflections VALUES ('fazer','fazer','fazer','verb','V;NFIN');
            INSERT INTO inflections VALUES ('fazermos','fazermos','fazer','verb','V;NFIN;1;PL');
            """
        XCTAssertEqual(sqlite3_exec(ptHandle, seedPtSQL, nil, nil, nil), SQLITE_OK)

        let ptMsg = try await engine.explain(
            text: "dar-te fazê-lo dir-te-ei para fazermos o livro",
            language: "pt",
            databaseURL: ptDB
        )
        XCTAssertEqual(
            ptMsg.constructions.map(\.type),
            ["enclisis", "enclisis", "mesoclisis", "personal_infinitive"]
        )
        XCTAssertEqual(
            ptMsg.tokens.first { $0.raw == "fazermos" }?.primary?.extraNote,
            "Irregular future subjunctive: fizer."
        )
        XCTAssertEqual(
            ptMsg.tokens.first { $0.raw == "livro" }?.primary?.extraNote,
            "From Latin liber."
        )

        // Adversarial regression checks:
        // 1. French static h-aspiré (without extra_json h_asp), phrase/subjunctive word boundaries,
        //    NFD combining marks + emoji + U+2028 UTF-16 offsets, and 10k-char chained elisions.
        let seedFrExtraSQL = """
            INSERT INTO chat_phrases VALUES ('fr:phr:ca_va','ca va','Ça va ?','How is it going?','Greeting');
            INSERT INTO chat_phrases VALUES ('fr:phr:sil_vous_plait','s''il vous plait','s’il vous plaît','please','Polite');
            INSERT INTO chat_phrases VALUES ('fr:phr:cest_parti','c''est parti','c’est parti !','here we go','Idiom');
            INSERT INTO morph_rules VALUES ('subj_trigger','bien que','','',1);
            INSERT INTO lexicon VALUES ('héros','heros','/e.ʁo/','noun','m','héros','hero','hero','','','','{}',12,0,'');
            INSERT INTO lexicon VALUES ('héroïne','heroine','','noun','f','héroïne','heroine','heroine','','','','{}',14,0,'');
            INSERT INTO lexicon VALUES ('lent','lent','','adj','m','lent','slow','slow','','','','{}',25,0,'');
            """
        XCTAssertEqual(sqlite3_exec(db, seedFrExtraSQL, nil, nil, nil), SQLITE_OK)
        await engine.closePack("fr")

        let frHeroMsg = try await engine.explain(
            text: "les héros et les héroïnes", language: "fr", databaseURL: frDB
        )
        let heroLes = frHeroMsg.tokens.filter { $0.raw == "les" }
        XCTAssertEqual(heroLes.count, 2)
        XCTAssertFalse(heroLes[0].chatNotes.contains { $0.contains("Liaison:") })
        XCTAssertTrue(heroLes[1].chatNotes.contains { $0.contains("Liaison:") })

        let frNoFalsePhrase = try await engine.explain(text: "Ça vaut dix euros.", language: "fr")
        XCTAssertTrue(frNoFalsePhrase.phrases.isEmpty)
        let frElidedPhrases = try await engine.explain(text: "S'il vous plaît, c'est parti !", language: "fr")
        XCTAssertEqual(frElidedPhrases.phrases.map(\.phraseId), ["fr:phr:sil_vous_plait", "fr:phr:cest_parti"])
        let frNoFalseSubj = try await engine.explain(text: "Combien que tu veux", language: "fr")
        XCTAssertFalse(frNoFalseSubj.constructions.contains { $0.type == "subjunctive_trigger" })

        let nfdFrText = "😀 A\u{0300} l'e\u{0301}cole\u{2028}lenteme\u{0301}nt ٢ - -- ' ''"
        let nfdFrNS = nfdFrText as NSString
        let nfdFrMsg = try await engine.explain(text: nfdFrText, language: "fr")
        for tok in nfdFrMsg.tokens {
            let range = NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16)
            XCTAssertEqual(nfdFrNS.substring(with: range), tok.raw)
        }
        XCTAssertEqual(nfdFrMsg.tokens.first { $0.raw == "A\u{0300}" }?.primary?.lemma, "à")
        XCTAssertEqual(nfdFrMsg.tokens.first { $0.raw == "e\u{0301}cole" }?.primary?.lemma, "école")
        XCTAssertEqual(
            nfdFrMsg.tokens.first { $0.raw == "lenteme\u{0301}nt" }?.primary?.morphemes.first?.form,
            "lente"
        )
        XCTAssertEqual(nfdFrMsg.tokens.first { $0.raw == "٢" }?.kind, "other")

        let tenKElision = String(repeating: "l'", count: 5_000) + "ami"
        let tenKMsg = try await engine.explain(text: tenKElision, language: "fr")
        XCTAssertEqual(tenKMsg.tokens.count, 5_001)
        XCTAssertEqual(tenKMsg.tokens.last?.primary?.lemma, "ami")

        // 2. Portuguese multi-word fut_subj_trigger ("assim que") across subject pronoun + NFD crase/enclisis
        let seedPtExtraSQL = """
            INSERT INTO morph_rules VALUES ('fut_subj_trigger','assim que','','',3);
            INSERT INTO lexicon VALUES ('chegar','chegar','','verb','','chegar','arrive','arrive','','','','{}',12,0,'');
            INSERT INTO lexicon VALUES ('avisar','avisar','','verb','','avisar','notify','notify','','','','{}',18,0,'');
            INSERT INTO lexicon VALUES ('estação','estacao','','noun','f','estação','station','station','','','','{}',22,0,'');
            INSERT INTO inflections VALUES ('chegar','chegar','chegar','verb','V;NFIN');
            INSERT INTO inflections VALUES ('chegar','chegar','chegar','verb','V;SBJV;FUT;3;SG');
            INSERT INTO inflections VALUES ('avise','avise','avisar','verb','V;SBJV;PRS;3;SG');
            """
        XCTAssertEqual(sqlite3_exec(ptHandle, seedPtExtraSQL, nil, nil, nil), SQLITE_OK)
        await engine.closePack("pt")

        let ptFutText = "Assim que voce\u{0302} chegar, avise."
        let ptFutNS = ptFutText as NSString
        let ptFutMsg = try await engine.explain(text: ptFutText, language: "pt", databaseURL: ptDB)
        for tok in ptFutMsg.tokens {
            let range = NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16)
            XCTAssertEqual(ptFutNS.substring(with: range), tok.raw)
        }
        XCTAssertEqual(ptFutMsg.tokens.first { $0.raw == "chegar" }?.primary?.features["mood"], "fut_subj")
        XCTAssertEqual(ptFutMsg.tokens.first { $0.raw == "avise" }?.primary?.features["mood"], "subj")
        XCTAssertEqual(ptFutMsg.constructions.map(\.type), ["future_subjunctive"])
        XCTAssertEqual(ptFutMsg.constructions.first?.surface, "Assim … chegar")

        let nfdPtText = "😀 a\u{0300} estac\u{0327}a\u{0303}o\u{2028}faze\u{0302}-lo 1-o ٢"
        let nfdPtNS = nfdPtText as NSString
        let nfdPtMsg = try await engine.explain(text: nfdPtText, language: "pt")
        for tok in nfdPtMsg.tokens {
            let range = NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16)
            XCTAssertEqual(nfdPtNS.substring(with: range), tok.raw)
        }
        XCTAssertEqual(nfdPtMsg.tokens.first { $0.raw == "a\u{0300}" }?.primary?.lemma, "a + a")
        XCTAssertEqual(nfdPtMsg.tokens.first { $0.raw == "estac\u{0327}a\u{0303}o" }?.primary?.lemma, "estação")
        XCTAssertEqual(nfdPtMsg.tokens.first { $0.raw == "faze\u{0302}-lo" }?.primary?.lemma, "fazer")
        XCTAssertNil(nfdPtMsg.tokens.first { $0.raw == "1-o" }?.primary?.features["clitic"])
        XCTAssertEqual(nfdPtMsg.tokens.first { $0.raw == "٢" }?.kind, "other")
        let tenKHyphen = String(repeating: "a-", count: 5_000) + "livro"
        let tenKPtMsg = try await engine.explain(text: tenKHyphen, language: "pt")
        XCTAssertEqual(tenKPtMsg.tokens.count, 1)

        // 3. Legacy v6 SQLite schema without usage_notes column loads cleanly without SQL prepare failure
        let legacyDB = dir.appendingPathComponent("legacy-de.sqlite")
        var legHandle: OpaquePointer?
        XCTAssertEqual(sqlite3_open(legacyDB.path, &legHandle), SQLITE_OK)
        defer { if let legHandle { sqlite3_close(legHandle) } }
        let legacySQL = """
            CREATE TABLE concepts (
                concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT,
                level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT
            );
            CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT);
            CREATE TABLE concept_cross_lang (
                concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT
            );
            CREATE TABLE grammar_cards (
                card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT,
                title TEXT, explanation TEXT, example TEXT
            );
            CREATE TABLE chat_phrases (
                phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT
            );
            CREATE TABLE register_markers (
                marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT
            );
            CREATE TABLE morph_rules (
                kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER
            );
            CREATE TABLE lexicon (
                surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT,
                lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT,
                example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER
            );
            CREATE TABLE inflections (
                surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT
            );
            CREATE TABLE char_info (
                ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT,
                radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT
            );
            INSERT INTO lexicon VALUES (
                'Haus','haus','','noun','n','Haus','house','house',
                'From Proto-Germanic husa.','','','{}',10
            );
            """
        XCTAssertEqual(sqlite3_exec(legHandle, legacySQL, nil, nil, nil), SQLITE_OK)
        let legMsg = try await engine.explain(text: "Haus", language: "de", databaseURL: legacyDB)
        XCTAssertEqual(legMsg.tokens.first?.primary?.shortGloss, "house")
        XCTAssertEqual(legMsg.tokens.first?.primary?.extraNote, "From Proto-Germanic husa.")
        await engine.closeAll()
    }

    func testAll66CanonicalVectorsAndCrossLanguageBridgesWhenPacksPresent() async throws {
        let rawEnv = ProcessInfo.processInfo.environment["VIPI_GRAMMAR_PACKS_DIR"]?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        let packsDir: URL
        if let rawEnv, !rawEnv.isEmpty {
            packsDir = URL(fileURLWithPath: rawEnv, isDirectory: true)
        } else {
            packsDir = Self.repoRoot.appendingPathComponent("vendor/grammar-packs", isDirectory: true)
        }
        guard FileManager.default.fileExists(atPath: packsDir.path) else {
            throw XCTSkip("Set VIPI_GRAMMAR_PACKS_DIR to run full 66-sentence SQLite pack verification")
        }

        let engine = GrammarEngine()
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        var verifiedCount = 0

        for item in Self.packFiles {
            let packURL = packsDir.appendingPathComponent(item.packFile)
            guard FileManager.default.fileExists(atPath: packURL.path) else {
                throw XCTSkip("Missing pack \(packURL.lastPathComponent)")
            }
            try await engine.openPack(language: item.lang, databaseURL: packURL)

            let crossLangTotal = await engine.allCrossLanguageCount(language: item.lang)
            XCTAssertTrue(
                crossLangTotal >= 100 && crossLangTotal % 10 == 0,
                "\(item.lang): expected cross_lang >= 100 and divisible by 10, got \(crossLangTotal)"
            )

            let bridgeRows = await engine.crossLanguageRows(conceptId: "core:negation", language: item.lang)
            let bridgeLangs = Set(bridgeRows.map(\.lang))
            XCTAssertGreaterThanOrEqual(
                bridgeLangs.count, 10, "\(item.lang): expected >= 10 languages for core:negation"
            )
            let missingFlagship = GrammarLanguage.allCases.map(\.rawValue).filter { !bridgeLangs.contains($0) }
            XCTAssertTrue(
                missingFlagship.isEmpty,
                "\(item.lang): core:negation missing flagship languages: \(missingFlagship)"
            )

            let vecData = try Data(contentsOf: grammarDir.appendingPathComponent(item.vectorFile))
            let vecObj = try XCTUnwrap(JSONSerialization.jsonObject(with: vecData) as? [String: Any])
            let vectors = try XCTUnwrap(vecObj["vectors"] as? [[String: Any]])

            for vector in vectors {
                let name = vector["name"] as? String ?? "unnamed"
                let input = try XCTUnwrap(vector["input"] as? String, name)
                let result = try await engine.explain(text: input, language: item.lang)
                if item.lang == "fr" || item.lang == "pt" {
                    XCTAssertEqual(
                        result.registerStatus, vector["register_status"] as? String, "\(item.lang)/\(name) register")
                    XCTAssertEqual(
                        result.phrases.map(\.phraseId), vector["phrases"] as? [String], "\(item.lang)/\(name) phrases")
                    XCTAssertEqual(
                        result.constructions.map(\.type), vector["constructions"] as? [String],
                        "\(item.lang)/\(name) constructions"
                    )
                }
                let expectedTokens = try XCTUnwrap(vector["tokens"] as? [[String: Any]], name)
                XCTAssertEqual(result.tokens.count, expectedTokens.count, "\(item.lang)/\(name) token count")

                for (idx, exp) in expectedTokens.enumerated() where idx < result.tokens.count {
                    let tok = result.tokens[idx]
                    XCTAssertEqual(tok.raw, exp["raw"] as? String, "\(item.lang)/\(name)[\(idx)] raw")
                    XCTAssertEqual(
                        tok.startUtf16, exp["start_utf16"] as? Int, "\(item.lang)/\(name)[\(idx)] startUtf16")
                    XCTAssertEqual(tok.endUtf16, exp["end_utf16"] as? Int, "\(item.lang)/\(name)[\(idx)] endUtf16")
                    if let expResolved = exp["resolved"] as? Bool {
                        let egyDialectResolved =
                            item.lang == "ar" && !expResolved && tok.resolved
                            && !(tok.primary?.dialectTag ?? "").isEmpty
                        XCTAssertTrue(
                            tok.resolved == expResolved || egyDialectResolved,
                            "\(item.lang)/\(name)[\(idx)] resolved got=\(tok.resolved) want=\(expResolved)"
                        )
                    }
                    if let primary = tok.primary {
                        if let expLemma = exp["lemma"] as? String {
                            XCTAssertEqual(primary.lemma, expLemma, "\(item.lang)/\(name)[\(idx)] lemma")
                        }
                        if let expLemmaNorm = exp["lemma_norm"] as? String {
                            XCTAssertEqual(
                                ArabicGrammarNormalizer.normAr(primary.lemma),
                                expLemmaNorm,
                                "\(item.lang)/\(name)[\(idx)] lemma_norm"
                            )
                        }
                        if let expPos = exp["pos"] as? String {
                            XCTAssertEqual(primary.pos, expPos, "\(item.lang)/\(name)[\(idx)] pos")
                        }
                        if (item.lang == "fr" || item.lang == "pt"), let expGloss = exp["short_gloss"] as? String {
                            XCTAssertEqual(primary.shortGloss, expGloss, "\(item.lang)/\(name)[\(idx)] shortGloss")
                        }
                    }
                }
                verifiedCount += 1
            }
        }

        let frUsage = try await engine.explain(text: "J'en veux.", language: "fr")
        XCTAssertTrue(
            frUsage.tokens.first { $0.raw == "en" }?.primary?.extraNote.contains("Clitic pronoun") == true
        )
        let ptUsage = try await engine.explain(text: "Estou aqui.", language: "pt")
        XCTAssertTrue(
            ptUsage.tokens.first { $0.raw == "Estou" }?.primary?.extraNote.contains("Temporary state") == true
        )

        let egyMsg = try await engine.explain(text: "ليه ما رديتش عليه؟", language: "ar")
        let egyTok = try XCTUnwrap(egyMsg.tokens.first(where: { $0.raw == "رديتش" }))
        XCTAssertTrue(egyTok.resolved)
        XCTAssertEqual(egyTok.primary?.dialectTag, "EGY")

        let sunMsg = try await engine.explain(text: "كُتِبَتِ الرِّسَالَةُ بِسُرْعَةٍ", language: "ar")
        XCTAssertEqual(sunMsg.tokens[0].primary?.features["per"], "3")
        XCTAssertTrue(sunMsg.tokens[1].primary?.sunMoonNote.hasPrefix("Sun letter") == true)

        let dialMsg = try await engine.explain(text: "أنا مش عايز أروح دلوقتي، شلونك؟", language: "ar")
        for dw in ["دلوقتي", "شلونك"] {
            let dt = try XCTUnwrap(dialMsg.tokens.first(where: { $0.raw == dw }))
            XCTAssertTrue(dt.resolved, "Expected Arabic dialect fallback to resolve \(dw)")
            XCTAssertFalse((dt.primary?.dialectTag ?? "").isEmpty, "Expected non-empty dialectTag for \(dw)")
        }

        await engine.closeAll()
        XCTAssertEqual(verifiedCount, 66)
    }

    func testRussianCombiningAcuteStressAccentScalarStrippingAndLexiconResolution() async throws {
        // Swift Foundation's String.replacingOccurrences evaluates grapheme clusters and fails to
        // strip combining acute stress marks (U+0301) attached to Cyrillic vowels.
        let stressedPairs: [(input: String, expectedFold: String, expectedTranslit: String)] = [
            ("за\u{0301}мок", "замок", "zamok"),
            ("замо\u{0301}к", "замок", "zamok"),
            ("за\u{0301}\u{0301}мок", "замок", "zamok"),
            ("Мо\u{0301}сква", "москва", "moskva"),
            ("Мо\u{0301}\u{0301}сква", "москва", "moskva"),
            ("Ё\u{0301}лка", "елка", "yolka"),
            ("е\u{0308}\u{0301}лка", "елка", "yolka"),
            ("хорошо\u{0301}", "хорошо", "khorosho"),
            ("А\u{0301}ня", "аня", "anya"),
            ("учи\u{0301}тель", "учитель", "uchitel'")
        ]
        for item in stressedPairs {
            let folded = RuGrammarAnalyzer.foldRu(item.input)
            let translit = RuGrammarAnalyzer.translitRu(item.input)
            XCTAssertFalse(
                folded.unicodeScalars.contains("\u{0301}"),
                "foldRu left combining acute U+0301 intact in '\(item.input)' -> '\(folded)'"
            )
            XCTAssertFalse(
                translit.unicodeScalars.contains("\u{0301}"),
                "translitRu left combining acute U+0301 intact in '\(item.input)' -> '\(translit)'"
            )
            XCTAssertEqual(folded, item.expectedFold, "foldRu mismatch for '\(item.input)'")
            XCTAssertEqual(translit, item.expectedTranslit, "translitRu mismatch for '\(item.input)'")
        }

        // Also verify scalar stripping in audited Persian/Hebrew normalizers
        let faFolded = FaGrammarRules.foldFa("می\u{200C}روم و شیء")
        XCTAssertFalse(faFolded.unicodeScalars.contains("\u{200C}"))
        XCTAssertFalse(faFolded.unicodeScalars.contains("ء"))
        let heStripped = HeGrammarRules.stripNiqqud("\u{200F}שָׁלוֹם\u{200E}")
        XCTAssertEqual(heStripped, "שלום")
        XCTAssertFalse(heStripped.unicodeScalars.contains("\u{200F}"))
        XCTAssertFalse(heStripped.unicodeScalars.contains("\u{200E}"))

        // End-to-end SQLite RuGrammarAnalyzer resolution of stressed Russian words
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-ru-stress-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let ruDB = dir.appendingPathComponent("russian-grammar-v1.sqlite")
        try Self.createMinimalV2GrammarDatabase(
            at: ruDB,
            lexiconEntries: [
                ("замок", "zamok", "noun", "замок", "castle / lock"),
                ("и", "i", "conj", "и", "and"),
                ("хорошо", "khorosho", "adv", "хорошо", "well / good")
            ]
        )

        let engine = GrammarEngine()
        let text = "за\u{0301}мок и за\u{0301}\u{0301}мок хорошо\u{0301}"
        let nsText = text as NSString
        let msg = try await engine.explain(text: text, language: "ru", databaseURL: ruDB)
        XCTAssertEqual(msg.tokens.count, 4)
        for tok in msg.tokens {
            let sliced = nsText.substring(
                with: NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16)
            )
            XCTAssertEqual(sliced, tok.raw)
            XCTAssertTrue(tok.resolved, "Expected stressed Russian token '\(tok.raw)' to resolve in SQLite lexicon")
        }
        XCTAssertEqual(msg.tokens[0].primary?.lemma, "замок")
        XCTAssertEqual(msg.tokens[0].primary?.reading, "zamok")
        XCTAssertEqual(msg.tokens[2].primary?.lemma, "замок")
        XCTAssertEqual(msg.tokens[2].primary?.reading, "zamok")
        XCTAssertEqual(msg.tokens[3].primary?.lemma, "хорошо")
        XCTAssertEqual(msg.tokens[3].primary?.reading, "khorosho")
        await engine.closeAll()
    }

    func testSpanishCafeTieBreakerAndPostNominalContext() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-es-cafe-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let esDB = dir.appendingPathComponent("spanish-grammar-v1.sqlite")
        var db: OpaquePointer?
        guard sqlite3_open(esDB.path, &db) == SQLITE_OK, let handle = db else {
            if let db { sqlite3_close(db) }
            throw GrammarError.databaseOpenFailed(path: esDB.path, code: -1)
        }
        let schemaSQL = """
            CREATE TABLE concepts (
                concept_id TEXT PRIMARY KEY, lang TEXT, title TEXT, local_term TEXT,
                level INTEGER, plain_def TEXT, example TEXT, extra_note TEXT
            );
            CREATE TABLE concept_edges (from_id TEXT, rel TEXT, to_id TEXT);
            CREATE TABLE concept_cross_lang (
                concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT
            );
            CREATE TABLE grammar_cards (
                card_id TEXT PRIMARY KEY, category TEXT, code TEXT, local_form TEXT,
                title TEXT, explanation TEXT, example TEXT
            );
            CREATE TABLE chat_phrases (
                phrase_id TEXT, pattern_norm TEXT, display_form TEXT, meaning TEXT, explanation TEXT
            );
            CREATE TABLE register_markers (
                marker_norm TEXT, variety TEXT, local_form TEXT, std_equiv TEXT, note TEXT
            );
            CREATE TABLE morph_rules (kind TEXT, surface TEXT, gloss TEXT, card_id TEXT, priority INTEGER);
            CREATE TABLE lexicon (
                surf TEXT, surf_norm TEXT, reading TEXT, pos TEXT, subpos TEXT,
                lemma TEXT, short_gloss TEXT, senses TEXT, etymology TEXT,
                example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER,
                is_colloquial INTEGER NOT NULL DEFAULT 0,
                usage_notes TEXT NOT NULL DEFAULT ''
            );
            CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT);
            CREATE TABLE char_info (
                ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT,
                radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT
            );
            INSERT INTO lexicon (
                rowid, surf, surf_norm, reading, pos, subpos, lemma, short_gloss, senses,
                etymology, example_text, register, extra_json, freq_rank, is_colloquial, usage_notes
            ) VALUES
              (912, 'café', 'cafe', '', 'adj', '', 'café', 'brown', 'brown', '', '', '', '{}', 617, 0, ''),
              (913, 'café', 'cafe', '', 'noun', 'm', 'café', 'coffee', 'coffee', '', '', '', '{}', 617, 0, ''),
              (100, 'un', 'un', '', 'det', 'm', 'uno', 'a / an', 'a / an', '', '', '', '{}', 11, 0, ''),
              (101, 'por', 'por', '', 'prep', '', 'por', 'for / by', 'for / by', '', '', '', '{}', 12, 0, ''),
              (102, 'favor', 'favor', '', 'noun', 'm', 'favor', 'favor', 'favor', '', '', '', '{}', 102, 0, ''),
              (103, 'mañana', 'mañana', '', 'noun', 'f', 'mañana', 'tomorrow', 'tomorrow',
               '', '', '', '{}', 120, 0, ''),
              (104, 'camisa', 'camisa', '', 'noun', 'f', 'camisa', 'shirt', 'shirt', '', '', '', '{}', 2116, 1, ''),
              (105, 'tengo', 'tengo', '', 'verb', '', 'tener', 'have', 'have', '', '', '', '{}', 80, 0, ''),
              (106, 'es', 'es', '', 'verb', '', 'ser', 'be', 'be', '', '', '', '{}', 10, 0, ''),
              (107, 'malo', 'malo', '', 'adj', '', 'malo', 'bad', 'bad', '', '', '', '{}', 476, 0, ''),
              (108, 'malo', 'malo', '', 'noun', 'm', 'malo', 'devil', 'devil', '', '', '', '{}', 476, 0, ''),
              (109, 'parece', 'parece', '', 'verb', '', 'parecer', 'seems', 'seems', '', '', '', '{}', 90, 0, ''),
              (110, 'fuerte', 'fuerte', '', 'adj', '', 'fuerte', 'strong', 'strong', '', '', '', '{}', 250, 0, ''),
              (111, 'fuerte', 'fuerte', '', 'noun', 'm', 'fuerte', 'fort', 'fort', '', '', '', '{}', 250, 0, ''),
              (112, 'abrazo', 'abrazo', '', 'noun', 'm', 'abrazo', 'hug', 'hug', '', '', '', '{}', 900, 0, ''),
              (113, 'queda', 'queda', '', 'verb', '', 'quedar', 'remains', 'remains', '', '', '', '{}', 140, 0, ''),
              (114, 'claro', 'claro', '', 'adj', '', 'claro', 'clear', 'clear', '', '', '', '{}', 180, 0, ''),
              (115, 'claro', 'claro', '', 'noun', 'm', 'claro', 'clearing', 'clearing', '', '', '', '{}', 180, 0, ''),
              (116, 'de', 'de', '', 'prep', '', 'de', 'of', 'of', '', '', '', '{}', 2, 0, ''),
              (117, 'seguro', 'seguro', '', 'adj', '', 'seguro', 'sure', 'sure', '', '', '', '{}', 210, 0, ''),
              (118, 'seguro', 'seguro', '', 'noun', 'm', 'seguro', 'insurance', 'insurance',
               '', '', '', '{}', 210, 0, ''),
              (119, 'guardar', 'guardar', '', 'verb', '', 'guardar', 'save', 'save', '', '', '', '{}', 300, 0, ''),
              (120, 'cena', 'cena', '', 'noun', 'f', 'cena', 'dinner', 'dinner', '', '', '', '{}', 320, 0, ''),
              (121, 'caliente', 'caliente', '', 'adj', '', 'caliente', 'hot', 'hot', '', '', '', '{}', 350, 0, '');
            INSERT INTO inflections (surf, surf_norm, lemma, pos, features) VALUES
              ('guardé', 'guarde', 'guardar', 'verb', 'V;IND;PST;PFV;1;SG'),
              ('cena', 'cena', 'cenar', 'verb', 'V;IND;PRS;3;SG'),
              ('caliente', 'caliente', 'calentar', 'verb', 'V;SBJV;PRS;3;SG');
            """
        guard sqlite3_exec(handle, schemaSQL, nil, nil, nil) == SQLITE_OK else {
            let msg = String(cString: sqlite3_errmsg(handle))
            sqlite3_close(handle)
            XCTFail("Failed to seed es cafe fixture: \(msg)")
            return
        }
        sqlite3_close(handle)

        let engine = GrammarEngine()

        let q = try await engine.explain(text: "¿Café mañana?", language: "es", databaseURL: esDB)
        let qCafe = q.tokens.first { $0.raw.lowercased() == "café" }?.primary
        XCTAssertEqual(qCafe?.pos, "noun")
        XCTAssertTrue(qCafe?.shortGloss.lowercased().contains("coffee") == true, "got \(qCafe?.shortGloss ?? "nil")")
        XCTAssertFalse(qCafe?.shortGloss.lowercased().contains("brown") == true)

        let det = try await engine.explain(text: "un café por favor", language: "es", databaseURL: esDB)
        let detCafe = det.tokens.first { $0.raw.lowercased() == "café" }?.primary
        XCTAssertEqual(detCafe?.pos, "noun")
        XCTAssertTrue(
            detCafe?.shortGloss.lowercased().contains("coffee") == true,
            "got \(detCafe?.shortGloss ?? "nil")"
        )
        XCTAssertFalse(detCafe?.shortGloss.lowercased().contains("brown") == true)

        let boundary = try await engine.explain(text: "Tengo camisa. ¿Café mañana?", language: "es", databaseURL: esDB)
        let boundaryCafe = boundary.tokens.first { $0.raw.lowercased() == "café" }?.primary
        XCTAssertEqual(boundaryCafe?.pos, "noun")
        XCTAssertTrue(
            boundaryCafe?.shortGloss.lowercased().contains("coffee") == true,
            "got \(boundaryCafe?.shortGloss ?? "nil")"
        )

        let adj = try await engine.explain(text: "camisa café", language: "es", databaseURL: esDB)
        let adjCafe = adj.tokens.first { $0.raw.lowercased() == "café" }?.primary
        XCTAssertEqual(adjCafe?.pos, "adj")
        XCTAssertTrue(adjCafe?.shortGloss.lowercased().contains("brown") == true, "got \(adjCafe?.shortGloss ?? "nil")")

        let malo = try await engine.explain(text: "es malo", language: "es", databaseURL: esDB)
        let maloTok = malo.tokens.first { $0.raw.lowercased() == "malo" }?.primary
        XCTAssertEqual(maloTok?.pos, "adj")
        XCTAssertTrue(maloTok?.shortGloss.lowercased().contains("bad") == true, "got \(maloTok?.shortGloss ?? "nil")")

        let pareceMalo = try await engine.explain(text: "parece malo", language: "es", databaseURL: esDB)
        let pareceMaloTok = pareceMalo.tokens.first { $0.raw.lowercased() == "malo" }?.primary
        XCTAssertEqual(pareceMaloTok?.pos, "adj")
        XCTAssertTrue(
            pareceMaloTok?.shortGloss.lowercased().contains("bad") == true,
            "got \(pareceMaloTok?.shortGloss ?? "nil")"
        )

        let fuerte = try await engine.explain(text: "un fuerte abrazo", language: "es", databaseURL: esDB)
        let fuerteTok = fuerte.tokens.first { $0.raw.lowercased() == "fuerte" }?.primary
        XCTAssertEqual(fuerteTok?.pos, "adj")
        XCTAssertTrue(
            fuerteTok?.shortGloss.lowercased().contains("strong") == true,
            "got \(fuerteTok?.shortGloss ?? "nil")"
        )

        let claro = try await engine.explain(text: "queda claro", language: "es", databaseURL: esDB)
        let claroTok = claro.tokens.first { $0.raw.lowercased() == "claro" }?.primary
        XCTAssertEqual(claroTok?.pos, "adj")
        XCTAssertTrue(
            claroTok?.shortGloss.lowercased().contains("clear") == true,
            "got \(claroTok?.shortGloss ?? "nil")"
        )

        let seguro = try await engine.explain(text: "de seguro", language: "es", databaseURL: esDB)
        let seguroTok = seguro.tokens.first { $0.raw.lowercased() == "seguro" }?.primary
        XCTAssertEqual(seguroTok?.pos, "adj")
        XCTAssertTrue(
            seguroTok?.shortGloss.lowercased().contains("sure") == true,
            "got \(seguroTok?.shortGloss ?? "nil")"
        )

        let cena = try await engine.explain(text: "guardé cena caliente", language: "es", databaseURL: esDB)
        let cenaPos = cena.tokens.filter { $0.kind == "word" }.map { $0.primary?.pos }
        XCTAssertEqual(cenaPos, ["verb", "noun", "adj"])

        await engine.closeAll()
    }

    func testLRUCacheEvictionBounded() {
        let cache = GrammarLRUCache<Int, String>(capacity: 4)
        for i in 0..<10 {
            cache.set(i, value: "v\(i)")
        }
        XCTAssertEqual(cache.count, 4)
        XCTAssertNil(cache.get(0))
        XCTAssertEqual(cache.get(9), "v9")
    }
}
