import CryptoKit
import Darwin
import Foundation
import NaturalLanguage
@preconcurrency import Translation
import VipiCore

enum MessageTranslationCache {
    struct Record: Codable {
        let policy: String
        let messageID: String
        let source: String
        let target: String
        let value: FullMessageTranslation
    }
    /// A completed message owns immutable selected spans independently of the
    /// disposable rendering cache and reading policy. Cache loss is not a lesson.
    struct MessagePlan: Codable {
        struct Span: Codable {
            let start: Int
            let length: Int
            let key: String
        }
        let originalSHA256: String
        let input: String
        let spans: [Span]
        func validate(original: String, target: String) throws {
            var end = 0
            let nonLatinInput = RomanizedScriptShield.tier(for: input) != nil
            for span in spans {
                guard span.start >= end, span.length > 0, span.start <= original.utf16.count,
                    span.length <= original.utf16.count - span.start,
                    let range = Range(NSRange(location: span.start, length: span.length), in: original)
                else { throw MessageVault.Failure.invalidRecord }
                let slice = String(original[range])
                let exactMatch = IncrementalWords.normalized(slice, language: input) == span.key
                let romanizedNativeMatch =
                    nonLatinInput
                    && slice.unicodeScalars.allSatisfy { $0.isASCII }
                    && !span.key.isEmpty
                    && span.key.unicodeScalars.contains(where: { !$0.isASCII && CharacterSet.letters.contains($0) })
                guard exactMatch || romanizedNativeMatch else { throw MessageVault.Failure.invalidRecord }
                end = span.start + span.length
            }
            guard input != target || spans.isEmpty else { throw MessageVault.Failure.invalidRecord }
        }
    }
    static func planKey(
        vault: MessageVault?, messageID: String, source: String, target: String, inputLanguage: String?,
        originalHash: String
    ) -> String {
        let prefix = vault?.opaqueID(scope: "word-plan-message-v1", value: messageID) ?? messageID
        let value = [source, target, inputLanguage ?? "auto", originalHash].joined(separator: "\u{0}")
        return prefix + "/" + (vault?.opaqueID(scope: "word-plan-v1", value: value) ?? value)
    }

    /// Preserve the existing translation-cache namespace independently of reading
    /// revisions. This exact historical suffix is compatibility, not reader policy.
    static let translationCacheCompatibilitySuffix =
        "live-full-text-2-byte-contract:pinyin-pro-3.29.5-marked-native-2:ec2f31077ea4aa2f531e0711366bb3d07af495c8ab53f144f32a5b231ed3f35c:cf-hangul-orthographic-guard-1:cf-japanese-guard-sokuon-1:cf-arabic-latin"
    static func policy(full: Bool, controlled: Bool = false) -> String {
        (controlled ? "controlled-sdk-" : "native-") + (full ? "full-message-original-hold-2:" : "incremental-word-1:")
            + translationCacheCompatibilitySuffix
    }
    static func key(
        policy: String, messageID: String, source: String, target: String, inputLanguage: String?, text: String
    ) -> String {
        let parts = [
            policy, messageID, source, target, inputLanguage ?? "auto",
            text
        ]
        var bytes = Data()
        for part in parts {
            var count = UInt64(part.utf8.count).bigEndian
            withUnsafeBytes(of: &count) { bytes.append(contentsOf: $0) }
            bytes.append(contentsOf: part.utf8)
        }
        let message = SHA256.hash(data: Data(messageID.utf8)).map { String(format: "%02x", $0) }.joined()
        return message + "/" + SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined()
    }
}

struct NotificationLanguage: Codable, Equatable, Sendable {
    let source: String, target: String, full: Bool

    static func current(vault: MessageVault, peer: UUID) throws -> Self? {
        guard let bytes = try vault.get("local", "notification-language"),
            let configured = try? JSONDecoder().decode(Self.self, from: bytes)
        else { return nil }
        let override = try ConversationLanguageStore(vault: vault).target(.direct(peer))
        let target = override == configured.source ? configured.target : (override ?? configured.target)
        guard target != configured.source else { return nil }
        return Self(source: configured.source, target: target, full: configured.full)
    }
}

/// The extension never advances chat's vocabulary ledger. It can render existing words and
/// try one installed-model prediction. Chat remains the authority for the stored lesson.
struct NotificationImmersion: Sendable {
    let language: NotificationLanguage
    let original: String
    let input: String
    let request: String?
    let replacements: [Replacement]
    let cached: String?
    struct Replacement: Sendable {
        let range: NSRange
        let known: String?
    }

    private static func display(_ word: IntroducedWord) -> String? {
        let face = word.reading ?? word.translation
        return !face.isEmpty && face.utf8.count <= 2048 ? face : nil
    }

    /// Headroom thresholds guarding the 24 MB Notification Service Extension Jetsam ceiling
    /// before instantiating `NLLanguageRecognizer` or `TranslationSession`.
    static let minimumRecognizerHeadroomBytes = 8 * 1024 * 1024
    static let minimumTranslationHeadroomBytes = 10 * 1024 * 1024

    static func currentAvailableMemoryBytes() -> Int {
        #if os(iOS) || os(tvOS) || os(watchOS) || os(visionOS)
        return Int(os_proc_available_memory())
        #else
        return Int.max
        #endif
    }

    static func hasSufficientHeadroom(
        requiredBytes: Int,
        availableMemoryBytes: () -> Int = currentAvailableMemoryBytes
    ) -> Bool {
        let available = availableMemoryBytes()
        // `os_proc_available_memory()` returns 0 on environments without a Jetsam budget (e.g. simulator).
        return available == 0 || available >= requiredBytes
    }

    // Caller already proved account, unread message, peer and preview consent in this transaction.
    static func plan(
        vault: MessageVault, peer: UUID, id: UUID, original: String,
        availableMemoryBytes: () -> Int = currentAvailableMemoryBytes
    ) throws -> Self? {
        guard original.utf8.count <= 512, let language = try NotificationLanguage.current(vault: vault, peer: peer)
        else { return nil }
        let policy = MessageTranslationCache.policy(full: language.full)
        let key = MessageTranslationCache.key(
            policy: policy, messageID: id.uuidString, source: language.source,
            target: language.target, inputLanguage: nil, text: original)
        var plan: MessageTranslationCache.MessagePlan?
        if !language.full {
            let hash = SHA256.hash(data: Data(original.utf8)).map { String(format: "%02x", $0) }.joined()
            let markerKey = MessageTranslationCache.planKey(
                vault: vault, messageID: id.uuidString, source: language.source,
                target: language.target, inputLanguage: nil, originalHash: hash)
            if let data = try vault.get("message-word-plan", markerKey) {
                let marker = try JSONDecoder().decode(MessageTranslationCache.MessagePlan.self, from: data)
                guard marker.originalSHA256 == hash else { throw MessageVault.Failure.invalidRecord }
                try marker.validate(original: original, target: language.target)
                plan = marker
            }
        }
        if language.full || plan != nil, let data = try vault.get("full-message-translation", key),
            data.count <= 65_536,
            let row = try? JSONDecoder().decode(MessageTranslationCache.Record.self, from: data),
            row.policy == policy, row.messageID == id.uuidString, row.source == language.source,
            row.target == language.target,
            row.value.original.utf8.elementsEqual(original.utf8), row.value.practiceLanguage == language.target,
            row.value.meaningLanguage == language.source
        {
            return .init(
                language: language, original: original, input: language.source, request: nil,
                replacements: [], cached: row.value.practiceReading ?? row.value.practiceText)
        }
        if let plan {
            let replacements = try plan.spans.map { span -> Replacement in
                guard
                    let word = try IntroducedWords.storedWord(
                        vault: vault, source: plan.input, target: language.target, key: span.key),
                    let face = display(word)
                else { throw MessageVault.Failure.invalidRecord }
                return .init(
                    range: NSRange(location: span.start, length: span.length), known: face)
            }
            return .init(
                language: language, original: original, input: plan.input, request: nil, replacements: replacements,
                cached: nil)
        }
        // Never misroute Romanized (-Latn) messages as Indonesian/English inside the 24 MB
        // notification extension; abstain cleanly so the exact authored original is displayed.
        if RomanizedScriptShield.assess(original, source: language.source, target: language.target) != nil {
            return nil
        }
        let tokens = IncrementalWords.tokens(original, language: language.source)
        let allowRecognizer = hasSufficientHeadroom(
            requiredBytes: minimumRecognizerHeadroomBytes,
            availableMemoryBytes: availableMemoryBytes
        )
        let detected =
            (allowRecognizer && (language.full || tokens.count >= 3))
            ? NLLanguageRecognizer.dominantLanguage(for: original)?.rawValue : nil
        let input = detected.map { Locale(identifier: $0).language.languageCode?.identifier ?? $0 } ?? language.source
        guard input != language.target else { return nil }
        let allowTranslation = hasSufficientHeadroom(
            requiredBytes: minimumTranslationHeadroomBytes,
            availableMemoryBytes: availableMemoryBytes
        )
        if language.full {
            return .init(
                language: language, original: original, input: input,
                request: allowTranslation ? original : nil, replacements: [], cached: nil)
        }
        let words = input == language.source ? tokens : IncrementalWords.tokens(original, language: input)
        guard words.count <= 48 else { return nil }
        var known: [String: String] = [:]
        for key in Set(words.map(\.key)) {
            if let word = try IntroducedWords.storedWord(vault: vault, source: input, target: language.target, key: key)
            {
                known[key] = display(word)
            }
        }
        let next =
            allowTranslation
            ? IncrementalWords.candidates(words.filter { known[$0.key] == nil }, messageID: id.uuidString).first
            : nil
        let replacements = words.compactMap { word -> Replacement? in
            guard known[word.key] != nil || word.key == next?.key else { return nil }
            return .init(range: word.range, known: known[word.key])
        }
        return .init(
            language: language, original: original, input: input, request: next?.text, replacements: replacements,
            cached: nil)
    }

    func face(prediction: String?) -> String {
        if let cached { return cached }
        let translated = prediction?.trimmingCharacters(in: .whitespacesAndNewlines)
        let value = translated.flatMap { !$0.isEmpty && $0.utf8.count <= 2048 ? $0 : nil }
        if language.full { return value ?? original }
        let result = NSMutableString(string: original)
        for item in replacements.reversed() {
            if let display = item.known ?? value { result.replaceCharacters(in: item.range, with: display) }
        }
        return result as String
    }

    func installedPrediction(
        availableMemoryBytes: () -> Int = currentAvailableMemoryBytes
    ) async -> String? {
        guard #available(iOS 26, *), let request,
            Self.hasSufficientHeadroom(
                requiredBytes: Self.minimumTranslationHeadroomBytes,
                availableMemoryBytes: availableMemoryBytes
            )
        else { return nil }
        let source = Locale.Language(identifier: input == "no" ? "nb" : input)
        let target = Locale.Language(identifier: language.target == "no" ? "nb" : language.target)
        guard await LanguageAvailability().status(from: source, to: target) == .installed, !Task.isCancelled else {
            return nil
        }
        let session = TranslationSession(installedSource: source, target: target)
        guard !session.canRequestDownloads else { return nil }
        return await withTaskCancellationHandler {
            try? await session.translate(request).targetText
        } onCancel: {
            session.cancel()
        }
    }

    // Finish on the deadline even when a native translation callback arrives late.
    static func boundedPrediction(
        timeout: Duration = .milliseconds(1200),
        operation: @escaping @Sendable () async -> String?
    ) async -> String? {
        let (stream, sink) = AsyncStream<String?>.makeStream(bufferingPolicy: .bufferingOldest(1))
        let worker = Task {
            sink.yield(await operation())
            sink.finish()
        }
        let expiry = Task {
            try? await Task.sleep(for: timeout)
            sink.finish()
        }
        defer {
            worker.cancel()
            expiry.cancel()
            sink.finish()
        }
        for await value in stream { return value }
        return nil
    }
}
