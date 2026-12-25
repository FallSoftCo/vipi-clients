import CryptoKit
import Foundation
import SQLite3
import XCTest

@testable import VipiCore

final class Wave6GrammarVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private static let wave6Specs: [(lang: String, vectorFile: String, packFile: String, expectedCount: Int)] = [
        ("id", "indonesian-grammar-vectors-v1.json", "indonesian-grammar-v1.sqlite", 6),
        ("ms", "malay-grammar-vectors-v1.json", "malay-grammar-v1.sqlite", 6),
        ("vi", "vietnamese-grammar-vectors-v1.json", "vietnamese-grammar-v1.sqlite", 6),
        ("tl", "tagalog-grammar-vectors-v1.json", "tagalog-grammar-v1.sqlite", 6),
        ("af", "af-grammar-vectors-v1.json", "afrikaans-grammar-v1.sqlite", 5),
        ("az", "az-grammar-vectors-v1.json", "azerbaijani-grammar-v1.sqlite", 5),
        ("eu", "eu-grammar-vectors-v1.json", "basque-grammar-v1.sqlite", 5),
        ("be", "be-grammar-vectors-v1.json", "belarusian-grammar-v1.sqlite", 5),
        ("bs", "bs-grammar-vectors-v1.json", "bosnian-grammar-v1.sqlite", 5),
        ("mk", "mk-grammar-vectors-v1.json", "macedonian-grammar-v1.sqlite", 5),
        ("gl", "gl-grammar-vectors-v1.json", "galician-grammar-v1.sqlite", 5),
        ("ga", "ga-grammar-vectors-v1.json", "irish-grammar-v1.sqlite", 5),
        ("cy", "cy-grammar-vectors-v1.json", "welsh-grammar-v1.sqlite", 5)
    ]

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private static func verifySubsetMatchesBundledPin(remote: GrammarCatalog, bundled: GrammarCatalog) -> Bool {
        guard !remote.packs.isEmpty, remote.packs.count <= bundled.packs.count else { return false }
        var seen = Set<String>()
        for candidate in remote.packs {
            guard seen.insert(candidate.language).inserted,
                let pinned = bundled.pack(for: candidate.language),
                candidate.path == pinned.path,
                candidate.bytes == pinned.bytes,
                candidate.sha256 == pinned.sha256,
                candidate.gzipBytes == pinned.gzipBytes,
                candidate.gzipSha256 == pinned.gzipSha256
            else {
                return false
            }
        }
        return true
    }

    func testWave6BundledCatalogPinsAnd69VectorManifest() throws {
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        XCTAssertEqual(bundled.packCount, 65)
        XCTAssertEqual(bundled.packs.count, 65)
        XCTAssertEqual(bundled.totalGzipBytes, 477_068_653)
        XCTAssertEqual(bundled.totalRawBytes, 1_617_375_232)
        XCTAssertEqual(GrammarLanguage.resolve("in"), .id)
        XCTAssertEqual(GrammarLanguage.resolve("fil"), .tl)
        XCTAssertEqual(bundled.pack(for: "in")?.language, "id")
        XCTAssertEqual(bundled.pack(for: "fil")?.language, "tl")

        for spec in Self.wave6Specs {
            let entry = try XCTUnwrap(bundled.pack(for: spec.lang), "Missing Wave 6 catalog pin for \(spec.lang)")
            XCTAssertTrue(entry.zeroGplLgplNc, "\(spec.lang) must satisfy zero_gpl_lgpl_nc")
            XCTAssertEqual(entry.sha256.count, 64)
            XCTAssertEqual(entry.gzipSha256.count, 64)
            XCTAssertGreaterThan(entry.bytes, entry.gzipBytes)
            let stem = spec.packFile.replacingOccurrences(of: ".sqlite", with: "")
            XCTAssertTrue(
                entry.path.hasPrefix("grammar-v1/\(spec.lang)/\(stem)-") && entry.path.hasSuffix(".sqlite.gz"),
                "Unexpected CDN path for \(spec.lang): \(entry.path)"
            )
        }

        // Existing 52-pack non-Wave-6 subset must validate cleanly against the 65-pack bundled catalog pin.
        let wave6Langs = Set(Self.wave6Specs.map(\.lang))
        let prevPacks = bundled.packs.filter { !wave6Langs.contains($0.language) }
        XCTAssertEqual(prevPacks.count, 52)
        let simulatedPrevCatalog = GrammarCatalog(
            schema: bundled.schema,
            generatedAt: bundled.generatedAt,
            packCount: prevPacks.count,
            totalGzipBytes: prevPacks.reduce(0) { $0 + $1.gzipBytes },
            totalRawBytes: prevPacks.reduce(0) { $0 + $1.bytes },
            packs: prevPacks
        )
        XCTAssertTrue(Self.verifySubsetMatchesBundledPin(remote: simulatedPrevCatalog, bundled: bundled))

        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        var totalVectors = 0
        for spec in Self.wave6Specs {
            let vecURL = grammarDir.appendingPathComponent(spec.vectorFile)
            let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: vecURL)) as? [String: Any])
            let vectors = try XCTUnwrap(obj["vectors"] as? [[String: Any]])
            XCTAssertEqual(vectors.count, spec.expectedCount, "\(spec.lang) vector count")
            totalVectors += vectors.count
        }
        XCTAssertEqual(totalVectors, 69)
    }

    func testAll69Wave6GoldenVectorsGzipPinsAnd650CrossLanguageMatrix() async throws {
        let packsDir = try resolveWave6PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w6-decomp-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let engine = GrammarEngine()
        var verifiedVectors = 0

        for spec in Self.wave6Specs {
            let pinned = try XCTUnwrap(bundled.pack(for: spec.lang))
            let packURL = try materializePackURL(
                packsDir: packsDir,
                packFile: spec.packFile,
                pinned: pinned,
                tempDir: tempDir
            )
            let rawData = try Data(contentsOf: packURL)
            XCTAssertEqual(Int64(rawData.count), pinned.bytes, "\(spec.lang) raw bytes mismatch")
            XCTAssertEqual(Self.sha256Hex(rawData), pinned.sha256, "\(spec.lang) raw sha256 mismatch")

            let gzURL = packsDir.appendingPathComponent("\(spec.packFile).gz")
            if FileManager.default.fileExists(atPath: gzURL.path) {
                let gzData = try Data(contentsOf: gzURL)
                XCTAssertEqual(Int64(gzData.count), pinned.gzipBytes, "\(spec.lang) gzip bytes mismatch")
                XCTAssertEqual(Self.sha256Hex(gzData), pinned.gzipSha256, "\(spec.lang) gzip sha256 mismatch")
            }

            try await engine.openPack(language: spec.lang, databaseURL: packURL)
            let crossTotal = await engine.allCrossLanguageCount(language: spec.lang)
            XCTAssertEqual(crossTotal, 650, "\(spec.lang): expected 650 cross_lang rows (65 langs x 10 concepts)")
            let negRows = await engine.crossLanguageRows(conceptId: "core:negation", language: spec.lang)
            XCTAssertEqual(negRows.count, 65, "\(spec.lang): expected 65 languages for core:negation")

            let vecURL = grammarDir.appendingPathComponent(spec.vectorFile)
            let vecObj = try XCTUnwrap(
                JSONSerialization.jsonObject(with: try Data(contentsOf: vecURL)) as? [String: Any])
            let vectors = try XCTUnwrap(vecObj["vectors"] as? [[String: Any]])

            for vector in vectors {
                try await verifySingleVector(engine: engine, lang: spec.lang, vector: vector)
                verifiedVectors += 1
            }
            try await verifyLanguageSpecificInvariants(engine: engine, lang: spec.lang)
        }

        // Verify BCP-47 legacy aliases route cleanly through loaded packs.
        let idAlias = try await engine.explain(text: "Saya sedang menulis surat.", language: "in-ID")
        XCTAssertEqual(idAlias.lang, "id")
        let tlAlias = try await engine.explain(text: "Kumain ang bata.", language: "fil-PH")
        XCTAssertEqual(tlAlias.lang, "tl")

        await engine.closeAll()
        XCTAssertEqual(verifiedVectors, 69)
    }

    private static func entriesByRaw(_ msg: UniversalMessage) -> [String: UniversalEntry] {
        Dictionary(
            msg.tokens.filter { $0.kind == "word" }.compactMap { t in
                t.primary.map { (t.raw, $0) }
            },
            uniquingKeysWith: { first, _ in first }
        )
    }

    private func verifyLanguageSpecificInvariants(engine: GrammarEngine, lang: String) async throws {
        switch lang {
        case "id":
            let msg = try await engine.explain(
                text: "Saya sedang menulis surat dan mengirim pesan untuk kesehatan; makanan dimasak.",
                language: "id"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["menulis"]?.lemma, "tulis")
            XCTAssertEqual(byRaw["mengirim"]?.lemma, "kirim")
            XCTAssertEqual(byRaw["kesehatan"]?.lemma, "sehat")
            XCTAssertEqual(byRaw["dimasak"]?.lemma, "masak")
            XCTAssertTrue(msg.constructions.contains { $0.type == "men_nasal_assimilation" })
        case "ms":
            let msg = try await engine.explain(
                text: "Abang memandu kereta; Tetamu membawa buah-buahan dan sebuah buku.",
                language: "ms"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["memandu"]?.lemma, "pandu")
            XCTAssertEqual(byRaw["Tetamu"]?.lemma, "tamu")
            XCTAssertEqual(byRaw["buah-buahan"]?.lemma, "buah")
            XCTAssertTrue(msg.constructions.contains { $0.type == "kata_ganda_separa" })
        case "vi":
            let msg = try await engine.explain(
                text: "Các học sinh nói tiếng Việt ở Hà Nội; xe bị hỏng nhưng em được khen.",
                language: "vi"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["học sinh"]?.lemma, "học sinh")
            XCTAssertEqual(byRaw["tiếng Việt"]?.lemma, "tiếng việt")
            XCTAssertEqual(byRaw["Hà Nội"]?.lemma, "hà nội")
            XCTAssertTrue(msg.constructions.contains { $0.type == "passive_adversative_bi" })
        case "tl":
            let msg = try await engine.explain(
                text: "Kumain ang bata at binabasa ko ang libro; ibinigay ni Maria ang regalo.",
                language: "tl"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Kumain"]?.lemma, "kain")
            XCTAssertEqual(byRaw["binabasa"]?.lemma, "basa")
            XCTAssertEqual(byRaw["ibinigay"]?.lemma, "bigay")
            XCTAssertTrue(msg.constructions.contains { $0.type == "infix_verb" })
        case "af":
            let msg = try await engine.explain(
                text: "Ek praat nie Frans nie; ek het gister gewerk en sy het my opgebel met haar hondjie.",
                language: "af"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["gewerk"]?.lemma, "werk")
            XCTAssertEqual(byRaw["opgebel"]?.lemma, "opbel")
            XCTAssertEqual(byRaw["hondjie"]?.lemma, "hond")
            XCTAssertTrue(msg.constructions.contains { $0.type == "double_negation_af" })
        case "az":
            let msg = try await engine.explain(
                text: "Bu şəhərdə yaşayıram, kitabları məktəbdən aldım; sabah gəlirsənmi?",
                language: "az"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["şəhərdə"]?.lemma, "şəhər")
            XCTAssertEqual(byRaw["məktəbdən"]?.lemma, "məktəb")
            XCTAssertEqual(byRaw["yaşayıram"]?.lemma, "yaşamaq")
            XCTAssertEqual(byRaw["gəlirsənmi"]?.lemma, "gəlmək")
            XCTAssertTrue(msg.constructions.contains { $0.type == "suffixed_question_mi_az" })
        case "eu":
            let msg = try await engine.explain(
                text: "Nik liburua irakurri dut, lagunak kafea hartu du eta ez dago arazorik.",
                language: "eu"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["liburua"]?.lemma, "liburu")
            XCTAssertEqual(byRaw["lagunak"]?.lemma, "lagun")
            XCTAssertEqual(byRaw["arazorik"]?.lemma, "arazo")
            XCTAssertTrue(msg.constructions.contains { $0.type == "ergative_agent_eu" })
        case "be":
            let msg = try await engine.explain(
                text: "Прывітанне, дружа! Ён быў заўтра ў Мінску; Ці маеш час?",
                language: "be"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["дружа"]?.lemma, "друг")
            XCTAssertEqual(byRaw["быў"]?.lemma, "быць")
            XCTAssertEqual(byRaw["быў"]?.reading, "byw")
            XCTAssertTrue(msg.constructions.contains { $0.type == "short_u_be" })
        case "bs":
            let msg = try await engine.explain(
                text: "Poslao sam mu ga jučer; Radit ću sutra, prijatelju!",
                language: "bs"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Radit"]?.lemma, "raditi")
            XCTAssertEqual(byRaw["ću"]?.lemma, "htjeti")
            XCTAssertEqual(byRaw["prijatelju"]?.lemma, "prijatelj")
            XCTAssertTrue(msg.constructions.contains { $0.type == "enclitic_cluster_bs" })
        case "mk":
            let msg = try await engine.explain(
                text: "Човекот ја чита книгава, куќана е стара и утре ќе дојдам; имам прочитано.",
                language: "mk"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Човекот"]?.lemma, "човек")
            XCTAssertEqual(byRaw["книгава"]?.lemma, "книга")
            XCTAssertEqual(byRaw["куќана"]?.lemma, "куќа")
            XCTAssertEqual(byRaw["Човекот"]?.reading, "chovekot")
            XCTAssertTrue(msg.constructions.contains { $0.type == "postposed_article_distal_mk" })
        case "gl":
            let msg = try await engine.explain(
                text: "Vou polo centro; díxome todo, é mellor falarmos mañá e el xa marchara.",
                language: "gl"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["polo"]?.lemma, "por")
            XCTAssertEqual(byRaw["díxome"]?.lemma, "dicir")
            XCTAssertEqual(byRaw["falarmos"]?.lemma, "falar")
            XCTAssertEqual(byRaw["marchara"]?.lemma, "marchar")
            XCTAssertTrue(msg.constructions.contains { $0.type == "personal_infinitive_gl" })
        case "ga":
            let msg = try await engine.explain(
                text: "Chonaic an bhean mo mháthair; an bhfuil ár gcat anseo? Tá leabhar agam.",
                language: "ga"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["bhean"]?.lemma, "bean")
            XCTAssertEqual(byRaw["mháthair"]?.lemma, "máthair")
            XCTAssertEqual(byRaw["gcat"]?.lemma, "cat")
            XCTAssertEqual(byRaw["agam"]?.lemma, "ag")
            XCTAssertTrue(msg.constructions.contains { $0.type == "eclipsis_uru_ga" })
        case "cy":
            let msg = try await engine.explain(
                text: "Mae’r gath yn fy nhŷ gyda choffi a the; diolch iti.",
                language: "cy"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["gath"]?.lemma, "cath")
            XCTAssertEqual(byRaw["nhŷ"]?.lemma, "tŷ")
            XCTAssertEqual(byRaw["choffi"]?.lemma, "coffi")
            XCTAssertEqual(byRaw["iti"]?.lemma, "i")
            XCTAssertTrue(msg.constructions.contains { $0.type == "nasal_mutation_cy" })
            XCTAssertTrue(msg.constructions.contains { $0.type == "aspirate_mutation_cy" })
        default:
            break
        }
    }

    private func verifySingleVector(
        engine: GrammarEngine,
        lang: String,
        vector: [String: Any]
    ) async throws {
        let name = vector["name"] as? String ?? "unnamed"
        let input = try XCTUnwrap(vector["input"] as? String, "\(lang)/\(name)")
        let nsInput = input as NSString
        let msg = try await engine.explain(text: input, language: lang)

        XCTAssertEqual(msg.lang, lang, "\(lang)/\(name) lang")
        XCTAssertFalse(msg.isRtl, "\(lang)/\(name) isRtl")
        XCTAssertEqual(msg.registerStatus, vector["register_status"] as? String, "\(lang)/\(name) register")
        XCTAssertEqual(msg.phrases.map(\.phraseId), vector["phrases"] as? [String], "\(lang)/\(name) phrases")
        XCTAssertEqual(
            msg.constructions.map(\.type), vector["constructions"] as? [String], "\(lang)/\(name) constructions"
        )

        let expTokens = try XCTUnwrap(vector["tokens"] as? [[String: Any]], "\(lang)/\(name) tokens")
        XCTAssertEqual(msg.tokens.count, expTokens.count, "\(lang)/\(name) token count")

        var prevEnd = 0
        for (idx, exp) in expTokens.enumerated() where idx < msg.tokens.count {
            let tok = msg.tokens[idx]
            let tag = "\(lang)/\(name)[\(idx) '\(tok.raw)']"
            XCTAssertEqual(tok.kind, exp["kind"] as? String, "\(tag) kind")
            XCTAssertEqual(tok.raw, exp["raw"] as? String, "\(tag) raw")
            XCTAssertEqual(tok.startUtf16, exp["start_utf16"] as? Int, "\(tag) start_utf16")
            XCTAssertEqual(tok.endUtf16, exp["end_utf16"] as? Int, "\(tag) end_utf16")
            XCTAssertGreaterThanOrEqual(tok.startUtf16, prevEnd, "\(tag) monotonic start_utf16")
            XCTAssertLessThan(tok.startUtf16, tok.endUtf16, "\(tag) non-empty span")
            XCTAssertLessThanOrEqual(tok.endUtf16, nsInput.length, "\(tag) within input UTF-16 length")
            let sliced = nsInput.substring(
                with: NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16)
            )
            XCTAssertEqual(sliced, tok.raw, "\(tag) NSString UTF-16 slice exactness")
            prevEnd = tok.endUtf16

            if let expRes = exp["resolved"] as? Bool {
                XCTAssertEqual(tok.resolved, expRes, "\(tag) resolved")
            }
            if let prim = tok.primary {
                if let expLem = exp["lemma"] as? String {
                    XCTAssertEqual(prim.lemma, expLem, "\(tag) lemma")
                }
                if let expPos = exp["pos"] as? String {
                    XCTAssertEqual(prim.pos, expPos, "\(tag) pos")
                }
                if let expGloss = exp["short_gloss"] as? String {
                    XCTAssertEqual(prim.shortGloss, expGloss, "\(tag) short_gloss")
                }
                if let expRead = exp["reading"] as? String, !expRead.isEmpty {
                    XCTAssertEqual(prim.reading, expRead, "\(tag) reading")
                }
                if tok.kind == "word" && tok.resolved {
                    XCTAssertFalse(prim.cards.isEmpty, "\(tag) non-empty cards")
                }
            }
        }
    }

    func testWave6TenThousandCharAdversarialStressAndUtf16Offsets() async throws {
        let packsDir = try resolveWave6PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w6-stress-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let engine = GrammarEngine()
        for spec in Self.wave6Specs {
            let pinned = try XCTUnwrap(bundled.pack(for: spec.lang))
            let packURL = try materializePackURL(
                packsDir: packsDir,
                packFile: spec.packFile,
                pinned: pinned,
                tempDir: tempDir
            )
            try await engine.openPack(language: spec.lang, databaseURL: packURL)
        }

        let adversarialInputs: [(lang: String, text: String)] = [
            ("id", String(repeating: "anak-anak-", count: 1_050) + "menulis"),
            ("ms", String(repeating: "buah-buahan ", count: 860) + "memandu"),
            ("vi", String(repeating: "học sinh tiếng Việt ", count: 530) + "cảm ơn"),
            ("tl", String(repeating: "nagluluto-", count: 1_050) + "kumakain"),
            ("af", String(repeating: "koffiewinkel-", count: 800) + "hondjie"),
            ("az", String(repeating: "İşdən şəhərdə ", count: 750) + "gəlirsənmi"),
            ("eu", String(repeating: "liburua-", count: 1_300) + "arazorik"),
            ("be", String(repeating: "прывітанне ", count: 950) + "заўтра"),
            ("bs", String(repeating: "prijatelju-", count: 950) + "kahvu"),
            ("mk", String(repeating: "човекот-", count: 1_300) + "книгава"),
            ("gl", String(repeating: "falarmos-", count: 1_150) + "díxome"),
            ("ga", String(repeating: "mBaile-gcat ", count: 860) + "mháthair"),
            ("cy", String(repeating: "Nghaerdydd-", count: 950) + "choffi")
        ]

        for (lang, advText) in adversarialInputs {
            XCTAssertGreaterThanOrEqual((advText as NSString).length, 10_000, "\(lang) stress input >= 10k UTF-16")
            let t0 = Date()
            let msg = try await engine.explain(text: advText, language: lang)
            let elapsed = Date().timeIntervalSince(t0)
            XCTAssertLessThan(elapsed, 4.0, "\(lang) 10k adversarial input took \(elapsed)s")
            XCTAssertFalse(msg.tokens.isEmpty, "\(lang) produced tokens")
            assertExactUtf16Spans(input: advText, tokens: msg.tokens, label: "\(lang)-10k")
        }

        let mixedUtf16Inputs: [(lang: String, text: String)] = [
            ("id", "🌋 @budi https://vipi.app/id Saya sedang menulis surat di rumah!"),
            ("ms", "🌴 @amin https://vipi.app/ms Abang sedang memandu kereta ke pejabat!"),
            ("vi", "🏮 @linh https://vipi.app/vi Các học sinh đang nói tiếng Việt ở Hà Nội!"),
            ("tl", "🏝️ @juan https://vipi.app/tl Kumain na ba kayo ng mangga?"),
            ("af", "🦁 @piet https://vipi.app/af Ek het nie die boek gelees nie!"),
            ("az", "🔥 @emin https://vipi.app/az İşdən sonra mən Bakıda yaşayıram!"),
            ("eu", "⛰️ @mikel https://vipi.app/eu Nik liburua irakurri dut eta ez dago arazorik!"),
            ("be", "🌾 @ales https://vipi.app/be Ён быў заўтра ў Мінску!"),
            ("bs", "🌉 @emir https://vipi.app/bs Radit ću sutra u Sarajevu!"),
            ("mk", "☀️ @marko https://vipi.app/mk Човекот ја чита книгава во Скопје!"),
            ("gl", "🐚 @xoan https://vipi.app/gl Vou polo centro e díxome todo onte!"),
            ("ga", "☘️ @sean https://vipi.app/ga Chonaic an bhean mo mháthair!"),
            ("cy", "🐉 @dylan https://vipi.app/cy Mae’r gath fawr yn fy nhŷ gyda choffi!")
        ]

        for (lang, text) in mixedUtf16Inputs {
            let msg = try await engine.explain(text: text, language: lang)
            XCTAssertEqual(msg.tokens.filter { $0.kind == "protected" }.count, 2, "\(lang) protected @handle + URL")
            assertExactUtf16Spans(input: text, tokens: msg.tokens, label: "\(lang)-utf16")
        }

        await engine.closeAll()
    }

    func testWave6LegacyV6SchemaWithoutUsageNotesReadingNormWordFreqOrIsColloquial() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w6-legacy-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let legacyDB = dir.appendingPathComponent("legacy-v6.sqlite")
        try Self.createLegacyV6Database(at: legacyDB)

        let engine = GrammarEngine()
        let probes: [(String, String)] = [
            ("id", "kopi"),
            ("ms", "kopi"),
            ("vi", "cà phê"),
            ("tl", "kape"),
            ("af", "koffie"),
            ("az", "qəhvə"),
            ("eu", "kafe"),
            ("be", "кава"),
            ("bs", "kafa"),
            ("mk", "кафе"),
            ("gl", "café"),
            ("ga", "caife"),
            ("cy", "coffi")
        ]
        for (lang, sample) in probes {
            let msg = try await engine.explain(text: sample, language: lang, databaseURL: legacyDB)
            XCTAssertTrue(msg.tokens.contains(where: \.resolved), "\(lang) legacy v6 fallback resolved tokens")
            XCTAssertEqual(msg.tokens.first?.primary?.shortGloss, "coffee", "\(lang) legacy gloss")
            assertExactUtf16Spans(input: sample, tokens: msg.tokens, label: "\(lang)-legacy-v6")
        }
        await engine.closeAll()
    }

    private func assertExactUtf16Spans(input: String, tokens: [UniversalToken], label: String) {
        let ns = input as NSString
        var prevEnd = 0
        for (i, tok) in tokens.enumerated() {
            XCTAssertGreaterThanOrEqual(tok.startUtf16, prevEnd, "\(label)[\(i)] monotonic startUtf16")
            XCTAssertLessThan(tok.startUtf16, tok.endUtf16, "\(label)[\(i)] positive length")
            XCTAssertLessThanOrEqual(tok.endUtf16, ns.length, "\(label)[\(i)] endUtf16 <= length")
            let slice = ns.substring(with: NSRange(location: tok.startUtf16, length: tok.endUtf16 - tok.startUtf16))
            XCTAssertEqual(slice, tok.raw, "\(label)[\(i)] UTF-16 slice exactness")
            prevEnd = tok.endUtf16
        }
    }

    private func materializePackURL(
        packsDir: URL,
        packFile: String,
        pinned: GrammarPackSpec,
        tempDir: URL
    ) throws -> URL {
        let rawURL = packsDir.appendingPathComponent(packFile)
        if FileManager.default.fileExists(atPath: rawURL.path) {
            return rawURL
        }
        let gzURL = packsDir.appendingPathComponent("\(packFile).gz")
        XCTAssertTrue(
            FileManager.default.fileExists(atPath: gzURL.path),
            "Expected compiled Wave 6 pack (.sqlite or .sqlite.gz) at \(gzURL.path)"
        )
        let outURL = tempDir.appendingPathComponent(packFile)
        _ = try GrammarGzip.decompressFile(
            from: gzURL,
            to: outURL,
            maxOutputBytes: max(pinned.bytes, 128 * 1024 * 1024)
        )
        return outURL
    }

    private func resolveWave6PacksDir() throws -> URL {
        let rawEnv = ProcessInfo.processInfo.environment["VIPI_GRAMMAR_PACKS_DIR"]?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if let rawEnv, !rawEnv.isEmpty {
            let url = URL(fileURLWithPath: rawEnv, isDirectory: true)
            XCTAssertTrue(
                FileManager.default.fileExists(atPath: url.path),
                "VIPI_GRAMMAR_PACKS_DIR was set to \(url.path) but directory does not exist"
            )
            return url
        }
        let fallback = Self.repoRoot.appendingPathComponent("vendor/grammar-packs", isDirectory: true)
        guard FileManager.default.fileExists(atPath: fallback.path) else {
            throw XCTSkip("Set VIPI_GRAMMAR_PACKS_DIR to run Wave 6 live SQLite verification")
        }
        return fallback
    }

    private static func createLegacyV6Database(at dbURL: URL) throws {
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
            CREATE TABLE concept_cross_lang (concept_id TEXT, lang TEXT, form TEXT, gloss TEXT, note TEXT);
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
                example_text TEXT, register TEXT, extra_json TEXT, freq_rank INTEGER
            );
            CREATE TABLE inflections (surf TEXT, surf_norm TEXT, lemma TEXT, pos TEXT, features TEXT);
            CREATE TABLE char_info (
                ch TEXT PRIMARY KEY, reading TEXT, meaning TEXT,
                radical TEXT, strokes INTEGER, grade TEXT, reading_alt TEXT
            );
            INSERT INTO lexicon VALUES ('kopi','kopi','','noun','','kopi','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('cà phê','cà phê','','noun','','cà phê','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('kape','kape','','noun','','kape','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('koffie','koffie','','noun','','koffie','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('qəhvə','qəhvə','','noun','','qəhvə','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('kafe','kafe','','noun','','kafe','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('кава','кава','kava','noun','f','кава','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('kafa','kafa','','noun','f','kafa','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('кафе','кафе','kafe','noun','n','кафе','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('café','cafe','','noun','m','café','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('caife','caife','','noun','m','caife','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('coffi','coffi','','noun','m','coffi','coffee','coffee','','','','{}',10);
            """
        guard sqlite3_exec(handle, schemaSQL, nil, nil, nil) == SQLITE_OK else {
            throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
        }
    }
}
