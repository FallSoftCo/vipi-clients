package co.fallsoft.vipi

import co.fallsoft.vipi.app.shouldShowSettingsSignOut
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.auth.SignInProvider
import co.fallsoft.vipi.auth.buildSignInAuthorizationURLString
import co.fallsoft.vipi.auth.normalizeLoginHint
import co.fallsoft.vipi.auth.shouldShowReauthSignOut
import co.fallsoft.vipi.crypto.PrivateRecordKeyProvider
import co.fallsoft.vipi.crypto.PrivateRecordStorage
import co.fallsoft.vipi.crypto.PrivateRecords
import java.io.File
import java.nio.file.Files
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class A15bAuthEscapeHatchUnitTest {
    private val baseStart =
        "https://api.workos.com/user_management/authorize" +
            "?client_id=client_fixture" +
            "&redirect_uri=co.fallsoft.vipi%3A%2F%2Fauth%2Fcallback" +
            "&response_type=code" +
            "&state=state%2Bfixture" +
            "&code_challenge=challenge_fixture" +
            "&code_challenge_method=S256" +
            "&provider=old&provider=other" +
            "&max_age=90" +
            "&screen_hint=sign-up" +
            "&login_hint=stale%40example.com" +
            "&custom=one&custom=two#frag"

    @Test
    fun directOAuthSignInPreservesPkceAndOmitsAuthKitPromptsAndLoginHint() {
        val original = baseStart.toHttpUrl()
        for (provider in listOf(SignInProvider.GOOGLE, SignInProvider.APPLE)) {
            val result =
                buildSignInAuthorizationURLString(
                        start = baseStart,
                        provider = provider,
                        reauthenticate = false,
                        forceFreshPrompt = false,
                        loginHint = "learner@example.com",
                    )
                    .toHttpUrl()
            assertEquals(listOf(provider.workosProvider), result.queryParameterValues("provider"))
            assertTrue(result.queryParameterValues("max_age").isEmpty())
            assertTrue(result.queryParameterValues("screen_hint").isEmpty())
            assertTrue(result.queryParameterValues("login_hint").isEmpty())
            assertTrue(result.queryParameterValues("client_secret").isEmpty())
            for (name in
                listOf(
                    "client_id",
                    "redirect_uri",
                    "response_type",
                    "state",
                    "code_challenge",
                    "code_challenge_method",
                    "custom",
                )) {
                assertEquals(original.queryParameterValues(name), result.queryParameterValues(name))
            }
            assertEquals("state+fixture", result.queryParameter("state"))
            assertEquals(original.scheme, result.scheme)
            assertEquals(original.host, result.host)
            assertEquals(original.encodedPath, result.encodedPath)
            assertEquals("frag", result.fragment)
        }
    }

    @Test
    fun reauthenticateForcesAuthKitFreshFactorSelectionForEveryProvider() {
        for (provider in SignInProvider.entries) {
            val raw =
                buildSignInAuthorizationURLString(
                    start = baseStart,
                    provider = provider,
                    reauthenticate = true,
                    forceFreshPrompt = false,
                    loginHint = null,
                )
            val result = raw.toHttpUrl()
            assertEquals(listOf("authkit"), result.queryParameterValues("provider"))
            assertEquals(listOf("0"), result.queryParameterValues("max_age"))
            assertEquals(listOf("sign-in"), result.queryParameterValues("screen_hint"))
            assertTrue(result.queryParameterValues("login_hint").isEmpty())
            assertEquals("state+fixture", result.queryParameter("state"))
            assertEquals("challenge_fixture", result.queryParameter("code_challenge"))
            assertTrue(raw.contains("state=state%2Bfixture"))
        }
    }

    @Test
    fun emailBrowserFallbackEmitsFreshPromptAndNormalizedPercentEncodedLoginHint() {
        val raw =
            buildSignInAuthorizationURLString(
                start = baseStart,
                provider = SignInProvider.EMAIL,
                reauthenticate = false,
                forceFreshPrompt = true,
                loginHint = "  Alice+QA@Example.COM\n",
            )
        val result = raw.toHttpUrl()
        assertEquals(listOf("authkit"), result.queryParameterValues("provider"))
        assertEquals(listOf("0"), result.queryParameterValues("max_age"))
        assertEquals(listOf("sign-in"), result.queryParameterValues("screen_hint"))
        assertEquals(listOf("alice+qa@example.com"), result.queryParameterValues("login_hint"))
        assertTrue(
            "Plus signs in login_hint must stay percent-encoded so servers do not decode them as spaces",
            raw.contains("login_hint=alice%2Bqa%40example.com"),
        )
        assertTrue(raw.contains("state=state%2Bfixture"))
        assertEquals("co.fallsoft.vipi://auth/callback", result.queryParameter("redirect_uri"))
    }

    @Test
    fun normalizeLoginHintRejectsInvalidValuesAndPreventsQueryParameterInjection() {
        assertNull(normalizeLoginHint(null))
        assertNull(normalizeLoginHint(""))
        assertNull(normalizeLoginHint("   "))
        assertNull(normalizeLoginHint("not-an-email"))
        assertNull(normalizeLoginHint("bad email@example.com"))
        assertNull(normalizeLoginHint("alice\r\n@example.com"))
        assertNull(normalizeLoginHint("alice\u0000@example.com"))
        assertEquals("learner@example.org", normalizeLoginHint("  Learner@Example.org "))

        val injected =
            buildSignInAuthorizationURLString(
                    start = baseStart,
                    provider = SignInProvider.EMAIL,
                    reauthenticate = false,
                    forceFreshPrompt = true,
                    loginHint = "attacker@example.com&max_age=999",
                )
                .toHttpUrl()
        assertEquals(listOf("0"), injected.queryParameterValues("max_age"))
        assertEquals(
            listOf("attacker@example.com&max_age=999"),
            injected.queryParameterValues("login_hint"),
        )

        val invalidHint =
            buildSignInAuthorizationURLString(
                    start = baseStart,
                    provider = SignInProvider.EMAIL,
                    reauthenticate = false,
                    forceFreshPrompt = true,
                    loginHint = "bad\r\nheader@example.com",
                )
                .toHttpUrl()
        assertTrue(invalidHint.queryParameterValues("login_hint").isEmpty())
        assertEquals(listOf("0"), invalidHint.queryParameterValues("max_age"))
    }

    @Test
    fun signOutLocallyClearsSessionPendingAndMarksForceFreshAuthIdempotently() {
        val dir = Files.createTempDirectory("vipi-a15b-${UUID.randomUUID()}").toFile()
        try {
            val records = realTempRecords(dir)
            val authority = IdentityAuthority.FALLSOFT_VIPI_PRODUCTION
            records.write(
                "session",
                authority.tag(
                    JSONObject()
                        .put("userID", "user_a_fixture")
                        .put("accessToken", "synthetic-access")
                        .put("refreshToken", "synthetic-refresh")
                ),
            )
            records.write("pending-sign-in", authority.tag(JSONObject().put("state", "stale")))
            val keepAliveEvents = mutableListOf<Boolean>()
            val auth =
                Authentication(
                    appContextOrNull = null,
                    records = records,
                    ioDispatcher = Dispatchers.IO,
                    onKeepAliveChanged = { keepAliveEvents += it },
                )
            assertEquals("user_a_fixture", auth.userID)

            auth.signOutLocally()
            assertNull(auth.userID)
            assertNull(records.read("session"))
            assertNull(records.read("pending-sign-in"))
            assertEquals(
                true,
                records.read(Authentication.RECORD_FORCE_FRESH_AUTH)?.optBoolean("required"),
            )
            assertEquals(listOf(false), keepAliveEvents)

            // Idempotent repeat sign-out keeps force-fresh flag intact.
            auth.signOutLocally()
            assertNull(auth.userID)
            assertEquals(
                true,
                records.read(Authentication.RECORD_FORCE_FRESH_AUTH)?.optBoolean("required"),
            )
            assertEquals(listOf(false, false), keepAliveEvents)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun settingsSignOutVisibilityCoversNullUserIdWithProfileOrChat() {
        assertFalse(shouldShowSettingsSignOut(userID = null, hasProfile = false, hasChat = false))
        assertTrue(shouldShowSettingsSignOut(userID = null, hasProfile = true, hasChat = false))
        assertTrue(shouldShowSettingsSignOut(userID = "user_a", hasProfile = true, hasChat = false))
        assertTrue(shouldShowSettingsSignOut(userID = "user_a", hasProfile = true, hasChat = true))
        assertTrue(shouldShowSettingsSignOut(userID = null, hasProfile = false, hasChat = true))
        assertTrue(shouldShowSettingsSignOut(userID = null, hasProfile = true, hasChat = true))
        assertTrue(
            shouldShowSettingsSignOut(userID = "user_a", hasProfile = false, hasChat = false)
        )
    }

    @Test
    fun reauthenticationCardSignOutVisibilityRequiresChatReauthAndAction() {
        assertTrue(
            shouldShowReauthSignOut(
                hasChat = true,
                needsReauthentication = true,
                hasSignOutAction = true,
            )
        )
        assertFalse(
            shouldShowReauthSignOut(
                hasChat = false,
                needsReauthentication = true,
                hasSignOutAction = true,
            )
        )
        assertFalse(
            shouldShowReauthSignOut(
                hasChat = true,
                needsReauthentication = false,
                hasSignOutAction = true,
            )
        )
        assertFalse(
            shouldShowReauthSignOut(
                hasChat = true,
                needsReauthentication = true,
                hasSignOutAction = false,
            )
        )
    }

    private fun realTempRecords(dir: File): PrivateRecords {
        val keys = ConcurrentHashMap<String, SecretKey>()
        val keyProvider =
            object : PrivateRecordKeyProvider {
                override fun getKey(alias: String): SecretKey? = keys[alias]

                override fun generateKey(alias: String): SecretKey =
                    keys.computeIfAbsent(alias) {
                        KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
                    }

                override fun deleteKey(alias: String) {
                    keys.remove(alias)
                }
            }
        val storage =
            object : PrivateRecordStorage {
                override fun readAtomic(baseFile: File): ByteArray = baseFile.readBytes()

                override fun writeAtomic(
                    baseFile: File,
                    bytes: ByteArray,
                    syncDirectory: () -> Unit,
                ) {
                    baseFile.parentFile?.mkdirs()
                    val temp = File(baseFile.parentFile, "${baseFile.name}.tmp")
                    temp.writeBytes(bytes)
                    check(temp.renameTo(baseFile))
                    syncDirectory()
                }

                override fun syncDirectory(directory: File) = Unit
            }
        return PrivateRecords(
            directory = File(dir, "private-records"),
            keyProvider = keyProvider,
            storage = storage,
        )
    }
}
