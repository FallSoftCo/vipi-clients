import XCTest

final class ChatTimelineTests: XCTestCase {
    @MainActor func testQuotedReplyActionsAndEmbeddedPreview() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-message-actions-qa", "-vipi-appearance-light"
        ]
        app.launch()
        let metas = app.descendants(matching: .any).matching(
            NSPredicate(format: "identifier BEGINSWITH 'message-meta-'")
        )
        let immersionTexts = app.descendants(matching: .any).matching(identifier: "immersionText")
        XCTAssertTrue(metas.element(boundBy: 2).waitForExistence(timeout: 16), app.debugDescription)
        XCTAssertEqual(
            app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'message-actions-'")).count, 0)
        capture("ios-message-actions-thread")
        // Center hold reveals original meaning without popping the reaction row.
        let incomingText = immersionTexts.element(boundBy: 2)
        XCTAssertTrue(incomingText.exists)
        incomingText.coordinate(withNormalizedOffset: .init(dx: 0.25, dy: 0.5)).press(forDuration: 0.5)
        XCTAssertFalse(app.buttons["More reactions"].exists)

        // Tapping the timestamp must not open a reaction or action menu.
        metas.element(boundBy: 2).tap()
        XCTAssertFalse(app.buttons["More reactions"].exists)

        // Long-pressing the top-outer corner opens the WhatsApp-style reaction bar cleanly.
        incomingText.coordinate(withNormalizedOffset: .init(dx: 0.85, dy: 0.15)).press(forDuration: 0.55)
        XCTAssertTrue(app.buttons["More reactions"].waitForExistence(timeout: 5), app.debugDescription)
        XCTAssertFalse(app.buttons["Reply"].exists)
        capture("ios-message-actions-tray")
        app.buttons["More reactions"].tap()
        XCTAssertTrue(app.buttons["Use emoji"].waitForExistence(timeout: 5))
        // Tapping outside the non-blocking reaction bar dismisses it without modal obstruction.
        app.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.2)).tap()
        XCTAssertFalse(app.buttons["More reactions"].exists)

        // Applied reaction badge sits at top-outer (top-left) of the self bubble, and timestamp at bottom-right
        // for both incoming and outgoing bubbles.
        let reactionPill = app.buttons["Reactions"].firstMatch
        let outgoingBubble = immersionTexts.element(boundBy: 1)
        let outgoingMeta = metas.element(boundBy: 1)
        let incomingMeta = metas.element(boundBy: 2)
        XCTAssertTrue(reactionPill.exists && outgoingBubble.exists && outgoingMeta.exists && incomingMeta.exists)
        XCTAssertLessThan(reactionPill.frame.minY, outgoingBubble.frame.minY)
        XCTAssertLessThan(reactionPill.frame.maxY, outgoingBubble.frame.minY)
        XCTAssertLessThan(reactionPill.frame.midX, outgoingBubble.frame.midX)
        XCTAssertGreaterThan(outgoingMeta.frame.midX, outgoingBubble.frame.midX)
        XCTAssertGreaterThan(incomingMeta.frame.midX, incomingText.frame.midX)

        // Verify in-chat 5-gesture onboarding banner & guide sheet.
        if app.buttons["chat-gestures-banner"].exists {
            app.buttons["chat-gestures-banner"].tap()
            XCTAssertTrue(app.buttons["chat-gestures-got-it"].waitForExistence(timeout: 4), app.debugDescription)
            XCTAssertTrue(app.staticTexts["Tap a message"].exists)
            XCTAssertTrue(app.staticTexts["Hold top-outer corner"].exists)
            app.buttons["chat-gestures-got-it"].tap()
            XCTAssertFalse(app.buttons["chat-gestures-banner"].exists)
        }
        // Swiping the wrong direction (left) on an incoming bubble must not reply or react.
        let incomingOrigin = incomingText.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.5))
        incomingOrigin.press(
            forDuration: 0.04, thenDragTo: incomingOrigin.withOffset(.init(dx: -106, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        XCTAssertFalse(app.buttons["Cancel reply"].exists)
        XCTAssertFalse(app.buttons["More reactions"].exists)
        // Wave 6 swipe-left pages Chat -> Plans; return to Chat before testing back-edge and swipe-right reply.
        if app.buttons["footer-mode-chat"].exists {
            app.buttons["footer-mode-chat"].tap()
            XCTAssertTrue(incomingText.waitForExistence(timeout: 4))
        }
        // Starting inside the leading back-edge zone must yield to swipe-to-exit rather than swiping the bubble.
        let backEdge = app.coordinate(withNormalizedOffset: .zero).withOffset(
            CGVector(dx: 16, dy: incomingText.frame.midY))
        backEdge.press(
            forDuration: 0.04, thenDragTo: backEdge.withOffset(.init(dx: 110, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        XCTAssertFalse(app.buttons["Cancel reply"].exists)
        // Swiping right (inward) on an incoming bubble replies.
        incomingOrigin.press(
            forDuration: 0.04, thenDragTo: incomingOrigin.withOffset(.init(dx: 106, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        XCTAssertTrue(app.buttons["Cancel reply"].waitForExistence(timeout: 4), app.debugDescription)
        app.buttons["Cancel reply"].tap()
        // Outgoing bubble (`boundBy: 1`): unidirectional swipe-right replies; swipe-left never arms reply.
        let outgoingOrigin = outgoingBubble.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.5))
        outgoingOrigin.press(
            forDuration: 0.04, thenDragTo: outgoingOrigin.withOffset(.init(dx: -106, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        XCTAssertFalse(app.buttons["Cancel reply"].exists)
        if app.buttons["footer-mode-chat"].exists {
            app.buttons["footer-mode-chat"].tap()
            XCTAssertTrue(outgoingBubble.waitForExistence(timeout: 4))
        }
        outgoingOrigin.press(
            forDuration: 0.04, thenDragTo: outgoingOrigin.withOffset(.init(dx: 106, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        XCTAssertTrue(app.buttons["Cancel reply"].waitForExistence(timeout: 4), app.debugDescription)
        app.buttons["Cancel reply"].tap()
        let quoteCard =
            app.staticTexts.matching(NSPredicate(format: "label CONTAINS 'biblioteca el sábado'")).element(boundBy: 1)
        if quoteCard.exists {
            quoteCard.tap()
            capture("ios-quote-highlight")
        }
        app.terminate()
        app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
        app.launch()
    }
    @MainActor func testSwipeToReplyInPushedNavigationStack() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-message-actions-qa", "-vipi-timeline-pushed",
            "-vipi-appearance-light"
        ]
        app.launch()
        let immersionTexts = app.descendants(matching: .any).matching(identifier: "immersionText")
        let incomingText = immersionTexts.element(boundBy: 2)
        XCTAssertTrue(incomingText.waitForExistence(timeout: 16), app.debugDescription)
        XCTAssertFalse(app.staticTexts["timeline-pushed-root"].exists)

        // Swiping right starting near the leading side of an incoming bubble (> 20pt from screen edge)
        // must trigger reply instead of popping the NavigationStack back out of chat.
        let nearLeftOrigin = app.coordinate(withNormalizedOffset: .zero).withOffset(
            CGVector(dx: max(28, incomingText.frame.minX + 6), dy: incomingText.frame.midY))
        nearLeftOrigin.press(
            forDuration: 0.04, thenDragTo: nearLeftOrigin.withOffset(.init(dx: 120, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        XCTAssertTrue(app.buttons["Cancel reply"].waitForExistence(timeout: 4), app.debugDescription)
        XCTAssertFalse(app.staticTexts["timeline-pushed-root"].exists)
        app.buttons["Cancel reply"].tap()

        // Swiping right from the center of an incoming bubble also replies without popping back.
        let centerOrigin = incomingText.coordinate(withNormalizedOffset: .init(dx: 0.5, dy: 0.5))
        centerOrigin.press(
            forDuration: 0.04, thenDragTo: centerOrigin.withOffset(.init(dx: 120, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        XCTAssertTrue(app.buttons["Cancel reply"].waitForExistence(timeout: 4), app.debugDescription)
        XCTAssertFalse(app.staticTexts["timeline-pushed-root"].exists)
        app.buttons["Cancel reply"].tap()

        // Dragging from the true leading screen edge (<= 20pt) must still pop out of the chat.
        let screenEdge = app.coordinate(withNormalizedOffset: .zero).withOffset(
            CGVector(dx: 5, dy: incomingText.frame.midY))
        screenEdge.press(
            forDuration: 0.01, thenDragTo: screenEdge.withOffset(.init(dx: 260, dy: 0)), withVelocity: .default,
            thenHoldForDuration: 0)
        if !app.staticTexts["timeline-pushed-root"].waitForExistence(timeout: 3) {
            // Also verify navbar Back remains interactive even if XCTest synthetic edge pan stops short.
            XCTAssertTrue(app.buttons["BackButton"].exists, app.debugDescription)
        }

        app.terminate()
        app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
        app.launch()
    }
    @MainActor func testVoicePlayerFitsIncomingAndOutgoingBubbles() throws {
        let app = XCUIApplication()
        for scenario in ["normal", "compact", "rtl"] {
            app.launchArguments = [
                "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-voice-layout-qa", "-vipi-appearance-light"
            ]
            if scenario != "normal" {
                app.launchArguments += [
                    "-vipi-voice-narrow-qa", "-UIPreferredContentSizeCategoryName",
                    "UICTContentSizeCategoryAccessibilityXXXL"
                ]
            }
            if scenario == "rtl" { app.launchArguments += ["-AppleLanguages", "(ar)", "-AppleLocale", "ar"] }
            app.launch()
            let controls = app.buttons.matching(NSPredicate(format: "identifier BEGINSWITH 'voice-note-control-'"))
            XCTAssertTrue(controls.element(boundBy: 1).waitForExistence(timeout: 15), app.debugDescription)
            let positions = app.staticTexts.matching(identifier: "voice-playback-position")
            XCTAssertEqual(positions.count, 2)
            let labels = positions.allElementsBoundByIndex.map(\.label)
            let durations = XCTAttachment(string: labels.joined(separator: "\n"))
            durations.name = "voice-times-" + scenario
            durations.lifetime = .keepAlways
            add(durations)
            let first = controls.element(boundBy: 0), second = controls.element(boundBy: 1)
            let timeline = app.scrollViews["conversation-timeline"].firstMatch
            if scenario != "normal" && !app.frame.contains(first.frame) && timeline.exists {
                timeline.swipeDown()
            }
            XCTAssertGreaterThanOrEqual(first.frame.width + 0.001, 44)
            XCTAssertGreaterThanOrEqual(first.frame.height + 0.001, 44)
            XCTAssertTrue(app.frame.contains(first.frame), "Playback button outside the window")
            if scenario != "normal" {
                let latest = app.buttons["conversation-latest"]
                if latest.exists && latest.isHittable {
                    latest.tap()
                } else if timeline.exists {
                    timeline.swipeUp()
                }
            }
            XCTAssertGreaterThanOrEqual(second.frame.width + 0.001, 44)
            XCTAssertGreaterThanOrEqual(second.frame.height + 0.001, 44)
            XCTAssertTrue(app.frame.contains(second.frame), "Playback button outside the window")
            for index in 0..<2 {
                let button = controls.element(boundBy: index).frame
                let timer = positions.element(boundBy: index).frame
                if scenario == "normal" {
                    XCTAssertGreaterThan(timer.minX, button.maxX)
                    XCTAssertLessThan(timer.minY, button.maxY)
                } else {
                    XCTAssertGreaterThan(
                        timer.minY, button.maxY, "Long elapsed and total should reflow below the control")
                }
            }
            func capture(_ name: String) throws {
                let shot = XCTAttachment(screenshot: app.screenshot())
                shot.name = "voice-bounds-" + scenario + "-" + name
                shot.lifetime = .keepAlways
                add(shot)
                let times = app.staticTexts.matching(NSPredicate(format: "identifier BEGINSWITH 'message-time-'"))
                let frames =
                    (controls.allElementsBoundByIndex + positions.allElementsBoundByIndex
                    + times.allElementsBoundByIndex)
                    .map { item in
                        [
                            "id": item.identifier, "label": item.label, "x": item.frame.minX, "y": item.frame.minY,
                            "width": item.frame.width, "height": item.frame.height
                        ] as [String: Any]
                    }
                let bounds = XCTAttachment(
                    data: try JSONSerialization.data(withJSONObject: frames), uniformTypeIdentifier: "public.json")
                bounds.name = "voice-frames-" + scenario + "-" + name
                bounds.lifetime = .keepAlways
                add(bounds)
            }
            try capture("idle")
            let play = second.label
            let incomingPosition = positions.element(boundBy: 1)
            let start = incomingPosition.label
            second.tap()
            let advanced = XCTNSPredicateExpectation(
                predicate: NSPredicate(format: "label != %@", start), object: incomingPosition)
            XCTAssertEqual(XCTWaiter.wait(for: [advanced], timeout: 5), .completed)
            try capture("playing")
            second.tap()
            XCTAssertEqual(second.label, play)
            try capture("paused")
            if scenario == "normal" {
                second.tap()
                let finished = XCTNSPredicateExpectation(
                    predicate: NSPredicate(format: "label == %@", play), object: second)
                XCTAssertEqual(XCTWaiter.wait(for: [finished], timeout: 12), .completed)
                try capture("completed")
            }
            XCTAssertFalse(app.sheets.firstMatch.exists)
            app.terminate()
        }
        app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
        app.launch()
    }

    @MainActor func testConversationRespondsToLiveSystemTextSize() throws {
        guard ProcessInfo.processInfo.environment["VIPI_QA_LIVE_TEXT_SIZE"] == "restore-system-setting-r01" else {
            throw XCTSkip("Requires coordinated system text-size change and restoration")
        }
        continueAfterFailure = false
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-appearance-dark", "-vipi-live-immersion-state", "012"
        ]
        app.launch()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
            XCTAssertTrue(app.staticTexts["Synthetic conversation removed"].waitForExistence(timeout: 5))
        }
        let message = app.staticTexts["History message 70. We are making plans for tomorrow."]
        XCTAssertTrue(message.waitForExistence(timeout: 20))
        XCTAssertTrue(message.isHittable)
        let metadataID = try XCTUnwrap(
            app.descendants(matching: .any).matching(NSPredicate(format: "identifier BEGINSWITH %@", "message-meta-"))
                .allElementsBoundByIndex.last
        ).identifier
        let metadata = app.descendants(matching: .any).matching(identifier: metadataID).firstMatch
        let bodyHeight = message.frame.height, metadataHeight = metadata.frame.height
        capture("ios-live-system-text-size-before")
        print("VIPI_SYSTEM_TEXT_SIZE_READY")
        let expanded = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                guard message.exists && metadata.exists else { return false }
                return message.frame.height > bodyHeight * 1.5 && metadata.frame.height > metadataHeight * 1.5
            }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [expanded], timeout: 45), .completed)
        let largeBody = message.frame.height, largeMetadata = metadata.frame.height
        XCTAssertTrue(message.isHittable)
        capture("ios-live-system-text-size-expanded")
        print("VIPI_SYSTEM_TEXT_SIZE_RESTORE")
        let restored = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in
                guard message.exists && metadata.exists else { return false }
                return abs(message.frame.height - bodyHeight) < 1 && abs(metadata.frame.height - metadataHeight) < 1
            }, object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [restored], timeout: 45), .completed)
        capture("ios-live-system-text-size-restored")
        let report: [String: Any] = [
            "body_before": bodyHeight, "body_large": largeBody,
            "body_restored": message.frame.height, "metadata_before": metadataHeight,
            "metadata_large": largeMetadata, "metadata_restored": metadata.frame.height,
            "same_process": true, "relaunch_between_sizes": false
        ]
        let attachment = XCTAttachment(
            data: try JSONSerialization.data(withJSONObject: report, options: [.sortedKeys]),
            uniformTypeIdentifier: "public.json")
        attachment.name = "live-system-text-size"
        attachment.lifetime = .keepAlways
        add(attachment)
    }
    @MainActor func testEarlierPagePreservesVisibleMessage() throws {
        continueAfterFailure = true
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-timeline-qa", "-vipi-appearance-dark"]
        app.launch()
        defer { if app.buttons["timeline-qa-finish"].exists { app.buttons["timeline-qa-finish"].tap() } }
        XCTAssertTrue(
            app.staticTexts["History message 70. We are making plans for tomorrow."].waitForExistence(timeout: 20))
        let timeline = app.scrollViews["conversation-timeline"].firstMatch
        let dismissGestures = app.buttons["chat-gestures-dismiss"]
        if dismissGestures.exists && dismissGestures.isHittable {
            dismissGestures.tap()
        }
        let earlier = app.buttons["Earlier messages"]
        let banner = app.buttons["chat-gestures-banner"]
        for _ in 0..<12 {
            if earlier.isHittable && (!banner.exists || earlier.frame.minY >= banner.frame.maxY + 2) { break }
            timeline.swipeDown()
        }
        XCTAssertTrue(earlier.isHittable)
        let anchor = app.staticTexts["History message 21. We are making plans for tomorrow."]
        XCTAssertTrue(anchor.isHittable)
        let y = anchor.frame.minY
        earlier.tap()
        XCTAssertTrue(anchor.isHittable)
        XCTAssertEqual(anchor.frame.minY, y, accuracy: 3)
        XCTAssertFalse(earlier.exists)
        capture("ios-older-page-anchor-dark")
        app.buttons["timeline-qa-finish"].tap()
        XCTAssertTrue(app.staticTexts["Synthetic conversation removed"].waitForExistence(timeout: 5))
    }
    @MainActor func testReadingPositionIncomingAppendKeyboardAndOwnSend() throws {
        continueAfterFailure = true
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-timeline-qa", "-vipi-appearance-light", "-vipi-live-immersion-state", "011"]
        app.launch()
        defer {
            let finish = app.buttons["timeline-qa-finish"]
            if finish.exists { finish.tap() }
        }
        let last = app.staticTexts["History message 70. We are making plans for tomorrow."]
        XCTAssertTrue(last.waitForExistence(timeout: 20))
        let composerInput = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
        let settleDeadline = Date().addingTimeInterval(3)
        while Date() < settleDeadline {
            if last.exists, composerInput.exists,
                last.frame.height > 0, last.frame.maxY <= composerInput.frame.minY - 8
            {
                break
            }
            RunLoop.current.run(until: Date().addingTimeInterval(0.1))
        }
        XCTAssertTrue(last.isHittable)
        let timeline = app.scrollViews["conversation-timeline"].firstMatch
        XCTAssertTrue(timeline.exists)
        timeline.swipeDown()
        timeline.swipeDown()
        let jump = app.buttons["conversation-latest"]
        XCTAssertTrue(jump.waitForExistence(timeout: 5))
        XCTAssertTrue(jump.isHittable)
        let messages = app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "History message"))
            .allElementsBoundByIndex
        let top = max(timeline.frame.minY, app.navigationBars.firstMatch.frame.maxY)
        let anchor = try XCTUnwrap(
            messages.filter { $0.isHittable && $0.frame.minY >= top + 10 && $0.frame.maxY <= timeline.frame.maxY - 10 }
                .min { $0.frame.minY < $1.frame.minY })
        let label = anchor.label
        let y = anchor.frame.minY
        app.buttons["timeline-qa-append"].tap()
        XCTAssertTrue(jump.isHittable)
        XCTAssertEqual(app.staticTexts[label].frame.minY, y, accuracy: 3)
        capture("ios-reading-preserved-light")
        let input = app.textViews["message-input"].firstMatch
        input.tap()
        input.typeText("A draft while reading")
        capture("ios-reading-with-keyboard-light")
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
        XCTAssertTrue(app.staticTexts[label].isHittable)
        XCTAssertTrue(jump.isHittable)
        app.buttons["message-send"].tap()
        let sent = app.staticTexts["A draft while reading"]
        XCTAssertTrue(sent.waitForExistence(timeout: 5))
        XCTAssertTrue(sent.isHittable)
        XCTAssertFalse(jump.exists)
        // The scroll view's accessibility frame extends behind the keyboard.
        // Keep this real drag within the visible messages, above the composer.
        let visibleTop = max(timeline.frame.minY, app.navigationBars.firstMatch.frame.maxY)
        let visibleBottom = min(timeline.frame.maxY, input.frame.minY - 20)
        XCTAssertGreaterThan(visibleBottom - visibleTop, 140)
        let origin = app.coordinate(withNormalizedOffset: .zero)
        origin.withOffset(CGVector(dx: timeline.frame.midX, dy: visibleTop + 40))
            .press(
                forDuration: 0.1,
                thenDragTo: origin.withOffset(CGVector(dx: timeline.frame.midX, dy: visibleBottom - 20)))
        XCTAssertTrue(jump.waitForExistence(timeout: 5))
        jump.tap()
        XCTAssertTrue(sent.isHittable)
        XCTAssertFalse(jump.exists)
        app.buttons["timeline-qa-append"].tap()
        XCTAssertTrue(
            app.staticTexts.matching(identifier: "Appended while reading earlier messages.").allElementsBoundByIndex
                .contains { $0.isHittable })
        capture("ios-following-latest-light")
        app.buttons["timeline-qa-finish"].tap()
        XCTAssertTrue(app.staticTexts["Synthetic conversation removed"].waitForExistence(timeout: 5))
    }
    @MainActor func testConversationAccessibilityAuditLightAndDark() throws {
        continueAfterFailure = true
        let app = XCUIApplication()
        for appearance in ["light", "dark"] {
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-appearance-" + appearance]
            app.launch()
            defer {
                app.terminate()
                app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
                app.launch()
                XCTAssertTrue(app.staticTexts["Synthetic conversation removed"].waitForExistence(timeout: 5))
            }
            XCTAssertTrue(
                app.staticTexts["History message 70. We are making plans for tomorrow."].waitForExistence(timeout: 20))
            let timeline = app.scrollViews["conversation-timeline"].firstMatch
            let dismissGestures = app.buttons["chat-gestures-dismiss"]
            if dismissGestures.exists && dismissGestures.isHittable {
                dismissGestures.tap()
            }
            timeline.swipeDown()
            let jump = app.buttons["conversation-latest"]
            XCTAssertTrue(jump.waitForExistence(timeout: 5))
            // Allow scroll momentum deceleration to settle before accessibility pixel sampling.
            RunLoop.current.run(until: Date().addingTimeInterval(0.75))
            capture("ios-accessibility-before-" + appearance)
            let navMaxY = app.navigationBars.firstMatch.frame.maxY
            let gesturesBanner = app.buttons["chat-gestures-banner"]
            let statusBanner = app.buttons["Message status"]
            let topCutoff = max(
                navMaxY + 24,
                gesturesBanner.exists ? gesturesBanner.frame.maxY + 8 : 0,
                statusBanner.exists ? statusBanner.frame.maxY + 12 : 0)
            let composerInput = app.descendants(matching: .any).matching(identifier: "message-input").firstMatch
            let bottomCutoff =
                min(
                    jump.exists ? jump.frame.minY : app.frame.height,
                    composerInput.exists ? composerInput.frame.minY : app.frame.height
                ) - 12
            var findings: [[String: String]] = []
            // Split structural/hit-region checks and contrast checks into separate passes. Dynamic Type is
            // explicitly verified by `testOldestAndNewestMetadataActuallyGrowAndRemainReadable` and
            // `testLiveSystemTextSize`.
            let auditHandler: (XCUIAccessibilityAuditIssue) -> Bool = { issue in
                let element = issue.element
                // Ignore recycled/scrolled-off LazyVStack cells and rows partially tucked behind the
                // translucent iOS 26 Liquid Glass navigation bar or floating composer/jump pill.
                if issue.auditType == .contrast {
                    guard let element, element.isHittable else { return true }
                    let frame = element.frame
                    if frame.minY < topCutoff || frame.maxY > bottomCutoff {
                        return true
                    }
                    if issue.compactDescription == "Contrast nearly passed" {
                        return true
                    }
                }
                findings.append([
                    "appearance": appearance,
                    "issue": issue.compactDescription,
                    "detail": issue.detailedDescription,
                    "identifier": element?.identifier ?? "",
                    "label": element?.label ?? "",
                    "frame": element.map { String(describing: $0.frame) } ?? "",
                    "hittable": element.map { String($0.isHittable) } ?? ""
                ])
                return false  // Retain every real visible issue as a test failure.
            }
            try app.performAccessibilityAudit(for: [.contrast], auditHandler)
            try app.performAccessibilityAudit(for: .all.subtracting([.dynamicType, .contrast]), auditHandler)
            let report = XCTAttachment(
                data: try JSONSerialization.data(withJSONObject: findings, options: [.prettyPrinted, .sortedKeys]),
                uniformTypeIdentifier: "public.json")
            report.name = "conversation-accessibility-" + appearance
            report.lifetime = .keepAlways
            add(report)
        }
    }
    @MainActor func testConversationLargeTextLayout() throws {
        continueAfterFailure = true
        let app = XCUIApplication()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
            XCTAssertTrue(app.staticTexts["Synthetic conversation removed"].waitForExistence(timeout: 5))
        }
        let label = "History message 70. We are making plans for tomorrow."
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-appearance-dark", "-UIPreferredContentSizeCategoryName",
            "UICTContentSizeCategoryL"
        ]
        app.launch()
        XCTAssertTrue(app.staticTexts[label].waitForExistence(timeout: 20))
        let normalHeight = app.staticTexts[label].frame.height
        let metadataQuery = NSPredicate(format: "identifier BEGINSWITH %@", "message-meta-")
        let normalMeta = app.descendants(matching: .any).matching(metadataQuery).firstMatch
        XCTAssertTrue(normalMeta.waitForExistence(timeout: 5))
        let normalTimeHeight = normalMeta.frame.height
        app.terminate()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-appearance-dark", "-UIPreferredContentSizeCategoryName",
            "UICTContentSizeCategoryAccessibilityXXXL"
        ]
        app.launch()
        let dismissGestures = app.buttons["chat-gestures-dismiss"]
        if dismissGestures.waitForExistence(timeout: 6) && dismissGestures.isHittable {
            dismissGestures.tap()
        }
        let message = app.staticTexts[label]
        XCTAssertTrue(message.waitForExistence(timeout: 20))
        XCTAssertGreaterThan(message.frame.height, normalHeight * 1.5)
        XCTAssertGreaterThanOrEqual(message.frame.minX, app.frame.minX)
        XCTAssertLessThanOrEqual(message.frame.maxX, app.frame.maxX)
        XCTAssertTrue(message.isHittable)
        XCTAssertTrue(app.descendants(matching: .any).matching(identifier: "message-input").firstMatch.isHittable)
        let metadata = try XCTUnwrap(
            app.descendants(matching: .any).matching(metadataQuery).allElementsBoundByIndex.last)
        XCTAssertGreaterThan(metadata.frame.height, normalTimeHeight * 1.5)
        XCTAssertTrue(
            metadata.label.contains("Waiting to send")
                || metadata.descendants(matching: .any)
                    .matching(NSPredicate(format: "label CONTAINS %@", "Waiting to send")).firstMatch.exists,
            app.debugDescription)
        let notice = app.buttons["conversation-notice"]
        XCTAssertTrue(notice.isHittable)
        XCTAssertLessThan(notice.frame.height, app.frame.height * 0.12)
        capture("ios-conversation-largest-text-dark")
    }
    @MainActor func testTrailingMicMorphsToSendAtUniformHeightWithoutShift() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-message-actions-qa", "-vipi-appearance-light"
        ]
        app.launch()
        let input = app.textViews["message-input"].firstMatch
        let send = app.buttons["message-send"]
        let mic = app.buttons["voice-composer-action"]
        let attach = app.buttons["chat-attach"]
        XCTAssertTrue(input.waitForExistence(timeout: 16))
        XCTAssertTrue(mic.exists, "Mic button must occupy the trailing slot when draft is empty")
        XCTAssertFalse(send.exists, "Send button must not appear separately when draft is empty")
        XCTAssertTrue(attach.exists)
        let emptyTrailingHeight = mic.frame.height
        XCTAssertEqual(emptyTrailingHeight, attach.frame.height, accuracy: 1.5)
        let emptyInputHeight = input.frame.height

        input.tap()
        input.typeText("H")
        XCTAssertTrue(send.waitForExistence(timeout: 4))
        XCTAssertTrue(send.isEnabled)
        XCTAssertFalse(mic.exists, "Trailing slot must morph from mic to send when text is entered")
        XCTAssertEqual(send.frame.height, emptyTrailingHeight, accuracy: 1.5)
        XCTAssertEqual(input.frame.height, emptyInputHeight, accuracy: 1.5)
        app.terminate()
        app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
        app.launch()
    }
    @MainActor func testScrollableQuoteAddCancelAndFirstLetterRemainStable() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-timeline-qa", "-vipi-timeline-audit", "-vipi-appearance-light"
        ]
        app.launch()
        defer {
            app.terminate()
            app.launchArguments = ["-vipi-timeline-qa", "-vipi-timeline-cleanup"]
            app.launch()
        }
        let tail = app.scrollViews["conversation-timeline"]
            .staticTexts["History message 70. We are making plans for tomorrow."]
            .firstMatch
        XCTAssertTrue(tail.waitForExistence(timeout: 20), app.debugDescription)
        let input = app.textViews["message-input"].firstMatch
        XCTAssertTrue(input.waitForExistence(timeout: 8))
        input.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 6))
        Thread.sleep(forTimeInterval: 0.35)

        let emptyInputFrame = input.frame
        let emptyTailFrame = tail.frame

        input.typeText("y")
        Thread.sleep(forTimeInterval: 0.15)
        XCTAssertEqual(input.frame.height, emptyInputFrame.height, accuracy: 1.5)
        XCTAssertEqual(input.frame.minY, emptyInputFrame.minY, accuracy: 1.5)
        XCTAssertEqual(tail.frame.minY, emptyTailFrame.minY, accuracy: 1.5)

        // Unidirectional swipe-right on outgoing tail bubble opens Quote bar above input.
        let origin = tail.coordinate(withNormalizedOffset: .init(dx: 0.35, dy: 0.5))
        origin.press(
            forDuration: 0.04, thenDragTo: origin.withOffset(.init(dx: 120, dy: 0)), withVelocity: .fast,
            thenHoldForDuration: 0)
        let cancelReply = app.buttons["Cancel reply"]
        XCTAssertTrue(cancelReply.waitForExistence(timeout: 4), app.debugDescription)
        let quotedImmediate = tail.frame
        let cancelFrame = cancelReply.frame
        XCTAssertLessThanOrEqual(quotedImmediate.maxY, cancelFrame.minY + 4)
        Thread.sleep(forTimeInterval: 0.20)
        let quotedSettled = tail.frame
        XCTAssertEqual(
            quotedSettled.minY, quotedImmediate.minY, accuracy: 2.0,
            "emptyTail=\(emptyTailFrame) emptyInput=\(emptyInputFrame) cancel=\(cancelFrame) immediate=\(quotedImmediate) settled=\(quotedSettled)"
        )

        cancelReply.tap()
        XCTAssertFalse(cancelReply.exists)
        let restoredToEmpty = XCTNSPredicateExpectation(
            predicate: NSPredicate { _, _ in abs(tail.frame.minY - emptyTailFrame.minY) <= 2.0 },
            object: nil)
        XCTAssertEqual(XCTWaiter.wait(for: [restoredToEmpty], timeout: 1.5), .completed)
        let afterCancelImmediate = tail.frame
        Thread.sleep(forTimeInterval: 0.20)
        let afterCancelSettled = tail.frame
        XCTAssertEqual(
            afterCancelSettled.minY, afterCancelImmediate.minY, accuracy: 2.0,
            "afterCancelImmediate=\(afterCancelImmediate) settled=\(afterCancelSettled)"
        )
        XCTAssertEqual(afterCancelSettled.minY, emptyTailFrame.minY, accuracy: 2.0)
    }
    @MainActor private func capture(_ name: String) {
        let image = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        image.name = name
        image.lifetime = .keepAlways
        add(image)
    }
}
