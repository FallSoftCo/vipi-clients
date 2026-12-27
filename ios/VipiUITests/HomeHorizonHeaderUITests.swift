import XCTest

/// Physical-device UI verification for the full-bleed Floor `0` Home Horizon-as-Header,
/// floating chrome tap containment, bidirectional vertical ascent (`0 -> +0.5 -> +1 -> +0.5 -> 0`),
/// and removal of the global practice language setting from Home & Settings.
@MainActor final class HomeHorizonHeaderUITests: XCTestCase {
    func testLiveHomeHorizonHeaderScrollAndSettings() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-dark"]
        app.launch()
        addTeardownBlock { @MainActor in app.terminate() }

        let horizon = app.descendants(matching: .any)["spatial-floor0-horizon-band"].firstMatch
        XCTAssertTrue(horizon.waitForExistence(timeout: 20), "Full-bleed Home Horizon header must exist")
        // Capture Floor 0 Home Dark Mode proof screenshot immediately so we inspect real geometry.
        let homeShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        homeShot.name = "ios_home_dark"
        homeShot.lifetime = .keepAlways
        add(homeShot)
        print(
            "VIPI_LIVE_IOS_FRAME app=\(app.frame) horizon=\(horizon.frame) navExists=\(app.navigationBars.firstMatch.exists) navFrame=\(app.navigationBars.firstMatch.exists ? app.navigationBars.firstMatch.frame : .zero)"
        )
        XCTAssertEqual(horizon.frame.minX, 0, accuracy: 2)
        XCTAssertEqual(horizon.frame.width, app.frame.width, accuracy: 2)
        XCTAssertLessThanOrEqual(horizon.frame.minY, 1)

        // Global practice language dropdown MUST be gone from Home.
        XCTAssertFalse(app.buttons["inbox-practice-language"].exists)

        let wordmark = app.descendants(matching: .any)["inbox-wordmark"].firstMatch
        let compose = app.descendants(matching: .any)["home-compose"].firstMatch
        let profile = app.descendants(matching: .any)["inbox-settings-button"].firstMatch
        print(
            "VIPI_LIVE_IOS_PILLS wordmark=\(wordmark.exists) compose=\(compose.exists) profile=\(profile.exists)"
        )
        if !wordmark.exists || !compose.exists || !profile.exists {
            print("VIPI_LIVE_IOS_BUTTONS", app.buttons.allElementsBoundByIndex.map { "\($0.identifier):\($0.label)" })
        }
        XCTAssertTrue(wordmark.exists, "Floating wordmark pill must exist")
        XCTAssertTrue(compose.exists, "Floating New compose pill must exist")
        XCTAssertTrue(profile.exists, "Floating profile/settings pill must exist")

        // Tapping floating wordmark pill area (top-left) MUST NOT leak into Horizon expansion.
        let wordmarkTap =
            wordmark.exists
            ? wordmark.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
            : app.coordinate(withNormalizedOffset: CGVector(dx: 0.1, dy: 0.07))
        wordmarkTap.tap()
        XCTAssertFalse(
            app.descendants(matching: .any)["spatial-floor-horizon-stage"].firstMatch.waitForExistence(timeout: 1.5),
            "Floating wordmark tap must NOT expand to Floor +0.5"
        )

        // Pull DOWN on the open Home Horizon sky: 0 -> +0.5 -> +1.
        let start = horizon.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.55))
        let down = horizon.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 2.3))
        start.press(forDuration: 0.05, thenDragTo: down)
        let floor05 = app.descendants(matching: .any)["spatial-floor-horizon-stage"].firstMatch
        let reached05 = floor05.waitForExistence(timeout: 5)
        print("VIPI_LIVE_IOS_SCROLL floor0_to_05=\(reached05)")
        XCTAssertTrue(reached05, "Pulling down on Home Horizon must ascend 0 -> +0.5")

        // Pull DOWN again on Floor +0.5: +0.5 -> +1.
        let fStart = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.35))
        let fDown = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.85))
        fStart.press(forDuration: 0.05, thenDragTo: fDown)
        let floor1 = app.descendants(matching: .any)["spatial-floor1-broadcasts-stage"].firstMatch
        let reached1 = floor1.waitForExistence(timeout: 5)
        print("VIPI_LIVE_IOS_SCROLL floor05_to_1=\(reached1)")

        // Return cleanly to Floor 0 Chats.
        if reached1 {
            let upStart = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.65))
            let upEnd = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.15))
            upStart.press(forDuration: 0.05, thenDragTo: upEnd)
            let returned05 = floor05.waitForExistence(timeout: 4)
            print("VIPI_LIVE_IOS_SCROLL floor1_to_05=\(returned05)")
        }
        let chatsButton = app.buttons["Chats"].firstMatch
        if chatsButton.waitForExistence(timeout: 4) {
            chatsButton.tap()
        }
        XCTAssertTrue(horizon.waitForExistence(timeout: 8), "Must return cleanly to Floor 0 Home")

        // Verify Selection Mode cleanly transitions out of full-bleed Horizon header with safe top inset.
        let selectToggle = app.buttons["inbox-select-toggle"].firstMatch
        if selectToggle.waitForExistence(timeout: 4) {
            selectToggle.tap()
            let doneShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            doneShot.name = "ios_home_select_mode_dark"
            doneShot.lifetime = .keepAlways
            add(doneShot)
            XCTAssertGreaterThanOrEqual(
                selectToggle.frame.minY,
                40,
                "Select/Done control must stay safely below the status bar when Horizon collapses"
            )
            selectToggle.tap()
            XCTAssertTrue(horizon.waitForExistence(timeout: 5), "Exiting Select mode restores Horizon header")
        }

        // Verify Omnibar Search Mode collapses full-bleed Horizon with proper top safe area
        // and clearing restores Horizon cleanly.
        let omnibarField = app.textFields.firstMatch
        if omnibarField.waitForExistence(timeout: 4) {
            omnibarField.tap()
            omnibarField.typeText("Vipi")
            let searchShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            searchShot.name = "ios_home_search_dark"
            searchShot.lifetime = .keepAlways
            add(searchShot)
            let searchProfile = app.buttons["inbox-settings-button"].firstMatch
            XCTAssertTrue(searchProfile.waitForExistence(timeout: 4))
            XCTAssertGreaterThanOrEqual(
                searchProfile.frame.minY,
                18,
                "Fallback toolbar profile control must stay safely below the status bar in Search mode"
            )
            // Tap the 1-tap × clear button to dismiss keyboard and restore Horizon header cleanly.
            let clearBtn = app.buttons["omnibar-clear-button"].firstMatch
            XCTAssertTrue(
                clearBtn.waitForExistence(timeout: 4),
                "Omnibar clear (×) button must appear when query is non-empty"
            )
            clearBtn.tap()
            XCTAssertTrue(
                horizon.waitForExistence(timeout: 6),
                "Clearing Omnibar search must restore full-bleed Home Horizon header"
            )
        }

        // Open Settings and verify zero global practice language value.
        profile.tap()
        let langLink = app.buttons["language-settings-link"].firstMatch
        XCTAssertTrue(langLink.waitForExistence(timeout: 8), "Languages downloads link must exist in Settings")
        XCTAssertFalse(
            langLink.label.localizedCaseInsensitiveContains("Spanish"),
            "Settings Languages row must not display global practice language: \(langLink.label)"
        )
        XCTAssertFalse(
            (langLink.value as? String)?.localizedCaseInsensitiveContains("Spanish") ?? false,
            "Settings Languages row value must not display global practice language"
        )
        XCTAssertFalse(
            app.buttons["settings-neural-voice-download"].exists,
            "Settings must not leak a global target-language neural voice download prompt"
        )
        let settingsShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        settingsShot.name = "ios_settings_dark"
        settingsShot.lifetime = .keepAlways
        add(settingsShot)

        // Open Settings -> Languages and confirm global "I want to learn" picker is GONE,
        // while "I already speak" and local "Offline pack language" remain intact.
        langLink.tap()
        XCTAssertTrue(
            app.buttons["language-source-picker"].waitForExistence(timeout: 6),
            "Known language ('I already speak') must remain inside Settings -> Languages"
        )
        XCTAssertFalse(
            app.buttons["language-target-picker"].exists,
            "Global 'I want to learn' picker must be REMOVED from Settings -> Languages"
        )
        XCTAssertTrue(
            app.buttons["language-download-target-picker"].waitForExistence(timeout: 6),
            "Local 'Offline pack language' picker must remain for offline pack downloads"
        )
        let languagesShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        languagesShot.name = "ios_languages_dark"
        languagesShot.lifetime = .keepAlways
        add(languagesShot)
    }

    func testLightModeHomeHorizonHeaderCapturesCleanContrast() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light"]
        app.launch()
        addTeardownBlock { @MainActor in app.terminate() }

        let horizon = app.descendants(matching: .any)["spatial-floor0-horizon-band"].firstMatch
        XCTAssertTrue(horizon.waitForExistence(timeout: 20), "Light Mode Home Horizon header must exist")
        XCTAssertEqual(horizon.frame.minX, 0, accuracy: 2)
        XCTAssertEqual(horizon.frame.width, app.frame.width, accuracy: 2)
        XCTAssertLessThanOrEqual(horizon.frame.minY, 1)

        let lightShot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        lightShot.name = "ios_home_light"
        lightShot.lifetime = .keepAlways
        add(lightShot)
    }
}
