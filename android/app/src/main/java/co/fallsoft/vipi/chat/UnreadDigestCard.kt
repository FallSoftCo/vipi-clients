package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.Reply
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.groups.GroupDelivery
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID

/** Projects the trailing unread 1:1 slice into [UnreadDigestBuilder]. */
internal fun buildDirectUnreadDigest(
    messages: List<ChatItem>,
    unreadCount: Int,
    selfAccountId: UUID?,
): UnreadDigest? {
    if (unreadCount < UnreadDigestBuilder.MIN_UNREAD_FOR_DIGEST) return null
    val incoming = messages.filter { !it.outgoing }
    if (incoming.size < UnreadDigestBuilder.MIN_UNREAD_FOR_DIGEST) return null
    val unreadSlice = incoming.takeLast(minOf(unreadCount, incoming.size))
    return UnreadDigestBuilder.build(
        unreadSlice.map { item ->
            UnreadDigestMessage(
                messageId = item.id.toString(),
                text = item.text,
                isOutgoing = item.outgoing,
                isReplyToYou =
                    selfAccountId != null && item.features.reply?.sender == selfAccountId,
                snapshotUrl = item.features.preview?.url,
                snapshotTitle = item.features.preview?.title,
                photoCount = item.attachments.count { it.kind == AttachmentKind.PHOTO },
                voiceNoteCount = item.attachments.count { it.kind == AttachmentKind.VOICE },
            )
        }
    )
}

/** Projects the unread group slice into [UnreadDigestBuilder]. */
internal fun buildGroupUnreadDigest(
    messages: List<GroupMessage>,
    readMessageIds: Set<UUID>,
    selfAccountId: UUID,
    readWatermarkMs: Long = Long.MIN_VALUE,
    explicitUnreadIds: Set<UUID> = emptySet(),
): UnreadDigest? {
    val unreadSlice = messages.filter {
        it.sender != selfAccountId &&
            it.delivery == GroupDelivery.RECEIVED &&
            !it.features.isNonTimelineEvent &&
            (it.id in explicitUnreadIds ||
                (it.id !in readMessageIds &&
                    (readWatermarkMs == Long.MIN_VALUE || it.createdAt > readWatermarkMs)))
    }
    if (unreadSlice.size < UnreadDigestBuilder.MIN_UNREAD_FOR_DIGEST) return null
    return UnreadDigestBuilder.build(
        unreadSlice.map { msg ->
            UnreadDigestMessage(
                messageId = msg.id.toString(),
                text = msg.text,
                isOutgoing = false,
                isReplyToYou = msg.features.reply?.sender == selfAccountId,
                snapshotUrl = msg.features.preview?.url,
                snapshotTitle = msg.features.preview?.title,
                photoCount = 0,
                voiceNoteCount = 0,
            )
        }
    )
}

/**
 * Calm collapsible Guava unread divider + deterministic "Catch me up" digest card anchored at the
 * first unread message when a 1:1 or Group conversation opens with `>= 15` unread messages.
 */
@Composable
internal fun UnreadDigestCard(
    digest: UnreadDigest,
    onJumpToMessage: (UUID) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = rememberVipiMotionEnabled(),
) {
    val palette = vipiPalette()
    var expanded by remember(digest.firstUnreadMessageId) { mutableStateOf(true) }

    ConversationTranscriptItem(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HorizontalDivider(
                    Modifier.weight(1f),
                    color = palette.action.copy(alpha = 0.35f),
                )
                Text(
                    text = stringResource(R.string.unread_digest_divider_label, digest.totalUnread),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.action,
                    modifier = Modifier.testTag("unread-divider-label"),
                )
                HorizontalDivider(
                    Modifier.weight(1f),
                    color = palette.action.copy(alpha = 0.35f),
                )
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = palette.surface.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, palette.separator),
                shadowElevation = 1.dp,
                modifier = Modifier.fillMaxWidth().testTag("unread-digest-card"),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .clickable(role = Role.Button) { expanded = !expanded }
                                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)
                                .testTag("unread-digest-header"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.unread_digest_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.ink,
                            )
                            Text(
                                text =
                                    stringResource(
                                        R.string.unread_digest_divider_label,
                                        digest.totalUnread,
                                    ),
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.secondary,
                            )
                        }
                        Icon(
                            imageVector =
                                if (expanded) Icons.Outlined.KeyboardArrowUp
                                else Icons.Outlined.KeyboardArrowDown,
                            contentDescription =
                                stringResource(
                                    if (expanded) R.string.unread_digest_collapse
                                    else R.string.unread_digest_expand
                                ),
                            tint = palette.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(48.dp).testTag("unread-digest-dismiss"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.unread_digest_dismiss),
                                tint = palette.secondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter =
                            expandVertically(VipiMotion.smoothIntSize(motionEnabled)) +
                                fadeIn(VipiMotion.fadeSpec(motionEnabled)),
                        exit =
                            shrinkVertically(VipiMotion.exitFastIntSize(motionEnabled)) +
                                fadeOut(VipiMotion.fadeSpec(motionEnabled)),
                    ) {
                        Column(
                            Modifier.fillMaxWidth()
                                .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            HorizontalDivider(
                                Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                color = palette.separator.copy(alpha = 0.55f),
                            )
                            if (digest.rows.isEmpty()) {
                                DigestJumpRow(
                                    icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                                    label = stringResource(R.string.unread_digest_jump_first),
                                    hint = null,
                                    tag = "unread-digest-row-first",
                                    onClick = {
                                        runCatching { UUID.fromString(digest.firstUnreadMessageId) }
                                            .getOrNull()
                                            ?.let(onJumpToMessage)
                                    },
                                )
                            } else {
                                digest.rows.forEach { row ->
                                    val (icon, label) =
                                        when (row.category) {
                                            DigestCategory.REPLIES_TO_YOU ->
                                                Icons.AutoMirrored.Outlined.Reply to
                                                    pluralStringResource(
                                                        R.plurals.unread_digest_replies,
                                                        row.count,
                                                        row.count,
                                                    )
                                            DigestCategory.LINKS_AND_PLACES ->
                                                Icons.Outlined.Link to
                                                    pluralStringResource(
                                                        R.plurals.unread_digest_links,
                                                        row.count,
                                                        row.count,
                                                    )
                                            DigestCategory.PHOTOS ->
                                                Icons.Outlined.PhotoLibrary to
                                                    pluralStringResource(
                                                        R.plurals.unread_digest_photos,
                                                        row.count,
                                                        row.count,
                                                    )
                                            DigestCategory.VOICE_NOTES ->
                                                Icons.Outlined.GraphicEq to
                                                    pluralStringResource(
                                                        R.plurals.unread_digest_voice,
                                                        row.count,
                                                        row.count,
                                                    )
                                        }
                                    DigestJumpRow(
                                        icon = icon,
                                        label = label,
                                        hint = row.previewHint,
                                        tag = "unread-digest-row-${row.category.name.lowercase()}",
                                        onClick = {
                                            runCatching { UUID.fromString(row.firstMessageId) }
                                                .getOrNull()
                                                ?.let(onJumpToMessage)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DigestJumpRow(
    icon: ImageVector,
    label: String,
    hint: String?,
    tag: String,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 9.dp)
                .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = palette.action,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.labelSmall,
                color = palette.secondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.secondary,
            modifier = Modifier.size(18.dp),
        )
    }
}
