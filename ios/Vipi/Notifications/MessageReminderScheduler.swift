import Foundation
import UserNotifications
import VipiCore

/// Abstracted notification center surface so local reminder scheduling and cancellation
/// can be verified deterministically in unit tests without OS permission prompts.
protocol LocalReminderNotificationCenter: Sendable {
    func authorizationStatus() async -> UNAuthorizationStatus
    func badgeSetting() async -> UNNotificationSetting
    func requestAlertAndSoundAuthorization() async throws -> Bool
    func add(_ request: UNNotificationRequest) async throws
    func removePendingRequests(withIdentifiers identifiers: [String])
    func removeDeliveredNotifications(withIdentifiers identifiers: [String])
    func pendingRequestIdentifiers(withPrefix prefix: String) async -> [String]
}

extension LocalReminderNotificationCenter {
    func badgeSetting() async -> UNNotificationSetting { .enabled }
}

struct SystemLocalReminderNotificationCenter: LocalReminderNotificationCenter {
    func authorizationStatus() async -> UNAuthorizationStatus {
        await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
    }

    func badgeSetting() async -> UNNotificationSetting {
        await UNUserNotificationCenter.current().notificationSettings().badgeSetting
    }

    func requestAlertAndSoundAuthorization() async throws -> Bool {
        try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
    }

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

/// Destination parsed from tapping a local "Remind me" notification.
struct ReminderNavigationTarget: Equatable, Sendable {
    let account: UUID
    let ref: ConversationRef
    let messageID: UUID
    let timestampMs: Int64
}

/// Ownership: 100% local `UNUserNotificationCenter` scheduler for "Remind me" message alerts.
/// Threading: Stateless async helpers; safe to call from `@MainActor` or background cleanup tasks.
/// Security: Never includes message plaintext, sender display name, or handles in notification
/// content or `userInfo` — lock screens only ever show the generic privacy-safe body.
enum MessageReminderScheduler {
    static let notificationKind = "message_reminder"
    static var genericBody: String { String(localized: "Message reminder · Tap to return to chat") }

    enum ScheduleOutcome: Equatable, Sendable {
        case scheduled(MessageReminderRecord)
        case permissionDenied
    }

    static func makeRequest(
        account: UUID,
        ref: ConversationRef,
        messageID: UUID,
        messageTimestampMs: Int64,
        fireDate: Date,
        now: Date = Date()
    ) -> (request: UNNotificationRequest, record: MessageReminderRecord) {
        let identifier = MessageReminderRecord.makeNotificationIdentifier(
            account: account,
            conversationKey: ref.storageKey,
            messageID: messageID
        )
        let content = UNMutableNotificationContent()
        content.title = String(localized: "Vipi")
        content.body = String(localized: "Message reminder · Tap to return to chat")
        content.sound = VipiDefaultNotificationSound.notificationSound(isReply: false, messageId: nil)

        let scope: String
        let conversationID: UUID
        switch ref {
        case .direct(let peer):
            scope = "direct"
            conversationID = peer
        case .group(let groupID):
            scope = "group"
            conversationID = groupID
        }

        content.userInfo = [
            "kind": notificationKind,
            "local_account": account.uuidString.lowercased(),
            "local_scope": scope,
            "local_conversation": conversationID.uuidString.lowercased(),
            "local_message": messageID.uuidString.lowercased(),
            "local_timestamp_ms": messageTimestampMs
        ]

        let interval = max(1, fireDate.timeIntervalSince(now))
        let trigger = UNTimeIntervalNotificationTrigger(timeInterval: interval, repeats: false)
        let request = UNNotificationRequest(identifier: identifier, content: content, trigger: trigger)
        let record = MessageReminderRecord(
            notificationIdentifier: identifier,
            conversationKey: ref.storageKey,
            messageID: messageID,
            messageTimestampMs: messageTimestampMs,
            fireAtMs: Int64((fireDate.timeIntervalSince1970 * 1000).rounded())
        )
        return (request, record)
    }

    static func schedule(
        vault: MessageVault,
        ref: ConversationRef,
        messageID: UUID,
        messageTimestampMs: Int64,
        preset: MessageReminderPreset,
        now: Date = Date(),
        calendar: Calendar = .current,
        center: any LocalReminderNotificationCenter = SystemLocalReminderNotificationCenter(),
        badgeUpgradeSuiteName: String? = nil,
        appVersion: String = PushNotifications.currentAppVersion()
    ) async throws -> ScheduleOutcome {
        let status = await center.authorizationStatus()
        switch status {
        case .authorized, .provisional, .ephemeral:
            let badge = await center.badgeSetting()
            if shouldUpgradeBadge(
                authorization: status, badgeSetting: badge,
                suiteName: badgeUpgradeSuiteName, appVersion: appVersion)
            {
                markBadgeUpgradeAttempted(suiteName: badgeUpgradeSuiteName, appVersion: appVersion)
                _ = try? await center.requestAlertAndSoundAuthorization()
            }
        case .notDetermined:
            let granted = try await center.requestAlertAndSoundAuthorization()
            guard granted else { return .permissionDenied }
        case .denied:
            return .permissionDenied
        @unknown default:
            return .permissionDenied
        }

        let fireDate = preset.fireDate(from: now, calendar: calendar)
        let (request, record) = makeRequest(
            account: vault.account,
            ref: ref,
            messageID: messageID,
            messageTimestampMs: messageTimestampMs,
            fireDate: fireDate,
            now: now
        )
        center.removePendingRequests(withIdentifiers: [record.notificationIdentifier])
        try await center.add(request)
        try SavedMessageStore.saveReminder(vault, record: record)
        return .scheduled(record)
    }

    private static func shouldUpgradeBadge(
        authorization: UNAuthorizationStatus,
        badgeSetting: UNNotificationSetting,
        suiteName: String?,
        appVersion: String
    ) -> Bool {
        let defaults = suiteName.flatMap(UserDefaults.init(suiteName:)) ?? .standard
        return PushNotifications.shouldRequestBadgeUpgrade(
            enabled: true,
            authorization: authorization,
            badgeSetting: badgeSetting,
            currentVersion: appVersion,
            lastAttemptedVersion: defaults.string(forKey: PushNotifications.badgeUpgradeDefaultsKey))
    }

    private static func markBadgeUpgradeAttempted(suiteName: String?, appVersion: String) {
        let defaults = suiteName.flatMap(UserDefaults.init(suiteName:)) ?? .standard
        defaults.set(appVersion, forKey: PushNotifications.badgeUpgradeDefaultsKey)
    }

    static func cancel(
        identifiers: [String],
        center: any LocalReminderNotificationCenter = SystemLocalReminderNotificationCenter()
    ) {
        guard !identifiers.isEmpty else { return }
        center.removePendingRequests(withIdentifiers: identifiers)
        center.removeDeliveredNotifications(withIdentifiers: identifiers)
    }

    static func cancelAll(
        forAccount account: UUID,
        center: any LocalReminderNotificationCenter = SystemLocalReminderNotificationCenter()
    ) async {
        let prefix = MessageReminderRecord.accountPrefix(for: account)
        let ids = await center.pendingRequestIdentifiers(withPrefix: prefix)
        cancel(identifiers: ids, center: center)
    }

    static func parseNavigationTarget(from userInfo: [AnyHashable: Any]) -> ReminderNavigationTarget? {
        guard userInfo["kind"] as? String == notificationKind,
            let accountRaw = userInfo["local_account"] as? String,
            let account = UUID(uuidString: accountRaw),
            let scope = userInfo["local_scope"] as? String,
            let conversationRaw = userInfo["local_conversation"] as? String,
            let conversationID = UUID(uuidString: conversationRaw),
            let messageRaw = userInfo["local_message"] as? String,
            let messageID = UUID(uuidString: messageRaw)
        else { return nil }

        let ref: ConversationRef
        switch scope {
        case "direct": ref = .direct(conversationID)
        case "group": ref = .group(conversationID)
        default: return nil
        }

        let ts: Int64
        if let int64Value = userInfo["local_timestamp_ms"] as? Int64 {
            ts = int64Value
        } else if let numberValue = userInfo["local_timestamp_ms"] as? NSNumber {
            ts = numberValue.int64Value
        } else {
            ts = 0
        }

        return ReminderNavigationTarget(account: account, ref: ref, messageID: messageID, timestampMs: ts)
    }
}
