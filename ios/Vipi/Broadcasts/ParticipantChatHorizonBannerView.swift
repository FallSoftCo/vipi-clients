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
    nonisolated static let headerContentHeightPt: CGFloat = 116
    nonisolated static let headerScrimHeightPt: CGFloat = 48
    nonisolated static let headerScrimTopAlpha: Double = 0.30
    nonisolated static let headerPillSurfaceAlpha: Double = 0.88
    nonisolated static let alwaysRenderHeaderWhenEmpty: Bool = true

    /// Ensures floating header chrome taps NEVER leak through to open Participant Broadcasts.
    nonisolated static func shouldOpenBroadcastsFromTap(hitFloatingChrome: Bool) -> Bool {
        !hitFloatingChrome
    }

    /// Always renders the Horizon-as-Header even when a thread temporarily has 0 other peers.
    nonisolated static func shouldRenderHeader(participantCount: Int) -> Bool {
        alwaysRenderHeaderWhenEmpty || participantCount > 0
    }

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

/// Unified full-bleed **Horizon-as-Header** stage for 1:1 and Group Chat threads on iOS:
/// - Sky extends seamlessly behind the status bar / top safe area.
/// - Fixed `116pt` content stage below the status bar (never collapses on message scroll).
/// - Subtle top atmospheric gradient scrim (`0.22 -> clear` over `44pt`) keeps chrome legible on
///   bright day, golden-hour, AND night skies.
/// - Floating frosted warm-paper/glass controls sit in a sibling overlay above the canvas so taps
///   on Back / Identity / Action pills NEVER leak into Participant-Scoped Broadcasts.
/// - Always renders even if `participants` is empty so navigation controls NEVER disappear.
struct ParticipantChatHorizonHeaderView<BackContent: View, IdentityContent: View, TrailingContent: View>: View {
    let selfUserId: String
    let selfDisplayName: String
    let selfPlaceId: String
    let selfActiveBuildingId: String?
    let selfMirrorIdentity: MirrorIdentityDescriptor?
    let participants: [ParticipantHorizonMember]
    var broadcastsStore: BroadcastsLocalStore? = BroadcastsLocalStore.activeInstanceOrNull()
    var onPublishBroadcast: (@MainActor @Sendable (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)? = nil
    var onSyncBroadcasts: (@MainActor (BroadcastsLocalStore) async -> Void)? = nil
    var onDownloadVoiceCiphertext: (@MainActor () -> (@Sendable (MediaPart, URL) async throws -> Void)?)? = nil
    var onPublishRealVoicePostcard: (@MainActor @Sendable (URL, Int64, [Int], BroadcastsLocalStore) async -> Void)? =
        nil
    var onRoutePrivateDmReply: (@MainActor (String, BroadcastDmReplyStub, BroadcastsLocalStore) -> Void)? = nil
    @ViewBuilder let backControl: () -> BackContent
    @ViewBuilder let identityControl: () -> IdentityContent
    @ViewBuilder let trailingControls: () -> TrailingContent

    @State private var expandedBroadcastsOpen = false
    @State private var focusedPeerId: String?
    @State private var activeRitualSheet: DailyRitualSheetPresentation?

    private static var currentTopSafeAreaInset: CGFloat {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeWindow =
            scenes.flatMap(\.windows).first(where: \.isKeyWindow)
            ?? scenes.flatMap(\.windows).first
        return activeWindow?.safeAreaInsets.top ?? 20
    }

    var body: some View {
        let topInset = Self.currentTopSafeAreaInset
        let totalHeight = topInset + ParticipantChatHorizonPolicy.headerContentHeightPt
        let nowDate = Date()
        let comps = Calendar.current.dateComponents([.hour, .minute], from: nowDate)
        let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        let daySeed = Int64(nowDate.timeIntervalSince1970 / 86_400)
        let ritualWindow = DailyRitualMomentPolicy.activeRitualWindow(
            nowMs: Int64(nowDate.timeIntervalSince1970 * 1_000),
            localZoneId: TimeZone.current.identifier
        )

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

        ZStack(alignment: .top) {
            LivingHorizonCanvas(
                state: LivingHorizonUiState(
                    expandFraction: 0.30,
                    fullFillHeightPt: totalHeight,
                    localMinuteOfDay: minuteOfDay,
                    activeRitualWindow: ritualWindow.isActive,
                    peers: horizonPeers,
                    showInSpaceBroadcastStrip: false,
                    placeId: selfPlaceId,
                    peerPlaceIds: peerPlaceIds,
                    selfActiveBuildingId: selfActiveBuildingId,
                    selfMirrorIdentity: selfMirrorIdentity,
                    peerPlaceByPeerId: peerPlaceMap,
                    sessionSeed: daySeed,
                    fixedHeightPt: totalHeight,
                    enableWrapAroundPan: true
                ),
                actions: LivingHorizonActions(
                    onPeerOrbTapped: { peerId in
                        if ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(
                            hitFloatingChrome: false
                        ) {
                            VipiHaptics.selectionChanged()
                            focusedPeerId = peerId
                            expandedBroadcastsOpen = true
                        }
                    },
                    onToggleHorizonStage: {
                        if ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(
                            hitFloatingChrome: false
                        ) {
                            VipiHaptics.selectionChanged()
                            focusedPeerId = horizonPeers.first?.peerId
                            expandedBroadcastsOpen = true
                        }
                    },
                    onCanvasTapped: {
                        if ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(
                            hitFloatingChrome: false
                        ) {
                            VipiHaptics.selectionChanged()
                            focusedPeerId = horizonPeers.first?.peerId
                            expandedBroadcastsOpen = true
                        }
                    },
                    onLampTapped: {
                        activeRitualSheet = .current(for: minuteOfDay)
                    }
                )
            )
            .frame(maxWidth: .infinity)
            .frame(height: totalHeight)
            .clipped()
            .accessibilityIdentifier("chat-participant-horizon-banner")

            // Subtle top atmospheric scrim for crisp status-bar & floating pill contrast.
            LinearGradient(
                colors: [
                    Color.black.opacity(ParticipantChatHorizonPolicy.headerScrimTopAlpha),
                    Color.clear
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(maxWidth: .infinity)
            .frame(height: topInset + ParticipantChatHorizonPolicy.headerScrimHeightPt)
            .allowsHitTesting(false)

            // Floating frosted warm-paper/glass controls directly on top of the Horizon sky.
            HStack(spacing: 6) {
                backControl()
                identityControl()
                Spacer(minLength: 4)
                HorizonFloatingPillCapsule(content: trailingControls)
            }
            .padding(.horizontal, 10)
            .padding(.top, topInset + 6)
            .frame(maxWidth: .infinity, alignment: .top)
        }
        .frame(maxWidth: .infinity)
        .frame(height: totalHeight)
        .overlay(alignment: .bottom) {
            Rectangle()
                .fill(Color.black.opacity(0.12))
                .frame(height: 0.75)
        }
        .sheet(item: $activeRitualSheet) { presentation in
            DailyRitualMomentSheet(
                initialKind: presentation.kind,
                initialSceneId: presentation.sceneId,
                broadcastsStore: broadcastsStore,
                onPublishRitual: onPublishBroadcast.map { publish in
                    { @MainActor @Sendable content, store in
                        await publish(content, store)
                    }
                }
            )
        }
        .fullScreenCover(isPresented: $expandedBroadcastsOpen) {
            ParticipantScopedBroadcastsCoverView(
                selfUserId: selfUserId,
                selfDisplayName: selfDisplayName,
                selfPlaceId: selfPlaceId,
                horizonPeers: horizonPeers,
                peerPlaceIds: peerPlaceIds,
                initialFocusedSenderId: focusedPeerId,
                broadcastsStore: broadcastsStore,
                onPublishBroadcast: onPublishBroadcast,
                onSyncBroadcasts: onSyncBroadcasts,
                onDownloadVoiceCiphertext: onDownloadVoiceCiphertext,
                onPublishRealVoicePostcard: onPublishRealVoicePostcard,
                onRoutePrivateDmReply: onRoutePrivateDmReply,
                onClose: { expandedBroadcastsOpen = false }
            )
        }
    }
}

struct HorizonFloatingBackButton: View {
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "chevron.left")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(VipiDesign.ink)
                .frame(width: 36, height: 36)
                .background(
                    VipiDesign.surface.opacity(ParticipantChatHorizonPolicy.headerPillSurfaceAlpha),
                    in: Circle()
                )
                .overlay(
                    Circle().strokeBorder(Color.white.opacity(0.50), lineWidth: 0.75)
                )
                .shadow(color: Color.black.opacity(0.16), radius: 4, x: 0, y: 1.5)
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Back")
        .accessibilityIdentifier("conversation-back")
    }
}

struct HorizonFloatingIdentityPill<Content: View>: View {
    var hasSubtitle: Bool = false
    let action: () -> Void
    @ViewBuilder let content: () -> Content

    var body: some View {
        Button(action: action) {
            HStack(spacing: 6) {
                content()
            }
            .padding(.leading, 5)
            .padding(.trailing, 11)
            .frame(height: hasSubtitle ? 40 : 36)
            .background(
                VipiDesign.surface.opacity(ParticipantChatHorizonPolicy.headerPillSurfaceAlpha),
                in: Capsule()
            )
            .overlay(
                Capsule().strokeBorder(Color.white.opacity(0.50), lineWidth: 0.75)
            )
            .shadow(color: Color.black.opacity(0.16), radius: 4, x: 0, y: 1.5)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("conversation-identity-pill")
    }
}

struct HorizonFloatingPillCapsule<Content: View>: View {
    @ViewBuilder let content: () -> Content

    var body: some View {
        HStack(spacing: 0) {
            content()
        }
        .padding(.horizontal, 4)
        .frame(height: 36)
        .background(
            VipiDesign.surface.opacity(ParticipantChatHorizonPolicy.headerPillSurfaceAlpha),
            in: Capsule()
        )
        .overlay(
            Capsule().strokeBorder(Color.white.opacity(0.50), lineWidth: 0.75)
        )
        .shadow(color: Color.black.opacity(0.16), radius: 4, x: 0, y: 1.5)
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
    var onPublishBroadcast: (@MainActor @Sendable (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)? = nil
    var onSyncBroadcasts: (@MainActor (BroadcastsLocalStore) async -> Void)? = nil
    var onDownloadVoiceCiphertext: (@MainActor () -> (@Sendable (MediaPart, URL) async throws -> Void)?)? = nil
    var onPublishRealVoicePostcard: (@MainActor @Sendable (URL, Int64, [Int], BroadcastsLocalStore) async -> Void)? =
        nil
    var onRoutePrivateDmReply: (@MainActor (String, BroadcastDmReplyStub, BroadcastsLocalStore) -> Void)? = nil

    @State private var expandedBroadcastsOpen = false
    @State private var focusedPeerId: String?
    @State private var activeRitualSheet: DailyRitualSheetPresentation?

    var body: some View {
        if !participants.isEmpty {
            let nowDate = Date()
            let comps = Calendar.current.dateComponents([.hour, .minute], from: nowDate)
            let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
            let daySeed = Int64(nowDate.timeIntervalSince1970 / 86_400)
            let ritualWindow = DailyRitualMomentPolicy.activeRitualWindow(
                nowMs: Int64(nowDate.timeIntervalSince1970 * 1_000),
                localZoneId: TimeZone.current.identifier
            )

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
                    activeRitualWindow: ritualWindow.isActive,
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
                    },
                    onLampTapped: {
                        activeRitualSheet = .current(for: minuteOfDay)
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
            .sheet(item: $activeRitualSheet) { presentation in
                DailyRitualMomentSheet(
                    initialKind: presentation.kind,
                    initialSceneId: presentation.sceneId,
                    broadcastsStore: broadcastsStore,
                    onPublishRitual: onPublishBroadcast.map { publish in
                        { @MainActor @Sendable content, store in
                            await publish(content, store)
                        }
                    }
                )
            }
            .fullScreenCover(isPresented: $expandedBroadcastsOpen) {
                ParticipantScopedBroadcastsCoverView(
                    selfUserId: selfUserId,
                    selfDisplayName: selfDisplayName,
                    selfPlaceId: selfPlaceId,
                    horizonPeers: horizonPeers,
                    peerPlaceIds: peerPlaceIds,
                    initialFocusedSenderId: focusedPeerId,
                    broadcastsStore: broadcastsStore,
                    onPublishBroadcast: onPublishBroadcast,
                    onSyncBroadcasts: onSyncBroadcasts,
                    onDownloadVoiceCiphertext: onDownloadVoiceCiphertext,
                    onPublishRealVoicePostcard: onPublishRealVoicePostcard,
                    onRoutePrivateDmReply: onRoutePrivateDmReply,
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
    var onPublishBroadcast: (@MainActor @Sendable (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)? = nil
    var onSyncBroadcasts: (@MainActor (BroadcastsLocalStore) async -> Void)? = nil
    var onDownloadVoiceCiphertext: (@MainActor () -> (@Sendable (MediaPart, URL) async throws -> Void)?)? = nil
    var onPublishRealVoicePostcard: (@MainActor @Sendable (URL, Int64, [Int], BroadcastsLocalStore) async -> Void)? =
        nil
    var onRoutePrivateDmReply: (@MainActor (String, BroadcastDmReplyStub, BroadcastsLocalStore) -> Void)? = nil
    let onClose: () -> Void
    @State private var voicePlayer = BroadcastVoicePostcardPlayer()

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
                playingVoiceBroadcastId: voicePlayer.playingBroadcastId,
                initialFocusedSenderId: initialFocusedSenderId,
                horizonPeers: horizonPeers,
                placeId: selfPlaceId,
                peerPlaceIds: peerPlaceIds,
                syncError: voicePlayer.lastError ?? broadcastsStore?.lastSyncError
            ),
            actions: Floor1BroadcastsActions(
                onReturnToHorizon: {
                    voicePlayer.stop()
                    onClose()
                },
                onCardSeen: { broadcastsStore?.markBroadcastSeen($0) },
                onSendPrivateDmReply: { broadcastId, replyText in
                    guard let store = broadcastsStore else { return }
                    _ = store.routePrivateDmReply(broadcastId: broadcastId, replyText: replyText) { peerId, stub in
                        onRoutePrivateDmReply?(peerId, stub, store)
                    }
                },
                onToggleVoicePlayback: { broadcastId in
                    guard let store = broadcastsStore,
                        let record = store.localState.activePayloads.values.first(where: {
                            $0.envelope.broadcastId == broadcastId
                        }),
                        case .voicePostcard(let postcard) = record.envelope.content
                    else { return }
                    voicePlayer.toggleOrDownloadAndPlay(
                        broadcastId: broadcastId,
                        postcard: postcard,
                        downloadCiphertext: onDownloadVoiceCiphertext?()
                    )
                },
                onPublishStatusNote: { rawText, emoji in
                    guard let store = broadcastsStore else { return }
                    let clean = store.sanitizeStatusDraft(rawText).text
                    let content = BroadcastInnerContent.statusNote(
                        StatusNotePayload(text: clean, moodEmoji: emoji))
                    publish(content: content, to: store)
                },
                onPublishVoicePostcard: { _, _ in
                    broadcastsStore?.setLastSyncError("voice_recording_required")
                },
                onPublishVoicePostcardMedia: { sourceURL, durationMs, waveform in
                    guard let store = broadcastsStore else {
                        try? FileManager.default.removeItem(at: sourceURL)
                        return
                    }
                    let clamped = min(max(durationMs, 1_000), BroadcastsPolicy.maxVoicePostcardDurationMs)
                    let samples = Array(
                        (waveform.isEmpty ? [24, 48, 36] : waveform)
                            .prefix(BroadcastsPolicy.maxVoiceWaveformSamples))
                    Task { @MainActor in
                        defer { try? FileManager.default.removeItem(at: sourceURL) }
                        if let onPublishRealVoicePostcard {
                            await onPublishRealVoicePostcard(sourceURL, clamped, samples, store)
                            return
                        }
                        if !horizonPeers.isEmpty {
                            store.setLastSyncError("broadcast_transport_unavailable")
                            return
                        }
                        let blobId = UUID().uuidString.lowercased()
                        guard
                            let shaHex = try? BroadcastVoicePostcardPlayer.persistPlayableCopy(
                                from: sourceURL, mediaBlobId: blobId)
                        else {
                            store.setLastSyncError("voice_postcard_save_failed")
                            return
                        }
                        let content = BroadcastInnerContent.voicePostcard(
                            VoicePostcardPayload(
                                mediaBlobId: blobId,
                                mediaSha256: shaHex,
                                mimeType: "audio/mp4",
                                durationMs: clamped,
                                waveformSamples: samples,
                                transcriptHint: nil
                            )
                        )
                        if let onPublishBroadcast {
                            _ = await onPublishBroadcast(content, store)
                        } else {
                            publish(content: content, to: store)
                        }
                    }
                },
                onPublishRitual: { kind, sceneId, note in
                    guard let store = broadcastsStore else { return }
                    let scene = sceneId.isEmpty ? kind.defaultSceneId : sceneId
                    let content = BroadcastInnerContent.greetingRitual(
                        GreetingRitualPayload(ritualKind: kind, sceneId: scene, note: note))
                    publish(content: content, to: store)
                },
                onPublishRitualAsync: onPublishBroadcast,
                onReciprocateRitual: { kind, replyToId in
                    guard let store = broadcastsStore else { return }
                    let content = BroadcastInnerContent.greetingRitual(
                        GreetingRitualPayload(
                            ritualKind: kind, sceneId: kind.defaultSceneId,
                            inReplyToBroadcastId: replyToId))
                    publish(content: content, to: store)
                }
            )
        )
        .onDisappear {
            voicePlayer.stop()
        }
        .task {
            if let store = broadcastsStore, let onSyncBroadcasts {
                await onSyncBroadcasts(store)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("chat-participant-scoped-broadcasts-modal")
        .simultaneousGesture(
            DragGesture(minimumDistance: 24)
                .onEnded { value in
                    if value.translation.height < -56
                        && abs(value.translation.height) > abs(value.translation.width)
                    {
                        voicePlayer.stop()
                        onClose()
                    }
                }
        )
    }

    private func publish(content: BroadcastInnerContent, to store: BroadcastsLocalStore) {
        if let onPublishBroadcast {
            Task { @MainActor in
                _ = await onPublishBroadcast(content, store)
            }
            return
        }
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let envelope = BroadcastInnerEnvelope(
            broadcastId: UUID().uuidString.lowercased(),
            sentAtMs: nowMs,
            expiresAtMs: nowMs + Int64(BroadcastsPolicy.defaultTtlSeconds) * 1_000,
            audienceSubsetId: "circle.close",
            keyEpoch: 1,
            content: content
        )
        _ = store.ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId: selfUserId,
                senderDisplayName: selfDisplayName,
                envelope: envelope,
                receivedAtMs: nowMs,
                isSeen: true
            ),
            nowMs: nowMs
        )
    }
}
