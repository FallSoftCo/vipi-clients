import SwiftUI
import UIKit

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
        private lazy var single = UITapGestureRecognizer(target: self, action: #selector(tapped(_:)))
        private lazy var double = UITapGestureRecognizer(target: self, action: #selector(doubleTapped(_:)))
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
            hold.minimumPressDuration = 0.35
            hold.allowableMovement = 10
            for recognizer in [single, double, hold] {
                recognizer.delegate = self
                recognizer.cancelsTouchesInView = false
                window.addGestureRecognizer(recognizer)
            }
            installedWindow = window
        }
        func detach() {
            for recognizer in [single, double, hold] { installedWindow?.removeGestureRecognizer(recognizer) }
            installedWindow = nil
            reading.releaseHold()
        }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRequireFailureOf otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            if otherGestureRecognizer === hold { return true }
            if gestureRecognizer === single && otherGestureRecognizer === double {
                return lastTouchRequiresDoubleTapFailure
            }
            return false
        }
        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard let window, !isHidden, alpha > 0, bounds.width > 0, bounds.height > 0,
                convert(bounds, to: window).contains(touch.location(in: window))
            else { return false }
            onTouch?()
            let point = touch.location(in: window)
            if gestureRecognizer === single {
                lastTouchRequiresDoubleTapFailure = reading.rowSupportsDoubleTap(at: point)
            }
            if reading.isActionOverlayOpen && reading.pointInOverlayControls(point) { return false }
            // VoiceOver owns its double tap. Equivalent named native actions remain available.
            if UIAccessibility.isVoiceOverRunning || reading.pointInHint(point) { return false }
            var view = touch.view
            while let candidate = view {
                if candidate is UIControl
                    || (candidate.isAccessibilityElement && candidate.accessibilityTraits.contains(.button))
                    || candidate is UINavigationBar || candidate is UIToolbar
                    || (candidate as? UITextView)?.isEditable == true || candidate is UITextField
                {
                    return false
                }
                view = candidate.superview
            }
            if gestureRecognizer === hold {
                let rtl = window.effectiveUserInterfaceLayoutDirection == .rightToLeft
                if reading.bubbleAction(at: point, rtl: rtl) != nil {
                    VipiHaptics.prepareReactionMenuOpen()
                }
            }
            return true
        }
        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer
        ) -> Bool { false }
        @objc private func tapped(_ gesture: UITapGestureRecognizer) {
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
            if gesture.state == .ended, let window {
                reading.doubleTap(at: gesture.location(in: window))
            }
        }
        @objc private func held(_ gesture: UILongPressGestureRecognizer) {
            switch gesture.state {
            case .began:
                if let window {
                    let point = gesture.location(in: window)
                    reading.hold(at: point)
                    let rtl = window.effectiveUserInterfaceLayoutDirection == .rightToLeft
                    if let bubble = reading.bubbleAction(at: point, rtl: rtl) {
                        VipiHaptics.reactionMenuOpen()
                        bubble.trigger()
                    } else if reading.isActionOverlayOpen && !reading.pointInOverlayControls(point) {
                        reading.onOverlayDismiss?()
                    }
                }
            case .ended, .cancelled, .failed: reading.releaseHold()
            default: break
            }
        }
    }
}
