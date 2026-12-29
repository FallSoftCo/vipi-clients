package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.GentleRecastCore
import co.fallsoft.vipi.ui.vipiPalette

/**
 * Calm, non-judgmental inline phrasing suggestion card rendered beneath a learner's message when a
 * trusted friend shares an opt-in E2EE gentle recast (`$0` server cost, zero red X's).
 */
@Composable
internal fun GentleRecastDiffChip(
    originalText: String,
    recast: StoredGentleRecast,
    onPractice: ((String) -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val spans =
        remember(originalText, recast.suggestedText) {
            GentleRecastCore.computeDiffSpans(originalText, recast.suggestedText)
        }
    val diffText =
        remember(spans, palette) {
            buildAnnotatedString {
                spans.forEachIndexed { idx, span ->
                    if (idx > 0) append(' ')
                    when (span.kind) {
                        GentleRecastCore.DiffKind.EQUAL -> {
                            withStyle(SpanStyle(color = palette.ink)) { append(span.text) }
                        }
                        GentleRecastCore.DiffKind.REMOVED -> {
                            withStyle(
                                SpanStyle(
                                    color = palette.secondary.copy(alpha = 0.62f),
                                    textDecoration = TextDecoration.LineThrough,
                                )
                            ) {
                                append(span.text)
                            }
                        }
                        GentleRecastCore.DiffKind.SUGGESTED -> {
                            withStyle(
                                SpanStyle(
                                    color = palette.action,
                                    fontWeight = FontWeight.SemiBold,
                                    background = palette.practiceFill,
                                )
                            ) {
                                append(" ${span.text} ")
                            }
                        }
                    }
                }
            }
        }

    Surface(
        modifier = modifier.fillMaxWidth().testTag("gentle-recast-diff-chip"),
        shape = RoundedCornerShape(14.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = stringResource(R.string.gentle_recast_chip_title),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.action,
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(28.dp).testTag("gentle-recast-dismiss"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.gentle_recast_dismiss),
                        tint = palette.secondary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Text(
                text = diffText,
                style = MaterialTheme.typography.bodyMedium,
            )

            if (!recast.note.isNullOrBlank()) {
                Text(
                    text = recast.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                )
            }

            if (onPractice != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        onClick = { onPractice(recast.suggestedText) },
                        modifier = Modifier.testTag("gentle-recast-practice"),
                    ) {
                        Text(stringResource(R.string.gentle_recast_practice_action))
                    }
                }
            }
        }
    }
}
