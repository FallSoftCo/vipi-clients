import Foundation
import os
import VipiCore

/// Ownership: Encrypted per-account cache of strictly on-device voice note transcripts inside `MessageVault`.
/// Threading: Synchronous vault helpers safe across actors; `VoiceTranscriptCoordinator` serializes
/// in-flight deduplication, deletion-race purging, and reset epochs so deleted/cleared conversations
/// or disabled caption settings cannot resurrect cached transcripts.
/// Security: Plaintext transcripts live exclusively inside AES-GCM authenticated `MessageVault`
/// records (`kind = "voice-transcript"`, `id = attachmentID`), fail closed on untrusted peers, and
/// are wiped atomically on conversation delete, draft discard, setting disable, and account erase.
enum VoiceTranscriptCache {
    static let recordKind = "voice-transcript"

    static func isPeerTrusted(vault: MessageVault, peer: UUID) -> Bool {
        (try? MessageRequests.isTrusted(vault, peer: peer)) == true
    }

    static func loadInTransaction(
        attachmentID: String,
        vault: MessageVault,
        languageCode: String? = nil
    ) -> VoiceTranscriptMetadata? {
        guard !attachmentID.isEmpty,
            let bytes = try? vault.get(recordKind, attachmentID),
            let decoded = try? JSONDecoder().decode(VoiceTranscriptMetadata.self, from: bytes),
            decoded.schema == VoiceTranscriptMetadata.currentSchema
        else { return nil }
        if let languageCode {
            let requested = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
            let stored = VoiceTranscriptCatalog.canonicalBaseCode(decoded.languageCode)
            guard !requested.isEmpty, requested == stored else { return nil }
        }
        return decoded
    }

    static func load(
        attachmentID: String,
        vault: MessageVault,
        languageCode: String? = nil
    ) -> VoiceTranscriptMetadata? {
        guard !attachmentID.isEmpty else { return nil }
        return try? vault.transaction {
            loadInTransaction(attachmentID: attachmentID, vault: vault, languageCode: languageCode)
        }
    }

    static func save(_ metadata: VoiceTranscriptMetadata, attachmentID: String, vault: MessageVault) {
        guard !attachmentID.isEmpty else { return }
        guard let bytes = try? JSONEncoder().encode(metadata) else { return }
        try? vault.transaction {
            try vault.put(recordKind, attachmentID, bytes)
        }
    }

    static func remove(attachmentID: String, vault: MessageVault) {
        guard !attachmentID.isEmpty else { return }
        try? vault.transaction {
            try vault.remove(recordKind, attachmentID)
        }
    }

    static func purgeAll(vault: MessageVault) {
        try? vault.transaction {
            for id in try vault.ids(recordKind) {
                try vault.remove(recordKind, id)
            }
        }
    }
}

/// Serializes on-device voice note transcription deduplication, deletion-race purging, and reset epochs.
actor VoiceTranscriptCoordinator {
    static let shared = VoiceTranscriptCoordinator()

    private static let maxPurgedIDs = 512
    private static let globalPurgeEpoch = OSAllocatedUnfairLock<UInt64>(initialState: 0)

    static func currentPurgeEpoch() -> UInt64 {
        globalPurgeEpoch.withLock { $0 }
    }

    @discardableResult
    static func bumpPurgeEpochSync() -> UInt64 {
        globalPurgeEpoch.withLock { epoch in
            epoch &+= 1
            return epoch
        }
    }

    private var observedGlobalEpoch: UInt64 = 0
    private var resetEpoch: UInt64 = 0
    private var inFlight: [String: (token: UUID, epoch: UInt64, task: Task<VoiceTranscriptMetadata?, Error>)] = [:]
    private var purgedIDs: Set<String> = []
    private var purgedOrder: [String] = []

    private func evictIfEpochAdvanced() {
        let current = Self.currentPurgeEpoch()
        guard current != observedGlobalEpoch else { return }
        observedGlobalEpoch = current
        resetEpoch &+= 1
        for entry in inFlight.values {
            entry.task.cancel()
        }
        inFlight.removeAll()
        purgedIDs.removeAll()
        purgedOrder.removeAll()
    }

    /// Evicts state only if a synchronous purge epoch bump has occurred since this actor last ran,
    /// avoiding canceling brand-new Account B work started after the bump.
    func evictStaleForEpoch() {
        evictIfEpochAdvanced()
    }

    func isPurged(_ attachmentID: String) -> Bool {
        evictIfEpochAdvanced()
        return purgedIDs.contains(attachmentID)
    }

    func cancelAndPurge(attachmentIDs: Set<String>, vault: MessageVault? = nil) {
        evictIfEpochAdvanced()
        guard !attachmentIDs.isEmpty else { return }
        for id in attachmentIDs where !id.isEmpty {
            if purgedIDs.insert(id).inserted {
                purgedOrder.append(id)
            } else if let idx = purgedOrder.firstIndex(of: id) {
                purgedOrder.remove(at: idx)
                purgedOrder.append(id)
            }
            let prefix = "\(id)|"
            for key in inFlight.keys where key == id || key.hasPrefix(prefix) {
                inFlight.removeValue(forKey: key)?.task.cancel()
            }
            if let vault {
                VoiceTranscriptCache.remove(attachmentID: id, vault: vault)
            }
        }
        if purgedOrder.count > Self.maxPurgedIDs {
            let overflow = purgedOrder.count - Self.maxPurgedIDs
            for evicted in purgedOrder.prefix(overflow) {
                purgedIDs.remove(evicted)
            }
            purgedOrder.removeFirst(overflow)
        }
    }

    /// Cancels all in-flight transcriptions, advances the reset epoch so late completions cannot
    /// re-populate the cache, and wipes all cached transcripts from the encrypted vault.
    func purgeAll(vault: MessageVault? = nil) {
        evictIfEpochAdvanced()
        resetEpoch &+= 1
        for entry in inFlight.values {
            entry.task.cancel()
        }
        inFlight.removeAll()
        if let vault {
            VoiceTranscriptCache.purgeAll(vault: vault)
        }
    }

    /// Resets transient coordinator state on sign-out, session close, or account erasure.
    func reset() {
        observedGlobalEpoch = Self.currentPurgeEpoch()
        resetEpoch &+= 1
        for entry in inFlight.values {
            entry.task.cancel()
        }
        inFlight.removeAll()
        purgedIDs.removeAll()
        purgedOrder.removeAll()
    }

    func transcribeIfNeeded(
        attachmentID: String,
        languageCode: String,
        durationMs: Int64,
        isTrusted: Bool = true,
        vault: MessageVault?,
        engine: any VoiceNoteTranscriptEngine,
        loadAudio: @escaping @MainActor () async throws -> URL
    ) async throws -> VoiceTranscriptMetadata {
        evictIfEpochAdvanced()
        let canonicalLang = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        guard isTrusted, !attachmentID.isEmpty, !canonicalLang.isEmpty, !purgedIDs.contains(attachmentID) else {
            throw CancellationError()
        }
        if let vault,
            let cached = VoiceTranscriptCache.load(
                attachmentID: attachmentID,
                vault: vault,
                languageCode: canonicalLang
            )
        {
            return cached
        }
        let capturedGlobalEpoch = Self.currentPurgeEpoch()
        let flightKey = "\(attachmentID)|\(canonicalLang)"
        if let existing = inFlight[flightKey] {
            guard let value = try await existing.task.value,
                !Task.isCancelled,
                capturedGlobalEpoch == Self.currentPurgeEpoch(),
                !purgedIDs.contains(attachmentID)
            else {
                throw CancellationError()
            }
            return value
        }

        let capturedEpoch = resetEpoch
        let token = UUID()
        let task = Task<VoiceTranscriptMetadata?, Error> {
            let url = try await loadAudio()
            defer { try? FileManager.default.removeItem(at: url) }
            try Task.checkCancellation()
            guard capturedGlobalEpoch == Self.currentPurgeEpoch() else {
                throw CancellationError()
            }
            return try await engine.transcribe(
                audioURL: url,
                languageCode: canonicalLang,
                audioDurationMs: durationMs
            )
        }
        inFlight[flightKey] = (token, capturedEpoch, task)

        do {
            let result = try await task.value
            if inFlight[flightKey]?.token == token {
                inFlight.removeValue(forKey: flightKey)
            }
            guard let result,
                !Task.isCancelled,
                capturedEpoch == resetEpoch,
                capturedGlobalEpoch == Self.currentPurgeEpoch(),
                !purgedIDs.contains(attachmentID)
            else {
                throw CancellationError()
            }
            if let vault {
                VoiceTranscriptCache.save(result, attachmentID: attachmentID, vault: vault)
            }
            return result
        } catch {
            if inFlight[flightKey]?.token == token {
                inFlight.removeValue(forKey: flightKey)
            }
            throw error
        }
    }
}
