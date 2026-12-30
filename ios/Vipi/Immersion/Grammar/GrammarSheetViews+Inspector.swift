import SwiftUI
import VipiCore

/// Open, flat editorial word and concept breakdown sections for the full-screen grammar sheet.
struct GrammarTokenEntryInspectorCard: View {
    let token: UniversalToken
    let isSiblingPreview: Bool
    let isRTL: Bool
    let canSpeak: Bool
    let onBackFromSibling: () -> Void
    let onSpeakToken: (String) -> Void
    let onOpenSibling: (String) -> Void
    let onPushConcept: (String) -> Void

    @State private var showDeepNotes = false
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private var posFamily: GrammarPOSFamily {
        GrammarAnatomyPalette.family(for: token.primary?.pos ?? "")
    }
    private var accent: Color { GrammarAnatomyPalette.accentColor(for: posFamily) }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            if isSiblingPreview {
                Button(action: onBackFromSibling) {
                    Label("Back to word", systemImage: "chevron.backward")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
            }
            headerRow
            if let entry = token.primary {
                entryDetails(entry)
            } else {
                Text("No offline dictionary entry found for this word.")
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }
        }
        .padding(.vertical, 6)
        .frame(maxWidth: .infinity, alignment: .leading)
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
        .onChange(of: token.raw) { _, _ in
            showDeepNotes = false
        }
    }

    private var headerRow: some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Text(token.raw)
                        .font(.system(.largeTitle, design: isRTL ? .default : .serif).weight(.semibold))
                        .foregroundStyle(accent)
                    if let entry = token.primary {
                        GrammarPOSBadge(pos: entry.pos, family: posFamily)
                    }
                }
                if let reading = token.primary?.reading, !reading.isEmpty {
                    Text(reading)
                        .font(.subheadline)
                        .foregroundStyle(VipiPalette.color(.secondary))
                }
            }
            Spacer(minLength: 4)
            if canSpeak {
                Button {
                    onSpeakToken(token.raw)
                } label: {
                    Image(systemName: "speaker.wave.2")
                        .font(.body.weight(.medium))
                        .foregroundStyle(accent)
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(VipiPressStyle(scale: 0.94))
                .accessibilityLabel(String(format: String(localized: "Play %@"), token.raw))
            }
        }
    }

    static func shouldShowMorphemes(_ morphemes: [MorphemePiece], surface: String) -> Bool {
        if morphemes.count >= 2 { return true }
        guard let only = morphemes.first else { return false }
        let form = only.form.trimmingCharacters(in: .whitespacesAndNewlines)
        let raw = surface.trimmingCharacters(in: .whitespacesAndNewlines)
        return !form.isEmpty && form.caseInsensitiveCompare(raw) != .orderedSame
    }

    @ViewBuilder private func entryDetails(_ entry: UniversalEntry) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            if !entry.shortGloss.isEmpty {
                Text(entry.shortGloss)
                    .font(.title3.weight(.medium))
                    .foregroundStyle(VipiPalette.color(.ink))
            }
            if !entry.lemma.isEmpty && entry.lemma.caseInsensitiveCompare(token.raw) != .orderedSame {
                GrammarTransformationPill(lemma: entry.lemma, surface: token.raw, family: posFamily)
            } else if !entry.subpos.isEmpty {
                Text(entry.subpos)
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }
        }

        if Self.shouldShowMorphemes(entry.morphemes, surface: token.raw) {
            morphemeLegoStrip(entry.morphemes)
        }

        if !entry.features.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                Text("Grammar traits")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                GrammarFeatureChipGrid(features: entry.features, family: posFamily, isRTL: isRTL)
            }
        }

        if !entry.chars.isEmpty {
            characterCardsSection(entry.chars)
        }

        if !entry.rootSiblings.isEmpty {
            rootFamilySection(root: entry.root, siblings: entry.rootSiblings)
        }

        if !entry.conceptIds.isEmpty {
            conceptLinksRow(entry.conceptIds)
        }

        if hasDeepNotes(entry) {
            deepNotesDisclosure(entry)
        }
    }

    private func morphemeLegoStrip(_ morphemes: [MorphemePiece]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Word parts")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))
            GrammarFlowLayout(spacing: 8, lineSpacing: 10, isRTL: isRTL) {
                ForEach(Array(morphemes.enumerated()), id: \.offset) { idx, piece in
                    let pieceFamily = GrammarAnatomyPalette.family(forRole: piece.role, fallback: posFamily)
                    let pieceAccent = GrammarAnatomyPalette.accentColor(for: pieceFamily)
                    HStack(alignment: .top, spacing: 8) {
                        if idx > 0 {
                            Text("+")
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(VipiPalette.color(.secondary))
                                .padding(.top, 2)
                        }
                        VStack(alignment: .leading, spacing: 2) {
                            Text(piece.form)
                                .font(.body.weight(.semibold))
                                .foregroundStyle(pieceAccent)
                            Rectangle()
                                .fill(pieceAccent.opacity(0.6))
                                .frame(height: 1.5)
                            if !piece.gloss.isEmpty {
                                Text(piece.gloss)
                                    .font(.caption2)
                                    .foregroundStyle(VipiPalette.color(.ink))
                                    .lineLimit(1)
                            }
                            if !piece.role.isEmpty {
                                Text(piece.role)
                                    .font(.caption2)
                                    .foregroundStyle(VipiPalette.color(.secondary))
                                    .lineLimit(1)
                            }
                        }
                        .fixedSize(horizontal: true, vertical: false)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
    }

    private func characterCardsSection(_ chars: [CharBreakdown]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Characters")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))
            GrammarFlowLayout(spacing: 16, lineSpacing: 12, isRTL: isRTL) {
                ForEach(Array(chars.enumerated()), id: \.offset) { _, info in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(info.ch)
                            .font(.title2.weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.ink))
                        if !info.reading.isEmpty {
                            Text(info.reading)
                                .font(.caption.weight(.medium))
                                .foregroundStyle(accent)
                        }
                        if !info.meaning.isEmpty {
                            Text(info.meaning)
                                .font(.caption2)
                                .foregroundStyle(VipiPalette.color(.secondary))
                                .lineLimit(2)
                        }
                        if info.strokes > 0 {
                            Text("\(info.strokes) strokes")
                                .font(.caption2)
                                .foregroundStyle(VipiPalette.color(.secondary))
                        }
                    }
                    .padding(.bottom, 4)
                    .overlay(alignment: .bottom) {
                        Rectangle().fill(VipiPalette.color(.separator)).frame(height: 0.75)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
    }

    private func rootFamilySection(root: String, siblings: [RootSibling]) -> some View {
        let nounAccent = GrammarAnatomyPalette.accentColor(for: .noun)
        return VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text("Root family")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                if !root.isEmpty {
                    Text(root)
                        .font(.caption.weight(.bold))
                        .foregroundStyle(nounAccent)
                }
            }
            GrammarFlowLayout(spacing: 14, lineSpacing: 8, isRTL: isRTL) {
                ForEach(Array(siblings.enumerated()), id: \.offset) { _, sib in
                    Button {
                        onOpenSibling(sib.lemma)
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(sib.lemma)
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(nounAccent)
                            Text(sib.gloss)
                                .font(.caption2)
                                .foregroundStyle(VipiPalette.color(.secondary))
                                .lineLimit(1)
                        }
                        .padding(.vertical, 4)
                        .frame(minHeight: 44, alignment: .leading)
                        .overlay(alignment: .bottom) {
                            Rectangle().fill(nounAccent.opacity(0.3)).frame(height: 0.75)
                        }
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.96))
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
    }

    private func conceptLinksRow(_ conceptIds: [String]) -> some View {
        GrammarFlowLayout(spacing: 14, lineSpacing: 6) {
            ForEach(conceptIds, id: \.self) { cid in
                Button {
                    onPushConcept(cid)
                } label: {
                    Text(
                        cid.split(separator: ":").last.map(String.init)?.replacingOccurrences(of: "_", with: " ")
                            ?? cid
                    )
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(GrammarAnatomyPalette.accentColor(for: .phrase))
                    .underline()
                    .frame(minHeight: 44)
                }
                .buttonStyle(VipiPressStyle(scale: 0.96))
            }
        }
    }

    private func hasDeepNotes(_ entry: UniversalEntry) -> Bool {
        !entry.senses.isEmpty || !entry.cards.isEmpty || !entry.extraNote.isEmpty
            || !entry.wiktUsageNotes.isEmpty || !entry.wiktExample.isEmpty
            || !entry.wiktEtymology.isEmpty || !entry.sunMoonNote.isEmpty
    }

    private func deepNotesDisclosure(_ entry: UniversalEntry) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            Divider().overlay(VipiPalette.color(.separator))
            Button {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    showDeepNotes.toggle()
                }
            } label: {
                HStack(spacing: 8) {
                    Text("Notes & examples")
                        .font(.subheadline.weight(.semibold))
                    Spacer()
                    Image(systemName: showDeepNotes ? "chevron.up" : "chevron.down")
                        .font(.caption.weight(.semibold))
                }
                .foregroundStyle(VipiPalette.color(.action))
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(VipiPressStyle(scale: 0.98))
            .accessibilityIdentifier("grammar-deep-notes-toggle")

            if showDeepNotes {
                deepNotesContent(entry)
                    .transition(reduceMotion ? .opacity : .move(edge: .top).combined(with: .opacity))
            }
        }
    }

    @ViewBuilder private func deepNotesContent(_ entry: UniversalEntry) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            if !entry.senses.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Meanings")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.secondary))
                    ForEach(Array(entry.senses.enumerated()), id: \.offset) { idx, sense in
                        Text("\(idx + 1). \(sense)")
                            .font(.subheadline)
                            .foregroundStyle(VipiPalette.color(.ink))
                    }
                }
            }
            if !entry.wiktUsageNotes.isEmpty {
                noteSection(title: "Usage note", text: entry.wiktUsageNotes)
            }
            if !entry.extraNote.isEmpty {
                noteSection(title: "Note", text: entry.extraNote)
            }
            if !entry.sunMoonNote.isEmpty {
                noteSection(title: "Sound assimilation", text: entry.sunMoonNote)
            }
            if !entry.wiktExample.isEmpty {
                noteSection(title: "Example", text: entry.wiktExample)
            }
            if !entry.wiktEtymology.isEmpty {
                noteSection(title: "Origin", text: entry.wiktEtymology)
            }
            ForEach(entry.cards) { card in
                HStack(alignment: .top, spacing: 10) {
                    Rectangle().fill(accent.opacity(0.5)).frame(width: 2)
                    VStack(alignment: .leading, spacing: 4) {
                        Text(card.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.ink))
                        GrammarLinkedProseView(text: card.explanation, onOpenConcept: onPushConcept)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .padding(.top, 2)
    }

    private func noteSection(title: LocalizedStringKey, text: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Rectangle().fill(accent.opacity(0.45)).frame(width: 2)
            VStack(alignment: .leading, spacing: 3) {
                Text(title)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                GrammarLinkedProseView(
                    text: text,
                    baseFont: .subheadline,
                    baseColor: VipiPalette.color(.ink),
                    onOpenConcept: onPushConcept
                )
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct GrammarConceptInspectorCard: View {
    let concept: ConceptNode
    let crossLangRows: [CrossLangRow]
    let onPopConcept: () -> Void
    let onPushConcept: (String) -> Void

    private var plum: Color { GrammarAnatomyPalette.accentColor(for: .phrase) }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Button(action: onPopConcept) {
                    Label("Back", systemImage: "chevron.backward")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
                Spacer()
            }
            Text(concept.localTerm.isEmpty ? concept.title : "\(concept.title) (\(concept.localTerm))")
                .font(.system(.title2, design: .serif).weight(.semibold))
                .foregroundStyle(VipiPalette.color(.ink))
            GrammarLinkedProseView(text: concept.plainDef, onOpenConcept: onPushConcept)
            if !concept.example.isEmpty {
                HStack(alignment: .top, spacing: 10) {
                    Rectangle().fill(plum).frame(width: 2.5)
                    GrammarLinkedProseView(
                        text: concept.example,
                        baseFont: .subheadline,
                        baseColor: VipiPalette.color(.ink),
                        onOpenConcept: onPushConcept
                    )
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.vertical, 2)
            }
            if !crossLangRows.isEmpty {
                Divider().overlay(VipiPalette.color(.separator))
                VStack(alignment: .leading, spacing: 10) {
                    Text("Across languages")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.secondary))
                    ForEach(Array(crossLangRows.enumerated()), id: \.offset) { idx, row in
                        VStack(alignment: .leading, spacing: 3) {
                            HStack(alignment: .firstTextBaseline, spacing: 8) {
                                Text(row.lang.uppercased())
                                    .font(.caption2.weight(.bold))
                                    .foregroundStyle(plum)
                                Text(row.form)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiPalette.color(.ink))
                            }
                            Text("\(row.gloss) — \(row.note)")
                                .font(.caption)
                                .foregroundStyle(VipiPalette.color(.secondary))
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        if idx < crossLangRows.count - 1 {
                            Divider().overlay(VipiPalette.color(.separator).opacity(0.6))
                        }
                    }
                }
            }
        }
        .padding(.vertical, 6)
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct GrammarLinkedProseView: View {
    let text: String
    var baseFont: Font = .subheadline
    var baseColor: Color = VipiPalette.color(.ink)
    let onOpenConcept: (String) -> Void

    var body: some View {
        let attributed = GrammarSheetView.buildStyledAttributedProse(
            text,
            baseFont: baseFont,
            baseColor: baseColor,
            linkColor: VipiPalette.color(.action)
        )
        return Text(attributed)
            .tint(VipiPalette.color(.action))
            .fixedSize(horizontal: false, vertical: true)
            .environment(
                \.openURL,
                OpenURLAction { url in
                    if let cid = GrammarConceptURL.parseConceptID(from: url) {
                        onOpenConcept(cid)
                        return .handled
                    }
                    return .discarded
                }
            )
    }
}
