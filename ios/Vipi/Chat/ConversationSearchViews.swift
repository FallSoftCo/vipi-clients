import SwiftUI
import VipiCore

/// Local encrypted in-chat search sheet for 1:1 and Group conversations matching message text,
/// cached translations, cached photo labels & OCR text, link titles/hosts, SmartLinkClassifier
/// service names (Spotify, YouTube, Maps, etc.), and cached offline voice transcripts.
struct ConversationSearchSheet: View {
    let title: String
    let senderName: (ConversationSearchResult) -> String
    let runSearch: (String) async -> [ConversationSearchResult]
    let onSelect: (ConversationSearchResult) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var results: [ConversationSearchResult] = []
    @State private var searching = false
    @FocusState private var fieldFocused: Bool

    private var hasQuery: Bool {
        !BilingualSearchMatcher.tokens(in: query).isEmpty
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                searchField
                    .padding(.horizontal, 16)
                    .padding(.top, 10)
                    .padding(.bottom, 10)

                Divider().overlay(VipiDesign.separator)

                ScrollView {
                    LazyVStack(spacing: 10) {
                        if !hasQuery {
                            promptView
                        } else if searching && results.isEmpty {
                            ProgressView("Searching on this device…")
                                .padding(.vertical, 48)
                        } else if results.isEmpty {
                            emptyResultsView
                        } else {
                            ForEach(results) { item in
                                Button {
                                    onSelect(item)
                                } label: {
                                    resultRow(item)
                                }
                                .buttonStyle(.plain)
                                .accessibilityIdentifier("chat-search-result-\(item.id.uuidString.lowercased())")
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                }
                .scrollDismissesKeyboard(.interactively)
            }
            .background(VipiDesign.canvas)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                        .accessibilityIdentifier("chat-search-done")
                }
            }
            .onAppear { fieldFocused = true }
            .task(id: query) {
                let current = query
                guard !BilingualSearchMatcher.tokens(in: current).isEmpty else {
                    results = []
                    searching = false
                    return
                }
                searching = true
                do { try await Task.sleep(for: .milliseconds(90)) } catch { return }
                let found = await runSearch(current)
                guard !Task.isCancelled else { return }
                results = found
                searching = false
            }
        }
        .presentationDetents([.medium, .large])
        .accessibilityIdentifier("conversation-search-sheet")
    }

    private var searchField: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
                .accessibilityHidden(true)

            TextField(
                String(localized: "Messages, translations, photos, or services"),
                text: $query
            )
            .focused($fieldFocused)
            .textInputAutocapitalization(.never)
            .autocorrectionDisabled()
            .font(.subheadline)
            .foregroundStyle(VipiDesign.ink)
            .accessibilityIdentifier("chat-search-field")

            if !query.isEmpty {
                Button {
                    query = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.subheadline)
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(minWidth: 36, minHeight: 36)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Clear search")
            }
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 42)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
    }

    private var promptView: some View {
        VStack(spacing: 10) {
            Image(systemName: "magnifyingglass")
                .font(.title2)
                .foregroundStyle(VipiDesign.secondary)
            Text("Search this conversation privately")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
            Text(
                "Matches words in either language, photo tags & text, shared links, and services like Spotify or Maps."
            )
            .font(.footnote)
            .foregroundStyle(VipiDesign.secondary)
            .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 48)
        .frame(maxWidth: .infinity)
    }

    private var emptyResultsView: some View {
        VStack(spacing: 8) {
            Image(systemName: "text.magnifyingglass")
                .font(.title2)
                .foregroundStyle(VipiDesign.secondary)
            Text("No matches for “\(query.trimmingCharacters(in: .whitespacesAndNewlines))”")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.ink)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 48)
        .frame(maxWidth: .infinity)
    }

    private func resultRow(_ item: ConversationSearchResult) -> some View {
        let dateText = Date(timeIntervalSince1970: Double(item.timestampMs) / 1000)
            .formatted(date: .abbreviated, time: .shortened)
        return VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Text(verbatim: senderName(item))
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Spacer(minLength: 4)
                Text(verbatim: dateText)
                    .font(.caption2)
                    .foregroundStyle(VipiDesign.secondary)
            }

            Text(verbatim: item.previewText)
                .font(.subheadline)
                .foregroundStyle(VipiDesign.ink)
                .lineLimit(2)
                .multilineTextAlignment(.leading)

            if let badge = sourceBadge(for: item) {
                HStack(spacing: 4) {
                    Image(systemName: sourceSymbol(for: item.matchSource))
                        .font(.caption2.weight(.semibold))
                    Text(verbatim: badge)
                        .font(.caption2.weight(.medium))
                        .lineLimit(1)
                }
                .foregroundStyle(VipiDesign.accent)
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(VipiDesign.subdued, in: Capsule())
            }
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
    }

    private func sourceBadge(for item: ConversationSearchResult) -> String? {
        switch item.matchSource {
        case .messageText:
            return nil
        case .translation:
            return item.matchDetail.map { String(localized: "Translation · \($0)") } ?? String(localized: "Translation")
        case .photoLabel:
            return item.matchDetail.map { String(localized: "Photo · \($0)") } ?? String(localized: "Photo")
        case .photoOCR:
            return item.matchDetail.map { String(localized: "Photo text · \($0)") } ?? String(localized: "Photo text")
        case .linkTitle:
            return item.matchDetail.map { String(localized: "Link · \($0)") } ?? String(localized: "Link")
        case .linkService:
            return item.matchDetail ?? String(localized: "Link")
        case .voiceTranscript:
            return item.matchDetail.map { String(localized: "Voice · \($0)") } ?? String(localized: "Voice note")
        }
    }

    private func sourceSymbol(for source: ConversationSearchMatchSource) -> String {
        switch source {
        case .messageText: "text.bubble"
        case .translation: "character.book.closed"
        case .photoLabel: "photo"
        case .photoOCR: "text.viewfinder"
        case .linkTitle, .linkService: "link"
        case .voiceTranscript: "waveform"
        }
    }
}
