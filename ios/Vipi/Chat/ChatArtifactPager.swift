import Observation
import SwiftUI
import UIKit

/// Spatial modes available inside trusted 1:1 and Group conversations.
/// Swiping left advances `chat -> plans -> media`; swiping right returns `media -> plans -> chat`.
enum ConversationFooterMode: String, CaseIterable, Identifiable, Sendable {
    case chat
    case plans
    case media

    var id: String { rawValue }

    var pageIndex: Int {
        switch self {
        case .chat: return 0
        case .plans: return 1
        case .media: return 2
        }
    }

    init(pageIndex: Int) {
        switch pageIndex {
        case 1: self = .plans
        case 2: self = .media
        default: self = .chat
        }
    }

    var title: String {
        switch self {
        case .chat: return String(localized: "Chat")
        case .plans: return String(localized: "Plans")
        case .media: return String(localized: "Media")
        }
    }

    var symbolName: String {
        switch self {
        case .chat: return "bubble.left.and.bubble.right"
        case .plans: return "calendar.badge.checkmark"
        case .media: return "square.grid.2x2"
        }
    }
}

/// Pure horizontal swipe-to-artifacts paging geometry & edge-safety policy shared by UI and unit tests.
enum ConversationArtifactSwipePolicy: Sendable {
    /// Leading-edge safety zone on page 0 (`Chat`) preserving iOS's native NavigationStack pop-back.
    static let backEdgeExclusionMargin: CGFloat = 28
    static let horizontalDominanceRatio: CGFloat = 1.5
    static let pageAdvanceDistanceRatio: CGFloat = 0.22
    static let pageAdvanceVelocity: CGFloat = 360
    static let maxPageIndex = 2

    static func isInLeadingBackEdge(startWindowX: CGFloat, windowWidth: CGFloat, rtl: Bool) -> Bool {
        guard startWindowX.isFinite, windowWidth > 0 else { return false }
        return rtl
            ? startWindowX >= windowWidth - backEdgeExclusionMargin
            : startWindowX <= backEdgeExclusionMargin
    }

    static func shouldBegin(
        enabled: Bool,
        currentPageIndex: Int,
        logicalVx: CGFloat,
        vy: CGFloat,
        inLeadingBackEdge: Bool,
        insideHorizontalScrollView: Bool
    ) -> Bool {
        guard enabled, !insideHorizontalScrollView else { return false }
        guard abs(logicalVx) > horizontalDominanceRatio * abs(vy), logicalVx != 0 else { return false }
        if currentPageIndex <= 0 {
            if inLeadingBackEdge { return false }
            // On Chat (page 0), ONLY swipe-left (`logicalVx < 0`) advances to Plans,
            // preserving unidirectional swipe-right-to-reply on message bubbles!
            return logicalVx < 0
        }
        if currentPageIndex >= maxPageIndex {
            return logicalVx > 0
        }
        return true
    }

    static func clampedInteractiveOffset(
        logicalDx: CGFloat,
        currentPageIndex: Int,
        pageWidth: CGFloat
    ) -> CGFloat {
        let clampedWidth = max(1, pageWidth)
        if currentPageIndex <= 0 && logicalDx > 0 { return 0 }
        if currentPageIndex >= maxPageIndex && logicalDx < 0 { return 0 }
        return max(-clampedWidth, min(clampedWidth, logicalDx))
    }

    static func targetPageIndex(
        currentIndex: Int,
        logicalDx: CGFloat,
        logicalVelocityX: CGFloat,
        pageWidth: CGFloat
    ) -> Int {
        let width = max(1, pageWidth)
        let threshold = width * pageAdvanceDistanceRatio
        if (logicalDx <= -threshold || logicalVelocityX <= -pageAdvanceVelocity), currentIndex < maxPageIndex {
            return currentIndex + 1
        }
        if (logicalDx >= threshold || logicalVelocityX >= pageAdvanceVelocity), currentIndex > 0 {
            return currentIndex - 1
        }
        return currentIndex
    }
}

/// Tracks software keyboard visibility so the mode tab strip and horizontal paging stay out of the way while typing.
@MainActor @Observable final class KeyboardVisibilityObserver {
    private(set) var isVisible = false
    @ObservationIgnored nonisolated(unsafe) private var observers: [NSObjectProtocol] = []

    init() {
        let showObserver = NotificationCenter.default.addObserver(
            forName: UIResponder.keyboardWillShowNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.isVisible = true
            }
        }
        let hideObserver = NotificationCenter.default.addObserver(
            forName: UIResponder.keyboardWillHideNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor [weak self] in
                self?.isVisible = false
            }
        }
        observers = [showObserver, hideObserver]
    }

    deinit {
        for observer in observers {
            NotificationCenter.default.removeObserver(observer)
        }
    }
}

/// UIKit-backed horizontal pan gesture recognizer for `Chat <-> Plans <-> Media` paging.
/// Respects left-edge NavigationStack pop-back (< 28pt on Chat), unidirectional swipe-right-to-reply
/// on message bubbles, vertical ScrollViews, and horizontal chip strips.
struct ConversationArtifactSwipeGesture: UIGestureRecognizerRepresentable {
    let enabled: Bool
    let currentPageIndex: Int
    let rtl: Bool
    let pageWidth: CGFloat
    let onDragChanged: (CGFloat) -> Void
    let onDragEnded: (CGFloat, CGFloat, Bool) -> Void

    func makeCoordinator(converter: CoordinateSpaceConverter) -> Delegate {
        Delegate(enabled: enabled, currentPageIndex: currentPageIndex, rtl: rtl)
    }

    class Pan: UIPanGestureRecognizer {
        var startWindowX: CGFloat = .greatestFiniteMagnitude
        var windowWidth: CGFloat = 0
        var startedInsideHorizontalScrollView = false

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            startedInsideHorizontalScrollView = false
            if let touch = touches.first {
                if let window = view?.window {
                    let point = touch.location(in: window)
                    startWindowX = point.x
                    windowWidth = window.bounds.width
                    if SwipeExclusionRegistry.shared.contains(point) {
                        startedInsideHorizontalScrollView = true
                    }
                } else {
                    startWindowX = .greatestFiniteMagnitude
                    windowWidth = 0
                }
                if !startedInsideHorizontalScrollView,
                    let hostView = view, let hit = hostView.hitTest(touch.location(in: hostView), with: event)
                {
                    startedInsideHorizontalScrollView = Self.hasHorizontallyScrollableAncestor(
                        hit, stoppingAt: hostView)
                }
            }
            super.touchesBegan(touches, with: event)
        }

        func isInLeadingBackEdge(rtl: Bool) -> Bool {
            ConversationArtifactSwipePolicy.isInLeadingBackEdge(
                startWindowX: startWindowX,
                windowWidth: windowWidth,
                rtl: rtl
            )
        }

        static func hasHorizontallyScrollableAncestor(_ view: UIView, stoppingAt root: UIView) -> Bool {
            var current: UIView? = view
            while let node = current, node !== root {
                if let scrollView = node as? UIScrollView,
                    scrollView.isScrollEnabled,
                    scrollView.contentSize.width > scrollView.bounds.width + 2
                {
                    return true
                }
                current = node.superview
            }
            return false
        }
    }

    final class Delegate: NSObject, UIGestureRecognizerDelegate {
        var enabled: Bool
        var currentPageIndex: Int
        var rtl: Bool

        init(enabled: Bool, currentPageIndex: Int, rtl: Bool) {
            self.enabled = enabled
            self.currentPageIndex = currentPageIndex
            self.rtl = rtl
        }

        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? Pan, let view = pan.view else { return false }
            let velocity = pan.velocity(in: view)
            let logicalVx = rtl ? -velocity.x : velocity.x
            return ConversationArtifactSwipePolicy.shouldBegin(
                enabled: enabled,
                currentPageIndex: currentPageIndex,
                logicalVx: logicalVx,
                vy: velocity.y,
                inLeadingBackEdge: pan.isInLeadingBackEdge(rtl: rtl),
                insideHorizontalScrollView: pan.startedInsideHorizontalScrollView
            )
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldBeRequiredToFailBy otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            guard enabled, let pan = gestureRecognizer as? Pan else { return false }
            if currentPageIndex > 0 {
                if otherGestureRecognizer is UIScreenEdgePanGestureRecognizer { return true }
                let className = NSStringFromClass(type(of: otherGestureRecognizer))
                if className.contains("ScreenEdge") || className.contains("EdgePan")
                    || className.contains("Navigation")
                {
                    return true
                }
            }
            // Yield vertical ScrollViews (timeline, plans, media) to horizontal paging once our
            // strict horizontal-dominance check succeeds, while never blocking horizontal chip strips
            // or the NavigationStack left back-edge.
            if !pan.startedInsideHorizontalScrollView,
                !(currentPageIndex <= 0 && pan.isInLeadingBackEdge(rtl: rtl)),
                let scrollView = otherGestureRecognizer.view as? UIScrollView,
                otherGestureRecognizer === scrollView.panGestureRecognizer,
                scrollView.contentSize.width <= scrollView.bounds.width + 2
            {
                return true
            }
            return false
        }
    }

    func makeUIGestureRecognizer(context: Context) -> UIPanGestureRecognizer {
        let pan = Pan()
        pan.maximumNumberOfTouches = 1
        pan.delegate = context.coordinator
        pan.cancelsTouchesInView = true
        return pan
    }

    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        context.coordinator.enabled = enabled
        context.coordinator.currentPageIndex = currentPageIndex
        context.coordinator.rtl = rtl
    }

    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let translation = pan.translation(in: pan.view)
        let velocity = pan.velocity(in: pan.view)
        let logicalDx = rtl ? -translation.x : translation.x
        let logicalVx = rtl ? -velocity.x : velocity.x
        switch pan.state {
        case .began, .changed:
            let clamped = ConversationArtifactSwipePolicy.clampedInteractiveOffset(
                logicalDx: logicalDx,
                currentPageIndex: currentPageIndex,
                pageWidth: pageWidth
            )
            onDragChanged(clamped)
        case .ended:
            onDragEnded(logicalDx, logicalVx, false)
        case .cancelled, .failed:
            onDragEnded(0, 0, true)
        default:
            break
        }
    }
}

/// Hosts the 3 spatial conversation pages (`Chat` <-> `Plans` <-> `Media`) with live horizontal swipe paging.
struct ConversationPagedModesContainer<ChatContent: View, PlansContent: View, MediaContent: View>: View {
    @Binding var mode: ConversationFooterMode
    let pagingEnabled: Bool
    let allowArtifactPages: Bool
    @ViewBuilder let chatPage: () -> ChatContent
    @ViewBuilder let plansPage: () -> PlansContent
    @ViewBuilder let mediaPage: () -> MediaContent

    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var interactiveOffset: CGFloat = 0

    var body: some View {
        let rtl = layoutDirection == .rightToLeft
        let directionSign: CGFloat = rtl ? -1 : 1
        let activeIndex = allowArtifactPages ? mode.pageIndex : 0
        let pageIndexFloat = CGFloat(activeIndex)

        GeometryReader { proxy in
            let width = max(1, proxy.size.width)
            let height = max(1, proxy.size.height)
            ZStack {
                chatPage()
                    .frame(width: width, height: height)
                    .offset(x: directionSign * ((0 - pageIndexFloat) * width + interactiveOffset))
                    .accessibilityHidden(activeIndex != 0)

                if allowArtifactPages {
                    if activeIndex == 1 || interactiveOffset != 0 {
                        plansPage()
                            .frame(width: width, height: height)
                            .offset(x: directionSign * ((1 - pageIndexFloat) * width + interactiveOffset))
                            .accessibilityHidden(activeIndex != 1)
                    }

                    if activeIndex == 2 || interactiveOffset != 0 {
                        mediaPage()
                            .frame(width: width, height: height)
                            .offset(x: directionSign * ((2 - pageIndexFloat) * width + interactiveOffset))
                            .accessibilityHidden(activeIndex != 2)
                    }
                }
            }
            .frame(width: width, height: height)
            .clipped()
            .contentShape(Rectangle())
            .gesture(
                ConversationArtifactSwipeGesture(
                    enabled: pagingEnabled && allowArtifactPages,
                    currentPageIndex: activeIndex,
                    rtl: rtl,
                    pageWidth: width,
                    onDragChanged: { clamped in
                        interactiveOffset = clamped
                    },
                    onDragEnded: { logicalDx, logicalVx, cancelled in
                        let nextIndex =
                            cancelled
                            ? activeIndex
                            : ConversationArtifactSwipePolicy.targetPageIndex(
                                currentIndex: activeIndex,
                                logicalDx: logicalDx,
                                logicalVelocityX: logicalVx,
                                pageWidth: width
                            )
                        withVipiAnimation(
                            VipiMotion.snappy,
                            reduceMotion: reduceMotion,
                            reduced: VipiMotion.reducedFade
                        ) {
                            interactiveOffset = 0
                            mode = ConversationFooterMode(pageIndex: nextIndex)
                        }
                    }
                )
            )
            .onChange(of: allowArtifactPages) { _, allowed in
                if !allowed {
                    interactiveOffset = 0
                    mode = .chat
                }
            }
        }
    }
}

extension View {
    @ViewBuilder func optionalInlineNavigationTitle(_ title: String, enabled: Bool) -> some View {
        if enabled {
            self.navigationTitle(title).navigationBarTitleDisplayMode(.inline)
        } else {
            self
        }
    }
}
