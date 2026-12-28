import AVFAudio
import AVFoundation
import VipiCore
import XCTest
@testable import Vipi

final class Wave1BGrammarAndWaveformTests: XCTestCase {
    // MARK: - GrammarAnatomyPalette

    func testPOSFamilyMappingAcrossAllGrammaticalRoles() {
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "verb"), .verb)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "AUX"), .verb)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "copula"), .verb)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "noun"), .noun)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "pron"), .noun)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "PROPN"), .noun)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "adj"), .modifier)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "adverb"), .modifier)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "part"), .function)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "prep"), .function)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "conjunction"), .function)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "det"), .function)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "classifier"), .function)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "phrase"), .phrase)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "idiom"), .phrase)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "construction"), .phrase)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: ""), .other)
        XCTAssertEqual(GrammarAnatomyPalette.family(for: "punct"), .other)
    }

    func testMorphemeRoleMapping() {
        XCTAssertEqual(GrammarAnatomyPalette.family(forRole: "root"), .noun)
        XCTAssertEqual(GrammarAnatomyPalette.family(forRole: "stem"), .noun)
        XCTAssertEqual(GrammarAnatomyPalette.family(forRole: "prefix"), .function)
        XCTAssertEqual(GrammarAnatomyPalette.family(forRole: "suffix"), .function)
        XCTAssertEqual(GrammarAnatomyPalette.family(forRole: "tense"), .verb)
        XCTAssertEqual(GrammarAnatomyPalette.family(forRole: "unknown", fallback: .modifier), .modifier)
    }

    func testPresentFamiliesOnlyIncludesRolesInSentence() {
        func makeToken(_ raw: String, pos: String) -> UniversalToken {
            let entry = UniversalEntry(
                surface: raw, reading: "", shortGloss: raw, senses: [], lemma: raw,
                pos: pos, subpos: "", morphemes: [], features: [:], paradigm: [:],
                chars: [], extraNote: "", cards: [], conceptIds: []
            )
            return UniversalToken(
                kind: "word", raw: raw, startUtf16: 0, endUtf16: raw.count, resolved: true, primary: entry)
        }
        let message = UniversalMessage(
            lang: "es", isRtl: false, input: "hablaste con ella", registerStatus: "standard",
            registerFlags: [], phrases: [], constructions: [], conceptOccurrences: [:],
            tokens: [makeToken("hablaste", pos: "verb"), makeToken("con", pos: "prep"), makeToken("ella", pos: "pron")]
        )
        XCTAssertEqual(GrammarAnatomyPalette.presentFamilies(in: message), [.verb, .noun, .function])

        let withPhrase = UniversalMessage(
            lang: "es", isRtl: false, input: "por favor", registerStatus: "standard",
            registerFlags: [],
            phrases: [UniversalPhrase(phraseId: "p1", displayForm: "por favor", meaning: "please", explanation: "")],
            constructions: [], conceptOccurrences: [:],
            tokens: [makeToken("por", pos: "prep")]
        )
        XCTAssertEqual(GrammarAnatomyPalette.presentFamilies(in: withPhrase), [.function, .phrase])
    }

    func testHumanFeatureBadgesFormatsAndOrdersDeterministically() {
        let badges = GrammarAnatomyPalette.humanFeatureBadges(from: [
            "number": "sg", "person": "2", "tense": "past"
        ])
        XCTAssertEqual(badges.map(\.shortText), ["Past", "Person: 2nd", "Sg"])
    }

    func testPOSPaletteMeetsWCAGContrastInLightAndDarkModes() {
        func luminance(_ hex: UInt32) -> Double {
            func channel(_ shift: UInt32) -> Double {
                let s = Double((hex >> shift) & 0xFF) / 255.0
                return s <= 0.04045 ? s / 12.92 : pow((s + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
        func contrast(_ a: UInt32, _ b: UInt32) -> Double {
            let l1 = max(luminance(a), luminance(b))
            let l2 = min(luminance(a), luminance(b))
            return (l1 + 0.05) / (l2 + 0.05)
        }

        let lightSurface: UInt32 = 0xFFFDF8
        let lightCanvas: UInt32 = 0xFFF8EF
        let darkSurface: UInt32 = 0x30252C
        let darkCanvas: UInt32 = 0x221B22

        for family in GrammarPOSFamily.allCases {
            let lHex = GrammarAnatomyPalette.accentHex(for: family, dark: false)
            let dHex = GrammarAnatomyPalette.accentHex(for: family, dark: true)
            let lChip = GrammarAnatomyPalette.blendHex(
                foreground: lHex, background: lightSurface, alpha: GrammarAnatomyPalette.lightChipAlpha)
            let lSelChip = GrammarAnatomyPalette.blendHex(
                foreground: lHex, background: lightSurface, alpha: GrammarAnatomyPalette.lightSelectedChipAlpha)
            let dChip = GrammarAnatomyPalette.blendHex(
                foreground: dHex, background: darkSurface, alpha: GrammarAnatomyPalette.darkChipAlpha)
            let dSelChip = GrammarAnatomyPalette.blendHex(
                foreground: dHex, background: darkSurface, alpha: GrammarAnatomyPalette.darkSelectedChipAlpha)

            XCTAssertGreaterThanOrEqual(
                contrast(lHex, lightSurface), 4.5, "Light surface contrast failed for \(family)")
            XCTAssertGreaterThanOrEqual(contrast(lHex, lightCanvas), 4.5, "Light canvas contrast failed for \(family)")
            XCTAssertGreaterThanOrEqual(contrast(lHex, lChip), 4.5, "Light chip contrast failed for \(family)")
            XCTAssertGreaterThanOrEqual(
                contrast(lHex, lSelChip), 4.5, "Light selected chip contrast failed for \(family)")
            XCTAssertGreaterThanOrEqual(contrast(dHex, darkSurface), 4.5, "Dark surface contrast failed for \(family)")
            XCTAssertGreaterThanOrEqual(contrast(dHex, darkCanvas), 4.5, "Dark canvas contrast failed for \(family)")
            XCTAssertGreaterThanOrEqual(contrast(dHex, dChip), 4.5, "Dark chip contrast failed for \(family)")
            XCTAssertGreaterThanOrEqual(
                contrast(dHex, dSelChip), 4.5, "Dark selected chip contrast failed for \(family)")
        }
    }

    // MARK: - VoiceWaveformExtractor

    private func writeSegmentedWAV(
        at url: URL, sampleRate: Double = 8_000, segments: [(seconds: Double, amplitude: Float)]
    ) throws {
        let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1))
        let file = try AVAudioFile(forWriting: url, settings: format.settings)
        for seg in segments {
            let frameCount = AVAudioFrameCount(max(1, Int(seg.seconds * sampleRate)))
            let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frameCount))
            buffer.frameLength = frameCount
            let ptr = try XCTUnwrap(buffer.floatChannelData)[0]
            for i in 0..<Int(frameCount) {
                ptr[i] = seg.amplitude * sinf(Float(2.0 * .pi * 260.0 * Double(i) / sampleRate))
            }
            try file.write(from: buffer)
        }
    }

    private func writeAACM4A(at url: URL, durationSeconds: Double = 2.5) throws {
        let sampleRate = 24_000.0
        let pcmFormat = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: 1))
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatMPEG4AAC,
            AVSampleRateKey: sampleRate,
            AVNumberOfChannelsKey: 1,
            AVEncoderBitRateKey: 48_000
        ]
        let file = try AVAudioFile(
            forWriting: url, settings: settings, commonFormat: .pcmFormatFloat32, interleaved: false)
        let totalFrames = Int(durationSeconds * sampleRate)
        let buffer = try XCTUnwrap(
            AVAudioPCMBuffer(pcmFormat: pcmFormat, frameCapacity: AVAudioFrameCount(totalFrames)))
        buffer.frameLength = AVAudioFrameCount(totalFrames)
        let ptr = try XCTUnwrap(buffer.floatChannelData)[0]
        for i in 0..<totalFrames {
            let t = Double(i) / sampleRate
            let env = Float(t < 0.8 ? 0.05 : (t < 1.6 ? 0.7 : 0.15))
            ptr[i] = env * sinf(Float(2.0 * .pi * 320.0 * t))
        }
        try file.write(from: buffer)
    }

    func testExtractPeaksFromSegmentedWAVReflectsRealAmplitudeEnvelope() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let wav = dir.appendingPathComponent("segmented.wav")
        try writeSegmentedWAV(
            at: wav,
            segments: [
                (0.5, 0.0), (0.5, 0.8), (0.5, 0.0), (0.5, 0.8)
            ])

        let peaks = try XCTUnwrap(VoiceWaveformExtractor.extractPeaks(from: wav, barCount: 36))
        XCTAssertEqual(peaks.count, 36)
        XCTAssertTrue(peaks.allSatisfy { $0.isFinite && $0 >= 0.14 && $0 <= 1.0 })
        let quietBar = peaks[3]
        let loudBar = peaks[13]
        let quietBar2 = peaks[22]
        let loudBar2 = peaks[31]
        XCTAssertLessThan(quietBar, 0.25)
        XCTAssertGreaterThan(loudBar, 0.75)
        XCTAssertLessThan(quietBar2, 0.25)
        XCTAssertGreaterThan(loudBar2, 0.75)
    }

    func testExtractPeaksFromRealM4ARecording() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let m4a = dir.appendingPathComponent("voice.m4a")
        try writeAACM4A(at: m4a, durationSeconds: 2.5)
        let peaks = try XCTUnwrap(VoiceWaveformExtractor.extractPeaks(from: m4a, barCount: 36))
        XCTAssertEqual(peaks.count, 36)
        XCTAssertTrue(peaks.allSatisfy { $0.isFinite && $0 >= 0.14 && $0 <= 1.0 })
        let spread = (peaks.max() ?? 0) - (peaks.min() ?? 0)
        XCTAssertGreaterThan(spread, 0.35, "Real M4A waveform should show clear dynamic variation")
    }

    func testExtractPeaksHandlesSilenceAndLongAudioBeyond15Seconds() throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let silent = dir.appendingPathComponent("silent.wav")
        try writeSegmentedWAV(at: silent, segments: [(1.0, 0.0)])
        let silentPeaks = try XCTUnwrap(VoiceWaveformExtractor.extractPeaks(from: silent, barCount: 36))
        XCTAssertEqual(silentPeaks.count, 36)
        XCTAssertTrue(silentPeaks.allSatisfy { abs($0 - VoiceWaveformExtractor.minBarAmplitude) < 0.001 })

        let longClip = dir.appendingPathComponent("long20s.wav")
        try writeSegmentedWAV(
            at: longClip, sampleRate: 8_000,
            segments: [
                (5.0, 0.05), (5.0, 0.75), (5.0, 0.05), (5.0, 0.85)
            ])
        let longPeaks = try XCTUnwrap(VoiceWaveformExtractor.extractPeaks(from: longClip, barCount: 36))
        XCTAssertEqual(longPeaks.count, 36)
        XCTAssertLessThan(longPeaks[4], 0.45)
        XCTAssertGreaterThan(longPeaks[13], 0.70)
        XCTAssertLessThan(longPeaks[22], 0.45)
        XCTAssertGreaterThan(longPeaks[32], 0.75)
    }

    func testFallbackEnvelopeIsDeterministicOrganicAndBounded() {
        let a1 = VoiceWaveformExtractor.fallbackEnvelope(attachmentID: "att-123", durationMillis: 12_400)
        let a2 = VoiceWaveformExtractor.fallbackEnvelope(attachmentID: "att-123", durationMillis: 12_400)
        let b = VoiceWaveformExtractor.fallbackEnvelope(attachmentID: "att-999", durationMillis: 12_400)
        XCTAssertEqual(a1.count, 36)
        XCTAssertEqual(a1, a2)
        XCTAssertNotEqual(a1, b)
        XCTAssertTrue(a1.allSatisfy { $0.isFinite && $0 >= 0.14 && $0 <= 1.0 })
        XCTAssertGreaterThan((a1.max() ?? 0) - (a1.min() ?? 0), 0.30, "Fallback waveform must never be flat")
    }

    func testLiveSamplerFoldsAndNormalizesLongRecordings() {
        let sampler = LiveVoiceWaveformSampler()
        for i in 0..<600 {
            let level = (i / 100) % 2 == 0 ? 0.05 : 0.85
            sampler.record(level: level)
        }
        let result = sampler.finalize(barCount: 36)
        XCTAssertEqual(result.count, 36)
        XCTAssertTrue(result.allSatisfy { $0.isFinite && $0 >= 0.14 && $0 <= 1.0 })
        XCTAssertGreaterThan((result.max() ?? 0) - (result.min() ?? 0), 0.35)
        sampler.reset()
        XCTAssertTrue(sampler.finalize().isEmpty)
    }

    func testLiveSamplerSilenceAndQuietAudioDoNotBrickWall() {
        let silent = LiveVoiceWaveformSampler()
        for _ in 0..<24 { silent.record(level: 0.0) }
        let silentBars = silent.finalize(barCount: 36)
        XCTAssertEqual(silentBars.count, 36)
        XCTAssertTrue(silentBars.allSatisfy { abs($0 - VoiceWaveformExtractor.minBarAmplitude) < 0.001 })

        let subThreshold = LiveVoiceWaveformSampler()
        for _ in 0..<24 { subThreshold.record(level: 0.00001) }
        let subBars = subThreshold.finalize(barCount: 36)
        XCTAssertEqual(subBars.count, 36)
        XCTAssertTrue(subBars.allSatisfy { abs($0 - VoiceWaveformExtractor.minBarAmplitude) < 0.001 })

        let quietWithOnePulse = LiveVoiceWaveformSampler()
        for i in 0..<36 { quietWithOnePulse.record(level: (15...20).contains(i) ? 0.5 : 0.0) }
        let pulseBars = quietWithOnePulse.finalize(barCount: 36)
        XCTAssertLessThan(pulseBars[0], 0.20)
        XCTAssertGreaterThan(pulseBars[17], 0.75)
    }

    func testVoiceWaveformStorePurgeEpochRejectsStaleWrites() {
        VoiceWaveformStore.clearMemoryCache()
        defer { VoiceWaveformStore.clearMemoryCache() }
        let account = UUID()
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: tempDir) }

        let oldEpoch = VoiceWaveformStore.currentPurgeEpoch
        VoiceWaveformStore.clearMemoryCache()
        XCTAssertGreaterThan(VoiceWaveformStore.currentPurgeEpoch, oldEpoch)

        let peaks: [Float] = Array(repeating: 0.7, count: 36)
        VoiceWaveformStore.save(peaks, attachmentID: "stale-att", account: account, expectedEpoch: oldEpoch)
        XCTAssertEqual(VoiceWaveformStore.memoryCacheCountForTesting, 0)
        VoiceWaveformStore.saveToDisk(peaks, attachmentID: "stale-att", directory: tempDir, expectedEpoch: oldEpoch)
        XCTAssertNil(VoiceWaveformStore.loadFromDisk(attachmentID: "stale-att", directory: tempDir))
    }

    @MainActor func testVoiceWaveformStoreCacheDiskAndClearOnStopAll() throws {
        VoiceWaveformStore.clearMemoryCache()
        let account = UUID()
        let tempDir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer {
            VoiceWaveformStore.clearMemoryCache()
            try? AttachmentRepository.eraseFiles(account: account)
            try? FileManager.default.removeItem(at: tempDir)
        }

        let samplePeaks: [Float] = (0..<36).map { Float(0.2 + 0.7 * Double($0) / 35.0) }
        VoiceWaveformStore.save(samplePeaks, attachmentID: "att-cache-test", account: account)
        XCTAssertEqual(VoiceWaveformStore.memoryCacheCountForTesting, 1)

        let loadedMem = try XCTUnwrap(VoiceWaveformStore.load(attachmentID: "att-cache-test", account: account))
        XCTAssertEqual(loadedMem.count, 36)

        VoiceNotePlaybackController.stopAll()
        XCTAssertEqual(VoiceWaveformStore.memoryCacheCountForTesting, 0)

        let loadedDisk = try XCTUnwrap(VoiceWaveformStore.load(attachmentID: "att-cache-test", account: account))
        XCTAssertEqual(loadedDisk.count, 36)
        for i in 0..<36 {
            XCTAssertEqual(loadedDisk[i], samplePeaks[i], accuracy: 0.02)
        }

        VoiceWaveformStore.clearMemoryCache()
        try AttachmentRepository.eraseFiles(account: account)
        XCTAssertNil(VoiceWaveformStore.load(attachmentID: "att-cache-test", account: account))

        VoiceWaveformStore.saveToDisk(samplePeaks, attachmentID: "dir-test", directory: tempDir)
        let fromCustomDir = try XCTUnwrap(VoiceWaveformStore.loadFromDisk(attachmentID: "dir-test", directory: tempDir))
        XCTAssertEqual(fromCustomDir.count, 36)
    }

    @MainActor func testVoiceNotePlayerExtractsPeaksBeforeDeletingTempFile() async throws {
        let dir = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let wav = dir.appendingPathComponent("extract.wav")
        try writeSegmentedWAV(at: wav, segments: [(0.4, 0.0), (0.6, 0.8), (0.4, 0.0)])

        let player = VoiceNotePlayer()
        defer {
            player.clear()
            try? FileManager.default.removeItem(at: dir)
        }
        var capturedPeaks: [Float]?
        player.onWaveformExtracted = { peaks in capturedPeaks = peaks }
        player.toggle { wav }

        let deadline = ContinuousClock.now + .seconds(5)
        while capturedPeaks == nil && .now < deadline {
            try await Task.sleep(for: .milliseconds(20))
        }
        let peaks = try XCTUnwrap(capturedPeaks)
        XCTAssertEqual(peaks.count, 36)
        XCTAssertGreaterThan(peaks[18], 0.70)
        player.clear()
        XCTAssertFalse(FileManager.default.fileExists(atPath: wav.path))
    }
}
