#if DEBUG
import CryptoKit
import Foundation
import UIKit
import VipiCore

/// Ownership: DebugQualification root harness supplying owned local service/auth
/// boundaries to the real `VipiApp` root without injecting UI/session state.
/// Threading: `@MainActor`-isolated; persists ledger atomically in Application Support.
/// Security: Strictly gated on `co.fallsoft.vipi.uxqa` bundle ID and symlink-free
/// owned directories; refuses to overwrite unknown sessions or keys; absent from Release.
@MainActor final class FirstMonthRootQualification: ChatTransport {
    private(set) static var current: FirstMonthRootQualification?
    struct Ledger: Codable {
        let account: UUID, peer: UUID, user: String
        var starts = 0, launches = 0, exchanges = 0, profiles = 0, registrations = 0
        var decrypted = 0, expiredPosts = 0, unexpected = 0
        var controlledTranslations: [String] = []
        var controlledTranslationFailures = 0
        var cueCaptured: Bool?
        var cuePriorSeen: Bool?
        var invitationCaptured: Bool?
        var priorInvitation: String?
        var immersionCaptured: Bool?
        var priorImmersionMode: String?
        var groupRequests: Int?
        var friendUsernameLookups: Int?
        var typingUpdates: [Bool]?
        var visibleReadRequests: Int?
        var polishBacklogSeeded: Bool?
        var pendingHash: String?, verifierHash: String?, callback: String?
        var createdUsername: String?, createdDisplayName: String?
        var device: DeviceCredential?
        var acceptedIDs = Set<String>(), expiredIDs = Set<String>(), receipts = Set<String>()
        var inbox: [Data] = []
    }
    struct PairCall {
        let id: UUID
        let source: String
        let target: String
        let textSHA256: String
        var returned = false
    }
    static var directory: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("FirstMonthRootQualification", isDirectory: true)
    }
    static var file: URL { directory.appendingPathComponent("owner.json") }
    var ledger: Ledger
    let peerVault: MessageVault
    let peerCore: MessagingCore
    let publication: KeyPublication
    var chats: [ChatSession] = []
    var createdGroups: [String: [String: Any]] = [:]
    var pairCalls: [PairCall] = []
    var pairGates: [UUID: CheckedContinuation<Void, Never>] = [:]
    var pendingPairReleased = false
    weak var pairPlayback: ChatAutoplay?
    weak var pairSpeech: SpeechPlayback?
    var oldPairOwner: ConversationImmersion?
    var oldPairPlayback: ChatAutoplay?
    var oldPairTasks: [ImmersionRequestIdentity: Task<FullMessageTranslation?, Never>] = [:]
    var oldPairTaskResults: [[String: Any]] = []
    var oldPlaybackTasks: [String: Task<Void, Never>] = [:]
    var oldPlaybackTaskResults: [[String: Any]] = []
    private(set) static var cleaned = false
    static let access = "synthetic-first-month-access-never-transmitted"
    static let refresh = "synthetic-first-month-refresh-never-transmitted"
    static var siwaWithNameEnabled: Bool { ProcessInfo.processInfo.arguments.contains("-vipi-siwa-name-qa") }
    static var siwaNilNameEnabled: Bool { ProcessInfo.processInfo.arguments.contains("-vipi-siwa-nil-name-qa") }
    static var siwaEnabled: Bool { siwaWithNameEnabled || siwaNilNameEnabled }

    static func hash(_ data: Data) -> String {
        SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
    }
    func save() throws { try JSONEncoder().encode(ledger).write(to: Self.file, options: .atomic) }
    static func validate(_ value: Ledger) throws {
        guard
            directory.standardizedFileURL.pathComponents
                == directory.resolvingSymlinksInPath().standardizedFileURL.pathComponents,
            file.standardizedFileURL.pathComponents == file.resolvingSymlinksInPath().standardizedFileURL.pathComponents
        else {
            throw ServiceFailure(status: 0, code: "preserve_unknown_first_month_ledger")
        }
        let messages = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Messages")
        // Resolve the existing parent independently: resolving a nonexistent
        // leaf alone can miss a parent symlink on Foundation.
        for path in [
            messages, messages.appendingPathComponent(value.account.uuidString.lowercased(), isDirectory: true),
            directory.appendingPathComponent("peer", isDirectory: true)
        ] {
            guard
                path.standardizedFileURL.pathComponents
                    == path.resolvingSymlinksInPath().standardizedFileURL.pathComponents
            else {
                throw ServiceFailure(status: 0, code: "preserve_unknown_first_month_path")
            }
        }
        guard value.account != value.peer, value.user == "first-month-root-ui-" + value.account.uuidString.lowercased(),
            try KeychainDeletionStore().load() == nil,
            try KeychainStore.read(account: "pending-identity-link") == nil
        else {
            throw ServiceFailure(status: 0, code: "preserve_unknown_first_month_identity")
        }
        if let bytes = try KeychainStore.read(account: "session") {
            let session = try JSONDecoder().decode(VipiSession.self, from: bytes)
            guard session.userID == value.user, session.authority == .vipiStaging,
                session.accessToken == access, session.refreshToken == refresh
            else {
                throw ServiceFailure(status: 0, code: "preserve_unknown_first_month_session")
            }
        }
        if let bytes = try KeychainStore.read(account: "pending-sign-in") {
            guard hash(bytes) == value.pendingHash else {
                throw ServiceFailure(status: 0, code: "preserve_unknown_first_month_pending")
            }
        }
        if let bytes = try KeychainStore.read(account: "profile-" + value.user) {
            let profile = try JSONDecoder().decode(ChatProfile.self, from: bytes)
            let expectedUsername = value.createdUsername ?? "firstmonth_qa"
            guard profile.id == value.account, profile.username == expectedUsername else {
                throw ServiceFailure(status: 0, code: "preserve_unknown_first_month_profile")
            }
        }
    }
    static func prepareIfRequested() {
        guard ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-qa") else { return }
        precondition(
            Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa"
                && !ProcessInfo.processInfo.arguments.contains("-vipi-deletion-root-qa"), "Owned first-month root only")
        do {
            if ProcessInfo.processInfo.arguments.contains("-vipi-first-month-root-cleanup") {
                try cleanup()
                cleaned = true
                return
            }
            if copyRootEnabled {
                precondition(
                    ProcessInfo.processInfo.environment["VIPI_COPY_CLIPBOARD_ISOLATED"] == "true",
                    "Copy QA requires owned simulator clipboard isolation")
            }
            current = try FirstMonthRootQualification()
            if ProcessInfo.processInfo.arguments.contains("-vipi-immersion-mode-qa"), let current,
                current.ledger.immersionCaptured != true
            {
                let prior = UserDefaults.standard.object(forKey: "immersionMode")
                guard prior == nil || prior is String else {
                    throw ServiceFailure(status: 0, code: "preserve_unknown_immersion_mode")
                }
                current.ledger.priorImmersionMode = prior as? String
                current.ledger.immersionCaptured = true
                try current.save()
                UserDefaults.standard.removeObject(forKey: "immersionMode")
            }
            if ProcessInfo.processInfo.arguments.contains("-vipi-invitation-root-qa"), let current,
                current.ledger.invitationCaptured != true
            {
                precondition(ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa"))
                let prior = UserDefaults.standard.object(forKey: "invitationUsername")
                guard prior == nil || prior is String else {
                    throw ServiceFailure(status: 0, code: "preserve_unknown_invitation_preference")
                }
                current.ledger.priorInvitation = prior as? String
                current.ledger.invitationCaptured = true
                try current.save()
                UserDefaults.standard.removeObject(forKey: "invitationUsername")
            }
            if ProcessInfo.processInfo.arguments.contains("-vipi-marketing-root-qa") {
                precondition(
                    marketingEnabled && !copyRootEnabled && !(current?.pendingPairEnabled ?? false),
                    "Natural marketing requires the isolated controlled full-message fixture")
            }
            if (ProcessInfo.processInfo.arguments.contains("-vipi-first-cue-root-qa") || marketingEnabled), let current
            {
                precondition(ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa"))
                if current.ledger.cueCaptured != true {
                    let previous = UserDefaults.standard.object(forKey: "full-message-gestures-v1-seen")
                    guard previous == nil || previous is Bool else {
                        throw ServiceFailure(status: 0, code: "preserve_unknown_gesture_preference")
                    }
                    current.ledger.cuePriorSeen = previous as? Bool
                    current.ledger.cueCaptured = true
                    try current.save()
                    UserDefaults.standard.set(false, forKey: "full-message-gestures-v1-seen")
                }
            }
            if copyRootEnabled {
                // Only after existing account/path authority has validated.
                // Native owner isolated sync; never inspect a preexisting value.
                UIPasteboard.general.string = copyClipboardSentinel
            }
        } catch { preconditionFailure("Preserve unknown first-month QA identity before bootstrap") }
    }
    private init() throws {
        if FileManager.default.fileExists(atPath: Self.file.path) {
            ledger = try JSONDecoder().decode(Ledger.self, from: Data(contentsOf: Self.file))
        } else {
            for key in ["session", "pending-sign-in", "pending-identity-link", "account-deletion"] {
                guard try KeychainStore.read(account: key) == nil else {
                    throw ServiceFailure(status: 0, code: "empty_owned_identity_required")
                }
            }
            let account = UUID()
            ledger = Ledger(
                account: account, peer: UUID(), user: "first-month-root-ui-" + account.uuidString.lowercased())
            try FileManager.default.createDirectory(at: Self.directory, withIntermediateDirectories: true)
            try JSONEncoder().encode(ledger).write(to: Self.file, options: .atomic)
        }
        try Self.validate(ledger)
        peerVault = try MessageVault(account: ledger.peer, directory: Self.directory.appendingPathComponent("peer"))
        peerCore = try MessagingCore(vault: peerVault)
        publication = try peerCore.keys.publication(now: Int64(Date().timeIntervalSince1970 * 1000), count: 2)
        try peerCore.keys.published(revision: publication.revision)
        ledger.starts += 1
        try save()
    }
    func bind(_ authentication: AuthenticationManager) {
        authentication.qualificationSignInLaunch = { [weak self] url in
            guard let self, let bytes = try KeychainStore.read(account: "pending-sign-in") else {
                throw CancellationError()
            }
            let pending = try JSONDecoder().decode(PendingSignIn.self, from: bytes)
            let queryItems = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems
            guard pending.authority == .vipiStaging, pending.expectedUser == nil, pending.link == nil,
                pending.sourceLink == nil,
                queryItems?.first(where: { $0.name == "state" })?.value == pending.state,
                !Self.siwaEnabled
                    || (pending.provider == .apple
                        && queryItems?.first(where: { $0.name == "provider" })?.value == SignInProvider.apple.rawValue)
            else {
                throw ServiceFailure(status: 0, code: "first_month_auth_boundary_changed")
            }
            self.ledger.pendingHash = Self.hash(bytes)
            self.ledger.verifierHash = Self.hash(Data(pending.verifier.utf8))
            var callback = URLComponents(string: "co.fallsoft.vipi://auth/callback")!
            callback.queryItems = [
                .init(name: "state", value: pending.state), .init(name: "code", value: "owned-local-first-month-code")
            ]
            self.ledger.callback = callback.url!.absoluteString
            self.ledger.launches += 1
            try self.save()
        }
        authentication.qualificationCodeExchange = { [weak self] code, verifier, authority in
            guard let self, code == "owned-local-first-month-code", authority == .vipiStaging,
                Self.hash(Data(verifier.utf8)) == self.ledger.verifierHash,
                self.ledger.exchanges == 0
            else { throw ServiceFailure(status: 0, code: "invalid_first_month_code") }
            self.ledger.exchanges += 1
            try self.save()
            if Self.siwaWithNameEnabled {
                return VipiSession(
                    userID: self.ledger.user, accessToken: Self.access, refreshToken: Self.refresh,
                    authority: authority, signInMethod: .apple, suggestedDisplayName: "Jane Doe")
            }
            if Self.siwaNilNameEnabled {
                return VipiSession(
                    userID: self.ledger.user, accessToken: Self.access, refreshToken: Self.refresh,
                    authority: authority, signInMethod: .apple, suggestedDisplayName: nil)
            }
            return VipiSession(
                userID: self.ledger.user, accessToken: Self.access, refreshToken: Self.refresh, authority: authority)
        }
    }
    /// Simulator-only SDK boundary. Real auth/profile/Signal/vault/root views
    /// remain production code; these explicitly supplied outputs are not model proof.
    var fullTranslationServices: MessageTranslationServices? {
        guard ProcessInfo.processInfo.arguments.contains("-vipi-full-translation-sdk-qa") else { return nil }
        precondition(Bundle.main.bundleIdentifier == "co.fallsoft.vipi.uxqa")
        return MessageTranslationServices(
            status: { [weak self] _ in
                guard let self, (try? Self.validate(self.ledger)) != nil else { return .unsupported }
                return .installed
            },
            translate: { [weak self] text, pair in
                guard let self else { throw CancellationError() }
                try Self.validate(self.ledger)
                if self.pendingPairEnabled { return try await self.pendingPairTranslation(text, pair: pair) }
                guard pair == TranslationPair(source: "en", target: "zh") else {
                    throw ServiceFailure(status: 0, code: "controlled_sdk_pair_not_supplied")
                }
                self.ledger.controlledTranslations.append(Self.hash(Data(text.utf8)))
                try self.save()
                if Self.incrementalJourney {
                    // These controlled word equivalents make the progression observable
                    // through the real signed-in chat UI on a simulator without models.
                    switch text.lowercased() {
                    case "water, water!": return "水，水！"
                    case "water and bread": return "水和面包"
                    case "hello": return "你好"
                    case "water": return "水"
                    case "bread": return "面包"
                    default: return text
                    }
                }
                if Self.marketingEnabled {
                    if text == "Hello! How are you?" { return "你好！你好吗？" }
                    guard let turn = Self.marketingTurns.first(where: { $0.text == text }) else {
                        throw ServiceFailure(status: 0, code: "marketing_controlled_output_not_supplied")
                    }
                    return turn.practice
                }
                let output: String
                switch text {
                case "Hello! How are you?": output = "你好！你好吗？"
                case Self.outgoing:
                    if self.ledger.controlledTranslationFailures == 0
                        && !ProcessInfo.processInfo.arguments.contains("-vipi-first-cue-root-qa")
                    {
                        self.ledger.controlledTranslationFailures += 1
                        try self.save()
                        throw ServiceFailure(status: 0, code: "controlled_sdk_translation_failed_once")
                    }
                    output = "明天下班后我们能一起喝咖啡吗？"
                case Self.firstReply: output = "你的私人消息已送达。"
                case Self.expiredReply: output = "你仍然可以阅读我的回复。"
                case Self.copyImported where Self.copyRootEnabled: output = "导入的原始消息：第二行。"
                default: throw ServiceFailure(status: 0, code: "controlled_sdk_output_not_supplied")
                }
                return output
            },
            prepare: { [weak self] _ in
                guard let self else { throw CancellationError() }
                try Self.validate(self.ledger)
            })
    }
    var connection: ConnectedChatRoot.Qualification {
        .init(
            makeChat: { [self] authentication, user in
                try Self.validate(ledger)
                guard user == ledger.user, authentication.session?.userID == user else { throw CancellationError() }
                let chat = try ChatSession(
                    api: self, userID: user,
                    signInSeedProvider: { [weak authentication] in
                        let session = authentication?.session?.userID == user ? authentication?.session : nil
                        return SignInProfileSeed(
                            method: session?.signInMethod,
                            suggestedDisplayName: session?.suggestedDisplayName)
                    })
                chats.append(chat)
                return chat
            })
    }
    private static func cleanup() throws {
        guard FileManager.default.fileExists(atPath: file.path) else {
            for key in ["session", "pending-sign-in", "pending-identity-link", "account-deletion"] {
                guard try KeychainStore.read(account: key) == nil else {
                    throw ServiceFailure(status: 0, code: "preserve_unowned_first_month_cleanup")
                }
            }
            return
        }
        let ledger = try JSONDecoder().decode(Ledger.self, from: Data(contentsOf: file))
        try validate(ledger)
        for key in ["session", "pending-sign-in", "profile-" + ledger.user] {
            try KeychainStore.deleteChecked(account: key)
        }
        let messages = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("Messages")
        let owned = messages.appendingPathComponent(ledger.account.uuidString.lowercased(), isDirectory: true)
        guard
            owned.standardizedFileURL.pathComponents
                == owned.resolvingSymlinksInPath().standardizedFileURL.pathComponents
        else { throw ServiceFailure(status: 0, code: "preserve_unknown_first_month_path") }
        if FileManager.default.fileExists(atPath: owned.path) { try FileManager.default.removeItem(at: owned) }
        for id in [ledger.account, ledger.peer] {
            try KeychainStore.deleteChecked(account: "messages-" + id.uuidString.lowercased())
        }
        if ledger.cueCaptured == true {
            if let prior = ledger.cuePriorSeen {
                UserDefaults.standard.set(prior, forKey: "full-message-gestures-v1-seen")
            } else {
                UserDefaults.standard.removeObject(forKey: "full-message-gestures-v1-seen")
            }
        }
        if ledger.immersionCaptured == true {
            if let prior = ledger.priorImmersionMode {
                UserDefaults.standard.set(prior, forKey: "immersionMode")
            } else {
                UserDefaults.standard.removeObject(forKey: "immersionMode")
            }
        }
        if ledger.invitationCaptured == true {
            if let prior = ledger.priorInvitation {
                UserDefaults.standard.set(prior, forKey: "invitationUsername")
            } else {
                UserDefaults.standard.removeObject(forKey: "invitationUsername")
            }
        }
        try FileManager.default.removeItem(at: directory)
    }
}
#endif
