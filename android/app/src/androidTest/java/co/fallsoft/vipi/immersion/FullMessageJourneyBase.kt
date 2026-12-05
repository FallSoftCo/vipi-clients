package co.fallsoft.vipi

import android.graphics.Rect
import android.media.AudioManager
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.LocalTranslation
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateRemoteModel
import java.io.File
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule

/**
 * Actual MainActivity/editor/Signal/vault/Bot owner and real ML Kit/TTS. External relay/account/Bot
 * reply/billing are controlled; no live sends. OS playback is not an acoustic quality claim.
 */
abstract class FullMessageJourneyBase {
    @get:Rule val compose = createEmptyComposeRule()
    internal val practice: String
        get() =
            (androidx.test.platform.app.InstrumentationRegistry.getArguments()
                    .getString("vipiFullPractice") ?: "zh")
                .also { require(it in setOf("zh", "ar")) }

    /**
     * Existing downloaded platform models only. This suite never calls a download API; inference
     * still delegates to the real ML Kit client.
     */
    internal fun cachedLocalTranslation(
        events: MutableList<JSONObject>? = null
    ): LanguageTranslation =
        object : LanguageTranslation {
            private val actual = LocalTranslation()

            override suspend fun prepare(source: String, target: String, cellularAllowed: Boolean) {
                val manager = RemoteModelManager.getInstance()
                for (code in listOf(source, target).distinct().filter { it != "en" }) {
                    val installed =
                        withTimeout(10_000) {
                            manager
                                .isModelDownloaded(TranslateRemoteModel.Builder(code).build())
                                .await()
                        }
                    events?.add(
                        JSONObject()
                            .put("stage", "cached_model_checked")
                            .put("language", code)
                            .put("installed", installed)
                    )
                    check(installed) {
                        "Required existing ML Kit model $code is absent; no acquisition authorized by this suite"
                    }
                }
            }

            override suspend fun translate(text: String, source: String, target: String): String {
                events?.add(
                    JSONObject()
                        .put("stage", "provider_requested")
                        .put("original", text)
                        .put("source", source)
                        .put("target", target)
                )
                val value = actual.translate(text, source, target)
                events?.add(
                    JSONObject()
                        .put("stage", "provider_completed")
                        .put("original", text)
                        .put("source", source)
                        .put("target", target)
                        .put("output", value)
                )
                return value
            }

            override fun close() = actual.close()
        }

    /**
     * Retain the exact real owner task before close clears its registry. Reflection is read-only
     * and bound to its actual lock/key/Deferred type; isCompleted proves finally ran, unlike
     * registry size after close.
     */
    internal fun retainedTask(
        owner: ConversationTranslation,
        id: String,
        text: String,
        source: String,
        target: String,
    ): Deferred<*> {
        val type = ConversationTranslation::class.java
        val lock = type.getDeclaredField("lock").apply { isAccessible = true }.get(owner)
        val tasks = type.getDeclaredField("tasks").apply { isAccessible = true }
        return synchronized(lock) {
            val actual =
                tasks.get(owner) as? Map<*, *> ?: error("Actual owner task map is unavailable")
            val key = FullMessageTranslation.key(id, text, source, target)
            (actual[key] as? Deferred<*>)?.also {
                check(!it.isCompleted) { "Expected real pending translation task for $id" }
            } ?: error("Exact pending owner key was not present: $key")
        }
    }

    internal data class Face(val original: String, val displayed: String, val bounds: Rect)

    internal fun faces(f: MainActivityJourneyFixture, originals: Set<String>): List<Face> {
        var value = emptyList<Face>()
        f.instrumentation.runOnMainSync {
            value =
                f.paragraphs()
                    .filter { it.originalMessage in originals }
                    .map { view ->
                        val origin = IntArray(2)
                        view.getLocationOnScreen(origin)
                        Face(
                            view.originalMessage,
                            view.text.toString(),
                            Rect(
                                origin[0],
                                origin[1],
                                origin[0] + view.width,
                                origin[1] + view.height,
                            ),
                        )
                    }
        }
        return value
    }

    internal fun pointer(
        f: MainActivityJourneyFixture,
        action: Int,
        x: Float,
        y: Float,
        down: Long,
    ): Boolean {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        return try {
            f.instrumentation.uiAutomation.injectInputEvent(event, true)
        } finally {
            event.recycle()
        }
    }

    internal fun screen(f: MainActivityJourneyFixture, screen: Screen) =
        compose.waitUntil(15_000) { f.model.screen == screen }

    internal fun noPlayback(f: MainActivityJourneyFixture) {
        val audio = f.base.getSystemService(AudioManager::class.java)
        val until = SystemClock.uptimeMillis() + 1_000
        while (SystemClock.uptimeMillis() < until) {
            assertFalse(
                "Double/long press or history restoration started audio",
                audio.isMusicActive,
            )
            SystemClock.sleep(20)
        }
    }

    internal fun nativeImeVisible(f: MainActivityJourneyFixture): Boolean {
        var result: Boolean? = null
        f.instrumentation.runOnMainSync {
            val root = f.paragraphs().first().rootView
            result =
                androidx.core.view.ViewCompat.getRootWindowInsets(root)
                    ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
        return requireNotNull(result) { "Actual activity IME insets unavailable" }
    }

    internal fun touchCopyOriginals(
        f: MainActivityJourneyFixture,
        prefix: String,
        input: String,
        rows: Map<String, String>,
        audioEvents: List<JSONObject>,
        expectImeVisible: Boolean,
        stopPlayingManual: Boolean = true,
    ) {
        val proofName =
            "$prefix-copy-original-${if (expectImeVisible) "typing" else "keyboard-hidden"}"
        val translation = requireNotNull(f.model.chat?.translations)
        compose.waitUntil(180_000) {
            rows.all { (id, text) ->
                translation.state(id, text)?.phase == MessageTranslationPhase.READY
            }
        }
        compose.waitUntil(8_000) { nativeImeVisible(f) == expectImeVisible }
        fun timeline() =
            if (prefix == "bot")
                compose.onNode(
                    SemanticsMatcher.keyIsDefined(
                        androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex
                    )
                )
            else compose.onNodeWithTag("conversation-timeline")
        fun visibleAnchors(): List<Face> {
            val timeline = timeline().fetchSemanticsNode().boundsInWindow
            val editor = compose.onNodeWithTag(input).fetchSemanticsNode().boundsInWindow
            var result = emptyList<Face>()
            f.instrumentation.runOnMainSync {
                result =
                    f.paragraphs().mapNotNull { view ->
                        val window = IntArray(2)
                        view.getLocationInWindow(window)
                        val visible = Rect()
                        if (
                            !view.isShown ||
                                !view.hasWindowFocus() ||
                                !view.getGlobalVisibleRect(visible) ||
                                view.width <= 0 ||
                                view.height <= 0 ||
                                window[0] < timeline.left ||
                                window[1] < timeline.top ||
                                window[0] + view.width > timeline.right ||
                                window[1] + view.height > minOf(timeline.bottom, editor.top)
                        )
                            null
                        else {
                            val screen = IntArray(2)
                            view.getLocationOnScreen(screen)
                            Face(
                                view.originalMessage,
                                view.text.toString(),
                                Rect(
                                    screen[0],
                                    screen[1],
                                    screen[0] + view.width,
                                    screen[1] + view.height,
                                ),
                            )
                        }
                    }
            }
            return result
        }
        val clipboard = f.base.getSystemService(android.content.ClipboardManager::class.java)
        var previous: android.content.ClipData? = null
        f.instrumentation.runOnMainSync { previous = clipboard.primaryClip }
        fun clipboardText(): String? {
            var value: String? = null
            f.instrumentation.runOnMainSync {
                value =
                    clipboard.primaryClip
                        ?.takeIf { it.itemCount == 1 }
                        ?.getItemAt(0)
                        ?.text
                        ?.toString()
            }
            return value
        }
        val editor = compose.onNodeWithTag(input).fetchSemanticsNode().config
        val draft = editor[SemanticsProperties.EditableText].text
        val selection = editor[SemanticsProperties.TextSelectionRange]
        val before = visibleAnchors()
        assertTrue(
            "Copy must retain actual nonempty visible history anchors independent of selected copy rows",
            before.isNotEmpty(),
        )
        val beforeWindow = f.unobscuredWindow()
        val observations = JSONArray()
        fun observe(label: String) {
            val value = compose.onNodeWithTag(input).fetchSemanticsNode().config
            observations.put(
                JSONObject()
                    .put("label", label)
                    .put("uptime_ms", SystemClock.uptimeMillis())
                    .put("ime_visible", nativeImeVisible(f))
                    .put("window", f.unobscuredWindow().toShortString())
                    .put("timeline", timeline().fetchSemanticsNode().boundsInWindow.toString())
                    .put(
                        "editor",
                        compose.onNodeWithTag(input).fetchSemanticsNode().boundsInWindow.toString(),
                    )
                    .put("draft", value[SemanticsProperties.EditableText].text)
                    .put("selection", value[SemanticsProperties.TextSelectionRange].toString())
                    .put("editor_focused", value[SemanticsProperties.Focused])
                    .put(
                        "visible_anchors",
                        JSONArray(
                            visibleAnchors().map {
                                JSONObject()
                                    .put("original", it.original)
                                    .put("bounds", it.bounds.toShortString())
                            }
                        ),
                    )
            )
            File(f.output, "$proofName-observations.json").writeText(observations.toString(2))
        }
        observe("before-header-popup")
        f.capture("$proofName-before")
        compose.onNodeWithTag("$prefix-autoplay").assertIsOff()
        var stoppedManualId: String? = null
        if (stopPlayingManual) {
            val selected = before.first { it.original in rows.values }
            stoppedManualId = rows.entries.single { it.value == selected.original }.key
            val initialStarts = audioEvents.count {
                it.optString("stage") == "pcm_started" && it.optString("id") == stoppedManualId
            }
            tap(f, selected)
            compose.waitUntil(90_000) {
                audioEvents.count {
                    it.optString("stage") == "pcm_started" && it.optString("id") == stoppedManualId
                } == initialStarts + 1 &&
                    f.base.getSystemService(AudioManager::class.java).isMusicActive
            }
        }
        val eventStart = audioEvents.size
        var firstOpen = true
        fun open() {
            compose.waitUntil(8_000) {
                nativeImeVisible(f) == expectImeVisible && f.unobscuredWindow() == beforeWindow
            }
            observe("before-header-popup-${observations.length()}")
            compose.onNodeWithTag("$prefix-options").performTouchInput { click() }
            if (firstOpen && stopPlayingManual)
                assertTrue(
                    "Manual playback must still be active immediately before Copy",
                    f.base.getSystemService(AudioManager::class.java).isMusicActive,
                )
            compose.onNodeWithTag("$prefix-copy").performTouchInput { click() }
            compose.onNodeWithTag("$prefix-autoplay").assertIsOff()
            if (firstOpen && stopPlayingManual) {
                compose.waitUntil(5_000) {
                    audioEvents.drop(eventStart).any {
                        it.optString("stage") == "speech_stopped" &&
                            it.optString("id") == stoppedManualId
                    }
                }
                assertTrue(
                    "Copy must interrupt playback, not wait for natural completion",
                    audioEvents.drop(eventStart).none {
                        it.optString("stage") == "pcm_completed" &&
                            it.optString("id") == stoppedManualId
                    },
                )
            }
            firstOpen = false
        }
        try {
            f.instrumentation.runOnMainSync {
                clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText("", "Original-copy cancel sentinel")
                )
            }
            open()
            rows.keys.forEach {
                compose
                    .onNodeWithTag("copy-choices")
                    .performScrollToNode(hasTestTag("copy-choice-$it"))
                compose.onNodeWithTag("copy-choice-$it").assertIsDisplayed()
            }
            f.capture("$proofName-chooser")
            compose.onNodeWithText(f.base.getString(R.string.cancel_action)).performTouchInput {
                click()
            }
            compose.waitUntil(8_000) {
                nativeImeVisible(f) == expectImeVisible && f.unobscuredWindow() == beforeWindow
            }
            observe("after-cancel")
            assertEquals("Original-copy cancel sentinel", clipboardText())
            for ((id, original) in rows) {
                open()
                compose
                    .onNodeWithTag("copy-choices")
                    .performScrollToNode(hasTestTag("copy-choice-$id"))
                compose.onNodeWithTag("copy-choice-$id").performTouchInput { click() }
                compose.waitUntil(5_000) { clipboardText() == original }
                compose.onAllNodesWithTag("copy-choice-$id").assertCountEquals(0)
                compose.waitUntil(8_000) {
                    nativeImeVisible(f) == expectImeVisible && f.unobscuredWindow() == beforeWindow
                }
                observe("after-copy-$id")
            }
            noPlayback(f)
            assertTrue(
                "No listen request or brief PCM start may occur during any chooser interaction",
                audioEvents.drop(eventStart).none {
                    it.optString("stage") in setOf("speech_request", "pcm_started")
                },
            )
            val after = compose.onNodeWithTag(input).fetchSemanticsNode().config
            assertEquals(draft, after[SemanticsProperties.EditableText].text)
            assertEquals(selection, after[SemanticsProperties.TextSelectionRange])
            if (expectImeVisible)
                assertTrue(
                    "Typing focus must return after copy/cancel",
                    after[SemanticsProperties.Focused],
                )
            compose.waitUntil(5_000) { visibleAnchors() == before }
            observe("completed")
            f.capture("$proofName-after")
            File(f.output, "$proofName-proof.json")
                .writeText(
                    JSONObject()
                        .put("copied_exact_originals", JSONArray(rows.values.toList()))
                        .put("cancel_preserved_clipboard", true)
                        .put("autoplay_off_before_chooser", true)
                        .put("no_audio_from_selection", true)
                        .put("manual_playback_stopped_while_already_off", stopPlayingManual)
                        .put("original_ime_visible", expectImeVisible)
                        .put("viewport_preserved", beforeWindow.toShortString())
                        .put(
                            "visible_anchors",
                            JSONArray(
                                before.map {
                                    JSONObject()
                                        .put("original", it.original)
                                        .put("bounds", it.bounds.toShortString())
                                }
                            ),
                        )
                        .put("audio_event_window", JSONArray(audioEvents.drop(eventStart)))
                        .put("draft_selection_and_history_position_preserved", true)
                        .toString(2)
                )
        } catch (failure: Throwable) {
            runCatching { observe("failure") }
            throw failure
        } finally {
            f.instrumentation.runOnMainSync {
                previous?.let { clipboard.setPrimaryClip(it) } ?: clipboard.clearPrimaryClip()
            }
        }
    }

    internal fun tap(f: MainActivityJourneyFixture, face: Face) =
        assertTrue(f.device.click(face.bounds.centerX(), face.bounds.centerY()))

    internal fun nativeMeaningsAndScriptAndAudio(
        f: MainActivityJourneyFixture,
        translation: ConversationTranslation,
        rows: Map<String, String>,
        name: String,
    ) {
        val originals = rows.values.toSet()
        compose.waitUntil(180_000) {
            rows.all { (id, text) ->
                translation.state(id, text)?.phase == MessageTranslationPhase.READY
            }
        }
        val values = rows.mapValues { (id, text) ->
            requireNotNull(translation.state(id, text)?.value)
        }
        compose.waitUntil(10_000) {
            faces(f, originals).size == rows.size &&
                faces(f, originals).all { face ->
                    val value = values.values.single { it.original == face.original }
                    face.displayed == (value.practiceReading ?: value.practiceText)
                }
        }
        val before = faces(f, originals)
        assertEquals(rows.size, before.size)
        before.forEach {
            assertTrue(
                "Whole native row must be visible before gesture: $it",
                f.unobscuredWindow().contains(it.bounds),
            )
        }
        f.capture("$name-01-practice-reading-default")
        noPlayback(f)
        if (name == "friend") {
            // Blank timeline background shares reveal behavior, without audio.
            val timeline =
                compose.onNodeWithTag("conversation-timeline").fetchSemanticsNode().boundsInWindow
            val blankX = timeline.left + 1f
            val blankY = timeline.center.y
            assertFalse(before.any { it.bounds.contains(blankX.toInt(), blankY.toInt()) })
            val blankDown = SystemClock.uptimeMillis()
            assertTrue(pointer(f, MotionEvent.ACTION_DOWN, blankX, blankY, blankDown))
            try {
                compose.waitUntil(5_000) {
                    faces(f, originals).all { face ->
                        face.displayed ==
                            values.values.single { it.original == face.original }.meaningText
                    }
                }
                assertEquals(
                    before.map { it.original to it.bounds },
                    faces(f, originals).map { it.original to it.bounds },
                )
                noPlayback(f)
            } finally {
                assertTrue(pointer(f, MotionEvent.ACTION_UP, blankX, blankY, blankDown))
            }
            compose.waitUntil(5_000) { faces(f, originals) == before }
        }
        val first = before.first()
        val down = SystemClock.uptimeMillis()
        assertTrue(
            pointer(
                f,
                MotionEvent.ACTION_DOWN,
                first.bounds.centerX().toFloat(),
                first.bounds.centerY().toFloat(),
                down,
            )
        )
        try {
            compose.waitUntil(5_000) {
                faces(f, originals).all { face ->
                    face.displayed ==
                        values.values.single { it.original == face.original }.meaningText
                }
            }
            assertEquals(
                before.map { it.original to it.bounds },
                faces(f, originals).map { it.original to it.bounds },
            )
            noPlayback(f)
            f.capture("$name-02-held-all-native-meanings")
        } finally {
            assertTrue(
                pointer(
                    f,
                    MotionEvent.ACTION_UP,
                    first.bounds.centerX().toFloat(),
                    first.bounds.centerY().toFloat(),
                    down,
                )
            )
        }
        compose.waitUntil(5_000) { faces(f, originals) == before }
        // Native double tap, not a semantics action: suppress the delayed tap.
        repeat(2) { index ->
            val began = SystemClock.uptimeMillis()
            assertTrue(
                pointer(
                    f,
                    MotionEvent.ACTION_DOWN,
                    first.bounds.centerX().toFloat(),
                    first.bounds.centerY().toFloat(),
                    began,
                )
            )
            assertTrue(
                pointer(
                    f,
                    MotionEvent.ACTION_UP,
                    first.bounds.centerX().toFloat(),
                    first.bounds.centerY().toFloat(),
                    began,
                )
            )
            if (index == 0) SystemClock.sleep(70)
        }
        compose.waitUntil(5_000) {
            faces(f, originals).all { face ->
                face.displayed == values.values.single { it.original == face.original }.practiceText
            }
        }
        assertEquals(
            before.map { it.original to it.bounds },
            faces(f, originals).map { it.original to it.bounds },
        )
        noPlayback(f)
        f.capture("$name-03-all-native-practice-script")
        // Actual native AX click must play practice audio, never toggle script.
        var clicked = false
        f.instrumentation.runOnMainSync {
            val view = f.paragraphs().single { it.originalMessage == first.original }
            clicked = view.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null)
        }
        assertTrue(clicked)
        val audio = f.base.getSystemService(AudioManager::class.java)
        compose.waitUntil(90_000) { audio.isMusicActive }
        assertEquals(
            values.values.single { it.original == first.original }.practiceText,
            faces(f, originals).single { it.original == first.original }.displayed,
        )
        f.capture("$name-04-actual-practice-audio-with-native-script")
        tap(f, faces(f, originals).single { it.original == first.original })
        compose.waitUntil(10_000) { !audio.isMusicActive }
        noPlayback(f)
        val summary =
            JSONObject()
                .put("policy", FullMessageTranslation.POLICY)
                .put("whole_rows", rows.size)
                .put("real_translator", true)
                .put("real_signal_or_bot_owner", true)
                .put("native_OS_audio_started_stopped", true)
                .put("acoustic_correctness_claimed", false)
                .put("held_reveal_audio", false)
                .put("hidden_variants_in_AX", false)
                .put("results", JSONArray(values.values.map { it.json() }))
        File(f.output, "$name-proof.json").writeText(summary.toString(2))
    }
}
