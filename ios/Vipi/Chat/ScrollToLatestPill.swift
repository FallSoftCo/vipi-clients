import SwiftUI

/// Floating jump-to-latest pill shared by 1:1 and group conversations.
struct ScrollToLatestPill: View {
    let unreadCount: Int
    let onTap: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var tapCount = 0

    var body: some View {
        Button {
            tapCount += 1
            onTap()
        } label: {
            if unreadCount == 0 {
                Image(systemName: "chevron.down")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .frame(width: 44, height: 44)
                    .background(VipiDesign.surface, in: Circle())
                    .overlay(Circle().strokeBorder(VipiDesign.outline.opacity(0.55), lineWidth: 0.75))
                    .shadow(color: .black.opacity(0.18), radius: 8, y: 3)
                    .contentShape(Circle())
            } else {
                HStack(spacing: 6) {
                    Image(systemName: "chevron.down")
                        .font(.footnote.weight(.semibold))
                    Text("New messages")
                        .font(.subheadline.weight(.medium))
                    Text(unreadCount, format: .number)
                        .font(.caption.weight(.semibold))
                        .monospacedDigit()
                        .contentTransition(.numericText(value: Double(unreadCount)))
                }
                .foregroundStyle(VipiDesign.onHighlight)
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(VipiDesign.highlight, in: Capsule())
                .shadow(color: .black.opacity(0.18), radius: 8, y: 3)
                .contentShape(Capsule())
            }
        }
        .buttonStyle(VipiPressStyle())
        .sensoryFeedback(VipiHaptics.scrollToLatestTap, trigger: tapCount)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: unreadCount > 0)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: unreadCount)
        .accessibilityLabel("Jump to latest messages")
        .accessibilityIdentifier("conversation-latest")
    }
}

struct ScrollToLatestOverlay: View {
    let visible: Bool
    let unreadCount: Int
    let onTap: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            HStack {
                Spacer(minLength: 0)
                if visible {
                    ScrollToLatestPill(unreadCount: unreadCount, onTap: onTap)
                        .transition(
                            reduceMotion
                                ? .opacity
                                : .scale(scale: 0.82, anchor: .bottom).combined(with: .opacity)
                        )
                }
            }
            .padding(.trailing, 12)
            .padding(.bottom, 24)
        }
        .animation(
            reduceMotion
                ? VipiMotion.reducedFade
                : (visible ? VipiMotion.snappy : VipiMotion.exitFast),
            value: visible
        )
    }
}
