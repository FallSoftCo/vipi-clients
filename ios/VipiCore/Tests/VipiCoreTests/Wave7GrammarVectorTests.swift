import CryptoKit
import Foundation
import SQLite3
import XCTest

@testable import VipiCore

final class Wave7GrammarVectorTests: XCTestCase {
    private static let repoRoot: URL = {
        URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
    }()

    private static let wave7Specs:
        [(lang: String, vectorFile: String, packFile: String, expectedCount: Int, isRtl: Bool)] = [
            ("th", "thai-grammar-vectors-v1.json", "thai-grammar-v1.sqlite", 6, false),
            ("bn", "bengali-grammar-vectors-v1.json", "bengali-grammar-v1.sqlite", 6, false),
            ("ta", "tamil-grammar-vectors-v1.json", "tamil-grammar-v1.sqlite", 6, false),
            ("te", "telugu-grammar-vectors-v1.json", "telugu-grammar-v1.sqlite", 6, false),
            ("mr", "marathi-grammar-vectors-v1.json", "marathi-grammar-v1.sqlite", 6, false),
            ("gu", "gujarati-grammar-vectors-v1.json", "gujarati-grammar-v1.sqlite", 6, false),
            ("kn", "kannada-grammar-vectors-v1.json", "kannada-grammar-v1.sqlite", 6, false),
            ("ml", "malayalam-grammar-vectors-v1.json", "malayalam-grammar-v1.sqlite", 6, false),
            ("ka", "ka-grammar-vectors-v1.json", "georgian-grammar-v1.sqlite", 5, false),
            ("ug", "ug-grammar-vectors-v1.json", "uyghur-grammar-v1.sqlite", 5, true),
            ("eo", "eo-grammar-vectors-v1.json", "esperanto-grammar-v1.sqlite", 5, false),
            ("ht", "ht-grammar-vectors-v1.json", "haitian-creole-grammar-v1.sqlite", 5, false),
            ("mt", "mt-grammar-vectors-v1.json", "maltese-grammar-v1.sqlite", 5, false)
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

    func testWave7BundledCatalogPinsAnd73VectorManifest() throws {
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        XCTAssertEqual(bundled.packCount, 65)
        XCTAssertEqual(bundled.packs.count, 65)
        XCTAssertEqual(bundled.totalGzipBytes, 477_068_653)
        XCTAssertEqual(bundled.totalRawBytes, 1_617_375_232)
        XCTAssertEqual(GrammarLanguage.allCases.count, 65)
        XCTAssertTrue(GrammarLanguage.ug.isRTL)

        for spec in Self.wave7Specs {
            let entry = try XCTUnwrap(bundled.pack(for: spec.lang), "Missing Wave 7 catalog pin for \(spec.lang)")
            XCTAssertTrue(entry.zeroGplLgplNc, "\(spec.lang) must satisfy zero_gpl_lgpl_nc")
            XCTAssertEqual(entry.sha256.count, 64)
            XCTAssertEqual(entry.gzipSha256.count, 64)
            XCTAssertGreaterThan(entry.bytes, entry.gzipBytes)
            let stem = spec.packFile.replacingOccurrences(of: ".sqlite", with: "")
            XCTAssertTrue(
                entry.path.hasPrefix("grammar-v1/\(spec.lang)/\(stem)-") && entry.path.hasSuffix(".sqlite.gz"),
                "Unexpected CDN path for \(spec.lang): \(entry.path)"
            )
            XCTAssertEqual(GrammarLanguage.resolve(spec.lang)?.isRTL, spec.isRtl, "\(spec.lang) isRTL")
        }

        // Existing 52-pack Wave 1-6 subset must validate cleanly against the 65-pack bundled catalog pin.
        let wave7Langs = Set(Self.wave7Specs.map(\.lang))
        let prevPacks = bundled.packs.filter { !wave7Langs.contains($0.language) }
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
        for spec in Self.wave7Specs {
            let vecURL = grammarDir.appendingPathComponent(spec.vectorFile)
            let obj = try XCTUnwrap(JSONSerialization.jsonObject(with: try Data(contentsOf: vecURL)) as? [String: Any])
            let vectors = try XCTUnwrap(obj["vectors"] as? [[String: Any]])
            XCTAssertEqual(vectors.count, spec.expectedCount, "\(spec.lang) vector count")
            totalVectors += vectors.count
        }
        XCTAssertEqual(totalVectors, 73)
    }

    func testAll73Wave7GoldenVectorsGzipPinsAnd650CrossLanguageMatrix() async throws {
        let packsDir = try resolveWave7PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let grammarDir = Self.repoRoot.appendingPathComponent("qa/protocol/grammar")
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w7-decomp-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let engine = GrammarEngine()
        var verifiedVectors = 0

        for spec in Self.wave7Specs {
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
                try await verifySingleVector(engine: engine, lang: spec.lang, isRtl: spec.isRtl, vector: vector)
                verifiedVectors += 1
            }
            try await verifyLanguageSpecificInvariants(engine: engine, lang: spec.lang)
        }

        await engine.closeAll()
        XCTAssertEqual(verifiedVectors, 73)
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
        case "th":
            let msg = try await engine.explain(text: "ฉันกำลังอ่านหนังสือสองเล่มที่บ้านแล้วค่ะ", language: "th")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["กำลัง"]?.lemma, "กำลัง")
            XCTAssertEqual(byRaw["เล่ม"]?.lemma, "เล่ม")
            XCTAssertEqual(byRaw["หนังสือ"]?.reading, "nangsue")
            XCTAssertTrue(msg.constructions.contains { $0.type == "classifier_phrase" })
            XCTAssertTrue(msg.constructions.contains { $0.type == "politeness_particle" })
        case "bn":
            let msg = try await engine.explain(
                text: "বইটা টেবিলের উপরে আছে এবং আমি ছেলেটাকে নতুন বইগুলো দিলাম।", language: "bn")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["বইটা"]?.lemma, "বই")
            XCTAssertEqual(byRaw["টেবিলের"]?.lemma, "টেবিল")
            XCTAssertEqual(byRaw["ছেলেটাকে"]?.lemma, "ছেলে")
            XCTAssertTrue(msg.constructions.contains { $0.type == "classifier_enclitic" })
        case "ta":
            let msg = try await engine.explain(
                text: "இந்தப் பையன் அந்தப் புத்தகத்தைப் படித்தான் மற்றும் வீட்டுக்குப் போனான்.", language: "ta")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["இந்தப்"]?.lemma, "இந்த")
            XCTAssertEqual(byRaw["புத்தகத்தைப்"]?.lemma, "புத்தகம்")
            XCTAssertEqual(byRaw["படித்தான்"]?.lemma, "படி")
            XCTAssertTrue(msg.constructions.contains { $0.type == "vallinam_sandhi_doubling" })
        case "te":
            let msg = try await engine.explain(
                text: "ఆ మనుషులు ఇంటికి వెళ్తున్నారు మరియు నేను పుస్తకాన్ని చదువుతున్నాను.", language: "te")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["మనుషులు"]?.lemma, "మనిషి")
            XCTAssertEqual(byRaw["ఇంటికి"]?.lemma, "ఇల్లు")
            XCTAssertEqual(byRaw["పుస్తకాన్ని"]?.lemma, "పుస్తకం")
            XCTAssertTrue(msg.constructions.contains { $0.type == "telugu_vowel_harmony" })
        case "mr":
            let msg = try await engine.explain(
                text: "मुलाने काल एक नवीन पुस्तक वाचले आणि तू सगळे काम केलेस!", language: "mr")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["मुलाने"]?.lemma, "मुलगा")
            XCTAssertEqual(byRaw["वाचले"]?.lemma, "वाचणे")
            XCTAssertEqual(byRaw["केलेस"]?.lemma, "करणे")
            XCTAssertTrue(msg.constructions.contains { $0.type == "split_ergative_ne" })
        case "gu":
            let msg = try await engine.explain(
                text: "મેં આજે સવારે ગરમ ચા પીધી અને છોકરીએ બધું કામ સમયસર કર્યું.", language: "gu")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["મેં"]?.lemma, "હું")
            XCTAssertEqual(byRaw["છોકરીએ"]?.lemma, "છોકરી")
            XCTAssertEqual(byRaw["કર્યું"]?.lemma, "કરવું")
            XCTAssertTrue(msg.constructions.contains { $0.type == "ergative_e_agreement" })
        case "kn":
            let msg = try await engine.explain(
                text: "ನಾನು ಹೊಸ ಪುಸ್ತಕವನ್ನು ಓದಿದೆ; ನನ್ನ ಸ್ನೇಹಿತ ಈಗ ಮನೆಯಲ್ಲಿ ಇದ್ದಾನೆ.", language: "kn")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["ಪುಸ್ತಕವನ್ನು"]?.lemma, "ಪುಸ್ತಕ")
            XCTAssertEqual(byRaw["ಮನೆಯಲ್ಲಿ"]?.lemma, "ಮನೆ")
            XCTAssertEqual(byRaw["ಓದಿದೆ"]?.lemma, "ಓದು")
            XCTAssertTrue(msg.constructions.contains { $0.type == "vibhakti_case_chain" })
        case "ml":
            let msg = try await engine.explain(
                text: "ഞാൻ ഇന്ന് പോകുന്നു, നീ നാളെ പോകും, അവൻ ഇന്നലെ വന്നു, അവളും വരും!", language: "ml")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["പോകുന്നു"]?.lemma, "പോകുക")
            XCTAssertEqual(byRaw["വന്നു"]?.lemma, "വരിക")
            XCTAssertEqual(byRaw["അവളും"]?.lemma, "അവൾ")
            XCTAssertTrue(msg.constructions.contains { $0.type == "chillu_consonant" })
        case "ka":
            let msg = try await engine.explain(
                text: "მეგობარმა წერილი დაწერა და გიორგიმ წიგნი წაიკითხა, მე კი დღეს ვმუშაობ.", language: "ka")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["მეგობარმა"]?.lemma, "მეგობარი")
            XCTAssertEqual(byRaw["გიორგიმ"]?.lemma, "გიორგი")
            XCTAssertEqual(byRaw["მეგობარმა"]?.reading, "megobarma")
            XCTAssertTrue(msg.constructions.contains { $0.type == "split_ergative_agent_ka" })
        case "ug":
            let msg = try await engine.explain(
                text: "بالىلار مەكتەپتە كىتابلىرىنى ئوقۇدى؛ دوستۇمنىڭ ئۆيى شەھەرنىڭ مەركىزىدە.", language: "ug")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertTrue(msg.isRtl)
            XCTAssertEqual(byRaw["بالىلار"]?.lemma, "بالا")
            XCTAssertEqual(byRaw["مەكتەپتە"]?.lemma, "مەكتەپ")
            XCTAssertEqual(byRaw["كىتابلىرىنى"]?.lemma, "كىتاب")
            XCTAssertEqual(byRaw["بالىلار"]?.reading, "balilar")
            XCTAssertTrue(msg.constructions.contains { $0.type == "vowel_raising_ug" })
        case "eo":
            let msg = try await engine.explain(
                text: "Miaj bonaj amikoj legas belajn novajn librojn kaj li malfermis la pordon ĉi tie.",
                language: "eo"
            )
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["amikoj"]?.lemma, "amiko")
            XCTAssertEqual(byRaw["librojn"]?.lemma, "libro")
            XCTAssertEqual(byRaw["malfermis"]?.lemma, "malfermi")
            XCTAssertTrue(msg.constructions.contains { $0.type == "accusative_n_eo" })
            XCTAssertTrue(msg.constructions.contains { $0.type == "derivational_affix_eo" })
        case "ht":
            let msg = try await engine.explain(
                text: "Se kouri m ap kouri jodi a; liv la sou tab la epi timoun yo nan lekòl la.", language: "ht")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["m"]?.lemma, "mwen")
            XCTAssertEqual(byRaw["a"]?.lemma, "la")
            XCTAssertTrue(msg.constructions.contains { $0.type == "predicate_cleft_ht" })
            XCTAssertTrue(msg.constructions.contains { $0.type == "postposed_determiner_ht" })
        case "mt":
            let msg = try await engine.explain(
                text: "Ix-xemx tiddi fuq id-dar; ma nafx fejn hu u għaddew jumejn.", language: "mt")
            let byRaw = Self.entriesByRaw(msg)
            XCTAssertEqual(byRaw["Ix-"]?.lemma, "il-")
            XCTAssertEqual(byRaw["nafx"]?.lemma, "naf")
            XCTAssertEqual(byRaw["jumejn"]?.lemma, "jum")
            XCTAssertTrue(msg.constructions.contains { $0.type == "sun_letter_assimilation_mt" })
            XCTAssertTrue(msg.constructions.contains { $0.type == "circumfix_negation_ma_x_mt" })
        default:
            break
        }
    }

    private func verifySingleVector(
        engine: GrammarEngine,
        lang: String,
        isRtl: Bool,
        vector: [String: Any]
    ) async throws {
        let name = vector["name"] as? String ?? "unnamed"
        let input = try XCTUnwrap(vector["input"] as? String, "\(lang)/\(name)")
        let nsInput = input as NSString
        let msg = try await engine.explain(text: input, language: lang)

        XCTAssertEqual(msg.lang, lang, "\(lang)/\(name) lang")
        XCTAssertEqual(msg.isRtl, isRtl, "\(lang)/\(name) isRtl")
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

    func testWave7TenThousandCharAdversarialStressAndUtf16Offsets() async throws {
        let packsDir = try resolveWave7PacksDir()
        let catalogURL = Self.repoRoot.appendingPathComponent("data/grammar/grammar-catalog-v1.json")
        let bundled = try GrammarCatalogParser.parse(try Data(contentsOf: catalogURL))
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w7-stress-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: tempDir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let engine = GrammarEngine()
        for spec in Self.wave7Specs {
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
            ("th", String(repeating: "สวัสดีครับขอบคุณมาก ", count: 520) + "หนังสือ"),
            ("bn", String(repeating: "বইগুলো টেবিলের ", count: 700) + "ছেলেটাকে"),
            ("ta", String(repeating: "புத்தகத்தைப் வீட்டுக்குப் ", count: 420) + "படித்தான்"),
            ("te", String(repeating: "పుస్తకాన్ని చదువుతున్నాను ", count: 410) + "ఇంటికి"),
            ("mr", String(repeating: "मुलाने कामासाठी ", count: 650) + "पुस्तक"),
            ("gu", String(repeating: "અમદાવાદમાં ટ્રેનથી ", count: 560) + "છોકરીએ"),
            ("kn", String(repeating: "ಪುಸ್ತಕವನ್ನು ಮನೆಯಲ್ಲಿ ", count: 480) + "ಓದಿದೆ"),
            ("ml", String(repeating: "പോകുന്നു അവളും ", count: 700) + "നാളെ"),
            ("ka", String(repeating: "მეგობარმა წაიკითხა ", count: 540) + "წიგნი"),
            ("ug", String(repeating: "كىتابلىرىنى مەكتەپتە ", count: 500) + "بالىلار"),
            ("eo", String(repeating: "malfermis librojn ", count: 580) + "amikoj"),
            ("ht", String(repeating: "timoun yo lekòl la ", count: 540) + "kouri"),
            ("mt", String(repeating: "ix-xemx m'għandix ", count: 580) + "jumejn")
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
            ("th", "🐘 @somchai https://vipi.app/th ฉันกำลังอ่านหนังสืออยู่ที่บ้านครับ!"),
            ("bn", "🐯 @rahul https://vipi.app/bn বইটা টেবিলের উপরে আছে!"),
            ("ta", "🪷 @kumar https://vipi.app/ta இந்தப் பையன் புத்தகத்தைப் படித்தான்!"),
            ("te", "🌺 @ravi https://vipi.app/te నేను పుస్తకాన్ని చదువుతున్నాను!"),
            ("mr", "🏔️ @amit https://vipi.app/mr मुलाने नवीन पुस्तक वाचले!"),
            ("gu", "🦁 @raj https://vipi.app/gu અમે ટ્રેનથી અમદાવાદમાં આવ્યા!"),
            ("kn", "🌿 @kiran https://vipi.app/kn ನಾನು ಹೊಸ ಪುಸ್ತಕವನ್ನು ಓದಿದೆ!"),
            ("ml", "🥥 @arun https://vipi.app/ml ഞാൻ ഇന്ന് പോകുന്നു!"),
            ("ka", "🍇 @giorgi https://vipi.app/ka მეგობარმა წერილი დაწერა!"),
            ("ug", "🌙 @alim https://vipi.app/ug بالىلار مەكتەپتە كىتاب ئوقۇدى!"),
            ("eo", "⭐ @klara https://vipi.app/eo Miaj bonaj amikoj legas librojn ĉi tie!"),
            ("ht", "🌴 @jean https://vipi.app/ht Liv la sou tab la epi timoun yo nan lekòl la!"),
            ("mt", "☀️ @mark https://vipi.app/mt Ix-xemx tiddi fuq id-dar u ma nafx fejn hu!")
        ]

        for (lang, text) in mixedUtf16Inputs {
            let msg = try await engine.explain(text: text, language: lang)
            XCTAssertEqual(msg.tokens.filter { $0.kind == "protected" }.count, 2, "\(lang) protected @handle + URL")
            assertExactUtf16Spans(input: text, tokens: msg.tokens, label: "\(lang)-utf16")
        }

        await engine.closeAll()
    }

    func testWave7LegacyV6SchemaWithoutUsageNotesReadingNormWordFreqOrIsColloquial() async throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-w7-legacy-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let legacyDB = dir.appendingPathComponent("legacy-v6.sqlite")
        try Self.createLegacyV6Database(at: legacyDB)

        let engine = GrammarEngine()
        let probes: [(String, String)] = [
            ("th", "กาแฟ"),
            ("bn", "কফি"),
            ("ta", "காபி"),
            ("te", "కాఫీ"),
            ("mr", "कॉफी"),
            ("gu", "કોફી"),
            ("kn", "ಕಾಫಿ"),
            ("ml", "കാപ്പി"),
            ("ka", "ყავა"),
            ("ug", "قەھۋە"),
            ("eo", "kafo"),
            ("ht", "kafe"),
            ("mt", "kafè")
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
            "Expected compiled Wave 7 pack (.sqlite or .sqlite.gz) at \(gzURL.path)"
        )
        let outURL = tempDir.appendingPathComponent(packFile)
        _ = try GrammarGzip.decompressFile(
            from: gzURL,
            to: outURL,
            maxOutputBytes: max(pinned.bytes, 128 * 1024 * 1024)
        )
        return outURL
    }

    private func resolveWave7PacksDir() throws -> URL {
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
            throw XCTSkip("Set VIPI_GRAMMAR_PACKS_DIR to run Wave 7 live SQLite verification")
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
            INSERT INTO lexicon VALUES ('กาแฟ','กาแฟ','kafae','noun','','กาแฟ','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('কফি','কফি','kaphi','noun','','কফি','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('காபி','காபி','kāpi','noun','','காபி','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('కాఫీ','కాఫీ','kāphī','noun','','కాఫీ','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('कॉफी','कॉफी','kŏphī','noun','','कॉफी','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('કોફી','કોફી','kophī','noun','','કોફી','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('ಕಾಫಿ','ಕಾಫಿ','kāphi','noun','','ಕಾಫಿ','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('കാപ്പി','കാപ്പി','kāppi','noun','','കാപ്പി','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('ყავა','ყავა','qʼava','noun','','ყავა','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('قەھۋە','قەھۋە','qehwe','noun','','قەھۋە','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('kafo','kafo','','noun','','kafo','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('kafe','kafe','','noun','','kafe','coffee','coffee','','','','{}',10);
            INSERT INTO lexicon VALUES ('kafè','kafe','','noun','','kafè','coffee','coffee','','','','{}',10);
            """
        guard sqlite3_exec(handle, schemaSQL, nil, nil, nil) == SQLITE_OK else {
            throw GrammarError.databaseQueryFailed(code: sqlite3_errcode(handle))
        }
    }
}
