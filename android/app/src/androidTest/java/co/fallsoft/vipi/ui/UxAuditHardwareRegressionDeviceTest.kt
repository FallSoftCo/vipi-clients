package co.fallsoft.vipi.ui

import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.CallMeSheet
import co.fallsoft.vipi.chat.ChatArtifactCounts
import co.fallsoft.vipi.chat.ChatArtifactModeStrip
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.MessageOverlayRequest
import co.fallsoft.vipi.chat.MessageReactionOverlayHost
import co.fallsoft.vipi.chat.TabSplitParticipant
import co.fallsoft.vipi.chat.TabSplitSheet
import co.fallsoft.vipi.groups.GroupInfoScreen
import co.fallsoft.vipi.groups.GroupInviteLinkSummary
import co.fallsoft.vipi.groups.GroupMember
import co.fallsoft.vipi.groups.GroupRole
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsAPI
import co.fallsoft.vipi.groups.GroupsCrypto
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsStore
import co.fallsoft.vipi.immersion.ChatGesturesFloatingBanner
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.transport.ChatTransport
import co.fallsoft.vipi.transport.DeviceCredential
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Permanent physical-hardware UI regression suite verifying the Pixel 6 UX audit P0/P1 invariants:
 * - P0-6: Android System Back dismisses [MessageReactionOverlayHost] without exiting conversation.
 * - P0-3: [CallMeSheet] & [TabSplitSheet] open fully expanded & scrollable above gesture nav bar.
 * - P0-7: 200-member [GroupInfoScreen] hoists Invite Link (`"up to 200 people"`) above compact
 *   member rows and keeps `"Leave group"` reachable.
 * - P1-2 / P1-5: Gestures dismiss button & `ChatArtifactModeStrip` tabs meet 48dp touch targets.
 */
@RunWith(AndroidJUnit4::class)
class UxAuditHardwareRegressionDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private class FakeTransport(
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
                path == "/v1/me" -> ChatProfile(account, "alex_r", "Alex Rivera").json()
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
    fun p0_6_systemBackDismissesReactionOverlayWithoutExitingConversation() {
        val conversationExited = AtomicBoolean(false)
        val me = UUID.randomUUID()
        val gestures = FullMessageGestures()
        gestures.actions.overlay =
            MessageOverlayRequest(
                id = "msg-1",
                bounds = Rect(120f, 360f, 820f, 520f),
                outgoing = false,
                reactions = emptyMap(),
                me = me,
                copyText = "Hola café",
                reply = {},
                react = {},
                openEmojiPicker = {},
                dismiss = { gestures.actions.overlay = null },
            )

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                BackHandler(enabled = true) { conversationExited.set(true) }
                Surface(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) { MessageReactionOverlayHost(gestures) }
                }
            }
        }
        compose.waitForIdle()
        assertTrue("Overlay must start active", gestures.actions.overlay != null)

        val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.pressBack()
        compose.waitUntil(5_000) { gestures.actions.overlay == null }
        compose.waitForIdle()

        assertNull("System Back must dismiss reaction overlay", gestures.actions.overlay)
        assertFalse(
            "System Back must NOT exit conversation when dismissing reaction overlay",
            conversationExited.get(),
        )
    }

    @Test
    fun p1_2_and_p1_5_touchTargetsMeet48dpAccessibilityFloor() {
        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                Surface(Modifier.fillMaxSize()) {
                    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
                        ChatGesturesFloatingBanner(
                            dismissed = false,
                            composing = false,
                            deferred = false,
                            onOpenGuide = {},
                            onDismiss = {},
                        )
                        ChatArtifactModeStrip(
                            currentPage = 0,
                            counts = ChatArtifactCounts(plansCount = 4, mediaCount = 4),
                            onSelectPage = {},
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        compose
            .onNodeWithTag("chat-gestures-dismiss")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        for (tag in listOf("chat-mode-tab-chat", "chat-mode-tab-plans", "chat-mode-tab-media")) {
            compose.onNodeWithTag(tag).assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        }
    }

    @Test
    fun p0_3_callMeSheetAndTabSplitSheetOpenExpandedAndScrollable() {
        val root = File(context.cacheDir, "ux-reg-sheets-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        val chat = runBlocking {
            withContext(Dispatchers.Main) {
                ChatSession(isolated, FakeTransport(account), "uxsheets-${UUID.randomUUID()}")
                    .also { it.start() }
            }
        }
        var showCallMe by mutableStateOf(true)
        try {
            compose.setContent {
                VipiTheme(Appearance.LIGHT) {
                    val scope = rememberCoroutineScope()
                    if (showCallMe) {
                        CallMeSheet(
                            chat = chat,
                            peer = peer,
                            scope = scope,
                            onSent = {},
                            onError = {},
                            onDismiss = {},
                        )
                    } else {
                        TabSplitSheet(
                            chat = chat,
                            participants =
                                listOf(
                                    TabSplitParticipant(account, "You", isSelf = true),
                                    TabSplitParticipant(peer, "Sofía Mendoza", isSelf = false),
                                ),
                            scope = scope,
                            onCompleted = {},
                            onError = {},
                            onDismiss = {},
                        )
                    }
                }
            }
            compose.waitForIdle()
            compose.onNodeWithTag("callme-sheet").assertIsDisplayed()
            compose.onNodeWithTag("callme-topic-input").performScrollTo().assertIsDisplayed()
            compose.onNodeWithTag("callme-send-button").performScrollTo().assertIsDisplayed()
            compose
                .onNodeWithText(context.getString(R.string.cancel_action))
                .performScrollTo()
                .assertIsDisplayed()

            compose.runOnIdle { showCallMe = false }
            compose.waitForIdle()
            compose.onNodeWithTag("tab-split-sheet").assertIsDisplayed()
            compose.onNodeWithText("Split between").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Sofía Mendoza").performScrollTo().assertIsDisplayed()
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
    fun p0_7_group200InfoHoistsInviteLinkWith200CapAndCompactMemberRows() {
        val root = File(context.cacheDir, "ux-reg-grp200-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val groupId = UUID.randomUUID()
        val sofiaId = UUID.randomUUID()
        val members = buildList {
            add(
                GroupMember(
                    account,
                    "Alex Rivera",
                    "alex_r",
                    GroupRole.OWNER,
                    1,
                    UUID.randomUUID(),
                )
            )
            add(
                GroupMember(
                    sofiaId,
                    "Sofía Mendoza",
                    "sofia_m",
                    GroupRole.ADMIN,
                    1,
                    UUID.randomUUID(),
                )
            )
            for (i in 3..200) {
                add(
                    GroupMember(
                        UUID.randomUUID(),
                        "Member %03d García".format(i),
                        "member_$i",
                        GroupRole.MEMBER,
                        1,
                        UUID.randomUUID(),
                    )
                )
            }
        }
        val snap =
            GroupSnapshot(
                id = groupId,
                title = "Español Global 200 · Madrid & CDMX",
                epoch = 1,
                state = "active",
                members = members,
                invitations = emptyList(),
                inviteLink =
                    GroupInviteLinkSummary(
                        id = UUID.randomUUID(),
                        groupId = groupId,
                        createdBy = account,
                        createdAt = "2026-12-01T10:00:00Z",
                        expiresAt = "2027-01-01T10:00:00Z",
                        useCount = 42,
                        instantJoin = false,
                    ),
                protocolVersion = 2,
                memberCount = 200,
                maxMembers = 200,
                myRole = GroupRole.OWNER,
            )
        val transport = FakeTransport(account) { listOf(snap) }
        val chat = runBlocking {
            withContext(Dispatchers.Main) {
                ChatSession(isolated, transport, "uxgrp200-${UUID.randomUUID()}").also {
                    it.start()
                }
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
            compose.setContent {
                if (mounted) {
                    VipiTheme(Appearance.LIGHT) {
                        GroupInfoScreen(
                            chat = chat,
                            session = groupSession,
                            groupID = groupId,
                            people = emptyList(),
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
            // Disabled "Save name" must NOT waste vertical space when title is unmodified
            compose.onNodeWithText("Save name").assertDoesNotExist()
            // Invite Link card hoisted above member roster & displays dynamic "up to 200 people"
            compose
                .onNode(hasScrollAction())
                .performScrollToNode(hasText("up to 200 people", substring = true))
            compose.onNodeWithText("up to 200 people", substring = true).assertIsDisplayed()
            // Compact member row for Sofía Mendoza must be < 150dp tall (was ~640dp!)
            val sofiaTag = "group-member-row-${sofiaId.toString().lowercase()}"
            compose
                .onNode(hasScrollAction())
                .performScrollToNode(androidx.compose.ui.test.hasTestTag(sofiaTag))
            val sofiaBounds =
                compose
                    .onNodeWithTag(sofiaTag)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInWindow
            val density = context.resources.displayMetrics.density
            val sofiaHeightDp = sofiaBounds.height / density
            assertTrue(
                "Compact member row must be <= 150dp tall (was ${sofiaHeightDp}dp)",
                sofiaHeightDp <= 150f,
            )
            // Capped preview exposes "Show all 200 members" and makes "Leave group" quickly
            // reachable
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Show all 200 members"))
            compose.onNodeWithText("Show all 200 members").assertIsDisplayed()
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Leave group"))
            compose.onNodeWithText("Leave group").assertIsDisplayed()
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
}
