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
    var loadVideoThumbnail: ((AttachmentManifest) async -> CGImage?)? = nil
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
                        messageText: text,
                        vault: vault,
                        autoAdvance: attachment.kind == .voice ? autoAdvance : nil,
                        messageID: messageID,
                        senderName: senderName,
                        onVoiceFinished: attachment.kind == .voice
                            ? { rate in onVoiceFinished?(attachment.id, rate) }
                            : nil,
                        loadVideoThumbnail: attachment.kind == .video
                            ? loadVideoThumbnail.map { loader in { await loader(attachment) } }
                            : nil
                    ) {
                        speech.stop()
                        return try await openMedia(attachment)
                    }
                    .padding(.horizontal, attachment.kind == .video ? 8 : 0)
                    .padding(.top, attachment.kind == .video ? 8 : 0)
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

/// Burst-grouping flags controlling outer sender name (top) and avatar (bottom-left) visibility.
struct GroupBurstFlags: Equatable, Sendable {
    let showSenderName: Bool
    let showSenderAvatar: Bool

    static let single = GroupBurstFlags(showSenderName: true, showSenderAvatar: true)
    static let outgoing = GroupBurstFlags(showSenderName: false, showSenderAvatar: false)
}

/// Pure burst-grouping helper matching Signal / WhatsApp / iMessage group chat conventions:
/// - Name sits OUTSIDE & ABOVE only on the FIRST incoming message of a consecutive run.
/// - Avatar sits OUTSIDE bottom-left only on the LAST incoming message of a consecutive run.
/// - Outgoing messages, day dividers, and digest cards break consecutive runs cleanly.
func computeGroupBurstFlags(
    senderID: UUID,
    isOutgoing: Bool,
    previousSenderID: UUID?,
    nextSenderID: UUID?
) -> GroupBurstFlags {
    guard !isOutgoing else { return .outgoing }
    return GroupBurstFlags(
        showSenderName: previousSenderID != senderID,
        showSenderAvatar: nextSenderID != senderID
    )
}

private func groupSenderInitials(_ name: String) -> String {
    let parts = name.split(whereSeparator: { $0.isWhitespace })
    if parts.isEmpty { return "" }
    if parts.count == 1 { return String(parts[0].prefix(1)).uppercased() }
    return (String(parts[0].prefix(1)) + String(parts[parts.count - 1].prefix(1))).uppercased()
}

private func groupSenderSlot(_ id: UUID) -> Int {
    let bytes = withUnsafeBytes(of: id.uuid) { Array($0) }
    return Int((bytes[0] ^ bytes[15]) & 3)
}

private let groupAvatarFills: [Color] = [
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.36, green: 0.26, blue: 0.20, alpha: 1)
                : UIColor(red: 0.94, green: 0.84, blue: 0.72, alpha: 1)
        }),
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.19, green: 0.31, blue: 0.26, alpha: 1)
                : UIColor(red: 0.80, green: 0.88, blue: 0.84, alpha: 1)
        }),
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.25, green: 0.27, blue: 0.40, alpha: 1)
                : UIColor(red: 0.84, green: 0.85, blue: 0.94, alpha: 1)
        }),
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.37, green: 0.22, blue: 0.27, alpha: 1)
                : UIColor(red: 0.93, green: 0.81, blue: 0.84, alpha: 1)
        })
]

/// Accessible >= 4.5:1 sender attribution tints for both Light Mode (`#FFF8EF`) and Dark Mode (`#221B22`).
private let groupNameTints: [Color] = [
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.965, green: 0.725, blue: 0.510, alpha: 1)  // #F6B982
                : UIColor(red: 0.557, green: 0.290, blue: 0.114, alpha: 1)  // #8E4A1D
        }),
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.557, green: 0.847, blue: 0.710, alpha: 1)  // #8ED8B5
                : UIColor(red: 0.137, green: 0.376, blue: 0.286, alpha: 1)  // #236049
        }),
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.702, green: 0.749, blue: 1.000, alpha: 1)  // #B3BFFF
                : UIColor(red: 0.227, green: 0.263, blue: 0.471, alpha: 1)  // #3A4378
        }),
    Color(
        uiColor: UIColor { traits in
            traits.userInterfaceStyle == .dark
                ? UIColor(red: 0.965, green: 0.663, blue: 0.745, alpha: 1)  // #F6A9BE
                : UIColor(red: 0.510, green: 0.188, blue: 0.298, alpha: 1)  // #82304C
        })
]

/// Wraps an incoming group bubble with Signal / WhatsApp / iMessage outer attribution:
/// sender name outside & above (first in burst), 28pt circular avatar outside bottom-left
/// (last in burst, with matching empty spacer earlier in burst), pure 1:1 bubble interior.
struct VipiGroupIncomingOuterFrame<Bubble: View>: View {
    let senderID: UUID
    let senderName: String
    let burst: GroupBurstFlags
    @ViewBuilder var bubble: () -> Bubble

    private let avatarSize: CGFloat = 28
    private let avatarGap: CGFloat = 8

    var body: some View {
        let slot = groupSenderSlot(senderID)
        VStack(alignment: .leading, spacing: 3) {
            if burst.showSenderName {
                Text(senderName)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(groupNameTints[slot])
                    .lineLimit(1)
                    .accessibilityAddTraits(.isHeader)
                    .padding(.leading, avatarSize + avatarGap + 4)
            }
            HStack(alignment: .bottom, spacing: avatarGap) {
                if burst.showSenderAvatar {
                    Circle()
                        .fill(groupAvatarFills[slot])
                        .frame(width: avatarSize, height: avatarSize)
                        .overlay(
                            Text(groupSenderInitials(senderName))
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundStyle(VipiDesign.ink)
                        )
                        .accessibilityHidden(true)
                } else {
                    Color.clear
                        .frame(width: avatarSize, height: 1)
                        .accessibilityHidden(true)
                }
                bubble()
            }
        }
    }
}
