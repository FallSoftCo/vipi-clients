package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.VipiApp
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.IdentityAuthority
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.WebSocket
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Verifies VipiApp automatically requests FCM push registration whenever a signed-in ChatSession
 * transitions from not-ready to ready (device replacement or first-time profile setup), without
 * requiring a cold process restart.
 */
class PushRegistrationLifecycleDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun deviceReplacementRegistersPushWithoutColdRestart() {
        Fixture(profileExists = true, requireDeviceReplacement = true).use { f ->
            val model = f.model()
            compose.setContent { VipiApp(model) }
            compose.waitUntil(10_000) { model.chat?.needsDeviceRecovery == true }
            assertFalse(model.chat!!.ready)
            assertEquals(0, f.pushRegistrations)

            runBlocking(Dispatchers.Main) { model.chat!!.confirmDeviceReplacement() }
            compose.waitUntil(10_000) { f.pushRegistrations == 1 }
            assertTrue(model.chat!!.ready)
            assertFalse(model.chat!!.needsDeviceRecovery)
            assertEquals(1, f.pushRegistrations)

            // Repeated checks for the same active device do not double-enqueue registration.
            runBlocking(Dispatchers.Main) { model.ensurePushRegistered() }
            assertEquals(1, f.pushRegistrations)
        }
    }

    @Test
    fun profileCreationRegistersPushWithoutColdRestart() {
        Fixture(profileExists = false, requireDeviceReplacement = false).use { f ->
            val model = f.model()
            compose.setContent { VipiApp(model) }
            compose.waitUntil(10_000) { model.chat?.needsProfile == true }
            assertFalse(model.chat!!.ready)
            assertEquals(0, f.pushRegistrations)

            runBlocking(Dispatchers.Main) { model.chat!!.createProfile("fresh_user", "Fresh User") }
            compose.waitUntil(10_000) { f.pushRegistrations == 1 }
            assertTrue(model.chat!!.ready)
            assertFalse(model.chat!!.needsProfile)
            assertEquals(1, f.pushRegistrations)
        }
    }

    private class Fixture(
        private var profileExists: Boolean,
        private val requireDeviceReplacement: Boolean,
    ) : AutoCloseable {
        private val base = InstrumentationRegistry.getInstrumentation().targetContext
        private val prefix = "push-lifecycle-${UUID.randomUUID()}-"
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
        private val account = UUID.randomUUID()
        private val subject = "user_push_lifecycle_${UUID.randomUUID()}"
        private var profile = ChatProfile(account, "existing_user", "Existing User")
        private var registered: DeviceCredential? = null
        private val models = mutableListOf<ViewModelStore>()
        @Volatile var pushRegistrations = 0

        init {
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
                        "/v1/me" ->
                            if (method == "GET") {
                                if (!profileExists) throw ServiceFailure(404, "profile_required")
                                profile.json()
                            } else {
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
                            val replace = body?.optBoolean("replace_active", false) == true
                            if (requireDeviceReplacement && !replace) {
                                throw ServiceFailure(
                                    409,
                                    "device_replacement_confirmation_required",
                                )
                            }
                            registered =
                                DeviceCredential(
                                    UUID.fromString(body!!.getString("device_id")),
                                    body.getString("secret"),
                                )
                            JSONObject().put("id", registered!!.id).put("active", true)
                        }
                        "/v1/devices/chat-features" -> JSONObject().put("version", 1)
                        "/v1/keys" -> JSONObject().put("remaining", 20).put("revision", 1)
                        "/v1/messages/pending" ->
                            JSONObject()
                                .put("messages", JSONArray())
                                .put("next_cursor", JSONObject.NULL)
                        else -> error("Unexpected endpoint: $method $path")
                    }
            }

        private val idleSockets = WebSocket.Factory { request, _ ->
            object : WebSocket {
                override fun request(): Request = request

                override fun queueSize(): Long = 0

                override fun send(text: String): Boolean = true

                override fun send(bytes: ByteString): Boolean = true

                override fun close(code: Int, reason: String?): Boolean = true

                override fun cancel() = Unit
            }
        }

        private val workflow =
            object : VipiWorkflowBoundary {
                override fun transport(
                    authentication: Authentication,
                    userID: String,
                ): ChatTransport = api

                override fun requestPush(context: Context, registration: Boolean) {
                    assertTrue(registration)
                    pushRegistrations++
                }

                override fun cancelPush(context: Context) = Unit

                override fun foregroundEvents(
                    scope: CoroutineScope,
                    authentication: Authentication,
                    chat: ChatSession,
                ): ForegroundInboxEvents =
                    ForegroundInboxEvents(
                        scope,
                        { "synthetic-access" },
                        chat::eventDevice,
                        { chat.synchronize() },
                        sockets = idleSockets,
                        onTyping = chat::peerTypingEvent,
                        onReceipts = chat::receiptEvent,
                        onConnected = chat::eventConnected,
                    )
            }

        fun model(): VipiModel =
            VipiModel(
                    application,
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
                    },
                    workflow,
                )
                .also { model ->
                    ViewModelStore().also {
                        it.put("push-lifecycle", model)
                        models += it
                    }
                }

        override fun close() {
            runBlocking(Dispatchers.Main) { models.forEach { it.clear() } }
            models.clear()
            root.deleteRecursively()
            preferences.forEach(base::deleteSharedPreferences)
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }
}
