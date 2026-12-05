import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

extension FirstMonthRootTests {
    func checkJourney(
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
                        ("accessibility-extra-extra-extra-large", .accessibilityExtraExtraExtraLarge),
                        ("large", .large)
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
    }
}
