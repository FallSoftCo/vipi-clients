import AVFoundation
import CryptoKit
import Foundation
import VipiCore

/// Ownership: On-device speech synthesis coordinator managing a prepared language pair,
/// disk/memory PCM caches, and word-timing mark alignment for a single conversation.
/// Threading: `@MainActor` API; offloads PCM joining, file inspection, and RMS word-timing
/// interpolation onto detached tasks with bounded memory (8 MiB) and disk (64 MiB) caches.
/// Security: Scopes cached audio inside an erasable generation directory (`MessageSpeechCache`)
/// so account deletion permanently isolates prior audio files from future sessions.
/// SDK seam retains the production native synthesizer/file pipeline. Tests can
/// forward through a pair in their own directory without altering user audio.
@MainActor protocol PreparedSpeechPair: AnyObject {
    var needsBetterVoice: Bool { get }
    func supports(language: String) -> Bool
    func prepare(warmups: [String: String]) async throws
    func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech
    func stop()
    func isCached(_ spans: [(text: String, language: String)]) -> Bool
    func prewarm(_ spans: [(text: String, language: String)]) async
}

extension PreparedSpeechPair {
    var needsBetterVoice: Bool { false }
    func supports(language: String) -> Bool { true }
    func isCached(_ spans: [(text: String, language: String)]) -> Bool { false }
    func prewarm(_ spans: [(text: String, language: String)]) async {}
}

@MainActor final class LocalSpeechPair: PreparedSpeechPair {
    private final class WeakPairRef {
        weak var value: LocalSpeechPair?
        init(_ value: LocalSpeechPair) { self.value = value }
    }
    private static var activeInstances: [ObjectIdentifier: WeakPairRef] = [:]
    private static func registerActive(_ instance: LocalSpeechPair) {
        if activeInstances.count > 16 {
            activeInstances = activeInstances.filter { $0.value.value != nil }
        }
        activeInstances[ObjectIdentifier(instance)] = WeakPairRef(instance)
    }
    static func evictActiveMemoryCaches() {
        var live: [ObjectIdentifier: WeakPairRef] = [:]
        for (id, ref) in activeInstances {
            guard let instance = ref.value else { continue }
            live[id] = ref
            instance.clearMemoryCache()
        }
        activeInstances = live
    }

    private let root: URL
    private let languages: [String]
    private var voices: [String: LocalVoice] = [:]
    var needsBetterVoice: Bool { voices.values.contains { $0.needsBetterVoice } }
    private var prepared = false
    private var busy = false
    private var memoryCache: [String: RenderedSpeech] = [:]
    private var memoryOrder: [String] = []
    private var memoryBytes = 0
    private static let maxMemoryBytes = 8 * 1024 * 1024
    #if DEBUG
    /// Simulate incomplete OS marker coverage without altering synthesized audio.
    var qualificationRetainNativeMarkers: Int?
    #endif

    init(source: String, target: String, root: URL) throws {
        self.root = root
        let src = LocalLanguageCatalog.canonicalCode(source)
        let dst = LocalLanguageCatalog.canonicalCode(target)
        languages = src == dst ? [src] : [src, dst]
        try MessageSpeechCache.ensureProtectedDirectory(at: root)
        Self.registerActive(self)
    }

    func supports(language: String) -> Bool {
        let code = LocalLanguageCatalog.canonicalCode(language)
        return voices[language] != nil || voices[code] != nil
    }

    private func voice(for language: String) -> LocalVoice? {
        voices[language] ?? voices[LocalLanguageCatalog.canonicalCode(language)]
    }

    private func cacheIdentity(for spans: [(text: String, language: String)]) -> (
        normalized: [(text: String, language: String)], hash: String, output: URL, metadata: URL
    )? {
        let normalized = SpeechChunks.coalesced(spans)
        guard !normalized.isEmpty else { return nil }
        for span in normalized where voice(for: span.language) == nil { return nil }
        let identity =
            "native-phrase-pcm-4\0guided\0"
            + normalized.map {
                $0.language + "\0" + voice(for: $0.language)!.identifier + "\0" + $0.text
            }.joined(separator: "\0")
        let hash = SHA256.hash(data: Data(identity.utf8)).map { String(format: "%02x", $0) }.joined()
        let output = root.appendingPathComponent(hash + ".caf")
        let metadata = output.appendingPathExtension("words.json")
        return (normalized, hash, output, metadata)
    }

    var memoryCacheByteCount: Int { memoryBytes }

    func clearMemoryCache() {
        memoryCache.removeAll()
        memoryOrder.removeAll()
        memoryBytes = 0
    }

    #if DEBUG
    func cacheInMemoryForTesting(key: String, speech: RenderedSpeech) {
        storeInMemory(hash: key, speech: speech)
    }
    #endif

    private func storeInMemory(hash: String, speech: RenderedSpeech) {
        let bytes = speech.pcm?.byteCount ?? 0
        guard bytes > 0, bytes <= Self.maxMemoryBytes else { return }
        if let existing = memoryCache.removeValue(forKey: hash) {
            memoryBytes -= existing.pcm?.byteCount ?? 0
            memoryOrder.removeAll { $0 == hash }
        }
        memoryCache[hash] = speech
        memoryOrder.append(hash)
        memoryBytes += bytes
        while memoryBytes > Self.maxMemoryBytes, let oldest = memoryOrder.first {
            memoryOrder.removeFirst()
            if let removed = memoryCache.removeValue(forKey: oldest) {
                memoryBytes -= removed.pcm?.byteCount ?? 0
            }
        }
    }

    func isCached(_ spans: [(text: String, language: String)]) -> Bool {
        guard prepared, FileManager.default.fileExists(atPath: root.path),
            let key = cacheIdentity(for: spans)
        else { return false }
        if memoryCache[key.hash] != nil { return true }
        return FileManager.default.fileExists(atPath: key.output.path)
            && FileManager.default.fileExists(atPath: key.metadata.path)
    }

    func prewarm(_ spans: [(text: String, language: String)]) async {
        guard prepared, !busy, !isCached(spans) else { return }
        _ = try? await render(spans)
    }

    func prepare(warmups: [String: String]) async throws {
        if prepared { return }
        guard !busy else { throw LocalSpeechError.unavailable }
        busy = true
        defer { busy = false }
        let installed =
            languages.contains(where: { $0.components(separatedBy: "-")[0] != "sw" })
            ? await LocalVoice.installedVoices() : []
        try Task.checkCancellation()
        var selected: [String: LocalVoice] = [:]
        for language in languages { selected[language] = try LocalVoice(language: language, available: installed) }
        voices = selected
        for (language, voice) in voices {
            let text =
                warmups[language]
                ?? warmups.first { LocalLanguageCatalog.canonicalCode($0.key) == language }?.value
            guard let text else { throw LocalSpeechError.unavailable }
            #if DEBUG
            let forceWarmup = voice.qualificationStallTimeout != nil
            #else
            let forceWarmup = false
            #endif
            if !forceWarmup && LocalVoice.isVoiceWarmed(voice.identifier) { continue }
            let file = root.appendingPathComponent("warm-\(UUID()).caf")
            defer { try? FileManager.default.removeItem(at: file) }
            _ = try await voice.render(text, to: file)
            LocalVoice.markVoiceWarmed(voice.identifier)
        }
        prepared = true
    }

    func render(_ spans: [(text: String, language: String)]) async throws -> RenderedSpeech {
        guard prepared else { throw LocalSpeechError.notPrepared }
        guard !busy, !spans.isEmpty, spans.reduce(0, { $0 + $1.text.utf8.count }) <= FullMessageBudget.recordBytes
        else { throw LocalSpeechError.unavailable }
        busy = true
        defer { busy = false }
        for span in spans {
            guard voice(for: span.language) != nil else { throw LocalSpeechError.missingVoice(span.language) }
        }
        guard let key = cacheIdentity(for: spans) else { throw LocalSpeechError.unavailable }
        let normalized = key.normalized, hash = key.hash, output = key.output, metadata = key.metadata
        if !FileManager.default.fileExists(atPath: root.path) {
            clearMemoryCache()
            try MessageSpeechCache.ensureProtectedDirectory(at: root)
        } else if let cached = memoryCache[hash], FileManager.default.fileExists(atPath: output.path) {
            memoryOrder.removeAll { $0 == hash }
            memoryOrder.append(hash)
            return cached
        }
        // Older audio has no native timing metadata. Regenerate instead of
        // guessing word timing or showing a whole-message highlight.
        if FileManager.default.fileExists(atPath: output.path),
            let bytes = try? Data(contentsOf: metadata),
            let rawMarks = try? JSONDecoder().decode([SpeechMark].self, from: bytes)
        {
            let marks = SpeechChunks.alignedNativeMarks(rawMarks, spans: normalized)
            let result = try await Task.detached(priority: .userInitiated) {
                var inspected = try Self.inspect(output, loadPCM: true)
                inspected.marks = marks
                return inspected
            }.value
            storeInMemory(hash: hash, speech: result)
            return result
        }
        try? FileManager.default.removeItem(at: output)
        var parts: [JoinedInput] = [], temporary: [URL] = []
        defer { for part in temporary { try? FileManager.default.removeItem(at: part) } }
        for span in normalized {
            let fallback = root.appendingPathComponent("span-\(UUID()).caf")
            temporary.append(fallback)
            var native = try await voice(for: span.language)!.renderToMemory(span.text, fallbackURL: fallback)
            let nativeBytesPerFrame: Int
            let nativeFrames: Int
            if let pcm = native.pcm {
                nativeBytesPerFrame = 4
                nativeFrames = pcm.samples.count / max(1, Int(pcm.channels))
            } else {
                let nativeFile = try AVAudioFile(forReading: native.file)
                nativeBytesPerFrame = max(1, Int(nativeFile.processingFormat.streamDescription.pointee.mBytesPerFrame))
                nativeFrames = Int(nativeFile.length)
            }
            let validatedMarks = SpeechChunks.alignedNativeMarks(
                native.marks.filter {
                    $0.byteSampleOffset >= 0 && $0.byteSampleOffset / nativeBytesPerFrame < nativeFrames
                }, text: span.text, language: span.language)
            let syntheticFallbackMarks = validatedMarks.filter(\.isSyntheticEstimate)
            native.marks = validatedMarks.filter { !$0.isSyntheticEstimate }
            #if DEBUG
            if let count = qualificationRetainNativeMarkers { native.marks = Array(native.marks.prefix(count)) }
            #endif
            // Word callbacks are optional. Resynthesizing words one at a time
            // changes the speaker’s cadence and loses punctuation context.
            // Derive missing visual timing from this same recording.
            if !SpeechChunks.marksCoverWords(native.marks, text: span.text, language: span.language) {
                let words = SpeechChunks.wordRanges(span.text, language: span.language)
                if words.count == 1, let word = words.first {
                    // This entire rendered file belongs to one practice word.
                    // Its measured start is sufficient even without a callback.
                    native.marks = [
                        .init(
                            start: word.location, length: word.length, byteSampleOffset: 0,
                            source: "measured_single_word_pcm")
                    ]
                } else {
                    let marks = native.marks
                    let pcm = native.pcm
                    let partFile = native.file
                    let guided = try await Task.detached(priority: .userInitiated) {
                        if let pcm {
                            return Self.guidedMarks(pcm: pcm, text: span.text, language: span.language, marks: marks)
                        }
                        return try Self.guidedMarks(
                            file: partFile, text: span.text, language: span.language, marks: marks)
                    }.value
                    native.marks = guided.isEmpty ? syntheticFallbackMarks : guided
                }
            }
            parts.append(
                .init(file: native.pcm == nil ? native.file : nil, timing: native, textLength: span.text.utf16.count))
        }
        let inputs = parts
        let result = try await Task.detached(priority: .userInitiated) { [inputs, output, metadata] in
            let rendered = try Self.join(inputs, to: output)
            try JSONEncoder().encode(rendered.marks).write(
                to: metadata, options: [.atomic, .completeFileProtectionUnlessOpen])
            MessageSpeechCache.protectFile(at: output)
            MessageSpeechCache.protectFile(at: metadata)
            Self.pruneCache(in: output.deletingLastPathComponent(), keeping: output)
            return rendered
        }.value
        storeInMemory(hash: hash, speech: result)
        return result
    }

    func stop() { for voice in voices.values { voice.stop() } }

    struct JoinedInput: Sendable {
        let file: URL?
        let timing: RenderedSpeech
        let textLength: Int
    }
}
