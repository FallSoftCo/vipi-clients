package co.fallsoft.vipi.core.slang

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.zip.CRC32

/** Decoded entry from a `VSL1` binary slang/idiom pack. */
data class Vsl1Record(
    val keyHash: ULong,
    val key: String,
    val entryFlags: Int,
    val primary: String,
    val canon: String,
    val gloss: String,
) {
    val isAccentFoldSafe: Boolean
        get() = (entryFlags and SlangNormalizer.FLAG_ACCENT_FOLD_SAFE) != 0

    val isFoldedAlias: Boolean
        get() = (entryFlags and SlangNormalizer.FLAG_IS_FOLDED_ALIAS) != 0

    val isClauseOpenerOnly: Boolean
        get() = (entryFlags and SlangNormalizer.FLAG_CLAUSE_OPENER_ONLY) != 0

    val register: String
        get() {
            val code =
                (entryFlags and SlangNormalizer.REGISTER_MASK) ushr SlangNormalizer.REGISTER_SHIFT
            return SlangNormalizer.REGISTER_CODE_TO_NAME[code] ?: "casual"
        }
}

/**
 * Zero-parse thread-safe reader for little-endian `VSL1` binary packs with O(log N) unsigned-u64
 * binary search and exact UTF-8 byte tie-breaking (100% hash-collision safe).
 */
class Vsl1PackReader
private constructor(
    private val buffer: ByteBuffer,
    val flags: Int,
    val lang: String,
    private val sections: Array<SectionRange>,
    private val poolOff: Int,
    private val poolBytes: Int,
    val payloadCrc32: UInt,
) {
    private class SectionRange(val offset: Int, val count: Int)

    private data class TokenSpan(val start: Int, val end: Int, val text: String)

    val sec1Count: Int
        get() = sections[0].count

    val sec2Count: Int
        get() = sections[1].count

    val sec3Count: Int
        get() = sections[2].count

    fun iterSection(section: Int): List<Vsl1Record> {
        val secIdx = section - 1
        val range = sections[secIdx]
        return List(range.count) { idx -> decodeRecordAt(secIdx, idx) }
    }

    fun lookupExact(section: Int, key: String): Vsl1Record? {
        val secIdx = section - 1
        val range = sections[secIdx]
        if (range.count == 0) return null
        val targetRaw = key.toByteArray(Charsets.UTF_8)
        val targetHash = SlangNormalizer.fnv1a64(targetRaw)

        var lo = 0
        var hi = range.count - 1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val recOff = range.offset + mid * SlangNormalizer.VSL1_RECORD_SIZE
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
                        else -> return decodeRecordAt(secIdx, mid)
                    }
                }
            }
        }
        return null
    }

    fun lookupWithStages(section: Int, env: NormalizedEnvelope): Vsl1Record? {
        if (env.coreNorm.isEmpty()) return null
        for (cand in SlangNormalizer.elongationCandidates(env.coreNorm)) {
            if (env.polarity == "question") {
                lookupExact(section, "$cand?")?.let {
                    return it
                }
            } else if (env.polarity == "exclamation") {
                lookupExact(section, "$cand!")?.let {
                    return it
                }
            }
            lookupExact(section, cand)?.let {
                return it
            }
        }
        return null
    }

    fun lookupWholeUtterance(
        text: String,
        section: Int = 1,
        langOverride: String? = null,
    ): Pair<Vsl1Record, NormalizedEnvelope>? {
        val env = SlangNormalizer.normalizeForLookup(text, langOverride ?: lang)
        val rec = lookupWithStages(section, env) ?: return null
        return rec to env
    }

    fun lookupEnglishToLocal(enText: String, polarityOverride: String? = null): Vsl1Record? {
        val baseEnv = SlangNormalizer.normalizeForLookup(enText, "en")
        val env =
            if (polarityOverride != null && polarityOverride != baseEnv.polarity) {
                baseEnv.copy(polarity = polarityOverride)
            } else {
                baseEnv
            }
        return lookupWithStages(section = 3, env = env)
    }

    fun applyShorthandRewrites(
        text: String,
        langOverride: String? = null,
    ): Pair<String, List<Vsl1Record>> {
        if (sec2Count == 0) return text to emptyList()
        val srcLang = langOverride ?: lang
        val (leadingWs, bodyAll, trailingWs) = SlangNormalizer.trimOuterWhitespace(text)
        val (body, trailingEmoji) = SlangNormalizer.peelTrailingEmoji(bodyAll)
        val punct = SlangNormalizer.peelPunctuationPolarity(body)
        if (punct.core.isEmpty()) return text to emptyList()

        val spans = tokenizeSpans(punct.core)
        if (spans.isEmpty()) return text to emptyList()

        val env =
            NormalizedEnvelope(
                original = text,
                leadingWs = leadingWs,
                trailingWs = trailingWs,
                leadingLaughter = "",
                leadingPunct = punct.leadingPunct,
                coreRaw = punct.core,
                coreNorm = "",
                trailingPunct = punct.trailingPunct,
                trailingEmoji = trailingEmoji,
                polarity = punct.polarity,
                wasCapitalized = SlangNormalizer.detectCapitalization(punct.core),
            )
        return rewriteSpans(text, punct.core, spans, srcLang, env)
    }

    private fun rewriteSpans(
        original: String,
        core: String,
        spans: List<TokenSpan>,
        srcLang: String,
        env: NormalizedEnvelope,
    ): Pair<String, List<Vsl1Record>> {
        val matched = ArrayList<Vsl1Record>()
        var prefixOut = ""
        var startIdx = 0
        var coreRestStart = 0

        for (tokCount in minOf(6, spans.size) downTo 2) {
            val endPos = spans[tokCount - 1].end
            if (isAttachedToIdentifierOrUrl(core, spans[0].start, endPos)) continue
            val candNorm = SlangNormalizer.normalizeCore(core.substring(0, endPos), srcLang)
            val rec = lookupExact(2, candNorm)
            if (rec != null) {
                prefixOut = rec.canon.ifEmpty { rec.primary }
                matched.add(rec)
                startIdx = tokCount
                coreRestStart = endPos
                break
            }
        }

        val out = StringBuilder(core.length + 16)
        if (prefixOut.isNotEmpty()) out.append(prefixOut)
        var cursor = coreRestStart
        for (idx in startIdx until spans.size) {
            val sp = spans[idx]
            out.append(core, cursor, sp.start)
            val tokNorm = SlangNormalizer.normalizeCore(sp.text, srcLang)
            val rec =
                if (isAttachedToIdentifierOrUrl(core, sp.start, sp.end)) null
                else lookupExact(2, tokNorm)
            if (rec != null && (!rec.isClauseOpenerOnly || idx == 0)) {
                out.append(rec.canon.ifEmpty { rec.primary })
                matched.add(rec)
            } else {
                out.append(sp.text)
            }
            cursor = sp.end
        }
        out.append(core, cursor, core.length)
        if (matched.isEmpty()) return original to emptyList()
        val rewritten =
            SlangNormalizer.reattachEnvelope(
                env,
                out.toString(),
                targetLang = srcLang,
                keepLeadingPunct = true,
            )
        return rewritten to matched
    }

    private fun isAttachedToIdentifierOrUrl(core: String, start: Int, end: Int): Boolean {
        if (start > 0) {
            val prev = core[start - 1]
            if (prev == '.' || prev == '/' || prev == '@' || prev == '_' || prev == '-') {
                if (start >= 2 && !core[start - 2].isWhitespace()) return true
            }
        }
        if (end + 1 < core.length && core[end] == '.' && !core[end + 1].isWhitespace()) {
            return true
        }
        if (core.startsWith("://", startIndex = end)) return true
        if (end < core.length && (core[end] == '@' || core[end] == '/')) {
            if (end + 1 < core.length && !core[end + 1].isWhitespace()) return true
        }
        return false
    }

    private fun tokenizeSpans(core: String): List<TokenSpan> {
        val matcher = SlangNormalizer.TOKEN_SPAN_PATTERN.matcher(core)
        val spans = ArrayList<TokenSpan>()
        while (matcher.find()) {
            spans.add(TokenSpan(matcher.start(), matcher.end(), matcher.group(0)))
        }
        return spans
    }

    private fun decodeRecordAt(secIdx: Int, index: Int): Vsl1Record {
        val range = sections[secIdx]
        if (index !in 0 until range.count) throw IndexOutOfBoundsException("index=$index")
        val off = range.offset + index * SlangNormalizer.VSL1_RECORD_SIZE
        val kHash = buffer.getLong(off).toULong()
        val kOff = buffer.getInt(off + 8)
        val kLen = buffer.getShort(off + 12).toInt() and 0xFFFF
        val entryFlags = buffer.getShort(off + 14).toInt() and 0xFFFF
        val pOff = buffer.getInt(off + 16)
        val pLen = buffer.getShort(off + 20).toInt() and 0xFFFF
        val cLen = buffer.getShort(off + 22).toInt() and 0xFFFF
        val cOff = buffer.getInt(off + 24)
        val gOff = buffer.getInt(off + 28)
        val gLen = buffer.getShort(off + 32).toInt() and 0xFFFF
        return Vsl1Record(
            keyHash = kHash,
            key = readStr(kOff, kLen),
            entryFlags = entryFlags,
            primary = readStr(pOff, pLen),
            canon = readStr(cOff, cLen),
            gloss = readStr(gOff, gLen),
        )
    }

    private fun comparePoolBytes(off: Int, len: Int, target: ByteArray): Int {
        require(off >= 0 && off.toLong() + len.toLong() <= poolBytes.toLong()) {
            "VSL1 key out of bounds: off=$off, len=$len"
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
            "VSL1 string out of bounds: off=$off, len=$len"
        }
        val bytes = ByteArray(len)
        val base = poolOff + off
        for (i in 0 until len) {
            bytes[i] = buffer.get(base + i)
        }
        return String(bytes, Charsets.UTF_8)
    }

    companion object {
        private val MAGIC_BYTES =
            byteArrayOf('V'.code.toByte(), 'S'.code.toByte(), 'L'.code.toByte(), '1'.code.toByte())
        private const val MMAP_THRESHOLD_BYTES = 4_096L

        fun fromBytes(data: ByteArray): Vsl1PackReader {
            val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            return fromBuffer(buf, data.size.toLong())
        }

        fun fromFile(file: File): Vsl1PackReader {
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

        private fun fromBuffer(buffer: ByteBuffer, totalLength: Long): Vsl1PackReader {
            require(totalLength >= SlangNormalizer.VSL1_HEADER_SIZE) {
                "VSL1 buffer too short: $totalLength bytes"
            }
            require(totalLength <= Int.MAX_VALUE.toLong()) {
                "VSL1 buffer exceeds 2 GiB limit: $totalLength"
            }
            val size = totalLength.toInt()
            for (i in 0 until 4) {
                require(buffer.get(i) == MAGIC_BYTES[i]) { "Invalid VSL1 magic" }
            }
            val version = buffer.getShort(4).toInt() and 0xFFFF
            require(version == SlangNormalizer.VSL1_VERSION) {
                "Unsupported VSL1 version: $version"
            }
            val flags = buffer.getShort(6).toInt() and 0xFFFF
            for (i in 52 until 64) {
                require(buffer.get(i).toInt() == 0) { "Non-zero reserved header bytes in VSL1" }
            }

            val langRaw = ByteArray(8) { idx -> buffer.get(8 + idx) }
            val langEnd = langRaw.indexOf(0.toByte()).let { if (it < 0) langRaw.size else it }
            val lang = String(langRaw, 0, langEnd, Charsets.UTF_8)

            val sec1Off = buffer.getInt(16).toLong() and 0xFFFFFFFFL
            val sec1Cnt = buffer.getInt(20).toLong() and 0xFFFFFFFFL
            val sec2Off = buffer.getInt(24).toLong() and 0xFFFFFFFFL
            val sec2Cnt = buffer.getInt(28).toLong() and 0xFFFFFFFFL
            val sec3Off = buffer.getInt(32).toLong() and 0xFFFFFFFFL
            val sec3Cnt = buffer.getInt(36).toLong() and 0xFFFFFFFFL
            val poolOff = buffer.getInt(40).toLong() and 0xFFFFFFFFL
            val poolBytes = buffer.getInt(44).toLong() and 0xFFFFFFFFL
            val expectedCrc = (buffer.getInt(48).toLong() and 0xFFFFFFFFL).toUInt()

            require(poolOff + poolBytes == totalLength) {
                "VSL1 string pool bounds do not match file length"
            }
            val headerSize = SlangNormalizer.VSL1_HEADER_SIZE.toLong()
            val recSize = SlangNormalizer.VSL1_RECORD_SIZE.toLong()
            val sectionPairs = listOf(sec1Off to sec1Cnt, sec2Off to sec2Cnt, sec3Off to sec3Cnt)
            val ranges =
                Array(3) { idx ->
                    val (off, cnt) = sectionPairs[idx]
                    require(off >= headerSize && off + cnt * recSize <= poolOff) {
                        "VSL1 section ${idx + 1} out of bounds: offset=$off, count=$cnt"
                    }
                    SectionRange(off.toInt(), cnt.toInt())
                }

            val actualCrc = computePayloadCrc32(buffer, size)
            require(actualCrc == expectedCrc) {
                "VSL1 payload CRC32 mismatch: expected 0x${expectedCrc.toString(16).padStart(8, '0')}, " +
                    "got 0x${actualCrc.toString(16).padStart(8, '0')}"
            }
            return Vsl1PackReader(
                buffer = buffer,
                flags = flags,
                lang = lang,
                sections = ranges,
                poolOff = poolOff.toInt(),
                poolBytes = poolBytes.toInt(),
                payloadCrc32 = expectedCrc,
            )
        }

        private fun computePayloadCrc32(buffer: ByteBuffer, totalLength: Int): UInt {
            val crc = CRC32()
            val dup = buffer.duplicate()
            dup.position(SlangNormalizer.VSL1_HEADER_SIZE)
            dup.limit(totalLength)
            crc.update(dup)
            return crc.value.toUInt()
        }
    }
}
