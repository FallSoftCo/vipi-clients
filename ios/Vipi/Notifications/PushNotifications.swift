import Observation
import SwiftUI
import UIKit
import UserNotifications
import os

struct NotificationSettingsSnapshot: Equatable, Sendable {
    let authorizationStatus: UNAuthorizationStatus
    let badgeSetting: UNNotificationSetting

    init(
        authorizationStatus: UNAuthorizationStatus,
        badgeSetting: UNNotificationSetting = .enabled
    ) {
        self.authorizationStatus = authorizationStatus
        self.badgeSetting = badgeSetting
    }
}

@MainActor @Observable final class PushNotifications {
    static let shared = PushNotifications()
    static let serverPushRecoveryThrottle: TimeInterval = 60
    nonisolated static let badgeUpgradeDefaultsKey = "notifications-badge-upgrade-requested-version"
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "push")
    private weak var chat: ChatSession?
    private weak var authentication: AuthenticationManager?
    private var token: String?
    private var registered: String?
    private var sessionEpoch: UInt64 = 0
    private var optOutEpoch: UInt64 = 0
    private var publishingTokenID: UUID?
    private var publishingEpoch: UInt64?
    private var attemptedBadgeUpgrade = false
    private var upgradingBadgeAuthorization = false
    @ObservationIgnored private var lastServerPushRecoveryUptime: TimeInterval?
    @ObservationIgnored private let notificationSettingsProvider: @MainActor () async -> NotificationSettingsSnapshot
    @ObservationIgnored private let requestAuthorizationHandler: @MainActor () async throws -> Bool
    @ObservationIgnored private let registerRemoteNotificationsHandler: @MainActor () -> Void
    @ObservationIgnored private let removeDeliveredNotificationsHandler: @MainActor () -> Void
    @ObservationIgnored private let resetBadgeCountHandler: @MainActor () -> Void
    @ObservationIgnored private let pushEnvironmentProvider: () -> String?
    @ObservationIgnored private let uptimeProvider: () -> TimeInterval
    @ObservationIgnored private let badgeUpgradeDefaults: UserDefaults
    @ObservationIgnored private let appVersionProvider: () -> String
    private(set) var authorization: UNAuthorizationStatus = .notDetermined
    private(set) var badgeSetting: UNNotificationSetting = .notSupported
    private(set) var hasCheckedAuthorization = false
    private(set) var enabled = true
    private(set) var busy = false

    init(
        notificationSettingsProvider: @escaping @MainActor () async -> NotificationSettingsSnapshot = {
            let settings = await UNUserNotificationCenter.current().notificationSettings()
            return NotificationSettingsSnapshot(
                authorizationStatus: settings.authorizationStatus,
                badgeSetting: settings.badgeSetting
            )
        },
        requestAuthorizationHandler: @escaping @MainActor () async throws -> Bool = {
            try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])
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
        uptimeProvider: @escaping () -> TimeInterval = { ProcessInfo.processInfo.systemUptime },
        badgeUpgradeDefaults: UserDefaults = .standard,
        appVersionProvider: @escaping () -> String = { PushNotifications.currentAppVersion() }
    ) {
        self.notificationSettingsProvider = notificationSettingsProvider
        self.requestAuthorizationHandler = requestAuthorizationHandler
        self.registerRemoteNotificationsHandler = registerRemoteNotificationsHandler
        self.removeDeliveredNotificationsHandler = removeDeliveredNotificationsHandler
        self.resetBadgeCountHandler = resetBadgeCountHandler
        self.pushEnvironmentProvider = pushEnvironmentProvider
        self.uptimeProvider = uptimeProvider
        self.badgeUpgradeDefaults = badgeUpgradeDefaults
        self.appVersionProvider = appVersionProvider
    }

    nonisolated static func currentAppVersion(bundle: Bundle = .main) -> String {
        let short = (bundle.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String) ?? ""
        let build = (bundle.object(forInfoDictionaryKey: "CFBundleVersion") as? String) ?? ""
        if !short.isEmpty && !build.isEmpty { return "\(short)+\(build)" }
        if !build.isEmpty { return build }
        if !short.isEmpty { return short }
        return "0"
    }

    nonisolated static func isWakeV1Kind(_ kind: String?) -> Bool {
        DeferredAlertScheduler.isWakeV1Kind(kind)
    }

    nonisolated static func isWakeV1Push(_ userInfo: [AnyHashable: Any]) -> Bool {
        DeferredAlertScheduler.isWakeV1Push(userInfo)
    }

    nonisolated static func shouldRequestBadgeUpgrade(
        enabled: Bool,
        authorization: UNAuthorizationStatus,
        badgeSetting: UNNotificationSetting,
        currentVersion: String,
        lastAttemptedVersion: String?
    ) -> Bool {
        guard enabled,
            authorization == .authorized || authorization == .provisional || authorization == .ephemeral,
            badgeSetting == .notSupported,
            lastAttemptedVersion != currentVersion
        else { return false }
        return true
    }

    #if DEBUG
    var registeredTokenForTesting: String? { registered }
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
    private var deferredAlertTarget: DeferredAlertNavigationTarget?
    private(set) var pendingMessageJump: PendingMessageJump?
    private(set) var inboxPresentation: UUID?
    var notice: String?
    private var preferenceKey: String? {
        chat?.profile.map { "notifications-enabled-" + $0.id.uuidString.lowercased() }
    }

    var attachedChat: ChatSession? { chat }
    var boundAuthentication: AuthenticationManager? { authentication }

    func bind(authentication: AuthenticationManager) {
        self.authentication = authentication
    }

    func attach(_ chat: ChatSession) async {
        if self.chat !== chat {
            sessionEpoch &+= 1
            self.chat = chat
            registered = nil
            lastServerPushRecoveryUptime = nil
        }
        if let key = preferenceKey { enabled = UserDefaults.standard.object(forKey: key) as? Bool ?? true }
        let allowRegistration = enabled && !chat.isGuestAccount
        await PushKitBridge.shared.attach(chat, allowRegistration: allowRegistration)
        await refresh()
        if allowRegistration, chat.serverReportedPushUnregistered {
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
        guard chat === target else { return }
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
        let startEpoch = sessionEpoch
        let startOptOutEpoch = optOutEpoch
        let settings = await notificationSettingsProvider()
        guard sessionEpoch == startEpoch, optOutEpoch == startOptOutEpoch else { return }
        authorization = settings.authorizationStatus
        badgeSetting = settings.badgeSetting
        hasCheckedAuthorization = true
        if canShowAlerts { notice = nil }
        if let chat { try? chat.reconcileOutsidePreviews(allowed: canShowAlerts) }
        guard enabled else {
            // Retry an offline opt-out on the next foreground refresh.
            await PushKitBridge.shared.setRegistrationEnabled(false)
            if let chat { try? await chat.removePushRegistration() }
            return
        }
        if let chat, chat.isGuestAccount {
            await PushKitBridge.shared.setRegistrationEnabled(false)
            return
        }
        await upgradeBadgeAuthorizationIfNeeded()
        guard sessionEpoch == startEpoch, optOutEpoch == startOptOutEpoch, enabled else { return }
        await PushKitBridge.shared.setRegistrationEnabled(true)
        guard authorization == .authorized || authorization == .provisional else { return }
        registerRemoteNotificationsHandler()
        await publish()
    }

    private func upgradeBadgeAuthorizationIfNeeded() async {
        let startEpoch = sessionEpoch
        let startOptOutEpoch = optOutEpoch
        let version = appVersionProvider()
        guard !busy, !upgradingBadgeAuthorization, !attemptedBadgeUpgrade,
            Self.shouldRequestBadgeUpgrade(
                enabled: enabled,
                authorization: authorization,
                badgeSetting: badgeSetting,
                currentVersion: version,
                lastAttemptedVersion: badgeUpgradeDefaults.string(forKey: Self.badgeUpgradeDefaultsKey))
        else { return }
        attemptedBadgeUpgrade = true
        upgradingBadgeAuthorization = true
        badgeUpgradeDefaults.set(version, forKey: Self.badgeUpgradeDefaultsKey)
        defer { upgradingBadgeAuthorization = false }
        do {
            _ = try await requestAuthorizationHandler()
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.notice("badge_upgrade_request_failed error=\(errSummary, privacy: .public)")
            return
        }
        guard sessionEpoch == startEpoch, optOutEpoch == startOptOutEpoch, enabled else { return }
        let updated = await notificationSettingsProvider()
        guard sessionEpoch == startEpoch, optOutEpoch == startOptOutEpoch, enabled else { return }
        authorization = updated.authorizationStatus
        badgeSetting = updated.badgeSetting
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
            let startEpoch = sessionEpoch
            let startOptOutEpoch = optOutEpoch
            let settings = await notificationSettingsProvider()
            guard sessionEpoch == startEpoch, optOutEpoch == startOptOutEpoch else { return false }
            authorization = settings.authorizationStatus
            badgeSetting = settings.badgeSetting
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
        guard !busy, !upgradingBadgeAuthorization else { return }
        busy = true
        notice = nil
        defer { busy = false }
        do {
            let allowed = try await requestAuthorizationHandler()
            attemptedBadgeUpgrade = true
            badgeUpgradeDefaults.set(appVersionProvider(), forKey: Self.badgeUpgradeDefaultsKey)
            let settings = await notificationSettingsProvider()
            authorization = settings.authorizationStatus
            badgeSetting = settings.badgeSetting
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
            let chat, chat.ready, !chat.closed, !chat.isGuestAccount, let token, registered != token,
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
        await chat.synchronizeWaitingForCompletion(forceGroupSync: true)
        if UIApplication.shared.applicationState == .background {
            chat.prepareForBackgroundSuspension()
        }
        return chat.revision != before ? .newData : .noData
    }
    func notificationOpened(
        kind: String?, actionIdentifier: String, account: UUID? = nil, peer: UUID? = nil, group: UUID? = nil,
        message: UUID? = nil
    ) async {
        guard kind == "inbox_changed" || Self.isWakeV1Kind(kind) || VipiPushKind.isHandledWireKind(kind),
            actionIdentifier == UNNotificationDefaultActionIdentifier
        else { return }
        chat?.reconcileDueDeferredAlerts()
        reminderTarget = nil
        callMeSnoozeTarget = nil
        deferredAlertTarget = nil
        destination = (account, peer, group, message)
        inboxPresentation = UUID()
        _ = await inboxChanged()
    }
    func reminderOpened(target: ReminderNavigationTarget, actionIdentifier: String) {
        guard actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        destination = nil
        callMeSnoozeTarget = nil
        deferredAlertTarget = nil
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
        deferredAlertTarget = nil
        callMeSnoozeTarget = CallMeSnoozeTarget(account: account, peer: peer)
        inboxPresentation = UUID()
    }
    func deferredAlertOpened(target: DeferredAlertNavigationTarget, actionIdentifier: String) {
        guard actionIdentifier == UNNotificationDefaultActionIdentifier else { return }
        chat?.reconcileDueDeferredAlerts()
        destination = nil
        reminderTarget = nil
        callMeSnoozeTarget = nil
        deferredAlertTarget = target
        inboxPresentation = UUID()
    }
    func peerDestination(for chat: ChatSession) -> UUID? {
        guard let destination else { return nil }
        return chat.notificationDestination(
            account: destination.account, peer: destination.peer, message: destination.message)
    }
    enum NavigationTarget: Hashable, Sendable { case friend(UUID), group(UUID) }

    func navigationTarget(for chat: ChatSession) -> NavigationTarget? {
        if let deferred = deferredAlertTarget {
            guard chat.ready, !chat.needsReauthentication, !chat.closed, chat.profile?.id == deferred.account else {
                return nil
            }
            switch deferred.scope {
            case .direct:
                guard !chat.blockedPeers.contains(deferred.targetID),
                    !chat.changedIdentities.contains(deferred.targetID)
                else { return nil }
                return .friend(deferred.targetID)
            case .group:
                guard chat.groups?.snapshot(deferred.targetID) != nil else { return nil }
                return .group(deferred.targetID)
            }
        }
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
        return peerDestination(for: chat).map(NavigationTarget.friend)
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
            deferredAlertTarget = nil
        }
    }
    func clearInboxPresentation(clearDeliveredAndBadge: Bool = true) {
        inboxPresentation = nil
        destination = nil
        reminderTarget = nil
        callMeSnoozeTarget = nil
        deferredAlertTarget = nil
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
        NotificationQuickReply.registerCategories()
        SessionKeepAlive.shared.register()
        #if DEBUG
        let skipLaunchHooksForTests = ProcessInfo.processInfo.environment["XCTestConfigurationFilePath"] != nil
        #else
        let skipLaunchHooksForTests = false
        #endif
        if !skipLaunchHooksForTests {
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
        let typedKind = VipiPushKind.parse(userInfo: userInfo)
        if kind == "skdm_sync"
            || PushNotifications.isWakeV1Push(userInfo)
            || (kind == "inbox_changed" && (userInfo["urgency"] as? String) == "skdm_sync")
        {
            PushNotifications.shared.attachedChat?.reconcileDueDeferredAlerts()
            return await backgroundInboxSync()
        }
        if let typed = typedKind {
            if typed == .groupInvite || typed == .groupMembership {
                if let groups = PushNotifications.shared.attachedChat?.groups {
                    await groups.refresh()
                }
            }
            if typed == .incomingCall && (userInfo["urgency"] as? String) == "call_cancel" {
                return await PushKitBridge.shared.handleIncomingCallCancelPush(
                    userInfo: userInfo, backgroundInboxSync: backgroundInboxSync)
            }
            return await backgroundInboxSync()
        }
        guard kind == "inbox_changed" else { return .noData }
        if (userInfo["urgency"] as? String) == "call_cancel" {
            return await PushKitBridge.shared.handleIncomingCallCancelPush(
                userInfo: userInfo, backgroundInboxSync: backgroundInboxSync)
        }
        return await backgroundInboxSync()
    }
    func presentForegroundNotification(
        kind: String?,
        isPassiveSilent: Bool = false
    ) async -> UNNotificationPresentationOptions {
        if kind == DeferredAlertScheduler.notificationKind {
            PushNotifications.shared.attachedChat?.reconcileDueDeferredAlerts()
            return [.banner, .sound]
        }
        if kind == MessageReminderScheduler.notificationKind || kind == CallMeSnoozeScheduler.notificationKind {
            return [.banner, .sound]
        }
        _ = await backgroundInboxSync()
        // Suppress duplicate banners ONLY when Vipi is actively focused in the foreground.
        // When `.inactive` (Notification Center, Control Center, Siri, Lock Screen overlay),
        // present `[.banner, .sound]` unless Sanctuary silenced the alert.
        if applicationStateProvider() == .active {
            return []
        }
        if isPassiveSilent {
            return []
        }
        return [.banner, .sound]
    }
    enum NotificationResponsePayload: Equatable, Sendable {
        case quickReply(NotificationQuickReply.Payload)
        case reminder(target: ReminderNavigationTarget?, actionIdentifier: String)
        case callMeSnooze(account: UUID?, peer: UUID?, actionIdentifier: String)
        case deferredAlert(target: DeferredAlertNavigationTarget?, actionIdentifier: String)
        case standard(
            kind: String?,
            actionIdentifier: String,
            account: UUID?,
            peer: UUID?,
            group: UUID?,
            message: UUID?
        )

        static func extract(
            userInfo: [AnyHashable: Any],
            actionIdentifier: String,
            originalTitle: String,
            replyText: String?
        ) -> Self {
            if actionIdentifier == NotificationQuickReply.actionIdentifier, let replyText {
                return .quickReply(
                    NotificationQuickReply.Payload(
                        rawText: replyText,
                        originalTitle: originalTitle,
                        userInfo: userInfo
                    )
                )
            }
            let rawKind = userInfo["kind"] as? String
            let kind =
                PushNotifications.isWakeV1Push(userInfo)
                ? (PushNotifications.isWakeV1Kind(rawKind) ? rawKind : "wake-v1")
                : (rawKind ?? VipiPushKind.parse(userInfo: userInfo)?.rawValue)
            let account = (userInfo["local_account"] as? String).flatMap(UUID.init(uuidString:))
            let peer = (userInfo["local_peer"] as? String).flatMap(UUID.init(uuidString:))
            if kind == MessageReminderScheduler.notificationKind {
                return .reminder(
                    target: MessageReminderScheduler.parseNavigationTarget(from: userInfo),
                    actionIdentifier: actionIdentifier
                )
            }
            if kind == CallMeSnoozeScheduler.notificationKind {
                return .callMeSnooze(account: account, peer: peer, actionIdentifier: actionIdentifier)
            }
            if kind == DeferredAlertScheduler.notificationKind {
                return .deferredAlert(
                    target: DeferredAlertScheduler.parseNavigationTarget(from: userInfo),
                    actionIdentifier: actionIdentifier
                )
            }
            return .standard(
                kind: kind,
                actionIdentifier: actionIdentifier,
                account: account,
                peer: peer,
                group: (userInfo["vipi_group_id"] as? String).flatMap(UUID.init(uuidString:)),
                message: (userInfo["local_message"] as? String).flatMap(UUID.init(uuidString:))
            )
        }
    }
    func handleNotificationResponsePayload(_ payload: NotificationResponsePayload) async {
        switch payload {
        case .quickReply(let reply):
            await NotificationQuickReply.handleReplyPayload(reply)
        case .reminder(let target, let action):
            if let target {
                PushNotifications.shared.reminderOpened(target: target, actionIdentifier: action)
            }
        case .callMeSnooze(let account, let peer, let action):
            if let account, let peer {
                PushNotifications.shared.callMeSnoozeOpened(
                    account: account, peer: peer, actionIdentifier: action)
            }
        case .deferredAlert(let target, let action):
            if let target {
                PushNotifications.shared.deferredAlertOpened(target: target, actionIdentifier: action)
            }
        case .standard(let kind, let actionIdentifier, let account, let peer, let group, let message):
            await PushNotifications.shared.notificationOpened(
                kind: kind,
                actionIdentifier: actionIdentifier,
                account: account,
                peer: peer,
                group: group,
                message: message
            )
        }
    }
    @objc(userNotificationCenter:willPresentNotification:withCompletionHandler:)
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping @Sendable (UNNotificationPresentationOptions) -> Void
    ) {
        let content = notification.request.content
        let kind = content.userInfo["kind"] as? String
        let isPassiveSilent = content.interruptionLevel == .passive && content.sound == nil
        Self.invokeOnMainActor(
            { await self.presentForegroundNotification(kind: kind, isPassiveSilent: isPassiveSilent) },
            completionHandler: completionHandler
        )
    }
    @objc(userNotificationCenter:didReceiveNotificationResponse:withCompletionHandler:)
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping @Sendable () -> Void
    ) {
        let content = response.notification.request.content
        let payload = NotificationResponsePayload.extract(
            userInfo: content.userInfo,
            actionIdentifier: response.actionIdentifier,
            originalTitle: content.title,
            replyText: (response as? UNTextInputNotificationResponse)?.userText
        )
        Self.invokeOnMainActor(
            { await self.handleNotificationResponsePayload(payload) },
            completionHandler: completionHandler
        )
    }
    nonisolated static func invokeOnMainActor(
        _ work: @escaping @MainActor () async -> Void,
        completionHandler: @escaping @Sendable () -> Void
    ) {
        Task { @MainActor in
            await work()
            completionHandler()
        }
    }
    nonisolated static func invokeOnMainActor<Value: Sendable>(
        _ work: @escaping @MainActor () async -> Value,
        completionHandler: @escaping @Sendable (Value) -> Void
    ) {
        Task { @MainActor in
            let value = await work()
            completionHandler(value)
        }
    }
}
