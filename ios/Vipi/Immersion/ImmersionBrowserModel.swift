import CryptoKit
import Foundation
import Observation
import UIKit
import VipiCore
import WebKit
import os

/// Ownership: Session coordinator for Vipi's Hybrid In-App Immersion Browser, enforcing
/// Shallow-only live WKWebView immersion and progressive on-device translation for the
/// extracted Native Reader View.
/// Threading: `@MainActor @Observable`; owns a dedicated `ConversationImmersion` queue so
/// browser translation never contends with the underlying conversation timeline.
/// Security: Operates exclusively on local installed translation/speech engines with bounded
/// in-memory caches and ephemeral WebView state; never persists visited URLs or page bodies.
@MainActor @Observable final class ImmersionBrowserModel {
    static let speechMessageID = "vipi-immersion-browser-visible"
    static let shallowSpanDelimiter = "\u{001F}"

    static func speechTargetID(for spans: [(text: String, language: String)]) -> String {
        let normalized = spans.map { span -> String in
            let code = PronunciationTextNormalizer.canonicalizeLanguage(span.language)
            let key = PronunciationTextNormalizer.normalize(span.text, language: code)
            return "\(code):\(key)"
        }.joined(separator: "|")
        guard !normalized.isEmpty else { return speechMessageID }
        let digest = SHA256.hash(data: Data(normalized.utf8))
        let hex = digest.prefix(8).map { String(format: "%02x", $0) }.joined()
        return "\(speechMessageID):\(hex)"
    }

    let knownLanguage: String
    let targetLanguage: String
    let browserImmersion: ConversationImmersion

    private(set) var activeSpeechMessageID: String = ImmersionBrowserModel.speechMessageID
    var mode: BrowserImmersionMode
    var currentURL: URL
    var pageTitle = ""
    var canGoBack = false
    var estimatedProgress: Double = 0
    var modelNotReady = false
    var isQuotaPaused = false
    var loadFailed = false
    var pageLoaded = false

    var readerArticle: BrowserReaderArticle?
    var readerExtracting = false
    var readerTranslatedTitle: String?
    var readerParagraphTranslations: [String: String] = [:]
    var readerFallbackHint: String?
    var readerRevealingOriginal = false
    var isReaderTranslating = false
    var visibleReaderParagraphIDs: Set<String> = []

    let parentImmersion: ConversationImmersion
    let speech: SpeechPlayback
    var sessionVocabulary: [String: String] = [:]
    var shallowTranslatedHighlights: [String] = []
    var shallowTranslatedHighlightKeys: Set<String> = []
    var shallowSegmentCache: [String: BrowserTranslatedSegment] = [:]
    var shallowCacheOrder: [String] = []
    let maxShallowCacheEntries = 256
    var readerTextCache: [String: String] = [:]
    var readerCacheOrder: [String] = []
    let maxReaderCacheEntries = 512
    var cachedArticlesByURL: [String: BrowserReaderArticle] = [:]
    var cachedArticleOrder: [String] = []
    let maxCachedArticles = 8
    let readerExtractTimeout: Duration
    let readerPageLoadTimeout: Duration
    var shallowTask: Task<Void, Never>?
    var readerTask: Task<Void, Never>?
    var readerExtractTimeoutTask: Task<Void, Never>?
    var readerExtractTimeoutID: UUID?
    var pendingReaderRequestID: String?
    var pendingSpeechRequestID: String?
    var readerQueue: [BrowserReaderParagraph] = []
    var readerQueuedIDs: Set<String> = []
    @ObservationIgnored var quotaUnlockObserverID: UUID?
    @ObservationIgnored var lastSendToPage: (@MainActor (String) -> Void)?

    var activeQuotaCoordinator: ImmersionQuotaCoordinator? {
        parentImmersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active
    }

    init(
        initialURL: URL,
        immersion: ConversationImmersion,
        speech: SpeechPlayback,
        knownLanguage: String,
        targetLanguage: String,
        initialMode: ImmersionMode,
        readerExtractTimeout: Duration = .seconds(3),
        readerPageLoadTimeout: Duration = .seconds(10)
    ) {
        self.currentURL = initialURL
        self.parentImmersion = immersion
        self.speech = speech
        self.knownLanguage = LocalLanguageCatalog.canonicalCode(knownLanguage)
        self.targetLanguage = LocalLanguageCatalog.canonicalCode(targetLanguage)
        self.mode = initialMode == .fullMessages ? .reader : .shallow
        self.readerExtractTimeout = readerExtractTimeout
        self.readerPageLoadTimeout = readerPageLoadTimeout
        self.browserImmersion = ConversationImmersion(
            modelStatus: immersion.modelStatus,
            fullTranslationTimeout: .seconds(8),
            nativeTranslation: immersion.nativeTranslation)
        if let quota = immersion.quotaCoordinator ?? ImmersionQuotaCoordinator.active {
            self.quotaUnlockObserverID = quota.addUnlockObserver { [weak self] _ in
                self?.resumeAfterQuotaUnlock()
            }
        }
        Task.detached(priority: .utility) {
            _ = Self.loadDomScript()
        }
    }

    var isShowingReader: Bool {
        mode == .reader && readerArticle != nil
    }

    var displayHost: String {
        ImmersionBrowserUrlPolicy.displayHost(currentURL.absoluteString)
    }

    var displayTitle: String {
        if isShowingReader, let article = readerArticle {
            let active = readerRevealingOriginal ? article.title : (readerTranslatedTitle ?? article.title)
            if !active.isEmpty { return active }
        }
        let trimmed = pageTitle.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? displayHost : trimmed
    }

    var isSpeaking: Bool {
        guard let active = speech.activeMessage else { return false }
        let isBrowserMessage = active == Self.speechMessageID || active.hasPrefix("\(Self.speechMessageID):")
        return isBrowserMessage && (speech.state == .rendering || speech.state == .playing)
    }

    var canSpeak: Bool {
        speech.state != .unavailable && speech.state != .preparing
    }

    var canTapSpeak: Bool {
        if isSpeaking { return true }
        guard canSpeak, mode != .off else { return false }
        if isShowingReader {
            return !activeReaderSpeechText().isEmpty
        }
        return true
    }

    var readerTranslatedCount: Int {
        guard let article = readerArticle else { return 0 }
        return article.paragraphs.reduce(into: 0) { count, paragraph in
            if readerParagraphTranslations[paragraph.id] != nil { count += 1 }
        }
    }

    var readerTotalCount: Int {
        readerArticle?.paragraphs.count ?? 0
    }

    private nonisolated static let domScriptCache = OSAllocatedUnfairLock<String?>(initialState: nil)

    nonisolated static func loadDomScript() -> String {
        if let cached = domScriptCache.withLock({ $0 }) {
            return cached
        }
        guard let url = Bundle.main.url(forResource: "vipi-immersion-dom", withExtension: "js"),
            let source = try? String(contentsOf: url, encoding: .utf8)
        else { return "" }
        return domScriptCache.withLock { current in
            if let current { return current }
            current = source
            return source
        }
    }

    static func loadDomScriptAsync() async -> String {
        if let cached = domScriptCache.withLock({ $0 }) {
            return cached
        }
        return await Task.detached(priority: .userInitiated) {
            Self.loadDomScript()
        }.value
    }

    static func paletteColors() -> BrowserPaletteColors {
        let lightTraits = UITraitCollection(userInterfaceStyle: .light)
        func hex(_ role: VipiColorRole) -> String {
            var r: CGFloat = 0
            var g: CGFloat = 0
            var b: CGFloat = 0
            var a: CGFloat = 0
            VipiPalette.uiColor(role).resolvedColor(with: lightTraits).getRed(&r, green: &g, blue: &b, alpha: &a)
            return String(
                format: "#%02X%02X%02X",
                Int((r * 255).rounded()),
                Int((g * 255).rounded()),
                Int((b * 255).rounded()))
        }
        return BrowserPaletteColors(
            practiceFill: hex(.practiceFill),
            practiceInk: hex(.practiceInk),
            highlightBorder: hex(.focus))
    }

    func handleNavigationStarted() {
        pageLoaded = false
        loadFailed = false
        isQuotaPaused = false
        pageTitle = ""
        readerExtracting = false
        readerFallbackHint = nil
        readerRevealingOriginal = false
        pendingReaderRequestID = nil
        pendingSpeechRequestID = nil
        readerExtractTimeoutTask?.cancel()
        readerExtractTimeoutTask = nil
        readerExtractTimeoutID = nil
        shallowTask?.cancel()
        shallowTask = nil
        cancelReaderTranslation()
        readerArticle = nil
        readerTranslatedTitle = nil
        readerParagraphTranslations = [:]
        visibleReaderParagraphIDs = []
        sessionVocabulary = [:]
        shallowSegmentCache = [:]
        shallowCacheOrder = []
        shallowTranslatedHighlights = []
        shallowTranslatedHighlightKeys = []
        if isSpeaking { speech.stop() }
    }

    func handleLoadFailure() {
        loadFailed = true
        estimatedProgress = 0
        readerExtracting = false
        pendingReaderRequestID = nil
        pendingSpeechRequestID = nil
        readerExtractTimeoutTask?.cancel()
        readerExtractTimeoutTask = nil
        readerExtractTimeoutID = nil
    }

    func handlePageFinished(
        url: URL?,
        title: String?,
        canGoBack: Bool,
        sendToPage: @escaping @MainActor (String) -> Void
    ) {
        lastSendToPage = sendToPage
        pageLoaded = true
        loadFailed = false
        self.canGoBack = canGoBack
        if let url { currentURL = url }
        if let title {
            let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty { pageTitle = trimmed }
        }
        if let initJson = ImmersionBrowserBridgeCodec.encodeInit(
            mode: mode,
            sourceLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            palette: Self.paletteColors())
        {
            sendToPage(initJson)
        }
        if mode == .reader {
            requestReaderExtraction(sendToPage: sendToPage)
        }
    }

    func selectMode(
        _ nextMode: BrowserImmersionMode,
        sendToPage: @escaping @MainActor (String) -> Void
    ) {
        if isSpeaking { speech.stop() }
        readerRevealingOriginal = false

        switch nextMode {
        case .off:
            mode = .off
            readerExtracting = false
            readerFallbackHint = nil
            pendingReaderRequestID = nil
            pendingSpeechRequestID = nil
            readerExtractTimeoutTask?.cancel()
            readerExtractTimeoutTask = nil
            readerExtractTimeoutID = nil
            shallowTask?.cancel()
            shallowTask = nil
            cancelReaderTranslation()
            sendLiveDomMode(.off, sendToPage: sendToPage)

        case .shallow:
            mode = .shallow
            readerExtracting = false
            readerFallbackHint = nil
            pendingReaderRequestID = nil
            pendingSpeechRequestID = nil
            readerExtractTimeoutTask?.cancel()
            readerExtractTimeoutTask = nil
            readerExtractTimeoutID = nil
            cancelReaderTranslation()
            sendLiveDomMode(.shallow, sendToPage: sendToPage)

        case .reader:
            pendingSpeechRequestID = nil
            readerFallbackHint = nil
            if let cached = cachedArticlesByURL[currentURL.absoluteString], cached.canPresentReader {
                mode = .reader
                readerExtracting = false
                readerExtractTimeoutTask?.cancel()
                readerExtractTimeoutTask = nil
                readerExtractTimeoutID = nil
                readerArticle = cached
                shallowTask?.cancel()
                shallowTask = nil
                sendLiveDomMode(.reader, sendToPage: sendToPage)
                startReaderTranslation(for: cached)
                return
            }
            if !pageLoaded {
                readerExtractTimeoutTask?.cancel()
                readerExtractTimeoutTask = nil
                readerExtractTimeoutID = nil
                if loadFailed {
                    mode = .shallow
                    readerExtracting = false
                    return
                }
                mode = .reader
                readerExtracting = true
                let waitID = UUID()
                readerExtractTimeoutID = waitID
                let timeout = readerPageLoadTimeout
                readerExtractTimeoutTask = Task { @MainActor [weak self] in
                    do { try await Task.sleep(for: timeout) } catch { return }
                    guard let self, self.readerExtractTimeoutID == waitID, !self.pageLoaded, self.mode == .reader
                    else { return }
                    self.applyReaderFallback(sendToPage: sendToPage)
                }
                return
            }
            requestReaderExtraction(sendToPage: sendToPage)
        }
    }

    func handleInbound(
        _ message: BrowserBridgeInbound,
        sendToPage: @escaping @MainActor (String) -> Void
    ) {
        switch message {
        case .ready, .revealChanged:
            break
        case .speechText(let requestId, let text, _):
            guard let pending = pendingSpeechRequestID, !requestId.isEmpty, requestId == pending else { return }
            pendingSpeechRequestID = nil
            guard canSpeak, mode != .off else { return }
            if mode == .shallow {
                let spans = extractShallowTargetSpans(from: text)
                guard !spans.isEmpty else { return }
                let targetID = Self.speechTargetID(for: spans)
                activeSpeechMessageID = targetID
                speech.cycleTap(message: targetID, spans: spans, pauseBetweenSpans: true)
            } else {
                let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !trimmed.isEmpty else { return }
                let clipped = String(trimmed.prefix(ImmersionBrowserPolicy.defaultSpeechMaxChars))
                let spans = [(clipped, targetLanguage)]
                let targetID = Self.speechTargetID(for: spans)
                activeSpeechMessageID = targetID
                speech.cycleTap(message: targetID, spans: spans)
            }
        case .readerArticle(let article):
            handleReaderArticle(article, sendToPage: sendToPage)
        case .translateBatch(let batchId, let batchMode, _, _, let segments):
            lastSendToPage = sendToPage
            guard mode == .shallow, batchMode == .shallow else { return }
            shallowTask?.cancel()
            shallowTask = Task { @MainActor [weak self] in
                guard let self else { return }
                let translated = await self.translateShallowBatch(segments: segments)
                guard !Task.isCancelled, self.mode == .shallow else { return }
                if let json = ImmersionBrowserBridgeCodec.encodeTranslations(
                    batchId: batchId, mode: .shallow, results: translated)
                {
                    sendToPage(json)
                }
            }
        }
    }

    func setReaderParagraphVisible(_ id: String, visible: Bool) {
        if visible {
            visibleReaderParagraphIDs.insert(id)
        } else {
            visibleReaderParagraphIDs.remove(id)
        }
    }

    func prioritizeReaderParagraph(_ paragraph: BrowserReaderParagraph) {
        guard isShowingReader, readerParagraphTranslations[paragraph.id] == nil else { return }
        if let existingIndex = readerQueue.firstIndex(where: { $0.id == paragraph.id }) {
            let item = readerQueue.remove(at: existingIndex)
            readerQueue.insert(item, at: 0)
        } else if readerQueuedIDs.insert(paragraph.id).inserted {
            readerQueue.insert(paragraph, at: 0)
        }
        if readerTask == nil, let article = readerArticle {
            launchReaderQueueWorker(for: article)
        }
    }

    func activeReaderSpeechText() -> String {
        guard let article = readerArticle else { return "" }
        return ImmersionBrowserPolicy.readerSpeechText(
            article: article,
            translatedTitle: readerTranslatedTitle,
            translations: readerParagraphTranslations,
            visibleParagraphIDs: visibleReaderParagraphIDs,
            revealingOriginal: readerRevealingOriginal)
    }

    func toggleSpeech(
        sendToPage: @MainActor (String) -> Void,
        evaluateScript: (@MainActor (String) -> Void)? = nil
    ) {
        if isSpeaking {
            speech.stop()
            return
        }
        guard canSpeak, mode != .off else { return }
        _ = activeQuotaCoordinator?.recordExemptInteraction(.audioPlaybackTap)
        if isShowingReader {
            let spoken = activeReaderSpeechText()
            guard !spoken.isEmpty else {
                if !readerRevealingOriginal {
                    readerFallbackHint = String(localized: "Translation isn’t available right now.")
                    if !modelNotReady, readerTask == nil, let article = readerArticle {
                        let missing = article.paragraphs.filter {
                            readerParagraphTranslations[$0.id] == nil
                                && (visibleReaderParagraphIDs.isEmpty || visibleReaderParagraphIDs.contains($0.id))
                        }
                        for paragraph in missing {
                            prioritizeReaderParagraph(paragraph)
                        }
                    }
                }
                return
            }
            let spokenLanguage = readerRevealingOriginal ? knownLanguage : targetLanguage
            let spans = [(spoken, spokenLanguage)]
            let targetID = Self.speechTargetID(for: spans)
            activeSpeechMessageID = targetID
            speech.cycleTap(message: targetID, spans: spans)
            return
        }
        let requestID = UUID().uuidString
        pendingSpeechRequestID = requestID
        if mode == .shallow, let evaluateScript {
            evaluateScript(Self.shallowSpeechExtractionScript(requestId: requestID))
            return
        }
        if let json = ImmersionBrowserBridgeCodec.encodeSpeechRequest(requestId: requestID) {
            sendToPage(json)
        }
    }

    func stopSpeech() {
        if isSpeaking { speech.stop() }
    }

    func requestUnlockCheckout() {
        guard let quota = activeQuotaCoordinator else { return }
        let pageId = quota.browserPageItemId(for: currentURL)
        let decision = quota.preCheckBeforeTranslation(
            event: .browserPageImmersion,
            itemId: pageId,
            isExplicitUserIntent: true,
            bypassPauseWaveSuppression: true,
            hostTarget: .browser
        )
        switch decision.outcome {
        case .allowAndCount, .allowAlreadyCounted, .allowUnlimitedEntitled:
            if isQuotaPaused {
                resumeAfterQuotaUnlock()
            } else {
                quota.releasePendingImmersion(itemId: pageId)
            }
        case .silentPause, .openPrefetchedCheckout, .allowFreeExempt, .honestModelOrFailureNotice:
            break
        }
    }

    private func resumeAfterQuotaUnlock() {
        guard isQuotaPaused else { return }
        isQuotaPaused = false
        if isShowingReader, let article = readerArticle {
            startReaderTranslation(for: article)
        } else if mode == .shallow, let sendToPage = lastSendToPage {
            sendLiveDomMode(.shallow, sendToPage: sendToPage)
        }
    }

    func teardown() {
        if let id = quotaUnlockObserverID {
            activeQuotaCoordinator?.removeUnlockObserver(id)
            quotaUnlockObserverID = nil
        }
        lastSendToPage = nil
        shallowTask?.cancel()
        shallowTask = nil
        readerExtractTimeoutTask?.cancel()
        readerExtractTimeoutTask = nil
        readerExtractTimeoutID = nil
        pendingReaderRequestID = nil
        pendingSpeechRequestID = nil
        cancelReaderTranslation()
        speech.stop()
        browserImmersion.close()
    }

    func sendLiveDomMode(
        _ targetMode: BrowserImmersionMode,
        sendToPage: @MainActor (String) -> Void
    ) {
        if let json = ImmersionBrowserBridgeCodec.encodeSetMode(
            mode: targetMode,
            sourceLanguage: knownLanguage,
            targetLanguage: targetLanguage,
            palette: Self.paletteColors())
        {
            sendToPage(json)
        }
    }

    private func requestReaderExtraction(sendToPage: @escaping @MainActor (String) -> Void) {
        let requestID = UUID().uuidString
        pendingReaderRequestID = requestID
        readerExtracting = true
        readerExtractTimeoutTask?.cancel()
        readerExtractTimeoutID = nil
        let timeout = readerExtractTimeout
        readerExtractTimeoutTask = Task { @MainActor [weak self] in
            do { try await Task.sleep(for: timeout) } catch { return }
            guard let self, self.pendingReaderRequestID == requestID else { return }
            self.applyReaderFallback(sendToPage: sendToPage)
        }
        if let json = ImmersionBrowserBridgeCodec.encodeExtractReader(requestId: requestID) {
            sendToPage(json)
        } else {
            applyReaderFallback(sendToPage: sendToPage)
        }
    }

    private func handleReaderArticle(
        _ article: BrowserReaderArticle,
        sendToPage: @escaping @MainActor (String) -> Void
    ) {
        guard let pending = pendingReaderRequestID,
            !article.requestId.isEmpty,
            article.requestId == pending
        else { return }
        pendingReaderRequestID = nil
        readerExtractTimeoutTask?.cancel()
        readerExtractTimeoutTask = nil
        readerExtractTimeoutID = nil
        readerExtracting = false

        switch ImmersionBrowserPolicy.resolveReaderArticle(article) {
        case .showReader(let resolved):
            rememberCachedArticle(resolved)
            mode = .reader
            readerArticle = resolved
            readerFallbackHint = nil
            visibleReaderParagraphIDs = []
            shallowTask?.cancel()
            shallowTask = nil
            sendLiveDomMode(.reader, sendToPage: sendToPage)
            startReaderTranslation(for: resolved)
        case .fallbackToShallow:
            applyReaderFallback(sendToPage: sendToPage)
        }
    }

    private func applyReaderFallback(sendToPage: @MainActor (String) -> Void) {
        pendingReaderRequestID = nil
        readerExtractTimeoutTask?.cancel()
        readerExtractTimeoutTask = nil
        readerExtractTimeoutID = nil
        readerExtracting = false
        readerArticle = nil
        mode = .shallow
        readerFallbackHint = String(localized: "Reader view isn’t available for this page. Showing Shallow mode.")
        sendLiveDomMode(.shallow, sendToPage: sendToPage)
    }

    func rememberCachedArticle(_ article: BrowserReaderArticle) {
        let key = currentURL.absoluteString
        if cachedArticlesByURL[key] == nil {
            cachedArticleOrder.append(key)
        }
        cachedArticlesByURL[key] = article
        while cachedArticleOrder.count > maxCachedArticles {
            let evicted = cachedArticleOrder.removeFirst()
            cachedArticlesByURL.removeValue(forKey: evicted)
        }
    }
}

/// Compiles and caches a `WKContentRuleList` blocking page subresource requests
/// (`fetch`, `XHR`, `<img>`, `<script>`, etc.) to loopback, RFC1918, link-local,
/// CGNAT, and `.local`/`.internal` destinations inside `ImmersionWKWebView`.
/// WebKit's Content Blocker regex engine forbids alternation (`|`) and grouped anchors,
/// so each private host pattern is emitted as a flat DFA-compatible rule.
@MainActor enum ImmersionBrowserContentRules {
    static let rulesIdentifier = "co.fallsoft.vipi.immersion-browser.private-network-block-v5"
    private static let cleartextPatterns = [
        "^http://",
        "^ws://"
    ]
    private static let schemePrefixes = [
        "^https?://",
        "^wss?://",
        "^https?://[^/?#]+@",
        "^wss?://[^/?#]+@"
    ]
    private static let privateHostPatterns: [String] = [
        // Localhost and private mDNS / internal / reserved suffixes (including trailing-dot FQDNs)
        "localhost[:/?#]",
        "localhost$",
        "localhost\\.[:/?#]",
        "localhost\\.$",
        "[^/?#]+\\.local[:/?#]",
        "[^/?#]+\\.local$",
        "[^/?#]+\\.local\\.[:/?#]",
        "[^/?#]+\\.local\\.$",
        "[^/?#]+\\.localdomain[:/?#]",
        "[^/?#]+\\.localdomain$",
        "[^/?#]+\\.localdomain\\.[:/?#]",
        "[^/?#]+\\.localdomain\\.$",
        "[^/?#]+\\.internal[:/?#]",
        "[^/?#]+\\.internal$",
        "[^/?#]+\\.internal\\.[:/?#]",
        "[^/?#]+\\.internal\\.$",
        "[^/?#]+\\.corp[:/?#]",
        "[^/?#]+\\.corp$",
        "[^/?#]+\\.corp\\.[:/?#]",
        "[^/?#]+\\.corp\\.$",
        "[^/?#]+\\.home[:/?#]",
        "[^/?#]+\\.home$",
        "[^/?#]+\\.home\\.[:/?#]",
        "[^/?#]+\\.home\\.$",
        "[^/?#]+\\.lan[:/?#]",
        "[^/?#]+\\.lan$",
        "[^/?#]+\\.lan\\.[:/?#]",
        "[^/?#]+\\.lan\\.$",
        "[^/?#]+\\.test[:/?#]",
        "[^/?#]+\\.test$",
        "[^/?#]+\\.test\\.[:/?#]",
        "[^/?#]+\\.test\\.$",
        "[^/?#]+\\.onion[:/?#]",
        "[^/?#]+\\.onion$",
        "[^/?#]+\\.onion\\.[:/?#]",
        "[^/?#]+\\.onion\\.$",
        "[^/?#]+\\.arpa[:/?#]",
        "[^/?#]+\\.arpa$",
        "[^/?#]+\\.arpa\\.[:/?#]",
        "[^/?#]+\\.arpa\\.$",
        "[^/?#]+\\.localhost[:/?#]",
        "[^/?#]+\\.localhost$",
        "[^/?#]+\\.localhost\\.[:/?#]",
        "[^/?#]+\\.localhost\\.$",
        // IPv4 loopback, RFC1918, link-local, CGNAT, documentation/benchmark/reserved/multicast, and unspecified
        "127\\.[0-9]+\\.[0-9]+\\.[0-9]+[:/?#]",
        "127\\.[0-9]+\\.[0-9]+\\.[0-9]+$",
        "10\\.[0-9]+\\.[0-9]+\\.[0-9]+[:/?#]",
        "10\\.[0-9]+\\.[0-9]+\\.[0-9]+$",
        "192\\.168\\.[0-9]+\\.[0-9]+[:/?#]",
        "192\\.168\\.[0-9]+\\.[0-9]+$",
        "192\\.0\\.0\\.[0-9]+[:/?#]",
        "192\\.0\\.0\\.[0-9]+$",
        "192\\.0\\.2\\.[0-9]+[:/?#]",
        "192\\.0\\.2\\.[0-9]+$",
        "192\\.88\\.99\\.[0-9]+[:/?#]",
        "192\\.88\\.99\\.[0-9]+$",
        "198\\.1[89]\\.[0-9]+\\.[0-9]+[:/?#]",
        "198\\.1[89]\\.[0-9]+\\.[0-9]+$",
        "198\\.51\\.100\\.[0-9]+[:/?#]",
        "198\\.51\\.100\\.[0-9]+$",
        "203\\.0\\.113\\.[0-9]+[:/?#]",
        "203\\.0\\.113\\.[0-9]+$",
        "169\\.254\\.[0-9]+\\.[0-9]+[:/?#]",
        "169\\.254\\.[0-9]+\\.[0-9]+$",
        "172\\.1[6-9]\\.[0-9]+\\.[0-9]+[:/?#]",
        "172\\.1[6-9]\\.[0-9]+\\.[0-9]+$",
        "172\\.2[0-9]\\.[0-9]+\\.[0-9]+[:/?#]",
        "172\\.2[0-9]\\.[0-9]+\\.[0-9]+$",
        "172\\.3[0-1]\\.[0-9]+\\.[0-9]+[:/?#]",
        "172\\.3[0-1]\\.[0-9]+\\.[0-9]+$",
        "100\\.6[4-9]\\.[0-9]+\\.[0-9]+[:/?#]",
        "100\\.6[4-9]\\.[0-9]+\\.[0-9]+$",
        "100\\.[7-9][0-9]\\.[0-9]+\\.[0-9]+[:/?#]",
        "100\\.[7-9][0-9]\\.[0-9]+\\.[0-9]+$",
        "100\\.1[0-1][0-9]\\.[0-9]+\\.[0-9]+[:/?#]",
        "100\\.1[0-1][0-9]\\.[0-9]+\\.[0-9]+$",
        "100\\.12[0-7]\\.[0-9]+\\.[0-9]+[:/?#]",
        "100\\.12[0-7]\\.[0-9]+\\.[0-9]+$",
        "22[4-9]\\.[0-9]+\\.[0-9]+\\.[0-9]+[:/?#]",
        "22[4-9]\\.[0-9]+\\.[0-9]+\\.[0-9]+$",
        "2[34][0-9]\\.[0-9]+\\.[0-9]+\\.[0-9]+[:/?#]",
        "2[34][0-9]\\.[0-9]+\\.[0-9]+\\.[0-9]+$",
        "25[0-5]\\.[0-9]+\\.[0-9]+\\.[0-9]+[:/?#]",
        "25[0-5]\\.[0-9]+\\.[0-9]+\\.[0-9]+$",
        "0\\.[0-9]+\\.[0-9]+\\.[0-9]+[:/?#]",
        "0\\.[0-9]+\\.[0-9]+\\.[0-9]+$",
        // IPv6 loopback, unspecified, link-local, site-local, unique-local, NAT64, multicast, and IPv4-mapped
        "\\[::1\\]",
        "\\[::\\]",
        "\\[fe[89ab][0-9a-f]:",
        "\\[fe[cdef][0-9a-f]:",
        "\\[fc[0-9a-f][0-9a-f]:",
        "\\[fd[0-9a-f][0-9a-f]:",
        "\\[ff[0-9a-f][0-9a-f]:",
        "\\[64:ff9b:",
        "\\[::ffff:"
    ]

    static let urlFilterPatterns: [String] =
        cleartextPatterns
        + schemePrefixes.flatMap { scheme in
            privateHostPatterns.map { scheme + $0 }
        }

    static var rulesJSON: String {
        let rules: [[String: Any]] = urlFilterPatterns.map { pattern in
            [
                "trigger": ["url-filter": pattern],
                "action": ["type": "block"]
            ]
        }
        guard let data = try? JSONSerialization.data(withJSONObject: rules),
            let text = String(data: data, encoding: .utf8)
        else { return "[]" }
        return text
    }

    private(set) static var cachedRuleList: WKContentRuleList?

    static func loadRuleList() async -> WKContentRuleList? {
        if let cachedRuleList { return cachedRuleList }
        guard let store = WKContentRuleListStore.default() else { return nil }
        do {
            let compiled = try await store.compileContentRuleList(
                forIdentifier: rulesIdentifier,
                encodedContentRuleList: rulesJSON)
            cachedRuleList = compiled
            return compiled
        } catch {
            return nil
        }
    }
}
