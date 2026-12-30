import CoreGraphics
import CryptoKit
import Foundation
import Observation
import os
import VipiCore

@MainActor
private final class WeakMyPhoneAiStoreBox {
    weak var store: MyPhoneAiStore?
    init(_ store: MyPhoneAiStore) { self.store = store }
}

/// Local encrypted, zero-network store for the `"My Phone"` on-device AI chat contact.
///
/// Persists messages encrypted with CryptoKit `AES.GCM` under
/// `Application Support/MyPhoneLocalAI/thread.enc` and encrypted photo/voice/video blobs under
/// `Application Support/MyPhoneLocalAI/my_phone_media/` (`0o600`, excluded from iCloud backup,
/// strictly isolated from `MessageVault` / Signal envelopes), wiping everything on `clearChat()`
/// and `wipeAllLocalData()`.
@MainActor
@Observable
final class MyPhoneAiStore {
    static let directoryName = "MyPhoneLocalAI"
    static let threadFileName = "thread.enc"
    static let mediaDirectoryName = "my_phone_media"
    static let playbackTempDirectoryName = "vipi-my-phone-playback"
    static let maxMediaBytes = MyPhoneAiEncryptedStorage.maxMediaBytes
    private static let maxThumbnailCacheEntries = 48
    private static let logger = Logger(subsystem: "co.fallsoft.vipi", category: "MyPhoneAiStore")
    private static var liveStores: [WeakMyPhoneAiStoreBox] = []

    private let baseDirectory: URL
    private let keyProvider: any MyPhoneAiKeyProvider
    private let engine: MyPhoneAiEngine
    private let mediaAnalyzer: any MyPhoneAiMediaAnalyzing
    private let clockMs: () -> Int64
    @ObservationIgnored private var generationTask: Task<Void, Never>?
    @ObservationIgnored private var ephemeralEpoch: UInt64 = 0
    @ObservationIgnored private var thumbnailCache: [String: CGImage] = [:]
    @ObservationIgnored private var thumbnailOrder: [String] = []

    private(set) var availability: MyPhoneAiAvailability = .unavailable
    private(set) var hasCheckedAvailability = false
    private(set) var messages: [MyPhoneAiMessage] = []
    private(set) var isGenerating = false
    private(set) var isAnalyzingMedia = false
    private(set) var streamingText = ""
    private(set) var statusNotice: String?
    private(set) var practiceLanguageOverride: String?

    var latestMessage: MyPhoneAiMessage? { messages.last }

    var storageDirectoryURL: URL {
        baseDirectory.appendingPathComponent(Self.directoryName, isDirectory: true)
    }

    var threadFileURL: URL {
        storageDirectoryURL.appendingPathComponent(Self.threadFileName, isDirectory: false)
    }

    var mediaDirectoryURL: URL {
        storageDirectoryURL.appendingPathComponent(Self.mediaDirectoryName, isDirectory: true)
    }

    var playbackTempDirectoryURL: URL {
        FileManager.default.temporaryDirectory
            .appendingPathComponent(Self.playbackTempDirectoryName, isDirectory: true)
    }

    init(
        baseDirectory: URL = URL.applicationSupportDirectory,
        keyProvider: any MyPhoneAiKeyProvider = KeychainMyPhoneAiKeyProvider(),
        engine: MyPhoneAiEngine = MyPhoneAiEngine(),
        mediaAnalyzer: any MyPhoneAiMediaAnalyzing = DefaultMyPhoneAiMediaAnalyzer(),
        clockMs: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1_000) }
    ) {
        self.baseDirectory = baseDirectory
        self.keyProvider = keyProvider
        self.engine = engine
        self.mediaAnalyzer = mediaAnalyzer
        self.clockMs = clockMs
        Self.registerInstance(self)
        loadFromDisk()
        refreshAvailability()
    }

    func effectiveTargetLanguage(defaultTargetLanguage: String) -> String {
        MyPhoneAiPromptPolicy.normalizeLanguageCode(practiceLanguageOverride)
            ?? MyPhoneAiPromptPolicy.normalizeLanguageCode(defaultTargetLanguage)
            ?? defaultTargetLanguage
    }

    func refreshAvailability() {
        availability = engine.availability()
        hasCheckedAvailability = true
    }

    func setPracticeLanguageOverride(_ code: String?) {
        practiceLanguageOverride = MyPhoneAiPromptPolicy.normalizeLanguageCode(code)
        persistToDisk()
    }

    func dismissStatusNotice() {
        statusNotice = nil
    }

    @discardableResult
    func sendMessage(
        rawText: String,
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Bool
    ) -> Bool {
        let text = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !isGenerating, availability.canSendMessage else { return false }
        statusNotice = nil
        let priorTurns = messages
        let userMessage = MyPhoneAiMessage(
            id: UUID().uuidString.lowercased(),
            role: .user,
            text: text,
            timestampMs: clockMs()
        )
        messages = capMessages(priorTurns + [userMessage])
        persistToDisk()
        let capturedEpoch = ephemeralEpoch
        isGenerating = true
        streamingText = ""
        let targetLang = effectiveTargetLanguage(defaultTargetLanguage: defaultTargetLanguage)
        let instructions = MyPhoneAiPromptPolicy.buildSystemInstructions(
            knownLanguage: knownLanguage,
            targetLanguage: targetLang,
            immersionEnabled: immersionEnabled
        )
        generationTask = Task { @MainActor [weak self] in
            guard let self else { return }
            let result = await self.engine.reply(
                systemInstructions: instructions,
                priorTurns: priorTurns,
                userText: text,
                attachment: nil,
                onPartial: { [weak self] partial in
                    await MainActor.run {
                        guard let self, self.isGenerating, self.ephemeralEpoch == capturedEpoch else { return }
                        self.streamingText = partial
                    }
                }
            )
            self.finishGeneration(with: result, expectedEpoch: capturedEpoch)
        }
        return true
    }

    @discardableResult
    func sendPhotoMessage(
        data: Data,
        mimeType: String = "image/jpeg",
        caption: String = "",
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Bool
    ) -> Bool {
        guard !isGenerating, availability.canSendMessage else { return false }
        guard !data.isEmpty else {
            statusNotice = "Couldn't read that photo."
            return false
        }
        guard data.count <= Self.maxMediaBytes else {
            statusNotice = "Choose a photo smaller than 32 MB."
            return false
        }
        let ext = MyPhoneAiEncryptedStorage.fileExtension(forMimeType: mimeType, fallback: "jpg")
        let relativePath = "photo_\(UUID().uuidString.lowercased()).\(ext)"
        let cleanMime = mimeType.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "image/jpeg" : mimeType
        return startMultimodalSend(
            caption: caption,
            relativePath: relativePath,
            knownLanguage: knownLanguage,
            defaultTargetLanguage: defaultTargetLanguage,
            immersionEnabled: immersionEnabled
        ) { analyzer, mediaDir, keyProvider, preferredLangs in
            let analysis = await analyzer.analyzePhoto(
                data: data,
                mimeType: cleanMime,
                preferredLanguages: preferredLangs
            )
            try Task.checkCancellation()
            try MyPhoneAiEncryptedStorage.writeEncryptedBlob(
                data: data,
                relativePath: relativePath,
                mediaDirectory: mediaDir,
                keyProvider: keyProvider
            )
            return MyPhoneAiAttachment(
                kind: .photo,
                relativePath: relativePath,
                mimeType: cleanMime,
                durationMs: nil,
                extractedContext: analysis.extractedContext
            )
        }
    }

    @discardableResult
    func sendVoiceNoteMessage(
        audioURL: URL,
        durationMs: Int64? = nil,
        caption: String = "",
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Bool,
        deleteSourceOnFinish: Bool = false
    ) -> Bool {
        guard !isGenerating, availability.canSendMessage else {
            if deleteSourceOnFinish { try? FileManager.default.removeItem(at: audioURL) }
            return false
        }
        let relativePath = "voice_\(UUID().uuidString.lowercased()).m4a"
        return startMultimodalSend(
            caption: caption,
            relativePath: relativePath,
            knownLanguage: knownLanguage,
            defaultTargetLanguage: defaultTargetLanguage,
            immersionEnabled: immersionEnabled
        ) { analyzer, mediaDir, keyProvider, preferredLangs in
            defer {
                if deleteSourceOnFinish { try? FileManager.default.removeItem(at: audioURL) }
            }
            let rawData = try MyPhoneAiEncryptedStorage.readBoundedLocalFile(at: audioURL)
            let analysis = await analyzer.analyzeVoiceNote(
                url: audioURL,
                durationMs: durationMs,
                preferredLanguages: preferredLangs
            )
            try Task.checkCancellation()
            try MyPhoneAiEncryptedStorage.writeEncryptedBlob(
                data: rawData,
                relativePath: relativePath,
                mediaDirectory: mediaDir,
                keyProvider: keyProvider
            )
            return MyPhoneAiAttachment(
                kind: .voiceNote,
                relativePath: relativePath,
                mimeType: "audio/mp4",
                durationMs: analysis.durationMs,
                extractedContext: analysis.extractedContext
            )
        }
    }

    @discardableResult
    func sendVideoMessage(
        videoURL: URL,
        isVideoCircle: Bool,
        durationMs: Int64? = nil,
        caption: String = "",
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Bool,
        deleteSourceOnFinish: Bool = false
    ) -> Bool {
        guard !isGenerating, availability.canSendMessage else {
            if deleteSourceOnFinish { try? FileManager.default.removeItem(at: videoURL) }
            return false
        }
        let prefix = isVideoCircle ? "circle" : "video"
        let ext = MyPhoneAiEncryptedStorage.videoExtension(from: videoURL)
        let relativePath = "\(prefix)_\(UUID().uuidString.lowercased()).\(ext)"
        let mimeType = ext == "mov" ? "video/quicktime" : "video/mp4"
        return startMultimodalSend(
            caption: caption,
            relativePath: relativePath,
            knownLanguage: knownLanguage,
            defaultTargetLanguage: defaultTargetLanguage,
            immersionEnabled: immersionEnabled
        ) { analyzer, mediaDir, keyProvider, preferredLangs in
            defer {
                if deleteSourceOnFinish { try? FileManager.default.removeItem(at: videoURL) }
            }
            let rawData = try MyPhoneAiEncryptedStorage.readBoundedLocalFile(at: videoURL)
            let analysis = await analyzer.analyzeVideo(
                url: videoURL,
                isVideoCircle: isVideoCircle,
                durationMs: durationMs,
                preferredLanguages: preferredLangs
            )
            try Task.checkCancellation()
            try MyPhoneAiEncryptedStorage.writeEncryptedBlob(
                data: rawData,
                relativePath: relativePath,
                mediaDirectory: mediaDir,
                keyProvider: keyProvider
            )
            return MyPhoneAiAttachment(
                kind: isVideoCircle ? .videoCircle : .video,
                relativePath: relativePath,
                mimeType: mimeType,
                durationMs: analysis.durationMs,
                extractedContext: analysis.extractedContext
            )
        }
    }

    // MARK: - Encrypted Media Persistence & Retrieval

    func writeEncryptedMediaBlob(data: Data, relativePath: String) throws {
        try MyPhoneAiEncryptedStorage.writeEncryptedBlob(
            data: data,
            relativePath: relativePath,
            mediaDirectory: mediaDirectoryURL,
            keyProvider: keyProvider
        )
    }

    func readEncryptedMediaBlob(relativePath: String) throws -> Data {
        try MyPhoneAiEncryptedStorage.readEncryptedBlob(
            relativePath: relativePath,
            mediaDirectory: mediaDirectoryURL,
            keyProvider: keyProvider
        )
    }

    func loadDecryptedPhoto(
        attachment: MyPhoneAiAttachment,
        maxPixelSize: Int = 1_280
    ) async throws -> CGImage {
        let cacheKey = "\(attachment.relativePath)#\(maxPixelSize)"
        if let cached = thumbnailCache[cacheKey] { return cached }
        let mediaDir = mediaDirectoryURL
        let provider = keyProvider
        let capturedEpoch = ephemeralEpoch
        let image = try await Task.detached(priority: .userInitiated) { () -> CGImage in
            let data = try MyPhoneAiEncryptedStorage.readEncryptedBlob(
                relativePath: attachment.relativePath,
                mediaDirectory: mediaDir,
                keyProvider: provider
            )
            guard let decoded = DefaultMyPhoneAiMediaAnalyzer.decodeCGImage(from: data, maxPixelSize: maxPixelSize)
            else {
                throw MyPhoneAiMediaStoreError.decryptionFailed
            }
            return decoded
        }.value
        if ephemeralEpoch == capturedEpoch {
            storeThumbnailInCache(image, forKey: cacheKey)
        }
        return image
    }

    func loadDecryptedVideoThumbnail(attachment: MyPhoneAiAttachment) async -> CGImage? {
        let cacheKey = "video#\(attachment.relativePath)"
        if let cached = thumbnailCache[cacheKey] { return cached }
        let mediaDir = mediaDirectoryURL
        let provider = keyProvider
        let tempDir = playbackTempDirectoryURL
        let capturedEpoch = ephemeralEpoch
        let image = await Task.detached(priority: .userInitiated) { () -> CGImage? in
            guard
                let url = try? MyPhoneAiEncryptedStorage.writeTempPlaybackFile(
                    attachment: attachment,
                    mediaDirectory: mediaDir,
                    tempDirectory: tempDir,
                    keyProvider: provider
                )
            else { return nil }
            defer { try? FileManager.default.removeItem(at: url) }
            return await DefaultMyPhoneAiMediaAnalyzer.extractVideoKeyframe(url: url).image
        }.value
        if let image, ephemeralEpoch == capturedEpoch {
            storeThumbnailInCache(image, forKey: cacheKey)
        }
        return image
    }

    func writeDecryptedMediaToTempFile(attachment: MyPhoneAiAttachment) async throws -> URL {
        let mediaDir = mediaDirectoryURL
        let tempDir = playbackTempDirectoryURL
        let provider = keyProvider
        return try await Task.detached(priority: .userInitiated) {
            try MyPhoneAiEncryptedStorage.writeTempPlaybackFile(
                attachment: attachment,
                mediaDirectory: mediaDir,
                tempDirectory: tempDir,
                keyProvider: provider
            )
        }.value
    }

    func cancelGeneration() {
        generationTask?.cancel()
        generationTask = nil
        isGenerating = false
        isAnalyzingMedia = false
        streamingText = ""
    }

    func clearChat() {
        ephemeralEpoch &+= 1
        cancelGeneration()
        messages = []
        statusNotice = nil
        clearThumbnailCache()
        MyPhoneAiEncryptedStorage.removeDirectoryIfExists(mediaDirectoryURL)
        MyPhoneAiEncryptedStorage.removeDirectoryIfExists(playbackTempDirectoryURL)
        persistToDisk()
    }

    func clearHistory() {
        clearChat()
    }

    func waitForGenerationForTests() async {
        await generationTask?.value
    }

    // MARK: - Private Helpers

    private func startMultimodalSend(
        caption: String,
        relativePath: String,
        knownLanguage: String,
        defaultTargetLanguage: String,
        immersionEnabled: Bool,
        prepare:
            @escaping @Sendable (
                any MyPhoneAiMediaAnalyzing,
                URL,
                any MyPhoneAiKeyProvider,
                [String]
            ) async throws -> MyPhoneAiAttachment
    ) -> Bool {
        statusNotice = nil
        let cleanedCaption = caption.trimmingCharacters(in: .whitespacesAndNewlines)
        let priorTurns = messages
        let capturedEpoch = ephemeralEpoch
        let targetLang = effectiveTargetLanguage(defaultTargetLanguage: defaultTargetLanguage)
        let preferredLangs = Array(Set([targetLang, knownLanguage])).sorted()
        let instructions = MyPhoneAiPromptPolicy.buildSystemInstructions(
            knownLanguage: knownLanguage,
            targetLanguage: targetLang,
            immersionEnabled: immersionEnabled
        )
        let analyzer = mediaAnalyzer
        let mediaDir = mediaDirectoryURL
        let provider = keyProvider

        isGenerating = true
        isAnalyzingMedia = true
        streamingText = ""
        generationTask = Task { @MainActor [weak self] in
            guard let self else { return }
            let attachment: MyPhoneAiAttachment
            do {
                attachment = try await Task.detached(priority: .userInitiated) {
                    try await prepare(analyzer, mediaDir, provider, preferredLangs)
                }.value
            } catch is CancellationError {
                self.removeOrphanedBlobIfPresent(relativePath: relativePath)
                if self.ephemeralEpoch == capturedEpoch {
                    self.finishMediaFailure(notice: nil)
                }
                return
            } catch let error as MyPhoneAiMediaStoreError {
                self.removeOrphanedBlobIfPresent(relativePath: relativePath)
                if self.ephemeralEpoch == capturedEpoch {
                    self.finishMediaFailure(notice: MyPhoneAiEncryptedStorage.userNotice(for: error))
                }
                return
            } catch {
                self.removeOrphanedBlobIfPresent(relativePath: relativePath)
                if self.ephemeralEpoch == capturedEpoch {
                    self.finishMediaFailure(notice: "Couldn't prepare that attachment on this phone.")
                }
                return
            }

            guard !Task.isCancelled, self.ephemeralEpoch == capturedEpoch else {
                self.removeOrphanedBlobIfPresent(relativePath: relativePath)
                return
            }

            self.isAnalyzingMedia = false
            let userMessage = MyPhoneAiMessage(
                id: UUID().uuidString.lowercased(),
                role: .user,
                text: cleanedCaption,
                timestampMs: self.clockMs(),
                attachment: attachment
            )
            self.messages = self.capMessages(priorTurns + [userMessage])
            self.persistToDisk()

            let result = await self.engine.reply(
                systemInstructions: instructions,
                priorTurns: priorTurns,
                userText: cleanedCaption,
                attachment: attachment,
                onPartial: { [weak self] partial in
                    await MainActor.run {
                        guard let self, self.isGenerating, self.ephemeralEpoch == capturedEpoch else { return }
                        self.streamingText = partial
                    }
                }
            )
            self.finishGeneration(with: result, expectedEpoch: capturedEpoch)
        }
        return true
    }

    private func finishMediaFailure(notice: String?) {
        isGenerating = false
        isAnalyzingMedia = false
        streamingText = ""
        generationTask = nil
        statusNotice = notice
    }

    private func finishGeneration(with result: MyPhoneAiReplyResult, expectedEpoch: UInt64) {
        guard ephemeralEpoch == expectedEpoch else { return }
        isGenerating = false
        isAnalyzingMedia = false
        streamingText = ""
        generationTask = nil
        switch result {
        case .success(let text, _):
            let assistantMessage = MyPhoneAiMessage(
                id: UUID().uuidString.lowercased(),
                role: .assistant,
                text: text,
                timestampMs: clockMs()
            )
            messages = capMessages(messages + [assistantMessage])
            persistToDisk()
        case .failure(let kind):
            statusNotice = kind.userNotice
            if kind == .notReady || kind == .unavailable {
                refreshAvailability()
            }
        }
    }

    private func capMessages(_ list: [MyPhoneAiMessage]) -> [MyPhoneAiMessage] {
        list.count > MyPhoneAiPromptPolicy.maxPersistedMessages
            ? Array(list.suffix(MyPhoneAiPromptPolicy.maxPersistedMessages))
            : list
    }

    private func storeThumbnailInCache(_ image: CGImage, forKey key: String) {
        if thumbnailCache[key] == nil {
            while thumbnailOrder.count >= Self.maxThumbnailCacheEntries, let evicted = thumbnailOrder.first {
                thumbnailOrder.removeFirst()
                thumbnailCache.removeValue(forKey: evicted)
            }
            thumbnailOrder.append(key)
        }
        thumbnailCache[key] = image
    }

    private func clearThumbnailCache() {
        thumbnailCache.removeAll(keepingCapacity: false)
        thumbnailOrder.removeAll(keepingCapacity: false)
    }

    private func removeOrphanedBlobIfPresent(relativePath: String) {
        guard MyPhoneAiPromptPolicy.isSafeAttachmentRelativePath(relativePath) else { return }
        let fileURL = mediaDirectoryURL.appendingPathComponent(relativePath, isDirectory: false)
        if FileManager.default.fileExists(atPath: fileURL.path) {
            try? FileManager.default.removeItem(at: fileURL)
        }
    }

    private func resetInMemoryForErasure() {
        ephemeralEpoch &+= 1
        cancelGeneration()
        messages = []
        practiceLanguageOverride = nil
        statusNotice = nil
        clearThumbnailCache()
    }

    private func loadFromDisk() {
        let url = threadFileURL
        guard FileManager.default.fileExists(atPath: url.path),
            let key = keyProvider.loadKey(),
            let combined = try? Data(contentsOf: url),
            let sealedBox = try? AES.GCM.SealedBox(combined: combined),
            let plaintext = try? AES.GCM.open(sealedBox, using: key),
            let record = MyPhoneAiCodec.decode(plaintext)
        else {
            return
        }
        messages = record.messages
        practiceLanguageOverride = record.practiceLanguageOverride
    }

    private func persistToDisk() {
        let record = MyPhoneAiThreadRecord(
            version: MyPhoneAiPromptPolicy.schemaVersion,
            messages: messages,
            practiceLanguageOverride: practiceLanguageOverride
        )
        guard let encoded = try? MyPhoneAiCodec.encode(record),
            let key = keyProvider.loadOrCreateKey(),
            let sealed = try? AES.GCM.seal(encoded, using: key),
            let combined = sealed.combined
        else {
            return
        }
        do {
            try MyPhoneAiEncryptedStorage.ensureProtectedDirectory(storageDirectoryURL)
            try combined.write(
                to: threadFileURL,
                options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
            )
            MyPhoneAiEncryptedStorage.hardenFileAttributes(threadFileURL)
        } catch {
            Self.logger.warning(
                "Failed persisting local My Phone thread: \(error.localizedDescription, privacy: .public)"
            )
        }
    }

    private static func registerInstance(_ store: MyPhoneAiStore) {
        liveStores.removeAll { $0.store == nil }
        liveStores.append(WeakMyPhoneAiStoreBox(store))
    }

    static func wipeAllLocalData(
        baseDirectory: URL = URL.applicationSupportDirectory,
        keyProvider: any MyPhoneAiKeyProvider = KeychainMyPhoneAiKeyProvider()
    ) {
        liveStores.removeAll { $0.store == nil }
        for box in liveStores where box.store?.baseDirectory == baseDirectory {
            box.store?.resetInMemoryForErasure()
        }
        keyProvider.deleteKey()
        let dir = baseDirectory.appendingPathComponent(directoryName, isDirectory: true)
        MyPhoneAiEncryptedStorage.removeDirectoryIfExists(dir)
        let tempDir = FileManager.default.temporaryDirectory
            .appendingPathComponent(playbackTempDirectoryName, isDirectory: true)
        MyPhoneAiEncryptedStorage.removeDirectoryIfExists(tempDir)
    }
}
