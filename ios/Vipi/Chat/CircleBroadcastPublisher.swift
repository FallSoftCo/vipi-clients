import Foundation
import VipiCore
import os

/// Production E2EE publisher & receiver bridge for Floor `+1` Broadcasts.
///
/// Encrypts broadcast bodies with `BroadcastE2eeCodec` (`VB1\0` + AES-256-GCM) using a random
/// per-broadcast 32-byte key and wraps each recipient's `BroadcastSealedHeader` JSON inside
/// Signal `SealedSender` (`cipher_type = 4`) via `MessagingCore.encryptOpaqueSealed`.
///
/// Publish honesty invariant: when `>= 1` eligible circle recipients exist, the sender's own
/// local card is ingested ONLY after `POST /v1/broadcasts` returns `200 OK`; any error is
/// surfaced via `store.lastSyncError`.
@MainActor
enum CircleBroadcastPublisher {
    private nonisolated static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "broadcasts")

    /// Returns eligible accepted non-blocked peer UUIDs (excluding self and identity-changed peers).
    static func eligiblePeers(for chat: ChatSession) -> [UUID] {
        let selfID = chat.profile?.id
        return chat.acceptedPeers
            .filter { peer in
                peer != selfID
                    && !chat.blockedPeers.contains(peer)
                    && !chat.changedIdentities.contains(peer)
            }
            .sorted { $0.uuidString.lowercased() < $1.uuidString.lowercased() }
    }

    static func makeApiClient(for chat: ChatSession) -> BroadcastsApiClient? {
        if let override = chat.broadcastsApiOverride { return override }
        guard let serviceClient = chat.api as? ServiceClient else { return nil }
        do {
            return try BroadcastsApiClient(
                tokenProvider: ClosureBroadcastsTokenProvider { [weak serviceClient] rejected in
                    guard let serviceClient else {
                        throw BroadcastsApiError(status: 401, code: "sign_in_required")
                    }
                    return try await serviceClient.fetchAccessToken(rejectedToken: rejected)
                },
                endpoint: serviceClient.endpoint,
                protocolClasses: serviceClient.transportProtocolClasses
            )
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            logger.warning("broadcast_api_client_init_failed error=\(errSummary, privacy: .public)")
            return nil
        }
    }

    static func makeDeviceHeaders(for core: MessagingCore) -> BroadcastsDeviceHeaders {
        BroadcastsDeviceHeaders(deviceId: core.device.id, deviceSecret: core.device.secret)
    }

    static func makeVoiceCiphertextDownloader(
        for chat: ChatSession?
    ) -> (@Sendable (MediaPart, URL) async throws -> Void)? {
        guard let mediaTransport = chat?.mediaTransport, let device = chat?.core?.device else {
            return nil
        }
        return { part, destination in
            do {
                _ = try await mediaTransport.download(part, destination: destination, device: device)
            } catch let failure as ServiceFailure where failure.status == 404 {
                throw BroadcastsApiError(status: 404, code: "not_found")
            }
        }
    }

    /// Prepares, E2EE-encrypts, uploads, caches a local playable copy, and publishes a voice
    /// postcard broadcast. Refuses to publish keyless local-only payloads when eligible peers exist.
    static func publishVoicePostcardMedia(
        sourceURL: URL,
        durationMs: Int64,
        waveform: [Int],
        chat: ChatSession?,
        store: BroadcastsLocalStore,
        selfId: String? = nil,
        selfName: String? = nil
    ) async {
        defer { try? FileManager.default.removeItem(at: sourceURL) }
        let clampedMs = min(max(durationMs, 1_000), BroadcastsPolicy.maxVoicePostcardDurationMs)
        let fallbackWave = waveform.isEmpty ? [24, 48, 36] : waveform
        let samples = Array(fallbackWave.prefix(BroadcastsPolicy.maxVoiceWaveformSamples))
        let resolvedSelfId = selfId ?? chat?.profile?.id.uuidString.lowercased() ?? store.selfUserId
        let resolvedSelfName = selfName ?? chat?.profile?.display_name ?? store.selfDisplayName
        do {
            var blobId = UUID().uuidString.lowercased()
            let shaHex: String
            var mediaKeyB64: String?
            var mediaAttachmentId: String?
            var mediaPlaintextBytes: Int64?
            if let chat,
                let account = chat.profile?.id,
                let core = chat.core,
                let bytes = chat.mediaTransport
            {
                let repo = try AttachmentRepository(account: account)
                let manifest = try await repo.prepare(source: sourceURL, kind: .voice)
                defer { repo.discardPrepared(manifest) }
                try await repo.ensureUploaded(manifest, api: chat.api, bytes: bytes, device: core.device)
                blobId = manifest.original.blobID.lowercased()
                _ = try BroadcastVoicePostcardPlayer.persistPlayableCopy(from: sourceURL, mediaBlobId: blobId)
                shaHex = manifest.original.ciphertextSHA256.lowercased()
                mediaKeyB64 = BroadcastsPolicy.encodeBase64(manifest.key)
                mediaAttachmentId = manifest.id.lowercased()
                mediaPlaintextBytes = Int64(manifest.original.plaintextBytes)
            } else if let chat, !eligiblePeers(for: chat).isEmpty {
                store.setLastSyncError("broadcast_transport_unavailable")
                return
            } else {
                shaHex = try BroadcastVoicePostcardPlayer.persistPlayableCopy(from: sourceURL, mediaBlobId: blobId)
            }
            let content = BroadcastInnerContent.voicePostcard(
                VoicePostcardPayload(
                    mediaBlobId: blobId,
                    mediaSha256: shaHex,
                    mimeType: "audio/mp4",
                    durationMs: clampedMs,
                    waveformSamples: samples,
                    transcriptHint: nil,
                    mediaKeyB64: mediaKeyB64,
                    mediaAttachmentId: mediaAttachmentId,
                    mediaPlaintextBytes: mediaPlaintextBytes
                )
            )
            await publish(
                content: content, chat: chat, store: store, selfId: resolvedSelfId, selfName: resolvedSelfName
            )
        } catch {
            store.setLastSyncError("voice_postcard_upload_failed")
        }
    }

    private static func canUseSession(_ chat: ChatSession) -> Bool {
        chat.ready && !chat.closed && !chat.isGuestAccount
            && !chat.needsReauthentication && !chat.needsDeviceReplacement
    }

    private static func ingestWithoutSession(
        content: BroadcastInnerContent,
        store: BroadcastsLocalStore,
        selfId: String,
        selfName: String
    ) -> Bool {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1_000)
        let envelope = BroadcastInnerEnvelope(
            broadcastId: UUID().uuidString.lowercased(),
            sentAtMs: nowMs,
            expiresAtMs: nowMs + Int64(BroadcastsPolicy.defaultTtlSeconds) * 1_000,
            audienceSubsetId: "circle.close",
            keyEpoch: 1,
            content: content
        )
        let ok = store.ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId: selfId,
                senderDisplayName: selfName,
                envelope: envelope,
                receivedAtMs: nowMs,
                isSeen: true
            ),
            nowMs: nowMs
        )
        if !ok { store.setLastSyncError("broadcast_invalid") }
        return ok
    }

    private static func sealHeaderForPeer(
        _ peer: UUID,
        headerData: Data,
        chat: ChatSession,
        core: MessagingCore,
        vault: MessageVault,
        nowMs: Int64,
        certNowMs: Int64
    ) async throws -> BroadcastRecipientWireTarget? {
        try await chat.establish(peer)
        let coreBox = VaultWorkBox(core)
        return try await chat.runSyncVaultWork { isCurrent in
            guard isCurrent() else { throw CancellationError() }
            let peerKey = peer.uuidString.lowercased()
            let deviceData = try vault.readTransaction { try vault.get("peer-device", peerKey) }
            guard let deviceData,
                let recipientDevice = UUID(uuidString: String(decoding: deviceData, as: UTF8.self))
            else {
                return nil
            }
            guard
                let sealed = try coreBox.value.encryptOpaqueSealed(
                    headerData, for: peer, now: nowMs, certNow: certNowMs
                )
            else {
                return nil
            }
            return BroadcastRecipientWireTarget(
                recipientId: peerKey,
                recipientDeviceId: recipientDevice.uuidString.lowercased(),
                sealedHeader: sealed
            )
        }
    }

    private static func wrapHeadersForPeers(
        peers: [UUID],
        broadcastId: String,
        keyB64: String,
        senderName: String?,
        chat: ChatSession,
        core: MessagingCore,
        vault: MessageVault,
        nowMs: Int64,
        certNowMs: Int64
    ) async throws -> [BroadcastRecipientWireTarget] {
        guard !peers.isEmpty else { return [] }
        try await chat.ensureSenderCertificate(core)
        let headerData = BroadcastSealedHeader(
            broadcastId: broadcastId,
            keyB64: keyB64,
            senderName: senderName
        ).encodeJson()
        var targets: [BroadcastRecipientWireTarget] = []
        var firstError: Error?
        for peer in peers where !chat.blockedPeers.contains(peer) && !chat.changedIdentities.contains(peer) {
            do {
                if let target = try await sealHeaderForPeer(
                    peer,
                    headerData: headerData,
                    chat: chat,
                    core: core,
                    vault: vault,
                    nowMs: nowMs,
                    certNowMs: certNowMs
                ) {
                    targets.append(target)
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                if firstError == nil { firstError = error }
                let errSummary = MessageVault.nonPIILogDescription(error)
                logger.warning("broadcast_seal_peer_failed error=\(errSummary, privacy: .public)")
            }
        }
        if targets.isEmpty, let firstError { throw firstError }
        if targets.isEmpty { throw BroadcastsApiError(status: 503, code: "broadcast_recipients_unavailable") }
        return targets
    }

    private static func recordPublishFailure(_ error: Error, on store: BroadcastsLocalStore) -> Bool {
        if error is CancellationError { return false }
        if let apiError = error as? BroadcastsApiError {
            store.setLastSyncError(apiError.code)
        } else if let serviceError = error as? ServiceFailure {
            store.setLastSyncError(serviceError.code)
        } else {
            store.setLastSyncError("broadcast_publish_failed")
            let errSummary = MessageVault.nonPIILogDescription(error)
            logger.warning("broadcast_publish_failed error=\(errSummary, privacy: .public)")
        }
        return false
    }

    static func mediaBlobId(for content: BroadcastInnerContent) -> String? {
        switch content {
        case .voicePostcard(let payload):
            return payload.mediaBlobId.lowercased()
        case .circleMoment(let payload):
            return payload.mediaBlobId.lowercased()
        default:
            return nil
        }
    }

    /// Publishes `content` to all eligible accepted non-blocked circle peers via `POST /v1/broadcasts`.
    /// Returns `true` when the broadcast was published (or ingested locally because there are `0`
    /// eligible friends yet), and `false` if publishing failed (error stored in `store.lastSyncError`).
    @discardableResult
    static func publish(
        content: BroadcastInnerContent,
        chat: ChatSession?,
        store: BroadcastsLocalStore,
        selfId: String? = nil,
        selfName: String? = nil
    ) async -> Bool {
        let resolvedSelfId = selfId ?? chat?.profile?.id.uuidString.lowercased() ?? store.selfUserId
        let resolvedSelfName = selfName ?? chat?.profile?.display_name ?? store.selfDisplayName
        guard let chat else {
            return ingestWithoutSession(
                content: content, store: store, selfId: resolvedSelfId, selfName: resolvedSelfName)
        }
        guard canUseSession(chat), let core = chat.core, let vault = chat.vault else {
            store.setLastSyncError("broadcast_not_ready")
            return false
        }
        let peers = eligiblePeers(for: chat)
        let nowMs = chat.now
        let certNowMs = chat.certValidationNow
        let mediaBlobId = Self.mediaBlobId(for: content)
        do {
            _ = try await store.publishEncryptedBroadcast(
                content: content,
                apiClient: makeApiClient(for: chat),
                device: makeDeviceHeaders(for: core),
                selfUserIdOverride: resolvedSelfId,
                selfDisplayNameOverride: resolvedSelfName,
                mediaBlobId: mediaBlobId,
                nowMs: nowMs
            ) { broadcastId, keyB64, senderName in
                try await wrapHeadersForPeers(
                    peers: peers,
                    broadcastId: broadcastId,
                    keyB64: keyB64,
                    senderName: senderName,
                    chat: chat,
                    core: core,
                    vault: vault,
                    nowMs: nowMs,
                    certNowMs: certNowMs
                )
            }
            return true
        } catch {
            return recordPublishFailure(error, on: store)
        }
    }

    /// Pulls pending broadcasts from `GET /v1/broadcasts`, decrypts Signal `SealedSender` headers
    /// + `BroadcastE2eeCodec` payloads off `@MainActor`, ingests valid records, and ACKs deliveries.
    @discardableResult
    static func sync(
        chat: ChatSession?,
        store: BroadcastsLocalStore,
        force: Bool = false
    ) async -> Int {
        guard let chat, canUseSession(chat), let core = chat.core else { return 0 }
        guard store.shouldSyncFromServer(force: force), !store.isSyncing else { return 0 }
        guard let apiClient = makeApiClient(for: chat) else { return 0 }

        let nowMs = chat.now
        let certNowMs = chat.certValidationNow
        let blockedSnapshot = chat.blockedPeers
        let changedSnapshot = chat.changedIdentities
        let contactsByKey: [String: String] = Dictionary(
            uniqueKeysWithValues: chat.contacts.map { key, profile in
                let label = profile.display_name.isEmpty ? profile.username : profile.display_name
                return (key.uuidString.lowercased(), label)
            }
        )
        let coreBox = VaultWorkBox(core)
        let runner = chat.vaultWork
        let generation = runner.currentGeneration

        do {
            return try await store.syncFromServerAsync(
                apiClient: apiClient,
                device: makeDeviceHeaders(for: core),
                decryptor: { item, receivedNowMs in
                    await decryptWireItem(
                        item,
                        receivedNowMs: receivedNowMs,
                        certNowMs: certNowMs,
                        blockedSnapshot: blockedSnapshot,
                        changedSnapshot: changedSnapshot,
                        contactsByKey: contactsByKey,
                        coreBox: coreBox,
                        runner: runner,
                        generation: generation
                    )
                },
                ackConsumed: true,
                nowMs: nowMs
            )
        } catch is CancellationError {
            return 0
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            logger.warning("broadcast_sync_failed error=\(errSummary, privacy: .public)")
            return 0
        }
    }

    private nonisolated static func decryptWireItem(
        _ item: BroadcastWireItem,
        receivedNowMs: Int64,
        certNowMs: Int64,
        blockedSnapshot: Set<UUID>,
        changedSnapshot: Set<UUID>,
        contactsByKey: [String: String],
        coreBox: VaultWorkBox<MessagingCore>,
        runner: VaultWorkRunner,
        generation: Int
    ) async -> DecryptedBroadcastRecord? {
        guard let sealedHeader = item.sealedHeader else { return nil }
        let certTime = MessagingCore.resolveCertValidationTimeMs(
            now: certNowMs,
            stampedAtMs: item.createdAtMs,
            maxAgeMs: MessagingCore.pendingCertMaxAgeMs
        )
        let decryptedPair: (sender: UUID, plaintext: Data)?
        do {
            decryptedPair = try await runner.run(expectedGeneration: generation) {
                guard !Task.isCancelled, !runner.isClosed, runner.currentGeneration == generation else {
                    return nil
                }
                return try coreBox.value.decryptOpaqueSealed(
                    sealedHeader,
                    now: certTime,
                    isBlocked: { blockedSnapshot.contains($0) || changedSnapshot.contains($0) }
                )
            }
        } catch {
            let errSummary = MessageVault.nonPIILogDescription(error)
            logger.warning("broadcast_header_decrypt_failed error=\(errSummary, privacy: .public)")
            return nil
        }
        guard let decryptedPair else { return nil }
        let senderKey = decryptedPair.sender.uuidString.lowercased()
        guard let header = BroadcastSealedHeader.decodeJson(decryptedPair.plaintext),
            header.broadcastId == item.broadcastId.lowercased(),
            let contentKey = header.keyData,
            let envelopeData = BroadcastE2eeCodec.decrypt(
                ciphertext: item.ciphertext, broadcastId: item.broadcastId, key: contentKey),
            let envelopeJson = String(data: envelopeData, encoding: .utf8),
            case .ok(let envelope) = BroadcastsInnerCodec.decodeInnerEnvelopeJson(envelopeJson),
            envelope.broadcastId.lowercased() == item.broadcastId.lowercased()
        else {
            return nil
        }
        let resolvedName = resolveSenderName(
            senderKey: senderKey,
            headerName: header.senderName,
            contactsByKey: contactsByKey
        )
        return DecryptedBroadcastRecord(
            authenticatedSenderId: senderKey,
            senderDisplayName: resolvedName,
            envelope: envelope,
            receivedAtMs: receivedNowMs,
            isSeen: false
        )
    }

    private nonisolated static func resolveSenderName(
        senderKey: String,
        headerName: String?,
        contactsByKey: [String: String]
    ) -> String {
        if let local = contactsByKey[senderKey]?.trimmingCharacters(in: .whitespacesAndNewlines), !local.isEmpty {
            return local
        }
        if let headerName, !headerName.isEmpty {
            return headerName
        }
        return String(senderKey.prefix(8))
    }

    /// Sends a private 1:1 DM reply stub from a Broadcast card, triggers `chat.synchronize()`,
    /// and clears the pending stub once enqueued.
    @MainActor
    static func dispatchPrivateDmReply(
        peerId: String,
        stub: BroadcastDmReplyStub,
        chat: ChatSession?,
        store: BroadcastsLocalStore,
        onOpenPeer: ((UUID) -> Void)? = nil
    ) {
        guard let uuid = SpatialShellProjection.resolvePeerUUID(peerId, chat: chat) else { return }
        let cleanReply = stub.replyText.trimmingCharacters(in: .whitespacesAndNewlines)
        if let chat, !cleanReply.isEmpty {
            let rawExcerpt = stub.previewSnippet.trimmingCharacters(in: .whitespacesAndNewlines)
            let excerpt = rawExcerpt.isEmpty ? "Broadcast" : String(rawExcerpt.prefix(120))
            let replyFeature = ChatFeatures.Reply(
                message_id: UUID(uuidString: stub.broadcastId) ?? UUID(),
                sender_id: uuid,
                kind: "text",
                excerpt: excerpt
            )
            if (try? chat.send(
                cleanReply,
                peer: uuid,
                features: replyFeature.valid ? ChatFeatures(reply: replyFeature) : nil
            )) != nil {
                Task { await chat.synchronize() }
                store.markDmReplyStubDispatched(stub.broadcastId)
            }
        }
        onOpenPeer?(uuid)
    }
}
