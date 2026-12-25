import SwiftUI
import VipiCore

/// Single unified `LiveComposerLens` top strip (`38 pt`) seated directly above Vipi's Wave 1 key rows.
///
/// Enforces the strict single-strip invariant:
/// - In `.candidates` mode, renders the language toggle pill, optional phonetic hints toggle, and up
///   to 3 quiet inline word/transliteration suggestions.
/// - In `.liveLensPreview` mode, transitions in place inside the exact same `38 pt` strip to display
///   the target-language preview — zero stacked dual toolbars, zero nested cards, zero AI-isms.
struct LiveComposerLensView: View {
    static let stripHeight: CGFloat = 38

    let stripState: UnifiedComposerStripState
    let onToggleLanguage: () -> Void
    let onTogglePhoneticHints: () -> Void
    let onSelectCandidate: (String) -> Void
    let onTapLensPreview: () -> Void

    @Environment(\.dynamicTypeSize) private var typeSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        if stripState.stripCount > 0 && stripState.mode != .hiddenByOsFallback {
            stripBody
        }
    }

    private var stripBody: some View {
        VStack(spacing: 0) {
            HStack(spacing: 6) {
                languagePillButton

                if stripState.showPhoneticHintToggle {
                    phoneticHintsButton
                }

                if stripState.mode == .liveLensPreview, let preview = stripState.lensPreview {
                    lensPreviewBand(preview)
                        .transition(.opacity)
                } else {
                    candidatesBand
                        .transition(.opacity)
                }
            }
            .padding(.horizontal, 8)
            .frame(maxWidth: .infinity)
            .frame(height: Self.stripHeight - 1)

            Rectangle()
                .fill(VipiDesign.separator)
                .frame(height: 1)
        }
        .frame(height: Self.stripHeight)
        .background(VipiDesign.surface)
        .animation(
            reduceMotion ? VipiMotion.reducedFade : VipiMotion.inkCrossfade,
            value: stripState.mode
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("vipi-keyboard-unified-lens-strip")
    }

    private var languagePillButton: some View {
        let labelText = stripState.languagePillLabel
        return Button(action: onToggleLanguage) {
            Text(verbatim: labelText)
                .font(.caption.weight(.medium))
                .foregroundStyle(stripState.isPracticeActive ? VipiDesign.practiceInk : VipiDesign.ink)
                .lineLimit(1)
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(
                    stripState.isPracticeActive
                        ? VipiDesign.practiceFill.opacity(0.36)
                        : VipiDesign.subdued,
                    in: RoundedRectangle(cornerRadius: 11)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 11)
                        .strokeBorder(
                            stripState.isPracticeActive
                                ? VipiDesign.practiceInk.opacity(0.22)
                                : VipiDesign.separator,
                            lineWidth: 1
                        )
                )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel(
            String(
                format: String(localized: "Switch keyboard language, %1$@"),
                labelText
            )
        )
        .accessibilityIdentifier("vipi-keyboard-lang-pill")
    }

    private var phoneticHintsButton: some View {
        let enabled = stripState.phoneticHintsEnabled
        let title = String(localized: "Phonetic hints")
        let stateLabel =
            enabled
            ? String(localized: "Phonetic key hints on")
            : String(localized: "Phonetic key hints off")
        return Button(action: onTogglePhoneticHints) {
            Text(verbatim: "ab")
                .font(.caption2.weight(enabled ? .semibold : .regular))
                .foregroundStyle(enabled ? VipiDesign.ink : VipiDesign.secondary.opacity(0.65))
                .padding(.horizontal, 8)
                .padding(.vertical, 5)
                .background(
                    enabled ? VipiDesign.subdued : VipiDesign.canvas,
                    in: RoundedRectangle(cornerRadius: 9)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 9)
                        .strokeBorder(VipiDesign.separator, lineWidth: 1)
                )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel("\(title): \(stateLabel)")
        .accessibilityIdentifier("vipi-keyboard-phonetic-toggle")
    }

    private var candidatesBand: some View {
        let items = Array(stripState.candidates.prefix(3))
        return HStack(spacing: 0) {
            ForEach(Array(items.enumerated()), id: \.offset) { idx, candidate in
                if idx > 0 {
                    Rectangle()
                        .fill(VipiDesign.separator)
                        .frame(width: 1, height: 18)
                }
                Button {
                    onSelectCandidate(candidate)
                } label: {
                    Text(verbatim: candidate)
                        .font(
                            ArabicTypography.dynamicFont(
                                textStyle: .subheadline,
                                weight: idx == 0 ? .medium : .regular,
                                typeSize: typeSize,
                                for: candidate,
                                language: stripState.activeLanguageCode
                            )
                        )
                        .foregroundStyle(idx == 0 ? VipiDesign.ink : VipiDesign.secondary)
                        .lineLimit(1)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                        .padding(.horizontal, 6)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("vipi-keyboard-candidate-\(idx)")
            }
        }
        .environment(\.layoutDirection, stripState.isRtl ? .rightToLeft : .leftToRight)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityIdentifier("vipi-keyboard-candidates-row")
    }

    private func lensPreviewBand(_ preview: UnifiedStripPreviewPayload) -> some View {
        let isPreviewRtl =
            ImmersionBidi.isRTL(language: preview.spokenLanguage) || stripState.isRtl
        let showOrig = String(localized: "Show typed text")
        return Button(action: onTapLensPreview) {
            Text(verbatim: preview.displayText)
                .font(
                    ArabicTypography.dynamicFont(
                        textStyle: .subheadline,
                        weight: .medium,
                        typeSize: typeSize,
                        for: preview.displayText,
                        language: preview.spokenLanguage
                    )
                )
                .foregroundStyle(VipiDesign.practiceInk)
                .lineLimit(1)
                .frame(
                    maxWidth: .infinity,
                    alignment: isPreviewRtl ? .trailing : .leading
                )
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(
                    VipiDesign.practiceFill.opacity(0.18),
                    in: RoundedRectangle(cornerRadius: 10)
                )
        }
        .buttonStyle(.plain)
        .environment(\.layoutDirection, isPreviewRtl ? .rightToLeft : .leftToRight)
        .accessibilityLabel("\(preview.displayText). \(showOrig)")
        .accessibilityIdentifier("vipi-keyboard-inline-lens-preview")
    }
}
