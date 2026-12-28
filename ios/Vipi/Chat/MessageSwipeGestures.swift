import SwiftUI
import VipiCore

private struct VipiMessageSwipingKey: EnvironmentKey {
    static let defaultValue = false
}

extension EnvironmentValues {
    var vipiMessageSwiping: Bool {
        get { self[VipiMessageSwipingKey.self] }
        set { self[VipiMessageSwipingKey.self] = newValue }
    }
}

struct MessagePan: UIGestureRecognizerRepresentable {
    let outgoing: Bool
    let rtl: Bool
    let changed: (CGFloat, CGFloat) -> Void
    let finish: (Bool, Bool) -> Void
    func makeCoordinator(converter: CoordinateSpaceConverter) -> Delegate { Delegate(outgoing: outgoing, rtl: rtl) }
    class Pan: UIPanGestureRecognizer {
        var startedAt: TimeInterval = 0
        var startWindowX: CGFloat = .greatestFiniteMagnitude
        var startWindowPoint: CGPoint?
        var windowWidth: CGFloat = 0
        var startedInExcludedRegion = false
        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            startedAt = ProcessInfo.processInfo.systemUptime
            VipiHaptics.prepareSwipeThresholdArm()
            if let touch = touches.first, let window = view?.window {
                let point = touch.location(in: window)
                startWindowPoint = point
                startWindowX = point.x
                windowWidth = window.bounds.width
                startedInExcludedRegion = SwipeExclusionRegistry.shared.contains(point)
            } else {
                startWindowPoint = nil
                startWindowX = .greatestFiniteMagnitude
                windowWidth = 0
                startedInExcludedRegion = false
            }
            super.touchesBegan(touches, with: event)
        }
        func isInBackEdge(rtl: Bool) -> Bool {
            let backEdgeMargin: CGFloat = 20
            let originX: CGFloat
            let width: CGFloat
            if startWindowX.isFinite, startWindowX < .greatestFiniteMagnitude {
                originX = startWindowX
                width = windowWidth
            } else if let window = view?.window {
                originX = location(in: window).x
                width = window.bounds.width
            } else {
                return false
            }
            return rtl ? (width > 0 && originX >= width - backEdgeMargin) : (originX <= backEdgeMargin)
        }
    }
    final class Delegate: NSObject, UIGestureRecognizerDelegate {
        var outgoing: Bool
        var rtl: Bool
        init(outgoing: Bool, rtl: Bool) {
            self.outgoing = outgoing
            self.rtl = rtl
        }
        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            if let window = touch.window ?? gestureRecognizer.view?.window {
                let point = touch.location(in: window)
                if SwipeExclusionRegistry.shared.contains(point) { return false }
            }
            return true
        }
        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? Pan, let view = pan.view,
                !pan.startedInExcludedRegion,
                ProcessInfo.processInfo.systemUptime - pan.startedAt < 0.35
            else { return false }
            if pan.isInBackEdge(rtl: rtl) { return false }
            let velocity = pan.velocity(in: view)
            let logicalVx = rtl ? -velocity.x : velocity.x
            // Unidirectional swipe-right-to-reply for both incoming and outgoing bubbles,
            // freeing swipe-left completely for Chat <-> Plans <-> Media paging.
            guard logicalVx > 0 else { return false }
            return abs(velocity.x) > 1.4 * abs(velocity.y)
        }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRequireFailureOf otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool { false }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldBeRequiredToFailBy otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            guard let pan = gestureRecognizer as? Pan, !pan.isInBackEdge(rtl: rtl) else { return false }
            if otherGestureRecognizer is UIScreenEdgePanGestureRecognizer { return true }
            let className = NSStringFromClass(type(of: otherGestureRecognizer))
            return className.contains("ScreenEdge") || className.contains("EdgePan")
                || className.contains("Navigation") || className.contains("Parallax")
                || className.contains("ContentPop")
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
        context.coordinator.outgoing = outgoing
        context.coordinator.rtl = rtl
    }
    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let p = pan.translation(in: pan.view)
        let logicalDx = rtl ? -p.x : p.x
        let validDx = CGFloat(SwipeReplyCalibration.validLogicalDrag(Double(logicalDx), outgoing: outgoing))
        switch pan.state {
        case .began:
            VipiHaptics.prepareSwipeThresholdArm()
            changed(validDx, p.y)
        case .changed:
            changed(validDx, p.y)
        case .ended:
            finish(
                SwipeReplyCalibration.shouldTriggerOnEnd(
                    logicalDx: Double(validDx),
                    logicalDy: Double(p.y),
                    outgoing: outgoing,
                    currentlyArmed: false
                ),
                false
            )
        case .cancelled, .failed:
            finish(false, true)
        default: break
        }
    }
}
struct MessageSwipeActions: ViewModifier {
    let outgoing: Bool
    let reply: () -> Void
    let actions: () -> Void
    @Environment(\.layoutDirection) private var direction
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var offset: CGFloat = 0
    @State private var progress: CGFloat = 0
    @State private var armed = false
    func body(content: Content) -> some View {
        let rtl = direction == .rightToLeft
        let visualOffset = rtl ? -offset : offset
        ZStack(alignment: .leading) {
            if abs(offset) > 4 {
                Image(systemName: "arrowshape.turn.up.left.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(armed ? VipiDesign.onHighlight : VipiDesign.secondary)
                    .frame(width: 34, height: 34)
                    .background(
                        armed ? VipiDesign.highlight : VipiDesign.subdued,
                        in: Circle()
                    )
                    .scaleEffect(max(0.55, progress) * (armed && !reduceMotion ? 1.14 : 1.0))
                    .opacity(Double(min(1, progress * 1.35)))
                    .padding(.horizontal, 10)
                    .vipiAnimation(VipiMotion.bouncyMicro, reduced: VipiMotion.reducedFade, value: armed)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
            content
                .environment(\.vipiMessageSwiping, abs(offset) > 4)
                .offset(x: visualOffset)
        }
        .contentShape(Rectangle())
        .gesture(
            MessagePan(
                outgoing: outgoing, rtl: rtl,
                changed: { validDx, dy in
                    let step = SwipeReplyCalibration.evaluate(
                        logicalDx: Double(validDx),
                        logicalDy: Double(dy),
                        outgoing: outgoing,
                        currentlyArmed: armed
                    )
                    offset = CGFloat(step.visualOffset)
                    progress = CGFloat(step.progress)
                    if step.armed != armed {
                        armed = step.armed
                    }
                    if step.didArm {
                        VipiHaptics.swipeThresholdArm()
                    }
                },
                finish: { shouldReply, wasCancelled in
                    let trigger = !wasCancelled && (shouldReply || armed)
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                        offset = 0
                        progress = 0
                        armed = false
                    }
                    if trigger { reply() }
                })
        )
        .accessibilityAction(named: "Reply", reply)
        .accessibilityAction(named: "React", actions)
    }
}

/// Disables iOS 26 full-content swipe-to-pop inside conversations so horizontal
/// drag-to-reply on incoming bubbles doesn't back out of the chat, while
/// keeping the leading screen-edge back gesture active.
struct ChatNavigationPopGuard: UIViewRepresentable {
    func makeUIView(context: Context) -> GuardView { GuardView() }
    func updateUIView(_ uiView: GuardView, context: Context) { uiView.attachIfNeeded() }
    static func dismantleUIView(_ uiView: GuardView, coordinator: ()) { uiView.restore() }

    @MainActor final class GuardView: UIView, UIGestureRecognizerDelegate {
        private weak var guardedNav: UINavigationController?
        private var previousContentPopEnabled: Bool?
        private weak var previousPopDelegate: UIGestureRecognizerDelegate?

        init() {
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }

        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }

        override func didMoveToSuperview() {
            super.didMoveToSuperview()
            attachIfNeeded()
        }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            attachIfNeeded()
            if window != nil && guardedNav == nil {
                DispatchQueue.main.async { [weak self] in self?.attachIfNeeded() }
            }
        }

        override func layoutSubviews() {
            super.layoutSubviews()
            attachIfNeeded()
        }

        func attachIfNeeded() {
            guard window != nil else { return }
            guard let nav = findNavigationController() else { return }
            // Keep interactive leading screen-edge swipe-back alive even when the native bar is hidden.
            if let pop = nav.interactivePopGestureRecognizer {
                if previousPopDelegate == nil && pop.delegate !== self {
                    previousPopDelegate = pop.delegate
                }
                pop.delegate = self
                if !pop.isEnabled { pop.isEnabled = true }
            }
            // Suppress "< Chats" text on pushed conversation headers so 375pt iPhone SE nav bars never collide.
            for vc in nav.viewControllers.dropLast() {
                if vc.navigationItem.backButtonDisplayMode != .minimal {
                    vc.navigationItem.backButtonDisplayMode = .minimal
                }
            }
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), let recognizer = nav.interactiveContentPopGestureRecognizer {
                if guardedNav !== nav {
                    restore()
                    guardedNav = nav
                    previousContentPopEnabled = recognizer.isEnabled
                }
                if recognizer.isEnabled { recognizer.isEnabled = false }
            }
            #endif
        }

        override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            guard let nav = findNavigationController() else { return false }
            return nav.viewControllers.count > 1
        }

        func restore() {
            if let nav = guardedNav, let pop = nav.interactivePopGestureRecognizer, pop.delegate === self {
                pop.delegate = previousPopDelegate
            }
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), let nav = guardedNav, let previous = previousContentPopEnabled {
                nav.interactiveContentPopGestureRecognizer?.isEnabled = previous
            }
            #endif
            guardedNav = nil
            previousContentPopEnabled = nil
            previousPopDelegate = nil
        }

        private func findNavigationController() -> UINavigationController? {
            var responder: UIResponder? = self
            while let current = responder {
                if let nav = current as? UINavigationController { return nav }
                if let vc = current as? UIViewController, let nav = vc.navigationController { return nav }
                responder = current.next
            }
            return nil
        }
    }
}
