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

/// Hosts the full-screen Living Horizon 1:1 voice call presentation across the signed-in app root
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
                    CallScreenView(controller: controller, call: call, chat: chat)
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

/// 3-Zone Modern Smartphone Voice Call Screen:
/// - **Top ~38% (resizable `18%..72%`):** Shared Living Horizon Call Stage (`CallHorizonStageView`)
///   with two illustrated callers talking across the skyline + live sound-wave ribbons driven by
///   real `localAudioLevel` & `remoteAudioLevel` WebRTC stats.
/// - **Middle ~48%:** Live Browsable Chat Transcript (`chat.messages(call.peer)`) + quick inline send
///   without ever leaving the call screen!
/// - **Bottom ~14%:** Floating Thumb-Zone Glass Call Dock (`Mute`, `Speaker`, `Compose`, `Clips`, `End`).
struct CallScreenView: View {
    let controller: VoiceCallController
    let call: ActiveVoiceCall
    var chat: ChatSession? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var stageFraction: CGFloat = CallHorizonStageMath.defaultFraction
    @State private var holdingClipButton = false
    @State private var composeExpanded = false
    @State private var messageDraft = ""
    @State private var loadedMessages: [ChatItem] = []
    @State private var sendError: String?
    @FocusState private var composerFocused: Bool

    var body: some View {
        GeometryReader { proxy in
            let totalH = max(320, proxy.size.height)
            let targetFraction =
                composerFocused
                ? min(CallHorizonStageMath.minFraction, CallHorizonStageMath.clampStageFraction(stageFraction))
                : CallHorizonStageMath.clampStageFraction(stageFraction)
            let stageH = min(totalH * 0.68, max(120, totalH * targetFraction))

            ZStack {
                VipiDesign.canvas.ignoresSafeArea()

                VStack(spacing: 0) {
                    CallHorizonStageView(
                        call: call,
                        chat: chat,
                        localAudioLevel: controller.localAudioLevel,
                        remoteAudioLevel: controller.remoteAudioLevel,
                        ringSilencedBySanctuary: controller.isRingSilencedBySanctuary,
                        stageFraction: $stageFraction,
                        totalHeight: totalH,
                        topSafeAreaInset: proxy.safeAreaInsets.top,
                        reduceMotion: reduceMotion
                    )
                    .frame(height: stageH)
                    .ignoresSafeArea(edges: .top)

                    middleChatAndHealthZone
                        .frame(maxWidth: .infinity, maxHeight: .infinity)

                    floatingThumbCallDock
                        .padding(.horizontal, 14)
                        .padding(.top, 6)
                        .padding(.bottom, 12)
                }
            }
        }
        .onAppear {
            reloadTranscript()
        }
        .onChange(of: chat?.revision) { _, _ in
            reloadTranscript()
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voice-call-overlay")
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

    // MARK: - Middle Zone: Health Banners + Instant Clips + Live Browsable Chat

    private var middleChatAndHealthZone: some View {
        VStack(spacing: 0) {
            healthAndErrorStack
                .padding(.horizontal, 16)
                .padding(.top, 8)

            if call.state == .instantClips {
                instantClipsPanel
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
            }

            liveTranscriptList

            if composeExpanded || composerFocused {
                quickComposeBar
                    .padding(.horizontal, 14)
                    .padding(.top, 6)
                    .padding(.bottom, 4)
            }
        }
    }

    @ViewBuilder
    private var healthAndErrorStack: some View {
        VStack(spacing: 8) {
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
                .padding(.vertical, 8)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .accessibilityIdentifier("call-error-banner")
            }

            if let sendError, !sendError.isEmpty {
                Text(sendError)
                    .font(.caption)
                    .foregroundStyle(VipiDesign.destructiveText)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }

    private var liveTranscriptList: some View {
        let visible = loadedMessages.filter { item in
            let hasVoiceAttachment = item.attachments.contains { $0.kind == .voice }
            if hasVoiceAttachment { return true }
            let trimmed = item.text.trimmingCharacters(in: .whitespacesAndNewlines)
            return !trimmed.isEmpty && !NotificationEnvelope.isVoicePlaceholderText(trimmed)
        }
        return ScrollViewReader { proxy in
            ScrollView(showsIndicators: true) {
                LazyVStack(alignment: .leading, spacing: 8) {
                    if chat == nil {
                        Text(String(localized: "Talking with \(call.peerName)"))
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.secondary)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .padding(.top, 24)
                    } else if visible.isEmpty {
                        Text(String(localized: "Browse or send a note here without leaving the call."))
                            .font(.footnote)
                            .foregroundStyle(VipiDesign.secondary)
                            .multilineTextAlignment(.center)
                            .frame(maxWidth: .infinity, alignment: .center)
                            .padding(.top, 20)
                            .padding(.horizontal, 24)
                    } else {
                        ForEach(visible.suffix(60)) { item in
                            inCallMessageBubble(item)
                                .id(item.id)
                        }
                    }
                    Color.clear.frame(height: 6).id("call-chat-bottom")
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
            }
            .defaultScrollAnchor(.bottom)
            .scrollDismissesKeyboard(.interactively)
            .onGeometryChange(for: CGFloat.self) {
                $0.size.height
            } action: { oldHeight, newHeight in
                guard newHeight < oldHeight - 1, composeExpanded || composerFocused, !visible.isEmpty else { return }
                withAnimation(reduceMotion ? nil : .easeOut(duration: 0.2)) {
                    proxy.scrollTo("call-chat-bottom", anchor: .bottom)
                }
            }
            .onChange(of: visible.last?.id, initial: true) { _, _ in
                guard !visible.isEmpty else { return }
                withAnimation(reduceMotion ? nil : .easeOut(duration: 0.2)) {
                    proxy.scrollTo("call-chat-bottom", anchor: .bottom)
                }
            }
            .onChange(of: composeExpanded) { _, expanded in
                guard expanded, !visible.isEmpty else { return }
                withAnimation(reduceMotion ? nil : .easeOut(duration: 0.2)) {
                    proxy.scrollTo("call-chat-bottom", anchor: .bottom)
                }
            }
            .onChange(of: composerFocused) { _, focused in
                guard focused, !visible.isEmpty else { return }
                Task { @MainActor in
                    await Task.yield()
                    guard composerFocused, !visible.isEmpty else { return }
                    withAnimation(reduceMotion ? nil : .easeOut(duration: 0.2)) {
                        proxy.scrollTo("call-chat-bottom", anchor: .bottom)
                    }
                }
            }
        }
    }

    private func inCallMessageBubble(_ item: ChatItem) -> some View {
        let outgoing = item.outgoing
        let voiceAttachment = item.attachments.first { $0.kind == .voice }
        let isVoicePlaceholder =
            item.hasVoiceOnlyPlaceholder
            || (voiceAttachment != nil && NotificationEnvelope.isVoicePlaceholderText(item.text))
        let voiceTranscript = voiceAttachment?.transcript_preview?
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return HStack {
            if outgoing { Spacer(minLength: 42) }
            Group {
                if isVoicePlaceholder {
                    HStack(spacing: 6) {
                        Image(systemName: "waveform")
                            .font(.caption.weight(.semibold))
                            .accessibilityHidden(true)
                        Text(
                            verbatim: (voiceTranscript?.isEmpty == false)
                                ? voiceTranscript!
                                : String(localized: "Voice note")
                        )
                    }
                } else {
                    Text(verbatim: item.text)
                }
            }
            .font(.subheadline)
            .foregroundStyle(VipiDesign.messageInk(outgoing))
            .textSelection(.enabled)
            .padding(.horizontal, 12)
            .padding(.vertical, 8)
            .background(
                outgoing ? VipiDesign.outgoingBubble : VipiDesign.incomingBubble,
                in: RoundedRectangle(cornerRadius: 16, style: .continuous)
            )
            if !outgoing { Spacer(minLength: 42) }
        }
    }

    private var quickComposeBar: some View {
        let clean = messageDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        return HStack(spacing: 8) {
            TextField(
                String(localized: "Send a note while talking…"),
                text: $messageDraft
            )
            .focused($composerFocused)
            .font(.subheadline)
            .foregroundStyle(VipiDesign.ink)
            .submitLabel(.send)
            .onSubmit { sendInCallMessage() }
            .padding(.horizontal, 14)
            .frame(minHeight: 42)
            .background(VipiDesign.surface, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.outline, lineWidth: 0.8))
            .accessibilityIdentifier("call-live-chat-input")

            Button {
                sendInCallMessage()
            } label: {
                Image(systemName: "arrow.up")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(VipiDesign.onHighlight)
                    .frame(width: 42, height: 42)
                    .background(
                        clean.isEmpty ? VipiDesign.highlight.opacity(0.35) : VipiDesign.highlight,
                        in: Circle()
                    )
            }
            .buttonStyle(VipiPressStyle())
            .disabled(clean.isEmpty || chat == nil)
            .accessibilityLabel(String(localized: "Send message"))
            .accessibilityIdentifier("call-live-chat-send")
        }
    }

    // MARK: - Health Status Surface (Golden Calm Invariant)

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
                .font(.caption.weight(.semibold))
                .foregroundStyle(emphasize ? VipiDesign.highlight : VipiDesign.secondary)
            Text(text)
                .font(.caption.weight(.medium))
                .foregroundStyle(VipiDesign.ink)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .background(
            emphasize ? VipiDesign.highlight.opacity(0.12) : VipiDesign.surface,
            in: RoundedRectangle(cornerRadius: 12, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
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
        HStack(spacing: 10) {
            Image(systemName: symbol)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.highlight)
            Text(message)
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(2)
            Spacer(minLength: 4)
            Button(action: action) {
                Text(actionTitle)
                    .font(.caption.weight(.semibold))
                    .frame(minHeight: 34)
                    .padding(.horizontal, 12)
                    .foregroundStyle(accentFill ? VipiDesign.onHighlight : VipiDesign.highlight)
                    .background(
                        accentFill ? VipiDesign.highlight : VipiDesign.highlight.opacity(0.14),
                        in: Capsule()
                    )
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier(actionID)
        }
        .padding(10)
        .frame(maxWidth: .infinity)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.highlight.opacity(0.34), lineWidth: 1)
        )
    }

    // MARK: - Instant Clips Fallback Panel

    private var instantClipsPanel: some View {
        VStack(spacing: 10) {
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
                                    clip.outgoing ? VipiDesign.highlight : VipiDesign.surface,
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
            .frame(maxWidth: .infinity, minHeight: 46)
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
        .padding(12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.outline, lineWidth: 1)
        )
    }

    // MARK: - Bottom Zone: Floating Thumb-Zone Glass Call Dock

    @ViewBuilder
    private var floatingThumbCallDock: some View {
        if call.state == .incomingRinging {
            HStack(spacing: 48) {
                dockCircleButton(
                    title: String(localized: "Decline"),
                    symbol: "phone.down.fill",
                    background: VipiDesign.callEndBackground,
                    foreground: .white,
                    id: "call-decline-button"
                ) {
                    controller.declineIncomingCall()
                }
                dockCircleButton(
                    title: String(localized: "Answer"),
                    symbol: "phone.fill",
                    background: VipiDesign.highlight,
                    foreground: VipiDesign.onHighlight,
                    id: "call-answer-button"
                ) {
                    controller.answerIncomingCall()
                }
            }
            .padding(.horizontal, 28)
            .padding(.vertical, 12)
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.outline.opacity(0.6), lineWidth: 0.8))
        } else {
            HStack(spacing: 8) {
                dockCircleButton(
                    title: call.isMuted ? String(localized: "Unmute") : String(localized: "Mute"),
                    symbol: call.isMuted ? "mic.slash.fill" : "mic.fill",
                    background: call.isMuted ? VipiDesign.highlight : VipiDesign.surface.opacity(0.88),
                    foreground: call.isMuted ? VipiDesign.onHighlight : VipiDesign.ink,
                    id: "call-mute-button"
                ) {
                    controller.toggleMute()
                }

                dockCircleButton(
                    title: call.audioRoute.displayName,
                    symbol: call.audioRoute.symbolName,
                    background: call.isSpeakerOn ? VipiDesign.highlight : VipiDesign.surface.opacity(0.88),
                    foreground: call.isSpeakerOn ? VipiDesign.onHighlight : VipiDesign.ink,
                    id: "call-speaker-button"
                ) {
                    controller.toggleSpeaker()
                }

                dockCircleButton(
                    title: String(localized: "Note"),
                    symbol: composeExpanded ? "keyboard.chevron.compact.down" : "bubble.left.fill",
                    background: composeExpanded ? VipiDesign.highlight : VipiDesign.surface.opacity(0.88),
                    foreground: composeExpanded ? VipiDesign.onHighlight : VipiDesign.ink,
                    id: "call-chat-compose-toggle"
                ) {
                    composeExpanded.toggle()
                    composerFocused = composeExpanded
                }

                dockCircleButton(
                    title: call.state == .instantClips ? String(localized: "Live") : String(localized: "Clips"),
                    symbol: call.state == .instantClips ? "phone.connection.fill" : "waveform.circle.fill",
                    background: call.state == .instantClips ? VipiDesign.highlight : VipiDesign.surface.opacity(0.88),
                    foreground: call.state == .instantClips ? VipiDesign.onHighlight : VipiDesign.ink,
                    id: "call-clips-toggle-button"
                ) {
                    if call.state == .instantClips {
                        controller.resumeLiveCallFromClips()
                    } else {
                        controller.switchToInstantClips()
                    }
                }

                CallAudioRoutePicker(tintColor: UIColor(VipiDesign.ink))
                    .frame(width: 44, height: 44)
                    .background(VipiDesign.surface.opacity(0.88), in: Circle())
                    .overlay(Circle().strokeBorder(VipiDesign.outline.opacity(0.55), lineWidth: 0.7))
                    .accessibilityLabel(String(localized: "Choose audio route"))
                    .accessibilityIdentifier("call-audio-route-picker")

                dockCircleButton(
                    title: String(localized: "End"),
                    symbol: "phone.down.fill",
                    background: VipiDesign.callEndBackground,
                    foreground: .white,
                    id: "call-end-button"
                ) {
                    controller.endActiveCall(reason: .completed)
                }
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(.ultraThinMaterial, in: Capsule())
            .overlay(Capsule().strokeBorder(VipiDesign.outline.opacity(0.65), lineWidth: 0.8))
            .shadow(color: Color.black.opacity(0.10), radius: 10, y: 4)
        }
    }

    private func dockCircleButton(
        title: String,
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
                .font(.body.weight(.semibold))
                .foregroundStyle(foreground)
                .frame(width: 48, height: 48)
                .background(background, in: Circle())
                .overlay(Circle().strokeBorder(VipiDesign.outline.opacity(0.45), lineWidth: 0.6))
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(title)
        .accessibilityIdentifier(id)
    }

    private func reloadTranscript() {
        guard let chat else {
            loadedMessages = []
            return
        }
        loadedMessages = ((try? chat.messages(call.peer)) ?? []).reversed()
    }

    private func sendInCallMessage() {
        guard let chat else { return }
        let trimmed = messageDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        do {
            _ = try chat.send(trimmed, peer: call.peer)
            messageDraft = ""
            sendError = nil
            reloadTranscript()
            Task { await chat.synchronize() }
        } catch {
            sendError = ChatSession.explanation(error)
        }
    }
}
