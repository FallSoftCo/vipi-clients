import SwiftUI
import UIKit
import VipiCore

/// Immutable UI state driving the Floor `+0.5` Continuous 2D Watercolor Living Horizon.
public struct LivingHorizonUiState: Equatable, Sendable {
    public var expandFraction: CGFloat
    public var fullFillHeightPt: CGFloat
    public var localMinuteOfDay: Int
    public var aloneTimeActive: Bool
    public var activeRitualWindow: Bool
    public var compactedRiver: Bool
    public var peers: [HorizonPeerPresence]
    public var broadcastItems: [HorizonBroadcastBubbleItem]
    public var broadcastSnippetsBySender: [String: String]
    public var focusedPeerId: String?
    public var showInSpaceBroadcastStrip: Bool
    public var heldAlertCount: Int
    public var commuteDelayMinutes: Int
    public var parcelSession: HorizonParcelSessionState
    public var placeId: String
    public var peerPlaceIds: [String]
    public var timezoneStops: [HorizonTimezoneStop]
    public var forcePlaceScene: Bool
    public var selfActiveBuildingId: String?
    public var selfMirrorIdentity: MirrorIdentityDescriptor?
    public var peerBuildingIds: [String: String]
    public var peerPlaceByPeerId: [String: String]
    public var peerMirrorIdentities: [String: MirrorIdentityDescriptor]
    public var forceStudioPlaceScene: Bool
    public var panOffsetPt: CGFloat
    public var sessionSeed: Int64
    public var fixedHeightPt: CGFloat?
    public var enableWrapAroundPan: Bool
    public var diegeticRitualLit: Bool
    public var showDiegeticRitualObject: Bool
    public var diegeticObjectTopClearancePt: CGFloat

    public init(
        expandFraction: CGFloat = 0,
        fullFillHeightPt: CGFloat = 540,
        localMinuteOfDay: Int = 540,
        aloneTimeActive: Bool = false,
        activeRitualWindow: Bool = false,
        compactedRiver: Bool = false,
        peers: [HorizonPeerPresence] = [],
        broadcastItems: [HorizonBroadcastBubbleItem] = [],
        broadcastSnippetsBySender: [String: String] = [:],
        focusedPeerId: String? = nil,
        showInSpaceBroadcastStrip: Bool = true,
        heldAlertCount: Int = 0,
        commuteDelayMinutes: Int = 0,
        parcelSession: HorizonParcelSessionState = HorizonParcelSessionState(),
        placeId: String = "us/ny/nyc/brooklyn/williamsburg",
        peerPlaceIds: [String] = [],
        timezoneStops: [HorizonTimezoneStop] = [],
        forcePlaceScene: Bool = false,
        selfActiveBuildingId: String? = nil,
        selfMirrorIdentity: MirrorIdentityDescriptor? = nil,
        peerBuildingIds: [String: String] = [:],
        peerPlaceByPeerId: [String: String] = [:],
        peerMirrorIdentities: [String: MirrorIdentityDescriptor] = [:],
        forceStudioPlaceScene: Bool = false,
        panOffsetPt: CGFloat = 0,
        sessionSeed: Int64 = 0,
        fixedHeightPt: CGFloat? = nil,
        enableWrapAroundPan: Bool = true,
        diegeticRitualLit: Bool = false,
        showDiegeticRitualObject: Bool = true,
        diegeticObjectTopClearancePt: CGFloat = 0
    ) {
        self.expandFraction = expandFraction
        self.fullFillHeightPt = fullFillHeightPt
        self.localMinuteOfDay = localMinuteOfDay
        self.aloneTimeActive = aloneTimeActive
        self.activeRitualWindow = activeRitualWindow
        self.compactedRiver = compactedRiver
        self.peers = peers
        self.broadcastItems = broadcastItems
        self.broadcastSnippetsBySender = broadcastSnippetsBySender
        self.focusedPeerId = focusedPeerId
        self.showInSpaceBroadcastStrip = showInSpaceBroadcastStrip
        self.heldAlertCount = heldAlertCount
        self.commuteDelayMinutes = commuteDelayMinutes
        self.parcelSession = parcelSession
        self.placeId = placeId
        self.peerPlaceIds = peerPlaceIds
        self.timezoneStops = timezoneStops
        self.forcePlaceScene = forcePlaceScene
        self.selfActiveBuildingId = selfActiveBuildingId
        self.selfMirrorIdentity = selfMirrorIdentity
        self.peerBuildingIds = peerBuildingIds
        self.peerPlaceByPeerId = peerPlaceByPeerId
        self.peerMirrorIdentities = peerMirrorIdentities
        self.forceStudioPlaceScene = forceStudioPlaceScene
        self.panOffsetPt = panOffsetPt
        self.sessionSeed = sessionSeed
        self.fixedHeightPt = fixedHeightPt
        self.enableWrapAroundPan = enableWrapAroundPan
        self.diegeticRitualLit = diegeticRitualLit
        self.showDiegeticRitualObject = showDiegeticRitualObject
        self.diegeticObjectTopClearancePt = diegeticObjectTopClearancePt
    }
}

/// User interaction callbacks emitted by the Floor `+0.5` Living Horizon canvas.
@MainActor
public struct LivingHorizonActions {
    public let onRoutineAdjusted: (HorizonRoutineDragAdjustment) -> Void
    public let onPeerOrbTapped: (String) -> Void
    public let onBroadcastClusterTapped: () -> Void
    public let onBroadcastSenderTapped: ((String) -> Void)?
    public let onHeldAlertsPebbleTapped: () -> Void
    public let onWayfinderShimmerTapped: () -> Void
    public let onToggleHorizonStage: () -> Void
    public let onCanvasTapped: (() -> Void)?
    public let onLampTapped: (() -> Void)?
    public let onDiegeticRitualTapped: (() -> Void)?
    public let onPanOffsetChanged: ((CGFloat) -> Void)?
    public let parcelActions: HorizonParcelActions

    public init(
        onRoutineAdjusted: @escaping (HorizonRoutineDragAdjustment) -> Void = { _ in },
        onPeerOrbTapped: @escaping (String) -> Void = { _ in },
        onBroadcastClusterTapped: @escaping () -> Void = {},
        onBroadcastSenderTapped: ((String) -> Void)? = nil,
        onHeldAlertsPebbleTapped: @escaping () -> Void = {},
        onWayfinderShimmerTapped: @escaping () -> Void = {},
        onToggleHorizonStage: @escaping () -> Void = {},
        onCanvasTapped: (() -> Void)? = nil,
        onLampTapped: (() -> Void)? = nil,
        onDiegeticRitualTapped: (() -> Void)? = nil,
        onPanOffsetChanged: ((CGFloat) -> Void)? = nil,
        parcelActions: HorizonParcelActions = HorizonParcelActions()
    ) {
        self.onRoutineAdjusted = onRoutineAdjusted
        self.onPeerOrbTapped = onPeerOrbTapped
        self.onBroadcastClusterTapped = onBroadcastClusterTapped
        self.onBroadcastSenderTapped = onBroadcastSenderTapped
        self.onHeldAlertsPebbleTapped = onHeldAlertsPebbleTapped
        self.onWayfinderShimmerTapped = onWayfinderShimmerTapped
        self.onToggleHorizonStage = onToggleHorizonStage
        self.onCanvasTapped = onCanvasTapped
        self.onLampTapped = onLampTapped
        self.onDiegeticRitualTapped = onDiegeticRitualTapped
        self.onPanOffsetChanged = onPanOffsetChanged
        self.parcelActions = parcelActions
    }
}

/// Pure animation cadence policy eliminating sustained idle CPU burn in `LivingHorizonCanvas`.
public enum LivingHorizonAnimationPolicy: Sendable {
    /// Smooth post-gesture / floor-entry breathing window before pausing cleanly to `0 FPS`.
    public static let settleWindowSeconds: TimeInterval = 2.8

    /// Returns `true` when the ambient settle window should run (or stay armed). When
    /// `forcePauseAmbient` is active (e.g., Floor `0` mounted underneath a chat or Floor `+0.5`),
    /// no settle timer runs; returning to `false` changes the task token and smoothly wakes the
    /// Horizon for `settleWindowSeconds`.
    public static func shouldRunSettleWindow(
        scenePhaseActive: Bool,
        reduceMotion: Bool,
        forcePauseAmbient: Bool
    ) -> Bool {
        scenePhaseActive && !reduceMotion && !forcePauseAmbient
    }

    /// Returns `true` when the ambient `TimelineView` should pause completely (`0 FPS`, `< 3%`
    /// idle CPU): background/inactive scene, Reduce Motion, or completely resting with no active
    /// interaction after the post-gesture/entry settle window has elapsed.
    public static func shouldPauseAmbientTimeline(
        scenePhaseActive: Bool,
        reduceMotion: Bool,
        isInteracting: Bool,
        inSettleWindow: Bool
    ) -> Bool {
        if !scenePhaseActive || reduceMotion { return true }
        return !isInteracting && !inSettleWindow
    }

    /// Returns `true` when foreground active buildings + solar glaze should be drawn in the live
    /// `Canvas` pass (single-place scenes, or multi-place scenes whose cached panoramic strip is
    /// actually present). Prevents double-drawing when `resolveBackdropImage` falls back to `nil`.
    public static func shouldDrawForegroundOverlay(
        activeStudioScene: Bool,
        isMultiPlace: Bool,
        drewPanoramicBackdrop: Bool
    ) -> Bool {
        activeStudioScene && (!isMultiPlace || drewPanoramicBackdrop)
    }

    /// Uses native display refresh (`nil` -> 60/120 Hz ProMotion) during active drag/pan
    /// interaction AND during the post-gesture settle/entry window, falling back to `30 FPS`
    /// otherwise.
    public static func timelineIntervalSeconds(
        isInteracting: Bool,
        inSettleWindow: Bool = false
    ) -> TimeInterval? {
        (isInteracting || inSettleWindow) ? nil : (1.0 / 30.0)
    }

    /// Builds a wake token that restarts the 2.8s 60/120 Hz settle window ONLY on real user
    /// interaction, floor/expand transitions, scene/motion changes, or sanctuary toggles —
    /// never on passive minute ticks or peer presence list churn.
    public static func makeWakeToken(
        sceneActive: Bool,
        reduceMotion: Bool,
        forcePauseAmbient: Bool,
        isInteracting: Bool,
        wakeSeq: Int,
        state: LivingHorizonUiState
    ) -> HorizonWakeToken {
        HorizonWakeToken(
            sceneActive: sceneActive,
            reduceMotion: reduceMotion,
            forcePauseAmbient: forcePauseAmbient,
            isInteracting: isInteracting,
            wakeSeq: wakeSeq,
            aloneTimeActive: state.aloneTimeActive,
            expandBucket: Int((state.expandFraction * 20).rounded())
        )
    }
}

/// Non-reactive phase accumulator preserving the exact paused frame and resuming continuously
/// across idle/wake transitions with zero visual jump/snap (parity with Android `Animatable`).
@MainActor
public final class HorizonPhaseHolder {
    private static let cycleDurationSeconds: TimeInterval = 3.6
    private var lastPhase: CGFloat = 0.35
    private var lastActiveSeconds: TimeInterval?

    public init() {}

    public func resolve(seconds: TimeInterval, paused: Bool) -> CGFloat {
        guard seconds.isFinite else { return lastPhase }
        if paused {
            lastActiveSeconds = nil
            return lastPhase
        }
        if let prev = lastActiveSeconds {
            let delta = max(0, seconds - prev)
            let next = (Double(lastPhase) + delta / Self.cycleDurationSeconds)
                .truncatingRemainder(dividingBy: 1.0)
            lastPhase = CGFloat(next)
        }
        lastActiveSeconds = seconds
        return lastPhase
    }
}

struct HorizonPanGestureState: Equatable {
    var panDeltaPt: CGFloat = 0
    var isHorizontal: Bool? = nil
    var isDragging: Bool = false

    static func shouldAcceptPan(
        enabled: Bool,
        activeStudioScene: Bool,
        isDraggingLamp: Bool
    ) -> Bool {
        enabled && activeStudioScene && !isDraggingLamp
    }

    static func resolveHorizontalLock(existing: Bool?, translation: CGSize) -> Bool {
        if let existing { return existing }
        return abs(translation.width) > abs(translation.height) * 1.2
    }

    static func commitDelta(lockedHorizontal: Bool?, translation: CGSize) -> CGFloat {
        guard lockedHorizontal == true else { return 0 }
        return -translation.width
    }
}

/// Non-reactive gesture axis lock so `.onEnded` honors the initial axis chosen in `.updating`
/// and commits diagonal-release horizontal pans instead of snapping back.
@MainActor
final class HorizonPanAxisLock {
    private(set) var isHorizontal: Bool?

    func lockForNewGesture(translation: CGSize) -> Bool {
        let resolved = HorizonPanGestureState.resolveHorizontalLock(
            existing: nil, translation: translation
        )
        isHorizontal = resolved
        return resolved
    }

    func consume() -> Bool? {
        defer { isHorizontal = nil }
        return isHorizontal
    }
}

/// Immutable cache key for derived Horizon geometry/slot planning across SwiftUI `body` passes.
struct LivingHorizonDerivedCacheKey: Equatable {
    let widthPt: CGFloat
    let state: LivingHorizonUiState
    let effectivePanPt: CGFloat
    let darkTheme: Bool
    let isRtl: Bool
    let reduceMotion: Bool
}

/// Single-entry memoized derived layout/viewport/foreground bundle avoiding per-frame recomputation.
struct LivingHorizonDerivedBundle {
    let layout: HorizonSceneLayout
    let distinctPlaces: [String]
    let orderedDistinctPlaces: [String]
    let resolvedPlaceScene: HorizonPlaceScene?
    let resolvedGeoBiome: HorizonResolvedPlaceBiome?
    let activeStudioScene: Bool
    let placeViewport: HorizonPlaceSceneViewport
    let foregroundPlan: HorizonForegroundBuildingPlan
    let alignedPeerOrbs: [HorizonPeerOrbLayout]
    let timezoneStops: [HorizonTimezoneStop]
}

@MainActor
final class LivingHorizonDerivedCache {
    private var lastKey: LivingHorizonDerivedCacheKey?
    private var lastBundle: LivingHorizonDerivedBundle?

    func resolve(
        key: LivingHorizonDerivedCacheKey,
        builder: () -> LivingHorizonDerivedBundle
    ) -> LivingHorizonDerivedBundle {
        if let lastKey, let lastBundle, lastKey == key {
            return lastBundle
        }
        let fresh = builder()
        lastKey = key
        lastBundle = fresh
        return fresh
    }
}

/// Floor `+0.5` Continuous 1:1 Scroll-to-Fill 2D Watercolor Living Horizon SwiftUI Canvas.
public struct LivingHorizonCanvas: View {
    public let state: LivingHorizonUiState
    public let actions: LivingHorizonActions
    public var reduceMotionOverride: Bool?
    public var forcePauseAmbient: Bool

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.scenePhase) private var scenePhase
    @State private var committedPanPt: CGFloat = 0
    @GestureState private var dragGesture = HorizonPanGestureState()
    @State private var panAxisLock = HorizonPanAxisLock()
    @State private var isDraggingLamp: Bool = false
    @State private var wakeSeq: Int = 0
    @State private var inSettleWindow: Bool = true
    @State private var derivedCache = LivingHorizonDerivedCache()
    @State private var phaseHolder = HorizonPhaseHolder()

    public init(
        state: LivingHorizonUiState,
        actions: LivingHorizonActions,
        reduceMotionOverride: Bool? = nil,
        forcePauseAmbient: Bool = false
    ) {
        self.state = state
        self.actions = actions
        self.reduceMotionOverride = reduceMotionOverride
        self.forcePauseAmbient = forcePauseAmbient
    }

    private var reduceMotion: Bool { reduceMotionOverride ?? systemReduceMotion }
    private var isRtl: Bool { layoutDirection == .rightToLeft }

    private var estimatedHeight: CGFloat {
        if let fixed = state.fixedHeightPt {
            return max(52, fixed)
        }
        let activeCount = state.peers.filter { $0.resolvedStructure(nowMs: 0) != nil }.count
        let signals = HorizonAmbientSignals(
            aroundPeerCount: activeCount + state.broadcastItems.count,
            activeRitualWindow: state.activeRitualWindow,
            untriedDropCount: state.parcelSession.isMountedInHorizon ? 1 : 0,
            commuteDelayMinutes: state.commuteDelayMinutes
        )
        return HorizonSceneGeometry.interpolatedHeightPt(
            expandFraction: state.expandFraction,
            signals: signals,
            fullViewportHeightPt: state.fullFillHeightPt,
            compactedRiver: state.compactedRiver,
            reduceMotion: reduceMotion
        )
    }

    public var body: some View {
        let effectivePanPt = state.panOffsetPt + committedPanPt + dragGesture.panDeltaPt
        let isInteracting = dragGesture.isDragging
        let wakeToken = LivingHorizonAnimationPolicy.makeWakeToken(
            sceneActive: scenePhase == .active,
            reduceMotion: reduceMotion,
            forcePauseAmbient: forcePauseAmbient,
            isInteracting: isInteracting,
            wakeSeq: wakeSeq,
            state: state
        )
        GeometryReader { proxy in
            let width = max(proxy.size.width, 160)
            let bottomSafeInsetPt = proxy.safeAreaInsets.bottom
            let derived = resolveDerivedBundle(width: width, effectivePanPt: effectivePanPt)
            let layout = derived.layout
            let orderedDistinctPlaces = derived.orderedDistinctPlaces
            let resolvedPlaceScene = derived.resolvedPlaceScene
            let resolvedGeoBiome = derived.resolvedGeoBiome
            let activeStudioScene = derived.activeStudioScene
            let placeViewport = derived.placeViewport
            let foregroundPlan = derived.foregroundPlan
            let alignedPeerOrbs = derived.alignedPeerOrbs
            let footYOverride: CGFloat? = activeStudioScene ? placeViewport.promenadeFootYPt : nil
            let charHeightOverride: CGFloat? = activeStudioScene ? placeViewport.characterHeightPt : nil

            ZStack(alignment: .topLeading) {
                HorizonWatercolorBackdropCanvas(
                    layout: layout,
                    state: state,
                    distinctPlaceIds: orderedDistinctPlaces,
                    resolvedPlaceScene: resolvedPlaceScene,
                    resolvedGeoBiome: resolvedGeoBiome,
                    placeViewport: placeViewport,
                    foregroundPlan: foregroundPlan,
                    alignedPeerOrbs: alignedPeerOrbs,
                    tzStops: derived.timezoneStops,
                    effectivePanOffsetPt: effectivePanPt,
                    activeStudioScene: activeStudioScene,
                    isInteracting: isInteracting,
                    inSettleWindow: inSettleWindow,
                    reduceMotion: reduceMotion,
                    forcePauseAmbient: forcePauseAmbient,
                    phaseHolder: phaseHolder
                )
                .contentShape(Rectangle())
                .onTapGesture {
                    wakeSeq &+= 1
                    actions.onCanvasTapped?()
                }
                HorizonLampInteractiveOverlay(
                    layout: layout,
                    activeRitualWindow: state.activeRitualWindow,
                    onWake: { wakeSeq &+= 1 },
                    onDragActiveChanged: { isDraggingLamp = $0 },
                    onLampTapped: actions.onLampTapped,
                    onRoutineAdjusted: actions.onRoutineAdjusted
                )
                if state.showDiegeticRitualObject, let onRitualTap = actions.onDiegeticRitualTapped {
                    HorizonDiegeticRitualObjectView(
                        layout: layout,
                        minuteOfDay: state.localMinuteOfDay,
                        isLit: state.diegeticRitualLit,
                        topClearancePt: state.diegeticObjectTopClearancePt,
                        reduceMotionOverride: reduceMotion,
                        onWake: { wakeSeq &+= 1 },
                        onTap: onRitualTap
                    )
                }
                ForEach(alignedPeerOrbs, id: \.peerId) { orb in
                    HorizonPromenadeFriendOverlay(
                        orb: orb,
                        layout: layout,
                        footYPtOverride: footYOverride,
                        characterHeightPtOverride: charHeightOverride,
                        isFocused: state.focusedPeerId == orb.peerId,
                        bottomSafeInsetPt: bottomSafeInsetPt,
                        onTap: {
                            wakeSeq &+= 1
                            actions.onPeerOrbTapped(orb.peerId)
                        }
                    )
                }
                if state.showInSpaceBroadcastStrip && !state.broadcastItems.isEmpty && layout.expandFraction >= 0.18 {
                    HorizonSpatialBroadcastStrip(
                        items: state.broadcastItems,
                        snippetsBySender: state.broadcastSnippetsBySender,
                        canvasHeightPt: layout.canvasHeightPt,
                        expandFraction: layout.expandFraction,
                        onWake: { wakeSeq &+= 1 },
                        onItemTap: { senderId in
                            if let onSender = actions.onBroadcastSenderTapped {
                                onSender(senderId)
                            } else {
                                actions.onBroadcastClusterTapped()
                            }
                        }
                    )
                    .environment(\.layoutDirection, layoutDirection)
                }
                if let pebble = layout.heldEnvelopePebble {
                    HorizonHeldPebbleOverlay(
                        pebble: pebble,
                        onWake: { wakeSeq &+= 1 },
                        onTap: actions.onHeldAlertsPebbleTapped
                    )
                }
                if let shimmer = layout.wayfinderShimmer {
                    HorizonWayfinderOverlay(
                        shimmer: shimmer,
                        onWake: { wakeSeq &+= 1 },
                        onTap: actions.onWayfinderShimmerTapped
                    )
                }
                if let parcelBox = layout.wrappedParcel {
                    HorizonWrappedParcelBadge(
                        session: state.parcelSession,
                        expandFraction: layout.expandFraction,
                        actions: actions.parcelActions,
                        reduceMotionOverride: reduceMotion
                    )
                    .frame(width: parcelBox.widthPt, height: parcelBox.heightPt)
                    .position(x: parcelBox.centerXPt, y: parcelBox.centerYPt)
                }
            }
            .frame(width: width, height: layout.canvasHeightPt)
            .clipped()
            .environment(\.layoutDirection, .leftToRight)
            .simultaneousGesture(
                DragGesture(minimumDistance: 16)
                    .updating($dragGesture) { value, dragState, _ in
                        guard
                            HorizonPanGestureState.shouldAcceptPan(
                                enabled: state.enableWrapAroundPan,
                                activeStudioScene: activeStudioScene,
                                isDraggingLamp: isDraggingLamp
                            )
                        else { return }
                        if dragState.isHorizontal == nil {
                            dragState.isHorizontal = panAxisLock.lockForNewGesture(
                                translation: value.translation
                            )
                        }
                        if dragState.isHorizontal == true {
                            dragState.isDragging = true
                            dragState.panDeltaPt = -value.translation.width
                        }
                    }
                    .onEnded { value in
                        wakeSeq &+= 1
                        let lockedHorizontal = panAxisLock.consume()
                        guard
                            HorizonPanGestureState.shouldAcceptPan(
                                enabled: state.enableWrapAroundPan,
                                activeStudioScene: activeStudioScene,
                                isDraggingLamp: isDraggingLamp
                            )
                        else { return }
                        let delta = HorizonPanGestureState.commitDelta(
                            lockedHorizontal: lockedHorizontal,
                            translation: value.translation
                        )
                        if delta != 0 {
                            if let onPanOffsetChanged = actions.onPanOffsetChanged {
                                let nextPan = state.panOffsetPt + committedPanPt + delta
                                committedPanPt = 0
                                onPanOffsetChanged(nextPan)
                            } else {
                                committedPanPt += delta
                            }
                        }
                    }
            )
        }
        .frame(height: estimatedHeight)
        .task(id: wakeToken) {
            guard
                LivingHorizonAnimationPolicy.shouldRunSettleWindow(
                    scenePhaseActive: wakeToken.sceneActive,
                    reduceMotion: wakeToken.reduceMotion,
                    forcePauseAmbient: wakeToken.forcePauseAmbient
                )
            else {
                inSettleWindow = false
                return
            }
            inSettleWindow = true
            if wakeToken.isInteracting { return }
            let ns = UInt64(LivingHorizonAnimationPolicy.settleWindowSeconds * 1_000_000_000)
            try? await Task.sleep(nanoseconds: ns)
            if !Task.isCancelled {
                inSettleWindow = false
            }
        }
        .animation(
            reduceMotion ? VipiMotion.reducedFade : .interactiveSpring(response: 0.20, dampingFraction: 0.92),
            value: state.expandFraction
        )
    }

    private func resolveDerivedBundle(
        width: CGFloat,
        effectivePanPt: CGFloat
    ) -> LivingHorizonDerivedBundle {
        let cacheKey = LivingHorizonDerivedCacheKey(
            widthPt: width,
            state: state,
            effectivePanPt: effectivePanPt,
            darkTheme: colorScheme == .dark,
            isRtl: isRtl,
            reduceMotion: reduceMotion
        )
        return derivedCache.resolve(key: cacheKey) {
            let layout = buildSceneLayout(viewportWidth: width)
            let distinctPlaces = HorizonFlattenedWorldPainter.distinctNormalizedPlaceIds(
                primaryPlaceId: state.placeId,
                peerPlaceIds: state.peerPlaceIds + Array(state.peerPlaceByPeerId.values)
            )
            let resolvedPlaceScene = HorizonFlattenedWorldPainter.resolvePlaceScene(state.placeId)
            let resolvedGeoBiome =
                resolvedPlaceScene == nil
                ? HorizonFlattenedWorldPainter.resolveGeoBiomeFallback(state.placeId)
                : nil
            let hasSelfStudioPresence =
                (state.selfActiveBuildingId?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                    == false)
                || state.selfMirrorIdentity != nil
                || state.forceStudioPlaceScene
            let activeStudioScene =
                (!layout.isCalmEmptyDaySky || state.forcePlaceScene || hasSelfStudioPresence)
                && (distinctPlaces.count >= 2 || resolvedPlaceScene != nil || resolvedGeoBiome != nil)
            let placeViewport = HorizonFlattenedWorldPainter.computePlaceSceneViewport(
                canvasWidthPt: width,
                canvasHeightPt: layout.canvasHeightPt,
                expandFraction: layout.expandFraction,
                viewBoxW: CGFloat(resolvedPlaceScene?.viewBoxW ?? 960),
                viewBoxH: CGFloat(resolvedPlaceScene?.viewBoxH ?? 320),
                sceneGroundY: CGFloat(resolvedPlaceScene?.groundY ?? 232)
            )
            let foregroundPlan = HorizonForegroundBuildingPainter.buildForegroundPlan(
                state: state,
                layout: layout,
                placeViewport: placeViewport,
                distinctPlaceIds: distinctPlaces,
                activeStudioScene: activeStudioScene,
                effectivePanOffsetPt: effectivePanPt
            )
            let orderedDistinctPlaces =
                foregroundPlan.orderedPlaceIds.count >= 2
                ? foregroundPlan.orderedPlaceIds
                : distinctPlaces
            let alignedPeerOrbs = HorizonForegroundBuildingPainter.alignPeerOrbs(
                layout.peerOrbs,
                plan: foregroundPlan
            )
            let timezoneStops = HorizonWatercolorBackdropCanvas.computeTimezoneStops(
                stateStops: state.timezoneStops,
                distinctPlaceIds: orderedDistinctPlaces
            )
            return LivingHorizonDerivedBundle(
                layout: layout,
                distinctPlaces: distinctPlaces,
                orderedDistinctPlaces: orderedDistinctPlaces,
                resolvedPlaceScene: resolvedPlaceScene,
                resolvedGeoBiome: resolvedGeoBiome,
                activeStudioScene: activeStudioScene,
                placeViewport: placeViewport,
                foregroundPlan: foregroundPlan,
                alignedPeerOrbs: alignedPeerOrbs,
                timezoneStops: timezoneStops
            )
        }
    }

    private func buildSceneLayout(viewportWidth: CGFloat) -> HorizonSceneLayout {
        let activeSummary =
            state.parcelSession.isMountedInHorizon
            ? state.parcelSession.parcel?.toSummary()
            : nil
        let raw = HorizonSceneGeometry.resolveScene(
            HorizonSceneInput(
                viewportWidthPt: viewportWidth,
                viewportHeightPt: state.fullFillHeightPt,
                expandFraction: state.expandFraction,
                localMinuteOfDay: state.localMinuteOfDay,
                isRtl: isRtl,
                darkTheme: colorScheme == .dark,
                reduceMotion: reduceMotion,
                aloneTimeActive: state.aloneTimeActive,
                activeRitualWindow: state.activeRitualWindow,
                compactedRiver: state.compactedRiver,
                peers: state.peers,
                broadcastItems: state.broadcastItems,
                heldAlertCount: state.heldAlertCount,
                commuteDelayMinutes: state.commuteDelayMinutes,
                activeParcel: activeSummary
            )
        )
        guard let fixed = state.fixedHeightPt else { return raw }
        return HorizonSceneLayout(
            expandFraction: raw.expandFraction,
            canvasWidthPt: raw.canvasWidthPt,
            canvasHeightPt: max(52, fixed),
            horizonRidgeYPt: raw.horizonRidgeYPt,
            snapshot: raw.snapshot,
            skyWash: raw.skyWash,
            transitionDurationMs: raw.transitionDurationMs,
            isCalmEmptyDaySky: raw.isCalmEmptyDaySky,
            isRtl: raw.isRtl,
            reduceMotion: raw.reduceMotion,
            lamp: raw.lamp,
            structures: raw.structures,
            peerOrbs: raw.peerOrbs,
            broadcastCluster: raw.broadcastCluster,
            heldEnvelopePebble: raw.heldEnvelopePebble,
            wayfinderShimmer: raw.wayfinderShimmer,
            wrappedParcel: raw.wrappedParcel
        )
    }
}
