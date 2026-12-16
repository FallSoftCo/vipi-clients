package co.fallsoft.vipi.media

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.immersion.PhotoVisionCache
import co.fallsoft.vipi.immersion.PhotoVisionPackState
import co.fallsoft.vipi.immersion.PhotoVisionStore
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.CiphertextTransport
import co.fallsoft.vipi.transport.DeviceCredential
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real Pixel 6 hardware & loopback HTTP/1.1 integration test covering:
 * - AttachmentRepository photo prepare -> direct-upload (with 429 Retry-After retry!) -> download
 *   -> authenticated thumbnail decode -> authenticated original preview decode -> openLocal
 *   verified playback file -> LRU disk quota eviction -> verified temp file cleanup -> tamper
 *   rejection!
 * - PhotoVisionStore disk verification, state hydration, HTTPS-only OkHttpClient check, remove, and
 *   PhotoVisionCache global purge epoch invalidation on account wipe.
 */
@RunWith(AndroidJUnit4::class)
class AttachmentRepositoryLoopbackDeviceTest {
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class LoopbackBlobServer(
        private val blobs: ConcurrentHashMap<String, ByteArray>,
        private val directPutAttempts: AtomicInteger,
    ) : AutoCloseable {
        private val server = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        private val running = AtomicBoolean(true)
        private val pool = Executors.newCachedThreadPool()
        val baseUrl: String = "http://127.0.0.1:${server.localPort}"

        init {
            pool.execute {
                while (running.get()) {
                    val sock = runCatching { server.accept() }.getOrNull() ?: break
                    pool.execute { handle(sock) }
                }
            }
        }

        private fun readLine(input: BufferedInputStream): String? {
            val buf = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b == -1) return if (buf.size() == 0) null else buf.toString("ISO-8859-1")
                if (b == '\n'.code) {
                    val s = buf.toString("ISO-8859-1")
                    return if (s.endsWith("\r")) s.dropLast(1) else s
                }
                buf.write(b)
            }
        }

        private fun handle(sock: java.net.Socket) {
            sock.use { s ->
                s.soTimeout = 5_000
                val input = BufferedInputStream(s.getInputStream())
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                if (parts.size < 2) return
                val method = parts[0]
                val path = parts[1]
                var contentLength = 0
                while (true) {
                    val header = readLine(input) ?: break
                    if (header.isEmpty()) break
                    val idx = header.indexOf(':')
                    if (
                        idx > 0 &&
                            header.substring(0, idx).equals("Content-Length", ignoreCase = true)
                    ) {
                        contentLength = header.substring(idx + 1).trim().toIntOrNull() ?: 0
                    }
                }
                val reqBody = ByteArray(contentLength)
                var read = 0
                while (read < contentLength) {
                    val n = input.read(reqBody, read, contentLength - read)
                    if (n < 0) break
                    read += n
                }

                val out = s.getOutputStream()
                fun send(
                    status: Int,
                    reason: String,
                    headers: Map<String, String> = emptyMap(),
                    body: ByteArray = ByteArray(0),
                ) {
                    val sb = StringBuilder()
                    sb.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
                    sb.append("Content-Length: ").append(body.size).append("\r\n")
                    sb.append("Connection: close\r\n")
                    headers.forEach { (k, v) -> sb.append(k).append(": ").append(v).append("\r\n") }
                    sb.append("\r\n")
                    out.write(sb.toString().toByteArray(Charsets.ISO_8859_1))
                    if (body.isNotEmpty()) out.write(body)
                    out.flush()
                }

                when {
                    path.startsWith("/direct/") -> {
                        val blobId = path.removePrefix("/direct/")
                        if (method == "PUT") {
                            if (directPutAttempts.incrementAndGet() == 1) {
                                send(429, "Too Many Requests", mapOf("Retry-After" to "0"))
                            } else {
                                blobs[blobId] = reqBody
                                send(200, "OK")
                            }
                        } else {
                            val data = blobs[blobId]
                            if (data == null) send(404, "Not Found")
                            else send(200, "OK", body = data)
                        }
                    }
                    path.startsWith("/v1/media/") && path.endsWith("/ciphertext") -> {
                        val blobId = path.removePrefix("/v1/media/").removeSuffix("/ciphertext")
                        when (method) {
                            "PUT" -> {
                                blobs[blobId] = reqBody
                                send(200, "OK")
                            }
                            "GET" -> {
                                val data = blobs[blobId]
                                if (data == null) send(404, "Not Found")
                                else {
                                    val sha =
                                        java.security.MessageDigest.getInstance("SHA-256")
                                            .digest(data)
                                            .joinToString("") { "%02x".format(it) }
                                    send(
                                        200,
                                        "OK",
                                        mapOf("X-Ciphertext-SHA256" to sha),
                                        body = data,
                                    )
                                }
                            }
                            else -> send(405, "Method Not Allowed")
                        }
                    }
                    else -> send(404, "Not Found")
                }
            }
        }

        override fun close() {
            running.set(false)
            runCatching { server.close() }
            pool.shutdownNow()
        }
    }

    @Test
    fun attachmentRepositoryPrepareUploadRetryFetchDecodeAndQuotaEnforcementOnPixel6() =
        runBlocking {
            val account = UUID.randomUUID()
            val root =
                File(context.cacheDir, "att-repo-loop-${UUID.randomUUID()}").apply { mkdirs() }
            val isolated =
                object : ContextWrapper(context) {
                    override fun getNoBackupFilesDir() = File(root, "nobackup").apply { mkdirs() }

                    override fun getCacheDir() = File(root, "cache").apply { mkdirs() }

                    override fun getApplicationContext() = this
                }

            val blobs = ConcurrentHashMap<String, ByteArray>()
            val directPutAttempts = AtomicInteger(0)
            val server = LoopbackBlobServer(blobs, directPutAttempts)
            val baseUrl = server.baseUrl
            val device = DeviceCredential(UUID.randomUUID(), "loopback-media-secret")

            val uploadsMeta = ConcurrentHashMap<String, Pair<Long, String>>()
            val api =
                object : ChatTransport {
                    override suspend fun request(
                        method: String,
                        path: String,
                        body: JSONObject?,
                        device: DeviceCredential?,
                        query: Map<String, String>,
                    ): JSONObject {
                        if (path.endsWith("/complete")) {
                            val blobId =
                                path.removePrefix("/v1/media/uploads/").removeSuffix("/complete")
                            val (bytes, sha) = requireNotNull(uploadsMeta[blobId])
                            return JSONObject()
                                .put("id", blobId)
                                .put("ciphertext_bytes", bytes)
                                .put("ciphertext_sha256", sha)
                                .put("state", "ready")
                        }
                        val req = requireNotNull(body)
                        val blobId = req.getString("id")
                        val bytes = req.getLong("ciphertext_bytes")
                        val sha = req.getString("ciphertext_sha256")
                        uploadsMeta[blobId] = bytes to sha
                        val already = blobs.containsKey(blobId)
                        return JSONObject()
                            .put("id", blobId)
                            .put("ciphertext_bytes", bytes)
                            .put("ciphertext_sha256", sha)
                            .put("state", if (already) "ready" else "uploading")
                            .put("upload_url", "$baseUrl/direct/$blobId")
                            .put("upload_method", "PUT")
                    }
                }

            val bytesTransport =
                CiphertextTransport(
                    endpoint = baseUrl,
                    authorize = { "loopback-token" },
                )

            try {
                val sourceJpeg = File(root, "sunset-test.jpg")
                val bmp = Bitmap.createBitmap(320, 240, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.rgb(42, 128, 210))
                FileOutputStream(sourceJpeg).use { out ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
                }
                bmp.recycle()

                val senderRepo = AttachmentRepository(isolated, account)
                val manifest = senderRepo.prepare(Uri.fromFile(sourceJpeg), AttachmentKind.PHOTO)
                assertEquals(AttachmentKind.PHOTO, manifest.kind)
                assertEquals(320, manifest.width)
                assertEquals(240, manifest.height)
                assertNotNull(manifest.thumbnail)

                // 1. Local thumbnail, preview, and verified playback file all decode cleanly!
                val localThumb = senderRepo.localPhotoThumbnail(manifest)
                assertNotNull(localThumb)
                assertTrue(localThumb!!.width in 1..256)
                localThumb.recycle()

                val localPreview = senderRepo.localPhotoPreview(manifest, maxDimension = 200)
                assertNotNull(localPreview)
                assertTrue(localPreview!!.width <= 200 && localPreview.height <= 200)
                localPreview.recycle()

                val localFile = senderRepo.openLocal(manifest)
                assertTrue(
                    localFile.isFile && localFile.length() == manifest.original.plaintextBytes
                )
                senderRepo.cleanupVerifiedTempFiles()
                assertFalse("Verified temp file must be purged by cleanup", localFile.exists())

                // 2. ensureUploaded exercises direct upload + 429 Retry-After retry + idempotent
                // second call!
                senderRepo.ensureUploaded(manifest, api, bytesTransport, device)
                assertTrue(
                    "Expected at least 3 direct PUT attempts (1 retry + 2 parts)",
                    directPutAttempts.get() >= 3,
                )
                assertTrue(blobs.containsKey(manifest.original.blobId.toString()))
                assertTrue(blobs.containsKey(manifest.thumbnail!!.blobId.toString()))

                val beforeSecond = directPutAttempts.get()
                senderRepo.ensureUploaded(manifest, api, bytesTransport, device)
                assertEquals(beforeSecond, directPutAttempts.get())

                // 3. Fresh recipient repository fetches ciphertext over loopback HTTP, verifies
                // AES-GCM + SHA-256,
                // and decodes both thumbnail and original preview!
                val recipientId = UUID.randomUUID()
                val recipientRepo = AttachmentRepository(isolated, recipientId)
                val fetchedThumb =
                    recipientRepo.fetchPhotoThumbnail(manifest, bytesTransport, device)
                assertNotNull(fetchedThumb)
                assertTrue(fetchedThumb!!.width in 1..256)
                fetchedThumb.recycle()

                val viewed = recipientRepo.viewPhoto(manifest, bytesTransport, device)
                assertTrue(viewed.width > 0 && viewed.height > 0)
                viewed.recycle()

                val downloaded =
                    recipientRepo.open(
                        manifest,
                        thumbnail = false,
                        bytes = bytesTransport,
                        device = device,
                    )
                assertTrue(downloaded.isFile)
                // C-P0-1: prepare() re-encodes photos to strip EXIF/GPS/XMP before sealing, so
                // verify recipient's decrypted bytes match the sender's sealed plaintext and
                // decode to the exact 320x240 image!
                val senderSealedPlaintext = senderRepo.openLocal(manifest).readBytes()
                assertArrayEquals(senderSealedPlaintext, downloaded.readBytes())
                val decodedDown = android.graphics.BitmapFactory.decodeFile(downloaded.absolutePath)
                assertNotNull(decodedDown)
                assertEquals(320, decodedDown!!.width)
                assertEquals(240, decodedDown.height)
                decodedDown.recycle()
                recipientRepo.discardCached(manifest)
                assertFalse(recipientRepo.ciphertext(manifest.original).exists())

                // 4. Tampered server blob fails closed without publishing plaintext!
                val tamperedKey = manifest.original.blobId.toString()
                val corrupted = blobs[tamperedKey]!!.copyOf()
                corrupted[corrupted.size / 2] =
                    (corrupted[corrupted.size / 2].toInt() xor 0xFF).toByte()
                blobs[tamperedKey] = corrupted
                val failed = runCatching {
                    recipientRepo.open(
                        manifest,
                        thumbnail = false,
                        bytes = bytesTransport,
                        device = device,
                    )
                }
                    .isFailure
                assertTrue("Tampered ciphertext blob MUST fail closed", failed)

                // 5. Preview repository adopt -> durable repository triggers quota enforcement
                // cleanly
                val previewRepo = AttachmentRepository(isolated, account, preview = true)
                val staged = previewRepo.prepare(Uri.fromFile(sourceJpeg), AttachmentKind.PHOTO)
                val cappedRepo = AttachmentRepository(isolated, account, maxDiskCacheBytes = 1024L)
                var enqueued = false
                cappedRepo.adopt(previewRepo, staged) { commit ->
                    enqueued = true
                    commit()
                }
                assertTrue(enqueued)
                assertTrue(cappedRepo.ciphertext(staged.original).isFile)
                senderRepo.discard(manifest)
            } finally {
                server.close()
                root.deleteRecursively()
            }
        }

    @Test
    fun photoVisionStoreVerificationStateAndCacheGlobalPurgeOnPixel6() = runBlocking {
        val root = File(context.cacheDir, "vision-store-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = File(root, "nobackup").apply { mkdirs() }

                override fun getApplicationContext() = this
            }
        try {
            assertFalse(PhotoVisionStore.isInstalled(isolated))
            assertNull(PhotoVisionStore.installedFiles(isolated))
            PhotoVisionStore.remove(isolated)
            PhotoVisionStore.refreshInstalledState(isolated)
            assertEquals(PhotoVisionPackState.Idle, PhotoVisionStore.currentState(isolated))

            val packDir =
                File(isolated.noBackupFilesDir, "vision/${PhotoVisionStore.PACK_ID}").apply {
                    mkdirs()
                }
            File(packDir, "dfine_s_obj365_fp16.onnx").writeBytes(ByteArray(32))
            File(packDir, "siglip2_base_patch32_256_q4f16.onnx").writeBytes(ByteArray(32))
            File(packDir, "verified.sha256").writeText("wrong-digest")
            assertNull(
                "Size/digest mismatch must not pass installedFiles()",
                PhotoVisionStore.installedFiles(isolated),
            )

            val client = PhotoVisionStore.buildHttpClient()
            assertTrue(client.networkInterceptors.isNotEmpty())
            assertFalse(client.followSslRedirects)

            PhotoVisionStore.cancelDownload()
            PhotoVisionStore.remove(isolated)
            assertFalse(packDir.exists())

            val epochBefore = PhotoVisionCache.currentDeletionToken()
            PhotoVisionCache.bumpGlobalPurgeEpoch()
            assertTrue(PhotoVisionCache.currentDeletionToken() > epochBefore)
        } finally {
            root.deleteRecursively()
        }
    }
}
