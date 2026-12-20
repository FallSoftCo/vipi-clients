import XCTest

/// Verifies the founder-disabled US$1/month funding survey stays suppressed across
/// light and dark mode even when the QA eligibility harness is active.
/// Hint and Settings Help UI tests live in `ChatHelpAndHintsUITests.swift`.
final class ChatFeedbackUITests: XCTestCase {
    @MainActor func testEligibleReturnToChatsKeepsFundingSurveyHidden() throws {
        try verifySurveyRemainsDisabled(appearance: "light")
    }

    @MainActor func testDarkModeKeepsFundingSurveyHidden() throws {
        try verifySurveyRemainsDisabled(appearance: "dark")
    }

    @MainActor private func verifySurveyRemainsDisabled(appearance: String) throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-funding-qa", "-vipi-appearance-" + appearance, "-vipi-source", "en",
            "-vipi-target", "es"
        ]
        app.launch()
        defer { app.terminate() }
        let thread = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'chat-thread-'")).firstMatch
        XCTAssertTrue(thread.waitForExistence(timeout: 25))
        XCTAssertFalse(app.otherElements["funding-survey"].exists)
        XCTAssertFalse(app.buttons["funding-yes"].exists)
        thread.tap()
        XCTAssertTrue(
            app.textViews["message-input"].waitForExistence(timeout: 8) || app.textFields["message-input"].exists)
        XCTAssertFalse(app.buttons["funding-yes"].exists)
        app.navigationBars.buttons.element(boundBy: 0).tap()
        XCTAssertTrue(thread.waitForExistence(timeout: 6))
        XCTAssertFalse(app.otherElements["funding-survey"].waitForExistence(timeout: 2))
        for id in ["yes", "maybe", "no", "skip"] {
            XCTAssertFalse(app.buttons["funding-" + id].exists, "Disabled funding-\(id) must stay hidden")
        }
    }
}
