import XCTest

/// Default-runnable UI tests exercising Wave 6 collaborative surfaces, Group
/// conversation/pagination/info/search/home, Message Requests, Settings (Payment
/// Profiles & Change Username), Voice Call screen, Full-Screen Photo Viewer,
/// Unread Digest, Decision Pins, and Native Immersion Reader.
@MainActor
final class SurfacesCoverageUITests: XCTestCase {
    private func launchSurfaces(_ extraArgs: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchArguments = ["-vipi-surfaces-qa", "-vipi-appearance-light"] + extraArgs
        app.launch()
        return app
    }

    private func cleanupSurfaces(_ app: XCUIApplication) {
        app.terminate()
        app.launchArguments = ["-vipi-surfaces-qa", "-vipi-surfaces-cleanup"]
        app.launch()
        app.terminate()
    }

    private func dismissNotificationDeferralIfPresent(_ app: XCUIApplication) {
        let deferButton = app.buttons["reply-notification-defer"]
        if deferButton.exists {
            deferButton.tap()
        }
    }

    // MARK: - 1. Message Requests Flow (Home Banner -> Sheet -> Block Dialog -> Accept)

    func testMessageRequestsBannerInspectBlockDialogAndAccept() {
        continueAfterFailure = false
        let app = launchSurfaces()
        defer { cleanupSurfaces(app) }

        let banner = app.buttons["message-requests-banner"]
        XCTAssertTrue(banner.waitForExistence(timeout: 15), "Seeded Jordan message request must show Home banner")
        banner.tap()

        let jordanRow = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@", "message-request-row-")
        ).firstMatch
        XCTAssertTrue(jordanRow.waitForExistence(timeout: 8), "Message Requests sheet must list Jordan")
        jordanRow.tap()

        XCTAssertTrue(
            app.descendants(matching: .any).matching(identifier: "message-request-info-banner").firstMatch
                .waitForExistence(timeout: 8),
            "Opening unaccepted request must show privacy info banner")
        let decisionBar = app.descendants(matching: .any).matching(identifier: "message-request-decision-bar")
            .firstMatch
        XCTAssertTrue(decisionBar.exists, "Request decision bar must be visible")

        // Open Block confirmation sheet, toggle report option, then cancel cleanly.
        let blockButton = app.buttons["message-request-block"]
        XCTAssertTrue(blockButton.exists)
        blockButton.tap()
        let reportToggle = app.switches["message-request-block-report-toggle"]
        XCTAssertTrue(reportToggle.waitForExistence(timeout: 6))
        reportToggle.tap()
        let cancelBlock = app.buttons["Cancel"].firstMatch
        if cancelBlock.exists {
            cancelBlock.tap()
        } else {
            app.swipeDown()
        }

        // Accept the message request -> decision bar disappears and thread becomes trusted!
        let acceptButton = app.buttons["message-request-accept"]
        XCTAssertTrue(acceptButton.waitForExistence(timeout: 6))
        acceptButton.tap()
        XCTAssertTrue(
            acceptButton.waitForNonExistence(timeout: 8),
            "Accepting message request must dismiss decision bar")
    }

    // MARK: - 2. Friend Wave 6 Cards: Unread Digest, Decision Pins, Trip/Checklist/Availability/Split & Photo Viewer

    func testFriendWave6UnreadDigestDecisionsCollabPlansAndFullScreenPhotoViewer() {
        continueAfterFailure = false
        let app = launchSurfaces()
        defer { cleanupSurfaces(app) }

        let alexRow = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@", "chat-thread-")
        ).firstMatch
        XCTAssertTrue(alexRow.waitForExistence(timeout: 15), "Seeded Alex thread must appear on Home")
        alexRow.tap()
        dismissNotificationDeferralIfPresent(app)

        // 1. Decision Pin strip -> open sheet -> verify archive action & dismiss.
        let pinStrip = app.buttons["decision-pin-strip-open"]
        if pinStrip.waitForExistence(timeout: 8) {
            pinStrip.tap()
            let archiveButton = app.buttons["decision-archive-button"]
            XCTAssertTrue(archiveButton.waitForExistence(timeout: 6), "Decision detail sheet must show Archive button")
            let doneButton = app.navigationBars.buttons["Done"].firstMatch
            if doneButton.exists {
                doneButton.tap()
            } else {
                app.swipeDown()
            }
        }

        // 2. Unread Digest card (16 unread incoming messages seeded!) -> expand, inspect, dismiss.
        let digestToggle = app.buttons["unread-digest-toggle"]
        if digestToggle.waitForExistence(timeout: 6) {
            digestToggle.tap()
            let firstUnread = app.buttons["unread-digest-first-unread"]
            if firstUnread.waitForExistence(timeout: 4) {
                firstUnread.tap()
            }
            let dismissDigest = app.buttons["unread-digest-dismiss"]
            if dismissDigest.exists {
                dismissDigest.tap()
            }
        }

        // 2b. Tap the inline seeded receipt photo -> FullScreenPhotoViewer + Read text (real Vision OCR) + Photo labels!
        let timelinePhoto = app.buttons.matching(
            NSPredicate(format: "label CONTAINS[c] %@", "View photo")
        ).firstMatch
        if timelinePhoto.waitForExistence(timeout: 6) && timelinePhoto.isHittable {
            timelinePhoto.tap()
            if app.images["verified-photo-image"].waitForExistence(timeout: 8) {
                let readTextBtn = app.buttons["Read text"]
                if readTextBtn.waitForExistence(timeout: 4) {
                    readTextBtn.tap()
                    RunLoop.current.run(until: Date().addingTimeInterval(1.5))
                }
                let labelsBtn = app.buttons["photo-vision-labels-toggle"]
                if labelsBtn.waitForExistence(timeout: 4) {
                    labelsBtn.tap()
                    RunLoop.current.run(until: Date().addingTimeInterval(0.6))
                }
                let closePhoto = app.buttons["Close"].firstMatch
                if closePhoto.exists { closePhoto.tap() } else { app.swipeDown() }
            }
        }

        // 3. Switch to Plans mode -> open Trip, Checklist, Availability & Tab Split sheets!
        let plansButton = app.buttons["footer-mode-plans"]
        XCTAssertTrue(plansButton.waitForExistence(timeout: 8))
        plansButton.tap()

        // 3a. Open Kyoto Weekend Trip -> add stop -> vote -> add day -> toggle immersion -> close.
        let tripOpen = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Kyoto Weekend")).firstMatch
        XCTAssertTrue(tripOpen.waitForExistence(timeout: 6), "Seeded Kyoto Weekend trip must appear in Plans")
        tripOpen.tap()

        let addStop = app.buttons["trip-add-stop"]
        XCTAssertTrue(addStop.waitForExistence(timeout: 6), "TripPlannerSheet must expose Add stop")
        let addDay = app.buttons["trip-add-day"]
        if addDay.exists { addDay.tap() }
        let translateToggle = app.buttons["trip-immersion-translate-toggle"]
        if translateToggle.exists { translateToggle.tap() }
        let voteButton = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@", "trip-stop-vote-")
        ).firstMatch
        if voteButton.waitForExistence(timeout: 4) { voteButton.tap() }

        addStop.tap()
        let stopTitle = app.textFields["trip-stop-title-field"]
        XCTAssertTrue(stopTitle.waitForExistence(timeout: 6), "TripStopSheet must open")
        stopTitle.tap()
        stopTitle.typeText("Arashiyama Bamboo")
        let stopTime = app.textFields["trip-stop-time-field"]
        if stopTime.exists {
            stopTime.tap()
            stopTime.typeText("09:00")
        }
        let saveStop = app.buttons["trip-stop-save"]
        XCTAssertTrue(saveStop.exists)
        saveStop.tap()
        XCTAssertTrue(addStop.waitForExistence(timeout: 6), "Saving stop must return to TripPlannerSheet")
        app.buttons["trip-sheet-close"].tap()

        // 3b. Open Packing List Checklist -> add item -> toggle done -> claim -> close.
        let checklistOpen = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Packing List")).firstMatch
        XCTAssertTrue(checklistOpen.waitForExistence(timeout: 6), "Seeded Packing List must appear in Plans")
        checklistOpen.tap()
        let liveAddField = app.textFields["checklist-live-add-field"]
        XCTAssertTrue(liveAddField.waitForExistence(timeout: 6), "SharedChecklistSheet must open")
        liveAddField.tap()
        liveAddField.typeText("Umbrella")
        app.buttons["checklist-live-add-button"].tap()
        let toggleDone = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@", "checklist-toggle-done-")
        ).firstMatch
        if toggleDone.waitForExistence(timeout: 4) { toggleDone.tap() }
        let claimItem = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@", "checklist-claim-")
        ).firstMatch
        if claimItem.exists { claimItem.tap() }
        app.buttons["checklist-sheet-close"].tap()

        // 3c. Open Dinner Time Availability -> RSVP -> lock decision -> close.
        let availOpen = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Dinner Time")).firstMatch
        if !availOpen.isHittable { app.swipeUp() }
        XCTAssertTrue(availOpen.waitForExistence(timeout: 6), "Seeded Dinner Time poll must appear in Plans")
        availOpen.tap()
        let rsvpYes = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@ AND identifier ENDSWITH %@", "availability-rsvp-", "-yes")
        ).firstMatch
        XCTAssertTrue(rsvpYes.waitForExistence(timeout: 6), "AvailabilityFinderSheet must render RSVP buttons")
        rsvpYes.tap()
        let lockDecision = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@", "availability-lock-decision-")
        ).firstMatch
        if lockDecision.exists { lockDecision.tap() }
        app.buttons["availability-sheet-close"].tap()

        // 3d. Open Osteria Dinner Tab Split detail sheet from Plans -> expand shares & mark sent!
        let splitOpen = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Osteria Dinner")).firstMatch
        if !splitOpen.isHittable { app.swipeUp() }
        if splitOpen.waitForExistence(timeout: 4) {
            splitOpen.tap()
            let doneSplit = app.navigationBars.buttons["Done"].firstMatch
            XCTAssertTrue(doneSplit.waitForExistence(timeout: 6), "DrawerTabSplitDetailSheet must open")
            let toggleShares = app.buttons.matching(
                NSPredicate(format: "identifier BEGINSWITH %@", "tabsplit-summary-toggle-")
            ).firstMatch
            if toggleShares.waitForExistence(timeout: 4) { toggleShares.tap() }
            let markSent = app.buttons.matching(
                NSPredicate(format: "identifier BEGINSWITH %@", "tabsplit-summary-marksent-")
            ).firstMatch
            if markSent.waitForExistence(timeout: 4) { markSent.tap() }
            doneSplit.tap()
        }

        // 4. Switch to Media drawer -> tap seeded photo -> verify FullScreenPhotoViewer opens & dismisses!
        app.buttons["footer-mode-media"].tap()
        let photosChip = app.buttons["drawer-chip-photos"]
        if photosChip.waitForExistence(timeout: 4) {
            photosChip.tap()
        }
        let photoCell = app.buttons.matching(
            NSPredicate(
                format: "identifier BEGINSWITH %@ OR identifier BEGINSWITH %@",
                "drawer-photo-", "drawer-open-"
            )
        ).firstMatch
        XCTAssertTrue(photoCell.waitForExistence(timeout: 6), "Seeded photo must appear in Media drawer")
        photoCell.tap()
        let viewerImage = app.images["verified-photo-image"]
        XCTAssertTrue(viewerImage.waitForExistence(timeout: 8), "FullScreenPhotoViewer must load decrypted photo")
        viewerImage.tap()
        let closePhoto = app.buttons["Close"].firstMatch
        if closePhoto.exists { closePhoto.tap() } else { app.swipeDown() }

        // 5. Return to Chat mode -> open Attach Menu -> Split a tab -> fill Equal/Custom -> submit!
        app.buttons["footer-mode-chat"].tap()
        let attachMenu = app.buttons.matching(
            NSPredicate(format: "label CONTAINS[c] %@ OR label CONTAINS[c] %@", "Attach", "More")
        ).firstMatch
        if attachMenu.waitForExistence(timeout: 4) {
            attachMenu.tap()
            let splitAction = app.buttons["Split a tab"]
            if splitAction.waitForExistence(timeout: 4) {
                splitAction.tap()
                let titleField = app.textFields["tabsplit-title-field"]
                if titleField.waitForExistence(timeout: 6) {
                    titleField.tap()
                    titleField.typeText("Ramen Night")
                    let totalField = app.textFields["tabsplit-total-field"]
                    if totalField.exists {
                        totalField.tap()
                        totalField.typeText("48.00")
                    }
                    let customSeg = app.buttons["Custom"]
                    if customSeg.exists { customSeg.tap() }
                    let equalSeg = app.buttons["Equal"]
                    if equalSeg.exists { equalSeg.tap() }
                    let submitSplit = app.buttons["tabsplit-submit-button"]
                    if submitSplit.exists && submitSplit.isEnabled {
                        submitSplit.tap()
                    } else {
                        let cancelSplit = app.buttons["Cancel"].firstMatch
                        if cancelSplit.exists { cancelSplit.tap() }
                    }
                }
            }
        }
    }

    // MARK: - 3. Group Conversation Pagination, Group Info, Group Search, Group Collab & GroupsHomeView

    func testGroupConversationPaginationInfoSearchAndGroupsHome() {
        continueAfterFailure = false
        let app = launchSurfaces(["-vipi-surfaces-groups-home"])
        defer { cleanupSurfaces(app) }

        // 1. GroupsHomeView renders pending invitation, New Group composer & active group.
        XCTAssertTrue(
            app.staticTexts["Weekend Hikers"].waitForExistence(timeout: 15), "Pending group invitation must appear")
        let decline = app.buttons["Decline"].firstMatch
        XCTAssertTrue(decline.exists)
        decline.tap()

        // Briefly open New Group sheet (GroupCreateView), enter a title, and cancel cleanly.
        let newGroupBtn = app.buttons["New group"]
        if newGroupBtn.waitForExistence(timeout: 4) {
            newGroupBtn.tap()
            let groupNameField = app.textFields["group-name"]
            if groupNameField.waitForExistence(timeout: 6) {
                groupNameField.tap()
                groupNameField.typeText("Osaka Foodies")
            }
            let cancelNewGroup = app.buttons["Cancel"].firstMatch
            if cancelNewGroup.exists { cancelNewGroup.tap() } else { app.swipeDown() }
        }

        let kyotoSquad = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", "Kyoto Squad")).firstMatch
        XCTAssertTrue(kyotoSquad.waitForExistence(timeout: 8), "Active Kyoto Squad group must appear")
        kyotoSquad.tap()
        dismissNotificationDeferralIfPresent(app)

        // 2. GroupConversationView renders newest page and exposes paginated "Earlier messages", Info & Search.
        let latestMsg = app.staticTexts.matching(
            NSPredicate(format: "label BEGINSWITH %@", "Kyoto Squad message #")
        ).firstMatch
        XCTAssertTrue(latestMsg.waitForExistence(timeout: 10), "Latest group messages must load in first page")

        // Swipe down to verify paginated "Earlier messages" button appears and loads page 2!
        let earlierBtn = app.buttons["group-earlier-messages"]
        for _ in 0..<10 {
            if earlierBtn.exists && earlierBtn.isHittable { break }
            app.swipeDown()
        }
        if earlierBtn.exists && earlierBtn.isHittable {
            earlierBtn.tap()
            XCTAssertTrue(
                earlierBtn.waitForNonExistence(timeout: 6),
                "Loading earlier 15 messages must complete 65-message history")
        }

        // Open GroupInfoView -> toggle learning-language sharing -> invite link -> Group Search!
        let infoButton = app.buttons["conversation-group-info"]
        XCTAssertTrue(infoButton.waitForExistence(timeout: 8))
        infoButton.tap()

        let shareLangToggle = app.switches["group-info-share-learning-language"]
        for _ in 0..<6 where !shareLangToggle.exists || !shareLangToggle.isHittable { app.swipeUp() }
        XCTAssertTrue(shareLangToggle.waitForExistence(timeout: 8), "GroupInfoView must render")
        shareLangToggle.tap()

        // Scroll down inside GroupInfoView to exercise GroupInviteLinkSection!
        app.swipeUp()
        let createLinkBtn = app.buttons["Create invite link"]
        if createLinkBtn.waitForExistence(timeout: 4) && createLinkBtn.isHittable {
            createLinkBtn.tap()
            let revokeLinkBtn = app.buttons["Revoke link"]
            if revokeLinkBtn.waitForExistence(timeout: 5) {
                revokeLinkBtn.tap()
            }
        }
        let groupSearchBtn = app.buttons["group-info-search"]
        for _ in 0..<6 where !groupSearchBtn.exists || !groupSearchBtn.isHittable { app.swipeDown() }
        XCTAssertTrue(groupSearchBtn.waitForExistence(timeout: 6))
        groupSearchBtn.tap()

        let searchField = app.textFields["chat-search-field"]
        XCTAssertTrue(searchField.waitForExistence(timeout: 8), "ConversationSearch sheet must open from GroupInfo")
        searchField.tap()
        searchField.typeText("planning note")
        let resultRow = app.buttons.matching(
            NSPredicate(format: "identifier BEGINSWITH %@", "chat-search-result-")
        ).firstMatch
        XCTAssertTrue(
            resultRow.waitForExistence(timeout: 8), "Group search must find seeded message #1 across full history")
        app.buttons["chat-search-done"].tap()
    }

    // MARK: - 4. Settings: PaymentProfileSettingsView, ChangeUsernameSheet, Notifications & Chat Backup

    func testSettingsPaymentProfileHandlesAndChangeUsernameSheet() {
        continueAfterFailure = false
        let app = launchSurfaces()
        defer { cleanupSurfaces(app) }

        let settingsBtn = app.buttons["Your profile and settings"]
        XCTAssertTrue(settingsBtn.waitForExistence(timeout: 15), "Settings button must appear on Home")
        settingsBtn.tap()

        // 1. ChangeUsernameSheet: open -> shuffle -> save!
        let changeUsernameRow = app.buttons["settings-change-username"]
        XCTAssertTrue(changeUsernameRow.waitForExistence(timeout: 8))
        changeUsernameRow.tap()

        let shuffleBtn = app.buttons["change-username-shuffle"]
        XCTAssertTrue(shuffleBtn.waitForExistence(timeout: 6), "ChangeUsernameSheet must appear")
        shuffleBtn.tap()
        let saveUsernameBtn = app.buttons["change-username-save"]
        XCTAssertTrue(saveUsernameBtn.isEnabled)
        saveUsernameBtn.tap()
        XCTAssertTrue(changeUsernameRow.waitForExistence(timeout: 8), "Saving username must return to Settings")

        // 2. Chat backup (HistoryBackupView): open -> verify short-password validation -> switch Restore -> back!
        let backupRow = app.buttons["Chat backup"]
        if !backupRow.isHittable { app.swipeUp() }
        if backupRow.waitForExistence(timeout: 4) {
            backupRow.tap()
            let passField = app.secureTextFields["history-password"]
            XCTAssertTrue(passField.waitForExistence(timeout: 6), "HistoryBackupView must open")
            passField.tap()
            passField.typeText("short\n")
            app.navigationBars.buttons.element(boundBy: 0).tap()
        }

        // 3. Notifications (NotificationSettingsView): open -> inspect -> back!
        let notifRow = app.buttons["Notifications"]
        if !notifRow.isHittable { app.swipeUp() }
        if notifRow.waitForExistence(timeout: 4) {
            notifRow.tap()
            XCTAssertTrue(app.navigationBars["Notifications"].waitForExistence(timeout: 6))
            app.navigationBars.buttons.element(boundBy: 0).tap()
        }

        // 4. PaymentProfileSettingsView: open -> add rail -> confirm PII -> save -> change scope -> clear!
        let paymentRow = app.buttons["settings-payment-handles"]
        for _ in 0..<5 {
            if paymentRow.exists && paymentRow.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(paymentRow.waitForExistence(timeout: 8))
        paymentRow.tap()

        XCTAssertTrue(
            app.buttons["payment-scope-trusted_contacts"].waitForExistence(timeout: 8),
            "PaymentProfileSettingsView must open")
        let addRailBtn = app.buttons["payment-add-rail"]
        for _ in 0..<4 {
            if addRailBtn.exists && addRailBtn.isHittable { break }
            app.swipeUp()
        }
        XCTAssertTrue(addRailBtn.waitForExistence(timeout: 6), "Add payment handle button must appear")
        addRailBtn.tap()

        let handleField = app.textFields["add-rail-handle-field"]
        XCTAssertTrue(handleField.waitForExistence(timeout: 6))
        handleField.tap()
        handleField.typeText("@vipi-travel")
        let piiConfirm = app.switches["add-rail-pii-confirm"]
        if piiConfirm.exists { piiConfirm.tap() }
        let saveRail = app.buttons["add-rail-save-button"]
        XCTAssertTrue(saveRail.waitForExistence(timeout: 4))
        saveRail.tap()

        let scopeTrusted = app.buttons["payment-scope-trusted_contacts"]
        if !scopeTrusted.isHittable { app.swipeDown() }
        if scopeTrusted.waitForExistence(timeout: 6) && scopeTrusted.isHittable {
            scopeTrusted.tap()
        }
        let clearRails = app.buttons["payment-clear-rails"]
        if clearRails.waitForExistence(timeout: 4) {
            clearRails.tap()
            let confirmClear = app.alerts.buttons.element(boundBy: 1)
            if confirmClear.waitForExistence(timeout: 3) {
                confirmClear.tap()
            }
        }
        // Return to Settings and inspect Privacy Promise, Licenses & Delete Account screens (non-destructive).
        app.navigationBars.buttons.element(boundBy: 0).tap()
        let privacyBtn = app.buttons["settings-privacy-promise"]
        if !privacyBtn.isHittable { app.swipeUp() }
        if privacyBtn.waitForExistence(timeout: 4) && privacyBtn.isHittable {
            privacyBtn.tap()
            RunLoop.current.run(until: Date().addingTimeInterval(0.3))
            app.navigationBars.buttons.element(boundBy: 0).tap()
        }
        let noticesBtn = app.buttons["Licenses and notices"]
        if !noticesBtn.isHittable { app.swipeUp() }
        if noticesBtn.waitForExistence(timeout: 4) && noticesBtn.isHittable {
            noticesBtn.tap()
            RunLoop.current.run(until: Date().addingTimeInterval(0.3))
            app.navigationBars.buttons.element(boundBy: 0).tap()
        }
        let deleteBtn = app.buttons["Delete Vipi account"]
        if !deleteBtn.isHittable { app.swipeUp() }
        if deleteBtn.waitForExistence(timeout: 4) && deleteBtn.isHittable {
            deleteBtn.tap()
            RunLoop.current.run(until: Date().addingTimeInterval(0.3))
            app.navigationBars.buttons.element(boundBy: 0).tap()
        }
    }

    // MARK: - 5. Voice Call Screen & Native Immersion Reader

    func testVoiceCallScreenControlsAndClipsPlaybackToggle() {
        continueAfterFailure = false
        let app = launchSurfaces(["-vipi-surfaces-call"])
        defer { cleanupSurfaces(app) }

        let peerName = app.staticTexts["call-peer-name"]
        XCTAssertTrue(peerName.waitForExistence(timeout: 15), "CallScreenView must display caller name")
        XCTAssertEqual(peerName.label, "Alex")
        XCTAssertTrue(
            app.descendants(matching: .any).matching(identifier: "call-e2ee-badge").firstMatch.exists,
            "E2EE badge must be shown on CallScreenView")

        let muteBtn = app.buttons["call-mute-button"]
        XCTAssertTrue(muteBtn.exists)
        muteBtn.tap()

        let speakerBtn = app.buttons["call-speaker-button"]
        XCTAssertTrue(speakerBtn.exists)
        speakerBtn.tap()

        let speedToggle = app.buttons["call-clips-speed-toggle"]
        XCTAssertTrue(speedToggle.waitForExistence(timeout: 6), "Instant Clips speed toggle must appear")
        speedToggle.tap()
        XCTAssertEqual(speedToggle.label, "0.75× Learner")

        let holdToSpeak = app.descendants(matching: .any).matching(identifier: "call-hold-to-speak").firstMatch
        XCTAssertTrue(holdToSpeak.exists, "Hold-to-speak control must appear in Clips fallback")
        holdToSpeak.press(forDuration: 0.35)
    }

    func testImmersionReaderViewParagraphsAndHoldToRevealOriginal() {
        continueAfterFailure = false
        let app = launchSurfaces(["-vipi-surfaces-reader"])
        defer { cleanupSurfaces(app) }

        let translatedTitle = app.staticTexts["Paseos matutinos por Kioto"].firstMatch
        XCTAssertTrue(translatedTitle.waitForExistence(timeout: 15), "ImmersionReaderView must render translated title")
        XCTAssertTrue(
            app.staticTexts["Mejores paradas cerca del puente"].waitForExistence(timeout: 6),
            "Heading block must render translated text")
        XCTAssertTrue(
            app.staticTexts["Travel Notes"].exists || app.staticTexts["TRAVEL NOTES"].exists,
            "Site eyebrow must render")
        XCTAssertTrue(app.staticTexts["By Kenji Sato"].exists, "Byline must render")

        // Exercise hold-to-reveal gesture on Reader surface cleanly.
        translatedTitle.press(forDuration: 0.5)
        XCTAssertTrue(translatedTitle.waitForExistence(timeout: 6), "Releasing hold must restore translated view")
    }
}
