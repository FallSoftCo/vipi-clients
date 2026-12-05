import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

extension FirstMonthRootTests {
    func checkSystemNotification(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
        let environment = ProcessInfo.processInfo.environment
        let run = try XCTUnwrap(environment["VIPI_NOTIFICATION_RUN"])
        let nonce = try XCTUnwrap(environment["VIPI_NOTIFICATION_NONCE"])
        XCTAssertEqual(run.count, 3)
        XCTAssertTrue(run.allSatisfy(\.isNumber))
        XCTAssertNotNil(UUID(uuidString: nonce))
        let directory = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("vipi-native-notification-" + run, isDirectory: true)
        XCTAssertFalse(FileManager.default.fileExists(atPath: directory.path))
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let owner: [String: Any] = ["run": run, "nonce": nonce]
        try JSONSerialization.data(withJSONObject: owner, options: .sortedKeys).write(
            to: directory.appendingPathComponent("owner.json"), options: .atomic)
        // Keep this small test-owned handshake as evidence, including if the
        // controller's single simulated push has an uncertain result.
        func capture(_ phase: String) {
            let png = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            png.name = "system-notification-" + phase
            png.lifetime = .keepAlways
            add(png)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "system-notification-" + phase + "-app-tree"
            tree.lifetime = .keepAlways
            add(tree)
        }
        let originals = try XCTUnwrap(evidence()["texts"] as? [String])
        app.navigationBars["Alex"].buttons.element(boundBy: 0).tap()
        app.buttons["Your profile and settings"].tap()
        let settings = app.navigationBars["Settings"]
        XCTAssertTrue(settings.waitForExistence(timeout: 10))
        let notifications = app.buttons["Notifications"]
        for _ in 0..<6 {
            if notifications.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(notifications.isHittable)
        notifications.tap()
        let enabled = app.buttons["Turn off Vipi notifications"]
        let previouslyEnabled = enabled.waitForExistence(timeout: 3)
        if !previouslyEnabled {
            let enable = app.buttons["Enable notifications"]
            XCTAssertTrue(enable.waitForExistence(timeout: 10))
            enable.tap()
            let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
            let allow = system.alerts.buttons["Allow"]
            if allow.waitForExistence(timeout: 5) { allow.tap() }
            XCTAssertTrue(
                enabled.waitForExistence(timeout: 10),
                "Actual OS permission must be granted; a denied setting cannot be treated as a notification pass")
        }
        // This is the owned QA bundle's real OS permission, not a production
        // account preference. Record the change; do not claim to reset TCC.
        try JSONSerialization.data(
            withJSONObject: [
                "previously_enabled": previouslyEnabled, "now_enabled": true, "scope": "owned QA Simulator app only"
            ], options: .sortedKeys
        )
        .write(to: directory.appendingPathComponent("permission.json"), options: .atomic)
        app.navigationBars["Notifications"].buttons.element(boundBy: 0).tap()
        XCTAssertTrue(settings.waitForExistence(timeout: 10))
        capture("settings-before-background")
        XCUIDevice.shared.press(.home)
        let backgrounded = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                app.state == .runningBackground || app.state == .runningBackgroundSuspended
            }, object: app)
        XCTAssertEqual(
            XCTWaiter.wait(for: [backgrounded], timeout: 10), .completed,
            "Wait for the native Home transition before requesting the single notification")
        try JSONSerialization.data(
            withJSONObject: ["run": run, "nonce": nonce, "stage": "app-background-from-settings"], options: .sortedKeys
        )
        .write(to: directory.appendingPathComponent("request.json"), options: .atomic)
        let system = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let title = "Vipi QA " + run
        let matches = system.descendants(matching: .any).matching(NSPredicate(format: "label CONTAINS %@", title))
        let presented = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in matches.allElementsBoundByIndex.contains { $0.isHittable } },
            object: system)
        XCTAssertEqual(
            XCTWaiter.wait(for: [presented], timeout: 20), .completed,
            "Wait for the real simulated APNs banner; never invoke the app delegate or navigation intent directly")
        let banner = try XCTUnwrap(
            matches.allElementsBoundByIndex.filter { $0.isHittable && $0.frame.width > 0 && $0.frame.height > 0 }
                .min { $0.frame.width * $0.frame.height < $1.frame.width * $1.frame.height })
        XCTAssertTrue(
            system.descendants(matching: .any).matching(
                NSPredicate(format: "label CONTAINS %@", "You have a new message.")
            ).firstMatch.exists,
            "The OS must resolve the shipped localized notification key")
        let before = XCTAttachment(screenshot: system.screenshot())
        before.name = "system-notification-native-banner"
        before.lifetime = .keepAlways
        add(before)
        let tree = XCTAttachment(string: system.debugDescription)
        tree.name = "system-notification-native-banner-tree"
        tree.lifetime = .keepAlways
        add(tree)
        banner.tap()
        XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 15))
        XCTAssertFalse(settings.exists)
        XCTAssertFalse(app.navigationBars["Notifications"].exists)
        XCTAssertEqual(
            evidence()["texts"] as? [String], originals,
            "A notification must navigate without resending or replacing the saved conversation")
        XCTAssertEqual(evidence()["unexpected"] as? Int, 0)
        capture("native-tap-returned-to-chats")
        app.staticTexts["Alex"].firstMatch.tap()
        XCTAssertTrue(
            app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.waitForExistence(
                timeout: 10))
        XCTAssertEqual(evidence()["texts"] as? [String], originals)
        capture("saved-conversation-reopened")
    }
    func checkBackupValidation(in app: XCUIApplication, largest: Bool, evidence: @escaping () -> [String: Any])
        throws
    {
        let baseline = evidence()["texts"] as? [String]
        app.navigationBars["Alex"].buttons.element(boundBy: 0).tap()
        app.buttons["Your profile and settings"].tap()
        let backup = app.buttons["Chat backup"]
        for _ in 0..<6 {
            if backup.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(backup.isHittable)
        backup.tap()
        let password = app.secureTextFields["history-password"],
            confirmation = app.secureTextFields["history-password-confirm"]
        let begin = app.buttons["history-begin"], passwordError = app.staticTexts["history-password-error"]
        let mismatch = app.staticTexts["history-password-confirm-error"]
        func reveal(_ element: XCUIElement, up: Bool) {
            let bar = app.navigationBars["Chat backup"]
            func viewport() -> CGRect {
                let keyboard = app.keyboards.firstMatch
                let bottom = keyboard.exists ? min(app.frame.maxY - 24, keyboard.frame.minY - 8) : app.frame.maxY - 24
                return CGRect(
                    x: app.frame.minX, y: bar.frame.maxY + 8, width: app.frame.width,
                    height: max(0, bottom - bar.frame.maxY - 8))
            }
            for _ in 0..<24 {
                let visible = viewport()
                XCTAssertGreaterThan(visible.height, 100)
                var towardBottom = up
                var distance = visible.height * 0.45
                if element.exists {
                    let frame = element.frame
                    if element.isHittable && visible.contains(frame) { break }
                    towardBottom = frame.midY > visible.midY
                    let overflow = towardBottom ? frame.maxY - visible.maxY : visible.minY - frame.minY
                    distance = min(distance, max(36, overflow + 16))
                }
                // Hittability can include a partly occluded row whose center
                // is under the navigation bar. Put the entire target between
                // the real bar and keyboard before tapping it.
                let direction: CGFloat = towardBottom ? 1 : -1
                let origin = app.coordinate(withNormalizedOffset: .zero)
                origin.withOffset(
                    CGVector(
                        dx: visible.midX - app.frame.minX, dy: visible.midY + direction * distance / 2 - app.frame.minY)
                )
                .press(
                    forDuration: 0.05,
                    thenDragTo: origin.withOffset(
                        CGVector(
                            dx: visible.midX - app.frame.minX,
                            dy: visible.midY - direction * distance / 2 - app.frame.minY)), withVelocity: .slow,
                    thenHoldForDuration: 0)
            }
            XCTAssertTrue(element.isHittable)
            XCTAssertTrue(
                viewport().contains(element.frame),
                "Backup controls must be fully visible above the keyboard and below the navigation bar")
        }
        func capture(_ phase: String) {
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = "backup-validation-" + phase
            image.lifetime = .keepAlways
            add(image)
            let hierarchy = XCTAttachment(string: app.debugDescription)
            hierarchy.name = "backup-validation-" + phase + "-hierarchy"
            hierarchy.lifetime = .keepAlways
            add(hierarchy)
        }
        func expectVisibleCorrection(field: XCUIElement, error: XCUIElement) {
            let visible = XCTNSPredicateExpectation(
                predicate: NSPredicate { _, _ in
                    guard field.exists, error.exists else { return false }
                    let bar = app.navigationBars["Chat backup"], keyboard = app.keyboards.firstMatch
                    let bottom =
                        keyboard.exists ? min(app.frame.maxY - 24, keyboard.frame.minY - 8) : app.frame.maxY - 24
                    let viewport = CGRect(
                        x: app.frame.minX, y: bar.frame.maxY + 4, width: app.frame.width,
                        height: max(0, bottom - bar.frame.maxY - 4))
                    return viewport.contains(field.frame) && viewport.contains(error.frame)
                }, object: app)
            XCTAssertEqual(
                XCTWaiter.wait(for: [visible], timeout: 5), .completed,
                "Submitting an invalid backup password must reveal its field and explanation without another user scroll"
            )
        }
        XCTAssertTrue(app.navigationBars["Chat backup"].waitForExistence(timeout: 10))
        capture("opened")
        // At accessibility sizes the explanation legitimately fills the first
        // viewport. Form creates its password row only after the user scrolls.
        reveal(password, up: true)
        XCTAssertFalse(passwordError.exists)
        XCTAssertFalse(mismatch.exists)
        reveal(begin, up: true)
        XCTAssertTrue(begin.isEnabled)
        begin.tap()
        XCTAssertTrue(passwordError.waitForExistence(timeout: 5))
        XCTAssertEqual(passwordError.label, "Use at least 12 characters.")
        expectVisibleCorrection(field: password, error: passwordError)
        capture("short-passphrase-explained")
        reveal(password, up: false)
        password.tap()
        password.typeText("Public QA passphrase 2026")
        XCTAssertFalse(passwordError.exists)
        XCTAssertFalse(mismatch.exists, "Correcting the password must not preemptively mark the untouched confirmation")
        reveal(confirmation, up: true)
        confirmation.tap()
        confirmation.typeText("Public QA passphrase 202")
        reveal(begin, up: true)
        XCTAssertTrue(begin.isEnabled)
        begin.tap()
        XCTAssertTrue(mismatch.waitForExistence(timeout: 5))
        XCTAssertEqual(mismatch.label, "The passwords don’t match.")
        expectVisibleCorrection(field: confirmation, error: mismatch)
        capture("mismatch-explained")
        reveal(confirmation, up: false)
        confirmation.tap()
        confirmation.typeText("6")
        XCTAssertFalse(mismatch.exists)
        reveal(begin, up: true)
        begin.tap()
        let save = app.buttons["Save"].firstMatch
        XCTAssertTrue(save.waitForExistence(timeout: 20))
        capture("actual-encrypted-export-native-picker")
        // Files can open inside the last-used folder, where its navigation bar
        // offers Back and Save instead of Cancel. Dismiss the native sheet from
        // that actual state, without saving or navigating through other folders.
        let pickerBar = app.navigationBars.containing(.button, identifier: "Save").firstMatch
        XCTAssertTrue(pickerBar.exists)
        let start = pickerBar.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5))
        let end = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.85))
        start.press(forDuration: 0.1, thenDragTo: end)
        XCTAssertTrue(save.waitForNonExistence(timeout: 10))
        XCTAssertTrue(begin.waitForExistence(timeout: 10))
        XCTAssertTrue(begin.isEnabled)
        XCTAssertFalse(
            app.staticTexts["history-notice"].exists, "Cancelling the picker must not claim the file was saved")
        capture("native-export-cancelled")
        if largest {
            let mode = app.buttons["history-backup-mode"].firstMatch
            reveal(mode, up: false)
            mode.tap()
            let restore = app.buttons["Restore backup"].firstMatch
            XCTAssertTrue(restore.waitForExistence(timeout: 5))
            restore.tap()
        } else {
            let restore = app.segmentedControls.buttons["Restore backup"].firstMatch
            reveal(restore, up: false)
            restore.tap()
        }
        let choose = app.buttons["history-choose-file"]
        XCTAssertTrue(choose.waitForExistence(timeout: 5))
        reveal(choose, up: true)
        XCTAssertFalse(passwordError.exists)
        XCTAssertFalse(mismatch.exists)
        capture("restore-file-choice")
        // At maximum text the action is a later virtualized Form row.
        // Reach it through the actual scroll view before checking its state.
        reveal(begin, up: true)
        XCTAssertFalse(begin.isEnabled, "A file is required before checking a backup")
        capture("restore-ready-to-choose-file")
        XCTAssertEqual(evidence()["texts"] as? [String], baseline)
        XCTAssertEqual(evidence()["unexpected"] as? Int, 0)
    }

    func checkDraftBoundary(in app: XCUIApplication, bot: Bool, evidence: @escaping () -> [String: Any]) throws {
        // Actual native edit-menu Paste into the production field. The existing
        // owned clipboard transaction is required; no text/provider injection.
        XCTAssertEqual(ProcessInfo.processInfo.environment["VIPI_COPY_CLIPBOARD_ISOLATED"], "true")
        // This fixture already replaced the isolated Simulator pasteboard
        // with its public sentinel. Reading it across app identities creates
        // a runner permission prompt unrelated to the user's Paste gesture.
        defer { UIPasteboard.general.string = "Vipi owned simulator Copy sentinel — no customer text" }
        let title = bot ? "vBot" : "Alex"
        let input = app.descendants(matching: .any).matching(identifier: bot ? "bot-message-input" : "message-input")
            .firstMatch
        let send = app.buttons[bot ? "bot-message-send" : "message-send"]
        let notice = app.staticTexts[bot ? "bot-message-length-notice" : "message-length-notice"]
        let baselineTexts = evidence()["texts"] as? [String]
        XCTAssertNotNil(baselineTexts)
        func wait(_ name: String, _ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: app)],
                    timeout: 20), .completed, name)
        }
        func selectedAll(_ count: Int) -> Bool {
            guard let geometry = evidence()["composition_geometry"] as? [String: Any],
                let windows = geometry["windows"] as? [[String: Any]]
            else { return false }
            return windows.contains { window in
                (window["first_responders"] as? [[String: Any]] ?? []).contains {
                    $0["class"] as? String == "DraftTextView" && $0["selection_start"] as? Int == 0
                        && $0["selection_end"] as? Int == count
                }
            }
        }
        func nativeMenuItem(_ title: String) -> XCUIElement {
            let item = app.menuItems[title].firstMatch
            let expanded = app.collectionViews.containing(.button, identifier: title).firstMatch
            func expandedAction() -> XCUIElement? {
                guard expanded.exists else { return nil }
                let button = expanded.buttons[title].firstMatch
                for _ in 0..<4 {
                    if button.isHittable { return button }
                    // At accessibility sizes, More expands the horizontal edit
                    // menu into a clipped, scrolling collection of Buttons.
                    // Swipe inside its actually reachable rows, not the
                    // collection's oversized accessibility frame or the editor.
                    let visible = expanded.buttons.allElementsBoundByIndex.filter { $0.isHittable }
                    let frame = visible.reduce(CGRect.null) { $0.union($1.frame) }
                    guard !frame.isNull, frame.height > 40 else { break }
                    let origin = app.coordinate(withNormalizedOffset: .zero)
                    origin.withOffset(CGVector(dx: frame.midX, dy: frame.maxY - 12)).press(
                        forDuration: 0.1,
                        thenDragTo: origin.withOffset(CGVector(dx: frame.midX, dy: frame.minY + 12)))
                }
                return button.isHittable ? button : nil
            }
            if let button = expandedAction() { return button }
            XCTAssertTrue(app.menuItems.firstMatch.waitForExistence(timeout: 5))
            func arrow(_ label: String) -> XCUIElement? {
                let visible = app.menuItems.allElementsBoundByIndex.filter { $0.isHittable }
                let row = visible.reduce(CGRect.null) { $0.union($1.frame) }
                return app.buttons.matching(NSPredicate(format: "label == %@", label)).allElementsBoundByIndex.first {
                    $0.isHittable && !$0.frame.intersection(row.insetBy(dx: -200, dy: -12)).isNull
                }
            }
            // At maximum Dynamic Type the real edit menu fits one item per
            // page. Use its native arrows; do not assume Select All is on page 1.
            for _ in 0..<8 {
                if let button = expandedAction() { return button }
                if item.exists && item.isHittable { return item }
                guard let back = arrow("Back") else { break }
                back.tap()
            }
            for _ in 0..<8 {
                if let button = expandedAction() { return button }
                if item.exists && item.isHittable { return item }
                guard let forward = arrow("Forward") else { break }
                forward.tap()
            }
            if let button = expandedAction() { return button }
            XCTAssertTrue(item.exists && item.isHittable, "Native edit-menu action remains reachable: " + title)
            return item
        }
        func paste(_ text: String) {
            UIPasteboard.general.string = text
            input.tap()
            input.press(forDuration: 1.1)
            let current = input.value as? String ?? ""
            if !current.isEmpty && current != "Message" && current != "Message vBot" {
                if !selectedAll(current.utf16.count) { nativeMenuItem("Select All").tap() }
                wait("Actual native selection covers the entire draft before replacement") {
                    selectedAll(current.utf16.count)
                }
            }
            nativeMenuItem("Paste").tap()
        }
        func retain(_ phase: String) throws {
            if phase == "over-send-limit" {
                func rect(_ value: Any?) -> CGRect? {
                    guard let fields = value as? [String: Any], let x = fields["x"] as? Double,
                        let y = fields["y"] as? Double, let width = fields["width"] as? Double,
                        let height = fields["height"] as? Double
                    else { return nil }
                    return CGRect(x: x, y: y, width: width, height: height)
                }
                wait("Pasted draft keeps the actual native insertion caret inside its editor") {
                    guard let geometry = evidence()["composition_geometry"] as? [String: Any],
                        let windows = geometry["windows"] as? [[String: Any]]
                    else { return false }
                    return windows.contains { window in
                        (window["first_responders"] as? [[String: Any]] ?? []).contains { editor in
                            guard editor["class"] as? String == "DraftTextView", let frame = rect(editor["frame"]),
                                let caret = rect(editor["caret"]), caret.height > 0,
                                editor["selection_end"] as? Int == (input.value as? String ?? "").utf16.count
                            else { return false }
                            return frame.insetBy(dx: -1, dy: -1).contains(caret)
                        }
                    }
                }
            }
            let warning = notice.frame, keyboard = self.visibleKeyboardFrame(in: app)
            XCTAssertTrue(notice.exists && notice.isHittable)
            XCTAssertTrue(app.frame.contains(warning))
            XCTAssertGreaterThanOrEqual(warning.minY, app.navigationBars.firstMatch.frame.maxY)
            if !keyboard.isNull && !keyboard.isEmpty { XCTAssertLessThanOrEqual(warning.maxY, keyboard.minY) }
            let json = XCTAttachment(
                data: try JSONSerialization.data(
                    withJSONObject: [
                        "phase": phase, "warning": NSCoder.string(for: warning),
                        "input": NSCoder.string(for: input.frame), "send": NSCoder.string(for: send.frame),
                        "visible_keyboard": NSCoder.string(for: keyboard), "send_enabled": send.isEnabled,
                        "native_editor": evidence()["composition_geometry"] ?? [:]
                    ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
            json.name = "draft-boundary-" + phase
            json.lifetime = .keepAlways
            add(json)
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = "draft-boundary-" + phase
            image.lifetime = .keepAlways
            add(image)
        }
        let pasted = String(repeating: "界", count: bot ? 2_731 : 10_923)
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        paste(pasted)
        wait("Oversized paste stays editable and explains disabled Send") {
            input.value as? String == pasted && notice.exists && !send.isEnabled
        }
        try retain("over-send-limit")
        app.navigationBars[title].buttons.element(boundBy: 0).tap()
        app.staticTexts[title].firstMatch.tap()
        wait("Oversized encrypted draft reopens unchanged") {
            input.value as? String == pasted && notice.exists && !send.isEnabled
        }
        paste(String(repeating: "a", count: 128 * 1024 + 1))
        wait("Edit beyond bounded storage preserves previous draft visibly") {
            input.value as? String == pasted
                && notice.label == "That text is too long. Your previous draft is still here."
        }
        try retain("over-editing-limit-previous-draft-retained")
        paste("Shortened café ☕")
        wait("Shortening clears the warning and enables Send") {
            input.value as? String == "Shortened café ☕" && !notice.exists && send.isEnabled
        }
        app.navigationBars[title].buttons.element(boundBy: 0).tap()
        app.staticTexts[title].firstMatch.tap()
        wait("Shortened draft also survives reopening") {
            input.value as? String == "Shortened café ☕" && send.isEnabled
        }
        XCTAssertEqual(
            evidence()["texts"] as? [String], baselineTexts, "Editing must not create or send a chat message")
        XCTAssertEqual(evidence()["unexpected"] as? Int, 0)
        XCTAssertEqual(evidence()["purchase_ready"] as? Bool, false)
    }
}
