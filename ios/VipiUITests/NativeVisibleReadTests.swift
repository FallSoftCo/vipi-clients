import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

@MainActor final class NativeVisibleReadTests: XCTestCase {
    func testActualVisibleReplyBecomesReadWhileNewUpthreadReplyRemainsUnread() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Explicit fresh local read setup required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-real-visible-read-qa", "-vipi-appearance-light"]
        launchPortraitApp(app)
        addTeardownBlock { @MainActor in
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "real-visible-read-before-cleanup"
            shot.lifetime = .keepAlways
            self.add(shot)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "real-visible-read-tree"
            tree.lifetime = .keepAlways
            self.add(tree)
            app.terminate()
            app.launchArguments = ["-vipi-real-visible-read-qa", "-vipi-real-visible-read-cleanup"]
            app.launch()
            XCTAssertTrue(app.staticTexts["native-read-cleaned"].waitForExistence(timeout: 10))
            app.terminate()
        }
        func proof() -> [String: Any] {
            let prefix = "native-read-proof|",
                element = app.descendants(matching: .any).matching(
                    NSPredicate(format: "identifier BEGINSWITH %@", prefix)
                ).firstMatch
            guard element.exists, let bytes = String(element.identifier.dropFirst(prefix.count)).data(using: .utf8)
            else { return [:] }
            return (try? JSONSerialization.jsonObject(with: bytes) as? [String: Any]) ?? [:]
        }
        func wait(_ name: String, _ body: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in body() }, object: nil)],
                    timeout: 20), .completed, name)
        }
        func capture(_ name: String) {
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = name
            image.lifetime = .keepAlways
            add(image)
            let item = XCTAttachment(
                data: (try? JSONSerialization.data(withJSONObject: proof(), options: .sortedKeys)) ?? Data(),
                uniformTypeIdentifier: "public.json")
            item.name = name + "-proof"
            item.lifetime = .keepAlways
            add(item)
        }
        func confirmBackend(_ reason: String, _ predicate: @escaping () -> Bool) {
            // Each check is a real independent peer HTTP query. Bound the QA
            // oracle across the production receipt worker's asynchronous flush.
            for _ in 0..<8 {
                app.buttons["native-read-probe"].tap()
                let check = XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: nil)
                if XCTWaiter.wait(for: [check], timeout: 1) == .completed { return }
            }
            XCTFail(reason)
        }
        wait("Fresh independently authenticated peers are ready") { proof()["phase"] as? String == "ready" }
        XCTAssertEqual(proof()["error"] as? String, "")
        XCTAssertEqual(proof()["read"] as? [String], [])
        XCTAssertEqual((proof()["outgoing"] as? [String])?.count, 1)
        capture("real-read-inbox-does-not-imply-remote-view")
        let thread = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS 'Reachable Local Peer'")
        ).firstMatch
        XCTAssertTrue(thread.waitForExistence(timeout: 10))
        thread.tap()
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        let firstID = try XCTUnwrap((proof()["outgoing"] as? [String])?.first)
        let first = app.descendants(matching: .any).matching(identifier: "message-meta-" + firstID.uppercased())
            .firstMatch
        XCTAssertTrue(first.waitForExistence(timeout: 15))
        XCTAssertTrue(first.isHittable)
        confirmBackend("Actually visible incoming reply advances normal backend read state") {
            (proof()["read"] as? [String])?.count == 1
        }
        capture("real-read-actual-visible-reply-acknowledged")
        app.buttons["native-read-backlog"].tap()
        wait("Backlog arrived through real Signal and backend") { (proof()["outgoing"] as? [String])?.count == 25 }
        input.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 8))
        let bar = app.navigationBars.firstMatch, origin = app.coordinate(withNormalizedOffset: .zero)
        let top = bar.frame.maxY + 30, bottom = input.frame.minY - 30
        XCTAssertGreaterThan(bottom - top, 100)
        origin.withOffset(CGVector(dx: app.frame.midX, dy: top)).press(
            forDuration: 0.05, thenDragTo: origin.withOffset(CGVector(dx: app.frame.midX, dy: bottom)),
            withVelocity: .slow, thenHoldForDuration: 0)
        let jump = app.buttons["conversation-latest"]
        XCTAssertTrue(jump.waitForExistence(timeout: 8))
        app.buttons["native-read-new"].tap()
        wait("Fresh reply has actually arrived while reading upthread") {
            !(proof()["hidden_id"] as? String ?? "").isEmpty
        }
        XCTAssertTrue(jump.exists, "Receiving cannot steal the reader's position")
        let hidden = try XCTUnwrap(proof()["hidden_id"] as? String)
        app.buttons["native-read-probe"].tap()
        wait("Normal backend check contains the new encrypted reply") {
            (proof()["outgoing"] as? [String])?.contains(hidden) == true
        }
        XCTAssertFalse(
            (proof()["read"] as? [String] ?? []).contains(hidden), "The clipped new reply must remain unread")
        capture("real-read-clipped-upthread-reply-remains-unread-with-keyboard")
        jump.tap()
        let latest = app.descendants(matching: .any).matching(identifier: "message-meta-" + hidden.uppercased())
            .firstMatch
        XCTAssertTrue(latest.waitForExistence(timeout: 8))
        XCTAssertTrue(latest.isHittable)
        confirmBackend("Deliberate jump exposes reply and advances actual backend state") {
            (proof()["read"] as? [String])?.contains(hidden) == true
        }
        capture("real-read-deliberate-jump-advances-same-reply")
    }
}
