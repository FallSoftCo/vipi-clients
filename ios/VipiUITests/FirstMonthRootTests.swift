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
    func testArabicInboxHidesGlobalLanguagePickerAndMirrorsTheWordmark() throws {
        let app = XCUIApplication()
        app.launchArguments = [
            "-vipi-preview-home", "-vipi-target", "pt", "-AppleLanguages", "(ar)", "-AppleLocale", "ar_SA"
        ]
        app.launch()
        defer { app.terminate() }
        let mark = app.descendants(matching: .any)["inbox-wordmark"].firstMatch
        let profile = app.buttons["inbox-settings-button"].firstMatch
        XCTAssertTrue(mark.waitForExistence(timeout: 12))
        XCTAssertTrue(profile.waitForExistence(timeout: 6))
        XCTAssertFalse(app.buttons["inbox-practice-language"].exists)
        XCTAssertGreaterThan(
            mark.frame.midX,
            profile.frame.midX,
            "Arabic RTL layout must mirror wordmark to the trailing right edge opposite profile"
        )
        let screenshot = XCTAttachment(screenshot: app.screenshot())
        screenshot.name = "inbox-language-rtl"
        screenshot.lifetime = .keepAlways
        add(screenshot)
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
