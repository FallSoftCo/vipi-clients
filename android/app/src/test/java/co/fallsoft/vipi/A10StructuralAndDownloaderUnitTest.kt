package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.lifecycle.SavedStateHandle
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.SessionKeepAliveWorker
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.RetryAfterHeader
import co.fallsoft.vipi.transport.VerifiedFileDownloader
import co.fallsoft.vipi.transport.VipiHttpClients
import com.sun.net.httpserver.HttpServer
import java.io.EOFException
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.ProtocolException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.net.ssl.SSLException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class A10StructuralAndDownloaderUnitTest {
    private fun startServer(configure: (HttpServer) -> Unit): HttpServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool()
        configure(server)
        server.start()
        return server
    }

    private fun baseUrl(server: HttpServer): String = "http://127.0.0.1:${server.address.port}"

    private inline fun withTempDir(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("vipi-a10-test").toFile()
        try {
            block(dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    private class MemoryKeyProvider : PrivateRecordKeyProvider {
        private val keys = mutableMapOf<String, SecretKey>()

        override fun getKey(alias: String): SecretKey? = keys[alias]

        override fun generateKey(alias: String): SecretKey =
            KeyGenerator.getInstance("AES")
                .apply { init(256) }
                .generateKey()
                .also {
                    keys[alias] = it
                }

        override fun deleteKey(alias: String) {
            keys.remove(alias)
        }
    }

    private class DiskStorage(private val onWrite: () -> Unit = {}) : PrivateRecordStorage {
        override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

        override fun writeAtomic(baseFile: File, bytes: ByteArray, syncDirectory: () -> Unit) {
            onWrite()
            val tmp = File(baseFile.parentFile, "${baseFile.name}.new")
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            if (baseFile.exists()) baseFile.delete()
            check(tmp.renameTo(baseFile)) { "rename failed" }
            syncDirectory()
        }

        override fun syncDirectory(directory: File) = Unit
    }

    @Test
    fun verifiedFileDownloaderExactSha256PassAndTempLifecycle() = runBlocking {
        val payload = "vipi-verified-payload-".repeat(2048).toByteArray()
        val expectedSha = VerifiedFileDownloader.sha256Hex(payload)
        val server = startServer { s ->
            s.createContext("/pack.bin") { ex ->
                ex.sendResponseHeaders(200, payload.size.toLong())
                ex.responseBody.use { it.write(payload) }
            }
        }
        try {
            withTempDir { dir ->
                val target = File(dir, "pack.bin")
                val observedTemps = mutableListOf<File?>()
                val progress = mutableListOf<Long>()
                val downloader =
                    VerifiedFileDownloader(
                        client =
                            VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                        allowLoopbackHttp = true,
                        redirectPolicy = VerifiedFileDownloader.RedirectPolicy.RefuseAll,
                    )
                downloader.downloadFile(
                    url = "${baseUrl(server)}/pack.bin",
                    target = target,
                    options =
                        VerifiedFileDownloader.RequestOptions(
                            maxBytes = payload.size.toLong(),
                            expectedBytes = payload.size.toLong(),
                            expectedSha256 = expectedSha,
                            onProgress = { progress += it },
                        ),
                    onTempFile = { observedTemps += it },
                )
                assertArrayEquals(payload, target.readBytes())
                assertTrue(progress.isNotEmpty())
                assertEquals(payload.size.toLong(), progress.last())
                assertEquals(2, observedTemps.size)
                assertNotNull(observedTemps[0])
                assertNull(observedTemps[1])
                assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".partial") })
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun verifiedFileDownloaderSha256MismatchCleansTempAndPreservesExistingTarget() = runBlocking {
        val original = "existing-good-bytes".toByteArray()
        val corrupt = "corrupted-download-bytes".toByteArray()
        val wrongSha = "0".repeat(64)
        val server = startServer { s ->
            s.createContext("/bad.bin") { ex ->
                ex.sendResponseHeaders(200, corrupt.size.toLong())
                ex.responseBody.use { it.write(corrupt) }
            }
        }
        try {
            withTempDir { dir ->
                val target = File(dir, "model.bin").apply { writeBytes(original) }
                val downloader =
                    VerifiedFileDownloader(
                        client =
                            VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                        allowLoopbackHttp = true,
                    )
                try {
                    downloader.downloadFile(
                        url = "${baseUrl(server)}/bad.bin",
                        target = target,
                        options =
                            VerifiedFileDownloader.RequestOptions(
                                maxBytes = 1024L,
                                expectedBytes = corrupt.size.toLong(),
                                expectedSha256 = wrongSha,
                            ),
                    )
                    fail("Expected ChecksumMismatchException")
                } catch (_: VerifiedFileDownloader.ChecksumMismatchException) {
                    // expected
                }
                assertArrayEquals(original, target.readBytes())
                assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".partial") })
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun verifiedFileDownloaderRedirectPoliciesEnforceOriginAndCapAndRefusal() = runBlocking {
        val body = "redirect-ok".toByteArray()
        val hitServerB = AtomicBoolean(false)
        val serverB = startServer { s ->
            s.createContext("/final") { ex ->
                hitServerB.set(true)
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
        }
        val serverA = startServer { s ->
            s.createContext("/same") { ex ->
                ex.responseHeaders.add("Location", "/final")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            s.createContext("/final") { ex ->
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
            s.createContext("/to-b") { ex ->
                ex.responseHeaders.add("Location", "${baseUrl(serverB)}/final")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            s.createContext("/hop1") { ex ->
                ex.responseHeaders.add("Location", "/hop2")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            s.createContext("/hop2") { ex ->
                ex.responseHeaders.add("Location", "/hop3")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            s.createContext("/hop3") { ex ->
                ex.responseHeaders.add("Location", "/final")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
        }
        try {
            val client = VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true)
            val refuse =
                VerifiedFileDownloader(
                    client,
                    allowLoopbackHttp = true,
                    redirectPolicy = VerifiedFileDownloader.RedirectPolicy.RefuseAll,
                )
            try {
                refuse.fetchBytes(
                    "${baseUrl(serverA)}/same",
                    VerifiedFileDownloader.RequestOptions(maxBytes = 1024),
                )
                fail("RefuseAll must reject redirect")
            } catch (_: VerifiedFileDownloader.InsecureRedirectException) {
                // expected
            }

            val sameOrigin =
                VerifiedFileDownloader(
                    client,
                    allowLoopbackHttp = true,
                    redirectPolicy =
                        VerifiedFileDownloader.RedirectPolicy.SameOrigin(maxRedirects = 2),
                )
            assertArrayEquals(
                body,
                sameOrigin.fetchBytes(
                    "${baseUrl(serverA)}/same",
                    VerifiedFileDownloader.RequestOptions(maxBytes = 1024),
                ),
            )
            try {
                sameOrigin.fetchBytes(
                    "${baseUrl(serverA)}/to-b",
                    VerifiedFileDownloader.RequestOptions(maxBytes = 1024),
                )
                fail("SameOrigin must reject cross-origin redirect")
            } catch (_: VerifiedFileDownloader.InsecureRedirectException) {
                // expected
            }
            assertFalse("Server B must never be contacted", hitServerB.get())

            try {
                sameOrigin.fetchBytes(
                    "${baseUrl(serverA)}/hop1",
                    VerifiedFileDownloader.RequestOptions(maxBytes = 1024),
                )
                fail("Redirect cap must reject 3rd redirect")
            } catch (_: VerifiedFileDownloader.InsecureRedirectException) {
                // expected
            }
        } finally {
            serverA.stop(0)
            serverB.stop(0)
        }
    }

    @Test
    fun verifiedFileDownloaderHttpsOnlyStripsSensitiveHeadersOnCrossOriginRedirect() = runBlocking {
        val body = "cdn-payload".toByteArray()
        val seenOriginHeaders = AtomicReference<Map<String, String>>(emptyMap())
        val seenCdnHeaders = AtomicReference<Map<String, String>>(emptyMap())
        val cdn = startServer { s ->
            s.createContext("/asset") { ex ->
                seenCdnHeaders.set(
                    ex.requestHeaders.entries.associate { (k, v) ->
                        k.lowercase() to v.joinToString(",")
                    }
                )
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
        }
        val origin = startServer { s ->
            s.createContext("/redirect") { ex ->
                seenOriginHeaders.set(
                    ex.requestHeaders.entries.associate { (k, v) ->
                        k.lowercase() to v.joinToString(",")
                    }
                )
                ex.responseHeaders.add("Location", "${baseUrl(cdn)}/asset")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
        }
        try {
            val downloader =
                VerifiedFileDownloader(
                    client =
                        VipiHttpClients.modelDownloadClient(enforceHttpsNetworkInterceptor = false),
                    allowLoopbackHttp = true,
                    redirectPolicy =
                        VerifiedFileDownloader.RedirectPolicy.HttpsOnly(
                            allowedHosts = setOf("127.0.0.1"),
                            maxRedirects = 3,
                        ),
                )
            val result =
                downloader.fetchBytes(
                    url = "${baseUrl(origin)}/redirect",
                    options =
                        VerifiedFileDownloader.RequestOptions(
                            maxBytes = 1024,
                            stripIdentityHeaders = false,
                            headers =
                                mapOf(
                                    "Authorization" to "Bearer secret",
                                    "Cookie" to "sid=secret",
                                    "Proxy-Authorization" to "Basic secret",
                                    "X-Vipi-Device" to "dev-123",
                                    "X-Custom-Safe" to "keep-me",
                                ),
                        ),
                )
            assertArrayEquals(body, result)
            assertEquals("Bearer secret", seenOriginHeaders.get()["authorization"])
            assertEquals("dev-123", seenOriginHeaders.get()["x-vipi-device"])
            val cdnHeaders = seenCdnHeaders.get()
            assertNull(cdnHeaders["authorization"])
            assertNull(cdnHeaders["cookie"])
            assertNull(cdnHeaders["proxy-authorization"])
            assertNull(cdnHeaders["x-vipi-device"])
            assertEquals("keep-me", cdnHeaders["x-custom-safe"])
        } finally {
            origin.stop(0)
            cdn.stop(0)
        }
    }

    @Test
    fun verifiedFileDownloaderByteCapAndRetryAndCancellationEnforced() = runBlocking {
        val attempts503 = AtomicInteger(0)
        val attempts404 = AtomicInteger(0)
        val trickleStarted = CountDownLatch(1)
        val goodBody = "retried-ok".toByteArray()
        val server = startServer { s ->
            s.createContext("/flaky") { ex ->
                if (attempts503.incrementAndGet() == 1) {
                    ex.responseHeaders.add("Retry-After", "0")
                    ex.sendResponseHeaders(503, -1)
                    ex.close()
                } else {
                    ex.sendResponseHeaders(200, goodBody.size.toLong())
                    ex.responseBody.use { it.write(goodBody) }
                }
            }
            s.createContext("/missing") { ex ->
                attempts404.incrementAndGet()
                ex.sendResponseHeaders(404, -1)
                ex.close()
            }
            s.createContext("/big") { ex ->
                ex.sendResponseHeaders(200, 0) // chunked, no Content-Length
                ex.responseBody.use { out ->
                    out.write(ByteArray(4096))
                    out.flush()
                }
            }
            s.createContext("/slow") { ex ->
                ex.sendResponseHeaders(200, 0)
                ex.responseBody.use { out ->
                    out.write(ByteArray(256))
                    out.flush()
                    trickleStarted.countDown()
                    Thread.sleep(10_000)
                }
            }
        }
        try {
            withTempDir { dir ->
                val downloader =
                    VerifiedFileDownloader(
                        client =
                            VipiHttpClients.pronunciationCdnClient(allowCleartextLoopback = true),
                        allowLoopbackHttp = true,
                    )
                val retryTarget = File(dir, "retry.bin")
                downloader.downloadFile(
                    "${baseUrl(server)}/flaky",
                    retryTarget,
                    VerifiedFileDownloader.RequestOptions(
                        maxBytes = 1024,
                        expectedSha256 = VerifiedFileDownloader.sha256Hex(goodBody),
                        retry =
                            VerifiedFileDownloader.RetryPolicy(maxRetries = 2, baseDelayMs = 10),
                    ),
                )
                assertEquals(2, attempts503.get())
                assertArrayEquals(goodBody, retryTarget.readBytes())

                try {
                    downloader.fetchBytes(
                        "${baseUrl(server)}/missing",
                        VerifiedFileDownloader.RequestOptions(
                            maxBytes = 1024,
                            retry =
                                VerifiedFileDownloader.RetryPolicy(
                                    maxRetries = 2,
                                    baseDelayMs = 10,
                                ),
                        ),
                    )
                    fail("Expected 404")
                } catch (e: VerifiedFileDownloader.HttpStatusException) {
                    assertEquals(404, e.code)
                }
                assertEquals(1, attempts404.get())

                val bigTarget = File(dir, "big.bin")
                try {
                    downloader.downloadFile(
                        "${baseUrl(server)}/big",
                        bigTarget,
                        VerifiedFileDownloader.RequestOptions(maxBytes = 128),
                    )
                    fail("Expected SizeExceededException")
                } catch (_: VerifiedFileDownloader.SizeExceededException) {
                    // expected
                }
                assertFalse(bigTarget.exists())

                val slowTarget = File(dir, "slow.bin")
                val firstChunkReceived = CountDownLatch(1)
                val job =
                    launch(Dispatchers.IO) {
                        downloader.downloadFile(
                            "${baseUrl(server)}/slow",
                            slowTarget,
                            VerifiedFileDownloader.RequestOptions(
                                maxBytes = 65_536,
                                retry =
                                    VerifiedFileDownloader.RetryPolicy(
                                        maxRetries = 2,
                                        baseDelayMs = 10,
                                    ),
                                onProgress = { firstChunkReceived.countDown() },
                            ),
                        )
                    }
                assertTrue(trickleStarted.await(5, TimeUnit.SECONDS))
                assertTrue(firstChunkReceived.await(5, TimeUnit.SECONDS))
                var caughtCancel = false
                job.invokeOnCompletion { cause -> caughtCancel = cause is CancellationException }
                job.cancel()
                job.join()
                assertTrue("CancellationException must propagate", caughtCancel)
                assertFalse(slowTarget.exists())
                assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".partial") })
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun verifiedFileDownloaderUrlAndTransientAllowlistValidation() = runBlocking {
        val downloader = VerifiedFileDownloader(VipiHttpClients.pronunciationCdnClient())
        for (bad in
            listOf(
                "http://example.com/a.bin",
                "https://user:pass@example.com/a.bin",
                "ftp://example.com/a.bin",
                "not-a-url",
            )) {
            try {
                downloader.fetchBytes(bad, VerifiedFileDownloader.RequestOptions(maxBytes = 100))
                fail("Should reject $bad")
            } catch (_: VerifiedFileDownloader.InsecureUrlException) {
                // expected
            }
        }
        try {
            downloader.fetchBytes(
                "https://example.com/a.bin",
                VerifiedFileDownloader.RequestOptions(maxBytes = -1L),
            )
            fail("Negative maxBytes must fail")
        } catch (_: VerifiedFileDownloader.SizeExceededException) {
            // expected
        }
        assertTrue(VerifiedFileDownloader.isTransient(SocketTimeoutException()))
        assertTrue(VerifiedFileDownloader.isTransient(ConnectException()))
        assertTrue(VerifiedFileDownloader.isTransient(UnknownHostException()))
        assertTrue(VerifiedFileDownloader.isTransient(EOFException()))
        assertTrue(
            VerifiedFileDownloader.isTransient(VerifiedFileDownloader.HttpStatusException(429))
        )
        assertTrue(
            VerifiedFileDownloader.isTransient(VerifiedFileDownloader.HttpStatusException(503))
        )
        assertFalse(
            VerifiedFileDownloader.isTransient(VerifiedFileDownloader.HttpStatusException(404))
        )
        assertFalse(VerifiedFileDownloader.isTransient(SSLException("tls")))
        assertFalse(VerifiedFileDownloader.isTransient(ProtocolException("proto")))
        assertFalse(VerifiedFileDownloader.isTransient(FileNotFoundException("fnf")))
        assertFalse(
            VerifiedFileDownloader.isTransient(VerifiedFileDownloader.ChecksumMismatchException())
        )
        assertFalse(
            VerifiedFileDownloader.isTransient(VerifiedFileDownloader.SizeExceededException(2, 1))
        )
        assertFalse(VerifiedFileDownloader.isTransient(IOException("Canceled")))
    }

    @Test
    fun privateRecordsDefersDirResolutionAndMkdirsAndSharesCanonicalLockAcrossSymlinks() =
        runBlocking {
            withTempDir { root ->
                val providerCalls = AtomicInteger(0)
                val targetDir = File(root, "nested/private-records")
                val records =
                    PrivateRecords(
                        directoryProvider = {
                            providerCalls.incrementAndGet()
                            targetDir
                        },
                        keyProvider = MemoryKeyProvider(),
                        storage = DiskStorage(),
                    )
                val auth = Authentication(null, records, deferInitialSessionRead = true)
                assertEquals("Constructor must not resolve directory", 0, providerCalls.get())
                assertFalse("Constructor must not create directory", targetDir.exists())
                assertNull(auth.userID)

                assertNull(records.read("session"))
                assertFalse("read() must not mkdirs() when missing", targetDir.exists())
                records.remove("session")
                assertFalse(
                    "remove() must not throw ENOENT or mkdirs() when missing",
                    targetDir.exists(),
                )

                records.write("session", JSONObject().put("userID", "user-lazy-1"))
                assertTrue(targetDir.isDirectory)
                assertEquals("user-lazy-1", records.read("session")?.getString("userID"))

                val symlink = File(root, "records-link")
                Files.createSymbolicLink(symlink.toPath(), targetDir.toPath())
                val sharedKey =
                    MemoryKeyProvider().apply { generateKey("co.fallsoft.vipi.private.v1") }
                val inFlight = AtomicInteger(0)
                val maxInFlight = AtomicInteger(0)
                val observedWrites = AtomicInteger(0)
                val trackingStorage = DiskStorage {
                    val active = inFlight.incrementAndGet()
                    try {
                        maxInFlight.accumulateAndGet(active, Math::max)
                        observedWrites.incrementAndGet()
                        Thread.sleep(5)
                    } finally {
                        inFlight.decrementAndGet()
                    }
                }
                val recReal = PrivateRecords(targetDir, sharedKey, trackingStorage)
                val recLink = PrivateRecords(symlink, sharedKey, trackingStorage)
                val recDotDot =
                    PrivateRecords(
                        File(root, "nested/../nested/private-records"),
                        sharedKey,
                        trackingStorage,
                    )
                assertEquals(recReal.storeKey, recLink.storeKey)
                assertEquals(recReal.storeKey, recDotDot.storeKey)

                // Concurrent writes across real path and symlink must serialize under one lock.
                coroutineScope {
                    (0 until 16)
                        .map { idx ->
                            async(Dispatchers.IO) {
                                val store = if (idx % 2 == 0) recReal else recLink
                                store.write("shared-record", JSONObject().put("seq", idx))
                            }
                        }
                        .awaitAll()
                }
                assertEquals(16, observedWrites.get())
                assertEquals(
                    "Symlink and real path must share one mutual-exclusion lock",
                    1,
                    maxInFlight.get(),
                )
            }
        }

    @Test
    fun verifiedFileDownloaderRound2RedirectsHeaderNonReattachmentAndBeforeCommitAndRetryAfter() =
        runBlocking {
            val payload = "verified-r2".toByteArray()
            val expectedSha = VerifiedFileDownloader.sha256Hex(payload)
            val seenBackOnA = AtomicReference<Map<String, String>>(emptyMap())
            lateinit var serverB: HttpServer
            val serverA = startServer { s ->
                s.createContext("/start") { ex ->
                    ex.responseHeaders.add("Location", "${baseUrl(serverB)}/bounce")
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                }
                s.createContext("/final") { ex ->
                    seenBackOnA.set(
                        ex.requestHeaders.entries.associate { (k, v) ->
                            k.lowercase() to v.joinToString(",")
                        }
                    )
                    ex.sendResponseHeaders(200, payload.size.toLong())
                    ex.responseBody.use { it.write(payload) }
                }
                s.createContext("/direct") { ex ->
                    seenBackOnA.set(
                        ex.requestHeaders.entries.associate { (k, v) ->
                            k.lowercase() to v.joinToString(",")
                        }
                    )
                    ex.sendResponseHeaders(200, payload.size.toLong())
                    ex.responseBody.use { it.write(payload) }
                }
                s.createContext("/loop1") { ex ->
                    ex.responseHeaders.add("Location", "${baseUrl(serverB)}/loop2")
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                }
            }
            serverB = startServer { s ->
                s.createContext("/bounce") { ex ->
                    ex.responseHeaders.add("Location", "${baseUrl(serverA)}/final")
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                }
                s.createContext("/loop2") { ex ->
                    ex.responseHeaders.add("Location", "${baseUrl(serverA)}/final")
                    ex.sendResponseHeaders(302, -1)
                    ex.close()
                }
            }
            try {
                withTempDir { dir ->
                    val client =
                        VipiHttpClients.modelDownloadClient(enforceHttpsNetworkInterceptor = false)
                    // 1. HttpsOnly allowedHosts rejects disallowed host (localhost vs 127.0.0.1).
                    val hostFiltered =
                        VerifiedFileDownloader(
                            client,
                            allowLoopbackHttp = true,
                            redirectPolicy =
                                VerifiedFileDownloader.RedirectPolicy.HttpsOnly(
                                    allowedHosts = setOf("cdn.example.invalid"),
                                    maxRedirects = 5,
                                ),
                        )
                    try {
                        hostFiltered.fetchBytes(
                            "${baseUrl(serverA)}/start",
                            VerifiedFileDownloader.RequestOptions(maxBytes = 1024),
                        )
                        fail("HttpsOnly allowedHosts must reject unlisted host")
                    } catch (_: VerifiedFileDownloader.InsecureRedirectException) {
                        // expected
                    }

                    // 2. HttpsOnly maxRedirects cap enforced.
                    val capped =
                        VerifiedFileDownloader(
                            client,
                            allowLoopbackHttp = true,
                            redirectPolicy =
                                VerifiedFileDownloader.RedirectPolicy.HttpsOnly(maxRedirects = 1),
                        )
                    try {
                        capped.fetchBytes(
                            "${baseUrl(serverA)}/loop1",
                            VerifiedFileDownloader.RequestOptions(maxBytes = 1024),
                        )
                        fail("HttpsOnly maxRedirects=1 must reject 2-hop redirect")
                    } catch (_: VerifiedFileDownloader.InsecureRedirectException) {
                        // expected
                    }

                    // 3. A -> B -> A must NEVER re-attach stripped identity headers on return to A.
                    val openHttps =
                        VerifiedFileDownloader(
                            client,
                            allowLoopbackHttp = true,
                            redirectPolicy =
                                VerifiedFileDownloader.RedirectPolicy.HttpsOnly(maxRedirects = 5),
                        )
                    assertArrayEquals(
                        payload,
                        openHttps.fetchBytes(
                            "${baseUrl(serverA)}/start",
                            VerifiedFileDownloader.RequestOptions(
                                maxBytes = 1024,
                                stripIdentityHeaders = false,
                                headers =
                                    mapOf(
                                        "Authorization" to "Bearer secret",
                                        "Cookie" to "sid=1",
                                        "Proxy-Authorization" to "Basic x",
                                        "X-Vipi-Device" to "d1",
                                        "X-Keep" to "ok",
                                    ),
                            ),
                        ),
                    )
                    assertNull(seenBackOnA.get()["authorization"])
                    assertNull(seenBackOnA.get()["cookie"])
                    assertNull(seenBackOnA.get()["proxy-authorization"])
                    assertNull(seenBackOnA.get()["x-vipi-device"])
                    assertEquals("ok", seenBackOnA.get()["x-keep"])

                    // 4. Default stripIdentityHeaders = true strips even on initial request.
                    seenBackOnA.set(emptyMap())
                    openHttps.fetchBytes(
                        "${baseUrl(serverA)}/direct",
                        VerifiedFileDownloader.RequestOptions(
                            maxBytes = 1024,
                            headers =
                                mapOf(
                                    "Authorization" to "Bearer should-strip",
                                    "X-Vipi-Token" to "strip-too",
                                    "X-Keep" to "yes",
                                ),
                        ),
                    )
                    assertNull(seenBackOnA.get()["authorization"])
                    assertNull(seenBackOnA.get()["x-vipi-token"])
                    assertEquals("yes", seenBackOnA.get()["x-keep"])

                    // 5. beforeCommit failure preserves existing target and deletes temp file.
                    val existing = "keep-old-target".toByteArray()
                    val target = File(dir, "pack.vpack").apply { writeBytes(existing) }
                    try {
                        openHttps.downloadFile(
                            "${baseUrl(serverA)}/direct",
                            target,
                            VerifiedFileDownloader.RequestOptions(
                                maxBytes = 1024,
                                expectedBytes = payload.size.toLong(),
                                expectedSha256 = expectedSha,
                            ),
                            beforeCommit = { throw IOException("bad vpack CRC") },
                        )
                        fail("beforeCommit failure must abort publish")
                    } catch (_: IOException) {
                        // expected
                    }
                    assertArrayEquals(existing, target.readBytes())
                    assertTrue(dir.listFiles().orEmpty().none { it.name.endsWith(".partial") })

                    // 6. Negative expectedBytes fails fast before network call.
                    try {
                        openHttps.fetchBytes(
                            "${baseUrl(serverA)}/direct",
                            VerifiedFileDownloader.RequestOptions(
                                maxBytes = 1024,
                                expectedBytes = -5L,
                            ),
                        )
                        fail("Negative expectedBytes must throw SizeMismatchException")
                    } catch (_: VerifiedFileDownloader.SizeMismatchException) {
                        // expected
                    }

                    // 7. Huge Retry-After seconds must saturate at MAX_RETRY_AFTER_MS (never wrap
                    // negative to 0L).
                    assertEquals(
                        RetryAfterHeader.MAX_RETRY_AFTER_MS,
                        RetryAfterHeader.parseDelayMs(Long.MAX_VALUE.toString()),
                    )
                    assertEquals(
                        RetryAfterHeader.MAX_RETRY_AFTER_MS,
                        RetryAfterHeader.parseDelayMs("999999999999999999"),
                    )
                }
            } finally {
                serverA.stop(0)
                serverB.stop(0)
            }
        }

    @Test
    fun vipiModelDeferredHydrationRestoresSavedStateAndQueuesIntentsAndGuardsKeepAlive() =
        runBlocking {
            withTempDir { dir ->
                val app = TestApplication(dir)
                val userA = "user-restore-a"
                val peerId = UUID.randomUUID()
                val groupId = UUID.randomUUID()
                val jumpId = UUID.randomUUID()
                val keyProvider = MemoryKeyProvider()
                val storage = DiskStorage()
                val records = PrivateRecords(File(dir, "auth"), keyProvider, storage)
                records.write(
                    "session",
                    IdentityAuthority.VIPI_PRODUCTION.tag(
                        JSONObject()
                            .put("userID", userA)
                            .put("accessToken", "tok-a")
                            .put("refreshToken", "rt-a")
                            .put("refreshedAtMs", System.currentTimeMillis())
                    ),
                )
                val auth = Authentication(app, records, deferInitialSessionRead = true)
                val invites = PrivateRecords(File(dir, "invites"), keyProvider, storage)
                val savedState =
                    SavedStateHandle(
                        mapOf(
                            "nav_user_id" to userA,
                            "nav_screen" to Screen.CONVERSATION.name,
                            "nav_selected_peer" to peerId.toString(),
                            "nav_inbox_group" to groupId.toString(),
                            "nav_pending_jump_message_id" to jumpId.toString(),
                        )
                    )
                val noopTranslator =
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ): String = text

                        override fun close() = Unit
                    }
                val workflow =
                    object : VipiWorkflowBoundary {
                        override fun transport(
                            authentication: Authentication,
                            userID: String,
                        ): ChatTransport =
                            object : ChatTransport {
                                override suspend fun request(
                                    method: String,
                                    path: String,
                                    body: JSONObject?,
                                    device: DeviceCredential?,
                                    query: Map<String, String>,
                                ): JSONObject = JSONObject()
                            }

                        override fun requestPush(context: Context, registration: Boolean) = Unit

                        override fun cancelPush(context: Context) = Unit

                        override fun foregroundEvents(
                            scope: kotlinx.coroutines.CoroutineScope,
                            authentication: Authentication,
                            chat: ChatSession,
                        ): ForegroundInboxEvents = error("unused")

                        override fun deletionTransport(
                            authentication: Authentication
                        ): DeletionTransport? = null
                    }
                val model =
                    VipiModel(
                        application = app,
                        savedStateHandle = savedState,
                        translator = noopTranslator,
                        workflow = workflow,
                        inviteRecords = invites,
                        authentication = auth,
                        tourStore = { error("unused") },
                        deferInitialDiskRead = true,
                    )
                // Before hydration finishes, queue a plain Intent (survives rotation with zero
                // Activity capture), verify account-scoped keys are NOT overwritten, and verify
                // onboardingStep is NOT prematurely written to WELCOME.
                val queued = Intent()
                model.enqueueStartupIntent(queued)
                assertEquals(userA, savedState.get<String>("nav_user_id"))
                assertEquals(peerId.toString(), savedState.get<String>("nav_selected_peer"))
                assertNull(
                    app.getSharedPreferences("preferences", 0).getString("onboardingStep", null)
                )

                // Run completeDeferredHydration deterministically for the matching account.
                model.completeDeferredHydration(
                    deletionResult = null to false,
                    persistedUser = userA,
                    persistedInvite = null,
                )
                assertTrue(model.initialStateReady)
                assertTrue(model.initialStateReadyFlow.value)
                assertEquals(userA, model.authentication.userID)
                assertEquals(Screen.CONVERSATION, model.screen)
                assertEquals(peerId, model.selectedPeer)
                assertEquals(groupId, model.inboxGroup)
                assertEquals(jumpId, model.pendingJumpMessageId)
                assertEquals(
                    Screen.HOME.name,
                    app.getSharedPreferences("preferences", 0).getString("onboardingStep", null),
                )
                assertEquals(listOf(queued), model.drainStartupIntents())
                assertTrue(model.drainStartupIntents().isEmpty())

                // Verify finally block unblocks initialStateReady even if deletion load failed.
                val modelFail =
                    VipiModel(
                        application = app,
                        savedStateHandle = SavedStateHandle(),
                        translator = noopTranslator,
                        workflow = workflow,
                        inviteRecords = invites,
                        authentication =
                            Authentication(app, records, deferInitialSessionRead = true),
                        tourStore = { error("unused") },
                        deferInitialDiskRead = true,
                    )
                modelFail.completeDeferredHydration(
                    deletionResult = null to true,
                    persistedUser = null,
                    persistedInvite = null,
                )
                assertTrue(modelFail.initialStateReady)
                assertTrue(modelFail.deletion.loadFailed)

                // Verify SessionKeepAliveWorker epoch invalidation prevents TOCTOU re-enqueue.
                val epoch = SessionKeepAliveWorker.currentScheduleEpoch()
                val scheduled = AtomicInteger(0)
                SessionKeepAliveWorker.invalidatePendingSchedule()
                assertFalse(
                    SessionKeepAliveWorker.ensureScheduledIfUnchanged(app, epoch) {
                        scheduled.incrementAndGet()
                    }
                )
                assertEquals(0, scheduled.get())
                val freshEpoch = SessionKeepAliveWorker.currentScheduleEpoch()
                assertTrue(
                    SessionKeepAliveWorker.ensureScheduledIfUnchanged(app, freshEpoch) {
                        scheduled.incrementAndGet()
                    }
                )
                assertEquals(1, scheduled.get())
            }
        }

    private class TestApplication(private val rootDir: File) : Application() {
        private val prefsByName = ConcurrentHashMap<String, InMemorySharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getFilesDir(): File = File(rootDir, "files").apply { mkdirs() }

        override fun getNoBackupFilesDir(): File = File(rootDir, "no_backup").apply { mkdirs() }

        override fun getCacheDir(): File = File(rootDir, "cache").apply { mkdirs() }

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            prefsByName.getOrPut(name) { InMemorySharedPreferences() }

        override fun getSystemService(name: String): Any? = null
    }

    private class InMemorySharedPreferences : SharedPreferences {
        private val values = ConcurrentHashMap<String, Any>()

        override fun getAll(): MutableMap<String, *> = HashMap(values)

        override fun getString(key: String?, defValue: String?): String? =
            (values[key] as? String) ?: defValue

        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(
            key: String?,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? = (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String?, defValue: Int): Int = (values[key] as? Int) ?: defValue

        override fun getLong(key: String?, defValue: Long): Long =
            (values[key] as? Long) ?: defValue

        override fun getFloat(key: String?, defValue: Float): Float =
            (values[key] as? Float) ?: defValue

        override fun getBoolean(key: String?, defValue: Boolean): Boolean =
            (values[key] as? Boolean) ?: defValue

        override fun contains(key: String?): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor =
            object : SharedPreferences.Editor {
                private val pending = LinkedHashMap<String, Any?>()
                private var clearAll = false

                override fun putString(key: String?, value: String?) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putStringSet(key: String?, values: MutableSet<String>?) = apply {
                    if (key != null) pending[key] = values?.toSet()
                }

                override fun putInt(key: String?, value: Int) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putLong(key: String?, value: Long) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putFloat(key: String?, value: Float) = apply {
                    if (key != null) pending[key] = value
                }

                override fun putBoolean(key: String?, value: Boolean) = apply {
                    if (key != null) pending[key] = value
                }

                override fun remove(key: String?) = apply {
                    if (key != null) pending[key] = null
                }

                override fun clear() = apply { clearAll = true }

                override fun commit(): Boolean {
                    apply()
                    return true
                }

                override fun apply() {
                    if (clearAll) values.clear()
                    for ((k, v) in pending) {
                        if (v == null) values.remove(k) else values[k] = v
                    }
                }
            }

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) = Unit
    }
}
