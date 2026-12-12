import SwiftUI
import UIKit

/// Unified SwiftUI sensory feedback tokens and pre-warmed UIKit haptic generators.
@MainActor
enum VipiHaptics {
    static let reactionPick: SensoryFeedback = .selection
    static let sendCommit: SensoryFeedback = .impact(weight: .light, intensity: 0.7)
    static let scrollToLatestTap: SensoryFeedback = .impact(weight: .light, intensity: 0.6)

    private static let swipeArmGenerator = UIImpactFeedbackGenerator(style: .light)
    private static let reactionMenuGenerator = UIImpactFeedbackGenerator(style: .medium)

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
}
