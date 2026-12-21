package co.fallsoft.vipi.auth

import android.net.Uri
import co.fallsoft.vipi.BuildConfig
import java.io.IOException
import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject

/** EMAIL opens hosted AuthKit, which also offers the environment's enabled providers. */
enum class SignInProvider(internal val workosProvider: String) {
    EMAIL("authkit"),
    GOOGLE("GoogleOAuth"),
    APPLE("AppleOAuth"),
}

/** Only reviewed authorities may receive a stored verifier or refresh token. */
internal enum class IdentityAuthority(val recordID: String, val clientID: String) {
    VIPI_PRODUCTION("vipi-production", "client_01M6VYVQQ9GWVNS95DFGABXEW9"),
    VIPI_STAGING("vipi-staging", "client_01M5S2CDSQ8F7FEX26G3CY9VS1"),
    FALLSOFT_VIPI_PRODUCTION("fallsoft-vipi-production", "client_01M7N9Y2DGSJJVT1ZV6TY7DTZ4");

    fun tag(record: JSONObject): JSONObject =
        record.put("formatVersion", 2).put("authority", recordID).put("clientID", clientID)

    companion object {
        // Older encrypted records contain no authority metadata. A future build
        // must not reinterpret those records as its newly configured authority.
        val legacy: IdentityAuthority
            get() =
                if (BuildConfig.DEBUG && BuildConfig.WORKOS_CLIENT_ID == VIPI_STAGING.clientID)
                    VIPI_STAGING
                else VIPI_PRODUCTION

        fun configured(clientID: String): IdentityAuthority =
            entries.singleOrNull { it.clientID == clientID }
                ?: throw IOException("Unknown sign-in authority")

        fun forSignIn(
            saved: IdentityAuthority?,
            hasExpectedUser: Boolean,
            configuredClientID: String,
        ): IdentityAuthority =
            saved ?: if (hasExpectedUser) legacy else configured(configuredClientID)

        fun read(
            record: JSONObject,
            legacyAuthority: IdentityAuthority = legacy,
        ): IdentityAuthority {
            if (!record.has("formatVersion") && !record.has("authority") && !record.has("clientID"))
                return legacyAuthority
            require(record.get("formatVersion") == 2) { "Unsupported sign-in record" }
            val authority =
                entries.singleOrNull { it.recordID == record.getString("authority") }
                    ?: throw IOException("Unknown sign-in authority")
            require(record.getString("clientID") == authority.clientID) {
                "Sign-in authority mismatch"
            }
            return authority
        }
    }
}

private val LOGIN_HINT_EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

internal fun normalizeLoginHint(email: String?): String? {
    val normalized =
        email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() } ?: return null
    if (normalized.any { it.isISOControl() }) return null
    return normalized.takeIf { LOGIN_HINT_EMAIL_PATTERN.matches(it) }
}

internal fun buildSignInAuthorizationURLString(
    start: String,
    provider: SignInProvider,
    reauthenticate: Boolean,
    forceFreshPrompt: Boolean = false,
    loginHint: String? = null,
): String {
    val original = start.toHttpUrl()
    val builder = original.newBuilder().query(null)
    val strippedParams = setOf("provider", "max_age", "screen_hint", "login_hint")
    for (index in 0 until original.querySize) {
        val name = original.queryParameterName(index)
        if (name !in strippedParams) {
            builder.addQueryParameter(name, original.queryParameterValue(index))
        }
    }
    // Fresh same-account authentication must go through AuthKit's factor selection.
    // A direct upstream OAuth session is not proof of recent authentication.
    val effectiveProvider = if (reauthenticate) "authkit" else provider.workosProvider
    builder.addQueryParameter("provider", effectiveProvider)
    if (reauthenticate || forceFreshPrompt) {
        builder.addQueryParameter("max_age", "0").addQueryParameter("screen_hint", "sign-in")
    }
    if (effectiveProvider == "authkit") {
        normalizeLoginHint(loginHint)?.let { hint ->
            builder.addQueryParameter("login_hint", hint)
        }
    }
    return builder.build().toString()
}

internal fun signInAuthorizationURL(
    start: String,
    provider: SignInProvider,
    reauthenticate: Boolean,
    forceFreshPrompt: Boolean = false,
    loginHint: String? = null,
): Uri =
    Uri.parse(
        buildSignInAuthorizationURLString(
            start = start,
            provider = provider,
            reauthenticate = reauthenticate,
            forceFreshPrompt = forceFreshPrompt,
            loginHint = loginHint,
        )
    )

private val PERMANENT_WORKOS_ERRORS = setOf("invalid_grant", "invalid_token", "session_expired")

internal fun parseWorkOsExchangeResponse(statusCode: Int, bodyText: String): JSONObject {
    if (statusCode in 200..299) {
        return JSONObject(bodyText)
    }
    if (statusCode == 401) throw Authentication.SignInRequired()
    if (statusCode == 400) {
        val json = runCatching {
            if (bodyText.isBlank()) null else JSONObject(bodyText)
        }
            .getOrNull()
        val topError =
            json
                ?.takeIf { !it.isNull("error") && it.optJSONObject("error") == null }
                ?.optString("error", "")
                ?.trim()
                ?.lowercase(Locale.ROOT)
                .orEmpty()
        val nestedCode =
            json
                ?.optJSONObject("error")
                ?.takeIf { !it.isNull("code") }
                ?.optString("code", "")
                ?.trim()
                ?.lowercase(Locale.ROOT)
                .orEmpty()
        val topCode =
            json
                ?.takeIf { !it.isNull("code") }
                ?.optString("code", "")
                ?.trim()
                ?.lowercase(Locale.ROOT)
                .orEmpty()
        if (
            topError in PERMANENT_WORKOS_ERRORS ||
                nestedCode in PERMANENT_WORKOS_ERRORS ||
                topCode in PERMANENT_WORKOS_ERRORS
        ) {
            throw Authentication.SignInRequired()
        }
    }
    throw Authentication.ExchangeFailure(statusCode)
}
