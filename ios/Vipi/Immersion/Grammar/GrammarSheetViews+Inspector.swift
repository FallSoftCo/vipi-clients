import SwiftUI
import VipiCore

/// Stateless inspector cards and markdown prose builders for `GrammarSheetView`.
struct GrammarTokenEntryInspectorCard: View {
    let token: UniversalToken
    let isSiblingPreview: Bool
    let isRTL: Bool
    let canSpeak: Bool
    let onBackFromSibling: () -> Void
    let onSpeakToken: (String) -> Void
    let onOpenSibling: (String) -> Void
    let onPushConcept: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if isSiblingPreview {
                Button(action: onBackFromSibling) {
                    Label("Back to word", systemImage: "chevron.backward")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
            }
            HStack(alignment: .firstTextBaseline) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(token.raw)
                        .font(.title2.weight(.bold))
                        .foregroundStyle(VipiPalette.color(.ink))
                    if let reading = token.primary?.reading, !reading.isEmpty {
                        Text(reading)
                            .font(.subheadline)
                            .foregroundStyle(VipiPalette.color(.secondary))
                    }
                }
                Spacer()
                if canSpeak {
                    Button {
                        onSpeakToken(token.raw)
                    } label: {
                        Image(systemName: "speaker.wave.2.fill")
                            .foregroundStyle(VipiPalette.color(.action))
                            .frame(minWidth: 44, minHeight: 44)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(String(format: String(localized: "Play %@"), token.raw))
                }
            }
            if let entry = token.primary {
                entryDetails(entry)
            } else {
                Text("No offline dictionary entry found for this token.")
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.secondary))
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    @ViewBuilder private func entryDetails(_ entry: UniversalEntry) -> some View {
        Text(entry.shortGloss)
            .font(.headline)
            .foregroundStyle(VipiPalette.color(.action))
        Text(
            String(format: String(localized: "Lemma: %@ · %@"), entry.lemma, entry.pos)
                + (entry.subpos.isEmpty ? "" : " · \(entry.subpos)")
        )
        .font(.caption)
        .foregroundStyle(VipiPalette.color(.secondary))
        if !entry.morphemes.isEmpty {
            GrammarFlowLayout(spacing: 6, lineSpacing: 6, isRTL: isRTL) {
                ForEach(Array(entry.morphemes.enumerated()), id: \.offset) { _, piece in
                    VStack(spacing: 2) {
                        Text(piece.form).font(.subheadline.weight(.semibold)).foregroundStyle(VipiPalette.color(.ink))
                        Text(piece.gloss).font(.caption2).foregroundStyle(VipiPalette.color(.secondary))
                    }
                    .padding(.horizontal, 10).padding(.vertical, 6)
                    .background(VipiPalette.color(.subdued), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        }
        if !entry.senses.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                ForEach(Array(entry.senses.enumerated()), id: \.offset) { idx, sense in
                    Text("\(idx + 1). \(sense)")
                        .font(.subheadline)
                        .foregroundStyle(VipiPalette.color(.ink))
                }
            }
        }
        if !entry.rootSiblings.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text(String(format: String(localized: "Root family (%@)"), entry.root))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                GrammarFlowLayout(spacing: 6, lineSpacing: 6, isRTL: isRTL) {
                    ForEach(entry.rootSiblings, id: \.lemma) { sib in
                        Button {
                            onOpenSibling(sib.lemma)
                        } label: {
                            Text("\(sib.lemma) · \(sib.gloss)")
                                .font(.caption)
                                .foregroundStyle(VipiPalette.color(.ink))
                                .padding(.horizontal, 10)
                                .frame(minHeight: 44)
                                .background(VipiPalette.color(.subdued), in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
            }
        }
        if !entry.chars.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                Text("Characters")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                ForEach(entry.chars, id: \.ch) { info in
                    HStack(spacing: 10) {
                        Text(info.ch).font(.title3.weight(.bold)).foregroundStyle(VipiPalette.color(.ink))
                        VStack(alignment: .leading, spacing: 1) {
                            Text(info.reading).font(.caption.weight(.semibold)).foregroundStyle(
                                VipiPalette.color(.action))
                            Text(info.meaning).font(.caption).foregroundStyle(VipiPalette.color(.secondary))
                        }
                    }
                }
            }
        }
        ForEach(entry.cards) { card in
            VStack(alignment: .leading, spacing: 4) {
                Text(card.title).font(.subheadline.weight(.semibold)).foregroundStyle(VipiPalette.color(.ink))
                GrammarLinkedProseView(text: card.explanation, onOpenConcept: onPushConcept)
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        if !entry.conceptIds.isEmpty {
            GrammarFlowLayout(spacing: 6, lineSpacing: 6) {
                ForEach(entry.conceptIds, id: \.self) { cid in
                    Button {
                        onPushConcept(cid)
                    } label: {
                        Text(
                            cid.split(separator: ":").last.map(String.init)?.replacingOccurrences(of: "_", with: " ")
                                ?? cid
                        )
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .background(VipiPalette.color(.subdued), in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

struct GrammarConceptInspectorCard: View {
    let concept: ConceptNode
    let crossLangRows: [CrossLangRow]
    let onPopConcept: () -> Void
    let onPushConcept: (String) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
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
                .font(.title3.weight(.bold))
                .foregroundStyle(VipiPalette.color(.ink))
            GrammarLinkedProseView(text: concept.plainDef, onOpenConcept: onPushConcept)
            if !concept.example.isEmpty {
                GrammarLinkedProseView(
                    text: concept.example,
                    baseFont: .subheadline,
                    baseColor: VipiPalette.color(.practiceInk),
                    onOpenConcept: onPushConcept
                )
                .padding(10)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    VipiPalette.color(.practiceFill), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }
            if !crossLangRows.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Across languages")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.secondary))
                    ForEach(crossLangRows, id: \.lang) { row in
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(row.lang.uppercased()) · \(row.form)")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(VipiPalette.color(.ink))
                            Text("\(row.gloss) — \(row.note)")
                                .font(.caption)
                                .foregroundStyle(VipiPalette.color(.secondary))
                        }
                        .padding(8)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(
                            VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                    }
                }
            }
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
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
