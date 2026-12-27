import Foundation
import SwiftUI
import VipiCore

/// Fixed slim `92pt` Participant-Filtered Chat Horizon pinned at the top of 1:1 conversations
/// (never collapses on message scroll). Filtered strictly to `You + peer`, opening the full-screen
/// Participant-Scoped Broadcasts overlay on tap.
struct DirectParticipantHorizonHeaderView: View {
    let chat: ChatSession
    let peer: UUID
    let isMessageRequest: Bool
    let blocked: Bool

    var body: some View {
        if !isMessageRequest && !blocked {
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
            let selfId = chat.profile?.id.uuidString.lowercased() ?? "self"
            let rawSelfName = chat.profile?.display_name ?? ""
            let selfName = rawSelfName.isEmpty ? "You" : rawSelfName

            ParticipantChatHorizonBannerView(
                selfUserId: selfId,
                selfDisplayName: selfName,
                selfPlaceId: selfRoutine.neighborhoodId,
                selfActiveBuildingId: selfRoutine.buildingId,
                selfMirrorIdentity: selfIdentity,
                participants: [
                    ParticipantHorizonMember(
                        userId: peer.uuidString.lowercased(),
                        displayName: chat.name(peer)
                    )
                ]
            )
        }
    }
}
