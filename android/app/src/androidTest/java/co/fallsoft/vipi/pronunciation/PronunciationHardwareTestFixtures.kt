package co.fallsoft.vipi.pronunciation

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Builds genuine CRC32C-verified `VPK1` `.vpack` binaries and catalog JSON manifests on-device
 * using real canonical `ffmpeg`-encoded Ogg Opus bytes so Pixel 6 `MediaCodec("audio/opus")` and
 * `VpackReader` execute the full production decode + verification path.
 */
internal object PronunciationHardwareTestFixtures {
    fun buildVpack(
        language: String,
        packKind: VpackPackKind,
        terms: List<String>,
        audioBytes: ByteArray,
        accent: String = "$language-XX".take(6),
        speakerName: String = "HwSpeaker_$language",
    ): ByteArray {
        val stringPool = ByteArrayOutputStream()
        val stringOffsets = HashMap<String, Pair<Int, Int>>()
        fun intern(s: String): Pair<Int, Int> =
            stringOffsets.getOrPut(s) {
                val raw = s.toByteArray(Charsets.UTF_8)
                val off = stringPool.size()
                stringPool.write(raw)
                off to raw.size
            }

        val (spkNameOff, spkNameLen) = intern(speakerName)
        val (spkSrcOff, spkSrcLen) = intern("lingualibre")
        val (spkUrlOff, spkUrlLen) = intern("https://lingualibre.org")
        val (slugOff, slugLen) = intern("lingualibre")

        data class TermEntry(val key: String, val hash: ULong)

        val sortedTerms =
            terms
                .distinct()
                .map { TermEntry(it, VpackBucketKey.termKeyHash64(language, it)) }
                .sortedWith(compareBy<TermEntry> { it.hash }.thenBy { it.key })

        val termRecords = ByteArrayOutputStream()
        val clipRecords = ByteArrayOutputStream()
        val blobBytes = ByteArrayOutputStream()

        for ((idx, entry) in sortedTerms.withIndex()) {
            val (keyOff, keyLen) = intern(entry.key)
            val audioRelOff = blobBytes.size()
            blobBytes.write(audioBytes)

            val termBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            termBuf.putLong(entry.hash.toLong())
            termBuf.putInt(keyOff)
            termBuf.putShort(keyLen.toShort())
            termBuf.putShort(1)
            termBuf.putInt(idx)
            termBuf.putInt(0)
            termBuf.putShort(0)
            termBuf.putShort(VpackTerm.TERM_FLAG_SURFACE.toShort())
            termBuf.putInt(0)
            termRecords.write(termBuf.array())

            val clipBuf = ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
            clipBuf.putInt(audioRelOff)
            clipBuf.putInt(audioBytes.size)
            clipBuf.putInt(slugOff)
            clipBuf.putShort(0)
            clipBuf.putShort(320)
            clipBuf.putShort(10)
            clipBuf.putShort(300)
            clipBuf.putShort((-4096).toShort())
            clipBuf.putShort(160)
            clipBuf.put(slugLen.toByte())
            clipBuf.put(VpackClip.CLIP_FLAG_ANCHOR.toByte())
            val accentRaw = accent.toByteArray(Charsets.US_ASCII)
            val paddedAccent = ByteArray(6)
            accentRaw.copyInto(paddedAccent, 0, 0, minOf(6, accentRaw.size))
            clipBuf.put(paddedAccent)
            clipRecords.write(clipBuf.array())
        }

        val speakerBuf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
        speakerBuf.putInt(spkNameOff)
        speakerBuf.putInt(spkSrcOff)
        speakerBuf.putInt(spkUrlOff)
        speakerBuf.putShort(spkNameLen.toShort())
        speakerBuf.putShort(spkSrcLen.toShort())
        speakerBuf.putShort(spkUrlLen.toShort())
        speakerBuf.putShort(160)
        speakerBuf.put(VpackLicense.CC_BY_4_0.id.toByte())
        speakerBuf.put(1)
        speakerBuf.putShort(0)

        val termBytes = termRecords.toByteArray()
        val clipBytes = clipRecords.toByteArray()
        val spkBytes = speakerBuf.array()
        val strBytes = stringPool.toByteArray()
        val audioBlob = blobBytes.toByteArray()

        val termOff = VpackReader.HEADER_BYTES
        val clipOff = termOff + termBytes.size
        val speakerOff = clipOff + clipBytes.size
        val stringOff = speakerOff + spkBytes.size
        val blobOff = stringOff + strBytes.size
        val totalBytes = blobOff + audioBlob.size

        val full = ByteArray(totalBytes)
        val headerBuf = ByteBuffer.wrap(full, 0, 64).order(ByteOrder.LITTLE_ENDIAN)
        headerBuf.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        headerBuf.putShort(1)
        headerBuf.putShort(packKind.wireValue.toShort())
        val langRaw = language.toByteArray(Charsets.US_ASCII)
        val paddedLang = ByteArray(8)
        langRaw.copyInto(paddedLang, 0, 0, minOf(8, langRaw.size))
        headerBuf.put(paddedLang)
        headerBuf.putInt(1)
        headerBuf.putInt(sortedTerms.size)
        headerBuf.putInt(sortedTerms.size)
        headerBuf.putInt(1)
        headerBuf.putInt(termOff)
        headerBuf.putInt(clipOff)
        headerBuf.putInt(speakerOff)
        headerBuf.putInt(stringOff)
        headerBuf.putInt(blobOff)
        headerBuf.putInt(totalBytes)
        headerBuf.putInt(0)

        termBytes.copyInto(full, termOff)
        clipBytes.copyInto(full, clipOff)
        spkBytes.copyInto(full, speakerOff)
        strBytes.copyInto(full, stringOff)
        audioBlob.copyInto(full, blobOff)

        val src = ByteArraySource(full)
        var crc = src.updateCrc32c(0xFFFFFFFF.toInt(), 0, 60)
        crc = src.updateCrc32c(crc, 64, full.size - 64)
        val finalCrc = VpackCrc32c.finalize(crc).toInt()
        ByteBuffer.wrap(full, 60, 4).order(ByteOrder.LITTLE_ENDIAN).putInt(finalCrc)
        VpackReader.parse(full)
        return full
    }

    fun buildCatalogJson(
        language: String,
        coreBytes: ByteArray,
        bloomBytes: ByteArray?,
        numBuckets: Int = 64,
    ): ByteArray {
        val entry =
            JSONObject()
                .put("lang", language)
                .put("pack_rev", 1)
                .put(
                    "core_pack",
                    JSONObject()
                        .put("path", "v1/$language/$language-core-v1.vpack")
                        .put("bytes", coreBytes.size)
                        .put(
                            "sha256",
                            co.fallsoft.vipi.immersion.PronunciationCdnClient.sha256Hex(coreBytes),
                        )
                        .put("terms", 1)
                        .put("clips", 1)
                        .put("speakers", 1),
                )
                .put(
                    "buckets",
                    JSONObject()
                        .put("num_buckets", numBuckets)
                        .put("url_template", "v1/$language/b/{bucket_hex}.vpack"),
                )
        if (bloomBytes != null) {
            entry.put(
                "bloom",
                JSONObject()
                    .put("path", "v1/$language/bloom-v1.bin")
                    .put("bytes", bloomBytes.size)
                    .put(
                        "sha256",
                        co.fallsoft.vipi.immersion.PronunciationCdnClient.sha256Hex(bloomBytes),
                    ),
            )
        } else {
            entry.put("bloom", JSONObject.NULL)
        }
        return JSONObject()
            .put("schema_version", 1)
            .put("cdn_base_url", "https://voices.mambovipi.app")
            .put("languages", JSONArray().put(entry))
            .toString()
            .toByteArray(Charsets.UTF_8)
    }
}
