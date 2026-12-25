import CoreGraphics
import Foundation
import Observation
import VipiCore

/// Resolved immersive display and audio state for a single detected photo tag.
struct ResolvedPhotoTag: Equatable, Sendable {
    let tag: PhotoVisionTag
    let targetText: String
    let knownText: String?
    let reading: String?
    let speakLanguage: String
    let canSpeak: Bool

    var hasReading: Bool { reading != nil }

    func displayedText(showingReading: Bool) -> String {
        if showingReading, let reading { return reading }
        return targetText
    }
}

/// Ownership: Per-open-photo immersion coordinator running on-device photo vision,
/// resolving each tag into `(targetLanguage, knownLanguage, reading)` via Vipi's offline
/// translation & reading stack without triggering network calls, and driving speech playback.
/// Threading: `@MainActor @Observable`; dispatches image analysis to `LocalPhotoVision`
/// actor and cancels all in-flight work cleanly when the viewer dismisses.
/// Security: Never transmits photo pixels or tags off-device; reads/writes tags exclusively
/// through encrypted `MessageVault` cache and honors installed-only local translation packs.
@MainActor @Observable final class PhotoVisionOverlayModel {
    private(set) var metadata: PhotoVisionMetadata?
    private(set) var resolvedByID: [String: ResolvedPhotoTag] = [:]
    private(set) var isAnalyzing = false
    private(set) var isQuotaPaused = false
    var activeTagID: String?
    var peekingTagID: String?
    var romanizedTagIDs: Set<String> = []

    /// Dedicated lightweight translation owner mounted inside the full-screen photo viewer
    /// so `.translationTask` executes reliably above `.fullScreenCover` without contending
    /// with the conversation timeline's queue.
    let photoImmersion: ConversationImmersion

    private let parentImmersion: ConversationImmersion
    private let speech: SpeechPlayback
    private let knownLanguage: String
    private let targetLanguage: String
    private let attachmentID: String
    private var analysisTask: Task<Void, Never>?
    private var highlightClearTask: Task<Void, Never>?
    private var lastAttachmentID: String?
    @ObservationIgnored private weak var cachedVault: MessageVault?
    @ObservationIgnored private var quotaUnlockObserverID: UUID?

    var activeQuotaCoordinator: ImmersionQuotaCoordinator? {
        parentImmersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active
    }

    init(
        attachmentID: String,
        immersion: ConversationImmersion,
        speech: SpeechPlayback,
        knownLanguage: String,
        targetLanguage: String
    ) {
        self.attachmentID = attachmentID
        self.parentImmersion = immersion
        self.speech = speech
        self.knownLanguage = LocalLanguageCatalog.canonicalCode(knownLanguage)
        self.targetLanguage = LocalLanguageCatalog.canonicalCode(targetLanguage)
        self.photoImmersion = ConversationImmersion(
            modelStatus: immersion.modelStatus,
            fullTranslationTimeout: .seconds(8),
            nativeTranslation: immersion.nativeTranslation)
        if let quota = immersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active {
            self.quotaUnlockObserverID = quota.addUnlockObserver { [weak self] _ in
                self?.resumeAfterQuotaUnlock()
            }
        }
    }

    var tags: [PhotoVisionTag] { metadata?.tags ?? [] }

    func resolved(for tag: PhotoVisionTag) -> ResolvedPhotoTag {
        if let existing = resolvedByID[tag.id] { return existing }
        let fallbackLang = tag.kind == .object ? "en" : targetLanguage
        let speakable = [knownLanguage, targetLanguage].contains(fallbackLang)
        return ResolvedPhotoTag(
            tag: tag,
            targetText: tag.label,
            knownText: nil,
            reading: nil,
            speakLanguage: fallbackLang,
            canSpeak: speakable)
    }

    func speechMessageID(for tagID: String) -> String {
        "photo-vision:\(attachmentID):\(tagID)"
    }

    func isSpeaking(_ tagID: String) -> Bool {
        speech.activeMessage == speechMessageID(for: tagID)
            && (speech.state == .rendering || speech.state == .playing)
    }

    func start(image: CGImage, vault: MessageVault?) {
        cachedVault = vault
        if isQuotaPaused, let existing = metadata {
            analysisTask?.cancel()
            analysisTask = Task { @MainActor [weak self] in
                await self?.translateTags(existing, vault: vault)
            }
            return
        }
        guard lastAttachmentID != attachmentID || metadata == nil else { return }
        lastAttachmentID = attachmentID
        analysisTask?.cancel()
        isAnalyzing = true
        let id = attachmentID
        analysisTask = Task { @MainActor [weak self] in
            guard let self else { return }
            let result = await LocalPhotoVision.shared.analyze(
                image: image, attachmentID: id, vault: vault)
            guard !Task.isCancelled else { return }
            self.metadata = result
            self.isAnalyzing = false
            await self.translateTags(result, vault: vault)
        }
    }

    private func shouldPauseTagTranslationForQuota() async -> Bool {
        guard let quota = activeQuotaCoordinator, knownLanguage != targetLanguage else { return false }
        let pair = TranslationPair(source: "en", target: targetLanguage)
        let fallbackPair = TranslationPair(source: knownLanguage, target: targetLanguage)
        let checkPair = pair.valid ? pair : fallbackPair
        let status = checkPair.valid ? await photoImmersion.modelStatus(checkPair) : .unsupported
        guard !Task.isCancelled, status == .installed else { return false }
        let decision = quota.preCheckBeforeTranslation(
            event: .photoOcrImmersion,
            itemId: quota.photoOcrItemId(for: attachmentID),
            isExplicitUserIntent: true,
            hostTarget: .photoViewer
        )
        return decision.outcome == .silentPause || decision.outcome == .openPrefetchedCheckout
    }

    private func translateTags(_ result: PhotoVisionMetadata, vault: MessageVault?) async {
        guard !result.tags.isEmpty else { return }
        let photoQuotaId = activeQuotaCoordinator?.photoOcrItemId(for: attachmentID)
        if await shouldPauseTagTranslationForQuota() {
            isQuotaPaused = true
            return
        }
        var committedQuota = false
        defer {
            if !committedQuota, let photoQuotaId {
                activeQuotaCoordinator?.releasePendingImmersion(itemId: photoQuotaId)
            }
        }
        guard !Task.isCancelled else { return }
        isQuotaPaused = false
        let id = attachmentID
        // Enqueue tag translations concurrently so ConversationTranslationTask keeps one
        // Apple TranslationSession mounted across all tags in the batch.
        let tagTasks: [Task<(String, ResolvedPhotoTag)?, Never>] = result.tags.map { tag in
            Task { @MainActor [weak self] in
                guard let self, !Task.isCancelled else { return nil }
                let resolved = await self.resolveTag(tag)
                guard !Task.isCancelled else { return nil }
                return (tag.id, resolved)
            }
        }
        var translatedAny = false
        await withTaskCancellationHandler {
            for task in tagTasks {
                guard !Task.isCancelled else { break }
                if let (tagID, resolved) = await task.value {
                    self.resolvedByID[tagID] = resolved
                    if resolved.speakLanguage == self.targetLanguage,
                        resolved.targetText.caseInsensitiveCompare(resolved.tag.label) != .orderedSame
                    {
                        translatedAny = true
                    }
                    if let vault, resolved.speakLanguage == self.targetLanguage, !resolved.targetText.isEmpty {
                        SpacedExposureStore.recordPhotoEncounter(
                            vault: vault,
                            targetLanguage: resolved.speakLanguage,
                            targetText: resolved.targetText,
                            knownLanguage: self.knownLanguage,
                            knownText: resolved.knownText,
                            attachmentID: id
                        )
                        self.parentImmersion.reloadEncounteredVocab()
                    }
                }
            }
        } onCancel: {
            for task in tagTasks { task.cancel() }
        }
        if translatedAny, let quota = activeQuotaCoordinator, let photoQuotaId {
            committedQuota = true
            _ = quota.commitSuccessfulImmersion(
                event: .photoOcrImmersion,
                itemId: photoQuotaId,
                isExplicitUserIntent: true
            )
        }
    }

    private func resumeAfterQuotaUnlock() {
        guard isQuotaPaused, let existing = metadata else { return }
        isQuotaPaused = false
        let vault = cachedVault
        analysisTask?.cancel()
        analysisTask = Task { @MainActor [weak self] in
            await self?.translateTags(existing, vault: vault)
        }
    }

    func handleTap(_ tag: PhotoVisionTag) {
        let item = resolved(for: tag)
        activeTagID = tag.id
        scheduleHighlightAutoClear(for: tag.id)
        if item.canSpeak, speech.state != .unavailable {
            speech.start(
                message: speechMessageID(for: tag.id),
                spans: [(text: item.targetText, language: item.speakLanguage)])
        }
    }

    func handleDoubleTap(_ tag: PhotoVisionTag) {
        let item = resolved(for: tag)
        guard item.hasReading else { return }
        activeTagID = tag.id
        if romanizedTagIDs.contains(tag.id) {
            romanizedTagIDs.remove(tag.id)
        } else {
            romanizedTagIDs.insert(tag.id)
        }
        scheduleHighlightAutoClear(for: tag.id)
    }

    func setPeeking(_ tag: PhotoVisionTag, active: Bool) {
        if active {
            peekingTagID = tag.id
            activeTagID = tag.id
            highlightClearTask?.cancel()
        } else if peekingTagID == tag.id {
            peekingTagID = nil
            scheduleHighlightAutoClear(for: tag.id)
        }
    }

    func toggleAccessiblePeek(_ tag: PhotoVisionTag) {
        if peekingTagID == tag.id {
            setPeeking(tag, active: false)
            return
        }
        peekingTagID = tag.id
        activeTagID = tag.id
        highlightClearTask?.cancel()
        highlightClearTask = Task { @MainActor [weak self] in
            do { try await Task.sleep(for: .seconds(4)) } catch { return }
            guard let self, !Task.isCancelled else { return }
            if self.peekingTagID == tag.id { self.peekingTagID = nil }
            if self.activeTagID == tag.id, !self.isSpeaking(tag.id) { self.activeTagID = nil }
        }
    }

    func teardown() {
        if let id = quotaUnlockObserverID {
            activeQuotaCoordinator?.removeUnlockObserver(id)
            quotaUnlockObserverID = nil
        }
        cachedVault = nil
        analysisTask?.cancel()
        analysisTask = nil
        highlightClearTask?.cancel()
        highlightClearTask = nil
        if let active = speech.activeMessage, active.hasPrefix("photo-vision:\(attachmentID):") {
            speech.stop()
        }
        photoImmersion.close()
    }

    private func scheduleHighlightAutoClear(for tagID: String) {
        highlightClearTask?.cancel()
        highlightClearTask = Task { @MainActor [weak self] in
            do { try await Task.sleep(for: .seconds(2.8)) } catch { return }
            guard let self, !Task.isCancelled else { return }
            if self.activeTagID == tagID, self.peekingTagID != tagID, !self.isSpeaking(tagID) {
                self.activeTagID = nil
            }
        }
    }

    // MARK: - Offline Tag Translation & Phonetic Reading

    private func resolveTag(_ tag: PhotoVisionTag) async -> ResolvedPhotoTag {
        let targetText: String
        let knownText: String?
        let speakLanguage: String

        switch tag.kind {
        case .object:
            if targetLanguage == "en" {
                targetText = tag.label
                speakLanguage = "en"
            } else if let translated = await translateOfflineIfInstalled(
                tag.label, from: "en", to: targetLanguage)
            {
                targetText = translated
                speakLanguage = targetLanguage
            } else {
                targetText = tag.label
                speakLanguage = "en"
            }

            if knownLanguage == "en" {
                knownText = tag.label
            } else if knownLanguage == targetLanguage {
                knownText = nil
            } else if let translatedKnown = await translateOfflineIfInstalled(
                tag.label, from: "en", to: knownLanguage)
            {
                knownText = translatedKnown
            } else {
                knownText = tag.label
            }

        case .text:
            let detected = await detectOCRLanguage(tag.label)
            if detected == targetLanguage {
                targetText = tag.label
                speakLanguage = targetLanguage
                knownText = await translateOfflineIfInstalled(
                    tag.label, from: targetLanguage, to: knownLanguage)
            } else if detected == knownLanguage {
                knownText = tag.label
                if let translated = await translateOfflineIfInstalled(
                    tag.label, from: knownLanguage, to: targetLanguage)
                {
                    targetText = translated
                    speakLanguage = targetLanguage
                } else {
                    targetText = tag.label
                    speakLanguage = knownLanguage
                }
            } else {
                let source = detected ?? "en"
                if let translated = await translateOfflineIfInstalled(
                    tag.label, from: source, to: targetLanguage)
                {
                    targetText = translated
                    speakLanguage = targetLanguage
                } else {
                    targetText = tag.label
                    speakLanguage = source
                }
                knownText = await translateOfflineIfInstalled(
                    tag.label, from: source, to: knownLanguage)
            }
        }

        let cleanKnown: String? = {
            guard let known = knownText?.trimmingCharacters(in: .whitespacesAndNewlines), !known.isEmpty else {
                return nil
            }
            if known.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
                targetText.precomposedStringWithCanonicalMapping) == .orderedSame
            {
                return nil
            }
            return known
        }()

        let reading = await resolveReadingIfNeeded(text: targetText, language: speakLanguage)
        let canSpeak = [knownLanguage, targetLanguage].contains(speakLanguage)
        return ResolvedPhotoTag(
            tag: tag,
            targetText: targetText,
            knownText: cleanKnown,
            reading: reading,
            speakLanguage: speakLanguage,
            canSpeak: canSpeak)
    }

    private func detectOCRLanguage(_ text: String) async -> String? {
        if ScriptKind.hasDistinctScripts(source: knownLanguage, target: targetLanguage) {
            if ScriptKind.containsLetters(text, matching: targetLanguage) { return targetLanguage }
            if ScriptKind.containsLetters(text, matching: knownLanguage) { return knownLanguage }
        }
        if let identified = try? await MessageLanguage().identify(text),
            LocalLanguageCatalog.codes.contains(identified)
        {
            return identified
        }
        return nil
    }

    /// Translates strictly offline only when the local language pair is already `.installed`.
    /// Never triggers system downloads or unauthorized network calls.
    private func translateOfflineIfInstalled(
        _ text: String, from source: String, to target: String
    ) async -> String? {
        let pair = TranslationPair(source: source, target: target)
        guard pair.valid, !photoImmersion.closed else { return nil }
        let status = await photoImmersion.modelStatus(pair)
        guard status == .installed, !Task.isCancelled else { return nil }
        let activeEpoch = photoImmersion.epoch
        guard
            let translated = try? await photoImmersion.enqueue(
                text, pair: pair, epoch: activeEpoch, timeout: .seconds(6), priority: true)
        else { return nil }
        let trimmed = translated.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.utf8.count <= FullMessageBudget.recordBytes else { return nil }
        return trimmed
    }

    private func resolveReadingIfNeeded(text: String, language: String) async -> String? {
        guard FullReadingRequirement.needsReading(text) else { return nil }
        let resolution = await parentImmersion.readings.resolveDetailed(text: text, language: language)
        let state = FullSentenceReadings.state(
            text: text, language: language, reading: resolution.value, failure: resolution.failure)
        guard state.status == .available, let value = resolution.value?.text, !value.isEmpty else {
            return nil
        }
        return value
    }
}
