import XCTest

/// The signed-out wizard is the first-run experience. Each page owns one idea,
/// and every page after the introduction must offer a visible forward action.
final class ImmersionTutorialTests: XCTestCase {
    @MainActor func testSelectedLanguageStartsSetupAndPreviewsWithoutTyping() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-welcome", "-vipi-source", "en", "-vipi-target", "es", "-vipi-appearance-light",
            "-AppleLanguages", "(en)", "-AppleLocale", "en_US"
        ]
        app.launch()
        defer { app.terminate() }

        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 20))
        XCTAssertEqual(app.staticTexts["mambo-name-title"].label, "Chat with friends. Pick up a language.")
        XCTAssertTrue(app.staticTexts["mambo-eyebrow"].exists)
        XCTAssertTrue(element(app, "mambo-hero-chat").exists)
        XCTAssertTrue(element(app, "mambo-background").exists)
        XCTAssertFalse(app.staticTexts["tutorial-title"].exists)
        capture("ios-mambo-01-name", app: app)

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-languages-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["mambo-known-language"].exists)
        XCTAssertTrue(app.buttons["mambo-target-language"].exists)
        let target = app.buttons["mambo-target-language"]
        target.tap()
        let french = app.buttons["French · Français"]
        XCTAssertTrue(french.waitForExistence(timeout: 10))
        for _ in 0..<5 where !french.isHittable { app.swipeUp() }
        french.tap()
        let download = element(app, "mambo-language-download-status")
        XCTAssertTrue(download.waitForExistence(timeout: 10), "Choosing French must start setup before Continue.")
        XCTAssertEqual(target.value as? String, "French")
        capture("ios-mambo-02-languages", app: app)

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-preview-title"].waitForExistence(timeout: 10))
        let rendered = element(app, "immersionText")
        XCTAssertTrue(rendered.waitForExistence(timeout: 10))
        XCTAssertTrue(rendered.label.contains("Café tomorrow?"))
        XCTAssertTrue(element(app, "immersion-example-pair").exists)
        XCTAssertTrue(element(app, "mambo-language-download-status").exists)
        XCTAssertFalse(app.buttons["immersion-example-play"].exists)
        let bubble = element(app, "mambo-message-bubble")
        for _ in 0..<5 where !bubble.isHittable { app.swipeUp() }
        XCTAssertTrue(bubble.isHittable)
        capture("ios-mambo-03-preview-shallow", app: app)
        bubble.tap()

        let deepChoice = app.buttons["Deep"]
        if deepChoice.waitForExistence(timeout: 5) {
            deepChoice.tap()
            XCTAssertTrue(element(app, "mambo-message-bubble").waitForExistence(timeout: 20))
            XCTAssertTrue(element(app, "immersionText").label.contains("Café demain ?"))
            capture("ios-mambo-04-preview-deep", app: app)
        }

        tapContinue(app)
        XCTAssertTrue(app.staticTexts["mambo-notifications-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(app.buttons["mambo-start"].exists)
        capture("ios-mambo-05-notifications", app: app)

        app.buttons["mambo-start"].tap()
        XCTAssertTrue(app.switches["mambo-terms"].waitForExistence(timeout: 10))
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
        for page in ["mambo-languages-title", "mambo-preview-title", "mambo-notifications-title"] {
            tapContinue(app)
            dismissSystemTranslateSheetIfNeeded(app)
            XCTAssertTrue(app.staticTexts[page].waitForExistence(timeout: 10))
        }
    }

    @MainActor func testColdInvitationOpensAccountActionAndSurvivesGuestEntry() throws {
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-welcome", "-AppleLanguages", "(fr)", "-AppleLocale", "fr_FR"]
        app.launch()
        app.terminate()
        app.launchArguments = ["-AppleLanguages", "(fr)", "-AppleLocale", "fr_FR"]
        app.open(try XCTUnwrap(URL(string: "co.fallsoft.vipi://invite/vqa_launch")))
        let invitation = app.staticTexts["pending-friend-invitation"]
        XCTAssertTrue(invitation.waitForExistence(timeout: 15))
        XCTAssertTrue(invitation.label.contains("@vqa_launch"))
        capture("ios-cold-invitation-fr", app: app)
        app.open(try XCTUnwrap(URL(string: "co.fallsoft.vipi://auth/callback?error=access_denied")))
        XCTAssertTrue(invitation.waitForExistence(timeout: 10))
        app.buttons["mambo-invitation-sign-in"].tap()
        let terms = app.switches["mambo-terms"]
        XCTAssertTrue(terms.waitForExistence(timeout: 10))
        let account = app.buttons["mambo-create-account"]
        XCTAssertTrue(account.waitForExistence(timeout: 10))
        XCTAssertTrue(account.isEnabled)
        account.tap()
        XCTAssertTrue(app.staticTexts["mambo-terms-prompt"].waitForExistence(timeout: 5))
        XCTAssertFalse(app.textFields["mambo-magic-email"].exists)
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

    @MainActor private func dismissSystemTranslateSheetIfNeeded(_ app: XCUIApplication) {
        // On physical devices without the selected Apple Translation pair installed,
        // `prepareTranslation()` can present the system "Translate" download modal sheet.
        for host in [app, XCUIApplication(bundleIdentifier: "com.apple.springboard")] {
            let nav = host.navigationBars["Translate"]
            if nav.waitForExistence(timeout: 1.5) {
                let close = nav.buttons.firstMatch
                if close.exists && close.isHittable {
                    close.tap()
                    _ = nav.waitForNonExistence(timeout: 4)
                    return
                }
            }
        }
    }

    @MainActor private func tapContinue(_ app: XCUIApplication) {
        dismissSystemTranslateSheetIfNeeded(app)
        let next = app.buttons["mambo-continue"]
        XCTAssertTrue(next.waitForExistence(timeout: 10))
        for _ in 0..<8 where !next.isHittable {
            dismissSystemTranslateSheetIfNeeded(app)
            app.swipeUp()
        }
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
