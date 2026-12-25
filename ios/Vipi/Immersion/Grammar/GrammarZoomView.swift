import SwiftUI
import VipiCore

/// Presentation target for the `2×` full-screen offline grammar sheet.
struct GrammarSheetTarget: Identifiable, Equatable {
    let id: UUID
    let text: String
    let language: String
    let speech: SpeechPlayback?

    static func == (lhs: GrammarSheetTarget, rhs: GrammarSheetTarget) -> Bool {
        lhs.id == rhs.id && lhs.text == rhs.text && lhs.language == rhs.language
    }
}

/// Pure SwiftUI wrapping flow layout (zero inner scroll) honoring RTL/LTR layout direction.
struct GrammarFlowLayout: Layout {
    var spacing: CGFloat = 6
    var lineSpacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .greatestFiniteMagnitude
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0
        var maxRowWidth: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                maxRowWidth = max(maxRowWidth, x - spacing)
                x = 0
                y += rowHeight + lineSpacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        maxRowWidth = max(maxRowWidth, max(0, x - spacing))
        return CGSize(width: min(maxWidth, maxRowWidth), height: y + rowHeight)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var rows: [[(LayoutSubviews.Element, CGSize)]] = [[]]
        var currentWidth: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if currentWidth > 0 && currentWidth + size.width > bounds.width {
                rows.append([])
                currentWidth = 0
            }
            rows[rows.count - 1].append((subview, size))
            currentWidth += size.width + spacing
        }

        var y = bounds.minY
        for row in rows {
            let rowHeight = row.map { $0.1.height }.max() ?? 0
            var x = bounds.minX
            for (subview, size) in row {
                subview.place(
                    at: CGPoint(x: x, y: y + (rowHeight - size.height) * 0.5),
                    proposal: ProposedViewSize(size)
                )
                x += size.width + spacing
            }
            y += rowHeight + lineSpacing
        }
    }
}

/// `1×` inline blown-up gloss rendered inside a chat bubble without nested vertical scrolling.
/// Caps inline words at 14 and offers one-tap expansion to the `2×` full-screen sheet.
struct GrammarZoomInlineView: View {
    static let maxInlineWords = 14

    let text: String
    let language: String
    let messageID: String
    var speech: SpeechPlayback? = nil
    let onExpandFull: () -> Void
    let onCollapse: () -> Void

    @State private var analysis: UniversalMessage?
    @State private var analysisError: String?
    @State private var packStore = GrammarPackStore.shared

    private var canonicalLang: String { GrammarLanguage.resolve(language)?.rawValue ?? language }
    private var isRTL: Bool { GrammarLanguage.resolve(language)?.isRTL ?? false }
    private var downloadState: GrammarPackStore.DownloadState { packStore.state(for: canonicalLang) }

    var body: some View {
        VStack(alignment: isRTL ? .trailing : .leading, spacing: 8) {
            headerBar
            if !packStore.isInstalled(canonicalLang) {
                packDownloadPrompt
            } else if let analysis {
                inlineTokensBody(analysis)
            } else if let analysisError {
                Text(analysisError)
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            } else {
                ProgressView()
                    .controlSize(.small)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, 6)
            }
        }
        .padding(12)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiPalette.color(.outline).opacity(0.45), lineWidth: 1)
        )
        .environment(\.layoutDirection, isRTL ? .rightToLeft : .leftToRight)
        .task(id: "\(canonicalLang)|\(text)|\(packStore.isInstalled(canonicalLang))") {
            await loadAnalysisIfReady()
        }
        .accessibilityIdentifier("grammar-inline-1x")
    }

    private var headerBar: some View {
        HStack(spacing: 8) {
            Label("Grammar", systemImage: "text.magnifyingglass")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.action))
            Spacer(minLength: 4)
            Button(action: onExpandFull) {
                Image(systemName: "arrow.up.left.and.arrow.down.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.ink))
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Open full grammar breakdown")
            Button(action: onCollapse) {
                Image(systemName: "xmark")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.secondary))
                    .frame(minWidth: 44, minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Close grammar breakdown")
        }
        .frame(minHeight: 44)
    }

    @ViewBuilder private var packDownloadPrompt: some View {
        let sizeText = packStore.gzipSizeMiB(for: canonicalLang).map { String(format: "%.1f MiB", $0) } ?? ""
        VStack(alignment: .leading, spacing: 8) {
            switch downloadState {
            case .downloading(let progress):
                ProgressView(value: progress)
                    .tint(VipiPalette.color(.action))
                Text("Downloading offline grammar pack…")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            case .verifying:
                ProgressView()
                    .controlSize(.small)
                Text("Verifying grammar pack…")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
            case .failed(let message):
                Text(message)
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.failed))
                downloadButton(sizeText: sizeText)
            case .idle, .installed:
                Text("Download this offline language pack to explore grammar.")
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.secondary))
                downloadButton(sizeText: sizeText)
            }
        }
    }

    private func downloadButton(sizeText: String) -> some View {
        Button {
            let lang = canonicalLang
            Task { _ = try? await packStore.ensurePackInstalled(lang) }
        } label: {
            HStack(spacing: 6) {
                Image(systemName: "arrow.down.circle.fill")
                Text(
                    sizeText.isEmpty
                        ? String(localized: "Download pack")
                        : String(format: String(localized: "Download pack (%@)"), sizeText))
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(VipiPalette.color(.onAction))
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .background(VipiPalette.color(.action), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("grammar-download-button")
    }

    @ViewBuilder private func inlineTokensBody(_ message: UniversalMessage) -> some View {
        let wordTokens = message.tokens.filter { $0.kind == "word" }
        let shown = Array(wordTokens.prefix(Self.maxInlineWords))
        GrammarFlowLayout(spacing: 6, lineSpacing: 8) {
            ForEach(Array(shown.enumerated()), id: \.offset) { _, token in
                inlineChip(token)
            }
        }
        if wordTokens.count > Self.maxInlineWords {
            Button(action: onExpandFull) {
                Text(String(format: String(localized: "Full breakdown (%lld words)"), wordTokens.count))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        } else {
            Button(action: onExpandFull) {
                Text("Explore grammar & concepts")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
        }
    }

    private func inlineChip(_ token: UniversalToken) -> some View {
        let gloss = token.primary?.shortGloss ?? ""
        return Button {
            if let speech {
                speech.cycleTap(message: messageID, spans: [(token.raw, canonicalLang)])
            }
        } label: {
            VStack(alignment: .center, spacing: 2) {
                Text(token.raw)
                    .font(.body.weight(.medium))
                    .foregroundStyle(VipiPalette.color(.ink))
                if !gloss.isEmpty {
                    Text(gloss)
                        .font(.caption2)
                        .foregroundStyle(VipiPalette.color(.secondary))
                        .lineLimit(1)
                }
            }
            .padding(.horizontal, 8)
            .padding(.vertical, 6)
            .frame(minWidth: 44, minHeight: 44)
            .background(VipiPalette.color(.subdued), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
        .accessibilityLabel(gloss.isEmpty ? token.raw : "\(token.raw), \(gloss)")
    }

    private func loadAnalysisIfReady() async {
        guard let dbURL = packStore.databaseURL(for: canonicalLang) else {
            analysis = nil
            analysisError = nil
            return
        }
        analysisError = nil
        do {
            let result = try await GrammarEngine.shared.explain(
                text: text,
                language: canonicalLang,
                databaseURL: dbURL
            )
            guard !Task.isCancelled else { return }
            analysis = result
        } catch {
            guard !Task.isCancelled else { return }
            analysisError = String(localized: "Couldn’t analyze this message offline.")
        }
    }
}
