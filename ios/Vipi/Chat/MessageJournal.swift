import Foundation
import CryptoKit
import VipiCore

/// Ownership: Durable direct-message journal owning local drafts, immutable
/// encrypted outbox envelopes, incoming records, and 7-day send TTL expiry.
/// Threading: Synchronous value operations executing inside `MessageVault`
/// transactions so envelope encryption and timeline insertion commit atomically.
/// Security: Binds every envelope via SHA-256 `fingerprint()` across metadata and
/// ciphertext; retries resend exact stored ciphertext without silent re-encryption.

/// Transport-independent persistence. Only a returned, committed receive() may
/// lead to a delivery acknowledgement. Retrying reuses saved ciphertext.
final class MessageJournal {
    enum Failure: Error { case invalidMessage, conflict, terminal, missingMessage }
    static let ttl: Int64 = 72 * 60 * 60 * 1000
    static let maxSealedSenderNameCharacters = 80
    static let maxSealedSenderNameScalars = 256
    private static let maxCombiningMarksPerBase = 2
    private static let sealedSenderStripScalars: Set<UInt32> = [
        0x00AD, 0x061C, 0x200B, 0x200E, 0x200F, 0x202A, 0x202B, 0x202C, 0x202D, 0x202E, 0x2060, 0x2066, 0x2067, 0x2068,
        0x2069, 0xFEFF
    ]

    /// Strips BiDi overrides/isolates, zero-width/soft-hyphen/word-joiner spoofing marks, and
    /// non-whitespace controls (C0/C1), caps combining-mark floods per base scalar (Zalgo protection),
    /// collapses whitespace/newline runs to single ASCII spaces, and bounds graphemes & scalars without
    /// splitting multi-scalar emoji clusters.
    static func sanitizeSealedSenderName(
        _ raw: String,
        limit: Int = maxSealedSenderNameCharacters,
        maxScalars: Int = maxSealedSenderNameScalars
    ) -> String {
        guard limit > 0, maxScalars > 0 else { return "" }
        var stripped = String.UnicodeScalarView()
        stripped.reserveCapacity(min(raw.unicodeScalars.count, maxScalars))
        var combiningRun = 0
        for scalar in raw.unicodeScalars {
            let cat = scalar.properties.generalCategory
            let isStripFormat = cat == .format && scalar.value != 0x200C && scalar.value != 0x200D
            let isNonWhitespaceControl = cat == .control && !CharacterSet.whitespacesAndNewlines.contains(scalar)
            if sealedSenderStripScalars.contains(scalar.value) || isStripFormat || isNonWhitespaceControl {
                continue
            }
            if cat == .nonspacingMark || cat == .enclosingMark || cat == .spacingMark {
                combiningRun += 1
                if combiningRun > maxCombiningMarksPerBase { continue }
            } else {
                combiningRun = 0
            }
            stripped.append(scalar)
        }
        let collapsed = String(stripped)
            .components(separatedBy: .whitespacesAndNewlines)
            .filter { !$0.isEmpty }
            .joined(separator: " ")
        var result = ""
        var charCount = 0
        var scalarCount = 0
        for ch in collapsed {
            let nextScalars = scalarCount + ch.unicodeScalars.count
            guard charCount < limit, nextScalars <= maxScalars else { break }
            result.append(ch)
            charCount += 1
            scalarCount = nextScalars
        }
        return result.trimmingCharacters(in: .whitespaces)
    }

    private func storeSealedSenderNameInTransaction(_ rawName: String?, senderKey: String) throws {
        guard let rawName else { return }
        let cleanName = Self.sanitizeSealedSenderName(rawName)
        if !cleanName.isEmpty {
            try vault.put("sealed-sender-name", senderKey, Data(cleanName.utf8))
        }
    }
    let vault: MessageVault
    private let encoder = JSONEncoder(), decoder = JSONDecoder()
    init(vault: MessageVault) { self.vault = vault }
    private func key(_ id: UUID) -> String { id.uuidString.lowercased() }
    private func validTime(_ created: Int64, _ now: Int64) -> Bool {
        created >= 0 && now >= 0 && created <= Int64.max - Self.ttl && now <= Int64.max - 300_000
            && created <= now + 300_000 && now < created + Self.ttl
    }
    /// Retry time check for already-persisted drafts/outgoing messages: skips the
    /// `createdAt <= now + 300_000` future-skew rejection so NTP backward clock steps
    /// never freeze in-flight retries (matching Android `MessageJournal`).
    private func validRetryTime(_ created: Int64, _ now: Int64) -> Bool {
        created >= 0 && now >= 0 && created <= Int64.max - Self.ttl && now < created + Self.ttl
    }
    func avatar(_ account: UUID) throws -> PrivateProfileAvatar? {
        try vault.readTransaction { try avatarInTransaction(account) }
    }
    private func avatarInTransaction(_ account: UUID) throws -> PrivateProfileAvatar? {
        try vault.get("private-avatar", key(account)).map { try decoder.decode(PrivateProfileAvatar.self, from: $0) }
    }
    private func updateAvatar(_ value: PrivateProfileAvatar, for account: UUID) throws {
        guard value.revision > (try avatarInTransaction(account)?.revision ?? 0) else { return }
        try vault.put("private-avatar", key(account), encoder.encode(value))
    }
    func setOwnAvatar(_ jpeg: Data?, now: Int64) throws {
        try vault.transaction {
            let old = try avatarInTransaction(vault.account)?.revision ?? 0
            guard old < Int64.max else { throw Failure.invalidMessage }
            try updateAvatar(PrivateProfileAvatar(revision: max(old + 1, now), jpeg: jpeg), for: vault.account)
        }
    }
    private func featuresToSend(
        id: UUID, recipient: UUID, date: Int64, text: String, attachments: [AttachmentManifest],
        requested: ChatFeatures?
    ) throws -> ChatFeatures? {
        guard requested == requested?.validated(in: text) else { throw Failure.invalidMessage }
        guard requested?.link_preview != nil else { return requested }
        return try ChatFeatures.fit(requested) { candidate in
            try encoder.encode(
                ChatPayload(
                    version: 1, id: key(id), sender: key(vault.account), recipient: key(recipient), createdAt: date,
                    text: text, attachments: attachments.isEmpty ? nil : attachments,
                    chat_features: candidate.map(WireChatFeatures.init)))
        }.0
    }
    static func isSilentControlMessage(
        features: ChatFeatures?, collabObj: VipiCollabPayload?, callMe: CallMePayload?,
        callSignal: CallSignalPayload? = nil, ignoredReactionEvent: Bool = false
    ) -> Bool {
        if ignoredReactionEvent || features?.reaction != nil || callSignal != nil { return true }
        if collabObj?.op == .patch { return true }
        if let callMe, callMe.action != .request { return true }
        return false
    }
    func saveDraft(
        id: UUID, recipient: UUID, text: String, createdAt: Int64, now: Int64, consumeCompose: Bool = false,
        consumeVoice: String? = nil, attachments: [AttachmentManifest] = [], features requested: ChatFeatures? = nil,
        silent: Bool = false, etiquette: EtiquettePayload? = nil, collabObj: VipiCollabPayload? = nil,
        callMe: CallMePayload? = nil, paymentRequest: PaymentRequestPayload? = nil,
        callSignal: CallSignalPayload? = nil
    ) throws {
        let features = try featuresToSend(
            id: id, recipient: recipient, date: createdAt, text: text, attachments: attachments, requested: requested)
        try MessageAttachments.validate(attachments)
        let validEtiquette = etiquette?.clamped(createdAtMs: createdAt)
        let validCollab = collabObj.flatMap { $0.validated() }
        let validCallMe = callMe.flatMap { $0.validated() }
        let validPaymentReq = paymentRequest.flatMap { $0.validated() }
        let validCallSignal = callSignal.flatMap { $0.validated() }
        guard (collabObj == nil || validCollab != nil), (callMe == nil || validCallMe != nil),
            (paymentRequest == nil || validPaymentReq != nil), (callSignal == nil || validCallSignal != nil)
        else { throw Failure.invalidMessage }
        let effectiveSilent = silent || validEtiquette?.mode == .silent
        let silentFlag: Bool? = effectiveSilent ? true : nil
        let silentControl = Self.isSilentControlMessage(
            features: features, collabObj: validCollab, callMe: validCallMe, callSignal: validCallSignal)
        try vault.transaction {
            guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty,
                text.utf8.count <= 32768
            else { throw Failure.invalidMessage }
            if let bytes = try vault.get("outgoing", key(id)) {
                let saved = try decoder.decode(StoredChat.self, from: bytes)
                guard saved.text == text, saved.features == features, (saved.attachments ?? []) == attachments,
                    saved.envelope.recipient == recipient, saved.envelope.createdAt == createdAt,
                    (saved.silent == true) == effectiveSilent, saved.etiquette == validEtiquette,
                    saved.collabObj == validCollab, saved.callMe == validCallMe,
                    saved.paymentRequest == validPaymentReq, saved.callSignal == validCallSignal
                else { throw Failure.conflict }
                guard validRetryTime(createdAt, now) else { throw Failure.invalidMessage }
                return
            }
            let draft = DraftChat(
                id: id, recipient: recipient, text: text, createdAt: createdAt,
                attachments: attachments.isEmpty ? nil : attachments, features: features, silent: silentFlag,
                etiquette: validEtiquette, collabObj: validCollab, callMe: validCallMe,
                paymentRequest: validPaymentReq, callSignal: validCallSignal)
            if let bytes = try vault.get("draft", key(id)) {
                guard try decoder.decode(DraftChat.self, from: bytes) == draft else {
                    throw Failure.conflict
                }
                guard validRetryTime(createdAt, now) else { throw Failure.invalidMessage }
                return
            }
            guard validTime(createdAt, now) else { throw Failure.invalidMessage }
            try vault.put("draft", key(id), encoder.encode(draft))
            if let callID = validCallSignal?.callID {
                try vault.put(
                    Self.callSignalIndexKind,
                    Self.callSignalIndexKey(callID: callID, bucket: "draft", recordKey: key(id)),
                    Data([1]))
            }
            if let validCollab {
                try VipiCollabStore.applyOutgoingInTransaction(
                    vault, ref: .direct(recipient), payload: validCollab, now: now)
            }
            if let validCallMe {
                try CallMeStore.recordOutgoingInTransaction(
                    vault, peer: recipient, payload: validCallMe, createdAt: createdAt, now: now)
            }
            if !silentControl {
                try MessageRequests.markAcceptedInTransaction(vault, peer: recipient)
                try ConversationHistory.record(vault, kind: "draft", id: id, peer: recipient, createdAt: createdAt)
                try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault, peer: recipient, messageID: id, text: text, createdAt: createdAt, outgoing: true,
                    attachments: attachments, features: features)
            }
            if !silentControl, consumeCompose, try vault.get("compose", key(recipient)) == Data(text.utf8) {
                try vault.remove("compose", key(recipient))
                try vault.remove("compose-features", "direct:" + key(recipient))
                try vault.remove("compose-preview-muted", "direct:" + key(recipient))
            }
            if let consumeVoice {
                guard let data = try vault.get("voice-compose", key(recipient)),
                    try decoder.decode(AttachmentManifest.self, from: data).id == consumeVoice
                else { throw Failure.conflict }
                try vault.remove("voice-compose", key(recipient))
            }
        }
    }
    func draft(_ id: UUID) throws -> DraftChat? {
        try vault.readTransaction {
            try vault.get("draft", key(id)).map { try decoder.decode(DraftChat.self, from: $0) }
        }
    }
    func applyDraftStatus(_ id: UUID, state: String) throws {
        guard ["failed", "expired", "cancelled"].contains(state) else { throw Failure.invalidMessage }
        try vault.transaction {
            guard let bytes = try vault.get("draft", key(id)) else { return }
            var draft = try decoder.decode(DraftChat.self, from: bytes)
            guard draft.state == "queued" else { return }
            draft.state = state
            try vault.put("draft", key(id), encoder.encode(draft))
        }
    }
    func pendingDrafts(now: Int64) throws -> [DraftChat] {
        try vault.transaction {
            guard now >= 0 else { throw Failure.invalidMessage }
            var result: [DraftChat] = []
            for id in try vault.ids("draft") {
                guard let data = try vault.get("draft", id) else { throw Failure.missingMessage }
                var saved = try decoder.decode(DraftChat.self, from: data)
                if now >= saved.createdAt + Self.ttl {
                    saved.state = "expired"
                    try vault.put("draft", id, encoder.encode(saved))
                } else if saved.state == "queued" {
                    result.append(saved)
                }
            }
            result.sort {
                if $0.createdAt != $1.createdAt { return $0.createdAt < $1.createdAt }
                return $0.id.uuidString.lowercased() < $1.id.uuidString.lowercased()
            }
            return result
        }
    }
    func discardFailedOrExpiredOutgoing(_ id: UUID) throws {
        try vault.transaction {
            let recordKey = key(id)
            if let bytes = try vault.get("draft", recordKey),
                let draft = try? decoder.decode(DraftChat.self, from: bytes),
                ["failed", "expired"].contains(draft.state)
            {
                try vault.remove("draft", recordKey)
                _ = try EtiquetteHoldStore.removeMessageInTransaction(
                    vault,
                    conversationKey: EtiquetteHoldStore.directConversationKey(draft.recipient),
                    messageID: draft.id)
            }
            if let bytes = try vault.get("outgoing", recordKey),
                let saved = try? decoder.decode(StoredChat.self, from: bytes),
                ["failed", "expired"].contains(saved.state)
            {
                try vault.remove("outgoing", recordKey)
                try vault.remove("pending", recordKey)
                _ = try EtiquetteHoldStore.removeMessageInTransaction(
                    vault,
                    conversationKey: EtiquetteHoldStore.directConversationKey(saved.envelope.recipient),
                    messageID: saved.envelope.id)
            }
        }
    }
    private struct AttachedPiggybacks {
        var avatarRev: Int64?
        var lcRev: Int64?
        var lcFp: String?
        var tzRev: Int64?
        var tzFp: String?
        var routineRev: Int64?
        var routineFp: String?
        var ppRev: Int64?
        var ppFp: String?
        var ppNonEmpty: Bool?
        var soundSlot: CustomSoundSlot?
        var soundUpdatedAtMs: Int64?
    }

    private func attachAllPiggybacksInTransaction(
        payload: inout ChatPayload,
        clear: inout Data,
        allowPiggyback: Bool,
        recipient: UUID,
        target: Data?,
        isGuestAccount: Bool,
        now: Int64
    ) throws -> AttachedPiggybacks {
        var result = AttachedPiggybacks()
        guard allowPiggyback else { return result }
        if let lc = try PeerLearningStore.outboundContextIfNeededInTransaction(
            vault, ref: .direct(recipient), peer: recipient, now: now)
        {
            payload.learning_context = EncodedLearningContext(lc)
            let decorated = try encoder.encode(payload)
            if decorated.count <= 58 * 1024 {
                clear = decorated
                result.lcRev = lc.revision
                result.lcFp = lc.fingerprint
            } else {
                payload.learning_context = nil
            }
        }
        if let tzHint = try PeerTimezoneStore.outboundHintIfNeededInTransaction(vault, peer: recipient, now: now) {
            payload.timezone_hint = EncodedTimezoneHint(tzHint)
            let decorated = try encoder.encode(payload)
            if decorated.count <= 58 * 1024 {
                clear = decorated
                result.tzRev = tzHint.revision
                result.tzFp = tzHint.fingerprint
            } else {
                payload.timezone_hint = nil
            }
        }
        let routineAttached = try attachRoutineHintIfNeededInTransaction(
            payload: &payload, clear: &clear, allowPiggyback: true,
            recipient: recipient, isGuestAccount: isGuestAccount, now: now)
        result.routineRev = routineAttached.revision
        result.routineFp = routineAttached.fingerprint
        if let pp = try PeerPaymentProfileStore.outboundProfileForPiggybackInTransaction(
            vault, peer: recipient, requireDirectTrust: true, now: now)
        {
            payload.payment_profile = EncodedPaymentProfile(pp)
            let decorated = try encoder.encode(payload)
            if decorated.count <= 58 * 1024 {
                clear = decorated
                result.ppRev = pp.revision
                result.ppFp = pp.fingerprint
                result.ppNonEmpty = !pp.isEmpty
            } else {
                payload.payment_profile = nil
            }
        }
        let lastAvatar = try target.flatMap {
            try vault.get("sent-avatar", key(recipient) + "/" + String(decoding: $0, as: UTF8.self))
        }
        let lastRevision = lastAvatar.flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
        if let own = try avatarInTransaction(vault.account), own.revision > lastRevision {
            payload.profile_avatar = EncodedProfileAvatar(own)
            let decorated = try encoder.encode(payload)
            if decorated.count <= 58 * 1024 {
                clear = decorated
                result.avatarRev = own.revision
            } else {
                payload.profile_avatar = nil
            }
        }
        let soundAttached = try attachCustomSoundIfNeededInTransaction(
            payload: &payload, clear: &clear, recipient: recipient,
            target: target, isGuestAccount: isGuestAccount)
        result.soundSlot = soundAttached.slot
        result.soundUpdatedAtMs = soundAttached.updatedAtMs
        return result
    }

    private func attachCustomSoundIfNeededInTransaction(
        payload: inout ChatPayload,
        clear: inout Data,
        recipient: UUID,
        target: Data?,
        isGuestAccount: Bool
    ) throws -> (slot: CustomSoundSlot?, updatedAtMs: Int64?) {
        guard let target else { return (nil, nil) }
        let deviceKey = String(decoding: target, as: UTF8.self)
        let slot: CustomSoundSlot = payload.call_me != nil ? .callMe : .message
        guard
            let sound = try CustomSoundStore.outboundDirectSoundIfNeededInTransaction(
                vault, peer: recipient, slot: slot, peerDeviceKey: deviceKey, isGuestAccount: isGuestAccount)
        else { return (nil, nil) }
        payload.notification_sound = EncodedNotificationSound(sound)
        let decorated = try encoder.encode(payload)
        if decorated.count <= 58 * 1024 {
            clear = decorated
            return (sound.slot, sound.updatedAtMs)
        }
        payload.notification_sound = nil
        return (nil, nil)
    }

    private func receiveCustomSoundInTransaction(
        payload: ChatPayload,
        sender: UUID,
        trust: Bool,
        isGuestAccount: Bool,
        now: Int64
    ) throws {
        guard let incomingSound = payload.notification_sound?.value,
            incomingSound.slot != .group,
            !isGuestAccount,
            !(try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: sender))
        else { return }
        let senderKey = key(sender)
        let blocked = try vault.get("blocked", senderKey) != nil
        let changed = try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: senderKey)
        _ = try CustomSoundStore.receiveManifestInTransaction(
            vault,
            entityId: senderKey,
            incoming: incomingSound,
            isTrusted: trust,
            isBlocked: blocked,
            hasUnreviewedIdentityChange: changed,
            nowMs: now
        )
    }

    private func attachRoutineHintIfNeededInTransaction(
        payload: inout ChatPayload,
        clear: inout Data,
        allowPiggyback: Bool,
        recipient: UUID,
        isGuestAccount: Bool,
        now: Int64
    ) throws -> (revision: Int64?, fingerprint: String?) {
        guard allowPiggyback,
            let routineHint = try LocalRoutineStore.outboundRoutineHintIfNeededInTransaction(
                vault, peer: recipient, isGuestAccount: isGuestAccount, now: now)
        else { return (nil, nil) }
        payload.routine_hint = EncodedRoutineHint(routineHint)
        let decorated = try encoder.encode(payload)
        if decorated.count <= 58 * 1024 {
            clear = decorated
            return (routineHint.revision, LocalRoutineStore.hintFingerprint(routineHint))
        }
        payload.routine_hint = nil
        return (nil, nil)
    }

    private struct ResolvedDirectEtiquette {
        let etiquette: EtiquettePayload?
        let isSilent: Bool
        let suppressUnread: Bool
        let heldReleaseAtMs: Int64?
        let isBurstHold: Bool
    }

    private func resolveIncomingEtiquetteInTransaction(
        payload: ChatPayload,
        envelope: ChatEnvelope,
        now: Int64,
        transportSilent: Bool,
        isGuestAccount: Bool
    ) throws -> ResolvedDirectEtiquette {
        let effectiveGuest =
            isGuestAccount
            || (try? LocalRoutineStore.isGuestPeerInTransaction(vault, peer: vault.account)) == true
        if let rHint = payload.routine_hint?.value {
            try LocalRoutineStore.receiveInTransaction(
                vault, peer: envelope.sender, hint: rHint, isGuestAccount: effectiveGuest)
        }
        let decoded = payload.etiquette?.decodeWire(
            createdAtMs: envelope.createdAt,
            transportSilent: transportSilent
        )
        let validEtiquette = decoded?.payload
        let fallbackTransportSilent =
            validEtiquette == nil
            ? (decoded.map { $0.effectiveMode == .silent } ?? transportSilent)
            : (validEtiquette?.mode == .silent)
        let resolution = try EtiquetteHoldStore.resolveIncomingDirectInTransaction(
            vault,
            peer: envelope.sender,
            etiquette: validEtiquette,
            transportSilent: fallbackTransportSilent,
            createdAtMs: envelope.createdAt,
            nowMs: now,
            isGuestAccount: effectiveGuest
        )
        return ResolvedDirectEtiquette(
            etiquette: validEtiquette,
            isSilent: resolution.isSilent,
            suppressUnread: resolution.suppressUnread,
            heldReleaseAtMs: resolution.heldReleaseAtMs,
            isBurstHold: resolution.isBurstHold
        )
    }

    func queue(
        id: UUID, recipient: UUID, text: String, createdAt: Int64, now: Int64, attachments: [AttachmentManifest] = [],
        features requested: ChatFeatures? = nil, senderDevice: UUID? = nil, senderName: String? = nil,
        silent: Bool = false, etiquette: EtiquettePayload? = nil, isGuestAccount: Bool = false,
        collabObj: VipiCollabPayload? = nil, callMe: CallMePayload? = nil,
        paymentRequest: PaymentRequestPayload? = nil, callSignal: CallSignalPayload? = nil,
        encrypt: (Data) throws -> (Int, Data)
    ) throws -> ChatEnvelope {
        let features = try featuresToSend(
            id: id, recipient: recipient, date: createdAt, text: text, attachments: attachments, requested: requested)
        let validEtiquette = etiquette?.clamped(createdAtMs: createdAt)
        let validCollab = collabObj.flatMap { $0.validated() }
        let validCallMe = callMe.flatMap { $0.validated() }
        let validPaymentReq = paymentRequest.flatMap { $0.validated() }
        let validCallSignal = callSignal.flatMap { $0.validated() }
        guard (collabObj == nil || validCollab != nil), (callMe == nil || validCallMe != nil),
            (paymentRequest == nil || validPaymentReq != nil), (callSignal == nil || validCallSignal != nil)
        else { throw Failure.invalidMessage }
        let effectiveSilent = silent || validEtiquette?.mode == .silent
        try saveDraft(
            id: id, recipient: recipient, text: text, createdAt: createdAt, now: now, attachments: attachments,
            features: features, silent: effectiveSilent, etiquette: validEtiquette, collabObj: validCollab,
            callMe: validCallMe, paymentRequest: validPaymentReq, callSignal: validCallSignal)
        let silentFlag: Bool? = effectiveSilent ? true : nil
        let silentControl = Self.isSilentControlMessage(
            features: features, collabObj: validCollab, callMe: validCallMe, callSignal: validCallSignal)
        return try vault.transaction {
            if let bytes = try vault.get("outgoing", key(id)) {
                let saved = try decoder.decode(StoredChat.self, from: bytes)
                guard saved.text == text, saved.features == features, (saved.attachments ?? []) == attachments,
                    saved.envelope.recipient == recipient, saved.envelope.createdAt == createdAt,
                    (saved.silent == true) == effectiveSilent, saved.etiquette == validEtiquette,
                    saved.collabObj == validCollab, saved.callMe == validCallMe,
                    saved.paymentRequest == validPaymentReq, saved.callSignal == validCallSignal
                else { throw Failure.conflict }
                guard ["queued", "accepted"].contains(saved.state), validRetryTime(createdAt, now) else {
                    throw Failure.terminal
                }
                return saved.envelope
            }
            let persistedDraft = try vault.get("draft", key(id)) != nil
            let timeOK = persistedDraft ? validRetryTime(createdAt, now) : validTime(createdAt, now)
            guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, text.utf8.count <= 32768,
                timeOK
            else { throw Failure.invalidMessage }
            var payload = ChatPayload(
                version: 1, id: key(id), sender: key(vault.account), recipient: key(recipient), createdAt: createdAt,
                text: text, attachments: attachments.isEmpty ? nil : attachments,
                etiquette: validEtiquette.map(EncodedEtiquettePayload.init),
                collab_obj: validCollab.map(EncodedCollabObject.init),
                call_me: validCallMe.map(EncodedCallMePayload.init),
                payment_request: validPaymentReq.map(EncodedPaymentRequest.init),
                call_signal: validCallSignal.map(EncodedCallSignal.init),
                chat_features: features.map(WireChatFeatures.init),
                sender_device_id: senderDevice.map { key($0) },
                sender_name: senderName)
            var clear = try encoder.encode(payload)
            let target = try vault.get("peer-device", key(recipient))
            let allowPiggyback = features?.reaction == nil && validCallSignal == nil
            let piggy = try attachAllPiggybacksInTransaction(
                payload: &payload, clear: &clear, allowPiggyback: allowPiggyback,
                recipient: recipient, target: target, isGuestAccount: isGuestAccount, now: now)
            let (type, ciphertext) = try encrypt(clear)
            guard [2, 3, 4].contains(type), (32...65536).contains(ciphertext.count) else {
                throw Failure.invalidMessage
            }
            let envelope = ChatEnvelope(
                id: id, sender: vault.account, recipient: recipient, createdAt: createdAt, type: type,
                ciphertext: ciphertext)
            try vault.put(
                "outgoing", key(id),
                encoder.encode(
                    StoredChat(
                        envelope: envelope, text: text, state: "queued", includedAvatarRevision: piggy.avatarRev,
                        includedLearningContextRevision: piggy.lcRev,
                        includedLearningContextFingerprint: piggy.lcFp,
                        includedTimezoneHintRevision: piggy.tzRev,
                        includedTimezoneHintFingerprint: piggy.tzFp,
                        includedRoutineHintRevision: piggy.routineRev,
                        includedRoutineHintFingerprint: piggy.routineFp,
                        includedPaymentProfileRevision: piggy.ppRev,
                        includedPaymentProfileFingerprint: piggy.ppFp,
                        includedPaymentProfileNonEmpty: piggy.ppNonEmpty,
                        includedSoundSlot: piggy.soundSlot,
                        includedSoundUpdatedAtMs: piggy.soundUpdatedAtMs,
                        attachments: attachments.isEmpty ? nil : attachments, features: features,
                        silent: silentFlag, etiquette: validEtiquette, collabObj: validCollab, callMe: validCallMe,
                        paymentRequest: validPaymentReq, callSignal: validCallSignal)))
            try vault.put("pending", key(id), Data([1]))
            try vault.remove("draft", key(id))
            if let callID = validCallSignal?.callID {
                try vault.remove(
                    Self.callSignalIndexKind,
                    Self.callSignalIndexKey(callID: callID, bucket: "draft", recordKey: key(id)))
                try vault.put(
                    Self.callSignalIndexKind,
                    Self.callSignalIndexKey(callID: callID, bucket: "outgoing", recordKey: key(id)),
                    Data([1]))
            }
            if !silentControl {
                try ConversationHistory.record(vault, kind: "outgoing", id: id, peer: recipient, createdAt: createdAt)
                try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                    vault, peer: recipient, messageID: id, text: text, createdAt: createdAt, outgoing: true,
                    attachments: attachments, features: features)
            }
            return envelope
        }
    }
    func receive(
        _ envelope: ChatEnvelope, now: Int64, senderDevice: UUID? = nil, serverAcceptedAtMs: Int64? = nil,
        transportSilent: Bool = false, isGuestAccount: Bool = false,
        onNew: () -> Void = {},
        commitMetadata: () throws -> Void = {}, validateRoute: () throws -> Void = {},
        decrypt: (Int, Data) throws -> Data
    ) throws -> StoredChat {
        let outcome = try vault.transaction {
            try receiveInTransaction(
                envelope, now: now, senderDevice: senderDevice, serverAcceptedAtMs: serverAcceptedAtMs,
                transportSilent: transportSilent, isGuestAccount: isGuestAccount,
                commitMetadata: commitMetadata, validateRoute: validateRoute, decrypt: decrypt)
        }
        if outcome.inserted { onNew() }
        return outcome.chat
    }

    private static func hasRenderablePayloadContent(_ payload: ChatPayload) -> Bool {
        !payload.text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            || !(payload.attachments ?? []).isEmpty
    }

    private func senderTrustInTransaction(_ sender: UUID) throws -> (messaging: Bool, payment: Bool) {
        let senderKey = key(sender)
        let unblocked = try vault.get("blocked", senderKey) == nil
        let identityReviewed = !(try SignalKeys.hasUnreviewedIdentityChangeInTransaction(vault, peerKey: senderKey))
        let trusted = try MessageRequests.isTrustedInTransaction(vault, peer: sender)
        let messaging = unblocked && identityReviewed && trusted
        let paymentLocked =
            messaging ? try PeerPaymentProfileStore.isIdentityChangeLockedInTransaction(vault, peer: sender) : true
        return (messaging, messaging && !paymentLocked)
    }

    func receiveInTransaction(
        _ envelope: ChatEnvelope, now: Int64, senderDevice: UUID? = nil,
        serverAcceptedAtMs: Int64? = nil, transportSilent: Bool = false, isGuestAccount: Bool = false,
        commitMetadata: () throws -> Void = {}, validateRoute: () throws -> Void = {},
        decrypt: (Int, Data) throws -> Data
    ) throws -> (chat: StoredChat, inserted: Bool) {
        guard envelope.recipient == vault.account, [2, 3, 4].contains(envelope.type),
            (32...65536).contains(envelope.ciphertext.count)
        else { throw Failure.invalidMessage }
        try validateRoute()
        if let bytes = try vault.get("incoming", key(envelope.id)) {
            let saved = try decoder.decode(StoredChat.self, from: bytes)
            guard saved.envelope.fingerprint() == envelope.fingerprint() else { throw Failure.conflict }
            try vault.put("receipt", key(envelope.id), Data([1]))
            return (saved, false)
        }
        guard validTime(envelope.createdAt, now) else { throw Failure.invalidMessage }
        let clear = try decrypt(envelope.type, envelope.ciphertext)
        guard clear.count <= 65536 else { throw Failure.invalidMessage }
        let payload = try decoder.decode(ChatPayload.self, from: clear)
        guard payload.version == 1, payload.id == key(envelope.id), payload.sender == key(envelope.sender),
            payload.recipient == key(vault.account), payload.createdAt == envelope.createdAt,
            Self.hasRenderablePayloadContent(payload), payload.text.utf8.count <= 32768
        else { throw Failure.invalidMessage }
        if let avatar = payload.profile_avatar?.value {
            try updateAvatar(avatar, for: envelope.sender)
        }
        if let lc = payload.learning_context?.value {
            try PeerLearningStore.receiveInTransaction(
                vault, ref: .direct(envelope.sender), peer: envelope.sender, context: lc)
        }
        if let tzHint = payload.timezone_hint?.value {
            try PeerTimezoneStore.receiveInTransaction(vault, peer: envelope.sender, hint: tzHint)
        }
        if let pp = payload.payment_profile?.value {
            try PeerPaymentProfileStore.receiveInTransaction(
                vault, peer: envelope.sender, profile: pp, requireDirectTrust: true, now: now)
        }
        let senderKey = key(envelope.sender)
        let trust = try senderTrustInTransaction(envelope.sender)
        try receiveCustomSoundInTransaction(
            payload: payload, sender: envelope.sender, trust: trust.messaging,
            isGuestAccount: isGuestAccount, now: now)
        if let recast = payload.gentle_recast?.value {
            try GentleRecastStore.receiveInTransaction(
                vault, sender: envelope.sender, payload: recast, trustMessaging: trust.messaging, now: now)
        }
        let rawCollab = payload.collab_obj?.value?.validated()
        let validCollab = trust.messaging ? rawCollab : nil
        if let validCollab {
            try VipiCollabStore.applyIncomingInTransaction(
                vault, ref: .direct(envelope.sender), payload: validCollab, sender: envelope.sender, now: now)
        }
        let rawCallMe = payload.call_me?.value?.validated()
        let validCallMe = trust.messaging ? rawCallMe : nil
        if let validCallMe {
            try CallMeStore.receiveInTransaction(
                vault, peer: envelope.sender, payload: validCallMe, createdAt: envelope.createdAt, now: now)
        }
        let validPaymentReq: PaymentRequestPayload?
        if trust.payment, let candidate = payload.payment_request?.value?.validated(),
            candidate.creditorID == senderKey
        {
            validPaymentReq = candidate
        } else {
            validPaymentReq = nil
        }
        let validCallSignal = payload.call_signal?.value?.validated()
        try storeSealedSenderNameInTransaction(payload.sender_name, senderKey: senderKey)
        try MessageAttachments.validate(payload.attachments ?? [])
        var features = payload.chat_features?.value?.validated(in: payload.text)
        if let reply = features?.reply, ![vault.account, envelope.sender].contains(reply.sender_id) {
            features?.reply = nil
            features = features?.validated(in: payload.text)
        }
        let ignoredReactionEvent =
            payload.text == "Reaction" && payload.chat_features?.rawHadReaction == true && features?.reaction == nil
        let validAcceptedAtMs = serverAcceptedAtMs.flatMap { $0 > 0 ? $0 : nil }
        let resolvedEtiquette = try resolveIncomingEtiquetteInTransaction(
            payload: payload, envelope: envelope, now: now,
            transportSilent: transportSilent, isGuestAccount: isGuestAccount)
        let saved = StoredChat(
            envelope: envelope, text: payload.text, state: "delivered", attachments: payload.attachments,
            features: features, silent: resolvedEtiquette.isSilent ? true : nil,
            etiquette: resolvedEtiquette.etiquette, heldUntilMs: resolvedEtiquette.heldReleaseAtMs,
            collabObj: validCollab, callMe: validCallMe, paymentRequest: validPaymentReq,
            callSignal: validCallSignal, ignoredReactionEvent: ignoredReactionEvent ? true : nil,
            serverAcceptedAtMs: validAcceptedAtMs)
        try persistIncomingDirectRecordInTransaction(
            saved: saved, envelope: envelope, payload: payload, senderDevice: senderDevice,
            rawCollab: rawCollab, rawCallMe: rawCallMe, validCallSignal: validCallSignal,
            ignoredReactionEvent: ignoredReactionEvent, validAcceptedAtMs: validAcceptedAtMs,
            resolvedEtiquette: resolvedEtiquette, now: now)
        try commitMetadata()
        return (saved, true)
    }

    private func persistIncomingDirectRecordInTransaction(
        saved: StoredChat,
        envelope: ChatEnvelope,
        payload: ChatPayload,
        senderDevice: UUID?,
        rawCollab: VipiCollabPayload?,
        rawCallMe: CallMePayload?,
        validCallSignal: CallSignalPayload?,
        ignoredReactionEvent: Bool,
        validAcceptedAtMs: Int64?,
        resolvedEtiquette: ResolvedDirectEtiquette,
        now: Int64
    ) throws {
        try vault.put("incoming", key(envelope.id), encoder.encode(saved))
        if let callID = validCallSignal?.callID {
            try vault.put(
                Self.callSignalIndexKind,
                Self.callSignalIndexKey(callID: callID, bucket: "incoming", recordKey: key(envelope.id)),
                Data([1]))
        }
        let silentControl = Self.isSilentControlMessage(
            features: saved.features, collabObj: rawCollab, callMe: rawCallMe, callSignal: validCallSignal,
            ignoredReactionEvent: ignoredReactionEvent)
        if let reaction = saved.features?.reaction {
            if let senderDevice {
                try applyReaction(reaction, envelope: envelope, peer: envelope.sender, device: senderDevice)
            }
        } else if !silentControl {
            try MessageReactions.resolve(
                vault, id: MessageReactions.key(.direct, envelope.sender, envelope.id, envelope.sender))
            try ConversationHistory.record(
                vault, kind: "incoming", id: envelope.id, peer: envelope.sender, createdAt: envelope.createdAt,
                unread: true, serverAcceptedAtMs: validAcceptedAtMs, silent: resolvedEtiquette.suppressUnread,
                heldReleaseAtMs: resolvedEtiquette.heldReleaseAtMs, nowMs: now,
                isBurstHold: resolvedEtiquette.isBurstHold)
            try ChatMediaDrawerStore.indexDirectMessageInTransaction(
                vault, peer: envelope.sender, messageID: envelope.id, text: payload.text,
                createdAt: envelope.createdAt, outgoing: false,
                attachments: payload.attachments ?? [], features: saved.features)
        }
        try vault.put("receipt", key(envelope.id), Data([1]))
    }
    private func applyReaction(_ reaction: ChatFeatures.Reaction, envelope: ChatEnvelope, peer: UUID, device: UUID)
        throws
    {
        guard [peer, vault.account].contains(reaction.target_sender_id) else { return }
        let kind = reaction.target_sender_id == vault.account ? "outgoing" : "incoming"
        let target = try vault.get(kind, key(reaction.message_id)).map { try decoder.decode(StoredChat.self, from: $0) }
        let known =
            target?.envelope.sender == reaction.target_sender_id && target?.features?.reaction == nil
            && target?.envelope.recipient == (reaction.target_sender_id == vault.account ? peer : vault.account)
        try MessageReactions.apply(
            vault, scope: .direct, conversation: peer, actor: envelope.sender, device: device,
            event: envelope.id, reaction: reaction, targetKnown: known)
    }
    func outgoing(_ id: UUID) throws -> StoredChat? {
        try vault.readTransaction {
            try vault.get("outgoing", key(id)).map { try decoder.decode(StoredChat.self, from: $0) }
        }
    }
    func pendingReceipts() throws -> [UUID] {
        try vault.readTransaction {
            try vault.ids("receipt").map { value in
                guard let id = UUID(uuidString: value) else { throw Failure.invalidMessage }
                return id
            }
        }
    }
    func receiptAccepted(_ id: UUID) throws {
        try vault.transaction {
            let recordKey = key(id)
            try vault.remove("receipt", recordKey)
            if let bytes = try vault.get("incoming", recordKey),
                let saved = try? decoder.decode(StoredChat.self, from: bytes),
                let signalType = saved.callSignal?.type,
                signalType == .ice || signalType == .ringing
            {
                try vault.remove("incoming", recordKey)
                _ = try EtiquetteHoldStore.removeMessageInTransaction(
                    vault,
                    conversationKey: EtiquetteHoldStore.directConversationKey(saved.envelope.sender),
                    messageID: saved.envelope.id)
                if let callID = saved.callSignal?.callID {
                    try vault.remove(
                        Self.callSignalIndexKind,
                        Self.callSignalIndexKey(callID: callID, bucket: "incoming", recordKey: recordKey))
                }
            }
        }
    }
    func pending(now: Int64, limit: Int = 100) throws -> [ChatEnvelope] {
        try vault.transaction {
            guard (1...100).contains(limit) else { throw Failure.invalidMessage }
            var result: [ChatEnvelope] = []
            for id in try vault.ids("pending") {
                guard let bytes = try vault.get("outgoing", id) else { throw Failure.missingMessage }
                var saved = try decoder.decode(StoredChat.self, from: bytes)
                if now >= saved.envelope.createdAt + Self.ttl {
                    saved.state = "expired"
                    try vault.put("outgoing", id, encoder.encode(saved))
                    try vault.remove("pending", id)
                    _ = try EtiquetteHoldStore.removeMessageInTransaction(
                        vault,
                        conversationKey: EtiquetteHoldStore.directConversationKey(saved.envelope.recipient),
                        messageID: saved.envelope.id)
                } else {
                    result.append(saved.envelope)
                }
            }
            result.sort {
                if $0.createdAt != $1.createdAt { return $0.createdAt < $1.createdAt }
                return $0.id.uuidString.lowercased() < $1.id.uuidString.lowercased()
            }
            if result.count > limit {
                return Array(result.prefix(limit))
            }
            return result
        }
    }
    @discardableResult
    func setBlocked(_ blocked: Bool, peer: UUID) throws -> [String] {
        let (cancelledSnoozeIDs, cancelledReminderIDs): ([String], [String]) = try vault.transaction {
            if !blocked {
                let peerKey = key(peer)
                try vault.remove("blocked", peerKey)
                // Clear permanent `skippedBlocked` SKDM skip entries across all groups on unblock.
                let suffix = "/" + peerKey
                for skipKey in try vault.ids("group-sk-skip") where skipKey.hasSuffix(suffix) {
                    try vault.remove("group-sk-skip", skipKey)
                }
                return ([], [])
            }
            try vault.put("blocked", key(peer), Data([1]))
            try PeerLearningStore.wipeBlockedPeerInTransaction(vault, peer: peer)
            try PeerTimezoneStore.wipeDirectInTransaction(vault, peer: peer)
            try LocalRoutineStore.wipeDirectInTransaction(vault, peer: peer)
            try CustomSoundStore.wipeDirectInTransaction(vault, peer: peer)
            _ = try EtiquetteHoldStore.clearConversationInTransaction(
                vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
            try VipiCollabStore.purgeDirectInTransaction(vault, peer: peer)
            let cancelledSnoozes = try CallMeStore.purgeDirectInTransaction(vault, peer: peer)
            let cancelledReminders = try SavedMessageStore.purgeDirectInTransaction(vault, peer: peer)
            try PeerPaymentProfileStore.wipeDirectInTransaction(vault, peer: peer)
            for id in try vault.ids("draft") {
                guard let bytes = try vault.get("draft", id) else { continue }
                var draft = try decoder.decode(DraftChat.self, from: bytes)
                if draft.recipient == peer && draft.state == "queued" {
                    draft.state = "cancelled"
                    try vault.put("draft", id, encoder.encode(draft))
                }
            }
            for id in try vault.ids("pending") {
                guard let bytes = try vault.get("outgoing", id) else { continue }
                var saved = try decoder.decode(StoredChat.self, from: bytes)
                if saved.envelope.recipient == peer {
                    if ["queued", "accepted"].contains(saved.state) {
                        saved.state = "cancelled"
                        try vault.put("outgoing", id, encoder.encode(saved))
                    }
                    try vault.remove("pending", id)
                }
            }
            return (cancelledSnoozes, cancelledReminders)
        }
        #if !VIPI_NOTIFICATION_EXTENSION
        if blocked {
            DeferredAlertScheduler.cancelForDirect(account: vault.account, peer: peer)
        }
        if !cancelledSnoozeIDs.isEmpty {
            CallMeSnoozeScheduler.cancel(identifiers: cancelledSnoozeIDs)
        }
        if !cancelledReminderIDs.isEmpty {
            MessageReminderScheduler.cancel(identifiers: cancelledReminderIDs)
        }
        #endif
        return cancelledSnoozeIDs
    }
    func applyStatus(_ id: UUID, state: String, serverAcceptedAtMs: Int64? = nil) throws {
        try vault.transaction {
            try applyStatusInTransaction(id, state: state, serverAcceptedAtMs: serverAcceptedAtMs)
        }
    }

    func applyStatusInTransaction(
        _ id: UUID, state: String, expectedRecipient: UUID? = nil, serverAcceptedAtMs: Int64? = nil
    ) throws {
        guard ["accepted", "delivered", "failed", "expired"].contains(state) else { throw Failure.invalidMessage }
        guard let bytes = try vault.get("outgoing", key(id)) else {
            try vault.remove("pending", key(id))
            return
        }
        var saved = try decoder.decode(StoredChat.self, from: bytes)
        if let expectedRecipient, saved.envelope.recipient != expectedRecipient {
            return
        }
        if saved.state == "read" || saved.state == "delivered"
            || (state != "delivered" && ["failed", "expired", "cancelled"].contains(saved.state))
        {
            return
        }
        #if !VIPI_NOTIFICATION_EXTENSION
        if saved.features?.reaction == nil, !["accepted", "delivered", "read"].contains(saved.state),
            ["accepted", "delivered"].contains(state)
        {
            try? recordSuccessfulChatSend(vault, key: "outgoing/" + key(id), authoredAt: saved.envelope.createdAt)
        }
        #endif
        if ["accepted", "delivered"].contains(state), let target = try vault.get("outgoing-route", key(id)) {
            let deviceKey = String(decoding: target, as: UTF8.self)
            let peer = saved.envelope.recipient
            if let revision = saved.includedAvatarRevision {
                let receipt = key(peer) + "/" + deviceKey
                let previous =
                    try vault.get("sent-avatar", receipt).flatMap { Int64(String(decoding: $0, as: UTF8.self)) } ?? 0
                if revision > previous { try vault.put("sent-avatar", receipt, Data(String(revision).utf8)) }
            }
            if let rev = saved.includedLearningContextRevision, let fp = saved.includedLearningContextFingerprint {
                try PeerLearningStore.markSentReceiptInTransaction(
                    vault, ref: .direct(peer), peer: peer, peerDeviceKey: deviceKey, revision: rev, fingerprint: fp)
            }
            if let rev = saved.includedTimezoneHintRevision, let fp = saved.includedTimezoneHintFingerprint {
                try PeerTimezoneStore.markSentReceiptInTransaction(
                    vault, peer: peer, peerDeviceKey: deviceKey, revision: rev, fingerprint: fp)
            }
            if let rev = saved.includedRoutineHintRevision, let fp = saved.includedRoutineHintFingerprint {
                try LocalRoutineStore.markSentReceiptInTransaction(
                    vault, peer: peer, peerDeviceKey: deviceKey, revision: rev, fingerprint: fp)
            }
            if let rev = saved.includedPaymentProfileRevision, let fp = saved.includedPaymentProfileFingerprint {
                try PeerPaymentProfileStore.markSentReceiptInTransaction(
                    vault, peer: peer, peerDeviceKey: deviceKey, revision: rev, fingerprint: fp,
                    wasNonEmpty: saved.includedPaymentProfileNonEmpty == true)
            }
            if let soundSlot = saved.includedSoundSlot, let soundTs = saved.includedSoundUpdatedAtMs {
                try CustomSoundStore.markDirectSoundSentReceiptInTransaction(
                    vault, peer: peer, slot: soundSlot, peerDeviceKey: deviceKey, updatedAtMs: soundTs)
            }
        }
        if ["accepted", "delivered"].contains(state) {
            if let reaction = saved.features?.reaction {
                if let data = try vault.get("local", "registered-device"),
                    let device = UUID(uuidString: String(decoding: data, as: UTF8.self))
                {
                    try applyReaction(
                        reaction, envelope: saved.envelope, peer: saved.envelope.recipient, device: device)
                }
            } else {
                try MessageReactions.resolve(
                    vault, id: MessageReactions.key(.direct, saved.envelope.recipient, id, vault.account))
            }
        }
        if saved.features?.reaction == nil, state == "delivered" {
            try ConversationStreak.observe(
                vault, scope: .direct, id: saved.envelope.recipient, sender: vault.account,
                at: saved.envelope.createdAt)
        }
        let hadAccepted = saved.serverAcceptedAtMs != nil
        saved.state = state
        saved.serverAcceptedAtMs = Self.nextServerAcceptedAtMs(
            existing: saved.serverAcceptedAtMs, incoming: serverAcceptedAtMs, state: state)
        try vault.put("outgoing", key(id), encoder.encode(saved))
        try refreshDisplayAfterAcceptIfNeeded(saved, id: id, hadAccepted: hadAccepted)
        // Sealed-sender (cipher_type == 4) rows are deleted on the server upon recipient receipt,
        // so once accepted they must leave the retry queue and advance via sealed receipts only.
        if state != "accepted" || saved.envelope.type == 4 { try vault.remove("pending", key(id)) }
    }

    private static func nextServerAcceptedAtMs(
        existing: Int64?, incoming: Int64?, state: String
    ) -> Int64? {
        if let existing { return existing }
        guard let incoming, incoming > 0, ["accepted", "delivered", "read"].contains(state) else { return nil }
        return incoming
    }

    private func refreshDisplayAfterAcceptIfNeeded(
        _ saved: StoredChat, id: UUID, hadAccepted: Bool
    ) throws {
        guard !hadAccepted, let effectiveAccepted = saved.serverAcceptedAtMs,
            !Self.isSilentControlMessage(
                features: saved.features, collabObj: saved.collabObj, callMe: saved.callMe,
                callSignal: saved.callSignal, ignoredReactionEvent: saved.ignoredReactionEvent == true)
        else { return }
        try ConversationHistory.refreshDisplayLatest(
            vault, peer: saved.envelope.recipient, id: id,
            createdAt: saved.envelope.createdAt, serverAcceptedAtMs: effectiveAccepted)
    }

    func markOutgoingReadInTransaction(_ ids: [UUID], from peer: UUID) throws -> Bool {
        var changed = false
        for id in ids {
            let recordKey = key(id)
            guard let bytes = try vault.get("outgoing", recordKey) else { continue }
            var saved = try decoder.decode(StoredChat.self, from: bytes)
            guard saved.features?.reaction == nil, saved.envelope.recipient == peer,
                ["delivered", "accepted"].contains(saved.state)
            else { continue }
            try ConversationStreak.observe(
                vault, scope: .direct, id: peer, sender: vault.account, at: saved.envelope.createdAt)
            saved.state = "read"
            try vault.put("outgoing", recordKey, encoder.encode(saved))
            try vault.remove("pending", recordKey)
            changed = true
        }
        return changed
    }

    func queueSealedDeliveryReceiptInTransaction(id: UUID, peer: UUID) throws {
        try vault.put("sealed-delivery-receipt", key(id), Data(key(peer).utf8))
    }

    func pendingSealedDeliveryReceipts() throws -> [UUID: [UUID]] {
        try vault.readTransaction {
            var grouped: [UUID: [UUID]] = [:]
            for recordKey in try vault.ids("sealed-delivery-receipt") {
                guard let id = UUID(uuidString: recordKey),
                    let data = try vault.get("sealed-delivery-receipt", recordKey),
                    let peer = UUID(uuidString: String(decoding: data, as: UTF8.self))
                else { continue }
                grouped[peer, default: []].append(id)
            }
            return grouped
        }
    }

    func removeSealedDeliveryReceipts(_ ids: [UUID]) throws {
        try vault.transaction {
            for id in ids { try vault.remove("sealed-delivery-receipt", key(id)) }
        }
    }

    @discardableResult
    func deleteConversation(peer: UUID, removeContact: Bool = true) throws -> MessageRequests.DeletedConversation {
        try MessageRequests.deleteConversation(vault, peer: peer, removeContact: removeContact)
    }
}
