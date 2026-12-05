import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

extension FirstMonthRootTests {
    func testFullPracticeTranslationRetryGesturesAndEncryptedReopenAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true)
    }
    func testLargestFullPracticeTranslationErrorAndReadyRowsKeepViewportGutters() throws {
        try checkJourney(largest: true, reading: "en-zh", fullTranslation: true)
    }
    func testFullMessageSettingsInviteAtStandardType() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, settingsInvite: true)
    }
    func testFullMessageSettingsInviteAtNight() throws {
        try checkJourney(largest: false, reading: "en-zh", dark: true, fullTranslation: true, settingsInvite: true)
    }
    func testFullMessageSettingsInviteAtLargestType() throws {
        try checkJourney(largest: true, reading: "en-zh", fullTranslation: true, settingsInvite: true)
    }
    func testSecurityNumberVerificationPersistsAndCanBeClearedAtActualRootDark() throws {
        try checkJourney(largest: false, reading: "en-zh", dark: true, fullTranslation: true, securityReview: true)
    }
    func testLargestSecurityNumberVerificationPersistsAndCanBeClearedAtActualRoot() throws {
        try checkJourney(largest: true, reading: "en-zh", fullTranslation: true, securityReview: true)
    }
    /// Navigate production screens from a real enrolled root. Only the service
    /// account and first-month clock are controlled. No store transaction is
    /// created; this qualifies access/copy/navigation, not store checkout.
    func checkSecurityNumber(
        in app: XCUIApplication, arguments: [String], evidence: @escaping () -> [String: Any]
    ) throws {
        let baseline = try XCTUnwrap(evidence()["texts"] as? [String])
        func capture(_ phase: String) {
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = "security-" + phase
            image.lifetime = .keepAlways
            add(image)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "security-" + phase + "-tree"
            tree.lifetime = .keepAlways
            add(tree)
            XCTAssertEqual(evidence()["unexpected"] as? Int, 0)
            XCTAssertEqual(evidence()["texts"] as? [String], baseline)
        }
        func reveal(_ element: XCUIElement) {
            let scroll = app.scrollViews["security-content"], bar = app.navigationBars["Security number"]
            XCTAssertTrue(scroll.waitForExistence(timeout: 10))
            for _ in 0..<24 {
                guard element.exists else {
                    scroll.swipeUp()
                    continue
                }
                let frame = element.frame
                if element.isHittable && frame.minY >= bar.frame.maxY + 4 && frame.maxY <= app.frame.maxY - 24 { break }
                if frame.minY < bar.frame.maxY + 4 { scroll.swipeDown() } else { scroll.swipeUp() }
            }
            XCTAssertTrue(element.isHittable)
            XCTAssertGreaterThanOrEqual(element.frame.minY, bar.frame.maxY)
            XCTAssertLessThanOrEqual(element.frame.maxY, app.frame.maxY - 24)
            XCTAssertGreaterThanOrEqual(element.frame.height, 44, "Security actions need a full native touch target")
            XCTAssertGreaterThanOrEqual(element.frame.width, 44)
        }
        func open() {
            app.buttons["conversation-options"].tap()
            let action = app.buttons["Verify encryption"]
            XCTAssertTrue(action.waitForExistence(timeout: 10))
            XCTAssertTrue(app.frame.contains(action.frame))
            // At maximum text, XCUITest's menu hit-point resolver can return
            // (-1,-1) for a fully rendered row. Use the actual row's physical
            // center once, then require the resulting native screen. This
            // invokes neither the SwiftUI action nor the navigation model.
            action.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
            XCTAssertTrue(app.navigationBars["Security number"].waitForExistence(timeout: 10))
        }
        open()
        let number = app.staticTexts["security-number"]
        XCTAssertTrue(number.waitForExistence(timeout: 10))
        let spoken = try XCTUnwrap(number.value as? String)
        let digits = spoken.filter(\.isNumber)
        XCTAssertEqual(digits.count, 60, "All twelve five-digit groups must be available to the screen reader")
        XCTAssertEqual(spoken, digits.map(String.init).joined(separator: ", "))
        capture("unverified-number")
        let verify = app.buttons["identity-verify"]
        reveal(verify)
        capture("comparison-action-readable")
        verify.tap()
        let clear = app.buttons["identity-clear"]
        XCTAssertTrue(clear.waitForExistence(timeout: 10))
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "identity-verified").firstMatch.exists)
        capture("verified")
        app.navigationBars["Security number"].buttons["Done"].tap()
        app.terminate()
        app.launchArguments = arguments
        app.launch()
        XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 20))
        app.staticTexts["Alex"].firstMatch.tap()
        open()
        XCTAssertTrue(number.waitForExistence(timeout: 10))
        XCTAssertEqual(number.value as? String, spoken)
        reveal(clear)
        capture("verified-after-relaunch")
        clear.tap()
        XCTAssertTrue(verify.waitForExistence(timeout: 10))
        capture("verification-cleared")
        app.navigationBars["Security number"].buttons["Done"].tap()
        open()
        XCTAssertTrue(number.waitForExistence(timeout: 10))
        XCTAssertEqual(number.value as? String, spoken)
        reveal(verify)
        XCTAssertFalse(clear.exists)
        capture("unverified-reopened")
        app.navigationBars["Security number"].buttons["Done"].tap()
    }

    func checkCardlessPlans(
        in app: XCUIApplication, arguments: [String], evidence: @escaping () -> [String: Any]
    ) throws {
        func wait(_ reason: String, _ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: app)],
                    timeout: 20), .completed, reason)
        }
        func capture(_ phase: String) throws {
            let proof = evidence()
            XCTAssertEqual(proof["unexpected"] as? Int, 0)
            XCTAssertEqual(proof["purchase_ready"] as? Bool, false)
            XCTAssertEqual(proof["bot_active"] as? Bool, false)
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = "plans-" + phase
            png.lifetime = .keepAlways
            add(png)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "plans-" + phase + "-tree"
            tree.lifetime = .keepAlways
            add(tree)
            let data = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: proof, options: .sortedKeys),
                uniformTypeIdentifier: "public.json")
            data.name = "plans-" + phase + "-state"
            data.lifetime = .keepAlways
            add(data)
        }
        func reveal(_ element: XCUIElement, scroll: XCUIElement, bar: XCUIElement) {
            XCTAssertTrue(scroll.waitForExistence(timeout: 10))
            for _ in 0..<24 {
                // Form/List virtualizes rows outside the viewport, especially
                // at maximum text size. Locate them through actual scrolling.
                guard element.exists else {
                    scroll.swipeUp()
                    continue
                }
                let top = max(scroll.frame.minY, bar.frame.maxY) + 8
                let bottom = min(scroll.frame.maxY, app.frame.maxY) - 24
                let frame = element.frame
                if element.isHittable && frame.midY >= top && frame.midY <= bottom { break }
                if frame.midY < top { scroll.swipeDown() } else { scroll.swipeUp() }
            }
            XCTAssertTrue(element.isHittable)
            XCTAssertGreaterThanOrEqual(element.frame.minX, app.frame.minX)
            XCTAssertLessThanOrEqual(element.frame.maxX, app.frame.maxX)
            XCTAssertGreaterThanOrEqual(element.frame.midY, bar.frame.maxY)
            XCTAssertLessThanOrEqual(element.frame.midY, app.frame.maxY - 24)
        }
        func openPlans() {
            app.buttons["Your profile and settings"].tap()
            let settings = app.navigationBars["Settings"], form = app.collectionViews.firstMatch
            XCTAssertTrue(settings.waitForExistence(timeout: 10))
            let row = app.buttons["Subscriptions"]
            reveal(row, scroll: form, bar: settings)
            row.tap()
            XCTAssertTrue(app.navigationBars["Subscriptions"].waitForExistence(timeout: 10))
        }
        func openPlan(_ name: String, _ status: String) {
            let row = app.buttons.matching(
                NSPredicate(format: "label BEGINSWITH %@ AND label CONTAINS %@", name, status)
            ).firstMatch
            XCTAssertTrue(row.waitForExistence(timeout: 15))
            reveal(row, scroll: app.collectionViews.firstMatch, bar: app.navigationBars["Subscriptions"])
            row.tap()
            XCTAssertTrue(app.navigationBars[name].waitForExistence(timeout: 10))
        }
        func read(_ text: String, plan: String, phase: String) throws {
            // XCUI's identifier shorthand rejects strings over 128 characters.
            // Match the exact complete rendered label without truncating it.
            let label = app.staticTexts.matching(NSPredicate(format: "label == %@", text)).firstMatch
            reveal(label, scroll: app.scrollViews.firstMatch, bar: app.navigationBars[plan])
            try capture(phase)
        }
        func closePlans() {
            app.navigationBars["Subscriptions"].buttons["Settings"].tap()
            app.navigationBars["Settings"].buttons["BackButton"].tap()
            XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 10))
        }
        app.navigationBars["Alex"].buttons["BackButton"].tap()
        openPlans()
        try capture("free-access-summary")
        openPlan("Vipi", "Free access")
        try read("Your free Vipi access is active", plan: "Vipi", phase: "free-active")
        try read(
            "No payment method or subscription is required for this free period.", plan: "Vipi",
            phase: "free-without-payment")
        try read(
            "When the free period ends, you can choose whether to subscribe. You won’t be charged automatically.",
            plan: "Vipi", phase: "free-no-automatic-charge")
        XCTAssertFalse(
            app.buttons["subscription-purchase-vipi.base.annual"].exists,
            "Active cardless access must not demand enrollment")
        XCTAssertEqual(evidence()["base_active"] as? Bool, true)
        app.navigationBars["Vipi"].buttons["Subscriptions"].tap()
        XCTAssertFalse(app.buttons["subscription-purchase-vipi.botmini.annual"].exists)
        XCTAssertFalse(app.staticTexts["Bot mini"].exists, "New Bot mini purchases are retired")
        closePlans()
        app.staticTexts["Alex"].firstMatch.tap()
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        input.tap()
        let queued = "Keep this after my free month ends.", draft = "My next unsent draft."
        input.typeText(queued)
        XCTAssertEqual(input.value as? String, queued)
        app.buttons["message-send"].tap()
        wait("Service refusal retains the original encrypted outgoing entry") {
            (evidence()["expired_posts"] as? Int ?? 0) > 0 && (evidence()["expired_ids"] as? [String])?.count == 1
        }
        let queuedID = try XCTUnwrap((evidence()["expired_ids"] as? [String])?.first)
        XCTAssertEqual(input.value as? String, "")
        input.typeText(draft)
        wait("Next draft is durable before relaunch") { evidence()["draft"] as? String == draft }
        app.terminate()
        app.launchArguments = arguments
        app.launch()
        XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 20))
        wait("Expired access still receives a peer reply without a second enrollment") {
            evidence()["base_active"] as? Bool == false && evidence()["receipts"] as? Int == 2
                && evidence()["registrations"] as? Int == 1 && evidence()["draft"] as? String == draft
                && (evidence()["texts"] as? [String])?.contains("You can still read my reply.") == true
        }
        openPlans()
        openPlan("Vipi", "See plan")
        try read(
            "Your free Vipi access has ended. Subscribe to continue chatting.", plan: "Vipi", phase: "expired-access")
        try read(
            "You can read, back up and restore your saved history even after a subscription ends.", plan: "Vipi",
            phase: "expired-history-remains")
        let purchase = app.buttons["subscription-purchase-vipi.base.annual"]
        if purchase.exists { XCTAssertFalse(purchase.isEnabled) }
        app.navigationBars["Vipi"].buttons["Subscriptions"].tap()
        closePlans()
        app.staticTexts["Alex"].firstMatch.tap()
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        XCTAssertEqual(input.value as? String, draft)
        XCTAssertEqual(
            evidence()["expired_ids"] as? [String], [queuedID],
            "No new outgoing identity or duplicate send after reviewing plans")
        let ids = try XCTUnwrap(evidence()["ids"] as? [String]),
            states = try XCTUnwrap(evidence()["states"] as? [String])
        let index = try XCTUnwrap(ids.firstIndex(of: queuedID))
        XCTAssertEqual(states[index], "queued")
        XCTAssertEqual((evidence()["texts"] as? [String])?.filter { $0 == queued }.count, 1)
        try capture("expired-return-preserves-chat-and-draft")
    }

    func checkFullPracticeTranslation(
        in app: XCUIApplication, arguments: [String], largest: Bool, evidence: @escaping () -> [String: Any]
    ) throws {
        func capture(_ name: String) {
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = name
            png.lifetime = .keepAlways
            add(png)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = name + "-tree"
            tree.lifetime = .keepAlways
            add(tree)
        }
        func wait(_ reason: String, _ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: app)],
                    timeout: 20), .completed, reason)
        }
        func paragraph(_ text: String) -> XCUIElement {
            app.descendants(matching: .any).matching(
                NSPredicate(format: "identifier == 'immersionText' AND label == %@", text)
            ).firstMatch
        }
        XCTAssertEqual(
            evidence()["controlled_sdk_translation"] as? Bool, true,
            "Simulator responses must stay explicitly controlled, never claimed as real models")
        let retry = app.buttons["message-translation-retry"].firstMatch
        XCTAssertTrue(retry.waitForExistence(timeout: 15))
        XCTAssertEqual(evidence()["controlled_translation_failures"] as? Int, 1)
        func assertGutters(_ elements: [XCUIElement], phase: String) {
            XCTAssertFalse(elements.isEmpty, phase)
            var observations: [[String: Any]] = []
            for sample in 0..<3 {
                observations.append([
                    "sample": sample, "uptime": ProcessInfo.processInfo.systemUptime,
                    "elements": elements.map {
                        [
                            "label": $0.label, "x": $0.frame.minX, "y": $0.frame.minY, "width": $0.frame.width,
                            "height": $0.frame.height
                        ]
                    },
                    "native_geometry": evidence()["full_message_geometry"] ?? []
                ])
                if sample < 2 { Thread.sleep(forTimeInterval: 0.04) }
            }
            let data = try? JSONSerialization.data(withJSONObject: observations, options: [.sortedKeys])
            let receipt = XCTAttachment(data: data ?? Data(), uniformTypeIdentifier: "public.json")
            receipt.name = "full-message-gutter-layout-frames-" + phase
            receipt.lifetime = .keepAlways
            add(receipt)
            capture("full-message-gutter-observed-state")
            for item in elements {
                XCTAssertGreaterThan(item.frame.width, 0, phase)
                XCTAssertGreaterThanOrEqual(item.frame.minX, app.frame.minX + 33 - 1, phase)
                XCTAssertLessThanOrEqual(item.frame.maxX, app.frame.maxX - 33 + 1, phase)
            }
        }
        let pendingOriginal = app.staticTexts["Can we have coffee together after work tomorrow?"].firstMatch
        XCTAssertTrue(pendingOriginal.exists)
        assertGutters(
            [pendingOriginal]
                + app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex,
            phase:
                "Pending/error labels must not widen the timeline or remove the other row’s18ptgutter+15ptbodypadding")
        capture("full-message-translation-error-before-retry")
        let timeline = app.scrollViews["conversation-timeline"]
        if largest && !visibleKeyboardFrame(in: app).isEmpty {
            try dismissKeyboardByNativeDrag(in: app, phase: "largest-before-translation-retry")
            wait("The actual keyboard dismisses before finding the largest-type Retry control") {
                self.visibleKeyboardFrame(in: app).isEmpty
            }
        }
        func retryViewport() -> CGRect {
            let geometry = evidence()["full_message_composer_geometry"] as? [String: Any]
            guard let frame = geometry?["frame"] as? [String: Double], let composerTop = frame["y"] else {
                return .null
            }
            let hint = app.staticTexts["chat-gesture-hint"]
            let top = max(
                max(timeline.frame.minY, app.navigationBars["Alex"].frame.maxY),
                hint.exists ? hint.frame.maxY : 0)
            return CGRect(
                x: timeline.frame.minX, y: top, width: timeline.frame.width, height: max(0, CGFloat(composerTop) - top))
        }
        for _ in 0..<8 {
            let viewport = retryViewport(), frame = retry.frame
            XCTAssertFalse(
                viewport.isNull || viewport.isEmpty, "Use the measured chat viewport, excluding composer and keyboard")
            if retry.isHittable && viewport.contains(frame) { break }
            let origin = app.coordinate(withNormalizedOffset: .zero)
            let fromY =
                frame.minY < viewport.minY
                ? viewport.minY + viewport.height * 0.2 : viewport.minY + viewport.height * 0.8
            let toY =
                frame.minY < viewport.minY
                ? viewport.minY + viewport.height * 0.8 : viewport.minY + viewport.height * 0.2
            origin.withOffset(CGVector(dx: viewport.midX - app.frame.minX, dy: fromY - app.frame.minY))
                .press(
                    forDuration: 0.05,
                    thenDragTo: origin.withOffset(
                        CGVector(dx: viewport.midX - app.frame.minX, dy: toY - app.frame.minY)), withVelocity: .slow,
                    thenHoldForDuration: 0)
        }
        XCTAssertTrue(retry.isHittable)
        XCTAssertTrue(
            retryViewport().contains(retry.frame),
            "Retry must be fully visible; XCTest hittability alone can include an obscured button")
        capture("full-message-translation-retry-visible-target")
        retry.tap()
        wait("Both actual Signal messages become completed full-text practice faces") {
            let rows = app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex
            return rows.filter { $0.label.range(of: "[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ]", options: .regularExpression) != nil }
                .count >= 2
        }
        let readings = app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex
        XCTAssertGreaterThanOrEqual(readings.count, 2)
        assertGutters(readings, phase: "Completed reading rows retain the same viewport gutters")
        if largest {
            capture("full-message-largest-reading-gutters")
            return
        }
        let visible = readings.filter { $0.isHittable }
        XCTAssertGreaterThanOrEqual(visible.count, 2)
        let before = visible.map { ($0.label, $0.frame) }
        capture("full-message-marked-reading-first")
        wait("Retry completes actual practice-language native audio") {
            (evidence()["speech_played"] as? Int ?? 0) >= 1
        }
        let audioBeforeGestures = evidence()["speech_played"] as? Int ?? 0
        // Native double tap changes the shared face, without a manual audio tap.
        visible[0].doubleTap()
        let native = "明天下班后我们能一起喝咖啡吗？", reply = "你的私人消息已送达。"
        wait("Double tap changes every visible message to practice native script") {
            paragraph(native).exists && paragraph(reply).exists
        }
        capture("full-message-native-script-global")
        XCTAssertEqual(
            evidence()["speech_played"] as? Int, audioBeforeGestures, "Double tap must not also trigger audio")
        let nativeFrames = [paragraph(native).frame, paragraph(reply).frame]
        let replyReading = try XCTUnwrap(
            before.first {
                abs($0.1.minY - paragraph(reply).frame.minY) < 1 && abs($0.1.height - paragraph(reply).frame.height) < 1
            }?.0)
        for frame in nativeFrames {
            XCTAssertTrue(
                before.contains { abs($0.1.minY - frame.minY) < 1 && abs($0.1.height - frame.height) < 1 },
                "Changing script keeps each reserved row rectangle")
        }
        paragraph(native).press(forDuration: 1.2)
        wait("Release restores practice script") { paragraph(native).exists && paragraph(reply).exists }
        XCTAssertEqual(evidence()["speech_played"] as? Int, audioBeforeGestures, "Hold is meaning reveal only")
        let faces = evidence()["controlled_native_faces"] as? [[String: Any]] ?? []
        let expectedOriginals = ["Can we have coffee together after work tomorrow?", "Your private message arrived."]
            .map {
                SHA256.hash(data: Data($0.utf8)).map { String(format: "%02x", $0) }.joined()
            }
        for digest in expectedOriginals {
            XCTAssertTrue(
                faces.contains {
                    $0["showing_meaning"] as? Bool == true && $0["original_sha256"] as? String == digest
                        && $0["displayed_sha256"] as? String == digest
                },
                "The actual native text buffer of every visible row must show its native meaning during the physical hold"
            )
        }
        capture("full-message-hold-released-script-restored")
        paragraph(reply).tap()
        wait("Single tap plays the full practice reply through actual native speech") {
            (evidence()["speech_played"] as? Int ?? 0) > audioBeforeGestures
        }
        let audioInput = try XCTUnwrap(evidence()["speech_last_input"] as? [String: Any])
        let utterances = try XCTUnwrap(audioInput["inputs"] as? [[String: Any]])
        XCTAssertEqual(utterances.count, 1)
        XCTAssertEqual(utterances.first?["language"] as? String, "zh")
        XCTAssertEqual(
            utterances.first?["sha256"] as? String,
            SHA256.hash(data: Data(reply.utf8)).map { String(format: "%02x", $0) }.joined())
        let output = try XCTUnwrap(evidence()["speech_last_output"] as? [String: Any])
        XCTAssertEqual(output["callback"] as? String, "dataPlayedBack")
        XCTAssertTrue((output["node_sample_time"] as? Int64 ?? 0) > 0)
        XCTAssertEqual(output["engine_running"] as? Bool, true)
        // Existing touch report picker must lead to real explicit review; cancel sends nothing.
        app.buttons["conversation-options"].tap()
        app.buttons["report-message-picker"].tap()
        let choice = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'report-message-choice-'"))
            .firstMatch
        XCTAssertTrue(choice.waitForExistence(timeout: 10))
        XCTAssertTrue(choice.label.contains("Your private message arrived."))
        choice.tap()
        XCTAssertTrue(app.navigationBars["Report message"].waitForExistence(timeout: 10))
        app.buttons["Cancel"].tap()
        XCTAssertEqual(evidence()["unexpected"] as? Int, 0)
        // Copy/restore never replaces the saved authored text with derivative model text.
        XCTAssertTrue(
            (evidence()["texts"] as? [String])?.contains("Can we have coffee together after work tomorrow?") == true)
        let calls = (evidence()["controlled_translation_inputs"] as? [String] ?? []).count
        app.navigationBars["Alex"].buttons["BackButton"].tap()
        let preview = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS %@", replyReading)
        ).firstMatch
        wait("Actual Home list reuses the full cached practice reading") { preview.exists && preview.isHittable }
        XCTAssertFalse(
            preview.label.contains("Your private message arrived."), "Home must not silently show the authored original"
        )
        XCTAssertEqual(
            (evidence()["controlled_translation_inputs"] as? [String] ?? []).count, calls,
            "Visible Home demand must reuse the account cache")
        capture("home-preview-complete-practice-reading")
        app.staticTexts["Alex"].firstMatch.tap()
        wait("Reopened chat reuses complete practice translation") {
            paragraph(native).exists && paragraph(reply).exists
        }
        XCTAssertEqual((evidence()["controlled_translation_inputs"] as? [String] ?? []).count, calls)
        capture("full-message-navigation-cache-reuse")
        app.terminate()
        app.launchArguments = arguments
        app.launch()
        XCTAssertTrue(app.images["inbox-wordmark"].waitForExistence(timeout: 20))
        wait("Fresh Home reloads the encrypted complete practice preview") { preview.exists && preview.isHittable }
        XCTAssertEqual((evidence()["controlled_translation_inputs"] as? [String] ?? []).count, calls)
        capture("home-preview-encrypted-cache-reload")
        app.staticTexts["Alex"].firstMatch.tap()
        // Script presentation is ephemeral; relaunched session starts in marked reading.
        wait("Fresh root reloads encrypted complete cache without another SDK request") {
            app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex.filter {
                $0.label.range(of: "[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ]", options: .regularExpression) != nil
            }.count >= 2
        }
        XCTAssertEqual((evidence()["controlled_translation_inputs"] as? [String] ?? []).count, calls)
        capture("full-message-fresh-root-encrypted-cache")
    }
    func visibleKeyboardFrame(in app: XCUIApplication) -> CGRect {
        let keyboard = app.keyboards.firstMatch
        return keyboard.exists ? keyboard.frame.intersection(app.frame) : .null
    }
    func dismissKeyboardByNativeDrag(in app: XCUIApplication, phase: String) throws {
        let timeline = app.scrollViews["conversation-timeline"], keyboard = app.keyboards.firstMatch
        XCTAssertTrue(timeline.exists && keyboard.exists)
        let viewport = timeline.frame, keyboardFrame = keyboard.frame, bounds = app.frame
        let visibleKeyboard = visibleKeyboardFrame(in: app)
        guard !visibleKeyboard.isNull && !visibleKeyboard.isEmpty else {
            XCTFail("A physical drag requires an onscreen keyboard")
            return
        }
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.exists)
        let top = max(viewport.minY, app.navigationBars.firstMatch.frame.maxY)
        let bottom = min(visibleKeyboard.minY, input.frame.minY) - 30
        XCTAssertGreaterThan(bottom, top, "The dismiss drag starts inside visible chat, above the composer")
        let start = CGPoint(x: viewport.midX, y: (top + bottom) / 2)
        let end = CGPoint(x: start.x, y: bounds.maxY - 6)
        XCTAssertTrue(viewport.contains(start))
        XCTAssertLessThan(start.y, visibleKeyboard.minY)
        XCTAssertGreaterThan(end.y, visibleKeyboard.minY)
        XCTAssertTrue(bounds.contains(end))
        // Original21947's element swipe ended at y537, above the keyboard,
        // so it never exercised a complete interactive-dismiss gesture.
        let record = XCTAttachment(
            data: try JSONSerialization.data(
                withJSONObject: [
                    "phase": phase, "start": ["x": start.x, "y": start.y], "end": ["x": end.x, "y": end.y],
                    "timeline": NSCoder.string(for: viewport), "keyboard": NSCoder.string(for: keyboardFrame),
                    "visible_keyboard": NSCoder.string(for: visibleKeyboard),
                    "app": NSCoder.string(for: bounds), "focus_mutation": false, "press_seconds": 0.05
                ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
        record.name = "cue-native-keyboard-drag-" + phase
        record.lifetime = .keepAlways
        add(record)
        let origin = app.coordinate(withNormalizedOffset: .zero)
        let first = origin.withOffset(CGVector(dx: start.x - bounds.minX, dy: start.y - bounds.minY))
        let last = origin.withOffset(CGVector(dx: end.x - bounds.minX, dy: end.y - bounds.minY))
        first.press(forDuration: 0.05, thenDragTo: last, withVelocity: .slow, thenHoldForDuration: 0)
        let image = XCTAttachment(screenshot: app.screenshot())
        image.name = "cue-native-keyboard-drag-" + phase + "-first-frame"
        image.lifetime = .keepAlways
        add(image)
        let tree = XCTAttachment(string: app.debugDescription)
        tree.name = "cue-native-keyboard-drag-" + phase + "-tree"
        tree.lifetime = .keepAlways
        add(tree)
    }
    func checkDeferredCueAfterMessages(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
        func wait(_ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: app)],
                    timeout: 15), .completed)
        }
        func paragraph(_ text: String) -> XCUIElement {
            app.descendants(matching: .any).matching(
                NSPredicate(format: "identifier == 'immersionText' AND label == %@", text)
            ).firstMatch
        }
        let timeline = app.scrollViews["conversation-timeline"], cue = app.staticTexts["chat-gesture-hint"]
        if !visibleKeyboardFrame(in: app).isEmpty { try dismissKeyboardByNativeDrag(in: app, phase: "after-messages") }
        wait {
            self.visibleKeyboardFrame(in: app).isEmpty && cue.exists
                && app.descendants(matching: .any).matching(identifier: "immersionText").count >= 2
        }
        XCTAssertEqual(
            evidence()["controlled_translation_failures"] as? Int, 0,
            "Only this explicit cue fixture bypasses the separate retry fixture")
        XCTAssertEqual(evidence()["gesture_policy_seen"] as? Bool, false)
        let rows = app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex.filter
        { $0.isHittable }
        XCTAssertEqual(rows.count, 2)
        let prior = rows.map(\.frame), viewport = timeline.frame, cueFrame = cue.frame
        XCTAssertGreaterThan(cueFrame.height, 0)
        let inputs = evidence()["speech_inputs"] as? Int ?? 0
        rows[0].doubleTap()
        let native = ["明天下班后我们能一起喝咖啡吗？", "你的私人消息已送达。"]
        wait { native.allSatisfy { paragraph($0).exists } && cue.exists }
        for value in native {
            let frame = paragraph(value).frame
            XCTAssertTrue(
                prior.contains { abs($0.minY - frame.minY) <= 1 && abs($0.height - frame.height) <= 1 },
                "Toggling script preserves the visible hold cue and message layout")
        }
        XCTAssertEqual(timeline.frame.minY, viewport.minY, accuracy: 1)
        XCTAssertEqual(timeline.frame.height, viewport.height, accuracy: 1)
        XCTAssertEqual(evidence()["speech_inputs"] as? Int, inputs, "Physical double tap is silent")
        let image = XCTAttachment(screenshot: app.screenshot())
        image.name = "hold-cue-remains-after-script-toggle"
        image.lifetime = .keepAlways
        add(image)
        let data: [String: Any] = [
            "cue_before": NSCoder.string(for: cueFrame), "timeline_before": NSCoder.string(for: viewport),
            "timeline_after": NSCoder.string(for: timeline.frame),
            "message_before": prior.map { NSCoder.string(for: $0) },
            "message_after": native.map { NSCoder.string(for: paragraph($0).frame) },
            "native_ax_tree": app.debugDescription
        ]
        let receipt = XCTAttachment(
            data: try JSONSerialization.data(withJSONObject: data, options: .sortedKeys),
            uniformTypeIdentifier: "public.json")
        receipt.name = "first-cue-native-layout-and-AX"
        receipt.lifetime = .keepAlways
        add(receipt)
        func lastGeometry(_ event: String) -> [String: Any]? {
            if event == "full_message_composer_geometry" {
                return evidence()["full_message_composer_geometry"] as? [String: Any]
            }
            return (evidence()["full_message_geometry"] as? [[String: Any]])?.last { $0["event"] as? String == event }
        }
        let scrollBefore = try XCTUnwrap(lastGeometry("full_message_scroll_geometry"))
        let containerBefore = try XCTUnwrap(scrollBefore["container_height"] as? Double)
        let topBefore = try XCTUnwrap(scrollBefore["inset_top"] as? Double)
        let bottomBefore = try XCTUnwrap(scrollBefore["inset_bottom"] as? Double)
        let composerBefore = try XCTUnwrap(
            lastGeometry("full_message_composer_geometry")?["frame"] as? [String: Double])
        app.navigationBars["Alex"].buttons["BackButton"].tap()
        app.staticTexts["Alex"].firstMatch.tap()
        wait {
            native.allSatisfy { paragraph($0).exists }
                && (lastGeometry("full_message_scroll_geometry")?["container_height"] as? Double ?? 0)
                    >= containerBefore + Double(cueFrame.height) - 1
        }
        XCTAssertFalse(cue.exists, "A later conversation lifetime has no first-cue ink or AX")
        // The native ScrollView AX frame includes its safe-area insets and stays
        // screen-sized. Actual content-container growth proves reserve release.
        let scrollAfter = try XCTUnwrap(lastGeometry("full_message_scroll_geometry"))
        let containerAfter = try XCTUnwrap(scrollAfter["container_height"] as? Double)
        let topAfter = try XCTUnwrap(scrollAfter["inset_top"] as? Double)
        XCTAssertGreaterThanOrEqual(
            containerAfter - containerBefore, Double(cueFrame.height) - 1,
            "Reopening releases the measured first-cue reservation")
        XCTAssertEqual(topBefore - topAfter, containerAfter - containerBefore, accuracy: 1)
        XCTAssertEqual(try XCTUnwrap(scrollAfter["inset_bottom"] as? Double), bottomBefore, accuracy: 1)
        let composerAfter = try XCTUnwrap(lastGeometry("full_message_composer_geometry")?["frame"] as? [String: Double])
        for key in ["x", "y", "width", "height"] {
            XCTAssertEqual(
                try XCTUnwrap(composerAfter[key]), try XCTUnwrap(composerBefore[key]), accuracy: 1,
                "Composer stays fixed while top reserve is released")
        }
        let reopened = XCTAttachment(
            data: try JSONSerialization.data(
                withJSONObject: [
                    "before": scrollBefore, "after": scrollAfter, "composer_before": composerBefore,
                    "composer_after": composerAfter
                ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
        reopened.name = "first-cue-reopened-native-container"
        reopened.lifetime = .keepAlways
        add(reopened)
        let reopenedImage = XCTAttachment(screenshot: app.screenshot())
        reopenedImage.name = "first-cue-reopened-reservation-released"
        reopenedImage.lifetime = .keepAlways
        add(reopenedImage)
        XCTAssertEqual(evidence()["speech_inputs"] as? Int, inputs)
    }

    func testFirstCueSurvivesActualComposerFocusAndLearningKeepsTimelineStable() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, cueLifecycle: true)
    }

}
