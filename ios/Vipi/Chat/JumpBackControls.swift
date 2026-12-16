import SwiftUI
import VipiCore

/// Calm, dismissible floating breadcrumb ("Back to reading ↓") displayed above the composer
/// after jumping away via a quoted reply, Smart Media Drawer, Search, or Unread Digest.
struct JumpBackPill: View {
    let anchor: JumpBackAnchor
    let onReturn: () -> Void
    let onDismiss: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var tapCount = 0

    var body: some View {
        HStack(spacing: 4) {
            Button {
                tapCount += 1
                onReturn()
            } label: {
                HStack(spacing: 6) {
                    Text(verbatim: anchor.label)
                        .font(.subheadline.weight(.medium))
                        .lineLimit(1)
                    Image(systemName: "arrow.down")
                        .font(.caption.weight(.bold))
                        .accessibilityHidden(true)
                }
                .foregroundStyle(VipiDesign.ink)
                .padding(.leading, 14)
                .padding(.trailing, 8)
                .frame(minHeight: 40)
                .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityLabel("\(anchor.label), return to previous reading position")
            .accessibilityIdentifier("conversation-jump-back")

            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Dismiss return breadcrumb")
            .accessibilityIdentifier("conversation-jump-back-dismiss")
        }
        .padding(.trailing, 4)
        .background(.regularMaterial, in: Capsule())
        .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        .shadow(color: .black.opacity(0.14), radius: 6, y: 2)
        .sensoryFeedback(VipiHaptics.scrollToLatestTap, trigger: tapCount)
    }
}

/// Coordinates the floating "Back to reading ↓" breadcrumb and the jump-to-latest FAB above
/// the composer so they never overlap across phone, iPad, or Dynamic Type sizes.
struct ConversationFloatingNavigationOverlay: View {
    let showJumpToLatest: Bool
    let unreadCount: Int
    let jumpBackAnchor: JumpBackAnchor?
    let onJumpToLatest: () -> Void
    let onJumpBack: () -> Void
    let onDismissJumpBack: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var showsLatestPill: Bool {
        guard showJumpToLatest else { return false }
        if let anchor = jumpBackAnchor, anchor.wasFollowingLatest, unreadCount == 0 {
            return false
        }
        return true
    }

    var body: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) {
                    if let anchor = jumpBackAnchor {
                        JumpBackPill(
                            anchor: anchor,
                            onReturn: onJumpBack,
                            onDismiss: onDismissJumpBack
                        )
                        .transition(pillTransition)
                    }
                    Spacer(minLength: 0)
                    if showsLatestPill {
                        ScrollToLatestPill(unreadCount: unreadCount, onTap: onJumpToLatest)
                            .transition(pillTransition)
                    }
                }
                VStack(alignment: .trailing, spacing: 8) {
                    if let anchor = jumpBackAnchor {
                        JumpBackPill(
                            anchor: anchor,
                            onReturn: onJumpBack,
                            onDismiss: onDismissJumpBack
                        )
                        .transition(pillTransition)
                    }
                    if showsLatestPill {
                        ScrollToLatestPill(unreadCount: unreadCount, onTap: onJumpToLatest)
                            .transition(pillTransition)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .trailing)
            }
            .padding(.horizontal, 12)
            .padding(.bottom, 24)
        }
        .animation(
            reduceMotion
                ? VipiMotion.reducedFade
                : ((jumpBackAnchor != nil || showsLatestPill) ? VipiMotion.snappy : VipiMotion.exitFast),
            value: jumpBackAnchor?.returnMessageID
        )
        .animation(
            reduceMotion
                ? VipiMotion.reducedFade
                : (showsLatestPill ? VipiMotion.snappy : VipiMotion.exitFast),
            value: showsLatestPill
        )
    }

    private var pillTransition: AnyTransition {
        reduceMotion
            ? .opacity
            : .scale(scale: 0.86, anchor: .bottom).combined(with: .opacity)
    }
}
