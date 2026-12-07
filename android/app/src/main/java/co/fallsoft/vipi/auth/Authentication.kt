package co.fallsoft.vipi.auth

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.BuildConfig
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.transport.DeviceCredential
import com.workos.android.helpers.PublicClient
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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

internal fun signInAuthorizationURL(
    start: String,
    provider: SignInProvider,
    reauthenticate: Boolean,
): Uri {
    val original = Uri.parse(start)
    val builder = original.buildUpon().clearQuery()
    for (name in original.queryParameterNames) {
        if (name !in setOf("provider", "max_age", "screen_hint")) {
            for (value in original.getQueryParameters(name)) builder.appendQueryParameter(
                name,
                value,
            )
        }
    }
    // Fresh same-account authentication must go through AuthKit's factor selection.
    // A direct upstream OAuth session is not proof of recent authentication.
    builder.appendQueryParameter(
        "provider",
        if (reauthenticate) "authkit" else provider.workosProvider,
    )
    if (reauthenticate)
        builder.appendQueryParameter("max_age", "0").appendQueryParameter("screen_hint", "sign-in")
    return builder.build()
}

/**
 * Owns WorkOS public PKCE sign-in, Keystore-encrypted session tokens, serialized token refresh, and
 * account-binding guards. Threading: mutable UI state and refresh serialization run on
 * `Dispatchers.Main.immediate`; network exchanges run on `Dispatchers.IO`. Failure guarantee:
 * consumes pending PKCE verifiers before suspension and fails closed on authority/subject mismatch.
 */
class Authentication(context: Context) {
    internal val appContext = context.applicationContext
    internal val application = context.applicationContext

    class SignInRequired : Exception("Sign-in required")

    internal val records = PrivateRecords(context)
    private val callback = "co.fallsoft.vipi://auth/callback"
    private val refreshLock = Mutex()
    internal var generation = UUID.randomUUID()

    private class ExchangeFailure(val status: Int) : IOException("Sign-in service unavailable")

    internal val publicHTTP =
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    var userID by
        mutableStateOf(
            runCatching {
                records.read("session")?.let {
                    IdentityAuthority.read(it)
                    it.getString("userID")
                }
            }
                .getOrNull()
        )
        internal set

    var busy by mutableStateOf(false)
        internal set

    var error by mutableStateOf<String?>(null)
        internal set

    var signInRevision by mutableStateOf(0)
        internal set

    internal fun activateLinkedSubject(nextUser: String) {
        generation = UUID.randomUUID()
        userID = nextUser
        signInRevision++
    }

    internal val canLinkFallsoft: Boolean
        get() {
            // Observe successful same-user reauthentication/activation as well.
            signInRevision
            return runCatching {
                    records.read("session")?.let {
                        IdentityAuthority.read(it) == IdentityAuthority.VIPI_PRODUCTION &&
                            it.getString("userID") == userID
                    } == true
                }
                .getOrDefault(false)
        }

    internal var qualificationSignInLaunch: ((Uri) -> Unit)? = null
        set(value) {
            check(BuildConfig.DEBUG)
            field = value
        }

    internal fun launchSignIn(
        context: Context,
        authority: IdentityAuthority,
        expectedUser: String?,
        provider: SignInProvider,
        link: IdentityLinkIntent? = null,
        sourceLink: IdentityLinkIntent? = null,
    ) {
        val start = PublicClient.create(authority.clientID).getAuthorizationUrlWithPkce(callback)
        val pending =
            authority.tag(
                JSONObject()
                    .put("state", start.state)
                    .put("verifier", start.codeVerifier)
                    .put("createdAt", System.currentTimeMillis())
                    .put("expectedUser", expectedUser)
            )
        link?.let { pending.put("link", it.json()) }
        sourceLink?.let { pending.put("sourceLink", it.json()) }
        records.write("pending-sign-in", pending)
        val url =
            signInAuthorizationURL(
                start.url,
                provider,
                reauthenticate = expectedUser != null || link != null,
            )
        qualificationSignInLaunch?.let {
            check(BuildConfig.DEBUG)
            it(url)
            return
        }
        val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
        if (context !is Activity) tab.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        tab.launchUrl(context, url)
    }

    fun signIn(
        context: Context,
        expectedUser: String? = null,
        provider: SignInProvider = SignInProvider.EMAIL,
    ) {
        if (busy) return
        error = null
        try {
            val saved = records.read("session")
            val authority =
                IdentityAuthority.forSignIn(
                    saved?.let { IdentityAuthority.read(it) },
                    expectedUser != null,
                    BuildConfig.WORKOS_CLIENT_ID,
                )
            if (saved != null) require(saved.getString("userID") == userID)
            val boundUser = expectedUser ?: userID
            launchSignIn(context, authority, boundUser, provider)
        } catch (_: Exception) {
            records.remove("pending-sign-in")
            error = appContext.getString(R.string.auth_open_browser_failed)
        }
    }

    /** Explicit migration only; ordinary sign-in never links or replaces accounts. */
    internal fun beginFallsoftLink(context: Context, accountID: UUID, device: DeviceCredential) =
        startFallsoftLinkFlow(context, accountID, device)

    suspend fun complete(uri: Uri) {
        val intent = consumeSignIn(uri) ?: return
        try {
            val current = requireNotNull(records.read("session"))
            require(
                IdentityAuthority.read(current) == IdentityAuthority.VIPI_PRODUCTION &&
                    current.getString("userID") == intent.oldUserID &&
                    userID == intent.oldUserID
            )
            launchSignIn(
                appContext,
                IdentityAuthority.FALLSOFT_VIPI_PRODUCTION,
                null,
                SignInProvider.EMAIL,
                link = intent,
            )
        } catch (_: Exception) {
            records.remove("pending-sign-in")
            error = appContext.getString(R.string.auth_open_browser_failed)
        }
    }

    private suspend fun consumeSignIn(uri: Uri): IdentityLinkIntent? {
        if (
            uri.scheme != "co.fallsoft.vipi" ||
                uri.host != "auth" ||
                uri.path != "/callback" ||
                uri.port != -1 ||
                uri.userInfo != null ||
                uri.fragment != null ||
                busy
        )
            return null
        busy = true
        error = null
        var stage = "pending-state"
        try {
            val pending = records.read("pending-sign-in") ?: return null
            // Consume before any suspension; a second callback cannot exchange the same verifier.
            records.remove("pending-sign-in")
            val authority = IdentityAuthority.read(pending)
            val sourceLink = pending.optJSONObject("sourceLink")?.let(IdentityLinkIntent::parse)
            require(
                sourceLink == null ||
                    (!pending.has("link") &&
                        authority == IdentityAuthority.VIPI_PRODUCTION &&
                        pending.optString("expectedUser") == sourceLink.oldUserID)
            )
            stage = "callback-age"
            val ageMs = System.currentTimeMillis() - pending.getLong("createdAt")
            if (ageMs >= 600_000) {
                error = appContext.getString(R.string.sign_in_attempt_expired)
                return null
            }
            require(ageMs >= 0)
            stage = "callback-state"
            require(uri.getQueryParameters("state").singleOrNull() == pending.getString("state"))
            stage = "callback-code"
            val code =
                requireNotNull(
                    uri.getQueryParameters("code").singleOrNull()?.takeIf { it.isNotBlank() }
                )
            val started = generation
            stage = "public-pkce-exchange"
            // WorkOS Android 0.4.0's PublicClient serializes client_secret="".
            // Public PKCE must omit that field; the provider rejects it with 422.
            // Exchange once, using the original browser flow's saved verifier.
            val result =
                exchange(
                    JSONObject()
                        .put("client_id", authority.clientID)
                        .put("grant_type", "authorization_code")
                        .put("code", code)
                        .put("code_verifier", pending.getString("verifier"))
                )
            val resultUser = result.getJSONObject("user").getString("id")
            stage = "account-binding"
            if (started != generation) throw SignInRequired()
            pending.optJSONObject("link")?.let { link ->
                require(authority == IdentityAuthority.FALLSOFT_VIPI_PRODUCTION)
                val intent = IdentityLinkIntent.parse(link)
                require(
                    intent.expectedSharedUser == null || intent.expectedSharedUser == resultUser
                )
                val current = requireNotNull(records.read("session"))
                require(
                    IdentityAuthority.read(current) == IdentityAuthority.VIPI_PRODUCTION &&
                        current.getString("userID") == intent.oldUserID &&
                        userID == intent.oldUserID
                )
                val journal =
                    IdentityLinkJournal(intent, sessionRecord(result, resultUser, authority))
                records.write("pending-identity-link", journal.json())
                finishFallsoftLink(journal, started)
                return null
            }
            if (pending.has("expectedUser") && pending.getString("expectedUser") != resultUser) {
                error = appContext.getString(R.string.auth_same_account_required)
                return null
            }
            val existing = records.read("session")
            if (
                existing != null &&
                    (IdentityAuthority.read(existing) != authority ||
                        existing.getString("userID") != resultUser)
            ) {
                error = appContext.getString(R.string.auth_same_account_required)
                return null
            }
            stage = "private-session-save"
            if (userID != resultUser) PrivateSpeechCache.erase(application)
            records.write("session", sessionRecord(result, resultUser, authority))
            generation = UUID.randomUUID()
            userID = resultUser
            signInRevision++
            if (sourceLink != null) return sourceLink
        } catch (error: CancellationException) {
            throw error
        } catch (failure: Exception) {
            // Debug qualification gets a bounded category, never exception text,
            // callback URLs, authorization codes, tokens or provider payloads.
            if (BuildConfig.DEBUG)
                Log.w(
                    "VipiAuth",
                    "Sign-in failed at $stage (${failure.javaClass.simpleName}, HTTP ${(failure as? ExchangeFailure)?.status ?: 0})",
                )
            error = appContext.getString(R.string.auth_verify_failed)
        } finally {
            busy = false
        }
        return null
    }

    internal suspend fun resumeFallsoftLink() = resumePendingFallsoftLink()

    internal var qualificationLinkRequest:
        (suspend (String, String, JSONObject?, String, DeviceCredential) -> JSONObject)? =
        null
        set(value) {
            check(BuildConfig.DEBUG)
            field = value
        }

    suspend fun accessToken(expectedUser: String, rejected: String? = null): String =
        withContext(Dispatchers.Main.immediate) {
            refreshLock.withLock {
                val current = records.read("session") ?: throw SignInRequired()
                val authority = IdentityAuthority.read(current)
                if (current.getString("userID") != expectedUser || userID != expectedUser)
                    throw SignInRequired()
                val token = current.getString("accessToken")
                if (rejected == null || token != rejected) return@withLock token
                val started = generation
                // The pinned Android SDK has no public-client refresh helper. Use
                // WorkOS's public refresh endpoint without any client secret.
                val result =
                    exchange(
                        JSONObject()
                            .put("client_id", authority.clientID)
                            .put("grant_type", "refresh_token")
                            .put("refresh_token", current.getString("refreshToken"))
                    )
                if (
                    generation != started ||
                        userID != expectedUser ||
                        result.getJSONObject("user").getString("id") != expectedUser
                )
                    throw SignInRequired()
                val next = sessionRecord(result, expectedUser, authority)
                records.write("session", next)
                next.getString("accessToken")
            }
        }

    internal var qualificationExchange: (suspend (JSONObject) -> JSONObject)? = null
        set(value) {
            check(BuildConfig.DEBUG)
            field = value
        }

    private suspend fun exchange(fields: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            qualificationExchange?.let {
                check(BuildConfig.DEBUG)
                return@withContext it(fields)
            }
            val body = fields.toString().toRequestBody("application/json".toMediaType())
            publicHTTP
                .newCall(
                    Request.Builder()
                        .url("https://api.workos.com/user_management/authenticate")
                        .post(body)
                        .build()
                )
                .execute()
                .use { response ->
                    if (response.code in setOf(400, 401, 403)) throw SignInRequired()
                    if (!response.isSuccessful) throw ExchangeFailure(response.code)
                    val source = requireNotNull(response.body).source()
                    source.request(65_537)
                    require(source.buffer.size <= 65_536)
                    JSONObject(source.readUtf8())
                }
        }

    internal fun sessionRecord(
        result: JSONObject,
        subject: String,
        authority: IdentityAuthority,
    ): JSONObject {
        require(subject.startsWith("user_") && subject.length <= 128)
        val access =
            result.getString("access_token").also {
                require(it.isNotBlank() && it.length <= 32_768)
            }
        val refresh =
            result.getString("refresh_token").also {
                require(it.isNotBlank() && it.length <= 16_384)
            }
        return authority.tag(
            JSONObject()
                .put("userID", subject)
                .put("accessToken", access)
                .put("refreshToken", refresh)
        )
    }

    internal fun isCurrentAccount(expected: String): Boolean = runCatching {
        records.read("session")?.let {
            IdentityAuthority.read(it)
            it.getString("userID") == expected
        } == true
    }
        .getOrDefault(false)

    fun signOutLocally() {
        PushDelivery.clearPosted(application)
        generation = UUID.randomUUID()
        PrivateSpeechCache.erase(application)
        records.remove("session")
        records.remove("pending-sign-in")
        records.remove("pending-identity-link")
        userID = null
        signInRevision++
    }
}
