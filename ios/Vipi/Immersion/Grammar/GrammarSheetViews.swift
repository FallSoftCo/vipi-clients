import SwiftUI
import VipiCore

/// Full-screen open editorial offline grammar & concept-graph sheet.
/// Strictly 100% offline (zero external web search links, zero language dropdown, zero nested card boxes).
struct GrammarSheetView: View {
    let text: String
    let language: String
    let messageID: String
    var speech: SpeechPlayback? = nil
    var naturalTranslation: String? = nil
    var allowCellularDownloads: Bool = CellularDownloadPreference.isAllowed()
    var packStore: GrammarPackStore = .shared
    let onDismiss: () -> Void

    @State private var analysis: UniversalMessage?
    @State private var sentenceExplanation: GrammarSentenceExplanation?
    @State private var analysisError: String?
    @State private var selectedTokenIndex: Int?
    @State private var selectedBracketID: String?
    @State private var conceptStack: [ConceptNode] = []
    @State private var crossLangRows: [CrossLangRow] = []
    @State private var inspectedLemmaToken: UniversalToken?
    @State private var dragOffset: CGFloat = 0
    @State private var isPinching = false

    private var resolvedLanguage: GrammarLanguage? { GrammarLanguage.resolve(language) }
    private var canonicalLang: String { resolvedLanguage?.rawValue ?? language }
    private var languageDisplayName: String { GrammarLabView.localizedName(for: canonicalLang) }
    private var isRTL: Bool { resolvedLanguage?.isRTL ?? false }
    private var activeConcept: ConceptNode? { conceptStack.last }
    private var activeBracket: ClauseBracket? {
        guard let id = selectedBracketID else { return nil }
        return analysis?.constructions.first { $0.id == id }
    }

    private var isInstalled: Bool {
        _ = packStore.states[canonicalLang]
        return packStore.installedLanguages.contains(canonicalLang) || packStore.isInstalled(canonicalLang)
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
                } else if !isInstalled {
                    Spacer()
                    downloadCard
                    Spacer()
                } else if let analysis {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 14) {
                            heroSentenceStage(analysis)
                                .viewportSpeechCandidate(
                                    id: "grammar-hero-\(messageID)",
                                    text: text,
                                    language: canonicalLang,
                                    sourceKind: .grammarStage,
                                    onReplay: speech.map { sp in
                                        { @MainActor in sp.cycleTap(message: messageID, spans: [(text, canonicalLang)])
                                        }
                                    }
                                )
                            if let paragraph = sentenceExplanation?.paragraph, !paragraph.isEmpty {
                                sentenceExplanationSection(paragraph)
                            }
                            if !analysis.constructions.isEmpty || !analysis.phrases.isEmpty {
                                clauseAndPhraseStrip(analysis)
                            }
                            if !analysis.registerFlags.isEmpty {
                                registerFlagStrip(analysis.registerFlags)
                            }
                            if let concept = activeConcept {
                                GrammarConceptInspectorCard(
                                    concept: concept,
                                    crossLangRows: crossLangRows,
                                    onPopConcept: { conceptStack.removeLast() },
                                    onPushConcept: { cid in Task { await pushConcept(cid) } }
                                )
                            } else if let token = inspectedLemmaToken {
                                GrammarTokenEntryInspectorCard(
                                    token: token,
                                    isSiblingPreview: true,
                                    isRTL: isRTL,
                                    canSpeak: speech != nil,
                                    onBackFromSibling: { inspectedLemmaToken = nil },
                                    onSpeakToken: { raw in
                                        speech?.cycleTap(
                                            message: "\(messageID)-\(raw)",
                                            spans: [(raw, canonicalLang)]
                                        )
                                    },
                                    onOpenSibling: { lemma in Task { await openSibling(lemma) } },
                                    onPushConcept: { cid in Task { await pushConcept(cid) } }
                                )
                            } else if let idx = selectedTokenIndex, analysis.tokens.indices.contains(idx) {
                                GrammarTokenEntryInspectorCard(
                                    token: analysis.tokens[idx],
                                    isSiblingPreview: false,
                                    isRTL: isRTL,
                                    canSpeak: speech != nil,
                                    onBackFromSibling: {},
                                    onSpeakToken: { raw in
                                        speech?.cycleTap(
                                            message: "\(messageID)-\(raw)",
                                            spans: [(raw, canonicalLang)]
                                        )
                                    },
                                    onOpenSibling: { lemma in Task { await openSibling(lemma) } },
                                    onPushConcept: { cid in Task { await pushConcept(cid) } }
                                )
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
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .contentShape(Rectangle())
            .offset(y: max(0, dragOffset))
            .gesture(pullDownToDismiss)
            .gesture(swipeRightToPopConcept)
            .grammarPinchZoom(
                level: .fullSheet,
                isAvailable: true,
                onExpandInline: {},
                onExpandFull: {},
                onCollapseInline: onDismiss,
                onCollapseFull: onDismiss,
                onPinchActiveChanged: { active in
                    isPinching = active
                    if active { dragOffset = 0 }
                }
            )
            .background(VipiPalette.color(.canvas).ignoresSafeArea())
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
        .task(id: "\(canonicalLang)|\(text)|\(isInstalled)") {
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
                guard !isPinching else {
                    dragOffset = 0
                    return
                }
                if value.translation.height > 0 && abs(value.translation.height) > abs(value.translation.width) * 1.4 {
                    dragOffset = value.translation.height
                } else {
                    dragOffset = 0
                }
            }
            .onEnded { value in
                guard !isPinching else {
                    dragOffset = 0
                    return
                }
                if dragOffset > 120 && value.translation.height > 120 {
                    onDismiss()
                }
                dragOffset = 0
            }
    }

    private var swipeRightToPopConcept: some Gesture {
        DragGesture(minimumDistance: 32)
            .onEnded { value in
                guard !isPinching else { return }
                guard !conceptStack.isEmpty else { return }
                if value.translation.width > 80 && abs(value.translation.width) > abs(value.translation.height) * 1.5 {
                    conceptStack.removeLast()
                }
            }
    }

    private var downloadCard: some View {
        let sizeText = packStore.gzipSizeMiB(for: canonicalLang).map { String(format: "%.1f MiB", $0) } ?? ""
        return VStack(spacing: 14) {
            Text(String(format: String(localized: "%@ grammar"), languageDisplayName))
                .font(.system(.title2, design: .serif).weight(.semibold))
                .foregroundStyle(VipiPalette.color(.ink))
            switch packStore.state(for: canonicalLang) {
            case .downloading(let progress):
                let clamped = max(0, min(1, progress))
                ProgressView(value: clamped)
                    .tint(VipiPalette.color(.action))
                    .frame(maxWidth: 240)
                    .accessibilityIdentifier("grammar-download-progress")
                Text(
                    String(
                        format: String(localized: "Downloading %@ grammar… %lld%%"),
                        languageDisplayName,
                        Int64((clamped * 100).rounded())
                    )
                )
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.secondary))
            case .verifying:
                ProgressView()
                Text("Preparing offline notes…")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            case .failed(let message):
                Text(message)
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.failed))
                    .multilineTextAlignment(.center)
                    .accessibilityIdentifier("grammar-download-error")
                downloadCTA(label: String(localized: "Try again"), sizeText: "")
            case .idle, .installed:
                Text("Download once to explore word breakdowns offline on this device.")
                    .font(.subheadline)
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .multilineTextAlignment(.center)
                downloadCTA(
                    label: String(format: String(localized: "Download %@"), languageDisplayName),
                    sizeText: sizeText
                )
            }
        }
        .padding(28)
    }

    private func downloadCTA(label: String, sizeText: String) -> some View {
        Button {
            let lang = canonicalLang
            let allowCellular = allowCellularDownloads
            Task { _ = try? await packStore.ensurePackInstalled(lang, allowCellular: allowCellular) }
        } label: {
            Text(sizeText.isEmpty ? label : "\(label) (\(sizeText))")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.onAction))
                .padding(.horizontal, 20)
                .frame(minHeight: 44)
                .background(VipiPalette.color(.action), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("grammar-download-button")
    }

    private func heroSentenceStage(_ message: UniversalMessage) -> some View {
        let conceptHits = Set(activeConcept.flatMap { message.conceptOccurrences[$0.conceptId] } ?? [])
        return VStack(alignment: isRTL ? .trailing : .leading, spacing: 14) {
            GrammarFlowLayout(spacing: 12, lineSpacing: 16, isRTL: isRTL) {
                ForEach(Array(message.tokens.enumerated()), id: \.offset) { idx, token in
                    if token.kind == "word" {
                        let isSelected = idx == selectedTokenIndex && activeConcept == nil && inspectedLemmaToken == nil
                        let isHighlighted = conceptHits.contains(idx) || (activeBracket?.coversToken(idx) ?? false)
                        let family = GrammarAnatomyPalette.family(for: token.primary?.pos ?? "")
                        GrammarAnatomyWordPill(
                            word: token.raw,
                            gloss: token.primary?.shortGloss,
                            family: family,
                            isSelected: isSelected,
                            isHighlighted: isHighlighted,
                            serifWord: !isRTL,
                            compact: false
                        ) {
                            selectedTokenIndex = idx
                            selectedBracketID = nil
                            inspectedLemmaToken = nil
                            conceptStack.removeAll()
                        }
                    } else {
                        Text(token.raw)
                            .font(.system(.title2, design: isRTL ? .default : .serif))
                            .foregroundStyle(VipiPalette.color(.secondary))
                            .padding(.bottom, 16)
                    }
                }
            }
            .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)

            if let naturalTranslation, !naturalTranslation.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Text(naturalTranslation)
                    .font(.body.italic())
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .frame(maxWidth: .infinity, alignment: .leading)
            }

            if sentenceExplanation == nil {
                Divider().overlay(VipiPalette.color(.separator))
            }
        }
        .padding(.top, 4)
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
        .accessibilityIdentifier("grammar-hero-stage")
    }

    private func sentenceExplanationSection(_ paragraph: String) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            Text(paragraph)
                .font(.system(size: 15))
                .lineSpacing(4)
                .foregroundStyle(VipiPalette.color(.ink))
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
                .accessibilityIdentifier("grammar-sheet-sentence-explanation")

            Divider().overlay(VipiPalette.color(.separator))
        }
    }

    private func clauseAndPhraseStrip(_ message: UniversalMessage) -> some View {
        let plum = GrammarAnatomyPalette.accentColor(for: .phrase)
        return VStack(alignment: .leading, spacing: 10) {
            Text("Clauses & expressions")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 16) {
                    ForEach(message.constructions) { bracket in
                        let active = bracket.id == selectedBracketID
                        Button {
                            selectedBracketID = active ? nil : bracket.id
                            if !active {
                                conceptStack.removeAll()
                                inspectedLemmaToken = nil
                            }
                        } label: {
                            HStack(spacing: 8) {
                                Rectangle()
                                    .fill(plum.opacity(active ? 1.0 : 0.45))
                                    .frame(width: active ? 2.5 : 1.5, height: 32)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(bracket.shortLabel)
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(plum)
                                    Text(bracket.surface)
                                        .font(.subheadline.weight(active ? .bold : .medium))
                                        .foregroundStyle(VipiPalette.color(.ink))
                                        .lineLimit(1)
                                }
                            }
                            .frame(minHeight: 44)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(VipiPressStyle(scale: 0.96))
                    }
                    ForEach(message.phrases) { phrase in
                        HStack(spacing: 8) {
                            Rectangle()
                                .fill(plum.opacity(0.45))
                                .frame(width: 1.5, height: 32)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(phrase.displayForm)
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(VipiPalette.color(.ink))
                                    .lineLimit(1)
                                Text(phrase.meaning)
                                    .font(.caption2)
                                    .foregroundStyle(plum)
                                    .lineLimit(1)
                            }
                            if let speech, !phrase.displayForm.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                                Button {
                                    speech.cycleTap(
                                        message: "\(messageID)-phrase-\(phrase.phraseId)",
                                        spans: [(phrase.displayForm, canonicalLang)]
                                    )
                                } label: {
                                    Image(systemName: "speaker.wave.2")
                                        .font(.caption)
                                        .foregroundStyle(plum)
                                        .frame(minWidth: 44, minHeight: 44)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel(String(format: String(localized: "Play %@"), phrase.displayForm))
                                .accessibilityIdentifier("grammar-phrase-speak-\(phrase.phraseId)")
                            }
                        }
                        .frame(minHeight: 44)
                    }
                }
            }
            Divider().overlay(VipiPalette.color(.separator))
        }
        .accessibilityIdentifier("clause-strip-2x")
    }

    private func registerFlagStrip(_ flags: [UniversalRegisterFlag]) -> some View {
        VStack(alignment: isRTL ? .trailing : .leading, spacing: 6) {
            ForEach(Array(flags.enumerated()), id: \.offset) { _, flag in
                HStack(spacing: 6) {
                    Text(flag.surface)
                        .fontWeight(.semibold)
                    Image(systemName: "arrow.right")
                        .font(.caption2.weight(.semibold))
                        .flipsForRightToLeftLayoutDirection(true)
                    Text(flag.stdEquiv)
                    Text("· \(flag.variety)")
                        .foregroundStyle(VipiPalette.color(.secondary))
                }
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.practiceInk))
            }
        }
        .frame(maxWidth: .infinity, alignment: isRTL ? .trailing : .leading)
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
    }

    private func bracketExplanationCard(_ bracket: ClauseBracket) -> some View {
        let plum = GrammarAnatomyPalette.accentColor(for: .phrase)
        return HStack(alignment: .top, spacing: 10) {
            Rectangle()
                .fill(plum)
                .frame(width: 2.5)
            VStack(alignment: .leading, spacing: 6) {
                Text(bracket.shortLabel)
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(plum)
                Text(bracket.label)
                    .font(.system(.title3, design: .serif).weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.ink))
                Text(bracket.surface)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(plum)
                GrammarLinkedProseView(
                    text: bracket.explanation,
                    baseFont: .subheadline,
                    baseColor: VipiPalette.color(.secondary),
                    onOpenConcept: { cid in Task { await pushConcept(cid) } }
                )
            }
            Spacer(minLength: 4)
            if let speech, !bracket.surface.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                Button {
                    speech.cycleTap(
                        message: "\(messageID)-clause-\(bracket.id)",
                        spans: [(bracket.surface, canonicalLang)]
                    )
                } label: {
                    Image(systemName: "speaker.wave.2")
                        .foregroundStyle(plum)
                        .frame(minWidth: 44, minHeight: 44)
                }
                .buttonStyle(VipiPressStyle(scale: 0.94))
                .accessibilityLabel(String(format: String(localized: "Play %@"), bracket.surface))
                .accessibilityIdentifier("grammar-clause-speak-\(bracket.id)")
            }
        }
        .padding(.vertical, 6)
        .frame(maxWidth: .infinity, alignment: .leading)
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
            let concepts = await GrammarEngine.shared.concepts(language: canonicalLang)
            guard !Task.isCancelled else { return }
            analysis = result
            sentenceExplanation = GrammarSentenceExplainer.explain(result, concepts: concepts)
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
