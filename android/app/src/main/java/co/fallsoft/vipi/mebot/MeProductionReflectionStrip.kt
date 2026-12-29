package co.fallsoft.vipi.mebot

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics

/**
 * A passively encountered target-language word ready for gentle active production in Floor `-1`
 * `"Me"`. Strictly local and zero-LLM: surfaced from encrypted `EncounteredVocabStore` (`count >=
 * 5`, `producedCount == 0`).
 */
data class MeProductionPromptWord(
    val lemma: String,
    val knownHint: String? = null,
    val seenCount: Int = 0,
)

/**
 * Host-injected passive→active reflection hook keeping `mebot` strictly DAG-clean from `immersion`.
 */
data class MeProductionReflectionConfig(
    val words: List<MeProductionPromptWord>,
    val onNoteCommitted: (String) -> Unit,
)

/**
 * Deterministic composer insertion policy matching iOS `MeProductionReflectionPolicy.insertWord`.
 */
internal fun insertMeReflectionWord(draft: String, word: String): String {
    val cleanWord = word.trim()
    if (cleanWord.isEmpty()) return draft
    if (draft.isBlank()) return "$cleanWord "
    val needsSpace = !draft.last().isWhitespace()
    return if (needsSpace) "$draft $cleanWord " else "$draft$cleanWord "
}

/**
 * Calm editorial reflection strip mounted directly above the `"Me"` floating pill composer. Never
 * shows guilt metrics, streaks, or LLM text—only 1–3 words already read in real chats.
 */
@Composable
internal fun MeProductionReflectionStrip(
    words: List<MeProductionPromptWord>,
    colors: MeThemeResolvedColors,
    onSelectWord: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val dismissA11y = stringResource(R.string.me_production_prompt_dismiss_a11y)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(top = 4.dp, bottom = 2.dp)
                .testTag("me-production-reflection-strip"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.me_production_prompt_title),
                color = colors.secondaryInk,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(modifier = Modifier.weight(1f))
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier.size(28.dp)
                        .clip(CircleShape)
                        .semantics {
                            contentDescription = dismissA11y
                            role = Role.Button
                        }
                        .clickable {
                            VipiHaptics.selectionTick(view)
                            onDismiss()
                        }
                        .testTag("me-production-prompt-dismiss"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = null,
                    tint = colors.secondaryInk,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (word in words.take(3)) {
                val chipA11y = stringResource(R.string.me_production_prompt_chip_a11y, word.lemma)
                Surface(
                    color = colors.surface.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, colors.separator.copy(alpha = 0.75f)),
                    modifier =
                        Modifier.defaultMinSize(minHeight = 36.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .semantics {
                                contentDescription = chipA11y
                                role = Role.Button
                            }
                            .clickable {
                                VipiHaptics.selectionTick(view)
                                onSelectWord(word.lemma)
                            }
                            .testTag("me-production-chip-${word.lemma}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = word.lemma,
                            color = colors.ink,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val hint = word.knownHint?.takeIf { it.isNotBlank() && it != word.lemma }
                        if (hint != null) {
                            Text(
                                text = "· $hint",
                                color = colors.secondaryInk,
                                fontSize = 12.sp,
                            )
                        }
                    }
                }
            }
        }
    }
}
