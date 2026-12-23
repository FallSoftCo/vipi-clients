import Foundation

/// Pack kind encoded in the `.vpack` v1 header `flags` field.
public enum VpackPackKind: UInt16, Sendable, Equatable, Hashable {
    case core = 1
    case bucket = 2

    public var wireName: String {
        switch self {
        case .core: return "CORE"
        case .bucket: return "BUCKET"
        }
    }
}

/// License allowlist enum for `.vpack` speakers. Human v1 packs strictly permit only `0..6`
/// (`humanCases`); Studio Voice v2 packs additionally permit `.studioVoice` (`7`) only when
/// `allowStudio == true`.
public enum VpackLicense: UInt8, CaseIterable, Sendable, Equatable, Hashable {
    case cc0_1_0 = 0
    case publicDomain = 1
    case ccBy2_0Fr = 2
    case ccBy3_0 = 3
    case ccBy4_0 = 4
    case ccBySa3_0 = 5
    case ccBySa4_0 = 6
    case studioVoice = 7

    public static let maxHumanLicenseId: UInt8 = 6

    /// Commercial-safe open human-recording licenses (`0..6`). Excludes `.studioVoice`.
    public static let humanCases: [VpackLicense] = allCases.filter { $0.rawValue <= maxHumanLicenseId }

    /// Strict human-only decoder (`0..6`). Returns `nil` for `.studioVoice` (`7`).
    public static func fromWire(_ rawValue: UInt8, allowStudio: Bool = false) -> VpackLicense? {
        if rawValue <= maxHumanLicenseId {
            return VpackLicense(rawValue: rawValue)
        }
        if allowStudio && rawValue == Self.studioVoice.rawValue {
            return .studioVoice
        }
        return nil
    }

    public var wireName: String {
        switch self {
        case .cc0_1_0: return "CC0_1_0"
        case .publicDomain: return "PUBLIC_DOMAIN"
        case .ccBy2_0Fr: return "CC_BY_2_0_FR"
        case .ccBy3_0: return "CC_BY_3_0"
        case .ccBy4_0: return "CC_BY_4_0"
        case .ccBySa3_0: return "CC_BY_SA_3_0"
        case .ccBySa4_0: return "CC_BY_SA_4_0"
        case .studioVoice: return "STUDIO_VOICE"
        }
    }

    public var spdxLabel: String {
        switch self {
        case .cc0_1_0: return "CC0-1.0"
        case .publicDomain: return "Public Domain"
        case .ccBy2_0Fr: return "CC-BY-2.0-FR"
        case .ccBy3_0: return "CC-BY-3.0"
        case .ccBy4_0: return "CC-BY-4.0"
        case .ccBySa3_0: return "CC-BY-SA-3.0"
        case .ccBySa4_0: return "CC-BY-SA-4.0"
        case .studioVoice: return "Studio Voice"
        }
    }

    public var displayName: String {
        switch self {
        case .cc0_1_0: return "CC0 1.0 Universal (Public Domain Dedication)"
        case .publicDomain: return "Public Domain"
        case .ccBy2_0Fr: return "Creative Commons Attribution 2.0 France"
        case .ccBy3_0: return "Creative Commons Attribution 3.0 Unported"
        case .ccBy4_0: return "Creative Commons Attribution 4.0 International"
        case .ccBySa3_0: return "Creative Commons Attribution-ShareAlike 3.0 Unported"
        case .ccBySa4_0: return "Creative Commons Attribution-ShareAlike 4.0 International"
        case .studioVoice: return "Studio Voice (Synthesized)"
        }
    }

    public var legalURL: String {
        switch self {
        case .cc0_1_0: return "https://creativecommons.org/publicdomain/zero/1.0/"
        case .publicDomain: return "https://creativecommons.org/publicdomain/mark/1.0/"
        case .ccBy2_0Fr: return "https://creativecommons.org/licenses/by/2.0/fr/"
        case .ccBy3_0: return "https://creativecommons.org/licenses/by/3.0/"
        case .ccBy4_0: return "https://creativecommons.org/licenses/by/4.0/"
        case .ccBySa3_0: return "https://creativecommons.org/licenses/by-sa/3.0/"
        case .ccBySa4_0: return "https://creativecommons.org/licenses/by-sa/4.0/"
        case .studioVoice: return "https://ai.google.dev/gemini-api/docs/speech-generation"
        }
    }
}

/// Structured parse error codes enforced identically across Swift and Kotlin.
public enum VpackError: Error, Sendable, Equatable, Hashable {
    case truncated
    case invalidMagic
    case unsupportedVersion
    case invalidPackKind
    case invalidLanguage
    case sizeMismatch
    case checksumMismatch
    case limitExceeded
    case invalidSectionLayout
    case disallowedLicense
    case invalidSpeakerRecord
    case invalidClipBounds
    case invalidAudioFormat
    case invalidTermRecord
    case unsortedTermIndex
    case invalidStringBounds
    case invalidUTF8

    public var wireCode: String {
        switch self {
        case .truncated: return "truncated"
        case .invalidMagic: return "invalid_magic"
        case .unsupportedVersion: return "unsupported_version"
        case .invalidPackKind: return "invalid_pack_kind"
        case .invalidLanguage: return "invalid_language"
        case .sizeMismatch: return "size_mismatch"
        case .checksumMismatch: return "checksum_mismatch"
        case .limitExceeded: return "limit_exceeded"
        case .invalidSectionLayout: return "invalid_section_layout"
        case .disallowedLicense: return "disallowed_license"
        case .invalidSpeakerRecord: return "invalid_speaker_record"
        case .invalidClipBounds: return "invalid_clip_bounds"
        case .invalidAudioFormat: return "invalid_audio_format"
        case .invalidTermRecord: return "invalid_term_record"
        case .unsortedTermIndex: return "unsorted_term_index"
        case .invalidStringBounds: return "invalid_string_bounds"
        case .invalidUTF8: return "invalid_utf8"
        }
    }
}

public struct VpackHeader: Sendable, Equatable, Hashable {
    public let version: UInt16
    public let packKind: VpackPackKind
    public let language: String
    public let packRevision: UInt32
    public let termCount: Int
    public let clipCount: Int
    public let speakerCount: Int
    public let termOffset: UInt32
    public let clipOffset: UInt32
    public let speakerOffset: UInt32
    public let stringOffset: UInt32
    public let blobOffset: UInt32
    public let totalBytes: UInt32
    public let checksumCrc32c: UInt32
}

public struct VpackSpeaker: Sendable, Equatable, Hashable {
    public let index: Int
    public let name: String
    public let source: String
    public let baseURL: String
    public let f0MedianHz: UInt16
    public let license: VpackLicense
    public let timbreClass: UInt8
}

public struct VpackClip: Sendable, Equatable, Hashable {
    public static let flagAnchor: UInt8 = 0x01
    public static let flagStudio: UInt8 = 0x02
    public static let flagPhrase: UInt8 = 0x04
    public static let flagCvExtracted: UInt8 = 0x08

    public let index: Int
    public let audioAbsoluteOffset: Int
    public let audioRelativeOffset: UInt32
    public let audioLength: Int
    public let speakerIndex: Int
    public let durationMs: UInt16
    public let vadStartMs: UInt16
    public let vadEndMs: UInt16
    public let lufsQ8: Int16
    public let f0MedianHz: UInt16
    public let clipFlags: UInt8
    public let accentCode: String
    public let sourceSlug: String

    public var isAnchor: Bool { (clipFlags & Self.flagAnchor) != 0 }
    public var isStudio: Bool { (clipFlags & Self.flagStudio) != 0 }
    public var isPhrase: Bool { (clipFlags & Self.flagPhrase) != 0 }
    public var isCvExtracted: Bool { (clipFlags & Self.flagCvExtracted) != 0 }
}

public struct VpackTerm: Sendable, Equatable, Hashable {
    public static let flagSurface: UInt16 = 0x0001
    public static let flagPhrase: UInt16 = 0x0002
    public static let flagLemma: UInt16 = 0x0004

    public let canonicalKey: String
    public let keyHash64: UInt64
    public let display: String
    public let ipa: String
    public let lemma: String
    public let termFlags: UInt16
    public let clips: [VpackClip]

    public var isSurface: Bool { (termFlags & Self.flagSurface) != 0 }
    public var isPhrase: Bool { (termFlags & Self.flagPhrase) != 0 }
    public var isLemma: Bool { (termFlags & Self.flagLemma) != 0 }
    public var freqRankBucket: Int { Int((termFlags >> 8) & 0xFF) }
}

/// Zero-copy, bounds-checked `.vpack` v1 binary reader powering BOTH Offline Core Packs (`CORE=1`)
/// and Stage 2 `k ≈ 100` CDN Privacy Buckets (`BUCKET=2`).
///
/// - Use `parse(_:)` once at download/install time (and in security tests) to enforce full-file
///   CRC32C and exhaustive structural validation across every term, clip, speaker, and `OggS` slice.
/// - Use `openVerified(mappedData:)` at runtime over `Data(contentsOf: url, options: .mappedIfSafe)`
///   for already download-verified packs: retains `mappedData` with zero copying, validates only the
///   `64 B` header + section bounds + speaker table (`license_id <= 6`) so untouched VM pages stay
///   un-faulted, binary-searches `32 B` term records directly, and validates/slices only the matched
///   clip records and `OggS` headers on hit.
public final class VpackReader: Sendable {
    public static let headerBytes = 64
    public static let termRecordBytes = 32
    public static let clipRecordBytes = 32
    public static let speakerRecordBytes = 24
    public static let formatVersion: UInt16 = 1
    public static let maxTermCount = 100_000
    public static let maxClipCount = 250_000
    public static let maxSpeakerCount = 65_535
    public static let maxAudioClipBytes = 65_536

    private static let magic: [UInt8] = [0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A]
    private static let oggsMagic: [UInt8] = [0x4F, 0x67, 0x67, 0x53]

    private let bytes: Data
    public let header: VpackHeader
    public let speakers: [VpackSpeaker]

    private init(bytes: Data, header: VpackHeader, speakers: [VpackSpeaker]) {
        self.bytes = bytes
        self.header = header
        self.speakers = speakers
    }

    /// Performs full CRC32C + exhaustive structural validation while retaining `rawBytes` directly
    /// (zero copying — preserves `.mappedIfSafe` virtual memory mappings).
    public static func parse(_ rawBytes: Data) throws -> VpackReader {
        try parseInternal(rawBytes, allowStudio: false)
    }

    /// Parses a disjoint Studio Voice `.vpack` v2 binary (`version == 2`, `license_id == 7`).
    /// Rejects human v1 packs so human and studio containers never cross-load.
    public static func parseStudio(_ rawBytes: Data) throws -> VpackReader {
        try parseInternal(rawBytes, allowStudio: true)
    }

    private static func parseInternal(_ rawBytes: Data, allowStudio: Bool) throws -> VpackReader {
        let header = try parseHeader(rawBytes, verifyChecksum: true, allowStudio: allowStudio)
        let strBase = Int(header.stringOffset)
        let strPoolLen = UInt64(header.blobOffset) - UInt64(header.stringOffset)
        let blobBase = Int(header.blobOffset)
        let blobLen = UInt64(header.totalBytes) - UInt64(header.blobOffset)

        let speakers = try parseSpeakers(
            rawBytes,
            speakerOff: Int(header.speakerOffset),
            speakerCount: header.speakerCount,
            strBase: strBase,
            strPoolLen: strPoolLen,
            allowStudio: allowStudio
        )
        try validateAllClips(
            rawBytes,
            clipOff: Int(header.clipOffset),
            clipCount: header.clipCount,
            speakerCount: speakers.count,
            strBase: strBase,
            strPoolLen: strPoolLen,
            blobBase: blobBase,
            blobLen: blobLen
        )
        try validateTermIndex(
            rawBytes,
            termOff: Int(header.termOffset),
            termCount: header.termCount,
            clipCountU64: UInt64(header.clipCount),
            strBase: strBase,
            strPoolLen: strPoolLen
        )
        return VpackReader(bytes: rawBytes, header: header, speakers: speakers)
    }

    /// Opens an already download-verified `.vpack` `Data` (typically loaded with `.mappedIfSafe`)
    /// with zero copying, validating ONLY the `64 B` header + section bounds + speaker table
    /// (`license_id <= 6`) so untouched VM pages stay un-faulted until a term hit.
    public static func openVerified(mappedData: Data) throws -> VpackReader {
        try openVerifiedInternal(mappedData: mappedData, allowStudio: false)
    }

    /// Zero-copy runtime open for an already download-verified Studio Voice `.vpack` v2 pack.
    public static func openVerifiedStudio(mappedData: Data) throws -> VpackReader {
        try openVerifiedInternal(mappedData: mappedData, allowStudio: true)
    }

    private static func openVerifiedInternal(mappedData: Data, allowStudio: Bool) throws -> VpackReader {
        let header = try parseHeader(mappedData, verifyChecksum: false, allowStudio: allowStudio)
        let strBase = Int(header.stringOffset)
        let strPoolLen = UInt64(header.blobOffset) - UInt64(header.stringOffset)
        let speakers = try parseSpeakers(
            mappedData,
            speakerOff: Int(header.speakerOffset),
            speakerCount: header.speakerCount,
            strBase: strBase,
            strPoolLen: strPoolLen,
            allowStudio: allowStudio
        )
        return VpackReader(bytes: mappedData, header: header, speakers: speakers)
    }

    /// Performs `O(log N)` binary search on unsigned `key_hash64` followed by exact UTF-8 byte
    /// equality verification against the string pool and on-hit clip/OggS validation.
    ///
    /// Fails closed by returning `nil` if the term is absent or if an on-hit slice is corrupted.
    public func lookup(_ canonicalKey: String) -> VpackTerm? {
        try? lookupVerified(canonicalKey)
    }

    /// Strict variant of `lookup(_:)` that throws `VpackError` if a matched term or any of its
    /// clip records/audio slices fail bounds, UTF-8, speaker-index, or `OggS` magic validation.
    public func lookupVerified(_ canonicalKey: String) throws -> VpackTerm? {
        guard !canonicalKey.isEmpty && header.termCount > 0 else { return nil }
        let targetHash = VpackBucketKey.termKeyHash64(language: header.language, canonicalKey: canonicalKey)
        let termBase = Int(header.termOffset)
        let count = header.termCount

        var lo = 0
        var hi = count
        while lo < hi {
            let mid = (lo + hi) >> 1
            let midHash = vpackReadLeU64(bytes, offset: termBase + mid * Self.termRecordBytes)
            if midHash < targetHash { lo = mid + 1 } else { hi = mid }
        }

        let strBase = Int(header.stringOffset)
        let strPoolLen = UInt64(header.blobOffset) - UInt64(header.stringOffset)
        let clipBase = Int(header.clipOffset)
        let clipCountU64 = UInt64(header.clipCount)
        let blobBase = Int(header.blobOffset)
        let blobLen = UInt64(header.totalBytes) - UInt64(header.blobOffset)

        var idx = lo
        while idx < count {
            let recOff = termBase + idx * Self.termRecordBytes
            let recHash = vpackReadLeU64(bytes, offset: recOff)
            if recHash != targetHash { break }

            let keyOff = UInt64(vpackReadLeU32(bytes, offset: recOff + 8))
            let keyLen = Int(vpackReadLeU16(bytes, offset: recOff + 12))
            let clipRunLen = Int(vpackReadLeU16(bytes, offset: recOff + 14))
            let firstClipIdx = UInt64(vpackReadLeU32(bytes, offset: recOff + 16))
            let metaOff = UInt64(vpackReadLeU32(bytes, offset: recOff + 20))
            let metaLen = Int(vpackReadLeU16(bytes, offset: recOff + 24))
            let termFlags = vpackReadLeU16(bytes, offset: recOff + 26)
            let reserved = vpackReadLeU32(bytes, offset: recOff + 28)

            guard
                keyLen > 0,
                clipRunLen > 0,
                firstClipIdx + UInt64(clipRunLen) <= clipCountU64,
                reserved == 0
            else {
                throw VpackError.invalidTermRecord
            }
            try Self.checkStringBounds(offset: keyOff, length: keyLen, poolLen: strPoolLen)
            let decodedKey = try Self.decodeStrictUTF8(bytes, offset: strBase + Int(keyOff), length: keyLen)
            if decodedKey == canonicalKey {
                let meta: String
                if metaLen > 0 {
                    try Self.checkStringBounds(offset: metaOff, length: metaLen, poolLen: strPoolLen)
                    meta = try Self.decodeStrictUTF8(bytes, offset: strBase + Int(metaOff), length: metaLen)
                } else {
                    meta = ""
                }
                let parts = meta.isEmpty ? [] : meta.split(separator: "\u{1F}", omittingEmptySubsequences: false)
                let firstIdxInt = Int(firstClipIdx)
                var matchedClips: [VpackClip] = []
                matchedClips.reserveCapacity(clipRunLen)
                for c in 0..<clipRunLen {
                    matchedClips.append(
                        try Self.parseClipAt(
                            bytes,
                            clipBase: clipBase,
                            clipIndex: firstIdxInt + c,
                            speakerCount: speakers.count,
                            strBase: strBase,
                            strPoolLen: strPoolLen,
                            blobBase: blobBase,
                            blobLen: blobLen
                        )
                    )
                }
                return VpackTerm(
                    canonicalKey: decodedKey,
                    keyHash64: recHash,
                    display: parts.indices.contains(0) ? String(parts[0]) : "",
                    ipa: parts.indices.contains(1) ? String(parts[1]) : "",
                    lemma: parts.indices.contains(2) ? String(parts[2]) : "",
                    termFlags: termFlags,
                    clips: matchedClips
                )
            }
            idx += 1
        }
        return nil
    }

    /// Looks up using `PronunciationTextNormalizer.lookupCandidates` in priority order.
    public func lookupWithFallback(_ rawText: String) -> VpackTerm? {
        for candidate in PronunciationTextNormalizer.lookupCandidates(rawText, language: header.language) {
            if let hit = lookup(candidate) {
                return hit
            }
        }
        return nil
    }

    /// Returns the verified standalone Ogg Opus audio bytes for `clip`, reading only the clip slice.
    public func readClipAudio(for clip: VpackClip) -> Data {
        let start = clip.audioAbsoluteOffset
        let end = start + clip.audioLength
        precondition(
            start >= Int(header.blobOffset) && end <= bytes.count && clip.audioLength >= Self.oggsMagic.count
                && clip.audioLength <= Self.maxAudioClipBytes
        )
        let base = bytes.startIndex
        return Data(bytes[(base + start)..<(base + end)])
    }

    /// Throwing variant of `readClipAudio(for:)` that validates bounds and `OggS` magic on the slice.
    public func readClipAudioVerified(for clip: VpackClip) throws -> Data {
        let start = clip.audioAbsoluteOffset
        let length = clip.audioLength
        guard
            length >= Self.oggsMagic.count,
            length <= Self.maxAudioClipBytes,
            start >= Int(header.blobOffset),
            UInt64(start) + UInt64(length) <= UInt64(bytes.count)
        else {
            throw VpackError.invalidClipBounds
        }
        let base = bytes.startIndex
        for m in 0..<Self.oggsMagic.count where bytes[base + start + m] != Self.oggsMagic[m] {
            throw VpackError.invalidAudioFormat
        }
        return Data(bytes[(base + start)..<(base + start + length)])
    }

    public func speaker(for clip: VpackClip) -> VpackSpeaker {
        speakers[clip.speakerIndex]
    }

    public var isStudioPack: Bool {
        header.version == Self.studioFormatVersion
    }

    public static let studioFormatVersion: UInt16 = 2

    private static func parseHeader(_ data: Data, verifyChecksum: Bool, allowStudio: Bool) throws -> VpackHeader {
        guard data.count >= headerBytes else { throw VpackError.truncated }
        let base = data.startIndex
        for i in 0..<magic.count where data[base + i] != magic[i] {
            throw VpackError.invalidMagic
        }
        let version = vpackReadLeU16(data, offset: 8)
        let expectedVersion = allowStudio ? studioFormatVersion : formatVersion
        guard version == expectedVersion else { throw VpackError.unsupportedVersion }
        let flags = vpackReadLeU16(data, offset: 10)
        guard let packKind = VpackPackKind(rawValue: flags) else { throw VpackError.invalidPackKind }
        let lang = try decodeFixedAscii(data, offset: 12, maxLen: 8)
        guard !lang.isEmpty else { throw VpackError.invalidLanguage }

        let packRev = vpackReadLeU32(data, offset: 20)
        let termCountU64 = UInt64(vpackReadLeU32(data, offset: 24))
        let clipCountU64 = UInt64(vpackReadLeU32(data, offset: 28))
        let speakerCountU64 = UInt64(vpackReadLeU32(data, offset: 32))
        let termOff = vpackReadLeU32(data, offset: 36)
        let clipOff = vpackReadLeU32(data, offset: 40)
        let speakerOff = vpackReadLeU32(data, offset: 44)
        let stringOff = vpackReadLeU32(data, offset: 48)
        let blobOff = vpackReadLeU32(data, offset: 52)
        let totalBytes = vpackReadLeU32(data, offset: 56)
        let expectedCrc = vpackReadLeU32(data, offset: 60)

        guard UInt64(totalBytes) == UInt64(data.count) else { throw VpackError.sizeMismatch }
        if verifyChecksum {
            var crc = VpackCrc32c.update(0xFFFF_FFFF, data: data, offset: 0, length: 60)
            crc = VpackCrc32c.update(crc, data: data, offset: headerBytes, length: data.count - headerBytes)
            guard VpackCrc32c.finalize(crc) == expectedCrc else { throw VpackError.checksumMismatch }
        }
        guard
            termCountU64 <= UInt64(maxTermCount),
            clipCountU64 <= UInt64(maxClipCount),
            speakerCountU64 <= UInt64(maxSpeakerCount)
        else {
            throw VpackError.limitExceeded
        }

        let termOff64 = UInt64(termOff)
        let clipOff64 = UInt64(clipOff)
        let speakerOff64 = UInt64(speakerOff)
        let stringOff64 = UInt64(stringOff)
        let blobOff64 = UInt64(blobOff)
        let totalBytes64 = UInt64(totalBytes)
        let termEnd = termOff64 + termCountU64 * UInt64(termRecordBytes)
        let clipEnd = clipOff64 + clipCountU64 * UInt64(clipRecordBytes)
        let speakerEnd = speakerOff64 + speakerCountU64 * UInt64(speakerRecordBytes)
        guard
            termOff64 >= UInt64(headerBytes),
            termEnd <= clipOff64,
            clipEnd <= speakerOff64,
            speakerEnd <= stringOff64,
            stringOff64 <= blobOff64,
            blobOff64 <= totalBytes64
        else {
            throw VpackError.invalidSectionLayout
        }

        return VpackHeader(
            version: version,
            packKind: packKind,
            language: lang,
            packRevision: packRev,
            termCount: Int(termCountU64),
            clipCount: Int(clipCountU64),
            speakerCount: Int(speakerCountU64),
            termOffset: termOff,
            clipOffset: clipOff,
            speakerOffset: speakerOff,
            stringOffset: stringOff,
            blobOffset: blobOff,
            totalBytes: totalBytes,
            checksumCrc32c: expectedCrc
        )
    }

    private static func parseSpeakers(
        _ data: Data,
        speakerOff: Int,
        speakerCount: Int,
        strBase: Int,
        strPoolLen: UInt64,
        allowStudio: Bool
    ) throws -> [VpackSpeaker] {
        let base = data.startIndex
        var speakers: [VpackSpeaker] = []
        speakers.reserveCapacity(speakerCount)
        for i in 0..<speakerCount {
            let off = speakerOff + i * speakerRecordBytes
            let nameOff = UInt64(vpackReadLeU32(data, offset: off))
            let srcOff = UInt64(vpackReadLeU32(data, offset: off + 4))
            let urlOff = UInt64(vpackReadLeU32(data, offset: off + 8))
            let nameLen = Int(vpackReadLeU16(data, offset: off + 12))
            let srcLen = Int(vpackReadLeU16(data, offset: off + 14))
            let urlLen = Int(vpackReadLeU16(data, offset: off + 16))
            let f0MedianHz = vpackReadLeU16(data, offset: off + 18)
            let licenseId = data[base + off + 20]
            let timbreClass = data[base + off + 21]
            let reserved = vpackReadLeU16(data, offset: off + 22)

            guard let license = VpackLicense.fromWire(licenseId, allowStudio: allowStudio) else {
                throw VpackError.disallowedLicense
            }
            guard reserved == 0 else { throw VpackError.invalidSpeakerRecord }
            try checkStringBounds(offset: nameOff, length: nameLen, poolLen: strPoolLen)
            try checkStringBounds(offset: srcOff, length: srcLen, poolLen: strPoolLen)
            try checkStringBounds(offset: urlOff, length: urlLen, poolLen: strPoolLen)
            speakers.append(
                VpackSpeaker(
                    index: i,
                    name: try decodeStrictUTF8(data, offset: strBase + Int(nameOff), length: nameLen),
                    source: try decodeStrictUTF8(data, offset: strBase + Int(srcOff), length: srcLen),
                    baseURL: try decodeStrictUTF8(data, offset: strBase + Int(urlOff), length: urlLen),
                    f0MedianHz: f0MedianHz,
                    license: license,
                    timbreClass: timbreClass
                )
            )
        }
        return speakers
    }

    private static func validateAllClips(
        _ data: Data,
        clipOff: Int,
        clipCount: Int,
        speakerCount: Int,
        strBase: Int,
        strPoolLen: UInt64,
        blobBase: Int,
        blobLen: UInt64
    ) throws {
        for i in 0..<clipCount {
            _ = try parseClipAt(
                data,
                clipBase: clipOff,
                clipIndex: i,
                speakerCount: speakerCount,
                strBase: strBase,
                strPoolLen: strPoolLen,
                blobBase: blobBase,
                blobLen: blobLen
            )
        }
    }

    private static func parseClipAt(
        _ data: Data,
        clipBase: Int,
        clipIndex: Int,
        speakerCount: Int,
        strBase: Int,
        strPoolLen: UInt64,
        blobBase: Int,
        blobLen: UInt64
    ) throws -> VpackClip {
        let base = data.startIndex
        let off = clipBase + clipIndex * clipRecordBytes
        let audioRelOff = vpackReadLeU32(data, offset: off)
        let audioLenU64 = UInt64(vpackReadLeU32(data, offset: off + 4))
        let slugOff = UInt64(vpackReadLeU32(data, offset: off + 8))
        let speakerIdx = Int(vpackReadLeU16(data, offset: off + 12))
        let durationMs = vpackReadLeU16(data, offset: off + 14)
        let vadStartMs = vpackReadLeU16(data, offset: off + 16)
        let vadEndMs = vpackReadLeU16(data, offset: off + 18)
        let lufsQ8 = Int16(bitPattern: vpackReadLeU16(data, offset: off + 20))
        let f0MedianHz = vpackReadLeU16(data, offset: off + 22)
        let slugLen = Int(data[base + off + 24])
        let clipFlags = data[base + off + 25]
        let accentCode = try decodeFixedAscii(data, offset: off + 26, maxLen: 6)

        guard
            audioLenU64 >= 4,
            audioLenU64 <= UInt64(maxAudioClipBytes),
            UInt64(audioRelOff) + audioLenU64 <= blobLen,
            speakerIdx < speakerCount,
            durationMs > 0,
            vadStartMs <= vadEndMs,
            vadEndMs <= durationMs
        else {
            throw VpackError.invalidClipBounds
        }
        let absAudioOff = blobBase + Int(audioRelOff)
        for m in 0..<oggsMagic.count where data[base + absAudioOff + m] != oggsMagic[m] {
            throw VpackError.invalidAudioFormat
        }
        try checkStringBounds(offset: slugOff, length: slugLen, poolLen: strPoolLen)
        return VpackClip(
            index: clipIndex,
            audioAbsoluteOffset: absAudioOff,
            audioRelativeOffset: audioRelOff,
            audioLength: Int(audioLenU64),
            speakerIndex: speakerIdx,
            durationMs: durationMs,
            vadStartMs: vadStartMs,
            vadEndMs: vadEndMs,
            lufsQ8: lufsQ8,
            f0MedianHz: f0MedianHz,
            clipFlags: clipFlags,
            accentCode: accentCode,
            sourceSlug: try decodeStrictUTF8(data, offset: strBase + Int(slugOff), length: slugLen)
        )
    }

    private static func validateTermIndex(
        _ data: Data,
        termOff: Int,
        termCount: Int,
        clipCountU64: UInt64,
        strBase: Int,
        strPoolLen: UInt64
    ) throws {
        var prevHash: UInt64 = 0
        for i in 0..<termCount {
            let off = termOff + i * termRecordBytes
            let keyHash = vpackReadLeU64(data, offset: off)
            if i > 0 && keyHash < prevHash { throw VpackError.unsortedTermIndex }
            prevHash = keyHash

            let keyOff = UInt64(vpackReadLeU32(data, offset: off + 8))
            let keyLen = Int(vpackReadLeU16(data, offset: off + 12))
            let clipRunLen = UInt64(vpackReadLeU16(data, offset: off + 14))
            let firstClipIdx = UInt64(vpackReadLeU32(data, offset: off + 16))
            let metaOff = UInt64(vpackReadLeU32(data, offset: off + 20))
            let metaLen = Int(vpackReadLeU16(data, offset: off + 24))
            let reserved = vpackReadLeU32(data, offset: off + 28)

            guard keyLen > 0, clipRunLen > 0, firstClipIdx + clipRunLen <= clipCountU64, reserved == 0 else {
                throw VpackError.invalidTermRecord
            }
            try checkStringBounds(offset: keyOff, length: keyLen, poolLen: strPoolLen)
            _ = try decodeStrictUTF8(data, offset: strBase + Int(keyOff), length: keyLen)
            if metaLen > 0 {
                try checkStringBounds(offset: metaOff, length: metaLen, poolLen: strPoolLen)
                _ = try decodeStrictUTF8(data, offset: strBase + Int(metaOff), length: metaLen)
            }
        }
    }

    private static func checkStringBounds(offset: UInt64, length: Int, poolLen: UInt64) throws {
        if offset + UInt64(length) > poolLen { throw VpackError.invalidStringBounds }
    }

    private static func decodeFixedAscii(_ data: Data, offset: Int, maxLen: Int) throws -> String {
        let base = data.startIndex
        var len = 0
        while len < maxLen && data[base + offset + len] != 0 {
            let b = data[base + offset + len]
            if b < 0x20 || b > 0x7E { throw VpackError.invalidUTF8 }
            len += 1
        }
        guard let str = String(bytes: data[(base + offset)..<(base + offset + len)], encoding: .ascii) else {
            throw VpackError.invalidUTF8
        }
        return str
    }

    private static func decodeStrictUTF8(_ data: Data, offset: Int, length: Int) throws -> String {
        if length == 0 { return "" }
        let base = data.startIndex
        guard let str = String(bytes: data[(base + offset)..<(base + offset + length)], encoding: .utf8) else {
            throw VpackError.invalidUTF8
        }
        return str
    }
}
