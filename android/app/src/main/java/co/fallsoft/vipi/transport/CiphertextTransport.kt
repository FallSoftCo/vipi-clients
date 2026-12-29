package co.fallsoft.vipi.transport

import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.media.MediaCryptography
import co.fallsoft.vipi.media.MediaPart
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import org.json.JSONObject

/**
 * Streaming opaque bytes only. Authentication remains bound to the caller's immutable account; keys
 * and descriptive metadata never enter this transport.
 */
internal class MissingCiphertextException(message: String) : IOException(message)

internal class CiphertextTransport(
    endpoint: String,
    private val http: OkHttpClient = VipiHttpClients.mediaClient,
    private val retryPause: suspend (Long) -> Unit = { delay(it) },
    private val baseUrlProvider: (() -> HttpUrl)? = null,
    private val authorize: suspend (rejected: String?) -> String,
) {
    private val base = endpoint.toHttpUrl()

    private fun activeBase(): HttpUrl = baseUrlProvider?.invoke() ?: base

    init {
        require(
            base.encodedPath == "/" &&
                base.query == null &&
                base.fragment == null &&
                base.username.isEmpty() &&
                base.password.isEmpty()
        )
        require(
            base.isHttps || (BuildConfig.DEBUG && base.scheme == "http" && base.host == "127.0.0.1")
        )
    }

    private fun request(
        method: String,
        path: String,
        accept: String,
        device: DeviceCredential,
        token: String,
        body: RequestBody? = null,
    ): Request =
        Request.Builder()
            .url(activeBase().newBuilder().encodedPath(path).build())
            .method(method, body)
            .header("Authorization", "Bearer $token")
            .header("X-Vipi-Device-ID", device.id.toString())
            .header("X-Vipi-Device-Secret", device.secret)
            .header("Accept", accept)
            .build()

    private fun request(
        method: String,
        part: MediaPart,
        device: DeviceCredential,
        token: String,
        body: RequestBody? = null,
    ): Request =
        request(
            method,
            "/v1/media/${part.blobId}/ciphertext",
            if (method == "GET") "application/octet-stream" else "application/json",
            device,
            token,
            body,
        )

    private fun validatedExternalUrl(raw: String): okhttp3.HttpUrl {
        val url = raw.toHttpUrl()
        require(url.username.isEmpty() && url.password.isEmpty() && url.fragment == null)
        require(
            url.isHttps || (BuildConfig.DEBUG && url.scheme == "http" && url.host == "127.0.0.1")
        )
        return url
    }

    private fun streamingBody(part: MediaPart, source: File): RequestBody =
        object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()

            override fun contentLength() = part.ciphertextBytes

            override fun writeTo(sink: BufferedSink) {
                source.inputStream().use { input ->
                    val buffer = ByteArray(65536)
                    var count = 0L
                    while (true) {
                        val size = input.read(buffer)
                        if (size < 0) break
                        count += size
                        if (count > part.ciphertextBytes)
                            throw IOException("Encrypted attachment changed during upload")
                        sink.write(buffer, 0, size)
                    }
                    if (count != part.ciphertextBytes)
                        throw IOException("Encrypted attachment changed during upload")
                }
            }
        }

    private fun json(response: Response): JSONObject {
        val source = response.body?.source() ?: throw IOException("Empty media response")
        source.request(8193)
        if (source.buffer.size > 8192) throw IOException("Media response is too large")
        return JSONObject(source.readUtf8())
    }

    private fun checked(response: Response) {
        if (!response.isSuccessful) {
            val body = runCatching { json(response) }.getOrNull()
            val retryAfterMs = RetryAfterHeader.parseDelayMs(response.header("Retry-After"))
            throw ServiceFailure(
                status = response.code,
                code = body?.optString("error", "media_unavailable") ?: "media_unavailable",
                retryAfterMs = retryAfterMs,
            )
        }
    }

    private fun isRetryableSocketFailure(error: IOException): Boolean =
        generateSequence<Throwable>(error) { it.cause }
            .any {
                it is java.io.EOFException ||
                    it is java.net.SocketException ||
                    it is java.net.SocketTimeoutException ||
                    it is okhttp3.internal.http2.ConnectionShutdownException ||
                    it is okhttp3.internal.http2.StreamResetException
            }

    private suspend fun <T> execute(
        request: Request,
        client: OkHttpClient = http,
        consume: (Response, () -> Unit) -> T,
    ): T = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(
            object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    try {
                        val value = response.use {
                            consume(it) {
                                if (!continuation.isActive)
                                    throw CancellationException("Media transfer cancelled")
                            }
                        }
                        if (continuation.isActive) continuation.resume(value)
                    } catch (error: Exception) {
                        if (continuation.isActive) continuation.resumeWithException(error)
                    }
                }
            }
        )
    }

    private suspend fun <T> executeWithFreshReconnect(
        buildRequest: () -> Request,
        consume: (Response, () -> Unit) -> T,
    ): T =
        try {
            execute(buildRequest(), http, consume)
        } catch (error: IOException) {
            if (error is ServiceFailure || !isRetryableSocketFailure(error)) throw error
            val freshClient =
                if (http === VipiHttpClients.mediaClient)
                    VipiHttpClients.freshConnectionMediaClient()
                else http
            execute(buildRequest(), freshClient, consume)
        }

    private suspend fun <T> authenticated(operation: suspend (String) -> T): T {
        var token = authorize(null)
        var refreshedAuth = false
        var retriedRateLimit = false
        while (true) {
            try {
                return operation(token)
            } catch (error: ServiceFailure) {
                if (
                    !refreshedAuth &&
                        error.status == 401 &&
                        error.code !in setOf("device_revoked", "recent_sign_in_required")
                ) {
                    refreshedAuth = true
                    token = authorize(token)
                } else if (!retriedRateLimit && (error.status == 429 || error.status == 503)) {
                    retriedRateLimit = true
                    val waitMs =
                        error.retryAfterMs?.let {
                            (it + Random.nextLong(0L, 500L)).coerceAtMost(30_000L)
                        } ?: Random.nextLong(500L, 2_000L)
                    if (waitMs > 0L) retryPause(waitMs)
                } else {
                    throw error
                }
            }
        }
    }

    suspend fun upload(part: MediaPart, source: File, device: DeviceCredential): JSONObject {
        part.validate()
        if (!source.isFile || source.length() != part.ciphertextBytes) {
            throw MissingCiphertextException("Encrypted attachment is missing or incomplete")
        }
        return authenticated { token ->
            executeWithFreshReconnect({
                request("PUT", part, device, token, streamingBody(part, source))
            }) { response, active ->
                active()
                checked(response)
                json(response).also {
                    require(
                        it.getString("id") == part.blobId.toString() &&
                            it.getString("state") == "ready" &&
                            it.getLong("ciphertext_bytes") == part.ciphertextBytes &&
                            it.getString("ciphertext_sha256") == part.ciphertextSHA256
                    )
                }
            }
        }
    }

    suspend fun uploadDirect(
        part: MediaPart,
        source: File,
        rawUrl: String,
        method: String = "PUT",
    ) {
        part.validate()
        require(method == "PUT") { "Unsupported direct media upload method" }
        if (!source.isFile || source.length() != part.ciphertextBytes) {
            throw MissingCiphertextException("Encrypted attachment is missing or incomplete")
        }
        val target = validatedExternalUrl(rawUrl)
        executeWithFreshReconnect({
            Request.Builder()
                .url(target)
                .method("PUT", streamingBody(part, source))
                .header("Accept", "application/json")
                .build()
        }) { response, active ->
            active()
            checked(response)
            Unit
        }
    }

    suspend fun download(part: MediaPart, destination: File, device: DeviceCredential): File {
        part.validate()
        require(destination.parentFile?.isDirectory == true)
        if (activeBase().isHttps) {
            return downloadRemoteWithRefresh(
                part,
                destination,
                device,
                allowOriginFallback = true,
            )
        }
        return try {
            downloadOriginCiphertext(part, destination, device)
        } catch (error: ServiceFailure) {
            if (error.status == 409 && error.code == "media_direct_download_required") {
                downloadRemoteWithRefresh(
                    part,
                    destination,
                    device,
                    allowOriginFallback = false,
                )
            } else {
                throw error
            }
        }
    }

    private suspend fun downloadRemoteWithRefresh(
        part: MediaPart,
        destination: File,
        device: DeviceCredential,
        allowOriginFallback: Boolean,
    ): File {
        for (attempt in 0..1) {
            val signedUrl = fetchDownloadUrl(part, device)
            if (signedUrl == null) {
                if (allowOriginFallback) {
                    return downloadOriginCiphertext(part, destination, device)
                }
                throw ServiceFailure(0, "invalid_media_response")
            }
            val req =
                Request.Builder()
                    .url(validatedExternalUrl(signedUrl))
                    .header("Accept-Encoding", "identity")
                    .get()
                    .build()
            try {
                return downloadStream(
                    part,
                    req,
                    requireHashHeader = false,
                    destination = destination,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: ServiceFailure) {
                if (
                    attempt == 0 &&
                        (error.status == 403 || error.status == 429 || error.status >= 500)
                ) {
                    val waitMs =
                        error.retryAfterMs?.let {
                            (it + Random.nextLong(0L, 500L)).coerceAtMost(30_000L)
                        }
                    if (waitMs != null && waitMs > 0L) retryPause(waitMs)
                    continue
                }
                throw error
            } catch (error: IOException) {
                if (attempt == 0) continue
                throw error
            }
        }
        throw ServiceFailure(0, "media_unavailable")
    }

    private suspend fun fetchDownloadUrl(part: MediaPart, device: DeviceCredential): String? =
        authenticated { token ->
            execute(
                request(
                    "GET",
                    "/v1/media/${part.blobId}/download",
                    "application/json",
                    device,
                    token,
                )
            ) { response, active ->
                active()
                checked(response)
                val payload = json(response)
                require(
                    payload.getString("id") == part.blobId.toString() &&
                        payload.getLong("ciphertext_bytes") == part.ciphertextBytes &&
                        payload.getString("ciphertext_sha256") == part.ciphertextSHA256
                )
                payload.optString("url", "").ifEmpty { null }
            }
        }

    private suspend fun downloadOriginCiphertext(
        part: MediaPart,
        destination: File,
        device: DeviceCredential,
    ): File = authenticated { token ->
        downloadStream(
            part,
            request("GET", part, device, token),
            requireHashHeader = true,
            destination = destination,
        )
    }

    private suspend fun downloadStream(
        part: MediaPart,
        req: Request,
        requireHashHeader: Boolean,
        destination: File,
    ): File =
        execute(req) { response, active ->
            checked(response)
            val contentLength = response.header("Content-Length")?.toLongOrNull()
            require(
                (!requireHashHeader && contentLength == null) ||
                    contentLength == part.ciphertextBytes
            )
            if (requireHashHeader) {
                require(response.header("X-Ciphertext-SHA256") == part.ciphertextSHA256)
            }
            val temporary = File.createTempFile("download-", ".partial", destination.parentFile)
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var count = 0L
                response.body!!.byteStream().use { input ->
                    FileOutputStream(temporary).use { output ->
                        val buffer = ByteArray(65536)
                        while (true) {
                            active()
                            val size = input.read(buffer)
                            if (size < 0) break
                            count += size
                            require(count <= part.ciphertextBytes) {
                                "Attachment download is too large"
                            }
                            digest.update(buffer, 0, size)
                            output.write(buffer, 0, size)
                        }
                        require(
                            count == part.ciphertextBytes &&
                                digest.digest().joinToString("") { "%02x".format(it) } ==
                                    part.ciphertextSHA256
                        ) {
                            "Attachment download is incomplete or corrupt"
                        }
                        output.flush()
                        output.fd.sync()
                    }
                }
                active()
                MediaCryptography.publish(temporary, destination)
                destination
            } finally {
                temporary.delete()
            }
        }
}
