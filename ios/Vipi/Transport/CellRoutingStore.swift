import Foundation
import VipiCore

/// App Group shared persistence and strict re-validation for the account's public home-cell origin
/// (`https://{ash,eu,ap}.api.mambovipi.app`).
///
/// Security invariants:
/// - Lives in `Transport` (lower than `Notifications`, `Auth`, and `Broadcasts`) so every
///   network layer shares one acyclic source of truth, and is compiled into both `Vipi` and
///   `VipiNotificationService` (NSE).
/// - Stores ONLY the non-secret public origin string in `group.co.fallsoft.vipi.notifications`
///   UserDefaults — zero vault keys, tokens, or secrets ever enter App Group defaults.
/// - Re-validates through `CellRoutingPolicy.resolvePinnedHomeCellURL` on EVERY read and write.
/// - Cleared unconditionally on sign-out, account switch, and full local account erasure.
enum CellRoutingStore {
    static let appGroupIdentifier = "group.co.fallsoft.vipi.notifications"
    #if DEBUG && VIPI_MESH_BOOTSTRAP
    static let activeBootstrapBaseURL = CellRoutingPolicy.meshBootstrapBaseURL
    #else
    static let activeBootstrapBaseURL = CellRoutingPolicy.defaultBootstrapBaseURL
    #endif

    static func pinnedHomeCellURL(
        bootstrapBaseURL: String = activeBootstrapBaseURL,
        defaults: UserDefaults? = UserDefaults(suiteName: appGroupIdentifier)
    ) -> String? {
        guard let raw = defaults?.string(forKey: CellRoutingPolicy.appGroupDefaultsKey) else {
            return nil
        }
        return CellRoutingPolicy.resolvePinnedHomeCellURL(
            candidate: raw,
            bootstrapBaseURL: bootstrapBaseURL
        )
    }

    static func effectiveAPIBaseURL(
        bootstrapBaseURL: URL = URL(string: activeBootstrapBaseURL)!,
        defaults: UserDefaults? = UserDefaults(suiteName: appGroupIdentifier)
    ) -> URL {
        let pinned = pinnedHomeCellURL(
            bootstrapBaseURL: bootstrapBaseURL.absoluteString,
            defaults: defaults
        )
        guard let pinned, let url = URL(string: pinned) else {
            return bootstrapBaseURL
        }
        return url
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    @discardableResult
    static func savePinnedHomeCellURL(
        _ candidate: String?,
        bootstrapBaseURL: String = activeBootstrapBaseURL,
        defaults: UserDefaults? = UserDefaults(suiteName: appGroupIdentifier)
    ) -> String? {
        guard
            let validated = CellRoutingPolicy.resolvePinnedHomeCellURL(
                candidate: candidate,
                bootstrapBaseURL: bootstrapBaseURL
            )
        else { return nil }
        defaults?.set(validated, forKey: CellRoutingPolicy.appGroupDefaultsKey)
        return validated
    }

    static func clearPinnedHomeCellURL(
        defaults: UserDefaults? = UserDefaults(suiteName: appGroupIdentifier)
    ) {
        defaults?.removeObject(forKey: CellRoutingPolicy.appGroupDefaultsKey)
    }
    #endif
}
