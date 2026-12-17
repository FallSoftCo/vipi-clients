import Foundation
import LibSignalClient
import VipiCore

struct NotificationEnvelope: Decodable {
    let id: UUID
    let peer: UUID?
    let display_name: String?
    let accepted_at: Double
    let messages: [RoutedMessage.Received]
    var accepted_at_ms: Int64? = nil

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
        checkGrant: () throws -> NotificationGrant?
    ) throws -> (sender: String, body: String, repeated: Bool, immersion: NotificationImmersion?, peer: UUID) {
        guard grant.account == vault.account, peer != grant.account,
            messages.count <= 8, messages.allSatisfy({ !$0.hasGroupContext })
        else { throw MessageVault.Failure.invalidRecord }
        let effectiveNowMs = nowMs ?? Int64(Date().timeIntervalSince1970 * 1000)
        let idKey = id.uuidString.lowercased()
        func checkBase() throws {
            try self.check(grant, vault: vault, device: device, peer: peer, checkGrant: checkGrant)
        }
        try vault.transaction { try checkBase() }
        let core = try MessagingCore(vault: vault, trustRoots: trustRoots)
        guard core.device.id == device.id else { throw MessageVault.Failure.invalidRecord }
        var resolvedPeer = peer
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
                message, account: grant.account, now: effectiveNowMs,
                fallbackAcceptedAtMs: envelopeAcceptedAtMs,
                validate: { senderUUID in
                    try self.check(grant, vault: vault, device: device, peer: senderUUID, checkGrant: checkGrant)
                },
                commitMetadata: {
                    try vault.put("notification-sync", message.id.uuidString.lowercased(), Data([1]))
                })
            if message.id == id {
                if outcome.isReceipt || outcome.droppedBlocked { throw MessageVault.Failure.invalidRecord }
                resolvedPeer = outcome.sender
            }
        }
        guard let targetPeer = resolvedPeer, targetPeer != grant.account else {
            throw MessageVault.Failure.invalidRecord
        }
        let peerKey = targetPeer.uuidString.lowercased()
        return try vault.transaction {
            try self.check(grant, vault: vault, device: device, peer: targetPeer, checkGrant: checkGrant)
            guard let data = try vault.get("incoming", idKey) else {
                throw MessageVault.Failure.invalidRecord
            }
            let saved = try JSONDecoder().decode(StoredChat.self, from: data)
            guard saved.envelope.id == id, saved.envelope.sender == targetPeer,
                saved.envelope.recipient == grant.account
            else {
                throw MessageVault.Failure.invalidRecord
            }
            if let callSignal = saved.callSignal {
                // Silent call signals never enter ConversationHistory; only fresh incoming offers
                // from trusted, non-blocked, non-identity-changed peers produce a call notification.
                guard callSignal.type == .offer,
                    !callSignal.isOfferStale(nowMs: effectiveNowMs),
                    let sdp = callSignal.sdp,
                    SdpAudioPolicy.hasValidDtlsFingerprint(in: sdp),
                    try MessageRequests.isTrustedInTransaction(vault, peer: targetPeer, memoize: true),
                    !(try MessageRequests.isBlockedInTransaction(vault, peer: targetPeer))
                else { throw MessageVault.Failure.invalidRecord }
                let fingerprint = Data(idKey.utf8)
                let repeated = try vault.get("notification-shown", peerKey) == fingerprint
                if !repeated { try vault.put("notification-shown", peerKey, fingerprint) }
                let displaySender = try resolveDisplaySender(vault: vault, peerKey: peerKey)
                return (displaySender, String(localized: "Incoming voice call"), repeated, nil, targetPeer)
            }
            guard try ConversationHistory.isLatestUnread(vault, peer: targetPeer, message: id) else {
                throw MessageVault.Failure.invalidRecord
            }
            // One bounded marker per conversation. Older messages fail the latest-unread check.
            let fingerprint = Data(idKey.utf8)
            let repeated = try vault.get("notification-shown", peerKey) == fingerprint
            if !repeated { try vault.put("notification-shown", peerKey, fingerprint) }
            let trusted = try MessageRequests.isTrustedInTransaction(vault, peer: targetPeer, memoize: true)
            let blocked = try MessageRequests.isBlockedInTransaction(vault, peer: targetPeer)
            if !trusted && !blocked {
                return (
                    String(localized: "Vipi"),
                    String(localized: "New message request"),
                    repeated,
                    nil,
                    targetPeer
                )
            }
            let displaySender = try resolveDisplaySender(vault: vault, peerKey: peerKey)
            let text = NotificationAccess.line(saved.text)
            guard !text.isEmpty else { throw MessageVault.Failure.invalidRecord }
            let immersion = try? NotificationImmersion.plan(
                vault: vault, peer: targetPeer, id: id, original: saved.text)
            return (displaySender, text, repeated, immersion, targetPeer)
        }
    }

    private func resolveDisplaySender(vault: MessageVault, peerKey: String) throws -> String {
        struct ContactName: Decodable { let display_name: String }
        let storedContact = try vault.get("contact", peerKey).flatMap {
            try? JSONDecoder().decode(ContactName.self, from: $0).display_name
        }
        let fallbackName = try vault.get("sealed-sender-name", peerKey).map {
            String(decoding: $0, as: UTF8.self)
        }
        let rawName = storedContact ?? fallbackName ?? display_name ?? String(localized: "New conversation")
        let name = NotificationAccess.line(rawName, limit: 80)
        return name.isEmpty ? String(localized: "New conversation") : name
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
        let idKey = id.uuidString.lowercased()
        func checkMainAppDeviceAndPeer(_ peerID: UUID?) throws {
            guard try vault.get("local", "registered-device") == Data(device.id.uuidString.lowercased().utf8),
                try vault.get("local", "replacement-consent") == nil,
                try vault.get("local", "initialized") != nil
            else { throw MessageVault.Failure.invalidRecord }
            if let peerID {
                let peerKey = peerID.uuidString.lowercased()
                guard try vault.get("blocked", peerKey) == nil,
                    try vault.get("identity-change", peerKey) == nil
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
            if message.id == id {
                if outcome.isReceipt || outcome.droppedBlocked { return nil }
                resolvedPeer = outcome.sender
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
                saved.envelope.id == id, saved.envelope.sender == targetPeer,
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

    private func check(
        _ grant: NotificationGrant, vault: MessageVault, device: DeviceCredential, peer: UUID?,
        checkGrant: () throws -> NotificationGrant?
    ) throws {
        guard try checkGrant() == grant, let consent = try vault.notificationConsent(),
            consent.epoch == grant.epoch, accepted_at >= consent.since,
            try vault.get("local", "registered-device") == Data(device.id.uuidString.lowercased().utf8),
            try vault.get("local", "replacement-consent") == nil,
            try vault.get("local", "initialized") != nil
        else { throw MessageVault.Failure.invalidRecord }
        if let peer {
            let peerKey = peer.uuidString.lowercased()
            guard try vault.get("blocked", peerKey) == nil,
                try vault.get("identity-change", peerKey) == nil
            else { throw MessageVault.Failure.invalidRecord }
        }
    }

    func currentLanguage(
        grant: NotificationGrant, vault: MessageVault, device: DeviceCredential,
        checkGrant: () throws -> NotificationGrant?
    ) throws -> NotificationLanguage? {
        try vault.readTransaction {
            let targetPeer: UUID?
            if let peer {
                targetPeer = peer
            } else if let data = try vault.get("incoming", id.uuidString.lowercased()),
                let saved = try? JSONDecoder().decode(StoredChat.self, from: data)
            {
                targetPeer = saved.envelope.sender
            } else {
                targetPeer = nil
            }
            guard let targetPeer else { throw MessageVault.Failure.invalidRecord }
            try check(grant, vault: vault, device: device, peer: targetPeer, checkGrant: checkGrant)
            guard try ConversationHistory.isLatestUnread(vault, peer: targetPeer, message: id) else {
                throw MessageVault.Failure.invalidRecord
            }
            return try NotificationLanguage.current(vault: vault, peer: targetPeer)
        }
    }
}
