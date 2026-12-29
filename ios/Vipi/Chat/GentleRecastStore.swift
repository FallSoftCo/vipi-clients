import Foundation
import VipiCore

/// Independently decoded wrapper for `ChatPayload.gentle_recast`. A malformed auxiliary payload
/// decodes to `value == nil` and NEVER discards an otherwise valid authenticated chat message.
struct EncodedGentleRecast: Codable, Sendable {
    let value: GentleRecastCore.Payload?

    init(_ payload: GentleRecastCore.Payload) {
        self.value = payload
    }

    init(from decoder: Decoder) throws {
        self.value = try? GentleRecastCore.Payload(from: decoder)
    }

    func encode(to encoder: Encoder) throws {
        try value?.encode(to: encoder)
    }
}

struct StoredGentleRecast: Codable, Equatable, Sendable {
    let senderID: String
    let targetMessageID: String
    let suggestedText: String
    let note: String?
    let language: String?
    let receivedAtMs: Int64
}

/// Encrypted SQLCipher vault store and strict E2EE receiver for Wave 2B Opt-In Gentle Friend
/// Recasts (`$0` server cost, strictly E2EE inside `ChatPayload`, zero `100/24h` quota).
enum GentleRecastStore: Sendable {
    static let vaultKind = "gentle-recast"

    private static func recordKey(peer: UUID, targetMessageID: String) -> String {
        "\(peer.uuidString.lowercased()):\(targetMessageID.lowercased())"
    }

    @discardableResult
    static func receiveInTransaction(
        _ vault: MessageVault,
        sender: UUID,
        payload: GentleRecastCore.Payload?,
        trustMessaging: Bool,
        now: Int64
    ) throws -> Bool {
        guard trustMessaging, let payload else { return false }
        let allowed = try PeerLearningStore.isGentleRecastsAllowedInTransaction(
            vault, ref: .direct(sender))
        guard allowed else { return false }
        let stored = StoredGentleRecast(
            senderID: sender.uuidString.lowercased(),
            targetMessageID: payload.targetMessageID,
            suggestedText: payload.suggestedText,
            note: payload.note,
            language: payload.language,
            receivedAtMs: now
        )
        let data = try JSONEncoder().encode(stored)
        try vault.put(vaultKind, recordKey(peer: sender, targetMessageID: payload.targetMessageID), data)
        return true
    }

    static func readForMessage(
        in vault: MessageVault,
        peer: UUID,
        targetMessageID: String
    ) -> StoredGentleRecast? {
        guard let cleanID = GentleRecastCore.canonicalUUID(targetMessageID) else { return nil }
        guard
            let data = try? vault.transaction({
                try vault.get(vaultKind, recordKey(peer: peer, targetMessageID: cleanID))
            })
        else { return nil }
        return try? JSONDecoder().decode(StoredGentleRecast.self, from: data)
    }

    static func dismissForMessage(in vault: MessageVault, peer: UUID, targetMessageID: String) throws {
        guard let cleanID = GentleRecastCore.canonicalUUID(targetMessageID) else { return }
        try vault.transaction {
            try vault.remove(vaultKind, recordKey(peer: peer, targetMessageID: cleanID))
        }
    }

    static func clearPeerInTransaction(_ vault: MessageVault, peer: UUID) throws {
        let prefix = "\(peer.uuidString.lowercased()):"
        for id in try vault.ids(vaultKind) where id.hasPrefix(prefix) {
            try vault.remove(vaultKind, id)
        }
    }

    static func wipeAll(in vault: MessageVault) throws {
        try vault.transaction {
            for id in try vault.ids(vaultKind) {
                try vault.remove(vaultKind, id)
            }
        }
    }
}
