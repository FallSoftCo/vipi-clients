import SwiftUI
import UIKit
import VipiCore

/// First-class phone call controls hosted directly inside `FriendConversationView`:
/// generous 64pt Mute, Speaker/Audio Route, and crimson End Call buttons (zero `"Chat"` button!).
/// Collapses smoothly into a compact 44pt strip whenever the keyboard or composer is active.
struct InChatCallDockView: View {
    let controller: VoiceCallController
    let call: ActiveVoiceCall
    let isCompactForKeyboard: Bool
    @State private var holdingClipButton = false

    var body: some View {
        VStack(spacing: isCompactForKeyboard ? 6 : 10) {
            if !isCompactForKeyboard {
                healthAndErrorStack
            }
            if !isCompactForKeyboard && call.state == .instantClips {
                instantClipsPanel
            }
            if isCompactForKeyboard {
                compactControlsRow
            } else {
                primaryControlsRow
                secondaryUtilityRow
            }
        }
        .padding(.horizontal, isCompactForKeyboard ? 10 : 14)
        .padding(.vertical, isCompactForKeyboard ? 0 : 12)
        .frame(maxWidth: .infinity, minHeight: isCompactForKeyboard ? InChatCallPolicy.compactButtonDiameter : nil)
        .background(
            .ultraThinMaterial,
            in: RoundedRectangle(cornerRadius: isCompactForKeyboard ? 22 : 24, style: .continuous)
        )
        .background(
            VipiDesign.surface.opacity(0.92),
            in: RoundedRectangle(cornerRadius: isCompactForKeyboard ? 22 : 24, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: isCompactForKeyboard ? 22 : 24, style: .continuous)
                .strokeBorder(VipiDesign.outline.opacity(0.65), lineWidth: 0.8)
        )
        .shadow(color: Color.black.opacity(0.08), radius: 10, y: -2)
        .padding(.horizontal, 12)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("in-chat-call-dock")
    }

    private var primaryControlsRow: some View {
        HStack(spacing: 28) {
            primaryCallButton(
                label: call.isMuted ? String(localized: "Unmute") : String(localized: "Mute"),
                symbol: call.isMuted ? "mic.slash.fill" : "mic.fill",
                background: call.isMuted ? VipiDesign.highlight : VipiDesign.subdued,
                foreground: call.isMuted ? VipiDesign.onHighlight : VipiDesign.ink,
                id: "call-mute-button"
            ) {
                controller.toggleMute()
            }

            primaryCallButton(
                label: call.audioRoute.displayName,
                symbol: call.audioRoute.symbolName,
                background: call.isSpeakerOn ? VipiDesign.highlight : VipiDesign.subdued,
                foreground: call.isSpeakerOn ? VipiDesign.onHighlight : VipiDesign.ink,
                id: "call-speaker-button"
            ) {
                controller.toggleSpeaker()
            }

            primaryCallButton(
                label: String(localized: "End"),
                symbol: "phone.down.fill",
                background: VipiDesign.callEndBackground,
                foreground: .white,
                id: "call-end-button"
            ) {
                controller.endActiveCall(reason: .completed)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private var secondaryUtilityRow: some View {
        HStack(spacing: 12) {
            Button {
                VipiHaptics.selectionChanged()
                if call.state == .instantClips {
                    controller.resumeLiveCallFromClips()
                } else {
                    controller.switchToInstantClips()
                }
            } label: {
                HStack(spacing: 5) {
                    Image(systemName: call.state == .instantClips ? "phone.connection.fill" : "waveform.circle.fill")
                        .font(.caption.weight(.semibold))
                    Text(call.state == .instantClips ? "Live call" : "Instant Clips")
                        .font(.caption.weight(.semibold))
                }
                .foregroundStyle(call.state == .instantClips ? VipiDesign.onHighlight : VipiDesign.secondary)
                .padding(.horizontal, 12)
                .frame(minHeight: 36)
                .background(
                    call.state == .instantClips ? VipiDesign.highlight : VipiDesign.subdued.opacity(0.7),
                    in: Capsule()
                )
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("call-clips-toggle-button")

            HStack(spacing: 4) {
                CallAudioRoutePicker(tintColor: UIColor(VipiDesign.ink))
                    .frame(width: 28, height: 28)
                Text("Audio route")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
            }
            .padding(.horizontal, 10)
            .frame(minHeight: 36)
            .background(VipiDesign.subdued.opacity(0.7), in: Capsule())
            .accessibilityLabel(String(localized: "Choose audio route"))
            .accessibilityIdentifier("call-audio-route-picker")
        }
    }

    private var compactControlsRow: some View {
        HStack(spacing: 10) {
            Circle()
                .fill(VipiDesign.highlight)
                .frame(width: 8, height: 8)
                .accessibilityHidden(true)

            Text(verbatim: call.peerName)
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(1)

            Spacer(minLength: 4)

            compactCircleButton(
                label: call.isMuted ? String(localized: "Unmute") : String(localized: "Mute"),
                symbol: call.isMuted ? "mic.slash.fill" : "mic.fill",
                background: call.isMuted ? VipiDesign.highlight : VipiDesign.subdued,
                foreground: call.isMuted ? VipiDesign.onHighlight : VipiDesign.ink,
                id: "call-mute-button"
            ) {
                controller.toggleMute()
            }

            compactCircleButton(
                label: call.audioRoute.displayName,
                symbol: call.audioRoute.symbolName,
                background: call.isSpeakerOn ? VipiDesign.highlight : VipiDesign.subdued,
                foreground: call.isSpeakerOn ? VipiDesign.onHighlight : VipiDesign.ink,
                id: "call-speaker-button"
            ) {
                controller.toggleSpeaker()
            }

            compactCircleButton(
                label: String(localized: "End"),
                symbol: "phone.down.fill",
                background: VipiDesign.callEndBackground,
                foreground: .white,
                id: "call-end-button"
            ) {
                controller.endActiveCall(reason: .completed)
            }
        }
    }

    private func primaryCallButton(
        label: String,
        symbol: String,
        background: Color,
        foreground: Color,
        id: String,
        action: @escaping () -> Void
    ) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            VStack(spacing: 5) {
                Image(systemName: symbol)
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(foreground)
                    .frame(
                        width: InChatCallPolicy.primaryButtonDiameter,
                        height: InChatCallPolicy.primaryButtonDiameter
                    )
                    .background(background, in: Circle())
                    .overlay(Circle().strokeBorder(VipiDesign.outline.opacity(0.35), lineWidth: 0.7))
                Text(verbatim: label)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
            }
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(label)
        .accessibilityIdentifier(id)
    }

    private func compactCircleButton(
        label: String,
        symbol: String,
        background: Color,
        foreground: Color,
        id: String,
        action: @escaping () -> Void
    ) -> some View {
        Button {
            VipiHaptics.selectionChanged()
            action()
        } label: {
            Image(systemName: symbol)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(foreground)
                .frame(
                    width: InChatCallPolicy.compactButtonCircleDiameter,
                    height: InChatCallPolicy.compactButtonCircleDiameter
                )
                .background(background, in: Circle())
                .padding(.vertical, 3)
                .frame(
                    width: InChatCallPolicy.compactButtonDiameter,
                    height: InChatCallPolicy.compactButtonDiameter
                )
                .contentShape(Circle())
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(label)
        .accessibilityIdentifier(id)
    }

    @ViewBuilder
    private var healthAndErrorStack: some View {
        VStack(spacing: 6) {
            healthStatusSurface

            if let error = controller.lastError, !error.isEmpty {
                HStack(spacing: 8) {
                    Text(error)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(VipiDesign.destructiveText)
                        .multilineTextAlignment(.leading)
                    Spacer(minLength: 0)
                    if controller.lastErrorIsMicDenied,
                        let url = URL(string: UIApplication.openSettingsURLString)
                    {
                        Link("Settings", destination: url)
                            .font(.caption.weight(.semibold))
                    }
                    Button {
                        controller.clearLastError()
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.secondary)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(String(localized: "Dismiss"))
                    .accessibilityIdentifier("call-error-dismiss")
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 6)
                .background(
                    VipiDesign.subdued.opacity(0.65),
                    in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                )
                .accessibilityIdentifier("call-error-banner")
            }
        }
    }

    @ViewBuilder
    private var healthStatusSurface: some View {
        if call.state == .instantClips {
            if call.canResumeLiveFromClips {
                actionHealthPill(
                    symbol: "waveform.badge.checkmark",
                    message: String(localized: "Signal is back"),
                    actionTitle: String(localized: "Resume live call"),
                    actionID: "call-resume-live"
                ) {
                    controller.resumeLiveCallFromClips()
                }
            }
        } else {
            switch call.healthState {
            case .micRouteFault:
                actionHealthPill(
                    symbol: "mic.slash.circle.fill",
                    message: String(localized: "No sound from \(call.audioRoute.displayName) mic"),
                    actionTitle: String(localized: "Use Phone Mic"),
                    actionID: "call-use-phone-mic"
                ) {
                    controller.switchToPhoneMic()
                }
            case .handoffReconnecting:
                calmInfoPill(
                    symbol: "arrow.triangle.2.circlepath",
                    text: String(localized: "Switching network · reconnecting…"),
                    id: "call-health-handoff"
                )
            case .uplinkDegraded:
                calmInfoPill(
                    symbol: "waveform.badge.exclamationmark",
                    text: String(localized: "\(call.peerName) can’t hear you right now"),
                    id: "call-health-uplink"
                )
            case .downlinkDegraded:
                calmInfoPill(
                    symbol: "antenna.radiowaves.left.and.right.slash",
                    text: String(localized: "Waiting on \(call.peerName)’s audio"),
                    id: "call-health-downlink"
                )
            case .offerInstantClips:
                actionHealthPill(
                    symbol: "waveform.circle.fill",
                    message: String(localized: "Spotty signal — switch to Instant Clips?"),
                    actionTitle: String(localized: "Instant Clips"),
                    actionID: "call-switch-instant-clips"
                ) {
                    controller.switchToInstantClips()
                }
            case .recovered:
                calmInfoPill(
                    symbol: "checkmark.circle.fill",
                    text: String(localized: "Back online"),
                    id: "call-health-recovered"
                )
            case .calm:
                if call.showBackOnlineWhisper {
                    calmInfoPill(
                        symbol: "checkmark.circle.fill",
                        text: String(localized: "Back online"),
                        id: "call-health-recovered"
                    )
                } else if call.tier1WeakSignal {
                    calmInfoPill(
                        symbol: "cellularbars",
                        text: String(localized: "Weak signal · staying clear"),
                        id: "call-health-tier1"
                    )
                }
            }
        }
    }

    private func calmInfoPill(symbol: String, text: String, id: String) -> some View {
        HStack(spacing: 6) {
            Image(systemName: symbol)
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
            Text(text)
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(2)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(VipiDesign.highlight.opacity(0.10), in: Capsule())
        .accessibilityIdentifier(id)
    }

    private func actionHealthPill(
        symbol: String,
        message: String,
        actionTitle: String,
        actionID: String,
        action: @escaping () -> Void
    ) -> some View {
        HStack(spacing: 8) {
            Image(systemName: symbol)
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
            Text(message)
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(2)
            Spacer(minLength: 4)
            Button(action: action) {
                Text(actionTitle)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 10)
                    .frame(minHeight: 32)
                    .foregroundStyle(VipiDesign.onHighlight)
                    .background(VipiDesign.highlight, in: Capsule())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier(actionID)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(VipiDesign.subdued.opacity(0.65), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private var instantClipsPanel: some View {
        VStack(spacing: 8) {
            HStack {
                Text("Instant Clips")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Spacer()
                Button {
                    controller.toggleClipPlaybackRate()
                } label: {
                    Text(verbatim: call.clipPlaybackRate < 0.9 ? "0.75× Learner" : "1× Speed")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(
                            call.clipPlaybackRate < 0.9 ? VipiDesign.onHighlight : VipiDesign.highlight
                        )
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(
                            call.clipPlaybackRate < 0.9 ? VipiDesign.highlight : VipiDesign.highlight.opacity(0.14),
                            in: Capsule()
                        )
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("call-clips-speed-toggle")
            }

            if !call.instantClips.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(call.instantClips) { clip in
                            let playing = call.playingClipID == clip.id
                            Button {
                                controller.playInstantClip(clip)
                            } label: {
                                HStack(spacing: 6) {
                                    Image(systemName: playing ? "stop.fill" : "play.fill")
                                        .font(.caption2.weight(.semibold))
                                    Text(
                                        clip.outgoing
                                            ? String(localized: "You · \(clip.durationLabel)")
                                            : "\(call.peerName) · \(clip.durationLabel)"
                                    )
                                    .font(.caption2.weight(.medium))
                                }
                                .foregroundStyle(clip.outgoing ? VipiDesign.onHighlight : VipiDesign.ink)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(
                                    clip.outgoing ? VipiDesign.highlight : VipiDesign.subdued,
                                    in: Capsule()
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }

            HStack(spacing: 8) {
                Image(systemName: call.isRecordingClip ? "waveform" : "mic.fill")
                    .font(.subheadline)
                Text(call.isRecordingClip ? "Release to send clip" : "Hold to speak")
                    .font(.subheadline.weight(.semibold))
            }
            .foregroundStyle(call.isRecordingClip ? .white : VipiDesign.onHighlight)
            .frame(maxWidth: .infinity, minHeight: 44)
            .background(
                call.isRecordingClip ? VipiDesign.callEndBackground : VipiDesign.highlight,
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            )
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { _ in
                        guard !holdingClipButton else { return }
                        holdingClipButton = true
                        controller.startRecordingInstantClip()
                    }
                    .onEnded { _ in
                        guard holdingClipButton else { return }
                        holdingClipButton = false
                        controller.finishAndSendInstantClip()
                    }
            )
            .accessibilityLabel(call.isRecordingClip ? "Stop and send instant clip" : "Record instant clip")
            .accessibilityIdentifier("call-hold-to-speak")
            .onDisappear {
                if holdingClipButton {
                    holdingClipButton = false
                    controller.cancelRecordingInstantClip()
                }
            }
        }
        .padding(10)
        .background(VipiDesign.canvas.opacity(0.6), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}
