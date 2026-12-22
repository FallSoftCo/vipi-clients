import Foundation
import VipiCore
import WorkOS

extension AuthenticationManager {
    struct RefreshExchangeResult: Sendable {
        let userID: String
        let accessToken: String
        let refreshToken: String
        let authenticationMethod: String?
        let firstName: String?
        let lastName: String?
        let fullName: String?

        init(
            userID: String, accessToken: String, refreshToken: String, authenticationMethod: String? = nil,
            firstName: String? = nil, lastName: String? = nil, fullName: String? = nil
        ) {
            self.userID = userID
            self.accessToken = accessToken
            self.refreshToken = refreshToken
            self.authenticationMethod = authenticationMethod
            self.firstName = firstName
            self.lastName = lastName
            self.fullName = fullName
        }
    }

    @discardableResult func reloadSessionIfNeeded() -> Bool {
        guard session == nil || pendingProtectedDataReload else { return session != nil }
        do {
            let decoded = try storedSession()
            setGuestSession(loadStoredGuestSession())
            updateReloadedSession(decoded, pendingReload: false)
            return decoded != nil
        } catch is KeychainError {
            updateReloadedSession(nil, pendingReload: true)
            return false
        } catch {
            setGuestSession(nil)
            updateReloadedSession(nil, pendingReload: false)
            return false
        }
    }

    /// Returns a valid access token for `userID`, proactively refreshing expired or
    /// soon-to-expire JWTs and serializing all concurrent refresh attempts through one
    /// cancellation-safe single-flight task.
    func accessToken(for userID: String, rejected: String? = nil) async throws -> String {
        if session == nil && pendingProtectedDataReload {
            _ = reloadSessionIfNeeded()
        }
        if session == nil && pendingProtectedDataReload {
            throw KeychainError.interactionNotAllowed
        }
        guard let current = session, current.userID == userID else { throw SessionFailure.signInRequired }
        let now = currentDate()
        let currentUsable =
            !JwtExpiry.isExpiredOrExpiringSoon(current.accessToken, now: now)
            || isRecentSkewedRefresh(accessToken: current.accessToken, now: now)
        if let rejected {
            if rejected != current.accessToken {
                if currentUsable {
                    return current.accessToken
                }
            } else {
                // Server explicitly rejected this token; bypass clock-skew cooldown and refresh now.
                clearRecentRefresh()
            }
        } else if activeRefreshTask() == nil, currentUsable {
            return current.accessToken
        }
        return try await performSingleFlightRefresh(userID: userID)
    }

    @MainActor @discardableResult
    func refreshSessionIfNeeded(minRefreshInterval: TimeInterval = 12 * 3600) async -> Bool {
        reloadSessionIfNeeded()
        guard let current = session else { return false }
        let now = currentDate()
        let tokenExpiring =
            JwtExpiry.isExpiredOrExpiringSoon(current.accessToken, now: now)
            && !isRecentSkewedRefresh(accessToken: current.accessToken, now: now)
        let intervalElapsed = current.lastRefreshAt.map { now.timeIntervalSince($0) >= minRefreshInterval } ?? true
        guard tokenExpiring || intervalElapsed || activeRefreshTask() != nil else {
            return true
        }
        do {
            _ = try await performSingleFlightRefresh(userID: current.userID)
            return true
        } catch {
            return false
        }
    }

    func performSingleFlightRefresh(userID: String) async throws -> String {
        try Task.checkCancellation()
        if let existing = activeRefreshTask() {
            return try await SingleFlightWaiter().wait(on: existing)
        }
        guard session?.userID == userID else { throw SessionFailure.signInRequired }
        let generation = currentSessionGeneration()
        let id = UUID()
        let task = Task { @MainActor [self] () throws -> String in
            defer { self.clearRefreshTask(id: id) }
            try Task.checkCancellation()
            let lease = BackgroundTaskLease(name: "vipi-token-refresh")
            defer { lease.end() }
            guard let current = try self.storedSession(),
                current.userID == userID
            else {
                self.markRefreshSignInRequired()
                throw SessionFailure.signInRequired
            }
            if current.isGuest {
                guard let record = self.guestSession, record.subject == userID else {
                    self.markGuestExpired()
                    throw SessionFailure.guestExpired
                }
                if record.isExpired(now: self.currentDate()) {
                    self.markGuestExpired()
                    throw SessionFailure.guestExpired
                }
                let guestOutcome = await self.guestAPI.refreshSession(record)
                try Task.checkCancellation()
                guard self.checkRefreshGeneration(generation, expectedUser: userID) else {
                    throw SessionFailure.accountChanged
                }
                switch guestOutcome {
                case .refreshed(let token, let expiresAtISO, let guestExpiresAtISO):
                    let refreshedAt = self.currentDate()
                    let value = try self.applyGuestRefreshedToken(
                        accessToken: token,
                        expiresAtISO: expiresAtISO,
                        guestExpiresAtISO: guestExpiresAtISO,
                        refreshedAt: refreshedAt
                    )
                    try self.applyRefreshedSession(value, generation: generation)
                    self.recordRecentRefresh(accessToken: value.accessToken, at: refreshedAt)
                    return value.accessToken
                case .expired:
                    self.markGuestExpired()
                    throw SessionFailure.guestExpired
                case .accountDeleted:
                    self.markGuestAccountDeleted()
                    throw SessionFailure.accountDeleted
                case .failed(let code, let status):
                    throw ServiceFailure(status: status, code: code)
                }
            }
            guard !current.refreshToken.isEmpty else {
                self.markRefreshSignInRequired()
                throw SessionFailure.signInRequired
            }
            self.applyKeychainSessionSnapshot(current)
            guard self.checkRefreshGeneration(generation, expectedUser: userID) else {
                throw SessionFailure.accountChanged
            }
            let result: RefreshExchangeResult
            do {
                result = try await Self.withRefreshRecovery {
                    try await self.performRefreshExchange(
                        refreshToken: current.refreshToken, authority: current.authority)
                }
            } catch let error as SessionFailure where error == .signInRequired {
                self.markRefreshSignInRequired()
                throw error
            }
            try Task.checkCancellation()
            guard self.checkRefreshGeneration(generation, expectedUser: userID),
                result.userID == userID
            else { throw SessionFailure.accountChanged }
            guard !result.accessToken.isEmpty, result.accessToken.count <= 32_768,
                !result.refreshToken.isEmpty, result.refreshToken.count <= 16_384
            else { throw URLError(.badServerResponse) }
            let refreshedName = SignInProfilePolicy.extractDisplayName(
                firstName: result.firstName, lastName: result.lastName, fullName: result.fullName)
            let refreshedAt = self.currentDate()
            let value = VipiSession(
                userID: userID, accessToken: result.accessToken, refreshToken: result.refreshToken,
                authority: current.authority,
                signInMethod: current.signInMethod
                    ?? SignInAuthMethod.resolve(
                        reportedMethod: result.authenticationMethod, requestedProvider: nil),
                suggestedDisplayName: current.suggestedDisplayName ?? refreshedName,
                lastRefreshAt: refreshedAt)
            try self.saveKeychain(JSONEncoder().encode(value), account: "session")
            try self.applyRefreshedSession(value, generation: generation)
            self.recordRecentRefresh(accessToken: value.accessToken, at: refreshedAt)
            return value.accessToken
        }
        registerRefreshTask(task, id: id)
        return try await SingleFlightWaiter().wait(on: task)
    }

    func performRefreshExchange(refreshToken: String, authority: IdentityAuthority) async throws
        -> RefreshExchangeResult
    {
        #if DEBUG
        if let qualificationRefreshExchange {
            return try await qualificationRefreshExchange(refreshToken, authority)
        }
        #endif
        let client = PublicClient(clientID: authority.clientID)
        let result = try await client.authenticateWithRefreshToken(refreshToken: refreshToken)
        return RefreshExchangeResult(
            userID: result.user.id, accessToken: result.accessToken, refreshToken: result.refreshToken,
            authenticationMethod: result.authenticationMethod?.rawValue,
            firstName: result.user.firstName, lastName: result.user.lastName, fullName: result.user.name)
    }

    private static let terminalRefreshErrorCodes: Set<String> = [
        "invalid_grant", "invalid_token", "session_expired"
    ]

    static func refreshRequiresSignIn(_ error: Error) -> Bool {
        guard let error = error as? WorkOSError else { return false }
        switch error {
        case .authentication: return true
        case .badRequest(let payload):
            if let code = payload.code, Self.terminalRefreshErrorCodes.contains(code) { return true }
            // WorkOS keeps OAuth's `error` field in raw, separate from `code`.
            if case .object(let body) = payload.raw,
                case .string(let oauthError) = body["error"],
                Self.terminalRefreshErrorCodes.contains(oauthError)
            {
                return true
            }
            return false
        default: return false
        }
    }

    static func withRefreshRecovery<T>(_ operation: () async throws -> T) async throws -> T {
        do { return try await operation() } catch {
            if refreshRequiresSignIn(error) { throw SessionFailure.signInRequired }
            throw error
        }
    }
}
