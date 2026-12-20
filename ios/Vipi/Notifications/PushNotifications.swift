import Observation
import SwiftUI
import UIKit
import UserNotifications
import os

@MainActor @Observable final class PushNotifications {
    static let shared = PushNotifications()
    static let serverPushRecoveryThrottle: TimeInterval = 60
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "push")
    private weak var chat: ChatSession?
    private var token: String?
    private var registered: String?
    private var sessionEpoch: UInt64 = 0
    private var optOutEpoch: UInt64 = 0
    private var publishingTokenID: UUID?
    private var publishingEpoch: UInt64?
    @ObservationIgnored private var lastServerPushRecoveryUptime: TimeInterval?
    @ObservationIgnored private let authorizationStatusProvider: @MainActor () async -> UNAuthorizationStatus
    @ObservationIgnored private let registerRemoteNotificationsHandler: @MainActor () -> Void
    @ObservationIgnored private let removeDeliveredNotificationsHandler: @MainActor () -> Void
    @ObservationIgnored private let resetBadgeCountHandler: @MainActor () -> Void
    @ObservationIgnored private let pushEnvironmentProvider: () -> String?
    @ObservationIgnored private let uptimeProvider: () -> TimeInterval
    private(set) var authorization: UNAuthorizationStatus = .notDetermined
    private(set) var hasCheckedAuthorization = false
    private(set) var enabled = true
    private(set) var busy = false

    init(
        authorizationStatusProvider: @escaping @MainActor () async -> UNAuthorizationStatus = {
            await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        },
        registerRemoteNotificationsHandler: @escaping @MainActor () -> Void = {
            UIApplication.shared.registerForRemoteNotifications()
        },
        removeDeliveredNotificationsHandler: @escaping @MainActor () -> Void = {
            UNUserNotificationCenter.current().removeAllDeliveredNotifications()
        },
        resetBadgeCountHandler: @escaping @MainActor () -> Void = {
            UNUserNotificationCenter.current().setBadgeCount(0) { _ in }
        },
        pushEnvironmentProvider: @escaping () -> String? = {
            Bundle.main.object(forInfoDictionaryKey: "VipiPushEnvironment") as? String
        },
        uptimeProvider: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime }
    ) {
        self.authorizationStatusProvider = authorizationStatusProvider
        self.registerRemoteNotificationsHandler = registerRemoteNotificationsHandler
        self.removeDeliveredNotificationsHandler = removeDeliveredNotificationsHandler
        self.resetBadgeCountHandler = resetBadgeCountHandler
        self.pushEnvironmentProvider = pushEnvironmentProvider
        self.uptimeProvider = uptimeProvider
    }

    var registeredTokenForTesting: String? { registered }
    #if DEBUG
    var attachedChatForTesting: ChatSession? { chat }
    func setEnabledForTesting(_ value: Bool) { enabled = value }
    #endif

    static func shouldTriggerServerPushRecovery(
        lastUptime: TimeInterval?, nowUptime: TimeInterval, throttle: TimeInterval = serverPushRecoveryThrottle
    ) -> Bool {
        guard let lastUptime else { return true }
        return nowUptime < lastUptime || (nowUptime - lastUptime) >= throttle
    }
    struct PendingMessageJump: Equatable {
        let token: UUID
        let ref: ConversationRef
        let messageID: UUID
        let timestampMs: Int64
    }
    struct CallMeSnoozeTarget: Equatable, Sendable {
        let account: UUID
        let peer: UUID
    }
    private var destination: (account: UUID?, peer: UUID?, group: UUID?, message: UUID?)?
    private var reminderTarget: ReminderNavigationTarget?
    private var callMeSnoozeTarget: CallMeSnoozeTarget?
    private(set) var pendingMessageJump: PendingMessageJump?
    private(set) var inboxPresentation: UUID?
    var notice: String?
    private var preferenceKey: String? {
        chat?.profile.map { "notifications-enabled-" + $0.id.uuidString.lowercased() }
    }

    func attach(_ chat: ChatSession) async {
        if self.chat !== chat {
            sessionEpoch &+= 1
            self.chat = chat
            registered = nil
            lastServerPushRecoveryUptime = nil
        }
        if let key = preferenceKey { enabled = UserDefaults.standard.object(forKey: key) as? Bool ?? true }
        await PushKitBridge.shared.attach(chat, allowRegistration: enabled)
        await refresh()
        if chat.serverReportedPushUnregistered {
            _ = await recoverRetiredRegistration(for: chat)
        }
    }
    var canShowAlerts: Bool {
        enabled && (authorization == .authorized || authorization == .provisional || authorization == .ephemeral)
    }
    func clearOutsidePreviews() {
        try? NotificationAccess.revoke()
        removeDeliveredNotificationsHandler()
    }
    func clearOutsidePreviewsIfMatching(_ target: ChatSession) {
        guard chat == nil || chat === target else { return }
        clearOutsidePreviews()
    }
    func detach(forcePushKitDetach: Bool = false) {
        sessionEpoch &+= 1
        let hadChat = chat != nil
        if hadChat { clearOutsidePreviews() }
        if hadChat || forcePushKitDetach {
            PushKitBridge.shared.detach()
        }
        chat = nil
        registered = nil
        lastServerPushRecoveryUptime = nil
        notice = nil
    }
    func detachIfMatching(_ target: ChatSession) {
        guard chat === target else { return }
        detach()
    }
    func refresh() async {
        authorization = await authorizationStatusProvider()
        hasCheckedAuthorization = true
        if canShowAlerts { notice = nil }
        if let chat { try? chat.reconcileOutsidePreviews(allowed: canShowAlerts) }
        guard enabled else {
            // Retry an offline opt-out on the next foreground refresh.
            await PushKitBridge.shared.setRegistrationEnabled(false)
            if let chat { try? await chat.removePushRegistration() }
            return
        }
        await PushKitBridge.shared.setRegistrationEnabled(true)
        guard authorization == .authorized || authorization == .provisional else { return }
        registerRemoteNotificationsHandler()
        await publish()
    }

    /// Immediately clears any cached registration and re-registers APNs (`PUT /v1/devices/push`)
    /// when `GET /v1/me` reports `push_registered == false`, guarded by a 60-second retry throttle.
    @discardableResult
    func recoverRetiredRegistration(for targetChat: ChatSession) async -> Bool {
        if self.chat === targetChat {
            registered = nil
        } else if self.chat == nil {
            sessionEpoch &+= 1
            self.chat = targetChat
            registered = nil
            if let key = preferenceKey {
                enabled = UserDefaults.standard.object(forKey: key) as? Bool ?? true
            }
        } else {
            return false
        }
        targetChat.serverReportedPushUnregistered = false
        if !hasCheckedAuthorization {
            authorization = await authorizationStatusProvider()
            hasCheckedAuthorization = true
        }
        guard enabled, authorization == .authorized || authorization == .provisional else {
            return false
        }
        let now = uptimeProvider()
        guard Self.shouldTriggerServerPushRecovery(lastUptime: lastServerPushRecoveryUptime, nowUptime: now) else {
            return false
        }
        lastServerPushRecoveryUptime = now
        registerRemoteNotificationsHandler()
        await publish()
        return true
    }
    func enable() async {
        guard !busy else { return }
        busy = true
        notice = nil
        defer { busy = false }
        do {
            let allowed = try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
            authorization = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
            hasCheckedAuthorization = true
            guard allowed else {
                notice = String(localized: "Notifications are off. Turn them on in Settings.")
                return
            }
            enabled = true
            try chat?.reconcileOutsidePreviews(allowed: canShowAlerts)
            if let key = preferenceKey { UserDefaults.standard.set(true, forKey: key) }
            UIApplication.shared.registerForRemoteNotifications()
            await publish()
            await PushKitBridge.shared.setRegistrationEnabled(true)
        } catch { notice = String(localized: "Notifications couldn’t be enabled. Please try again.") }
    }
    func disable() async {
        guard !busy, let chat else { return }
        busy = true
        notice = nil
        defer { busy = false }
        // Persist the user's opt-out before the network operation, including
        // when a token publication is already suspended in flight.
        optOutEpoch &+= 1
        enabled = false
        registered = nil
        PushKitBridge.shared.clearRegisteredToken()
        await PushKitBridge.shared.setRegistrationEnabled(false)
        clearOutsidePreviews()
        if let key = preferenceKey { UserDefaults.standard.set(false, forKey: key) }
        UIApplication.shared.unregisterForRemoteNotifications()
        do {
            try await chat.removePushRegistration()
        } catch {
            notice = String(
                localized: "Notifications are off on this device. Reconnect to finish updating your preference.")
        }
    }
    func receivedToken(_ data: Data) {
        token = data.map { String(format: "%02x", $0) }.joined()
        Task { await publish() }
    }
    func registrationFailed() {
        notice = String(localized: "Notifications couldn’t connect. Open Vipi to check for new messages.")
    }
    func publish() async {
        let startEpoch = sessionEpoch
        let startOptOutEpoch = optOutEpoch
        guard publishingEpoch != startEpoch, enabled, authorization == .authorized || authorization == .provisional,
            let chat, chat.ready, !chat.closed, let token, registered != token,
            let configured = pushEnvironmentProvider(),
            ["development", "production"].contains(configured)
        else { return }
        let publishID = UUID()
        publishingTokenID = publishID
        publishingEpoch = startEpoch
        defer {
            if publishingTokenID == publishID {
                publishingTokenID = nil
                publishingEpoch = nil
            }
            if self.sessionEpoch == startEpoch, enabled, self.chat === chat, !chat.closed,
                (self.token != token || (self.optOutEpoch != startOptOutEpoch && self.registered != self.token))
            {
                Task { await publish() }
            }
        }
        do {
            let env = configured == "production" ? "production" : "sandbox"
            try await chat.registerPush(token: token, environment: env)
            guard self.sessionEpoch == startEpoch, self.optOutEpoch == startOptOutEpoch,
                self.chat === chat, !chat.closed, self.token == token, enabled
            else {
                // A PUT that finishes after opt-out on the same session must not undo the DELETE.
                if self.sessionEpoch == startEpoch, self.chat === chat, !chat.closed, !enabled {
                    try? await chat.removePushRegistration()
                }
                return
            }
            registered = token
            notice = nil
            Self.logger.notice("apns_alert_token_registered environment=\(env, privacy: .public)")
        } catch {
            if self.sessionEpoch == startEpoch, self.optOutEpoch == startOptOutEpoch, self.chat === chat {
                notice = String(localized: "Notifications couldn’t connect. Open Vipi to check for new messages.")
            }
        }
    }
    func inboxChanged() async -> UIBackgroundFetchResult {
        guard let chat else { return .noData }
        let before = chat.revision
        await chat.synchronizeWaitingForCompletion()
        if UIApplication.shared.applicationState == .background {
            chat.prepareForBackgroundSuspension()
        }
        return chat.revision != before ? .newData : .noData
    }
    func notificationOpened(
        kind: String?, actionIdentifier: String, account: UUID? = nil, peer: UUID? = nil, group: UUID? = nil,
        message: UUID? = nil
    ) async {
        guard kind == "inbox_changed", actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        reminderTarget = nil
        callMeSnoozeTarget = nil
        destination = (account, peer, group, message)
        inboxPresentation = UUID()
        _ = await inboxChanged()
    }
    func reminderOpened(target: ReminderNavigationTarget, actionIdentifier: String) {
        guard actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        destination = nil
        callMeSnoozeTarget = nil
        reminderTarget = target
        inboxPresentation = UUID()
    }
    func reminderOpened(userInfo: [AnyHashable: Any], actionIdentifier: String) {
        guard let target = MessageReminderScheduler.parseNavigationTarget(from: userInfo) else { return }
        reminderOpened(target: target, actionIdentifier: actionIdentifier)
    }
    func callMeSnoozeOpened(account: UUID, peer: UUID, actionIdentifier: String) {
        guard actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        destination = nil
        reminderTarget = nil
        callMeSnoozeTarget = CallMeSnoozeTarget(account: account, peer: peer)
        inboxPresentation = UUID()
    }
    func peerDestination(for chat: ChatSession) -> UUID? {
        guard let destination else { return nil }
        return chat.notificationDestination(
            account: destination.account, peer: destination.peer, message: destination.message)
    }
    func navigationDestination(for chat: ChatSession) -> HomeDestination? {
        if let snooze = callMeSnoozeTarget {
            guard chat.ready, !chat.needsReauthentication, !chat.closed,
                chat.profile?.id == snooze.account,
                !chat.blockedPeers.contains(snooze.peer),
                !chat.changedIdentities.contains(snooze.peer),
                chat.isTrustedLive(snooze.peer)
            else { return nil }
            return .friend(snooze.peer)
        }
        if let target = reminderTarget {
            guard chat.ready, !chat.needsReauthentication, !chat.closed, chat.profile?.id == target.account else {
                return nil
            }
            switch target.ref {
            case .direct(let peer):
                guard !chat.blockedPeers.contains(peer), !chat.changedIdentities.contains(peer) else { return nil }
                pendingMessageJump = PendingMessageJump(
                    token: UUID(), ref: target.ref, messageID: target.messageID, timestampMs: target.timestampMs)
                return .friend(peer)
            case .group(let groupID):
                guard chat.groups?.snapshot(groupID) != nil else { return nil }
                pendingMessageJump = PendingMessageJump(
                    token: UUID(), ref: target.ref, messageID: target.messageID, timestampMs: target.timestampMs)
                return .group(groupID)
            }
        }
        if let group = destination?.group,
            let resolved = chat.groupNotificationDestination(account: destination?.account, group: group)
        {
            return .group(resolved)
        }
        return peerDestination(for: chat).map(HomeDestination.friend)
    }
    func consumePendingMessageJump(for ref: ConversationRef) -> PendingMessageJump? {
        guard let jump = pendingMessageJump, jump.ref == ref else { return nil }
        pendingMessageJump = nil
        return jump
    }
    func consumeInboxPresentation(_ request: UUID) {
        if inboxPresentation == request {
            inboxPresentation = nil
            destination = nil
            reminderTarget = nil
            callMeSnoozeTarget = nil
        }
    }
    func clearInboxPresentation(clearDeliveredAndBadge: Bool = true) {
        inboxPresentation = nil
        destination = nil
        reminderTarget = nil
        callMeSnoozeTarget = nil
        pendingMessageJump = nil
        if clearDeliveredAndBadge {
            removeDeliveredNotificationsHandler()
            resetBadgeCountHandler()
        }
    }
}

@MainActor final class VipiAppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    private let backgroundInboxSync: @MainActor () async -> UIBackgroundFetchResult
    private let applicationStateProvider: @MainActor () -> UIApplication.State
    override init() {
        backgroundInboxSync = { await PushNotifications.shared.inboxChanged() }
        applicationStateProvider = { UIApplication.shared.applicationState }
        super.init()
    }
    init(
        backgroundInboxSync: @escaping @MainActor () async -> UIBackgroundFetchResult,
        applicationStateProvider: @escaping @MainActor () -> UIApplication.State = {
            UIApplication.shared.applicationState
        }
    ) {
        self.backgroundInboxSync = backgroundInboxSync
        self.applicationStateProvider = applicationStateProvider
        super.init()
    }
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        SessionKeepAlive.shared.register()
        if ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] == nil {
            PushKitBridge.shared.start()
            AttachmentRepository.sweepCachesOnLaunch()
        }
        return true
    }
    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        PushNotifications.shared.receivedToken(deviceToken)
    }
    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: Error) {
        PushNotifications.shared.registrationFailed()
    }
    func application(_ application: UIApplication, didReceiveRemoteNotification userInfo: [AnyHashable: Any]) async
        -> UIBackgroundFetchResult
    {
        let kind = userInfo["kind"] as? String
        if kind == "skdm_sync" || (kind == "inbox_changed" && (userInfo["urgency"] as? String) == "skdm_sync") {
            return await backgroundInboxSync()
        }
        guard kind == "inbox_changed" else { return .noData }
        if (userInfo["urgency"] as? String) == "call_cancel" {
            return await PushKitBridge.shared.handleIncomingCallCancelPush(
                userInfo: userInfo, backgroundInboxSync: backgroundInboxSync)
        }
        return await backgroundInboxSync()
    }
    func presentForegroundNotification(kind: String?) async -> UNNotificationPresentationOptions {
        if kind == MessageReminderScheduler.notificationKind || kind == CallMeSnoozeScheduler.notificationKind {
            return [.banner, .sound]
        }
        _ = await backgroundInboxSync()
        // Suppress duplicate banners ONLY when Vipi is actively focused in the foreground.
        // When `.inactive` (Notification Center, Control Center, Siri, Lock Screen overlay),
        // present `[.banner, .sound]` so incoming alerts are never silently dropped.
        return applicationStateProvider() == .active ? [] : [.banner, .sound]
    }
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification
    ) async -> UNNotificationPresentationOptions {
        let kind = notification.request.content.userInfo["kind"] as? String
        return await presentForegroundNotification(kind: kind)
    }
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse
    ) async {
        let userInfo = response.notification.request.content.userInfo
        let kind = userInfo["kind"] as? String
        if kind == MessageReminderScheduler.notificationKind {
            let target = MessageReminderScheduler.parseNavigationTarget(from: userInfo)
            let action = response.actionIdentifier
            if let target {
                await MainActor.run {
                    PushNotifications.shared.reminderOpened(target: target, actionIdentifier: action)
                }
            }
            return
        }
        if kind == CallMeSnoozeScheduler.notificationKind {
            let account = (userInfo["local_account"] as? String).flatMap(UUID.init(uuidString:))
            let peer = (userInfo["local_peer"] as? String).flatMap(UUID.init(uuidString:))
            let action = response.actionIdentifier
            if let account, let peer {
                await MainActor.run {
                    PushNotifications.shared.callMeSnoozeOpened(
                        account: account, peer: peer, actionIdentifier: action)
                }
            }
            return
        }
        await PushNotifications.shared.notificationOpened(
            kind: kind,
            actionIdentifier: response.actionIdentifier,
            account: (userInfo["local_account"] as? String).flatMap(UUID.init(uuidString:)),
            peer: (userInfo["local_peer"] as? String).flatMap(UUID.init(uuidString:)),
            group: (userInfo["vipi_group_id"] as? String).flatMap(UUID.init(uuidString:)),
            message: (userInfo["local_message"] as? String).flatMap(UUID.init(uuidString:)))
    }
}

struct NotificationSettingsView: View {
    var chat: ChatSession? = nil
    let notifications = PushNotifications.shared
    @State private var preferenceError = false
    var body: some View {
        Form {
            Section("Outside Vipi") {
                if let chat, chat.ready {
                    Toggle(
                        "Show sender and message",
                        isOn: Binding(
                            get: { chat.previewsOutsideApp },
                            set: { value in
                                do {
                                    try chat.setOutsidePreviews(value)
                                    preferenceError = false
                                } catch { preferenceError = true }
                            })
                    ).accessibilityIdentifier("settings-notification-content")
                    VStack(alignment: .leading, spacing: 3) {
                        Text("Notification example").font(.caption).foregroundStyle(VipiDesign.secondary)
                        Text(verbatim: chat.previewsOutsideApp ? "Maya" : "Vipi").font(.headline)
                        Text(
                            chat.previewsOutsideApp
                                ? String(localized: "Coffee at six?") : String(localized: "You have a new message."))
                    }
                    Text("Your device’s notification settings also control what appears on the Lock Screen.")
                        .font(.footnote).foregroundStyle(VipiDesign.secondary)
                }
                if notifications.enabled && notifications.authorization == .authorized {
                    Button("Turn off Vipi notifications") { Task { await notifications.disable() } }.disabled(
                        notifications.busy)
                } else {
                    Button("Enable notifications") { Task { await notifications.enable() } }.disabled(
                        notifications.busy)
                }
                Link(
                    "Open notification settings",
                    destination: URL(string: UIApplication.openNotificationSettingsURLString)!)
            }
            if let chat, chat.ready {
                Section {
                    Toggle(
                        "Preview messages while Vipi is open",
                        isOn: Binding(
                            get: { chat.previewsWhileOpen },
                            set: { value in
                                do {
                                    try chat.setPreviewsWhileOpen(value)
                                    preferenceError = false
                                } catch { preferenceError = true }
                            })
                    )
                    .accessibilityIdentifier("settings-message-previews")
                    if preferenceError {
                        Text("Couldn’t save this change. Try again.").foregroundStyle(VipiDesign.secondary)
                    }
                } footer: {
                    Text("This setting controls banners inside Vipi.")
                }
            }
            if let notice = notifications.notice { Section { Text(notice).foregroundStyle(VipiDesign.secondary) } }
        }.navigationTitle("Notifications").task { await notifications.refresh() }
    }
}
