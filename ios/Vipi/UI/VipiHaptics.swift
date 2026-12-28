import SwiftUI
import UIKit

/// Unified SwiftUI sensory feedback tokens and pre-warmed UIKit haptic generators.
@MainActor
enum VipiHaptics {
    static let reactionPick: SensoryFeedback = .selection
    static let selection: SensoryFeedback = .selection
    static let sendCommit: SensoryFeedback = .impact(weight: .light, intensity: 0.7)
    static let scrollToLatestTap: SensoryFeedback = .impact(weight: .light, intensity: 0.6)
    static let voiceDiscardFeedback: SensoryFeedback = .warning
    static let validationError: SensoryFeedback = .error

    private static let selectionGenerator = UISelectionFeedbackGenerator()
    private static let validationErrorGenerator = UINotificationFeedbackGenerator()
    private static let swipeArmGenerator = UIImpactFeedbackGenerator(style: .light)
    private static let reactionMenuGenerator = UIImpactFeedbackGenerator(style: .medium)
    private static let voiceRecordStartGenerator = UIImpactFeedbackGenerator(style: .medium)
    private static let voiceLockSnapGenerator = UIImpactFeedbackGenerator(style: .rigid)
    private static let voiceDiscardGenerator = UINotificationFeedbackGenerator()
    private static let immersionRevealGenerator = UIImpactFeedbackGenerator(style: .soft)
    private static let scriptSwitchGenerator = UIImpactFeedbackGenerator(style: .soft)
    private static let grammarZoomStepGenerator = UIImpactFeedbackGenerator(style: .light)
    private static let grammarZoomFullGenerator = UIImpactFeedbackGenerator(style: .medium)

    static func prepareSwipeThresholdArm() {
        swipeArmGenerator.prepare()
    }

    static func swipeThresholdArm() {
        swipeArmGenerator.impactOccurred(intensity: 0.85)
    }

    static func prepareReactionMenuOpen() {
        reactionMenuGenerator.prepare()
    }

    static func reactionMenuOpen() {
        reactionMenuGenerator.impactOccurred(intensity: 0.80)
    }

    static func prepareVoiceRecordStart() {
        voiceRecordStartGenerator.prepare()
    }

    static func voiceRecordStart() {
        voiceRecordStartGenerator.impactOccurred()
    }

    static func prepareVoiceLockSnap() {
        voiceLockSnapGenerator.prepare()
    }

    static func voiceLockSnap() {
        voiceLockSnapGenerator.impactOccurred(intensity: 0.90)
    }

    static func prepareVoiceDiscard() {
        voiceDiscardGenerator.prepare()
    }

    static func voiceDiscard() {
        voiceDiscardGenerator.notificationOccurred(.warning)
    }

    static func immersionRevealHold() {
        immersionRevealGenerator.impactOccurred(intensity: 0.55)
    }

    static func scriptSwitchDoubleTap() {
        scriptSwitchGenerator.impactOccurred(intensity: 0.60)
    }

    static func prepareGrammarZoom() {
        grammarZoomStepGenerator.prepare()
        grammarZoomFullGenerator.prepare()
    }

    static func grammarZoomStep() {
        grammarZoomStepGenerator.impactOccurred(intensity: 0.72)
    }

    static func grammarZoomFull() {
        grammarZoomFullGenerator.impactOccurred(intensity: 0.85)
    }

    static func prepareSelection() {
        selectionGenerator.prepare()
    }

    static func selectionChanged() {
        selectionGenerator.selectionChanged()
    }

    static func prepareValidationError() {
        validationErrorGenerator.prepare()
    }

    static func validationFailed() {
        validationErrorGenerator.notificationOccurred(.error)
    }
}
