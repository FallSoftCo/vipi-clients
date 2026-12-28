import AuthenticationServices
import Foundation
import Observation
import UIKit
import UserNotifications
import VipiCore
import WorkOS

/// Ownership: Primary authentication state machine owning WorkOS PKCE sign-in,
/// token refresh single-flighting, and explicit legacy-to-FallSoft identity linking.
/// Threading: `@MainActor @Observable`; serializes token refresh via `refreshTask`
/// guarded by `sessionGeneration` so stale exchanges can never overwrite a newer session.
/// Security: Persists sessions and pending PKCE verifiers only in `KeychainStore`
/// (`AfterFirstUnlockThisDeviceOnly`); refuses cross-authority/cross-subject rebinding.
@MainActor @Observable final class AuthenticationManager: NSObject, ASWebAuthenticationPresentationContextProviding {
    enum SessionFailure: Error { case signInRequired, accountChanged, guestExpired, accountDeleted }

    private(set) var session: VipiSession?
    private(set) var guestSession: GuestSessionRecord?
    private(set) var guestFlowState: GuestFlowState = .idle
    private(set) var pendingGuestClaimCollision: GuestClaimCollision?
    private(set) var postClaimPromptAddDeveloper = false
    private(set) var postClaimPushRegistrationPending = false
    private(set) var pendingGuestOpenPeerID: UUID?
    private(set) var postClaimOpenPeerID: UUID?
    private(set) var pendingProtectedDataReload = false
    private(set) var lastRefreshBlockedBySignIn = false
    private(set) var busy = false
    var errorMessage: String?
    var accountTier: AccountTier { AccountTier.resolve(sessionUserID: session?.userID, guestRecord: guestSession) }
    var isGuest: Bool { accountTier.isGuest }
    var canLinkFallsoft: Bool { session?.authority == .vipiProduction }
    var guestAPI = GuestSessionAPI()
    var onCloseActiveChat: (@MainActor () throws -> Void)?
    private(set) var guestClaimSheetPresentationCount = 0
    var isGuestClaimSheetPresented: Bool { guestClaimSheetPresentationCount > 0 }
    private var lastTransitionWasInPlaceClaim = false
    private var webSession: ASWebAuthenticationSession?
    private var consumingSignIn = false
    private var refreshTask: Task<String, Error>?
    private var refreshID = UUID()
    private var sessionGeneration = UUID()
    private var lastSkewedRefreshToken: String?
    private var lastSkewedRefreshAt: Date?
    static let skewedRefreshCooldownSeconds: TimeInterval = 60
    static let ephemeralNextSignInKey = "auth-ephemeral-next-signin"

    func recordRecentRefresh(accessToken: String, at now: Date) {
        lastSkewedRefreshToken = accessToken
        lastSkewedRefreshAt = now
    }

    func clearRecentRefresh() {
        lastSkewedRefreshToken = nil
        lastSkewedRefreshAt = nil
    }

    func isRecentSkewedRefresh(accessToken: String, now: Date) -> Bool {
        guard let token = lastSkewedRefreshToken, token == accessToken,
            let refreshedAt = lastSkewedRefreshAt
        else { return false }
        let elapsed = now.timeIntervalSince(refreshedAt)
        return elapsed >= 0 && elapsed < Self.skewedRefreshCooldownSeconds
    }

    func setAuthBusy(_ value: Bool) { busy = value }

    func currentSessionGeneration() -> UUID { sessionGeneration }

    func activeRefreshTask() -> Task<String, Error>? { refreshTask }

    func registerRefreshTask(_ task: Task<String, Error>, id: UUID) {
        refreshID = id
        refreshTask = task
    }

    func clearRefreshTask(id: UUID) {
        if refreshID == id {
            refreshTask = nil
        }
    }

    func checkRefreshGeneration(_ generation: UUID, expectedUser: String) -> Bool {
        sessionGeneration == generation && session?.userID == expectedUser
    }

    func markRefreshSignInRequired() {
        lastRefreshBlockedBySignIn = true
    }

    func setGuestSession(_ value: GuestSessionRecord?) {
        guestSession = value
    }

    func setGuestFlowState(_ value: GuestFlowState) {
        guestFlowState = value
    }

    func setGuestClaimSheetPresented(_ presented: Bool) {
        if presented {
            guestClaimSheetPresentationCount += 1
        } else {
            guestClaimSheetPresentationCount = max(0, guestClaimSheetPresentationCount - 1)
        }
    }

    func setPendingGuestClaimCollision(_ value: GuestClaimCollision?) {
        pendingGuestClaimCollision = value
    }

    func dismissPostClaimDeveloperPrompt() {
        postClaimPromptAddDeveloper = false
    }

    func consumePendingGuestOpenPeerID() -> UUID? {
        let value = pendingGuestOpenPeerID
        pendingGuestOpenPeerID = nil
        return value
    }

    func consumePostClaimOpenPeerID() -> UUID? {
        let value = postClaimOpenPeerID
        postClaimOpenPeerID = nil
        return value
    }

    func consumePostClaimPushRegistrationPending() -> Bool {
        let pending = postClaimPushRegistrationPending
        postClaimPushRegistrationPending = false
        return pending
    }

    func consumeInPlaceGuestClaimFlag() -> Bool {
        let value = lastTransitionWasInPlaceClaim
        lastTransitionWasInPlaceClaim = false
        return value
    }

    func commitNewGuestSession(record: GuestSessionRecord, session value: VipiSession) {
        CellRoutingStore.clearPinnedHomeCellURL()
        ServerClock.shared.reset()
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        pendingProtectedDataReload = false
        lastRefreshBlockedBySignIn = false
        lastTransitionWasInPlaceClaim = false
        pendingGuestClaimCollision = nil
        postClaimPromptAddDeveloper = false
        postClaimPushRegistrationPending = false
        postClaimOpenPeerID = nil
        guestFlowState = .idle
        guestSession = record
        pendingGuestOpenPeerID = record.allowedPeerID
        session = value
    }

    func commitClaimedGuestTransition(
        claimedSession: VipiSession,
        keepOpenPeerID: UUID,
        promptAddDeveloper: Bool
    ) {
        UserDefaults.standard.removeObject(forKey: Self.ephemeralNextSignInKey)
        clearRecentRefresh()
        ServerClock.shared.reset()
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        pendingProtectedDataReload = false
        lastRefreshBlockedBySignIn = false
        pendingGuestClaimCollision = nil
        guestFlowState = .idle
        guestSession = nil
        pendingGuestOpenPeerID = nil
        postClaimOpenPeerID = keepOpenPeerID
        postClaimPromptAddDeveloper = promptAddDeveloper
        postClaimPushRegistrationPending = true
        lastTransitionWasInPlaceClaim = true
        session = claimedSession
    }

    func commitExistingAccountAfterCollision(_ existing: VipiSession) {
        UserDefaults.standard.removeObject(forKey: Self.ephemeralNextSignInKey)
        clearRecentRefresh()
        CellRoutingStore.clearPinnedHomeCellURL()
        ServerClock.shared.reset()
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        pendingProtectedDataReload = false
        lastRefreshBlockedBySignIn = false
        pendingGuestClaimCollision = nil
        guestFlowState = .idle
        guestSession = nil
        pendingGuestOpenPeerID = nil
        postClaimOpenPeerID = nil
        postClaimPromptAddDeveloper = false
        postClaimPushRegistrationPending = true
        lastTransitionWasInPlaceClaim = false
        session = existing
    }

    func applyKeychainSessionSnapshot(_ current: VipiSession) {
        if session?.refreshToken != current.refreshToken {
            session = current
        }
    }

    func applyRefreshedSession(_ value: VipiSession, generation: UUID) throws {
        guard sessionGeneration == generation else { throw SessionFailure.accountChanged }
        session = value
        pendingProtectedDataReload = false
        lastRefreshBlockedBySignIn = false
    }

    func updateReloadedSession(_ value: VipiSession?, pendingReload: Bool) {
        pendingProtectedDataReload = pendingReload
        if let value {
            session = value
        }
    }

    func commitVerifiedSession(
        userID: String, accessToken: String, refreshToken: String, clientID: String, expectedUser: String?,
        startedGeneration: UUID, signInMethod: SignInAuthMethod? = nil, suggestedDisplayName: String? = nil
    ) throws -> Bool {
        guard startedGeneration == sessionGeneration else { throw SessionFailure.accountChanged }
        let authority = try IdentityAuthority.configured(clientID)
        guard userID.hasPrefix("user_"), userID.count <= 128,
            !accessToken.isEmpty, accessToken.count <= 32_768,
            !refreshToken.isEmpty, refreshToken.count <= 16_384
        else { throw SessionFailure.signInRequired }
        if let expected = expectedUser, userID != expected {
            errorMessage = String(localized: "Sign in to the same account to continue.")
            return false
        }
        if let saved = try storedSession(), !saved.isBound(to: authority, subject: userID) {
            errorMessage = String(localized: "Sign in to the same account to continue.")
            return false
        }
        if let current = session, !current.isBound(to: authority, subject: userID) {
            errorMessage = String(localized: "Sign in to the same account to continue.")
            return false
        }
        let sameAccountReauth = session?.isBound(to: authority, subject: userID) == true
        let value = VipiSession(
            userID: userID, accessToken: accessToken, refreshToken: refreshToken, authority: authority,
            signInMethod: signInMethod ?? session?.signInMethod,
            suggestedDisplayName: suggestedDisplayName ?? session?.suggestedDisplayName,
            lastRefreshAt: currentDate())
        try saveKeychain(JSONEncoder().encode(value), account: "session")
        if !sameAccountReauth {
            CellRoutingStore.clearPinnedHomeCellURL()
            ServerClock.shared.reset()
        }
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        pendingProtectedDataReload = false
        lastRefreshBlockedBySignIn = false
        UserDefaults.standard.removeObject(forKey: Self.ephemeralNextSignInKey)
        session = value
        return true
    }
    private let callback = "co.fallsoft.vipi://auth/callback"
    private let identityHTTP = URLSession(
        configuration: .ephemeral, delegate: NoIdentityLinkRedirects(), delegateQueue: nil)
    #if DEBUG
    var qualificationSignInLaunch: ((URL) throws -> Void)?
    var qualificationCodeExchange: ((String, String, IdentityAuthority) async throws -> VipiSession)?
    var qualificationLinkRequest: ((String, String, Data?, String, IdentityLinkIntent) async throws -> Data)?
    var qualificationRefreshExchange: (@Sendable (String, IdentityAuthority) async throws -> RefreshExchangeResult)?
    var qualificationClock: (@Sendable () -> Date)?
    var qualificationKeychainRead: (@Sendable (String) throws -> Data?)?
    var qualificationKeychainSave: (@Sendable (Data, String) throws -> Void)?
    var qualificationKeychainDelete: (@Sendable (String) -> Void)?
    var qualificationGuestVaultDirectory: URL?
    #endif
    func guestVaultDirectoryOverride() -> URL? {
        #if DEBUG
        return qualificationGuestVaultDirectory
        #else
        return nil
        #endif
    }
    func readKeychain(_ account: String) throws -> Data? {
        #if DEBUG
        if let qualificationKeychainRead { return try qualificationKeychainRead(account) }
        #endif
        return try KeychainStore.read(account: account)
    }
    func saveKeychain(_ data: Data, account: String) throws {
        #if DEBUG
        if let qualificationKeychainSave {
            try qualificationKeychainSave(data, account)
            return
        }
        #endif
        try KeychainStore.save(data, account: account)
    }
    func deleteKeychain(_ account: String) {
        #if DEBUG
        if let qualificationKeychainDelete {
            qualificationKeychainDelete(account)
            return
        }
        #endif
        KeychainStore.delete(account: account)
    }
    func currentDate() -> Date {
        #if DEBUG
        if let qualificationClock { return qualificationClock() }
        #endif
        return Date()
    }
    func storedSession() throws -> VipiSession? {
        guard let data = try readKeychain("session") else { return nil }
        return try JSONDecoder().decode(VipiSession.self, from: data)
    }
    private func loadInitialSession() {
        do {
            session = try storedSession()
            guestSession = loadStoredGuestSession()
            pendingProtectedDataReload = false
        } catch is KeychainError {
            session = nil
            guestSession = nil
            pendingProtectedDataReload = true
        } catch {
            session = nil
            guestSession = nil
            pendingProtectedDataReload = false
        }
    }
    override init() {
        super.init()
        loadInitialSession()
    }
    deinit {
        identityHTTP.invalidateAndCancel()
    }
    #if DEBUG
    init(
        qualificationKeychainRead: @escaping @Sendable (String) throws -> Data?,
        qualificationKeychainSave: (@Sendable (Data, String) throws -> Void)? = nil,
        qualificationKeychainDelete: (@Sendable (String) -> Void)? = nil,
        qualificationClock: (@Sendable () -> Date)? = nil,
        guestAPI: GuestSessionAPI = GuestSessionAPI(),
        qualificationGuestVaultDirectory: URL? = nil
    ) {
        self.qualificationKeychainRead = qualificationKeychainRead
        self.qualificationKeychainSave = qualificationKeychainSave
        self.qualificationKeychainDelete = qualificationKeychainDelete
        self.qualificationClock = qualificationClock
        self.guestAPI = guestAPI
        self.qualificationGuestVaultDirectory = qualificationGuestVaultDirectory
        super.init()
        loadInitialSession()
    }
    #endif
    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor {
        UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows).first(
            where: \.isKeyWindow) ?? ASPresentationAnchor()
    }
    func signIn(
        expectedUser: String? = nil,
        provider: SignInProvider = .email,
        claimingGuest: Bool = false,
        clearLoginHint: Bool = false
    ) {
        guard !busy else { return }
        errorMessage = nil
        do {
            let saved = try storedSession()
            let activeClaimingGuest = claimingGuest || (isGuest && expectedUser == nil)
            if let saved, !activeClaimingGuest {
                guard saved.userID == session?.userID else { throw SessionFailure.accountChanged }
            }
            let configuredID = Bundle.main.object(forInfoDictionaryKey: "WorkOSClientID") as? String ?? ""
            let savedWorkOSAuthority = (saved?.authority.isGuest == true) ? nil : saved?.authority
            let authority = try IdentityAuthority.forSignIn(
                saved: activeClaimingGuest ? nil : savedWorkOSAuthority,
                hasExpectedUser: expectedUser != nil,
                configuredClientID: configuredID)
            let boundUser = activeClaimingGuest ? nil : (expectedUser ?? session?.userID)
            try launchSignIn(
                authority: authority,
                expectedUser: boundUser,
                provider: provider,
                claimingGuest: activeClaimingGuest,
                clearLoginHint: clearLoginHint
            )
        } catch {
            busy = false
            errorMessage = String(localized: "We couldn’t start a secure sign-in. Please try again.")
        }
    }

    private func launchSignIn(
        authority: IdentityAuthority, expectedUser: String?, provider: SignInProvider, link: IdentityLinkIntent? = nil,
        sourceLink: IdentityLinkIntent? = nil, claimingGuest: Bool = false, clearLoginHint: Bool = false
    ) throws {
        let client = PublicClient(clientID: authority.clientID)
        let authorization = try client.getAuthorizationUrlWithPKCE(redirectUri: callback, provider: "authkit")
        let reauthenticate = expectedUser != nil || link != nil
        let pending = PendingSignIn(
            state: authorization.state, verifier: authorization.codeVerifier, createdAt: Date(),
            expectedUser: expectedUser, authority: authority, link: link, sourceLink: sourceLink,
            provider: reauthenticate ? nil : provider,
            claimingGuest: claimingGuest ? true : nil,
            clearLoginHint: clearLoginHint ? true : nil)
        try saveKeychain(JSONEncoder().encode(pending), account: "pending-sign-in")
        let url = try signInAuthorizationURL(
            authorization.url,
            provider: provider,
            reauthenticate: reauthenticate,
            clearLoginHint: clearLoginHint
        )
        busy = true
        #if DEBUG
        if let qualificationSignInLaunch {
            try qualificationSignInLaunch(url)
            return
        }
        #endif
        let auth = ASWebAuthenticationSession(url: url, callbackURLScheme: "co.fallsoft.vipi") {
            [weak self] callbackURL, error in
            Task { @MainActor in
                guard let self else { return }
                self.webSession = nil
                if let callbackURL {
                    await self.complete(callbackURL)
                } else {
                    self.finishCancelledSignIn(error)
                }
            }
        }
        auth.presentationContextProvider = self
        auth.prefersEphemeralWebBrowserSession =
            reauthenticate || clearLoginHint || UserDefaults.standard.bool(forKey: Self.ephemeralNextSignInKey)
        webSession = auth
        if !auth.start() {
            busy = false
            webSession = nil
            deleteKeychain("pending-sign-in")
            errorMessage = String(localized: "Sign-in couldn’t open. Please try again.")
        }
    }
    private func finishCancelledSignIn(_ error: Error?) {
        busy = false
        deleteKeychain("pending-sign-in")
        if (error as? ASWebAuthenticationSessionError)?.code != .canceledLogin {
            errorMessage = String(localized: "We couldn’t finish signing in. Please try again.")
        }
    }
    #if DEBUG
    func qualificationCancelSignIn() {
        finishCancelledSignIn(
            NSError(
                domain: ASWebAuthenticationSessionError.errorDomain,
                code: ASWebAuthenticationSessionError.Code.canceledLogin.rawValue))
    }
    #endif
    /// Explicit migration; ordinary sign-in never links or replaces accounts.
    func beginFallsoftLink(accountID: UUID, device: DeviceCredential) {
        guard !busy else { return }
        errorMessage = nil
        do {
            guard let current = try storedSession(), current.authority == .vipiProduction,
                current.userID == session?.userID
            else { throw SessionFailure.accountChanged }
            let previous = try KeychainStore.read(account: "pending-identity-link").map {
                try JSONDecoder().decode(IdentityLinkJournal.self, from: $0)
            }
            var intent =
                previous?.intent
                ?? IdentityLinkIntent(
                    accountID: accountID, requestID: UUID(), oldUserID: current.userID,
                    deviceID: device.id, deviceSecret: device.secret)
            if let previous { intent.expectedSharedUser = previous.candidate.userID }
            try intent.validate()
            guard intent.accountID == accountID, intent.oldUserID == current.userID, intent.deviceID == device.id,
                intent.deviceSecret == device.secret
            else { throw SessionFailure.accountChanged }
            // One explicit action obtains both fresh proofs, never a refresh
            // token substituted for the recent legacy sign-in requirement.
            try launchSignIn(
                authority: .vipiProduction, expectedUser: current.userID, provider: .email, sourceLink: intent)
        } catch {
            busy = false
            KeychainStore.delete(account: "pending-sign-in")
            errorMessage = String(localized: "We couldn’t start a secure sign-in. Please try again.")
        }
    }
    func complete(_ url: URL) async {
        guard let intent = await consumeSignIn(url) else { return }
        do {
            guard let current = try storedSession(), current.isBound(to: .vipiProduction, subject: intent.oldUserID),
                session?.isBound(to: .vipiProduction, subject: intent.oldUserID) == true
            else { throw SessionFailure.accountChanged }
            try launchSignIn(authority: .fallsoftVipiProduction, expectedUser: nil, provider: .email, link: intent)
        } catch {
            busy = false
            KeychainStore.delete(account: "pending-sign-in")
            errorMessage = String(localized: "We couldn’t start a secure sign-in. Please try again.")
        }
    }
    private func exchangeCode(
        _ code: String, verifier: String, authority: IdentityAuthority, requestedProvider: SignInProvider?
    ) async throws -> VipiSession {
        #if DEBUG
        if let qualificationCodeExchange {
            let session = try await qualificationCodeExchange(code, verifier, authority)
            if session.signInMethod != nil { return session }
            return VipiSession(
                userID: session.userID, accessToken: session.accessToken, refreshToken: session.refreshToken,
                authority: session.authority, signInMethod: requestedProvider?.authMethod,
                suggestedDisplayName: session.suggestedDisplayName)
        }
        #endif
        let result = try await PublicClient(clientID: authority.clientID).authenticateWithCode(
            code: code, codeVerifier: verifier)
        let method = SignInAuthMethod.resolve(
            reportedMethod: result.authenticationMethod?.rawValue,
            requestedProvider: requestedProvider?.rawValue)
        let displayName = SignInProfilePolicy.extractDisplayName(
            firstName: result.user.firstName,
            lastName: result.user.lastName,
            fullName: result.user.name)
        return VipiSession(
            userID: result.user.id, accessToken: result.accessToken, refreshToken: result.refreshToken,
            authority: authority, signInMethod: method, suggestedDisplayName: displayName)
    }
    private func consumeSignIn(_ url: URL) async -> IdentityLinkIntent? {
        guard url.scheme == "co.fallsoft.vipi", url.host == "auth", url.path == "/callback",
            url.port == nil, url.user == nil, url.password == nil, url.fragment == nil
        else { return nil }
        guard !consumingSignIn else { return nil }
        consumingSignIn = true
        defer {
            consumingSignIn = false
            busy = false
            deleteKeychain("pending-sign-in")
        }
        do {
            guard let data = try readKeychain("pending-sign-in"),
                let pending = try? JSONDecoder().decode(PendingSignIn.self, from: data)
            else {
                errorMessage = String(localized: "We couldn’t verify this sign-in. Please start again.")
                return nil
            }
            let age = Date().timeIntervalSince(pending.createdAt)
            if age >= 600 {
                errorMessage = String(localized: "This sign-in attempt expired. Please start again.")
                return nil
            }
            guard age >= 0,
                let parts = URLComponents(url: url, resolvingAgainstBaseURL: false),
                let items = parts.queryItems,
                items.filter({ $0.name == "state" }).count == 1,
                items.first(where: { $0.name == "state" })?.value == pending.state,
                items.filter({ $0.name == "code" }).count == 1,
                let code = items.first(where: { $0.name == "code" })?.value, !code.isEmpty
            else {
                errorMessage = String(localized: "We couldn’t verify this sign-in. Please start again.")
                return nil
            }
            KeychainStore.delete(account: "pending-sign-in")
            let generation = sessionGeneration
            let result = try await exchangeCode(
                code, verifier: pending.verifier, authority: pending.authority, requestedProvider: pending.provider)
            guard result.authority == pending.authority else { throw SessionFailure.accountChanged }
            guard generation == sessionGeneration else { throw SessionFailure.accountChanged }
            if let intent = pending.link {
                guard session?.isBound(to: .vipiProduction, subject: intent.oldUserID) == true else {
                    throw SessionFailure.accountChanged
                }
                let candidate = VipiSession(
                    userID: result.userID, accessToken: result.accessToken, refreshToken: result.refreshToken,
                    authority: pending.authority, signInMethod: result.signInMethod,
                    suggestedDisplayName: result.suggestedDisplayName,
                    lastRefreshAt: currentDate())
                let journal = try IdentityLinkJournal(intent: intent, candidate: candidate)
                try KeychainStore.save(JSONEncoder().encode(journal), account: "pending-identity-link")
                try await finishFallsoftLink(journal, generation: generation)
                return nil
            }
            if pending.claimingGuest == true, isGuest {
                _ = await claimGuest(with: result)
                return nil
            }
            if let expected = pending.expectedUser, result.userID != expected {
                errorMessage = String(localized: "Sign in to the same account to continue.")
                return nil
            }
            if let session, !session.isBound(to: pending.authority, subject: result.userID) {
                errorMessage = String(localized: "Sign in to the same account to continue.")
                return nil
            }
            let sameAccountReauth = session?.isBound(to: pending.authority, subject: result.userID) == true
            let value = VipiSession(
                userID: result.userID, accessToken: result.accessToken, refreshToken: result.refreshToken,
                authority: pending.authority,
                signInMethod: result.signInMethod ?? session?.signInMethod,
                suggestedDisplayName: result.suggestedDisplayName ?? session?.suggestedDisplayName,
                lastRefreshAt: currentDate())
            try saveKeychain(JSONEncoder().encode(value), account: "session")
            if !sameAccountReauth {
                CellRoutingStore.clearPinnedHomeCellURL()
                ServerClock.shared.reset()
            }
            sessionGeneration = UUID()
            refreshID = UUID()
            refreshTask?.cancel()
            refreshTask = nil
            pendingProtectedDataReload = false
            lastRefreshBlockedBySignIn = false
            UserDefaults.standard.removeObject(forKey: Self.ephemeralNextSignInKey)
            session = value
            if let intent = pending.sourceLink {
                guard pending.authority == .vipiProduction, result.userID == intent.oldUserID else {
                    throw SessionFailure.accountChanged
                }
                return intent
            }
        } catch { errorMessage = String(localized: "We couldn’t finish signing in. Please try again.") }
        return nil
    }
    func resumeFallsoftLink() async {
        guard !busy else { return }
        busy = true
        errorMessage = nil
        defer { busy = false }
        do {
            guard let data = try KeychainStore.read(account: "pending-identity-link") else {
                throw SessionFailure.accountChanged
            }
            try await finishFallsoftLink(
                JSONDecoder().decode(IdentityLinkJournal.self, from: data), generation: sessionGeneration)
        } catch { errorMessage = String(localized: "We couldn’t finish signing in. Please try again.") }
    }
    private func refreshCandidateSession(
        _ candidate: VipiSession, intent: IdentityLinkIntent, generation: UUID
    ) async throws -> VipiSession {
        let lease = BackgroundTaskLease(name: "vipi-token-refresh")
        defer { lease.end() }
        let result = try await Self.withRefreshRecovery {
            try await performRefreshExchange(refreshToken: candidate.refreshToken, authority: candidate.authority)
        }
        guard generation == sessionGeneration, result.userID == candidate.userID,
            !result.accessToken.isEmpty, result.accessToken.count <= 32_768,
            !result.refreshToken.isEmpty, result.refreshToken.count <= 16_384
        else { throw SessionFailure.accountChanged }
        let updated = VipiSession(
            userID: candidate.userID, accessToken: result.accessToken, refreshToken: result.refreshToken,
            authority: candidate.authority,
            signInMethod: candidate.signInMethod
                ?? SignInAuthMethod.resolve(
                    reportedMethod: result.authenticationMethod, requestedProvider: nil),
            suggestedDisplayName: candidate.suggestedDisplayName
                ?? SignInProfilePolicy.extractDisplayName(
                    firstName: result.firstName, lastName: result.lastName, fullName: result.fullName),
            lastRefreshAt: currentDate())
        let journal = try IdentityLinkJournal(intent: intent, candidate: updated)
        try KeychainStore.save(JSONEncoder().encode(journal), account: "pending-identity-link")
        return updated
    }
    private func finishFallsoftLink(_ journal: IdentityLinkJournal, generation: UUID) async throws {
        guard let current = try storedSession() else { throw SessionFailure.accountChanged }
        var next = journal.candidate
        if journal.verifiedProfile != nil, current.isBound(to: .fallsoftVipiProduction, subject: next.userID) {
            guard let cache = try KeychainStore.read(account: "profile-" + next.userID),
                try JSONDecoder().decode(IdentityLinkProfile.self, from: cache).id == journal.intent.accountID,
                generation == sessionGeneration
            else { throw SessionFailure.accountChanged }
            if session?.isBound(to: .fallsoftVipiProduction, subject: next.userID) != true {
                CellRoutingStore.clearPinnedHomeCellURL()
                ServerClock.shared.reset()
                sessionGeneration = UUID()
                refreshID = UUID()
                refreshTask?.cancel()
                refreshTask = nil
            }
            pendingProtectedDataReload = false
            lastRefreshBlockedBySignIn = false
            session = current
            try removeObsoleteLegacyProfile(journal)
            try KeychainStore.deleteChecked(account: "pending-identity-link")
            return
        }
        guard current.isBound(to: .vipiProduction, subject: journal.intent.oldUserID),
            session?.isBound(to: .vipiProduction, subject: journal.intent.oldUserID) == true
        else { throw SessionFailure.accountChanged }
        if JwtExpiry.isExpiredOrExpiringSoon(next.accessToken, now: currentDate()) {
            next = try await refreshCandidateSession(next, intent: journal.intent, generation: generation)
        }
        var oldToken = try await accessToken(for: journal.intent.oldUserID)
        let body = try JSONSerialization.data(withJSONObject: [
            "request_id": journal.intent.requestID.uuidString.lowercased(),
            "expected_account_id": journal.intent.accountID.uuidString.lowercased(),
            "fallsoft_access_token": next.accessToken
        ])
        var didRelocateCell = false
        var didRefreshOldToken = false
        let receiptData: Data
        while true {
            do {
                receiptData = try await linkRequest(
                    "POST", "/v1/identity-links/fallsoft", body: body, token: oldToken, intent: journal.intent)
                break
            } catch let failure as ServiceFailure
                where !didRelocateCell && failure.status == 409 && failure.code == "account_exists_on_other_cell"
                && failure.homePublicURL != nil
            {
                didRelocateCell = true
                if let url = failure.homePublicURL {
                    _ = CellRoutingStore.savePinnedHomeCellURL(url)
                }
            } catch let failure as ServiceFailure
                where !didRefreshOldToken && failure.status == 401
                && !["device_revoked", "recent_sign_in_required"].contains(failure.code)
            {
                didRefreshOldToken = true
                oldToken = try await accessToken(for: journal.intent.oldUserID, rejected: oldToken)
            }
        }
        try JSONDecoder().decode(IdentityLinkReceipt.self, from: receiptData).validate(
            intent: journal.intent, candidate: next)
        let profileData: Data
        do {
            profileData = try await linkRequest(
                "GET", "/v1/me", body: nil, token: next.accessToken, intent: journal.intent)
        } catch let failure as ServiceFailure
            where failure.status == 401 && !["device_revoked", "recent_sign_in_required"].contains(failure.code)
        {
            next = try await refreshCandidateSession(next, intent: journal.intent, generation: generation)
            profileData = try await linkRequest(
                "GET", "/v1/me", body: nil, token: next.accessToken, intent: journal.intent)
        }
        let profile = try JSONDecoder().decode(IdentityLinkProfile.self, from: profileData)
        guard profile.id == journal.intent.accountID, generation == sessionGeneration,
            session?.isBound(to: .vipiProduction, subject: journal.intent.oldUserID) == true
        else { throw SessionFailure.accountChanged }
        let verified = try IdentityLinkJournal(intent: journal.intent, candidate: next, verifiedProfile: profile)
        try KeychainStore.save(JSONEncoder().encode(verified), account: "pending-identity-link")
        try KeychainStore.save(JSONEncoder().encode(profile), account: "profile-" + next.userID)
        try saveKeychain(JSONEncoder().encode(next), account: "session")
        guard let saved = try storedSession(), saved.isBound(to: .fallsoftVipiProduction, subject: next.userID),
            saved.accessToken == next.accessToken, saved.refreshToken == next.refreshToken
        else { throw SessionFailure.accountChanged }
        CellRoutingStore.clearPinnedHomeCellURL()
        ServerClock.shared.reset()
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        pendingProtectedDataReload = false
        lastRefreshBlockedBySignIn = false
        session = saved
        try removeObsoleteLegacyProfile(verified)
        try KeychainStore.deleteChecked(account: "pending-identity-link")
    }
    private func removeObsoleteLegacyProfile(_ journal: IdentityLinkJournal) throws {
        // The stable account UUID owns the vault. Only its obsolete subject
        // cache is removed after the new profile/session are durable.
        guard journal.intent.oldUserID != journal.candidate.userID else { return }
        try KeychainStore.deleteChecked(account: "profile-" + journal.intent.oldUserID)
    }
    private func linkRequest(_ method: String, _ path: String, body: Data?, token: String, intent: IdentityLinkIntent)
        async throws -> Data
    {
        #if DEBUG
        if let qualificationLinkRequest { return try await qualificationLinkRequest(method, path, body, token, intent) }
        #endif
        let base = CellRoutingStore.effectiveAPIBaseURL()
        guard ["/v1/identity-links/fallsoft", "/v1/me"].contains(path),
            let url = URL(string: path, relativeTo: base)?.absoluteURL
        else { throw SessionFailure.accountChanged }
        var request = URLRequest(url: url)
        request.httpMethod = method
        request.httpBody = body
        request.timeoutInterval = 25
        request.setValue("Bearer " + token, forHTTPHeaderField: "Authorization")
        request.setValue(intent.deviceID.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
        request.setValue(intent.deviceSecret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        if method == "GET", path == "/v1/me" {
            request.setValue(String(GroupsUpgrade.protocolVersion), forHTTPHeaderField: "X-Vipi-Group-Protocol")
        }
        if body != nil { request.setValue("application/json", forHTTPHeaderField: "Content-Type") }
        let (result, response) = try await BoundedHTTPClient.data(
            for: request,
            using: identityHTTP,
            maxBytes: 65_536,
            overflowError: URLError(.dataLengthExceedsMaximum),
            invalidResponseError: URLError(.badServerResponse)
        )
        guard (200...299).contains(response.statusCode) else {
            let errorObject = try? JSONSerialization.jsonObject(with: result) as? [String: Any]
            let error = errorObject?["error"] as? String ?? "service_unavailable"
            let rawHomeURL = errorObject?[CellRoutingPolicy.jsonFieldHomePublicURL] as? String
            let homePublicURL = CellRoutingPolicy.resolvePinnedHomeCellURL(
                candidate: rawHomeURL,
                bootstrapBaseURL: CellRoutingPolicy.defaultBootstrapBaseURL
            )
            throw ServiceFailure(
                status: response.statusCode,
                code: error,
                retryAfterSeconds: ServiceFailure.parseRetryAfter(response),
                homePublicURL: homePublicURL
            )
        }
        return result
    }
    func signOutWithPushCleanup(chat: ChatSession? = nil, timeoutSeconds: TimeInterval = 2.5) async {
        let startGeneration = sessionGeneration
        let wasBusy = busy
        if !wasBusy { busy = true }
        if let chat, !chat.closed {
            await chat.unregisterPushBestEffort(timeoutSeconds: timeoutSeconds)
        }
        guard sessionGeneration == startGeneration else {
            if let chat, !chat.closed {
                PushNotifications.shared.detachIfMatching(chat)
                PushKitBridge.shared.detachIfMatching(chat)
                chat.wipeImmersionQuotaForSignOut()
                try? chat.close()
            }
            if !wasBusy { busy = false }
            return
        }
        PushNotifications.shared.detach(forcePushKitDetach: true)
        PushNotifications.shared.clearInboxPresentation()
        if let chat, !chat.closed {
            chat.wipeImmersionQuotaForSignOut()
            try? chat.close()
        }
        signOutLocally()
    }
    func signOutLocally(
        pronunciationStore: any PronunciationStorage = NativePronunciationStore.shared,
        wipeClipHandoff: () -> Void = { ClipInvitationHandoff.wipeAll() }
    ) {
        ServerClock.shared.reset()
        VoiceTranscriptCoordinator.bumpPurgeEpochSync()
        ChatMediaDrawerThumbnailCache.bumpPurgeEpochSync()
        LocalPhotoVision.bumpPurgeEpochSync()
        VoiceNotePlaybackController.stopAll()
        PushNotifications.shared.detach(forcePushKitDetach: true)
        PushNotifications.shared.clearOutsidePreviews()
        PushNotifications.shared.clearInboxPresentation()
        SessionKeepAlive.shared.cancel()
        pronunciationStore.clearTransientCache()
        if pronunciationStore === NativePronunciationStore.shared {
            StudioPhrasesStore.shared.clearForAccountSwitch()
        }
        MirrorLocalVault.shared.clearForAccountSwitch()
        try? MessageSpeechCache.erase()
        CustomSoundStore.wipeAllCachedSoundFiles()
        AttachmentRepository.sweepCachesOnLaunch()
        AttachmentRepository.sweepTemporaryFiles()
        HistoryBackupStore.sweepStagedBackupsOnLaunch()
        ShareInboxStore.wipeAll()
        ShareInboxStore.sweepDocumentsInbox()
        ShareDirectDonations.deleteAllDonations()
        wipeClipHandoff()
        ConversationImmersion.evictActiveMemoryCaches()
        ImmersionQuotaCoordinator.wipeAllActiveForErasure(trigger: .signOut)
        UserDefaults.standard.removeObject(forKey: "invitationUsername")
        UserDefaults.standard.removeObject(forKey: "pendingNotificationPreviews")
        Task {
            await VoiceTranscriptCoordinator.shared.evictStaleForEpoch()
            await ChatMediaDrawerThumbnailCache.shared.evictStaleForEpoch()
            await LocalPhotoVision.shared.evictStaleForEpoch()
            await DeferredAlertScheduler.cancelAll()
            await GrammarEngine.shared.closeAll()
        }
        UNUserNotificationCenter.current().removeAllPendingNotificationRequests()
        UNUserNotificationCenter.current().removeAllDeliveredNotifications()
        UserDefaults.standard.set(true, forKey: Self.ephemeralNextSignInKey)
        CellRoutingStore.clearPinnedHomeCellURL()
        ServerClock.shared.reset()
        clearRecentRefresh()
        sessionGeneration = UUID()
        refreshID = UUID()
        refreshTask?.cancel()
        refreshTask = nil
        webSession?.cancel()
        webSession = nil
        session = nil
        guestSession = nil
        guestFlowState = .idle
        pendingGuestClaimCollision = nil
        postClaimPromptAddDeveloper = false
        postClaimPushRegistrationPending = false
        pendingGuestOpenPeerID = nil
        postClaimOpenPeerID = nil
        lastTransitionWasInPlaceClaim = false
        pendingProtectedDataReload = false
        lastRefreshBlockedBySignIn = false
        busy = false
        deleteKeychain("session")
        deleteKeychain(GuestProtocol.keychainAccount)
        deleteKeychain("pending-sign-in")
        deleteKeychain("pending-identity-link")
    }
    func eraseLocalSession(for userID: String) throws {
        let saved = try storedSession()
        guard session?.userID == userID || saved?.userID == userID else { return }
        try KeychainStore.deleteChecked(account: "session")
        try KeychainStore.deleteChecked(account: "pending-sign-in")
        try KeychainStore.deleteChecked(account: "pending-identity-link")
        signOutLocally()
    }
}
