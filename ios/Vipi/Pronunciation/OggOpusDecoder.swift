import AVFoundation
import Foundation

enum OggOpusDecoderError: Error, Equatable, Sendable {
    case emptyInput
    case inputTooLarge(Int)
    case truncatedPage
    case invalidOggMagic
    case unsupportedOggVersion(UInt8)
    case unexpectedContinuation
    case unexpectedSerialNumber
    case missingOpusHead
    case invalidOpusHead
    case unsupportedChannelCount(Int)
    case unsupportedChannelMapping(UInt8)
    case missingOpusTags
    case invalidOpusTags
    case packetTooLarge(Int)
    case tooManyPackets(Int)
    case noAudioPackets
    case invalidOpusPacket
    case converterUnavailable
    case decodeFailed(Int)
    case decodeBudgetExceeded
    case durationLimitExceeded(Int)
    case emptyAudio
}

struct OggOpusHeader: Sendable, Equatable {
    let version: UInt8
    let channelCount: Int
    let preSkip: Int
    let inputSampleRate: UInt32
    let outputGainQ8: Int16
    let channelMappingFamily: UInt8

    var outputGainLinear: Float {
        if outputGainQ8 == 0 { return 1.0 }
        return Float(pow(10.0, Double(outputGainQ8) / (20.0 * 256.0)))
    }
}

struct OggOpusPacketStream: Sendable, Equatable {
    let header: OggOpusHeader
    let packets: [Data]
    let finalGranulePosition: Int64?
}

struct DecodedOpusPCM: Sendable {
    let sampleRate: Double
    let samples: [Float]

    var durationMilliseconds: Double {
        guard sampleRate > 0 else { return 0 }
        return Double(samples.count) * 1000.0 / sampleRate
    }

    var bufferedPCM: BufferedPCM {
        BufferedPCM(sampleRate: sampleRate, channels: 1, samples: samples)
    }
}

/// Pure-Swift RFC 3533 / RFC 7845 bounds-checked Ogg Opus container demuxer.
/// Extracts validated `OpusHead` metadata and raw Opus audio packets without external C libraries.
enum OggOpusPacketReader: Sendable {
    static let maxInputBytes = 256 * 1024
    static let maxPacketBytes = 65_536
    static let maxAudioPackets = 1_000
    static let maxPageCount = 512

    private static let oggsMagic: [UInt8] = [0x4F, 0x67, 0x67, 0x53]  // "OggS"
    private static let opusHeadMagic: [UInt8] = [0x4F, 0x70, 0x75, 0x73, 0x48, 0x65, 0x61, 0x64]  // "OpusHead"
    private static let opusTagsMagic: [UInt8] = [0x4F, 0x70, 0x75, 0x73, 0x54, 0x61, 0x67, 0x73]  // "OpusTags"
    private static let oggHeaderBytes = 27
    private static let flagContinuation: UInt8 = 0x01
    private static let flagEndOfStream: UInt8 = 0x04

    static func parse(_ rawData: Data) throws -> OggOpusPacketStream {
        guard !rawData.isEmpty else { throw OggOpusDecoderError.emptyInput }
        guard rawData.count <= maxInputBytes else { throw OggOpusDecoderError.inputTooLarge(rawData.count) }

        let bytes = Array(rawData)
        let count = bytes.count
        var offset = 0
        var pageCount = 0
        var expectedSerial: UInt32?
        var currentPacket = Data()
        var opusHeader: OggOpusHeader?
        var sawOpusTags = false
        var audioPackets: [Data] = []
        var finalGranulePosition: Int64?

        while offset < count {
            pageCount += 1
            guard pageCount <= maxPageCount else { throw OggOpusDecoderError.tooManyPackets(pageCount) }
            guard offset + oggHeaderBytes <= count else { throw OggOpusDecoderError.truncatedPage }
            for i in 0..<4 where bytes[offset + i] != oggsMagic[i] {
                throw OggOpusDecoderError.invalidOggMagic
            }
            let streamVersion = bytes[offset + 4]
            guard streamVersion == 0 else {
                throw OggOpusDecoderError.unsupportedOggVersion(streamVersion)
            }
            let headerType = bytes[offset + 5]
            let isContinuation = (headerType & flagContinuation) != 0
            let isEOS = (headerType & flagEndOfStream) != 0
            let granule = readLeI64(bytes, offset: offset + 6)
            let serial = readLeU32(bytes, offset: offset + 14)
            let segmentCount = Int(bytes[offset + 26])

            if let expectedSerial {
                guard serial == expectedSerial else { throw OggOpusDecoderError.unexpectedSerialNumber }
            } else {
                expectedSerial = serial
            }

            if isContinuation == currentPacket.isEmpty {
                throw OggOpusDecoderError.unexpectedContinuation
            }

            let segmentTableStart = offset + oggHeaderBytes
            let payloadStart = segmentTableStart + segmentCount
            guard payloadStart <= count else { throw OggOpusDecoderError.truncatedPage }

            var payloadBytes = 0
            for s in 0..<segmentCount {
                payloadBytes += Int(bytes[segmentTableStart + s])
            }
            guard payloadStart + payloadBytes <= count else { throw OggOpusDecoderError.truncatedPage }

            var bodyCursor = payloadStart
            var emittedAudioPacketOnPage = false

            for s in 0..<segmentCount {
                let segLen = Int(bytes[segmentTableStart + s])
                if segLen > 0 {
                    guard currentPacket.count + segLen <= maxPacketBytes else {
                        throw OggOpusDecoderError.packetTooLarge(currentPacket.count + segLen)
                    }
                    currentPacket.append(contentsOf: bytes[bodyCursor..<(bodyCursor + segLen)])
                    bodyCursor += segLen
                }

                if segLen < 255 {
                    let completed = currentPacket
                    currentPacket = Data()

                    if opusHeader == nil {
                        opusHeader = try parseOpusHead(completed)
                    } else if !sawOpusTags {
                        try validateOpusTags(completed)
                        sawOpusTags = true
                    } else if !completed.isEmpty {
                        guard audioPackets.count < maxAudioPackets else {
                            throw OggOpusDecoderError.tooManyPackets(audioPackets.count + 1)
                        }
                        audioPackets.append(completed)
                        emittedAudioPacketOnPage = true
                    }
                }
            }

            if emittedAudioPacketOnPage && granule > 0 {
                finalGranulePosition = granule
            }
            offset = payloadStart + payloadBytes
            if isEOS {
                break
            }
        }

        guard let header = opusHeader else { throw OggOpusDecoderError.missingOpusHead }
        guard sawOpusTags else { throw OggOpusDecoderError.missingOpusTags }
        guard !audioPackets.isEmpty else { throw OggOpusDecoderError.noAudioPackets }

        return OggOpusPacketStream(
            header: header,
            packets: audioPackets,
            finalGranulePosition: finalGranulePosition
        )
    }

    /// Computes exact 48 kHz PCM frame count encoded in one raw Opus packet (RFC 6716 §3.1-3.2).
    static func packetSampleCount48k(_ packet: Data) throws -> UInt32 {
        guard let toc = packet.first else { throw OggOpusDecoderError.invalidOpusPacket }
        let config = toc >> 3
        let samplesPerFrame: UInt32
        switch config {
        case 0, 4, 8, 12, 14, 18, 22, 26, 30:
            samplesPerFrame = 480  // 10 ms
        case 1, 5, 9, 13, 15, 19, 23, 27, 31:
            samplesPerFrame = 960  // 20 ms
        case 2, 6, 10:
            samplesPerFrame = 1_920  // 40 ms
        case 3, 7, 11:
            samplesPerFrame = 2_880  // 60 ms
        case 16, 20, 24, 28:
            samplesPerFrame = 120  // 2.5 ms
        case 17, 21, 25, 29:
            samplesPerFrame = 240  // 5 ms
        default:
            throw OggOpusDecoderError.invalidOpusPacket
        }

        let frameCount: UInt32
        switch toc & 0x03 {
        case 0:
            frameCount = 1
        case 1, 2:
            frameCount = 2
        case 3:
            guard packet.count >= 2 else { throw OggOpusDecoderError.invalidOpusPacket }
            let m = UInt32(packet[packet.startIndex + 1] & 0x3F)
            guard m >= 1 && m <= 48 else { throw OggOpusDecoderError.invalidOpusPacket }
            frameCount = m
        default:
            throw OggOpusDecoderError.invalidOpusPacket
        }

        let total = samplesPerFrame * frameCount
        guard total > 0 && total <= 5_760 else {  // RFC 6716 caps one packet at 120 ms (5760 @ 48 kHz)
            throw OggOpusDecoderError.invalidOpusPacket
        }
        return total
    }

    private static func parseOpusHead(_ packet: Data) throws -> OggOpusHeader {
        let bytes = Array(packet)
        guard bytes.count >= 19 else { throw OggOpusDecoderError.invalidOpusHead }
        for i in 0..<8 where bytes[i] != opusHeadMagic[i] {
            throw OggOpusDecoderError.invalidOpusHead
        }
        let version = bytes[8]
        guard version >= 1 && version <= 15 else { throw OggOpusDecoderError.invalidOpusHead }
        let channelCount = Int(bytes[9])
        guard channelCount == 1 || channelCount == 2 else {
            throw OggOpusDecoderError.unsupportedChannelCount(channelCount)
        }
        let preSkip = Int(readLeU16(bytes, offset: 10))
        let inputRate = readLeU32(bytes, offset: 12)
        let outputGain = Int16(bitPattern: readLeU16(bytes, offset: 16))
        let mappingFamily = bytes[18]
        guard mappingFamily == 0 else {
            throw OggOpusDecoderError.unsupportedChannelMapping(mappingFamily)
        }
        return OggOpusHeader(
            version: version,
            channelCount: channelCount,
            preSkip: preSkip,
            inputSampleRate: inputRate,
            outputGainQ8: outputGain,
            channelMappingFamily: mappingFamily
        )
    }

    private static func validateOpusTags(_ packet: Data) throws {
        let bytes = Array(packet)
        guard bytes.count >= 8 else { throw OggOpusDecoderError.invalidOpusTags }
        for i in 0..<8 where bytes[i] != opusTagsMagic[i] {
            throw OggOpusDecoderError.invalidOpusTags
        }
    }

    private static func readLeU16(_ bytes: [UInt8], offset: Int) -> UInt16 {
        UInt16(bytes[offset]) | (UInt16(bytes[offset + 1]) << 8)
    }

    private static func readLeU32(_ bytes: [UInt8], offset: Int) -> UInt32 {
        UInt32(bytes[offset])
            | (UInt32(bytes[offset + 1]) << 8)
            | (UInt32(bytes[offset + 2]) << 16)
            | (UInt32(bytes[offset + 3]) << 24)
    }

    private static func readLeI64(_ bytes: [UInt8], offset: Int) -> Int64 {
        let u =
            UInt64(bytes[offset])
            | (UInt64(bytes[offset + 1]) << 8)
            | (UInt64(bytes[offset + 2]) << 16)
            | (UInt64(bytes[offset + 3]) << 24)
            | (UInt64(bytes[offset + 4]) << 32)
            | (UInt64(bytes[offset + 5]) << 40)
            | (UInt64(bytes[offset + 6]) << 48)
            | (UInt64(bytes[offset + 7]) << 56)
        return Int64(bitPattern: u)
    }
}

/// Zero-dependency Ogg Opus -> 24 kHz mono Float32 PCM decoder powered by Apple's built-in
/// CoreAudio `AVAudioConverter(kAudioFormatOpus)` codec. Enforces strict duration & sample bounds.
enum OggOpusDecoder: Sendable {
    static let outputSampleRate: Double = 24_000
    static let maxDurationSeconds: Double = 8.0
    static let maxOutputSamples: Int = 192_000  // 8s @ 24 kHz
    static let maxDecodeIterations: Int = 4_096
    static let maxDecodeWallSeconds: TimeInterval = 5.0
    private static let opusSampleRate: Double = 48_000

    private final class PacketFeed: @unchecked Sendable {
        private let lock = NSLock()
        private let packets: [Data]
        private let packetFrames: [UInt32]
        private let opusFormat: AVAudioFormat
        private let uniformFramesPerPacket: UInt32
        private var index = 0

        init(
            packets: [Data],
            packetFrames: [UInt32],
            opusFormat: AVAudioFormat,
            uniformFramesPerPacket: UInt32
        ) {
            self.packets = packets
            self.packetFrames = packetFrames
            self.opusFormat = opusFormat
            self.uniformFramesPerPacket = uniformFramesPerPacket
        }

        func nextBuffer(_ outStatus: UnsafeMutablePointer<AVAudioConverterInputStatus>) -> AVAudioBuffer? {
            lock.lock()
            defer { lock.unlock() }
            guard index < packets.count else {
                outStatus.pointee = .endOfStream
                return nil
            }
            let packet = packets[index]
            let frames = packetFrames[index]
            index += 1

            let maxPacketSize = max(1, packet.count)
            let compressed = AVAudioCompressedBuffer(
                format: opusFormat,
                packetCapacity: 1,
                maximumPacketSize: maxPacketSize
            )
            compressed.byteLength = UInt32(packet.count)
            compressed.packetCount = 1
            packet.withUnsafeBytes { raw in
                if let src = raw.baseAddress {
                    memcpy(compressed.data, src, packet.count)
                }
            }
            if let desc = compressed.packetDescriptions {
                desc[0] = AudioStreamPacketDescription(
                    mStartOffset: 0,
                    mVariableFramesInPacket: uniformFramesPerPacket == 0 ? frames : 0,
                    mDataByteSize: UInt32(packet.count)
                )
            }
            outStatus.pointee = .haveData
            return compressed
        }
    }

    static func decode(_ oggOpusData: Data) throws -> DecodedOpusPCM {
        let stream = try OggOpusPacketReader.parse(oggOpusData)
        var packetFrames: [UInt32] = []
        packetFrames.reserveCapacity(stream.packets.count)
        var totalFrames48k: Int64 = 0
        for packet in stream.packets {
            let count = try OggOpusPacketReader.packetSampleCount48k(packet)
            packetFrames.append(count)
            totalFrames48k += Int64(count)
            let estimated24k = Int((totalFrames48k - Int64(stream.header.preSkip)) / 2)
            if estimated24k > maxOutputSamples {
                throw OggOpusDecoderError.durationLimitExceeded(estimated24k)
            }
        }

        let firstFrames = packetFrames[0]
        let isUniform = packetFrames.allSatisfy { $0 == firstFrames }
        let framesPerPacketField: UInt32 = isUniform ? firstFrames : 0

        var opusASBD = AudioStreamBasicDescription(
            mSampleRate: opusSampleRate,
            mFormatID: kAudioFormatOpus,
            mFormatFlags: 0,
            mBytesPerPacket: 0,
            mFramesPerPacket: framesPerPacketField,
            mBytesPerFrame: 0,
            mChannelsPerFrame: UInt32(stream.header.channelCount),
            mBitsPerChannel: 0,
            mReserved: 0
        )
        guard let opusFormat = AVAudioFormat(streamDescription: &opusASBD),
            let outputFormat = AVAudioFormat(
                commonFormat: .pcmFormatFloat32,
                sampleRate: outputSampleRate,
                channels: 1,
                interleaved: false
            ),
            let converter = AVAudioConverter(from: opusFormat, to: outputFormat)
        else {
            throw OggOpusDecoderError.converterUnavailable
        }

        let feed = PacketFeed(
            packets: stream.packets,
            packetFrames: packetFrames,
            opusFormat: opusFormat,
            uniformFramesPerPacket: framesPerPacketField
        )

        let preSkip24k = max(0, stream.header.preSkip / 2)
        let hardDecodedLimit = maxOutputSamples + preSkip24k + 4_096
        let chunkFrames: AVAudioFrameCount = 2_048
        guard let pcmBuffer = AVAudioPCMBuffer(pcmFormat: outputFormat, frameCapacity: chunkFrames) else {
            throw OggOpusDecoderError.converterUnavailable
        }

        let expected24k = max(0, Int(totalFrames48k / 2))
        let rawSamples = try runConversionLoop(
            hardDecodedLimit: hardDecodedLimit,
            initialCapacity: min(expected24k + 512, maxOutputSamples + preSkip24k + 1_024)
        ) { appendFrames in
            pcmBuffer.frameLength = 0
            var convertError: NSError?
            let status = converter.convert(to: pcmBuffer, error: &convertError) { _, outStatus in
                feed.nextBuffer(outStatus)
            }
            if let convertError {
                throw OggOpusDecoderError.decodeFailed(convertError.code)
            }
            let framesWritten = Int(pcmBuffer.frameLength)
            if framesWritten > 0, let channelData = pcmBuffer.floatChannelData?[0] {
                try appendFrames(channelData, framesWritten)
            }
            return (status, framesWritten)
        }

        let startTrim = min(preSkip24k, rawSamples.count)
        var endTrim = rawSamples.count
        if let granule = stream.finalGranulePosition, granule > Int64(stream.header.preSkip) {
            let granule24k = Int(granule / 2)
            if granule24k > startTrim && granule24k < endTrim {
                endTrim = granule24k
            }
        }
        guard endTrim > startTrim else {
            throw OggOpusDecoderError.emptyAudio
        }

        var trimmed = Array(rawSamples[startTrim..<endTrim])
        if trimmed.count > maxOutputSamples {
            throw OggOpusDecoderError.durationLimitExceeded(trimmed.count)
        }

        let gain = stream.header.outputGainLinear
        for idx in trimmed.indices {
            var sample = trimmed[idx]
            if !sample.isFinite {
                sample = 0
            } else if gain != 1.0 {
                sample = max(-1.0, min(1.0, sample * gain))
            }
            trimmed[idx] = sample
        }
        guard !trimmed.isEmpty else {
            throw OggOpusDecoderError.emptyAudio
        }
        return DecodedOpusPCM(sampleRate: outputSampleRate, samples: trimmed)
    }

    static func runConversionLoop(
        hardDecodedLimit: Int,
        initialCapacity: Int = 0,
        maxIterations: Int = maxDecodeIterations,
        maxWallSeconds: TimeInterval = maxDecodeWallSeconds,
        clock: () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        step: (_ appendFrames: (UnsafePointer<Float>, Int) throws -> Void) throws -> (
            status: AVAudioConverterOutputStatus, framesWritten: Int
        )
    ) throws -> [Float] {
        var rawSamples: [Float] = []
        if initialCapacity > 0 {
            rawSamples.reserveCapacity(initialCapacity)
        }
        var iterations = 0
        let started = clock()
        while true {
            iterations += 1
            if iterations > maxIterations || (clock() - started) > maxWallSeconds {
                throw OggOpusDecoderError.decodeBudgetExceeded
            }
            let result = try step { channelData, framesWritten in
                if rawSamples.count + framesWritten > hardDecodedLimit {
                    throw OggOpusDecoderError.durationLimitExceeded(rawSamples.count + framesWritten)
                }
                let startCount = rawSamples.count
                rawSamples.append(contentsOf: repeatElement(Float(0), count: framesWritten))
                rawSamples.withUnsafeMutableBufferPointer { dst in
                    if let base = dst.baseAddress {
                        base.advanced(by: startCount).update(from: channelData, count: framesWritten)
                    }
                }
            }
            if (clock() - started) > maxWallSeconds {
                throw OggOpusDecoderError.decodeBudgetExceeded
            }
            if result.status == .endOfStream {
                break
            }
            if result.status == .error {
                throw OggOpusDecoderError.decodeFailed(-1)
            }
            if result.framesWritten == 0 && result.status == .inputRanDry {
                break
            }
        }
        return rawSamples
    }
}
