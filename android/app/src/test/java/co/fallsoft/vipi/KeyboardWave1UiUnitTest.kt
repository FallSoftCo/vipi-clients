package co.fallsoft.vipi

import android.text.InputType
import co.fallsoft.vipi.immersion.KeyboardFallbackReason
import co.fallsoft.vipi.immersion.KeyboardFieldContext
import co.fallsoft.vipi.immersion.KeyboardFieldSemanticType
import co.fallsoft.vipi.immersion.KeyboardMode
import co.fallsoft.vipi.immersion.KeyboardRoute
import co.fallsoft.vipi.immersion.LiveComposerLensPreview
import co.fallsoft.vipi.keyboard.KeyboardA11yStrings
import co.fallsoft.vipi.keyboard.KeyboardWave1VisualProofRenderer
import co.fallsoft.vipi.keyboard.UnifiedStripMode
import co.fallsoft.vipi.keyboard.VipiKeyboardController
import co.fallsoft.vipi.keyboard.Wave1KeyRole
import co.fallsoft.vipi.keyboard.Wave1KeyboardEngine
import co.fallsoft.vipi.keyboard.Wave1KeyboardLayouts
import co.fallsoft.vipi.keyboard.Wave1ShiftState
import co.fallsoft.vipi.keyboard.describeKeyForAccessibility
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Real JVM unit tests for the Android Wave 1 Built-In Multilingual Keyboard controller, layouts,
 * security bypass guard, Hangul jamo automaton, phonetic keycap hints, RTL handling, long-press
 * diacritics, 2-finger rollover, and single unified `LiveComposerLens` strip (zero mocks).
 */
class KeyboardWave1UiUnitTest {
    @Test
    fun wave1SupportsAllTwelveLanguagesWithPhoneticHintsDefaultOnForNonLatin() {
        val expected12 =
            listOf("en", "es", "fr", "de", "it", "pt", "sw", "ru", "el", "ar", "he", "ko")
        assertEquals(expected12, Wave1KeyboardLayouts.WAVE1_LANGUAGE_CODES)

        val nonLatin = setOf("ru", "el", "ar", "he", "ko")
        val rtlSet = setOf("ar", "he")

        for (code in expected12) {
            val controller = VipiKeyboardController(knownLanguage = "en", targetLanguage = code)
            if (code == "en") {
                assertEquals(KeyboardMode.KNOWN, controller.keyboardMode)
            } else {
                assertEquals(KeyboardMode.PRACTICE_NATIVE, controller.keyboardMode)
            }
            assertEquals(code, controller.activeLanguageCode)
            assertEquals("isRtl [$code]", code in rtlSet, controller.isRtlLayout)
            assertEquals(
                "phoneticHintsEnabled default [$code]",
                code in nonLatin,
                controller.phoneticHintsEnabled,
            )

            val rows = controller.activeRows
            assertEquals("4 deck rows [$code]", 4, rows.size)
            val charKeys = rows.flatten().filter { it.role == Wave1KeyRole.CHAR }
            assertTrue("char keys non-empty [$code]", charKeys.size >= 24)
            if (code in nonLatin) {
                assertTrue(
                    "all non-Latin char keys carry phonetic hint [$code]",
                    charKeys.all { !it.phoneticHint.isNullOrBlank() },
                )
            } else {
                assertTrue(
                    "Latin char keys omit redundant phonetic hints [$code]",
                    charKeys.all { it.phoneticHint == null },
                )
            }
        }

        // User can explicitly toggle phonetic hints off and back on for non-Latin scripts.
        val koCtrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ko")
        assertTrue(koCtrl.phoneticHintsEnabled)
        assertTrue(koCtrl.unifiedStripState.showPhoneticHintToggle)
        koCtrl.togglePhoneticHints()
        assertFalse(koCtrl.phoneticHintsEnabled)
        assertFalse(koCtrl.unifiedStripState.phoneticHintsEnabled)
        koCtrl.togglePhoneticHints()
        assertTrue(koCtrl.phoneticHintsEnabled)
    }

    @Test
    fun strictSecurityGuardYieldsToOsKeyboardOnPasswordOtpAuthUrlEmailAndUsername() {
        val ctrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ko")
        // Type composing Hangul in chat composer first
        val nieun = ctrl.activeLayoutSpec.letterRows.flatten().first { it.primary == "ㅎ" }
        val ah = ctrl.activeLayoutSpec.letterRows.flatten().first { it.primary == "ㅏ" }
        ctrl.tapKey(nieun, nowMs = 10L)
        ctrl.tapKey(ah, nowMs = 20L)
        assertEquals("하", ctrl.textFieldValue.text)
        assertTrue(ctrl.hangulState.isComposing)
        assertFalse(ctrl.shouldYieldToSystemKeyboard)
        assertEquals(1, ctrl.unifiedStripState.stripCount)

        // 1. Password Android InputType -> yields immediately & purges active pre-edit state
        val pwDecision =
            ctrl.inspectAndroidInputType(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
        assertEquals(KeyboardRoute.OS_SYSTEM_KEYBOARD, pwDecision.route)
        assertEquals(KeyboardFallbackReason.SECURE_ENTRY, pwDecision.reason)
        assertTrue(ctrl.shouldYieldToSystemKeyboard)
        assertFalse(ctrl.isBuiltInDeckVisible)
        assertFalse(ctrl.hangulState.isComposing)
        assertEquals(0, ctrl.unifiedStripState.stripCount)
        assertEquals(UnifiedStripMode.HIDDEN_BY_OS_FALLBACK, ctrl.unifiedStripState.mode)

        // Key taps while yielded are strictly ignored (never intercepts password input).
        val beforeText = ctrl.textFieldValue.text
        ctrl.tapKey(nieun, nowMs = 30L)
        assertEquals(beforeText, ctrl.textFieldValue.text)

        // 2. OTP autofill hint
        val otpDecision =
            ctrl.inspectAndroidInputType(
                InputType.TYPE_CLASS_NUMBER,
                autofillHints = arrayOf("smsOTPCode"),
            )
        assertEquals(KeyboardRoute.OS_SYSTEM_KEYBOARD, otpDecision.route)
        assertEquals(KeyboardFallbackReason.OTP_AUTOFILL, otpDecision.reason)
        assertTrue(ctrl.shouldYieldToSystemKeyboard)

        // 3. Email variation
        val emailDecision =
            ctrl.inspectAndroidInputType(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
        assertEquals(KeyboardRoute.OS_SYSTEM_KEYBOARD, emailDecision.route)
        assertEquals(KeyboardFallbackReason.EMAIL_FIELD, emailDecision.reason)

        // 4. URL variation
        val urlDecision =
            ctrl.inspectAndroidInputType(
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            )
        assertEquals(KeyboardRoute.OS_SYSTEM_KEYBOARD, urlDecision.route)
        assertEquals(KeyboardFallbackReason.URL_FIELD, urlDecision.reason)

        // 5. @username field & Omnibar @handle query
        ctrl.updateFieldContext(
            KeyboardFieldContext(semanticType = KeyboardFieldSemanticType.USERNAME)
        )
        assertEquals(KeyboardFallbackReason.USERNAME_FIELD, ctrl.fallbackDecision.reason)
        assertTrue(ctrl.shouldYieldToSystemKeyboard)

        ctrl.updateFieldContext(
            KeyboardFieldContext(semanticType = KeyboardFieldSemanticType.CHAT_COMPOSER)
        )
        assertFalse(ctrl.shouldYieldToSystemKeyboard)
        ctrl.syncExternalTextFieldValue(
            androidx.compose.ui.text.input.TextFieldValue(
                text = "@maya",
                selection = androidx.compose.ui.text.TextRange(5),
            )
        )
        // Inline @mention inside CHAT_COMPOSER stays on built-in keyboard without height jump!
        assertEquals(KeyboardRoute.VIPI_BUILTIN_KEYBOARD, ctrl.fallbackDecision.route)
        assertTrue(ctrl.fallbackDecision.suppressAutocorrectForActiveToken)

        // In SEARCH_OMNIBAR, @maya yields to OS keyboard!
        ctrl.updateFieldContext(
            KeyboardFieldContext(semanticType = KeyboardFieldSemanticType.SEARCH_OMNIBAR)
        )
        assertEquals(KeyboardRoute.OS_SYSTEM_KEYBOARD, ctrl.fallbackDecision.route)
        assertEquals(KeyboardFallbackReason.USERNAME_FIELD, ctrl.fallbackDecision.reason)
    }

    @Test
    fun koreanHangulAutomatonComposesLiaisonSyllablesAndStepsBackCleanly() {
        val ctrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ko")
        val keysByPrimary = ctrl.activeLayoutSpec.letterRows.flatten().associateBy { it.primary }

        // Type "안녕하세요" = ㅇ ㅏ ㄴ ㄴ ㅕ ㅇ ㅎ ㅏ ㅅ ㅔ ㅇ ㅛ
        val sequence = listOf("ㅇ", "ㅏ", "ㄴ", "ㄴ", "ㅕ", "ㅇ", "ㅎ", "ㅏ", "ㅅ", "ㅔ", "ㅇ", "ㅛ")
        sequence.forEachIndexed { idx, jamo ->
            ctrl.tapKey(keysByPrimary.getValue(jamo), nowMs = (idx + 1) * 20L)
        }
        assertEquals("안녕하세요", ctrl.textFieldValue.text)
        assertNotNull(ctrl.textFieldValue.composition)

        // Active composing syllable "요" steps back to "ㅇ", then "안녕하세"
        val backspace = ctrl.activeRows.flatten().first { it.role == Wave1KeyRole.BACKSPACE }
        ctrl.tapKey(backspace, nowMs = 500L)
        assertEquals("안녕하세ㅇ", ctrl.textFieldValue.text)
        ctrl.tapKey(backspace, nowMs = 520L)
        assertEquals("안녕하세", ctrl.textFieldValue.text)

        // Space commits composition; next backspace deletes full syllable "세" in one tap!
        val space = ctrl.activeRows.flatten().first { it.role == Wave1KeyRole.SPACE }
        ctrl.tapKey(space, nowMs = 600L)
        assertEquals("안녕하세 ", ctrl.textFieldValue.text)
        ctrl.tapKey(backspace, nowMs = 640L)
        assertEquals("안녕하세", ctrl.textFieldValue.text)
        ctrl.tapKey(backspace, nowMs = 660L)
        assertEquals("안녕하", ctrl.textFieldValue.text)
    }

    @Test
    fun longPressDiacriticPopoverSelectsVariantOnSlideAndCancelsOnVerticalDrift() {
        val ctrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "es")
        val rects =
            Wave1KeyboardEngine.layoutDeckRects(
                rows = ctrl.activeRows,
                deckWidthPx = 390f,
                deckTopPx = 6f,
                rowHeightPx = 46f,
                rowGapPx = 7f,
                horizontalPadPx = 5f,
                keyGapPx = 5f,
            )
        val aRect = rects.first { it.key.primary == "a" }

        // Hold 'a' -> opens Spanish diacritics ["á", "à", "ä", "â", "ã"], index 0 = "á"
        ctrl.onKeyDown(aRect.key, aRect, pointerId = 1, nowMs = 100L)
        assertTrue(ctrl.onLongPressThresholdReached(pointerId = 1))
        val popup = ctrl.activeDiacriticPopup
        assertNotNull(popup)
        assertEquals("á", popup?.selectedVariant)

        // Slide right across popover to select index 3 ("â")
        val stripWidth = popup!!.variants.size * 40f
        val stripLeft = aRect.centerX - stripWidth * 0.5f
        val targetXForIdx3 = stripLeft + 3.5f * 40f
        ctrl.onPointerMove(
            pointerId = 1,
            touchX = targetXForIdx3,
            touchY = aRect.centerY,
            variantCellWidthPx = 40f,
            maxVerticalDriftPx = 70f,
        )
        assertEquals(3, ctrl.activeDiacriticPopup?.selectedIndex)
        assertEquals("â", ctrl.activeDiacriticPopup?.selectedVariant)

        ctrl.onKeyUp(pointerId = 1, nowMs = 450L)
        assertNull(ctrl.activeDiacriticPopup)
        assertEquals("â", ctrl.textFieldValue.text)

        // Verify vertical drift cancels diacritic popup cleanly and falls back to base key
        ctrl.onKeyDown(aRect.key, aRect, pointerId = 2, nowMs = 500L)
        assertTrue(ctrl.onLongPressThresholdReached(pointerId = 2))
        ctrl.onPointerMove(
            pointerId = 2,
            touchX = aRect.centerX,
            touchY = aRect.centerY - 120f,
            variantCellWidthPx = 40f,
            maxVerticalDriftPx = 70f,
        )
        assertNull(ctrl.activeDiacriticPopup)
        ctrl.onKeyUp(pointerId = 2, nowMs = 600L)
        assertEquals("âa", ctrl.textFieldValue.text)
    }

    @Test
    fun twoFingerRolloverRtlSpacebarScrubAndSingleBackspaceAutocorrectUndo() {
        val ctrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "es")
        val rects =
            Wave1KeyboardEngine.layoutDeckRects(
                rows = ctrl.activeRows,
                deckWidthPx = 390f,
                deckTopPx = 6f,
                rowHeightPx = 46f,
                rowGapPx = 7f,
                horizontalPadPx = 5f,
                keyGapPx = 5f,
            )
        fun rectFor(ch: String) = rects.first { it.key.primary == ch }

        // 2-finger rollover: press 'm', press 'a' BEFORE lifting 'm' -> 'm' flushes immediately!
        val mRect = rectFor("m")
        val aRect = rectFor("a")
        ctrl.onKeyDown(mRect.key, mRect, pointerId = 0, nowMs = 10L)
        ctrl.onKeyDown(aRect.key, aRect, pointerId = 1, nowMs = 25L)
        assertEquals("m", ctrl.textFieldValue.text)
        ctrl.onKeyUp(pointerId = 0, nowMs = 35L) // already flushed, must not double-commit 'm'
        assertEquals("m", ctrl.textFieldValue.text)
        ctrl.onKeyUp(pointerId = 1, nowMs = 45L)
        assertEquals("ma", ctrl.textFieldValue.text)

        // Complete "manana" + Space -> restores to "mañana ", then 1 Backspace reverts to "manana"!
        for (ch in listOf("n", "a", "n", "a")) {
            ctrl.tapKey(rectFor(ch).key, nowMs = 60L)
        }
        val spaceRect = rects.first { it.key.role == Wave1KeyRole.SPACE }
        ctrl.tapKey(spaceRect.key, nowMs = 100L)
        assertEquals("mañana ", ctrl.textFieldValue.text)

        val backspaceKey = rects.first { it.key.role == Wave1KeyRole.BACKSPACE }.key
        ctrl.tapKey(backspaceKey, nowMs = 140L)
        assertEquals("manana", ctrl.textFieldValue.text)

        // Re-pressing Space respects user override suppression ("manana ")!
        ctrl.tapKey(spaceRect.key, nowMs = 500L)
        assertEquals("manana ", ctrl.textFieldValue.text)

        // RTL Arabic spacebar scrub moves logical cursor opposite to LTR visual drag delta
        val arCtrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ar")
        assertTrue(arCtrl.isRtlLayout)
        arCtrl.syncExternalTextFieldValue(
            androidx.compose.ui.text.input.TextFieldValue(
                text = "مرحبا",
                selection = androidx.compose.ui.text.TextRange(5),
            )
        )
        val arRects =
            Wave1KeyboardEngine.layoutDeckRects(
                rows = arCtrl.activeRows,
                deckWidthPx = 390f,
                deckTopPx = 6f,
                rowHeightPx = 46f,
                rowGapPx = 7f,
                horizontalPadPx = 5f,
                keyGapPx = 5f,
            )
        val arSpace = arRects.first { it.key.role == Wave1KeyRole.SPACE }
        arCtrl.onKeyDown(arSpace.key, arSpace, pointerId = 0, nowMs = 700L)
        arCtrl.onPointerMove(
            pointerId = 0,
            touchX = arSpace.centerX + 28f,
            touchY = arSpace.centerY,
            scrubStepPx = 14f,
        )
        assertEquals(3, arCtrl.textFieldValue.selection.end)
        arCtrl.onKeyUp(pointerId = 0, nowMs = 760L)
        // Scrubbing spacebar must NOT insert a trailing space on lift!
        assertEquals("مرحبا", arCtrl.textFieldValue.text)
    }

    @Test
    fun unifiedLiveComposerLensSingleStripInvariantAndAccessibilityDescriptions() {
        val ctrl = VipiKeyboardController(knownLanguage = "en", targetLanguage = "ar")
        ctrl.syncExternalTextFieldValue(
            androidx.compose.ui.text.input.TextFieldValue(
                text = "صباح الخير",
                selection = androidx.compose.ui.text.TextRange(10),
            )
        )
        // Active editing -> single strip in CANDIDATES mode
        assertEquals(1, ctrl.unifiedStripState.stripCount)
        assertEquals(UnifiedStripMode.CANDIDATES, ctrl.unifiedStripState.mode)
        assertTrue(ctrl.unifiedStripState.candidates.isNotEmpty())

        // Idle preview resolved -> transitions IN PLACE to LIVE_LENS_PREVIEW (stripCount remains
        // 1!)
        ctrl.onDraftIdlePreviewResolved(
            LiveComposerLensPreview(
                sourceText = "صباح الخير",
                displayText = "Good morning",
                spokenText = "صباح الخير",
                spokenLanguage = "ar",
            )
        )
        assertEquals(1, ctrl.unifiedStripState.stripCount)
        assertEquals(UnifiedStripMode.LIVE_LENS_PREVIEW, ctrl.unifiedStripState.mode)
        assertEquals("Good morning", ctrl.unifiedStripState.lensPreview?.displayText)
        assertTrue(ctrl.unifiedStripState.candidates.isEmpty())

        // Tap-to-reveal returns to CANDIDATES in the same single strip
        ctrl.onLensPreviewTapped()
        assertEquals(1, ctrl.unifiedStripState.stripCount)
        assertEquals(UnifiedStripMode.CANDIDATES, ctrl.unifiedStripState.mode)

        // Accessibility announcement includes primary glyph + phonetic hint when enabled
        val a11y =
            KeyboardA11yStrings(
                deckLabel = "Vipi multilingual keyboard",
                shiftLower = "Keyboard shift",
                shiftActive = "Keyboard shift active",
                capsLock = "Keyboard caps lock",
                backspace = "Keyboard delete",
                numbersLayer = "Keyboard numbers",
                symbolsLayer = "Keyboard symbols",
                lettersLayer = "Keyboard letters",
                emojiLayer = "Keyboard emoji",
                languageToggleTemplate = "Switch keyboard language, %1\$s",
                keyWithHintTemplate = "%1\$s, phonetic %2\$s",
                diacriticVariantsTemplate = "Accent options for %1\$s",
            )
        val shinKey = ctrl.activeLayoutSpec.letterRows.flatten().first { it.primary == "ش" }
        assertEquals(
            "ش, phonetic sh",
            describeKeyForAccessibility(shinKey, Wave1ShiftState.LOWER, true, a11y),
        )
        assertEquals(
            "ش (Accent options for ش)",
            describeKeyForAccessibility(shinKey, Wave1ShiftState.LOWER, false, a11y),
        )
    }

    @Test
    fun renderHighDpiWave1VisualProofIfRequestedByEnv() {
        val outPath = System.getenv("VIPI_KEYBOARD_PROOF_OUT")?.trim().orEmpty()
        if (outPath.isEmpty()) return
        val outFile = File(outPath)
        val summary = KeyboardWave1VisualProofRenderer.renderProofPng(outFile)
        assertTrue(outFile.isFile && outFile.length() > 80_000L)
        assertEquals(4, summary.panelLanguages.size)
    }
}
