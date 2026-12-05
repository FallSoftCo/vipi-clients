package co.fallsoft.vipi

import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.transport.ServiceFailure
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.Test

class RegularMediaPairVoiceDeviceTest : RegularMediaPairBase() {
    @Test
    fun playExistingVoiceNotesInTheTimeline() =
        stage("voice-playback") { f ->
            val before = readState()
            val peer = UUID.fromString(before.getString("peer"))
            val arguments = InstrumentationRegistry.getArguments()
            val comparison = arguments.getString("otherIncomingVoiceID")?.let(UUID::fromString)
            val ids =
                if (comparison != null)
                    listOf(comparison, UUID.fromString(before.getString("sent_voice")))
                else
                    listOf("voice", "locked")
                        .sortedByDescending { before.getLong("${it}_duration_ms") }
                        .map { UUID.fromString(before.getString("sent_$it")) }
            check(ids.distinct().size == 2)
            f.launch()
            compose.waitUntil(25_000) {
                f.model.chat?.ready == true && f.model.screen == Screen.HOME
            }
            val chat = requireNotNull(f.model.chat)
            if (comparison != null)
                compose.waitUntil(25_000) {
                    chat.messages(peer).any { it.id == comparison && !it.outgoing }
                }
            val incomingID = arguments.getString("incomingVoiceID")?.let(UUID::fromString)
            val expectedHash = arguments.getString("incomingVoiceSHA256")
            if (incomingID != null) {
                require(expectedHash != null && expectedHash.matches(Regex("[a-f0-9]{64}")))
                compose.waitUntil(25_000) {
                    chat.messages(peer).any { it.id == incomingID && !it.outgoing }
                }
            }
            val voiceIDs =
                chat
                    .messages(peer)
                    .filter { it.attachments.any { a -> a.kind == AttachmentKind.VOICE } }
                    .map { it.id }
                    .toSet()
            check(ids.all { it in voiceIDs })
            compose.onNodeWithTag("inbox-row-$peer").performClick()
            compose.waitUntil { f.model.screen == Screen.CONVERSATION }
            val play = app.getString(R.string.media_open_voice)
            val pause = app.getString(R.string.media_pause)
            fun inRow(id: UUID) = hasAnyAncestor(hasTestTag("message-row-$id"))
            fun button(id: UUID, action: String) =
                compose.onNode(hasContentDescription(action) and inRow(id))
            fun seconds(id: UUID): Int {
                val value =
                    compose
                        .onNode(
                            hasTestTag("voice-playback-position") and inRow(id),
                            useUnmergedTree = true,
                        )
                        .fetchSemanticsNode()
                        .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
                        .single()
                        .text
                return value.substringBefore(" / ").split(':').fold(0) { acc, part ->
                    acc * 60 + part.toInt()
                }
            }
            val first = ids[0]
            val second = ids[1]
            compose
                .onNodeWithTag("conversation-timeline")
                .performScrollToNode(hasTestTag("message-row-$first"))
            button(first, play).performClick()
            compose.waitUntil(12_000) { runCatching { seconds(first) > 0 }.getOrDefault(false) }
            button(first, pause).performClick()
            val paused = seconds(first)
            SystemClock.sleep(500)
            check(seconds(first) == paused)
            capture(f, "01-note-paused-inline")
            button(first, play).performClick()
            button(first, pause).assertExists()
            compose
                .onNodeWithTag("conversation-timeline")
                .performScrollToNode(hasTestTag("message-row-$second"))
            button(second, play).performClick()
            compose.waitUntil(8_000) {
                runCatching {
                        button(second, pause).assertExists()
                        true
                    }
                    .getOrDefault(false)
            }
            button(first, play).assertExists()
            capture(f, "02-second-note-playing-inline")
            compose.waitUntil(24_000) {
                runCatching {
                        button(second, play).assertExists()
                        true
                    }
                    .getOrDefault(false)
            }
            val secondCompletedSeconds = seconds(second)
            check(secondCompletedSeconds > 0)
            check(f.model.screen == Screen.CONVERSATION)
            val after =
                chat
                    .messages(peer)
                    .filter { it.attachments.any { a -> a.kind == AttachmentKind.VOICE } }
                    .map { it.id }
                    .toSet()
            check(after == voiceIDs)
            var incomingHash: String? = null
            var incomingRetried = false
            if (incomingID != null) {
                val incoming = chat.messages(peer).single { it.id == incomingID && !it.outgoing }
                val manifest = incoming.attachments.single { it.kind == AttachmentKind.VOICE }
                val repo = AttachmentRepository(app, requireNotNull(chat.profile).id)
                fun authenticatedHash(): String {
                    val clear = runBlocking { chat.openMedia(peer, manifest, repo) }
                    return try {
                        java.security.MessageDigest.getInstance("SHA-256")
                            .digest(clear.readBytes())
                            .joinToString("") { "%02x".format(it) }
                    } finally {
                        clear.delete()
                    }
                }
                fun exists(action: String) = runCatching {
                    button(incomingID, action).assertExists()
                    true
                }
                    .getOrDefault(false)
                val retry = app.getString(R.string.try_again)
                compose
                    .onNodeWithTag("conversation-timeline")
                    .performScrollToNode(hasTestTag("message-row-$incomingID"))
                button(incomingID, play).performClick()
                compose.waitUntil(20_000) { exists(pause) || exists(retry) }
                if (exists(retry)) {
                    incomingRetried = true
                    capture(f, "03-incoming-open-error")
                    button(incomingID, retry).performClick()
                    compose.waitUntil(20_000) { exists(pause) || exists(retry) }
                    if (exists(retry)) {
                        try {
                            authenticatedHash()
                        } catch (failure: Exception) {
                            val diagnostic =
                                JSONObject()
                                    .put(
                                        "exceptionTypes",
                                        org.json.JSONArray(
                                            generateSequence<Throwable>(failure) { it.cause }
                                                .map { it.javaClass.name }
                                                .take(8)
                                                .toList()
                                        ),
                                    )
                            if (failure is ServiceFailure)
                                diagnostic.put("status", failure.status).put("code", failure.code)
                            File(f.output, "incoming-open-diagnostic.json")
                                .writeText(diagnostic.toString(2))
                            throw AssertionError(
                                "The native incoming attachment read failed after explicit Retry"
                            )
                        }
                    }
                }
                compose.waitUntil(8_000) { exists(pause) || seconds(incomingID) > 0 }
                capture(f, "03-incoming-iPhone-note-inline")
                compose.waitUntil(24_000) { exists(play) && seconds(incomingID) > 0 }
                incomingHash = authenticatedHash()
                check(incomingHash == expectedHash)
            }
            File(f.output, "playback.json")
                .writeText(
                    JSONObject()
                        .put("sourceRun", config.getString("run"))
                        .put("first", first)
                        .put("second", second)
                        .put("pausedSeconds", paused)
                        .put("secondCompletedSeconds", secondCompletedSeconds)
                        .put("exactNoteIDsPreserved", true)
                        .put("otherNotePaused", true)
                        .put("incomingRetried", incomingRetried)
                        .put("incomingVoiceID", incomingID)
                        .put("incomingOpenedSHA256", incomingHash)
                        .put("fixtureSubmittedMessages", 0)
                        .toString(2)
                )
        }

    @Test
    fun deniedMicLeavesChatAndDraftUsable() =
        stage("deny") { f ->
            val peer = UUID.fromString(readState().getString("peer"))
            check(
                app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            )
            f.launch()
            compose.waitUntil(20_000) {
                f.model.chat?.ready == true && f.model.screen == Screen.HOME
            }
            compose.onNodeWithTag("inbox-row-$peer").performClick()
            val chat = requireNotNull(f.model.chat)
            val before = chat.messages(peer).filter { it.outgoing }.map { it.id }.toSet()
            compose.onNodeWithContentDescription("Hold to record a voice message").performClick()
            val request = By.res(java.util.regex.Pattern.compile(".*:id/permission_deny_button"))
            requireNotNull(f.device.wait(Until.findObject(request), 8000)).click()
            compose
                .onNodeWithText("Allow microphone access to record a voice message.")
                .assertIsDisplayed()
            compose.onNodeWithTag("message-input").performTextInput("Draft after denial")
            compose.onNodeWithTag("message-input").assertTextContains("Draft after denial")
            compose.onNodeWithTag("message-input").performTextClearance()
            check(chat.messages(peer).filter { it.outgoing }.map { it.id }.toSet() == before)
            capture(f, "10-mic-denied-text-available")
        }

    /** Capture final controls in the real paired conversation without admitting another message. */
    @Test
    fun inspectLockedControlsWithoutSending() =
        stage("locked-controls") { f ->
            val peer = UUID.fromString(readState().getString("peer"))
            f.launch()
            compose.waitUntil(25_000) {
                f.model.chat?.ready == true && f.model.screen == Screen.HOME
            }
            val chat = requireNotNull(f.model.chat)
            compose.onNodeWithTag("inbox-row-$peer").performClick()
            compose.waitUntil { f.model.screen == Screen.CONVERSATION }
            fun outgoingIDs() = chat.messages(peer).filter { it.outgoing }.map { it.id }.toSet()
            val before = outgoingIDs()
            check(
                app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            )
            compose
                .onNodeWithTag("voice-action")
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            compose.onNodeWithTag("voice-stop").assertIsDisplayed()
            compose.onNodeWithContentDescription("Send voice message").assertIsDisplayed()
            SystemClock.sleep(1700)
            capture(f, "01-handsfree-stop-and-send")
            compose.onNodeWithTag("voice-stop").performClick()
            compose
                .onNode(
                    hasTestTag("inline-voice-player") and
                        hasAnyAncestor(hasTestTag("voice-composer-active"))
                )
                .assertIsDisplayed()
            capture(f, "02-optional-inline-review")
            compose.onNodeWithTag("voice-discard").performClick()
            compose.onNodeWithTag("message-input").assertIsDisplayed()
            check(outgoingIDs() == before)
        }

    @Test fun sendRecordedVoice() = sendInlineVoice("voice", locked = false)

    @Test fun sendLockedVoice() = sendInlineVoice("locked", locked = true)

    private fun sendInlineVoice(stageName: String, locked: Boolean) =
        stage(stageName) { f ->
            f.launch()
            compose.waitUntil(25_000) {
                f.model.chat?.ready == true && f.model.screen == Screen.HOME
            }
            val state = readState()
            val chat = requireNotNull(f.model.chat)
            val peer =
                if (state.has("peer")) {
                    val known = UUID.fromString(state.getString("peer"))
                    if (
                        compose
                            .onAllNodesWithTag("inbox-row-$known")
                            .fetchSemanticsNodes()
                            .isNotEmpty()
                    )
                        compose.onNodeWithTag("inbox-row-$known").performClick()
                    else {
                        compose.runOnIdle { f.model.openConversation(known) }
                    }
                    known
                } else {
                    compose.onNodeWithTag("inbox-compose").performClick()
                    val lookup = compose.onNodeWithTag("new-chat-search")
                    lookup.performTextInput(config.getString("peer_username"))
                    lookup.performImeAction()
                    compose.waitUntil(12_000) {
                        f.model.screen == Screen.CONVERSATION && f.model.selectedPeer != null
                    }
                    requireNotNull(f.model.selectedPeer)
                }
            val idField = "sent_${stageName}"
            check(!state.has(idField))
            val existing =
                chat
                    .messages(peer)
                    .filter {
                        it.outgoing && it.attachments.any { a -> a.kind == AttachmentKind.VOICE }
                    }
                    .map { it.id }
                    .toSet()
            check(chat.profile?.id.toString() == state.getString("account"))
            val expected =
                if (locked) setOf(UUID.fromString(state.getString("sent_voice"))) else emptySet()
            check(existing == expected) { "Reconcile existing outgoing voice IDs before dispatch" }
            File(f.output, "before-touch.json")
                .writeText(
                    JSONObject()
                        .put("stage", stageName)
                        .put("account", state.getString("account"))
                        .put("peer", peer)
                        .put("existingOutgoingVoices", existing.size)
                        .toString()
                )
            if (
                app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED
            ) {
                compose
                    .onNodeWithContentDescription("Hold to record a voice message")
                    .performClick()
                val allow =
                    By.res(
                        java.util.regex.Pattern.compile(
                            ".*:id/permission_allow_foreground_only_button"
                        )
                    )
                requireNotNull(f.device.wait(Until.findObject(allow), 8000)).click()
                compose.waitUntil(5000) {
                    app.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
                        android.content.pm.PackageManager.PERMISSION_GRANTED
                }
            }
            f.hideKeyboard()
            capture(f, "00-${stageName}-composer")
            val mic =
                requireNotNull(
                        f.device.wait(
                            Until.findObject(By.desc("Hold to record a voice message")),
                            6000,
                        )
                    )
                    .visibleCenter
            val down = SystemClock.uptimeMillis()
            fun pointer(action: Int, y: Float) {
                val event =
                    android.view.MotionEvent.obtain(
                        down,
                        SystemClock.uptimeMillis(),
                        action,
                        mic.x.toFloat(),
                        y,
                        0,
                    )
                try {
                    check(inst.uiAutomation.injectInputEvent(event, true))
                } finally {
                    event.recycle()
                }
            }
            val holdMillis =
                InstrumentationRegistry.getArguments()
                    .getString("voiceHoldMillis")
                    ?.toLongOrNull()
                    ?.coerceIn(1700L, 12_000L) ?: 4500L
            pointer(android.view.MotionEvent.ACTION_DOWN, mic.y.toFloat())
            var released = false
            try {
                SystemClock.sleep(1000)
                compose.onNodeWithText(app.getString(R.string.voice_gestures)).assertIsDisplayed()
                compose.mainClock.advanceTimeBy(96)
                SystemClock.sleep(180)
                check(f.device.takeScreenshot(File(f.output, "01-${stageName}-live.png")))
                val y =
                    if (locked) mic.y - 90 * app.resources.displayMetrics.density
                    else mic.y.toFloat()
                if (locked) {
                    pointer(android.view.MotionEvent.ACTION_MOVE, y)
                    SystemClock.sleep(200)
                }
                SystemClock.sleep(holdMillis - 1000)
                pointer(android.view.MotionEvent.ACTION_UP, y)
                released = true
            } finally {
                if (!released)
                    runCatching { pointer(android.view.MotionEvent.ACTION_CANCEL, mic.y.toFloat()) }
            }
            if (locked) {
                compose.onNodeWithContentDescription("Finish recording").performClick()
                compose.waitUntil(6000) {
                    compose
                        .onAllNodesWithContentDescription("Send voice message")
                        .fetchSemanticsNodes()
                        .isNotEmpty()
                }
                check(
                    chat.messages(peer).none {
                        it.outgoing &&
                            it.id !in existing &&
                            it.attachments.any { a -> a.kind == AttachmentKind.VOICE }
                    }
                )
                val draft = hasAnyAncestor(hasTestTag("voice-composer-active"))
                compose.onNode(hasContentDescription("Play voice message") and draft).performClick()
                compose.waitUntil(4000) {
                    compose
                        .onAllNodes(hasContentDescription("Pause") and draft)
                        .fetchSemanticsNodes()
                        .isNotEmpty()
                }
                compose.onNode(hasContentDescription("Pause") and draft).performClick()
                capture(f, "02-locked-inline-review")
                compose.onNodeWithContentDescription("Send voice message").performClick()
            }
            compose.waitUntil(35_000) {
                chat.messages(peer).any { row ->
                    row.outgoing &&
                        row.id !in existing &&
                        row.attachments.any { it.kind == AttachmentKind.VOICE } &&
                        row.state in setOf("accepted", "delivered", "read")
                }
            }
            val row =
                chat.messages(peer).single {
                    it.outgoing &&
                        it.id !in existing &&
                        it.attachments.any { a -> a.kind == AttachmentKind.VOICE }
                }
            val voice = row.attachments.single()
            check((voice.durationMillis ?: 0L) in 500L..20_000L)
            val clear = runBlocking {
                AttachmentRepository(app, requireNotNull(chat.profile).id).openLocal(voice)
            }
            val hash =
                try {
                    clear.copyTo(
                        File(app.filesDir, "regular-media-$runID-${stageName}.m4a"),
                        overwrite = false,
                    )
                    java.security.MessageDigest.getInstance("SHA-256")
                        .digest(clear.readBytes())
                        .joinToString("") { "%02x".format(it) }
                } finally {
                    clear.delete()
                }
            stateFile.writeText(
                state
                    .put("peer", peer)
                    .put(idField, row.id)
                    .put("${stageName}_sha256", hash)
                    .put("${stageName}_duration_ms", voice.durationMillis)
                    .put("${stageName}_state", row.state)
                    .toString()
            )
            capture(f, "03-${stageName}-sent")
        }
}
