import XCTest
import CryptoKit
import UIKit
import Vision
import ImageIO

@MainActor
final class ChatConversationTests: XCTestCase {
    func testTokenInvitationPersistsThroughSignedOutRelaunchAndDismissal() throws {
        #if targetEnvironment(simulator)
        let app = XCUIApplication()
        let link = try XCTUnwrap(
            URL(string: "https://api.mambovipi.app/invite/join/" + String(repeating: "A", count: 43)))
        app.launchArguments = ["-vipi-welcome"]
        app.open(link)
        let prompt = app.buttons["mambo-invitation-sign-in"]
        XCTAssertTrue(prompt.waitForExistence(timeout: 10))
        app.terminate()
        app.launch()
        XCTAssertTrue(prompt.waitForExistence(timeout: 10))
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.name = "signed-out-invitation"
        screenshot.lifetime = .keepAlways
        add(screenshot)
        app.buttons["Dismiss invitation"].tap()
        XCTAssertFalse(prompt.exists)
        XCTAssertTrue(app.buttons["mambo-continue"].exists)
        #else
        throw XCTSkip("Uses a clean, signed-out simulator.")
        #endif
    }

    /// The existing preview route renders the actual NewChatView with no chat
    /// session. Find therefore returns a local error without any API/account.
    func testFriendLookupKeepsFeedbackByFieldAndCancelReturnsHome() throws {
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-streaks-qa", "-vipi-appearance-light"
        ]
        app.launch()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
            app.terminate()
        }
        let newChat = app.navigationBars["Chats"].buttons["home-compose"]
        XCTAssertTrue(newChat.waitForExistence(timeout: 15))
        newChat.tap()
        let username = app.textFields["Friend’s username"]
        XCTAssertTrue(username.waitForExistence(timeout: 5))
        username.tap()
        username.typeText("vqa_keyboard_probe")
        let keyboard = app.keyboards.firstMatch
        XCTAssertTrue(
            keyboard.waitForExistence(timeout: 5),
            "A hardware-keyboard-only run cannot prove software keyboard clearance")
        let find = app.buttons["Find friend"], cancel = app.buttons["Cancel"]
        let navigation = app.navigationBars["New chat"]
        XCTAssertTrue(navigation.exists)
        XCTAssertGreaterThan(navigation.frame.height, 0)
        func requireVisible(_ control: XCUIElement, belowNavigation: Bool = true) {
            XCTAssertTrue(control.exists)
            XCTAssertTrue(control.isHittable)
            XCTAssertGreaterThan(control.frame.width, 0)
            XCTAssertGreaterThan(control.frame.height, 0)
            XCTAssertTrue(app.frame.contains(control.frame), "Control must fit entirely on screen: \(control.label)")
            XCTAssertLessThanOrEqual(
                control.frame.maxY, keyboard.frame.minY + 1, "Keyboard must not cover \(control.label)")
            if belowNavigation { XCTAssertGreaterThanOrEqual(control.frame.minY, navigation.frame.maxY - 1) }
        }
        requireVisible(username)
        requireVisible(find)
        requireVisible(cancel, belowNavigation: false)
        capture("ios-preview-friend-lookup-keyboard")
        find.tap()
        let error = app.staticTexts["friend-lookup-error"]
        XCTAssertTrue(error.waitForExistence(timeout: 5))
        XCTAssertTrue(keyboard.exists)
        capture("ios-preview-friend-lookup-local-error-keyboard")
        requireVisible(username)
        requireVisible(find)
        requireVisible(error)
        requireVisible(cancel, belowNavigation: false)
        XCTAssertGreaterThanOrEqual(error.frame.minY, username.frame.maxY - 2)
        XCTAssertLessThanOrEqual(error.frame.maxY, find.frame.minY + 2)
        let geometry: [String: Any] = Dictionary(
            uniqueKeysWithValues: [
                ("screen", app), ("keyboard", keyboard), ("username", username), ("find", find), ("error", error),
                ("cancel", cancel)
            ].map { name, element in
                let frame = element.frame
                return (
                    name,
                    [
                        "x": Double(frame.minX), "y": Double(frame.minY), "width": Double(frame.width),
                        "height": Double(frame.height), "hittable": element.isHittable
                    ] as [String: Any]
                )
            })
        let attachment = XCTAttachment(
            data: try JSONSerialization.data(withJSONObject: geometry, options: [.sortedKeys]),
            uniformTypeIdentifier: "public.json")
        attachment.name = "friend-lookup-keyboard-geometry"
        attachment.lifetime = .keepAlways
        add(attachment)
        cancel.tap()
        XCTAssertTrue(newChat.waitForExistence(timeout: 5))
        XCTAssertTrue(newChat.isHittable)
        XCTAssertTrue(app.images["inbox-wordmark"].exists)
        XCTAssertFalse(username.exists)
        XCTAssertFalse(error.exists)
        capture("ios-preview-friend-lookup-cancel-restores-home")
    }
    /// Production HomeView owns every navigation step. The existing guarded
    /// timeline fixture supplies only synthetic service/Signal/account state.
    /// This does not qualify hosted auth or the outer ConnectedChatRoot router.
    func testExpiredBaseUsesActualSettingsPlansAndKeepsQueuedMessageAndDraft() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned isolated client expiry qualification only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-base-expiry-qa", "-vipi-appearance-light", "-vipi-source", "en", "-vipi-target",
            "es", "-vipi-density", "0"
        ]
        launchPortraitApp(app)
        addTeardownBlock { @MainActor in
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
            XCTAssertTrue(
                app.staticTexts["Synthetic conversation removed"].waitForExistence(timeout: 10),
                "Remove only this fixture's recorded synthetic account/peer resources")
            app.terminate()
        }
        let evidence = app.staticTexts["base-expiry-qa-proof"]
        XCTAssertTrue(evidence.waitForExistence(timeout: 20))
        func proof() -> [String: Any] {
            guard evidence.exists, let bytes = evidence.label.data(using: .utf8),
                let result = try? JSONSerialization.jsonObject(with: bytes) as? [String: Any]
            else { return [:] }
            return result
        }
        func observe(_ phase: String, _ predicate: @escaping ([String: Any]) -> Bool) -> [String: Any] {
            let ready = XCTNSPredicateExpectation(
                predicate: NSPredicate { _, _ in predicate(proof()) }, object: evidence)
            XCTAssertEqual(XCTWaiter.wait(for: [ready], timeout: 10), .completed, phase)
            let result = proof()
            let bytes = (try? JSONSerialization.data(withJSONObject: result, options: [.sortedKeys])) ?? Data()
            let attachment = XCTAttachment(data: bytes, uniformTypeIdentifier: "public.json")
            attachment.name = "base-expiry-" + phase
            attachment.lifetime = .keepAlways
            add(attachment)
            XCTAssertEqual(result["unexpected_requests"] as? Int, 0)
            XCTAssertEqual(result["purchase_ready"] as? Bool, false)
            XCTAssertEqual(result["bot_active"] as? Bool, false)
            return result
        }
        _ = observe("initial-cardless-access") {
            $0["base_active"] as? Bool == true && $0["setup_decryptions"] as? Int == 1 && $0["rows"] as? Int == 1
        }
        let friend = app.staticTexts["Alex"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 10))
        friend.tap()
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        input.tap()
        let attempted = "Keep this message when my free access ends."
        let nextDraft = "Keep my next unsent draft too."
        input.typeText(attempted)
        let send = app.buttons["message-send"]
        XCTAssertTrue(send.isEnabled)
        send.tap()
        let refused = observe("server-refuses-expired-send") {
            ($0["expired_posts"] as? Int ?? 0) >= 1 && $0["queued_count"] as? Int == 1
                && $0["queued_text"] as? String == attempted
        }
        let originalID = try XCTUnwrap(refused["queued_id"] as? String)
        XCTAssertNotNil(UUID(uuidString: originalID))
        XCTAssertEqual(refused["expired_ids"] as? [String], [originalID])
        XCTAssertEqual(input.value as? String, "")
        input.typeText(nextDraft)
        XCTAssertEqual(input.value as? String, nextDraft)
        _ = observe("draft-committed-after-refusal") { $0["draft"] as? String == nextDraft }
        let notice = app.buttons["conversation-notice"]
        XCTAssertTrue(notice.waitForExistence(timeout: 10))
        notice.tap()
        let explanation = app.staticTexts["conversation-notice-detail"]
        XCTAssertTrue(explanation.waitForExistence(timeout: 5))
        XCTAssertEqual(
            explanation.label,
            "Start or restore your Vipi plan in Settings → Subscriptions to send messages. Your saved chats and drafts remain available."
        )
        capture("ios-expired-base-real-message-status")
        app.navigationBars["Message status"].buttons["Done"].tap()
        app.navigationBars["Alex"].buttons["Back"].tap()
        XCTAssertTrue(app.images["inbox-wordmark"].waitForExistence(timeout: 5))
        app.buttons["Your profile and settings"].tap()
        let subscriptions = app.buttons["Subscriptions"]
        for _ in 0..<4 where !subscriptions.isHittable { app.swipeUp() }
        XCTAssertTrue(subscriptions.exists && subscriptions.isHittable)
        subscriptions.tap()
        let base = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Vipi' AND label CONTAINS 'See plan'"))
            .firstMatch
        XCTAssertTrue(base.waitForExistence(timeout: 15))
        let bot = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Bot mini' AND label CONTAINS 'See plan'"))
            .firstMatch
        XCTAssertTrue(bot.exists, "Bot mini stays separate from the expired Base period")
        base.tap()
        let ended = app.staticTexts["Your free Vipi access has ended. Subscribe to continue chatting."]
        XCTAssertTrue(ended.waitForExistence(timeout: 15))
        _ = observe("actual-base-plan-after-expiry") {
            $0["base_active"] as? Bool == false && $0["rows"] as? Int == 2 && $0["draft"] as? String == nextDraft
        }
        let checkout = app.buttons["subscription-purchase-vipi.base.annual"]
        if checkout.exists { XCTAssertFalse(checkout.isEnabled, "Unready service cannot authorize checkout") }
        capture("ios-expired-base-real-plan-no-enrollment")
        app.navigationBars["Vipi"].buttons["Subscriptions"].tap()
        app.navigationBars["Subscriptions"].buttons["Settings"].tap()
        app.navigationBars["Settings"].buttons["Back"].tap()
        XCTAssertTrue(friend.waitForExistence(timeout: 5))
        friend.tap()
        XCTAssertTrue(input.waitForExistence(timeout: 5))
        XCTAssertEqual(input.value as? String, nextDraft)
        let final = observe("returned-durable-queued-text-and-next-draft") {
            $0["queued_id"] as? String == originalID && $0["queued_text"] as? String == attempted
                && $0["draft"] as? String == nextDraft && $0["queued_count"] as? Int == 1 && $0["rows"] as? Int == 2
        }
        XCTAssertEqual(
            final["expired_ids"] as? [String], [originalID],
            "Foreground retries must retain the original message identity")
        XCTAssertEqual(final["setup_decryptions"] as? Int, 1, "No expired message was delivered to the synthetic peer")
        let queued = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier == 'immersionText' AND label == %@", attempted)
        ).firstMatch
        XCTAssertTrue(
            queued.exists && queued.isHittable, "Queued plaintext remains readable in the actual conversation")
        capture("ios-expired-base-returned-original-row-and-next-draft")
    }

    func testObserveExistingImmersionThroughComposerAndSpeech() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01" else {
            throw XCTSkip("Owned native session required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light", "-vipi-live-immersion-state", "010"]
        app.launch()
        dismissOptionalOffer(app)
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 30))
        friend.tap()
        let paragraph = app.descendants(matching: .any).matching(
            NSPredicate(
                format: "identifier == 'immersionText' AND label BEGINSWITH 'I need ' AND label CONTAINS 'I like '")
        ).firstMatch
        XCTAssertTrue(paragraph.waitForExistence(timeout: 20))
        var observations: [[String: Any]] = []
        defer {
            if let data = try? JSONSerialization.data(withJSONObject: observations, options: [.sortedKeys]) {
                let attachment = XCTAttachment(data: data, uniformTypeIdentifier: "public.json")
                attachment.name = "live-state-visible-phases"
                attachment.lifetime = .keepAlways
                add(attachment)
            }
        }
        func observe(_ stage: String, seconds: Double) {
            print("VIPI_LIVE_STATE_STAGE " + stage)
            let deadline = Date().addingTimeInterval(seconds)
            var previous = ""
            while Date() < deadline {
                let text = paragraph.label, frame = paragraph.frame
                observations.append([
                    "stage": stage, "at": Date().timeIntervalSince1970, "text": text,
                    "x": Double(frame.minX), "y": Double(frame.minY), "width": Double(frame.width),
                    "height": Double(frame.height)
                ])
                if text != previous {
                    capture("live-state-" + stage + "-" + String(observations.count))
                    previous = text
                }
                Thread.sleep(forTimeInterval: 0.7)
            }
        }
        observe("before-composer", seconds: 20)
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.exists)
        input.tap()
        observe("empty-composer-focused", seconds: 25)
        input.typeText("x")
        observe("draft-nonempty", seconds: 5)
        input.typeText(XCUIKeyboardKey.delete.rawValue)
        observe("draft-cleared-still-focused", seconds: 25)
        let frame = paragraph.frame
        let actions = app.buttons.matching(identifier: "messageListen").allElementsBoundByIndex
            .filter { $0.frame.minY >= frame.maxY - 1 && $0.frame.minY < frame.maxY + 85 }
            .min { $0.frame.minY < $1.frame.minY }
        let control = try XCTUnwrap(actions)
        XCTAssertEqual(control.label, "Play message")
        XCTAssertTrue(control.isEnabled && control.isHittable)
        control.tap()
        observe("after-listen", seconds: 25)
        for stage in ["before-composer", "empty-composer-focused", "draft-cleared-still-focused", "after-listen"] {
            let labels = observations.filter { $0["stage"] as? String == stage }.compactMap { $0["text"] as? String }
            let transitions = zip(labels, labels.dropFirst()).filter { $0 != $1 }.count
            XCTAssertGreaterThanOrEqual(transitions, 3, "Continuous switching must resume in " + stage)
        }
        let drafting = observations.filter { $0["stage"] as? String == "draft-nonempty" }.compactMap {
            $0["text"] as? String
        }
        XCTAssertLessThanOrEqual(Set(drafting).count, 1, "Active composition keeps words still")
    }
    func testLiveSwahiliImmersionConversation() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01",
            ProcessInfo.processInfo.environment["VIPI_QA_LIVE_SW"]
                == "4ccee4cd1b9e79a60e018902af278e85bc34377c75162eef066960b6aa4d0e6e"
        else {
            throw XCTSkip("Frozen eight-turn protocol and owned peer required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light"]
        app.launch()
        dismissOptionalOffer(app)
        XCTAssertTrue(app.buttons["Your profile and settings"].waitForExistence(timeout: 30))
        app.buttons["Your profile and settings"].tap()
        app.buttons["language-settings-link"].tap()
        app.buttons["language-source-picker"].tap()
        XCTAssertTrue(app.buttons["English"].waitForExistence(timeout: 10))
        app.buttons["English"].tap()
        app.buttons["language-target-picker"].tap()
        let swahili = app.buttons["Swahili · Kiswahili"]
        for _ in 0..<4 {
            if swahili.exists && swahili.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(swahili.exists)
        swahili.tap()
        capture("live-sw-selected-language-availability")
        app.navigationBars.buttons.element(boundBy: 0).tap()
        app.navigationBars.buttons.element(boundBy: 0).tap()
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 15))
        friend.tap()
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 15))
        let incoming = [
            "I need water.", "Can you meet me after work?", "Do you want to listen to some music?",
            "Let's have lunch tomorrow."
        ]
        let outgoing = [
            "I am drinking coffee now.", "I will be home in twenty minutes.", "I like music.",
            "That sounds good. See you soon."
        ]
        print("VIPI_LIVE_SW_RECEIVER_READY " + ISO8601DateFormatter().string(from: Date()))
        for index in 0..<incoming.count {
            let original = app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", incoming[index]))
                .firstMatch
            XCTAssertTrue(
                original.waitForExistence(timeout: 150), "Original source face must remain recoverable without a tap")
            print("VIPI_LIVE_SW_RECEIVED_\(index * 2 + 1) " + ISO8601DateFormatter().string(from: Date()))
            capture("live-sw-received-\(index * 2 + 1)")
            if index == 0 {
                let paragraph = app.descendants(matching: .any).matching(
                    NSPredicate(format: "identifier == 'immersionText' AND label BEGINSWITH 'I need '")
                ).firstMatch
                XCTAssertTrue(paragraph.waitForExistence(timeout: 15))
                var samples: [[String: Any]] = [], previous = "", transitions = 0
                let deadline = Date().addingTimeInterval(29)
                while Date() < deadline {
                    let label = paragraph.label, frame = paragraph.frame
                    if label != previous {
                        if !previous.isEmpty { transitions += 1 }
                        capture("live-sw-water-phase-\(transitions)")
                        previous = label
                    }
                    samples.append([
                        "at": Date().timeIntervalSince1970, "label": label,
                        "x": Double(frame.minX), "y": Double(frame.minY), "width": Double(frame.width),
                        "height": Double(frame.height)
                    ])
                    Thread.sleep(forTimeInterval: 0.65)
                }
                let evidence = XCTAttachment(
                    data: try JSONSerialization.data(withJSONObject: samples, options: [.sortedKeys]),
                    uniformTypeIdentifier: "public.json")
                evidence.name = "live-sw-three-cycle-geometry"
                evidence.lifetime = .keepAlways
                add(evidence)
                XCTAssertGreaterThanOrEqual(transitions, 6)
                XCTAssertTrue(samples.contains { ($0["label"] as? String)?.contains("maji") == true })
                XCTAssertTrue(samples.contains { $0["label"] as? String == incoming[0] })
                let widths = samples.compactMap { $0["width"] as? Double },
                    heights = samples.compactMap { $0["height"] as? Double }
                XCTAssertLessThan((widths.max() ?? 0) - (widths.min() ?? 0), 0.5)
                XCTAssertLessThan((heights.max() ?? 0) - (heights.min() ?? 0), 0.5)
                // Use the direct speaker belonging to this incoming paragraph.
                // No word tap changes the currently visible speech faces.
                let frame = paragraph.frame
                let action = try XCTUnwrap(
                    app.buttons.matching(identifier: "messageListen").allElementsBoundByIndex
                        .filter { $0.frame.minY >= frame.maxY - 1 && $0.frame.minY < frame.maxY + 85 }
                        .min { $0.frame.minY < $1.frame.minY })
                XCTAssertEqual(action.label, "Play message")
                XCTAssertTrue(action.isEnabled && action.isHittable)
                action.tap()
                capture("live-sw-water-native-listen")
                Thread.sleep(forTimeInterval: 5)
            }
            input.tap()
            input.typeText(outgoing[index])
            app.buttons["message-send"].tap()
            print("VIPI_LIVE_SW_SENT_\(index * 2 + 2) " + ISO8601DateFormatter().string(from: Date()))
            capture("live-sw-sent-\(index * 2 + 2)")
        }
        print("VIPI_LIVE_SW_EXCHANGE_COMPLETE " + ISO8601DateFormatter().string(from: Date()))
        let tree = XCTAttachment(string: app.debugDescription)
        tree.name = "live-sw-final-accessibility"
        tree.lifetime = .keepAlways
        add(tree)
    }
    func testForegroundExchangeWithoutRefresh() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01",
            let sent = ProcessInfo.processInfo.environment["VIPI_QA_FOREGROUND_SEND"],
            let expected = ProcessInfo.processInfo.environment["VIPI_QA_FOREGROUND_TEXT"],
            sent.hasPrefix("Foreground iOS to Android "), expected.hasPrefix("Foreground Android to iOS "),
            sent.count < 160, expected.count < 160
        else { throw XCTSkip("Fresh owned-account exchange required") }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light"]
        app.launch()
        dismissOptionalOffer(app)
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 30))
        friend.tap()
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 15))
        XCTAssertFalse(app.staticTexts[sent].exists)
        XCTAssertFalse(app.staticTexts[expected].exists)
        let metadata = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'message-meta-'"))
        let previousIDs = metadata.allElementsBoundByIndex.map { $0.identifier }
        input.tap()
        input.typeText(sent)
        app.buttons["message-send"].tap()
        print("VIPI_FOREGROUND_SENT " + ISO8601DateFormatter().string(from: Date()))
        XCTAssertTrue(app.staticTexts[sent].waitForExistence(timeout: 15))
        capture("foreground-new-outgoing-message")
        print("VIPI_FOREGROUND_RECEIVER_READY")
        // No refresh, lifecycle change, navigation or subsequent local send.
        XCTAssertTrue(app.staticTexts[expected].waitForExistence(timeout: 120))
        let delivered = metadata.matching(
            NSPredicate(
                format: "NOT (identifier IN %@) AND (label == 'Delivered' OR label CONTAINS ' · Delivered')",
                previousIDs)
        ).firstMatch
        XCTAssertTrue(delivered.waitForExistence(timeout: 30))
        capture("foreground-bidirectional-delivered-without-refresh")
        print("VIPI_FOREGROUND_EXCHANGE_COMPLETE " + ISO8601DateFormatter().string(from: Date()))
    }
    func testReceiveForegroundWithoutRefresh() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01",
            let expected = ProcessInfo.processInfo.environment["VIPI_QA_FOREGROUND_TEXT"],
            expected.hasPrefix("Foreground Android to iOS "), expected.count < 160
        else {
            throw XCTSkip("A fresh explicit owned-account foreground exchange is required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light"]
        app.launch()
        dismissOptionalOffer(app)
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 30))
        friend.tap()
        XCTAssertTrue(app.buttons["message-send"].waitForExistence(timeout: 10))
        XCTAssertFalse(app.staticTexts[expected].exists, "Use a new message for this delivery proof")
        capture("foreground-chat-awaiting-new-message")
        // The peer sends only after this ready marker is observed. No pull to
        // refresh, relaunch, scene activation or local send follows this point.
        print("VIPI_FOREGROUND_RECEIVER_READY")
        XCTAssertTrue(app.staticTexts[expected].waitForExistence(timeout: 120))
        capture("foreground-message-arrived-without-refresh")
    }
    func testReportSelectedOriginalMessage() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01" else {
            throw XCTSkip("Owned staging identity required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-dark"]
        app.launch()
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 30))
        friend.tap()
        let original = "Coffee tomorrow? Sent from the Android conversation screen."
        let message = app.staticTexts[original]
        for _ in 0..<5 {
            if message.exists && message.isHittable { break }
            app.swipeDown()
        }
        XCTAssertTrue(message.waitForExistence(timeout: 10))
        message.press(forDuration: 1.2)
        XCTAssertTrue(app.buttons["Report message"].waitForExistence(timeout: 10))
        app.buttons["Report message"].tap()
        XCTAssertTrue(app.staticTexts["human-report-original"].waitForExistence(timeout: 10))
        XCTAssertEqual(app.staticTexts["human-report-original"].label, original)
        capture("ios-report-selected-original-dark")
        app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Reason'")).firstMatch.tap()
        app.buttons["Something else"].tap()
        app.swipeUp()
        app.buttons["human-report-submit"].tap()
        XCTAssertTrue(app.staticTexts["Report received"].waitForExistence(timeout: 20))
        capture("ios-report-received-dark")
        app.buttons["Done"].tap()
        XCTAssertTrue(app.textViews["message-input"].exists)
    }
    func testBundledLicenseTextIsAvailableOffline() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01" else {
            throw XCTSkip("Owned staging identity required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light"]
        app.launch()
        XCTAssertTrue(app.buttons["Your profile and settings"].waitForExistence(timeout: 30))
        app.buttons["Your profile and settings"].tap()
        app.swipeUp()
        XCTAssertTrue(app.buttons["Licenses and notices"].waitForExistence(timeout: 10))
        app.buttons["Licenses and notices"].tap()
        app.buttons["Vipi — GNU Affero General Public License v3"].tap()
        XCTAssertTrue(app.textViews.firstMatch.waitForExistence(timeout: 10))
        XCTAssertTrue((app.textViews.firstMatch.value as? String ?? "").contains("GNU AFFERO GENERAL PUBLIC LICENSE"))
        capture("ios-complete-license-text")
    }
    func testBackupNativeFilePicker() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01" else {
            throw XCTSkip("Owned staging identity required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light"]
        app.launch()
        dismissOptionalOffer(app)
        XCTAssertTrue(app.buttons["Your profile and settings"].waitForExistence(timeout: 30))
        app.buttons["Your profile and settings"].tap()
        XCTAssertTrue(
            app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "vqa_1107_ios01")).firstMatch
                .waitForExistence(timeout: 10))
        app.swipeUp()
        XCTAssertTrue(app.buttons["Chat backup"].waitForExistence(timeout: 10))
        app.buttons["Chat backup"].tap()
        let password = app.secureTextFields["history-password"]
        XCTAssertTrue(password.waitForExistence(timeout: 10))
        password.tap()
        password.typeText("Vipi public UI backup passphrase 2026")
        app.secureTextFields["history-password-confirm"].tap()
        app.secureTextFields["history-password-confirm"].typeText("Vipi public UI backup passphrase 2026")
        app.swipeUp()
        app.buttons["history-begin"].tap()
        XCTAssertTrue(
            app.navigationBars["Save to Files"].waitForExistence(timeout: 15) || app.buttons["Save"].exists
                || app.buttons["Move"].exists)
        capture("ios-backup-native-file-picker")
        let tree = XCTAttachment(string: app.debugDescription)
        tree.name = "backup-picker-accessibility"
        tree.lifetime = .keepAlways
        add(tree)
        XCTAssertTrue(app.buttons["Save"].isEnabled)
        app.buttons["Save"].tap()
        XCTAssertTrue(app.staticTexts["history-notice"].waitForExistence(timeout: 15))
        XCTAssertTrue(app.staticTexts["history-notice"].label.contains("was saved"))
        capture("ios-backup-saved")
        try restoreBackup(app)
    }
    func testReviewChatList() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"]?.hasPrefix("vqa_") == true else {
            throw XCTSkip("Controlled staging accounts must be explicitly prepared")
        }
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-appearance-light", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryL"
        ]
        app.launch()
        dismissOptionalOffer(app)
        XCTAssertTrue(app.navigationBars["Chats"].buttons["home-compose"].waitForExistence(timeout: 30))
        capture("ios-chat-list-light")
    }
    func testFindFriendComposeAndSend() throws {
        guard let peer = ProcessInfo.processInfo.environment["VIPI_QA_PEER"], peer.hasPrefix("vqa_") else {
            throw XCTSkip("Controlled staging accounts must be explicitly prepared")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-appearance-light", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryL"
        ]
        app.launch()
        dismissOptionalOffer(app)
        XCTAssertTrue(app.navigationBars["Chats"].buttons["home-compose"].waitForExistence(timeout: 30))
        capture("ios-chat-list-light")
        app.navigationBars["Chats"].buttons["home-compose"].tap()
        let username = app.textFields["Friend’s username"]
        XCTAssertTrue(username.waitForExistence(timeout: 5))
        username.tap()
        username.typeText(peer)
        capture("ios-find-friend-light")
        app.buttons["Find friend"].tap()
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 15))
        input.tap()
        input.typeText("Coffee tomorrow? Sent from the iOS conversation screen.")
        capture("ios-compose-light")
        app.buttons["message-send"].tap()
        XCTAssertTrue(
            app.staticTexts["Coffee tomorrow? Sent from the iOS conversation screen."].waitForExistence(timeout: 10))
        XCTAssertTrue(sentMetadata(app).waitForExistence(timeout: 15))
        capture("ios-conversation-light")
    }
    func testReopenExistingSentConversation() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"]?.hasPrefix("vqa_") == true else {
            throw XCTSkip("Controlled staging accounts must be explicitly prepared")
        }
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-appearance-light", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryL"
        ]
        app.launch()
        dismissOptionalOffer(app)
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 30))
        friend.tap()
        XCTAssertTrue(
            app.staticTexts["Coffee tomorrow? Sent from the iOS conversation screen."].waitForExistence(timeout: 15))
        capture("ios-existing-conversation-light")
        XCTAssertTrue(sentMetadata(app).waitForExistence(timeout: 15))
    }
    func testReceiveAndroidAndDarkConversation() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"]?.hasPrefix("vqa_") == true else {
            throw XCTSkip("Controlled staging accounts must be explicitly prepared")
        }
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-appearance-dark", "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryL"
        ]
        app.launch()
        dismissOptionalOffer(app)
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 30))
        friend.tap()
        XCTAssertTrue(
            app.staticTexts["Coffee tomorrow? Sent from the Android conversation screen."].waitForExistence(timeout: 20)
        )
        capture("ios-conversation-dark")
    }
    func testRestoreExistingSavedBackup() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_PEER"] == "vqa_1107_android01" else {
            throw XCTSkip("Owned staging identity required")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-appearance-light"]
        app.launch()
        XCTAssertTrue(app.buttons["Your profile and settings"].waitForExistence(timeout: 30))
        app.buttons["Your profile and settings"].tap()
        XCTAssertTrue(
            app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "vqa_1107_ios01")).firstMatch
                .waitForExistence(timeout: 10))
        app.swipeUp()
        app.buttons["Chat backup"].tap()
        try restoreBackup(app)
    }
    private func restoreBackup(_ app: XCUIApplication) throws {
        app.buttons["Restore backup"].tap()
        app.buttons["history-choose-file"].tap()
        let file = app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH 'Vipi chat backup '"))
            .firstMatch
        if !file.waitForExistence(timeout: 2) {
            app.tabBars.buttons["Browse"].tap()
            let local = app.descendants(matching: .any).matching(NSPredicate(format: "label == 'On My iPhone'"))
                .firstMatch
            if local.waitForExistence(timeout: 5) { local.tap() }
        }
        XCTAssertTrue(file.waitForExistence(timeout: 15))
        file.tap()
        XCTAssertTrue(app.secureTextFields["history-password"].waitForExistence(timeout: 10))
        app.secureTextFields["history-password"].tap()
        app.secureTextFields["history-password"].typeText("Vipi public UI backup passphrase 2026")
        app.swipeUp()
        app.buttons["history-begin"].tap()
        XCTAssertTrue(app.buttons["history-confirm-restore"].waitForExistence(timeout: 15))
        capture("ios-backup-restore-preview")
        app.buttons["history-confirm-restore"].tap()
        XCTAssertTrue(app.staticTexts["history-notice"].waitForExistence(timeout: 15))
        XCTAssertTrue(app.staticTexts["history-notice"].label.contains("already saved. Nothing was duplicated."))
        capture("ios-backup-restored-no-duplicates")
        app.terminate()
        app.launch()
        let friend = app.staticTexts["Vipi Android QA"].firstMatch
        XCTAssertTrue(friend.waitForExistence(timeout: 30))
        friend.tap()
        XCTAssertTrue(
            app.staticTexts["Coffee tomorrow? Sent from the Android conversation screen."].waitForExistence(timeout: 15)
        )
        capture("ios-backup-restored-chat-reopen")
    }
    private func dismissOptionalOffer(_ app: XCUIApplication) {
        if app.buttons["Not now"].waitForExistence(timeout: 3) { app.buttons["Not now"].tap() }
    }
    private func sentMetadata(_ app: XCUIApplication) -> XCUIElement {
        app.descendants(matching: .any).matching(
            NSPredicate(
                format:
                    "identifier BEGINSWITH 'message-meta-' AND (label == 'Sent' OR label == 'Delivered' OR label CONTAINS ' · Sent' OR label CONTAINS ' · Delivered')"
            )
        ).firstMatch
    }
    private func capture(_ name: String) {
        let attachment = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
    }
}

/// Actual BotConversationView and BotSession in the exact guarded QA bundle.
@MainActor final class BotJourneyTests: XCTestCase {
    func testKeyboardLocalReplyAndReopenWhileReplyIsPending() throws {
        continueAfterFailure = false
        let originalOrientation = XCUIDevice.shared.orientation
        XCUIDevice.shared.orientation = .portrait
        defer { XCUIDevice.shared.orientation = originalOrientation }
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-bot-ui-qa", "-vipi-appearance-light", "-vipi-source", "en", "-vipi-target", "es", "-vipi-density",
            "0"
        ]
        app.launch()
        defer { app.terminate() }
        let open = app.buttons["Open vBot"], proof = app.staticTexts["bot-qa-proof"]
        XCTAssertTrue(open.waitForExistence(timeout: 15))
        open.tap()
        let input = app.descendants(matching: .any).matching(identifier: "bot-message-input").firstMatch
        let send = app.buttons["bot-message-send"]
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        input.tap()
        input.typeText("Local draft before sending.")
        let keyboard = app.keyboards.firstMatch
        XCTAssertTrue(keyboard.waitForExistence(timeout: 5))
        let navigation = app.navigationBars["vBot"], back = navigation.buttons.element(boundBy: 0)
        let title = navigation.staticTexts["vBot"]
        for control in [input, send, title, back] {
            XCTAssertTrue(control.exists)
            if control.isEnabled { XCTAssertTrue(control.isHittable) }
            XCTAssertGreaterThan(control.frame.height, 0)
            XCTAssertTrue(app.frame.contains(control.frame))
            XCTAssertLessThanOrEqual(control.frame.maxY, keyboard.frame.minY + 1)
        }
        XCTAssertEqual(input.value as? String, "Local draft before sending.")
        XCTAssertTrue(send.isEnabled)
        capture(app, "bot-local-draft-keyboard-title-back-send")
        // Both orientations are declared by the app. Keep real multiline input,
        // its action, and the focused field above the actual software IME.
        let extra =
            "\nLandscape line two.\nLandscape line three.\nLandscape line four.\nLandscape line five.\nFinal landscape line."
        input.typeText(extra)
        var landscapeDraft = "Local draft before sending." + extra
        XCTAssertEqual(input.value as? String, landscapeDraft)
        XCUIDevice.shared.orientation = .landscapeLeft
        XCTAssertEqual(
            XCTWaiter.wait(
                for: [
                    XCTNSPredicateExpectation(
                        predicate: NSPredicate { _, _ in
                            app.frame.width > app.frame.height
                        }, object: app)
                ], timeout: 5), .completed)
        XCTAssertTrue(keyboard.waitForExistence(timeout: 5))
        let layout = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                input.frame.maxY <= keyboard.frame.minY + 1 && input.frame.minY >= navigation.frame.maxY - 1
            }, object: app)
        let settled = XCTWaiter.wait(for: [layout], timeout: 5)
        // Appending after rotation proves real typing remains at the document
        // end and restarts the native caret blink for retained visual evidence.
        input.typeText(" End.")
        landscapeDraft += " End."
        XCTAssertEqual(input.value as? String, landscapeDraft)
        capture(app, "bot-landscape-multiline-draft-native-keyboard")
        let geometry = XCTAttachment(
            data: try JSONSerialization.data(
                withJSONObject:
                    Dictionary(
                        uniqueKeysWithValues: [
                            ("screen", app), ("keyboard", keyboard), ("input", input), ("send", send),
                            ("navigation", navigation)
                        ].map { name, element in
                            let frame = element.frame
                            return (
                                name,
                                [
                                    "x": frame.minX, "y": frame.minY, "width": frame.width, "height": frame.height,
                                    "hittable": element.isHittable
                                ] as [String: Any]
                            )
                        }), options: [.sortedKeys]), uniformTypeIdentifier: "public.json")
        geometry.name = "bot-landscape-native-input-geometry"
        geometry.lifetime = .keepAlways
        add(geometry)
        try assertRenderedEndLine("Final landscape line. End.", in: input, app: app, keyboard: keyboard)
        XCTAssertEqual(
            settled, .completed, "Focused multiline composer must fit between native navigation and software keyboard")
        XCTAssertEqual(input.value as? String, landscapeDraft)
        for control in [input, send] {
            XCTAssertTrue(app.frame.contains(control.frame))
            XCTAssertGreaterThanOrEqual(control.frame.minY, navigation.frame.maxY - 1)
            XCTAssertLessThanOrEqual(control.frame.maxY, keyboard.frame.minY + 1)
        }
        XCTAssertTrue(input.isHittable)
        XCTAssertTrue(send.isEnabled)
        XCUIDevice.shared.orientation = .portrait
        XCTAssertEqual(
            XCTWaiter.wait(
                for: [
                    XCTNSPredicateExpectation(
                        predicate: NSPredicate { _, _ in
                            app.frame.height > app.frame.width
                        }, object: app)
                ], timeout: 5), .completed)
        input.tap()
        input.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: extra.count + " End.".count))
        XCTAssertEqual(input.value as? String, "Local draft before sending.")
        back.tap()
        XCTAssertTrue(open.waitForExistence(timeout: 5))
        XCTAssertTrue(proof.label.contains("posts=0"))
        open.tap()
        XCTAssertTrue(input.waitForExistence(timeout: 5))
        XCTAssertEqual(input.value as? String, "Local draft before sending.")
        XCTAssertFalse(app.buttons["Agree and start chatting"].exists)
        XCTAssertTrue(send.isEnabled)
        capture(app, "bot-local-draft-send-enabled")
        send.tap()
        let confirmed = message("Confirmed QA reply.", in: app)
        XCTAssertTrue(confirmed.waitForExistence(timeout: 8))
        XCTAssertTrue(confirmed.isHittable)
        capture(app, "bot-local-single-confirmed-reply")
        input.tap()
        input.typeText("Draft survives ordinary Back.")
        XCTAssertEqual(input.value as? String, "Draft survives ordinary Back.")
        back.tap()
        XCTAssertTrue(open.waitForExistence(timeout: 5))
        XCTAssertTrue(proof.label.contains("posts=1;completed=1"))
        app.buttons["Hold next reply"].tap()
        XCTAssertTrue(proof.label.contains("hold=true"))
        open.tap()
        XCTAssertTrue(input.waitForExistence(timeout: 5))
        XCTAssertEqual(input.value as? String, "Draft survives ordinary Back.")
        XCTAssertTrue(send.isEnabled)
        send.tap()
        XCTAssertTrue(message("Waiting for vBot", in: app).waitForExistence(timeout: 5))
        back.tap()
        XCTAssertTrue(open.waitForExistence(timeout: 5))
        XCTAssertTrue(proof.label.contains("posts=2;completed=1;pending=true"))
        capture(app, "bot-left-pending-request-without-account-disposal")
        open.tap()
        XCTAssertTrue(input.waitForExistence(timeout: 5))
        let pendingReply = message("Pending QA reply completed.", in: app)
        let lateReplyVisible = pendingReply.waitForExistence(timeout: 8)
        capture(app, "bot-returned-before-pending-reply-completed")
        back.tap()
        XCTAssertTrue(open.waitForExistence(timeout: 5))
        XCTAssertTrue(proof.label.contains("posts=2;completed=2;pending=false"))
        XCTAssertTrue(
            proof.label.contains("durableComplete=4"), "Both actual encrypted request/reply pairs must be complete")
        capture(app, "bot-durable-pairs-after-ordinary-navigation")
        XCTAssertTrue(
            lateReplyVisible,
            "The reopened conversation must display a reply that completed after ordinary Back and return")
        app.buttons["Finish Bot QA"].tap()
        XCTAssertTrue(app.staticTexts["Synthetic Bot conversation removed"].waitForExistence(timeout: 5))
    }
    /// Public XCUITest does not expose UITextInput's caret rect. Measure the
    /// actually rendered last line in the native screenshot instead; retain
    /// that same frame for independent caret/blink inspection.
    private func assertRenderedEndLine(
        _ endLine: String, in input: XCUIElement,
        app: XCUIApplication, keyboard: XCUIElement
    ) throws {
        let screenshot = XCUIScreen.main.screenshot()
        let frame = XCTAttachment(screenshot: screenshot)
        frame.name = "bot-landscape-final-line-and-native-caret"
        frame.lifetime = .keepAlways
        add(frame)
        let nativeImage = screenshot.image
        let image = try XCTUnwrap(nativeImage.cgImage)
        let orientation: CGImagePropertyOrientation
        switch nativeImage.imageOrientation {
        case .up: orientation = .up
        case .down: orientation = .down
        case .left: orientation = .left
        case .right: orientation = .right
        case .upMirrored: orientation = .upMirrored
        case .downMirrored: orientation = .downMirrored
        case .leftMirrored: orientation = .leftMirrored
        case .rightMirrored: orientation = .rightMirrored
        @unknown default:
            throw NSError(
                domain: "VipiScreenshot", code: 1,
                userInfo: [
                    NSLocalizedDescriptionKey:
                        "Unknown native screenshot orientation; glyph coordinates cannot be qualified"
                ])
        }
        let swapsAxes = [UIImage.Orientation.left, .right, .leftMirrored, .rightMirrored].contains(
            nativeImage.imageOrientation)
        let rasterWidth = CGFloat(swapsAxes ? image.height : image.width)
        let rasterHeight = CGFloat(swapsAxes ? image.width : image.height)
        let captureGeometry: [String: Any] = [
            "capture": "XCUIScreen.main.screenshot", "cg_width": image.width,
            "cg_height": image.height, "ui_image_orientation": nativeImage.imageOrientation.rawValue,
            "vision_orientation": orientation.rawValue, "ui_image_width": nativeImage.size.width,
            "ui_image_height": nativeImage.size.height, "oriented_raster_width": rasterWidth,
            "oriented_raster_height": rasterHeight, "native_window_width": app.frame.width,
            "native_window_height": app.frame.height
        ]
        let captureReceipt = XCTAttachment(
            data: try JSONSerialization.data(withJSONObject: captureGeometry, options: [.sortedKeys]),
            uniformTypeIdentifier: "public.json")
        captureReceipt.name = "bot-landscape-whole-screen-capture-geometry"
        captureReceipt.lifetime = .keepAlways
        add(captureReceipt)
        XCTAssertEqual(
            rasterWidth / rasterHeight, app.frame.width / app.frame.height, accuracy: 0.01,
            "Validate the complete orientation-aware native raster before mapping any glyph coordinates")
        let request = VNRecognizeTextRequest()
        request.recognitionLevel = .accurate
        request.usesLanguageCorrection = false
        request.recognitionLanguages = ["en-US"]
        try VNImageRequestHandler(cgImage: image, orientation: orientation, options: [:]).perform([request])
        let observed = try XCTUnwrap(
            request.results?.compactMap { observation -> CGRect? in
                guard let candidate = observation.topCandidates(1).first, candidate.confidence >= 0.8,
                    let range = candidate.string.range(of: endLine),
                    let glyphs = try? candidate.boundingBox(for: range)
                else { return nil }
                let box = glyphs.boundingBox
                return CGRect(
                    x: app.frame.minX + box.minX * app.frame.width,
                    y: app.frame.minY + (1 - box.maxY) * app.frame.height,
                    width: box.width * app.frame.width, height: box.height * app.frame.height)
            }.first, "The full final typed visual line must actually render; field existence alone is insufficient")
        let measured = XCTAttachment(
            data: try JSONSerialization.data(
                withJSONObject: [
                    "method":
                        "Orientation-aware Vision OCR on validated whole-screen XCUIScreenshot; normalized glyph box mapped to native app coordinates",
                    "line": endLine, "x": observed.minX, "y": observed.minY, "width": observed.width,
                    "height": observed.height,
                    "keyboard_top": keyboard.frame.minY, "native_full_draft_verified": true,
                    "caret_rect_exposed_by_public_xcuitest": false,
                    "caret_evidence": "same retained native screenshot after actual append"
                ], options: [.sortedKeys]), uniformTypeIdentifier: "public.json")
        measured.name = "bot-landscape-rendered-final-line-geometry"
        measured.lifetime = .keepAlways
        add(measured)
        XCTAssertGreaterThanOrEqual(
            observed.height, UIFont.preferredFont(forTextStyle: .body).capHeight * 0.85,
            "A clipped fragment of the final line cannot qualify as fully rendered")
        XCTAssertTrue(input.frame.insetBy(dx: -1, dy: -1).contains(observed))
        XCTAssertLessThanOrEqual(observed.maxY, keyboard.frame.minY - 1)
    }
    private func message(_ text: String, in app: XCUIApplication) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", text)).firstMatch
    }
    private func capture(_ app: XCUIApplication, _ name: String) {
        let screenshot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        screenshot.name = name
        screenshot.lifetime = .keepAlways
        add(screenshot)
        let hierarchy = XCTAttachment(string: app.debugDescription)
        hierarchy.name = name + "-hierarchy"
        hierarchy.lifetime = .keepAlways
        add(hierarchy)
    }
}

/// Real app routing and controls; only auth exchange and server are local. The
/// test never supplies a session/profile/message directly to the app model.
@MainActor final class FirstMonthRootTests: XCTestCase {
    func testPolishedFriendChatKeepsViewportAndHasAccessibleOneTapModeAndStates() throws {
        try checkJourney(
            largest: false, reading: "en-zh", fullTranslation: true, invitation: true, immersionModes: true,
            chatPolish: true)
    }
    func testChangePracticeLanguageFromChatsPersistsAndKeepsDraft() throws {
        try checkJourney(largest: false, reading: "en-zh", inboxReview: "language-populated")
    }
    func testArabicInboxCentersTheLanguageAndMirrorsTheWordmark() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-preview-home", "-vipi-target", "pt", "-AppleLanguages", "(ar)", "-AppleLocale", "ar_SA"
        ]
        app.launch()
        defer { app.terminate() }
        let picker = app.buttons["inbox-practice-language"]
        XCTAssertTrue(picker.waitForExistence(timeout: 12))
        let bar = app.navigationBars.firstMatch
        let mark = app.images["inbox-wordmark"]
        let language = Locale(identifier: "ar").localizedString(forLanguageCode: "pt")
        XCTAssertEqual(picker.value as? String, language)
        XCTAssertEqual(picker.frame.midX, bar.frame.midX, accuracy: 2)
        XCTAssertGreaterThan(mark.frame.midX, picker.frame.midX)
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.name = "inbox-language-rtl"
        screenshot.lifetime = .keepAlways
        add(screenshot)
        print("VIPI_INBOX_LANGUAGE rtl viewport=\(bar.frame) picker=\(picker.frame) mark=\(mark.frame)")
        picker.tap()
        XCTAssertTrue(app.searchFields.firstMatch.waitForExistence(timeout: 6))
    }
    func testCompactInboxLanguageCanChangeAndCancel() throws {
        try checkJourney(largest: false, reading: "en-zh", inboxReview: "language-populated", constrainedHeader: true)
    }
    func testLargestInboxLanguageCanChangeAndCancel() throws {
        try checkJourney(largest: true, reading: "en-zh", inboxReview: "language-populated")
    }
    func testWideChatHeaderKeepsBothTitlesAndKeyboard() throws {
        try checkJourney(
            largest: false, reading: "en-zh", fullTranslation: true,
            invitation: true, immersionModes: true, headerReview: true)
    }
    func testCompactHostingWidthKeepsBothActionsAndDraft() throws {
        try checkJourney(
            largest: false, reading: "en-zh", fullTranslation: true,
            invitation: true, immersionModes: true, headerReview: true, constrainedHeader: true)
    }
    func testLongContactAndLargestTypeKeepBothCompactActions() throws {
        try checkJourney(
            largest: true, reading: "en-zh", fullTranslation: true,
            invitation: true, immersionModes: true, headerReview: true)
    }
    func testReplyNotificationNativeOptInPreservesKeyboard() throws {
        try checkJourney(
            largest: false, reading: "en-zh", fullTranslation: true, invitation: true, notificationOptIn: true)
    }
    func testVisibleImmersionPickerReversesFullAndIncrementalInOrdinaryFriendChat() throws {
        try checkJourney(
            largest: false, reading: "en-zh", fullTranslation: true, invitation: true, immersionModes: true)
    }
    /// Native marketing pixels from controlled screenshot data, never model proof.
    func testComposeRoutesFromChats() throws {
        try checkJourney(largest: false, inboxReview: "compose-routes-populated")
    }
    func testLegacyRelaySavesLocalDraftAndExplainsContactPrivacy() throws {
        try checkJourney(largest: false, inboxReview: "compose-draft-populated")
    }
    func testSingleComposeActionFromEmptyChats() throws {
        try checkJourney(largest: false, inboxReview: "compose-routes-empty")
    }
    func testComposeRoutesFromChatsAtAccessibilityType() throws {
        try checkJourney(largest: true, inboxReview: "compose-routes-populated")
    }
    func testScreenSpotsAtStandardType() throws { try checkJourney(largest: false, inboxReview: "spots-populated") }
    func testScreenSpotsAtCompactHeight() throws {
        try checkJourney(largest: false, inboxReview: "spots-compact-populated")
    }
    func testScreenSpotsAtNight() throws {
        try checkJourney(largest: false, dark: true, inboxReview: "spots-populated")
    }
    func testScreenSpotsAtAccessibilityType() throws { try checkJourney(largest: true, inboxReview: "spots-populated") }

    func testSavedFriendSearchAndVoluntaryPhoneInvitationAtActualRoot() throws {
        try checkJourney(largest: false, inboxReview: "friends-populated")
    }

    func testInvitationSurvivesInterruptedEnrollmentAndRequiresExplicitFindAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, invitation: true)
    }
    func testFriendOversizedDraftHasVisibleReasonAndReopensExactlyAtActualRoot() throws {
        try checkJourney(
            largest: ProcessInfo.processInfo.environment["VIPI_DRAFT_BOUNDARY_LARGEST"] == "true", reading: "en-zh",
            fullTranslation: true, copyOriginal: true, draftBoundary: true)
    }
    func testBotOversizedDraftHasVisibleReasonAndReopensExactlyAtActualRoot() throws {
        try checkJourney(
            largest: ProcessInfo.processInfo.environment["VIPI_DRAFT_BOUNDARY_LARGEST"] == "true", reading: "en-zh",
            fullTranslation: true, copyOriginal: true, copyBot: true, draftBoundary: true)
    }
    func testBackupExplainsInvalidPassphrasesAndCancelsNativeExportAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, backupValidation: true)
    }
    func testLargestBackupExplainsInvalidPasswordsAndCancelsNativeExportAtActualRoot() throws {
        try checkJourney(largest: true, reading: "en-zh", fullTranslation: true, backupValidation: true)
    }
    func testSystemNotificationReturnsFromSettingsToChatsWithoutLosingMessages() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, notificationNavigation: true)
    }
    private func checkSystemNotification(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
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
    private func checkBackupValidation(in app: XCUIApplication, largest: Bool, evidence: @escaping () -> [String: Any])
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

    private func checkDraftBoundary(in app: XCUIApplication, bot: Bool, evidence: @escaping () -> [String: Any]) throws
    {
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
    func testNaturalCoffeeFriendMarketingReadingHeldMeaningAndScriptAtActualRoot() throws {
        guard ProcessInfo.processInfo.environment["VIPI_NATURAL_MARKETING_CAPTURE"] == "true" else {
            throw XCTSkip("Selected isolated marketing capture only")
        }
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, marketing: true)
    }
    func testPendingFriendTranslationManualAndAutoplayCancelAcrossBothLanguagePickersAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, pendingPair: true)
    }
    func testFriendCopyOriginalPreservesNativeComposerAndStopsAudioAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, copyOriginal: true)
    }
    func testBotCopyOriginalPreservesNativeComposerAndStopsAudioAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, copyOriginal: true, copyBot: true)
    }
    /// Controlled SDK result lifecycle through real auth/Signal/vault/Friend and
    /// production native pickers. This is explicitly not SDK translation quality.
    private func checkPendingPairAtActualRoot(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
        let originals = ["Can we have coffee together after work tomorrow?", "Your private message arrived."]
        let practices = ["هل يمكننا شرب القهوة معًا بعد العمل غدًا؟", "وصلت رسالتك الخاصة."]
        let meanings = ["Peut-on prendre un café ensemble après le travail demain ?", "Ton message privé est arrivé."]
        let oldPractices = ["明天下班后我们能一起喝咖啡吗？", "你的私人消息已送达。"]
        let draft = "Keep this unsent draft: cafe\u{301} 👩🏽‍💻."
        func hash(_ value: String) -> String {
            SHA256.hash(data: Data(value.utf8)).map { String(format: "%02x", $0) }.joined()
        }
        func pending() -> [String: Any] { evidence()["pending_pair"] as? [String: Any] ?? [:] }
        func playback() -> [String: Any] { pending()["playback"] as? [String: Any] ?? [:] }
        func wait(_ why: String, _ body: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in body() }, object: app)],
                    timeout: 20), .completed, why)
        }
        func capture(_ phase: String) throws {
            let item = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: evidence(), options: .sortedKeys),
                uniformTypeIdentifier: "public.json")
            item.name = "pending-pair-" + phase + "-proof"
            item.lifetime = .keepAlways
            add(item)
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = "pending-pair-" + phase
            image.lifetime = .keepAlways
            add(image)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "pending-pair-" + phase + "-hierarchy"
            tree.lifetime = .keepAlways
            add(tree)
        }
        func faces() -> [XCUIElement] {
            app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex.filter {
                $0.isHittable
            }
        }
        func chooseLanguage(_ name: String) {
            // LanguageDownloadView pushes its real ScrollView selection screen;
            // it is not the onboarding Form's collection/menu geometry.
            let choices = app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", name))
            let scroll = app.scrollViews.firstMatch
            XCTAssertTrue(scroll.waitForExistence(timeout: 5))
            for _ in 0..<12 {
                let item = choices.firstMatch, bar = app.navigationBars.firstMatch
                var viewport = scroll.frame.intersection(app.frame)
                if bar.exists {
                    let bottom = viewport.maxY
                    viewport.origin.y = max(viewport.minY, bar.frame.maxY)
                    viewport.size.height = max(0, bottom - viewport.minY)
                }
                if item.exists, item.isHittable, viewport.contains(CGPoint(x: item.frame.midX, y: item.frame.midY)) {
                    XCTAssertEqual(choices.count, 1)
                    item.tap()
                    return
                }
                XCTAssertGreaterThan(viewport.height, 60)
                let origin = app.coordinate(withNormalizedOffset: .zero), bounds = app.frame
                origin.withOffset(CGVector(dx: viewport.midX - bounds.minX, dy: viewport.maxY - bounds.minY - 24))
                    .press(
                        forDuration: 0.05,
                        thenDragTo: origin.withOffset(
                            CGVector(dx: viewport.midX - bounds.minX, dy: viewport.minY - bounds.minY + 24)))
            }
            XCTFail("Expected language must be reachable in the actual production selection ScrollView")
        }
        // No background/foreground shortcut here: it would legitimately stop
        // autoplay before we tested the pending-owner lifetime.
        wait("Two real message translations reached the held provider and exact task capture") {
            pending()["held_calls"] as? Int == 2 && (pending()["retained_task_ids"] as? [String])?.count == 2
                && !(playback()["automatic_id"] as? String ?? "").isEmpty && playback()["enabled"] as? Bool == true
        }
        XCTAssertEqual(pending()["controlled_provider"] as? Bool, true)
        let storedTexts = try XCTUnwrap(evidence()["texts"] as? [String])
        let storedIDs = try XCTUnwrap(evidence()["ids"] as? [String])
        XCTAssertEqual(storedTexts.count, 2)
        XCTAssertEqual(storedTexts.map(hash).sorted(), originals.map(hash).sorted())
        let fingerprints = try XCTUnwrap(pending()["envelope_fingerprints"] as? [String: String])
        XCTAssertEqual(fingerprints.count, 2)
        func assertUnchanged() {
            XCTAssertEqual((evidence()["texts"] as? [String])?.map(hash), storedTexts.map(hash))
            XCTAssertEqual(evidence()["ids"] as? [String], storedIDs)
            XCTAssertEqual(hash(evidence()["draft"] as? String ?? ""), hash(draft))
            XCTAssertEqual(pending()["envelope_fingerprints"] as? [String: String], fingerprints)
            XCTAssertEqual(evidence()["peer_decryptions"] as? Int, 1)
            XCTAssertEqual((evidence()["accepted_ids"] as? [String])?.count, 1)
            XCTAssertEqual(evidence()["unexpected"] as? Int, 0)
        }
        let retainedIDs = Set(try XCTUnwrap(pending()["retained_task_ids"] as? [String]).map { $0.lowercased() })
        XCTAssertEqual(retainedIDs, Set(storedIDs.map { $0.lowercased() }))
        let outgoing = try XCTUnwrap((evidence()["accepted_ids"] as? [String])?.first)
        XCTAssertEqual((playback()["automatic_id"] as? String)?.lowercased(), outgoing.lowercased())
        let speechBefore = try XCTUnwrap(evidence()["speech_inputs"] as? Int)
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        XCTAssertTrue(input.exists)
        input.tap()
        input.typeText(draft)
        wait("Exact durable draft is saved before changing either language") {
            hash(evidence()["draft"] as? String ?? "") == hash(draft)
        }
        try dismissKeyboardByNativeDrag(in: app, phase: "pending-pair-before-manual")
        wait("Actual interactive drag hid the onscreen keyboard") { self.visibleKeyboardFrame(in: app).isEmpty }
        let incoming = app.staticTexts.matching(NSPredicate(format: "label == %@", originals[1])).firstMatch
        XCTAssertTrue(incoming.exists && incoming.isHittable)
        incoming.tap()
        wait("Real message tap created a manual request while the automatic runner is still suspended") {
            let manual = playback()["pending_manual_id"] as? String ?? ""
            return !manual.isEmpty && manual.lowercased() != outgoing.lowercased()
                && playback()["enabled"] as? Bool == true && playback()["manual_task_present"] as? Bool == true
                && playback()["automatic_task_present"] as? Bool == true
        }
        XCTAssertEqual(evidence()["speech_inputs"] as? Int, speechBefore, "Neither held message may start speech")
        XCTAssertEqual((pending()["task_results"] as? [[String: Any]])?.count, 0)
        XCTAssertEqual(pending()["retained_playback_kinds"] as? [String], ["automatic", "manual"])
        try capture("01-old-translation-manual-and-autoplay-pending")
        let release = app.buttons["pending-pair-release"]
        addTeardownBlock { @MainActor in
            // Release the owned non-cooperative SDK boundary even on assertion
            // failure; the existing outer teardown then erases only its fixture.
            if app.state == .runningForeground && release.exists && release.isEnabled { release.tap() }
        }
        app.buttons["conversation-options"].tap()
        let languages = app.buttons["conversation-languages"]
        XCTAssertTrue(languages.waitForExistence(timeout: 5))
        languages.tap()
        let source = app.buttons["language-source-picker"], target = app.buttons["language-target-picker"]
        XCTAssertTrue(source.waitForExistence(timeout: 5))
        XCTAssertTrue(target.exists)
        XCTAssertTrue(source.label.contains("English"))
        XCTAssertTrue(target.label.contains("Chinese"))
        target.tap()
        chooseLanguage("Arabic")
        wait("Production target picker commits en to ar and closes the old owner while its provider is still held") {
            pending()["known"] as? String == "en" && pending()["practice"] as? String == "ar"
                && pending()["old_owner_closed"] as? Bool == true && pending()["held_calls"] as? Int == 2
        }
        XCTAssertTrue(target.label.contains("Arabic"))
        try capture("02-practice-picker-committed-with-old-provider-held")
        source.tap()
        chooseLanguage("French")
        wait("Production source picker commits the new known-language direction") {
            pending()["known"] as? String == "fr" && pending()["practice"] as? String == "ar"
                && (pending()["current_owner_pair"] as? [String: String]) == ["source": "fr", "target": "ar"]
        }
        XCTAssertTrue(source.label.contains("French"))
        XCTAssertTrue(target.label.contains("Arabic"))
        try capture("03-both-native-picker-values")
        app.navigationBars["Your languages"].buttons.element(boundBy: 0).tap()
        XCTAssertTrue(app.navigationBars["Alex"].waitForExistence(timeout: 5))
        wait("New-pair full translations render before releasing old results") {
            faces().count == 2 && input.value as? String == draft
        }
        XCTAssertEqual(pending()["held_calls"] as? Int, 2)
        XCTAssertEqual((pending()["task_results"] as? [[String: Any]])?.count, 0)
        XCTAssertEqual(playback()["enabled"] as? Bool, false)
        XCTAssertEqual(playback()["pending_manual_id"] as? String, "")
        XCTAssertEqual(pending()["active_message"] as? String, "")
        assertUnchanged()
        try capture("04-returned-new-pair-old-results-still-held")
        XCTAssertTrue(release.exists && release.isEnabled)
        release.tap()
        wait("Exact retained old Tasks finish cancelled with no value after actual provider release") {
            guard let results = pending()["task_results"] as? [[String: Any]], results.count == 2,
                let playbackResults = pending()["playback_task_results"] as? [[String: Any]],
                playbackResults.count == 2,
                let calls = pending()["calls"] as? [[String: Any]]
            else { return false }
            let oldCalls = calls.filter {
                $0["target"] as? String == "zh"
                    && [hash(originals[0]), hash(originals[1])].contains($0["text_sha256"] as? String ?? "")
            }
            return results.allSatisfy {
                $0["completed"] as? Bool == true && $0["cancelled"] as? Bool == true
                    && $0["has_value"] as? Bool == false
            } && oldCalls.count == 2 && oldCalls.allSatisfy { $0["returned"] as? Bool == true }
                && Set(playbackResults.compactMap { $0["kind"] as? String }) == Set(["automatic", "manual"])
                && playbackResults.allSatisfy { $0["completed"] as? Bool == true && $0["cancelled"] as? Bool == true }
        }
        let settled = try XCTUnwrap(pending()["task_results"] as? [[String: Any]])
        XCTAssertEqual(Set(settled.compactMap { $0["id"] as? String }.map { $0.lowercased() }), retainedIDs)
        XCTAssertTrue(settled.allSatisfy { $0["source"] as? String == "en" && $0["target"] as? String == "zh" })
        // Observe beyond the real delayed-single-tap interval, not just the
        // immediate release frame. These counts include all prior speech events.
        let quietUntil = Date().addingTimeInterval(1)
        wait("Post-release observation interval completed") { Date() >= quietUntil }
        XCTAssertEqual(
            evidence()["speech_inputs"] as? Int, speechBefore,
            "No stale manual/automatic input, even after deferred dispatch")
        XCTAssertEqual(pending()["active_message"] as? String, "")
        let cache = try XCTUnwrap(pending()["cache"] as? [[String: Any]])
        XCTAssertFalse(
            cache.contains { $0["source"] as? String == "en" && $0["target"] as? String == "zh" },
            "Late old result must not write encrypted derivative cache")
        let newCache = cache.filter { $0["source"] as? String == "fr" && $0["target"] as? String == "ar" }
        XCTAssertEqual(newCache.count, 2)
        XCTAssertEqual(Set(newCache.compactMap { $0["original_sha256"] as? String }), Set(originals.map(hash)))
        func assertNoStaleNativeFace() throws {
            let recorded = try XCTUnwrap(evidence()["controlled_native_faces"] as? [[String: Any]])
            let originalHashes = Set(originals.map(hash)), staleHashes = Set(oldPractices.map(hash))
            XCTAssertFalse(
                recorded.contains {
                    originalHashes.contains($0["original_sha256"] as? String ?? "")
                        && staleHashes.contains($0["displayed_sha256"] as? String ?? "")
                },
                "No transient old Chinese face may have painted, even if it disappeared before a screenshot")
        }
        assertUnchanged()
        try assertNoStaleNativeFace()
        try capture("05-old-tasks-complete-no-stale-cache-or-audio")
        try XCTUnwrap(faces().first).doubleTap()
        wait("Actual full native practice faces use the new Arabic target") {
            Set(faces().map(\.label)) == Set(practices)
        }
        for old in oldPractices { XCTAssertFalse(faces().contains { $0.label == old }) }
        try XCTUnwrap(faces().first).press(forDuration: 0.8)
        wait("Actual hold uses new French meaning rather than old English authored text") {
            guard let recorded = evidence()["controlled_native_faces"] as? [[String: Any]] else { return false }
            return zip(originals, meanings).allSatisfy { original, meaning in
                recorded.contains {
                    $0["showing_meaning"] as? Bool == true && $0["original_sha256"] as? String == hash(original)
                        && $0["displayed_sha256"] as? String == hash(meaning)
                }
            }
        }
        wait("Release restores the same new-pair practice faces") { Set(faces().map(\.label)) == Set(practices) }
        XCTAssertEqual(evidence()["speech_inputs"] as? Int, speechBefore, "Script and hold do not create playback")
        try capture("06-new-arabic-script-and-french-meaning-observed")
        let playedBefore = try XCTUnwrap(evidence()["speech_played"] as? Int)
        let newReply = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier == 'immersionText' AND label == %@", practices[1])
        ).firstMatch
        XCTAssertTrue(newReply.isHittable)
        newReply.tap()
        wait("New manual request uses full Arabic practice text, not held old Chinese or meaning French") {
            guard let last = evidence()["speech_last_input"] as? [String: Any],
                let inputs = last["inputs"] as? [[String: Any]]
            else { return false }
            return evidence()["speech_inputs"] as? Int == speechBefore + 1 && inputs.count == 1
                && inputs[0]["language"] as? String == "ar" && inputs[0]["sha256"] as? String == hash(practices[1])
        }
        wait("Actual new-pair playback reaches the existing native completion observation") {
            guard let last = evidence()["speech_last_output"] as? [String: Any] else { return false }
            return evidence()["speech_played"] as? Int == playedBefore + 1
                && last["callback"] as? String == "dataPlayedBack" && (last["node_sample_time"] as? Double ?? 0) > 0
                && last["engine_running"] as? Bool == true
        }
        XCTAssertEqual(evidence()["speech_inputs"] as? Int, speechBefore + 1)
        XCTAssertEqual(
            hash(input.value as? String ?? ""), hash(draft), "Actual returned editor retains exact authored draft bytes"
        )
        assertUnchanged()
        try assertNoStaleNativeFace()
        try capture("07-complete-originals-draft-new-practice-audio")
        let latest = try XCTUnwrap(newCache.first { $0["original_sha256"] as? String == hash(originals[1]) })
        let previewText: String
        switch latest["reading_status"] as? String {
        case "available":
            previewText = try XCTUnwrap(latest["practice_reading"] as? String)
            XCTAssertFalse(previewText.isEmpty)
        case "notNeeded":
            previewText = try XCTUnwrap(latest["practice_text"] as? String)
            XCTAssertFalse(previewText.isEmpty)
        case "unavailable": previewText = String(localized: "Reading guide unavailable.")
        default:
            XCTFail("Completed Home preview requires explicit derivative reading metadata")
            return
        }
        let callsBeforeHome = (evidence()["controlled_translation_inputs"] as? [String] ?? []).count
        app.navigationBars["Alex"].buttons["BackButton"].tap()
        let preview = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS %@", previewText)
        ).firstMatch
        wait("Actual Home uses only the newly selected account/pair cache face after old work completes") {
            preview.exists && preview.isHittable
        }
        XCTAssertFalse(preview.label.contains(originals[1]))
        XCTAssertFalse(oldPractices.contains { preview.label.contains($0) })
        XCTAssertEqual((evidence()["controlled_translation_inputs"] as? [String] ?? []).count, callsBeforeHome)
        assertUnchanged()
        try capture("08-home-preview-current-pair-no-old-result")
        app.staticTexts["Alex"].firstMatch.tap()
        wait("Home to chat preserves exact draft and completed owner") {
            input.exists && hash(input.value as? String ?? "") == hash(draft)
        }
        XCTAssertEqual((evidence()["controlled_translation_inputs"] as? [String] ?? []).count, callsBeforeHome)
        assertUnchanged()
    }

    private func checkTouchCopy(in app: XCUIApplication, bot: Bool, evidence: @escaping () -> [String: Any]) throws {
        let input = app.descendants(matching: .any).matching(identifier: bot ? "bot-message-input" : "message-input")
            .firstMatch
        let draft = "Unsent draft keep selection."
        let title = bot ? "vBot" : "Alex"
        let options = app.buttons[bot ? "vBot options" : "conversation-options"]
        let originals =
            bot
            ? [
                "Original Bot request: cafe\u{301} 👩🏽‍💻\nSecond line.",
                "Original Bot reply: keep this exact text.", "Saved Bot reply without report receipt."
            ]
            : [
                "Can we have coffee together after work tomorrow?", "Your private message arrived.",
                "Imported original: cafe\u{301} 👩🏽‍💻\nSecond line."
            ]
        func wait(_ reason: String, _ body: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in body() }, object: app)],
                    timeout: 15), .completed, reason)
        }
        func proof() -> [String: Any] {
            let prefix = "copy-original-proof|"
            let item = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", prefix))
                .firstMatch
            guard item.exists, let data = String(item.identifier.dropFirst(prefix.count)).data(using: .utf8),
                let value = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
            else { return [:] }
            return value
        }
        func selection() -> [[String: Any]] { proof()["selection"] as? [[String: Any]] ?? [] }
        func selectedRange() -> [Int] {
            guard let value = selection().first(where: { $0["text"] as? String == draft }),
                let start = value["start"] as? Int, let end = value["end"] as? Int
            else { return [] }
            return [start, end]
        }
        func anchors() -> [(String, CGRect)] {
            app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex
                .filter { $0.isHittable && $0.frame.height > 0 }.map { ($0.label, $0.frame) }
        }
        func openCopy() {
            wait("Copy entry has an attached current conversation anchor and native editor") {
                proof()["anchor_window_attached"] as? Bool == true
                    && proof()["anchor_window_foreground"] as? Bool == true
                    && proof()["anchor_editor_present"] as? Bool == true
            }
            let captureBefore = proof()["capture_revision"] as? Int ?? -1
            XCTAssertGreaterThanOrEqual(captureBefore, 0)
            XCTAssertTrue(options.isHittable)
            options.tap()
            let action = app.buttons["copy-original-picker"]
            XCTAssertTrue(action.waitForExistence(timeout: 5))
            action.tap()
            XCTAssertTrue(app.buttons["copy-original-cancel"].waitForExistence(timeout: 5))
            wait("This exact menu opening captured a fresh pre-menu snapshot") {
                (proof()["capture_revision"] as? Int ?? -1) > captureBefore
            }
            XCTAssertEqual(
                proof()["menu_signal_attached"] as? Bool, true, "Native menu presentation signal must be bound")
            XCTAssertTrue(
                ["native-menu-current-touch", "native-menu-before-presentation"].contains(
                    proof()["capture_stage"] as? String ?? ""),
                "Current menu presentation, never old touch-only/action fallback, must own the capture")
            XCTAssertGreaterThanOrEqual(
                proof()["captured_timeline_scrolls"] as? Int ?? 0, 1,
                "Capture must identify this conversation timeline, not just the composer")
            wait("Copy must turn autoplay OFF and stop actual rendering/playback") {
                proof()["autoplay"] as? Bool == false && proof()["active_message"] as? String == ""
                    && !["playing", "rendering"].contains(proof()["speech_state"] as? String ?? "")
            }
        }
        func choose(_ original: String) {
            let choice = app.buttons.matching(
                NSPredicate(format: "identifier BEGINSWITH 'copy-original-choice-' AND label == %@", original)
            ).firstMatch
            // Native List can put early originals offscreen; bounded scroll only
            // inside this chooser, never an empty matching-element equality.
            for _ in 0..<4 {
                if choice.exists && choice.isHittable { break }
                app.swipeDown()
            }
            XCTAssertTrue(choice.exists)
            XCTAssertTrue(choice.isHittable)
            choice.tap()
            wait("Chosen immutable original is on the actual pasteboard") {
                proof()["clipboard"] as? String == original
            }
        }
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        wait("Current Friend/Bot Copy context is attached before editing") {
            proof()["anchor_window_attached"] as? Bool == true && proof()["anchor_window_foreground"] as? Bool == true
                && proof()["anchor_editor_present"] as? Bool == true
                && (proof()["anchor_timeline_scrolls"] as? Int ?? 0) > 0
        }
        input.tap()
        input.typeText(draft)
        XCTAssertEqual(input.value as? String, draft)
        // Ordinary navigation hides the keyboard without changing the draft.
        app.navigationBars[title].buttons.element(boundBy: 0).tap()
        app.staticTexts[title].firstMatch.tap()
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        wait("Reopened conversation reattaches its own Copy anchor") {
            proof()["anchor_window_attached"] as? Bool == true && proof()["anchor_editor_present"] as? Bool == true
        }
        wait("Reopened draft has the software keyboard hidden") {
            self.visibleKeyboardFrame(in: app).isEmpty && proof()["keyboard_visible"] as? Bool == false
        }
        // Cancel before any Copy proves the explicitly owned synthetic sentinel
        // survives. No preexisting clipboard content is read by this fixture.
        let initialInputs = evidence()["speech_inputs"] as? Int ?? -1
        XCTAssertGreaterThanOrEqual(initialInputs, 0)
        app.buttons["chat-autoplay-toggle"].tap()
        wait("Header autoplay was actually enabled before Copy") { proof()["autoplay"] as? Bool == true }
        openCopy()
        app.buttons["copy-original-cancel"].tap()
        XCTAssertEqual(
            evidence()["speech_inputs"] as? Int, initialInputs,
            "Enabling autoplay and opening Copy must not play history")
        wait("Initial Cancel restores native layout") { proof()["holding_layout"] as? Bool == false }
        XCTAssertEqual(proof()["clipboard"] as? String, "Vipi owned simulator Copy sentinel — no customer text")
        for keyboardVisible in [false, true] {
            if keyboardVisible {
                input.tap()
                XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
                wait("The native keyboard actually intersects the app before selection") {
                    !self.visibleKeyboardFrame(in: app).isEmpty && proof()["keyboard_visible"] as? Bool == true
                }
                input.press(forDuration: 1)
                let selectAll = app.menuItems["Select All"].firstMatch
                XCTAssertTrue(selectAll.waitForExistence(timeout: 5))
                selectAll.tap()
                wait("Actual native editor has a noncollapsed selected range") {
                    selectedRange() == [0, draft.utf16.count]
                }
            }
            XCTAssertEqual(proof()["keyboard_visible"] as? Bool, keyboardVisible)
            XCTAssertEqual(input.value as? String, draft)
            let beforeRange = selectedRange()
            XCTAssertEqual(beforeRange.count, 2)
            let beforeAnchors = anchors()
            XCTAssertFalse(beforeAnchors.isEmpty, "A real visible message anchor is required")
            XCTAssertEqual(proof()["autoplay"] as? Bool, false)
            let audible = app.descendants(matching: .any).matching(identifier: "immersionText").allElementsBoundByIndex
                .first { $0.isHittable }
            try XCTUnwrap(audible).tap()
            wait("Autoplay OFF still permits actual manual practice audio") {
                let active = proof()["active_message"] as? String ?? ""
                return proof()["speech_state"] as? String == "playing" && !active.isEmpty
                    && (evidence()["speech_last_input"] as? [String: Any])?["message_id"] as? String == active
            }
            let stoppedCount = evidence()["speech_inputs"] as? Int ?? -1
            XCTAssertGreaterThanOrEqual(stoppedCount, 1)
            openCopy()
            XCTAssertEqual(
                evidence()["speech_inputs"] as? Int, stoppedCount, "No new playback intent during picker opening")
            // This interval includes picker interaction and dismissal; assert
            // that cancelled work never starts late, rather than sampling only
            // a final stopped state after audio could have played unnoticed.
            choose(originals[0])
            wait("Native composer and keyboard restore after Copy") {
                proof()["holding_layout"] as? Bool == false && proof()["keyboard_visible"] as? Bool == keyboardVisible
            }
            XCTAssertEqual(proof()["restore_outcome"] as? String, "complete")
            XCTAssertEqual(proof()["captured_keyboard_visible"] as? Bool, keyboardVisible)
            XCTAssertEqual(
                !visibleKeyboardFrame(in: app).isEmpty, keyboardVisible,
                "Copy restores the actual onscreen keyboard state")
            XCTAssertEqual(input.value as? String, draft)
            XCTAssertEqual(selectedRange(), beforeRange)
            let afterAnchors = anchors()
            XCTAssertEqual(afterAnchors.map { $0.0 }, beforeAnchors.map { $0.0 })
            XCTAssertEqual(afterAnchors.count, beforeAnchors.count)
            for (before, after) in zip(beforeAnchors, afterAnchors) {
                XCTAssertEqual(after.1.minY, before.1.minY, accuracy: 1)
                XCTAssertEqual(after.1.height, before.1.height, accuracy: 1)
            }
            openCopy()
            app.buttons["copy-original-cancel"].tap()
            wait("Cancel restores without a clipboard write") { proof()["holding_layout"] as? Bool == false }
            XCTAssertEqual(proof()["clipboard"] as? String, originals[0])
            XCTAssertEqual(input.value as? String, draft)
            XCTAssertEqual(selectedRange(), beforeRange)
            XCTAssertEqual(proof()["keyboard_visible"] as? Bool, keyboardVisible)
            XCTAssertEqual(
                !visibleKeyboardFrame(in: app).isEmpty, keyboardVisible,
                "Cancel preserves actual onscreen keyboard state")
            let silent = XCTNSPredicateExpectation(
                predicate: NSPredicate { _, _ in
                    (evidence()["speech_inputs"] as? Int ?? -1) != stoppedCount
                        || proof()["active_message"] as? String != ""
                }, object: app)
            silent.isInverted = true
            XCTAssertEqual(
                XCTWaiter.wait(for: [silent], timeout: 2), .completed,
                "No cancelled manual audio may restart after Copy/Cancel")
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = "copy-original-\(bot ? "bot" : "friend")-keyboard-\(keyboardVisible)"
            png.lifetime = .keepAlways
            add(png)
        }
        // All loaded roles/history must be offered; report restrictions remain
        // separate. This checks real authored Unicode, not translated display.
        for original in originals {
            openCopy()
            choose(original)
        }
        options.tap()
        app.buttons["report-message-picker"].tap()
        let reported = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'report-message-choice-'"))
        wait("Actual report chooser has loaded eligible originals") { reported.count > 0 }
        XCTAssertEqual(reported.count, 1)
        XCTAssertEqual(reported.firstMatch.label, originals[1])
        XCTAssertFalse(
            reported.allElementsBoundByIndex.contains { $0.label == originals[0] || $0.label == originals[2] })
        app.buttons["Cancel"].tap()
    }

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
    func testCardlessAccessSeparateBotAndExpiredHistoryAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, plansReview: true)
    }
    func testLargestCardlessAccessSeparateBotAndExpiredHistoryAtActualRoot() throws {
        try checkJourney(largest: true, reading: "en-zh", fullTranslation: true, plansReview: true)
    }
    func testOnboardingInterruptedSignInFreeMonthAndExpiredIncomingSurviveRelaunch() throws {
        try checkJourney(largest: false)
    }
    func testLargestTypeOnboardingAndExpiredIncomingRemainAccessible() throws {
        try checkJourney(largest: true)
    }
    func testMarkedPinyinInActualPrivateConversation() throws {
        try checkJourney(largest: false, reading: "en-zh")
    }
    func testArabicSourceInActualPrivateConversationDark() throws {
        try checkJourney(largest: false, reading: "ar-en", dark: true)
    }
    /// Navigate production screens from a real enrolled root. Only the service
    /// account and first-month clock are controlled. No store transaction is
    /// created; this qualifies access/copy/navigation, not store checkout.
    private func checkSecurityNumber(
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

    private func checkCardlessPlans(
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

    private func checkFullPracticeTranslation(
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
    private func visibleKeyboardFrame(in app: XCUIApplication) -> CGRect {
        let keyboard = app.keyboards.firstMatch
        return keyboard.exists ? keyboard.frame.intersection(app.frame) : .null
    }
    private func dismissKeyboardByNativeDrag(in app: XCUIApplication, phase: String) throws {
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
    private func checkDeferredCueAfterMessages(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws
    {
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

    private func captureNaturalCoffeeFriend(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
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

    private func checkPolishedChatModes(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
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

    private func checkPolishedChatViewport(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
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
    private func checkConversationWaterScene(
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
            "Opaque actual native paragraph pixels stay fixed while water moves")
        let viewport = CGRect(
            x: 4, y: app.navigationBars.firstMatch.frame.maxY + 8, width: app.frame.width - 8,
            height: input.frame.minY - app.navigationBars.firstMatch.frame.maxY - 16)
        XCTAssertGreaterThan(viewport.height, 0)
        XCTAssertNotEqual(try pixels(before, viewport), try pixels(after, viewport), "Actual decorative scene moves")
        let sample = XCTAttachment(screenshot: after)
        sample.name = "motion-03-stationary-foreground-moving-water"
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
    private func checkJourney(
        largest: Bool, reading: String? = nil, dark: Bool = false, fullTranslation: Bool = false,
        settingsInvite: Bool = false, copyOriginal: Bool = false, copyBot: Bool = false, cueLifecycle: Bool = false,
        pendingPair: Bool = false, marketing: Bool = false, draftBoundary: Bool = false, invitation: Bool = false,
        backupValidation: Bool = false, notificationNavigation: Bool = false, plansReview: Bool = false,
        securityReview: Bool = false, immersionModes: Bool = false, chatPolish: Bool = false,
        notificationOptIn: Bool = false, inboxReview: String? = nil, motionReview: Bool = false,
        whileOpenPreview: Bool = false, headerReview: Bool = false, constrainedHeader: Bool = false
    ) throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned isolated first-month root only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        if plansReview {
            XCTAssertTrue(
                fullTranslation && reading == "en-zh" && !settingsInvite && !copyOriginal && !cueLifecycle
                    && !pendingPair && !marketing && !draftBoundary && !invitation && !backupValidation
                    && !notificationNavigation)
        }
        let systemTypeDiagnostic = ProcessInfo.processInfo.environment["VIPI_SYSTEM_TYPE_DIAGNOSTIC"] == "true"
        let settingsSystemType = ProcessInfo.processInfo.environment["VIPI_SETTINGS_SYSTEM_TYPE"] == "true"
        if settingsSystemType {
            XCTAssertTrue(settingsInvite, "System-category qualification only owns the existing Settings methods")
        }
        let settingsInteractionOnly = ProcessInfo.processInfo.environment["VIPI_SETTINGS_INTERACTION_ONLY"] == "true"
        if settingsInteractionOnly {
            XCTAssertTrue(
                settingsInvite && settingsSystemType,
                "Interaction-only mode owns exactly the two actual-system-category Settings methods")
        }
        let liveRun = ProcessInfo.processInfo.environment["VIPI_SETTINGS_LIVE_RUN"]
        let liveNonce = ProcessInfo.processInfo.environment["VIPI_SETTINGS_LIVE_NONCE"]
        if settingsInteractionOnly && !largest {
            XCTAssertNil(liveRun, "The normal interaction method requests no OS transition")
        }
        var liveDirectory: URL?
        if let liveRun {
            guard settingsSystemType, settingsInvite, (!largest || settingsInteractionOnly), liveRun.count == 3,
                liveRun.allSatisfy(\.isNumber),
                let liveNonce, UUID(uuidString: liveNonce) != nil
            else { throw NSError(domain: "OwnedSettingsLiveType", code: 1) }
            let directory = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
                .appendingPathComponent("vipi-settings-live-" + liveRun, isDirectory: true)
            guard !FileManager.default.fileExists(atPath: directory.path) else {
                throw NSError(domain: "OwnedSettingsLiveType", code: 2)
            }
            try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
            let owner: [String: Any] = ["run": liveRun, "nonce": liveNonce]
            try JSONSerialization.data(withJSONObject: owner, options: .sortedKeys).write(
                to: directory.appendingPathComponent("owner.json"), options: .atomic)
            liveDirectory = directory
            addTeardownBlock { @MainActor in
                let bytes = try Data(contentsOf: directory.appendingPathComponent("owner.json"))
                let current = try XCTUnwrap(JSONSerialization.jsonObject(with: bytes) as? [String: Any])
                XCTAssertEqual(current["run"] as? String, liveRun)
                XCTAssertEqual(current["nonce"] as? String, liveNonce)
                let children = try FileManager.default.contentsOfDirectory(
                    at: directory, includingPropertiesForKeys: [.isSymbolicLinkKey])
                guard current["run"] as? String == liveRun, current["nonce"] as? String == liveNonce,
                    Set(children.map(\.lastPathComponent)).isSubset(of: ["owner.json", "request.json", "ack.json"]),
                    try children.allSatisfy({
                        try $0.resourceValues(forKeys: [.isSymbolicLinkKey]).isSymbolicLink != true
                    })
                else {
                    XCTFail("Preserve unexpected live-category runner state")
                    return
                }
                try FileManager.default.removeItem(at: directory)
            }
        }
        // Observe actual app/scene/window categories through the existing DEBUG
        // proof, including the explicitly requested largest-type run. This does
        // not substitute a SwiftUI environment or create a Settings fixture.
        if settingsInvite { app.launchEnvironment["VIPI_SYSTEM_TYPE_DIAGNOSTIC"] = "true" }
        if systemTypeDiagnostic {
            // One existing normal en-zh root journey only; the native controller
            // owns verifying/restoring the simulator's actual Large preference.
            XCTAssertFalse(largest)
            XCTAssertEqual(reading, "en-zh")
            XCTAssertFalse(dark)
            app.launchEnvironment["VIPI_SYSTEM_TYPE_DIAGNOSTIC"] = "true"
        }
        var arguments = [
            "-vipi-first-month-root-qa", dark ? "-vipi-appearance-dark" : "-vipi-appearance-light",
            "-vipi-density", reading == nil ? "0.25" : "0.75", "-readingPace", "balanced"
        ]
        if !systemTypeDiagnostic && !settingsSystemType {
            arguments += [
                "-UIPreferredContentSizeCategoryName",
                largest ? "UICTContentSizeCategoryAccessibilityXXXL" : "UICTContentSizeCategoryL"
            ]
        }
        if let reading {
            let prefix = try XCTUnwrap(ProcessInfo.processInfo.environment["VIPI_READING_TRACE_PREFIX"])
            XCTAssertTrue(prefix.count == 2 && prefix.allSatisfy(\.isNumber))
            arguments += [
                "-vipi-first-month-reading-probe", reading, "-vipi-live-immersion-state",
                prefix + (largest ? "3" : reading == "en-zh" ? "1" : "2")
            ]
        }
        if fullTranslation { arguments += ["-vipi-full-translation-sdk-qa"] }
        if constrainedHeader { arguments += ["-vipi-compact-header-window-qa"] }
        if headerReview && largest { arguments += ["-vipi-long-header-contact-qa"] }
        if draftBoundary { arguments += ["-vipi-draft-boundary-root-qa"] }
        if invitation { arguments += ["-vipi-invitation-root-qa", "-vipi-incremental-invitation-qa"] }
        if immersionModes { arguments += ["-vipi-immersion-mode-qa"] }
        if chatPolish {
            arguments += ["-vipi-chat-polish-qa"]
            if reading == nil, let prefix = ProcessInfo.processInfo.environment["VIPI_READING_TRACE_PREFIX"] {
                XCTAssertTrue(prefix.count == 2 && prefix.allSatisfy(\.isNumber))
                arguments += ["-vipi-live-immersion-state", prefix + "1"]
            }
        }
        if inboxReview?.hasSuffix("populated") == true { arguments += ["-vipi-inbox-populated-qa"] }
        if inboxReview?.hasPrefix("compose-routes-") == true { arguments += ["-vipi-group-directory-qa"] }
        if inboxReview?.hasPrefix("spots-") == true { arguments += ["-vipi-illustration-groups-qa"] }
        if marketing {
            XCTAssertTrue(
                fullTranslation && reading == "en-zh" && !largest && !dark && !copyOriginal && !settingsInvite
                    && !cueLifecycle && !pendingPair)
            arguments += ["-vipi-marketing-root-qa"]
        }
        if pendingPair {
            XCTAssertTrue(
                fullTranslation && reading == "en-zh" && !largest && !copyOriginal && !settingsInvite && !cueLifecycle)
            arguments += ["-vipi-pending-pair-root-qa"]
        }
        if cueLifecycle {
            XCTAssertTrue(fullTranslation && !copyOriginal && !settingsInvite && !largest)
            arguments += ["-vipi-first-cue-root-qa"]
        }
        if copyOriginal {
            guard ProcessInfo.processInfo.environment["VIPI_COPY_CLIPBOARD_ISOLATED"] == "true" else {
                throw XCTSkip(
                    "Native owner must preserve host clipboard ownership and isolate owned Simulator pasteboard sync first"
                )
            }
            app.launchEnvironment["VIPI_COPY_CLIPBOARD_ISOLATED"] = "true"
            arguments += ["-vipi-copy-original-root-qa"]
        }
        app.launchArguments = arguments + ["-vipi-welcome"]
        launchPortraitApp(app)
        addTeardownBlock { @MainActor in
            if app.state == .runningForeground || app.state == .runningBackground {
                let png = XCTAttachment(screenshot: app.screenshot())
                png.name = "first-month-original-before-cleanup"
                png.lifetime = .keepAlways
                self.add(png)
                let tree = XCTAttachment(string: app.debugDescription)
                tree.name = "first-month-original-tree-before-cleanup"
                tree.lifetime = .keepAlways
                self.add(tree)
            }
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
            let item = XCTAttachment(
                data: (try? JSONSerialization.data(withJSONObject: result, options: [.sortedKeys])) ?? Data(),
                uniformTypeIdentifier: "public.json")
            item.name = "first-month-" + phase
            item.lifetime = .keepAlways
            add(item)
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = "first-month-" + phase
            png.lifetime = .keepAlways
            add(png)
            XCTAssertEqual(result["unexpected"] as? Int, 0)
            XCTAssertEqual(result["purchase_ready"] as? Bool, false)
            if !copyOriginal { XCTAssertEqual(result["bot_active"] as? Bool, false) }
            return result
        }
        func reveal(
            _ element: XCUIElement, hit: CGVector? = nil,
            scrollContainer: XCUIElement? = nil, navigationBar: XCUIElement? = nil
        ) {
            let scroll =
                scrollContainer
                ?? (app.scrollViews.firstMatch.exists ? app.scrollViews.firstMatch : app.collectionViews.firstMatch)
            for _ in 0..<20 {
                var viewport = (scroll.exists ? scroll.frame : app.frame).intersection(app.frame)
                let bar = scroll.otherElements.matching(NSPredicate(format: "label BEGINSWITH 'Vertical scroll bar'"))
                    .firstMatch
                if bar.exists && bar.frame.height > 0 {
                    viewport.origin.y = max(viewport.minY, bar.frame.minY)
                    viewport.size.height = min(scroll.frame.maxY, bar.frame.maxY) - viewport.minY
                }
                if let navigationBar, navigationBar.exists {
                    let bottom = viewport.maxY
                    viewport.origin.y = max(viewport.minY, navigationBar.frame.maxY)
                    viewport.size.height = max(0, bottom - viewport.minY)
                }
                for obstruction in [app.keyboards.firstMatch, app.otherElements["SystemInputAssistantView"].firstMatch]
                where obstruction.exists {
                    if obstruction.frame.height > 0 {
                        viewport.size.height = max(0, min(viewport.maxY, obstruction.frame.minY) - viewport.minY)
                    }
                }
                // SwiftUI Form is a native collection view and creates its
                // offscreen cells lazily. Scroll naturally toward a missing
                // below-fold control instead of failing before it can appear.
                let frame =
                    element.exists ? element.frame : CGRect(x: viewport.minX, y: viewport.maxY + 1, width: 1, height: 1)
                let target = CGPoint(
                    x: frame.minX + frame.width * (hit?.dx ?? 0.5), y: frame.minY + frame.height * (hit?.dy ?? 0.5))
                // Pinned onboarding actions are legitimately outside the scroll
                // viewport. Native hittability suffices for ordinary controls;
                // the large labelled toggle needs its actual switch hit point.
                let requiresScrollPoint = hit != nil || scrollContainer != nil
                if element.exists && element.isHittable && app.frame.contains(target)
                    && (!requiresScrollPoint || viewport.contains(target))
                {
                    return
                }
                guard scroll.exists, viewport.height > 0 else { break }
                let down = target.y < viewport.minY
                let origin = app.coordinate(withNormalizedOffset: .zero)
                // Gesture in the blank edge, not a selectable native word or
                // the keyboard covered by AX's oversized ScrollView rectangle.
                let start = origin.withOffset(
                    CGVector(dx: viewport.minX + 12, dy: viewport.minY + viewport.height * (down ? 0.35 : 0.75)))
                let end = origin.withOffset(
                    CGVector(dx: viewport.minX + 12, dy: viewport.minY + viewport.height * (down ? 0.75 : 0.35)))
                start.press(forDuration: 0.01, thenDragTo: end, withVelocity: .fast, thenHoldForDuration: 0)
            }
            XCTFail("Actual native control hit point must be reachable before interaction")
        }
        func retainSystemType(_ phase: String, requireLarge: Bool) {
            guard systemTypeDiagnostic else { return }
            let requestedAt = ProcessInfo.processInfo.systemUptime
            if requireLarge {
                // Require a new existing proof sample, not a pre-audit cached
                // category. Missing/stale proof is a diagnostic failure.
                let fresh = XCTNSPredicateExpectation(
                    predicate: NSPredicate { _, _ in
                        guard let value = proof()["system_type_diagnostic"] as? [String: Any],
                            let sampled = value["sample_uptime"] as? Double
                        else { return false }
                        return sampled >= requestedAt
                    }, object: evidence)
                XCTAssertEqual(XCTWaiter.wait(for: [fresh], timeout: 5), .completed, phase)
            }
            let value = proof()["system_type_diagnostic"] as? [String: Any] ?? [:]
            let observedAt = ProcessInfo.processInfo.systemUptime
            var record: [String: Any] = [
                "stage": phase, "requires_large": requireLarge,
                "observed_uptime": observedAt, "sample": value,
                "sampling":
                    "Existing app proof refreshes every 0.5 seconds; callback reads latest published sample, not synchronous UIKit traits."
            ]
            if let sampled = value["sample_uptime"] as? Double {
                record["sample_age_seconds"] = observedAt - sampled
            }
            let bytes = try? JSONSerialization.data(withJSONObject: record, options: [.sortedKeys])
            XCTAssertNotNil(bytes, "System type evidence must serialize")
            if let bytes {
                let item = XCTAttachment(data: bytes, uniformTypeIdentifier: "public.json")
                item.name = "first-month-system-type-" + phase
                item.lifetime = .keepAlways
                add(item)
            }
            XCTAssertFalse(value.isEmpty, "Actual app category proof must be present")
            // Audits may deliberately change type size. Only the boundaries
            // assert Large; callbacks preserve observed categories without forcing.
            guard requireLarge else { return }
            let large = UIContentSizeCategory.large.rawValue
            XCTAssertEqual(value["application_category"] as? String, large, phase)
            XCTAssertEqual(value["argument_override_present"] as? Bool, false, phase)
            let scenes = value["scenes"] as? [[String: Any]] ?? []
            let active = scenes.filter { $0["foreground_active"] as? Bool == true }
            XCTAssertFalse(active.isEmpty, "A real foreground app scene must be observed")
            var visibleWindows = 0
            for scene in active {
                XCTAssertEqual(scene["category"] as? String, large, phase)
                for window in scene["windows"] as? [[String: Any]] ?? []
                where
                    window["is_hidden"] as? Bool == false && (window["alpha"] as? Double ?? 0) > 0
                    && window["has_root"] as? Bool == true && (window["width"] as? Double ?? 0) > 0
                    && (window["height"] as? Double ?? 0) > 0
                {
                    visibleWindows += 1
                    XCTAssertEqual(window["category"] as? String, large, phase)
                }
            }
            XCTAssertGreaterThan(visibleWindows, 0, "Do not pass on an empty window inventory")
        }
        func audit(_ phase: String) throws {
            retainSystemType(phase + "-before", requireLarge: true)
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = "first-month-audit-" + phase
            png.lifetime = .keepAlways
            add(png)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "first-month-native-tree-" + phase
            tree.lifetime = .keepAlways
            add(tree)
            var rectangles: [String: [String: Double]] = [:]
            for (key, element) in [
                ("primary_label", app.buttons["home-compose"].staticTexts["New"].firstMatch),
                ("primary_button", app.buttons["home-compose"].firstMatch),
                ("notification", app.buttons["Notify me when friends reply"].firstMatch)
            ] where element.exists {
                let frame = element.frame
                rectangles[key] = ["x": frame.minX, "y": frame.minY, "width": frame.width, "height": frame.height]
            }
            let geometry = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: rectangles, options: [.sortedKeys]),
                uniformTypeIdentifier: "public.json")
            geometry.name = "first-month-native-geometry-" + phase
            geometry.lifetime = .keepAlways
            add(geometry)
            // Preserve every raw native issue and continue the actual journey.
            // Only the exact three investigated Dynamic Type false positives
            // below are handled; unavailable execution still throws normally.
            let previous = continueAfterFailure
            continueAfterFailure = true
            defer {
                retainSystemType(phase + "-after", requireLarge: true)
                continueAfterFailure = previous
            }
            var issueIndex = 0
            try app.performAccessibilityAudit { issue in
                issueIndex += 1
                let suffix = phase + "-" + String(issueIndex)
                retainSystemType(suffix + "-callback", requireLarge: false)
                let data = XCTAttachment(string: String(describing: issue))
                data.name = "first-month-audit-issue-" + phase
                data.lifetime = .keepAlways
                self.add(data)
                var details: [String: Any] = [
                    "audit_type": issue.auditType.rawValue,
                    "compact_description": issue.compactDescription,
                    "detailed_description": issue.detailedDescription,
                    "element": NSNull()
                ]
                if let element = issue.element {
                    var native: [String: Any] = ["exists": element.exists]
                    if element.exists {
                        let frame = element.frame
                        native["identifier"] = element.identifier
                        native["label"] = element.label
                        native["type"] = element.elementType.rawValue
                        native["frame"] = [
                            "x": frame.minX, "y": frame.minY, "width": frame.width, "height": frame.height
                        ]
                        native["debug_description"] = element.debugDescription
                    }
                    details["element"] = native
                }
                // Apple permits individually investigated issue/element
                // adjudication (WWDC23/10035, 09:34). These same Settings labels
                // scaled from 14 to 53 and back to 17 points, with complete paint
                // and native pixel geometry at all 12 public OS categories in
                // one live view. Evidence summary
                // SHA68f85abe7f2820f29d3696e4dc3aab6e5e52a22b0a3c596e19d5db3b4570008e.
                // Never apply this to another phase/type/label/null element.
                var investigatedDynamicType = false
                if settingsInvite, settingsSystemType, !largest,
                    phase.hasPrefix("full-message-settings-"), app.navigationBars["Settings"].exists,
                    issue.auditType == .dynamicType,
                    issue.compactDescription == "Dynamic Type font sizes are partially unsupported",
                    let element = issue.element, element.exists, element.elementType == .staticText,
                    ["Notifications", "Subscriptions", "Chat backup"].contains(element.label)
                {
                    let actual = app.collectionViews.firstMatch.buttons[element.label].staticTexts[element.label]
                        .firstMatch
                    investigatedDynamicType =
                        actual.exists && actual.label == element.label && actual.frame == element.frame
                }
                details["adjudicated_exact_investigated_dynamic_type"] = investigatedDynamicType
                if investigatedDynamicType {
                    details["adjudication_evidence_sha256"] =
                        "68f85abe7f2820f29d3696e4dc3aab6e5e52a22b0a3c596e19d5db3b4570008e"
                }
                if let bytes = try? JSONSerialization.data(withJSONObject: details, options: [.sortedKeys]) {
                    let record = XCTAttachment(data: bytes, uniformTypeIdentifier: "public.json")
                    record.name = "first-month-audit-api-" + suffix
                    record.lifetime = .keepAlways
                    self.add(record)
                } else {
                    XCTFail("Native audit diagnostic could not be serialized")
                }
                // The audit may scroll a Form. Retain the issue-time state as
                // well as the pre-audit screenshot, including handled issues.
                let image = XCTAttachment(screenshot: app.screenshot())
                image.name = "first-month-audit-callback-" + suffix
                image.lifetime = .keepAlways
                self.add(image)
                let tree = XCTAttachment(string: app.debugDescription)
                tree.name = "first-month-audit-callback-tree-" + suffix
                tree.lifetime = .keepAlways
                self.add(tree)
                return investigatedDynamicType
            }
        }
        func chooseNativeLanguage(_ name: String) {
            let search = app.searchFields.firstMatch
            XCTAssertTrue(search.waitForExistence(timeout: 10), "Expanded languages use native searchable navigation")
            search.tap()
            search.typeText(name)
            let item = app.buttons.matching(
                NSPredicate(format: "label == %@ OR label BEGINSWITH %@", name, name + " ·")
            ).firstMatch
            XCTAssertTrue(item.waitForExistence(timeout: 5))
            XCTAssertTrue(item.isHittable, "Filtered language must remain reachable above the native keyboard")
            XCTAssertGreaterThanOrEqual(item.frame.height, 44 - 0.000001)
            let image = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            image.name = "first-month-native-language-search-" + name
            image.lifetime = .keepAlways
            add(image)
            item.tap()
        }
        if invitation {
            app.open(try XCTUnwrap(URL(string: "co.fallsoft.vipi://invite/alex")))
            _ = observe("invitation-retained-at-welcome-before-auth") {
                $0["invitation_username"] as? String == "alex" && $0["friend_username_lookups"] as? Int == 0
            }
        }
        let start = app.buttons["mambo-continue"]
        XCTAssertTrue(start.waitForExistence(timeout: 10))
        let brand = XCTAttachment(screenshot: app.screenshot())
        brand.name = "native-approved-wordmark-onboarding-" + (dark ? "dark" : "light")
        brand.lifetime = .keepAlways
        add(brand)
        reveal(start)
        start.tap()
        let speaking = app.buttons["mambo-known-language"]
        XCTAssertTrue(speaking.waitForExistence(timeout: 10))
        reveal(speaking)
        speaking.tap()
        let sourceName = reading == "ar-en" ? "Arabic" : "English"
        chooseNativeLanguage(sourceName)
        XCTAssertTrue((speaking.value as? String)?.hasPrefix(sourceName) == true)
        let learning = app.buttons["mambo-target-language"]
        let targetName = reading == "ar-en" ? "English" : reading == "en-zh" ? "Chinese" : "Spanish"
        reveal(learning)
        learning.tap()
        let pickerImage = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        pickerImage.name = "first-month-native-learning-picker-" + (reading ?? "en-es")
        pickerImage.lifetime = .keepAlways
        add(pickerImage)
        chooseNativeLanguage(targetName)
        XCTAssertTrue((learning.value as? String)?.hasPrefix(targetName) == true)
        let pairImage = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        pairImage.name = "first-month-native-selected-languages-" + (reading ?? "en-es")
        pairImage.lifetime = .keepAlways
        add(pairImage)
        let proceed = app.buttons["mambo-continue"]
        reveal(proceed)
        XCTAssertTrue(proceed.isEnabled)
        proceed.tap()
        XCTAssertTrue(app.staticTexts["mambo-shallow-title"].waitForExistence(timeout: 10))
        XCTAssertTrue(
            app.descendants(matching: .any).matching(identifier: "mambo-message-bubble").firstMatch.waitForExistence(
                timeout: 20))
        let shallowContinue = app.buttons["mambo-continue"]
        reveal(shallowContinue)
        shallowContinue.tap()
        XCTAssertTrue(app.staticTexts["mambo-deep-title"].waitForExistence(timeout: 10))
        let deepContinue = app.buttons["mambo-continue"]
        reveal(deepContinue)
        deepContinue.tap()
        XCTAssertTrue(app.staticTexts["mambo-listen-title"].waitForExistence(timeout: 10))
        let listenContinue = app.buttons["mambo-continue"]
        reveal(listenContinue)
        listenContinue.tap()
        XCTAssertTrue(app.staticTexts["mambo-invite-title"].waitForExistence(timeout: 10))
        let inviteContinue = app.buttons["mambo-invite-continue"]
        reveal(inviteContinue)
        inviteContinue.tap()
        XCTAssertTrue(app.staticTexts["mambo-privacy-title"].waitForExistence(timeout: 10))
        let finish = app.buttons["mambo-start"]
        reveal(finish)
        finish.tap()
        XCTAssertTrue(app.staticTexts["Create an account to chat with friends."].waitForExistence(timeout: 10))
        XCTAssertFalse(
            app.switches.firstMatch.exists,
            "The one required agreement belongs to first Vipi profile creation, not every sign-in")
        // XCUI frame subtraction can represent an exact44pt target as
        // 43.99999999999994. One millionth of a point absorbs only numeric
        // noise, while still rejecting a shortfall of even one physical pixel.
        let minimumLegalTarget: CGFloat = 44 - 0.000001
        for title in ["Terms of Service", "Privacy Policy"] {
            let link = app.buttons[title].firstMatch
            XCTAssertTrue(link.exists)
            XCTAssertGreaterThanOrEqual(link.frame.width, minimumLegalTarget)
            XCTAssertGreaterThanOrEqual(link.frame.height, minimumLegalTarget)
        }
        let signIn = app.buttons["mambo-create-account"]
        reveal(signIn)
        XCTAssertTrue(signIn.isEnabled && signIn.isHittable)
        signIn.tap()
        let pending = observe("native-sign-in-journal-before-interruption") {
            $0["auth_launches"] as? Int == 1 && $0["pending_auth"] as? Bool == true && $0["session"] as? Bool == false
                && $0["profiles"] as? Int == 0
        }
        let callback = try XCTUnwrap(URL(string: try XCTUnwrap(pending["callback"] as? String)))
        let startsBeforeInterruption = try XCTUnwrap(pending["starts"] as? Int)
        app.terminate()
        app.launchArguments = arguments
        app.launch()
        _ = observe("fresh-process-pending-journal-retained") {
            $0["starts"] as? Int == startsBeforeInterruption + 1 && $0["pending_auth"] as? Bool == true
                && $0["session"] as? Bool == false
        }
        app.open(callback)
        let name = app.textFields["profile-name"]
        XCTAssertTrue(name.waitForExistence(timeout: 20))
        _ = observe("native-profile-form-before-input") {
            $0["profiles"] as? Int == 0 && $0["registrations"] as? Int == 0 && $0["session"] as? Bool == true
        }
        let profileName = marketing ? "Alex" : "First Month QA"
        reveal(name)
        name.tap()
        name.typeText(profileName)
        XCTAssertEqual(name.value as? String, profileName)
        let username = app.textFields["profile-username"]
        reveal(username)
        username.tap()
        username.typeText("firstmonth_qa")
        XCTAssertEqual(username.value as? String, "firstmonth_qa")
        let profileTerms = app.switches["profile-accept-terms"]
        let create = app.buttons["profile-submit"]
        XCTAssertEqual(profileTerms.value as? String, "0")
        XCTAssertFalse(create.isEnabled, "Valid fields must not waive the explicit profile agreement")
        _ = observe("valid-profile-held-until-explicit-agreement") {
            $0["profiles"] as? Int == 0 && $0["registrations"] as? Int == 0
        }
        reveal(profileTerms, hit: CGVector(dx: 0.9, dy: 0.5))
        profileTerms.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
        XCTAssertEqual(profileTerms.value as? String, "1")
        for title in ["Terms", "Privacy"] {
            let link = app.buttons[title].firstMatch
            XCTAssertGreaterThanOrEqual(link.frame.width, minimumLegalTarget)
            XCTAssertGreaterThanOrEqual(link.frame.height, minimumLegalTarget)
        }
        _ = observe("native-profile-explicit-agreement-before-creation") {
            $0["profiles"] as? Int == 0 && $0["registrations"] as? Int == 0
        }
        reveal(create)
        XCTAssertTrue(create.isEnabled)
        create.tap()
        if invitation {
            XCTAssertTrue(app.textFields["Friend’s username"].waitForExistence(timeout: 20))
        } else {
            XCTAssertTrue(app.images["inbox-wordmark"].waitForExistence(timeout: 20))
        }
        _ = observe("registered-once-without-paid-enrollment") {
            $0["exchanges"] as? Int == 1 && $0["profiles"] as? Int == 1 && $0["registrations"] as? Int == 1
                && $0["pending_auth"] as? Bool == false && $0["session"] as? Bool == true
                && $0["purchase_ready"] as? Bool == false && $0["trial_started"] as? String == ""
        }
        if whileOpenPreview {
            app.buttons["Your profile and settings"].tap()
            let notifications = app.buttons["Notifications"]
            reveal(notifications)
            notifications.tap()
            let preview = app.switches["settings-message-previews"]
            reveal(preview)
            XCTAssertEqual(preview.value as? String, "0")
            preview.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
            XCTAssertEqual(preview.value as? String, "1")
            app.navigationBars.buttons["BackButton"].firstMatch.tap()
            app.navigationBars.buttons["BackButton"].firstMatch.tap()
            XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 5))
        }
        if let inboxReview {
            XCTAssertTrue(app.navigationBars["Chats"].exists)
            XCTAssertFalse(app.buttons["Notify me when friends reply"].exists)
            XCTAssertTrue(app.buttons["Your profile and settings"].exists)
            if inboxReview == "compose-draft-populated" {
                func capture(_ name: String) {
                    let shot = XCTAttachment(screenshot: app.screenshot())
                    shot.name = "regular-" + name
                    shot.lifetime = .keepAlways
                    add(shot)
                }
                let new = app.buttons["home-compose"], group = app.buttons["new-chat-new-group"]
                let name = app.textFields["group-name"], save = app.buttons["group-create"]
                let cancel = app.buttons["Cancel"].firstMatch
                XCTAssertTrue(new.waitForExistence(timeout: 8))
                capture("chats")
                new.tap()
                XCTAssertTrue(group.waitForExistence(timeout: 6))
                XCTAssertFalse(app.buttons["open-groups"].exists)
                capture("picker")
                group.tap()
                XCTAssertTrue(name.waitForExistence(timeout: 5))
                XCTAssertEqual(save.label, "Save draft")
                XCTAssertFalse(save.isEnabled)
                capture("draft-form")
                name.tap()
                name.typeText("Weekend friends\n")
                XCTAssertTrue(save.isEnabled, "A named draft may be saved before choosing anyone")
                let form = try XCTUnwrap(app.collectionViews.allElementsBoundByIndex.last)
                let friend = form.buttons["Maya Johnson, @inbox_qa_0"]
                reveal(friend, scrollContainer: form)
                friend.tap()
                capture("draft-selected")
                save.tap()
                XCTAssertTrue(app.staticTexts["group-draft-saved"].waitForExistence(timeout: 5))
                XCTAssertEqual(proof()["group_requests"] as? Int, 0)
                app.terminate()
                app.launchArguments = arguments
                app.launch()
                XCTAssertTrue(new.waitForExistence(timeout: 15))
                new.tap()
                group.tap()
                XCTAssertTrue(name.waitForExistence(timeout: 5))
                XCTAssertEqual(name.value as? String, "Weekend friends")
                XCTAssertTrue(app.staticTexts["group-selection-count"].label.contains("2 of 16"))
                capture("draft-reopened")
                cancel.tap()
                XCTAssertTrue(app.navigationBars["New chat"].waitForExistence(timeout: 5))
                let invite = app.buttons["new-chat-invite-friend"]
                reveal(invite, scrollContainer: try XCTUnwrap(app.collectionViews.allElementsBoundByIndex.last))
                invite.tap()
                app.buttons["invite-use-phone-contacts"].tap()
                let contacts = app.navigationBars["Use phone contacts"]
                XCTAssertTrue(contacts.waitForExistence(timeout: 5))
                XCTAssertFalse(XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.firstMatch.exists)
                capture("contacts-explanation")
                contacts.buttons["Cancel"].tap()
                app.navigationBars["Invite a friend"].buttons["Cancel"].tap()
                app.navigationBars["New chat"].buttons["Cancel"].tap()
                app.buttons["Your profile and settings"].tap()
                let privacy = app.buttons["settings-privacy-promise"]
                reveal(privacy, scrollContainer: try XCTUnwrap(app.collectionViews.allElementsBoundByIndex.last))
                privacy.tap()
                XCTAssertTrue(app.staticTexts["We don’t sell your chat content."].waitForExistence(timeout: 5))
                capture("privacy-promise")
                XCTAssertEqual(proof()["group_requests"] as? Int, 0)
                return
            }
            if inboxReview.hasPrefix("compose-routes-") {
                let empty = inboxReview.hasSuffix("empty")
                func capture(_ screen: String) {
                    let shot = XCTAttachment(screenshot: app.screenshot())
                    shot.name = (empty ? "new-empty-" : (largest ? "new-accessible-" : "new-")) + screen
                    shot.lifetime = .keepAlways
                    add(shot)
                }
                let new = app.buttons["home-compose"]
                let shortcut = app.buttons["new-chat-new-group"]
                let groups = app.buttons["open-groups"]
                let name = app.textFields["group-name"]
                let find = app.textFields["Friend’s username"]
                let cancel = app.buttons["Cancel"].firstMatch
                XCTAssertTrue(new.waitForExistence(timeout: 8) && new.isHittable)
                XCTAssertEqual(new.label, "New")
                XCTAssertGreaterThanOrEqual(new.frame.height, 44)
                XCTAssertEqual(app.buttons.matching(NSPredicate(format: "label == 'New'")).count, 1)
                XCTAssertFalse(app.buttons["New chat"].exists || shortcut.exists || groups.exists)
                capture("chats")
                new.tap()
                XCTAssertTrue(find.waitForExistence(timeout: 6))
                XCTAssertTrue(app.navigationBars["New chat"].exists)
                XCTAssertTrue(shortcut.isHittable)
                if !empty && !largest {
                    XCTAssertTrue(
                        app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'saved-vipi-friend-'"))
                            .firstMatch.exists)
                }
                capture("contact-picker")
                shortcut.tap()
                XCTAssertTrue(name.waitForExistence(timeout: 6))
                let create = app.buttons["group-create"]
                XCTAssertTrue(app.navigationBars["New group"].exists && create.isHittable)
                capture("group-form")
                cancel.tap()
                XCTAssertTrue(find.waitForExistence(timeout: 6))
                cancel.tap()
                XCTAssertTrue(new.waitForExistence(timeout: 6))
                if empty || largest { return }

                new.tap()
                groups.tap()
                XCTAssertTrue(app.staticTexts["Weekend plans"].waitForExistence(timeout: 8))
                XCTAssertTrue(app.buttons["Join group"].exists)
                let thread = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Book club")).firstMatch
                let directory = try XCTUnwrap(app.collectionViews.allElementsBoundByIndex.last)
                reveal(thread, scrollContainer: directory)
                capture("groups-and-invitations")
                thread.tap()
                XCTAssertTrue(app.navigationBars["Book club"].waitForExistence(timeout: 5))
                let back = app.navigationBars.buttons["BackButton"].firstMatch
                back.tap()
                XCTAssertTrue(app.navigationBars["Groups"].waitForExistence(timeout: 5))
                back.tap()
                XCTAssertTrue(find.waitForExistence(timeout: 5))
                shortcut.tap()
                XCTAssertTrue(name.waitForExistence(timeout: 5))
                app.open(try XCTUnwrap(URL(string: "co.fallsoft.vipi://invite/alex")))
                XCTAssertTrue(find.waitForExistence(timeout: 8))
                XCTAssertEqual(find.value as? String, "alex")
                cancel.tap()
                XCTAssertTrue(new.waitForExistence(timeout: 5))
                new.tap()
                find.tap()
                find.typeText("Maya")
                let maya = app.buttons.matching(
                    NSPredicate(format: "identifier BEGINSWITH 'saved-vipi-friend-' AND label CONTAINS 'Maya'")
                ).firstMatch
                let picker = try XCTUnwrap(app.collectionViews.allElementsBoundByIndex.last)
                reveal(maya, scrollContainer: picker)
                maya.tap()
                XCTAssertTrue(
                    app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.waitForExistence(
                        timeout: 8))
                back.tap()
                XCTAssertTrue(new.waitForExistence(timeout: 5))

                new.tap()
                shortcut.tap()
                XCTAssertTrue(name.waitForExistence(timeout: 6))
                name.tap()
                name.typeText("Weekend friends\n")
                let form = try XCTUnwrap(app.collectionViews.allElementsBoundByIndex.last)
                XCTAssertTrue(create.isHittable)
                let pinnedY = create.frame.midY
                let friend = form.buttons["Maya Johnson, @inbox_qa_0"]
                reveal(friend, scrollContainer: form)
                friend.tap()
                XCTAssertTrue(create.isHittable && create.isEnabled)
                XCTAssertEqual(create.frame.midY, pinnedY, accuracy: 2)
                XCTAssertEqual(create.label, "Create group and invite 1")
                capture("group-selected")
                create.tap()
                XCTAssertTrue(app.navigationBars["Weekend friends"].waitForExistence(timeout: 8))
                XCTAssertTrue(app.buttons["Group info"].exists)
                capture("group-conversation")
                back.tap()
                XCTAssertTrue(new.waitForExistence(timeout: 5))
                return
            }
            if inboxReview == "spots-populated" || inboxReview == "spots-compact-populated" {
                let compact = inboxReview == "spots-compact-populated"
                if compact {
                    XCUIDevice.shared.orientation = .landscapeLeft
                    let wide = NSPredicate { _, _ in app.frame.width > app.frame.height }
                    XCTAssertEqual(
                        XCTWaiter.wait(for: [XCTNSPredicateExpectation(predicate: wide, object: app)], timeout: 5),
                        .completed)
                }
                defer { if compact { XCUIDevice.shared.orientation = .portrait } }
                func capture(_ screen: String) {
                    let screenshot = XCTAttachment(screenshot: app.screenshot())
                    screenshot.name =
                        "spot-" + (compact ? "compact-" : "") + (largest ? "accessible-" : (dark ? "night-" : "day-"))
                        + screen
                    screenshot.lifetime = .keepAlways
                    add(screenshot)
                }
                app.buttons["Your profile and settings"].tap()
                XCTAssertTrue(app.navigationBars["Settings"].waitForExistence(timeout: 6))
                XCTAssertTrue(app.buttons["settings-invite-friend"].exists)
                XCTAssertFalse(app.images["SpotSettings"].exists)
                capture("settings")
                app.navigationBars.buttons["BackButton"].firstMatch.tap()
                app.buttons["home-compose"].tap()
                let field = app.textFields["Friend’s username"]
                XCTAssertTrue(field.waitForExistence(timeout: 6))
                XCTAssertFalse(app.images["SpotNewChat"].exists)
                capture("new-chat")
                field.tap()
                field.typeText("Maya")
                XCTAssertTrue(app.buttons.matching(NSPredicate(format: "label CONTAINS[c] 'Maya'")).firstMatch.exists)
                capture("new-chat-editing")
                app.buttons["Cancel"].firstMatch.tap()
                app.buttons["home-compose"].tap()
                app.buttons["new-chat-new-group"].tap()
                let name = app.textFields["group-name"]
                XCTAssertTrue(name.waitForExistence(timeout: 6))
                XCTAssertFalse(app.images["SpotNewGroup"].exists)
                capture("new-group")
                if compact { return }
                name.tap()
                name.typeText("Weekend friends")
                XCTAssertEqual(name.value as? String, "Weekend friends")
                capture("new-group-editing")
                if !largest {
                    name.typeText("\n")
                    let people = app.textFields["Search names or usernames"]
                    let scroll = try XCTUnwrap(app.collectionViews.allElementsBoundByIndex.last)
                    reveal(people, scrollContainer: scroll)
                    people.tap()
                    people.typeText("Maya\n")
                    let action = app.buttons["group-create"]
                    XCTAssertTrue(action.isHittable)
                    XCTAssertEqual(action.label, "Create group")
                    XCTAssertFalse(action.isEnabled)
                    capture("new-group-zero-invitees")
                    let maya = app.buttons["Maya Johnson, @inbox_qa_0"]
                    reveal(maya, scrollContainer: scroll)
                    maya.tap()
                    XCTAssertTrue(action.isHittable)
                    XCTAssertEqual(action.label, "Create group and invite 1")
                    XCTAssertTrue(action.isEnabled)
                    capture("new-group-one-invitee")
                }
                return
            }
            if inboxReview == "friends-populated" {
                let existing = app.descendants(matching: .any).matching(
                    NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS 'Maya Johnson'")
                ).firstMatch
                XCTAssertTrue(existing.waitForExistence(timeout: 5))
                let peer = String(existing.identifier.dropFirst("chat-thread-".count))
                let previousLookups = proof()["friend_username_lookups"] as? Int
                app.buttons["home-compose"].tap()
                let search = app.textFields["Friend’s username"]
                XCTAssertTrue(search.waitForExistence(timeout: 5))
                let friend = app.buttons["saved-vipi-friend-" + peer]
                XCTAssertTrue(friend.exists)
                search.tap()
                search.typeText("@inbox_qa_0")
                XCTAssertTrue(friend.exists)
                friend.tap()
                XCTAssertTrue(
                    app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.waitForExistence(
                        timeout: 8))
                app.navigationBars.buttons["BackButton"].firstMatch.tap()
                XCTAssertTrue(existing.waitForExistence(timeout: 5))
                XCTAssertEqual(proof()["friend_username_lookups"] as? Int, previousLookups)
                app.buttons["home-compose"].tap()
                app.buttons["new-chat-invite-friend"].tap()
                let useContacts = app.buttons["invite-use-phone-contacts"]
                XCTAssertTrue(useContacts.waitForExistence(timeout: 5))
                let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
                XCTAssertFalse(springboard.alerts.firstMatch.exists)
                useContacts.tap()
                let explanation = app.navigationBars["Use phone contacts"]
                XCTAssertTrue(explanation.waitForExistence(timeout: 5))
                XCTAssertTrue(
                    app.staticTexts.containing(
                        NSPredicate(format: "label BEGINSWITH %@", "Vipi doesn’t keep or share your address book.")
                    ).firstMatch.exists)
                let screenshot = XCTAttachment(screenshot: app.screenshot())
                screenshot.name = "voluntary-contacts-explanation"
                screenshot.lifetime = .keepAlways
                add(screenshot)
                XCTAssertFalse(springboard.alerts.firstMatch.exists)
                app.buttons["Continue"].tap()
                let systemAlert = springboard.alerts.firstMatch
                if ProcessInfo.processInfo.environment["VIPI_INVITE_LIMITED"] == "1" {
                    // iOS may go directly to its remote selection sheet after the first system explanation.
                    let chooser = XCUIApplication(bundleIdentifier: "com.apple.ContactsUI.LimitedAccessPromptView")
                    if systemAlert.waitForExistence(timeout: 5) {
                        let next = systemAlert.buttons["Continue"]
                        if next.exists { next.tap() }
                    }
                    let select = chooser.buttons["Select Contacts"].firstMatch
                    XCTAssertTrue(select.waitForExistence(timeout: 40), chooser.debugDescription)
                    select.tap()
                    let cedar = NSPredicate(format: "label CONTAINS[c] %@", "Vipi Cedar Fixture")
                    let pickerSearch = chooser.searchFields.firstMatch
                    if pickerSearch.waitForExistence(timeout: 3) {
                        pickerSearch.tap()
                        pickerSearch.typeText("Vipi Cedar")
                    }
                    // ContactsUI keeps the underlying unfiltered table in the AX tree while searching.
                    let rows = chooser.cells.matching(NSPredicate(format: "label == %@", "Vipi Cedar Fixture"))
                    XCTAssertTrue(rows.firstMatch.waitForExistence(timeout: 5), chooser.debugDescription)
                    let row = try XCTUnwrap(rows.allElementsBoundByIndex.first(where: { $0.isHittable }))
                    row.tap()
                    let closeSearch = chooser.buttons["Close"].firstMatch
                    if closeSearch.exists && closeSearch.isHittable { closeSearch.tap() }
                    let confirm = chooser.buttons.matching(
                        NSPredicate(
                            format:
                                "label ==[c] 'Done' OR label ==[c] 'Continue' OR label MATCHES[c] 'Share (1|One) Contact(s)?'"
                        )
                    ).firstMatch
                    XCTAssertTrue(confirm.waitForExistence(timeout: 4), chooser.debugDescription)
                    confirm.tap()
                    let allow = chooser.buttons["Allow Selected Contact"].firstMatch
                    XCTAssertTrue(allow.waitForExistence(timeout: 5), chooser.debugDescription)
                    allow.tap()
                    XCTAssertTrue(
                        app.buttons["Manage selected contacts"].waitForExistence(timeout: 7), app.debugDescription)
                    let field = app.textFields["Search phone contacts"]
                    field.tap()
                    field.typeText("Vipi")
                    let chosen = app.buttons.containing(cedar).firstMatch
                    XCTAssertTrue(chosen.exists)
                    XCTAssertFalse(
                        app.buttons.containing(NSPredicate(format: "label CONTAINS[c] 'Vipi Maple Fixture'")).firstMatch
                            .exists)
                    let limited = XCTAttachment(screenshot: app.screenshot())
                    limited.name = "only-user-selected-phone-contact"
                    limited.lifetime = .keepAlways
                    add(limited)
                    chosen.tap()
                    let close = app.buttons["Close"].firstMatch
                    if close.waitForExistence(timeout: 3) {
                        close.tap()
                    } else {
                        app.buttons["Cancel"].firstMatch.tap()
                    }
                    XCTAssertTrue(app.buttons["Manage selected contacts"].waitForExistence(timeout: 5))
                    return
                }
                XCTAssertTrue(systemAlert.waitForExistence(timeout: 8))
                let deny = systemAlert.buttons.containing(
                    NSPredicate(
                        format: "label CONTAINS[c] 'allow' AND (label CONTAINS[c] 'don' OR label CONTAINS[c] 'not')")
                ).firstMatch
                if deny.exists {
                    deny.tap()
                } else {
                    systemAlert.buttons["Continue"].tap()
                    springboard.buttons["Don’t Allow"].firstMatch.tap()
                }
                XCTAssertTrue(
                    app.staticTexts["Phone contacts are unavailable. You can still share an invite."].waitForExistence(
                        timeout: 5))
                app.buttons["Messages"].tap()
                let attachment = XCTAttachment(screenshot: app.screenshot())
                attachment.name = "system-invitation-without-send"
                attachment.lifetime = .keepAlways
                add(attachment)
                let cancel = app.buttons["Cancel"].firstMatch, close = app.buttons["Close"].firstMatch
                if close.waitForExistence(timeout: 2) {
                    close.tap()
                } else {
                    XCTAssertTrue(cancel.waitForExistence(timeout: 3))
                    cancel.tap()
                }
                XCTAssertTrue(
                    app.staticTexts["Phone contacts are unavailable. You can still share an invite."].waitForExistence(
                        timeout: 5))
                return
            }
            if inboxReview == "language-populated" {
                let picker = app.buttons["inbox-practice-language"]
                let row = app.descendants(matching: .any).matching(
                    NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS 'Maya Johnson'")
                ).firstMatch
                let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
                let back = app.navigationBars.buttons["BackButton"].firstMatch
                let draft = "Meet me for tea"
                func capture(_ suffix: String) {
                    let size = largest ? "large" : constrainedHeader ? "compact" : "normal"
                    if suffix != "picker" {
                        let bar = app.navigationBars["Chats"]
                        let mark = app.images["inbox-wordmark"]
                        let profile = app.buttons["Your profile and settings"]
                        let compose = bar.buttons["home-compose"]
                        print(
                            "VIPI_INBOX_LANGUAGE \(size) \(suffix) viewport=\(bar.frame) picker=\(picker.frame) mark=\(mark.frame) compose=\(compose.frame) profile=\(profile.frame)"
                        )
                        XCTAssertTrue(mark.exists && profile.isHittable && compose.isHittable)
                        XCTAssertTrue(picker.isHittable)
                        XCTAssertGreaterThanOrEqual(picker.frame.height, 44)
                        XCTAssertEqual(picker.frame.midX, bar.frame.midX, accuracy: 2)
                        if constrainedHeader { XCTAssertEqual(bar.frame.width, 375, accuracy: 1) }
                        if largest { XCTAssertGreaterThanOrEqual(picker.frame.minY, mark.frame.maxY) }
                        for item in [mark, profile, compose] {
                            XCTAssertFalse(picker.frame.intersects(item.frame))
                        }
                    }
                    let image = XCTAttachment(screenshot: app.screenshot())
                    image.name = "inbox-language-" + size + "-" + suffix
                    image.lifetime = .keepAlways
                    add(image)
                }
                XCTAssertTrue(picker.waitForExistence(timeout: 8))
                XCTAssertEqual(picker.value as? String, "Chinese")
                XCTAssertTrue(row.waitForExistence(timeout: 8))
                row.tap()
                XCTAssertTrue(input.waitForExistence(timeout: 5))
                input.tap()
                input.typeText(draft)
                back.tap()
                XCTAssertTrue(picker.isHittable)
                capture("initial")
                picker.tap()
                XCTAssertTrue(app.navigationBars["I want to learn"].waitForExistence(timeout: 5))
                capture("picker")
                app.buttons["Cancel"].tap()
                XCTAssertEqual(picker.value as? String, "Chinese")
                picker.tap()
                let search = app.searchFields.firstMatch
                search.tap()
                search.typeText("Portuguese")
                let choice = app.buttons["language-choice-pt"]
                XCTAssertTrue(choice.waitForExistence(timeout: 5))
                choice.tap()
                XCTAssertTrue(picker.waitForExistence(timeout: 8))
                XCTAssertEqual(picker.value as? String, "Portuguese")
                _ = observe("practice-language-refreshed-from-inbox") { $0["inbox_target"] as? String == "pt" }
                capture("changed")
                app.terminate()
                app.launchArguments = arguments
                app.launch()
                XCTAssertTrue(picker.waitForExistence(timeout: 12))
                XCTAssertEqual(picker.value as? String, "Portuguese")
                _ = observe("persisted-translation-language") { $0["inbox_target"] as? String == "pt" }
                XCTAssertTrue(row.waitForExistence(timeout: 8))
                row.tap()
                XCTAssertTrue(input.waitForExistence(timeout: 8))
                XCTAssertEqual(input.value as? String, draft)
                let history = app.descendants(matching: .any).matching(identifier: "immersionText")
                    .matching(NSPredicate(format: "label CONTAINS %@", "See you at the café")).firstMatch
                XCTAssertTrue(history.waitForExistence(timeout: 5))
                back.tap()
                XCTAssertTrue(picker.exists)
                return
            }
            if inboxReview == "settings-previews" {
                func captureSettings(_ name: String) {
                    let shot = XCTAttachment(screenshot: app.screenshot())
                    shot.name = name
                    shot.lifetime = .keepAlways
                    add(shot)
                }
                app.buttons["Your profile and settings"].tap()
                XCTAssertTrue(app.navigationBars["Settings"].waitForExistence(timeout: 8))
                captureSettings("settings-profile-and-chats")
                let link = app.buttons["Notifications"]
                reveal(link)
                link.tap()
                XCTAssertTrue(app.navigationBars["Notifications"].waitForExistence(timeout: 5))
                let toggle = app.switches["settings-notification-content"]
                reveal(toggle)
                XCTAssertEqual(toggle.value as? String, "1")
                XCTAssertTrue(app.staticTexts["Coffee at six?"].exists)
                toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
                XCTAssertEqual(toggle.value as? String, "0")
                XCTAssertTrue(app.staticTexts["You have a new message."].exists)
                captureSettings("settings-preview-generic")
                toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
                XCTAssertEqual(toggle.value as? String, "1")
                let sample = app.staticTexts["Coffee at six?"]
                reveal(sample)
                XCTAssertTrue(sample.isHittable)
                captureSettings("settings-preview-content")
                app.navigationBars.buttons["BackButton"].firstMatch.tap()
                reveal(link)
                link.tap()
                reveal(toggle)
                XCTAssertEqual(toggle.value as? String, "1")
                toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.9, dy: 0.5)).tap()
                XCTAssertEqual(toggle.value as? String, "0")
                return
            }
            if inboxReview.hasPrefix("water-") {
                func captureWater(_ name: String) {
                    let shot = XCTAttachment(screenshot: app.screenshot())
                    shot.name = name
                    shot.lifetime = .keepAlways
                    add(shot)
                    let tree = XCTAttachment(string: app.debugDescription)
                    tree.name = name + "-native-tree"
                    tree.lifetime = .keepAlways
                    add(tree)
                }
                if inboxReview == "water-empty" {
                    let action = app.buttons["home-compose"]
                    XCTAssertTrue(action.waitForExistence(timeout: 5))
                    XCTAssertTrue(action.isHittable)
                    XCTAssertEqual(app.buttons.matching(NSPredicate(format: "label == 'New'")).count, 1)
                    captureWater("water-inbox-empty")
                    action.tap()
                    XCTAssertTrue(app.textFields["Friend’s username"].waitForExistence(timeout: 5))
                    app.buttons["Cancel"].tap()
                    XCTAssertTrue(app.navigationBars["Chats"].exists)
                } else {
                    let row = app.descendants(matching: .any).matching(
                        NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS 'Maya Johnson'")
                    ).firstMatch
                    XCTAssertTrue(row.waitForExistence(timeout: 8))
                    XCTAssertTrue(row.isHittable)
                    let originalFrame = row.frame
                    captureWater("water-inbox-shallow")
                    Thread.sleep(forTimeInterval: 0.9)
                    XCTAssertEqual(row.frame, originalFrame, "Background motion must not move a row")
                    captureWater("water-inbox-shallow-later")
                    row.tap()
                    let toggle = app.buttons["chat-immersion-picker"]
                    XCTAssertTrue(toggle.waitForExistence(timeout: 8))
                    toggle.tap()
                    XCTAssertEqual(toggle.value as? String, "Deep")
                    app.navigationBars.buttons["BackButton"].firstMatch.tap()
                    XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 5))
                    captureWater("water-inbox-deep")
                }
                return
            }
            if inboxReview == "empty" || inboxReview == "surfaces" {
                XCTAssertTrue(app.buttons["home-compose"].waitForExistence(timeout: 5))
                XCTAssertEqual(app.buttons.matching(NSPredicate(format: "label == 'New'")).count, 1)
                XCTAssertFalse(app.staticTexts["Find a friend by username."].exists)
                let image = XCTAttachment(screenshot: app.screenshot())
                image.name = "native-inbox-empty-one-action"
                image.lifetime = .keepAlways
                add(image)
                app.buttons["home-compose"].tap()
                XCTAssertTrue(app.textFields["Friend’s username"].waitForExistence(timeout: 5))
                XCTAssertTrue(app.buttons["new-chat-invite-friend"].exists)
                let find = XCTAttachment(screenshot: app.screenshot())
                find.name = "native-first-friend-exact-username-and-private-invite"
                find.lifetime = .keepAlways
                add(find)
                app.buttons["Cancel"].tap()
                XCTAssertTrue(app.navigationBars["Chats"].exists)
                if inboxReview == "surfaces" {
                    app.buttons["Your profile and settings"].tap()
                    let settings = app.navigationBars["Settings"]
                    XCTAssertTrue(settings.waitForExistence(timeout: 8))
                    func captureSurface(_ name: String) {
                        let shot = XCTAttachment(screenshot: app.screenshot())
                        shot.name = name
                        shot.lifetime = .keepAlways
                        add(shot)
                        let tree = XCTAttachment(string: app.debugDescription)
                        tree.name = name + "-native-tree"
                        tree.lifetime = .keepAlways
                        add(tree)
                    }
                    captureSurface("native-owned-settings-profile")
                    let invite = app.buttons["settings-invite-friend"]
                    XCTAssertTrue(invite.waitForExistence(timeout: 5))
                    XCTAssertTrue(invite.isHittable)
                    invite.tap()
                    let share = app.otherElements["ShareSheet.RemoteContainerView"].firstMatch
                    XCTAssertTrue(share.waitForExistence(timeout: 10))
                    captureSurface("native-private-invite-system-share")
                    let point = CGPoint(x: settings.frame.midX, y: settings.frame.midY)
                    XCTAssertFalse(share.frame.contains(point))
                    app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: point.x, dy: point.y)).tap()
                    XCTAssertEqual(
                        XCTWaiter.wait(
                            for: [
                                XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in !share.exists }, object: nil)
                            ], timeout: 8), .completed)
                    XCTAssertTrue(settings.exists)
                    captureSurface("native-owned-settings-after-private-share-cancel")
                    settings.buttons["BackButton"].tap()
                    XCTAssertTrue(app.navigationBars["Chats"].exists)
                }
            } else {
                let row = app.descendants(matching: .any).matching(
                    NSPredicate(format: "identifier BEGINSWITH 'chat-thread-' AND label CONTAINS 'Maya Johnson'")
                ).firstMatch
                XCTAssertTrue(row.waitForExistence(timeout: 8))
                XCTAssertTrue(row.label.contains("See you at the café"))
                XCTAssertTrue(row.label.contains("1 unread message"))
                let image = XCTAttachment(screenshot: app.screenshot())
                image.name = largest ? "native-inbox-largest-type" : "native-inbox-populated"
                image.lifetime = .keepAlways
                add(image)
                XCTAssertTrue(row.isHittable)
                row.tap()
                XCTAssertTrue(
                    app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.waitForExistence(
                        timeout: 8))
                let imported = observe("inbox-imported-messages-never-send-receipts") { value in
                    (value["inbox_rows"] as? [[String: Any]])?.contains(where: {
                        $0["name"] as? String == "Maya Johnson"
                            && $0["text"] as? String == "See you at the café at ten ☕"
                            && $0["state"] as? String == "imported" && $0["unread"] as? Int == 0
                    }) == true
                }
                XCTAssertTrue(
                    app.descendants(matching: .any).matching(identifier: "immersionText").matching(
                        NSPredicate(format: "label CONTAINS %@", "See you at the café")
                    ).firstMatch.waitForExistence(timeout: 8))
                XCTAssertEqual(imported["visible_receipt_requests"] as? Int ?? 0, 0)
                app.navigationBars.buttons["BackButton"].firstMatch.tap()
                XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 5))
                XCTAssertFalse(row.label.contains("unread message"))
                let restored = XCTAttachment(screenshot: app.screenshot())
                restored.name = "native-inbox-conversation-back-local-read"
                restored.lifetime = .keepAlways
                add(restored)
            }
            return
        }
        if invitation {
            let friend = app.textFields["Friend’s username"]
            XCTAssertTrue(friend.waitForExistence(timeout: 10))
            XCTAssertEqual(friend.value as? String, "alex")
            let before = observe("invitation-cold-enrollment-prefilled-without-lookup") {
                $0["invitation_username"] as? String == "alex" && $0["friend_username_lookups"] as? Int == 0
                    && ($0["texts"] as? [String])?.isEmpty == true
            }
            XCTAssertEqual(before["purchase_ready"] as? Bool, false)
            app.buttons["Cancel"].tap()
            _ = observe("invitation-cancel-clears-without-lookup") {
                $0["invitation_username"] as? String == "" && $0["friend_username_lookups"] as? Int == 0
            }
            XCTAssertTrue(app.navigationBars["Chats"].exists)
            app.open(try XCTUnwrap(URL(string: "co.fallsoft.vipi://invite/alex")))
            XCTAssertTrue(friend.waitForExistence(timeout: 10))
            XCTAssertEqual(friend.value as? String, "alex")
            for url in [
                "co.fallsoft.vipi://invite/invalid/name", "co.fallsoft.vipi://unrelated/invite/maya",
                "co.fallsoft.vipi://auth/callback?state=not-the-owned-auth-state"
            ] {
                app.open(try XCTUnwrap(URL(string: url)))
                XCTAssertEqual(friend.value as? String, "alex")
                _ = observe("invitation-ignores-unrelated-url-without-lookup") {
                    $0["invitation_username"] as? String == "alex" && $0["friend_username_lookups"] as? Int == 0
                }
            }
            app.buttons["Find friend"].tap()
            XCTAssertTrue(
                app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.waitForExistence(
                    timeout: 10))
            let opened = observe("invitation-explicit-find-opens-real-conversation") {
                $0["friend_username_lookups"] as? Int == 1 && ($0["texts"] as? [String])?.isEmpty == true
            }
            XCTAssertEqual(opened["purchase_ready"] as? Bool, false)
            XCTAssertEqual(opened["unexpected"] as? Int, 0)
            let invitationImage = XCTAttachment(screenshot: app.screenshot())
            invitationImage.name = "invitation-real-conversation-without-send"
            invitationImage.lifetime = .keepAlways
            add(invitationImage)
            let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
            input.tap()
            XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 8))
            func assertVisibleComposerPrompt() throws {
                let image = try XCTUnwrap(input.screenshot().image.cgImage)
                let request = VNRecognizeTextRequest()
                request.recognitionLevel = .accurate
                request.recognitionLanguages = ["en-US"]
                try VNImageRequestHandler(cgImage: image, options: [:]).perform([request])
                let words = request.results?.compactMap { $0.topCandidates(1).first?.string } ?? []
                XCTAssertTrue(
                    words.joined().contains("Message"),
                    "The empty composer must visibly show its prompt with the keyboard open")
            }
            try assertVisibleComposerPrompt()
            input.typeText("Water, water!")
            if headerReview {
                let name = largest ? "Alexandria Rivera Hernández" : "Alex"
                let bar = app.navigationBars[name]
                let identity = app.descendants(matching: .any).matching(identifier: "conversation-contact-identity")
                    .firstMatch
                let language = app.buttons["conversation-language"]
                let mode = app.buttons["chat-immersion-picker"]
                let autoplay = app.buttons["chat-autoplay-toggle"]
                let options = app.buttons["conversation-options"]
                let back = bar.buttons["BackButton"].firstMatch
                func capture(_ state: String) {
                    let shot = XCTAttachment(screenshot: app.screenshot())
                    shot.name =
                        "compact-header-" + (largest ? "large-long-" : constrainedHeader ? "375pt-" : "wide-") + state
                    shot.lifetime = .keepAlways
                    add(shot)
                    print(
                        "VIPI_COMPACT_HEADER", shot.name ?? "", app.frame, back.frame, identity.frame, modesGeometry(),
                        options.frame, app.keyboards.firstMatch.frame)
                }
                func modesGeometry() -> [CGRect] { [mode.frame, autoplay.frame] }
                capture("initial")
                XCTAssertTrue(bar.exists && back.isHittable && options.isHittable)
                XCTAssertEqual(identity.label, name)
                XCTAssertEqual(mode.label, "Immersion")
                XCTAssertEqual(autoplay.label, "Autoplay")
                let originalMode = try XCTUnwrap(mode.value as? String)
                let originalAuto = try XCTUnwrap(autoplay.value as? String)
                let frames = [mode.frame, autoplay.frame]
                for frame in frames {
                    XCTAssertGreaterThanOrEqual(frame.width, 44 - 0.001)
                    XCTAssertGreaterThanOrEqual(frame.height, 44 - 0.001)
                    XCTAssertTrue(app.frame.contains(frame))
                }
                XCTAssertLessThanOrEqual(mode.frame.maxX, autoplay.frame.minX)
                XCTAssertTrue(language.isHittable)
                XCTAssertFalse((language.value as? String ?? "").isEmpty)
                XCTAssertLessThanOrEqual(identity.frame.maxX, language.frame.minX)
                XCTAssertLessThanOrEqual(language.frame.maxX, mode.frame.minX)
                XCTAssertLessThanOrEqual(autoplay.frame.maxX, options.frame.minX)
                XCTAssertGreaterThanOrEqual(identity.frame.minX, back.frame.maxX)
                if constrainedHeader { XCTAssertEqual(bar.frame.width, 375, accuracy: 1) }
                if largest || constrainedHeader {
                    XCTAssertLessThan(autoplay.frame.width, 54)
                    XCTAssertLessThan(mode.frame.width, 54)
                }

                mode.tap()
                XCTAssertNotEqual(mode.value as? String, originalMode)
                autoplay.tap()
                XCTAssertNotEqual(autoplay.value as? String, originalAuto)
                XCTAssertEqual(autoplay.isSelected, autoplay.value as? String == "On")
                for (before, after) in zip(frames, modesGeometry()) {
                    XCTAssertEqual(before.minX, after.minX, accuracy: 0.01)
                    XCTAssertEqual(before.minY, after.minY, accuracy: 0.01)
                    XCTAssertEqual(before.width, after.width, accuracy: 0.01)
                    XCTAssertEqual(before.height, after.height, accuracy: 0.01)
                }
                XCTAssertTrue(app.keyboards.firstMatch.exists)
                XCTAssertEqual(input.value as? String, "Water, water!")
                capture("changed")
                autoplay.tap()
                mode.tap()
                XCTAssertEqual(mode.value as? String, originalMode)
                XCTAssertEqual(autoplay.value as? String, originalAuto)
                back.tap()
                XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 5))
                return
            }

            let send = app.buttons["message-send"]
            XCTAssertTrue(send.isEnabled && send.isHittable)
            send.tap()
            _ = observe("peer-decrypted-original") { $0["peer_decryptions"] as? Int == 1 }
            if chatPolish {
                let typing = app.descendants(matching: .any).matching(identifier: "peer-typing-indicator").firstMatch
                XCTAssertTrue(
                    typing.waitForExistence(timeout: 5),
                    "Explicit supplied peer event must reach actual production chat UI")
                let readMark = app.descendants(matching: .any).matching(identifier: "message-state-read").firstMatch
                XCTAssertTrue(readMark.waitForExistence(timeout: 8))
                let accepted = try XCTUnwrap((proof()["accepted_ids"] as? [String])?.first)
                let time = app.descendants(matching: .any).matching(identifier: "message-time-" + accepted.uppercased())
                    .firstMatch
                XCTAssertTrue(time.exists)
                let overlap = time.frame.intersection(readMark.frame)
                XCTAssertTrue(
                    overlap.isNull || overlap.width < 0.5 || overlap.height < 0.5,
                    "Native timestamp and scaled delivery mark occupy separate readable rectangles")
                let shot = XCTAttachment(screenshot: app.screenshot())
                shot.name = "chat-polish-scripted-peer-typing-and-confirmed-read"
                shot.lifetime = .keepAlways
                add(shot)
                XCTAssertTrue(
                    app.otherElements["conversation-contact-identity"].exists
                        || app.descendants(matching: .any).matching(identifier: "conversation-contact-identity")
                            .firstMatch.exists
                )
            }
            if notificationOptIn {
                guard proof()["notifications_authorization"] as? Int == 0 else {
                    throw XCTSkip(
                        "Preserve the owned simulator's existing system permission; a native first opt-in requires notDetermined"
                    )
                }
                let enable = app.buttons["reply-notification-enable"]
                XCTAssertTrue(enable.waitForExistence(timeout: 5))
                XCTAssertTrue(app.keyboards.firstMatch.exists)
                enable.tap()
                let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
                let alert = springboard.alerts.firstMatch
                XCTAssertTrue(alert.waitForExistence(timeout: 8))
                XCTAssertTrue(
                    alert.label.contains("Vipi")
                        || alert.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "Vipi")).firstMatch
                            .exists
                )
                let native = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
                native.name = "reply-notification-actual-native-opt-in"
                native.lifetime = .keepAlways
                add(native)
                let allow = alert.buttons["Allow"]
                XCTAssertTrue(allow.exists)
                allow.tap()
                _ = observe("notification-system-authorized-after-deliberate-opt-in") {
                    $0["notifications_authorization"] as? Int == 2
                }
                XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 8))
                let restored = XCTAttachment(screenshot: app.screenshot())
                restored.name = "reply-notification-authorized-keyboard-retained"
                restored.lifetime = .keepAlways
                add(restored)
                return
            }
            if chatPolish {
                let authorization = try XCTUnwrap(proof()["notifications_authorization"] as? Int)
                if authorization == 0 || authorization == 1 {
                    if largest {
                        XCTAssertTrue(app.keyboards.firstMatch.exists)
                        XCTAssertFalse(
                            app.buttons["reply-notification-defer"].exists,
                            "The optional invitation cannot consume the transcript above an accessibility-size keyboard"
                        )
                        try dismissKeyboardByNativeDrag(in: app, phase: "large-reply-invitation-after-editing")
                    }
                    XCTAssertTrue(app.buttons["reply-notification-defer"].waitForExistence(timeout: 5))
                    let offer = app.descendants(matching: .any).matching(identifier: "reply-notification-invitation")
                        .firstMatch
                    XCTAssertTrue(offer.frame.maxY <= input.frame.minY + 1)
                } else {
                    XCTAssertFalse(app.buttons["reply-notification-defer"].exists)
                }
            }
            if app.buttons["reply-notification-defer"].waitForExistence(timeout: 2) {
                if !largest { XCTAssertTrue(app.keyboards.firstMatch.exists) }
                let offer = app.descendants(matching: .any).matching(identifier: "reply-notification-invitation")
                    .firstMatch
                for id in ["reply-notification-enable", "reply-notification-defer"] {
                    let action = app.buttons[id]
                    XCTAssertTrue(action.isHittable)
                    XCTAssertGreaterThanOrEqual(action.frame.height, 44 - 0.000001)
                    XCTAssertGreaterThanOrEqual(action.frame.minY, offer.frame.minY)
                    XCTAssertLessThanOrEqual(action.frame.maxY, offer.frame.maxY)
                }
                let contextual = XCTAttachment(screenshot: app.screenshot())
                contextual.name =
                    largest
                    ? "contextual-reply-notification-largest-after-keyboard"
                    : "contextual-reply-notification-before-native-request"
                contextual.lifetime = .keepAlways
                add(contextual)
                app.buttons["reply-notification-defer"].tap()
                XCTAssertFalse(app.otherElements["reply-notification-invitation"].exists)
                if largest { input.tap() }
                XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 8))
            }
            XCUIDevice.shared.press(.home)
            app.activate()
            _ = observe("peer-reply-durably-received") {
                $0["receipts"] as? Int == (chatPolish ? 28 : 1)
                    && Set($0["texts"] as? [String] ?? []) == ["Water, water!", "water and bread"]
            }
            try assertVisibleComposerPrompt()
            if motionReview {
                try checkConversationWaterScene(
                    in: app, evidence: proof,
                    revealControl: { reveal($0, navigationBar: app.navigationBars.firstMatch) })
                return
            }
            if chatPolish {
                try checkPolishedChatModes(in: app, evidence: proof)
                try checkPolishedChatViewport(in: app, evidence: proof)
                return
            }
            let practice = app.descendants(matching: .any).matching(identifier: "immersionText")
            func visible(_ text: String) -> XCUIElement {
                practice.matching(NSPredicate(format: "label == %@", text)).firstMatch
            }
            XCTAssertTrue(visible("shuǐ, shuǐ!").waitForExistence(timeout: 15))
            XCTAssertTrue(visible("shuǐ and miàn bāo").waitForExistence(timeout: 15))
            visible("shuǐ and miàn bāo").doubleTap()
            XCTAssertTrue(visible("水 and 面包").waitForExistence(timeout: 5))
            XCTAssertTrue(visible("水, 水!").exists)
            let practiceImage = XCTAttachment(screenshot: app.screenshot())
            practiceImage.name = "free-chat-cumulative-words"
            practiceImage.lifetime = .keepAlways
            add(practiceImage)
            func digest(_ text: String) -> String {
                SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
            }
            visible("水 and 面包").press(forDuration: 0.8)
            _ = observe("hold-reveals-both-exact-originals") { evidence in
                let faces = evidence["controlled_native_faces"] as? [[String: Any]] ?? []
                return ["Water, water!", "water and bread"].allSatisfy { text in
                    faces.contains { face in
                        face["showing_meaning"] as? Bool == true && face["displayed_sha256"] as? String == digest(text)
                    }
                }
            }
            XCTAssertTrue(visible("水 and 面包").exists && visible("水, 水!").exists)
            if immersionModes {
                let picker = app.buttons["chat-immersion-picker"]
                XCTAssertTrue(picker.exists && picker.isHittable)
                picker.tap()
                XCTAssertTrue(visible("水和面包").waitForExistence(timeout: 15))
                XCTAssertTrue(visible("水，水！").waitForExistence(timeout: 15))
                let full = XCTAttachment(screenshot: app.screenshot())
                full.name = "ordinary-chat-full-messages-native-script"
                full.lifetime = .keepAlways
                add(full)
                visible("水和面包").doubleTap()
                let fullReading = practice.matching(
                    NSPredicate(format: "label BEGINSWITH %@ AND label CONTAINS %@", "shuǐ", "hé")
                ).firstMatch
                XCTAssertTrue(fullReading.waitForExistence(timeout: 8))
                let reading = XCTAttachment(screenshot: app.screenshot())
                reading.name = "ordinary-chat-full-messages-default-reading"
                reading.lifetime = .keepAlways
                add(reading)
                fullReading.tap()
                _ = observe("full-message-speaks-continuous-native-sentence") { evidence in
                    guard let last = evidence["speech_last_input"] as? [String: Any],
                        let inputs = last["inputs"] as? [[String: Any]]
                    else { return false }
                    return inputs.count == 1 && inputs.first?["sha256"] as? String == digest("水和面包")
                }
                picker.tap()
                XCTAssertTrue(visible("shuǐ and miàn bāo").waitForExistence(timeout: 15))
                XCTAssertTrue(visible("shuǐ, shuǐ!").waitForExistence(timeout: 15))
                _ = observe("mode-toggle-keeps-exact-chat-originals") {
                    Set($0["texts"] as? [String] ?? []) == ["Water, water!", "water and bread"]
                }
                let restored = XCTAttachment(screenshot: app.screenshot())
                restored.name = "ordinary-chat-restored-incremental-plan"
                restored.lifetime = .keepAlways
                add(restored)
                if chatPolish { try checkPolishedChatViewport(in: app, evidence: proof) }
                return
            }
            visible("水 and 面包").tap()
            _ = observe("single-tap-speaks-only-practice-words") { evidence in
                guard let last = evidence["speech_last_input"] as? [String: Any],
                    let inputs = last["inputs"] as? [[String: Any]]
                else { return false }
                return inputs.compactMap { $0["language"] as? String } == ["zh", "zh"]
                    && inputs.compactMap { $0["sha256"] as? String } == ["水", "面包"].map(digest)
            }
            return
        }
        if largest {
            let primary = app.buttons["home-compose"].firstMatch
            let scroll = app.scrollViews.firstMatch
            for _ in 0..<16 {
                let frame = primary.frame, viewport = scroll.frame
                if primary.isHittable && frame.minY >= viewport.minY + 24 && frame.maxY <= viewport.maxY - 24 { break }
                scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.8))
                    .press(
                        forDuration: 0.05,
                        thenDragTo: scroll.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)))
            }
            XCTAssertTrue(primary.exists && primary.isHittable)
        }
        if !marketing && !draftBoundary { try audit("free-month-home") }
        if app.buttons["home-compose"].exists {
            app.buttons["home-compose"].tap()
        } else {
            app.navigationBars["Chats"].buttons["home-compose"].tap()
        }
        let friend = app.textFields["Friend’s username"]
        XCTAssertTrue(friend.waitForExistence(timeout: 5))
        friend.tap()
        friend.typeText(marketing ? "maya" : "alex")
        app.buttons["Find friend"].tap()
        let input = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        let firstText =
            marketing
            ? "Would you like to get coffee tomorrow?"
            : reading == "en-zh"
                ? "Can we have coffee together after work tomorrow?"
                : reading == "ar-en"
                    ? "هل يمكن أن نشرب القهوة معًا بعد العمل غدًا؟" : "Hello Alex. This is my first private message."
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        if cueLifecycle {
            XCTAssertFalse(
                app.staticTexts["chat-gesture-hint"].exists, "Empty conversations have no translated message to reveal")
            XCTAssertEqual(proof()["gesture_policy_seen"] as? Bool, false)
        }
        if pendingPair {
            let toggle = app.buttons["chat-autoplay-toggle"]
            XCTAssertTrue(toggle.waitForExistence(timeout: 10))
            toggle.tap()
            _ = observe("pending-pair-autoplay-enabled-before-new-send") {
                (($0["pending_pair"] as? [String: Any])?["playback"] as? [String: Any])?["enabled"] as? Bool == true
            }
        }
        input.tap()
        input.typeText(firstText)
        if fullTranslation {
            XCTAssertEqual(input.value as? String, firstText, "Keep exact typed draft before any Send attempt")
            let keyboard = app.keyboards.firstMatch, send = app.buttons["message-send"]
            XCTAssertTrue(keyboard.exists && send.exists)
            let data: [String: Any] = [
                "input": [
                    "x": input.frame.minX, "y": input.frame.minY, "width": input.frame.width,
                    "height": input.frame.height
                ],
                "send": [
                    "x": send.frame.minX, "y": send.frame.minY, "width": send.frame.width, "height": send.frame.height
                ],
                "keyboard": [
                    "x": keyboard.frame.minX, "y": keyboard.frame.minY, "width": keyboard.frame.width,
                    "height": keyboard.frame.height
                ],
                "native": proof()["composition_geometry"] ?? [:]
            ]
            let item = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: data, options: [.sortedKeys]),
                uniformTypeIdentifier: "public.json")
            item.name = "full-message-native-composition-before-send"
            item.lifetime = .keepAlways
            add(item)
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = "full-message-native-composition-before-send"
            png.lifetime = .keepAlways
            add(png)
            XCTAssertLessThanOrEqual(
                send.frame.maxY, keyboard.frame.minY - 1,
                "Actual Send must be above native IME, never tap a keyboard key behind its AX frame")
            XCTAssertGreaterThanOrEqual(send.frame.minY, app.navigationBars[marketing ? "Maya" : "Alex"].frame.maxY)
        }
        if cueLifecycle {
            let cue = app.staticTexts["chat-gesture-hint"]
            XCTAssertTrue(app.keyboards.firstMatch.exists)
            XCTAssertFalse(cue.exists, "Actual focused editor defers cue accessibility")
            XCTAssertEqual(proof()["gesture_policy_seen"] as? Bool, false, "Typing is not learning a message gesture")
            try dismissKeyboardByNativeDrag(in: app, phase: "before-first-send")
            XCTAssertTrue(visibleKeyboardFrame(in: app).isEmpty)
            XCTAssertFalse(cue.exists, "Dismissing the keyboard cannot make an empty conversation eligible")
            XCTAssertEqual(input.value as? String, firstText)
        }
        app.buttons["message-send"].tap()
        let first = observe("signal-peer-accepted-exact-first-message") {
            $0["peer_decryptions"] as? Int == 1 && ($0["accepted_ids"] as? [String])?.count == 1
        }
        let outgoingID = try XCTUnwrap((first["accepted_ids"] as? [String])?.first)
        if whileOpenPreview {
            app.navigationBars.buttons["BackButton"].firstMatch.tap()
            XCTAssertTrue(app.navigationBars["Chats"].waitForExistence(timeout: 5))
            XCUIDevice.shared.press(.home)
            app.activate()
            let banner = app.buttons["foreground-message-preview"]
            XCTAssertTrue(banner.waitForExistence(timeout: 6))
            XCTAssertTrue(banner.label.contains("Your private message arrived."))
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "settings-live-foreground-preview"
            shot.lifetime = .keepAlways
            add(shot)
            banner.tap()
            XCTAssertTrue(
                app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.waitForExistence(
                    timeout: 5))
            XCTAssertFalse(banner.exists)
            _ = observe("one-committed-peer-reply-opened") {
                $0["receipts"] as? Int == 1 && $0["peer_decryptions"] as? Int == 1
            }
            return
        }
        // Real foreground transition invokes ConnectedChatRoot synchronization.
        if pendingPair {
            _ = observe("pending-pair-outgoing-held-before-native-refresh") {
                guard let pair = $0["pending_pair"] as? [String: Any], let playback = pair["playback"] as? [String: Any]
                else { return false }
                return pair["held_calls"] as? Int == 1 && playback["enabled"] as? Bool == true
                    && !(playback["automatic_id"] as? String ?? "").isEmpty
            }
            if !visibleKeyboardFrame(in: app).isEmpty {
                try dismissKeyboardByNativeDrag(in: app, phase: "pending-pair-before-native-refresh")
            }
            let settledViewport = XCTNSPredicateExpectation(
                predicate: NSPredicate { _, _ in
                    let latest = (proof()["full_message_geometry"] as? [[String: Any]])?.last {
                        $0["event"] as? String == "full_message_scroll_geometry"
                    }
                    return latest?["composing"] as? Bool == false
                }, object: app)
            XCTAssertEqual(XCTWaiter.wait(for: [settledViewport], timeout: 5), .completed)
            let scrollGeometry = try XCTUnwrap(
                (proof()["full_message_geometry"] as? [[String: Any]])?.last {
                    $0["event"] as? String == "full_message_scroll_geometry"
                })
            let topInset = try XCTUnwrap(scrollGeometry["inset_top"] as? Double)
            let timeline = app.scrollViews["conversation-timeline"], bar = app.navigationBars["Alex"]
            // AX's ScrollView frame spans the full screen, including the cue
            // safe-area inset; the gesture must start in its actual content.
            let usableTop = max(max(timeline.frame.minY, bar.frame.maxY), app.frame.minY + CGFloat(topInset))
            let start = CGPoint(x: timeline.frame.midX, y: usableTop + 24)
            let end = CGPoint(x: start.x, y: min(input.frame.minY - 16, start.y + 260))
            XCTAssertGreaterThan(end.y - start.y, 100)
            XCTAssertTrue(timeline.frame.contains(start))
            XCTAssertTrue(timeline.frame.contains(end))
            let gesture = XCTAttachment(
                data: try JSONSerialization.data(
                    withJSONObject: [
                        "start": ["x": start.x, "y": start.y], "end": ["x": end.x, "y": end.y],
                        "native_scroll": scrollGeometry
                    ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
            gesture.name = "pending-pair-native-content-refresh-gesture"
            gesture.lifetime = .keepAlways
            add(gesture)
            let origin = app.coordinate(withNormalizedOffset: .zero)
            origin.withOffset(CGVector(dx: start.x - app.frame.minX, dy: start.y - app.frame.minY))
                .press(
                    forDuration: 0.05,
                    thenDragTo: origin.withOffset(CGVector(dx: end.x - app.frame.minX, dy: end.y - app.frame.minY)),
                    withVelocity: .slow, thenHoldForDuration: 0)
            // The real production refreshable action fetches the queued encrypted
            // reply without a background transition that would stop autoplay.
        } else {
            XCUIDevice.shared.press(.home)
            app.activate()
        }
        let firstReply = marketing ? "Yes! Let's meet at ten." : "Your private message arrived."
        _ = observe("first-incoming-received-and-receipted") {
            $0["receipts"] as? Int == 1 && ($0["texts"] as? [String])?.contains(firstReply) == true
        }
        if fullTranslation {
            if securityReview {
                try checkSecurityNumber(in: app, arguments: arguments, evidence: proof)
                return
            }
            if plansReview {
                try checkCardlessPlans(in: app, arguments: arguments, evidence: proof)
                return
            }
            if notificationNavigation {
                try checkSystemNotification(in: app, evidence: proof)
                return
            }
            if marketing {
                try captureNaturalCoffeeFriend(in: app, evidence: proof)
                return
            }
            if pendingPair {
                try checkPendingPairAtActualRoot(in: app, evidence: proof)
                return
            }
            if cueLifecycle {
                try checkDeferredCueAfterMessages(in: app, evidence: proof)
                return
            }
            if backupValidation {
                try checkBackupValidation(in: app, largest: largest, evidence: proof)
                return
            }
            if draftBoundary {
                if copyBot {
                    app.navigationBars["Alex"].buttons["BackButton"].tap()
                    app.staticTexts["vBot"].firstMatch.tap()
                }
                try checkDraftBoundary(in: app, bot: copyBot, evidence: proof)
                return
            }
            try checkFullPracticeTranslation(in: app, arguments: arguments, largest: largest, evidence: proof)
            if copyOriginal {
                XCTAssertEqual(proof()["bot_active"] as? Bool, true)
                if copyBot {
                    app.navigationBars["Alex"].buttons["BackButton"].tap()
                    app.staticTexts["vBot"].firstMatch.tap()
                }
                try checkTouchCopy(in: app, bot: copyBot, evidence: proof)
                return
            }
            if settingsInvite {
                // Current full-message flow ends inside the actual conversation
                // after encrypted-cache relaunch, before any retired reading menu.
                app.navigationBars["Alex"].buttons["BackButton"].tap()
                app.buttons["Your profile and settings"].tap()
                let navigation = app.navigationBars["Settings"]
                XCTAssertTrue(navigation.waitForExistence(timeout: 10))
                let form = app.collectionViews.firstMatch
                XCTAssertTrue(form.waitForExistence(timeout: 10))
                var currentSettingsCategory: UIContentSizeCategory =
                    largest ? .accessibilityExtraExtraExtraLarge : .large
                func settingsAudit(_ phase: String) throws {
                    if settingsInteractionOnly {
                        let record = XCTAttachment(
                            data: try JSONSerialization.data(
                                withJSONObject: [
                                    "phase": phase, "accessibility_audit": "NOT RUN",
                                    "reason":
                                        "Explicit user-interaction qualification; original strict audit probes and raw RED results are retained separately"
                                ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
                        record.name = "settings-interaction-audit-not-run-" + phase
                        record.lifetime = .keepAlways
                        add(record)
                    } else {
                        try audit(phase)
                    }
                }
                func recordSettingsType(_ phase: String, category: UIContentSizeCategory? = nil) throws {
                    let requestedAt = ProcessInfo.processInfo.systemUptime
                    let fresh = XCTNSPredicateExpectation(
                        predicate: NSPredicate { _, _ in
                            guard let sample = proof()["system_type_diagnostic"] as? [String: Any],
                                let time = sample["sample_uptime"] as? Double
                            else { return false }
                            return time >= requestedAt
                        }, object: evidence)
                    XCTAssertEqual(XCTWaiter.wait(for: [fresh], timeout: 5), .completed)
                    let sample = try XCTUnwrap(proof()["system_type_diagnostic"] as? [String: Any])
                    let expected = (category ?? currentSettingsCategory).rawValue
                    XCTAssertEqual(sample["application_category"] as? String, expected)
                    if settingsSystemType {
                        XCTAssertEqual(
                            sample["argument_override_present"] as? Bool, false,
                            "Actual simulator category must reach app/window without a launch-size override")
                    }
                    let scenes = try XCTUnwrap(sample["scenes"] as? [[String: Any]])
                    let active = scenes.filter { $0["foreground_active"] as? Bool == true }
                    XCTAssertFalse(active.isEmpty)
                    var visibleWindows = 0
                    for scene in active {
                        XCTAssertEqual(scene["category"] as? String, expected)
                        for window in scene["windows"] as? [[String: Any]] ?? []
                        where
                            window["is_hidden"] as? Bool == false && (window["alpha"] as? Double ?? 0) > 0
                            && window["has_root"] as? Bool == true && (window["width"] as? Double ?? 0) > 0
                            && (window["height"] as? Double ?? 0) > 0
                        {
                            visibleWindows += 1
                            XCTAssertEqual(window["category"] as? String, expected)
                        }
                    }
                    XCTAssertGreaterThan(visibleWindows, 0)
                    // The existing proof is periodic, not synchronous with the
                    // audit callback. Keep the raw sample and actual screenshot.
                    let record = XCTAttachment(
                        data: try JSONSerialization.data(withJSONObject: sample, options: [.sortedKeys]),
                        uniformTypeIdentifier: "public.json")
                    record.name = "settings-invite-native-type-" + phase
                    record.lifetime = .keepAlways
                    add(record)
                    let image = XCTAttachment(screenshot: app.screenshot())
                    image.name = "settings-invite-" + phase
                    image.lifetime = .keepAlways
                    add(image)
                }
                let invite = app.buttons["settings-invite-friend"]
                XCTAssertTrue(invite.waitForExistence(timeout: 10))
                reveal(invite, scrollContainer: form, navigationBar: navigation)
                XCTAssertEqual(invite.label, "Invite a friend")
                XCTAssertTrue(invite.isHittable)
                XCTAssertGreaterThanOrEqual(invite.frame.width, 44)
                XCTAssertGreaterThanOrEqual(invite.frame.height, 44)
                try recordSettingsType("profile-before-audit")
                // Existing audit records ALL native issues and returns false
                // for each; no issue type, element, text, or color is excluded.
                try settingsAudit("full-message-settings-invite-profile")
                try recordSettingsType("profile-after-audit")
                reveal(invite, scrollContainer: form, navigationBar: navigation)
                invite.tap()
                // Actual iOS26 system presentation: the compact large-type
                // card has View More, not a visible Copy/Close control.
                let share = app.otherElements["ShareSheet.RemoteContainerView"].firstMatch
                XCTAssertTrue(
                    share.waitForExistence(timeout: 10), "Invite must open the real system share presentation")
                XCTAssertTrue(share.collectionViews["activityCollectionView"].exists)
                let caption = share.otherElements["LP.CaptionBar.BottomCaption"].firstMatch
                XCTAssertTrue(caption.exists)
                XCTAssertTrue(caption.label.contains("@firstmonth_qa"))
                XCTAssertTrue(
                    caption.label.contains(
                        "https://api.mambovipi.app/invite/join/" + String(repeating: "a", count: 43)),
                    "System preview must contain the actual owned invitation")
                let shareImage = XCTAttachment(screenshot: app.screenshot())
                shareImage.name = "settings-invite-system-share-sheet"
                shareImage.lifetime = .keepAlways
                add(shareImage)
                let shareTree = XCTAttachment(string: app.debugDescription)
                shareTree.name = "settings-invite-system-share-tree"
                shareTree.lifetime = .keepAlways
                add(shareTree)
                // Both retained original cards are popovers below the task
                // title. A native tap outside cancels without choosing any
                // recipient, Copy, Save, or other system activity.
                let cancelPoint = CGPoint(x: navigation.frame.midX, y: navigation.frame.midY)
                XCTAssertFalse(share.frame.contains(cancelPoint))
                app.coordinate(withNormalizedOffset: .zero).withOffset(
                    CGVector(dx: cancelPoint.x - app.frame.minX, dy: cancelPoint.y - app.frame.minY)
                ).tap()
                XCTAssertEqual(
                    XCTWaiter.wait(
                        for: [
                            XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in !share.exists }, object: share)
                        ], timeout: 10), .completed, "The actual system container must disappear")
                XCTAssertTrue(navigation.waitForExistence(timeout: 10))
                reveal(invite, scrollContainer: form, navigationBar: navigation)
                XCTAssertTrue(invite.isHittable, "Settings controls must recover after native cancellation")
                // Capture the named normal-audit rows at each genuinely
                // observed app/window category. No dynamic environment or
                // audit issue is overridden; these are actual native frames.
                func recordNamedRows(_ category: UIContentSizeCategory, phase: String) throws {
                    var namedRows: [[String: Any]] = []
                    for title in ["Notifications", "Subscriptions", "Chat backup"] {
                        let button = form.buttons[title].firstMatch
                        reveal(button, scrollContainer: form, navigationBar: navigation)
                        let label = button.staticTexts[title].firstMatch
                        for _ in 0..<8
                        where label.exists
                            && (label.frame.minY < navigation.frame.maxY || label.frame.maxY > app.frame.maxY)
                        {
                            if label.frame.minY < navigation.frame.maxY { form.swipeDown() } else { form.swipeUp() }
                        }
                        XCTAssertTrue(label.exists)
                        XCTAssertTrue(button.isHittable)
                        let expectedFont = UIFont.preferredFont(
                            forTextStyle: .body,
                            compatibleWith: UITraitCollection(preferredContentSizeCategory: category))
                        let screenshot = app.screenshot()
                        let pixels = try XCTUnwrap(screenshot.image.cgImage)
                        let scale = CGFloat(pixels.width) / app.frame.width
                        XCTAssertGreaterThan(scale, 0)
                        // AX and UIFont report fractional points independently.
                        // Compare at the actual captured physical-pixel grid;
                        // this still rejects a full one-pixel shortfall.
                        let actualLinePixels = (label.frame.height * scale).rounded()
                        let requiredLinePixels = (expectedFont.lineHeight * scale).rounded()
                        XCTAssertGreaterThanOrEqual(
                            actualLinePixels, requiredLinePixels,
                            "A revealed native text line must scale with its actual category")
                        XCTAssertGreaterThanOrEqual(label.frame.minY + 0.001, navigation.frame.maxY)
                        XCTAssertLessThanOrEqual(
                            label.frame.maxY, app.frame.maxY + 0.001,
                            "Full named label must be inside the native viewport")
                        namedRows.append([
                            "label": title, "text_height": label.frame.height, "text_width": label.frame.width,
                            "text_y": label.frame.minY, "button_height": button.frame.height,
                            "category": category.rawValue, "native_body_point_size": expectedFont.pointSize,
                            "native_body_line_height": expectedFont.lineHeight, "capture_scale": scale,
                            "text_height_pixels": actualLinePixels, "required_line_pixels": requiredLinePixels,
                            "actual_system_category_mode": settingsSystemType
                        ])
                        let image = XCTAttachment(screenshot: screenshot)
                        image.name = "settings-native-named-row-" + phase + "-" + title
                        image.lifetime = .keepAlways
                        add(image)
                    }
                    let named = XCTAttachment(
                        data: try JSONSerialization.data(withJSONObject: namedRows, options: [.sortedKeys]),
                        uniformTypeIdentifier: "public.json")
                    named.name = "settings-native-named-row-geometry-" + phase
                    named.lifetime = .keepAlways
                    add(named)
                }
                try recordNamedRows(largest ? .accessibilityExtraExtraExtraLarge : .large, phase: "initial")
                if !settingsInteractionOnly, let directory = liveDirectory, let liveRun, let liveNonce {
                    // Exercise every public category while the SAME Settings
                    // view remains alive. Initial Large plus this sequence
                    // covers all twelve, and ends back at Large.
                    let categories: [(String, UIContentSizeCategory)] = [
                        ("extra-small", .extraSmall), ("small", .small), ("medium", .medium),
                        ("extra-large", .extraLarge), ("extra-extra-large", .extraExtraLarge),
                        ("extra-extra-extra-large", .extraExtraExtraLarge),
                        ("accessibility-medium", .accessibilityMedium), ("accessibility-large", .accessibilityLarge),
                        ("accessibility-extra-large", .accessibilityExtraLarge),
                        ("accessibility-extra-extra-large", .accessibilityExtraExtraLarge),
                        ("accessibility-extra-extra-extra-large", .accessibilityExtraExtraExtraLarge), ("large", .large)
                    ]
                    for (index, pair) in categories.enumerated() {
                        let (requested, category) = pair
                        let request: [String: Any] = [
                            "run": liveRun, "nonce": liveNonce, "index": index, "category": requested
                        ]
                        try JSONSerialization.data(withJSONObject: request, options: .sortedKeys).write(
                            to: directory.appendingPathComponent("request.json"), options: .atomic)
                        let ackPath = directory.appendingPathComponent("ack.json")
                        let ack = XCTNSPredicateExpectation(
                            predicate: NSPredicate { _, _ in
                                guard let data = try? Data(contentsOf: ackPath),
                                    let value = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
                                else { return false }
                                return value["run"] as? String == liveRun && value["nonce"] as? String == liveNonce
                                    && value["index"] as? Int == index
                                    && value["actual_category"] as? String == requested
                            }, object: nil)
                        XCTAssertEqual(
                            XCTWaiter.wait(for: [ack], timeout: 20), .completed,
                            "Native controller must acknowledge the exact owned OS category")
                        try recordSettingsType("live-" + requested, category: category)
                        try recordNamedRows(category, phase: "live-" + requested)
                        try audit("full-message-settings-live-" + requested)
                        try recordSettingsType("live-after-audit-" + requested, category: category)
                    }
                }
                let maker = app.staticTexts["settings-maker-value"]
                // Form rows may be lazy at large type; scroll the real Form
                // until the value exists before using its measured hit geometry.
                for _ in 0..<16 where !maker.exists { form.swipeUp() }
                XCTAssertTrue(maker.exists)
                reveal(maker, scrollContainer: form, navigationBar: navigation)
                XCTAssertEqual(
                    maker.label, "Made by, FallSoft.Co", "The actual native LabeledContent combines its label and value"
                )
                XCTAssertGreaterThan(maker.frame.width, 0)
                XCTAssertGreaterThan(maker.frame.height, 0)
                XCTAssertGreaterThanOrEqual(maker.frame.minY, navigation.frame.maxY)
                XCTAssertLessThanOrEqual(maker.frame.maxY, form.frame.maxY + 1)
                // Retained pre-audit trees expose real Form Cell descendants;
                // record the fresh native query too, so post-audit emptiness is
                // not confused with an unsupported readiness selector.
                XCTAssertGreaterThan(form.cells.count, 0, "The actual pre-audit Form must expose cells")
                try recordSettingsType("maker-before-audit")
                try settingsAudit("full-message-settings-readable-maker-value")
                try recordSettingsType("maker-after-audit")
                let recoveryPrefix = settingsInteractionOnly ? "settings-interaction-" : "settings-postaudit-"
                func retainRecovery(_ stage: String) throws {
                    for (kind, screenshot) in [("app", app.screenshot()), ("screen", XCUIScreen.main.screenshot())] {
                        let image = XCTAttachment(screenshot: screenshot)
                        image.name = recoveryPrefix + stage + "-" + kind
                        image.lifetime = .keepAlways
                        add(image)
                    }
                    let tree = XCTAttachment(string: app.debugDescription)
                    tree.name = recoveryPrefix + stage + "-tree"
                    tree.lifetime = .keepAlways
                    add(tree)
                    let record = XCTAttachment(
                        data: try JSONSerialization.data(
                            withJSONObject: [
                                "stage": stage, "captured_uptime": ProcessInfo.processInfo.systemUptime,
                                "settings_interaction_only": settingsInteractionOnly,
                                "collection_cells": form.cells.count,
                                "sample": proof()["system_type_diagnostic"] ?? NSNull()
                            ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
                    record.name = recoveryPrefix + stage + "-window-state"
                    record.lifetime = .keepAlways
                    add(record)
                }
                // Preserve the first frame before any recovery scrolling. In
                // strict mode this includes the observed audit-associated blank.
                try retainRecovery("initial")
                let bodyReady = XCTNSPredicateExpectation(
                    predicate: NSPredicate { _, _ in
                        navigation.exists && form.exists && form.cells.count > 0
                    }, object: form)
                guard XCTWaiter.wait(for: [bodyReady], timeout: 10) == .completed else {
                    try retainRecovery("body-timeout")
                    XCTFail("The actual Settings body must be present before user interaction")
                    throw NSError(domain: "VipiSettingsRecovery", code: 1)
                }
                func recognizePaint(_ region: CGRect, geometry: inout [String: Any]) throws -> [String] {
                    let screenshot = XCUIScreen.main.screenshot()
                    guard screenshot.image.imageOrientation == .up, let raster = screenshot.image.cgImage else {
                        throw NSError(
                            domain: "VipiSettingsPaint", code: 1,
                            userInfo: [NSLocalizedDescriptionKey: "Expected upright native portrait raster"])
                    }
                    // Target window/screen metadata comes from the app process;
                    // the runner's UIScreen.main is not the target authority.
                    let sample = proof()["system_type_diagnostic"] as? [String: Any] ?? [:]
                    let windows = (sample["scenes"] as? [[String: Any]] ?? [])
                        .filter { $0["foreground_active"] as? Bool == true }
                        .flatMap { $0["windows"] as? [[String: Any]] ?? [] }
                        .filter {
                            $0["is_key"] as? Bool == true && $0["is_hidden"] as? Bool == false
                                && ($0["alpha"] as? Double ?? 0) > 0
                        }
                    let frame = app.frame
                    geometry = [
                        "app_x": frame.minX, "app_y": frame.minY, "app_width": frame.width, "app_height": frame.height,
                        "raster_width": raster.width, "raster_height": raster.height, "target_windows": windows
                    ]
                    guard windows.count == 1, let window = windows.first,
                        let wx = window["window_x"] as? Double, let wy = window["window_y"] as? Double,
                        let ww = window["width"] as? Double, let wh = window["height"] as? Double,
                        let sx = window["screen_x"] as? Double, let sy = window["screen_y"] as? Double,
                        let sw = window["screen_width"] as? Double, let sh = window["screen_height"] as? Double,
                        let nativeScale = window["screen_scale"] as? Double,
                        abs(wx - Double(frame.minX)) < 0.001, abs(wy - Double(frame.minY)) < 0.001,
                        abs(ww - Double(frame.width)) < 0.001, abs(wh - Double(frame.height)) < 0.001,
                        abs(sx - Double(frame.minX)) < 0.001, abs(sy - Double(frame.minY)) < 0.001,
                        abs(sw - Double(frame.width)) < 0.001, abs(sh - Double(frame.height)) < 0.001,
                        sw > 0, sh > sw, nativeScale > 0
                    else {
                        throw NSError(
                            domain: "VipiSettingsPaint", code: 2,
                            userInfo: [
                                NSLocalizedDescriptionKey: "Target app/key-window/screen coordinates do not match"
                            ])
                    }
                    let scaleX = Double(raster.width) / sw, scaleY = Double(raster.height) / sh
                    geometry["scale_x"] = scaleX
                    geometry["scale_y"] = scaleY
                    guard scaleX > 0, abs(scaleX - scaleY) < 0.001, abs(scaleX - nativeScale) < 0.001 else {
                        throw NSError(
                            domain: "VipiSettingsPaint", code: 3,
                            userInfo: [NSLocalizedDescriptionKey: "Native raster does not match target screen scale"])
                    }
                    let visible = region.intersection(frame)
                    guard visible.width > 0, visible.height > 0 else {
                        throw NSError(domain: "VipiSettingsPaint", code: 4)
                    }
                    let request = VNRecognizeTextRequest()
                    request.recognitionLevel = .accurate
                    request.usesLanguageCorrection = false
                    request.recognitionLanguages = ["en-US"]
                    request.regionOfInterest = CGRect(
                        x: (visible.minX - frame.minX) / frame.width,
                        y: 1 - (visible.maxY - frame.minY) / frame.height, width: visible.width / frame.width,
                        height: visible.height / frame.height)
                    geometry["roi"] = [
                        "x": request.regionOfInterest.minX, "y": request.regionOfInterest.minY,
                        "width": request.regionOfInterest.width, "height": request.regionOfInterest.height
                    ]
                    try VNImageRequestHandler(cgImage: raster, orientation: .up, options: [:]).perform([request])
                    return request.results?.compactMap { $0.topCandidates(1).first?.string } ?? []
                }
                func checkLicensesNavigation(_ phase: String) throws {
                    let licenses = form.buttons["Licenses and notices"].firstMatch
                    reveal(licenses, scrollContainer: form, navigationBar: navigation)
                    XCTAssertTrue(licenses.exists && licenses.isHittable)
                    var lastPaint: [String] = []
                    var lastPaintError = ""
                    var lastGeometry: [String: Any] = [:]
                    let painted = XCTNSPredicateExpectation(
                        predicate: NSPredicate { _, _ in
                            do {
                                lastPaint = try recognizePaint(licenses.frame, geometry: &lastGeometry)
                                lastPaintError = ""
                                let text = lastPaint.joined(separator: " ").split(whereSeparator: { $0.isWhitespace })
                                    .joined(separator: " ")
                                return text.contains("Licenses and notices")
                            } catch {
                                lastPaintError = String(describing: error)
                                return false
                            }
                        }, object: licenses)
                    let paintResult = XCTWaiter.wait(for: [painted], timeout: 10)
                    try retainRecovery(phase + "-licenses-before-navigation")
                    let paintRecord = XCTAttachment(
                        data: try JSONSerialization.data(
                            withJSONObject: [
                                "method":
                                    "Native whole-screen Vision OCR restricted to the actual revealed Licenses row",
                                "recognized": lastPaint, "error": lastPaintError, "geometry": lastGeometry,
                                "completed": paintResult == .completed
                            ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
                    paintRecord.name = recoveryPrefix + phase + "-licenses-paint-proof"
                    paintRecord.lifetime = .keepAlways
                    add(paintRecord)
                    guard paintResult == .completed else {
                        XCTFail("The actual Settings body text must paint before navigation")
                        throw NSError(domain: "VipiSettingsRecovery", code: 2)
                    }
                    licenses.tap()
                    let notices = app.navigationBars["Licenses and notices"]
                    XCTAssertTrue(notices.waitForExistence(timeout: 10))
                    let sourceLink = app.descendants(matching: .any).matching(identifier: "vipi-source-releases")
                        .firstMatch
                    XCTAssertTrue(sourceLink.waitForExistence(timeout: 10))
                    XCTAssertEqual(sourceLink.label, "Vipi source code")
                    let list = app.collectionViews.firstMatch
                    func revealNotice(_ target: XCUIElement) throws {
                        for _ in 0..<8 {
                            if target.exists {
                                let frame = target.frame
                                if target.isHittable, frame.minY >= notices.frame.maxY + 4,
                                    frame.maxY <= app.frame.maxY - 24
                                {
                                    return
                                }
                                // A present row may miss the retained full-row
                                // margin by only a few points at maximum type.
                                // Move that measured distance rather than a
                                // page swipe that can skip this first entry.
                                let top = max(list.frame.minY, notices.frame.maxY + 4)
                                let bottom = min(list.frame.maxY, app.frame.maxY - 24)
                                let height = bottom - top
                                if height > 0, frame.height <= height,
                                    frame.maxY > top, frame.minY < bottom,
                                    frame.maxY > bottom || frame.minY < top
                                {
                                    let distance =
                                        frame.maxY > bottom
                                        ? min(max(frame.maxY - bottom + 1, 24), height * 0.25)
                                        : -min(max(top - frame.minY + 1, 24), height * 0.25)
                                    let start = app.coordinate(withNormalizedOffset: .zero)
                                        .withOffset(CGVector(dx: list.frame.midX, dy: (top + bottom) / 2))
                                    let end = app.coordinate(withNormalizedOffset: .zero)
                                        .withOffset(CGVector(dx: list.frame.midX, dy: (top + bottom) / 2 - distance))
                                    let drag = XCTAttachment(
                                        data: try JSONSerialization.data(
                                            withJSONObject: [
                                                "row_min_y": frame.minY, "row_max_y": frame.maxY,
                                                "viewport_top": top, "viewport_bottom": bottom,
                                                "start_y": (top + bottom) / 2, "end_y": (top + bottom) / 2 - distance
                                            ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
                                    drag.name = "settings-notice-bounded-native-drag"
                                    drag.lifetime = .keepAlways
                                    add(drag)
                                    start.press(
                                        forDuration: 0.05, thenDragTo: end, withVelocity: .slow, thenHoldForDuration: 0)
                                    continue
                                }
                            }
                            list.swipeUp()
                        }
                        XCTFail("The actual notice row must be reachable by native scrolling")
                    }
                    try revealNotice(sourceLink)
                    try retainRecovery(phase + "-source-releases-link")
                    let licenseEntry = app.buttons["Vipi — GNU Affero General Public License v3"].firstMatch
                    try revealNotice(licenseEntry)
                    XCTAssertTrue(
                        licenseEntry.exists && licenseEntry.isHittable,
                        "A real bundled-notices destination must load after the native touch")
                    try retainRecovery(phase + "-notices-destination")
                    licenseEntry.tap()
                    let licenseText = app.textViews.firstMatch
                    XCTAssertTrue(licenseText.waitForExistence(timeout: 10))
                    XCTAssertTrue((licenseText.value as? String ?? "").contains("GNU AFFERO GENERAL PUBLIC LICENSE"))
                    try retainRecovery(phase + "-bundled-agpl-text")
                    app.navigationBars.firstMatch.buttons.element(boundBy: 0).tap()
                    XCTAssertTrue(notices.waitForExistence(timeout: 10))
                    let settingsBack = notices.buttons["Settings"].firstMatch
                    XCTAssertTrue(settingsBack.exists && settingsBack.isHittable)
                    settingsBack.tap()
                    XCTAssertTrue(navigation.waitForExistence(timeout: 10))
                    XCTAssertTrue(form.cells.count > 0 && licenses.waitForExistence(timeout: 10))
                    try retainRecovery(phase + "-returned-to-settings")
                }
                try checkLicensesNavigation("initial")
                if settingsInteractionOnly, largest {
                    let directory = try XCTUnwrap(
                        liveDirectory, "Maximum interaction qualification requires exactly one owned real-OS transition"
                    )
                    let run = try XCTUnwrap(liveRun), nonce = try XCTUnwrap(liveNonce)
                    try retainRecovery("maximum-before-real-size-change")
                    let requestedAt = ProcessInfo.processInfo.systemUptime
                    let request: [String: Any] = ["run": run, "nonce": nonce, "index": 0, "category": "large"]
                    try JSONSerialization.data(withJSONObject: request, options: .sortedKeys).write(
                        to: directory.appendingPathComponent("request.json"), options: .atomic)
                    let ack = XCTNSPredicateExpectation(
                        predicate: NSPredicate { _, _ in
                            guard let data = try? Data(contentsOf: directory.appendingPathComponent("ack.json")),
                                let value = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
                            else { return false }
                            return value["run"] as? String == run && value["nonce"] as? String == nonce
                                && value["index"] as? Int == 0 && value["actual_category"] as? String == "large"
                        }, object: nil)
                    XCTAssertEqual(
                        XCTWaiter.wait(for: [ack], timeout: 20), .completed,
                        "One native category write followed by bounded raw readback polling")
                    // First post-change capture precedes ANY reveal/swipe. A
                    // transient first layout frame is retained, not discarded.
                    try retainRecovery("size-change-first-frame")
                    currentSettingsCategory = .large
                    try recordSettingsType("size-change-large", category: .large)
                    var bodyPaint: [String] = [], bodyGeometry: [String: Any] = [:], bodyPaintError = ""
                    let settled = XCTNSPredicateExpectation(
                        predicate: NSPredicate { _, _ in
                            guard navigation.exists, form.exists, form.cells.count > 0,
                                let sample = proof()["system_type_diagnostic"] as? [String: Any],
                                (sample["sample_uptime"] as? Double ?? 0) >= requestedAt,
                                sample["application_category"] as? String == UIContentSizeCategory.large.rawValue
                            else { return false }
                            do {
                                let body = form.frame.intersection(
                                    CGRect(
                                        x: app.frame.minX, y: navigation.frame.maxY,
                                        width: app.frame.width, height: app.frame.maxY - navigation.frame.maxY))
                                bodyPaint = try recognizePaint(body, geometry: &bodyGeometry)
                                bodyPaintError = ""
                                // Exclude toolbar/status text: this ROI is the
                                // unchanged, unscrolled Form body only.
                                return bodyPaint.joined(separator: " ").rangeOfCharacter(from: .letters) != nil
                            } catch {
                                bodyPaintError = String(describing: error)
                                return false
                            }
                        }, object: form)
                    let result = XCTWaiter.wait(for: [settled], timeout: 10)
                    try retainRecovery(
                        result == .completed ? "size-change-naturally-settled" : "size-change-body-timeout")
                    let bodyRecord = XCTAttachment(
                        data: try JSONSerialization.data(
                            withJSONObject: [
                                "recognized": bodyPaint, "geometry": bodyGeometry, "error": bodyPaintError,
                                "completed": result == .completed, "helper_scrolls_before_capture": 0
                            ], options: .sortedKeys), uniformTypeIdentifier: "public.json")
                    bodyRecord.name = "settings-interaction-size-change-unscrolled-body-paint"
                    bodyRecord.lifetime = .keepAlways
                    add(bodyRecord)
                    guard result == .completed else {
                        XCTFail(
                            "Settings must naturally retain a real body after the user's OS font change, before helper scrolling"
                        )
                        throw NSError(domain: "VipiSettingsRecovery", code: 3)
                    }
                    // Natural touch navigation remains the paint/interaction
                    // proof; no scroll offset resets or forced layout.
                    try checkLicensesNavigation("after-real-size-change")
                }
                XCTAssertEqual(proof()["unexpected"] as? Int, 0)
                XCTAssertEqual(proof()["purchase_ready"] as? Bool, false)
                XCTAssertEqual(proof()["bot_active"] as? Bool, false)
            }
            return
        }
        if let reading { try checkLiveReading(in: app, kind: reading, original: firstText, evidence: proof) }
        let refused = "Keep this after my free month ends."
        input.tap()
        input.typeText(refused)
        app.buttons["message-send"].tap()
        let expired = observe("server-refuses-next-outgoing-with-original-queue") {
            ($0["expired_posts"] as? Int ?? 0) >= 1 && ($0["expired_ids"] as? [String])?.count == 1
                && ($0["texts"] as? [String])?.contains(refused) == true
        }
        let queuedID = try XCTUnwrap((expired["expired_ids"] as? [String])?.first)
        let refusedIndex = try XCTUnwrap((expired["ids"] as? [String])?.firstIndex(of: queuedID))
        XCTAssertEqual(
            (expired["states"] as? [String])?[refusedIndex], "queued", "A402 retains the exact outgoing queue entry")
        let next = "My next unsent draft."
        XCTAssertNotEqual(next, refused)
        input.typeText(next)
        _ = observe("next-draft-durable-before-process-termination") { $0["draft"] as? String == next }
        app.terminate()
        app.launchArguments = arguments
        app.launch()
        XCTAssertTrue(app.images["inbox-wordmark"].waitForExistence(timeout: 20))
        _ = observe("expired-base-still-receives-encrypted-reply-after-relaunch") {
            $0["receipts"] as? Int == 2 && $0["base_active"] as? Bool == false && $0["registrations"] as? Int == 1
                && ($0["texts"] as? [String])?.contains("You can still read my reply.") == true
                && $0["draft"] as? String == next
        }
        let alex = app.staticTexts["Alex"].firstMatch
        XCTAssertTrue(alex.waitForExistence(timeout: 10))
        alex.tap()
        XCTAssertTrue(input.waitForExistence(timeout: 10))
        XCTAssertEqual(input.value as? String, next)
        let reply = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier == 'immersionText' AND label == %@", "You can still read my reply.")
        ).firstMatch
        XCTAssertTrue(reply.waitForExistence(timeout: 20))
        XCTAssertTrue(reply.isHittable)
        let timeline = app.scrollViews["conversation-timeline"]
        XCTAssertGreaterThanOrEqual(reply.frame.minY, timeline.frame.minY - 1)
        XCTAssertLessThanOrEqual(reply.frame.maxY, timeline.frame.maxY + 1)
        try audit("expired-incoming-and-durable-composer")
        let notice = app.buttons["conversation-notice"]
        XCTAssertTrue(notice.waitForExistence(timeout: 10))
        notice.tap()
        let detail = app.staticTexts["conversation-notice-detail"]
        XCTAssertTrue(detail.waitForExistence(timeout: 10))
        let recovery =
            "Start or restore your Vipi plan in Settings → Subscriptions to send messages. Your saved chats and drafts remain available."
        let blockWarning = "Block status couldn’t be checked. Your last confirmed choice is saved."
        let bothNotices = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                detail.label == recovery + "\n\n" + blockWarning
            }, object: detail)
        XCTAssertEqual(
            XCTWaiter.wait(for: [bothNotices], timeout: 10), .completed,
            "The original connection recovery must precede the distinct local warning in Message status")
        let noticeImage = XCTAttachment(screenshot: app.screenshot())
        noticeImage.name = "first-month-distinct-recovery-and-block-explanations"
        noticeImage.lifetime = .keepAlways
        add(noticeImage)
        if largest {
            // Both paragraphs legitimately exceed a medium sheet at XXXL.
            // Exercise its actual existing scroll view so the second warning
            // is reachable, rather than accepting an offscreen AX label alone.
            let statusScroll = app.scrollViews.containing(.staticText, identifier: "conversation-notice-detail")
                .firstMatch
            XCTAssertTrue(statusScroll.waitForExistence(timeout: 10))
            for _ in 0..<8 where detail.frame.maxY > statusScroll.frame.maxY + 1 { statusScroll.swipeUp() }
            XCTAssertLessThanOrEqual(detail.frame.maxY, statusScroll.frame.maxY + 1)
            let lastParagraph = XCTAttachment(screenshot: app.screenshot())
            lastParagraph.name = "first-month-distinct-recovery-and-block-explanations-bottom"
            lastParagraph.lifetime = .keepAlways
            add(lastParagraph)
            XCTAssertTrue(app.navigationBars["Message status"].buttons["Done"].isHittable)
        }
        app.navigationBars["Message status"].buttons["Done"].tap()
        XCTAssertEqual(input.value as? String, next)
        let final = observe("final-real-root-navigation-and-owned-history") {
            ($0["ids"] as? [String])?.contains(outgoingID) == true
                && ($0["ids"] as? [String])?.contains(queuedID) == true && ($0["texts"] as? [String])?.count == 4
                && $0["profiles"] as? Int == 1 && $0["exchanges"] as? Int == 1
        }
        XCTAssertEqual(final["peer_decryptions"] as? Int, 1)
        XCTAssertEqual(final["expired_ids"] as? [String], [queuedID])
        let retainedIndex = try XCTUnwrap((final["ids"] as? [String])?.firstIndex(of: queuedID))
        XCTAssertEqual((final["states"] as? [String])?[retainedIndex], "queued")
        app.navigationBars["Alex"].buttons["BackButton"].tap()
        app.buttons["Your profile and settings"].tap()
        let settingsNavigation = app.navigationBars["Settings"]
        XCTAssertTrue(settingsNavigation.waitForExistence(timeout: 10))
        let settingsScroll = app.collectionViews.firstMatch
        XCTAssertTrue(settingsScroll.waitForExistence(timeout: 10))
        // Retain the profile/word-controls state that exposed R08's named
        // issues, as well as the later appearance/subscription neighborhood.
        try audit("settings-profile-and-word-controls")
        let subscriptions = app.buttons["Subscriptions"]
        reveal(subscriptions, scrollContainer: settingsScroll, navigationBar: settingsNavigation)
        try audit("settings-language-density-and-appearance")
        // Audit scrolling can leave a hittable row behind the native bar.
        // Unlike a pinned onboarding CTA, this row needs its real tap point
        // inside this owning Form and below its actual navigation bar.
        reveal(subscriptions, scrollContainer: settingsScroll, navigationBar: settingsNavigation)
        subscriptions.tap()
        XCTAssertTrue(app.navigationBars["Subscriptions"].waitForExistence(timeout: 10))
        let base = app.buttons.matching(NSPredicate(format: "label BEGINSWITH 'Vipi' AND label CONTAINS 'See plan'"))
            .firstMatch
        XCTAssertTrue(base.waitForExistence(timeout: 20))
        reveal(base)
        base.tap()
        XCTAssertTrue(
            app.staticTexts["Your free Vipi access has ended. Subscribe to continue chatting."].waitForExistence(
                timeout: 10))
        try audit("expired-base-plan-no-checkout")
        app.navigationBars["Vipi"].buttons["Subscriptions"].tap()
        app.navigationBars["Subscriptions"].buttons["Settings"].tap()
        app.navigationBars["Settings"].buttons["BackButton"].tap()
        XCTAssertTrue(alex.waitForExistence(timeout: 10))
        alex.tap()
        XCTAssertEqual(input.value as? String, next)
    }

    private func checkLiveReading(
        in app: XCUIApplication, kind: String, original: String,
        evidence: @escaping () -> [String: Any]
    ) throws {
        // Native navigation dismisses the software keyboard without mutating
        // the draft, forcing a presentation or overriding detected language.
        app.navigationBars["Alex"].buttons["BackButton"].tap()
        let alex = app.staticTexts["Alex"].firstMatch
        XCTAssertTrue(alex.waitForExistence(timeout: 10))
        alex.tap()
        let prefix = kind == "en-zh" ? "Can we have" : "هل يمكن"
        let paragraph = app.descendants(matching: .any).matching(
            NSPredicate(
                format:
                    "identifier == 'immersionText' AND label BEGINSWITH %@", prefix)
        ).firstMatch
        XCTAssertTrue(paragraph.waitForExistence(timeout: 20))
        let target = kind == "en-zh" ? "kāfēi" : "tomorrow"
        let targetVisible = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in paragraph.label.contains(target) }, object: paragraph)
        XCTAssertEqual(
            XCTWaiter.wait(for: [targetVisible], timeout: 25), .completed,
            "The default engine must independently prepare a real slot; generic chat text does not qualify")
        let baseline = paragraph.frame
        let audio = try XCTUnwrap(
            app.buttons.matching(identifier: "messageListen").allElementsBoundByIndex
                .min { abs($0.frame.midY - baseline.maxY) < abs($1.frame.midY - baseline.maxY) })
        let audioFrame = audio.frame
        var observations: [[String: Any]] = []
        var previous = "", changes = 0
        let deadline = Date().addingTimeInterval(30)
        while Date() < deadline && changes < 3 {
            let label = paragraph.label
            if label != previous {
                if !previous.isEmpty { changes += 1 }
                previous = label
                let frame = paragraph.frame, play = audio.frame
                observations.append([
                    "label": label, "body_x": frame.minX, "body_y": frame.minY,
                    "body_width": frame.width, "body_height": frame.height,
                    "audio_x": play.minX, "audio_y": play.minY, "audio_width": play.width, "audio_height": play.height
                ])
                XCTAssertEqual(frame.minX, baseline.minX, accuracy: 0.5)
                XCTAssertEqual(frame.width, baseline.width, accuracy: 0.5)
                XCTAssertEqual(frame.height, baseline.height, accuracy: 0.5)
                XCTAssertEqual(play.minX, audioFrame.minX, accuracy: 0.5)
                XCTAssertEqual(play.minY, audioFrame.minY, accuracy: 0.5)
                let png = XCTAttachment(screenshot: app.screenshot())
                png.name = "actual-chat-" + kind + "-face-" + String(changes)
                png.lifetime = .keepAlways
                add(png)
            }
            Thread.sleep(forTimeInterval: 0.2)
        }
        XCTAssertGreaterThanOrEqual(changes, 3)
        XCTAssertTrue(observations.contains { ($0["label"] as? String)?.contains(target) == true })
        if kind == "en-zh" {
            // Marked pinyin must be actual displayed text, not an unmarked
            // approximation or a supplied-target component preview.
            XCTAssertTrue(observations.contains { ($0["label"] as? String)?.contains("míngtiān") == true })
            openMessageReadingOptions(in: app, paragraph: paragraph)
            tapNativeMenuButton("Show original script", in: app)
            let script = XCTNSPredicateExpectation(
                predicate: NSPredicate { _, _ in
                    paragraph.label.contains("咖啡") && paragraph.label.contains("明天")
                }, object: paragraph)
            XCTAssertEqual(XCTWaiter.wait(for: [script], timeout: 12), .completed)
            XCTAssertEqual(paragraph.frame.width, baseline.width, accuracy: 0.5)
            XCTAssertEqual(audio.frame.minX, audioFrame.minX, accuracy: 0.5)
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = "actual-chat-en-zh-native-script"
            png.lifetime = .keepAlways
            add(png)
            openMessageReadingOptions(in: app, paragraph: paragraph)
            tapNativeMenuButton("Show Latin letters", in: app)
        }
        openMessageReadingOptions(in: app, paragraph: paragraph)
        tapNativeMenuButton("Pause word switching", in: app)
        let slots = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'immersion-word-'"))
        let word = try XCTUnwrap(
            slots.allElementsBoundByIndex.first { baseline.insetBy(dx: -1, dy: -1).contains($0.frame) })
        let before = word.label
        let playedBefore = evidence()["speech_played"] as? Int ?? 0
        word.tap()
        XCTAssertEqual(
            XCTWaiter.wait(
                for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in word.label != before }, object: word)],
                timeout: 5), .completed)
        XCTAssertEqual(paragraph.frame.width, baseline.width, accuracy: 0.5)
        XCTAssertEqual(audio.frame.minX, audioFrame.minX, accuracy: 0.5)
        let played = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                (evidence()["speech_played"] as? Int ?? 0) > playedBefore
            }, object: app)
        XCTAssertEqual(
            XCTWaiter.wait(for: [played], timeout: 20), .completed,
            "A Stop label alone cannot prove real audio output; require AVAudioPlayerNode's current-epoch dataPlayedBack callback"
        )
        let output = try XCTUnwrap(evidence()["speech_last_output"] as? [String: Any])
        let input = try XCTUnwrap(evidence()["speech_last_input"] as? [String: Any])
        XCTAssertEqual(output["callback"] as? String, "dataPlayedBack")
        XCTAssertTrue(output["engine_running"] as? Bool == true)
        XCTAssertGreaterThan(output["node_sample_time"] as? Double ?? 0, 0)
        XCTAssertGreaterThan(output["frames"] as? Double ?? 0, 0)
        XCTAssertEqual(input["message_id"] as? String, output["message_id"] as? String)
        let inputs = try XCTUnwrap(input["inputs"] as? [[String: Any]])
        XCTAssertEqual(inputs.count, 1)
        XCTAssertEqual(inputs.first?["language"] as? String, kind == "en-zh" ? "zh" : "en")
        let expectedNativeWords = kind == "en-zh" ? ["咖啡", "明天"] : ["tomorrow"]
        let hashes = Set(
            expectedNativeWords.map { SHA256.hash(data: Data($0.utf8)).map { String(format: "%02x", $0) }.joined() })
        XCTAssertTrue(hashes.contains(inputs.first?["sha256"] as? String ?? ""))
        let gestureImage = XCTAttachment(screenshot: app.screenshot())
        gestureImage.name = "actual-chat-" + kind + "-word-tap-played"
        gestureImage.lifetime = .keepAlways
        add(gestureImage)
        if audio.label == "Stop listening" { audio.tap() }
        openMessageReadingOptions(in: app, paragraph: paragraph)
        selectReadingMode("Original message", in: app)
        XCTAssertEqual(paragraph.label, original)
        openMessageReadingOptions(in: app, paragraph: paragraph)
        selectReadingMode("Word switching", in: app)
        let report: [String: Any] = [
            "kind": kind, "source": original, "observations": observations,
            "source_preserved_after_native_mode_action": true, "automatic_language_detection": true,
            "supplied_target_or_provider": false, "physical_acoustics_claim": false,
            "actual_speech_input": input, "actual_speech_output": output
        ]
        let data = XCTAttachment(
            data: try JSONSerialization.data(withJSONObject: report, options: [.sortedKeys]),
            uniformTypeIdentifier: "public.json")
        data.name = "actual-chat-" + kind + "-default-engine-reading-geometry"
        data.lifetime = .keepAlways
        add(data)
    }
}

/// Production rows and UIKit recognizers; explicit controlled reader/translation
/// only. Native command routing is asserted, never acoustic/model correctness.
@MainActor final class ReadingStatusRowInteractionTests: XCTestCase {
    func testInitiallyHiddenReadingFailureKeepsWrappedRTLMaximumGeometry() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned isolated QA app only")
        }
        continueAfterFailure = false
        let app = XCUIApplication(), run = UUID().uuidString.lowercased()
        app.launchArguments = [
            "-vipi-reading-status-ui-qa", "-vipi-reading-status-run", run,
            "-vipi-reading-status-start-native-script", "-AppleLanguages", "(ar)", "-AppleLocale", "ar_SA",
            "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryAccessibilityXXXL"
        ]
        launchPortraitApp(app)
        addTeardownBlock { @MainActor in
            app.terminate()
            app.launchArguments = [
                "-vipi-reading-status-ui-qa", "-vipi-reading-status-run", run, "-vipi-reading-status-cleanup"
            ]
            app.launch()
            XCTAssertTrue(app.staticTexts["reading-status-ui-cleaned"].waitForExistence(timeout: 10))
            app.terminate()
        }
        let prefix = "reading-status-ui-proof|"
        let evidence = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", prefix))
            .firstMatch
        XCTAssertTrue(evidence.waitForExistence(timeout: 10))
        func proof() -> [String: Any] {
            guard evidence.exists, let bytes = String(evidence.identifier.dropFirst(prefix.count)).data(using: .utf8),
                let value = try? JSONSerialization.jsonObject(with: bytes) as? [String: Any]
            else { return [:] }
            return value
        }
        func wait(_ phase: String, _ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: evidence)],
                    timeout: 12), .completed, phase)
        }
        func paragraph(_ text: String) -> XCUIElement {
            app.descendants(matching: .any).matching(
                NSPredicate(format: "identifier == 'immersionText' AND label == %@", text)
            ).firstMatch
        }
        let bank = paragraph("銀行"), literal = paragraph("OK 🙂")
        let retry = app.buttons.matching(identifier: "reading-status-row-transient").firstMatch
        func capture(_ phase: String) throws {
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = "initial-hidden-rtl-max-" + phase
            image.lifetime = .keepAlways
            add(image)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "initial-hidden-rtl-max-" + phase + "-AX"
            tree.lifetime = .keepAlways
            add(tree)
            let value = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: proof(), options: .sortedKeys),
                uniformTypeIdentifier: "public.json")
            value.name = "initial-hidden-rtl-max-" + phase + "-proof"
            value.lifetime = .keepAlways
            add(value)
        }
        wait("Failed guide first mounts while native script is already selected") {
            proof()["initial_native_script"] as? Bool == true && proof()["mounted_native_script"] as? Bool == true
                && (proof()["rows"] as? [[String: Any]] ?? []).count == 3
                && (proof()["rows"] as? [[String: Any]] ?? []).allSatisfy { $0["ready"] as? Bool == true }
                && bank.exists && literal.exists
        }
        XCTAssertEqual(proof()["window_content_size"] as? String, "UICTContentSizeCategoryAccessibilityXXXL")
        XCTAssertFalse(retry.exists, "Initially hidden failure must install no native retry control")
        XCTAssertTrue(bank.isHittable && literal.isHittable)
        let initial = [bank.frame, literal.frame]
        try capture("first-mount-native-script")
        bank.doubleTap()
        wait("Physical shared script action reveals the actual wrapped localized warning") {
            proof()["current_native_script"] as? Bool == false && retry.exists && retry.isHittable
        }
        XCTAssertNotNil(
            retry.label.range(of: #"[\u0600-\u06ff]"#, options: .regularExpression),
            "The actual displayed warning must use the Arabic locale")
        let nativeLineHeight = UIFont.preferredFont(
            forTextStyle: .subheadline,
            compatibleWith:
                UITraitCollection(preferredContentSizeCategory: .accessibilityExtraExtraExtraLarge)
        ).lineHeight
        XCTAssertGreaterThanOrEqual(
            retry.frame.height, nativeLineHeight * 1.75,
            "Actual warning must occupy approximately two native scaled lines, not one large line or a fixed44pt slot")
        XCTAssertGreaterThanOrEqual(retry.frame.minX, app.frame.minX + 17)
        XCTAssertLessThanOrEqual(retry.frame.maxX, app.frame.maxX - 17)
        XCTAssertGreaterThanOrEqual(retry.frame.minY, bank.frame.maxY - 1)
        XCTAssertLessThanOrEqual(retry.frame.maxY, literal.frame.minY + 1)
        for (index, element) in [bank, literal].enumerated() {
            XCTAssertEqual(element.frame.minX, initial[index].minX, accuracy: 1)
            XCTAssertEqual(element.frame.minY, initial[index].minY, accuracy: 1)
            XCTAssertEqual(element.frame.width, initial[index].width, accuracy: 1)
            XCTAssertEqual(element.frame.height, initial[index].height, accuracy: 1)
        }
        XCTAssertEqual((proof()["counters"] as? [String: Int])?["translation_calls"], 3)
        XCTAssertEqual((proof()["counters"] as? [String: Int])?["reader_attempts"], 1)
        XCTAssertEqual((proof()["audio_intents"] as? [[String: String]])?.count, 0)
        try capture("visible-wrapped-warning")
        bank.doubleTap()
        wait("Returning to native script removes retry semantics again") {
            proof()["current_native_script"] as? Bool == true && !retry.exists
        }
        XCTAssertEqual(literal.frame.minY, initial[1].minY, accuracy: 1)
        XCTAssertEqual((proof()["audio_intents"] as? [[String: String]])?.count, 0)
        try capture("hidden-again")
    }

    func testConditionalReadingFeedbackUsesTouchRetryAndSilentSharedFaces() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned isolated QA app only")
        }
        continueAfterFailure = false
        let app = XCUIApplication(), run = UUID().uuidString.lowercased()
        app.launchArguments = [
            "-vipi-reading-status-ui-qa", "-vipi-reading-status-run", run,
            "-UIPreferredContentSizeCategoryName", "UICTContentSizeCategoryL"
        ]
        launchPortraitApp(app)
        addTeardownBlock { @MainActor in
            app.terminate()
            app.launchArguments = [
                "-vipi-reading-status-ui-qa", "-vipi-reading-status-run", run, "-vipi-reading-status-cleanup"
            ]
            app.launch()
            XCTAssertTrue(app.staticTexts["reading-status-ui-cleaned"].waitForExistence(timeout: 10))
            app.terminate()
        }
        let proofPrefix = "reading-status-ui-proof|"
        let proofElement = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH %@", proofPrefix)
        ).firstMatch
        XCTAssertTrue(proofElement.waitForExistence(timeout: 10))
        XCTAssertEqual(proofElement.label, "Local reading interaction evidence")
        func proof() -> [String: Any] {
            guard proofElement.exists, proofElement.identifier.hasPrefix(proofPrefix),
                let bytes = String(proofElement.identifier.dropFirst(proofPrefix.count)).data(using: .utf8),
                let data = try? JSONSerialization.jsonObject(with: bytes) as? [String: Any]
            else { return [:] }
            return data
        }
        func wait(_ reason: String, _ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [
                        XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: proofElement)
                    ], timeout: 12), .completed, reason)
        }
        func row(_ id: String) -> [String: Any] {
            (proof()["rows"] as? [[String: Any]] ?? []).first { $0["id"] as? String == id } ?? [:]
        }
        func counters() -> [String: Int] { proof()["counters"] as? [String: Int] ?? [:] }
        func paragraph(_ text: String) -> XCUIElement {
            app.descendants(matching: .any).matching(
                NSPredicate(format: "identifier == 'immersionText' AND label == %@", text)
            ).firstMatch
        }
        func feedback(_ id: String) -> XCUIElement {
            if id == "transient" { return app.buttons.matching(identifier: "reading-status-row-transient").firstMatch }
            // The original native snapshot places the fixture ID on the warning.
            // Query its actual role and label, then bind it to the row by
            // their measured position among the three real paragraphs below.
            return app.staticTexts.matching(
                NSPredicate(
                    format: "identifier == %@ AND label == %@",
                    "reading-status-row-permanent", String(localized: "Reading guide unavailable."))
            ).firstMatch
        }
        func permanentWarnings() -> XCUIElementQuery {
            app.staticTexts.matching(
                NSPredicate(
                    format: "identifier == %@ AND label == %@",
                    "reading-status-row-permanent", String(localized: "Reading guide unavailable.")))
        }
        func capture(_ name: String) throws {
            let png = XCTAttachment(screenshot: app.screenshot())
            png.name = "reading-status-" + name
            png.lifetime = .keepAlways
            add(png)
            let json = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: proof(), options: .sortedKeys),
                uniformTypeIdentifier: "public.json")
            json.name = "reading-status-" + name + "-proof"
            json.lifetime = .keepAlways
            add(json)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "reading-status-" + name + "-AX"
            tree.lifetime = .keepAlways
            add(tree)
        }
        wait("All three actual owners retain complete practice values independently of guide failure") {
            (proof()["rows"] as? [[String: Any]] ?? []).count == 3
                && (proof()["rows"] as? [[String: Any]] ?? []).allSatisfy { $0["ready"] as? Bool == true }
                && ["銀行", "追加", "OK 🙂"].allSatisfy { paragraph($0).exists }
        }
        try capture("ready-before-native-feedback-query")
        wait("Actual conditional feedback exposes one retry button and one plain static warning") {
            feedback("transient").exists && feedback("permanent").exists
        }
        XCTAssertEqual(proof()["run"] as? String, run)
        XCTAssertEqual(proof()["controlled_sdk"] as? Bool, true)
        XCTAssertEqual(proof()["acoustic_proof"] as? Bool, false)
        XCTAssertEqual(row("transient")["practice"] as? String, "銀行")
        XCTAssertEqual(row("transient")["status"] as? String, "unavailable")
        XCTAssertEqual(row("transient")["can_retry"] as? Bool, true)
        XCTAssertEqual(row("permanent")["status"] as? String, "unavailable")
        XCTAssertEqual(row("permanent")["can_retry"] as? Bool, false)
        XCTAssertEqual(row("literal")["status"] as? String, "notNeeded")
        let transient = feedback("transient"), permanent = feedback("permanent")
        XCTAssertTrue(transient.exists && transient.isHittable && permanent.exists)
        let retry = app.buttons.matching(identifier: "reading-status-row-transient").firstMatch
        XCTAssertTrue(retry.exists && retry.isEnabled && retry.isHittable)
        XCTAssertEqual(
            retry.label, String(localized: "Reading guide unavailable.") + " " + String(localized: "Try again"))
        XCTAssertGreaterThanOrEqual(retry.frame.height, 44)
        XCTAssertEqual(
            app.buttons.matching(identifier: "reading-status-row-transient").count, 1,
            "Known static failure has no native retry action")
        XCTAssertEqual(permanentWarnings().count, 1, "Exactly one nonactionable static failure is rendered")
        let nativeBefore = [paragraph("銀行").frame, paragraph("追加").frame, paragraph("OK 🙂").frame]
        for frame in nativeBefore {
            XCTAssertGreaterThan(frame.width, 0)
            XCTAssertGreaterThan(frame.height, 0)
        }
        XCTAssertGreaterThanOrEqual(transient.frame.minY, nativeBefore[0].maxY - 1)
        XCTAssertLessThanOrEqual(transient.frame.maxY, nativeBefore[1].minY + 1)
        XCTAssertGreaterThanOrEqual(permanent.frame.minY, nativeBefore[1].maxY - 1)
        XCTAssertLessThanOrEqual(
            permanent.frame.maxY, nativeBefore[2].minY + 1,
            "Both real warnings belong to failed rows; native-Latin/literal row has no third warning")
        let feedbackBefore = transient.frame
        let calls = counters()["translation_calls"]
        try capture("ready-guide-failures")
        retry.tap()
        wait("Actual feedback touch starts exactly one held reading-only retry") {
            counters()["reader_attempts"] == 2 && counters()["reader_held"] == 1
                && row("transient")["retry_pending"] as? Bool == true
        }
        XCTAssertFalse(retry.isEnabled)
        XCTAssertEqual(counters()["translation_calls"], calls)
        XCTAssertEqual((proof()["audio_intents"] as? [[String: String]])?.count, 0)
        // Keep retry held through real recognizer arbitration. A delayed message
        // single tap would be observed by the bound production playback command.
        paragraph("銀行").press(forDuration: 1.2)
        wait("A real held frame was painted and sampled before release") {
            (proof()["samples"] as? [[String: Any]] ?? []).contains {
                $0["phase"] as? String == "held" && $0["holding"] as? Bool == true && $0["painted"] as? Bool == true
            }
        }
        let held = try XCTUnwrap((proof()["samples"] as? [[String: Any]])?.first { $0["phase"] as? String == "held" })
        let heldTexts = try XCTUnwrap(held["paragraphs"] as? [[String: Any]])
        for original in ["The bank.", "Add it.", "OK 🙂"] {
            XCTAssertTrue(
                heldTexts.contains { $0["text"] as? String == original },
                "Every actual UIKit paragraph reveals its known-language meaning while held")
        }
        XCTAssertTrue(paragraph("銀行").exists && paragraph("追加").exists, "Release restores practice face")
        XCTAssertTrue(transient.exists && permanent.exists)
        XCTAssertEqual(transient.frame.minY, feedbackBefore.minY, accuracy: 1)
        XCTAssertEqual(transient.frame.height, feedbackBefore.height, accuracy: 1)
        XCTAssertEqual(
            (proof()["audio_intents"] as? [[String: String]])?.count, 0,
            "Retry and hold must not leak a delayed message-audio activation")
        paragraph("銀行").doubleTap()
        wait("Shared native script physically hides warning accessibility") {
            !feedback("transient").exists && !feedback("permanent").exists
        }
        XCTAssertEqual(
            app.buttons.matching(identifier: "reading-status-row-transient").count, 0,
            "Hidden feedback has no native action/hit target")
        for (index, text) in ["銀行", "追加", "OK 🙂"].enumerated() {
            XCTAssertEqual(paragraph(text).frame.minY, nativeBefore[index].minY, accuracy: 1)
            XCTAssertEqual(paragraph(text).frame.height, nativeBefore[index].height, accuracy: 1)
        }
        XCTAssertEqual(counters()["reader_held"], 1)
        XCTAssertEqual((proof()["audio_intents"] as? [[String: String]])?.count, 0)
        try capture("native-script-warning-ink-and-AX-hidden")
        // Explicit fixture release protocol, not a timer or extra runtime control.
        paragraph("銀行").doubleTap()
        wait("Second real script transition releases and commits exact retry") {
            counters()["reader_resumed"] == 1 && paragraph("ginkō").exists
                && row("transient")["retry_pending"] as? Bool == false
        }
        XCTAssertFalse(feedback("transient").exists)
        XCTAssertTrue(feedback("permanent").exists)
        XCTAssertEqual(
            app.buttons.matching(identifier: "reading-status-row-transient").count, 0,
            "Permanent warning remains nonactionable after retry succeeds elsewhere")
        XCTAssertEqual(counters()["translation_calls"], calls)
        XCTAssertEqual((proof()["audio_intents"] as? [[String: String]])?.count, 0)
        paragraph("ginkō").tap()
        wait("Ordinary message touch still routes full immutable native practice text") {
            (proof()["audio_intents"] as? [[String: String]])?.count == 1
        }
        let command = try XCTUnwrap((proof()["audio_intents"] as? [[String: String]])?.first)
        XCTAssertEqual(command, ["id": "transient", "text": "銀行", "language": "ja"])
        XCTAssertEqual(counters()["translation_calls"], calls)
        XCTAssertEqual(proof()["capture_failure"] as? Bool, false)
        try capture("successful-guide-retry-native-practice-command")
    }
}

/// Production Home preview renderer with controlled owners; this is separate
/// from actual authenticated-root cache and native provider quality evidence.
@MainActor final class HomePreviewDisplayTests: XCTestCase {
    func testPendingPreviewRejectsOldPairAndReplacedAccountResult() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned isolated preview display host only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-home-preview-display-qa", "-vipi-appearance-light"]
        launchPortraitApp(app)
        addTeardownBlock { @MainActor in app.terminate() }
        let prefix = "home-preview-proof|"
        func proof() -> [String: Any] {
            let row = app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", prefix))
                .firstMatch
            guard row.exists, let data = String(row.identifier.dropFirst(prefix.count)).data(using: .utf8),
                let value = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
            else { return [:] }
            return value
        }
        let preview = app.descendants(matching: .any).matching(
            identifier: "chat-preview-c9a1a1d1-3ddd-4a43-8d40-824cc39b692a"
        ).firstMatch
        func wait(_ reason: String, _ predicate: @escaping () -> Bool) {
            XCTAssertEqual(
                XCTWaiter.wait(
                    for: [XCTNSPredicateExpectation(predicate: NSPredicate { _, _ in predicate() }, object: app)],
                    timeout: 5), .completed, reason)
        }
        func capture(_ phase: String) throws {
            let data = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: proof(), options: .sortedKeys),
                uniformTypeIdentifier: "public.json")
            data.name = "home-preview-" + phase + "-proof"
            data.lifetime = .keepAlways
            add(data)
            let image = XCTAttachment(screenshot: app.screenshot())
            image.name = "home-preview-" + phase
            image.lifetime = .keepAlways
            add(image)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "home-preview-" + phase + "-AX"
            tree.lifetime = .keepAlways
            add(tree)
        }
        wait("Visible production preview requested one held old-account translation") {
            proof()["old_calls"] as? Int == 1 && proof()["old_held"] as? Bool == true && preview.exists
        }
        XCTAssertEqual(preview.label, String(localized: "Translating…"))
        XCTAssertEqual(proof()["controlled_render_only"] as? Bool, true)
        app.buttons["preview-change-pair"].tap()
        wait("Old owner mismatching the newly selected pair stays pending") {
            proof()["expected_target"] as? String == "fr" && preview.label == String(localized: "Translating…")
        }
        XCTAssertFalse(app.staticTexts["Original account message."].exists)
        XCTAssertFalse(app.staticTexts["Resultado anterior del mensaje."].exists)
        try capture("pair-mismatch-pending")
        app.buttons["preview-replace-account"].tap()
        wait("Only replacement account owner supplies the current French preview") {
            proof()["new_calls"] as? Int == 1 && proof()["old_owner_closed"] as? Bool == true
                && preview.label == "Nouvelle traduction du compte."
        }
        try capture("replacement-account-complete")
        app.buttons["preview-release-old"].tap()
        wait("Exact retained old task completed cancellation without publishing a result") {
            proof()["old_task_completed"] as? Bool == true && proof()["old_task_cancelled"] as? Bool == true
                && proof()["old_task_has_value"] as? Bool == false && proof()["old_returned"] as? Bool == true
        }
        XCTAssertEqual(preview.label, "Nouvelle traduction du compte.")
        XCTAssertEqual(proof()["new_cached_practice"] as? String, "Nouvelle traduction du compte.")
        XCTAssertEqual(proof()["old_calls"] as? Int, 1)
        XCTAssertEqual(proof()["new_calls"] as? Int, 1)
        XCTAssertFalse(app.staticTexts["Original account message."].exists)
        XCTAssertFalse(app.staticTexts["Resultado anterior del mensaje."].exists)
        try capture("late-old-account-completion-rejected")
    }
}

/// Independently authenticated loopback accounts, production HTTP/Signal/vault
/// and the actual Home/Friend viewport. No scripted receipt response is used.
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

@MainActor final class NativeBrandScaleTests: XCTestCase {
    func testApprovedTransparentWordmarkFollowsNativeDayAndNight() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned simulator brand capture only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        defer { app.terminate() }
        for theme in ["light", "dark"] {
            app.launchArguments = ["-vipi-welcome", "-vipi-appearance-" + theme]
            launchPortraitApp(app)
            XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 12))
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "native-approved-transparent-wordmark-welcome-" + theme
            shot.lifetime = .keepAlways
            add(shot)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "native-approved-transparent-wordmark-welcome-" + theme + "-tree"
            tree.lifetime = .keepAlways
            add(tree)
            app.terminate()
        }
    }

    func testStockHomeAndOwnedLauncherIconWithoutMovingIcons() throws {
        guard ProcessInfo.processInfo.environment["VIPI_STARTER_ROUTE_UI"] == "true" else {
            throw XCTSkip("Owned simulator brand capture only")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-welcome", "-vipi-appearance-light"]
        launchPortraitApp(app)
        defer { app.terminate() }
        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 15))
        XCUIDevice.shared.press(.home)
        let board = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let photos = board.icons["Photos"].firstMatch
        for _ in 0..<4 {
            if photos.exists && photos.isHittable { break }
            board.swipeRight()
        }
        XCTAssertTrue(photos.exists && photos.isHittable)
        func capture(_ name: String) {
            let image = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
            image.name = name
            image.lifetime = .keepAlways
            add(image)
        }
        capture("native-stock-first-springboard-page-no-icon-moves")
        let icon = board.icons["Vipi QA"].firstMatch
        for _ in 0..<5 {
            if icon.exists && icon.isHittable { break }
            board.swipeLeft()
        }
        XCTAssertTrue(icon.exists && icon.isHittable)
        capture("native-approved-wordmark-qa-icon-among-stock-apps")
        let value: [String: Any] = [
            "viewport_points": [
                "x": board.frame.minX, "y": board.frame.minY, "width": board.frame.width, "height": board.frame.height
            ],
            "icon_accessibility_frame_points": [
                "x": icon.frame.minX, "y": icon.frame.minY, "width": icon.frame.width, "height": icon.frame.height
            ],
            "no_icon_move": true, "no_uninstall": true, "owner_device": false, "qa_label": "Vipi QA"
        ]
        let proof = XCTAttachment(
            data: try JSONSerialization.data(withJSONObject: value, options: .sortedKeys),
            uniformTypeIdentifier: "public.json")
        proof.name = "native-launcher-stock-context-bounds"
        proof.lifetime = .keepAlways
        add(proof)
        app.activate()
        XCTAssertTrue(app.staticTexts["mambo-name-title"].waitForExistence(timeout: 8))
        capture("native-approved-wordmark-onboarding-at-native-scale")
    }
}
