import Foundation
import Intents
import VipiCore

/// Donates `INSendMessageIntent` Direct Share suggestions strictly for trusted contacts & "Me".
/// Wiped atomically via `INInteraction.deleteAll` on sign-out and account deletion.
enum ShareDirectDonations {
    private static let maxDonatedTargets = 8

    static func donateTrustedTargets(_ targets: [ShareTargetEntry]) {
        let prioritized = targets.sorted { $0.isMe && !$1.isMe }.prefix(maxDonatedTargets)
        for target in prioritized {
            let person = INPerson(
                personHandle: INPersonHandle(value: target.handle ?? target.id, type: .unknown),
                nameComponents: nil,
                displayName: target.displayName,
                image: nil,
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
            let interaction = INInteraction(intent: intent, response: nil)
            interaction.groupIdentifier = target.id
            interaction.donate { _ in }
        }
    }

    static func deleteAllDonations() {
        INInteraction.deleteAll { _ in }
    }
}
