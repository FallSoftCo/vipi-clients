import Foundation
import SwiftUI
import UIKit
import VipiCore
import XCTest

@testable import Vipi

@MainActor
final class Pre113UxOverhaulTests: XCTestCase {
    private struct SeededRNG: RandomNumberGenerator {
        var state: UInt64
        mutating func next() -> UInt64 {
            state = state &* 6_364_136_223_846_793_005 &+ 1_442_695_040_888_963_407
            return state
        }
    }

    private func makeIsolatedDefaults() throws -> UserDefaults {
        let suiteName = "co.fallsoft.vipi.pre113.tests.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suiteName))
        addTeardownBlock {
            defaults.removePersistentDomain(forName: suiteName)
        }
        return defaults
    }

    private func makeIsolatedVault() -> (vault: MirrorLocalVault, root: URL) {
        let root = FileManager.default.temporaryDirectory
            .appendingPathComponent("pre113-mirror-\(UUID().uuidString.lowercased())", isDirectory: true)
        let vaultDir = root.appendingPathComponent("MirrorVaultV1", isDirectory: true)
        let exportDir = root.appendingPathComponent("MirrorGiftExports", isDirectory: true)
        let vault = MirrorLocalVault(vaultDirectory: vaultDir, giftExportDirectory: exportDir)
        addTeardownBlock {
            try? FileManager.default.removeItem(at: root)
        }
        return (vault, root)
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

    func testThreePageOnboardingStructureAndInviteWeaving() throws {
        XCTAssertEqual(OnboardingView.pageCount, 3)
        XCTAssertTrue(OnboardingView.shouldAdvanceOnAccountSheetSkip(pageRawValue: 0))
        XCTAssertFalse(OnboardingView.shouldAdvanceOnAccountSheetSkip(pageRawValue: 1))
        XCTAssertFalse(OnboardingView.shouldAdvanceOnAccountSheetSkip(pageRawValue: 2))

        let token = String(repeating: "c", count: 43)
        let friendInvite = InvitationContinuation(id: UUID(), token: token, kind: .friend, inviterName: "Maya Lin")
        XCTAssertEqual(
            OnboardingView.inviteGreetingMessage(pending: friendInvite, username: nil, inviterName: "Maya Lin"),
            String(localized: "Maya Lin invited you to chat privately on Vipi.")
        )
        XCTAssertEqual(
            OnboardingView.inviteGreetingMessage(pending: nil, username: "maya_l", inviterName: nil),
            String(localized: "@maya_l invited you to chat privately on Vipi.")
        )
        let groupInvite = InvitationContinuation(id: UUID(), token: token, kind: .group, inviterName: "Arjun")
        XCTAssertEqual(
            OnboardingView.inviteGreetingMessage(pending: groupInvite, username: nil, inviterName: "Arjun"),
            String(localized: "Arjun invited you to a group. Sign in to review it before joining.")
        )
        XCTAssertEqual(
            OnboardingView.inviteGreetingMessage(pending: nil, username: nil, inviterName: nil),
            String(localized: "Your invite is ready. Start chatting privately with end-to-end encryption.")
        )
        XCTAssertEqual(OnboardingView.invitePrimaryButtonTitle(inviterName: "Maya"), "Join to chat with Maya")

        let defaults = try makeIsolatedDefaults()
        let appState = AppState(defaults: defaults)
        let auth = AuthenticationManager()
        assertHostsCleanly(
            OnboardingView()
                .environment(appState)
                .environment(auth)
        )
    }

    func testInlineCollisionCardAndEmailStepRouting() async throws {
        XCTAssertTrue(OnboardingAccountSheet.shouldMoveToEmailOnCollision(currentStepRawValue: 0))
        XCTAssertFalse(OnboardingAccountSheet.shouldMoveToEmailOnCollision(currentStepRawValue: 1))
        XCTAssertTrue(OnboardingAccountSheet.shouldMoveToEmailOnCollision(currentStepRawValue: 2))

        // Failed recovery action MUST reset resolving so buttons re-enable for retry.
        let actionState = GuestClaimCollisionState()
        XCTAssertFalse(actionState.resolving)
        var attempts = 0
        let first = await actionState.perform {
            attempts += 1
            XCTAssertTrue(actionState.resolving)
            return false
        }
        XCTAssertFalse(first)
        XCTAssertFalse(actionState.resolving)
        let second = await actionState.perform {
            attempts += 1
            return true
        }
        XCTAssertTrue(second)
        XCTAssertFalse(actionState.resolving)
        XCTAssertEqual(attempts, 2)

        assertHostsCleanly(
            GuestClaimCollisionInlineCard(
                busy: false,
                onSignInExisting: { false },
                onUseAnotherEmail: { false }
            ),
            size: CGSize(width: 390, height: 320)
        )
    }

    func testAccountDeletionEraseLocalAndFreshStartWipeAllStep1To7KeysAndRitualFile() async throws {
        let std = UserDefaults.standard
        let account = UUID()
        let record = DeletionRecord(
            account: account,
            userID: "user-\(account.uuidString.lowercased())",
            secret: "test-secret",
            createdAt: Date()
        )
        let ritualStore = BroadcastsLocalStore(
            selfUserId: record.userID,
            selfDisplayName: "Test"
        )
        _ = ritualStore.toggleDiegeticRitual(windowKey: "2026-12-29:evening")
        let ritualFile = ritualStore.diegeticRitualFileURL()
        XCTAssertTrue(FileManager.default.fileExists(atPath: ritualFile.path))

        std.set(true, forKey: AppState.upgradeCharacterIntroSeenKey)
        std.set(true, forKey: AppState.developerInboxRowDismissedKey)
        std.set(true, forKey: AppState.profileSetupInboxRowDismissedKey)
        let prompt = NotificationPromptCoordinator.shared
        prompt.dismiss(.emptyInbox)
        prompt.dismiss(.populatedInbox)
        prompt.dismiss(.conversation)
        XCTAssertTrue(prompt.isInCooldown(.emptyInbox))
        XCTAssertTrue(prompt.isInCooldown(.populatedInbox))
        XCTAssertTrue(prompt.isInCooldown(.conversation))

        final class NoopReminderCenter: LocalReminderNotificationCenter, @unchecked Sendable {
            func authorizationStatus() async -> UNAuthorizationStatus { .notDetermined }
            func requestAlertAndSoundAuthorization() async throws -> Bool { false }
            func add(_ request: UNNotificationRequest) async throws {}
            func removePendingRequests(withIdentifiers identifiers: [String]) {}
            func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {}
            func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] { [] }
        }
        final class SpyPronunciationStore: PronunciationStorage {
            private(set) var resetCalled = false
            func clearTransientCache() {}
            func resetForAccountDeletion() { resetCalled = true }
        }
        let spyPronunciation = SpyPronunciationStore()
        try await AccountDeletion.eraseLocal(
            record,
            reminderCenter: NoopReminderCenter(),
            pronunciationStore: spyPronunciation
        )
        XCTAssertTrue(spyPronunciation.resetCalled)

        XCTAssertNil(std.object(forKey: AppState.upgradeCharacterIntroSeenKey))
        XCTAssertNil(std.object(forKey: AppState.developerInboxRowDismissedKey))
        XCTAssertNil(std.object(forKey: AppState.profileSetupInboxRowDismissedKey))
        XCTAssertNil(std.object(forKey: NotificationPromptCoordinator.Surface.emptyInbox.rawValue))
        XCTAssertNil(std.object(forKey: NotificationPromptCoordinator.Surface.populatedInbox.rawValue))
        XCTAssertNil(std.object(forKey: NotificationPromptCoordinator.Surface.conversation.rawValue))
        XCTAssertFalse(prompt.isInCooldown(.emptyInbox))
        XCTAssertFalse(prompt.isInCooldown(.populatedInbox))
        XCTAssertFalse(prompt.isInCooldown(.conversation))
        XCTAssertFalse(FileManager.default.fileExists(atPath: ritualFile.path))

        // AppState.resetForFreshStart() also resets hasSeenUpgradeCharacterIntro + prompt cooldowns.
        let isolated = try makeIsolatedDefaults()
        let appState = AppState(defaults: isolated)
        appState.hasSeenUpgradeCharacterIntro = true
        appState.developerInboxRowDismissed = true
        appState.profileSetupInboxRowDismissed = true
        isolated.set(Date().timeIntervalSince1970, forKey: NotificationPromptCoordinator.Surface.emptyInbox.rawValue)
        appState.resetForFreshStart()
        XCTAssertFalse(appState.hasSeenUpgradeCharacterIntro)
        XCTAssertFalse(appState.developerInboxRowDismissed)
        XCTAssertFalse(appState.profileSetupInboxRowDismissed)
        XCTAssertNil(isolated.object(forKey: NotificationPromptCoordinator.Surface.emptyInbox.rawValue))
    }

    func testRandomizedStarterCharacterDrawsFromFullRosterAndPersists() throws {
        let catalog = MirrorV3CatalogCodec.corePackV3
        XCTAssertGreaterThan(catalog.species.count, 10)

        var seenSpecies = Set<String>()
        for seed: UInt64 in 1...64 {
            var rng = SeededRNG(state: seed)
            let picked = MirrorLocalVault.randomStarterIdentity(catalog: catalog, using: &rng)
            XCTAssertNotNil(catalog.species[picked.speciesId])
            XCTAssertEqual(picked.revision, 1)
            XCTAssertEqual(picked.mode, .hybrid)
            seenSpecies.insert(picked.speciesId)
        }
        XCTAssertGreaterThan(seenSpecies.count, 8, "Starter character should randomize across the full roster.")

        let (vault, _) = makeIsolatedVault()
        XCTAssertNil(vault.state.activeIdentity)
        let persisted = vault.ensureActiveIdentity(catalog: catalog)
        XCTAssertEqual(vault.state.activeIdentity?.speciesId, persisted.speciesId)
        XCTAssertEqual(vault.loadOrDefaultIdentity().speciesId, persisted.speciesId)
        XCTAssertEqual(vault.currentOrRandomIdentity().speciesId, persisted.speciesId)

        let reloaded = MirrorLocalVault(
            vaultDirectory: vault.vaultDirectory,
            giftExportDirectory: vault.giftExportDirectory
        )
        XCTAssertEqual(reloaded.state.activeIdentity?.speciesId, persisted.speciesId)

        let erased = reloaded.erase(trigger: .accountDeletion)
        XCTAssertTrue(erased.remainingState.activeIdentity == nil)
        XCTAssertNil(reloaded.state.activeIdentity)
        XCTAssertFalse(FileManager.default.fileExists(atPath: vault.vaultDirectory.path))
    }

    func testCurrentOrRandomIdentityStaysStableAcrossReadsAndPersists() async throws {
        let (vault, _) = makeIsolatedVault()
        let first = vault.currentOrRandomIdentity()
        let second = vault.currentOrRandomIdentity()
        XCTAssertEqual(first.speciesId, second.speciesId)

        await Task.yield()
        try await Task.sleep(for: .milliseconds(50))
        XCTAssertEqual(vault.state.activeIdentity?.speciesId, first.speciesId)

        let reloaded = MirrorLocalVault(
            vaultDirectory: vault.vaultDirectory,
            giftExportDirectory: vault.giftExportDirectory
        )
        XCTAssertEqual(reloaded.state.activeIdentity?.speciesId, first.speciesId)
    }

    func testUpgradeCharacterIntroGatingPersistenceAndRendering() throws {
        XCTAssertTrue(
            AppState.shouldPresentUpgradeCharacterIntro(
                isAuthenticated: true,
                isGuest: false,
                profileReady: true,
                hasSeenIntro: false,
                didRunFreshOnboarding: false
            )
        )
        XCTAssertFalse(
            AppState.shouldPresentUpgradeCharacterIntro(
                isAuthenticated: false,
                isGuest: false,
                profileReady: true,
                hasSeenIntro: false,
                didRunFreshOnboarding: false
            )
        )
        XCTAssertFalse(
            AppState.shouldPresentUpgradeCharacterIntro(
                isAuthenticated: true,
                isGuest: true,
                profileReady: true,
                hasSeenIntro: false,
                didRunFreshOnboarding: false
            )
        )
        XCTAssertFalse(
            AppState.shouldPresentUpgradeCharacterIntro(
                isAuthenticated: true,
                isGuest: false,
                profileReady: false,
                hasSeenIntro: false,
                didRunFreshOnboarding: false
            )
        )
        XCTAssertFalse(
            AppState.shouldPresentUpgradeCharacterIntro(
                isAuthenticated: true,
                isGuest: false,
                profileReady: true,
                hasSeenIntro: true,
                didRunFreshOnboarding: false
            )
        )
        XCTAssertFalse(
            AppState.shouldPresentUpgradeCharacterIntro(
                isAuthenticated: true,
                isGuest: false,
                profileReady: true,
                hasSeenIntro: false,
                didRunFreshOnboarding: true
            )
        )

        let defaults = try makeIsolatedDefaults()
        let freshState = AppState(defaults: defaults)
        XCTAssertFalse(freshState.hasSeenUpgradeCharacterIntro)
        freshState.markUpgradeCharacterIntroSeen()
        XCTAssertTrue(defaults.bool(forKey: AppState.upgradeCharacterIntroSeenKey))

        let reloadedState = AppState(defaults: defaults)
        XCTAssertTrue(reloadedState.hasSeenUpgradeCharacterIntro)

        let defaults2 = try makeIsolatedDefaults()
        let onboardingState = AppState(defaults: defaults2)
        onboardingState.markFreshOnboardingVisited()
        XCTAssertTrue(onboardingState.didRunFreshOnboarding)
        XCTAssertTrue(onboardingState.hasSeenUpgradeCharacterIntro)

        let catalog = MirrorV3CatalogCodec.corePackV3
        var rng = SeededRNG(state: 42)
        let sampleIdentity = MirrorLocalVault.randomStarterIdentity(catalog: catalog, using: &rng)
        assertHostsCleanly(
            UpgradeCharacterIntroSheet(
                identity: sampleIdentity,
                catalog: catalog,
                onLooksGood: {},
                onCustomizeInMe: {}
            ),
            size: CGSize(width: 390, height: 480)
        )
    }

    func testOmnibarRemovesCapabilityAtlasDrawerAndRoutesAtlasInputSafely() {
        let engine = MeBotEngine(knownLanguage: "en", targetLanguage: "es", initialContacts: [])
        let model = UniversalOmnibarModel(meEngineProvider: { engine })

        model.updateQuery("[atlas]")
        XCTAssertEqual(model.routeDecision.kind, .searchPeopleAndMessages)

        model.updateQuery("hello")
        XCTAssertEqual(model.query, "hello")
        model.clearQuery()
        XCTAssertEqual(model.query, "")

        assertHostsCleanly(
            UniversalOmnibarAndAtlasView(model: model),
            size: CGSize(width: 375, height: 88)
        )
        assertHostsCleanly(
            UniversalOmnibarAndAtlasView(model: model),
            size: CGSize(width: 390, height: 88)
        )
    }

    func testInboxPromptRowsCopyDeveloperFirstAndVisibilityMatrix() throws {
        // Developer-first copy: never lead with @rjuniyer or old AI-ism wording.
        XCTAssertEqual(HomeInboxPromptPolicy.developerTitle, String(localized: "The developer"))
        XCTAssertFalse(HomeInboxPromptPolicy.developerTitle.hasPrefix("@"))
        XCTAssertFalse(HomeInboxPromptPolicy.developerTitle.localizedCaseInsensitiveContains("rjuniyer"))
        XCTAssertFalse(HomeInboxPromptPolicy.developerSubtitle.localizedCaseInsensitiveContains("rjuniyer"))

        // Find a friend shows only when signed-in, ready, non-guest, no friend chats, main All view.
        XCTAssertTrue(
            HomeInboxPromptPolicy.shouldShowFindFriendRow(
                isReady: true, hasProfile: true, isGuestAccount: false,
                hasFriendChats: false, searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowFindFriendRow(
                isReady: true, hasProfile: true, isGuestAccount: false,
                hasFriendChats: true, searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowFindFriendRow(
                isReady: true, hasProfile: true, isGuestAccount: true,
                hasFriendChats: false, searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowFindFriendRow(
                isReady: true, hasProfile: true, isGuestAccount: false,
                hasFriendChats: false, searching: true, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowFindFriendRow(
                isReady: true, hasProfile: true, isGuestAccount: false,
                hasFriendChats: false, searching: false, selectionMode: false, isAllFilter: false)
        )

        // Developer row hides when dismissed, post-claim prompt active, or policy hides it.
        XCTAssertTrue(
            HomeInboxPromptPolicy.shouldShowDeveloperRow(
                canShowDeveloperPolicy: true, isDismissed: false, showingPostClaimPrompt: false,
                isReady: true, hasProfile: true, isGuestAccount: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowDeveloperRow(
                canShowDeveloperPolicy: true, isDismissed: true, showingPostClaimPrompt: false,
                isReady: true, hasProfile: true, isGuestAccount: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowDeveloperRow(
                canShowDeveloperPolicy: true, isDismissed: false, showingPostClaimPrompt: true,
                isReady: true, hasProfile: true, isGuestAccount: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowDeveloperRow(
                canShowDeveloperPolicy: false, isDismissed: false, showingPostClaimPrompt: false,
                isReady: true, hasProfile: true, isGuestAccount: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )

        // Profile setup row shows for uncustomized starter (rev 1, no parts/tints/wizard/avatar) and auto-clears.
        let uncustomized = MirrorIdentityDescriptor(
            version: MirrorPolicy.schemaVersion, revision: 1, mode: .hybrid, speciesId: "red_fox"
        )
        let savedRev = MirrorIdentityDescriptor(
            version: MirrorPolicy.schemaVersion, revision: 2, mode: .hybrid, speciesId: "moon_bear"
        )
        let tinted = MirrorIdentityDescriptor(
            version: MirrorPolicy.schemaVersion, revision: 1, mode: .hybrid,
            speciesId: "red_fox", tints: ["primary": "#AA4422"]
        )
        XCTAssertTrue(
            HomeInboxPromptPolicy.shouldShowProfileSetupRow(
                isReady: true, hasProfile: true, isGuestAccount: false, isDismissed: false,
                activeIdentity: uncustomized, hasCompletedMeWizard: false, hasProfileAvatar: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowProfileSetupRow(
                isReady: true, hasProfile: true, isGuestAccount: false, isDismissed: true,
                activeIdentity: uncustomized, hasCompletedMeWizard: false, hasProfileAvatar: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowProfileSetupRow(
                isReady: true, hasProfile: true, isGuestAccount: false, isDismissed: false,
                activeIdentity: savedRev, hasCompletedMeWizard: false, hasProfileAvatar: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowProfileSetupRow(
                isReady: true, hasProfile: true, isGuestAccount: false, isDismissed: false,
                activeIdentity: tinted, hasCompletedMeWizard: false, hasProfileAvatar: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowProfileSetupRow(
                isReady: true, hasProfile: true, isGuestAccount: false, isDismissed: false,
                activeIdentity: uncustomized, hasCompletedMeWizard: true, hasProfileAvatar: false,
                searching: false, selectionMode: false, isAllFilter: true)
        )
        XCTAssertFalse(
            HomeInboxPromptPolicy.shouldShowProfileSetupRow(
                isReady: true, hasProfile: true, isGuestAccount: false, isDismissed: false,
                activeIdentity: uncustomized, hasCompletedMeWizard: false, hasProfileAvatar: true,
                searching: false, selectionMode: false, isAllFilter: true)
        )
    }

    func testInboxRowDismissalsPersistAndResetOnSignOutOrFreshStart() throws {
        let defaults = try makeIsolatedDefaults()
        let state = AppState(defaults: defaults)
        XCTAssertFalse(state.developerInboxRowDismissed)
        XCTAssertFalse(state.profileSetupInboxRowDismissed)

        state.developerInboxRowDismissed = true
        state.profileSetupInboxRowDismissed = true

        let reloaded = AppState(defaults: defaults)
        XCTAssertTrue(reloaded.developerInboxRowDismissed)
        XCTAssertTrue(reloaded.profileSetupInboxRowDismissed)

        // Switching accounts resets dismissals so the new account gets its own rows.
        reloaded.handleAuthSessionTransition(
            previous: "user-a", value: "user-b", pendingProtectedDataReload: false)
        XCTAssertFalse(reloaded.developerInboxRowDismissed)
        XCTAssertFalse(reloaded.profileSetupInboxRowDismissed)

        // Fresh start also resets dismissals.
        reloaded.developerInboxRowDismissed = true
        reloaded.profileSetupInboxRowDismissed = true
        reloaded.resetForFreshStart()
        XCTAssertFalse(reloaded.developerInboxRowDismissed)
        XCTAssertFalse(reloaded.profileSetupInboxRowDismissed)
    }

    func testUnifiedInboxRowsAndNotificationAutoClearHostCleanly() throws {
        let defaults = try makeIsolatedDefaults()
        let coordinator = NotificationPromptCoordinator(defaults: defaults, now: { Date(timeIntervalSince1970: 5_000) })

        XCTAssertTrue(
            coordinator.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined)
        )
        XCTAssertFalse(
            coordinator.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .authorized)
        )
        coordinator.dismiss(.emptyInbox)
        XCTAssertFalse(
            coordinator.shouldShowEmptyInbox(
                signedInReady: true, isEmpty: true, checked: true, enabled: true, authorization: .notDetermined)
        )

        for width: CGFloat in [375, 390] {
            assertHostsCleanly(
                HomeInboxPromptRowsView(
                    showFindFriend: true,
                    showDeveloper: true,
                    showProfileSetup: true,
                    showNotifications: true,
                    onFindFriend: {},
                    onStartDeveloperChat: {},
                    onDismissDeveloper: {},
                    onOpenProfileSetup: {},
                    onDismissProfileSetup: {}
                ),
                size: CGSize(width: width, height: 420)
            )
            assertHostsCleanly(
                NotificationInboxRow(coordinator: coordinator, surface: .populatedInbox),
                size: CGSize(width: width, height: 96)
            )
        }
    }
}
