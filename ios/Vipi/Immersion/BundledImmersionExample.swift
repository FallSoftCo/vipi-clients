import SwiftUI
import VipiCore

/// An authored invitation, rendered in the same language pair selected for chat.
enum BundledImmersionExample {
    struct Language: Decodable {
        let text: String
        let coffee: String
        let tomorrow: String
    }

    private struct Lesson: Decodable {
        let languages: [String: Language]
    }

    static let languages: [String: Language] = {
        guard let url = Bundle.main.url(forResource: "coffee-lesson", withExtension: "json"),
            let data = try? Data(contentsOf: url),
            let lesson = try? JSONDecoder().decode(Lesson.self, from: data)
        else { return [:] }
        return lesson.languages
    }()

    static func presentation(for pair: TranslationPair) -> ImmersionPresentation? {
        guard let source = languages[pair.source], let target = languages[pair.target] else { return nil }
        let useCoffee = source.coffee.caseInsensitiveCompare(target.coffee) != .orderedSame
        let original = useCoffee ? source.coffee : source.tomorrow
        let translated = useCoffee ? target.coffee : target.tomorrow
        let range = (source.text as NSString).range(of: original)
        let targetRange = (target.text as NSString).range(of: translated)
        guard range.location != NSNotFound, targetRange.location != NSNotFound else { return nil }
        return .complete(
            .init(
                original: source.text, translation: target.text,
                spans: [.init(range: range, original: original, translated: translated, targetRange: targetRange)]))
    }
}

struct BundledImmersionPreview: View {
    let pair: TranslationPair
    let mode: ImmersionMode
    @State private var speech = SpeechPlayback()
    @Environment(\.scenePhase) private var scenePhase

    private var shallow: Bool { mode == .incremental }
    private var messageID: String { "coffee-invitation-" + pair.source + "-" + pair.target }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label {
                VStack(alignment: .leading, spacing: 3) {
                    Text("Example")
                    Text(
                        "\(VipiLanguage.named(pair.source).localizedName) → \(VipiLanguage.named(pair.target).localizedName)"
                    )
                }
            } icon: {
                Image(systemName: "character.book.closed")
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(VipiDesign.secondary)
            .accessibilityIdentifier("immersion-example-pair")
            if let example = BundledImmersionExample.presentation(for: pair) {
                MessageBubbleRow(outgoing: false) {
                    ImmersionBubble(
                        result: example, speech: speech, sourceLanguage: pair.source, targetLanguage: pair.target,
                        messageID: messageID, embedded: true, incremental: shallow)
                }
                .accessibilityIdentifier("mambo-message-bubble")

                Label("Hold to see the original", systemImage: "hand.tap")
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)

                Button {
                    let text = shallow ? example.spans.first?.translated : example.translation
                    if let text { speech.toggle(message: messageID, spans: [(text, pair.target)]) }
                } label: {
                    Label("Listen", systemImage: "speaker.wave.2")
                        .font(.body.weight(.semibold))
                        .frame(minHeight: 44)
                        .contentShape(Rectangle())
                }
                .disabled(speech.state == .preparing || speech.state == .unavailable)
                .accessibilityIdentifier("immersion-example-play")
            } else {
                Text("This example is unavailable.").foregroundStyle(VipiDesign.secondary)
            }
        }
        .task(id: pair.target) {
            if let example = BundledImmersionExample.languages[pair.target] {
                speech.prepare(source: pair.target, target: pair.target, warmups: [pair.target: example.coffee])
            }
        }
        .onChange(of: mode) { _, _ in speech.stop() }
        .onChange(of: scenePhase) { _, phase in if phase != .active { speech.stop() } }
        .onDisappear { speech.close() }
    }
}
