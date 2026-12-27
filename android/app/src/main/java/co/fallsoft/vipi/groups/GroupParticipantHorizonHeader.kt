package co.fallsoft.vipi.groups

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonBanner
import co.fallsoft.vipi.broadcasts.ParticipantHorizonMember
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.horizon.MeRoutinePlacementResolver
import co.fallsoft.vipi.mebot.MeHorizonRhythmConfig
import co.fallsoft.vipi.mebot.MeSpaceStore
import co.fallsoft.vipi.mirror.MirrorLocalVault
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/**
 * Fixed slim `92dp` Participant-Filtered Chat Horizon pinned at the top of Group Chat threads
 * (never collapses on message scroll). Filtered strictly to the group's non-blocked members with
 * seamless 360° wrap-around panning and tap-to-expand Participant-Scoped Broadcasts.
 */
@Composable
internal fun GroupParticipantHorizonHeader(
    chat: ChatSession,
    group: GroupSnapshot?,
    selfAccount: UUID?,
    isActiveMember: Boolean,
    pageIndex: Int = 0,
) {
    if (pageIndex != co.fallsoft.vipi.chat.ChatArtifactPage.CHAT.index) return
    val activeGroup = group ?: return
    if (!isActiveMember) return
    val participants =
        remember(activeGroup.members, selfAccount, chat.blockedPeers) {
            activeGroup.members
                .filter { it.id != selfAccount && it.id !in chat.blockedPeers }
                .map { member ->
                    ParticipantHorizonMember(
                        userId = member.id.toString().lowercase(),
                        displayName = member.name.ifBlank { member.username },
                    )
                }
        }
    if (participants.isEmpty()) return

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
    val selfId = (selfAccount ?: chat.profile?.id)?.toString()?.lowercase() ?: "self"
    val selfName = chat.profile?.displayName?.ifBlank { "You" } ?: "You"

    ParticipantChatHorizonBanner(
        selfUserId = selfId,
        selfDisplayName = selfName,
        selfPlaceId = selfRoutine.neighborhoodId,
        selfActiveBuildingId = selfRoutine.buildingId,
        selfMirrorIdentity = selfIdentity,
        participants = participants,
    )
}
