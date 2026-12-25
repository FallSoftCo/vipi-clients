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
        didSet { defaults.set(voiceNoteCaptionsEnabled, forKey: "voiceNoteCaptionsEnabled") }
    }
    let chatReading: ChatReadingState
    let translationServices: MessageTranslationServices
    let onboardingLanguagePreparation: LanguagePreparation
    var onboardingDownloadPair: TranslationPair?
    var pendingDeveloperChat = false
    var pendingShare: StagedShareManifest?
    let shareCoordinator = ShareHostCoordinator()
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
        if let groupToken = InvitationContinuation.groupToken(in: url) {
            do {
                try invitations.receive(groupToken, owner: owner, kind: .group)
                invitationUsername = nil
            } catch {
                invitations.notice = String(localized: "Couldn’t save this invitation. Reopen the original link.")
            }
            return true
        }
        if let token = InvitationContinuation.token(in: url) {
            do {
                try invitations.receive(token, owner: owner, kind: .friend)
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
            invitations.cancel()
        } else if let current = invitations.pending, let owner = current.owner, owner != value,
            previous != nil || value != nil
        {
            invitations.cancel()
        }
        if let value, !isInPlaceGuestClaim { _ = try? invitations.bind(to: value) }
        isAuthenticated = value != nil
    }

    func resetForFreshStart() {
        isAuthenticated = false
        guestMode = false
        onboarding = .welcome
        invitationUsername = nil
        pendingNotificationPreviews = nil
        onboardingDownloadPair = nil
        pendingDeveloperChat = false
        pendingShare = nil
        shareCoordinator.reset()
        ShareRosterExporter.resetSyncCache()
        invitations.cancel()
        ShareInboxStore.wipeAll()
        ShareDirectDonations.deleteAllDonations()
    }

    func drainNextPendingShare(deletionActive: Bool) {
        guard !deletionActive else {
            pendingShare = nil
            ShareInboxStore.wipeAll()
            return
        }
        ShareInboxStore.sweepExpiredShares()
        if pendingShare == nil {
            pendingShare = ShareInboxStore.loadPendingShares().first
        }
    }

    @discardableResult func acceptIncomingShareURL(_ url: URL, deletionActive: Bool) -> Bool {
        guard let shareID = ShareInboxStore.parseIncomingShareID(from: url) else { return false }
        if deletionActive {
            ShareInboxStore.deleteShare(id: shareID)
            return true
        }
        ShareInboxStore.sweepExpiredShares()
        pendingShare = ShareInboxStore.loadShare(id: shareID)
        return true
    }

    init(defaults: UserDefaults = .standard, translationServices: MessageTranslationServices? = nil) {
        let services = translationServices ?? MessageTranslationServices()
        self.translationServices = services
        onboardingLanguagePreparation = services.makePreparation()
        chatReading = ChatReadingState(defaults: defaults)
        self.defaults = defaults
        invitationUsername = defaults.string(forKey: "invitationUsername").flatMap {
            URL(string: "https://api.mambovipi.app/invite/" + $0).flatMap(FriendInvitationLink.username)
        }
        guestMode = defaults.bool(forKey: "guestMode")
        pendingNotificationPreviews = defaults.object(forKey: "pendingNotificationPreviews") as? Bool
        onboarding = OnboardingStep(rawValue: defaults.string(forKey: "onboardingStep") ?? "") ?? .welcome
        knownLanguage = defaults.string(forKey: "knownLanguage") ?? "en"
        targetLanguage = defaults.string(forKey: "targetLanguage") ?? "es"
        immersionMode = ImmersionMode(rawValue: defaults.string(forKey: "immersionMode") ?? "") ?? .incremental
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
                immersionMode = .incremental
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
