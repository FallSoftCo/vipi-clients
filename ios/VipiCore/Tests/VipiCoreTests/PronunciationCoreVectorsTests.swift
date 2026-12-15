import CryptoKit
import Foundation
import VipiCore
import XCTest

/// Verifies every canonical vector in `qa/protocol/pronunciation-vectors-v1.json` (shared with
/// Android `:core:test`) against the pure Swift `VipiCore` pronunciation engine.
final class PronunciationCoreVectorsTests: XCTestCase {
    private static func loadVectors() throws -> [String: Any] {
        let fileURL = URL(fileURLWithPath: #filePath)
        let repoRoot =
            fileURL
            .deletingLastPathComponent()  // VipiCoreTests
            .deletingLastPathComponent()  // Tests
            .deletingLastPathComponent()  // VipiCore
            .deletingLastPathComponent()  // ios
            .deletingLastPathComponent()  // repo root
        let fixtureURL =
            repoRoot
            .appendingPathComponent("qa")
            .appendingPathComponent("protocol")
            .appendingPathComponent("pronunciation-vectors-v1.json")
        let data = try Data(contentsOf: fixtureURL)
        return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
    }

    private static func hexToData(_ hex: String) -> Data {
        var bytes: [UInt8] = []
        bytes.reserveCapacity(hex.count / 2)
        var idx = hex.startIndex
        while idx < hex.endIndex {
            let next = hex.index(idx, offsetBy: 2)
            bytes.append(UInt8(hex[idx..<next], radix: 16)!)
            idx = next
        }
        return Data(bytes)
    }

    private static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    func testCrc32cVectorsMatchCanonicalCastagnoli() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["crc32c_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 4)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let inputHex = try XCTUnwrap(entry["input_hex"] as? String)
            let expected = try XCTUnwrap((entry["expected_crc32c"] as? NSNumber)?.uint32Value)
            XCTAssertEqual(VpackCrc32c.compute(Self.hexToData(inputHex)), expected, "crc32c case=\(name)")
        }
    }

    func testNormalizationAndCandidatesMatchAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["normalization_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 35)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let lang = try XCTUnwrap(entry["language"] as? String)
            let expectedBaseLang = try XCTUnwrap(entry["canonical_language"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expectedCanonical = try XCTUnwrap(entry["expected_canonical"] as? String)
            let expectedCandidates = try XCTUnwrap(entry["expected_candidates"] as? [String])

            XCTAssertEqual(
                PronunciationTextNormalizer.canonicalizeLanguage(lang),
                expectedBaseLang,
                "canonicalLanguage case=\(name)"
            )
            XCTAssertEqual(
                PronunciationTextNormalizer.normalize(input, language: lang),
                expectedCanonical,
                "normalize case=\(name)"
            )
            XCTAssertEqual(
                PronunciationTextNormalizer.lookupCandidates(input, language: lang),
                expectedCandidates,
                "lookupCandidates case=\(name)"
            )
        }
    }

    func testTokenizationAndPunctuationPausesMatchAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let cases = try XCTUnwrap(root["tokenization_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(cases.count, 7)
        for entry in cases {
            let name = try XCTUnwrap(entry["name"] as? String)
            let lang = try XCTUnwrap(entry["language"] as? String)
            let input = try XCTUnwrap(entry["input"] as? String)
            let expectedSpans = try XCTUnwrap(entry["expected_spans"] as? [[String: Any]])
            let actualSpans = PronunciationTextNormalizer.tokenize(input, language: lang)

            XCTAssertEqual(actualSpans.count, expectedSpans.count, "span count case=\(name)")
            for i in expectedSpans.indices {
                let e = expectedSpans[i]
                let a = actualSpans[i]
                XCTAssertEqual(a.token, e["token"] as? String, "token[\(i)] case=\(name)")
                XCTAssertEqual(a.startUTF16, (e["start_utf16"] as? NSNumber)?.intValue, "start[\(i)] case=\(name)")
                XCTAssertEqual(a.endUTF16, (e["end_utf16"] as? NSNumber)?.intValue, "end[\(i)] case=\(name)")
                XCTAssertEqual(a.utf16Range, a.startUTF16..<a.endUTF16)
                XCTAssertEqual(a.canonicalKey, e["canonical_key"] as? String, "key[\(i)] case=\(name)")
                XCTAssertEqual(a.punctuationAfter, e["punctuation_after"] as? String, "punct[\(i)] case=\(name)")
                XCTAssertEqual(
                    a.pauseNormalMs,
                    (e["pause_normal_ms"] as? NSNumber)?.intValue,
                    "pauseNormal[\(i)] case=\(name)"
                )
                XCTAssertEqual(
                    a.pauseSlowMs,
                    (e["pause_slow_ms"] as? NSNumber)?.intValue,
                    "pauseSlow[\(i)] case=\(name)"
                )
            }
        }

        // Extra P2-4A edge guards: orphan combining marks cannot start tokens, and variation
        // selectors (U+FE00..U+FE0F, U+E0100..U+E01EF) are never absorbed into word tokens.
        let orphanMarkSpans = PronunciationTextNormalizer.tokenize("\u{0301}hola", language: "es")
        XCTAssertEqual(orphanMarkSpans.count, 1)
        XCTAssertEqual(orphanMarkSpans[0].token, "hola")
        XCTAssertEqual(orphanMarkSpans[0].startUTF16, 1)
        XCTAssertEqual(orphanMarkSpans[0].endUTF16, 5)

        let trailingVsSpans = PronunciationTextNormalizer.tokenize("a\u{FE0F} b\u{E0100}", language: "es")
        XCTAssertEqual(trailingVsSpans.count, 2)
        XCTAssertEqual(trailingVsSpans[0].token, "a")
        XCTAssertEqual(trailingVsSpans[0].startUTF16, 0)
        XCTAssertEqual(trailingVsSpans[0].endUTF16, 1)
        XCTAssertEqual(trailingVsSpans[1].token, "b")
        XCTAssertEqual(trailingVsSpans[1].startUTF16, 3)
        XCTAssertEqual(trailingVsSpans[1].endUTF16, 4)
    }

    func testBucketCountAndKeyHashingMatchAllGoldenVectors() throws {
        let root = try Self.loadVectors()
        let countCases = try XCTUnwrap(root["bucket_count_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(countCases.count, 6)
        for entry in countCases {
            let n = try XCTUnwrap((entry["catalog_term_count"] as? NSNumber)?.intValue)
            let k = try XCTUnwrap((entry["target_k"] as? NSNumber)?.intValue)
            let expected = try XCTUnwrap((entry["expected_bucket_count"] as? NSNumber)?.intValue)
            XCTAssertEqual(VpackBucketKey.recommendedBucketCount(catalogTermCount: n, targetK: k), expected)
        }

        let keyCases = try XCTUnwrap(root["bucket_key_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(keyCases.count, 6)
        for entry in keyCases {
            let lang = try XCTUnwrap(entry["language"] as? String)
            let key = try XCTUnwrap(entry["canonical_key"] as? String)
            let bucketCount = try XCTUnwrap((entry["bucket_count"] as? NSNumber)?.intValue)
            let h64 = VpackBucketKey.termKeyHash64(language: lang, canonicalKey: key)
            XCTAssertEqual(String(format: "%016llx", h64), entry["expected_key_hash64_hex"] as? String)
            XCTAssertEqual(String(h64), entry["expected_key_hash64_u64"] as? String)
            XCTAssertEqual(
                VpackBucketKey.bucketIndex(language: lang, canonicalKey: key, bucketCount: bucketCount),
                (entry["expected_bucket_index"] as? NSNumber)?.intValue
            )
            XCTAssertEqual(
                VpackBucketKey.bucketHex(language: lang, canonicalKey: key, bucketCount: bucketCount),
                entry["expected_bucket_hex"] as? String
            )
            XCTAssertEqual(
                VpackBucketKey.bucketPath(language: lang, canonicalKey: key, bucketCount: bucketCount),
                entry["expected_bucket_path"] as? String
            )
        }
    }

    func testBloomFilterParsingProbingEncodingAndNegativeFixturesMatch() throws {
        let root = try Self.loadVectors()
        let section = try XCTUnwrap(root["bloom_filter_vectors"] as? [String: Any])
        let lang = try XCTUnwrap(section["language"] as? String)
        let rawBlob = Self.hexToData(try XCTUnwrap(section["blob_hex"] as? String))
        let filter = try VpackBloomFilter.parse(rawBlob)
        XCTAssertEqual(filter.bitCount, (section["bit_count"] as? NSNumber)?.intValue)
        XCTAssertEqual(filter.hashCount, (section["hash_count"] as? NSNumber)?.intValue)

        let presentKeys = try XCTUnwrap(section["present_keys"] as? [String])
        for key in presentKeys {
            XCTAssertTrue(filter.mightContain(language: lang, canonicalKey: key), "Expected Bloom hit for \(key)")
        }
        let absentKeys = try XCTUnwrap(section["absent_keys"] as? [String])
        for key in absentKeys {
            XCTAssertFalse(filter.mightContain(language: lang, canonicalKey: key), "Expected Bloom miss for \(key)")
        }

        let rebuilt = VpackBloomFilter.build(
            language: lang,
            canonicalKeys: presentKeys,
            bitCount: filter.bitCount,
            hashCount: filter.hashCount
        )
        XCTAssertEqual(rebuilt.encode(), rawBlob)

        // Non-power-of-2 Bloom golden vectors (P0-5A: catches unsigned 64-bit wraparound bugs!).
        let additional = try XCTUnwrap(section["additional_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(additional.count, 2)
        for extra in additional {
            let extraName = try XCTUnwrap(extra["name"] as? String)
            let extraLang = try XCTUnwrap(extra["language"] as? String)
            let extraBitCount = try XCTUnwrap((extra["bit_count"] as? NSNumber)?.intValue)
            let extraHashCount = try XCTUnwrap((extra["hash_count"] as? NSNumber)?.intValue)
            XCTAssertNotEqual(extraBitCount & (extraBitCount - 1), 0, "Expected non-pow2 bit_count for \(extraName)")

            let extraBlob = Self.hexToData(try XCTUnwrap(extra["blob_hex"] as? String))
            let extraFilter = try VpackBloomFilter.parse(extraBlob)
            XCTAssertEqual(extraFilter.bitCount, extraBitCount, extraName)
            XCTAssertEqual(extraFilter.hashCount, extraHashCount, extraName)

            let extraPresent = try XCTUnwrap(extra["present_keys"] as? [String])
            for key in extraPresent {
                XCTAssertTrue(
                    extraFilter.mightContain(language: extraLang, canonicalKey: key),
                    "Expected non-pow2 Bloom hit for \(key) (\(extraName))"
                )
            }
            let extraAbsent = try XCTUnwrap(extra["absent_keys"] as? [String])
            for key in extraAbsent {
                XCTAssertFalse(
                    extraFilter.mightContain(language: extraLang, canonicalKey: key),
                    "Expected non-pow2 Bloom miss for \(key) (\(extraName))"
                )
            }
            let rebuiltExtra = VpackBloomFilter.build(
                language: extraLang,
                canonicalKeys: extraPresent,
                bitCount: extraBitCount,
                hashCount: extraHashCount
            )
            XCTAssertEqual(rebuiltExtra.encode(), extraBlob, "Non-pow2 VBF1 bytes mismatch for \(extraName)")
        }

        let invalidBlobs = try XCTUnwrap(section["invalid_blobs"] as? [[String: Any]])
        for bad in invalidBlobs {
            let name = try XCTUnwrap(bad["name"] as? String)
            let data = Self.hexToData(try XCTUnwrap(bad["blob_hex"] as? String))
            XCTAssertThrowsError(try VpackBloomFilter.parse(data), "Expected Bloom parse failure for \(name)")
        }
    }

    func testValidVpackFixturesParseLookupAndExtractAudioIdentically() throws {
        let root = try Self.loadVectors()
        let fixtures = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        XCTAssertEqual(fixtures.count, 2)
        for fixture in fixtures {
            let name = try XCTUnwrap(fixture["name"] as? String)
            let reader = try VpackReader.parse(Self.hexToData(try XCTUnwrap(fixture["vpack_hex"] as? String)))
            XCTAssertEqual(reader.header.language, fixture["expected_language"] as? String, name)
            XCTAssertEqual(reader.header.packKind.wireName, fixture["expected_pack_kind"] as? String, name)
            XCTAssertEqual(reader.header.packRevision, (fixture["expected_pack_rev"] as? NSNumber)?.uint32Value, name)
            XCTAssertEqual(reader.header.termCount, (fixture["expected_term_count"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(reader.header.clipCount, (fixture["expected_clip_count"] as? NSNumber)?.intValue, name)
            XCTAssertEqual(
                reader.header.speakerCount,
                (fixture["expected_speaker_count"] as? NSNumber)?.intValue,
                name
            )

            let lookups = try XCTUnwrap(fixture["expected_lookups"] as? [[String: Any]])
            for lk in lookups {
                let key = try XCTUnwrap(lk["canonical_key"] as? String)
                let term = try XCTUnwrap(reader.lookup(key), "Missing term \(key) in \(name)")
                XCTAssertEqual(term.display, lk["display"] as? String)
                XCTAssertEqual(term.ipa, lk["ipa"] as? String)
                XCTAssertEqual(term.lemma, lk["lemma"] as? String)
                XCTAssertEqual(term.isPhrase, lk["is_phrase"] as? Bool)
                XCTAssertEqual(term.freqRankBucket, (lk["freq_rank_bucket"] as? NSNumber)?.intValue)

                let expectedClips = try XCTUnwrap(lk["clips"] as? [[String: Any]])
                XCTAssertEqual(term.clips.count, expectedClips.count)
                for i in expectedClips.indices {
                    let ec = expectedClips[i]
                    let clip = term.clips[i]
                    let spk = reader.speaker(for: clip)
                    XCTAssertEqual(clip.accentCode, ec["accent_code"] as? String)
                    XCTAssertEqual(spk.name, ec["speaker_name"] as? String)
                    XCTAssertEqual(spk.source, ec["speaker_source"] as? String)
                    XCTAssertEqual(spk.license.wireName, ec["license"] as? String)
                    XCTAssertEqual(Int(clip.durationMs), (ec["duration_ms"] as? NSNumber)?.intValue)
                    XCTAssertEqual(Int(clip.vadStartMs), (ec["vad_start_ms"] as? NSNumber)?.intValue)
                    XCTAssertEqual(Int(clip.vadEndMs), (ec["vad_end_ms"] as? NSNumber)?.intValue)
                    XCTAssertEqual(Int(clip.lufsQ8), (ec["lufs_q8"] as? NSNumber)?.intValue)
                    XCTAssertEqual(Int(clip.f0MedianHz), (ec["f0_median_hz"] as? NSNumber)?.intValue)
                    XCTAssertEqual(clip.sourceSlug, ec["source_slug"] as? String)

                    let audio = reader.readClipAudio(for: clip)
                    XCTAssertEqual(audio.count, (ec["audio_len"] as? NSNumber)?.intValue)
                    XCTAssertEqual(Self.sha256Hex(audio), ec["audio_sha256"] as? String)
                }
            }

            let misses = try XCTUnwrap(fixture["expected_misses"] as? [String])
            for miss in misses {
                XCTAssertNil(reader.lookup(miss), "Expected miss for \(miss) in \(name)")
            }
        }

        let arReader = try VpackReader.parse(Self.hexToData(try XCTUnwrap(fixtures[1]["vpack_hex"] as? String)))
        let hit = try XCTUnwrap(arReader.lookupWithFallback("نَعَم!"))
        XCTAssertEqual(hit.canonicalKey, "نعم")
    }

    func testInvalidVpackFixturesFailClosedWithExactErrorCodes() throws {
        let root = try Self.loadVectors()
        let fixtures = try XCTUnwrap(root["vpack_invalid_fixtures"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(fixtures.count, 11)
        for fixture in fixtures {
            let name = try XCTUnwrap(fixture["name"] as? String)
            let expectedError = try XCTUnwrap(fixture["expected_error"] as? String)
            let data = Self.hexToData(try XCTUnwrap(fixture["vpack_hex"] as? String))
            do {
                _ = try VpackReader.parse(data)
                XCTFail("Expected VpackError(\(expectedError)) for \(name)")
            } catch let error as VpackError {
                XCTAssertEqual(error.wireCode, expectedError, "Error code mismatch for \(name)")
            }
        }
    }

    func testPlaybackCyclePolicyMatchesAllGoldenDegradationSequences() throws {
        let root = try Self.loadVectors()
        let sequences = try XCTUnwrap(root["playback_cycle_vectors"] as? [[String: Any]])
        XCTAssertGreaterThanOrEqual(sequences.count, 5)
        for seq in sequences {
            let name = try XCTUnwrap(seq["name"] as? String)
            let idleMs = try XCTUnwrap((seq["idle_reset_window_ms"] as? NSNumber)?.int64Value)
            var policy = PronunciationPlaybackCyclePolicy(idleResetWindowMs: idleMs)
            let capObj = try XCTUnwrap(seq["capabilities"] as? [String: Any])
            let caps = PronunciationCapabilities(
                hasHumanPhrase: try XCTUnwrap(capObj["has_human_phrase"] as? Bool),
                humanPhraseAccent: capObj["human_phrase_accent"] as? String,
                humanPhraseSpeaker: capObj["human_phrase_speaker"] as? String,
                alternatePhraseAccent: capObj["alternate_phrase_accent"] as? String,
                alternatePhraseSpeaker: capObj["alternate_phrase_speaker"] as? String,
                totalWordCount: try XCTUnwrap((capObj["total_word_count"] as? NSNumber)?.intValue),
                matchedHumanWordCount: try XCTUnwrap((capObj["matched_human_word_count"] as? NSNumber)?.intValue),
                anchorWordAccent: capObj["anchor_word_accent"] as? String,
                anchorWordSpeaker: capObj["anchor_word_speaker"] as? String,
                alternateWordAccent: capObj["alternate_word_accent"] as? String,
                alternateWordSpeaker: capObj["alternate_word_speaker"] as? String,
                hasNeuralTts: try XCTUnwrap(capObj["has_neural_tts"] as? Bool)
            )

            let events = try XCTUnwrap(seq["events"] as? [[String: Any]])
            for (idx, ev) in events.enumerated() {
                let op = try XCTUnwrap(ev["op"] as? String)
                let targetID = try XCTUnwrap(ev["target_id"] as? String)
                let nowMs = try XCTUnwrap((ev["now_ms"] as? NSNumber)?.int64Value)
                if op == "end" {
                    policy.onPlaybackEnded(targetID: targetID, nowMs: nowMs)
                } else if op == "tap" {
                    let exp = try XCTUnwrap(ev["expected"] as? [String: Any])
                    let decision = try XCTUnwrap(
                        policy.nextDecision(targetID: targetID, capabilities: caps, nowMs: nowMs),
                        "Expected decision at \(name)[\(idx)]"
                    )
                    XCTAssertEqual(decision.mode.rawValue, exp["mode"] as? String, "\(name)[\(idx)]")
                    XCTAssertEqual(
                        decision.stepIndex,
                        (exp["step_index"] as? NSNumber)?.intValue,
                        "\(name)[\(idx)]"
                    )
                    XCTAssertEqual(
                        decision.totalSteps,
                        (exp["total_steps"] as? NSNumber)?.intValue,
                        "\(name)[\(idx)]"
                    )
                    XCTAssertEqual(
                        decision.playbackRate,
                        try XCTUnwrap((exp["rate"] as? NSNumber)?.doubleValue),
                        accuracy: 1e-6,
                        "\(name)[\(idx)]"
                    )
                    XCTAssertEqual(decision.usesWholePhraseClip, exp["uses_whole_phrase"] as? Bool, "\(name)[\(idx)]")
                    XCTAssertEqual(
                        decision.preferAlternateAccent,
                        exp["prefer_alternate_accent"] as? Bool,
                        "\(name)[\(idx)]"
                    )
                    XCTAssertEqual(decision.badgeKey, exp["badge_key"] as? String, "\(name)[\(idx)]")
                    XCTAssertEqual(decision.accentLabel, exp["accent"] as? String, "\(name)[\(idx)]")
                    XCTAssertEqual(decision.speakerLabel, exp["speaker"] as? String, "\(name)[\(idx)]")
                } else {
                    XCTFail("Unknown op \(op) in \(name)[\(idx)]")
                }
            }
        }

        var emptyPolicy = PronunciationPlaybackCyclePolicy()
        XCTAssertNil(
            emptyPolicy.nextDecision(
                targetID: "none",
                capabilities: PronunciationCapabilities(
                    hasHumanPhrase: false,
                    matchedHumanWordCount: 0,
                    hasNeuralTts: false
                ),
                nowMs: 1000
            )
        )
    }

    func testOpenVerifiedMatchesParseZeroCopyAndRejectsCorruptedSlicesOnHit() throws {
        let root = try Self.loadVectors()
        let fixtures = try XCTUnwrap(root["vpack_valid_fixtures"] as? [[String: Any]])
        XCTAssertEqual(fixtures.count, 2)

        for fixture in fixtures {
            let name = try XCTUnwrap(fixture["name"] as? String)
            let bytes = Self.hexToData(try XCTUnwrap(fixture["vpack_hex"] as? String))

            // Test with real .mappedIfSafe mmap file AND non-zero startIndex Data slice!
            let tmpURL = FileManager.default.temporaryDirectory
                .appendingPathComponent("vpack-mmap-\(name)-\(UUID().uuidString).vpack")
            try bytes.write(to: tmpURL)
            defer { try? FileManager.default.removeItem(at: tmpURL) }

            let mappedData = try Data(contentsOf: tmpURL, options: .mappedIfSafe)
            let padded = Data([0xAA, 0xBB, 0xCC]) + bytes + Data([0xDD])
            let slicedData = padded[3..<(3 + bytes.count)]

            let parsed = try VpackReader.parse(bytes)
            let openedMapped = try VpackReader.openVerified(mappedData: mappedData)
            let openedSlice = try VpackReader.openVerified(mappedData: slicedData)

            XCTAssertEqual(openedMapped.header, parsed.header, name)
            XCTAssertEqual(openedMapped.speakers, parsed.speakers, name)
            XCTAssertEqual(openedSlice.header, parsed.header, "slice \(name)")
            XCTAssertEqual(openedSlice.speakers, parsed.speakers, "slice \(name)")

            let lookups = try XCTUnwrap(fixture["expected_lookups"] as? [[String: Any]])
            for lk in lookups {
                let key = try XCTUnwrap(lk["canonical_key"] as? String)
                let pTerm = try XCTUnwrap(parsed.lookup(key))
                let mTerm = try XCTUnwrap(openedMapped.lookup(key))
                let sTerm = try XCTUnwrap(openedSlice.lookup(key))
                XCTAssertEqual(mTerm, pTerm, "mapped term parity \(name):\(key)")
                XCTAssertEqual(sTerm, pTerm, "slice term parity \(name):\(key)")
                for i in pTerm.clips.indices {
                    let pClip = pTerm.clips[i]
                    let mClip = mTerm.clips[i]
                    let sClip = sTerm.clips[i]
                    XCTAssertEqual(openedMapped.speaker(for: mClip), parsed.speaker(for: pClip))
                    XCTAssertEqual(openedMapped.readClipAudio(for: mClip), parsed.readClipAudio(for: pClip))
                    XCTAssertEqual(try openedMapped.readClipAudioVerified(for: mClip), parsed.readClipAudio(for: pClip))
                    XCTAssertEqual(openedSlice.readClipAudio(for: sClip), parsed.readClipAudio(for: pClip))
                }
            }
            let misses = try XCTUnwrap(fixture["expected_misses"] as? [String])
            for miss in misses {
                XCTAssertNil(openedMapped.lookup(miss), "mapped miss \(name):\(miss)")
            }
        }

        // Verify openVerified skips full-file CRC32C while rejecting disallowed licenses at open time
        // and corrupted OggS / out-of-bounds slices on hit!
        let esBytes = Self.hexToData(try XCTUnwrap(fixtures[0]["vpack_hex"] as? String))
        let esParsed = try VpackReader.parse(esBytes)
        let cafeTerm = try XCTUnwrap(esParsed.lookup("cafetería"))
        let comoTerm = try XCTUnwrap(esParsed.lookup("cómo"))
        let cafeClip0 = cafeTerm.clips[0]

        // 1. Flipping a byte inside "cafetería" audio body (after OggS) fails parse() CRC32C,
        //    while openVerified opens cleanly and resolves untouched "cómo".
        var bodyFlipped = esBytes
        bodyFlipped[cafeClip0.audioAbsoluteOffset + 12] ^= 0xFF
        XCTAssertThrowsError(try VpackReader.parse(bodyFlipped)) { err in
            XCTAssertEqual(err as? VpackError, .checksumMismatch)
        }
        let openedBodyFlipped = try VpackReader.openVerified(mappedData: bodyFlipped)
        XCTAssertEqual(openedBodyFlipped.lookup("cómo"), comoTerm)

        // 2. Corrupting OggS magic on "cafetería" clip 0 MUST be rejected on hit!
        var badOgg = esBytes
        badOgg[cafeClip0.audioAbsoluteOffset] = 0x4E  // 'N'
        let openedBadOgg = try VpackReader.openVerified(mappedData: badOgg)
        XCTAssertNil(openedBadOgg.lookup("cafetería"))
        XCTAssertThrowsError(try openedBadOgg.lookupVerified("cafetería")) { err in
            XCTAssertEqual(err as? VpackError, .invalidAudioFormat)
        }
        XCTAssertThrowsError(try openedBadOgg.readClipAudioVerified(for: cafeClip0)) { err in
            XCTAssertEqual(err as? VpackError, .invalidAudioFormat)
        }

        // 3. Corrupting clip 0 audio_len out of blob bounds MUST be rejected on hit!
        var badBounds = esBytes
        let clip0RecOff = Int(esParsed.header.clipOffset) + cafeClip0.index * VpackReader.clipRecordBytes
        badBounds[clip0RecOff + 4] = 0x60
        badBounds[clip0RecOff + 5] = 0xEA
        badBounds[clip0RecOff + 6] = 0x00
        badBounds[clip0RecOff + 7] = 0x00
        let openedBadBounds = try VpackReader.openVerified(mappedData: badBounds)
        XCTAssertNil(openedBadBounds.lookup("cafetería"))
        XCTAssertThrowsError(try openedBadBounds.lookupVerified("cafetería")) { err in
            XCTAssertEqual(err as? VpackError, .invalidClipBounds)
        }

        // 4. Disallowed speaker license_id=7 MUST be rejected immediately at openVerified!
        var badLicense = esBytes
        badLicense[Int(esParsed.header.speakerOffset) + 20] = 7
        XCTAssertThrowsError(try VpackReader.openVerified(mappedData: badLicense)) { err in
            XCTAssertEqual(err as? VpackError, .disallowedLicense)
        }
    }
}
