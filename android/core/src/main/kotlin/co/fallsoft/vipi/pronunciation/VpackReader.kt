package co.fallsoft.vipi.pronunciation

import java.net.URI
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** Pack kind encoded in the `.vpack` v1 header `flags` field. */
enum class VpackPackKind(val wireValue: Int) {
    CORE(1),
    BUCKET(2);

    companion object {
        fun fromWire(value: Int): VpackPackKind? = entries.firstOrNull { it.wireValue == value }
    }
}

/**
 * License allowlist enum for `.vpack` speakers. Human v1 packs strictly permit only `0..6`
 * ([humanLicenses]); Studio Voice v2 packs additionally permit `STUDIO_VOICE` (`7`) only when
 * `allowStudio = true`.
 */
enum class VpackLicense(val id: Int, val spdxLabel: String, val deedUrl: String) {
    CC0_1_0(0, "CC0-1.0", "https://creativecommons.org/publicdomain/zero/1.0/"),
    PUBLIC_DOMAIN(1, "Public Domain", "https://creativecommons.org/publicdomain/mark/1.0/"),
    CC_BY_2_0_FR(2, "CC-BY-2.0-FR", "https://creativecommons.org/licenses/by/2.0/fr/"),
    CC_BY_3_0(3, "CC-BY-3.0", "https://creativecommons.org/licenses/by/3.0/"),
    CC_BY_4_0(4, "CC-BY-4.0", "https://creativecommons.org/licenses/by/4.0/"),
    CC_BY_SA_3_0(5, "CC-BY-SA-3.0", "https://creativecommons.org/licenses/by-sa/3.0/"),
    CC_BY_SA_4_0(6, "CC-BY-SA-4.0", "https://creativecommons.org/licenses/by-sa/4.0/"),
    STUDIO_VOICE(
        7,
        "Studio Voice",
        "https://ai.google.dev/gemini-api/docs/speech-generation",
    );

    companion object {
        const val MAX_HUMAN_LICENSE_ID = 6

        /** Commercial-safe open human-recording licenses (`0..6`). Excludes [STUDIO_VOICE]. */
        val humanLicenses: List<VpackLicense> = entries.filter { it.id <= MAX_HUMAN_LICENSE_ID }

        fun fromId(id: Int): VpackLicense? = fromId(id, allowStudio = false)

        fun fromId(id: Int, allowStudio: Boolean): VpackLicense? =
            when {
                id in 0..MAX_HUMAN_LICENSE_ID -> entries.firstOrNull { it.id == id }
                allowStudio && id == STUDIO_VOICE.id -> STUDIO_VOICE
                else -> null
            }
    }
}

/**
 * Validates and normalizes an open-licensed audio attribution URL so links only open safe
 * `https://` / `http://` destinations and never land on Wikimedia `"Bad title"` empty-file-prefix
 * pages such as `https://commons.wikimedia.org/wiki/File:`.
 */
fun normalizeAttributionBaseUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.any { it <= ' ' || it.code == 0x7F }) return ""
    val uri =
        try {
            URI(trimmed)
        } catch (_: Exception) {
            return ""
        }
    val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return ""
    if (scheme != "https" && scheme != "http") return ""
    if (uri.rawUserInfo != null) return ""
    val host = uri.host?.takeIf { it.isNotBlank() }?.lowercase(Locale.ROOT) ?: return ""
    val authority = if (uri.port > 0) "$host:${uri.port}" else host
    val lowerPath = uri.rawPath.orEmpty().lowercase(Locale.ROOT)
    if (
        lowerPath == "/wiki/file:" ||
            lowerPath == "/wiki/file:/" ||
            lowerPath == "/wiki/special:filepath" ||
            lowerPath == "/wiki/special:filepath/" ||
            lowerPath.endsWith("/wiki/file:") ||
            lowerPath.endsWith("/wiki/file:/")
    ) {
        return "$scheme://$authority/"
    }
    val sepIdx = trimmed.indexOf("://")
    if (sepIdx < 0) return ""
    return "$scheme://${trimmed.substring(sepIdx + 3)}"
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
 *
 * - Use [parse] once at download/install time (and in security tests) to enforce full-file CRC32C
 *   and exhaustive structural validation across every term, clip, speaker, and `OggS` slice.
 * - Use [openVerified] at runtime over an mmap'd [ByteBufferSource] for already download-verified
 *   packs: reads only the `64 B` header + speaker table at open time, binary-searches `O(log N)`
 *   `32 B` term records directly from the source, and reads/verifies only the matched clip slices.
 */
class VpackReader
private constructor(
    private val source: VpackByteSource,
    val header: VpackHeader,
    val speakers: List<VpackSpeaker>,
) {
    /**
     * Performs `O(log N)` binary search on unsigned `key_hash64` followed by exact UTF-8 byte
     * equality verification against the string pool and on-hit clip/OggS validation.
     *
     * Fails closed by returning `null` if the term is absent or if an on-hit slice is corrupted.
     */
    fun lookup(canonicalKey: String): VpackTerm? =
        try {
            lookupVerified(canonicalKey)
        } catch (_: VpackParseException) {
            null
        }

    /**
     * Strict variant of [lookup] that throws [VpackParseException] if a matched term or any of its
     * clip records/audio slices fail bounds, UTF-8, speaker-index, or `OggS` magic validation.
     */
    fun lookupVerified(canonicalKey: String): VpackTerm? {
        if (canonicalKey.isEmpty() || header.termCount == 0) return null
        val targetHash = VpackBucketKey.termKeyHash64(header.language, canonicalKey)
        val termBase = header.termOffset.toInt()
        val count = header.termCount

        var lo = 0
        var hi = count
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            val midHash = source.readLeU64(termBase + mid * TERM_RECORD_BYTES)
            if (midHash < targetHash) lo = mid + 1 else hi = mid
        }

        val strBase = header.stringOffset.toInt()
        val strPoolLen = header.blobOffset - header.stringOffset
        val clipBase = header.clipOffset.toInt()
        val clipCountLong = header.clipCount.toLong()
        val blobBase = header.blobOffset.toInt()
        val blobLen = header.totalBytes - header.blobOffset

        var idx = lo
        while (idx < count) {
            val recOff = termBase + idx * TERM_RECORD_BYTES
            val recHash = source.readLeU64(recOff)
            if (recHash != targetHash) break

            val keyOff = source.readLeU32(recOff + 8)
            val keyLen = source.readLeU16(recOff + 12)
            val clipRunLen = source.readLeU16(recOff + 14)
            val firstClipIdx = source.readLeU32(recOff + 16)
            val metaOff = source.readLeU32(recOff + 20)
            val metaLen = source.readLeU16(recOff + 24)
            val termFlags = source.readLeU16(recOff + 26)
            val reserved = source.readLeU32(recOff + 28)

            if (
                keyLen == 0 ||
                    clipRunLen == 0 ||
                    firstClipIdx + clipRunLen.toLong() > clipCountLong ||
                    reserved != 0L
            ) {
                throw VpackParseException(VpackErrorCode.INVALID_TERM_RECORD, "Invalid term $idx")
            }
            checkStringBounds(keyOff, keyLen, strPoolLen)
            val decodedKey = decodeStrictUtf8(source, strBase + keyOff.toInt(), keyLen)
            if (decodedKey == canonicalKey) {
                val meta =
                    if (metaLen > 0) {
                        checkStringBounds(metaOff, metaLen, strPoolLen)
                        decodeStrictUtf8(source, strBase + metaOff.toInt(), metaLen)
                    } else {
                        ""
                    }
                val parts = if (meta.isEmpty()) emptyList() else meta.split('\u001F')
                val firstIdxInt = firstClipIdx.toInt()
                val matchedClips = ArrayList<VpackClip>(clipRunLen)
                for (c in 0 until clipRunLen) {
                    matchedClips.add(
                        parseClipAt(
                            source = source,
                            clipBase = clipBase,
                            clipIndex = firstIdxInt + c,
                            speakerCount = speakers.size,
                            strBase = strBase,
                            strPoolLen = strPoolLen,
                            blobBase = blobBase,
                            blobLen = blobLen,
                        )
                    )
                }
                return VpackTerm(
                    canonicalKey = decodedKey,
                    keyHash64 = recHash,
                    display = parts.getOrNull(0).orEmpty(),
                    ipa = parts.getOrNull(1).orEmpty(),
                    lemma = parts.getOrNull(2).orEmpty(),
                    termFlags = termFlags,
                    clips = matchedClips,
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
        val length = clip.audioLength
        if (
            length < OGGS_MAGIC.size ||
                length > MAX_AUDIO_CLIP_BYTES ||
                start < header.blobOffset.toInt() ||
                start.toLong() + length.toLong() > source.size.toLong()
        ) {
            throw VpackParseException(
                VpackErrorCode.INVALID_CLIP_BOUNDS,
                "Clip slice out of bounds",
            )
        }
        val slice = source.readBytes(start, length)
        for (m in OGGS_MAGIC.indices) {
            if (slice[m] != OGGS_MAGIC[m]) {
                throw VpackParseException(
                    VpackErrorCode.INVALID_AUDIO_FORMAT,
                    "Missing OggS header",
                )
            }
        }
        return slice
    }

    fun speakerFor(clip: VpackClip): VpackSpeaker = speakers[clip.speakerIndex]

    val isStudioPack: Boolean
        get() = header.version == STUDIO_FORMAT_VERSION

    companion object {
        const val HEADER_BYTES = 64
        const val TERM_RECORD_BYTES = 32
        const val CLIP_RECORD_BYTES = 32
        const val SPEAKER_RECORD_BYTES = 24
        const val FORMAT_VERSION = 1
        const val STUDIO_FORMAT_VERSION = 2
        const val MAX_TERM_COUNT = 100_000
        const val MAX_CLIP_COUNT = 250_000
        const val MAX_SPEAKER_COUNT = 65_535
        const val MAX_AUDIO_CLIP_BYTES = 65_536

        private val MAGIC = byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A)
        private val OGGS_MAGIC = byteArrayOf(0x4F, 0x67, 0x67, 0x53)

        /**
         * Performs full CRC32C + exhaustive structural validation over [rawBytes] with zero heap
         * copying (`ByteArraySource` wraps [rawBytes] directly).
         */
        fun parse(rawBytes: ByteArray): VpackReader = parse(ByteArraySource(rawBytes))

        /** Performs full CRC32C + exhaustive structural validation over any [VpackByteSource]. */
        fun parse(source: VpackByteSource): VpackReader = parseInternal(source, allowStudio = false)

        /**
         * Parses a disjoint Studio Voice `.vpack` v2 binary (`version == 2`, `license_id == 7`).
         * Human `v1` packs are rejected here so human and studio packs never cross-load.
         */
        fun parseStudio(rawBytes: ByteArray): VpackReader = parseStudio(ByteArraySource(rawBytes))

        fun parseStudio(source: VpackByteSource): VpackReader =
            parseInternal(source, allowStudio = true)

        private fun parseInternal(source: VpackByteSource, allowStudio: Boolean): VpackReader {
            val header = parseHeader(source, verifyChecksum = true, allowStudio = allowStudio)
            val strBase = header.stringOffset.toInt()
            val strPoolLen = header.blobOffset - header.stringOffset
            val blobBase = header.blobOffset.toInt()
            val blobLen = header.totalBytes - header.blobOffset

            val speakers =
                parseSpeakers(
                    source,
                    header.speakerOffset.toInt(),
                    header.speakerCount,
                    strBase,
                    strPoolLen,
                    allowStudio = allowStudio,
                )
            validateAllClips(
                source,
                header.clipOffset.toInt(),
                header.clipCount,
                speakers.size,
                strBase,
                strPoolLen,
                blobBase,
                blobLen,
            )
            validateTermIndex(
                source,
                header.termOffset.toInt(),
                header.termCount,
                header.clipCount.toLong(),
                strBase,
                strPoolLen,
            )
            return VpackReader(source, header, speakers)
        }

        /**
         * Opens an already download-verified `.vpack` source for low-latency runtime queries.
         *
         * Reads ONLY the `64 B` header + section bounds + speaker table (`24 B × S`, enforcing the
         * `0..6` commercial-safe license allowlist) without running a full-file CRC32C or eagerly
         * instantiating all clip objects. Matched term/clip slices and their `OggS` headers are
         * strictly bounds- and magic-checked on hit.
         */
        fun openVerified(source: VpackByteSource): VpackReader =
            openVerifiedInternal(source, allowStudio = false)

        fun openVerified(rawBytes: ByteArray): VpackReader = openVerified(ByteArraySource(rawBytes))

        fun openVerified(buffer: ByteBuffer): VpackReader = openVerified(ByteBufferSource(buffer))

        /**
         * Low-latency runtime open for an already download-verified Studio Voice `.vpack` v2 pack.
         */
        fun openVerifiedStudio(source: VpackByteSource): VpackReader =
            openVerifiedInternal(source, allowStudio = true)

        fun openVerifiedStudio(rawBytes: ByteArray): VpackReader =
            openVerifiedStudio(ByteArraySource(rawBytes))

        fun openVerifiedStudio(buffer: ByteBuffer): VpackReader =
            openVerifiedStudio(ByteBufferSource(buffer))

        private fun openVerifiedInternal(
            source: VpackByteSource,
            allowStudio: Boolean,
        ): VpackReader {
            val header = parseHeader(source, verifyChecksum = false, allowStudio = allowStudio)
            val strBase = header.stringOffset.toInt()
            val strPoolLen = header.blobOffset - header.stringOffset
            val speakers =
                parseSpeakers(
                    source,
                    header.speakerOffset.toInt(),
                    header.speakerCount,
                    strBase,
                    strPoolLen,
                    allowStudio = allowStudio,
                )
            return VpackReader(source, header, speakers)
        }

        private fun parseHeader(
            source: VpackByteSource,
            verifyChecksum: Boolean,
            allowStudio: Boolean,
        ): VpackHeader {
            if (source.size < HEADER_BYTES) {
                throw VpackParseException(
                    VpackErrorCode.TRUNCATED,
                    "File shorter than $HEADER_BYTES bytes",
                )
            }
            for (i in MAGIC.indices) {
                if (source.getByte(i) != MAGIC[i]) {
                    throw VpackParseException(VpackErrorCode.INVALID_MAGIC, "Invalid .vpack magic")
                }
            }
            val version = source.readLeU16(8)
            val expectedVersion = if (allowStudio) STUDIO_FORMAT_VERSION else FORMAT_VERSION
            if (version != expectedVersion) {
                throw VpackParseException(
                    VpackErrorCode.UNSUPPORTED_VERSION,
                    "Unsupported version $version",
                )
            }
            val flags = source.readLeU16(10)
            val packKind =
                VpackPackKind.fromWire(flags)
                    ?: throw VpackParseException(
                        VpackErrorCode.INVALID_PACK_KIND,
                        "Unknown kind $flags",
                    )
            val lang = decodeFixedAscii(source, 12, 8)
            if (lang.isEmpty()) {
                throw VpackParseException(VpackErrorCode.INVALID_LANGUAGE, "Empty header language")
            }

            val packRev = source.readLeU32(20)
            val termCountLong = source.readLeU32(24)
            val clipCountLong = source.readLeU32(28)
            val speakerCountLong = source.readLeU32(32)
            val termOff = source.readLeU32(36)
            val clipOff = source.readLeU32(40)
            val speakerOff = source.readLeU32(44)
            val stringOff = source.readLeU32(48)
            val blobOff = source.readLeU32(52)
            val totalBytes = source.readLeU32(56)
            val expectedCrc = source.readLeU32(60)

            if (totalBytes != source.size.toLong()) {
                throw VpackParseException(
                    VpackErrorCode.SIZE_MISMATCH,
                    "Size mismatch $totalBytes != ${source.size}",
                )
            }
            if (verifyChecksum) {
                var crc = source.updateCrc32c(0xFFFFFFFF.toInt(), 0, 60)
                crc = source.updateCrc32c(crc, HEADER_BYTES, source.size - HEADER_BYTES)
                if (VpackCrc32c.finalize(crc) != expectedCrc) {
                    throw VpackParseException(
                        VpackErrorCode.CHECKSUM_MISMATCH,
                        "CRC32C checksum mismatch",
                    )
                }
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

            return VpackHeader(
                version = version,
                packKind = packKind,
                language = lang,
                packRevision = packRev,
                termCount = termCountLong.toInt(),
                clipCount = clipCountLong.toInt(),
                speakerCount = speakerCountLong.toInt(),
                termOffset = termOff,
                clipOffset = clipOff,
                speakerOffset = speakerOff,
                stringOffset = stringOff,
                blobOffset = blobOff,
                totalBytes = totalBytes,
                checksumCrc32c = expectedCrc,
            )
        }

        private fun parseSpeakers(
            source: VpackByteSource,
            speakerOff: Int,
            speakerCount: Int,
            strBase: Int,
            strPoolLen: Long,
            allowStudio: Boolean,
        ): List<VpackSpeaker> {
            val speakers = ArrayList<VpackSpeaker>(speakerCount)
            for (i in 0 until speakerCount) {
                val off = speakerOff + i * SPEAKER_RECORD_BYTES
                val nameOff = source.readLeU32(off)
                val srcOff = source.readLeU32(off + 4)
                val urlOff = source.readLeU32(off + 8)
                val nameLen = source.readLeU16(off + 12)
                val srcLen = source.readLeU16(off + 14)
                val urlLen = source.readLeU16(off + 16)
                val f0MedianHz = source.readLeU16(off + 18)
                val licenseId = source.getByte(off + 20).toInt() and 0xFF
                val timbreClass = source.getByte(off + 21).toInt() and 0xFF
                val reserved = source.readLeU16(off + 22)

                val license =
                    VpackLicense.fromId(licenseId, allowStudio = allowStudio)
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
                        name = decodeStrictUtf8(source, strBase + nameOff.toInt(), nameLen),
                        source = decodeStrictUtf8(source, strBase + srcOff.toInt(), srcLen),
                        baseUrl = decodeStrictUtf8(source, strBase + urlOff.toInt(), urlLen),
                        f0MedianHz = f0MedianHz,
                        license = license,
                        timbreClass = timbreClass,
                    )
                )
            }
            return speakers
        }

        private fun validateAllClips(
            source: VpackByteSource,
            clipOff: Int,
            clipCount: Int,
            speakerCount: Int,
            strBase: Int,
            strPoolLen: Long,
            blobBase: Int,
            blobLen: Long,
        ) {
            for (i in 0 until clipCount) {
                parseClipAt(
                    source = source,
                    clipBase = clipOff,
                    clipIndex = i,
                    speakerCount = speakerCount,
                    strBase = strBase,
                    strPoolLen = strPoolLen,
                    blobBase = blobBase,
                    blobLen = blobLen,
                )
            }
        }

        private fun parseClipAt(
            source: VpackByteSource,
            clipBase: Int,
            clipIndex: Int,
            speakerCount: Int,
            strBase: Int,
            strPoolLen: Long,
            blobBase: Int,
            blobLen: Long,
        ): VpackClip {
            val off = clipBase + clipIndex * CLIP_RECORD_BYTES
            val audioRelOff = source.readLeU32(off)
            val audioLenLong = source.readLeU32(off + 4)
            val slugOff = source.readLeU32(off + 8)
            val speakerIdx = source.readLeU16(off + 12)
            val durationMs = source.readLeU16(off + 14)
            val vadStartMs = source.readLeU16(off + 16)
            val vadEndMs = source.readLeU16(off + 18)
            val lufsQ8 = source.readLeI16(off + 20)
            val f0MedianHz = source.readLeU16(off + 22)
            val slugLen = source.getByte(off + 24).toInt() and 0xFF
            val clipFlags = source.getByte(off + 25).toInt() and 0xFF
            val accentCode = decodeFixedAscii(source, off + 26, 6)

            if (
                audioLenLong < 4L ||
                    audioLenLong > MAX_AUDIO_CLIP_BYTES.toLong() ||
                    audioRelOff + audioLenLong > blobLen ||
                    speakerIdx >= speakerCount ||
                    durationMs == 0 ||
                    vadStartMs > vadEndMs ||
                    vadEndMs > durationMs
            ) {
                throw VpackParseException(
                    VpackErrorCode.INVALID_CLIP_BOUNDS,
                    "Invalid clip $clipIndex",
                )
            }
            val absAudioOff = blobBase + audioRelOff.toInt()
            for (m in OGGS_MAGIC.indices) {
                if (source.getByte(absAudioOff + m) != OGGS_MAGIC[m]) {
                    throw VpackParseException(
                        VpackErrorCode.INVALID_AUDIO_FORMAT,
                        "Missing OggS header",
                    )
                }
            }
            checkStringBounds(slugOff, slugLen, strPoolLen)
            return VpackClip(
                index = clipIndex,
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
                sourceSlug = decodeStrictUtf8(source, strBase + slugOff.toInt(), slugLen),
            )
        }

        private fun validateTermIndex(
            source: VpackByteSource,
            termOff: Int,
            termCount: Int,
            clipCountLong: Long,
            strBase: Int,
            strPoolLen: Long,
        ) {
            var prevHash = 0UL
            for (i in 0 until termCount) {
                val off = termOff + i * TERM_RECORD_BYTES
                val keyHash = source.readLeU64(off)
                if (i > 0 && keyHash < prevHash) {
                    throw VpackParseException(
                        VpackErrorCode.UNSORTED_TERM_INDEX,
                        "Unsorted term $i",
                    )
                }
                prevHash = keyHash

                val keyOff = source.readLeU32(off + 8)
                val keyLen = source.readLeU16(off + 12)
                val clipRunLen = source.readLeU16(off + 14)
                val firstClipIdx = source.readLeU32(off + 16)
                val metaOff = source.readLeU32(off + 20)
                val metaLen = source.readLeU16(off + 24)
                val reserved = source.readLeU32(off + 28)

                if (
                    keyLen == 0 ||
                        clipRunLen == 0 ||
                        firstClipIdx + clipRunLen > clipCountLong ||
                        reserved != 0L
                ) {
                    throw VpackParseException(VpackErrorCode.INVALID_TERM_RECORD, "Invalid term $i")
                }
                checkStringBounds(keyOff, keyLen, strPoolLen)
                decodeStrictUtf8(source, strBase + keyOff.toInt(), keyLen)
                if (metaLen > 0) {
                    checkStringBounds(metaOff, metaLen, strPoolLen)
                    decodeStrictUtf8(source, strBase + metaOff.toInt(), metaLen)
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

        private fun decodeFixedAscii(source: VpackByteSource, offset: Int, maxLen: Int): String {
            val raw = source.readBytes(offset, maxLen)
            var len = 0
            while (len < maxLen && raw[len].toInt() != 0) {
                val b = raw[len].toInt() and 0xFF
                if (b < 0x20 || b > 0x7E) {
                    throw VpackParseException(VpackErrorCode.INVALID_UTF8, "Invalid ASCII byte $b")
                }
                len++
            }
            return String(raw, 0, len, Charsets.US_ASCII)
        }

        private fun decodeStrictUtf8(source: VpackByteSource, offset: Int, length: Int): String {
            if (length == 0) return ""
            val slice = source.readBytes(offset, length)
            return try {
                Charsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(slice))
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
