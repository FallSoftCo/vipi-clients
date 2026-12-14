import XCTest

/// Default-runnable (zero env-var skips) live UI tests exercising Wave 6 interactions on Simulator:
/// 1. Outgoing bubble unidirectional swipe-right reply + swipe-left `Chat <-> Plans <-> Media` paging.
/// 2. Wave 6 interactive surfaces: Call Me sheet & sticky banner, Plans & Tab Split sheet,
///    Media drawer, and Immersion Browser chrome.
@MainActor
final class Wave6InteractionUITests: XCTestCase {
    private func launchWave6Conversation() -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-wave6-qa", "-vipi-appearance-light"
        ]
        app.launch()
        return app
    }

    private func cleanupTimeline(_ app: XCUIApplication) {
        app.terminate()
        app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
        app.launch()
        app.terminate()
    }

    private func drag(in app: XCUIApplication, from startPoint: CGVector, to endPoint: CGVector) {
        let start = app.coordinate(withNormalizedOffset: startPoint)
        let end = app.coordinate(withNormalizedOffset: endPoint)
        start.press(forDuration: 0.02, thenDragTo: end, withVelocity: .fast, thenHoldForDuration: 0.0)
    }

    func testOutgoingBubbleSwipeRightRepliesAndSwipeLeftPagesChatPlansMedia() {
        continueAfterFailure = false
        let app = launchWave6Conversation()
        defer { cleanupTimeline(app) }

        let outgoingBubble = app.staticTexts["Yes, packed and ready!"].firstMatch
        XCTAssertTrue(outgoingBubble.waitForExistence(timeout: 15), "Seeded outgoing message did not appear")
        let deferNotifications = app.buttons["reply-notification-defer"]
        if deferNotifications.exists {
            deferNotifications.tap()
        }
        XCTAssertTrue(app.buttons["footer-mode-plans"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["footer-mode-media"].exists)

        let cancelReply = app.buttons["Cancel reply"]

        // 1. Swipe-left starting ON the outgoing bubble MUST NOT trigger reply — instead pages Chat -> Plans!
        let swipeLeftStart = outgoingBubble.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5))
        let swipeLeftEnd = swipeLeftStart.withOffset(CGVector(dx: -190, dy: 0))
        swipeLeftStart.press(
            forDuration: 0.02, thenDragTo: swipeLeftEnd, withVelocity: .default, thenHoldForDuration: 0.0)

        let quickSplit = app.buttons["plans-quick-split"]
        XCTAssertTrue(
            quickSplit.waitForExistence(timeout: 6),
            "Swipe-left across outgoing bubble must page Chat -> Plans")
        XCTAssertFalse(cancelReply.exists, "Swipe-left on outgoing bubble must NEVER arm reply")
        let osteriaCard = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Osteria Dinner")).firstMatch
        let kyotoCard = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Kyoto Weekend")).firstMatch
        XCTAssertTrue(osteriaCard.waitForExistence(timeout: 5), "Seeded Osteria Dinner split card must appear in Plans")
        XCTAssertTrue(kyotoCard.exists, "Seeded Kyoto Weekend trip card must appear in Plans")

        // 2. Swipe-left again pages Plans -> Media!
        drag(in: app, from: CGVector(dx: 0.85, dy: 0.55), to: CGVector(dx: 0.15, dy: 0.55))
        let guideCard = app.staticTexts["Kyoto Travel Guide"].firstMatch
        XCTAssertTrue(guideCard.waitForExistence(timeout: 6), "Swipe-left from Plans must page to Media")

        // 3. Swipe-right returns Media -> Plans -> Chat!
        drag(in: app, from: CGVector(dx: 0.20, dy: 0.55), to: CGVector(dx: 0.85, dy: 0.55))
        XCTAssertTrue(quickSplit.waitForExistence(timeout: 6), "Swipe-right from Media must return to Plans")

        drag(in: app, from: CGVector(dx: 0.20, dy: 0.55), to: CGVector(dx: 0.85, dy: 0.55))
        XCTAssertTrue(outgoingBubble.waitForExistence(timeout: 6), "Swipe-right from Plans must return to Chat")

        // 4. Outgoing bubble unidirectional swipe-right triggers quoted reply bar!
        let bubbleCenter = outgoingBubble.coordinate(withNormalizedOffset: CGVector(dx: 0.35, dy: 0.5))
        let swipeRightEnd = bubbleCenter.withOffset(CGVector(dx: 140, dy: 0))
        bubbleCenter.press(
            forDuration: 0.02, thenDragTo: swipeRightEnd, withVelocity: .default, thenHoldForDuration: 0.0)

        XCTAssertTrue(
            cancelReply.waitForExistence(timeout: 5),
            "Swipe-right on outgoing bubble must trigger quoted reply")
        cancelReply.tap()
        XCTAssertFalse(cancelReply.exists)
    }

    func testWave6CallMeTabSplitPlansAndImmersionBrowserChrome() {
        continueAfterFailure = false
        let app = launchWave6Conversation()
        defer { cleanupTimeline(app) }

        XCTAssertTrue(app.staticTexts["Yes, packed and ready!"].waitForExistence(timeout: 15))

        // 1. Call Me sheet via long-press on header voice-call button -> send -> sticky banner appears!
        let callButton = app.buttons["conversation-voice-call"]
        XCTAssertTrue(callButton.waitForExistence(timeout: 10))
        callButton.press(forDuration: 0.8)

        let soonUrgency = app.buttons["callme-urgency-soon"]
        XCTAssertTrue(soonUrgency.waitForExistence(timeout: 6), "Long-pressing call button must open Call Me sheet")
        soonUrgency.tap()
        let sendCallMe = app.buttons["callme-send-button"]
        XCTAssertTrue(sendCallMe.exists)
        sendCallMe.tap()

        let callMeBanner = app.descendants(matching: .any).matching(identifier: "callme-sticky-banner").firstMatch
        XCTAssertTrue(callMeBanner.waitForExistence(timeout: 6), "Sending Call Me must show sticky banner")

        // 2. Plans mode & Tab Split sheet!
        app.buttons["footer-mode-plans"].tap()
        let quickSplit = app.buttons["plans-quick-split"]
        XCTAssertTrue(quickSplit.waitForExistence(timeout: 6))
        quickSplit.tap()

        XCTAssertTrue(app.textFields["tabsplit-title-field"].waitForExistence(timeout: 6))
        XCTAssertTrue(app.textFields["tabsplit-total-field"].exists)
        XCTAssertTrue(app.buttons["tabsplit-submit-button"].exists)
        // Dismiss Tab Split sheet
        let cancelSheet = app.navigationBars.buttons["Cancel"].firstMatch
        if cancelSheet.exists {
            cancelSheet.tap()
        } else {
            app.swipeDown()
        }
        XCTAssertTrue(quickSplit.waitForExistence(timeout: 6))

        // 3. Media mode & Immersion Browser chrome!
        app.buttons["footer-mode-media"].tap()
        let articleCard = app.staticTexts["Kyoto Travel Guide"].firstMatch
        XCTAssertTrue(articleCard.waitForExistence(timeout: 6))
        articleCard.tap()

        let closeBrowser = app.buttons["immersion-browser-close"]
        XCTAssertTrue(closeBrowser.waitForExistence(timeout: 10), "Tapping article link must open Immersion Browser")
        XCTAssertTrue(app.buttons["immersion-browser-safari"].exists)
        XCTAssertTrue(app.buttons["immersion-browser-mode-off"].exists)
        XCTAssertTrue(app.buttons["immersion-browser-mode-shallow"].exists)
        XCTAssertTrue(app.buttons["immersion-browser-mode-reader"].exists)
        closeBrowser.tap()
        XCTAssertTrue(articleCard.waitForExistence(timeout: 6), "Closing browser must return to Media drawer")
    }
}
