import AVFoundation
import AVKit
import ImageIO
import SwiftUI
import UIKit

struct AttachmentGroupTarget {
    let groupID: UUID
    let canSend: @MainActor () -> Bool
    let send:
        @MainActor (
            _ caption: String,
            _ manifest: AttachmentManifest,
            _ onEnqueued: @escaping (String) -> Void
        ) async -> Bool
}

struct AttachmentComposeButton: View {
    let chat: ChatSession
    let peer: UUID
    var groupTarget: AttachmentGroupTarget? = nil
    var immersion: ConversationImmersion? = nil
    var speech: SpeechPlayback? = nil
    let onOpen: () -> Void
    let onCommitted: () -> Void
    var onPlanTrip: (() -> Void)? = nil
    var onSharedList: (() -> Void)? = nil
    var onFindTime: (() -> Void)? = nil
    var onSplitTab: (() -> Void)? = nil
    var onCameraDenied: ((String, Bool) -> Void)? = nil
    private var mediaAvailable: Bool {
        if let groupTarget {
            return groupTarget.canSend()
        }
        return chat.canViewPhoto(peer: peer)
    }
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
    @State private var caption = ""
    @State private var captionFocused = false
    @State private var captionLens = LiveComposerLensController()
    @State private var sheetImmersion: ConversationImmersion?
    var body: some View {
        Menu {
            Button("Choose photo or video", systemImage: "photo.on.rectangle") { choose(.library) }
            Button("Camera", systemImage: "camera") { choose(.camera) }
            if onPlanTrip != nil || onSharedList != nil || onFindTime != nil || onSplitTab != nil {
                Divider()
                if let onPlanTrip {
                    Button("Plan a trip", systemImage: "map") {
                        onOpen()
                        onPlanTrip()
                    }
                    .accessibilityIdentifier("chat-attach-plan-trip")
                }
                if let onSharedList {
                    Button("Shared list", systemImage: "checklist") {
                        onOpen()
                        onSharedList()
                    }
                    .accessibilityIdentifier("chat-attach-shared-list")
                }
                if let onFindTime {
                    Button("Find a time", systemImage: "calendar.badge.clock") {
                        onOpen()
                        onFindTime()
                    }
                    .accessibilityIdentifier("chat-attach-find-time")
                }
                if let onSplitTab {
                    Button("Split a tab", systemImage: "divide.circle") {
                        onOpen()
                        onSplitTab()
                    }
                    .accessibilityIdentifier("chat-attach-split-tab")
                }
            }
        } label: {
            Image(systemName: "camera").font(.title2).frame(minWidth: 46, minHeight: 46)
        }.accessibilityLabel("Camera and photo library").accessibilityIdentifier("chat-attach")
            .disabled(busy || !mediaAvailable)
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
                    caption = ""
                    captionFocused = false
                    captionLens.teardown()
                    sheetImmersion?.close()
                    sheetImmersion = nil
                }
            ) { file in
                NavigationStack {
                    VStack(spacing: 14) {
                        if file.kind == .photo {
                            AttachmentPhotoPreview(url: file.url)
                        } else {
                            LocalMediaPlayer(url: file.url, video: file.kind == .video)
                        }
                        if file.kind == .photo || file.kind == .video {
                            LiveComposerLensInput(
                                text: $caption,
                                placeholder: String(localized: "Add a caption"),
                                focus: $captionFocused,
                                maximumBytes: 32_768,
                                rejected: {},
                                controller: captionLens,
                                immersion: sheetImmersion ?? immersion,
                                speech: speech,
                                speechScopeID: "attachment-\(file.id.uuidString.lowercased())",
                                enabled: !busy,
                                accessibilityIdentifier: "attachment-caption-input"
                            )
                        }
                        if let notice { Text(notice).foregroundStyle(VipiDesign.destructive).font(.callout) }
                    }.padding().navigationTitle("Send attachment").navigationBarTitleDisplayMode(.inline)
                        .background {
                            if let sheetImmersion {
                                ConversationTranslationTask(immersion: sheetImmersion)
                            }
                        }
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
                        .task(id: file.id) {
                            caption = ""
                            captionFocused = false
                            guard let immersion, !immersion.closed else {
                                sheetImmersion = nil
                                return
                            }
                            let scoped = ConversationImmersion(
                                modelStatus: immersion.modelStatus,
                                fullTranslationTimeout: min(immersion.fullTranslationTimeout, .seconds(8)),
                                identify: immersion.customIdentify ? immersion.identify : nil,
                                nativeTranslation: immersion.nativeTranslation
                            )
                            if let vault = immersion.cacheVault {
                                scoped.attachCache(vault)
                            }
                            await scoped.configure(pair: immersion.pair, mode: immersion.mode)
                            guard !Task.isCancelled else {
                                scoped.close()
                                return
                            }
                            sheetImmersion = scoped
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
                if groupTarget == nil {
                    guard chat.canOpenMediaPickerOffline(peer) else {
                        throw ServiceFailure(status: 0, code: "device_not_ready")
                    }
                    // Warm capability cache without blocking Camera/Photo Library offline.
                    Task { @MainActor in try? await chat.confirmMediaCapability(peer) }
                } else {
                    guard mediaAvailable else {
                        throw ServiceFailure(status: 0, code: "device_not_ready")
                    }
                }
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
                if groupTarget != nil {
                    guard mediaAvailable else {
                        throw ServiceFailure(status: 0, code: "device_not_ready")
                    }
                } else {
                    let hasCached = await chat.hasCachedMediaCapabilityAsync(peer)
                    if !hasCached {
                        try await chat.confirmMediaCapability(peer)
                    }
                    try Task.checkCancellation()
                    guard chat.canViewPhoto(peer: peer) else {
                        throw ServiceFailure(status: 0, code: "device_not_ready")
                    }
                }
                let repository = try AttachmentRepository(account: account)
                let manifest = try await repository.prepare(
                    source: file.url, kind: file.kind, skipPhotoReencode: file.isAlreadyStrippedCameraJPEG)
                var committed = false
                defer { if !committed { repository.discardPrepared(manifest) } }
                try Task.checkCancellation()
                guard chat.profile?.id == account, selected?.id == file.id else { throw CancellationError() }
                let trimmedCaption = caption.trimmingCharacters(in: .whitespacesAndNewlines)
                let hasCustomCaption = !trimmedCaption.isEmpty
                let prepared = hasCustomCaption ? captionLens.consumePreparedPreview(for: caption) : nil
                let captionText: String
                if hasCustomCaption {
                    captionText = caption
                } else {
                    switch file.kind {
                    case .photo: captionText = String(localized: "Photo")
                    case .video: captionText = String(localized: "Video")
                    default: captionText = String(localized: "Voice message")
                    }
                }
                if let groupTarget {
                    let sent = await groupTarget.send(captionText, manifest) { renderID in
                        if let prepared {
                            immersion?.seedOutgoingTranslation(prepared, messageID: renderID)
                        }
                    }
                    guard sent else { throw ServiceFailure(status: 0, code: "send_failed") }
                } else {
                    _ = try chat.sendAttachments(captionText, peer: peer, attachments: [manifest]) { messageID in
                        if let prepared {
                            immersion?.seedOutgoingTranslation(prepared, messageID: messageID.uuidString)
                        }
                    }
                }
                captionLens.didSend()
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
