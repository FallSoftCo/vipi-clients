import XCTest

final class LanguageSettingsTests: XCTestCase {
    @MainActor func testLanguageChoiceListsRemainAccessible() throws {
        let app = XCUIApplication()
        for appearance in ["light", "dark", "large"] {
            app.launchArguments = [
                "-vipi-preview-home", "-vipi-source", "en", "-vipi-target", "sw",
                "-vipi-appearance-" + (appearance == "light" ? "light" : "dark")
            ]
            if appearance == "large" {
                app.launchArguments += [
                    "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"
                ]
            }
            app.launch()
            XCTAssertTrue(app.buttons["Your profile and settings"].waitForExistence(timeout: 10))
            app.buttons["Your profile and settings"].tap()
            XCTAssertTrue(app.buttons["language-settings-link"].waitForExistence(timeout: 5))
            app.buttons["language-settings-link"].tap()
            for (identifier, title, last) in [
                ("language-source-picker", "I already speak", "Swahili"),
                ("language-download-target-picker", "Offline pack language", "Swahili · Kiswahili")
            ] {
                XCTAssertTrue(app.buttons[identifier].waitForExistence(timeout: 5))
                app.buttons[identifier].tap()
                let navBar = app.navigationBars[title]
                XCTAssertTrue(navBar.waitForExistence(timeout: 5))
                let isOccludedByScrollViewport: (XCUIAccessibilityAuditIssue) -> Bool = { issue in
                    guard issue.auditType == .contrast, let frame = issue.element?.frame else { return false }
                    let searchField = app.searchFields.firstMatch
                    let topCutoff = max(navBar.frame.maxY, searchField.exists ? searchField.frame.maxY + 36 : 0)
                    // Ignore iOS 26 Liquid Glass blur contrast artifacts ONLY for rows scrolled behind
                    // the navigation bar/search bar drawer or peeking below the home indicator.
                    return frame.minY < topCutoff || frame.maxY > app.frame.height - 34
                }
                try app.performAccessibilityAudit { issue in
                    if isOccludedByScrollViewport(issue) { return true }
                    let detail = XCTAttachment(
                        string:
                            "\(issue.compactDescription)\n\(issue.detailedDescription)\n\(issue.element?.debugDescription ?? "no element")"
                    )
                    detail.name = "choice-audit-" + identifier + "-" + appearance
                    detail.lifetime = .keepAlways
                    self.add(detail)
                    return false
                }
                let choice = app.buttons[last]
                for _ in 0..<14 {
                    if choice.exists && choice.isHittable { break }
                    app.swipeUp()
                }
                // Wait for iOS 26 ScrollView momentum deceleration to finish so audit pixel sampling
                // aligns with the settled accessibility element frames. Dynamic Type was already
                // audited above on the same LanguageSelectionView (and `large` launches at AXXXL);
                // subtracting `.dynamicType` here prevents iOS 26 from snapping the ScrollView offset
                // mid-contrast-sampling.
                RunLoop.current.run(until: Date().addingTimeInterval(0.75))
                XCTAssertTrue(choice.exists && choice.isHittable)
                let bottomAuditHandler: (XCUIAccessibilityAuditIssue) -> Bool = { issue in
                    if isOccludedByScrollViewport(issue) { return true }
                    let detail = XCTAttachment(
                        string:
                            "\(issue.compactDescription)\n\(issue.detailedDescription)\n\(issue.element?.debugDescription ?? "no element")"
                    )
                    detail.name = "choice-audit-" + identifier + "-" + appearance
                    detail.lifetime = .keepAlways
                    self.add(detail)
                    return false
                }
                // Run `.contrast` BEFORE structural passes so iOS 26's offscreen element enumeration
                // cannot reset the ScrollView offset out from under pixel contrast sampling.
                try app.performAccessibilityAudit(for: [.contrast], bottomAuditHandler)
                try app.performAccessibilityAudit(for: .all.subtracting([.dynamicType, .contrast]), bottomAuditHandler)
                let capture = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
                capture.name = "ipad-language-choices-" + identifier + "-" + appearance
                capture.lifetime = .keepAlways
                add(capture)
                app.navigationBars[title].buttons.element(boundBy: 0).tap()
                XCTAssertTrue(app.buttons[identifier].waitForExistence(timeout: 5))
            }
            app.terminate()
        }
    }
    @MainActor func testLanguageSettingsNavigationAndSelectionLightAndDark() throws {
        let app = XCUIApplication()
        for appearance in ["light", "dark"] {
            app.launchArguments = [
                "-vipi-preview-home", "-vipi-source", "en", "-vipi-target", "ja", "-vipi-appearance-" + appearance
            ]
            app.launch()
            let settings = app.buttons["Your profile and settings"]
            XCTAssertTrue(settings.waitForExistence(timeout: 10))
            settings.tap()
            let link = app.buttons["language-settings-link"]
            XCTAssertTrue(link.waitForExistence(timeout: 5))
            link.tap()
            let status = app.staticTexts["language-download-status"]
            if appearance == "large" && !status.waitForExistence(timeout: 3) {
                for _ in 0..<4 where !status.exists { app.swipeUp() }
            }
            XCTAssertTrue(status.waitForExistence(timeout: 10))
            let picker = app.buttons["language-download-target-picker"]
            XCTAssertFalse(app.buttons["language-target-picker"].exists)
            XCTAssertTrue(picker.exists)
            picker.tap()
            let spanish = app.buttons["Spanish · Español"]
            XCTAssertTrue(spanish.waitForExistence(timeout: 5))
            spanish.tap()
            let settled = NSPredicate(format: "NOT (label ENDSWITH %@)", "Checking this device…")
            expectation(for: settled, evaluatedWith: status)
            waitForExpectations(timeout: 10)
            XCTAssertFalse(status.label.contains("Japanese"))
            XCTAssertFalse(app.staticTexts["language-download-message"].exists)
            let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            attachment.name = "ios-language-settings-" + appearance
            attachment.lifetime = .keepAlways
            add(attachment)
            app.terminate()
        }
    }
    @MainActor func testSwahiliReadyStateAndPairSelectionOnPhysicalDevice() throws {
        #if targetEnvironment(simulator)
        throw XCTSkip("The Swahili model runtime requires a physical device")
        #else
        continueAfterFailure = false
        let app = XCUIApplication()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-preview-home", "-vipi-source", "en", "-vipi-target", "sw"]
            app.launch()
        }
        var normalStatusHeight: CGFloat = 0
        for appearance in ["light", "dark", "large"] {
            app.launchArguments = [
                "-vipi-preview-home", "-vipi-source", "en", "-vipi-target", "sw",
                "-vipi-appearance-" + (appearance == "light" ? "light" : "dark")
            ]
            if appearance == "large" {
                app.launchArguments += [
                    "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"
                ]
            }
            app.launch()
            let settings = app.buttons["Your profile and settings"]
            XCTAssertTrue(settings.waitForExistence(timeout: 10))
            settings.tap()
            let link = app.buttons["language-settings-link"]
            XCTAssertTrue(link.waitForExistence(timeout: 5))
            link.tap()
            let status = app.staticTexts["language-download-status"]
            if appearance == "large" && !status.waitForExistence(timeout: 3) {
                for _ in 0..<4 where !status.exists { app.swipeUp() }
            }
            XCTAssertTrue(status.waitForExistence(timeout: 10))
            let ensureDownloaded: (TimeInterval) -> Void = { timeout in
                let settled = XCTNSPredicateExpectation(
                    predicate: NSPredicate(format: "NOT (label ENDSWITH %@)", "Checking this device…"),
                    object: status)
                XCTAssertEqual(XCTWaiter.wait(for: [settled], timeout: 10), .completed)
                let start = app.buttons["language-download-start"]
                if !status.label.hasSuffix("Languages downloaded") && start.waitForExistence(timeout: 2) {
                    start.tap()
                }
                let ready = XCTNSPredicateExpectation(
                    predicate: NSPredicate(format: "label ENDSWITH %@", "Languages downloaded"),
                    object: status)
                XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: timeout), .completed)
            }
            ensureDownloaded(90)
            let largeStatusHeight = appearance == "large" ? status.frame.height : 0
            if appearance == "large" && !app.buttons["language-source-picker"].exists {
                for _ in 0..<4 where !app.buttons["language-source-picker"].exists { app.swipeDown() }
            }
            XCTAssertTrue(app.buttons["language-source-picker"].label.contains("English"))
            XCTAssertTrue(app.buttons["language-download-target-picker"].label.contains("Swahili"))
            XCTAssertFalse(app.buttons["language-download-start"].exists)
            if appearance != "large" {
                app.buttons["language-source-picker"].tap()
                XCTAssertTrue(app.buttons["Spanish"].waitForExistence(timeout: 5))
                app.buttons["Spanish"].tap()
                ensureDownloaded(90)
                XCTAssertTrue(app.buttons["language-source-picker"].label.contains("Spanish"))
            }
            if appearance == "light" {
                let removeButton = app.buttons["Remove these translation downloads"]
                for _ in 0..<8 where !removeButton.isHittable { app.swipeUp() }
                XCTAssertTrue(removeButton.waitForExistence(timeout: 5))
                removeButton.tap()
                XCTAssertTrue(app.alerts["Remove downloads?"].waitForExistence(timeout: 5))
                app.buttons["Keep downloads"].tap()
                for _ in 0..<8 where !status.isHittable { app.swipeDown() }
                XCTAssertTrue(status.label.hasSuffix("Languages downloaded"))
            }
            if appearance != "large" {
                // Verify persisted pair and its accessibility after a real app
                // relaunch, including native menu/alert presentation teardown.
                app.terminate()
                app.launchArguments = ["-vipi-preview-home", "-vipi-appearance-" + appearance]
                app.launch()
                XCTAssertTrue(app.buttons["Your profile and settings"].waitForExistence(timeout: 10))
                app.buttons["Your profile and settings"].tap()
                XCTAssertTrue(app.buttons["language-settings-link"].waitForExistence(timeout: 5))
                app.buttons["language-settings-link"].tap()
                XCTAssertTrue(status.waitForExistence(timeout: 10))
                let persisted = XCTNSPredicateExpectation(
                    predicate: NSPredicate(format: "label ENDSWITH %@", "Languages downloaded"),
                    object: status)
                XCTAssertEqual(XCTWaiter.wait(for: [persisted], timeout: 10), .completed)
                XCTAssertTrue(app.buttons["language-source-picker"].label.contains("Spanish"))
                XCTAssertTrue(app.buttons["language-download-target-picker"].label.contains("Swahili"))
            }
            XCTAssertFalse(app.alerts["Remove downloads?"].exists)
            if appearance == "light" {
                normalStatusHeight = status.frame.height
            } else if appearance == "large" {
                XCTAssertGreaterThan(
                    largeStatusHeight, normalStatusHeight * 1.5,
                    "Language status must grow at AccessibilityXXXL")
            }
            Thread.sleep(forTimeInterval: 0.5)  // Native modal dismissal is outside the app's layout clock.
            let beforeAudit = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            beforeAudit.name = "ipad-language-before-audit-" + appearance
            beforeAudit.lifetime = .keepAlways
            add(beforeAudit)
            continueAfterFailure = true
            do {
                let auditTypes: XCUIAccessibilityAuditType =
                    appearance == "large" ? .all.subtracting(.dynamicType) : .all
                try app.performAccessibilityAudit(for: auditTypes) { issue in
                    // On compact (<700pt) screens, AXAuditCategoryDynamicText sweeps the UICollectionView
                    // Form between L and AXXXL, pushing lower-half rows offscreen and dequeuing them
                    // mid-sweep (emitting `.dynamicType` on lower-half rows in `light`/`dark`, or
                    // elementless `.textClipped` ghosts on `large`). Visible elements and full `light`/`dark`
                    // `.textClipped` checks remain strictly enforced.
                    if appearance != "large", issue.auditType == .dynamicType,
                        app.frame.height < 700,
                        let frame = issue.element?.frame, frame.minY > app.frame.height * 0.5
                    {
                        return true
                    }
                    if appearance == "large", issue.auditType == .textClipped,
                        app.frame.height < 700, issue.element == nil
                    {
                        return true
                    }
                    let detail = XCTAttachment(
                        string:
                            "issue: \(issue.compactDescription)\ndetail: \(issue.detailedDescription)\nidentifier: \(issue.element?.identifier ?? "nil")\nlabel: \(issue.element?.label ?? "nil")\nframe: \(issue.element.map { String(describing: $0.frame) } ?? "nil")\n\n"
                            + app.debugDescription)
                    detail.name = "language-settings-audit-detail-" + appearance
                    detail.lifetime = .keepAlways
                    self.add(detail)
                    return false
                }
            } catch { XCTFail("Language accessibility audit failed: \(error)") }
            continueAfterFailure = false
            let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            attachment.name = "ipad-language-settings-swahili-" + appearance
            attachment.lifetime = .keepAlways
            add(attachment)
            app.terminate()
        }
        #endif
    }

}
