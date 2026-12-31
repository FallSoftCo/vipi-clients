import SwiftUI
import VipiCore

/// Full-width edge-to-edge living acoustic bottom bar that replaces the entire bottom dock
/// (`Chat | Plans | Media` + composer) while triple-tap Voice Practice is active.
/// Zero floating card, zero drop shadow, zero rounded corners, zero repeated sentence.
struct VoicePracticeBottomBar: View {
    let controller: ViewportVoiceMirrorController
    let reduceMotion: Bool

    @Environment(\.colorScheme) private var colorScheme

    private var isDark: Bool { colorScheme == .dark }
    private var highlight: ViewportActiveHighlight? { controller.activeHighlight }
    private var isListeningOrAnalyzing: Bool { controller.phase != .idle }

    private var toneColor: Color {
        switch highlight?.feedback.tone {
        case .polishOne:
            return VoicePracticePalette.polishDotColor(isDark: isDark)
        case .retryQuiet:
            return VipiDesign.secondary
        default:
            return VoicePracticePalette.clearDotColor(isDark: isDark)
        }
    }

    private var feedbackWashColors: [Color] {
        guard let highlight else {
            return [VipiDesign.canvas, VipiDesign.canvas]
        }
        switch highlight.feedback.tone {
        case .polishOne:
            let base = VoicePracticePalette.polishDotColor(isDark: isDark)
            return [
                base.opacity(isDark ? 0.22 : 0.20),
                base.opacity(isDark ? 0.12 : 0.09)
            ]
        case .clear:
            let base = VoicePracticePalette.clearDotColor(isDark: isDark)
            return [
                base.opacity(isDark ? 0.20 : 0.17),
                base.opacity(isDark ? 0.10 : 0.08)
            ]
        case .retryQuiet:
            return [VipiDesign.surface, VipiDesign.canvas]
        }
    }

    private var statusLine: String {
        if let notice = controller.statusNotice { return notice }
        if let highlight { return Self.verdictLine(highlight.feedback) }
        return controller.phase == .analyzing
            ? String(localized: "Listening…")
            : String(localized: "Practice your pronunciation")
    }

    var body: some View {
        Group {
            if let highlight, !isListeningOrAnalyzing {
                feedbackContent(highlight)
            } else {
                listeningContent
            }
        }
        .frame(maxWidth: .infinity)
        .contentShape(Rectangle())
        .onTapGesture {
            controller.handleBottomBarTap()
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voice-practice-bottom-bar")
    }

    private var listeningContent: some View {
        VStack(spacing: 0) {
            HStack(alignment: .center, spacing: 12) {
                Text(statusLine)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(2)
                    .frame(maxWidth: .infinity, alignment: .leading)
                dismissButton
            }
            .padding(.horizontal, 20)
            .padding(.top, 10)
            .padding(.bottom, 4)

            LivingAcousticWaveformCanvas(
                rms: controller.liveRms,
                isActive: true,
                reduceMotion: reduceMotion
            )
            .frame(maxWidth: .infinity)
            .frame(height: 78)
        }
        .frame(maxWidth: .infinity)
        .background(alignment: .top) {
            VipiDesign.canvas
                .ignoresSafeArea(edges: .bottom)
        }
        .overlay(alignment: .top) {
            Rectangle()
                .fill(VipiDesign.separator.opacity(0.50))
                .frame(height: 0.5)
        }
        .background(alignment: .bottom) {
            LinearGradient(
                colors: [
                    .clear,
                    VoicePracticePalette.mulberry.opacity(isDark ? 0.14 : 0.08)
                ],
                startPoint: .top,
                endPoint: .bottom
            )
            .frame(height: 36)
            .ignoresSafeArea(edges: .bottom)
            .allowsHitTesting(false)
        }
    }

    private func feedbackContent(_ highlight: ViewportActiveHighlight) -> some View {
        HStack(alignment: .center, spacing: 12) {
            Circle()
                .fill(toneColor)
                .frame(width: 9, height: 9)
                .accessibilityHidden(true)

            Text(Self.verdictLine(highlight.feedback))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(2)
                .minimumScaleFactor(0.9)
                .frame(maxWidth: .infinity, alignment: .leading)

            Button {
                controller.openExpandedMirror(highlight)
            } label: {
                HStack(spacing: 5) {
                    Image(systemName: "waveform")
                        .font(.system(size: 12, weight: .semibold))
                    Text(String(localized: "Deep dive"))
                        .font(.subheadline.weight(.semibold))
                        .lineLimit(1)
                }
                .foregroundStyle(VipiDesign.accent)
                .padding(.horizontal, 6)
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle())
            .accessibilityIdentifier("voice-practice-deep-dive")

            dismissButton
        }
        .padding(.horizontal, 20)
        .padding(.vertical, 16)
        .frame(maxWidth: .infinity, minHeight: 76)
        .background {
            ZStack(alignment: .top) {
                VipiDesign.canvas
                LinearGradient(
                    colors: feedbackWashColors,
                    startPoint: .top,
                    endPoint: .bottom
                )
                LivingAcousticWaveformCanvas(
                    rms: 0.08,
                    isActive: false,
                    reduceMotion: reduceMotion,
                    accentTint: toneColor
                )
                .opacity(0.24)
                Rectangle()
                    .fill(toneColor.opacity(0.34))
                    .frame(height: 0.75)
            }
            .ignoresSafeArea(edges: .bottom)
        }
    }

    private var dismissButton: some View {
        Button {
            controller.dismissAll()
        } label: {
            Image(systemName: "xmark")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(VipiDesign.ink.opacity(0.76))
                .frame(width: 40, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(String(localized: "Close"))
        .accessibilityIdentifier("voice-practice-close")
    }

    static func verdictLine(_ feedback: PronunciationV3Core.CoachFeedback) -> String {
        switch feedback.tone {
        case .clear:
            return String(localized: "Sounds clear")
        case .polishOne:
            if let word = feedback.focusWordText, !word.isEmpty {
                return String(format: String(localized: "Try \"%@\" again"), word)
            }
            return String(localized: "Try again")
        case .retryQuiet:
            return String(localized: "Try again")
        }
    }
}

private struct ViewportMirrorComposerHostModifier: ViewModifier {
    @State private var token = UUID()

    func body(content: Content) -> some View {
        content
            .onAppear { ViewportVoiceMirrorController.shared.registerComposerDock(token) }
            .onDisappear { ViewportVoiceMirrorController.shared.unregisterComposerDock(token) }
    }
}

extension View {
    /// Marks a conversation composer dock as actively owning the morphed full-width bottom bar
    /// so the root window overlay never double-renders the bar on top of it.
    func viewportMirrorComposerHost() -> some View {
        modifier(ViewportMirrorComposerHostModifier())
    }
}
