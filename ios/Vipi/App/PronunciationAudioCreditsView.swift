import SwiftUI
import VipiCore

/// Lazy-loaded, searchable, CC-BY 4.0 §3(a)-compliant attribution & license credits screen for
/// open-licensed human pronunciation recordings installed or cached on this device.
struct PronunciationAudioCreditsView: View {
    struct LanguageCreditGroup: Identifiable, Equatable, Sendable {
        let languageCode: String
        let languageName: String
        let entries: [PronunciationAttributionEntry]

        var id: String { languageCode }
    }

    static let modificationDisclosureText =
        "Audio recordings are trimmed, band-pass filtered, loudness-normalized to -16 LUFS, and encoded as 48 kHz Ogg Opus for consistent playback; word-extracted clips from Common Voice / FLEURS are segmented from open-licensed sentences via forced alignment. Spoken content is unmodified; licensed audio is provided as-is without warranties."

    var store: NativePronunciationStore = .shared
    @State private var credits: [PronunciationAttributionEntry] = []
    @State private var loaded = false
    @State private var searchText = ""
    @State private var expandedLanguages: Set<String> = []

    var body: some View {
        let _ = store.revision
        let groups = Self.filteredGroups(entries: credits, query: searchText)
        let noticeLinks = store.installedLanguageNoticeLinks()
        let isSearching = !searchText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty

        List {
            Section("Overview & processing disclosure") {
                Text(
                    "Vipi uses exclusively commercial-safe, open-licensed human pronunciation recordings verified against strict SPDX allowlists (CC0, Public Domain, CC-BY, and CC-BY-SA)."
                )
                .font(.footnote)
                .foregroundStyle(VipiDesign.secondary)
                .fixedSize(horizontal: false, vertical: true)

                Text(Self.modificationDisclosureText)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.ink)
                    .fixedSize(horizontal: false, vertical: true)
                    .accessibilityIdentifier("pronunciation-modification-disclosure")
            }

            Section("Full attribution ledgers") {
                if let rootLedgerURL = PronunciationAttributionFormatter.allowedAttributionURL(
                    PronunciationAttributionFormatter.cdnFullNoticesURLString)
                {
                    Link(destination: rootLedgerURL) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Full third-party audio notices ledger (JSON)")
                                .font(.body)
                            Text(PronunciationAttributionFormatter.cdnFullNoticesURLString)
                                .font(.caption2)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                    .accessibilityIdentifier("pronunciation-cdn-notices-ledger")
                }

                ForEach(noticeLinks, id: \.language) { item in
                    Link(destination: item.url) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(item.displayName) audio notices")
                                .font(.body)
                            Text(item.url.absoluteString)
                                .font(.caption2)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                }
            }

            Section("Open licenses") {
                ForEach(VpackLicense.humanCases, id: \.self) { license in
                    if let url = PronunciationAttributionFormatter.allowedAttributionURL(license.legalURL) {
                        Link(destination: url) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(license.spdxLabel)
                                    .font(.body)
                                Text(license.displayName)
                                    .font(.caption)
                                    .foregroundStyle(VipiDesign.secondary)
                            }
                        }
                    }
                }
            }

            Section("Installed & cached speaker credits") {
                if !loaded {
                    ProgressView("Loading audio credits…")
                        .frame(maxWidth: .infinity, alignment: .center)
                } else if credits.isEmpty {
                    Text(
                        "No offline human pronunciation packs or cached audio bundles are installed on this device yet."
                    )
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                } else if groups.isEmpty {
                    Text("No speaker credits match “\(searchText)”.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                } else {
                    ForEach(groups) { group in
                        DisclosureGroup(isExpanded: expansionBinding(for: group.languageCode, forceOpen: isSearching)) {
                            ForEach(group.entries) { credit in
                                creditRow(credit)
                            }
                        } label: {
                            HStack {
                                Text(group.languageName)
                                    .font(.body.weight(.medium))
                                Spacer()
                                Text(
                                    group.entries.count == 1
                                        ? "1 credit"
                                        : "\(group.entries.count) credits"
                                )
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                            }
                        }
                    }
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(VipiDesign.canvas)
        .navigationTitle("Human pronunciation audio")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(
            text: $searchText,
            placement: .navigationBarDrawer(displayMode: .automatic),
            prompt: "Search speaker, source, language, or license"
        )
        .task(id: store.revision) {
            let entries = await store.loadAttributionEntries()
            guard !Task.isCancelled else { return }
            credits = entries
            loaded = true
        }
    }

    @ViewBuilder
    private func creditRow(_ credit: PronunciationAttributionEntry) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text("\(credit.speakerName) · \(credit.displaySource)")
                .font(.body)
                .fixedSize(horizontal: false, vertical: true)

            HStack(spacing: 12) {
                if let licenseURL = PronunciationAttributionFormatter.allowedAttributionURL(credit.licenseURL) {
                    Link(credit.licenseSPDX, destination: licenseURL)
                        .font(.caption)
                        .buttonStyle(.borderless)
                } else {
                    Text(credit.licenseSPDX)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }

                if let sourceURL = PronunciationAttributionFormatter.allowedAttributionURL(credit.baseURL) {
                    Link("Source", destination: sourceURL)
                        .font(.caption)
                        .buttonStyle(.borderless)
                }
            }

            if !credit.baseURL.isEmpty {
                Text(credit.baseURL)
                    .font(.caption2)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
                    .truncationMode(.middle)
            }
        }
        .padding(.vertical, 2)
    }

    private func expansionBinding(for languageCode: String, forceOpen: Bool) -> Binding<Bool> {
        Binding(
            get: { forceOpen || expandedLanguages.contains(languageCode) },
            set: { isOpen in
                if isOpen {
                    expandedLanguages.insert(languageCode)
                } else {
                    expandedLanguages.remove(languageCode)
                }
            }
        )
    }

    static func filteredGroups(
        entries: [PronunciationAttributionEntry],
        query: String
    ) -> [LanguageCreditGroup] {
        let needle = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        var byLanguage: [String: [PronunciationAttributionEntry]] = [:]
        for entry in entries {
            if !needle.isEmpty {
                let langName = entry.languageDisplayName.lowercased()
                let matches =
                    entry.speakerName.lowercased().contains(needle)
                    || entry.source.lowercased().contains(needle)
                    || entry.displaySource.lowercased().contains(needle)
                    || entry.language.lowercased().contains(needle)
                    || langName.contains(needle)
                    || entry.licenseSPDX.lowercased().contains(needle)
                    || entry.license.displayName.lowercased().contains(needle)
                if !matches { continue }
            }
            byLanguage[entry.language, default: []].append(entry)
        }
        return byLanguage.map { code, items in
            let sortedItems = items.sorted { lhs, rhs in
                if lhs.displaySource != rhs.displaySource { return lhs.displaySource < rhs.displaySource }
                if lhs.speakerName != rhs.speakerName { return lhs.speakerName < rhs.speakerName }
                if lhs.licenseSPDX != rhs.licenseSPDX { return lhs.licenseSPDX < rhs.licenseSPDX }
                return lhs.baseURL < rhs.baseURL
            }
            return LanguageCreditGroup(
                languageCode: code,
                languageName: PronunciationAttributionFormatter.languageDisplayName(for: code),
                entries: sortedItems
            )
        }.sorted { lhs, rhs in
            if lhs.languageName != rhs.languageName { return lhs.languageName < rhs.languageName }
            return lhs.languageCode < rhs.languageCode
        }
    }
}
