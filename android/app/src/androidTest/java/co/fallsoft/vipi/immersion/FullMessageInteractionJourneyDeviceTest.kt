package co.fallsoft.vipi

import android.graphics.Rect
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.backup.HistoryBackupCodec
import co.fallsoft.vipi.backup.HistoryBackupStore
import co.fallsoft.vipi.debug.MessageAudioQualification
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FullMessageInteractionJourneyDeviceTest : FullMessageJourneyBase() {
    @Test
    fun actualFriendSendIncomingHoldScriptAndPracticeAudioKeepDraftAndHistory() {
        runBlocking {
            cachedLocalTranslation().use { it.prepare("en", practice, cellularAllowed = false) }
        }
        val audioEvents = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()
        MessageAudioQualification.attach { audioEvents += it }
        val previewText = "The orange umbrella is next to the front door."
        val previewGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val previewCalls = java.util.concurrent.atomic.AtomicInteger()
        val services =
            JourneyServices(
                profileRequired = false,
                expectedFriendPosts = 2,
                translationFactory = {
                    object : LanguageTranslation {
                        private val actual = cachedLocalTranslation()

                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = actual.prepare(source, target, cellularAllowed)

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ): String {
                            if (text == previewText) {
                                previewCalls.incrementAndGet()
                                previewGate.await()
                            }
                            return actual.translate(text, source, target)
                        }

                        override fun close() = actual.close()
                    }
                },
            )
        MainActivityJourneyFixture(
                "full-message-friend",
                { app -> services.model(app).apply { selectTarget(practice) } },
            )
            .use { f ->
                f.bindConversationCapture(compose, "message-input")
                val cuePreferences =
                    f.base.getSharedPreferences(
                        "full-message-gestures",
                        android.content.Context.MODE_PRIVATE,
                    )
                val cueWasPresent = cuePreferences.contains("hold-script-policy-1")
                val cueWasSeen = cuePreferences.getBoolean("hold-script-policy-1", false)
                try {
                    f.launch()
                    screen(f, Screen.HOME)
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.nav_new_chat))
                        .performTouchInput { click() }
                    screen(f, Screen.NEW_CHAT)
                    compose
                        .onNode(hasSetTextAction())
                        .performScrollTo()
                        .performTextInput("journey_friend")
                    compose.onNode(hasSetTextAction()).performImeAction()
                    screen(f, Screen.CONVERSATION)
                    compose.onNodeWithTag("message-input").assertIsDisplayed()
                    val prompt = "I left my blue notebook by the kitchen window yesterday."
                    compose
                        .onNodeWithTag("message-input")
                        .performTouchInput { click() }
                        .performTextInput(prompt)
                    compose.onNodeWithTag("message-send").assertIsEnabled().performTouchInput {
                        click()
                    }
                    compose.waitUntil(15_000) {
                        services.friendPosts.get() == 1 && services.peerReceived == prompt
                    }
                    f.device.pressBack()
                    noPlayback(f) // Existing sent history is silent with OFF default.
                    compose.onNodeWithTag("conversation-autoplay").assertIsOff().performTouchInput {
                        click()
                    }
                    compose.onNodeWithTag("conversation-autoplay").assertIsOn()
                    noPlayback(f) // Enabling must not replay that existing message.
                    compose.runOnIdle { services.queuePeerReplyAndSignalInbox() }
                    compose.waitUntil(15_000) { services.friendReplyReceipts.get() == 1 }
                    val audioProof = JSONArray()
                    fun stage(name: String, id: String) = audioEvents.filter {
                        it.optString("stage") == name && it.optString("id") == id
                    }
                    fun awaitFullAutoplay(id: String, original: String) {
                        val deviceAudio = f.base.getSystemService(AudioManager::class.java)
                        var osActiveObserved = false
                        compose.waitUntil(180_000) {
                            osActiveObserved = osActiveObserved || deviceAudio.isMusicActive
                            stage("pcm_completed", id).size == 1
                        }
                        val value =
                            requireNotNull(f.model.chat?.translations?.state(id, original)?.value)
                        val request = stage("speech_request", id).single()
                        assertEquals(practice, request.getString("practice_language"))
                        assertEquals(value.practiceText, request.getString("practice_text"))
                        assertEquals(1, stage("pcm_started", id).size)
                        assertEquals(1, stage("pcm_completed", id).size)
                        assertTrue(
                            stage("auto_failure", id).isEmpty() &&
                                stage("speech_failure", id).isEmpty()
                        )
                        audioProof.put(
                            JSONObject()
                                .put("id", id)
                                .put("original", original)
                                .put("practice", value.practiceText)
                                .put("native_pcm_start_and_end", true)
                                .put("os_music_active_observed", osActiveObserved)
                        )
                        File(f.output, "ordered-autoplay-proof.json")
                            .writeText(audioProof.toString(2))
                    }
                    awaitFullAutoplay(
                        requireNotNull(services.friendReplyId).toString(),
                        services.friendReply,
                    )
                    f.capture("friend-00-new-incoming-autoplay-completed")
                    compose.onNodeWithTag("conversation-autoplay").performTouchInput { click() }
                    compose.onNodeWithTag("conversation-autoplay").assertIsOff()
                    val chat = requireNotNull(f.model.chat)
                    val messages = chat.messages(services.peer).sortedBy { it.createdAt }
                    assertEquals(listOf(prompt, services.friendReply), messages.map { it.text })
                    val translation = requireNotNull(chat.translations)
                    nativeMeaningsAndScriptAndAudio(
                        f,
                        translation,
                        messages.associate { it.id.toString() to it.text },
                        "friend",
                    )
                    compose.onNodeWithTag("conversation-options").performTouchInput { click() }
                    compose.onNodeWithTag("conversation-report").performTouchInput { click() }
                    compose
                        .onNodeWithTag("report-choice-${services.friendReplyId}")
                        .performScrollTo()
                        .performTouchInput { click() }
                    compose
                        .onNodeWithText(services.friendReply)
                        .performScrollTo()
                        .assertIsDisplayed()
                    f.capture("friend-report-original-review")
                    compose
                        .onNodeWithText(f.base.getString(R.string.cancel_action))
                        .performTouchInput { click() }
                    assertEquals(0, services.reportPosts.get())
                    val savedDraft = "Keep this exact unsent draft: café ☕."
                    fun draftSnapshot(label: String): JSONObject {
                        val config =
                            compose.onNodeWithTag("message-input").fetchSemanticsNode().config
                        var stored: String? = null
                        f.instrumentation.runOnMainSync {
                            stored = f.model.chat?.compose(services.peer)
                        }
                        val result =
                            JSONObject()
                                .put("editor", config[SemanticsProperties.EditableText].text)
                                .put(
                                    "editor_enabled",
                                    !config.contains(SemanticsProperties.Disabled),
                                )
                                .put("editor_focused", config[SemanticsProperties.Focused])
                                .put("vault", stored ?: JSONObject.NULL)
                                .put("screen", f.model.screen.name)
                                .put("uptime_ms", SystemClock.uptimeMillis())
                        File(f.output, "$label-draft.json").writeText(result.toString(2))
                        return result
                    }
                    fun restoredDraft(label: String) {
                        val initial = draftSnapshot("$label-initial")
                        assertEquals(
                            "Lifecycle must retain exact encrypted draft",
                            savedDraft,
                            initial.getString("vault"),
                        )
                        if (initial.getString("editor") != savedDraft)
                            assertFalse(
                                "An unhydrated editor must not accept edits over an existing saved draft: $initial",
                                initial.getBoolean("editor_enabled"),
                            )
                        compose.waitUntil(8_000) {
                            compose
                                .onNodeWithTag("message-input")
                                .fetchSemanticsNode()
                                .config[SemanticsProperties.EditableText]
                                .text == savedDraft
                        }
                        val final = draftSnapshot("$label-restored")
                        assertEquals(savedDraft, final.getString("vault"))
                    }
                    compose
                        .onNodeWithTag("message-input")
                        .performTouchInput { click() }
                        .assertIsFocused()
                        .performTextInput(savedDraft)
                    compose.waitUntil(8_000) {
                        compose
                            .onNodeWithTag("message-input")
                            .fetchSemanticsNode()
                            .config[SemanticsProperties.EditableText]
                            .text == savedDraft
                    }
                    selectNativeDraftEnd(
                        compose,
                        f,
                        savedDraft,
                        "friend-draft-native-end-before-background",
                    )
                    assertTrue(f.device.pressKeyCode(android.view.KeyEvent.KEYCODE_X))
                    compose.waitUntil(5_000) {
                        f.focusedNativeEditor(savedDraft + "x")?.textSelectionEnd ==
                            savedDraft.length + 1
                    }
                    assertTrue(f.device.pressKeyCode(android.view.KeyEvent.KEYCODE_DEL))
                    compose.waitUntil(5_000) {
                        f.focusedNativeEditor(savedDraft)?.textSelectionEnd == savedDraft.length
                    }
                    assertNativeDraftEndLine(
                        compose,
                        f,
                        "message-input",
                        savedDraft,
                        "friend-draft-current-line-caret-before-background",
                        requireInternalScroll = false,
                    )
                    assertEquals(savedDraft, draftSnapshot("before-background").getString("vault"))
                    touchCopyOriginals(
                        f,
                        "conversation",
                        "message-input",
                        messages.associate { it.id.toString() to it.text },
                        audioEvents,
                        expectImeVisible = true,
                    )
                    assertEquals(savedDraft, chat.compose(services.peer))
                    assertEquals(0, services.reportPosts.get())
                    f.backgroundAndResume()
                    restoredDraft("after-background")
                    f.recreate()
                    screen(f, Screen.CONVERSATION)
                    restoredDraft("after-recreation")
                    assertEquals(
                        listOf(prompt, services.friendReply),
                        requireNotNull(f.model.chat)
                            .messages(services.peer)
                            .sortedBy { it.createdAt }
                            .map { it.text },
                    )
                    assertEquals(1, services.friendPosts.get())
                    services.assertNoPurchase()
                    f.capture("friend-05-draft-and-history-after-recreation")
                    // Several distinct durable arrivals, no retry/replay of a missed
                    // item. The actual UI must publish and consume each once.
                    compose.onNodeWithTag("conversation-autoplay").assertIsOff().performTouchInput {
                        click()
                    }
                    noPlayback(f)
                    val secondText = "The green folder is beside the front door."
                    var second: java.util.UUID? = null
                    compose.runOnIdle {
                        second = services.queueAdditionalPeerReplyAndSignalInbox(secondText)
                    }
                    awaitFullAutoplay(requireNotNull(second).toString(), secondText)
                    compose.onNodeWithTag("conversation-autoplay").performTouchInput { click() }
                    val silentText = "This third message arrives while autoplay is off."
                    var silent: java.util.UUID? = null
                    compose.runOnIdle {
                        silent = services.queueAdditionalPeerReplyAndSignalInbox(silentText)
                    }
                    compose.waitUntil(15_000) { services.friendReplyReceipts.get() == 3 }
                    compose.waitUntil(180_000) {
                        f.model.chat
                            ?.translations
                            ?.state(requireNotNull(silent).toString(), silentText)
                            ?.phase == MessageTranslationPhase.READY
                    }
                    noPlayback(f)
                    assertTrue(stage("speech_request", requireNotNull(silent).toString()).isEmpty())
                    compose.onNodeWithTag("conversation-autoplay").performTouchInput { click() }
                    noPlayback(f)
                    f.backgroundAndResume()
                    compose.onNodeWithTag("conversation-autoplay").assertIsOff()
                    noPlayback(f)
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.nav_back))
                        .performTouchInput { click() }
                    screen(f, Screen.HOME)
                    compose.onNodeWithText("Journey Friend").performScrollTo().performTouchInput {
                        click()
                    }
                    screen(f, Screen.CONVERSATION)
                    compose.onNodeWithTag("conversation-autoplay").assertIsOff()
                    noPlayback(f)
                    compose.onNodeWithTag("conversation-autoplay").performTouchInput { click() }
                    val reopenedText = "We can meet near the station after lunch."
                    var reopened: java.util.UUID? = null
                    compose.runOnIdle {
                        reopened = services.queueAdditionalPeerReplyAndSignalInbox(reopenedText)
                    }
                    awaitFullAutoplay(requireNotNull(reopened).toString(), reopenedText)
                    val nextSent = "I will bring the small green folder tomorrow."
                    compose
                        .onNodeWithTag("message-input")
                        .performTouchInput { click() }
                        .performTextReplacement(nextSent)
                    compose.onNodeWithTag("message-send").assertIsEnabled().performTouchInput {
                        click()
                    }
                    compose.waitUntil(15_000) {
                        services.friendPosts.get() == 2 && services.peerReceived == nextSent
                    }
                    awaitFullAutoplay(
                        requireNotNull(services.outgoingFriendId).toString(),
                        nextSent,
                    )
                    compose.onNodeWithTag("conversation-autoplay").performTouchInput { click() }
                    assertEquals(4, services.friendReplyReceipts.get())
                    assertEquals(4, audioProof.length())
                    assertTrue(stage("speech_request", requireNotNull(silent).toString()).isEmpty())
                    assertEquals(6, requireNotNull(f.model.chat).messages(services.peer).size)
                    compose
                        .onNodeWithTag("message-input")
                        .performTextInput("Keep this exact unsent draft: café ☕.")
                    f.recreate()
                    screen(f, Screen.CONVERSATION)
                    restoredDraft("final-recreation")
                    services.assertNoPurchase()
                    f.capture("friend-06-arrival-sequence-and-originals-retained")
                    f.device.pressBack()
                    screen(f, Screen.HOME)
                    val translatedSent =
                        requireNotNull(chat.translations)
                            .state(requireNotNull(services.outgoingFriendId).toString(), nextSent)
                            ?.value
                    assertNotNull(translatedSent)
                    compose
                        .onNodeWithTag(
                            "home-message-preview-${services.outgoingFriendId}",
                            useUnmergedTree = true,
                        )
                        .assertTextEquals(
                            requireNotNull(translatedSent).let {
                                it.practiceReading ?: it.practiceText
                            }
                        )
                        .assertIsDisplayed()
                    f.capture("friend-07-home-cached-practice-preview")
                    var uncached: java.util.UUID? = null
                    compose.runOnIdle {
                        uncached = services.queueAdditionalPeerReplyAndSignalInbox(previewText)
                    }
                    compose.waitUntil(15_000) {
                        previewCalls.get() == 1 &&
                            compose
                                .onAllNodesWithTag(
                                    "home-message-preview-${requireNotNull(uncached)}",
                                    useUnmergedTree = true,
                                )
                                .fetchSemanticsNodes()
                                .size == 1
                    }
                    compose
                        .onNodeWithTag(
                            "home-message-preview-${requireNotNull(uncached)}",
                            useUnmergedTree = true,
                        )
                        .assertTextEquals(previewText)
                        .assertIsDisplayed()
                    f.capture("friend-08-home-pending-visible-preview")
                    compose.onNodeWithText("Journey Friend").performTouchInput { click() }
                    screen(f, Screen.CONVERSATION)
                    compose.onNodeWithTag("message-input").assertIsDisplayed()
                    previewGate.complete(Unit)
                    compose.waitUntil(180_000) {
                        chat.translations
                            ?.state(requireNotNull(uncached).toString(), previewText)
                            ?.phase == MessageTranslationPhase.READY
                    }
                    assertEquals(
                        "Home and opened chat must share one actual native translation",
                        1,
                        previewCalls.get(),
                    )
                    f.device.pressBack()
                    screen(f, Screen.HOME)
                    val previewResult =
                        requireNotNull(
                            chat.translations
                                ?.state(requireNotNull(uncached).toString(), previewText)
                                ?.value
                        )
                    compose
                        .onNodeWithTag(
                            "home-message-preview-${requireNotNull(uncached)}",
                            useUnmergedTree = true,
                        )
                        .assertTextEquals(
                            previewResult.practiceReading ?: previewResult.practiceText
                        )
                        .assertIsDisplayed()
                    f.capture("friend-09-home-completed-practice-preview")
                    // QA-owned policy flag only. Existing signed-in history must
                    // discover the new gesture policy without onboarding again.
                    assertTrue(cuePreferences.edit().remove("hold-script-policy-1").commit())
                    compose.onNodeWithText("Journey Friend").performTouchInput { click() }
                    screen(f, Screen.CONVERSATION)
                    compose.onNodeWithTag("message-input").assertIsDisplayed()
                    if (
                        f.base.resources.configuration.orientation ==
                            android.content.res.Configuration.ORIENTATION_LANDSCAPE
                    ) {
                        compose.onNodeWithTag("full-message-gesture-cue").assertDoesNotExist()
                        assertFalse(
                            "Deferred cue must not mark itself learned",
                            cuePreferences.getBoolean("hold-script-policy-1", false),
                        )
                        f.capture("friend-10-constrained-cue-deferred")
                    } else {
                        compose.waitUntil(5_000) {
                            compose
                                .onAllNodesWithTag("full-message-gesture-cue")
                                .fetchSemanticsNodes()
                                .size == 1
                        }
                        val cue =
                            compose
                                .onNodeWithTag("full-message-gesture-cue")
                                .fetchSemanticsNode()
                                .boundsInWindow
                        val timeline =
                            compose
                                .onNodeWithTag("conversation-timeline")
                                .fetchSemanticsNode()
                                .boundsInWindow
                        val editor =
                            compose
                                .onNodeWithTag("message-input")
                                .fetchSemanticsNode()
                                .boundsInWindow
                        assertTrue(timeline.bottom <= cue.top && cue.bottom <= editor.top)
                        assertTrue(
                            f.unobscuredWindow()
                                .contains(
                                    Rect(
                                        kotlin.math.floor(cue.left).toInt(),
                                        kotlin.math.floor(cue.top).toInt(),
                                        kotlin.math.ceil(cue.right).toInt(),
                                        kotlin.math.ceil(cue.bottom).toInt(),
                                    )
                                )
                        )
                        f.instrumentation.runOnMainSync {
                            f.paragraphs().forEach { view ->
                                val visible = Rect()
                                if (view.getGlobalVisibleRect(visible))
                                    assertTrue(
                                        "Cue must not cover actual visible message paint",
                                        visible.bottom <= cue.top,
                                    )
                            }
                        }
                        f.capture("friend-10-existing-history-gesture-cue")
                        compose.onNodeWithTag("conversation-timeline").performTouchInput {
                            doubleClick(center)
                        }
                        compose.waitUntil(5_000) {
                            compose
                                .onAllNodesWithTag("full-message-gesture-cue")
                                .fetchSemanticsNodes()
                                .isEmpty()
                        }
                        compose.waitUntil(5_000) {
                            faces(f, setOf(previewText)).any {
                                it.displayed == previewResult.practiceText
                            }
                        }
                        noPlayback(f)
                        assertEquals(
                            "Learning gestures must preserve the timeline reservation",
                            timeline,
                            compose
                                .onNodeWithTag("conversation-timeline")
                                .fetchSemanticsNode()
                                .boundsInWindow,
                        )
                        f.capture("friend-11-cue-learned-reservation-retained")
                    }
                    // Reuse the real Gboard/layout/painted-caret regression rather
                    // than inferring text visibility from a containing field.
                    assertTrue(cuePreferences.edit().remove("hold-script-policy-1").commit())
                    exerciseShortLandscapeComposer(
                        compose,
                        f,
                        "message-input",
                        "message-send",
                        savedDraft,
                        "friend-12-current-draft-short-landscape",
                        requireContentDirection = true,
                        requireCompactTranscript = true,
                    )
                    val constrainedCapture =
                        JSONObject(
                            File(f.output, "friend-12-current-draft-short-landscape.json")
                                .readText()
                        )
                    assertEquals(
                        "actual_compose_timeline_editor_window_IME_intersection",
                        constrainedCapture.getString("visibility_qualification"),
                    )
                    val nativeRows = constrainedCapture.getJSONArray("native_paragraphs")
                    assertEquals(
                        "Compact typing must not paint unreadable history strips",
                        0,
                        nativeRows.length(),
                    )
                    assertEquals(savedDraft, chat.compose(services.peer))
                    assertEquals(2, services.friendPosts.get())
                    assertEquals(0, services.reportPosts.get())
                    // Import through the actual encrypted backup/session boundary:
                    // copy includes imported history while report still excludes it.
                    val importedId = java.util.UUID.randomUUID()
                    val importedOriginal = "Imported original: café ☕ https://example.test/9"
                    val backup = File(f.output, "copy-imported-fixture.vipihistory")
                    val password = "Isolated copy fixture passphrase"
                    try {
                        HistoryBackupCodec.write(backup, password, services.account) { emit ->
                            emit(
                                JSONObject()
                                    .put("type", "peer")
                                    .put("id", services.peer.toString())
                                    .put("username", JSONObject.NULL)
                                    .put("display_name", JSONObject.NULL)
                            )
                            emit(
                                JSONObject()
                                    .put("type", "message")
                                    .put("id", importedId.toString())
                                    .put("peer_id", services.peer.toString())
                                    .put("direction", "incoming")
                                    .put("sent_at_ms", System.currentTimeMillis())
                                    .put("text", importedOriginal)
                            )
                        }
                        kotlinx.coroutines.runBlocking {
                            val inspected = chat.inspectHistory(backup, password)
                            assertEquals(
                                HistoryBackupStore.Imported(1, 0),
                                chat.importHistory(backup, password, inspected),
                            )
                        }
                    } finally {
                        backup.delete()
                    }
                    compose.waitUntil(8_000) {
                        chat.messages(services.peer).any {
                            it.id == importedId && it.state == "imported"
                        }
                    }
                    f.device.pressBack()
                    touchCopyOriginals(
                        f,
                        "conversation",
                        "message-input",
                        mapOf(importedId.toString() to importedOriginal),
                        audioEvents,
                        expectImeVisible = false,
                        stopPlayingManual = false,
                    )
                    compose.onNodeWithTag("conversation-options").performTouchInput { click() }
                    compose.onNodeWithTag("conversation-report").performTouchInput { click() }
                    val excluded = runCatching {
                        compose
                            .onNodeWithTag("report-choices")
                            .performScrollToNode(hasTestTag("report-choice-$importedId"))
                    }
                        .exceptionOrNull()
                    assertTrue(
                        "Imported copyable history must remain absent after searching the whole report chooser: $excluded",
                        excluded is AssertionError &&
                            excluded.message?.contains("No node found", ignoreCase = true) == true,
                    )
                    compose
                        .onNodeWithText(f.base.getString(R.string.cancel_action))
                        .performTouchInput { click() }
                    assertEquals(savedDraft, chat.compose(services.peer))
                    assertEquals(2, services.friendPosts.get())
                    assertEquals(0, services.reportPosts.get())
                } catch (failure: Throwable) {
                    runCatching { f.capture("failure") }
                    throw failure
                } finally {
                    File(f.output, "audio-events.json")
                        .writeText(JSONArray(audioEvents).toString(2))
                    MessageAudioQualification.attach(null)
                    previewGate.complete(Unit)
                    f.stopActivity()
                    services.close()
                    assertTrue(
                        cuePreferences
                            .edit()
                            .let { edit ->
                                if (cueWasPresent)
                                    edit.putBoolean("hold-script-policy-1", cueWasSeen)
                                else edit.remove("hold-script-policy-1")
                            }
                            .commit()
                    )
                }
            }
    }
}
