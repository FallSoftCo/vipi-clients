import CryptoKit
import ImageIO
import UIKit
import Vision
import XCTest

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
    func testBackupExplainsInvalidPassphrasesAndCancelsNativeExportAtActualRoot() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, backupValidation: true)
    }
    func testLargestBackupExplainsInvalidPasswordsAndCancelsNativeExportAtActualRoot() throws {
        try checkJourney(largest: true, reading: "en-zh", fullTranslation: true, backupValidation: true)
    }
    func testSystemNotificationReturnsFromSettingsToChatsWithoutLosingMessages() throws {
        try checkJourney(largest: false, reading: "en-zh", fullTranslation: true, notificationNavigation: true)
    }
}
