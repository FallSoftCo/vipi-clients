import AVFoundation
import Foundation
import Testing
import VipiCore

@testable import Vipi

@Suite("Wave 1 Language Production Integration Tests")
struct LanguageProductionWave1Tests {
    private func openTempVault() throws -> (MessageVault, URL, UUID) {
        let account = UUID()
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-wave1-test-\(account.uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let vault = try MessageVault(account: account, directory: dir)
        return (vault, dir, account)
    }

    @Test("SpacedExposureStore decodes legacy records and graduates active production with zero-residue wipe")
    func spacedExposureGraduationAndWipe() throws {
        let (vault, dir, _) = try openTempVault()
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: dir)
        }

        // Write a pre-Wave-1 legacy Entry JSON without producedCount/lastProducedAt/producedProvenance.
        let legacyKey = SpacedExposureStore.recordKey(vault: vault, language: "es", lemma: "hola")
        let legacyJSON = """
            {"language":"es","lemma":"hola","count":3,"firstSeenAt":1000,"lastSeenAt":2000,"provenance":["m:old1"]}
            """
        try vault.transaction {
            try vault.put(SpacedExposureStore.recordKind, legacyKey, Data(legacyJSON.utf8))
        }
        let legacyLoaded = SpacedExposureStore.loadAll(vault).first { $0.lemma == "hola" }
        #expect(legacyLoaded != nil)
        #expect(legacyLoaded?.producedCount == 0)
        #expect(legacyLoaded?.lastProducedAt == nil)
        #expect(legacyLoaded?.producedProvenance.isEmpty == true)

        // Record 5 distinct passive chat exposures for "café".
        let word = WordReplacement(start: 0, length: 6, source: "coffee", target: "café", reading: nil)
        for i in 1...5 {
            try vault.transaction {
                try SpacedExposureStore.recordChatEncountersInTransaction(
                    vault,
                    sourceLanguage: "en",
                    targetLanguage: "es",
                    words: [word],
                    messageID: "msg-\(i)",
                    now: TimeInterval(10_000 + i * 100)
                )
            }
        }

        let beforeEntries = SpacedExposureStore.loadAll(vault)
        let ready = SpacedExposureStore.wordsReadyToProduce(entries: beforeEntries, targetLanguage: "es")
        #expect(ready.map(\.lemma) == ["café"])
        #expect(ready.first?.productionStage == .readyToProduce)

        // Record active production (and verify idempotent dedup on identical provenanceID).
        SpacedExposureStore.recordProducedWords(
            vault: vault,
            targetLanguage: "es",
            text: "Quiero un café por favor",
            provenanceID: "m:out-1",
            now: 20_000
        )
        SpacedExposureStore.recordProducedWords(
            vault: vault,
            targetLanguage: "es",
            text: "Quiero un café por favor",
            provenanceID: "m:out-1",
            now: 20_050
        )

        let afterFirst = SpacedExposureStore.loadAll(vault)
        let cafe = afterFirst.first { $0.lemma == "café" }
        #expect(cafe?.count == 5)
        #expect(cafe?.producedCount == 1)
        #expect(cafe?.lastProducedAt == 20_000)
        #expect(cafe?.productionStage == .practicingProduction)
        #expect(SpacedExposureStore.wordsReadyToProduce(entries: afterFirst, targetLanguage: "es").isEmpty)

        // Deleting message "out-1" decrements producedCount cleanly while retaining passive encounters.
        try vault.transaction {
            try SpacedExposureStore.wipeInTransaction(vault, attachmentIDs: [], messageIDs: ["out-1"])
        }
        let afterMsgWipe = SpacedExposureStore.loadAll(vault).first { $0.lemma == "café" }
        #expect(afterMsgWipe?.count == 5)
        #expect(afterMsgWipe?.producedCount == 0)
        #expect(afterMsgWipe?.lastProducedAt == nil)

        // Full account erasure leaves zero records.
        try vault.transaction {
            try SpacedExposureStore.wipeAllInTransaction(vault)
        }
        #expect(SpacedExposureStore.loadAll(vault).isEmpty)
    }

    @Test("ProsodyReferenceAudioDecoder decodes real WAV and ProsodyComparisonResult separates rising vs falling")
    func hardwareWavDecodeAndProsodyComparison() throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-prosody-wav-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let wavURL = dir.appendingPathComponent("rising.wav")
        let rising = synthesizeSweep(startHz: 135, endHz: 245, durationSec: 0.55)
        try writeWav16kMono(url: wavURL, samples: rising)

        let decoded = ProsodyReferenceAudioDecoder.decodeNormalized16k(url: wavURL)
        #expect(decoded.count >= 7_000)

        let ref = ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: decoded)
        #expect(ref.voicedRatio > 0.6)

        let risingNorm = rising.map { Double($0) / 32_768.0 }
        let fallingNorm = synthesizeSweep(startHz: 245, endHz: 135, durationSec: 0.55).map {
            Double($0) / 32_768.0
        }
        let same = ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: risingNorm)
        let oppositeAnalysis = ProsodyMirrorCore.analyzePitchAndPhonation(pcm16k: fallingNorm)

        let good = ProsodyComparisonResult.compare(reference: ref, learner: same)
        let opposite = ProsodyComparisonResult.compare(reference: ref, learner: oppositeAnalysis)
        #expect(good.pitchMatch > 0.85)
        #expect(good.pitchMatch - opposite.pitchMatch > 0.30)
        #expect(good.rhythmMatch > 0.85)
    }

    @Test("Me reflection prompt insertion matches Android and graduates words on note commit")
    func meReflectionInsertionAndGraduation() throws {
        #expect(MeProductionReflectionPolicy.insertWord("madrugada", into: "") == "madrugada ")
        #expect(MeProductionReflectionPolicy.insertWord(" madrugada ", into: "   ") == "madrugada ")
        #expect(MeProductionReflectionPolicy.insertWord("madrugada", into: "Hoy de") == "Hoy de madrugada ")
        #expect(MeProductionReflectionPolicy.insertWord("madrugada", into: "Hoy de ") == "Hoy de madrugada ")
        #expect(MeProductionReflectionPolicy.insertWord("   ", into: "Hoy") == "Hoy")

        let (vault, dir, _) = try openTempVault()
        defer {
            try? vault.close()
            try? FileManager.default.removeItem(at: dir)
        }
        let word = WordReplacement(start: 0, length: 4, source: "dawn", target: "madrugada", reading: nil)
        for i in 1...4 {
            try vault.transaction {
                try SpacedExposureStore.recordChatEncountersInTransaction(
                    vault,
                    sourceLanguage: "en",
                    targetLanguage: "es",
                    words: [word],
                    messageID: "me-seed-\(i)",
                    now: TimeInterval(10_000 + i * 100)
                )
            }
        }
        #expect(
            SpacedExposureStore.wordsReadyToProduce(
                entries: SpacedExposureStore.loadAll(vault),
                targetLanguage: "es",
                limit: 3
            ).isEmpty
        )
        try vault.transaction {
            try SpacedExposureStore.recordChatEncountersInTransaction(
                vault,
                sourceLanguage: "en",
                targetLanguage: "es",
                words: [word],
                messageID: "me-seed-5",
                now: 10_500
            )
        }
        let readyBefore = SpacedExposureStore.wordsReadyToProduce(
            entries: SpacedExposureStore.loadAll(vault),
            targetLanguage: "es",
            limit: 3
        )
        #expect(readyBefore.map(\.lemma) == ["madrugada"])
        #expect(readyBefore.first?.sourceLemma == "dawn")

        SpacedExposureStore.recordProducedWords(
            vault: vault,
            targetLanguage: "es",
            text: "Me desperté de madrugada para estudiar",
            provenanceID: "me:9001",
            now: 20_000
        )
        let after = SpacedExposureStore.loadAll(vault)
        #expect(SpacedExposureStore.wordsReadyToProduce(entries: after, targetLanguage: "es", limit: 3).isEmpty)
        #expect(after.first { $0.lemma == "madrugada" }?.producedCount == 1)
    }

    private func synthesizeSweep(startHz: Double, endHz: Double, durationSec: Double) -> [Int16] {
        let sr = 16_000.0
        let count = Int((durationSec * sr).rounded())
        var phase = 0.0
        return (0..<count).map { idx in
            let frac = Double(idx) / Double(max(1, count - 1))
            let freq = startHz + (endHz - startHz) * frac
            phase += 2.0 * Double.pi * freq / sr
            let val = (0.55 * sin(phase) + 0.25 * sin(2.0 * phase)) * 18_000.0
            return Int16(max(Double(Int16.min), min(Double(Int16.max), val.rounded())))
        }
    }

    private func writeWav16kMono(url: URL, samples: [Int16]) throws {
        var data = Data()
        let dataBytes = UInt32(samples.count * 2)
        func appendLE<T: FixedWidthInteger>(_ value: T) {
            var le = value.littleEndian
            withUnsafeBytes(of: &le) { data.append(contentsOf: $0) }
        }
        data.append(contentsOf: "RIFF".utf8)
        appendLE(UInt32(36) + dataBytes)
        data.append(contentsOf: "WAVE".utf8)
        data.append(contentsOf: "fmt ".utf8)
        appendLE(UInt32(16))
        appendLE(UInt16(1))
        appendLE(UInt16(1))
        appendLE(UInt32(16_000))
        appendLE(UInt32(32_000))
        appendLE(UInt16(2))
        appendLE(UInt16(16))
        data.append(contentsOf: "data".utf8)
        appendLE(dataBytes)
        for sample in samples { appendLE(sample) }
        try data.write(to: url)
    }
}
