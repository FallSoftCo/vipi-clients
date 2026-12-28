import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor final class ChatGestureDiscoveryCoachTests: XCTestCase {
    private func makeIsolatedDefaults() -> (suite: String, defaults: UserDefaults) {
        let suite = "gesture-coach-tests-\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        return (suite, defaults)
    }

    private func makeReadingWithVisibleTranslation(defaults: UserDefaults) -> (
        reading: ChatReadingState, identity: ImmersionRequestIdentity
    ) {
        let reading = ChatReadingState(defaults: defaults)
        let identity = ImmersionRequestIdentity(
            messageID: "msg-coach-1",
            text: "Hola amigo",
            source: "en",
            target: "es",
            inputLanguage: "es",
            generation: UUID()
        )
        reading.register(
            .init(
                identity: identity,
                frame: CGRect(x: 20, y: 120, width: 240, height: 64),
                activate: { _ in true },
                hasAlternateScript: false,
                visibleTranslation: true
            )
        )
        return (reading, identity)
    }

    func testProgressiveCoachAdvancesStep1ToStep2ToStep3ThenRetires() {
        let (suite, defaults) = makeIsolatedDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }

        let (reading, identity) = makeReadingWithVisibleTranslation(defaults: defaults)
        let coach = GestureDiscoveryCoach(defaults: defaults)
        coach.bind(to: reading)

        // Initially Step 1 (Tap to hear)
        XCTAssertEqual(coach.currentStep, .tapToHear)
        XCTAssertEqual(GestureDiscoveryCoachStore.currentStep(defaults: defaults), .tapToHear)

        // Programmatic autoplay start must NOT advance Step 1
        reading.activate(identity, start: true)
        XCTAssertFalse(coach.learnedTapToHear)
        XCTAssertEqual(coach.currentStep, .tapToHear)

        // Manual tap advances Step 1 -> Step 2 (Hold anywhere)
        reading.activate(identity, start: false)
        XCTAssertTrue(coach.learnedTapToHear)
        XCTAssertEqual(coach.currentStep, .holdToReveal)
        XCTAssertEqual(GestureDiscoveryCoachStore.currentStep(defaults: defaults), .holdToReveal)

        // Hold for reaction menu must NOT advance Step 2 or reveal
        reading.hold(at: CGPoint(x: 240, y: 130), forReactionMenu: true)
        XCTAssertFalse(reading.revealing)
        XCTAssertFalse(coach.learnedHoldToReveal)
        XCTAssertEqual(coach.holdDisambiguationShownCount, 0)
        reading.releaseHold()
        XCTAssertEqual(coach.holdDisambiguationShownCount, 0)

        // Real Hold-to-Reveal advances Step 2 -> Step 3 (Pinch 2 fingers)
        reading.hold(at: CGPoint(x: 80, y: 150))
        XCTAssertTrue(reading.revealing)
        XCTAssertTrue(coach.learnedHoldToReveal)
        XCTAssertTrue(coach.isDisambiguationActiveForCurrentHold)
        reading.releaseHold()
        XCTAssertFalse(reading.revealing)
        XCTAssertEqual(coach.currentStep, .pinchForGrammar)
        XCTAssertEqual(coach.holdDisambiguationShownCount, 1)

        // Pinch for grammar retires coach completely
        coach.markLearnedPinchForGrammar()
        XCTAssertTrue(coach.learnedPinchForGrammar)
        XCTAssertNil(coach.currentStep)
        XCTAssertNil(GestureDiscoveryCoachStore.currentStep(defaults: defaults))

        // Persistence survives reload in a fresh coach instance
        let reloaded = GestureDiscoveryCoach(defaults: defaults)
        XCTAssertNil(reloaded.currentStep)
        XCTAssertEqual(reloaded.holdDisambiguationShownCount, 1)
    }

    func testHoldDisambiguationRetiresAfterThreeRevealSessions() {
        let (suite, defaults) = makeIsolatedDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }

        let (reading, _) = makeReadingWithVisibleTranslation(defaults: defaults)
        let coach = GestureDiscoveryCoach(defaults: defaults)
        coach.bind(to: reading)

        // Sessions 1, 2, 3 show disambiguation and increment on end
        for expectedAfterEnd in 1...3 {
            XCTAssertTrue(coach.canShowHoldDisambiguation)
            reading.hold(at: CGPoint(x: 80, y: 150))
            XCTAssertTrue(reading.revealing)
            XCTAssertTrue(coach.isDisambiguationActiveForCurrentHold)
            XCTAssertTrue(coach.canShowHoldDisambiguation)
            if expectedAfterEnd == 2 {
                // Verify cancelInteractions() ends session cleanly without stuck state
                reading.cancelInteractions()
            } else {
                reading.releaseHold()
            }
            XCTAssertFalse(reading.revealing)
            XCTAssertFalse(coach.isDisambiguationActiveForCurrentHold)
            XCTAssertEqual(coach.holdDisambiguationShownCount, expectedAfterEnd)
        }

        // Session 4 and beyond stay retired cleanly
        XCTAssertFalse(coach.canShowHoldDisambiguation)
        XCTAssertFalse(GestureDiscoveryCoachStore.shouldShowHoldDisambiguation(defaults: defaults))
        reading.hold(at: CGPoint(x: 80, y: 150))
        XCTAssertTrue(reading.revealing)
        XCTAssertFalse(coach.isDisambiguationActiveForCurrentHold)
        reading.releaseHold()
        XCTAssertEqual(coach.holdDisambiguationShownCount, 3)
        XCTAssertEqual(GestureDiscoveryCoachStore.holdDisambiguationShownCount(defaults: defaults), 3)
    }

    func testDismissAndAppStateResetForFreshStart() {
        let (suite, defaults) = makeIsolatedDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }

        let state = AppState(defaults: defaults)
        state.gestureCoach.markLearnedTapToHear()
        state.gestureCoach.dismiss()
        XCTAssertNil(state.gestureCoach.currentStep)
        XCTAssertTrue(GestureDiscoveryCoachStore.isDismissed(defaults: defaults))

        DeepImmersionTooltipStore.markDismissed(defaults: defaults)
        state.gestureCoach.markDeepImmersionTooltipDismissed()
        XCTAssertTrue(state.gestureCoach.deepImmersionTooltipDismissed)

        _ = GestureDiscoveryCoachStore.incrementHoldDisambiguationShownCount(defaults: defaults)
        state.gestureCoach.reloadFromDefaults()
        XCTAssertEqual(state.gestureCoach.holdDisambiguationShownCount, 1)

        // Reset restores everything atomically
        state.resetForFreshStart()
        XCTAssertFalse(state.gestureCoach.learnedTapToHear)
        XCTAssertFalse(state.gestureCoach.learnedHoldToReveal)
        XCTAssertFalse(state.gestureCoach.learnedPinchForGrammar)
        XCTAssertFalse(state.gestureCoach.dismissed)
        XCTAssertEqual(state.gestureCoach.holdDisambiguationShownCount, 0)
        XCTAssertFalse(state.gestureCoach.deepImmersionTooltipDismissed)
        XCTAssertEqual(state.gestureCoach.currentStep, .tapToHear)
    }

    func testAccountDeletionEraseLocalClearsGestureDiscoveryStoreKeys() async throws {
        let std = UserDefaults.standard
        let keys = [
            GestureDiscoveryCoachStore.learnedTapToHearKey,
            GestureDiscoveryCoachStore.learnedHoldToRevealKey,
            GestureDiscoveryCoachStore.learnedPinchForGrammarKey,
            GestureDiscoveryCoachStore.dismissedKey,
            GestureDiscoveryCoachStore.holdDisambiguationShownCountKey
        ]
        let saved = Dictionary(uniqueKeysWithValues: keys.map { ($0, std.object(forKey: $0)) })
        defer {
            for key in keys {
                if let value = saved[key] ?? nil {
                    std.set(value, forKey: key)
                } else {
                    std.removeObject(forKey: key)
                }
            }
        }

        GestureDiscoveryCoachStore.markLearnedTapToHear(defaults: std)
        GestureDiscoveryCoachStore.markLearnedHoldToReveal(defaults: std)
        GestureDiscoveryCoachStore.markLearnedPinchForGrammar(defaults: std)
        GestureDiscoveryCoachStore.dismiss(defaults: std)
        _ = GestureDiscoveryCoachStore.incrementHoldDisambiguationShownCount(defaults: std)

        let record = DeletionRecord(
            account: UUID(),
            userID: "gesture-coach-erase-test-\(UUID().uuidString)",
            secret: "test-secret",
            createdAt: Date(),
            phase: .prepared,
            localErased: false,
            cellOrigin: nil
        )
        try await AccountDeletion.eraseLocal(record)

        XCTAssertFalse(GestureDiscoveryCoachStore.isLearnedTapToHear(defaults: std))
        XCTAssertFalse(GestureDiscoveryCoachStore.isLearnedHoldToReveal(defaults: std))
        XCTAssertFalse(GestureDiscoveryCoachStore.isLearnedPinchForGrammar(defaults: std))
        XCTAssertFalse(GestureDiscoveryCoachStore.isDismissed(defaults: std))
        XCTAssertEqual(GestureDiscoveryCoachStore.holdDisambiguationShownCount(defaults: std), 0)
    }

    func testAnchoredTooltipsAndGuideSheetRenderAtSEWidth() {
        let (suite, defaults) = makeIsolatedDefaults()
        defer { defaults.removePersistentDomain(forName: suite) }

        let (reading, _) = makeReadingWithVisibleTranslation(defaults: defaults)
        let coach = GestureDiscoveryCoach(defaults: defaults)
        coach.bind(to: reading)
        coach.markDeepImmersionTooltipDismissed()

        // Pointer-caret shape paths are valid for both top and bottom beaks
        let topPath = TooltipBubbleShape(caretEdge: .top, caretX: 42).path(
            in: CGRect(x: 0, y: 0, width: 312, height: 120)
        )
        let bottomPath = TooltipBubbleShape(caretEdge: .bottom, caretX: 156).path(
            in: CGRect(x: 0, y: 0, width: 312, height: 110)
        )
        XCTAssertFalse(topPath.isEmpty)
        XCTAssertFalse(bottomPath.isEmpty)
        XCTAssertEqual(topPath.boundingRect.minY, 0, accuracy: 0.5)
        XCTAssertEqual(bottomPath.boundingRect.maxY, 110, accuracy: 0.5)

        let tooltipView = AnchoredGestureTooltip(
            coach: coach,
            reading: reading,
            mode: .fullMessages,
            nativeLanguageCode: "en",
            composing: false,
            voiceActive: false,
            onOpenGuide: {}
        )
        let tooltipHost = UIHostingController(rootView: tooltipView)
        let tooltipSize = tooltipHost.sizeThatFits(in: CGSize(width: 339, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertTrue(tooltipSize.width.isFinite && tooltipSize.height.isFinite)
        XCTAssertLessThanOrEqual(tooltipSize.width, 339)
        XCTAssertGreaterThan(tooltipSize.height, 80)

        // While DeepImmersionTooltipCard is still active, anchored tooltip must NOT stack
        coach.reset()
        let suppressedHost = UIHostingController(rootView: tooltipView)
        let suppressedSize = suppressedHost.sizeThatFits(
            in: CGSize(width: 339, height: CGFloat.greatestFiniteMagnitude)
        )
        XCTAssertLessThan(suppressedSize.height, 2)

        // While holding, LongPressDisambiguationTooltip renders crisp high-contrast popover at SE width
        reading.hold(at: CGPoint(x: 80, y: 150))
        let disambigHost = UIHostingController(
            rootView: LongPressDisambiguationTooltip(coach: coach, reading: reading)
        )
        let disambigSize = disambigHost.sizeThatFits(in: CGSize(width: 351, height: CGFloat.greatestFiniteMagnitude))
        XCTAssertTrue(disambigSize.width.isFinite && disambigSize.height.isFinite)
        XCTAssertLessThanOrEqual(disambigSize.width, 351)
        XCTAssertGreaterThan(disambigSize.height, 70)
        reading.releaseHold()

        // 4-card visual interactive Gesture Guide renders cleanly at SE width
        let guideHost = UIHostingController(rootView: ChatGesturesGuideSheet(onDismiss: {}))
        let guideSize = guideHost.sizeThatFits(in: CGSize(width: 375, height: 812))
        XCTAssertTrue(guideSize.width.isFinite && guideSize.height.isFinite)
        XCTAssertGreaterThan(guideSize.height, 200)
    }
}
