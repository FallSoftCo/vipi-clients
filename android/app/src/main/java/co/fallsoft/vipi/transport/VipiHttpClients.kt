package co.fallsoft.vipi.transport

import java.io.IOException
import java.net.Proxy
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import okhttp3.ConnectionPool
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.OkHttpClient

/**
 * Coroutine-scoped timeout budget attached to background push fast paths so WorkOS token refresh
 * and individual REST calls fail fast and reconnect well inside `VipiMessagingService`'s 18s wake
 * budget instead of stalling for 20-25s on a dead Doze socket.
 */
internal data class BackgroundPushBudget(
    val authTimeoutMs: Long,
    val apiTimeoutMs: Long,
) : AbstractCoroutineContextElement(Key) {
    companion object Key : CoroutineContext.Key<BackgroundPushBudget> {
        const val MAX_AUTH_TIMEOUT_MS = 6_000L
        const val MAX_API_TIMEOUT_MS = 7_000L

        fun forFastPath(totalTimeoutMs: Long): BackgroundPushBudget {
            val safeTotal = totalTimeoutMs.coerceAtLeast(1_500L)
            val authMs = (safeTotal / 3L).coerceIn(500L, MAX_AUTH_TIMEOUT_MS)
            val apiMs = ((safeTotal * 2L) / 5L).coerceIn(500L, MAX_API_TIMEOUT_MS)
            return BackgroundPushBudget(authTimeoutMs = authMs, apiTimeoutMs = apiMs)
        }
    }
}

/**
 * Shared pooled OkHttpClient factory so every subsystem reuses one connection pool and dispatcher
 * instead of spawning per-instance thread pools and TLS sessions.
 */
internal object VipiHttpClients {
    private val sharedBase: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    val apiClient: OkHttpClient by lazy {
        sharedBase.newBuilder().callTimeout(25, TimeUnit.SECONDS).build()
    }

    val backgroundPushApiClient: OkHttpClient by lazy {
        sharedBase
            .newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(BackgroundPushBudget.MAX_API_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()
    }

    val authClient: OkHttpClient by lazy {
        sharedBase.newBuilder().callTimeout(20, TimeUnit.SECONDS).build()
    }

    val mediaClient: OkHttpClient by lazy {
        sharedBase
            .newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()
    }

    fun freshConnectionMediaClient(): OkHttpClient =
        mediaClient.newBuilder().connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS)).build()

    val eventsClient: OkHttpClient by lazy {
        sharedBase
            .newBuilder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    fun freshConnectionApiClient(): OkHttpClient =
        apiClient.newBuilder().connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS)).build()

    fun freshConnectionBackgroundPushApiClient(
        timeoutMs: Long = BackgroundPushBudget.MAX_API_TIMEOUT_MS
    ): OkHttpClient =
        backgroundPushApiClient
            .newBuilder()
            .callTimeout(timeoutMs.coerceAtLeast(500L), TimeUnit.MILLISECONDS)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .build()

    fun modelDownloadClient(enforceHttpsNetworkInterceptor: Boolean = false): OkHttpClient =
        sharedBase
            .newBuilder()
            .followRedirects(true)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .apply {
                if (enforceHttpsNetworkInterceptor) {
                    addNetworkInterceptor { chain ->
                        val request = chain.request()
                        if (!request.isHttps) {
                            throw IOException("Refusing non-HTTPS model download request")
                        }
                        chain.proceed(request)
                    }
                }
            }
            .build()

    fun publicPreviewClient(dns: Dns): OkHttpClient =
        sharedBase
            .newBuilder()
            .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
            .proxy(Proxy.NO_PROXY)
            .dns(dns)
            .callTimeout(8, TimeUnit.SECONDS)
            .build()

    /**
     * Strictly unauthenticated CDN client for public human pronunciation packs and anonymous `k ~=
     * 100` buckets. Enforces `CookieJar.NO_COOKIES`, strips any auth/Vipi device headers on the
     * wire, disables redirects, and requires TLS HTTPS (with an explicit loopback-only escape hatch
     * for local test servers).
     */
    fun pronunciationCdnClient(allowCleartextLoopback: Boolean = false): OkHttpClient =
        sharedBase
            .newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .addNetworkInterceptor { chain ->
                val original = chain.request()
                val url = original.url
                val isLoopback =
                    url.host == "127.0.0.1" || url.host == "localhost" || url.host == "::1"
                if (!original.isHttps && !(allowCleartextLoopback && isLoopback)) {
                    throw IOException("Refusing non-HTTPS pronunciation CDN request")
                }
                val scrubbed =
                    original
                        .newBuilder()
                        .apply {
                            removeHeader("Authorization")
                            removeHeader("Cookie")
                            removeHeader("Proxy-Authorization")
                            for (name in original.headers.names()) {
                                if (name.startsWith("X-Vipi-", ignoreCase = true)) {
                                    removeHeader(name)
                                }
                            }
                        }
                        .build()
                chain.proceed(scrubbed)
            }
            .build()

    /**
     * Derives a large-pack download client from [baseClient] preserving all CDN security/privacy
     * interceptors, `CookieJar.NO_COOKIES`, and no-redirect policies, while disabling whole-call
     * `callTimeout` (`0`) so multi-megabyte Stage 1 Core Packs never abort mid-stream on slow
     * mobile links (`readTimeout` of `45 s` still detects stalled sockets).
     */
    fun pronunciationCorePackClient(
        baseClient: OkHttpClient = pronunciationCdnClient()
    ): OkHttpClient =
        baseClient
            .newBuilder()
            .readTimeout(45, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.SECONDS)
            .build()

    fun cancelByTag(client: OkHttpClient, tag: Any) {
        val dispatcher = client.dispatcher
        for (call in dispatcher.queuedCalls()) {
            if (call.request().tag() === tag) call.cancel()
        }
        for (call in dispatcher.runningCalls()) {
            if (call.request().tag() === tag) call.cancel()
        }
    }
}

internal object RetryAfterHeader {
    internal const val MAX_RETRY_AFTER_MS = 300_000L

    fun parseDelayMs(headerValue: String?, nowMs: Long = System.currentTimeMillis()): Long? {
        val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        raw.toLongOrNull()?.let { seconds ->
            return if (seconds <= 0L) 0L
            else seconds.coerceAtMost(MAX_RETRY_AFTER_MS / 1000L) * 1000L
        }
        return runCatching {
            val targetMs =
                ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant()
                    .toEpochMilli()
            (targetMs - nowMs).coerceIn(0L, MAX_RETRY_AFTER_MS)
        }
            .getOrNull()
    }
}
