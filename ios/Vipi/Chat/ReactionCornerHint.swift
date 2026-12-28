import SwiftUI
import VipiCore

/// Encrypted account-vault counter for retiring the Day-1 reaction corner cue after 3 opens.
enum ReactionCornerHintStore {
    private static let kind = "local"
    private static let key = "reaction-corner-opens"

    static func openCount(_ vault: MessageVault?) -> Int {
        guard let vault else { return 0 }
        return (try? vault.transaction { try openCountInTransaction(vault) }) ?? 0
    }

    static func openCountInTransaction(_ vault: MessageVault) throws -> Int {
        guard let bytes = try vault.get(kind, key) else { return 0 }
        if let count = Int(String(decoding: bytes, as: UTF8.self)), count >= 0 {
            return count
        }
        if let decoded = try? JSONDecoder().decode(Int.self, from: bytes), decoded >= 0 {
            return decoded
        }
        return 0
    }

    static func isRetired(_ vault: MessageVault?) -> Bool {
        ReactionCornerHintPolicy.isRetired(openCount: openCount(vault))
    }

    @discardableResult
    static func recordOpen(_ vault: MessageVault?) -> Int {
        guard let vault else { return 0 }
        return
            (try? vault.transaction {
                let current = try openCountInTransaction(vault)
                let next = current < Int.max ? current + 1 : Int.max
                try vault.put(kind, key, Data(String(next).utf8))
                return next
            }) ?? 0
    }
}

enum ReactionCornerMetrics {
    static let outwardCornerGap: CGFloat = 4
    static let restingChipSize: CGFloat = 26
    static let armingChipSize: CGFloat = 28
    static let restingTapTargetSize: CGFloat = 44
    static let restingVisualInset: CGFloat = (restingTapTargetSize - restingChipSize) / 2
}

/// Clearly visible, tactile Day-1 resting reaction chip anchored outside the top-outer bubble corner.
struct ReactionCornerRestingMark: View {
    let outgoing: Bool
    var onTap: (() -> Void)? = nil
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.vipiMessageSwiping) private var isMessageSwiping

    private var chip: some View {
        Image(systemName: "face.smiling")
            .font(.system(size: 14, weight: .medium))
            .foregroundStyle(VipiDesign.ink.opacity(0.82))
            .frame(
                width: ReactionCornerMetrics.restingChipSize,
                height: ReactionCornerMetrics.restingChipSize
            )
            .background(
                Circle()
                    .fill(VipiDesign.surface.opacity(0.96))
                    .overlay(Circle().strokeBorder(VipiDesign.bubbleBorder.opacity(0.55), lineWidth: 1))
            )
            .shadow(
                color: .black.opacity(colorScheme == .dark ? 0.28 : 0.12),
                radius: 3,
                y: 1
            )
    }

    var body: some View {
        if let onTap {
            Button {
                guard !isMessageSwiping else { return }
                VipiHaptics.reactionMenuOpen()
                onTap()
            } label: {
                chip
                    .frame(
                        width: ReactionCornerMetrics.restingTapTargetSize,
                        height: ReactionCornerMetrics.restingTapTargetSize
                    )
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(isMessageSwiping)
            .allowsHitTesting(!isMessageSwiping)
            .accessibilityLabel("React to message")
            .accessibilityIdentifier("reaction-corner-cue")
        } else {
            chip
                .allowsHitTesting(false)
                .accessibilityHidden(true)
        }
    }
}

/// Immediate localized corner arming cue shown during the ~350ms hold before the reaction bar blooms.
struct ReactionCornerArmingCue: View {
    let outgoing: Bool

    var body: some View {
        Image(systemName: "face.smiling")
            .font(.system(size: 15, weight: .semibold))
            .foregroundStyle(VipiDesign.highlight)
            .frame(
                width: ReactionCornerMetrics.armingChipSize,
                height: ReactionCornerMetrics.armingChipSize
            )
            .background(
                Circle()
                    .fill(VipiDesign.surface)
                    .overlay(Circle().strokeBorder(VipiDesign.highlight.opacity(0.55), lineWidth: 1.25))
                    .shadow(color: VipiDesign.highlight.opacity(0.28), radius: 7, y: 1)
            )
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}

/// Subtle radial glow localized to the top-outer bubble corner while arming reactions.
struct ReactionCornerBubbleGlow<S: InsettableShape>: View {
    let shape: S
    let outgoing: Bool
    let isArming: Bool
    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var glowOrigin: UnitPoint {
        let isRTL = layoutDirection == .rightToLeft
        let leftCorner = isRTL ? !outgoing : outgoing
        return UnitPoint(x: leftCorner ? 0.08 : 0.92, y: 0.10)
    }

    var body: some View {
        ZStack {
            shape.fill(
                RadialGradient(
                    colors: [
                        VipiDesign.highlight.opacity(isArming ? 0.24 : 0),
                        VipiDesign.highlight.opacity(isArming ? 0.07 : 0),
                        .clear
                    ],
                    center: glowOrigin,
                    startRadius: 2,
                    endRadius: 72
                )
            )
            shape.strokeBorder(VipiDesign.highlight.opacity(isArming ? 0.34 : 0), lineWidth: 1.25)
        }
        .allowsHitTesting(false)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isArming)
    }
}

extension FriendConversationView {
    var restingReactionCornerMessageID: UUID? {
        guard !ui.reactionCornerRetired, !isMessageRequest, ui.supportsReactions else { return nil }
        return ui.messages.last { item in
            let reactionCapable = ["accepted", "delivered", "read"].contains(item.state)
            let hasReactions = messageReactions(item).contains { $0.emoji != nil }
            return reactionCapable && !hasReactions
        }?.id
    }

    func recordReactionOverlayOpen() {
        let count = ReactionCornerHintStore.recordOpen(chat.feedbackVault)
        ui.reactionCornerRetired = ReactionCornerHintPolicy.isRetired(openCount: count)
    }
}
