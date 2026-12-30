import Foundation
import Observation
import SwiftUI
import VipiCore

enum OnboardingStep: String { case welcome, language, tutorial, account }

enum AppAppearance: String, CaseIterable, Identifiable {
    case system, light, dark
    var id: String { rawValue }
    var title: String {
        switch self {
        case .system: return String(localized: "System")
        case .light: return String(localized: "Light")
        case .dark: return String(localized: "Dark")
        }
    }
    var scheme: ColorScheme? { self == .system ? nil : (self == .dark ? .dark : .light) }
}

@MainActor @Observable final class AppState {
    var onboarding: OnboardingStep { didSet { defaults.set(onboarding.rawValue, forKey: "onboardingStep") } }
    var knownLanguage: String { didSet { defaults.set(knownLanguage, forKey: "knownLanguage") } }
    var targetLanguage: String { didSet { defaults.set(targetLanguage, forKey: "targetLanguage") } }
    var immersionMode: ImmersionMode { didSet { defaults.set(immersionMode.rawValue, forKey: "immersionMode") } }
    var appearance: AppAppearance { didSet { defaults.set(appearance.rawValue, forKey: "appearance") } }
    static var supportsOfflineVoiceCaptionsOS: Bool {
        if #available(iOS 26.0, *) { return true }
        return false
    }

    var animateConversationBackground: Bool {
        didSet { defaults.set(animateConversationBackground, forKey: "animateConversationBackground") }
    }
    var allowCellularDownloads: Bool {
        didSet { defaults.set(allowCellularDownloads, forKey: CellularDownloadPreference.defaultsKey) }
    }
    /// Default ON on iOS 26+ (zero mic-fallback hazard, zero Siri/TCC prompt); strictly OFF on older OSes.
    var voiceNoteCaptionsEnabled: Bool {
        didSet {
            defaults.set(voiceNoteCaptionsEnabled, forKey: "voiceNoteCaptionsEnabled")
            if defaults === UserDefaults.standard {
                NotificationAccess.setVoiceNoteCaptionsAllowed(voiceNoteCaptionsEnabled)
            }
        }
    }
    let chatReading: ChatReadingState
    let gestureCoach: GestureDiscoveryCoach
    let translationServices: MessageTranslationServices
    let onboardingLanguagePreparation: LanguagePreparation
    var onboardingDownloadPair: TranslationPair?
    var pendingDeveloperChat = false
    var pendingShare: StagedShareManifest?
    let shareCoordinator = ShareHostCoordinator()
    let spatialShell: SpatialShellCoordinator
    let myPhoneAi: MyPhoneAiStore
    var isAuthenticated = false
    /// A person may leave the wizard before creating an account. The inbox is
    /// then usable as a read-only account prompt, matching the signed-out app
    /// surface without pretending it has local friend chats.
    var guestMode: Bool {
        didSet { defaults.set(guestMode, forKey: "guestMode") }
    }
    var invitationUsername: String? {
        didSet { defaults.set(invitationUsername, forKey: "invitationUsername") }
    }
    static let upgradeCharacterIntroSeenKey = "hasSeenUpgradeCharacterIntro"
    var hasSeenUpgradeCharacterIntro: Bool {
        didSet { defaults.set(hasSeenUpgradeCharacterIntro, forKey: Self.upgradeCharacterIntroSeenKey) }
    }
    static let developerInboxRowDismissedKey = "developerInboxRowDismissed"
    var developerInboxRowDismissed: Bool {
        didSet { defaults.set(developerInboxRowDismissed, forKey: Self.developerInboxRowDismissedKey) }
    }
    static let profileSetupInboxRowDismissedKey = "profileSetupInboxRowDismissed"
    var profileSetupInboxRowDismissed: Bool {
        didSet { defaults.set(profileSetupInboxRowDismissed, forKey: Self.profileSetupInboxRowDismissedKey) }
    }
    var didRunFreshOnboarding = false
    var pendingNotificationPreviews: Bool? {
        didSet {
            if let value = pendingNotificationPreviews {
                defaults.set(value, forKey: "pendingNotificationPreviews")
            } else {
                defaults.removeObject(forKey: "pendingNotificationPreviews")
            }
        }
    }
    let invitations = InvitationInbox()
    private let defaults: UserDefaults

    @discardableResult func acceptInvitation(_ url: URL, owner: String? = nil) -> Bool {
        let inviter = InvitationContinuation.inviterName(in: url)
        if let groupToken = InvitationContinuation.groupToken(in: url) {
            do {
                try invitations.receive(groupToken, owner: owner, kind: .group, inviterName: inviter)
                invitationUsername = nil
            } catch {
                invitations.notice = String(localized: "Couldn’t save this invitation. Reopen the original link.")
            }
            return true
        }
        if let token = InvitationContinuation.token(in: url) {
            do {
                try invitations.receive(token, owner: owner, kind: .friend, inviterName: inviter)
                invitationUsername = nil
            } catch {
                invitations.notice = String(localized: "Couldn’t save this invitation. Reopen the original link.")
            }
            return true
        }
        if let name = FriendInvitationLink.username(in: url) {
            invitations.cancel()
            invitationUsername = name
            return true
        }
        if InvitationContinuation.isInviteEndpoint(url) {
            invitations.notice = String(
                localized: "That invitation link looks incomplete. Ask your friend to share it again.")
            return true
        }
        return false
    }

    func selectKnownLanguage(_ value: String) {
        guard VipiLanguage.initial.contains(where: { $0.id == value }) else { return }
        // Adjust the target in the same action, before publishing the new
        // source. A delayed view onChange exposes an invalid equal pair.
        if value == targetLanguage { targetLanguage = value == "es" ? "en" : "es" }
        knownLanguage = value
    }

    func continueWithoutAccount() {
        pendingDeveloperChat = false
        guestMode = true
        onboarding = .account
        ShareRosterExporter.syncFromSession(
            chat: nil,
            groups: nil,
            isAuthenticated: isAuthenticated,
            isGuest: true
        )
    }

    func handleAuthSessionTransition(
        previous: String?,
        value: String?,
        pendingProtectedDataReload: Bool,
        isInPlaceGuestClaim: Bool = false
    ) {
        let accountSignedOut = previous != nil && value == nil && !pendingProtectedDataReload
        let accountSwitched = previous != nil && value != nil && previous != value
        if isInPlaceGuestClaim {
            invitationUsername = nil
            pendingDeveloperChat = false
            invitations.cancel()
        } else if accountSignedOut || accountSwitched {
            invitationUsername = nil
            pendingNotificationPreviews = nil
            pendingDeveloperChat = false
            developerInboxRowDismissed = false
            profileSetupInboxRowDismissed = false
            invitations.cancel()
        } else if let current = invitations.pending, let owner = current.owner, owner != value,
            previous != nil || value != nil
        {
            invitations.cancel()
        }
        if let value, !isInPlaceGuestClaim { _ = try? invitations.bind(to: value) }
        isAuthenticated = value != nil
    }

    static func shouldPresentUpgradeCharacterIntro(
        isAuthenticated: Bool,
        isGuest: Bool,
        profileReady: Bool,
        hasSeenIntro: Bool,
        didRunFreshOnboarding: Bool
    ) -> Bool {
        isAuthenticated && !isGuest && profileReady && !hasSeenIntro && !didRunFreshOnboarding
    }

    func markFreshOnboardingVisited() {
        didRunFreshOnboarding = true
        if !hasSeenUpgradeCharacterIntro {
            hasSeenUpgradeCharacterIntro = true
        }
    }

    func markUpgradeCharacterIntroSeen() {
        if !hasSeenUpgradeCharacterIntro {
            hasSeenUpgradeCharacterIntro = true
        }
    }

    func resetForFreshStart() {
        isAuthenticated = false
        guestMode = false
        didRunFreshOnboarding = false
        immersionMode = .fullMessages
        onboarding = .welcome
        invitationUsername = nil
        pendingNotificationPreviews = nil
        onboardingDownloadPair = nil
        pendingDeveloperChat = false
        hasSeenUpgradeCharacterIntro = false
        developerInboxRowDismissed = false
        profileSetupInboxRowDismissed = false
        NotificationPromptCoordinator.clearPersistedState(defaults: defaults)
        if defaults === UserDefaults.standard {
            NotificationPromptCoordinator.shared.reset()
        }
        pendingShare = nil
        shareCoordinator.reset()
        ShareRosterExporter.resetSyncCache()
        invitations.cancel()
        ShareInboxStore.wipeAll()
        ShareInboxStore.sweepDocumentsInbox()
        ShareDirectDonations.deleteAllDonations()
        spatialShell.resetForSignOutOrErasure(defaults: defaults)
        DeepImmersionTooltipStore.reset(defaults: defaults)
        gestureCoach.reset()
        ImmersionQuotaCoordinator.wipeAllActiveForErasure(trigger: .signOut)
        Task { await GrammarEngine.shared.closeAll() }
    }

    func drainNextPendingShare(
        deletionActive: Bool,
        isSignedIn: Bool? = nil,
        isGuest: Bool? = nil,
        containerURL: URL? = ShareInboxStore.defaultContainerURL()
    ) {
        guard !deletionActive else {
            pendingShare = nil
            ShareInboxStore.wipeAll(containerURL: containerURL)
            ShareInboxStore.sweepDocumentsInbox()
            return
        }
        ShareInboxStore.sweepExpiredShares(containerURL: containerURL)
        guard pendingShare == nil, !shareCoordinator.hasActivePresentation else { return }
        guard let next = ShareInboxStore.loadPendingShares(containerURL: containerURL).first else { return }
        presentOrExecuteCommittedShare(
            next,
            isSignedIn: isSignedIn ?? (isAuthenticated || guestMode),
            isGuest: isGuest ?? (guestMode && !isAuthenticated),
            containerURL: containerURL
        )
    }

    @discardableResult
    func acceptIncomingShareURL(
        _ url: URL,
        deletionActive: Bool,
        isSignedIn: Bool? = nil,
        isGuest: Bool? = nil,
        containerURL: URL? = ShareInboxStore.defaultContainerURL()
    ) -> Bool {
        guard let shareID = ShareInboxStore.parseIncomingShareID(from: url) else { return false }
        if deletionActive {
            ShareInboxStore.deleteShare(id: shareID, containerURL: containerURL)
            return true
        }
        ShareInboxStore.sweepExpiredShares(containerURL: containerURL)
        if pendingShare?.id == shareID || shareCoordinator.isHandlingShare(shareID) {
            return true
        }
        guard let manifest = ShareInboxStore.loadShare(id: shareID, containerURL: containerURL) else {
            return true
        }
        presentOrExecuteCommittedShare(
            manifest,
            isSignedIn: isSignedIn ?? (isAuthenticated || guestMode),
            isGuest: isGuest ?? (guestMode && !isAuthenticated),
            containerURL: containerURL
        )
        return true
    }

    /// Handles `CFBundleDocumentTypes` `"Open in Vipi"` `file://` URLs by validating & copying
    /// through `ShareExtensionStager.stageLocalFileURL` and unconditionally deleting the system
    /// `Documents/Inbox/` copy inside `defer`.
    @discardableResult
    func handleIncomingFileURL(
        _ url: URL,
        deletionActive: Bool,
        isSignedIn: Bool,
        isGuest: Bool,
        containerURL: URL? = ShareInboxStore.defaultContainerURL(),
        documentsDirectory: URL? = ShareInboxStore.defaultDocumentsDirectory()
    ) async -> Bool {
        guard url.isFileURL else { return false }
        defer {
            if ShareInboxStore.isInsideDocumentsInbox(url, documentsDirectory: documentsDirectory) {
                try? FileManager.default.removeItem(at: url)
            }
        }
        guard !deletionActive else { return true }
        let snapshot = ShareTargetsSnapshot(
            isSignedIn: isSignedIn,
            isGuest: isGuest,
            updatedAtMs: Int64(Date().timeIntervalSince1970 * 1000),
            targets: ShareInboxStore.loadTrustedTargets(containerURL: containerURL)
        )
        do {
            let outcome = try await ShareExtensionStager.stageLocalFileURL(
                url,
                snapshot: snapshot,
                containerURL: containerURL
            )
            switch outcome {
            case .staged(let manifest):
                presentOrExecuteCommittedShare(
                    manifest,
                    isSignedIn: isSignedIn,
                    isGuest: isGuest,
                    containerURL: containerURL
                )
            case .rejected(let reason):
                shareCoordinator.presentRejectionNotice(for: reason)
            }
        } catch {
            shareCoordinator.presentRejectionNotice(for: "unsupported")
        }
        return true
    }

    private func presentOrExecuteCommittedShare(
        _ manifest: StagedShareManifest,
        isSignedIn: Bool,
        isGuest: Bool,
        containerURL: URL?
    ) {
        if let rawTargetID = manifest.selectedTargetID?.trimmingCharacters(in: .whitespacesAndNewlines),
            !rawTargetID.isEmpty,
            let resolvedTarget = Self.resolveCommittedTarget(id: rawTargetID, containerURL: containerURL)
        {
            pendingShare = nil
            shareCoordinator.execute(
                manifest: manifest,
                target: resolvedTarget,
                destination: manifest.destination,
                etiquette: manifest.etiquette,
                isSignedIn: isSignedIn,
                isGuest: isGuest
            )
            return
        }
        pendingShare = manifest
    }

    private static func resolveCommittedTarget(id: String, containerURL: URL?) -> ShareTargetEntry? {
        if id.caseInsensitiveCompare("me") == .orderedSame {
            return ShareTargetEntry(
                id: "me",
                displayName: PersonalFloorLabel.resolve(displayName: nil),
                handle: nil,
                isGroup: false,
                isMe: true
            )
        }
        let trusted = ShareInboxStore.loadTrustedTargets(containerURL: containerURL)
        return trusted.first { $0.id.caseInsensitiveCompare(id) == .orderedSame }
    }

    init(
        defaults: UserDefaults = .standard,
        translationServices: MessageTranslationServices? = nil,
        myPhoneAi: MyPhoneAiStore? = nil
    ) {
        let services = translationServices ?? MessageTranslationServices()
        self.translationServices = services
        self.myPhoneAi = myPhoneAi ?? MyPhoneAiStore(mediaAnalyzer: MyPhoneAiAppAnalyzerFactory.make())
        onboardingLanguagePreparation = services.makePreparation()
        chatReading = ChatReadingState(defaults: defaults)
        gestureCoach = GestureDiscoveryCoach(defaults: defaults)
        gestureCoach.bind(to: chatReading)
        self.defaults = defaults
        invitationUsername = defaults.string(forKey: "invitationUsername").flatMap {
            URL(string: "https://api.mambovipi.app/invite/" + $0).flatMap(FriendInvitationLink.username)
        }
        guestMode = defaults.bool(forKey: "guestMode")
        hasSeenUpgradeCharacterIntro = defaults.bool(forKey: Self.upgradeCharacterIntroSeenKey)
        developerInboxRowDismissed = defaults.bool(forKey: Self.developerInboxRowDismissedKey)
        profileSetupInboxRowDismissed = defaults.bool(forKey: Self.profileSetupInboxRowDismissedKey)
        pendingNotificationPreviews = defaults.object(forKey: "pendingNotificationPreviews") as? Bool
        onboarding = OnboardingStep(rawValue: defaults.string(forKey: "onboardingStep") ?? "") ?? .welcome
        let initialKnown = defaults.string(forKey: "knownLanguage") ?? "en"
        let initialTarget = defaults.string(forKey: "targetLanguage") ?? "es"
        knownLanguage = initialKnown
        targetLanguage = initialTarget
        spatialShell = SpatialShellCoordinator.makeDefault(
            defaults: defaults,
            knownLanguage: initialKnown,
            targetLanguage: initialTarget
        )
        immersionMode = ImmersionMode(rawValue: defaults.string(forKey: "immersionMode") ?? "") ?? .fullMessages
        animateConversationBackground =
            defaults.object(forKey: "animateConversationBackground") == nil
            ? true : defaults.bool(forKey: "animateConversationBackground")
        allowCellularDownloads = CellularDownloadPreference.isAllowed(defaults: defaults)
        voiceNoteCaptionsEnabled =
            Self.supportsOfflineVoiceCaptionsOS
            && (defaults.object(forKey: "voiceNoteCaptionsEnabled") == nil
                ? true : defaults.bool(forKey: "voiceNoteCaptionsEnabled"))
        appearance = AppAppearance(rawValue: defaults.string(forKey: "appearance") ?? "") ?? .system
        #if DEBUG
        let args = ProcessInfo.processInfo.arguments
        if args.contains("-vipi-welcome") {
            onboarding = .welcome
            guestMode = false
            invitationUsername = nil
        }
        if args.contains("-vipi-timeline-qa") || args.contains("-vipi-surfaces-qa") {
            invitationUsername = nil
            if !args.contains("-vipi-source") { knownLanguage = "en" }
            if !args.contains("-vipi-target") { targetLanguage = "es" }
            if !args.contains("-immersionMode") {
                immersionMode = .fullMessages
            }
        }
        if args.contains("-vipi-language") { onboarding = .language }
        if let index = args.firstIndex(of: "-vipi-source"), args.indices.contains(index + 1),
            VipiLanguage.initial.contains(where: { $0.id == args[index + 1] })
        {
            knownLanguage = args[index + 1]
        }
        if let index = args.firstIndex(of: "-vipi-target"), args.indices.contains(index + 1),
            VipiLanguage.initial.contains(where: { $0.id == args[index + 1] }), args[index + 1] != knownLanguage
        {
            targetLanguage = args[index + 1]
        }
        if args.contains("-vipi-preview-home") { isAuthenticated = true }
        if args.contains("-vipi-appearance-light") { appearance = .light }
        if args.contains("-vipi-appearance-dark") { appearance = .dark }

        #endif
    }
}
