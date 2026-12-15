package co.fallsoft.vipi.immersion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.StaticLayout
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.core.view.ViewCompat
import co.fallsoft.vipi.R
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
    private var activePaint: BackgroundColorSpan? = null
    private var activeInk: ForegroundColorSpan? = null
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
    ) {
        rawOriginal = original
        val next = variants.distinct()
        if (faces != next) {
            faces = next
            requestLayout()
        }
        setTextColor(color)
        val resolvedHighlightColors =
            highlightColors?.takeIf { it.size == highlights.size }
                ?: List(highlights.size) { highlightColor to highlightInk }
        if (
            text.toString() != displayed ||
                paintedRanges != highlights ||
                paintedColor != highlightColor ||
                paintedInk != highlightInk ||
                paintedHighlightColors != resolvedHighlightColors
        ) {
            paintedRanges = highlights
            paintedColor = highlightColor
            paintedInk = highlightInk
            paintedHighlightColors = resolvedHighlightColors
            activePaint = null
            activeInk = null
            highlightedWord = null
            setText(
                SpannableString(displayed).apply {
                    highlights.forEachIndexed { index, range ->
                        require(range.first >= 0 && range.last < length)
                        val (bgColor, fgColor) = resolvedHighlightColors[index]
                        setSpan(
                            BackgroundColorSpan(bgColor),
                            range.first,
                            range.last + 1,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                        setSpan(
                            ForegroundColorSpan(fgColor),
                            range.first,
                            range.last + 1,
                            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                        )
                    }
                },
                BufferType.SPANNABLE,
            )
            requestLayout()
        }
        val visible = spoken?.takeIf {
            !it.isEmpty() && it.first >= 0 && it.last < displayed.length
        }
        if (visible != highlightedWord || activeColors != (spokenColor to spokenInk)) {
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
        contentDescription =
            listOfNotNull(displayed, accessibilityContext?.takeIf { it.isNotBlank() })
                .joinToString(". ")
    }

    // The enclosing Compose surface owns all pointer arbitration, including
    // blank background. Native accessibility actions remain available.
    override fun onTouchEvent(event: MotionEvent): Boolean = false

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val available =
            (View.MeasureSpec.getSize(widthMeasureSpec) - totalPaddingLeft - totalPaddingRight)
                .coerceAtLeast(1)
        val desired =
            ceil(faces.maxOfOrNull { Layout.getDesiredWidth(it, paint).toDouble() } ?: 1.0)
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
            faces.maxOfOrNull { value ->
                StaticLayout.Builder.obtain(value, 0, value.length, paint, contentWidth)
                    .setIncludePad(false)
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
