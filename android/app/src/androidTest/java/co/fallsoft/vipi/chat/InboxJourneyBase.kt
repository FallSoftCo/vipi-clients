package co.fallsoft.vipi

import android.app.Activity
import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.chat.ChatEnvelope
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.MessageVault
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule

/**
 * Actual production root/navigation + encrypted local history. Explicit synthetic history and a
 * held translation boundary; no live users, SDK/voice certification, network delivery or fabricated
 * translation outputs.
 */
abstract class InboxJourneyBase {
    @get:Rule val compose = createEmptyComposeRule()

    internal data class Row(
        val peer: UUID,
        val name: String,
        val text: String,
        val time: Long,
        val outgoing: Boolean = false,
        val unread: Int = 0,
        val id: UUID = UUID.randomUUID(),
    )

    internal fun screen(f: MainActivityJourneyFixture, value: Screen) =
        compose.waitUntil(15_000) { f.model.screen == value && f.model.chat?.ready == true }

    internal fun paint(f: MainActivityJourneyFixture, name: String) {
        compose.mainClock.advanceTimeBy(300)
        compose.waitForIdle()
        repeat(2) {
            val latch = CountDownLatch(1)
            f.instrumentation.runOnMainSync {
                val activity =
                    ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .single() as Activity
                val root = activity.window.decorView
                check(root.isHardwareAccelerated)
                root.viewTreeObserver.registerFrameCommitCallback { latch.countDown() }
                root.invalidate()
            }
            check(latch.await(3, TimeUnit.SECONDS)) { "Native frame did not commit" }
        }
        f.capture(name)
    }

    internal fun geometry(f: MainActivityJourneyFixture, name: String, rows: List<Row>) {
        val window = f.unobscuredWindow()
        val list = compose.onNodeWithTag("inbox-list").fetchSemanticsNode().boundsInWindow
        val bounds = JSONArray()
        for (row in rows) {
            val b =
                compose.onNodeWithTag("inbox-row-${row.peer}").fetchSemanticsNode().boundsInWindow
            assertTrue(
                "Whole row width stays within screen",
                b.left >= window.left && b.right <= window.right,
            )
            assertTrue(
                "Native row has >=48dp touch height",
                b.height >= 48 * f.base.resources.displayMetrics.density,
            )
            val date =
                compose
                    .onNodeWithTag("inbox-date-${row.peer}", useUnmergedTree = true)
                    .fetchSemanticsNode()
                    .boundsInWindow
            assertTrue(
                "Date fits within its row",
                date.left >= b.left &&
                    date.right <= b.right &&
                    date.top >= b.top &&
                    date.bottom <= b.bottom,
            )
            bounds.put(
                JSONObject()
                    .put("peer", row.peer)
                    .put("name", row.name)
                    .put("row", b.toString())
                    .put("date", date.toString())
            )
        }
        File(f.output, "$name-bounds.json")
            .writeText(JSONObject().put("list", list.toString()).put("rows", bounds).toString(2))
    }

    internal fun seed(app: Application, service: JourneyServices, rows: List<Row>) {
        MessageVault(app, service.account).use { vault ->
            ConversationHistory(vault)
            vault.transaction {
                for ((index, row) in rows.withIndex()) {
                    vault.put(
                        "contact",
                        row.peer.toString(),
                        ChatProfile(row.peer, "friend_$index", row.name)
                            .json()
                            .toString()
                            .toByteArray(),
                    )
                    vault.put("accepted-peer", row.peer.toString(), byteArrayOf(1))
                    repeat(maxOf(1, row.unread)) { n ->
                        val id = if (n == 0) row.id else UUID.randomUUID()
                        val time = row.time - n
                        val envelope =
                            ChatEnvelope(
                                id,
                                if (row.outgoing) service.account else row.peer,
                                if (row.outgoing) row.peer else service.account,
                                time,
                                1,
                                byteArrayOf(1),
                            )
                        val kind = if (row.outgoing) "outgoing" else "incoming"
                        vault.put(
                            kind,
                            id.toString(),
                            StoredChat(envelope, row.text, "delivered", row.unread == 0).encode(),
                        )
                        ConversationHistory.record(
                            vault,
                            kind,
                            id,
                            row.peer,
                            time,
                            unread = row.unread > 0,
                        )
                        if (row.peer == service.peer) service.generatedPeerReplies[id] = row.text
                    }
                }
            }
        }
    }
}
