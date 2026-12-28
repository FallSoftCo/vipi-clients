import Foundation
import Intents
import os
import VipiCore

/// Donates recency-sorted `INSendMessageIntent` Direct Share suggestions with real downscaled
/// avatars (or crisp warm monogram PNG fallbacks) for trusted contacts, active Groups v2, and "Me".
/// Wiped atomically via `INInteraction.deleteAll` + App Group avatar purge on sign-out and erasure.
enum ShareDirectDonations {
    static let maxDonatedTargets = 8
    private static let donationEpoch = OSAllocatedUnfairLock(initialState: UInt64(0))

    static func prioritizedTargets(
        _ targets: [ShareTargetEntry],
        limit: Int = maxDonatedTargets
    ) -> [ShareTargetEntry] {
        targets
            .sorted { lhs, rhs in
                if lhs.isMe != rhs.isMe { return lhs.isMe }
                if lhs.lastActivityMs != rhs.lastActivityMs {
                    return lhs.lastActivityMs > rhs.lastActivityMs
                }
                let cmp = lhs.displayName.localizedStandardCompare(rhs.displayName)
                if cmp != .orderedSame { return cmp == .orderedAscending }
                return lhs.id < rhs.id
            }
            .prefix(max(0, limit))
            .map { $0 }
    }

    static func buildIntent(
        for target: ShareTargetEntry,
        containerURL: URL? = ShareInboxStore.defaultContainerURL()
    ) -> INSendMessageIntent {
        let cachedPhoto = ShareInboxStore.loadAvatarData(for: target, containerURL: containerURL)
        let avatarData = NotificationCommunicationAvatar.resolveAvatarData(
            seed: target.id,
            displayName: target.displayName,
            photoData: cachedPhoto
        )
        let image = avatarData.map { INImage(imageData: $0) }
        let person = INPerson(
            personHandle: INPersonHandle(value: target.handle ?? target.id, type: .unknown),
            nameComponents: nil,
            displayName: target.displayName,
            image: image,
            contactIdentifier: target.id,
            customIdentifier: target.id
        )
        let intent = INSendMessageIntent(
            recipients: [person],
            outgoingMessageType: .outgoingMessageText,
            content: nil,
            speakableGroupName: target.isGroup ? INSpeakableString(spokenPhrase: target.displayName) : nil,
            conversationIdentifier: target.id,
            serviceName: "Vipi",
            sender: nil,
            attachments: nil
        )
        if target.isGroup, let image {
            intent.setImage(image, forParameterNamed: \.speakableGroupName)
        }
        return intent
    }

    /// Computes strictly decreasing `DateInterval` stamps matching `prioritized` order so iOS
    /// ranks `"Me"` first, respects recency clamped below `"Me"`, and breaks zero-activity ties
    /// deterministically without inverting order.
    static func rankedDateIntervals(
        for prioritized: [ShareTargetEntry],
        referenceNow: Date = Date()
    ) -> [DateInterval] {
        var intervals: [DateInterval] = []
        intervals.reserveCapacity(prioritized.count)
        var previousStart: Date?
        for (index, target) in prioritized.enumerated() {
            let candidateStart: Date
            if target.isMe {
                candidateStart = referenceNow
            } else if target.lastActivityMs > 0 {
                let activityDate = Date(timeIntervalSince1970: Double(target.lastActivityMs) / 1_000.0)
                candidateStart = min(activityDate, referenceNow.addingTimeInterval(-1.0))
            } else {
                candidateStart = referenceNow.addingTimeInterval(-TimeInterval(index + 1))
            }
            let effectiveStart: Date
            if let prev = previousStart {
                effectiveStart = min(candidateStart, prev.addingTimeInterval(-1.0))
            } else {
                effectiveStart = candidateStart
            }
            previousStart = effectiveStart
            intervals.append(DateInterval(start: effectiveStart, duration: 0))
        }
        return intervals
    }

    static func donateTrustedTargets(
        _ targets: [ShareTargetEntry],
        containerURL: URL? = ShareInboxStore.defaultContainerURL(),
        referenceNow: Date = Date()
    ) {
        let prioritized = prioritizedTargets(targets)
        let intervals = rankedDateIntervals(for: prioritized, referenceNow: referenceNow)
        let pendingSpecs = Array(zip(prioritized, intervals))
        let epoch = donationEpoch.withLock { value -> UInt64 in
            value &+= 1
            return value
        }
        INInteraction.deleteAll { _ in
            guard donationEpoch.withLock({ $0 }) == epoch else { return }
            for (target, interval) in pendingSpecs {
                let intent = buildIntent(for: target, containerURL: containerURL)
                let interaction = INInteraction(intent: intent, response: nil)
                interaction.groupIdentifier = target.id
                interaction.dateInterval = interval
                interaction.donate { _ in }
            }
        }
    }

    static func deleteAllDonations(containerURL: URL? = ShareInboxStore.defaultContainerURL()) {
        donationEpoch.withLock { $0 &+= 1 }
        ShareInboxStore.wipeAvatars(containerURL: containerURL)
        INInteraction.deleteAll { _ in }
    }
}
