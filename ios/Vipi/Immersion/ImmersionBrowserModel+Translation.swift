import Foundation
import VipiCore

extension ImmersionBrowserModel {
    func cancelReaderTranslation() {
        readerTask?.cancel()
        readerTask = nil
        readerQueue = []
        readerQueuedIDs = []
        isReaderTranslating = false
    }

    enum ReaderLanguageRoute: Equatable, Sendable {
        case translate(TranslationPair)
        case preserveOriginal
    }

    static func resolveReaderLanguageRoute(
        detectedLanguage: String?,
        knownLanguage: String,
        targetLanguage: String
    ) -> ReaderLanguageRoute {
        let known = LocalLanguageCatalog.canonicalCode(knownLanguage)
        let target = LocalLanguageCatalog.canonicalCode(targetLanguage)
        let detected = detectedLanguage.map { LocalLanguageCatalog.canonicalCode($0) }
        guard let detected, !detected.isEmpty else {
            let fallback = TranslationPair(source: known, target: target)
            return fallback.valid ? .translate(fallback) : .preserveOriginal
        }
        if detected == target {
            return .preserveOriginal
        }
        let pair = TranslationPair(source: detected, target: target)
        return pair.valid ? .translate(pair) : .preserveOriginal
    }

    func startReaderTranslation(for article: BrowserReaderArticle) {
        cancelReaderTranslation()
        readerTranslatedTitle = nil
        readerParagraphTranslations = [:]

        if !article.title.isEmpty,
            let cachedTitle = cachedReaderText(for: article.title, source: knownLanguage)
        {
            readerTranslatedTitle = cachedTitle
        }
        for paragraph in article.paragraphs {
            if let cached = cachedReaderText(for: paragraph.text, source: knownLanguage) {
                readerParagraphTranslations[paragraph.id] = cached
            } else if readerQueuedIDs.insert(paragraph.id).inserted {
                readerQueue.append(paragraph)
            }
        }
        launchReaderQueueWorker(for: article)
    }

    func launchReaderQueueWorker(for article: BrowserReaderArticle) {
        guard knownLanguage != targetLanguage else { return }
        let defaultPair = TranslationPair(source: knownLanguage, target: targetLanguage)
        guard defaultPair.valid else { return }
        let needsTitle = !article.title.isEmpty && readerTranslatedTitle == nil
        guard needsTitle || !readerQueue.isEmpty else { return }

        readerTask?.cancel()
        readerTask = Task { @MainActor [weak self] in
            guard let self else { return }
            defer {
                self.isReaderTranslating = false
                self.readerTask = nil
            }
            var statusCache: [TranslationPair: LocalLanguageAvailability] = [:]
            let defaultStatus = await self.browserImmersion.modelStatus(defaultPair)
            statusCache[defaultPair] = defaultStatus
            guard !Task.isCancelled else { return }
            self.modelNotReady = (defaultStatus != .installed)
            let pageQuotaID = self.activeQuotaCoordinator?.browserPageItemId(for: self.currentURL)
            if defaultStatus == .installed, let quota = self.activeQuotaCoordinator, let pageQuotaID {
                let decision = quota.preCheckBeforeTranslation(
                    event: .browserPageImmersion,
                    itemId: pageQuotaID,
                    isExplicitUserIntent: true,
                    hostTarget: .browser
                )
                if decision.outcome == .silentPause || decision.outcome == .openPrefetchedCheckout {
                    self.isQuotaPaused = true
                    return
                }
            }
            self.isQuotaPaused = false
            self.isReaderTranslating = true
            var committedPageQuota = false
            defer {
                if !committedPageQuota, let pageQuotaID {
                    self.activeQuotaCoordinator?.releasePendingImmersion(itemId: pageQuotaID)
                }
            }

            if !article.title.isEmpty && self.readerTranslatedTitle == nil {
                if let translated = await self.resolveAndTranslateReaderText(
                    article.title, defaultPair: defaultPair, statusCache: &statusCache),
                    !Task.isCancelled, self.readerArticle?.requestId == article.requestId
                {
                    self.readerTranslatedTitle = translated
                    if !committedPageQuota, let quota = self.activeQuotaCoordinator, let pageQuotaID {
                        committedPageQuota = true
                        _ = quota.commitSuccessfulImmersion(
                            event: .browserPageImmersion, itemId: pageQuotaID, isExplicitUserIntent: true)
                    }
                }
            }

            while !Task.isCancelled, self.readerArticle?.requestId == article.requestId, !self.readerQueue.isEmpty {
                let paragraph = self.readerQueue.removeFirst()
                self.readerQueuedIDs.remove(paragraph.id)
                if self.readerParagraphTranslations[paragraph.id] != nil { continue }
                if let translated = await self.resolveAndTranslateReaderText(
                    paragraph.text, defaultPair: defaultPair, statusCache: &statusCache),
                    !Task.isCancelled, self.readerArticle?.requestId == article.requestId
                {
                    self.readerParagraphTranslations[paragraph.id] = translated
                    if !committedPageQuota, let quota = self.activeQuotaCoordinator, let pageQuotaID {
                        committedPageQuota = true
                        _ = quota.commitSuccessfulImmersion(
                            event: .browserPageImmersion, itemId: pageQuotaID, isExplicitUserIntent: true)
                    }
                }
            }
        }
    }

    func translateShallowBatch(segments: [BrowserSegment]) async -> [BrowserTranslatedSegment] {
        guard knownLanguage != targetLanguage, !segments.isEmpty else {
            return segments.map {
                BrowserTranslatedSegment(id: $0.id, originalText: $0.text, immersedText: $0.text)
            }
        }
        let pair = TranslationPair(source: knownLanguage, target: targetLanguage)
        guard pair.valid else {
            return segments.map {
                BrowserTranslatedSegment(id: $0.id, originalText: $0.text, immersedText: $0.text)
            }
        }
        let status = await browserImmersion.modelStatus(pair)
        guard status == .installed else {
            modelNotReady = true
            return segments.map {
                BrowserTranslatedSegment(id: $0.id, originalText: $0.text, immersedText: $0.text)
            }
        }
        modelNotReady = false
        let pageQuotaID = activeQuotaCoordinator?.browserPageItemId(for: currentURL)
        if let quota = activeQuotaCoordinator, let pageQuotaID {
            let decision = quota.preCheckBeforeTranslation(
                event: .browserPageImmersion,
                itemId: pageQuotaID,
                isExplicitUserIntent: true,
                hostTarget: .browser
            )
            if decision.outcome == .silentPause || decision.outcome == .openPrefetchedCheckout {
                isQuotaPaused = true
                return segments.map {
                    BrowserTranslatedSegment(id: $0.id, originalText: $0.text, immersedText: $0.text)
                }
            }
        }
        isQuotaPaused = false
        var committedPageQuota = false
        defer {
            if !committedPageQuota, let pageQuotaID {
                activeQuotaCoordinator?.releasePendingImmersion(itemId: pageQuotaID)
            }
        }

        // Never feed private E2EE chat spaced-exposure history into live webpage DOM rewriting
        // so untrusted page scripts cannot probe personal chat vocabulary via MutationObserver.
        let spacedBoosts: [String: Double] = [:]
        var results: [BrowserTranslatedSegment] = []
        results.reserveCapacity(segments.count)
        var anyHighlighted = false
        for segment in segments {
            guard !Task.isCancelled else { break }
            let cacheKey = "shallow|\(knownLanguage)|\(targetLanguage)|\(segment.text)"
            if let cached = shallowSegmentCache[cacheKey] {
                recordShallowHighlights(from: cached)
                if !cached.highlights.isEmpty { anyHighlighted = true }
                results.append(
                    BrowserTranslatedSegment(
                        id: segment.id,
                        originalText: cached.originalText,
                        immersedText: cached.immersedText,
                        highlights: cached.highlights))
                continue
            }
            let item = await translateShallow(segment: segment, pair: pair, spacedBoosts: spacedBoosts)
            rememberShallowCache(key: cacheKey, value: item)
            recordShallowHighlights(from: item)
            if !item.highlights.isEmpty { anyHighlighted = true }
            results.append(item)
        }
        if anyHighlighted, let quota = activeQuotaCoordinator, let pageQuotaID {
            committedPageQuota = true
            _ = quota.commitSuccessfulImmersion(
                event: .browserPageImmersion, itemId: pageQuotaID, isExplicitUserIntent: true)
        }
        return results
    }

    /// Evaluates inside WKWebView's isolated `.defaultClient` world to extract ONLY visible
    /// translated target-language spans in Shallow mode (`CSS.highlights` `vipi-shallow-word`
    /// or `.vipi-immersed-word` elements), never untranslated native DOM paragraphs.
    static func shallowSpeechExtractionScript(requestId: String) -> String {
        let escapedID =
            requestId
            .replacingOccurrences(of: "\\", with: "\\\\")
            .replacingOccurrences(of: "\"", with: "\\\"")
        return """
            (function(){
              var vh = window.innerHeight || document.documentElement.clientHeight || 800;
              var items = [];
              var seen = new Set();
              if (typeof CSS !== "undefined" && CSS.highlights && CSS.highlights.get) {
                var hl = CSS.highlights.get("vipi-shallow-word");
                if (hl && hl.forEach) {
                  hl.forEach(function(r) {
                    try {
                      var rect = r.getBoundingClientRect();
                      if (!rect || rect.height <= 0 || rect.bottom <= 0 || rect.top >= vh) return;
                      var t = (r.toString() || "").trim();
                      if (!t) return;
                      var k = Math.round(rect.top) + ":" + Math.round(rect.left) + ":" + t;
                      if (seen.has(k)) return;
                      seen.add(k);
                      items.push({ top: rect.top, left: rect.left, text: t });
                    } catch (_) {}
                  });
                }
              }
              if (items.length === 0) {
                var nodes = document.querySelectorAll(".vipi-immersed-word");
                for (var i = 0; i < nodes.length; i++) {
                  var el = nodes[i];
                  var rect = el.getBoundingClientRect();
                  if (!rect || rect.height <= 0 || rect.bottom <= 0 || rect.top >= vh) continue;
                  var t = (el.textContent || "").trim();
                  if (!t) continue;
                  var k = Math.round(rect.top) + ":" + Math.round(rect.left) + ":" + t;
                  if (seen.has(k)) continue;
                  seen.add(k);
                  items.push({ top: rect.top, left: rect.left, text: t });
                }
              }
              items.sort(function(a, b) {
                return Math.abs(a.top - b.top) > 4 ? a.top - b.top : a.left - b.left;
              });
              var payloadText = items.length > 0 ? "\\u001F" + items.map(function(c){ return c.text; }).join("\\u001F") : "";
              if (window.webkit && window.webkit.messageHandlers && window.webkit.messageHandlers.vipiImmersion) {
                window.webkit.messageHandlers.vipiImmersion.postMessage(JSON.stringify({
                  type: "speechText",
                  requestId: "\(escapedID)",
                  text: payloadText,
                  segmentCount: items.length
                }));
              }
            })();
            """
    }

    /// Isolates ONLY translated target-language spans for Shallow browser speech playback,
    /// ensuring untranslated native-language DOM text is never fed into target-language TTS.
    func extractShallowTargetSpans(from rawVisibleText: String) -> [(text: String, language: String)] {
        guard !rawVisibleText.isEmpty else { return [] }
        let maxChars = ImmersionBrowserPolicy.defaultSpeechMaxChars
        var spans: [(text: String, language: String)] = []
        var totalChars = 0

        if rawVisibleText.hasPrefix(Self.shallowSpanDelimiter) {
            let parts = rawVisibleText.dropFirst().split(
                separator: Character(Self.shallowSpanDelimiter), omittingEmptySubsequences: true)
            for part in parts {
                let cleaned = part.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !cleaned.isEmpty else { continue }
                guard totalChars + cleaned.count <= maxChars else { break }
                spans.append((cleaned, targetLanguage))
                totalChars += cleaned.count
            }
            return spans
        }

        // Fallback when raw mixed-language DOM text arrives: extract only recorded translated
        // target-language highlights on word boundaries in exact reading order.
        var knownTargets = shallowTranslatedHighlights
        for value in sessionVocabulary.values {
            let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
            if !trimmed.isEmpty, !shallowTranslatedHighlightKeys.contains(trimmed.lowercased()) {
                knownTargets.append(trimmed)
            }
        }
        let sortedTargets = Array(Set(knownTargets)).sorted { $0.utf16.count > $1.utf16.count }
        guard !sortedTargets.isEmpty else { return [] }

        let nsText = rawVisibleText as NSString
        let unspaced = ["ja", "zh", "th"].contains(PronunciationTextNormalizer.canonicalizeLanguage(targetLanguage))
        var matches: [(range: NSRange, text: String)] = []
        var occupied: [NSRange] = []

        for target in sortedTargets {
            var searchStart = 0
            while searchStart < nsText.length {
                let searchRange = NSRange(location: searchStart, length: nsText.length - searchStart)
                let found = nsText.range(
                    of: target, options: [.caseInsensitive, .diacriticInsensitive], range: searchRange)
                guard found.location != NSNotFound else { break }
                searchStart = NSMaxRange(found)
                let overlaps = occupied.contains { NSIntersectionRange($0, found).length > 0 }
                guard !overlaps else { continue }
                let matchedText = nsText.substring(with: found)
                let matchedNorm = PronunciationTextNormalizer.normalize(matchedText, language: targetLanguage)
                let targetNorm = PronunciationTextNormalizer.normalize(target, language: targetLanguage)
                guard matchedNorm == targetNorm else { continue }
                if !unspaced && !Self.hasWordBoundaries(found, in: nsText) {
                    continue
                }
                occupied.append(found)
                matches.append((found, matchedText))
            }
        }

        matches.sort { $0.range.location < $1.range.location }
        for item in matches {
            guard totalChars + item.text.count <= maxChars else { break }
            spans.append((item.text, targetLanguage))
            totalChars += item.text.count
        }
        return spans
    }

    private func recordShallowHighlights(from segment: BrowserTranslatedSegment) {
        guard !segment.highlights.isEmpty else { return }
        let ns = segment.immersedText as NSString
        for span in segment.highlights {
            guard span.start >= 0, span.end > span.start, span.end <= ns.length else { continue }
            let word = ns.substring(with: NSRange(location: span.start, length: span.end - span.start))
                .trimmingCharacters(in: .whitespacesAndNewlines)
            guard !word.isEmpty else { continue }
            let key = word.lowercased()
            if shallowTranslatedHighlightKeys.insert(key).inserted {
                shallowTranslatedHighlights.append(word)
            }
        }
    }

    private static func hasWordBoundaries(_ range: NSRange, in text: NSString) -> Bool {
        func isWordChar(at utf16Index: Int) -> Bool {
            guard utf16Index >= 0, utf16Index < text.length else { return false }
            let unit = text.character(at: utf16Index)
            guard let scalar = Unicode.Scalar(unit) else { return false }
            return CharacterSet.alphanumerics.contains(scalar)
        }
        let beforeOK = range.location == 0 || !isWordChar(at: range.location - 1)
        let afterIdx = NSMaxRange(range)
        let afterOK = afterIdx >= text.length || !isWordChar(at: afterIdx)
        return beforeOK && afterOK
    }

    private func resolveAndTranslateReaderText(
        _ text: String,
        defaultPair: TranslationPair,
        statusCache: inout [TranslationPair: LocalLanguageAvailability]
    ) async -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let detected: String?
        do {
            detected = try await Task.detached(priority: .userInitiated) {
                try MessageLanguage.identifySync(trimmed)
            }.value
        } catch is CancellationError {
            return nil
        } catch {
            detected = nil
        }
        guard !Task.isCancelled else { return nil }
        guard
            case .translate(let effectivePair) = Self.resolveReaderLanguageRoute(
                detectedLanguage: detected,
                knownLanguage: defaultPair.source,
                targetLanguage: defaultPair.target)
        else {
            return nil
        }
        if let cached = cachedReaderText(for: text, source: effectivePair.source) {
            return cached
        }
        let status: LocalLanguageAvailability
        if let cachedStatus = statusCache[effectivePair] {
            status = cachedStatus
        } else {
            let fetched = await browserImmersion.modelStatus(effectivePair)
            statusCache[effectivePair] = fetched
            status = fetched
        }
        guard !Task.isCancelled, status == .installed else { return nil }
        guard let translated = await translateReaderText(text, pair: effectivePair) else { return nil }
        rememberReaderText(source: text, pairSource: effectivePair.source, translation: translated)
        return translated
    }

    private func translateReaderText(_ text: String, pair: TranslationPair) async -> String? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        let chunks = splitLongReaderText(trimmed, maxChunkChars: 1600)
        var translatedChunks: [String] = []
        translatedChunks.reserveCapacity(chunks.count)
        for chunk in chunks {
            guard !Task.isCancelled else { return nil }
            do {
                let output = try await browserImmersion.enqueue(
                    chunk,
                    pair: pair,
                    epoch: browserImmersion.epoch,
                    timeout: .seconds(8),
                    priority: true
                ).trimmingCharacters(in: .whitespacesAndNewlines)
                guard !output.isEmpty else { return nil }
                translatedChunks.append(output)
            } catch {
                return nil
            }
        }
        let joined = translatedChunks.joined(separator: " ")
        return joined.isEmpty ? nil : joined
    }

    private func splitLongReaderText(_ text: String, maxChunkChars: Int) -> [String] {
        guard text.count > maxChunkChars else { return [text] }
        var chunks: [String] = []
        var remaining = text[...]
        while remaining.count > maxChunkChars {
            let limit = remaining.index(remaining.startIndex, offsetBy: maxChunkChars)
            let slice = remaining[..<limit]
            let splitIndex =
                slice.lastIndex(where: { ".!?。！？".contains($0) }).map { remaining.index(after: $0) }
                ?? slice.lastIndex(where: { $0.isWhitespace })
                ?? limit
            let part = String(remaining[..<splitIndex]).trimmingCharacters(in: .whitespacesAndNewlines)
            if !part.isEmpty { chunks.append(part) }
            remaining = remaining[splitIndex...].drop(while: { $0.isWhitespace })
        }
        let tail = String(remaining).trimmingCharacters(in: .whitespacesAndNewlines)
        if !tail.isEmpty { chunks.append(tail) }
        return chunks.isEmpty ? [text] : chunks
    }

    private func translateShallow(
        segment: BrowserSegment,
        pair: TranslationPair,
        spacedBoosts: [String: Double]
    ) async -> BrowserTranslatedSegment {
        let tokens = IncrementalWords.tokens(segment.text, language: knownLanguage)
        guard !tokens.isEmpty else {
            return BrowserTranslatedSegment(id: segment.id, originalText: segment.text, immersedText: segment.text)
        }

        var replacements: [String: String] = [:]
        var unknown: [IncrementalWords.Token] = []
        for tok in tokens where replacements[tok.key] == nil {
            if let sessionWord = sessionVocabulary[tok.key] {
                replacements[tok.key] = sessionWord
            } else {
                unknown.append(tok)
            }
        }

        if !unknown.isEmpty {
            let candidates = IncrementalWords.candidates(unknown, messageID: segment.id, spacedBoosts: spacedBoosts)
            for candidate in candidates {
                guard !Task.isCancelled else { break }
                if let translated = try? await browserImmersion.enqueue(
                    candidate.text,
                    pair: pair,
                    epoch: browserImmersion.epoch,
                    timeout: .seconds(5),
                    priority: true
                ).trimmingCharacters(in: .whitespacesAndNewlines),
                    !translated.isEmpty,
                    IncrementalWords.normalized(translated, language: knownLanguage) != candidate.key
                {
                    sessionVocabulary[candidate.key] = translated
                    replacements[candidate.key] = translated
                    break
                }
            }
        }

        let ns = segment.text as NSString
        var cursor = 0
        var composed = ""
        var highlights: [BrowserHighlightSpan] = []
        for tok in tokens {
            guard let replacement = replacements[tok.key], tok.range.location >= cursor else { continue }
            let prefix = ns.substring(with: NSRange(location: cursor, length: tok.range.location - cursor))
            composed += prefix
            let start = composed.utf16.count
            composed += replacement
            let end = composed.utf16.count
            highlights.append(BrowserHighlightSpan(start: start, end: end))
            cursor = NSMaxRange(tok.range)
        }
        guard !highlights.isEmpty else {
            return BrowserTranslatedSegment(id: segment.id, originalText: segment.text, immersedText: segment.text)
        }
        if cursor < ns.length {
            composed += ns.substring(from: cursor)
        }
        return BrowserTranslatedSegment(
            id: segment.id,
            originalText: segment.text,
            immersedText: composed,
            highlights: highlights)
    }

    private func readerCacheKey(for text: String, source: String) -> String {
        "\(LocalLanguageCatalog.canonicalCode(source))|\(targetLanguage)|\(text)"
    }

    private func cachedReaderText(for text: String, source: String) -> String? {
        readerTextCache[readerCacheKey(for: text, source: source)]
    }

    private func rememberReaderText(source: String, pairSource: String, translation: String) {
        let key = readerCacheKey(for: source, source: pairSource)
        if readerTextCache[key] == nil {
            readerCacheOrder.append(key)
        }
        readerTextCache[key] = translation
        while readerCacheOrder.count > maxReaderCacheEntries {
            let evicted = readerCacheOrder.removeFirst()
            readerTextCache.removeValue(forKey: evicted)
        }
    }

    private func rememberShallowCache(key: String, value: BrowserTranslatedSegment) {
        if shallowSegmentCache[key] == nil {
            shallowCacheOrder.append(key)
        }
        shallowSegmentCache[key] = value
        while shallowCacheOrder.count > maxShallowCacheEntries {
            let evicted = shallowCacheOrder.removeFirst()
            shallowSegmentCache.removeValue(forKey: evicted)
        }
    }
}
