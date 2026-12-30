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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiPressScale
import java.text.NumberFormat
import java.util.UUID

@Composable
internal fun RollingCountText(
    count: Int,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    label: String = "rolling-count",
    format: @Composable (Int) -> String = { value ->
        val locale = LocalConfiguration.current.locales[0]
        remember(value, locale) { NumberFormat.getIntegerInstance(locale).format(value) }
    },
) {
    AnimatedContent(
        targetState = count,
        transitionSpec = {
            if (!motionEnabled) {
                    fadeIn(VipiMotion.ReducedFade) togetherWith fadeOut(VipiMotion.ReducedFade)
                } else {
                    val up = targetState > initialState
                    (slideInVertically(VipiMotion.bouncyMicroIntOffset(true)) { h ->
                            if (up) h else -h
                        } + fadeIn(VipiMotion.fadeSpec(true)))
                        .togetherWith(
                            slideOutVertically(VipiMotion.exitFastIntOffset(true)) { h ->
                                if (up) -h else h
                            } + fadeOut(VipiMotion.fadeSpec(true))
                        )
                }
                .using(SizeTransform(clip = false))
        },
        label = label,
    ) { shownCount ->
        Text(
            text = format(shownCount),
            modifier = modifier,
            style = style,
            color = color,
            fontWeight = fontWeight,
            softWrap = softWrap,
            maxLines = maxLines,
        )
    }
}

@Composable
internal fun InboxUnreadBadge(
    id: UUID,
    unreadCount: Int,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
    muted: Boolean = false,
    manualUnread: Boolean = false,
) {
    val locale = LocalConfiguration.current.locales[0]
    var latestPositive by remember(id) { mutableIntStateOf(unreadCount.coerceAtLeast(1)) }
    if (unreadCount > 0) latestPositive = unreadCount
    val displayCount = if (unreadCount > 0) unreadCount else latestPositive
    val formatted =
        remember(displayCount, locale) {
            NumberFormat.getIntegerInstance(locale).format(displayCount)
        }
    val spoken = pluralStringResource(R.plurals.inbox_unread, displayCount, formatted)
    val dotSpoken = stringResource(R.string.inbox_badge_unread_dot)
    val badgeBg =
        if (muted) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary
    val badgeFg =
        if (muted) MaterialTheme.colorScheme.onSurfaceVariant
        else MaterialTheme.colorScheme.onPrimary
    val showsDotOnly = unreadCount <= 0 && manualUnread
    AnimatedVisibility(
        visible = unreadCount > 0 || manualUnread,
        modifier = modifier,
        enter =
            scaleIn(VipiMotion.bouncyMicroSpec(motionEnabled), initialScale = 0.6f) +
                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
        exit =
            scaleOut(VipiMotion.exitFastSpec(motionEnabled), targetScale = 0.6f) +
                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
    ) {
        if (showsDotOnly) {
            Surface(
                shape = CircleShape,
                color =
                    if (muted) MaterialTheme.colorScheme.outline
                    else MaterialTheme.colorScheme.primary,
                modifier =
                    Modifier.defaultMinSize(minWidth = 10.dp, minHeight = 10.dp)
                        .testTag("inbox-unread-$id")
                        .semantics { contentDescription = dotSpoken },
            ) {}
        } else {
            Surface(
                shape = CircleShape,
                color = badgeBg,
                contentColor = badgeFg,
                modifier =
                    Modifier.testTag("inbox-unread-$id").semantics { contentDescription = spoken },
            ) {
                Box(
                    Modifier.defaultMinSize(minWidth = 23.dp, minHeight = 23.dp)
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    RollingCountText(
                        count = displayCount,
                        style =
                            MaterialTheme.typography.labelMedium.copy(
                                fontSize = 13.sp,
                                lineHeight = 17.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        color = badgeFg,
                        modifier = Modifier.clearAndSetSemantics {},
                        motionEnabled = motionEnabled,
                        label = "inbox-unread-count",
                    )
                }
            }
        }
    }
}

@Composable
internal fun AnimatedInboxPreviewText(
    messageId: String,
    preview: String,
    unread: Boolean,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    key(messageId) {
        AnimatedContent(
            targetState = preview,
            modifier = modifier,
            transitionSpec = {
                (fadeIn(VipiMotion.inkCrossfadeSpec(motionEnabled)) togetherWith
                        fadeOut(VipiMotion.inkCrossfadeSpec(motionEnabled)))
                    .using(
                        SizeTransform(clip = false) { _, _ ->
                            VipiMotion.smoothIntSize(motionEnabled)
                        }
                    )
            },
            contentAlignment = Alignment.CenterStart,
            label = "inbox-preview-crossfade",
        ) { shown ->
            Text(
                shown,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                fontWeight = if (unread) FontWeight.Medium else FontWeight.Normal,
                color = if (unread) vipiPalette().ink else vipiPalette().secondary,
                modifier =
                    Modifier.fillMaxWidth()
                        .then(
                            if (shown == preview)
                                Modifier.testTag("home-message-preview-$messageId")
                            else Modifier
                        ),
            )
        }
    }
}

@Composable
internal fun LazyItemScope.InboxSignedOutPrompt(
    model: VipiModel,
    motionEnabled: Boolean,
    minHeight: androidx.compose.ui.unit.Dp = 360.dp,
    onSignIn: () -> Unit,
) {
    Column(
        Modifier.fillParentMaxWidth()
            .heightIn(min = minHeight)
            .testTag("inbox-account")
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(
                Icons.Outlined.AccountCircle,
                null,
                Modifier.padding(18.dp).size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(18.dp))
        val invited = model.invitationUsername
        val heading =
            if (model.pendingInvitation != null) stringResource(R.string.invitation_sign_in)
            else if (invited == null) stringResource(R.string.inbox_account_required)
            else stringResource(R.string.inbox_invited_account, invited)
        Text(
            heading,
            textAlign = TextAlign.Center,
            fontSize = 23.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.inbox_account_detail),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        val interactionSource = remember { MutableInteractionSource() }
        Button(
            onClick = onSignIn,
            interactionSource = interactionSource,
            modifier =
                Modifier.heightIn(min = 48.dp)
                    .vipiPressScale(interactionSource, motionEnabled = motionEnabled)
                    .testTag("inbox-sign-in"),
        ) {
            Text(
                stringResource(R.string.inbox_sign_in),
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

@Composable
internal fun InboxInviteCard(
    busy: Boolean,
    error: Boolean,
    motionEnabled: Boolean,
    modifier: Modifier = Modifier,
    endPadding: Dp = INBOX_CARD_DEFAULT_END_DP.dp,
    onInvite: () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(end = (endPadding - INBOX_CARD_DEFAULT_END_DP.dp).coerceAtLeast(0.dp))
                    .testTag("inbox-invite-card")
                    .clickable(enabled = !busy, role = Role.Button, onClick = onInvite)
                    .heightIn(min = 80.dp)
                    .padding(horizontal = INBOX_CARD_DEFAULT_END_DP.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                modifier = Modifier.size(54.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (busy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            Icons.Outlined.PersonAdd,
                            null,
                            Modifier.size(24.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    stringResource(R.string.nav_invite),
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    stringResource(R.string.inbox_row_find_friend_subtitle),
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AnimatedVisibility(
            visible = error,
            enter = VipiMotion.bannerEnter(motionEnabled),
            exit = VipiMotion.bannerExit(motionEnabled),
        ) {
            Text(
                stringResource(R.string.invitation_share_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 84.dp, end = endPadding, bottom = 8.dp),
            )
        }
    }
}
