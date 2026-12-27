import Foundation
import SwiftUI
import VipiCore

/// Fixed slim `92pt` Participant-Filtered Chat Horizon pinned at the top of Group Chat threads
/// (never collapses on message scroll). Filtered strictly to the group's non-blocked members with
/// seamless 360° wrap-around panning and tap-to-expand Participant-Scoped Broadcasts.
struct GroupParticipantHorizonHeaderView: View {
    let chat: ChatSession
    let group: GroupSnapshot?
    let selfAccount: UUID?
    let isActiveMember: Bool

    var body: some View {
        if isActiveMember, let activeGroup = group {
            let participants = activeGroup.members
                .filter { $0.user_id != selfAccount && !chat.blockedPeers.contains($0.user_id) }
                .map { member in
                    ParticipantHorizonMember(
                        userId: member.user_id.uuidString.lowercased(),
                        displayName: member.display_name.isEmpty
                            ? member.username : member.display_name
                    )
                }
            if !participants.isEmpty {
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

                ParticipantChatHorizonBannerView(
                    selfUserId: selfId,
                    selfDisplayName: selfName,
                    selfPlaceId: selfRoutine.neighborhoodId,
                    selfActiveBuildingId: selfRoutine.buildingId,
                    selfMirrorIdentity: selfIdentity,
                    participants: participants
                )
            }
        }
    }
}
