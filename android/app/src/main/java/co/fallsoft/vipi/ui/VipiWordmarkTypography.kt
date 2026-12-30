package co.fallsoft.vipi.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R

/**
 * Hand-brushed calligraphic wordmark typeface (`Kaushan Script`, SIL OFL 1.1) paired with Vipi's
 * plum / guava-rose / warm-cream brand artwork (`vipi_mark_day` / `vipi_mark_night`).
 */
internal val VipiWordmarkFontFamily: FontFamily =
    FontFamily(Font(R.font.vipi_wordmark, FontWeight.Normal))

/** Primary wordmark ink matching `vipi_mark_day.png` (`#45233F`) and `vipi_mark_night.png`. */
internal object VipiWordmarkColors {
    val DayInk = Color(0xFF45233F)
    val DayAccent = Color(0xFFAB5057)
    val DayDot = Color(0xFF986311)

    val NightInk = Color(0xFFFFF3DE)
    val NightAccent = Color(0xFFF1A998)
    val NightDot = Color(0xFFFFC958)
}

/**
 * Matches standalone whole-word `"Vipi"` / `"vipi"` brand mentions while ignoring slugs, domains,
 * handles, package names, and compound tokens (e.g. `vipi-us-ash`, `mambovipi.app`, `@vipi`,
 * `VipiTown`, `vipi_wordmark`, `vipi.app`). Allows punctuation and possessives (`Vipi’s`, `Vipi.`).
 */
private val VIPI_WORDMARK_REGEX =
    Regex("""(?<![A-Za-z0-9_@./-])([Vv]ipi)(?![A-Za-z0-9_-]|/|\.[A-Za-z0-9])""")

internal fun vipiWordmarkInkColor(dark: Boolean): Color =
    if (dark) VipiWordmarkColors.NightInk else VipiWordmarkColors.DayInk

internal fun vipiWordmarkAccentColor(dark: Boolean): Color =
    if (dark) VipiWordmarkColors.NightAccent else VipiWordmarkColors.DayAccent

internal fun vipiWordmarkDotColor(dark: Boolean): Color =
    if (dark) VipiWordmarkColors.NightDot else VipiWordmarkColors.DayDot

@Composable
internal fun vipiWordmarkInkColor(): Color =
    vipiWordmarkInkColor(dark = MaterialTheme.colorScheme.background.luminance() < 0.5f)

internal fun findVipiWordmarkRanges(text: String): List<IntRange> {
    if (text.length < 4) return emptyList()
    return VIPI_WORDMARK_REGEX.findAll(text).mapNotNull { it.groups[1]?.range }.toList()
}

/**
 * Styles every standalone whole-word occurrence of `"Vipi"` / `"vipi"` in [VipiWordmarkFontFamily]
 * with a gentle optical size bump and un-tracked calligraphic weight so brush strokes stay crisp.
 */
internal fun formatWithVipiWordmark(
    text: String,
    brandColor: Color = Color.Unspecified,
    scaleEm: TextUnit = 1.08.em,
): AnnotatedString {
    val ranges = findVipiWordmarkRanges(text)
    if (ranges.isEmpty()) return AnnotatedString(text)
    val spanStyle =
        SpanStyle(
            fontFamily = VipiWordmarkFontFamily,
            fontSize = scaleEm,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
            color = brandColor,
        )
    return buildAnnotatedString {
        append(text)
        for (range in ranges) {
            addStyle(spanStyle, start = range.first, end = range.last + 1)
        }
    }
}

/**
 * Display greeting for Onboarding Page 1 (`"Mambo Vipi"`) rendered in Vipi's signature brushed
 * wordmark typography with a subtle guava-rose flourish and amber dot echoing the app mark.
 */
@Composable
internal fun VipiWordmarkGreeting(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 42.sp,
    lineHeight: TextUnit = fontSize * 1.18f,
    showFlourish: Boolean = true,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val inkColor = vipiWordmarkInkColor(dark)
    val accentColor = vipiWordmarkAccentColor(dark)
    val dotColor = vipiWordmarkDotColor(dark)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = text,
            fontFamily = VipiWordmarkFontFamily,
            fontSize = fontSize,
            lineHeight = lineHeight,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
            color = inkColor,
            textAlign = TextAlign.Center,
            modifier = modifier,
        )
        if (showFlourish) {
            Canvas(modifier = Modifier.width(124.dp).height(12.dp)) {
                val path =
                    Path().apply {
                        moveTo(size.width * 0.08f, size.height * 0.35f)
                        quadraticTo(
                            size.width * 0.46f,
                            size.height * 0.95f,
                            size.width * 0.80f,
                            size.height * 0.25f,
                        )
                    }
                drawPath(
                    path = path,
                    color = accentColor.copy(alpha = 0.85f),
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                )
                drawCircle(
                    color = dotColor,
                    radius = 2.8.dp.toPx(),
                    center = Offset(size.width * 0.90f, size.height * 0.30f),
                )
            }
        }
    }
}

/**
 * Drop-in [Text] composable rendering every standalone `"Vipi"` / `"vipi"` brand mention in
 * [VipiWordmarkFontFamily]. Set [useBrandTint] to `false` inside filled buttons, destructive rows,
 * or colored error containers so foreground contrast always follows [color] / `LocalContentColor`.
 */
@Composable
internal fun VipiBrandText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    style: TextStyle = LocalTextStyle.current,
    useBrandTint: Boolean = true,
) {
    val wordmarkInk = if (useBrandTint) vipiWordmarkInkColor() else color
    val annotated =
        remember(text, wordmarkInk) { formatWithVipiWordmark(text, brandColor = wordmarkInk) }
    Text(
        text = annotated,
        modifier = modifier,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = maxLines,
        style = style,
    )
}
