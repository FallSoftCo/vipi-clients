import Observation
import UIKit
import VipiCore

struct SignInProfileSeed: Sendable, Equatable {
    let method: SignInAuthMethod?
    let suggestedDisplayName: String?

    init(method: SignInAuthMethod? = nil, suggestedDisplayName: String? = nil) {
        self.method = method
        self.suggestedDisplayName = SignInProfilePolicy.sanitizeDisplayName(suggestedDisplayName)
    }

    var shouldAutoProvision: Bool {
        SignInProfilePolicy.shouldAutoProvisionProfile(method: method)
    }
}

struct ChatProfile: Codable, Identifiable, Hashable {
    let id: UUID
    let username: String
    let display_name: String
    var is_guest: Bool? = nil
    var onboarding_state: String? = nil

    var isGuestPeer: Bool { is_guest == true }
    var onboardingState: OnboardingState {
        OnboardingState.resolve(raw: onboarding_state, isGuest: is_guest == true)
    }

    private enum CodingKeys: String, CodingKey {
        case id, username, display_name, is_guest, onboarding_state
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(id, forKey: .id)
        try c.encode(username, forKey: .username)
        try c.encode(display_name, forKey: .display_name)
        if is_guest == true {
            try c.encode(true, forKey: .is_guest)
        }
        try c.encode(onboardingState.rawValue, forKey: .onboarding_state)
    }

    static func == (lhs: ChatProfile, rhs: ChatProfile) -> Bool {
        lhs.id == rhs.id
            && lhs.username == rhs.username
            && lhs.display_name == rhs.display_name
            && lhs.isGuestPeer == rhs.isGuestPeer
            && lhs.onboardingState == rhs.onboardingState
    }

    func hash(into hasher: inout Hasher) {
        hasher.combine(id)
        hasher.combine(username)
        hasher.combine(display_name)
        hasher.combine(isGuestPeer)
        hasher.combine(onboardingState)
    }
}

/// Only an authenticated self-profile response can negotiate the groups protocol.
struct AuthenticatedChatProfile: Decodable {
    let profile: ChatProfile
    let groupProtocolVersion: Int
    let supportsGroups: Bool
    let nextUsernameChangeAt: Date?
    let pushRegistered: Bool?
    let voipPushRegistered: Bool?
    let isGuest: Bool
    let onboardingState: OnboardingState
    let guestOrigin: GuestOrigin?
    let guestAllowedPeerID: UUID?
    let guestOutboundCount: Int?
    let guestOutboundCap: Int?
    let guestExpiresAtRaw: String?
    let guestExpiresAt: Date?
    private enum CodingKeys: String, CodingKey {
        case group_protocol_version
        case next_username_change_at
        case push_registered
        case voip_push_registered
        case is_guest
        case onboarding_state
        case guest_origin
        case guest_allowed_peer_id
        case guest_outbound_count
        case guest_outbound_cap
        case guest_expires_at
    }
    init(from decoder: Decoder) throws {
        profile = try ChatProfile(from: decoder)
        let fields = try decoder.container(keyedBy: CodingKeys.self)
        let rawVersion = try? fields.decode(Int.self, forKey: .group_protocol_version)
        if let rawVersion, GroupsUpgrade.supportedProtocolVersions.contains(rawVersion) {
            groupProtocolVersion = rawVersion
            supportsGroups = true
        } else {
            groupProtocolVersion = 0
            supportsGroups = false
        }
        if let raw = try? fields.decodeIfPresent(String.self, forKey: .next_username_change_at) {
            nextUsernameChangeAt = Self.parseISO8601(raw)
        } else {
            nextUsernameChangeAt = nil
        }
        pushRegistered = try? fields.decodeIfPresent(Bool.self, forKey: .push_registered)
        voipPushRegistered = try? fields.decodeIfPresent(Bool.self, forKey: .voip_push_registered)
        isGuest = (try? fields.decodeIfPresent(Bool.self, forKey: .is_guest)) ?? false
        let rawOnboarding = try? fields.decodeIfPresent(String.self, forKey: .onboarding_state)
        onboardingState = OnboardingState.resolve(raw: rawOnboarding, isGuest: isGuest)
        if let rawOrigin = try? fields.decodeIfPresent(String.self, forKey: .guest_origin) {
            guestOrigin = GuestOrigin(rawValue: rawOrigin)
        } else {
            guestOrigin = nil
        }
        guestAllowedPeerID = try? fields.decodeIfPresent(UUID.self, forKey: .guest_allowed_peer_id)
        guestOutboundCount = try? fields.decodeIfPresent(Int.self, forKey: .guest_outbound_count)
        guestOutboundCap = try? fields.decodeIfPresent(Int.self, forKey: .guest_outbound_cap)
        guestExpiresAtRaw = try? fields.decodeIfPresent(String.self, forKey: .guest_expires_at)
        guestExpiresAt = guestExpiresAtRaw.flatMap(Self.parseISO8601)
    }
    static func parseISO8601(_ value: String) -> Date? {
        let formatter = ISO8601DateFormatter()
        if let date = formatter.date(from: value) { return date }
        formatter.formatOptions.insert(.withFractionalSeconds)
        return formatter.date(from: value)
    }
}

/// Ownership: Primary signed-in account coordinator owning `MessageVault`,
/// `MessagingCore`, `GroupsSession`, contact/block state, foreground sync, and
/// per-conversation translation lifecycles.
/// Threading: `@MainActor @Observable`; serializes network sync (`syncing`/`syncAgain`),
/// runs backup I/O off-actor (`historyWork`), and cancels in-flight tasks on `close()`.
/// Security: Commits local drafts and Signal ciphertexts transactionally before network
/// delivery, enforces peer identity-change review, and never leaks secrets into notices.
@MainActor @Observable final class ChatSession {
    struct Inventory: Decodable {
        let revision: UInt32
        let remaining: Int
        var has_last_resort_kem: Bool? = nil
    }
    struct Status: Decodable {
        let state: String
        var accepted_at_ms: Int64? = nil
    }
    struct CertificateResult: Decodable {
        let certificate: String
        let expires_ms: UInt64
        let server_now_ms: Int64?
    }
    struct DeviceResult: Decodable {
        let id: UUID
        let active: Bool
    }
    struct Inbox: Decodable {
        let messages: [RoutedMessage.Received]
        let next_cursor: String?
        let invitations_revision: Int64?
    }
    struct BlockStatus: Decodable { let blocked: Bool }
    let userID: String
    let api: any ChatTransport
    private let signInSeedProvider: @MainActor () -> SignInProfileSeed
    var signInSeed: SignInProfileSeed { signInSeedProvider() }
    var suggestedDisplayName: String? { signInSeed.suggestedDisplayName }
    static let keyInventoryCheckInterval: TimeInterval = 30 * 60
    var advertisedMediaDevice: UUID?
    var advertisedChatDevice: UUID?
    @ObservationIgnored var serverReportedPushUnregistered = false
    @ObservationIgnored var onPushRegistrationRetired: (() -> Void)?
    @ObservationIgnored var serverReportedVoipPushUnregistered = false
    @ObservationIgnored var onVoipPushRegistrationRetired: (() -> Void)?
    @ObservationIgnored var nseCommitObserverToken: NSObjectProtocol?
    @ObservationIgnored var outboxRetryTask: Task<Void, Never>?
    @ObservationIgnored var outboxRetryAttempt: Int = 0
    @ObservationIgnored var lastSeenInvitationsRevision: Int64 = -1
    @ObservationIgnored var cellRefreshInFlight = false
    @ObservationIgnored var lastCellRefreshUptime: TimeInterval = -.infinity
    static let cellRefreshRetryCooldownSeconds: TimeInterval = 30.0
    static let outboxRetryDelaysSeconds: [Double] = [3, 8, 15, 30, 60]
    var lastChatAdvertisement = Date.distantPast
    var nextKeyInventoryCheckUptime: TimeInterval = 0
    var registeringChatFeatures: Task<Bool, Never>?
    @ObservationIgnored var pendingChatFeaturesPersistDevice: UUID?
    var mediaRegistration: Task<Bool, Never>?
    var mediaOverride: CiphertextTransport?
    var mediaTransport: CiphertextTransport? { mediaOverride ?? (api as? ServiceClient)?.media }
    var vault: MessageVault?
    @ObservationIgnored let vaultWork = VaultWorkRunner()
    @ObservationIgnored let backgroundGate = VaultBackgroundGate()
    @ObservationIgnored var backgroundLeaseFactory: (@MainActor (String) -> BackgroundTaskLease)?
    var core: MessagingCore?
    var history: ConversationHistory?
    struct IncomingPreview: Identifiable {
        enum Destination: Equatable {
            case direct(UUID)
            case group(UUID)
        }
        let id: UUID
        let destination: Destination
        let peer: UUID
        let titleOverride: String?
        let text: String
        let originalForImmersion: String?
        var isMessageRequest = false
        var isRedacted = false

        init(
            id: UUID,
            peer: UUID,
            text: String,
            originalForImmersion: String?,
            isMessageRequest: Bool = false,
            isRedacted: Bool = false
        ) {
            self.id = id
            self.destination = .direct(peer)
            self.peer = peer
            self.titleOverride = nil
            self.text = text
            self.originalForImmersion = originalForImmersion
            self.isMessageRequest = isMessageRequest
            self.isRedacted = isRedacted
        }

        init(
            id: UUID,
            groupID: UUID,
            sender: UUID,
            title: String,
            text: String,
            originalForImmersion: String?,
            isRedacted: Bool = false
        ) {
            self.id = id
            self.destination = .group(groupID)
            self.peer = sender
            self.titleOverride = title
            self.text = text
            self.originalForImmersion = originalForImmersion
            self.isMessageRequest = false
            self.isRedacted = isRedacted
        }
    }
    var previewsWhileOpen = false
    var previewsOutsideApp = false
    var incomingPreview: IncomingPreview?
    var groups: GroupsSession? {
        didSet { (api as? ServiceClient)?.acceptsGroupEnvelopes = groups != nil }
    }
    var voiceCalls: VoiceCallController?
    @ObservationIgnored let avatarCache: NSCache<NSString, NSData> = {
        let cache = NSCache<NSString, NSData>()
        cache.countLimit = 128
        cache.totalCostLimit = 8 * 1024 * 1024
        return cache
    }()
    @ObservationIgnored var avatarMissCache = Set<UUID>()
    @ObservationIgnored var avatarLoadTasks: [UUID: (id: UUID, task: Task<Void, Never>)] = [:]
    @ObservationIgnored var cachedMediaCapablePeers = Set<UUID>()
    @ObservationIgnored var mediaCapabilityEpochs: [UUID: Int] = [:]
    var activeCallMePings: [UUID: CallMeActiveRecord] = [:]
    var avatarRevision = 0
    var profile: ChatProfile?
    var nextUsernameChangeAt: Date?
    var needsProfile = false
    var onboardingState: OnboardingState = .active
    var needsIdentitySetup = false
    var busy = false
    var syncing = false
    var ready = false
    var needsDeviceReplacement = false
    var needsRecentSignIn = false
    var isGuestAccount = false
    var guestOrigin: GuestOrigin?
    var guestAllowedPeerID: UUID?
    var guestOutboundCount = 0
    var guestOutboundCap = GuestProtocol.outboundMessageCap
    var guestExpiresAt: Date?
    var guestCapReached = false
    var guestExpired = false
    @ObservationIgnored var onGuestMeUpdated: ((AuthenticatedChatProfile) -> Void)?
    @ObservationIgnored var onGuestCapReached: ((Int) -> Void)?
    @ObservationIgnored var onGuestExpired: (() -> Void)?
    @ObservationIgnored var onGuestAccountDeleted: (() -> Void)?
    var authenticationRecovery = ChatAuthenticationRecovery()
    var needsReauthentication: Bool { authenticationRecovery.required }
    var hasPendingDeviceReplacement = false
    var changedIdentities = Set<UUID>()
    var threads: [ChatThread] = []
    var contacts: [UUID: ChatProfile] = [:]
    var contactFetchedAtMs: [UUID: Int64] = [:]
    var importedPeers: [UUID: HistoryBackupPeer] = [:]
    var historyBusy = false
    var cancelHistoryWork: (() -> Void)?
    var blockedPeers = Set<UUID>()
    var pendingRequestPeers = Set<UUID>()
    var acceptedPeers = Set<UUID>()
    var revision = 0
    var notice: String?
    var peerNotices: [UUID: String] = [:]
    var lastProfileErrorCode: String?
    var syncAgain = false
    @ObservationIgnored var pendingForceGroupSync = false
    @ObservationIgnored var broadcastsApiOverride: BroadcastsApiClient?
    var isInBackground = false
    @ObservationIgnored var quickReplyActive = false
    @ObservationIgnored var syncWaiters: [UUID: CheckedContinuation<Void, Never>] = [:]
    @ObservationIgnored var backgroundSuspendTask: Task<Void, Never>?
    @ObservationIgnored var networkMonitor: OutboxNetworkMonitor?
    var events: ForegroundEvents?
    var activity: ChatActivityEvents?
    var closed = false
    var feedbackSession = UUID()
    var surveyUnavailable = false
    var uploadingFundingChoice = false
    var showingFundingSurvey = false
    var showingImmersionTrendCard = false
    var immersionTrendActiveDays14d = 0
    var immersionQuota: ImmersionQuotaCoordinator?
    var translationOwner: ConversationImmersion?
    var translationReplay: Task<Void, Never>?
    @ObservationIgnored var needsTranslationReplayResume = false
    var translationOwners: [TranslationPair: ConversationImmersion] = [:]
    var translationOwnerTasks: [TranslationPair: Task<Void, Never>] = [:]
    var translationServices: MessageTranslationServices?
    var translationSource = "en"
    var translationDefaultTarget = "es"
    var translationMode = ImmersionMode.fullMessages
    var activeConversation: ConversationRef?
    var conversationLanguages: [String: String] = [:]
    var directListPrefs: [UUID: ChatListPrefs] = [:]
    @ObservationIgnored var badgeReconcileTask: Task<Void, Never>?
    var translationGeneration = 0
    @ObservationIgnored var messageObservers: [UUID: (ChatMessageArrival) -> Void] = [:]
    var blockVersions: [UUID: Int] = [:]
    var changingBlocks = Set<UUID>()
    var nameLookupAfter: [UUID: Date] = [:]
    @ObservationIgnored var guestProfileRefreshAfter: [UUID: Date] = [:]
    var cacheKey: String { "profile-" + userID }
    convenience init(authentication: AuthenticationManager, userID: String, startInBackground: Bool = false) throws {
        try self.init(
            api: ServiceClient(authentication: authentication, userID: userID), userID: userID,
            signInSeedProvider: { [weak authentication] in
                let session = authentication?.session?.userID == userID ? authentication?.session : nil
                return SignInProfileSeed(
                    method: session?.signInMethod,
                    suggestedDisplayName: session?.suggestedDisplayName)
            },
            startInBackground: startInBackground)
        if authentication.isGuest, let guest = authentication.guestSession, guest.subject == userID {
            configureGuestSession(guest)
        }
    }
    init(
        api: any ChatTransport, userID: String, media: CiphertextTransport? = nil,
        signInSeed: SignInProfileSeed = SignInProfileSeed(),
        signInSeedProvider: (@MainActor () -> SignInProfileSeed)? = nil,
        startInBackground: Bool = false
    ) throws {
        self.userID = userID
        self.api = api
        self.signInSeedProvider = signInSeedProvider ?? { signInSeed }
        self.isInBackground = startInBackground
        self.backgroundGate.isInBackground = startInBackground
        mediaOverride = media
        if let client = api as? ServiceClient {
            client.onHomeCellRelocated = { [weak self, weak client] relocatedURL in
                guard let self, let client else { return }
                self.restartEventsStreamIfPinned(.pinned(relocatedURL), client: client)
            }
        }
        if let data = try KeychainStore.read(account: cacheKey) {
            let value = try JSONDecoder().decode(ChatProfile.self, from: data)
            try open(value)
        }
    }
    #if DEBUG
    /// Isolated transport qualification: no account/keychain/vault is opened.
    init(
        qualificationAPI: any ChatTransport, userID: String, ready: Bool = false, profile: ChatProfile? = nil,
        vault: MessageVault? = nil, signInSeed: SignInProfileSeed = SignInProfileSeed(),
        signInSeedProvider: (@MainActor () -> SignInProfileSeed)? = nil
    ) {
        self.userID = userID
        self.api = qualificationAPI
        self.signInSeedProvider = signInSeedProvider ?? { signInSeed }
        self.ready = ready
        self.profile = profile
        self.vault = vault
    }
    #endif
    final class GroupTransport: ChatTransport {
        weak var owner: ChatSession?
        init(_ owner: ChatSession) { self.owner = owner }
        func request<T: Decodable>(
            _ method: String, _ path: String, body: Data?, device: DeviceCredential?, query: [String: String],
            as type: T.Type
        ) async throws -> T {
            guard let owner, owner.groups != nil, !owner.needsReauthentication else { throw CancellationError() }
            do { return try await owner.request(method, path, body: body, device: device, query: query) } catch let
                error as ServiceFailure
            {
                if error.status == 404
                    && (error.code == "groups_not_available" || (method == "GET" && path == "/v1/groups"))
                {
                    owner.closeGroups()
                }
                throw error
            }
        }
    }
    struct MediaCapability: Decodable {
        let version: Int
        let device_id: UUID?
    }
    struct PushResult: Decodable {}
    func body(_ values: [String: Any]) throws -> Data { try JSONSerialization.data(withJSONObject: values) }
    var now: Int64 { ServerClock.shared.effectiveServerNowMs() }
    var rawWallNow: Int64 { ServerClock.wallNowMs() }
    var certValidationNow: Int64 { ServerClock.shared.sealedCertCheckNowMs() }

    func visiblePausedImmersionIDs() -> [String] {
        var seen = Set<String>()
        var ids: [String] = []
        let owners = [translationOwner].compactMap(\.self) + Array(translationOwners.values)
        for owner in owners {
            for id in owner.visiblePausedMessageIDs() where seen.insert(id).inserted {
                ids.append(id)
            }
        }
        return ids
    }
    func ensureOpen() throws {
        guard !closed else { throw CancellationError() }
        try Task.checkCancellation()
    }
    func request<T: Decodable>(
        _ method: String, _ path: String, body: Data? = nil,
        device: DeviceCredential? = nil, query: [String: String] = [:]
    ) async throws -> T {
        try ensureOpen()
        do {
            let value: T = try await api.request(method, path, body: body, device: device, query: query)
            try ensureOpen()
            return value
        } catch {
            try ensureOpen()
            authenticationRecovery.failed(error, deviceRecovery: needsDeviceReplacement || hasPendingDeviceReplacement)
            if needsReauthentication {
                closeGroups()
                PushNotifications.shared.clearOutsidePreviewsIfMatching(self)
                events?.stop()
                events = nil
            }
            if let failure = error as? ServiceFailure,
                ["device_revoked", "device_registration_conflict", "device_replacement_confirmation_required"].contains(
                    failure.code)
            {
                authenticationRecovery.authenticated()
                PushNotifications.shared.clearOutsidePreviewsIfMatching(self)
                closeGroups()
                ready = false
                needsDeviceReplacement = true
                hasPendingDeviceReplacement = false
                needsRecentSignIn = false
                events?.stop()
                events = nil
                if let vault { try vault.transaction { try vault.remove("local", "replacement-consent") } }
            }
            if let failure = error as? ServiceFailure,
                ["recent_sign_in_required", "sign_in_required"].contains(failure.code),
                needsDeviceReplacement || hasPendingDeviceReplacement
            {
                needsRecentSignIn = true
            }
            if !closed, isGuestAccount, let failure = error as? ServiceFailure, failure.code == "guest_expired" {
                guestExpired = true
                events?.stop()
                events = nil
                onGuestExpired?()
            } else if !closed, isGuestAccount, error is AuthenticationManager.SessionFailure,
                case AuthenticationManager.SessionFailure.guestExpired = error
            {
                guestExpired = true
                events?.stop()
                events = nil
                onGuestExpired?()
            } else if !closed, let failure = error as? ServiceFailure, failure.code == "account_deleted", isGuestAccount
            {
                events?.stop()
                events = nil
                onGuestAccountDeleted?()
            } else if !closed, isGuestAccount, let failure = error as? ServiceFailure,
                failure.code == "guest_cap_reached"
            {
                markGuestCapReachedLocally(count: guestOutboundCap)
            }
            throw error
        }
    }
    static func storageExplanation(_ error: Error) -> String? {
        if let failure = error as? ServiceFailure, failure.code == "history_busy" {
            return String(localized: "Your conversations are updating. Please try again in a moment.")
        }
        switch MessageVault.classify(error) {
        case .storageFull:
            return String(
                localized: "Your device storage is full. Free up space to keep sending and saving messages.")
        case .corrupt:
            return String(
                localized:
                    "Your saved messages couldn’t be read right now. Your data hasn’t been deleted — restart Vipi or contact support."
            )
        case .busy:
            return String(localized: "Your conversations are updating. Please try again in a moment.")
        case .other, .none:
            return nil
        }
    }
    static func explanation(_ error: Error) -> String {
        storageExplanation(error) ?? serviceExplanation(error)
    }
    private static func serviceExplanation(_ error: Error) -> String {
        if let failure = error as? ServiceFailure {
            switch failure.code {
            case "username_unavailable", "username_taken":
                return String(localized: "That username isn’t available. Try another.")
            case "invalid_username":
                return String(localized: "Use 3–24 letters, numbers or underscores, starting with a letter.")
            case "invalid_display_name", "display_name_too_long":
                return String(localized: "Enter a valid name (up to 80 characters).")
            case "own_username":
                return String(localized: "That’s your username. Enter your friend’s username to start a conversation.")
            case "chat_features_unavailable", "recipient_chat_features_unsupported":
                return String(localized: "Reactions require an updated app on both devices.")
            case "recipient_media_unsupported", "peer_media_unavailable":
                return String(localized: "Attachments aren’t available for this chat right now.")
            case "peer_identity_review_required":
                return String(localized: "Review this friend’s changed encryption keys before sending another message.")
            case "device_not_ready": return String(localized: "Connect once to finish setting up this device.")
            case "contact_blocked": return String(localized: "Unblock this person to send a new message.")
            case "message_request_not_accepted":
                return String(localized: "Accept this conversation first before calling or sending callback pings.")
            case "call_already_active":
                return String(localized: "End your current call before starting another.")
            case "microphone_permission_denied":
                return String(localized: "Allow microphone access in Settings to make voice calls.")
            default:
                if let shared = VipiErrorCopy.message(for: failure, context: .direct) {
                    return shared
                }
            }
        }
        return String(localized: "Can’t connect. Messages are saved here.")
    }
    nonisolated static func terminalSendState(_ failure: ServiceFailure) -> String? {
        if failure.status == 410 && failure.code == "message_expired" { return "expired" }
        if failure.status == 403
            && [
                "call_conversation_required", "guest_cap_reached", "guest_peer_not_allowed",
                "guest_text_only", "guest_calls_disabled", "full_account_required", "account_deleted"
            ].contains(failure.code)
        {
            return "failed"
        }
        if failure.status == 404 && failure.code == "recipient_unavailable" { return "failed" }
        if failure.status == 409
            && [
                "recipient_identity_changed", "message_id_conflict", "recipient_media_unsupported",
                "recipient_chat_features_unsupported", "chat_features_unsupported", "chat_features_unavailable"
            ].contains(failure.code)
        {
            return "failed"
        }
        if failure.status == 400
            && [
                "invalid_ciphertext", "invalid_ciphertext_size", "invalid_cipher_type",
                "invalid_media_references", "clock_ahead", "invalid_chat_features", "invalid_urgency"
            ].contains(failure.code)
        {
            return "failed"
        }
        return nil
    }
    nonisolated static func terminalDraftState(_ failure: ServiceFailure) -> String? {
        if let state = terminalSendState(failure) { return state }
        if ["peer_media_unavailable", "recipient_media_unsupported"].contains(failure.code) {
            return "failed"
        }
        if failure.status == 413 {
            return "failed"
        }
        if failure.status == 404
            && ["recipient_unavailable", "person_not_found", "media_unavailable"].contains(failure.code)
        {
            return "failed"
        }
        if failure.status == 409
            && ["media_id_conflict", "media_upload_cancelled", "media_already_sent"].contains(failure.code)
        {
            return "failed"
        }
        if failure.status == 403
            && [
                "blocked", "recipient_unavailable", "guest_cap_reached", "guest_peer_not_allowed",
                "guest_text_only", "guest_calls_disabled", "full_account_required"
            ].contains(failure.code)
        {
            return "failed"
        }
        if failure.status == 400
            && ["invalid_media", "media_too_large", "invalid_attachment", "invalid_request"].contains(failure.code)
        {
            return "failed"
        }
        return nil
    }
    static func isTerminalLocalMediaError(_ error: Error) -> Bool {
        if let media = error as? MediaCryptography.Failure {
            switch media {
            case .invalidFile, .tooLarge, .authentication, .invalidManifest:
                return true
            }
        }
        let ns = error as NSError
        if ns.domain == NSCocoaErrorDomain && (ns.code == NSFileReadNoSuchFileError || ns.code == NSFileNoSuchFileError)
        {
            return true
        }
        if ns.domain == NSPOSIXErrorDomain && ns.code == Int(ENOENT) {
            return true
        }
        return false
    }

    static func isTransientSyncError(_ error: Error) -> Bool {
        if error is URLError { return true }
        if let failure = error as? ServiceFailure {
            if [
                "sign_in_required", "recent_sign_in_required", "device_revoked", "device_not_ready",
                "device_replacement_confirmation_required", "guest_expired", "guest_cap_reached",
                "guest_peer_not_allowed", "guest_text_only", "guest_calls_disabled", "full_account_required",
                "account_deleted"
            ].contains(failure.code) {
                return false
            }
            if terminalDraftState(failure) != nil || terminalSendState(failure) != nil {
                return false
            }
            return failure.status == 0 || failure.status == 408 || failure.status == 429 || failure.status >= 500
        }
        return false
    }

    static func isSQLiteBusyError(_ error: Error) -> Bool {
        MessageVault.classify(error) == .busy
    }

    static func isStorageFullError(_ error: Error) -> Bool {
        MessageVault.classify(error) == .storageFull
    }

    static func isDatabaseCorruptError(_ error: Error) -> Bool {
        MessageVault.classify(error) == .corrupt
    }

    static func isAuthOrFatalError(_ error: Error) -> Bool {
        if isStorageFullError(error) || isDatabaseCorruptError(error) { return true }
        if error is AuthenticationManager.SessionFailure { return true }
        if let failure = error as? ServiceFailure {
            if failure.status == 401 { return true }
            if [
                "sign_in_required", "recent_sign_in_required", "device_revoked",
                "device_registration_conflict", "device_replacement_confirmation_required",
                "guest_expired", "account_deleted"
            ].contains(failure.code) {
                return true
            }
        }
        return false
    }

    func notice(for peer: UUID) -> String? {
        peerNotices[peer] ?? notice
    }

    private struct OutboxAttachmentEnvelope: Decodable {
        let attachments: [AttachmentManifest]?
        let original: MediaPart?
        let thumbnail: MediaPart?
    }

    /// Collects every ciphertext blob ID referenced by active direct/group outboxes and staged
    /// voice previews so disk LRU eviction never deletes blobs awaiting upload.
    nonisolated static func protectedOutboxBlobIDs(in vault: MessageVault) -> Set<String> {
        let decoder = JSONDecoder()
        return
            (try? vault.readTransaction {
                var protected = Set<String>()
                func record(_ manifest: AttachmentManifest) {
                    protected.insert(manifest.original.blobID)
                    if let thumb = manifest.thumbnail { protected.insert(thumb.blobID) }
                }
                for id in try vault.ids("draft") {
                    guard let bytes = try vault.get("draft", id),
                        let draft = try? decoder.decode(DraftChat.self, from: bytes),
                        draft.state == "queued"
                    else { continue }
                    for attachment in draft.attachments ?? [] { record(attachment) }
                }
                for id in try vault.ids("pending") {
                    guard let bytes = try vault.get("outgoing", id),
                        let saved = try? decoder.decode(StoredChat.self, from: bytes)
                    else { continue }
                    for attachment in saved.attachments ?? [] { record(attachment) }
                }
                for kind in ["voice-compose", "voice-preview"] {
                    for id in try vault.ids(kind) {
                        guard let bytes = try vault.get(kind, id),
                            let manifest = try? decoder.decode(AttachmentManifest.self, from: bytes)
                        else { continue }
                        record(manifest)
                    }
                }
                for id in try vault.ids("group-outbox") {
                    guard let bytes = try vault.get("group-outbox", id),
                        let holder = try? decoder.decode(OutboxAttachmentEnvelope.self, from: bytes)
                    else { continue }
                    for attachment in holder.attachments ?? [] { record(attachment) }
                    if let original = holder.original { protected.insert(original.blobID) }
                    if let thumb = holder.thumbnail { protected.insert(thumb.blobID) }
                }
                return protected
            }) ?? []
    }
}

/// Ordinary expired authentication never changes device ownership or local storage.
struct ChatAuthenticationRecovery {
    private(set) var required = false
    mutating func authenticated() { required = false }
    mutating func failed(_ error: Error, deviceRecovery: Bool) {
        guard !deviceRecovery else {
            required = false
            return
        }
        if let failure = error as? ServiceFailure,
            ["sign_in_required", "recent_sign_in_required", "guest_expired", "account_deleted"].contains(failure.code)
        {
            required = true
        }
        if let failure = error as? AuthenticationManager.SessionFailure,
            failure == .signInRequired || failure == .guestExpired || failure == .accountDeleted
        {
            required = true
        }
    }
}

/// Accept the optional @ shown in invitations only for friend lookup.
enum FriendLookupUsername {
    static func normalize(_ input: String) -> String? {
        var value = input.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        if value.hasPrefix("@") { value.removeFirst() }
        guard value.range(of: "^[a-z][a-z0-9_]{2,23}$", options: .regularExpression) != nil else { return nil }
        return value
    }
}

/// Account-scoped optional education, stored with the encrypted local account.
/// Call only after a genuinely new message has committed locally; queue retries,
