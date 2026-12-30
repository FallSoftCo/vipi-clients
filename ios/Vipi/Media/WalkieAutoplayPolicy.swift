import Foundation
import VipiCore

/// Distinguishes live Walkie messages from regular Voice Messages and governs safe foreground
/// autoplay:
/// - Incoming **Walkies** (`"Voice walkie"` + single `.voice` attachment) automatically autoplay
///   live when received in the foreground, subject to active voice call, Alone Time Sanctuary,
///   silent-message, message-request, block, and message-ID deduplication gates.
/// - Regular **Voice Messages** (`"Voice message"`, localized titles, blank, or captioned)
///   always remain **tap-to-play**.
enum WalkieAutoplayPolicy: Sendable {
    static let wirePlaceholder = "Voice walkie"

    static func isWalkieVoiceMessage(text: String, attachments: [AttachmentManifest]?) -> Bool {
        guard let attachments, attachments.count == 1, attachments[0].kind == .voice else {
            return false
        }
        return text.trimmingCharacters(in: .whitespacesAndNewlines) == wirePlaceholder
    }

    static func shouldAutoplayIncomingWalkie(
        text: String,
        attachments: [AttachmentManifest]?,
        isOutgoing: Bool,
        isForeground: Bool,
        isVoiceCallActive: Bool,
        isSanctuaryBlocked: Bool,
        isMessageRequest: Bool,
        isBlocked: Bool,
        isSilent: Bool,
        messageID: UUID,
        playedIDs: Set<UUID>
    ) -> Bool {
        guard isWalkieVoiceMessage(text: text, attachments: attachments) else { return false }
        guard !isOutgoing, isForeground else { return false }
        guard !isVoiceCallActive, !isSanctuaryBlocked, !isSilent else { return false }
        guard !isMessageRequest, !isBlocked else { return false }
        return !playedIDs.contains(messageID)
    }
}

/// Bounded FIFO deduplicator preventing an incoming Walkie ID from ever autoplaying twice
/// when scrolling away and back or reloading a conversation.
@MainActor
final class WalkieAutoplayDeduplicator {
    private let maxEntries: Int
    private var orderedIDs: [UUID] = []
    private var idSet = Set<UUID>()

    init(maxEntries: Int = 512) {
        self.maxEntries = max(1, maxEntries)
    }

    func hasPlayed(_ id: UUID) -> Bool {
        idSet.contains(id)
    }

    @discardableResult
    func markPlayed(_ id: UUID) -> Bool {
        guard idSet.insert(id).inserted else { return false }
        orderedIDs.append(id)
        while orderedIDs.count > maxEntries {
            let oldest = orderedIDs.removeFirst()
            idSet.remove(oldest)
        }
        return true
    }

    func markAllPlayed(_ ids: [UUID]) {
        for id in ids {
            markPlayed(id)
        }
    }

    func snapshot() -> Set<UUID> {
        idSet
    }

    func clear() {
        orderedIDs.removeAll()
        idSet.removeAll()
    }
}
