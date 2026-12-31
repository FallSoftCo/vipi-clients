import CryptoKit
import Foundation
import XCTest
@testable import VipiCore

final class StudioVoiceVpackTests: XCTestCase {
    private let ogg1 = Data([0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x01, 0x02])
    private let ogg2 = Data([0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x03, 0x04])
    private let ogg3 = Data([0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x05, 0x06])

    func testHumanReaderRejectsStudioV2AndLicense7() {
        let studioPack = buildVpack(version: 2, licenseId: 7, packKind: .core)
        XCTAssertThrowsError(try VpackReader.parse(studioPack)) { error in
            XCTAssertEqual(error as? VpackError, .unsupportedVersion)
        }
        XCTAssertThrowsError(try VpackReader.openVerified(mappedData: studioPack)) { error in
            XCTAssertEqual(error as? VpackError, .unsupportedVersion)
        }

        let v1Lic7 = buildVpack(version: 1, licenseId: 7, packKind: .core)
        XCTAssertThrowsError(try VpackReader.parse(v1Lic7)) { error in
            XCTAssertEqual(error as? VpackError, .disallowedLicense)
        }
        XCTAssertNil(VpackLicense.fromWire(7, allowStudio: false))
        XCTAssertEqual(VpackLicense.fromWire(7, allowStudio: true), .studioVoice)
    }

    func testStudioReaderParsesMultiVoiceAndRejectsCrossLoadAndBadCrc() throws {
        let bucket = buildVpack(version: 2, licenseId: 7, packKind: .bucket)
        let parsed = try VpackReader.parseStudio(bucket)
        XCTAssertTrue(parsed.isStudioPack)
        XCTAssertEqual(parsed.header.packKind, .bucket)
        XCTAssertEqual(parsed.speakers.count, 3)
        for spk in parsed.speakers {
            XCTAssertEqual(spk.license, .studioVoice)
            XCTAssertEqual(spk.license.spdxLabel, "Studio Voice")
        }
        let term = try XCTUnwrap(parsed.lookup("hola"))
        XCTAssertEqual(term.clips.count, 3)
        XCTAssertEqual(term.clips[0].accentCode, "es-419")
        XCTAssertEqual(term.clips[2].accentCode, "es-ES")
        XCTAssertEqual(parsed.readClipAudio(for: term.clips[0]), ogg1)
        XCTAssertEqual(parsed.readClipAudio(for: term.clips[1]), ogg2)
        XCTAssertEqual(parsed.readClipAudio(for: term.clips[2]), ogg3)

        let runtime = try VpackReader.openVerifiedStudio(mappedData: bucket)
        XCTAssertTrue(runtime.isStudioPack)
        XCTAssertEqual(runtime.lookup("hola")?.clips.count, 3)

        let humanV1 = buildVpack(version: 1, licenseId: 4, packKind: .bucket)
        XCTAssertThrowsError(try VpackReader.parseStudio(humanV1)) { error in
            XCTAssertEqual(error as? VpackError, .unsupportedVersion)
        }
        let badLic = buildVpack(version: 2, licenseId: 8, packKind: .bucket)
        XCTAssertThrowsError(try VpackReader.parseStudio(badLic)) { error in
            XCTAssertEqual(error as? VpackError, .disallowedLicense)
        }
        var corrupt = bucket
        corrupt[corrupt.count - 1] ^= 0xFF
        XCTAssertThrowsError(try VpackReader.parseStudio(corrupt)) { error in
            XCTAssertEqual(error as? VpackError, .checksumMismatch)
        }
    }

    func testCatalogParserDistinguishesStudioCatalog() throws {
        let sha = String(repeating: "a", count: 64)
        let studioJSON = """
            {
              "schema_version": 1,
              "pack_kind": "studio_tts",
              "vpack_version": 2,
              "source_id": "gemini_3_8_flash_tts",
              "license_id": 7,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [{
                "lang": "es",
                "pack_rev": 1,
                "core_pack": { "path": "studio-v1/es/es-core-v1-aaaaaaaa.vpack", "bytes": 1024, "sha256": "\(sha)" },
                "buckets": { "num_buckets": 64, "url_template": "studio-v1/es/b/{bucket_hex}.vpack" }
              }]
            }
            """
        let studio = try PronunciationCatalogParser.parse(studioJSON)
        XCTAssertTrue(studio.isStudioCatalog)
        XCTAssertEqual(studio.packKind, "studio_tts")
        XCTAssertEqual(studio.vpackVersion, 2)
        XCTAssertEqual(studio.licenseId, 7)

        let humanJSON = """
            {
              "schema_version": 1,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [{
                "lang": "es",
                "pack_rev": 1,
                "core_pack": { "path": "v1/es/es-core-v1-aaaaaaaa.vpack", "bytes": 1024, "sha256": "\(sha)" },
                "buckets": { "num_buckets": 64, "url_template": "v1/es/b/{bucket_hex}.vpack" }
              }]
            }
            """
        let human = try PronunciationCatalogParser.parse(humanJSON)
        XCTAssertFalse(human.isStudioCatalog)
        XCTAssertEqual(human.vpackVersion, 1)
    }

    func testCyclePolicyMixesHumanStudioAndHonestFallbackModes() {
        let bothCaps = PronunciationCapabilities(
            hasHumanPhrase: true,
            humanPhraseAccent: "es-MX",
            humanPhraseSpeaker: "carlos",
            totalWordCount: 1,
            matchedHumanWordCount: 1,
            hasNeuralTts: true,
            hasStudioPhrase: true,
            studioPhraseAccent: "es-419",
            studioPhraseSpeaker: "es-419-advisor-1",
            alternateStudioPhraseAccent: "es-ES",
            alternateStudioPhraseSpeaker: "es-es-techagent-5",
            matchedStudioWordCount: 1,
            matchedMixedWordCount: 1
        )
        let bothSteps = PronunciationPlaybackCyclePolicy.availableDecisions(for: bothCaps)
        XCTAssertEqual(
            bothSteps.map(\.mode),
            [
                .humanPhraseNormal,
                .humanSlow,
                .studioVoiceNormal,
                .studioVoiceSlow,
                .neuralTtsNormal,
                .neuralTtsSlow
            ]
        )
        XCTAssertEqual(bothSteps[2].accentLabel, "es-419")
        XCTAssertEqual(bothSteps[3].accentLabel, "es-ES")
        XCTAssertTrue(bothSteps[3].preferAlternateAccent)

        let studioOnlyCaps = PronunciationCapabilities(
            totalWordCount: 1,
            matchedHumanWordCount: 0,
            hasNeuralTts: true,
            hasStudioPhrase: true,
            studioPhraseAccent: "af",
            studioPhraseSpeaker: "kore",
            alternateStudioPhraseAccent: "af",
            alternateStudioPhraseSpeaker: "charon",
            matchedStudioWordCount: 1,
            matchedMixedWordCount: 1
        )
        let studioOnlySteps = PronunciationPlaybackCyclePolicy.availableDecisions(for: studioOnlyCaps)
        XCTAssertEqual(
            studioOnlySteps.map(\.mode),
            [.studioVoiceNormal, .studioVoiceSlow, .neuralTtsNormal, .neuralTtsSlow]
        )
        XCTAssertEqual(studioOnlySteps[0].speakerLabel, "kore")
        XCTAssertEqual(studioOnlySteps[1].speakerLabel, "charon")
        XCTAssertTrue(studioOnlySteps[1].preferAlternateAccent)

        let mixedSentenceCaps = PronunciationCapabilities(
            totalWordCount: 4,
            matchedHumanWordCount: 2,
            hasNeuralTts: true,
            matchedStudioWordCount: 2,
            matchedMixedWordCount: 4
        )
        XCTAssertFalse(PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(for: mixedSentenceCaps))
        XCTAssertTrue(PronunciationPlaybackCyclePolicy.meetsMixedWordCoverageThreshold(for: mixedSentenceCaps))
        let mixedSteps = PronunciationPlaybackCyclePolicy.availableDecisions(for: mixedSentenceCaps)
        XCTAssertEqual(mixedSteps[0].mode, .studioVoiceNormal)
        XCTAssertFalse(mixedSteps[0].usesWholePhraseClip)
    }

    func testIsStudioCatalogRequiresExactTriadPackKindVersionAndLicense7() {
        let valid = VpackCatalogManifest(
            schemaVersion: 1,
            cdnBaseUrl: "https://voices.mambovipi.app",
            generatedAt: nil,
            languages: [:],
            orderedLanguages: [],
            packKind: PronunciationCatalogParser.studioPackKind,
            vpackVersion: Int(VpackReader.studioFormatVersion),
            sourceId: "gemini_3_8_flash_tts",
            licenseId: Int(VpackLicense.studioVoice.rawValue)
        )
        XCTAssertTrue(valid.isStudioCatalog)

        let wrongLicense = VpackCatalogManifest(
            schemaVersion: 1,
            cdnBaseUrl: "https://voices.mambovipi.app",
            generatedAt: nil,
            languages: [:],
            orderedLanguages: [],
            packKind: PronunciationCatalogParser.studioPackKind,
            vpackVersion: Int(VpackReader.studioFormatVersion),
            sourceId: "gemini_3_8_flash_tts",
            licenseId: Int(VpackLicense.ccBy4_0.rawValue)
        )
        XCTAssertFalse(wrongLicense.isStudioCatalog)

        let nilLicense = VpackCatalogManifest(
            schemaVersion: 1,
            cdnBaseUrl: "https://voices.mambovipi.app",
            generatedAt: nil,
            languages: [:],
            orderedLanguages: [],
            packKind: PronunciationCatalogParser.studioPackKind,
            vpackVersion: Int(VpackReader.studioFormatVersion),
            sourceId: "gemini_3_8_flash_tts",
            licenseId: nil
        )
        XCTAssertFalse(nilLicense.isStudioCatalog)

        let wrongVersion = VpackCatalogManifest(
            schemaVersion: 1,
            cdnBaseUrl: "https://voices.mambovipi.app",
            generatedAt: nil,
            languages: [:],
            orderedLanguages: [],
            packKind: PronunciationCatalogParser.studioPackKind,
            vpackVersion: Int(VpackReader.formatVersion),
            sourceId: "gemini_3_8_flash_tts",
            licenseId: Int(VpackLicense.studioVoice.rawValue)
        )
        XCTAssertFalse(wrongVersion.isStudioCatalog)
    }

    func testStudioPhrasesCatalogEligibilityRoutingAndCyclePrioritization() throws {
        XCTAssertEqual(
            PronunciationCatalogParser.studioPhrasesCatalogPath,
            "studio-phrases-v1/catalog-v1.json"
        )
        XCTAssertEqual(
            PronunciationCatalogParser.studioPhrasesCatalogUrl,
            "https://voices.mambovipi.app/studio-phrases-v1/catalog-v1.json"
        )

        let sha = String(repeating: "b", count: 64)
        let phrasesJSON = """
            {
              "schema_version": 1,
              "pack_kind": "studio_tts",
              "vpack_version": 2,
              "source_id": "gemini_3_8_flash_tts",
              "license_id": 7,
              "cdn_base_url": "https://voices.mambovipi.app",
              "languages": [{
                "lang": "en",
                "pack_rev": 1,
                "core_pack": {
                  "path": "studio-phrases-v1/en/en-core-v1-7e8bc63d.vpack",
                  "bytes": 19495721,
                  "sha256": "\(sha)",
                  "terms": 5000,
                  "clips": 5000,
                  "speakers": 1
                },
                "buckets": {
                  "num_buckets": 64,
                  "emitted_buckets": 64,
                  "terms": 5000,
                  "clips": 10000,
                  "url_template": "studio-phrases-v1/en/b/{bucket_hex}.vpack"
                },
                "bloom": {
                  "path": "studio-phrases-v1/en/bloom-v1-b1cfb4bb.bin",
                  "bytes": 6297,
                  "sha256": "\(sha)"
                }
              }]
            }
            """
        let parsed = try PronunciationCatalogParser.parse(phrasesJSON)
        XCTAssertTrue(parsed.isStudioCatalog)
        XCTAssertTrue(parsed.isStudioPhrasesCatalog)
        let en = try XCTUnwrap(parsed.entry(for: "en"))
        XCTAssertEqual(en.buckets.numBuckets, 64)

        let enKey = PronunciationTextNormalizer.normalize("Have you seen it?", language: "en")
        XCTAssertEqual(enKey, "have you seen it")
        let enHex = VpackBucketKey.bucketHex(language: "en", canonicalKey: enKey, bucketCount: en.buckets.numBuckets)
        XCTAssertEqual(enHex, "00")
        XCTAssertEqual(try en.buckets.resolveBucketPath(bucketHex: enHex), "studio-phrases-v1/en/b/00.vpack")

        let esKey = PronunciationTextNormalizer.normalize("¿Eso está muy bien?", language: "es")
        XCTAssertEqual(esKey, "eso está muy bien")
        XCTAssertEqual(VpackBucketKey.bucketHex(language: "es", canonicalKey: esKey, bucketCount: 64), "00")

        let wordsJSON = phrasesJSON.replacingOccurrences(of: "studio-phrases-v1/", with: "studio-v1/")
        let parsedWords = try PronunciationCatalogParser.parse(wordsJSON)
        XCTAssertTrue(parsedWords.isStudioCatalog)
        XCTAssertFalse(parsedWords.isStudioPhrasesCatalog)

        XCTAssertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("", language: "en"))
        XCTAssertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("???", language: "en"))
        XCTAssertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("hola", language: "es"))
        XCTAssertFalse(PronunciationTextNormalizer.isEligibleStudioPhrase("hello!", language: "en"))
        XCTAssertTrue(PronunciationTextNormalizer.isEligibleStudioPhrase("¿Cómo estás?", language: "es"))
        XCTAssertTrue(PronunciationTextNormalizer.isEligibleStudioPhrase("Have you seen it?", language: "en"))
        XCTAssertTrue(
            PronunciationTextNormalizer.isEligibleStudioPhrase("Can you think of something better?", language: "en")
        )
        XCTAssertFalse(
            PronunciationTextNormalizer.isEligibleStudioPhrase(
                "Can you think of something much better?", language: "en")
        )

        let phraseCaps = PronunciationCapabilities(
            hasHumanPhrase: false,
            totalWordCount: 4,
            matchedHumanWordCount: 4,
            anchorWordAccent: "en-US",
            anchorWordSpeaker: "human1",
            hasNeuralTts: true,
            hasStudioPhrase: true,
            studioPhraseAccent: "en-US",
            studioPhraseSpeaker: "despina",
            alternateStudioPhraseAccent: "en-US",
            alternateStudioPhraseSpeaker: "algieba",
            matchedStudioWordCount: 0,
            matchedMixedWordCount: 4
        )
        let phraseSteps = PronunciationPlaybackCyclePolicy.availableDecisions(for: phraseCaps)
        XCTAssertEqual(
            phraseSteps.map(\.mode),
            [
                .studioVoiceNormal,
                .studioVoiceSlow,
                .humanWordsNormal,
                .humanSlow,
                .neuralTtsNormal,
                .neuralTtsSlow
            ]
        )
        XCTAssertTrue(phraseSteps[0].usesWholePhraseClip)
        XCTAssertEqual(phraseSteps[0].speakerLabel, "despina")
        XCTAssertFalse(phraseSteps[0].preferAlternateAccent)
        XCTAssertTrue(phraseSteps[1].usesWholePhraseClip)
        XCTAssertEqual(phraseSteps[1].speakerLabel, "algieba")
        XCTAssertTrue(phraseSteps[1].preferAlternateAccent)
        XCTAssertFalse(phraseSteps[2].usesWholePhraseClip)

        let humanPhraseCaps = PronunciationCapabilities(
            hasHumanPhrase: true,
            humanPhraseAccent: "en-GB",
            humanPhraseSpeaker: "alice",
            totalWordCount: 4,
            matchedHumanWordCount: 4,
            anchorWordAccent: "en-US",
            anchorWordSpeaker: "human1",
            hasNeuralTts: true,
            hasStudioPhrase: true,
            studioPhraseAccent: "en-US",
            studioPhraseSpeaker: "despina",
            alternateStudioPhraseAccent: "en-US",
            alternateStudioPhraseSpeaker: "algieba",
            matchedStudioWordCount: 0,
            matchedMixedWordCount: 4
        )
        let humanFirstSteps = PronunciationPlaybackCyclePolicy.availableDecisions(for: humanPhraseCaps)
        XCTAssertEqual(humanFirstSteps.first?.mode, .humanPhraseNormal)
    }

    private func buildVpack(version: UInt16, licenseId: UInt8, packKind: VpackPackKind) -> Data {
        var pool = Data()
        func intern(_ s: String) -> (Int, Int) {
            let b = Data(s.utf8)
            let off = pool.count
            pool.append(b)
            pool.append(0)
            return (off, b.count)
        }
        func appendLE16(_ d: inout Data, _ v: UInt16) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { d.append(contentsOf: $0) }
        }
        func appendLE32(_ d: inout Data, _ v: UInt32) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { d.append(contentsOf: $0) }
        }
        func appendLE64(_ d: inout Data, _ v: UInt64) {
            var le = v.littleEndian
            withUnsafeBytes(of: &le) { d.append(contentsOf: $0) }
        }

        let voices: [(String, String, Data)] = [
            ("es-419-advisor-1", "es-419", ogg1),
            ("es-419-advisor-10", "es-419", ogg2),
            ("es-es-techagent-5", "es-ES", ogg3)
        ]
        let src = intern("gemini_3_8_flash_tts")
        let url = intern("https://ai.google.dev/gemini-api/docs/speech-generation")
        var spkData = Data()
        var clpData = Data()
        var blob = Data()
        for (i, v) in voices.enumerated() {
            let nm = intern(v.0)
            appendLE32(&spkData, UInt32(nm.0))
            appendLE32(&spkData, UInt32(src.0))
            appendLE32(&spkData, UInt32(url.0))
            appendLE16(&spkData, UInt16(nm.1))
            appendLE16(&spkData, UInt16(src.1))
            appendLE16(&spkData, UInt16(url.1))
            appendLE16(&spkData, 200)
            spkData.append(licenseId)
            spkData.append(2)
            appendLE16(&spkData, 0)

            let sl = intern("v\(i + 1):\(v.0)")
            let rel = blob.count
            blob.append(v.2)
            appendLE32(&clpData, UInt32(rel))
            appendLE32(&clpData, UInt32(v.2.count))
            appendLE32(&clpData, UInt32(sl.0))
            appendLE16(&clpData, UInt16(i))
            appendLE16(&clpData, 600)
            appendLE16(&clpData, 70)
            appendLE16(&clpData, 530)
            appendLE16(&clpData, UInt16(bitPattern: -4891))
            appendLE16(&clpData, 200)
            clpData.append(UInt8(sl.1))
            clpData.append(i == 0 ? 1 : 0)
            var accent = Data(v.1.utf8.prefix(6))
            while accent.count < 6 { accent.append(0) }
            clpData.append(accent)
        }

        let ks = intern("hola")
        let ms = intern("hola\u{1F}\u{1F}hola")
        let digest = Array(SHA256.hash(data: Data("es:hola".utf8)))
        var hash: UInt64 = 0
        for b in digest.prefix(8) { hash = (hash << 8) | UInt64(b) }
        var termData = Data()
        appendLE64(&termData, hash)
        appendLE32(&termData, UInt32(ks.0))
        appendLE16(&termData, UInt16(ks.1))
        appendLE16(&termData, UInt16(voices.count))
        appendLE32(&termData, 0)
        appendLE32(&termData, UInt32(ms.0))
        appendLE16(&termData, UInt16(ms.1))
        appendLE16(&termData, 0)
        appendLE32(&termData, 0)

        let pad = (4 - (pool.count & 3)) & 3
        let termOff = 64
        let clipOff = termOff + 32
        let spkOff = clipOff + voices.count * 32
        let strOff = spkOff + voices.count * 24
        let blobOff = strOff + pool.count + pad
        let total = blobOff + blob.count

        var out = Data()
        out.append(contentsOf: [0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A])
        appendLE16(&out, version)
        appendLE16(&out, packKind.rawValue)
        var langB = Data("es".utf8)
        while langB.count < 8 { langB.append(0) }
        out.append(langB)
        appendLE32(&out, 1)
        appendLE32(&out, 1)
        appendLE32(&out, UInt32(voices.count))
        appendLE32(&out, UInt32(voices.count))
        appendLE32(&out, UInt32(termOff))
        appendLE32(&out, UInt32(clipOff))
        appendLE32(&out, UInt32(spkOff))
        appendLE32(&out, UInt32(strOff))
        appendLE32(&out, UInt32(blobOff))
        appendLE32(&out, UInt32(total))
        appendLE32(&out, 0)
        out.append(termData)
        out.append(clpData)
        out.append(spkData)
        out.append(pool)
        out.append(Data(repeating: 0, count: pad))
        out.append(blob)

        var crc = VpackCrc32c.update(0xFFFF_FFFF, data: out, offset: 0, length: 60)
        crc = VpackCrc32c.update(crc, data: out, offset: 64, length: out.count - 64)
        var fin = VpackCrc32c.finalize(crc).littleEndian
        withUnsafeBytes(of: &fin) { out.replaceSubrange(60..<64, with: $0) }
        return out
    }

    func testFormatRegionalAccentLabelCoversAll29ShippedAndNewAccents() {
        let expected: [(String, String)] = [
            ("es-MX", "Mexico"),
            ("es-AR", "Argentina"),
            ("es-CO", "Colombia"),
            ("es-ES", "Spain"),
            ("es-419", "Latin America"),
            ("ar-EG", "Egypt"),
            ("ar-LB", "Lebanon"),
            ("ar-MA", "Morocco"),
            ("ar-SA", "Saudi Arabia"),
            ("ar-001", "Modern Standard"),
            ("nl-BE", "Belgium"),
            ("nl-NL", "Netherlands"),
            ("zh-TW", "Taiwan"),
            ("zh-CN", "China"),
            ("de-AT", "Austria"),
            ("de-CH", "Switzerland"),
            ("de-DE", "Germany"),
            ("fr-CA", "Canada"),
            ("fr-FR", "France"),
            ("pt-PT", "Portugal"),
            ("pt-BR", "Brazil"),
            ("en-US", "US"),
            ("en-GB", "UK"),
            ("en-AU", "Australia"),
            ("en-IN", "India"),
            ("en-CA", "Canada"),
            ("en-IE", "Ireland"),
            ("en-NZ", "New Zealand"),
            ("en-ZA", "South Africa")
        ]
        for (tag, label) in expected {
            XCTAssertEqual(
                PronunciationTextNormalizer.formatRegionalAccentLabel(tag),
                label,
                "Unexpected regional label for \(tag)"
            )
            XCTAssertNotEqual(PronunciationTextNormalizer.formatRegionalAccentLabel(tag), tag)
        }
        XCTAssertEqual(PronunciationTextNormalizer.formatRegionalAccentLabel("ar_MA"), "Morocco")
        XCTAssertEqual(PronunciationTextNormalizer.formatRegionalAccentLabel("zh-Hant-TW"), "Taiwan")
        XCTAssertEqual(PronunciationTextNormalizer.formatRegionalAccentLabel("es-CL"), "Chile")
        XCTAssertNil(PronunciationTextNormalizer.formatRegionalAccentLabel("es"))
        XCTAssertNil(PronunciationTextNormalizer.formatRegionalAccentLabel("en"))
        XCTAssertNil(PronunciationTextNormalizer.formatRegionalAccentLabel(""))
        XCTAssertNil(PronunciationTextNormalizer.formatRegionalAccentLabel(nil))
    }
}
