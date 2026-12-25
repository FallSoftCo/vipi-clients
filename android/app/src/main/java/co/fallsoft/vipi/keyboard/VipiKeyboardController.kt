package co.fallsoft.vipi.keyboard

import android.text.InputType
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import co.fallsoft.vipi.immersion.KeyboardFallbackDecision
import co.fallsoft.vipi.immersion.KeyboardFallbackReason
import co.fallsoft.vipi.immersion.KeyboardFieldContext
import co.fallsoft.vipi.immersion.KeyboardFieldSemanticType
import co.fallsoft.vipi.immersion.KeyboardMode
import co.fallsoft.vipi.immersion.KeyboardRoute
import co.fallsoft.vipi.immersion.KeyboardTextNormalizer
import co.fallsoft.vipi.immersion.LiveComposerLensPreview
import co.fallsoft.vipi.immersion.LiveComposerLensState
import co.fallsoft.vipi.immersion.MultilingualAutocorrectSession
import co.fallsoft.vipi.immersion.MultilingualLexicon

data class DiacriticPopupState(
    val anchorKey: Wave1KeySpec,
    val anchorRect: Wave1KeyHitRect,
    val variants: List<String>,
    val selectedIndex: Int = 0,
) {
    val selectedVariant: String
        get() = variants[selectedIndex.coerceIn(0, variants.lastIndex)]
}

internal data class ActivePointerTouch(
    val pointerId: Int,
    val key: Wave1KeySpec,
    val rect: Wave1KeyHitRect,
    val downX: Float,
    val downY: Float,
    val downTimeMs: Long,
    var lastScrubX: Float,
    var didScrubSpacebar: Boolean = false,
)

/**
 * Stateful, zero-LLM multilingual Wave 1 keyboard controller coordinating all 12 Wave 1 layouts,
 * Hangul 2-Bulsik jamo composition, phonetic Romanized learner hints (ON by default for non-Latin
 * scripts), long-press diacritic selection, 2-finger rollover, spacebar cursor scrub, single-step
 * autocorrect undo, strict OS keyboard security bypass, and the single unified `LiveComposerLens`
 * strip.
 */
@Stable
class VipiKeyboardController(
    knownLanguage: String = "en",
    targetLanguage: String = "es",
    initialMode: KeyboardMode =
        Wave1KeyboardEngine.defaultOpeningMode(knownLanguage, targetLanguage),
    private val lexicon: MultilingualLexicon = MultilingualLexicon.DEFAULT_SEED,
) {
    var knownLanguage: String by
        mutableStateOf(KeyboardTextNormalizer.canonicalLanguage(knownLanguage).ifEmpty { "en" })
        private set

    var targetLanguage: String by
        mutableStateOf(
            KeyboardTextNormalizer.canonicalLanguage(targetLanguage).ifEmpty { this.knownLanguage }
        )
        private set

    var keyboardMode: KeyboardMode by mutableStateOf(initialMode)
        private set

    var layer: Wave1KeyboardLayer by mutableStateOf(Wave1KeyboardLayer.LETTERS)
        private set

    var shiftState: Wave1ShiftState by mutableStateOf(Wave1ShiftState.LOWER)
        private set

    var userPhoneticHintsOverride: Boolean? by mutableStateOf(null)
        private set

    var fieldContext: KeyboardFieldContext by
        mutableStateOf(
            KeyboardFieldContext(
                semanticType = KeyboardFieldSemanticType.CHAT_COMPOSER,
                activeLanguage =
                    Wave1KeyboardEngine.resolveActiveLanguage(
                        this.knownLanguage,
                        this.targetLanguage,
                        initialMode,
                    ),
            )
        )
        private set

    var textFieldValue: TextFieldValue by mutableStateOf(TextFieldValue(""))
        private set

    var hangulState: HangulCompositionState by mutableStateOf(HangulCompositionState())
        private set

    var session: MultilingualAutocorrectSession by mutableStateOf(MultilingualAutocorrectSession())
        private set

    var lensState: LiveComposerLensState by mutableStateOf(LiveComposerLensState(pairReady = true))
        private set

    var activePressedKeyId: String? by mutableStateOf(null)
        private set

    var activeDiacriticPopup: DiacriticPopupState? by mutableStateOf(null)
        private set

    var dictationRequestedCount: Int by mutableStateOf(0)
        private set

    private var lastShiftTapMs: Long = 0L
    private var lastSpaceTapMs: Long = 0L
    private val activePointers = LinkedHashMap<Int, ActivePointerTouch>()

    val activeLanguageCode: String
        get() =
            Wave1KeyboardEngine.resolveActiveLanguage(
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                keyboardMode = keyboardMode,
            )

    val activeLayoutSpec: Wave1LayoutSpec
        get() = Wave1KeyboardLayouts.specFor(activeLanguageCode)

    val activeRows: List<List<Wave1KeySpec>>
        get() = Wave1KeyboardLayouts.rowsForLayer(activeLayoutSpec, layer)

    val isRtlLayout: Boolean
        get() = activeLayoutSpec.isRtl

    val phoneticHintsEnabled: Boolean
        get() =
            Wave1KeyboardLayouts.effectivePhoneticHintsEnabled(
                spec = activeLayoutSpec,
                userOverride = userPhoneticHintsOverride,
            )

    val fallbackDecision: KeyboardFallbackDecision
        get() =
            Wave1KeyboardEngine.evaluateSecurityGuard(
                fieldContext.copy(
                    activeLanguage = activeLanguageCode,
                    draftTextBeforeCursor = textBeforeCursor(),
                )
            )

    val shouldYieldToSystemKeyboard: Boolean
        get() = fallbackDecision.route == KeyboardRoute.OS_SYSTEM_KEYBOARD

    val isBuiltInDeckVisible: Boolean
        get() = fallbackDecision.route == KeyboardRoute.VIPI_BUILTIN_KEYBOARD

    val unifiedStripState: UnifiedComposerStripState
        get() =
            Wave1KeyboardEngine.buildUnifiedStripState(
                fallbackDecision = fallbackDecision,
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                keyboardMode = keyboardMode,
                activeSpec = activeLayoutSpec,
                userPhoneticHintsOverride = userPhoneticHintsOverride,
                session = session,
                lensState = lensState,
                lexicon = lexicon,
            )

    fun setLanguages(
        known: String,
        target: String,
        resetOpeningMode: Boolean = true,
    ) {
        val nextKnown = KeyboardTextNormalizer.canonicalLanguage(known).ifEmpty { "en" }
        val nextTarget = KeyboardTextNormalizer.canonicalLanguage(target).ifEmpty { nextKnown }
        knownLanguage = nextKnown
        targetLanguage = nextTarget
        if (resetOpeningMode) {
            keyboardMode = Wave1KeyboardEngine.defaultOpeningMode(nextKnown, nextTarget)
        }
        hangulState = HangulCompositionState()
        activeDiacriticPopup = null
        activePointers.clear()
        activePressedKeyId = null
        refreshFieldContextLanguage()
    }

    fun selectDirectLanguage(languageCode: String) {
        val canonical = KeyboardTextNormalizer.canonicalLanguage(languageCode)
        if (canonical == knownLanguage) {
            keyboardMode = KeyboardMode.KNOWN
        } else {
            targetLanguage = canonical
            keyboardMode = KeyboardMode.PRACTICE_NATIVE
        }
        layer = Wave1KeyboardLayer.LETTERS
        shiftState = Wave1ShiftState.LOWER
        hangulState = HangulCompositionState()
        activeDiacriticPopup = null
        refreshFieldContextLanguage()
    }

    fun toggleLanguageMode() {
        if (targetLanguage == knownLanguage) return
        keyboardMode =
            if (keyboardMode == KeyboardMode.KNOWN) {
                KeyboardMode.PRACTICE_NATIVE
            } else {
                KeyboardMode.KNOWN
            }
        layer = Wave1KeyboardLayer.LETTERS
        shiftState = Wave1ShiftState.LOWER
        hangulState = HangulCompositionState()
        activeDiacriticPopup = null
        refreshFieldContextLanguage()
    }

    fun togglePhoneticHints() {
        userPhoneticHintsOverride = !phoneticHintsEnabled
    }

    fun updateFieldContext(context: KeyboardFieldContext) {
        fieldContext = context.copy(activeLanguage = activeLanguageCode)
        if (shouldYieldToSystemKeyboard) {
            purgeSensitiveStateForOsYield()
        }
    }

    fun inspectAndroidInputType(
        inputType: Int,
        autofillHints: Array<String> = emptyArray(),
        semanticOverride: KeyboardFieldSemanticType? = null,
        hasHardwareKeyboard: Boolean = false,
    ): KeyboardFallbackDecision {
        val maskedClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val isPasswordVariation =
            (maskedClass == InputType.TYPE_CLASS_TEXT &&
                (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                (maskedClass == InputType.TYPE_CLASS_NUMBER &&
                    variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        val loweredHints = autofillHints.map { it.trim().lowercase() }
        val semantic =
            semanticOverride ?: classifyAndroidSemantic(maskedClass, variation, loweredHints)
        val hasCredentialHint = loweredHints.any { hint ->
            "password" in hint || "otp" in hint || "2fa" in hint || "credit" in hint
        }
        updateFieldContext(
            KeyboardFieldContext(
                semanticType = semantic,
                isSecureTextEntry = isPasswordVariation,
                hasSystemAutofillCredentialHint = hasCredentialHint,
                hasHardwareKeyboardAttached = hasHardwareKeyboard,
                activeLanguage = activeLanguageCode,
                draftTextBeforeCursor = textBeforeCursor(),
            )
        )
        return fallbackDecision
    }

    private fun classifyAndroidSemantic(
        maskedClass: Int,
        variation: Int,
        loweredHints: List<String>,
    ): KeyboardFieldSemanticType {
        if (loweredHints.any { "newpassword" in it || "new_password" in it }) {
            return KeyboardFieldSemanticType.NEW_PASSWORD
        }
        if (loweredHints.any { "password" in it }) return KeyboardFieldSemanticType.PASSWORD
        if (loweredHints.any { "otp" in it || "one_time" in it || "smsotp" in it }) {
            return KeyboardFieldSemanticType.ONE_TIME_CODE
        }
        if (loweredHints.any { "username" in it }) return KeyboardFieldSemanticType.USERNAME
        if (loweredHints.any { "email" in it }) return KeyboardFieldSemanticType.EMAIL_ADDRESS
        if (loweredHints.any { "credit" in it }) return KeyboardFieldSemanticType.CREDIT_CARD
        if (maskedClass == InputType.TYPE_CLASS_PHONE || loweredHints.any { "phone" in it }) {
            return KeyboardFieldSemanticType.PHONE_NUMBER
        }
        if (maskedClass == InputType.TYPE_CLASS_TEXT) {
            if (
                variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            ) {
                return KeyboardFieldSemanticType.EMAIL_ADDRESS
            }
            if (variation == InputType.TYPE_TEXT_VARIATION_URI) {
                return KeyboardFieldSemanticType.URL
            }
        }
        return KeyboardFieldSemanticType.CHAT_COMPOSER
    }

    fun syncExternalTextFieldValue(next: TextFieldValue) {
        if (shouldYieldToSystemKeyboard) return
        if (next.text != textFieldValue.text) {
            hangulState = HangulCompositionState()
            session = MultilingualAutocorrectSession(buffer = next.text)
        }
        textFieldValue = next
        syncLensEditorState()
    }

    fun onKeyDown(
        key: Wave1KeySpec,
        rect: Wave1KeyHitRect,
        pointerId: Int = 0,
        nowMs: Long = 0L,
    ) {
        if (shouldYieldToSystemKeyboard) return
        // 2-finger rollover: flush any earlier un-lifted pointer immediately before arming key B.
        val existingIds = activePointers.keys.filter { it != pointerId }
        for (oldId in existingIds) {
            val prev = activePointers.remove(oldId) ?: continue
            if (!prev.didScrubSpacebar) {
                commitKeySpec(prev.key, nowMs = nowMs)
            }
        }
        activeDiacriticPopup = null
        activePointers[pointerId] =
            ActivePointerTouch(
                pointerId = pointerId,
                key = key,
                rect = rect,
                downX = rect.centerX,
                downY = rect.centerY,
                downTimeMs = nowMs,
                lastScrubX = rect.centerX,
            )
        activePressedKeyId = key.id
    }

    fun onLongPressThresholdReached(pointerId: Int = 0): Boolean {
        if (shouldYieldToSystemKeyboard) return false
        val touch = activePointers[pointerId] ?: return false
        val variants = touch.key.longPressVariants
        if (variants.isEmpty()) return false
        val casedVariants =
            if (shiftState.isUppercaseActive && touch.key.role == Wave1KeyRole.CHAR) {
                variants.map { it.uppercase() }
            } else {
                variants
            }
        activeDiacriticPopup =
            DiacriticPopupState(
                anchorKey = touch.key,
                anchorRect = touch.rect,
                variants = casedVariants,
                selectedIndex = 0,
            )
        return true
    }

    fun onPointerMove(
        pointerId: Int = 0,
        touchX: Float,
        touchY: Float,
        variantCellWidthPx: Float = 44f,
        maxVerticalDriftPx: Float = 72f,
        scrubStepPx: Float = 14f,
    ) {
        if (shouldYieldToSystemKeyboard) return
        val touch = activePointers[pointerId] ?: return
        val popup = activeDiacriticPopup
        if (popup != null && popup.anchorKey.id == touch.key.id) {
            val idx =
                Wave1KeyboardEngine.resolveLongPressVariantIndex(
                    anchorCenterX = popup.anchorRect.centerX,
                    anchorCenterY = popup.anchorRect.centerY,
                    touchX = touchX,
                    touchY = touchY,
                    variantCount = popup.variants.size,
                    cellWidthPx = variantCellWidthPx,
                    maxVerticalDriftPx = maxVerticalDriftPx,
                )
            activeDiacriticPopup = if (idx != null) popup.copy(selectedIndex = idx) else null
            return
        }
        if (touch.key.role == Wave1KeyRole.SPACE) {
            val deltaX = touchX - touch.lastScrubX
            val steps =
                Wave1KeyboardEngine.resolveSpacebarScrubDeltaChars(
                    dragDeltaXPx = deltaX,
                    stepPx = scrubStepPx,
                    isRtl = isRtlLayout,
                )
            if (steps != 0) {
                touch.didScrubSpacebar = true
                touch.lastScrubX += (if (isRtlLayout) -steps else steps) * scrubStepPx
                moveCursorBy(steps)
            }
        }
    }

    fun onKeyUp(
        pointerId: Int = 0,
        nowMs: Long = 0L,
        onReturnAction: () -> Unit = {},
    ) {
        if (shouldYieldToSystemKeyboard) {
            activePointers.clear()
            activePressedKeyId = null
            activeDiacriticPopup = null
            return
        }
        val touch = activePointers.remove(pointerId)
        val popup = activeDiacriticPopup
        activeDiacriticPopup = null
        activePressedKeyId = activePointers.values.lastOrNull()?.key?.id

        if (popup != null && touch != null && popup.anchorKey.id == touch.key.id) {
            insertCommittedLiteral(popup.selectedVariant)
            autoDropShiftIfNeeded()
            return
        }
        if (touch == null) return
        if (touch.didScrubSpacebar) return
        commitKeySpec(touch.key, nowMs = nowMs, onReturnAction = onReturnAction)
    }

    fun tapKey(
        key: Wave1KeySpec,
        nowMs: Long = 0L,
        onReturnAction: () -> Unit = {},
    ) {
        if (shouldYieldToSystemKeyboard) return
        commitKeySpec(key, nowMs = nowMs, onReturnAction = onReturnAction)
    }

    fun onHoldBackspaceTick(elapsedHoldMs: Long) {
        if (shouldYieldToSystemKeyboard) return
        if (elapsedHoldMs >= Wave1KeyboardEngine.HOLD_BACKSPACE_WORD_ACCEL_MS) {
            deletePreviousWordBeforeCaret()
        } else {
            performBackspace()
        }
    }

    fun onCandidateTapped(candidate: String) {
        if (shouldYieldToSystemKeyboard || candidate.isBlank()) return
        hangulState = HangulCompositionState()
        val current = textFieldValue.text
        val caret = textFieldValue.selection.end.coerceIn(0, current.length)
        val before = current.substring(0, caret)
        val after = current.substring(caret)
        var tokenStart = before.length
        while (tokenStart > 0 && !before[tokenStart - 1].isWhitespace()) {
            tokenStart--
        }
        val prefix = before.substring(0, tokenStart)
        val nextBefore = "$prefix$candidate "
        val nextFull = nextBefore + after
        session =
            MultilingualAutocorrectSession(
                buffer = nextBefore,
                suppressedWords = session.suppressedWords,
                personalLexicon = session.personalLexicon,
            )
        updateEditorBuffer(nextFull, caret = nextBefore.length, composingRange = null)
    }

    fun onDraftIdlePreviewResolved(preview: LiveComposerLensPreview?) {
        lensState = lensState.onPreviewResolved(preview)
    }

    fun onLensPreviewTapped() {
        lensState = lensState.onTapToReveal()
    }

    fun requestDictation() {
        if (shouldYieldToSystemKeyboard) return
        dictationRequestedCount++
    }

    private fun commitKeySpec(
        key: Wave1KeySpec,
        nowMs: Long,
        onReturnAction: () -> Unit = {},
    ) {
        when (key.role) {
            Wave1KeyRole.CHAR -> handleCharInput(key.activeLabel(shiftState))
            Wave1KeyRole.SHIFT -> {
                val (nextShift, nextTapTs) =
                    Wave1KeyboardEngine.toggleShift(shiftState, nowMs, lastShiftTapMs)
                shiftState = nextShift
                lastShiftTapMs = nextTapTs
            }
            Wave1KeyRole.BACKSPACE -> performBackspace()
            Wave1KeyRole.SPACE -> handleSpaceInput(nowMs)
            Wave1KeyRole.PUNCTUATION -> handlePunctuationInput(key.primary)
            Wave1KeyRole.LANGUAGE_TOGGLE -> toggleLanguageMode()
            Wave1KeyRole.LAYER_NUMBERS -> {
                hangulState = HangulCompositionState()
                layer = Wave1KeyboardLayer.NUMBERS
            }
            Wave1KeyRole.LAYER_SYMBOLS -> {
                hangulState = HangulCompositionState()
                layer = Wave1KeyboardLayer.SYMBOLS
            }
            Wave1KeyRole.LAYER_LETTERS -> {
                layer = Wave1KeyboardLayer.LETTERS
            }
            Wave1KeyRole.LAYER_EMOJI -> {
                hangulState = HangulCompositionState()
                layer = Wave1KeyboardLayer.EMOJI
            }
            Wave1KeyRole.DICTATE -> requestDictation()
            Wave1KeyRole.RETURN -> {
                hangulState = HangulCompositionState()
                onReturnAction()
            }
        }
    }

    private fun handleCharInput(glyph: String) {
        val current = textFieldValue.text
        val selStart = textFieldValue.selection.min.coerceIn(0, current.length)
        val selEnd = textFieldValue.selection.max.coerceIn(0, current.length)
        val atEndCollapsed = selStart == selEnd && selEnd == current.length

        if (
            activeLayoutSpec.usesHangulJamoAutomaton &&
                atEndCollapsed &&
                HangulJamoAutomaton.isHangulJamo(glyph)
        ) {
            val (nextText, nextHangul) =
                HangulJamoAutomaton.inputJamo(current, hangulState, glyph[0])
            hangulState = nextHangul
            session =
                MultilingualAutocorrectSession(
                    buffer = nextText,
                    suppressedWords = session.suppressedWords,
                    personalLexicon = session.personalLexicon,
                )
            val comp =
                if (nextHangul.isComposing && nextText.isNotEmpty()) {
                    TextRange(nextText.length - 1, nextText.length)
                } else {
                    null
                }
            updateEditorBuffer(nextText, caret = nextText.length, composingRange = comp)
            autoDropShiftIfNeeded()
            return
        }

        insertCommittedLiteral(glyph)
        autoDropShiftIfNeeded()
    }

    private fun insertCommittedLiteral(literal: String) {
        hangulState = HangulCompositionState()
        val current = textFieldValue.text
        val selStart = textFieldValue.selection.min.coerceIn(0, current.length)
        val selEnd = textFieldValue.selection.max.coerceIn(0, current.length)
        val before = current.substring(0, selStart)
        val after = current.substring(selEnd)
        val nextBefore = before + literal
        val nextFull = nextBefore + after
        session =
            if (selStart == selEnd && selEnd == current.length) {
                session.appendText(literal)
            } else {
                MultilingualAutocorrectSession(
                    buffer = nextBefore,
                    suppressedWords = session.suppressedWords,
                    personalLexicon = session.personalLexicon,
                )
            }
        updateEditorBuffer(nextFull, caret = nextBefore.length, composingRange = null)
    }

    private fun handleSpaceInput(nowMs: Long) {
        hangulState = HangulCompositionState()
        val current = textFieldValue.text
        val selStart = textFieldValue.selection.min.coerceIn(0, current.length)
        val selEnd = textFieldValue.selection.max.coerceIn(0, current.length)
        if (
            selStart == selEnd &&
                selEnd == current.length &&
                lastSpaceTapMs > 0L &&
                (nowMs - lastSpaceTapMs) <= Wave1KeyboardEngine.DOUBLE_SPACE_PERIOD_WINDOW_MS &&
                current.length >= 2 &&
                current.endsWith(" ") &&
                current[current.length - 2].isLetterOrDigit() &&
                session.lastUndoRecord == null
        ) {
            lastSpaceTapMs = 0L
            val periodText = current.dropLast(1) + "${activeLayoutSpec.primaryPunctuation} "
            session =
                MultilingualAutocorrectSession(
                    buffer = periodText,
                    suppressedWords = session.suppressedWords,
                    personalLexicon = session.personalLexicon,
                )
            updateEditorBuffer(periodText, caret = periodText.length, composingRange = null)
            return
        }
        lastSpaceTapMs = nowMs
        commitDelimiter(" ")
    }

    private fun handlePunctuationInput(punct: String) {
        hangulState = HangulCompositionState()
        lastSpaceTapMs = 0L
        commitDelimiter(punct)
    }

    private fun commitDelimiter(delimiter: String) {
        val current = textFieldValue.text
        val selStart = textFieldValue.selection.min.coerceIn(0, current.length)
        val selEnd = textFieldValue.selection.max.coerceIn(0, current.length)
        if (
            selStart != selEnd ||
                selEnd != current.length ||
                fallbackDecision.suppressAutocorrectForActiveToken
        ) {
            insertCommittedLiteral(delimiter)
            return
        }
        val outcome =
            session.commitPendingWord(
                delimiter = delimiter,
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                keyboardMode = keyboardMode,
                layout = activeLayoutSpec.layoutId,
                lexicon = lexicon,
            )
        session = outcome.session
        updateEditorBuffer(outcome.buffer, caret = outcome.buffer.length, composingRange = null)
    }

    private fun performBackspace() {
        lastSpaceTapMs = 0L
        val current = textFieldValue.text
        if (current.isEmpty()) return
        val selStart = textFieldValue.selection.min.coerceIn(0, current.length)
        val selEnd = textFieldValue.selection.max.coerceIn(0, current.length)
        if (selStart != selEnd) {
            hangulState = HangulCompositionState()
            val next = current.removeRange(selStart, selEnd)
            session =
                MultilingualAutocorrectSession(
                    buffer = next.substring(0, selStart),
                    suppressedWords = session.suppressedWords,
                    personalLexicon = session.personalLexicon,
                )
            updateEditorBuffer(next, caret = selStart, composingRange = null)
            return
        }
        if (selEnd == current.length && hangulState.isComposing) {
            val (nextText, nextHangul) = HangulJamoAutomaton.backspace(current, hangulState)
            hangulState = nextHangul
            session =
                MultilingualAutocorrectSession(
                    buffer = nextText,
                    suppressedWords = session.suppressedWords,
                    personalLexicon = session.personalLexicon,
                )
            val comp =
                if (nextHangul.isComposing && nextText.isNotEmpty()) {
                    TextRange(nextText.length - 1, nextText.length)
                } else {
                    null
                }
            updateEditorBuffer(nextText, caret = nextText.length, composingRange = comp)
            return
        }
        if (selEnd == current.length) {
            val outcome = session.onBackspace(isComposingHangulJamo = false)
            session = outcome.session
            updateEditorBuffer(outcome.buffer, caret = outcome.buffer.length, composingRange = null)
            return
        }
        val before = current.substring(0, selEnd)
        val after = current.substring(selEnd)
        val shortenedBefore =
            MultilingualAutocorrectSession(buffer = before).onBackspace(false).buffer
        val nextFull = shortenedBefore + after
        session =
            MultilingualAutocorrectSession(
                buffer = shortenedBefore,
                suppressedWords = session.suppressedWords,
                personalLexicon = session.personalLexicon,
            )
        updateEditorBuffer(nextFull, caret = shortenedBefore.length, composingRange = null)
    }

    private fun deletePreviousWordBeforeCaret() {
        hangulState = HangulCompositionState()
        val current = textFieldValue.text
        val caret = textFieldValue.selection.end.coerceIn(0, current.length)
        if (caret == 0) return
        val before = current.substring(0, caret)
        val after = current.substring(caret)
        var cut = before.length
        while (cut > 0 && before[cut - 1] == ' ') cut--
        while (cut > 0 && !before[cut - 1].isWhitespace()) cut--
        val nextBefore = before.substring(0, cut)
        val nextFull = nextBefore + after
        session =
            MultilingualAutocorrectSession(
                buffer = nextBefore,
                suppressedWords = session.suppressedWords,
                personalLexicon = session.personalLexicon,
            )
        updateEditorBuffer(nextFull, caret = nextBefore.length, composingRange = null)
    }

    private fun moveCursorBy(deltaChars: Int) {
        hangulState = HangulCompositionState()
        val len = textFieldValue.text.length
        val nextPos = (textFieldValue.selection.end + deltaChars).coerceIn(0, len)
        textFieldValue = textFieldValue.copy(selection = TextRange(nextPos), composition = null)
        syncLensEditorState()
    }

    private fun updateEditorBuffer(
        nextText: String,
        caret: Int,
        composingRange: TextRange?,
    ) {
        val clamped = caret.coerceIn(0, nextText.length)
        textFieldValue =
            TextFieldValue(
                text = nextText,
                selection = TextRange(clamped),
                composition = composingRange,
            )
        syncLensEditorState()
    }

    private fun syncLensEditorState() {
        val sel = textFieldValue.selection
        val collapsed = sel.collapsed && textFieldValue.composition == null
        val atEnd = collapsed && sel.end == textFieldValue.text.length
        lensState =
            lensState.onEditorChanged(
                nextText = textFieldValue.text,
                selectionCollapsed = collapsed,
                cursorAtEnd = atEnd,
            )
    }

    private fun autoDropShiftIfNeeded() {
        if (shiftState == Wave1ShiftState.SHIFTED_ONCE) {
            shiftState = Wave1ShiftState.LOWER
        }
    }

    private fun textBeforeCursor(): String {
        val end = textFieldValue.selection.end.coerceIn(0, textFieldValue.text.length)
        return textFieldValue.text.substring(0, end)
    }

    private fun refreshFieldContextLanguage() {
        fieldContext = fieldContext.copy(activeLanguage = activeLanguageCode)
        if (shouldYieldToSystemKeyboard && fallbackDecision.reason != KeyboardFallbackReason.NONE) {
            purgeSensitiveStateForOsYield()
        }
    }

    private fun purgeSensitiveStateForOsYield() {
        hangulState = HangulCompositionState()
        activeDiacriticPopup = null
        activePointers.clear()
        activePressedKeyId = null
        session = MultilingualAutocorrectSession()
        lensState = lensState.onContextInvalidated()
    }
}
