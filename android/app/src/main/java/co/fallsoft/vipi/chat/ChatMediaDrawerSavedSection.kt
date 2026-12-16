package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.BookmarkRemove
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.BilingualSearchMatcher
import co.fallsoft.vipi.ui.vipiPalette
import java.text.DateFormat
import java.util.Date
import java.util.UUID

/** Filters saved bookmarks offline using [BilingualSearchMatcher] across excerpt and author. */
internal fun filterSavedBookmarks(
    records: List<SavedMessageRecord>,
    query: String,
    author: (UUID) -> String,
): List<SavedMessageRecord> {
    if (BilingualSearchMatcher.normalize(query).isEmpty()) return records
    return records.filter { record ->
        val senderName =
            record.senderId?.let { runCatching { UUID.fromString(it) }.getOrNull() }?.let(author)
        BilingualSearchMatcher.matches(query, listOf(record.excerpt, senderName))
    }
}

/**
 * Saved-messages list rendered when the `"Saved"` filter chip is active in [ChatMediaDrawerSheet].
 */
@Composable
internal fun DrawerSavedMessagesList(
    records: List<SavedMessageRecord>,
    searchQuery: String,
    author: (UUID) -> String,
    onJumpToMessage: (UUID) -> Unit,
    onUnsave: (UUID) -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val locale = LocalConfiguration.current.locales[0]
    val visible = filterSavedBookmarks(records, searchQuery, author)
    if (visible.isEmpty()) {
        Column(
            modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                Icons.Outlined.BookmarkBorder,
                null,
                tint = palette.secondary,
                modifier = Modifier.size(36.dp),
            )
            Text(
                text =
                    if (searchQuery.isNotBlank())
                        stringResource(R.string.drawer_search_empty, searchQuery.trim())
                    else stringResource(R.string.drawer_saved_empty_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                textAlign = TextAlign.Center,
            )
            if (searchQuery.isBlank()) {
                Text(
                    text = stringResource(R.string.drawer_saved_empty_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize().testTag("drawer-saved-list"),
    ) {
        items(visible, key = { it.storageKey }) { record ->
            val msgUuid =
                runCatching { UUID.fromString(record.messageId) }.getOrNull() ?: return@items
            val senderName =
                record.senderId
                    ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?.let(author)
                    .orEmpty()
            val reminderText =
                record.reminderAtMs?.let { at ->
                    val formatted =
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT, locale)
                            .format(Date(at))
                    stringResource(R.string.drawer_saved_reminder_badge, formatted)
                }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
                modifier =
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onJumpToMessage(msgUuid) }
                        .testTag("drawer-saved-card-${record.messageId}"),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = senderName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = formatDrawerDate(record.messageTimestampMs, locale),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.secondary,
                        )
                        IconButton(
                            onClick = { onUnsave(msgUuid) },
                            modifier =
                                Modifier.size(48.dp)
                                    .testTag("drawer-saved-unsave-${record.messageId}"),
                        ) {
                            Icon(
                                Icons.Outlined.BookmarkRemove,
                                contentDescription = stringResource(R.string.message_unsave_action),
                                tint = palette.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    if (record.excerpt.isNotBlank()) {
                        Text(
                            text = record.excerpt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.ink,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (reminderText != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Alarm,
                                    contentDescription = null,
                                    tint = palette.action,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = reminderText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.action,
                                )
                            }
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        TextButton(
                            onClick = { onJumpToMessage(msgUuid) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.drawer_jump_short),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}
