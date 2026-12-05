package co.fallsoft.vipi

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.chat.StoredChat
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.debug.MessageAudioQualification
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslationStore
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import co.fallsoft.vipi.immersion.initialLanguages
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.readings.FullMessageReadingStatus
import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FullMessageLanguageSwitchDeviceTest : FullMessageJourneyBase() {
    @Test
    fun actualLanguagePickerCancelsPendingPairTranslationAndAudioWithoutLosingMessagesOrDraft() {
        val audioEvents = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()
        val modelEvents = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()
        val completedBeforeReturn = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val lateReturns = java.util.concurrent.atomic.AtomicInteger()
        val firstIncoming = "The purple umbrella is beside the back door."
        val secondIncoming = "Please bring the small blue notebook tomorrow."
        runBlocking {
            cachedLocalTranslation(modelEvents).use { model ->
                model.prepare("en", "zh", cellularAllowed = false)
                model.prepare("en", "ar", cellularAllowed = false)
            }
        }
        var retainedFirst: Deferred<*>? = null
        var retainedSecond: Deferred<*>? = null
        MessageAudioQualification.attach { audioEvents += it }
        val services =
            JourneyServices(
                profileRequired = false,
                expectedFriendPosts = 1,
                translationFactory = {
                    object : LanguageTranslation {
                        private val actual = cachedLocalTranslation(modelEvents)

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
                            val value = actual.translate(text, source, target)
                            if (text == firstIncoming && target == "zh") {
                                check(!completedBeforeReturn.isCompleted) {
                                    "Unexpected duplicate real old-pair inference"
                                }
                                completedBeforeReturn.complete(Unit)
                                // Only the completed provider return is delayed. The
                                // actual target/detector/reading outputs are untouched.
                                withContext(NonCancellable) {
                                    withTimeout(120_000) { release.await() }
                                }
                                lateReturns.incrementAndGet()
                            }
                            return value
                        }

                        override fun close() = actual.close()
                    }
                },
            )
        MainActivityJourneyFixture(
                "full-message-pending-pair",
                { app -> services.model(app).apply { selectTarget("zh") } },
            )
            .use { f ->
                f.bindConversationCapture(compose, "message-input")
                val snapshots = JSONArray()
                fun audio(stage: String, id: String? = null) = audioEvents.filter {
                    it.optString("stage") == stage && (id == null || it.optString("id") == id)
                }
                fun checkpoint(label: String) {
                    snapshots.put(
                        JSONObject()
                            .put("label", label)
                            .put("screen", f.model.screen.name)
                            .put("known", f.model.knownLanguage)
                            .put("practice", f.model.targetLanguage)
                            .put("late_returns", lateReturns.get())
                            .put(
                                "old_first_completed",
                                retainedFirst?.isCompleted ?: JSONObject.NULL,
                            )
                            .put(
                                "old_second_completed",
                                retainedSecond?.isCompleted ?: JSONObject.NULL,
                            )
                            .put("audio_events", JSONArray(audioEvents))
                            .put("model_events", JSONArray(modelEvents))
                    )
                    File(f.output, "pair-lifecycle-checkpoints.json")
                        .writeText(snapshots.toString(2))
                }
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
                    val prompt = "I left the blue notebook on the kitchen table."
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
                    val chat = requireNotNull(f.model.chat)
                    val oldOwner = requireNotNull(chat.translations)
                    val savedDraft = "Keep this unsent draft: café ☕."
                    compose
                        .onNodeWithTag("message-input")
                        .performTouchInput { click() }
                        .performTextInput(savedDraft)
                    selectNativeDraftEnd(compose, f, savedDraft, "pair-draft-end-before-transition")
                    assertNativeDraftEndLine(
                        compose,
                        f,
                        "message-input",
                        savedDraft,
                        "pair-draft-before-transition",
                        requireInternalScroll = false,
                    )
                    val beforeSelection =
                        compose
                            .onNodeWithTag("message-input")
                            .fetchSemanticsNode()
                            .config[SemanticsProperties.TextSelectionRange]
                    assertEquals(savedDraft, chat.compose(services.peer))
                    f.device.pressBack()
                    compose.onNodeWithTag("conversation-autoplay").assertIsOff().performTouchInput {
                        click()
                    }
                    compose.onNodeWithTag("conversation-autoplay").assertIsOn()
                    var first: java.util.UUID? = null
                    compose.runOnIdle {
                        first = services.queueAdditionalPeerReplyAndSignalInbox(firstIncoming)
                    }
                    val firstId = requireNotNull(first).toString()
                    compose.waitUntil(90_000) {
                        completedBeforeReturn.isCompleted &&
                            audio("translation_wait", firstId).any { it.optBoolean("automatic") }
                    }
                    retainedFirst = retainedTask(oldOwner, firstId, firstIncoming, "en", "zh")
                    assertTrue(oldOwner.activeTaskCount > 0)
                    var second: java.util.UUID? = null
                    compose.runOnIdle {
                        second = services.queueAdditionalPeerReplyAndSignalInbox(secondIncoming)
                    }
                    val secondId = requireNotNull(second).toString()
                    compose.waitUntil(15_000) { services.friendReplyReceipts.get() == 2 }
                    compose
                        .onNodeWithTag("conversation-timeline")
                        .performScrollToNode(hasTestTag("message-meta-$secondId"))
                    compose.waitUntil(5_000) { faces(f, setOf(secondIncoming)).size == 1 }
                    val secondFace = faces(f, setOf(secondIncoming)).single()
                    assertTrue(f.unobscuredWindow().contains(secondFace.bounds))
                    tap(f, secondFace)
                    compose.waitUntil(5_000) {
                        audio("translation_wait", secondId).any { !it.optBoolean("automatic") }
                    }
                    retainedSecond = retainedTask(oldOwner, secondId, secondIncoming, "en", "zh")
                    compose.onNodeWithTag("conversation-autoplay").assertIsOn()
                    assertTrue(audio("speech_request").isEmpty() && audio("pcm_started").isEmpty())
                    checkpoint("real-old-model-return-held-with-manual-audio-pending")
                    f.capture("pair-01-real-old-model-and-manual-pending")
                    val exactMessages =
                        chat.messages(services.peer).associate { it.id.toString() to it.text }
                    assertEquals(
                        setOf(
                            requireNotNull(services.outgoingFriendId).toString(),
                            firstId,
                            secondId,
                        ),
                        exactMessages.keys,
                    )
                    fun durableSources(): Map<String, Pair<String, String>> =
                        MessageVault(f.isolated, services.account).use { vault ->
                            vault.transaction {
                                exactMessages.mapValues { (id, original) ->
                                    val kind =
                                        if (id == services.outgoingFriendId.toString()) "outgoing"
                                        else "incoming"
                                    val record =
                                        StoredChat.parse(requireNotNull(vault.get(kind, id)))
                                    assertEquals(original, record.text)
                                    record.text to
                                        record.envelope.fingerprint().joinToString("") {
                                            "%02x".format(it)
                                        }
                                }
                            }
                        }
                    val exactJournal = durableSources()
                    compose.onNodeWithTag("conversation-options").performTouchInput { click() }
                    compose
                        .onNodeWithText(f.base.getString(R.string.languages_label))
                        .performTouchInput { click() }
                    screen(f, Screen.LANGUAGE_DOWNLOAD)
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.want_learn))
                        .performScrollTo()
                        .performTouchInput { click() }
                    compose
                        .onNodeWithText(
                            "${languageName("ar")} · ${initialLanguages.single { it.code == "ar" }.localName}"
                        )
                        .performTouchInput { click() }
                    compose.waitUntil(10_000) {
                        f.model.targetLanguage == "ar" && chat.translations !== oldOwner
                    }
                    val newOwner = requireNotNull(chat.translations)
                    assertNotSame(oldOwner, newOwner)
                    // Registry clear is not completion: the retained real task is
                    // still unwinding a deliberately late provider return here.
                    assertFalse(requireNotNull(retainedFirst).isCompleted)
                    assertTrue(requireNotNull(retainedFirst).isCancelled)
                    assertEquals(0, lateReturns.get())
                    checkpoint("actual-picker-arabic-old-real-task-cancelling")
                    f.capture("pair-02-actual-language-picker-arabic")
                    release.complete(Unit)
                    compose.waitUntil(10_000) {
                        lateReturns.get() == 1 &&
                            requireNotNull(retainedFirst).isCompleted &&
                            requireNotNull(retainedSecond).isCompleted &&
                            oldOwner.activeTaskCount == 0
                    }
                    assertTrue(
                        requireNotNull(retainedFirst).isCancelled &&
                            requireNotNull(retainedSecond).isCancelled
                    )
                    assertNull(oldOwner.state(firstId, firstIncoming))
                    assertNull(oldOwner.state(secondId, secondIncoming))
                    assertEquals(
                        1,
                        modelEvents.count {
                            it.optString("stage") == "provider_completed" &&
                                it.optString("original") == firstIncoming &&
                                it.optString("target") == "zh"
                        },
                    )
                    assertTrue(
                        modelEvents.none {
                            it.optString("stage") == "provider_requested" &&
                                it.optString("original") == secondIncoming &&
                                it.optString("target") == "zh"
                        }
                    )
                    MessageVault(f.isolated, services.account).use { vault ->
                        val store = FullMessageTranslationStore(vault)
                        assertNull(
                            store.read(
                                FullMessageTranslation.key(firstId, firstIncoming, "en", "zh")
                            )
                        )
                        assertNull(
                            store.read(
                                FullMessageTranslation.key(secondId, secondIncoming, "en", "zh")
                            )
                        )
                    }
                    assertTrue(audio("speech_request").isEmpty() && audio("pcm_started").isEmpty())
                    assertEquals(
                        exactMessages,
                        chat.messages(services.peer).associate { it.id.toString() to it.text },
                    )
                    assertEquals(exactJournal, durableSources())
                    assertEquals(savedDraft, chat.compose(services.peer))
                    checkpoint("late-old-result-disposed-real-task-completed")
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.nav_back))
                        .performTouchInput { click() }
                    screen(f, Screen.CONVERSATION)
                    compose.onNodeWithTag("conversation-autoplay").assertIsOff()
                    compose.waitUntil(180_000) {
                        exactMessages.all { (id, text) ->
                            newOwner.state(id, text)?.phase == MessageTranslationPhase.READY
                        }
                    }
                    val values = exactMessages.mapValues { (id, text) ->
                        requireNotNull(newOwner.state(id, text)?.value)
                    }
                    values.forEach { (id, value) ->
                        assertEquals(exactMessages[id], value.original)
                        assertEquals("ar", value.practiceLanguage)
                        assertEquals("en", value.meaningLanguage)
                        assertTrue(
                            "Ordinary English input must receive a genuine Arabic practice face",
                            value.practiceText.codePoints().anyMatch {
                                Character.UnicodeScript.of(it) == Character.UnicodeScript.ARABIC
                            },
                        )
                        assertEquals(FullMessageReadingStatus.AVAILABLE, value.readingStatus)
                        assertFalse(value.practiceReading.isNullOrBlank())
                        assertTrue(
                            modelEvents.any {
                                it.optString("stage") == "provider_completed" &&
                                    it.optString("original") == value.original &&
                                    it.optString("target") == "ar"
                            }
                        )
                    }
                    val initialReturnedEditor =
                        compose.onNodeWithTag("message-input").fetchSemanticsNode().config
                    val initiallyHydrated =
                        initialReturnedEditor[SemanticsProperties.EditableText].text == savedDraft
                    if (!initiallyHydrated)
                        assertTrue(
                            "Restoring draft must not be editable before hydration",
                            initialReturnedEditor.contains(SemanticsProperties.Disabled),
                        )
                    assertEquals(savedDraft, chat.compose(services.peer))
                    compose.waitUntil(8_000) {
                        compose
                            .onNodeWithTag("message-input")
                            .fetchSemanticsNode()
                            .config[SemanticsProperties.EditableText]
                            .text == savedDraft
                    }
                    val returnedEditor =
                        compose.onNodeWithTag("message-input").fetchSemanticsNode().config
                    assertFalse(returnedEditor.contains(SemanticsProperties.Disabled))
                    val returnedSelection = returnedEditor[SemanticsProperties.TextSelectionRange]
                    assertTrue(
                        returnedSelection.start in 0..savedDraft.length &&
                            returnedSelection.end in 0..savedDraft.length
                    )
                    assertEquals(savedDraft, returnedEditor[SemanticsProperties.EditableText].text)
                    assertEquals(savedDraft, chat.compose(services.peer))
                    compose
                        .onNodeWithTag("conversation-timeline")
                        .performScrollToNode(hasTestTag("message-meta-$secondId"))
                    // A deliberate user edit after returning; do not confuse
                    // draft survival with a selection-persistence claim across
                    // different screens. Retain both observed selections below.
                    compose.onNodeWithTag("message-input").performTouchInput { click() }
                    selectNativeDraftEnd(
                        compose,
                        f,
                        savedDraft,
                        "pair-user-selects-draft-end-after-transition",
                    )
                    assertNativeDraftEndLine(
                        compose,
                        f,
                        "message-input",
                        savedDraft,
                        "pair-draft-current-end-after-transition",
                        requireInternalScroll = false,
                    )
                    f.assertIncomingAboveComposer(
                        compose,
                        secondIncoming,
                        "pair-03-arabic-practice-and-exact-draft",
                    )
                    noPlayback(f)
                    assertTrue(audio("speech_request").isEmpty() && audio("pcm_started").isEmpty())
                    val current = faces(f, setOf(secondIncoming)).single()
                    assertEquals(
                        values.getValue(secondId).let { it.practiceReading ?: it.practiceText },
                        current.displayed,
                    )
                    tap(f, current)
                    compose.waitUntil(90_000) { audio("pcm_completed", secondId).size == 1 }
                    val request = audio("speech_request", secondId).single()
                    assertEquals("ar", request.getString("practice_language"))
                    assertEquals(
                        values.getValue(secondId).practiceText,
                        request.getString("practice_text"),
                    )
                    assertEquals(1, audio("pcm_started", secondId).size)
                    assertTrue(
                        audio("speech_request").all { it.optString("practice_language") == "ar" }
                    )
                    assertTrue(audio("auto_failure").isEmpty() && audio("speech_failure").isEmpty())
                    assertEquals(
                        exactMessages,
                        chat.messages(services.peer).associate { it.id.toString() to it.text },
                    )
                    assertEquals(exactJournal, durableSources())
                    assertEquals(savedDraft, chat.compose(services.peer))
                    assertEquals(0, services.reportPosts.get())
                    services.assertNoPurchase()
                    checkpoint("new-pair-deliberate-native-practice-pcm-complete")
                    f.capture("pair-04-new-practice-audio-completed")
                    File(f.output, "pair-lifecycle-proof.json")
                        .writeText(
                            JSONObject()
                                .put("passed", true)
                                .put("actual_main_activity_picker", true)
                                .put("old_pair", "en->zh")
                                .put("new_pair", "en->ar")
                                .put("real_old_provider_completed_before_gate", true)
                                .put("late_old_returns", lateReturns.get())
                                .put(
                                    "actual_old_deferred_completed_cancelled",
                                    requireNotNull(retainedFirst).isCompleted &&
                                        requireNotNull(retainedFirst).isCancelled,
                                )
                                .put(
                                    "old_registry_count_after_completion",
                                    oldOwner.activeTaskCount,
                                )
                                .put("old_pair_cache_absent", true)
                                .put("durable_originals", JSONObject(exactMessages))
                                .put("saved_draft", savedDraft)
                                .put(
                                    "journal_envelope_fingerprints",
                                    JSONObject(exactJournal.mapValues { it.value.second }),
                                )
                                .put("before_navigation_selection", beforeSelection.toString())
                                .put("returned_selection", returnedSelection.toString())
                                .put("returned_editor_initially_hydrated", initiallyHydrated)
                                .put("draft_hydration_preserved", true)
                                .put("selection_persistence_across_screens_claimed", false)
                                .put("no_old_or_replayed_audio", true)
                                .put("new_pair_practice_pcm_started_completed", true)
                                .put("new_pair_results", JSONArray(values.values.map { it.json() }))
                                .put("cached_models_only_no_acquisition", true)
                                .put("acoustic_semantic_quality_claimed", false)
                                .toString(2)
                        )
                } catch (failure: Throwable) {
                    runCatching {
                        checkpoint("failure")
                        f.capture("failure")
                    }
                    throw failure
                } finally {
                    release.complete(Unit)
                    // Await the exact retained tasks after releasing their gate,
                    // before fixture teardown can hide a pending real completion.
                    try {
                        runBlocking {
                            withTimeout(10_000) {
                                retainedFirst?.join()
                                retainedSecond?.join()
                            }
                        }
                    } finally {
                        File(f.output, "audio-events.json")
                            .writeText(JSONArray(audioEvents).toString(2))
                        File(f.output, "model-events.json")
                            .writeText(JSONArray(modelEvents).toString(2))
                        MessageAudioQualification.attach(null)
                        f.stopActivity()
                        services.close()
                    }
                }
            }
    }
}
