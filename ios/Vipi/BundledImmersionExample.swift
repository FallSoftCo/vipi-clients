import AVFoundation
import SwiftUI
import VipiCore

/// The same authored example appears in onboarding and Help. It never uses
/// the learner’s selected pair or runs a translation task.
enum BundledImmersionExample {
    static let original = "I’ll wait by the window."
    static let spanish = "Te espero junto a la ventana."
    static let focus = "ventana"

    static let presentation = ImmersionPresentation.complete(
        ImmersionEngine().align(
            original: original, translation: spanish,
            entries: [.init(source: "window", targets: [focus])], density: 1, targetLanguage: "es"))
}

struct BundledImmersionPreview: View {
    let mode: ImmersionMode
    @Environment(\.scenePhase) private var scenePhase
    @State private var player: AVAudioPlayer?
    @State private var playbackFailed = false

    private var shallow: Bool { mode == .incremental }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label {
                VStack(alignment: .leading, spacing: 3) {
                    Text("Example")
                    Text("\(VipiLanguage.named("en").localizedName) → \(VipiLanguage.named("es").localizedName)")
                }
            } icon: {
                Image(systemName: "character.book.closed")
            }
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(VipiDesign.secondary)
            .accessibilityIdentifier("immersion-example-pair")

            MessageBubbleRow(outgoing: false) {
                ImmersionBubble(
                    result: BundledImmersionExample.presentation,
                    messageID: "bundled-window-example",
                    embedded: true, incremental: shallow)
            }
            .accessibilityIdentifier("mambo-message-bubble")

            Label("Hold to see the original", systemImage: "hand.tap")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)

            Button(action: play) {
                Label("Listen", systemImage: "speaker.wave.2")
                    .font(.body.weight(.semibold))
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
            }
            .tint(VipiDesign.highlight)
            .accessibilityIdentifier("immersion-example-play")

            if playbackFailed {
                Text("This message couldn’t play. Try again.")
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.secondary)
            }
        }
        .onChange(of: mode) { _, _ in stop() }
        .onChange(of: scenePhase) { _, phase in if phase != .active { stop() } }
        .onDisappear(perform: stop)
    }

    private func play() {
        guard scenePhase == .active else { return }
        stop()
        // These two short clips are the Vipi website’s word and sentence
        // recordings for this same example.
        let clip = shallow ? "immersion-window-word" : "immersion-window-sentence"
        guard let url = Bundle.main.url(forResource: clip, withExtension: "mp3"),
            let audio = try? AVAudioPlayer(contentsOf: url), audio.play()
        else {
            playbackFailed = true
            return
        }
        player = audio
        playbackFailed = false
    }

    private func stop() {
        player?.stop()
        player = nil
    }
}
