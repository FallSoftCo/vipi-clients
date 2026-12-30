import Foundation
import Observation
import VipiCore

/// Decryption boundary authenticating an opaque `BroadcastWireItem` via Signal `SenderKeyStore`.
public typealias BroadcastPayloadDecryptor = @Sendable (BroadcastWireItem, Int64) -> DecryptedBroadcastRecord?

/// Encryption boundary sealing an inner `BroadcastInnerEnvelope` JSON into Sender-Key ciphertext.
public typealias BroadcastPayloadEncryptor = @Sendable (String, String, Int?) -> Data

private struct PersistedBroadcastEntry: Codable {
    let senderId: String
    let senderName: String
    let avatarRef: String?
    let mirrorPoseId: String?
    let receivedAtMs: Int64
    let isSeen: Bool
    let envelopeJson: String
}

private struct PersistedBroadcastList: Codable {
    let records: [PersistedBroadcastEntry]
}

private struct PersistedKeepsakeCounts: Codable {
    let morning: Int
    let goodnight: Int
}

private struct PersistedRitualKeepsakes: Codable {
    let optedIn: Bool
    let counts: [String: PersistedKeepsakeCounts]
}

@MainActor
private final class WeakBroadcastsStoreBox {
    weak var store: BroadcastsLocalStore?

    init(_ store: BroadcastsLocalStore) {
        self.store = store
    }
}

/// Ephemeral local state & persistence coordinator for Floor `+1 Broadcasts & Daily Rituals`.
///
/// Security & privacy invariants:
/// - Wraps pure-core `BroadcastsLocalState`, `BroadcastsDeckEngine`, and `BroadcastsInnerCodec`.
/// - Enforces strict `<= 24h` TTL eviction (`purgeExpired`) on load, on every fetch/publish, and on
///   clock ticks so expired broadcasts, DM reply stubs, and widget items never linger on disk.
/// - Excludes local storage from iCloud backups (`isExcludedFromBackup = true`) and writes ONLY
///   sanitized zero-vault-key `WidgetBroadcastSnapshot` JSON (`contains_vault_key_material: false`)
///   to `UserDefaults`.
/// - Registers live instances weakly so `wipeAllLocalData` atomically wipes both in-memory state
///   and all persisted files/defaults on account deletion with zero residue.
@MainActor
@Observable
public final class BroadcastsLocalStore {
    public static let directoryName = "Broadcasts"
    public static let widgetSnapshotDefaultsKey = "vipi.broadcasts.widget.snapshot.v1"
    private static let kindPayloads = "broadcast-payload"
    private static let kindKeepsakes = "ritual-keepsake"
    private static let kindWidget = "broadcast-widget-snapshot"
    private static var liveStores: [WeakBroadcastsStoreBox] = []

    private let baseDirectory: URL
    private let defaults: UserDefaults
    public let selfUserId: String
    public let selfDisplayName: String
    private let timeZoneProvider: () -> TimeZone
    private let clockMs: () -> Int64

    public private(set) var localState = BroadcastsLocalState()
    public var diegeticRitualState = DiegeticRitualPersistedState()
    public private(set) var lastSyncError: String?
    public private(set) var isSyncing = false
    public private(set) var lastServerSyncUptime: TimeInterval = 0
    public static let routineSyncCooldownSeconds: TimeInterval = 15.0

    public func setLastSyncError(_ message: String?) {
        lastSyncError = message
    }

    public func shouldSyncFromServer(
        force: Bool,
        nowUptime: TimeInterval = ProcessInfo.processInfo.systemUptime,
        cooldown: TimeInterval = BroadcastsLocalStore.routineSyncCooldownSeconds
    ) -> Bool {
        if force { return true }
        if lastServerSyncUptime <= 0 || nowUptime < lastServerSyncUptime { return true }
        return (nowUptime - lastServerSyncUptime) >= cooldown
    }

    public var storeDirectoryURL: URL {
        baseDirectory.appendingPathComponent(Self.directoryName, isDirectory: true)
    }

    public init(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard,
        selfUserId: String = "self",
        selfDisplayName: String = "You",
        timeZoneProvider: @escaping () -> TimeZone = { .current },
        clockMs: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1_000) }
    ) {
        self.baseDirectory = baseDirectory
        self.defaults = defaults
        self.selfUserId = selfUserId
        self.selfDisplayName = selfDisplayName
        self.timeZoneProvider = timeZoneProvider
        self.clockMs = clockMs
        Self.registerInstance(self)
        loadFromDisk()
    }

    public func fileURL(forVaultKind kind: String) -> URL {
        storeDirectoryURL.appendingPathComponent("\(kind).json", isDirectory: false)
    }

    /// Rebuilds the chronological Floor `+1` card deck after evicting expired items at `nowMs`.
    public func currentDeck(
        nowMs: Int64? = nil,
        untrustedPeerIds: Set<String> = []
    ) -> BroadcastDeckResult {
        let now = nowMs ?? clockMs()
        purgeExpiredIfNeeded(nowMs: now)
        return BroadcastsDeckEngine.buildBroadcastDeck(
            records: Array(localState.activePayloads.values),
            nowMs: now,
            localZoneId: timeZoneProvider().identifier,
            blockedPeerIds: localState.blockedPeerIds,
            untrustedPeerIds: untrustedPeerIds,
            peerTimezoneHints: localState.peerTimezoneHints,
            selfUserId: selfUserId
        )
    }

    /// Explicitly purges all `>= 24h` / expired broadcasts, DM reply stubs, widget cards,
    /// and expired/orphaned voice postcard `.m4a` cache files.
    @discardableResult
    public func purgeExpired(nowMs: Int64? = nil) -> BroadcastsLocalState {
        let now = nowMs ?? clockMs()
        let purged = localState.purgeExpired(nowMs: now)
        if purged != localState {
            localState = purged
            persistAll(nowMs: now)
        }
        sweepOrphanedVoiceFiles(activePayloads: localState.activePayloads)
        return localState
    }

    private func sweepOrphanedVoiceFiles(activePayloads: [String: DecryptedBroadcastRecord]) {
        let voiceDir = storeDirectoryURL.appendingPathComponent("voice", isDirectory: true)
        let fm = FileManager.default
        guard fm.fileExists(atPath: voiceDir.path),
            let contents = try? fm.contentsOfDirectory(
                at: voiceDir, includingPropertiesForKeys: nil, options: [.skipsHiddenFiles])
        else { return }
        var activeBlobIds = Set<String>()
        for rec in activePayloads.values {
            if case .voicePostcard(let postcard) = rec.envelope.content,
                let canonical = BroadcastsPolicy.canonicalUuid(postcard.mediaBlobId)
            {
                activeBlobIds.insert(canonical)
            }
        }
        for fileURL in contents where fileURL.pathExtension.lowercased() == "m4a" {
            let stem = fileURL.deletingPathExtension().lastPathComponent.lowercased()
            if !activeBlobIds.contains(stem) {
                try? fm.removeItem(at: fileURL)
            }
        }
    }

    private func purgeExpiredIfNeeded(nowMs: Int64) {
        let hasExpiredPayload = localState.activePayloads.values.contains { nowMs >= $0.envelope.expiresAtMs }
        let hasExpiredStub = localState.pendingDmReplyStubs.values.contains { nowMs >= $0.broadcastExpiresAtMs }
        let hasExpiredWidget = localState.widgetSnapshot?.items.contains { nowMs >= $0.expiresAtMs } ?? false
        if hasExpiredPayload || hasExpiredStub || hasExpiredWidget {
            purgeExpired(nowMs: nowMs)
        }
    }

    public func setRitualKeepsakesOptIn(_ optedIn: Bool, nowMs: Int64? = nil) {
        let now = nowMs ?? clockMs()
        let nextKeepsakes =
            optedIn
            ? RitualKeepsakeLedger(
                optedIn: true,
                countsByPeer: localState.ritualKeepsakes.countsByPeer,
                seenBroadcastIdsByPeer: localState.ritualKeepsakes.seenBroadcastIdsByPeer
            )
            : RitualKeepsakeLedger(optedIn: false)
        localState = rebuildState(ritualKeepsakes: nextKeepsakes)
        persistAll(nowMs: now)
    }

    public func registerPeerTimezone(peerId: String, zoneId: String?, revisionMs: Int64? = nil) {
        localState = localState.withPeerTimezone(
            peerId: peerId,
            zoneId: zoneId,
            revisionMs: revisionMs ?? clockMs()
        )
    }

    public func registerPeerSenderKeyDistribution(
        peerId: String,
        distributionId: String? = nil,
        circleSlot: Int? = nil
    ) {
        let trimmed = peerId.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        let distHash = BroadcastsPolicy.distributionHash(
            distributionId: distributionId,
            circleSlot: circleSlot
        )
        var nextDists = localState.peerSenderKeyDistributions
        var set = nextDists[trimmed] ?? []
        set.insert(distHash)
        nextDists[trimmed] = set
        localState = rebuildState(peerSenderKeyDistributions: nextDists)
    }

    public func configureCircleSlot(
        circleSlot: Int,
        distributionId: String,
        keyEpoch: Int,
        memberPeerIds: Set<String>,
        nowMs: Int64? = nil
    ) {
        guard (BroadcastsPolicy.minCircleSlot...BroadcastsPolicy.maxCircleSlot).contains(circleSlot),
            BroadcastsPolicy.isValidDistributionId(distributionId),
            keyEpoch >= 1
        else {
            return
        }
        var cleanMembers = memberPeerIds
        cleanMembers.remove(selfUserId)
        var nextSlots = localState.circleSlots
        nextSlots[circleSlot] = CircleSlotKeyState(
            circleSlot: circleSlot,
            distributionId: distributionId,
            keyEpoch: keyEpoch,
            memberPeerIds: cleanMembers,
            needsKeyRotation: false
        )
        localState = rebuildState(circleSlots: nextSlots)
        persistAll(nowMs: nowMs ?? clockMs())
    }

    /// Ingests an authenticated `DecryptedBroadcastRecord` after strict TTL & schema checks.
    @discardableResult
    public func ingestDecryptedRecord(
        _ record: DecryptedBroadcastRecord,
        nowMs: Int64? = nil
    ) -> Bool {
        let now = nowMs ?? clockMs()
        if now >= record.envelope.expiresAtMs {
            purgeExpiredIfNeeded(nowMs: now)
            return false
        }
        if localState.blockedPeerIds.contains(record.authenticatedSenderId) {
            return false
        }
        let validatedEnv: BroadcastInnerEnvelope
        switch BroadcastsInnerCodec.validateEnvelope(record.envelope) {
        case .err:
            return false
        case .ok(let env):
            validatedEnv = env
        }
        let cleanRecord = DecryptedBroadcastRecord(
            authenticatedSenderId: record.authenticatedSenderId,
            senderDisplayName: record.senderDisplayName,
            senderAvatarRef: record.senderAvatarRef,
            senderMirrorPoseId: record.senderMirrorPoseId,
            envelope: validatedEnv,
            receivedAtMs: record.receivedAtMs,
            isSeen: record.isSeen
        )
        var nextPayloads = localState.activePayloads.filter { now < $0.value.envelope.expiresAtMs }
        nextPayloads[validatedEnv.broadcastId] = cleanRecord

        var nextKeepsakes = localState.ritualKeepsakes
        if case .greetingRitual(let greeting) = validatedEnv.content,
            record.authenticatedSenderId != selfUserId
        {
            nextKeepsakes = nextKeepsakes.recordRitual(
                peerId: record.authenticatedSenderId,
                broadcastId: validatedEnv.broadcastId,
                kind: greeting.ritualKind
            )
        }
        let nextWidget = BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
            records: Array(nextPayloads.values),
            nowMs: now,
            blockedPeerIds: localState.blockedPeerIds
        )
        localState = rebuildState(
            activePayloads: nextPayloads,
            ritualKeepsakes: nextKeepsakes,
            widgetSnapshot: nextWidget
        ).purgeExpired(nowMs: now)
        persistAll(nowMs: now)
        return true
    }

    /// Pulls pending broadcasts from `GET /v1/broadcasts`, authenticates `distribution_hash`,
    /// decrypts unexpired items, evicts stale items, and ACKs processed deliveries via
    /// `POST /v1/broadcasts/ack`.
    public func syncFromServer(
        apiClient: BroadcastsApiClient,
        device: BroadcastsDeviceHeaders,
        decryptor: BroadcastPayloadDecryptor,
        ackConsumed: Bool = true,
        nowMs: Int64? = nil
    ) async throws -> Int {
        try await syncFromServerAsync(
            apiClient: apiClient,
            device: device,
            decryptor: { item, now in decryptor(item, now) },
            ackConsumed: ackConsumed,
            nowMs: nowMs
        )
    }

    /// Async-decryptor variant of `syncFromServer` allowing callers to run Signal `SealedSender`
    /// decryption off `@MainActor` (e.g. via `ChatSession.runSyncVaultWork`).
    public func syncFromServerAsync(
        apiClient: BroadcastsApiClient,
        device: BroadcastsDeviceHeaders,
        decryptor: @Sendable (BroadcastWireItem, Int64) async -> DecryptedBroadcastRecord?,
        ackConsumed: Bool = true,
        nowMs: Int64? = nil
    ) async throws -> Int {
        let now = nowMs ?? clockMs()
        isSyncing = true
        lastSyncError = nil
        defer { isSyncing = false }
        do {
            purgeExpired(nowMs: now)
            let wireItems = try await apiClient.fetchAllPendingBroadcasts(device: device)
            var ackCandidates: [String] = []
            var ingestedCount = 0
            for item in wireItems {
                if now >= item.expiresAtMs {
                    ackCandidates.append(item.broadcastId)
                    continue
                }
                if let slot = item.circleSlot,
                    let expected = localState.circleSlots[slot]?.distributionHash,
                    expected != item.distributionHash
                {
                    continue
                }
                if let decrypted = await decryptor(item, now) {
                    if decrypted.envelope.broadcastId.lowercased() != item.broadcastId.lowercased() {
                        continue
                    }
                    if let allowed = localState.peerSenderKeyDistributions[decrypted.authenticatedSenderId],
                        !allowed.contains(item.distributionHash)
                    {
                        continue
                    }
                    if ingestDecryptedRecord(decrypted, nowMs: now) {
                        ingestedCount += 1
                    }
                    ackCandidates.append(item.broadcastId)
                }
            }
            if ackConsumed && !ackCandidates.isEmpty {
                var idx = 0
                while idx < ackCandidates.count {
                    let end = min(idx + BroadcastsPolicy.maxAckBatch, ackCandidates.count)
                    _ = try await apiClient.ackBroadcasts(Array(ackCandidates[idx..<end]), device: device)
                    idx = end
                }
            }
            lastServerSyncUptime = ProcessInfo.processInfo.systemUptime
            return ingestedCount
        } catch let apiError as BroadcastsApiError {
            lastSyncError = apiError.code
            throw apiError
        }
    }

    /// Handles `410 Gone` by immediately evicting the expired broadcast locally.
    public func evictGoneBroadcast(_ broadcastId: String, nowMs: Int64? = nil) {
        let now = nowMs ?? clockMs()
        guard localState.activePayloads[broadcastId] != nil else { return }
        var remaining = localState.activePayloads
        remaining.removeValue(forKey: broadcastId)
        let remainingStubs = localState.pendingDmReplyStubs.filter { $0.value.broadcastId != broadcastId }
        let nextWidget = BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
            records: Array(remaining.values),
            nowMs: now,
            blockedPeerIds: localState.blockedPeerIds
        )
        localState = rebuildState(
            activePayloads: remaining,
            widgetSnapshot: nextWidget,
            pendingDmReplyStubs: remainingStubs
        )
        persistAll(nowMs: now)
    }

    public func markBroadcastSeen(_ broadcastId: String, nowMs: Int64? = nil) {
        guard let current = localState.activePayloads[broadcastId], !current.isSeen else { return }
        let now = nowMs ?? clockMs()
        var nextPayloads = localState.activePayloads
        nextPayloads[broadcastId] = DecryptedBroadcastRecord(
            authenticatedSenderId: current.authenticatedSenderId,
            senderDisplayName: current.senderDisplayName,
            senderAvatarRef: current.senderAvatarRef,
            senderMirrorPoseId: current.senderMirrorPoseId,
            envelope: current.envelope,
            receivedAtMs: current.receivedAtMs,
            isSeen: true
        )
        localState = rebuildState(activePayloads: nextPayloads)
        persistAll(nowMs: now)
    }

    /// Deterministically sanitizes and caps a Status Note draft at `<= 60` grapheme clusters.
    public func sanitizeStatusDraft(_ rawText: String) -> (text: String, graphemeCount: Int) {
        let truncated = BroadcastsInnerCodec.truncateStatusNote(rawText)
        return (truncated, BroadcastGraphemes.count(truncated))
    }

    /// Publishes an encrypted personal-circle broadcast (`silent = true`, `ttl <= 24h`).
    public func publishBroadcast(
        content: BroadcastInnerContent,
        recipients: [BroadcastRecipientWireTarget],
        apiClient: BroadcastsApiClient,
        device: BroadcastsDeviceHeaders,
        encryptor: BroadcastPayloadEncryptor,
        audienceSubsetId: String = "circle.close",
        circleSlot: Int = 0,
        keyEpoch: Int = 1,
        ttlSeconds: Int = BroadcastsPolicy.defaultTtlSeconds,
        mediaBlobId: String? = nil,
        nowMs: Int64? = nil
    ) async throws -> BroadcastSendReceipt {
        let now = nowMs ?? clockMs()
        guard let clampedTtl = BroadcastsPolicy.clampTtlSeconds(ttlSeconds) else {
            throw BroadcastsApiError(status: 400, code: "invalid_broadcast_ttl")
        }
        let bid = UUID().uuidString.lowercased()
        let envelope = BroadcastInnerEnvelope(
            broadcastId: bid,
            sentAtMs: now,
            expiresAtMs: now + Int64(clampedTtl) * 1_000,
            audienceSubsetId: audienceSubsetId,
            keyEpoch: keyEpoch,
            content: content
        )
        let validEnv: BroadcastInnerEnvelope
        switch BroadcastsInnerCodec.validateEnvelope(envelope) {
        case .err(let code):
            throw BroadcastsApiError(status: 400, code: code)
        case .ok(let validated):
            validEnv = validated
        }
        let innerJson = BroadcastsInnerCodec.encodeInnerEnvelopeJson(validEnv)
        var ciphertext = encryptor(innerJson, audienceSubsetId, circleSlot)
        if ciphertext.count < BroadcastsPolicy.minCiphertextBytes {
            ciphertext.append(
                Data(repeating: 0, count: BroadcastsPolicy.minCiphertextBytes - ciphertext.count)
            )
        }
        let receipt = try await apiClient.buildAndSendBroadcast(
            broadcastId: validEnv.broadcastId,
            ciphertext: ciphertext,
            recipients: recipients,
            actorId: selfUserId,
            actorDevice: device,
            distributionId: audienceSubsetId,
            circleSlot: circleSlot,
            kind: validEnv.content.wireType,
            mediaBlobId: mediaBlobId,
            ttlSeconds: clampedTtl
        )
        let effectiveEnv = BroadcastInnerEnvelope(
            version: validEnv.version,
            broadcastId: validEnv.broadcastId,
            sentAtMs: validEnv.sentAtMs,
            expiresAtMs: min(validEnv.expiresAtMs, receipt.expiresAtMs),
            audienceSubsetId: validEnv.audienceSubsetId,
            keyEpoch: validEnv.keyEpoch,
            content: validEnv.content
        )
        _ = ingestDecryptedRecord(
            DecryptedBroadcastRecord(
                authenticatedSenderId: selfUserId,
                senderDisplayName: selfDisplayName,
                envelope: effectiveEnv,
                receivedAtMs: now,
                isSeen: true
            ),
            nowMs: now
        )
        return receipt
    }

    /// Encrypts an inner broadcast envelope using `BroadcastE2eeCodec` (`VB1\0` + AES-256-GCM),
    /// asks `wrapRecipients` to seal the per-recipient `BroadcastSealedHeader` JSON with Signal
    /// `SealedSender`, submits `POST /v1/broadcasts`, and ONLY ingests the sender's local copy
    /// after `200 OK` (or immediately when there are 0 eligible circle recipients).
    @discardableResult
    public func publishEncryptedBroadcast(
        content: BroadcastInnerContent,
        apiClient: BroadcastsApiClient?,
        device: BroadcastsDeviceHeaders?,
        selfUserIdOverride: String? = nil,
        selfDisplayNameOverride: String? = nil,
        audienceSubsetId: String = "circle.close",
        circleSlot: Int = 0,
        keyEpoch: Int = 1,
        ttlSeconds: Int = BroadcastsPolicy.defaultTtlSeconds,
        mediaBlobId: String? = nil,
        nowMs: Int64? = nil,
        wrapRecipients: (
            _ broadcastId: String,
            _ keyB64: String,
            _ senderName: String?
        ) async throws -> [BroadcastRecipientWireTarget]
    ) async throws -> BroadcastSendReceipt? {
        let now = nowMs ?? clockMs()
        lastSyncError = nil
        guard let clampedTtl = BroadcastsPolicy.clampTtlSeconds(ttlSeconds) else {
            let err = BroadcastsApiError(status: 400, code: "invalid_broadcast_ttl")
            lastSyncError = err.code
            throw err
        }
        let effectiveSelfId = selfUserIdOverride ?? selfUserId
        let effectiveSelfName = selfDisplayNameOverride ?? selfDisplayName
        let bid = UUID().uuidString.lowercased()
        let envelope = BroadcastInnerEnvelope(
            broadcastId: bid,
            sentAtMs: now,
            expiresAtMs: now + Int64(clampedTtl) * 1_000,
            audienceSubsetId: audienceSubsetId,
            keyEpoch: keyEpoch,
            content: content
        )
        let validEnv: BroadcastInnerEnvelope
        switch BroadcastsInnerCodec.validateEnvelope(envelope) {
        case .err(let code):
            let err = BroadcastsApiError(status: 400, code: code)
            lastSyncError = code
            throw err
        case .ok(let validated):
            validEnv = validated
        }
        let contentKey = BroadcastE2eeCodec.generateKey()
        let innerJson = BroadcastsInnerCodec.encodeInnerEnvelopeJson(validEnv)
        guard
            let ciphertext = BroadcastE2eeCodec.encrypt(
                plaintext: Data(innerJson.utf8),
                broadcastId: validEnv.broadcastId,
                key: contentKey
            )
        else {
            let err = BroadcastsApiError(status: 500, code: "broadcast_encrypt_failed")
            lastSyncError = err.code
            throw err
        }
        let keyB64 = BroadcastsPolicy.encodeBase64(contentKey)
        let recipients = try await wrapRecipients(validEnv.broadcastId, keyB64, effectiveSelfName)
        if recipients.isEmpty {
            _ = ingestDecryptedRecord(
                DecryptedBroadcastRecord(
                    authenticatedSenderId: effectiveSelfId,
                    senderDisplayName: effectiveSelfName,
                    envelope: validEnv,
                    receivedAtMs: now,
                    isSeen: true
                ),
                nowMs: now
            )
            return nil
        }
        guard let apiClient, let device else {
            let err = BroadcastsApiError(status: 503, code: "broadcast_transport_unavailable")
            lastSyncError = err.code
            throw err
        }
        do {
            let receipt = try await apiClient.buildAndSendBroadcast(
                broadcastId: validEnv.broadcastId,
                ciphertext: ciphertext,
                recipients: recipients,
                actorId: effectiveSelfId,
                actorDevice: device,
                distributionId: audienceSubsetId,
                circleSlot: circleSlot,
                kind: validEnv.content.wireType,
                mediaBlobId: mediaBlobId,
                ttlSeconds: clampedTtl
            )
            let effectiveEnv = BroadcastInnerEnvelope(
                version: validEnv.version,
                broadcastId: validEnv.broadcastId,
                sentAtMs: validEnv.sentAtMs,
                expiresAtMs: min(validEnv.expiresAtMs, receipt.expiresAtMs),
                audienceSubsetId: validEnv.audienceSubsetId,
                keyEpoch: validEnv.keyEpoch,
                content: validEnv.content
            )
            _ = ingestDecryptedRecord(
                DecryptedBroadcastRecord(
                    authenticatedSenderId: effectiveSelfId,
                    senderDisplayName: effectiveSelfName,
                    envelope: effectiveEnv,
                    receivedAtMs: now,
                    isSeen: true
                ),
                nowMs: now
            )
            return receipt
        } catch let apiError as BroadcastsApiError {
            lastSyncError = apiError.code
            throw apiError
        } catch {
            lastSyncError = "broadcast_publish_failed"
            throw error
        }
    }

    /// Builds a validated `<= 8 KB` private 1:1 E2EE DM reply stub (`target_thread_kind ==
    /// "direct_1to1"`, `allows_public_comments == false`) and routes straight into the peer's 1:1
    /// DM thread.
    public func routePrivateDmReply(
        broadcastId: String,
        replyText: String,
        nowMs: Int64? = nil,
        onRouteToDirectThread: (String, BroadcastDmReplyStub) -> Void = { _, _ in }
    ) -> BroadcastCodecResult<BroadcastDmReplyStub> {
        let now = nowMs ?? clockMs()
        purgeExpiredIfNeeded(nowMs: now)
        guard let record = localState.activePayloads[broadcastId] else {
            return .err("broadcast_expired")
        }
        let stubRes = BroadcastsDeckEngine.buildPrivateDmReplyStub(
            record: record,
            selfUserId: selfUserId,
            replyText: replyText,
            nowMs: now
        )
        if case .ok(let stub) = stubRes {
            var nextPayloads = localState.activePayloads
            nextPayloads[broadcastId] = DecryptedBroadcastRecord(
                authenticatedSenderId: record.authenticatedSenderId,
                senderDisplayName: record.senderDisplayName,
                senderAvatarRef: record.senderAvatarRef,
                senderMirrorPoseId: record.senderMirrorPoseId,
                envelope: record.envelope,
                receivedAtMs: record.receivedAtMs,
                isSeen: true
            )
            var nextStubs = localState.pendingDmReplyStubs
            nextStubs[stub.broadcastId] = stub
            localState = rebuildState(
                activePayloads: nextPayloads,
                pendingDmReplyStubs: nextStubs
            )
            persistAll(nowMs: now)
            onRouteToDirectThread(stub.recipientPeerId, stub)
        }
        return stubRes
    }

    /// Removes a pending private DM reply stub once the real 1:1 DM send has been enqueued.
    public func markDmReplyStubDispatched(_ broadcastId: String, nowMs: Int64? = nil) {
        guard localState.pendingDmReplyStubs[broadcastId] != nil else { return }
        let now = nowMs ?? clockMs()
        var nextStubs = localState.pendingDmReplyStubs
        nextStubs.removeValue(forKey: broadcastId)
        localState = rebuildState(pendingDmReplyStubs: nextStubs)
        persistAll(nowMs: now)
    }

    /// Atomically removes all state for `peerId` and bumps Circle `keyEpoch` on affected slots.
    public func wipePeer(_ peerId: String, nowMs: Int64? = nil) {
        let now = nowMs ?? clockMs()
        localState = localState.wipePeer(peerId, nowMs: now)
        persistAll(nowMs: now)
    }

    private func resetInMemoryForErasure() {
        localState = localState.wipeForAccountDeletion()
        diegeticRitualState = DiegeticRitualPersistedState()
        lastSyncError = nil
        isSyncing = false
    }

    private func rebuildState(
        activePayloads: [String: DecryptedBroadcastRecord]? = nil,
        circleSlots: [Int: CircleSlotKeyState]? = nil,
        peerSenderKeyDistributions: [String: Set<String>]? = nil,
        ritualKeepsakes: RitualKeepsakeLedger? = nil,
        widgetSnapshot: WidgetBroadcastSnapshot?? = nil,
        pendingDmReplyStubs: [String: BroadcastDmReplyStub]? = nil
    ) -> BroadcastsLocalState {
        BroadcastsLocalState(
            activePayloads: activePayloads ?? localState.activePayloads,
            circleSlots: circleSlots ?? localState.circleSlots,
            peerSenderKeyDistributions: peerSenderKeyDistributions ?? localState.peerSenderKeyDistributions,
            peerTimezoneHints: localState.peerTimezoneHints,
            blockedPeerIds: localState.blockedPeerIds,
            ritualKeepsakes: ritualKeepsakes ?? localState.ritualKeepsakes,
            widgetSnapshot: widgetSnapshot ?? localState.widgetSnapshot,
            pendingDmReplyStubs: pendingDmReplyStubs ?? localState.pendingDmReplyStubs,
            parcelDefinitions: localState.parcelDefinitions,
            parcelProgress: localState.parcelProgress
        )
    }

    private func persistAll(nowMs: Int64) {
        var dir = storeDirectoryURL
        let fm = FileManager.default
        if !fm.fileExists(atPath: dir.path) {
            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        var dirValues = URLResourceValues()
        dirValues.isExcludedFromBackup = true
        try? dir.setResourceValues(dirValues)

        let fresh = localState.purgeExpired(nowMs: nowMs)
        let entries = fresh.activePayloads.values.map { rec in
            PersistedBroadcastEntry(
                senderId: rec.authenticatedSenderId,
                senderName: rec.senderDisplayName,
                avatarRef: rec.senderAvatarRef,
                mirrorPoseId: rec.senderMirrorPoseId,
                receivedAtMs: rec.receivedAtMs,
                isSeen: rec.isSeen,
                envelopeJson: BroadcastsInnerCodec.encodeInnerEnvelopeJson(rec.envelope)
            )
        }
        if let payloadData = try? JSONEncoder().encode(PersistedBroadcastList(records: entries)) {
            writeBackupExcludedFile(data: payloadData, to: fileURL(forVaultKind: Self.kindPayloads))
        }

        var countsMap: [String: PersistedKeepsakeCounts] = [:]
        for (peerId, kindMap) in fresh.ritualKeepsakes.countsByPeer {
            countsMap[peerId] = PersistedKeepsakeCounts(
                morning: kindMap[.morning] ?? 0,
                goodnight: kindMap[.goodnight] ?? 0
            )
        }
        let persistedKeepsakes = PersistedRitualKeepsakes(
            optedIn: fresh.ritualKeepsakes.optedIn,
            counts: countsMap
        )
        if let keepsakeData = try? JSONEncoder().encode(persistedKeepsakes) {
            writeBackupExcludedFile(data: keepsakeData, to: fileURL(forVaultKind: Self.kindKeepsakes))
        }

        let snapshot =
            fresh.widgetSnapshot
            ?? BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
                records: Array(fresh.activePayloads.values),
                nowMs: nowMs,
                blockedPeerIds: fresh.blockedPeerIds
            )
        let widgetJson = snapshot.toCanonicalJson()
        writeBackupExcludedFile(data: Data(widgetJson.utf8), to: fileURL(forVaultKind: Self.kindWidget))
        defaults.set(widgetJson, forKey: Self.widgetSnapshotDefaultsKey)
    }

    private func writeBackupExcludedFile(data: Data, to targetURL: URL) {
        try? data.write(to: targetURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        var url = targetURL
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? url.setResourceValues(values)
    }

    private func loadFromDisk() {
        let now = clockMs()
        let fm = FileManager.default
        let dir = storeDirectoryURL
        guard fm.fileExists(atPath: dir.path) else { return }
        diegeticRitualState = loadDiegeticRitualStateFromDisk()

        var loadedPayloads: [String: DecryptedBroadcastRecord] = [:]
        let payloadsURL = fileURL(forVaultKind: Self.kindPayloads)
        if fm.fileExists(atPath: payloadsURL.path),
            let data = try? Data(contentsOf: payloadsURL),
            let list = try? JSONDecoder().decode(PersistedBroadcastList.self, from: data)
        {
            for item in list.records where !item.senderId.isEmpty {
                if case .ok(let env) = BroadcastsInnerCodec.decodeInnerEnvelopeJson(item.envelopeJson),
                    now < env.expiresAtMs
                {
                    loadedPayloads[env.broadcastId] = DecryptedBroadcastRecord(
                        authenticatedSenderId: item.senderId,
                        senderDisplayName: item.senderName,
                        senderAvatarRef: item.avatarRef,
                        senderMirrorPoseId: item.mirrorPoseId,
                        envelope: env,
                        receivedAtMs: item.receivedAtMs,
                        isSeen: item.isSeen
                    )
                }
            }
        }

        var loadedKeepsakes = RitualKeepsakeLedger()
        let keepsakesURL = fileURL(forVaultKind: Self.kindKeepsakes)
        if fm.fileExists(atPath: keepsakesURL.path),
            let data = try? Data(contentsOf: keepsakesURL),
            let rec = try? JSONDecoder().decode(PersistedRitualKeepsakes.self, from: data),
            rec.optedIn
        {
            var countsByPeer: [String: [GreetingRitualKind: Int]] = [:]
            for (peerId, counts) in rec.counts {
                countsByPeer[peerId] = [
                    .morning: max(0, counts.morning),
                    .goodnight: max(0, counts.goodnight)
                ]
            }
            loadedKeepsakes = RitualKeepsakeLedger(optedIn: true, countsByPeer: countsByPeer)
        }

        let snapshot = BroadcastsDeckEngine.buildWidgetBroadcastSnapshot(
            records: Array(loadedPayloads.values),
            nowMs: now
        )
        localState = BroadcastsLocalState(
            activePayloads: loadedPayloads,
            ritualKeepsakes: loadedKeepsakes,
            widgetSnapshot: snapshot
        ).purgeExpired(nowMs: now)
        sweepOrphanedVoiceFiles(activePayloads: localState.activePayloads)
    }

    private static func registerInstance(_ store: BroadcastsLocalStore) {
        liveStores.removeAll { $0.store == nil }
        liveStores.append(WeakBroadcastsStoreBox(store))
    }

    public static func activeInstanceOrNull() -> BroadcastsLocalStore? {
        liveStores.removeAll { $0.store == nil }
        return liveStores.last?.store
    }

    public static func wipeAllLocalData(
        baseDirectory: URL = URL.applicationSupportDirectory,
        defaults: UserDefaults = .standard
    ) {
        liveStores.removeAll { $0.store == nil }
        for box in liveStores where box.store?.baseDirectory == baseDirectory {
            box.store?.resetInMemoryForErasure()
        }
        defaults.removeObject(forKey: widgetSnapshotDefaultsKey)
        for kind in BroadcastsPolicy.localVaultKinds {
            defaults.removeObject(forKey: kind)
        }
        let dir = baseDirectory.appendingPathComponent(directoryName, isDirectory: true)
        if FileManager.default.fileExists(atPath: dir.path) {
            do {
                try FileManager.default.removeItem(at: dir)
            } catch {
                return
            }
        }
    }
}
