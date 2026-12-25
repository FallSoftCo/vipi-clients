import SwiftUI
import VipiCore

/// `2×` full-screen offline grammar & concept-graph sheet.
/// Strictly 100% offline for v1.2.0 (zero external web search links or `SFSafariViewController`).
struct GrammarSheetView: View {
    let text: String
    let language: String
    let messageID: String
    var speech: SpeechPlayback? = nil
    var allowCellularDownloads: Bool = CellularDownloadPreference.isAllowed()
    let onDismiss: () -> Void

    @State private var analysis: UniversalMessage?
    @State private var analysisError: String?
    @State private var selectedTokenIndex: Int?
    @State private var selectedBracketID: String?
    @State private var conceptStack: [ConceptNode] = []
    @State private var crossLangRows: [CrossLangRow] = []
    @State private var inspectedLemmaToken: UniversalToken?
    @State private var dragOffset: CGFloat = 0
    @State private var packStore = GrammarPackStore.shared

    private var resolvedLanguage: GrammarLanguage? { GrammarLanguage.resolve(language) }
    private var canonicalLang: String { resolvedLanguage?.rawValue ?? language }
    private var isRTL: Bool { resolvedLanguage?.isRTL ?? false }
    private var activeConcept: ConceptNode? { conceptStack.last }
    private var activeBracket: ClauseBracket? {
        guard let id = selectedBracketID else { return nil }
        return analysis?.constructions.first { $0.id == id }
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if resolvedLanguage == nil {
                    Spacer()
                    Text("Couldn’t analyze this message offline.")
                        .font(.subheadline)
                        .foregroundStyle(VipiPalette.color(.secondary))
                        .padding()
                    Spacer()
                } else if !packStore.isInstalled(canonicalLang) {
                    Spacer()
                    downloadCard
                    Spacer()
                } else if let analysis {
                    stickySentenceRail(analysis)
                    if !analysis.constructions.isEmpty {
                        clauseBracketStrip(analysis.constructions)
                    }
                    Divider().overlay(VipiPalette.color(.separator))
                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            statusAndPhraseBanners(analysis)
                            if let concept = activeConcept {
                                conceptCard(concept)
                            } else if let token = inspectedLemmaToken {
                                entryInspector(token, isSiblingPreview: true)
                            } else if let idx = selectedTokenIndex, analysis.tokens.indices.contains(idx) {
                                entryInspector(analysis.tokens[idx], isSiblingPreview: false)
                            } else if let bracket = activeBracket {
                                bracketExplanationCard(bracket)
                            }
                            attributionFooter
                        }
                        .padding(16)
                    }
                    if conceptStack.count >= 2 {
                        breadcrumbBar
                    }
                } else if let analysisError {
                    Spacer()
                    Text(analysisError)
                        .font(.subheadline)
                        .foregroundStyle(VipiPalette.color(.secondary))
                        .padding()
                    Spacer()
                } else {
                    Spacer()
                    ProgressView()
                    Spacer()
                }
            }
            .background(VipiPalette.color(.canvas))
            .offset(y: max(0, dragOffset))
            .gesture(pullDownToDismiss)
            .gesture(swipeRightToPopConcept)
            .navigationTitle(Text("Grammar"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    if let speech, resolvedLanguage != nil {
                        Button {
                            speech.cycleTap(message: messageID, spans: [(text, canonicalLang)])
                        } label: {
                            Image(systemName: "speaker.wave.2.fill")
                                .frame(minWidth: 44, minHeight: 44)
                        }
                        .accessibilityLabel("Play message")
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done", action: onDismiss)
                        .frame(minWidth: 44, minHeight: 44)
                }
            }
        }
        .task(id: "\(canonicalLang)|\(text)|\(packStore.isInstalled(canonicalLang))") {
            await loadAnalysis()
        }
        .task(id: activeConcept?.conceptId ?? "") {
            await loadCrossLangForActiveConcept()
        }
        .accessibilityIdentifier("grammar-sheet-2x")
    }

    private var pullDownToDismiss: some Gesture {
        DragGesture(minimumDistance: 24)
            .onChanged { value in
                if value.translation.height > 0 && abs(value.translation.height) > abs(value.translation.width) * 1.4 {
                    dragOffset = value.translation.height
                }
            }
            .onEnded { value in
                if value.translation.height > 120 {
                    onDismiss()
                }
                dragOffset = 0
            }
    }

    private var swipeRightToPopConcept: some Gesture {
        DragGesture(minimumDistance: 32)
            .onEnded { value in
                guard !conceptStack.isEmpty else { return }
                if value.translation.width > 80 && abs(value.translation.width) > abs(value.translation.height) * 1.5 {
                    conceptStack.removeLast()
                }
            }
    }

    private var downloadCard: some View {
        let sizeText = packStore.gzipSizeMiB(for: canonicalLang).map { String(format: "%.1f MiB", $0) } ?? ""
        return VStack(spacing: 12) {
            Image(systemName: "books.vertical")
                .font(.largeTitle)
                .foregroundStyle(VipiPalette.color(.action))
            Text("Offline Grammar Pack")
                .font(.headline)
                .foregroundStyle(VipiPalette.color(.ink))
            switch packStore.state(for: canonicalLang) {
            case .downloading(let progress):
                ProgressView(value: progress)
                    .tint(VipiPalette.color(.action))
                    .frame(maxWidth: 220)
                Text("Downloading offline grammar pack…")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            case .verifying:
                ProgressView()
                Text("Verifying grammar pack…")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            case .failed(let message):
                Text(message)
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.failed))
                    .multilineTextAlignment(.center)
                downloadCTA(sizeText: sizeText)
            case .idle, .installed:
                Text("Download once to analyze messages offline with zero cloud calls.")
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .multilineTextAlignment(.center)
                downloadCTA(sizeText: sizeText)
            }
        }
        .padding(24)
    }

    private func downloadCTA(sizeText: String) -> some View {
        Button {
            let lang = canonicalLang
            let allowCellular = allowCellularDownloads
            Task { _ = try? await packStore.ensurePackInstalled(lang, allowCellular: allowCellular) }
        } label: {
            Text(
                sizeText.isEmpty
                    ? String(localized: "Download pack")
                    : String(format: String(localized: "Download pack (%@)"), sizeText)
            )
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(VipiPalette.color(.onAction))
            .padding(.horizontal, 18)
            .frame(minHeight: 44)
            .background(VipiPalette.color(.action), in: Capsule())
        }
        .buttonStyle(.plain)
    }

    private func stickySentenceRail(_ message: UniversalMessage) -> some View {
        let conceptHits = Set(activeConcept.flatMap { message.conceptOccurrences[$0.conceptId] } ?? [])
        return GrammarFlowLayout(spacing: 6, lineSpacing: 8, isRTL: isRTL) {
            ForEach(Array(message.tokens.enumerated()), id: \.offset) { idx, token in
                if token.kind == "word" {
                    let isSelected = idx == selectedTokenIndex && activeConcept == nil && inspectedLemmaToken == nil
                    let isHighlighted = conceptHits.contains(idx) || (activeBracket?.coversToken(idx) ?? false)
                    railWordButton(token: token, index: idx, isSelected: isSelected, isHighlighted: isHighlighted)
                } else {
                    Text(token.raw)
                        .font(.body)
                        .foregroundStyle(VipiPalette.color(.secondary))
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(VipiPalette.color(.surface))
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
    }

    private func railWordButton(token: UniversalToken, index: Int, isSelected: Bool, isHighlighted: Bool) -> some View {
        let bg: Color =
            isSelected
            ? VipiPalette.color(.action)
            : (isHighlighted ? VipiPalette.color(.practiceFill) : VipiPalette.color(.subdued))
        let fg: Color =
            isSelected
            ? VipiPalette.color(.onAction)
            : (isHighlighted ? VipiPalette.color(.practiceInk) : VipiPalette.color(.ink))
        return Button {
            selectedTokenIndex = index
            selectedBracketID = nil
            inspectedLemmaToken = nil
            conceptStack.removeAll()
        } label: {
            Text(token.raw)
                .font(.body.weight(isSelected || isHighlighted ? .semibold : .regular))
                .foregroundStyle(fg)
                .padding(.horizontal, 10)
                .padding(.vertical, 6)
                .frame(minWidth: 44, minHeight: 44)
                .background(bg, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
        .accessibilityLabel(token.primary.map { "\(token.raw), \($0.shortGloss)" } ?? token.raw)
    }

    private func clauseBracketStrip(_ brackets: [ClauseBracket]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(brackets) { bracket in
                    let active = bracket.id == selectedBracketID
                    Button {
                        selectedBracketID = active ? nil : bracket.id
                        if !active {
                            conceptStack.removeAll()
                            inspectedLemmaToken = nil
                        }
                    } label: {
                        Text("\(bracket.shortLabel) · \(bracket.surface)")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(active ? VipiPalette.color(.practiceInk) : VipiPalette.color(.ink))
                            .padding(.horizontal, 12)
                            .frame(minHeight: 44)
                            .background(
                                active ? VipiPalette.color(.practiceFill) : VipiPalette.color(.surface),
                                in: Capsule()
                            )
                            .overlay(Capsule().strokeBorder(VipiPalette.color(.outline).opacity(0.45), lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
        }
        .background(VipiPalette.color(.canvas))
        .accessibilityIdentifier("clause-strip-2x")
    }

    @ViewBuilder private func statusAndPhraseBanners(_ message: UniversalMessage) -> some View {
        if !message.registerFlags.isEmpty {
            VStack(alignment: .leading, spacing: 4) {
                Label("Colloquial / chat markers detected", systemImage: "exclamationmark.triangle.fill")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.practiceInk))
                ForEach(Array(message.registerFlags.enumerated()), id: \.offset) { _, flag in
                    Text("\(flag.surface) (\(flag.variety)) → \(flag.stdEquiv): \(flag.note)")
                        .font(.caption)
                        .foregroundStyle(VipiPalette.color(.practiceInk))
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiPalette.color(.practiceFill), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
        ForEach(message.phrases) { phrase in
            VStack(alignment: .leading, spacing: 4) {
                Text(String(format: String(localized: "Expression · %@"), phrase.displayForm))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                Text(phrase.meaning)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.ink))
                linkedProse(phrase.explanation, baseFont: .caption, baseColor: VipiPalette.color(.secondary))
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    private func bracketExplanationCard(_ bracket: ClauseBracket) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(bracket.label)
                .font(.headline)
                .foregroundStyle(VipiPalette.color(.ink))
            Text(bracket.surface)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.practiceInk))
            linkedProse(bracket.explanation, baseFont: .subheadline, baseColor: VipiPalette.color(.secondary))
        }
        .padding(14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            VipiPalette.color(.practiceFill).opacity(0.65), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    @ViewBuilder private func entryInspector(_ token: UniversalToken, isSiblingPreview: Bool) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            if isSiblingPreview {
                Button {
                    inspectedLemmaToken = nil
                } label: {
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
                if let speech {
                    Button {
                        speech.cycleTap(message: "\(messageID)-\(token.raw)", spans: [(token.raw, canonicalLang)])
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
                            Task { await openSibling(sib.lemma) }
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
                linkedProse(card.explanation)
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiPalette.color(.canvas), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        if !entry.conceptIds.isEmpty {
            GrammarFlowLayout(spacing: 6, lineSpacing: 6) {
                ForEach(entry.conceptIds, id: \.self) { cid in
                    Button {
                        Task { await pushConcept(cid) }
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

    private func conceptCard(_ concept: ConceptNode) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Button {
                    conceptStack.removeLast()
                } label: {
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
            linkedProse(concept.plainDef)
            if !concept.example.isEmpty {
                linkedProse(concept.example, baseFont: .subheadline, baseColor: VipiPalette.color(.practiceInk))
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

    static func buildStyledAttributedProse(
        _ text: String,
        baseFont: Font = .subheadline,
        baseColor: Color = VipiPalette.color(.ink),
        linkColor: Color = VipiPalette.color(.action)
    ) -> AttributedString {
        var result = AttributedString()
        for span in parseGrammarInlineMarkdown(text) {
            switch span {
            case .plain(let value):
                var attr = AttributedString(value)
                attr.font = baseFont
                attr.foregroundColor = baseColor
                result.append(attr)
            case .bold(let value):
                var attr = AttributedString(value)
                attr.font = baseFont.bold()
                attr.foregroundColor = baseColor
                result.append(attr)
            case .italic(let value):
                var attr = AttributedString(value)
                attr.font = baseFont.italic()
                attr.foregroundColor = baseColor
                result.append(attr)
            case .boldItalic(let value):
                var attr = AttributedString(value)
                attr.font = baseFont.bold().italic()
                attr.foregroundColor = baseColor
                result.append(attr)
            case .code(let value):
                var attr = AttributedString(value)
                attr.font = .system(.footnote, design: .monospaced)
                attr.foregroundColor = baseColor
                result.append(attr)
            case .conceptLink(let cid, let label):
                var attr = AttributedString(label)
                attr.font = baseFont.weight(.semibold)
                attr.foregroundColor = linkColor
                attr.underlineStyle = .single
                attr.link = GrammarConceptURL.makeURL(conceptId: cid)
                result.append(attr)
            }
        }
        return result
    }

    private func linkedProse(
        _ text: String,
        baseFont: Font = .subheadline,
        baseColor: Color = VipiPalette.color(.ink)
    ) -> some View {
        let attributed = Self.buildStyledAttributedProse(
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
                        Task { await pushConcept(cid) }
                        return .handled
                    }
                    return .discarded
                }
            )
    }

    private var breadcrumbBar: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 6) {
                ForEach(Array(conceptStack.enumerated()), id: \.offset) { idx, node in
                    Button {
                        conceptStack = Array(conceptStack.prefix(idx + 1))
                    } label: {
                        Text(node.title)
                            .font(.caption.weight(idx == conceptStack.count - 1 ? .bold : .regular))
                            .foregroundStyle(
                                idx == conceptStack.count - 1
                                    ? VipiPalette.color(.action) : VipiPalette.color(.secondary)
                            )
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                    if idx < conceptStack.count - 1 {
                        Text("›").font(.caption).foregroundStyle(VipiPalette.color(.secondary))
                    }
                }
            }
            .padding(.horizontal, 16)
        }
        .background(VipiPalette.color(.surface))
        .overlay(alignment: .top) { Divider().overlay(VipiPalette.color(.separator)) }
    }

    private var attributionFooter: some View {
        Text(resolvedLanguage?.attribution ?? "")
            .font(.caption2)
            .foregroundStyle(VipiPalette.color(.secondary))
            .padding(.top, 8)
            .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func loadAnalysis() async {
        guard resolvedLanguage != nil, let dbURL = packStore.databaseURL(for: canonicalLang) else { return }
        analysisError = nil
        do {
            let result = try await GrammarEngine.shared.explain(
                text: text, language: canonicalLang, databaseURL: dbURL
            )
            guard !Task.isCancelled else { return }
            analysis = result
            if selectedTokenIndex == nil {
                selectedTokenIndex =
                    result.tokens.firstIndex { $0.kind == "word" && $0.resolved }
                    ?? result.tokens.firstIndex { $0.kind == "word" }
            }
        } catch {
            guard !Task.isCancelled else { return }
            analysisError = String(localized: "Couldn’t analyze this message offline.")
        }
    }

    private func pushConcept(_ cid: String) async {
        guard let node = await GrammarEngine.shared.concept(id: cid, language: canonicalLang) else { return }
        conceptStack.append(node)
    }

    private func loadCrossLangForActiveConcept() async {
        guard let cid = activeConcept?.conceptId else {
            crossLangRows = []
            return
        }
        crossLangRows = await GrammarEngine.shared.crossLanguageRows(conceptId: cid, language: canonicalLang)
    }

    private func openSibling(_ lemma: String) async {
        if let token = try? await GrammarEngine.shared.inspectLemma(lemma: lemma, language: canonicalLang) {
            inspectedLemmaToken = token
        }
    }
}
