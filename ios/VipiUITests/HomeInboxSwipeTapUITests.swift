import XCTest

/// Exercises real UIKit/SwiftUI touch delivery on revealed `HomeInboxSwipeRow` tray buttons
/// (`Pin`/`Unpin`, `Read`/`Unread`, `Mute`/`Unmute`, `Archive`) inside the real `ScrollView` +
/// `LazyVStack` + `.contextMenu` inbox hierarchy on iOS Simulator.
final class HomeInboxSwipeTapUITests: XCTestCase {
    @MainActor func testRevealedSwipeButtonsRespondToRealTaps() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-funding-qa", "-vipi-appearance-dark", "-vipi-source", "en", "-vipi-target", "es"
        ]
        app.launch()
        defer { app.terminate() }

        let thread = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'chat-thread-'")).firstMatch
        XCTAssertTrue(thread.waitForExistence(timeout: 25), "Inbox row must appear")
        let threadID = thread.identifier
        let rowY = thread.frame.midY
        let screenWidth = app.frame.width

        func screenPoint(x: CGFloat, y: CGFloat) -> XCUICoordinate {
            app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: x, dy: y))
        }

        func revealLeading() {
            // Start past the 20pt leading back-edge exclusion zone.
            screenPoint(x: 80, y: rowY).press(forDuration: 0.05, thenDragTo: screenPoint(x: screenWidth - 40, y: rowY))
        }

        func revealTrailing() {
            screenPoint(x: screenWidth - 50, y: rowY).press(forDuration: 0.05, thenDragTo: screenPoint(x: 60, y: rowY))
        }

        func assertTrayClosed(_ button: XCUIElement, _ message: String) {
            let gone = XCTNSPredicateExpectation(
                predicate: NSPredicate(format: "exists == false"), object: button
            )
            XCTAssertEqual(XCTWaiter.wait(for: [gone], timeout: 2.0), .completed, message)
        }

        // 1. Swipe right -> tap Pin -> verify tray closes and label flips to Unpin on re-reveal.
        revealLeading()
        let pinButton = app.buttons["Pin"]
        XCTAssertTrue(pinButton.waitForExistence(timeout: 4), "Pin button must be revealed on swipe right")
        pinButton.tap()
        assertTrayClosed(pinButton, "Tapping revealed Pin button must close the tray instead of doing nothing")
        revealLeading()
        let unpinButton = app.buttons["Unpin"]
        XCTAssertTrue(unpinButton.waitForExistence(timeout: 4), "Pin action must persist and flip label to Unpin")

        // 2. Tap Unread/Read button while tray is open -> verify tray closes and label flips.
        let unreadFilterExcluded = NSPredicate(format: "label == 'Unread' AND identifier != 'inbox-filter-unread'")
        let markUnread = app.buttons.matching(unreadFilterExcluded).firstMatch
        let markRead = app.buttons["Read"]
        let wasUnread = markRead.exists
        XCTAssertTrue(wasUnread || markUnread.exists, "Read/Unread button must be revealed on swipe right")
        if wasUnread {
            markRead.tap()
        } else {
            markUnread.tap()
        }
        assertTrayClosed(unpinButton, "Tapping revealed Read/Unread button must close the tray")
        revealLeading()
        XCTAssertTrue(
            wasUnread
                ? app.buttons.matching(unreadFilterExcluded).firstMatch.waitForExistence(timeout: 4)
                : app.buttons["Read"].waitForExistence(timeout: 4),
            "Read/Unread action must flip button state on re-reveal"
        )
        // Restore Pin by tapping Unpin so the row returns to clean baseline order.
        app.buttons["Unpin"].tap()
        assertTrayClosed(app.buttons["Unpin"], "Unpin must close the tray")

        // 3. Swipe left -> tap Mute -> verify tray closes and label flips to Unmute.
        revealTrailing()
        let muteButton = app.buttons["Mute"]
        XCTAssertTrue(muteButton.waitForExistence(timeout: 4), "Mute button must be revealed on swipe left")
        muteButton.tap()
        assertTrayClosed(muteButton, "Tapping revealed Mute button must close the tray")
        revealTrailing()
        let unmuteButton = app.buttons["Unmute"]
        XCTAssertTrue(unmuteButton.waitForExistence(timeout: 4), "Mute action must persist and flip label to Unmute")

        // 4. Tap Archive -> verify the row leaves the main inbox list.
        let archiveButton = app.buttons["Archive"]
        XCTAssertTrue(archiveButton.exists, "Archive button must be revealed on swipe left")
        archiveButton.tap()
        let archivedRow = app.buttons[threadID]
        assertTrayClosed(
            archivedRow,
            "Tapping revealed Archive button must archive and remove row \(threadID) from inbox"
        )
    }

    @MainActor func testTappingSlidForegroundClosesTrayWithoutOpeningChat() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-funding-qa", "-vipi-appearance-light",
            "-vipi-source", "en", "-vipi-target", "es"
        ]
        app.launch()
        defer { app.terminate() }

        let thread = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'chat-thread-'")).firstMatch
        XCTAssertTrue(thread.waitForExistence(timeout: 25))
        let rowY = thread.frame.midY
        let screenWidth = app.frame.width
        func screenPoint(x: CGFloat, y: CGFloat) -> XCUICoordinate {
            app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: x, dy: y))
        }
        screenPoint(x: 80, y: rowY).press(forDuration: 0.05, thenDragTo: screenPoint(x: screenWidth - 40, y: rowY))
        let pinButton = app.buttons["Pin"]
        XCTAssertTrue(pinButton.waitForExistence(timeout: 4))

        // Tap the slid-over foreground area on the right side of the row.
        screenPoint(x: screenWidth - 60, y: rowY).tap()
        let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: pinButton)
        XCTAssertEqual(XCTWaiter.wait(for: [gone], timeout: 2.0), .completed, "Foreground tap must close the tray")
        XCTAssertFalse(app.textViews["message-input"].exists, "Closing tap must not open the chat")
    }
}
