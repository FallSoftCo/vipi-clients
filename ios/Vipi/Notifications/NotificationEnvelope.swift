import Foundation
import LibSignalClient
import VipiCore

enum CallNotificationSuppression: Error, Equatable, Sendable {
    case expiredOffer
    case nonOfferSignal
}

enum ChatNotificationSuppression: Error, Equatable, Sendable {
    case muted(badgeCount: Int?, didCommitNewMessage: Bool)
    case silent(badgeCount: Int?, didCommitNewMessage: Bool)
    case deferred(
        account: UUID,
        conversationID: String,
        scope: String,
        targetID: UUID,
        releaseAtMs: Int64,
        heldCount: Int,
        badgeCount: Int?,
        didCommitNewMessage: Bool
    )
}

/// Enforces strictly ONE consolidated notification per voice/walkie message:
/// - Transcript preview (when resolved within the bounded NSE budget and permitted by privacy
///   settings) is embedded inside the single notification body (`🎤 "..."`).
/// - A second caption `UNNotificationRequest` is never posted.
/// - Overlapping deliveries for the same `(conversation, messageID)` always collapse cleanly.
enum ConsolidatedVoiceNotificationPolicy: Sendable {
    static let postsSeparateCaptionNotification = false

    static func consolidateVoiceBody(
        transcriptPreview: String?,
        fallback: String,
        allowTranscriptPreview: Bool
    ) -> String {
        guard allowTranscriptPreview else { return fallback }
        return VoiceNoteTranscriptCore.formatVoiceNotificationBody(
            transcriptPreview: transcriptPreview,
            fallback: fallback
        )
    }

    static func isSameMessageDelivery(previousMessageID: String?, nextMessageID: String?) -> Bool {
        guard let prev = previousMessageID?.trimmingCharacters(in: .whitespacesAndNewlines), !prev.isEmpty,
            let next = nextMessageID?.trimmingCharacters(in: .whitespacesAndNewlines), !next.isEmpty
        else { return false }
        return prev.caseInsensitiveCompare(next) == .orderedSame
    }
}

struct NotificationEnvelope: Decodable {
    /// Tolerates modest forward device clock skew when comparing server `accepted_at` against
    /// local `NotificationConsent.since`, while still excluding genuine pre-consent history.
    static let consentClockSkewToleranceSeconds: TimeInterval = 60
    /// Bounded recency window for HTTP 404 local-vault preview fallback when APNs carries no message ID.
    static let localFallbackMaxAgeMs: Int64 = 5 * 60 * 1_000

    struct DirectPreviewCard: Sendable {
        let sender: String
        let body: String
        let repeated: Bool
        let immersion: NotificationImmersion?
        let peer: UUID
        let allowReply: Bool
        let resolvedSound: CustomSoundStore.NotificationSoundOutcome
        var isReply: Bool = false
        var isIncomingCall: Bool = false
    }

    struct LocalFallbackCard: Sendable {
        let id: UUID
        let peer: UUID
        let acceptedAt: Double
        let sender: String
        let body: String
        let repeated: Bool
        let immersion: NotificationImmersion?
        let allowReply: Bool
        let resolvedSound: CustomSoundStore.NotificationSoundOutcome
        var isReply: Bool = false
        var isIncomingCall: Bool = false
    }

    let id: UUID
    var message_id: UUID? = nil
    var already_delivered: Bool? = nil
    let peer: UUID?
    let display_name: String?
    let accepted_at: Double
    let messages: [RoutedMessage.Received]
    var accepted_at_ms: Int64? = nil

    var effectiveMessageID: UUID { message_id ?? id }

    static func isAcceptedAtWithinConsent(_ acceptedAt: Double, consent: NotificationConsent) -> Bool {
        acceptedAt.isFinite && acceptedAt + consentClockSkewToleranceSeconds >= consent.since
    }

    static func isVoicePlaceholderText(_ text: String) -> Bool {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return true }
        return ChatItem.voiceTitles.contains(trimmed)
            || trimmed == "Voice walkie"
            || trimmed == String(localized: "Voice message")
            || trimmed == String(localized: "Voice walkie")
    }

    static func attachmentPreviewLabel(
        for attachments: [AttachmentManifest],
        allowTranscriptPreview: Bool = true
    ) -> String {
        guard let first = attachments.first else { return "" }
        switch first.kind {
        case .photo:
            return NotificationAccess.line(String(localized: "Photo"))
        case .voice:
            let fallback = NotificationAccess.line(String(localized: "Voice message"))
            let voice = attachments.first(where: { $0.kind == .voice })
            return ConsolidatedVoiceNotificationPolicy.consolidateVoiceBody(
                transcriptPreview: voice?.transcript_preview,
                fallback: fallback,
                allowTranscriptPreview: allowTranscriptPreview
            )
        case .video:
            return NotificationAccess.line(String(localized: "Video"))
        case .file:
            return NotificationAccess.line(String(localized: "Attachment"))
        }
    }

    func preview(
        grant: NotificationGrant, vault: MessageVault, device: DeviceCredential,
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (sender: String, body: String, repeated: Bool, immersion: NotificationImmersion?) {
        let full = try previewWithPeer(
            grant: grant, vault: vault, device: device, trustRoots: trustRoots, checkGrant: checkGrant)
        return (full.sender, full.body, full.repeated, full.immersion)
    }

    func previewWithPeer(
        grant: NotificationGrant, vault: MessageVault, device: DeviceCredential,
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: Int64? = nil,
        onStage: ((String) -> Void)? = nil,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (sender: String, body: String, repeated: Bool, immersion: NotificationImmersion?, peer: UUID) {
        let card = try previewCardWithPeer(
            grant: grant, vault: vault, device: device, trustRoots: trustRoots,
            nowMs: nowMs, onStage: onStage, checkGrant: checkGrant)
        return (card.sender, card.body, card.repeated, card.immersion, card.peer)
    }

    func previewCardWithPeer(
        grant: NotificationGrant, vault: MessageVault, device: DeviceCredential,
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: Int64? = nil,
        soundDirectories: [URL] = CustomSoundStore.defaultCacheDirectories(),
        allowTranscriptPreview: Bool = true,
        onStage: ((String) -> Void)? = nil,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> DirectPreviewCard {
        guard grant.account == vault.account, peer != grant.account,
            messages.count <= 8, messages.allSatisfy({ !$0.hasGroupContext })
        else { throw MessageVault.Failure.invalidRecord }
        let effectiveNowMs = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
        let targetID = effectiveMessageID
        let idKey = targetID.uuidString.lowercased()
        func checkBase() throws {
            try self.check(grant, vault: vault, device: device, peer: peer, checkGrant: checkGrant)
        }
        onStage?("check_base")
        try vault.transaction { try checkBase() }
        let core = try MessagingCore(vault: vault, trustRoots: trustRoots)
        guard core.device.id == device.id else { throw MessageVault.Failure.invalidRecord }
        var resolvedPeer = peer
        let envelopeAcceptedAtMs: Int64? =
            accepted_at_ms
            ?? ((accepted_at.isFinite && accepted_at > 0) ? Int64((accepted_at * 1000).rounded()) : nil)
        onStage?("receive")
        for message in messages {
            guard message.recipient_device_id == device.id else {
                throw MessageVault.Failure.invalidRecord
            }
            if let peer, let senderID = message.sender_id, senderID != peer {
                throw MessageVault.Failure.invalidRecord
            }
            let outcome = try core.receiveIncoming(
                message, account: grant.account, now: effectiveNowMs,
                fallbackAcceptedAtMs: envelopeAcceptedAtMs,
                validate: { senderUUID in
                    try self.check(grant, vault: vault, device: device, peer: senderUUID, checkGrant: checkGrant)
                },
                commitMetadata: {
                    try vault.put("notification-sync", message.id.uuidString.lowercased(), Data([1]))
                })
            if message.id == targetID {
                if outcome.isReceipt || outcome.droppedBlocked { throw MessageVault.Failure.invalidRecord }
                resolvedPeer = outcome.sender
            }
        }
        guard let targetPeer = resolvedPeer, targetPeer != grant.account else {
            throw MessageVault.Failure.invalidRecord
        }
        onStage?("build_card")
        return try vault.transaction {
            try self.check(grant, vault: vault, device: device, peer: targetPeer, checkGrant: checkGrant)
            guard let data = try vault.get("incoming", idKey) else {
                throw MessageVault.Failure.invalidRecord
            }
            let saved = try JSONDecoder().decode(StoredChat.self, from: data)
            guard saved.envelope.id == targetID, saved.envelope.sender == targetPeer,
                saved.envelope.recipient == grant.account
            else {
                throw MessageVault.Failure.invalidRecord
            }
            return try Self.buildPreviewCardInTransaction(
                saved: saved,
                targetPeer: targetPeer,
                vault: vault,
                effectiveNowMs: effectiveNowMs,
                serverDisplayName: display_name,
                soundDirectories: soundDirectories,
                allowTranscriptPreview: allowTranscriptPreview
            )
        }
    }

    /// Builds a local preview directly from the shared App Group `MessageVault` when
    /// `POST /v1/notifications/envelope` returns HTTP 404 (race where the main app already synced
    /// and ACKed the pending envelope), enforcing the exact same consent, grant, device, trust,
    /// block, identity-change, and latest-unread rules.
    static func localVaultFallbackPreview(
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        hintedMessageID: UUID? = nil,
        nowMs: Int64? = nil,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> LocalFallbackCard? {
        try localVaultFallbackPreviewWithReason(
            grant: grant,
            vault: vault,
            device: device,
            hintedMessageID: hintedMessageID,
            nowMs: nowMs,
            checkGrant: checkGrant
        ).card
    }

    static func localVaultFallbackPreviewWithReason(
        grant: NotificationGrant,
        vault: MessageVault,
        device: DeviceCredential,
        hintedMessageID: UUID? = nil,
        nowMs: Int64? = nil,
        soundDirectories: [URL] = CustomSoundStore.defaultCacheDirectories(),
        allowTranscriptPreview: Bool = true,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (card: LocalFallbackCard?, dropReason: String?) {
        guard grant.account == vault.account else { return (nil, "fallback_account_mismatch") }
        let effectiveNowMs = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
        return try vault.transaction {
            guard try checkGrant() == grant else { return (nil, "fallback_grant_mismatch") }
            guard let consent = try vault.notificationConsent() else { return (nil, "fallback_no_consent") }
            guard consent.epoch == grant.epoch else { return (nil, "fallback_epoch_mismatch") }
            guard try vault.get("local", "registered-device") == Data(device.id.uuidString.lowercased().utf8),
                try vault.get("local", "replacement-consent") == nil,
                try vault.get("local", "initialized") != nil
            else { return (nil, "fallback_device_mismatch") }
            let decoder = JSONDecoder()
            let candidate: StoredChat?
            if let hintedMessageID {
                let idKey = hintedMessageID.uuidString.lowercased()
                if let data = try vault.get("incoming", idKey),
                    let saved = try? decoder.decode(StoredChat.self, from: data),
                    saved.envelope.id == hintedMessageID,
                    saved.envelope.recipient == grant.account,
                    saved.envelope.sender != grant.account,
                    Self.isAcceptedAtWithinConsent(Double(saved.envelope.createdAt) / 1000.0, consent: consent)
                {
                    let peerKey = saved.envelope.sender.uuidString.lowercased()
                    let peerOK =
                        try vault.get("blocked", peerKey) == nil
                        && !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
                    guard peerOK else { return (nil, "fallback_hint_peer_blocked_or_identity") }
                    candidate = saved
                } else {
                    return (nil, "fallback_hint_missing_or_ineligible")
                }
            } else {
                let unreadHeads = try ConversationHistory.latestUnreadIncomingInTransaction(vault)
                var best: StoredChat?
                for entry in unreadHeads {
                    guard entry.peer != grant.account else { continue }
                    let peerKey = entry.peer.uuidString.lowercased()
                    guard try vault.get("blocked", peerKey) == nil,
                        !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
                    else { continue }
                    let idKey = entry.messageID.uuidString.lowercased()
                    if try vault.get("notification-shown", peerKey) == Data(idKey.utf8) {
                        continue
                    }
                    guard let data = try vault.get("incoming", idKey),
                        let saved = try? decoder.decode(StoredChat.self, from: data),
                        saved.envelope.id == entry.messageID,
                        saved.envelope.sender == entry.peer,
                        saved.envelope.recipient == grant.account,
                        !MessageJournal.isSilentControlMessage(
                            features: saved.features, collabObj: saved.collabObj,
                            callMe: saved.callMe, callSignal: saved.callSignal,
                            ignoredReactionEvent: saved.ignoredReactionEvent == true)
                    else { continue }
                    let acceptedSec = Double(saved.envelope.createdAt) / 1000.0
                    guard Self.isAcceptedAtWithinConsent(acceptedSec, consent: consent),
                        effectiveNowMs - saved.envelope.createdAt <= Self.localFallbackMaxAgeMs,
                        saved.envelope.createdAt <= effectiveNowMs + 60_000
                    else { continue }
                    if let current = best {
                        if (saved.envelope.createdAt, saved.envelope.id.uuidString)
                            > (current.envelope.createdAt, current.envelope.id.uuidString)
                        {
                            best = saved
                        }
                    } else {
                        best = saved
                    }
                }
                candidate = best
            }
            guard let saved = candidate else { return (nil, "fallback_no_unread_head") }
            let targetPeer = saved.envelope.sender
            let card: DirectPreviewCard
            do {
                card = try Self.buildPreviewCardInTransaction(
                    saved: saved,
                    targetPeer: targetPeer,
                    vault: vault,
                    effectiveNowMs: effectiveNowMs,
                    serverDisplayName: nil,
                    soundDirectories: soundDirectories,
                    allowTranscriptPreview: allowTranscriptPreview
                )
            } catch let suppression as CallNotificationSuppression {
                throw suppression
            } catch let suppression as ChatNotificationSuppression {
                throw Self.asNonCommittedFallbackSuppression(suppression)
            } catch {
                return (nil, "fallback_build_card_rejected")
            }
            return (
                LocalFallbackCard(
                    id: saved.envelope.id,
                    peer: card.peer,
                    acceptedAt: Double(saved.envelope.createdAt) / 1000.0,
                    sender: card.sender,
                    body: card.body,
                    repeated: card.repeated,
                    immersion: card.immersion,
                    allowReply: card.allowReply,
                    resolvedSound: card.resolvedSound,
                    isReply: card.isReply,
                    isIncomingCall: card.isIncomingCall
                ),
                nil
            )
        }
    }

    private static func buildPreviewCardInTransaction(
        saved: StoredChat,
        targetPeer: UUID,
        vault: MessageVault,
        effectiveNowMs: Int64,
        serverDisplayName: String?,
        soundDirectories: [URL],
        allowTranscriptPreview: Bool
    ) throws -> DirectPreviewCard {
        let id = saved.envelope.id
        let idKey = id.uuidString.lowercased()
        let peerKey = targetPeer.uuidString.lowercased()
        if let callSignal = saved.callSignal {
            // Silent call signals never enter ConversationHistory; only fresh incoming offers
            // from trusted, non-blocked, non-identity-changed peers produce a call notification.
            guard try MessageRequests.isTrustedInTransaction(vault, peer: targetPeer, memoize: true),
                !(try MessageRequests.isBlockedInTransaction(vault, peer: targetPeer))
            else { throw MessageVault.Failure.invalidRecord }
            guard callSignal.type == .offer else {
                throw CallNotificationSuppression.nonOfferSignal
            }
            guard !callSignal.isOfferStale(nowMs: effectiveNowMs) else {
                throw CallNotificationSuppression.expiredOffer
            }
            guard let sdp = callSignal.sdp,
                SdpAudioPolicy.hasValidDtlsFingerprint(in: sdp)
            else { throw MessageVault.Failure.invalidRecord }
            let fingerprint = Data(idKey.utf8)
            let repeated = try vault.get("notification-shown", peerKey) == fingerprint
            if !repeated { try vault.put("notification-shown", peerKey, fingerprint) }
            let displaySender = try resolveDisplaySender(
                vault: vault, peerKey: peerKey, serverDisplayName: serverDisplayName)
            // Live incoming WebRTC calls keep the full continuous call ringtone, never a 5s chime.
            return DirectPreviewCard(
                sender: displaySender, body: String(localized: "Incoming voice call"),
                repeated: repeated, immersion: nil, peer: targetPeer, allowReply: false,
                resolvedSound: .defaultSound, isIncomingCall: true)
        }
        try checkEtiquetteSuppressionInTransaction(saved: saved, targetPeer: targetPeer, vault: vault)
        guard try ConversationHistory.isLatestUnread(vault, peer: targetPeer, message: id) else {
            throw MessageVault.Failure.invalidRecord
        }
        // One bounded marker per conversation. Older messages fail the latest-unread check.
        let fingerprint = Data(idKey.utf8)
        let repeated = try vault.get("notification-shown", peerKey) == fingerprint
        if !repeated { try vault.put("notification-shown", peerKey, fingerprint) }
        let trusted = try MessageRequests.isTrustedInTransaction(vault, peer: targetPeer, memoize: true)
        let blocked = try MessageRequests.isBlockedInTransaction(vault, peer: targetPeer)
        let listPrefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: targetPeer)
        if listPrefs.muted {
            let badge = try? NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: vault.account)
            throw ChatNotificationSuppression.muted(badgeCount: badge, didCommitNewMessage: true)
        }
        if !trusted && !blocked {
            return DirectPreviewCard(
                sender: String(localized: "Vipi"), body: String(localized: "New message request"),
                repeated: repeated, immersion: nil, peer: targetPeer, allowReply: false,
                resolvedSound: .defaultSound)
        }
        let soundSlot: CustomSoundSlot = saved.callMe?.action == .request ? .callMe : .message
        let resolvedSound: CustomSoundStore.NotificationSoundOutcome =
            repeated
            ? .silent
            : (try? CustomSoundStore.evaluateDirectNotificationSoundInTransaction(
                vault: vault,
                peer: targetPeer,
                slot: soundSlot,
                nowMs: effectiveNowMs,
                directories: soundDirectories
            ).outcome) ?? .defaultSound
        let allowReply = trusted && !blocked
        let displaySender = try resolveDisplaySender(
            vault: vault, peerKey: peerKey, serverDisplayName: serverDisplayName)
        let attachments = saved.attachments ?? []
        let isVoicePlaceholder =
            attachments.count == 1
            && attachments[0].kind == .voice
            && Self.isVoicePlaceholderText(saved.text)
        let rawText = isVoicePlaceholder ? "" : NotificationAccess.line(saved.text)
        let isReplyMessage = saved.features?.reply != nil
        if !rawText.isEmpty {
            let immersion = try? NotificationImmersion.plan(
                vault: vault, peer: targetPeer, id: id, original: saved.text)
            return DirectPreviewCard(
                sender: displaySender, body: rawText, repeated: repeated,
                immersion: immersion, peer: targetPeer, allowReply: allowReply,
                resolvedSound: resolvedSound, isReply: isReplyMessage)
        }
        if !attachments.isEmpty {
            let label = attachmentPreviewLabel(
                for: attachments,
                allowTranscriptPreview: allowTranscriptPreview
            )
            guard !label.isEmpty else { throw MessageVault.Failure.invalidRecord }
            return DirectPreviewCard(
                sender: displaySender, body: label, repeated: repeated,
                immersion: nil, peer: targetPeer, allowReply: allowReply,
                resolvedSound: resolvedSound, isReply: isReplyMessage)
        }
        throw MessageVault.Failure.invalidRecord
    }

    private static func asNonCommittedFallbackSuppression(
        _ suppression: ChatNotificationSuppression
    ) -> ChatNotificationSuppression {
        switch suppression {
        case .muted(let badge, _):
            return .muted(badgeCount: badge, didCommitNewMessage: false)
        case .silent(let badge, _):
            return .silent(badgeCount: badge, didCommitNewMessage: false)
        case .deferred(
            let account, let convID, let scope, let targetID, let releaseAtMs, let heldCount, let badge, _):
            return .deferred(
                account: account, conversationID: convID, scope: scope, targetID: targetID,
                releaseAtMs: releaseAtMs, heldCount: heldCount, badgeCount: badge,
                didCommitNewMessage: false)
        }
    }

    private static func checkEtiquetteSuppressionInTransaction(
        saved: StoredChat,
        targetPeer: UUID,
        vault: MessageVault
    ) throws {
        let listPrefs = try ChatListPreferencesStore.loadDirectInTransaction(vault, peer: targetPeer)
        let convKey = EtiquetteHoldStore.directConversationKey(targetPeer)
        if try EtiquetteHoldStore.isMessageHeldInTransaction(
            vault, conversationKey: convKey, messageID: saved.envelope.id)
        {
            let badge = try? NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: vault.account)
            if listPrefs.muted {
                throw ChatNotificationSuppression.muted(badgeCount: badge, didCommitNewMessage: true)
            }
            if let meta = try EtiquetteHoldStore.metaInTransaction(vault, conversationKey: convKey) {
                let convID = DeferredAlertScheduler.conversationIdentifier(scope: "direct", targetID: targetPeer)
                throw ChatNotificationSuppression.deferred(
                    account: vault.account, conversationID: convID, scope: "direct",
                    targetID: targetPeer, releaseAtMs: meta.earliestReleaseAtMs,
                    heldCount: meta.heldCount, badgeCount: badge, didCommitNewMessage: true)
            }
            throw ChatNotificationSuppression.silent(badgeCount: badge, didCommitNewMessage: true)
        }
        if listPrefs.muted {
            let badge = try? NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: vault.account)
            throw ChatNotificationSuppression.muted(badgeCount: badge, didCommitNewMessage: true)
        }
        if saved.silent == true || saved.etiquette?.mode == .silent {
            let badge = try? NotificationGroupV2Envelope.totalUnreadCountInTransaction(vault, account: vault.account)
            throw ChatNotificationSuppression.silent(badgeCount: badge, didCommitNewMessage: true)
        }
    }

    private func resolveDisplaySender(vault: MessageVault, peerKey: String) throws -> String {
        try Self.resolveDisplaySender(vault: vault, peerKey: peerKey, serverDisplayName: display_name)
    }

    static func resolveDisplaySender(
        vault: MessageVault, peerKey: String, serverDisplayName: String?
    ) throws -> String {
        struct ContactName: Decodable { let display_name: String }
        let storedContact = try vault.get("contact", peerKey).flatMap {
            try? JSONDecoder().decode(ContactName.self, from: $0).display_name
        }
        let fallbackName = try vault.get("sealed-sender-name", peerKey).map {
            String(decoding: $0, as: UTF8.self)
        }
        let candidates = [storedContact, serverDisplayName, fallbackName]
        for candidate in candidates {
            guard let candidate else { continue }
            let clean = NotificationAccess.line(candidate, limit: 80)
            if !clean.isEmpty { return clean }
        }
        return String(localized: "New conversation")
    }

    #if !VIPI_NOTIFICATION_EXTENSION
    struct DecryptedCallOfferResult: Equatable, Sendable {
        let callID: UUID
        let peer: UUID
        let sender: String
        let peerHandle: String
        let signal: CallSignalPayload
        let previewsAllowed: Bool
    }

    /// Decrypts a VoIP call offer directly inside the main app using the main app's own vault
    /// without requiring NSE `NotificationAccess.grant()` or `outside-previews` consent, so
    /// turning off Lock-Screen message previews never kills incoming voice calls.
    func decryptCallOfferForMainApp(
        account: UUID,
        vault: MessageVault,
        device: DeviceCredential,
        trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        nowMs: Int64? = nil
    ) throws -> DecryptedCallOfferResult? {
        guard account == vault.account, peer != account,
            messages.count <= 8, messages.allSatisfy({ !$0.hasGroupContext })
        else { throw MessageVault.Failure.invalidRecord }
        let effectiveNowMs = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
        let targetID = effectiveMessageID
        let idKey = targetID.uuidString.lowercased()
        func checkMainAppDeviceAndPeer(_ peerID: UUID?) throws {
            guard try vault.get("local", "registered-device") == Data(device.id.uuidString.lowercased().utf8),
                try vault.get("local", "replacement-consent") == nil,
                try vault.get("local", "initialized") != nil
            else { throw MessageVault.Failure.invalidRecord }
            if let peerID {
                let peerKey = peerID.uuidString.lowercased()
                guard try vault.get("blocked", peerKey) == nil,
                    !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
                else { throw MessageVault.Failure.invalidRecord }
            }
        }
        try vault.transaction { try checkMainAppDeviceAndPeer(peer) }
        let core = try MessagingCore(vault: vault, trustRoots: trustRoots)
        guard core.device.id == device.id else { throw MessageVault.Failure.invalidRecord }
        var resolvedPeer = peer
        var cancelledCallIDs = Set<String>()
        let envelopeAcceptedAtMs: Int64? =
            accepted_at_ms
            ?? ((accepted_at.isFinite && accepted_at > 0) ? Int64((accepted_at * 1000).rounded()) : nil)
        for message in messages {
            guard message.recipient_device_id == device.id else {
                throw MessageVault.Failure.invalidRecord
            }
            if let peer, let senderID = message.sender_id, senderID != peer {
                throw MessageVault.Failure.invalidRecord
            }
            let outcome = try core.receiveIncoming(
                message, account: account, now: effectiveNowMs,
                fallbackAcceptedAtMs: envelopeAcceptedAtMs,
                validate: { senderUUID in
                    try checkMainAppDeviceAndPeer(senderUUID)
                },
                commitMetadata: {
                    try vault.put("notification-sync", message.id.uuidString.lowercased(), Data([1]))
                })
            if let signal = outcome.chat?.callSignal, signal.type == .hangup || signal.type == .busy {
                cancelledCallIDs.insert(signal.callID)
            }
            if message.id == targetID {
                if outcome.isReceipt || outcome.droppedBlocked { return nil }
                resolvedPeer = outcome.sender
            }
        }
        if resolvedPeer == nil, already_delivered == true || messages.isEmpty {
            resolvedPeer = try vault.readTransaction {
                try vault.get("incoming", idKey).flatMap {
                    try? JSONDecoder().decode(StoredChat.self, from: $0).envelope.sender
                }
            }
        }
        guard let targetPeer = resolvedPeer, targetPeer != account else {
            return nil
        }
        let peerKey = targetPeer.uuidString.lowercased()
        return try vault.transaction {
            try checkMainAppDeviceAndPeer(targetPeer)
            guard let data = try vault.get("incoming", idKey),
                let saved = try? JSONDecoder().decode(StoredChat.self, from: data),
                saved.envelope.id == targetID, saved.envelope.sender == targetPeer,
                saved.envelope.recipient == account,
                let callSignal = saved.callSignal?.validated(),
                callSignal.type == .offer,
                !cancelledCallIDs.contains(callSignal.callID),
                !callSignal.isOfferStale(nowMs: effectiveNowMs),
                let sdp = callSignal.sdp,
                SdpAudioPolicy.hasValidDtlsFingerprint(in: sdp),
                sdp.contains("m=audio"),
                let callID = callSignal.callUUID,
                try MessageRequests.isTrustedInTransaction(vault, peer: targetPeer, memoize: true),
                !(try MessageRequests.isBlockedInTransaction(vault, peer: targetPeer))
            else { return nil }
            let previewsAllowed = (try vault.notificationConsent()) != nil
            let displaySender: String
            let peerHandle: String
            if previewsAllowed {
                displaySender = try resolveDisplaySender(vault: vault, peerKey: peerKey)
                struct ContactHandle: Decodable { let username: String? }
                peerHandle =
                    (try vault.get("contact", peerKey).flatMap {
                        try? JSONDecoder().decode(ContactHandle.self, from: $0).username
                    }) ?? peerKey
            } else {
                displaySender = String(localized: "Incoming Vipi Call")
                peerHandle = callID.uuidString.lowercased()
            }
            return DecryptedCallOfferResult(
                callID: callID, peer: targetPeer, sender: displaySender,
                peerHandle: peerHandle, signal: callSignal, previewsAllowed: previewsAllowed)
        }
    }
    #endif

    static func checkAccess(
        _ grant: NotificationGrant, acceptedAt: Double, vault: MessageVault, device: DeviceCredential, peer: UUID?,
        checkGrant: () throws -> NotificationGrant?
    ) throws {
        guard try checkGrant() == grant, let consent = try vault.notificationConsent(),
            consent.epoch == grant.epoch, isAcceptedAtWithinConsent(acceptedAt, consent: consent),
            try vault.get("local", "registered-device") == Data(device.id.uuidString.lowercased().utf8),
            try vault.get("local", "replacement-consent") == nil,
            try vault.get("local", "initialized") != nil
        else { throw MessageVault.Failure.invalidRecord }
        if let peer {
            let peerKey = peer.uuidString.lowercased()
            guard try vault.get("blocked", peerKey) == nil,
                !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey))
            else { throw MessageVault.Failure.invalidRecord }
        }
    }

    private func check(
        _ grant: NotificationGrant, vault: MessageVault, device: DeviceCredential, peer: UUID?,
        checkGrant: () throws -> NotificationGrant?
    ) throws {
        try Self.checkAccess(
            grant, acceptedAt: accepted_at, vault: vault, device: device, peer: peer, checkGrant: checkGrant)
    }

    static func currentLanguage(
        messageID: UUID, peer: UUID?, acceptedAt: Double,
        grant: NotificationGrant, vault: MessageVault, device: DeviceCredential,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> NotificationLanguage? {
        try vault.readTransaction {
            let targetPeer: UUID?
            if let peer {
                targetPeer = peer
            } else if let data = try vault.get("incoming", messageID.uuidString.lowercased()),
                let saved = try? JSONDecoder().decode(StoredChat.self, from: data)
            {
                targetPeer = saved.envelope.sender
            } else {
                targetPeer = nil
            }
            guard let targetPeer else { throw MessageVault.Failure.invalidRecord }
            try checkAccess(
                grant, acceptedAt: acceptedAt, vault: vault, device: device, peer: targetPeer, checkGrant: checkGrant)
            guard try ConversationHistory.isLatestUnread(vault, peer: targetPeer, message: messageID) else {
                throw MessageVault.Failure.invalidRecord
            }
            return try NotificationLanguage.current(vault: vault, peer: targetPeer)
        }
    }

    func currentLanguage(
        grant: NotificationGrant, vault: MessageVault, device: DeviceCredential,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> NotificationLanguage? {
        try Self.currentLanguage(
            messageID: id, peer: peer, acceptedAt: accepted_at,
            grant: grant, vault: vault, device: device, checkGrant: checkGrant)
    }
}
