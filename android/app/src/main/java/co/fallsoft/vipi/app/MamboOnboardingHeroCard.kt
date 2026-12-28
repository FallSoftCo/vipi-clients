package co.fallsoft.vipi.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiPalette

@Composable
internal fun OnboardingHeroChatCard(
    compact: Boolean = false,
    peeking: Boolean = false,
    onTogglePeek: (() -> Unit)? = null,
) {
    val palette = vipiPalette()
    val primary = MaterialTheme.colorScheme.primary
    val deepText = stringResource(R.string.mambo_hero_maya_message)
    val originalText = stringResource(R.string.mambo_hero_maya_original)
    val peekActionLabel =
        stringResource(
            if (peeking) R.string.full_message_show_translation
            else R.string.full_translation_meaning
        )
    val pillText =
        stringResource(
            if (peeking) R.string.mambo_hero_pill_original else R.string.mambo_hero_pill_deep
        )
    val pillBg = if (peeking) primary.copy(alpha = 0.14f) else palette.practiceFill
    val pillInk = if (peeking) primary else palette.practiceInk
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface.copy(alpha = 0.92f),
        border =
            BorderStroke(
                width = if (peeking) 1.5.dp else 1.dp,
                color = if (peeking) primary.copy(alpha = 0.45f) else palette.outline.copy(0.28f),
            ),
        modifier =
            Modifier.fillMaxWidth()
                .semantics {
                    if (onTogglePeek != null) {
                        customActions =
                            listOf(
                                CustomAccessibilityAction(peekActionLabel) {
                                    onTogglePeek()
                                    true
                                }
                            )
                    }
                }
                .testTag("mambo-hero-chat"),
    ) {
        Column(
            modifier = Modifier.padding(if (compact) 10.dp else 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(0.88f).align(Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.settings_sample_sender),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondary,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = pillBg,
                        modifier = Modifier.testTag("mambo-hero-mode-pill"),
                    ) {
                        Text(
                            text = pillText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = pillInk,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Box(
                    Modifier.background(palette.incoming, RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    AnimatedContent(
                        targetState = peeking,
                        transitionSpec = { fadeIn(tween(120)) togetherWith fadeOut(tween(100)) },
                        label = "mambo-hero-maya-peek",
                    ) { showOriginal ->
                        Text(
                            text = if (showOriginal) originalText else deepText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.ink,
                            modifier = Modifier.testTag("mambo-hero-maya-text"),
                        )
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth(0.88f)
                    .align(Alignment.End)
                    .wrapContentWidth(Alignment.End)
                    .background(palette.outgoing, RoundedCornerShape(16.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.mambo_hero_you_reply),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.outgoingInk,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 2.dp),
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    tint = palette.secondary,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = stringResource(R.string.mambo_hero_encryption_caption),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                )
            }
        }
    }
}
