package co.fallsoft.vipi.immersion

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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

    companion object {
        private const val REVEAL = 0x02010001
        private const val PRACTICE = 0x02010002
        private const val SCRIPT = 0x02010003
        private const val LANGUAGE = 0x02010004
    }
}
