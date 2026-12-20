package co.fallsoft.vipi.media

import java.io.File
import java.io.RandomAccessFile
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/**
 * Pure-Kotlin bounded container & image header scanner run before native `ImageDecoder`,
 * `MediaMetadataRetriever`, or `MediaExtractor` touches untrusted bytes. Rejects zero-size atom
 * loops, truncated/overflowing boxes, excessive nesting/box/marker counts, huge declared sample
 * tables, PNG zlib metadata bombs, and decompression-bomb image dimensions in O(1) memory.
 */
internal object MediaContainerBounds {
    const val MAX_BMFF_BOXES = 8_192
    const val MAX_BMFF_DEPTH = 16
    const val MAX_BMFF_TABLE_ENTRIES = 250_000L
    const val MAX_REMUX_SAMPLES = 250_000
    const val MAX_REMUX_ITERATIONS = 500_000
    const val MAX_TRACK_COUNT = 32
    const val MAX_IMAGE_SEGMENTS = 4_096
    const val MAX_INPUT_PHOTO_DIMENSION = 16_384
    const val MAX_INPUT_PHOTO_PIXELS = 64_000_000L
    const val MAX_COMPRESSED_META_CHUNK_BYTES = 256L * 1024L
    const val MAX_TOTAL_COMPRESSED_META_BYTES = 512L * 1024L
    const val MAX_INFLATED_META_BYTES = 1L * 1024L * 1024L

    private val BMFF_CONTAINERS =
        setOf(
            "moov",
            "trak",
            "mdia",
            "minf",
            "stbl",
            "edts",
            "dinf",
            "mvex",
            "moof",
            "traf",
            "iprp",
            "ipco",
        )
    private val BMFF_TOP_LEVEL_TYPES =
        setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "moof", "styp", "uuid", "meta")
    private val FIXED_ENTRY_FULL_BOXES =
        mapOf("stts" to 8L, "ctts" to 8L, "stsc" to 12L, "stco" to 4L, "co64" to 8L)
    private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    private val PNG_COMPRESSED_TEXT_CHUNKS = setOf("zTXt", "iTXt", "iCCP", "zTXT")

    internal fun looksLikeIsoBmff(file: File): Boolean {
        if (file.length() < 8L) return false
        return runCatching {
                RandomAccessFile(file, "r").use { raf ->
                    raf.seek(4L)
                    val type = String(ByteArray(4).also(raf::readFully), Charsets.ISO_8859_1)
                    type in BMFF_TOP_LEVEL_TYPES
                }
            }
            .getOrDefault(false)
    }

    internal fun validateIsoBmffBounds(
        file: File,
        maxBytes: Long = AttachmentRepository.RAW_STAGING_MAX_BYTES,
        requireImageExtentsWithinPhotoCap: Boolean = false,
        checkCancelled: () -> Unit = {},
    ) {
        val length = file.length()
        require(length in 8L..maxBytes) { "Media container size is invalid" }
        RandomAccessFile(file, "r").use { raf ->
            val state = BmffScanState(requireImageExtentsWithinPhotoCap, checkCancelled)
            scanBmffRange(raf, start = 0L, end = length, depth = 0, state = state)
            require(state.boxCount > 0) { "Empty media container" }
        }
    }

    internal fun validateImageContainerBounds(
        file: File,
        maxBytes: Long = AttachmentRepository.RAW_STAGING_MAX_BYTES,
        checkCancelled: () -> Unit = {},
    ) {
        val length = file.length()
        require(length in 12L..maxBytes) { "Image size is invalid" }
        RandomAccessFile(file, "r").use { raf ->
            val magic = ByteArray(12)
            raf.readFully(magic)
            when {
                magic[0] == 0xFF.toByte() && magic[1] == 0xD8.toByte() ->
                    scanJpegBounds(raf, length, checkCancelled)
                magic.copyOfRange(0, 8).contentEquals(PNG_SIGNATURE) ->
                    scanPngBounds(raf, length, checkCancelled)
                ascii4(magic, 4) == "ftyp" ->
                    validateIsoBmffBounds(
                        file = file,
                        maxBytes = maxBytes,
                        requireImageExtentsWithinPhotoCap = true,
                        checkCancelled = checkCancelled,
                    )
                ascii4(magic, 0) == "RIFF" && ascii4(magic, 8) == "WEBP" ->
                    scanWebpBounds(raf, length, checkCancelled)
                isGifHeader(magic) -> scanGifHeader(raf, length)
                else -> Unit
            }
        }
    }

    private class BmffScanState(
        val requireImageExtentsWithinPhotoCap: Boolean,
        val checkCancelled: () -> Unit,
    ) {
        var boxCount = 0
        var totalStszSamples = 0L
        var totalTrunSamples = 0L
    }

    private fun scanBmffRange(
        raf: RandomAccessFile,
        start: Long,
        end: Long,
        depth: Int,
        state: BmffScanState,
    ) {
        require(depth <= MAX_BMFF_DEPTH) { "Media container nesting exceeds limit" }
        var pos = start
        while (pos < end) {
            state.checkCancelled()
            state.boxCount++
            require(state.boxCount <= MAX_BMFF_BOXES) { "Media container has too many boxes" }
            require(end - pos >= 8L) { "Truncated media box header" }
            raf.seek(pos)
            val size32 = raf.readInt().toLong() and 0xFFFF_FFFFL
            val typeBytes = ByteArray(4).also(raf::readFully)
            val boxType = String(typeBytes, Charsets.ISO_8859_1)
            val headerSize: Long
            val boxSize: Long
            when (size32) {
                0L -> {
                    require(depth == 0) { "Zero-sized nested media box is invalid" }
                    headerSize = 8L
                    boxSize = end - pos
                }
                1L -> {
                    require(end - pos >= 16L) { "Truncated extended media box header" }
                    headerSize = 16L
                    boxSize = raf.readLong()
                    require(boxSize >= 16L) { "Invalid extended media box size" }
                }
                else -> {
                    require(size32 >= 8L) { "Invalid media box size" }
                    headerSize = 8L
                    boxSize = size32
                }
            }
            require(boxSize <= end - pos) { "Media box extends past container boundary" }
            val payloadStart = pos + headerSize
            val boxEnd = pos + boxSize
            val payloadLen = boxEnd - payloadStart
            inspectBmffBox(raf, boxType, payloadStart, boxEnd, payloadLen, depth, state)
            pos = boxEnd
        }
    }

    private fun inspectBmffBox(
        raf: RandomAccessFile,
        boxType: String,
        payloadStart: Long,
        boxEnd: Long,
        payloadLen: Long,
        depth: Int,
        state: BmffScanState,
    ) {
        when {
            boxType in BMFF_CONTAINERS -> scanBmffRange(raf, payloadStart, boxEnd, depth + 1, state)
            boxType == "meta" -> inspectMetaBox(raf, payloadStart, boxEnd, payloadLen, depth, state)
            boxType == "stsz" -> inspectStszBox(raf, payloadStart, payloadLen, state)
            boxType == "stz2" -> inspectStz2Box(raf, payloadStart, payloadLen, state)
            boxType == "trun" -> inspectTrunBox(raf, payloadStart, payloadLen, state)
            boxType in FIXED_ENTRY_FULL_BOXES -> {
                val entryBytes = FIXED_ENTRY_FULL_BOXES.getValue(boxType)
                require(payloadLen >= 8L) { "Truncated $boxType box" }
                raf.seek(payloadStart + 4L)
                val entryCount = raf.readInt().toLong() and 0xFFFF_FFFFL
                require(entryCount <= MAX_BMFF_TABLE_ENTRIES) { "Media table exceeds limit" }
                require(entryCount * entryBytes <= payloadLen - 8L) { "Truncated $boxType table" }
            }
            boxType == "ispe" && state.requireImageExtentsWithinPhotoCap -> {
                require(payloadLen >= 12L) { "Truncated ispe box" }
                raf.seek(payloadStart + 4L)
                val width = raf.readInt().toLong() and 0xFFFF_FFFFL
                val height = raf.readInt().toLong() and 0xFFFF_FFFFL
                validatePhotoExtent(width, height)
            }
        }
    }

    private fun inspectMetaBox(
        raf: RandomAccessFile,
        payloadStart: Long,
        boxEnd: Long,
        payloadLen: Long,
        depth: Int,
        state: BmffScanState,
    ) {
        if (payloadLen < 12L) return
        raf.seek(payloadStart)
        val first12 = ByteArray(12).also(raf::readFully)
        // QuickTime meta starts directly with a child box (type at +4); ISO BMFF FullBox meta
        // prefixes a 4-byte version+flags header (type at +8). Skip unrecognized proprietary
        // layouts instead of blindly shifting +4 into arbitrary bytes.
        val childOffset =
            when {
                ascii4(first12, 4) == "hdlr" -> payloadStart
                ascii4(first12, 8) == "hdlr" -> payloadStart + 4L
                isZeroFullBoxHeader(first12) && isPrintableFourCc(first12, 8) -> payloadStart + 4L
                else -> return
            }
        if (childOffset < boxEnd) {
            scanBmffRange(raf, childOffset, boxEnd, depth + 1, state)
        }
    }

    private fun inspectStszBox(
        raf: RandomAccessFile,
        payloadStart: Long,
        payloadLen: Long,
        state: BmffScanState,
    ) {
        require(payloadLen >= 12L) { "Truncated stsz box" }
        raf.seek(payloadStart + 4L)
        val fixedSampleSize = raf.readInt().toLong() and 0xFFFF_FFFFL
        val sampleCount = raf.readInt().toLong() and 0xFFFF_FFFFL
        require(sampleCount <= MAX_BMFF_TABLE_ENTRIES) { "Media sample count exceeds limit" }
        if (fixedSampleSize == 0L) {
            require(sampleCount * 4L <= payloadLen - 12L) { "Truncated stsz table" }
        }
        state.totalStszSamples += sampleCount
        require(state.totalStszSamples <= MAX_REMUX_SAMPLES.toLong()) {
            "Media exceeds maximum allowed sample count"
        }
    }

    private fun inspectStz2Box(
        raf: RandomAccessFile,
        payloadStart: Long,
        payloadLen: Long,
        state: BmffScanState,
    ) {
        require(payloadLen >= 12L) { "Truncated stz2 box" }
        raf.seek(payloadStart + 7L)
        val fieldSize = raf.readUnsignedByte()
        require(fieldSize == 4 || fieldSize == 8 || fieldSize == 16) { "Invalid stz2 field size" }
        val sampleCount = raf.readInt().toLong() and 0xFFFF_FFFFL
        require(sampleCount <= MAX_BMFF_TABLE_ENTRIES) { "Media sample count exceeds limit" }
        val tableBytes = (sampleCount * fieldSize.toLong() + 7L) / 8L
        require(tableBytes <= payloadLen - 12L) { "Truncated stz2 table" }
        state.totalStszSamples += sampleCount
        require(state.totalStszSamples <= MAX_REMUX_SAMPLES.toLong()) {
            "Media exceeds maximum allowed sample count"
        }
    }

    private fun inspectTrunBox(
        raf: RandomAccessFile,
        payloadStart: Long,
        payloadLen: Long,
        state: BmffScanState,
    ) {
        require(payloadLen >= 8L) { "Truncated trun box" }
        raf.seek(payloadStart)
        val versionAndFlags = raf.readInt()
        val flags = versionAndFlags and 0x00FF_FFFF
        val sampleCount = raf.readInt().toLong() and 0xFFFF_FFFFL
        require(sampleCount <= MAX_BMFF_TABLE_ENTRIES) { "Fragment sample count exceeds limit" }
        var headerBytes = 8L
        if ((flags and 0x000001) != 0) headerBytes += 4L // data_offset
        if ((flags and 0x000004) != 0) headerBytes += 4L // first_sample_flags
        var entryBytes = 0L
        if ((flags and 0x000100) != 0) entryBytes += 4L // sample_duration
        if ((flags and 0x000200) != 0) entryBytes += 4L // sample_size
        if ((flags and 0x000400) != 0) entryBytes += 4L // sample_flags
        if ((flags and 0x000800) != 0) entryBytes += 4L // sample_composition_time_offset
        require(headerBytes <= payloadLen && sampleCount * entryBytes <= payloadLen - headerBytes) {
            "Truncated trun table"
        }
        state.totalTrunSamples += sampleCount
        require(state.totalTrunSamples <= MAX_REMUX_SAMPLES.toLong()) {
            "Media exceeds maximum allowed sample count"
        }
    }

    private fun scanJpegBounds(
        raf: RandomAccessFile,
        fileLength: Long,
        checkCancelled: () -> Unit,
    ) {
        raf.seek(2L)
        var pos = 2L
        var segments = 0
        var sawSof = false
        while (pos < fileLength) {
            checkCancelled()
            segments++
            require(segments <= MAX_IMAGE_SEGMENTS) { "JPEG has too many segments" }
            val markerPrefix = raf.readUnsignedByte()
            pos++
            require(markerPrefix == 0xFF) { "Malformed JPEG marker stream" }
            require(pos < fileLength) { "Truncated JPEG marker" }
            var fillCount = 0
            var marker = raf.readUnsignedByte()
            pos++
            while (marker == 0xFF) {
                fillCount++
                require(fillCount <= 64 && pos < fileLength) { "Excessive JPEG marker padding" }
                marker = raf.readUnsignedByte()
                pos++
            }
            // Standalone markers with no length field (RST0..RST7, SOI, EOI, TEM).
            if (marker == 0xD9 || marker == 0xD8 || marker == 0x01 || marker in 0xD0..0xD7) {
                if (marker == 0xD9) {
                    require(sawSof) { "JPEG missing frame header" }
                    return
                }
                continue
            }
            require(fileLength - pos >= 2L) { "Truncated JPEG segment length" }
            val segmentLength = raf.readUnsignedShort()
            pos += 2L
            require(segmentLength >= 2 && segmentLength - 2 <= fileLength - pos) {
                "Invalid JPEG segment length"
            }
            val payloadLen = (segmentLength - 2).toLong()
            if (isJpegSofMarker(marker)) {
                require(payloadLen >= 5L) { "Truncated JPEG frame header" }
                raf.readUnsignedByte()
                val height = raf.readUnsignedShort().toLong()
                val width = raf.readUnsignedShort().toLong()
                validatePhotoExtent(width, height)
                sawSof = true
                pos += payloadLen
                raf.seek(pos)
            } else if (marker == 0xDA) {
                require(sawSof) { "JPEG scan missing frame header" }
                return
            } else {
                pos += payloadLen
                raf.seek(pos)
            }
        }
        require(sawSof) { "JPEG missing frame header" }
    }

    private fun isJpegSofMarker(marker: Int): Boolean =
        marker in 0xC0..0xC3 || marker in 0xC5..0xC7 || marker in 0xC9..0xCB || marker in 0xCD..0xCF

    private fun scanPngBounds(
        raf: RandomAccessFile,
        fileLength: Long,
        checkCancelled: () -> Unit,
    ) {
        raf.seek(8L)
        var pos = 8L
        var chunks = 0
        var sawIhdr = false
        var sawIend = false
        var compressedMetaBytes = 0L
        var inflatedMetaBytes = 0L
        while (pos < fileLength) {
            checkCancelled()
            chunks++
            require(chunks <= MAX_IMAGE_SEGMENTS) { "PNG has too many chunks" }
            require(fileLength - pos >= 12L) { "Truncated PNG chunk header" }
            val chunkLen = raf.readInt().toLong() and 0xFFFF_FFFFL
            require(chunkLen <= Int.MAX_VALUE.toLong()) { "PNG chunk length overflows limit" }
            val chunkType = String(ByteArray(4).also(raf::readFully), Charsets.ISO_8859_1)
            pos += 8L
            require(chunkLen + 4L <= fileLength - pos) { "Truncated PNG chunk payload" }
            if (!sawIhdr) {
                require(chunkType == "IHDR" && chunkLen == 13L) { "PNG missing valid IHDR chunk" }
                val width = raf.readInt().toLong() and 0xFFFF_FFFFL
                val height = raf.readInt().toLong() and 0xFFFF_FFFFL
                validatePhotoExtent(width, height)
                sawIhdr = true
                pos += chunkLen + 4L
                raf.seek(pos)
                continue
            }
            if (chunkType in PNG_COMPRESSED_TEXT_CHUNKS) {
                require(chunkLen <= MAX_COMPRESSED_META_CHUNK_BYTES) {
                    "PNG metadata chunk exceeds allowed size"
                }
                compressedMetaBytes += chunkLen
                require(compressedMetaBytes <= MAX_TOTAL_COMPRESSED_META_BYTES) {
                    "PNG metadata exceeds allowed size"
                }
                val chunkBytes = ByteArray(chunkLen.toInt()).also(raf::readFully)
                inflatedMetaBytes +=
                    verifyPngMetaChunkInflation(
                        chunkType = chunkType,
                        chunkBytes = chunkBytes,
                        remainingBudget = MAX_INFLATED_META_BYTES - inflatedMetaBytes,
                    )
                pos += chunkLen + 4L
                raf.seek(pos)
                continue
            }
            if (chunkType == "IEND") {
                require(chunkLen == 0L) { "Invalid non-empty PNG IEND chunk" }
                sawIend = true
                break
            }
            pos += chunkLen + 4L
            raf.seek(pos)
        }
        require(sawIhdr && sawIend) { "Incomplete PNG container" }
    }

    private fun verifyPngMetaChunkInflation(
        chunkType: String,
        chunkBytes: ByteArray,
        remainingBudget: Long,
    ): Long {
        if (chunkType == "zTXT") return 0L
        val zlibOffset = locatePngZlibOffset(chunkType, chunkBytes) ?: return 0L
        val zlibLength = chunkBytes.size - zlibOffset
        if (zlibLength <= 0) return 0L
        val inflater = Inflater()
        var inflatedTotal = 0L
        val scratch = ByteArray(16 * 1024)
        try {
            inflater.setInput(chunkBytes, zlibOffset, zlibLength)
            while (!inflater.finished()) {
                val count = inflater.inflate(scratch)
                if (count > 0) {
                    inflatedTotal += count.toLong()
                    require(inflatedTotal <= remainingBudget) {
                        "PNG compressed metadata expands beyond allowed limit"
                    }
                } else if (inflater.needsInput() || inflater.needsDictionary()) {
                    throw IllegalArgumentException("Malformed PNG compressed metadata")
                }
            }
            return inflatedTotal
        } catch (error: DataFormatException) {
            throw IllegalArgumentException("Malformed PNG compressed metadata", error)
        } finally {
            inflater.end()
        }
    }

    private fun locatePngZlibOffset(chunkType: String, chunkBytes: ByteArray): Int? {
        val keywordEnd = chunkBytes.indexOf(0.toByte())
        require(keywordEnd in 1..79 && keywordEnd + 1 < chunkBytes.size) {
            "Malformed PNG metadata keyword"
        }
        return when (chunkType) {
            "zTXt",
            "iCCP" -> {
                val method = chunkBytes[keywordEnd + 1].toInt() and 0xFF
                require(method == 0) { "Unsupported PNG metadata compression method" }
                keywordEnd + 2
            }
            "iTXt" -> {
                require(keywordEnd + 2 < chunkBytes.size) { "Truncated PNG iTXt header" }
                val compressionFlag = chunkBytes[keywordEnd + 1].toInt() and 0xFF
                val method = chunkBytes[keywordEnd + 2].toInt() and 0xFF
                var idx = keywordEnd + 3
                val langEnd = indexOfZero(chunkBytes, idx)
                require(langEnd >= idx) { "Malformed PNG iTXt language tag" }
                idx = langEnd + 1
                val translatedEnd = indexOfZero(chunkBytes, idx)
                require(translatedEnd >= idx) { "Malformed PNG iTXt translated keyword" }
                idx = translatedEnd + 1
                if (compressionFlag == 0) null
                else {
                    require(compressionFlag == 1 && method == 0) {
                        "Unsupported PNG iTXt compression"
                    }
                    idx
                }
            }
            else -> null
        }
    }

    private fun indexOfZero(bytes: ByteArray, fromIndex: Int): Int {
        for (i in fromIndex until bytes.size) {
            if (bytes[i] == 0.toByte()) return i
        }
        return -1
    }

    private fun scanWebpBounds(
        raf: RandomAccessFile,
        fileLength: Long,
        checkCancelled: () -> Unit,
    ) {
        require(fileLength > 12L) { "Empty WebP container" }
        raf.seek(4L)
        val riffSize = Integer.reverseBytes(raf.readInt()).toLong() and 0xFFFF_FFFFL
        require(riffSize >= 4L && riffSize <= fileLength - 8L) { "Invalid WebP RIFF length" }
        val limit = 8L + riffSize
        raf.seek(12L)
        var pos = 12L
        var chunks = 0
        while (pos < limit) {
            checkCancelled()
            chunks++
            require(chunks <= MAX_IMAGE_SEGMENTS) { "WebP has too many chunks" }
            require(limit - pos >= 8L) { "Truncated WebP chunk header" }
            val chunkType = String(ByteArray(4).also(raf::readFully), Charsets.ISO_8859_1)
            val chunkLen = Integer.reverseBytes(raf.readInt()).toLong() and 0xFFFF_FFFFL
            pos += 8L
            val paddedLen = if ((chunkLen and 1L) == 1L) chunkLen + 1L else chunkLen
            require(paddedLen <= limit - pos) { "WebP chunk extends past file boundary" }
            when (chunkType) {
                "VP8X" -> {
                    require(chunkLen >= 10L) { "Truncated WebP VP8X chunk" }
                    raf.seek(pos + 4L)
                    val w = readLe24(raf) + 1L
                    val h = readLe24(raf) + 1L
                    validatePhotoExtent(w, h)
                }
                "VP8 " -> {
                    if (chunkLen >= 10L) {
                        val header = ByteArray(10).also(raf::readFully)
                        val isKeyframe = (header[0].toInt() and 0x01) == 0
                        if (
                            isKeyframe &&
                                header[3] == 0x9D.toByte() &&
                                header[4] == 0x01.toByte() &&
                                header[5] == 0x2A.toByte()
                        ) {
                            val w =
                                (((header[6].toInt() and 0xFF) or
                                        ((header[7].toInt() and 0xFF) shl 8)) and 0x3FFF)
                                    .toLong()
                            val h =
                                (((header[8].toInt() and 0xFF) or
                                        ((header[9].toInt() and 0xFF) shl 8)) and 0x3FFF)
                                    .toLong()
                            validatePhotoExtent(w, h)
                        }
                    }
                }
                "VP8L" -> {
                    require(chunkLen >= 5L) { "Truncated WebP VP8L chunk" }
                    val header = ByteArray(5).also(raf::readFully)
                    require(header[0] == 0x2F.toByte()) { "Invalid WebP VP8L signature" }
                    val bits =
                        (header[1].toInt() and 0xFF) or
                            ((header[2].toInt() and 0xFF) shl 8) or
                            ((header[3].toInt() and 0xFF) shl 16) or
                            ((header[4].toInt() and 0xFF) shl 24)
                    val w = (bits and 0x3FFF).toLong() + 1L
                    val h = ((bits ushr 14) and 0x3FFF).toLong() + 1L
                    validatePhotoExtent(w, h)
                }
            }
            pos += paddedLen
            raf.seek(pos)
        }
    }

    private fun readLe24(raf: RandomAccessFile): Long {
        val b0 = raf.readUnsignedByte()
        val b1 = raf.readUnsignedByte()
        val b2 = raf.readUnsignedByte()
        return (b0 or (b1 shl 8) or (b2 shl 16)).toLong()
    }

    private fun scanGifHeader(raf: RandomAccessFile, fileLength: Long) {
        require(fileLength >= 10L) { "Truncated GIF header" }
        raf.seek(6L)
        val wLo = raf.readUnsignedByte()
        val wHi = raf.readUnsignedByte()
        val hLo = raf.readUnsignedByte()
        val hHi = raf.readUnsignedByte()
        validatePhotoExtent((wLo or (wHi shl 8)).toLong(), (hLo or (hHi shl 8)).toLong())
    }

    private fun validatePhotoExtent(width: Long, height: Long) {
        require(
            width in 1L..MAX_INPUT_PHOTO_DIMENSION.toLong() &&
                height in 1L..MAX_INPUT_PHOTO_DIMENSION.toLong() &&
                width * height <= MAX_INPUT_PHOTO_PIXELS
        ) {
            "Photo dimensions are too large"
        }
    }

    private fun isZeroFullBoxHeader(bytes: ByteArray): Boolean =
        bytes[0] == 0.toByte() &&
            bytes[1] == 0.toByte() &&
            bytes[2] == 0.toByte() &&
            bytes[3] == 0.toByte()

    private fun isPrintableFourCc(bytes: ByteArray, offset: Int): Boolean {
        for (i in offset until offset + 4) {
            val c = bytes[i].toInt() and 0xFF
            if (c !in 0x20..0x7E) return false
        }
        return true
    }

    private fun isGifHeader(magic: ByteArray): Boolean {
        val header = String(magic, 0, 6, Charsets.ISO_8859_1)
        return header == "GIF87a" || header == "GIF89a"
    }

    private fun ascii4(bytes: ByteArray, offset: Int): String =
        String(bytes, offset, 4, Charsets.ISO_8859_1)
}
