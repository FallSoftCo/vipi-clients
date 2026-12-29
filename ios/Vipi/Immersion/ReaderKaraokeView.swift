import Foundation
import Observation
import SwiftUI
import VipiCore

/// Ownership: Pure UI state controller for Wave 2F `ImmersionReaderView` Karaoke Read-Aloud (`$0`
/// server cost, offline, zero `100/24h` quota). Delegates streaming spoken-word alignment
/// monotonically to `IntelligibilityIpaDiffCore.advanceKaraokeCursor`.
@MainActor @Observable
final class ReaderKaraokeModel {
    private(set) var isActive = false
    private(set) var paragraphIndex = 0
    private(set) var words: [String] = []
    private(set) var cursor = 0
    private(set) var completedFraction = 0.0

    var isParagraphComplete: Bool {
        !words.isEmpty && cursor >= words.count
    }

    func start(paragraphText: String, index: Int = 0) {
        let tokens =
            paragraphText
            .split(whereSeparator: { $0.isWhitespace })
            .map(String.init)
            .filter { !$0.isEmpty }
        paragraphIndex = index
        words = tokens
        cursor = 0
        completedFraction = 0.0
        isActive = !tokens.isEmpty
    }

    func stop() {
        isActive = false
        cursor = 0
        completedFraction = 0.0
    }

    @discardableResult
    func applySpokenTranscript(_ transcript: String) -> IntelligibilityIpaDiffCore.KaraokeCursorUpdate {
        let update = IntelligibilityIpaDiffCore.advanceKaraokeCursor(
            expectedWords: words,
            spokenTranscript: transcript,
            currentCursor: cursor
        )
        cursor = update.nextCursor
        completedFraction = update.completedFraction
        return update
    }

    /// Accessible / quiet-environment fallback advancing past the current target word.
    func advanceOneWord() {
        guard cursor < words.count else { return }
        applySpokenTranscript(words[cursor])
    }
}

struct ReaderKaraokeHeaderButton: View {
    let isActive: Bool
    let onToggle: () -> Void

    var body: some View {
        Button(action: onToggle) {
            HStack(spacing: 5) {
                Image(systemName: "waveform")
                    .font(.caption.weight(.semibold))
                Text("Read aloud")
                    .font(.caption.weight(.semibold))
            }
            .foregroundStyle(isActive ? VipiDesign.accent : VipiDesign.ink)
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(VipiDesign.surface, in: Capsule())
            .overlay(
                Capsule().strokeBorder(
                    isActive ? VipiDesign.accent.opacity(0.65) : VipiDesign.separator,
                    lineWidth: 1
                )
            )
        }
        .buttonStyle(VipiPressStyle())
        .accessibilityLabel("Read aloud")
        .accessibilityValue(isActive ? String(localized: "On") : String(localized: "Off"))
        .accessibilityIdentifier("reader-karaoke-toggle")
    }
}

struct ReaderKaraokeBanner: View {
    let model: ReaderKaraokeModel
    let hasNextParagraph: Bool
    let onNextParagraph: () -> Void
    let onClose: () -> Void

    private var percentComplete: Int {
        min(100, max(0, Int((model.completedFraction * 100.0).rounded())))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("Read aloud · \(percentComplete)%")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.accent)
                Spacer(minLength: 8)
                Button(action: onClose) {
                    Image(systemName: "xmark")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .frame(width: 28, height: 28)
                }
                .accessibilityLabel("Close read aloud")
            }

            ProgressView(value: min(1.0, max(0.0, model.completedFraction)))
                .tint(VipiDesign.accent)

            let start = max(0, model.cursor - 4)
            let end = min(model.words.count, start + 18)
            Text(attributedWindow(start: start, end: end))
                .font(.subheadline)
                .fixedSize(horizontal: false, vertical: true)

            HStack {
                Spacer(minLength: 0)
                if !model.isParagraphComplete {
                    Button("Next word") { model.advanceOneWord() }
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                        .accessibilityIdentifier("reader-karaoke-step")
                } else if hasNextParagraph {
                    Button("Next paragraph", action: onNextParagraph)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                        .accessibilityIdentifier("reader-karaoke-next")
                }
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.separator, lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.08), radius: 8, y: 3)
        .accessibilityIdentifier("reader-karaoke-banner")
    }

    private func attributedWindow(start: Int, end: Int) -> AttributedString {
        var result = AttributedString()
        for idx in start..<end {
            if idx > start { result.append(AttributedString(" ")) }
            var piece = AttributedString(model.words[idx])
            if idx < model.cursor {
                piece.foregroundColor = VipiDesign.secondary.opacity(0.65)
            } else if idx == model.cursor {
                piece.foregroundColor = VipiDesign.accent
                piece.underlineStyle = .single
                piece.inlinePresentationIntent = .stronglyEmphasized
            } else {
                piece.foregroundColor = VipiDesign.ink
            }
            result.append(piece)
        }
        return result
    }
}
