import SwiftUI
import VipiCore

/// Compact secondary action card shown inside `WhatsAppMessageOverlayHost` for Save/Unsave,
/// local "Remind me" presets, and "Pin as Decision".
struct MessageOverlayQuickActions: View {
    let isSaved: Bool
    let onToggleSave: (() -> Void)?
    let onRemind: ((MessageReminderPreset) -> Void)?
    var onPinDecision: (() -> Void)? = nil
    var onGrammar: (() -> Void)? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var choosingReminder = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if choosingReminder, let onRemind {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Image(systemName: "bell.badge")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.accent)
                        Text("Remind me")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                        Spacer(minLength: 4)
                        Button {
                            withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                                choosingReminder = false
                            }
                        } label: {
                            Image(systemName: "chevron.backward")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.secondary)
                                .frame(minWidth: 28, minHeight: 28)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Back to message actions")
                    }
                    .padding(.horizontal, 8)
                    .padding(.top, 4)

                    ForEach(MessageReminderPreset.allCases) { preset in
                        Button {
                            onRemind(preset)
                        } label: {
                            HStack(spacing: 8) {
                                Image(systemName: presetSymbol(preset))
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(VipiDesign.accent)
                                    .frame(width: 18)
                                Text(presetTitle(preset))
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer(minLength: 8)
                            }
                            .padding(.horizontal, 10)
                            .frame(minHeight: 40)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityIdentifier("overlay-remind-\(preset.rawValue)")
                    }
                }
                .padding(6)
                .frame(minWidth: 210)
                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                )
                .shadow(color: .black.opacity(0.14), radius: 12, y: 4)
            } else {
                VStack(alignment: .leading, spacing: 2) {
                    if let onToggleSave {
                        Button(action: onToggleSave) {
                            HStack(spacing: 8) {
                                Image(systemName: isSaved ? "bookmark.fill" : "bookmark")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(isSaved ? VipiDesign.accent : VipiDesign.ink)
                                    .frame(width: 20)
                                Text(isSaved ? "Unsave" : "Save")
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer(minLength: 8)
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 40)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityIdentifier("overlay-save-toggle")
                    }

                    if onToggleSave != nil && (onRemind != nil || onPinDecision != nil) {
                        Divider().overlay(VipiDesign.bubbleBorder)
                    }

                    if onRemind != nil {
                        Button {
                            withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                                choosingReminder = true
                            }
                        } label: {
                            HStack(spacing: 8) {
                                Image(systemName: "bell.badge")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiDesign.ink)
                                    .frame(width: 20)
                                Text("Remind me")
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer(minLength: 8)
                                Image(systemName: "chevron.forward")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityIdentifier("overlay-remind-me")
                    }

                    if onRemind != nil && onPinDecision != nil {
                        Divider().overlay(VipiDesign.bubbleBorder)
                    }

                    if let onPinDecision {
                        Button(action: onPinDecision) {
                            HStack(spacing: 8) {
                                Image(systemName: "checkmark.seal")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiDesign.highlight)
                                    .frame(width: 20)
                                Text("Pin as Decision")
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer(minLength: 8)
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 40)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityIdentifier("overlay-pin-decision")
                    }

                    if (onToggleSave != nil || onRemind != nil || onPinDecision != nil) && onGrammar != nil {
                        Divider().overlay(VipiDesign.bubbleBorder)
                    }

                    if let onGrammar {
                        Button(action: onGrammar) {
                            HStack(spacing: 8) {
                                Image(systemName: "text.magnifyingglass")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiDesign.accent)
                                    .frame(width: 20)
                                Text("Grammar")
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiDesign.ink)
                                Spacer(minLength: 8)
                            }
                            .padding(.horizontal, 12)
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityIdentifier("overlay-grammar")
                    }
                }
                .padding(6)
                .frame(minWidth: 200)
                .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                )
                .shadow(color: .black.opacity(0.14), radius: 12, y: 4)
            }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: choosingReminder)
    }

    private func presetTitle(_ preset: MessageReminderPreset) -> LocalizedStringKey {
        switch preset {
        case .inOneHour: "In 1 hour"
        case .tonight8PM: "Tonight · 8:00 PM"
        case .tomorrow9AM: "Tomorrow · 9:00 AM"
        }
    }

    private func presetSymbol(_ preset: MessageReminderPreset) -> String {
        switch preset {
        case .inOneHour: "clock"
        case .tonight8PM: "moon"
        case .tomorrow9AM: "sunrise"
        }
    }
}

extension SavedMessageRecord {
    func drawerSenderProbe() -> DrawerIndexEntry {
        DrawerIndexEntry(
            messageID: messageID, itemIndex: 0, timestampMs: messageTimestampMs, outgoing: outgoing,
            senderID: senderID, bucket: .articles, url: nil, host: nil, serviceLabel: "", subtype: nil,
            title: excerpt, snippet: nil, attachmentID: nil, attachmentKind: attachmentKind,
            durationMs: nil, width: nil, height: nil)
    }
}

/// Bookmarked messages feed shown when the "Saved" filter chip is active in `ChatMediaDrawerView`.
struct DrawerSavedMessagesList: View {
    let records: [SavedMessageRecord]
    let isSearching: Bool
    let searchQuery: String
    let senderName: (SavedMessageRecord) -> String
    let onJump: (SavedMessageRecord) -> Void
    let onUnsave: (SavedMessageRecord) -> Void

    var body: some View {
        if records.isEmpty {
            VStack(spacing: 10) {
                Image(systemName: isSearching ? "magnifyingglass" : "bookmark")
                    .font(.title2)
                    .foregroundStyle(VipiDesign.secondary)
                if isSearching {
                    Text("No saved messages match “\(searchQuery.trimmingCharacters(in: .whitespacesAndNewlines))”")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .multilineTextAlignment(.center)
                } else {
                    Text("No saved messages yet")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                    Text("Hold the corner of any message to save it privately on this device.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .multilineTextAlignment(.center)
                }
            }
            .padding(.horizontal, 24)
            .padding(.vertical, 48)
            .frame(maxWidth: .infinity)
            .accessibilityIdentifier("drawer-saved-empty")
        } else {
            ForEach(records) { record in
                DrawerSavedMessageCard(
                    record: record,
                    senderName: senderName(record),
                    onJump: { onJump(record) },
                    onUnsave: { onUnsave(record) }
                )
            }
        }
    }
}

struct DrawerSavedMessageCard: View {
    let record: SavedMessageRecord
    let senderName: String
    let onJump: () -> Void
    let onUnsave: () -> Void

    private var dateText: String {
        Date(timeIntervalSince1970: Double(record.messageTimestampMs) / 1000)
            .formatted(date: .abbreviated, time: .shortened)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "bookmark.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                    .frame(width: 32, height: 32)
                    .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 3) {
                    Text(verbatim: record.excerpt)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(3)
                        .multilineTextAlignment(.leading)

                    Text(verbatim: "\(senderName) · \(dateText)")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Button(action: onUnsave) {
                    Image(systemName: "bookmark.slash")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Remove from saved")
                .accessibilityIdentifier("drawer-unsave-\(record.messageID.uuidString.lowercased())")
            }

            HStack {
                Spacer(minLength: 0)
                DrawerJumpToChatButton(entryID: "saved-\(record.messageID.uuidString.lowercased())", action: onJump)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("drawer-saved-card-\(record.messageID.uuidString.lowercased())")
    }
}

/// Calm transient status pill confirming a local reminder or bookmark action.
struct ConversationQoLToastBanner: View {
    let message: String
    let showOpenSettings: Bool
    let onDismiss: () -> Void

    @Environment(\.openURL) private var openURL

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: showOpenSettings ? "bell.slash" : "bell.badge.fill")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.accent)
            Text(verbatim: message)
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(2)
            Spacer(minLength: 4)
            if showOpenSettings {
                Button("Settings") {
                    openNotificationSettings(using: openURL)
                    onDismiss()
                }
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.accent)
            }
            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Dismiss notice")
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(.regularMaterial, in: Capsule())
        .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
        .shadow(color: .black.opacity(0.10), radius: 6, y: 2)
        .padding(.horizontal, 18)
        .accessibilityIdentifier("conversation-qol-toast")
    }
}
