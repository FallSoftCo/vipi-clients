package co.fallsoft.vipi.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LockClock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.mediaradio.LiveRadioPresenceState
import co.fallsoft.vipi.mediaradio.MediaLinkProvider
import co.fallsoft.vipi.mediaradio.MediaQueueItem
import co.fallsoft.vipi.mediaradio.MusicProviderPreference
import co.fallsoft.vipi.mediaradio.SpotifySessionState
import co.fallsoft.vipi.mediaradio.ThreadMediaQueues
import co.fallsoft.vipi.mediaradio.YouTubeWatchVideosPlanner
import co.fallsoft.vipi.ui.VipiPalette

@Composable
internal fun ThreadPlansAndPlayPane(
    state: ThreadRightwardFlowUiState,
    palette: VipiPalette,
    onSelectPlanAction: (ThreadPlanPlayActionKind) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("thread-pane-plans"),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.floor0_plans_trip_wayfinder_title),
                    color = palette.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plans_wayfind_cta),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.WAYFIND)
                    }
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plans_share_eta_cta),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.SHARE_ETA)
                    }
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plans_check_in_cta),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.ARRIVAL_CHECK_IN)
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
        }

        item {
            Text(
                text = stringResource(R.string.floor0_plans_coordination_title),
                color = palette.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (state.planItems.isNotEmpty()) {
            items(state.planItems, key = { it.id }) { card ->
                FlatPlanRow(card, palette) { onSelectPlanAction(card.kind) }
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plus_tile_checklist),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.CHECKLISTS)
                    }
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plus_tile_tab_split),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.TAB_SPLIT)
                    }
                }
            }
        }

        item {
            HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
            Spacer(Modifier.height(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.floor0_plans_play_title),
                    color = palette.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plus_tile_party_games),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.PARTY_GAMES)
                    }
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plus_tile_lucky_envelope),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.LUCKY_ENVELOPE)
                    }
                    FlatActionLink(
                        label = stringResource(R.string.floor0_plans_avatar_gift_cta),
                        palette = palette,
                    ) {
                        onSelectPlanAction(ThreadPlanPlayActionKind.GIFT_AVATAR_PACK)
                    }
                }
            }
        }
    }
}

@Composable
private fun FlatActionLink(
    label: String,
    palette: VipiPalette,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        color = palette.action,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 6.dp, horizontal = 4.dp),
    )
}

@Composable
private fun FlatPlanRow(
    card: ThreadPlanCardItem,
    palette: VipiPalette,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = card.title,
                    color = palette.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(text = card.subtitle, color = palette.secondary, fontSize = 13.sp)
            }
            card.activeBadgeText?.let { meta ->
                Text(text = meta, color = palette.secondary, fontSize = 13.sp)
            }
        }
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    }
}

@Composable
internal fun ThreadMediaRadioCapsulesPane(
    state: ThreadRightwardFlowUiState,
    controller: ThreadRightwardFlowController,
    queues: ThreadMediaQueues,
    radioPresence: LiveRadioPresenceState,
    palette: VipiPalette,
    actions: ThreadRightwardFlowActions,
) {
    val youtubePlan =
        remember(queues.youtubeQueue, queues.youtubeCursor) {
            YouTubeWatchVideosPlanner.planFromQueue(
                queues.youtubeQueue,
                queues.youtubeCursor?.itemId,
            )
        }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("thread-pane-media"),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (radioPresence.activeCount > 0) {
            item {
                AmbientLiveRadioPresenceBanner(
                    presence = radioPresence,
                    palette = palette,
                    onTuneIn = {
                        controller
                            .tuneInLiveRadio(state, queues, radioPresence)
                            ?.let(actions.onTuneInLiveRadio)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
            }
        }

        if (
            state.musicProvider == MusicProviderPreference.SPOTIFY &&
                state.spotifySessionState == SpotifySessionState.RECONNECT_REQUIRED
        ) {
            item {
                FlatActionLink(
                    label = stringResource(R.string.floor0_media_spotify_reconnect),
                    palette = palette,
                    onClick = actions.onReconnectSpotify,
                )
            }
        }

        item {
            Text(
                text = stringResource(R.string.floor0_media_music_queue_title),
                color = palette.ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (queues.musicQueue.isEmpty() && queues.youtubeQueue.isEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.floor0_media_queue_empty),
                    color = palette.secondary,
                    fontSize = 14.sp,
                )
            }
        } else {
            items(queues.musicQueue, key = { it.itemId }) { item ->
                FlatMediaQueueRow(
                    item = item,
                    isActiveCursor = queues.musicCursor?.itemId == item.itemId,
                    listenerCount = radioPresence.avatarsByItemId[item.itemId]?.size ?: 0,
                    palette = palette,
                    onPlayFromHere = {
                        controller.playMusicFromHere(state, queues, item.itemId)?.let {
                            (res, sp, ap) ->
                            actions.onPlayMusicFromHere(res, sp, ap)
                        }
                    },
                )
            }
        }

        if (queues.youtubeQueue.isNotEmpty()) {
            item {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.floor0_media_youtube_queue_title),
                        color = palette.ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    youtubePlan?.let { plan ->
                        FlatActionLink(
                            label = stringResource(R.string.floor0_media_youtube_sequence_cta),
                            palette = palette,
                        ) {
                            actions.onSequenceYouTubeQueue(plan)
                        }
                    }
                }
            }
            items(queues.youtubeQueue, key = { it.itemId }) { item ->
                FlatMediaQueueRow(
                    item = item,
                    isActiveCursor = queues.youtubeCursor?.itemId == item.itemId,
                    listenerCount = 0,
                    palette = palette,
                    onPlayFromHere = {
                        controller.playYouTubeFromHere(state, queues, item.itemId)?.let {
                            (res, plan) ->
                            actions.onPlayYouTubeFromHere(res, plan)
                        }
                    },
                )
            }
        }

        if (state.capsulesAndFieldNotes.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.floor0_capsules_section_title),
                    color = palette.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(state.capsulesAndFieldNotes, key = { it.id }) { capsule ->
                FlatCapsuleOrFieldNoteRow(capsule, palette) {
                    actions.onOpenCapsuleOrFieldNote(capsule)
                }
            }
        }

        if (state.keepsakesAndFiles.isNotEmpty()) {
            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.floor0_keepsakes_section_title),
                    color = palette.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            items(state.keepsakesAndFiles, key = { it.id }) { fileItem ->
                Column(
                    modifier =
                        Modifier.fillMaxWidth().clickable {
                            actions.onOpenKeepsakeOrFile(fileItem)
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(fileItem.title, color = palette.ink, fontSize = 15.sp)
                        Text(fileItem.metaLabel, color = palette.secondary, fontSize = 13.sp)
                    }
                    HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
                }
            }
        }
    }
}

private fun humanProviderName(provider: MediaLinkProvider): String =
    when (provider) {
        MediaLinkProvider.SPOTIFY -> "Spotify"
        MediaLinkProvider.APPLE_MUSIC -> "Apple Music"
        MediaLinkProvider.YOUTUBE -> "YouTube"
    }

@Composable
private fun FlatMediaQueueRow(
    item: MediaQueueItem,
    isActiveCursor: Boolean,
    listenerCount: Int,
    palette: VipiPalette,
    onPlayFromHere: () -> Unit,
) {
    val title = item.e2eeMetadata?.title ?: item.link.providerTrackId
    val subtitle =
        listOfNotNull(item.e2eeMetadata?.artist, humanProviderName(item.link.provider))
            .joinToString(" · ")

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clickable(onClick = onPlayFromHere)
                .testTag("media-queue-item-${item.itemId}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isActiveCursor) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(palette.action))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = palette.ink,
                    fontSize = 15.sp,
                    fontWeight = if (isActiveCursor) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (listenerCount > 0) "$subtitle · $listenerCount" else subtitle,
                    color = palette.secondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = stringResource(R.string.floor0_media_play_from_here),
                color = palette.action,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    }
}

@Composable
private fun FlatCapsuleOrFieldNoteRow(
    item: ThreadCapsuleOrFieldNoteItem,
    palette: VipiPalette,
    onClick: () -> Unit,
) {
    val actionText =
        when {
            item.isFieldNote -> stringResource(R.string.floor0_field_note_wayfind_cta)
            item.isUnlocked -> stringResource(R.string.floor0_capsule_unlocked_badge)
            else -> stringResource(R.string.floor0_capsule_locked_badge)
        }

    Column(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector =
                    when {
                        item.isFieldNote -> Icons.Outlined.Explore
                        item.isUnlocked -> Icons.Outlined.LockOpen
                        else -> Icons.Outlined.LockClock
                    },
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(18.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    color = palette.ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(text = item.subtitle, color = palette.secondary, fontSize = 13.sp)
            }
            Text(
                text = actionText,
                color =
                    if (item.isFieldNote || item.isUnlocked) palette.action else palette.secondary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        HorizontalDivider(color = palette.separator, thickness = 0.75.dp)
    }
}
