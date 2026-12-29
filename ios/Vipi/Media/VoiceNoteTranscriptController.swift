import Foundation
import SwiftUI
import VipiCore

/// Ownership: Capability-gated, fail-closed controller managing encrypted voice note captions,
/// optional spoken-language switching, and strictly offline translation / Hold-to-Reveal for one
/// voice note attachment row.
/// Threading: `@MainActor ObservableObject`; delegates offline STT to `VoiceTranscriptCoordinator`
/// and offline translation/reading resolution to `ConversationImmersion`.
/// Security: Fails closed when peer trust (`MessageRequests.isTrusted`) is false or the user's
/// captions setting is off, never triggers network downloads, and cancels tasks on teardown.
@MainActor final class VoiceNoteTranscriptController: ObservableObject {
    enum UIState: Equatable {
        case unavailable
        case idle
        case transcribing
        case ready(VoiceTranscriptMetadata)
        case failed(String)
    }

    enum TranslationState: Equatable {
        case idle
        case translating
        case ready(text: String, destinationLanguage: String, reading: String?)
        case packNotInstalled
        case unavailable
    }

    let attachmentID: String
    let durationMs: Int64

    @Published private(set) var activeLanguageCode: String
    @Published private(set) var alternateLanguageCode: String?
    @Published private(set) var capability: VoiceTranscriptCapability = .unavailable(reason: .osUnsupported)
    @Published private(set) var uiState: UIState = .unavailable
    @Published private(set) var expanded = false
    @Published private(set) var translationState: TranslationState = .idle
    @Published private(set) var showingTranslation = false
    @Published var isAccessibleRevealActive = false
    @Published private(set) var transcriptReading: String?

    private(set) var isTrusted: Bool
    private(set) var isEnabled: Bool
    private(set) var knownLanguage: String
    private(set) var targetLanguage: String

    private let vault: MessageVault?
    private weak var immersion: ConversationImmersion?
    private let engine: any VoiceNoteTranscriptEngine
    private let coordinator: VoiceTranscriptCoordinator
    private let canRunTranscription: () -> Bool
    private var activeTask: Task<Void, Never>?
    private var activeTaskToken: UUID?
    private var translationTask: Task<Void, Never>?
    private var translationTaskToken: UUID?

    init(
        attachmentID: String,
        languageCode: String,
        knownLanguage: String? = nil,
        durationMs: Int64,
        isTrusted: Bool = true,
        isEnabled: Bool = true,
        vault: MessageVault?,
        immersion: ConversationImmersion? = nil,
        engine: any VoiceNoteTranscriptEngine = AppleOfflineVoiceTranscriber(),
        coordinator: VoiceTranscriptCoordinator = .shared,
        canRunTranscription: @escaping () -> Bool = { AudioSessionCoordinator.canStartNonCallAudio() }
    ) {
        self.attachmentID = attachmentID
        let canonicalTarget = VoiceTranscriptCatalog.canonicalBaseCode(languageCode)
        let canonicalKnown = VoiceTranscriptCatalog.canonicalBaseCode(knownLanguage ?? languageCode)
        self.targetLanguage = canonicalTarget
        self.knownLanguage = canonicalKnown
        self.activeLanguageCode = canonicalTarget
        self.durationMs = durationMs
        self.isTrusted = isTrusted
        self.isEnabled = isEnabled
        self.vault = vault
        self.immersion = immersion
        self.engine = engine
        self.coordinator = coordinator
        self.canRunTranscription = canRunTranscription
    }

    var languageCode: String { activeLanguageCode }

    var canOfferCaptions: Bool {
        guard isTrusted, isEnabled else { return false }
        if case .ready = uiState { return true }
        return capability.isAvailable
    }

    var translationDestinationLanguage: String {
        if activeLanguageCode == knownLanguage {
            return targetLanguage
        }
        return knownLanguage
    }

    var canAttemptTranslation: Bool {
        let destination = translationDestinationLanguage
        return !destination.isEmpty && destination != activeLanguageCode && immersion != nil
    }

    var translatedText: String? {
        if case .ready(let text, _, _) = translationState { return text }
        return nil
    }

    var translatedReading: String? {
        if case .ready(_, _, let reading) = translationState { return reading }
        return nil
    }

    var hasDistinctTranslation: Bool {
        guard case .ready(let meta) = uiState, let translated = translatedText else { return false }
        return translated.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
            meta.fullText.precomposedStringWithCanonicalMapping
        ) != .orderedSame
    }

    func updateConfiguration(
        isTrusted: Bool,
        isEnabled: Bool,
        knownLanguage: String,
        targetLanguage: String
    ) async {
        let nextKnown = VoiceTranscriptCatalog.canonicalBaseCode(knownLanguage)
        let nextTarget = VoiceTranscriptCatalog.canonicalBaseCode(targetLanguage)
        let languageChanged = nextKnown != self.knownLanguage || nextTarget != self.targetLanguage
        let gateChanged = isTrusted != self.isTrusted || isEnabled != self.isEnabled

        self.isTrusted = isTrusted
        self.isEnabled = isEnabled
        self.knownLanguage = nextKnown
        self.targetLanguage = nextTarget

        guard isTrusted else {
            failClosed(reason: .untrustedPeer)
            return
        }
        guard isEnabled else {
            failClosed(reason: .featureDisabled)
            return
        }

        if languageChanged {
            cancel()
            activeLanguageCode = nextTarget
            alternateLanguageCode = nil
            translationState = .idle
            showingTranslation = false
            isAccessibleRevealActive = false
            transcriptReading = nil
            expanded = false
        }

        if gateChanged || languageChanged || uiState == .unavailable {
            await evaluateCapability()
        }
    }

    func evaluateCapability() async {
        guard isTrusted else {
            failClosed(reason: .untrustedPeer)
            return
        }
        guard isEnabled else {
            failClosed(reason: .featureDisabled)
            return
        }

        var resolvedLanguage = activeLanguageCode
        var probed = await engine.capability(for: resolvedLanguage)
        guard !Task.isCancelled, isTrusted, isEnabled else { return }

        let candidateAlternate = resolvedLanguage == targetLanguage ? knownLanguage : targetLanguage
        if !candidateAlternate.isEmpty && candidateAlternate != resolvedLanguage {
            let altCap = await engine.capability(for: candidateAlternate)
            guard !Task.isCancelled, isTrusted, isEnabled else { return }
            if !probed.isAvailable && altCap.isAvailable {
                resolvedLanguage = candidateAlternate
                probed = altCap
                alternateLanguageCode = nil
            } else {
                alternateLanguageCode = altCap.isAvailable ? candidateAlternate : nil
            }
        } else {
            alternateLanguageCode = nil
        }

        if resolvedLanguage != activeLanguageCode {
            activeLanguageCode = resolvedLanguage
        }
        capability = probed
        guard activeTask == nil else { return }
        if probed.isAvailable,
            let vault,
            let cached = VoiceTranscriptCache.load(
                attachmentID: attachmentID,
                vault: vault,
                languageCode: activeLanguageCode
            )
        {
            uiState = .ready(cached)
            if expanded {
                scheduleTranslationAndReading(for: cached)
            }
            return
        }

        if case .ready = uiState, probed.isAvailable { return }
        uiState = probed.isAvailable ? .idle : .unavailable
        if !probed.isAvailable {
            expanded = false
        }
    }

    func toggleExpanded(loadAudio: @escaping @MainActor () async throws -> URL) {
        guard canOfferCaptions else {
            expanded = false
            return
        }
        if expanded {
            expanded = false
            isAccessibleRevealActive = false
            return
        }
        expanded = true
        switch uiState {
        case .ready(let meta):
            if translationState == .idle {
                scheduleTranslationAndReading(for: meta)
            }
        case .transcribing:
            return
        case .idle, .failed:
            startTranscription(loadAudio: loadAudio)
        case .unavailable:
            expanded = false
        }
    }

    func retry(loadAudio: @escaping @MainActor () async throws -> URL) {
        guard canOfferCaptions else { return }
        expanded = true
        startTranscription(loadAudio: loadAudio)
    }

    func switchSpokenLanguage(loadAudio: @escaping @MainActor () async throws -> URL) {
        guard canOfferCaptions,
            let alternate = alternateLanguageCode,
            !alternate.isEmpty,
            alternate != activeLanguageCode
        else { return }
        let previous = activeLanguageCode
        cancel()
        activeLanguageCode = alternate
        alternateLanguageCode = previous
        showingTranslation = false
        isAccessibleRevealActive = false
        translationState = .idle
        transcriptReading = nil
        expanded = true

        if let vault,
            let cached = VoiceTranscriptCache.load(
                attachmentID: attachmentID,
                vault: vault,
                languageCode: activeLanguageCode
            )
        {
            uiState = .ready(cached)
            scheduleTranslationAndReading(for: cached)
        } else {
            startTranscription(loadAudio: loadAudio)
        }
    }

    func toggleTranslation() {
        guard isTrusted, isEnabled, case .ready(let meta) = uiState else { return }
        isAccessibleRevealActive = false
        if showingTranslation {
            showingTranslation = false
            return
        }
        showingTranslation = true
        if translationState == .idle {
            scheduleTranslationAndReading(for: meta)
        }
    }

    /// Resolves strictly offline translation (only when the language pack is `.installed`) and
    /// optional phonetic reading for the currently ready transcript.
    func translateIfNeeded() async {
        let ownsToken: Bool
        let expectedToken: UUID
        if let active = translationTaskToken {
            expectedToken = active
            ownsToken = false
        } else {
            expectedToken = UUID()
            translationTaskToken = expectedToken
            ownsToken = true
        }
        defer {
            if ownsToken, translationTaskToken == expectedToken {
                translationTaskToken = nil
            }
        }
        await performTranslateIfNeeded(expectedToken: expectedToken)
    }

    private func isTranslationAttemptCurrent(_ expectedToken: UUID) -> Bool {
        !Task.isCancelled && isTrusted && isEnabled && translationTaskToken == expectedToken
    }

    private func performTranslateIfNeeded(expectedToken: UUID) async {
        guard isTranslationAttemptCurrent(expectedToken) else { return }
        guard case .ready(let meta) = uiState else {
            translationState = .unavailable
            return
        }
        await resolveReadingIfNeeded(for: meta, expectedToken: expectedToken)
        guard isTranslationAttemptCurrent(expectedToken) else { return }

        let destination = translationDestinationLanguage
        let pair = TranslationPair(source: meta.languageCode, target: destination)
        guard pair.valid, let immersion, !immersion.closed else {
            translationState = .unavailable
            return
        }
        if case .ready(_, let existingDest, _) = translationState, existingDest == destination {
            return
        }

        let status = await immersion.modelStatus(pair)
        guard isTranslationAttemptCurrent(expectedToken) else { return }
        guard status == .installed else {
            translationState = status == .downloadable ? .packNotInstalled : .unavailable
            return
        }

        translationState = .translating
        let activeEpoch = immersion.epoch
        do {
            let translated = try await immersion.enqueue(
                meta.fullText,
                pair: pair,
                epoch: activeEpoch,
                timeout: .seconds(8),
                priority: true
            )
            guard isTranslationAttemptCurrent(expectedToken) else { return }
            let trimmed = translated.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !trimmed.isEmpty, trimmed.utf8.count <= FullMessageBudget.recordBytes else {
                translationState = .unavailable
                return
            }
            let destReading = await resolveReadingText(trimmed, language: destination)
            guard isTranslationAttemptCurrent(expectedToken) else { return }
            translationState = .ready(text: trimmed, destinationLanguage: destination, reading: destReading)
        } catch is CancellationError {
            guard translationTaskToken == expectedToken else { return }
            if translationState == .translating {
                translationState = .idle
            }
        } catch {
            guard isTranslationAttemptCurrent(expectedToken) else { return }
            translationState = .unavailable
        }
    }

    func cancel() {
        activeTaskToken = nil
        activeTask?.cancel()
        activeTask = nil
        translationTaskToken = nil
        translationTask?.cancel()
        translationTask = nil
        if uiState == .transcribing {
            uiState = capability.isAvailable && isTrusted && isEnabled ? .idle : .unavailable
        }
        if translationState == .translating {
            translationState = .idle
        }
    }

    private func failClosed(reason: VoiceTranscriptUnavailableReason) {
        cancel()
        expanded = false
        showingTranslation = false
        isAccessibleRevealActive = false
        translationState = .idle
        transcriptReading = nil
        alternateLanguageCode = nil
        capability = .unavailable(reason: reason)
        uiState = .unavailable
    }

    private func startTranscription(loadAudio: @escaping @MainActor () async throws -> URL) {
        guard isTrusted, isEnabled, activeTask == nil else { return }
        guard canRunTranscription() else {
            expanded = false
            uiState = capability.isAvailable ? .idle : .unavailable
            return
        }
        uiState = .transcribing
        translationState = .idle
        showingTranslation = false
        isAccessibleRevealActive = false
        transcriptReading = nil

        let id = attachmentID
        let lang = activeLanguageCode
        let dur = durationMs
        let trusted = isTrusted
        let vaultRef = vault
        let engineRef = engine
        let coord = coordinator
        let taskToken = UUID()
        activeTaskToken = taskToken

        activeTask = Task { @MainActor [weak self] in
            defer {
                if self?.activeTaskToken == taskToken {
                    self?.activeTaskToken = nil
                    self?.activeTask = nil
                }
            }
            do {
                let result = try await coord.transcribeIfNeeded(
                    attachmentID: id,
                    languageCode: lang,
                    durationMs: dur,
                    isTrusted: trusted,
                    vault: vaultRef,
                    engine: engineRef,
                    loadAudio: loadAudio
                )
                guard !Task.isCancelled,
                    let self,
                    self.activeTaskToken == taskToken,
                    self.isTrusted,
                    self.isEnabled,
                    self.canRunTranscription()
                else {
                    if let self, self.activeTaskToken == taskToken, !self.canRunTranscription() {
                        self.expanded = false
                        self.uiState =
                            self.capability.isAvailable && self.isTrusted && self.isEnabled ? .idle : .unavailable
                    }
                    return
                }
                self.uiState = .ready(result)
                self.scheduleTranslationAndReading(for: result)
            } catch is CancellationError {
                guard let self, self.activeTaskToken == taskToken else { return }
                if self.isTrusted && self.isEnabled {
                    self.uiState = self.capability.isAvailable ? .idle : .unavailable
                } else {
                    self.uiState = .unavailable
                }
            } catch {
                guard let self, self.activeTaskToken == taskToken else { return }
                self.uiState = .failed(error.localizedDescription)
            }
        }
    }

    private func scheduleTranslationAndReading(for metadata: VoiceTranscriptMetadata) {
        translationTaskToken = nil
        translationTask?.cancel()
        let expectedID = attachmentID
        let expectedLang = metadata.languageCode
        let token = UUID()
        translationTaskToken = token
        translationTask = Task { @MainActor [weak self] in
            defer {
                if self?.translationTaskToken == token {
                    self?.translationTaskToken = nil
                    self?.translationTask = nil
                }
            }
            guard let self,
                self.translationTaskToken == token,
                self.attachmentID == expectedID,
                self.activeLanguageCode == expectedLang
            else { return }
            await self.performTranslateIfNeeded(expectedToken: token)
        }
    }

    private func resolveReadingIfNeeded(for metadata: VoiceTranscriptMetadata, expectedToken: UUID) async {
        let reading = await resolveReadingText(metadata.fullText, language: metadata.languageCode)
        guard isTranslationAttemptCurrent(expectedToken) else { return }
        transcriptReading = reading
    }

    private func resolveReadingText(_ text: String, language: String) async -> String? {
        guard let immersion, FullReadingRequirement.needsReading(text) else { return nil }
        let resolution = await immersion.readings.resolveDetailed(text: text, language: language)
        let state = FullSentenceReadings.state(
            text: text,
            language: language,
            reading: resolution.value,
            failure: resolution.failure
        )
        guard state.status == .available, let value = resolution.value?.text, !value.isEmpty else {
            return nil
        }
        return value
    }
}
