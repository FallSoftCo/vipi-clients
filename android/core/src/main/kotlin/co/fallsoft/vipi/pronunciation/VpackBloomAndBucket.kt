package co.fallsoft.vipi.pronunciation

import java.security.MessageDigest

/** Castagnoli CRC32C (`0x82F63B78` reflected polynomial). */
object VpackCrc32c {
    private val TABLE: IntArray =
        IntArray(256) { i ->
            var crc = i
            repeat(8) {
                crc = if ((crc and 1) != 0) (crc ushr 1) xor 0x82F63B78.toInt() else crc ushr 1
            }
            crc
        }

    fun compute(data: ByteArray, offset: Int = 0, length: Int = data.size - offset): Long =
        finalize(update(0xFFFFFFFF.toInt(), data, offset, length))

    fun update(crcInit: Int, data: ByteArray, offset: Int, length: Int): Int {
        var crc = crcInit
        val end = offset + length
        var i = offset
        while (i < end) {
            val idx = (crc xor (data[i].toInt() and 0xFF)) and 0xFF
            crc = TABLE[idx] xor (crc ushr 8)
            i++
        }
        return crc
    }

    fun finalize(crc: Int): Long = (crc xor 0xFFFFFFFF.toInt()).toLong() and 0xFFFFFFFFL
}

/** Deterministic `k ≈ 100` CDN privacy bucket routing and SHA-256 `key_hash64` derivation. */
object VpackBucketKey {
    const val MIN_BUCKET_COUNT = 64
    const val MAX_BUCKET_COUNT = 65_536

    /**
     * Big-endian unsigned 64-bit integer from `SHA-256(canonicalLang + ":" + canonicalKey)[0..7]`.
     */
    fun termKeyHash64(language: String, canonicalKey: String): ULong {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        val input = "$baseLang:$canonicalKey".toByteArray(Charsets.UTF_8)
        val digest = MessageDigest.getInstance("SHA-256").digest(input)
        return readBeU64(digest, 0)
    }

    /** Recommends a power-of-2 bucket count in `[64, 65536]` targeting `~targetK` terms/bucket. */
    fun recommendedBucketCount(catalogTermCount: Int, targetK: Int = 100): Int {
        if (targetK <= 0 || catalogTermCount <= 0) return MIN_BUCKET_COUNT
        val target = maxOf(MIN_BUCKET_COUNT, (catalogTermCount + targetK / 2) / targetK)
        if (target >= MAX_BUCKET_COUNT) return MAX_BUCKET_COUNT
        var lo = MIN_BUCKET_COUNT
        while (lo * 2 <= target) {
            lo *= 2
        }
        val hi = lo * 2
        return if (hi <= MAX_BUCKET_COUNT && (hi - target) <= (target - lo)) hi else lo
    }

    /** Returns true iff [bucketCount] is a power of 2 in `1..MAX_BUCKET_COUNT`. */
    fun isValidBucketCount(bucketCount: Int): Boolean =
        bucketCount in 1..MAX_BUCKET_COUNT && (bucketCount and (bucketCount - 1)) == 0

    private fun safeBucketCount(bucketCount: Int): Int =
        if (isValidBucketCount(bucketCount)) bucketCount else MIN_BUCKET_COUNT

    /**
     * Strict throwing bucket index that rejects non-power-of-2 or out-of-range [bucketCount] with
     * [PronunciationCatalogParseException].
     */
    fun validatedBucketIndex(language: String, canonicalKey: String, bucketCount: Int): Int {
        if (!isValidBucketCount(bucketCount)) {
            throw PronunciationCatalogParseException(
                PronunciationCatalogErrorCode.INVALID_BUCKET_COUNT,
                "bucketCount must be a power of 2 in 1..$MAX_BUCKET_COUNT, got $bucketCount",
            )
        }
        return computeBucketIndex(language, canonicalKey, bucketCount)
    }

    /** Strict throwing lowercase zero-padded hex bucket ID. */
    fun validatedBucketHex(language: String, canonicalKey: String, bucketCount: Int): String {
        val idx = validatedBucketIndex(language, canonicalKey, bucketCount)
        return formatBucketHex(idx, bucketCount)
    }

    /** Strict throwing canonical unauthenticated CDN object path for Stage 2 `k ≈ 100` buckets. */
    fun validatedBucketPath(language: String, canonicalKey: String, bucketCount: Int): String {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        val hex = validatedBucketHex(baseLang, canonicalKey, bucketCount)
        return "v1/$baseLang/b/$hex.vpack"
    }

    /**
     * Deterministic bucket index from the top `log2(bucketCount)` bits of [termKeyHash64]. Falls
     * back safely to [MIN_BUCKET_COUNT] if an untrusted caller passes an invalid [bucketCount].
     */
    fun bucketIndex(language: String, canonicalKey: String, bucketCount: Int): Int =
        computeBucketIndex(language, canonicalKey, safeBucketCount(bucketCount))

    /** Lowercase zero-padded hex bucket ID (minimum 2 hex digits; e.g. `512` -> `"000".."1ff"`). */
    fun bucketHex(language: String, canonicalKey: String, bucketCount: Int): String {
        val safeCount = safeBucketCount(bucketCount)
        return formatBucketHex(computeBucketIndex(language, canonicalKey, safeCount), safeCount)
    }

    /** Canonical unauthenticated CDN object path for Stage 2 `k ≈ 100` buckets. */
    fun bucketPath(language: String, canonicalKey: String, bucketCount: Int): String {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        val hex = bucketHex(baseLang, canonicalKey, bucketCount)
        return "v1/$baseLang/b/$hex.vpack"
    }

    private fun computeBucketIndex(language: String, canonicalKey: String, bucketCount: Int): Int {
        if (bucketCount == 1) return 0
        val bits = 31 - Integer.numberOfLeadingZeros(bucketCount)
        val hash = termKeyHash64(language, canonicalKey)
        return (hash shr (64 - bits)).toInt()
    }

    private fun formatBucketHex(index: Int, bucketCount: Int): String {
        val bits = if (bucketCount > 1) 31 - Integer.numberOfLeadingZeros(bucketCount) else 1
        val width = maxOf(2, (bits + 3) / 4)
        return index.toString(16).padStart(width, '0')
    }
}

/**
 * Deterministic SHA-256 double-hashing Bloom filter (`VBF1` binary container).
 *
 * Binary header (`16 B`, little-endian):
 * - `[0..3]` magic `"VBF1"`
 * - `[4]` version (`1`)
 * - `[5]` hashCount (`1..16`)
 * - `[6..7]` reserved (`0`)
 * - `[8..11]` bitCount (`u32`, `64..64_000_000`)
 * - `[12..15]` crc32c (`u32`, over `header[0..<12] + bitArray`)
 * - `[16..]` bitArray (`(bitCount + 7) / 8` bytes, LSB-first within each byte)
 */
class VpackBloomFilter
private constructor(val bitCount: Int, val hashCount: Int, private val bits: ByteArray) {
    fun mightContain(language: String, canonicalKey: String): Boolean {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        val digest =
            MessageDigest.getInstance("SHA-256")
                .digest("$baseLang:$canonicalKey".toByteArray(Charsets.UTF_8))
        val h1 = readBeU64(digest, 0)
        val h2 = readBeU64(digest, 8) or 1UL
        val m = bitCount.toULong()
        for (i in 0 until hashCount) {
            val pos = ((h1 + i.toULong() * h2) % m).toInt()
            if (((bits[pos ushr 3].toInt() ushr (pos and 7)) and 1) == 0) {
                return false
            }
        }
        return true
    }

    fun encode(): ByteArray {
        val out = ByteArray(HEADER_BYTES + bits.size)
        out[0] = 'V'.code.toByte()
        out[1] = 'B'.code.toByte()
        out[2] = 'F'.code.toByte()
        out[3] = '1'.code.toByte()
        out[4] = VERSION.toByte()
        out[5] = hashCount.toByte()
        out[6] = 0
        out[7] = 0
        writeLeU32(out, 8, bitCount.toLong())
        System.arraycopy(bits, 0, out, HEADER_BYTES, bits.size)
        var crc = VpackCrc32c.update(0xFFFFFFFF.toInt(), out, 0, 12)
        crc = VpackCrc32c.update(crc, out, HEADER_BYTES, bits.size)
        writeLeU32(out, 12, VpackCrc32c.finalize(crc))
        return out
    }

    companion object {
        const val HEADER_BYTES = 16
        const val VERSION = 1
        const val MIN_BIT_COUNT = 64
        const val MAX_BIT_COUNT = 64_000_000
        const val MAX_HASH_COUNT = 16

        fun build(
            language: String,
            canonicalKeys: Iterable<String>,
            bitCount: Int,
            hashCount: Int,
        ): VpackBloomFilter {
            require(bitCount in MIN_BIT_COUNT..MAX_BIT_COUNT) { "Invalid bitCount: $bitCount" }
            require(hashCount in 1..MAX_HASH_COUNT) { "Invalid hashCount: $hashCount" }
            val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
            val byteLen = (bitCount + 7) ushr 3
            val bits = ByteArray(byteLen)
            val m = bitCount.toULong()
            val sha = MessageDigest.getInstance("SHA-256")
            for (key in canonicalKeys) {
                sha.reset()
                val digest = sha.digest("$baseLang:$key".toByteArray(Charsets.UTF_8))
                val h1 = readBeU64(digest, 0)
                val h2 = readBeU64(digest, 8) or 1UL
                for (i in 0 until hashCount) {
                    val pos = ((h1 + i.toULong() * h2) % m).toInt()
                    bits[pos ushr 3] = (bits[pos ushr 3].toInt() or (1 shl (pos and 7))).toByte()
                }
            }
            return VpackBloomFilter(bitCount, hashCount, bits)
        }

        fun parse(data: ByteArray): VpackBloomFilter {
            if (data.size < HEADER_BYTES) {
                throw VpackParseException(
                    VpackErrorCode.TRUNCATED,
                    "Bloom filter shorter than $HEADER_BYTES bytes",
                )
            }
            if (
                data[0] != 'V'.code.toByte() ||
                    data[1] != 'B'.code.toByte() ||
                    data[2] != 'F'.code.toByte() ||
                    data[3] != '1'.code.toByte()
            ) {
                throw VpackParseException(VpackErrorCode.INVALID_MAGIC, "Invalid VBF1 magic")
            }
            val version = data[4].toInt() and 0xFF
            if (version != VERSION) {
                throw VpackParseException(
                    VpackErrorCode.UNSUPPORTED_VERSION,
                    "Unsupported Bloom version $version",
                )
            }
            val hashCount = data[5].toInt() and 0xFF
            val reserved = readLeU16(data, 6)
            if (hashCount !in 1..MAX_HASH_COUNT || reserved != 0) {
                throw VpackParseException(
                    VpackErrorCode.INVALID_SECTION_LAYOUT,
                    "Invalid Bloom header parameters",
                )
            }
            val bitCountLong = readLeU32(data, 8)
            if (bitCountLong < MIN_BIT_COUNT || bitCountLong > MAX_BIT_COUNT) {
                throw VpackParseException(
                    VpackErrorCode.LIMIT_EXCEEDED,
                    "Bloom bitCount out of range: $bitCountLong",
                )
            }
            val bitCount = bitCountLong.toInt()
            val expectedBytes = HEADER_BYTES + ((bitCount + 7) ushr 3)
            if (data.size != expectedBytes) {
                throw VpackParseException(
                    VpackErrorCode.SIZE_MISMATCH,
                    "Bloom size mismatch: expected $expectedBytes, got ${data.size}",
                )
            }
            val expectedCrc = readLeU32(data, 12)
            var crc = VpackCrc32c.update(0xFFFFFFFF.toInt(), data, 0, 12)
            crc = VpackCrc32c.update(crc, data, HEADER_BYTES, data.size - HEADER_BYTES)
            val actualCrc = VpackCrc32c.finalize(crc)
            if (actualCrc != expectedCrc) {
                throw VpackParseException(
                    VpackErrorCode.CHECKSUM_MISMATCH,
                    "Bloom CRC32C mismatch",
                )
            }
            return VpackBloomFilter(bitCount, hashCount, data.copyOfRange(HEADER_BYTES, data.size))
        }
    }
}

internal fun readLeU16(bytes: ByteArray, offset: Int): Int =
    (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

internal fun readLeI16(bytes: ByteArray, offset: Int): Int =
    ((bytes[offset].toInt() and 0xFF) or (bytes[offset + 1].toInt() shl 8)).toShort().toInt()

internal fun readLeU32(bytes: ByteArray, offset: Int): Long =
    (bytes[offset].toLong() and 0xFFL) or
        ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
        ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
        ((bytes[offset + 3].toLong() and 0xFFL) shl 24)

internal fun readLeU64(bytes: ByteArray, offset: Int): ULong =
    (bytes[offset].toULong() and 0xFFUL) or
        ((bytes[offset + 1].toULong() and 0xFFUL) shl 8) or
        ((bytes[offset + 2].toULong() and 0xFFUL) shl 16) or
        ((bytes[offset + 3].toULong() and 0xFFUL) shl 24) or
        ((bytes[offset + 4].toULong() and 0xFFUL) shl 32) or
        ((bytes[offset + 5].toULong() and 0xFFUL) shl 40) or
        ((bytes[offset + 6].toULong() and 0xFFUL) shl 48) or
        ((bytes[offset + 7].toULong() and 0xFFUL) shl 56)

internal fun readBeU64(bytes: ByteArray, offset: Int): ULong =
    ((bytes[offset].toULong() and 0xFFUL) shl 56) or
        ((bytes[offset + 1].toULong() and 0xFFUL) shl 48) or
        ((bytes[offset + 2].toULong() and 0xFFUL) shl 40) or
        ((bytes[offset + 3].toULong() and 0xFFUL) shl 32) or
        ((bytes[offset + 4].toULong() and 0xFFUL) shl 24) or
        ((bytes[offset + 5].toULong() and 0xFFUL) shl 16) or
        ((bytes[offset + 6].toULong() and 0xFFUL) shl 8) or
        (bytes[offset + 7].toULong() and 0xFFUL)

internal fun writeLeU32(bytes: ByteArray, offset: Int, value: Long) {
    bytes[offset] = (value and 0xFFL).toByte()
    bytes[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
    bytes[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
    bytes[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
}
