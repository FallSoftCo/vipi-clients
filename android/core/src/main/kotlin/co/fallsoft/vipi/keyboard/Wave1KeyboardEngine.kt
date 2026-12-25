package co.fallsoft.vipi.keyboard

import co.fallsoft.vipi.immersion.AutocorrectContext
import co.fallsoft.vipi.immersion.KeyboardBackspacePolicy
import co.fallsoft.vipi.immersion.KeyboardFallbackDecision
import co.fallsoft.vipi.immersion.KeyboardFallbackPolicy
import co.fallsoft.vipi.immersion.KeyboardFieldContext
import co.fallsoft.vipi.immersion.KeyboardMode
import co.fallsoft.vipi.immersion.KeyboardRoute
import co.fallsoft.vipi.immersion.KeyboardTextNormalizer
import co.fallsoft.vipi.immersion.LiveComposerLensPreview
import co.fallsoft.vipi.immersion.LiveComposerLensState
import co.fallsoft.vipi.immersion.MultilingualAutocorrectEngine
import co.fallsoft.vipi.immersion.MultilingualAutocorrectSession
import co.fallsoft.vipi.immersion.MultilingualLexicon
import kotlin.math.abs

data class HangulCompositionState(
    val choseongIndex: Int? = null,
    val jungseongIndex: Int? = null,
    val jongseongIndex: Int = 0,
) {
    val isComposing: Boolean
        get() = choseongIndex != null || jungseongIndex != null
}

/**
 * Pure 2-Bulsik Korean Hangul jamo composition automaton handling CV, CVC, compound vowels (`ㅘ`,
 * `ㅝ`, `ㅢ`), compound jongseong (`닭`, `값`), next-syllable vowel liaison splits (`한 + ㅡ -> 하느`, `닭 +
 * ㅣ -> 달기`), and multi-step jamo backspace decomposition.
 */
object HangulJamoAutomaton {
    private val choseongTable =
        charArrayOf(
            'ㄱ',
            'ㄲ',
            'ㄴ',
            'ㄷ',
            'ㄸ',
            'ㄹ',
            'ㅁ',
            'ㅂ',
            'ㅃ',
            'ㅅ',
            'ㅆ',
            'ㅇ',
            'ㅈ',
            'ㅉ',
            'ㅊ',
            'ㅋ',
            'ㅌ',
            'ㅍ',
            'ㅎ',
        )

    private val jungseongTable =
        charArrayOf(
            'ㅏ',
            'ㅐ',
            'ㅑ',
            'ㅒ',
            'ㅓ',
            'ㅔ',
            'ㅕ',
            'ㅖ',
            'ㅗ',
            'ㅘ',
            'ㅙ',
            'ㅚ',
            'ㅛ',
            'ㅜ',
            'ㅝ',
            'ㅞ',
            'ㅟ',
            'ㅠ',
            'ㅡ',
            'ㅢ',
            'ㅣ',
        )

    private val jongseongTable =
        charArrayOf(
            '\u0000',
            'ㄱ',
            'ㄲ',
            'ㄳ',
            'ㄴ',
            'ㄵ',
            'ㄶ',
            'ㄷ',
            'ㄹ',
            'ㄺ',
            'ㄻ',
            'ㄼ',
            'ㄽ',
            'ㄾ',
            'ㄿ',
            'ㅀ',
            'ㅁ',
            'ㅂ',
            'ㅄ',
            'ㅅ',
            'ㅆ',
            'ㅇ',
            'ㅈ',
            'ㅊ',
            'ㅋ',
            'ㅌ',
            'ㅍ',
            'ㅎ',
        )

    private val compoundVowels: Map<Pair<Int, Int>, Int> =
        mapOf(
            (8 to 0) to 9,
            (8 to 1) to 10,
            (8 to 20) to 11,
            (13 to 4) to 14,
            (13 to 5) to 15,
            (13 to 20) to 16,
            (18 to 20) to 19,
        )

    private val compoundJongseong: Map<Pair<Int, Char>, Int> =
        mapOf(
            (1 to 'ㅅ') to 3,
            (4 to 'ㅈ') to 5,
            (4 to 'ㅎ') to 6,
            (8 to 'ㄱ') to 9,
            (8 to 'ㅁ') to 10,
            (8 to 'ㅂ') to 11,
            (8 to 'ㅅ') to 12,
            (8 to 'ㅌ') to 13,
            (8 to 'ㅍ') to 14,
            (8 to 'ㅎ') to 15,
            (17 to 'ㅅ') to 18,
        )

    private val jongseongSplitForVowel: Map<Int, Pair<Int, Char>> =
        mapOf(
            1 to (0 to 'ㄱ'),
            2 to (0 to 'ㄲ'),
            3 to (1 to 'ㅅ'),
            4 to (0 to 'ㄴ'),
            5 to (4 to 'ㅈ'),
            6 to (4 to 'ㅎ'),
            7 to (0 to 'ㄷ'),
            8 to (0 to 'ㄹ'),
            9 to (8 to 'ㄱ'),
            10 to (8 to 'ㅁ'),
            11 to (8 to 'ㅂ'),
            12 to (8 to 'ㅅ'),
            13 to (8 to 'ㅌ'),
            14 to (8 to 'ㅍ'),
            15 to (8 to 'ㅎ'),
            16 to (0 to 'ㅁ'),
            17 to (0 to 'ㅂ'),
            18 to (17 to 'ㅅ'),
            19 to (0 to 'ㅅ'),
            20 to (0 to 'ㅆ'),
            21 to (0 to 'ㅇ'),
            22 to (0 to 'ㅈ'),
            23 to (0 to 'ㅊ'),
            24 to (0 to 'ㅋ'),
            25 to (0 to 'ㅌ'),
            26 to (0 to 'ㅍ'),
            27 to (0 to 'ㅎ'),
        )

    fun isHangulJamo(token: String): Boolean {
        if (token.length != 1) return false
        val ch = token[0]
        return choseongIndexOf(ch) >= 0 || jungseongIndexOf(ch) >= 0
    }

    fun inputJamo(
        buffer: String,
        state: HangulCompositionState,
        jamo: Char,
    ): Pair<String, HangulCompositionState> {
        val choIdx = choseongIndexOf(jamo)
        val jungIdx = jungseongIndexOf(jamo)
        if (choIdx < 0 && jungIdx < 0) {
            return (buffer + jamo) to HangulCompositionState()
        }
        if (!state.isComposing || buffer.isEmpty()) {
            val next =
                if (choIdx >= 0) HangulCompositionState(choseongIndex = choIdx)
                else HangulCompositionState(jungseongIndex = jungIdx)
            return (buffer + jamo) to next
        }
        return if (choIdx >= 0) {
            applyConsonant(buffer, state, jamo, choIdx)
        } else {
            applyVowel(buffer, state, jamo, jungIdx)
        }
    }

    private fun applyConsonant(
        buffer: String,
        state: HangulCompositionState,
        jamo: Char,
        choIdx: Int,
    ): Pair<String, HangulCompositionState> {
        val prefix = buffer.dropLast(1)
        val activeCho = state.choseongIndex
        val activeJung = state.jungseongIndex
        if (activeCho != null && activeJung != null) {
            if (state.jongseongIndex == 0) {
                val jongIdx = jongseongIndexOf(jamo)
                if (jongIdx > 0) {
                    val composed = composeSyllable(activeCho, activeJung, jongIdx)
                    return (prefix + composed) to state.copy(jongseongIndex = jongIdx)
                }
            } else {
                val mergedJong = compoundJongseong[state.jongseongIndex to jamo]
                if (mergedJong != null) {
                    val composed = composeSyllable(activeCho, activeJung, mergedJong)
                    return (prefix + composed) to state.copy(jongseongIndex = mergedJong)
                }
            }
        }
        return (buffer + jamo) to HangulCompositionState(choseongIndex = choIdx)
    }

    private fun applyVowel(
        buffer: String,
        state: HangulCompositionState,
        jamo: Char,
        jungIdx: Int,
    ): Pair<String, HangulCompositionState> {
        val prefix = buffer.dropLast(1)
        val activeCho = state.choseongIndex
        val activeJung = state.jungseongIndex
        if (activeCho != null && activeJung == null) {
            val composed = composeSyllable(activeCho, jungIdx, 0)
            return (prefix + composed) to
                HangulCompositionState(choseongIndex = activeCho, jungseongIndex = jungIdx)
        }
        if (activeCho == null && activeJung != null) {
            val mergedVowel = compoundVowels[activeJung to jungIdx]
            if (mergedVowel != null) {
                return (prefix + jungseongTable[mergedVowel]) to
                    HangulCompositionState(jungseongIndex = mergedVowel)
            }
            return (buffer + jamo) to HangulCompositionState(jungseongIndex = jungIdx)
        }
        if (activeCho != null && activeJung != null) {
            if (state.jongseongIndex == 0) {
                val mergedVowel = compoundVowels[activeJung to jungIdx]
                if (mergedVowel != null) {
                    val composed = composeSyllable(activeCho, mergedVowel, 0)
                    return (prefix + composed) to
                        HangulCompositionState(
                            choseongIndex = activeCho,
                            jungseongIndex = mergedVowel,
                        )
                }
                return (buffer + jamo) to HangulCompositionState(jungseongIndex = jungIdx)
            }
            val split = jongseongSplitForVowel[state.jongseongIndex]
            if (split != null) {
                val (remainJong, carryChar) = split
                val nextCho = choseongIndexOf(carryChar)
                val firstSyllable = composeSyllable(activeCho, activeJung, remainJong)
                val secondSyllable = composeSyllable(nextCho, jungIdx, 0)
                return (prefix + firstSyllable + secondSyllable) to
                    HangulCompositionState(choseongIndex = nextCho, jungseongIndex = jungIdx)
            }
        }
        return (buffer + jamo) to HangulCompositionState(jungseongIndex = jungIdx)
    }

    fun backspace(
        buffer: String,
        state: HangulCompositionState,
    ): Pair<String, HangulCompositionState> {
        val nextText =
            KeyboardBackspacePolicy.deleteBackward(
                text = buffer,
                isComposingHangulJamo = state.isComposing,
            )
        if (!state.isComposing || nextText.isEmpty()) {
            return nextText to HangulCompositionState()
        }
        val tail = nextText.last()
        return nextText to deriveActiveStateFromChar(tail)
    }

    private fun deriveActiveStateFromChar(ch: Char): HangulCompositionState {
        val cp = ch.code
        if (cp in 0xAC00..0xD7A3) {
            val offset = cp - 0xAC00
            val cho = offset / 588
            val jung = (offset % 588) / 28
            val jong = offset % 28
            return HangulCompositionState(
                choseongIndex = cho,
                jungseongIndex = jung,
                jongseongIndex = jong,
            )
        }
        val choIdx = choseongIndexOf(ch)
        if (choIdx >= 0) return HangulCompositionState(choseongIndex = choIdx)
        val jungIdx = jungseongIndexOf(ch)
        if (jungIdx >= 0) return HangulCompositionState(jungseongIndex = jungIdx)
        return HangulCompositionState()
    }

    private fun composeSyllable(cho: Int, jung: Int, jong: Int): Char =
        (0xAC00 + (cho * 21 + jung) * 28 + jong).toChar()

    private fun choseongIndexOf(ch: Char): Int = choseongTable.indexOf(ch)

    private fun jungseongIndexOf(ch: Char): Int = jungseongTable.indexOf(ch)

    private fun jongseongIndexOf(ch: Char): Int {
        for (idx in 1 until jongseongTable.size) {
            if (jongseongTable[idx] == ch) return idx
        }
        return -1
    }
}

enum class UnifiedStripMode {
    HIDDEN_BY_OS_FALLBACK,
    CANDIDATES,
    LIVE_LENS_PREVIEW,
}

/**
 * Single unified `LiveComposerLens` top strip snapshot. Enforces the strict single-strip invariant
 * (`stripCount` is `1` when active and `0` when yielded to the OS keyboard — never `>= 2`).
 */
data class UnifiedComposerStripState(
    val stripCount: Int,
    val mode: UnifiedStripMode,
    val activeLanguageCode: String,
    val languagePillLabel: String,
    val isRtl: Boolean,
    val isPracticeActive: Boolean,
    val showPhoneticHintToggle: Boolean,
    val phoneticHintsEnabled: Boolean,
    val candidates: List<String>,
    val lensPreview: LiveComposerLensPreview?,
)

data class Wave1KeyHitRect(
    val key: Wave1KeySpec,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float
        get() = right - left

    val height: Float
        get() = bottom - top

    val centerX: Float
        get() = (left + right) * 0.5f

    val centerY: Float
        get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float, horizontalBiasPx: Float = 0f): Boolean =
        x >= (left - horizontalBiasPx) && x <= (right + horizontalBiasPx) && y >= top && y <= bottom
}

object Wave1KeyboardEngine {
    const val DOUBLE_TAP_CAPS_WINDOW_MS: Long = 380L
    const val LONG_PRESS_DIACRITIC_MS: Long = 260L
    const val HOLD_BACKSPACE_INITIAL_MS: Long = 400L
    const val HOLD_BACKSPACE_REPEAT_MS: Long = 65L
    const val HOLD_BACKSPACE_WORD_ACCEL_MS: Long = 1500L
    const val DOUBLE_SPACE_PERIOD_WINDOW_MS: Long = 320L

    fun resolveActiveLanguage(
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
    ): String {
        val known = KeyboardTextNormalizer.canonicalLanguage(knownLanguage).ifEmpty { "en" }
        val target = KeyboardTextNormalizer.canonicalLanguage(targetLanguage).ifEmpty { known }
        return when (keyboardMode) {
            KeyboardMode.KNOWN -> known
            KeyboardMode.PRACTICE_NATIVE -> target
            KeyboardMode.PRACTICE_ROMANIZED ->
                if (Wave1KeyboardLayouts.isWave1Supported(known)) known else "en"
        }
    }

    fun defaultOpeningMode(knownLanguage: String, targetLanguage: String): KeyboardMode {
        val known = KeyboardTextNormalizer.canonicalLanguage(knownLanguage)
        val target = KeyboardTextNormalizer.canonicalLanguage(targetLanguage)
        return if (
            target.isNotEmpty() && target != known && Wave1KeyboardLayouts.isWave1Supported(target)
        ) {
            KeyboardMode.PRACTICE_NATIVE
        } else {
            KeyboardMode.KNOWN
        }
    }

    fun toggleShift(
        current: Wave1ShiftState,
        nowMs: Long,
        lastShiftTapMs: Long,
    ): Pair<Wave1ShiftState, Long> =
        when (current) {
            Wave1ShiftState.LOWER -> Wave1ShiftState.SHIFTED_ONCE to nowMs
            Wave1ShiftState.SHIFTED_ONCE -> {
                if (lastShiftTapMs > 0L && (nowMs - lastShiftTapMs) <= DOUBLE_TAP_CAPS_WINDOW_MS) {
                    Wave1ShiftState.CAPS_LOCK to 0L
                } else {
                    Wave1ShiftState.LOWER to 0L
                }
            }
            Wave1ShiftState.CAPS_LOCK -> Wave1ShiftState.LOWER to 0L
        }

    fun buildUnifiedStripState(
        fallbackDecision: KeyboardFallbackDecision,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        activeSpec: Wave1LayoutSpec,
        userPhoneticHintsOverride: Boolean?,
        session: MultilingualAutocorrectSession,
        lensState: LiveComposerLensState,
        lexicon: MultilingualLexicon = MultilingualLexicon.DEFAULT_SEED,
    ): UnifiedComposerStripState {
        if (fallbackDecision.route == KeyboardRoute.OS_SYSTEM_KEYBOARD) {
            return UnifiedComposerStripState(
                stripCount = 0,
                mode = UnifiedStripMode.HIDDEN_BY_OS_FALLBACK,
                activeLanguageCode = activeSpec.languageCode,
                languagePillLabel = "",
                isRtl = activeSpec.isRtl,
                isPracticeActive = false,
                showPhoneticHintToggle = false,
                phoneticHintsEnabled = false,
                candidates = emptyList(),
                lensPreview = null,
            )
        }
        val knownShort = Wave1KeyboardLayouts.specFor(knownLanguage).shortPillCode
        val targetSpec = Wave1KeyboardLayouts.specFor(targetLanguage)
        val isPractice = keyboardMode != KeyboardMode.KNOWN
        val pillLabel =
            if (
                targetSpec.languageCode == Wave1KeyboardLayouts.specFor(knownLanguage).languageCode
            ) {
                activeSpec.nativeDisplayName
            } else if (isPractice) {
                "${targetSpec.nativeDisplayName} · $knownShort"
            } else {
                "${activeSpec.nativeDisplayName} · ${targetSpec.shortPillCode}"
            }
        val hintsOn =
            Wave1KeyboardLayouts.effectivePhoneticHintsEnabled(
                activeSpec,
                userPhoneticHintsOverride,
            )

        if (lensState.lensVisible && lensState.preview != null) {
            return UnifiedComposerStripState(
                stripCount = 1,
                mode = UnifiedStripMode.LIVE_LENS_PREVIEW,
                activeLanguageCode = activeSpec.languageCode,
                languagePillLabel = pillLabel,
                isRtl = activeSpec.isRtl,
                isPracticeActive = isPractice,
                showPhoneticHintToggle = activeSpec.isNonLatinScript,
                phoneticHintsEnabled = hintsOn,
                candidates = emptyList(),
                lensPreview = lensState.preview,
            )
        }

        val candidates =
            computeInlineCandidates(
                buffer = session.buffer,
                knownLanguage = knownLanguage,
                targetLanguage = targetLanguage,
                keyboardMode = keyboardMode,
                activeSpec = activeSpec,
                targetSpec = targetSpec,
                session = session,
                lexicon = lexicon,
            )
        return UnifiedComposerStripState(
            stripCount = 1,
            mode = UnifiedStripMode.CANDIDATES,
            activeLanguageCode = activeSpec.languageCode,
            languagePillLabel = pillLabel,
            isRtl = activeSpec.isRtl,
            isPracticeActive = isPractice,
            showPhoneticHintToggle = activeSpec.isNonLatinScript,
            phoneticHintsEnabled = hintsOn,
            candidates = candidates,
            lensPreview = null,
        )
    }

    fun computeInlineCandidates(
        buffer: String,
        knownLanguage: String,
        targetLanguage: String,
        keyboardMode: KeyboardMode,
        activeSpec: Wave1LayoutSpec,
        targetSpec: Wave1LayoutSpec,
        session: MultilingualAutocorrectSession,
        lexicon: MultilingualLexicon = MultilingualLexicon.DEFAULT_SEED,
    ): List<String> {
        val trailing = extractTrailingToken(buffer)
        if (trailing.isEmpty()) {
            return activeSpec.prefixSuggestions.take(3)
        }
        val out = ArrayList<String>(4)
        fun addUnique(item: String) {
            if (item.isNotBlank() && item !in out && out.size < 3) out.add(item)
        }

        val lower = KeyboardTextNormalizer.asciiLowercase(trailing)
        targetSpec.transliterationSuggestions.forEach { (roman, targets) ->
            if (roman.startsWith(lower)) {
                targets.forEach { addUnique(it) }
            }
        }
        activeSpec.transliterationSuggestions.forEach { (roman, targets) ->
            if (roman.startsWith(lower)) {
                targets.forEach { addUnique(it) }
            }
        }

        val decision =
            MultilingualAutocorrectEngine.evaluate(
                rawToken = trailing,
                context =
                    AutocorrectContext(
                        knownLanguage = knownLanguage,
                        targetLanguage = targetLanguage,
                        keyboardMode = keyboardMode,
                        layout = activeSpec.layoutId,
                        suppressedWords = session.suppressedWords,
                        personalLexicon = session.personalLexicon,
                    ),
                lexicon = lexicon,
            )
        if (decision.committedToken != trailing) {
            addUnique(decision.committedToken)
        }
        decision.suggestions.forEach { addUnique(it) }
        addUnique(trailing)
        activeSpec.prefixSuggestions
            .filter { it.startsWith(trailing, ignoreCase = true) }
            .forEach { addUnique(it) }
        activeSpec.prefixSuggestions.forEach { addUnique(it) }
        return out.take(3)
    }

    fun layoutDeckRects(
        rows: List<List<Wave1KeySpec>>,
        deckWidthPx: Float,
        deckTopPx: Float,
        rowHeightPx: Float,
        rowGapPx: Float,
        horizontalPadPx: Float,
        keyGapPx: Float,
    ): List<Wave1KeyHitRect> {
        val rects = ArrayList<Wave1KeyHitRect>(40)
        val innerWidth = (deckWidthPx - horizontalPadPx * 2f).coerceAtLeast(1f)
        rows.forEachIndexed { rowIdx, row ->
            if (row.isEmpty()) return@forEachIndexed
            val totalWeight = row.sumOf { it.widthTenths }.coerceAtLeast(1).toFloat()
            val totalGaps = keyGapPx * (row.size - 1)
            val usableWidth = (innerWidth - totalGaps).coerceAtLeast(1f)
            val top = deckTopPx + rowIdx * (rowHeightPx + rowGapPx)
            val bottom = top + rowHeightPx
            var cursorX = horizontalPadPx
            row.forEach { key ->
                val w = usableWidth * (key.widthTenths.toFloat() / totalWeight)
                rects.add(
                    Wave1KeyHitRect(
                        key = key,
                        left = cursorX,
                        top = top,
                        right = cursorX + w,
                        bottom = bottom,
                    )
                )
                cursorX += w + keyGapPx
            }
        }
        return rects
    }

    fun resolveHitKey(
        touchX: Float,
        touchY: Float,
        rects: List<Wave1KeyHitRect>,
        shiftState: Wave1ShiftState,
        predictedNextLetters: Set<String> = emptySet(),
        bigramExpandPx: Float = 2.5f,
    ): Wave1KeyHitRect? {
        if (rects.isEmpty()) return null
        if (predictedNextLetters.isNotEmpty()) {
            val biased = rects.filter { rect ->
                rect.key.role == Wave1KeyRole.CHAR &&
                    rect.key.activeLabel(shiftState).lowercase() in predictedNextLetters &&
                    rect.contains(touchX, touchY, horizontalBiasPx = bigramExpandPx)
            }
            if (biased.size == 1) return biased[0]
        }
        rects
            .firstOrNull { it.contains(touchX, touchY) }
            ?.let {
                return it
            }
        return rects.minByOrNull { rect ->
            val dx = touchX - rect.centerX
            val dy = touchY - rect.centerY
            dx * dx + dy * dy
        }
    }

    fun resolveLongPressVariantIndex(
        anchorCenterX: Float,
        anchorCenterY: Float,
        touchX: Float,
        touchY: Float,
        variantCount: Int,
        cellWidthPx: Float,
        maxVerticalDriftPx: Float,
    ): Int? {
        if (variantCount <= 0 || cellWidthPx <= 0f) return null
        if (abs(touchY - anchorCenterY) > maxVerticalDriftPx) return null
        val stripWidth = variantCount * cellWidthPx
        val stripLeft = anchorCenterX - stripWidth * 0.5f
        val rel = ((touchX - stripLeft) / cellWidthPx).toInt()
        return rel.coerceIn(0, variantCount - 1)
    }

    fun resolveSpacebarScrubDeltaChars(
        dragDeltaXPx: Float,
        stepPx: Float = 14f,
        isRtl: Boolean = false,
    ): Int {
        if (stepPx <= 0f) return 0
        val rawSteps = (dragDeltaXPx / stepPx).toInt()
        return if (isRtl) -rawSteps else rawSteps
    }

    fun evaluateSecurityGuard(fieldContext: KeyboardFieldContext): KeyboardFallbackDecision =
        KeyboardFallbackPolicy.evaluate(fieldContext)

    private fun extractTrailingToken(buffer: String): String {
        if (buffer.isEmpty() || buffer.last().isWhitespace()) return ""
        var idx = buffer.length - 1
        while (idx >= 0 && !buffer[idx].isWhitespace()) {
            idx--
        }
        return buffer.substring(idx + 1)
    }
}
