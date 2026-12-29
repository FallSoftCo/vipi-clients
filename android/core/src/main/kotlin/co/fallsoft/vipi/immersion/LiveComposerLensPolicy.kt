package co.fallsoft.vipi.immersion

/**
 * Pure state machine and eligibility policy for the single-surface live composer translation lens.
 * Keeps active editing untouched and reveals an in-place translated preview only after an idle
 * pause with a collapsed end-of-draft caret.
 */
enum class LiveComposerLensPhase {
    EDITING,
    LENS_VISIBLE,
}

/** Immutable display and playback payload for a resolved live composer lens preview. */
data class LiveComposerLensPreview(
    val sourceText: String,
    val displayText: String,
    val spokenText: String,
    val spokenLanguage: String,
    val isReverseMeaning: Boolean = false,
    val targetHighlights: List<IntRange> = emptyList(),
    val dominantLanguage: String? = null,
)

/**
 * Pure state machine snapshot governing transitions between native editing and live lens display.
 */
data class LiveComposerLensState(
    val text: String = "",
    val selectionCollapsed: Boolean = true,
    val cursorAtEnd: Boolean = true,
    val revealedDraftText: String? = null,
    val pairReady: Boolean = false,
    val preview: LiveComposerLensPreview? = null,
) {
    val canEnterLens: Boolean
        get() =
            LiveComposerLensPolicy.canEnterLens(
                text = text,
                selectionCollapsed = selectionCollapsed,
                cursorAtEnd = cursorAtEnd,
                revealedDraftText = revealedDraftText,
                pairReady = pairReady,
            )

    val lensVisible: Boolean
        get() =
            canEnterLens &&
                preview != null &&
                preview.sourceText == text &&
                LiveComposerLensPolicy.shouldDisplayPreview(text, preview.displayText)

    val phase: LiveComposerLensPhase
        get() =
            if (lensVisible) LiveComposerLensPhase.LENS_VISIBLE else LiveComposerLensPhase.EDITING

    fun onEditorChanged(
        nextText: String,
        selectionCollapsed: Boolean,
        cursorAtEnd: Boolean,
    ): LiveComposerLensState {
        val textChanged = nextText != text
        val nextRevealed = if (textChanged) null else revealedDraftText
        val nextCanEnter =
            LiveComposerLensPolicy.canEnterLens(
                text = nextText,
                selectionCollapsed = selectionCollapsed,
                cursorAtEnd = cursorAtEnd,
                revealedDraftText = nextRevealed,
                pairReady = pairReady,
            )
        return copy(
            text = nextText,
            selectionCollapsed = selectionCollapsed,
            cursorAtEnd = cursorAtEnd,
            revealedDraftText = nextRevealed,
            preview = if (!textChanged && nextCanEnter) preview else null,
        )
    }

    fun onTapToReveal(): LiveComposerLensState = copy(revealedDraftText = text, preview = null)

    fun onPairReadyChanged(ready: Boolean): LiveComposerLensState =
        copy(pairReady = ready, preview = if (ready) preview else null)

    fun onContextInvalidated(): LiveComposerLensState = copy(preview = null)

    fun onPreviewResolved(candidate: LiveComposerLensPreview?): LiveComposerLensState {
        if (candidate == null || candidate.sourceText != text || !canEnterLens) {
            return copy(preview = null)
        }
        if (!LiveComposerLensPolicy.shouldDisplayPreview(text, candidate.displayText)) {
            return copy(preview = null)
        }
        return copy(preview = candidate)
    }
}

object LiveComposerLensPolicy {
    const val IDLE_DELAY_MS: Long = 600L
    const val MIN_NON_WHITESPACE_CHARS: Int = 2

    enum class LensDirection(val wire: String) {
        FORWARD_TO_TARGET("forward_to_target"),
        BACK_TRANSLATION_MIRROR("back_translation_mirror"),
        DISABLED("disabled"),
    }

    fun resolveLensDirection(
        draftLanguage: String?,
        knownLanguage: String,
        targetLanguage: String,
    ): LensDirection {
        val known = canonicalLanguageTag(knownLanguage)
        val target = canonicalLanguageTag(targetLanguage)
        if (known.isEmpty() || target.isEmpty() || known == target) {
            return LensDirection.DISABLED
        }
        val draft = draftLanguage?.let(::canonicalLanguageTag)
        return if (draft == target) LensDirection.BACK_TRANSLATION_MIRROR
        else LensDirection.FORWARD_TO_TARGET
    }

    fun shouldPinVoiceTeleprompter(
        lensVisible: Boolean,
        holdingVoiceCapture: Boolean,
        direction: LensDirection,
    ): Boolean = lensVisible && holdingVoiceCapture && direction != LensDirection.DISABLED

    fun canEnterLens(
        text: String,
        selectionCollapsed: Boolean,
        cursorAtEnd: Boolean,
        revealedDraftText: String?,
        pairReady: Boolean,
    ): Boolean {
        if (!pairReady || !selectionCollapsed || !cursorAtEnd) return false
        if (revealedDraftText == text) return false
        if (text.trim().length < MIN_NON_WHITESPACE_CHARS) return false
        var nonWhitespace = 0
        for (i in 0 until text.length) {
            if (!text[i].isWhitespace()) {
                nonWhitespace++
                if (nonWhitespace >= MIN_NON_WHITESPACE_CHARS) return true
            }
        }
        return false
    }

    fun shouldDisplayPreview(originalText: String, translatedText: String): Boolean {
        val trimmedOut = translatedText.trim()
        if (trimmedOut.isEmpty()) return false
        return !trimmedOut.equals(originalText.trim(), ignoreCase = true)
    }
}
