package co.fallsoft.vipi.chat

import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.ui.Appearance
import co.fallsoft.vipi.ui.VipiTheme
import java.io.File
import java.util.Locale
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical Pixel 6 verification for Android Slice RC6-A18:
 * - Renders `Scaffold(widthIn(max = 680.dp))` + `InboxInviteCard` + `NewChatFab` in real device
 *   configuration (`LocalConfiguration.current.screenHeightDp`) and asserts the invite card clears
 *   the compact landscape FAB with >= 8dp gap.
 * - Benchmarks `MessageRequests.classifyPeersInTransaction` on real SQLCipher/KeyStore
 *   `MessageVault` with 300 unaccepted incoming threads and 100 drafts.
 */
@RunWith(AndroidJUnit4::class)
class Rc6A18InboxFabLandscapeDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Composable
    private fun HarnessContent() {
        val screenHeightDp = LocalConfiguration.current.screenHeightDp
        val inviteEndPadding =
            inboxInviteCardEndPaddingDp(screenHeightDp = screenHeightDp, fabVisible = true).dp
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Scaffold(
                modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                floatingActionButtonPosition = FabPosition.End,
                floatingActionButton = { NewChatFab(onClick = {}, motionEnabled = false) },
            ) { insets ->
                Box(
                    Modifier.fillMaxSize().padding(insets),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                        Spacer(Modifier.height(72.dp))
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(bottom = 88.dp),
                        ) {
                            item("row-1") {
                                InboxRow(
                                    id = UUID.fromString("00000000-0000-0000-0000-000000000001"),
                                    name = "RC6B_QA_GRP_R2",
                                    unreadCount = 0,
                                    time = 1_765_700_000_000L,
                                    streak = 0,
                                    group = true,
                                    open = {},
                                ) {
                                    Text("RC6C_LV_GV2_20SB")
                                }
                            }
                            item("row-2") {
                                InboxRow(
                                    id = UUID.fromString("00000000-0000-0000-0000-000000000002"),
                                    name = "Vipi QA iOS",
                                    unreadCount = 0,
                                    time = 1_765_699_940_000L,
                                    streak = 0,
                                    group = false,
                                    open = {},
                                ) {
                                    Text("RC6C_DM_SE_3S_B")
                                }
                            }
                            item("inbox-invite") {
                                InboxInviteCard(
                                    busy = false,
                                    error = false,
                                    motionEnabled = false,
                                    endPadding = inviteEndPadding,
                                    onInvite = {},
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Test
    fun inviteCardClearsCompactFabWithoutOverlapInCurrentOrientation() {
        var heightDp = 0
        compose.runOnUiThread {
            compose.activity.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        }
        compose.setContent {
            heightDp = LocalConfiguration.current.screenHeightDp
            VipiTheme(Appearance.LIGHT) { HarnessContent() }
        }
        compose.waitUntil(timeoutMillis = 5_000L) { shouldUseCompactNewChatFab(heightDp) }
        compose.waitForIdle()
        val cardBounds = compose.onNodeWithTag("inbox-invite-card").getUnclippedBoundsInRoot()
        val fabBounds = compose.onNodeWithTag("inbox-compose").getUnclippedBoundsInRoot()
        val verticalOverlap = cardBounds.top < fabBounds.bottom && cardBounds.bottom > fabBounds.top
        Log.i(
            "RC6A18",
            "heightDp=$heightDp card=$cardBounds fab=$fabBounds verticalOverlap=$verticalOverlap",
        )
        assertTrue(
            "Expected compact landscape heightDp < 500, got $heightDp",
            shouldUseCompactNewChatFab(heightDp),
        )
        assertTrue(
            "Expected >= 8dp gap between invite card (${cardBounds.right}) and compact FAB (${fabBounds.left})",
            cardBounds.right + 8.dp <= fabBounds.left,
        )
        // Keep the frame briefly visible only if the caller passes screenshot arg.
        val holdMs =
            InstrumentationRegistry.getArguments().getString("hold_ms")?.toLongOrNull() ?: 0L
        if (holdMs > 0L) {
            Thread.sleep(holdMs.coerceAtMost(8_000L))
        }
    }

    @Test
    fun messageRequests300Threads100DraftsRealVaultBenchmarkOnPixel6() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(context.cacheDir, "rc6a18-bench-${UUID.randomUUID()}").apply { mkdirs() }
        val isolated =
            object : ContextWrapper(context) {
                override fun getNoBackupFilesDir() = root

                override fun getApplicationContext() = this
            }
        val account = UUID.randomUUID()
        val baseTs = 1_765_700_000_000L
        try {
            MessageVault(isolated, account).use { vault ->
                val threads = ArrayList<ChatThread>(300)
                vault.transaction {
                    for (idx in 0 until 300) {
                        val peer = UUID.randomUUID()
                        val msgId = UUID.randomUUID()
                        val ts = baseTs + idx
                        val cursor = "$peer/" + String.format(Locale.ROOT, "%019d", ts) + "/$msgId"
                        val env = ChatEnvelope(msgId, peer, account, ts, 4, ByteArray(48) { 7 })
                        vault.put(
                            "incoming",
                            msgId.toString(),
                            StoredChat(env, "Request $idx", "delivered").encode(),
                        )
                        vault.put(
                            "history",
                            cursor,
                            JSONObject()
                                .put("kind", "incoming")
                                .put("id", msgId.toString())
                                .toString()
                                .toByteArray(Charsets.UTF_8),
                        )
                        vault.put(
                            "thread",
                            peer.toString(),
                            JSONObject()
                                .put("peer", peer.toString())
                                .put("latest", cursor)
                                .put("unread", 1)
                                .toString()
                                .toByteArray(Charsets.UTF_8),
                        )
                        threads +=
                            ChatThread(
                                peer = peer,
                                latest =
                                    ChatItem(
                                        id = msgId,
                                        peer = peer,
                                        text = "Request $idx",
                                        createdAt = ts,
                                        outgoing = false,
                                        state = "delivered",
                                        cursor = cursor,
                                    ),
                                unread = 1,
                            )
                    }
                    repeat(99) { idx ->
                        val id = UUID.randomUUID()
                        vault.put(
                            "draft",
                            id.toString(),
                            DraftChat(id, UUID.randomUUID(), "Draft $idx", baseTs + 1000 + idx)
                                .encode(),
                        )
                    }
                    val draftReplyId = UUID.randomUUID()
                    vault.put(
                        "draft",
                        draftReplyId.toString(),
                        DraftChat(draftReplyId, threads[42].peer, "Reply", baseTs + 2000).encode(),
                    )
                }

                val t0 = System.nanoTime()
                val first = vault.transaction {
                    MessageRequests.classifyPeersInTransaction(vault, threads, emptySet())
                }
                val coldMs = (System.nanoTime() - t0) / 1_000_000.0
                val t1 = System.nanoTime()
                val second = vault.transaction {
                    MessageRequests.classifyPeersInTransaction(vault, threads, emptySet())
                }
                val warmMs = (System.nanoTime() - t1) / 1_000_000.0
                Log.i(
                    "RC6A18",
                    "RealVault 300x100 classifyPeers coldMs=${"%.1f".format(coldMs)} warmMs=${"%.1f".format(warmMs)} accepted=${first.first.size} pending=${first.second.size}",
                )
                assertEquals(setOf(threads[42].peer), first.first)
                assertEquals(299, first.second.size)
                assertEquals(first, second)
                assertTrue("Expected warm reload under 2000ms, got ${warmMs}ms", warmMs < 2_000.0)
            }
        } finally {
            root.deleteRecursively()
        }
    }
}
