import Foundation
import CryptoKit
import Darwin
import LibSignalClient
import VipiCore

enum AttachmentKind: String, Codable, Sendable { case photo, video, voice, file }
struct MediaPart: Codable, Equatable, Sendable {
    let blobID: String
    let role: String
    let plaintextBytes: Int
    let ciphertextBytes: Int
    let ciphertextSHA256: String
    enum CodingKeys: String, CodingKey {
        case blobID = "blob_id", role, plaintextBytes = "plaintext_bytes"
        case ciphertextBytes = "ciphertext_bytes", ciphertextSHA256 = "ciphertext_sha256"
    }
    func validate(maxBytes: Int = MediaCryptography.maxBytes) throws {
        guard UUID(uuidString: blobID)?.uuidString.lowercased() == blobID,
            ["original", "thumbnail"].contains(role), (1...maxBytes).contains(plaintextBytes),
            ciphertextBytes == plaintextBytes + 28,
            ciphertextSHA256.range(of: "^[a-f0-9]{64}$", options: .regularExpression) != nil
        else {
            throw MediaCryptography.Failure.invalidManifest
        }
    }
}

/// Key and descriptive metadata are encrypted in the existing Signal payload.
struct AttachmentManifest: Codable, Equatable, Sendable {
    let version: Int
    let id: String
    let kind: AttachmentKind
    let key: Data
    let original: MediaPart
    let thumbnail: MediaPart?
    let filename: String
    let contentType: String
    let width: Int?
    let height: Int?
    let durationMillis: Int?
    let transcript_preview: String?
    let transcript_lang: String?
    enum CodingKeys: String, CodingKey {
        case version, id, kind, key, original, thumbnail, filename, width, height
        case contentType = "content_type", durationMillis = "duration_ms"
        case transcript_preview, transcript_lang
    }
    init(
        version: Int,
        id: String,
        kind: AttachmentKind,
        key: Data,
        original: MediaPart,
        thumbnail: MediaPart?,
        filename: String,
        contentType: String,
        width: Int?,
        height: Int?,
        durationMillis: Int?,
        transcript_preview: String? = nil,
        transcript_lang: String? = nil
    ) {
        self.version = version
        self.id = id
        self.kind = kind
        self.key = key
        self.original = original
        self.thumbnail = thumbnail
        self.filename = filename
        self.contentType = contentType
        self.width = width
        self.height = height
        self.durationMillis = durationMillis
        let sanitizedPreview = VoiceNoteTranscriptCore.sanitizeTranscriptPreview(transcript_preview)
        self.transcript_preview = sanitizedPreview
        self.transcript_lang =
            sanitizedPreview != nil ? VoiceNoteTranscriptCore.sanitizeTranscriptLanguage(transcript_lang) : nil
    }
    init(from decoder: Decoder) throws {
        let container = try decoder.container(keyedBy: CodingKeys.self)
        let rawPreview = try container.decodeIfPresent(String.self, forKey: .transcript_preview)
        let rawLang = try container.decodeIfPresent(String.self, forKey: .transcript_lang)
        self.init(
            version: try container.decode(Int.self, forKey: .version),
            id: try container.decode(String.self, forKey: .id),
            kind: try container.decode(AttachmentKind.self, forKey: .kind),
            key: try container.decode(Data.self, forKey: .key),
            original: try container.decode(MediaPart.self, forKey: .original),
            thumbnail: try container.decodeIfPresent(MediaPart.self, forKey: .thumbnail),
            filename: try container.decode(String.self, forKey: .filename),
            contentType: try container.decode(String.self, forKey: .contentType),
            width: try container.decodeIfPresent(Int.self, forKey: .width),
            height: try container.decodeIfPresent(Int.self, forKey: .height),
            durationMillis: try container.decodeIfPresent(Int.self, forKey: .durationMillis),
            transcript_preview: rawPreview,
            transcript_lang: rawLang
        )
    }
    var blobIDs: [String] { [original.blobID] + (thumbnail.map { [$0.blobID] } ?? []) }
    func validate() throws {
        guard version == 1, UUID(uuidString: id)?.uuidString.lowercased() == id, key.count == 32,
            !filename.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, filename.utf16.count <= 255,
            !filename.unicodeScalars.contains(where: { $0.value < 32 }), (1...127).contains(contentType.count),
            original.role == "original", width.map({ (1...16384).contains($0) }) ?? true,
            height.map({ (1...16384).contains($0) }) ?? true,
            durationMillis.map({ (1...180000).contains($0) }) ?? true,
            transcript_preview.map({ $0.count <= VoiceNoteTranscriptCore.maxTranscriptPreviewChars }) ?? true
        else { throw MediaCryptography.Failure.invalidManifest }
        guard thumbnail?.blobID != original.blobID else { throw MediaCryptography.Failure.invalidManifest }
        try original.validate()
        if let thumbnail {
            guard thumbnail.role == "thumbnail" else { throw MediaCryptography.Failure.invalidManifest }
            try thumbnail.validate(maxBytes: 512 * 1024)
        }
    }
}

/// Bounded concurrency gate so large video seal/open jobs never serialize thumbnail decrypts
/// behind a single actor while still capping peak memory across simultaneous transfers.
private actor MediaCryptoPool {
    private let limit: Int
    private var active = 0
    private var waiters: [(id: UUID, continuation: CheckedContinuation<Void, Error>)] = []

    init(limit: Int = 4) {
        self.limit = max(1, limit)
    }

    func withPermit<T: Sendable>(_ operation: @escaping @Sendable () throws -> T) async throws -> T {
        try await acquire()
        defer { release() }
        try Task.checkCancellation()
        let task = Task.detached(priority: .userInitiated) {
            try operation()
        }
        return try await withTaskCancellationHandler {
            try await task.value
        } onCancel: {
            task.cancel()
        }
    }

    private func acquire() async throws {
        try Task.checkCancellation()
        if active < limit {
            active += 1
            return
        }
        let waiterID = UUID()
        try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
                if Task.isCancelled {
                    continuation.resume(throwing: CancellationError())
                } else {
                    waiters.append((waiterID, continuation))
                }
            }
        } onCancel: {
            Task { await self.cancelWaiter(waiterID) }
        }
    }

    private func cancelWaiter(_ id: UUID) {
        guard let idx = waiters.firstIndex(where: { $0.id == id }) else { return }
        let entry = waiters.remove(at: idx)
        entry.continuation.resume(throwing: CancellationError())
    }

    private func release() {
        while !waiters.isEmpty {
            let next = waiters.removeFirst()
            next.continuation.resume()
            return
        }
        active = max(0, active - 1)
    }
}

/// Wire-compatible streaming AES-256-GCM `[12B nonce][ciphertext][16B tag]` matching CryptoKit's
/// combined representation and Android's streaming `MediaCryptography.kt`.
/// Streams in 64 KiB chunks using `LibSignalClient`'s constant-time `Aes256GcmEncryption`/
/// `Aes256GcmDecryption` over a bounded 4-slot worker pool so 32 MiB videos never spike RAM or
/// head-of-line block thumbnail decryptions.
final class MediaCryptography: Sendable {
    static let shared = MediaCryptography()
    private let pool = MediaCryptoPool(limit: 4)
    private init() {}
    static let maxBytes = 32 * 1024 * 1024
    static let chunkBytes = 64 * 1024
    private static let nonceBytes = 12
    private static let tagBytes = 16
    enum Failure: Error { case invalidManifest, invalidFile, tooLarge, authentication }
    static func freshKey() -> Data { SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) } }
    private static func aad(_ id: String, _ role: String) -> Data { Data("vipi-attachment-v1\0\(id)\0\(role)".utf8) }
    private static func hexDigest(_ digest: SHA256.Digest) -> String {
        digest.map { String(format: "%02x", $0) }.joined()
    }

    func seal(
        source: URL, directory: URL, key: Data, attachment: String, role: String,
        maxBytes: Int = MediaCryptography.maxBytes
    ) async throws -> (MediaPart, URL) {
        try await pool.withPermit {
            guard key.count == 32, UUID(uuidString: attachment)?.uuidString.lowercased() == attachment,
                ["original", "thumbnail"].contains(role), (1...Self.maxBytes).contains(maxBytes)
            else { throw Failure.invalidManifest }
            let values = try source.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
            guard values.isRegularFile == true, let size = values.fileSize, size > 0 else {
                throw Failure.invalidFile
            }
            guard size <= maxBytes else { throw Failure.tooLarge }
            try Task.checkCancellation()

            let fm = FileManager.default
            try fm.createDirectory(
                at: directory, withIntermediateDirectories: true,
                attributes: [.posixPermissions: 0o700])
            let blob = UUID().uuidString.lowercased()
            let target = directory.appendingPathComponent(blob + ".ciphertext")
            let partial = directory.appendingPathComponent(".\(blob).partial-\(UUID().uuidString)")
            var promoted = false
            defer {
                if !promoted { try? fm.removeItem(at: partial) }
            }
            guard fm.createFile(atPath: partial.path, contents: nil, attributes: [.posixPermissions: 0o600]) else {
                throw Failure.invalidFile
            }

            let nonce = AES.GCM.Nonce().withUnsafeBytes { Data($0) }
            guard nonce.count == Self.nonceBytes else { throw Failure.authentication }
            let cipher: Aes256GcmEncryption
            do {
                cipher = try Aes256GcmEncryption(key: key, nonce: nonce, associatedData: Self.aad(attachment, role))
            } catch {
                throw Failure.authentication
            }

            var hasher = SHA256()
            var plaintextBytes = 0
            do {
                let input = try FileHandle(forReadingFrom: source)
                let output = try FileHandle(forWritingTo: partial)
                defer {
                    try? input.close()
                    try? output.close()
                }
                hasher.update(data: nonce)
                try output.write(contentsOf: nonce)

                while let raw = try input.read(upToCount: Self.chunkBytes), !raw.isEmpty {
                    try Task.checkCancellation()
                    plaintextBytes += raw.count
                    guard plaintextBytes <= maxBytes else { throw Failure.tooLarge }
                    var chunk = raw
                    do {
                        try cipher.encrypt(&chunk)
                    } catch {
                        throw Failure.authentication
                    }
                    hasher.update(data: chunk)
                    try output.write(contentsOf: chunk)
                }
                guard plaintextBytes > 0, plaintextBytes == size else { throw Failure.invalidFile }
                let tag: Data
                do {
                    tag = try cipher.computeTag()
                } catch {
                    throw Failure.authentication
                }
                guard tag.count == Self.tagBytes else { throw Failure.authentication }
                hasher.update(data: tag)
                try output.write(contentsOf: tag)
                try output.synchronize()
            }

            try Task.checkCancellation()
            if fm.fileExists(atPath: target.path) {
                _ = try fm.replaceItemAt(target, withItemAt: partial)
            } else {
                try fm.moveItem(at: partial, to: target)
            }
            promoted = true
            try fm.setAttributes([.posixPermissions: 0o600], ofItemAtPath: target.path)
            try MediaDurability.sync(target)

            let part = MediaPart(
                blobID: blob,
                role: role,
                plaintextBytes: plaintextBytes,
                ciphertextBytes: plaintextBytes + Self.nonceBytes + Self.tagBytes,
                ciphertextSHA256: Self.hexDigest(hasher.finalize()))
            try part.validate(maxBytes: maxBytes)
            return (part, target)
        }
    }

    func open(source: URL, destination: URL, key: Data, attachment: String, part: MediaPart) async throws -> URL {
        try await pool.withPermit {
            try part.validate()
            guard key.count == 32 else { throw Failure.invalidManifest }
            let values = try source.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
            guard values.isRegularFile == true, values.fileSize == part.ciphertextBytes else {
                throw Failure.authentication
            }
            try Task.checkCancellation()

            let fm = FileManager.default
            let parent = destination.deletingLastPathComponent()
            try fm.createDirectory(
                at: parent, withIntermediateDirectories: true,
                attributes: [.posixPermissions: 0o700, .protectionKey: FileProtectionType.complete])
            let partial = parent.appendingPathComponent(".open-\(UUID().uuidString).partial")
            var promoted = false
            defer {
                if !promoted { try? fm.removeItem(at: partial) }
            }
            guard
                fm.createFile(
                    atPath: partial.path, contents: nil,
                    attributes: [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete])
            else {
                throw Failure.invalidFile
            }

            var hasher = SHA256()
            do {
                let input = try FileHandle(forReadingFrom: source)
                let output = try FileHandle(forWritingTo: partial)
                defer {
                    try? input.close()
                    try? output.close()
                }
                guard let nonce = try input.read(upToCount: Self.nonceBytes), nonce.count == Self.nonceBytes else {
                    throw Failure.authentication
                }
                hasher.update(data: nonce)
                let cipher: Aes256GcmDecryption
                do {
                    cipher = try Aes256GcmDecryption(
                        key: key, nonce: nonce, associatedData: Self.aad(attachment, part.role))
                } catch {
                    throw Failure.authentication
                }

                var remaining = part.plaintextBytes
                while remaining > 0 {
                    try Task.checkCancellation()
                    let toRead = min(remaining, Self.chunkBytes)
                    guard let raw = try input.read(upToCount: toRead), !raw.isEmpty else {
                        throw Failure.authentication
                    }
                    hasher.update(data: raw)
                    var chunk = raw
                    do {
                        try cipher.decrypt(&chunk)
                    } catch {
                        throw Failure.authentication
                    }
                    try output.write(contentsOf: chunk)
                    remaining -= raw.count
                }

                guard let tag = try input.read(upToCount: Self.tagBytes), tag.count == Self.tagBytes else {
                    throw Failure.authentication
                }
                if let extra = try input.read(upToCount: 1), !extra.isEmpty {
                    throw Failure.authentication
                }
                hasher.update(data: tag)
                guard Self.hexDigest(hasher.finalize()) == part.ciphertextSHA256 else {
                    throw Failure.authentication
                }
                let tagValid: Bool
                do {
                    tagValid = try cipher.verifyTag(tag)
                } catch {
                    throw Failure.authentication
                }
                guard tagValid else { throw Failure.authentication }
                try output.synchronize()
            }

            try Task.checkCancellation()
            if fm.fileExists(atPath: destination.path) {
                _ = try fm.replaceItemAt(destination, withItemAt: partial)
            } else {
                try fm.moveItem(at: partial, to: destination)
            }
            promoted = true
            try fm.setAttributes(
                [.posixPermissions: 0o600, .protectionKey: FileProtectionType.complete],
                ofItemAtPath: destination.path)
            try MediaDurability.sync(destination)
            return destination
        }
    }

    func authenticatedBytes(source: URL, key: Data, attachment: String, part: MediaPart) async throws -> Data {
        try await pool.withPermit {
            try part.validate()
            guard key.count == 32 else { throw Failure.invalidManifest }
            let values = try source.resourceValues(forKeys: [.fileSizeKey, .isRegularFileKey])
            guard values.isRegularFile == true, values.fileSize == part.ciphertextBytes else {
                throw Failure.authentication
            }
            try Task.checkCancellation()

            let input = try FileHandle(forReadingFrom: source)
            defer { try? input.close() }
            guard let nonce = try input.read(upToCount: Self.nonceBytes), nonce.count == Self.nonceBytes else {
                throw Failure.authentication
            }
            var hasher = SHA256()
            hasher.update(data: nonce)
            let cipher: Aes256GcmDecryption
            do {
                cipher = try Aes256GcmDecryption(
                    key: key, nonce: nonce, associatedData: Self.aad(attachment, part.role))
            } catch {
                throw Failure.authentication
            }

            var clear = Data()
            clear.reserveCapacity(part.plaintextBytes)
            var remaining = part.plaintextBytes
            while remaining > 0 {
                try Task.checkCancellation()
                let toRead = min(remaining, Self.chunkBytes)
                guard let raw = try input.read(upToCount: toRead), !raw.isEmpty else {
                    throw Failure.authentication
                }
                hasher.update(data: raw)
                var chunk = raw
                do {
                    try cipher.decrypt(&chunk)
                } catch {
                    throw Failure.authentication
                }
                clear.append(chunk)
                remaining -= raw.count
            }

            guard let tag = try input.read(upToCount: Self.tagBytes), tag.count == Self.tagBytes else {
                throw Failure.authentication
            }
            if let extra = try input.read(upToCount: 1), !extra.isEmpty {
                throw Failure.authentication
            }
            hasher.update(data: tag)
            guard Self.hexDigest(hasher.finalize()) == part.ciphertextSHA256 else {
                throw Failure.authentication
            }
            let tagValid: Bool
            do {
                tagValid = try cipher.verifyTag(tag)
            } catch {
                throw Failure.authentication
            }
            guard tagValid, clear.count == part.plaintextBytes else { throw Failure.authentication }
            try Task.checkCancellation()
            return clear
        }
    }
}

enum MessageAttachments {
    static func validate(_ values: [AttachmentManifest]) throws {
        guard values.count <= 4, Set(values.map(\.id)).count == values.count else {
            throw MessageJournal.Failure.invalidMessage
        }
        for value in values { try value.validate() }
        let blobs = values.flatMap(\.blobIDs)
        guard blobs.count <= 8, Set(blobs).count == blobs.count else { throw MessageJournal.Failure.invalidMessage }
    }
}

/// Commit opaque/verified file bytes and their rename before journal references.
/// This is not a claim of qualification against physical power loss.
enum MediaDurability {
    static func sync(_ file: URL) throws {
        let descriptor = Darwin.open(file.path, O_RDWR | O_NOFOLLOW)
        guard descriptor >= 0 else { throw POSIXError(POSIXErrorCode(rawValue: errno) ?? .EIO) }
        defer { Darwin.close(descriptor) }
        guard Darwin.fsync(descriptor) == 0 else { throw POSIXError(POSIXErrorCode(rawValue: errno) ?? .EIO) }
        let directory = Darwin.open(file.deletingLastPathComponent().path, O_RDONLY)
        guard directory >= 0 else { throw POSIXError(POSIXErrorCode(rawValue: errno) ?? .EIO) }
        defer { Darwin.close(directory) }
        guard Darwin.fsync(directory) == 0 else { throw POSIXError(POSIXErrorCode(rawValue: errno) ?? .EIO) }
    }
}
