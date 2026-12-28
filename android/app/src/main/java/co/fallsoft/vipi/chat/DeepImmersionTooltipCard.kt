package co.fallsoft.vipi.chat

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Anchor
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette

/**
 * Persisted dismissal flag for the in-chat Deep Immersion onboarding card. Stored in the
 * `"preferences"` file and explicitly removed during local account erasure.
 */
internal object DeepImmersionTooltipStore {
    const val PREFS_NAME = "preferences"
    const val KEY_DISMISSED = "deep-immersion-tooltip-v1-dismissed"

    var dismissRevision by mutableIntStateOf(0)
        private set

    fun isDismissed(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DISMISSED, false)

    fun markDismissed(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DISMISSED, true)
            .apply()
        dismissRevision++
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_DISMISSED)
            .apply()
        dismissRevision++
    }
}

/**
 * Single shared visibility predicate for the DM Deep Immersion card (`FriendConversationChrome`)
 * and mutual-exclusion gating for `AnchoredGestureTooltip` (`FriendConversationScreen`).
 */
internal fun shouldShowDirectDeepImmersionTooltip(
    deepModeActive: Boolean,
    dismissed: Boolean,
    blocked: Boolean,
    isMessageRequest: Boolean,
    compact: Boolean,
    hasImmersionModeAction: Boolean,
): Boolean =
    deepModeActive &&
        !dismissed &&
        !blocked &&
        !isMessageRequest &&
        !compact &&
        hasImmersionModeAction

@Composable
internal fun rememberDeepImmersionTooltipDismissed(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    val revision = DeepImmersionTooltipStore.dismissRevision
    var dismissed by
        remember(context, revision) {
            mutableStateOf(DeepImmersionTooltipStore.isDismissed(context))
        }
    val dismiss =
        remember(context) {
            {
                DeepImmersionTooltipStore.markDismissed(context)
                dismissed = true
            }
        }
    return dismissed to dismiss
}

/**
 * Warm, editorial one-time card shown in DM Chat and Group Chat whenever Deep Immersion
 * (`FULL_MESSAGES`) is active and not yet dismissed. Explains hold-to-peek and offers a direct
 * tactile toggle to Shallow mode (`NEW_WORD`).
 */
@Composable
internal fun DeepImmersionTooltipCard(
    visible: Boolean,
    onSwitchToShallow: () -> Unit,
    onKeepDeep: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val palette = vipiPalette()
    val view = LocalView.current

    AnimatedVisibility(
        visible = visible,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
        modifier = modifier,
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, palette.action.copy(alpha = 0.28f)),
            shadowElevation = 2.dp,
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .testTag("deep-immersion-tooltip-card"),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Anchor,
                        contentDescription = null,
                        tint = palette.action,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.deep_immersion_tooltip_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.ink,
                    )
                }
                Text(
                    text = stringResource(R.string.deep_immersion_tooltip_body),
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
                    color = palette.secondary,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            VipiHaptics.selectionTick(view)
                            onSwitchToShallow()
                        },
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, palette.outline.copy(alpha = 0.45f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("deep-tooltip-switch-shallow"),
                    ) {
                        Text(
                            text = stringResource(R.string.deep_immersion_tooltip_switch_shallow),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = {
                            VipiHaptics.selectionTick(view)
                            onKeepDeep()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = palette.action,
                                contentColor = palette.surface,
                            ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("deep-tooltip-keep-deep"),
                    ) {
                        Text(
                            text = stringResource(R.string.deep_immersion_tooltip_keep_deep),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
