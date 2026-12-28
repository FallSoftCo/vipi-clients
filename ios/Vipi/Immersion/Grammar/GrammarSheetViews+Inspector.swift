import SwiftUI
import VipiCore

/// Visual Word Anatomy Studio Card and Concept Graph card for the `2×` full-screen Grammar Lens.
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
                Text("No offline dictionary entry found for this token.")
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(alignment: .top) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(accent)
                .frame(height: 3)
                .padding(.horizontal, 18)
        }
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(GrammarAnatomyPalette.borderColor(for: posFamily), lineWidth: 1)
        )
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
        .onChange(of: token.raw) { _, _ in
            showDeepNotes = false
        }
    }

    private var headerRow: some View {
        HStack(alignment: .center, spacing: 10) {
            VStack(alignment: .leading, spacing: 4) {
                HStack(alignment: .center, spacing: 8) {
                    Text(token.raw)
                        .font(.system(.title, design: isRTL ? .default : .serif).weight(.bold))
                        .foregroundStyle(VipiPalette.color(.ink))
                    if let entry = token.primary {
                        GrammarPOSBadge(pos: entry.pos, family: posFamily)
                    }
                }
                if let reading = token.primary?.reading, !reading.isEmpty {
                    Text(reading)
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(VipiPalette.color(.secondary))
                }
            }
            Spacer(minLength: 4)
            if canSpeak {
                Button {
                    onSpeakToken(token.raw)
                } label: {
                    Image(systemName: "speaker.wave.2.fill")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(accent)
                        .frame(width: 44, height: 44)
                        .background(GrammarAnatomyPalette.chipBackground(for: posFamily), in: Circle())
                        .overlay(Circle().strokeBorder(GrammarAnatomyPalette.borderColor(for: posFamily), lineWidth: 1))
                }
                .buttonStyle(VipiPressStyle(scale: 0.94))
                .accessibilityLabel(String(format: String(localized: "Play %@"), token.raw))
            }
        }
    }

    @ViewBuilder private func entryDetails(_ entry: UniversalEntry) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if !entry.shortGloss.isEmpty {
                Text(entry.shortGloss)
                    .font(.headline.weight(.semibold))
                    .foregroundStyle(accent)
            }
            if !entry.lemma.isEmpty && entry.lemma.caseInsensitiveCompare(token.raw) != .orderedSame {
                GrammarTransformationPill(lemma: entry.lemma, surface: token.raw, family: posFamily)
            } else if !entry.subpos.isEmpty {
                Text(entry.subpos)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(VipiPalette.color(.secondary))
            }
        }

        if !entry.morphemes.isEmpty {
            morphemeLegoStrip(entry.morphemes)
        }

        if !entry.features.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text("Grammar traits")
                    .font(.caption.weight(.bold))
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
            Text("Word building blocks")
                .font(.caption.weight(.bold))
                .foregroundStyle(VipiPalette.color(.secondary))
            GrammarFlowLayout(spacing: 4, lineSpacing: 8, isRTL: isRTL) {
                ForEach(Array(morphemes.enumerated()), id: \.offset) { idx, piece in
                    let pieceFamily = GrammarAnatomyPalette.family(forRole: piece.role, fallback: posFamily)
                    let pieceAccent = GrammarAnatomyPalette.accentColor(for: pieceFamily)
                    HStack(spacing: 4) {
                        if idx > 0 {
                            Text("+")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(VipiPalette.color(.secondary))
                                .padding(.horizontal, 1)
                        }
                        VStack(spacing: 2) {
                            Text(piece.form)
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(VipiPalette.color(.ink))
                            if !piece.gloss.isEmpty {
                                Text(piece.gloss)
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(pieceAccent)
                                    .lineLimit(1)
                            }
                            if !piece.role.isEmpty {
                                Text(piece.role.uppercased())
                                    .font(.system(size: 9, weight: .bold))
                                    .foregroundStyle(VipiPalette.color(.secondary))
                                    .lineLimit(1)
                            }
                        }
                        .padding(.horizontal, 10)
                        .padding(.vertical, 7)
                        .background(
                            GrammarAnatomyPalette.chipBackground(for: pieceFamily),
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                        .overlay(alignment: .bottom) {
                            RoundedRectangle(cornerRadius: 1, style: .continuous)
                                .fill(pieceAccent)
                                .frame(height: 2)
                                .padding(.horizontal, 6)
                                .padding(.bottom, 2)
                        }
                        .overlay(
                            RoundedRectangle(cornerRadius: 10, style: .continuous)
                                .strokeBorder(GrammarAnatomyPalette.borderColor(for: pieceFamily), lineWidth: 0.9)
                        )
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
    }

    private func characterCardsSection(_ chars: [CharBreakdown]) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text("Characters")
                .font(.caption.weight(.bold))
                .foregroundStyle(VipiPalette.color(.secondary))
            GrammarFlowLayout(spacing: 8, lineSpacing: 8, isRTL: isRTL) {
                ForEach(Array(chars.enumerated()), id: \.offset) { _, info in
                    VStack(spacing: 3) {
                        Text(info.ch)
                            .font(.title2.weight(.bold))
                            .foregroundStyle(VipiPalette.color(.ink))
                        if !info.reading.isEmpty {
                            Text(info.reading)
                                .font(.caption2.weight(.bold))
                                .foregroundStyle(accent)
                        }
                        if !info.meaning.isEmpty {
                            Text(info.meaning)
                                .font(.caption2)
                                .foregroundStyle(VipiPalette.color(.secondary))
                                .lineLimit(2)
                                .multilineTextAlignment(.center)
                        }
                        if info.strokes > 0 {
                            Text("\(info.strokes) strokes")
                                .font(.system(size: 9, weight: .semibold))
                                .foregroundStyle(VipiPalette.color(.secondary))
                        }
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .frame(minWidth: 72)
                    .background(VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(VipiPalette.color(.separator), lineWidth: 0.9)
                    )
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
    }

    private func rootFamilySection(root: String, siblings: [RootSibling]) -> some View {
        let nounAccent = GrammarAnatomyPalette.accentColor(for: .noun)
        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Text("Root family")
                    .font(.caption.weight(.bold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                if !root.isEmpty {
                    Text(root)
                        .font(.caption.weight(.bold))
                        .foregroundStyle(nounAccent)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 2)
                        .background(GrammarAnatomyPalette.chipBackground(for: .noun), in: Capsule())
                }
            }
            GrammarFlowLayout(spacing: 8, lineSpacing: 8, isRTL: isRTL) {
                ForEach(Array(siblings.enumerated()), id: \.offset) { _, sib in
                    Button {
                        onOpenSibling(sib.lemma)
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(sib.lemma)
                                .font(.subheadline.weight(.bold))
                                .foregroundStyle(VipiPalette.color(.ink))
                            Text(sib.gloss)
                                .font(.caption2)
                                .foregroundStyle(VipiPalette.color(.secondary))
                                .lineLimit(1)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 7)
                        .frame(minHeight: 44)
                        .background(
                            VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(GrammarAnatomyPalette.borderColor(for: .noun), lineWidth: 0.9)
                        )
                    }
                    .buttonStyle(VipiPressStyle(scale: 0.96))
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
    }

    private func conceptLinksRow(_ conceptIds: [String]) -> some View {
        GrammarFlowLayout(spacing: 6, lineSpacing: 6) {
            ForEach(conceptIds, id: \.self) { cid in
                Button {
                    onPushConcept(cid)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "point.3.connected.trianglepath.dotted")
                            .font(.caption2)
                        Text(
                            cid.split(separator: ":").last.map(String.init)?.replacingOccurrences(of: "_", with: " ")
                                ?? cid
                        )
                        .font(.caption.weight(.semibold))
                    }
                    .foregroundStyle(GrammarAnatomyPalette.accentColor(for: .phrase))
                    .padding(.horizontal, 12)
                    .frame(minHeight: 44)
                    .background(GrammarAnatomyPalette.chipBackground(for: .phrase), in: Capsule())
                    .overlay(Capsule().strokeBorder(GrammarAnatomyPalette.borderColor(for: .phrase), lineWidth: 0.9))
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
            Button {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    showDeepNotes.toggle()
                }
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "text.book.closed")
                        .font(.caption.weight(.semibold))
                    Text("Grammar note & examples")
                        .font(.caption.weight(.bold))
                    Spacer()
                    Image(systemName: showDeepNotes ? "chevron.up" : "chevron.down")
                        .font(.caption2.weight(.bold))
                }
                .foregroundStyle(VipiPalette.color(.action))
                .padding(.horizontal, 12)
                .frame(minHeight: 44)
                .background(VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(VipiPalette.color(.separator), lineWidth: 0.9)
                )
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
        VStack(alignment: .leading, spacing: 10) {
            if !entry.senses.isEmpty {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Meanings")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(VipiPalette.color(.secondary))
                    ForEach(Array(entry.senses.enumerated()), id: \.offset) { idx, sense in
                        Text("\(idx + 1). \(sense)")
                            .font(.subheadline)
                            .foregroundStyle(VipiPalette.color(.ink))
                    }
                }
            }
            if !entry.wiktUsageNotes.isEmpty {
                noteBox(title: "Usage note", text: entry.wiktUsageNotes)
            }
            if !entry.extraNote.isEmpty {
                noteBox(title: "Note", text: entry.extraNote)
            }
            if !entry.sunMoonNote.isEmpty {
                noteBox(title: "Sound assimilation", text: entry.sunMoonNote)
            }
            if !entry.wiktExample.isEmpty {
                noteBox(title: "Example", text: entry.wiktExample)
            }
            if !entry.wiktEtymology.isEmpty {
                noteBox(title: "Origin", text: entry.wiktEtymology)
            }
            ForEach(entry.cards) { card in
                VStack(alignment: .leading, spacing: 4) {
                    Text(card.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                    GrammarLinkedProseView(text: card.explanation, onOpenConcept: onPushConcept)
                }
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
        }
        .padding(.top, 2)
    }

    private func noteBox(title: LocalizedStringKey, text: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(title)
                .font(.caption2.weight(.bold))
                .foregroundStyle(VipiPalette.color(.secondary))
            GrammarLinkedProseView(
                text: text,
                baseFont: .subheadline,
                baseColor: VipiPalette.color(.ink),
                onOpenConcept: onPushConcept
            )
        }
        .padding(10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
    }
}

struct GrammarConceptInspectorCard: View {
    let concept: ConceptNode
    let crossLangRows: [CrossLangRow]
    let onPopConcept: () -> Void
    let onPushConcept: (String) -> Void

    private var plum: Color { GrammarAnatomyPalette.accentColor(for: .phrase) }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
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
                .font(.system(.title3, design: .serif).weight(.bold))
                .foregroundStyle(VipiPalette.color(.ink))
            GrammarLinkedProseView(text: concept.plainDef, onOpenConcept: onPushConcept)
            if !concept.example.isEmpty {
                GrammarLinkedProseView(
                    text: concept.example,
                    baseFont: .subheadline,
                    baseColor: VipiPalette.color(.practiceInk),
                    onOpenConcept: onPushConcept
                )
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    VipiPalette.color(.practiceFill),
                    in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                )
            }
            if !crossLangRows.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Across languages")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(VipiPalette.color(.secondary))
                    ForEach(Array(crossLangRows.enumerated()), id: \.offset) { _, row in
                        HStack(alignment: .top, spacing: 10) {
                            Text(row.lang.uppercased())
                                .font(.caption2.weight(.bold))
                                .foregroundStyle(plum)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 3)
                                .background(GrammarAnatomyPalette.chipBackground(for: .phrase), in: Capsule())
                            VStack(alignment: .leading, spacing: 2) {
                                Text(row.form)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(VipiPalette.color(.ink))
                                Text("\(row.gloss) — \(row.note)")
                                    .font(.caption)
                                    .foregroundStyle(VipiPalette.color(.secondary))
                            }
                        }
                        .padding(10)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(
                            VipiPalette.color(.canvas),
                            in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                        )
                    }
                }
            }
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(alignment: .top) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(plum)
                .frame(height: 3)
                .padding(.horizontal, 18)
        }
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(GrammarAnatomyPalette.borderColor(for: .phrase), lineWidth: 1)
        )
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
