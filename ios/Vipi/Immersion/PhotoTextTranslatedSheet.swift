import SwiftUI
import UIKit
import VipiCore

/// Calm reading-order sheet for dense menus and overflowing documents (`.sheet` scene route).
/// Prevents overlapping inline boxes by presenting each OCR block cleanly in Vipi's Guava/ink
/// palette with zero-CLS Hold-to-Reveal and explicit Speaker playback buttons.
struct PhotoTextTranslatedSheet: View {
    let controller: PhotoTextOverlayController

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        NavigationStack {
            ZStack(alignment: .top) {
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 14) {
                        headerHintRow

                        if let notice = controller.calmNotice, !notice.isEmpty {
                            HStack(alignment: .top, spacing: 8) {
                                Image(systemName: "info.circle")
                                    .font(.footnote.weight(.semibold))
                                    .foregroundStyle(VipiDesign.accent)
                                Text(verbatim: notice)
                                    .font(.footnote)
                                    .foregroundStyle(VipiDesign.secondary)
                                    .fixedSize(horizontal: false, vertical: true)
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12))
                            .overlay(
                                RoundedRectangle(cornerRadius: 12).strokeBorder(VipiDesign.separator, lineWidth: 1))
                        }

                        ForEach(controller.resolvedBlocks) { item in
                            PhotoTextSheetRow(
                                item: item,
                                showingOriginal: controller.isHoldingRevealAll,
                                showingReading: controller.showingReadingBlockIDs.contains(item.id),
                                isSpeaking: controller.isSpeakingBlock(item.id),
                                onSpeak: {
                                    controller.speakBlock(item, preferOriginal: controller.isHoldingRevealAll)
                                },
                                onToggleReading: {
                                    controller.toggleReading(for: item.id)
                                }
                            )
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.top, 12)
                    .padding(.bottom, 32)
                }
                .background(VipiDesign.canvas)
                .background {
                    PhotoSheetHoldRevealSurface { revealing in
                        if controller.isHoldingRevealAll != revealing {
                            if revealing { VipiHaptics.immersionRevealHold() }
                            controller.isHoldingRevealAll = revealing
                        }
                    }
                }
                .onScrollPhaseChange { _, phase in
                    if phase.isScrolling, controller.isHoldingRevealAll {
                        controller.isHoldingRevealAll = false
                    }
                }
                .accessibilityAction(
                    named: Text(controller.isHoldingRevealAll ? "Show translation" : "Show original")
                ) {
                    controller.isHoldingRevealAll.toggle()
                }

                if controller.isHoldingRevealAll {
                    HStack(spacing: 6) {
                        Image(systemName: "eye")
                            .font(.caption.weight(.semibold))
                        Text("Original")
                            .font(.caption.weight(.semibold))
                    }
                    .foregroundStyle(VipiDesign.ink)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(VipiDesign.surface, in: Capsule())
                    .overlay(Capsule().strokeBorder(VipiDesign.separator, lineWidth: 1))
                    .shadow(color: .black.opacity(0.08), radius: 6, y: 2)
                    .padding(.top, 8)
                    .allowsHitTesting(false)
                    .transition(reduceMotion ? .opacity : .opacity.combined(with: .scale(scale: 0.94)))
                }
            }
            .animation(
                reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade,
                value: controller.isHoldingRevealAll
            )
            .navigationTitle("Translated text")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    if controller.canSpeakAny {
                        Button {
                            controller.speakAllBlocks(preferOriginal: controller.isHoldingRevealAll)
                        } label: {
                            Label(
                                controller.isSpeakingAll ? "Stop" : "Listen",
                                systemImage: controller.isSpeakingAll ? "speaker.wave.2.fill" : "speaker.wave.2"
                            )
                            .labelStyle(.titleAndIcon)
                            .font(.subheadline.weight(.semibold))
                        }
                        .tint(VipiDesign.accent)
                        .accessibilityIdentifier("photo-text-sheet-speak-all")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done") {
                        dismiss()
                    }
                    .fontWeight(.semibold)
                    .accessibilityIdentifier("photo-text-sheet-done")
                }
            }
        }
        .preferredColorScheme(nil)
        .onDisappear {
            controller.isHoldingRevealAll = false
        }
    }

    private var headerHintRow: some View {
        HStack(spacing: 8) {
            if controller.isTranslating && controller.translatedCount < controller.totalContentBlocks {
                ProgressView()
                    .controlSize(.mini)
                Text("Translating on device · \(controller.translatedCount)/\(controller.totalContentBlocks)")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            } else {
                Text("Hold anywhere to reveal original")
                    .font(.caption)
                    .foregroundStyle(VipiDesign.secondary)
            }
            Spacer(minLength: 0)
        }
    }
}

private struct PhotoTextSheetRow: View {
    let item: ResolvedPhotoTextBlock
    let showingOriginal: Bool
    let showingReading: Bool
    let isSpeaking: Bool
    let onSpeak: () -> Void
    let onToggleReading: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                ZeroShiftSheetText(
                    primary: item.primaryText(showingReading: showingReading),
                    reveal: item.revealText,
                    showingReveal: showingOriginal)

                if let reading = item.reading, !reading.isEmpty, !showingReading, !showingOriginal {
                    Button(action: onToggleReading) {
                        Text(verbatim: reading)
                            .font(.footnote.weight(.medium))
                            .foregroundStyle(VipiDesign.accent)
                            .multilineTextAlignment(.leading)
                    }
                    .buttonStyle(.plain)
                }
            }

            if item.canSpeak {
                Button(action: onSpeak) {
                    Image(systemName: isSpeaking ? "speaker.wave.2.fill" : "speaker.wave.2")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(isSpeaking ? VipiDesign.accent : VipiDesign.secondary)
                        .symbolEffect(.variableColor.iterative, isActive: isSpeaking && !reduceMotion)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle())
                .accessibilityLabel(isSpeaking ? "Stop speaking" : "Listen")
                .accessibilityIdentifier("photo-text-sheet-speak-\(item.id)")
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(
                    isSpeaking ? VipiDesign.accent.opacity(0.65) : VipiDesign.separator,
                    lineWidth: isSpeaking ? 1.25 : 1)
        )
    }
}

/// Reserves `max(height(primary), height(reveal))` so Hold-to-Reveal crossfades in place with zero CLS.
private struct ZeroShiftSheetText: View {
    let primary: String
    let reveal: String
    let showingReveal: Bool

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.dynamicTypeSize) private var typeSize

    private var activeText: String {
        showingReveal ? reveal : primary
    }

    private func font(for value: String) -> Font {
        ArabicTypography.dynamicFont(textStyle: .body, typeSize: typeSize, for: value)
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            Text(verbatim: primary)
                .font(font(for: primary))
                .lineSpacing(ArabicTypography.lineSpacing(base: 4, for: primary))
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .opacity(0)
                .accessibilityHidden(true)

            Text(verbatim: reveal)
                .font(font(for: reveal))
                .lineSpacing(ArabicTypography.lineSpacing(base: 4, for: reveal))
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .opacity(0)
                .accessibilityHidden(true)

            Text(verbatim: activeText)
                .font(font(for: activeText))
                .lineSpacing(ArabicTypography.lineSpacing(base: 4, for: activeText))
                .foregroundStyle(showingReveal ? VipiDesign.secondary : VipiDesign.ink)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .contentTransition(.opacity)
                .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: activeText)
        }
    }
}

/// Scoped UIKit long-press recognizer for Hold-to-Reveal inside the Translated Text sheet.
/// Never blocks vertical scrolling, ignores buttons/toolbars, and releases immediately on lift.
private struct PhotoSheetHoldRevealSurface: UIViewRepresentable {
    let onRevealChanged: @MainActor (Bool) -> Void

    func makeUIView(context: Context) -> CaptureView {
        CaptureView(onRevealChanged: onRevealChanged)
    }

    func updateUIView(_ uiView: CaptureView, context: Context) {
        uiView.onRevealChanged = onRevealChanged
    }

    static func dismantleUIView(_ uiView: CaptureView, coordinator: ()) {
        uiView.detach()
    }

    @MainActor final class CaptureView: UIView, UIGestureRecognizerDelegate {
        var onRevealChanged: @MainActor (Bool) -> Void
        private weak var installedWindow: UIWindow?
        private lazy var holdRecognizer = UILongPressGestureRecognizer(target: self, action: #selector(handleHold(_:)))

        init(onRevealChanged: @escaping @MainActor (Bool) -> Void) {
            self.onRevealChanged = onRevealChanged
            super.init(frame: .zero)
            isUserInteractionEnabled = false
        }

        required init?(coder: NSCoder) { fatalError("Not a storyboard view") }

        override func didMoveToWindow() {
            super.didMoveToWindow()
            detach()
            guard let window else { return }
            holdRecognizer.minimumPressDuration = 0.28
            holdRecognizer.allowableMovement = 10
            holdRecognizer.cancelsTouchesInView = false
            holdRecognizer.delegate = self
            window.addGestureRecognizer(holdRecognizer)
            installedWindow = window
        }

        func detach() {
            installedWindow?.removeGestureRecognizer(holdRecognizer)
            installedWindow = nil
            onRevealChanged(false)
        }

        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldReceive touch: UITouch) -> Bool {
            guard !UIAccessibility.isVoiceOverRunning,
                let window = installedWindow, !isHidden, alpha > 0, bounds.width > 0, bounds.height > 0,
                convert(bounds, to: window).contains(touch.location(in: window))
            else { return false }
            var candidate = touch.view
            while let view = candidate {
                if view is UIControl
                    || (view.isAccessibilityElement && view.accessibilityTraits.contains(.button))
                    || view is UINavigationBar || view is UIToolbar
                {
                    return false
                }
                candidate = view.superview
            }
            return true
        }

        func gestureRecognizer(
            _ gestureRecognizer: UIGestureRecognizer,
            shouldRecognizeSimultaneouslyWith otherGestureRecognizer: UIGestureRecognizer
        ) -> Bool {
            true
        }

        @objc private func handleHold(_ gesture: UILongPressGestureRecognizer) {
            switch gesture.state {
            case .began:
                onRevealChanged(true)
            case .ended, .cancelled, .failed:
                onRevealChanged(false)
            default:
                break
            }
        }
    }
}
