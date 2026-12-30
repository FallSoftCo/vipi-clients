import SwiftUI
import VipiCore

/// Open editorial Grammar screen surfaced from `"Me"` and `Alone Time`.
/// Zero cloud calls, zero language dropdown, zero 65-language pill bar — focuses cleanly on
/// the active conversation/learning language with in-place offline activation.
struct GrammarLabView: View {
    @Environment(AppState.self) private var state
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    var packStore: GrammarPackStore = .shared
    @State private var sampleText: String = ""
    @State private var showInlineBreakdown: Bool = false
    @State private var showFullSheet: Bool = false
    @State private var showCustomInput: Bool = false
    @State private var confirmRemoveLanguage: String?

    private var activeLanguage: GrammarLanguage {
        GrammarLanguage.resolve(state.targetLanguage)
            ?? GrammarLanguage.resolve(state.knownLanguage)
            ?? .es
    }

    private var trimmedDraft: String {
        sampleText.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    private var activeSentence: String {
        trimmedDraft.isEmpty ? Self.defaultSampleText(for: activeLanguage.rawValue) : trimmedDraft
    }

    private var otherInstalledLanguages: [GrammarLanguage] {
        packStore.installedLanguages
            .sorted()
            .compactMap(GrammarLanguage.resolve)
            .filter { $0 != activeLanguage }
    }

    var body: some View {
        let activeCode = activeLanguage.rawValue
        let _ = packStore.states[activeCode]
        let isActivePackInstalled =
            packStore.installedLanguages.contains(activeCode) || packStore.isInstalled(activeCode)
        let suppressStatusSection = Self.shouldSuppressStatusSection(
            showInlineBreakdown: showInlineBreakdown,
            hasActiveSentence: !activeSentence.isEmpty,
            isPackInstalled: isActivePackInstalled
        )
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                sampleSection
                if !suppressStatusSection {
                    Divider().overlay(VipiPalette.color(.separator))
                    activePackStatusSection
                }
                customSentenceDisclosure
                if !otherInstalledLanguages.isEmpty {
                    installedPacksSection
                }
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 16)
        }
        .background(VipiPalette.color(.canvas))
        .navigationTitle(Text("Grammar"))
        .navigationBarTitleDisplayMode(.inline)
        .accessibilityIdentifier("grammar-lab-view")
        .onAppear {
            if sampleText.isEmpty {
                sampleText = Self.defaultSampleText(for: activeLanguage.rawValue)
            }
        }
        .fullScreenCover(isPresented: $showFullSheet) {
            GrammarSheetView(
                text: activeSentence,
                language: activeLanguage.rawValue,
                messageID: "grammar-preview-\(activeLanguage.rawValue)",
                allowCellularDownloads: state.allowCellularDownloads,
                packStore: packStore,
                onDismiss: { showFullSheet = false }
            )
        }
        .confirmationDialog(
            Text("Remove offline grammar notes?"),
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
                    Text(String(format: String(localized: "Remove %@"), Self.localizedName(for: code)))
                }
            }
            Button("Cancel", role: .cancel) { confirmRemoveLanguage = nil }
        }
    }

    private var sampleSection: some View {
        let activeCode = activeLanguage.rawValue
        let languageName = Self.localizedName(for: activeCode)
        return VStack(alignment: activeLanguage.isRTL ? .trailing : .leading, spacing: 12) {
            Text(languageName)
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.secondary))

            Group {
                if showInlineBreakdown && !activeSentence.isEmpty {
                    GrammarZoomInlineView(
                        text: activeSentence,
                        language: activeCode,
                        messageID: "grammar-preview-\(activeCode)",
                        allowCellularDownloads: state.allowCellularDownloads,
                        packStore: packStore,
                        inBubble: false,
                        onExpandFull: { showFullSheet = true },
                        onCollapse: {
                            withVipiAnimation(
                                VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                            ) {
                                showInlineBreakdown = false
                            }
                        }
                    )
                    .transition(
                        reduceMotion
                            ? .opacity
                            : .opacity.combined(with: .scale(scale: 0.96, anchor: .topLeading))
                    )
                } else {
                    Button {
                        withVipiAnimation(
                            VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade
                        ) {
                            showInlineBreakdown = true
                        }
                    } label: {
                        VStack(alignment: activeLanguage.isRTL ? .trailing : .leading, spacing: 6) {
                            Text(activeSentence)
                                .font(
                                    .system(.title2, design: activeLanguage.isRTL ? .default : .serif)
                                        .weight(.medium)
                                )
                                .foregroundStyle(VipiPalette.color(.ink))
                                .multilineTextAlignment(activeLanguage.isRTL ? .trailing : .leading)
                                .frame(maxWidth: .infinity, alignment: activeLanguage.isRTL ? .trailing : .leading)
                            Text("Pinch a message with two fingers, or tap here to see word notes.")
                                .font(.caption)
                                .foregroundStyle(VipiPalette.color(.secondary))
                        }
                        .padding(.vertical, 6)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                    .transition(.opacity)
                }
            }
            .animation(reduceMotion ? VipiMotion.reducedFade : VipiMotion.smooth, value: showInlineBreakdown)
            .environment(\.layoutDirection, activeLanguage.isRTL ? .rightToLeft : .leftToRight)
            .grammarPinchZoom(
                level: showInlineBreakdown ? .inlineGloss : .resting,
                isAvailable: true,
                onExpandInline: { showInlineBreakdown = true },
                onExpandFull: { showFullSheet = true },
                onCollapseInline: { showInlineBreakdown = false }
            )
            .accessibilityIdentifier("grammar-lab-demo-bubble")

            HStack(spacing: 16) {
                Button {
                    withVipiAnimation(VipiMotion.smooth, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                        showInlineBreakdown.toggle()
                    }
                } label: {
                    Text(showInlineBreakdown ? "Hide word notes" : "Word notes")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.action))
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("grammar-lab-inline-button")

                Button {
                    showFullSheet = true
                } label: {
                    Text("Full breakdown")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiPalette.color(.onAction))
                        .padding(.horizontal, 18)
                        .frame(minHeight: 44)
                        .background(VipiPalette.color(.action), in: Capsule())
                }
                .buttonStyle(VipiPressStyle(scale: 0.97))
                .accessibilityIdentifier("grammar-lab-full-button")
            }
        }
    }

    private var activePackStatusSection: some View {
        let code = activeLanguage.rawValue
        let name = Self.localizedName(for: code)
        let packState = packStore.state(for: code)
        let sizeText = packStore.gzipSizeMiB(for: code).map { String(format: "%.1f MiB", $0) } ?? ""
        return VStack(alignment: .leading, spacing: 8) {
            Text("Offline notes")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))
            switch packState {
            case .installed:
                HStack {
                    Label(
                        String(format: String(localized: "%@ is ready offline"), name),
                        systemImage: "checkmark.circle.fill"
                    )
                    .font(.subheadline)
                    .foregroundStyle(GrammarAnatomyPalette.accentColor(for: .modifier))
                    Spacer()
                    Button(role: .destructive) {
                        confirmRemoveLanguage = code
                    } label: {
                        Text("Remove")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.secondary))
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
            case .downloading(let progress):
                let clamped = max(0, min(1, progress))
                ProgressView(value: clamped)
                    .tint(VipiPalette.color(.action))
                Text(
                    String(
                        format: String(localized: "Downloading %@ grammar… %lld%%"),
                        name,
                        Int64((clamped * 100).rounded())
                    )
                )
                .font(.caption)
                .foregroundStyle(VipiPalette.color(.secondary))
            case .verifying:
                HStack(spacing: 8) {
                    ProgressView().controlSize(.small)
                    Text("Preparing offline notes…")
                        .font(.caption)
                        .foregroundStyle(VipiPalette.color(.secondary))
                }
            case .failed(let message):
                Text(message)
                    .font(.caption)
                    .foregroundStyle(VipiPalette.color(.failed))
                downloadActionButton(code: code, label: String(localized: "Try again"))
            case .idle:
                let baseLabel = String(format: String(localized: "Download %@"), name)
                downloadActionButton(code: code, label: sizeText.isEmpty ? baseLabel : "\(baseLabel) (\(sizeText))")
            }
        }
    }

    private func downloadActionButton(code: String, label: String) -> some View {
        Button {
            let allowCellular = state.allowCellularDownloads
            Task { _ = try? await packStore.ensurePackInstalled(code, allowCellular: allowCellular) }
        } label: {
            Label(label, systemImage: "arrow.down.circle.fill")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.onAction))
                .padding(.horizontal, 16)
                .frame(minHeight: 44)
                .background(VipiPalette.color(.action), in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("grammar-lab-download-button")
    }

    private var customSentenceDisclosure: some View {
        VStack(alignment: .leading, spacing: 8) {
            Divider().overlay(VipiPalette.color(.separator))
            Button {
                withVipiAnimation(VipiMotion.snappy, reduceMotion: reduceMotion, reduced: VipiMotion.reducedFade) {
                    showCustomInput.toggle()
                }
            } label: {
                HStack {
                    Text("Try your own sentence")
                        .font(.subheadline.weight(.medium))
                    Spacer()
                    Image(systemName: showCustomInput ? "chevron.up" : "chevron.down")
                        .font(.caption.weight(.semibold))
                }
                .foregroundStyle(VipiPalette.color(.secondary))
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            if showCustomInput {
                TextField(
                    "",
                    text: $sampleText,
                    prompt: Text(String(localized: "Type or paste a sentence to analyze…"))
                        .foregroundStyle(VipiPalette.color(.secondary)),
                    axis: .vertical
                )
                .lineLimit(2...4)
                .padding(.vertical, 8)
                .foregroundStyle(VipiPalette.color(.ink))
                .overlay(alignment: .bottom) {
                    Rectangle().fill(VipiPalette.color(.outline).opacity(0.45)).frame(height: 1)
                }
                .environment(\.layoutDirection, activeLanguage.isRTL ? .rightToLeft : .leftToRight)
                .accessibilityLabel(Text(String(localized: "Try your own sentence")))
                .accessibilityIdentifier("grammar-lab-input")
                .transition(reduceMotion ? .opacity : .move(edge: .top).combined(with: .opacity))
            }
        }
    }

    private var installedPacksSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            Divider().overlay(VipiPalette.color(.separator))
            Text("Other downloaded languages")
                .font(.caption.weight(.semibold))
                .foregroundStyle(VipiPalette.color(.secondary))
            ForEach(otherInstalledLanguages, id: \.rawValue) { lang in
                HStack {
                    Text(Self.localizedName(for: lang.rawValue))
                        .font(.subheadline)
                        .foregroundStyle(VipiPalette.color(.ink))
                    Spacer()
                    Button(role: .destructive) {
                        confirmRemoveLanguage = lang.rawValue
                    } label: {
                        Text("Remove")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiPalette.color(.secondary))
                            .frame(minHeight: 44)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    static func shouldSuppressStatusSection(
        showInlineBreakdown: Bool,
        hasActiveSentence: Bool,
        isPackInstalled: Bool
    ) -> Bool {
        showInlineBreakdown && hasActiveSentence && !isPackInstalled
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
