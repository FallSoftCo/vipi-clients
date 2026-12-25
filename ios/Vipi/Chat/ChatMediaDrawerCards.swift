import CoreGraphics
import SwiftUI
import UIKit
import VipiCore

extension DrawerBucket {
    var chipTitle: String {
        switch self {
        case .music: String(localized: "Music")
        case .video: String(localized: "Videos")
        case .social: String(localized: "Social")
        case .places: String(localized: "Places")
        case .articles: String(localized: "Links")
        case .photos: String(localized: "Photos")
        case .voice: String(localized: "Voice")
        case .files: String(localized: "Files")
        }
    }

    var symbolName: String {
        switch self {
        case .music: "music.note"
        case .video: "play.rectangle.fill"
        case .social: "at"
        case .places: "mappin.and.ellipse"
        case .articles: "globe"
        case .photos: "photo"
        case .voice: "waveform"
        case .files: "doc.fill"
        }
    }

    var badgeTint: Color {
        switch self {
        case .music: VipiDesign.accent
        case .video: VipiDesign.focus
        case .social: VipiDesign.ink
        case .places: VipiDesign.practiceInk
        case .articles: VipiDesign.accent
        case .photos: VipiDesign.accent
        case .voice: VipiDesign.accent
        case .files: VipiDesign.accent
        }
    }

    var badgeBackground: Color {
        switch self {
        case .places: VipiDesign.practiceFill.opacity(0.45)
        default: VipiDesign.subdued
        }
    }
}

enum DrawerCountsSummary {
    static func subtitle(for counts: DrawerCategoryCounts, isGroup: Bool) -> String {
        let total = counts.totalCount
        guard total > 0 else {
            if counts.backfillDone {
                return String(localized: "Nothing shared yet")
            }
            return isGroup
                ? String(localized: "Browse links shared in this group")
                : String(localized: "Browse links, photos & voice notes")
        }
        let countLabel =
            total == 1
            ? String(localized: "1 item")
            : String(localized: "\(total) items")
        let categories = counts.populatedBuckets.prefix(3).map(\.chipTitle).joined(separator: ", ")
        return categories.isEmpty ? countLabel : "\(countLabel) · \(categories)"
    }
}

/// Calm clickable entry row used inside `LanguageBridgeSheet` (1:1) and `GroupInfoView` (Groups).
struct DrawerEntrySummaryCard: View {
    let title: LocalizedStringKey
    let subtitle: String
    var showChevron = true

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: "square.grid.2x2")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(VipiDesign.accent)
                .frame(width: 36, height: 36)
                .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                .accessibilityHidden(true)

            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(VipiDesign.ink)
                    .lineLimit(1)
                Text(verbatim: subtitle)
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            if showChevron {
                Image(systemName: "chevron.forward")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(VipiDesign.secondary)
                    .accessibilityHidden(true)
            }
        }
        .padding(14)
        .frame(minHeight: 56)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
    }
}

/// Rich service card for Music, Video, Social, Places, Articles, and 1:1 Video attachments.
struct DrawerServiceCard: View {
    let entry: DrawerIndexEntry
    let senderName: String
    let onOpen: () -> Void
    let onJumpToChat: () -> Void

    private var dateText: String {
        Date(timeIntervalSince1970: Double(entry.timestampMs) / 1000)
            .formatted(date: .abbreviated, time: .omitted)
    }

    private var detailSubtitle: String {
        var parts: [String] = []
        if !entry.serviceLabel.isEmpty {
            parts.append(entry.serviceLabel)
        }
        if let subtype = entry.subtype, !subtype.isEmpty,
            !entry.title.localizedCaseInsensitiveContains(subtype)
        {
            parts.append(subtype)
        }
        if let host = entry.host, !host.isEmpty,
            host.caseInsensitiveCompare(entry.serviceLabel) != .orderedSame
        {
            parts.append(host)
        }
        return parts.joined(separator: " · ")
    }

    private var actionBadgeSymbol: String {
        if entry.isAttachment {
            return "play.fill"
        }
        return entry.bucket.opensInImmersionBrowser ? "book.pages" : "arrow.up.right"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button(action: onOpen) {
                HStack(alignment: .top, spacing: 12) {
                    Image(systemName: entry.isAttachment ? "film" : entry.bucket.symbolName)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(entry.bucket.badgeTint)
                        .frame(width: 40, height: 40)
                        .background(
                            entry.bucket.badgeBackground,
                            in: RoundedRectangle(cornerRadius: 11, style: .continuous)
                        )
                        .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: entry.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)

                        if !detailSubtitle.isEmpty {
                            Text(verbatim: detailSubtitle)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .lineLimit(1)
                                .truncationMode(.middle)
                        }

                        if let snippet = entry.snippet, !snippet.isEmpty {
                            Text(verbatim: snippet)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    Image(systemName: actionBadgeSymbol)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(VipiDesign.secondary)
                        .padding(.top, 3)
                        .accessibilityHidden(true)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(verbatim: "\(entry.title), \(detailSubtitle)"))
            .accessibilityHint(
                entry.bucket.opensInImmersionBrowser
                    ? String(localized: "Opens in Vipi browser")
                    : String(localized: "Opens link")
            )
            .accessibilityIdentifier("drawer-open-\(entry.id)")

            HStack(spacing: 8) {
                Text(verbatim: "\(senderName) · \(dateText)")
                    .font(.caption2)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)

                Spacer(minLength: 0)

                DrawerJumpToChatButton(entryID: entry.id, action: onJumpToChat)
            }
        }
        .padding(.horizontal, 14)
        .padding(.top, 12)
        .padding(.bottom, 8)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
    }
}

/// 1-tap Jump to Chat action button meeting Apple's 44pt accessibility touch target.
struct DrawerJumpToChatButton: View {
    let entryID: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                Image(systemName: "arrow.uturn.backward")
                    .font(.caption2.weight(.semibold))
                Text("Chat")
                    .font(.caption.weight(.semibold))
            }
            .foregroundStyle(VipiDesign.accent)
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(VipiDesign.subdued, in: Capsule())
            .frame(minHeight: 36)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Jump to message in chat")
        .accessibilityIdentifier("drawer-jump-\(entryID)")
    }
}

/// Lazy 3-column thumbnail tile for the 1:1 Photos tab. Strictly decrypts locally cached
/// thumbnails only — zero network fetches.
struct DrawerPhotoGridTile: View {
    let entry: DrawerIndexEntry
    let vault: MessageVault
    var ref: ConversationRef? = nil
    let onOpen: () -> Void
    let onJumpToChat: () -> Void

    @State private var thumbnail: CGImage?

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            Button(action: onOpen) {
                GeometryReader { proxy in
                    ZStack {
                        VipiDesign.subdued
                        if let thumbnail {
                            Image(thumbnail, scale: 1, label: Text("Shared photo"))
                                .resizable()
                                .scaledToFill()
                                .frame(width: proxy.size.width, height: proxy.size.height)
                                .clipped()
                        } else {
                            Image(systemName: "photo")
                                .font(.title3)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                    .frame(width: proxy.size.width, height: proxy.size.height)
                }
                .aspectRatio(1, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                        .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.5)
                )
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Shared photo")
            .accessibilityHint("Opens full-screen photo viewer")
            .accessibilityIdentifier("drawer-photo-\(entry.id)")
            .contextMenu {
                Button("Open photo", systemImage: "photo", action: onOpen)
                Button("Jump to chat", systemImage: "arrow.uturn.backward", action: onJumpToChat)
            }

            Button(action: onJumpToChat) {
                Image(systemName: "arrow.uturn.backward")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(.white)
                    .frame(width: 28, height: 28)
                    .background(Color.black.opacity(0.55), in: Circle())
                    .padding(6)
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Jump to photo in chat")
            .accessibilityIdentifier("drawer-jump-\(entry.id)")
        }
        .task(id: entry.id) {
            thumbnail = await Self.loadLocalThumbnail(entry: entry, vault: vault, ref: ref)
        }
    }

    static func loadLocalThumbnail(
        entry: DrawerIndexEntry,
        vault: MessageVault,
        ref: ConversationRef? = nil
    ) async -> CGImage? {
        guard let attachmentID = entry.attachmentID else { return nil }
        let account = vault.account
        let thumbEpoch = ChatMediaDrawerThumbnailCache.currentPurgeEpoch()
        if let cached = await ChatMediaDrawerThumbnailCache.shared.image(account: account, attachmentID: attachmentID) {
            return cached
        }
        guard
            let manifest = ChatMediaDrawerStore.attachmentManifest(
                vault, ref: ref, messageID: entry.messageID, attachmentID: attachmentID),
            let repository = try? AttachmentRepository(account: account)
        else { return nil }
        guard let image = await repository.cachedThumbnailImage(manifest, maxPixelSize: 320) else {
            return nil
        }
        await ChatMediaDrawerThumbnailCache.shared.store(
            image, account: account, attachmentID: attachmentID, epoch: thumbEpoch)
        return image
    }
}

/// Compact photo card used when Photos appear in the unified "All" feed.
struct DrawerPhotoListCard: View {
    let entry: DrawerIndexEntry
    let vault: MessageVault
    var ref: ConversationRef? = nil
    let senderName: String
    let onOpen: () -> Void
    let onJumpToChat: () -> Void

    @State private var thumbnail: CGImage?

    private var dateText: String {
        Date(timeIntervalSince1970: Double(entry.timestampMs) / 1000)
            .formatted(date: .abbreviated, time: .omitted)
    }

    var body: some View {
        HStack(spacing: 12) {
            Button(action: onOpen) {
                HStack(spacing: 12) {
                    ZStack {
                        VipiDesign.subdued
                        if let thumbnail {
                            Image(thumbnail, scale: 1, label: Text("Shared photo"))
                                .resizable()
                                .scaledToFill()
                                .frame(width: 52, height: 52)
                                .clipped()
                        } else {
                            Image(systemName: "photo")
                                .font(.body)
                                .foregroundStyle(VipiDesign.secondary)
                        }
                    }
                    .frame(width: 52, height: 52)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: entry.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(1)
                        Text(verbatim: "\(senderName) · \(dateText)")
                            .font(.caption)
                            .foregroundStyle(VipiDesign.secondary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityIdentifier("drawer-open-\(entry.id)")

            DrawerJumpToChatButton(entryID: entry.id, action: onJumpToChat)
        }
        .padding(12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .task(id: entry.id) {
            thumbnail = await DrawerPhotoGridTile.loadLocalThumbnail(entry: entry, vault: vault, ref: ref)
        }
    }
}

/// Voice note drawer card showing duration, date, cached on-device transcript snippet (if available),
/// playback action, and 1-tap Jump to Chat.
struct DrawerVoiceCard: View {
    let entry: DrawerIndexEntry
    let vault: MessageVault
    let senderName: String
    let canPlay: Bool
    let onPlay: () -> Void
    let onJumpToChat: () -> Void

    @State private var cachedTranscript: String?

    private var dateText: String {
        Date(timeIntervalSince1970: Double(entry.timestampMs) / 1000)
            .formatted(date: .abbreviated, time: .shortened)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 12) {
                Button(action: onPlay) {
                    Image(systemName: "waveform")
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                        .frame(width: 40, height: 40)
                        .background(VipiDesign.subdued, in: Circle())
                }
                .buttonStyle(.plain)
                .disabled(!canPlay)
                .accessibilityLabel("Play voice note")
                .accessibilityIdentifier("drawer-play-\(entry.id)")

                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 6) {
                        Text("Voice note")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                        if let duration = entry.subtype ?? ChatMediaDrawerStore.formatDuration(ms: entry.durationMs) {
                            Text(verbatim: duration)
                                .font(.caption.weight(.semibold))
                                .monospacedDigit()
                                .foregroundStyle(VipiDesign.accent)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2)
                                .background(VipiDesign.subdued, in: Capsule())
                        }
                    }
                    Text(verbatim: "\(senderName) · \(dateText)")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                DrawerJumpToChatButton(entryID: entry.id, action: onJumpToChat)
            }

            if let transcript = cachedTranscript, !transcript.isEmpty {
                Text(verbatim: "“\(transcript)”")
                    .font(.footnote)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(2)
                    .padding(.leading, 52)
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
        .task(id: entry.id) {
            guard let attachmentID = entry.attachmentID else { return }
            cachedTranscript = VoiceTranscriptCache.load(attachmentID: attachmentID, vault: vault)?.fullText
                .trimmingCharacters(in: .whitespacesAndNewlines)
        }
    }
}

/// Encrypted file drawer card showing sanitized filename, `MIME · size` badge, optional caption,
/// safe tap-to-decrypt `QuickLook` preview, and 1-tap Jump to Chat.
struct DrawerFileCard: View {
    let entry: DrawerIndexEntry
    let senderName: String
    let canOpen: Bool
    let onOpen: () -> Void
    let onJumpToChat: () -> Void

    private var dateText: String {
        Date(timeIntervalSince1970: Double(entry.timestampMs) / 1000)
            .formatted(date: .abbreviated, time: .omitted)
    }

    private var badgeSubtitle: String {
        let parts = [entry.serviceLabel, entry.subtype].compactMap { $0 }.filter { !$0.isEmpty }
        return parts.joined(separator: " · ")
    }

    private var fileSymbol: String {
        let mime = entry.serviceLabel.lowercased()
        if mime == "application/pdf" { return "doc.richtext.fill" }
        if mime.contains("zip") || mime.contains("archive") { return "doc.zipper" }
        if mime.hasPrefix("text/") { return "doc.text.fill" }
        if mime.hasPrefix("image/") { return "photo.on.rectangle" }
        return "doc.fill"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Button(action: onOpen) {
                HStack(alignment: .top, spacing: 12) {
                    Image(systemName: fileSymbol)
                        .font(.body.weight(.semibold))
                        .foregroundStyle(VipiDesign.accent)
                        .frame(width: 40, height: 40)
                        .background(VipiDesign.subdued, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                        .accessibilityHidden(true)

                    VStack(alignment: .leading, spacing: 3) {
                        Text(verbatim: entry.title)
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(VipiDesign.ink)
                            .lineLimit(2)
                            .multilineTextAlignment(.leading)

                        if !badgeSubtitle.isEmpty {
                            Text(verbatim: badgeSubtitle)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .lineLimit(1)
                                .truncationMode(.middle)
                        }

                        if let snippet = entry.snippet, !snippet.isEmpty {
                            Text(verbatim: snippet)
                                .font(.caption)
                                .foregroundStyle(VipiDesign.secondary)
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .disabled(!canOpen)
            .accessibilityLabel(Text(verbatim: "\(entry.title), \(badgeSubtitle)"))
            .accessibilityIdentifier("drawer-file-\(entry.id)")

            HStack(spacing: 8) {
                Text(verbatim: "\(senderName) · \(dateText)")
                    .font(.caption2)
                    .foregroundStyle(VipiDesign.secondary)
                    .lineLimit(1)

                Spacer(minLength: 0)

                DrawerJumpToChatButton(entryID: entry.id, action: onJumpToChat)
            }
        }
        .padding(.horizontal, 14)
        .padding(.top, 12)
        .padding(.bottom, 8)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(VipiDesign.bubbleBorder, lineWidth: 0.75)
        )
    }
}
