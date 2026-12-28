import SwiftUI
import VipiCore

/// Presentation target for the `2×` full-screen offline grammar sheet launched from Floor `-1` `"Me"`.
struct MeGrammarSheetTarget: Identifiable, Equatable {
    let id: String
    let text: String
    let language: String
}

/// Renders a Floor `-1` `"Me"` journal note with `0× ↔ 1× ↔ 2×` offline Grammar pinch-to-zoom.
/// Lives in `App/` so `MeBot/` stays free of `Immersion/` and `Pronunciation/` dependencies.
struct MeJournalGrammarNoteView: View {
    let entry: MeTimelineEntry
    let colors: MeThemeResolvedColors
    let targetLanguage: String
    let knownLanguage: String
    let allowCellularDownloads: Bool
    @Binding var inlineGrammarEntryID: String?
    @Binding var grammarSheetTarget: MeGrammarSheetTarget?
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    var body: some View {
        let resolvedGrammar = GrammarLanguageDetector.resolveTarget(
            rawText: entry.text,
            targetLanguage: targetLanguage,
            knownLanguage: knownLanguage
        )
        let isInlineOpen = inlineGrammarEntryID == entry.id && resolvedGrammar != nil
        let isFullOpen = grammarSheetTarget?.id == entry.id
        let zoomLevel: GrammarZoomLevel =
            isFullOpen ? .fullSheet : (isInlineOpen ? .inlineGloss : .resting)

        Group {
            if isInlineOpen, let resolved = resolvedGrammar {
                GrammarZoomInlineView(
                    text: resolved.text,
                    language: resolved.language.rawValue,
                    messageID: "me-\(entry.id)",
                    allowCellularDownloads: allowCellularDownloads,
                    onExpandFull: {
                        grammarSheetTarget = MeGrammarSheetTarget(
                            id: entry.id,
                            text: resolved.text,
                            language: resolved.language.rawValue
                        )
                    },
                    onCollapse: {
                        withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion) {
                            if inlineGrammarEntryID == entry.id {
                                inlineGrammarEntryID = nil
                            }
                        }
                    }
                )
            } else {
                Text(verbatim: entry.text)
                    .font(.system(size: 17, design: .serif))
                    .lineSpacing(5)
                    .foregroundStyle(colors.ink)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
        .grammarPinchZoom(
            level: zoomLevel,
            isAvailable: resolvedGrammar != nil,
            onExpandInline: {
                inlineGrammarEntryID = entry.id
            },
            onExpandFull: {
                guard let resolved = resolvedGrammar else { return }
                inlineGrammarEntryID = entry.id
                grammarSheetTarget = MeGrammarSheetTarget(
                    id: entry.id,
                    text: resolved.text,
                    language: resolved.language.rawValue
                )
            },
            onCollapseInline: {
                if inlineGrammarEntryID == entry.id {
                    inlineGrammarEntryID = nil
                }
            },
            onCollapseFull: {
                if grammarSheetTarget?.id == entry.id {
                    grammarSheetTarget = nil
                }
            }
        )
    }
}
