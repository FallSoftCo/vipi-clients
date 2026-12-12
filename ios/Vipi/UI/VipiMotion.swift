import SwiftUI

/// Unified Vipi spring and timing tokens shared across 1:1 and group conversations.
enum VipiMotion: Sendable {
    static let snappy = Animation.spring(response: 0.24, dampingFraction: 0.86)
    static let smooth = Animation.spring(response: 0.34, dampingFraction: 0.90)
    static let gentle = Animation.spring(response: 0.44, dampingFraction: 0.92)
    /// Small ornaments ONLY — never text bubbles or layout containers.
    static let bouncyMicro = Animation.spring(response: 0.28, dampingFraction: 0.68)
    static let exitFast = Animation.spring(response: 0.18, dampingFraction: 1.00)
    static let inkCrossfade = Animation.easeOut(duration: 0.20)
    static let reducedFade = Animation.linear(duration: 0.12)
}

@discardableResult
func withVipiAnimation<Result>(
    _ animation: Animation = VipiMotion.snappy,
    reduceMotion: Bool,
    reduced: Animation? = nil,
    _ body: () throws -> Result
) rethrows -> Result {
    try withAnimation(reduceMotion ? reduced : animation, body)
}

private struct VipiAnimationModifier<V: Equatable>: ViewModifier {
    let animation: Animation
    let reduced: Animation?
    let value: V
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.animation(reduceMotion ? reduced : animation, value: value)
    }
}

private struct MessageInsertionTransitionModifier: ViewModifier {
    let active: Bool
    let outgoing: Bool
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func body(content: Content) -> some View {
        content.transition(
            active
                ? (reduceMotion
                    ? .opacity
                    : .asymmetric(
                        insertion: .move(edge: .bottom)
                            .combined(with: .opacity)
                            .combined(
                                with: .scale(
                                    scale: 0.97,
                                    anchor: outgoing ? .bottomTrailing : .bottomLeading
                                )
                            ),
                        removal: .opacity
                    ))
                : .identity
        )
    }
}

extension View {
    func vipiAnimation<V: Equatable>(
        _ animation: Animation,
        reduced: Animation? = nil,
        value: V
    ) -> some View {
        modifier(VipiAnimationModifier(animation: animation, reduced: reduced, value: value))
    }

    func vipiMessageInsertionTransition(active: Bool, outgoing: Bool) -> some View {
        modifier(MessageInsertionTransitionModifier(active: active, outgoing: outgoing))
    }
}

struct VipiPressStyle: ButtonStyle {
    var scale: CGFloat = 0.97
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed && !reduceMotion ? scale : 1.0)
            .opacity(configuration.isPressed && reduceMotion ? 0.82 : 1.0)
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: configuration.isPressed)
    }
}
