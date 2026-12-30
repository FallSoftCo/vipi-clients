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
    var reading: ChatReadingState? = nil
    var minimalOnboarding: Bool = false
    @State private var speech = SpeechPlayback()
    @State private var localReading = ChatReadingState()
    @Environment(\.scenePhase) private var scenePhase

    private var activeReading: ChatReadingState { reading ?? localReading }
    private var shallow: Bool { mode == .incremental }
    private var messageID: String { "coffee-invitation-" + pair.source + "-" + pair.target }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            if !minimalOnboarding {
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
            }
            if let exchange = OnboardingFriendPreview.exchange(for: pair) {
                VStack(spacing: 10) {
                    MessageBubbleRow(outgoing: false) {
                        ImmersionBubble(
                            result: exchange.incoming, speech: speech, sourceLanguage: pair.source,
                            targetLanguage: pair.target, messageID: messageID + "-in", embedded: true,
                            reading: activeReading, incremental: shallow)
                    }
                    .accessibilityHint("Tap to hear it spoken aloud.")
                    .accessibilityIdentifier("mambo-message-bubble")

                    MessageBubbleRow(outgoing: true) {
                        ImmersionBubble(
                            result: exchange.outgoing, speech: speech, sourceLanguage: pair.source,
                            targetLanguage: pair.target, messageID: messageID + "-out", embedded: true,
                            reading: activeReading, incremental: shallow)
                    }
                    .accessibilityHint("Tap to hear it spoken aloud.")
                    .accessibilityIdentifier("mambo-message-bubble-reply")
                }

                if !minimalOnboarding {
                    VStack(alignment: .leading, spacing: 6) {
                        Label("Hold anywhere to peek in your language", systemImage: "hand.tap")
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.secondary)
                        if speech.state != .preparing && speech.state != .unavailable {
                            Label("Tap a message to hear it", systemImage: "speaker.wave.2")
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.secondary)
                                .accessibilityIdentifier("immersion-example-tap-cue")
                        }
                        if ArabicTypography.isNonLatinLanguage(pair.target) {
                            Label("Double-tap a message to show its reading guide.", systemImage: "character.bubble")
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.secondary)
                                .accessibilityIdentifier("mambo-reading-guide-cue")
                        }
                    }
                }
            } else if let example = BundledImmersionExample.presentation(for: pair) {
                MessageBubbleRow(outgoing: false) {
                    ImmersionBubble(
                        result: example, speech: speech, sourceLanguage: pair.source, targetLanguage: pair.target,
                        messageID: messageID, embedded: true, reading: activeReading, incremental: shallow)
                }
                .accessibilityHint("Tap to hear it spoken aloud.")
                .accessibilityIdentifier("mambo-message-bubble")

                if !minimalOnboarding {
                    VStack(alignment: .leading, spacing: 6) {
                        Label("Hold anywhere to peek in your language", systemImage: "hand.tap")
                            .font(.subheadline)
                            .foregroundStyle(VipiDesign.secondary)
                        if speech.state != .preparing && speech.state != .unavailable {
                            Label("Tap the message to hear it", systemImage: "speaker.wave.2")
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.secondary)
                                .accessibilityIdentifier("immersion-example-tap-cue")
                        }
                        if ArabicTypography.isNonLatinLanguage(pair.target) {
                            Label("Double-tap a message to show its reading guide.", systemImage: "character.bubble")
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.secondary)
                                .accessibilityIdentifier("mambo-reading-guide-cue")
                        }
                    }
                }
            } else {
                Text("This example is unavailable.").foregroundStyle(VipiDesign.secondary)
            }
        }
        .task(id: pair.target) {
            if let exchange = OnboardingFriendPreview.exchange(for: pair) {
                speech.prepare(
                    source: pair.target, target: pair.target, warmups: [pair.target: exchange.speechSample])
            } else if let example = BundledImmersionExample.languages[pair.target] {
                speech.prepare(source: pair.target, target: pair.target, warmups: [pair.target: example.coffee])
            }
        }
        .background { if reading == nil { ChatReadingGestureSurface(reading: localReading) } }
        .onChange(of: mode) { _, _ in
            speech.stop()
            localReading.cancelInteractions()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                speech.stop()
                localReading.cancelInteractions()
            }
        }
        .onDisappear {
            speech.close()
            localReading.cancelInteractions()
        }
    }
}
