import Foundation

/// Authentication method observed when establishing a Vipi session.
public enum SignInAuthMethod: String, Codable, Sendable, Equatable, CaseIterable {
    case apple = "AppleOAuth"
    case google = "GoogleOAuth"
    case email = "authkit"

    /// Resolves the effective auth method from the provider reported by WorkOS
    /// (`authentication_method`) with fallback to the provider requested at launch.
    public static func resolve(
        reportedMethod: String?,
        requestedProvider: String?
    ) -> SignInAuthMethod? {
        if let reported = classify(reportedMethod) {
            return reported
        }
        return classify(requestedProvider)
    }

    private static func classify(_ raw: String?) -> SignInAuthMethod? {
        guard let value = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !value.isEmpty else {
            return nil
        }
        switch value.lowercased() {
        case "appleoauth", "apple":
            return .apple
        case "googleoauth", "google":
            return .google
        case "authkit", "magicauth", "email", "password", "passkey":
            return .email
        default:
            return nil
        }
    }
}

/// Pure decision and display-name derivation policy for post-sign-in profile setup.
///
/// Enforces App Store Guideline 4 (Sign in with Apple): users who authenticate with
/// Apple are never blocked on a mandatory post-sign-in name or email form.
public enum SignInProfilePolicy: Sendable {
    public static let maximumDisplayNameScalars = 80
    public static let defaultFallbackDisplayName = "Vipi Member"

    /// Whether a `profile_required` response after sign-in must be provisioned
    /// automatically without prompting the user for a name or email address.
    public static func shouldAutoProvisionProfile(method: SignInAuthMethod?) -> Bool {
        method == .apple
    }

    /// Extracts and sanitizes a display name from OAuth / Authentication Services
    /// user claims (`firstName`, `lastName`, `fullName`). Never uses an email address.
    public static func extractDisplayName(
        firstName: String?,
        lastName: String?,
        fullName: String? = nil
    ) -> String? {
        let first = sanitizeDisplayName(firstName)
        let last = sanitizeDisplayName(lastName)
        switch (first, last) {
        case (let f?, let l?):
            return sanitizeDisplayName("\(f) \(l)")
        case (let f?, nil):
            return f
        case (nil, let l?):
            return l
        case (nil, nil):
            return sanitizeDisplayName(fullName)
        }
    }

    /// Sanitizes a display name for the `/v1/me` contract: maps whitespace and
    /// newlines to spaces, strips all Unicode `C*` scalars (control, format such as
    /// ZWJ/LRM, surrogate, private-use such as U+F8FF, and unassigned), rejects raw
    /// email addresses (including Apple Private Relay addresses), and bounds length
    /// to `<= 80` Unicode scalars without splitting extended grapheme clusters.
    public static func sanitizeDisplayName(_ raw: String?) -> String? {
        guard let raw else { return nil }
        let scalars = raw.unicodeScalars.compactMap { scalar -> UnicodeScalar? in
            if CharacterSet.newlines.contains(scalar) || CharacterSet.whitespaces.contains(scalar) {
                return " "
            }
            if isDisallowedScalar(scalar) {
                return nil
            }
            return scalar
        }
        let collapsed = String(String.UnicodeScalarView(scalars))
            .split(whereSeparator: { $0 == " " })
            .joined(separator: " ")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard !collapsed.isEmpty, !looksLikeEmailAddress(collapsed) else { return nil }
        if collapsed.unicodeScalars.count <= maximumDisplayNameScalars {
            return collapsed
        }
        var truncated = ""
        var scalarCount = 0
        for character in collapsed {
            let nextCount = character.unicodeScalars.count
            if scalarCount + nextCount > maximumDisplayNameScalars { break }
            truncated.append(character)
            scalarCount += nextCount
        }
        let trimmed = truncated.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? nil : trimmed
    }

    /// Resolves the display name for automatic profile creation after Sign in with
    /// Apple: prefers the sanitized Apple-provided name, otherwise derives a friendly
    /// zero-PII display name from the generated handle (`calm_otter_48291` -> `"Calm Otter"`).
    public static func resolveAutomaticDisplayName(
        preferredName: String?,
        generatedUsername: String
    ) -> String {
        if let preferred = sanitizeDisplayName(preferredName) {
            return preferred
        }
        return fallbackDisplayName(forUsername: generatedUsername)
    }

    /// Derives a friendly, ASCII-safe display name from a generated handle
    /// (`adjective_noun_12345` -> `"Adjective Noun"`), or falls back to `"Vipi Member"`.
    public static func fallbackDisplayName(forUsername username: String) -> String {
        let normalized = username.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let parts = normalized.split(separator: "_")
        if parts.count >= 2 {
            let words = parts.prefix(2).filter { part in
                !part.isEmpty && part.unicodeScalars.allSatisfy { ("a"..."z").contains($0) }
            }
            if words.count == 2 {
                let candidate = words.map { word in
                    word.prefix(1).uppercased() + String(word.dropFirst())
                }.joined(separator: " ")
                if let clean = sanitizeDisplayName(candidate) {
                    return clean
                }
            }
        }
        return defaultFallbackDisplayName
    }

    private static func isDisallowedScalar(_ scalar: UnicodeScalar) -> Bool {
        switch scalar.properties.generalCategory {
        case .control, .format, .surrogate, .privateUse, .unassigned:
            return true
        default:
            return false
        }
    }

    private static func looksLikeEmailAddress(_ value: String) -> Bool {
        guard value.firstIndex(of: " ") == nil, let at = value.firstIndex(of: "@") else { return false }
        let local = value[..<at]
        let domain = value[value.index(after: at)...]
        return !local.isEmpty && domain.firstIndex(of: ".") != nil && !domain.hasPrefix(".") && !domain.hasSuffix(".")
    }
}
