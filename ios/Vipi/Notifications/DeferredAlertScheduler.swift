import Foundation
import UserNotifications
import VipiCore

/// Abstracted notification center for local deferred-alert scheduling and deterministic tests.
protocol DeferredAlertNotificationCenter: Sendable {
    func add(_ request: UNNotificationRequest) async throws
    func removePendingRequests(withIdentifiers identifiers: [String])
    func removeDeliveredNotifications(withIdentifiers identifiers: [String])
    func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String]
}

struct SystemDeferredAlertNotificationCenter: DeferredAlertNotificationCenter {
    func add(_ request: UNNotificationRequest) async throws {
        try await UNUserNotificationCenter.current().add(request)
    }

    func removePendingRequests(withIdentifiers identifiers: [String]) {
        guard !identifiers.isEmpty else { return }
        UNUserNotificationCenter.current().removePendingNotificationRequests(withIdentifiers: identifiers)
    }

    func removeDeliveredNotifications(withIdentifiers identifiers: [String]) {
        guard !identifiers.isEmpty else { return }
        UNUserNotificationCenter.current().removeDeliveredNotifications(withIdentifiers: identifiers)
    }

    func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String] {
        let pending = await UNUserNotificationCenter.current().pendingNotificationRequests()
        return pending.map(\.identifier).filter { $0.hasPrefix(prefix) }
    }
}

/// Destination parsed from tapping a released local Etiquette notification.
struct DeferredAlertNavigationTarget: Equatable, Sendable {
    enum Scope: String, Sendable {
        case direct
        case group
    }

    let account: UUID
    let scope: Scope
    let targetID: UUID
    let heldCount: Int
}

/// Ownership: Local `UNCalendarNotificationTrigger` scheduler for deferred Etiquette alerts.
/// Threading: Stateless `Sendable` helpers safe from `@MainActor`, background tasks, or NSE.
/// Security: Uses account-scoped per-conversation identifier `etiquette-release-<accountPrefix>-<convId>`
/// so multi-account switches never collide and 12+ held messages collapse into 1 alert; never includes
/// plaintext or sender labels in alert payload.
enum DeferredAlertScheduler {
    static let identifierPrefix = "etiquette-release-"
    static let notificationKind = "etiquette_release"
    private static let wakeV1Kinds: Set<String> = ["wake-v1", "wake_v1", "deferred_wake", "wake"]
    private static let wakeV1Values: Set<String> = ["wake-v1", "wake_v1"]
    private static let wakeV1Urgencies: Set<String> = ["wake-v1", "wake_v1", "deferred_wake"]

    static func isWakeV1Kind(_ kind: String?) -> Bool {
        guard let clean = kind?.trimmingCharacters(in: .whitespacesAndNewlines), !clean.isEmpty else {
            return false
        }
        return wakeV1Kinds.contains(clean)
    }

    static func isWakeV1Push(_ userInfo: [AnyHashable: Any]) -> Bool {
        if isWakeV1Kind(userInfo["kind"] as? String) {
            return true
        }
        if let wakeVersion = (userInfo["wake_version"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
            wakeV1Values.contains(wakeVersion)
        {
            return true
        }
        if let wake = (userInfo["wake"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
            wakeV1Values.contains(wake)
        {
            return true
        }
        if let urgency = (userInfo["urgency"] as? String)?.trimmingCharacters(in: .whitespacesAndNewlines),
            wakeV1Urgencies.contains(urgency)
        {
            return true
        }
        return false
    }

    static func accountPrefix(for account: UUID) -> String {
        String(account.uuidString.lowercased().replacingOccurrences(of: "-", with: "").prefix(12))
    }

    static func accountIdentifierPrefix(for account: UUID) -> String {
        "\(identifierPrefix)\(accountPrefix(for: account))-"
    }

    static func conversationIdentifier(scope: String, targetID: UUID) -> String {
        "\(scope)-\(targetID.uuidString.lowercased())"
    }

    static func notificationIdentifier(account: UUID, conversationID: String) -> String {
        if conversationID.hasPrefix(identifierPrefix) {
            return conversationID
        }
        let scopedPrefix = "\(accountPrefix(for: account))-"
        if conversationID.hasPrefix(scopedPrefix) {
            return identifierPrefix + conversationID
        }
        return "\(identifierPrefix)\(scopedPrefix)\(conversationID)"
    }

    static func directNotificationIdentifier(account: UUID, peer: UUID) -> String {
        notificationIdentifier(
            account: account,
            conversationID: conversationIdentifier(scope: "direct", targetID: peer)
        )
    }

    static func groupNotificationIdentifier(account: UUID, groupID: UUID) -> String {
        notificationIdentifier(
            account: account,
            conversationID: conversationIdentifier(scope: "group", targetID: groupID)
        )
    }

    static func makeReleaseRequest(
        account: UUID,
        conversationID: String,
        scope: String,
        targetID: UUID,
        releaseAtMs: Int64,
        heldCount: Int,
        now: Date = Date(),
        calendar: Calendar = .current
    ) -> UNNotificationRequest {
        let identifier = notificationIdentifier(account: account, conversationID: conversationID)
        let content = UNMutableNotificationContent()
        content.title = String(localized: "Vipi")
        let count = max(1, heldCount)
        content.body =
            count == 1
            ? String(localized: "You have a new message.")
            : String(localized: "\(count) new messages")
        content.sound = .default
        content.interruptionLevel = .active
        content.threadIdentifier =
            scope == "group"
            ? "vipi-group-\(targetID.uuidString.lowercased())"
            : "vipi-direct-\(targetID.uuidString.lowercased())"
        content.userInfo = [
            "kind": notificationKind,
            "local_account": account.uuidString.lowercased(),
            "local_scope": scope,
            "local_conversation": targetID.uuidString.lowercased(),
            "held_count": count
        ]

        let rawDate = Date(timeIntervalSince1970: TimeInterval(releaseAtMs) / 1000.0)
        let fireDate = max(rawDate, now.addingTimeInterval(1))
        let components = calendar.dateComponents(
            [.year, .month, .day, .hour, .minute, .second],
            from: fireDate
        )
        let trigger = UNCalendarNotificationTrigger(dateMatching: components, repeats: false)
        return UNNotificationRequest(identifier: identifier, content: content, trigger: trigger)
    }

    /// Replaces any existing pending release request for `conversationID` with one collapsed
    /// `UNCalendarNotificationTrigger` alert at `releaseAtMs`.
    @discardableResult
    static func scheduleRelease(
        account: UUID,
        conversationID: String,
        scope: String,
        targetID: UUID,
        releaseAtMs: Int64,
        heldCount: Int,
        now: Date = Date(),
        calendar: Calendar = .current,
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) async -> String? {
        let request = makeReleaseRequest(
            account: account,
            conversationID: conversationID,
            scope: scope,
            targetID: targetID,
            releaseAtMs: releaseAtMs,
            heldCount: heldCount,
            now: now,
            calendar: calendar
        )
        center.removePendingRequests(withIdentifiers: [request.identifier])
        do {
            try await center.add(request)
            return request.identifier
        } catch {
            return nil
        }
    }

    static func cancelForConversation(
        _ conversationID: String,
        account: UUID,
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) {
        let identifier = notificationIdentifier(account: account, conversationID: conversationID)
        center.removePendingRequests(withIdentifiers: [identifier])
        center.removeDeliveredNotifications(withIdentifiers: [identifier])
    }

    static func cancelForDirect(
        account: UUID,
        peer: UUID,
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) {
        cancelForConversation(
            conversationIdentifier(scope: "direct", targetID: peer),
            account: account,
            center: center
        )
    }

    static func cancelForGroup(
        account: UUID,
        groupID: UUID,
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) {
        cancelForConversation(
            conversationIdentifier(scope: "group", targetID: groupID),
            account: account,
            center: center
        )
    }

    static func cancelAll(
        forAccount account: UUID,
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) async {
        let pending = await center.pendingRequestIdentifiers(withPrefix: accountIdentifierPrefix(for: account))
        guard !pending.isEmpty else { return }
        center.removePendingRequests(withIdentifiers: pending)
        center.removeDeliveredNotifications(withIdentifiers: pending)
    }

    static func cancelAll(
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) async {
        let pending = await center.pendingRequestIdentifiers(withPrefix: identifierPrefix)
        guard !pending.isEmpty else { return }
        center.removePendingRequests(withIdentifiers: pending)
        center.removeDeliveredNotifications(withIdentifiers: pending)
    }

    static func parseNavigationTarget(from userInfo: [AnyHashable: Any]) -> DeferredAlertNavigationTarget? {
        guard userInfo["kind"] as? String == notificationKind,
            let accountRaw = userInfo["local_account"] as? String,
            let account = UUID(uuidString: accountRaw),
            let scopeRaw = userInfo["local_scope"] as? String,
            let scope = DeferredAlertNavigationTarget.Scope(rawValue: scopeRaw),
            let convRaw = userInfo["local_conversation"] as? String,
            let targetID = UUID(uuidString: convRaw)
        else { return nil }
        let count: Int
        if let intVal = userInfo["held_count"] as? Int {
            count = max(1, intVal)
        } else if let numVal = userInfo["held_count"] as? NSNumber {
            count = max(1, numVal.intValue)
        } else {
            count = 1
        }
        return DeferredAlertNavigationTarget(account: account, scope: scope, targetID: targetID, heldCount: count)
    }
}
