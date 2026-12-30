import SwiftUI
import UIKit
import VipiCore

/// In-app `"Me"` quick capture / preview sheet offering Translate/Grammar, Photo Vision OCR,
/// Immersion Browser, and local clipboard copy actions before cleaning up staged files on close.
struct ShareMeCaptureSheet: View {
    let route: ShareHostCoordinator.MeQuickCaptureRoute
    var personalDisplayName: String? = nil
    let onPromote: (ShareHostCoordinator.MePromotion) -> Void
    let onDismiss: () -> Void

    @State private var copied = false

    private var firstText: String? {
        let joined = route.manifest.items
            .compactMap(\.descriptor.textOrURL)
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
            .joined(separator: "\n")
        return joined.isEmpty ? nil : joined
    }

    private var firstImage: (url: URL, filename: String)? {
        for item in route.manifest.items where item.descriptor.kind == .image {
            if let rel = item.relativePath, let url = route.resolvedFileURLs[rel] {
                return (url, item.descriptor.filename)
            }
        }
        return nil
    }

    private var firstHttpsURL: URL? {
        guard let raw = firstText, ImmersionBrowserUrlPolicy.isAllowedHttpsUrl(raw) else { return nil }
        return URL(string: raw)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if let text = firstText {
                        Text(text)
                            .font(.body)
                            .foregroundStyle(VipiDesign.ink)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14)
                            .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    }
                    ForEach(Array(route.manifest.items.enumerated()), id: \.offset) { _, item in
                        if let rel = item.relativePath {
                            itemCard(item: item, fileURL: route.resolvedFileURLs[rel])
                        }
                    }
                    actionButtons
                    Text("Staged files are cleaned up automatically when you close this preview.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                }
                .padding(16)
            }
            .background(VipiDesign.canvas)
            .navigationTitle(PersonalFloorLabel.resolve(displayName: personalDisplayName))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done", action: onDismiss)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    @ViewBuilder private func itemCard(item: StagedShareItem, fileURL: URL?) -> some View {
        let formattedSize = ByteCountFormatter.string(fromByteCount: item.descriptor.sizeBytes, countStyle: .file)
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 10) {
                Image(systemName: Self.iconName(for: item.descriptor.kind))
                    .foregroundStyle(VipiDesign.highlight)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: item.descriptor.filename)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.ink)
                    Text(verbatim: "\(item.descriptor.mimeType) · \(formattedSize)")
                        .font(.caption)
                        .foregroundStyle(VipiDesign.secondary)
                }
                Spacer(minLength: 0)
            }
            if let fileURL, item.descriptor.kind == .audio || item.descriptor.kind == .video {
                LocalMediaPlayer(url: fileURL, video: item.descriptor.kind == .video)
            }
        }
        .padding(14)
        .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
    }

    private var actionButtons: some View {
        VStack(spacing: 10) {
            if let img = firstImage {
                Button {
                    onPromote(.ocr(shareID: route.shareID, imageURL: img.url, filename: img.filename))
                } label: {
                    Label("Read Text (OCR)", systemImage: "text.viewfinder")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent)
                .foregroundStyle(VipiDesign.onHighlight)
            }
            if let url = firstHttpsURL {
                Button {
                    onPromote(.browser(shareID: route.shareID, url: url))
                } label: {
                    Label("Open in Browser", systemImage: "safari")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent)
                .foregroundStyle(VipiDesign.onHighlight)
            }
            if let text = firstText {
                Button {
                    onPromote(.translateGrammar(shareID: route.shareID, text: text))
                } label: {
                    Label("Translate / Grammar", systemImage: "text.magnifyingglass")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.bordered)
            }
            Button {
                if let text = firstText {
                    UIPasteboard.general.string = text
                } else if let name = route.manifest.items.first?.descriptor.filename {
                    UIPasteboard.general.string = name
                }
                copied = true
            } label: {
                Label(copied ? "Copied" : "Copy", systemImage: copied ? "checkmark" : "doc.on.doc")
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            .buttonStyle(.bordered)
        }
    }

    private static func iconName(for kind: SharePayloadKind) -> String {
        switch kind {
        case .image: return "photo"
        case .video: return "film"
        case .audio: return "waveform"
        case .historyBackup: return "externaldrive.badge.timemachine"
        case .avatarPack: return "person.crop.circle.badge.plus"
        default: return "doc"
        }
    }
}

/// Host sheet for `WAYFIND`, `IMPORT_AVATAR_PACK`, and `CUSTOM_SOUND_CANDIDATE` shares.
struct ShareSpecialToolSheet: View {
    let route: ShareHostCoordinator.SpecialToolRoute
    let onSendText: (ShareTargetEntry, String) -> Void
    let onDismiss: () -> Void

    @Environment(\.openURL) private var openURL
    @State private var copied = false

    private var titleKey: LocalizedStringKey {
        switch route.kind {
        case .wayfind: return "Wayfind"
        case .avatarPack: return "Import avatar pack"
        case .customSound: return "Use as sound"
        }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    toolBody
                    Text("Staged files are cleaned up automatically when you close this preview.")
                        .font(.footnote)
                        .foregroundStyle(VipiDesign.secondary)
                }
                .padding(16)
            }
            .background(VipiDesign.canvas)
            .navigationTitle(titleKey)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done", action: onDismiss)
                }
            }
        }
        .presentationDetents([.medium, .large])
    }

    @ViewBuilder private var toolBody: some View {
        switch route.kind {
        case .wayfind(let rawLocation, let openableURL):
            Text("Your location share is ready.")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
            Text(verbatim: rawLocation)
                .font(.body)
                .foregroundStyle(VipiDesign.ink)
                .padding(14)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(VipiDesign.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            if let openableURL {
                Button {
                    openURL(openableURL)
                } label: {
                    Label("Open in Maps", systemImage: "map")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.borderedProminent)
                .foregroundStyle(VipiDesign.onHighlight)
            }
            if !route.target.isMe {
                Button {
                    onSendText(route.target, rawLocation)
                } label: {
                    Label("Send", systemImage: "paperplane.fill")
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.bordered)
            }
            Button {
                UIPasteboard.general.string = rawLocation
                copied = true
            } label: {
                Label(copied ? "Copied" : "Copy link", systemImage: copied ? "checkmark" : "doc.on.doc")
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
            .buttonStyle(.bordered)

        case .avatarPack(_, let filename, let sizeBytes):
            let formattedSize = ByteCountFormatter.string(fromByteCount: sizeBytes, countStyle: .file)
            Label("Avatar pack ready", systemImage: "person.crop.circle.badge.plus")
                .font(.headline)
            Text(verbatim: "\(filename) · \(formattedSize)")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)

        case .customSound(let fileURL, let filename, let durationMs, let sizeBytes):
            let formattedSize = ByteCountFormatter.string(fromByteCount: sizeBytes, countStyle: .file)
            let durLabel = durationMs.map { String(format: "%.1fs · ", Double($0) / 1000.0) } ?? ""
            Label("Custom sound clip ready", systemImage: "waveform")
                .font(.headline)
            Text(verbatim: "\(filename) · \(durLabel)\(formattedSize)")
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
            if let fileURL {
                LocalMediaPlayer(url: fileURL, video: false)
            }
        }
    }
}
