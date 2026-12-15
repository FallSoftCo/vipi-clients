import SwiftUI
import UIKit

private struct DependencyNotice: Decodable, Identifiable {
    let id: String
    let title: String
    let file: String
    let sha256: String
    let origin: String
    var text: String {
        guard let url = Bundle.main.url(forResource: file, withExtension: nil, subdirectory: "ThirdPartyNotices"),
            let value = try? String(contentsOf: url, encoding: .utf8)
        else { return String(localized: "This notice could not be opened.") }
        return value
    }
    static var all: [Self] {
        guard let url = Bundle.main.url(forResource: "index", withExtension: "json", subdirectory: "ThirdPartyNotices"),
            let bytes = try? Data(contentsOf: url), let entries = try? JSONDecoder().decode([Self].self, from: bytes)
        else { return [] }
        return entries.filter { !$0.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty }
    }
}
struct NoticesView: View {
    private let entries = DependencyNotice.all
    private let pronunciationStore: NativePronunciationStore = .shared
    @State private var pronunciationCredits: [PronunciationAttributionEntry] = []

    var body: some View {
        List {
            Section {
                Text(
                    "Vipi is made with open-source software and the native services listed here. Each component retains its own license."
                )
                Link(destination: URL(string: "https://github.com/FallSoftCo/vipi-clients/releases")!) {
                    Text("Vipi source code")
                }.accessibilityIdentifier("vipi-source-releases")
            }
            if !pronunciationCredits.isEmpty {
                Section("Human pronunciation packs") {
                    ForEach(pronunciationCredits) { credit in
                        VStack(alignment: .leading, spacing: 3) {
                            Text("\(credit.speakerName) · \(credit.source)")
                                .font(.body)
                            Text("\(credit.language.uppercased()) · \(credit.licenseSPDX)")
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                            if let url = Self.allowedAttributionURL(credit.baseURL) {
                                Link(credit.baseURL, destination: url)
                                    .font(.caption2)
                            }
                        }
                        .padding(.vertical, 2)
                    }
                }
            }
            if entries.isEmpty { Text("Notices could not be opened. Please reopen Vipi.") }
            ForEach(entries) { entry in
                NavigationLink(entry.title) {
                    NoticeTextView(text: entry.text).navigationTitle(entry.title).navigationBarTitleDisplayMode(.inline)
                }
            }
        }
        .scrollContentBackground(.hidden)
        .background(VipiDesign.canvas)
        .navigationTitle("Licenses and notices")
        .navigationBarTitleDisplayMode(.inline)
        .task(id: pronunciationStore.revision) {
            let storage = pronunciationStore.storage
            let credits = await Task.detached(priority: .utility) {
                storage.collectAllAttributionEntries()
            }.value
            guard !Task.isCancelled else { return }
            pronunciationCredits = credits
        }
    }

    static func allowedAttributionURL(_ raw: String) -> URL? {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty,
            let url = URL(string: trimmed),
            let scheme = url.scheme?.lowercased(),
            scheme == "https" || scheme == "http",
            let host = url.host,
            !host.isEmpty
        else { return nil }
        return url
    }
}
private struct NoticeTextView: UIViewRepresentable {
    let text: String
    func makeUIView(context: Context) -> UITextView {
        let view = UITextView()
        view.isEditable = false
        view.isSelectable = true
        view.dataDetectorTypes = [.link]
        view.adjustsFontForContentSizeCategory = true
        view.font = .preferredFont(forTextStyle: .body)
        view.textColor = .label
        view.backgroundColor = UIColor(VipiDesign.canvas)
        view.textContainerInset = UIEdgeInsets(top: 20, left: 20, bottom: 20, right: 20)
        view.text = text
        return view
    }
    func updateUIView(_ view: UITextView, context: Context) { if view.text != text { view.text = text } }
}
