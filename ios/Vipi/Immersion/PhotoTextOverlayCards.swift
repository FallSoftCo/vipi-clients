import SwiftUI
import VipiCore

/// Tap-to-peek inspection card with original text, optional phonetic reading, and explicit Speaker button.
struct PhotoTextPeekCard: View {
    let item: ResolvedPhotoTextBlock
    let isSpeaking: Bool
    let showingReading: Bool
    let safeBounds: PhotoVisionRect
    let bottomMargin: CGFloat
    let onSpeak: () -> Void
    let onToggleReading: () -> Void
    let onClose: () -> Void

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        VStack(spacing: 0) {
            Spacer(minLength: 0)
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(verbatim: item.primaryText(showingReading: showingReading))
                            .font(.headline.weight(.semibold))
                            .foregroundStyle(.white)
                            .fixedSize(horizontal: false, vertical: true)

                        if let reading = item.reading, !reading.isEmpty, !showingReading {
                            Text(verbatim: reading)
                                .font(.footnote.weight(.medium))
                                .foregroundStyle(PhotoTextStyle.warmAccent)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    Spacer(minLength: 4)

                    if item.canSpeak {
                        Button(action: onSpeak) {
                            Image(systemName: isSpeaking ? "speaker.wave.2.fill" : "speaker.wave.2")
                                .font(.body.weight(.semibold))
                                .foregroundStyle(isSpeaking ? PhotoTextStyle.warmAccent : .white)
                                .symbolEffect(.variableColor.iterative, isActive: isSpeaking && !reduceMotion)
                                .frame(width: 44, height: 44)
                                .background(Color.white.opacity(0.12), in: Circle())
                        }
                        .buttonStyle(VipiPressStyle())
                        .accessibilityLabel(isSpeaking ? "Stop speaking" : "Listen")
                        .accessibilityIdentifier("photo-text-peek-speak")
                    }

                    Button(action: onClose) {
                        Image(systemName: "xmark")
                            .font(.footnote.weight(.semibold))
                            .foregroundStyle(.white.opacity(0.8))
                            .frame(minWidth: 44, minHeight: 44)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Dismiss text card")
                }

                if item.hasDistinctTranslation || item.knownText != nil {
                    Text(verbatim: item.revealText)
                        .font(.subheadline)
                        .foregroundStyle(.white.opacity(0.78))
                        .fixedSize(horizontal: false, vertical: true)
                }

                if item.hasReading {
                    Button(showingReading ? "Show native script" : "Show reading") {
                        VipiHaptics.scriptSwitchDoubleTap()
                        onToggleReading()
                    }
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(PhotoTextStyle.warmAccent)
                    .buttonStyle(.plain)
                }
            }
            .padding(14)
            .frame(maxWidth: CGFloat(min(460.0, safeBounds.width)), alignment: .leading)
            .background {
                ZStack {
                    RoundedRectangle(cornerRadius: 16, style: .continuous).fill(.ultraThinMaterial)
                    RoundedRectangle(cornerRadius: 16, style: .continuous).fill(PhotoTextStyle.peekTint)
                }
            }
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .strokeBorder(Color.white.opacity(0.20), lineWidth: 0.75)
            )
            .shadow(color: .black.opacity(0.45), radius: 14, y: 4)
            .padding(.horizontal, 16)
            .padding(.bottom, bottomMargin + 12)
        }
        .accessibilityIdentifier("photo-text-peek-card")
    }
}

/// Translucent bottom caption card for busy memes (`.peekCaption`), never painting opaque patches
/// across focal photographic detail. Supports Hold-to-Reveal and explicit Speaker playback.
struct PhotoTextMemeCaptionCard: View {
    let controller: PhotoTextOverlayController

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @GestureState private var isHolding = false

    private var showingOriginal: Bool {
        isHolding || controller.isHoldingRevealAll
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 8) {
                Text(showingOriginal ? "Original" : "Caption")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(PhotoTextStyle.warmAccent)
                    .textCase(.uppercase)
                    .tracking(0.4)
                Spacer(minLength: 4)
                if controller.canSpeakAny {
                    Button {
                        controller.speakAllBlocks(preferOriginal: showingOriginal)
                    } label: {
                        Image(systemName: controller.isSpeakingAll ? "speaker.wave.2.fill" : "speaker.wave.2")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(controller.isSpeakingAll ? PhotoTextStyle.warmAccent : .white)
                            .symbolEffect(
                                .variableColor.iterative, isActive: controller.isSpeakingAll && !reduceMotion
                            )
                            .frame(width: 44, height: 44)
                            .background(Color.white.opacity(0.12), in: Circle())
                    }
                    .buttonStyle(VipiPressStyle())
                    .accessibilityLabel(controller.isSpeakingAll ? "Stop speaking" : "Listen to caption")
                    .accessibilityIdentifier("photo-text-meme-speak")
                }
            }

            VStack(alignment: .leading, spacing: 6) {
                ForEach(controller.resolvedBlocks) { item in
                    let text = showingOriginal ? item.revealText : item.translatedText
                    Text(verbatim: text)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(showingOriginal ? .white.opacity(0.82) : .white)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }

            Text("Hold card to reveal original")
                .font(.caption2)
                .foregroundStyle(.white.opacity(0.62))
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .frame(maxWidth: 460, alignment: .leading)
        .background {
            ZStack {
                RoundedRectangle(cornerRadius: 16, style: .continuous).fill(.ultraThinMaterial)
                RoundedRectangle(cornerRadius: 16, style: .continuous).fill(PhotoTextStyle.peekTint)
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(
                    showingOriginal ? PhotoTextStyle.warmAccent.opacity(0.75) : Color.white.opacity(0.20),
                    lineWidth: showingOriginal ? 1.2 : 0.75)
        )
        .shadow(color: .black.opacity(0.42), radius: 12, y: 4)
        .simultaneousGesture(
            LongPressGesture(minimumDuration: 0.24)
                .sequenced(before: DragGesture(minimumDistance: 0))
                .updating($isHolding) { value, state, _ in
                    if case .second(true, _) = value {
                        state = true
                    }
                }
        )
        .onChange(of: isHolding) { _, holding in
            if holding { VipiHaptics.immersionRevealHold() }
        }
        .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade, value: showingOriginal)
        .accessibilityAction(named: Text(showingOriginal ? "Show translation" : "Show original")) {
            controller.isHoldingRevealAll.toggle()
        }
        .accessibilityIdentifier("photo-text-meme-caption-card")
    }
}

/// Calm non-blocking banner informing the user about unsupported scripts, empty OCR, or offline packs.
struct PhotoTextCalmNoticeBanner: View {
    let message: String
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "info.circle")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(PhotoTextStyle.warmAccent)
            Text(verbatim: message)
                .font(.footnote)
                .foregroundStyle(.white.opacity(0.92))
                .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 4)
            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(.white.opacity(0.72))
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Dismiss note")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .frame(maxWidth: 460, alignment: .leading)
        .background {
            ZStack {
                RoundedRectangle(cornerRadius: 14, style: .continuous).fill(.ultraThinMaterial)
                RoundedRectangle(cornerRadius: 14, style: .continuous).fill(Color.black.opacity(0.56))
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(Color.white.opacity(0.18), lineWidth: 0.75)
        )
        .accessibilityIdentifier("photo-text-calm-notice")
    }
}

enum PhotoTextStyle {
    static let warmAccent = Color(red: 0.96, green: 0.86, blue: 0.55)
    static let pillBorder = Color.white.opacity(0.18)
    static let peekTint = Color(red: 0.08, green: 0.08, blue: 0.09, opacity: 0.78)
    static let revealBackdrop = Color(red: 0.08, green: 0.08, blue: 0.10, opacity: 0.90)

    static func color(argb: UInt32) -> Color {
        let a = Double((argb >> 24) & 0xFF) / 255.0
        let r = Double((argb >> 16) & 0xFF) / 255.0
        let g = Double((argb >> 8) & 0xFF) / 255.0
        let b = Double(argb & 0xFF) / 255.0
        return Color(red: r, green: g, blue: b, opacity: a)
    }
}
