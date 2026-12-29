import CryptoKit
import Foundation
import VipiCore

/// Ownership: Immutable direct-message envelope, persisted journal record, and local draft models
/// shared by `MessageJournal`, `ConversationHistory`, and `VipiNotificationService`.
/// Security: `ChatEnvelope.fingerprint()` binds envelope metadata and Signal ciphertext via SHA-256.
struct ChatEnvelope: Codable {
    let id: UUID
    let sender: UUID
    let recipient: UUID
    let createdAt: Int64
    let type: Int
    let ciphertext: Data

    func fingerprint() -> Data {
        let header =
            "\(id.uuidString.lowercased())\0\(sender.uuidString.lowercased())\0\(recipient.uuidString.lowercased())\0\(createdAt)\0\(type)\0"
        return Data(SHA256.hash(data: Data(header.utf8) + ciphertext))
    }
}

struct StoredChat: Codable {
    let envelope: ChatEnvelope
    let text: String
    var state: String
    var seen: Bool? = nil
    var includedAvatarRevision: Int64? = nil
    var includedLearningContextRevision: Int64? = nil
    var includedLearningContextFingerprint: String? = nil
    var includedTimezoneHintRevision: Int64? = nil
    var includedTimezoneHintFingerprint: String? = nil
    var includedRoutineHintRevision: Int64? = nil
    var includedRoutineHintFingerprint: String? = nil
    var includedPaymentProfileRevision: Int64? = nil
    var includedPaymentProfileFingerprint: String? = nil
    var includedPaymentProfileNonEmpty: Bool? = nil
    var includedSoundSlot: CustomSoundSlot? = nil
    var includedSoundUpdatedAtMs: Int64? = nil
    var attachments: [AttachmentManifest]? = nil
    var features: ChatFeatures? = nil
    var silent: Bool? = nil
    var etiquette: EtiquettePayload? = nil
    var heldUntilMs: Int64? = nil
    var collabObj: VipiCollabPayload? = nil
    var callMe: CallMePayload? = nil
    var paymentRequest: PaymentRequestPayload? = nil
    var callSignal: CallSignalPayload? = nil
    var ignoredReactionEvent: Bool? = nil
    var serverAcceptedAtMs: Int64? = nil
}

struct DraftChat: Codable, Equatable {
    let id: UUID
    let recipient: UUID
    let text: String
    let createdAt: Int64
    var state = "queued"
    var attachments: [AttachmentManifest]? = nil
    var features: ChatFeatures? = nil
    var silent: Bool? = nil
    var etiquette: EtiquettePayload? = nil
    var collabObj: VipiCollabPayload? = nil
    var callMe: CallMePayload? = nil
    var paymentRequest: PaymentRequestPayload? = nil
    var callSignal: CallSignalPayload? = nil
}

extension MessageJournal {
    static let callSignalIndexKind = "call-signal-index"

    static func callSignalIndexKey(callID: String, bucket: String, recordKey: String) -> String {
        "\(callID.lowercased())/\(bucket)/\(recordKey.lowercased())"
    }

    /// Prunes completed ephemeral `call_signal` rows for a finished call in O(k) via
    /// `call-signal-index` once no pending send or server receipt acknowledgement depends on them.
    @discardableResult
    func pruneCallSignals(forCallID callID: UUID) throws -> Int {
        let targetID = callID.uuidString.lowercased()
        let prefix = targetID + "/"
        let decoder = JSONDecoder()
        return try vault.transaction {
            let pendingIDs = Set(try vault.ids("pending"))
            let receiptIDs = Set(try vault.ids("receipt"))
            var indexKeys: [String] = []
            var cursor: String? = nil
            while true {
                let page = try vault.pageIDs(Self.callSignalIndexKind, prefix: prefix, before: cursor, limit: 100)
                if page.isEmpty { break }
                indexKeys.append(contentsOf: page)
                if page.count < 100 { break }
                cursor = page.last
            }
            var pruned = 0
            for idxKey in indexKeys {
                let parts = idxKey.split(separator: "/", maxSplits: 2).map(String.init)
                guard parts.count == 3 else {
                    try vault.remove(Self.callSignalIndexKind, idxKey)
                    continue
                }
                let bucket = parts[1]
                let recordKey = parts[2]
                switch bucket {
                case "incoming":
                    guard !receiptIDs.contains(recordKey) else { continue }
                    guard let bytes = try vault.get("incoming", recordKey) else {
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                        continue
                    }
                    if let saved = try? decoder.decode(StoredChat.self, from: bytes),
                        saved.callSignal?.callID.lowercased() == targetID
                    {
                        try vault.remove("incoming", recordKey)
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                        _ = try EtiquetteHoldStore.removeMessageInTransaction(
                            vault,
                            conversationKey: EtiquetteHoldStore.directConversationKey(saved.envelope.sender),
                            messageID: saved.envelope.id)
                        pruned += 1
                    } else {
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                    }
                case "outgoing":
                    guard !pendingIDs.contains(recordKey) else { continue }
                    guard let bytes = try vault.get("outgoing", recordKey) else {
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                        continue
                    }
                    if let saved = try? decoder.decode(StoredChat.self, from: bytes),
                        saved.callSignal?.callID.lowercased() == targetID
                    {
                        try vault.remove("outgoing", recordKey)
                        try vault.remove("outgoing-route", recordKey)
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                        pruned += 1
                    } else {
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                    }
                case "draft":
                    guard let bytes = try vault.get("draft", recordKey) else {
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                        continue
                    }
                    if let draft = try? decoder.decode(DraftChat.self, from: bytes),
                        draft.callSignal?.callID.lowercased() == targetID
                    {
                        guard draft.callSignal?.type != .hangup else { continue }
                        try vault.remove("draft", recordKey)
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                        pruned += 1
                    } else {
                        try vault.remove(Self.callSignalIndexKind, idxKey)
                    }
                default:
                    try vault.remove(Self.callSignalIndexKind, idxKey)
                }
            }
            return pruned
        }
    }
}

struct EncodedProfileAvatar: Codable {
    let value: PrivateProfileAvatar?
    init(_ avatar: PrivateProfileAvatar) { value = avatar }
    init(from decoder: Decoder) throws { value = try? PrivateProfileAvatar(from: decoder) }
    func encode(to encoder: Encoder) throws { try value?.encode(to: encoder) }
}

struct EncodedEtiquettePayload: Codable {
    private let outgoing: EtiquettePayload?
    let rawJSON: String?

    init(_ payload: EtiquettePayload) {
        outgoing = payload
        rawJSON = payload.canonicalJSONString
    }

    init(from decoder: Decoder) throws {
        outgoing = nil
        rawJSON = (try? CollabJsonValue(from: decoder))?.canonicalJSONString
    }

    func encode(to encoder: Encoder) throws {
        if let outgoing {
            try outgoing.encode(to: encoder)
        } else if let rawJSON,
            let raw = try? JSONDecoder().decode(CollabJsonValue.self, from: Data(rawJSON.utf8))
        {
            try raw.encode(to: encoder)
        }
    }

    func decodeWire(createdAtMs: Int64, transportSilent: Bool) -> DecodedEtiquetteResult {
        guard let rawJSON else {
            return DecodedEtiquetteResult(
                payload: nil,
                effectiveMode: EtiquettePayload.fallbackMode(transportSilent: transportSilent)
            )
        }
        return EtiquettePayload.decodeWire(
            json: rawJSON,
            createdAtMs: createdAtMs,
            transportSilent: transportSilent
        )
    }
}

struct ChatPayload: Codable {
    let version: Int
    let id: String
    let sender: String
    let recipient: String
    let createdAt: Int64
    let text: String
    var attachments: [AttachmentManifest]? = nil
    // Decode optional auxiliary fields independently. A malformed auxiliary
    // field must never discard an otherwise valid authenticated chat message.
    var profile_avatar: EncodedProfileAvatar? = nil
    var learning_context: EncodedLearningContext? = nil
    var gentle_recast: EncodedGentleRecast? = nil
    var timezone_hint: EncodedTimezoneHint? = nil
    var routine_hint: EncodedRoutineHint? = nil
    var etiquette: EncodedEtiquettePayload? = nil
    var notification_sound: EncodedNotificationSound? = nil
    var payment_profile: EncodedPaymentProfile? = nil
    var collab_obj: EncodedCollabObject? = nil
    var call_me: EncodedCallMePayload? = nil
    var payment_request: EncodedPaymentRequest? = nil
    var call_signal: EncodedCallSignal? = nil
    var chat_features: WireChatFeatures? = nil
    var sender_device_id: String? = nil
    var sender_name: String? = nil
}
