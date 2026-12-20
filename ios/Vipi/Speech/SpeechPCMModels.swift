import AVFoundation
import Foundation
import VipiCore

/// An erased generation is never recreated by a new account or voice pair.
/// Late synthesis/join callbacks retain their old directory and cannot publish
/// private audio into the new generation after account deletion.
@MainActor enum MessageSpeechCache {
    private static let key = "vipi-private-speech-generation"
    private static var generation: UUID = {
        if let value = UserDefaults.standard.string(forKey: key), let id = UUID(uuidString: value) { return id }
        let id = UUID()
        UserDefaults.standard.set(id.uuidString, forKey: key)
        return id
    }()
    private static var parent: URL {
        FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent(
            "vipi-speech", isDirectory: true)
    }
    static var directory: URL { parent.appendingPathComponent(generation.uuidString.lowercased(), isDirectory: true) }
    nonisolated static func ensureProtectedDirectory(at url: URL) throws {
        var mutable = url
        try FileManager.default.createDirectory(
            at: mutable,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.completeUnlessOpen])
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? mutable.setResourceValues(values)
    }
    nonisolated static func protectFile(at url: URL) {
        var mutable = url
        try? FileManager.default.setAttributes(
            [.posixPermissions: 0o600, .protectionKey: FileProtectionType.completeUnlessOpen],
            ofItemAtPath: mutable.path)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? mutable.setResourceValues(values)
    }
    static func erase() throws {
        generation = UUID()
        UserDefaults.standard.set(generation.uuidString, forKey: key)
        if FileManager.default.fileExists(atPath: parent.path) { try FileManager.default.removeItem(at: parent) }
    }
}

enum LocalSpeechError: Error {
    case missingVoice(String), invalidAudio, unavailable, formatMismatch, notPrepared, timedOut
}

struct BufferedPCM: Sendable {
    let sampleRate: Double
    let channels: UInt32
    let samples: [Float]

    var byteCount: Int { samples.count * MemoryLayout<Float>.size }

    func makePCMBuffer() -> AVAudioPCMBuffer? {
        guard sampleRate > 0, channels > 0, !samples.isEmpty,
            let format = AVAudioFormat(standardFormatWithSampleRate: sampleRate, channels: channels)
        else { return nil }
        let frameCount = AVAudioFrameCount(samples.count / Int(channels))
        guard frameCount > 0, let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: frameCount),
            let dst = buffer.floatChannelData?[0]
        else { return nil }
        buffer.frameLength = frameCount
        samples.withUnsafeBufferPointer { src in
            if let base = src.baseAddress { dst.update(from: base, count: samples.count) }
        }
        return buffer
    }
}

struct RenderedSpeech: Sendable {
    let file: URL
    let milliseconds: Double
    let sampleRate: Double
    let channels: UInt32
    var marks: [SpeechMark] = []
    var boundaryFrames: [Int] = []
    var pcm: BufferedPCM? = nil
}

struct SpeechMark: Codable, Sendable {
    static let syntheticEstimateSource = "estimated_proportional"

    let start: Int
    let length: Int
    let byteSampleOffset: Int
    var source: String? = nil
    var endByteSampleOffset: Int? = nil

    var isSyntheticEstimate: Bool { source == Self.syntheticEstimateSource }
}

/// AVSpeechSynthesizer invokes buffer callbacks outside the main actor.
/// This object confines AVAudioFile / memory buffer capture and continuation completion to a lock.
final class SpeechFileWriter: @unchecked Sendable {
    private let lock = NSLock()
    private var file: AVAudioFile?
    private var capturedFormat: AVAudioFormat?
    private var capturedSamples: [Float] = []
    private var frames: AVAudioFramePosition = 0
    private var continuation: OnceThrowingContinuation<RenderedSpeech>?
    private let url: URL?
    private var marks: [SpeechMark] = []

    init(url: URL?, continuation: CheckedContinuation<RenderedSpeech, Error>) {
        self.url = url
        self.continuation = OnceThrowingContinuation(continuation)
    }

    private func extractFloatSamples(from pcm: AVAudioPCMBuffer) throws -> [Float] {
        let count = Int(pcm.frameLength)
        let channels = max(1, Int(pcm.format.channelCount))
        let interleaved = pcm.format.isInterleaved && channels > 1
        var out = [Float](repeating: 0, count: count)
        if let floatData = pcm.floatChannelData {
            if channels == 1 {
                out.withUnsafeMutableBufferPointer { dst in
                    dst.baseAddress!.update(from: floatData[0], count: count)
                }
            } else if interleaved {
                let base = floatData[0]
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += base[frame * channels + ch] }
                    out[frame] = sum / Float(channels)
                }
            } else {
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += floatData[ch][frame] }
                    out[frame] = sum / Float(channels)
                }
            }
            return out
        }
        if let int16Data = pcm.int16ChannelData {
            let scale: Float = 1.0 / 32768.0
            if channels == 1 {
                for i in 0..<count { out[i] = Float(int16Data[0][i]) * scale }
            } else if interleaved {
                let base = int16Data[0]
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += Float(base[frame * channels + ch]) * scale }
                    out[frame] = sum / Float(channels)
                }
            } else {
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += Float(int16Data[ch][frame]) * scale }
                    out[frame] = sum / Float(channels)
                }
            }
            return out
        }
        if let int32Data = pcm.int32ChannelData {
            let scale: Float = 1.0 / 2147483648.0
            if channels == 1 {
                for i in 0..<count { out[i] = Float(int32Data[0][i]) * scale }
            } else if interleaved {
                let base = int32Data[0]
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += Float(base[frame * channels + ch]) * scale }
                    out[frame] = sum / Float(channels)
                }
            } else {
                for frame in 0..<count {
                    var sum: Float = 0
                    for ch in 0..<channels { sum += Float(int32Data[ch][frame]) * scale }
                    out[frame] = sum / Float(channels)
                }
            }
            return out
        }
        throw LocalSpeechError.invalidAudio
    }

    static func scaleMarks(
        _ marks: [SpeechMark], fromBytesPerFrame: Int, toBytesPerFrame: Int = MemoryLayout<Float>.size
    ) -> [SpeechMark] {
        let src = max(1, fromBytesPerFrame)
        let dst = max(1, toBytesPerFrame)
        guard src != dst else { return marks }
        return marks.map { mark in
            SpeechMark(
                start: mark.start,
                length: mark.length,
                byteSampleOffset: (mark.byteSampleOffset / src) * dst,
                source: mark.source,
                endByteSampleOffset: mark.endByteSampleOffset.map { ($0 / src) * dst })
        }
    }

    func accept(_ buffer: AVAudioBuffer) {
        lock.lock()
        defer { lock.unlock() }
        guard let continuation else { return }
        do {
            guard let pcm = buffer as? AVAudioPCMBuffer else { throw LocalSpeechError.invalidAudio }
            if pcm.frameLength == 0 {
                let sampleRate: Double
                let channels: UInt32
                var outputPCM: BufferedPCM? = nil
                if let url {
                    guard let file, frames > 0 else { throw LocalSpeechError.invalidAudio }
                    sampleRate = file.processingFormat.sampleRate
                    channels = file.processingFormat.channelCount
                    let sourceBytesPerFrame = max(
                        1, Int((capturedFormat ?? file.processingFormat).streamDescription.pointee.mBytesPerFrame))
                    let scaledMarks = Self.scaleMarks(
                        marks, fromBytesPerFrame: sourceBytesPerFrame, toBytesPerFrame: MemoryLayout<Float>.size)
                    self.file = nil
                    self.capturedFormat = nil
                    self.continuation = nil
                    continuation.resume(
                        returning: RenderedSpeech(
                            file: url, milliseconds: Double(frames) * 1000 / sampleRate,
                            sampleRate: sampleRate, channels: channels, marks: scaledMarks))
                } else {
                    guard let capturedFormat, frames > 0, !capturedSamples.isEmpty else {
                        throw LocalSpeechError.invalidAudio
                    }
                    sampleRate = capturedFormat.sampleRate
                    channels = 1
                    let bytesPerFrame = max(1, Int(capturedFormat.streamDescription.pointee.mBytesPerFrame))
                    let scaledMarks = Self.scaleMarks(
                        marks, fromBytesPerFrame: bytesPerFrame, toBytesPerFrame: MemoryLayout<Float>.size)
                    outputPCM = BufferedPCM(sampleRate: sampleRate, channels: channels, samples: capturedSamples)
                    capturedSamples = []
                    self.capturedFormat = nil
                    self.continuation = nil
                    continuation.resume(
                        returning: RenderedSpeech(
                            file: URL(fileURLWithPath: "/dev/null"),
                            milliseconds: Double(frames) * 1000 / sampleRate,
                            sampleRate: sampleRate, channels: channels, marks: scaledMarks, pcm: outputPCM))
                }
            } else if let url {
                if file == nil {
                    capturedFormat = pcm.format
                    file = try AVAudioFile(
                        forWriting: url, settings: pcm.format.settings,
                        commonFormat: pcm.format.commonFormat, interleaved: pcm.format.isInterleaved)
                }
                guard file!.processingFormat == pcm.format else { throw LocalSpeechError.formatMismatch }
                try file!.write(from: pcm)
                frames += AVAudioFramePosition(pcm.frameLength)
            } else {
                if capturedFormat == nil {
                    capturedFormat = pcm.format
                } else if capturedFormat!.sampleRate != pcm.format.sampleRate
                    || capturedFormat!.channelCount != pcm.format.channelCount
                    || capturedFormat!.commonFormat != pcm.format.commonFormat
                    || capturedFormat!.isInterleaved != pcm.format.isInterleaved
                {
                    throw LocalSpeechError.formatMismatch
                }
                capturedSamples.append(contentsOf: try extractFloatSamples(from: pcm))
                frames += AVAudioFramePosition(pcm.frameLength)
            }
        } catch {
            self.file = nil
            self.capturedSamples = []
            self.capturedFormat = nil
            self.continuation = nil
            continuation.resume(throwing: error)
        }
    }
    func fail(_ error: Error) {
        lock.lock()
        defer { lock.unlock() }
        file = nil
        capturedSamples = []
        capturedFormat = nil
        continuation?.resume(throwing: error)
        continuation = nil
    }
    var hasFrames: Bool {
        lock.lock()
        defer { lock.unlock() }
        return frames > 0
    }
    func acceptMarkers(_ values: [AVSpeechSynthesisMarker]) {
        lock.lock()
        defer { lock.unlock() }
        for value in values where value.mark == .word {
            marks.append(
                SpeechMark(
                    start: value.textRange.location, length: value.textRange.length,
                    byteSampleOffset: value.byteSampleOffset))
        }
    }
}

final class ConverterInput: @unchecked Sendable {
    private let lock = NSLock()
    private let buffer: AVAudioPCMBuffer
    private var supplied = false
    init(_ buffer: AVAudioPCMBuffer) { self.buffer = buffer }
    func next(_ state: UnsafeMutablePointer<AVAudioConverterInputStatus>) -> AVAudioBuffer? {
        lock.lock()
        defer { lock.unlock() }
        if supplied {
            state.pointee = .endOfStream
            return nil
        }
        supplied = true
        state.pointee = .haveData
        return buffer
    }
}
