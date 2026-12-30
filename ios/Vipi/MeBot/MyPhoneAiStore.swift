import CryptoKit
import Foundation
import Observation
import os
import Security
import VipiCore

/// Injectable key provider so unit tests exercise real AES-GCM encryption without Keychain state.
protocol MyPhoneAiKeyProvider: Sendable {
    func loadKey() -> SymmetricKey?
    func loadOrCreateKey() -> SymmetricKey?
    func deleteKey()
}

/// Hardware-backed Keychain symmetric key provider scoped exclusively to this device.
struct KeychainMyPhoneAiKeyProvider: MyPhoneAiKeyProvider {
    static let service = "co.fallsoft.vipi"
    static let account = "co.fallsoft.vipi.my_phone_ai"

    func loadKey() -> SymmetricKey? {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: Self.account,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
            let data = item as? Data,
            data.count == 32
        else {
            return nil
        }
        return SymmetricKey(data: data)
    }

    func loadOrCreateKey() -> SymmetricKey? {
        if let existing = loadKey() { return existing }
        let key = SymmetricKey(size: .bits256)
        let keyData = key.withUnsafeBytes { Data($0) }
        let attributes: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: Self.account,
            kSecAttrAccessible as String: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
            kSecValueData as String: keyData,
        ]
        let status = SecItemAdd(attributes as CFDictionary, nil)
        if status == errSecSuccess { return key }
        if status == errSecDuplicateItem { return loadKey() }
        return nil
    }

    func deleteKey() {
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: Self.service,
            kSecAttrAccount as String: Self.account,
        ]
        SecItemDelete(query as CFDictionary)
    }
}

@MainActor
private final class WeakMyPhoneAiStoreBox {
    weak var store: MyPhoneAiStore?
    init(_ store: MyPhoneAiStore) { self.store = store }
}

/// Local encrypted, zero-network store for the `"My Phone"` on-device AI chat contact.
///
/// Persists messages encrypted with CryptoKit `AES.GCM` under
/// `Application Support/MyPhoneLocalAI/thread.enc` (excluded from iCloud backup and strictly
/// isolated from `MessageVault` / Signal envelopes), and wipes completely on account deletion.
@MainActor
@Observable
final class MyPhoneAiStore {
    static let directoryName = "MyPhoneLocalAI"
    static let threadFileName = "thread.enc"
    private static var liveStores: [WeakMyPhoneAiStoreBox] = []

    private let baseDirectory: URL
    private let keyProvider: any MyPhoneAiKeyProvider
    private let engine: MyPhoneAiEngine
    private let clockMs: () -> Int64
    @ObservationIgnored private var generationTask: Task<Void, Never>?

    private(set) var availability: MyPhoneAiAvailability = .unavailable
    private(set) var hasCheckedAvailability = false
    private(set) var messages: [MyPhoneAiMessage] = []
    private(set) var isGenerating = false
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

    init(
        baseDirectory: URL = URL.applicationSupportDirectory,
        keyProvider: any MyPhoneAiKeyProvider = KeychainMyPhoneAiKeyProvider(),
        engine: MyPhoneAiEngine = MyPhoneAiEngine(),
        clockMs: @escaping () -> Int64 = { Int64(Date().timeIntervalSince1970 * 1_000) }
    ) {
        self.baseDirectory = baseDirectory
        self.keyProvider = keyProvider
        self.engine = engine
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
        isGenerating = true
        streamingText = ""
        let targetLang = effectiveTargetLanguage(defaultTargetLanguage: defaultTargetLanguage)
        let systemInstructions = MyPhoneAiPromptPolicy.buildSystemInstructions(
            knownLanguage: knownLanguage,
            targetLanguage: targetLang,
            immersionEnabled: immersionEnabled
        )
        generationTask = Task { @MainActor [weak self] in
            guard let self else { return }
            let result = await self.engine.reply(
                systemInstructions: systemInstructions,
                priorTurns: priorTurns,
                userText: text,
                onPartial: { [weak self] partial in
                    await MainActor.run {
                        guard let self, self.isGenerating else { return }
                        self.streamingText = partial
                    }
                }
            )
            self.finishGeneration(with: result)
        }
        return true
    }

    private func finishGeneration(with result: MyPhoneAiReplyResult) {
        isGenerating = false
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

    func cancelGeneration() {
        generationTask?.cancel()
        generationTask = nil
        isGenerating = false
        streamingText = ""
    }

    func clearHistory() {
        cancelGeneration()
        messages = []
        statusNotice = nil
        persistToDisk()
    }

    func waitForGenerationForTests() async {
        await generationTask?.value
    }

    private func capMessages(_ list: [MyPhoneAiMessage]) -> [MyPhoneAiMessage] {
        list.count > MyPhoneAiPromptPolicy.maxPersistedMessages
            ? Array(list.suffix(MyPhoneAiPromptPolicy.maxPersistedMessages))
            : list
    }

    private func resetInMemoryForErasure() {
        cancelGeneration()
        messages = []
        practiceLanguageOverride = nil
        statusNotice = nil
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
            var dir = storageDirectoryURL
            try FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            var values = URLResourceValues()
            values.isExcludedFromBackup = true
            try? dir.setResourceValues(values)
            try combined.write(to: threadFileURL, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
        } catch {
            Logger(subsystem: "co.fallsoft.vipi", category: "MyPhoneAiStore")
                .warning("Failed persisting local My Phone thread: \(error.localizedDescription, privacy: .public)")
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
        if FileManager.default.fileExists(atPath: dir.path) {
            try? FileManager.default.removeItem(at: dir)
        }
    }
}
