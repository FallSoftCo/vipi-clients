import SwiftUI

private func dampedSwipeTranslation(_ raw: CGFloat, outgoing: Bool) -> CGFloat {
    let valid = outgoing ? min(0, raw) : max(0, raw)
    let magnitude = abs(valid)
    guard magnitude > 0 else { return 0 }
    let resistanceStart: CGFloat = 44
    let maxTravel: CGFloat = 76
    let damped = magnitude <= resistanceStart ? magnitude : resistanceStart + (magnitude - resistanceStart) * 0.35
    let clamped = min(maxTravel, damped)
    return outgoing ? -clamped : clamped
}

struct MessagePan: UIGestureRecognizerRepresentable {
    let outgoing: Bool
    let rtl: Bool
    let changed: (CGFloat) -> Void
    let finish: (Bool) -> Void
    func makeCoordinator(converter: CoordinateSpaceConverter) -> Delegate { Delegate(outgoing: outgoing, rtl: rtl) }
    final class Pan: UIPanGestureRecognizer {
        var startedAt: TimeInterval = 0
        var startWindowX: CGFloat = .greatestFiniteMagnitude
        var windowWidth: CGFloat = 0
        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
            startedAt = ProcessInfo.processInfo.systemUptime
            if let touch = touches.first, let window = view?.window {
                startWindowX = touch.location(in: window).x
                windowWidth = window.bounds.width
            } else {
                startWindowX = .greatestFiniteMagnitude
                windowWidth = 0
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
        func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
            guard let pan = recognizer as? Pan, let view = pan.view,
                ProcessInfo.processInfo.systemUptime - pan.startedAt < 0.35
            else { return false }
            if pan.isInBackEdge(rtl: rtl) { return false }
            let velocity = pan.velocity(in: view)
            let logicalVx = rtl ? -velocity.x : velocity.x
            let validDirection = outgoing ? (logicalVx < 0) : (logicalVx > 0)
            guard validDirection else { return false }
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
        pan.cancelsTouchesInView = false
        return pan
    }
    func updateUIGestureRecognizer(_ recognizer: UIPanGestureRecognizer, context: Context) {
        context.coordinator.outgoing = outgoing
        context.coordinator.rtl = rtl
    }
    func handleUIGestureRecognizerAction(_ pan: UIPanGestureRecognizer, context: Context) {
        let p = pan.translation(in: pan.view)
        let logicalDx = rtl ? -p.x : p.x
        let validDx = outgoing ? min(0, logicalDx) : max(0, logicalDx)
        switch pan.state {
        case .began, .changed:
            changed(abs(p.y) * 1.8 < abs(validDx) ? dampedSwipeTranslation(validDx, outgoing: outgoing) : 0)
        case .ended:
            finish(abs(validDx) >= 56 && abs(p.y) * 1.8 < abs(validDx))
        case .cancelled, .failed:
            finish(false)
        default: break
        }
    }
}
struct MessageSwipeActions: ViewModifier {
    let outgoing: Bool
    let reply: () -> Void
    let actions: () -> Void
    @Environment(\.layoutDirection) private var direction
    @State private var offset: CGFloat = 0
    @State private var armed = false
    private let threshold: CGFloat = 56
    func body(content: Content) -> some View {
        let rtl = direction == .rightToLeft
        let visualOffset = rtl ? -offset : offset
        let progress = min(1, abs(offset) / threshold)
        ZStack(alignment: outgoing ? .trailing : .leading) {
            if abs(offset) > 4 {
                Image(systemName: "arrowshape.turn.up.left.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(armed ? VipiDesign.onHighlight : VipiDesign.secondary)
                    .frame(width: 34, height: 34)
                    .background(
                        armed ? VipiDesign.highlight : VipiDesign.subdued,
                        in: Circle()
                    )
                    .scaleEffect(max(0.55, progress) * (armed ? 1.12 : 1.0))
                    .opacity(Double(min(1, progress * 1.35)))
                    .padding(.horizontal, 10)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
            content
                .offset(x: visualOffset)
        }
        .contentShape(Rectangle())
        .gesture(
            MessagePan(
                outgoing: outgoing, rtl: rtl,
                changed: { value in
                    offset = value
                    let crossed = abs(value) >= threshold
                    if crossed && !armed {
                        armed = true
                        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    } else if !crossed && armed && abs(value) < threshold - 12 {
                        armed = false
                    }
                },
                finish: { shouldReply in
                    let trigger = shouldReply || armed
                    withAnimation(.interactiveSpring(response: 0.28, dampingFraction: 0.8)) {
                        offset = 0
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

    @MainActor final class GuardView: UIView {
        private weak var guardedNav: UINavigationController?
        private var previousContentPopEnabled: Bool?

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

        func restore() {
            #if compiler(>=6.2)
            if #available(iOS 26.0, *), let nav = guardedNav, let previous = previousContentPopEnabled {
                nav.interactiveContentPopGestureRecognizer?.isEnabled = previous
            }
            #endif
            guardedNav = nil
            previousContentPopEnabled = nil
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
