import Foundation
import XCTest
@testable import VipiCore

final class PronunciationV3VectorTests: XCTestCase {
    private struct VectorFile: Decodable {
        struct HeadCFeatureCase: Decodable {
            let name: String
            let vocab_size: Int
            let target_tokens: [String]
            let target_groups: [[Int]]
            let word_initial_flags: [Bool]
            let log_probs: [[Double]]
            let prosody: [[Double]]
            let clip_embed: [[Double]]
            let x_rms: [Double]
            let expected_phone_ids: [Int64]
            let expected_raw_gops: [Double]
            let expected_feats: [[Double]]
            let expected_headc_phone_acc: [Double]
            let expected_headc_phone_misp_logit: [Double]
            let expected_headc_sent_scores: [Double]
        }

        struct HeadDCase: Decodable {
            let name: String
            let learner: [[Double]]
            let reference: [[Double]]
            let expected_min_similarity: Double
            let expected_max_similarity: Double
            let expected_weakest_ref_index: Int?
        }

        struct CandidateInput: Decodable {
            let id: String
            let text: String
            let language: String
            let center_y: Double
            let reading_hint: String?
            let ipa_hint: String?
        }

        struct ViewportCase: Decodable {
            let name: String
            let spoken_ipa: [String]
            let anchor_y: Double
            let candidates: [CandidateInput]
            let expected_candidate_id: String?
            let expected_matched_text: String?
            let expected_word_start: Int?
            let expected_word_end: Int?
        }

        let schema_version: Int
        let head_c_feature_dim: Int
        let head_c_model_sha256: String
        let dual_head_v3_model_sha256: String
        let head_c_feature_vectors: [HeadCFeatureCase]
        let head_d_trajectory_vectors: [HeadDCase]
        let viewport_matcher_vectors: [ViewportCase]
    }

    private func loadVectors() throws -> VectorFile {
        var dir = URL(fileURLWithPath: #filePath).deletingLastPathComponent()
        for _ in 0..<8 {
            let candidate = dir.appendingPathComponent("qa/protocol/pronunciation-v3-vectors-v1.json")
            if FileManager.default.fileExists(atPath: candidate.path) {
                let data = try Data(contentsOf: candidate)
                return try JSONDecoder().decode(VectorFile.self, from: data)
            }
            dir.deleteLastPathComponent()
        }
        XCTFail("Missing qa/protocol/pronunciation-v3-vectors-v1.json")
        throw NSError(domain: "PronunciationV3VectorTests", code: 1)
    }

    func testHeadCFeatureVectorsMatchPythonBitClosely() throws {
        let vec = try loadVectors()
        XCTAssertEqual(vec.head_c_feature_dim, PronunciationV3Core.headCFeatureDim)
        XCTAssertEqual(vec.head_c_model_sha256, PronunciationV3Core.headCV3ModelSha256)
        XCTAssertEqual(vec.dual_head_v3_model_sha256, PronunciationV3Core.dualHeadV3ModelSha256)
        XCTAssertFalse(PronunciationV3Core.consumesImmersionQuota)

        for item in vec.head_c_feature_vectors {
            let batch = PronunciationV3Core.buildHeadCFeatures(
                logProbs: item.log_probs,
                prosody: item.prosody,
                clipEmbed: item.clip_embed,
                xRms: item.x_rms,
                targetGroups: item.target_groups,
                wordInitialFlags: item.word_initial_flags
            )
            XCTAssertEqual(batch.phoneIDs, item.expected_phone_ids, item.name)
            XCTAssertEqual(batch.phones.count, item.expected_raw_gops.count, item.name)
            for (idx, expectedGop) in item.expected_raw_gops.enumerated() {
                XCTAssertEqual(batch.phones[idx].rawGopPeakLp, expectedGop, accuracy: 1e-4, "\(item.name) gop[\(idx)]")
            }
            XCTAssertEqual(batch.features.count, item.expected_feats.count, item.name)
            for i in 0..<item.expected_feats.count {
                XCTAssertEqual(batch.features[i].count, PronunciationV3Core.headCFeatureDim)
                for d in 0..<PronunciationV3Core.headCFeatureDim {
                    XCTAssertEqual(
                        Double(batch.features[i][d]),
                        item.expected_feats[i][d],
                        accuracy: 2e-4,
                        "\(item.name) feat[\(i)][\(d)]"
                    )
                }
            }
        }
    }

    func testHeadDTrajectoryVectorsMatchAndLocalizeDrift() throws {
        let vec = try loadVectors()
        for item in vec.head_d_trajectory_vectors {
            let res = PronunciationV3Core.compareTrajectoryEmbeddings(
                learner: item.learner,
                reference: item.reference
            )
            XCTAssertGreaterThanOrEqual(res.similarity, item.expected_min_similarity, item.name)
            XCTAssertLessThanOrEqual(res.similarity, item.expected_max_similarity, item.name)
            if let expectedWeak = item.expected_weakest_ref_index {
                XCTAssertEqual(res.weakestReferenceIndex, expectedWeak, item.name)
            }
        }
    }

    func testViewportMatcherVectorsRecoverMispronunciationsAndRejectChatter() throws {
        let vec = try loadVectors()
        XCTAssertFalse(ViewportSpeechMatcherCore.consumesImmersionQuota)
        for item in vec.viewport_matcher_vectors {
            let candidates = item.candidates.map {
                ViewportSpeechMatcherCore.VisibleSpeechCandidate(
                    id: $0.id,
                    text: $0.text,
                    language: $0.language,
                    centerYNormalized: $0.center_y,
                    readingHint: $0.reading_hint,
                    ipaHint: $0.ipa_hint
                )
            }
            let match = ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens: item.spoken_ipa,
                candidates: candidates,
                anchorYNormalized: item.anchor_y
            )
            if let expectedId = item.expected_candidate_id {
                let unwrapped = try XCTUnwrap(match, "\(item.name) expected match \(expectedId)")
                XCTAssertEqual(unwrapped.candidateID, expectedId, item.name)
                XCTAssertEqual(unwrapped.matchedText, item.expected_matched_text, item.name)
                XCTAssertEqual(unwrapped.wordStart, item.expected_word_start, item.name)
                XCTAssertEqual(unwrapped.wordEndInclusive, item.expected_word_end, item.name)
            } else {
                XCTAssertNil(match, "\(item.name) should reject unrelated chatter")
            }
        }
    }

    func testCoachFeedbackAndVadStateMachineRespectInvariants() {
        let slippedScores = PronunciationV3Core.HeadCScores(
            phoneAccuracy: [1.99, 2.0, 1.11, 1.97],
            phoneMispLogit: [-5.70, -5.92, -0.48, -5.73],
            sentenceAccuracy: 9.19,
            sentenceCompleteness: 10.0,
            sentenceFluency: 10.0,
            sentenceProsodic: 9.86,
            sentenceTotal: 9.11
        )
        let polish = PronunciationV3Core.composeFeedback(
            words: ["Mi", "perro"],
            phoneToWordIndex: [1, 1, 1, 1],
            expectedIpaByPhone: ["p", "e", "r", "o"],
            heardIpaByPhone: ["p", "e", "ɾ", "o"],
            headCScores: slippedScores,
            rawGops: [-0.1, -0.1, -7.2, -0.1],
            meanVoicedProb: 0.85
        )
        XCTAssertEqual(polish.tone, .polishOne)
        XCTAssertEqual(polish.focusWordText, "perro")
        XCTAssertEqual(polish.expectedIpa, "r")
        XCTAssertEqual(polish.heardIpa, "ɾ")
        XCTAssertEqual(polish.wordStatuses.filter { $0.status == .polish }.count, 1)

        var vad = ViewportSpeechMatcherCore.VadFrameState()
        var lastEvent = ViewportSpeechMatcherCore.VadEvent.idle
        for _ in 0..<15 {
            (vad, lastEvent) = ViewportSpeechMatcherCore.stepVadFrame(state: vad, frameRms: 0.08)
        }
        XCTAssertEqual(lastEvent, .speaking)
        for _ in 0..<22 {
            let (s, e) = ViewportSpeechMatcherCore.stepVadFrame(state: vad, frameRms: 0.002)
            vad = s
            if e == .utteranceReady { lastEvent = e }
        }
        XCTAssertEqual(lastEvent, .utteranceReady)

        var sleepState = ViewportSpeechMatcherCore.VadFrameState()
        var sleepEvent = ViewportSpeechMatcherCore.VadEvent.idle
        for _ in 0..<405 {
            (sleepState, sleepEvent) = ViewportSpeechMatcherCore.stepVadFrame(state: sleepState, frameRms: 0.001)
        }
        XCTAssertEqual(sleepEvent, .autoSleep)
    }

    func testMutationKillersPreventFalseMatchesNanFeaturesAndMissedCreak() throws {
        // 1. Single-phoneme click/cough never triggers a false viewport highlight
        let click = ViewportSpeechMatcherCore.matchVisibleCandidate(
            spokenIpaTokens: ["t"],
            candidates: [.init(id: "a", text: "tu", language: "es", centerYNormalized: 0.5)],
            anchorYNormalized: 0.5
        )
        XCTAssertNil(click)

        // 2. Emoji/punctuation/empty candidates never crash and keep exact UTF-16 bounds
        let emojiText = "¡Hola, amigo! 😊"
        let holaMatch = try XCTUnwrap(
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens: ["o", "l", "a"],
                candidates: [
                    .init(id: "empty", text: "   🔥🔥  ", language: "es", centerYNormalized: 0.2),
                    .init(id: "ok", text: emojiText, language: "es", centerYNormalized: 0.6)
                ],
                anchorYNormalized: 0.5
            )
        )
        XCTAssertEqual(holaMatch.matchedText, "Hola")
        let ns = emojiText as NSString
        XCTAssertEqual(
            ns.substring(
                with: NSRange(location: holaMatch.charStart, length: holaMatch.charEndExclusive - holaMatch.charStart)),
            "Hola"
        )

        // 3. Spatial tie-breaker genuinely flips between top and bottom identical words
        let dupes = [
            ViewportSpeechMatcherCore.VisibleSpeechCandidate(
                id: "top", text: "Merci", language: "fr", centerYNormalized: 0.15),
            ViewportSpeechMatcherCore.VisibleSpeechCandidate(
                id: "bot", text: "Merci", language: "fr", centerYNormalized: 0.85)
        ]
        XCTAssertEqual(
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens: ["m", "ɛ", "ʁ", "s", "i"], candidates: dupes, anchorYNormalized: 0.12)?.candidateID,
            "top"
        )
        XCTAssertEqual(
            ViewportSpeechMatcherCore.matchVisibleCandidate(
                spokenIpaTokens: ["m", "ɛ", "ʁ", "s", "i"], candidates: dupes, anchorYNormalized: 0.88)?.candidateID,
            "bot"
        )

        // 4. Vietnamese glottal creak missing MUST surface glottalCreakAdd even when phones are clean
        let creakMiss = PronunciationV3Core.composeFeedback(
            words: ["mã"],
            phoneToWordIndex: [0, 0],
            expectedIpaByPhone: ["m", "a"],
            heardIpaByPhone: ["m", "a"],
            headCScores: .init(
                phoneAccuracy: [2.0, 2.0], phoneMispLogit: [-6.0, -6.0],
                sentenceAccuracy: 9.8, sentenceCompleteness: 10.0, sentenceFluency: 9.5,
                sentenceProsodic: 9.5, sentenceTotal: 9.6
            ),
            rawGops: [-0.2, -0.2],
            meanVoicedProb: 0.9,
            expectedGlottalCreak: true,
            learnerPeakCreakProb: 0.04
        )
        XCTAssertEqual(creakMiss.tone, .polishOne)
        XCTAssertEqual(creakMiss.tipKind, .glottalCreakAdd)

        // 5. Silent audio MUST emit retryQuiet, never false clear
        let silent = PronunciationV3Core.composeFeedback(
            words: ["Hola"],
            phoneToWordIndex: [0, 0],
            expectedIpaByPhone: ["o", "l"],
            heardIpaByPhone: ["o", "l"],
            headCScores: nil,
            rawGops: [-0.1, -0.1],
            meanVoicedProb: 0.04
        )
        XCTAssertEqual(silent.tone, .retryQuiet)

        // 6. Zero-duration / allophone-group forced alignment never emits NaN or Infinity
        let shortLp = Array(repeating: Array(repeating: -2.302585, count: 10), count: 2)
        let shortPros = Array(repeating: Array(repeating: 0.0, count: 6), count: 2)
        let shortEmb = Array(repeating: Array(repeating: 0.125, count: 64), count: 2)
        let batch = PronunciationV3Core.buildHeadCFeatures(
            logProbs: shortLp,
            prosody: shortPros,
            clipEmbed: shortEmb,
            xRms: [0, 0, 0, 0],
            targetGroups: [[1, 2], [3], [4], [5]],
            wordInitialFlags: [true, false, false, false]
        )
        XCTAssertEqual(batch.features.count, 4)
        for row in batch.features {
            for v in row { XCTAssertTrue(v.isFinite) }
        }
    }
}
