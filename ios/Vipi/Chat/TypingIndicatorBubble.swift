import SwiftUI

/// Ephemeral visual presence has no message, timestamp, sound, or announcement.
struct TypingIndicatorBubble: View {
    var visible: Bool = true

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase
    @State private var appeared = false

    private static let cycleSeconds: Double = 1.2
    private static let staggerSeconds: Double = 0.16
    private static let reducedOpacities: [Double] = [0.45, 0.70, 0.95]

    private var shouldAnimate: Bool {
        !reduceMotion && visible && appeared && scenePhase == .active
    }

    var body: some View {
        HStack {
            TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !shouldAnimate)) { context in
                let timestamp = context.date.timeIntervalSinceReferenceDate
                HStack(spacing: 5) {
                    ForEach(0..<3, id: \.self) { index in
                        let metrics = dotMetrics(index: index, timestamp: timestamp)
                        Circle()
                            .fill(VipiDesign.secondary)
                            .frame(width: 5, height: 5)
                            .scaleEffect(metrics.scale)
                            .opacity(metrics.opacity)
                            .offset(y: metrics.offsetY)
                    }
                }
                .padding(.horizontal, 16)
                .frame(height: 32)
                .background(VipiDesign.incomingBubble, in: RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
            }
            Spacer(minLength: 38)
        }
        .onAppear { appeared = true }
        .onDisappear { appeared = false }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Friend is typing")
        .accessibilityIdentifier("peer-typing-indicator")
    }

    private func dotMetrics(
        index: Int,
        timestamp: TimeInterval
    ) -> (opacity: Double, scale: CGFloat, offsetY: CGFloat) {
        if reduceMotion {
            return (Self.reducedOpacities[index], 1.0, 0)
        }
        let shifted = timestamp - Double(index) * Self.staggerSeconds
        let phase = (shifted / Self.cycleSeconds) * (2.0 * .pi)
        let normalized = max(0, min(1, 0.5 * (1.0 + sin(phase))))
        let wave = pow(normalized, 1.5)
        let opacity = 0.38 + (0.95 - 0.38) * wave
        let scale = 0.85 + (1.10 - 0.85) * wave
        let offsetY = -2.2 * wave
        return (opacity, scale, offsetY)
    }
}
