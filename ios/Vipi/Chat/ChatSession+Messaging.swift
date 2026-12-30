import CoreGraphics
import Foundation
import VipiCore

enum QuickReplyGroupOutcome: Equatable, Sendable {
    case sent
    case queuedOffline
    case terminalFailure
}

extension ChatSession {
    func observeNewMessages(_ callback: @escaping (ChatMessageArrival) -> Void) -> UUID {
        let id = UUID()
        if !closed { messageObservers[id] = callback }
        return id
    }
    func removeMessageObserver(_ id: UUID) { messageObservers.removeValue(forKey: id) }
    func messageCommitted(_ value: ChatMessageArrival) {
        guard let vault, let id = UUID(uuidString: value.id), let peer = value.peer else { return }
        let gate = backgroundGate
        let arrival = ChatMessageArrival(id: value.id, peer: peer) { [weak vault] in
            guard let vault, !gate.isInBackground else { return nil }
            return try? vault.readTransaction(shouldAbort: { gate.isInBackground }) {
                let key = id.uuidString.lowercased()
                if let bytes = try vault.get("draft", key) {
                    let draft = try JSONDecoder().decode(DraftChat.self, from: bytes)
                    guard draft.id == id, draft.recipient == peer,
                        !ChatItem.isMediaOnlyPlaceholder(text: draft.text, attachments: draft.attachments)
                    else { return nil }
                    return draft.text
                }
                for kind in ["outgoing", "incoming"] {
                    if let bytes = try vault.get(kind, key) {
                        let stored = try JSONDecoder().decode(StoredChat.self, from: bytes)
                        guard stored.envelope.id == id,
                            (kind == "incoming" ? stored.envelope.sender : stored.envelope.recipient) == peer,
                            !ChatItem.isMediaOnlyPlaceholder(text: stored.text, attachments: stored.attachments)
                        else { return nil }
                        return stored.text
                    }
                }
                return nil
            }
        }
        if !isInBackground && !gate.isInBackground {
            translationFor(.direct(peer))?.warmStored(id: arrival.id, load: arrival.load)
        }
        for observer in Array(messageObservers.values) { observer(arrival) }
    }
    func messages(_ peer: UUID, before: String? = nil) throws -> [ChatItem] {
        try history?.messages(peer: peer, before: before) ?? []
    }
    func markRead(_ peer: UUID) throws {
        let hasRealUnread = threads.contains(where: { $0.peer == peer && $0.unread > 0 })
        let hasManualUnread = chatListPrefs(for: peer).manual_unread
        let hasHeld =
            (try? vault?.readTransaction {
                guard let vault else { return false }
                return try EtiquetteHoldStore.hasHeldMessagesInTransaction(
                    vault, conversationKey: EtiquetteHoldStore.directConversationKey(peer))
            }) == true
        guard hasRealUnread || hasManualUnread || hasHeld else { return }
        try history?.markRead(peer)
        if let accountID = vault?.account ?? profile?.id {
            DeferredAlertScheduler.cancelForDirect(account: accountID, peer: peer)
        }
        if hasManualUnread {
            var updated = chatListPrefs(for: peer)
            updated.manual_unread = false
            applyLocalDirectPrefs(peer: peer, updated)
        }
        try reload()
        scheduleBadgeReconciliation()
    }
    func compose(_ peer: UUID) throws -> String { try history?.composeDraft(peer) ?? "" }
    func saveCompose(_ text: String, peer: UUID) throws { try history?.saveComposeDraft(text, peer: peer) }
    func saveComposeOffMainActor(
        _ text: String, peer: UUID, isCurrent: @escaping @Sendable () -> Bool = { true }
    ) async throws {
        guard !closed, let history else { return }
        let runner = vaultWork
        let generation = runner.currentGeneration
        try await runner.run(expectedGeneration: generation) {
            try history.saveComposeDraft(text, peer: peer) {
                !runner.isClosed && runner.currentGeneration == generation && isCurrent()
            }
        }
    }
    /// Returns only after the user's text and timeline row have committed locally.
    @discardableResult func send(
        _ text: String, peer: UUID, features: ChatFeatures? = nil, silent: Bool = false,
        etiquette: EtiquettePayload? = nil,
        collabObj: VipiCollabPayload? = nil, callMe: CallMePayload? = nil,
        paymentRequest: PaymentRequestPayload? = nil, callSignal: CallSignalPayload? = nil,
        beforeCommit: ((UUID) -> Void)? = nil
    ) throws -> UUID {
        try enqueue(
            text, peer: peer, attachments: [], features: features, silent: silent, etiquette: etiquette,
            collabObj: collabObj, callMe: callMe, paymentRequest: paymentRequest, callSignal: callSignal,
            beforeCommit: beforeCommit)
    }
    /// Commit authenticated manifests before the lifecycle outbox uploads or
    /// encrypts an envelope. A retry never prepares a new key or blob ID.
    func sendAttachments(
        _ text: String, peer: UUID, attachments: [AttachmentManifest], silent: Bool = false,
        etiquette: EtiquettePayload? = nil,
        beforeCommit: ((UUID) -> Void)? = nil
    ) throws -> UUID {
        guard !attachments.isEmpty, mediaTransport != nil else {
            throw ServiceFailure(status: 0, code: "media_not_enabled")
        }
        return try enqueue(
            text, peer: peer, attachments: attachments, silent: silent, etiquette: etiquette,
            beforeCommit: beforeCommit)
    }
    func canOpenMediaPickerOffline(_ peer: UUID) -> Bool {
        canViewPhoto(peer: peer) && mediaTransport != nil
    }
    func invalidatePeerTrustDerivedCaches(_ peer: UUID) {
        mediaCapabilityEpochs[peer, default: 0] &+= 1
        cachedMediaCapablePeers.remove(peer)
        activeCallMePings.removeValue(forKey: peer)
    }
    /// Fast cached-capability check (pure memory or single off-`@MainActor` `readTransaction`).
    /// Never performs HTTP; used so voice/media Send enqueues locally immediately when cached.
    func hasCachedMediaCapabilityAsync(_ peer: UUID) async -> Bool {
        guard canOpenMediaPickerOffline(peer), let vault else { return false }
        if cachedMediaCapablePeers.contains(peer) { return true }
        let peerKey = peer.uuidString.lowercased()
        let runner = vaultWork
        let generation = runner.currentGeneration
        let capEpoch = mediaCapabilityEpochs[peer, default: 0]
        let cachedMatch =
            (try? await runner.run(expectedGeneration: generation) { () -> Bool in
                guard !runner.isClosed, runner.currentGeneration == generation else { throw CancellationError() }
                return
                    (try? vault.readTransaction {
                        guard let cached = try vault.get("peer-media-device", peerKey), !cached.isEmpty else {
                            return false
                        }
                        if let currentPeerDevice = try vault.get("peer-device", peerKey) {
                            return cached == currentPeerDevice
                        }
                        return true
                    }) == true
            }) == true
        guard !Task.isCancelled, !closed, self.vault === vault, runner.currentGeneration == generation,
            mediaCapabilityEpochs[peer, default: 0] == capEpoch, canOpenMediaPickerOffline(peer)
        else {
            return false
        }
        if cachedMatch { cachedMediaCapablePeers.insert(peer) }
        return cachedMatch
    }
    func confirmMediaCapability(_ peer: UUID) async throws {
        guard canViewPhoto(peer: peer), let core, let vault, mediaTransport != nil else {
            throw ServiceFailure(status: 0, code: "device_not_ready")
        }
        if let mediaRegistration { _ = await mediaRegistration.value }
        let peerKey = peer.uuidString.lowercased()
        let capEpoch = mediaCapabilityEpochs[peer, default: 0]
        do {
            let value: MediaCapability = try await request(
                "GET", "/v1/media/capability/" + peerKey, device: core.device)
            guard canViewPhoto(peer: peer), self.core === core, value.version == 1, let device = value.device_id else {
                mediaCapabilityEpochs[peer, default: 0] &+= 1
                cachedMediaCapablePeers.remove(peer)
                try? vault.transaction { try vault.remove("peer-media-device", peerKey) }
                throw ServiceFailure(status: 0, code: "peer_media_unavailable")
            }
            guard !closed, self.vault === vault, mediaCapabilityEpochs[peer, default: 0] == capEpoch else {
                throw ServiceFailure(status: 0, code: "peer_media_unavailable")
            }
            cachedMediaCapablePeers.insert(peer)
            try? vault.transaction {
                guard !closed, self.vault === vault, mediaCapabilityEpochs[peer, default: 0] == capEpoch else {
                    return
                }
                try vault.put("peer-media-device", peerKey, Data(device.uuidString.lowercased().utf8))
            }
        } catch let failure as ServiceFailure where failure.code == "peer_media_unavailable" {
            if mediaCapabilityEpochs[peer, default: 0] == capEpoch {
                mediaCapabilityEpochs[peer, default: 0] &+= 1
                cachedMediaCapablePeers.remove(peer)
            }
            throw failure
        } catch let failure as ServiceFailure where [403, 404, 409].contains(failure.status) {
            mediaCapabilityEpochs[peer, default: 0] &+= 1
            cachedMediaCapablePeers.remove(peer)
            try? vault.transaction { try vault.remove("peer-media-device", peerKey) }
            throw ServiceFailure(status: failure.status, code: "peer_media_unavailable")
        } catch {
            // Fall back to cached peer media capability when offline or facing transient relay errors.
            guard Self.isTransientSyncError(error), canViewPhoto(peer: peer), self.core === core else {
                throw error
            }
            let cachedMatch =
                (try? vault.readTransaction {
                    guard let cached = try vault.get("peer-media-device", peerKey), !cached.isEmpty else {
                        return false
                    }
                    if let currentPeerDevice = try vault.get("peer-device", peerKey) {
                        return cached == currentPeerDevice
                    }
                    return true
                }) == true
            if cachedMatch {
                if mediaCapabilityEpochs[peer, default: 0] == capEpoch {
                    cachedMediaCapablePeers.insert(peer)
                }
            } else {
                throw error
            }
        }
    }
    func reactionSupport(_ peer: UUID) async -> Bool {
        guard let core, let vault, ready, !closed, !blockedPeers.contains(peer), !changedIdentities.contains(peer),
            isTrustedLive(peer)
        else { return false }
        if let registeringChatFeatures { _ = await registeringChatFeatures.value }
        guard isTrustedLive(peer) else { return false }
        let peerKey = peer.uuidString.lowercased()
        let localDeviceData = Data(core.device.id.uuidString.lowercased().utf8)
        let localAdvertised =
            advertisedChatDevice == core.device.id
            || (try? vault.readTransaction {
                try vault.get("local", "chat-features-device") == localDeviceData
            }) == true
        do {
            let remote: MediaCapability = try await request(
                "GET", "/v1/people/" + peerKey + "/chat-features", device: core.device)
            guard self.core === core, localAdvertised, remote.version == 1, let device = remote.device_id else {
                try? vault.transaction { try vault.remove("peer-chat-features-device", peerKey) }
                return false
            }
            let deviceBytes = Data(device.uuidString.lowercased().utf8)
            try? vault.transaction {
                try vault.put("peer-chat-features-device", peerKey, deviceBytes)
            }
            return
                (try? vault.readTransaction {
                    try vault.get("peer-device", peerKey) == deviceBytes
                }) == true
        } catch let failure as ServiceFailure where [403, 404, 409].contains(failure.status) {
            try? vault.transaction { try vault.remove("peer-chat-features-device", peerKey) }
            return false
        } catch {
            guard Self.isTransientSyncError(error), self.core === core, localAdvertised else { return false }
            return
                (try? vault.readTransaction {
                    guard let cached = try vault.get("peer-chat-features-device", peerKey),
                        let peerDevice = try vault.get("peer-device", peerKey)
                    else { return false }
                    return cached == peerDevice
                }) == true
        }
    }
    func retryOutgoingMessage(_ item: ChatItem, peer: UUID) async {
        guard item.outgoing, !closed, ready, !blockedPeers.contains(peer), !changedIdentities.contains(peer) else {
            return
        }
        outboxRetryAttempt = 0
        if item.state == "queued" {
            await synchronize()
            return
        }
        guard item.state == "failed" || item.state == "expired", let core, let account = profile?.id else { return }
        if !item.attachments.isEmpty {
            let hasFiles =
                (try? AttachmentRepository(account: account)).map { repo in
                    item.attachments.allSatisfy { repo.hasLocalCiphertext(for: $0) }
                } ?? false
            guard hasFiles else {
                peerNotices[peer] = String(localized: "This attachment is no longer available on this device.")
                return
            }
        }
        do {
            _ = try enqueue(
                item.text, peer: peer, attachments: item.attachments, features: item.features,
                silent: item.silent, etiquette: item.etiquette, collabObj: item.collabObj, callMe: item.callMe,
                paymentRequest: item.paymentRequest)
            try? core.journal.discardFailedOrExpiredOutgoing(item.id)
            try reload()
            await synchronize()
        } catch {
            peerNotices[peer] = Self.explanation(error)
        }
    }
    func sendReaction(peer: UUID, target: UUID, author: UUID, emoji: String?) async throws -> UUID {
        guard let core, let vault, await reactionSupport(peer), self.core === core,
            let source = try history?.original(target, peer: peer, author: author),
            ["accepted", "delivered", "read"].contains(source.state)
        else {
            throw ServiceFailure(status: 0, code: "chat_features_unavailable")
        }
        let sequence = try MessageReactions.next(
            vault, scope: .direct, conversation: peer, target: target, author: author, device: core.device.id)
        return try send(
            "Reaction", peer: peer,
            features: .init(
                reaction: .init(message_id: target, target_sender_id: author, sequence: sequence, emoji: emoji)))
    }
    func quotedOriginal(_ target: UUID, peer: UUID, author: UUID) -> ChatItem? {
        try? history?.original(target, peer: peer, author: author)
    }
    /// Cache-only avatar lookup for `View.body`; triggers an off-`@MainActor` load on cache
    /// miss and refreshes views via `avatarRevision` without ever running a sync DB read.
    func cachedAvatar(_ peer: UUID) -> Data? {
        _ = revision
        _ = avatarRevision
        guard !blockedPeers.contains(peer), !pendingRequestPeers.contains(peer) else { return nil }
        let cacheKey = peer.uuidString.lowercased() as NSString
        if let cached = avatarCache.object(forKey: cacheKey) {
            return cached as Data
        }
        if avatarMissCache.contains(peer) { return nil }
        scheduleAvatarLoadIfNeeded(peer)
        return nil
    }

    private func scheduleAvatarLoadIfNeeded(_ peer: UUID) {
        guard !closed, !blockedPeers.contains(peer), avatarLoadTasks[peer] == nil, let core, let vault else { return }
        let generation = vaultWork.currentGeneration
        let coreBox = VaultWorkBox(core)
        let ownID = profile?.id
        let alreadyAccepted = acceptedPeers.contains(peer) || peer == ownID
        let token = UUID()
        let task = Task { @MainActor [weak self] in
            defer {
                if let self, self.avatarLoadTasks[peer]?.id == token {
                    self.avatarLoadTasks.removeValue(forKey: peer)
                }
            }
            let loaded: (trusted: Bool, jpeg: Data?)? = try? await self?.vaultWork.run(
                expectedGeneration: generation
            ) {
                let trusted =
                    alreadyAccepted || ((try? MessageRequests.isTrusted(vault, peer: peer, memoize: true)) == true)
                guard trusted else { return (false, nil) }
                let jpeg = try? coreBox.value.journal.avatar(peer)?.jpeg
                return (true, jpeg)
            }
            guard !Task.isCancelled, let self, !self.closed, self.vault === vault,
                !self.blockedPeers.contains(peer), let loaded
            else { return }
            guard loaded.trusted else {
                self.pendingRequestPeers.insert(peer)
                return
            }
            self.acceptedPeers.insert(peer)
            let cacheKey = peer.uuidString.lowercased() as NSString
            if let jpeg = loaded.jpeg {
                self.avatarCache.setObject(jpeg as NSData, forKey: cacheKey, cost: jpeg.count)
                self.avatarMissCache.remove(peer)
            } else {
                if self.avatarMissCache.count >= 256 { self.avatarMissCache.removeAll(keepingCapacity: true) }
                self.avatarMissCache.insert(peer)
            }
            self.avatarRevision += 1
        }
        avatarLoadTasks[peer] = (id: token, task: task)
    }

    func avatar(_ peer: UUID) -> Data? {
        _ = revision
        if !isTrustedLive(peer) { return nil }
        let cacheKey = peer.uuidString.lowercased() as NSString
        if let cached = avatarCache.object(forKey: cacheKey) {
            return cached as Data
        }
        if avatarMissCache.contains(peer) { return nil }
        let jpeg = try? core?.journal.avatar(peer)?.jpeg
        if let jpeg {
            avatarCache.setObject(jpeg as NSData, forKey: cacheKey, cost: jpeg.count)
        } else {
            if avatarMissCache.count >= 256 { avatarMissCache.removeAll(keepingCapacity: true) }
            avatarMissCache.insert(peer)
        }
        return jpeg
    }
    func invalidateAvatar(for peer: UUID) {
        avatarLoadTasks.removeValue(forKey: peer)?.task.cancel()
        avatarCache.removeObject(forKey: peer.uuidString.lowercased() as NSString)
        avatarMissCache.remove(peer)
    }
    func clearAvatarCache() {
        for entry in avatarLoadTasks.values { entry.task.cancel() }
        avatarLoadTasks.removeAll()
        avatarCache.removeAllObjects()
        avatarMissCache.removeAll(keepingCapacity: false)
    }
    func setAvatar(_ jpeg: Data?) throws {
        try ensureOpen()
        guard let core else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        try core.journal.setOwnAvatar(jpeg, now: now)
        if let ownID = profile?.id { invalidateAvatar(for: ownID) }
        revision += 1
    }
    func openMedia(_ manifest: AttachmentManifest, peer: UUID) async throws -> URL {
        guard canViewPhoto(peer: peer), let account = profile?.id, let device = core?.device, let bytes = mediaTransport
        else { throw CancellationError() }
        let url = try await AttachmentRepository(account: account).open(
            manifest, thumbnail: false, bytes: bytes, device: device)
        guard !Task.isCancelled, canViewPhoto(peer: peer), profile?.id == account, core?.device.id == device.id else {
            try? FileManager.default.removeItem(at: url)
            throw CancellationError()
        }
        return url
    }
    func voiceDraft(peer: UUID) throws -> AttachmentManifest? {
        guard let vault else { return nil }
        return try vault.readTransaction {
            try vault.get("voice-compose", peer.uuidString.lowercased()).map {
                try JSONDecoder().decode(AttachmentManifest.self, from: $0)
            }
        }
    }
    func saveVoiceDraft(_ manifest: AttachmentManifest, peer: UUID) throws {
        try ensureOpen()
        guard let vault, manifest.kind == .voice else { throw MessageJournal.Failure.invalidMessage }
        try manifest.validate()
        let key = peer.uuidString.lowercased()
        try vault.transaction {
            if let existing = try vault.get("voice-compose", key) {
                guard try JSONDecoder().decode(AttachmentManifest.self, from: existing).id == manifest.id else {
                    throw MessageJournal.Failure.conflict
                }
            }
            try vault.put("voice-compose", key, JSONEncoder().encode(manifest))
        }
    }
    func voiceDraft(storageKey: String) throws -> AttachmentManifest? {
        guard let vault else { return nil }
        return try vault.readTransaction {
            try vault.get("voice-compose", storageKey).map {
                try JSONDecoder().decode(AttachmentManifest.self, from: $0)
            }
        }
    }
    func saveVoiceDraft(_ manifest: AttachmentManifest, storageKey: String) throws {
        try ensureOpen()
        guard let vault, manifest.kind == .voice else { throw MessageJournal.Failure.invalidMessage }
        try manifest.validate()
        try vault.transaction {
            if let existing = try vault.get("voice-compose", storageKey) {
                guard try JSONDecoder().decode(AttachmentManifest.self, from: existing).id == manifest.id else {
                    throw MessageJournal.Failure.conflict
                }
            }
            try vault.put("voice-compose", storageKey, JSONEncoder().encode(manifest))
        }
    }
    func discardVoiceDraft(_ manifest: AttachmentManifest, storageKey: String) throws {
        try ensureOpen()
        guard let vault else { return }
        let removed = try vault.transaction {
            guard let data = try vault.get("voice-compose", storageKey),
                try JSONDecoder().decode(AttachmentManifest.self, from: data).id == manifest.id
            else { return false }
            try vault.remove("voice-compose", storageKey)
            if (1...512).contains(manifest.id.utf16.count) && !manifest.id.contains("\0") {
                try vault.remove("voice-transcript", manifest.id)
            }
            return true
        }
        if removed {
            try AttachmentRepository(account: vault.account).discardPrepared(manifest)
            let discardedID = manifest.id
            Task {
                await VoiceTranscriptCoordinator.shared.cancelAndPurge(attachmentIDs: [discardedID])
            }
        }
    }
    func consumeGroupVoiceDraftRecordOnly(_ manifest: AttachmentManifest, groupID: UUID) throws {
        try ensureOpen()
        guard let vault else { return }
        let key = "group:\(groupID.uuidString.lowercased())"
        try vault.transaction {
            guard let data = try vault.get("voice-compose", key),
                try JSONDecoder().decode(AttachmentManifest.self, from: data).id == manifest.id
            else { return }
            try vault.remove("voice-compose", key)
        }
    }
    func discardVoiceDraft(_ manifest: AttachmentManifest, peer: UUID) throws {
        try discardVoiceDraft(manifest, storageKey: peer.uuidString.lowercased())
    }
    func sendVoiceDraft(_ manifest: AttachmentManifest, peer: UUID) throws {
        _ = try enqueue(
            String(localized: "Voice message"), peer: peer, attachments: [manifest], consumeVoice: manifest.id)
    }
    func canViewPhoto(peer: UUID) -> Bool {
        !isGuestAccount && ready && !closed && !needsReauthentication && !needsDeviceReplacement
            && !blockedPeers.contains(peer) && !changedIdentities.contains(peer) && isTrustedLive(peer)
    }
    func canOpenGroupMedia(groupID: UUID) -> Bool {
        guard !isGuestAccount, ready, !closed, !needsReauthentication, !needsDeviceReplacement,
            mediaTransport != nil,
            let groups, !groups.closed,
            let group = groups.snapshot(groupID),
            groups.isActive(groupID),
            group.role(for: groups.account) != nil
        else { return false }
        return true
    }
    func openGroupMedia(_ manifest: AttachmentManifest, groupID: UUID) async throws -> URL {
        guard canOpenGroupMedia(groupID: groupID),
            let account = profile?.id,
            let device = core?.device,
            let bytes = mediaTransport,
            let memberCount = groups?.snapshot(groupID)?.members.count
        else { throw CancellationError() }
        let url = try await AttachmentRepository(account: account).openForGroup(
            manifest,
            memberCount: memberCount,
            userRequestedFull: true,
            bytes: bytes,
            device: device
        )
        guard !Task.isCancelled,
            canOpenGroupMedia(groupID: groupID),
            profile?.id == account,
            core?.device.id == device.id
        else {
            try? FileManager.default.removeItem(at: url)
            throw CancellationError()
        }
        return url
    }
    func loadGroupPhotoThumbnail(_ manifest: AttachmentManifest, groupID: UUID) async -> CGImage? {
        guard manifest.kind == .photo, canOpenGroupMedia(groupID: groupID), let account = profile?.id else {
            return nil
        }
        let thumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        if let cached = await ChatMediaDrawerThumbnailCache.shared.image(account: account, attachmentID: manifest.id) {
            return cached
        }
        guard let repository = try? AttachmentRepository(account: account) else { return nil }
        if let local = await repository.cachedThumbnailImage(manifest, maxPixelSize: 512) {
            await ChatMediaDrawerThumbnailCache.shared.store(
                local, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
            return local
        }
        guard let device = core?.device, let bytes = mediaTransport else { return nil }
        guard
            let image = try? await repository.loadThumbnailImage(
                manifest, bytes: bytes, device: device, maxPixelSize: 512),
            !Task.isCancelled,
            canOpenGroupMedia(groupID: groupID),
            profile?.id == account,
            core?.device.id == device.id
        else { return nil }
        await ChatMediaDrawerThumbnailCache.shared.store(
            image, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
        return image
    }
    func viewGroupPhoto(_ manifest: AttachmentManifest, groupID: UUID) async throws -> CGImage {
        guard canOpenGroupMedia(groupID: groupID),
            let account = profile?.id,
            let device = core?.device,
            let bytes = mediaTransport
        else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let thumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        let repository = try AttachmentRepository(account: account)
        let image = try await repository.viewPhoto(manifest, bytes: bytes, device: device)
        try Task.checkCancellation()
        guard canOpenGroupMedia(groupID: groupID), profile?.id == account, core?.device.id == device.id else {
            throw CancellationError()
        }
        if await ChatMediaDrawerThumbnailCache.shared.image(account: account, attachmentID: manifest.id) == nil {
            await ChatMediaDrawerThumbnailCache.shared.store(
                image, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
        }
        return image
    }
    func viewPhoto(_ manifest: AttachmentManifest, peer: UUID) async throws -> CGImage {
        guard canViewPhoto(peer: peer), let account = profile?.id, let device = core?.device,
            let bytes = mediaTransport
        else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        let thumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        let repository = try AttachmentRepository(account: account)
        let image = try await repository.viewPhoto(manifest, bytes: bytes, device: device)
        try Task.checkCancellation()
        guard canViewPhoto(peer: peer), profile?.id == account, core?.device.id == device.id else {
            throw CancellationError()
        }
        if await ChatMediaDrawerThumbnailCache.shared.image(account: account, attachmentID: manifest.id) == nil {
            await ChatMediaDrawerThumbnailCache.shared.store(
                image, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
        }
        return image
    }
    func loadPhotoThumbnail(_ manifest: AttachmentManifest, peer: UUID) async -> CGImage? {
        guard manifest.kind == .photo, canViewPhoto(peer: peer), let account = profile?.id else { return nil }
        let thumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        if let cached = await ChatMediaDrawerThumbnailCache.shared.image(account: account, attachmentID: manifest.id) {
            return cached
        }
        guard let repository = try? AttachmentRepository(account: account) else { return nil }
        if let local = await repository.cachedThumbnailImage(manifest, maxPixelSize: 512) {
            await ChatMediaDrawerThumbnailCache.shared.store(
                local, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
            return local
        }
        guard let device = core?.device, let bytes = mediaTransport else { return nil }
        guard
            let image = try? await repository.loadThumbnailImage(
                manifest, bytes: bytes, device: device, maxPixelSize: 512),
            !Task.isCancelled,
            canViewPhoto(peer: peer),
            profile?.id == account,
            core?.device.id == device.id
        else { return nil }
        await ChatMediaDrawerThumbnailCache.shared.store(
            image, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
        return image
    }
    func loadVideoThumbnail(_ manifest: AttachmentManifest, peer: UUID) async -> CGImage? {
        guard manifest.kind == .video, manifest.thumbnail != nil, canViewPhoto(peer: peer),
            let account = profile?.id
        else { return nil }
        let thumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        if let cached = await ChatMediaDrawerThumbnailCache.shared.image(account: account, attachmentID: manifest.id) {
            return cached
        }
        guard let repository = try? AttachmentRepository(account: account) else { return nil }
        if let local = await repository.cachedThumbnailImage(manifest, maxPixelSize: 512) {
            await ChatMediaDrawerThumbnailCache.shared.store(
                local, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
            return local
        }
        guard let device = core?.device, let bytes = mediaTransport else { return nil }
        guard
            let image = try? await repository.loadThumbnailImage(
                manifest, bytes: bytes, device: device, maxPixelSize: 512),
            !Task.isCancelled,
            canViewPhoto(peer: peer),
            profile?.id == account,
            core?.device.id == device.id
        else { return nil }
        await ChatMediaDrawerThumbnailCache.shared.store(
            image, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
        return image
    }
    func loadGroupVideoThumbnail(_ manifest: AttachmentManifest, groupID: UUID) async -> CGImage? {
        guard manifest.kind == .video, manifest.thumbnail != nil, canOpenGroupMedia(groupID: groupID),
            let account = profile?.id
        else { return nil }
        let thumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        if let cached = await ChatMediaDrawerThumbnailCache.shared.image(account: account, attachmentID: manifest.id) {
            return cached
        }
        guard let repository = try? AttachmentRepository(account: account) else { return nil }
        if let local = await repository.cachedThumbnailImage(manifest, maxPixelSize: 512) {
            await ChatMediaDrawerThumbnailCache.shared.store(
                local, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
            return local
        }
        guard let device = core?.device, let bytes = mediaTransport else { return nil }
        guard
            let image = try? await repository.loadThumbnailImage(
                manifest, bytes: bytes, device: device, maxPixelSize: 512),
            !Task.isCancelled,
            canOpenGroupMedia(groupID: groupID),
            profile?.id == account,
            core?.device.id == device.id
        else { return nil }
        await ChatMediaDrawerThumbnailCache.shared.store(
            image, account: account, attachmentID: manifest.id, epoch: thumbEpoch)
        return image
    }
    func enqueue(
        _ text: String, peer: UUID, attachments: [AttachmentManifest], consumeVoice: String? = nil,
        features: ChatFeatures? = nil, silent: Bool = false, etiquette: EtiquettePayload? = nil,
        collabObj: VipiCollabPayload? = nil, callMe: CallMePayload? = nil,
        paymentRequest: PaymentRequestPayload? = nil, callSignal: CallSignalPayload? = nil,
        beforeCommit: ((UUID) -> Void)? = nil
    ) throws -> UUID {
        try ensureOpen()
        guard !historyBusy else { throw ServiceFailure(status: 0, code: "history_busy") }
        guard let core, ready else { throw ServiceFailure(status: 0, code: "device_not_ready") }
        guard !blockedPeers.contains(peer) else { throw ServiceFailure(status: 0, code: "contact_blocked") }
        guard !changedIdentities.contains(peer) else {
            throw ServiceFailure(status: 0, code: "peer_identity_review_required")
        }
        let silentControl = MessageJournal.isSilentControlMessage(
            features: features, collabObj: collabObj, callMe: callMe, callSignal: callSignal)
        if isGuestAccount {
            try validateGuestEnqueue(
                peer: peer, attachments: attachments, silentControl: silentControl,
                collabObj: collabObj, callMe: callMe, paymentRequest: paymentRequest, callSignal: callSignal)
        }
        let id = UUID()
        let effectiveSilent = silent || etiquette?.mode == .silent
        try core.journal.saveDraft(
            id: id, recipient: peer, text: text, createdAt: now, now: now,
            consumeCompose: !silentControl && attachments.isEmpty && collabObj == nil && callMe == nil
                && paymentRequest == nil && callSignal == nil,
            consumeVoice: consumeVoice,
            attachments: attachments, features: features, silent: effectiveSilent, etiquette: etiquette,
            collabObj: collabObj, callMe: callMe, paymentRequest: paymentRequest, callSignal: callSignal)
        beforeCommit?(id)
        if !silentControl {
            acceptedPeers.insert(peer)
            pendingRequestPeers.remove(peer)
            messageCommitted(.init(id: id.uuidString, text: text, peer: peer))
            if isGuestAccount {
                let localCount =
                    (try? vault?.readTransaction {
                        guard let vault else { return 0 }
                        return try GuestVaultStore.countNonFailedOutgoingMessages(in: vault, peer: peer)
                    }) ?? (guestOutboundCount + 1)
                let effective = effectiveGuestOutboundCount(
                    serverCount: guestOutboundCount + 1,
                    localNonFailedOutgoingCount: localCount,
                    cap: guestOutboundCap
                )
                guestOutboundCount = effective
                if effective >= max(1, guestOutboundCap) {
                    markGuestCapReachedLocally(count: effective)
                }
            }
        }
        try reload()
        outboxRetryAttempt = 0
        return id
    }
    private func validateGuestEnqueue(
        peer: UUID, attachments: [AttachmentManifest], silentControl: Bool,
        collabObj: VipiCollabPayload?, callMe: CallMePayload?,
        paymentRequest: PaymentRequestPayload?, callSignal: CallSignalPayload?
    ) throws {
        if let allowed = guestAllowedPeerID, peer != allowed {
            throw ServiceFailure(status: 403, code: "guest_peer_not_allowed")
        }
        if !attachments.isEmpty || collabObj != nil || callMe != nil || paymentRequest != nil || callSignal != nil {
            throw ServiceFailure(status: 403, code: "guest_text_only")
        }
        if !silentControl && (guestCapReached || guestOutboundCount >= max(1, guestOutboundCap)) {
            markGuestCapReachedLocally(count: guestOutboundCap)
            throw ServiceFailure(status: 403, code: "guest_cap_reached")
        }
    }
    nonisolated static func isTerminalGroupQuickReplyError(_ error: Error) -> Bool? {
        guard let groupError = error as? GroupsFailure else { return nil }
        switch groupError {
        case .identityChanged, .notMember, .unapprovedMembership, .membershipChanged, .invalidMessage:
            return true
        default:
            return false
        }
    }
    static func collectGroupQuickReplyReadIDs(
        groups: GroupsSession,
        groupID: UUID,
        account: UUID,
        localMessageID: UUID?
    ) -> Set<UUID> {
        let prefs = groups.preferences(groupID)
        var visibleIDs = Set<UUID>()
        for message in groups.recentMessages(groupID, limit: 50)
        where !message.isNonTimelineEvent && message.sender != account && message.delivery == .received
            && !prefs.isRead(id: message.id, createdAt: message.createdAt)
        {
            visibleIDs.insert(message.id)
        }
        if let localMessageID {
            visibleIDs.insert(localMessageID)
        }
        return visibleIDs
    }
    func sendQuickReplyGroup(
        groupID: UUID,
        localMessageID: UUID?,
        text: String,
        onCommitted: (UUID) -> Void
    ) async -> QuickReplyGroupOutcome {
        if groups == nil, let vault, let core {
            try? openGroups(vault, core: core)
        }
        guard let groups else {
            return .terminalFailure
        }
        if groups.snapshot(groupID) == nil {
            await groups.reloadSavedGroupsAsync(shouldAbort: { false })
        }
        guard let group = groups.snapshot(groupID),
            groups.isActive(groupID), group.isV2
        else {
            return .terminalFailure
        }
        let messageID = UUID()
        guard await groups.send(group, text: text, messageID: messageID) else {
            return .terminalFailure
        }
        onCommitted(messageID)
        if let sendTask = groups.inFlightSendTasks[messageID] {
            await sendTask.value
        }
        if needsReauthentication || needsDeviceReplacement || guestExpired {
            return .terminalFailure
        }
        let store = groups.store
        let outcome = await Task.detached(priority: .utility) { () -> QuickReplyGroupOutcome in
            guard let message = try? store.message(groupID, id: messageID) else { return .terminalFailure }
            if message.delivery == .accepted || message.broadcastSeq != nil { return .sent }
            if message.delivery == .queued || message.delivery == .sending { return .queuedOffline }
            return .terminalFailure
        }.value
        if outcome == .sent {
            let visibleIDs = Self.collectGroupQuickReplyReadIDs(
                groups: groups, groupID: groupID, account: groups.account, localMessageID: localMessageID)
            if !visibleIDs.isEmpty || groups.preferences(groupID).manual_unread {
                groups.markRead(groupID, visible: visibleIDs)
            }
        }
        return outcome
    }
    func uploadAttachments(_ attachments: [AttachmentManifest], core: MessagingCore, peer: UUID? = nil) async throws {
        if attachments.isEmpty { return }
        try ensureOpen()
        if let peer {
            try await confirmMediaCapability(peer)
            try ensureOpen()
            guard self.core === core else { throw CancellationError() }
        }
        guard let bytes = mediaTransport, let profile else {
            throw ServiceFailure(status: 0, code: "media_not_enabled")
        }
        let repository = try AttachmentRepository(account: profile.id)
        for manifest in attachments {
            try await repository.ensureUploaded(manifest, api: api, bytes: bytes, device: core.device)
            try ensureOpen()
            guard self.core === core else { throw CancellationError() }
        }
    }
}
