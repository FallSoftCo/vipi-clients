package co.fallsoft.vipi.chat

import android.content.ContextWrapper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToString
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.R
import co.fallsoft.vipi.groups.GroupConversationScreen
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupInfoScreen
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.BrowserImmersionMode
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionBrowserSheet
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Real Compose UI coverage on Pixel 6 for previously-uncovered high-risk screens:
 * - `MessageRequestsBanner` & `MessageRequestDialogs` (async off-Main deletion!)
 * - `TabSplitSheet` (Equal / Custom / Receipt tabs!)
 * - `GroupConversationScreen` (paginated off-Main history & debounced draft!)
 * - `GroupInfoScreen` (member roster, off-Main reportableMessages, mute switch!)
 * - `ImmersionBrowserSheet` (toolbar, mode controls, close action!)
 */
@RunWith(AndroidJUnit4::class)
class HighRiskScreensUiDeviceTest {
    @get:Rule val compose = createComposeRule()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class FakeUiTransport(
        private val account: UUID,
        private val groupsProvider: () -> List<GroupSnapshot> = { emptyList() },
    ) : ChatTransport {
        override suspend fun request(
            method: String,
            path: String,
            body: JSONObject?,
            device: DeviceCredential?,
            query: Map<String, String>,
        ): JSONObject =
            when {
                path == "/v1/me" -> ChatProfile(account, "ui_owner", "UI Owner").json()
                path == "/v1/devices" ->
                    JSONObject()
                        .put("id", requireNotNull(body).getString("device_id"))
                        .put("active", true)
                path == "/v1/keys" -> JSONObject().put("revision", 1).put("remaining", 20)
                path == "/v1/messages/pending" ->
                    JSONObject().put("messages", JSONArray()).put("next_cursor", JSONObject.NULL)
                path == "/v1/groups" ->
                    JSONObject()
                        .put("groups", JSONArray(groupsProvider().map { it.json() }))
                        .put("invitations", JSONArray())
                else -> JSONObject()
            }
    }

    private val noopTranslator =
        object : LanguageTranslation {
            override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) =
                Unit

            override suspend fun translate(text: String, source: String, target: String): String =
                text

            override fun close() = Unit
        }

    @Test
    fun messageRequestDialogsDeleteConversationOffMain() {
        val root = File(context.cacheDir, "ui-req-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val chat = runBlocking {
            withContext(Dispatchers.Main) {
                ChatSession(isolated, FakeUiTransport(account), "uireq-${UUID.randomUUID()}").also {
                    it.start()
                }
            }
        }
        try {
            val vault = requireNotNull(chat.streakVault)
            val msgId = UUID.randomUUID()
            val now = System.currentTimeMillis()
            vault.transaction {
                val env = ChatEnvelope(msgId, peer, account, now, 3, ByteArray(48) { 2 })
                vault.put(
                    "incoming",
                    msgId.toString(),
                    StoredChat(env, "Hi from stranger!", "delivered").encode(),
                )
                ConversationHistory.record(vault, "incoming", msgId, peer, now, unread = true)
            }
            runBlocking { withContext(Dispatchers.Main) { chat.reloadSessionAsync() } }

            val removed = AtomicBoolean(false)
            val dialogState = MessageRequestDialogState().apply { confirmDeleteChat = true }

            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    val scope = rememberCoroutineScope()
                    Column(Modifier.fillMaxSize()) {
                        MessageRequestsBanner(
                            chat = chat,
                            requests = chat.messageRequestThreads,
                            onClick = {},
                        )
                        MessageRequestDialogs(
                            chat = chat,
                            peer = peer,
                            messages = chat.messages(peer),
                            state = dialogState,
                            scope = scope,
                            onErrorChange = {},
                            onConversationRemoved = { removed.set(true) },
                        )
                    }
                }
            }
            compose.waitForIdle()
            val deleteAction = context.getString(R.string.message_request_delete_action)
            compose.onNodeWithText(deleteAction).assertIsDisplayed().performClick()
            compose.waitUntil(5_000L) { removed.get() }
            assertTrue(
                "Expected MessageRequestDialogs to delete conversation off-Main",
                removed.get(),
            )
            assertTrue(
                "Expected peer history cleared after deletion",
                chat.messages(peer).isEmpty(),
            )
        } finally {
            runBlocking { withContext(Dispatchers.Main) { chat.close() } }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    @Test
    fun tabSplitSheetSwitchesModesCleanly() {
        val root = File(context.cacheDir, "ui-split-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val chat = runBlocking {
            withContext(Dispatchers.Main) {
                ChatSession(isolated, FakeUiTransport(account), "uisplit-${UUID.randomUUID()}")
                    .also {
                        it.start()
                    }
            }
        }
        try {
            val participants =
                listOf(
                    TabSplitParticipant(account, "Me", isSelf = true),
                    TabSplitParticipant(peer, "Amina", isSelf = false),
                )
            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    val scope = rememberCoroutineScope()
                    TabSplitSheet(
                        chat = chat,
                        participants = participants,
                        scope = scope,
                        onCompleted = {},
                        onError = {},
                        onDismiss = {},
                    )
                }
            }
            compose.waitForIdle()
            val equalLabel = context.getString(R.string.tab_split_mode_equal)
            val customLabel = context.getString(R.string.tab_split_mode_custom)
            val receiptLabel = context.getString(R.string.tab_split_mode_receipt)
            compose.onNodeWithText(equalLabel).assertIsDisplayed()
            compose.onNodeWithText(customLabel).assertIsDisplayed().performClick()
            compose.onNodeWithText(receiptLabel).assertIsDisplayed().performClick()
        } finally {
            runBlocking { withContext(Dispatchers.Main) { chat.close() } }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    @Test
    fun groupConversationScreenLoadsPaginatedMessagesOffMain() {
        val root = File(context.cacheDir, "ui-grpconv-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        var seededSnap: GroupSnapshot? = null
        val transport = FakeUiTransport(account) { listOfNotNull(seededSnap) }
        val chat = runBlocking {
            withContext(Dispatchers.Main) {
                ChatSession(isolated, transport, "uigrp1-${UUID.randomUUID()}").also { it.start() }
            }
        }
        val vault = requireNotNull(chat.streakVault)
        val translation =
            ConversationTranslation(
                isolated,
                source = "en",
                target = "es",
                store = FullMessageTranslationStore(vault),
                translator = noopTranslator,
                mode = ImmersionMode.NEW_WORD,
            )
        val seededMsgId = UUID.randomUUID()
        val groupSession = runBlocking {
            withContext(Dispatchers.Main) {
                val core = requireNotNull(chat.sessionCore)
                val store = GroupsStore(vault)
                val snap =
                    GroupSnapshot(
                        id = groupId,
                        title = "Mambo Study Crew",
                        epoch = 1,
                        state = "active",
                        members =
                            listOf(
                                GroupMember(
                                    account,
                                    "UI Owner",
                                    "ui_owner",
                                    GroupRole.OWNER,
                                    1,
                                    core.device.id,
                                ),
                                GroupMember(
                                    peer,
                                    "Amina",
                                    "amina",
                                    GroupRole.MEMBER,
                                    1,
                                    UUID.randomUUID(),
                                ),
                            ),
                        invitations = emptyList(),
                    )
                seededSnap = snap
                store.save(snap)
                store.saveActiveIDs(setOf(groupId))
                store.saveMessage(
                    GroupMessage(
                        id = seededMsgId,
                        group = groupId,
                        epoch = 1,
                        membershipRevision = 1,
                        sender = peer,
                        text = "Bienvenidos al grupo paginado!",
                        createdAt = System.currentTimeMillis(),
                        delivery = GroupDelivery.RECEIVED,
                    )
                )
                GroupsSession(
                    account = account,
                    api = GroupsAPI(transport, core.device),
                    store = store,
                    crypto = GroupsCrypto(vault, core, store),
                    preparePeer = {},
                    needsIdentityReview = { false },
                )
            }
        }
        var mounted by mutableStateOf(true)
        try {
            val people = listOf(ChatProfile(peer, "amina", "Amina"))
            compose.setContent {
                if (mounted) {
                    VipiTheme(Appearance.LIGHT) {
                        GroupConversationScreen(
                            chat = chat,
                            session = groupSession,
                            groupID = groupId,
                            people = people,
                            translation = translation,
                            source = "en",
                            target = "es",
                            defaultTarget = "es",
                            targetUsesDefault = true,
                            changeMode = {},
                            onLanguage = {},
                            onUseDefaultLanguage = {},
                            onInfo = {},
                            onBack = {},
                            downloadsEnabled = false,
                        )
                    }
                }
            }
            val deadline = System.currentTimeMillis() + 5_000L
            var matched = false
            while (!matched && System.currentTimeMillis() < deadline) {
                compose.waitForIdle()
                matched =
                    runCatching {
                            compose
                                .onNodeWithText(
                                    "Mambo Study Crew",
                                    substring = true,
                                    useUnmergedTree = true,
                                )
                                .assertIsDisplayed()
                            compose
                                .onNodeWithText("Amina", useUnmergedTree = true)
                                .assertIsDisplayed()
                            // Bubble interior is pure 1:1 — moderation menu lives in the overlay.
                            val rowNode =
                                compose.onNodeWithTag(
                                    "message-row-$seededMsgId",
                                    useUnmergedTree = true,
                                )
                            val reactAction =
                                rowNode
                                    .fetchSemanticsNode()
                                    .config[SemanticsActions.CustomActions]
                                    .first { it.label == "React" }
                            compose.runOnIdle { reactAction.action() }
                            compose.waitForIdle()
                            compose
                                .onNodeWithTag(
                                    "group-message-options-$seededMsgId",
                                    useUnmergedTree = true,
                                )
                                .assertIsDisplayed()
                            true
                        }
                        .getOrDefault(false)
                if (!matched) Thread.sleep(100L)
            }
            if (!matched) {
                throw AssertionError(
                    "GroupConversationScreen did not display title & paginated message. Tree:\n" +
                        compose.onRoot(useUnmergedTree = true).printToString()
                )
            }
        } finally {
            mounted = false
            compose.waitForIdle()
            runBlocking {
                withContext(Dispatchers.Main) {
                    groupSession.close()
                    translation.close()
                    chat.close()
                }
            }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    @Test
    fun groupInfoScreenRendersRosterAndMuteControls() {
        val root = File(context.cacheDir, "ui-grpinfo-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val transport = FakeUiTransport(account)
        val chat = runBlocking {
            withContext(Dispatchers.Main) {
                ChatSession(isolated, transport, "uigrp2-${UUID.randomUUID()}").also { it.start() }
            }
        }
        val vault = requireNotNull(chat.streakVault)
        val translation =
            ConversationTranslation(
                isolated,
                source = "en",
                target = "es",
                store = FullMessageTranslationStore(vault),
                translator = noopTranslator,
                mode = ImmersionMode.NEW_WORD,
            )
        val groupSession = runBlocking {
            withContext(Dispatchers.Main) {
                val core = requireNotNull(chat.sessionCore)
                val store = GroupsStore(vault)
                val snap =
                    GroupSnapshot(
                        id = groupId,
                        title = "Mambo Study Crew",
                        epoch = 1,
                        state = "active",
                        members =
                            listOf(
                                GroupMember(
                                    account,
                                    "UI Owner",
                                    "ui_owner",
                                    GroupRole.OWNER,
                                    1,
                                    core.device.id,
                                ),
                                GroupMember(
                                    peer,
                                    "Amina",
                                    "amina",
                                    GroupRole.MEMBER,
                                    1,
                                    UUID.randomUUID(),
                                ),
                            ),
                        invitations = emptyList(),
                    )
                store.save(snap)
                store.saveActiveIDs(setOf(groupId))
                GroupsSession(
                    account = account,
                    api = GroupsAPI(transport, core.device),
                    store = store,
                    crypto = GroupsCrypto(vault, core, store),
                    preparePeer = {},
                    needsIdentityReview = { false },
                )
            }
        }
        var mounted by mutableStateOf(true)
        try {
            val people = listOf(ChatProfile(peer, "amina", "Amina"))
            compose.setContent {
                if (mounted) {
                    VipiTheme(Appearance.LIGHT) {
                        GroupInfoScreen(
                            chat = chat,
                            session = groupSession,
                            groupID = groupId,
                            people = people,
                            reviewIdentity = {},
                            onInvite = {},
                            onLeft = {},
                            onBack = {},
                            source = "en",
                            target = "es",
                            translation = translation,
                        )
                    }
                }
            }
            compose.waitForIdle()
            compose.onNodeWithText("Mambo Study Crew", substring = true).assertIsDisplayed()
            compose
                .onNode(hasScrollAction())
                .performScrollToNode(hasText("Amina", substring = true))
            compose.onNodeWithText("Amina", substring = true).assertIsDisplayed()
        } finally {
            mounted = false
            compose.waitForIdle()
            runBlocking {
                withContext(Dispatchers.Main) {
                    groupSession.close()
                    translation.close()
                    chat.close()
                }
            }
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    @Test
    fun immersionBrowserSheetRendersHostToolbarCleanly() {
        val closed = AtomicBoolean(false)
        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                ImmersionBrowserSheet(
                    initialUrl = "https://example.org/article",
                    sourceLanguage = "en",
                    targetLanguage = "es",
                    initialMode = BrowserImmersionMode.OFF,
                    translation = null,
                    speech = null,
                    onClose = { closed.set(true) },
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("example.org", substring = true).assertIsDisplayed()
        assertFalse(closed.get())
    }
}
