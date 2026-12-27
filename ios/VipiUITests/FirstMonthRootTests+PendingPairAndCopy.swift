import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

extension FirstMonthRootTests {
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
    /// Controlled SDK result lifecycle through real auth/Signal/vault/Friend and
    /// production native pickers. This is explicitly not SDK translation quality.
    func checkPendingPairAtActualRoot(in app: XCUIApplication, evidence: @escaping () -> [String: Any]) throws {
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
        let source = app.buttons["language-source-picker"], target = app.buttons["language-download-target-picker"]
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

    func checkTouchCopy(in app: XCUIApplication, bot: Bool, evidence: @escaping () -> [String: Any]) throws {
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

}
