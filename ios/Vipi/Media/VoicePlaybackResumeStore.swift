import Foundation
import Observation

/// Encrypted resume-position record stored in `MessageVault` under `kind = "voice-resume"`.
struct VoiceResumeRecord: Codable, Equatable, Sendable {
    let positionSeconds: Double
    let durationSeconds: Double
    let updatedAtMs: Int64
}

/// Lightweight timeline projection for deterministic consecutive voice-note auto-advance.
struct VoiceTimelineEntry: Equatable, Sendable {
    let messageID: UUID
    let voiceAttachmentID: String?
}

/// Ownership: Bounded encrypted store persisting playback resume positions for voice notes
/// `>= 15s`, cleared on natural completion or conversation delete.
/// Threading: Synchronous helpers over `MessageVault` transactions.
/// Security: Stored only inside per-account AES-GCM encrypted SQLite (`kind = "voice-resume"`),
/// purged alongside `voice-transcript` and `photo-vision` when a conversation is deleted.
enum VoicePlaybackResumeStore {
    static let recordKind = "voice-resume"
    static let minimumDurationSeconds: Double = 15.0
    static let minimumPersistPositionSeconds: Double = 1.0
    static let completionTailMarginSeconds: Double = 1.5
    static let maxStoredEntries = 100

    private static let encoder = JSONEncoder()
    private static let decoder = JSONDecoder()

    static func load(attachmentID: String, vault: MessageVault?) -> Double? {
        guard let vault, isValidID(attachmentID) else { return nil }
        return try? vault.transaction {
            guard let bytes = try vault.get(recordKind, attachmentID),
                let record = try? decoder.decode(VoiceResumeRecord.self, from: bytes),
                record.durationSeconds >= minimumDurationSeconds,
                record.positionSeconds >= minimumPersistPositionSeconds,
                record.positionSeconds < record.durationSeconds - completionTailMarginSeconds
            else { return nil }
            return record.positionSeconds
        }
    }

    static func save(
        attachmentID: String,
        positionSeconds: Double,
        durationSeconds: Double,
        vault: MessageVault?,
        nowMs: Int64 = Int64(Date().timeIntervalSince1970 * 1000)
    ) {
        guard let vault, isValidID(attachmentID),
            positionSeconds.isFinite, durationSeconds.isFinite,
            durationSeconds >= minimumDurationSeconds
        else { return }

        if positionSeconds < minimumPersistPositionSeconds
            || positionSeconds >= durationSeconds - completionTailMarginSeconds
        {
            clear(attachmentID: attachmentID, vault: vault)
            return
        }

        let record = VoiceResumeRecord(
            positionSeconds: positionSeconds,
            durationSeconds: durationSeconds,
            updatedAtMs: nowMs
        )
        guard let bytes = try? encoder.encode(record) else { return }
        try? vault.transaction {
            try vault.put(recordKind, attachmentID, bytes)
            try pruneIfNeededInTransaction(vault)
        }
    }

    static func clear(attachmentID: String, vault: MessageVault?) {
        guard let vault, isValidID(attachmentID) else { return }
        try? vault.transaction {
            try vault.remove(recordKind, attachmentID)
        }
    }

    static func clearInTransaction(_ vault: MessageVault, attachmentID: String) throws {
        guard isValidID(attachmentID) else { return }
        try vault.remove(recordKind, attachmentID)
    }

    /// Returns the immediately following consecutive voice note's attachment ID and message ID,
    /// or `nil` if the next timeline item is not a voice note (or if this is the latest message).
    static func nextConsecutiveVoiceNote(
        after attachmentID: String,
        in timeline: [VoiceTimelineEntry]
    ) -> (messageID: UUID, attachmentID: String)? {
        guard let index = timeline.firstIndex(where: { $0.voiceAttachmentID == attachmentID }) else {
            return nil
        }
        let nextIndex = index + 1
        guard nextIndex < timeline.count,
            let nextAttachmentID = timeline[nextIndex].voiceAttachmentID,
            !nextAttachmentID.isEmpty
        else {
            return nil
        }
        return (timeline[nextIndex].messageID, nextAttachmentID)
    }

    private static func isValidID(_ id: String) -> Bool {
        (1...512).contains(id.utf16.count) && !id.contains("\0")
    }

    private static func pruneIfNeededInTransaction(_ vault: MessageVault) throws {
        let ids = try vault.ids(recordKind)
        guard ids.count > maxStoredEntries else { return }
        var dated: [(id: String, updatedAtMs: Int64)] = []
        dated.reserveCapacity(ids.count)
        for id in ids {
            let ts =
                try vault.get(recordKind, id)
                .flatMap { try? decoder.decode(VoiceResumeRecord.self, from: $0) }?
                .updatedAtMs ?? 0
            dated.append((id, ts))
        }
        dated.sort { lhs, rhs in
            if lhs.updatedAtMs != rhs.updatedAtMs { return lhs.updatedAtMs < rhs.updatedAtMs }
            return lhs.id < rhs.id
        }
        let overflow = ids.count - maxStoredEntries
        for candidate in dated.prefix(overflow) {
            try vault.remove(recordKind, candidate.id)
        }
    }
}

/// Coordinates consecutive voice-note auto-advance within an open 1:1 conversation.
@MainActor @Observable final class VoiceNoteAutoAdvanceCoordinator {
    private(set) var pendingAttachmentID: String?
    private(set) var preferredRate: Float = 1.0

    func requestPlay(attachmentID: String, rate: Float = 1.0) {
        preferredRate = rate
        pendingAttachmentID = attachmentID
    }

    func consumeIfMatching(_ attachmentID: String) -> Float? {
        guard pendingAttachmentID == attachmentID else { return nil }
        pendingAttachmentID = nil
        return preferredRate
    }

    func cancel() {
        pendingAttachmentID = nil
    }
}
