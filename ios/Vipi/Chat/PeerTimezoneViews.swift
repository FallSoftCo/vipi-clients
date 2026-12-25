import SwiftUI
import VipiCore

/// Calm quiet-hours whisper pill surfaced above the 1:1 composer when the peer is >= 2 hours away
/// and currently in local quiet hours (22:00–07:00), offering 1-tap "Send quietly".
struct QuietHoursComposerWhisper: View {
    let peerName: String
    let peerTimeZoneID: String
    let canSendNow: Bool
    let quietArmed: Bool
    let onAction: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        TimelineView(.periodic(from: .now, by: 60)) { context in
            if let snapshot = PeerLocalTimePolicy.evaluate(peerTimeZoneID: peerTimeZoneID, now: context.date),
                snapshot.isQuietHours
            {
                HStack(spacing: 8) {
                    Image(systemName: quietArmed ? "bell.slash.fill" : "moon.stars.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                        .accessibilityHidden(true)

                    Text(
                        verbatim: quietArmed
                            ? String(
                                localized: "Next message sends quietly · \(snapshot.whisperLabel(peerName: peerName))")
                            : snapshot.whisperLabel(peerName: peerName)
                    )
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .truncationMode(.tail)

                    Spacer(minLength: 4)

                    Button(action: onAction) {
                        HStack(spacing: 4) {
                            Image(systemName: "bell.slash")
                                .font(.caption2.weight(.semibold))
                            Text(quietArmed && !canSendNow ? "Quiet on" : "Send quietly")
                                .font(.caption.weight(.semibold))
                        }
                        .foregroundStyle(quietArmed ? VipiDesign.onHighlight : VipiDesign.accent)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(
                            quietArmed ? VipiDesign.accent : VipiDesign.accent.opacity(0.12),
                            in: Capsule()
                        )
                        .frame(minHeight: 32)
                        .contentShape(Capsule())
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityLabel(
                        canSendNow
                            ? String(localized: "Send message quietly")
                            : (quietArmed
                                ? String(localized: "Disable quiet send for next message")
                                : String(localized: "Arm quiet send for next message"))
                    )
                    .accessibilityIdentifier("composer-send-quietly-hint")
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(VipiDesign.surface, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .padding(.horizontal, 14)
                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier("composer-quiet-hours-whisper")
            }
        }
    }
}

/// Evolved Phase 1 Whisper Pill surfaced above the 1:1 composer when a trusted peer is in quiet
/// hours or a shared routine busy window, powered by `VipiCore`'s `EtiquetteSlotResolver`.
struct EtiquetteComposerWhisper: View {
    let peerName: String
    let peerRoutineHint: PeerRoutineHint?
    let peerTimeZoneID: String?
    let trust: EtiquetteTrustContext
    let canSendNow: Bool
    let quietArmed: Bool
    let onHoldUntil: (Int64, String?) -> Void
    let onSendQuietly: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.locale) private var locale

    var body: some View {
        TimelineView(.periodic(from: .now, by: 60)) { context in
            let nowMs = Int64((context.date.timeIntervalSince1970 * 1000).rounded())
            let eval = EtiquetteSlotResolver.evaluateWhisperPill(
                nowMs: nowMs,
                senderTz: TimeZone.current.identifier,
                peerName: peerName,
                localeIdentifier: locale.identifier,
                peerRoutineHint: peerRoutineHint,
                peerTimezoneId: peerTimeZoneID,
                trust: trust
            )
            if eval.isVisible, let label = eval.localizedClockLabel {
                let effectiveTz = peerRoutineHint?.validated()?.tz ?? peerTimeZoneID
                HStack(spacing: 8) {
                    Image(systemName: quietArmed ? "bell.slash.fill" : "moon.stars.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                        .accessibilityHidden(true)

                    Text(
                        verbatim: quietArmed
                            ? String(localized: "Next message sends quietly · \(label)")
                            : label
                    )
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .truncationMode(.tail)

                    Spacer(minLength: 4)

                    if let holdUntil = eval.holdUntilMs, canSendNow {
                        let holdClock = EtiquetteTimeCopy.formattedTime(ms: holdUntil, timeZoneID: effectiveTz)
                        Button {
                            onHoldUntil(holdUntil, effectiveTz)
                        } label: {
                            Text("Hold until \(holdClock)")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiDesign.accent)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(VipiDesign.accent.opacity(0.12), in: Capsule())
                                .frame(minHeight: 32)
                                .contentShape(Capsule())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityIdentifier("composer-hold-until-hint")
                    }

                    Button(action: onSendQuietly) {
                        HStack(spacing: 4) {
                            Image(systemName: "bell.slash")
                                .font(.caption2.weight(.semibold))
                            Text(quietArmed && !canSendNow ? "Quiet on" : "Send quietly")
                                .font(.caption.weight(.semibold))
                        }
                        .foregroundStyle(quietArmed ? VipiDesign.onHighlight : VipiDesign.accent)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(
                            quietArmed ? VipiDesign.accent : VipiDesign.accent.opacity(0.12),
                            in: Capsule()
                        )
                        .frame(minHeight: 32)
                        .contentShape(Capsule())
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityLabel(
                        canSendNow
                            ? String(localized: "Send message quietly")
                            : (quietArmed
                                ? String(localized: "Disable quiet send for next message")
                                : String(localized: "Arm quiet send for next message"))
                    )
                    .accessibilityIdentifier("composer-send-quietly-hint")
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(VipiDesign.surface, in: Capsule())
                .overlay(Capsule().strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75))
                .padding(.horizontal, 14)
                .transition(reduceMotion ? .opacity : .move(edge: .bottom).combined(with: .opacity))
                .accessibilityElement(children: .contain)
                .accessibilityIdentifier("composer-quiet-hours-whisper")
            }
        }
    }
}

/// Quiet local-clock card rendered inside `LanguageBridgeSheet` when peer is >= 2 hours away.
struct LanguageBridgeLocalTimeCard: View {
    let peerName: String
    let peerTimeZoneID: String

    var body: some View {
        TimelineView(.periodic(from: .now, by: 60)) { context in
            if let snapshot = PeerLocalTimePolicy.evaluate(peerTimeZoneID: peerTimeZoneID, now: context.date) {
                HStack(spacing: 12) {
                    Image(systemName: snapshot.isQuietHours ? "moon.stars.fill" : "clock")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                        .frame(width: 36, height: 36)
                        .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(verbatim: snapshot.whisperLabel(peerName: peerName))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                        Text(
                            verbatim: snapshot.isQuietHours
                                ? String(
                                    localized:
                                        "\(snapshot.relativeOffsetLabel) · Quiet hours — hold Send to send quietly")
                                : String(localized: "\(snapshot.relativeOffsetLabel) from your local time")
                        )
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                        .fixedSize(horizontal: false, vertical: true)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .padding(14)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                )
                .accessibilityElement(children: .combine)
                .accessibilityIdentifier("language-bridge-local-time")
            }
        }
    }
}

/// Privacy Settings toggle controlling E2EE local timezone sharing (default ON).
struct ShareLocalTimeToggle: View {
    let vault: MessageVault
    @Binding var isOn: Bool
    let identifier: String
    var onChanged: (() -> Void)? = nil

    var body: some View {
        Toggle(
            "Share local time",
            isOn: Binding(
                get: { isOn },
                set: { value in
                    do {
                        try PeerTimezoneStore.setSharing(in: vault, enabled: value)
                        isOn = value
                        onChanged?()
                    } catch {
                        isOn = PeerTimezoneStore.isSharingEnabled(in: vault)
                    }
                }
            )
        )
        .accessibilityIdentifier(identifier)
        Text(
            "Encrypted end-to-end. Friends in another time zone can see your local clock so they know when to send quietly. Vipi’s servers can’t see your time zone."
        )
        .font(.footnote)
        .foregroundStyle(VipiDesign.secondary)
    }
}
