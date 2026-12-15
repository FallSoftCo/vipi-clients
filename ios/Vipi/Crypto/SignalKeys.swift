import Foundation
import CryptoKit
import LibSignalClient

/// Ownership: Signal Protocol key lifecycle manager owning signed pre-keys,
/// post-quantum Kyber pre-keys, one-time pre-keys, and sender-certificate caching.
/// Threading: Executes inside `MessageVault` transactions; tracks publication
/// revisions idempotently across network retries and app restarts.
/// Security: Generates keys on-device via `LibSignalClient`, verifies signed bundles
/// before session establishment, and never exports private key material.
struct SignedPublicKey: Codable, Equatable {
    let id: UInt32
    let key: Data
    let signature: Data
}
struct OneTimePublicKey: Codable, Equatable {
    let id: UInt32
    let ec_key: Data
    let key: Data
    let signature: Data
}
struct KeyPublication: Codable {
    let revision: UInt32
    let registration_id: UInt32
    let identity_key: Data
    let signed: SignedPublicKey
    let one_time: [OneTimePublicKey]
}
struct ClaimedKeys: Codable, Equatable {
    let request_id: UUID
    let user_id: UUID
    let device_id: UUID
    let signal_device_id: UInt32
    let registration_id: UInt32
    let identity_key: Data
    let signed: SignedPublicKey
    let one_time: OneTimePublicKey
}

struct PeerIdentityChange {
    let response: ClaimedKeys
    let previousIdentity: Data
    let previousDevice: Data
    let number: SecurityNumber
}

/// Private keys and the exact pending publication are persisted before network
/// activity. All libsignal mutations share the message vault transaction.
final class SignalKeys {
    static let senderCertRefreshThresholdMs: Int64 = 12 * 3_600_000
    static let signedPreKeyRotationMs: UInt64 = 7 * 86_400_000
    static func defaultMonoClockMs() -> Int64 {
        Int64((ProcessInfo.processInfo.systemUptime * 1000).rounded())
    }

    enum Failure: Error { case invalidBundle, revisionConflict, existingSession, unchangedIdentity }
    private let store: DurableSignalStore
    private let monoClockMs: () -> Int64
    private var vault: MessageVault { store.vault }
    private let context = NullContext()
    init(store: DurableSignalStore, monoClockMs: @escaping () -> Int64 = SignalKeys.defaultMonoClockMs) {
        self.store = store
        self.monoClockMs = monoClockMs
    }

    private struct CachedSenderCertificate: Codable {
        let certificate: Data
        let expires_ms: UInt64
        let identity_key: Data
        var server_now_ms: Int64? = nil
        var fetched_mono_ms: Int64? = nil
        var initial_remaining_ms: Int64? = nil
    }

    func cachedSenderCertificate(now: Int64) throws -> SenderCertificate? {
        try vault.transaction { try cachedSenderCertificateInTransaction(now: now) }
    }

    func cachedSenderCertificateInTransaction(now: Int64) throws -> SenderCertificate? {
        guard let raw = try vault.get("sender-cert", "current") else { return nil }
        let cached = try JSONDecoder().decode(CachedSenderCertificate.self, from: raw)
        let localIdentity = try store.identityKeyPair(context: context).identityKey.serialize()
        guard cached.identity_key == localIdentity else { return nil }
        let expiresSigned = Int64(min(cached.expires_ms, UInt64(Int64.max)))
        let wallRemaining = expiresSigned - max(0, now)
        let remainingMs: Int64
        if let fetchedMono = cached.fetched_mono_ms, let initialRemaining = cached.initial_remaining_ms {
            let nowMono = monoClockMs()
            if nowMono >= fetchedMono {
                let monoRemaining = initialRemaining - (nowMono - fetchedMono)
                remainingMs = cached.server_now_ms != nil ? monoRemaining : min(monoRemaining, wallRemaining)
            } else {
                remainingMs = wallRemaining
            }
        } else {
            remainingMs = wallRemaining
        }
        guard remainingMs > Self.senderCertRefreshThresholdMs else { return nil }
        return try SenderCertificate(cached.certificate)
    }

    func saveSenderCertificate(
        _ bytes: Data, expiresMs: UInt64, serverNowMs: Int64? = nil,
        fetchedAtWallMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) throws {
        let cert = try SenderCertificate(bytes)
        try vault.transaction {
            let localIdentity = try store.identityKeyPair(context: context).identityKey.serialize()
            guard cert.senderUuid.lowercased() == vault.account.uuidString.lowercased(),
                cert.deviceId == 1,
                cert.publicKey.serialize() == localIdentity
            else { throw Failure.invalidBundle }
            let anchorWallMs = serverNowMs ?? fetchedAtWallMs
            let expiresSigned = Int64(min(expiresMs, UInt64(Int64.max)))
            let initialRemainingMs = expiresSigned - anchorWallMs
            let fetchedMonoMs = monoClockMs()
            let record = CachedSenderCertificate(
                certificate: bytes, expires_ms: expiresMs, identity_key: localIdentity,
                server_now_ms: serverNowMs, fetched_mono_ms: fetchedMonoMs,
                initial_remaining_ms: initialRemainingMs)
            try vault.put("sender-cert", "current", JSONEncoder().encode(record))
        }
    }
    private func integer(_ name: String) throws -> UInt32 {
        guard let value = try vault.get("key-directory", name) else { return 0 }
        guard let result = UInt32(String(decoding: value, as: UTF8.self)) else { throw Failure.revisionConflict }
        return result
    }
    private func setInteger(_ name: String, _ value: UInt32) throws {
        try vault.put("key-directory", name, Data(String(value).utf8))
    }
    func needsSignedPreKeyRotation(now: Int64) throws -> Bool {
        try vault.readTransaction {
            let previousSigned = try integer("signed")
            guard previousSigned > 0 else { return false }
            let old = try store.loadSignedPreKey(id: previousSigned, context: context)
            return UInt64(max(0, now)) >= old.timestamp + Self.signedPreKeyRotationMs
        }
    }
    func publication(now: Int64, count: Int = 20) throws -> KeyPublication {
        try vault.transaction {
            guard now >= 0, (0...20).contains(count) else { throw Failure.invalidBundle }
            if let data = try vault.get("key-directory", "pending") {
                return try JSONDecoder().decode(KeyPublication.self, from: data)
            }
            let identity = try store.identityKeyPair(context: context)
            let previousSigned = try integer("signed")
            let old = previousSigned == 0 ? nil : try store.loadSignedPreKey(id: previousSigned, context: context)
            let signed: SignedPreKeyRecord
            if let old, UInt64(now) < old.timestamp + Self.signedPreKeyRotationMs {
                signed = old
            } else {
                guard previousSigned < Int32.max else { throw Failure.revisionConflict }
                let key = PrivateKey.generate(), id = previousSigned + 1
                signed = try SignedPreKeyRecord(
                    id: id, timestamp: UInt64(now), privateKey: key,
                    signature: identity.privateKey.generateSignature(message: key.publicKey.serialize()))
                try store.storeSignedPreKey(signed, id: id, context: context)
                try setInteger("signed", id)
            }
            guard count > 0 || (old != nil && signed.id != old?.id) else {
                throw Failure.invalidBundle
            }
            let high = try integer("high"), revision = try integer("revision")
            guard high <= UInt32(Int32.max) - UInt32(count), revision < Int32.max else {
                throw Failure.revisionConflict
            }
            var keys: [OneTimePublicKey] = []
            if count > 0 {
                for id in (high + 1)...(high + UInt32(count)) {
                    let ec = PrivateKey.generate(), kem = KEMKeyPair.generate()
                    let signature = identity.privateKey.generateSignature(message: kem.publicKey.serialize())
                    try store.storePreKey(PreKeyRecord(id: id, privateKey: ec), id: id, context: context)
                    try store.storeKyberPreKey(
                        KyberPreKeyRecord(id: id, timestamp: UInt64(now), keyPair: kem, signature: signature), id: id,
                        context: context)
                    keys.append(
                        OneTimePublicKey(
                            id: id, ec_key: ec.publicKey.serialize(), key: kem.publicKey.serialize(),
                            signature: signature))
                }
            }
            let body = KeyPublication(
                revision: revision + 1, registration_id: try store.localRegistrationId(context: context),
                identity_key: identity.identityKey.serialize(),
                signed: SignedPublicKey(
                    id: signed.id, key: try signed.publicKey().serialize(), signature: signed.signature), one_time: keys
            )
            try setInteger("high", high + UInt32(count))
            try vault.put("key-directory", "pending", JSONEncoder().encode(body))
            return body
        }
    }
    func published(revision: UInt32) throws {
        try vault.transaction {
            if try integer("revision") == revision { return }
            guard let data = try vault.get("key-directory", "pending"),
                try JSONDecoder().decode(KeyPublication.self, from: data).revision == revision
            else { throw Failure.revisionConflict }
            try setInteger("revision", revision)
            try vault.remove("key-directory", "pending")
        }
    }
    private func validatedBundle(peer: UUID, requestID: UUID, response r: ClaimedKeys) throws -> PreKeyBundle {
        guard peer != vault.account, r.user_id == peer, r.request_id == requestID, r.signal_device_id == 1,
            (1...16380).contains(r.registration_id), (1...UInt32(Int32.max)).contains(r.signed.id),
            (1...UInt32(Int32.max)).contains(r.one_time.id),
            r.identity_key.count == 33, r.signed.key.count == 33, r.signed.signature.count == 64,
            r.one_time.ec_key.count == 33, r.one_time.key.count == 1569, r.one_time.signature.count == 64
        else { throw Failure.invalidBundle }
        let identity = try IdentityKey(bytes: r.identity_key)
        guard try identity.publicKey.verifySignature(message: r.signed.key, signature: r.signed.signature),
            try identity.publicKey.verifySignature(message: r.one_time.key, signature: r.one_time.signature)
        else { throw Failure.invalidBundle }
        return try PreKeyBundle(
            registrationId: r.registration_id, deviceId: 1, prekeyId: r.one_time.id,
            prekey: PublicKey(r.one_time.ec_key),
            signedPrekeyId: r.signed.id, signedPrekey: PublicKey(r.signed.key),
            signedPrekeySignature: r.signed.signature, identity: IdentityKey(bytes: r.identity_key),
            kyberPrekeyId: r.one_time.id, kyberPrekey: KEMPublicKey(r.one_time.key),
            kyberPrekeySignature: r.one_time.signature)
    }
    func reviewReplacement(peer: UUID, requestID: UUID, response r: ClaimedKeys) throws -> PeerIdentityChange {
        try vault.transaction {
            _ = try validatedBundle(peer: peer, requestID: requestID, response: r)
            let key = peer.uuidString.lowercased()
            guard let previousIdentity = try vault.get("identity", key + "/1"),
                let previousDevice = try vault.get("peer-device", key)
            else { throw Failure.invalidBundle }
            guard previousIdentity != r.identity_key || previousDevice != Data(r.device_id.uuidString.lowercased().utf8)
            else { throw Failure.unchangedIdentity }
            let number = try SecurityNumber.make(
                local: vault.account, localKey: store.identityKeyPair(context: context).identityKey,
                peer: peer, peerKey: IdentityKey(bytes: r.identity_key), receipt: nil)
            return PeerIdentityChange(
                response: r, previousIdentity: previousIdentity, previousDevice: previousDevice, number: number)
        }
    }
    func establish(peer: UUID, requestID: UUID, response r: ClaimedKeys, replacing reviewed: PeerIdentityChange? = nil)
        throws -> UUID
    {
        try vault.transaction {
            let bundle = try validatedBundle(peer: peer, requestID: requestID, response: r)
            var digest = SHA256()
            digest.update(
                data: Data(
                    "\(peer.uuidString.lowercased())/\(r.device_id.uuidString.lowercased())/\(r.registration_id)/\(r.signed.id)/\(r.one_time.id)/"
                        .utf8))
            for data in [
                r.identity_key, r.signed.key, r.signed.signature, r.one_time.ec_key, r.one_time.key,
                r.one_time.signature
            ] { digest.update(data: data) }
            let fingerprint = Data(digest.finalize()), request = requestID.uuidString.lowercased()
            if let saved = try vault.get("key-claim", request) {
                guard reviewed == nil, saved == fingerprint else { throw Failure.invalidBundle }
                return r.device_id
            }
            let address = try ProtocolAddress(name: peer.uuidString.lowercased(), deviceId: 1)
            if let reviewed {
                let key = peer.uuidString.lowercased()
                let number = try SecurityNumber.make(
                    local: vault.account, localKey: store.identityKeyPair(context: context).identityKey,
                    peer: peer, peerKey: IdentityKey(bytes: r.identity_key), receipt: nil)
                guard reviewed.response == r, reviewed.number == number,
                    try vault.get("identity", key + "/1") == reviewed.previousIdentity,
                    try vault.get("peer-device", key) == reviewed.previousDevice
                else { throw DurableSignalStore.Failure.identityChanged }
                // The validated current bundle and these mutations share the
                // ratchet transaction. Any signature/session failure rolls back.
                let oldDevice = String(decoding: reviewed.previousDevice, as: UTF8.self)
                guard UUID(uuidString: oldDevice) != nil else { throw Failure.invalidBundle }
                try vault.put("retired-peer-device", key + "/" + oldDevice, Data([1]))
                try vault.remove("session", key + "/1")
                try vault.remove("identity", key + "/1")
                try vault.remove("identity-verification", key)
                try vault.remove("pending-claim", key)
                try vault.remove("identity-change", key)
                try vault.remove("pending-review-claim", key)
                for id in try vault.ids("draft") {
                    guard let bytes = try vault.get("draft", id) else { continue }
                    var draft = try JSONDecoder().decode(DraftChat.self, from: bytes)
                    if draft.recipient == peer && draft.state == "queued" {
                        draft.state = "cancelled"
                        try vault.put("draft", id, JSONEncoder().encode(draft))
                    }
                }
                for id in try vault.ids("pending") {
                    guard let bytes = try vault.get("outgoing", id) else { throw MessageJournal.Failure.missingMessage }
                    var saved = try JSONDecoder().decode(StoredChat.self, from: bytes)
                    if saved.envelope.recipient == peer {
                        if ["queued", "accepted"].contains(saved.state) {
                            saved.state = "failed"
                            try vault.put("outgoing", id, JSONEncoder().encode(saved))
                        }
                        try vault.remove("pending", id)
                    }
                }
                // Keep global claim replay receipts, old ciphertext/routes and
                // history. Replaced-device sends are terminal, never redirected.
            }
            if reviewed == nil, let previous = try vault.get("peer-device", peer.uuidString.lowercased()),
                previous != Data(r.device_id.uuidString.lowercased().utf8)
            {
                throw DurableSignalStore.Failure.identityChanged
            }
            guard
                try store.isTrustedIdentity(
                    IdentityKey(bytes: r.identity_key), for: address, direction: .sending, context: context)
            else { throw DurableSignalStore.Failure.identityChanged }
            guard try store.loadSession(for: address, context: context) == nil else { throw Failure.existingSession }
            try processPreKeyBundle(
                bundle, for: address,
                ourAddress: ProtocolAddress(name: vault.account.uuidString.lowercased(), deviceId: 1),
                sessionStore: store, identityStore: store, context: context)
            try vault.put("peer-device", peer.uuidString.lowercased(), Data(r.device_id.uuidString.lowercased().utf8))
            try vault.put("key-claim", request, fingerprint)
            return r.device_id
        }
    }
}
