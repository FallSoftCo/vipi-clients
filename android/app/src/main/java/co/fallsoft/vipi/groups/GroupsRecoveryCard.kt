package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import java.util.UUID
import kotlinx.coroutines.launch

/**
 * Optional recovery inside Group info, never launch navigation. A cancellation is server-confirmed
 * before the current-people sheet can offer local closure.
 */
@Composable
internal fun GroupRecoveryCard(session: GroupsSession, group: UUID) {
    val scope = rememberCoroutineScope()
    val available = session.recoveryAvailable(group)
    val cancelled = session.recoveryCancelled(group)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        co.fallsoft.vipi.ui.VipiBrandText(
            if (cancelled) stringResource(R.string.group_recovery_cancelled_detail)
            else stringResource(R.string.group_recovery_check_detail),
            style = MaterialTheme.typography.bodyLarge,
        )
        TextButton(
            enabled = available && !session.busy,
            modifier = Modifier.testTag("group-check-saved-change"),
            onClick = { scope.launch { session.checkSavedChange(group) } },
        ) {
            Text(
                if (cancelled) stringResource(R.string.group_recovery_review_people_action)
                else stringResource(R.string.group_recovery_check_cancel_action)
            )
        }
        if (!available)
            Text(
                stringResource(R.string.group_recovery_no_device_details),
                style = MaterialTheme.typography.bodyMedium,
            )
    }
    session.recoveryReview
        ?.takeIf { it.current.id == group }
        ?.let { review ->
            AlertDialog(
                onDismissRequest = session::dismissRecoveryReview,
                modifier = Modifier.testTag("group-cancelled-review"),
                title = { Text(stringResource(R.string.group_recovery_close_confirm_title)) },
                text = {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            stringResource(R.string.group_recovery_close_confirm_detail),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(review.current.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(
                                R.string.group_recovery_current_people_count,
                                review.current.members.size,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        review.current.members.forEach { person ->
                            Text(
                                "${person.name} · ${person.role.localizedLabel()}",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        if (review.current.invitations.isNotEmpty())
                            Text(
                                pluralStringResource(
                                    R.plurals.group_recovery_waiting_invitations,
                                    review.current.invitations.size,
                                    review.current.invitations.size,
                                ),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        Text(
                            stringResource(R.string.group_recovery_no_approval_note),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        session.notice?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !session.busy,
                        modifier = Modifier.testTag("group-close-cancelled-change"),
                        onClick = { scope.launch { session.confirmCancelledChange() } },
                    ) {
                        Text(stringResource(R.string.group_recovery_close_action))
                    }
                },
                dismissButton = {
                    TextButton(enabled = !session.busy, onClick = session::dismissRecoveryReview) {
                        Text(stringResource(R.string.mambo_not_now))
                    }
                },
            )
        }
}
