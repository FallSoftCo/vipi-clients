import Foundation
import UIKit
import UserNotifications
import VipiCore
import os

/// Ownership: Registers the interactive `vipi.message.reply` notification category and executes
/// true end-to-end encrypted inline quick-replies for direct messages and Groups v2 conversations
/// while coordinating exclusive `MessageVault` / `DurableSignalStore` ownership with
/// `ConnectedChatRoot` and enforcing `0xdead10cc`-safe suspension invariants.
/// Threading: Pure validation/classification helpers are `nonisolated`; session ownership and
/// lifecycle transitions run on `@MainActor` with vault reads and badge counts off-actor.
/// Security: Requires `.authenticationRequired`, strips APNs `preview` tickets when posting status
/// notifications, rejects account mismatches and active account deletion, and never triggers
/// translation replay or feature-persistence writes in a transient background session.
enum NotificationQuickReply {
    static let categoryIdentifier = NotificationServiceProcessor.replyCategoryIdentifier
    static let actionIdentifier = "vipi.message.reply.action"
    static let maxReplyUTF8Bytes = 32_768
    static let transientTimeoutSeconds: TimeInterval = 18
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "quick-reply")

    enum Target: Equatable, Sendable {
        case direct(account: UUID, peer: UUID)
        case group(account: UUID, groupID: UUID)

        var account: UUID {
            switch self {
            case .direct(let account, _), .group(let account, _): return account
            }
        }

        var threadIdentifier: String {
            switch self {
            case .direct(_, let peer): return "vipi-direct-\(peer.uuidString.lowercased())"
            case .group(_, let groupID): return "vipi-group-\(groupID.uuidString.lowercased())"
            }
        }
    }

    struct Payload: Equatable, Sendable {
        let rawText: String
        let originalTitle: String
        let target: Target?
        let localMessageID: UUID?
        let kind: String?

        init(rawText: String, originalTitle: String, userInfo: [AnyHashable: Any]) {
            self.rawText = rawText
            self.originalTitle = originalTitle
            self.target = NotificationQuickReply.parseTarget(from: userInfo)
            self.localMessageID = (userInfo["local_message"] as? String).flatMap(UUID.init(uuidString:))
            self.kind = userInfo["kind"] as? String
        }

        var sanitizedUserInfo: [String: String] {
            guard let target else { return [:] }
            var info: [String: String] = [
                "kind": kind ?? "inbox_changed",
                "local_account": target.account.uuidString
            ]
            switch target {
            case .direct(_, let peer):
                info["local_peer"] = peer.uuidString
            case .group(_, let groupID):
                info["vipi_group_id"] = groupID.uuidString.lowercased()
            }
            if let localMessageID {
                info["local_message"] = localMessageID.uuidString
            }
            return info
        }
    }

    enum ReplyOutcome: Equatable, Sendable {
        case sent
        case queuedOffline
        case terminalFailure
    }

    private enum DeletionCheckResult: Sendable {
        case clear
        case active
        case locked
    }

    struct ReplyExecutionResult: Sendable {
        let outcome: ReplyOutcome
        let badgeCount: Int?
    }

    static let terminalErrorCodes: Set<String> = [
        "guest_cap_reached", "guest_expired", "account_deleted", "blocked",
        "contact_blocked", "recipient_identity_changed", "peer_identity_review_required",
        "device_revoked", "device_registration_conflict", "device_replacement_confirmation_required",
        "guest_peer_not_allowed", "guest_text_only", "guest_calls_disabled", "full_account_required",
        "sign_in_required", "recent_sign_in_required", "recipient_unavailable",
        "person_not_found", "message_expired", "group_unavailable",
        "group_member_unavailable", "group_epoch_changed", "group_recipients_changed",
        "unapproved_membership", "not_member", "membership_changed"
    ]

    @MainActor private static var inFlightTransient = false
    @MainActor private static var transientWaiters: [CheckedContinuation<Void, Never>] = []

    // MARK: - Category Registration & Pure Helpers

    static func makeMessageReplyCategory() -> UNNotificationCategory {
        let replyAction = UNTextInputNotificationAction(
            identifier: actionIdentifier,
            title: String(localized: "Reply"),
            options: [.authenticationRequired],
            textInputButtonTitle: String(localized: "Send"),
            textInputPlaceholder: String(localized: "Type a reply…")
        )
        return UNNotificationCategory(
            identifier: categoryIdentifier,
            actions: [replyAction],
            intentIdentifiers: [],
            options: []
        )
    }

    static func registerCategories(center: UNUserNotificationCenter = .current()) {
        var categories = NotificationTaxonomy.makeCategories(replyActionIdentifier: actionIdentifier)
        categories.insert(makeMessageReplyCategory())
        center.setNotificationCategories(categories)
    }

    static func validatedReplyText(_ rawText: String) -> String? {
        let trimmed = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.utf8.count <= maxReplyUTF8Bytes else { return nil }
        return trimmed
    }

    static func parseTarget(from userInfo: [AnyHashable: Any]) -> Target? {
        guard let account = (userInfo["local_account"] as? String).flatMap(UUID.init(uuidString:)) else {
            return nil
        }
        let peer = (userInfo["local_peer"] as? String).flatMap(UUID.init(uuidString:))
        let groupID = (userInfo["vipi_group_id"] as? String).flatMap(UUID.init(uuidString:))
        switch (peer, groupID) {
        case (let resolvedPeer?, nil):
            return .direct(account: account, peer: resolvedPeer)
        case (nil, let resolvedGroupID?):
            return .group(account: account, groupID: resolvedGroupID)
        default:
            return nil
        }
    }

    static func classifyError(_ error: Error) -> ReplyOutcome {
        if let keychainError = error as? KeychainError, keychainError.isInteractionNotAllowed {
            return .terminalFailure
        }
        if let grantError = error as? NotificationAccess.GrantError,
            case .keychainInteractionNotAllowed = grantError
        {
            return .terminalFailure
        }
        let vaultKind = MessageVault.classify(error)
        if vaultKind == .storageFull || vaultKind == .corrupt {
            return .terminalFailure
        }
        if error is AuthenticationManager.SessionFailure {
            return .terminalFailure
        }
        if let failure = error as? ServiceFailure {
            return classifyServiceFailure(failure)
        }
        if let isTerminalGroup = ChatSession.isTerminalGroupQuickReplyError(error) {
            return isTerminalGroup ? .terminalFailure : .queuedOffline
        }
        if error is URLError || error is CancellationError {
            return .queuedOffline
        }
        return .terminalFailure
    }

    private static func classifyServiceFailure(_ failure: ServiceFailure) -> ReplyOutcome {
        if terminalErrorCodes.contains(failure.code) || failure.status == 401 || failure.status == 403 {
            return .terminalFailure
        }
        if ChatSession.terminalSendState(failure) != nil || ChatSession.terminalDraftState(failure) != nil {
            return .terminalFailure
        }
        if failure.status == 0 || failure.status == 408 || failure.status == 429 || failure.status >= 500 {
            return .queuedOffline
        }
        return .terminalFailure
    }

    // MARK: - Transient Ownership Coordination

    @MainActor static func awaitTransientFinish() async {
        guard inFlightTransient else { return }
        await withCheckedContinuation { continuation in
            guard inFlightTransient else {
                continuation.resume()
                return
            }
            transientWaiters.append(continuation)
        }
    }

    @MainActor private static func beginTransientSlot() async {
        while inFlightTransient {
            await awaitTransientFinish()
        }
        inFlightTransient = true
    }

    @MainActor private static func endTransientSlot() {
        inFlightTransient = false
        let waiters = transientWaiters
        transientWaiters.removeAll()
        for waiter in waiters {
            waiter.resume()
        }
    }

    // MARK: - Reply Dispatch Entry Points

    @MainActor static func handleReplyResponse(
        _ response: UNTextInputNotificationResponse,
        center: UNUserNotificationCenter = .current()
    ) async {
        let payload = Payload(
            rawText: response.userText,
            originalTitle: response.notification.request.content.title,
            userInfo: response.notification.request.content.userInfo
        )
        await handleReplyPayload(payload, center: center)
    }

    @MainActor static func handleReplyPayload(
        _ payload: Payload,
        center: UNUserNotificationCenter = .current()
    ) async {
        guard let text = validatedReplyText(payload.rawText), let target = payload.target else { return }
        switch checkAccountDeletion() {
        case .active:
            return
        case .locked:
            await postOutcomeNotification(.terminalFailure, for: payload, target: target, badge: nil, center: center)
            return
        case .clear:
            break
        }
        let lease = BackgroundTaskLease(name: "vipi-quick-reply")
        defer { lease.end() }
        if lease.wasLeaseDenied && UIApplication.shared.applicationState == .background {
            await postOutcomeNotification(.terminalFailure, for: payload, target: target, badge: nil, center: center)
            return
        }
        let result: ReplyExecutionResult?
        if let liveChat = PushNotifications.shared.attachedChat, !liveChat.closed {
            result = await handleWithLiveSession(
                liveChat, text: text, target: target, localMessageID: payload.localMessageID, lease: lease)
        } else {
            result = await handleWithTransientSession(
                text: text, target: target, localMessageID: payload.localMessageID, lease: lease)
        }
        guard let result else { return }
        await postOutcomeNotification(
            result.outcome, for: payload, target: target, badge: result.badgeCount, center: center)
    }

    // MARK: - Case 1: Live ChatSession

    @MainActor private static func handleWithLiveSession(
        _ liveChat: ChatSession,
        text: String,
        target: Target,
        localMessageID: UUID?,
        lease: BackgroundTaskLease
    ) async -> ReplyExecutionResult? {
        guard liveChat.profile?.id == target.account else { return nil }
        guard liveChat.ready, !liveChat.needsReauthentication, !liveChat.guestExpired else {
            return ReplyExecutionResult(outcome: .terminalFailure, badgeCount: nil)
        }
        liveChat.quickReplyActive = true
        liveChat.backgroundSuspendTask?.cancel()
        liveChat.backgroundSuspendTask = nil
        defer {
            liveChat.quickReplyActive = false
            if UIApplication.shared.applicationState == .background {
                liveChat.prepareForBackgroundSuspension()
            }
        }
        return await runBoundedReply(
            session: liveChat, text: text, target: target, localMessageID: localMessageID,
            runStart: false, lease: lease)
    }

    // MARK: - Case 2: Cold-Killed Transient ChatSession

    @MainActor static func openCachedVaultAndGroups(
        on session: ChatSession,
        expectedAccount: UUID
    ) throws -> Bool {
        guard let cachedProfile = session.profile, cachedProfile.id == expectedAccount else {
            return false
        }
        try session.open(cachedProfile)
        if !session.isGuestAccount, let vault = session.vault, let core = session.core {
            try? session.openGroups(vault, core: core)
        }
        return true
    }

    @MainActor private static func handleWithTransientSession(
        text: String,
        target: Target,
        localMessageID: UUID?,
        lease: BackgroundTaskLease
    ) async -> ReplyExecutionResult? {
        await beginTransientSlot()
        defer { endTransientSlot() }
        // Re-check after waiting in case `ConnectedChatRoot` attached a live session.
        if let liveChat = PushNotifications.shared.attachedChat, !liveChat.closed {
            return await handleWithLiveSession(
                liveChat, text: text, target: target, localMessageID: localMessageID, lease: lease)
        }
        let auth = PushNotifications.shared.boundAuthentication ?? AuthenticationManager()
        auth.reloadSessionIfNeeded()
        guard let vipiSession = auth.session else {
            return ReplyExecutionResult(outcome: .terminalFailure, badgeCount: nil)
        }
        guard cachedAccountMatches(userID: vipiSession.userID, expected: target.account) else {
            return nil
        }
        let transient: ChatSession
        do {
            transient = try ChatSession(
                authentication: auth, userID: vipiSession.userID, startInBackground: true)
        } catch {
            return ReplyExecutionResult(outcome: classifyError(error), badgeCount: nil)
        }
        transient.quickReplyActive = true
        defer {
            transient.quickReplyActive = false
            transient.backgroundSuspendTask?.cancel()
            transient.backgroundSuspendTask = nil
            if let vault = transient.vault {
                try? vault.checkpointAndSuspend(
                    passive: true,
                    skipCheckpoint: { lease.hasExpired || lease.wasLeaseDenied }
                )
            }
            try? transient.close()
        }
        do {
            guard try openCachedVaultAndGroups(on: transient, expectedAccount: target.account) else {
                return nil
            }
        } catch {
            return ReplyExecutionResult(outcome: classifyError(error), badgeCount: nil)
        }
        guard !transient.guestExpired, !transient.needsReauthentication else {
            return ReplyExecutionResult(outcome: .terminalFailure, badgeCount: nil)
        }
        return await runBoundedReply(
            session: transient, text: text, target: target, localMessageID: localMessageID,
            runStart: true, lease: lease)
    }

    // MARK: - Bounded Send, Commit Inspection & Read Receipt

    @MainActor private static func runBoundedReply(
        session: ChatSession,
        text: String,
        target: Target,
        localMessageID: UUID?,
        runStart: Bool,
        lease: BackgroundTaskLease
    ) async -> ReplyExecutionResult {
        let trackedMessageID = OSAllocatedUnfairLock<UUID?>(initialState: nil)
        return await withCheckedContinuation { continuation in
            let gate = OSAllocatedUnfairLock(initialState: (resumed: false, timer: Task<Void, Never>?.none))
            let finish: @Sendable (ReplyExecutionResult) -> Void = { result in
                let popped = gate.withLock { state -> (Bool, Task<Void, Never>?) in
                    guard !state.resumed else { return (false, nil) }
                    state.resumed = true
                    let timer = state.timer
                    state.timer = nil
                    return (true, timer)
                }
                popped.1?.cancel()
                if popped.0 { continuation.resume(returning: result) }
            }
            let worker = Task { @MainActor in
                let result = await executeSendFlow(
                    session: session, text: text, target: target, localMessageID: localMessageID,
                    runStart: runStart, trackedMessageID: trackedMessageID)
                finish(result)
            }
            let timeoutMs = Int64((transientTimeoutSeconds * 1_000).rounded())
            let timer = Task {
                try? await Task.sleep(for: .milliseconds(timeoutMs))
                worker.cancel()
                let committed = trackedMessageID.withLock { $0 != nil }
                finish(ReplyExecutionResult(outcome: committed ? .queuedOffline : .terminalFailure, badgeCount: nil))
            }
            lease.setExpirationHandler {
                worker.cancel()
                timer.cancel()
                let committed = trackedMessageID.withLock { $0 != nil }
                finish(ReplyExecutionResult(outcome: committed ? .queuedOffline : .terminalFailure, badgeCount: nil))
            }
            let cancelTimer = gate.withLock { state -> Bool in
                if state.resumed { return true }
                state.timer = timer
                return false
            }
            if cancelTimer { timer.cancel() }
        }
    }

    @MainActor static func executeSendFlow(
        session: ChatSession,
        text: String,
        target: Target,
        localMessageID: UUID?,
        runStart: Bool,
        trackedMessageID: OSAllocatedUnfairLock<UUID?>
    ) async -> ReplyExecutionResult {
        if runStart && !session.ready {
            await session.start()
            guard !session.closed, !Task.isCancelled else {
                return ReplyExecutionResult(outcome: .queuedOffline, badgeCount: nil)
            }
            guard !session.needsReauthentication, !session.needsDeviceReplacement,
                !session.guestExpired, session.ready
            else {
                return ReplyExecutionResult(outcome: .terminalFailure, badgeCount: nil)
            }
        }
        let outcome: ReplyOutcome
        switch target {
        case .direct(_, let peer):
            outcome = await sendDirectReply(
                session: session, peer: peer, text: text, trackedMessageID: trackedMessageID)
        case .group(_, let groupID):
            outcome = await sendGroupReply(
                session: session, groupID: groupID, localMessageID: localMessageID,
                text: text, trackedMessageID: trackedMessageID)
        }
        var badge: Int?
        if outcome == .sent, let vault = session.vault {
            badge = await computeUnreadBadge(vault: vault, account: target.account)
        }
        return ReplyExecutionResult(outcome: outcome, badgeCount: badge)
    }

    @MainActor private static func sendDirectReply(
        session: ChatSession,
        peer: UUID,
        text: String,
        trackedMessageID: OSAllocatedUnfairLock<UUID?>
    ) async -> ReplyOutcome {
        let messageID: UUID
        do {
            messageID = try session.send(text, peer: peer)
            trackedMessageID.withLock { $0 = messageID }
        } catch {
            return classifyError(error)
        }
        await session.synchronizeWaitingForCompletion()
        if session.needsReauthentication || session.needsDeviceReplacement || session.guestExpired {
            return .terminalFailure
        }
        guard let vault = session.vault else { return .queuedOffline }
        let outcome = await inspectDirectOutcome(vault: vault, messageID: messageID)
        if outcome == .sent {
            try? session.markRead(peer)
        }
        return outcome
    }

    @MainActor private static func sendGroupReply(
        session: ChatSession,
        groupID: UUID,
        localMessageID: UUID?,
        text: String,
        trackedMessageID: OSAllocatedUnfairLock<UUID?>
    ) async -> ReplyOutcome {
        let outcome = await session.sendQuickReplyGroup(
            groupID: groupID,
            localMessageID: localMessageID,
            text: text,
            onCommitted: { messageID in trackedMessageID.withLock { $0 = messageID } }
        )
        if session.needsReauthentication || session.needsDeviceReplacement || session.guestExpired {
            return .terminalFailure
        }
        switch outcome {
        case .sent: return .sent
        case .queuedOffline: return .queuedOffline
        case .terminalFailure: return .terminalFailure
        }
    }

    private static func inspectDirectOutcome(vault: MessageVault, messageID: UUID) async -> ReplyOutcome {
        let key = messageID.uuidString.lowercased()
        return await Task.detached(priority: .utility) {
            let decoder = JSONDecoder()
            let state: String? = try? vault.readTransaction {
                if let outData = try vault.get("outgoing", key),
                    let stored = try? decoder.decode(StoredChat.self, from: outData)
                {
                    return stored.state
                }
                if let draftData = try vault.get("draft", key),
                    let draft = try? decoder.decode(DraftChat.self, from: draftData)
                {
                    return draft.state
                }
                return nil
            }
            guard let state else { return .queuedOffline }
            if ["accepted", "delivered", "read"].contains(state) { return .sent }
            if ["failed", "expired"].contains(state) { return .terminalFailure }
            return .queuedOffline
        }.value
    }

    private static func computeUnreadBadge(vault: MessageVault, account: UUID) async -> Int? {
        await Task.detached(priority: .utility) {
            try? vault.readTransaction {
                try NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: account)
            }
        }.value
    }

    // MARK: - Outcome Notifications

    @MainActor private static func postOutcomeNotification(
        _ outcome: ReplyOutcome,
        for payload: Payload,
        target: Target,
        badge: Int?,
        center: UNUserNotificationCenter
    ) async {
        switch outcome {
        case .sent:
            let delivered = await center.deliveredNotifications()
            let matchingIDs =
                delivered
                .filter { $0.request.content.threadIdentifier == target.threadIdentifier }
                .map(\.request.identifier)
            if !matchingIDs.isEmpty {
                center.removeDeliveredNotifications(withIdentifiers: matchingIDs)
            }
            if let badge {
                try? await center.setBadgeCount(max(0, badge))
            }
        case .queuedOffline:
            let content = UNMutableNotificationContent()
            content.title = payload.originalTitle
            content.body = String(localized: "Will send when you’re back online")
            content.threadIdentifier = target.threadIdentifier
            content.sound = nil
            content.userInfo = payload.sanitizedUserInfo
            let request = UNNotificationRequest(
                identifier: "vipi-quick-reply-\(target.threadIdentifier)",
                content: content,
                trigger: nil
            )
            try? await center.add(request)
        case .terminalFailure:
            let content = UNMutableNotificationContent()
            content.title = payload.originalTitle
            content.body = String(localized: "Couldn’t send reply — tap to open")
            content.threadIdentifier = target.threadIdentifier
            content.sound = VipiDefaultNotificationSound.notificationSound(isReply: false, messageId: nil)
            content.userInfo = payload.sanitizedUserInfo
            let request = UNNotificationRequest(
                identifier: "vipi-quick-reply-\(target.threadIdentifier)",
                content: content,
                trigger: nil
            )
            try? await center.add(request)
        }
    }

    private static func checkAccountDeletion() -> DeletionCheckResult {
        do {
            return try KeychainStore.read(account: "account-deletion") != nil ? .active : .clear
        } catch {
            Self.logger.notice("quick_reply_deletion_check_locked")
            return .locked
        }
    }

    private static func cachedAccountMatches(userID: String, expected: UUID) -> Bool {
        guard let data = try? KeychainStore.read(account: "profile-" + userID),
            let profile = try? JSONDecoder().decode(ChatProfile.self, from: data)
        else { return false }
        return profile.id == expected
    }
}
