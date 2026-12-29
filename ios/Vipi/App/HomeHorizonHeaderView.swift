import SwiftUI
import UIKit
import VipiCore

/// Pure deterministic policy for the full-bleed Floor `0` Home **Horizon-as-Header** stage and the
/// removal of the global practice language switcher from Home & Settings.
enum HomeHorizonHeaderPolicy {
    nonisolated static let headerContentHeightPt: CGFloat = 136
    nonisolated static let headerScrimHeightPt: CGFloat = 48
    nonisolated static let headerLightMistHeightPt: CGFloat = 24
    nonisolated static let headerScrimTopAlpha: Double = 0.30
    nonisolated static let headerLightMistTopAlpha: Double = 0.50
    nonisolated static let darkSkyLuminanceThreshold: Double = 0.45
    nonisolated static let headerPillSurfaceAlpha: Double = 0.88
    nonisolated static let showGlobalLanguagePicker: Bool = false

    enum TopScrimSpec: Equatable, Sendable {
        case none
        case dark(alpha: Double)
        case lightMist(alpha: Double)
    }

    /// Relative WCAG sRGB luminance matching Android `Color.luminance()`.
    nonisolated static func relativeLuminance(argb: UInt32) -> Double {
        func linearize(_ channel: UInt32) -> Double {
            let c = Double(channel & 0xFF) / 255.0
            return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        let r = linearize(argb >> 16)
        let g = linearize(argb >> 8)
        let b = linearize(argb)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    /// Selects the top atmospheric scrim matching iOS's active status-bar text polarity:
    /// - Dark Mode uses light status-bar text → dark scrim preserves ≥17:1 contrast.
    /// - Light Mode bright daylight uses dark text with zero mud scrim (16.21:1).
    /// - Light Mode dark skies (Dawn/Golden Hour/Twilight) still render dark status-bar text
    ///   inside SwiftUI `WindowGroup`, so a soft pale mist preserves ≥6.6:1 contrast.
    /// Computes gradient stops for the Light Mode pale mist so `alpha` holds flat across the
    /// entire `topInset` status-bar band (keeping Twilight ≥6.6:1 contrast on SE, notched, and
    /// Dynamic Island iPhones) before fading smoothly to clear over `fadeHeightPt`.
    nonisolated static func lightMistGradientStops(
        alpha: Double,
        topInset: CGFloat,
        fadeHeightPt: CGFloat = headerLightMistHeightPt
    ) -> [Gradient.Stop] {
        let clampedTop = max(0, topInset)
        let clampedFade = max(0, fadeHeightPt)
        let total = clampedTop + clampedFade
        let plateauFraction = total > 0 ? min(max(Double(clampedTop / total), 0), 1) : 0
        if plateauFraction > 0 {
            return [
                .init(color: Color.white.opacity(alpha), location: 0),
                .init(color: Color.white.opacity(alpha), location: plateauFraction),
                .init(color: Color.clear, location: 1)
            ]
        }
        return [
            .init(color: Color.white.opacity(alpha), location: 0),
            .init(color: Color.clear, location: 1)
        ]
    }

    nonisolated static func resolveTopScrim(
        darkTheme: Bool,
        skyZenithLuminance: Double
    ) -> TopScrimSpec {
        if darkTheme {
            return .dark(alpha: headerScrimTopAlpha)
        }
        if skyZenithLuminance < darkSkyLuminanceThreshold {
            return .lightMist(alpha: headerLightMistTopAlpha)
        }
        return .none
    }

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
    var forcePauseAmbient: Bool = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme
    @State private var showPlaceStudio = false
    @State private var activeRitualSheet: DailyRitualSheetPresentation?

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
                compactedRiver: coordinator.compactedRiver
            )
            let uiState = LivingHorizonUiState(
                expandFraction: 0,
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
                coordinator: coordinator,
                chat: chat,
                reduceMotion: reduceMotion,
                callbacks: callbacks,
                onLampTapped: { activeRitualSheet = .current(for: uiState.localMinuteOfDay) }
            )
            let darkTheme = colorScheme == .dark
            let skyWash = HorizonSceneGeometry.resolveSkyWash(
                localMinuteOfDay: uiState.localMinuteOfDay,
                darkTheme: darkTheme,
                aloneTimeActive: uiState.aloneTimeActive,
                activeRitualWindow: uiState.activeRitualWindow
            )
            let topScrim = HomeHorizonHeaderPolicy.resolveTopScrim(
                darkTheme: darkTheme,
                skyZenithLuminance: HomeHorizonHeaderPolicy.relativeLuminance(argb: skyWash.zenithArgb)
            )

            VStack(spacing: 0) {
                ZStack(alignment: .top) {
                    LivingHorizonCanvas(
                        state: uiState,
                        actions: actions,
                        forcePauseAmbient: forcePauseAmbient
                    )
                    .frame(maxWidth: .infinity)
                    .frame(height: totalHeight)
                    .clipped()
                    .ignoresSafeArea(edges: .horizontal)
                    .accessibilityIdentifier("spatial-floor0-horizon-band")

                    switch topScrim {
                    case .none:
                        EmptyView()
                    case .dark(let alpha):
                        LinearGradient(
                            colors: [
                                Color.black.opacity(alpha),
                                Color.clear
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .frame(maxWidth: .infinity)
                        .frame(height: topInset + HomeHorizonHeaderPolicy.headerScrimHeightPt)
                        .ignoresSafeArea(edges: .horizontal)
                        .allowsHitTesting(false)
                    case .lightMist(let alpha):
                        LinearGradient(
                            stops: HomeHorizonHeaderPolicy.lightMistGradientStops(
                                alpha: alpha,
                                topInset: topInset
                            ),
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .frame(maxWidth: .infinity)
                        .frame(height: topInset + HomeHorizonHeaderPolicy.headerLightMistHeightPt)
                        .ignoresSafeArea(edges: .horizontal)
                        .allowsHitTesting(false)
                    }

                    HStack(spacing: 8) {
                        placeSkyPill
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
                        .ignoresSafeArea(edges: .horizontal)
                }

                HorizonParcelUnwrapView(session: coordinator.parcelSession, actions: actions.parcelActions)
                    .padding(.horizontal, 20)
            }
            .sheet(isPresented: $showPlaceStudio) {
                PlaceAndRitualsStudioSheet(
                    meStore: coordinator.meStore,
                    mirrorVault: coordinator.mirrorVault,
                    chat: chat,
                    broadcastsStore: coordinator.broadcastsStore
                )
            }
            .sheet(item: $activeRitualSheet) { presentation in
                DailyRitualMomentSheet(
                    initialKind: presentation.kind,
                    initialSceneId: presentation.sceneId,
                    broadcastsStore: coordinator.broadcastsStore,
                    onPublishRitual: { content, store in
                        let selfId = chat?.profile?.id.uuidString.lowercased() ?? store.selfUserId
                        let selfName = chat?.profile?.display_name ?? store.selfDisplayName
                        return await CircleBroadcastPublisher.publish(
                            content: content, chat: chat, store: store, selfId: selfId, selfName: selfName
                        )
                    }
                )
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
            .overlay(Capsule().stroke(Color.black.opacity(0.10), lineWidth: 0.5))
    }

    private var placeSkyPill: some View {
        let cfg = coordinator.meStore.horizonRhythm
        let vibe = PlaceAndRitualsPolicy.activeVibe(for: cfg)
        let label = PlaceAndRitualsPolicy.pillLabel(for: cfg)
        return Button {
            VipiHaptics.selectionChanged()
            showPlaceStudio = true
        } label: {
            HStack(spacing: 6) {
                Image(systemName: vibe.systemImage)
                    .font(.system(size: 12.5, weight: .semibold))
                    .foregroundStyle(VipiDesign.highlight)
                    .accessibilityHidden(true)
                Text(verbatim: label)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
                    .dynamicTypeSize(...DynamicTypeSize.xxLarge)
            }
            .padding(.horizontal, 12)
            .frame(height: 36)
            .background(pillBackground)
            .frame(minWidth: 44, minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text("Current place: \(label). Tap to customize your home and rituals."))
        .accessibilityIdentifier("home-place-sky-pill")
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
            .overlay(Circle().stroke(Color.black.opacity(0.10), lineWidth: 0.5))
            .frame(width: 44, height: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Your profile and settings")
        .accessibilityIdentifier("inbox-settings-button")
    }
}
