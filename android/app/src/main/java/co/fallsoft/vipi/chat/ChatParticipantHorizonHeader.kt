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
 * Resolves the self + peer Horizon inputs for a 1:1 thread and delegates to the unified
 * [co.fallsoft.vipi.broadcasts.ParticipantChatHorizonHeader] stage. Always renders even if the
 * thread is blocked or a message request so header navigation controls NEVER disappear.
 */
@Composable
internal fun rememberDirectHorizonProps(
    chat: ChatSession,
    peer: UUID,
    isMessageRequest: Boolean,
    blocked: Boolean,
): Triple<
    Triple<String, String, String>,
    Pair<String?, co.fallsoft.vipi.mirror.MirrorIdentityDescriptor?>,
    List<ParticipantHorizonMember>,
> {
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
    val peerWhisper =
        if (!blocked && !isMessageRequest && !chat.isGuest) {
            rememberPeerWhisperPill(
                chat = chat,
                peer = peer,
                peerName = peerName,
                enabled = true,
            )
        } else {
            null
        }
    val peerInQuietHours =
        peerWhisper?.isVisible == true && peerWhisper.reason != "peer_routine_focus"
    val peerInFocus = peerWhisper?.isVisible == true && peerWhisper.reason == "peer_routine_focus"
    val participants =
        if (isMessageRequest || blocked) emptyList()
        else
            listOf(
                ParticipantHorizonMember(
                    userId = peer.toString().lowercase(),
                    displayName = peerName,
                    isInQuietHours = peerInQuietHours,
                    isInFocus = peerInFocus,
                    quietLabel =
                        if (peerWhisper?.isVisible == true) peerWhisper.localizedClockLabel
                        else null,
                )
            )
    return Triple(
        Triple(selfId, selfName, selfRoutine.neighborhoodId),
        Pair(selfRoutine.buildingId, selfIdentity),
        participants,
    )
}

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
    val (selfMeta, selfScene, participants) =
        rememberDirectHorizonProps(chat, peer, isMessageRequest, blocked)
    val voiceScope = androidx.compose.runtime.rememberCoroutineScope()
    val broadcastHooks =
        rememberParticipantBroadcastHooks(
            context = LocalContext.current,
            chat = chat,
            selfId = selfMeta.first,
            selfName = selfMeta.second,
            scope = voiceScope,
        )
    ParticipantChatHorizonBanner(
        selfUserId = selfMeta.first,
        selfDisplayName = selfMeta.second,
        selfPlaceId = selfMeta.third,
        selfActiveBuildingId = selfScene.first,
        selfMirrorIdentity = selfScene.second,
        participants = participants,
        broadcastHooks = broadcastHooks,
    )
}
