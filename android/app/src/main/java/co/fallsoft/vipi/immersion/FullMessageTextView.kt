package co.fallsoft.vipi.immersion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.compose.ui.geometry.Rect
import androidx.core.view.ViewCompat
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.PronunciationV3Core
import java.util.Locale
import kotlin.math.ceil

/**
 * One native paragraph with inline practice ranges. Reserves the largest real source/script/reading
 * layout so gestures do not move rows.
 */
internal class FullMessageTextView(context: Context) : TextView(context) {
    private var faces = emptyList<String>()
    private var rawOriginal = ""
    private var paintedRanges = emptyList<IntRange>()
    private var paintedColor = 0
    private var paintedInk = 0
    private var paintedHighlightColors = emptyList<Pair<Int, Int>>()
    private var appliedArabicLanguage: String? = null
    private var activePaint: BackgroundColorSpan? = null
    private var activeInk: ForegroundColorSpan? = null
    private var appliedVoiceMirrorKey: Any? = null
    private var voiceMirrorActive = false
    private val voiceMirrorBoldSpans = ArrayList<StyleSpan>()
    private val voiceMirrorInkSpans = ArrayList<ForegroundColorSpan>()
    var onLayoutReady: (() -> Unit)? = null
    private val baseTextSizeSp = 18f
    private val baseLineSpacingExtraPx = 5f * resources.displayMetrics.density
    private val measurePaint = TextPaint()
    var highlightedWord: IntRange? = null
        private set

    private var activeColors: Pair<Int, Int>? = null
    var play: (() -> Unit)? = null
    val originalMessage: String
        get() = rawOriginal

    var playing = false
    var fullMode = false
    var showingNativeScript = false
    var readingUnavailable = false
        set(value) {
            if (field != value) {
                field = value
                ViewCompat.setStateDescription(
                    this,
                    if (value) context.getString(R.string.lookup_reading_unavailable) else null,
                )
            }
        }

    var reveal: (() -> Unit)? = null
    var practice: (() -> Unit)? = null
    var script: (() -> Unit)? = null
    var switchLanguage: (() -> Unit)? = null
    var onLongClick: (() -> Unit)? = null

    init {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        includeFontPadding = false
        setLineSpacing(5 * resources.displayMetrics.density, 1f)
        setPadding(0, 0, 0, 0)
        textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        setTextIsSelectable(false)
        isClickable = false
        isLongClickable = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        layoutParams =
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
    }

    private fun requestLayoutSafely() {
        if (isInLayout) post { requestLayout() } else requestLayout()
    }

    private fun resolveArabicLanguage(
        dominantLanguage: String?,
        practiceLanguage: String?,
    ): String? =
        when {
            ArabicTypography.isUrduLanguage(practiceLanguage) -> practiceLanguage
            ArabicTypography.isUrduLanguage(dominantLanguage) -> dominantLanguage
            ArabicTypography.isArabicScriptLanguage(practiceLanguage) -> practiceLanguage
            ArabicTypography.isArabicScriptLanguage(dominantLanguage) -> dominantLanguage
            else -> null
        }

    private fun applyArabicTypography(
        renderText: String,
        allFaces: List<String>,
        hasHighlights: Boolean,
        arabicLang: String?,
    ): Float {
        val anyFaceHasArabic =
            ArabicTypography.containsArabicScript(renderText) ||
                allFaces.any { ArabicTypography.containsArabicScript(it) }
        val paragraphScale =
            if (!hasHighlights) ArabicTypography.opticalFontScale(renderText, arabicLang)
            else ArabicTypography.STANDARD_SCALE
        val targetSp = baseTextSizeSp * paragraphScale
        val targetExtra =
            ArabicTypography.lineSpacingExtra(baseLineSpacingExtraPx, anyFaceHasArabic, arabicLang)
        val targetMult = ArabicTypography.lineSpacingMultiplier(anyFaceHasArabic, arabicLang)
        val targetPx =
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                targetSp,
                resources.displayMetrics,
            )
        if (
            appliedArabicLanguage != arabicLang ||
                textSize != targetPx ||
                lineSpacingExtra != targetExtra ||
                lineSpacingMultiplier != targetMult ||
                includeFontPadding != anyFaceHasArabic
        ) {
            appliedArabicLanguage = arabicLang
            setTextSize(TypedValue.COMPLEX_UNIT_SP, targetSp)
            includeFontPadding = anyFaceHasArabic
            setLineSpacing(targetExtra, targetMult)
            requestLayoutSafely()
        }
        return paragraphScale
    }

    private fun buildStyledParagraph(
        renderText: String,
        renderHighlights: List<IntRange>,
        resolvedHighlightColors: List<Pair<Int, Int>>,
        arabicLang: String?,
        paragraphScale: Float,
        suppressPlainBackgrounds: Boolean = false,
    ): SpannableString =
        SpannableString(renderText).apply {
            renderHighlights.forEachIndexed { index, range ->
                require(range.first >= 0 && range.last < length)
                val (bgColor, fgColor) = resolvedHighlightColors[index]
                if (!suppressPlainBackgrounds) {
                    setSpan(
                        BackgroundColorSpan(bgColor),
                        range.first,
                        range.last + 1,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                setSpan(
                    ForegroundColorSpan(fgColor),
                    range.first,
                    range.last + 1,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
                val pillScale =
                    ArabicTypography.opticalFontScale(
                        subSequence(range.first, range.last + 1),
                        arabicLang,
                    )
                if (pillScale > ArabicTypography.STANDARD_SCALE) {
                    setSpan(
                        RelativeSizeSpan(pillScale),
                        range.first,
                        range.last + 1,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
            if (
                renderHighlights.isNotEmpty() && paragraphScale == ArabicTypography.STANDARD_SCALE
            ) {
                for (range in ArabicTypography.arabicScriptRanges(this)) {
                    if (
                        getSpans(range.first, range.last + 1, RelativeSizeSpan::class.java)
                            .isEmpty()
                    ) {
                        val runScale =
                            ArabicTypography.opticalFontScale(
                                subSequence(range.first, range.last + 1),
                                arabicLang,
                            )
                        if (runScale > ArabicTypography.STANDARD_SCALE) {
                            setSpan(
                                RelativeSizeSpan(runScale),
                                range.first,
                                range.last + 1,
                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                            )
                        }
                    }
                }
            }
        }

    fun bind(
        displayed: String,
        original: String,
        variants: List<String>,
        color: Int,
        accessibilityContext: String? = null,
        highlights: List<IntRange> = emptyList(),
        highlightColor: Int = 0,
        spoken: IntRange? = null,
        spokenColor: Int = 0,
        spokenInk: Int = color,
        highlightInk: Int = color,
        highlightColors: List<Pair<Int, Int>>? = null,
        dominantLanguage: String? = null,
        practiceLanguage: String? = null,
    ) {
        rawOriginal = original
        val resolvedDirection =
            ImmersionBidiText.resolveBaseTextDirection(
                dominantLanguage = dominantLanguage,
                text = displayed,
                preferDominantLanguage = highlights.isNotEmpty(),
            )
        if (textDirection != resolvedDirection) {
            textDirection = resolvedDirection
            requestLayoutSafely()
            invalidate()
        }
        val isolated =
            ImmersionBidiText.isolateInsertedRanges(
                text = displayed,
                highlights = highlights,
                spoken = spoken,
                dominantLanguage = dominantLanguage,
                practiceLanguage = practiceLanguage,
            )
        val renderText = isolated.text
        val renderHighlights = isolated.highlights
        val renderSpoken = isolated.spoken
        val next = (variants + renderText).distinct()
        if (faces != next) {
            faces = next
            requestLayoutSafely()
        }
        val arabicLang = resolveArabicLanguage(dominantLanguage, practiceLanguage)
        val paragraphScale =
            applyArabicTypography(renderText, next, renderHighlights.isNotEmpty(), arabicLang)
        setTextColor(color)
        val resolvedHighlightColors =
            highlightColors?.takeIf { it.size == renderHighlights.size }
                ?: List(renderHighlights.size) { highlightColor to highlightInk }
        if (
            text.toString() != renderText ||
                paintedRanges != renderHighlights ||
                paintedColor != highlightColor ||
                paintedInk != highlightInk ||
                paintedHighlightColors != resolvedHighlightColors
        ) {
            paintedRanges = renderHighlights
            paintedColor = highlightColor
            paintedInk = highlightInk
            paintedHighlightColors = resolvedHighlightColors
            activePaint = null
            activeInk = null
            voiceMirrorBoldSpans.clear()
            voiceMirrorInkSpans.clear()
            appliedVoiceMirrorKey = null
            highlightedWord = null
            setText(
                buildStyledParagraph(
                    renderText,
                    renderHighlights,
                    resolvedHighlightColors,
                    arabicLang,
                    paragraphScale,
                    suppressPlainBackgrounds = voiceMirrorActive,
                ),
                BufferType.SPANNABLE,
            )
            requestLayoutSafely()
        }
        applySpokenHighlight(renderText, renderSpoken, spokenColor, spokenInk)
        contentDescription =
            listOfNotNull(displayed, accessibilityContext?.takeIf { it.isNotBlank() })
                .joinToString(". ")
    }

    fun bindVoiceMirrorHighlight(
        wordStatuses: List<PronunciationV3Core.WordFeedback>,
        isDark: Boolean,
    ) {
        val renderText = text?.toString().orEmpty()
        val hasVoiceMirror = wordStatuses.isNotEmpty()
        if (voiceMirrorActive != hasVoiceMirror) {
            voiceMirrorActive = hasVoiceMirror
            val styled = text as? Spannable
            if (styled != null) {
                styled
                    .getSpans(0, styled.length, BackgroundColorSpan::class.java)
                    .filter { it !== activePaint }
                    .forEach { styled.removeSpan(it) }
                if (!hasVoiceMirror) {
                    paintedRanges.forEachIndexed { index, range ->
                        if (range.first >= 0 && range.last < styled.length) {
                            val bg = paintedHighlightColors.getOrNull(index)?.first ?: paintedColor
                            styled.setSpan(
                                BackgroundColorSpan(bg),
                                range.first,
                                range.last + 1,
                                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                            )
                        }
                    }
                }
            }
        }
        applyVoiceMirrorTextSpans(
            renderText = renderText,
            wordStatuses = wordStatuses,
            isDark = isDark,
            key = if (hasVoiceMirror) Triple(renderText, wordStatuses, isDark) else null,
        )
    }

    private fun applyVoiceMirrorTextSpans(
        renderText: String,
        wordStatuses: List<PronunciationV3Core.WordFeedback>,
        isDark: Boolean,
        key: Any?,
    ) {
        if (appliedVoiceMirrorKey == key) return
        val styled = text as? Spannable ?: return
        voiceMirrorBoldSpans.forEach { styled.removeSpan(it) }
        voiceMirrorInkSpans.forEach { styled.removeSpan(it) }
        voiceMirrorBoldSpans.clear()
        voiceMirrorInkSpans.clear()
        appliedVoiceMirrorKey = key
        if (wordStatuses.isEmpty()) {
            invalidate()
            return
        }
        val mapped = mapWordStatusesToDisplayed(renderText, wordStatuses)
        val polishInk =
            HandmadeHighlighterColors.inkArgb(HighlighterKind.POLISH, isDark, currentTextColor)
        for (span in mapped) {
            if (span.kind != HighlighterKind.POLISH) continue
            val start = span.charRange.first.coerceIn(0, styled.length)
            val end = (span.charRange.last + 1).coerceIn(start, styled.length)
            if (start >= end) continue
            StyleSpan(Typeface.BOLD).also {
                styled.setSpan(it, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                voiceMirrorBoldSpans.add(it)
            }
            ForegroundColorSpan(polishInk).also {
                styled.setSpan(it, start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                voiceMirrorInkSpans.add(it)
            }
        }
        invalidate()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        onLayoutReady?.invoke()
    }

    /**
     * Computes exact line-relative bounding runs for handmade Voice Practice brush strokes.
     * Contiguous `CLEAR` words on the same line merge into one fluid hand-swiped sage stroke; every
     * `POLISH` focus word keeps its own distinct tilted goldenrod/amber chisel stroke.
     */
    fun computeVoiceMirrorRuns(
        wordStatuses: List<PronunciationV3Core.WordFeedback>
    ): List<InlineHighlighterRun> {
        val currentLayout = layout ?: return emptyList()
        val rendered = text?.toString().orEmpty()
        if (rendered.isEmpty() || wordStatuses.isEmpty()) return emptyList()
        val mapped = mapWordStatusesToDisplayed(rendered, wordStatuses)
        if (mapped.isEmpty()) return emptyList()

        val offsetX = (totalPaddingLeft - scrollX).toFloat()
        val offsetY = (totalPaddingTop - scrollY).toFloat()
        val maxGapPx = 14f * resources.displayMetrics.density
        val path = Path()
        val rect = RectF()

        data class LinePiece(
            val line: Int,
            val rect: Rect,
            val seed: Int,
            val kind: HighlighterKind,
        )

        val pieces = ArrayList<LinePiece>()
        for (span in mapped) {
            val start = span.charRange.first.coerceIn(0, rendered.length)
            val end = (span.charRange.last + 1).coerceIn(start, rendered.length)
            if (start >= end) continue
            val startLine = currentLayout.getLineForOffset(start)
            val endLine = currentLayout.getLineForOffset((end - 1).coerceAtLeast(start))
            for (line in startLine..endLine) {
                val subStart = maxOf(start, currentLayout.getLineStart(line))
                val subEnd = minOf(end, currentLayout.getLineEnd(line))
                if (subStart >= subEnd) continue
                path.reset()
                currentLayout.getSelectionPath(subStart, subEnd, path)
                path.computeBounds(rect, true)
                if (!rect.isEmpty && rect.width() > 1f) {
                    val lineBaseline = currentLayout.getLineBaseline(line).toFloat()
                    val ascent = currentLayout.getLineAscent(line).toFloat()
                    val descent = currentLayout.getLineDescent(line).toFloat()
                    val glyphTop = (lineBaseline + ascent * 0.88f).coerceAtLeast(rect.top)
                    val glyphBottom = (lineBaseline + descent * 0.72f).coerceAtMost(rect.bottom)
                    val finalTop = if (glyphBottom > glyphTop + 4f) glyphTop else rect.top
                    val finalBottom = if (glyphBottom > glyphTop + 4f) glyphBottom else rect.bottom
                    pieces.add(
                        LinePiece(
                            line = line,
                            rect =
                                Rect(
                                    left = rect.left + offsetX,
                                    top = finalTop + offsetY,
                                    right = rect.right + offsetX,
                                    bottom = finalBottom + offsetY,
                                ),
                            seed = span.seed + line * 17,
                            kind = span.kind,
                        )
                    )
                }
            }
        }

        val merged = ArrayList<InlineHighlighterRun>(pieces.size)
        var lastMergedLine = -1
        for (piece in pieces) {
            val prev = merged.lastOrNull()
            if (
                prev != null &&
                    piece.kind == HighlighterKind.CLEAR &&
                    prev.kind == HighlighterKind.CLEAR &&
                    lastMergedLine == piece.line &&
                    piece.rect.left - prev.rect.right <= maxGapPx &&
                    piece.rect.left >= prev.rect.left - maxGapPx
            ) {
                merged[merged.lastIndex] =
                    prev.copy(
                        rect =
                            Rect(
                                left = minOf(prev.rect.left, piece.rect.left),
                                top = minOf(prev.rect.top, piece.rect.top),
                                right = maxOf(prev.rect.right, piece.rect.right),
                                bottom = maxOf(prev.rect.bottom, piece.rect.bottom),
                            )
                    )
            } else {
                merged.add(InlineHighlighterRun(piece.rect, piece.seed, piece.kind))
                lastMergedLine = piece.line
            }
        }
        return merged
    }

    private fun applySpokenHighlight(
        renderText: String,
        renderSpoken: IntRange?,
        spokenColor: Int,
        spokenInk: Int,
    ) {
        val visible = renderSpoken?.takeIf {
            !it.isEmpty() && it.first >= 0 && it.last < renderText.length
        }
        if (visible == highlightedWord && activeColors == (spokenColor to spokenInk)) return
        val styled = text as? Spannable
        activePaint?.let { styled?.removeSpan(it) }
        activeInk?.let { styled?.removeSpan(it) }
        highlightedWord = visible
        activeColors = spokenColor to spokenInk
        if (visible != null && styled != null) {
            activePaint =
                BackgroundColorSpan(spokenColor).also {
                    styled.setSpan(
                        it,
                        visible.first,
                        visible.last + 1,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            activeInk =
                ForegroundColorSpan(spokenInk).also {
                    styled.setSpan(
                        it,
                        visible.first,
                        visible.last + 1,
                        Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
        }
        invalidate()
    }

    // The enclosing Compose surface owns all pointer arbitration, including
    // blank background. Native accessibility actions remain available.
    override fun onTouchEvent(event: MotionEvent): Boolean = false

    private fun preparedFaceForMeasure(value: String): CharSequence {
        if (!ArabicTypography.containsArabicScript(value)) return value
        val runs = ArabicTypography.arabicScriptRanges(value)
        if (runs.isEmpty()) return value
        val scale = ArabicTypography.opticalFontScale(value, appliedArabicLanguage)
        return SpannableString(value).apply {
            for (range in runs) {
                setSpan(
                    RelativeSizeSpan(scale),
                    range.first,
                    range.last + 1,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available =
            (View.MeasureSpec.getSize(widthMeasureSpec) - totalPaddingLeft - totalPaddingRight)
                .coerceAtLeast(1)
        val basePx =
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_SP,
                baseTextSizeSp,
                resources.displayMetrics,
            )
        measurePaint.set(paint)
        measurePaint.textSize = basePx
        val preparedFaces = faces.map(::preparedFaceForMeasure)
        val desired =
            ceil(
                    preparedFaces.maxOfOrNull {
                        Layout.getDesiredWidth(it, measurePaint).toDouble()
                    } ?: 1.0
                )
                .toInt()
                .coerceAtLeast(1)
        val width =
            if (View.MeasureSpec.getMode(widthMeasureSpec) == View.MeasureSpec.EXACTLY) available
            else minOf(available, desired)
        super.onMeasure(
            View.MeasureSpec.makeMeasureSpec(
                width + totalPaddingLeft + totalPaddingRight,
                View.MeasureSpec.EXACTLY,
            ),
            heightMeasureSpec,
        )
        val contentWidth = (measuredWidth - totalPaddingLeft - totalPaddingRight).coerceAtLeast(1)
        val maximum =
            preparedFaces.maxOfOrNull { value ->
                StaticLayout.Builder.obtain(value, 0, value.length, measurePaint, contentWidth)
                    .setTextDirection(
                        when (textDirection) {
                            View.TEXT_DIRECTION_LTR -> TextDirectionHeuristics.LTR
                            View.TEXT_DIRECTION_RTL -> TextDirectionHeuristics.RTL
                            else -> TextDirectionHeuristics.FIRSTSTRONG_LTR
                        }
                    )
                    .setIncludePad(includeFontPadding)
                    .setLineSpacing(lineSpacingExtra, lineSpacingMultiplier)
                    .setUseLineSpacingFromFallbacks(isFallbackLineSpacing)
                    .setBreakStrategy(breakStrategy)
                    .setHyphenationFrequency(hyphenationFrequency)
                    .build()
                    .height
            } ?: measuredHeight
        setMeasuredDimension(
            measuredWidth,
            maxOf(measuredHeight, maximum + totalPaddingTop + totalPaddingBottom),
        )
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (info.contentDescription == null) info.contentDescription = contentDescription
        info.isClickable = play != null
        val longClickSpec = FullMessageTextAccessibility.longClickSpec(onLongClick)
        info.isLongClickable = longClickSpec.isLongClickable
        if (play != null)
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(
                    AccessibilityNodeInfo.ACTION_CLICK,
                    context.getString(
                        if (playing) R.string.action_stop
                        else if (fullMode) R.string.lookup_play_message
                        else R.string.full_translation_play
                    ),
                )
            )
        if (longClickSpec.exposeLongClickAction)
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(
                    AccessibilityNodeInfo.ACTION_LONG_CLICK,
                    context.getString(R.string.message_actions),
                )
            )
        info.addAction(
            AccessibilityNodeInfo.AccessibilityAction(
                REVEAL,
                context.getString(R.string.full_translation_meaning),
            )
        )
        info.addAction(
            AccessibilityNodeInfo.AccessibilityAction(
                PRACTICE,
                context.getString(
                    if (fullMode) R.string.full_message_show_translation
                    else R.string.full_translation_practice
                ),
            )
        )
        if (script != null)
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(
                    SCRIPT,
                    context.getString(
                        if (showingNativeScript) R.string.full_translation_reading
                        else R.string.full_translation_script
                    ),
                )
            )
        else if (switchLanguage != null)
            info.addAction(
                AccessibilityNodeInfo.AccessibilityAction(
                    LANGUAGE,
                    context.getString(R.string.full_translation_switch_language),
                )
            )
        info.addAction(
            AccessibilityNodeInfo.AccessibilityAction(
                AccessibilityNodeInfo.ACTION_COPY,
                context.getString(R.string.full_translation_copy_original),
            )
        )
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        when (action) {
            AccessibilityNodeInfo.ACTION_CLICK -> {
                val callback = play ?: return false
                callback()
                return true
            }
            AccessibilityNodeInfo.ACTION_LONG_CLICK ->
                return FullMessageTextAccessibility.handleLongClick(onLongClick)
            REVEAL -> {
                reveal?.invoke()
                return true
            }
            PRACTICE -> {
                practice?.invoke()
                return true
            }
            SCRIPT -> {
                val callback = script ?: return false
                callback()
                return true
            }
            LANGUAGE -> {
                val callback = switchLanguage ?: return false
                callback()
                return true
            }
            AccessibilityNodeInfo.ACTION_COPY -> {
                context
                    .getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("", rawOriginal))
                return true
            }
        }
        return super.performAccessibilityAction(action, arguments)
    }

    /**
     * Maps a window-space tap ([windowX], [windowY]) to the index inside [paintedRanges]
     * (highlighted Shallow immersion words) if the tap landed on a highlighted word, or `-1` when
     * tapping non-highlighted text or bubble margins.
     */
    fun highlightedWordIndexAtWindow(windowX: Float, windowY: Float): Int {
        val currentLayout = layout ?: return -1
        if (paintedRanges.isEmpty()) return -1
        val textLength = text?.length ?: 0
        if (textLength == 0) return -1
        val loc = IntArray(2)
        getLocationInWindow(loc)
        val localX = windowX - loc[0] - totalPaddingLeft + scrollX
        val localY = windowY - loc[1] - totalPaddingTop + scrollY
        if (localY < -tapSlopPx || localY > currentLayout.height + tapSlopPx) return -1

        val path = Path()
        val rect = RectF()
        val wordBoxes = ArrayList<ShallowWordHitTester.WordHitBox>(paintedRanges.size)
        for ((index, range) in paintedRanges.withIndex()) {
            val start = range.first.coerceIn(0, textLength)
            val end = (range.last + 1).coerceIn(start, textLength)
            if (start >= end) continue
            val startLine = currentLayout.getLineForOffset(start)
            val endLine = currentLayout.getLineForOffset((end - 1).coerceAtLeast(start))
            for (line in startLine..endLine) {
                val subStart = maxOf(start, currentLayout.getLineStart(line))
                val subEnd = minOf(end, currentLayout.getLineEnd(line))
                if (subStart >= subEnd) continue
                path.reset()
                currentLayout.getSelectionPath(subStart, subEnd, path)
                path.computeBounds(rect, true)
                if (!rect.isEmpty) {
                    wordBoxes.add(
                        ShallowWordHitTester.WordHitBox(
                            wordIndex = index,
                            left = rect.left,
                            top = rect.top,
                            right = rect.right,
                            bottom = rect.bottom,
                        )
                    )
                }
            }
        }
        return ShallowWordHitTester.hitTest(localX, localY, wordBoxes, tapSlopPx)
    }

    private val tapSlopPx: Float
        get() = 4f * resources.displayMetrics.density

    companion object {
        private const val REVEAL = 0x02010001
        private const val PRACTICE = 0x02010002
        private const val SCRIPT = 0x02010003
        private const val LANGUAGE = 0x02010004
    }
}

/**
 * Pure accessibility action policy for [FullMessageTextView] so long-click exposure and dispatch
 * stay JVM-testable without overriding Compose touch arbitration (`onTouchEvent == false`).
 */
internal data class FullMessageLongClickSpec(
    val isLongClickable: Boolean,
    val exposeLongClickAction: Boolean,
)

internal object FullMessageTextAccessibility {
    fun longClickSpec(onLongClick: (() -> Unit)?): FullMessageLongClickSpec =
        FullMessageLongClickSpec(
            isLongClickable = onLongClick != null,
            exposeLongClickAction = onLongClick != null,
        )

    fun handleLongClick(onLongClick: (() -> Unit)?): Boolean {
        val callback = onLongClick ?: return false
        callback()
        return true
    }
}

/** Pure geometry hit-tester for multi-word Shallow immersion bubbles (JVM + device testable). */
internal object ShallowWordHitTester {
    data class WordHitBox(
        val wordIndex: Int,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    )

    fun hitTest(x: Float, y: Float, boxes: List<WordHitBox>, slopPx: Float): Int {
        if (boxes.isEmpty()) return -1
        for (box in boxes) {
            if (x in box.left..box.right && y in box.top..box.bottom) {
                return box.wordIndex
            }
        }
        if (slopPx <= 0f) return -1
        var bestIndex = -1
        var bestDistSq = Float.POSITIVE_INFINITY
        for (box in boxes) {
            if (
                x >= box.left - slopPx &&
                    x <= box.right + slopPx &&
                    y >= box.top - slopPx &&
                    y <= box.bottom + slopPx
            ) {
                val cx = (box.left + box.right) * 0.5f
                val cy = (box.top + box.bottom) * 0.5f
                val dx = x - cx
                val dy = y - cy
                val distSq = dx * dx + dy * dy
                if (distSq < bestDistSq) {
                    bestDistSq = distSq
                    bestIndex = box.wordIndex
                }
            }
        }
        return bestIndex
    }
}

/**
 * Pure Bidi isolate & base-direction helpers for Shallow immersion paragraphs (E-P1-4). Wraps
 * inserted cross-direction practice words in Unicode FSI (`\u2068`) / PDI (`\u2069`) isolates and
 * derives base paragraph direction from the dominant source language so RTL practice words cannot
 * flip an LTR sentence (and vice versa).
 */
internal object ImmersionBidiText {
    const val FSI: Char = '\u2068'
    const val PDI: Char = '\u2069'

    private val RTL_LANGUAGES =
        setOf("ar", "he", "iw", "fa", "ur", "ps", "yi", "sd", "ug", "dv", "ku", "ckb")

    data class IsolatedText(
        val text: String,
        val highlights: List<IntRange>,
        val spoken: IntRange?,
    )

    fun isRtlLanguage(code: String?): Boolean {
        val primary =
            code
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?.substringBefore('-')
                ?.substringBefore('_')
                .orEmpty()
        return primary in RTL_LANGUAGES
    }

    fun containsRtlScript(text: CharSequence): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val dir = Character.getDirectionality(cp)
            if (
                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                    dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC ||
                    dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING ||
                    dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE ||
                    dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ISOLATE
            ) {
                return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    fun containsLtrScript(text: CharSequence): Boolean {
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (Character.getDirectionality(cp) == Character.DIRECTIONALITY_LEFT_TO_RIGHT) {
                return true
            }
            i += Character.charCount(cp)
        }
        return false
    }

    fun resolveBaseTextDirection(
        dominantLanguage: String?,
        text: CharSequence? = null,
        preferDominantLanguage: Boolean = false,
    ): Int {
        if (preferDominantLanguage && !dominantLanguage.isNullOrBlank()) {
            return if (isRtlLanguage(dominantLanguage)) View.TEXT_DIRECTION_RTL
            else View.TEXT_DIRECTION_LTR
        }
        if (!text.isNullOrEmpty()) {
            val hasRtl = containsRtlScript(text)
            val hasLtr = containsLtrScript(text)
            if (hasLtr && !hasRtl) return View.TEXT_DIRECTION_LTR
            if (hasRtl && !hasLtr) return View.TEXT_DIRECTION_RTL
        }
        if (dominantLanguage.isNullOrBlank()) return View.TEXT_DIRECTION_FIRST_STRONG
        return if (isRtlLanguage(dominantLanguage)) View.TEXT_DIRECTION_RTL
        else View.TEXT_DIRECTION_LTR
    }

    fun isolateInsertedRanges(
        text: String,
        highlights: List<IntRange>,
        spoken: IntRange?,
        dominantLanguage: String?,
        practiceLanguage: String?,
    ): IsolatedText {
        if (highlights.isEmpty()) return IsolatedText(text, highlights, spoken)
        val needsIsolation =
            isRtlLanguage(dominantLanguage) ||
                isRtlLanguage(practiceLanguage) ||
                containsRtlScript(text)
        if (!needsIsolation) return IsolatedText(text, highlights, spoken)

        // Validate sorted non-overlapping ranges within bounds before wrapping.
        var prevEnd = -1
        for (range in highlights) {
            if (range.isEmpty() || range.first <= prevEnd || range.last >= text.length) {
                return IsolatedText(text, highlights, spoken)
            }
            prevEnd = range.last
        }

        val out = StringBuilder(text.length + highlights.size * 2)
        val indexMap = IntArray(text.length + 1)
        var cursor = 0
        val mappedHighlights = ArrayList<IntRange>(highlights.size)
        for (range in highlights) {
            while (cursor < range.first) {
                indexMap[cursor] = out.length
                out.append(text[cursor])
                cursor++
            }
            out.append(FSI)
            val mappedStart = out.length
            while (cursor <= range.last) {
                indexMap[cursor] = out.length
                out.append(text[cursor])
                cursor++
            }
            val mappedEnd = out.length - 1
            out.append(PDI)
            mappedHighlights.add(mappedStart..mappedEnd)
        }
        while (cursor < text.length) {
            indexMap[cursor] = out.length
            out.append(text[cursor])
            cursor++
        }
        indexMap[text.length] = out.length

        val mappedSpoken =
            spoken
                ?.takeIf { !it.isEmpty() && it.first >= 0 && it.last < text.length }
                ?.let {
                    indexMap[it.first]..indexMap[it.last]
                }
        return IsolatedText(out.toString(), mappedHighlights, mappedSpoken)
    }
}
