import SwiftUI
import VipiCore

/// Immutable read-aloud teleprompter payload captured from `LiveComposerLens` when the learner
/// taps "Say it" to speak their translated target-language line into a voice note.
struct VoiceTeleprompterSnapshot: Equatable, Sendable {
    let targetText: String
    let readingGuide: String?
    let targetLanguage: String
    let isReverseMeaningCheck: Bool
}

/// Calm, compact target-language teleprompter pinned directly above the inline voice recorder
/// waveform so learners can read their translated line aloud without leaving the chat.
struct VoiceTeleprompterBanner: View {
    let snapshot: VoiceTeleprompterSnapshot
    let onDismiss: () -> Void

    @Environment(\.dynamicTypeSize) private var typeSize

    private var baseDirection: LayoutDirection {
        ImmersionBidi.baseWritingDirection(
            for: snapshot.targetLanguage,
            text: snapshot.targetText
        ) == .rightToLeft ? .rightToLeft : .leftToRight
    }

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .leading, spacing: 3) {
                Label(String(localized: "Read aloud"), systemImage: "text.bubble")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(VipiDesign.practiceInk.opacity(0.82))

                Text(verbatim: snapshot.targetText)
                    .font(
                        ArabicTypography.dynamicFont(
                            textStyle: .callout,
                            typeSize: typeSize,
                            for: snapshot.targetText,
                            language: snapshot.targetLanguage
                        )
                    )
                    .lineSpacing(
                        ArabicTypography.lineSpacing(
                            base: 1,
                            for: snapshot.targetText,
                            language: snapshot.targetLanguage
                        )
                    )
                    .foregroundStyle(VipiDesign.practiceInk)
                    .environment(\.layoutDirection, baseDirection)
                    .lineLimit(3)
                    .fixedSize(horizontal: false, vertical: true)

                if let reading = snapshot.readingGuide,
                    !reading.isEmpty,
                    reading != snapshot.targetText
                {
                    Text(verbatim: reading)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(2)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .frame(width: 28, height: 28)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(String(localized: "Hide read-aloud prompt"))
            .accessibilityIdentifier("voice-teleprompter-dismiss")
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(VipiDesign.practiceFill.opacity(0.22), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.practiceInk.opacity(0.18), lineWidth: 0.75)
        )
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("voice-teleprompter-banner")
    }
}
