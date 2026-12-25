import CoreGraphics
import Foundation
import Observation
import VipiCore

/// Resolved display, contrast, layout fit, and speech state for one merged OCR text block.
struct ResolvedPhotoTextBlock: Equatable, Identifiable, Sendable {
    let block: MergedOcrBlock
    let originalText: String
    let translatedText: String
    let knownText: String?
    let reading: String?
    let sourceLanguage: String
    let speakLanguage: String
    let canSpeak: Bool
    let isTranslated: Bool
    let appearance: OverlayAppearance
    let expansionFit: ExpansionFitResult

    var id: String { block.id }

    var hasReading: Bool {
        if let reading, !reading.isEmpty { return true }
        return false
    }

    var hasDistinctTranslation: Bool {
        translatedText.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
            originalText.precomposedStringWithCanonicalMapping
        ) != .orderedSame
    }

    /// Primary display text (translated target language, or phonetic reading when toggled).
    func primaryText(showingReading: Bool) -> String {
        if showingReading, let reading, !reading.isEmpty { return reading }
        return translatedText
    }

    /// Text revealed during Hold-to-Reveal (original photo text, or known-language meaning when the
    /// photo was already written in the practice language).
    var revealText: String {
        if sourceLanguage == speakLanguage, !hasDistinctTranslation, let knownText, !knownText.isEmpty {
            return knownText
        }
        return originalText
    }

    var revealsUnderlyingPhotoText: Bool {
        hasDistinctTranslation
    }
}

/// Ownership: On-demand photo OCR immersion coordinator managing Apple Vision Rev 3 script gating,
/// scoped `.accurate` OCR extraction, scene-routed presentation (`.inlineOverlay`, `.sheet`,
/// `.peekCaption`), strictly offline translation, Hold-to-Reveal, tap-to-peek, and explicit speech.
/// Threading: `@MainActor @Observable`; dispatches Vision OCR through `ocrRunner` and cancels all
/// in-flight OCR / translation tasks cleanly on toggle-off or photo viewer dismissal.
/// Security: Never transmits photo pixels or OCR text off-device; translates only via installed
/// local packs without prompting downloads or network requests.
@MainActor @Observable final class PhotoTextOverlayController {
    typealias OcrRunner = @Sendable (CGImage, String, String, String) async -> PhotoTextOcrSnapshot
    typealias SupportedLanguagesProvider = @Sendable () -> [String]

    let attachmentID: String
    let knownLanguage: String
    let targetLanguage: String
    let textImmersion: ConversationImmersion

    private(set) var isActive = false
    private(set) var isRecognizing = false
    private(set) var isTranslating = false
    private(set) var isQuotaPaused = false
    private(set) var scriptSupport: PhotoTextScriptSupport
    private(set) var calmNotice: String?
    private(set) var snapshot: PhotoTextOcrSnapshot?
    private(set) var sceneMode: PhotoSceneMode = .objectOnly
    private(set) var presentationMode: PhotoTextPresentationMode = .inlineOverlay
    private(set) var resolvedBlocks: [ResolvedPhotoTextBlock] = []
    private(set) var translatedCount = 0
    private(set) var totalContentBlocks = 0

    var isSheetPresented = false
    var revealedBlockID: String?
    var isHoldingRevealAll = false
    var peekingBlockID: String?
    var showingReadingBlockIDs: Set<String> = []

    private let parentImmersion: ConversationImmersion
    private let speech: SpeechPlayback
    private let ocrRunner: OcrRunner
    private var pipelineTask: Task<Void, Never>?
    private var lastViewportHeightPx: Double = 900.0
    private var lastObjectTags: [PhotoVisionTag] = []
    @ObservationIgnored private var quotaUnlockObserverID: UUID?

    var activeQuotaCoordinator: ImmersionQuotaCoordinator? {
        parentImmersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active
    }

    init(
        attachmentID: String,
        immersion: ConversationImmersion,
        speech: SpeechPlayback,
        knownLanguage: String,
        targetLanguage: String,
        supportedVisionLanguagesProvider: SupportedLanguagesProvider = {
            LocalPhotoVision.supportedAccurateRecognitionLanguages()
        },
        ocrRunner: @escaping OcrRunner = { image, id, practice, native in
            await LocalPhotoVision.shared.recognizeSceneText(
                in: image, attachmentID: id, practiceLanguage: practice, nativeLanguage: native)
        }
    ) {
        self.attachmentID = attachmentID
        self.parentImmersion = immersion
        self.speech = speech
        self.knownLanguage = LocalLanguageCatalog.canonicalCode(knownLanguage)
        self.targetLanguage = LocalLanguageCatalog.canonicalCode(targetLanguage)
        self.ocrRunner = ocrRunner
        self.textImmersion = ConversationImmersion(
            modelStatus: immersion.modelStatus,
            fullTranslationTimeout: .seconds(8),
            identify: immersion.customIdentify ? immersion.identify : nil,
            nativeTranslation: immersion.nativeTranslation)
        let supported = supportedVisionLanguagesProvider()
        self.scriptSupport = PhotoTextOverlayLayout.assessScriptSupport(
            practiceLanguage: self.targetLanguage,
            nativeLanguage: self.knownLanguage,
            supportedVisionLanguages: supported)
        if let quota = self.parentImmersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active {
            self.quotaUnlockObserverID = quota.addUnlockObserver { [weak self] _ in
                self?.resumeAfterQuotaUnlock()
            }
        }
    }

    var isLoading: Bool { isRecognizing || isTranslating }

    var activeContentBlocks: [MergedOcrBlock] {
        resolvedBlocks.map(\.block)
    }

    var activePeekBlock: ResolvedPhotoTextBlock? {
        guard let peekingBlockID else { return nil }
        return resolvedBlocks.first { $0.id == peekingBlockID }
    }

    var canSpeakAny: Bool {
        speech.state != .unavailable && resolvedBlocks.contains(where: \.canSpeak)
    }

    func speechMessageID(for blockID: String) -> String {
        "photo-ocr:\(attachmentID):\(blockID)"
    }

    var speechAllMessageID: String {
        "photo-ocr:\(attachmentID):all"
    }

    func isSpeakingBlock(_ blockID: String) -> Bool {
        speech.activeMessage == speechMessageID(for: blockID)
            && (speech.state == .rendering || speech.state == .playing)
    }

    var isSpeakingAll: Bool {
        speech.activeMessage == speechAllMessageID
            && (speech.state == .rendering || speech.state == .playing)
    }

    func toggle(
        image: CGImage,
        viewportImageHeightPx: Double,
        objectTags: [PhotoVisionTag] = []
    ) {
        if isActive {
            deactivate()
        } else {
            activate(image: image, viewportImageHeightPx: viewportImageHeightPx, objectTags: objectTags)
        }
    }

    func activate(
        image: CGImage,
        viewportImageHeightPx: Double,
        objectTags: [PhotoVisionTag] = []
    ) {
        lastViewportHeightPx = max(240.0, viewportImageHeightPx)
        lastObjectTags = objectTags
        isActive = true
        peekingBlockID = nil
        revealedBlockID = nil
        isHoldingRevealAll = false

        switch scriptSupport.status {
        case .unsupported:
            calmNotice = Self.formatUnsupportedNotice(
                support: scriptSupport,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage)
            isSheetPresented = false
            return
        case .partial:
            calmNotice = Self.formatUnsupportedNotice(
                support: scriptSupport,
                knownLanguage: knownLanguage,
                targetLanguage: targetLanguage)
        case .supported:
            calmNotice = nil
        }

        if snapshot != nil {
            if isQuotaPaused {
                if let snap = snapshot {
                    pipelineTask?.cancel()
                    let isMeme = sceneMode == .memeOrCaptionedPhoto
                    pipelineTask = Task { @MainActor [weak self] in
                        await self?.translateAllBlocks(snap: snap, isMeme: isMeme)
                    }
                }
                return
            }
            if resolvedBlocks.isEmpty {
                if calmNotice == nil {
                    calmNotice = String(localized: "No readable text found in this photo.")
                }
            } else if presentationMode == .sheet {
                isSheetPresented = true
            }
            return
        }

        pipelineTask?.cancel()
        isRecognizing = true
        let id = attachmentID
        let practice = targetLanguage
        let native = knownLanguage
        let runner = ocrRunner
        pipelineTask = Task { @MainActor [weak self] in
            guard let self else { return }
            let result = await runner(image, id, practice, native)
            guard !Task.isCancelled, self.isActive else {
                self.isRecognizing = false
                return
            }
            self.snapshot = result
            self.isRecognizing = false
            await self.processSnapshot(result)
        }
    }

    func deactivate() {
        isActive = false
        isRecognizing = false
        isTranslating = false
        isSheetPresented = false
        peekingBlockID = nil
        revealedBlockID = nil
        isHoldingRevealAll = false
        pipelineTask?.cancel()
        pipelineTask = nil
        stopPhotoTextSpeech()
    }

    func dismissNotice() {
        calmNotice = nil
    }

    func setRevealingBlock(_ blockID: String, active: Bool) {
        if active {
            revealedBlockID = blockID
            _ = activeQuotaCoordinator?.recordExemptInteraction(.holdToRevealNative)
        } else if revealedBlockID == blockID {
            revealedBlockID = nil
        }
    }

    func setPeekingBlock(_ blockID: String?) {
        if peekingBlockID == blockID {
            peekingBlockID = nil
        } else {
            peekingBlockID = blockID
        }
    }

    func toggleReading(for blockID: String) {
        if showingReadingBlockIDs.contains(blockID) {
            showingReadingBlockIDs.remove(blockID)
        } else {
            showingReadingBlockIDs.insert(blockID)
        }
        _ = activeQuotaCoordinator?.recordExemptInteraction(.scriptRomanizationToggle)
    }

    func requestUnlockCheckout() {
        guard let quota = activeQuotaCoordinator else { return }
        let photoId = quota.photoOcrItemId(for: attachmentID)
        let decision = quota.preCheckBeforeTranslation(
            event: .photoOcrImmersion,
            itemId: photoId,
            isExplicitUserIntent: true,
            bypassPauseWaveSuppression: true,
            hostTarget: .photoViewer
        )
        switch decision.outcome {
        case .allowAndCount, .allowAlreadyCounted, .allowUnlimitedEntitled:
            if isQuotaPaused, isActive, snapshot != nil {
                resumeAfterQuotaUnlock()
            } else {
                quota.releasePendingImmersion(itemId: photoId)
            }
        case .silentPause, .openPrefetchedCheckout, .allowFreeExempt, .honestModelOrFailureNotice:
            break
        }
    }

    private func resumeAfterQuotaUnlock() {
        guard isQuotaPaused, isActive, let snap = snapshot else { return }
        isQuotaPaused = false
        let isMeme = sceneMode == .memeOrCaptionedPhoto
        pipelineTask?.cancel()
        pipelineTask = Task { @MainActor [weak self] in
            await self?.translateAllBlocks(snap: snap, isMeme: isMeme)
        }
    }

    func speakBlock(_ item: ResolvedPhotoTextBlock, preferOriginal: Bool = false) {
        guard speech.state != .unavailable else { return }
        let text: String
        let language: String
        if preferOriginal {
            text = item.originalText
            language =
                [knownLanguage, targetLanguage].contains(item.sourceLanguage)
                ? item.sourceLanguage : item.speakLanguage
        } else {
            guard item.canSpeak else { return }
            text = item.translatedText
            language = item.speakLanguage
        }
        guard !text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
        _ = activeQuotaCoordinator?.recordExemptInteraction(.audioPlaybackTap)
        speech.toggle(message: speechMessageID(for: item.id), spans: [(text: text, language: language)])
    }

    func speakAllBlocks(preferOriginal: Bool = false) {
        guard speech.state != .unavailable else { return }
        let spans: [(text: String, language: String)] = resolvedBlocks.compactMap { item in
            if preferOriginal {
                let lang =
                    [knownLanguage, targetLanguage].contains(item.sourceLanguage)
                    ? item.sourceLanguage : item.speakLanguage
                return (text: item.originalText, language: lang)
            }
            guard item.canSpeak else { return nil }
            return (text: item.translatedText, language: item.speakLanguage)
        }
        guard !spans.isEmpty else { return }
        _ = activeQuotaCoordinator?.recordExemptInteraction(.audioPlaybackTap)
        speech.toggle(message: speechAllMessageID, spans: spans, pauseBetweenSpans: true)
    }

    func coexistencePlan(
        objectTags: [PhotoVisionTag],
        imageSize: PhotoVisionSize,
        containerSize: PhotoVisionSize,
        transform: PhotoVisionViewportTransform,
        safeBounds: PhotoVisionRect,
        pillSizesByID: [String: PhotoVisionSize] = [:]
    ) -> CoexistencePlan {
        PhotoTextOverlayLayout.resolveCoexistence(
            blocks: snapshot?.mergedBlocks ?? [],
            objectTags: objectTags,
            imageSize: imageSize,
            containerSize: containerSize,
            transform: transform,
            safeBounds: safeBounds,
            pillSizesByID: pillSizesByID)
    }

    func teardown() {
        if let id = quotaUnlockObserverID {
            activeQuotaCoordinator?.removeUnlockObserver(id)
            quotaUnlockObserverID = nil
        }
        deactivate()
        textImmersion.close()
    }

    private func stopPhotoTextSpeech() {
        if let active = speech.activeMessage, active.hasPrefix("photo-ocr:\(attachmentID):") {
            speech.stop()
        }
    }

    // MARK: - Snapshot Layout, Routing & Offline Translation

    private func processSnapshot(_ snap: PhotoTextOcrSnapshot) async {
        let contentBlocks = snap.mergedBlocks.filter { $0.role == .content }
        totalContentBlocks = contentBlocks.count
        translatedCount = 0

        guard !contentBlocks.isEmpty else {
            resolvedBlocks = []
            sceneMode = .objectOnly
            presentationMode = .inlineOverlay
            if calmNotice == nil {
                calmNotice = String(localized: "No readable text found in this photo.")
            }
            return
        }

        let initialScene = PhotoTextOverlayLayout.classifyPhotoScene(
            blocks: snap.mergedBlocks, objectTags: lastObjectTags)
        let isMeme = initialScene == .memeOrCaptionedPhoto
        let initialFits = Dictionary(
            uniqueKeysWithValues: PhotoTextOverlayLayout.solveTextExpansionLayout(
                blocks: snap.mergedBlocks,
                expansionRatios: [:],
                viewportImageHeightPx: lastViewportHeightPx
            ).map { ($0.blockId, $0) })

        resolvedBlocks = contentBlocks.map { block in
            let stats = snap.backgroundStatsByBlockID[block.id] ?? PhotoTextOverlayLayout.analyzeBackgroundSamples([])
            let appearance = PhotoTextOverlayLayout.chooseOverlayStyle(stats: stats, isMemeCaption: isMeme)
            let fit = initialFits[block.id] ?? Self.fallbackFit(for: block)
            let fallbackSpeak = [knownLanguage, targetLanguage].contains(targetLanguage)
            return ResolvedPhotoTextBlock(
                block: block,
                originalText: block.text,
                translatedText: block.text,
                knownText: nil,
                reading: nil,
                sourceLanguage: knownLanguage,
                speakLanguage: targetLanguage,
                canSpeak: fallbackSpeak,
                isTranslated: false,
                appearance: appearance,
                expansionFit: fit)
        }

        sceneMode = initialScene
        presentationMode = PhotoTextOverlayLayout.routePresentationMode(
            blocks: snap.mergedBlocks,
            objectTags: lastObjectTags,
            fits: Array(initialFits.values),
            backgroundStats: snap.backgroundStatsByBlockID)

        await translateAllBlocks(snap: snap, isMeme: isMeme)
    }

    private func shouldPausePhotoTranslationForQuota() async -> Bool {
        guard let quota = activeQuotaCoordinator, knownLanguage != targetLanguage else { return false }
        let defaultPair = TranslationPair(source: knownLanguage, target: targetLanguage)
        let defaultStatus = defaultPair.valid ? await textImmersion.modelStatus(defaultPair) : .unsupported
        guard !Task.isCancelled, isActive, defaultStatus == .installed else { return false }
        let photoId = quota.photoOcrItemId(for: attachmentID)
        let decision = quota.preCheckBeforeTranslation(
            event: .photoOcrImmersion,
            itemId: photoId,
            isExplicitUserIntent: true,
            hostTarget: .photoViewer
        )
        return decision.outcome == .silentPause || decision.outcome == .openPrefetchedCheckout
    }

    private func translateAllBlocks(snap: PhotoTextOcrSnapshot, isMeme: Bool) async {
        let blocks = snap.mergedBlocks.filter { $0.role == .content }
        guard !blocks.isEmpty else { return }
        let photoQuotaId = activeQuotaCoordinator?.photoOcrItemId(for: attachmentID)
        if await shouldPausePhotoTranslationForQuota() {
            isQuotaPaused = true
            isSheetPresented = false
            return
        }
        var committedQuota = false
        defer {
            if !committedQuota, let photoQuotaId {
                activeQuotaCoordinator?.releasePendingImmersion(itemId: photoQuotaId)
            }
        }
        guard !Task.isCancelled, isActive else { return }
        isQuotaPaused = false
        if presentationMode == .sheet {
            isSheetPresented = true
        }
        isTranslating = true
        defer { isTranslating = false }

        var missingOfflinePack = false
        var translatedNonTargetBlock = false
        var updatedByID: [String: ResolvedPhotoTextBlock] = Dictionary(
            uniqueKeysWithValues: resolvedBlocks.map { ($0.id, $0) })

        for block in blocks {
            guard !Task.isCancelled, isActive else { return }
            let outcome = await resolveSingleBlock(
                block: block,
                stats: snap.backgroundStatsByBlockID[block.id] ?? PhotoTextOverlayLayout.analyzeBackgroundSamples([]),
                isMeme: isMeme,
                existingFit: updatedByID[block.id]?.expansionFit ?? Self.fallbackFit(for: block))
            guard !Task.isCancelled, isActive else { return }
            if outcome.missingPack {
                missingOfflinePack = true
            }
            updatedByID[block.id] = outcome.resolved
            if outcome.resolved.isTranslated {
                translatedCount += 1
                if outcome.resolved.sourceLanguage != targetLanguage {
                    translatedNonTargetBlock = true
                }
            }
            resolvedBlocks = blocks.compactMap { updatedByID[$0.id] }
        }
        if translatedNonTargetBlock, let quota = activeQuotaCoordinator, let photoQuotaId {
            committedQuota = true
            _ = quota.commitSuccessfulImmersion(
                event: .photoOcrImmersion,
                itemId: photoQuotaId,
                isExplicitUserIntent: true
            )
        }

        // Recompute expansion fits with real translated character ratios and re-route cleanly.
        let ratios: [String: Double] = Dictionary(
            uniqueKeysWithValues: resolvedBlocks.map { item in
                let ratio = Double(item.translatedText.count) / Double(max(1, item.originalText.count))
                return (item.id, max(1.0, ratio))
            })
        let finalFits = PhotoTextOverlayLayout.solveTextExpansionLayout(
            blocks: snap.mergedBlocks,
            expansionRatios: ratios,
            viewportImageHeightPx: lastViewportHeightPx)
        let fitByID = Dictionary(uniqueKeysWithValues: finalFits.map { ($0.blockId, $0) })

        resolvedBlocks = resolvedBlocks.map { item in
            let fit = fitByID[item.id] ?? item.expansionFit
            return ResolvedPhotoTextBlock(
                block: item.block,
                originalText: item.originalText,
                translatedText: item.translatedText,
                knownText: item.knownText,
                reading: item.reading,
                sourceLanguage: item.sourceLanguage,
                speakLanguage: item.speakLanguage,
                canSpeak: item.canSpeak,
                isTranslated: item.isTranslated,
                appearance: item.appearance,
                expansionFit: fit)
        }

        let nextMode = PhotoTextOverlayLayout.routePresentationMode(
            blocks: snap.mergedBlocks,
            objectTags: lastObjectTags,
            fits: finalFits,
            backgroundStats: snap.backgroundStatsByBlockID)
        let previousMode = presentationMode
        presentationMode = nextMode
        if nextMode == .sheet && previousMode != .sheet {
            isSheetPresented = true
        }

        if missingOfflinePack && translatedCount == 0 && calmNotice == nil {
            calmNotice = String(localized: "Download the offline language pack to translate text in photos.")
        }
    }

    private struct BlockTranslationOutcome {
        let resolved: ResolvedPhotoTextBlock
        let missingPack: Bool
    }

    private func resolveSingleBlock(
        block: MergedOcrBlock,
        stats: BackgroundSampleStats,
        isMeme: Bool,
        existingFit: ExpansionFitResult
    ) async -> BlockTranslationOutcome {
        let detected = await detectBlockLanguage(block.text)
        let source = detected ?? knownLanguage
        let appearance = PhotoTextOverlayLayout.chooseOverlayStyle(stats: stats, isMemeCaption: isMeme)

        var translatedText = block.text
        var knownText: String?
        var speakLanguage = targetLanguage
        var isTranslated = false
        var missingPack = false

        if source == targetLanguage {
            translatedText = block.text
            speakLanguage = targetLanguage
            isTranslated = true
            if knownLanguage != targetLanguage {
                let res = await translateOfflineIfInstalled(block.text, from: targetLanguage, to: knownLanguage)
                knownText = res.text
                if res.missingPack { missingPack = true }
            }
        } else if source == knownLanguage {
            knownText = block.text
            if targetLanguage != knownLanguage {
                let res = await translateOfflineIfInstalled(block.text, from: knownLanguage, to: targetLanguage)
                if let text = res.text {
                    translatedText = text
                    speakLanguage = targetLanguage
                    isTranslated = true
                } else {
                    translatedText = block.text
                    speakLanguage = knownLanguage
                    if res.missingPack { missingPack = true }
                }
            } else {
                speakLanguage = knownLanguage
                isTranslated = true
            }
        } else {
            let toTarget = await translateOfflineIfInstalled(block.text, from: source, to: targetLanguage)
            if let text = toTarget.text {
                translatedText = text
                speakLanguage = targetLanguage
                isTranslated = true
            } else {
                translatedText = block.text
                speakLanguage = source
                if toTarget.missingPack { missingPack = true }
            }
            if knownLanguage != source {
                let toKnown = await translateOfflineIfInstalled(block.text, from: source, to: knownLanguage)
                knownText = toKnown.text
            } else {
                knownText = block.text
            }
        }

        let cleanKnown: String? = {
            guard let known = knownText?.trimmingCharacters(in: .whitespacesAndNewlines), !known.isEmpty else {
                return nil
            }
            if known.precomposedStringWithCanonicalMapping.caseInsensitiveCompare(
                translatedText.precomposedStringWithCanonicalMapping) == .orderedSame
            {
                return nil
            }
            return known
        }()

        let reading = await resolveReadingIfNeeded(text: translatedText, language: speakLanguage)
        let canSpeak = [knownLanguage, targetLanguage].contains(speakLanguage)
        let resolved = ResolvedPhotoTextBlock(
            block: block,
            originalText: block.text,
            translatedText: translatedText,
            knownText: cleanKnown,
            reading: reading,
            sourceLanguage: source,
            speakLanguage: speakLanguage,
            canSpeak: canSpeak,
            isTranslated: isTranslated,
            appearance: appearance,
            expansionFit: existingFit)
        return BlockTranslationOutcome(resolved: resolved, missingPack: missingPack)
    }

    private func detectBlockLanguage(_ text: String) async -> String? {
        if parentImmersion.customIdentify,
            let custom = try? await parentImmersion.identify(text),
            LocalLanguageCatalog.codes.contains(LocalLanguageCatalog.canonicalCode(custom))
        {
            return LocalLanguageCatalog.canonicalCode(custom)
        }
        if ScriptKind.hasDistinctScripts(source: knownLanguage, target: targetLanguage) {
            if ScriptKind.containsLetters(text, matching: targetLanguage) { return targetLanguage }
            if ScriptKind.containsLetters(text, matching: knownLanguage) { return knownLanguage }
        }
        if let identified = try? await MessageLanguage().identify(text) {
            let code = LocalLanguageCatalog.canonicalCode(identified)
            if LocalLanguageCatalog.codes.contains(code) { return code }
        }
        return nil
    }

    private func translateOfflineIfInstalled(
        _ text: String, from source: String, to target: String
    ) async -> (text: String?, missingPack: Bool) {
        let pair = TranslationPair(source: source, target: target)
        guard pair.valid, !textImmersion.closed else { return (nil, false) }
        let status = await textImmersion.modelStatus(pair)
        guard !Task.isCancelled else { return (nil, false) }
        guard status == .installed else {
            return (nil, status == .downloadable)
        }
        let activeEpoch = textImmersion.epoch
        guard
            let translated = try? await textImmersion.enqueue(
                text, pair: pair, epoch: activeEpoch, timeout: .seconds(6), priority: true)
        else { return (nil, false) }
        let trimmed = translated.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, trimmed.utf8.count <= FullMessageBudget.recordBytes else { return (nil, false) }
        return (trimmed, false)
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

    private static func fallbackFit(for block: MergedOcrBlock) -> ExpansionFitResult {
        ExpansionFitResult(
            blockId: block.id,
            status: .fitsInline,
            fontScale: 1.0,
            renderedLines: max(1, block.lineCount),
            availableWidthNorm: Double(block.bounds.width),
            availableHeightNorm: Double(block.bounds.height),
            requiredWidthAtUnity: Double(block.bounds.width),
            readableOnScreen: true)
    }

    static func formatUnsupportedNotice(
        support: PhotoTextScriptSupport,
        knownLanguage: String,
        targetLanguage: String
    ) -> String {
        let unsupportedNames = support.unsupportedLanguages.map { VipiLanguage.named($0).localizedName }
        let joinedUnsupported = ListFormatter.localizedString(byJoining: unsupportedNames)
        switch support.status {
        case .unsupported:
            if unsupportedNames.isEmpty {
                return String(localized: "On-device photo text reading isn’t supported for this language pair yet.")
            }
            return String(localized: "On-device photo text reading isn’t supported for \(joinedUnsupported) yet.")
        case .partial:
            let supportedCode = support.unsupportedLanguages.contains(targetLanguage) ? knownLanguage : targetLanguage
            let supportedName = VipiLanguage.named(supportedCode).localizedName
            return String(
                localized:
                    "Photo text in \(joinedUnsupported) isn’t supported on device yet. \(supportedName) text can still be read."
            )
        case .supported:
            return ""
        }
    }
}
