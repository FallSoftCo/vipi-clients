import XCTest

@MainActor final class InvitationClipTests: XCTestCase {
    func testSaveInvitationFromInvocationAndPersistAcrossRelaunch() throws {
        let app = XCUIApplication()
        let url = try XCTUnwrap(
            URL(string: "https://api.mambovipi.app/invite/join/" + String(repeating: "A", count: 43)))
        app.open(url)
        let save = app.buttons["Save invitation"]
        let alreadySaved = app.staticTexts["Invitation saved"]
        XCTAssertTrue(save.waitForExistence(timeout: 10) || alreadySaved.exists)
        if save.exists {
            save.tap()
        }
        XCTAssertTrue(app.staticTexts["Invitation saved"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Get Vipi"].waitForExistence(timeout: 5))

        // Cold relaunch without a new URL must rehydrate the saved invitation instead of resetting.
        app.terminate()
        app.launch()
        XCTAssertTrue(app.staticTexts["Invitation saved"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["Get Vipi"].waitForExistence(timeout: 5))
    }

    func testGroupInvitationFlowAndInvalidLinkFallback() throws {
        let app = XCUIApplication()
        let groupURL = try XCTUnwrap(
            URL(string: "https://api.mambovipi.app/invite/group/" + String(repeating: "B", count: 43)))
        app.open(groupURL)
        let joinTitle = app.staticTexts["Join group on Vipi"]
        let savedTitle = app.staticTexts["Invitation saved"]
        XCTAssertTrue(joinTitle.waitForExistence(timeout: 10) || savedTitle.exists)
        let save = app.buttons["Save invitation"]
        if save.exists {
            save.tap()
        }
        XCTAssertTrue(app.staticTexts["Invitation saved"].waitForExistence(timeout: 10))
        XCTAssertTrue(
            app.staticTexts["Install Vipi on this device and sign in to review and join the group."]
                .waitForExistence(timeout: 5))

        // Invalid legacy /invite/<username> URL must surface the clear fallback CTA.
        let invalidURL = try XCTUnwrap(URL(string: "https://api.mambovipi.app/invite/legacy-short"))
        app.open(invalidURL)
        XCTAssertTrue(app.buttons["clip-get-vipi-fallback"].waitForExistence(timeout: 10))
    }

    func testClipImmersionPreviewModeSwitchAndHoldToReveal() throws {
        let app = XCUIApplication()
        app.launch()
        let shallowButton = app.buttons["clip-immersion-shallow"]
        let deepButton = app.buttons["clip-immersion-deep"]
        XCTAssertTrue(shallowButton.waitForExistence(timeout: 10))
        XCTAssertTrue(deepButton.exists)

        let sample = app.descendants(matching: .any).matching(identifier: "clip-immersion-sample").firstMatch
        XCTAssertTrue(sample.waitForExistence(timeout: 5))
        XCTAssertTrue(sample.label.contains("Café") || app.staticTexts["Shallow · Spanish"].exists)

        // Switch Shallow -> Deep via pill button
        deepButton.tap()
        let deepLabel = app.descendants(matching: .any).matching(
            NSPredicate(format: "label CONTAINS %@", "¿Café mañana?")
        ).firstMatch
        XCTAssertTrue(deepLabel.waitForExistence(timeout: 5), "Deep mode must show full Spanish text")

        // Switch back to Shallow via pill button
        shallowButton.tap()
        let shallowLabel = app.descendants(matching: .any).matching(
            NSPredicate(format: "label CONTAINS %@", "Shallow · Spanish")
        ).firstMatch
        XCTAssertTrue(shallowLabel.waitForExistence(timeout: 5), "Shallow mode must restore shallow subtitle")

        // Direct tap on bubble toggles Shallow -> Deep
        sample.tap()
        XCTAssertTrue(deepLabel.waitForExistence(timeout: 5), "Tapping preview card must toggle to Deep")

        // Long press reveals original without crashing and restores practice text on release
        sample.press(forDuration: 0.45)
        XCTAssertTrue(deepLabel.waitForExistence(timeout: 5))
    }
}
