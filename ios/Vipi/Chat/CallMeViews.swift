import SwiftUI
import VipiCore

/// Compact missed-call-style indicator badge shown on `HomeConversationRow` when an active,
/// non-expired, trusted `"Call Me"` ping exists for this peer.
struct CallMeInboxBadge: View {
    let vault: MessageVault?
    let peer: UUID
    let revision: Int

    private var activeRecord: CallMeActiveRecord? {
        _ = revision
        guard let vault else { return nil }
        return CallMeStore.activePing(in: vault, peer: peer)
    }

    var body: some View {
        if let record = activeRecord {
            HStack(spacing: 4) {
                Image(systemName: record.outgoing ? "phone.arrow.up.right" : "phone.arrow.down.left")
                    .font(.system(size: 10, weight: .semibold))
                Text(record.inboxBadgeText)
                    .font(.caption2.weight(.semibold))
                    .lineLimit(1)
            }
            .foregroundStyle(record.payload.urgency == .urgent ? VipiDesign.onHighlight : VipiDesign.highlight)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(
                record.payload.urgency == .urgent ? VipiDesign.highlight : VipiDesign.highlight.opacity(0.14),
                in: Capsule()
            )
            .accessibilityIdentifier("inbox-callme-badge-" + peer.uuidString.lowercased())
        }
    }
}

/// Calm dismissible sticky top banner rendered inside a 1:1 chat when an active `"Call Me"` ping
/// is live. Auto-clears on expiry, resolution, cancel, or call connection.
struct CallMeStickyBanner: View {
    let record: CallMeActiveRecord
    let peerName: String
    let onCallBack: () -> Void
    let onSnooze30m: () -> Void
    let onCantToday: () -> Void
    let onCancel: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: record.outgoing ? "phone.arrow.up.right.fill" : "phone.arrow.down.left.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(record.payload.urgency == .urgent ? VipiDesign.onHighlight : VipiDesign.highlight)
                    .frame(width: 32, height: 32)
                    .background(
                        record.payload.urgency == .urgent ? VipiDesign.highlight : VipiDesign.highlight.opacity(0.14),
                        in: Circle()
                    )
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text(headerLine)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .fixedSize(horizontal: false, vertical: true)
                    HStack(spacing: 6) {
                        Text(record.payload.localizedWindowSummary)
                        Text("·")
                        Text(record.payload.urgency.localizedTitle)
                    }
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)

                    if let topic = record.payload.topic, !topic.isEmpty {
                        Text(topic)
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(2)
                            .padding(.top, 2)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }

            if record.outgoing {
                HStack(spacing: 8) {
                    Button {
                        onCancel()
                    } label: {
                        Label("Never mind, sorted", systemImage: "xmark.circle")
                            .font(.footnote.weight(.semibold))
                            .lineLimit(1)
                            .frame(minHeight: 44)
                            .padding(.horizontal, 14)
                            .foregroundStyle(VipiDesign.highlight)
                            .background(VipiDesign.highlight.opacity(0.12), in: Capsule())
                            .overlay(Capsule().strokeBorder(VipiDesign.highlight.opacity(0.28), lineWidth: 0.75))
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("callme-banner-cancel")
                }
            } else {
                VStack(spacing: 8) {
                    Button {
                        onCallBack()
                    } label: {
                        Label("Call back", systemImage: "phone.fill")
                            .font(.subheadline.weight(.semibold))
                            .lineLimit(1)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .foregroundStyle(VipiDesign.onHighlight)
                            .background(VipiDesign.highlight, in: Capsule())
                            .contentShape(Capsule())
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("callme-banner-callback")

                    HStack(spacing: 8) {
                        Button {
                            onSnooze30m()
                        } label: {
                            Text("Snooze 30m")
                                .font(.footnote.weight(.medium))
                                .lineLimit(1)
                                .minimumScaleFactor(0.9)
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .foregroundStyle(VipiDesign.ink)
                                .background(VipiDesign.subdued, in: Capsule())
                                .contentShape(Capsule())
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("callme-banner-snooze")

                        Button {
                            onCantToday()
                        } label: {
                            Text("Can’t today")
                                .font(.footnote.weight(.medium))
                                .lineLimit(1)
                                .minimumScaleFactor(0.9)
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .foregroundStyle(VipiDesign.ink)
                                .background(VipiDesign.subdued, in: Capsule())
                                .contentShape(Capsule())
                        }
                        .buttonStyle(.plain)
                        .accessibilityIdentifier("callme-banner-ack")
                    }
                }
            }
        }
        .padding(12)
        .frame(maxWidth: VipiDesign.conversationWidth, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.highlight.opacity(0.28), lineWidth: 1)
        )
        .padding(.horizontal, 14)
        .padding(.vertical, 6)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("callme-sticky-banner")
    }

    private var headerLine: String {
        if record.outgoing {
            return String(localized: "Asked \(peerName) for a call back")
        }
        return String(localized: "\(peerName) asked for a call back")
    }
}

/// Calm sheet picker triggered from 1:1 `⋯` options menu (`"Ask for a call back"`).
struct CallMeComposerSheet: View {
    let peerName: String
    let urgentAllowed: Bool
    let onSend: (CallMeUrgency, CallMeTimingPreset, String?) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var urgency: CallMeUrgency = .casual
    @State private var preset: CallMeTimingPreset = .whenFree
    @State private var topic = ""

    private var topicRemaining: Int {
        max(0, CallMePayload.maxTopicLength - topic.count)
    }

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    ForEach(CallMeUrgency.allCases, id: \.self) { level in
                        let disabled = level == .urgent && !urgentAllowed
                        Button {
                            guard !disabled else { return }
                            urgency = level
                        } label: {
                            HStack(spacing: 12) {
                                Image(systemName: urgency == level ? "checkmark.circle.fill" : "circle")
                                    .foregroundStyle(urgency == level ? VipiDesign.highlight : VipiDesign.secondary)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(level.localizedTitle)
                                        .font(.body.weight(.medium))
                                        .foregroundStyle(disabled ? VipiDesign.secondary : VipiDesign.ink)
                                    Text(
                                        disabled
                                            ? String(localized: "Urgent pings are limited to once every 30 minutes")
                                            : level.localizedSubtitle
                                    )
                                    .font(.caption)
                                    .foregroundStyle(VipiDesign.secondary)
                                }
                                Spacer(minLength: 0)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                        .disabled(disabled)
                        .accessibilityIdentifier("callme-urgency-" + level.rawValue)
                    }
                } header: {
                    Text("Urgency")
                } footer: {
                    Text("Casual pings arrive silently without buzzing \(peerName)’s phone.")
                }

                Section("Timing") {
                    Picker("When to call", selection: $preset) {
                        ForEach(CallMeTimingPreset.allCases) { option in
                            Text(option.localizedTitle).tag(option)
                        }
                    }
                    .pickerStyle(.inline)
                    .labelsHidden()
                    .accessibilityIdentifier("callme-timing-picker")
                }

                Section {
                    TextField("Optional topic (e.g. Quick question about dinner)", text: $topic)
                        .onChange(of: topic) { _, newValue in
                            if newValue.count > CallMePayload.maxTopicLength {
                                topic = String(newValue.prefix(CallMePayload.maxTopicLength))
                            }
                        }
                        .accessibilityIdentifier("callme-topic-field")
                } header: {
                    Text("Topic (optional)")
                } footer: {
                    if !topic.isEmpty {
                        Text("\(topicRemaining) characters left")
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(VipiDesign.canvas)
            .navigationTitle("Ask for a call back")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Send") {
                        onSend(urgency, preset, topic.isEmpty ? nil : topic)
                        dismiss()
                    }
                    .fontWeight(.semibold)
                    .accessibilityIdentifier("callme-send-button")
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// Whisper-quiet inline card rendered inside the 1:1 timeline for `"Call Me"` request messages.
struct CallMeTimelinePill: View {
    let payload: CallMePayload
    let outgoing: Bool
    let isActive: Bool

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: isActive ? "phone.arrow.up.right.fill" : "phone.badge.checkmark")
                .font(.footnote.weight(.semibold))
                .foregroundStyle(isActive ? VipiDesign.highlight : VipiDesign.messageSecondary(outgoing))
            VStack(alignment: .leading, spacing: 2) {
                Text(
                    isActive
                        ? String(localized: "Call back request · \(payload.urgency.title)")
                        : String(localized: "Call back request · Cleared")
                )
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.messageInk(outgoing))
                HStack(spacing: 4) {
                    Text(payload.windowSummary)
                    if let topic = payload.topic, !topic.isEmpty {
                        Text("·")
                        Text(topic).lineLimit(1)
                    }
                }
                .font(.caption2)
                .foregroundStyle(VipiDesign.messageSecondary(outgoing))
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(
            VipiDesign.surface.opacity(outgoing ? 0.35 : 0.7),
            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
        )
        .accessibilityIdentifier("callme-timeline-pill-" + payload.id)
    }
}
