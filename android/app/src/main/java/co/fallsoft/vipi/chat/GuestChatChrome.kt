package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiDestructiveTextColor

/** Subtle meter (`1 of 4` .. `4 of 4`) + persistent `"Save account"` action for guest chats. */
@Composable
internal fun GuestMessageMeterStrip(
    count: Int,
    cap: Int,
    onSaveAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.guest_message_meter, count, cap),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).testTag("guest-message-meter"),
            )
            TextButton(
                onClick = onSaveAccount,
                modifier = Modifier.heightIn(min = 40.dp).testTag("guest-save-account-strip"),
            ) {
                Text(
                    text = stringResource(R.string.guest_save_account_short),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/** Text-only composer affordance that opens the Save-your-account sheet cleanly on tap. */
@Composable
internal fun GuestRestrictedAttachButton(onClaim: () -> Unit) {
    IconButton(
        onClick = onClaim,
        modifier = Modifier.size(48.dp).testTag("guest-attach-claim"),
    ) {
        Icon(
            imageVector = Icons.Outlined.AttachFile,
            contentDescription = stringResource(R.string.guest_save_account),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Replaces the composer after the 4th outbound guest message while replies stay readable. */
@Composable
internal fun GuestCapReachedCard(
    cap: Int,
    onSaveAccount: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("guest-cap-reached-card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.guest_cap_reached_title, cap),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.guest_cap_reached_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onSaveAccount,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("guest-cap-claim"),
            ) {
                Text(stringResource(R.string.guest_save_account))
            }
        }
    }
}

/** Recovery card shown on terminal `401 guest_expired` with zero retry storm. */
@Composable
internal fun GuestExpiredRecoveryCard(
    onStartFresh: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, vipiDestructiveTextColor().copy(alpha = 0.36f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("guest-expired-card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.guest_expired_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.guest_expired_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onStartFresh,
                    shape = RoundedCornerShape(12.dp),
                    modifier =
                        Modifier.weight(1f).heightIn(min = 48.dp).testTag("guest-expired-fresh"),
                ) {
                    Text(stringResource(R.string.guest_start_fresh))
                }
                OutlinedButton(
                    onClick = onSignIn,
                    shape = RoundedCornerShape(12.dp),
                    modifier =
                        Modifier.weight(1f).heightIn(min = 48.dp).testTag("guest-expired-sign-in"),
                ) {
                    Text(stringResource(R.string.inbox_sign_in))
                }
            }
        }
    }
}

/**
 * Separate optional post-claim prompt when claiming a friend-invite guest account
 * (`prompt_add_developer == true`).
 */
@Composable
internal fun GuestAddDeveloperCard(
    busy: Boolean,
    errorMessage: String?,
    onAdd: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .testTag("guest-add-developer-card"),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PersonAdd,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.guest_add_developer_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = stringResource(R.string.guest_add_developer_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            errorMessage?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = vipiDestructiveTextColor(),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAdd,
                    enabled = !busy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.heightIn(min = 42.dp).testTag("guest-add-developer-yes"),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(stringResource(R.string.guest_add_developer_action))
                }
                TextButton(
                    onClick = onSkip,
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 42.dp).testTag("guest-add-developer-skip"),
                ) {
                    Text(stringResource(R.string.guest_add_developer_skip))
                }
            }
        }
    }
}

/** Calm waiting card shown when `POST /v1/guest/sessions` returns `202 awaiting_inviter`. */
@Composable
internal fun GuestAwaitingInviterCard(
    busy: Boolean,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth().testTag("guest-awaiting-inviter-card"),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.guest_awaiting_inviter_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.guest_awaiting_inviter_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRetry,
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 44.dp).testTag("guest-awaiting-retry"),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(stringResource(R.string.try_again))
                }
                TextButton(
                    onClick = onSignIn,
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 44.dp).testTag("guest-awaiting-sign-in"),
                ) {
                    Text(stringResource(R.string.inbox_sign_in))
                }
            }
        }
    }
}
