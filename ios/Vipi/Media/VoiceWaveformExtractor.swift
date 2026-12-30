import AVFAudio
import CryptoKit
import Foundation
import os
import SwiftUI

/// Streaming PCM peak extractor, deterministic organic speech-envelope fallback,
/// live recording bin collector, account-scoped waveform cache, and tactile waveform bar renderer.
enum VoiceWaveformExtractor {
    static let defaultBarCount = 36
    static let miniBarCount = 24
    static let minBarAmplitude: Float = 0.14
    static let maxBarAmplitude: Float = 1.0
    private static let streamingChunkFrames: AVAudioFrameCount = 8_192

    /// Extracts `barCount` normalized amplitude bars (`0.14...1.0`) from any local audio URL
    /// using constant-memory streaming `AVAudioFile` reads (no duration cap — handles 180s+ notes).
    static func extractPeaks(from url: URL, barCount: Int = defaultBarCount) -> [Float]? {
        let count = max(1, barCount)
        guard let file = try? AVAudioFile(forReading: url) else { return nil }
        let format = file.processingFormat
        let channelCount = Int(format.channelCount)
        guard channelCount > 0, format.sampleRate > 0 else { return nil }
        guard let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: streamingChunkFrames) else {
            return nil
        }

        let estimatedFrames = file.length
        if estimatedFrames > 0 {
            return extractFixedLength(
                file: file, buffer: buffer, channelCount: channelCount, totalFrames: estimatedFrames, barCount: count
            )
        }
        return extractUnknownLength(file: file, buffer: buffer, channelCount: channelCount, barCount: count)
    }

    static func extractPeaksAsync(from url: URL, barCount: Int = defaultBarCount) async -> [Float]? {
        let task = Task.detached(priority: .utility) { () -> [Float]? in
            guard !Task.isCancelled else { return nil }
            return extractPeaks(from: url, barCount: barCount)
        }
        return await withTaskCancellationHandler {
            await task.value
        } onCancel: {
            task.cancel()
        }
    }

    /// Pure deterministic organic speech-envelope fallback seeded from `(attachmentID, durationMillis)`.
    /// Identical across launches and never renders a flat line.
    static func fallbackEnvelope(
        attachmentID: String,
        durationMillis: Int64?,
        barCount: Int = defaultBarCount
    ) -> [Float] {
        let count = max(1, barCount)
        let seed = fnv1a64(attachmentID: attachmentID, durationMillis: durationMillis ?? 0)
        var rng = SplitMix64(state: seed)
        let phraseCount = max(2.0, min(6.0, Double(durationMillis ?? 6_000) / 3_500.0 + 1.5))
        let p1 = rng.nextUnit() * .pi * 2
        let p2 = rng.nextUnit() * .pi * 2
        let p3 = rng.nextUnit() * .pi * 2
        let f1 = 2.2 + rng.nextUnit() * 1.4
        let f2 = 5.1 + rng.nextUnit() * 2.8
        let f3 = 9.4 + rng.nextUnit() * 3.6
        let pauseCenter = 0.28 + rng.nextUnit() * 0.44

        var raw: [Float] = []
        raw.reserveCapacity(count)
        for i in 0..<count {
            let t = count > 1 ? Double(i) / Double(count - 1) : 0.5
            let edge = min(1.0, sin(t * .pi) * 1.85)
            let phraseWave = 0.58 + 0.42 * sin(t * .pi * phraseCount + p1)
            let syllable = 0.52 + 0.28 * sin(t * .pi * f1 + p2) + 0.20 * cos(t * .pi * f2 + p3)
            let shimmer = 0.80 + 0.20 * sin(t * .pi * f3 + rng.nextUnit() * 0.9)
            let pauseDist = abs(t - pauseCenter)
            let breathDip = pauseDist < 0.08 ? (0.35 + (pauseDist / 0.08) * 0.65) : 1.0
            let jitter = 0.86 + rng.nextUnit() * 0.28
            let value = max(0.0, edge * phraseWave * syllable * shimmer * breathDip * jitter)
            raw.append(Float(value))
        }
        return normalize(raw, ceilingCap: 0.90)
    }

    /// Resamples raw un-normalized energy values smoothly without clamping silence to `minBarAmplitude`.
    static func resampleRaw(_ peaks: [Float], to count: Int) -> [Float] {
        let target = max(1, count)
        guard !peaks.isEmpty else { return Array(repeating: 0, count: target) }
        let sanitized = peaks.map { $0.isFinite && $0 > 0 ? $0 : 0 }
        if sanitized.count == target {
            return sanitized
        }
        if sanitized.count == 1 {
            return Array(repeating: sanitized[0], count: target)
        }
        var out = [Float](repeating: 0, count: target)
        let lastSrc = Double(sanitized.count - 1)
        for i in 0..<target {
            let pos = (Double(i) / Double(max(1, target - 1))) * lastSrc
            let lo = Int(pos.rounded(.down))
            let hi = min(sanitized.count - 1, lo + 1)
            let frac = Float(pos - Double(lo))
            let blended = sanitized[lo] * (1 - frac) + sanitized[hi] * frac
            out[i] = blended.isFinite && blended > 0 ? blended : 0
        }
        return out
    }

    /// Resamples any peak array smoothly to a different bar count (e.g., 36 inline -> 24 mini).
    static func resample(_ peaks: [Float], to count: Int) -> [Float] {
        let target = max(1, count)
        guard !peaks.isEmpty else { return Array(repeating: minBarAmplitude, count: target) }
        if peaks.count == target {
            return peaks.map { clamp($0) }
        }
        if peaks.count == 1 {
            return Array(repeating: clamp(peaks[0]), count: target)
        }
        var out = [Float](repeating: minBarAmplitude, count: target)
        let lastSrc = Double(peaks.count - 1)
        for i in 0..<target {
            let pos = (Double(i) / Double(max(1, target - 1))) * lastSrc
            let lo = Int(pos.rounded(.down))
            let hi = min(peaks.count - 1, lo + 1)
            let frac = Float(pos - Double(lo))
            let blended = peaks[lo] * (1 - frac) + peaks[hi] * frac
            out[i] = clamp(blended)
        }
        return out
    }

    /// Normalizes raw energy values using a robust 95th-percentile ceiling and smooths neighbors.
    static func normalize(_ raw: [Float], ceilingCap: Float = maxBarAmplitude) -> [Float] {
        guard !raw.isEmpty else { return [] }
        let finite = raw.map { $0.isFinite && $0 > 0 ? $0 : 0 }
        let sorted = finite.sorted()
        let p95Index = min(sorted.count - 1, max(0, Int(Double(sorted.count - 1) * 0.95)))
        let p95 = sorted[p95Index]
        let peak = sorted.last ?? 0
        let ceiling = max(p95, peak * 0.72)
        guard ceiling > 1e-4 else {
            return Array(repeating: minBarAmplitude, count: finite.count)
        }
        let span = max(0, min(maxBarAmplitude, ceilingCap) - minBarAmplitude)
        let mapped = finite.map { value -> Float in
            let ratio = min(1.0, max(0.0, value / ceiling))
            let curved = powf(ratio, 0.78)
            return minBarAmplitude + curved * span
        }
        guard mapped.count >= 3 else { return mapped.map { clamp($0) } }
        var smoothed = mapped
        for i in 1..<(mapped.count - 1) {
            smoothed[i] = clamp(mapped[i - 1] * 0.16 + mapped[i] * 0.68 + mapped[i + 1] * 0.16)
        }
        return smoothed
    }

    private static func clamp(_ value: Float) -> Float {
        guard value.isFinite else { return minBarAmplitude }
        return min(maxBarAmplitude, max(minBarAmplitude, value))
    }

    private static func extractFixedLength(
        file: AVAudioFile,
        buffer: AVAudioPCMBuffer,
        channelCount: Int,
        totalFrames: AVAudioFramePosition,
        barCount: Int
    ) -> [Float]? {
        var sumSq = [Double](repeating: 0, count: barCount)
        var counts = [Int](repeating: 0, count: barCount)
        var peaks = [Float](repeating: 0, count: barCount)
        var frameOffset: AVAudioFramePosition = 0
        let framesPerBucket = max(1.0, Double(totalFrames) / Double(barCount))
        let strideStep = max(1, Int(framesPerBucket / 256))

        while frameOffset < totalFrames {
            guard !Task.isCancelled else { return nil }
            buffer.frameLength = 0
            do {
                try file.read(into: buffer, frameCount: streamingChunkFrames)
            } catch {
                break
            }
            let readFrames = Int(buffer.frameLength)
            guard readFrames > 0, let channelData = buffer.floatChannelData else { break }
            var local = 0
            while local < readFrames {
                let absFrame = frameOffset + AVAudioFramePosition(local)
                let bucket = min(barCount - 1, max(0, Int(Double(absFrame) / framesPerBucket)))
                var maxAbs: Float = 0
                for ch in 0..<channelCount {
                    let s = abs(channelData[ch][local])
                    if s > maxAbs { maxAbs = s }
                }
                let d = Double(maxAbs)
                sumSq[bucket] += d * d
                counts[bucket] += 1
                if maxAbs > peaks[bucket] { peaks[bucket] = maxAbs }
                local += strideStep
            }
            frameOffset += AVAudioFramePosition(readFrames)
        }
        guard counts.contains(where: { $0 > 0 }) else { return nil }
        let combined = (0..<barCount).map { i -> Float in
            let rms = counts[i] > 0 ? Float((sumSq[i] / Double(counts[i])).squareRoot()) : 0
            return rms * 0.72 + peaks[i] * 0.28
        }
        return normalize(combined)
    }

    private static func extractUnknownLength(
        file: AVAudioFile,
        buffer: AVAudioPCMBuffer,
        channelCount: Int,
        barCount: Int
    ) -> [Float]? {
        var chunkEnergies: [Float] = []
        chunkEnergies.reserveCapacity(128)
        while true {
            guard !Task.isCancelled else { return nil }
            buffer.frameLength = 0
            do {
                try file.read(into: buffer, frameCount: streamingChunkFrames)
            } catch {
                break
            }
            let readFrames = Int(buffer.frameLength)
            guard readFrames > 0, let channelData = buffer.floatChannelData else { break }
            var sumSq: Double = 0
            var peak: Float = 0
            var samples = 0
            var local = 0
            while local < readFrames {
                var maxAbs: Float = 0
                for ch in 0..<channelCount {
                    let s = abs(channelData[ch][local])
                    if s > maxAbs { maxAbs = s }
                }
                let d = Double(maxAbs)
                sumSq += d * d
                if maxAbs > peak { peak = maxAbs }
                samples += 1
                local += 4
            }
            let rms = samples > 0 ? Float((sumSq / Double(samples)).squareRoot()) : 0
            chunkEnergies.append(rms * 0.72 + peak * 0.28)
            if chunkEnergies.count > 4_096 {
                var folded: [Float] = []
                folded.reserveCapacity(chunkEnergies.count / 2)
                var idx = 0
                while idx + 1 < chunkEnergies.count {
                    folded.append((chunkEnergies[idx] + chunkEnergies[idx + 1]) * 0.5)
                    idx += 2
                }
                chunkEnergies = folded
            }
        }
        guard !chunkEnergies.isEmpty else { return nil }
        return normalize(resampleRaw(chunkEnergies, to: barCount))
    }

    private static func fnv1a64(attachmentID: String, durationMillis: Int64) -> UInt64 {
        var hash: UInt64 = 0xcbf29ce484222325
        let prime: UInt64 = 0x100000001b3
        for byte in attachmentID.utf8 {
            hash ^= UInt64(byte)
            hash &*= prime
        }
        var dur = UInt64(bitPattern: durationMillis)
        for _ in 0..<8 {
            hash ^= dur & 0xFF
            hash &*= prime
            dur >>= 8
        }
        return hash
    }

    private struct SplitMix64 {
        var state: UInt64
        mutating func next() -> UInt64 {
            state &+= 0x9e3779b97f4a7c15
            var z = state
            z = (z ^ (z >> 30)) &* 0xbf58476d1ce4e5b9
            z = (z ^ (z >> 27)) &* 0x94d049bb133111eb
            return z ^ (z >> 31)
        }
        mutating func nextUnit() -> Double {
            Double(next() >> 11) / Double(1 << 53)
        }
    }
}

/// Bounded O(1)-memory collector capturing real live metering levels during voice recording.
final class LiveVoiceWaveformSampler: @unchecked Sendable {
    private static let maxBuckets = 288
    private var samples: [Float] = []

    func reset() {
        samples.removeAll(keepingCapacity: false)
    }

    func record(level: Double) {
        let clamped = level.isFinite ? Float(min(1.0, max(0.0, level))) : 0
        samples.append(clamped)
        if samples.count > Self.maxBuckets {
            var folded: [Float] = []
            folded.reserveCapacity(samples.count / 2)
            var i = 0
            while i + 1 < samples.count {
                folded.append(max(samples[i], samples[i + 1]))
                i += 2
            }
            samples = folded
        }
    }

    func finalize(barCount: Int = VoiceWaveformExtractor.defaultBarCount) -> [Float] {
        guard !samples.isEmpty else { return [] }
        return VoiceWaveformExtractor.normalize(VoiceWaveformExtractor.resampleRaw(samples, to: barCount))
    }
}

/// Account-scoped in-memory + encrypted-vault + optional disk cache for extracted voice waveforms.
/// Memory cache is purged on `VoiceNotePlaybackController.stopAll()` (logout / account deletion).
enum VoiceWaveformStore {
    static let recordKind = "voice-waveform"
    static let maxMemoryEntries = 256

    private struct CacheState: Sendable {
        var entries: [String: [Float]] = [:]
        var order: [String] = []
        var purgeEpoch: UInt64 = 0
    }

    private static let memoryCache = OSAllocatedUnfairLock(initialState: CacheState())

    static var currentPurgeEpoch: UInt64 {
        memoryCache.withLock { $0.purgeEpoch }
    }

    static func clearMemoryCache() {
        memoryCache.withLock { state in
            state.purgeEpoch &+= 1
            state.entries.removeAll(keepingCapacity: false)
            state.order.removeAll(keepingCapacity: false)
        }
    }

    static var memoryCacheCountForTesting: Int {
        memoryCache.withLock { $0.entries.count }
    }

    /// Resolves cached peaks from memory, then encrypted `MessageVault` (when provided),
    /// then account-scoped disk cache under `Caches/Attachments/<account>/waveforms/`.
    static func load(attachmentID: String, vault: MessageVault? = nil, account: UUID? = nil) -> [Float]? {
        guard isValidID(attachmentID) else { return nil }
        let memKey = memoryKey(attachmentID: attachmentID, account: account)
        let epoch = currentPurgeEpoch
        if let hit = memoryGet(memKey) { return hit }
        if let vault, let stored = loadFromVault(attachmentID: attachmentID, vault: vault) {
            memorySet(memKey, peaks: stored, expectedEpoch: epoch)
            return stored
        }
        if let account, let dir = accountDiskDirectory(account: account),
            let disk = loadFromDisk(attachmentID: attachmentID, directory: dir)
        {
            memorySet(memKey, peaks: disk, expectedEpoch: epoch)
            return disk
        }
        return nil
    }

    static func save(
        _ peaks: [Float],
        attachmentID: String,
        vault: MessageVault? = nil,
        account: UUID? = nil,
        expectedEpoch: UInt64? = nil
    ) {
        guard isValidID(attachmentID), !peaks.isEmpty else { return }
        if let expectedEpoch, currentPurgeEpoch != expectedEpoch { return }
        let clamped = peaks.map { $0.isFinite ? min(1.0, max(VoiceWaveformExtractor.minBarAmplitude, $0)) : 0.14 }
        let memKey = memoryKey(attachmentID: attachmentID, account: account)
        guard memorySet(memKey, peaks: clamped, expectedEpoch: expectedEpoch) else { return }
        if let expectedEpoch, currentPurgeEpoch != expectedEpoch { return }
        if let vault, let data = encodeBytes(clamped) {
            try? vault.transaction {
                try vault.put(recordKind, attachmentID, data)
            }
        }
        if let account, let dir = accountDiskDirectory(account: account) {
            saveToDisk(clamped, attachmentID: attachmentID, directory: dir, expectedEpoch: expectedEpoch)
        }
    }

    static func loadFromDisk(attachmentID: String, directory: URL) -> [Float]? {
        let file = diskFileURL(attachmentID: attachmentID, directory: directory)
        guard let data = try? Data(contentsOf: file) else { return nil }
        return decodeBytes(data)
    }

    static func saveToDisk(
        _ peaks: [Float],
        attachmentID: String,
        directory: URL,
        expectedEpoch: UInt64? = nil
    ) {
        if let expectedEpoch, currentPurgeEpoch != expectedEpoch { return }
        guard let data = encodeBytes(peaks) else { return }
        let fm = FileManager.default
        try? fm.createDirectory(
            at: directory,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.complete]
        )
        var dirURL = directory
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? dirURL.setResourceValues(values)
        let file = diskFileURL(attachmentID: attachmentID, directory: directory)
        try? data.write(to: file, options: [.atomic, .completeFileProtection])
    }

    /// Account-scoped waveform directory nested inside `Caches/Attachments/<account>/`,
    /// so `AttachmentRepository.eraseFiles(account:)` automatically deletes it on account erasure.
    static func accountDiskDirectory(account: UUID) -> URL? {
        guard
            let caches = try? FileManager.default.url(
                for: .cachesDirectory, in: .userDomainMask, appropriateFor: nil, create: false
            )
        else { return nil }
        return
            caches
            .appendingPathComponent("Attachments", isDirectory: true)
            .appendingPathComponent(account.uuidString.lowercased(), isDirectory: true)
            .appendingPathComponent("waveforms", isDirectory: true)
    }

    private static func memoryKey(attachmentID: String, account: UUID?) -> String {
        "\(account?.uuidString.lowercased() ?? "vault")|\(attachmentID)"
    }

    private static func memoryGet(_ key: String) -> [Float]? {
        memoryCache.withLock { state in
            guard let peaks = state.entries[key] else { return nil }
            if let idx = state.order.firstIndex(of: key), idx != state.order.count - 1 {
                state.order.remove(at: idx)
                state.order.append(key)
            }
            return peaks
        }
    }

    @discardableResult
    private static func memorySet(_ key: String, peaks: [Float], expectedEpoch: UInt64? = nil) -> Bool {
        memoryCache.withLock { state in
            if let expectedEpoch, state.purgeEpoch != expectedEpoch { return false }
            if state.entries[key] == nil {
                while state.order.count >= maxMemoryEntries, let evicted = state.order.first {
                    state.order.removeFirst()
                    state.entries.removeValue(forKey: evicted)
                }
                state.order.append(key)
            }
            state.entries[key] = peaks
            return true
        }
    }

    private static func loadFromVault(attachmentID: String, vault: MessageVault) -> [Float]? {
        try? vault.transaction {
            guard let bytes = try vault.get(recordKind, attachmentID) else { return nil }
            return decodeBytes(bytes)
        }
    }

    private static func diskFileURL(attachmentID: String, directory: URL) -> URL {
        let digest = SHA256.hash(data: Data(attachmentID.utf8))
        let hex = digest.map { String(format: "%02x", $0) }.joined()
        return directory.appendingPathComponent("\(hex).wf")
    }

    private static func encodeBytes(_ peaks: [Float]) -> Data? {
        guard !peaks.isEmpty else { return nil }
        var bytes = Data(capacity: peaks.count)
        for p in peaks {
            let clamped = p.isFinite ? min(1.0, max(0.0, p)) : 0
            bytes.append(UInt8((clamped * 255.0).rounded()))
        }
        return bytes
    }

    private static func decodeBytes(_ data: Data) -> [Float]? {
        guard !data.isEmpty, data.count <= 256 else { return nil }
        return data.map { max(VoiceWaveformExtractor.minBarAmplitude, Float($0) / 255.0) }
    }

    private static func isValidID(_ id: String) -> Bool {
        (1...512).contains(id.utf16.count) && !id.contains("\0")
    }
}

/// Crisp vertical rounded waveform bars with smooth progress fill and gentle active-bar ripple.
/// Zero idle CPU when paused/stopped; respects `reduceMotion` and RTL layout direction.
struct VoiceWaveformBarsView: View {
    let peaks: [Float]
    let progress: Double
    var isPlaying: Bool = false
    var barCount: Int = VoiceWaveformExtractor.defaultBarCount
    var playedColor: Color? = nil
    var unplayedColor: Color? = nil
    var barWidth: CGFloat = 2.4
    var animationPhase: Double = 0
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.vipiThemeId) private var themeId
    @Environment(\.vipiOutgoingMessage) private var outgoingMessage

    var body: some View {
        let resolvedPlayed = playedColor ?? VipiDesign.waveformPlayed(outgoingMessage, theme: themeId)
        let resolvedUnplayed = unplayedColor ?? VipiDesign.waveformUnplayed(outgoingMessage, theme: themeId)
        let bars = VoiceWaveformExtractor.resample(peaks, to: barCount)
        let clampedProgress = progress.isFinite ? min(1.0, max(0.0, progress)) : 0.0
        let activeIdx = bars.isEmpty ? -1 : min(bars.count - 1, max(0, Int((clampedProgress * Double(bars.count)))))
        GeometryReader { geo in
            let maxBarHeight = max(6, geo.size.height - 2)
            HStack(alignment: .center, spacing: 0) {
                ForEach(bars.indices, id: \.self) { index in
                    let barPos = Double(index) / Double(max(1, bars.count - 1))
                    let isPlayed = clampedProgress > 0 && barPos <= clampedProgress
                    let ripple = rippleScale(index: index, activeIndex: activeIdx)
                    let height = max(3, min(maxBarHeight, CGFloat(bars[index]) * maxBarHeight * ripple))
                    Capsule(style: .continuous)
                        .fill(isPlayed ? resolvedPlayed : resolvedUnplayed)
                        .frame(width: barWidth, height: height)
                    if index < bars.count - 1 {
                        Spacer(minLength: 1)
                    }
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
        }
        .accessibilityHidden(true)
    }

    private func rippleScale(index: Int, activeIndex: Int) -> CGFloat {
        guard isPlaying, !reduceMotion, activeIndex >= 0 else { return 1.0 }
        let distance = abs(index - activeIndex)
        guard distance <= 1 else { return 1.0 }
        let wave = sin(animationPhase * 7.5 + Double(index) * 0.85)
        let strength = distance == 0 ? 0.14 : 0.07
        return CGFloat(1.0 + wave * strength)
    }
}
