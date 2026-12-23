package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.VpackCrc32c
import co.fallsoft.vipi.pronunciation.VpackLicense
import co.fallsoft.vipi.pronunciation.VpackPackKind
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** End-to-end loopback HTTP & disjoint storage tests for [StudioVoiceStore]. */
class StudioVoiceStoreUnitTest {
    @Test
    fun studioClientFetchesCatalogEnforcesCrossIsolationAndStoresDisjointly() = runBlocking {
        val coreBytes = buildStudioVpack("es", VpackPackKind.CORE, "hola", 1)
        val coreSha = sha256Hex(coreBytes)
        val catalogJson =
            """
            {
              "schema_version": 1,
              "pack_kind": "studio_tts",
              "vpack_version": 2,
              "source_id": "gemini_3_8_flash_tts",
              "license_id": 7,
              "cdn_base_url": "http://127.0.0.1:PORT",
              "languages": [
                {
                  "lang": "es",
                  "pack_rev": 1,
                  "core_pack": {
                    "path": "studio-v1/es/es-core-v1-${coreSha.take(8)}.vpack",
                    "bytes": ${coreBytes.size},
                    "sha256": "$coreSha",
                    "terms": 1,
                    "clips": 1,
                    "speakers": 1
                  },
                  "buckets": {
                    "num_buckets": 64,
                    "url_template": "studio-v1/es/b/{bucket_hex}.vpack"
                  }
                }
              ]
            }
            """
                .trimIndent()

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val port = server.address.port
        val catalogBytes = catalogJson.replace("PORT", port.toString()).toByteArray(Charsets.UTF_8)
        val corePath = "/studio-v1/es/es-core-v1-${coreSha.take(8)}.vpack"
        server.createContext("/studio-v1/catalog-v1.json") { ex ->
            ex.sendResponseHeaders(200, catalogBytes.size.toLong())
            ex.responseBody.use { it.write(catalogBytes) }
        }
        server.createContext(corePath) { ex ->
            ex.sendResponseHeaders(200, coreBytes.size.toLong())
            ex.responseBody.use { it.write(coreBytes) }
        }
        server.start()

        val tempRoot = Files.createTempDirectory("vipi-studio-test").toFile()
        try {
            val noBackup = File(tempRoot, "noBackup").apply { mkdirs() }
            val cache = File(tempRoot, "cache").apply { mkdirs() }
            val baseUrl = "http://127.0.0.1:$port"

            val studioClient =
                PronunciationCdnClient.studio(baseUrl = baseUrl, allowCleartextLoopback = true)
            val humanClientOnStudioPath =
                PronunciationCdnClient(
                    baseUrl = baseUrl,
                    allowCleartextLoopback = true,
                    catalogPath = "studio-v1/catalog-v1.json",
                    allowStudio = false,
                )

            // Human client MUST refuse a Studio Voice catalog even when pointed at its URL.
            try {
                humanClientOnStudioPath.fetchCatalog()
                fail("Expected human client to refuse studio_tts catalog")
            } catch (_: Exception) {
                // Expected refusal
            }

            val store =
                StudioVoiceStore.create(
                    noBackupFilesDir = noBackup,
                    cacheDir = cache,
                    cdnClient = studioClient,
                )
            val manifest = store.getCatalog(forceRefresh = true)
            assertTrue(manifest.isStudioCatalog)
            val entry = manifest.entry("es")!!
            val targetFile = store.corePackFile("es")
            assertTrue(targetFile.path.contains(StudioVoiceStore.CORE_DIR_NAME))
            assertFalse(targetFile.path.contains("/${PronunciationStoreInstance.CORE_DIR_NAME}/"))

            val reader =
                studioClient.downloadVerifiedCorePack(
                    language = "es",
                    spec = entry.corePack,
                    targetFile = targetFile,
                )
            assertTrue(reader.isStudioPack)
            val hit = reader.lookup("hola")
            assertNotNull(hit)
            assertEquals(VpackLicense.STUDIO_VOICE, reader.speakerFor(hit!!.clips.first()).license)

            store.clearAll()
            assertFalse(targetFile.exists())
        } finally {
            server.stop(0)
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun labelsAlwaysIdentifyStudioVoiceHonestly() {
        assertEquals("Studio Voice", StudioVoiceLabel.format())
        assertEquals("Studio Voice", StudioVoiceLabel.format(accent = "es"))
        assertEquals("Studio Voice · es-ES", StudioVoiceLabel.format(accent = "es-ES"))
        assertEquals("Studio Voice · Slow", StudioVoiceLabel.format(slow = true))
        assertEquals(
            "Studio Voice · Slow · en-GB",
            StudioVoiceLabel.format(accent = "en-GB", slow = true),
        )
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun buildStudioVpack(
        lang: String,
        kind: VpackPackKind,
        word: String,
        voiceCount: Int,
    ): ByteArray {
        val pool = ArrayList<Byte>()
        fun intern(s: String): Pair<Int, Int> {
            val bytes = s.toByteArray(Charsets.UTF_8)
            val off = pool.size
            bytes.forEach { pool.add(it) }
            pool.add(0)
            return off to bytes.size
        }
        val audio = byteArrayOf(0x4F, 0x67, 0x67, 0x53, 0x00, 0x02, 0x07, 0x08)
        val src = intern("gemini_3_8_flash_tts")
        val url = intern("https://ai.google.dev/gemini-api/docs/speech-generation")
        val spkBuf = ByteBuffer.allocate(voiceCount * 24).order(ByteOrder.LITTLE_ENDIAN)
        val clpBuf = ByteBuffer.allocate(voiceCount * 32).order(ByteOrder.LITTLE_ENDIAN)
        val blob = ArrayList<Byte>()
        repeat(voiceCount) { i ->
            val nm = intern("es-419-advisor-${i + 1}")
            spkBuf.putInt(nm.first).putInt(src.first).putInt(url.first)
            spkBuf
                .putShort(nm.second.toShort())
                .putShort(src.second.toShort())
                .putShort(url.second.toShort())
            spkBuf.putShort(200.toShort()).put(7.toByte()).put(2.toByte()).putShort(0)
            val sl = intern("v${i + 1}")
            val rel = blob.size
            audio.forEach { blob.add(it) }
            clpBuf.putInt(rel).putInt(audio.size).putInt(sl.first)
            clpBuf
                .putShort(i.toShort())
                .putShort(500.toShort())
                .putShort(70.toShort())
                .putShort(430.toShort())
            clpBuf
                .putShort((-4891).toShort())
                .putShort(200.toShort())
                .put(sl.second.toByte())
                .put(1.toByte())
            clpBuf.put("es-419".toByteArray(Charsets.US_ASCII).copyOf(6))
        }
        val ks = intern(word)
        val ms = intern("$word\u001f\u001f$word")
        val hash =
            MessageDigest.getInstance("SHA-256")
                .digest("$lang:$word".toByteArray(Charsets.UTF_8))
                .let { ByteBuffer.wrap(it, 0, 8).order(ByteOrder.BIG_ENDIAN).long }
        val trmBuf =
            ByteBuffer.allocate(32)
                .order(ByteOrder.LITTLE_ENDIAN)
                .putLong(hash)
                .putInt(ks.first)
                .putShort(ks.second.toShort())
                .putShort(voiceCount.toShort())
                .putInt(0)
                .putInt(ms.first)
                .putShort(ms.second.toShort())
                .putShort(0)
                .putInt(0)
        val strBytes = pool.toByteArray()
        val pad = (4 - (strBytes.size and 3)) and 3
        val termOff = 64
        val clipOff = termOff + 32
        val spkOff = clipOff + voiceCount * 32
        val strOff = spkOff + voiceCount * 24
        val blobOff = strOff + strBytes.size + pad
        val blobBytes = blob.toByteArray()
        val total = blobOff + blobBytes.size
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.put(byteArrayOf(0x56, 0x50, 0x4B, 0x31, 0x0D, 0x0A, 0x1A, 0x0A))
        out.putShort(2.toShort()).putShort(kind.wireValue.toShort())
        out.put(lang.toByteArray(Charsets.US_ASCII).copyOf(8))
        out.putInt(1).putInt(1).putInt(voiceCount).putInt(voiceCount)
        out.putInt(termOff)
            .putInt(clipOff)
            .putInt(spkOff)
            .putInt(strOff)
            .putInt(blobOff)
            .putInt(total)
            .putInt(0)
        out.put(trmBuf.array()).put(clpBuf.array()).put(spkBuf.array()).put(strBytes)
        repeat(pad) { out.put(0) }
        out.put(blobBytes)
        val arr = out.array()
        var crc = VpackCrc32c.update(0xFFFFFFFF.toInt(), arr, 0, 60)
        crc = VpackCrc32c.update(crc, arr, 64, arr.size - 64)
        ByteBuffer.wrap(arr, 60, 4)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(VpackCrc32c.finalize(crc).toInt())
        return arr
    }
}
