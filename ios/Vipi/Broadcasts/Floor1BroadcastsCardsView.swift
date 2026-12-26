import SwiftUI
import VipiCore

/// Composer tab modes inside Floor `+1` Broadcasts.
public enum BroadcastComposerTab: String, CaseIterable, Sendable {
    case statusNote
    case voicePostcard
    case dailyRitual
}

private func formatRemainingExpiry(expiresAtMs: Int64, nowMs: Int64) -> String {
    let remainingMs = max(60_000, expiresAtMs - nowMs)
    let hours = remainingMs / 3_600_000
    if hours >= 1 {
        return String(format: String(localized: "%1$lldh left"), hours)
    }
    let minutes = max(1, remainingMs / 60_000)
    return String(format: String(localized: "%1$lldm left"), minutes)
}

/// Minimal postcard header: friend monogram, name, and plain quiet expiry text (zero eyebrows, zero pills).
private struct BroadcastPostcardHeaderView: View {
    let record: DecryptedBroadcastRecord
    let nowMs: Int64

    var body: some View {
        let slot = abs(record.authenticatedSenderId.hashValue) % 4
        HStack(spacing: 10) {
            Circle()
                .fill(VipiPalette.avatar(slot))
                .frame(width: 34, height: 34)
                .overlay(
                    Text(String(record.senderDisplayName.prefix(1)).uppercased())
                        .font(.footnote.weight(.bold))
                        .foregroundStyle(VipiPalette.color(.ink))
                )
            Text(record.senderDisplayName)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.ink))
                .lineLimit(1)
            Spacer()
            Text(formatRemainingExpiry(expiresAtMs: record.envelope.expiresAtMs, nowMs: nowMs))
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.secondary))
        }
    }
}

/// Single hairline private 1:1 reply footer directly on the postcard (zero inner boxes, zero pill soup).
private struct BroadcastPrivateDmReplyLineView: View {
    let broadcastId: String
    let isSelfCard: Bool
    let onSendPrivateReply: (String, String) -> Void

    @State private var draft: String = ""

    var body: some View {
        if !isSelfCard {
            VStack(spacing: 12) {
                Rectangle()
                    .fill(VipiPalette.color(.separator))
                    .frame(height: 1)

                HStack(spacing: 10) {
                    TextField(String(localized: "Reply privately in 1:1 chat…"), text: $draft)
                        .font(.subheadline)
                        .foregroundStyle(VipiPalette.color(.ink))

                    let clean = BroadcastGraphemes.sanitizeSingleLine(draft)
                    Button {
                        let textToSend = clean.isEmpty ? String(localized: "Thinking of you") : clean
                        onSendPrivateReply(broadcastId, textToSend)
                        draft = ""
                    } label: {
                        Text(String(localized: "Reply 1:1"))
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.action))
                            .frame(minWidth: 44, minHeight: 44, alignment: .trailing)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(VipiPressStyle())
                }
            }
        }
    }
}

/// Single-layer 24h Circle Moment postcard.
struct CircleMomentEditorialCardView: View {
    let record: DecryptedBroadcastRecord
    let moment: CircleMomentPayload
    let selfUserId: String
    let nowMs: Int64
    let onSendPrivateReply: (String, String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            BroadcastPostcardHeaderView(record: record, nowMs: nowMs)

            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .fill(
                    LinearGradient(
                        colors: [
                            VipiPalette.color(.outgoing).opacity(0.42),
                            VipiPalette.color(.practiceFill).opacity(0.32),
                            VipiPalette.color(.incoming)
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                .frame(height: 236)

            if let caption = moment.caption, !caption.isEmpty {
                Text(caption)
                    .font(.body)
                    .foregroundStyle(VipiPalette.color(.ink))
            }

            BroadcastPrivateDmReplyLineView(
                broadcastId: record.envelope.broadcastId,
                isSelfCard: record.authenticatedSenderId == selfUserId,
                onSendPrivateReply: onSendPrivateReply
            )
        }
        .padding(24)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(VipiPalette.color(.surface)))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(VipiPalette.color(.incomingEdge), lineWidth: 1)
        )
    }
}

/// Single-layer Voice Postcard (`<= 60s`) directly on warm card stock (zero nested waveform box).
struct VoicePostcardEditorialCardView: View {
    let record: DecryptedBroadcastRecord
    let postcard: VoicePostcardPayload
    let isPlaying: Bool
    let selfUserId: String
    let nowMs: Int64
    let onTogglePlayback: (String) -> Void
    let onSendPrivateReply: (String, String) -> Void

    var body: some View {
        let durationSec = max(1, (postcard.durationMs + 500) / 1_000)
        VStack(alignment: .leading, spacing: 18) {
            BroadcastPostcardHeaderView(record: record, nowMs: nowMs)

            HStack(spacing: 14) {
                Button {
                    onTogglePlayback(record.envelope.broadcastId)
                } label: {
                    Circle()
                        .fill(VipiPalette.color(.action))
                        .frame(width: 44, height: 44)
                        .overlay(
                            Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                                .foregroundStyle(VipiPalette.color(.onAction))
                        )
                }
                .accessibilityLabel(
                    isPlaying ? String(localized: "Pause postcard") : String(localized: "Play postcard")
                )
                .buttonStyle(VipiPressStyle())

                VoiceWaveformCanvasView(
                    samples: postcard.waveformSamples,
                    activeFraction: isPlaying ? 0.55 : 0
                )
                .frame(height: 40)

                Text("\(durationSec)s")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }
            .padding(.vertical, 6)

            if let transcript = postcard.transcriptHint, !transcript.isEmpty {
                Text(transcript)
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }

            BroadcastPrivateDmReplyLineView(
                broadcastId: record.envelope.broadcastId,
                isSelfCard: record.authenticatedSenderId == selfUserId,
                onSendPrivateReply: onSendPrivateReply
            )
        }
        .padding(24)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(VipiPalette.color(.surface)))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(VipiPalette.color(.incomingEdge), lineWidth: 1)
        )
    }
}

struct VoiceWaveformCanvasView: View {
    let samples: [Int]
    let activeFraction: Double

    var body: some View {
        Canvas { context, size in
            guard !samples.isEmpty else { return }
            let count = min(samples.count, BroadcastsPolicy.maxVoiceWaveformSamples)
            let step = size.width / CGFloat(count)
            let barW = max(2.5, step * 0.56)
            for idx in 0..<count {
                let norm = CGFloat(min(max(samples[idx], 8), 100)) / 100.0
                let barH = max(4, size.height * norm)
                let filled = (Double(idx) / Double(count)) <= activeFraction
                let rect = CGRect(x: CGFloat(idx) * step, y: (size.height - barH) * 0.5, width: barW, height: barH)
                context.fill(
                    Path(roundedRect: rect, cornerRadius: barW * 0.5),
                    with: .color(filled ? VipiPalette.color(.action) : VipiPalette.color(.outline).opacity(0.6))
                )
            }
        }
    }
}

/// Single-layer 60-character Status Note postcard (typography sits directly on the card stock).
struct StatusNoteEditorialCardView: View {
    let record: DecryptedBroadcastRecord
    let statusNote: StatusNotePayload
    let selfUserId: String
    let nowMs: Int64
    let onSendPrivateReply: (String, String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 20) {
            BroadcastPostcardHeaderView(record: record, nowMs: nowMs)

            VStack(alignment: .leading, spacing: 10) {
                if let emoji = statusNote.moodEmoji, !emoji.isEmpty {
                    Text(emoji).font(.title2)
                }
                Text(statusNote.text)
                    .font(.title2)
                    .foregroundStyle(VipiPalette.color(.ink))
            }
            .padding(.vertical, 8)

            BroadcastPrivateDmReplyLineView(
                broadcastId: record.envelope.broadcastId,
                isSelfCard: record.authenticatedSenderId == selfUserId,
                onSendPrivateReply: onSendPrivateReply
            )
        }
        .padding(24)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(VipiPalette.color(.surface)))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(VipiPalette.color(.incomingEdge), lineWidth: 1)
        )
    }
}

/// Single-layer Sunday Digest postcard (date, summary prose, and inline friend names).
struct SundayDigestEditorialCardView: View {
    let digest: SundayDigestPayload

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(String(format: String(localized: "Week of %1$@"), digest.weekStartIsoDate))
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.secondary))

            Text(digest.summaryLine)
                .font(.title3)
                .foregroundStyle(VipiPalette.color(.ink))

            if !digest.friendDisplayNames.isEmpty {
                Rectangle()
                    .fill(VipiPalette.color(.separator))
                    .frame(height: 1)

                Text(digest.friendDisplayNames.joined(separator: " · "))
                    .font(.footnote)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }
        }
        .padding(24)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(VipiPalette.color(.surface)))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(VipiPalette.color(.incomingEdge), lineWidth: 1)
        )
    }
}

struct BroadcastComposerCardView: View {
    let activeRitualWindow: ActiveRitualWindow
    let onPublishStatusNote: (String, String?) -> Void
    let onPublishVoicePostcard: (Int64, [Int]) -> Void
    let onPublishRitual: (GreetingRitualKind, String, String?) -> Void
    let onDismiss: () -> Void

    @State private var selectedTab: BroadcastComposerTab = .statusNote
    @State private var noteDraft: String = ""
    @State private var selectedEmoji: String?
    @State private var isRecordingVoice: Bool = false
    @State private var recordedVoiceSeconds: Int64 = 0
    @State private var selectedSceneId: String = "sunrise_bloom"
    @State private var ritualNote: String = ""

    private let previewWaveform = [22, 46, 68, 54, 82, 74, 38, 62, 88, 64, 42, 76, 58, 35, 66, 48]

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                tabLink(.statusNote, label: String(localized: "Status Note"))
                tabLink(.voicePostcard, label: String(localized: "Voice Postcard"))
                tabLink(
                    .dailyRitual,
                    label: activeRitualWindow.matchingKind == .goodnight
                        ? String(localized: "Send Goodnight")
                        : String(localized: "Send Good Morning")
                )
                Spacer()
                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.secondary))
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
            }

            Rectangle()
                .fill(VipiPalette.color(.separator))
                .frame(height: 1)

            switch selectedTab {
            case .statusNote:
                statusComposerBody
            case .voicePostcard:
                voiceComposerBody
            case .dailyRitual:
                ritualComposerBody
            }
        }
        .padding(20)
        .background(RoundedRectangle(cornerRadius: 24, style: .continuous).fill(VipiPalette.color(.surface)))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(VipiPalette.color(.incomingEdge), lineWidth: 1)
        )
    }

    private func tabLink(_ tab: BroadcastComposerTab, label: String) -> some View {
        let active = selectedTab == tab
        return Button {
            selectedTab = tab
        } label: {
            Text(label)
                .font(.footnote.weight(active ? .semibold : .regular))
                .foregroundStyle(active ? VipiPalette.color(.action) : VipiPalette.color(.secondary))
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
    }

    private var statusComposerBody: some View {
        let count = BroadcastGraphemes.count(noteDraft)
        let isValid: Bool = {
            if case .ok = BroadcastsInnerCodec.validateStatusNote(noteDraft, moodEmoji: selectedEmoji) {
                return true
            }
            return false
        }()

        return VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 6) {
                ForEach(["🍵", "🌿", "☕", "🌙", "📖"], id: \.self) { emoji in
                    Button {
                        selectedEmoji = selectedEmoji == emoji ? nil : emoji
                    } label: {
                        Text(emoji)
                            .opacity(selectedEmoji == nil || selectedEmoji == emoji ? 1.0 : 0.45)
                            .frame(width: 44, height: 44)
                            .contentShape(Rectangle())
                    }
                }
            }

            TextField(String(localized: "Write a calm 24-hour note (up to 60 characters)…"), text: $noteDraft)
                .onChange(of: noteDraft) { _, raw in
                    let truncated = BroadcastsInnerCodec.truncateStatusNote(raw)
                    if truncated != raw { noteDraft = truncated }
                }
                .font(.body)

            HStack {
                Text("\(count) / \(BroadcastsPolicy.maxStatusNoteGraphemes)")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))

                Spacer()

                Button {
                    onPublishStatusNote(noteDraft, selectedEmoji)
                    noteDraft = ""
                } label: {
                    Text(String(localized: "Share 24h Note"))
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(
                            isValid ? VipiPalette.color(.action) : VipiPalette.color(.secondary)
                        )
                        .frame(minWidth: 44, minHeight: 44, alignment: .trailing)
                        .contentShape(Rectangle())
                }
                .disabled(!isValid)
                .buttonStyle(VipiPressStyle())
            }
        }
    }

    private var voiceComposerBody: some View {
        let ready = !isRecordingVoice && (1...60).contains(recordedVoiceSeconds)
        return VStack(spacing: 12) {
            VoiceWaveformCanvasView(
                samples: previewWaveform,
                activeFraction: (isRecordingVoice || recordedVoiceSeconds > 0) ? 1.0 : 0.0
            )
            .frame(height: 38)

            HStack {
                Button {
                    if !isRecordingVoice {
                        isRecordingVoice = true
                        recordedVoiceSeconds = 12
                    } else {
                        isRecordingVoice = false
                    }
                } label: {
                    Text(
                        isRecordingVoice
                            ? String(localized: "Finish recording")
                            : String(localized: "Record up to 60s")
                    )
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(VipiPalette.color(.ink))
                    .frame(minWidth: 44, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }

                Spacer()

                Button {
                    onPublishVoicePostcard(recordedVoiceSeconds * 1_000, previewWaveform)
                    recordedVoiceSeconds = 0
                } label: {
                    Text(String(localized: "Share Voice Postcard"))
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(ready ? VipiPalette.color(.action) : VipiPalette.color(.secondary))
                        .frame(minWidth: 44, minHeight: 44, alignment: .trailing)
                        .contentShape(Rectangle())
                }
                .disabled(!ready)
            }
        }
    }

    private var ritualComposerBody: some View {
        let kind = activeRitualWindow.matchingKind ?? .morning
        let scenes = DailyRitualProceduralCatalog.scenes(for: kind)
        return VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 12) {
                ForEach(scenes) { scene in
                    let active = scene.sceneId == selectedSceneId
                    Button {
                        selectedSceneId = scene.sceneId
                    } label: {
                        Text(scene.localizedTitle)
                            .font(.caption.weight(active ? .semibold : .regular))
                            .foregroundStyle(active ? VipiPalette.color(.action) : VipiPalette.color(.secondary))
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                }
            }

            DailyRitualCanvasView(
                spec: DailyRitualProceduralCatalog.resolve(sceneId: selectedSceneId, fallbackKind: kind)
            )
            .frame(height: 112)

            HStack {
                TextField(String(localized: "Write a calm 24-hour note (up to 60 characters)…"), text: $ritualNote)
                    .font(.footnote)

                Button {
                    let clean = ritualNote.trimmingCharacters(in: .whitespacesAndNewlines)
                    onPublishRitual(kind, selectedSceneId, clean.isEmpty ? nil : clean)
                    ritualNote = ""
                } label: {
                    Text(
                        kind == .morning
                            ? String(localized: "Send Good Morning")
                            : String(localized: "Send Goodnight")
                    )
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .frame(minWidth: 44, minHeight: 44, alignment: .trailing)
                    .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle())
            }
        }
    }
}
