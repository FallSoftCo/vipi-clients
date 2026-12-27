import SwiftUI
import UIKit
import VipiCore

/// Pure deterministic policy for the full-bleed Floor `0` Home **Horizon-as-Header** stage and the
/// removal of the global practice language switcher from Home & Settings.
enum HomeHorizonHeaderPolicy {
    nonisolated static let headerContentHeightPt: CGFloat = 136
    nonisolated static let headerScrimHeightPt: CGFloat = 48
    nonisolated static let headerScrimTopAlpha: Double = 0.30
    nonisolated static let headerPillSurfaceAlpha: Double = 0.88
    nonisolated static let showGlobalLanguagePicker: Bool = false

    nonisolated static func shouldShowGlobalLanguagePicker() -> Bool {
        showGlobalLanguagePicker
    }

    nonisolated static func shouldShowSettingsGlobalLanguageValue() -> Bool {
        showGlobalLanguagePicker
    }

    nonisolated static func shouldUseFullBleedHeader(
        spatialActive: Bool,
        searching: Bool,
        selectionMode: Bool
    ) -> Bool {
        spatialActive && !searching && !selectionMode
    }

    nonisolated static func currentWindowTopSafeAreaInset() -> CGFloat { 20 }

    /// Preserves `0` in landscape while falling back only when no active window inset is available.
    nonisolated static func resolveTopSafeAreaInset(
        windowTopInset: CGFloat?,
        explicitTopInset: CGFloat? = nil
    ) -> CGFloat {
        max(0, explicitTopInset ?? windowTopInset ?? currentWindowTopSafeAreaInset())
    }

    /// Ensures floating wordmark / compose / profile pill taps NEVER leak into Horizon expansion.
    nonisolated static func shouldExpandFromTap(hitFloatingChrome: Bool) -> Bool {
        !hitFloatingChrome
    }
}

/// Unified full-bleed **Horizon-as-Header** stage for Floor `0` Home on iOS:
/// - Sky extends edge-to-edge behind the status bar / top safe area (zero solid bar or rounded card).
/// - `136pt` unobstructed content stage below safe-area top + subtle atmospheric top scrim.
/// - Floating frosted warm-paper/glass `vipi?` wordmark pill (top-left) and `New` + Profile pills
///   (top-right) consume their own touches cleanly so taps NEVER leak into Horizon expansion.
/// - Axis-guarded `.simultaneousGesture` (`1.5x` vertical dominance) preserves smooth pull-down
///   ascent `0 -> +0.5 -> +1` while horizontal drag pans the 360° wrap-around promenade.
struct HomeHorizonHeaderView: View {
    let coordinator: SpatialShellCoordinator
    let chat: ChatSession?
    let callbacks: SpatialShellHostCallbacks
    var topSafeAreaInset: CGFloat? = nil
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @MainActor
    static func activeWindowTopSafeAreaInset() -> CGFloat? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeWindow =
            scenes.flatMap(\.windows).first(where: \.isKeyWindow)
            ?? scenes.flatMap(\.windows).first
        return activeWindow?.safeAreaInsets.top
    }

    var body: some View {
        if chat != nil && coordinator.authTier != .signedOut {
            let topInset = HomeHorizonHeaderPolicy.resolveTopSafeAreaInset(
                windowTopInset: Self.activeWindowTopSafeAreaInset(),
                explicitTopInset: topSafeAreaInset
            )
            let totalHeight = topInset + HomeHorizonHeaderPolicy.headerContentHeightPt
            let baseState = SpatialShellProjection.buildHorizonUiState(
                coordinator: coordinator,
                chat: chat,
                compactedRiver: coordinator.horizonSnapshot.riverScrollOffsetPt >= 72
            )
            let uiState = LivingHorizonUiState(
                expandFraction: baseState.expandFraction,
                fullFillHeightPt: totalHeight,
                localMinuteOfDay: baseState.localMinuteOfDay,
                aloneTimeActive: baseState.aloneTimeActive,
                activeRitualWindow: baseState.activeRitualWindow,
                compactedRiver: baseState.compactedRiver,
                peers: baseState.peers,
                broadcastItems: baseState.broadcastItems,
                broadcastSnippetsBySender: baseState.broadcastSnippetsBySender,
                focusedPeerId: baseState.focusedPeerId,
                showInSpaceBroadcastStrip: baseState.showInSpaceBroadcastStrip,
                heldAlertCount: baseState.heldAlertCount,
                commuteDelayMinutes: baseState.commuteDelayMinutes,
                parcelSession: baseState.parcelSession,
                placeId: baseState.placeId,
                peerPlaceIds: baseState.peerPlaceIds,
                timezoneStops: baseState.timezoneStops,
                forcePlaceScene: baseState.forcePlaceScene,
                selfActiveBuildingId: baseState.selfActiveBuildingId,
                selfMirrorIdentity: baseState.selfMirrorIdentity,
                peerBuildingIds: baseState.peerBuildingIds,
                peerPlaceByPeerId: baseState.peerPlaceByPeerId,
                forceStudioPlaceScene: baseState.forceStudioPlaceScene,
                panOffsetPt: baseState.panOffsetPt,
                sessionSeed: baseState.sessionSeed,
                fixedHeightPt: totalHeight,
                enableWrapAroundPan: true
            )
            let actions = SpatialShellProjection.buildHorizonActions(
                coordinator: coordinator, chat: chat, reduceMotion: reduceMotion, callbacks: callbacks)

            VStack(spacing: 0) {
                ZStack(alignment: .top) {
                    LivingHorizonCanvas(state: uiState, actions: actions)
                        .frame(maxWidth: .infinity)
                        .frame(height: totalHeight)
                        .clipped()
                        .accessibilityIdentifier("spatial-floor0-horizon-band")

                    LinearGradient(
                        colors: [
                            Color.black.opacity(HomeHorizonHeaderPolicy.headerScrimTopAlpha),
                            Color.clear
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .frame(maxWidth: .infinity)
                    .frame(height: topInset + HomeHorizonHeaderPolicy.headerScrimHeightPt)
                    .allowsHitTesting(false)

                    HStack(spacing: 8) {
                        wordmarkPill
                        Spacer(minLength: 8)
                        HStack(spacing: 6) {
                            composePill
                            profilePill
                        }
                    }
                    .padding(.horizontal, 12)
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

                if let moment = SpatialShellProjection.evaluateFloorZeroRitualMoment(
                    coordinator: coordinator, uiState: uiState
                ) {
                    Floor0ContextualRitualStripView(
                        moment: moment,
                        onSendMoment: { chosen in
                            SpatialShellProjection.sendFloorZeroRitualMoment(
                                chosen, coordinator: coordinator, chat: chat)
                        },
                        onDismissMoment: { coordinator.dismissContextualRitualMoment($0) }
                    )
                    .padding(.horizontal, 20)
                    .padding(.top, 10)
                }
                HorizonParcelUnwrapView(session: coordinator.parcelSession, actions: actions.parcelActions)
                    .padding(.horizontal, 20)
            }
            .contentShape(Rectangle())
            .simultaneousGesture(
                DragGesture(minimumDistance: 10)
                    .onChanged { value in
                        let dyPt = Int(value.translation.height)
                        guard dyPt > 0,
                            abs(value.translation.height)
                                > abs(value.translation.width)
                                * SpatialFloorTransitionEngine.verticalDominanceRatio
                        else { return }
                        coordinator.onTopPullChanged(
                            pullDistancePt: dyPt, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
                    }
                    .onEnded { value in
                        let dyPt = Int(value.translation.height)
                        guard dyPt > 0,
                            abs(value.translation.height)
                                > abs(value.translation.width)
                                * SpatialFloorTransitionEngine.verticalDominanceRatio
                        else {
                            coordinator.onTopPullChanged(
                                pullDistancePt: 0, gestureStartedAtTop: true, riverScrollOffsetPt: 0)
                            return
                        }
                        let velPt = Int(value.predictedEndTranslation.height - value.translation.height) * 3
                        if coordinator.onVerticalPullRelease(
                            pullDistancePt: dyPt, flingVelocityPtPerSec: velPt,
                            gestureStartedAtTop: true, riverScrollOffsetPt: 0, reduceMotion: reduceMotion
                        ) {
                            VipiHaptics.selectionChanged()
                            callbacks.onTriggerQuietSync()
                        }
                    }
            )
            .accessibilityElement(children: .contain)
        }
    }

    private var pillBackground: some View {
        Capsule()
            .fill(VipiDesign.surface.opacity(HomeHorizonHeaderPolicy.headerPillSurfaceAlpha))
            .overlay(Capsule().strokeBorder(Color.white.opacity(0.50), lineWidth: 0.75))
            .shadow(color: Color.black.opacity(0.16), radius: 4, x: 0, y: 1.5)
    }

    private var wordmarkPill: some View {
        VipiMark(size: 30, accessibleName: "Vipi")
            .padding(.horizontal, 8)
            .frame(height: 36)
            .background(pillBackground)
            .contentShape(Capsule())
            .onTapGesture {
                _ = HomeHorizonHeaderPolicy.shouldExpandFromTap(hitFloatingChrome: true)
            }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text("Vipi"))
            .accessibilityValue(Text("Chats"))
            .accessibilityAddTraits(.isHeader)
            .accessibilityIdentifier("inbox-wordmark")
    }

    private var composePill: some View {
        Button(action: callbacks.onOpenCompose) {
            HStack(spacing: 4) {
                Image(systemName: "plus")
                    .font(.system(size: 13, weight: .bold))
                    .accessibilityHidden(true)
                Text("New")
                    .font(.subheadline.weight(.semibold))
                    .dynamicTypeSize(...DynamicTypeSize.xxxLarge)
                    .fixedSize()
            }
            .foregroundStyle(VipiDesign.ink)
            .padding(.horizontal, 12)
            .frame(height: 36)
            .background(pillBackground)
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("home-compose")
    }

    private var profilePill: some View {
        Button(action: callbacks.onOpenSettings) {
            Group {
                if let profile = chat?.profile {
                    ContactAvatar(
                        peer: profile.id,
                        name: profile.display_name,
                        size: 30,
                        jpeg: chat?.cachedAvatar(profile.id)
                    )
                } else {
                    Image(systemName: "person.crop.circle")
                        .font(.system(size: 19, weight: .medium))
                        .foregroundStyle(VipiDesign.ink)
                }
            }
            .frame(width: 36, height: 36)
            .background(
                VipiDesign.surface.opacity(HomeHorizonHeaderPolicy.headerPillSurfaceAlpha),
                in: Circle()
            )
            .overlay(Circle().strokeBorder(Color.white.opacity(0.50), lineWidth: 0.75))
            .shadow(color: Color.black.opacity(0.16), radius: 4, x: 0, y: 1.5)
            .frame(width: 44, height: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Your profile and settings")
        .accessibilityIdentifier("inbox-settings-button")
    }
}
