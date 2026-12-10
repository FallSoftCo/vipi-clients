import AVFoundation
import AVKit
import ImageIO
import SwiftUI
import UIKit

struct AttachmentComposeButton: View {
    let chat: ChatSession
    let peer: UUID
    let onOpen: () -> Void
    let onCommitted: () -> Void
    var onCameraDenied: ((String, Bool) -> Void)? = nil
    private enum Sheet: String, Identifiable {
        case library, camera
        var id: Self { self }
    }
    @Environment(\.openURL) private var openURL
    @State private var sheet: Sheet?
    @State private var picked: ChosenMedia?
    @State private var selected: ChosenMedia?
    @State private var notice: String?
    @State private var offerSettings = false
    @State private var work: Task<Void, Never>?
    @State private var busy = false
    var body: some View {
        Menu {
            Button("Choose photo or video", systemImage: "photo.on.rectangle") { choose(.library) }
            Button("Camera", systemImage: "camera") { choose(.camera) }
        } label: {
            Image(systemName: "camera").font(.title2).frame(minWidth: 46, minHeight: 46)
        }.accessibilityLabel("Camera and photo library").accessibilityIdentifier("chat-attach")
            .disabled(busy || !chat.canViewPhoto(peer: peer))
            .sheet(
                item: $sheet,
                onDismiss: {
                    if let picked {
                        selected = picked
                        self.picked = nil
                    }
                }
            ) { source in
                NativeMediaPicker(camera: source == .camera, photosOnly: false, finished: handle)
            }
            .sheet(
                item: $selected,
                onDismiss: {
                    work?.cancel()
                    busy = false
                }
            ) { file in
                NavigationStack {
                    VStack(spacing: 18) {
                        if file.kind == .photo {
                            AttachmentPhotoPreview(url: file.url)
                        } else {
                            LocalMediaPlayer(url: file.url, video: file.kind == .video)
                        }
                        if let notice { Text(notice).foregroundStyle(VipiDesign.destructive).font(.callout) }
                    }.padding().navigationTitle("Send attachment").navigationBarTitleDisplayMode(.inline)
                        .toolbar {
                            ToolbarItem(placement: .cancellationAction) {
                                Button("Cancel") {
                                    work?.cancel()
                                    file.discard()
                                    selected = nil
                                }
                            }
                            ToolbarItem(placement: .confirmationAction) {
                                Button("Send") { submit(file) }.disabled(busy)
                            }
                        }
                        .onDisappear { file.discard() }
                }.interactiveDismissDisabled(busy)
            }
            .alert(
                "Attachment unavailable",
                isPresented: Binding(get: { notice != nil && selected == nil }, set: { if !$0 { clearNotice() } })
            ) {
                if offerSettings, let settingsURL = URL(string: UIApplication.openSettingsURLString) {
                    Button("Open Settings") {
                        clearNotice()
                        openURL(settingsURL)
                    }
                    Button("Cancel", role: .cancel) { clearNotice() }
                } else {
                    Button("OK") { clearNotice() }
                }
            } message: {
                Text(notice ?? "")
            }
            .onDisappear {
                work?.cancel()
                selected?.discard()
                picked?.discard()
            }
    }
    private func clearNotice() {
        notice = nil
        offerSettings = false
    }
    private func reportCameraDenied(_ message: String, showSettings: Bool) {
        if let onCameraDenied {
            onCameraDenied(message, showSettings)
        } else {
            offerSettings = showSettings
            notice = message
        }
    }
    private func choose(_ target: Sheet) {
        onOpen()
        clearNotice()
        busy = true
        work = Task { @MainActor in
            defer { busy = false }
            do {
                try await chat.confirmMediaCapability(peer)
                try Task.checkCancellation()
                if target == .camera {
                    guard UIImagePickerController.isSourceTypeAvailable(.camera) else {
                        notice = String(localized: "This device has no available camera.")
                        return
                    }
                    let status = AVCaptureDevice.authorizationStatus(for: .video)
                    switch status {
                    case .authorized:
                        break
                    case .notDetermined:
                        let granted = await AVCaptureDevice.requestAccess(for: .video)
                        try Task.checkCancellation()
                        guard granted else {
                            reportCameraDenied(
                                String(localized: "Allow camera access in Settings to take a photo or video."),
                                showSettings: true)
                            return
                        }
                    case .denied:
                        reportCameraDenied(
                            String(localized: "Allow camera access in Settings to take a photo or video."),
                            showSettings: true)
                        return
                    case .restricted:
                        reportCameraDenied(
                            String(localized: "Camera access is restricted on this device."),
                            showSettings: false)
                        return
                    @unknown default:
                        reportCameraDenied(
                            String(localized: "Camera access isn’t available right now."),
                            showSettings: false)
                        return
                    }
                }
                sheet = target
            } catch {
                if !Task.isCancelled {
                    notice = String(localized: "Attachments aren’t available for this chat right now.")
                }
            }
        }
    }
    private func handle(_ result: Result<ChosenMedia?, Error>) {
        sheet = nil
        do { picked = try result.get() } catch {
            notice = String(localized: "Choose a photo or video under 32 MB and three minutes.")
        }
    }
    private func submit(_ file: ChosenMedia) {
        guard !busy, let account = chat.profile?.id else { return }
        busy = true
        notice = nil
        work = Task { @MainActor in
            defer { busy = false }
            do {
                try await chat.confirmMediaCapability(peer)
                let repository = try AttachmentRepository(account: account)
                let manifest = try await repository.prepare(source: file.url, kind: file.kind)
                var committed = false
                defer { if !committed { repository.discardPrepared(manifest) } }
                try Task.checkCancellation()
                guard chat.profile?.id == account, selected?.id == file.id else { throw CancellationError() }
                let caption: String =
                    switch file.kind {
                    case .photo: String(localized: "Photo")
                    case .video: String(localized: "Video")
                    default: String(localized: "Voice message")
                    }
                _ = try chat.sendAttachments(caption, peer: peer, attachments: [manifest])
                committed = true
                selected = nil
                onCommitted()
            } catch {
                if !Task.isCancelled { notice = String(localized: "Couldn’t prepare this attachment. Try again.") }
            }
        }
    }
}

private struct AttachmentPhotoPreview: View {
    let url: URL
    @State private var image: CGImage?
    @State private var loaded = false

    var body: some View {
        Group {
            if let image {
                Image(decorative: image, scale: 1).resizable().scaledToFit()
            } else if loaded {
                LocalMediaPlayer(url: url, video: false)
            } else {
                ProgressView()
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .task(id: url) {
            image = nil
            loaded = false
            let decoded = await Task.detached(priority: .userInitiated) {
                Self.decodeThumbnail(url)
            }.value
            guard !Task.isCancelled else { return }
            image = decoded
            loaded = true
        }
    }

    private nonisolated static func decodeThumbnail(_ url: URL) -> CGImage? {
        guard let source = CGImageSourceCreateWithURL(url as CFURL, nil) else { return nil }
        return CGImageSourceCreateThumbnailAtIndex(
            source, 0,
            [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true, kCGImageSourceThumbnailMaxPixelSize: 1024
            ] as CFDictionary)
    }
}
