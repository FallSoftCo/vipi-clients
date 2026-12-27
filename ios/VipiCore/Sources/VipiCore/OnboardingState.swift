import Foundation

/// Canonical server-driven account onboarding state returned by `GET /v1/me`,
/// `POST /v1/guest/claim`, and `POST /v1/me/complete-identity`.
///
/// Routing is driven strictly by this enum—never by display-name or username heuristics.
public enum OnboardingState: String, Codable, Equatable, Hashable, Sendable, CaseIterable {
    case guest = "GUEST"
    case identityRequired = "IDENTITY_REQUIRED"
    case active = "ACTIVE"

    public var requiresIdentitySetup: Bool {
        self == .identityRequired
    }

    /// Resolves the onboarding state from the wire field, with backward-compatible
    /// fallback for older servers that omit `onboarding_state`:
    /// `if isGuest -> .guest else .active`.
    public static func resolve(raw: String?, isGuest: Bool) -> OnboardingState {
        if let trimmed = raw?.trimmingCharacters(in: .whitespacesAndNewlines),
            let parsed = OnboardingState(rawValue: trimmed)
        {
            return parsed
        }
        return isGuest ? .guest : .active
    }
}

/// Reasons returned by `GET /v1/me/username-availability?username=...`.
public enum UsernameAvailabilityReason: String, Codable, Equatable, Hashable, Sendable, CaseIterable {
    case ok
    case invalid
    case reserved
    case taken

    public static func fromWire(_ raw: String?) -> UsernameAvailabilityReason {
        guard let normalized = raw?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased(),
            let parsed = UsernameAvailabilityReason(rawValue: normalized)
        else {
            return .invalid
        }
        return parsed
    }
}

public struct UsernameAvailabilityResult: Equatable, Hashable, Sendable, Decodable {
    public let available: Bool
    public let reason: UsernameAvailabilityReason

    public init(available: Bool, reason: UsernameAvailabilityReason) {
        self.available = available
        self.reason = reason
    }

    private enum CodingKeys: String, CodingKey {
        case available, reason
    }

    public init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        available = try container.decode(Bool.self, forKey: .available)
        let rawReason = try container.decodeIfPresent(String.self, forKey: .reason)
        reason = UsernameAvailabilityReason.fromWire(rawReason)
    }
}

public enum DisplayNameValidation: Equatable, Sendable {
    case valid(String)
    case empty
    case tooLong(count: Int, max: Int)
}

/// Pure identity onboarding, display-name validation/prefill, and peer contact TTL policies
/// shared with `VipiCoreTests` and mirrored 1:1 with Android `IdentityOnboardingPolicy`.
public enum IdentityOnboardingPolicy: Sendable {
    public static let maximumDisplayNameScalars = SignInProfilePolicy.maximumDisplayNameScalars
    public static let peerContactStaleTTLMs: Int64 = 24 * 60 * 60 * 1_000

    /// Exact prefill rule for unified Identity Setup:
    /// 1. Provider-supplied display name (Apple / Google / WorkOS) if non-blank & sanitized, OR
    /// 2. Suggested handle reformatted into a clean human name (`cedar_brook` -> `"Cedar Brook"`).
    public static func resolveIdentitySetupDisplayName(
        providerSuggestedName: String?,
        suggestedHandle: String
    ) -> String {
        if let preferred = SignInProfilePolicy.sanitizeDisplayName(providerSuggestedName) {
            return preferred
        }
        return displayNameFromHandle(suggestedHandle)
    }

    /// Converts a suggested handle into a clean human-readable display name:
    /// `cedar_brook_48291` -> `"Cedar Brook"`, `cedar_brook` -> `"Cedar Brook"`.
    public static func displayNameFromHandle(_ handle: String) -> String {
        let normalized = handle.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        let stripped = normalized.hasPrefix("@") ? String(normalized.dropFirst()) : normalized
        let words = stripped.split(separator: "_")
            .filter { part in
                part.count >= 2 && part.unicodeScalars.allSatisfy { ("a"..."z").contains($0) }
            }
            .prefix(2)
        if !words.isEmpty {
            let candidate = words.map { word in
                word.prefix(1).uppercased() + String(word.dropFirst())
            }.joined(separator: " ")
            if let clean = SignInProfilePolicy.sanitizeDisplayName(candidate) {
                return clean
            }
        }
        return SignInProfilePolicy.defaultFallbackDisplayName
    }

    /// Validates user-edited display names (1..80 trimmed Unicode scalars).
    public static func validateDisplayName(_ raw: String) -> DisplayNameValidation {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return .empty }
        let count = trimmed.unicodeScalars.count
        if count > maximumDisplayNameScalars {
            return .tooLong(count: count, max: maximumDisplayNameScalars)
        }
        return .valid(trimmed)
    }

    /// Bounded 24-hour stale-while-revalidate predicate for cached peer contact records.
    public static func isPeerContactStale(
        lastFetchedAtMs: Int64?,
        nowMs: Int64,
        ttlMs: Int64 = peerContactStaleTTLMs
    ) -> Bool {
        guard let lastFetchedAtMs, lastFetchedAtMs > 0 else { return true }
        return (nowMs - lastFetchedAtMs) >= ttlMs
    }

    /// Whether a cached or freshly fetched peer profile has valid display metadata.
    public static func isValidPeerProfile(username: String, displayName: String) -> Bool {
        guard username.range(of: "^[a-z][a-z0-9_]{2,23}$", options: .regularExpression) != nil else {
            return false
        }
        let trimmed = displayName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.unicodeScalars.count <= maximumDisplayNameScalars else {
            return false
        }
        return !trimmed.unicodeScalars.contains(where: { CharacterSet.controlCharacters.contains($0) })
    }
}
