import CryptoKit
import Foundation
import LibSignalClient
import VipiCore
import os

/// Ownership: Groups v2 encrypted Notification Service Extension envelope decoder, Sender Key
/// decryptor, local-vault `already_delivered` fallback, and shared unread badge counter.
/// Threading: Executes synchronously inside brief `MessageVault` transactions (closed before
/// any network or translation step) with zero dependency on UI or `Groups/` target files so
/// `VipiNotificationService.appex` stays clean and well under iOS's 24 MiB Jetsam ceiling.
/// Security: Enforces grant/consent/device checks, active v2 roster + approved-membership checks,
/// block/unreviewed-identity gates, and `SenderKeyMessage.distributionId == group_id` binding;
/// never consumes `kind == "control"` Sender Key iterations in NSE.
struct NotificationGroupV2Envelope: Decodable, Sendable {
    static let senderKeyCipherType = 7
    static let maxMessages = 8
    static let maxClockSkewMs: Int64 = 300_000
    static let maxBroadcastTTLMs: Int64 = 7 * 86_400_000 + 300_000
    static let maxQuarantinedPerGroup = 128
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "nse-group-v2")

    struct Item: Decodable, Sendable {
        let id: UUID
        let message_id: UUID
        let seq: Int
        let epoch: Int
        let kind: String
        let sender_id: UUID
        let sender_device_id: UUID
        let sender_display_name: String?
        let cipher_type: Int
        let ciphertext: Data
        let attachment_ids: [UUID]
        let created_at: String
        let created_at_ms: Int64?
        let expires_at: String
        let silent: Bool
    }

    struct PreviewCard: Sendable {
        let groupID: UUID
        let messageID: UUID
        let title: String
        let body: String
        let repeated: Bool
        let didCommitNewMessage: Bool
        let badgeCount: Int
        let resolvedSound: CustomSoundStore.NotificationSoundOutcome
        var isReply: Bool = false
    }

    let kind: String
    let group_id: UUID
    let broadcast_id: UUID
    let seq: Int
    let already_delivered: Bool?
    let accepted_at: Double
    let accepted_at_ms: Int64?
    let messages: [Item]

    // MARK: - Canonical Vault Mirror Records (Match GroupsStore / GroupsModels JSON Byte-for-Byte)

    struct StoredRoster: Decodable {
        struct Member: Decodable { let user_id: UUID }
        let id: UUID
        let title: String
        let epoch: Int
        let state: String
        let members: [Member]?
        let encrypted_title: Data?
        let protocol_version: Int?
        let push_level: String?
        let member_count: Int?
        var etiquette_mode: String? = nil
        var burst_hold_seconds: Int? = nil

        var effectiveProtocolVersion: Int { protocol_version ?? 1 }
        var effectiveMemberCount: Int { max(members?.count ?? 0, member_count ?? 0) }
        var resolvedPushLevel: GroupPushLevel {
            push_level.flatMap(GroupPushLevel.init(rawValue:))
                ?? GroupsV2Policy.behavior(for: effectiveMemberCount).defaultPushLevel
        }
        var resolvedEtiquettePreference: GroupEtiquettePreference {
            GroupEtiquettePreference.fromWire(modeRaw: etiquette_mode, burstHoldSeconds: burst_hold_seconds)
        }
        var largeRoomBehavior: GroupLargeRoomBehavior {
            GroupsV2Policy.behavior(for: effectiveMemberCount)
        }
    }

    private struct StoredApprovedRoster: Decodable {
        struct Member: Decodable { let user_id: UUID }
        let members: [Member]
    }

    private struct StoredTitleKey: Decodable {
        let epoch: Int
        let key: Data
    }

    private struct StoredMemberName: Decodable {
        let display_name: String
    }

    private struct StoredHistoryMeta: Codable {
        var before: String?
        var done: Bool
    }

    struct StoredPreferences: Codable, Equatable {
        static let maxExplicitUnreadIDs = 256
        var muted: Bool = false
        var pinned_at_ms: Int64? = nil
        var archived: Bool = false
        var manual_unread: Bool = false
        var lastReadTimestamp: Int64? = nil
        var lastReadMessageID: UUID? = nil
        var outOfOrderReadIDs: [UUID]? = nil
        var explicitUnreadIDs: [UUID]? = nil
        var pendingLegacyReads: [UUID]? = nil
        var readIDs: [UUID]? = nil
        var draft: String = ""

        private enum CodingKeys: String, CodingKey {
            case muted, pinned_at_ms, archived, manual_unread, lastReadTimestamp, lastReadMessageID,
                outOfOrderReadIDs, explicitUnreadIDs, pendingLegacyReads, readIDs, draft
        }

        init(
            muted: Bool = false,
            pinned_at_ms: Int64? = nil,
            archived: Bool = false,
            manual_unread: Bool = false,
            lastReadTimestamp: Int64? = nil,
            lastReadMessageID: UUID? = nil,
            outOfOrderReadIDs: [UUID]? = nil,
            explicitUnreadIDs: [UUID]? = nil,
            pendingLegacyReads: [UUID]? = nil,
            readIDs: [UUID]? = nil,
            draft: String = ""
        ) {
            self.muted = muted
            self.pinned_at_ms = pinned_at_ms
            self.archived = archived
            self.manual_unread = manual_unread
            self.lastReadTimestamp = lastReadTimestamp
            self.lastReadMessageID = lastReadMessageID
            self.outOfOrderReadIDs = outOfOrderReadIDs
            self.explicitUnreadIDs = explicitUnreadIDs
            self.pendingLegacyReads = pendingLegacyReads
            self.readIDs = readIDs
            self.draft = draft
        }

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            muted = try c.decodeIfPresent(Bool.self, forKey: .muted) ?? false
            pinned_at_ms = try c.decodeIfPresent(Int64.self, forKey: .pinned_at_ms)
            archived = try c.decodeIfPresent(Bool.self, forKey: .archived) ?? false
            manual_unread = try c.decodeIfPresent(Bool.self, forKey: .manual_unread) ?? false
            lastReadTimestamp = try c.decodeIfPresent(Int64.self, forKey: .lastReadTimestamp)
            lastReadMessageID = try c.decodeIfPresent(UUID.self, forKey: .lastReadMessageID)
            outOfOrderReadIDs = try c.decodeIfPresent([UUID].self, forKey: .outOfOrderReadIDs)
            explicitUnreadIDs = try c.decodeIfPresent([UUID].self, forKey: .explicitUnreadIDs)
            pendingLegacyReads = try c.decodeIfPresent([UUID].self, forKey: .pendingLegacyReads)
            readIDs = try c.decodeIfPresent([UUID].self, forKey: .readIDs)
            draft = try c.decodeIfPresent(String.self, forKey: .draft) ?? ""
        }

        func encode(to encoder: Encoder) throws {
            var c = encoder.container(keyedBy: CodingKeys.self)
            try c.encode(muted, forKey: .muted)
            try c.encodeIfPresent(pinned_at_ms, forKey: .pinned_at_ms)
            try c.encode(archived, forKey: .archived)
            try c.encode(manual_unread, forKey: .manual_unread)
            try c.encodeIfPresent(lastReadTimestamp, forKey: .lastReadTimestamp)
            try c.encodeIfPresent(lastReadMessageID, forKey: .lastReadMessageID)
            try c.encodeIfPresent(outOfOrderReadIDs, forKey: .outOfOrderReadIDs)
            try c.encodeIfPresent(explicitUnreadIDs, forKey: .explicitUnreadIDs)
            try c.encodeIfPresent(pendingLegacyReads, forKey: .pendingLegacyReads)
            try c.encodeIfPresent(readIDs, forKey: .readIDs)
            try c.encode(draft, forKey: .draft)
        }

        func isRead(id: UUID, createdAt: Int64) -> Bool {
            if explicitUnreadIDs?.contains(id) == true { return false }
            if let ts = lastReadTimestamp {
                if createdAt < ts { return true }
                if createdAt == ts {
                    guard let lastID = lastReadMessageID else { return true }
                    if id.uuidString.lowercased() <= lastID.uuidString.lowercased() { return true }
                }
            }
            return outOfOrderReadIDs?.contains(id) == true
                || pendingLegacyReads?.contains(id) == true
                || readIDs?.contains(id) == true
        }

        func isAtOrBeforeWatermark(id: UUID, createdAt: Int64) -> Bool {
            guard let ts = lastReadTimestamp else { return false }
            if createdAt < ts { return true }
            if createdAt == ts {
                guard let lastID = lastReadMessageID else { return true }
                return id.uuidString.lowercased() <= lastID.uuidString.lowercased()
            }
            return false
        }
    }

    struct StoredGroupMessage: Codable {
        let id: UUID
        let groupID: UUID
        let epoch: Int
        let membershipRevision: Int
        let sender: UUID
        let text: String
        let createdAt: Int64
        var delivery: String
        var withheldReason: String? = nil
        var features: ChatFeatures? = nil
        var collabObj: VipiCollabPayload? = nil
        var silent: Bool? = nil
        var etiquette: EtiquettePayload? = nil
        var heldUntilMs: Int64? = nil
        var attachments: [AttachmentManifest]? = nil
        var broadcastSeq: Int? = nil
        var paymentRequest: PaymentRequestPayload? = nil
        var callMe: CallMePayload? = nil
        var ignoredReactionEvent: Bool? = nil

        var isNonTimelineEvent: Bool {
            ignoredReactionEvent == true || features?.reaction != nil || collabObj?.op == .patch
        }
    }

    private struct StoredQuarantinedBroadcast: Codable {
        let group_id: UUID
        let seq: Int
        let message_id: UUID
        let sender_id: UUID
        let sender_device_id: UUID
        let epoch: Int
        let kind: String
        let cipher_type: Int
        let ciphertext: Data
        let attachment_ids: [UUID]
        let silent: Bool
        let created_at: String
        let expires_at: String
        let quarantined_at_ms: Int64
    }

    private static let voiceTitles: Set<String> = [
        "Voice message", "Mensaje de voz", "Message vocal", "Sprachnachricht", "Messaggio vocale",
        "Mensagem de voz", "音声メッセージ", "ボイスメッセージ", "음성 메시지", "语音消息", "語音訊息", "رسالة صوتية", "Ujumbe wa sauti"
    ]

    // MARK: - Preview Resolution Entry Point

    func preview(
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: Int64? = nil,
        onStage: ((String) -> Void)? = nil,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> PreviewCard? {
        do {
            return try previewWithDropReason(
                grant: grant,
                vault: vault,
                device: device,
                trustRoots: trustRoots,
                nowMs: nowMs,
                onStage: onStage,
                checkGrant: checkGrant
            ).card
        } catch is ChatNotificationSuppression {
            return nil
        }
    }

    private static func isMutedDropReason(_ reason: String?) -> Bool {
        reason == "group_prefs_muted" || reason == "group_push_muted"
    }

    func previewWithDropReason(
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: Int64? = nil,
        soundDirectories: [URL] = CustomSoundStore.defaultCacheDirectories(),
        allowTranscriptPreview: Bool = true,
        onStage: ((String) -> Void)? = nil,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (card: PreviewCard?, dropReason: String?) {
        guard kind == "group_v2", grant.account == vault.account, messages.count <= Self.maxMessages else {
            throw MessageVault.Failure.invalidRecord
        }
        let effectiveNowMs = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
        onStage?("check_base")
        let initialCheck = try vault.readTransaction {
            let check = try Self.validateGroupAccessInTransaction(
                groupID: group_id, acceptedAt: accepted_at, grant: grant, vault: vault,
                device: device, checkGrant: checkGrant)
            let mutedBadge =
                Self.isMutedDropReason(check.dropReason)
                ? (try? Self.totalUnreadCountInTransaction(vault, account: grant.account))
                : nil
            return (context: check.context, dropReason: check.dropReason, mutedBadge: mutedBadge)
        }
        guard let context = initialCheck.context else {
            if Self.isMutedDropReason(initialCheck.dropReason) {
                throw ChatNotificationSuppression.muted(
                    badgeCount: initialCheck.mutedBadge, didCommitNewMessage: false)
            }
            return (nil, initialCheck.dropReason)
        }

        let core = try MessagingCore(vault: vault, trustRoots: trustRoots)
        guard core.device.id == device.id else { throw MessageVault.Failure.invalidRecord }

        var committedNew = false
        var targetDropReason: String? = nil
        var serverSenderNameByID: [UUID: String] = [:]
        if already_delivered != true && !messages.isEmpty {
            onStage?("receive")
            let batch = try decryptBatch(
                context: context, grant: grant, vault: vault, device: device, core: core,
                nowMs: effectiveNowMs, checkGrant: checkGrant)
            committedNew = batch.committedNew
            targetDropReason = batch.targetDropReason
            serverSenderNameByID = batch.senderNames
        }

        onStage?("build_card")
        var deferredMutedBadge: Int? = nil
        let resolution: (card: PreviewCard?, dropReason: String?) = try vault.transaction {
            let recheck = try Self.validateGroupAccessInTransaction(
                groupID: group_id, acceptedAt: accepted_at, grant: grant, vault: vault,
                device: device, checkGrant: checkGrant)
            guard let checked = recheck.context else {
                if Self.isMutedDropReason(recheck.dropReason) {
                    deferredMutedBadge = try? Self.totalUnreadCountInTransaction(vault, account: grant.account)
                }
                return (nil, recheck.dropReason)
            }
            return try buildCardInTransaction(
                checked: checked, grant: grant, vault: vault, committedNew: committedNew,
                targetDropReason: targetDropReason, serverSenderNameByID: serverSenderNameByID,
                nowMs: effectiveNowMs, soundDirectories: soundDirectories,
                allowTranscriptPreview: allowTranscriptPreview)
        }
        if Self.isMutedDropReason(resolution.dropReason) {
            throw ChatNotificationSuppression.muted(
                badgeCount: deferredMutedBadge, didCommitNewMessage: committedNew)
        }
        return resolution
    }

    private func decryptBatch(
        context: ValidatedGroupContext,
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        core: MessagingCore,
        nowMs: Int64,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (committedNew: Bool, targetDropReason: String?, senderNames: [UUID: String]) {
        var committedNew = false
        var targetDropReason: String? = nil
        var senderNames: [UUID: String] = [:]
        for item in messages.sorted(by: { ($0.seq, $0.id.uuidString) < ($1.seq, $1.id.uuidString) }) {
            if let name = item.sender_display_name, !name.isEmpty {
                senderNames[item.sender_id] = name
            }
            let itemResult = try decryptOrQuarantineItem(
                item, roster: context.roster, approvedIDs: context.approvedIDs,
                grant: grant, vault: vault, device: device, core: core,
                nowMs: nowMs, checkGrant: checkGrant)
            if itemResult.inserted { committedNew = true }
            if item.message_id == broadcast_id, let reason = itemResult.dropReason {
                targetDropReason = reason
            }
        }
        return (committedNew, targetDropReason, senderNames)
    }

    private func buildCardInTransaction(
        checked: ValidatedGroupContext,
        grant: NotificationGrant,
        vault: MessageVault,
        committedNew: Bool,
        targetDropReason: String?,
        serverSenderNameByID: [UUID: String],
        nowMs: Int64,
        soundDirectories: [URL],
        allowTranscriptPreview: Bool
    ) throws -> (card: PreviewCard?, dropReason: String?) {
        let groupKey = group_id.uuidString.lowercased()
        let broadcastKey = broadcast_id.uuidString.lowercased()
        guard let msgBytes = try vault.get("group-message", groupKey + "/" + broadcastKey),
            let saved = try? JSONDecoder().decode(StoredGroupMessage.self, from: msgBytes),
            saved.groupID == group_id, saved.id == broadcast_id
        else { return (nil, targetDropReason ?? "group_msg_missing") }
        guard saved.delivery == "received" else { return (nil, "group_msg_not_received") }
        guard saved.sender != grant.account else { return (nil, "group_msg_from_self") }
        guard !saved.isNonTimelineEvent else { return (nil, "group_msg_non_timeline") }
        try checkGroupEtiquetteSuppressionInTransaction(
            saved: saved, roster: checked.roster, grant: grant, vault: vault, committedNew: committedNew)
        guard saved.silent != true else { return (nil, "group_msg_silent") }
        guard checked.approvedIDs.contains(saved.sender) else { return (nil, "group_sender_not_approved") }

        let senderKey = saved.sender.uuidString.lowercased()
        guard try vault.get("blocked", senderKey) == nil else { return (nil, "group_sender_blocked") }
        guard !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: senderKey)) else {
            return (nil, "group_sender_identity_changed")
        }

        if already_delivered == true, checked.preferences.isRead(id: saved.id, createdAt: saved.createdAt) {
            return (nil, "group_already_read")
        }
        guard let previewBody = Self.previewBody(for: saved, allowTranscriptPreview: allowTranscriptPreview) else {
            return (nil, "group_empty_preview_body")
        }
        let groupTitle = Self.resolveGroupTitleInTransaction(roster: checked.roster, vault: vault)
        let senderName = try Self.resolveGroupSenderNameInTransaction(
            vault: vault, groupKey: groupKey, senderKey: senderKey,
            serverDisplayName: serverSenderNameByID[saved.sender])

        let shownKey = "group:" + groupKey
        let fingerprint = Data(broadcastKey.utf8)
        let repeated = try vault.get("notification-shown", shownKey) == fingerprint
        if !repeated { try vault.put("notification-shown", shownKey, fingerprint) }

        let resolvedSound: CustomSoundStore.NotificationSoundOutcome =
            repeated
            ? .silent
            : (try? CustomSoundStore.evaluateGroupNotificationSoundInTransaction(
                vault: vault,
                groupID: group_id,
                sender: saved.sender,
                nowMs: nowMs,
                directories: soundDirectories
            ).outcome) ?? .defaultSound

        let badge = try Self.totalUnreadCountInTransaction(vault, account: grant.account)
        return (
            PreviewCard(
                groupID: group_id,
                messageID: broadcast_id,
                title: groupTitle,
                body: "\(senderName): \(previewBody)",
                repeated: repeated,
                didCommitNewMessage: committedNew,
                badgeCount: badge,
                resolvedSound: resolvedSound,
                isReply: saved.features?.reply != nil),
            nil
        )
    }

    // MARK: - Group Access & Decryption Helpers

    private struct ValidatedGroupContext {
        let roster: StoredRoster
        let approvedIDs: Set<UUID>
        let preferences: StoredPreferences
    }

    private static func validateGroupAccessInTransaction(
        groupID: UUID,
        acceptedAt: Double,
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (context: ValidatedGroupContext?, dropReason: String?) {
        try NotificationEnvelope.checkAccess(
            grant, acceptedAt: acceptedAt, vault: vault, device: device, peer: nil, checkGrant: checkGrant)
        let groupKey = groupID.uuidString.lowercased()
        let decoder = JSONDecoder()
        guard try vault.get("group-membership-conflict", groupKey) == nil else { return (nil, "group_conflict") }
        guard let rosterData = try vault.get("group-roster", groupKey),
            let roster = try? decoder.decode(StoredRoster.self, from: rosterData),
            roster.id == groupID
        else { return (nil, "group_roster_missing") }
        guard roster.state == "active", roster.effectiveProtocolVersion >= 2 else {
            return (nil, "group_inactive_or_v1")
        }
        guard roster.resolvedPushLevel != .muted else { return (nil, "group_push_muted") }
        guard let approvedData = try vault.get("group-approved", groupKey),
            let approved = try? decoder.decode(StoredApprovedRoster.self, from: approvedData)
        else { return (nil, "group_approved_missing") }

        let approvedIDs = Set(approved.members.map(\.user_id))
        guard approvedIDs.contains(grant.account) else { return (nil, "group_self_not_approved") }

        let prefs =
            try vault.get("group-preferences", groupKey).flatMap {
                try? decoder.decode(StoredPreferences.self, from: $0)
            } ?? StoredPreferences()
        guard !prefs.muted else { return (nil, "group_prefs_muted") }
        return (ValidatedGroupContext(roster: roster, approvedIDs: approvedIDs, preferences: prefs), nil)
    }

    private func decryptOrQuarantineItem(
        _ item: Item,
        roster: StoredRoster,
        approvedIDs: Set<UUID>,
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        core: MessagingCore,
        nowMs: Int64,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (inserted: Bool, dropReason: String?) {
        // Never consume `kind == "control"` Sender Key iterations in NSE; leave controls for full app sync.
        guard item.kind == "message",
            item.sender_id != grant.account,
            item.cipher_type == Self.senderKeyCipherType,
            (32...65_536).contains(item.ciphertext.count),
            approvedIDs.contains(item.sender_id)
        else { return (false, "group_item_filtered") }

        do {
            return try vault.transaction {
                try NotificationEnvelope.checkAccess(
                    grant, acceptedAt: accepted_at, vault: vault, device: device, peer: item.sender_id,
                    checkGrant: checkGrant)
                let groupKey = group_id.uuidString.lowercased()
                let msgKey = item.message_id.uuidString.lowercased()
                if try vault.get("group-message", groupKey + "/" + msgKey) != nil {
                    return (false, nil)
                }
                let skm = try SenderKeyMessage(bytes: item.ciphertext)
                guard skm.distributionId == group_id else { return (false, "group_dist_id_mismatch") }
                let remote = try ProtocolAddress(name: item.sender_id.uuidString.lowercased(), deviceId: 1)
                let ctx = NullContext()
                guard try core.store.loadSenderKey(from: remote, distributionId: group_id, context: ctx) != nil else {
                    try Self.quarantineInTransaction(vault, groupID: group_id, item: item, nowMs: nowMs)
                    return (false, "group_quarantined_missing_sender_key")
                }
                let clear = try groupDecrypt(item.ciphertext, from: remote, store: core.store, context: ctx)
                let applied = try Self.applyDecryptedBroadcastInTransaction(
                    clear, item: item, roster: roster, vault: vault, nowMs: nowMs)
                return (applied, applied ? nil : "group_ignored_reaction")
            }
        } catch SignalError.duplicatedMessage, SignalError.invalidSignature, SignalError.protobufError,
            SignalError.legacyCiphertextVersion, SignalError.unknownCiphertextVersion,
            SignalError.unrecognizedMessageVersion
        {
            return (false, "group_signal_drop")
        } catch let signalError as SignalError {
            let errSummary = MessageVault.nonPIILogDescription(signalError)
            Self.logger.notice("nse_group_v2_quarantine error=\(errSummary, privacy: .public)")
            do {
                try vault.transaction {
                    try Self.quarantineInTransaction(vault, groupID: group_id, item: item, nowMs: nowMs)
                }
            } catch {
                let qErr = MessageVault.nonPIILogDescription(error)
                Self.logger.error("nse_group_v2_quarantine_write_failed error=\(qErr, privacy: .public)")
            }
            return (false, "group_quarantined_signal_error")
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            Self.logger.warning("nse_group_v2_item_failed error=\(errSummary, privacy: .public)")
            return (false, "group_item_error")
        }
    }

    private static func applyDecryptedBroadcastInTransaction(
        _ clear: Data,
        item: Item,
        roster: StoredRoster,
        vault: MessageVault,
        nowMs: Int64
    ) throws -> Bool {
        let groupKey = roster.id.uuidString.lowercased()
        let senderKey = item.sender_id.uuidString.lowercased()
        let payload = try GroupV2BroadcastPayload.decode(clear)
        guard payload.groupID == groupKey,
            payload.messageID == item.message_id.uuidString.lowercased(),
            payload.senderID == senderKey,
            payload.senderDeviceID == item.sender_device_id.uuidString.lowercased(),
            payload.epoch == item.epoch,
            payload.createdAtMs > 0,
            nowMs >= 0,
            nowMs <= Int64.max - maxClockSkewMs,
            payload.createdAtMs <= nowMs + maxClockSkewMs,
            payload.createdAtMs <= Int64.max - maxBroadcastTTLMs,
            nowMs <= payload.createdAtMs + maxBroadcastTTLMs,
            payload.text.utf8.count <= 32_768
        else { throw MessageVault.Failure.invalidRecord }
        if let itemCreatedAtMs = item.created_at_ms ?? parseISO8601Ms(item.created_at) {
            guard abs(payload.createdAtMs - itemCreatedAtMs) <= maxClockSkewMs else {
                throw MessageVault.Failure.invalidRecord
            }
        }

        let decoder = JSONDecoder()
        let encoder = JSONEncoder()
        let attachments = decodeAttachments(payload.attachmentJSON, decoder: decoder)
        let wireFeatures = payload.chatFeaturesJSON.flatMap {
            try? decoder.decode(WireChatFeatures.self, from: Data($0.utf8))
        }
        let features = wireFeatures?.value?.validated(in: payload.text)
        let ignoredReaction =
            payload.text == "Reaction" && wireFeatures?.rawHadReaction == true && features?.reaction == nil
        let validCollab = payload.collabObjJSON.flatMap {
            (try? decoder.decode(EncodedCollabObject.self, from: Data($0.utf8)))?.value?.validated()
        }
        let paymentProfile = payload.paymentProfileJSON.flatMap {
            (try? decoder.decode(EncodedPaymentProfile.self, from: Data($0.utf8)))?.value
        }
        let validPaymentReq: PaymentRequestPayload?
        if let raw = payload.paymentRequestJSON,
            let candidate = (try? decoder.decode(EncodedPaymentRequest.self, from: Data(raw.utf8)))?.value?
                .validated(),
            candidate.creditorID == senderKey
        {
            validPaymentReq = candidate
        } else {
            validPaymentReq = nil
        }

        let hasText = !payload.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        guard
            hasText || !(attachments ?? []).isEmpty || features != nil || validCollab != nil
                || paymentProfile != nil || validPaymentReq != nil
        else { throw MessageVault.Failure.invalidRecord }
        if ignoredReaction, (attachments ?? []).isEmpty, validCollab == nil, validPaymentReq == nil {
            return false
        }

        let etiquetteOutcome = try resolveGroupEtiquetteInTransaction(
            payload: payload, item: item, groupID: roster.id, vault: vault,
            isNonTimeline: ignoredReaction || features?.reaction != nil || validCollab?.op == .patch,
            nowMs: nowMs)
        let stored = StoredGroupMessage(
            id: item.message_id, groupID: roster.id, epoch: item.epoch,
            membershipRevision: payload.membershipRevision, sender: item.sender_id,
            text: payload.text, createdAt: payload.createdAtMs, delivery: "received",
            features: features, collabObj: validCollab, silent: etiquetteOutcome.isSilent ? true : nil,
            etiquette: etiquetteOutcome.etiquette, heldUntilMs: etiquetteOutcome.heldUntilMs,
            attachments: attachments, broadcastSeq: item.seq, paymentRequest: validPaymentReq, callMe: nil,
            ignoredReactionEvent: ignoredReaction ? true : nil)
        try persistGroupMessageInTransaction(
            stored, item: item, roster: roster, paymentProfile: paymentProfile, vault: vault, encoder: encoder,
            nowMs: nowMs, isBurstHold: etiquetteOutcome.isBurstHold)
        if let rawSound = payload.notificationSoundJSON,
            let wireSound = NotificationSoundWirePayload.decodeWire(json: rawSound)
        {
            let senderBlocked = try vault.get("blocked", senderKey) != nil
            let senderChanged = try SignalKeys.hasUnreviewedIdentityChangeInTransaction(
                vault, peerKey: senderKey)
            _ = try CustomSoundStore.receiveManifestInTransaction(
                vault,
                entityId: groupKey,
                expectedSlot: .group,
                incoming: wireSound,
                isTrusted: true,
                isBlocked: senderBlocked,
                hasUnreviewedIdentityChange: senderChanged,
                nowMs: nowMs
            )
        }
        return true
    }

    static func persistGroupMessageInTransaction(
        _ message: StoredGroupMessage,
        item: Item,
        roster: StoredRoster,
        paymentProfile: PeerPaymentProfile?,
        vault: MessageVault,
        encoder: JSONEncoder,
        nowMs: Int64,
        isBurstHold: Bool = false
    ) throws {
        let groupKey = roster.id.uuidString.lowercased()
        let msgKey = message.id.uuidString.lowercased()
        let rowKey = groupKey + "/" + msgKey
        let isSilentPatch = message.isNonTimelineEvent
        let wasExisting = try vault.get("group-message", rowKey) != nil

        if try vault.get("group-history-meta", groupKey) == nil,
            try vault.pageIDs("group-message", prefix: groupKey + "/", before: nil, limit: 1).isEmpty
        {
            try vault.put("group-history-meta", groupKey, encoder.encode(StoredHistoryMeta(before: nil, done: true)))
        }
        try vault.put("group-message", rowKey, encoder.encode(message))
        try vault.remove("group-queued", rowKey)
        if !wasExisting, !isSilentPatch, let releaseAt = message.heldUntilMs, releaseAt > nowMs {
            _ = try EtiquetteHoldStore.recordHeldInTransaction(
                vault, scope: .group, targetID: roster.id,
                messageID: message.id, releaseAtMs: releaseAt, nowMs: nowMs, isBurstHold: isBurstHold)
        }

        if !isSilentPatch {
            try ConversationStreak.observe(
                vault, scope: .group, id: roster.id, sender: message.sender, at: message.createdAt)
            let historyKey =
                groupKey + "/" + String(format: "%019lld", max(0, message.createdAt)) + "/" + msgKey
            try vault.put("group-history", historyKey, Data(msgKey.utf8))
            try ChatMediaDrawerStore.indexGroupFieldsInTransaction(
                vault, groupID: roster.id, messageID: message.id, timestampMs: message.createdAt,
                senderID: message.sender, text: message.text,
                attachments: message.attachments ?? [], features: message.features)
            try updatePreferencesOnIncomingInTransaction(
                vault, groupKey: groupKey, roster: roster, message: message,
                isNewMessage: !wasExisting, encoder: encoder)
            if let seq = message.broadcastSeq {
                let metaKey = "group-latest-seq:" + groupKey
                let shouldReplace: Bool
                if let rawID = try vault.get("metadata", metaKey),
                    let existingKey = String(data: rawID, encoding: .utf8),
                    let existingBytes = try vault.get("group-message", groupKey + "/" + existingKey),
                    let existing = try? JSONDecoder().decode(StoredGroupMessage.self, from: existingBytes),
                    existing.groupID == roster.id,
                    let existingSeq = existing.broadcastSeq, !existing.isNonTimelineEvent,
                    existing.withheldReason == nil,
                    existing.delivery == (existing.sender == vault.account ? "accepted" : "received")
                {
                    shouldReplace =
                        (seq, message.createdAt, msgKey)
                        > (existingSeq, existing.createdAt, existing.id.uuidString.lowercased())
                } else {
                    shouldReplace = true
                }
                if shouldReplace {
                    try vault.put("metadata", metaKey, Data(msgKey.utf8))
                }
            }
        }

        if let reaction = message.features?.reaction {
            let targetBytes = try vault.get(
                "group-message", groupKey + "/" + reaction.message_id.uuidString.lowercased())
            let target = targetBytes.flatMap { try? JSONDecoder().decode(StoredGroupMessage.self, from: $0) }
            let known =
                target?.sender == reaction.target_sender_id && target?.features?.reaction == nil
                && ["accepted", "received"].contains(target?.delivery ?? "")
            try MessageReactions.apply(
                vault, scope: .group, conversation: roster.id, actor: message.sender,
                device: item.sender_device_id, event: message.id, reaction: reaction, targetKnown: known)
        } else if message.ignoredReactionEvent != true {
            try MessageReactions.resolve(
                vault, id: MessageReactions.key(.group, roster.id, message.id, message.sender))
        }
        if roster.largeRoomBehavior.broadcastPaymentProfile, let pp = paymentProfile {
            try PeerPaymentProfileStore.receiveInTransaction(
                vault, peer: item.sender_id, profile: pp, requireDirectTrust: false, now: nowMs)
        }
        if let collab = message.collabObj {
            try VipiCollabStore.applyIncomingInTransaction(
                vault, ref: .group(roster.id), payload: collab, sender: item.sender_id, now: nowMs)
        }
    }

    private static func updatePreferencesOnIncomingInTransaction(
        _ vault: MessageVault,
        groupKey: String,
        roster: StoredRoster,
        message: StoredGroupMessage,
        isNewMessage: Bool,
        encoder: JSONEncoder
    ) throws {
        var prefs =
            try vault.get("group-preferences", groupKey).flatMap {
                try? JSONDecoder().decode(StoredPreferences.self, from: $0)
            } ?? StoredPreferences()
        var prefsChanged = false
        let isMuted = prefs.muted || roster.resolvedPushLevel == .muted
        if ChatListRules.shouldAutoUnarchive(
            archived: prefs.archived,
            isIncoming: message.sender != vault.account && message.delivery == "received",
            isNewMessage: isNewMessage,
            isSilent: message.silent == true || message.heldUntilMs != nil,
            isMuted: isMuted
        ) {
            prefs.archived = false
            prefsChanged = true
        }
        if prefs.isAtOrBeforeWatermark(id: message.id, createdAt: message.createdAt),
            prefs.outOfOrderReadIDs?.contains(message.id) != true,
            prefs.pendingLegacyReads?.contains(message.id) != true,
            prefs.readIDs?.contains(message.id) != true
        {
            var explicit = Set(prefs.explicitUnreadIDs ?? [])
            explicit.insert(message.id)
            if explicit.count > StoredPreferences.maxExplicitUnreadIDs {
                explicit = Set(
                    explicit.sorted { $0.uuidString < $1.uuidString }.suffix(StoredPreferences.maxExplicitUnreadIDs))
            }
            prefs.explicitUnreadIDs = explicit.sorted { $0.uuidString < $1.uuidString }
            prefsChanged = true
        }
        if prefsChanged {
            try vault.put("group-preferences", groupKey, encoder.encode(prefs))
        }
    }

    static func quarantineInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        item: Item,
        nowMs: Int64
    ) throws {
        let groupKey = groupID.uuidString.lowercased()
        let prefix = groupKey + "/"
        let paddedSeq = String(format: "%019lld", Int64(max(0, item.seq)))
        let rowKey = "\(groupKey)/\(paddedSeq)/\(item.message_id.uuidString.lowercased())"
        let record = StoredQuarantinedBroadcast(
            group_id: groupID, seq: item.seq, message_id: item.message_id, sender_id: item.sender_id,
            sender_device_id: item.sender_device_id, epoch: item.epoch, kind: item.kind,
            cipher_type: item.cipher_type, ciphertext: item.ciphertext, attachment_ids: item.attachment_ids,
            silent: item.silent, created_at: item.created_at, expires_at: item.expires_at,
            quarantined_at_ms: nowMs)
        if try vault.get("group-sk-quarantine", rowKey) == nil {
            var existingKeys: [String] = []
            var cursor: String? = nil
            while existingKeys.count < maxQuarantinedPerGroup {
                let pageLimit = min(100, maxQuarantinedPerGroup - existingKeys.count)
                let page = try vault.pageIDs(
                    "group-sk-quarantine", prefix: prefix, before: cursor, limit: pageLimit)
                if page.isEmpty { break }
                existingKeys.append(contentsOf: page)
                if page.count < pageLimit { break }
                cursor = page.last
            }
            if existingKeys.count >= maxQuarantinedPerGroup {
                let decoder = JSONDecoder()
                for candidate in existingKeys.reversed() {
                    guard let raw = try vault.get("group-sk-quarantine", candidate),
                        let decoded = try? decoder.decode(StoredQuarantinedBroadcast.self, from: raw)
                    else {
                        try vault.remove("group-sk-quarantine", candidate)
                        break
                    }
                    if decoded.kind != "control" {
                        try vault.remove("group-sk-quarantine", candidate)
                        break
                    }
                }
            }
        }
        try vault.put("group-sk-quarantine", rowKey, JSONEncoder().encode(record))
    }

    // MARK: - Formatting, Title & Badge Helpers

    private static func previewBody(
        for message: StoredGroupMessage,
        allowTranscriptPreview: Bool = true
    ) -> String? {
        let attachments = message.attachments ?? []
        let isVoicePlaceholder =
            attachments.count == 1
            && attachments[0].kind == .voice
            && (voiceTitles.contains(message.text) || NotificationEnvelope.isVoicePlaceholderText(message.text))
        let rawLine = isVoicePlaceholder ? "" : NotificationAccess.line(message.text)
        if !rawLine.isEmpty { return rawLine }
        if !attachments.isEmpty {
            let label = NotificationEnvelope.attachmentPreviewLabel(
                for: attachments,
                allowTranscriptPreview: allowTranscriptPreview
            )
            return label.isEmpty ? nil : label
        }
        return nil
    }

    private static func resolveGroupTitleInTransaction(roster: StoredRoster, vault: MessageVault) -> String {
        let groupKey = roster.id.uuidString.lowercased()
        if let encrypted = roster.encrypted_title {
            do {
                if let keyData = try vault.get("group-title-key", groupKey) {
                    let record = try JSONDecoder().decode(StoredTitleKey.self, from: keyData)
                    if record.key.count == 32, encrypted.count >= 29 {
                        let box = try AES.GCM.SealedBox(combined: encrypted)
                        let clear = try AES.GCM.open(box, using: SymmetricKey(data: record.key))
                        let title = NotificationAccess.line(String(decoding: clear, as: UTF8.self), limit: 80)
                        if !title.isEmpty { return title }
                    }
                }
            } catch {
                let errSummary = MessageVault.nonPIILogDescription(error)
                Self.logger.warning("nse_group_v2_title_decrypt_failed error=\(errSummary, privacy: .public)")
            }
        }
        let plain = NotificationAccess.line(roster.title, limit: 80)
        return plain.isEmpty ? String(localized: "Group") : plain
    }

    static func resolveGroupSenderNameInTransaction(
        vault: MessageVault,
        groupKey: String,
        senderKey: String,
        serverDisplayName: String?
    ) throws -> String {
        let decoder = JSONDecoder()
        if let contactBytes = try vault.get("contact", senderKey),
            let contact = try? decoder.decode(StoredMemberName.self, from: contactBytes)
        {
            let clean = NotificationAccess.line(contact.display_name, limit: 80)
            if !clean.isEmpty { return clean }
        }
        if let memberBytes = try vault.get("group-member", groupKey + "/" + senderKey),
            let member = try? decoder.decode(StoredMemberName.self, from: memberBytes)
        {
            let clean = NotificationAccess.line(member.display_name, limit: 80)
            if !clean.isEmpty { return clean }
        }
        if let serverDisplayName {
            let clean = NotificationAccess.line(serverDisplayName, limit: 80)
            if !clean.isEmpty { return clean }
        }
        if let sealedBytes = try vault.get("sealed-sender-name", senderKey) {
            let clean = NotificationAccess.line(String(decoding: sealedBytes, as: UTF8.self), limit: 80)
            if !clean.isEmpty { return clean }
        }
        return String(localized: "Member")
    }

    private static func decodeAttachments(_ rawJSON: String?, decoder: JSONDecoder) -> [AttachmentManifest]? {
        guard let rawJSON else { return nil }
        let data = Data(rawJSON.utf8)
        let decoded: [AttachmentManifest]?
        if rawJSON.trimmingCharacters(in: .whitespacesAndNewlines).hasPrefix("[") {
            decoded = try? decoder.decode([AttachmentManifest].self, from: data)
        } else if let single = try? decoder.decode(AttachmentManifest.self, from: data) {
            decoded = [single]
        } else {
            decoded = nil
        }
        guard let decoded, !decoded.isEmpty else { return nil }
        return (try? MessageAttachments.validate(decoded)) != nil ? decoded : nil
    }

    private static func parseISO8601Ms(_ raw: String) -> Int64? {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        var date = formatter.date(from: raw)
        if date == nil {
            formatter.formatOptions = [.withInternetDateTime]
            date = formatter.date(from: raw)
        }
        guard let date, date.timeIntervalSince1970 >= 0, date.timeIntervalSince1970 < 10_000_000_000 else {
            return nil
        }
        return Int64((date.timeIntervalSince1970 * 1000).rounded())
    }

    /// Computes total unread messages across direct conversations + active unmuted groups
    /// inside an open vault transaction so NSE updates `UNMutableNotificationContent.badge` accurately.
    static func totalUnreadCountInTransaction(_ vault: MessageVault, account: UUID) throws -> Int {
        var total = try ConversationHistory.totalUnreadCountInTransaction(vault)
        let decoder = JSONDecoder()
        let activeGroupIDs: [UUID]
        if let activeBytes = try vault.get("group-active", "ids"),
            let decoded = try? decoder.decode([UUID].self, from: activeBytes)
        {
            activeGroupIDs = decoded
        } else {
            activeGroupIDs = try vault.ids("group-roster").compactMap(UUID.init(uuidString:))
        }
        for groupID in activeGroupIDs {
            total += try unreadCountForGroupInTransaction(vault, groupID: groupID, account: account, decoder: decoder)
        }
        return total
    }

    private static func isRosterPushMutedInTransaction(
        _ vault: MessageVault,
        groupKey: String,
        decoder: JSONDecoder
    ) -> Bool {
        guard let bytes = try? vault.get("group-roster", groupKey),
            let roster = try? decoder.decode(StoredRoster.self, from: bytes)
        else { return false }
        return roster.resolvedPushLevel == .muted
    }

    private static func unreadCountForGroupInTransaction(
        _ vault: MessageVault,
        groupID: UUID,
        account: UUID,
        decoder: JSONDecoder
    ) throws -> Int {
        let groupKey = groupID.uuidString.lowercased()
        let prefs =
            try vault.get("group-preferences", groupKey).flatMap {
                try? decoder.decode(StoredPreferences.self, from: $0)
            } ?? StoredPreferences()
        let isMuted = prefs.muted || isRosterPushMutedInTransaction(vault, groupKey: groupKey, decoder: decoder)
        guard !isMuted && !prefs.archived else { return 0 }
        let heldIDs = try EtiquetteHoldStore.heldMessageIDsInTransaction(
            vault, conversationKey: EtiquetteHoldStore.groupConversationKey(groupID))
        var count = 0
        var counted = Set<UUID>()
        let historyDone =
            (try vault.get("group-history-meta", groupKey).flatMap {
                try? decoder.decode(StoredHistoryMeta.self, from: $0).done
            }) == true
        if historyDone {
            var cursor: String? = nil
            for _ in 0..<4 {
                let page = try vault.pageIDs("group-history", prefix: groupKey + "/", before: cursor, limit: 32)
                if page.isEmpty { break }
                var reachedWatermark = false
                for hKey in page {
                    guard let idBytes = try vault.get("group-history", hKey) else { continue }
                    let msgKey = String(decoding: idBytes, as: UTF8.self)
                    guard let raw = try vault.get("group-message", groupKey + "/" + msgKey),
                        let msg = try? decoder.decode(StoredGroupMessage.self, from: raw)
                    else { continue }
                    if prefs.isAtOrBeforeWatermark(id: msg.id, createdAt: msg.createdAt) {
                        reachedWatermark = true
                        break
                    }
                    if Self.isCountableUnreadGroupMessage(msg, account: account, prefs: prefs, heldIDs: heldIDs) {
                        count += 1
                        counted.insert(msg.id)
                    }
                }
                if reachedWatermark || page.count < 32 { break }
                cursor = page.last
            }
            for explicitID in prefs.explicitUnreadIDs ?? [] where !counted.contains(explicitID) {
                guard let raw = try vault.get("group-message", groupKey + "/" + explicitID.uuidString.lowercased()),
                    let msg = try? decoder.decode(StoredGroupMessage.self, from: raw),
                    Self.isCountableUnreadGroupMessage(msg, account: account, prefs: prefs, heldIDs: heldIDs)
                else { continue }
                count += 1
            }
            return ChatListRules.badgeContribution(
                realUnread: count,
                manualUnread: prefs.manual_unread,
                muted: isMuted,
                archived: prefs.archived
            )
        }
        let page = try vault.pageIDs("group-message", prefix: groupKey + "/", before: nil, limit: 64)
        for rowKey in page {
            guard let raw = try vault.get("group-message", rowKey),
                let msg = try? decoder.decode(StoredGroupMessage.self, from: raw),
                Self.isCountableUnreadGroupMessage(msg, account: account, prefs: prefs, heldIDs: heldIDs)
            else { continue }
            count += 1
        }
        return ChatListRules.badgeContribution(
            realUnread: count,
            manualUnread: prefs.manual_unread,
            muted: isMuted,
            archived: prefs.archived
        )
    }

    private static func isCountableUnreadGroupMessage(
        _ msg: StoredGroupMessage,
        account: UUID,
        prefs: StoredPreferences,
        heldIDs: Set<UUID>
    ) -> Bool {
        !msg.isNonTimelineEvent && msg.sender != account && msg.delivery == "received"
            && !heldIDs.contains(msg.id) && !prefs.isRead(id: msg.id, createdAt: msg.createdAt)
    }

    private static func resolveGroupEtiquetteInTransaction(
        payload: GroupV2BroadcastPayload,
        item: Item,
        groupID: UUID,
        vault: MessageVault,
        isNonTimeline: Bool,
        nowMs: Int64
    ) throws -> (etiquette: EtiquettePayload?, heldUntilMs: Int64?, isSilent: Bool, isBurstHold: Bool) {
        let decoded = payload.etiquetteJSON.map {
            EtiquettePayload.decodeWire(
                json: $0, createdAtMs: payload.createdAtMs, transportSilent: item.silent
            )
        }
        let parsed = decoded?.payload
        let fallbackTransportSilent =
            parsed == nil
            ? (decoded.map { $0.effectiveMode == .silent } ?? item.silent)
            : (parsed?.mode == .silent)
        guard !isNonTimeline, item.sender_id != vault.account else {
            let nonTimelineSilent = isNonTimeline || (parsed != nil ? parsed?.mode == .silent : fallbackTransportSilent)
            return (parsed, nil, nonTimelineSilent, false)
        }
        let resolution = try EtiquetteHoldStore.resolveIncomingGroupV2InTransaction(
            vault, groupID: groupID, sender: item.sender_id, etiquette: parsed,
            transportSilent: fallbackTransportSilent, createdAtMs: payload.createdAtMs, nowMs: nowMs)
        return (parsed, resolution.heldReleaseAtMs, resolution.isSilent, resolution.isBurstHold)
    }

    private func checkGroupEtiquetteSuppressionInTransaction(
        saved: StoredGroupMessage,
        roster: StoredRoster,
        grant: NotificationGrant,
        vault: MessageVault,
        committedNew: Bool
    ) throws {
        let convKey = EtiquetteHoldStore.groupConversationKey(group_id)
        if try EtiquetteHoldStore.isMessageHeldInTransaction(
            vault, conversationKey: convKey, messageID: saved.id)
        {
            let badge = try? Self.totalUnreadCountInTransaction(vault, account: grant.account)
            if let meta = try EtiquetteHoldStore.metaInTransaction(vault, conversationKey: convKey) {
                let convID = DeferredAlertScheduler.conversationIdentifier(scope: "group", targetID: group_id)
                throw ChatNotificationSuppression.deferred(
                    account: grant.account, conversationID: convID, scope: "group",
                    targetID: group_id, releaseAtMs: meta.earliestReleaseAtMs,
                    heldCount: meta.heldCount, badgeCount: badge, didCommitNewMessage: committedNew)
            }
            throw ChatNotificationSuppression.silent(badgeCount: badge, didCommitNewMessage: committedNew)
        }
        if saved.silent == true || saved.etiquette?.mode == .silent
            || roster.resolvedEtiquettePreference.mode == .silent
        {
            let badge = try? Self.totalUnreadCountInTransaction(vault, account: grant.account)
            throw ChatNotificationSuppression.silent(badgeCount: badge, didCommitNewMessage: committedNew)
        }
    }
}
