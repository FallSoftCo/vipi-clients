import SwiftUI

/// A passively encountered target-language word ready for gentle active production in Floor `-1` `"Me"`.
/// Strictly local and zero-LLM: surfaced from encrypted `SpacedExposureStore` (`count >= 5`, `producedCount == 0`).
struct MeProductionPromptWord: Identifiable, Equatable, Sendable {
    let lemma: String
    let knownHint: String?
    let seenCount: Int

    var id: String { lemma }
}

/// Host-injected passive→active reflection hook keeping `MeBot` strictly DAG-clean from `Immersion`.
struct MeProductionReflectionConfig: Sendable {
    let words: [MeProductionPromptWord]
    let onNoteCommitted: @MainActor @Sendable (String) -> Void
}

/// Deterministic composer insertion policy shared with Android (`insertMeReflectionWord`).
enum MeProductionReflectionPolicy {
    nonisolated static func insertWord(_ word: String, into draft: String) -> String {
        let cleanWord = word.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !cleanWord.isEmpty else { return draft }
        if draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            return cleanWord + " "
        }
        let needsSpace = !(draft.last?.isWhitespace ?? true)
        return needsSpace ? draft + " " + cleanWord + " " : draft + cleanWord + " "
    }
}

/// Calm editorial reflection strip mounted directly above the `"Me"` floating composer.
/// Never shows guilt metrics, streaks, or LLM text—only 1–3 words already read in real chats.
struct MeProductionReflectionStrip: View {
    let words: [MeProductionPromptWord]
    let colors: MeThemeResolvedColors
    let onSelectWord: (String) -> Void
    let onDismiss: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Text("Try using a word you’ve seen")
                    .font(.caption.weight(.medium))
                    .foregroundStyle(colors.secondaryInk)
                Spacer(minLength: 4)
                Button(action: onDismiss) {
                    Image(systemName: "xmark")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(colors.secondaryInk)
                        .frame(width: 28, height: 28)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Dismiss word prompt"))
                .accessibilityIdentifier("me-production-prompt-dismiss")
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(words.prefix(3)) { word in
                        Button {
                            VipiHaptics.selectionChanged()
                            onSelectWord(word.lemma)
                        } label: {
                            HStack(spacing: 5) {
                                Text(verbatim: word.lemma)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(colors.ink)
                                if let hint = word.knownHint, !hint.isEmpty, hint != word.lemma {
                                    Text(verbatim: "· \(hint)")
                                        .font(.caption)
                                        .foregroundStyle(colors.secondaryInk)
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 7)
                            .frame(minHeight: 36)
                            .background(colors.surface.opacity(0.94), in: Capsule())
                            .overlay(Capsule().stroke(colors.separator.opacity(0.75), lineWidth: 1))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(
                            Text(
                                String(
                                    format: String(localized: "Use %1$@ in your note"),
                                    word.lemma
                                )
                            )
                        )
                        .accessibilityIdentifier("me-production-chip-\(word.lemma)")
                    }
                }
            }
        }
        .padding(.horizontal, 18)
        .padding(.top, 4)
        .padding(.bottom, 2)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("me-production-reflection-strip")
    }
}
