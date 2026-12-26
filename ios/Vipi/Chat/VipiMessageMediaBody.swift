import SwiftUI
import VipiCore

/// Shared photo/voice/video/file attachment rendering used identically by BOTH
/// 1:1 (`FriendConversationTimeline`) and Group (`GroupConversationRows`) conversations.
struct VipiMessageAttachmentsBody: View {
    let attachments: [AttachmentManifest]
    let messageID: UUID
    let text: String
    let hasPhotoOnlyPlaceholder: Bool
    let outgoing: Bool
    let available: Bool
    let isMessageRequest: Bool
    let senderName: String
    let timestamp: Date
    let vault: MessageVault?
    let immersion: ConversationImmersion
    let speech: SpeechPlayback
    let knownLanguage: String
    let targetLanguage: String
    let autoAdvance: VoiceNoteAutoAdvanceCoordinator?
    var zoomNamespace: Namespace.ID? = nil
    var onOpenPhotoViewer: ((String, AttachmentManifest, String, Date, String?) -> Void)? = nil
    var onAcceptRequest: (() -> Void)? = nil
    var onVoiceFinished: ((String, Float) -> Void)? = nil
    var onSplitReceipt: ((ReceiptParseResult) -> Void)? = nil
    let loadPhotoThumbnail: (AttachmentManifest) async -> CGImage?
    let viewPhoto: (AttachmentManifest) async throws -> CGImage
    let openMedia: @MainActor (AttachmentManifest) async throws -> URL

    private var photoCaption: String? {
        (hasPhotoOnlyPlaceholder || text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            ? nil : text
    }

    var body: some View {
        Group {
            ForEach(attachments.filter { $0.kind == .photo }, id: \.id) { photo in
                if isMessageRequest {
                    MessageRequestMediaPlaceholder(kind: .photo, onAccept: onAcceptRequest)
                } else {
                    ImmersionPhotoButton(
                        photo: photo,
                        available: available,
                        senderName: senderName,
                        timestamp: timestamp,
                        caption: photoCaption,
                        vault: vault,
                        immersion: immersion,
                        speech: speech,
                        knownLanguage: knownLanguage,
                        targetLanguage: targetLanguage,
                        zoomSourceID: "\(messageID.uuidString)-\(photo.id)",
                        zoomNamespace: zoomNamespace,
                        onOpen: onOpenPhotoViewer.map { opener in
                            {
                                opener(
                                    "\(messageID.uuidString)-\(photo.id)",
                                    photo,
                                    senderName,
                                    timestamp,
                                    photoCaption
                                )
                            }
                        },
                        loadThumbnail: { await loadPhotoThumbnail(photo) },
                        onSplitReceipt: onSplitReceipt
                    ) {
                        try await viewPhoto(photo)
                    }
                    .padding(.horizontal, 6)
                }
            }
            ForEach(attachments.filter { $0.kind == .voice || $0.kind == .video }, id: \.id) { attachment in
                if isMessageRequest {
                    MessageRequestMediaPlaceholder(kind: attachment.kind, onAccept: onAcceptRequest)
                } else {
                    MediaPlaybackButton(
                        manifest: attachment,
                        available: available,
                        vault: vault,
                        autoAdvance: attachment.kind == .voice ? autoAdvance : nil,
                        messageID: messageID,
                        senderName: senderName,
                        onVoiceFinished: attachment.kind == .voice
                            ? { rate in onVoiceFinished?(attachment.id, rate) }
                            : nil
                    ) {
                        speech.stop()
                        return try await openMedia(attachment)
                    }
                }
            }
            ForEach(attachments.filter { $0.kind == .file }, id: \.id) { fileAttachment in
                if isMessageRequest {
                    MessageRequestMediaPlaceholder(kind: .file, onAccept: onAcceptRequest)
                } else {
                    EncryptedFileAttachmentButton(
                        manifest: fileAttachment,
                        available: available,
                        outgoing: outgoing
                    ) {
                        speech.stop()
                        return try await openMedia(fileAttachment)
                    }
                    .padding(.horizontal, 6)
                }
            }
        }
    }
}

/// Shared compact delivery + time + bookmark + quiet-bell + etiquette micro-label row
/// used identically by BOTH 1:1 and Group conversations.
struct VipiMessageMetadataRow: View {
    let messageID: UUID
    let state: String
    let outgoing: Bool
    let displayedTime: String
    let isSaved: Bool
    let showMutedBell: Bool
    let etiquetteNote: String?

    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        let layout =
            typeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 2))
            : AnyLayout(HStackLayout(spacing: 4))
        layout {
            HStack(spacing: 3) {
                if isSaved {
                    Image(systemName: "bookmark.fill")
                        .font(.caption.weight(.semibold))
                        .accessibilityLabel("Saved")
                }
                if showMutedBell {
                    Image(systemName: "bell.slash")
                        .font(.caption.weight(.semibold))
                        .accessibilityLabel("Sent quietly")
                        .accessibilityIdentifier("message-silent-" + messageID.uuidString)
                }
                Text(displayedTime).monospacedDigit()
                    .fixedSize(horizontal: !typeSize.isAccessibilitySize, vertical: true)
                    .accessibilityRespondsToUserInteraction(false)
                    .accessibilityIdentifier("message-time-" + messageID.uuidString)
                if let etiquetteNote {
                    Text(verbatim: "· \(etiquetteNote)")
                        .lineLimit(1)
                        .accessibilityIdentifier("message-etiquette-" + messageID.uuidString)
                }
            }
            if state == "imported" {
                Text("Saved history")
            } else if outgoing {
                MessageDeliveryMark(state: state)
            }
        }
        .font(.caption.weight(.medium))
    }
}
