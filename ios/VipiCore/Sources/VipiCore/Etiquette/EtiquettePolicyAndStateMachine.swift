import Foundation

/// Receiver account lifecycle state for fail-closed notification policy evaluation.
public enum EtiquetteAccountState: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case active = "active"
    case signedOut = "signed_out"
    case erasing = "erasing"
    case deviceReplaced = "device_replaced"

    public static func fromWire(_ raw: String?) -> EtiquetteAccountState {
        guard let raw, let parsed = EtiquetteAccountState(rawValue: raw) else {
            return .signedOut
        }
        return parsed
    }
}

/// Per-contact downtime rule configured on Contact Profile Sheet (`etiquette-contact-policy`).
public enum ContactEtiquetteOverride: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case `default` = "default"
    case vip = "vip"
    case quiet = "quiet"

    public static func fromWire(_ raw: String?) -> ContactEtiquetteOverride {
        guard let raw, let parsed = ContactEtiquetteOverride(rawValue: raw) else {
            return .default
        }
        return parsed
    }
}

/// Authoritative receiver delivery action emitted by `EtiquettePolicy.resolve`.
public enum EtiquetteDecisionAction: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case drop = "drop"
    case silent = "silent"
    case suppress = "suppress"
    case gate = "gate"
    case `defer` = "defer"
    case normal = "normal"
}

/// Sound selection resolved by `EtiquettePolicy.resolve`.
public enum EtiquetteSoundDecision: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case none = "none"
    case `default` = "default"
    case customOrDefault = "custom_or_default"
}

/// OS interruption level (Vipi NEVER uses `time_sensitive` for text messages).
public enum EtiquetteInterruptionLevel: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case passive = "passive"
    case active = "active"
}

/// Full input vector for `EtiquettePolicy.resolve`.
public struct EtiquettePolicyInput: Equatable, Hashable, Sendable {
    public let nowMs: Int64
    public let createdAtMs: Int64
    public let accountState: EtiquetteAccountState
    public let isBlocked: Bool
    public let hasUnreviewedIdentityChange: Bool
    public let isNonTimelineControl: Bool
    public let isChatMuted: Bool
    public let isTrusted: Bool
    public let isGuestPeer: Bool
    public let osFocusActive: Bool
    public let contactOverride: ContactEtiquetteOverride
    public let vipUrgentOnly: Bool
    public let globalUrgentKnockEnabled: Bool
    public let lastUrgentKnockAtMs: Int64?
    public let receiverSchedule: LocalRoutineSchedule?
    public let senderMode: EtiquetteMode
    public let senderDeliverAtMs: Int64?
    public let isRepeatedBurst: Bool
    public let allowCustomSound: Bool
    public let senderBurstHoldSec: Int?
    public let existingBurstStartedAtMs: Int64?
    public let existingBurstFireAtMs: Int64?
    public let existingBurstCapAtMs: Int64?
    public let receiverEtiquetteMode: GroupEtiquettePreferenceMode
    public let receiverBurstHoldSec: Int?

    public init(
        nowMs: Int64,
        createdAtMs: Int64,
        accountState: EtiquetteAccountState = .active,
        isBlocked: Bool = false,
        hasUnreviewedIdentityChange: Bool = false,
        isNonTimelineControl: Bool = false,
        isChatMuted: Bool = false,
        isTrusted: Bool = true,
        isGuestPeer: Bool = false,
        osFocusActive: Bool = false,
        contactOverride: ContactEtiquetteOverride = .default,
        vipUrgentOnly: Bool = false,
        globalUrgentKnockEnabled: Bool = false,
        lastUrgentKnockAtMs: Int64? = nil,
        receiverSchedule: LocalRoutineSchedule? = nil,
        senderMode: EtiquetteMode = .standard,
        senderDeliverAtMs: Int64? = nil,
        isRepeatedBurst: Bool = false,
        allowCustomSound: Bool = true,
        senderBurstHoldSec: Int? = nil,
        existingBurstStartedAtMs: Int64? = nil,
        existingBurstFireAtMs: Int64? = nil,
        existingBurstCapAtMs: Int64? = nil,
        receiverEtiquetteMode: GroupEtiquettePreferenceMode = .default,
        receiverBurstHoldSec: Int? = nil
    ) {
        self.nowMs = nowMs
        self.createdAtMs = createdAtMs
        self.accountState = accountState
        self.isBlocked = isBlocked
        self.hasUnreviewedIdentityChange = hasUnreviewedIdentityChange
        self.isNonTimelineControl = isNonTimelineControl
        self.isChatMuted = isChatMuted
        self.isTrusted = isTrusted
        self.isGuestPeer = isGuestPeer
        self.osFocusActive = osFocusActive
        self.contactOverride = contactOverride
        self.vipUrgentOnly = vipUrgentOnly
        self.globalUrgentKnockEnabled = globalUrgentKnockEnabled
        self.lastUrgentKnockAtMs = lastUrgentKnockAtMs
        self.receiverSchedule = receiverSchedule
        self.senderMode = senderMode
        self.senderDeliverAtMs = senderDeliverAtMs
        self.isRepeatedBurst = isRepeatedBurst
        self.allowCustomSound = allowCustomSound
        self.senderBurstHoldSec = senderBurstHoldSec
        self.existingBurstStartedAtMs = existingBurstStartedAtMs
        self.existingBurstFireAtMs = existingBurstFireAtMs
        self.existingBurstCapAtMs = existingBurstCapAtMs
        self.receiverEtiquetteMode = receiverEtiquetteMode
        self.receiverBurstHoldSec = receiverBurstHoldSec
    }
}

/// Authoritative decision returned by `EtiquettePolicy.resolve`.
public struct EtiquettePolicyDecision: Equatable, Hashable, Sendable {
    public let action: EtiquetteDecisionAction
    public let reason: String
    public let deliverAlertAtMs: Int64?
    public let sound: EtiquetteSoundDecision
    public let interruption: EtiquetteInterruptionLevel
    public let isUrgentKnock: Bool
    public let recordUrgentKnockAtMs: Int64?
    public let senderSeesHoldStatus: Bool

    public init(
        action: EtiquetteDecisionAction,
        reason: String,
        deliverAlertAtMs: Int64?,
        sound: EtiquetteSoundDecision,
        interruption: EtiquetteInterruptionLevel,
        isUrgentKnock: Bool,
        recordUrgentKnockAtMs: Int64?,
        senderSeesHoldStatus: Bool
    ) {
        self.action = action
        self.reason = reason
        self.deliverAlertAtMs = deliverAlertAtMs
        self.sound = sound
        self.interruption = interruption
        self.isUrgentKnock = isUrgentKnock
        self.recordUrgentKnockAtMs = recordUrgentKnockAtMs
        self.senderSeesHoldStatus = senderSeesHoldStatus
    }
}

/// Single pure cross-platform receiver sovereignty policy engine (`EtiquettePolicy.resolve`).
public enum EtiquettePolicy: Sendable {
    public static let urgentKnockCooldownMs: Int64 = CallMePayload.urgentCooldownMs

    public static func isUrgentKnockEligible(
        nowMs: Int64,
        contactOverride: ContactEtiquetteOverride,
        globalUrgentKnockEnabled: Bool,
        lastUrgentKnockAtMs: Int64?
    ) -> Bool {
        guard globalUrgentKnockEnabled, contactOverride == .vip else {
            return false
        }
        guard let lastUrgentKnockAtMs else { return true }
        return (nowMs - lastUrgentKnockAtMs) >= urgentKnockCooldownMs
    }

    public static func resolve(_ input: EtiquettePolicyInput) -> EtiquettePolicyDecision {
        if let earlyDecision = evaluateHardGates(input) {
            return earlyDecision
        }

        let routineNow = input.receiverSchedule.map {
            LocalRoutineEngine.evaluate(schedule: $0, nowMs: input.nowMs)
        }
        let routineHoldEndNow = (routineNow?.isAlertHolding == true) ? routineNow?.holdEndsAtMs : nil
        let clampedSenderDefer = input.senderDeliverAtMs.map {
            min(max($0, input.createdAtMs), input.createdAtMs + EtiquettePayload.maxDeferHorizonMs)
        }

        if !input.isTrusted || input.isGuestPeer {
            return resolveUntrustedGate(
                input: input,
                routineHoldEndNow: routineHoldEndNow,
                clampedSenderDefer: clampedSenderDefer
            )
        }

        if input.contactOverride == .quiet {
            return quietDecision(action: .silent, reason: "contact_override_quiet")
        }
        if input.receiverEtiquetteMode == .silent {
            return quietDecision(action: .silent, reason: "receiver_etiquette_silent")
        }

        let senderTaggedHold =
            input.senderMode == .silent || input.senderMode == .defer || input.senderMode == .holdBurst
        let resolvedSound: EtiquetteSoundDecision = {
            if input.isRepeatedBurst { return .none }
            return input.allowCustomSound ? .customOrDefault : .default
        }()

        if input.contactOverride == .vip {
            return resolveVipContact(
                input: input,
                routineHoldEndNow: routineHoldEndNow,
                clampedSenderDefer: clampedSenderDefer,
                resolvedSound: resolvedSound,
                senderTaggedHold: senderTaggedHold
            )
        }

        if let holdEnd = routineHoldEndNow, holdEnd > input.nowMs {
            return resolveActiveReceiverRoutine(
                input: input,
                routineHoldEndNow: holdEnd,
                clampedSenderDefer: clampedSenderDefer,
                senderTaggedHold: senderTaggedHold
            )
        }

        if input.senderMode == .silent {
            return quietDecision(action: .silent, reason: "sender_silent", senderSeesHold: true)
        }

        if input.senderMode == .defer, let deferTarget = clampedSenderDefer, deferTarget > input.nowMs {
            return resolveOpenReceiverSenderDefer(input: input, clampedSenderDefer: deferTarget)
        }

        if input.senderMode == .holdBurst || input.receiverEtiquetteMode == .holdBurst {
            return resolveHoldBurstDecision(input: input, isVipSenderOverride: false)
        }

        return EtiquettePolicyDecision(
            action: .normal,
            reason: "standard_alert",
            deliverAlertAtMs: nil,
            sound: resolvedSound,
            interruption: .active,
            isUrgentKnock: false,
            recordUrgentKnockAtMs: nil,
            senderSeesHoldStatus: false
        )
    }

    private static func evaluateHardGates(_ input: EtiquettePolicyInput) -> EtiquettePolicyDecision? {
        if input.accountState != .active {
            return quietDecision(action: .drop, reason: "account_inactive")
        }
        if input.isBlocked || input.hasUnreviewedIdentityChange {
            return quietDecision(action: .drop, reason: "blocked_or_identity_changed")
        }
        if input.isNonTimelineControl {
            return quietDecision(action: .silent, reason: "non_timeline_control")
        }
        if input.isChatMuted {
            return quietDecision(action: .suppress, reason: "chat_muted")
        }
        return nil
    }

    private static func resolveUntrustedGate(
        input: EtiquettePolicyInput,
        routineHoldEndNow: Int64?,
        clampedSenderDefer: Int64?
    ) -> EtiquettePolicyDecision {
        let gatedDefer: Int64?
        if input.senderMode == .silent {
            gatedDefer = nil
        } else if let sDefer = clampedSenderDefer, let rEnd = routineHoldEndNow {
            gatedDefer = max(sDefer, rEnd)
        } else if let sDefer = clampedSenderDefer, sDefer > input.nowMs {
            gatedDefer = sDefer
        } else {
            gatedDefer = routineHoldEndNow
        }
        return EtiquettePolicyDecision(
            action: .gate,
            reason: "untrusted_request_gated",
            deliverAlertAtMs: gatedDefer,
            sound: .none,
            interruption: .passive,
            isUrgentKnock: false,
            recordUrgentKnockAtMs: nil,
            senderSeesHoldStatus: false
        )
    }

    private static func resolveActiveReceiverRoutine(
        input: EtiquettePolicyInput,
        routineHoldEndNow: Int64,
        clampedSenderDefer: Int64?,
        senderTaggedHold: Bool
    ) -> EtiquettePolicyDecision {
        if input.senderMode == .silent {
            return quietDecision(action: .silent, reason: "sender_silent", senderSeesHold: true)
        }
        let targetAt: Int64
        if input.senderMode == .defer, let sDefer = clampedSenderDefer {
            let allowedAtTarget =
                input.receiverSchedule.map {
                    LocalRoutineEngine.nextOpenAtOrAfter(schedule: $0, atMs: sDefer)
                } ?? sDefer
            targetAt = max(routineHoldEndNow, max(sDefer, allowedAtTarget))
        } else {
            targetAt = routineHoldEndNow
        }
        let reason: String
        switch input.senderMode {
        case .defer:
            reason = "sender_defer_extended_by_receiver_routine"
        case .holdBurst:
            reason = "hold_burst_extended_by_receiver_routine"
        default:
            reason =
                input.receiverEtiquetteMode == .holdBurst
                ? "hold_burst_extended_by_receiver_routine"
                : "receiver_routine_hold"
        }
        return EtiquettePolicyDecision(
            action: .defer,
            reason: reason,
            deliverAlertAtMs: targetAt,
            sound: .none,
            interruption: .passive,
            isUrgentKnock: false,
            recordUrgentKnockAtMs: nil,
            senderSeesHoldStatus: senderTaggedHold
        )
    }

    private static func resolveOpenReceiverSenderDefer(
        input: EtiquettePolicyInput,
        clampedSenderDefer: Int64
    ) -> EtiquettePolicyDecision {
        let allowedAtTarget =
            input.receiverSchedule.map {
                LocalRoutineEngine.nextOpenAtOrAfter(schedule: $0, atMs: clampedSenderDefer)
            } ?? clampedSenderDefer
        let finalDeliverAt = max(clampedSenderDefer, allowedAtTarget)
        let reason =
            finalDeliverAt > clampedSenderDefer
            ? "sender_defer_extended_by_receiver_routine"
            : "sender_defer"
        return EtiquettePolicyDecision(
            action: .defer,
            reason: reason,
            deliverAlertAtMs: finalDeliverAt,
            sound: .none,
            interruption: .passive,
            isUrgentKnock: false,
            recordUrgentKnockAtMs: nil,
            senderSeesHoldStatus: true
        )
    }

    private static func resolveVipContact(
        input: EtiquettePolicyInput,
        routineHoldEndNow: Int64?,
        clampedSenderDefer: Int64?,
        resolvedSound: EtiquetteSoundDecision,
        senderTaggedHold: Bool
    ) -> EtiquettePolicyDecision {
        if input.senderMode == .silent {
            return quietDecision(action: .silent, reason: "sender_silent", senderSeesHold: true)
        }
        if input.senderMode == .defer, let sDefer = clampedSenderDefer, sDefer > input.nowMs {
            return EtiquettePolicyDecision(
                action: .defer,
                reason: "vip_sender_defer",
                deliverAlertAtMs: sDefer,
                sound: .none,
                interruption: .passive,
                isUrgentKnock: false,
                recordUrgentKnockAtMs: nil,
                senderSeesHoldStatus: true
            )
        }
        if input.senderMode == .holdBurst {
            return resolveHoldBurstDecision(input: input, isVipSenderOverride: true)
        }
        if input.senderMode == .urgentKnock {
            let granted = isUrgentKnockEligible(
                nowMs: input.nowMs,
                contactOverride: input.contactOverride,
                globalUrgentKnockEnabled: input.globalUrgentKnockEnabled,
                lastUrgentKnockAtMs: input.lastUrgentKnockAtMs
            )
            if granted {
                return EtiquettePolicyDecision(
                    action: .normal,
                    reason: "urgent_knock_breakthrough",
                    deliverAlertAtMs: nil,
                    sound: resolvedSound,
                    interruption: .active,
                    isUrgentKnock: true,
                    recordUrgentKnockAtMs: input.nowMs,
                    senderSeesHoldStatus: false
                )
            }
            if input.vipUrgentOnly, let holdEnd = routineHoldEndNow, holdEnd > input.nowMs {
                return EtiquettePolicyDecision(
                    action: .defer,
                    reason: "urgent_knock_denied_routine_hold",
                    deliverAlertAtMs: holdEnd,
                    sound: .none,
                    interruption: .passive,
                    isUrgentKnock: false,
                    recordUrgentKnockAtMs: nil,
                    senderSeesHoldStatus: false
                )
            }
        }
        if input.vipUrgentOnly, let holdEnd = routineHoldEndNow, holdEnd > input.nowMs {
            return EtiquettePolicyDecision(
                action: .defer,
                reason: "receiver_routine_hold",
                deliverAlertAtMs: holdEnd,
                sound: .none,
                interruption: .passive,
                isUrgentKnock: false,
                recordUrgentKnockAtMs: nil,
                senderSeesHoldStatus: senderTaggedHold
            )
        }
        let reason =
            (routineHoldEndNow != nil && (routineHoldEndNow ?? 0) > input.nowMs)
            ? "vip_routine_bypass"
            : "standard_alert"
        return EtiquettePolicyDecision(
            action: .normal,
            reason: reason,
            deliverAlertAtMs: nil,
            sound: resolvedSound,
            interruption: .active,
            isUrgentKnock: false,
            recordUrgentKnockAtMs: nil,
            senderSeesHoldStatus: false
        )
    }

    private static func resolveHoldBurstDecision(
        input: EtiquettePolicyInput,
        isVipSenderOverride: Bool
    ) -> EtiquettePolicyDecision {
        let sHold =
            input.senderMode == .holdBurst ? HoldBurstCoalescer.clampHoldSeconds(input.senderBurstHoldSec) : 0
        let rHold =
            input.receiverEtiquetteMode == .holdBurst
            ? HoldBurstCoalescer.clampHoldSeconds(input.receiverBurstHoldSec) : 0
        let best = max(sHold, rHold)
        let effectiveHoldSec = HoldBurstCoalescer.clampHoldSeconds(best > 0 ? best : nil)
        let existingWindow: HoldBurstWindowState?
        if let start = input.existingBurstStartedAtMs,
            let fire = input.existingBurstFireAtMs,
            let cap = input.existingBurstCapAtMs
        {
            existingWindow = HoldBurstWindowState(
                burstStartedAtMs: start,
                burstCapAtMs: cap,
                fireAtMs: fire,
                holdSeconds: effectiveHoldSec,
                messageIds: []
            )
        } else {
            existingWindow = nil
        }
        let step = HoldBurstCoalescer.scheduleOrCoalesce(
            existing: existingWindow,
            messageId: "policy-eval",
            nowMs: input.nowMs,
            requestedHoldSec: effectiveHoldSec,
            receiverSchedule: isVipSenderOverride ? nil : input.receiverSchedule
        )
        let reason: String
        if isVipSenderOverride {
            reason = "vip_sender_hold_burst"
        } else if step.overriddenByQuietWindow {
            reason = "hold_burst_extended_by_receiver_routine"
        } else if input.senderMode == .holdBurst {
            reason = "sender_hold_burst"
        } else {
            reason = "receiver_hold_burst"
        }
        return EtiquettePolicyDecision(
            action: .defer,
            reason: reason,
            deliverAlertAtMs: step.releaseAtMs,
            sound: .none,
            interruption: .passive,
            isUrgentKnock: false,
            recordUrgentKnockAtMs: nil,
            senderSeesHoldStatus: input.senderMode == .holdBurst
        )
    }

    private static func quietDecision(
        action: EtiquetteDecisionAction,
        reason: String,
        senderSeesHold: Bool = false
    ) -> EtiquettePolicyDecision {
        EtiquettePolicyDecision(
            action: action,
            reason: reason,
            deliverAlertAtMs: nil,
            sound: .none,
            interruption: .passive,
            isUrgentKnock: false,
            recordUrgentKnockAtMs: nil,
            senderSeesHoldStatus: senderSeesHold
        )
    }
}

/// Single held message entry persisted in `MessageVault` (`deferred-alert`).
public struct HeldDeferredMessage: Codable, Equatable, Hashable, Sendable {
    public let messageId: String
    public let releaseAtMs: Int64

    public init(messageId: String, releaseAtMs: Int64) {
        self.messageId = messageId
        self.releaseAtMs = releaseAtMs
    }
}

/// Pure deterministic `Held -> Released` thread unread, archive, and collapsed-alarm state.
public struct DeferredThreadState: Equatable, Hashable, Sendable {
    public let releasedUnreadCount: Int
    public let manualUnread: Bool
    public let archived: Bool
    public let muted: Bool
    public let heldMessages: [HeldDeferredMessage]
    public let firedNotificationsCount: Int
    public let lastCollapsedNotificationCount: Int

    public init(
        releasedUnreadCount: Int = 0,
        manualUnread: Bool = false,
        archived: Bool = false,
        muted: Bool = false,
        heldMessages: [HeldDeferredMessage] = [],
        firedNotificationsCount: Int = 0,
        lastCollapsedNotificationCount: Int = 0
    ) {
        self.releasedUnreadCount = releasedUnreadCount
        self.manualUnread = manualUnread
        self.archived = archived
        self.muted = muted
        self.heldMessages = heldMessages
        self.firedNotificationsCount = firedNotificationsCount
        self.lastCollapsedNotificationCount = lastCollapsedNotificationCount
    }

    public var visibleUnreadCount: Int {
        releasedUnreadCount
    }

    public var showsUnreadDot: Bool {
        visibleUnreadCount > 0 || manualUnread
    }

    public var appBadgeContribution: Int {
        if muted || archived { return 0 }
        if visibleUnreadCount > 0 { return visibleUnreadCount }
        return manualUnread ? 1 : 0
    }

    public var pendingOsAlarmAtMs: Int64? {
        guard !muted else { return nil }
        return heldMessages.map(\.releaseAtMs).min()
    }
}

/// Events processed by `DeferredThreadStateMachine`.
public enum DeferredThreadEvent: Equatable, Hashable, Sendable {
    case incomingControl
    case incomingWhisper(messageId: String)
    case incomingImmediateAlert(messageId: String)
    case incomingDeferredHold(messageId: String, releaseAtMs: Int64, nowMs: Int64)
    case advanceClock(
        nowMs: Int64,
        isBlocked: Bool = false,
        hasUnreviewedIdentityChange: Bool = false,
        isAccountActive: Bool = true
    )
    case openOrReadThread
    case deleteOrExpireMessage(messageId: String)
    case setMuted(Bool)
    case peerBlockedOrIdentityChanged
    case peerUntrusted
    case accountSignedOutOrErased
    case manualReleaseNow
}

/// Pure state machine driving `Held -> Released` transitions and `.vipihistory` alarm stripping.
public enum DeferredThreadStateMachine: Sendable {
    public static let historyBackupStrippedVaultKinds: Set<String> = [
        "deferred-alert",
        "deferred-alert-meta",
        "peer-routine-hint",
        "sent-routine-hint"
    ]

    public static func shouldStripVaultKindFromBackup(_ vaultKind: String) -> Bool {
        historyBackupStrippedVaultKinds.contains(vaultKind)
    }

    public static func step(state: DeferredThreadState, event: DeferredThreadEvent) -> DeferredThreadState {
        switch event {
        case .incomingControl, .incomingWhisper:
            return state
        case .incomingImmediateAlert:
            let nextFired = state.muted ? state.firedNotificationsCount : state.firedNotificationsCount + 1
            return DeferredThreadState(
                releasedUnreadCount: state.releasedUnreadCount + 1,
                manualUnread: state.manualUnread,
                archived: state.muted ? state.archived : false,
                muted: state.muted,
                heldMessages: state.heldMessages,
                firedNotificationsCount: nextFired,
                lastCollapsedNotificationCount: state.muted ? state.lastCollapsedNotificationCount : 1
            )
        case .incomingDeferredHold(let messageId, let releaseAtMs, let nowMs):
            if releaseAtMs <= nowMs {
                return step(state: state, event: .incomingImmediateAlert(messageId: messageId))
            }
            if state.heldMessages.contains(where: { $0.messageId == messageId }) {
                return state
            }
            let added = HeldDeferredMessage(messageId: messageId, releaseAtMs: releaseAtMs)
            return DeferredThreadState(
                releasedUnreadCount: state.releasedUnreadCount,
                manualUnread: state.manualUnread,
                archived: state.archived,
                muted: state.muted,
                heldMessages: state.heldMessages + [added],
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        case .advanceClock(let nowMs, let isBlocked, let hasIdentityChange, let isAccountActive):
            let failClosed = !isAccountActive || isBlocked || hasIdentityChange
            return advanceClock(state: state, nowMs: nowMs, failClosed: failClosed)
        case .openOrReadThread:
            return DeferredThreadState(
                releasedUnreadCount: 0,
                manualUnread: false,
                archived: state.archived,
                muted: state.muted,
                heldMessages: [],
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        case .deleteOrExpireMessage(let messageId):
            return DeferredThreadState(
                releasedUnreadCount: state.releasedUnreadCount,
                manualUnread: state.manualUnread,
                archived: state.archived,
                muted: state.muted,
                heldMessages: state.heldMessages.filter { $0.messageId != messageId },
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        case .setMuted(let muted):
            return DeferredThreadState(
                releasedUnreadCount: state.releasedUnreadCount,
                manualUnread: state.manualUnread,
                archived: state.archived,
                muted: muted,
                heldMessages: state.heldMessages,
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        case .peerBlockedOrIdentityChanged, .peerUntrusted:
            return DeferredThreadState(
                releasedUnreadCount: state.releasedUnreadCount,
                manualUnread: state.manualUnread,
                archived: state.archived,
                muted: state.muted,
                heldMessages: [],
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        case .accountSignedOutOrErased:
            return DeferredThreadState(
                releasedUnreadCount: 0,
                manualUnread: false,
                archived: false,
                muted: false,
                heldMessages: [],
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        case .manualReleaseNow:
            guard !state.heldMessages.isEmpty else { return state }
            return DeferredThreadState(
                releasedUnreadCount: state.releasedUnreadCount + state.heldMessages.count,
                manualUnread: state.manualUnread,
                archived: state.muted ? state.archived : false,
                muted: state.muted,
                heldMessages: [],
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        }
    }

    private static func advanceClock(
        state: DeferredThreadState,
        nowMs: Int64,
        failClosed: Bool
    ) -> DeferredThreadState {
        if failClosed {
            return DeferredThreadState(
                releasedUnreadCount: state.releasedUnreadCount,
                manualUnread: state.manualUnread,
                archived: state.archived,
                muted: state.muted,
                heldMessages: [],
                firedNotificationsCount: state.firedNotificationsCount,
                lastCollapsedNotificationCount: state.lastCollapsedNotificationCount
            )
        }
        let due = state.heldMessages.filter { $0.releaseAtMs <= nowMs }
        guard !due.isEmpty else { return state }
        let remaining = state.heldMessages.filter { $0.releaseAtMs > nowMs }
        let nextFired = state.muted ? state.firedNotificationsCount : state.firedNotificationsCount + 1
        return DeferredThreadState(
            releasedUnreadCount: state.releasedUnreadCount + due.count,
            manualUnread: state.manualUnread,
            archived: state.muted ? state.archived : false,
            muted: state.muted,
            heldMessages: remaining,
            firedNotificationsCount: nextFired,
            lastCollapsedNotificationCount: state.muted ? state.lastCollapsedNotificationCount : due.count
        )
    }
}
