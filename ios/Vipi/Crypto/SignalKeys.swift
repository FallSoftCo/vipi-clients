import Foundation
import CryptoKit
import LibSignalClient

/// Ownership: Signal Protocol key lifecycle manager owning signed pre-keys,
/// post-quantum Kyber pre-keys, one-time pre-keys, and sender-certificate caching.
/// Threading: Executes inside `MessageVault` transactions; tracks publication
/// revisions idempotently across network retries and app restarts.
/// Security: Generates keys on-device via `LibSignalClient`, verifies signed bundles
/// before session establishment, and never exports private key material.
struct SignedPublicKey: Codable, Equatable, Sendable {
    let id: UInt32
    let key: Data
    let signature: Data
}
struct OneTimePublicKey: Codable, Equatable, Sendable {
    let id: UInt32
    let ec_key: Data
    let key: Data
    let signature: Data
}
struct LastResortKemPublicKey: Codable, Equatable, Sendable {
    let key_id: UInt32
    let public_key: Data
    let signature: Data
}
struct KeyPublication: Codable, Equatable, Sendable {
    let revision: UInt32
    let registration_id: UInt32
    let identity_key: Data
    let signed: SignedPublicKey
    let one_time: [OneTimePublicKey]
    var last_resort_kem: LastResortKemPublicKey? = nil
}
struct ClaimedKeys: Codable, Equatable, Sendable {
    let request_id: UUID
    let user_id: UUID
    let device_id: UUID
    let signal_device_id: UInt32
    let registration_id: UInt32
    let identity_key: Data
    let signed: SignedPublicKey
    let one_time: OneTimePublicKey?
    let last_resort_kem: LastResortKemPublicKey?

    init(
        request_id: UUID, user_id: UUID, device_id: UUID, signal_device_id: UInt32,
        registration_id: UInt32, identity_key: Data, signed: SignedPublicKey,
        one_time: OneTimePublicKey? = nil, last_resort_kem: LastResortKemPublicKey? = nil
    ) {
        self.request_id = request_id
        self.user_id = user_id
        self.device_id = device_id
        self.signal_device_id = signal_device_id
        self.registration_id = registration_id
        self.identity_key = identity_key
        self.signed = signed
        self.one_time = one_time
        self.last_resort_kem = last_resort_kem
    }

    private enum CodingKeys: String, CodingKey {
        case request_id, user_id, device_id, signal_device_id, registration_id, identity_key, signed,
            one_time, last_resort_kem
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        request_id = try c.decode(UUID.self, forKey: .request_id)
        user_id = try c.decode(UUID.self, forKey: .user_id)
        device_id = try c.decode(UUID.self, forKey: .device_id)
        signal_device_id = try c.decode(UInt32.self, forKey: .signal_device_id)
        registration_id = try c.decode(UInt32.self, forKey: .registration_id)
        identity_key = try c.decode(Data.self, forKey: .identity_key)
        signed = try c.decode(SignedPublicKey.self, forKey: .signed)
        if let flag = try? c.decode(Bool.self, forKey: .one_time) {
            guard !flag else {
                throw DecodingError.dataCorruptedError(
                    forKey: .one_time, in: c, debugDescription: "one_time cannot be true")
            }
            one_time = nil
        } else {
            one_time = try c.decodeIfPresent(OneTimePublicKey.self, forKey: .one_time)
        }
        last_resort_kem = try c.decodeIfPresent(LastResortKemPublicKey.self, forKey: .last_resort_kem)
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encode(request_id, forKey: .request_id)
        try c.encode(user_id, forKey: .user_id)
        try c.encode(device_id, forKey: .device_id)
        try c.encode(signal_device_id, forKey: .signal_device_id)
        try c.encode(registration_id, forKey: .registration_id)
        try c.encode(identity_key, forKey: .identity_key)
        try c.encode(signed, forKey: .signed)
        if let one_time {
            try c.encode(one_time, forKey: .one_time)
        } else if last_resort_kem != nil {
            try c.encode(false, forKey: .one_time)
        }
        try c.encodeIfPresent(last_resort_kem, forKey: .last_resort_kem)
    }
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
    static let defaultReplenishmentBatch = 50
    static let replenishmentThreshold = 20
    static let maxPublicationBatch = 100
    static let lastResortKemBaseID: UInt32 = 2_000_000_000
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
        try cachedSenderCertificateWithExpiryInTransaction(now: now)?.certificate
    }

    func cachedSenderCertificateWithExpiryInTransaction(now: Int64) throws -> (
        certificate: SenderCertificate, expiresMs: Int64
    )? {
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
                remainingMs = min(monoRemaining, wallRemaining)
            } else {
                remainingMs = wallRemaining
            }
        } else {
            remainingMs = wallRemaining
        }
        guard remainingMs > Self.senderCertRefreshThresholdMs else { return nil }
        return (try SenderCertificate(cached.certificate), expiresSigned)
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
    func needsLastResortKem() throws -> Bool {
        try vault.readTransaction {
            let previous = try integer("last-resort-kem")
            guard previous > 0 else { return true }
            return (try? store.loadKyberPreKey(id: previous, context: context)) == nil
        }
    }
    func publication(
        now: Int64, count: Int = SignalKeys.defaultReplenishmentBatch, forceLastResortKem: Bool = false
    ) throws -> KeyPublication {
        try vault.transaction {
            guard now >= 0, (0...Self.maxPublicationBatch).contains(count) else { throw Failure.invalidBundle }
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
            let spkRotated = old != nil && signed.id != old?.id
            let previousLastResort = try integer("last-resort-kem")
            let existingLastResort =
                previousLastResort == 0
                ? nil : (try? store.loadKyberPreKey(id: previousLastResort, context: context))
            let lastResortRecord: KyberPreKeyRecord
            let generatedLastResort: Bool
            if let existingLastResort, !spkRotated {
                lastResortRecord = existingLastResort
                generatedLastResort = false
            } else {
                let nextID = previousLastResort == 0 ? Self.lastResortKemBaseID + 1 : previousLastResort + 1
                guard nextID <= UInt32(Int32.max) else { throw Failure.revisionConflict }
                let kem = KEMKeyPair.generate()
                let signature = identity.privateKey.generateSignature(message: kem.publicKey.serialize())
                let created = try KyberPreKeyRecord(
                    id: nextID, timestamp: UInt64(now), keyPair: kem, signature: signature)
                try store.storeLastResortKyberPreKey(created, id: nextID, context: context)
                try setInteger("last-resort-kem", nextID)
                lastResortRecord = created
                generatedLastResort = true
            }
            guard count > 0 || spkRotated || generatedLastResort || forceLastResortKem else {
                throw Failure.invalidBundle
            }
            let high = try integer("high"), revision = try integer("revision")
            guard high <= UInt32(Int32.max) - UInt32(count), high + UInt32(count) < Self.lastResortKemBaseID,
                revision < Int32.max
            else {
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
            let lastResortPublic = LastResortKemPublicKey(
                key_id: lastResortRecord.id,
                public_key: try lastResortRecord.publicKey().serialize(),
                signature: lastResortRecord.signature)
            let body = KeyPublication(
                revision: revision + 1, registration_id: try store.localRegistrationId(context: context),
                identity_key: identity.identityKey.serialize(),
                signed: SignedPublicKey(
                    id: signed.id, key: try signed.publicKey().serialize(), signature: signed.signature),
                one_time: keys, last_resort_kem: lastResortPublic
            )
            try setInteger("high", high + UInt32(count))
            try vault.put("key-directory", "pending", JSONEncoder().encode(body))
            if spkRotated || generatedLastResort {
                try store.pruneExpiredPreKeysInTransaction(
                    currentSignedID: signed.id,
                    currentLastResortID: lastResortRecord.id,
                    now: now)
            }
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
            r.identity_key.count == 33, r.signed.key.count == 33, r.signed.signature.count == 64
        else { throw Failure.invalidBundle }
        let identity = try IdentityKey(bytes: r.identity_key)
        guard try identity.publicKey.verifySignature(message: r.signed.key, signature: r.signed.signature) else {
            throw Failure.invalidBundle
        }
        if let oneTime = r.one_time {
            guard (1...UInt32(Int32.max)).contains(oneTime.id),
                oneTime.ec_key.count == 33, oneTime.key.count == 1569, oneTime.signature.count == 64,
                try identity.publicKey.verifySignature(message: oneTime.key, signature: oneTime.signature)
            else { throw Failure.invalidBundle }
            return try PreKeyBundle(
                registrationId: r.registration_id, deviceId: 1, prekeyId: oneTime.id,
                prekey: PublicKey(oneTime.ec_key),
                signedPrekeyId: r.signed.id, signedPrekey: PublicKey(r.signed.key),
                signedPrekeySignature: r.signed.signature, identity: identity,
                kyberPrekeyId: oneTime.id, kyberPrekey: KEMPublicKey(oneTime.key),
                kyberPrekeySignature: oneTime.signature)
        }
        if let lastResort = r.last_resort_kem {
            guard (1...UInt32(Int32.max)).contains(lastResort.key_id),
                lastResort.public_key.count == 1569, lastResort.signature.count == 64,
                try identity.publicKey.verifySignature(message: lastResort.public_key, signature: lastResort.signature)
            else { throw Failure.invalidBundle }
            return try PreKeyBundle(
                registrationId: r.registration_id, deviceId: 1,
                signedPrekeyId: r.signed.id, signedPrekey: PublicKey(r.signed.key),
                signedPrekeySignature: r.signed.signature, identity: identity,
                kyberPrekeyId: lastResort.key_id, kyberPrekey: KEMPublicKey(lastResort.public_key),
                kyberPrekeySignature: lastResort.signature)
        }
        throw Failure.invalidBundle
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
    private func claimFingerprint(peer: UUID, response r: ClaimedKeys) throws -> Data {
        var digest = SHA256()
        if let oneTime = r.one_time {
            digest.update(
                data: Data(
                    "\(peer.uuidString.lowercased())/\(r.device_id.uuidString.lowercased())/\(r.registration_id)/\(r.signed.id)/\(oneTime.id)/"
                        .utf8))
            for data in [
                r.identity_key, r.signed.key, r.signed.signature, oneTime.ec_key, oneTime.key, oneTime.signature
            ] { digest.update(data: data) }
        } else if let lr = r.last_resort_kem {
            digest.update(
                data: Data(
                    "\(peer.uuidString.lowercased())/\(r.device_id.uuidString.lowercased())/\(r.registration_id)/\(r.signed.id)/lr/\(lr.key_id)/"
                        .utf8))
            for data in [
                r.identity_key, r.signed.key, r.signed.signature, lr.public_key, lr.signature
            ] { digest.update(data: data) }
        } else {
            throw Failure.invalidBundle
        }
        return Data(digest.finalize())
    }
    /// Persisted under `"identity-change"` after a peer's new keys are accepted for messaging
    /// (or auto-accepted in a large group) so payment locks stay armed until explicit `setIdentityVerified(true)`.
    static let acceptedUnverifiedMarker = Data([2])

    /// Returns `true` ONLY when `peerKey` has an UNREVIEWED identity change blocking messaging/SKDM.
    /// Accepted-but-unverified identity changes (`acceptedUnverifiedMarker`) allow messaging & group
    /// SKDMs to proceed while keeping `"identity-change"` present so payment locks stay hard-armed
    /// until explicit `setIdentityVerified(true)`.
    static func hasUnreviewedIdentityChangeInTransaction(_ vault: MessageVault, peerKey: String) throws -> Bool {
        guard let marker = try vault.get("identity-change", peerKey) else { return false }
        return marker != acceptedUnverifiedMarker
    }

    static func purgeGroupSKDMSkipEntriesInTransaction(_ vault: MessageVault, peerKey: String) throws {
        let skipSuffix = "/" + peerKey
        for skipKey in try vault.ids("group-sk-skip") where skipKey.hasSuffix(skipSuffix) {
            try vault.remove("group-sk-skip", skipKey)
        }
    }

    func establish(peer: UUID, requestID: UUID, response r: ClaimedKeys, replacing reviewed: PeerIdentityChange? = nil)
        throws -> UUID
    {
        try vault.transaction {
            let bundle = try validatedBundle(peer: peer, requestID: requestID, response: r)
            let fingerprint = try claimFingerprint(peer: peer, response: r), request = requestID.uuidString.lowercased()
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
                // Keep `"identity-change"` locked for payments & unverified gates until explicit `setIdentityVerified(true)`.
                try vault.put("identity-change", key, Self.acceptedUnverifiedMarker)
                try vault.remove("pending-review-claim", key)
                // Purge per-group SKDM skip backoff entries for this reinstalled peer so v2 groups can redistribute immediately.
                try Self.purgeGroupSKDMSkipEntriesInTransaction(vault, peerKey: key)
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
    /// Large-group (>25) auto-accept MUST NEVER downgrade TOFU pinning or clear an active
    /// `"identity-change"` alert (which protects `PeerPaymentProfileStore` locks) for any peer
    /// who has an existing 1:1 thread/history, accepted direct request, pending request,
    /// safety-number verification, or active identity-change alert.
    static func canAutoAcceptLargeGroupIdentityChangeInTransaction(_ vault: MessageVault, peer: UUID) throws -> Bool {
        let peerKey = peer.uuidString.lowercased()
        if try vault.get("identity-verification", peerKey) != nil { return false }
        // Distinguish previously auto-accepted unverified large-group markers (`acceptedUnverifiedMarker`)
        // from unreviewed identity-change alerts so a group-only peer's 2nd reinstall can recover cleanly
        // while keeping `"identity-change"` armed for payment locks until explicit verification.
        if try hasUnreviewedIdentityChangeInTransaction(vault, peerKey: peerKey) { return false }
        if try vault.get("pending-review-claim", peerKey) != nil { return false }
        if try vault.get("thread", peerKey) != nil { return false }
        if try vault.get(MessageRequests.unacceptedRecord, peerKey) != nil { return false }
        if try MessageRequests.isTrustedInTransaction(vault, peer: peer, memoize: false) { return false }
        if try MessageRequests.hasHistoryInTransaction(vault, peer: peer) { return false }
        return true
    }

    /// Establishes a pairwise PQXDH session for Groups v2 SKDM fanout.
    /// In large groups (`> 25` members), automatically accepts identity/device replacement ONLY for
    /// group-only peers with no direct 1:1 thread, direct request, safety-number verification, or
    /// active `"identity-change"` alert.
    func establishGroupPeer(
        peer: UUID, requestID: UUID, response r: ClaimedKeys, autoAcceptUnverifiedChange: Bool = false
    ) throws -> UUID {
        try vault.transaction {
            let bundle = try validatedBundle(peer: peer, requestID: requestID, response: r)
            let fingerprint = try claimFingerprint(peer: peer, response: r)
            let request = requestID.uuidString.lowercased()
            if let saved = try vault.get("key-claim", request) {
                guard saved == fingerprint else { throw Failure.invalidBundle }
                return r.device_id
            }
            let peerKey = peer.uuidString.lowercased()
            let newDeviceData = Data(r.device_id.uuidString.lowercased().utf8)
            let address = try ProtocolAddress(name: peerKey, deviceId: 1)
            let existingDevice = try vault.get("peer-device", peerKey)
            let existingIdentity = try store.identity(for: address, context: context)
            let identityMatches = existingIdentity.map { $0.serialize() == r.identity_key } ?? true
            let deviceMatches = existingDevice.map { $0 == newDeviceData } ?? true
            if try store.loadSession(for: address, context: context) != nil && deviceMatches && identityMatches {
                try vault.put("key-claim", request, fingerprint)
                return r.device_id
            }
            if !deviceMatches || !identityMatches {
                let canAutoAccept = try Self.canAutoAcceptLargeGroupIdentityChangeInTransaction(vault, peer: peer)
                guard autoAcceptUnverifiedChange && canAutoAccept else {
                    throw DurableSignalStore.Failure.identityChanged
                }
                if let existingDevice, existingDevice != newDeviceData {
                    let oldDevice = String(decoding: existingDevice, as: UTF8.self)
                    if UUID(uuidString: oldDevice) != nil {
                        try vault.put("retired-peer-device", peerKey + "/" + oldDevice, Data([1]))
                    }
                }
                try vault.remove("session", peerKey + "/1")
                try vault.remove("identity", peerKey + "/1")
                try vault.remove("peer-device", peerKey)
                try vault.remove("pending-claim", peerKey)
                // Keep `"identity-change"` locked for payments until explicit `setIdentityVerified(true)`.
                try vault.put("identity-change", peerKey, Self.acceptedUnverifiedMarker)
                try vault.remove("pending-review-claim", peerKey)
                try Self.purgeGroupSKDMSkipEntriesInTransaction(vault, peerKey: peerKey)
            }
            try processPreKeyBundle(
                bundle, for: address,
                ourAddress: ProtocolAddress(name: vault.account.uuidString.lowercased(), deviceId: 1),
                sessionStore: store, identityStore: store, context: context)
            try vault.put("peer-device", peerKey, newDeviceData)
            try vault.put("key-claim", request, fingerprint)
            return r.device_id
        }
    }
}
