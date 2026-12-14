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

    func startReaderTranslation(for article: BrowserReaderArticle) {
        cancelReaderTranslation()
        readerTranslatedTitle = nil
        readerParagraphTranslations = [:]

        if !article.title.isEmpty, let cachedTitle = cachedReaderText(for: article.title) {
            readerTranslatedTitle = cachedTitle
        }
        for paragraph in article.paragraphs {
            if let cached = cachedReaderText(for: paragraph.text) {
                readerParagraphTranslations[paragraph.id] = cached
            } else if readerQueuedIDs.insert(paragraph.id).inserted {
                readerQueue.append(paragraph)
            }
        }
        launchReaderQueueWorker(for: article)
    }

    func launchReaderQueueWorker(for article: BrowserReaderArticle) {
        guard knownLanguage != targetLanguage else { return }
        let pair = TranslationPair(source: knownLanguage, target: targetLanguage)
        guard pair.valid else { return }
        let needsTitle = !article.title.isEmpty && readerTranslatedTitle == nil
        guard needsTitle || !readerQueue.isEmpty else { return }

        readerTask?.cancel()
        readerTask = Task { @MainActor [weak self] in
            guard let self else { return }
            defer {
                self.isReaderTranslating = false
                self.readerTask = nil
            }
            let status = await self.browserImmersion.modelStatus(pair)
            guard !Task.isCancelled else { return }
            guard status == .installed else {
                self.modelNotReady = true
                return
            }
            self.modelNotReady = false
            self.isReaderTranslating = true

            if !article.title.isEmpty && self.readerTranslatedTitle == nil {
                if let translated = await self.translateReaderText(article.title, pair: pair),
                    !Task.isCancelled, self.readerArticle?.requestId == article.requestId
                {
                    self.rememberReaderText(source: article.title, translation: translated)
                    self.readerTranslatedTitle = translated
                }
            }

            while !Task.isCancelled, self.readerArticle?.requestId == article.requestId, !self.readerQueue.isEmpty {
                let paragraph = self.readerQueue.removeFirst()
                self.readerQueuedIDs.remove(paragraph.id)
                if self.readerParagraphTranslations[paragraph.id] != nil { continue }
                if let cached = self.cachedReaderText(for: paragraph.text) {
                    self.readerParagraphTranslations[paragraph.id] = cached
                    continue
                }
                if let translated = await self.translateReaderText(paragraph.text, pair: pair),
                    !Task.isCancelled, self.readerArticle?.requestId == article.requestId
                {
                    self.rememberReaderText(source: paragraph.text, translation: translated)
                    self.readerParagraphTranslations[paragraph.id] = translated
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

        let spacedBoosts = parentImmersion.spacedCandidateBoosts(source: knownLanguage, target: targetLanguage)
        var results: [BrowserTranslatedSegment] = []
        results.reserveCapacity(segments.count)
        for segment in segments {
            guard !Task.isCancelled else { break }
            let cacheKey = "shallow|\(knownLanguage)|\(targetLanguage)|\(segment.text)"
            if let cached = shallowSegmentCache[cacheKey] {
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
            results.append(item)
        }
        return results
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
                translatedChunks.append(output.isEmpty ? chunk : output)
            } catch {
                translatedChunks.append(chunk)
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
            } else if let vaultWord = try? parentImmersion.introducedWords.word(
                source: knownLanguage, target: targetLanguage, key: tok.key)
            {
                sessionVocabulary[tok.key] = vaultWord.translation
                replacements[tok.key] = vaultWord.translation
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

    private func readerCacheKey(for text: String) -> String {
        "\(knownLanguage)|\(targetLanguage)|\(text)"
    }

    private func cachedReaderText(for text: String) -> String? {
        readerTextCache[readerCacheKey(for: text)]
    }

    private func rememberReaderText(source: String, translation: String) {
        let key = readerCacheKey(for: source)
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
