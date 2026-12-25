import SwiftUI

private struct PressTrackingButtonStyle: ButtonStyle {
    @Binding var pressed: Bool

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .onChange(of: configuration.isPressed, initial: true) { _, isPressed in
                pressed = isPressed
            }
    }
}

/// Unified 46x46 trailing composer slot morphing between the inline microphone and send button.
struct ComposerTrailingAction: View {
    let showsSend: Bool
    let canSend: Bool
    let voice: InlineVoiceComposer
    let micEnabled: Bool
    let prepareMic: () -> Void
    let onSend: () -> Void
    var onSendQuietly: (() -> Void)? = nil
    var onOpenEtiquetteSheet: (() -> Void)? = nil
    var quietArmed: Bool = false
    var etiquetteSheetPresented: Bool = false

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var sendTrigger = 0
    @State private var sendPressed = false
    @State private var suppressNextTap = false
    @State private var morphScale: CGFloat = 1.0
    @State private var morphRotation: Double = 0

    private var symbolName: String {
        if showsSend { return quietArmed ? "bell.slash.fill" : "arrow.up" }
        return (voice.reviewing || voice.locked) ? "arrow.up" : "mic.fill"
    }

    private var backgroundColor: Color {
        if showsSend && !canSend {
            return VipiDesign.secondary.opacity(0.16)
        }
        return VipiDesign.highlight
    }

    private var foregroundColor: Color {
        if showsSend && !canSend {
            return VipiDesign.secondary
        }
        return VipiDesign.onHighlight
    }

    private var isHoldingMic: Bool {
        !showsSend && voice.holding
    }

    private var activeScale: CGFloat {
        guard !reduceMotion else { return 1.0 }
        let holdScale: CGFloat = isHoldingMic ? 1.32 : 1.0
        return morphScale * holdScale * (sendPressed && showsSend ? 0.97 : 1.0)
    }

    var body: some View {
        ZStack {
            VoiceRecordingHalo(active: isHoldingMic)
            Circle()
                .fill(backgroundColor)
                .frame(width: 46, height: 46)
                .scaleEffect(activeScale)
                .opacity(sendPressed && showsSend && reduceMotion ? 0.82 : 1.0)
            Image(systemName: symbolName)
                .font(.body.weight(.semibold))
                .foregroundStyle(foregroundColor)
                .contentTransition(.symbolEffect(.replace))
                .rotationEffect(.degrees(reduceMotion ? 0 : morphRotation))
                .scaleEffect(activeScale)
                .accessibilityHidden(true)
                .allowsHitTesting(false)

            if showsSend {
                sendControlButton
            } else {
                InlineMicButton(
                    voice: voice,
                    enabled: micEnabled,
                    showsVisual: false,
                    prepare: prepareMic
                )
            }
        }
        .frame(width: 46, height: 46)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.bouncyMicro, value: symbolName)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: canSend)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: sendPressed)
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.snappy, value: isHoldingMic)
        .sensoryFeedback(VipiHaptics.sendCommit, trigger: sendTrigger)
        .onChange(of: voice.phase) { _, phase in
            if phase == .sending {
                sendTrigger += 1
            }
        }
        .onChange(of: showsSend) { _, isSending in
            sendPressed = false
            suppressNextTap = false
            guard !reduceMotion else { return }
            morphScale = 0.82
            morphRotation = isSending ? -18 : 18
            withAnimation(VipiMotion.bouncyMicro) {
                morphScale = 1.0
                morphRotation = 0
            }
        }
        .onChange(of: etiquetteSheetPresented) { _, presented in
            if !presented {
                suppressNextTap = false
            }
        }
    }

    @ViewBuilder private var sendControlButton: some View {
        let base = Button {
            if suppressNextTap {
                suppressNextTap = false
                return
            }
            if canSend { sendTrigger += 1 }
            if quietArmed, let onSendQuietly {
                onSendQuietly()
            } else {
                onSend()
            }
        } label: {
            Color.clear
                .frame(width: 46, height: 46)
                .contentShape(Circle())
        }
        .buttonStyle(PressTrackingButtonStyle(pressed: $sendPressed))
        .accessibilityLabel(quietArmed ? "Send quietly" : "Send message")
        .accessibilityAction(named: "Send quietly") {
            guard canSend, let onSendQuietly else { return }
            sendTrigger += 1
            onSendQuietly()
        }
        .accessibilityAction(named: "Delivery options") {
            guard canSend, let onOpenEtiquetteSheet else { return }
            VipiHaptics.selectionChanged()
            onOpenEtiquetteSheet()
        }
        .accessibilityIdentifier("message-send")
        .disabled(!canSend)

        if let onOpenEtiquetteSheet {
            base.simultaneousGesture(
                LongPressGesture(minimumDuration: 0.45).onEnded { _ in
                    guard canSend else { return }
                    suppressNextTap = true
                    VipiHaptics.selectionChanged()
                    onOpenEtiquetteSheet()
                }
            )
        } else {
            base.contextMenu {
                if canSend, let onSendQuietly {
                    Button("Send quietly", systemImage: "bell.slash") {
                        sendTrigger += 1
                        onSendQuietly()
                    }
                    .accessibilityIdentifier("message-send-quietly-menu")
                    Button("Send with notification", systemImage: "bell") {
                        sendTrigger += 1
                        onSend()
                    }
                }
            }
        }
    }
}
