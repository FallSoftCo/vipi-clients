package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiDestructiveTextColor

/**
 * Tiny muted inline indicator (dashed circle + subtle person outline, zero pill background) for
 * peers without an account yet (`is_guest == true`).
 */
@Composable
internal fun NoAccountIndicatorIcon(
    modifier: Modifier = Modifier,
    description: String? = null,
    size: Dp = 14.dp,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val semanticsModifier =
        if (description != null) {
            modifier.semantics { contentDescription = description }
        } else {
            modifier
        }
    Canvas(modifier = semanticsModifier.size(size)) {
        val strokePx = (1.25.dp.toPx()).coerceAtLeast(1f)
        val radius = (this.size.minDimension - strokePx) / 2f
        val dash = 2.4.dp.toPx()
        val gap = 2.0.dp.toPx()
        drawCircle(
            color = tint.copy(alpha = 0.8f),
            radius = radius,
            style =
                Stroke(
                    width = strokePx,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, gap), 0f),
                ),
        )
        val headRadius = radius * 0.27f
        drawCircle(
            color = tint.copy(alpha = 0.85f),
            radius = headRadius,
            center = Offset(center.x, center.y - radius * 0.20f),
        )
        val shoulderWidth = radius * 0.96f
        val shoulderHeight = radius * 0.62f
        drawArc(
            color = tint.copy(alpha = 0.85f),
            startAngle = 200f,
            sweepAngle = 140f,
            useCenter = false,
            topLeft = Offset(center.x - shoulderWidth / 2f, center.y + radius * 0.14f),
            size = Size(shoulderWidth, shoulderHeight),
            style = Stroke(width = strokePx, cap = StrokeCap.Round),
        )
    }
}

/**
 * Passive guest banner/meter strips are intentionally suppressed while under the message cap so the
 * guest can chat without unclear `"Save account"` clutter. Sign-up prompts appear only when a real
 * hard limit is hit (message cap reached, second chat, attachments, calls, or Broadcasts).
 */
internal fun shouldShowPassiveGuestBanner(
    isGuest: Boolean,
    capReached: Boolean,
    expired: Boolean,
): Boolean = false

/** Text-only composer affordance that opens the Create-your-account sheet cleanly on tap. */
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
    onSignUp: () -> Unit,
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
                onClick = onSignUp,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("guest-cap-claim"),
            ) {
                Text(stringResource(R.string.guest_save_account_short))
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
