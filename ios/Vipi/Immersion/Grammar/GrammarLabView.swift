import SwiftUI
import VipiCore

/// Standalone offline Grammar Lab surfaced directly from the `[ ⊞ ]` Capability Atlas `"Grammar"` tile
/// and Floor `-1` `"Me"` directory. Zero cloud calls — runs `0× → 1× → 2×` offline breakdowns using
/// `GrammarPackStore` and `GrammarSheetView`.
struct GrammarLabView: View {
    @Environment(AppState.self) private var state
    @State private var packStore = GrammarPackStore.shared
    @State private var selectedLanguageCode: String = ""
    @State private var sampleText: String = ""
    @State private var showInlineBreakdown: Bool = false
    @State private var showFullSheet: Bool = false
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

    private var activePackState: GrammarPackStore.DownloadState {
        let code = activeLanguage.rawValue
        if let active = packStore.states[code] { return active }
        return packStore.installedLanguages.contains(code) ? .installed : .idle
    }

    private var trimmedDraft: String {
        sampleText.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                headerCard
                languagePickerSection
                sentenceLabSection
                if showInlineBreakdown && !trimmedDraft.isEmpty {
                    GrammarZoomInlineView(
                        text: trimmedDraft,
                        language: activeLanguage.rawValue,
                        messageID: "grammar-lab-\(activeLanguage.rawValue)",
                        allowCellularDownloads: state.allowCellularDownloads,
                        onExpandFull: { showFullSheet = true },
                        onCollapse: { showInlineBreakdown = false }
                    )
                }
                offlinePackSection
            }
            .padding(18)
        }
        .background(VipiPalette.color(.canvas))
        .navigationTitle(Text("Grammar Lab"))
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
                text: trimmedDraft.isEmpty ? Self.defaultSampleText(for: activeLanguage.rawValue) : trimmedDraft,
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

    private var headerCard: some View {
        VStack(alignment: .leading, spacing: 6) {
            Label("100% Offline Grammar Lab", systemImage: "text.magnifyingglass")
                .font(.headline)
                .foregroundStyle(VipiPalette.color(.ink))
            Text(
                String(
                    format: String(
                        localized:
                            "Inspect parts of speech, lemmas, clauses, and cross-language concepts across %lld offline packs with zero cloud calls."
                    ),
                    Int64(GrammarLanguage.allCases.count)
                )
            )
            .font(.subheadline)
            .foregroundStyle(VipiPalette.color(.secondary))
            .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private var languagePickerSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Practice Language")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(orderedLanguages.prefix(12), id: \.rawValue) { lang in
                        let selected = lang == activeLanguage
                        let installed = packStore.installedLanguages.contains(lang.rawValue)
                        Button {
                            selectLanguage(lang.rawValue, resetDraft: true)
                        } label: {
                            HStack(spacing: 5) {
                                Text(Self.localizedName(for: lang.rawValue))
                                    .font(.subheadline.weight(selected ? .semibold : .regular))
                                if installed {
                                    Image(systemName: "checkmark.circle.fill")
                                        .font(.caption2)
                                }
                            }
                            .foregroundStyle(selected ? VipiPalette.color(.onAction) : VipiPalette.color(.ink))
                            .padding(.horizontal, 14)
                            .frame(minHeight: 44)
                            .background(
                                selected ? VipiPalette.color(.action) : VipiPalette.color(.surface),
                                in: Capsule()
                            )
                            .overlay(
                                Capsule().strokeBorder(
                                    selected ? Color.clear : VipiPalette.color(.outline).opacity(0.45),
                                    lineWidth: 1
                                )
                            )
                        }
                        .buttonStyle(.plain)
                        .accessibilityAddTraits(selected ? .isSelected : [])
                        .accessibilityIdentifier("grammar-lab-lang-\(lang.rawValue)")
                    }
                }
            }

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
                HStack(spacing: 6) {
                    Text(String(format: String(localized: "All %lld languages"), Int64(GrammarLanguage.allCases.count)))
                        .font(.caption.weight(.semibold))
                    Image(systemName: "chevron.down")
                        .font(.caption2.weight(.semibold))
                }
                .foregroundStyle(VipiPalette.color(.action))
                .frame(minHeight: 44)
            }
            .accessibilityIdentifier("grammar-lab-all-languages")
        }
    }

    private var sentenceLabSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Try a Sentence")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))

            TextField(
                "",
                text: $sampleText,
                prompt: Text(String(localized: "Type or paste a sentence to analyze…"))
                    .foregroundStyle(VipiPalette.color(.secondary)),
                axis: .vertical
            )
            .lineLimit(2...5)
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

            HStack(spacing: 10) {
                Button {
                    showInlineBreakdown = true
                } label: {
                    Label("Quick Breakdown", systemImage: "sparkles")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.ink))
                        .padding(.horizontal, 14)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(VipiPalette.color(.surface), in: Capsule())
                        .overlay(Capsule().strokeBorder(VipiPalette.color(.outline).opacity(0.45), lineWidth: 1))
                }
                .buttonStyle(.plain)
                .disabled(trimmedDraft.isEmpty)
                .accessibilityIdentifier("grammar-lab-inline-button")

                Button {
                    showFullSheet = true
                } label: {
                    Label("Open Full Lab", systemImage: "arrow.up.left.and.arrow.down.right")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.onAction))
                        .padding(.horizontal, 14)
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(VipiPalette.color(.action), in: Capsule())
                }
                .buttonStyle(.plain)
                .disabled(trimmedDraft.isEmpty)
                .accessibilityIdentifier("grammar-lab-full-button")
            }
        }
    }

    private var offlinePackSection: some View {
        let code = activeLanguage.rawValue
        let installed = packStore.installedLanguages.contains(code)
        let sizeText = packStore.gzipSizeMiB(for: code).map { String(format: "%.1f MiB", $0) } ?? ""
        return VStack(alignment: .leading, spacing: 10) {
            Text("Offline Grammar Pack")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))

            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(Self.localizedName(for: code))
                        .font(.headline)
                        .foregroundStyle(VipiPalette.color(.ink))
                    Spacer()
                    Text(installed ? String(localized: "Installed") : sizeText)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(
                            installed ? VipiPalette.color(.action) : VipiPalette.color(.secondary)
                        )
                }

                switch activePackState {
                case .downloading(let progress):
                    ProgressView(value: progress)
                        .tint(VipiPalette.color(.action))
                    Text("Downloading offline grammar pack…")
                        .font(.caption)
                        .foregroundStyle(VipiPalette.color(.secondary))
                case .verifying:
                    HStack(spacing: 8) {
                        ProgressView().controlSize(.small)
                        Text("Verifying grammar pack…")
                            .font(.caption)
                            .foregroundStyle(VipiPalette.color(.secondary))
                    }
                case .installed:
                    HStack {
                        Text("Ready for offline analysis.")
                            .font(.caption)
                            .foregroundStyle(VipiPalette.color(.secondary))
                        Spacer()
                        Button(role: .destructive) {
                            confirmRemoveLanguage = code
                        } label: {
                            Text("Remove")
                                .font(.caption.weight(.semibold))
                                .frame(minHeight: 44)
                        }
                    }
                case .failed(let message):
                    Text(message)
                        .font(.caption)
                        .foregroundStyle(VipiPalette.color(.failed))
                    downloadPackButton(code: code, sizeText: sizeText)
                case .idle:
                    Text("Download once to inspect grammar offline on this device.")
                        .font(.caption)
                        .foregroundStyle(VipiPalette.color(.secondary))
                    downloadPackButton(code: code, sizeText: sizeText)
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(VipiPalette.color(.surface), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
    }

    private func downloadPackButton(code: String, sizeText: String) -> some View {
        Button {
            let allowCellular = state.allowCellularDownloads
            Task { _ = try? await packStore.ensurePackInstalled(code, allowCellular: allowCellular) }
        } label: {
            Label(
                sizeText.isEmpty
                    ? String(localized: "Download pack")
                    : String(format: String(localized: "Download pack (%@)"), sizeText),
                systemImage: "arrow.down.circle.fill"
            )
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(VipiPalette.color(.onAction))
            .padding(.horizontal, 16)
            .frame(minHeight: 44)
            .background(VipiPalette.color(.action), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("grammar-lab-download-button")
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
