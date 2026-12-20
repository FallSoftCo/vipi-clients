package co.fallsoft.vipi.immersion

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * Shared optical font scaling and vertical diacritic headroom for Arabic-script languages (`ar`,
 * `fa`, `ur`, `ug`). Arabic script renders ~20–25% smaller than Latin at the same nominal `sp`
 * size, so scaling strictly Arabic-script text keeps Latin reading guides crisp while eliminating
 * clipped harakat (`ً ٌ ٍ َ ُ ِ ّ ْ`), dots, and Urdu Nastaliq descenders.
 */
internal object ArabicTypography {
    const val STANDARD_SCALE = 1.0f
    const val ARABIC_OPTICAL_SCALE = 1.25f
    const val URDU_OPTICAL_SCALE = 1.28f

    const val ARABIC_LINE_SPACING_MULTIPLIER = 1.08f
    const val URDU_LINE_SPACING_MULTIPLIER = 1.18f

    const val ARABIC_LINE_EXTRA_SCALE = 1.35f
    const val URDU_LINE_EXTRA_SCALE = 1.65f

    private val ARABIC_SCRIPT_LANGUAGES = setOf("ar", "fa", "ur", "ug")

    fun primaryLanguage(code: String?): String =
        code?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.substringBefore('_').orEmpty()

    fun isArabicScriptLanguage(language: String?): Boolean =
        primaryLanguage(language) in ARABIC_SCRIPT_LANGUAGES

    fun isUrduLanguage(language: String?): Boolean = primaryLanguage(language) == "ur"

    fun isArabicScriptCodePoint(cp: Int): Boolean =
        cp in 0x0600..0x06FF ||
            cp in 0x0750..0x077F ||
            cp in 0x08A0..0x08FF ||
            cp in 0xFB50..0xFDFF ||
            cp in 0xFE70..0xFEFF

    fun containsArabicScript(text: CharSequence?): Boolean {
        if (text.isNullOrEmpty()) return false
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            if (isArabicScriptCodePoint(cp)) return true
            i += Character.charCount(cp)
        }
        return false
    }

    /**
     * Optical scale factor for [text]. Always returns `1.0f` when [text] contains no Arabic-script
     * code points so romanized reading guides and Latin text remain at standard size.
     */
    fun opticalFontScale(text: CharSequence?, language: String? = null): Float {
        if (!containsArabicScript(text)) return STANDARD_SCALE
        return if (isUrduLanguage(language)) URDU_OPTICAL_SCALE else ARABIC_OPTICAL_SCALE
    }

    /**
     * Returns the maximum optical scale across [texts] for reserved-height measurement so switching
     * between Latin meaning/reading guide and Arabic native script never shifts layout.
     */
    fun maxOpticalFontScale(texts: Iterable<CharSequence?>, language: String? = null): Float {
        var maxScale = STANDARD_SCALE
        for (value in texts) {
            val scale = opticalFontScale(value, language)
            if (scale > maxScale) maxScale = scale
        }
        return maxScale
    }

    fun lineSpacingMultiplier(
        hasArabic: Boolean,
        language: String? = null,
    ): Float {
        if (!hasArabic) return 1.0f
        return if (isUrduLanguage(language)) URDU_LINE_SPACING_MULTIPLIER
        else ARABIC_LINE_SPACING_MULTIPLIER
    }

    fun lineSpacingExtra(
        baseExtraPx: Float,
        hasArabic: Boolean,
        language: String? = null,
    ): Float {
        if (!hasArabic) return baseExtraPx
        return if (isUrduLanguage(language)) baseExtraPx * URDU_LINE_EXTRA_SCALE
        else baseExtraPx * ARABIC_LINE_EXTRA_SCALE
    }

    /**
     * Finds contiguous UTF-16 inclusive ranges containing Arabic-script characters (including
     * combining marks/harakat in `U+0600..U+06FF` and tatweel/punctuation within the run).
     */
    fun arabicScriptRanges(text: CharSequence): List<IntRange> {
        if (text.isEmpty()) return emptyList()
        val ranges = ArrayList<IntRange>()
        var start = -1
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val charCount = Character.charCount(cp)
            if (isArabicScriptCodePoint(cp)) {
                if (start == -1) start = i
            } else if (start != -1) {
                ranges.add(start until i)
                start = -1
            }
            i += charCount
        }
        if (start != -1) {
            ranges.add(start until text.length)
        }
        return ranges
    }

    /**
     * Scales a Compose [TextStyle] proportionally in `sp`/`em` units so OS font scaling continues
     * to apply cleanly, expanding `lineHeight` to prevent harakat and Urdu descender clipping.
     */
    fun scaledTextStyle(
        base: TextStyle,
        text: CharSequence?,
        language: String? = null,
    ): TextStyle {
        val scale = opticalFontScale(text, language)
        if (scale == STANDARD_SCALE) return base
        val lineFactor = if (isUrduLanguage(language)) 1.38f else 1.24f
        val nextFontSize =
            if (base.fontSize.isSpecified) base.fontSize * scale else TextUnit.Unspecified
        val nextLineHeight =
            when {
                base.lineHeight.isSpecified -> base.lineHeight * maxOf(scale, lineFactor)
                base.fontSize.isSpecified -> (base.fontSize.value * scale * lineFactor).sp
                else -> TextUnit.Unspecified
            }
        return base.copy(fontSize = nextFontSize, lineHeight = nextLineHeight)
    }

    /**
     * Scales a Compose [TextStyle] when the text is mostly Latin but includes inline Arabic-script
     * words (Shallow mode / composer preview), adding vertical headroom without resizing Latin
     * text.
     */
    fun inlineHeadroomStyle(
        base: TextStyle,
        text: CharSequence?,
        language: String? = null,
    ): TextStyle {
        if (!containsArabicScript(text)) return base
        val lineFactor = if (isUrduLanguage(language)) 1.40f else 1.26f
        val nextLineHeight =
            when {
                base.lineHeight.isSpecified -> base.lineHeight * lineFactor
                base.fontSize.isSpecified -> (base.fontSize.value * lineFactor).sp
                else -> TextUnit.Unspecified
            }
        return base.copy(lineHeight = nextLineHeight)
    }
}
