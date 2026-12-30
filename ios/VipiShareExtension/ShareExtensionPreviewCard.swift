import AVFoundation
import CoreGraphics
import CoreMedia
import Foundation
import ImageIO
import SwiftUI
import UIKit
import VipiCore

/// Rich warm editorial preview card displaying the shared photo thumbnail, video frame,
/// file icon + filename + size badge, link domain card, audio waveform card, or quote preview.
struct ShareExtensionPreviewCard: View {
    let manifest: StagedShareManifest
    let shareDirectoryURL: URL?

    @State private var thumbnailImage: UIImage?
    @State private var secondaryThumbnail: UIImage?

    private var primaryItem: StagedShareItem? { manifest.items.first }

    var body: some View {
        if let primary = primaryItem {
            VStack(alignment: .leading, spacing: 8) {
                cardBody(for: primary)
                if manifest.items.count > 1 || manifest.truncatedCount > 0 || primary.spoofedExtension {
                    footerPills(for: primary)
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                ShareExtensionPalette.surface,
                in: RoundedRectangle(cornerRadius: 18, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .strokeBorder(ShareExtensionPalette.separator, lineWidth: 1)
            )
            .task(id: manifest.id) {
                await loadThumbnails()
            }
        }
    }

    @ViewBuilder private func cardBody(for item: StagedShareItem) -> some View {
        switch item.descriptor.kind {
        case .image:
            imagePreview(item)
        case .video:
            videoPreview(item)
        case .url:
            linkPreview(item)
        case .location:
            locationPreview(item)
        case .audio:
            audioPreview(item)
        case .text:
            textQuotePreview(item)
        case .file, .historyBackup, .avatarPack:
            filePreview(item)
        }
    }

    private func imagePreview(_ item: StagedShareItem) -> some View {
        HStack(spacing: 12) {
            ZStack(alignment: .bottomTrailing) {
                if let thumbnailImage {
                    Image(uiImage: thumbnailImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: 72, height: 72)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                } else {
                    previewIconTile(symbol: "photo.fill", accent: ShareExtensionPalette.accent, size: 72)
                }
                if manifest.items.count > 1 {
                    Text(verbatim: "+\(manifest.items.count - 1)")
                        .font(.caption2.weight(.bold))
                        .foregroundStyle(ShareExtensionPalette.onAccent)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(ShareExtensionPalette.accent, in: Capsule())
                        .overlay(Capsule().strokeBorder(ShareExtensionPalette.surface, lineWidth: 1.5))
                        .padding(4)
                }
            }
            if let secondaryThumbnail, manifest.items.count > 1 {
                Image(uiImage: secondaryThumbnail)
                    .resizable()
                    .scaledToFill()
                    .frame(width: 38, height: 72)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    .opacity(0.92)
            }
            VStack(alignment: .leading, spacing: 5) {
                let count = manifest.items.count
                Text(
                    verbatim: count > 1
                        ? String(localized: "\(count) photos")
                        : item.descriptor.filename
                )
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(ShareExtensionPalette.ink)
                .lineLimit(2)
                HStack(spacing: 6) {
                    metaBadge(
                        ShareExtensionFormatters.fileExtensionLabel(
                            filename: item.descriptor.filename,
                            mimeType: item.descriptor.mimeType
                        )
                    )
                    metaBadge(ShareExtensionFormatters.formatBytes(totalSizeBytes))
                }
            }
            Spacer(minLength: 0)
        }
    }

    private func videoPreview(_ item: StagedShareItem) -> some View {
        HStack(spacing: 12) {
            ZStack {
                if let thumbnailImage {
                    Image(uiImage: thumbnailImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: 76, height: 72)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                } else {
                    previewIconTile(symbol: "film.fill", accent: ShareExtensionPalette.accent, size: 72)
                }
                Image(systemName: "play.fill")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(ShareExtensionPalette.onAccent)
                    .frame(width: 30, height: 30)
                    .background(ShareExtensionPalette.accent.opacity(0.9), in: Circle())
                    .overlay(Circle().strokeBorder(Color.white.opacity(0.55), lineWidth: 1))
            }
            .frame(width: 76, height: 72)
            VStack(alignment: .leading, spacing: 5) {
                Text(verbatim: item.descriptor.filename)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(ShareExtensionPalette.ink)
                    .lineLimit(2)
                HStack(spacing: 6) {
                    metaBadge(String(localized: "Video"))
                    if let durationMs = item.descriptor.durationMs, durationMs > 0 {
                        metaBadge(ShareExtensionFormatters.formatDuration(ms: durationMs))
                    }
                    metaBadge(ShareExtensionFormatters.formatBytes(totalSizeBytes))
                }
            }
            Spacer(minLength: 0)
        }
    }

    private func linkPreview(_ item: StagedShareItem) -> some View {
        let rawURL = item.descriptor.textOrURL ?? ""
        let host = ShareExtensionFormatters.extractHost(from: rawURL)
        return HStack(alignment: .top, spacing: 12) {
            previewIconTile(symbol: "globe", accent: ShareExtensionPalette.accent, size: 54)
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Text(verbatim: host)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(ShareExtensionPalette.ink)
                        .lineLimit(1)
                    metaBadge(String(localized: "Link"))
                }
                Text(verbatim: rawURL)
                    .font(.caption)
                    .foregroundStyle(ShareExtensionPalette.secondaryInk)
                    .lineLimit(2)
                    .truncationMode(.middle)
            }
            Spacer(minLength: 0)
        }
    }

    private func locationPreview(_ item: StagedShareItem) -> some View {
        let raw = item.descriptor.textOrURL ?? ""
        return HStack(spacing: 12) {
            previewIconTile(symbol: "map.fill", accent: ShareExtensionPalette.accent, size: 54)
            VStack(alignment: .leading, spacing: 4) {
                Text("Shared location")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(ShareExtensionPalette.ink)
                Text(verbatim: raw)
                    .font(.caption)
                    .foregroundStyle(ShareExtensionPalette.secondaryInk)
                    .lineLimit(2)
                    .truncationMode(.middle)
            }
            Spacer(minLength: 0)
        }
    }

    private func audioPreview(_ item: StagedShareItem) -> some View {
        let isSoundCandidate =
            manifest.items.count == 1
            && (item.descriptor.durationMs.map { $0 >= 1 && $0 <= ShareTargetPolicy.maxCustomSoundDurationMs } ?? false)
        return HStack(spacing: 12) {
            previewIconTile(symbol: "waveform", accent: ShareExtensionPalette.accent, size: 54)
            VStack(alignment: .leading, spacing: 5) {
                Text(verbatim: item.descriptor.filename)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(ShareExtensionPalette.ink)
                    .lineLimit(1)
                HStack(spacing: 6) {
                    if let durationMs = item.descriptor.durationMs, durationMs > 0 {
                        metaBadge(ShareExtensionFormatters.formatDuration(ms: durationMs))
                    }
                    metaBadge(ShareExtensionFormatters.formatBytes(item.descriptor.sizeBytes))
                    if isSoundCandidate {
                        Text("Sound-ready")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(ShareExtensionPalette.goldInk)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(ShareExtensionPalette.goldWash, in: Capsule())
                    }
                }
            }
            Spacer(minLength: 0)
        }
    }

    private func textQuotePreview(_ item: StagedShareItem) -> some View {
        let snippet = ShareExtensionFormatters.truncatedQuote(item.descriptor.textOrURL ?? "")
        let wordCount = (item.descriptor.textOrURL ?? "").split(whereSeparator: { $0.isWhitespace }).count
        return HStack(alignment: .top, spacing: 10) {
            RoundedRectangle(cornerRadius: 2, style: .continuous)
                .fill(ShareExtensionPalette.accent)
                .frame(width: 3)
                .padding(.vertical, 2)
            VStack(alignment: .leading, spacing: 6) {
                Text(verbatim: snippet)
                    .font(.system(.subheadline, design: .serif))
                    .foregroundStyle(ShareExtensionPalette.ink)
                    .lineSpacing(3)
                    .lineLimit(4)
                    .fixedSize(horizontal: false, vertical: true)
                HStack(spacing: 6) {
                    metaBadge(String(localized: "Text"))
                    if wordCount > 0 {
                        metaBadge(String(localized: "\(wordCount) words"))
                    }
                }
            }
            Spacer(minLength: 0)
        }
        .fixedSize(horizontal: false, vertical: true)
    }

    private func filePreview(_ item: StagedShareItem) -> some View {
        let symbol = ShareExtensionFormatters.fileSymbol(
            filename: item.descriptor.filename,
            mimeType: item.descriptor.mimeType,
            kind: item.descriptor.kind
        )
        let extLabel = ShareExtensionFormatters.fileExtensionLabel(
            filename: item.descriptor.filename,
            mimeType: item.descriptor.mimeType
        )
        return HStack(spacing: 12) {
            previewIconTile(symbol: symbol, accent: ShareExtensionPalette.accent, size: 58)
            VStack(alignment: .leading, spacing: 5) {
                Text(verbatim: item.descriptor.filename)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(ShareExtensionPalette.ink)
                    .lineLimit(2)
                    .truncationMode(.middle)
                HStack(spacing: 6) {
                    metaBadge(extLabel)
                    metaBadge(ShareExtensionFormatters.formatBytes(totalSizeBytes))
                }
            }
            Spacer(minLength: 0)
        }
    }

    private func footerPills(for item: StagedShareItem) -> some View {
        HStack(spacing: 6) {
            if manifest.items.count > 1 {
                metaBadge(String(localized: "\(manifest.items.count) items"))
            }
            if manifest.truncatedCount > 0 {
                Text("Only first 10 included")
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(ShareExtensionPalette.goldInk)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 3)
                    .background(ShareExtensionPalette.goldWash, in: Capsule())
            }
            if item.spoofedExtension {
                Label("Type verified", systemImage: "checkmark.shield.fill")
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(ShareExtensionPalette.accent)
                    .padding(.horizontal, 7)
                    .padding(.vertical, 3)
                    .background(ShareExtensionPalette.selectionWash, in: Capsule())
            }
            Spacer(minLength: 0)
        }
    }

    private func previewIconTile(symbol: String, accent: Color, size: CGFloat) -> some View {
        Image(systemName: symbol)
            .font(.system(size: size * 0.40, weight: .medium))
            .foregroundStyle(accent)
            .frame(width: size, height: size)
            .background(
                ShareExtensionPalette.surfaceMuted,
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(ShareExtensionPalette.separator, lineWidth: 0.75)
            )
            .accessibilityHidden(true)
    }

    private func metaBadge(_ text: String) -> some View {
        Text(verbatim: text)
            .font(.caption2.weight(.semibold))
            .foregroundStyle(ShareExtensionPalette.secondaryInk)
            .padding(.horizontal, 7)
            .padding(.vertical, 3)
            .background(ShareExtensionPalette.surfaceMuted, in: Capsule())
    }

    private var totalSizeBytes: Int64 {
        manifest.items.reduce(0) { $0 + max(0, $1.descriptor.sizeBytes) }
    }

    private func loadThumbnails() async {
        guard let dir = shareDirectoryURL else { return }
        let itemsToLoad = Array(manifest.items.prefix(2))
        let loaded = await Task.detached(priority: .userInitiated) { () -> (Data?, Data?) in
            guard let first = itemsToLoad.first,
                let rel = first.relativePath,
                let url = ShareExtensionAvatarLoader.validatedMediaURL(relativePath: rel, shareDirectoryURL: dir)
            else { return (nil, nil) }
            let primaryData: Data?
            switch first.descriptor.kind {
            case .image:
                primaryData = Self.makeImageThumbnailJPEG(url: url, maxPixelSize: 280)
            case .video:
                primaryData = await Self.makeVideoThumbnailJPEG(url: url, maxPixelSize: 280)
            default:
                primaryData = nil
            }
            let secondData: Data?
            if itemsToLoad.count > 1,
                itemsToLoad[1].descriptor.kind == .image,
                let secondRel = itemsToLoad[1].relativePath,
                let secondURL = ShareExtensionAvatarLoader.validatedMediaURL(
                    relativePath: secondRel, shareDirectoryURL: dir)
            {
                secondData = Self.makeImageThumbnailJPEG(
                    url: secondURL,
                    maxPixelSize: 200
                )
            } else {
                secondData = nil
            }
            return (primaryData, secondData)
        }.value
        if let firstData = loaded.0 {
            thumbnailImage = UIImage(data: firstData)
        }
        if let secondData = loaded.1 {
            secondaryThumbnail = UIImage(data: secondData)
        }
    }

    private nonisolated static func makeImageThumbnailJPEG(url: URL, maxPixelSize: Int) -> Data? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixelSize,
            kCGImageSourceShouldCacheImmediately: false
        ]
        guard let thumb = CGImageSourceCreateThumbnailAtIndex(source, 0, options as CFDictionary) else {
            return nil
        }
        return UIImage(cgImage: thumb).jpegData(compressionQuality: 0.78)
    }

    private nonisolated static func makeVideoThumbnailJPEG(url: URL, maxPixelSize: Int) async -> Data? {
        let asset = AVURLAsset(url: url)
        let generator = AVAssetImageGenerator(asset: asset)
        generator.appliesPreferredTrackTransform = true
        generator.maximumSize = CGSize(width: maxPixelSize, height: maxPixelSize)
        guard
            let (frame, _) = try? await generator.image(
                at: CMTime(seconds: 0.1, preferredTimescale: 600)
            )
        else { return nil }
        return UIImage(cgImage: frame).jpegData(compressionQuality: 0.78)
    }
}
