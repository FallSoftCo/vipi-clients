import AVKit
import SwiftUI
import UIKit
import VipiCore

/// Pure layout & visibility policy for active 1:1 calls hosted directly inside `FriendConversationView`.
enum InChatCallPolicy: Sendable {
    static let primaryButtonDiameter: CGFloat = 64
    static let compactButtonDiameter: CGFloat = 44
    static let compactButtonCircleDiameter: CGFloat = 38
    static let activeCallHeaderHeightPt: CGFloat = ParticipantChatHorizonPolicy.activeCallHeaderHeightPt
    static let hasChatButton: Bool = false

    static func isActiveNonRinging(_ call: ActiveVoiceCall?) -> Bool {
        guard let call else { return false }
        switch call.state {
        case .incomingRinging, .idle, .ended:
            return false
        case .outgoingDialing, .connecting, .connected, .reconnecting, .instantClips:
            return true
        }
    }

    @MainActor
    static func isCallActiveInChat(controller: VoiceCallController?, peer: UUID) -> Bool {
        guard let call = controller?.activeCall, call.peer == peer else { return false }
        return isActiveNonRinging(call)
    }

    static func shouldShowReturnStrip(
        call: ActiveVoiceCall?,
        activeDestinationPeer: UUID?,
        isObscuredBySettingsOrModal: Bool
    ) -> Bool {
        guard let call, isActiveNonRinging(call) else { return false }
        return isObscuredBySettingsOrModal || activeDestinationPeer != call.peer
    }

    static func shouldCollapseDockForKeyboard(keyboardVisible: Bool, composerFocused: Bool) -> Bool {
        keyboardVisible || composerFocused
    }

    static func formatDuration(from start: Date, to now: Date) -> String {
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

/// Native iOS audio route picker (`AVRoutePickerView`) allowing one-tap switching between
/// Bluetooth HFP headsets, wired headphones, iPhone earpiece, and speaker during an active call.
struct CallAudioRoutePicker: UIViewRepresentable {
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

/// Tappable top strip shown whenever the user navigates away from an ongoing 1:1 call.
struct ActiveCallReturnStrip: View {
    let call: ActiveVoiceCall
    let onReturn: () -> Void
    let onEnd: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Button {
                VipiHaptics.selectionChanged()
                onReturn()
            } label: {
                HStack(spacing: 8) {
                    Circle()
                        .fill(VipiDesign.highlight)
                        .frame(width: 8, height: 8)
                        .accessibilityHidden(true)

                    Text(verbatim: call.peerName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                        .lineLimit(1)

                    Text("·")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)

                    statusText
                        .font(.caption.weight(.medium).monospacedDigit())
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)

                    Spacer(minLength: 4)

                    Text("Return to call")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.highlight)
                }
                .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("active-call-return-strip")

            Button {
                VipiHaptics.selectionChanged()
                onEnd()
            } label: {
                Image(systemName: "phone.down.fill")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(.white)
                    .frame(width: 32, height: 32)
                    .background(VipiDesign.callEndBackground, in: Circle())
                    .frame(width: 44, height: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("End call")
            .accessibilityIdentifier("active-call-return-end")
        }
        .padding(.leading, 14)
        .padding(.trailing, 4)
        .background(.ultraThinMaterial, in: Capsule())
        .background(VipiDesign.surface.opacity(0.88), in: Capsule())
        .overlay(Capsule().strokeBorder(VipiDesign.highlight.opacity(0.32), lineWidth: 0.8))
        .shadow(color: Color.black.opacity(0.10), radius: 8, y: 3)
        .padding(.horizontal, 12)
        .padding(.vertical, 4)
    }

    @ViewBuilder
    private var statusText: some View {
        switch call.state {
        case .outgoingDialing:
            Text(call.statusHint ?? String(localized: "Calling…"))
        case .connecting:
            Text("Connecting…")
        case .reconnecting:
            Text("Reconnecting…")
        case .instantClips:
            Text("Instant Clips")
        case .connected:
            if let connectedAtMs = call.connectedAtMs {
                let startDate = Date(timeIntervalSince1970: Double(connectedAtMs) / 1_000.0)
                TimelineView(.periodic(from: .now, by: 1.0)) { context in
                    Text(verbatim: InChatCallPolicy.formatDuration(from: startDate, to: context.date))
                }
            } else {
                Text("Connected")
            }
        default:
            Text("Call")
        }
    }
}

/// Automatically routes `HomeView` straight into the peer's real `FriendConversationView` once per
/// active non-ringing call and shows `ActiveCallReturnStrip` whenever the user navigates away.
struct ActiveCallHomeRoutingModifier: ViewModifier {
    let chat: ChatSession?
    var spatialShell: SpatialShellCoordinator? = nil
    @Binding var path: [HomeDestination]
    @Binding var showingSettings: Bool
    @Binding var showingInvite: Bool
    @Binding var showingMessageRequests: Bool
    @Binding var showingAccount: Bool
    @State private var lastAutoRoutedCallID: UUID?

    private var activeCall: ActiveVoiceCall? { chat?.voiceCalls?.activeCall }

    private var currentDirectPeer: UUID? {
        guard let last = path.last, case .friend(let peer) = last else { return nil }
        return peer
    }

    private var showReturnStrip: Bool {
        InChatCallPolicy.shouldShowReturnStrip(
            call: activeCall,
            activeDestinationPeer: currentDirectPeer,
            isObscuredBySettingsOrModal: showingSettings || showingInvite || showingMessageRequests || showingAccount
        )
    }

    private var routingKey: String {
        guard let call = activeCall else { return "none" }
        return "\(call.callID.uuidString)-\(call.state)"
    }

    func body(content: Content) -> some View {
        content
            .onChange(of: routingKey, initial: true) { _, _ in
                guard let call = activeCall else {
                    lastAutoRoutedCallID = nil
                    return
                }
                guard InChatCallPolicy.isActiveNonRinging(call), lastAutoRoutedCallID != call.callID else { return }
                lastAutoRoutedCallID = call.callID
                routeToCallPeer(call.peer)
            }
            .safeAreaInset(edge: .top, spacing: 0) {
                if showReturnStrip, let call = activeCall {
                    ActiveCallReturnStrip(
                        call: call,
                        onReturn: { routeToCallPeer(call.peer) },
                        onEnd: { chat?.voiceCalls?.endActiveCall(reason: .completed) }
                    )
                    .transition(.move(edge: .top).combined(with: .opacity))
                }
            }
    }

    @MainActor
    static func routeToCallPeer(
        _ peer: UUID,
        spatialShell: SpatialShellCoordinator?,
        path: inout [HomeDestination],
        showingSettings: inout Bool,
        showingInvite: inout Bool,
        showingMessageRequests: inout Bool,
        showingAccount: inout Bool
    ) {
        spatialShell?.returnToChatsForNavigation()
        showingSettings = false
        showingInvite = false
        showingMessageRequests = false
        showingAccount = false
        if path.last != .friend(peer) {
            path = [.friend(peer)]
        }
    }

    private func routeToCallPeer(_ peer: UUID) {
        Self.routeToCallPeer(
            peer,
            spatialShell: spatialShell,
            path: &path,
            showingSettings: &showingSettings,
            showingInvite: &showingInvite,
            showingMessageRequests: &showingMessageRequests,
            showingAccount: &showingAccount
        )
    }
}

/// Live call overlay projected directly onto the REAL `ParticipantChatHorizonHeaderView`:
/// speaking glow/wave ribbons driven by real audio levels, elapsed timer, and tappable E2EE SAS lock.
struct InChatCallHorizonOverlay: View {
    let controller: VoiceCallController
    let call: ActiveVoiceCall
    let reduceMotion: Bool
    let onVerifySAS: () -> Void

    private var effectiveLocalLevel: Double {
        call.isMuted ? 0.0 : max(0.0, min(1.0, controller.localAudioLevel))
    }

    private var effectiveRemoteLevel: Double {
        max(0.0, min(1.0, controller.remoteAudioLevel))
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            if !reduceMotion && call.state == .connected {
                TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { context in
                    speakingAtmosphere(phase: context.date.timeIntervalSinceReferenceDate)
                }
                .allowsHitTesting(false)
            } else {
                speakingAtmosphere(phase: 0)
                    .allowsHitTesting(false)
            }

            HStack(spacing: 8) {
                Button {
                    VipiHaptics.selectionChanged()
                    onVerifySAS()
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "lock.fill")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(Color(red: 0.97, green: 0.84, blue: 0.62))
                            .accessibilityHidden(true)

                        statusLabel
                            .font(.caption.weight(.semibold).monospacedDigit())
                            .foregroundStyle(Color(red: 1.0, green: 0.97, blue: 0.93))
                            .lineLimit(1)
                            .accessibilityIdentifier("call-status-label")

                        if let prefix = call.dtlsFingerprintPrefix, !prefix.isEmpty {
                            Text("·")
                                .font(.caption2)
                                .foregroundStyle(Color.white.opacity(0.6))
                            Text(verbatim: prefix)
                                .font(.caption2.monospaced())
                                .foregroundStyle(Color.white.opacity(0.9))
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .frame(minHeight: 32)
                    .background(.ultraThinMaterial, in: Capsule())
                    .background(Color.black.opacity(0.30), in: Capsule())
                    .overlay(Capsule().strokeBorder(Color.white.opacity(0.28), lineWidth: 0.75))
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(String(localized: "Verify end-to-end encryption code"))
                .accessibilityIdentifier("call-e2ee-badge")

                Text(verbatim: call.peerName)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(Color.white.opacity(0.95))
                    .padding(.horizontal, 9)
                    .padding(.vertical, 4)
                    .background(Color.black.opacity(0.24), in: Capsule())
                    .accessibilityIdentifier("call-peer-name")
            }
            .padding(.horizontal, 12)
            .padding(.bottom, ParticipantChatHorizonPolicy.horizonBottomFeatherHeightPt + 4)
        }
    }

    private func speakingAtmosphere(phase: Double) -> some View {
        Canvas { ctx, size in
            let w = size.width
            let h = size.height
            let leftCenter = CGPoint(x: w * 0.22, y: h * 0.68)
            let rightCenter = CGPoint(x: w * 0.78, y: h * 0.68)
            if effectiveLocalLevel > 0.05 {
                let r = CGFloat(24 + effectiveLocalLevel * 38)
                ctx.fill(
                    Path(ellipseIn: CGRect(x: leftCenter.x - r, y: leftCenter.y - r, width: r * 2, height: r * 2)),
                    with: .radialGradient(
                        Gradient(colors: [
                            Color(red: 1.0, green: 0.88, blue: 0.62).opacity(0.36 * effectiveLocalLevel),
                            .clear
                        ]),
                        center: leftCenter,
                        startRadius: 4,
                        endRadius: r
                    )
                )
            }
            if effectiveRemoteLevel > 0.05 {
                let r = CGFloat(24 + effectiveRemoteLevel * 38)
                ctx.fill(
                    Path(ellipseIn: CGRect(x: rightCenter.x - r, y: rightCenter.y - r, width: r * 2, height: r * 2)),
                    with: .radialGradient(
                        Gradient(colors: [
                            Color(red: 0.98, green: 0.69, blue: 0.58).opacity(0.40 * effectiveRemoteLevel),
                            .clear
                        ]),
                        center: rightCenter,
                        startRadius: 4,
                        endRadius: r
                    )
                )
            }
            let level = max(effectiveLocalLevel, effectiveRemoteLevel)
            if level > 0.03 {
                var path = Path()
                let steps = 32
                let amp = CGFloat(2.0 + level * 11.0)
                for i in 0...steps {
                    let t = Double(i) / Double(steps)
                    let x = leftCenter.x + (rightCenter.x - leftCenter.x) * CGFloat(t)
                    let envelope = sin(t * .pi)
                    let y = h * 0.68 + CGFloat(sin(t * .pi * 4.0 - phase * 4.0) * envelope) * amp
                    if i == 0 {
                        path.move(to: CGPoint(x: x, y: y))
                    } else {
                        path.addLine(to: CGPoint(x: x, y: y))
                    }
                }
                ctx.stroke(
                    path,
                    with: .color(Color(red: 1.0, green: 0.90, blue: 0.68).opacity(0.75)),
                    style: StrokeStyle(lineWidth: 2.0 + CGFloat(level) * 1.8, lineCap: .round)
                )
            }
        }
    }

    @ViewBuilder
    private var statusLabel: some View {
        switch call.state {
        case .outgoingDialing:
            Text(call.statusHint ?? String(localized: "Calling…"))
        case .connecting:
            Text("Connecting…")
        case .reconnecting:
            Text("Reconnecting…")
        case .instantClips:
            Text("Instant Clips")
        case .connected:
            if let connectedAtMs = call.connectedAtMs {
                let startDate = Date(timeIntervalSince1970: Double(connectedAtMs) / 1_000.0)
                TimelineView(.periodic(from: .now, by: 1.0)) { context in
                    Text(
                        verbatim:
                            "\(String(localized: "Connected")) · \(InChatCallPolicy.formatDuration(from: startDate, to: context.date))"
                    )
                }
            } else {
                Text("Connected")
            }
        default:
            Text("Call")
        }
    }
}
