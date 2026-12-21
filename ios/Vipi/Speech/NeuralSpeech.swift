import AVFoundation
import Foundation
import os
import VipiCore

#if canImport(onnxruntime_objc)
import onnxruntime_objc
#endif

enum NeuralSpeechError: Error, Equatable, Sendable {
    case runtimeUnavailable
    case unsupportedLanguage(String)
    case voiceNotInstalled(String)
    case phonemizationFailed(String)
    case inferenceFailed(String)
    case emptyAudio
    case durationLimitExceeded
}

/// Ownership: Offline ONNX Runtime Piper VITS neural speech synthesizer using Vipi's clean-room
/// `PermissiveIpaPhonemizer` / pinyin / grapheme phonemizers and `onnxruntime-objc` runtime. Keeps
/// at most one active ONNX session resident in RAM so memory stays bounded on iPhone and iPad.
/// Threading: All ONNX session loading, inference, and eviction run on one private serial
/// `DispatchQueue` (never the UI actor or Swift cooperative pool).
/// Security: 100% on-device; only loads SHA-256-verified models from `NeuralVoiceStorage`.
final class NeuralSpeech: @unchecked Sendable {
    static let shared = NeuralSpeech()

    static var isRuntimeAvailable: Bool {
        #if canImport(onnxruntime_objc)
        true
        #else
        false
        #endif
    }

    static func identifier(for spec: NeuralVoiceSpec) -> String {
        "neural-vits-\(spec.id)"
    }

    final class Job: @unchecked Sendable {
        private let lock = NSLock()
        private var cancelled = false

        func cancel() {
            lock.lock()
            cancelled = true
            lock.unlock()
        }

        var isCancelled: Bool {
            lock.lock()
            defer { lock.unlock() }
            return cancelled
        }
    }

    #if canImport(onnxruntime_objc)
    private struct LoadedModel {
        let id: String
        let spec: NeuralVoiceSpec
        let config: PiperVoiceConfig
        let session: ORTSession
        let inputNames: Set<String>
        let outputNames: [String]
    }
    private var environment: ORTEnv?
    private var loaded: LoadedModel?
    #endif

    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "NeuralSpeech")

    private let queue = DispatchQueue(label: "co.fallsoft.vipi.neural-speech", qos: .userInitiated)
    private let storage: NeuralVoiceStorage

    init(storage: NeuralVoiceStorage = NeuralVoiceStorage()) {
        self.storage = storage
    }

    private nonisolated static func verifyFileMatchesSpec(
        _ url: URL, expectedBytes: Int64, expectedHex: String
    ) -> Bool? {
        do {
            let values = try url.resourceValues(forKeys: [.isRegularFileKey, .fileSizeKey])
            guard values.isRegularFile == true else { return nil }
            if let fileSize = values.fileSize, Int64(fileSize) != expectedBytes {
                return false
            }
            let result = try VerifiedFileDownloader.sha256File(
                url, maxBytes: expectedBytes, checkCancellation: false)
            return result.bytes == expectedBytes && result.sha256Hex == expectedHex.lowercased()
        } catch VerifiedFileDownloader.Failure.sizeExceeded {
            return false
        } catch {
            return nil
        }
    }

    /// Removes a neural voice pack ONLY when byte-size/SHA-256 verification explicitly returns
    /// `false` (never on `CancellationError` or transient I/O errors such as `EMFILE`/`ENOMEM`/`EIO`).
    /// Never logs text or PII.
    @discardableResult
    nonisolated static func removeCorruptPackIfNeeded(
        installed: (model: URL, config: URL, spec: NeuralVoiceSpec),
        stage: String,
        error: Error,
        storage: NeuralVoiceStorage,
        onPackRemoved: (@MainActor @Sendable (String) -> Void)? = nil
    ) -> Bool {
        if error is CancellationError { return false }
        let configMatches = verifyFileMatchesSpec(
            installed.config,
            expectedBytes: installed.spec.configBytes,
            expectedHex: installed.spec.configSha256)
        let modelMatches: Bool?
        if stage == "config_parse" && configMatches == false {
            modelMatches = nil
        } else {
            modelMatches = verifyFileMatchesSpec(
                installed.model,
                expectedBytes: installed.spec.onnxBytes,
                expectedHex: installed.spec.onnxSha256)
        }
        guard configMatches == false || modelMatches == false else { return false }
        try? storage.removeVoice(for: installed.spec)
        let nsError = error as NSError
        logger.error(
            "neural_pack_removed_corrupt voice_id=\(installed.spec.id, privacy: .public) stage=\(stage, privacy: .public) domain=\(nsError.domain, privacy: .public) code=\(nsError.code, privacy: .public)"
        )
        let voiceID = identifier(for: installed.spec)
        let language = installed.spec.language
        Task { @MainActor in
            LocalVoice.invalidateVoice(identifier: voiceID)
            if let onPackRemoved {
                onPackRemoved(language)
            } else {
                NeuralVoiceStore.shared.markCorruptPackRemoved(language: language)
            }
        }
        return true
    }

    func evict(voiceID: String) async {
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            let once = OnceContinuation(continuation)
            queue.async {
                #if canImport(onnxruntime_objc)
                if self.loaded?.id == voiceID {
                    self.loaded = nil
                }
                #endif
                once.resume()
            }
        }
    }

    func clear() {
        queue.async {
            #if canImport(onnxruntime_objc)
            self.loaded = nil
            #endif
        }
    }

    func prepare(language: String) async throws -> String {
        guard Self.isRuntimeAvailable else { throw NeuralSpeechError.runtimeUnavailable }
        guard let installed = storage.installedFiles(for: language) else {
            throw NeuralSpeechError.voiceNotInstalled(language)
        }
        return try await withCheckedThrowingContinuation { continuation in
            let once = OnceThrowingContinuation(continuation)
            queue.async {
                do {
                    #if canImport(onnxruntime_objc)
                    _ = try self.ensureLoadedLocked(installed: installed)
                    once.resume(returning: Self.identifier(for: installed.spec))
                    #else
                    throw NeuralSpeechError.runtimeUnavailable
                    #endif
                } catch {
                    once.resume(throwing: error)
                }
            }
        }
    }

    private enum PhonemizedSentence: Sendable {
        case symbols(String, useNFC: Bool = false, matchMultiChar: Bool = false)
        case tokens([String])
    }

    func render(
        _ text: String,
        language: String,
        to url: URL?,
        job: Job = Job()
    ) async throws -> RenderedSpeech {
        guard Self.isRuntimeAvailable else { throw NeuralSpeechError.runtimeUnavailable }
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, text.utf8.count <= FullMessageBudget.recordBytes else {
            throw LocalSpeechError.unavailable
        }
        guard let installed = storage.installedFiles(for: language) else {
            throw NeuralSpeechError.voiceNotInstalled(language)
        }

        let configSnapshot: PiperVoiceConfig = try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let once = OnceThrowingContinuation(continuation)
                queue.async {
                    do {
                        if job.isCancelled { throw CancellationError() }
                        #if canImport(onnxruntime_objc)
                        let model = try self.ensureLoadedLocked(installed: installed)
                        once.resume(returning: model.config)
                        #else
                        throw NeuralSpeechError.runtimeUnavailable
                        #endif
                    } catch {
                        once.resume(throwing: error)
                    }
                }
            }
        } onCancel: {
            job.cancel()
        }

        let effectivePhonemeType: String
        if installed.spec.phonemeType == "pinyin" || configSnapshot.phonemeType == "pinyin" {
            effectivePhonemeType = "pinyin"
        } else if installed.spec.phonemeType == "text" || configSnapshot.phonemeType == "text" {
            effectivePhonemeType = "text"
        } else {
            effectivePhonemeType = "rule_ipa"
        }

        let sentences: [PhonemizedSentence]
        switch effectivePhonemeType {
        case "pinyin":
            let reader = await Task.detached(priority: .userInitiated) {
                FullSentenceReadings.chineseReader
            }.value
            guard let reader else {
                throw NeuralSpeechError.phonemizationFailed(language)
            }
            sentences = PiperPhonemizer.pinyinSentences(
                readings: reader, text: text, phonemeIdMap: configSnapshot.phonemeIdMap
            ).map { .tokens($0) }
        case "text":
            sentences = PiperPhonemeEncoder.splitSentences(text).map { .symbols($0, useNFC: true) }
        default:
            let matchMultiChar = configSnapshot.phonemeType == "lithuanian"
            sentences = PermissiveIpaPhonemizer.phonemize(text, language: installed.spec.language).map {
                .symbols($0, useNFC: false, matchMultiChar: matchMultiChar)
            }
        }
        guard !sentences.isEmpty else {
            throw NeuralSpeechError.phonemizationFailed(language)
        }

        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                let once = OnceThrowingContinuation(continuation)
                queue.async {
                    do {
                        #if canImport(onnxruntime_objc)
                        let rendered = try self.synthesizeLocked(
                            text: text,
                            sentences: sentences,
                            installed: installed,
                            destinationURL: url,
                            job: job)
                        once.resume(returning: rendered)
                        #else
                        throw NeuralSpeechError.runtimeUnavailable
                        #endif
                    } catch {
                        if let url { try? FileManager.default.removeItem(at: url) }
                        once.resume(throwing: error)
                    }
                }
            }
        } onCancel: {
            job.cancel()
        }
    }

    #if canImport(onnxruntime_objc)
    private func ensureLoadedLocked(
        installed: (model: URL, config: URL, spec: NeuralVoiceSpec)
    ) throws -> LoadedModel {
        if let loaded, loaded.id == installed.spec.id {
            return loaded
        }
        let configData: Data
        do {
            configData = try Data(contentsOf: installed.config)
        } catch {
            Self.removeCorruptPackIfNeeded(installed: installed, stage: "config_read", error: error, storage: storage)
            throw error
        }
        let config: PiperVoiceConfig
        do {
            config = try PiperVoiceConfig.parse(data: configData)
        } catch {
            Self.removeCorruptPackIfNeeded(installed: installed, stage: "config_parse", error: error, storage: storage)
            throw error
        }
        let env: ORTEnv
        if let existing = environment {
            env = existing
        } else {
            env = try ORTEnv(loggingLevel: .warning)
            environment = env
        }
        let options = try ORTSessionOptions()
        try options.setIntraOpNumThreads(2)
        try options.setGraphOptimizationLevel(.basic)
        // Release prior session before allocating the next one to keep peak RAM low.
        loaded = nil
        let session: ORTSession
        let inputNames: Set<String>
        let outputNames: [String]
        do {
            session = try ORTSession(env: env, modelPath: installed.model.path, sessionOptions: options)
            inputNames = Set(try session.inputNames())
            outputNames = try session.outputNames()
        } catch {
            Self.removeCorruptPackIfNeeded(installed: installed, stage: "session", error: error, storage: storage)
            throw error
        }
        let fresh = LoadedModel(
            id: installed.spec.id,
            spec: installed.spec,
            config: config,
            session: session,
            inputNames: inputNames,
            outputNames: outputNames)
        loaded = fresh
        return fresh
    }

    private func runSentenceInferenceLocked(
        model: LoadedModel,
        ids: [Int64],
        params: NeuralInferenceParams,
        outputName: String
    ) throws -> [Float] {
        let inputData = ids.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }
        let inputTensor = try ORTValue(
            tensorData: inputData,
            elementType: .int64,
            shape: [1, NSNumber(value: ids.count)])

        let lengths: [Int64] = [Int64(ids.count)]
        let lengthsData = lengths.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }
        let lengthsTensor = try ORTValue(
            tensorData: lengthsData,
            elementType: .int64,
            shape: [1])

        let scales: [Float] = [params.noiseScale, params.lengthScale, params.noiseW]
        let scalesData = scales.withUnsafeBytes { raw -> NSMutableData in
            guard let base = raw.baseAddress else { return NSMutableData() }
            return NSMutableData(bytes: base, length: raw.count)
        }
        let scalesTensor = try ORTValue(
            tensorData: scalesData,
            elementType: .float,
            shape: [3])

        var inputs: [String: ORTValue] = [
            "input": inputTensor,
            "input_lengths": lengthsTensor,
            "scales": scalesTensor
        ]
        if model.inputNames.contains("sid") {
            let speakerId = model.config.resolveSpeakerId(specSpeakerId: model.spec.speakerId)
            let sid: [Int64] = [speakerId]
            let sidData = sid.withUnsafeBytes { raw -> NSMutableData in
                guard let base = raw.baseAddress else { return NSMutableData() }
                return NSMutableData(bytes: base, length: raw.count)
            }
            inputs["sid"] = try ORTValue(
                tensorData: sidData,
                elementType: .int64,
                shape: [1])
        }

        let outputs = try model.session.run(
            withInputs: inputs,
            outputNames: Set([outputName]),
            runOptions: nil)
        guard let audioValue = outputs[outputName] else {
            throw NeuralSpeechError.inferenceFailed("Missing audio output tensor \(outputName)")
        }
        let tensorData = try audioValue.tensorData()
        let sampleCount = tensorData.length / MemoryLayout<Float>.size
        guard sampleCount > 0 else { return [] }
        var chunk = [Float](repeating: 0, count: sampleCount)
        chunk.withUnsafeMutableBytes { dst in
            if let dstBase = dst.baseAddress {
                memcpy(dstBase, tensorData.bytes, sampleCount * MemoryLayout<Float>.size)
            }
        }
        return PiperPhonemeEncoder.sanitizeFloatSamples(chunk)
    }

    private func synthesizeLocked(
        text: String,
        sentences: [PhonemizedSentence],
        installed: (model: URL, config: URL, spec: NeuralVoiceSpec),
        destinationURL: URL?,
        job: Job
    ) throws -> RenderedSpeech {
        if job.isCancelled { throw CancellationError() }
        let model = try ensureLoadedLocked(installed: installed)
        guard let outputName = model.outputNames.first else {
            throw NeuralSpeechError.inferenceFailed("Model exposes no output tensor")
        }
        let sampleRate = model.config.sampleRate
        let pauseSamples = (sampleRate * 160) / 1000
        let maxFrames = sampleRate * 180
        var allSamples: [Float] = []
        allSamples.reserveCapacity(sampleRate * 2)

        let emptyIdsCount = PiperPhonemeEncoder.emptyEncodedCount(phonemeIdMap: model.config.phonemeIdMap)
        let baseParams = NeuralInferenceParams(
            noiseScale: model.config.noiseScale,
            lengthScale: model.config.lengthScale,
            noiseW: model.config.noiseW)
        for (index, sentence) in sentences.enumerated() {
            if job.isCancelled { throw CancellationError() }
            let ids = Self.encodeSentence(sentence, phonemeIdMap: model.config.phonemeIdMap)
            if ids.count <= emptyIdsCount { continue }
            let phonemeCount = PiperPhonemeEncoder.estimatePhonemeCount(
                encodedIdCount: ids.count,
                emptyIdsCount: emptyIdsCount,
                phonemeIdMap: model.config.phonemeIdMap)
            let sanitized: [Float]
            do {
                sanitized = try PiperPhonemeEncoder.synthesizeSentenceWithGuard(
                    sampleRate: sampleRate,
                    phonemeCount: phonemeCount,
                    baseParams: baseParams
                ) { params in
                    if job.isCancelled { throw CancellationError() }
                    return try self.runSentenceInferenceLocked(
                        model: model, ids: ids, params: params, outputName: outputName)
                }
            } catch PiperSynthesisGuardError.durationBoundExceeded {
                throw NeuralSpeechError.durationLimitExceeded
            }
            guard allSamples.count + sanitized.count <= maxFrames else {
                throw NeuralSpeechError.durationLimitExceeded
            }
            if !sanitized.isEmpty {
                allSamples.append(contentsOf: sanitized)
            }
            if index < sentences.count - 1 && allSamples.count + pauseSamples <= maxFrames {
                allSamples.append(contentsOf: repeatElement(Float(0), count: pauseSamples))
            }
        }

        guard !allSamples.isEmpty else {
            throw NeuralSpeechError.emptyAudio
        }
        let rate = Double(sampleRate)
        let pcm = BufferedPCM(sampleRate: rate, channels: 1, samples: allSamples)
        if let destinationURL {
            try Self.writePCM16Audio(samples: allSamples, sampleRate: sampleRate, to: destinationURL)
        }
        // Tag proportional fallback estimates as synthetic so they NEVER satisfy `marksCoverWords`
        // or bypass RMS voiced-energy alignment in `LocalSpeechPair.guidedMarks`.
        let marks = PiperPhonemeEncoder.estimateWordMarks(text: text, totalFrames: allSamples.count).map {
            SpeechMark(
                start: $0.startUTF16, length: $0.lengthUTF16, byteSampleOffset: $0.frame * 4,
                source: SpeechMark.syntheticEstimateSource)
        }
        return RenderedSpeech(
            file: destinationURL ?? URL(fileURLWithPath: "/dev/null"),
            milliseconds: Double(allSamples.count) * 1000.0 / rate,
            sampleRate: rate,
            channels: 1,
            marks: marks,
            pcm: pcm)
    }

    private static func encodeSentence(
        _ sentence: PhonemizedSentence, phonemeIdMap: [String: [Int]]
    ) -> [Int64] {
        switch sentence {
        case .symbols(let ipaSentence, let useNFC, let matchMultiChar):
            return PiperPhonemeEncoder.encode(
                ipaSentence, phonemeIdMap: phonemeIdMap, useNFC: useNFC, matchMultiChar: matchMultiChar)
        case .tokens(let tokens):
            return PiperPhonemeEncoder.encodeTokens(tokens, phonemeIdMap: phonemeIdMap)
        }
    }

    private static func writePCM16Audio(samples: [Float], sampleRate: Int, to url: URL) throws {
        let rate = Double(sampleRate)
        guard let processingFormat = AVAudioFormat(standardFormatWithSampleRate: rate, channels: 1),
            let buffer = AVAudioPCMBuffer(
                pcmFormat: processingFormat,
                frameCapacity: AVAudioFrameCount(samples.count)),
            let channel = buffer.floatChannelData?[0]
        else {
            throw LocalSpeechError.invalidAudio
        }
        buffer.frameLength = AVAudioFrameCount(samples.count)
        samples.withUnsafeBufferPointer { src in
            if let base = src.baseAddress {
                channel.update(from: base, count: samples.count)
            }
        }
        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: rate,
            AVNumberOfChannelsKey: 1,
            AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false,
            AVLinearPCMIsNonInterleaved: false
        ]
        let file = try AVAudioFile(forWriting: url, settings: settings)
        try file.write(from: buffer)
    }
    #endif
}
