import Foundation
import SwiftUI
import Testing
import UIKit
import VipiCore
import XCTest

@testable import Vipi

/// Real invariant tests for the unified 1:1 + Group Conversation component library.
@Suite("Unified Conversation Parity")
struct UnifiedConversationParityTests {
    private func sampleManifest(kind: AttachmentKind) -> AttachmentManifest {
        AttachmentManifest(
            version: 1,
            id: UUID().uuidString.lowercased(),
            kind: kind,
            key: Data(repeating: 0x42, count: 32),
            original: MediaPart(
                blobID: UUID().uuidString.lowercased(),
                role: "original",
                plaintextBytes: 100,
                ciphertextBytes: 128,
                ciphertextSHA256: String(repeating: "a", count: 64)
            ),
            thumbnail: nil,
            filename: kind == .photo ? "photo.jpg" : (kind == .voice ? "voice.m4a" : "doc.pdf"),
            contentType: kind == .photo ? "image/jpeg" : (kind == .voice ? "audio/mp4" : "application/pdf"),
            width: kind == .photo ? 1024 : nil,
            height: kind == .photo ? 768 : nil,
            durationMillis: kind == .voice ? 4200 : nil
        )
    }

    @Test("Group and direct voice draft keys are isolated on identical UUIDs")
    func groupAndDirectVoiceDraftKeysDoNotCollide() throws {
        let dir = FileManager.default.temporaryDirectory
            .appendingPathComponent("vipi-parity-ios-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dir) }

        let account = UUID()
        let sharedID = UUID()
        let vault = try MessageVault(account: account, directory: dir)
        let directManifest = sampleManifest(kind: .voice)
        let groupManifest = sampleManifest(kind: .voice)

        let directKey = sharedID.uuidString.lowercased()
        let groupKey = "group:\(sharedID.uuidString.lowercased())"
        try vault.transaction {
            try vault.put("voice-compose", directKey, JSONEncoder().encode(directManifest))
            try vault.put("voice-compose", groupKey, JSONEncoder().encode(groupManifest))
        }

        let loadedDirect = try vault.readTransaction {
            try vault.get("voice-compose", directKey).map {
                try JSONDecoder().decode(AttachmentManifest.self, from: $0)
            }
        }
        let loadedGroup = try vault.readTransaction {
            try vault.get("voice-compose", groupKey).map {
                try JSONDecoder().decode(AttachmentManifest.self, from: $0)
            }
        }
        #expect(loadedDirect?.id == directManifest.id)
        #expect(loadedGroup?.id == groupManifest.id)
        #expect(loadedDirect?.id != loadedGroup?.id)
    }

    @Test("Group unread digest counts real photo and voice attachments")
    func groupUnreadDigestCountsRealAttachments() {
        let photo = sampleManifest(kind: .photo)
        let voice = sampleManifest(kind: .voice)
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)

        var messages: [UnreadDigestMessage] = (0..<12).map { idx in
            UnreadDigestMessage(
                id: UUID(), timestampMs: nowMs + Int64(idx * 1000), text: "Message \(idx)",
                isFromSelf: false, replyToSenderIsSelf: false,
                linkPreviewURL: nil, linkPreviewTitle: nil,
                photoCount: 0, voiceCount: 0
            )
        }
        messages.append(
            UnreadDigestMessage(
                id: UUID(), timestampMs: nowMs + 13_000, text: "Photo",
                isFromSelf: false, replyToSenderIsSelf: false,
                linkPreviewURL: nil, linkPreviewTitle: nil,
                photoCount: [photo].filter { $0.kind == .photo }.count,
                voiceCount: [photo].filter { $0.kind == .voice }.count
            )
        )
        for offset in 0..<2 {
            messages.append(
                UnreadDigestMessage(
                    id: UUID(), timestampMs: nowMs + Int64(14_000 + offset * 1000), text: "Voice message",
                    isFromSelf: false, replyToSenderIsSelf: false,
                    linkPreviewURL: nil, linkPreviewTitle: nil,
                    photoCount: [voice].filter { $0.kind == .photo }.count,
                    voiceCount: [voice].filter { $0.kind == .voice }.count
                )
            )
        }

        let digest = UnreadDigestBuilder.build(from: messages)
        #expect(digest != nil)
        #expect(digest?.rows.first { $0.category == .photos }?.count == 1)
        #expect(digest?.rows.first { $0.category == .voiceNotes }?.count == 2)
    }

    @Test("GroupMessage media-only placeholder parity matches ChatItem")
    func groupMediaPlaceholderParity() {
        let photo = sampleManifest(kind: .photo)
        let voice = sampleManifest(kind: .voice)
        let video = sampleManifest(kind: .video)
        let file = sampleManifest(kind: .file)

        #expect(ChatItem.isPhotoOnlyPlaceholder(text: "Photo", attachments: [photo]))
        #expect(ChatItem.isVoiceOnlyPlaceholder(text: "Voice message", attachments: [voice]))
        #expect(ChatItem.isVideoOnlyPlaceholder(text: "Video", attachments: [video]))
        #expect(ChatItem.isFileOnlyPlaceholder(text: "doc.pdf", attachments: [file]))
        #expect(!ChatItem.isMediaOnlyPlaceholder(text: "Sunset over the bay!", attachments: [photo]))
    }

    @Test("Group burst flags show outer name only on first and avatar only on last")
    func groupBurstGroupingFlags() {
        let maya = UUID(uuidString: "11111111-1111-4111-8111-111111111111")!
        let kenji = UUID(uuidString: "22222222-2222-4222-8222-222222222222")!
        let me = UUID(uuidString: "33333333-3333-4333-8333-333333333333")!

        #expect(
            computeGroupBurstFlags(
                senderID: maya, isOutgoing: false, previousSenderID: nil, nextSenderID: nil)
                == GroupBurstFlags(showSenderName: true, showSenderAvatar: true)
        )
        #expect(
            computeGroupBurstFlags(
                senderID: maya, isOutgoing: false, previousSenderID: nil, nextSenderID: maya)
                == GroupBurstFlags(showSenderName: true, showSenderAvatar: false)
        )
        #expect(
            computeGroupBurstFlags(
                senderID: maya, isOutgoing: false, previousSenderID: maya, nextSenderID: kenji)
                == GroupBurstFlags(showSenderName: false, showSenderAvatar: true)
        )
        #expect(
            computeGroupBurstFlags(
                senderID: maya, isOutgoing: false, previousSenderID: maya, nextSenderID: maya)
                == GroupBurstFlags(showSenderName: false, showSenderAvatar: false)
        )
        #expect(
            computeGroupBurstFlags(
                senderID: kenji, isOutgoing: false, previousSenderID: maya, nextSenderID: nil)
                == GroupBurstFlags(showSenderName: true, showSenderAvatar: true)
        )
        #expect(
            computeGroupBurstFlags(
                senderID: me, isOutgoing: true, previousSenderID: maya, nextSenderID: kenji)
                == GroupBurstFlags(showSenderName: false, showSenderAvatar: false)
        )
    }
}

/// Real-hardware iPhone SE side-by-side visual parity snapshot harness using the exact
/// shared SwiftUI bubble, metadata, water scene, and composer primitives.
final class UnifiedConversationParitySnapshotTests: XCTestCase {
    @MainActor
    func testCaptureSideBySideParityScreenshotsOnDevice() throws {
        let samplePhoto = makeSamplePhoto()
        let directImage = renderSurface(isGroup: false, photo: samplePhoto)
        let groupImage = renderSurface(isGroup: true, photo: samplePhoto)

        let directData = try XCTUnwrap(directImage.pngData())
        let groupData = try XCTUnwrap(groupImage.pngData())
        XCTAssertGreaterThan(directData.count, 30_000, "1:1 snapshot must contain real rendered pixels")
        XCTAssertGreaterThan(groupData.count, 30_000, "Group snapshot must contain real rendered pixels")
        XCTAssertNotEqual(directData, groupData, "1:1 and Group snapshots must differ (sender header & subtitle)")

        let directAttachment = XCTAttachment(data: directData, uniformTypeIdentifier: "public.png")
        directAttachment.name = "fix2_ios_1on1.png"
        directAttachment.lifetime = .keepAlways
        add(directAttachment)

        let groupAttachment = XCTAttachment(data: groupData, uniformTypeIdentifier: "public.png")
        groupAttachment.name = "fix2_ios_group.png"
        groupAttachment.lifetime = .keepAlways
        add(groupAttachment)

        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        try directData.write(to: docs.appendingPathComponent("fix2_ios_1on1.png"))
        try groupData.write(to: docs.appendingPathComponent("fix2_ios_group.png"))
    }

    @MainActor
    private func renderSurface(isGroup: Bool, photo: UIImage) -> UIImage {
        let size = CGSize(width: 375, height: 667)
        let host = UIHostingController(
            rootView: ParityConversationPreview(isGroup: isGroup, photo: photo)
                .environment(\.colorScheme, .light)
        )
        host.view.frame = CGRect(origin: .zero, size: size)
        host.view.backgroundColor = .systemBackground
        let scene = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first
        let window: UIWindow
        if let scene {
            window = UIWindow(windowScene: scene)
            window.frame = CGRect(origin: .zero, size: size)
        } else {
            window = UIWindow(frame: CGRect(origin: .zero, size: size))
        }
        window.overrideUserInterfaceStyle = .light
        window.windowLevel = .alert + 1
        window.rootViewController = host
        window.makeKeyAndVisible()
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.35))

        let format = UIGraphicsImageRendererFormat()
        format.scale = 2.0
        format.opaque = true
        let image = UIGraphicsImageRenderer(size: size, format: format).image { ctx in
            if !window.drawHierarchy(in: window.bounds, afterScreenUpdates: true) {
                window.layer.render(in: ctx.cgContext)
            }
        }
        window.isHidden = true
        return image
    }

    private func makeSamplePhoto() -> UIImage {
        let size = CGSize(width: 472, height: 310)
        return UIGraphicsImageRenderer(size: size).image { ctx in
            let cg = ctx.cgContext
            let space = CGColorSpaceCreateDeviceRGB()
            let skyColors =
                [
                    UIColor(red: 0.26, green: 0.53, blue: 0.78, alpha: 1).cgColor,
                    UIColor(red: 0.96, green: 0.75, blue: 0.50, alpha: 1).cgColor
                ] as CFArray
            if let sky = CGGradient(colorsSpace: space, colors: skyColors, locations: [0, 1]) {
                cg.drawLinearGradient(
                    sky, start: .zero, end: CGPoint(x: 0, y: 205), options: [])
            }
            let waterColors =
                [
                    UIColor(red: 0.16, green: 0.38, blue: 0.55, alpha: 1).cgColor,
                    UIColor(red: 0.07, green: 0.19, blue: 0.28, alpha: 1).cgColor
                ] as CFArray
            if let water = CGGradient(colorsSpace: space, colors: waterColors, locations: [0, 1]) {
                cg.drawLinearGradient(
                    water, start: CGPoint(x: 0, y: 205), end: CGPoint(x: 0, y: 310), options: [])
            }
            cg.setFillColor(UIColor(red: 1.0, green: 0.93, blue: 0.70, alpha: 1).cgColor)
            cg.fillEllipse(in: CGRect(x: 310, y: 100, width: 68, height: 68))
        }
    }
}

private struct ParityConversationPreview: View {
    let isGroup: Bool
    let photo: UIImage

    private let mayaID = UUID(uuidString: "11111111-1111-4111-8111-111111111111")!
    private let kenjiID = UUID(uuidString: "22222222-2222-4222-8222-222222222222")!

    private func incomingTextBubble(_ text: String, time: String) -> some View {
        MessageBubbleRow(outgoing: false) {
            BubbleFooterColumnLayout(outgoing: false, spacing: 2) {
                Text(text)
                    .font(.subheadline)
                    .foregroundStyle(VipiDesign.messageInk(false))
                    .padding(.horizontal, 12)
                    .padding(.top, 8)
                VipiMessageMetadataRow(
                    messageID: UUID(), state: "delivered", outgoing: false,
                    displayedTime: time, isSaved: false,
                    showMutedBell: false, etiquetteNote: nil
                )
                .foregroundStyle(VipiDesign.messageSecondary(false))
                .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
            }
        }
    }

    private var voiceBubble: some View {
        MessageBubbleRow(outgoing: false) {
            BubbleFooterColumnLayout(outgoing: false, spacing: 2) {
                HStack(spacing: 8) {
                    Circle()
                        .fill(VipiDesign.highlight)
                        .frame(width: 30, height: 30)
                        .overlay(
                            Image(systemName: "play.fill")
                                .font(.caption.weight(.bold))
                                .foregroundStyle(VipiDesign.onHighlight)
                        )
                    HStack(spacing: 3) {
                        ForEach(
                            Array([8, 15, 21, 13, 22, 16, 11, 18, 13, 9].enumerated()),
                            id: \.offset
                        ) { idx, barH in
                            RoundedRectangle(cornerRadius: 1.5)
                                .fill(
                                    idx < 4
                                        ? VipiDesign.highlight
                                        : VipiDesign.secondary.opacity(0.42)
                                )
                                .frame(width: 3, height: CGFloat(barH))
                        }
                    }
                    Text("0:14")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.messageSecondary(false))
                }
                .padding(.horizontal, 10)
                .padding(.top, 8)
                VipiMessageMetadataRow(
                    messageID: UUID(), state: "delivered", outgoing: false,
                    displayedTime: "12:02 PM", isSaved: false,
                    showMutedBell: false, etiquetteNote: nil
                )
                .foregroundStyle(VipiDesign.messageSecondary(false))
                .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
            }
        }
    }

    var body: some View {
        let burst1 = computeGroupBurstFlags(
            senderID: mayaID, isOutgoing: false, previousSenderID: nil, nextSenderID: mayaID)
        let burst2 = computeGroupBurstFlags(
            senderID: mayaID, isOutgoing: false, previousSenderID: mayaID, nextSenderID: nil)
        let burstKenji = computeGroupBurstFlags(
            senderID: kenjiID, isOutgoing: false, previousSenderID: nil, nextSenderID: nil)
        VStack(spacing: 0) {
            // Header
            HStack(spacing: 10) {
                Image(systemName: "chevron.left")
                    .font(.body.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                Circle()
                    .fill(Color(red: 0.95, green: 0.84, blue: 0.73))
                    .frame(width: 34, height: 34)
                    .overlay(
                        Text(isGroup ? "KT" : "MC")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                    )
                VStack(alignment: .leading, spacing: 1) {
                    Text(isGroup ? "Kyoto Trip" : "Maya Chen")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                    Text(isGroup ? "4 members · 3 languages" : "EN ↔ JA · Practicing")
                        .font(.caption2)
                        .foregroundStyle(VipiDesign.secondary)
                }
                Spacer()
                Image(systemName: isGroup ? "person.3" : "ellipsis")
                    .font(.body)
                    .foregroundStyle(VipiDesign.ink)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(VipiDesign.canvas)
            .overlay(alignment: .bottom) { Divider().overlay(VipiDesign.separator) }

            // Timeline using real shared MessageBubbleRow + BubbleFooterColumnLayout + VipiMessageMetadataRow
            ZStack {
                ConversationWaterScene(mode: .incremental, motionEnabled: false)
                VStack(spacing: 8) {
                    if isGroup {
                        VStack(spacing: 3) {
                            VipiGroupIncomingOuterFrame(
                                senderID: mayaID, senderName: "Maya Chen", burst: burst1
                            ) {
                                incomingTextBubble("Meet at the station café at 9:30?", time: "12:00 PM")
                            }
                            VipiGroupIncomingOuterFrame(
                                senderID: mayaID, senderName: "Maya Chen", burst: burst2
                            ) {
                                incomingTextBubble("I grabbed a table by the window.", time: "12:00 PM")
                            }
                        }
                    } else {
                        VStack(spacing: 3) {
                            incomingTextBubble("Meet at the station café at 9:30?", time: "12:00 PM")
                            incomingTextBubble("I grabbed a table by the window.", time: "12:00 PM")
                        }
                    }

                    MessageBubbleRow(outgoing: true) {
                        BubbleFooterColumnLayout(outgoing: true, spacing: 2) {
                            VStack(alignment: .leading, spacing: 4) {
                                Image(uiImage: photo)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(width: 214, height: 128)
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                Text("View from the platform!")
                                    .font(.subheadline)
                                    .foregroundStyle(VipiDesign.messageInk(true))
                                    .padding(.horizontal, 6)
                            }
                            .padding(6)
                            VipiMessageMetadataRow(
                                messageID: UUID(), state: isGroup ? "accepted" : "read",
                                outgoing: true, displayedTime: "12:01 PM", isSaved: false,
                                showMutedBell: false, etiquetteNote: nil
                            )
                            .foregroundStyle(VipiDesign.messageSecondary(true))
                            .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
                        }
                    }

                    if isGroup {
                        VipiGroupIncomingOuterFrame(
                            senderID: kenjiID, senderName: "Kenji Sato", burst: burstKenji
                        ) {
                            voiceBubble
                        }
                    } else {
                        voiceBubble
                    }

                    MessageBubbleRow(outgoing: true) {
                        BubbleFooterColumnLayout(outgoing: true, spacing: 2) {
                            Text("On my way — extra matcha lattes!")
                                .font(.subheadline)
                                .foregroundStyle(VipiDesign.messageInk(true))
                                .padding(.horizontal, 12)
                                .padding(.top, 8)
                            VipiMessageMetadataRow(
                                messageID: UUID(), state: isGroup ? "accepted" : "delivered",
                                outgoing: true, displayedTime: "12:03 PM", isSaved: false,
                                showMutedBell: true, etiquetteNote: nil
                            )
                            .foregroundStyle(VipiDesign.messageSecondary(true))
                            .padding(.leading, 12).padding(.trailing, 10).padding(.bottom, 6)
                        }
                    }
                    Spacer()
                }
                .padding(.horizontal, 14)
                .padding(.top, 10)
            }

            // Shared composer dock
            HStack(alignment: .center, spacing: 8) {
                Image(systemName: "camera")
                    .font(.title3)
                    .foregroundStyle(VipiDesign.highlight)
                    .frame(width: 40, height: 40)
                HStack {
                    Text(isGroup ? "Message the group" : "Message")
                        .font(.body)
                        .foregroundStyle(VipiDesign.secondary)
                    Spacer()
                }
                .padding(.horizontal, 14)
                .frame(height: 44)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 22, style: .continuous)
                        .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
                )
                Circle()
                    .fill(VipiDesign.highlight)
                    .frame(width: 44, height: 44)
                    .overlay(
                        Image(systemName: "mic.fill")
                            .font(.body.weight(.semibold))
                            .foregroundStyle(VipiDesign.onHighlight)
                    )
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .background(VipiDesign.canvas)
            .overlay(alignment: .top) { Divider().overlay(VipiDesign.separator) }
        }
        .background(VipiDesign.canvas)
    }
}
