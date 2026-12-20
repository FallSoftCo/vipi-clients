package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Calm offline in-chat search sheet for 1:1 and Group conversations matching message text,
 * translations, cached Photo Vision labels/OCR, voice captions, LinkSnapshot titles/hosts, and
 * SmartLinkClassifier service names (`spotify`, `youtube`, `maps`, etc.).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ConversationSearchSheet(
    author: (UUID) -> String,
    search: suspend (String) -> List<ConversationSearchHit>,
    onSelectHit: (UUID) -> Unit,
    onDismiss: () -> Unit,
) {
    val palette = vipiPalette()
    val locale = LocalConfiguration.current.locales[0]
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<ConversationSearchHit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(60L)
        suspendRunCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searching = false
            hits = emptyList()
            return@LaunchedEffect
        }
        searching = true
        delay(90L)
        hits =
            withContext(Dispatchers.IO) {
                suspendRunCatching { search(trimmed) }.getOrDefault(emptyList())
            }
        searching = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.canvas,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(0.78f)
                .navigationBarsPadding()
                .testTag("conversation-search-sheet")
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.conversation_search_action),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = palette.ink,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("conversation-search-close"),
                ) {
                    Icon(
                        Icons.Outlined.Close,
                        stringResource(R.string.conversation_search_close),
                        tint = palette.ink,
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.conversation_search_placeholder)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null, tint = palette.secondary) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(
                                Icons.Outlined.Close,
                                stringResource(R.string.drawer_search_clear),
                                tint = palette.secondary,
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = vipiTextFieldColors(),
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .focusRequester(focusRequester)
                        .testTag("conversation-search-input"),
            )

            Spacer(Modifier.height(10.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (searching) {
                    CircularProgressIndicator(
                        modifier =
                            Modifier.align(Alignment.Center).testTag("conversation-search-loading")
                    )
                } else if (query.isNotBlank() && hits.isEmpty()) {
                    Text(
                        text = stringResource(R.string.conversation_search_no_matches),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondary,
                        modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize().testTag("conversation-search-results"),
                    ) {
                        items(hits, key = { it.messageId }) { hit ->
                            ConversationSearchHitCard(
                                hit = hit,
                                senderName = hit.senderId?.let(author).orEmpty(),
                                dateLabel = formatDrawerDate(hit.timestampMs, locale),
                                onClick = {
                                    onDismiss()
                                    onSelectHit(hit.messageId)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationSearchHitCard(
    hit: ConversationSearchHit,
    senderName: String,
    dateLabel: String,
    onClick: () -> Unit,
) {
    val palette = vipiPalette()
    val badgeText =
        when (hit.source) {
            SearchMatchSource.TEXT -> null
            SearchMatchSource.TRANSLATION -> stringResource(R.string.search_badge_translation)
            SearchMatchSource.PHOTO_LABEL ->
                hit.matchDetail?.let {
                    "${stringResource(R.string.search_badge_photo_label)} · $it"
                } ?: stringResource(R.string.search_badge_photo_label)
            SearchMatchSource.PHOTO_OCR ->
                hit.matchDetail?.let { "${stringResource(R.string.search_badge_photo_ocr)} · $it" }
                    ?: stringResource(R.string.search_badge_photo_ocr)
            SearchMatchSource.LINK_PREVIEW ->
                hit.matchDetail ?: stringResource(R.string.search_badge_link)
            SearchMatchSource.LINK_SERVICE ->
                hit.matchDetail ?: stringResource(R.string.search_badge_link)
            SearchMatchSource.VOICE_TRANSCRIPT -> stringResource(R.string.search_badge_voice)
        }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onClick)
                .testTag("conversation-search-hit-${hit.messageId}"),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                )
            }
            if (hit.excerpt.isNotBlank()) {
                Text(
                    text = hit.excerpt,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!badgeText.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.practiceFill,
                ) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.practiceInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}
