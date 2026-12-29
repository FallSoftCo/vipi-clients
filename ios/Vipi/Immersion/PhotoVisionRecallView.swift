import Foundation
import Observation
import SwiftUI
import VipiCore

/// Ownership: Pure UI state for Wave 2F Photo Vision Blur-to-Recall active production (`$0` cost,
/// offline, zero `100/24h` immersion quota). Delegates grading to
/// `IntelligibilityIpaDiffCore.evaluateRecallAttempt`.
@MainActor @Observable
final class PhotoVisionRecallModel {
    private(set) var recallMode = false
    private(set) var revealedTagIDs: Set<String> = []
    private(set) var activeTagID: String? = nil
    var attemptText = ""
    private(set) var lastOutcome: IntelligibilityIpaDiffCore.RecallOutcome? = nil

    func toggleRecallMode() {
        recallMode.toggle()
        revealedTagIDs = []
        activeTagID = nil
        attemptText = ""
        lastOutcome = nil
    }

    func reset() {
        recallMode = false
        revealedTagIDs = []
        activeTagID = nil
        attemptText = ""
        lastOutcome = nil
    }

    func isBlurred(_ tagID: String) -> Bool {
        recallMode && !revealedTagIDs.contains(tagID)
    }

    func selectForRecall(_ tagID: String) {
        activeTagID = tagID
        attemptText = ""
        lastOutcome = nil
    }

    func revealTag(_ tagID: String) {
        revealedTagIDs.insert(tagID)
        if activeTagID == tagID {
            activeTagID = nil
            attemptText = ""
            lastOutcome = nil
        }
    }

    @discardableResult
    func submitAttempt(
        tagID: String,
        targetText: String,
        onExactGraduate: ((String) -> Void)? = nil
    ) -> IntelligibilityIpaDiffCore.RecallOutcome {
        let outcome = IntelligibilityIpaDiffCore.evaluateRecallAttempt(
            target: targetText,
            attempt: attemptText
        )
        lastOutcome = outcome
        switch outcome {
        case .exact:
            revealedTagIDs.insert(tagID)
            onExactGraduate?(targetText)
        case .closeDiacritic:
            revealedTagIDs.insert(tagID)
        case .retry:
            break
        }
        return outcome
    }
}

struct PhotoVisionRecallToggleButton: View {
    let isActive: Bool
    let onToggle: () -> Void

    var body: some View {
        Button(action: onToggle) {
            HStack(spacing: 5) {
                Image(systemName: "eye.slash")
                    .font(.footnote.weight(.semibold))
                Text("Recall")
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
            }
            .foregroundStyle(isActive ? .white : .white.opacity(0.76))
            .padding(.horizontal, 10)
            .frame(minHeight: 44)
            .background {
                ZStack {
                    Capsule().fill(.ultraThinMaterial)
                    Capsule().fill(Color.black.opacity(isActive ? 0.44 : 0.30))
                }
            }
            .overlay(
                Capsule().strokeBorder(
                    isActive ? PhotoVisionStyle.warmAccent.opacity(0.55) : PhotoVisionStyle.pillBorder,
                    lineWidth: isActive ? 1.1 : 0.75
                )
            )
        }
        .buttonStyle(VipiPressStyle())
        .fixedSize(horizontal: true, vertical: false)
        .accessibilityLabel("Recall quiz")
        .accessibilityValue(isActive ? String(localized: "On") : String(localized: "Off"))
        .accessibilityIdentifier("photo-vision-recall-toggle")
    }
}

struct PhotoVisionRecallPromptBar: View {
    let resolved: ResolvedPhotoTag
    @Bindable var recallModel: PhotoVisionRecallModel
    let onExactGraduate: (String) -> Void

    private var promptHint: String {
        if let known = resolved.knownText, !known.isEmpty { return known }
        return resolved.tag.label
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("Recall: \(promptHint)")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(.white)
                    .lineLimit(1)
                Spacer(minLength: 8)
                Button("Reveal") {
                    recallModel.revealTag(resolved.tag.id)
                }
                .font(.footnote.weight(.semibold))
                .foregroundStyle(PhotoVisionStyle.warmAccent)
                .accessibilityIdentifier("photo-vision-recall-reveal")
            }

            HStack(spacing: 8) {
                TextField("Type in practice language", text: $recallModel.attemptText)
                    .textFieldStyle(.plain)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .background(Color.white.opacity(0.12), in: RoundedRectangle(cornerRadius: 10))
                    .onSubmit {
                        recallModel.submitAttempt(
                            tagID: resolved.tag.id,
                            targetText: resolved.targetText,
                            onExactGraduate: onExactGraduate
                        )
                    }
                    .accessibilityIdentifier("photo-vision-recall-input")

                Button("Check") {
                    recallModel.submitAttempt(
                        tagID: resolved.tag.id,
                        targetText: resolved.targetText,
                        onExactGraduate: onExactGraduate
                    )
                }
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.white)
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(PhotoVisionStyle.warmAccent.opacity(0.28), in: RoundedRectangle(cornerRadius: 10))
                .accessibilityIdentifier("photo-vision-recall-check")
            }

            if let outcome = recallModel.lastOutcome {
                outcomeRow(outcome)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background {
            ZStack {
                RoundedRectangle(cornerRadius: 18, style: .continuous).fill(.ultraThinMaterial)
                RoundedRectangle(cornerRadius: 18, style: .continuous).fill(Color.black.opacity(0.72))
            }
        }
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(Color.white.opacity(0.20), lineWidth: 0.75)
        )
        .accessibilityIdentifier("photo-vision-recall-bar")
    }

    @ViewBuilder
    private func outcomeRow(_ outcome: IntelligibilityIpaDiffCore.RecallOutcome) -> some View {
        switch outcome {
        case .exact:
            Label("Exact match: \(resolved.targetText)", systemImage: "checkmark.circle.fill")
                .font(.caption.weight(.medium))
                .foregroundStyle(Color(red: 0.49, green: 0.91, blue: 0.64))
        case .closeDiacritic:
            Text("Almost — check accents: \(resolved.targetText)")
                .font(.caption.weight(.medium))
                .foregroundStyle(PhotoVisionStyle.warmAccent)
        case .retry:
            Text("Try again or tap Reveal")
                .font(.caption.weight(.medium))
                .foregroundStyle(Color(red: 1.0, green: 0.71, blue: 0.64))
        }
    }
}
