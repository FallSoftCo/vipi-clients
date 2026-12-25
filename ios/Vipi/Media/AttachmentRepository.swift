import Foundation
import os
import CryptoKit
import ImageIO
import CoreGraphics
import UniformTypeIdentifiers
import VipiCore
@preconcurrency import AVFoundation

/// Ownership: Per-account encrypted media attachment store managing local
/// ciphertext staging, authenticated verification, and cache cleanup.
/// Threading: Immutable `Sendable` repository addressing files strictly by UUID
/// under account-scoped Application Support and Caches directories.
/// Security: Encrypts/verifies every attachment through `MediaCryptography` before
/// exposing plaintext, never trusts message-supplied filenames, and erases on delete.
final class AttachmentRepository: Sendable {
    let account: UUID
    private let root: URL
    private let verified: URL
    private let crypto = MediaCryptography.shared
    private let protectedBlobIDsProvider: (@Sendable () -> Set<String>)?
    private let uploadCompletePollDelaysMs: [UInt64]
    private let transientRetryDelaysMs: [UInt64]
    private let transientRetryJitterMs: UInt64
    static let maxCiphertextDiskBytes = 512 * 1024 * 1024
    static let maxVerifiedDiskBytes = 64 * 1024 * 1024
    static let maxRawStagingBytes = 200 * 1024 * 1024
    static let maxPhotoSidePixels = 4096
    static let stagingDirectoryName = "vipi-media-staging"
    static let defaultUploadCompletePollDelaysMs: [UInt64] = [300, 600, 1_200, 2_000]
    static let defaultTransientRetryDelaysMs: [UInt64] = [500, 1_500]
    static let defaultTransientRetryJitterMs: UInt64 = 250

    private final class ProtectedProviderRegistry: @unchecked Sendable {
        private let lock = NSLock()
        private var providers: [UUID: @Sendable () -> Set<String>] = [:]

        func register(account: UUID, provider: @escaping @Sendable () -> Set<String>) {
            lock.withLock { providers[account] = provider }
        }

        func unregister(account: UUID) {
            _ = lock.withLock { providers.removeValue(forKey: account) }
        }

        func protectedBlobIDs(for account: UUID) -> Set<String> {
            let provider = lock.withLock { providers[account] }
            return provider?() ?? []
        }
    }

    private static let protectedRegistry = ProtectedProviderRegistry()

    static func registerProtectedBlobIDsProvider(
        for account: UUID, provider: @escaping @Sendable () -> Set<String>
    ) {
        protectedRegistry.register(account: account, provider: provider)
    }

    static func unregisterProtectedBlobIDsProvider(for account: UUID) {
        protectedRegistry.unregister(account: account)
    }

    init(
        account: UUID,
        directory: URL? = nil,
        protectedBlobIDsProvider: (@Sendable () -> Set<String>)? = nil,
        uploadCompletePollDelaysMs: [UInt64] = AttachmentRepository.defaultUploadCompletePollDelaysMs,
        transientRetryDelaysMs: [UInt64] = AttachmentRepository.defaultTransientRetryDelaysMs,
        transientRetryJitterMs: UInt64 = AttachmentRepository.defaultTransientRetryJitterMs
    ) throws {
        self.account = account
        self.protectedBlobIDsProvider = protectedBlobIDsProvider
        self.uploadCompletePollDelaysMs = uploadCompletePollDelaysMs
        self.transientRetryDelaysMs = transientRetryDelaysMs
        self.transientRetryJitterMs = transientRetryJitterMs
        let manager = FileManager.default
        root =
            (try directory
            ?? manager.url(
                for: .applicationSupportDirectory, in: .userDomainMask,
                appropriateFor: nil, create: true)).appendingPathComponent(
                "Attachments/\(account.uuidString.lowercased())", isDirectory: true)
        verified = try manager.url(for: .cachesDirectory, in: .userDomainMask, appropriateFor: nil, create: true)
            .appendingPathComponent("Attachments/\(account.uuidString.lowercased())", isDirectory: true)
        for var url in [root, verified] {
            try manager.createDirectory(
                at: url, withIntermediateDirectories: true,
                attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.complete])
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try url.setResourceValues(values)
        }
    }
    static func eraseFiles(account: UUID) throws {
        let fm = FileManager.default
        for location in [FileManager.SearchPathDirectory.applicationSupportDirectory, .cachesDirectory] {
            let base = try fm.url(for: location, in: .userDomainMask, appropriateFor: nil, create: false)
            let owned = base.appendingPathComponent("Attachments").appendingPathComponent(
                account.uuidString.lowercased())
            if fm.fileExists(atPath: owned.path) { try fm.removeItem(at: owned) }
        }
    }
    static func mediaStagingDirectory(in tempDirectory: URL = FileManager.default.temporaryDirectory) throws -> URL {
        let fm = FileManager.default
        let staging = tempDirectory.appendingPathComponent(stagingDirectoryName, isDirectory: true)
        try fm.createDirectory(
            at: staging,
            withIntermediateDirectories: true,
            attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.complete])
        return staging
    }
    static func sweepTemporaryFiles(in directory: URL = FileManager.default.temporaryDirectory) {
        let fm = FileManager.default
        let staging = directory.appendingPathComponent(stagingDirectoryName, isDirectory: true)
        if fm.fileExists(atPath: staging.path) {
            try? fm.removeItem(at: staging)
        }
        let mediaExts: Set<String> = [
            "m4a", "wav", "caf", "mp4", "mov", "m4v", "3gp", "jpg", "jpeg", "png", "heic", "heif", "webp", "gif",
            "dng", "tiff", "avif"
        ]
        guard
            let items = try? fm.contentsOfDirectory(
                at: directory, includingPropertiesForKeys: [.isRegularFileKey], options: [.skipsHiddenFiles])
        else { return }
        for item in items {
            guard (try? item.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true else { continue }
            let name = item.lastPathComponent
            let stem = item.deletingPathExtension().lastPathComponent
            let ext = item.pathExtension.lowercased()
            let isVipiPrefixed = name.hasPrefix("vipi-") || name.hasPrefix("qa-photo-")
            let isBareMediaUUID = UUID(uuidString: stem) != nil && mediaExts.contains(ext)
            if isVipiPrefixed || isBareMediaUUID {
                try? fm.removeItem(at: item)
            }
        }
    }
    static func sweepCachesOnLaunch(
        cachesDirectory: URL? = nil,
        tempDirectory: URL = FileManager.default.temporaryDirectory
    ) {
        let fm = FileManager.default
        if let cachesBase =
            cachesDirectory
            ?? (try? fm.url(for: .cachesDirectory, in: .userDomainMask, appropriateFor: nil, create: false))
        {
            let attachmentsCache = cachesBase.appendingPathComponent("Attachments", isDirectory: true)
            if let accounts = try? fm.contentsOfDirectory(
                at: attachmentsCache, includingPropertiesForKeys: nil, options: [.skipsHiddenFiles])
            {
                for accountDir in accounts {
                    try? fm.removeItem(at: accountDir)
                }
            }
        }
        sweepTemporaryFiles(in: tempDirectory)
    }
    func ciphertext(_ part: MediaPart) -> URL { root.appendingPathComponent(part.blobID + ".ciphertext") }
    func hasLocalCiphertext(for manifest: AttachmentManifest) -> Bool {
        for part in [manifest.original, manifest.thumbnail].compactMap({ $0 }) {
            let url = ciphertext(part)
            guard (try? matches(part, at: url)) == true else { return false }
        }
        return true
    }
    private func protectedCiphertextURLs(keeping extra: Set<URL>) -> Set<URL> {
        var kept = extra
        let ids = protectedBlobIDsProvider?() ?? Self.protectedRegistry.protectedBlobIDs(for: account)
        for blobID in ids {
            kept.insert(root.appendingPathComponent(blobID + ".ciphertext"))
        }
        return kept
    }
    func discardPrepared(_ manifest: AttachmentManifest) {
        for part in [manifest.original, manifest.thumbnail].compactMap({ $0 }) {
            try? FileManager.default.removeItem(at: ciphertext(part))
        }
    }
    func pruneCiphertextCache(
        limitBytes: Int = AttachmentRepository.maxCiphertextDiskBytes, keeping extra: Set<URL> = []
    ) {
        pruneDirectory(root, limitBytes: limitBytes, keeping: protectedCiphertextURLs(keeping: extra))
    }
    func discardCached(_ manifest: AttachmentManifest) {
        discardPrepared(manifest)
        let prefix = manifest.id + "."
        if let files = try? FileManager.default.contentsOfDirectory(at: verified, includingPropertiesForKeys: nil) {
            for file in files where file.lastPathComponent.hasPrefix(prefix) {
                try? FileManager.default.removeItem(at: file)
            }
        }
    }
    private func copyBounded(_ source: URL, _ destination: URL, maxBytes: Int = AttachmentRepository.maxRawStagingBytes)
        throws
    {
        let manager = FileManager.default
        guard source.isFileURL,
            manager.createFile(
                atPath: destination.path, contents: nil,
                attributes: [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete])
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        let input = try FileHandle(forReadingFrom: source), output = try FileHandle(forWritingTo: destination)
        defer {
            try? input.close()
            try? output.close()
        }
        var count = 0
        while let data = try input.read(upToCount: 65536), !data.isEmpty {
            try Task.checkCancellation()
            count += data.count
            guard count <= maxBytes else { throw MediaCryptography.Failure.tooLarge }
            try output.write(contentsOf: data)
        }
        guard count > 0 else { throw MediaCryptography.Failure.invalidFile }
        try output.synchronize()
    }
    private func writeThumbnail(_ image: CGImage, _ destination: URL) throws {
        guard
            let output = CGImageDestinationCreateWithURL(
                destination as CFURL, UTType.jpeg.identifier as CFString, 1, nil)
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        CGImageDestinationAddImage(output, image, [kCGImageDestinationLossyCompressionQuality: 0.8] as CFDictionary)
        guard CGImageDestinationFinalize(output) else { throw MediaCryptography.Failure.invalidFile }
    }
    private func writeStrippedPhoto(
        _ image: CGImage,
        preferPNG: Bool,
        destination: URL
    ) throws -> (contentType: String, filename: String) {
        let fm = FileManager.default
        if preferPNG {
            if let pngOut = CGImageDestinationCreateWithURL(
                destination as CFURL, UTType.png.identifier as CFString, 1, nil)
            {
                CGImageDestinationAddImage(pngOut, image, nil)
                if CGImageDestinationFinalize(pngOut),
                    let size = (try? destination.resourceValues(forKeys: [.fileSizeKey]).fileSize),
                    size > 0, size <= MediaCryptography.maxBytes
                {
                    try fm.setAttributes(
                        [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
                        ofItemAtPath: destination.path)
                    return ("image/png", "photo.png")
                }
            }
            try? fm.removeItem(at: destination)
        }
        for quality in [0.90, 0.82, 0.72] {
            try? fm.removeItem(at: destination)
            guard
                let jpegOut = CGImageDestinationCreateWithURL(
                    destination as CFURL, UTType.jpeg.identifier as CFString, 1, nil)
            else {
                throw MediaCryptography.Failure.invalidFile
            }
            CGImageDestinationAddImage(
                jpegOut, image, [kCGImageDestinationLossyCompressionQuality: quality] as CFDictionary)
            guard CGImageDestinationFinalize(jpegOut) else { throw MediaCryptography.Failure.invalidFile }
            if let size = (try? destination.resourceValues(forKeys: [.fileSizeKey]).fileSize),
                size > 0, size <= MediaCryptography.maxBytes
            {
                try fm.setAttributes(
                    [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
                    ofItemAtPath: destination.path)
                return ("image/jpeg", "photo.jpg")
            }
        }
        throw MediaCryptography.Failure.tooLarge
    }
    /// Builds a clean `AVMutableComposition` containing strictly the primary `.video` track
    /// (preserving `preferredTransform`) and optional `.audio` track, physically omitting all
    /// timed GPS/telemetry metadata tracks (`mebx`, `gpmd`, `rtmd`, `tmcd`) and container atoms.
    static func buildStrippedVideoComposition(from asset: AVAsset) async throws -> AVMutableComposition {
        let composition = AVMutableComposition()
        let duration = try await asset.load(.duration)
        let videoTracks = try await asset.loadTracks(withMediaType: .video)
        guard let sourceVideo = videoTracks.first,
            let destVideo = composition.addMutableTrack(
                withMediaType: .video, preferredTrackID: kCMPersistentTrackID_Invalid)
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        let videoRange = try await sourceVideo.load(.timeRange)
        let effectiveVideoRange =
            videoRange.duration.seconds > 0 ? videoRange : CMTimeRange(start: .zero, duration: duration)
        try destVideo.insertTimeRange(effectiveVideoRange, of: sourceVideo, at: .zero)
        destVideo.preferredTransform = try await sourceVideo.load(.preferredTransform)

        let audioTracks = try await asset.loadTracks(withMediaType: .audio)
        if let sourceAudio = audioTracks.first,
            let destAudio = composition.addMutableTrack(
                withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)
        {
            let audioRange = try await sourceAudio.load(.timeRange)
            let effectiveAudioRange =
                audioRange.duration.seconds > 0 ? audioRange : CMTimeRange(start: .zero, duration: duration)
            try? destAudio.insertTimeRange(effectiveAudioRange, of: sourceAudio, at: .zero)
        }
        return composition
    }

    static func isAlreadyStrippedUprightJPEG(properties: [CFString: Any]) -> Bool {
        if let orientation = properties[kCGImagePropertyOrientation] as? NSNumber, orientation.intValue != 1 {
            return false
        }
        if properties[kCGImagePropertyGPSDictionary] != nil { return false }
        if properties[kCGImagePropertyIPTCDictionary] != nil { return false }
        if let tiff = properties[kCGImagePropertyTIFFDictionary] as? [CFString: Any] {
            let disallowedTIFF: [CFString] = [
                kCGImagePropertyTIFFMake, kCGImagePropertyTIFFModel, kCGImagePropertyTIFFSoftware,
                kCGImagePropertyTIFFDateTime, kCGImagePropertyTIFFArtist, kCGImagePropertyTIFFCopyright,
                kCGImagePropertyTIFFImageDescription
            ]
            for key in disallowedTIFF where tiff[key] != nil { return false }
            if let tiffOrientation = tiff[kCGImagePropertyTIFFOrientation] as? NSNumber,
                tiffOrientation.intValue != 1
            {
                return false
            }
        }
        if let exif = properties[kCGImagePropertyExifDictionary] as? [CFString: Any] {
            // ImageIO always synthesizes benign `{ColorSpace, PixelXDimension, PixelYDimension}` on clean JPEGs;
            // reject only if any identifying/timestamp/camera EXIF key is present.
            let benignEXIF: Set<CFString> = [
                kCGImagePropertyExifColorSpace, kCGImagePropertyExifPixelXDimension,
                kCGImagePropertyExifPixelYDimension
            ]
            for key in exif.keys where !benignEXIF.contains(key) { return false }
        }
        return true
    }

    /// Builds a clean audio-only `AVMutableComposition` for voice notes so container metadata atoms
    /// (`udta`, `meta`, title/artist/device tags) are stripped cleanly before encryption.
    static func buildStrippedAudioComposition(from asset: AVAsset) async throws -> AVMutableComposition {
        let composition = AVMutableComposition()
        let duration = try await asset.load(.duration)
        let audioTracks = try await asset.loadTracks(withMediaType: .audio)
        guard let sourceAudio = audioTracks.first,
            let destAudio = composition.addMutableTrack(
                withMediaType: .audio, preferredTrackID: kCMPersistentTrackID_Invalid)
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        let audioRange = try await sourceAudio.load(.timeRange)
        let effectiveRange =
            audioRange.duration.seconds > 0 ? audioRange : CMTimeRange(start: .zero, duration: duration)
        try destAudio.insertTimeRange(effectiveRange, of: sourceAudio, at: .zero)
        return composition
    }

    private func exportStrippedAudio(asset: AVURLAsset, destination: URL) async throws {
        let fm = FileManager.default
        let composition = try await Self.buildStrippedAudioComposition(from: asset)
        try? fm.removeItem(at: destination)
        guard let exporter = AVAssetExportSession(asset: composition, presetName: AVAssetExportPresetAppleM4A) else {
            throw MediaCryptography.Failure.invalidFile
        }
        exporter.metadata = []
        exporter.metadataItemFilter = nil
        exporter.shouldOptimizeForNetworkUse = true
        try await exporter.export(to: destination, as: .m4a)
        let values = try destination.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
        guard values.isRegularFile == true, let size = values.fileSize, size > 0 else {
            throw MediaCryptography.Failure.invalidFile
        }
        guard size <= MediaCryptography.maxBytes else {
            throw MediaCryptography.Failure.tooLarge
        }
        try fm.setAttributes(
            [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
            ofItemAtPath: destination.path)
    }

    private func exportStrippedVideo(asset: AVURLAsset, destination: URL) async throws {
        let fm = FileManager.default
        let composition = try await Self.buildStrippedVideoComposition(from: asset)
        let presets = [
            AVAssetExportPresetPassthrough, AVAssetExportPresetHighestQuality, AVAssetExportPresetMediumQuality,
            AVAssetExportPresetLowQuality
        ]
        var lastError: Error = MediaCryptography.Failure.invalidFile
        for preset in presets {
            try Task.checkCancellation()
            try? fm.removeItem(at: destination)
            guard let exporter = AVAssetExportSession(asset: composition, presetName: preset) else { continue }
            exporter.metadata = []
            exporter.metadataItemFilter = nil
            exporter.shouldOptimizeForNetworkUse = true
            do {
                try await exporter.export(to: destination, as: .mp4)
                let values = try destination.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
                if values.isRegularFile == true, let size = values.fileSize, size > 0 {
                    if size <= MediaCryptography.maxBytes {
                        try fm.setAttributes(
                            [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
                            ofItemAtPath: destination.path)
                        return
                    }
                    lastError = MediaCryptography.Failure.tooLarge
                }
            } catch is CancellationError {
                throw CancellationError()
            } catch {
                lastError = error
            }
        }
        throw lastError
    }
    private func pruneDirectory(_ directory: URL, limitBytes: Int, keeping protectedURLs: Set<URL>) {
        let fm = FileManager.default
        let keys: Set<URLResourceKey> = [
            .isRegularFileKey, .fileSizeKey, .contentAccessDateKey, .contentModificationDateKey
        ]
        guard let urls = try? fm.contentsOfDirectory(at: directory, includingPropertiesForKeys: Array(keys)) else {
            return
        }
        var entries: [(url: URL, size: Int, stamp: Date)] = []
        var total = 0
        for url in urls {
            guard let values = try? url.resourceValues(forKeys: keys),
                values.isRegularFile == true,
                let size = values.fileSize
            else { continue }
            let stamp = values.contentAccessDate ?? values.contentModificationDate ?? .distantPast
            entries.append((url, size, stamp))
            total += size
        }
        guard total > limitBytes else { return }
        let protectedPaths = Set(protectedURLs.map { $0.standardizedFileURL.path })
        entries.sort { $0.stamp < $1.stamp }
        for entry in entries {
            guard total > limitBytes else { break }
            guard !protectedPaths.contains(entry.url.standardizedFileURL.path) else { continue }
            if (try? fm.removeItem(at: entry.url)) != nil {
                total -= entry.size
            }
        }
    }
    private struct PreparedPhotoResult {
        let width: Int
        let height: Int
        let contentType: String
        let filename: String
        let sealSource: URL
        let thumbnailImage: CGImage
    }
    private func preparePhoto(clear: URL, stripped: URL, skipPhotoReencode: Bool) throws -> PreparedPhotoResult {
        guard let decoder = CGImageSourceCreateWithURL(clear as CFURL, nil),
            let properties = CGImageSourceCopyPropertiesAtIndex(decoder, 0, nil) as? [CFString: Any],
            let w = properties[kCGImagePropertyPixelWidth] as? NSNumber,
            let h = properties[kCGImagePropertyPixelHeight] as? NSNumber,
            (1...16384).contains(w.intValue), (1...16384).contains(h.intValue),
            let type = CGImageSourceGetType(decoder), let utType = UTType(type as String),
            let mime = utType.preferredMIMEType, mime.hasPrefix("image/")
        else { throw MediaCryptography.Failure.invalidFile }
        try Self.checkPhotoDimensions(width: w.intValue, height: h.intValue)
        let sourceMaxSide = max(w.intValue, h.intValue)
        let width: Int
        let height: Int
        let contentType: String
        let filename: String
        let sealSource: URL
        let clearSize =
            (try? clear.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? (MediaCryptography.maxBytes + 1)
        if skipPhotoReencode, utType == .jpeg, sourceMaxSide <= Self.maxPhotoSidePixels,
            clearSize <= MediaCryptography.maxBytes,
            Self.isAlreadyStrippedUprightJPEG(properties: properties)
        {
            // Single-pass stripped camera JPEG already upright, bounded <= 4096px, and metadata-free.
            width = w.intValue
            height = h.intValue
            contentType = "image/jpeg"
            filename = "photo.jpg"
            sealSource = clear
        } else {
            // Re-encode an upright bitmap capped at 4096px with zero EXIF/GPS/XMP/IPTC/TIFF metadata
            // before sealing (prevents 48 MP HEIC Jetsam OOM).
            let maxSide = min(sourceMaxSide, Self.maxPhotoSidePixels)
            guard
                let upright = CGImageSourceCreateThumbnailAtIndex(
                    decoder, 0,
                    [
                        kCGImageSourceCreateThumbnailFromImageAlways: true,
                        kCGImageSourceCreateThumbnailWithTransform: true,
                        kCGImageSourceThumbnailMaxPixelSize: maxSide
                    ] as CFDictionary)
            else { throw MediaCryptography.Failure.invalidFile }
            try Self.checkPhotoDimensions(width: upright.width, height: upright.height)
            let encoded = try writeStrippedPhoto(upright, preferPNG: utType == .png, destination: stripped)
            width = upright.width
            height = upright.height
            contentType = encoded.contentType
            filename = encoded.filename
            sealSource = stripped
        }
        guard
            let image = CGImageSourceCreateThumbnailAtIndex(
                decoder, 0,
                [
                    kCGImageSourceCreateThumbnailFromImageAlways: true,
                    kCGImageSourceCreateThumbnailWithTransform: true,
                    kCGImageSourceThumbnailMaxPixelSize: 256
                ] as CFDictionary)
        else { throw MediaCryptography.Failure.invalidFile }
        return PreparedPhotoResult(
            width: width, height: height, contentType: contentType,
            filename: filename, sealSource: sealSource, thumbnailImage: image)
    }
    private func prepareGenericFile(
        source: URL,
        displayFilename: String?,
        declaredMime: String?
    ) async throws -> AttachmentManifest {
        let id = UUID().uuidString.lowercased()
        let key = MediaCryptography.freshKey()
        let clear = verified.appendingPathComponent("inspect-\(UUID()).bin")
        defer { try? FileManager.default.removeItem(at: clear) }
        try copyBounded(source, clear, maxBytes: MediaCryptography.maxBytes)
        let candidateName = displayFilename ?? source.lastPathComponent
        let sanitizedName = ShareTargetCore.sanitizeFilename(candidateName, fallback: "attachment.bin")
        let handle = try FileHandle(forReadingFrom: clear)
        let header = (try? handle.read(upToCount: ShareTargetPolicy.maxMagicHeaderBytes)) ?? Data()
        try? handle.close()
        let inspection = ShareTargetCore.inspectMagicBytes(
            header: header,
            declaredFilename: sanitizedName,
            declaredMime: declaredMime
        )
        guard !inspection.rejected else { throw MediaCryptography.Failure.invalidFile }
        try Task.checkCancellation()
        let (original, originalFile) = try await crypto.seal(
            source: clear, directory: root, key: key, attachment: id, role: "original")
        pruneDirectory(
            root, limitBytes: Self.maxCiphertextDiskBytes, keeping: protectedCiphertextURLs(keeping: [originalFile]))
        let manifest = AttachmentManifest(
            version: 1, id: id, kind: .file, key: key, original: original,
            thumbnail: nil, filename: sanitizedName, contentType: inspection.effectiveMime,
            width: nil, height: nil, durationMillis: nil
        )
        do {
            try manifest.validate()
            return manifest
        } catch {
            try? FileManager.default.removeItem(at: originalFile)
            throw error
        }
    }

    func prepare(
        source: URL,
        kind: AttachmentKind,
        skipPhotoReencode: Bool = false,
        displayFilename: String? = nil,
        declaredMime: String? = nil
    ) async throws -> AttachmentManifest {
        guard [.photo, .video, .voice, .file].contains(kind) else { throw MediaCryptography.Failure.invalidManifest }
        let scoped = source.startAccessingSecurityScopedResource()
        defer { if scoped { source.stopAccessingSecurityScopedResource() } }
        if kind == .file {
            return try await prepareGenericFile(
                source: source, displayFilename: displayFilename, declaredMime: declaredMime)
        }
        let id = UUID().uuidString.lowercased(), key = MediaCryptography.freshKey()
        // AVFoundation selects a demuxer from the local URL's type hint.
        // Keep only a short native type extension, never a sender path/name.
        let sourceType = UTType(filenameExtension: source.pathExtension)
        let hint = sourceType?.preferredFilenameExtension ?? (kind == .voice ? "m4a" : kind == .video ? "mp4" : "img")
        let clear = verified.appendingPathComponent("inspect-\(UUID())").appendingPathExtension(hint)
        let stripped = verified.appendingPathComponent("stripped-\(UUID())")
            .appendingPathExtension(kind == .video ? "mp4" : kind == .voice ? "m4a" : "img")
        let thumb = verified.appendingPathComponent("thumbnail-\(UUID()).jpg")
        var created: [URL] = []
        defer {
            try? FileManager.default.removeItem(at: clear)
            try? FileManager.default.removeItem(at: stripped)
            try? FileManager.default.removeItem(at: thumb)
        }
        do {
            // Bound raw provider import at 200 MB so photos/videos can downscale/transcode
            // before enforcing the 32 MB encrypted wire limit inside `crypto.seal`.
            try copyBounded(source, clear, maxBytes: Self.maxRawStagingBytes)
            var width: Int?, height: Int?, duration: Int?, thumbnail: MediaPart?
            let contentType: String
            let filename: String
            let sealSource: URL
            var image: CGImage?
            if kind == .photo {
                let prepared = try preparePhoto(clear: clear, stripped: stripped, skipPhotoReencode: skipPhotoReencode)
                width = prepared.width
                height = prepared.height
                contentType = prepared.contentType
                filename = prepared.filename
                sealSource = prepared.sealSource
                image = prepared.thumbnailImage
            } else {
                let asset = AVURLAsset(url: clear)
                let length = try await asset.load(.duration).seconds
                guard length.isFinite, length > 0, length <= 180 else { throw MediaCryptography.Failure.invalidFile }
                duration = Int((length * 1000).rounded())
                let video = try await asset.loadTracks(withMediaType: .video)
                let audio = try await asset.loadTracks(withMediaType: .audio)
                if kind == .video {
                    guard let track = video.first else { throw MediaCryptography.Failure.invalidFile }
                    let size = try await track.load(.naturalSize)
                    let transform = try await track.load(.preferredTransform)
                    let oriented = size.applying(transform)
                    width = Int(abs(oriented.width).rounded())
                    height = Int(abs(oriented.height).rounded())
                    guard (1...16384).contains(width!), (1...16384).contains(height!) else {
                        throw MediaCryptography.Failure.invalidFile
                    }
                    let sourceMime = UTType(filenameExtension: source.pathExtension)?.preferredMIMEType ?? "video/mp4"
                    guard sourceMime.hasPrefix("video/") else { throw MediaCryptography.Failure.invalidFile }
                    let generator = AVAssetImageGenerator(asset: asset)
                    generator.appliesPreferredTrackTransform = true
                    generator.maximumSize = CGSize(width: 256, height: 256)
                    image = try await generator.image(at: .zero).image
                    // Re-export video stripping QuickTime/MP4 location, camera, and user-data atoms.
                    try await exportStrippedVideo(asset: asset, destination: stripped)
                    contentType = "video/mp4"
                    filename = "video.mp4"
                    sealSource = stripped
                } else {
                    guard video.isEmpty, !audio.isEmpty else { throw MediaCryptography.Failure.invalidFile }
                    let sourceMime = UTType(filenameExtension: source.pathExtension)?.preferredMIMEType ?? "audio/mp4"
                    guard sourceMime.hasPrefix("audio/") else { throw MediaCryptography.Failure.invalidFile }
                    // Remux voice notes through `AVMutableComposition` to strip container metadata atoms.
                    try await exportStrippedAudio(asset: asset, destination: stripped)
                    contentType = "audio/mp4"
                    filename = "voice.m4a"
                    sealSource = stripped
                }
            }
            try Task.checkCancellation()
            let (original, originalFile) = try await crypto.seal(
                source: sealSource, directory: root, key: key, attachment: id, role: "original")
            created.append(originalFile)
            if let image {
                try writeThumbnail(image, thumb)
                let (part, file) = try await crypto.seal(
                    source: thumb, directory: root, key: key, attachment: id, role: "thumbnail", maxBytes: 512 * 1024)
                thumbnail = part
                created.append(file)
            }
            try Task.checkCancellation()
            pruneDirectory(
                root, limitBytes: Self.maxCiphertextDiskBytes, keeping: protectedCiphertextURLs(keeping: Set(created)))
            let manifest = AttachmentManifest(
                version: 1, id: id, kind: kind, key: key, original: original,
                thumbnail: thumbnail, filename: filename, contentType: contentType, width: width, height: height,
                durationMillis: duration)
            try manifest.validate()
            return manifest
        } catch {
            for file in created { try? FileManager.default.removeItem(at: file) }
            throw error
        }
    }
    @MainActor func ensureUploaded(
        _ manifest: AttachmentManifest, api: any ChatTransport,
        bytes: CiphertextTransport, device: DeviceCredential
    ) async throws {
        try manifest.validate()
        for part in [manifest.original] + (manifest.thumbnail.map { [$0] } ?? []) {
            try await ensurePartUploaded(part, api: api, bytes: bytes, device: device)
        }
    }
    private static func isTransientUploadError(_ error: Error) -> Bool {
        guard let urlError = error as? URLError else { return false }
        switch urlError.code {
        case .networkConnectionLost, .notConnectedToInternet, .timedOut:
            return true
        default:
            return false
        }
    }

    private func sleepForTransientRetry(attempt: Int) async throws {
        try Task.checkCancellation()
        let baseMs = transientRetryDelaysMs[attempt]
        let jitter = transientRetryJitterMs > 0 ? UInt64.random(in: 0...transientRetryJitterMs) : 0
        let totalMs = baseMs + jitter
        if totalMs > 0 {
            try await Task.sleep(for: .milliseconds(totalMs))
        }
        try Task.checkCancellation()
    }

    @MainActor private func ensurePartUploaded(
        _ part: MediaPart, api: any ChatTransport,
        bytes: CiphertextTransport, device: DeviceCredential
    ) async throws {
        let body = try JSONSerialization.data(withJSONObject: [
            "id": part.blobID,
            "ciphertext_bytes": part.ciphertextBytes, "ciphertext_sha256": part.ciphertextSHA256
        ])
        var rateLimitRetries = 0
        var transientRetries = 0
        var serverOrAuthRetries = 0
        var incompleteRetries = 0
        while true {
            try Task.checkCancellation()
            let state: MediaUploadState
            do {
                state = try await api.request("POST", "/v1/media/uploads", body: body, device: device)
            } catch is CancellationError {
                throw CancellationError()
            } catch let error as ServiceFailure where error.status == 429 && rateLimitRetries < 2 {
                rateLimitRetries += 1
                try await sleepForRateLimit(error)
                continue
            } catch  where Self.isTransientUploadError(error) && transientRetries < transientRetryDelaysMs.count {
                let attempt = transientRetries
                transientRetries += 1
                try await sleepForTransientRetry(attempt: attempt)
                continue
            }
            guard state.matches(part) else { throw ServiceFailure(status: 0, code: "invalid_media_response") }
            switch state.state {
            case "ready":
                return
            case "uploading":
                guard let uploadURL = state.upload_url else {
                    _ = try await bytes.upload(part, source: ciphertext(part), device: device)
                    return
                }
                do {
                    try await bytes.uploadDirect(
                        part, source: ciphertext(part), to: uploadURL, method: state.upload_method ?? "PUT")
                } catch is CancellationError {
                    throw CancellationError()
                } catch let error as ServiceFailure where error.status == 429 && rateLimitRetries < 2 {
                    rateLimitRetries += 1
                    try await sleepForRateLimit(error)
                    continue
                } catch let error as ServiceFailure
                    where serverOrAuthRetries == 0 && (error.status == 403 || error.status >= 500)
                {
                    // Refresh signed upload ticket or recover if Bunny already stored the object.
                    serverOrAuthRetries += 1
                    continue
                } catch  where Self.isTransientUploadError(error) && transientRetries < transientRetryDelaysMs.count {
                    let attempt = transientRetries
                    transientRetries += 1
                    try await sleepForTransientRetry(attempt: attempt)
                    continue
                }
                let completed = try await pollUploadComplete(part: part, api: api, device: device)
                if completed { return }
                if incompleteRetries == 0 {
                    incompleteRetries += 1
                    continue
                }
                throw ServiceFailure(status: 409, code: "media_upload_incomplete")
            default:
                throw ServiceFailure(status: 404, code: "media_unavailable")
            }
        }
    }

    /// Polls `POST /v1/media/uploads/{id}/complete` with Android-matching backoff
    /// (`[300ms, 600ms, 1200ms, 2000ms]`) when object storage eventual consistency returns
    /// `409 media_upload_incomplete`, and honors `429 Retry-After`.
    @MainActor private func pollUploadComplete(
        part: MediaPart, api: any ChatTransport, device: DeviceCredential
    ) async throws -> Bool {
        let totalAttempts = uploadCompletePollDelaysMs.count + 1
        var rateLimitRetries = 0
        for pollIndex in 0..<totalAttempts {
            try Task.checkCancellation()
            do {
                let completed: MediaUploadState = try await api.request(
                    "POST", "/v1/media/uploads/\(part.blobID)/complete", body: nil, device: device)
                guard completed.state == "ready", completed.matches(part) else {
                    throw ServiceFailure(status: 0, code: "invalid_media_response")
                }
                return true
            } catch let error as ServiceFailure where error.status == 409 && error.code == "media_upload_incomplete" {
                if pollIndex < uploadCompletePollDelaysMs.count {
                    let delayMs = uploadCompletePollDelaysMs[pollIndex]
                    if delayMs > 0 {
                        try await Task.sleep(for: .milliseconds(delayMs))
                    }
                    continue
                }
                return false
            } catch let error as ServiceFailure where error.status == 429 && rateLimitRetries < 2 {
                rateLimitRetries += 1
                try await sleepForRateLimit(error)
                continue
            }
        }
        return false
    }

    private func sleepForRateLimit(_ error: ServiceFailure) async throws {
        let seconds = min(max(error.retryAfterSeconds ?? 1.0, 0.25), 15.0)
        try await Task.sleep(for: .milliseconds(Int64((seconds * 1_000).rounded())))
    }
    private func hasExpectedFileSize(_ part: MediaPart, at url: URL) throws -> Bool {
        guard FileManager.default.fileExists(atPath: url.path) else { return false }
        let values = try url.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
        return values.isRegularFile == true && values.fileSize == part.ciphertextBytes
    }
    private func matches(_ part: MediaPart, at url: URL) throws -> Bool {
        guard try hasExpectedFileSize(part, at: url) else { return false }
        let file = try FileHandle(forReadingFrom: url)
        defer { try? file.close() }
        var digest = SHA256()
        while let data = try file.read(upToCount: 65536), !data.isEmpty {
            try Task.checkCancellation()
            digest.update(data: data)
        }
        return digest.finalize().map { String(format: "%02x", $0) }.joined() == part.ciphertextSHA256
    }
    enum PhotoFailure: Error { case dimensions }
    static func checkPhotoDimensions(width: Int, height: Int) throws {
        guard (1...16384).contains(width), (1...16384).contains(height), width * height <= 64_000_000 else {
            throw PhotoFailure.dimensions
        }
    }
    static func orientAndCapImage(_ image: CGImage, orientation: UInt32, maxPixelSize: Int) -> CGImage? {
        let safeMax = max(1, maxPixelSize)
        let swapsAxes = (5...8).contains(orientation)
        let uprightW = swapsAxes ? image.height : image.width
        let uprightH = swapsAxes ? image.width : image.height
        guard uprightW > 0, uprightH > 0 else { return nil }
        let longest = max(uprightW, uprightH)
        let scale = longest > safeMax ? CGFloat(safeMax) / CGFloat(longest) : 1.0
        let dstW = max(1, Int((CGFloat(uprightW) * scale).rounded()))
        let dstH = max(1, Int((CGFloat(uprightH) * scale).rounded()))
        let bitmapInfo = CGImageAlphaInfo.premultipliedLast.rawValue | CGBitmapInfo.byteOrder32Big.rawValue
        guard
            let context = CGContext(
                data: nil, width: dstW, height: dstH, bitsPerComponent: 8, bytesPerRow: 0,
                space: CGColorSpaceCreateDeviceRGB(), bitmapInfo: bitmapInfo)
        else { return nil }
        let w = CGFloat(dstW)
        let h = CGFloat(dstH)
        let transform: CGAffineTransform
        switch orientation {
        case 2: transform = CGAffineTransform(a: -1, b: 0, c: 0, d: 1, tx: w, ty: 0)
        case 3: transform = CGAffineTransform(a: -1, b: 0, c: 0, d: -1, tx: w, ty: h)
        case 4: transform = CGAffineTransform(a: 1, b: 0, c: 0, d: -1, tx: 0, ty: h)
        case 5: transform = CGAffineTransform(a: 0, b: -1, c: -1, d: 0, tx: w, ty: h)
        case 6: transform = CGAffineTransform(a: 0, b: -1, c: 1, d: 0, tx: 0, ty: h)
        case 7: transform = CGAffineTransform(a: 0, b: 1, c: 1, d: 0, tx: 0, ty: 0)
        case 8: transform = CGAffineTransform(a: 0, b: 1, c: -1, d: 0, tx: w, ty: 0)
        default: transform = .identity
        }
        context.interpolationQuality = .high
        context.concatenate(transform)
        let drawSize = swapsAxes ? CGSize(width: h, height: w) : CGSize(width: w, height: h)
        context.draw(image, in: CGRect(origin: .zero, size: drawSize))
        return context.makeImage()
    }
    static func decodeSafeThumbnail(source: CGImageSource, maxPixelSize: Int) -> CGImage? {
        let safeMax = max(1, maxPixelSize)
        guard let type = CGImageSourceGetType(source),
            UTType(type as String)?.conforms(to: .image) == true,
            let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
            let width = properties[kCGImagePropertyPixelWidth] as? NSNumber,
            let height = properties[kCGImagePropertyPixelHeight] as? NSNumber,
            (try? checkPhotoDimensions(width: width.intValue, height: height.intValue)) != nil
        else { return nil }
        if let thumb = CGImageSourceCreateThumbnailAtIndex(
            source, 0,
            [
                kCGImageSourceCreateThumbnailFromImageAlways: true,
                kCGImageSourceCreateThumbnailWithTransform: true,
                kCGImageSourceShouldCacheImmediately: true,
                kCGImageSourceThumbnailMaxPixelSize: safeMax
            ] as CFDictionary)
        {
            if max(thumb.width, thumb.height) <= safeMax { return thumb }
            return orientAndCapImage(thumb, orientation: 1, maxPixelSize: safeMax)
        }
        // Fail closed on oversized images if thumbnail decode fails so a 64 MP bitmap never hits RAM.
        guard max(width.intValue, height.intValue) <= safeMax,
            let raw = CGImageSourceCreateImageAtIndex(
                source, 0, [kCGImageSourceShouldCacheImmediately: false] as CFDictionary)
        else { return nil }
        let orientation = (properties[kCGImagePropertyOrientation] as? NSNumber)?.uint32Value ?? 1
        if orientation == 1, max(raw.width, raw.height) <= safeMax { return raw }
        return orientAndCapImage(raw, orientation: orientation, maxPixelSize: safeMax)
    }
    private func obtain(
        _ part: MediaPart, bytes: CiphertextTransport, device: DeviceCredential, forceDownload: Bool = false
    ) async throws -> (url: URL, usedCachedFile: Bool) {
        let source = ciphertext(part)
        if !forceDownload, try hasExpectedFileSize(part, at: source) { return (source, true) }
        if forceDownload { try? FileManager.default.removeItem(at: source) }
        let downloaded = try await bytes.download(part, destination: source, device: device)
        pruneDirectory(
            root, limitBytes: Self.maxCiphertextDiskBytes, keeping: protectedCiphertextURLs(keeping: [downloaded]))
        return (downloaded, false)
    }
    private func withVerifiedCiphertext<T>(
        _ part: MediaPart, bytes: CiphertextTransport, device: DeviceCredential,
        operation: (URL) async throws -> T
    ) async throws -> T {
        let first = try await obtain(part, bytes: bytes, device: device)
        do {
            return try await operation(first.url)
        } catch MediaCryptography.Failure.authentication where first.usedCachedFile {
            let refreshed = try await obtain(part, bytes: bytes, device: device, forceDownload: true)
            return try await operation(refreshed.url)
        }
    }
    func viewPhoto(_ manifest: AttachmentManifest, bytes: CiphertextTransport, device: DeviceCredential) async throws
        -> CGImage
    {
        try manifest.validate()
        guard manifest.kind == .photo else { throw MediaCryptography.Failure.invalidManifest }
        let data = try await withVerifiedCiphertext(manifest.original, bytes: bytes, device: device) { source in
            try await crypto.authenticatedBytes(
                source: source, key: manifest.key,
                attachment: manifest.id, part: manifest.original)
        }
        try Task.checkCancellation()
        guard
            let decoder = CGImageSourceCreateWithData(
                data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary),
            let properties = CGImageSourceCopyPropertiesAtIndex(decoder, 0, nil) as? [CFString: Any],
            let width = properties[kCGImagePropertyPixelWidth] as? NSNumber,
            let height = properties[kCGImagePropertyPixelHeight] as? NSNumber,
            let type = CGImageSourceGetType(decoder), UTType(type as String)?.conforms(to: .image) == true
        else {
            throw MediaCryptography.Failure.invalidFile
        }
        try Self.checkPhotoDimensions(width: width.intValue, height: height.intValue)
        guard let image = Self.decodeSafeThumbnail(source: decoder, maxPixelSize: 1536) else {
            throw MediaCryptography.Failure.invalidFile
        }
        try Task.checkCancellation()
        return image
    }
    func open(_ manifest: AttachmentManifest, thumbnail: Bool, bytes: CiphertextTransport, device: DeviceCredential)
        async throws -> URL
    {
        try manifest.validate()
        let part: MediaPart
        if thumbnail {
            guard let value = manifest.thumbnail else { throw MediaCryptography.Failure.invalidManifest }
            part = value
        } else {
            part = manifest.original
        }
        // AVFoundation relies on a file-type hint even after authenticated bytes
        // have been verified. Derive only a bounded platform MIME extension;
        // sender filenames never become paths or extensions.
        // Always decrypt to a unique per-job URL so concurrent playback/transcription
        // jobs can never delete or overwrite each other's file in `defer`.
        let mediaType = thumbnail ? "image/jpeg" : manifest.contentType
        let suggested = UTType(mimeType: mediaType)?.preferredFilenameExtension ?? "bin"
        let suffix = suggested.range(of: "^[A-Za-z0-9]{1,10}$", options: .regularExpression) != nil ? suggested : "bin"
        let opened = try await withVerifiedCiphertext(part, bytes: bytes, device: device) { source in
            try await crypto.open(
                source: source,
                destination: verified.appendingPathComponent(
                    "\(manifest.id).\(part.role).\(UUID().uuidString.lowercased()).verified.\(suffix)"),
                key: manifest.key, attachment: manifest.id, part: part)
        }
        pruneDirectory(verified, limitBytes: Self.maxVerifiedDiskBytes, keeping: [opened])
        return opened
    }

    /// Returns `false` for groups above 25 members (`GroupsV2Policy.largeGroupUxThreshold`),
    /// enforcing thumbnail-first lazy media downloads to protect bandwidth and Bunny CDN egress.
    static func shouldAutoDownloadOriginal(groupMemberCount: Int) -> Bool {
        !GroupsV2Policy.behavior(for: groupMemberCount).requireThumbnailFirstMedia
    }

    /// Group-aware attachment opener enforcing thumbnail-first lazy downloads above 25 members
    /// unless the user explicitly tapped to download the full original media.
    func openForGroup(
        _ manifest: AttachmentManifest,
        memberCount: Int,
        userRequestedFull: Bool,
        bytes: CiphertextTransport,
        device: DeviceCredential
    ) async throws -> URL {
        let preferThumbnail =
            !userRequestedFull && !Self.shouldAutoDownloadOriginal(groupMemberCount: memberCount)
            && manifest.thumbnail != nil
        return try await open(manifest, thumbnail: preferThumbnail, bytes: bytes, device: device)
    }

    /// Decrypts a locally cached thumbnail (or locally cached original for photos only) without ever
    /// hitting the network. Returns `nil` when no authenticated ciphertext is stored on disk yet.
    func cachedThumbnailImage(_ manifest: AttachmentManifest, maxPixelSize: Int = 320) async -> CGImage? {
        guard (try? manifest.validate()) != nil, manifest.kind == .photo || manifest.kind == .video else { return nil }
        let candidates: [MediaPart] =
            manifest.kind == .photo
            ? [manifest.thumbnail, manifest.original].compactMap { $0 }
            : [manifest.thumbnail].compactMap { $0 }
        for part in candidates {
            let source = ciphertext(part)
            guard (try? hasExpectedFileSize(part, at: source)) == true else { continue }
            let data: Data
            do {
                data = try await crypto.authenticatedBytes(
                    source: source, key: manifest.key, attachment: manifest.id, part: part)
            } catch MediaCryptography.Failure.authentication {
                try? FileManager.default.removeItem(at: source)
                continue
            } catch {
                continue
            }
            guard !Task.isCancelled,
                let decoder = CGImageSourceCreateWithData(
                    data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary),
                let image = Self.decodeSafeThumbnail(source: decoder, maxPixelSize: maxPixelSize)
            else { continue }
            return image
        }
        return nil
    }

    /// Loads an inline thumbnail preview for a photo attachment: prefers locally cached ciphertext,
    /// and lazily fetches the small encrypted thumbnail part (or small original <= 1 MiB when no
    /// separate thumbnail exists, e.g. compact PNG screenshots from Android).
    func loadThumbnailImage(
        _ manifest: AttachmentManifest,
        bytes: CiphertextTransport,
        device: DeviceCredential,
        maxPixelSize: Int = 512
    ) async throws -> CGImage? {
        try manifest.validate()
        guard manifest.kind == .photo else { return nil }
        if let local = await cachedThumbnailImage(manifest, maxPixelSize: maxPixelSize) {
            return local
        }
        let targetPart: MediaPart?
        if let thumb = manifest.thumbnail {
            targetPart = thumb
        } else if manifest.original.ciphertextBytes <= 1_048_576 {
            targetPart = manifest.original
        } else {
            targetPart = nil
        }
        guard let part = targetPart else { return nil }
        let data = try await withVerifiedCiphertext(part, bytes: bytes, device: device) { source in
            try await crypto.authenticatedBytes(
                source: source, key: manifest.key, attachment: manifest.id, part: part)
        }
        try Task.checkCancellation()
        guard
            let decoder = CGImageSourceCreateWithData(
                data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary)
        else { return nil }
        return Self.decodeSafeThumbnail(source: decoder, maxPixelSize: maxPixelSize)
    }
}

/// Bounded in-memory LRU of locally decrypted drawer thumbnails; cleared on delete, sign-out, or account erasure.
actor ChatMediaDrawerThumbnailCache {
    static let shared = ChatMediaDrawerThumbnailCache()
    private static let maxEntries = 96
    private static let globalPurgeEpoch = OSAllocatedUnfairLock<UInt64>(initialState: 0)

    static func currentPurgeEpoch() -> UInt64 {
        globalPurgeEpoch.withLock { $0 }
    }

    @discardableResult
    static func bumpPurgeEpochSync() -> UInt64 {
        globalPurgeEpoch.withLock { epoch in
            epoch &+= 1
            return epoch
        }
    }

    private var images: [String: CGImage] = [:]
    private var order: [String] = []
    private var observedGlobalEpoch: UInt64 = 0

    private func evictIfEpochAdvanced() {
        let current = Self.currentPurgeEpoch()
        guard current != observedGlobalEpoch else { return }
        images.removeAll()
        order.removeAll()
        observedGlobalEpoch = current
    }

    /// Evicts cached thumbnails only if a synchronous purge epoch bump occurred since last access.
    func evictStaleForEpoch() {
        evictIfEpochAdvanced()
    }

    func image(account: UUID, attachmentID: String) -> CGImage? {
        evictIfEpochAdvanced()
        let key = "\(account.uuidString.lowercased())/\(attachmentID)"
        guard let value = images[key] else { return nil }
        if let idx = order.firstIndex(of: key) {
            order.remove(at: idx)
            order.append(key)
        }
        return value
    }

    func store(_ image: CGImage, account: UUID, attachmentID: String, epoch: UInt64? = nil) {
        evictIfEpochAdvanced()
        if let epoch, epoch != Self.currentPurgeEpoch() { return }
        let key = "\(account.uuidString.lowercased())/\(attachmentID)"
        images[key] = image
        if let idx = order.firstIndex(of: key) {
            order.remove(at: idx)
        }
        order.append(key)
        if order.count > Self.maxEntries {
            let overflow = order.count - Self.maxEntries
            for evicted in order.prefix(overflow) {
                images.removeValue(forKey: evicted)
            }
            order.removeFirst(overflow)
        }
    }

    func purge(attachmentIDs: Set<String>) {
        evictIfEpochAdvanced()
        guard !attachmentIDs.isEmpty else { return }
        let suffixMatches = images.keys.filter { key in
            attachmentIDs.contains { key.hasSuffix("/" + $0) }
        }
        for key in suffixMatches {
            images.removeValue(forKey: key)
            order.removeAll { $0 == key }
        }
    }

    func reset() {
        observedGlobalEpoch = Self.currentPurgeEpoch()
        images.removeAll()
        order.removeAll()
    }
}
