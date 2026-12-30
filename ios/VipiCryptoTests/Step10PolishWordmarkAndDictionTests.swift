import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class Step10PolishWordmarkAndDictionTests: XCTestCase {
    private func makeIsolatedDefaults() throws -> UserDefaults {
        let suiteName = "co.fallsoft.vipi.step10.tests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        addTeardownBlock { defaults.removePersistentDomain(forName: suiteName) }
        return defaults
    }

    private func assertHostsCleanly<V: View>(_ view: V, size: CGSize = CGSize(width: 390, height: 844)) {
        let host = UIHostingController(rootView: view)
        host.view.frame = CGRect(origin: .zero, size: size)
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        let fitted = host.sizeThatFits(in: size)
        XCTAssertGreaterThan(fitted.width, 0)
        XCTAssertGreaterThan(fitted.height, 0)
    }

    // MARK: - 1. Stuck-Only Deep Immersion Tracker (#8)

    func testDeepImmersionStuckTrackerNeverShowsEagerlyAndTriggersOnlyWhenStuck() {
        let tracker = DeepImmersionStuckTracker(lingerMs: 10_000, hesitantTapThreshold: 2)
        let t0: Int64 = 1_000_000

        // Never shows eagerly at chat open (0 ms elapsed, 0 taps).
        tracker.syncObservation(eligible: true, nowMs: t0)
        XCTAssertFalse(
            tracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0
            )
        )
        XCTAssertFalse(
            tracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0 + 9_999
            )
        )

        // Triggers after 10s linger with zero interaction.
        XCTAssertTrue(
            tracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0 + 10_000
            )
        )

        // Single tap cancels pure-linger trigger until threshold (2) is hit.
        tracker.recordForeignTap()
        XCTAssertFalse(
            tracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0 + 15_000
            )
        )

        // Second hesitant tap triggers immediately even without waiting.
        tracker.recordForeignTap()
        XCTAssertTrue(
            tracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0 + 100
            )
        )

        // Long-press reveal suppresses immediately.
        tracker.recordLongPressReveal()
        XCTAssertFalse(
            tracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0 + 30_000
            )
        )

        // Reply suppresses immediately on a fresh tracker.
        let replyTracker = DeepImmersionStuckTracker()
        replyTracker.syncObservation(eligible: true, nowMs: t0)
        replyTracker.recordReplySent()
        XCTAssertFalse(
            replyTracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0 + 20_000
            )
        )

        // Dismissal suppresses immediately on a fresh tracker.
        let dismissedTracker = DeepImmersionStuckTracker()
        dismissedTracker.syncObservation(eligible: true, nowMs: t0)
        dismissedTracker.recordDismissed()
        XCTAssertFalse(
            dismissedTracker.shouldShow(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasImmersionModeAction: true,
                hasVisibleForeignMessage: true,
                nowMs: t0 + 20_000
            )
        )

        // Never shows in Shallow mode, blocked chats, message requests, or without foreign messages.
        let freshTracker = DeepImmersionStuckTracker()
        freshTracker.syncObservation(eligible: true, nowMs: t0)
        XCTAssertFalse(
            freshTracker.shouldShow(
                deepModeActive: false, dismissed: false, blocked: false, isMessageRequest: false,
                hasImmersionModeAction: true, hasVisibleForeignMessage: true, nowMs: t0 + 20_000
            )
        )
        XCTAssertFalse(
            freshTracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: true, isMessageRequest: false,
                hasImmersionModeAction: true, hasVisibleForeignMessage: true, nowMs: t0 + 20_000
            )
        )
        XCTAssertFalse(
            freshTracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: false, isMessageRequest: true,
                hasImmersionModeAction: true, hasVisibleForeignMessage: true, nowMs: t0 + 20_000
            )
        )
        XCTAssertFalse(
            freshTracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: false, isMessageRequest: false,
                hasImmersionModeAction: true, hasVisibleForeignMessage: false, nowMs: t0 + 20_000
            )
        )

        assertHostsCleanly(DeepImmersionHeaderTooltip(onSwitchToShallow: {}), size: CGSize(width: 240, height: 64))
    }

    // MARK: - 2. Signature Vipi Wordmark Typography & Bundled Font (#43)

    func testVipiWordmarkFontBundleHeaderAndRegexBoundaries() throws {
        let fontURL = try XCTUnwrap(Bundle.main.url(forResource: "VipiWordmark", withExtension: "ttf"))
        let fontData = try Data(contentsOf: fontURL)
        XCTAssertGreaterThan(fontData.count, 50_000)
        // TrueType SFNT header bytes: 0x00010000
        XCTAssertEqual(Array(fontData.prefix(4)), [0x00, 0x01, 0x00, 0x00])
        XCTAssertTrue(
            VipiWordmarkTypography.isFontRegistered(),
            "KaushanScript-Regular must be registered in UIAppFonts"
        )

        let matchedText = "Try Vipi today! Vipi’s chats keep vipi private on Vipi."
        let matchedSlices = VipiWordmarkTypography.findRanges(in: matchedText).map { String(matchedText[$0]) }
        XCTAssertEqual(matchedSlices, ["Vipi", "Vipi", "vipi", "Vipi"])

        let ignored = "vipi-us-ash mambovipi.app @vipi VipiTown vipi_wordmark vipi.app https://vipi.app/invite"
        XCTAssertTrue(VipiWordmarkTypography.findRanges(in: ignored).isEmpty)

        assertHostsCleanly(VipiWordmarkGreeting(text: "Mambo Vipi"), size: CGSize(width: 340, height: 110))
        assertHostsCleanly(
            VipiBrandText("Messaging on Vipi is free."),
            size: CGSize(width: 340, height: 60)
        )
    }

    // MARK: - 3. Guest Copy & Zero Passive Save-Account Banner (#42)

    func testNoPassiveGuestBannerAndClearSignUpErrorCopy() {
        XCTAssertFalse(shouldShowGuestMeterBanner(isGuest: true, guestCapCardActive: false))
        XCTAssertFalse(shouldShowGuestMeterBanner(isGuest: true, guestCapCardActive: true))

        for code in ["full_account_required", "guest_text_only", "guest_calls_disabled", "guest_cap_reached"] {
            let desc = VipiErrorCopy.descriptor(code: code)
            XCTAssertNotNil(desc, code)
            let message = desc?.key ?? ""
            XCTAssertFalse(message.localizedCaseInsensitiveContains("save your account"), "\(code): \(message)")
            XCTAssertFalse(message.localizedCaseInsensitiveContains("save account"), "\(code): \(message)")
            XCTAssertTrue(message.localizedCaseInsensitiveContains("create your account"), "\(code): \(message)")
        }

        assertHostsCleanly(
            GuestCapComposerCard(outboundCap: 4, onSaveAccount: {}),
            size: CGSize(width: 390, height: 220)
        )
    }

    // MARK: - 4. Floor -2 Theme Grid, Erasure Reset & ShareDonations Name (#39, P1)

    func testFloorMinus2ThemeGridWipeResetsPaletteAndShareDonationsUsesRealName() throws {
        let defaults = try makeIsolatedDefaults()
        let tempBase = FileManager.default.temporaryDirectory
            .appendingPathComponent("step10-me-\(UUID().uuidString.lowercased())", isDirectory: true)
        defer { try? FileManager.default.removeItem(at: tempBase) }

        VipiPalette.setActiveTheme(.starlight)
        XCTAssertEqual(VipiPalette.activeThemeId, .starlight)
        MeSpaceStore.wipeAllLocalData(baseDirectory: tempBase, defaults: defaults)
        XCTAssertEqual(VipiPalette.activeThemeId, .mambo)

        let namedSelf = ShareTargetEntry(id: "me", displayName: "Arjun", handle: nil, isGroup: false, isMe: true)
        XCTAssertEqual(ShareDirectDonations.sanitizedDisplayName(for: namedSelf), "Arjun")
        let blankSelf = ShareTargetEntry(id: "me", displayName: "   ", handle: nil, isGroup: false, isMe: true)
        XCTAssertEqual(ShareDirectDonations.sanitizedDisplayName(for: blankSelf), "You")

        let appState = AppState(defaults: defaults)
        let auth = AuthenticationManager()
        let meStore = MeSpaceStore(baseDirectory: tempBase, defaults: defaults)
        let aloneTimeStore = AloneTimeLocalStore(
            baseDirectory: tempBase,
            defaults: defaults,
            sharedGroupRoot: tempBase
        )
        let broadcastsStore = BroadcastsLocalStore(
            baseDirectory: tempBase,
            defaults: defaults,
            selfUserId: "step10-self",
            selfDisplayName: "Arjun"
        )
        let coordinator = SpatialShellCoordinator(
            meStore: meStore,
            aloneTimeStore: aloneTimeStore,
            broadcastsStore: broadcastsStore
        )
        assertHostsCleanly(
            SpatialUndergroundRoutineFloorView(coordinator: coordinator, chat: nil)
                .environment(appState)
                .environment(auth),
            size: CGSize(width: 390, height: 844)
        )
        XCTAssertEqual(OnboardingView.defaultTagline, "Fluency with friends.")
        assertHostsCleanly(
            OnboardingView()
                .environment(appState)
                .environment(auth),
            size: CGSize(width: 390, height: 844)
        )
    }

    // MARK: - 5. Plain-Language Diction Verification

    func testCoreLocalizedStringsAvoidJargonAndLeaks() {
        let banned = [
            "Tune Vipi",
            "Your Feel",
            "Living Horizon",
            "Capability Atlas",
            "Mirror Studio",
            "Grammar Lab",
            "push_wakes",
            "Guided Story",
            "4-beat story",
            "@rjuniyer",
            "Save your account",
            "Message gestures",
            "Just yours",
            "Just for you",
            "quiet control room",
            "Me is your",
            "private offline journal"
        ]
        for key in [
            "Horizon, quiet sky",
            "Set your routine",
            "Your theme",
            "Private notes & settings",
            "Jot private notes, keep a checklist, and adjust your Vipi settings in one place. Everything here stays offline on this phone — never a public profile or feed.",
            "Saved in your private notes",
            "✓ Updated privately · %1$@",
            "Create your account before subscribing.",
            "Create your account to keep using this feature.",
            "Create your account to make voice calls.",
            "Create your account to share files or media."
        ] {
            let resolved = String(localized: String.LocalizationValue(key))
            for term in banned {
                XCTAssertFalse(
                    resolved.localizedCaseInsensitiveContains(term),
                    "Localized string for \(key) leaked banned term \(term): \(resolved)"
                )
            }
        }
    }

    func testPersonalSpaceDictionCleanupAndEveningEmptyHorizonCardContrast() throws {
        XCTAssertEqual(PersonalFloorLabel.justYoursTitle(displayName: nil), "Private notes & settings")
        XCTAssertEqual(PersonalFloorLabel.justYoursTitle(displayName: "Arjun"), "Private notes & settings")
        XCTAssertFalse(PersonalFloorLabel.justYoursTitle(displayName: "Arjun").contains("Just "))

        let iosRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let bannedPhrases = [
            "Just yours",
            "Just for you",
            "quiet control room",
            "Me is your",
            "private offline journal"
        ]
        for rel in [
            "Vipi/UI/PersonalFloorLabel.swift",
            "Vipi/Horizon/MeFirstRunWizardView.swift",
            "Vipi/MeBot/MeSpaceView.swift",
            "Vipi/MeBot/MeSpaceStore.swift",
            "Vipi/MeBot/MeSpaceThemes.swift",
            "Vipi/App/SpatialUndergroundFloorViews.swift",
            "Vipi/App/SpatialUndergroundPrivacyFloorView.swift",
            "Vipi/Horizon/HorizonParcelUnwrapView.swift"
        ] {
            let src = try String(contentsOf: iosRoot.appendingPathComponent(rel), encoding: .utf8)
            for phrase in bannedPhrases {
                XCTAssertFalse(
                    src.localizedCaseInsensitiveContains(phrase),
                    "\(rel) still contains banned diction '\(phrase)'"
                )
            }
        }

        let wizardSrc = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Horizon/MeFirstRunWizardView.swift"),
            encoding: .utf8
        )
        XCTAssertTrue(
            wizardSrc.contains(
                "Jot private notes, keep a checklist, and adjust your Vipi settings in one place. Everything here stays offline on this phone — never a public profile or feed."
            )
        )

        func relativeLuminance(_ hex: UInt32) -> Double {
            func linear(_ channel: UInt32) -> Double {
                let s = Double(channel & 0xFF) / 255.0
                return s <= 0.03928 ? s / 12.92 : pow((s + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * linear(hex >> 16) + 0.7152 * linear(hex >> 8) + 0.0722 * linear(hex)
        }
        func contrastRatio(_ a: UInt32, _ b: UInt32) -> Double {
            let la = relativeLuminance(a)
            let lb = relativeLuminance(b)
            return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
        }

        // Light-sky daytime empty Horizon card meets WCAG AA (>= 4.5:1) against both gradient stops.
        XCTAssertGreaterThanOrEqual(
            contrastRatio(PostcardStationeryPalette.lightInkHex, PostcardStationeryPalette.lightTopHex), 4.5
        )
        XCTAssertGreaterThanOrEqual(
            contrastRatio(PostcardStationeryPalette.lightInkHex, PostcardStationeryPalette.lightBottomHex), 4.5
        )
        XCTAssertGreaterThanOrEqual(
            contrastRatio(
                PostcardStationeryPalette.lightOnTerracottaHex,
                PostcardStationeryPalette.lightTerracottaHex
            ),
            4.5
        )

        // Evening/night dark-sky empty Horizon card uses crisp off-white ink (>= 4.5:1), never dark ink.
        XCTAssertGreaterThanOrEqual(
            contrastRatio(PostcardStationeryPalette.darkInkHex, PostcardStationeryPalette.darkTopHex), 4.5
        )
        XCTAssertGreaterThanOrEqual(
            contrastRatio(PostcardStationeryPalette.darkInkHex, PostcardStationeryPalette.darkBottomHex), 4.5
        )
        XCTAssertGreaterThanOrEqual(
            contrastRatio(
                PostcardStationeryPalette.darkOnTerracottaHex,
                PostcardStationeryPalette.darkTerracottaHex
            ),
            4.5
        )

        let broadcastsSrc = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Broadcasts/Floor1BroadcastsView.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(
            broadcastsSrc.contains(
                "Text(String(localized: \"Quiet sky in your circle\"))\n                .font(.system(size: 19, weight: .medium, design: .serif))\n                .foregroundStyle(Color(red: 0.14, green: 0.09, blue: 0.13))"
            )
        )
        XCTAssertTrue(broadcastsSrc.contains("PostcardStationeryPalette.ink(isDark: isDark)"))

        assertHostsCleanly(
            CalmHorizonEmptyDockCard(onShare: {}).environment(\.colorScheme, .light),
            size: CGSize(width: 354, height: 140)
        )
        assertHostsCleanly(
            CalmHorizonEmptyDockCard(onShare: {}).environment(\.colorScheme, .dark),
            size: CGSize(width: 354, height: 140)
        )
    }

    // MARK: - 6. Floating Manual-Action FAB Policy & Keyboard Auto-Hide (#49)

    func testConversationFooterAlertPolicyEnforcesManualOnlyCompactFABsAndKeyboardHide() {
        XCTAssertTrue(
            ConversationFooterAlertPolicy.shouldShowFloatingActionFABs(
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            ConversationFooterAlertPolicy.shouldShowFloatingActionFABs(
                keyboardVisible: true,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            ConversationFooterAlertPolicy.shouldShowFloatingActionFABs(
                keyboardVisible: false,
                composerFocused: true,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            ConversationFooterAlertPolicy.shouldShowFloatingActionFABs(
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: true,
                activeCallDockOpen: false,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            ConversationFooterAlertPolicy.shouldShowFloatingActionFABs(
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: true,
                isSuppressedConversation: false
            )
        )
        XCTAssertFalse(
            ConversationFooterAlertPolicy.shouldShowFloatingActionFABs(
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                isSuppressedConversation: true
            )
        )

        // Unrequested background voice issues/downloads never spawn a FAB.
        XCTAssertFalse(
            ConversationFooterAlertPolicy.shouldSurfaceManualVoiceAction(
                userRequestedVoiceAction: false,
                speechUnavailableOrErrored: true,
                neuralDownloadFailed: true,
                neuralDownloading: true
            )
        )
        XCTAssertTrue(
            ConversationFooterAlertPolicy.shouldSurfaceManualVoiceAction(
                userRequestedVoiceAction: true,
                speechUnavailableOrErrored: true,
                neuralDownloadFailed: false,
                neuralDownloading: false
            )
        )
        XCTAssertFalse(
            ConversationFooterAlertPolicy.shouldSurfaceManualVoiceAction(
                userRequestedVoiceAction: true,
                speechUnavailableOrErrored: false,
                neuralDownloadFailed: false,
                neuralDownloading: false
            )
        )

        // Direct actions prioritize changed keys > error > voice > permissions > notifications, capped at 2.
        let direct = ConversationFooterAlertPolicy.directActions(
            changedIdentities: true,
            sendError: "Network timeout",
            needsRetryLoad: false,
            needsManualVoiceAction: true,
            showNotificationPrompt: true,
            micPermissionDenied: true,
            cameraPermissionDenied: true
        )
        XCTAssertEqual(direct.map(\.kind), [.changedKeys, .sendError])
        XCTAssertTrue(direct.allSatisfy { !$0.shortLabel.contains("\n") && $0.shortLabel.count <= 12 })
        XCTAssertFalse(ConversationFooterAlertPolicy.usesCircleOnly(itemIndex: 0, totalCount: 2))
        XCTAssertTrue(ConversationFooterAlertPolicy.usesCircleOnly(itemIndex: 1, totalCount: 2))

        // Group pending bootstrap/SKDM sync resolves silently in the background (zero alert FABs).
        let pendingBootstrap = ConversationFooterAlertPolicy.groupActions(
            isUnbootstrapped: true,
            isBootstrapPending: true,
            hasGroupNotice: false,
            sendError: nil,
            needsManualVoiceAction: false,
            showNotificationPrompt: false,
            micPermissionDenied: false,
            cameraPermissionDenied: false
        )
        XCTAssertTrue(pendingBootstrap.isEmpty)

        // Only unbootstrapped groups no longer pending sync surface the compact "Keys" FAB.
        let needsManualResync = ConversationFooterAlertPolicy.groupActions(
            isUnbootstrapped: true,
            isBootstrapPending: false,
            hasGroupNotice: false,
            sendError: nil,
            needsManualVoiceAction: false,
            showNotificationPrompt: false,
            micPermissionDenied: false,
            cameraPermissionDenied: false
        )
        XCTAssertEqual(needsManualResync.map(\.kind), [.groupKeys])
        XCTAssertEqual(needsManualResync.first?.accessibilityIdentifier, "group-encryption-resync-fab")

        // Verify FAB dock renders >= 44pt when keyboard closed and 0x0 when keyboard open.
        let fabHost = UIHostingController(
            rootView: ConversationFloatingActionFABDock(
                items: direct,
                keyboardVisible: false,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                onAction: { _ in }
            )
        )
        let openSize = fabHost.sizeThatFits(in: CGSize(width: 240, height: 240))
        XCTAssertGreaterThanOrEqual(openSize.width, 44)
        XCTAssertGreaterThanOrEqual(openSize.height, 44)

        let hiddenHost = UIHostingController(
            rootView: ConversationFloatingActionFABDock(
                items: direct,
                keyboardVisible: true,
                composerFocused: false,
                voiceRecorderActive: false,
                activeCallDockOpen: false,
                onAction: { _ in }
            )
        )
        let hiddenSize = hiddenHost.sizeThatFits(in: CGSize(width: 240, height: 240))
        XCTAssertEqual(hiddenSize.height, 0, accuracy: 0.5)
    }

    func testChatFootersHaveZeroBulkyTextAlertWallsAndSilentDownloadHost() throws {
        let iosRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()

        let directComposer = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Chat/FriendConversationComposer.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(directComposer.contains("composerNoticeStack"))
        XCTAssertFalse(directComposer.contains("ReplyNotificationInvitation("))
        XCTAssertFalse(directComposer.contains("ui.autoplay.voiceNotice"))
        XCTAssertFalse(directComposer.contains("Review this friend’s changed encryption keys"))

        let groupComposer = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Groups/GroupConversationComposer.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(groupComposer.contains("if let error = ui.error"))

        let groupView = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Groups/GroupConversationView.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(groupView.contains("ReplyNotificationInvitation("))

        let groupCollab = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Groups/GroupConversationCollab.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(groupCollab.contains("Group encryption confirmation is still pending"))
        XCTAssertFalse(groupCollab.contains("Text(notice).font(.body)"))
        XCTAssertTrue(groupCollab.contains("LanguageSwitchDownloadHost("))

        let downloadHost = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Immersion/LanguageSwitchDownloadCoordinator.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(downloadHost.contains("Downloading \\(names)"))
        XCTAssertTrue(downloadHost.contains("LanguageSwitchStepTask("))

        let voiceHints = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Chat/VipiConversationComposer.swift"),
            encoding: .utf8
        )
        XCTAssertFalse(voiceHints.contains("Link(\"Open Settings\""))
    }

    // MARK: - 7. Strict System Status-Bar Clearance (#50)

    func testHorizonSafeAreaResolutionAndScreenClearanceAudit() throws {
        // Explicit SwiftUI safe area (including 0 in landscape/sheets) always wins over window fallback.
        XCTAssertEqual(
            ParticipantChatHorizonPolicy.resolveTopSafeAreaInset(viewTopInset: 59, windowTopInset: 20),
            59
        )
        XCTAssertEqual(
            ParticipantChatHorizonPolicy.resolveTopSafeAreaInset(viewTopInset: 0, windowTopInset: 59),
            0
        )
        XCTAssertEqual(
            ParticipantChatHorizonPolicy.resolveTopSafeAreaInset(viewTopInset: nil, windowTopInset: 47),
            47
        )
        XCTAssertEqual(
            ParticipantChatHorizonPolicy.resolveTopSafeAreaInset(viewTopInset: -10, windowTopInset: .nan),
            0
        )
        XCTAssertEqual(
            HomeHorizonHeaderPolicy.resolveTopSafeAreaInset(windowTopInset: 59, explicitTopInset: 0),
            0
        )

        let iosRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()

        // Chat headers measure live SwiftUI top safe area outside .ignoresSafeArea(edges: .top).
        for rel in ["Vipi/Chat/FriendConversationView.swift", "Vipi/Groups/GroupConversationView.swift"] {
            let src = try String(contentsOf: iosRoot.appendingPathComponent(rel), encoding: .utf8)
            XCTAssertTrue(src.contains("topSafeAreaInset: ui.topSafeAreaInset"), rel)
            XCTAssertTrue(src.contains("$0.safeAreaInsets.top"), rel)
        }

        let profileSrc = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Chat/VipiProfileShellView.swift"),
            encoding: .utf8
        )
        XCTAssertTrue(profileSrc.contains("topSafeAreaInset: contactTopSafeAreaInset"))
        XCTAssertTrue(profileSrc.contains("max(14, topSafeAreaInset + 8)"))

        // Non-Horizon screens may only apply .ignoresSafeArea to background fills, never foreground controls.
        for rel in [
            "Vipi/App/SpatialUndergroundFloorViews.swift",
            "Vipi/App/SpatialUndergroundPrivacyFloorView.swift",
            "Vipi/App/CustomSoundPickerSheet.swift",
            "Vipi/App/PlaceAndRitualsStudioSheet.swift",
            "Vipi/UI/ThemeAndWallpaperPickerView.swift",
            "Vipi/App/CharacterEtiquetteWizardView.swift",
            "Vipi/Horizon/MeFirstRunWizardView.swift"
        ] {
            let src = try String(contentsOf: iosRoot.appendingPathComponent(rel), encoding: .utf8)
            let matches = src.components(separatedBy: "\n").filter { $0.contains("ignoresSafeArea") }
            XCTAssertFalse(matches.isEmpty, rel)
            for line in matches {
                XCTAssertTrue(
                    line.contains(".background("),
                    "\(rel) applied ignoresSafeArea outside .background: \(line)"
                )
            }
        }

        // Verify contact profile shell hosts cleanly with explicit dismissal chrome.
        assertHostsCleanly(
            VipiProfileShellView(
                mode: .contact(
                    profile: VipiLivingProfileData(
                        id: UUID(),
                        displayName: "Maya",
                        username: "maya"
                    ),
                    actions: VipiProfileContactActions()
                ),
                onDismiss: {}
            ) {
                Circle().fill(VipiDesign.highlight)
            },
            size: CGSize(width: 390, height: 844)
        )
    }

    // MARK: - 8. P1 Dual-Tooltip Suppression, onForeignTap, Minimal Onboarding & Brand Runs

    func testAnchoredGestureTooltipSuppressedByDeepImmersionTrackerAndWiredInConversations() throws {
        let defaults = try makeIsolatedDefaults()
        let coach = GestureDiscoveryCoach(defaults: defaults)
        let reading = ChatReadingState(defaults: defaults)
        let tracker = DeepImmersionStuckTracker(lingerMs: 10_000, hesitantTapThreshold: 2)
        let t0: Int64 = 2_000_000
        tracker.syncObservation(eligible: true, nowMs: t0)

        func measuredTooltipHeight() -> CGFloat {
            let suppressed = tracker.suppressesCoachTooltip(
                deepModeActive: true,
                dismissed: false,
                blocked: false,
                isMessageRequest: false,
                hasVisibleForeignMessage: true
            )
            let host = UIHostingController(
                rootView: AnchoredGestureTooltip(
                    coach: coach,
                    reading: reading,
                    mode: .fullMessages,
                    nativeLanguageCode: "en",
                    composing: false,
                    voiceActive: false,
                    suppressedByHeaderTooltip: suppressed
                )
            )
            return host.sizeThatFits(in: CGSize(width: 360, height: 220)).height
        }

        // Initially visible when Deep Immersion tooltip is not showing.
        XCTAssertFalse(
            tracker.suppressesCoachTooltip(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasVisibleForeignMessage: true
            )
        )
        XCTAssertGreaterThan(measuredTooltipHeight(), 20)

        // Two hesitant taps trigger the header tooltip and suppress AnchoredGestureTooltip.
        tracker.recordForeignTap()
        XCTAssertGreaterThan(measuredTooltipHeight(), 20)
        tracker.recordForeignTap()
        XCTAssertTrue(
            tracker.suppressesCoachTooltip(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasVisibleForeignMessage: true
            )
        )
        XCTAssertEqual(measuredTooltipHeight(), 0, accuracy: 0.5)

        // Dismissing the header tooltip releases suppression.
        tracker.recordDismissed()
        XCTAssertFalse(
            tracker.suppressesCoachTooltip(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasVisibleForeignMessage: true
            )
        )
        XCTAssertGreaterThan(measuredTooltipHeight(), 20)

        // Linger threshold (advanceClock) also suppresses AnchoredGestureTooltip immediately.
        tracker.resetForSession()
        tracker.syncObservation(eligible: true, nowMs: t0)
        tracker.advanceClock(nowMs: t0 + 9_999)
        XCTAssertGreaterThan(measuredTooltipHeight(), 20)
        tracker.advanceClock(nowMs: t0 + 10_000)
        XCTAssertTrue(
            tracker.suppressesCoachTooltip(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasVisibleForeignMessage: true
            )
        )
        XCTAssertEqual(measuredTooltipHeight(), 0, accuracy: 0.5)

        // Reveal clears suppression from the stuck tracker.
        tracker.recordLongPressReveal()
        XCTAssertFalse(
            tracker.suppressesCoachTooltip(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasVisibleForeignMessage: true
            )
        )

        // Verify both conversation timelines wire suppressedByHeaderTooltip directly to deepStuckTracker.
        let iosRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        for rel in [
            "Vipi/Chat/FriendConversationTimeline.swift",
            "Vipi/Groups/GroupConversationView.swift"
        ] {
            let src = try String(contentsOf: iosRoot.appendingPathComponent(rel), encoding: .utf8)
            XCTAssertTrue(
                src.contains("suppressedByHeaderTooltip:")
                    && src.contains("ui.deepStuckTracker.suppressesCoachTooltip("),
                "\(rel) must wire suppressedByHeaderTooltip from ui.deepStuckTracker"
            )
        }
        let hostSrc = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/Chat/DeepImmersionTooltipCard.swift"),
            encoding: .utf8
        )
        XCTAssertTrue(hostSrc.contains("tracker.advanceClock(nowMs:"))
    }

    func testChatReadingStateForeignTapDrivesDeepImmersionStuckTracker() throws {
        let defaults = try makeIsolatedDefaults()
        let reading = ChatReadingState(defaults: defaults)
        let tracker = DeepImmersionStuckTracker(lingerMs: 10_000, hesitantTapThreshold: 2)
        let t0: Int64 = 3_000_000
        tracker.syncObservation(eligible: true, nowMs: t0)
        reading.onForeignTap = { [weak tracker] in tracker?.recordForeignTap() }

        let identity = ImmersionRequestIdentity(
            messageID: "msg-foreign-1",
            text: "Hola amigo",
            source: "en",
            target: "es",
            inputLanguage: "es",
            generation: UUID()
        )
        let audio = DisplayedPracticeAudio(
            face: nil,
            spans: [(text: "Hola amigo", language: "es")],
            incremental: false
        )
        var activations = 0
        reading.register(
            ChatReadingState.Row(
                identity: identity,
                frame: CGRect(x: 0, y: 0, width: 200, height: 60),
                activate: { _ in
                    activations += 1
                    return true
                },
                audio: audio,
                visibleTranslation: true
            )
        )

        // Auto-start playback does NOT count as a hesitant user tap.
        reading.activate(identity, start: true)
        XCTAssertEqual(activations, 1)
        XCTAssertFalse(
            tracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasImmersionModeAction: true,
                hasVisibleForeignMessage: true, nowMs: t0 + 500
            )
        )

        // First user tap does not trigger yet (threshold = 2).
        reading.activate(identity, start: false)
        XCTAssertEqual(activations, 2)
        XCTAssertFalse(
            tracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasImmersionModeAction: true,
                hasVisibleForeignMessage: true, nowMs: t0 + 600
            )
        )

        // Second user tap triggers the header tooltip immediately.
        reading.activate(identity, start: false)
        XCTAssertEqual(activations, 3)
        XCTAssertTrue(
            tracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasImmersionModeAction: true,
                hasVisibleForeignMessage: true, nowMs: t0 + 700
            )
        )

        // Word taps also feed onForeignTap -> DeepImmersionStuckTracker.
        let wordTracker = DeepImmersionStuckTracker(lingerMs: 10_000, hesitantTapThreshold: 2)
        wordTracker.syncObservation(eligible: true, nowMs: t0)
        reading.onForeignTap = { [weak wordTracker] in wordTracker?.recordForeignTap() }
        var localWordTaps = 0
        reading.activateWord(identity, audio: audio) { localWordTaps += 1 }
        XCTAssertEqual(localWordTaps, 1)
        XCTAssertFalse(
            wordTracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasImmersionModeAction: true,
                hasVisibleForeignMessage: true, nowMs: t0 + 800
            )
        )
        reading.activateWord(identity, audio: audio) { localWordTaps += 1 }
        XCTAssertEqual(localWordTaps, 2)
        XCTAssertTrue(
            wordTracker.shouldShow(
                deepModeActive: true, dismissed: false, blocked: false,
                isMessageRequest: false, hasImmersionModeAction: true,
                hasVisibleForeignMessage: true, nowMs: t0 + 900
            )
        )

        // Confirm both direct and group views bind state.chatReading.onForeignTap to deepStuckTracker.
        let iosRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        for rel in [
            "Vipi/Chat/FriendConversationView.swift",
            "Vipi/Groups/GroupConversationView.swift"
        ] {
            let src = try String(contentsOf: iosRoot.appendingPathComponent(rel), encoding: .utf8)
            XCTAssertTrue(src.contains("state.chatReading.onForeignTap ="))
            XCTAssertTrue(src.contains("deepStuckTracker.recordForeignTap()"))
        }
    }

    func testOnboardingDemoPageUsesMinimalPreviewWithoutPickersOrDownloads() throws {
        let defaults = try makeIsolatedDefaults()
        let appState = AppState(defaults: defaults)
        let auth = AuthenticationManager()
        let pair = TranslationPair(source: "en", target: "es")

        let minimalHost = UIHostingController(
            rootView: BundledImmersionPreview(pair: pair, mode: .fullMessages, minimalOnboarding: true)
        )
        let fullHost = UIHostingController(
            rootView: BundledImmersionPreview(pair: pair, mode: .fullMessages, minimalOnboarding: false)
        )
        let bounds = CGSize(width: 390, height: 700)
        let minimalHeight = minimalHost.sizeThatFits(in: bounds).height
        let fullHeight = fullHost.sizeThatFits(in: bounds).height
        XCTAssertLessThan(
            minimalHeight,
            fullHeight - 20,
            "minimalOnboarding: true must omit example header and gesture label stack"
        )

        let demoHost = UIHostingController(
            rootView: OnboardingView(initialPageIndex: 1)
                .environment(appState)
                .environment(auth)
        )
        let demoSize = demoHost.sizeThatFits(in: CGSize(width: 390, height: 844))
        XCTAssertGreaterThan(demoSize.width, 0)
        XCTAssertGreaterThan(demoSize.height, 0)

        let iosRoot = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let onboardingSrc = try String(
            contentsOf: iosRoot.appendingPathComponent("Vipi/App/OnboardingView.swift"),
            encoding: .utf8
        )
        let demoStart = try XCTUnwrap(onboardingSrc.range(of: "private var demoPage: some View"))
        let demoEnd = try XCTUnwrap(
            onboardingSrc.range(
                of: "private func ensureReplayState()",
                range: demoStart.upperBound..<onboardingSrc.endIndex
            )
        )
        let demoSlice = String(onboardingSrc[demoStart.lowerBound..<demoEnd.lowerBound])
        XCTAssertTrue(demoSlice.contains("minimalOnboarding: true"))
        XCTAssertFalse(demoSlice.contains("minimalOnboarding: false"))
        XCTAssertFalse(demoSlice.contains("Picker("))
        XCTAssertFalse(demoSlice.contains("LanguageDownloadView"))
    }

    func testVipiWordmarkAttributedRunsCoverAllUpgradedBrandStrings() {
        let baseFontSize: CGFloat = 17
        let expectedWordmarkFont = VipiWordmarkTypography.wordmarkFont(size: baseFontSize * 1.08)

        let cases: [(text: String, expectedMatches: [String])] = [
            ("Start using Vipi", ["Vipi"]),
            ("Delete Vipi account", ["Vipi"]),
            ("Use Vipi on this device", ["Vipi"]),
            (
                "Copy-only handle: recipients tap to copy your handle inside splits. Vipi never generates external links for Venmo.",
                ["Vipi"]
            ),
            ("Vipi validates your handle locally and never transmits raw payment URLs.", ["Vipi"]),
            ("Sign in to Vipi to share items.", ["Vipi"]),
            ("This file type can’t be shared to Vipi.", ["Vipi"]),
            ("Phone contacts stay on this device. Vipi saves your Vipi friends separately.", ["Vipi", "Vipi"]),
            ("Would you pay US$1 a month for Vipi?", ["Vipi"]),
            ("We’re exploring how to fund private chats. Vipi is free today.", ["Vipi"]),
            ("Encrypted end-to-end. Vipi’s servers can’t see what you’re learning.", ["Vipi"]),
            ("Send with Vipi", ["Vipi"])
        ]

        for (text, expectedMatches) in cases {
            let attributed = VipiWordmarkTypography.formatWithVipiWordmark(
                text,
                baseFontSize: baseFontSize,
                brandColor: nil
            )
            var brandSlices: [String] = []
            for run in attributed.runs {
                let slice = String(attributed[run.range].characters)
                if run.font == expectedWordmarkFont {
                    brandSlices.append(slice)
                } else {
                    XCTAssertNil(run.font, "Non-brand slice '\(slice)' in '\(text)' must not be font-overridden")
                }
            }
            XCTAssertEqual(brandSlices, expectedMatches, "Unexpected styled runs for: \(text)")
        }

        for nonBrand in [
            "vipi-us-ash", "mambovipi.app", "@vipi", "VipiTown", "vipi_wordmark", "vipi.app", "vipi/invite"
        ] {
            let attributed = VipiWordmarkTypography.formatWithVipiWordmark(nonBrand, baseFontSize: baseFontSize)
            XCTAssertTrue(attributed.runs.allSatisfy { $0.font == nil }, "Should not style: \(nonBrand)")
        }

        assertHostsCleanly(PrimaryButton(title: "Start using Vipi") {}, size: CGSize(width: 340, height: 64))
    }
}
