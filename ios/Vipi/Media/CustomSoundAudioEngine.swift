@preconcurrency import AVFoundation
import CryptoKit
import Foundation
import Observation
import VipiCore

/// Built-in calm presets synthesized deterministically on-device and mastered through
/// `CustomSoundAudioNormalizer` (`-16.0 LUFS`, `-1.0 dBTP`, `50 ms` fade-in, `20 ms` fade-out).
enum CustomSoundPreset: String, CaseIterable, Identifiable, Codable, Sendable {
    case chime
    case drop
    case pebble
    case wood

    var id: String { rawValue }

    var localizedTitle: String {
        switch self {
        case .chime:
            return String(localized: "Chime")
        case .drop:
            return String(localized: "Drop")
        case .pebble:
            return String(localized: "Pebble")
        case .wood:
            return String(localized: "Wood")
        }
    }

    var systemImage: String {
        switch self {
        case .chime:
            return "bell"
        case .drop:
            return "drop"
        case .pebble:
            return "circle.dotted"
        case .wood:
            return "leaf"
        }
    }

    var canonicalMediaId: String {
        "preset_\(rawValue)_v1"
    }
}

enum CustomSoundAudioError: Error, Equatable, Sendable {
    case tooQuiet
    case durationTooLong
    case invalidAudio
    case payloadTooLarge
    case containerValidationFailed(String)
    case encodingFailed
    case decodingFailed
    case permissionDenied
    case audioBusy
}

struct EncodedCustomSoundCaf: Equatable, Sendable {
    let cafData: Data
    let sha256: String
    let durationMs: Int64
    let byteLength: Int64
    let sampleRateHz: Int
    let normalized: CustomSoundNormalizedAudio
    let waveformBins: [Float]
    let preset: CustomSoundPreset?
}

/// Pure nonisolated DSP synthesizer, normalizer, `.caf` encoder/decoder, and trimmer for Phase 3
/// Recordable Custom Notification Sounds (`24 kHz` mono 16-bit Linear PCM `.caf`, `<= 5.0s`,
/// `<= 256 KiB`, `-16.0 LUFS`, `-1.0 dBTP`, `50 ms` fade-in).
enum CustomSoundAudioCodec: Sendable {
    static let targetSampleRateHz: Int = 24_000
    static let maxCaptureDurationSeconds: Double = Double(CustomSoundsPolicy.maxDurationMs) / 1_000.0
    static let recommendedMinDurationSeconds: Double = 0.5
    static let recommendedMaxDurationSeconds: Double = 4.0

    static func synthesizePresetSamples(
        _ preset: CustomSoundPreset,
        sampleRateHz: Int = CustomSoundAudioCodec.targetSampleRateHz
    ) -> [Float] {
        switch preset {
        case .chime:
            return synthesizeChime(sampleRateHz: sampleRateHz)
        case .drop:
            return synthesizeDrop(sampleRateHz: sampleRateHz)
        case .pebble:
            return synthesizePebble(sampleRateHz: sampleRateHz)
        case .wood:
            return synthesizeWood(sampleRateHz: sampleRateHz)
        }
    }

    static func synthesizePresetCaf(
        _ preset: CustomSoundPreset,
        sampleRateHz: Int = CustomSoundAudioCodec.targetSampleRateHz
    ) throws -> EncodedCustomSoundCaf {
        let samples = synthesizePresetSamples(preset, sampleRateHz: sampleRateHz)
        return try normalizeAndEncodeCaf(
            samples: samples,
            sampleRateHz: sampleRateHz,
            channels: 1,
            preset: preset
        )
    }

    static func normalizeAndEncodeCaf(
        samples: [Float],
        sampleRateHz: Int = CustomSoundAudioCodec.targetSampleRateHz,
        channels: Int = 1,
        preset: CustomSoundPreset? = nil
    ) throws -> EncodedCustomSoundCaf {
        let normalized = CustomSoundAudioNormalizer.normalize(
            samples: samples,
            sampleRateHz: sampleRateHz,
            channels: channels
        )
        guard normalized.accepted else {
            switch normalized.rejectedReason {
            case "silence_only":
                throw CustomSoundAudioError.tooQuiet
            case "duration_too_long":
                throw CustomSoundAudioError.durationTooLong
            default:
                throw CustomSoundAudioError.invalidAudio
            }
        }
        let cafData = try writeLinearPcmCaf(
            samples: normalized.outputSamples,
            sampleRateHz: normalized.sampleRateHz
        )
        let byteLength = Int64(cafData.count)
        guard byteLength > 0, byteLength <= CustomSoundsPolicy.maxPayloadBytes else {
            throw CustomSoundAudioError.payloadTooLarge
        }
        let validation = CustomSoundsCore.validateSoundContainer(
            filename: "custom.caf",
            declaredMime: "audio/x-caf",
            headerBytes: cafData.prefix(64),
            byteLength: byteLength,
            durationMs: normalized.durationMs
        )
        guard validation.valid else {
            throw CustomSoundAudioError.containerValidationFailed(validation.rejectedReason ?? "invalid")
        }
        let sha = sha256Hex(cafData)
        let bins = buildWaveformBins(samples: normalized.outputSamples, count: 40)
        return EncodedCustomSoundCaf(
            cafData: cafData,
            sha256: sha,
            durationMs: normalized.durationMs,
            byteLength: byteLength,
            sampleRateHz: normalized.sampleRateHz,
            normalized: normalized,
            waveformBins: bins,
            preset: preset
        )
    }

    static func writeLinearPcmCaf(samples: [Float], sampleRateHz: Int) throws -> Data {
        guard !samples.isEmpty else { throw CustomSoundAudioError.invalidAudio }
        let tempURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-sound-\(UUID().uuidString.lowercased()).caf")
        defer { try? FileManager.default.removeItem(at: tempURL) }

        let settings: [String: Any] = [
            AVFormatIDKey: kAudioFormatLinearPCM,
            AVSampleRateKey: Double(sampleRateHz),
            AVNumberOfChannelsKey: 1,
            AVLinearPCMBitDepthKey: 16,
            AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: true,
            AVLinearPCMIsNonInterleaved: false
        ]
        guard
            let format = AVAudioFormat(
                commonFormat: .pcmFormatFloat32,
                sampleRate: Double(sampleRateHz),
                channels: 1,
                interleaved: false
            ),
            let buffer = AVAudioPCMBuffer(
                pcmFormat: format,
                frameCapacity: AVAudioFrameCount(samples.count)
            ),
            let channel = buffer.floatChannelData?[0]
        else {
            throw CustomSoundAudioError.encodingFailed
        }
        buffer.frameLength = AVAudioFrameCount(samples.count)
        for idx in 0..<samples.count {
            channel[idx] = max(-1.0, min(1.0, samples[idx]))
        }
        do {
            let file = try AVAudioFile(
                forWriting: tempURL,
                settings: settings,
                commonFormat: .pcmFormatFloat32,
                interleaved: false
            )
            try file.write(from: buffer)
        } catch {
            throw CustomSoundAudioError.encodingFailed
        }
        guard let data = try? Data(contentsOf: tempURL), !data.isEmpty else {
            throw CustomSoundAudioError.encodingFailed
        }
        return data
    }

    static func decodeAudioFileToMonoSamples(
        at url: URL
    ) throws -> (samples: [Float], sampleRateHz: Int, durationMs: Int64) {
        let file: AVAudioFile
        do {
            file = try AVAudioFile(forReading: url)
        } catch {
            throw CustomSoundAudioError.decodingFailed
        }
        let sourceRate = Int(file.processingFormat.sampleRate.rounded())
        let totalFrames = Int(file.length)
        let channels = Int(file.processingFormat.channelCount)
        guard sourceRate >= CustomSoundAudioNormalizer.minSampleRateHz,
            sourceRate <= CustomSoundAudioNormalizer.maxSampleRateHz,
            channels >= 1,
            totalFrames > 0
        else {
            throw CustomSoundAudioError.decodingFailed
        }
        let maxReadableFrames = min(totalFrames, sourceRate * 15)
        guard
            let buffer = AVAudioPCMBuffer(
                pcmFormat: file.processingFormat,
                frameCapacity: AVAudioFrameCount(maxReadableFrames)
            )
        else {
            throw CustomSoundAudioError.decodingFailed
        }
        do {
            try file.read(into: buffer, frameCount: AVAudioFrameCount(maxReadableFrames))
        } catch {
            throw CustomSoundAudioError.decodingFailed
        }
        let readCount = Int(buffer.frameLength)
        guard readCount > 0, let channelData = buffer.floatChannelData else {
            throw CustomSoundAudioError.decodingFailed
        }
        var mono = [Float](repeating: 0, count: readCount)
        if channels == 1 {
            let ptr = channelData[0]
            for idx in 0..<readCount { mono[idx] = ptr[idx] }
        } else {
            let inv = Float(1.0 / Double(channels))
            for idx in 0..<readCount {
                var sum: Float = 0
                for ch in 0..<channels { sum += channelData[ch][idx] }
                mono[idx] = sum * inv
            }
        }
        let durationMs = Int64(((Double(readCount) * 1_000.0) / Double(sourceRate)).rounded())
        return (mono, sourceRate, durationMs)
    }

    static func decodeCafDataToMonoSamples(
        _ data: Data
    ) throws -> (samples: [Float], sampleRateHz: Int, durationMs: Int64) {
        let tempURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-decode-\(UUID().uuidString.lowercased()).caf")
        defer { try? FileManager.default.removeItem(at: tempURL) }
        try data.write(to: tempURL, options: .atomic)
        return try decodeAudioFileToMonoSamples(at: tempURL)
    }

    static func trimAndNormalize(
        sourceURL: URL,
        trimStartSeconds: Double,
        trimEndSeconds: Double
    ) throws -> EncodedCustomSoundCaf {
        let decoded = try decodeAudioFileToMonoSamples(at: sourceURL)
        let resampled: [Float]
        if decoded.sampleRateHz == targetSampleRateHz {
            resampled = decoded.samples
        } else {
            resampled = resampleLinear(
                samples: decoded.samples,
                fromRate: decoded.sampleRateHz,
                toRate: targetSampleRateHz
            )
        }
        let totalCount = resampled.count
        let startIdx = max(0, min(totalCount, Int((max(0, trimStartSeconds) * Double(targetSampleRateHz)).rounded())))
        let requestedEnd = Int((max(0, trimEndSeconds) * Double(targetSampleRateHz)).rounded())
        let maxEnd = min(totalCount, startIdx + targetSampleRateHz * Int(CustomSoundsPolicy.maxDurationMs / 1_000))
        let endIdx = max(startIdx, min(maxEnd, requestedEnd))
        guard endIdx > startIdx else {
            throw CustomSoundAudioError.invalidAudio
        }
        let sliced = Array(resampled[startIdx..<endIdx])
        return try normalizeAndEncodeCaf(
            samples: sliced,
            sampleRateHz: targetSampleRateHz,
            channels: 1,
            preset: nil
        )
    }

    static func buildWaveformBins(samples: [Float], count: Int = 40) -> [Float] {
        guard !samples.isEmpty, count > 0 else { return [] }
        let stride = max(1, samples.count / count)
        var bins: [Float] = []
        bins.reserveCapacity(count)
        for idx in 0..<count {
            let start = idx * stride
            guard start < samples.count else {
                bins.append(0)
                continue
            }
            let end = min(samples.count, start + stride)
            var peak: Float = 0
            for pos in start..<end {
                let mag = abs(samples[pos])
                if mag > peak { peak = mag }
            }
            bins.append(min(1.0, peak))
        }
        return bins
    }

    static func sha256Hex(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }

    private static func resampleLinear(samples: [Float], fromRate: Int, toRate: Int) -> [Float] {
        guard !samples.isEmpty, fromRate > 0, toRate > 0 else { return [] }
        if fromRate == toRate { return samples }
        let ratio = Double(fromRate) / Double(toRate)
        let outCount = max(1, Int((Double(samples.count) / ratio).rounded()))
        var out = [Float](repeating: 0, count: outCount)
        for idx in 0..<outCount {
            let srcPos = Double(idx) * ratio
            let i0 = min(samples.count - 1, Int(srcPos))
            let i1 = min(samples.count - 1, i0 + 1)
            let frac = Float(srcPos - Double(i0))
            out[idx] = samples[i0] + (samples[i1] - samples[i0]) * frac
        }
        return out
    }

    private static func synthesizeChime(sampleRateHz: Int) -> [Float] {
        let count = Int((0.95 * Double(sampleRateHz)).rounded())
        var out = [Float](repeating: 0, count: count)
        let fs = Double(sampleRateHz)
        for idx in 0..<count {
            let t = Double(idx) / fs
            let env = exp(-1.6 * t) * (1.0 + 0.05 * sin(2.0 * .pi * 5.0 * t))
            let fundamental = sin(2.0 * .pi * 523.25 * t) * 0.55
            let fifth = sin(2.0 * .pi * 783.99 * t) * 0.30
            let shimmer = sin(2.0 * .pi * 1318.51 * t) * 0.15 * exp(-1.2 * t)
            out[idx] = Float((fundamental + fifth + shimmer) * env * 0.35)
        }
        return out
    }

    private static func synthesizeDrop(sampleRateHz: Int) -> [Float] {
        let duration = 0.65
        let count = Int((duration * Double(sampleRateHz)).rounded())
        var out = [Float](repeating: 0, count: count)
        let fs = Double(sampleRateHz)
        var phase = 0.0
        for idx in 0..<count {
            let t = Double(idx) / fs
            let progress = t / duration
            let freq = 420.0 + 460.0 * pow(progress, 0.85)
            phase += 2.0 * .pi * freq / fs
            let env = pow(sin(.pi * progress), 0.7) * exp(-1.1 * t)
            let body = sin(phase) * 0.78 + sin(phase * 1.5) * 0.22 * exp(-2.0 * t)
            out[idx] = Float(body * env * 0.35)
        }
        return out
    }

    private static func synthesizePebble(sampleRateHz: Int) -> [Float] {
        let count = Int((0.75 * Double(sampleRateHz)).rounded())
        var out = [Float](repeating: 0, count: count)
        let fs = Double(sampleRateHz)
        for idx in 0..<count {
            let t = Double(idx) / fs
            let firstEnv = exp(-3.2 * t)
            let first = (sin(2.0 * .pi * 660.0 * t) * 0.7 + sin(2.0 * .pi * 990.0 * t) * 0.3) * firstEnv
            let second: Double
            if t >= 0.28 {
                let dt = t - 0.28
                let secondEnv = exp(-3.0 * dt)
                second = (sin(2.0 * .pi * 880.0 * dt) * 0.72 + sin(2.0 * .pi * 1320.0 * dt) * 0.28) * secondEnv
            } else {
                second = 0.0
            }
            out[idx] = Float((first * 0.65 + second * 0.75) * 0.35)
        }
        return out
    }

    private static func synthesizeWood(sampleRateHz: Int) -> [Float] {
        let count = Int((0.80 * Double(sampleRateHz)).rounded())
        var out = [Float](repeating: 0, count: count)
        let fs = Double(sampleRateHz)
        for idx in 0..<count {
            let t = Double(idx) / fs
            let env = exp(-1.8 * t)
            let tone =
                sin(2.0 * .pi * 587.33 * t) * 0.58
                + sin(2.0 * .pi * 880.0 * t) * 0.27 * exp(-0.9 * t)
                + sin(2.0 * .pi * 1174.66 * t) * 0.15 * exp(-2.2 * t)
            out[idx] = Float(tone * env * 0.35)
        }
        return out
    }
}

/// `@MainActor` recorder, trimmer, and normalized-preview player for custom notification sounds.
/// Always plays post-`CustomSoundAudioNormalizer` `.caf` buffers (never raw mic audio) and
/// restores `AVAudioSession` cleanly on stop, cancel, interruption, or deallocation.
@MainActor @Observable final class CustomSoundAudioEngine: NSObject, AVAudioRecorderDelegate, AVAudioPlayerDelegate {
    enum Phase: Equatable, Sendable {
        case idle
        case recording
        case ready
        case denied
        case failed(String)
    }

    private final class ResourceBox: @unchecked Sendable {
        var recorder: AVAudioRecorder?
        var player: AVAudioPlayer?
        var rawRecordingURL: URL?
        var previewURL: URL?
        var ownsSession = false
        var sessionGeneration: UInt64?

        func teardown() {
            recorder?.delegate = nil
            recorder?.stop()
            recorder = nil
            player?.delegate = nil
            player?.stop()
            player = nil
            if let rawRecordingURL {
                try? FileManager.default.removeItem(at: rawRecordingURL)
                self.rawRecordingURL = nil
            }
            if let previewURL {
                try? FileManager.default.removeItem(at: previewURL)
                self.previewURL = nil
            }
            if ownsSession {
                AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafeFromAnyThread(
                    expectedGeneration: sessionGeneration
                )
                ownsSession = false
                sessionGeneration = nil
            }
        }

        deinit { teardown() }
    }

    private(set) var phase: Phase = .idle
    private(set) var isPlayingPreview = false
    private(set) var elapsedSeconds: Double = 0
    private(set) var rawDurationSeconds: Double = 0
    private(set) var meterSamples: [Float] = []
    private(set) var encodedSound: EncodedCustomSoundCaf?
    var trimStartSeconds: Double = 0
    var trimEndSeconds: Double = CustomSoundAudioCodec.maxCaptureDurationSeconds

    @ObservationIgnored private let resources = ResourceBox()
    @ObservationIgnored private var meterTask: Task<Void, Never>?
    @ObservationIgnored private var activeGeneration = UUID()

    deinit {
        meterTask?.cancel()
        resources.teardown()
    }

    func selectPreset(_ preset: CustomSoundPreset) async {
        stopRecordingAndPreview()
        let gen = activeGeneration
        let encoded = await Task.detached(priority: .userInitiated) {
            try? CustomSoundAudioCodec.synthesizePresetCaf(preset)
        }.value
        guard activeGeneration == gen else { return }
        guard let encoded else {
            phase = .failed(String(localized: "Couldn’t prepare this sound. Try again."))
            return
        }
        clearRawRecording()
        encodedSound = encoded
        rawDurationSeconds = Double(encoded.durationMs) / 1_000.0
        trimStartSeconds = 0
        trimEndSeconds = rawDurationSeconds
        meterSamples = encoded.waveformBins
        phase = .ready
    }

    func startRecording() async {
        stopRecordingAndPreview()
        clearRawRecording()
        encodedSound = nil
        let gen = activeGeneration
        let allowed = await AVAudioApplication.requestRecordPermission()
        guard activeGeneration == gen else { return }
        guard allowed else {
            phase = .denied
            return
        }
        guard AudioSessionCoordinator.canStartNonCallAudio() else {
            phase = .failed(String(localized: "Audio is busy right now. Try again in a moment."))
            return
        }
        VoiceAudioHandoff.claim(self) { [weak self] in
            self?.stopRecordingAndPreview()
        }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(
                .playAndRecord,
                mode: .default,
                options: [.defaultToSpeaker, .allowBluetoothHFP]
            )
            resources.sessionGeneration = AudioSessionCoordinator.markNonCallAudioActivated()
            try session.setActive(true)
            resources.ownsSession = true

            let url = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-rec-\(UUID().uuidString.lowercased()).caf")
            FileManager.default.createFile(
                atPath: url.path,
                contents: nil,
                attributes: [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete]
            )
            let settings: [String: Any] = [
                AVFormatIDKey: kAudioFormatLinearPCM,
                AVSampleRateKey: Double(CustomSoundAudioCodec.targetSampleRateHz),
                AVNumberOfChannelsKey: 1,
                AVLinearPCMBitDepthKey: 16,
                AVLinearPCMIsFloatKey: false,
                AVLinearPCMIsBigEndianKey: true,
                AVLinearPCMIsNonInterleaved: false
            ]
            let recorder = try AVAudioRecorder(url: url, settings: settings)
            recorder.delegate = self
            recorder.isMeteringEnabled = true
            recorder.prepareToRecord()
            guard recorder.record(forDuration: CustomSoundAudioCodec.maxCaptureDurationSeconds) else {
                throw CustomSoundAudioError.encodingFailed
            }
            resources.rawRecordingURL = url
            resources.recorder = recorder
            elapsedSeconds = 0
            meterSamples = []
            phase = .recording
            startMeterLoop(generation: gen)
        } catch {
            stopRecordingAndPreview()
            phase = .failed(String(localized: "Couldn’t start recording. Try again."))
        }
    }

    func stopRecording() {
        guard phase == .recording, let recorder = resources.recorder else { return }
        elapsedSeconds = min(CustomSoundAudioCodec.maxCaptureDurationSeconds, recorder.currentTime)
        meterTask?.cancel()
        meterTask = nil
        recorder.delegate = nil
        recorder.stop()
        resources.recorder = nil
        deactivateSessionIfOwned()
        VoiceAudioHandoff.release(self)
        finalizeRecordedAudio()
    }

    func applyTrim() async {
        guard let url = resources.rawRecordingURL else { return }
        stopPreview()
        let start = max(0, min(trimStartSeconds, rawDurationSeconds))
        let maxWindowEnd = min(rawDurationSeconds, start + CustomSoundAudioCodec.maxCaptureDurationSeconds)
        let end = max(start + 0.1, min(maxWindowEnd, trimEndSeconds))
        trimStartSeconds = start
        trimEndSeconds = end
        let gen = activeGeneration
        let result = await Task.detached(priority: .userInitiated) { () -> Result<EncodedCustomSoundCaf, Error> in
            Result {
                try CustomSoundAudioCodec.trimAndNormalize(
                    sourceURL: url,
                    trimStartSeconds: start,
                    trimEndSeconds: end
                )
            }
        }.value
        guard activeGeneration == gen else { return }
        applyNormalizationResult(result)
    }

    func playPreview() {
        guard let cafData = encodedSound?.cafData else { return }
        playPreview(cafData: cafData)
    }

    func playPreview(cafData: Data) {
        stopPreview()
        guard AudioSessionCoordinator.canStartNonCallAudio() else { return }
        VoiceAudioHandoff.claim(self) { [weak self] in
            self?.stopPreview()
        }
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default, options: [.duckOthers])
            resources.sessionGeneration = AudioSessionCoordinator.markNonCallAudioActivated()
            try session.setActive(true)
            resources.ownsSession = true
            let tempURL = FileManager.default.temporaryDirectory
                .appendingPathComponent("vipi-preview-\(UUID().uuidString.lowercased()).caf")
            try cafData.write(to: tempURL, options: .atomic)
            try? FileManager.default.setAttributes(
                [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
                ofItemAtPath: tempURL.path
            )
            let player = try AVAudioPlayer(contentsOf: tempURL)
            player.delegate = self
            player.prepareToPlay()
            resources.previewURL = tempURL
            resources.player = player
            if player.play() {
                isPlayingPreview = true
            } else {
                stopPreview()
            }
        } catch {
            stopPreview()
        }
    }

    func stopPreview() {
        resources.player?.delegate = nil
        resources.player?.stop()
        resources.player = nil
        if let previewURL = resources.previewURL {
            try? FileManager.default.removeItem(at: previewURL)
            resources.previewURL = nil
        }
        isPlayingPreview = false
        if resources.recorder == nil {
            deactivateSessionIfOwned()
            VoiceAudioHandoff.release(self)
        }
    }

    func stopRecordingAndPreview() {
        activeGeneration = UUID()
        meterTask?.cancel()
        meterTask = nil
        resources.recorder?.delegate = nil
        resources.recorder?.stop()
        resources.recorder = nil
        stopPreview()
        deactivateSessionIfOwned()
        VoiceAudioHandoff.release(self)
    }

    func reset() {
        stopRecordingAndPreview()
        clearRawRecording()
        encodedSound = nil
        elapsedSeconds = 0
        rawDurationSeconds = 0
        trimStartSeconds = 0
        trimEndSeconds = CustomSoundAudioCodec.maxCaptureDurationSeconds
        meterSamples = []
        phase = .idle
    }

    nonisolated func audioRecorderDidFinishRecording(_ recorder: AVAudioRecorder, successfully flag: Bool) {
        Task { @MainActor [weak self] in
            guard let self, self.resources.recorder === recorder, self.phase == .recording else { return }
            self.elapsedSeconds = min(CustomSoundAudioCodec.maxCaptureDurationSeconds, recorder.currentTime)
            self.meterTask?.cancel()
            self.meterTask = nil
            self.resources.recorder = nil
            self.deactivateSessionIfOwned()
            VoiceAudioHandoff.release(self)
            if flag {
                self.finalizeRecordedAudio()
            } else {
                self.phase = .failed(String(localized: "Couldn’t finish recording. Try again."))
            }
        }
    }

    nonisolated func audioPlayerDidFinishPlaying(_ player: AVAudioPlayer, successfully flag: Bool) {
        _ = flag
        Task { @MainActor [weak self] in
            guard let self, self.resources.player === player else { return }
            self.stopPreview()
        }
    }

    private func startMeterLoop(generation: UUID) {
        meterTask?.cancel()
        meterTask = Task { @MainActor [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(60))
                guard let self, self.activeGeneration == generation,
                    self.phase == .recording, let recorder = self.resources.recorder
                else { break }
                recorder.updateMeters()
                let power = recorder.averagePower(forChannel: 0)
                let level = max(0.05, min(1.0, (power + 55.0) / 55.0))
                self.elapsedSeconds = min(CustomSoundAudioCodec.maxCaptureDurationSeconds, recorder.currentTime)
                self.meterSamples.append(level)
                if self.meterSamples.count > 64 {
                    self.meterSamples.removeFirst(self.meterSamples.count - 64)
                }
                if recorder.currentTime >= CustomSoundAudioCodec.maxCaptureDurationSeconds {
                    self.stopRecording()
                    break
                }
            }
        }
    }

    private func finalizeRecordedAudio() {
        guard let url = resources.rawRecordingURL else {
            phase = .failed(String(localized: "Couldn’t finish recording. Try again."))
            return
        }
        let gen = activeGeneration
        Task { @MainActor [weak self] in
            let outcome = await Task.detached(priority: .userInitiated) {
                () -> (durationSec: Double, result: Result<EncodedCustomSoundCaf, Error>) in
                let decodedDur =
                    (try? CustomSoundAudioCodec.decodeAudioFileToMonoSamples(at: url)).map {
                        Double($0.durationMs) / 1_000.0
                    } ?? 0
                let clampedEnd = min(CustomSoundAudioCodec.maxCaptureDurationSeconds, decodedDur)
                let res = Result {
                    try CustomSoundAudioCodec.trimAndNormalize(
                        sourceURL: url,
                        trimStartSeconds: 0,
                        trimEndSeconds: max(0.15, clampedEnd)
                    )
                }
                return (clampedEnd, res)
            }.value
            guard let self, self.activeGeneration == gen else { return }
            self.rawDurationSeconds = max(0.15, outcome.durationSec)
            self.trimStartSeconds = 0
            self.trimEndSeconds = self.rawDurationSeconds
            self.applyNormalizationResult(outcome.result)
        }
    }

    private func applyNormalizationResult(_ result: Result<EncodedCustomSoundCaf, Error>) {
        switch result {
        case .success(let encoded):
            encodedSound = encoded
            meterSamples = encoded.waveformBins
            phase = .ready
        case .failure(let error):
            encodedSound = nil
            if let audioErr = error as? CustomSoundAudioError, audioErr == .tooQuiet {
                phase = .failed(String(localized: "Too quiet to hear — try recording a gentle chime"))
            } else {
                phase = .failed(String(localized: "Couldn’t prepare this sound. Try again."))
            }
        }
    }

    private func clearRawRecording() {
        if let rawRecordingURL = resources.rawRecordingURL {
            try? FileManager.default.removeItem(at: rawRecordingURL)
            resources.rawRecordingURL = nil
        }
    }

    private func deactivateSessionIfOwned() {
        if resources.ownsSession {
            AudioSessionCoordinator.deactivateNonCallAudioSessionIfSafe(
                expectedGeneration: resources.sessionGeneration
            )
            resources.ownsSession = false
            resources.sessionGeneration = nil
        }
    }
}
