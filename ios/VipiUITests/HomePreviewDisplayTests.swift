import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

@MainActor final class HomePreviewDisplayTests: XCTestCase {
    func testPendingPreviewRejectsOldPairAndReplacedAccountResult() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned isolated preview display host only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-home-preview-display-qa", "-vipi-appearance-light"]
        launchPortraitApp(app)
        addTeardownBlock { @MainActor in app.terminate() }
        let prefix = "home-preview-proof|"
        func proof() -> [String: Any] {
            let row = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", prefix))
                .firstMatch
            guard row.exists, let data = String(row.identifier.dropFirst(prefix.count)).data(using: .utf8),
                let value = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
            else { return [:] }
            return value
        }
        let preview = app.descendants(matching: .any).matching(
            identifier: "chat-preview-c9a1a1d1-3ddd-4a43-8d40-824cc39b692a"
        ).firstMatch
        func wait(_ reason: String, _ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: app)],
                    timeout: 5), .completed, reason)
        }
        func capture(_ phase: String) throws {
            let data = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: proof(), options: .sortedKeys),
                uniformTypeIdentifier: "public.json")
            data.name = "home-preview-" + phase + "-proof"
            data.lifetime = .keepAlways
            add(data)
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = "home-preview-" + phase
            image.lifetime = .keepAlways
            add(image)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "home-preview-" + phase + "-AX"
            tree.lifetime = .keepAlways
            add(tree)
        }
        wait("Visible production preview requested one held old-account translation") {
            proof()["old_calls"] as? Int == 1 && proof()["old_held"] as? Bool == true && preview.exists
        }
        XCTAssertEqual(preview.label, String(localized: "Translating…"))
        XCTAssertEqual(proof()["controlled_render_only"] as? Bool, true)
        app.buttons["preview-change-pair"].tap()
        wait("Old owner mismatching the newly selected pair stays pending") {
            proof()["expected_target"] as? String == "fr" && preview.label == String(localized: "Translating…")
        }
        XCTAssertFalse(app.staticTexts["Original account message."].exists)
        XCTAssertFalse(app.staticTexts["Resultado anterior del mensaje."].exists)
        try capture("pair-mismatch-pending")
        app.buttons["preview-replace-account"].tap()
        wait("Only replacement account owner supplies the current French preview") {
            proof()["new_calls"] as? Int == 1 && proof()["old_owner_closed"] as? Bool == true
                && preview.label == "Nouvelle traduction du compte."
        }
        try capture("replacement-account-complete")
        app.buttons["preview-release-old"].tap()
        wait("Exact retained old task completed cancellation without publishing a result") {
            proof()["old_task_completed"] as? Bool == true && proof()["old_task_cancelled"] as? Bool == true
                && proof()["old_task_has_value"] as? Bool == false && proof()["old_returned"] as? Bool == true
        }
        XCTAssertEqual(preview.label, "Nouvelle traduction du compte.")
        XCTAssertEqual(proof()["new_cached_practice"] as? String, "Nouvelle traduction du compte.")
        XCTAssertEqual(proof()["old_calls"] as? Int, 1)
        XCTAssertEqual(proof()["new_calls"] as? Int, 1)
        XCTAssertFalse(app.staticTexts["Original account message."].exists)
        XCTAssertFalse(app.staticTexts["Resultado anterior del mensaje."].exists)
        try capture("late-old-account-completion-rejected")
    }
}

/// Independently authenticated loopback accounts, production HTTP/Signal/vault
/// and the actual Home/Friend viewport. No scripted receipt response is used.
