import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

/// Production rows and UIKit recognizers; explicit controlled reader/translation.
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
