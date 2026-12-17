package co.fallsoft.vipi

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.chat.ConversationHistory
import co.fallsoft.vipi.immersion.LanguageTranslation
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FullMessageDraftBoundaryDeviceTest : FullMessageJourneyBase() {
    /**
     * Actual screen/edit/save/recreate/send boundary. Controlled translations isolate layout; these
     * methods make no SDK quality or provider claims.
     */
    @Test
    fun actualFriendOversizedDraftAndCompactTypingRetainExactEditableText() =
        draftBoundaryAtRoot(false)

    @Test
    fun actualComposerNativePasteClockAndSavedText() = draftBoundaryAtRoot(false, menuOnly = true)

    @Test
    fun restoredLongDraftNativeSelectionAndPaste() =
        draftBoundaryAtRoot(false, restoredMenuOnly = true)

    private fun draftBoundaryAtRoot(
        bot: Boolean,
        menuOnly: Boolean = false,
        restoredMenuOnly: Boolean = false,
    ) {
        val services =
            JourneyServices(
                profileRequired = false,
                seedBotMessages = if (bot) 20 else 0,
                expectedFriendPosts = if (bot) 0 else 1,
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) = "你好。"

                        override fun close() = Unit
                    }
                },
            )
        val fixtureName =
            when {
                bot -> "draft-boundary-bot"
                menuOnly -> "draft-boundary-friend-menu"
                restoredMenuOnly -> "draft-boundary-friend-restored"
                else -> "draft-boundary-friend"
            }
        MainActivityJourneyFixture(
                fixtureName,
                { services.model(it).apply { selectTarget("zh") } },
            )
            .use { f ->
                val input = if (bot) "bot-message-input" else "message-input"
                val send = if (bot) "bot-message-send" else "message-send"
                val notice = if (bot) "bot-message-length-notice" else "message-length-notice"
                f.bindConversationCapture(compose, input)
                val clipboard =
                    f.base.getSystemService(android.content.ClipboardManager::class.java)
                var savedClipboard: android.content.ClipData? = null
                var clipboardCaptured = false
                fun nativeEditor(): AccessibilityNodeInfo? {
                    if (android.os.Build.VERSION.SDK_INT >= 33)
                        f.instrumentation.uiAutomation.clearCache()
                    fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
                        if (
                            node.isEditable &&
                                node.isFocused &&
                                node.packageName?.toString() == f.base.packageName
                        )
                            return node
                        for (i in 0 until node.childCount) node.getChild(i)?.let { child ->
                            find(child)?.let {
                                return it
                            }
                        }
                        return null
                    }
                    return f.instrumentation.uiAutomation.windows
                        .mapNotNull { it.root }
                        .firstNotNullOfOrNull(::find)
                }
                var pasteIndex = 0
                fun tapNativeEditAction(label: String) {
                    f.instrumentation.uiAutomation.waitForIdle(100, 5_000)
                    val selector =
                        androidx.test.uiautomator.By.res(
                                "android",
                                "floating_toolbar_menu_item_text",
                            )
                            .text(label)
                            .pkg(f.base.packageName)
                    if (!f.device.hasObject(selector)) {
                        // The real platform toolbar can put Select all behind its
                        // overflow button (observed in963); never guess a screen
                        // coordinate or substitute a semantics selection action.
                        val overflow =
                            f.device.findObjects(
                                androidx.test.uiautomator.By.res("android", "overflow")
                                    .pkg(f.base.packageName)
                                    .clickable(true)
                            )
                        assertEquals(
                            "Missing edit action requires one actual native overflow owner",
                            1,
                            overflow.size,
                        )
                        val button = overflow.single()
                        val bounds = android.graphics.Rect(button.visibleBounds)
                        assertTrue(
                            "Native overflow owner must retain48dp height",
                            bounds.height() >= 48 * f.base.resources.displayMetrics.density,
                        )
                        File(f.output, "native-overflow-" + pasteIndex + ".json")
                            .writeText(
                                JSONObject()
                                    .put("requested_action", label)
                                    .put("actual_button_description", button.contentDescription)
                                    .put("bounds", bounds.toShortString())
                                    .put(
                                        "required_min_height",
                                        48 * f.base.resources.displayMetrics.density,
                                    )
                                    .toString(2)
                            )
                        f.capture("native-overflow-" + pasteIndex + "-before-tap")
                        val current =
                            f.device.findObjects(
                                androidx.test.uiautomator.By.res("android", "overflow")
                                    .pkg(f.base.packageName)
                                    .clickable(true)
                            )
                        assertEquals(1, current.size)
                        assertEquals(
                            "Do not tap a moving native overflow",
                            bounds,
                            current.single().visibleBounds,
                        )
                        val stamp = SystemClock.uptimeMillis()
                        assertTrue(
                            pointer(
                                f,
                                MotionEvent.ACTION_DOWN,
                                bounds.exactCenterX(),
                                bounds.exactCenterY(),
                                stamp,
                            )
                        )
                        assertTrue(
                            pointer(
                                f,
                                MotionEvent.ACTION_UP,
                                bounds.exactCenterX(),
                                bounds.exactCenterY(),
                                stamp,
                            )
                        )
                        compose.waitForIdle()
                    }
                    assertTrue(
                        "Actual native edit action must appear",
                        f.device.wait(androidx.test.uiautomator.Until.hasObject(selector), 5_000),
                    )
                    fun owner(): androidx.test.uiautomator.UiObject2 {
                        val matches = f.device.findObjects(selector)
                        assertEquals("Native edit action label must be unique", 1, matches.size)
                        val textNode = matches.single()
                        var candidate = textNode
                        while (!candidate.isClickable) candidate =
                            requireNotNull(candidate.parent) {
                                "Native edit label has no clickable parent"
                            }
                        assertTrue(
                            "Actual native action must contain its visible label",
                            candidate.visibleBounds.contains(textNode.visibleBounds),
                        )
                        assertTrue(
                            "Native edit owner must retain48dp height",
                            candidate.visibleBounds.height() >=
                                48 * f.base.resources.displayMetrics.density,
                        )
                        return candidate
                    }
                    val before = android.graphics.Rect(owner().visibleBounds)
                    val file = "native-menu-" + (pasteIndex++)
                    File(f.output, file + ".json")
                        .writeText(
                            JSONObject()
                                .put("label", label)
                                .put("click_owner", before.toShortString())
                                .put("density", f.base.resources.displayMetrics.density)
                                .put(
                                    "gesture_route",
                                    "Native pointer focus/hold/action; explicit Compose test-clock deadline while physically held",
                                )
                                .toString(2)
                        )
                    f.capture(file + "-before-tap")
                    val button = owner()
                    assertEquals("Do not tap a moving native toolbar", before, button.visibleBounds)
                    val stamp = SystemClock.uptimeMillis()
                    assertTrue(
                        pointer(
                            f,
                            MotionEvent.ACTION_DOWN,
                            before.exactCenterX(),
                            before.exactCenterY(),
                            stamp,
                        )
                    )
                    assertTrue(
                        pointer(
                            f,
                            MotionEvent.ACTION_UP,
                            before.exactCenterX(),
                            before.exactCenterY(),
                            stamp,
                        )
                    )
                    // Native callback can update Compose state only after its test
                    // frame scheduler is allowed to run; this does not set text.
                    compose.waitForIdle()
                }
                fun pasteThroughNativeMenu(value: String) {
                    compose.onNodeWithTag(input).assertIsDisplayed()
                    val fields =
                        f.device.findObjects(
                            androidx.test.uiautomator.By.clazz("android.widget.EditText")
                                .pkg(f.base.packageName)
                        )
                    assertEquals("Actual production composer must be unique", 1, fields.size)
                    fields.single().click()
                    val priorText =
                        compose
                            .onNodeWithTag(input)
                            .fetchSemanticsNode()
                            .config[SemanticsProperties.EditableText]
                            .text
                    f.instrumentation.runOnMainSync {
                        if (!clipboardCaptured) {
                            savedClipboard =
                                clipboard.primaryClip?.let { android.content.ClipData(it) }
                            clipboardCaptured = true
                        }
                        val clip =
                            android.content.ClipData.newPlainText(
                                "Vipi owned draft-boundary input",
                                value,
                            )
                        if (android.os.Build.VERSION.SDK_INT >= 33)
                            clip.description.extras =
                                android.os.PersistableBundle().apply {
                                    putBoolean(
                                        android.content.ClipDescription.EXTRA_IS_SENSITIVE,
                                        true,
                                    )
                                }
                        clipboard.setPrimaryClip(clip)
                    }
                    // Focus can begin an IME resize after recreation. A pointer
                    // anchored to the pre-IME rectangle lands on the keyboard once
                    // it opens; require the actual editable rectangle to settle.
                    var settledBounds: android.graphics.Rect? = null
                    var stableSince = 0L
                    compose.waitUntil(8_000) {
                        val editors =
                            f.device.findObjects(
                                androidx.test.uiautomator.By.clazz("android.widget.EditText")
                                    .pkg(f.base.packageName)
                                    .focused(true)
                            )
                        val imes =
                            f.instrumentation.uiAutomation.windows
                                .filter {
                                    it.type ==
                                        android.view.accessibility.AccessibilityWindowInfo
                                            .TYPE_INPUT_METHOD
                                }
                                .map { android.graphics.Rect().also(it::getBoundsInScreen) }
                                .filter {
                                    it.height() > 0 && it.top in 1 until f.device.displayHeight
                                }
                        val current = editors.singleOrNull()?.visibleBounds
                        if (
                            current == null ||
                                imes.isEmpty() ||
                                imes.any { current.bottom > it.top }
                        ) {
                            settledBounds = null
                            stableSince = 0L
                            false
                        } else if (current != settledBounds) {
                            settledBounds = android.graphics.Rect(current)
                            stableSince = SystemClock.uptimeMillis()
                            false
                        } else SystemClock.uptimeMillis() - stableSince >= 160
                    }
                    val focused =
                        f.device.findObjects(
                            androidx.test.uiautomator.By.clazz("android.widget.EditText")
                                .pkg(f.base.packageName)
                                .focused(true)
                        )
                    assertEquals(
                        "Native focus must be unique after its bounded IME/layout settlement",
                        1,
                        focused.size,
                    )
                    val bounds = requireNotNull(settledBounds)
                    val began = SystemClock.uptimeMillis()
                    val clockBefore = compose.mainClock.currentTime
                    val selector =
                        androidx.test.uiautomator.By.res(
                                "android",
                                "floating_toolbar_menu_item_text",
                            )
                            .text(f.base.getString(android.R.string.paste))
                            .pkg(f.base.packageName)
                    assertTrue(
                        pointer(
                            f,
                            MotionEvent.ACTION_DOWN,
                            bounds.exactCenterX(),
                            bounds.exactCenterY(),
                            began,
                        )
                    )
                    var beforeAdvance = false
                    var heldWall = 0L
                    var clockAtWallBoundary = 0L
                    try {
                        val longPress =
                            android.view.ViewConfiguration.getLongPressTimeout() * 3L / 2
                        SystemClock.sleep(longPress)
                        heldWall = SystemClock.uptimeMillis() - began
                        clockAtWallBoundary = compose.mainClock.currentTime
                        beforeAdvance = f.device.hasObject(selector)
                        // Pinned Foundation1.9.3 hides this toolbar in onStart and
                        // shows it in onStop/onEnd. Advance the gesture deadline
                        // WHILE physically held, then release BEFORE observing it.
                        compose.mainClock.advanceTimeBy(longPress)
                    } finally {
                        assertTrue(
                            pointer(
                                f,
                                MotionEvent.ACTION_UP,
                                bounds.exactCenterX(),
                                bounds.exactCenterY(),
                                began,
                            )
                        )
                    }
                    File(f.output, "native-hold-clock-" + pasteIndex + ".json")
                        .writeText(
                            JSONObject()
                                .put("auto_advance", compose.mainClock.autoAdvance)
                                .put("test_clock_before", clockBefore)
                                .put("test_clock_after_wall_hold", clockAtWallBoundary)
                                .put("wall_hold_ms", heldWall)
                                .put("menu_visible_before_frame_advance", beforeAdvance)
                                .put(
                                    "toolbar_observation",
                                    "After physical UP; absence while held does not identify the cause",
                                )
                                .put("test_clock_after_release", compose.mainClock.currentTime)
                                .put("settled_ime_field_bounds", bounds.toShortString())
                                .toString(2)
                        )
                    val selected = nativeEditor()
                    val windows =
                        JSONArray(
                            f.instrumentation.uiAutomation.windows.map { window ->
                                val rect = android.graphics.Rect().also(window::getBoundsInScreen)
                                JSONObject()
                                    .put("type", window.type)
                                    .put("bounds", rect.toShortString())
                            }
                        )
                    File(f.output, "native-selection-after-hold-" + pasteIndex + ".json")
                        .writeText(
                            JSONObject()
                                .put("prior_utf16_length", priorText.length)
                                .put("selected_start", selected?.textSelectionStart)
                                .put("selected_end", selected?.textSelectionEnd)
                                .put("native_utf16_length", selected?.text?.length)
                                .put("toolbar_present", f.device.hasObject(selector))
                                .put("windows", windows)
                                .toString(2)
                        )
                    f.capture("native-hold-" + pasteIndex + "-after-release")
                    compose.waitUntil(5_000) { f.device.hasObject(selector) }
                    if (priorText.isNotEmpty()) {
                        fun fullNativeSelection(): Boolean =
                            nativeEditor()?.let {
                                it.text?.toString() == priorText &&
                                    minOf(it.textSelectionStart, it.textSelectionEnd) == 0 &&
                                    maxOf(it.textSelectionStart, it.textSelectionEnd) ==
                                        priorText.length
                            } == true
                        if (!fullNativeSelection())
                            tapNativeEditAction(f.base.getString(android.R.string.selectAll))
                        compose.waitUntil(5_000) { fullNativeSelection() }
                        val selected = requireNotNull(nativeEditor())
                        File(f.output, "native-selected-full-" + pasteIndex + ".json")
                            .writeText(
                                JSONObject()
                                    .put("utf16_length", priorText.length)
                                    .put("selection_start", selected.textSelectionStart)
                                    .put("selection_end", selected.textSelectionEnd)
                                    .put(
                                        "exact_prior_value",
                                        selected.text?.toString() == priorText,
                                    )
                                    .toString(2)
                            )
                    }
                    // Bind the actual owned clipboard immediately before native
                    // Paste. Unchanged editor text alone cannot prove rejection.
                    f.instrumentation.runOnMainSync {
                        val actual =
                            requireNotNull(clipboard.primaryClip).getItemAt(0).text.toString()
                        assertEquals(value, actual)
                        File(f.output, "native-paste-input-" + pasteIndex + ".json")
                            .writeText(
                                JSONObject()
                                    .put("utf8_bytes", actual.toByteArray(Charsets.UTF_8).size)
                                    .put("utf16_length", actual.length)
                                    .put(
                                        "sha256",
                                        java.security.MessageDigest.getInstance("SHA-256")
                                            .digest(actual.toByteArray())
                                            .joinToString("") { "%02x".format(it) },
                                    )
                                    .toString(2)
                            )
                    }
                    tapNativeEditAction(f.base.getString(android.R.string.paste))
                }
                fun assertNativeEditor(expected: String, stage: String) {
                    compose.waitUntil(8_000) { nativeEditor()?.text?.toString() == expected }
                    val editor = requireNotNull(nativeEditor())
                    assertEquals(expected, editor.text.toString())
                    assertTrue(
                        "Native selection start must address the retained value",
                        editor.textSelectionStart in 0..expected.length,
                    )
                    assertTrue(
                        "Native selection end must address the retained value",
                        editor.textSelectionEnd in 0..expected.length,
                    )
                    File(f.output, "native-editor-" + stage + ".json")
                        .writeText(
                            JSONObject()
                                .put(
                                    "text_sha256",
                                    java.security.MessageDigest.getInstance("SHA-256")
                                        .digest(editor.text.toString().toByteArray())
                                        .joinToString("") { "%02x".format(it) },
                                )
                                .put("utf16_length", expected.length)
                                .put("selection_start", editor.textSelectionStart)
                                .put("selection_end", editor.textSelectionEnd)
                                .put(
                                    "input_route",
                                    "Actual native Select all/Paste; no semantics SetText replacement",
                                )
                                .toString(2)
                        )
                }
                try {
                    f.launch()
                    screen(f, Screen.HOME)
                    check(!bot) // Removed Bot contract; Friend editor assertions remain unchanged.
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
                    if (menuOnly) {
                        val value = "Native paste café ☕."
                        pasteThroughNativeMenu(value)
                        assertNativeEditor(value, "short-native-clock-probe")
                        compose.onNodeWithTag(input).assertTextEquals(value)
                        assertEquals(value, requireNotNull(f.model.chat).compose(services.peer))
                        assertEquals(0, services.friendPosts.get())
                        assertEquals(0, services.botPosts.get())
                        f.capture("native-menu-clock-paste-and-encrypted-draft")
                        return@use
                    }
                    val pasted = "界".repeat(if (bot) 2_731 else 10_923)
                    pasteThroughNativeMenu(pasted)
                    assertNativeEditor(pasted, "over-send-limit")
                    compose.onNodeWithTag(notice).assertIsDisplayed()
                    compose.onNodeWithTag(send).assertIsNotEnabled()
                    compose.onNodeWithTag(input).assertTextEquals(pasted)
                    fun saved() = f.model.chat?.compose(services.peer)
                    assertEquals(pasted, saved())
                    f.capture("01-over-send-limit-draft-retained")
                    f.recreate()
                    screen(f, Screen.CONVERSATION)
                    compose.waitUntil(15_000) {
                        compose
                            .onNodeWithTag(input)
                            .fetchSemanticsNode()
                            .config[SemanticsProperties.EditableText]
                            .text == pasted
                    }
                    if (restoredMenuOnly) {
                        val short = "A restored draft can be edited."
                        pasteThroughNativeMenu(short)
                        assertNativeEditor(short, "restored-short-replacement")
                        assertEquals(short, saved())
                        assertEquals(0, services.friendPosts.get())
                        assertEquals(0, services.botPosts.get())
                        f.capture("restored-native-menu-and-encrypted-draft")
                        return@use
                    }
                    pasteThroughNativeMenu("a".repeat(ConversationHistory.MAX_DRAFT_BYTES + 1))
                    assertNativeEditor(pasted, "over-editing-limit")
                    compose.onNodeWithTag(input).assertTextEquals(pasted)
                    // Paste reads the clipboard asynchronously. The old native
                    // value already equals the expected rejected value, so its
                    // equality cannot be used as an action-completion barrier.
                    val rejection = f.base.getString(R.string.draft_edit_too_large)
                    compose.waitUntil(8_000) {
                        compose
                            .onNodeWithTag(notice)
                            .fetchSemanticsNode()
                            .config[SemanticsProperties.Text]
                            .joinToString("") { it.text } == rejection
                    }
                    compose.onNodeWithTag(notice).assertTextEquals(rejection)
                    assertEquals(pasted, saved())
                    f.capture("01b-over-editing-limit-native-field-and-warning")
                    assertEquals(0, services.friendPosts.get())
                    assertEquals(0, services.botPosts.get())
                    pasteThroughNativeMenu("A short message to keep.")
                    assertNativeEditor("A short message to keep.", "shortened")
                    compose.onNodeWithTag(notice).assertDoesNotExist()
                    compose.onNodeWithTag(send).assertIsEnabled().performTouchInput { click() }
                    compose.waitUntil(15_000) { services.friendPosts.get() == 1 }
                    compose.waitUntil(15_000) {
                        faces(f, setOf("A short message to keep.")).isNotEmpty()
                    }
                    if (!bot)
                        repeat(20) { index ->
                            compose.runOnIdle {
                                services.queueAdditionalPeerReplyAndSignalInbox(
                                    "A saved history message number $index stays in place while I type."
                                )
                            }
                            compose.waitUntil(15_000) {
                                services.friendReplyReceipts.get() == index + 1
                            }
                        }
                    val originals =
                        requireNotNull(f.model.chat).messages(services.peer).map { it.text }.toSet()
                    val draft = "Keep this exact draft: café ☕.\nThe final line remains editable."
                    compose.onNodeWithTag(input).performTextReplacement(draft)
                    f.device.pressBack()
                    val timeline =
                        compose.onNode(
                            SemanticsMatcher("Actual transcript") {
                                it.config.contains(
                                    androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex
                                ) &&
                                    it.config.contains(
                                        androidx.compose.ui.semantics.SemanticsProperties
                                            .VerticalScrollAxisRange
                                    )
                            }
                        )
                    timeline.performScrollToIndex(2)
                    fun visibleAnchor(): Face {
                        val viewport =
                            compose
                                .onNode(
                                    SemanticsMatcher("Actual transcript") {
                                        it.config.contains(
                                            androidx.compose.ui.semantics.SemanticsActions
                                                .ScrollToIndex
                                        ) &&
                                            it.config.contains(
                                                androidx.compose.ui.semantics.SemanticsProperties
                                                    .VerticalScrollAxisRange
                                            )
                                    }
                                )
                                .fetchSemanticsNode()
                                .boundsInWindow
                        return faces(f, originals)
                            .filter {
                                viewport.contains(
                                    androidx.compose.ui.geometry.Offset(
                                        it.bounds.left.toFloat(),
                                        it.bounds.top.toFloat(),
                                    )
                                ) &&
                                    viewport.contains(
                                        androidx.compose.ui.geometry.Offset(
                                            it.bounds.right.toFloat() - 1,
                                            it.bounds.bottom.toFloat() - 1,
                                        )
                                    )
                            }
                            .minByOrNull { it.bounds.top }
                            ?: error(
                                "A complete actual native paragraph must anchor the reading position"
                            )
                    }
                    compose.waitUntil(15_000) { runCatching { visibleAnchor() }.isSuccess }
                    val before = visibleAnchor()
                    f.capture("02-reader-anchor-before-compact-typing")
                    exerciseShortLandscapeComposer(
                        compose,
                        f,
                        input,
                        send,
                        draft,
                        "02-compact-composing-no-clipped-transcript",
                        requireCompactTranscript = true,
                    )
                    assertEquals(draft, saved())
                    f.device.pressBack()
                    compose.waitUntil(8_000) { faces(f, originals).isNotEmpty() }
                    compose.waitUntil(8_000) { runCatching { visibleAnchor() }.isSuccess }
                    val after = visibleAnchor()
                    assertEquals(
                        "Typing must not replace the reader’s actual message anchor",
                        before.original,
                        after.original,
                    )
                    assertEquals(
                        "Matching restored portrait viewport retains the native paragraph position",
                        before.bounds,
                        after.bounds,
                    )
                    f.capture("03-history-restored-after-typing")
                    services.assertNoPurchase()
                } catch (failure: Throwable) {
                    runCatching { f.capture("failure") }
                    throw failure
                } finally {
                    if (clipboardCaptured)
                        f.instrumentation.runOnMainSync {
                            savedClipboard?.let { clipboard.setPrimaryClip(it) }
                                ?: clipboard.clearPrimaryClip()
                        }
                    services.botReplyGate.complete(Unit)
                    f.stopActivity()
                    services.close()
                }
            }
    }
}
