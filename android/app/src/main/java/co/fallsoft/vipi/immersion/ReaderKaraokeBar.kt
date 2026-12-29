package co.fallsoft.vipi.immersion

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.IntelligibilityIpaDiffCore
import co.fallsoft.vipi.ui.VipiPalette

/**
 * Pure UI state controller for Wave 2F `ImmersionReaderView` Karaoke Read-Aloud (`$0` cost,
 * offline, zero `100/24h` quota). Delegates streaming spoken-word matching monotonically to
 * [IntelligibilityIpaDiffCore.advanceKaraokeCursor].
 */
@Stable
internal class ReaderKaraokeState {
    var active by mutableStateOf(false)
        private set

    var paragraphIndex by mutableIntStateOf(0)
        private set

    var words by mutableStateOf<List<String>>(emptyList())
        private set

    var cursor by mutableIntStateOf(0)
        private set

    var completedFraction by mutableDoubleStateOf(0.0)
        private set

    val isParagraphComplete: Boolean
        get() = words.isNotEmpty() && cursor >= words.size

    fun start(paragraphText: String, index: Int = 0) {
        val tokens = paragraphText.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        paragraphIndex = index
        words = tokens
        cursor = 0
        completedFraction = 0.0
        active = tokens.isNotEmpty()
    }

    fun stop() {
        active = false
        cursor = 0
        completedFraction = 0.0
    }

    fun applySpokenTranscript(transcript: String): IntelligibilityIpaDiffCore.KaraokeCursorUpdate {
        val update =
            IntelligibilityIpaDiffCore.advanceKaraokeCursor(
                expectedWords = words,
                spokenTranscript = transcript,
                currentCursor = cursor,
            )
        cursor = update.nextCursor
        completedFraction = update.completedFraction
        return update
    }

    /** Accessible / quiet-environment fallback advancing past the current target word. */
    fun advanceOneWord() {
        val nextWord = words.getOrNull(cursor) ?: return
        applySpokenTranscript(nextWord)
    }
}

@Composable
internal fun ReaderKaraokeHeaderToggle(
    active: Boolean,
    palette: VipiPalette,
    onToggle: () -> Unit,
) {
    val bg = if (active) palette.practiceFill else palette.surface
    val ink = if (active) palette.practiceInk else palette.ink
    Row(
        modifier =
            Modifier.heightIn(min = 36.dp)
                .clip(CircleShape)
                .background(bg)
                .border(1.dp, palette.separator, CircleShape)
                .clickable(role = Role.Switch, onClick = onToggle)
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("reader-karaoke-toggle"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.GraphicEq,
            contentDescription = null,
            tint = if (active) palette.action else palette.secondary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = stringResource(R.string.reader_karaoke_toggle),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = ink,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderKaraokeBanner(
    state: ReaderKaraokeState,
    hasNextParagraph: Boolean,
    palette: VipiPalette,
    onNextParagraph: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pct = (state.completedFraction * 100.0).toInt().coerceIn(0, 100)
    Surface(
        modifier = modifier.fillMaxWidth().testTag("reader-karaoke-banner"),
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        shadowElevation = 4.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.reader_karaoke_progress, pct),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.action,
                )
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.reader_karaoke_close),
                        tint = palette.secondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            LinearProgressIndicator(
                progress = { state.completedFraction.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = palette.action,
                trackColor = palette.separator,
            )

            val windowStart = (state.cursor - 4).coerceAtLeast(0)
            val windowEnd = (windowStart + 18).coerceAtMost(state.words.size)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (i in windowStart until windowEnd) {
                    val cleared = i < state.cursor
                    val current = i == state.cursor
                    val wordColor =
                        when {
                            cleared -> palette.secondary.copy(alpha = 0.65f)
                            current -> palette.action
                            else -> palette.ink
                        }
                    Text(
                        text = state.words[i],
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                textDecoration =
                                    if (current) TextDecoration.Underline else TextDecoration.None,
                            ),
                        color = wordColor,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (!state.isParagraphComplete) {
                    TextButton(
                        onClick = { state.advanceOneWord() },
                        modifier = Modifier.testTag("reader-karaoke-step"),
                    ) {
                        Text(stringResource(R.string.reader_karaoke_step_word))
                    }
                } else if (hasNextParagraph) {
                    TextButton(
                        onClick = onNextParagraph,
                        modifier = Modifier.testTag("reader-karaoke-next"),
                    ) {
                        Text(stringResource(R.string.reader_karaoke_next_paragraph))
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}
