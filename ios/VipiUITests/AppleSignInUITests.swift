import XCTest

/// Verifies Guideline 4 (Sign in with Apple): users who sign in with Apple never
/// hit a mandatory post-sign-in name or email prompt, whether Apple supplies a
/// name (first authorization) or omits it (repeat authorization).
@MainActor final class AppleSignInUITests: XCTestCase {
    func testFirstTimeSignInWithAppleEntersChatsWithoutNamePrompt() throws {
        try runAppleSignInJourney(flag: "-vipi-siwa-name-qa", expectedName: "Jane Doe")
    }

    func testRepeatSignInWithAppleNilNameEntersChatsWithoutNamePrompt() throws {
        try runAppleSignInJourney(flag: "-vipi-siwa-nil-name-qa", expectedName: nil)
    }

    private func runAppleSignInJourney(flag: String, expectedName: String?) throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned isolated first-month root only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        let arguments = [
            "-vipi-first-month-root-qa", flag, "-vipi-appearance-light",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US"
        ]
        app.launchArguments = arguments + ["-vipi-welcome"]
        app.launch()
        addTeardownBlock { @MainActor in
            app.terminate()
            app.launchArguments = ["-vipi-first-month-root-qa", "-vipi-first-month-root-cleanup"]
            app.launch()
            XCTAssertTrue(app.staticTexts["first-month-root-cleaned"].waitForExistence(timeout: 15))
            app.terminate()
        }

        let proofPrefix = "first-month-root-qa-proof|"
        let evidence = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH %@", proofPrefix)
        ).firstMatch
        func proof() -> [String: Any] {
            guard evidence.exists,
                let bytes = String(evidence.identifier.dropFirst(proofPrefix.count)).data(using: .utf8),
                let value = try? JSONSerialization.jsonObject(with: bytes) as? [String: Any]
            else { return [:] }
            return value
        }
        func observe(_ phase: String, _ predicate: @escaping ([String: Any]) -> Bool) -> [String: Any] {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [
                        XCTNSPredicateExpectation(
                            predicate: NSPredicate { _, _ in predicate(proof()) }, object: evidence)
                    ], timeout: 20), .completed, phase)
            let result = proof()
            XCTAssertEqual(result["unexpected"] as? Int, 0)
            return result
        }

        let openAccount = app.buttons["mambo-sign-in"]
        XCTAssertTrue(openAccount.waitForExistence(timeout: 15))
        openAccount.tap()

        let terms = app.switches["mambo-terms"]
        XCTAssertTrue(terms.waitForExistence(timeout: 10))
        let appleButton = app.buttons["mambo-sign-in-apple"]
        XCTAssertTrue(appleButton.waitForExistence(timeout: 10))
        for _ in 0..<4 where !appleButton.isHittable { app.swipeUp() }
        XCTAssertTrue(appleButton.isEnabled && appleButton.isHittable, "Apple sign-in stays non-dimmed and responsive")
        appleButton.tap()
        let termsPrompt = app.staticTexts["mambo-terms-prompt"]
        XCTAssertTrue(termsPrompt.waitForExistence(timeout: 5), "Tapping Apple sign-in before Terms must show prompt")
        XCTAssertEqual(proof()["auth_launches"] as? Int, 0)
        XCTAssertEqual(proof()["pending_auth"] as? Bool, false)
        for _ in 0..<4 where !terms.isHittable { app.swipeDown() }
        terms.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
        XCTAssertEqual(terms.value as? String, "1")
        XCTAssertFalse(termsPrompt.exists)
        for _ in 0..<4 where !appleButton.isHittable { app.swipeUp() }
        XCTAssertTrue(appleButton.isEnabled && appleButton.isHittable)
        appleButton.tap()

        let pending = observe("siwa-pending") {
            $0["auth_launches"] as? Int == 1 && $0["pending_auth"] as? Bool == true && $0["session"] as? Bool == false
        }
        let callback = try XCTUnwrap(URL(string: try XCTUnwrap(pending["callback"] as? String)))
        app.open(callback)

        XCTAssertTrue(app.images["inbox-wordmark"].waitForExistence(timeout: 20))
        XCTAssertFalse(app.textFields["profile-name"].exists, "SIWA must never require manual name entry")
        XCTAssertFalse(app.textFields["profile-username"].exists, "SIWA must never block on profile setup")

        let finished = observe("siwa-auto-provisioned") {
            $0["exchanges"] as? Int == 1 && $0["profiles"] as? Int == 1 && $0["registrations"] as? Int == 1
                && $0["session"] as? Bool == true
        }
        let createdName = try XCTUnwrap(finished["created_display_name"] as? String)
        let createdUsername = try XCTUnwrap(finished["created_username"] as? String)
        XCTAssertFalse(createdName.isEmpty)
        XCTAssertFalse(createdName.contains("@"))
        XCTAssertFalse(createdUsername.isEmpty)
        if let expectedName {
            XCTAssertEqual(createdName, expectedName)
        }
    }
}
