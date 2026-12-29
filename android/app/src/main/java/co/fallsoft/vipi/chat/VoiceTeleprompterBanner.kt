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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ArabicTypography
import co.fallsoft.vipi.ui.vipiPalette

/**
 * Immutable read-aloud teleprompter payload captured from [LiveComposerLensController] when the
 * learner switches from a translated draft into a hands-free voice note.
 */
@Immutable
internal data class VoiceTeleprompterSnapshot(
    val targetText: String,
    val readingGuide: String?,
    val targetLanguage: String,
    val isReverseMeaningCheck: Boolean,
)

/**
 * Calm target-language read-aloud card pinned above the active inline voice recorder waveform so
 * learners can speak their translated draft naturally without extra composer buttons.
 */
@Composable
internal fun VoiceTeleprompterBanner(
    snapshot: VoiceTeleprompterSnapshot,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.practiceFill.copy(alpha = 0.24f),
        border = BorderStroke(0.75.dp, palette.practiceInk.copy(alpha = 0.20f)),
        modifier = modifier.fillMaxWidth().testTag("voice-teleprompter-banner"),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RecordVoiceOver,
                        contentDescription = null,
                        tint = palette.practiceInk.copy(alpha = 0.82f),
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(R.string.voice_teleprompter_label),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.practiceInk.copy(alpha = 0.82f),
                    )
                }
                Text(
                    text = snapshot.targetText,
                    style =
                        ArabicTypography.scaledTextStyle(
                                MaterialTheme.typography.bodyMedium,
                                snapshot.targetText,
                                snapshot.targetLanguage,
                            )
                            .copy(color = palette.practiceInk),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                val reading =
                    snapshot.readingGuide?.takeIf { it.isNotBlank() && it != snapshot.targetText }
                if (reading != null) {
                    Text(
                        text = reading,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(32.dp).testTag("voice-teleprompter-dismiss"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.voice_teleprompter_dismiss),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}
