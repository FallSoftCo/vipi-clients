import Foundation
import VipiCore

enum MagicAuthStartResult: Sendable {
    case codeSent
    case fallbackToBrowser
    case failed
}

extension AuthenticationManager {
    private static let emailPattern = "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"
    private static let codePattern = "^\\d{6}$"

    func requestMagicAuthCode(
        email: String, protocolClasses: [AnyClass]? = nil
    ) async -> MagicAuthStartResult {
        guard !busy else { return .failed }
        let normalized = email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard normalized.range(of: Self.emailPattern, options: .regularExpression) != nil else {
            errorMessage = String(localized: "Enter a valid email address.")
            return .failed
        }
        setAuthBusy(true)
        errorMessage = nil
        defer { setAuthBusy(false) }
        do {
            try await ServiceClient.startMagicAuth(email: normalized, protocolClasses: protocolClasses)
            return .codeSent
        } catch is CancellationError {
            return .failed
        } catch let failure as ServiceFailure {
            switch failure.code {
            case "magic_auth_unavailable":
                return .fallbackToBrowser
            case "invalid_email":
                errorMessage = String(localized: "Enter a valid email address.")
            default:
                errorMessage =
                    VipiErrorCopy.message(for: failure, context: .auth)
                    ?? String(localized: "We couldn’t finish signing in. Please try again.")
            }
            return .failed
        } catch {
            errorMessage = String(localized: "We couldn’t finish signing in. Please try again.")
            return .failed
        }
    }

    func verifyMagicAuthCode(
        email: String, code: String, expectedUser: String? = nil,
        claimingGuest: Bool = false, protocolClasses: [AnyClass]? = nil
    ) async -> Bool {
        guard !busy else { return false }
        let normalizedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let normalizedCode = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard normalizedEmail.range(of: Self.emailPattern, options: .regularExpression) != nil else {
            errorMessage = String(localized: "Enter a valid email address.")
            return false
        }
        guard normalizedCode.range(of: Self.codePattern, options: .regularExpression) != nil else {
            errorMessage = String(localized: "That code didn’t work or expired. Try again.")
            return false
        }
        setAuthBusy(true)
        errorMessage = nil
        let started = currentSessionGeneration()
        defer { setAuthBusy(false) }
        do {
            let result = try await ServiceClient.verifyMagicAuth(
                email: normalizedEmail, code: normalizedCode, protocolClasses: protocolClasses)
            let suggestedName = SignInProfilePolicy.extractDisplayName(
                firstName: result.first_name,
                lastName: result.last_name,
                fullName: result.name ?? result.display_name
            )
            if claimingGuest || (isGuest && expectedUser == nil) {
                let authority = try IdentityAuthority.configured(result.client_id)
                let candidate = VipiSession(
                    userID: result.user_id,
                    accessToken: result.access_token,
                    refreshToken: result.refresh_token,
                    authority: authority,
                    signInMethod: .email,
                    suggestedDisplayName: suggestedName,
                    lastRefreshAt: currentDate()
                )
                let outcome = await claimGuest(with: candidate)
                if case .claimed = outcome { return true }
                return false
            }
            return try commitVerifiedSession(
                userID: result.user_id,
                accessToken: result.access_token,
                refreshToken: result.refresh_token,
                clientID: result.client_id,
                expectedUser: expectedUser ?? session?.userID,
                startedGeneration: started,
                signInMethod: .email,
                suggestedDisplayName: suggestedName)
        } catch is CancellationError {
            return false
        } catch let failure as ServiceFailure {
            switch failure.code {
            case "invalid_magic_code", "invalid_request":
                errorMessage = String(localized: "That code didn’t work or expired. Try again.")
            default:
                errorMessage =
                    VipiErrorCopy.message(for: failure, context: .auth)
                    ?? String(localized: "We couldn’t finish signing in. Please try again.")
            }
            return false
        } catch {
            errorMessage = String(localized: "We couldn’t finish signing in. Please try again.")
            return false
        }
    }
}
