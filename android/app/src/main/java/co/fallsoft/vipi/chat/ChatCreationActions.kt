package co.fallsoft.vipi.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPressScale

internal const val COMPACT_NEW_CHAT_FAB_HEIGHT_DP = 500
internal const val INBOX_CARD_DEFAULT_END_DP = 16
internal const val COMPACT_FAB_CLEARANCE_END_DP = 84

internal fun shouldUseCompactNewChatFab(screenHeightDp: Int): Boolean =
    screenHeightDp < COMPACT_NEW_CHAT_FAB_HEIGHT_DP

internal fun inboxInviteCardEndPaddingDp(screenHeightDp: Int, fabVisible: Boolean): Int =
    if (fabVisible && shouldUseCompactNewChatFab(screenHeightDp)) {
        COMPACT_FAB_CLEARANCE_END_DP
    } else {
        INBOX_CARD_DEFAULT_END_DP
    }

@Composable
internal fun NewChatFab(
    onClick: () -> Unit,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    compact: Boolean = shouldUseCompactNewChatFab(LocalConfiguration.current.screenHeightDp),
) {
    val newChatLabel = stringResource(R.string.nav_new_chat)
    val interactionSource = remember { MutableInteractionSource() }
    val fabModifier =
        Modifier.vipiPressScale(interactionSource, motionEnabled = motionEnabled)
            .testTag("inbox-compose")
            .semantics { contentDescription = newChatLabel }
    if (compact) {
        FloatingActionButton(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = fabModifier,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Icon(Icons.Outlined.Edit, contentDescription = null)
        }
    } else {
        ExtendedFloatingActionButton(
            onClick = onClick,
            interactionSource = interactionSource,
            modifier = fabModifier,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Icon(Icons.Outlined.Edit, contentDescription = null)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.compose_new_action))
        }
    }
}

@Composable
internal fun NewGroupAction(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier =
            Modifier.fillMaxWidth().testTag("new-group-action").semantics { role = Role.Button },
    ) {
        Row(
            Modifier.heightIn(min = 70.dp).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painterResource(R.drawable.vipi_spot_new_group),
                contentDescription = null,
                modifier = Modifier.size(80.dp, 48.dp),
            )
            Text(
                stringResource(R.string.new_group_action),
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
            Icon(
                Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
