package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.text.NumberFormat

@Composable
internal fun JumpToLatestControl(
    visible: Boolean,
    newMessagesBelow: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    val palette = vipiPalette()
    val hasUnread = newMessagesBelow > 0
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter =
            scaleIn(VipiMotion.snappySpec(motionEnabled), initialScale = 0.85f) +
                slideInVertically(VipiMotion.snappyIntOffset(motionEnabled)) { it / 2 } +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            scaleOut(VipiMotion.exitFastSpec(motionEnabled), targetScale = 0.85f) +
                slideOutVertically(VipiMotion.exitFastIntOffset(motionEnabled)) { it / 2 } +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        FilledTonalButton(
            onClick = onClick,
            shape = RoundedCornerShape(24.dp),
            colors =
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (hasUnread) palette.action else palette.surface,
                    contentColor = if (hasUnread) palette.onAction else palette.ink,
                ),
            border = if (hasUnread) null else BorderStroke(1.dp, palette.separator),
            elevation = ButtonDefaults.filledTonalButtonElevation(defaultElevation = 3.dp),
            modifier = Modifier.heightIn(min = 48.dp).testTag("conversation-latest"),
            contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            Icon(
                Icons.Outlined.ArrowDownward,
                stringResource(R.string.chat_jump_to_latest),
                modifier = Modifier.size(20.dp),
            )
            if (hasUnread) {
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.chat_new_messages))
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = CircleShape,
                    color = palette.onAction.copy(alpha = 0.18f),
                    contentColor = palette.onAction,
                ) {
                    AnimatedContent(
                        targetState = newMessagesBelow,
                        transitionSpec = {
                            if (!motionEnabled) {
                                    fadeIn(VipiMotion.ReducedFade) togetherWith
                                        fadeOut(VipiMotion.ReducedFade)
                                } else {
                                    val up = targetState > initialState
                                    (slideInVertically(VipiMotion.bouncyMicroSpec(true)) { h ->
                                            if (up) h else -h
                                        } + fadeIn(VipiMotion.fadeSpec(true)))
                                        .togetherWith(
                                            slideOutVertically(VipiMotion.exitFastSpec(true)) { h ->
                                                if (up) -h else h
                                            } + fadeOut(VipiMotion.fadeSpec(true))
                                        )
                                }
                                .using(SizeTransform(clip = false))
                        },
                        label = "unread-count-badge",
                    ) { count ->
                        Text(
                            NumberFormat.getIntegerInstance().format(count),
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
