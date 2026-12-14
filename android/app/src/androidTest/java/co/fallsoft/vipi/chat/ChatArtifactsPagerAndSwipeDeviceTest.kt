package co.fallsoft.vipi

import android.content.ContextWrapper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.chat.ChatArtifactPage
import co.fallsoft.vipi.chat.ChatArtifactsHorizontalPager
import co.fallsoft.vipi.chat.ChatMediaDrawerBody
import co.fallsoft.vipi.chat.ChatMediaDrawerStore
import co.fallsoft.vipi.chat.ConversationMessageRow
import co.fallsoft.vipi.chat.messageSwipes
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MediaPart
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.security.KeyStore
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Real Compose gesture & pager verification on device: verifies `ChatArtifactsHorizontalPager`,
 * `transcriptSwipes` + `messageSwipes`, `ChatMediaDrawerBody` filter chip overscroll absorption,
 * system `BackHandler`, Message Request lock, and RTL mirroring.
 */
class ChatArtifactsPagerAndSwipeDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun seedRichMediaVault(vault: MessageVault, peer: UUID) {
        val now = System.currentTimeMillis()
        val sha = "a".repeat(64)
        val photo =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.PHOTO,
                key = ByteArray(32) { 1 },
                original = MediaPart(UUID.randomUUID(), "original", 4096, 4124, sha),
                thumbnail = null,
                filename = "sunset.jpg",
                contentType = "image/jpeg",
                width = 800,
                height = 600,
            )
        val voice =
            AttachmentManifest(
                id = UUID.randomUUID(),
                kind = AttachmentKind.VOICE,
                key = ByteArray(32) { 2 },
                original = MediaPart(UUID.randomUUID(), "original", 2048, 2076, sha),
                thumbnail = null,
                filename = "note.m4a",
                contentType = "audio/mp4",
                durationMillis = 4_500,
            )
        vault.transaction {
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = UUID.randomUUID(),
                timestampMs = now - 5_000L,
                outgoing = false,
                senderId = peer,
                text = "Listen https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
            )
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = UUID.randomUUID(),
                timestampMs = now - 4_000L,
                outgoing = true,
                senderId = vault.account,
                text = "Watch https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            )
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = UUID.randomUUID(),
                timestampMs = now - 3_000L,
                outgoing = false,
                senderId = peer,
                text = "Meet at https://maps.google.com/?q=37.7749,-122.4194",
            )
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = UUID.randomUUID(),
                timestampMs = now - 2_000L,
                outgoing = false,
                senderId = peer,
                text = "Read https://developer.android.com/jetpack/compose",
            )
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = UUID.randomUUID(),
                timestampMs = now - 1_500L,
                outgoing = true,
                senderId = vault.account,
                text = "Photo",
                attachments = listOf(photo),
            )
            ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault = vault,
                peer = peer,
                messageId = UUID.randomUUID(),
                timestampMs = now - 1_000L,
                outgoing = false,
                senderId = peer,
                text = "",
                attachments = listOf(voice),
            )
        }
    }

    @Test
    fun ltrPagerSwipesBubbleReplyChipsScrollAndBackHandlerWorkTogether() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(base.cacheDir, "pager-ltr-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(base) {
                override fun getNoBackupFilesDir() = File(root, "private").apply { mkdirs() }
            }
        val account = UUID.randomUUID()
        val peer = UUID.randomUUID()
        var incomingReplies by mutableIntStateOf(0)
        var outgoingReplies by mutableIntStateOf(0)
        lateinit var pager: PagerState

        try {
            MessageVault(isolated, account).use { vault ->
                seedRichMediaVault(vault, peer)
                val ref = ConversationRef.Direct(peer)

                compose.setContent {
                    VipiTheme(Appearance.LIGHT) {
                        val scope = rememberCoroutineScope()
                        pager =
                            rememberPagerState(
                                initialPage = ChatArtifactPage.CHAT.index,
                                pageCount = { ChatArtifactPage.entries.size },
                            )
                        val gestures = remember { FullMessageGestures() }
                        ChatArtifactsHorizontalPager(
                            pagerState = pager,
                            artifactsEnabled = true,
                            swipeEnabled = true,
                            motionEnabled = false,
                            scope = scope,
                            chatContent = {
                                Column(
                                    Modifier.fillMaxSize()
                                        .fullMessageGestures(gestures)
                                        .padding(horizontal = 40.dp, vertical = 24.dp)
                                        .testTag("chat-page-body"),
                                    verticalArrangement = Arrangement.spacedBy(24.dp),
                                ) {
                                    ConversationMessageRow(
                                        outgoing = false,
                                        bubbleModifier =
                                            Modifier.messageSwipes(
                                                    gestures,
                                                    "inc-1",
                                                    outgoing = false,
                                                    reply = { incomingReplies++ },
                                                    actions = {},
                                                )
                                                .testTag("pager-incoming-bubble"),
                                    ) {
                                        Text(
                                            "Incoming message bubble text",
                                            Modifier.padding(14.dp),
                                        )
                                    }
                                    ConversationMessageRow(
                                        outgoing = true,
                                        bubbleModifier =
                                            Modifier.messageSwipes(
                                                    gestures,
                                                    "out-1",
                                                    outgoing = true,
                                                    reply = { outgoingReplies++ },
                                                    actions = {},
                                                )
                                                .testTag("pager-outgoing-bubble"),
                                    ) {
                                        Text(
                                            "Outgoing message bubble text",
                                            Modifier.padding(14.dp),
                                        )
                                    }
                                }
                            },
                            plansContent = {
                                Box(Modifier.fillMaxSize().testTag("plans-page-body")) {
                                    Text("Plans page")
                                }
                            },
                            mediaContent = {
                                ChatMediaDrawerBody(
                                    vault = vault,
                                    ref = ref,
                                    isGroup = false,
                                    revision = 1,
                                    blockedSenders = emptySet(),
                                    photoRepository = null,
                                    translation = null,
                                    author = { if (it == peer) "Maya" else "You" },
                                    openPhoto = null,
                                    includePlansChip = true,
                                    onJumpToMessage = {},
                                    modifier = Modifier.fillMaxSize().testTag("media-page-body"),
                                )
                            },
                        )
                    }
                }

                // 1. Swipe RIGHT on incoming bubble -> triggers Reply WITHOUT flipping pager.
                compose.onNodeWithTag("pager-incoming-bubble").performTouchInput {
                    swipe(
                        start = Offset(width * 0.20f, centerY),
                        end = Offset(width * 0.95f, centerY),
                        durationMillis = 260,
                    )
                }
                compose.waitForIdle()
                assertEquals(1, incomingReplies)
                assertEquals(ChatArtifactPage.CHAT.index, pager.currentPage)

                // 2. Swipe RIGHT on outgoing bubble -> triggers Reply WITHOUT flipping pager.
                compose.onNodeWithTag("pager-outgoing-bubble").performTouchInput {
                    swipe(
                        start = Offset(width * 0.20f, centerY),
                        end = Offset(width * 0.95f, centerY),
                        durationMillis = 260,
                    )
                }
                compose.waitForIdle()
                assertEquals(1, outgoingReplies)
                assertEquals(ChatArtifactPage.CHAT.index, pager.currentPage)

                // 3. Swipe LEFT starting directly on incoming bubble -> flips Chat -> Plans!
                compose.onNodeWithTag("pager-incoming-bubble").performTouchInput {
                    swipeLeft(startX = width * 0.85f, endX = -width * 0.5f, durationMillis = 250)
                }
                compose.waitUntil(3_000) { pager.currentPage == ChatArtifactPage.PLANS.index }
                compose.onNodeWithTag("plans-page-body").assertIsDisplayed()
                assertEquals(1, incomingReplies)

                // 4. Swipe LEFT on Plans -> Media!
                compose.onNodeWithTag("plans-page-body").performTouchInput {
                    swipeLeft(durationMillis = 250)
                }
                compose.waitUntil(3_000) { pager.currentPage == ChatArtifactPage.MEDIA.index }
                compose.onNodeWithTag("chat-media-drawer-chips").assertIsDisplayed()

                // 5. Horizontal drag on filter chips scrolls chips WITHOUT flipping pager!
                compose.onNodeWithTag("chat-media-drawer-chips").performTouchInput {
                    swipeLeft(startX = width * 0.85f, endX = width * 0.15f, durationMillis = 220)
                }
                compose.waitForIdle()
                assertEquals(ChatArtifactPage.MEDIA.index, pager.currentPage)
                compose.onNodeWithTag("chat-media-drawer-chips").performTouchInput {
                    swipeRight(startX = width * 0.15f, endX = width * 0.85f, durationMillis = 220)
                }
                compose.waitForIdle()
                assertEquals(ChatArtifactPage.MEDIA.index, pager.currentPage)

                // 6. System Back (`BackHandler`) returns from Media directly to Chat!
                compose.runOnUiThread {
                    compose.activity.onBackPressedDispatcher.onBackPressed()
                }
                compose.waitUntil(3_000) { pager.currentPage == ChatArtifactPage.CHAT.index }
                compose.onNodeWithTag("pager-outgoing-bubble").assertIsDisplayed()

                // 7. Swipe LEFT starting directly on outgoing bubble -> flips Chat -> Plans!
                compose.onNodeWithTag("pager-outgoing-bubble").performTouchInput {
                    swipeLeft(startX = width * 0.85f, endX = -width * 0.5f, durationMillis = 250)
                }
                compose.waitUntil(3_000) { pager.currentPage == ChatArtifactPage.PLANS.index }
                assertEquals(1, outgoingReplies)

                // 8. System Back from Plans returns to Chat!
                compose.runOnUiThread {
                    compose.activity.onBackPressedDispatcher.onBackPressed()
                }
                compose.waitUntil(3_000) { pager.currentPage == ChatArtifactPage.CHAT.index }
            }
        } finally {
            root.deleteRecursively()
            KeyStore.getInstance("AndroidKeyStore").apply {
                load(null)
                deleteEntry("co.fallsoft.vipi.messages.$account")
            }
        }
    }

    @Test
    fun untrustedMessageRequestsStayLockedToChat() {
        var artifactsEnabled by mutableStateOf(false)
        var swipeEnabled by mutableStateOf(false)
        lateinit var pager: PagerState

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                val scope = rememberCoroutineScope()
                pager =
                    rememberPagerState(
                        initialPage = ChatArtifactPage.CHAT.index,
                        pageCount = { ChatArtifactPage.entries.size },
                    )
                ChatArtifactsHorizontalPager(
                    pagerState = pager,
                    artifactsEnabled = artifactsEnabled,
                    swipeEnabled = swipeEnabled,
                    motionEnabled = false,
                    scope = scope,
                    chatContent = {
                        Box(Modifier.fillMaxSize().testTag("locked-chat-page")) {
                            Text("Message Request Chat")
                        }
                    },
                    plansContent = {
                        Box(Modifier.fillMaxSize().testTag("locked-plans-page")) { Text("Plans") }
                    },
                    mediaContent = {
                        Box(Modifier.fillMaxSize().testTag("locked-media-page")) { Text("Media") }
                    },
                )
            }
        }

        // With artifactsEnabled = false, pager is bypassed completely.
        compose.onNodeWithTag("locked-chat-page").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(ChatArtifactPage.CHAT.index, pager.currentPage)
        compose.onNodeWithTag("chat-artifact-pager").assertDoesNotExist()

        // Even with artifactsEnabled = true, swipeEnabled = false locks userScrollEnabled = false.
        compose.runOnUiThread { artifactsEnabled = true }
        compose.waitForIdle()
        compose.onNodeWithTag("chat-artifact-pager").assertIsDisplayed()
        compose.onNodeWithTag("locked-chat-page").performTouchInput { swipeLeft() }
        compose.waitForIdle()
        assertEquals(ChatArtifactPage.CHAT.index, pager.currentPage)
    }

    @Test
    fun rtlLayoutMirrorsSwipeReplyAndArtifactPagerProperly() {
        var incomingReplies by mutableIntStateOf(0)
        lateinit var pager: PagerState

        compose.setContent {
            VipiTheme(Appearance.LIGHT) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val scope = rememberCoroutineScope()
                    pager =
                        rememberPagerState(
                            initialPage = ChatArtifactPage.CHAT.index,
                            pageCount = { ChatArtifactPage.entries.size },
                        )
                    val gestures = remember { FullMessageGestures() }
                    ChatArtifactsHorizontalPager(
                        pagerState = pager,
                        artifactsEnabled = true,
                        swipeEnabled = true,
                        motionEnabled = false,
                        scope = scope,
                        chatContent = {
                            Column(
                                Modifier.fillMaxSize()
                                    .fullMessageGestures(gestures)
                                    .padding(horizontal = 40.dp, vertical = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                ConversationMessageRow(
                                    outgoing = false,
                                    bubbleModifier =
                                        Modifier.fillMaxWidth(0.75f)
                                            .messageSwipes(
                                                gestures,
                                                "rtl-inc",
                                                outgoing = false,
                                                reply = { incomingReplies++ },
                                                actions = {},
                                            )
                                            .testTag("rtl-incoming-bubble"),
                                ) {
                                    Text("مرحبا يا صديقي", Modifier.padding(14.dp))
                                }
                            }
                        },
                        plansContent = {
                            Box(Modifier.fillMaxSize().testTag("rtl-plans-page")) { Text("Plans") }
                        },
                        mediaContent = {
                            Box(Modifier.fillMaxSize().testTag("rtl-media-page")) { Text("Media") }
                        },
                    )
                }
            }
        }

        // In RTL, logical swipe-to-reply is physical swipe-LEFT (dx * -1 > 0).
        compose.onNodeWithTag("rtl-incoming-bubble").performTouchInput {
            swipe(
                start = Offset(width * 0.80f, centerY),
                end = Offset(width * 0.05f, centerY),
                durationMillis = 260,
            )
        }
        compose.waitForIdle()
        assertEquals(1, incomingReplies)
        assertEquals(ChatArtifactPage.CHAT.index, pager.currentPage)

        // In RTL, physical swipe-RIGHT advances HorizontalPager from Chat (0) -> Plans (1)!
        compose.onNodeWithTag("rtl-incoming-bubble").performTouchInput {
            swipeRight(startX = width * 0.15f, endX = width * 1.5f, durationMillis = 250)
        }
        compose.waitUntil(3_000) { pager.currentPage == ChatArtifactPage.PLANS.index }
        compose.onNodeWithTag("rtl-plans-page").assertIsDisplayed()
        assertEquals(1, incomingReplies)
    }
}
