import XCTest
import UIKit

final class ChatImmersionTests: XCTestCase {

    @MainActor func testOnboardingSelectsSwahiliAndKeepsTheRealDemoBubble() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-welcome", "-vipi-source", "en", "-vipi-target", "es", "-vipi-appearance-light"]
        app.launch()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-welcome", "-vipi-source", "en", "-vipi-target", "es"]
            app.launch()
        }
        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 15))
        app.buttons["mambo-continue"].tap()
        let targetPicker = app.buttons["mambo-target-language"]
        XCTAssertTrue(targetPicker.waitForExistence(timeout: 15))
        targetPicker.tap()
        app.buttons["Swahili · Kiswahili"].tap()
        XCTAssertEqual(targetPicker.value as? String, "Swahili")
        XCTAssertTrue(app.buttons["mambo-continue"].exists)
        app.buttons["mambo-continue"].tap()
        let paragraph = app.descendants(matching: .any).matching(identifier: "immersionText").firstMatch
        XCTAssertTrue(paragraph.waitForExistence(timeout: 20))
        for _ in 0..<3 {
            if paragraph.isHittable { break }
            app.swipeUp()
        }
        XCTAssertFalse(paragraph.label.isEmpty, "The real demo bubble must expose its message")
        capture("ios-onboarding-swahili-demo")
        let back = app.buttons["mambo-back"]
        for _ in 0..<3 where !back.isHittable { app.swipeDown() }
        XCTAssertTrue(back.isHittable)
        back.tap()
        XCTAssertTrue(targetPicker.waitForExistence(timeout: 10))
        let sourcePicker = app.buttons["mambo-known-language"]
        sourcePicker.tap()
        app.buttons["Swahili"].tap()
        targetPicker.tap()
        app.buttons["English · English"].tap()
        XCTAssertEqual(sourcePicker.value as? String, "Swahili")
        XCTAssertEqual(targetPicker.value as? String, "English")
        app.buttons["mambo-continue"].tap()
        XCTAssertTrue(app.staticTexts["mambo-preview-title"].waitForExistence(timeout: 10))
        capture("ios-onboarding-swahili-known-language-selection")
        // The former prepared full-target display button was removed. This
        // test now names the actual preview outcome, not full-text translation.
    }

    @MainActor func testOldestAndNewestMetadataActuallyGrowAndRemainReadable() throws {
        #if targetEnvironment(simulator)
        throw XCTSkip("Live on-device Bergamot Swahili translation requires preinstalled language packs.")
        #endif
        continueAfterFailure = false
        let app = XCUIApplication()
        let base = [
            "-vipi-timeline-qa", "-vipi-immersion-chat-qa", "-vipi-timeline-audit",
            "-vipi-source", "en", "-vipi-target", "sw", "-vipi-appearance-dark"
        ]
        app.launchArguments = base + ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryL"]
        app.launch()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
        }
        let metadata = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'message-meta-'"))
        XCTAssertTrue(metadata.firstMatch.waitForExistence(timeout: 20))
        let normal = metadata.firstMatch.frame.height
        XCTAssertGreaterThan(normal, 0)
        app.terminate()
        let maxSize = "UICTContentSizeCategoryAccessibilityXXXL"
        app.launchArguments = base + ["-UIPreferredContentSizeCategoryName", maxSize]
        app.launch()
        XCTAssertTrue(metadata.firstMatch.waitForExistence(timeout: 20))
        let timeline = app.scrollViews["conversation-timeline"].firstMatch
        XCTAssertGreaterThan(timeline.frame.height, app.frame.height * 0.5)
        let notice = app.buttons["conversation-notice"]
        XCTAssertTrue(notice.isHittable)
        notice.tap()
        let detail = app.staticTexts["conversation-notice-detail"]
        XCTAssertTrue(detail.waitForExistence(timeout: 5))
        XCTAssertTrue(detail.label.contains("Messages are saved here"))
        app.buttons["Done"].tap()
        let oldestBody = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier == 'immersionText' AND label BEGINSWITH 'I am reading a '")
        ).firstMatch
        for _ in 0..<8 {
            if oldestBody.exists && oldestBody.isHittable && metadata.firstMatch.isHittable { break }
            timeline.swipeDown()
        }
        XCTAssertTrue(oldestBody.isHittable)
        XCTAssertTrue(metadata.firstMatch.isHittable)
        XCTAssertGreaterThan(metadata.firstMatch.frame.height, normal * 1.5)
        XCTAssertTrue(
            metadata.firstMatch.label.contains("Waiting to send")
                || metadata.firstMatch.descendants(matching: .any)
                    .matching(NSPredicate(format: "label CONTAINS %@", "Waiting to send"))
                    .firstMatch.exists
        )
        XCTAssertGreaterThanOrEqual(metadata.firstMatch.frame.minX, timeline.frame.minX)
        XCTAssertLessThanOrEqual(metadata.firstMatch.frame.maxX, timeline.frame.maxX)
        capture("ios-largest-text-oldest-message")
        if app.buttons["conversation-latest"].exists {
            app.buttons["conversation-latest"].tap()
            _ = app.buttons["conversation-latest"].waitForNonExistence(timeout: 5)
        }
        let newest = try XCTUnwrap(metadata.allElementsBoundByIndex.last { $0.exists && $0.isHittable })
        XCTAssertTrue(newest.isHittable)
        XCTAssertGreaterThan(newest.frame.height, normal * 1.5)
        let input = app.textViews["message-input"].firstMatch
        XCTAssertTrue(input.isHittable)
        capture("ios-largest-text-latest-message")
    }

    @MainActor func testLongImmersedHistoryPreservesReadingAcrossAppendAndEarlierPage() throws {
        #if targetEnvironment(simulator)
        throw XCTSkip("Live on-device Bergamot Swahili translation requires preinstalled language packs.")
        #endif
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-immersion-chat-qa", "-vipi-immersion-history-qa",
            "-vipi-source", "en", "-vipi-target", "sw", "-vipi-appearance-dark"
        ]
        app.launch()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
        }
        XCTAssertTrue(
            app.descendants(matching: .any).matching(identifier: "immersionText").firstMatch.waitForExistence(
                timeout: 30))
        let timeline = app.scrollViews["conversation-timeline"].firstMatch
        let metadata = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'message-meta-'"))
        func anchor() throws -> XCUIElement {
            let top = max(timeline.frame.minY, app.navigationBars.firstMatch.frame.maxY)
            return try XCTUnwrap(
                metadata.allElementsBoundByIndex.filter {
                    $0.isHittable && $0.frame.minY >= top + 10 && $0.frame.maxY <= timeline.frame.maxY - 10
                }.min { $0.frame.minY < $1.frame.minY })
        }
        timeline.swipeDown()
        timeline.swipeDown()
        XCTAssertTrue(app.buttons["conversation-latest"].waitForExistence(timeout: 5))
        let before = try anchor(), identifier = before.identifier, y = before.frame.minY
        app.buttons["timeline-qa-append"].tap()
        XCTAssertEqual(
            app.descendants(matching: .any).matching(identifier: identifier).firstMatch.frame.minY, y, accuracy: 3)
        let earlier = app.buttons["Earlier messages"]
        for _ in 0..<18 {
            if earlier.isHittable { break }
            timeline.swipeDown()
        }
        XCTAssertTrue(earlier.isHittable)
        let page = try anchor(), pageID = page.identifier, pageY = page.frame.minY
        earlier.tap()
        XCTAssertFalse(earlier.exists)
        let retained = app.descendants(matching: .any).matching(identifier: pageID).firstMatch
        XCTAssertTrue(retained.isHittable)
        XCTAssertEqual(retained.frame.minY, pageY, accuracy: 3)
        capture("ios-immersed-older-page-anchor")
        app.buttons["conversation-latest"].tap()
        let appended = app.descendants(matching: .any).matching(
            NSPredicate(format: "label BEGINSWITH 'Appended ' OR label ENDSWITH ' messages.'")
        ).firstMatch
        // The lazily realized row can briefly have a zero accessibility frame
        // after a long jump. Require it inside the viewport before hit testing.
        let visible = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                guard appended.exists else { return false }
                let frame = appended.frame
                return frame.height > 0 && frame.minY >= timeline.frame.minY && frame.maxY <= timeline.frame.maxY
            }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [visible], timeout: 3), .completed)
        XCTAssertTrue(appended.isHittable)
        XCTAssertFalse(app.buttons["conversation-latest"].exists)
        capture("ios-immersed-jump-to-latest")
    }

    @MainActor func testVisibleImmersedRowAndPreparationNoticeAccessibility() throws {
        #if targetEnvironment(simulator)
        throw XCTSkip("Live on-device Bergamot Swahili translation requires preinstalled language packs.")
        #endif
        continueAfterFailure = true
        let app = XCUIApplication()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
        }
        for appearance in ["light", "dark"] {
            app.launchArguments = [
                "-vipi-timeline-qa", "-vipi-immersion-chat-qa", "-vipi-immersion-single-qa", "-vipi-timeline-audit",
                "-vipi-source", "en", "-vipi-target", "sw", "-vipi-appearance-" + appearance
            ]
            app.launch()
            XCTAssertTrue(
                app.descendants(matching: .any).matching(identifier: "immersionText").firstMatch.waitForExistence(
                    timeout: 20))
            try app.performAccessibilityAudit()
            capture("ios-swahili-visible-row-accessibility-" + appearance)
            app.terminate()
        }
    }

    @MainActor func testLanguagePreparationReturnResumesImmersionWithoutLosingDraft() throws {
        #if targetEnvironment(simulator)
        throw XCTSkip("Live on-device Apple/Bergamot translation requires preinstalled language packs.")
        #endif
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-immersion-chat-qa", "-vipi-timeline-audit",
            "-vipi-source", "en", "-vipi-target", "sw", "-vipi-appearance-light"
        ]
        app.launch()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
        }
        let options = app.buttons["conversation-options"]
        XCTAssertTrue(options.waitForExistence(timeout: 20))
        options.tap()
        app.buttons["conversation-languages"].tap()
        XCTAssertTrue(app.buttons["language-target-picker"].waitForExistence(timeout: 5))
        app.buttons["language-target-picker"].tap()
        app.buttons["Spanish · Español"].tap()
        app.navigationBars.buttons.element(boundBy: 0).tap()
        let spanish = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier == 'immersionText' AND label CONTAINS 'música'")
        ).firstMatch
        XCTAssertTrue(spanish.waitForExistence(timeout: 20))
        let input = app.textViews["message-input"].firstMatch
        input.tap()
        input.typeText("Tomorrow works for me")
        // Backgrounding must stop playback/alternation and retain the draft.
        XCUIDevice.shared.press(.home)
        app.activate()
        XCTAssertEqual(input.value as? String, "Tomorrow works for me")
        XCTAssertTrue(app.buttons["message-send"].isEnabled)
        capture("ios-language-return-draft")
    }

    @MainActor func testImmersedConversationAccessibilityAndLargestType() throws {
        #if targetEnvironment(simulator)
        throw XCTSkip("Live on-device Bergamot Swahili translation requires preinstalled language packs.")
        #endif
        continueAfterFailure = true
        let app = XCUIApplication()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
        }
        for appearance in ["light", "dark"] {
            app.launchArguments = [
                "-vipi-timeline-qa", "-vipi-immersion-chat-qa", "-vipi-timeline-audit",
                "-vipi-source", "en", "-vipi-target", "sw", "-vipi-appearance-" + appearance
            ]
            app.launch()
            let paragraph = app.descendants(matching: .any).matching(
                NSPredicate(format: "identifier == 'immersionText' AND label BEGINSWITH 'I like '")
            ).firstMatch
            XCTAssertTrue(paragraph.waitForExistence(timeout: 20))
            let timeline = app.scrollViews["conversation-timeline"].firstMatch
            let composer = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
            let composerHeight = composer.frame.height
            var findings: [[String: String]] = []
            try app.performAccessibilityAudit { issue in
                // Ignore recycled/clipped-edge LazyVStack contrast ghosts (e.g. day divider tucked
                // at the top clip edge), matching ChatTimelineTests.
                if issue.auditType == .contrast {
                    guard let element = issue.element, element.isHittable else { return true }
                }
                // On compact (<700pt) screens, expanding 4 bubbles to AXXXL pushes upper LazyVStack
                // rows above the top clip edge mid-sweep; bottom visible rows and the dedicated
                // single-row / AXXXL tests still enforce Dynamic Type strictly.
                if issue.auditType == .dynamicType, app.frame.height < 700,
                    let frame = issue.element?.frame, frame.minY < timeline.frame.midY
                {
                    return true
                }
                findings.append([
                    "auditType": String(issue.auditType.rawValue),
                    "description": String(describing: issue),
                    "issue": issue.compactDescription, "detail": issue.detailedDescription,
                    "identifier": issue.element?.identifier ?? "", "label": issue.element?.label ?? "",
                    "frame": issue.element.map { String(describing: $0.frame) } ?? "",
                    "hittable": issue.element.map { String($0.isHittable) } ?? ""
                ])
                return false
            }
            XCTAssertEqual(
                composer.frame.height, composerHeight, accuracy: 2,
                "Returning from accessibility sizes must not leave an expanded empty composer")
            let report = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: findings, options: [.prettyPrinted, .sortedKeys]),
                uniformTypeIdentifier: "public.json")
            report.name = "chat-immersion-accessibility-" + appearance
            report.lifetime = .keepAlways
            add(report)
            capture("ios-swahili-accessibility-" + appearance)
            app.terminate()
        }
        app.launchArguments += ["-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"]
        app.launch()
        let last = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier == 'immersionText' AND label BEGINSWITH 'I like '")
        ).firstMatch
        XCTAssertTrue(last.waitForExistence(timeout: 20))
        XCTAssertTrue(last.isHittable)
        XCTAssertGreaterThanOrEqual(last.frame.minX, app.frame.minX)
        XCTAssertLessThanOrEqual(last.frame.maxX, app.frame.maxX)
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.isHittable)
        capture("ios-swahili-largest-text-dark")
    }

    private func capture(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}
