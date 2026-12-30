import SwiftUI

/// Bounded quiet auto-retry policy for recoverable/transient translation and reading hiccups
/// so chat bubbles stay calm with zero ugly inline error dumps.
enum ImmersionAutoRetryPolicy: Sendable {
    static let maxTransientTranslationRetries = 2
    static let translationBackoffMilliseconds: [UInt64] = [1_200, 3_200]
    static let readingRetryDelayMilliseconds: UInt64 = 650

    static func shouldAutoRetryTranslation(
        phase: ConversationImmersion.Phase,
        attempts: Int
    ) -> Bool {
        guard attempts < maxTransientTranslationRetries else { return false }
        switch phase {
        case .timedOut, .failed:
            return true
        case .translating, .ready, .needsDownload, .unsupported, .quotaPaused:
            return false
        }
    }

    static func translationBackoffMs(forAttempt attempt: Int) -> UInt64 {
        let clamped = max(0, min(translationBackoffMilliseconds.count - 1, attempt))
        return translationBackoffMilliseconds[clamped]
    }

    static func shouldAutoRetryReading(
        unavailable: Bool,
        canRetry: Bool,
        retryPending: Bool,
        didAutoAttempt: Bool
    ) -> Bool {
        unavailable && canRetry && !retryPending && !didAutoAttempt
    }
}

/// Calm, subtle tinted side status indicator positioned right beside an outgoing chat bubble
/// for permanently failed, queued, or review-needed sends. Never jams red error text blocks inside bubbles.
struct QuietBubbleSideStatusButton: View {
    enum Tone: Sendable {
        case failed
        case queued
        case needsReview
    }

    let tone: Tone
    let accessibilityLabelText: String
    let identifier: String
    var disabled: Bool = false
    let action: () -> Void

    private var symbolName: String {
        switch tone {
        case .failed: "arrow.clockwise"
        case .queued: "clock.arrow.circlepath"
        case .needsReview: "exclamationmark"
        }
    }

    private var iconTint: Color {
        switch tone {
        case .failed, .needsReview: VipiDesign.destructiveText.opacity(0.92)
        case .queued: VipiDesign.secondary
        }
    }

    private var fillTint: Color {
        switch tone {
        case .failed, .needsReview: VipiDesign.destructiveText.opacity(0.12)
        case .queued: VipiDesign.secondary.opacity(0.10)
        }
    }

    var body: some View {
        Button(action: action) {
            Image(systemName: symbolName)
                .font(.caption.weight(.bold))
                .foregroundStyle(iconTint)
                .frame(width: 30, height: 30)
                .background(fillTint, in: Circle())
                .overlay(
                    Circle().strokeBorder(iconTint.opacity(0.24), lineWidth: 0.75)
                )
                .frame(width: 44, height: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(VipiPressStyle())
        .disabled(disabled)
        .opacity(disabled ? 0.5 : 1)
        .accessibilityLabel(accessibilityLabelText)
        .accessibilityIdentifier(identifier)
    }
}
