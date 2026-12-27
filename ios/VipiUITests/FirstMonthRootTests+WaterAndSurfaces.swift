import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

extension FirstMonthRootTests {
    func captureNaturalCoffeeFriend(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
        let originals = [
            "Would you like to get coffee tomorrow?", "Yes! Let's meet at ten.",
            "I'll see you at the café.", "I'll bring my camera.", "We can take a walk after coffee."
        ]
        let native = ["明天想一起喝咖啡吗？", "好啊！我们十点见。", "我们在咖啡馆见。", "我会带上相机。", "喝完咖啡后，我们可以散散步。"]
        let storedOrder = Array(originals.reversed())  // ConversationHistory.pageIDs is newest-first.
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        func hash(_ text: String) -> String {
            SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
        }
        func wait(_ reason: String, _ condition: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in condition() }, object: app)],
                    timeout: 20), .completed, reason)
        }
        func faces() -> [XCUIElement] {
            app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex.sorted {
                $0.frame.minY < $1.frame.minY
            }
        }
        func capture(_ name: String) throws {
            let value = evidence()
            XCTAssertEqual(value["unexpected"] as? Int, 0)
            let receipt = XCTAttachment(
                data: try JSONSerialization.data(
                    withJSONObject: [
                        "purpose":
                            "Native marketing capture from controlled screenshot data; not SDK inference or language-quality proof",
                        "phase": name, "proof": value,
                        "paragraphs": faces().map { ["text": $0.label, "frame": NSCoder.string(for: $0.frame)] },
                        "composer_frame": NSCoder.string(for: input.frame)
                    ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
            receipt.name = name + "-provenance"
            receipt.lifetime = .keepAlways
            add(receipt)
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = name
            image.lifetime = .keepAlways
            add(image)
        }
        let fixture = try XCTUnwrap(evidence()["marketing"] as? [String: Any])
        XCTAssertEqual(fixture["controlled_screenshot_data"] as? Bool, true)
        XCTAssertEqual(fixture["model_inference_proof"] as? Bool, false)
        XCTAssertEqual(fixture["originals"] as? [String], originals)
        XCTAssertEqual(fixture["practice"] as? [String], native)
        XCTAssertTrue(app.navigationBars["Maya"].exists)
        // Three real composer sends, not a transcript injected into the view.
        // The owned transport supplies the two encrypted Signal peer replies.
        for index in [2, 4] {
            input.tap()
            input.typeText(originals[index])
            XCTAssertEqual(input.value as? String, originals[index])
            let send = app.buttons["message-send"], keyboard = app.keyboards.firstMatch
            XCTAssertTrue(send.exists && send.isEnabled && send.isHittable)
            XCTAssertLessThanOrEqual(send.frame.maxY, keyboard.frame.minY - 1)
            send.tap()
            wait("Owned peer decrypts each exact next authored original") {
                evidence()["peer_decryptions"] as? Int == (index == 2 ? 2 : 3)
            }
            XCUIDevice.shared.press(.home)
            app.activate()
            wait("Actual root synchronizes the next encrypted peer reply") {
                let value = evidence()
                return value["receipts"] as? Int == 2 && (value["texts"] as? [String])?.count == (index == 2 ? 4 : 5)
            }
        }
        XCTAssertEqual(evidence()["texts"] as? [String], storedOrder)
        XCTAssertEqual((evidence()["accepted_ids"] as? [String])?.count, 3)
        XCTAssertEqual(evidence()["controlled_translation_failures"] as? Int, 0)
        if !visibleKeyboardFrame(in: app).isEmpty {
            try dismissKeyboardByNativeDrag(in: app, phase: "marketing-after-last-send")
        }
        wait("All five full-message reading faces complete") {
            faces().count == 5 && faces().allSatisfy { !$0.label.isEmpty && $0.isHittable }
        }
        let audioBefore = evidence()["speech_inputs"] as? Int ?? 0
        try XCTUnwrap(faces().first).doubleTap()
        wait("Deliberate script gesture learns the cue without audio") { Set(faces().map(\.label)) == Set(native) }
        // Leaving the first learned chat releases its existing cue reservation.
        // The session keeps the selected script across navigation. Return to
        // reading through the real gesture before capturing the default face.
        app.navigationBars["Maya"].buttons["BackButton"].tap()
        let thread = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS 'Maya'")
        ).firstMatch
        XCTAssertTrue(thread.waitForExistence(timeout: 10))
        XCTAssertTrue(thread.isHittable)
        thread.tap()
        wait("Reopened real Friend preserves the selected practice script") {
            let rows = faces()
            return rows.count == 5 && rows.allSatisfy { $0.isHittable } && Set(rows.map(\.label)) == Set(native)
        }
        try XCTUnwrap(faces().first).doubleTap()
        wait("Physical gesture returns all five messages to marked reading") {
            let rows = faces()
            return rows.count == 5
                && rows.allSatisfy {
                    $0.isHittable
                        && $0.label.range(of: "[āáǎàēéěèīíǐìōóǒòūúǔùǖǘǚǜ]", options: .regularExpression) != nil
                }
        }
        if app.buttons["Dismiss hint"].isHittable { app.buttons["Dismiss hint"].tap() }
        XCTAssertFalse(app.staticTexts["chat-gesture-hint"].exists)
        let before = faces().map { ($0.label, $0.frame) }
        for (_, frame) in before {
            XCTAssertGreaterThanOrEqual(frame.minY, app.navigationBars["Maya"].frame.maxY)
            XCTAssertLessThanOrEqual(
                frame.maxY, input.frame.minY - 8, "Reject a clipped marketing paragraph instead of selecting it")
        }
        try capture("marketing-coffee-01-practice-reading")
        // The native controller captures the real Simulator screen WHILE this
        // physical press is down, once the existing native-face trace contains
        // all five English meanings. Never replace a hold with a state setter.
        try XCTUnwrap(faces().last).press(forDuration: 8)
        wait("Physical release restores every prior reading rectangle") {
            let rows = faces()
            return rows.count == before.count
                && zip(rows, before).allSatisfy { row, prior in row.label == prior.0 && row.frame == prior.1 }
        }
        let observed = evidence()["controlled_native_faces"] as? [[String: Any]] ?? []
        for text in originals {
            XCTAssertTrue(
                observed.contains {
                    $0["showing_meaning"] as? Bool == true && $0["original_sha256"] as? String == hash(text)
                        && $0["displayed_sha256"] as? String == hash(text)
                },
                "Each actual native paragraph must reveal the exact known-language meaning during the real hold")
        }
        try capture("marketing-coffee-02-release-restored-reading")
        try XCTUnwrap(faces().last).doubleTap()
        wait("Global native-script gesture changes all five actual paragraphs") {
            Set(faces().map(\.label)) == Set(native)
        }
        // Retain delayed single-tap arbitration too; double tap and hold are silent.
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertEqual(evidence()["speech_inputs"] as? Int, audioBefore)
        XCTAssertEqual(evidence()["texts"] as? [String], storedOrder)
        let current = faces()
        XCTAssertEqual(current.count, before.count)
        XCTAssertEqual(
            current.map(\.label), native,
            "Actual top-to-bottom paragraph order is chronological, independently of newest-first storage")
        for (row, prior) in zip(current, before) {
            XCTAssertEqual(row.frame, prior.1, "Reading/meaning/script must not move the story")
        }
        try capture("marketing-coffee-03-practice-script")
    }

    func checkPolishedChatModes(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
        let picker = app.buttons["chat-immersion-picker"],
            practice = app.descendants(matching: .any).matching(identifier: "immersionText")
        XCTAssertTrue(picker.exists && picker.isHittable)
        let ids = Set(evidence()["ids"] as? [String] ?? [])
        picker.tap()
        XCTAssertEqual(picker.value as? String, "Deep")
        let ready = practice.matching(NSPredicate(format: "label CONTAINS %@", "hé")).firstMatch
        XCTAssertTrue(ready.waitForExistence(timeout: 15))
        func fullyVisible(_ row: XCUIElement) -> Bool {
            let bar = app.navigationBars["Alex"],
                input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
            return row.isHittable && row.frame.minY >= bar.frame.maxY + 8 && row.frame.maxY <= input.frame.minY - 16
        }
        func visible(_ label: String) -> XCUIElement? {
            practice.matching(NSPredicate(format: "label == %@", label)).allElementsBoundByIndex.filter(fullyVisible)
                .min { abs($0.frame.midY - app.frame.midY) < abs($1.frame.midY - app.frame.midY) }
        }
        let target = try XCTUnwrap(
            practice.matching(NSPredicate(format: "label CONTAINS %@", "hé")).allElementsBoundByIndex.filter(
                fullyVisible
            )
            .min { abs($0.frame.midY - app.frame.midY) < abs($1.frame.midY - app.frame.midY) })
        target.doubleTap()
        XCTAssertTrue(
            practice.matching(NSPredicate(format: "label == %@", "水和面包")).firstMatch.waitForExistence(timeout: 8))
        let native = XCTAttachment(screenshot: app.screenshot())
        native.name = "chat-polish-visible-full-mode-native-script"
        native.lifetime = .keepAlways
        add(native)
        try XCTUnwrap(visible("水和面包")).press(forDuration: 0.8)
        XCTAssertTrue(
            practice.matching(NSPredicate(format: "label == %@", "水和面包")).firstMatch.waitForExistence(timeout: 5))
        picker.tap()
        XCTAssertEqual(picker.value as? String, "Shallow")
        XCTAssertTrue(
            practice.matching(NSPredicate(format: "label == %@", "水 and 面包")).firstMatch.waitForExistence(timeout: 12))
        try XCTUnwrap(visible("水 and 面包")).doubleTap()
        XCTAssertTrue(
            practice.matching(NSPredicate(format: "label == %@", "shuǐ and miàn bāo")).firstMatch.waitForExistence(
                timeout: 5))
        XCTAssertEqual(Set(evidence()["ids"] as? [String] ?? []), ids)
        let restored = XCTAttachment(screenshot: app.screenshot())
        restored.name = "chat-polish-one-tap-restores-word-plans"
        restored.lifetime = .keepAlways
        add(restored)
    }

    func checkPolishedChatViewport(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
        let timeline = app.scrollViews["conversation-timeline"]
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        let typing = app.descendants(matching: .any).matching(identifier: "peer-typing-indicator").firstMatch
        XCTAssertFalse(typing.exists, "A newly committed incoming reply must clear transient peer typing")
        func capture(_ name: String) {
            let identity = app.descendants(matching: .any).matching(identifier: "conversation-contact-identity")
                .firstMatch
            XCTAssertTrue(identity.exists)
            XCTAssertTrue(identity.label.contains("Alex"))
            XCTAssertGreaterThan(identity.frame.intersection(app.navigationBars.firstMatch.frame).width, 30)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = name + "-native-tree"
            tree.lifetime = .keepAlways
            add(tree)
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = name
            shot.lifetime = .keepAlways
            add(shot)
            let json = XCTAttachment(
                data: (try? JSONSerialization.data(withJSONObject: evidence(), options: .sortedKeys)) ?? Data(),
                uniformTypeIdentifier: "public.json")
            json.name = name + "-proof"
            json.lifetime = .keepAlways
            add(json)
        }
        capture("chat-polish-read-tint-and-compact-contact")
        let origin = app.coordinate(withNormalizedOffset: .zero)
        // Drag through the measured chat field, away from the editor and toolbar.
        let bar = app.navigationBars["Alex"]
        let visible = try XCTUnwrap(evidence()["current_message_viewport"] as? [String: Double])
        let viewportY = CGFloat(try XCTUnwrap(visible["y"])), viewportHeight = CGFloat(try XCTUnwrap(visible["height"]))
        let top = max(bar.frame.maxY + 24, viewportY + 24)
        let bottom = min(input.frame.minY - 24, viewportY + viewportHeight - 24)
        XCTAssertGreaterThan(bottom - top, 100)
        origin.withOffset(CGVector(dx: app.frame.midX, dy: top)).press(
            forDuration: 0.05,
            thenDragTo: origin.withOffset(CGVector(dx: app.frame.midX, dy: bottom)), withVelocity: .slow,
            thenHoldForDuration: 0)
        let jump = app.buttons["conversation-latest"]
        XCTAssertTrue(jump.waitForExistence(timeout: 8))
        capture("chat-polish-upthread-before-own-send")
        input.tap()
        input.typeText("Local send from older messages.")
        XCTAssertTrue(app.keyboards.firstMatch.exists)
        app.buttons["message-send"].tap()
        let sent = app.descendants(matching: .any).matching(identifier: "immersionText").matching(
            NSPredicate(format: "label == %@", "Local send from older messages.")
        ).firstMatch
        XCTAssertTrue(sent.waitForExistence(timeout: 15))
        let settled = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                let value = evidence(), texts = value["texts"] as? [String] ?? [], ids = value["ids"] as? [String] ?? []
                guard let index = texts.firstIndex(of: "Local send from older messages."), ids.indices.contains(index),
                    let frames = value["current_message_rows"] as? [String: [String: Double]],
                    let frame = frames[ids[index].lowercased()],
                    let viewport = value["current_message_viewport"] as? [String: Double],
                    let y = frame["y"], let h = frame["height"], let vy = viewport["y"], let vh = viewport["height"]
                else { return false }
                return y >= vy && y + h <= vy + vh - 8
            }, object: nil)
        XCTAssertEqual(
            XCTWaiter.wait(for: [settled], timeout: 8), .completed,
            "The entire newly sent row, including timestamp and state, must clear the measured composer")
        XCTAssertTrue(sent.frame.maxY <= input.frame.minY + 1 && sent.frame.minY >= bar.frame.maxY)
        XCTAssertFalse(jump.exists, "A genuine own send follows the measured latest row")
        XCTAssertFalse(
            app.buttons["reply-notification-defer"].exists, "Not now is durable and new sends never repeat it")
        // A peer may stop typing between XCTest queries. Read the indicator
        // and viewport from one immutable accessibility snapshot.
        let proofPrefix = "first-month-root-qa-proof|"
        var nodes = [try app.snapshot()], typingFrame: CGRect?, viewportProof: String?
        while let node = nodes.popLast() {
            if node.identifier == "peer-typing-indicator" { typingFrame = node.frame }
            if node.identifier.hasPrefix(proofPrefix) {
                viewportProof = String(node.identifier.dropFirst(proofPrefix.count))
            }
            nodes.append(contentsOf: node.children)
        }
        if let typingFrame {
            let proof = try XCTUnwrap(viewportProof)
            let value = try XCTUnwrap(JSONSerialization.jsonObject(with: Data(proof.utf8)) as? [String: Any])
            let viewport = try XCTUnwrap(value["current_message_viewport"] as? [String: Double])
            let top = try XCTUnwrap(viewport["y"]), height = try XCTUnwrap(viewport["height"])
            XCTAssertGreaterThan(typingFrame.height, 0)
            XCTAssertGreaterThanOrEqual(typingFrame.minY, top)
            XCTAssertLessThanOrEqual(
                typingFrame.maxY, top + height - 8, "Following latest keeps the typing indicator above the composer")
        }
        // The earlier case sampled one transient success, then captured the
        // row behind the composer. Require sustained real app geometry and
        // check again AFTER the actual native screenshot/AX capture.
        func wholeOwnSendVisible() -> Bool {
            let value = evidence(), texts = value["texts"] as? [String] ?? [], ids = value["ids"] as? [String] ?? []
            guard let index = texts.firstIndex(of: "Local send from older messages."), ids.indices.contains(index),
                let frames = value["current_message_rows"] as? [String: [String: Double]],
                let row = frames[ids[index].lowercased()],
                let viewport = value["current_message_viewport"] as? [String: Double],
                let y = row["y"], let height = row["height"], let top = viewport["y"],
                let visibleHeight = viewport["height"]
            else { return false }
            return y >= top && y + height <= top + visibleHeight - 8
        }
        for _ in 0..<6 {
            XCTAssertTrue(
                wholeOwnSendVisible(),
                "The complete committed row must remain visible through settled keyboard/typing layout")
            Thread.sleep(forTimeInterval: 0.18)
        }
        capture("chat-polish-own-send-follows-with-keyboard")
        XCTAssertTrue(
            app.keyboards.firstMatch.exists,
            "Sending retains the actual native keyboard while the full committed row remains visible")
        XCTAssertTrue(wholeOwnSendVisible(), "Native capture must not hide a late viewport regression")
        if ProcessInfo.processInfo.environment["VIPI_OWN_SEND_FOCUSED"] == "true" { return }
        // The fixture peer queued one new real Signal envelope on that send.
        // Load it while upthread without changing the user's scroll intent.
        origin.withOffset(CGVector(dx: app.frame.midX, dy: top)).press(
            forDuration: 0.05,
            thenDragTo: origin.withOffset(CGVector(dx: app.frame.midX, dy: bottom)), withVelocity: .slow,
            thenHoldForDuration: 0)
        XCTAssertTrue(jump.waitForExistence(timeout: 8))
        XCUIDevice.shared.press(.home)
        app.activate()
        let arrived = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in (evidence()["receipts"] as? Int ?? 0) == 29 }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [arrived], timeout: 15), .completed)
        XCTAssertTrue(jump.exists, "Receiving while upthread must preserve reading intent")
        capture("chat-polish-new-messages-jump-without-scroll-theft")
        jump.tap()
        XCTAssertFalse(jump.exists)
        capture("chat-polish-explicit-jump-to-latest")
    }

    func testNativeOwnedSurfacesAndPrivateInviteAtDay() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, inboxReview: "surfaces")
    }
    func testNativeOwnedSurfacesAndPrivateInviteAtNight() throws {
        try checkJourney(largest: false, reading: "en-zh", dark: true, fullTranslation: true, inboxReview: "surfaces")
    }
    func testNativeInboxNightHasReadableOriginalPreviewsAndUnread() throws {
        try checkJourney(largest: false, reading: "en-zh", dark: true, fullTranslation: true, inboxReview: "populated")
    }
    func testConversationWaterSceneDayKeepsMessagesStillAndHasAppearancePause() throws {
        try checkJourney(
            largest: false, reading: "en-zh", fullTranslation: true, invitation: true, immersionModes: true,
            chatPolish: true, motionReview: true)
    }
    func testConversationWaterSceneNightKeepsMessagesStillAndHasAppearancePause() throws {
        try checkJourney(
            largest: false, reading: "en-zh", dark: true, fullTranslation: true, invitation: true, immersionModes: true,
            chatPolish: true, motionReview: true)
    }
    func testConversationWaterSceneLargestKeepsMessagesStillAndHasAppearancePause() throws {
        try checkJourney(
            largest: true, reading: "en-zh", fullTranslation: true, invitation: true, immersionModes: true,
            chatPolish: true, motionReview: true)
    }
    func checkConversationWaterScene(
        in app: XCUIApplication, evidence: @escaping () -> [String: Any], revealControl: (XCUIElement) -> Void
    ) throws {
        let mode = app.buttons["chat-immersion-picker"]
        let paragraphs = app.descendants(matching: .any).matching(identifier: "immersionText")
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        func wait(_ reason: String, _ body: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in body() }, object: app)],
                    timeout: 15), .completed, reason)
        }
        func capture(_ name: String) {
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = name
            shot.lifetime = .keepAlways
            add(shot)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = name + "-native-tree"
            tree.lifetime = .keepAlways
            add(tree)
            let proof = XCTAttachment(
                data: (try? JSONSerialization.data(withJSONObject: evidence(), options: .sortedKeys)) ?? Data(),
                uniformTypeIdentifier: "public.json")
            proof.name = name + "-proof"
            proof.lifetime = .keepAlways
            add(proof)
        }
        func visible(_ row: XCUIElement) -> Bool {
            row.exists && row.isHittable && row.frame.minY >= app.navigationBars.firstMatch.frame.maxY + 8
                && row.frame.maxY <= input.frame.minY - 8
        }
        func target(_ deep: Bool) -> XCUIElement {
            paragraphs.matching(NSPredicate(format: "label == %@", deep ? "shuǐ hé miàn bāo" : "shuǐ and miàn bāo"))
                .allElementsBoundByIndex.first(where: visible)
                ?? paragraphs.matching(
                    NSPredicate(format: "label == %@", deep ? "shuǐ hé miàn bāo" : "shuǐ and miàn bāo")
                ).firstMatch
        }
        if !visibleKeyboardFrame(in: app).isEmpty {
            try dismissKeyboardByNativeDrag(in: app, phase: "motion-before-captures")
        }
        XCTAssertTrue(mode.waitForExistence(timeout: 10))
        XCTAssertEqual(mode.value as? String, "Shallow")
        wait("Shallow native paragraph is wholly visible") { visible(target(false)) }
        Thread.sleep(forTimeInterval: 0.35)
        capture("motion-01-shallow")
        mode.tap()
        wait("Deep current state and actual native practice face") {
            mode.value as? String == "Deep" && visible(target(true))
        }
        Thread.sleep(forTimeInterval: 0.35)
        capture("motion-02-deep")
        mode.tap()
        wait("Shallow mode restores the same word plan") {
            mode.value as? String == "Shallow" && visible(target(false))
        }
        Thread.sleep(forTimeInterval: 0.35)
        let row = target(false), frame = row.frame.insetBy(dx: 1, dy: 1), label = row.label
        let before = app.screenshot()
        Thread.sleep(forTimeInterval: 0.9)
        let after = app.screenshot()
        XCTAssertEqual(row.label, label)
        XCTAssertEqual(row.frame.insetBy(dx: 1, dy: 1), frame)
        func pixels(_ screenshot: XCUIScreenshot, _ rectangle: CGRect) throws -> Data {
            let image = try XCTUnwrap(screenshot.image.cgImage)
            let scale = CGFloat(image.width) / app.frame.width
            let crop = CGRect(
                x: (rectangle.minX - app.frame.minX) * scale, y: (rectangle.minY - app.frame.minY) * scale,
                width: rectangle.width * scale, height: rectangle.height * scale
            ).integral
            let result = try XCTUnwrap(image.cropping(to: crop))
            return try XCTUnwrap(result.dataProvider?.data) as Data
        }
        XCTAssertEqual(
            try pixels(before, frame), try pixels(after, frame),
            "Opaque actual native paragraph pixels stay fixed over calm resting water")
        let viewport = CGRect(
            x: 4, y: app.navigationBars.firstMatch.frame.maxY + 8, width: app.frame.width - 8,
            height: input.frame.minY - app.navigationBars.firstMatch.frame.maxY - 16)
        XCTAssertGreaterThan(viewport.height, 0)
        XCTAssertEqual(
            try pixels(before, viewport), try pixels(after, viewport),
            "Resting 1:1 conversation water stays paused at a cached static layer")
        let sample = XCTAttachment(screenshot: after)
        sample.name = "motion-03-stationary-foreground-calm-water"
        sample.lifetime = .keepAlways
        add(sample)
        // Actual Appearance control, rather than a test-only preference write.
        app.navigationBars.firstMatch.buttons.firstMatch.tap()
        let settings = app.buttons["Your profile and settings"]
        XCTAssertTrue(settings.waitForExistence(timeout: 10))
        settings.tap()
        let toggle = app.switches["settings-conversation-motion"]
        revealControl(toggle)
        XCTAssertTrue(toggle.exists && toggle.isHittable)
        XCTAssertEqual(toggle.value as? String, "1")
        toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
        wait("Actual Appearance switch turns off") { toggle.value as? String == "0" }
        capture("motion-04-appearance-pause")
        func reopenFriend() {
            app.navigationBars.firstMatch.buttons.firstMatch.tap()
            let thread = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH %@", "chat-thread-"))
                .firstMatch
            XCTAssertTrue(thread.waitForExistence(timeout: 10))
            thread.tap()
        }
        reopenFriend()
        wait("The native paragraph returns after Appearance change") { visible(target(false)) }
        Thread.sleep(forTimeInterval: 0.35)
        let stillBefore = app.screenshot()
        Thread.sleep(forTimeInterval: 0.9)
        let stillAfter = app.screenshot()
        let pausedViewport = CGRect(
            x: 4, y: app.navigationBars.firstMatch.frame.maxY + 8, width: app.frame.width - 8,
            height: input.frame.minY - app.navigationBars.firstMatch.frame.maxY - 16)
        XCTAssertEqual(
            try pixels(stillBefore, pausedViewport), try pixels(stillAfter, pausedViewport),
            "Appearance pause freezes native scene pixels")
        capture("motion-05-paused-after-reopen")
        // Restore this fresh QA namespace's default before fixture cleanup.
        app.navigationBars.firstMatch.buttons.firstMatch.tap()
        settings.tap()
        revealControl(toggle)
        XCTAssertEqual(toggle.value as? String, "0")
        toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
        wait("Actual Appearance switch restores on") { toggle.value as? String == "1" }
    }

    func testPolishedFriendNightKeepsWholeSendAndModeWithKeyboard() throws {
        try checkJourney(
            largest: false, reading: "en-zh", dark: true, fullTranslation: true, invitation: true, immersionModes: true,
            chatPolish: true)
    }
    func testPolishedFriendLargestKeepsWholeSendAndModeWithKeyboard() throws {
        try checkJourney(
            largest: true, reading: "en-zh", fullTranslation: true, invitation: true, immersionModes: true,
            chatPolish: true)
    }
    func testForegroundPreviewOfNewSignalReply() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, whileOpenPreview: true)
    }
    func testSettingsPrivatePreviews() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, inboxReview: "settings-previews")
    }
    func testSettingsPrivatePreviewsLargest() throws {
        try checkJourney(
            largest: true, reading: "en-zh", dark: true, fullTranslation: true, inboxReview: "settings-previews")
    }
    func testWaterInboxDayHasStationaryReadableRows() throws {
        try checkJourney(
            largest: false, reading: "en-zh", fullTranslation: true, immersionModes: true,
            inboxReview: "water-populated")
    }
    func testWaterInboxNightHasStationaryReadableRows() throws {
        try checkJourney(
            largest: false, reading: "en-zh", dark: true, fullTranslation: true, immersionModes: true,
            inboxReview: "water-populated")
    }
    func testWaterInboxEmptyDayKeepsOneAction() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, inboxReview: "water-empty")
    }
    func testWaterInboxEmptyNightKeepsOneAction() throws {
        try checkJourney(
            largest: false, reading: "en-zh", dark: true, fullTranslation: true, inboxReview: "water-empty")
    }
    func testWaterInboxLargestKeepsNamesDatesAndNavigation() throws {
        try checkJourney(
            largest: true, reading: "en-zh", fullTranslation: true, immersionModes: true, inboxReview: "water-populated"
        )
    }
    func testNativeInboxEmptyHasOneActionAndProfile() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, inboxReview: "empty")
    }
    func testNativeInboxRealisticRowsNavigateAndClearLocalUnread() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, inboxReview: "populated")
    }
    func testNativeInboxLargestTextKeepsNamesAndDatesReadable() throws {
        try checkJourney(largest: true, reading: "en-zh", fullTranslation: true, inboxReview: "populated")
    }
}
