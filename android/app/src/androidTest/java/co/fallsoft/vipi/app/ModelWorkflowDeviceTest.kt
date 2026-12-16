package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.ChatThread
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/**
 * Preserved invitation ownership/routing assertions. Controlled transport; commerce is forbidden.
 */
class ModelWorkflowDeviceTest {
    @Test
    fun invitationSurvivesSetupAndRelaunchWithoutSendingOrBuying(): Unit =
        runBlocking(Dispatchers.Main) {
            Fixture().use { f ->
                val model = f.model()
                assertTrue(model.acceptInvitation("https://api.mambovipi.app/invite/Alice_123"))
                assertEquals(Screen.HOME, model.screen)
                assertEquals("alice_123", model.invitationUsername)
                assertFalse(
                    model.acceptInvitation("co.fallsoft.vipi://auth/callback?code=unchanged")
                )
                f.clearModels()
                val reopened = f.model()
                assertEquals("alice_123", reopened.invitationUsername)
                reopened.activateChats()
                assertEquals(Screen.PROFILE, reopened.screen)
                reopened.chat!!.createProfile("first_user", "First User")
                reopened.navigate(Screen.HOME)
                assertEquals(Screen.NEW_CHAT, reopened.screen)
                assertEquals("alice_123", reopened.invitationUsername)
                assertEquals(0, f.botPosts)
                assertTrue(reopened.chat!!.threads.isEmpty())
                reopened.back()
                assertEquals(Screen.HOME, reopened.screen)
                assertNull(reopened.invitationUsername)
                f.clearModels()
                assertNull(f.model().invitationUsername)
            }
        }

    @Test
    fun newInvitationOnReadyAccountPrefillsSearchAndInvalidLinkDoesNotReplaceIt(): Unit =
        runBlocking(Dispatchers.Main) {
            Fixture(profileExists = true).use { f ->
                val model = f.model()
                model.activateChats()
                assertTrue(model.acceptInvitation("co.fallsoft.vipi://invite/friend_one"))
                assertEquals(Screen.NEW_CHAT, model.screen)
                assertFalse(model.acceptInvitation("https://evil.example/invite/friend_two"))
                assertEquals("friend_one", model.invitationUsername)
                assertTrue(model.acceptInvitation("https://api.mambovipi.app/invite/friend_two"))
                assertEquals("friend_two", model.invitationUsername)
                assertEquals(0, f.botPosts)
                assertTrue(model.chat!!.threads.isEmpty())
                model.openConversation(UUID.randomUUID())
                assertNull(model.invitationUsername)
            }
        }

    @Test
    fun tokenSurvivesProfileSetupAndCommitsExactlyOneEmptyConversation() =
        runBlocking(Dispatchers.Main) {
            Fixture().use { f ->
                PrivateRecords(f.application).remove("session")
                val first = f.model()
                assertNull(first.authentication.userID)
                first.readInstallInvitation { "vipi_invite=" + "b".repeat(43) }
                val token = "a".repeat(43)
                val url = "https://api.mambovipi.app/invite/join/$token"
                assertTrue(first.acceptInvitation(url))
                first.readInstallInvitation { error("Fresh explicit invitation takes priority") }
                first.activateChats()
                first.continueInvitation()
                assertEquals(Screen.WELCOME, first.screen)
                assertNull(first.pendingInvitation?.owner)
                assertTrue(f.claims.isEmpty())
                f.clearModels()
                f.signIn()
                val model = f.model()
                model.activateChats()
                model.continueInvitation()
                assertEquals(Screen.PROFILE, model.screen)
                assertEquals(model.authentication.userID, model.pendingInvitation?.owner)
                assertTrue(f.claims.isEmpty())
                model.chat!!.createProfile("first_user", "First User")
                model.navigate(Screen.HOME)
                f.claimFailure = ServiceFailure(429, "rate_limited")
                model.continueInvitation()
                assertEquals(R.string.invitation_try_again, model.invitationError)
                assertEquals(token, model.pendingInvitation?.token)
                model.dismissInvitationError(false)
                f.claimFailure = null
                model.continueInvitation()
                assertEquals(f.inviter.id, model.selectedPeer)
                assertEquals(Screen.CONVERSATION, model.screen)
                assertEquals(listOf(token, token), f.claims)
                assertNull(model.pendingInvitation)
                assertEquals(f.inviter, model.chat!!.contacts[f.inviter.id])
                assertEquals(ChatThread(f.inviter.id, null, 0), model.chat!!.threads.single())
                f.clearModels()
                val reopened = f.model()
                reopened.activateChats()
                assertNull(reopened.pendingInvitation)
                assertEquals(f.inviter, reopened.chat!!.contacts[f.inviter.id])
                assertEquals(ChatThread(f.inviter.id, null, 0), reopened.chat!!.threads.single())
                assertTrue(reopened.acceptInvitation(url))
                reopened.continueInvitation()
                val chat = requireNotNull(reopened.chat)
                assertEquals(1, chat.threads.size)
                val message =
                    ChatEnvelope(
                        UUID.randomUUID(),
                        f.inviter.id,
                        f.account,
                        1234,
                        1,
                        byteArrayOf(1),
                    )
                val vault = requireNotNull(chat.streakVault)
                vault.transaction {
                    vault.put(
                        "incoming",
                        message.id.toString(),
                        StoredChat(message, "Earlier message", "delivered").encode(),
                    )
                    ConversationHistory.record(
                        vault,
                        "incoming",
                        message.id,
                        f.inviter.id,
                        message.createdAt,
                        unread = true,
                    )
                }
                chat.saveInvitedFriend(f.inviter)
                val thread = chat.threads.single()
                assertEquals(message.id, thread.latest?.id)
                assertEquals("Earlier message", thread.latest?.text)
                assertEquals(1, thread.unread)
                assertEquals(0, f.botPosts)
            }
        }

    @Test
    fun everyShareMintsANewInvitationAndIncludesTheUsernameFallback() =
        runBlocking(Dispatchers.Main) {
            Fixture(profileExists = true).use { f ->
                val model = f.model()
                model.activateChats()
                val first = model.personalInvitationText(f.application)
                val second = model.personalInvitationText(f.application)
                assertTrue(first.contains("@first_user"))
                assertTrue(first.contains("/invite/join/" + "a".repeat(43)))
                assertTrue(second.contains("/invite/join/" + "b".repeat(43)))
                assertEquals(2, f.mints)
                assertTrue(f.claims.isEmpty())
            }
        }

    @Test
    fun legacyShareOnlyWhenMintEndpointIsMissingOrDisabled() =
        runBlocking(Dispatchers.Main) {
            Fixture(profileExists = true).use { f ->
                val model = f.model()
                model.activateChats()
                for (failure in
                    listOf(
                        ServiceFailure(404, "invitation_endpoint_missing"),
                        ServiceFailure(503, "invitations_unavailable"),
                    )) {
                    f.mintFailure = failure
                    val draft = model.personalInvitationText(f.application)
                    assertTrue(draft.contains("@first_user"))
                    assertTrue(draft.endsWith("https://api.mambovipi.app/invite/first_user"))
                }
                for (failure in
                    listOf(
                        ServiceFailure(404, "profile_required"),
                        ServiceFailure(429, "rate_limited"),
                        ServiceFailure(503, "service_unavailable"),
                        java.io.IOException("offline"),
                    )) {
                    f.mintFailure = failure
                    assertSame(
                        failure,
                        runCatching { model.personalInvitationText(f.application) }
                            .exceptionOrNull(),
                    )
                }
                assertTrue(f.claims.isEmpty())
            }
        }

    @Test
    fun oldFastApiMissingRouteIsDistinguishedFromAnInvitationHandler404() =
        runBlocking(Dispatchers.Main) {
            Fixture(profileExists = true).use { f ->
                val auth = f.model().authentication
                java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use {
                    server ->
                    server.soTimeout = 5_000
                    val client =
                        ServiceClient(
                            auth,
                            requireNotNull(auth.userID),
                            "http://127.0.0.1:${server.localPort}",
                        )
                    for ((body, code) in
                        listOf(
                            """{"detail":"Not Found"}""" to "invitation_endpoint_missing",
                            """{"error":"profile_required"}""" to "profile_required",
                        )) {
                        val reply =
                            async(Dispatchers.IO) {
                                server.accept().use { socket ->
                                    socket.soTimeout = 5_000
                                    val request = socket.getInputStream().bufferedReader()
                                    assertEquals(
                                        "POST /v1/invitations HTTP/1.1",
                                        request.readLine(),
                                    )
                                    while (!request.readLine().isNullOrEmpty()) {
                                        /* headers */
                                    }
                                    val response =
                                        "HTTP/1.1 404 Not Found\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                                    socket
                                        .getOutputStream()
                                        .write(response.toByteArray(Charsets.US_ASCII))
                                }
                            }
                        val failure =
                            runCatching { client.request("POST", "/v1/invitations") }
                                .exceptionOrNull() as ServiceFailure
                        assertEquals(404, failure.status)
                        assertEquals(code, failure.code)
                        reply.await()
                    }
                }
            }
        }

    @Test
    fun directLinkWinsWhenPlayReturnsLaterAndStaysConsumedAfterRelaunch() =
        runBlocking(Dispatchers.Main) {
            Fixture().use { f ->
                val direct = "e".repeat(43)
                val model = f.model()
                model.readInstallInvitation {
                    assertTrue(
                        model.acceptInvitation("https://api.mambovipi.app/invite/join/$direct")
                    )
                    "vipi_invite=" + "d".repeat(43)
                }
                f.clearModels()
                val next = f.model()
                next.readInstallInvitation { error("Install referrer already handled") }
                assertEquals(direct, next.pendingInvitation?.token)
            }
        }

    @Test
    fun expiredInviteClearsAndPendingInviteCannotMoveAccounts() =
        runBlocking(Dispatchers.Main) {
            Fixture(profileExists = true).use { f ->
                val token = "c".repeat(43)
                val url = "https://api.mambovipi.app/invite/join/$token"
                val model = f.model()
                model.activateChats()
                model.acceptInvitation(url)
                f.claimFailure = ServiceFailure(404, "invite_unavailable")
                model.continueInvitation()
                assertNull(model.pendingInvitation)
                assertEquals(R.string.invitation_unavailable, model.invitationError)
                assertTrue(model.chat!!.threads.isEmpty())
                model.acceptInvitation(url)
                f.clearModels()
                f.signIn("another-invitee")
                val other = f.model()
                other.continueInvitation()
                assertNull(other.pendingInvitation)
                assertNull(other.selectedPeer)
                assertEquals(listOf(token), f.claims)
            }
        }

    private class Fixture(var profileExists: Boolean = false) : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        private val prefix = "model-workflow-${UUID.randomUUID()}-"
        private val root = File(base.cacheDir, prefix).apply { check(mkdirs()) }
        private val preferences = mutableSetOf<String>()
        val application =
            object : Application() {
                init {
                    attachBaseContext(base)
                }

                override fun getApplicationContext(): Context = this

                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }

                override fun getFilesDir() = File(root, "files").apply { mkdirs() }

                override fun getCacheDir() = File(root, "cache").apply { mkdirs() }

                override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                    preferences += prefix + name
                    return base.getSharedPreferences(prefix + name, mode)
                }
            }
        val account = UUID.randomUUID()
        private val subject = "user_workflow_${UUID.randomUUID()}"
        var profileWrites = 0
        var registrations = 0
        var botPosts = 0
        private var profile = ChatProfile(account, "first_user", "First User")
        private var registered: DeviceCredential? = null
        private val models = mutableListOf<ViewModelStore>()

        val inviter = ChatProfile(UUID.randomUUID(), "maya", "Maya")
        var mintFailure: Exception? = null
        var mints = 0
        val claims = mutableListOf<String>()
        var claimFailure: ServiceFailure? = null

        init {
            signIn(subject)
        }

        fun signIn(subject: String = this.subject) {
            PrivateRecords(application)
                .write(
                    "session",
                    IdentityAuthority.FALLSOFT_VIPI_PRODUCTION.tag(
                        JSONObject()
                            .put("userID", subject)
                            .put("accessToken", "synthetic-access-never-transmitted")
                            .put("refreshToken", "synthetic-refresh-never-transmitted")
                    ),
                )
        }

        private val api =
            object : ChatTransport {
                override suspend fun request(
                    method: String,
                    path: String,
                    body: JSONObject?,
                    device: DeviceCredential?,
                    query: Map<String, String>,
                ): JSONObject =
                    when (path) {
                        "/v1/invitations" -> {
                            assertEquals("POST", method)
                            assertNull(body)
                            mintFailure?.let { throw it }
                            val token = if (mints++ == 0) "a".repeat(43) else "b".repeat(43)
                            JSONObject()
                                .put("url", "https://api.mambovipi.app/invite/join/$token")
                                .put("expires_at", "2027-01-01T00:00:00Z")
                        }
                        "/v1/invitations/claim" -> {
                            assertEquals("POST", method)
                            claims += requireNotNull(body).getString("token")
                            claimFailure?.let { throw it }
                            JSONObject().put("inviter", inviter.json())
                        }
                        "/v1/me" ->
                            if (method == "GET") {
                                if (!profileExists) throw ServiceFailure(404, "profile_required")
                                profile.json()
                            } else {
                                assertEquals("PUT", method)
                                profileWrites++
                                profileExists = true
                                profile =
                                    ChatProfile(
                                        account,
                                        body!!.getString("username"),
                                        body.getString("display_name"),
                                    )
                                profile.json()
                            }
                        "/v1/devices" -> {
                            assertEquals("POST", method)
                            registrations++
                            registered =
                                DeviceCredential(
                                    UUID.fromString(body!!.getString("device_id")),
                                    body.getString("secret"),
                                )
                            JSONObject().put("id", registered!!.id).put("active", true)
                        }
                        "/v1/keys" -> {
                            assertTrue(method == "GET" || method == "PUT")
                            assertTrue(device == registered)
                            if (method == "PUT") {
                                JSONObject().put("revision", body!!.getInt("revision"))
                            } else {
                                JSONObject()
                                    .put("remaining", 20)
                                    .put("revision", 1)
                                    .put("has_last_resort_kem", true)
                            }
                        }
                        "/v1/messages/pending" -> {
                            assertEquals("GET", method)
                            assertTrue(device == registered)
                            JSONObject()
                                .put("messages", JSONArray())
                                .put("next_cursor", JSONObject.NULL)
                        }
                        "/v1/entitlements",
                        "/v1/bot/allowance",
                        "/v1/bot/messages" -> {
                            botPosts++
                            error("Free invitation setup cannot request commerce or Bot")
                        }
                        else -> error("Unexpected endpoint: $method $path")
                    }
            }
        private val workflow =
            object : VipiWorkflowBoundary {
                override fun transport(
                    authentication: Authentication,
                    userID: String,
                ): ChatTransport {
                    assertEquals(subject, userID)
                    return api
                }

                override fun requestPush(context: Context, registration: Boolean) {
                    assertTrue(registration)
                }

                override fun cancelPush(context: Context) = error("No deletion in workflow")

                override fun foregroundEvents(
                    scope: CoroutineScope,
                    authentication: Authentication,
                    chat: ChatSession,
                ): ForegroundInboxEvents = error("No activity event loop in domain workflow")
            }

        fun model(): VipiModel =
            VipiModel(
                    application,
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = error("No language download in workflow")

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ): String = error("No translation in workflow")

                        override fun close() = Unit
                    },
                    workflow,
                )
                .also { model ->
                    ViewModelStore().also {
                        it.put("workflow", model)
                        models += it
                    }
                }

        fun clearModels() {
            models.forEach { it.clear() }
            models.clear()
        }

        override fun close() {
            clearModels()
            root.deleteRecursively()
            preferences.forEach(base::deleteSharedPreferences)
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }
}
