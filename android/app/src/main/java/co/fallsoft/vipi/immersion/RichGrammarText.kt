package co.fallsoft.vipi.immersion

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.ui.VipiPalette

private val INLINE_TOKEN_RE =
    Regex("""\[\[([a-z]+:[a-z0-9_]+)\|([^\]]+)]]|\*\*([^*]+)\*\*|\*([^*]+)\*""")

/**
 * Renders inline `[[concept_id|label]]`, `**bold**`, and `*italic*` grammar prose using Compose
 * [LinkAnnotation.Clickable] styled with Vipi's real [VipiPalette] tokens.
 */
@Composable
internal fun ConceptLinkedText(
    raw: String,
    palette: VipiPalette,
    onConceptClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    leadBold: String = "",
    fontSizeSp: Float = 14f,
) {
    val text = buildAnnotatedString {
        if (leadBold.isNotEmpty()) {
            pushStyle(SpanStyle(color = palette.ink, fontWeight = FontWeight.SemiBold))
            append(leadBold)
            append("  ")
            pop()
        }
        var pos = 0
        for (m in INLINE_TOKEN_RE.findAll(raw)) {
            if (m.range.first > pos) append(raw.substring(pos, m.range.first))
            when {
                m.groupValues[1].isNotEmpty() -> {
                    val cid = m.groupValues[1]
                    val label = m.groupValues[2]
                    pushLink(
                        LinkAnnotation.Clickable(
                            tag = cid,
                            styles =
                                TextLinkStyles(
                                    style =
                                        SpanStyle(
                                            color = palette.action,
                                            textDecoration = TextDecoration.Underline,
                                        )
                                ),
                            linkInteractionListener = { onConceptClick(cid) },
                        )
                    )
                    append(label)
                    pop()
                }
                m.groupValues[3].isNotEmpty() -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(m.groupValues[3])
                    pop()
                }
                m.groupValues[4].isNotEmpty() -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(m.groupValues[4])
                    pop()
                }
            }
            pos = m.range.last + 1
        }
        if (pos < raw.length) append(raw.substring(pos))
    }
    Text(
        text = text,
        style =
            TextStyle(
                color = palette.ink,
                fontSize = fontSizeSp.sp,
                lineHeight = (fontSizeSp * 1.48f).sp,
            ),
        modifier = modifier,
    )
}

/** Wraps an embedded LTR token with Unicode isolate marks for safe mixed BiDi display. */
internal fun isolateGrammarLtr(s: String): String = "\u2066$s\u2069"

/** Wraps mixed Arabic/Latin strings with Unicode isolate marks for clean BiDi flow. */
internal fun isolateGrammarRtl(s: String): String = "\u2067$s\u2069"
