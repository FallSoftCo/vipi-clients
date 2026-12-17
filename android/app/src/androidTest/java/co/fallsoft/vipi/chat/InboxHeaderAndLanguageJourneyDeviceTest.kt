package co.fallsoft.vipi

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.debug.MessageAudioQualification
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LanguageTranslation
import co.fallsoft.vipi.immersion.MessageTranslationPhase
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InboxHeaderAndLanguageJourneyDeviceTest : InboxJourneyBase() {
    @Test
    fun headerActionsFitTogetherAndKeepTheirStateAndIdentity() {
        val args = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        val longName = args.getString("vipiLongName") == "true"
        val name = if (longName) "Alexandra del Castillo Fernández" else "Maya"
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = name,
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun isReady(source: String, target: String) = true

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) =
                            when (text) {
                                "See you at six?" -> "¿Nos vemos a las seis?"
                                else -> text
                            }

                        override fun close() = Unit
                    }
                },
            )
        val incoming = Row(service.peer, name, "See you at six?", System.currentTimeMillis())
        MainActivityJourneyFixture(
                "adaptive-header",
                { app ->
                    seed(app, service, listOf(incoming))
                    service.model(app)
                },
            )
            .use { f ->
                try {
                    compose.runOnIdle {
                        f.model.selectTarget("es")
                        f.model.selectImmersionMode(ImmersionMode.FULL_MESSAGES)
                    }
                    f.launch()
                    screen(f, Screen.HOME)
                    compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    val autoplay = compose.onNodeWithTag("conversation-autoplay")
                    val mode = compose.onNodeWithTag("conversation-immersion")
                    val contact =
                        compose.onNodeWithTag("conversation-contact", useUnmergedTree = true)
                    val options = compose.onNodeWithTag("conversation-options")
                    val originalMode = f.model.immersionMode
                    fun bounds(node: SemanticsNodeInteraction) =
                        node.fetchSemanticsNode().boundsInWindow
                    val before = listOf(contact, autoplay, mode, options).map(::bounds)
                    val density = f.base.resources.displayMetrics.density
                    val labelled = args.getString("vipiHeaderLabels")?.toBooleanStrictOrNull()
                    for (node in listOf(autoplay, mode)) {
                        val rect = bounds(node)
                        assertTrue(
                            "48dp minimum target on both axes",
                            minOf(rect.width, rect.height) >= 48 * density - .5f,
                        )
                        if (labelled != null)
                            assertEquals(
                                "Both labels fit or both use icons",
                                labelled,
                                rect.width > 48 * density + 1,
                            )
                        val semantics = node.fetchSemanticsNode().config
                        assertEquals(
                            androidx.compose.ui.semantics.Role.Switch,
                            semantics[SemanticsProperties.Role],
                        )
                        assertTrue(semantics[SemanticsProperties.StateDescription].isNotBlank())
                        assertFalse(
                            semantics[androidx.compose.ui.semantics.SemanticsActions.OnClick]
                                .label
                                .isNullOrBlank()
                        )
                    }
                    assertEquals(before[1].center.y, before[2].center.y, 1f)
                    contact.assertTextEquals(name)
                    autoplay
                        .assertContentDescriptionEquals(f.base.getString(R.string.autoplay_label))
                        .assertIsOff()
                    mode.assertContentDescriptionEquals(
                        f.base.getString(R.string.immersion_mode_title)
                    )
                    compose.waitUntil(12_000) {
                        f.model.chat!!
                            .translations
                            ?.state(incoming.id.toString(), incoming.text)
                            ?.phase == MessageTranslationPhase.READY
                    }
                    paint(f, "01-friend-header")
                    val editor = compose.onNodeWithTag("message-input")
                    editor.performTouchInput { click() }.performTextInput("My draft")
                    autoplay.performTouchInput { click() }.assertIsOn()
                    paint(f, "02-autoplay-on")
                    mode.performTouchInput { click() }
                    compose.waitUntil { f.model.immersionMode != originalMode }
                    editor.assertIsFocused().assertTextEquals("My draft")
                    paint(f, "03-friend-other-mode")
                    assertEquals(
                        "Control and contact bounds stable across modes",
                        before.map { it.left to it.right },
                        listOf(contact, autoplay, mode, options).map {
                            bounds(it).let { r -> r.left to r.right }
                        },
                    )
                    compose.waitUntil(5_000) {
                        f.unobscuredWindow().bottom <
                            f.base.resources.displayMetrics.heightPixels * .86f
                    }
                    val geometry =
                        JSONObject()
                            .put(
                                "locale",
                                f.base.resources.configuration.locales[0].toLanguageTag(),
                            )
                            .put("fontScale", f.base.resources.configuration.fontScale)
                            .put("density", density)
                            .put("longName", longName)
                            .put("bounds", JSONArray(before.map { it.toString() }))
                    File(f.output, "geometry.json").writeText(geometry.toString(2))
                } finally {
                    f.stopActivity()
                    service.close()
                }
            }
    }

    @Test
    fun conversationLanguageOverrideIsLocalDurableAndResettable() {
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun isReady(source: String, target: String) = true

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) =
                            when (target) {
                                "fr" -> "À bientôt"
                                "es" -> "Hasta pronto"
                                else -> text
                            }

                        override fun close() = Unit
                    }
                },
            )
        val incoming =
            Row(service.peer, "Maya", "See you at six?", System.currentTimeMillis(), unread = 1)
        val ref = ConversationRef.Direct(service.peer)
        MainActivityJourneyFixture(
                "conversation-language",
                { app ->
                    seed(app, service, listOf(incoming))
                    service.model(app)
                },
            )
            .use { f ->
                try {
                    compose.runOnIdle { f.model.selectTarget("es") }
                    f.launch()
                    screen(f, Screen.HOME)
                    compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    compose.runOnIdle { assertEquals("es", f.model.chat?.targetLanguage(ref)) }
                    compose.onNodeWithTag("conversation-language").performClick()
                    compose.onNodeWithTag("conversation-language-fr").performClick()
                    compose.waitUntil(8_000) { f.model.chat?.targetLanguage(ref) == "fr" }
                    compose.runOnIdle {
                        assertEquals("es", f.model.targetLanguage)
                        assertFalse(f.model.chat!!.usesDefaultLanguage(ref))
                        assertEquals("fr", f.model.chat!!.translationFor(ref)?.target)
                    }
                    compose.waitUntil(12_000) {
                        f.model.chat!!
                            .translationFor(ref)
                            ?.state(incoming.id.toString(), incoming.text)
                            ?.phase == MessageTranslationPhase.READY
                    }
                    var frenchPreview: String? = null
                    compose.runOnIdle {
                        val value =
                            requireNotNull(
                                f.model.chat!!
                                    .translationFor(ref)
                                    ?.state(incoming.id.toString(), incoming.text)
                                    ?.value
                            )
                        frenchPreview = value.practiceReading ?: value.practiceText
                        assertNotEquals(incoming.text, frenchPreview)
                    }
                    f.device.pressBack()
                    screen(f, Screen.HOME)
                    compose.waitForIdle()
                    compose
                        .onNodeWithTag(
                            "home-message-preview-${incoming.id}",
                            useUnmergedTree = true,
                        )
                        .assertTextEquals(requireNotNull(frenchPreview))
                    paint(f, "01-language-override-preview")
                    f.relaunch(service::model)
                    screen(f, Screen.HOME)
                    compose.runOnIdle {
                        assertEquals("es", f.model.targetLanguage)
                        assertEquals("fr", f.model.chat!!.targetLanguage(ref))
                        assertFalse(f.model.chat!!.usesDefaultLanguage(ref))
                    }
                    compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    compose.onNodeWithTag("conversation-language").performClick()
                    compose.onNodeWithTag("conversation-language-default").performClick()
                    compose.waitUntil(8_000) {
                        f.model.chat?.targetLanguage(ref) == "es" &&
                            f.model.chat?.usesDefaultLanguage(ref) == true
                    }
                    compose.runOnIdle {
                        assertEquals("es", f.model.chat!!.translationFor(ref)?.target)
                    }
                    f.relaunch(service::model)
                    screen(f, Screen.HOME)
                    compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    compose.runOnIdle {
                        assertEquals("es", f.model.chat!!.targetLanguage(ref))
                        assertTrue(f.model.chat!!.usesDefaultLanguage(ref))
                    }
                } finally {
                    f.stopActivity()
                    service.close()
                }
            }
    }

    @Test
    fun lockedRecorderKeepsSendStopAndDiscardInTheConversation() {
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
            )
        val recent =
            Row(service.peer, "Maya", "Coffee tomorrow?", System.currentTimeMillis() - 60_000)
        MainActivityJourneyFixture(
                "voice-composer",
                { app ->
                    seed(app, service, listOf(recent))
                    service.model(app)
                },
            )
            .use { f ->
                try {
                    f.instrumentation.uiAutomation.grantRuntimePermission(
                        f.base.packageName,
                        android.Manifest.permission.RECORD_AUDIO,
                    )
                    f.launch()
                    screen(f, Screen.HOME)
                    compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    fun awaitPreview() =
                        compose.waitUntil(8000) {
                            compose.onNodeWithTag("inline-voice-player").isDisplayed()
                        }
                    val before = requireNotNull(f.model.chat).messages(service.peer).map { it.id }
                    paint(f, "01-conversation-composer")
                    val mic =
                        requireNotNull(
                                f.device.findObject(
                                    androidx.test.uiautomator.By.desc(
                                        f.base.getString(R.string.media_record)
                                    )
                                )
                            )
                            .visibleCenter
                    val down = android.os.SystemClock.uptimeMillis()
                    fun pointer(kind: Int, x: Float) {
                        val event =
                            android.view.MotionEvent.obtain(
                                down,
                                android.os.SystemClock.uptimeMillis(),
                                kind,
                                x,
                                mic.y.toFloat(),
                                0,
                            )
                        try {
                            check(f.instrumentation.uiAutomation.injectInputEvent(event, true))
                        } finally {
                            event.recycle()
                        }
                    }
                    pointer(android.view.MotionEvent.ACTION_DOWN, mic.x.toFloat())
                    var released = false
                    try {
                        android.os.SystemClock.sleep(1250)
                        compose
                            .onNodeWithText(f.base.getString(R.string.voice_gestures))
                            .assertIsDisplayed()
                        paint(f, "02-held-recording")
                        val cancelX = mic.x - 86 * f.base.resources.displayMetrics.density
                        pointer(android.view.MotionEvent.ACTION_MOVE, cancelX)
                        pointer(android.view.MotionEvent.ACTION_UP, cancelX)
                        released = true
                    } finally {
                        // If an assertion interrupts a real held touch, discard the fixture
                        // gesture.
                        if (!released)
                            runCatching {
                                pointer(android.view.MotionEvent.ACTION_CANCEL, mic.x.toFloat())
                            }
                    }
                    compose.onNodeWithTag("message-input").assertIsDisplayed()
                    compose
                        .onNodeWithTag("voice-action")
                        .performSemanticsAction(
                            androidx.compose.ui.semantics.SemanticsActions.OnClick
                        )
                    compose
                        .onNodeWithContentDescription(
                            f.base.getString(R.string.voice_send_recording)
                        )
                        .assertIsDisplayed()
                    compose.onNodeWithTag("voice-stop").assertIsDisplayed()
                    android.os.SystemClock.sleep(1600)
                    paint(f, "03-handsfree-recording")
                    compose.onNodeWithTag("voice-stop").performClick()
                    awaitPreview()
                    paint(f, "04-optional-inline-preview")
                    val saved = requireNotNull(f.model.chat?.voiceDrafts?.current(service.peer))
                    f.backgroundAndResume()
                    awaitPreview()
                    f.recreate()
                    if (f.model.screen == Screen.HOME)
                        compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    awaitPreview()
                    assertEquals(saved, f.model.chat?.voiceDrafts?.current(service.peer))
                    compose.onNodeWithTag("message-input").assertDoesNotExist()
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.media_attach))
                        .assertDoesNotExist()
                    compose.onNodeWithTag("voice-discard").performClick()
                    compose.onNodeWithTag("message-input").assertIsDisplayed()
                    assertEquals(
                        before,
                        requireNotNull(f.model.chat).messages(service.peer).map { it.id },
                    )
                } finally {
                    f.stopActivity()
                    service.close()
                }
            }
    }

    @Test
    fun headerPracticeChooserStaysAccessibleWithLocalizedLargeText() {
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
            )
        val recent =
            Row(service.peer, "Maya", "Coffee tomorrow?", System.currentTimeMillis() - 60_000)
        MainActivityJourneyFixture(
                "localized-practice",
                { app ->
                    seed(app, service, listOf(recent))
                    service.model(app)
                },
            )
            .use { f ->
                try {
                    compose.runOnIdle { f.model.selectTarget("zh") }
                    f.launch()
                    screen(f, Screen.HOME)
                    val practice = compose.onNodeWithTag("inbox-practice-language")
                    practice
                        .assertIsDisplayed()
                        .assertContentDescriptionEquals(
                            f.base.getString(R.string.chats_practice_language)
                        )
                    val bounds = practice.fetchSemanticsNode().boundsInWindow
                    assertTrue(
                        minOf(bounds.width, bounds.height) >=
                            48 * f.base.resources.displayMetrics.density - 1
                    )
                    practice.performTouchInput { click() }
                    val same = compose.onNodeWithText("中文", substring = true)
                    same.assertIsSelected()
                    paint(f, "01-open-selected")
                    compose
                        .onNodeWithText("Português", substring = true)
                        .performScrollTo()
                        .performClick()
                    compose.waitUntil { f.model.targetLanguage == "pt" }
                    assertEquals("en", f.model.knownLanguage)
                    paint(f, "02-chats-retargeted")
                    val state =
                        practice.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
                    assertTrue(
                        java.util.Locale.forLanguageTag("pt")
                            .getDisplayLanguage(f.base.resources.configuration.locales[0])
                            .equals(state, ignoreCase = true)
                    )
                    val mark =
                        compose.onNodeWithTag("inbox-wordmark").fetchSemanticsNode().boundsInWindow
                    val settings =
                        compose
                            .onNodeWithContentDescription(f.base.getString(R.string.nav_settings))
                            .fetchSemanticsNode()
                            .boundsInWindow
                    val chip = practice.fetchSemanticsNode().boundsInWindow
                    val window = f.unobscuredWindow()
                    assertEquals(
                        "Practice selector is centered on the window",
                        window.exactCenterX(),
                        chip.center.x,
                        1f,
                    )
                    assertFalse("Wordmark and selector do not overlap", chip.overlaps(mark))
                    assertFalse("Profile and selector do not overlap", chip.overlaps(settings))
                    val layout = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                    // The chip owns the accessibility value; inspect its real drawn label
                    // separately.
                    val textLayout =
                        compose.onNodeWithTag("inbox-practice-text", useUnmergedTree = true)
                    textLayout.performSemanticsAction(
                        androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult
                    ) {
                        it(layout)
                    }
                    val drawn = layout.single()
                    assertEquals(state, drawn.layoutInput.text.text)
                    assertEquals(state.length, drawn.getLineEnd(drawn.lineCount - 1))
                    for (line in 0 until drawn.lineCount) {
                        assertFalse(drawn.isLineEllipsized(line))
                        // Glyph metrics are fractional pixels; the measured view bounds are
                        // integers.
                        assertTrue(
                            "Glyphs fit inside text area: ${drawn.getLineLeft(line)}..${drawn.getLineRight(line)} of ${drawn.size}",
                            drawn.getLineLeft(line) >= -1f &&
                                drawn.getLineRight(line) <= drawn.size.width + 1f,
                        )
                    }
                    assertTrue(drawn.getLineBottom(drawn.lineCount - 1) <= drawn.size.height + 1f)
                    assertEquals(
                        androidx.compose.ui.text.font.FontWeight.Bold,
                        drawn.layoutInput.style.fontWeight,
                    )
                    File(f.output, "practice-geometry.json")
                        .writeText(
                            JSONObject()
                                .put(
                                    "locale",
                                    f.base.resources.configuration.locales[0].toLanguageTag(),
                                )
                                .put("font_scale", f.base.resources.configuration.fontScale)
                                .put("window", window.toString())
                                .put("chip", chip.toString())
                                .put("wordmark", mark.toString())
                                .put("profile", settings.toString())
                                .put("label", state)
                                .put("separate_row", chip.top >= mark.bottom)
                                .toString(2)
                        )
                    f.relaunch { VipiModel(it, NoJourneyModelTranslation, service) }
                    screen(f, Screen.HOME)
                    assertEquals("pt", f.model.targetLanguage)
                    assertEquals(
                        state,
                        practice.fetchSemanticsNode().config[SemanticsProperties.StateDescription],
                    )
                } finally {
                    f.stopActivity()
                    service.close()
                }
            }
    }

    @Test
    fun practiceLanguageAndAutoplayFollowTheirActualOwners() {
        val prompt = "Can we meet at six?"
        val spanish = "¿Nos vemos a las seis?"
        val service =
            JourneyServices(
                profileRequired = false,
                accountDisplayName = "Alex",
                peerDisplayName = "Maya",
                translationFactory = {
                    object : LanguageTranslation {
                        override suspend fun prepare(
                            source: String,
                            target: String,
                            cellularAllowed: Boolean,
                        ) = Unit

                        override suspend fun isReady(source: String, target: String) = true

                        override suspend fun translate(
                            text: String,
                            source: String,
                            target: String,
                        ) =
                            when (text) {
                                prompt -> spanish
                                "I’ll bring the coffee." -> "Llevaré el café."
                                else -> text
                            }

                        override fun close() = Unit
                    }
                },
            )
        val initial = Row(service.peer, "Maya", prompt, System.currentTimeMillis() - 60_000)
        val events = java.util.concurrent.CopyOnWriteArrayList<JSONObject>()
        MainActivityJourneyFixture(
                "chat-header",
                { app ->
                    seed(app, service, listOf(initial))
                    service.model(app)
                },
            )
            .use { f ->
                MessageAudioQualification.attach { events += it }
                try {
                    compose.runOnIdle {
                        f.model.selectTarget("zh")
                        f.model.selectImmersionMode(ImmersionMode.FULL_MESSAGES)
                    }
                    f.launch()
                    screen(f, Screen.HOME)
                    val practice = compose.onNodeWithTag("inbox-practice-language")
                    fun assertLanguage(name: String) {
                        practice.assertContentDescriptionEquals(
                            f.base.getString(R.string.chats_practice_language)
                        )
                        assertEquals(
                            name,
                            practice
                                .fetchSemanticsNode()
                                .config[SemanticsProperties.StateDescription],
                        )
                    }
                    assertLanguage("Chinese")
                    practice.performClick()
                    compose.onNodeWithText("Chinese · 中文").assertIsSelected()
                    compose.onNodeWithText("English · English").assertDoesNotExist()
                    paint(f, "00-language-chooser")
                    f.device.pressBack()
                    assertEquals("zh", f.model.targetLanguage)
                    assertLanguage("Chinese")
                    practice.performClick()
                    compose.onNodeWithText("Spanish · Español").performClick()
                    compose.waitUntil { f.model.targetLanguage == "es" }
                    assertEquals("en", f.model.knownLanguage)
                    assertLanguage("Spanish")
                    paint(f, "01-inbox-spanish")
                    compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    val autoplay = compose.onNodeWithTag("conversation-autoplay")
                    val mode = compose.onNodeWithTag("conversation-immersion")
                    val editor = compose.onNodeWithTag("message-input")
                    autoplay.assertIsDisplayed().assertIsOff()
                    mode.assertIsDisplayed().assertIsOn()
                    val bounds = autoplay.fetchSemanticsNode().boundsInWindow
                    assertTrue(bounds.height >= 48 * f.base.resources.displayMetrics.density)
                    paint(f, "02-autoplay-off")
                    compose.waitUntil(30_000) {
                        f.model.chat!!.translations?.state(initial.id.toString(), prompt)?.phase ==
                            MessageTranslationPhase.READY
                    }
                    compose.runOnIdle {
                        check(
                            f.paragraphs()
                                .single { it.originalMessage == prompt }
                                .performAccessibilityAction(
                                    android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK,
                                    null,
                                )
                        )
                    }
                    fun completed(id: String) = events.any {
                        it.optString("id") == id && it.optString("stage") == "pcm_completed"
                    }
                    compose.waitUntil(45_000) { completed(initial.id.toString()) }
                    editor.performTouchInput { click() }.performTextInput("I’ll bring the coffee.")
                    compose.onNodeWithTag("message-send").performClick()
                    compose.waitUntil(15_000) { service.peerReceived == "I’ll bring the coffee." }
                    editor.performTouchInput { click() }.performTextInput("See you soon")
                    compose.waitUntil(8_000) {
                        f.unobscuredWindow().bottom <
                            f.base.resources.displayMetrics.heightPixels * .86f
                    }
                    autoplay.performTouchInput { click() }.assertIsOn()
                    editor.assertIsFocused().assertTextContains("See you soon")
                    mode.assertIsOn()
                    var arrival: UUID? = null
                    compose.runOnIdle {
                        arrival = service.queueAdditionalPeerReplyAndSignalInbox(prompt)
                    }
                    compose.waitUntil(45_000) { completed(requireNotNull(arrival).toString()) }
                    assertTrue(
                        events
                            .filter { it.optString("stage") == "translation_ready" }
                            .all { it.getString("practice_language") == "es" }
                    )
                    assertEquals(
                        listOf(false, true),
                        events
                            .filter { it.optString("stage") == "translation_ready" }
                            .map { it.getBoolean("automatic") },
                    )
                    assertTrue(
                        events
                            .filter { it.optString("stage") == "speech_request" }
                            .all { it.getString("practice_text") == spanish }
                    )
                    paint(f, "03-autoplay-on-typing")
                    autoplay.performTouchInput { click() }.assertIsOff()
                    editor.assertIsFocused().assertTextContains("See you soon")
                    f.device.pressBack()
                    compose.waitUntil(8_000) {
                        f.unobscuredWindow().bottom >
                            f.base.resources.displayMetrics.heightPixels * .86f
                    }
                    f.device.pressBack()
                    screen(f, Screen.HOME)
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.nav_settings))
                        .performClick()
                    compose
                        .onNodeWithText(f.base.getString(R.string.languages_downloads_title))
                        .performScrollTo()
                        .performClick()
                    compose
                        .onNodeWithContentDescription(f.base.getString(R.string.want_learn))
                        .performScrollTo()
                        .performClick()
                    compose
                        .onNodeWithText("Portuguese · Português")
                        .performScrollTo()
                        .performClick()
                    compose.waitUntil { f.model.targetLanguage == "pt" }
                    val back =
                        compose.onNodeWithContentDescription(f.base.getString(R.string.nav_back))
                    back.performScrollTo().performClick()
                    screen(f, Screen.SETTINGS)
                    back.performScrollTo().performClick()
                    screen(f, Screen.HOME)
                    assertLanguage("Portuguese")
                    paint(f, "04-inbox-portuguese")
                    f.relaunch(service::model)
                    screen(f, Screen.HOME)
                    assertLanguage("Portuguese")
                    compose.onNodeWithTag("inbox-row-${service.peer}").performClick()
                    screen(f, Screen.CONVERSATION)
                    autoplay.assertIsOff()
                    editor.assertTextContains("See you soon")
                    mode.assertIsOn()
                    File(f.output, "speech-events.json").writeText(JSONArray(events).toString(2))
                } finally {
                    MessageAudioQualification.attach(null)
                    f.stopActivity()
                    service.close()
                }
            }
    }
}
