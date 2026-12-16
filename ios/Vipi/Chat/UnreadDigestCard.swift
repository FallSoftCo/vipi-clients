import SwiftUI
import VipiCore

/// Calm collapsible Guava card rendered at the unread divider when a conversation opens with
/// `>= 15` unread messages. Strictly deterministic & zero-LLM; every row is 1-tap jumpable.
struct UnreadDigestCard: View {
    let digest: UnreadDigest
    let onJump: (UUID, Int64) -> Void
    let onDismiss: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var expanded = true

    var body: some View {
        VStack(spacing: 10) {
            HStack(spacing: 8) {
                Rectangle()
                    .fill(VipiDesign.highlight.opacity(0.32))
                    .frame(height: 0.75)
                Text("\(digest.totalUnreadCount) unread")
                    .font(.caption2.weight(.semibold))
                    .monospacedDigit()
                    .foregroundStyle(VipiDesign.accent)
                Rectangle()
                    .fill(VipiDesign.highlight.opacity(0.32))
                    .frame(height: 0.75)
            }
            .padding(.horizontal, 6)
            .accessibilityIdentifier("unread-digest-divider")

            VStack(alignment: .leading, spacing: 0) {
                HStack(spacing: 10) {
                    Button {
                        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                            expanded.toggle()
                        }
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "sparkles")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.accent)
                                .frame(width: 28, height: 28)
                                .background(VipiDesign.highlight.opacity(0.14), in: Circle())
                                .accessibilityHidden(true)

                            VStack(alignment: .leading, spacing: 1) {
                                Text("Catch me up")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiDesign.ink)
                                Text("\(digest.totalUnreadCount) unread messages")
                                    .font(.caption)
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                            Spacer(minLength: 4)
                            Image(systemName: "chevron.down")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.secondary)
                                .rotationEffect(.degrees(expanded ? 0 : -90))
                        }
                        .frame(minHeight: 40)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Catch me up, \(digest.totalUnreadCount) unread messages")
                    .accessibilityHint(expanded ? "Collapse unread digest" : "Expand unread digest")
                    .accessibilityIdentifier("unread-digest-toggle")

                    Button(action: onDismiss) {
                        Image(systemName: "xmark")
                            .font(.caption2.weight(.bold))
                            .foregroundStyle(VipiDesign.secondary)
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Dismiss unread digest")
                    .accessibilityIdentifier("unread-digest-dismiss")
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 10)

                if expanded {
                    Divider()
                        .overlay(VipiDesign.bubbleBorder)
                        .padding(.horizontal, 14)

                    if digest.rows.isEmpty {
                        Button {
                            onJump(digest.firstUnreadMessageID, digest.firstUnreadTimestampMs)
                        } label: {
                            HStack(spacing: 10) {
                                Image(systemName: "text.bubble")
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.accent)
                                    .frame(width: 24)
                                Text("Jump to first unread message")
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer(minLength: 4)
                                Image(systemName: "chevron.forward")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                            .padding(.horizontal, 14)
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("unread-digest-first-unread")
                    } else {
                        VStack(spacing: 0) {
                            ForEach(Array(digest.rows.enumerated()), id: \.element.id) { index, row in
                                if index > 0 {
                                    Divider()
                                        .overlay(VipiDesign.separator.opacity(0.6))
                                        .padding(.leading, 48)
                                }
                                Button {
                                    onJump(row.firstTargetMessageID, row.firstTargetTimestampMs)
                                } label: {
                                    HStack(spacing: 10) {
                                        Image(systemName: symbol(for: row.category))
                                            .font(.subheadline.weight(.medium))
                                            .foregroundStyle(VipiDesign.accent)
                                            .frame(width: 24)
                                            .accessibilityHidden(true)

                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(title(for: row.category))
                                                .font(.subheadline.weight(.medium))
                                                .foregroundStyle(VipiDesign.ink)
                                            if let detail = row.detailHint, !detail.isEmpty {
                                                Text(verbatim: detail)
                                                    .font(.caption2)
                                                    .foregroundStyle(VipiDesign.secondary)
                                                    .lineLimit(1)
                                            }
                                        }

                                        Spacer(minLength: 6)

                                        Text(row.count, format: .number)
                                            .font(.caption.weight(.semibold))
                                            .monospacedDigit()
                                            .foregroundStyle(VipiDesign.accent)
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 3)
                                            .background(VipiDesign.highlight.opacity(0.14), in: Capsule())

                                        Image(systemName: "chevron.forward")
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(VipiDesign.secondary)
                                            .accessibilityHidden(true)
                                    }
                                    .padding(.horizontal, 14)
                                    .frame(minHeight: 44)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)
                                .accessibilityIdentifier("unread-digest-row-\(row.category.rawValue)")
                            }
                        }
                        .padding(.bottom, 4)
                    }
                }
            }
            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(VipiDesign.highlight.opacity(0.28), lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.06), radius: 6, y: 2)
        }
        .padding(.vertical, 4)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("unread-digest-card")
    }

    private func title(for category: UnreadDigestCategory) -> LocalizedStringKey {
        switch category {
        case .repliesToYou: "Replies to you"
        case .linksAndPlaces: "Shared links & places"
        case .photos: "Photos"
        case .voiceNotes: "Voice notes"
        }
    }

    private func symbol(for category: UnreadDigestCategory) -> String {
        switch category {
        case .repliesToYou: "arrowshape.turn.up.left.fill"
        case .linksAndPlaces: "link"
        case .photos: "photo"
        case .voiceNotes: "waveform"
        }
    }
}
