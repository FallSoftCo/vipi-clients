package co.fallsoft.vipi.transport

import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.internal.http2.ConnectionShutdownException
import okhttp3.internal.http2.StreamResetException

/**
 * Shared streaming HTTPS downloader and atomic SHA-256 verified file publisher built on pooled
 * [OkHttpClient] instances (zero per-call connection pools or dispatchers).
 *
 * Enforces explicit redirect policy (`RefuseAll`, `SameOrigin`, or `HttpsOnly` with optional host
 * allowlist, redirect cap, and cross-origin identity-header stripping), overflow-safe byte caps,
 * fail-closed `FileDescriptor.sync()` before atomic move, explicit transient `IOException` retry
 * allowlist with bounded backoff, and unconditional temp cleanup on failure or cancellation.
 */
internal class VerifiedFileDownloader(
    client: OkHttpClient,
    private val allowLoopbackHttp: Boolean = false,
    private val redirectPolicy: RedirectPolicy = RedirectPolicy.RefuseAll,
    private val allowedOrigin: HttpUrl? = null,
) {
    sealed interface RedirectPolicy {
        data object RefuseAll : RedirectPolicy

        data class SameOrigin(val maxRedirects: Int = DEFAULT_MAX_REDIRECTS) : RedirectPolicy

        data class HttpsOnly(
            val allowedHosts: Set<String>? = null,
            val maxRedirects: Int = DEFAULT_MAX_REDIRECTS,
        ) : RedirectPolicy
    }

    data class RetryPolicy(
        val maxRetries: Int = 0,
        val baseDelayMs: Long = 250L,
        val maxDelayMs: Long = 4_000L,
    )

    data class RequestOptions(
        val maxBytes: Long,
        val expectedBytes: Long? = null,
        val expectedSha256: String? = null,
        val acceptedStatusCodes: IntRange = 200..299,
        val stripIdentityHeaders: Boolean = true,
        val headers: Map<String, String> = emptyMap(),
        val retry: RetryPolicy = RetryPolicy(),
        val allow404: Boolean = false,
        val onProgress: ((Long) -> Unit)? = null,
        val beforeChunk: (() -> Unit)? = null,
        val onCallCreated: ((Call) -> Unit)? = null,
    )

    open class Failure(message: String, cause: Throwable? = null) : IOException(message, cause)

    class InsecureUrlException(message: String = "Refusing insecure download URL") :
        Failure(message)

    class InsecureRedirectException(message: String = "Refusing insecure or excessive redirect") :
        Failure(message)

    class HttpStatusException(val code: Int) : Failure("Download HTTP $code")

    class SizeExceededException(val actual: Long, val maxBytes: Long) :
        Failure("Download exceeded byte cap ($actual > $maxBytes)")

    class SizeMismatchException(val actual: Long, val expected: Long) :
        Failure("Download size mismatch ($actual != $expected)")

    class ChecksumMismatchException : Failure("Download SHA-256 mismatch")

    // Always disable OkHttp auto-redirects while preserving the caller's pooled dispatcher/pool.
    private val http: OkHttpClient =
        if (client.followRedirects || client.followSslRedirects) {
            client.newBuilder().followRedirects(false).followSslRedirects(false).build()
        } else {
            client
        }

    suspend fun fetchBytes(url: String, options: RequestOptions): ByteArray =
        requireNotNull(fetchBytesOrNull(url, options.copy(allow404 = false))) {
            "Download returned empty response"
        }

    suspend fun fetchBytesOrNull(url: String, options: RequestOptions): ByteArray? =
        withContext(Dispatchers.IO) {
            val initialUrl = parseAndValidateInitialUrl(url, options)
            executeWithRetry(initialUrl, options) { response ->
                if (options.allow404 && response.code == 404) return@executeWithRetry null
                validateStatusAndLength(response, options)
                val body = response.body ?: throw IOException("Empty download response body")
                val bufferOut = ByteArrayOutputStream()
                val digest = options.expectedSha256?.let { MessageDigest.getInstance("SHA-256") }
                val total =
                    streamInto(
                        input = body.byteStream(),
                        cap = effectiveCap(options),
                        digest = digest,
                        options = options,
                    ) { chunk, length ->
                        bufferOut.write(chunk, 0, length)
                    }
                verifyFinalBytes(total, digest, options)
                bufferOut.toByteArray()
            }
        }

    suspend fun downloadFile(
        url: String,
        target: File,
        options: RequestOptions,
        onTempFile: ((File?) -> Unit)? = null,
        beforeCommit: ((File) -> Unit)? = null,
    ) =
        withContext(Dispatchers.IO) {
            val initialUrl = parseAndValidateInitialUrl(url, options)
            val parent = target.parentFile ?: throw IOException("Invalid download target parent")
            check(parent.isDirectory || parent.mkdirs()) {
                "Could not create download directory ${parent.path}"
            }
            val temp = File(parent, "${target.name}.${UUID.randomUUID()}.partial")
            onTempFile?.invoke(temp)
            try {
                executeWithRetry(initialUrl, options) { response ->
                    validateStatusAndLength(response, options)
                    val body = response.body ?: throw IOException("Empty download response body")
                    val digest =
                        options.expectedSha256?.let { MessageDigest.getInstance("SHA-256") }
                    val total =
                        body.byteStream().use { input ->
                            FileOutputStream(temp).use { output ->
                                val count =
                                    streamInto(
                                        input = input,
                                        cap = effectiveCap(options),
                                        digest = digest,
                                        options = options,
                                    ) { chunk, length ->
                                        output.write(chunk, 0, length)
                                    }
                                output.flush()
                                output.fd.sync()
                                count
                            }
                        }
                    verifyFinalBytes(total, digest, options)
                }
                currentCoroutineContext().ensureActive()
                beforeCommit?.invoke(temp)
                currentCoroutineContext().ensureActive()
                atomicReplaceFile(temp, target)
            } finally {
                if (temp.exists()) temp.delete()
                onTempFile?.invoke(null)
            }
        }

    private fun parseAndValidateInitialUrl(url: String, options: RequestOptions): HttpUrl {
        if (options.maxBytes < 0L) throw SizeExceededException(0L, options.maxBytes)
        val expected = options.expectedBytes
        if (expected != null && expected < 0L) throw SizeMismatchException(0L, expected)
        val parsed = url.toHttpUrlOrNull() ?: throw InsecureUrlException("Invalid download URL")
        if (!isAllowedUrl(parsed, allowedOrigin, allowLoopbackHttp)) {
            throw InsecureUrlException("Refusing non-HTTPS or disallowed download URL")
        }
        return parsed
    }

    private suspend fun <T> executeWithRetry(
        initialUrl: HttpUrl,
        options: RequestOptions,
        consume: suspend (Response) -> T,
    ): T {
        val maxAttempts = options.retry.maxRetries.coerceAtLeast(0) + 1
        var lastError: IOException? = null
        for (attempt in 0 until maxAttempts) {
            currentCoroutineContext().ensureActive()
            var retryAfterMs: Long? = null
            try {
                return openWithRedirects(initialUrl, options).use { response ->
                    retryAfterMs = RetryAfterHeader.parseDelayMs(response.header("Retry-After"))
                    consume(response)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (io: IOException) {
                currentCoroutineContext().ensureActive()
                lastError = io
                if (attempt + 1 >= maxAttempts || !isTransient(io)) throw io
                delay(computeBackoffMs(attempt, retryAfterMs, options.retry))
            }
        }
        throw lastError ?: HttpStatusException(0)
    }

    private suspend fun openWithRedirects(initialUrl: HttpUrl, options: RequestOptions): Response {
        var currentUrl = initialUrl
        var headers = initialHeaders(options)
        var redirects = 0
        while (true) {
            currentCoroutineContext().ensureActive()
            val request = buildRequest(currentUrl, headers)
            val response = executeCancellable(request, options.onCallCreated)
            if (response.code !in REDIRECT_CODES) {
                if (!isAllowedResponseUrl(response.request.url, initialUrl, redirects)) {
                    response.close()
                    throw InsecureRedirectException()
                }
                return response
            }
            val location = response.header("Location")
            response.close()
            if (location.isNullOrBlank())
                throw InsecureRedirectException("Redirect missing Location")
            redirects++
            val nextUrl = currentUrl.resolve(location) ?: throw InsecureRedirectException()
            if (!isPermittedRedirect(nextUrl, initialUrl, redirects)) {
                throw InsecureRedirectException()
            }
            if (!sameOrigin(currentUrl, nextUrl)) {
                headers = stripSensitiveHeaders(headers)
            }
            currentUrl = nextUrl
        }
    }

    private suspend fun executeCancellable(
        request: Request,
        onCallCreated: ((Call) -> Unit)?,
    ): Response = suspendCancellableCoroutine { cont ->
        val call = http.newCall(request)
        cont.invokeOnCancellation { call.cancel() }
        try {
            onCallCreated?.invoke(call)
        } catch (cancelled: CancellationException) {
            call.cancel()
            cont.resumeWithException(cancelled)
            return@suspendCancellableCoroutine
        }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response) { _, value, _ -> value.close() }
                    } else {
                        response.close()
                    }
                }
            }
        )
    }

    private fun isPermittedRedirect(next: HttpUrl, original: HttpUrl, redirectCount: Int): Boolean =
        when (val policy = redirectPolicy) {
            is RedirectPolicy.RefuseAll -> false
            is RedirectPolicy.SameOrigin ->
                redirectCount <= policy.maxRedirects &&
                    isAllowedUrl(next, allowedOrigin ?: original, allowLoopbackHttp)
            is RedirectPolicy.HttpsOnly -> {
                if (redirectCount > policy.maxRedirects) return false
                if (!isAllowedUrl(next, null, allowLoopbackHttp)) return false
                val hosts = policy.allowedHosts ?: return true
                hosts.any { it.equals(next.host, ignoreCase = true) }
            }
        }

    private fun isAllowedResponseUrl(url: HttpUrl, original: HttpUrl, redirects: Int): Boolean =
        if (redirects > 0) isPermittedRedirect(url, original, redirects)
        else isAllowedUrl(url, allowedOrigin, allowLoopbackHttp)

    private fun initialHeaders(options: RequestOptions): Map<String, String> =
        if (options.stripIdentityHeaders) stripSensitiveHeaders(options.headers)
        else options.headers

    private fun buildRequest(url: HttpUrl, headers: Map<String, String>): Request =
        Request.Builder()
            .url(url)
            .get()
            .apply { headers.forEach { (name, value) -> header(name, value) } }
            .build()

    private fun validateStatusAndLength(response: Response, options: RequestOptions) {
        if (response.code !in options.acceptedStatusCodes) {
            throw HttpStatusException(response.code)
        }
        val announced = response.header("Content-Length")?.trim()?.toLongOrNull() ?: return
        if (announced < 0L) return
        if (announced > options.maxBytes) {
            throw SizeExceededException(announced, options.maxBytes)
        }
        val expected = options.expectedBytes
        if (expected != null && announced != expected) {
            throw SizeMismatchException(announced, expected)
        }
    }

    private suspend fun streamInto(
        input: java.io.InputStream,
        cap: Long,
        digest: MessageDigest?,
        options: RequestOptions,
        sink: (ByteArray, Int) -> Unit,
    ): Long {
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            coroutineContext.ensureActive()
            options.beforeChunk?.invoke()
            val n = input.read(buffer)
            if (n < 0) break
            if (n == 0) continue
            if (n.toLong() > cap - total) {
                throw SizeExceededException(Long.MAX_VALUE, cap)
            }
            total += n
            digest?.update(buffer, 0, n)
            sink(buffer, n)
            options.onProgress?.invoke(total)
        }
        return total
    }

    private fun verifyFinalBytes(total: Long, digest: MessageDigest?, options: RequestOptions) {
        val expected = options.expectedBytes
        if (expected != null && total != expected) {
            throw SizeMismatchException(total, expected)
        }
        val expectedSha = options.expectedSha256?.lowercase(Locale.ROOT) ?: return
        val actualSha = digest?.digest()?.toHexLower() ?: ""
        if (actualSha != expectedSha) {
            throw ChecksumMismatchException()
        }
    }

    private fun effectiveCap(options: RequestOptions): Long =
        minOf(options.maxBytes, options.expectedBytes ?: options.maxBytes)

    companion object {
        const val DEFAULT_MAX_REDIRECTS = 5
        private const val BUFFER_BYTES = 65_536
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val LOOPBACK_HOSTS = setOf("127.0.0.1", "localhost", "::1")
        private val SENSITIVE_HEADER_NAMES = setOf("authorization", "cookie", "proxy-authorization")

        internal fun isAllowedUrl(
            url: HttpUrl,
            allowedOrigin: HttpUrl?,
            allowLoopbackHttp: Boolean,
        ): Boolean {
            if (url.username.isNotEmpty() || url.password.isNotEmpty()) return false
            if (allowedOrigin != null && !sameOrigin(url, allowedOrigin)) return false
            if (url.isHttps) return true
            return allowLoopbackHttp && url.scheme == "http" && url.host in LOOPBACK_HOSTS
        }

        internal fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean =
            a.scheme.equals(b.scheme, ignoreCase = true) &&
                a.host.equals(b.host, ignoreCase = true) &&
                a.port == b.port

        internal fun stripSensitiveHeaders(headers: Map<String, String>): Map<String, String> =
            headers.filterKeys { name ->
                val lower = name.lowercase(Locale.ROOT)
                lower !in SENSITIVE_HEADER_NAMES && !lower.startsWith("x-vipi-")
            }

        internal fun isTransient(error: IOException): Boolean =
            when (error) {
                is HttpStatusException -> error.code == 429 || error.code in 500..599
                is Failure -> false
                is SocketTimeoutException,
                is ConnectException,
                is UnknownHostException,
                is NoRouteToHostException,
                is EOFException,
                is StreamResetException,
                is ConnectionShutdownException,
                is InterruptedIOException -> true
                else -> false
            }

        internal fun computeBackoffMs(
            attempt: Int,
            retryAfterMs: Long?,
            retry: RetryPolicy,
        ): Long {
            val base = retry.baseDelayMs.coerceAtLeast(0L)
            val maxDelay = retry.maxDelayMs.coerceAtLeast(base)
            val shift = attempt.coerceIn(0, 6)
            val exponential =
                if (base > maxDelay ushr shift) maxDelay
                else (base shl shift).coerceAtMost(maxDelay)
            return retryAfterMs?.coerceIn(0L, maxDelay) ?: exponential
        }

        fun atomicReplaceFile(source: File, target: File) {
            try {
                Files.move(
                    source.toPath(),
                    target.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }

        fun sha256Hex(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).toHexLower()

        fun sha256Hex(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) digest.update(buffer, 0, read)
                }
            }
            return digest.digest().toHexLower()
        }

        private fun ByteArray.toHexLower(): String {
            val out = CharArray(size * 2)
            val hex = "0123456789abcdef"
            for (i in indices) {
                val v = this[i].toInt() and 0xFF
                out[i * 2] = hex[v ushr 4]
                out[i * 2 + 1] = hex[v and 0x0F]
            }
            return String(out)
        }
    }
}
