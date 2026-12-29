import CryptoKit
import Foundation
import LibSignalClient
import VipiCore

/// Ownership: End-to-end Signal Protocol session engine orchestrating direct
/// message encryption, decryption, sealed-sender receipts, and opaque sealed payloads.
/// Threading: Single-vault synchronous protocol transitions enclosed in `MessageVault`
/// transactions so ratchet advancement and journal state never diverge on crash.
/// Security: Enforces pinned `VipiTrustRoot` sender certificates, validates device
/// identity bindings, and rejects tampered or cross-account envelopes.
struct RoutedMessage {
    let envelope: ChatEnvelope
    let senderDevice: UUID
    let recipientDevice: UUID
    var attachmentIDs: [String] = []
    var requiresChatFeatures = false
    var silent = false
    var urgency: String? = nil
    var wakeBucketAtMs: Int64? = nil
    var deliveryMode: WireDeliveryMode? = nil
    var burstHoldSeconds: Int? = nil
    /// Exact integer-millisecond UTC ISO-8601 formatter (`YYYY-MM-DDTHH:MM:SS.mmmZ`).
    /// Eliminates `Double(ms) / 1000` IEEE-754 rounding drift across all `000...999` ms values.
    static func formatISO8601UTC(epochMs: Int64) -> String {
        func pad(_ value: Int64, width: Int) -> String {
            let digits = String(value)
            if digits.count >= width { return digits }
            return String(repeating: "0", count: width - digits.count) + digits
        }
        let q = epochMs / 1_000
        let r = epochMs % 1_000
        let wholeSeconds: Int64 = r < 0 ? q - 1 : q
        let millis: Int64 = r < 0 ? r + 1_000 : r
        let daySeconds: Int64 = 86_400
        var days = wholeSeconds / daySeconds
        var secOfDay = wholeSeconds % daySeconds
        if secOfDay < 0 {
            days -= 1
            secOfDay += daySeconds
        }
        // Howard Hinnant's exact civil_from_days algorithm (proleptic Gregorian, UTC).
        let z = days + 719_468
        let era = (z >= 0 ? z : z - 146_096) / 146_097
        let doe = z - era * 146_097
        let yoe = (doe - doe / 1_460 + doe / 36_524 - doe / 146_096) / 365
        let y = yoe + era * 400
        let doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        let mp = (5 * doy + 2) / 153
        let day = doy - (153 * mp + 2) / 5 + 1
        let month = mp < 10 ? mp + 3 : mp - 9
        let year = y + (month <= 2 ? 1 : 0)
        let hour = secOfDay / 3_600
        let minute = (secOfDay % 3_600) / 60
        let second = secOfDay % 60
        return "\(pad(year, width: 4))-\(pad(month, width: 2))-\(pad(day, width: 2))T"
            + "\(pad(hour, width: 2)):\(pad(minute, width: 2)):\(pad(second, width: 2)).\(pad(millis, width: 3))Z"
    }

    func sendData() throws -> Data {
        var body: [String: Any] = [
            "id": envelope.id.uuidString.lowercased(), "recipient_id": envelope.recipient.uuidString.lowercased(),
            "recipient_device_id": recipientDevice.uuidString.lowercased(),
            "created_at": Self.formatISO8601UTC(epochMs: envelope.createdAt),
            "cipher_type": envelope.type, "ciphertext": envelope.ciphertext.base64EncodedString()
        ]
        if requiresChatFeatures { body["required_chat_features_version"] = 1 }
        if !attachmentIDs.isEmpty { body["attachment_ids"] = attachmentIDs }
        if silent { body["silent"] = true }
        if let urgency, !urgency.isEmpty { body["urgency"] = urgency }
        if let deliveryMode { body["delivery_mode"] = deliveryMode.rawValue }
        if let wakeBucketAtMs { body["wake_bucket_at"] = Self.formatISO8601UTC(epochMs: wakeBucketAtMs) }
        if let burstHoldSeconds { body["burst_hold_seconds"] = burstHoldSeconds }
        return try JSONSerialization.data(withJSONObject: body)
    }
    struct Received: Decodable {
        let id: UUID
        let sender_id: UUID?
        let sender_device_id: UUID?
        let recipient_device_id: UUID
        let created_at: String
        let cipher_type: Int
        let ciphertext: Data
        let group_id: UUID?
        let group_epoch: Int?
        let group_message_id: UUID?
        let group_kind: String?
        var accepted_at_ms: Int64? = nil
        var silent: Bool? = nil
        var isTransportSilent: Bool { silent == true }
        var hasGroupContext: Bool {
            group_id != nil || group_epoch != nil || group_message_id != nil || group_kind != nil
        }
        func parseCreatedAt() throws -> Int64 {
            let parser = ISO8601DateFormatter()
            parser.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
            var date = parser.date(from: created_at)
            if date == nil {
                parser.formatOptions = [.withInternetDateTime]
                date = parser.date(from: created_at)
            }
            guard let date, date.timeIntervalSince1970 >= 0, date.timeIntervalSince1970 < 10_000_000_000 else {
                throw MessageJournal.Failure.invalidMessage
            }
            return Int64((date.timeIntervalSince1970 * 1000).rounded())
        }
        func routed(account: UUID) throws -> RoutedMessage {
            guard !hasGroupContext, let sender_id, let sender_device_id else {
                throw MessageJournal.Failure.invalidMessage
            }
            return RoutedMessage(
                envelope: ChatEnvelope(
                    id: id, sender: sender_id, recipient: account,
                    createdAt: try parseCreatedAt(), type: cipher_type,
                    ciphertext: ciphertext),
                senderDevice: sender_device_id,
                recipientDevice: recipient_device_id,
                silent: isTransportSilent)
        }
    }
}

struct OwnDeviceReplacement: Identifiable {
    var id: UUID { device.id }
    let previousDevice: UUID
    let previousIdentity: Data
    let device: DeviceCredential
    let identity: Data
    let registration: UInt32
}

final class MessagingCore {
    static let pendingCertMaxAgeMs: Int64 = 73 * 3_600_000
    static let groupInviteCertMaxAgeMs: Int64 = 8 * 86_400_000
    static let certMaxFutureSkewMs: Int64 = 5 * 60_000

    static func resolveCertValidationTimeMs(
        now: Int64, stampedAtMs: Int64?, maxAgeMs: Int64
    ) -> Int64 {
        guard let stampedAtMs else { return now }
        let minValid = now >= maxAgeMs ? now - maxAgeMs : 0
        let maxValid = now <= Int64.max - certMaxFutureSkewMs ? now + certMaxFutureSkewMs : Int64.max
        return (minValid...maxValid).contains(stampedAtMs) ? stampedAtMs : now
    }

    struct ReceivedOutcome {
        let sender: UUID
        let chat: StoredChat?
        let isReceipt: Bool
        let droppedBlocked: Bool

        init(sender: UUID, chat: StoredChat?, isReceipt: Bool, droppedBlocked: Bool = false) {
            self.sender = sender
            self.chat = chat
            self.isReceipt = isReceipt
            self.droppedBlocked = droppedBlocked
        }
    }
    private struct SealedHeader: Decodable {
        let kind: String?
        let sender_device_id: String?
    }
    private struct HandledSealedMarker: Codable {
        let hash: Data
        let sender: UUID
    }

    private let vault: MessageVault
    let store: DurableSignalStore
    let keys: SignalKeys
    let journal: MessageJournal
    let device: DeviceCredential
    private let local: ProtocolAddress
    private let trustRoots: [PublicKey]
    private let context = NullContext()
    private let decoder = JSONDecoder(), encoder = JSONEncoder()
    init(
        vault: MessageVault, trustRoots: [PublicKey] = VipiTrustRoot.defaultTrustRoots,
        monoClockMs: @escaping () -> Int64 = SignalKeys.defaultMonoClockMs
    ) throws {
        self.vault = vault
        self.trustRoots = trustRoots
        store = try DurableSignalStore(vault: vault)
        keys = SignalKeys(store: store, monoClockMs: monoClockMs)
        journal = MessageJournal(vault: vault)
        device = try DeviceCredential.load(vault: vault)
        local = try ProtocolAddress(name: vault.account.uuidString.lowercased(), deviceId: 1)
    }
    func replacementCandidate() throws -> OwnDeviceReplacement {
        let prior = try vault.transaction { try store.identityKeyPair(context: context).serialize() }
        return OwnDeviceReplacement(
            previousDevice: device.id, previousIdentity: prior,
            device: try DeviceCredential.generate(), identity: IdentityKeyPair.generate().serialize(),
            registration: UInt32.random(in: 1...16380))
    }
    func confirmDeviceReplacement(_ candidate: OwnDeviceReplacement) throws {
        try vault.transaction {
            guard candidate.previousDevice == device.id, candidate.device.id != device.id,
                candidate.identity != candidate.previousIdentity,
                try store.identityKeyPair(context: context).serialize() == candidate.previousIdentity,
                (1...16380).contains(candidate.registration)
            else { throw DurableSignalStore.Failure.identityChanged }
            _ = try IdentityKeyPair(bytes: candidate.identity)
            let encoder = JSONEncoder(), decoder = JSONDecoder()
            for id in try vault.ids("pending") {
                if let bytes = try vault.get("outgoing", id) {
                    var saved = try decoder.decode(StoredChat.self, from: bytes)
                    if ["queued", "accepted"].contains(saved.state) {
                        saved.state = "failed"
                        try vault.put("outgoing", id, encoder.encode(saved))
                    }
                }
                try vault.remove("pending", id)
            }
            for id in try vault.ids("draft") {
                guard let bytes = try vault.get("draft", id) else { continue }
                var draft = try decoder.decode(DraftChat.self, from: bytes)
                if draft.state == "queued" {
                    draft.state = "cancelled"
                    try vault.put("draft", id, encoder.encode(draft))
                }
            }
            // Preserve peer identities/routes, global claim replay receipts and
            // history. Only local protocol state belongs to the replaced device.
            for kind in [
                "session", "prekey", "signed-prekey", "kyber-prekey", "kyber-last-resort", "kyber-used", "sender-key",
                "group-sk-meta", "group-sk-count", "group-sk-skip", "group-sk-quarantine",
                "group-sk-control-quarantine", "group-sk-peer-gen", "group-skdm-envelope",
                "group-broadcast-cursor", "group-broadcast-pending", "group-failed-control",
                "key-directory", "pending-claim", "pending-review-claim", "identity-verification", "receipt",
                "sealed-receipt-cache", EtiquetteHoldStore.heldKind, EtiquetteHoldStore.metaKind
            ] {
                for id in try vault.ids(kind) { try vault.remove(kind, id) }
            }
            try CustomSoundStore.wipeEphemeralForDeviceReplacementInTransaction(vault)
            try vault.put("local", "identity", candidate.identity)
            try vault.put("local", "registration", Data(String(candidate.registration).utf8))
            try vault.put("local", "service-device", encoder.encode(candidate.device))
            try vault.remove("local", "registered-device")
            try vault.put("local", "replacement-consent", Data(candidate.device.id.uuidString.lowercased().utf8))
        }
    }
    func hasSession(peer: UUID) throws -> Bool {
        try vault.transaction {
            try store.loadSession(
                for: ProtocolAddress(name: peer.uuidString.lowercased(), deviceId: 1), context: context) != nil
        }
    }
    func securityNumber(peer: UUID) throws -> SecurityNumber? {
        try vault.transaction { try securityNumberInTransaction(peer: peer) }
    }
    private func securityNumberInTransaction(peer: UUID) throws -> SecurityNumber? {
        guard peer != vault.account,
            let remote = try store.identity(
                for: ProtocolAddress(name: peer.uuidString.lowercased(), deviceId: 1), context: context)
        else { return nil }
        return try SecurityNumber.make(
            local: vault.account, localKey: store.identityKeyPair(context: context).identityKey,
            peer: peer, peerKey: remote, receipt: vault.get("identity-verification", peer.uuidString.lowercased()))
    }
    func setIdentityVerified(_ verified: Bool, peer: UUID, compared: SecurityNumber) throws {
        try vault.transaction {
            guard let current = try securityNumberInTransaction(peer: peer), current.binding == compared.binding,
                current.digits == compared.digits
            else { throw DurableSignalStore.Failure.identityChanged }
            if verified {
                let peerKey = peer.uuidString.lowercased()
                try vault.put("identity-verification", peerKey, current.binding)
                try vault.remove("identity-change", peerKey)
            } else {
                try vault.remove("identity-verification", peer.uuidString.lowercased())
            }
        }
    }
    private static func directWirePlan(
        for saved: StoredChat, explicitSilent: Bool, urgency: String?
    ) -> DirectDeliveryWirePlan {
        let isControl =
            saved.features?.reaction != nil || saved.collabObj?.op == .patch
            || saved.callMe != nil || (saved.callSignal != nil && saved.callSignal?.type != .offer)
        return DirectEtiquetteWirePlanner.planDirect(
            etiquette: saved.etiquette,
            createdAtMs: saved.envelope.createdAt,
            resolvedDeliverAtMs: saved.etiquette?.deliverAlertAtMs,
            transportSilent: saved.silent == true || explicitSilent,
            isNonTimelineControl: isControl,
            urgency: urgency
        )
    }

    func queue(
        id: UUID, peer: UUID, text: String, createdAt: Int64, now: Int64, certNow: Int64? = nil,
        attachments: [AttachmentManifest] = [],
        features: ChatFeatures? = nil, senderName: String? = nil, silent: Bool = false,
        etiquette: EtiquettePayload? = nil, isGuestAccount: Bool = false,
        collabObj: VipiCollabPayload? = nil, callMe: CallMePayload? = nil,
        paymentRequest: PaymentRequestPayload? = nil, callSignal: CallSignalPayload? = nil,
        urgency: String? = nil
    ) throws -> RoutedMessage {
        let effectiveCertNow = certNow ?? now
        let envelope = try journal.queue(
            id: id, recipient: peer, text: text, createdAt: createdAt, now: now, attachments: attachments,
            features: features, senderDevice: device.id, senderName: senderName, silent: silent,
            etiquette: etiquette, isGuestAccount: isGuestAccount,
            collabObj: collabObj, callMe: callMe, paymentRequest: paymentRequest, callSignal: callSignal
        ) { clear in
            guard let target = try vault.get("peer-device", peer.uuidString.lowercased()) else {
                throw SignalKeys.Failure.invalidBundle
            }
            let address = try ProtocolAddress(name: peer.uuidString.lowercased(), deviceId: 1)
            let encrypted = try signalEncrypt(
                message: clear, for: address,
                localAddress: local, sessionStore: store, identityStore: store, context: context)
            try vault.put("outgoing-route", id.uuidString.lowercased(), target)
            let recipientIsGuest = try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer)
            if !recipientIsGuest,
                let cert = try keys.cachedSenderCertificateInTransaction(now: effectiveCertNow)
            {
                let isSilent = MessageJournal.isSilentControlMessage(
                    features: features, collabObj: collabObj, callMe: callMe, callSignal: callSignal)
                let hint: UnidentifiedSenderMessageContent.ContentHint = isSilent ? .implicit : .default
                let content = try UnidentifiedSenderMessageContent(
                    encrypted, from: cert, contentHint: hint, groupId: Data())
                let sealed = try sealedSenderEncrypt(content, for: address, identityStore: store, context: context)
                return (4, sealed)
            }
            return (Int(encrypted.messageType.rawValue), encrypted.serialize())
        }
        let (target, recipientIsGuest): (UUID, Bool) = try vault.transaction {
            guard let data = try vault.get("outgoing-route", id.uuidString.lowercased()),
                let uuid = UUID(uuidString: String(decoding: data, as: UTF8.self))
            else { throw MessageJournal.Failure.invalidMessage }
            let isGuest = try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer)
            return (uuid, isGuest)
        }
        guard let saved = try journal.outgoing(id) else { throw MessageJournal.Failure.missingMessage }
        let resolvedUrgency = recipientIsGuest ? nil : (urgency ?? saved.callSignal?.transportUrgency)
        let wirePlan = Self.directWirePlan(for: saved, explicitSilent: silent, urgency: resolvedUrgency)
        return RoutedMessage(
            envelope: envelope, senderDevice: device.id, recipientDevice: target,
            attachmentIDs: (saved.attachments ?? []).flatMap(\.blobIDs),
            requiresChatFeatures: !recipientIsGuest && saved.features?.reaction != nil,
            silent: wirePlan.silent,
            urgency: resolvedUrgency,
            wakeBucketAtMs: wirePlan.wakeBucketAtMs,
            deliveryMode: wirePlan.deliveryMode,
            burstHoldSeconds: wirePlan.burstHoldSeconds)
    }

    enum RoutedOutgoingLookup {
        case ready(RoutedMessage)
        case missingRoute
        case notDeliverable
    }

    /// Reads an already-encrypted outgoing envelope and its route in a single read-only
    /// `BEGIN DEFERRED` transaction without re-running `saveDraft` or taking `BEGIN IMMEDIATE`.
    /// Never returns terminal (`delivered`, `failed`, `expired`, `read`, `cancelled`) rows.
    func routedOutgoingLookup(id: UUID, urgency: String? = nil) throws -> RoutedOutgoingLookup {
        try vault.readTransaction {
            let recordKey = id.uuidString.lowercased()
            guard let bytes = try vault.get("outgoing", recordKey) else { return .notDeliverable }
            let saved = try decoder.decode(StoredChat.self, from: bytes)
            guard ["queued", "accepted"].contains(saved.state) else { return .notDeliverable }
            guard let routeData = try vault.get("outgoing-route", recordKey),
                let target = UUID(uuidString: String(decoding: routeData, as: UTF8.self))
            else { return .missingRoute }
            let recipientIsGuest = try LocalRoutineStore.isGuestPeerInTransaction(
                vault, peer: saved.envelope.recipient)
            let resolvedUrgency = recipientIsGuest ? nil : (urgency ?? saved.callSignal?.transportUrgency)
            let wirePlan = Self.directWirePlan(for: saved, explicitSilent: false, urgency: resolvedUrgency)
            return .ready(
                RoutedMessage(
                    envelope: saved.envelope, senderDevice: device.id, recipientDevice: target,
                    attachmentIDs: (saved.attachments ?? []).flatMap(\.blobIDs),
                    requiresChatFeatures: !recipientIsGuest && saved.features?.reaction != nil,
                    silent: wirePlan.silent,
                    urgency: resolvedUrgency,
                    wakeBucketAtMs: wirePlan.wakeBucketAtMs,
                    deliveryMode: wirePlan.deliveryMode,
                    burstHoldSeconds: wirePlan.burstHoldSeconds))
        }
    }

    func routedOutgoing(id: UUID, urgency: String? = nil) throws -> RoutedMessage? {
        if case .ready(let routed) = try routedOutgoingLookup(id: id, urgency: urgency) {
            return routed
        }
        return nil
    }

    func canSendSealedReceipt(to peer: UUID, now: Int64, certNow: Int64? = nil) throws -> Bool {
        let effectiveCertNow = certNow ?? now
        return try vault.readTransaction {
            let peerKey = peer.uuidString.lowercased()
            let address = try ProtocolAddress(name: peerKey, deviceId: 1)
            guard !(try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer)),
                try keys.cachedSenderCertificateInTransaction(now: effectiveCertNow) != nil,
                let targetData = try vault.get("peer-device", peerKey),
                UUID(uuidString: String(decoding: targetData, as: UTF8.self)) != nil,
                try store.loadSession(for: address, context: context) != nil
            else { return false }
            return true
        }
    }

    static let sealedReceiptCacheKind = "sealed-receipt-cache"

    struct CachedSealedReceipt: Codable, Equatable, Sendable {
        let kind: String
        let peer: UUID
        let recipientDevice: UUID
        let messageIDs: [UUID]
        let envelopeID: UUID
        let body: Data
        let certExpiresMs: Int64?
    }

    private func sealedReceiptCacheKey(kind: String, peerKey: String) -> String {
        "\(kind)/\(peerKey)"
    }

    private func sealReceiptInTransaction(
        ids: [UUID], kind: String, peer: UUID, peerKey: String, now: Int64, certNow: Int64
    ) throws -> (routed: RoutedMessage, targetDevice: UUID, certExpiresMs: Int64)? {
        let address = try ProtocolAddress(name: peerKey, deviceId: 1)
        guard !(try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer)),
            let cachedCert = try keys.cachedSenderCertificateWithExpiryInTransaction(now: certNow),
            let targetData = try vault.get("peer-device", peerKey),
            let targetDevice = UUID(uuidString: String(decoding: targetData, as: UTF8.self)),
            try store.loadSession(for: address, context: context) != nil
        else { return nil }
        let sortedIDs = Array(Set(ids)).sorted { $0.uuidString.lowercased() < $1.uuidString.lowercased() }
        let sortedStrings = sortedIDs.map { $0.uuidString.lowercased() }
        let envelopeID = UUID()
        let payload = SealedReceiptPayload(
            version: 1, kind: "receipt", sender: vault.account.uuidString.lowercased(),
            recipient: peerKey, sender_device_id: device.id.uuidString.lowercased(),
            receipt_type: kind, message_ids: sortedStrings, createdAt: now,
            target_id: sortedStrings.first)
        let encrypted = try signalEncrypt(
            message: try encoder.encode(payload), for: address, localAddress: local, sessionStore: store,
            identityStore: store, context: context)
        let content = try UnidentifiedSenderMessageContent(
            encrypted, from: cachedCert.certificate, contentHint: .implicit, groupId: Data())
        let sealed = try sealedSenderEncrypt(content, for: address, identityStore: store, context: context)
        let routed = RoutedMessage(
            envelope: ChatEnvelope(
                id: envelopeID, sender: vault.account, recipient: peer, createdAt: now, type: 4,
                ciphertext: sealed),
            senderDevice: device.id, recipientDevice: targetDevice, silent: true)
        return (routed, targetDevice, cachedCert.expiresMs)
    }

    func queueSealedReceipt(
        ids: [UUID], kind: String, peer: UUID, now: Int64, certNow: Int64? = nil
    ) throws -> RoutedMessage? {
        guard !ids.isEmpty, ["delivery", "read"].contains(kind) else { return nil }
        let effectiveCertNow = certNow ?? now
        return try vault.transaction {
            let peerKey = peer.uuidString.lowercased()
            return try sealReceiptInTransaction(
                ids: ids, kind: kind, peer: peer, peerKey: peerKey, now: now, certNow: effectiveCertNow)?.routed
        }
    }

    /// Loads previously encrypted receipt bytes for `(kind, peer)` across transient retries so
    /// `signalEncrypt` never advances the Double Ratchet sending chain repeatedly on `5xx`/offline.
    /// Commits newly encrypted envelope bytes atomically with the ratchet advance.
    func cachedOrQueueSealedReceipt(
        ids: [UUID], kind: String, peer: UUID, now: Int64, certNow: Int64? = nil
    ) throws -> CachedSealedReceipt? {
        guard !ids.isEmpty, ["delivery", "read"].contains(kind) else { return nil }
        let effectiveCertNow = certNow ?? now
        let peerKey = peer.uuidString.lowercased()
        let cacheKey = sealedReceiptCacheKey(kind: kind, peerKey: peerKey)
        let pendingSet = Set(ids)
        return try vault.transaction {
            if try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer) {
                try vault.remove(Self.sealedReceiptCacheKind, cacheKey)
                return nil
            }
            guard let targetData = try vault.get("peer-device", peerKey),
                let currentDevice = UUID(uuidString: String(decoding: targetData, as: UTF8.self))
            else { return nil }
            if let existingBytes = try vault.get(Self.sealedReceiptCacheKind, cacheKey),
                let cached = try? decoder.decode(CachedSealedReceipt.self, from: existingBytes)
            {
                let certExpiresMs = cached.certExpiresMs ?? 0
                if cached.kind == kind, cached.peer == peer, cached.recipientDevice == currentDevice,
                    now < certExpiresMs,
                    !cached.messageIDs.isEmpty, Set(cached.messageIDs).isSubset(of: pendingSet)
                {
                    return cached
                }
                try vault.remove(Self.sealedReceiptCacheKind, cacheKey)
            }
            guard
                let sealed = try sealReceiptInTransaction(
                    ids: ids, kind: kind, peer: peer, peerKey: peerKey, now: now, certNow: effectiveCertNow)
            else { return nil }
            let sortedIDs = Array(pendingSet).sorted { $0.uuidString.lowercased() < $1.uuidString.lowercased() }
            let cached = CachedSealedReceipt(
                kind: kind,
                peer: peer,
                recipientDevice: sealed.targetDevice,
                messageIDs: sortedIDs,
                envelopeID: sealed.routed.envelope.id,
                body: try sealed.routed.sendData(),
                certExpiresMs: sealed.certExpiresMs)
            try vault.put(Self.sealedReceiptCacheKind, cacheKey, try encoder.encode(cached))
            return cached
        }
    }

    func completeSealedReceipt(kind: String, peer: UUID, envelopeID: UUID, ids: [UUID]) throws {
        let peerKey = peer.uuidString.lowercased()
        let cacheKey = sealedReceiptCacheKey(kind: kind, peerKey: peerKey)
        try vault.transaction {
            if let existingBytes = try vault.get(Self.sealedReceiptCacheKind, cacheKey),
                let cached = try? decoder.decode(CachedSealedReceipt.self, from: existingBytes),
                cached.envelopeID == envelopeID
            {
                try vault.remove(Self.sealedReceiptCacheKind, cacheKey)
            }
            if kind == "delivery" {
                for id in ids { try vault.remove("sealed-delivery-receipt", id.uuidString.lowercased()) }
            }
        }
    }

    static func removeCachedSealedReceiptsInTransaction(_ vault: MessageVault, peerKey: String) throws {
        try vault.remove(sealedReceiptCacheKind, "delivery/" + peerKey)
        try vault.remove(sealedReceiptCacheKind, "read/" + peerKey)
    }

    func clearSealedReceiptsAndCache(for peer: UUID, deliveryIDs: [UUID]) throws {
        let peerKey = peer.uuidString.lowercased()
        try vault.transaction {
            try Self.removeCachedSealedReceiptsInTransaction(vault, peerKey: peerKey)
            for id in deliveryIDs { try vault.remove("sealed-delivery-receipt", id.uuidString.lowercased()) }
        }
    }

    func encryptOpaqueSealed(
        _ plaintext: Data, for peer: UUID, now: Int64, certNow: Int64? = nil
    ) throws -> Data? {
        let effectiveCertNow = certNow ?? now
        return try vault.transaction {
            guard !(try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: peer)),
                let cert = try keys.cachedSenderCertificateInTransaction(now: effectiveCertNow)
            else { return nil }
            let peerKey = peer.uuidString.lowercased()
            let address = try ProtocolAddress(name: peerKey, deviceId: 1)
            let encrypted = try signalEncrypt(
                message: plaintext, for: address, localAddress: local, sessionStore: store,
                identityStore: store, context: context)
            let content = try UnidentifiedSenderMessageContent(
                encrypted, from: cert, contentHint: .resendable, groupId: Data())
            return try sealedSenderEncrypt(content, for: address, identityStore: store, context: context)
        }
    }

    private func parseValidatedSealedEnvelope(_ ciphertext: Data, now: Int64) throws -> (
        usmc: UnidentifiedSenderMessageContent, senderUUID: UUID, certIdentityData: Data
    ) {
        let usmc = try UnidentifiedSenderMessageContent(
            message: ciphertext, identityStore: store, context: context)
        let cert = usmc.senderCertificate
        guard cert.validate(trustRoots: trustRoots, time: UInt64(max(0, now))),
            let senderUUID = UUID(uuidString: cert.senderUuid), senderUUID != vault.account,
            cert.deviceId == 1
        else { throw MessageJournal.Failure.invalidMessage }
        let peerKey = senderUUID.uuidString.lowercased()
        let certIdentityData = cert.publicKey.serialize()
        if let pinnedIdentity = try vault.get("identity", peerKey + "/1"), pinnedIdentity != certIdentityData {
            throw DurableSignalStore.Failure.identityChanged
        }
        return (usmc, senderUUID, certIdentityData)
    }

    private func decryptSealedContentInTransaction(
        _ usmc: UnidentifiedSenderMessageContent, peerKey: String, certIdentityData: Data
    ) throws -> Data {
        let address = try ProtocolAddress(name: peerKey, deviceId: 1)
        let clear: Data
        if usmc.messageType == .preKey {
            clear = try signalDecryptPreKey(
                message: PreKeySignalMessage(bytes: usmc.contents), from: address, localAddress: local,
                sessionStore: store, identityStore: store, preKeyStore: store, signedPreKeyStore: store,
                kyberPreKeyStore: store, context: context)
        } else if usmc.messageType == .whisper {
            clear = try signalDecrypt(
                message: SignalMessage(bytes: usmc.contents), from: address, to: local,
                sessionStore: store, identityStore: store, context: context)
        } else {
            throw MessageJournal.Failure.invalidMessage
        }
        guard try vault.get("identity", peerKey + "/1") == certIdentityData else {
            throw DurableSignalStore.Failure.identityChanged
        }
        guard clear.count <= 65536 else { throw MessageJournal.Failure.invalidMessage }
        return clear
    }

    private func parseHandledSealedMarker(
        _ bytes: Data, ciphertextHash: Data, fallbackAccount: UUID
    ) throws -> UUID {
        if bytes == Data([1]) { return fallbackAccount }
        let marker = try decoder.decode(HandledSealedMarker.self, from: bytes)
        guard marker.hash == ciphertextHash else { throw MessageJournal.Failure.conflict }
        return marker.sender
    }

    func decryptOpaqueSealed(
        _ sealed: Data, expectedSender: UUID, cacheKey: String, now: Int64,
        stampedAtMs: Int64? = nil, maxAgeMs: Int64 = MessagingCore.groupInviteCertMaxAgeMs,
        certNow: Int64? = nil
    ) throws -> Data {
        let effectiveCertNow = certNow ?? now
        return try vault.transaction {
            if let cached = try vault.get("sealed-opaque-cache", cacheKey) {
                return cached
            }
            let certValidationMs = Self.resolveCertValidationTimeMs(
                now: effectiveCertNow, stampedAtMs: stampedAtMs, maxAgeMs: maxAgeMs)
            let (usmc, senderUUID, certIdentityData) = try parseValidatedSealedEnvelope(
                sealed, now: certValidationMs)
            guard senderUUID == expectedSender else { throw MessageJournal.Failure.invalidMessage }
            let clear = try decryptSealedContentInTransaction(
                usmc, peerKey: senderUUID.uuidString.lowercased(), certIdentityData: certIdentityData)
            try vault.put("sealed-opaque-cache", cacheKey, clear)
            return clear
        }
    }

    /// Decrypts an opaque Signal `SealedSender` envelope (`cipher_type = 4`) without caching or
    /// expecting a specific sender. Validates trust roots, rejects self-spoofing, checks blocked
    /// status, and enforces pinned peer identity BEFORE touching Double Ratchet state.
    func decryptOpaqueSealed(
        _ ciphertext: Data,
        now: Int64,
        isBlocked: (UUID) -> Bool = { _ in false }
    ) throws -> (sender: UUID, plaintext: Data)? {
        try vault.transaction {
            let (usmc, senderUUID, certIdentityData) = try parseValidatedSealedEnvelope(ciphertext, now: now)
            let peerKey = senderUUID.uuidString.lowercased()
            let blockedInVault = try vault.get("blocked", peerKey) != nil
            if isBlocked(senderUUID) || blockedInVault {
                return nil
            }
            let clear = try decryptSealedContentInTransaction(
                usmc, peerKey: peerKey, certIdentityData: certIdentityData)
            return (sender: senderUUID, plaintext: clear)
        }
    }

    func peekSenderUUID(
        _ item: RoutedMessage.Received,
        now: Int64 = Int64(Date().timeIntervalSince1970 * 1000),
        certNow: Int64? = nil
    ) -> UUID? {
        if let senderID = item.sender_id { return senderID }
        guard item.cipher_type == 4 else { return nil }
        let certTime = Self.resolveCertValidationTimeMs(
            now: certNow ?? now, stampedAtMs: item.accepted_at_ms, maxAgeMs: Self.pendingCertMaxAgeMs)
        return try? vault.readTransaction {
            let usmc = try UnidentifiedSenderMessageContent(
                message: item.ciphertext, identityStore: store, context: context)
            let cert = usmc.senderCertificate
            guard cert.validate(trustRoots: trustRoots, time: UInt64(max(0, certTime))),
                cert.deviceId == 1,
                let senderUUID = UUID(uuidString: cert.senderUuid),
                senderUUID != vault.account
            else { return nil }
            return senderUUID
        }
    }

    private func receiveNonSealedIncoming(
        _ item: RoutedMessage.Received, account: UUID, now: Int64, certNow: Int64?, acceptedAtMs: Int64?,
        isGuestAccount: Bool,
        isBlocked: (UUID) -> Bool, validate: (UUID) throws -> Void, onNew: () -> Void,
        commitMetadata: () throws -> Void
    ) throws -> ReceivedOutcome {
        let routed = try item.routed(account: account)
        if isBlocked(routed.envelope.sender) {
            return ReceivedOutcome(
                sender: routed.envelope.sender, chat: nil, isReceipt: false, droppedBlocked: true)
        }
        let saved = try receive(
            routed, now: now, certNow: certNow, serverAcceptedAtMs: acceptedAtMs,
            isGuestAccount: isGuestAccount,
            validate: { try validate(routed.envelope.sender) }, onNew: onNew,
            commitMetadata: commitMetadata)
        return ReceivedOutcome(sender: routed.envelope.sender, chat: saved, isReceipt: false)
    }

    func receiveIncoming(
        _ item: RoutedMessage.Received, account: UUID, now: Int64,
        fallbackAcceptedAtMs: Int64? = nil,
        certNow: Int64? = nil,
        isGuestAccount: Bool = false,
        isBlocked: (UUID) -> Bool = { _ in false },
        validate: (UUID) throws -> Void = { _ in }, onNew: () -> Void = {},
        commitMetadata: () throws -> Void = {}
    ) throws -> ReceivedOutcome {
        let acceptedAtMs = item.accepted_at_ms ?? fallbackAcceptedAtMs
        guard item.cipher_type == 4 else {
            return try receiveNonSealedIncoming(
                item, account: account, now: now, certNow: certNow, acceptedAtMs: acceptedAtMs,
                isGuestAccount: isGuestAccount, isBlocked: isBlocked, validate: validate,
                onNew: onNew, commitMetadata: commitMetadata)
        }
        guard !item.hasGroupContext, item.recipient_device_id == device.id,
            (32...65536).contains(item.ciphertext.count)
        else { throw MessageJournal.Failure.invalidMessage }
        let created = try item.parseCreatedAt()
        let ciphertextHash = Data(SHA256.hash(data: item.ciphertext))
        let certValidationMs = Self.resolveCertValidationTimeMs(
            now: certNow ?? now, stampedAtMs: acceptedAtMs,
            maxAgeMs: Self.pendingCertMaxAgeMs)
        let result: (outcome: ReceivedOutcome, inserted: Bool) = try vault.transaction {
            let msgKey = item.id.uuidString.lowercased()
            // Deduplicate before SenderCertificate expiry so interrupted ACKs recover cleanly.
            if let existing = try vault.get("incoming", msgKey) {
                let saved = try decoder.decode(StoredChat.self, from: existing)
                let env = ChatEnvelope(
                    id: item.id, sender: saved.envelope.sender, recipient: account, createdAt: created, type: 4,
                    ciphertext: item.ciphertext)
                guard saved.envelope.fingerprint() == env.fingerprint() else {
                    throw MessageJournal.Failure.conflict
                }
                try vault.put("receipt", msgKey, Data([1]))
                return (ReceivedOutcome(sender: saved.envelope.sender, chat: saved, isReceipt: false), false)
            }
            if let markerBytes = try vault.get("sealed-receipt-handled", msgKey) {
                let sender = try parseHandledSealedMarker(
                    markerBytes, ciphertextHash: ciphertextHash, fallbackAccount: account)
                try vault.put("receipt", msgKey, Data([1]))
                return (ReceivedOutcome(sender: sender, chat: nil, isReceipt: true), false)
            }
            if let markerBytes = try vault.get("sealed-blocked-handled", msgKey) {
                let sender = try parseHandledSealedMarker(
                    markerBytes, ciphertextHash: ciphertextHash, fallbackAccount: account)
                try vault.put("receipt", msgKey, Data([1]))
                return (
                    ReceivedOutcome(sender: sender, chat: nil, isReceipt: false, droppedBlocked: true), false
                )
            }
            // Validate trust roots and SenderCertificate (stateless; never advances Signal ratchet).
            let (usmc, senderUUID, certIdentityData) = try parseValidatedSealedEnvelope(
                item.ciphertext, now: certValidationMs)
            let peerKey = senderUUID.uuidString.lowercased()
            let blockedInVault = try vault.get("blocked", peerKey) != nil
            if isBlocked(senderUUID) || blockedInVault {
                let marker = try encoder.encode(HandledSealedMarker(hash: ciphertextHash, sender: senderUUID))
                try vault.put("sealed-blocked-handled", msgKey, marker)
                try vault.put("receipt", msgKey, Data([1]))
                return (
                    ReceivedOutcome(sender: senderUUID, chat: nil, isReceipt: false, droppedBlocked: true), false
                )
            }
            try validate(senderUUID)
            let clear = try decryptSealedContentInTransaction(
                usmc, peerKey: peerKey, certIdentityData: certIdentityData)
            let header = try decoder.decode(SealedHeader.self, from: clear)
            guard let rawSenderDevice = header.sender_device_id,
                let senderDevice = UUID(uuidString: rawSenderDevice),
                senderDevice.uuidString.lowercased() == rawSenderDevice
            else { throw MessageJournal.Failure.invalidMessage }
            let senderDeviceKey = senderDevice.uuidString.lowercased()
            if try vault.get("retired-peer-device", peerKey + "/" + senderDeviceKey) != nil {
                throw DurableSignalStore.Failure.retiredDevice
            }
            let deviceData = Data(senderDeviceKey.utf8)
            if let stored = try vault.get("peer-device", peerKey), stored != deviceData {
                throw DurableSignalStore.Failure.identityChanged
            }
            try vault.put("peer-device", peerKey, deviceData)
            try vault.put("incoming-route", msgKey, deviceData)
            if header.kind == "receipt" {
                let receipt = try decoder.decode(SealedReceiptPayload.self, from: clear)
                let targetIDs = try Self.validateSealedReceipt(
                    receipt, authenticatedSender: senderUUID, recipientAccount: account)
                if receipt.receipt_type == "delivery" {
                    for targetID in targetIDs {
                        try? journal.applyStatusInTransaction(
                            targetID, state: "delivered", expectedRecipient: senderUUID)
                    }
                } else if receipt.receipt_type == "read" {
                    _ = try? journal.markOutgoingReadInTransaction(targetIDs, from: senderUUID)
                }
                let marker = try encoder.encode(HandledSealedMarker(hash: ciphertextHash, sender: senderUUID))
                try vault.put("sealed-receipt-handled", msgKey, marker)
                try vault.put("receipt", msgKey, Data([1]))
                return (ReceivedOutcome(sender: senderUUID, chat: nil, isReceipt: true), false)
            }
            let env = ChatEnvelope(
                id: item.id, sender: senderUUID, recipient: account, createdAt: created, type: 4,
                ciphertext: item.ciphertext)
            let outcome = try journal.receiveInTransaction(
                env, now: now, senderDevice: senderDevice, serverAcceptedAtMs: acceptedAtMs,
                transportSilent: item.isTransportSilent, isGuestAccount: isGuestAccount,
                commitMetadata: commitMetadata, decrypt: { _, _ in clear })
            let isSilent = MessageJournal.isSilentControlMessage(
                features: outcome.chat.features, collabObj: outcome.chat.collabObj,
                callMe: outcome.chat.callMe, callSignal: outcome.chat.callSignal,
                ignoredReactionEvent: outcome.chat.ignoredReactionEvent == true)
            if outcome.inserted, !isSilent,
                !(try LocalRoutineStore.isGuestPeerInTransaction(vault, peer: senderUUID))
            {
                try journal.queueSealedDeliveryReceiptInTransaction(id: item.id, peer: senderUUID)
            }
            return (ReceivedOutcome(sender: senderUUID, chat: outcome.chat, isReceipt: false), outcome.inserted)
        }
        if result.inserted { onNew() }
        return result.outcome
    }
    static func validateSealedReceipt(
        _ receipt: SealedReceiptPayload, authenticatedSender: UUID, recipientAccount: UUID
    ) throws -> [UUID] {
        let senderKey = authenticatedSender.uuidString.lowercased()
        let recipientKey = recipientAccount.uuidString.lowercased()
        guard receipt.version == 1,
            receipt.sender == senderKey,
            receipt.recipient == recipientKey
        else { throw MessageJournal.Failure.invalidMessage }
        let rawIDs: [String]
        if let list = receipt.message_ids, !list.isEmpty {
            rawIDs = list
        } else if let single = receipt.target_id {
            rawIDs = [single]
        } else {
            throw MessageJournal.Failure.invalidMessage
        }
        return try rawIDs.map { raw -> UUID in
            guard let id = UUID(uuidString: raw), id.uuidString.lowercased() == raw else {
                throw MessageJournal.Failure.invalidMessage
            }
            return id
        }
    }
    func receive(
        _ value: RoutedMessage, now: Int64, certNow: Int64? = nil, serverAcceptedAtMs: Int64? = nil,
        isGuestAccount: Bool = false,
        validate: () throws -> Void = {}, onNew: () -> Void = {},
        commitMetadata: () throws -> Void = {}
    ) throws -> StoredChat {
        guard value.recipientDevice == device.id else { throw MessageJournal.Failure.invalidMessage }
        let peer = value.envelope.sender.uuidString.lowercased(),
            sender = Data(value.senderDevice.uuidString.lowercased().utf8)
        let effectiveCertNow = certNow ?? now
        return try journal.receive(
            value.envelope, now: now, senderDevice: value.senderDevice, serverAcceptedAtMs: serverAcceptedAtMs,
            transportSilent: value.silent, isGuestAccount: isGuestAccount,
            onNew: onNew, commitMetadata: commitMetadata,
            validateRoute: {
                try validate()
                if let stored = try vault.get("incoming-route", value.envelope.id.uuidString.lowercased()) {
                    guard stored == sender, try vault.get("incoming", value.envelope.id.uuidString.lowercased()) != nil
                    else { throw MessageJournal.Failure.conflict }
                    return  // Journal still checks the exact committed envelope hash.
                }
                if let stored = try vault.get("peer-device", peer), stored != sender {
                    if try vault.get("retired-peer-device", peer + "/" + value.senderDevice.uuidString.lowercased())
                        != nil
                    {
                        throw DurableSignalStore.Failure.retiredDevice
                    }
                    throw DurableSignalStore.Failure.identityChanged
                }
            }
        ) { type, bytes in
            let address = try ProtocolAddress(name: peer, deviceId: 1), clear: Data
            if type == 4 {
                let (usmc, senderUUID, certIdentityData) = try parseValidatedSealedEnvelope(
                    bytes, now: effectiveCertNow)
                guard senderUUID == value.envelope.sender else { throw MessageJournal.Failure.invalidMessage }
                clear = try decryptSealedContentInTransaction(
                    usmc, peerKey: peer, certIdentityData: certIdentityData)
            } else if type == 3 {
                clear = try signalDecryptPreKey(
                    message: PreKeySignalMessage(bytes: bytes), from: address, localAddress: local, sessionStore: store,
                    identityStore: store, preKeyStore: store, signedPreKeyStore: store, kyberPreKeyStore: store,
                    context: context)
            } else {
                clear = try signalDecrypt(
                    message: SignalMessage(bytes: bytes), from: address, to: local, sessionStore: store,
                    identityStore: store, context: context)
            }
            try vault.put("peer-device", peer, sender)
            try vault.put("incoming-route", value.envelope.id.uuidString.lowercased(), sender)
            return clear
        }
    }
}
