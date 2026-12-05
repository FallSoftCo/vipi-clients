import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

@MainActor final class NativeBrandScaleTests: XCTestCase {
    func testApprovedTransparentWordmarkFollowsNativeDayAndNight() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned simulator brand capture only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        defer { app.terminate() }
        for theme in ["light", "dark"] {
            app.launchArguments = ["-vipi-welcome", "-vipi-appearance-" + theme]
            launchPortraitApp(app)
            XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 12))
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "native-approved-transparent-wordmark-welcome-" + theme
            shot.lifetime = .keepAlways
            add(shot)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "native-approved-transparent-wordmark-welcome-" + theme + "-tree"
            tree.lifetime = .keepAlways
            add(tree)
            app.terminate()
        }
    }

    func testStockHomeAndOwnedLauncherIconWithoutMovingIcons() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned simulator brand capture only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-welcome", "-vipi-appearance-light"]
        launchPortraitApp(app)
        defer { app.terminate() }
        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 15))
        XCUIDevice.shared.press(.home)
        let board = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let photos = board.icons["Photos"].firstMatch
        for _ in 0..<4 {
            if photos.exists && photos.isHittable { break }
            board.swipeRight()
        }
        XCTAssertTrue(photos.exists && photos.isHittable)
        func capture(_ name: String) {
            let image = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            image.name = name
            image.lifetime = .keepAlways
            add(image)
        }
        capture("native-stock-first-springboard-page-no-icon-moves")
        let icon = board.icons["Vipi QA"].firstMatch
        for _ in 0..<5 {
            if icon.exists && icon.isHittable { break }
            board.swipeLeft()
        }
        XCTAssertTrue(icon.exists && icon.isHittable)
        capture("native-approved-wordmark-qa-icon-among-stock-apps")
        let value: [String: Any] = [
            "viewport_points": [
                "x": board.frame.minX, "y": board.frame.minY, "width": board.frame.width, "height": board.frame.height
            ],
            "icon_accessibility_frame_points": [
                "x": icon.frame.minX, "y": icon.frame.minY, "width": icon.frame.width, "height": icon.frame.height
            ],
            "no_icon_move": true, "no_uninstall": true, "owner_device": false, "qa_label": "Vipi QA"
        ]
        let proof = XCTAttachment(
            data: try JSONSerialization.data(withJSONObject: value, options: .sortedKeys),
            uniformTypeIdentifier: "public.json")
        proof.name = "native-launcher-stock-context-bounds"
        proof.lifetime = .keepAlways
        add(proof)
        app.activate()
        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 8))
        capture("native-approved-wordmark-onboarding-at-native-scale")
    }
}
