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
/// Security: Uses stable per-conversation identifier `etiquette-release-<convId>` so 12+ held
/// messages collapse into 1 alert; never includes plaintext or sender labels in alert payload.
enum DeferredAlertScheduler {
    static let identifierPrefix = "etiquette-release-"
    static let notificationKind = "etiquette_release"

    static func conversationIdentifier(scope: String, targetID: UUID) -> String {
        "\(scope)-\(targetID.uuidString.lowercased())"
    }

    static func notificationIdentifier(conversationID: String) -> String {
        identifierPrefix + conversationID
    }

    static func directNotificationIdentifier(peer: UUID) -> String {
        notificationIdentifier(conversationID: conversationIdentifier(scope: "direct", targetID: peer))
    }

    static func groupNotificationIdentifier(groupID: UUID) -> String {
        notificationIdentifier(conversationID: conversationIdentifier(scope: "group", targetID: groupID))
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
        let identifier = notificationIdentifier(conversationID: conversationID)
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
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) {
        let identifier =
            conversationID.hasPrefix(identifierPrefix)
            ? conversationID
            : notificationIdentifier(conversationID: conversationID)
        center.removePendingRequests(withIdentifiers: [identifier])
        center.removeDeliveredNotifications(withIdentifiers: [identifier])
    }

    static func cancelForDirect(
        peer: UUID,
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) {
        cancelForConversation(conversationIdentifier(scope: "direct", targetID: peer), center: center)
    }

    static func cancelForGroup(
        groupID: UUID,
        center: any DeferredAlertNotificationCenter = SystemDeferredAlertNotificationCenter()
    ) {
        cancelForConversation(conversationIdentifier(scope: "group", targetID: groupID), center: center)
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
