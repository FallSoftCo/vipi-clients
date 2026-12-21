package co.fallsoft.vipi

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.app.PendingGroupJoin
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.app.VipiWorkflowBoundary
import co.fallsoft.vipi.app.executePendingGroupJoin
import co.fallsoft.vipi.app.persistPendingInvitation
import co.fallsoft.vipi.auth.Authentication
import co.fallsoft.vipi.auth.DeletionTransport
import co.fallsoft.vipi.auth.PendingInvitation
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabWireObject
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.crypto.MessagingCore
import co.fallsoft.vipi.crypto.PrivateRecords
import co.fallsoft.vipi.groups.GroupInviteLinkCrypto
import co.fallsoft.vipi.groups.GroupInviteLinkPreview
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.groups.joinGroupInviteLink
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeliverySessions
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.transport.ForegroundInboxEvents
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.lang.reflect.Proxy
import java.security.KeyStore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pixel 6 hardware verification for `RC6-A11` invariants requiring real platform SQLite +
 * AndroidKeyStore `MessageVault` and `GroupsSession` / `ChatSession` execution paths (zero mocks of
 * OS/DB/crypto boundaries).
 */
@RunWith(AndroidJUnit4::class)
class A11HardwareDeviceTest {
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val context
        get() = instrumentation.targetContext

    private fun isolatedContext(root: File): ContextWrapper {
        val noBackup = File(root, "nobackup").apply { mkdirs() }
        val cache = File(root, "cache").apply { mkdirs() }
        return object : ContextWrapper(context) {
            override fun getNoBackupFilesDir(): File = noBackup

            override fun getCacheDir(): File = cache

            override fun getApplicationContext(): Context = this
        }
    }

    private fun cleanupKeyStore(account: UUID) {
        runCatching {
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    private fun failingTransport(status: Int, code: String): ChatTransport =
        object : ChatTransport {
            override suspend fun request(
                method: String,
                path: String,
                body: JSONObject?,
                device: DeviceCredential?,
                query: Map<String, String>,
            ): JSONObject {
                throw ServiceFailure(status, code)
            }
        }

    @Test
    fun groupsSessionPropagatesTypedServiceFailuresAndExecutePendingGroupJoinClearsTerminalInvites() =
        runBlocking(Dispatchers.Main) {
            val account = UUID.randomUUID()
            val root = File(context.cacheDir, "a11-hw-$account").apply { mkdirs() }
            val isolated = isolatedContext(root)
            val app = context.applicationContext as Application
            val authRecords = PrivateRecords(File(root, "auth"))
            val inviteRecords = PrivateRecords(File(root, "invites"))
            val auth = Authentication(app, authRecords, Dispatchers.IO)
            auth.userID = account.toString()
            val translator =
                Proxy.newProxyInstance(
                    LanguageTranslation::class.java.classLoader,
                    arrayOf(LanguageTranslation::class.java),
                ) { _, method, _ ->
                    if (method.name == "close") Unit else null
                } as LanguageTranslation
            val workflow =
                object : VipiWorkflowBoundary {
                    override fun transport(
                        authentication: Authentication,
                        userID: String,
                    ): ChatTransport = failingTransport(503, "server_error")

                    override fun requestPush(context: Context, registration: Boolean) = Unit

                    override fun cancelPush(context: Context) = Unit

                    override fun foregroundEvents(
                        scope: CoroutineScope,
                        authentication: Authentication,
                        chat: ChatSession,
                    ): ForegroundInboxEvents = error("unused")

                    override fun deletionTransport(
                        authentication: Authentication
                    ): DeletionTransport? = null

                    override fun translationClient(): LanguageTranslation = translator
                }
            val model =
                VipiModel(
                    application = app,
                    savedStateHandle = SavedStateHandle(),
                    translator = translator,
                    workflow = workflow,
                    inviteRecords = inviteRecords,
                    authentication = auth,
                )
            var chat: ChatSession? = null
            try {
                MessageVault(isolated, account).use { vault ->
                    val store = GroupsStore(vault)
                    val core = MessagingCore(vault)
                    val crypto = GroupsCrypto(vault, core, store)
                    val cases =
                        listOf(
                            Triple(409, "group_full", true),
                            Triple(404, "group_invite_link_unavailable", true),
                            Triple(503, "server_error", false),
                        )
                    model.activateChats()
                    val activeChat = requireNotNull(model.chat) { "chatError=${model.chatError}" }
                    chat = activeChat
                    activeChat.ready = true
                    for ((status, code, expectCleared) in cases) {
                        val session =
                            GroupsSession(
                                account = account,
                                api =
                                    GroupsAPI(
                                        failingTransport(status, code),
                                        DeviceCredential(UUID.randomUUID(), "tok"),
                                    ),
                                store = store,
                                crypto = crypto,
                                preparePeer = {},
                                needsIdentityReview = { false },
                                appContext = context,
                            )
                        try {
                            val token = GroupInviteLinkCrypto.generateToken()
                            val thrown =
                                try {
                                    session.joinGroupInviteLink(token, preview = null)
                                    null
                                } catch (failure: ServiceFailure) {
                                    failure
                                }
                            assertNotNull("Expected ServiceFailure($code)", thrown)
                            assertEquals(code, thrown!!.code)
                            assertEquals(status, thrown.status)
                            assertEquals(false, session.busy)
                            assertNotNull(session.notice)

                            // Exercise executePendingGroupJoin clearing pendingInvitation on
                            // terminal errors only.
                            activeChat.groups = session
                            val pending =
                                PendingInvitation(
                                    token = token,
                                    owner = account.toString(),
                                    isGroup = true,
                                )
                            model.persistPendingInvitation(pending)
                            model.pendingGroupJoin =
                                PendingGroupJoin(
                                    token = token,
                                    preview =
                                        GroupInviteLinkPreview(
                                            groupId = UUID.randomUUID(),
                                            title = "Crew",
                                            memberCount = 2,
                                            maxMembers = 250,
                                            alreadyMember = false,
                                            expiresAt = "2026-12-31T00:00:00Z",
                                            inviter =
                                                ChatProfile(
                                                    UUID.randomUUID(),
                                                    "alice",
                                                    "Alice",
                                                ),
                                            instantJoin = true,
                                        ),
                                )
                            model.executePendingGroupJoin()
                            assertNull(model.pendingGroupJoin)
                            if (expectCleared) {
                                assertNull(
                                    "Expected pendingInvitation cleared on $code",
                                    model.pendingInvitation,
                                )
                            } else {
                                assertEquals(
                                    "Expected pendingInvitation retained on retryable $code",
                                    pending,
                                    model.pendingInvitation,
                                )
                            }
                        } finally {
                            activeChat.groups = null
                            session.close()
                        }
                    }
                }
                // Verify ZWJ family emoji stays intact as 1 grapheme cluster at the 200-grapheme
                // cap on real Android ART (no mid-cluster or surrogate-pair split).
                val family = "👨‍👩‍👧‍👦"
                val atCap = "a".repeat(199) + family
                assertEquals(family, CollabWireObject.sanitizeTitle(family))
                assertEquals(atCap, CollabWireObject.sanitizeTitle(atCap))
                assertEquals(atCap, CollabWireObject.sanitizeTitle(atCap + "🍣"))
            } finally {
                model.persistPendingInvitation(null)
                chat?.let(DeliverySessions::delete)
                cleanupKeyStore(account)
                File(app.noBackupFilesDir, "messages/$account").deleteRecursively()
                root.deleteRecursively()
            }
        }
}
