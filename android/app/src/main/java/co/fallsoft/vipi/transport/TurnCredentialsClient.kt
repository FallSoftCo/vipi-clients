package co.fallsoft.vipi.transport

import java.io.IOException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

/** Validated ICE server configuration returned by `POST /v1/calls/turn-credentials`. */
internal data class IceServerConfig(
    val urls: List<String>,
    val username: String? = null,
    val credential: String? = null,
)

internal data class TurnCredentialsResult(
    val iceServers: List<IceServerConfig>,
    val ttlSeconds: Int,
    val fromFallback: Boolean,
)

/**
 * Ephemeral TURN/STUN credential client for `POST /v1/calls/turn-credentials`.
 *
 * Security & resilience invariants:
 * - Strictly allows only `stun:`, `stuns:`, `turn:`, and `turns:` URIs.
 * - Gracefully degrades to public STUN fallback if the relay returns `503` (TURN unconfigured),
 *   `404`, or encounters a transient network error, so P2P voice calling never crashes.
 */
internal object TurnCredentialsClient {
    const val ENDPOINT_PATH = "/v1/calls/turn-credentials"
    const val DEFAULT_TTL_SECONDS = 3_600
    private const val MIN_TTL_SECONDS = 60
    private const val MAX_TTL_SECONDS = 86_400
    private const val MAX_URL_LENGTH = 512

    private val ALLOWED_SCHEMES = listOf("stun:", "stuns:", "turn:", "turns:")

    fun fallbackResult(): TurnCredentialsResult =
        TurnCredentialsResult(
            iceServers =
                listOf(
                    IceServerConfig(
                        urls =
                            listOf("stun:stun.cloudflare.com:3478", "stun:stun.l.google.com:19302")
                    )
                ),
            ttlSeconds = DEFAULT_TTL_SECONDS,
            fromFallback = true,
        )

    suspend fun fetch(transport: ChatTransport, device: DeviceCredential): TurnCredentialsResult {
        return try {
            val raw = transport.request("POST", ENDPOINT_PATH, JSONObject(), device)
            parseResponse(raw) ?: fallbackResult()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: ServiceFailure) {
            if (failure.status in setOf(404, 502, 503, 504) || failure.status >= 500) {
                fallbackResult()
            } else {
                fallbackResult()
            }
        } catch (_: IOException) {
            fallbackResult()
        } catch (_: Exception) {
            fallbackResult()
        }
    }

    fun parseResponse(json: JSONObject): TurnCredentialsResult? {
        val rawServers =
            json.optJSONArray("ice_servers") ?: json.optJSONArray("iceServers") ?: return null
        val parsed = ArrayList<IceServerConfig>(rawServers.length())
        for (i in 0 until rawServers.length()) {
            val entry = rawServers.optJSONObject(i) ?: continue
            val urls = extractValidUrls(entry)
            if (urls.isEmpty()) continue
            val username =
                entry.optString("username", "").trim().takeIf {
                    it.isNotEmpty() && it.length <= 512 && it.none(Char::isISOControl)
                }
            val credential =
                entry.optString("credential", "").trim().takeIf {
                    it.isNotEmpty() && it.length <= 512 && it.none(Char::isISOControl)
                }
            parsed.add(IceServerConfig(urls = urls, username = username, credential = credential))
        }
        if (parsed.isEmpty()) return null
        val rawTtl =
            when {
                json.has("ttl_seconds") && !json.isNull("ttl_seconds") ->
                    json.optInt("ttl_seconds", DEFAULT_TTL_SECONDS)
                json.has("ttl") && !json.isNull("ttl") -> json.optInt("ttl", DEFAULT_TTL_SECONDS)
                else -> DEFAULT_TTL_SECONDS
            }
        return TurnCredentialsResult(
            iceServers = parsed,
            ttlSeconds = rawTtl.coerceIn(MIN_TTL_SECONDS, MAX_TTL_SECONDS),
            fromFallback = false,
        )
    }

    private fun extractValidUrls(entry: JSONObject): List<String> {
        val raw =
            when {
                entry.has("urls") && !entry.isNull("urls") -> entry.opt("urls")
                entry.has("url") && !entry.isNull("url") -> entry.opt("url")
                else -> null
            } ?: return emptyList()
        val candidates =
            when (raw) {
                is JSONArray -> (0 until raw.length()).mapNotNull { raw.optString(it, null) }
                is String -> listOf(raw)
                else -> emptyList()
            }
        return candidates.mapNotNull(::validateIceUrl).distinct()
    }

    internal fun validateIceUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > MAX_URL_LENGTH) return null
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
        val lower = trimmed.lowercase()
        if (ALLOWED_SCHEMES.none { lower.startsWith(it) }) return null
        return trimmed
    }
}
