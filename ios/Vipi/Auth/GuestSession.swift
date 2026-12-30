import Foundation
import VipiCore
import os

/// Canonical protocol constants mirroring `qa/protocol/guest-vectors-v1.json`
/// and backend `contracts/guest-v1.json`.
enum GuestProtocol {
    static let version = 1
    static let advanceTrigger = "message_cap"
    static let outboundMessageCap = 4
    static let ttlHours = 168
    static let jwtTTLSeconds = 3600
    static let maxCiphertextBytes = 16_384
    static let defaultPeerUsername = "rjuniyer"
    static let authority = "vipi-guest"
    static let issuer = "vipi-guest"
    static let subjectPrefix = "guest:"
    static let usernamePrefix = "g_"
    static let keychainAccount = "guest-session"
    static let deviceSecretPattern = "^[A-Za-z0-9_-]{43}$"

    static let origins: Set<String> = ["invite", "organic"]
    static let onboardingStates: Set<String> = ["GUEST", "IDENTITY_REQUIRED", "ACTIVE"]
    static let attestationModes: Set<String> = ["off", "monitor", "enforce"]

    static let createSessionPath = "/v1/guest/sessions"
    static let createSessionStatus = 201
    static let createSessionDraftStatus = 202
    static let refreshSessionPath = "/v1/guest/sessions/refresh"
    static let refreshSessionStatus = 200
    static let claimAccountPath = "/v1/guest/claim"
    static let claimAccountStatus = 200
    static let completeIdentityPath = "/v1/me/complete-identity"
    static let usernameAvailabilityPath = "/v1/me/username-availability"
    static let updateProfilePath = "/v1/me"

    static let meFieldsAlways: Set<String> = ["is_guest", "onboarding_state"]
    static let meFieldsWhenGuest: Set<String> = [
        "guest_origin",
        "guest_allowed_peer_id",
        "guest_outbound_count",
        "guest_outbound_cap",
        "guest_expires_at"
    ]
    static let claimResponseFields: Set<String> = [
        "id",
        "username",
        "display_name",
        "is_guest",
        "onboarding_state",
        "prompt_add_developer",
        "claimed_in_place"
    ]
    static let errorCodes: Set<String> = [
        "account_already_exists",
        "account_deleted",
        "account_deletion_pending",
        "account_restricted",
        "attestation_failed",
        "attestation_not_configured",
        "awaiting_inviter",
        "device_registration_conflict",
        "device_revoked",
        "fallsoft_sign_in_required",
        "full_account_required",
        "guest_account_required",
        "guest_calls_disabled",
        "guest_cap_reached",
        "guest_expired",
        "guest_peer_not_allowed",
        "guest_text_only",
        "guest_unavailable",
        "invalid_request",
        "invite_unavailable",
        "person_not_found",
        "recent_sign_in_required",
        "service_not_available",
        "sign_in_required",
        "too_many_requests",
        "username_unavailable"
    ]

    static let vaultOriginKey = "guest-origin"
    static let vaultAllowedPeerKey = "guest-allowed-peer"

    static func isGuestUserID(_ userID: String?) -> Bool {
        guard let userID else { return false }
        return userID.hasPrefix(subjectPrefix)
    }

    static func parseISO8601(_ value: String) -> Date? {
        let formatter = ISO8601DateFormatter()
        if let date = formatter.date(from: value) { return date }
        formatter.formatOptions.insert(.withFractionalSeconds)
        return formatter.date(from: value)
    }
}

enum GuestOrigin: String, Codable, Equatable, Sendable {
    case invite
    case organic
}

enum GuestStartRequestKind: Equatable, Sendable {
    case organic
    case inviteToken(String)
    case inviteUsername(String)
    case groupInviteRequiresSignIn
}

func resolveGuestStartRequest(
    pendingInvitation: InvitationContinuation?,
    invitationUsername: String?
) -> GuestStartRequestKind {
    if pendingInvitation?.kind == .group {
        return .groupInviteRequiresSignIn
    }
    if let token = pendingInvitation?.token, !token.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
        return .inviteToken(token)
    }
    if let username = invitationUsername?.trimmingCharacters(in: .whitespacesAndNewlines), !username.isEmpty {
        return .inviteUsername(username.lowercased())
    }
    return .organic
}

/// Separate Keychain-persisted guest account record (`"guest-session"`).
/// Distinct from the legacy signed-out preview flag `AppState.guestMode`.
struct GuestSessionRecord: Codable, Equatable, Sendable {
    let formatVersion: Int
    let authority: String
    let userID: UUID
    let subject: String
    let username: String
    let displayName: String
    let deviceID: UUID
    let deviceSecret: String
    var origin: GuestOrigin
    let allowedPeerID: UUID
    let allowedPeerUsername: String
    let allowedPeerDisplayName: String
    var outboundCount: Int
    var outboundCap: Int
    var expiresAtISO: String
    var accessToken: String
    var accessExpiresAtISO: String

    var capReached: Bool { outboundCount >= max(1, outboundCap) }
    var deviceCredential: DeviceCredential { DeviceCredential(id: deviceID, secret: deviceSecret) }
    var expiresAt: Date? { GuestProtocol.parseISO8601(expiresAtISO) }
    var ownProfile: ChatProfile { ChatProfile(id: userID, username: username, display_name: displayName) }
    var peerProfile: ChatProfile {
        ChatProfile(id: allowedPeerID, username: allowedPeerUsername, display_name: allowedPeerDisplayName)
    }

    init(
        userID: UUID,
        username: String,
        displayName: String = "Guest",
        deviceID: UUID,
        deviceSecret: String,
        origin: GuestOrigin,
        allowedPeerID: UUID,
        allowedPeerUsername: String,
        allowedPeerDisplayName: String,
        outboundCount: Int,
        outboundCap: Int,
        expiresAtISO: String,
        accessToken: String,
        accessExpiresAtISO: String
    ) throws {
        self.formatVersion = 1
        self.authority = GuestProtocol.authority
        self.userID = userID
        self.subject = GuestProtocol.subjectPrefix + userID.uuidString.lowercased()
        self.username = username
        self.displayName = displayName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Guest" : displayName
        self.deviceID = deviceID
        self.deviceSecret = deviceSecret
        self.origin = origin
        self.allowedPeerID = allowedPeerID
        self.allowedPeerUsername = allowedPeerUsername
        self.allowedPeerDisplayName = allowedPeerDisplayName
        self.outboundCount = max(0, outboundCount)
        self.outboundCap = max(1, outboundCap)
        self.expiresAtISO = expiresAtISO
        self.accessToken = accessToken
        self.accessExpiresAtISO = accessExpiresAtISO
        try validate()
    }

    init(from decoder: any Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        formatVersion = try c.decode(Int.self, forKey: .formatVersion)
        authority = try c.decode(String.self, forKey: .authority)
        userID = try c.decode(UUID.self, forKey: .userID)
        subject = try c.decode(String.self, forKey: .subject)
        username = try c.decode(String.self, forKey: .username)
        displayName = try c.decode(String.self, forKey: .displayName)
        deviceID = try c.decode(UUID.self, forKey: .deviceID)
        deviceSecret = try c.decode(String.self, forKey: .deviceSecret)
        origin = try c.decode(GuestOrigin.self, forKey: .origin)
        allowedPeerID = try c.decode(UUID.self, forKey: .allowedPeerID)
        allowedPeerUsername = try c.decode(String.self, forKey: .allowedPeerUsername)
        allowedPeerDisplayName = try c.decode(String.self, forKey: .allowedPeerDisplayName)
        outboundCount = try c.decode(Int.self, forKey: .outboundCount)
        outboundCap = try c.decode(Int.self, forKey: .outboundCap)
        expiresAtISO = try c.decode(String.self, forKey: .expiresAtISO)
        accessToken = try c.decode(String.self, forKey: .accessToken)
        accessExpiresAtISO = try c.decode(String.self, forKey: .accessExpiresAtISO)
        try validate()
    }

    func validate() throws {
        guard formatVersion == 1,
            authority == GuestProtocol.authority,
            subject == GuestProtocol.subjectPrefix + userID.uuidString.lowercased(),
            deviceSecret.range(of: GuestProtocol.deviceSecretPattern, options: .regularExpression) != nil,
            outboundCap > 0,
            outboundCount >= 0,
            !accessToken.isEmpty,
            accessToken.count <= 32_768
        else {
            throw ServiceFailure(status: 0, code: "invalid_guest_session")
        }
    }

    func isExpired(now: Date = Date()) -> Bool {
        guard let expiry = expiresAt else { return false }
        return expiry <= now
    }

    func toVipiSession(refreshedAt: Date) -> VipiSession {
        VipiSession(
            userID: subject,
            accessToken: accessToken,
            refreshToken: "",
            authority: .vipiGuest,
            signInMethod: nil,
            suggestedDisplayName: nil,
            lastRefreshAt: refreshedAt
        )
    }

    func applyingMeFields(_ profile: AuthenticatedChatProfile) -> GuestSessionRecord? {
        guard profile.isGuest else { return nil }
        var next = self
        if let origin = profile.guestOrigin { next.origin = origin }
        if let cap = profile.guestOutboundCap, cap > 0 { next.outboundCap = cap }
        if let count = profile.guestOutboundCount { next.outboundCount = max(0, count) }
        if let expiresRaw = profile.guestExpiresAtRaw, !expiresRaw.isEmpty {
            next.expiresAtISO = expiresRaw
        }
        return next
    }

    static func fromCreateResponse(data: Data, device: DeviceCredential) throws -> GuestSessionRecord {
        struct PeerPayload: Decodable {
            let id: UUID
            let username: String
            let display_name: String?
        }
        struct CreateResponse: Decodable {
            let access_token: String
            let expires_at: String
            let id: UUID
            let device_id: UUID
            let username: String
            let display_name: String?
            let is_guest: Bool
            let guest_origin: String
            let guest_allowed_peer_id: UUID
            let guest_outbound_count: Int
            let guest_outbound_cap: Int
            let guest_expires_at: String
            let peer: PeerPayload
        }
        let payload = try JSONDecoder().decode(CreateResponse.self, from: data)
        guard payload.is_guest,
            payload.device_id == device.id,
            payload.peer.id == payload.guest_allowed_peer_id,
            let origin = GuestOrigin(rawValue: payload.guest_origin),
            payload.guest_outbound_cap > 0
        else {
            throw ServiceFailure(status: 0, code: "invalid_guest_session")
        }
        return try GuestSessionRecord(
            userID: payload.id,
            username: payload.username,
            displayName: payload.display_name ?? "Guest",
            deviceID: device.id,
            deviceSecret: device.secret,
            origin: origin,
            allowedPeerID: payload.guest_allowed_peer_id,
            allowedPeerUsername: payload.peer.username,
            allowedPeerDisplayName: payload.peer.display_name ?? payload.peer.username,
            outboundCount: max(0, payload.guest_outbound_count),
            outboundCap: payload.guest_outbound_cap,
            expiresAtISO: payload.guest_expires_at,
            accessToken: payload.access_token,
            accessExpiresAtISO: payload.expires_at
        )
    }
}

/// Explicit account tier separating signed-out preview (`AppState.guestMode`) from
/// real E2EE guest accounts (`vipi-guest`) and full WorkOS accounts.
enum AccountTier: Equatable, Sendable {
    case signedOutPreview
    case guest(
        origin: GuestOrigin,
        allowedPeerID: UUID,
        outboundCount: Int,
        outboundCap: Int,
        expiresAt: Date?
    )
    case full(userID: String)

    var isGuest: Bool {
        if case .guest = self { return true }
        return false
    }

    static func resolve(sessionUserID: String?, guestRecord: GuestSessionRecord?) -> AccountTier {
        guard let sessionUserID else { return .signedOutPreview }
        if let guestRecord, guestRecord.subject == sessionUserID {
            return .guest(
                origin: guestRecord.origin,
                allowedPeerID: guestRecord.allowedPeerID,
                outboundCount: guestRecord.outboundCount,
                outboundCap: guestRecord.outboundCap,
                expiresAt: guestRecord.expiresAt
            )
        }
        if GuestProtocol.isGuestUserID(sessionUserID) {
            return .guest(
                origin: .organic,
                allowedPeerID: UUID(uuidString: "00000000-0000-0000-0000-000000000000")!,
                outboundCount: 0,
                outboundCap: GuestProtocol.outboundMessageCap,
                expiresAt: nil
            )
        }
        return .full(userID: sessionUserID)
    }
}

func effectiveGuestOutboundCount(
    serverCount: Int,
    localNonFailedOutgoingCount: Int,
    cap: Int
) -> Int {
    let safeCap = max(1, cap)
    return min(safeCap, max(max(0, serverCount), max(0, localNonFailedOutgoingCount)))
}

func shouldShowGuestCapCard(
    isGuest: Bool,
    serverCount: Int,
    localNonFailedOutgoingCount: Int,
    cap: Int,
    serverCapReached: Bool
) -> Bool {
    guard isGuest else { return false }
    return serverCapReached
        || effectiveGuestOutboundCount(
            serverCount: serverCount,
            localNonFailedOutgoingCount: localNonFailedOutgoingCount,
            cap: cap
        ) >= max(1, cap)
}

func shouldShowGuestMeterBanner(isGuest: Bool, guestCapCardActive: Bool) -> Bool {
    _ = (isGuest, guestCapCardActive)
    return false
}

struct GuestClaimResult: Equatable, Sendable {
    let id: UUID
    let username: String
    let displayName: String
    let isGuest: Bool
    let promptAddDeveloper: Bool
    let claimedInPlace: Bool

    static func parse(data: Data, expectedAccountID: UUID) throws -> (GuestClaimResult, AuthenticatedChatProfile) {
        struct ClaimPayload: Decodable {
            let id: UUID
            let username: String
            let display_name: String
            let is_guest: Bool
            let prompt_add_developer: Bool
            let claimed_in_place: Bool
        }
        let payload = try JSONDecoder().decode(ClaimPayload.self, from: data)
        guard payload.id == expectedAccountID, !payload.is_guest, payload.claimed_in_place else {
            throw ServiceFailure(status: 0, code: "invalid_guest_claim")
        }
        let profile = try JSONDecoder().decode(AuthenticatedChatProfile.self, from: data)
        let result = GuestClaimResult(
            id: payload.id,
            username: payload.username,
            displayName: payload.display_name,
            isGuest: false,
            promptAddDeveloper: payload.prompt_add_developer,
            claimedInPlace: true
        )
        return (result, profile)
    }
}

struct GuestClaimCollision: Identifiable, Sendable {
    let id = UUID()
    let candidateSession: VipiSession
    let displayName: String?
    let username: String?
    let homePublicURL: String?

    init(
        candidateSession: VipiSession,
        displayName: String?,
        username: String?,
        homePublicURL: String? = nil
    ) {
        self.candidateSession = candidateSession
        self.displayName = displayName
        self.username = username
        self.homePublicURL = homePublicURL
    }
}

enum GuestStartOutcome: Sendable {
    case started(record: GuestSessionRecord, peerProfile: ChatProfile)
    case awaitingInviter
    case inviteUnavailable(code: String)
    case groupRequiresFullSignIn
    case failed(code: String, status: Int)
}

enum GuestRefreshOutcome: Sendable {
    case refreshed(accessToken: String, expiresAtISO: String, guestExpiresAtISO: String)
    case expired
    case accountDeleted
    case failed(code: String, status: Int)
}

enum GuestClaimOutcome: Sendable {
    case claimed(result: GuestClaimResult, profile: AuthenticatedChatProfile)
    case alreadyExists(GuestClaimCollision)
    case expired
    case failed(code: String, status: Int)
}

enum GuestFlowState: Equatable, Sendable {
    case idle
    case starting
    case awaitingInviter(token: String?)
    case inviteUnavailable(code: String)
    case groupRequiresSignIn
    case expired
    case accountDeleted
    case failed(code: String, status: Int)
}

/// Ephemeral redirect-refusing HTTP client for `/v1/guest/*` routes, reusing
/// `ServiceClient.makeEphemeralSession` and `BoundedHTTPClient.data`.
final class GuestSessionAPI: Sendable {
    static let defaultEndpoint = URL(string: CellRoutingStore.activeBootstrapBaseURL)!
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "guest")
    private let endpoint: URL
    private let protocolClasses: [AnyClass]?
    private let appAttestDriver: any AppAttestDriving
    private let challengeTimeout: TimeInterval
    private let attestTimeout: TimeInterval

    init(
        endpoint: URL = GuestSessionAPI.defaultEndpoint,
        protocolClasses: [AnyClass]? = nil,
        appAttestDriver: any AppAttestDriving = SystemAppAttestDriver(),
        challengeTimeout: TimeInterval = GuestAttestationProtocol.requestTimeoutSeconds,
        attestTimeout: TimeInterval = GuestAttestationProtocol.requestTimeoutSeconds
    ) {
        self.endpoint = endpoint
        self.protocolClasses = protocolClasses
        self.appAttestDriver = appAttestDriver
        self.challengeTimeout = challengeTimeout
        self.attestTimeout = attestTimeout
    }

    static func makeCreateSessionPayload(
        requestKind: GuestStartRequestKind,
        device: DeviceCredential,
        attestationToken: String? = nil,
        attestationProvider: String? = nil,
        attestationChallengeID: String? = nil,
        attestationKeyID: String? = nil
    ) -> [String: Any]? {
        var payload: [String: Any] = [
            "device_id": device.id.uuidString.lowercased(),
            "device_secret": device.secret
        ]
        switch requestKind {
        case .organic:
            break
        case .inviteToken(let token):
            payload["invite_token"] = token
        case .inviteUsername(let username):
            payload["invite_username"] = username
        case .groupInviteRequiresSignIn:
            return nil
        }
        if let token = attestationToken?.trimmingCharacters(in: .whitespacesAndNewlines), !token.isEmpty {
            payload["attestation_token"] = token
            let metadataFields: [(String, String?)] = [
                ("attestation_provider", attestationProvider),
                ("attestation_challenge_id", attestationChallengeID),
                ("attestation_key_id", attestationKeyID)
            ]
            for (key, raw) in metadataFields {
                if let value = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !value.isEmpty {
                    payload[key] = value
                }
            }
        }
        return payload
    }

    func fetchAttestationChallenge(
        deviceID: UUID,
        timeout: TimeInterval? = nil
    ) async -> GuestAttestationChallenge? {
        guard !Task.isCancelled else { return nil }
        let payload: [String: Any] = [
            "device_id": deviceID.uuidString.lowercased(),
            "platform": GuestAttestationProtocol.platform
        ]
        do {
            let (status, data) = try await postJSON(
                path: GuestAttestationProtocol.challengePath,
                body: try JSONSerialization.data(withJSONObject: payload),
                accessToken: nil,
                device: nil,
                timeoutInterval: timeout ?? challengeTimeout
            )
            guard status == GuestAttestationProtocol.challengeStatus else {
                Self.logger.notice("guest_attest_challenge_status status=\(status, privacy: .public)")
                return nil
            }
            return try GuestAttestationChallenge.parse(data: data)
        } catch is CancellationError {
            return nil
        } catch {
            Self.logger.notice("guest_attest_challenge_failed")
            return nil
        }
    }

    func attestGuestSession(deviceID: UUID) async -> GuestAttestationPayload? {
        let client = GuestAttestationClient(
            driver: appAttestDriver,
            challengeTimeout: challengeTimeout,
            attestTimeout: attestTimeout
        ) { [self] id in
            await self.fetchAttestationChallenge(deviceID: id)
        }
        return await client.attest(deviceID: deviceID)
    }

    func createSession(
        requestKind: GuestStartRequestKind,
        device: DeviceCredential,
        attestationToken: String? = nil,
        attestationProvider: String? = nil,
        attestationChallengeID: String? = nil,
        attestationKeyID: String? = nil
    ) async -> GuestStartOutcome {
        guard
            let payload = Self.makeCreateSessionPayload(
                requestKind: requestKind,
                device: device,
                attestationToken: attestationToken,
                attestationProvider: attestationProvider,
                attestationChallengeID: attestationChallengeID,
                attestationKeyID: attestationKeyID
            )
        else {
            return .groupRequiresFullSignIn
        }
        do {
            let (status, data) = try await postJSON(
                path: GuestProtocol.createSessionPath,
                body: try JSONSerialization.data(withJSONObject: payload),
                accessToken: nil,
                device: nil
            )
            let code = Self.parseErrorCode(from: data)
            if status == GuestProtocol.createSessionStatus {
                let record = try GuestSessionRecord.fromCreateResponse(data: data, device: device)
                return .started(record: record, peerProfile: record.peerProfile)
            }
            if status == GuestProtocol.createSessionDraftStatus,
                Self.parseStatusField(from: data) == "awaiting_inviter"
            {
                return .awaitingInviter
            }
            if status == 404, ["invite_unavailable", "person_not_found"].contains(code) {
                return .inviteUnavailable(code: code)
            }
            return .failed(code: code, status: status)
        } catch is CancellationError {
            return .failed(code: "cancelled", status: 0)
        } catch {
            Self.logger.notice(
                "guest_create_failed error=\(MessageVault.nonPIILogDescription(error), privacy: .public)")
            return .failed(code: "service_unavailable", status: 0)
        }
    }

    func refreshSession(_ record: GuestSessionRecord) async -> GuestRefreshOutcome {
        struct RefreshResponse: Decodable {
            let access_token: String
            let expires_at: String
            let guest_expires_at: String
        }
        do {
            let payload: [String: Any] = ["user_id": record.userID.uuidString.lowercased()]
            let (status, data) = try await postJSON(
                path: GuestProtocol.refreshSessionPath,
                body: try JSONSerialization.data(withJSONObject: payload),
                accessToken: nil,
                device: record.deviceCredential
            )
            let code = Self.parseErrorCode(from: data)
            if status == GuestProtocol.refreshSessionStatus {
                let decoded = try JSONDecoder().decode(RefreshResponse.self, from: data)
                guard !decoded.access_token.isEmpty, decoded.access_token.count <= 32_768 else {
                    return .failed(code: "invalid_response", status: status)
                }
                return .refreshed(
                    accessToken: decoded.access_token,
                    expiresAtISO: decoded.expires_at,
                    guestExpiresAtISO: decoded.guest_expires_at
                )
            }
            if status == 401, code == "guest_expired" {
                return .expired
            }
            if status == 403, code == "account_deleted" {
                return .accountDeleted
            }
            return .failed(code: code, status: status)
        } catch is CancellationError {
            return .failed(code: "cancelled", status: 0)
        } catch {
            return .failed(code: "service_unavailable", status: 0)
        }
    }

    func claimAccount(
        _ record: GuestSessionRecord,
        workOSCandidate: VipiSession,
        displayName: String? = nil,
        username: String? = nil
    ) async -> GuestClaimOutcome {
        var payload: [String: Any] = ["workos_access_token": workOSCandidate.accessToken]
        if let displayName = displayName?.trimmingCharacters(in: .whitespacesAndNewlines), !displayName.isEmpty {
            payload["display_name"] = displayName
        }
        if let username = username?.trimmingCharacters(in: .whitespacesAndNewlines), !username.isEmpty {
            payload["username"] = username
        }
        do {
            let (status, data) = try await postJSON(
                path: GuestProtocol.claimAccountPath,
                body: try JSONSerialization.data(withJSONObject: payload),
                accessToken: record.accessToken,
                device: record.deviceCredential
            )
            let code = Self.parseErrorCode(from: data)
            if status == GuestProtocol.claimAccountStatus {
                let (result, profile) = try GuestClaimResult.parse(data: data, expectedAccountID: record.userID)
                return .claimed(result: result, profile: profile)
            }
            if status == 409, ["account_already_exists", "account_exists_on_other_cell"].contains(code) {
                let rawHomeURL =
                    (try? JSONSerialization.jsonObject(with: data) as? [String: Any])?[
                        CellRoutingPolicy.jsonFieldHomePublicURL
                    ] as? String
                let homePublicURL = CellRoutingPolicy.resolvePinnedHomeCellURL(
                    candidate: rawHomeURL,
                    bootstrapBaseURL: endpoint.absoluteString
                )
                return .alreadyExists(
                    GuestClaimCollision(
                        candidateSession: workOSCandidate,
                        displayName: displayName,
                        username: username,
                        homePublicURL: homePublicURL
                    )
                )
            }
            if status == 401, code == "guest_expired" {
                return .expired
            }
            return .failed(code: code, status: status)
        } catch is CancellationError {
            return .failed(code: "cancelled", status: 0)
        } catch {
            return .failed(code: "service_unavailable", status: 0)
        }
    }

    private func postJSON(
        path: String,
        body: Data,
        accessToken: String?,
        device: DeviceCredential?,
        timeoutInterval: TimeInterval = 20
    ) async throws -> (Int, Data) {
        let session = await MainActor.run {
            ServiceClient.makeEphemeralSession(protocolClasses: protocolClasses)
        }
        defer { session.invalidateAndCancel() }
        let activeBase =
            endpoint == Self.defaultEndpoint
            ? CellRoutingStore.effectiveAPIBaseURL(bootstrapBaseURL: endpoint)
            : endpoint
        guard let url = URL(string: path, relativeTo: activeBase)?.absoluteURL else {
            throw ServiceFailure(status: 0, code: "invalid_request")
        }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.httpBody = body
        request.timeoutInterval = timeoutInterval
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        if let accessToken {
            request.setValue("Bearer " + accessToken, forHTTPHeaderField: "Authorization")
        }
        if let device {
            request.setValue(device.id.uuidString.lowercased(), forHTTPHeaderField: "X-Vipi-Device-ID")
            request.setValue(device.secret, forHTTPHeaderField: "X-Vipi-Device-Secret")
        }
        let (data, response) = try await BoundedHTTPClient.data(
            for: request,
            using: session,
            maxBytes: 131_072,
            overflowError: ServiceFailure(status: 0, code: "response_too_large"),
            invalidResponseError: ServiceFailure(status: 0, code: "invalid_response")
        )
        return (response.statusCode, data)
    }

    static func parseErrorCode(from data: Data) -> String {
        guard !data.isEmpty,
            let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
            let error = object["error"] as? String,
            !error.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        else {
            return "service_unavailable"
        }
        return error
    }

    private static func parseStatusField(from data: Data) -> String? {
        guard !data.isEmpty,
            let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else {
            return nil
        }
        return object["status"] as? String
    }
}

/// Vault helpers for guest session bootstrap and cap accounting.
/// Every `MessageVault` access runs through `VaultWorkRunner` + `VaultBackgroundGate`
/// abort guards (`KB-IOS-I15.1–I16.3`, `0xdead10cc`).
enum GuestVaultStore {
    static func seedGuestVault(
        record: GuestSessionRecord,
        peerProfile: ChatProfile,
        directory: URL? = nil,
        runner: VaultWorkRunner = VaultWorkRunner(),
        backgroundGate: VaultBackgroundGate = VaultBackgroundGate()
    ) async throws {
        guard !backgroundGate.isInBackground else { throw CancellationError() }
        let generation = runner.currentGeneration
        let deviceBytes = try JSONEncoder().encode(record.deviceCredential)
        let registeredBytes = Data(record.deviceID.uuidString.lowercased().utf8)
        let peerBytes = try JSONEncoder().encode(peerProfile)
        let originBytes = Data(record.origin.rawValue.utf8)
        let allowedPeerBytes = Data(record.allowedPeerID.uuidString.lowercased().utf8)
        let peerKey = peerProfile.id.uuidString.lowercased()
        let accountID = record.userID

        try await runner.run(expectedGeneration: generation) {
            guard !backgroundGate.isInBackground else { throw CancellationError() }
            let vault = try MessageVault(account: accountID, directory: directory)
            defer { try? vault.close() }
            try vault.transaction(shouldAbort: { backgroundGate.isInBackground }) {
                guard !runner.isClosed, runner.currentGeneration == generation, !backgroundGate.isInBackground else {
                    throw CancellationError()
                }
                try vault.put("local", "service-device", deviceBytes)
                try vault.put("local", "registered-device", registeredBytes)
                try vault.put("local", GuestProtocol.vaultOriginKey, originBytes)
                try vault.put("local", GuestProtocol.vaultAllowedPeerKey, allowedPeerBytes)
                try vault.put("contact", peerKey, peerBytes)
                try MessageRequests.markAcceptedInTransaction(vault, peer: peerProfile.id)
                try ConversationHistory.ensureThread(vault, peer: peerProfile.id)
            }
        }
    }

    static func countNonFailedOutgoingMessages(in vault: MessageVault, peer: UUID) throws -> Int {
        let decoder = JSONDecoder()
        var counted = Set<UUID>()
        for idKey in try vault.ids("draft") {
            guard let bytes = try vault.get("draft", idKey),
                let draft = try? decoder.decode(DraftChat.self, from: bytes),
                draft.recipient == peer,
                draft.state != "failed",
                draft.state != "expired",
                draft.state != "cancelled",
                !MessageJournal.isSilentControlMessage(
                    features: draft.features,
                    collabObj: draft.collabObj,
                    callMe: draft.callMe,
                    callSignal: draft.callSignal
                )
            else { continue }
            counted.insert(draft.id)
        }
        for idKey in try vault.ids("outgoing") {
            guard let bytes = try vault.get("outgoing", idKey),
                let stored = try? decoder.decode(StoredChat.self, from: bytes),
                stored.envelope.recipient == peer,
                stored.state != "failed",
                stored.state != "expired",
                stored.state != "cancelled",
                !MessageJournal.isSilentControlMessage(
                    features: stored.features,
                    collabObj: stored.collabObj,
                    callMe: stored.callMe,
                    callSignal: stored.callSignal,
                    ignoredReactionEvent: stored.ignoredReactionEvent == true
                )
            else { continue }
            counted.insert(stored.envelope.id)
        }
        return counted.count
    }

    static func countNonFailedOutgoingMessagesAsync(
        vault: MessageVault,
        peer: UUID,
        runner: VaultWorkRunner,
        backgroundGate: VaultBackgroundGate
    ) async -> Int? {
        guard !backgroundGate.isInBackground else { return nil }
        let generation = runner.currentGeneration
        return try? await runner.run(expectedGeneration: generation) {
            guard !backgroundGate.isInBackground else { throw CancellationError() }
            return try vault.readTransaction(shouldAbort: { backgroundGate.isInBackground }) {
                try countNonFailedOutgoingMessages(in: vault, peer: peer)
            }
        }
    }

    @MainActor static func eraseGuestAccountData(
        account: UUID,
        userID: String,
        sharedRoot: URL? = NotificationAccess.root,
        legacyRoot: URL = NotificationAccess.legacyRoot,
        defaults: UserDefaults = .standard,
        deleteKeychain: @MainActor (String) -> Void = KeychainStore.delete(account:),
        reminderCenter: any LocalReminderNotificationCenter = SystemLocalReminderNotificationCenter()
    ) async {
        // Bump purge epochs, stop playback, and detach push without touching global
        // user preferences (`knownLanguage`, `targetLanguage`, `immersionMode`,
        // `onboardingStep`, or shared `MessageSpeechCache`).
        VoiceTranscriptCoordinator.bumpPurgeEpochSync()
        ChatMediaDrawerThumbnailCache.bumpPurgeEpochSync()
        LocalPhotoVision.bumpPurgeEpochSync()
        VoiceNotePlaybackController.stopAll()
        PushNotifications.shared.detach(forcePushKitDetach: true)
        PushNotifications.shared.clearInboxPresentation()

        let accountKey = account.uuidString.lowercased()
        deleteKeychain("messages-" + accountKey)
        deleteKeychain("messages-initializing-" + accountKey)
        deleteKeychain("notification-store-location-" + accountKey)
        deleteKeychain("pending-identity-link")
        deleteKeychain(GuestProtocol.keychainAccount)
        deleteKeychain("profile-" + userID)
        if let grant = try? NotificationAccess.grant(), grant.account == account {
            try? NotificationAccess.revoke()
        }
        for root in [legacyRoot, sharedRoot].compactMap({ $0 }) {
            let folder = root.appendingPathComponent(accountKey, isDirectory: true)
            if FileManager.default.fileExists(atPath: folder.path) {
                try? FileManager.default.removeItem(at: folder)
            }
        }
        try? HistoryBackupStore.erasePrivateFiles(account: account)
        try? AttachmentRepository.eraseFiles(account: account)
        ShareInboxStore.wipeAll()
        ShareDirectDonations.deleteAllDonations()
        defaults.removeObject(forKey: "notifications-enabled-" + accountKey)
        ConversationImmersion.evictActiveMemoryCaches()
        await VoiceTranscriptCoordinator.shared.evictStaleForEpoch()
        await ChatMediaDrawerThumbnailCache.shared.evictStaleForEpoch()
        await LocalPhotoVision.shared.evictStaleForEpoch()
        await MessageReminderScheduler.cancelAll(forAccount: account, center: reminderCenter)
        await CallMeSnoozeScheduler.cancelAll(forAccount: account, center: reminderCenter)
    }

    static func readGuestMetadataAsync(
        vault: MessageVault,
        runner: VaultWorkRunner,
        backgroundGate: VaultBackgroundGate
    ) async -> (origin: GuestOrigin?, allowedPeerID: UUID?)? {
        guard !backgroundGate.isInBackground else { return nil }
        let generation = runner.currentGeneration
        return try? await runner.run(expectedGeneration: generation) {
            guard !backgroundGate.isInBackground else { throw CancellationError() }
            return try vault.readTransaction(shouldAbort: { backgroundGate.isInBackground }) {
                let origin = (try vault.get("local", GuestProtocol.vaultOriginKey)).flatMap {
                    GuestOrigin(rawValue: String(decoding: $0, as: UTF8.self))
                }
                let allowedPeer = (try vault.get("local", GuestProtocol.vaultAllowedPeerKey)).flatMap {
                    UUID(uuidString: String(decoding: $0, as: UTF8.self))
                }
                return (origin, allowedPeer)
            }
        }
    }
}
