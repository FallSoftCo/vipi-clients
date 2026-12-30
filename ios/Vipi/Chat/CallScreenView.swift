import SwiftUI
import UIKit
import VipiCore

/// Hosts the full-screen incoming-ringing voice call UI across the signed-in app root.
/// Once a call is outgoing, connecting, connected, reconnecting, or in Instant Clips, it is hosted
/// directly inside the peer's real `FriendConversationView` — never in a duplicate call-screen mockup.
struct VoiceCallOverlayHostModifier: ViewModifier {
    let chat: ChatSession?
    @State private var presentedCallID: UUID?

    private var incomingRingingCallID: UUID? {
        guard let call = chat?.voiceCalls?.activeCall, call.state == .incomingRinging else { return nil }
        return call.id
    }

    func body(content: Content) -> some View {
        content
            .onChange(of: incomingRingingCallID, initial: true) { _, nextID in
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
                            if self.incomingRingingCallID == nextID {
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
                    get: {
                        presentedCallID != nil
                            && chat?.voiceCalls?.activeCall?.state == .incomingRinging
                    },
                    set: { _ in }
                )
            ) {
                if let controller = chat?.voiceCalls,
                    let call = controller.activeCall,
                    call.state == .incomingRinging
                {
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

/// Clean incoming-ringing voice call presentation.
/// Answering routes directly into the peer's real `FriendConversationView` with prominent
/// in-chat 64pt call controls and zero duplicate chat surface.
struct CallScreenView: View {
    let controller: VoiceCallController
    let call: ActiveVoiceCall
    var chat: ChatSession? = nil

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var stageFraction: CGFloat = 0.62

    var body: some View {
        GeometryReader { proxy in
            let totalH = max(320, proxy.size.height)
            let stageH = min(totalH * 0.72, max(240, totalH * CallHorizonStageMath.clampStageFraction(stageFraction)))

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

                    Spacer(minLength: 16)

                    incomingSummary
                        .padding(.horizontal, 24)

                    Spacer(minLength: 16)

                    incomingActionsDock
                        .padding(.horizontal, 24)
                        .padding(.bottom, max(28, proxy.safeAreaInsets.bottom + 16))
                }
            }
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

    private var incomingSummary: some View {
        VStack(spacing: 6) {
            Text(verbatim: call.peerName)
                .font(.title2.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(1)
            Text(
                controller.isRingSilencedBySanctuary
                    ? String(localized: "Quiet · Held by Alone Time")
                    : (call.isPreRingWarm
                        ? String(localized: "Incoming encrypted voice call · Ready")
                        : String(localized: "Incoming encrypted voice call"))
            )
            .font(.subheadline)
            .foregroundStyle(VipiDesign.secondary)
            .multilineTextAlignment(.center)
        }
    }

    private var incomingActionsDock: some View {
        HStack(spacing: 56) {
            ringCircleButton(
                title: String(localized: "Decline"),
                symbol: "phone.down.fill",
                background: VipiDesign.callEndBackground,
                foreground: .white,
                id: "call-decline-button"
            ) {
                controller.declineIncomingCall()
            }
            ringCircleButton(
                title: String(localized: "Answer"),
                symbol: "phone.fill",
                background: VipiDesign.highlight,
                foreground: VipiDesign.onHighlight,
                id: "call-answer-button"
            ) {
                controller.answerIncomingCall()
            }
        }
    }

    private func ringCircleButton(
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
            VStack(spacing: 8) {
                Image(systemName: symbol)
                    .font(.title2.weight(.semibold))
                    .foregroundStyle(foreground)
                    .frame(
                        width: InChatCallPolicy.primaryButtonDiameter,
                        height: InChatCallPolicy.primaryButtonDiameter
                    )
                    .background(background, in: Circle())
                Text(title)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(title)
        .accessibilityIdentifier(id)
    }
}
