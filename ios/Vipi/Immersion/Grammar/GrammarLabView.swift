import SwiftUI
import VipiCore

/// Offline Grammar Packs & Try-a-Pinch Studio surfaced from the Capability Atlas `"Grammar"` tile
/// and Floor `-1` `"Me"` directory. Zero cloud calls — runs `0× → 1× → 2×` offline breakdowns.
struct GrammarLabView: View {
    @Environment(AppState.self) private var state
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var packStore = GrammarPackStore.shared
    @State private var selectedLanguageCode: String = ""
    @State private var sampleText: String = ""
    @State private var showInlineBreakdown: Bool = false
    @State private var showFullSheet: Bool = false
    @State private var showCustomInput: Bool = false
    @State private var confirmRemoveLanguage: String?

    private var activeLanguage: GrammarLanguage {
        GrammarLanguage.resolve(selectedLanguageCode)
            ?? GrammarLanguage.resolve(state.targetLanguage)
            ?? GrammarLanguage.resolve(state.knownLanguage)
            ?? .es
    }

    private var orderedLanguages: [GrammarLanguage] {
        Self.orderedLanguages(
            targetLanguage: state.targetLanguage,
            knownLanguage: state.knownLanguage,
            installedCodes: packStore.installedLanguages,
            activeLanguage: activeLanguage.rawValue
        )
    }

    private var trimmedDraft: String {
        sampleText.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private var activeSentence: String {
        trimmedDraft.isEmpty ? Self.defaultSampleText(for: activeLanguage.rawValue) : trimmedDraft
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                tryAPinchStudio
                if showInlineBreakdown && !activeSentence.isEmpty {
                    GrammarZoomInlineView(
                        text: activeSentence,
                        language: activeLanguage.rawValue,
                        messageID: "grammar-lab-\(activeLanguage.rawValue)",
                        allowCellularDownloads: state.allowCellularDownloads,
                        onExpandFull: { showFullSheet = true },
                        onCollapse: {
                            withVipiAnimation(
                                VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                            ) {
                                showInlineBreakdown = false
                            }
                        }
                    )
                    .transition(reduceMotion ? .opacity : .move(edge: .top).combined(with: .opacity))
                }
                customSentenceDisclosure
                offlinePacksGridSection
            }
            .padding(18)
        }
        .background(VipiPalette.color(.canvas))
        .navigationTitle(Text("Grammar Packs"))
        .navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("grammar-lab-view")
        .onAppear {
            if selectedLanguageCode.isEmpty {
                let initial =
                    GrammarLanguage.resolve(state.targetLanguage)?.rawValue
                    ?? GrammarLanguage.resolve(state.knownLanguage)?.rawValue
                    ?? GrammarLanguage.es.rawValue
                selectLanguage(initial, resetDraft: true)
            }
        }
        .sheet(isPresented: $showFullSheet) {
            GrammarSheetView(
                text: activeSentence,
                language: activeLanguage.rawValue,
                messageID: "grammar-lab-\(activeLanguage.rawValue)",
                allowCellularDownloads: state.allowCellularDownloads,
                onDismiss: { showFullSheet = false }
            )
        }
        .confirmationDialog(
            Text("Remove offline grammar pack?"),
            isPresented: Binding(
                get: { confirmRemoveLanguage != nil },
                set: { if !$0 { confirmRemoveLanguage = nil } }
            ),
            titleVisibility: .visible
        ) {
            if let code = confirmRemoveLanguage {
                Button(role: .destructive) {
                    confirmRemoveLanguage = nil
                    Task { try? await packStore.removePack(code) }
                } label: {
                    Text(String(format: String(localized: "Remove %@ pack"), Self.localizedName(for: code)))
                }
            }
            Button("Cancel", role: .cancel) { confirmRemoveLanguage = nil }
        }
    }

    private var tryAPinchStudio: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(spacing: 8) {
                Label("Try a Pinch", systemImage: "hand.pinch")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(VipiPalette.color(.ink))
                Spacer()
                Text(Self.localizedName(for: activeLanguage.rawValue))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(VipiPalette.color(.action))
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(VipiPalette.color(.canvas), in: Capsule())
            }

            Button {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    showInlineBreakdown.toggle()
                }
            } label: {
                VStack(alignment: activeLanguage.isRTL ? .trailing : .leading, spacing: 6) {
                    Text(activeSentence)
                        .font(.system(.title3, design: activeLanguage.isRTL ? .default : .serif).weight(.medium))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .multilineTextAlignment(activeLanguage.isRTL ? .trailing : .leading)
                        .frame(maxWidth: .infinity, alignment: activeLanguage.isRTL ? .trailing : .leading)
                    HStack(spacing: 5) {
                        Image(systemName: "arrow.up.left.and.arrow.down.right")
                            .font(.caption2.weight(.bold))
                        Text("Pinch this bubble (2 fingers) or tap to preview 1× / 2×")
                            .font(.caption.weight(.medium))
                    }
                    .foregroundStyle(VipiPalette.color(.secondary))
                }
                .padding(16)
                .background(
                    VipiPalette.color(.incoming),
                    in: RoundedRectangle(cornerRadius: 18, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .strokeBorder(VipiPalette.color(.incomingEdge).opacity(0.65), lineWidth: 1)
                )
            }
            .buttonStyle(VipiPressStyle(scale: 0.98))
            .environment(\.layoutDirection, activeLanguage.isRTL ? .rightToLeft : .leftToRight)
            .grammarPinchZoom(
                level: showInlineBreakdown ? .inlineGloss : .resting,
                isAvailable: true,
                onExpandInline: { showInlineBreakdown = true },
                onExpandFull: { showFullSheet = true },
                onCollapseInline: { showInlineBreakdown = false }
            )
            .accessibilityIdentifier("grammar-lab-demo-bubble")

            HStack(spacing: 10) {
                Button {
                    withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                        showInlineBreakdown = true
                    }
                } label: {
                    Label("Preview 1×", systemImage: "sparkles")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(VipiPalette.color(.canvas), in: Capsule())
                        .overlay(Capsule().strokeBorder(VipiPalette.color(.separator), lineWidth: 1))
                }
                .buttonStyle(VipiPressStyle(scale: 0.97))
                .accessibilityIdentifier("grammar-lab-inline-button")

                Button {
                    showFullSheet = true
                } label: {
                    Label("Open 2×", systemImage: "arrow.up.left.and.arrow.down.right")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.onAction))
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(VipiPalette.color(.action), in: Capsule())
                }
                .buttonStyle(VipiPressStyle(scale: 0.97))
                .accessibilityIdentifier("grammar-lab-full-button")
            }
        }
        .padding(16)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(VipiPalette.color(.separator), lineWidth: 1)
        )
    }

    private var customSentenceDisclosure: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    showCustomInput.toggle()
                }
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "square.and.pencil")
                        .font(.caption.weight(.semibold))
                    Text("Test a custom sentence")
                        .font(.caption.weight(.bold))
                    Spacer()
                    Image(systemName: showCustomInput ? "chevron.up" : "chevron.down")
                        .font(.caption2.weight(.bold))
                }
                .foregroundStyle(VipiPalette.color(.secondary))
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .strokeBorder(VipiPalette.color(.separator), lineWidth: 0.9)
                )
            }
            .buttonStyle(VipiPressStyle(scale: 0.98))

            if showCustomInput {
                TextField(
                    "",
                    text: $sampleText,
                    prompt: Text(String(localized: "Type or paste a sentence to analyze…"))
                        .foregroundStyle(VipiPalette.color(.secondary)),
                    axis: .vertical
                )
                .lineLimit(2...4)
                .padding(12)
                .foregroundStyle(VipiPalette.color(.ink))
                .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(VipiPalette.color(.outline).opacity(0.45), lineWidth: 1)
                )
                .environment(\.layoutDirection, activeLanguage.isRTL ? .rightToLeft : .leftToRight)
                .accessibilityLabel(Text(String(localized: "Try a Sentence")))
                .accessibilityIdentifier("grammar-lab-input")
                .transition(reduceMotion ? .opacity : .move(edge: .top).combined(with: .opacity))
            }
        }
    }

    private var offlinePacksGridSection: some View {
        let columns = [GridItem(.adaptive(minimum: 152), spacing: 10)]
        return VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Offline Grammar Packs")
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(VipiPalette.color(.ink))
                Spacer()
                Menu {
                    ForEach(orderedLanguages, id: \.rawValue) { lang in
                        Button {
                            selectLanguage(lang.rawValue, resetDraft: true)
                        } label: {
                            let suffix = packStore.installedLanguages.contains(lang.rawValue) ? " ✓" : ""
                            Text("\(Self.localizedName(for: lang.rawValue)) (\(lang.rawValue.uppercased()))\(suffix)")
                        }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(
                            String(
                                format: String(localized: "All %lld"),
                                Int64(GrammarLanguage.allCases.count)
                            )
                        )
                        .font(.caption.weight(.bold))
                        Image(systemName: "chevron.down")
                            .font(.caption2.weight(.bold))
                    }
                    .foregroundStyle(VipiPalette.color(.action))
                    .frame(minHeight: 44)
                }
                .accessibilityIdentifier("grammar-lab-all-languages")
            }

            LazyVGrid(columns: columns, spacing: 10) {
                ForEach(orderedLanguages.prefix(12), id: \.rawValue) { lang in
                    packTile(for: lang)
                }
            }
        }
    }

    private func packTile(for lang: GrammarLanguage) -> some View {
        let code = lang.rawValue
        let isSelected = lang == activeLanguage
        let packState = packStore.state(for: code)
        let sizeText = packStore.gzipSizeMiB(for: code).map { String(format: "%.1f MiB", $0) } ?? ""
        return ZStack(alignment: .bottomTrailing) {
            Button {
                selectLanguage(code, resetDraft: true)
                if case .idle = packState {
                    let allowCellular = state.allowCellularDownloads
                    Task { _ = try? await packStore.ensurePackInstalled(code, allowCellular: allowCellular) }
                } else if case .failed = packState {
                    let allowCellular = state.allowCellularDownloads
                    Task { _ = try? await packStore.ensurePackInstalled(code, allowCellular: allowCellular) }
                }
            } label: {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .center) {
                        Text(code.uppercased())
                            .font(.caption2.weight(.bold).monospaced())
                            .foregroundStyle(isSelected ? VipiPalette.color(.action) : VipiPalette.color(.secondary))
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(VipiPalette.color(.canvas), in: Capsule())
                        Spacer()
                        packStatusBadge(state: packState, code: code)
                    }
                    Text(Self.localizedName(for: code))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .lineLimit(1)
                    Text(packSubtitle(state: packState, sizeText: sizeText))
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(
                            packState == .installed
                                ? GrammarAnatomyPalette.accentColor(for: .modifier)
                                : VipiPalette.color(.secondary)
                        )
                        .padding(.trailing, packState == .installed ? 28 : 0)
                }
                .padding(12)
                .frame(maxWidth: .infinity, minHeight: 92, alignment: .leading)
                .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                        .strokeBorder(
                            isSelected ? VipiPalette.color(.action) : VipiPalette.color(.separator),
                            lineWidth: isSelected ? 1.5 : 0.9
                        )
                )
            }
            .buttonStyle(VipiPressStyle(scale: 0.97))
            .accessibilityAddTraits(isSelected ? .isSelected : [])
            .accessibilityIdentifier("grammar-lab-lang-\(code)")

            if packState == .installed {
                Button(role: .destructive) {
                    confirmRemoveLanguage = code
                } label: {
                    Image(systemName: "trash")
                        .font(.caption2)
                        .foregroundStyle(VipiPalette.color(.secondary))
                        .frame(width: 44, height: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(
                    String(format: String(localized: "Remove %@ pack"), Self.localizedName(for: code))
                )
            }
        }
    }

    @ViewBuilder private func packStatusBadge(state: GrammarPackStore.DownloadState, code: String) -> some View {
        switch state {
        case .installed:
            Image(systemName: "checkmark.circle.fill")
                .font(.body)
                .foregroundStyle(GrammarAnatomyPalette.accentColor(for: .modifier))
        case .downloading(let progress):
            ZStack {
                Circle()
                    .stroke(VipiPalette.color(.separator), lineWidth: 2.5)
                Circle()
                    .trim(from: 0, to: max(0.05, min(1.0, progress)))
                    .stroke(VipiPalette.color(.action), style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                    .rotationEffect(.degrees(-90))
            }
            .frame(width: 20, height: 20)
        case .verifying:
            ProgressView().controlSize(.mini)
        case .failed:
            Image(systemName: "exclamationmark.circle.fill")
                .font(.body)
                .foregroundStyle(VipiPalette.color(.failed))
        case .idle:
            Image(systemName: "arrow.down.circle")
                .font(.body)
                .foregroundStyle(VipiPalette.color(.action))
                .accessibilityIdentifier(
                    code == activeLanguage.rawValue ? "grammar-lab-download-button" : "grammar-pack-dl-\(code)"
                )
        }
    }

    private func packSubtitle(state: GrammarPackStore.DownloadState, sizeText: String) -> String {
        switch state {
        case .installed: String(localized: "Ready offline")
        case .downloading(let p): "\(Int((max(0, min(1, p)) * 100).rounded()))%"
        case .verifying: String(localized: "Verifying…")
        case .failed: String(localized: "Retry")
        case .idle: sizeText.isEmpty ? String(localized: "Download") : sizeText
        }
    }

    private func selectLanguage(_ code: String, resetDraft: Bool) {
        let resolved = GrammarLanguage.resolve(code)?.rawValue ?? GrammarLanguage.es.rawValue
        selectedLanguageCode = resolved
        showInlineBreakdown = false
        if resetDraft {
            sampleText = Self.defaultSampleText(for: resolved)
        }
    }

    static func localizedName(for code: String) -> String {
        let normalized = GrammarLanguage.resolve(code)?.rawValue ?? code
        return Locale.current.localizedString(forLanguageCode: normalized)?.localizedCapitalized
            ?? normalized.uppercased()
    }

    static func defaultSampleText(for code: String) -> String {
        let normalized = GrammarLanguage.resolve(code)?.rawValue ?? code
        let lessonKey = normalized == "nb" ? "no" : normalized
        return BundledImmersionExample.languages[lessonKey]?.text
            ?? BundledImmersionExample.languages["en"]?.text
            ?? ""
    }

    static func orderedLanguages(
        targetLanguage: String,
        knownLanguage: String,
        installedCodes: Set<String>,
        activeLanguage: String? = nil
    ) -> [GrammarLanguage] {
        var result: [GrammarLanguage] = []
        var seen = Set<GrammarLanguage>()

        func appendIfValid(_ raw: String) {
            if let lang = GrammarLanguage.resolve(raw), seen.insert(lang).inserted {
                result.append(lang)
            }
        }

        if let activeLanguage { appendIfValid(activeLanguage) }
        appendIfValid(targetLanguage)
        for code in installedCodes.sorted() { appendIfValid(code) }
        appendIfValid(knownLanguage)
        for common in ["es", "fr", "pt", "it", "de", "ja", "ko", "zh", "ar", "hi", "ru", "tr"] {
            appendIfValid(common)
        }
        for lang in GrammarLanguage.allCases where seen.insert(lang).inserted {
            result.append(lang)
        }
        return result
    }
}
