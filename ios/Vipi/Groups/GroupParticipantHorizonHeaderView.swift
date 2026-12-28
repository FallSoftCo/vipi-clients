import Foundation
import SwiftUI
import VipiCore

@MainActor
func resolveGroupHorizonInputs(
    chat: ChatSession,
    group: GroupSnapshot?,
    selfAccount: UUID?,
    isActiveMember: Bool
) -> HorizonHeaderInputs {
    let meStore = MeSpaceStore.activeInstanceOrNull()
    let rhythm = meStore?.horizonRhythm ?? MeHorizonRhythmConfig()
    let nowDate = Date()
    let comps = Calendar.current.dateComponents([.hour, .minute, .weekday], from: nowDate)
    let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
    let isoDay = ((comps.weekday ?? 2) + 5) % 7 + 1
    let selfRoutine = MeRoutinePlacementResolver.resolve(
        config: rhythm,
        dayOfWeekIso1To7: isoDay,
        localMinuteOfDay: minuteOfDay,
        nowMs: Int64(nowDate.timeIntervalSince1970 * 1_000),
        activeOverride: meStore?.activeDailyOverride
    )
    let selfIdentity =
        MirrorLocalVault.shared.state.activeIdentity
        ?? MirrorLocalVault.shared.loadOrDefaultIdentity()
    let selfId = (selfAccount ?? chat.profile?.id)?.uuidString.lowercased() ?? "self"
    let rawSelfName = chat.profile?.display_name ?? ""
    let selfName = rawSelfName.isEmpty ? "You" : rawSelfName
    let participants: [ParticipantHorizonMember] =
        (isActiveMember ? group?.members ?? [] : [])
        .filter { $0.user_id != selfAccount && !chat.blockedPeers.contains($0.user_id) }
        .map { member in
            ParticipantHorizonMember(
                userId: member.user_id.uuidString.lowercased(),
                displayName: member.display_name.isEmpty
                    ? member.username : member.display_name
            )
        }
    return HorizonHeaderInputs(
        selfUserId: selfId,
        selfDisplayName: selfName,
        selfPlaceId: selfRoutine.neighborhoodId,
        selfActiveBuildingId: selfRoutine.buildingId,
        selfMirrorIdentity: selfIdentity,
        participants: participants
    )
}

/// Legacy wrapper kept for non-header call sites.
struct GroupParticipantHorizonHeaderView: View {
    let chat: ChatSession
    let group: GroupSnapshot?
    let selfAccount: UUID?
    let isActiveMember: Bool

    var body: some View {
        let inputs = resolveGroupHorizonInputs(
            chat: chat, group: group, selfAccount: selfAccount, isActiveMember: isActiveMember)
        if !inputs.participants.isEmpty {
            ParticipantChatHorizonBannerView(
                selfUserId: inputs.selfUserId,
                selfDisplayName: inputs.selfDisplayName,
                selfPlaceId: inputs.selfPlaceId,
                selfActiveBuildingId: inputs.selfActiveBuildingId,
                selfMirrorIdentity: inputs.selfMirrorIdentity,
                participants: inputs.participants,
                onPublishBroadcast: { content, store in
                    await CircleBroadcastPublisher.publish(
                        content: content, chat: chat, store: store,
                        selfId: inputs.selfUserId, selfName: inputs.selfDisplayName)
                },
                onSyncBroadcasts: { store in
                    await CircleBroadcastPublisher.sync(chat: chat, store: store, force: true)
                },
                onDownloadVoiceCiphertext: {
                    CircleBroadcastPublisher.makeVoiceCiphertextDownloader(for: chat)
                },
                onPublishRealVoicePostcard: { sourceURL, durationMs, waveform, store in
                    await CircleBroadcastPublisher.publishVoicePostcardMedia(
                        sourceURL: sourceURL, durationMs: durationMs, waveform: waveform,
                        chat: chat, store: store, selfId: inputs.selfUserId, selfName: inputs.selfDisplayName)
                },
                onRoutePrivateDmReply: { peerId, stub, store in
                    CircleBroadcastPublisher.dispatchPrivateDmReply(
                        peerId: peerId, stub: stub, chat: chat, store: store)
                }
            )
        }
    }
}
