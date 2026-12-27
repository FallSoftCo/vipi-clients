import Foundation
import SwiftUI
import VipiCore

/// Single non-self participant projected onto a 1:1 or Group Chat fixed `92pt` Horizon header.
struct ParticipantHorizonMember: Equatable, Sendable {
    let userId: String
    let displayName: String
    var explicitPlaceId: String?
}

/// Pure deterministic policy for the fixed `92pt` Participant-Filtered Chat Horizon & tap-to-expand
/// Participant-Scoped Broadcasts deck across 1:1 and Group Chat threads.
enum ParticipantChatHorizonPolicy {
    nonisolated static let fixedHeightPt: CGFloat = 92

    nonisolated private static let curatedWorldPlaces: [String] = [
        "us/nyc/brooklyn/williamsburg",
        "jp/kyoto/higashiyama/gion",
        "ch/bernese_oberland/lauterbrunnen",
        "ma/marrakech/medina/jemaa",
        "pt/lisbon/alfama",
        "us/nyc/manhattan/soho",
        "ca/montreal/mile_end",
        "mx/cdmx/roma_norte",
        "us/portland",
        "us/la/santa_monica",
        "us/miami/south_beach",
        "au/sydney/manly/beachfront"
    ]

    nonisolated static func placeForParticipant(
        userId: String,
        explicitPlaceId: String? = nil
    ) -> String {
        if let raw = explicitPlaceId?.trimmingCharacters(in: .whitespacesAndNewlines),
            !raw.isEmpty
        {
            return HorizonFlattenedWorldPainter.normalizePlaceId(raw)
        }
        let hash = HorizonForegroundBuildingPlanner.seededHash64(
            token: "peer-place:\(userId.lowercased())",
            seed: 0
        )
        let idx = Int(hash % UInt64(curatedWorldPlaces.count))
        return curatedWorldPlaces[idx]
    }

    nonisolated static func avatarSlotForParticipant(userId: String) -> Int {
        let hash = HorizonForegroundBuildingPlanner.seededHash64(
            token: "peer-slot:\(userId.lowercased())",
            seed: 0
        )
        return Int(hash % 12)
    }

    nonisolated static func zoneForParticipant(
        userId: String,
        localMinuteOfDay: Int
    ) -> HorizonPresenceZone {
        let normMin = ((localMinuteOfDay % 1_440) + 1_440) % 1_440
        let hash = HorizonForegroundBuildingPlanner.seededHash64(
            token: "peer-zone:\(userId.lowercased())",
            seed: 0
        )
        let variant = Int(hash % 3)
        if normMin < 360 || normMin >= 1_365 { return .sleeping }
        if normMin < 570 {
            switch variant {
            case 0: return .cafe
            case 1: return .home
            default: return .park
            }
        }
        if normMin < 1_050 {
            switch variant {
            case 0: return .work
            case 1: return .study
            default: return .cafe
            }
        }
        switch variant {
        case 0: return .cafe
        case 1: return .park
        default: return .home
        }
    }

    nonisolated static func filterDeckToParticipants(
        deck: BroadcastDeckResult,
        allowedParticipantIds: Set<String>,
        selfUserId: String
    ) -> BroadcastDeckResult {
        var allowedNorm = Set(
            allowedParticipantIds
                .map { $0.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() }
                .filter { !$0.isEmpty }
        )
        allowedNorm.insert(selfUserId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased())

        let scopedCards = deck.cards.filter { card in
            guard
                let sender = DailyRitualMomentPolicy.senderId(for: card, selfUserId: nil)?
                    .trimmingCharacters(in: .whitespacesAndNewlines)
                    .lowercased()
            else { return false }
            return allowedNorm.contains(sender)
        }
        let scopedOrbs = deck.horizonPreview.topSenderOrbs.filter { orb in
            allowedNorm.contains(
                orb.senderId.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
            )
        }
        let preview = HorizonBroadcastPreview(
            count: scopedCards.count,
            rawItemCount: scopedCards.count,
            unseenCount: scopedOrbs.filter(\.hasUnseen).count,
            freshnessBand: deck.horizonPreview.freshnessBand,
            topSenderOrbs: scopedOrbs
        )
        return BroadcastDeckResult(
            activeRitualWindow: deck.activeRitualWindow,
            cards: scopedCards,
            horizonPreview: preview
        )
    }
}

/// Fixed slim `92pt` Participant-Filtered Chat Horizon header pinned inside 1:1 and Group Chat
/// threads (never collapses on message scroll). Supports 360° wrap-around drag panning and unfolds
/// on tap into the full-screen Participant-Scoped Broadcasts overlay (`Floor1BroadcastsView`).
struct ParticipantChatHorizonBannerView: View {
    let selfUserId: String
    let selfDisplayName: String
    let selfPlaceId: String
    let selfActiveBuildingId: String?
    let selfMirrorIdentity: MirrorIdentityDescriptor?
    let participants: [ParticipantHorizonMember]
    var broadcastsStore: BroadcastsLocalStore? = BroadcastsLocalStore.activeInstanceOrNull()

    @State private var expandedBroadcastsOpen = false
    @State private var focusedPeerId: String?

    var body: some View {
        if !participants.isEmpty {
            let nowDate = Date()
            let comps = Calendar.current.dateComponents([.hour, .minute], from: nowDate)
            let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
            let daySeed = Int64(nowDate.timeIntervalSince1970 / 86_400)

            let peerPlaceMap: [String: String] = Dictionary(
                uniqueKeysWithValues: participants.map { p in
                    (
                        p.userId.lowercased(),
                        ParticipantChatHorizonPolicy.placeForParticipant(
                            userId: p.userId,
                            explicitPlaceId: p.explicitPlaceId
                        )
                    )
                }
            )
            let horizonPeers: [HorizonPeerPresence] = participants.map { p in
                let normId = p.userId.lowercased()
                return HorizonPeerPresence(
                    peerId: normId,
                    displayName: p.displayName,
                    zone: ParticipantChatHorizonPolicy.zoneForParticipant(
                        userId: normId,
                        localMinuteOfDay: minuteOfDay
                    ),
                    avatarSlot: ParticipantChatHorizonPolicy.avatarSlotForParticipant(userId: normId)
                )
            }
            let peerPlaceIds = Array(Set(peerPlaceMap.values)).sorted()

            LivingHorizonCanvas(
                state: LivingHorizonUiState(
                    expandFraction: 0.24,
                    fullFillHeightPt: ParticipantChatHorizonPolicy.fixedHeightPt,
                    localMinuteOfDay: minuteOfDay,
                    peers: horizonPeers,
                    showInSpaceBroadcastStrip: false,
                    placeId: selfPlaceId,
                    peerPlaceIds: peerPlaceIds,
                    selfActiveBuildingId: selfActiveBuildingId,
                    selfMirrorIdentity: selfMirrorIdentity,
                    peerPlaceByPeerId: peerPlaceMap,
                    sessionSeed: daySeed,
                    fixedHeightPt: ParticipantChatHorizonPolicy.fixedHeightPt,
                    enableWrapAroundPan: true
                ),
                actions: LivingHorizonActions(
                    onPeerOrbTapped: { peerId in
                        VipiHaptics.selectionChanged()
                        focusedPeerId = peerId
                        expandedBroadcastsOpen = true
                    },
                    onToggleHorizonStage: {
                        VipiHaptics.selectionChanged()
                        focusedPeerId = horizonPeers.first?.peerId
                        expandedBroadcastsOpen = true
                    },
                    onCanvasTapped: {
                        VipiHaptics.selectionChanged()
                        focusedPeerId = horizonPeers.first?.peerId
                        expandedBroadcastsOpen = true
                    }
                )
            )
            .frame(maxWidth: .infinity)
            .frame(height: ParticipantChatHorizonPolicy.fixedHeightPt)
            .clipped()
            .overlay(alignment: .bottom) {
                Rectangle()
                    .fill(Color.black.opacity(0.10))
                    .frame(height: 0.75)
            }
            .accessibilityIdentifier("chat-participant-horizon-banner")
            .fullScreenCover(isPresented: $expandedBroadcastsOpen) {
                ParticipantScopedBroadcastsCoverView(
                    selfUserId: selfUserId,
                    selfDisplayName: selfDisplayName,
                    selfPlaceId: selfPlaceId,
                    horizonPeers: horizonPeers,
                    peerPlaceIds: peerPlaceIds,
                    initialFocusedSenderId: focusedPeerId,
                    broadcastsStore: broadcastsStore,
                    onClose: { expandedBroadcastsOpen = false }
                )
            }
        }
    }
}

private struct ParticipantScopedBroadcastsCoverView: View {
    let selfUserId: String
    let selfDisplayName: String
    let selfPlaceId: String
    let horizonPeers: [HorizonPeerPresence]
    let peerPlaceIds: [String]
    let initialFocusedSenderId: String?
    let broadcastsStore: BroadcastsLocalStore?
    let onClose: () -> Void

    var body: some View {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let rawDeck =
            broadcastsStore?.currentDeck(nowMs: nowMs)
            ?? BroadcastsDeckEngine.buildBroadcastDeck(
                records: [],
                nowMs: nowMs,
                localZoneId: TimeZone.current.identifier,
                selfUserId: selfUserId
            )
        let participantIds = Set(horizonPeers.map(\.peerId) + [selfUserId.lowercased()])
        let scopedDeck = ParticipantChatHorizonPolicy.filterDeckToParticipants(
            deck: rawDeck,
            allowedParticipantIds: participantIds,
            selfUserId: selfUserId
        )

        Floor1BroadcastsView(
            state: Floor1BroadcastsUiState(
                deck: scopedDeck,
                keepsakeLedger: broadcastsStore?.localState.ritualKeepsakes ?? RitualKeepsakeLedger(),
                selfUserId: selfUserId,
                nowMs: nowMs,
                initialFocusedSenderId: initialFocusedSenderId,
                horizonPeers: horizonPeers,
                placeId: selfPlaceId,
                peerPlaceIds: peerPlaceIds
            ),
            actions: Floor1BroadcastsActions(
                onReturnToHorizon: onClose,
                onCardSeen: { broadcastsStore?.markBroadcastSeen($0) },
                onPublishStatusNote: { rawText, emoji in
                    guard let store = broadcastsStore else { return }
                    let clean = store.sanitizeStatusDraft(rawText).text
                    publishLocal(
                        store: store,
                        content: .statusNote(StatusNotePayload(text: clean, moodEmoji: emoji))
                    )
                },
                onPublishVoicePostcard: { durationMs, waveform in
                    guard let store = broadcastsStore else { return }
                    let clamped = min(60_000, max(1_000, durationMs))
                    publishLocal(
                        store: store,
                        content: .voicePostcard(
                            VoicePostcardPayload(
                                mediaBlobId: UUID().uuidString.lowercased(),
                                mediaSha256: String(repeating: "0", count: 64),
                                mimeType: "audio/ogg",
                                durationMs: clamped,
                                waveformSamples: waveform.isEmpty ? [28, 52, 64, 41] : waveform,
                                transcriptHint: nil
                            )
                        )
                    )
                }
            )
        )
        .accessibilityIdentifier("chat-participant-scoped-broadcasts-modal")
        .simultaneousGesture(
            DragGesture(minimumDistance: 24)
                .onEnded { value in
                    if value.translation.height < -56
                        && abs(value.translation.height) > abs(value.translation.width)
                    {
                        onClose()
                    }
                }
        )
    }

    private func publishLocal(store: BroadcastsLocalStore, content: BroadcastInnerContent) {
        let ts = Int64(Date().timeIntervalSince1970 * 1_000)
        let envelope = BroadcastInnerEnvelope(
            broadcastId: UUID().uuidString.lowercased(),
            sentAtMs: ts,
            expiresAtMs: ts + Int64(BroadcastsPolicy.defaultTtlSeconds) * 1_000,
            audienceSubsetId: "circle.close",
            keyEpoch: 1,
            content: content
        )
        _ = store.ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId: selfUserId,
                senderDisplayName: selfDisplayName,
                envelope: envelope,
                receivedAtMs: ts,
                isSeen: true
            ),
            nowMs: ts
        )
    }
}
