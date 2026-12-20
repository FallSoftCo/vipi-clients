import AVKit
import SwiftUI
import UIKit
import VipiCore

/// Native iOS audio route picker (`AVRoutePickerView`) allowing one-tap switching between
/// Bluetooth HFP headsets, wired headphones, iPhone earpiece, and speaker during an active call.
private struct CallAudioRoutePicker: UIViewRepresentable {
    let tintColor: UIColor

    func makeUIView(context: Context) -> AVRoutePickerView {
        let picker = AVRoutePickerView()
        picker.prioritizesVideoDevices = false
        picker.tintColor = tintColor
        picker.activeTintColor = tintColor
        return picker
    }

    func updateUIView(_ uiView: AVRoutePickerView, context: Context) {
        uiView.tintColor = tintColor
        uiView.activeTintColor = tintColor
    }
}

/// Hosts the full-screen Guava & ink voice call presentation across the signed-in app root
/// so incoming or active calls surface cleanly above any open sheets or modal covers.
struct VoiceCallOverlayHostModifier: ViewModifier {
    let chat: ChatSession?
    @State private var presentedCallID: UUID?

    private var activeCallID: UUID? { chat?.voiceCalls?.activeCall?.id }

    func body(content: Content) -> some View {
        content
            .onChange(of: activeCallID, initial: true) { _, nextID in
                guard let nextID else {
                    presentedCallID = nil
                    return
                }
                if let rootVC = Self.activeKeyWindowRootViewController(),
                    rootVC.presentedViewController != nil,
                    presentedCallID != nextID
                {
                    rootVC.dismiss(animated: false) {
                        Task { @MainActor in
                            if self.activeCallID == nextID {
                                self.presentedCallID = nextID
                            }
                        }
                    }
                } else {
                    presentedCallID = nextID
                }
            }
            .fullScreenCover(
                isPresented: Binding(
                    get: { presentedCallID != nil && chat?.voiceCalls?.activeCall != nil },
                    set: { _ in }
                )
            ) {
                if let controller = chat?.voiceCalls, let call = controller.activeCall {
                    CallScreenView(controller: controller, call: call)
                        .interactiveDismissDisabled(true)
                }
            }
            .alert(
                String(localized: "Voice call"),
                isPresented: Binding(
                    get: {
                        chat?.voiceCalls?.activeCall == nil
                            && !(chat?.voiceCalls?.lastError ?? "").isEmpty
                    },
                    set: { shown in
                        if !shown {
                            chat?.voiceCalls?.clearLastError()
                        }
                    }
                )
            ) {
                if chat?.voiceCalls?.lastErrorIsMicDenied == true,
                    let url = URL(string: UIApplication.openSettingsURLString)
                {
                    Button("Open Settings") {
                        UIApplication.shared.open(url)
                        chat?.voiceCalls?.clearLastError()
                    }
                }
                Button("OK", role: .cancel) {
                    chat?.voiceCalls?.clearLastError()
                }
            } message: {
                Text(chat?.voiceCalls?.lastError ?? "")
            }
    }

    @MainActor private static func activeKeyWindowRootViewController() -> UIViewController? {
        UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .flatMap(\.windows)
            .first(where: \.isKeyWindow)?
            .rootViewController
    }
}

/// Calm full-screen Guava & ink 1:1 E2EE voice call interface.
///
/// Design Invariants:
/// - **Golden Calm Invariant:** Zero health banners when `healthState == .calm` (and not showing
///   a brief post-recovery whisper).
/// - **Asymmetric Clarity:** Explicitly distinguishes uplink vs. downlink stalls, network handoffs,
///   and Bluetooth Zero-PCM mic faults with 1-tap `[Use Phone Mic]` recovery.
/// - **Instant Clips Fallback:** Non-blocking 1-tap transition to reliable hold-to-speak clips with
///   `0.75×` learner replay speed.
struct CallScreenView: View {
    let controller: VoiceCallController
    let call: ActiveVoiceCall

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var holdingClipButton = false

    var body: some View {
        ZStack {
            VipiDesign.canvas.ignoresSafeArea()

            VStack(spacing: 0) {
                topEncryptionHeader
                    .padding(.top, 16)
                    .padding(.horizontal, 20)

                ScrollView(showsIndicators: false) {
                    VStack(spacing: 0) {
                        callerIdentityHero
                            .padding(.top, call.state == .instantClips ? 12 : 28)

                        healthStatusSurface
                            .padding(.top, 20)
                            .padding(.horizontal, 20)

                        if let error = controller.lastError, !error.isEmpty {
                            HStack(spacing: 8) {
                                Text(error)
                                    .font(.footnote.weight(.medium))
                                    .foregroundStyle(VipiDesign.destructive)
                                    .multilineTextAlignment(.center)
                                if controller.lastErrorIsMicDenied,
                                    let url = URL(string: UIApplication.openSettingsURLString)
                                {
                                    Link("Open Settings", destination: url)
                                        .font(.footnote.weight(.semibold))
                                }
                                Button {
                                    controller.clearLastError()
                                } label: {
                                    Image(systemName: "xmark.circle.fill")
                                        .font(.footnote.weight(.semibold))
                                        .foregroundStyle(VipiDesign.secondary)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(String(localized: "Dismiss"))
                                .accessibilityIdentifier("call-error-dismiss")
                            }
                            .padding(.horizontal, 20)
                            .padding(.top, 10)
                            .accessibilityIdentifier("call-error-banner")
                        }

                        if call.state == .instantClips {
                            instantClipsPanel
                                .padding(.top, 18)
                                .padding(.horizontal, 20)
                        }
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.bottom, 16)
                }
                .scrollBounceBehavior(.basedOnSize)

                controlDock
                    .padding(.top, 8)
                    .padding(.bottom, 30)
                    .padding(.horizontal, 16)
            }
            .frame(maxWidth: VipiDesign.conversationWidth)
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voice-call-overlay")
    }

    // MARK: - Top E2EE Badge

    private var topEncryptionHeader: some View {
        HStack(spacing: 6) {
            Image(systemName: "lock.fill")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
            Text("End-to-end encrypted")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.secondary)
            if let prefix = call.dtlsFingerprintPrefix, !prefix.isEmpty {
                Text("·")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
                Text(verbatim: prefix)
                    .font(.caption2.monospaced())
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .background(VipiDesign.surface, in: Capsule())
        .overlay(Capsule().strokeBorder(VipiDesign.outline, lineWidth: 0.75))
        .accessibilityIdentifier("call-e2ee-badge")
    }

    // MARK: - Caller Identity & Timer

    private var callerIdentityHero: some View {
        VStack(spacing: 14) {
            ZStack {
                if !reduceMotion && (call.state == .outgoingDialing || call.state == .incomingRinging) {
                    Circle()
                        .stroke(VipiDesign.highlight.opacity(0.28), lineWidth: 2)
                        .frame(width: 118, height: 118)
                }
                ContactAvatar(peer: call.peer, name: call.peerName, size: 96, jpeg: call.peerAvatarJPEG)
            }

            Text(call.peerName)
                .font(.title2.weight(.bold))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(1)
                .truncationMode(.tail)
                .padding(.horizontal, 20)
                .accessibilityIdentifier("call-peer-name")

            statusSubtitle
                .font(.subheadline.weight(.medium))
                .foregroundStyle(VipiDesign.secondary)
                .accessibilityIdentifier("call-status-label")
        }
    }

    @ViewBuilder
    private var statusSubtitle: some View {
        switch call.state {
        case .outgoingDialing:
            Text(call.statusHint ?? String(localized: "Calling…"))
        case .incomingRinging:
            Text(
                call.isPreRingWarm
                    ? String(localized: "Incoming voice call · Ready")
                    : String(localized: "Incoming voice call")
            )
        case .connecting:
            Text("Connecting…")
        case .reconnecting:
            Text("Reconnecting…")
        case .instantClips:
            Text("Instant Clips · Zero lost words")
        case .connected:
            if let connectedAtMs = call.connectedAtMs {
                let startDate = Date(timeIntervalSince1970: Double(connectedAtMs) / 1_000.0)
                TimelineView(.periodic(from: .now, by: 1.0)) { context in
                    Text(verbatim: Self.formatDuration(from: startDate, to: context.date))
                        .monospacedDigit()
                }
            } else {
                Text("Connected")
            }
        case .idle, .ended:
            Text(Self.endReasonLabel(controller.lastEndReason))
        }
    }

    static func endReasonLabel(_ reason: CallHangupReason?) -> String {
        switch reason {
        case .declined: return String(localized: "Declined")
        case .busy: return String(localized: "Busy")
        case .missed: return String(localized: "No answer")
        case .failed: return String(localized: "Couldn’t connect")
        case .completed, .none: return String(localized: "Call ended")
        }
    }

    // MARK: - Calm Anti-"Can You Hear Me?" Health Surface

    @ViewBuilder
    private var healthStatusSurface: some View {
        if call.state == .instantClips {
            if call.canResumeLiveFromClips {
                actionHealthPill(
                    symbol: "waveform.badge.checkmark",
                    message: String(localized: "Signal is back"),
                    actionTitle: String(localized: "Resume live call"),
                    actionID: "call-resume-live",
                    accentFill: true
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
                    actionID: "call-use-phone-mic",
                    accentFill: true
                ) {
                    controller.switchToPhoneMic()
                }

            case .handoffReconnecting:
                calmInfoPill(
                    symbol: "arrow.triangle.2.circlepath",
                    text: String(localized: "Switching network · reconnecting…"),
                    emphasize: true,
                    id: "call-health-handoff"
                )

            case .uplinkDegraded:
                calmInfoPill(
                    symbol: "waveform.badge.exclamationmark",
                    text: String(localized: "\(call.peerName) can’t hear you right now"),
                    emphasize: true,
                    id: "call-health-uplink"
                )

            case .downlinkDegraded:
                calmInfoPill(
                    symbol: "antenna.radiowaves.left.and.right.slash",
                    text: String(localized: "Waiting on \(call.peerName)’s audio (their signal dipped)"),
                    emphasize: false,
                    id: "call-health-downlink"
                )

            case .offerInstantClips:
                actionHealthPill(
                    symbol: "waveform.circle.fill",
                    message: String(localized: "Spotty signal — switch to Instant Clips?"),
                    actionTitle: String(localized: "Switch to Instant Clips"),
                    actionID: "call-switch-instant-clips",
                    accentFill: true
                ) {
                    controller.switchToInstantClips()
                }

            case .recovered:
                backOnlineWhisperView

            case .calm:
                if call.showBackOnlineWhisper {
                    backOnlineWhisperView
                } else if call.tier1WeakSignal {
                    calmInfoPill(
                        symbol: "cellularbars",
                        text: String(localized: "Weak signal · staying clear (slight delay)"),
                        emphasize: false,
                        id: "call-health-tier1"
                    )
                }
            }
        }
    }

    private var backOnlineWhisperView: some View {
        VStack(spacing: 4) {
            calmInfoPill(
                symbol: "checkmark.circle.fill",
                text: String(localized: "Back online"),
                emphasize: false,
                id: "call-health-recovered"
            )
            if let seconds = call.missedSpeechSeconds, seconds > 0 {
                Text("~\(seconds)s of your last sentence may have cut out")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
    }

    private func calmInfoPill(symbol: String, text: String, emphasize: Bool, id: String) -> some View {
        HStack(spacing: 8) {
            Image(systemName: symbol)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(emphasize ? VipiDesign.highlight : VipiDesign.secondary)
            Text(text)
                .font(.footnote.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .background(
            emphasize ? VipiDesign.highlight.opacity(0.12) : VipiDesign.surface,
            in: RoundedRectangle(cornerRadius: 14, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(emphasize ? VipiDesign.highlight.opacity(0.32) : VipiDesign.outline, lineWidth: 1)
        )
        .accessibilityIdentifier(id)
    }

    private func actionHealthPill(
        symbol: String,
        message: String,
        actionTitle: String,
        actionID: String,
        accentFill: Bool,
        action: @escaping () -> Void
    ) -> some View {
        VStack(spacing: 10) {
            HStack(spacing: 8) {
                Image(systemName: symbol)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.highlight)
                Text(message)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .multilineTextAlignment(.center)
            }
            Button(action: action) {
                Text(actionTitle)
                    .font(.subheadline.weight(.semibold))
                    .frame(minHeight: 40)
                    .padding(.horizontal, 18)
                    .foregroundStyle(accentFill ? VipiDesign.onHighlight : VipiDesign.highlight)
                    .background(
                        accentFill ? VipiDesign.highlight : VipiDesign.highlight.opacity(0.14),
                        in: Capsule()
                    )
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier(actionID)
        }
        .padding(14)
        .frame(maxWidth: .infinity)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.highlight.opacity(0.34), lineWidth: 1)
        )
    }

    // MARK: - Instant Clips Fallback Panel (Hold-to-Speak + 0.75× Learner Replay)

    private var instantClipsPanel: some View {
        VStack(spacing: 12) {
            HStack {
                Text("Instant Clips")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Spacer()
                Button {
                    controller.toggleClipPlaybackRate()
                } label: {
                    Text(verbatim: call.clipPlaybackRate < 0.9 ? "0.75× Learner" : "1× Speed")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(
                            call.clipPlaybackRate < 0.9 ? VipiDesign.onHighlight : VipiDesign.highlight
                        )
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(
                            call.clipPlaybackRate < 0.9 ? VipiDesign.highlight : VipiDesign.highlight.opacity(0.14),
                            in: Capsule()
                        )
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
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
                                        .font(.caption.weight(.semibold))
                                    Text(
                                        clip.outgoing
                                            ? String(localized: "You · \(clip.durationLabel)")
                                            : "\(call.peerName) · \(clip.durationLabel)"
                                    )
                                    .font(.caption.weight(.medium))
                                }
                                .foregroundStyle(clip.outgoing ? VipiDesign.onHighlight : VipiDesign.ink)
                                .padding(.horizontal, 12)
                                .padding(.vertical, 8)
                                .background(
                                    clip.outgoing ? VipiDesign.highlight : VipiDesign.surface,
                                    in: Capsule()
                                )
                                .overlay(
                                    Capsule().strokeBorder(VipiDesign.outline, lineWidth: clip.outgoing ? 0 : 0.75)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }

            HStack(spacing: 10) {
                Image(systemName: call.isRecordingClip ? "waveform" : "mic.fill")
                    .font(.headline)
                Text(call.isRecordingClip ? "Release to send clip" : "Hold to speak")
                    .font(.subheadline.weight(.semibold))
            }
            .foregroundStyle(call.isRecordingClip ? .white : VipiDesign.onHighlight)
            .frame(maxWidth: .infinity, minHeight: 52)
            .background(
                call.isRecordingClip ? VipiDesign.callEndBackground : VipiDesign.highlight,
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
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
            .accessibilityAction {
                if call.isRecordingClip {
                    controller.finishAndSendInstantClip()
                } else {
                    controller.startRecordingInstantClip()
                }
            }
            .accessibilityIdentifier("call-hold-to-speak")
            .onDisappear {
                if holdingClipButton {
                    holdingClipButton = false
                    controller.cancelRecordingInstantClip()
                }
            }
        }
        .padding(14)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(VipiDesign.outline, lineWidth: 1)
        )
    }

    // MARK: - Bottom Control Dock

    @ViewBuilder
    private var controlDock: some View {
        if call.state == .incomingRinging {
            HStack(spacing: 48) {
                callDockButton(
                    title: String(localized: "Decline"),
                    symbol: "phone.down.fill",
                    background: VipiDesign.callEndBackground,
                    foreground: .white,
                    id: "call-decline-button"
                ) {
                    controller.declineIncomingCall()
                }

                callDockButton(
                    title: String(localized: "Answer"),
                    symbol: "phone.fill",
                    background: VipiDesign.highlight,
                    foreground: VipiDesign.onHighlight,
                    id: "call-answer-button"
                ) {
                    controller.answerIncomingCall()
                }
            }
        } else {
            HStack(alignment: .top, spacing: 8) {
                callDockButton(
                    title: call.isMuted ? String(localized: "Unmute") : String(localized: "Mute"),
                    symbol: call.isMuted ? "mic.slash.fill" : "mic.fill",
                    background: call.isMuted ? VipiDesign.highlight : VipiDesign.surface,
                    foreground: call.isMuted ? VipiDesign.onHighlight : VipiDesign.ink,
                    id: "call-mute-button"
                ) {
                    controller.toggleMute()
                }
                .frame(maxWidth: .infinity)

                VStack(spacing: 6) {
                    ZStack(alignment: .topTrailing) {
                        Button {
                            controller.toggleSpeaker()
                        } label: {
                            Image(systemName: call.audioRoute.symbolName)
                                .font(.title3.weight(.semibold))
                                .foregroundStyle(call.isSpeakerOn ? VipiDesign.onHighlight : VipiDesign.ink)
                                .frame(width: 60, height: 60)
                                .background(
                                    call.isSpeakerOn ? VipiDesign.highlight : VipiDesign.surface,
                                    in: Circle()
                                )
                                .overlay(Circle().strokeBorder(VipiDesign.outline.opacity(0.6), lineWidth: 0.75))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(call.audioRoute.displayName)
                        .accessibilityIdentifier("call-speaker-button")

                        CallAudioRoutePicker(tintColor: UIColor(VipiDesign.ink))
                            .frame(width: 44, height: 44)
                            .background {
                                Circle()
                                    .fill(VipiDesign.surface)
                                    .frame(width: 28, height: 28)
                                    .overlay(Circle().strokeBorder(VipiDesign.outline.opacity(0.6), lineWidth: 0.75))
                            }
                            .offset(x: 12, y: -12)
                            .accessibilityLabel(String(localized: "Choose audio route"))
                            .accessibilityIdentifier("call-audio-route-picker")
                    }
                    Text(call.audioRoute.displayName)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
                .frame(maxWidth: .infinity)

                callDockButton(
                    title: call.state == .instantClips ? String(localized: "Live") : String(localized: "Clips"),
                    symbol: call.state == .instantClips ? "phone.connection.fill" : "waveform.circle.fill",
                    background: call.state == .instantClips ? VipiDesign.highlight : VipiDesign.surface,
                    foreground: call.state == .instantClips ? VipiDesign.onHighlight : VipiDesign.ink,
                    id: "call-clips-toggle-button"
                ) {
                    if call.state == .instantClips {
                        controller.resumeLiveCallFromClips()
                    } else {
                        controller.switchToInstantClips()
                    }
                }
                .frame(maxWidth: .infinity)

                callDockButton(
                    title: String(localized: "End"),
                    symbol: "phone.down.fill",
                    background: VipiDesign.callEndBackground,
                    foreground: .white,
                    id: "call-end-button"
                ) {
                    controller.endActiveCall(reason: .completed)
                }
                .frame(maxWidth: .infinity)
            }
        }
    }

    private func callDockButton(
        title: String,
        symbol: String,
        background: Color,
        foreground: Color,
        id: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(spacing: 6) {
                Image(systemName: symbol)
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(foreground)
                    .frame(width: 60, height: 60)
                    .background(background, in: Circle())
                    .overlay(Circle().strokeBorder(VipiDesign.outline.opacity(0.6), lineWidth: 0.75))
                Text(title)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .truncationMode(.tail)
            }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(title)
        .accessibilityIdentifier(id)
    }

    private static func formatDuration(from start: Date, to now: Date) -> String {
        let elapsed = max(0, Int(now.timeIntervalSince(start)))
        let hours = elapsed / 3_600
        let minutes = (elapsed % 3_600) / 60
        let seconds = elapsed % 60
        if hours > 0 {
            return String(format: "%d:%02d:%02d", hours, minutes, seconds)
        }
        return String(format: "%02d:%02d", minutes, seconds)
    }
}
