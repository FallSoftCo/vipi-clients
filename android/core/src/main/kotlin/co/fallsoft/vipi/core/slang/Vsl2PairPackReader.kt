package co.fallsoft.vipi.core.slang

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.Locale
import java.util.zip.CRC32

/** Decoded 32-byte entry from a bidirectional `VSL2` direct-pair binary pack. */
data class Vsl2Record(
    val keyHash: ULong,
    val key: String,
    val entryFlags: Int,
    val target: String,
    val gloss: String,
    val conceptId: Int,
) {
    val isAccentFoldSafe: Boolean
        get() = (entryFlags and SlangNormalizer.FLAG_ACCENT_FOLD_SAFE) != 0

    val isFoldedAlias: Boolean
        get() = (entryFlags and SlangNormalizer.FLAG_IS_FOLDED_ALIAS) != 0

    val isCulturalIdiom: Boolean
        get() = (entryFlags and Vsl2PairPackReader.FLAG_IS_CULTURAL_IDIOM) != 0

    val isDirectRefined: Boolean
        get() = (entryFlags and Vsl2PairPackReader.FLAG_DIRECT_REFINED) != 0

    val register: String
        get() {
            val code =
                (entryFlags and SlangNormalizer.REGISTER_MASK) ushr SlangNormalizer.REGISTER_SHIFT
            return Vsl2PairPackReader.REGISTER_CODE_TO_NAME[code] ?: "casual"
        }
}

/**
 * Zero-parse thread-safe `mmap`-backed reader for Vipi's canonical little-endian `VSL2`
 * bidirectional direct-pair casual language packs (`A -> B` and `B -> A` over one shared
 * deduplicated UTF-8 string pool).
 *
 * Binary layout:
 * - Header: 64 bytes (`<4sHH8s8sIIIIIII12s`), with canonical `lang_a < lang_b`
 * - Section AB (`lang_a -> lang_b`) & Section BA (`lang_b -> lang_a`): sorted 32-byte records
 *   (`<QIHHIHHIHH`)
 * - String pool: shared UTF-8 bytes at `data[poolOff ..< poolOff + poolBytes]`
 * - Payload CRC32: IEEE CRC32 over `data[64 ..< EOF]`
 */
class Vsl2PairPackReader
private constructor(
    private val buffer: ByteBuffer,
    val flags: Int,
    val langA: String,
    val langB: String,
    private val abOffset: Int,
    val abCount: Int,
    private val baOffset: Int,
    val baCount: Int,
    private val poolOff: Int,
    private val poolBytes: Int,
    val payloadCrc32: UInt,
) {
    val pairId: String
        get() = "$langA-$langB"

    /** Returns `0` for `langA -> langB`, `1` for `langB -> langA`, or `null` if unmatched. */
    fun directionFor(sourceLang: String, targetLang: String): Int? {
        val src = SlangTranslationAugmenter.canonicalSlangLanguage(sourceLang)
        val dst = SlangTranslationAugmenter.canonicalSlangLanguage(targetLang)
        return when {
            src == langA && dst == langB -> DIRECTION_AB
            src == langB && dst == langA -> DIRECTION_BA
            else -> null
        }
    }

    fun iterDirection(direction: Int): List<Vsl2Record> {
        val (_, count) = directionBounds(direction)
        return List(count) { idx -> decodeRecordAt(direction, idx) }
    }

    fun lookupExact(direction: Int, key: String): Vsl2Record? {
        val (secOff, count) = directionBounds(direction)
        if (count == 0) return null
        val targetRaw = key.toByteArray(Charsets.UTF_8)
        val targetHash = SlangNormalizer.fnv1a64(targetRaw)

        var lo = 0
        var hi = count - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val recOff = secOff + mid * VSL2_RECORD_SIZE
            val recHash = buffer.getLong(recOff).toULong()
            val hashCmp = recHash.compareTo(targetHash)
            when {
                hashCmp < 0 -> lo = mid + 1
                hashCmp > 0 -> hi = mid - 1
                else -> {
                    val kOff = buffer.getInt(recOff + 8)
                    val kLen = buffer.getShort(recOff + 12).toInt() and 0xFFFF
                    val byteCmp = comparePoolBytes(kOff, kLen, targetRaw)
                    when {
                        byteCmp < 0 -> lo = mid + 1
                        byteCmp > 0 -> hi = mid - 1
                        else -> return decodeRecordAt(direction, mid)
                    }
                }
            }
        }
        return null
    }

    fun lookupWithStages(direction: Int, env: NormalizedEnvelope): Vsl2Record? {
        if (env.coreNorm.isEmpty()) return null
        for (cand in SlangNormalizer.elongationCandidates(env.coreNorm)) {
            if (env.polarity == "question") {
                lookupExact(direction, "$cand?")?.let {
                    return it
                }
            } else if (env.polarity == "exclamation") {
                lookupExact(direction, "$cand!")?.let {
                    return it
                }
            }
            lookupExact(direction, cand)?.let {
                return it
            }
        }
        return null
    }

    fun lookupDirect(
        text: String,
        sourceLang: String,
        targetLang: String,
    ): Pair<Vsl2Record, NormalizedEnvelope>? {
        val direction = directionFor(sourceLang, targetLang) ?: return null
        val srcCanonical = SlangTranslationAugmenter.canonicalSlangLanguage(sourceLang)
        val env = SlangNormalizer.normalizeForLookup(text, srcCanonical)
        val rec = lookupWithStages(direction, env) ?: return null
        return rec to env
    }

    private fun directionBounds(direction: Int): Pair<Int, Int> =
        when (direction) {
            DIRECTION_AB -> abOffset to abCount
            DIRECTION_BA -> baOffset to baCount
            else -> throw IllegalArgumentException("Invalid VSL2 direction: $direction")
        }

    private fun decodeRecordAt(direction: Int, index: Int): Vsl2Record {
        val (secOff, count) = directionBounds(direction)
        if (index !in 0 until count) throw IndexOutOfBoundsException("index=$index")
        val off = secOff + index * VSL2_RECORD_SIZE
        val kHash = buffer.getLong(off).toULong()
        val kOff = buffer.getInt(off + 8)
        val kLen = buffer.getShort(off + 12).toInt() and 0xFFFF
        val entryFlags = buffer.getShort(off + 14).toInt() and 0xFFFF
        val tOff = buffer.getInt(off + 16)
        val tLen = buffer.getShort(off + 20).toInt() and 0xFFFF
        val gLen = buffer.getShort(off + 22).toInt() and 0xFFFF
        val gOff = buffer.getInt(off + 24)
        val conceptId = buffer.getShort(off + 28).toInt() and 0xFFFF
        val reserved = buffer.getShort(off + 30).toInt() and 0xFFFF
        require(reserved == 0) { "Non-zero reserved VSL2 record bytes at index=$index" }
        return Vsl2Record(
            keyHash = kHash,
            key = readStr(kOff, kLen),
            entryFlags = entryFlags,
            target = readStr(tOff, tLen),
            gloss = readStr(gOff, gLen),
            conceptId = conceptId,
        )
    }

    private fun comparePoolBytes(off: Int, len: Int, target: ByteArray): Int {
        require(off >= 0 && off.toLong() + len.toLong() <= poolBytes.toLong()) {
            "VSL2 key out of bounds: off=$off, len=$len"
        }
        val base = poolOff + off
        val minLen = minOf(len, target.size)
        for (i in 0 until minLen) {
            val a = buffer.get(base + i).toInt() and 0xFF
            val b = target[i].toInt() and 0xFF
            if (a != b) return a - b
        }
        return len - target.size
    }

    private fun readStr(off: Int, len: Int): String {
        if (len == 0) return ""
        require(off >= 0 && off.toLong() + len.toLong() <= poolBytes.toLong()) {
            "VSL2 string out of bounds: off=$off, len=$len"
        }
        val bytes = ByteArray(len)
        val base = poolOff + off
        for (i in 0 until len) {
            bytes[i] = buffer.get(base + i)
        }
        return String(bytes, Charsets.UTF_8)
    }

    companion object {
        const val VSL2_VERSION = 2
        const val VSL2_HEADER_SIZE = 64
        const val VSL2_RECORD_SIZE = 32
        const val DIRECTION_AB = 0
        const val DIRECTION_BA = 1
        const val PACK_FLAG_DIRECT_REFINED = 1 shl 0
        const val ALLOWED_PACK_FLAGS = PACK_FLAG_DIRECT_REFINED
        const val FLAG_IS_CULTURAL_IDIOM = 1 shl 3
        const val FLAG_DIRECT_REFINED = 1 shl 9

        val REGISTER_CODE_TO_NAME: Map<Int, String> =
            mapOf(
                0 to "casual",
                1 to "slang",
                2 to "idiom",
                3 to "internet",
                4 to "polite",
                5 to "kinship",
                6 to "honorific",
            )

        private val MAGIC_BYTES =
            byteArrayOf('V'.code.toByte(), 'S'.code.toByte(), 'L'.code.toByte(), '2'.code.toByte())
        private val LANG_CODE_REGEX = Regex("^[a-z]{2,8}$")
        private const val MMAP_THRESHOLD_BYTES = 4_096L

        fun fromBytes(data: ByteArray): Vsl2PairPackReader {
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            return fromBuffer(buf, data.size.toLong())
        }

        fun fromFile(file: File): Vsl2PairPackReader {
            val fileLen = file.length()
            if (fileLen < MMAP_THRESHOLD_BYTES) {
                return fromBytes(file.readBytes())
            }
            val buffer =
                try {
                    RandomAccessFile(file, "r").use { raf ->
                        raf.channel.use { channel ->
                            channel.map(FileChannel.MapMode.READ_ONLY, 0L, fileLen).apply {
                                order(ByteOrder.LITTLE_ENDIAN)
                            }
                        }
                    }
                } catch (_: IOException) {
                    return fromBytes(file.readBytes())
                } catch (_: UnsupportedOperationException) {
                    return fromBytes(file.readBytes())
                }
            return fromBuffer(buffer, fileLen)
        }

        private fun fromBuffer(buffer: ByteBuffer, totalLength: Long): Vsl2PairPackReader {
            require(totalLength >= VSL2_HEADER_SIZE) {
                "VSL2 buffer too short: $totalLength bytes"
            }
            require(totalLength <= Int.MAX_VALUE.toLong()) {
                "VSL2 buffer exceeds 2 GiB limit: $totalLength"
            }
            val size = totalLength.toInt()
            for (i in 0 until 4) {
                require(buffer.get(i) == MAGIC_BYTES[i]) { "Invalid VSL2 magic" }
            }
            val version = buffer.getShort(4).toInt() and 0xFFFF
            require(version == VSL2_VERSION) { "Unsupported VSL2 version: $version" }
            val flags = buffer.getShort(6).toInt() and 0xFFFF
            require((flags and ALLOWED_PACK_FLAGS.inv()) == 0) {
                "Non-zero reserved VSL2 pack flags: 0x${flags.toString(16).padStart(4, '0')}"
            }
            for (i in 52 until 64) {
                require(buffer.get(i).toInt() == 0) { "Non-zero reserved header bytes in VSL2" }
            }

            val langA = readPaddedLang(buffer, 8)
            val langB = readPaddedLang(buffer, 16)
            require(LANG_CODE_REGEX.matches(langA) && LANG_CODE_REGEX.matches(langB)) {
                "Invalid VSL2 header language codes: '$langA', '$langB'"
            }
            require(langA < langB) {
                "Non-canonical VSL2 pair order in header: '$langA' >= '$langB'"
            }

            val abOff = buffer.getInt(24).toLong() and 0xFFFFFFFFL
            val abCnt = buffer.getInt(28).toLong() and 0xFFFFFFFFL
            val baOff = buffer.getInt(32).toLong() and 0xFFFFFFFFL
            val baCnt = buffer.getInt(36).toLong() and 0xFFFFFFFFL
            val poolOff = buffer.getInt(40).toLong() and 0xFFFFFFFFL
            val poolBytes = buffer.getInt(44).toLong() and 0xFFFFFFFFL
            val expectedCrc = (buffer.getInt(48).toLong() and 0xFFFFFFFFL).toUInt()

            val headerSize = VSL2_HEADER_SIZE.toLong()
            val recSize = VSL2_RECORD_SIZE.toLong()
            require(
                poolOff >= headerSize &&
                    poolOff <= totalLength &&
                    poolOff + poolBytes == totalLength
            ) {
                "VSL2 string pool bounds do not match file length"
            }
            val abEnd = abOff + abCnt * recSize
            val baEnd = baOff + baCnt * recSize
            require(abOff >= headerSize && abEnd <= poolOff) {
                "VSL2 ab table out of bounds: offset=$abOff, count=$abCnt"
            }
            require(baOff >= headerSize && baEnd <= poolOff) {
                "VSL2 ba table out of bounds: offset=$baOff, count=$baCnt"
            }
            require(abCnt == 0L || baCnt == 0L || abEnd <= baOff || baEnd <= abOff) {
                "Overlapping VSL2 direction tables: ab=[$abOff,$abEnd), ba=[$baOff,$baEnd)"
            }

            val actualCrc = computePayloadCrc32(buffer, size)
            require(actualCrc == expectedCrc) {
                "VSL2 payload CRC32 mismatch: expected 0x${expectedCrc.toString(16).padStart(8, '0')}, " +
                    "got 0x${actualCrc.toString(16).padStart(8, '0')}"
            }
            return Vsl2PairPackReader(
                buffer = buffer,
                flags = flags,
                langA = langA,
                langB = langB,
                abOffset = abOff.toInt(),
                abCount = abCnt.toInt(),
                baOffset = baOff.toInt(),
                baCount = baCnt.toInt(),
                poolOff = poolOff.toInt(),
                poolBytes = poolBytes.toInt(),
                payloadCrc32 = expectedCrc,
            )
        }

        private fun readPaddedLang(buffer: ByteBuffer, offset: Int): String {
            val raw = ByteArray(8) { idx -> buffer.get(offset + idx) }
            var end = raw.size
            while (end > 0 && raw[end - 1] == 0.toByte()) {
                end--
            }
            return String(raw, 0, end, Charsets.UTF_8).lowercase(Locale.ROOT)
        }

        private fun computePayloadCrc32(buffer: ByteBuffer, totalLength: Int): UInt {
            val crc = CRC32()
            val dup = buffer.duplicate()
            dup.position(VSL2_HEADER_SIZE)
            dup.limit(totalLength)
            crc.update(dup)
            return crc.value.toUInt()
        }
    }
}
