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
 * Resolves self + non-blocked group member Horizon inputs for the unified Horizon-as-Header.
 * Returns an empty participants list cleanly when offline/empty so controls still render.
 */
@Composable
internal fun rememberGroupHorizonProps(
    chat: ChatSession,
    group: GroupSnapshot?,
    selfAccount: UUID?,
    isActiveMember: Boolean,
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
    val selfId = (selfAccount ?: chat.profile?.id)?.toString()?.lowercase() ?: "self"
    val selfName = chat.profile?.displayName?.ifBlank { "You" } ?: "You"
    val participants =
        remember(group?.members, selfAccount, chat.blockedPeers, isActiveMember) {
            if (!isActiveMember || group == null) emptyList()
            else
                group.members
                    .filter { it.id != selfAccount && it.id !in chat.blockedPeers }
                    .map { member ->
                        ParticipantHorizonMember(
                            userId = member.id.toString().lowercase(),
                            displayName = member.name.ifBlank { member.username },
                        )
                    }
        }
    return Triple(
        Triple(selfId, selfName, selfRoutine.neighborhoodId),
        Pair(selfRoutine.buildingId, selfIdentity),
        participants,
    )
}

@Composable
internal fun GroupParticipantHorizonHeader(
    chat: ChatSession,
    group: GroupSnapshot?,
    selfAccount: UUID?,
    isActiveMember: Boolean,
    pageIndex: Int = 0,
) {
    if (pageIndex != co.fallsoft.vipi.chat.ChatArtifactPage.CHAT.index) return
    val (selfMeta, selfScene, participants) =
        rememberGroupHorizonProps(chat, group, selfAccount, isActiveMember)
    if (participants.isEmpty()) return

    val bStore = co.fallsoft.vipi.broadcasts.BroadcastsLocalStore.activeInstanceOrNull()
    ParticipantChatHorizonBanner(
        selfUserId = selfMeta.first,
        selfDisplayName = selfMeta.second,
        selfPlaceId = selfMeta.third,
        selfActiveBuildingId = selfScene.first,
        selfMirrorIdentity = selfScene.second,
        participants = participants,
        broadcastHooks =
            co.fallsoft.vipi.broadcasts.ParticipantBroadcastHooks(
                store = bStore,
                onSyncIncoming = {
                    bStore?.let {
                        co.fallsoft.vipi.chat.CircleBroadcastPublisher.syncIncoming(
                            chat,
                            it,
                            force = true,
                        )
                    }
                },
                onPublish = { content ->
                    bStore?.let {
                        co.fallsoft.vipi.chat.CircleBroadcastPublisher.publish(
                            chat = chat,
                            store = it,
                            selfId = selfMeta.first,
                            selfName = selfMeta.second,
                            content = content,
                        )
                    }
                },
            ),
    )
}
