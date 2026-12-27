package co.fallsoft.vipi.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonBanner
import co.fallsoft.vipi.broadcasts.ParticipantHorizonMember
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mirror.MirrorLocalVault
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/**
 * Fixed slim `92dp` Participant-Filtered Chat Horizon pinned at the top of 1:1 conversations
 * (never collapses on message scroll). Filtered strictly to `You + peer`, opening the full-screen
 * Participant-Scoped Broadcasts overlay on tap.
 */
@Composable
internal fun DirectParticipantHorizonHeader(
    chat: ChatSession,
    peer: UUID,
    isMessageRequest: Boolean,
    blocked: Boolean,
    compactLandscapeIme: Boolean = false,
    pageIndex: Int = 0,
    voicePlayback: co.fallsoft.vipi.media.VoiceNotePlaybackController? = null,
) {
    voicePlayback?.let { co.fallsoft.vipi.media.VoiceNoteMiniPlayerBar(controller = it) }
    if (pageIndex != ChatArtifactPage.CHAT.index) return
    if (isMessageRequest || blocked || compactLandscapeIme) return
    val context = LocalContext.current
    val meStore = MeSpaceStore.activeInstanceOrNull()
    val rhythm = meStore?.horizonRhythm ?: MeHorizonRhythmConfig()
    val now = LocalTime.now()
    val isoDay = LocalDate.now().dayOfWeek.value
    val selfRoutine =
        MeRoutinePlacementResolver.resolve(
            config = rhythm,
            dayOfWeekIso1To7 = isoDay,
            localMinuteOfDay = now.hour * 60 + now.minute,
            nowMs = System.currentTimeMillis(),
            activeOverride = meStore?.activeDailyOverride,
        )
    val mirrorVault = remember(context) { MirrorLocalVault.instance(context) }
    val selfIdentity =
        mirrorVault.stateFlow.value.activeIdentity ?: mirrorVault.loadOrDefaultIdentity()
    val peerProfile = chat.contacts[peer]
    val peerName =
        peerProfile?.displayName?.ifBlank { peerProfile.username } ?: peer.toString().take(6)
    val selfId = chat.profile?.id?.toString()?.lowercase() ?: "self"
    val selfName = chat.profile?.displayName?.ifBlank { "You" } ?: "You"

    ParticipantChatHorizonBanner(
        selfUserId = selfId,
        selfDisplayName = selfName,
        selfPlaceId = selfRoutine.neighborhoodId,
        selfActiveBuildingId = selfRoutine.buildingId,
        selfMirrorIdentity = selfIdentity,
        participants =
            listOf(
                ParticipantHorizonMember(
                    userId = peer.toString().lowercase(),
                    displayName = peerName,
                )
            ),
    )
}
