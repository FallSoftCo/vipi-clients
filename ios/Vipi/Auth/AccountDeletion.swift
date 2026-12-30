import Foundation
import Observation
import Security
import UserNotifications
import VipiCore

struct DeletionRecord: Codable {
    enum Phase: String, Codable { case prepared, requested, completed }
    let account: UUID
    let userID: String
    let secret: String
    let createdAt: Date
    var phase = Phase.prepared
    var localErased = false
    var cellOrigin: String? = nil
}
struct DeletionReply: Decodable {
    let account_id: UUID
    let status: String
}
@MainActor protocol DeletionStore {
    func load() throws -> DeletionRecord?
    func save(_ record: DeletionRecord) throws
    func remove() throws
}
@MainActor struct KeychainDeletionStore: DeletionStore {
    func load() throws -> DeletionRecord? {
        try KeychainStore.read(account: "account-deletion").map {
            try JSONDecoder().decode(DeletionRecord.self, from: $0)
        }
    }
    func save(_ record: DeletionRecord) throws {
        try KeychainStore.save(JSONEncoder().encode(record), account: "account-deletion")
    }
    func remove() throws { try KeychainStore.deleteChecked(account: "account-deletion") }
}
@MainActor protocol DeletionTransport {
    func submit(_ record: DeletionRecord) async throws -> DeletionReply
    func status(_ record: DeletionRecord) async throws -> DeletionReply
    func probeAccountExists(_ record: DeletionRecord) async throws -> Bool
}
extension DeletionTransport {
    func probeAccountExists(_ record: DeletionRecord) async throws -> Bool {
        _ = record
        return true
    }
}
private final class NoDeletionRedirects: NSObject, URLSessionTaskDelegate, Sendable {
    func urlSession(
        _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
        newRequest request: URLRequest, completionHandler: @escaping @Sendable (URLRequest?) -> Void
    ) { completionHandler(nil) }
}
@MainActor final class AccountDeletionService: DeletionTransport {
    let authentication: AuthenticationManager
    private let http: URLSession
    private let protocolClasses: [AnyClass]?
    init(authentication: AuthenticationManager, protocolClasses: [AnyClass]? = nil) {
        self.authentication = authentication
        self.protocolClasses = protocolClasses
        let config = URLSessionConfiguration.ephemeral
        config.urlCache = nil
        config.httpCookieStorage = nil
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 25
        if let protocolClasses { config.protocolClasses = protocolClasses }
        http = URLSession(configuration: config, delegate: NoDeletionRedirects(), delegateQueue: nil)
    }
    deinit { http.invalidateAndCancel() }
    private func guestDevice(for userID: String) -> DeviceCredential? {
        guard GuestProtocol.isGuestUserID(userID) else { return nil }
        guard let record = authentication.guestSession ?? authentication.loadStoredGuestSession(),
            record.subject == userID
        else { return nil }
        return record.deviceCredential
    }
    private func effectiveBaseURL(for record: DeletionRecord) -> URL {
        if let origin = CellRoutingPolicy.resolvePinnedHomeCellURL(
            candidate: record.cellOrigin,
            bootstrapBaseURL: CellRoutingStore.activeBootstrapBaseURL
        ), let url = URL(string: origin) {
            return url
        }
        return CellRoutingStore.effectiveAPIBaseURL()
    }
    func submit(_ record: DeletionRecord) async throws -> DeletionReply {
        let body = try JSONSerialization.data(withJSONObject: [
            "account_id": record.account.uuidString.lowercased(), "receipt_secret": record.secret
        ])
        let device: DeviceCredential?
        if GuestProtocol.isGuestUserID(record.userID) {
            guard let guestDevice = guestDevice(for: record.userID) else {
                throw ServiceFailure(status: 401, code: "device_revoked")
            }
            device = guestDevice
        } else {
            device = nil
        }
        return try await ServiceClient(
            authentication: authentication,
            userID: record.userID,
            endpoint: effectiveBaseURL(for: record),
            protocolClasses: protocolClasses
        ).request("DELETE", "/v1/me", body: body, device: device)
    }
    func status(_ record: DeletionRecord) async throws -> DeletionReply {
        let base = effectiveBaseURL(for: record)
        var request = URLRequest(
            url: URL(
                string: "/v1/account-deletions/" + record.account.uuidString.lowercased(),
                relativeTo: base
            )!.absoluteURL)
        request.setValue("Deletion " + record.secret, forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        let (data, response) = try await BoundedHTTPClient.data(
            for: request,
            using: http,
            maxBytes: 4096,
            overflowError: ServiceFailure(status: 0, code: "invalid_response"),
            invalidResponseError: ServiceFailure(status: 0, code: "invalid_response")
        )
        guard response.statusCode == 200 else {
            let decodedCode =
                (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?["error"] as? String
            throw ServiceFailure(
                status: response.statusCode,
                code: decodedCode ?? "deletion_status_unavailable",
                retryAfterSeconds: ServiceFailure.parseRetryAfter(response)
            )
        }
        return try JSONDecoder().decode(DeletionReply.self, from: data)
    }
    func probeAccountExists(_ record: DeletionRecord) async throws -> Bool {
        struct ProbeProfile: Decodable { let id: UUID }
        let isGuest = GuestProtocol.isGuestUserID(record.userID)
        do {
            let _: ProbeProfile = try await ServiceClient(
                authentication: authentication,
                userID: record.userID,
                endpoint: effectiveBaseURL(for: record),
                protocolClasses: protocolClasses
            ).request("GET", "/v1/me", device: guestDevice(for: record.userID))
            return true
        } catch let failure as ServiceFailure
            where (failure.status == 403 && failure.code == "account_deleted")
            || (isGuest && failure.status == 401 && failure.code == "guest_expired")
            || (failure.status == 404
                && ["account_deleted", "profile_required", "person_not_found"].contains(failure.code))
        {
            return false
        } catch let error as AuthenticationManager.SessionFailure
            where isGuest && (error == .guestExpired || error == .accountDeleted)
        {
            return false
        }
    }
}

/// Save the capability before DELETE. Confirmed server progress is durable before
/// erasing local data, and no network exception is interpreted as non-deletion.
@MainActor @Observable final class AccountDeletion {
    private(set) var pending: DeletionRecord?
    private(set) var busy = false
    private(set) var loadFailed = false
    private(set) var pendingProtectedDataReload = false
    private(set) var needsSignIn = false
    private(set) var consecutiveTerminalFailures = 0
    var notice: String?
    var active: Bool { pending != nil || loadFailed }
    var canOfferForceClearEscape: Bool { loadFailed || consecutiveTerminalFailures >= 2 || needsSignIn }
    private let store: any DeletionStore
    private let service: any DeletionTransport
    private let erase: (DeletionRecord) async throws -> Void
    private let signOut: (String) throws -> Void
    init(
        store: any DeletionStore, service: any DeletionTransport,
        erase: @escaping (DeletionRecord) async throws -> Void, signOut: @escaping (String) throws -> Void
    ) {
        self.store = store
        self.service = service
        self.erase = erase
        self.signOut = signOut
        do {
            pending = try store.load()
            pendingProtectedDataReload = false
            loadFailed = false
        } catch let error as KeychainError where error.isInteractionNotAllowed {
            pending = nil
            loadFailed = false
            pendingProtectedDataReload = true
        } catch {
            loadFailed = true
            pendingProtectedDataReload = false
            notice = String(localized: "Your deletion receipt couldn’t be opened. Close and reopen Vipi to try again.")
        }
    }
    @discardableResult func reloadIfNeeded() -> Bool {
        guard pendingProtectedDataReload || loadFailed else { return true }
        do {
            pending = try store.load()
            pendingProtectedDataReload = false
            loadFailed = false
            notice = nil
            return true
        } catch let error as KeychainError where error.isInteractionNotAllowed {
            pending = nil
            loadFailed = false
            pendingProtectedDataReload = true
            return false
        } catch {
            pending = nil
            pendingProtectedDataReload = false
            loadFailed = true
            notice = String(localized: "Your deletion receipt couldn’t be opened. Close and reopen Vipi to try again.")
            return false
        }
    }
    convenience init(authentication: AuthenticationManager) {
        self.init(
            store: KeychainDeletionStore(), service: AccountDeletionService(authentication: authentication),
            erase: Self.eraseLocal
        ) { userID in
            try authentication.eraseLocalSession(for: userID)
        }
    }
    static func eraseLocal(_ record: DeletionRecord) async throws {
        try await eraseLocal(
            record,
            reminderCenter: SystemLocalReminderNotificationCenter(),
            pronunciationStore: NativePronunciationStore.shared
        )
    }
    static func eraseLocal(
        _ record: DeletionRecord,
        reminderCenter: any LocalReminderNotificationCenter,
        deferredAlertCenter: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter(),
        pronunciationStore: any PronunciationStorage = NativePronunciationStore.shared
    ) async throws {
        // Bump shared-actor purge epochs, stop playback, and detach push synchronously before awaiting erasure.
        VoiceTranscriptCoordinator.bumpPurgeEpochSync()
        ChatMediaDrawerThumbnailCache.bumpPurgeEpochSync()
        LocalPhotoVision.bumpPurgeEpochSync()
        DecodedImageCache.shared.handleMemoryWarning()
        HorizonRenderCache.shared.clearAllForAccountErasure()
        VoiceNotePlaybackController.stopAll()
        PushNotifications.shared.detach(forcePushKitDetach: true)
        PushNotifications.shared.clearInboxPresentation()
        // The chat coordinator must be closed before entering this operation.
        try KeychainStore.deleteChecked(account: "messages-" + record.account.uuidString.lowercased())
        if try NotificationAccess.grant()?.account == record.account { try NotificationAccess.revoke() }
        for root in [NotificationAccess.legacyRoot, NotificationAccess.root].compactMap({ $0 }) {
            let folder = root.appendingPathComponent(record.account.uuidString.lowercased())
            if FileManager.default.fileExists(atPath: folder.path) { try FileManager.default.removeItem(at: folder) }
            NotificationAccess.clearVoiceNoteCaptionsPreference(root: root)
        }
        try KeychainStore.deleteChecked(account: "messages-initializing-" + record.account.uuidString.lowercased())
        try KeychainStore.deleteChecked(
            account: "notification-store-location-" + record.account.uuidString.lowercased())
        // These are private, temporary encrypted copies, not files the user
        // chose to save through Files. The coordinator is already closed.
        try HistoryBackupStore.erasePrivateFiles(account: record.account)
        try AttachmentRepository.eraseFiles(account: record.account)
        // Rendered message audio contains the same private conversation content
        // as the vault. Public downloaded voices and language packs are separate.
        try MessageSpeechCache.erase()
        ViewportVoiceMirrorController.shared.dismissAll()
        PronunciationPackStore.shared.resetForAccountDeletion()
        PronunciationHeadCOnnx.shared.resetForAccountDeletion()
        PronunciationDualHeadOnnx.shared.resetForAccountDeletion()
        CustomSoundStore.wipeAllCachedSoundFiles()
        MirrorLocalVault.shared.resetForAccountDeletion()
        MeSpaceStore.wipeAllLocalData()
        MyPhoneAiStore.wipeAllLocalData()
        AloneTimeLocalStore.wipeAllLocalData()
        BroadcastsLocalStore.wipeAllLocalData()
        _ = LegacyUpgradeCleanup.sweepRemovedDependencies()
        pronunciationStore.resetForAccountDeletion()
        if pronunciationStore === NativePronunciationStore.shared {
            StudioVoiceStore.shared.resetForAccountDeletion()
            StudioPhrasesStore.shared.resetForAccountDeletion()
            await GrammarPackStore.shared.resetForAccountDeletion()
            SlangPackStore.shared.resetForAccountDeletion()
            UserDefaults.standard.removeObject(forKey: NativePronunciationStore.offlineOnlyDefaultsKey)
        } else {
            await GrammarEngine.shared.closeAll()
        }
        UserDefaults.standard.removeObject(forKey: "voiceNoteCaptionsEnabled")
        UserDefaults.standard.removeObject(forKey: "invitationUsername")
        UserDefaults.standard.removeObject(forKey: "pendingNotificationPreviews")
        UserDefaults.standard.removeObject(forKey: "onboardingStep")
        UserDefaults.standard.removeObject(forKey: "knownLanguage")
        UserDefaults.standard.removeObject(forKey: "targetLanguage")
        UserDefaults.standard.removeObject(forKey: "immersionMode")
        UserDefaults.standard.removeObject(forKey: "guestMode")
        UserDefaults.standard.removeObject(forKey: "full-message-gestures-v1-seen")
        UserDefaults.standard.removeObject(forKey: AppState.upgradeCharacterIntroSeenKey)
        UserDefaults.standard.removeObject(forKey: AppState.developerInboxRowDismissedKey)
        UserDefaults.standard.removeObject(forKey: AppState.profileSetupInboxRowDismissedKey)
        NotificationPromptCoordinator.clearPersistedState(defaults: .standard)
        await MainActor.run { NotificationPromptCoordinator.shared.reset() }
        DeepImmersionTooltipStore.reset()
        GestureDiscoveryCoachStore.reset()
        VoiceWaveformStore.clearMemoryCache()
        UserDefaults.standard.set(true, forKey: AuthenticationManager.ephemeralNextSignInKey)
        CellRoutingStore.clearPinnedHomeCellURL()
        ServerClock.shared.reset()
        let invitationFolder = URL.applicationSupportDirectory.appendingPathComponent("Invitation", isDirectory: true)
        if FileManager.default.fileExists(atPath: invitationFolder.path) {
            try FileManager.default.removeItem(at: invitationFolder)
        }
        ClipInvitationHandoff.wipeAll()
        ShareInboxStore.wipeAll()
        ShareInboxStore.sweepDocumentsInbox()
        ShareDirectDonations.deleteAllDonations()
        AttachmentRepository.sweepTemporaryFiles()
        Self.sweepTemporaryDirectory()
        UserDefaults.standard.removeObject(forKey: "notifications-enabled-" + record.account.uuidString.lowercased())
        ConversationImmersion.evictActiveMemoryCaches()
        ImmersionQuotaCoordinator.wipeAllActiveForErasure(trigger: .accountDeletion)
        try KeychainStore.deleteChecked(account: "pending-identity-link")
        try KeychainStore.deleteChecked(account: GuestProtocol.keychainAccount)
        try KeychainStore.deleteChecked(account: "profile-" + record.userID)
        await VoiceTranscriptCoordinator.shared.evictStaleForEpoch()
        await ChatMediaDrawerThumbnailCache.shared.evictStaleForEpoch()
        await LocalPhotoVision.shared.evictStaleForEpoch()
        await MessageReminderScheduler.cancelAll(forAccount: record.account, center: reminderCenter)
        await CallMeSnoozeScheduler.cancelAll(forAccount: record.account, center: reminderCenter)
        await DeferredAlertScheduler.cancelAll(forAccount: record.account, center: deferredAlertCenter)
        UNUserNotificationCenter.current().removeAllDeliveredNotifications()
    }
    static func sweepTemporaryDirectory(_ directory: URL = FileManager.default.temporaryDirectory) {
        let fm = FileManager.default
        guard
            let entries = try? fm.contentsOfDirectory(
                at: directory,
                includingPropertiesForKeys: nil,
                options: []
            )
        else { return }
        for entry in entries {
            try? fm.removeItem(at: entry)
        }
    }
    func begin(account: UUID, userID: String, closeChat: () throws -> Void) throws {
        if pendingProtectedDataReload { _ = reloadIfNeeded() }
        guard !active, !busy, !pendingProtectedDataReload else {
            throw ServiceFailure(status: 0, code: "deletion_in_progress")
        }
        var bytes = [UInt8](repeating: 0, count: 32)
        guard SecRandomCopyBytes(kSecRandomDefault, bytes.count, &bytes) == errSecSuccess else {
            throw MessageVault.Failure.invalidRecord
        }
        let secret = Data(bytes).base64EncodedString().replacingOccurrences(of: "+", with: "-").replacingOccurrences(
            of: "/", with: "_"
        ).replacingOccurrences(of: "=", with: "")
        try closeChat()
        let cellOrigin = CellRoutingStore.pinnedHomeCellURL()
        let record = DeletionRecord(
            account: account, userID: userID, secret: secret, createdAt: Date(), cellOrigin: cellOrigin
        )
        try store.save(record)
        pending = record
        notice = nil
    }
    func reconcileStoreAfterInstallRecovery() {
        guard !busy else { return }
        if let loaded = try? store.load() {
            pending = loaded
            loadFailed = false
        } else if !pendingProtectedDataReload {
            pending = nil
            loadFailed = false
            consecutiveTerminalFailures = 0
            notice = nil
        }
    }
    private func accept(_ reply: DeletionReply, for record: DeletionRecord) throws {
        guard reply.account_id == record.account, ["deletion_requested", "deleted"].contains(reply.status) else {
            throw ServiceFailure(status: 0, code: "invalid_deletion_response")
        }
        var next = record
        next.phase = reply.status == "deleted" ? .completed : .requested
        try store.save(next)
        pending = next
        consecutiveTerminalFailures = 0
    }
    private func markCompletedAndErase(_ record: DeletionRecord) async throws {
        var done = record
        done.phase = .completed
        try store.save(done)
        pending = done
        consecutiveTerminalFailures = 0
        try await eraseIfConfirmed()
    }
    private func eraseIfConfirmed() async throws {
        guard var record = pending, record.phase != .prepared else { return }
        if !record.localErased {
            try await erase(record)
            try signOut(record.userID)
            record.localErased = true
            try store.save(record)
            pending = record
        } else {
            try signOut(record.userID)
        }
    }
    private func handleResumeStatusError(_ error: ServiceFailure, record: DeletionRecord, isGuest: Bool) async throws
        -> Bool
    {
        let expiredWindow = Date().timeIntervalSince(record.createdAt) >= 7 * 86400
        if error.status == 404 && record.phase == .prepared && !expiredWindow {
            do {
                try accept(await service.submit(record), for: record)
                return false
            } catch let submitError as ServiceFailure
                where isGuest && submitError.status == 401 && submitError.code == "guest_expired"
            {
                try await markCompletedAndErase(record)
                return true
            } catch let submitError as ServiceFailure
                where (submitError.status == 403 && submitError.code == "account_deleted")
                || submitError.status == 404 || submitError.status == 409
            {
                if try await !service.probeAccountExists(record) {
                    try await markCompletedAndErase(record)
                    return true
                }
                consecutiveTerminalFailures += 1
                throw submitError
            }
        }
        // Receipt expired (>7d offline) or server already completed/purged deletion on another device:
        // probe GET /v1/me to reconcile authoritative server state instead of bricking forever (`R4-P1-23`).
        if try await !service.probeAccountExists(record) {
            try await markCompletedAndErase(record)
            return true
        }
        consecutiveTerminalFailures += expiredWindow ? 2 : 1
        throw error
    }

    private func handleResumeFailure(_ error: Error) async {
        if let record = pending, GuestProtocol.isGuestUserID(record.userID) {
            if let failure = error as? ServiceFailure,
                (failure.status == 401 && failure.code == "guest_expired")
                    || (failure.status == 403 && failure.code == "account_deleted")
            {
                try? await markCompletedAndErase(record)
                return
            }
            if let sessionError = error as? AuthenticationManager.SessionFailure,
                sessionError == .guestExpired || sessionError == .accountDeleted
            {
                try? await markCompletedAndErase(record)
                return
            }
            if let failure = error as? ServiceFailure, failure.status == 401 && failure.code == "device_revoked" {
                consecutiveTerminalFailures += 2
                notice = String(
                    localized: "This starter chat device is no longer active. Clear this device to start fresh."
                )
                return
            }
        }
        if error is CancellationError {
            notice = String(localized: "The request was interrupted. Check its status to continue.")
        } else if let failure = error as? ServiceFailure,
            failure.code == "recent_sign_in_required" || failure.code == "sign_in_required"
        {
            needsSignIn = true
            notice = String(localized: "Sign in to the same account once more to confirm it’s you, then continue.")
        } else if error is AuthenticationManager.SessionFailure {
            needsSignIn = true
            notice = String(localized: "Sign in to the same account once more to continue.")
        } else {
            notice =
                pending?.phase == .prepared
                ? String(
                    localized:
                        "We couldn’t confirm your request. Check your connection and try again. You won’t need to start over."
                ) : String(localized: "Your request is saved. We couldn’t check completion. Please try again.")
        }
    }

    func resume() async {
        guard !busy, pending != nil else { return }
        busy = true
        notice = nil
        needsSignIn = false
        defer { busy = false }
        do {
            try await eraseIfConfirmed()
            let record = pending!
            if record.phase == .completed { return }
            let isGuest = GuestProtocol.isGuestUserID(record.userID)
            do {
                try accept(await service.status(record), for: record)
            } catch let error as ServiceFailure where error.status == 404 || error.status == 403 || error.status == 409
            {
                if try await handleResumeStatusError(error, record: record, isGuest: isGuest) { return }
            }
            try await eraseIfConfirmed()
        } catch {
            await handleResumeFailure(error)
        }
    }
    /// Cancels an unconfirmed (`.prepared`) local deletion request so the user can return cleanly
    /// without being trapped on the re-authentication screen. Refuses to cancel server-accepted requests.
    @discardableResult
    func cancelPendingDeletionIfUnconfirmed() -> Bool {
        guard !busy, let record = pending, record.phase == .prepared else { return false }
        do {
            try store.remove()
            pending = nil
            loadFailed = false
            needsSignIn = false
            consecutiveTerminalFailures = 0
            notice = nil
            return true
        } catch {
            notice = String(localized: "Couldn’t cancel the pending request. Try clearing this device instead.")
            return false
        }
    }
    /// Emergency escape hatch after repeated terminal server failures or corrupt deletion receipt:
    /// wipes all local device data, clears the pending receipt, and signs out cleanly.
    func forceClearDeviceAndSignOut() async {
        guard !busy else { return }
        busy = true
        defer { busy = false }
        if let record = pending {
            try? await erase(record)
            try? signOut(record.userID)
        }
        try? store.remove()
        pending = nil
        loadFailed = false
        needsSignIn = false
        consecutiveTerminalFailures = 0
        notice = nil
    }
    func finish() {
        guard !busy, let record = pending, record.phase == .completed, record.localErased else { return }
        do {
            try store.remove()
            pending = nil
            consecutiveTerminalFailures = 0
            notice = nil
        } catch { notice = String(localized: "The completion receipt couldn’t be cleared. Please try again.") }
    }
}
