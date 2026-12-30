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

    var body: some View {
        List {
            Section {
                VipiBrandText(
                    "Vipi is made with open-source software and the native services listed here. Each component retains its own license.",
                    baseFontSize: 17
                )
                Link(destination: URL(string: "https://github.com/FallSoftCo/vipi-clients/releases")!) {
                    VipiBrandText("Vipi source code", baseFontSize: 17, useBrandTint: false)
                }.accessibilityIdentifier("vipi-source-releases")
            }
            Section("Human pronunciation audio") {
                NavigationLink("Human pronunciation audio") {
                    PronunciationAudioCreditsView()
                }
                .accessibilityIdentifier("human-pronunciation-audio-notice")
            }
            if entries.isEmpty {
                VipiBrandText("Notices could not be opened. Please reopen Vipi.", baseFontSize: 17)
            }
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
    }

    static let humanPronunciationAudioNoticeText = """
        Vipi uses exclusively commercial-safe, open-licensed human pronunciation recordings verified against strict SPDX allowlists (CC0, Public Domain, CC-BY, CC-BY-SA).

        \(PronunciationAudioCreditsView.modificationDisclosureText)

        Audio packs may incorporate recordings from the following open-licensed sources, each retaining its original speaker attribution and license metadata embedded directly in every .vpack container:

        • Lingua Libre (CC0-1.0, CC-BY-4.0, CC-BY-SA-4.0)
          https://lingualibre.org

        • Wikimedia Commons (Public Domain, CC0-1.0, CC-BY-3.0, CC-BY-4.0, CC-BY-SA-3.0, CC-BY-SA-4.0)
          https://commons.wikimedia.org

        • Wiktionary (CC-BY-SA-3.0, CC-BY-SA-4.0)
          https://www.wiktionary.org

        • Shtooka Project (CC-BY-2.0-FR, CC-BY-3.0, CC-BY-4.0, CC-BY-SA-4.0)
          https://shtooka.net

        • Tatoeba (CC0-1.0, CC-BY-2.0-FR, CC-BY-4.0)
          https://tatoeba.org

        • Google FLEURS (CC-BY-4.0)
          https://huggingface.co/datasets/google/fleurs

        • Mozilla Common Voice (CC0-1.0)
          https://commonvoice.mozilla.org

        When offline pronunciation packs or cached buckets are installed on this device, per-speaker attributions, source names, licenses, and reference links appear in the Human pronunciation audio credits screen.
        """

    static func allowedAttributionURL(_ raw: String) -> URL? {
        PronunciationAttributionFormatter.allowedAttributionURL(raw)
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
