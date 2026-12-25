import Foundation
import QuickLook
import SwiftUI
import UIKit
import VipiCore

/// Helpers for formatting sanitized encrypted-file attachment metadata and staging verified,
/// non-executable decrypted copies for explicit user-initiated `QuickLook` preview.
enum EncryptedFilePreviewHelper {
    private static let previewDirPrefix = "vipi-file-preview-"

    static func sanitizedDisplayFilename(for manifest: AttachmentManifest) -> String {
        ShareTargetCore.sanitizeFilename(manifest.filename, fallback: "attachment.bin")
    }

    static func sanitizedMimeBadge(for manifest: AttachmentManifest) -> String {
        let raw = manifest.contentType.split(separator: ";", maxSplits: 1).first.map(String.init) ?? ""
        let cleaned = String(
            raw.trimmingCharacters(in: .whitespacesAndNewlines)
                .lowercased()
                .unicodeScalars
                .filter { $0.value >= 0x21 && $0.value <= 0x7E }
        )
        return cleaned.isEmpty ? "application/octet-stream" : cleaned
    }

    static func formattedSize(for manifest: AttachmentManifest) -> String {
        ByteCountFormatter.string(
            fromByteCount: Int64(max(0, manifest.original.plaintextBytes)),
            countStyle: .file
        )
    }

    static func badgeSubtitle(for manifest: AttachmentManifest) -> String {
        "\(sanitizedMimeBadge(for: manifest)) · \(formattedSize(for: manifest))"
    }

    static func symbolName(for manifest: AttachmentManifest) -> String {
        let mime = sanitizedMimeBadge(for: manifest)
        if mime == "application/pdf" { return "doc.richtext.fill" }
        if mime.contains("zip") || mime.contains("compressed") || mime.contains("archive") {
            return "doc.zipper"
        }
        if mime.hasPrefix("image/") { return "photo.on.rectangle" }
        if mime.hasPrefix("audio/") { return "waveform.circle" }
        if mime.hasPrefix("video/") { return "film" }
        if mime.hasPrefix("text/") { return "doc.text.fill" }
        return "doc.fill"
    }

    /// Re-verifies the decrypted file's magic bytes (blocking executables and active HTML/SVG markup)
    /// and stages it inside an isolated `0o700` / `FileProtectionType.complete` temporary directory
    /// under its sanitized filename for `QLPreviewController` or `ShareLink` export.
    static func stageVerifiedPreviewFile(
        decryptedURL: URL,
        manifest: AttachmentManifest,
        tempRoot: URL = FileManager.default.temporaryDirectory
    ) throws -> (directory: URL, file: URL) {
        let fm = FileManager.default
        let safeName = sanitizedDisplayFilename(for: manifest)
        let handle = try FileHandle(forReadingFrom: decryptedURL)
        defer { try? handle.close() }
        let header = (try? handle.read(upToCount: ShareTargetPolicy.maxMagicHeaderBytes)) ?? Data()

        let inspection = ShareTargetCore.inspectMagicBytes(
            header: header,
            declaredFilename: safeName,
            declaredMime: manifest.contentType
        )
        guard !inspection.rejected, !inspection.isExecutableOrActiveScript else {
            try? fm.removeItem(at: decryptedURL)
            throw MediaCryptography.Failure.invalidFile
        }

        let previewDir = tempRoot.appendingPathComponent(
            "\(previewDirPrefix)\(UUID().uuidString.lowercased())",
            isDirectory: true
        )
        try fm.createDirectory(
            at: previewDir,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.complete]
        )
        var mutableDir = previewDir
        var dirValues = URLResourceValues()
        dirValues.isExcludedFromBackup = true
        try? mutableDir.setResourceValues(dirValues)

        let targetURL = previewDir.appendingPathComponent(safeName, isDirectory: false)
        do {
            try fm.moveItem(at: decryptedURL, to: targetURL)
        } catch {
            try fm.copyItem(at: decryptedURL, to: targetURL)
            try? fm.removeItem(at: decryptedURL)
        }
        try fm.setAttributes(
            [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
            ofItemAtPath: targetURL.path
        )
        var mutableFile = targetURL
        var fileValues = URLResourceValues()
        fileValues.isExcludedFromBackup = true
        try? mutableFile.setResourceValues(fileValues)
        return (previewDir, targetURL)
    }

    @MainActor static func canQuickLookPreview(_ fileURL: URL) -> Bool {
        let ext = fileURL.pathExtension.lowercased()
        let blockedWebExtensions: Set<String> = [
            "html", "htm", "xhtml", "svg", "svgz", "webarchive", "mobileconfig"
        ]
        if blockedWebExtensions.contains(ext) {
            return false
        }
        return QLPreviewController.canPreview(fileURL as NSURL)
    }
}

/// Interactive encrypted `.file` chat bubble card for accepted 1:1 and Groups v2 messages.
/// Displays sanitized filename and `MIME · size` badge; never auto-downloads or auto-executes.
struct EncryptedFileAttachmentButton: View {
    let manifest: AttachmentManifest
    let available: Bool
    var outgoing: Bool = false
    let load: @MainActor () async throws -> URL

    @State private var showingPreview = false

    private var displayName: String {
        EncryptedFilePreviewHelper.sanitizedDisplayFilename(for: manifest)
    }

    private var badgeText: String {
        EncryptedFilePreviewHelper.badgeSubtitle(for: manifest)
    }

    var body: some View {
        Button {
            showingPreview = true
        } label: {
            HStack(spacing: 12) {
                Image(systemName: EncryptedFilePreviewHelper.symbolName(for: manifest))
                    .font(.body.weight(.semibold))
                    .foregroundStyle(outgoing ? VipiDesign.messageInk(true) : VipiDesign.accent)
                    .frame(width: 40, height: 40)
                    .background(
                        (outgoing ? Color.white.opacity(0.16) : VipiDesign.subdued),
                        in: RoundedRectangle(cornerRadius: 10, style: .continuous)
                    )
                    .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 3) {
                    Text(verbatim: displayName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(VipiDesign.messageInk(outgoing))
                        .lineLimit(2)
                        .multilineTextAlignment(.leading)
                    Text(verbatim: badgeText)
                        .font(.caption)
                        .foregroundStyle(VipiDesign.messageSecondary(outgoing))
                        .lineLimit(1)
                        .truncationMode(.middle)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(minHeight: 56)
            .background(
                (outgoing ? Color.black.opacity(0.10) : VipiDesign.canvas.opacity(0.65)),
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(VipiDesign.bubbleBorder.opacity(0.75), lineWidth: 0.75)
            )
            .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        }
        .buttonStyle(.plain)
        .disabled(!available)
        .accessibilityLabel(Text(verbatim: "\(displayName), \(badgeText)"))
        .accessibilityIdentifier("encrypted-file-attachment-\(manifest.id)")
        .sheet(isPresented: $showingPreview) {
            SafeEncryptedFilePreviewSheet(manifest: manifest, load: load)
        }
    }
}

/// Modal decrypt-on-demand document viewer presenting `QLPreviewController` (or safe `ShareLink`
/// export when `QuickLook` has no built-in previewer for the container) and wiping plaintext on exit.
struct SafeEncryptedFilePreviewSheet: View {
    let manifest: AttachmentManifest
    let load: @MainActor () async throws -> URL

    @Environment(\.dismiss) private var dismiss
    @Environment(\.scenePhase) private var scenePhase
    @State private var previewDirectory: URL?
    @State private var previewFileURL: URL?
    @State private var canQuickLook = false
    @State private var failed = false
    @State private var attempt = 0

    private var displayName: String {
        EncryptedFilePreviewHelper.sanitizedDisplayFilename(for: manifest)
    }

    private var badgeText: String {
        EncryptedFilePreviewHelper.badgeSubtitle(for: manifest)
    }

    var body: some View {
        NavigationStack {
            Group {
                if let previewFileURL {
                    if canQuickLook {
                        QuickLookFilePreviewRepresentable(fileURL: previewFileURL)
                            .ignoresSafeArea(edges: .bottom)
                    } else {
                        exportFallbackCard(fileURL: previewFileURL)
                    }
                } else if failed {
                    VStack(spacing: 12) {
                        Text("Couldn’t open this attachment.")
                            .foregroundStyle(VipiDesign.secondary)
                        Button("Try again") { attempt += 1 }
                            .buttonStyle(.borderedProminent)
                    }
                    .padding()
                } else {
                    ProgressView("Opening attachment…")
                        .padding()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(VipiDesign.canvas)
            .navigationTitle(Text(verbatim: displayName))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                if let previewFileURL {
                    ToolbarItem(placement: .topBarLeading) {
                        ShareLink(item: previewFileURL) {
                            Image(systemName: "square.and.arrow.up")
                                .accessibilityLabel(Text("Share"))
                        }
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
        .task(id: attempt) {
            await loadAndVerify()
        }
        .onChange(of: scenePhase) { _, phase in
            if phase == .background {
                cleanupPreviewFiles()
                dismiss()
            }
        }
        .onDisappear {
            cleanupPreviewFiles()
        }
    }

    private func exportFallbackCard(fileURL: URL) -> some View {
        VStack(spacing: 16) {
            Image(systemName: EncryptedFilePreviewHelper.symbolName(for: manifest))
                .font(.system(size: 44, weight: .semibold))
                .foregroundStyle(VipiDesign.accent)
                .accessibilityHidden(true)
            Text(verbatim: displayName)
                .font(.headline)
                .foregroundStyle(VipiDesign.ink)
                .multilineTextAlignment(.center)
            Text(verbatim: badgeText)
                .font(.subheadline)
                .foregroundStyle(VipiDesign.secondary)
            ShareLink(item: fileURL) {
                Label("Share", systemImage: "square.and.arrow.up")
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 18)
                    .frame(minHeight: 44)
            }
            .buttonStyle(.borderedProminent)
        }
        .padding(24)
    }

    private func loadAndVerify() async {
        cleanupPreviewFiles()
        failed = false
        do {
            let opened = try await load()
            guard !Task.isCancelled else {
                try? FileManager.default.removeItem(at: opened)
                return
            }
            let staged = try EncryptedFilePreviewHelper.stageVerifiedPreviewFile(
                decryptedURL: opened,
                manifest: manifest
            )
            guard !Task.isCancelled else {
                try? FileManager.default.removeItem(at: staged.directory)
                return
            }
            previewDirectory = staged.directory
            previewFileURL = staged.file
            canQuickLook = EncryptedFilePreviewHelper.canQuickLookPreview(staged.file)
        } catch {
            if !Task.isCancelled {
                failed = true
            }
        }
    }

    private func cleanupPreviewFiles() {
        if let dir = previewDirectory {
            try? FileManager.default.removeItem(at: dir)
        }
        previewDirectory = nil
        previewFileURL = nil
        canQuickLook = false
    }
}

private struct QuickLookFilePreviewRepresentable: UIViewControllerRepresentable {
    let fileURL: URL

    final class Coordinator: NSObject, QLPreviewControllerDataSource {
        var fileURL: URL

        init(fileURL: URL) {
            self.fileURL = fileURL
        }

        func numberOfPreviewItems(in controller: QLPreviewController) -> Int {
            1
        }

        func previewController(_ controller: QLPreviewController, previewItemAt index: Int) -> any QLPreviewItem {
            fileURL as NSURL
        }
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(fileURL: fileURL)
    }

    func makeUIViewController(context: Context) -> QLPreviewController {
        let controller = QLPreviewController()
        controller.dataSource = context.coordinator
        return controller
    }

    func updateUIViewController(_ uiViewController: QLPreviewController, context: Context) {
        if context.coordinator.fileURL != fileURL {
            context.coordinator.fileURL = fileURL
            uiViewController.reloadData()
        }
    }
}
