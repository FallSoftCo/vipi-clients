package co.fallsoft.vipi.pronunciation

import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** Pack kind encoded in the `.vpack` v1 header `flags` field. */
enum class VpackPackKind(val wireValue: Int) {
    CORE(1),
    BUCKET(2);

    companion object {
        fun fromWire(value: Int): VpackPackKind? = entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * Commercial-safe license allowlist enum (`0..6`). Any `.vpack` speaker referencing a license ID
 * outside `0..6` is HARD-REJECTED by [VpackReader].
 */
enum class VpackLicense(val id: Int, val spdxLabel: String) {
    CC0_1_0(0, "CC0-1.0"),
    PUBLIC_DOMAIN(1, "Public Domain"),
    CC_BY_2_0_FR(2, "CC-BY-2.0-FR"),
    CC_BY_3_0(3, "CC-BY-3.0"),
    CC_BY_4_0(4, "CC-BY-4.0"),
    CC_BY_SA_3_0(5, "CC-BY-SA-3.0"),
    CC_BY_SA_4_0(6, "CC-BY-SA-4.0");

    companion object {
        fun fromId(id: Int): VpackLicense? = entries.firstOrNull { it.id == id }
    }
}

/** Structured parse error codes enforced identically across Kotlin and Swift. */
enum class VpackErrorCode(val wire: String) {
    TRUNCATED("truncated"),
    INVALID_MAGIC("invalid_magic"),
    UNSUPPORTED_VERSION("unsupported_version"),
    INVALID_PACK_KIND("invalid_pack_kind"),
    INVALID_LANGUAGE("invalid_language"),
    SIZE_MISMATCH("size_mismatch"),
    CHECKSUM_MISMATCH("checksum_mismatch"),
    LIMIT_EXCEEDED("limit_exceeded"),
    INVALID_SECTION_LAYOUT("invalid_section_layout"),
    DISALLOWED_LICENSE("disallowed_license"),
    INVALID_SPEAKER_RECORD("invalid_speaker_record"),
    INVALID_CLIP_BOUNDS("invalid_clip_bounds"),
    INVALID_AUDIO_FORMAT("invalid_audio_format"),
    INVALID_TERM_RECORD("invalid_term_record"),
    UNSORTED_TERM_INDEX("unsorted_term_index"),
    INVALID_STRING_BOUNDS("invalid_string_bounds"),
    INVALID_UTF8("invalid_utf8"),
}

class VpackParseException(val code: VpackErrorCode, message: String) :
    IllegalArgumentException(message)

data class VpackHeader(
    val version: Int,
    val packKind: VpackPackKind,
    val language: String,
    val packRevision: Long,
    val termCount: Int,
    val clipCount: Int,
    val speakerCount: Int,
    val termOffset: Long,
    val clipOffset: Long,
    val speakerOffset: Long,
    val stringOffset: Long,
    val blobOffset: Long,
    val totalBytes: Long,
    val checksumCrc32c: Long,
)

data class VpackSpeaker(
    val index: Int,
    val name: String,
    val source: String,
    val baseUrl: String,
    val f0MedianHz: Int,
    val license: VpackLicense,
    val timbreClass: Int,
)

data class VpackClip(
    val index: Int,
    val audioAbsoluteOffset: Int,
    val audioRelativeOffset: Long,
    val audioLength: Int,
    val speakerIndex: Int,
    val durationMs: Int,
    val vadStartMs: Int,
    val vadEndMs: Int,
    val lufsQ8: Int,
    val f0MedianHz: Int,
    val clipFlags: Int,
    val accentCode: String,
    val sourceSlug: String,
) {
    val isAnchor: Boolean
        get() = (clipFlags and CLIP_FLAG_ANCHOR) != 0

    val isStudio: Boolean
        get() = (clipFlags and CLIP_FLAG_STUDIO) != 0

    val isPhrase: Boolean
        get() = (clipFlags and CLIP_FLAG_PHRASE) != 0

    val isCvExtracted: Boolean
        get() = (clipFlags and CLIP_FLAG_CV_EXTRACTED) != 0

    companion object {
        const val CLIP_FLAG_ANCHOR = 0x01
        const val CLIP_FLAG_STUDIO = 0x02
        const val CLIP_FLAG_PHRASE = 0x04
        const val CLIP_FLAG_CV_EXTRACTED = 0x08
    }
}

data class VpackTerm(
    val canonicalKey: String,
    val keyHash64: ULong,
    val display: String,
    val ipa: String,
    val lemma: String,
    val termFlags: Int,
    val clips: List<VpackClip>,
) {
    val isSurface: Boolean
        get() = (termFlags and TERM_FLAG_SURFACE) != 0

    val isPhrase: Boolean
        get() = (termFlags and TERM_FLAG_PHRASE) != 0

    val isLemma: Boolean
        get() = (termFlags and TERM_FLAG_LEMMA) != 0

    val freqRankBucket: Int
        get() = (termFlags ushr 8) and 0xFF

    companion object {
        const val TERM_FLAG_SURFACE = 0x0001
        const val TERM_FLAG_PHRASE = 0x0002
        const val TERM_FLAG_LEMMA = 0x0004
    }
}

/**
 * Zero-copy, bounds-checked `.vpack` v1 binary reader powering BOTH Offline Core Packs (`CORE=1`)
 * and Stage 2 `k ≈ 100` CDN Privacy Buckets (`BUCKET=2`).
 */
class VpackReader
private constructor(
    private val bytes: ByteArray,
    val header: VpackHeader,
    val speakers: List<VpackSpeaker>,
    private val clips: List<VpackClip>,
) {
    /**
     * Performs `O(log N)` binary search on unsigned `key_hash64` followed by exact UTF-8 byte
     * equality verification against the string pool.
     */
    fun lookup(canonicalKey: String): VpackTerm? {
        if (canonicalKey.isEmpty() || header.termCount == 0) return null
        val targetHash = VpackBucketKey.termKeyHash64(header.language, canonicalKey)
        val termBase = header.termOffset.toInt()
        val count = header.termCount

        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val midHash = readLeU64(bytes, termBase + mid * TERM_RECORD_BYTES)
            if (midHash < targetHash) lo = mid + 1 else hi = mid
        }

        val strBase = header.stringOffset.toInt()
        var idx = lo
        while (idx < count) {
            val recOff = termBase + idx * TERM_RECORD_BYTES
            val recHash = readLeU64(bytes, recOff)
            if (recHash != targetHash) break

            val keyOff = readLeU32(bytes, recOff + 8).toInt()
            val keyLen = readLeU16(bytes, recOff + 12)
            val decodedKey = decodeStrictUtf8(bytes, strBase + keyOff, keyLen)
            if (decodedKey == canonicalKey) {
                val clipRunLen = readLeU16(bytes, recOff + 14)
                val firstClipIdx = readLeU32(bytes, recOff + 16).toInt()
                val metaOff = readLeU32(bytes, recOff + 20).toInt()
                val metaLen = readLeU16(bytes, recOff + 24)
                val termFlags = readLeU16(bytes, recOff + 26)
                val meta =
                    if (metaLen > 0) decodeStrictUtf8(bytes, strBase + metaOff, metaLen) else ""
                val parts = if (meta.isEmpty()) emptyList() else meta.split('\u001F')
                return VpackTerm(
                    canonicalKey = decodedKey,
                    keyHash64 = recHash,
                    display = parts.getOrNull(0).orEmpty(),
                    ipa = parts.getOrNull(1).orEmpty(),
                    lemma = parts.getOrNull(2).orEmpty(),
                    termFlags = termFlags,
                    clips = clips.subList(firstClipIdx, firstClipIdx + clipRunLen).toList(),
                )
            }
            idx++
        }
        return null
    }

    /** Looks up using [PronunciationTextNormalizer.lookupCandidates] in priority order. */
    fun lookupWithFallback(rawText: String): VpackTerm? {
        for (candidate in PronunciationTextNormalizer.lookupCandidates(rawText, header.language)) {
            lookup(candidate)?.let {
                return it
            }
        }
        return null
    }

    /** Returns the verified standalone Ogg Opus audio bytes for [clip]. */
    fun readClipAudio(clip: VpackClip): ByteArray {
        val start = clip.audioAbsoluteOffset
        val end = start + clip.audioLength
        require(start >= header.blobOffset.toInt() && end <= bytes.size && clip.audioLength > 0) {
            "Clip slice out of bounds"
        }
        return bytes.copyOfRange(start, end)
    }

    fun speakerFor(clip: VpackClip): VpackSpeaker = speakers[clip.speakerIndex]

    companion object {
        const val HEADER_BYTES = 64
        const val TERM_RECORD_BYTES = 32
        const val CLIP_RECORD_BYTES = 32
        const val SPEAKER_RECORD_BYTES = 24
        const val FORMAT_VERSION = 1
        const val MAX_TERM_COUNT = 100_000
        const val MAX_CLIP_COUNT = 250_000
        const val MAX_SPEAKER_COUNT = 65_535
        const val MAX_AUDIO_CLIP_BYTES = 65_536

        private val MAGIC = byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A)
        private val OGGS_MAGIC = byteArrayOf(0x4F, 0x67, 0x67, 0x53)

        fun parse(rawBytes: ByteArray): VpackReader {
            val bytes = rawBytes.copyOf()
            if (bytes.size < HEADER_BYTES) {
                throw VpackParseException(
                    VpackErrorCode.TRUNCATED,
                    "File shorter than $HEADER_BYTES bytes",
                )
            }
            for (i in MAGIC.indices) {
                if (bytes[i] != MAGIC[i]) {
                    throw VpackParseException(VpackErrorCode.INVALID_MAGIC, "Invalid .vpack magic")
                }
            }
            val version = readLeU16(bytes, 8)
            if (version != FORMAT_VERSION) {
                throw VpackParseException(
                    VpackErrorCode.UNSUPPORTED_VERSION,
                    "Unsupported version $version",
                )
            }
            val flags = readLeU16(bytes, 10)
            val packKind =
                VpackPackKind.fromWire(flags)
                    ?: throw VpackParseException(
                        VpackErrorCode.INVALID_PACK_KIND,
                        "Unknown kind $flags",
                    )
            val lang = decodeFixedAscii(bytes, 12, 8)
            if (lang.isEmpty()) {
                throw VpackParseException(VpackErrorCode.INVALID_LANGUAGE, "Empty header language")
            }

            val packRev = readLeU32(bytes, 20)
            val termCountLong = readLeU32(bytes, 24)
            val clipCountLong = readLeU32(bytes, 28)
            val speakerCountLong = readLeU32(bytes, 32)
            val termOff = readLeU32(bytes, 36)
            val clipOff = readLeU32(bytes, 40)
            val speakerOff = readLeU32(bytes, 44)
            val stringOff = readLeU32(bytes, 48)
            val blobOff = readLeU32(bytes, 52)
            val totalBytes = readLeU32(bytes, 56)
            val expectedCrc = readLeU32(bytes, 60)

            if (totalBytes != bytes.size.toLong()) {
                throw VpackParseException(
                    VpackErrorCode.SIZE_MISMATCH,
                    "Size mismatch $totalBytes != ${bytes.size}",
                )
            }
            var crc = VpackCrc32c.update(0xFFFFFFFF.toInt(), bytes, 0, 60)
            crc = VpackCrc32c.update(crc, bytes, HEADER_BYTES, bytes.size - HEADER_BYTES)
            if (VpackCrc32c.finalize(crc) != expectedCrc) {
                throw VpackParseException(
                    VpackErrorCode.CHECKSUM_MISMATCH,
                    "CRC32C checksum mismatch",
                )
            }
            if (
                termCountLong > MAX_TERM_COUNT ||
                    clipCountLong > MAX_CLIP_COUNT ||
                    speakerCountLong > MAX_SPEAKER_COUNT
            ) {
                throw VpackParseException(
                    VpackErrorCode.LIMIT_EXCEEDED,
                    "Record count exceeds safety cap",
                )
            }

            val termEnd = termOff + termCountLong * TERM_RECORD_BYTES
            val clipEnd = clipOff + clipCountLong * CLIP_RECORD_BYTES
            val speakerEnd = speakerOff + speakerCountLong * SPEAKER_RECORD_BYTES
            if (
                termOff < HEADER_BYTES ||
                    termEnd > clipOff ||
                    clipEnd > speakerOff ||
                    speakerEnd > stringOff ||
                    stringOff > blobOff ||
                    blobOff > totalBytes
            ) {
                throw VpackParseException(
                    VpackErrorCode.INVALID_SECTION_LAYOUT,
                    "Invalid section layout",
                )
            }

            val strBase = stringOff.toInt()
            val strPoolLen = blobOff - stringOff
            val blobBase = blobOff.toInt()
            val blobLen = totalBytes - blobOff
            val speakers =
                parseSpeakers(
                    bytes,
                    speakerOff.toInt(),
                    speakerCountLong.toInt(),
                    strBase,
                    strPoolLen,
                )
            val clips =
                parseClips(
                    bytes,
                    clipOff.toInt(),
                    clipCountLong.toInt(),
                    speakers.size,
                    strBase,
                    strPoolLen,
                    blobBase,
                    blobLen,
                )
            validateTermIndex(
                bytes,
                termOff.toInt(),
                termCountLong.toInt(),
                clipCountLong,
                strBase,
                strPoolLen,
            )

            val header =
                VpackHeader(
                    version = version,
                    packKind = packKind,
                    language = lang,
                    packRevision = packRev,
                    termCount = termCountLong.toInt(),
                    clipCount = clipCountLong.toInt(),
                    speakerCount = speakers.size,
                    termOffset = termOff,
                    clipOffset = clipOff,
                    speakerOffset = speakerOff,
                    stringOffset = stringOff,
                    blobOffset = blobOff,
                    totalBytes = totalBytes,
                    checksumCrc32c = expectedCrc,
                )
            return VpackReader(bytes, header, speakers, clips)
        }

        private fun parseSpeakers(
            bytes: ByteArray,
            speakerOff: Int,
            speakerCount: Int,
            strBase: Int,
            strPoolLen: Long,
        ): List<VpackSpeaker> {
            val speakers = ArrayList<VpackSpeaker>(speakerCount)
            for (i in 0 until speakerCount) {
                val off = speakerOff + i * SPEAKER_RECORD_BYTES
                val nameOff = readLeU32(bytes, off)
                val srcOff = readLeU32(bytes, off + 4)
                val urlOff = readLeU32(bytes, off + 8)
                val nameLen = readLeU16(bytes, off + 12)
                val srcLen = readLeU16(bytes, off + 14)
                val urlLen = readLeU16(bytes, off + 16)
                val f0MedianHz = readLeU16(bytes, off + 18)
                val licenseId = bytes[off + 20].toInt() and 0xFF
                val timbreClass = bytes[off + 21].toInt() and 0xFF
                val reserved = readLeU16(bytes, off + 22)

                val license =
                    VpackLicense.fromId(licenseId)
                        ?: throw VpackParseException(
                            VpackErrorCode.DISALLOWED_LICENSE,
                            "Disallowed license_id=$licenseId",
                        )
                if (reserved != 0) {
                    throw VpackParseException(
                        VpackErrorCode.INVALID_SPEAKER_RECORD,
                        "Non-zero reserved",
                    )
                }
                checkStringBounds(nameOff, nameLen, strPoolLen)
                checkStringBounds(srcOff, srcLen, strPoolLen)
                checkStringBounds(urlOff, urlLen, strPoolLen)
                speakers.add(
                    VpackSpeaker(
                        index = i,
                        name = decodeStrictUtf8(bytes, strBase + nameOff.toInt(), nameLen),
                        source = decodeStrictUtf8(bytes, strBase + srcOff.toInt(), srcLen),
                        baseUrl = decodeStrictUtf8(bytes, strBase + urlOff.toInt(), urlLen),
                        f0MedianHz = f0MedianHz,
                        license = license,
                        timbreClass = timbreClass,
                    )
                )
            }
            return speakers
        }

        private fun parseClips(
            bytes: ByteArray,
            clipOff: Int,
            clipCount: Int,
            speakerCount: Int,
            strBase: Int,
            strPoolLen: Long,
            blobBase: Int,
            blobLen: Long,
        ): List<VpackClip> {
            val clips = ArrayList<VpackClip>(clipCount)
            for (i in 0 until clipCount) {
                val off = clipOff + i * CLIP_RECORD_BYTES
                val audioRelOff = readLeU32(bytes, off)
                val audioLenLong = readLeU32(bytes, off + 4)
                val slugOff = readLeU32(bytes, off + 8)
                val speakerIdx = readLeU16(bytes, off + 12)
                val durationMs = readLeU16(bytes, off + 14)
                val vadStartMs = readLeU16(bytes, off + 16)
                val vadEndMs = readLeU16(bytes, off + 18)
                val lufsQ8 = readLeI16(bytes, off + 20)
                val f0MedianHz = readLeU16(bytes, off + 22)
                val slugLen = bytes[off + 24].toInt() and 0xFF
                val clipFlags = bytes[off + 25].toInt() and 0xFF
                val accentCode = decodeFixedAscii(bytes, off + 26, 6)

                if (
                    audioLenLong < 4L ||
                        audioLenLong > MAX_AUDIO_CLIP_BYTES.toLong() ||
                        audioRelOff + audioLenLong > blobLen ||
                        speakerIdx >= speakerCount ||
                        durationMs == 0 ||
                        vadStartMs > vadEndMs ||
                        vadEndMs > durationMs
                ) {
                    throw VpackParseException(VpackErrorCode.INVALID_CLIP_BOUNDS, "Invalid clip $i")
                }
                val absAudioOff = blobBase + audioRelOff.toInt()
                for (m in OGGS_MAGIC.indices) {
                    if (bytes[absAudioOff + m] != OGGS_MAGIC[m]) {
                        throw VpackParseException(
                            VpackErrorCode.INVALID_AUDIO_FORMAT,
                            "Missing OggS header",
                        )
                    }
                }
                checkStringBounds(slugOff, slugLen, strPoolLen)
                clips.add(
                    VpackClip(
                        index = i,
                        audioAbsoluteOffset = absAudioOff,
                        audioRelativeOffset = audioRelOff,
                        audioLength = audioLenLong.toInt(),
                        speakerIndex = speakerIdx,
                        durationMs = durationMs,
                        vadStartMs = vadStartMs,
                        vadEndMs = vadEndMs,
                        lufsQ8 = lufsQ8,
                        f0MedianHz = f0MedianHz,
                        clipFlags = clipFlags,
                        accentCode = accentCode,
                        sourceSlug = decodeStrictUtf8(bytes, strBase + slugOff.toInt(), slugLen),
                    )
                )
            }
            return clips
        }

        private fun validateTermIndex(
            bytes: ByteArray,
            termOff: Int,
            termCount: Int,
            clipCountLong: Long,
            strBase: Int,
            strPoolLen: Long,
        ) {
            var prevHash = 0UL
            for (i in 0 until termCount) {
                val off = termOff + i * TERM_RECORD_BYTES
                val keyHash = readLeU64(bytes, off)
                if (i > 0 && keyHash < prevHash) {
                    throw VpackParseException(
                        VpackErrorCode.UNSORTED_TERM_INDEX,
                        "Unsorted term $i",
                    )
                }
                prevHash = keyHash

                val keyOff = readLeU32(bytes, off + 8)
                val keyLen = readLeU16(bytes, off + 12)
                val clipRunLen = readLeU16(bytes, off + 14)
                val firstClipIdx = readLeU32(bytes, off + 16)
                val metaOff = readLeU32(bytes, off + 20)
                val metaLen = readLeU16(bytes, off + 24)
                val reserved = readLeU32(bytes, off + 28)

                if (
                    keyLen == 0 ||
                        clipRunLen == 0 ||
                        firstClipIdx + clipRunLen > clipCountLong ||
                        reserved != 0L
                ) {
                    throw VpackParseException(VpackErrorCode.INVALID_TERM_RECORD, "Invalid term $i")
                }
                checkStringBounds(keyOff, keyLen, strPoolLen)
                decodeStrictUtf8(bytes, strBase + keyOff.toInt(), keyLen)
                if (metaLen > 0) {
                    checkStringBounds(metaOff, metaLen, strPoolLen)
                    decodeStrictUtf8(bytes, strBase + metaOff.toInt(), metaLen)
                }
            }
        }

        private fun checkStringBounds(offset: Long, length: Int, poolLen: Long) {
            if (offset + length.toLong() > poolLen) {
                throw VpackParseException(
                    VpackErrorCode.INVALID_STRING_BOUNDS,
                    "String slice out of bounds",
                )
            }
        }

        private fun decodeFixedAscii(bytes: ByteArray, offset: Int, maxLen: Int): String {
            var len = 0
            while (len < maxLen && bytes[offset + len].toInt() != 0) {
                val b = bytes[offset + len].toInt() and 0xFF
                if (b < 0x20 || b > 0x7E) {
                    throw VpackParseException(VpackErrorCode.INVALID_UTF8, "Invalid ASCII byte $b")
                }
                len++
            }
            return String(bytes, offset, len, Charsets.US_ASCII)
        }

        private fun decodeStrictUtf8(bytes: ByteArray, offset: Int, length: Int): String {
            if (length == 0) return ""
            return try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, length))
                    .toString()
            } catch (ex: CharacterCodingException) {
                throw VpackParseException(
                    VpackErrorCode.INVALID_UTF8,
                    "Malformed UTF-8: ${ex.message}",
                )
            }
        }
    }
}
