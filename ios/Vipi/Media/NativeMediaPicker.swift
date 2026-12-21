import SwiftUI
import PhotosUI
import UniformTypeIdentifiers
import ImageIO
import AVFoundation

/// Provider URLs expire when the completion handler returns. Copy bounded input
/// into this process's temporary directory and transfer ownership to the caller.
struct ChosenMedia: Identifiable, Sendable {
    let id = UUID()
    let url: URL
    let kind: AttachmentKind
    var isAlreadyStrippedCameraJPEG: Bool = false
    func discard() { try? FileManager.default.removeItem(at: url) }
    static func copy(
        _ source: URL,
        kind: AttachmentKind,
        type: UTType,
        copyChunkBytes: Int = 1_048_576
    ) throws -> Self {
        let size = try source.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
        guard (1...AttachmentRepository.maxRawStagingBytes).contains(size) else {
            throw MediaCryptography.Failure.tooLarge
        }
        let sourceType = UTType(filenameExtension: source.pathExtension)
        let expected: UTType = kind == .video ? .movie : .image
        let hint =
            sourceType.flatMap { $0.conforms(to: expected) ? $0.preferredFilenameExtension : nil }
            ?? type.preferredFilenameExtension ?? (kind == .video ? "mp4" : "jpg")
        let staging = try AttachmentRepository.mediaStagingDirectory()
        let url = staging.appendingPathComponent(UUID().uuidString).appendingPathExtension(hint)
        let fm = FileManager.default
        guard
            fm.createFile(
                atPath: url.path,
                contents: nil,
                attributes: [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete])
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        var succeeded = false
        defer {
            if !succeeded { try? fm.removeItem(at: url) }
        }
        let input = try FileHandle(forReadingFrom: source)
        defer { try? input.close() }
        let output = try FileHandle(forWritingTo: url)
        defer { try? output.close() }
        var copied = 0
        let chunkLimit = max(4_096, copyChunkBytes)
        while let data = try input.read(upToCount: chunkLimit), !data.isEmpty {
            try Task.checkCancellation()
            guard data.count <= AttachmentRepository.maxRawStagingBytes - copied else {
                throw MediaCryptography.Failure.tooLarge
            }
            copied += data.count
            try output.write(contentsOf: data)
        }
        guard copied > 0 else {
            throw MediaCryptography.Failure.invalidFile
        }
        try output.synchronize()
        succeeded = true
        return Self(url: url, kind: kind)
    }
}
struct NativeMediaPicker: UIViewControllerRepresentable {
    let camera: Bool
    let photosOnly: Bool
    var finished: (Result<ChosenMedia?, Error>) -> Void
    func makeCoordinator() -> Coordinator { Coordinator(self) }
    func makeUIViewController(context: Context) -> UIViewController {
        if camera {
            let status = AVCaptureDevice.authorizationStatus(for: .video)
            guard UIImagePickerController.isSourceTypeAvailable(.camera),
                status == .authorized || status == .notDetermined
            else {
                let fallback = UIViewController()
                fallback.view.backgroundColor = VipiPalette.uiColor(.canvas)
                let coordinator = context.coordinator
                Task { @MainActor in coordinator.owner.finished(.success(nil)) }
                return fallback
            }
            let picker = UIImagePickerController()
            picker.sourceType = .camera
            picker.mediaTypes =
                photosOnly ? [UTType.image.identifier] : [UTType.image.identifier, UTType.movie.identifier]
            picker.videoMaximumDuration = 175
            picker.videoQuality = .typeMedium
            picker.delegate = context.coordinator
            return picker
        }
        var config = PHPickerConfiguration()
        config.filter = photosOnly ? .images : .any(of: [.images, .videos])
        config.selectionLimit = 1
        let picker = PHPickerViewController(configuration: config)
        picker.delegate = context.coordinator
        return picker
    }
    func updateUIViewController(_ controller: UIViewController, context: Context) {
        context.coordinator.owner = self
    }
    static func dismantleUIViewController(_ uiViewController: UIViewController, coordinator: Coordinator) {
        coordinator.cancelPendingCopy()
    }
    @MainActor
    final class Coordinator: NSObject, PHPickerViewControllerDelegate, UIImagePickerControllerDelegate,
        UINavigationControllerDelegate
    {
        var owner: NativeMediaPicker
        private var pendingCopyTask: Task<Void, Never>?
        private var pendingCopyID: UUID?
        init(_ owner: NativeMediaPicker) { self.owner = owner }
        func cancelPendingCopy() {
            pendingCopyID = nil
            pendingCopyTask?.cancel()
            pendingCopyTask = nil
        }
        func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
            guard let provider = results.first?.itemProvider else {
                owner.finished(.success(nil))
                return
            }
            let movie = provider.hasItemConformingToTypeIdentifier(UTType.movie.identifier)
            let types = provider.registeredTypeIdentifiers.compactMap { UTType($0) }
            guard let type = types.first(where: { $0.conforms(to: movie ? .movie : .image) }) else {
                owner.finished(.failure(MediaCryptography.Failure.invalidFile))
                return
            }
            provider.loadFileRepresentation(forTypeIdentifier: type.identifier) { url, error in
                let value = Result<ChosenMedia?, Error> {
                    guard let url else { throw error ?? MediaCryptography.Failure.invalidFile }
                    return try ChosenMedia.copy(url, kind: movie ? .video : .photo, type: type)
                }
                Task { @MainActor in self.owner.finished(value) }
            }
        }
        func imagePickerControllerDidCancel(_ picker: UIImagePickerController) {
            cancelPendingCopy()
            owner.finished(.success(nil))
        }
        func handlePickedVideoURL(
            _ url: URL,
            copyOperation: @escaping @Sendable (URL) throws -> ChosenMedia = {
                try ChosenMedia.copy($0, kind: .video, type: .quickTimeMovie)
            }
        ) {
            cancelPendingCopy()
            let copyID = UUID()
            pendingCopyID = copyID
            pendingCopyTask = Task { @MainActor [weak self] in
                guard let self else { return }
                let worker = Task.detached(priority: .userInitiated) {
                    Result<ChosenMedia?, Error> {
                        try Task.checkCancellation()
                        let copied = try copyOperation(url)
                        if Task.isCancelled {
                            copied.discard()
                            throw CancellationError()
                        }
                        return copied
                    }
                }
                let result = await withTaskCancellationHandler {
                    await worker.value
                } onCancel: {
                    worker.cancel()
                }
                guard self.pendingCopyID == copyID else {
                    if case .success(let media) = result { media?.discard() }
                    return
                }
                self.pendingCopyID = nil
                self.pendingCopyTask = nil
                guard !Task.isCancelled else {
                    if case .success(let media) = result { media?.discard() }
                    return
                }
                self.owner.finished(result)
            }
        }
        func imagePickerController(
            _ picker: UIImagePickerController,
            didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]
        ) {
            if let url = info[.mediaURL] as? URL {
                handlePickedVideoURL(url)
                return
            }
            guard let image = info[.originalImage] as? UIImage else {
                owner.finished(.failure(MediaCryptography.Failure.invalidFile))
                return
            }
            Task.detached(priority: .userInitiated) {
                let result = Result<ChosenMedia?, Error> {
                    let maxSide = CGFloat(AttachmentRepository.maxPhotoSidePixels)
                    let pixelWidth = image.size.width * image.scale
                    let pixelHeight = image.size.height * image.scale
                    let currentMax = max(pixelWidth, pixelHeight)
                    let cgImage: CGImage
                    if image.imageOrientation == .up, currentMax <= maxSide, let direct = image.cgImage {
                        cgImage = direct
                    } else {
                        let scaleFactor = currentMax > maxSide ? maxSide / currentMax : 1.0
                        let targetSize = CGSize(
                            width: max(1, (pixelWidth * scaleFactor).rounded()),
                            height: max(1, (pixelHeight * scaleFactor).rounded()))
                        let format = UIGraphicsImageRendererFormat()
                        format.scale = 1
                        format.opaque = true
                        let rendered = UIGraphicsImageRenderer(size: targetSize, format: format).image { _ in
                            image.draw(in: CGRect(origin: .zero, size: targetSize))
                        }
                        guard let renderedCG = rendered.cgImage else { throw MediaCryptography.Failure.invalidFile }
                        cgImage = renderedCG
                    }
                    let staging = try AttachmentRepository.mediaStagingDirectory()
                    let url = staging.appendingPathComponent(UUID().uuidString).appendingPathExtension("jpg")
                    let fm = FileManager.default
                    for quality in [0.90, 0.82, 0.72] {
                        try? fm.removeItem(at: url)
                        guard
                            let dest = CGImageDestinationCreateWithURL(
                                url as CFURL, UTType.jpeg.identifier as CFString, 1, nil)
                        else { throw MediaCryptography.Failure.invalidFile }
                        CGImageDestinationAddImage(
                            dest, cgImage, [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary)
                        guard CGImageDestinationFinalize(dest) else { throw MediaCryptography.Failure.invalidFile }
                        if let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize),
                            size > 0, size <= MediaCryptography.maxBytes
                        {
                            try fm.setAttributes(
                                [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
                                ofItemAtPath: url.path)
                            return ChosenMedia(url: url, kind: .photo, isAlreadyStrippedCameraJPEG: true)
                        }
                    }
                    try? fm.removeItem(at: url)
                    throw MediaCryptography.Failure.tooLarge
                }
                await MainActor.run {
                    self.owner.finished(result)
                }
            }
        }
    }
}
struct AvatarEditor: View {
    let chat: ChatSession
    let account: UUID
    @State private var picking = false
    @State private var editing = false
    @State private var error = false
    var body: some View {
        Button {
            if chat.avatar(account) == nil { picking = true } else { editing = true }
        } label: {
            Label("Profile photo", systemImage: "person.crop.circle")
                .frame(maxWidth: .infinity, alignment: .leading).contentShape(Rectangle())
        }
        .confirmationDialog("Profile photo", isPresented: $editing) {
            Button("Choose photo") { picking = true }
            Button("Remove photo", role: .destructive) {
                do { try chat.setAvatar(nil) } catch { self.error = true }
            }
        }
        .sheet(isPresented: $picking) {
            NativeMediaPicker(camera: false, photosOnly: true) { result in
                picking = false
                do {
                    guard let chosen = try result.get() else { return }
                    defer { chosen.discard() }
                    guard chat.profile?.id == account,
                        let source = CGImageSourceCreateWithURL(chosen.url as CFURL, nil),
                        let thumb = CGImageSourceCreateThumbnailAtIndex(
                            source, 0,
                            [
                                kCGImageSourceCreateThumbnailFromImageAlways: true,
                                kCGImageSourceCreateThumbnailWithTransform: true,
                                kCGImageSourceThumbnailMaxPixelSize: 384
                            ] as CFDictionary)
                    else { throw MediaCryptography.Failure.invalidFile }
                    let format = UIGraphicsImageRendererFormat()
                    format.scale = 1
                    format.opaque = true
                    let canvas = UIGraphicsImageRenderer(size: CGSize(width: 96, height: 96), format: format)
                    let jpeg = canvas.image { context in
                        UIColor.white.setFill()
                        context.fill(CGRect(x: 0, y: 0, width: 96, height: 96))
                        let factor = max(96 / CGFloat(thumb.width), 96 / CGFloat(thumb.height))
                        let w = CGFloat(thumb.width) * factor, h = CGFloat(thumb.height) * factor
                        UIImage(cgImage: thumb).draw(in: CGRect(x: (96 - w) / 2, y: (96 - h) / 2, width: w, height: h))
                    }
                    for quality in [0.82, 0.65, 0.48, 0.3, 0.15] {
                        if let data = jpeg.jpegData(compressionQuality: quality), data.count <= 4096 {
                            try chat.setAvatar(data)
                            return
                        }
                    }
                    throw MediaCryptography.Failure.tooLarge
                } catch { self.error = true }
            }
        }.alert("Couldn’t update profile photo", isPresented: $error) { Button("OK") {} }
    }
}
