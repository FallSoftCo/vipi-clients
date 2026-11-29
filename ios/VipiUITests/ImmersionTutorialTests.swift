import XCTest

/// The signed-out wizard is the first-run experience. Each page owns one idea,
/// and every page after the introduction must offer a visible forward action.
final class ImmersionTutorialTests: XCTestCase {
    @MainActor func testBundledExamplesAndOptionalDownloadsBeforeGuestInbox() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-welcome", "-vipi-source", "en", "-vipi-target", "fr", "-vipi-appearance-light",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US"
        ]
        app.launch()
        defer { app.terminate() }

        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 20))
        XCTAssertEqual(app.staticTexts["mambo-name-title"].label, "Mambo Vipi")
        XCTAssertTrue(element(app, "mambo-background").exists)
        XCTAssertFalse(app.staticTexts["tutorial-title"].exists)
        capture("ios-mambo-01-name", app: app)

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-languages-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["mambo-known-language"].exists)
        XCTAssertTrue(app.buttons["mambo-target-language"].exists)
        capture("ios-mambo-02-languages", app: app)

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-shallow-title"].waitForExistence(timeout: 10))
        let rendered = element(app, "immersionText")
        XCTAssertTrue(rendered.waitForExistence(timeout: 10))
        XCTAssertTrue(rendered.label.contains("I’ll wait by the ventana."))
        XCTAssertTrue(element(app, "immersion-example-pair").exists)
        XCTAssertFalse(app.buttons["language-download-start"].exists)
        XCTAssertTrue(app.buttons["immersion-example-play"].exists)
        let listen = app.buttons["immersion-example-play"]
        for _ in 0..<5 where !listen.isHittable { app.swipeUp() }
        XCTAssertTrue(listen.isHittable)
        capture("ios-mambo-03-shallow", app: app)
        listen.tap()

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-deep-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(element(app, "mambo-message-bubble").waitForExistence(timeout: 20))
        XCTAssertTrue(element(app, "immersionText").label.contains("Te espero junto a la ventana."))
        XCTAssertFalse(app.buttons["language-download-start"].exists)
        capture("ios-mambo-04-deep", app: app)

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-listen-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["mambo-continue"].waitForExistence(timeout: 10), "Hear-it page must not dead-end")
        capture("ios-mambo-05-listen", app: app)

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-downloads-title"].waitForExistence(timeout: 10))
        let selectedTarget = element(app, "language-download-target")
        XCTAssertTrue(selectedTarget.exists)
        XCTAssertTrue(
            selectedTarget.label.contains("French") || (selectedTarget.value as? String)?.contains("French") == true,
            "Download setup must use the chosen pair independently of the Spanish sample. \(selectedTarget.debugDescription)"
        )
        XCTAssertTrue(element(app, "language-download-status").waitForExistence(timeout: 10))
        let skip = app.buttons["mambo-downloads-skip"]
        XCTAssertTrue(skip.isHittable, "Skipping downloads must be visible without scrolling at standard text size.")
        capture("ios-mambo-06-downloads", app: app)
        skip.tap()
        XCTAssertTrue(app.staticTexts["mambo-invite-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["mambo-share"].exists)
        XCTAssertTrue(app.buttons["mambo-invite-continue"].exists)
        capture("ios-mambo-07-invite", app: app)

        app.buttons["mambo-invite-continue"].tap()
        XCTAssertTrue(app.staticTexts["mambo-privacy-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.staticTexts["mambo-privacy-title"].label.contains("Private"))
        capture("ios-mambo-08-privacy", app: app)

        app.buttons["mambo-start"].tap()
        XCTAssertTrue(app.buttons["mambo-not-now"].waitForExistence(timeout: 10))
        app.buttons["mambo-not-now"].tap()
        XCTAssertTrue(app.staticTexts["Sign in to start chatting with friends."].waitForExistence(timeout: 15))
        XCTAssertTrue(app.buttons["guest-sign-in"].exists)
        capture("ios-mambo-guest-inbox", app: app)
    }

    @MainActor func testLargestArabicWizardKeepsForwardActionsReachable() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-welcome", "-vipi-source", "ar", "-vipi-target", "en", "-vipi-appearance-dark",
            "-AppleLanguages", "(ar)", "-AppleLocale", "ar", "-UIPreferredContentSizeCategoryName",
            "UICTContentSizeCategoryAccessibilityXXXL"
        ]
        app.launch()
        defer { app.terminate() }
        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 20))
        let next = app.buttons["mambo-continue"]
        for _ in 0..<8 where !next.isHittable { app.swipeUp() }
        XCTAssertTrue(next.isHittable)
        XCTAssertTrue(
            app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "سواحيلية")).firstMatch.exists)
        capture("ios-mambo-arabic-largest", app: app)
        for page in ["mambo-languages-title", "mambo-shallow-title", "mambo-deep-title", "mambo-listen-title"] {
            tapContinue(app)
            XCTAssertTrue(app.staticTexts[page].waitForExistence(timeout: 10))
        }
        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-downloads-title"].waitForExistence(timeout: 10))
        let skip = app.buttons["mambo-downloads-skip"]
        for _ in 0..<8 where !skip.isHittable { app.swipeUp() }
        XCTAssertTrue(skip.isHittable)
        capture("ios-mambo-arabic-largest-downloads", app: app)
    }

    @MainActor func testColdInvitationOpensAccountActionAndSurvivesGuestEntry() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-welcome", "-AppleLanguages", "(fr)", "-AppleLocale", "fr_FR"]
        app.launch()
        app.terminate()
        app.open(try XCTUnwrap(URL(string: "co.fallsoft.vipi://invite/vqa_launch")))
        let invitation = app.staticTexts["pending-friend-invitation"]
        XCTAssertTrue(invitation.waitForExistence(timeout: 15))
        XCTAssertTrue(invitation.label.contains("@vqa_launch"))
        capture("ios-cold-invitation-fr", app: app)
        app.open(try XCTUnwrap(URL(string: "co.fallsoft.vipi://auth/callback?error=access_denied")))
        XCTAssertTrue(invitation.waitForExistence(timeout: 10))
        app.buttons["mambo-invitation-sign-in"].tap()
        let account = app.buttons["mambo-create-account"]
        XCTAssertTrue(account.waitForExistence(timeout: 10))
        XCTAssertEqual(account.label, "Se connecter")
        XCTAssertTrue(
            app.staticTexts.containing(NSPredicate(format: "label CONTAINS %@", "messagerie Vipi est gratuite"))
                .firstMatch.exists)
        capture("ios-invitation-account-fr", app: app)
        app.buttons["mambo-not-now"].tap()
        XCTAssertTrue(app.buttons["guest-sign-in"].waitForExistence(timeout: 10))
        XCTAssertTrue(invitation.exists)
        app.terminate()
        app.launchArguments = ["-AppleLanguages", "(fr)", "-AppleLocale", "fr_FR"]
        app.launch()
        XCTAssertTrue(app.buttons["guest-sign-in"].waitForExistence(timeout: 10))
        XCTAssertTrue(invitation.label.contains("@vqa_launch"))
        app.buttons["dismiss-friend-invitation"].tap()
        XCTAssertFalse(invitation.exists)
        app.terminate()
        app.launch()
        XCTAssertTrue(app.buttons["guest-sign-in"].waitForExistence(timeout: 10))
        XCTAssertFalse(invitation.exists)
    }

    @MainActor private func tapContinue(_ app: XCUIApplication) {
        let next = app.buttons["mambo-continue"]
        XCTAssertTrue(next.waitForExistence(timeout: 10))
        for _ in 0..<8 where !next.isHittable { app.swipeUp() }
        XCTAssertTrue(next.isHittable)
        next.tap()
    }

    @MainActor private func element(_ app: XCUIApplication, _ identifier: String) -> XCUIElement {
        app.descendants(matching: .any).matching(identifier: identifier).firstMatch
    }

    @MainActor private func capture(_ name: String, app: XCUIApplication) {
        let picture = XCTAttachment(screenshot: app.screenshot())
        picture.name = name
        picture.lifetime = .keepAlways
        add(picture)
        let tree = XCTAttachment(string: app.debugDescription)
        tree.name = name + "-native-tree"
        tree.lifetime = .keepAlways
        add(tree)
    }
}
