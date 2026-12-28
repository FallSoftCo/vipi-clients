import Foundation
import UIKit
import VipiCore

extension AuthenticationManager {
    func loadStoredGuestSession() -> GuestSessionRecord? {
        guard let data = try? readKeychain(GuestProtocol.keychainAccount) else { return nil }
        return try? JSONDecoder().decode(GuestSessionRecord.self, from: data)
    }

    @discardableResult
    func startGuestSession(
        pendingInvitation: InvitationContinuation?,
        invitationUsername: String?,
        attestationToken: String? = nil,
        attestationProvider: String? = nil,
        attestationChallengeID: String? = nil,
        attestationKeyID: String? = nil,
        forceOrganic: Bool = false
    ) async -> GuestStartOutcome {
        let requestKind: GuestStartRequestKind =
            forceOrganic
            ? .organic
            : resolveGuestStartRequest(
                pendingInvitation: pendingInvitation,
                invitationUsername: invitationUsername
            )
        if requestKind == .groupInviteRequiresSignIn {
            setGuestFlowState(.groupRequiresSignIn)
            errorMessage = nil
            return .groupRequiresFullSignIn
        }
        guard !busy else { return .failed(code: "busy", status: 0) }
        setAuthBusy(true)
        errorMessage = nil
        setGuestFlowState(.starting)
        defer { setAuthBusy(false) }

        let device: DeviceCredential
        do {
            device = try DeviceCredential.generate()
        } catch {
            setGuestFlowState(.failed(code: "service_unavailable", status: 0))
            errorMessage = String(localized: "We couldn’t start a chat right now. Please try again.")
            return .failed(code: "service_unavailable", status: 0)
        }

        let resolved = await resolveGuestAttestation(
            deviceID: device.id,
            attestationToken: attestationToken,
            attestationProvider: attestationProvider,
            attestationChallengeID: attestationChallengeID,
            attestationKeyID: attestationKeyID
        )
        if Task.isCancelled {
            setGuestFlowState(.idle)
            return .failed(code: "cancelled", status: 0)
        }

        let outcome = await guestAPI.createSession(
            requestKind: requestKind,
            device: device,
            attestationToken: resolved.token,
            attestationProvider: resolved.provider,
            attestationChallengeID: resolved.challengeID,
            attestationKeyID: resolved.keyID
        )
        switch outcome {
        case .started(let record, let peerProfile):
            let seedGate = VaultBackgroundGate()
            seedGate.isInBackground = (UIApplication.shared.applicationState == .background)
            let bgObserver = NotificationCenter.default.addObserver(
                forName: UIApplication.didEnterBackgroundNotification,
                object: nil,
                queue: .main
            ) { _ in
                seedGate.isInBackground = true
            }
            defer { NotificationCenter.default.removeObserver(bgObserver) }
            do {
                try await GuestVaultStore.seedGuestVault(
                    record: record,
                    peerProfile: peerProfile,
                    directory: guestVaultDirectoryOverride(),
                    backgroundGate: seedGate
                )
                try saveKeychain(JSONEncoder().encode(record), account: GuestProtocol.keychainAccount)
                try saveKeychain(JSONEncoder().encode(record.ownProfile), account: "profile-" + record.subject)
                let vipiSession = record.toVipiSession(refreshedAt: currentDate())
                try saveKeychain(JSONEncoder().encode(vipiSession), account: "session")
                commitNewGuestSession(record: record, session: vipiSession)
            } catch {
                deleteKeychain(GuestProtocol.keychainAccount)
                deleteKeychain("profile-" + record.subject)
                deleteKeychain("session")
                setGuestFlowState(.failed(code: "service_unavailable", status: 0))
                errorMessage = String(localized: "We couldn’t start a chat right now. Please try again.")
                return .failed(code: "service_unavailable", status: 0)
            }
            return outcome

        case .awaitingInviter:
            let token: String?
            if case .inviteToken(let raw) = requestKind { token = raw } else { token = nil }
            setGuestFlowState(.awaitingInviter(token: token))
            return outcome

        case .inviteUnavailable(let code):
            setGuestFlowState(.inviteUnavailable(code: code))
            return outcome

        case .groupRequiresFullSignIn:
            setGuestFlowState(.groupRequiresSignIn)
            return outcome

        case .failed(let code, let status):
            if code == "cancelled" {
                setGuestFlowState(.idle)
                return outcome
            }
            setGuestFlowState(.failed(code: code, status: status))
            errorMessage =
                VipiErrorCopy.message(for: ServiceFailure(status: status, code: code), context: .auth)
                ?? String(localized: "We couldn’t start a chat right now. Please try again.")
            return outcome
        }
    }

    private func resolveGuestAttestation(
        deviceID: UUID,
        attestationToken: String?,
        attestationProvider: String?,
        attestationChallengeID: String?,
        attestationKeyID: String?
    ) async -> (token: String?, provider: String?, challengeID: String?, keyID: String?) {
        let hasExplicit = [attestationToken, attestationProvider, attestationChallengeID, attestationKeyID].contains {
            guard let value = $0?.trimmingCharacters(in: .whitespacesAndNewlines) else { return false }
            return !value.isEmpty
        }
        if hasExplicit {
            return (attestationToken, attestationProvider, attestationChallengeID, attestationKeyID)
        }
        guard let attested = await guestAPI.attestGuestSession(deviceID: deviceID) else {
            return (nil, nil, nil, nil)
        }
        return (attested.token, attested.provider, attested.challengeID, attested.keyID)
    }

    func clearGuestFlowState() {
        setGuestFlowState(.idle)
        errorMessage = nil
    }

    func applyGuestMeUpdate(_ profile: AuthenticatedChatProfile) {
        guard let current = guestSession,
            let updated = current.applyingMeFields(profile)
        else { return }
        setGuestSession(updated)
        if let encoded = try? JSONEncoder().encode(updated) {
            try? saveKeychain(encoded, account: GuestProtocol.keychainAccount)
        }
    }

    func markGuestCapReached(count: Int? = nil) {
        guard var current = guestSession else { return }
        let targetCount = max(current.outboundCap, count ?? current.outboundCap)
        current.outboundCount = targetCount
        setGuestSession(current)
        if let encoded = try? JSONEncoder().encode(current) {
            try? saveKeychain(encoded, account: GuestProtocol.keychainAccount)
        }
    }

    func markGuestExpired(expectedUserID: String? = nil) {
        guard isGuest, expectedUserID == nil || session?.userID == expectedUserID else { return }
        setGuestFlowState(.expired)
        markRefreshSignInRequired()
    }

    func markGuestAccountDeleted(expectedUserID: String? = nil) {
        guard isGuest, expectedUserID == nil || session?.userID == expectedUserID else { return }
        setGuestFlowState(.accountDeleted)
        markRefreshSignInRequired()
    }

    func applyGuestRefreshedToken(
        accessToken: String,
        expiresAtISO: String,
        guestExpiresAtISO: String,
        refreshedAt: Date
    ) throws -> VipiSession {
        guard var record = guestSession else {
            throw SessionFailure.guestExpired
        }
        record.accessToken = accessToken
        record.accessExpiresAtISO = expiresAtISO
        record.expiresAtISO = guestExpiresAtISO
        let updatedSession = record.toVipiSession(refreshedAt: refreshedAt)
        try saveKeychain(JSONEncoder().encode(record), account: GuestProtocol.keychainAccount)
        try saveKeychain(JSONEncoder().encode(updatedSession), account: "session")
        setGuestSession(record)
        return updatedSession
    }

    private func executeClaimAttempt(
        record: GuestSessionRecord,
        workOSCandidate: VipiSession,
        displayName: String?,
        username: String?
    ) async -> GuestClaimOutcome {
        let freshToken: String
        do {
            freshToken = try await accessToken(for: record.subject, rejected: nil)
        } catch let failure as SessionFailure {
            return mapClaimRefreshFailure(failure, subject: record.subject)
        } catch let failure as ServiceFailure {
            return .failed(code: failure.code, status: failure.status)
        } catch {
            return .failed(code: "service_unavailable", status: 0)
        }
        guard var activeRecord = guestSession, session?.userID == activeRecord.subject else { return .expired }
        activeRecord.accessToken = freshToken
        let firstOutcome = await guestAPI.claimAccount(
            activeRecord,
            workOSCandidate: workOSCandidate,
            displayName: displayName,
            username: username
        )
        guard case .failed(code: "sign_in_required", status: 401) = firstOutcome else {
            return firstOutcome
        }
        do {
            let retryToken = try await accessToken(for: activeRecord.subject, rejected: freshToken)
            guard var refreshed = guestSession, session?.userID == refreshed.subject else { return .expired }
            refreshed.accessToken = retryToken
            return await guestAPI.claimAccount(
                refreshed,
                workOSCandidate: workOSCandidate,
                displayName: displayName,
                username: username
            )
        } catch let failure as SessionFailure {
            return mapClaimRefreshFailure(failure, subject: activeRecord.subject)
        } catch {
            // Preserve the original 401 sign_in_required outcome on transient retry refresh errors.
            _ = error
            return firstOutcome
        }
    }

    private func mapClaimRefreshFailure(_ failure: SessionFailure, subject: String) -> GuestClaimOutcome {
        if failure == .guestExpired {
            markGuestExpired(expectedUserID: subject)
            return .expired
        }
        if failure == .accountDeleted {
            markGuestAccountDeleted(expectedUserID: subject)
            return .failed(code: "account_deleted", status: 403)
        }
        return .failed(code: "sign_in_required", status: 401)
    }

    private func finalizeClaimedGuest(
        record: GuestSessionRecord,
        result: GuestClaimResult,
        claimedProfile: AuthenticatedChatProfile,
        workOSCandidate: VipiSession
    ) -> GuestClaimOutcome {
        do {
            let isDeveloperPeer =
                record.allowedPeerUsername.caseInsensitiveCompare(GuestProtocol.defaultPeerUsername)
                == .orderedSame
            let shouldPromptDeveloper = result.promptAddDeveloper && record.origin == .invite && !isDeveloperPeer
            let finalSession = VipiSession(
                userID: workOSCandidate.userID,
                accessToken: workOSCandidate.accessToken,
                refreshToken: workOSCandidate.refreshToken,
                authority: workOSCandidate.authority,
                signInMethod: workOSCandidate.signInMethod,
                suggestedDisplayName: workOSCandidate.suggestedDisplayName,
                lastRefreshAt: currentDate()
            )
            try saveKeychain(
                JSONEncoder().encode(claimedProfile.profile),
                account: "profile-" + finalSession.userID
            )
            try saveKeychain(JSONEncoder().encode(finalSession), account: "session")
            deleteKeychain(GuestProtocol.keychainAccount)
            deleteKeychain("profile-" + record.subject)
            commitClaimedGuestTransition(
                claimedSession: finalSession,
                keepOpenPeerID: record.allowedPeerID,
                promptAddDeveloper: shouldPromptDeveloper
            )
            return .claimed(result: result, profile: claimedProfile)
        } catch {
            errorMessage = String(localized: "We couldn’t finish saving your account. Please try again.")
            return .failed(code: "service_unavailable", status: 0)
        }
    }

    /// Claims the active guest account in place onto the exact same `user_id` UUID,
    /// `device_id`, `MessageVault`, and `libsignal` identity keys.
    func claimGuest(
        with workOSCandidate: VipiSession,
        displayName: String? = nil,
        username: String? = nil
    ) async -> GuestClaimOutcome {
        guard let record = guestSession, session?.userID == record.subject else {
            return .expired
        }
        guard workOSCandidate.authority != .vipiGuest, workOSCandidate.userID.hasPrefix("user_"),
            !workOSCandidate.accessToken.isEmpty
        else {
            errorMessage = String(localized: "We couldn’t finish saving your account. Please try again.")
            return .failed(code: "sign_in_required", status: 401)
        }
        let wasAlreadyBusy = busy
        if !wasAlreadyBusy { setAuthBusy(true) }
        defer { if !wasAlreadyBusy { setAuthBusy(false) } }
        errorMessage = nil

        let outcome = await executeClaimAttempt(
            record: record,
            workOSCandidate: workOSCandidate,
            displayName: displayName,
            username: username
        )
        switch outcome {
        case .claimed(let result, let claimedProfile):
            return finalizeClaimedGuest(
                record: record,
                result: result,
                claimedProfile: claimedProfile,
                workOSCandidate: workOSCandidate
            )
        case .alreadyExists(let collision):
            setPendingGuestClaimCollision(collision)
            return .alreadyExists(collision)
        case .expired:
            markGuestExpired(expectedUserID: record.subject)
            errorMessage =
                VipiErrorCopy.message(for: ServiceFailure(status: 401, code: "guest_expired"), context: .auth)
            return .expired
        case .failed(let code, let status):
            errorMessage =
                VipiErrorCopy.message(for: ServiceFailure(status: status, code: code), context: .auth)
                ?? String(localized: "We couldn’t finish saving your account. Please try again.")
            return .failed(code: code, status: status)
        }
    }

    /// Collision path 1: discard/erase the guest session & local guest vault,
    /// then commit the verified existing WorkOS session.
    /// Accepts an explicit `collision` snapshot captured synchronously before sheet
    /// dismissal so SwiftUI's `.sheet(item:)` clearing `pendingGuestClaimCollision = nil`
    /// can never silently drop the switch.
    func resolveCollisionSignInToExisting(
        collision capturedCollision: GuestClaimCollision? = nil,
        closeChat: (() throws -> Void)? = nil,
        eraseLocalVault: ((DeletionRecord) async throws -> Void)? = nil
    ) async -> Bool {
        guard let collision = capturedCollision ?? pendingGuestClaimCollision else { return false }
        setPendingGuestClaimCollision(nil)
        let guestRecord = guestSession
        setAuthBusy(true)
        defer { setAuthBusy(false) }
        let effectiveClose = closeChat ?? onCloseActiveChat
        try? effectiveClose?()
        if let guestRecord {
            if let eraseLocalVault {
                let syntheticRecord = DeletionRecord(
                    account: guestRecord.userID,
                    userID: guestRecord.subject,
                    secret: "",
                    createdAt: currentDate(),
                    phase: .completed,
                    localErased: false
                )
                try? await eraseLocalVault(syntheticRecord)
            } else {
                await GuestVaultStore.eraseGuestAccountData(
                    account: guestRecord.userID,
                    userID: guestRecord.subject,
                    deleteKeychain: { self.deleteKeychain($0) }
                )
            }
            deleteKeychain(GuestProtocol.keychainAccount)
            deleteKeychain("profile-" + guestRecord.subject)
        }
        let candidate = collision.candidateSession
        do {
            try saveKeychain(JSONEncoder().encode(candidate), account: "session")
            commitExistingAccountAfterCollision(candidate)
            if let homePublicURL = collision.homePublicURL {
                _ = CellRoutingStore.savePinnedHomeCellURL(homePublicURL)
            }
            return true
        } catch {
            errorMessage = String(localized: "We couldn’t finish signing in. Please try again.")
            return false
        }
    }

    /// Collision path 2: keep the guest session & conversation intact and reopen
    /// sign-in with `max_age=0` and NO `login_hint`.
    func resolveCollisionUseAnotherEmail(
        provider: SignInProvider = .email,
        launchBrowser: Bool = true
    ) {
        setPendingGuestClaimCollision(nil)
        errorMessage = nil
        if launchBrowser {
            signIn(expectedUser: nil, provider: provider, claimingGuest: true, clearLoginHint: true)
        }
    }
}
