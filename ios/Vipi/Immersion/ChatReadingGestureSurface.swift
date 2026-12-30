import SwiftUI
import UIKit
import UIKit.UIGestureRecognizerSubclass

/// A decorative sizing view with no rendered text, action or AX subtree.
/// The measurement UILabel is never installed in a view hierarchy. This reserves
/// current wrapped geometry even when a failed row first arrives in native script
/// or a learned cue receives a new width or Dynamic Type proposal.
struct InertTextReservation: UIViewRepresentable {
    let text: String
    let minimumHeight: CGFloat
    var insets: UIEdgeInsets = .zero
    var fillsWidth: Bool = false
    func makeUIView(context: Context) -> Measure { Measure(frame: .zero) }
    func updateUIView(_ view: Measure, context: Context) {
        let category: UIContentSizeCategory
        switch context.environment.dynamicTypeSize {
        case .xSmall: category = .extraSmall
        case .small: category = .small
        case .medium: category = .medium
        case .large: category = .large
        case .xLarge: category = .extraLarge
        case .xxLarge: category = .extraExtraLarge
        case .xxxLarge: category = .extraExtraExtraLarge
        case .accessibility1: category = .accessibilityMedium
        case .accessibility2: category = .accessibilityLarge
        case .accessibility3: category = .accessibilityExtraLarge
        case .accessibility4: category = .accessibilityExtraExtraLarge
        case .accessibility5: category = .accessibilityExtraExtraExtraLarge
        @unknown default: category = .large
        }
        view.configure(
            text: text,
            font: .preferredFont(
                forTextStyle: .subheadline,
                compatibleWith: UITraitCollection(preferredContentSizeCategory: category)),
            minimumHeight: minimumHeight, insets: insets, fillsWidth: fillsWidth)
    }
    func sizeThatFits(_ proposal: ProposedViewSize, uiView: Measure, context: Context) -> CGSize? {
        uiView.sizeThatFits(
            CGSize(width: proposal.width ?? CGFloat.greatestFiniteMagnitude, height: CGFloat.greatestFiniteMagnitude))
    }
    @MainActor final class Measure: UIView {
        private let measurement = UILabel()
        private var minimumHeight: CGFloat = 0
        private var insets: UIEdgeInsets = .zero
        private var fillsWidth = false
        override init(frame: CGRect) {
            super.init(frame: frame)
            backgroundColor = .clear
            isOpaque = false
            isUserInteractionEnabled = false
            isAccessibilityElement = false
            accessibilityElementsHidden = true
            measurement.numberOfLines = 0
            measurement.lineBreakMode = .byWordWrapping
        }
        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }
        func configure(text: String, font: UIFont, minimumHeight: CGFloat, insets: UIEdgeInsets, fillsWidth: Bool) {
            measurement.text = text
            measurement.font = font
            self.minimumHeight = minimumHeight
            self.insets = insets
            self.fillsWidth = fillsWidth
            isAccessibilityElement = false
            accessibilityElementsHidden = true
            invalidateIntrinsicContentSize()
        }
        override var intrinsicContentSize: CGSize {
            sizeThatFits(CGSize(width: CGFloat.greatestFiniteMagnitude, height: CGFloat.greatestFiniteMagnitude))
        }
        override func sizeThatFits(_ size: CGSize) -> CGSize {
            let available = max(0, size.width)
            let horizontal = insets.left + insets.right
            let measured = measurement.sizeThatFits(
                CGSize(width: max(0, available - horizontal), height: CGFloat.greatestFiniteMagnitude))
            return CGSize(
                width: fillsWidth ? available : min(available, measured.width + horizontal),
                height: max(minimumHeight, measured.height + insets.top + insets.bottom))
        }
    }
}

/// Non-failing touch tracker that stays in `.possible` for the entire lifetime of active
/// touches so multi-touch suppression never resets mid-pinch and also observes touches
/// beginning on interactive controls such as `1×` inline grammar cards.
@MainActor final class MultiTouchTracker: UIGestureRecognizer {
    var onMultiTouchBegan: (() -> Void)?
    private(set) var isMultiTouchActive = false
    private(set) var lastMultiTouchAt: TimeInterval = 0
    private var activeTouchIDs: Set<ObjectIdentifier> = []

    override func canPrevent(_ preventedGestureRecognizer: UIGestureRecognizer) -> Bool { false }
    override func canBePrevented(by preventingGestureRecognizer: UIGestureRecognizer) -> Bool { false }

    func recordTouchesBegan(_ ids: [ObjectIdentifier]) {
        for id in ids { activeTouchIDs.insert(id) }
        if activeTouchIDs.count >= 2 && !isMultiTouchActive {
            isMultiTouchActive = true
            onMultiTouchBegan?()
        }
    }

    func recordTouchesEnded(_ ids: [ObjectIdentifier], now: TimeInterval = ProcessInfo.processInfo.systemUptime) {
        for id in ids { activeTouchIDs.remove(id) }
        if activeTouchIDs.isEmpty && isMultiTouchActive {
            isMultiTouchActive = false
            lastMultiTouchAt = now
        }
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        recordTouchesBegan(touches.map(ObjectIdentifier.init))
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        if activeTouchIDs.count >= 2 && !isMultiTouchActive {
            isMultiTouchActive = true
            onMultiTouchBegan?()
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        recordTouchesEnded(touches.map(ObjectIdentifier.init))
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        recordTouchesEnded(touches.map(ObjectIdentifier.init))
    }

    override func reset() {
        activeTouchIDs.removeAll()
        if isMultiTouchActive {
            isMultiTouchActive = false
            lastMultiTouchAt = ProcessInfo.processInfo.systemUptime
        }
        super.reset()
    }
}

@MainActor private final class TouchPressRecognizer: UIGestureRecognizer {
    var onPressBegan: ((CGPoint) -> Void)?
    var onPressEnded: (() -> Void)?
    var isMultiTouchActive: () -> Bool = { false }
    private var origin: CGPoint?
    private var trackingPress = false

    override func canPrevent(_ preventedGestureRecognizer: UIGestureRecognizer) -> Bool { false }
    override func canBePrevented(by preventingGestureRecognizer: UIGestureRecognizer) -> Bool { false }

    func cancelActivePress() {
        finishPress()
        if state == .began || state == .changed {
            state = .cancelled
        } else if state == .possible {
            state = .failed
        }
    }

    private func finishPress() {
        guard trackingPress else { return }
        trackingPress = false
        origin = nil
        onPressEnded?()
    }

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent) {
        if isMultiTouchActive() || touches.count > 1 || (event.allTouches?.count ?? 0) > 1 {
            cancelActivePress()
            return
        }
        guard state == .possible, let touch = touches.first else { return }
        let window = (view as? UIWindow) ?? view?.window
        let point = touch.location(in: window)
        origin = point
        trackingPress = true
        state = .began
        onPressBegan?(point)
    }

    override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent) {
        if isMultiTouchActive() || touches.count > 1 {
            cancelActivePress()
            return
        }
        guard let start = origin, let touch = touches.first else { return }
        let window = (view as? UIWindow) ?? view?.window
        let current = touch.location(in: window)
        if hypot(current.x - start.x, current.y - start.y) > 8 {
            state = .cancelled
            finishPress()
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent) {
        state = .ended
        finishPress()
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent) {
        state = .cancelled
        finishPress()
    }

    override func reset() {
        finishPress()
        super.reset()
    }
}

/// One recognizer owner for the actual conversation viewport. UIKit arbitrates
/// tap/double-tap/hold before playback; native scrolling and editable controls win.
struct ChatReadingGestureSurface: UIViewRepresentable {
    let reading: ChatReadingState
    var onTouch: (() -> Void)? = nil
    func makeUIView(context: Context) -> Capture { Capture(reading: reading) }
    func updateUIView(_ view: Capture, context: Context) {
        view.reading = reading
        view.onTouch = onTouch
    }
    static func dismantleUIView(_ view: Capture, coordinator: ()) { view.detach() }
    @MainActor final class Capture: UIView, UIGestureRecognizerDelegate {
        var reading: ChatReadingState
        var onTouch: (() -> Void)?
        private weak var installedWindow: UIWindow?
        private var lastTouchRequiresDoubleTapFailure = false
        private lazy var multiTouch = MultiTouchTracker()
        private lazy var press = TouchPressRecognizer()
        private lazy var single = UITapGestureRecognizer(target: self, action: #selector(tapped(_:)))
        private lazy var double = UITapGestureRecognizer(target: self, action: #selector(doubleTapped(_:)))
        private lazy var triple = UITapGestureRecognizer(target: self, action: #selector(tripleTapped(_:)))
        private lazy var hold = UILongPressGestureRecognizer(target: self, action: #selector(held(_:)))
        init(reading: ChatReadingState) {
            self.reading = reading
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }
        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }
        override func didMoveToWindow() {
            super.didMoveToWindow()
            detach()
            guard let window else { return }
            double.numberOfTapsRequired = 2
            triple.numberOfTapsRequired = 3
            hold.minimumPressDuration = 0.35
            hold.allowableMovement = 10
            multiTouch.delaysTouchesBegan = false
            multiTouch.delaysTouchesEnded = false
            press.delaysTouchesBegan = false
            press.delaysTouchesEnded = false
            press.isMultiTouchActive = { [weak self] in
                self?.multiTouch.isMultiTouchActive ?? false
            }
            press.onPressBegan = { [weak self] point in
                guard let self, let window = self.installedWindow else { return }
                guard !self.multiTouch.isMultiTouchActive else { return }
                let rtl = window.effectiveUserInterfaceLayoutDirection == .rightToLeft
                if let cornerID = self.reading.cornerArmingCandidateID(at: point, rtl: rtl) {
                    self.reading.setPressedMessage(nil)
                    self.reading.setCornerArmingMessage(cornerID)
                } else {
                    self.reading.setCornerArmingMessage(nil)
                    self.reading.setPressedMessage(self.reading.pressableMessageID(at: point))
                }
            }
            press.onPressEnded = { [weak self] in
                self?.reading.setPressedMessage(nil)
                self?.reading.setCornerArmingMessage(nil)
            }
            multiTouch.onMultiTouchBegan = { [weak self] in
                guard let self else { return }
                self.press.cancelActivePress()
                self.reading.setPressedMessage(nil)
                self.reading.setCornerArmingMessage(nil)
                if self.reading.holding {
                    self.reading.releaseHold()
                }
            }
            for recognizer in [multiTouch, press, single, double, triple, hold] {
                recognizer.delegate = self
                recognizer.cancelsTouchesInView = false
                window.addGestureRecognizer(recognizer)
            }
            installedWindow = window
        }
        func detach() {
            for recognizer in [multiTouch, press, single, double, triple, hold] {
                installedWindow?.removeGestureRecognizer(recognizer)
            }
            installedWindow = nil
            multiTouch.reset()
            reading.setPressedMessage(nil)
            reading.setCornerArmingMessage(nil)
            reading.releaseHold()
        }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRequireFailureOf otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            if otherGestureRecognizer === multiTouch || gestureRecognizer === multiTouch { return false }
            if otherGestureRecognizer === press || gestureRecognizer === press { return false }
            if otherGestureRecognizer === hold { return true }
            if gestureRecognizer === single && otherGestureRecognizer === double {
                return lastTouchRequiresDoubleTapFailure
            }
            if gestureRecognizer === double && otherGestureRecognizer === triple {
                return true
            }
            return false
        }
        private func isBlockedControl(_ touchView: UIView?) -> Bool {
            var view = touchView
            while let candidate = view {
                if candidate is UIControl
                    || (candidate.isAccessibilityElement && candidate.accessibilityTraits.contains(.button))
                    || candidate is UINavigationBar || candidate is UIToolbar
                    || (candidate as? UITextView)?.isEditable == true || candidate is UITextField
                {
                    return true
                }
                view = candidate.superview
            }
            return false
        }
        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard let window, !isHidden, alpha > 0, bounds.width > 0, bounds.height > 0,
                convert(bounds, to: window).contains(touch.location(in: window))
            else { return false }
            // MultiTouchTracker unconditionally observes all touches in the timeline, including 1× grammar cards.
            if gestureRecognizer === multiTouch { return true }
            if multiTouch.isMultiTouchActive { return false }
            onTouch?()
            let point = touch.location(in: window)
            if gestureRecognizer === single {
                lastTouchRequiresDoubleTapFailure = reading.rowSupportsDoubleTap(at: point)
            }
            if reading.isActionOverlayOpen && reading.pointInOverlayControls(point) { return false }
            // Let the direct-tap reaction chip button own all touch gestures without firing hold, press, playback, or dismissal.
            if reading.pointInReactionCue(point) { return false }
            // VoiceOver owns its double tap. Equivalent named native actions remain available.
            if UIAccessibility.isVoiceOverRunning || reading.pointInHint(point) { return false }
            if isBlockedControl(touch.view) { return false }
            let rtl = window.effectiveUserInterfaceLayoutDirection == .rightToLeft
            if gestureRecognizer === press {
                return reading.cornerArmingCandidateID(at: point, rtl: rtl) != nil
                    || reading.pressableMessageID(at: point) != nil
            }
            if gestureRecognizer === hold, reading.cornerArmingCandidateID(at: point, rtl: rtl) != nil {
                VipiHaptics.prepareReactionMenuOpen()
            }
            return true
        }
        override func gestureRecognizerShouldBegin(_ gestureRecognizer: UIGestureRecognizer) -> Bool {
            if gestureRecognizer === hold {
                return !multiTouch.isMultiTouchActive && gestureRecognizer.numberOfTouches == 1
            }
            if gestureRecognizer === single || gestureRecognizer === double || gestureRecognizer === triple {
                return !multiTouch.isMultiTouchActive
            }
            return true
        }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
        ) -> Bool {
            gestureRecognizer === multiTouch || other === multiTouch
                || gestureRecognizer === press || other === press
                || gestureRecognizer is UIPinchGestureRecognizer
                || other is UIPinchGestureRecognizer
        }
        @objc private func tapped(_ gesture: UITapGestureRecognizer) {
            if multiTouch.isMultiTouchActive
                || ProcessInfo.processInfo.systemUptime - multiTouch.lastMultiTouchAt < 0.25
            {
                return
            }
            if gesture.state == .ended, let window {
                let point = gesture.location(in: window)
                if reading.isActionOverlayOpen && !reading.pointInOverlayControls(point) {
                    reading.onOverlayDismiss?()
                    return
                }
                reading.tap(at: point)
            }
        }
        @objc private func doubleTapped(_ gesture: UITapGestureRecognizer) {
            if multiTouch.isMultiTouchActive
                || ProcessInfo.processInfo.systemUptime - multiTouch.lastMultiTouchAt < 0.25
            {
                return
            }
            if gesture.state == .ended, let window {
                let point = gesture.location(in: window)
                if reading.rowSupportsScriptSwitch(at: point) {
                    VipiHaptics.scriptSwitchDoubleTap()
                }
                reading.doubleTap(at: point)
            }
        }
        @objc private func tripleTapped(_ gesture: UITapGestureRecognizer) {
            if multiTouch.isMultiTouchActive
                || ProcessInfo.processInfo.systemUptime - multiTouch.lastMultiTouchAt < 0.25
            {
                return
            }
            if gesture.state == .ended, let window {
                let point = gesture.location(in: window)
                let h = max(1.0, Double(window.bounds.height))
                VipiHaptics.scriptSwitchDoubleTap()
                ViewportVoiceMirrorController.shared.toggleFromTripleTap(anchorYNormalized: Double(point.y) / h)
            }
        }
        @objc private func held(_ gesture: UILongPressGestureRecognizer) {
            switch gesture.state {
            case .began:
                guard gesture.numberOfTouches == 1, !multiTouch.isMultiTouchActive else { return }
                if let window {
                    let point = gesture.location(in: window)
                    let rtl = window.effectiveUserInterfaceLayoutDirection == .rightToLeft
                    if let bubble = reading.bubbleAction(at: point, rtl: rtl),
                        bubble.allowReaction,
                        !bubble.hasAppliedReactions
                    {
                        reading.hold(at: point, forReactionMenu: true)
                        VipiHaptics.reactionMenuOpen()
                        bubble.trigger()
                    } else if reading.isActionOverlayOpen && !reading.pointInOverlayControls(point) {
                        reading.setPressedMessage(nil)
                        reading.onOverlayDismiss?()
                    } else {
                        let shouldRevealHaptic = reading.canRevealOnHold(at: point)
                        reading.hold(at: point)
                        if shouldRevealHaptic {
                            VipiHaptics.immersionRevealHold()
                        }
                    }
                }
            case .ended, .cancelled, .failed: reading.releaseHold()
            default: break
            }
        }
    }
}
