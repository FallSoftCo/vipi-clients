import SwiftUI
import VipiCore

/// Directional horizontal slide transition for multi-step onboarding and auth sheets.
private struct StepSlideTransitionModifier: ViewModifier {
    let direction: StepSlideDirection
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private func edge(for stepEdge: StepHorizontalEdge) -> Edge {
        switch stepEdge {
        case .leading: .leading
        case .trailing: .trailing
        }
    }

    func body(content: Content) -> some View {
        let spec = NavigationMotionMath.stepTransitionSpec(direction: direction, reduceMotion: reduceMotion)
        let transition: AnyTransition =
            if let insertionEdge = spec.insertionEdge, let removalEdge = spec.removalEdge {
                .asymmetric(
                    insertion: .move(edge: edge(for: insertionEdge)).combined(with: .opacity),
                    removal: .move(edge: edge(for: removalEdge)).combined(with: .opacity)
                )
            } else {
                .opacity
            }
        return content.transition(transition)
    }
}

private struct VipiValidationErrorTransitionModifier: ViewModifier {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.transition(
            reduceMotion
                ? .opacity
                : .move(edge: .top).combined(with: .opacity)
        )
    }
}

private struct VipiValidationErrorAnimationModifier<Value: Equatable>: ViewModifier {
    let hasError: Bool
    let value: Value
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.animation(
            reduceMotion
                ? VipiMotion.reducedFade
                : (hasError ? VipiMotion.snappy : VipiMotion.exitFast),
            value: value
        )
    }
}

private struct VipiValidationErrorHapticModifier<Value: Equatable>: ViewModifier {
    let trigger: Value
    let isActive: (Value) -> Bool

    func body(content: Content) -> some View {
        content.sensoryFeedback(VipiHaptics.validationError, trigger: trigger) { previous, current in
            isActive(current) && previous != current
        }
    }
}

/// Prominent filled button style with `0.97×` tactile press scale and accessible disabled state.
struct VipiProminentButtonStyle: ButtonStyle {
    var cornerRadius: CGFloat = 14
    var verticalPadding: CGFloat = 12
    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .fontWeight(.semibold)
            .foregroundStyle(isEnabled ? VipiDesign.onHighlight : VipiDesign.secondary)
            .padding(.horizontal, 16)
            .padding(.vertical, verticalPadding)
            .background(
                isEnabled ? VipiDesign.highlight : VipiDesign.secondary.opacity(0.22),
                in: RoundedRectangle(cornerRadius: cornerRadius)
            )
            .scaleEffect(
                configuration.isPressed && isEnabled && !reduceMotion
                    ? NavigationMotionMath.primaryPressScale
                    : 1.0
            )
            .opacity(configuration.isPressed && isEnabled && reduceMotion ? 0.82 : 1.0)
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: configuration.isPressed)
            .contentShape(RoundedRectangle(cornerRadius: cornerRadius))
    }
}

extension View {
    func vipiStepSlideTransition(direction: StepSlideDirection) -> some View {
        modifier(StepSlideTransitionModifier(direction: direction))
    }

    func vipiValidationErrorTransition() -> some View {
        modifier(VipiValidationErrorTransitionModifier())
    }

    func vipiValidationErrorAnimation<Value: Equatable>(hasError: Bool, value: Value) -> some View {
        modifier(VipiValidationErrorAnimationModifier(hasError: hasError, value: value))
    }

    func vipiValidationErrorFeedback<Value: Equatable>(
        trigger: Value,
        isActive: @escaping (Value) -> Bool
    ) -> some View {
        modifier(VipiValidationErrorHapticModifier(trigger: trigger, isActive: isActive))
    }
}
