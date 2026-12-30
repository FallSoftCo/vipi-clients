import Foundation
import SwiftUI
import VipiCore

/// Single non-self participant projected onto a 1:1 or Group Chat `88pt` Horizon header.
struct ParticipantHorizonMember: Equatable, Sendable {
    let userId: String
    let displayName: String
    var explicitPlaceId: String?
    var mirrorIdentity: MirrorIdentityDescriptor? = nil
}

/// Unified full-bleed **Horizon-as-Header** stage for 1:1 and Group Chat threads on iOS:
/// - Sky extends seamlessly behind the status bar / top safe area.
/// - Sleek `88pt` resting content stage below the status bar (`136pt` during an active call).
/// - Smooth pull-down to expand up to `248pt` with spring settle; scrolling the timeline or
///   dragging up restores the resting height.
/// - Zero hard bottom divider line; soft bottom feather lets scrolled messages glide underneath.
/// - Projects peer quiet hours / routine directly onto the sky with a subtle moon/quiet badge.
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
    var inCall: Bool = false
    var peerQuietCue: HorizonPeerQuietCue? = nil
    var onTapPeerQuietBadge: (() -> Void)? = nil
    var collapseSignal: Int = 0
    var topSafeAreaInset: CGFloat? = nil
    var callOverlay: AnyView? = nil
    var onPublishBroadcast: (@MainActor @Sendable (BroadcastInnerContent, BroadcastsLocalStore) async -> Bool)? = nil
    var onSyncBroadcasts: (@MainActor (BroadcastsLocalStore) async -> Void)? = nil
    var onDownloadVoiceCiphertext: (@MainActor () -> (@Sendable (MediaPart, URL) async throws -> Void)?)? = nil
    var onPublishRealVoicePostcard: (@MainActor @Sendable (URL, Int64, [Int], BroadcastsLocalStore) async -> Void)? =
        nil
    var onRoutePrivateDmReply: (@MainActor (String, BroadcastDmReplyStub, BroadcastsLocalStore) -> Void)? = nil
    @ViewBuilder let backControl: () -> BackContent
    @ViewBuilder let identityControl: () -> IdentityContent
    @ViewBuilder let trailingControls: () -> TrailingContent

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var expandedBroadcastsOpen = false
    @State private var focusedPeerId: String?
    @State private var localRitualLitOverride: Bool?
    @State private var settledExpandedHeightPt: CGFloat? = nil
    @State private var dragStartHeightPt: CGFloat? = nil
    @State private var activeDragHeightPt: CGFloat? = nil
    @State private var verticalDragAxis: Bool? = nil

    private static var currentWindowTopSafeAreaInset: CGFloat? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeWindow =
            scenes.flatMap(\.windows).first(where: \.isKeyWindow)
            ?? scenes.flatMap(\.windows).first
        return activeWindow?.safeAreaInsets.top
    }

    private var currentContentHeightPt: CGFloat {
        let base = settledExpandedHeightPt ?? ParticipantChatHorizonPolicy.restingHeightPt(inCall: inCall)
        if let activeDragHeightPt {
            return activeDragHeightPt
        }
        return max(ParticipantChatHorizonPolicy.restingHeightPt(inCall: inCall), base)
    }

    private func makeHorizonBannerInputs(
        nowDate: Date
    ) -> (
        localMinuteOfDay: Int,
        minuteOfDay: Int,
        daySeed: Int64,
        ritualActive: Bool,
        ritualWindowKey: String,
        isRitualLit: Bool,
        peerPlaceMap: [String: String],
        horizonPeers: [HorizonPeerPresence],
        peerPlaceIds: [String],
        peerMirrorIdentities: [String: MirrorIdentityDescriptor]
    ) {
        let comps = Calendar.current.dateComponents([.hour, .minute], from: nowDate)
        let localMinuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
        let minuteOfDay =
            peerQuietCue?.isQuietHours == true
            ? (peerQuietCue?.peerLocalMinuteOfDay ?? localMinuteOfDay)
            : localMinuteOfDay
        let daySeed = Int64(nowDate.timeIntervalSince1970 / 86_400)
        let nowMs = Int64(nowDate.timeIntervalSince1970 * 1_000)
        let ritualWindow = DailyRitualMomentPolicy.activeRitualWindow(
            nowMs: nowMs,
            localZoneId: TimeZone.current.identifier
        )
        let ritualWindowKey = DiegeticRitualTimeWindow.windowKey(
            nowMs: nowMs,
            timeZone: .current,
            minuteOfDayOverride: localMinuteOfDay
        )
        let isRitualLit =
            localRitualLitOverride
            ?? (broadcastsStore?.isDiegeticRitualLit(windowKey: ritualWindowKey) == true)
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
        let peerMirrorIdentities: [String: MirrorIdentityDescriptor] = participants.reduce(into: [:]) {
            out, p in
            if let identity = p.mirrorIdentity {
                out[p.userId.lowercased()] = identity
            }
        }
        return (
            localMinuteOfDay,
            minuteOfDay,
            daySeed,
            ritualWindow.isActive,
            ritualWindowKey,
            isRitualLit,
            peerPlaceMap,
            horizonPeers,
            Array(Set(peerPlaceMap.values)).sorted(),
            peerMirrorIdentities
        )
    }

    private func makeHeaderCanvasActions(
        horizonPeers: [HorizonPeerPresence],
        localMinuteOfDay: Int,
        ritualWindowKey: String,
        isRitualLit: Bool
    ) -> LivingHorizonActions {
        let openBroadcasts: (String?) -> Void = { peerId in
            if ParticipantChatHorizonPolicy.shouldOpenBroadcastsFromTap(hitFloatingChrome: false) {
                VipiHaptics.selectionChanged()
                focusedPeerId = peerId
                expandedBroadcastsOpen = true
            }
        }
        return LivingHorizonActions(
            onPeerOrbTapped: { openBroadcasts($0) },
            onToggleHorizonStage: { openBroadcasts(horizonPeers.first?.peerId) },
            onCanvasTapped: { openBroadcasts(horizonPeers.first?.peerId) },
            onDiegeticRitualTapped: {
                guard let store = broadcastsStore else {
                    localRitualLitOverride = !isRitualLit
                    return
                }
                let outcome = store.toggleDiegeticRitual(windowKey: ritualWindowKey)
                localRitualLitOverride = outcome.isNowLit
                guard outcome.shouldBroadcastE2ee, let onPublishBroadcast else { return }
                let content = HorizonDiegeticObjectKind.forMinuteOfDay(localMinuteOfDay)
                    .makeBroadcastContent()
                Task { @MainActor in
                    let ok = await onPublishBroadcast(content, store)
                    if !ok {
                        store.rollbackDiegeticRitualBroadcastGate(windowKey: ritualWindowKey)
                    }
                }
            }
        )
    }

    private func headerDragGesture() -> some Gesture {
        DragGesture(minimumDistance: 8)
            .onChanged { value in
                if verticalDragAxis == nil {
                    verticalDragAxis = abs(value.translation.height) > abs(value.translation.width) * 1.15
                }
                guard verticalDragAxis == true else { return }
                let base = dragStartHeightPt ?? currentContentHeightPt
                if dragStartHeightPt == nil { dragStartHeightPt = base }
                activeDragHeightPt = ParticipantChatHorizonPolicy.clampedExpandedHeight(
                    base: base,
                    dragDeltaY: value.translation.height,
                    inCall: inCall
                )
            }
            .onEnded { value in
                let wasVertical = verticalDragAxis == true
                verticalDragAxis = nil
                let current = activeDragHeightPt ?? currentContentHeightPt
                dragStartHeightPt = nil
                activeDragHeightPt = nil
                guard wasVertical else { return }
                let settled = ParticipantChatHorizonPolicy.settledHeight(
                    current: current,
                    velocityY: value.velocity.height,
                    inCall: inCall
                )
                let floor = ParticipantChatHorizonPolicy.restingHeightPt(inCall: inCall)
                withAnimation(reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.84)) {
                    settledExpandedHeightPt = settled > floor ? settled : nil
                }
            }
    }

    private func resetExpandedHeight() {
        settledExpandedHeightPt = nil
        activeDragHeightPt = nil
        dragStartHeightPt = nil
    }

    var body: some View {
        let topInset = ParticipantChatHorizonPolicy.resolveTopSafeAreaInset(
            viewTopInset: topSafeAreaInset,
            windowTopInset: Self.currentWindowTopSafeAreaInset
        )
        let contentHeight = currentContentHeightPt
        let totalHeight = topInset + contentHeight
        let restingHeight = ParticipantChatHorizonPolicy.restingHeightPt(inCall: inCall)
        let expandProgress = min(
            1,
            max(
                0,
                (contentHeight - restingHeight)
                    / max(1, ParticipantChatHorizonPolicy.maxExpandedHeaderHeightPt - restingHeight)
            )
        )
        let inputs = makeHorizonBannerInputs(nowDate: Date())
        let lightSkyWash = HorizonSceneGeometry.resolveSkyWash(
            localMinuteOfDay: inputs.minuteOfDay,
            darkTheme: false,
            aloneTimeActive: peerQuietCue?.isDowntime == true,
            activeRitualWindow: inputs.ritualActive
        )
        let isDarkSky = ParticipantChatHorizonPolicy.prefersLightStatusBarText(
            zenithArgb: lightSkyWash.zenithArgb
        )

        ZStack(alignment: .top) {
            LivingHorizonCanvas(
                state: LivingHorizonUiState(
                    expandFraction: 0.24 + expandProgress * 0.42,
                    fullFillHeightPt: totalHeight,
                    localMinuteOfDay: inputs.minuteOfDay,
                    aloneTimeActive: peerQuietCue?.isDowntime == true,
                    activeRitualWindow: inputs.ritualActive,
                    peers: inputs.horizonPeers,
                    showInSpaceBroadcastStrip: false,
                    placeId: selfPlaceId,
                    peerPlaceIds: inputs.peerPlaceIds,
                    selfActiveBuildingId: selfActiveBuildingId,
                    selfMirrorIdentity: selfMirrorIdentity,
                    peerPlaceByPeerId: inputs.peerPlaceMap,
                    peerMirrorIdentities: inputs.peerMirrorIdentities,
                    sessionSeed: inputs.daySeed,
                    fixedHeightPt: totalHeight,
                    enableWrapAroundPan: true,
                    diegeticRitualLit: inputs.isRitualLit,
                    showDiegeticRitualObject: true,
                    diegeticObjectTopClearancePt: topInset + 48
                ),
                actions: makeHeaderCanvasActions(
                    horizonPeers: inputs.horizonPeers,
                    localMinuteOfDay: inputs.localMinuteOfDay,
                    ritualWindowKey: inputs.ritualWindowKey,
                    isRitualLit: inputs.isRitualLit
                )
            )
            .frame(maxWidth: .infinity)
            .frame(height: totalHeight)
            .overlay {
                if peerQuietCue?.isQuietHours == true {
                    LinearGradient(
                        stops: [
                            .init(color: .clear, location: 0.0),
                            .init(color: Color(red: 0.14, green: 0.12, blue: 0.28).opacity(0.28), location: 0.55),
                            .init(color: Color(red: 0.10, green: 0.09, blue: 0.22).opacity(0.42), location: 1.0)
                        ],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                    .allowsHitTesting(false)
                }
            }
            .clipped()
            .mask(HorizonBottomFeatherMask())
            .accessibilityIdentifier("chat-participant-horizon-banner")

            LinearGradient(
                colors: [Color.black.opacity(ParticipantChatHorizonPolicy.headerScrimTopAlpha), Color.clear],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(maxWidth: .infinity)
            .frame(height: topInset + ParticipantChatHorizonPolicy.headerScrimHeightPt)
            .allowsHitTesting(false)

            if let callOverlay {
                callOverlay
                    .frame(maxWidth: .infinity)
                    .frame(height: totalHeight)
            }

            HStack(spacing: 6) {
                backControl()
                identityControl()
                Spacer(minLength: 4)
                HorizonFloatingPillCapsule(content: trailingControls)
            }
            .padding(.horizontal, 10)
            .padding(.top, topInset + 6)
            .frame(maxWidth: .infinity, alignment: .top)

            if let cue = peerQuietCue, cue.isQuietHours, !inCall {
                HStack {
                    Spacer(minLength: 0)
                    peerQuietBadge(cue)
                }
                .padding(.horizontal, 12)
                .padding(
                    .top,
                    topInset + contentHeight - ParticipantChatHorizonPolicy.horizonBottomFeatherHeightPt - 26
                )
            }

            Capsule()
                .fill(Color.white.opacity(0.55))
                .frame(width: 32, height: 3.5)
                .padding(.top, totalHeight - ParticipantChatHorizonPolicy.horizonBottomFeatherHeightPt - 5)
                .allowsHitTesting(false)
        }
        .frame(maxWidth: .infinity)
        .frame(height: totalHeight)
        .simultaneousGesture(headerDragGesture())
        .toolbarColorScheme(isDarkSky ? .dark : nil, for: .navigationBar)
        .onChange(of: collapseSignal) { _, _ in
            guard settledExpandedHeightPt != nil || activeDragHeightPt != nil else { return }
            withAnimation(reduceMotion ? nil : .spring(response: 0.32, dampingFraction: 0.86)) {
                resetExpandedHeight()
            }
        }
        .onChange(of: inCall) { _, _ in
            withAnimation(reduceMotion ? nil : .spring(response: 0.34, dampingFraction: 0.86)) {
                resetExpandedHeight()
            }
        }
        .fullScreenCover(isPresented: $expandedBroadcastsOpen) {
            ParticipantScopedBroadcastsCoverView(
                selfUserId: selfUserId,
                selfDisplayName: selfDisplayName,
                selfPlaceId: selfPlaceId,
                horizonPeers: inputs.horizonPeers,
                peerPlaceIds: inputs.peerPlaceIds,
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

    @ViewBuilder
    private func peerQuietBadge(_ cue: HorizonPeerQuietCue) -> some View {
        let content = HStack(spacing: 4) {
            Image(systemName: cue.symbolName)
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(Color(red: 0.96, green: 0.88, blue: 0.68))
                .accessibilityHidden(true)
            Text(verbatim: cue.badgeText)
                .font(.system(size: 10.5, weight: .semibold).monospacedDigit())
                .foregroundStyle(Color.white.opacity(0.95))
                .lineLimit(1)
        }
        .padding(.horizontal, 8)
        .padding(.vertical, 3.5)
        .background(.ultraThinMaterial, in: Capsule())
        .background(Color(red: 0.10, green: 0.09, blue: 0.22).opacity(0.42), in: Capsule())
        .overlay(Capsule().strokeBorder(Color.white.opacity(0.24), lineWidth: 0.6))

        if let onTapPeerQuietBadge {
            Button(action: onTapPeerQuietBadge) {
                content
                    .frame(minHeight: 32)
                    .contentShape(Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(cue.accessibilityLabel)
            .accessibilityHint(String(localized: "Opens delivery options"))
            .accessibilityIdentifier("horizon-peer-quiet-badge")
        } else {
            content
                .accessibilityElement(children: .combine)
                .accessibilityLabel(cue.accessibilityLabel)
                .accessibilityIdentifier("horizon-peer-quiet-badge")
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
    @State private var localRitualLitOverride: Bool?

    var body: some View {
        if !participants.isEmpty {
            let nowDate = Date()
            let comps = Calendar.current.dateComponents([.hour, .minute], from: nowDate)
            let minuteOfDay = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
            let daySeed = Int64(nowDate.timeIntervalSince1970 / 86_400)
            let nowMs = Int64(nowDate.timeIntervalSince1970 * 1_000)
            let ritualWindow = DailyRitualMomentPolicy.activeRitualWindow(
                nowMs: nowMs,
                localZoneId: TimeZone.current.identifier
            )
            let ritualWindowKey = DiegeticRitualTimeWindow.windowKey(
                nowMs: nowMs,
                timeZone: .current,
                minuteOfDayOverride: minuteOfDay
            )
            let isRitualLit =
                localRitualLitOverride
                ?? (broadcastsStore?.isDiegeticRitualLit(windowKey: ritualWindowKey) == true)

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
            let peerMirrorIdentities: [String: MirrorIdentityDescriptor] = participants.reduce(into: [:]) {
                out, p in
                if let identity = p.mirrorIdentity {
                    out[p.userId.lowercased()] = identity
                }
            }
            let lightSkyWash = HorizonSceneGeometry.resolveSkyWash(
                localMinuteOfDay: minuteOfDay,
                darkTheme: false,
                aloneTimeActive: false,
                activeRitualWindow: ritualWindow.isActive
            )
            let isDarkSky = ParticipantChatHorizonPolicy.prefersLightStatusBarText(
                zenithArgb: lightSkyWash.zenithArgb
            )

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
                    peerMirrorIdentities: peerMirrorIdentities,
                    sessionSeed: daySeed,
                    fixedHeightPt: ParticipantChatHorizonPolicy.fixedHeightPt,
                    enableWrapAroundPan: true,
                    diegeticRitualLit: isRitualLit,
                    showDiegeticRitualObject: true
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
                    onDiegeticRitualTapped: {
                        guard let store = broadcastsStore else {
                            localRitualLitOverride = !isRitualLit
                            return
                        }
                        let outcome = store.toggleDiegeticRitual(windowKey: ritualWindowKey)
                        localRitualLitOverride = outcome.isNowLit
                        guard outcome.shouldBroadcastE2ee, let onPublishBroadcast else { return }
                        let content = HorizonDiegeticObjectKind.forMinuteOfDay(minuteOfDay)
                            .makeBroadcastContent()
                        Task { @MainActor in
                            let ok = await onPublishBroadcast(content, store)
                            if !ok {
                                store.rollbackDiegeticRitualBroadcastGate(windowKey: ritualWindowKey)
                            }
                        }
                    }
                )
            )
            .frame(maxWidth: .infinity)
            .frame(height: ParticipantChatHorizonPolicy.fixedHeightPt)
            .clipped()
            .mask(HorizonBottomFeatherMask())
            .accessibilityIdentifier("chat-participant-horizon-banner")
            .toolbarColorScheme(isDarkSky ? .dark : nil, for: .navigationBar)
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

        let ritualWindowKey = DiegeticRitualTimeWindow.windowKey(
            nowMs: nowMs,
            timeZone: .current
        )
        let isRitualLit = broadcastsStore?.isDiegeticRitualLit(windowKey: ritualWindowKey) == true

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
                syncError: voicePlayer.lastError ?? broadcastsStore?.lastSyncError,
                diegeticRitualLit: isRitualLit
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
                },
                onDiegeticRitualTapped: {
                    guard let store = broadcastsStore else { return }
                    let tapNowMs = Int64(Date().timeIntervalSince1970 * 1_000)
                    let key = DiegeticRitualTimeWindow.windowKey(nowMs: tapNowMs, timeZone: .current)
                    let outcome = store.toggleDiegeticRitual(windowKey: key)
                    guard outcome.shouldBroadcastE2ee else { return }
                    let comps = Calendar.current.dateComponents([.hour, .minute], from: Date())
                    let minute = (comps.hour ?? 9) * 60 + (comps.minute ?? 0)
                    let content = HorizonDiegeticObjectKind.forMinuteOfDay(minute).makeBroadcastContent()
                    if let onPublishBroadcast {
                        Task { @MainActor in
                            let ok = await onPublishBroadcast(content, store)
                            if !ok {
                                store.rollbackDiegeticRitualBroadcastGate(windowKey: key)
                            }
                        }
                    } else {
                        publish(content: content, to: store)
                    }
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
