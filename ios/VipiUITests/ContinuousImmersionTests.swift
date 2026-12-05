import XCTest

@MainActor final class ContinuousImmersionTests: XCTestCase {
    func testReadingSurfaceKeepsStableGeometryAndPracticeWords() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-funding-qa", "-vipi-source", "en", "-vipi-target", "es", "-readingPace",
            "balanced"
        ]
        app.launch()
        let thread = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'chat-thread-'")).firstMatch
        XCTAssertTrue(thread.waitForExistence(timeout: 20))
        thread.tap()
        let text = app.descendants(matching: .any)["immersionText"]
        XCTAssertTrue(text.waitForExistence(timeout: 15))
        let target = "agua, agua!"
        XCTAssertEqual(
            XCTWaiter.wait(
                for: [XCTNSPredicateExpectation(predicate: NSPredicate(format: "label == %@", target), object: text)],
                timeout: 10), .completed)
        let label = text.label, frame = text.frame
        Thread.sleep(forTimeInterval: 2)
        XCTAssertEqual(text.label, label, "Visual practice state must not shift on its own")
        XCTAssertEqual(text.frame.height, frame.height, accuracy: 0.5)
        XCTAssertEqual(text.frame.minY, frame.minY, accuracy: 0.5)
        let capture = XCTAttachment(screenshot: app.screenshot())
        capture.name = "Stable native reading surface"
        capture.lifetime = .keepAlways
        add(capture)
        let word = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'immersion-word-' AND label == 'agua'")
        ).firstMatch
        XCTAssertTrue(word.waitForExistence(timeout: 5))
        word.tap()
        XCTAssertTrue(text.waitForExistence(timeout: 5))
        let language = app.buttons["conversation-language"]
        XCTAssertTrue(language.waitForExistence(timeout: 5))
        language.tap()
        XCTAssertTrue(app.buttons["language-choice-es"].waitForExistence(timeout: 3))
        XCTAssertFalse(app.staticTexts["Try a little Spanish"].exists)
    }
}

extension XCTestCase {
    /// Each UI case owns its orientation, including when a preceding case
    /// intentionally exercised landscape. XCTest teardown also runs on failure.
    @MainActor func launchPortraitApp(
        _ app: XCUIApplication,
        file: StaticString = #filePath, line: UInt = #line
    ) {
        let initial = XCUIDevice.shared.orientation
        addTeardownBlock { @MainActor in XCUIDevice.shared.orientation = initial }
        XCUIDevice.shared.orientation = .portrait
        app.launch()
        let portrait = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                app.frame.height > app.frame.width
            }, object: app)
        XCTAssertEqual(XCTWaiter.wait(for: [portrait], timeout: 5), .completed, file: file, line: line)
    }

    /// UIKit context-menu items may share image-derived identifiers. Resolve
    /// the unique visible label/frame, then deliver one real coordinate tap.
    @MainActor @discardableResult func tapNativeMenuButton(
        _ title: String, in app: XCUIApplication,
        excluding frameToExclude: CGRect? = nil, file: StaticString = #filePath, line: UInt = #line
    ) -> XCUIElement {
        let matches = app.buttons.matching(NSPredicate(format: "label == %@", title))
        var previousFrame: CGRect?
        let ready = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                let visible = matches.allElementsBoundByIndex.filter {
                    $0.isHittable && app.frame.contains($0.frame) && $0.frame != frameToExclude
                }
                guard visible.count == 1 else { return false }
                let frame = visible[0].frame
                defer { previousFrame = frame }
                return previousFrame == frame
            }, object: app)
        XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: 5), .completed, file: file, line: line)
        let visible = matches.allElementsBoundByIndex.filter {
            $0.isHittable && app.frame.contains($0.frame) && $0.frame != frameToExclude
        }
        guard visible.count == 1 else {
            XCTFail("The native menu choice must be uniquely visible", file: file, line: line)
            return matches.firstMatch
        }
        let choice = visible[0]
        XCTAssertTrue(choice.exists && choice.isHittable, file: file, line: line)
        // Freeze the measured point before event delivery. Several native
        // rows share an image identifier; an element-relative coordinate may
        // rebind to a different row when XCTest synthesizes the actual tap.
        let screenPoint = choice.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).screenPoint
        let origin = app.frame.origin
        let point = app.coordinate(withNormalizedOffset: .zero)
            .withOffset(CGVector(dx: screenPoint.x - origin.x, dy: screenPoint.y - origin.y))
        let witness = XCTAttachment(
            string: "native menu choice=\(title); frame=\(choice.frame); fixed_screen_point=\(screenPoint)")
        witness.name = "native-menu-choice-coordinate"
        witness.lifetime = .keepAlways
        add(witness)
        point.tap()
        return choice
    }
}
