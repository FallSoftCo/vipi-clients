import AVFoundation
import Foundation

extension LocalSpeechPair {
    nonisolated static func guidedMarks(
        pcm: BufferedPCM, text: String, language: String, marks: [SpeechMark]
    ) -> [SpeechMark] {
        let frames = pcm.samples.count / max(1, Int(pcm.channels))
        let window = max(1, Int(pcm.sampleRate * 0.01))
        guard frames > 0, pcm.sampleRate > 0 else { return [] }
        var energy: [Float] = []
        energy.reserveCapacity((frames + window - 1) / window)
        for start in stride(from: 0, to: frames, by: window) {
            let end = min(frames, start + window)
            var sum: Float = 0
            for i in start..<end {
                let value = pcm.samples[i]
                sum += value * value
            }
            energy.append(sqrt(sum / Float(end - start)))
        }
        let voiced = SpeechWordTiming.regions(
            energy: energy, window: window, frames: frames, sampleRate: pcm.sampleRate)
        return SpeechWordTiming.interpolate(
            text: text, language: language, marks: marks, regions: voiced,
            frames: frames, bytesPerFrame: 4, sampleRate: pcm.sampleRate)
    }

    nonisolated static func guidedMarks(file url: URL, text: String, language: String, marks: [SpeechMark])
        throws -> [SpeechMark]
    {
        let file = try AVAudioFile(forReading: url), format = file.processingFormat
        let frames = Int(file.length), window = max(1, Int(format.sampleRate * 0.01))
        guard frames > 0, frames < 10_000_000,
            let buffer = AVAudioPCMBuffer(pcmFormat: format, frameCapacity: AVAudioFrameCount(window * 40))
        else { throw LocalSpeechError.invalidAudio }
        var energy: [Float] = []
        while file.framePosition < file.length {
            try Task.checkCancellation()
            try file.read(into: buffer)
            guard buffer.frameLength > 0, let pcm = buffer.floatChannelData else { break }
            for start in stride(from: 0, to: Int(buffer.frameLength), by: window) {
                let end = min(Int(buffer.frameLength), start + window)
                var sum: Float = 0
                for i in start..<end {
                    let value = pcm[0][i]
                    sum += value * value
                }
                energy.append(sqrt(sum / Float(end - start)))
            }
        }
        let voiced = SpeechWordTiming.regions(
            energy: energy, window: window, frames: frames, sampleRate: format.sampleRate)
        return SpeechWordTiming.interpolate(
            text: text, language: language, marks: marks, regions: voiced,
            frames: frames, bytesPerFrame: Int(format.streamDescription.pointee.mBytesPerFrame),
            sampleRate: format.sampleRate)
    }

    nonisolated static func pruneCache(in root: URL, keeping output: URL) {
        let keys: Set<URLResourceKey> = [.fileSizeKey, .contentModificationDateKey]
        guard
            let files = try? FileManager.default.contentsOfDirectory(at: root, includingPropertiesForKeys: Array(keys))
        else { return }
        let cached = files.filter {
            $0.pathExtension == "caf"
                && $0.deletingPathExtension().lastPathComponent.range(of: "^[a-f0-9]{64}$", options: .regularExpression)
                    != nil
        }
        .compactMap { url -> (url: URL, bytes: Int, date: Date)? in
            guard let values = try? url.resourceValues(forKeys: keys) else { return nil }
            return (url, values.fileSize ?? 0, values.contentModificationDate ?? .distantPast)
        }.sorted { $0.date < $1.date }
        var total = cached.reduce(0) { $0 + $1.bytes }
        for file in cached where file.url != output {
            guard total > 64 * 1024 * 1024 else { break }
            do {
                try FileManager.default.removeItem(at: file.url)
                try? FileManager.default.removeItem(at: file.url.appendingPathExtension("words.json"))
                total -= file.bytes
            } catch {}
        }
    }

    nonisolated static func inspect(_ url: URL, loadPCM: Bool = false) throws -> RenderedSpeech {
        let file = try AVAudioFile(forReading: url)
        guard file.length > 0 else { throw LocalSpeechError.invalidAudio }
        var pcm: BufferedPCM? = nil
        if loadPCM, file.length < 10_000_000,
            let buffer = AVAudioPCMBuffer(
                pcmFormat: file.processingFormat, frameCapacity: AVAudioFrameCount(file.length))
        {
            try file.read(into: buffer)
            if buffer.frameLength > 0, let channel = buffer.floatChannelData?[0] {
                let count = Int(buffer.frameLength)
                pcm = BufferedPCM(
                    sampleRate: file.processingFormat.sampleRate,
                    channels: file.processingFormat.channelCount,
                    samples: Array(UnsafeBufferPointer(start: channel, count: count)))
            }
        }
        return RenderedSpeech(
            file: url, milliseconds: Double(file.length) * 1000 / file.processingFormat.sampleRate,
            sampleRate: file.processingFormat.sampleRate, channels: file.processingFormat.channelCount, pcm: pcm)
    }

    nonisolated private static func isMissingFileError(_ error: Error) -> Bool {
        let ns = error as NSError
        return (ns.domain == NSCocoaErrorDomain && ns.code == NSFileReadNoSuchFileError)
            || (ns.domain == NSPOSIXErrorDomain && ns.code == Int(ENOENT))
    }

    nonisolated private static func isCorruptAudioError(_ error: Error) -> Bool {
        if let speechError = error as? LocalSpeechError, case .invalidAudio = speechError {
            return true
        }
        let ns = error as NSError
        return (ns.domain == NSCocoaErrorDomain && ns.code == NSFileReadCorruptFileError)
            || ns.domain == "com.apple.coreaudio.avfaudio"
            || ns.domain == NSOSStatusErrorDomain
    }

    nonisolated static func readValidatedCache(
        output: URL, metadata: URL, spans: [(text: String, language: String)]
    ) throws -> RenderedSpeech? {
        try Task.checkCancellation()
        let fm = FileManager.default
        let hasAudio = fm.fileExists(atPath: output.path)
        let hasMetadata = fm.fileExists(atPath: metadata.path)
        guard hasAudio || hasMetadata else { return nil }
        guard hasAudio, hasMetadata else {
            try? fm.removeItem(at: output)
            try? fm.removeItem(at: metadata)
            return nil
        }
        let bytes: Data
        do {
            bytes = try Data(contentsOf: metadata)
        } catch is CancellationError {
            throw CancellationError()
        } catch  where isMissingFileError(error) {
            try? fm.removeItem(at: output)
            try? fm.removeItem(at: metadata)
            return nil
        } catch {
            throw error
        }
        try Task.checkCancellation()
        let rawMarks: [SpeechMark]
        do {
            rawMarks = try JSONDecoder().decode([SpeechMark].self, from: bytes)
        } catch is DecodingError {
            try? fm.removeItem(at: output)
            try? fm.removeItem(at: metadata)
            return nil
        } catch {
            throw error
        }
        let marks = SpeechChunks.alignedNativeMarks(rawMarks, spans: spans)
        do {
            try Task.checkCancellation()
            var inspected = try inspect(output, loadPCM: true)
            inspected.marks = marks
            return inspected
        } catch is CancellationError {
            throw CancellationError()
        } catch  where isMissingFileError(error) || isCorruptAudioError(error) {
            try? fm.removeItem(at: output)
            try? fm.removeItem(at: metadata)
            return nil
        } catch {
            throw error
        }
    }

    nonisolated static let canonicalSampleRate: Double = 24_000

    nonisolated private static func convertToCanonical24kHz(
        part: JoinedInput, format: AVAudioFormat
    ) throws -> (converted: AVAudioPCMBuffer, samples: [Float], inputRate: Double, inputBytesPerFrame: Int) {
        if let sourcePCM = part.timing.pcm {
            if sourcePCM.sampleRate == format.sampleRate && sourcePCM.channels == format.channelCount,
                let direct = sourcePCM.makePCMBuffer()
            {
                return (direct, sourcePCM.samples, sourcePCM.sampleRate, 4)
            }
            guard let buffer = sourcePCM.makePCMBuffer(),
                let converter = AVAudioConverter(from: buffer.format, to: format),
                let out = AVAudioPCMBuffer(
                    pcmFormat: format,
                    frameCapacity: AVAudioFrameCount(
                        ceil(Double(buffer.frameLength) * format.sampleRate / buffer.format.sampleRate)) + 64)
            else { throw LocalSpeechError.invalidAudio }
            let provider = ConverterInput(buffer)
            var error: NSError?
            let status = converter.convert(to: out, error: &error) { _, state in provider.next(state) }
            guard status != .error, error == nil, out.frameLength > 0, let channel = out.floatChannelData?[0]
            else { throw error ?? LocalSpeechError.invalidAudio as NSError }
            let samples = Array(UnsafeBufferPointer(start: channel, count: Int(out.frameLength)))
            return (out, samples, sourcePCM.sampleRate, 4)
        }
        if let fileURL = part.file {
            let input = try AVAudioFile(forReading: fileURL)
            guard input.length > 0, input.length < 10_000_000,
                let buffer = AVAudioPCMBuffer(
                    pcmFormat: input.processingFormat, frameCapacity: AVAudioFrameCount(input.length))
            else { throw LocalSpeechError.invalidAudio }
            try input.read(into: buffer)
            guard let converter = AVAudioConverter(from: input.processingFormat, to: format),
                let out = AVAudioPCMBuffer(
                    pcmFormat: format,
                    frameCapacity: AVAudioFrameCount(
                        ceil(Double(buffer.frameLength) * format.sampleRate / buffer.format.sampleRate)) + 64)
            else { throw LocalSpeechError.invalidAudio }
            let provider = ConverterInput(buffer)
            var error: NSError?
            let status = converter.convert(to: out, error: &error) { _, state in provider.next(state) }
            guard status != .error, error == nil, out.frameLength > 0, let channel = out.floatChannelData?[0]
            else { throw error ?? LocalSpeechError.invalidAudio as NSError }
            let inputRate = input.processingFormat.sampleRate
            let inputBytesPerFrame = max(1, Int(input.processingFormat.streamDescription.pointee.mBytesPerFrame))
            let samples = Array(UnsafeBufferPointer(start: channel, count: Int(out.frameLength)))
            return (out, samples, inputRate, inputBytesPerFrame)
        }
        throw LocalSpeechError.invalidAudio
    }

    nonisolated private static func appendScaledMarks(
        from part: JoinedInput,
        into marks: inout [SpeechMark],
        textOffset: Int,
        frames: Int,
        convertedFrames: Int,
        inputRate: Double,
        inputBytesPerFrame: Int,
        format: AVAudioFormat
    ) {
        let outputBytes = Int(format.streamDescription.pointee.mBytesPerFrame)
        for mark in part.timing.marks
        where mark.start >= 0 && mark.start <= part.textLength && mark.length > 0
            && mark.length <= part.textLength - mark.start
        {
            let localFrame = Double(mark.byteSampleOffset) / Double(inputBytesPerFrame)
            let outputFrame = frames + Int((localFrame * format.sampleRate / inputRate).rounded())
            guard outputFrame >= frames, outputFrame < frames + convertedFrames else { continue }
            let end = mark.endByteSampleOffset.map { offset in
                let local = Double(offset) / Double(inputBytesPerFrame)
                return min(
                    frames + convertedFrames,
                    frames + Int((local * format.sampleRate / inputRate).rounded()))
                    * outputBytes
            }
            marks.append(
                .init(
                    start: textOffset + mark.start, length: mark.length,
                    byteSampleOffset: outputFrame * outputBytes, source: mark.source, endByteSampleOffset: end))
        }
    }

    /// Resamples and joins one or more rendered spans purely in memory into canonical `24_000 Hz`
    /// mono Float32 PCM (matching `LocalSpeechPair.join` and `HumanSpeechStitcher`), preserving
    /// exact UTF-16 word mark offsets across multi-language chunks.
    nonisolated static func joinInMemory(_ inputs: [JoinedInput]) throws -> RenderedSpeech {
        let format = AVAudioFormat(standardFormatWithSampleRate: canonicalSampleRate, channels: 1)!
        var frames = 0
        var boundaries: [Int] = [], marks: [SpeechMark] = [], textOffset = 0
        var joinedSamples: [Float] = []
        for part in inputs {
            let resampled = try convertToCanonical24kHz(part: part, format: format)
            if frames > 0 { boundaries.append(frames) }
            appendScaledMarks(
                from: part, into: &marks, textOffset: textOffset, frames: frames,
                convertedFrames: Int(resampled.converted.frameLength),
                inputRate: resampled.inputRate, inputBytesPerFrame: resampled.inputBytesPerFrame,
                format: format)
            textOffset += part.textLength
            joinedSamples.append(contentsOf: resampled.samples)
            frames += Int(resampled.converted.frameLength)
        }
        guard frames > 0 else { throw LocalSpeechError.invalidAudio }
        let pcm = BufferedPCM(sampleRate: format.sampleRate, channels: format.channelCount, samples: joinedSamples)
        return RenderedSpeech(
            file: URL(fileURLWithPath: "/dev/null"),
            milliseconds: Double(frames) * 1000 / format.sampleRate,
            sampleRate: format.sampleRate,
            channels: format.channelCount,
            marks: marks,
            boundaryFrames: boundaries,
            pcm: pcm)
    }

    nonisolated static func join(_ inputs: [JoinedInput], to output: URL) throws -> RenderedSpeech {
        let temporary = output.deletingLastPathComponent().appendingPathComponent("joined-\(UUID()).caf")
        defer { try? FileManager.default.removeItem(at: temporary) }
        let format = AVAudioFormat(standardFormatWithSampleRate: canonicalSampleRate, channels: 1)!
        var destination: AVAudioFile? = try AVAudioFile(forWriting: temporary, settings: format.settings)
        var frames = 0
        var boundaries: [Int] = [], marks: [SpeechMark] = [], textOffset = 0
        var joinedSamples: [Float] = []
        for part in inputs {
            let resampled = try convertToCanonical24kHz(part: part, format: format)
            if frames > 0 { boundaries.append(frames) }
            appendScaledMarks(
                from: part, into: &marks, textOffset: textOffset, frames: frames,
                convertedFrames: Int(resampled.converted.frameLength),
                inputRate: resampled.inputRate, inputBytesPerFrame: resampled.inputBytesPerFrame,
                format: format)
            textOffset += part.textLength
            try destination!.write(from: resampled.converted)
            joinedSamples.append(contentsOf: resampled.samples)
            frames += Int(resampled.converted.frameLength)
        }
        destination = nil
        MessageSpeechCache.protectFile(at: temporary)
        try VerifiedFileDownloader.publishAtomically(from: temporary, to: output)
        MessageSpeechCache.protectFile(at: output)
        let pcm = BufferedPCM(sampleRate: format.sampleRate, channels: format.channelCount, samples: joinedSamples)
        return RenderedSpeech(
            file: output,
            milliseconds: Double(frames) * 1000 / format.sampleRate,
            sampleRate: format.sampleRate,
            channels: format.channelCount,
            marks: marks,
            boundaryFrames: boundaries,
            pcm: pcm)
    }
}
