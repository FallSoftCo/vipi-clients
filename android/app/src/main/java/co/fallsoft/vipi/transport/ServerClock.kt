package co.fallsoft.vipi.transport

import android.os.SystemClock
import co.fallsoft.vipi.auth.CellRoutingPolicy
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.temporal.ChronoField
import java.util.Locale
import okhttp3.HttpUrl
import okhttp3.Response

/*
 * ServerClock — monotonic-anchored server wall-clock offset estimator.
 *
 * Security invariants:
 * - Updated ONLY from HTTPS, non-cached, non-redirected 2xx responses whose scheme, host,
 *   and normalized port match both the configured API base URL and the trusted API host,
 *   with RTT in 0..10_000 ms and plausible server time in 1_700_000_000_000..4_102_444_800_000 ms.
 * - Any `Age` header present must strictly trim to `"0"` (fail closed on malformed, comma-joined,
 *   decimal, signed, or positive values).
 * - Anchored to `(serverNowMs, wallAtSyncMs, monoAtSyncMs)` and invalidated immediately on any
 *   monotonic regression, arithmetic overflow, or wall-clock jump exceeding 30_000 ms.
 * - Sealed-sender certificate validation MUST call `sealedCertCheckNowMs()`, which never winds
 *   time backward via a negative offset.
 */
internal class ServerClock(
    trustedHost: String = TRUSTED_HOST,
    private val wallClockMs: () -> Long = System::currentTimeMillis,
    private val monoClockMs: () -> Long = ::defaultMonotonicNowMs,
) {
    private val configuredHost: String = trustedHost.lowercase(Locale.ROOT)
    private val lock = Any()
    private var anchorServerNowMs: Long? = null
    private var anchorHost: String? = null
    private var anchorPort: Int? = null
    private var wallAtSyncMs: Long = 0L
    private var monoAtSyncMs: Long = 0L
    private var lastExplicitMonoMs: Long? = null

    fun reset() {
        synchronized(lock) { clearLocked() }
    }

    private fun clearLocked() {
        anchorServerNowMs = null
        anchorHost = null
        anchorPort = null
        wallAtSyncMs = 0L
        monoAtSyncMs = 0L
        lastExplicitMonoMs = null
    }

    fun recordHttpResponse(
        response: Response,
        expectedBaseUrl: HttpUrl,
        rttMs: Long,
        explicitServerNowMs: Long? = null,
        fromExplicitEndpoint: Boolean = false,
        hasMalformedExplicitServerNow: Boolean = false,
        localWallMs: Long = wallClockMs(),
        monoMs: Long = monoClockMs(),
    ): Boolean {
        if (response.code !in 200..299) return false
        if (response.priorResponse != null) return false
        if (response.cacheResponse != null) return false
        val ageHeaders = response.headers("Age")
        if (ageHeaders.any { !isStrictZeroAge(it) }) return false
        if (hasMalformedExplicitServerNow) return false
        val serverMs =
            explicitServerNowMs
                ?: run {
                    val dateHeaders = response.headers("Date")
                    if (dateHeaders.size != 1) return false
                    parseHttpDateMs(dateHeaders.single()) ?: return false
                }
        return recordAuthenticatedSample(
            serverNowMs = serverMs,
            rttMs = rttMs,
            fromExplicitEndpoint = fromExplicitEndpoint && explicitServerNowMs != null,
            responseUrl = response.request.url,
            expectedBaseUrl = expectedBaseUrl,
            statusCode = response.code,
            wasRedirected = response.priorResponse != null,
            servedFromCache = response.cacheResponse != null,
            localWallMs = localWallMs,
            monoMs = monoMs,
        )
    }

    private fun validateSampleAnchor(
        serverNowMs: Long,
        rttMs: Long,
        responseUrl: HttpUrl?,
        expectedBaseUrl: HttpUrl?,
        statusCode: Int,
        wasRedirected: Boolean,
        servedFromCache: Boolean,
    ): Triple<String, Int, Long>? {
        val respUrl = responseUrl ?: return null
        val baseUrl = expectedBaseUrl ?: respUrl
        if (statusCode !in 200..299 || wasRedirected || servedFromCache) return null
        if (serverNowMs !in MIN_PLAUSIBLE_SERVER_MS..MAX_PLAUSIBLE_SERVER_MS) return null
        if (rttMs !in 0L..MAX_RTT_MS || !respUrl.isHttps || !baseUrl.isHttps) return null
        val responseHost = respUrl.host.lowercase(Locale.ROOT)
        val baseHost = baseUrl.host.lowercase(Locale.ROOT)
        if (
            responseHost != baseHost ||
                !CellRoutingPolicy.isTrustedApiHost(responseHost, "https://$configuredHost")
        ) {
            return null
        }
        val responsePort = normalizedPort(respUrl) ?: return null
        if (responsePort != normalizedPort(baseUrl)) return null
        val halfRtt = rttMs / 2L
        if (serverNowMs > Long.MAX_VALUE - halfRtt) return null
        val anchored = serverNowMs + halfRtt
        if (anchored !in MIN_PLAUSIBLE_SERVER_MS..MAX_PLAUSIBLE_SERVER_MS) return null
        return Triple(responseHost, responsePort, anchored)
    }

    fun recordAuthenticatedSample(
        serverNowMs: Long,
        rttMs: Long,
        fromExplicitEndpoint: Boolean,
        responseUrl: HttpUrl?,
        expectedBaseUrl: HttpUrl? = null,
        statusCode: Int = 200,
        wasRedirected: Boolean = false,
        servedFromCache: Boolean = false,
        localWallMs: Long = wallClockMs(),
        monoMs: Long = monoClockMs(),
    ): Boolean {
        val (responseHost, responsePort, anchored) =
            validateSampleAnchor(
                serverNowMs,
                rttMs,
                responseUrl,
                expectedBaseUrl,
                statusCode,
                wasRedirected,
                servedFromCache,
            ) ?: return false
        synchronized(lock) {
            val existingExplicit = lastExplicitMonoMs
            if (
                (anchorServerNowMs != null && monoMs < monoAtSyncMs) ||
                    (existingExplicit != null && monoMs < existingExplicit) ||
                    (anchorHost != null &&
                        (anchorHost != responseHost || anchorPort != responsePort))
            ) {
                clearLocked()
            }
            val prevExplicitMono = lastExplicitMonoMs
            if (!fromExplicitEndpoint && prevExplicitMono != null) {
                val sinceExplicit = subtractChecked(monoMs, prevExplicitMono)
                if (
                    sinceExplicit != null && sinceExplicit in 0L until EXPLICIT_SAMPLE_PREFERENCE_MS
                ) {
                    return false
                }
            }
            anchorServerNowMs = anchored
            anchorHost = responseHost
            anchorPort = responsePort
            wallAtSyncMs = localWallMs
            monoAtSyncMs = monoMs
            if (fromExplicitEndpoint) lastExplicitMonoMs = monoMs
        }
        return true
    }

    fun effectiveServerNowMs(
        localWallMs: Long = wallClockMs(),
        monoMs: Long = monoClockMs(),
    ): Long = anchoredServerNowMs(localWallMs, monoMs) ?: localWallMs

    /**
     * Returns the monotonic server-anchored epoch milliseconds ONLY when a trusted HTTPS server
     * sample is currently anchored and wall drift stays within bounds; otherwise `null`.
     */
    fun anchoredServerNowMs(
        localWallMs: Long = wallClockMs(),
        monoMs: Long = monoClockMs(),
    ): Long? {
        synchronized(lock) {
            val anchor = anchorServerNowMs ?: return null
            if (monoMs < monoAtSyncMs) {
                clearLocked()
                return null
            }
            val monoDelta =
                subtractChecked(monoMs, monoAtSyncMs)
                    ?: run {
                        clearLocked()
                        return null
                    }
            val wallDelta =
                subtractChecked(localWallMs, wallAtSyncMs)
                    ?: run {
                        clearLocked()
                        return null
                    }
            val drift =
                if (wallDelta >= monoDelta) {
                    subtractChecked(wallDelta, monoDelta)
                } else {
                    subtractChecked(monoDelta, wallDelta)
                }
            if (drift == null || drift > MAX_WALL_JUMP_MS) {
                clearLocked()
                return null
            }
            if (anchor > Long.MAX_VALUE - monoDelta) {
                clearLocked()
                return null
            }
            return anchor + monoDelta
        }
    }

    fun offsetMs(
        localWallMs: Long = wallClockMs(),
        monoMs: Long = monoClockMs(),
    ): Long {
        val effective = effectiveServerNowMs(localWallMs, monoMs)
        return subtractChecked(effective, localWallMs) ?: 0L
    }

    /** Never extends expired sealed-sender certificate validity via a negative server offset. */
    fun sealedCertCheckNowMs(
        localWallMs: Long = wallClockMs(),
        monoMs: Long = monoClockMs(),
    ): Long = maxOf(localWallMs, effectiveServerNowMs(localWallMs, monoMs))

    companion object {
        val TRUSTED_HOST: String =
            CellRoutingPolicy.DEFAULT_BOOTSTRAP_BASE_URL.removePrefix("https://")
                .substringBefore('/')
                .substringBefore(':')
        val shared = ServerClock()
        const val MAX_RTT_MS = 10_000L
        const val MAX_WALL_JUMP_MS = 30_000L
        const val EXPLICIT_SAMPLE_PREFERENCE_MS = 10L * 60L * 1_000L
        const val MIN_PLAUSIBLE_SERVER_MS = 1_700_000_000_000L // 2023-11-14T22:13:20Z
        const val MAX_PLAUSIBLE_SERVER_MS = 4_102_444_800_000L // 2100-01-01T00:00:00Z

        private val RFC_1123_STRICT_FORMATTER: DateTimeFormatter =
            DateTimeFormatterBuilder()
                .parseCaseInsensitive()
                .appendPattern("EEE, d MMM uuuu HH:mm:ss zzz")
                .toFormatter(Locale.US)
                .withResolverStyle(ResolverStyle.STRICT)
                .withZone(ZoneOffset.UTC)

        private val RFC_850_FORMATTER: DateTimeFormatter =
            DateTimeFormatterBuilder()
                .appendPattern("EEEE, dd-MMM-")
                .appendValueReduced(ChronoField.YEAR, 2, 2, 1970)
                .appendPattern(" HH:mm:ss zzz")
                .toFormatter(Locale.US)
                .withResolverStyle(ResolverStyle.STRICT)
                .withZone(ZoneOffset.UTC)

        private val ASCTIME_FORMATTER: DateTimeFormatter =
            DateTimeFormatter.ofPattern("EEE MMM ppd HH:mm:ss uuuu", Locale.US)
                .withResolverStyle(ResolverStyle.STRICT)
                .withZone(ZoneOffset.UTC)

        private val HTTP_DATE_FORMATTERS: List<DateTimeFormatter> =
            listOf(RFC_1123_STRICT_FORMATTER, RFC_850_FORMATTER, ASCTIME_FORMATTER)

        fun defaultMonotonicNowMs(): Long =
            runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L).takeIf { it > 0L }
                ?: (System.nanoTime() / 1_000_000L)

        fun isStrictZeroAge(raw: String?): Boolean = raw?.trim() == "0"

        fun normalizedPort(url: HttpUrl): Int? {
            val port = url.port
            return if (port in 1..65535) port else null
        }

        fun parseHttpDateMs(headerValue: String?): Long? {
            val raw = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            for (formatter in HTTP_DATE_FORMATTERS) {
                val parsed =
                    try {
                        ZonedDateTime.parse(raw, formatter).toInstant().toEpochMilli()
                    } catch (_: RuntimeException) {
                        null
                    }
                if (parsed != null) return parsed
            }
            return null
        }

        fun parsePositiveOptionalLong(json: org.json.JSONObject, key: String): Long? {
            val value: Any? = json.opt(key)
            val parsed =
                when (value) {
                    is Long -> value
                    is Int -> value.toLong()
                    else -> null
                }
            return parsed?.takeIf { it > 0L }
        }

        internal fun subtractChecked(a: Long, b: Long): Long? {
            val result = a - b
            return if (((a xor b) and (a xor result)) < 0L) null else result
        }
    }
}
