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
    var includedPaymentProfileRevision: Int64? = nil
    var includedPaymentProfileFingerprint: String? = nil
    var includedPaymentProfileNonEmpty: Bool? = nil
    var attachments: [AttachmentManifest]? = nil
    var features: ChatFeatures? = nil
    var silent: Bool? = nil
    var collabObj: VipiCollabPayload? = nil
    var callMe: CallMePayload? = nil
    var paymentRequest: PaymentRequestPayload? = nil
    var callSignal: CallSignalPayload? = nil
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
    var collabObj: VipiCollabPayload? = nil
    var callMe: CallMePayload? = nil
    var paymentRequest: PaymentRequestPayload? = nil
    var callSignal: CallSignalPayload? = nil
}

extension MessageJournal {
    /// Prunes completed ephemeral `call_signal` rows for a finished call once no pending send
    /// or server receipt acknowledgement depends on them.
    @discardableResult
    func pruneCallSignals(forCallID callID: UUID) throws -> Int {
        let targetID = callID.uuidString.lowercased()
        let decoder = JSONDecoder()
        return try vault.transaction {
            let pendingIDs = Set(try vault.ids("pending"))
            let receiptIDs = Set(try vault.ids("receipt"))
            var pruned = 0
            for recordKey in try vault.ids("incoming") where !receiptIDs.contains(recordKey) {
                guard let bytes = try vault.get("incoming", recordKey),
                    let saved = try? decoder.decode(StoredChat.self, from: bytes),
                    saved.callSignal?.callID.lowercased() == targetID
                else { continue }
                try vault.remove("incoming", recordKey)
                pruned += 1
            }
            for recordKey in try vault.ids("outgoing") where !pendingIDs.contains(recordKey) {
                guard let bytes = try vault.get("outgoing", recordKey),
                    let saved = try? decoder.decode(StoredChat.self, from: bytes),
                    saved.callSignal?.callID.lowercased() == targetID
                else { continue }
                try vault.remove("outgoing", recordKey)
                try vault.remove("outgoing-route", recordKey)
                pruned += 1
            }
            for recordKey in try vault.ids("draft") {
                guard let bytes = try vault.get("draft", recordKey),
                    let draft = try? decoder.decode(DraftChat.self, from: bytes),
                    draft.callSignal?.callID.lowercased() == targetID,
                    draft.callSignal?.type != .hangup
                else { continue }
                try vault.remove("draft", recordKey)
                pruned += 1
            }
            return pruned
        }
    }
}
