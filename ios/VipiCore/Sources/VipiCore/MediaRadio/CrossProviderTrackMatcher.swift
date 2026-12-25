import Foundation

/// Trigger event for cross-provider resolution (`onMessageReceipt` MUST emit `0` network calls).
public enum ResolutionTrigger: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case onMessageReceipt = "on_message_receipt"
    case onUserTap = "on_user_tap"

    public static func fromWire(_ raw: String?) -> ResolutionTrigger? {
        guard let raw else { return nil }
        return ResolutionTrigger(rawValue: raw)
    }
}

/// Strategy decided by `CrossProviderTrackMatcher.planLazyResolution` (`Layer 4`).
public enum LazyResolutionStrategy: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case noNetworkOnReceipt = "no_network_on_receipt"
    case youtubeSeparateQueue = "youtube_separate_queue"
    case openOriginalLink = "open_original_link"
    case sameProviderDirect = "same_provider_direct"
    case cacheHit = "cache_hit"
    case isrcWithFuzzyFallback = "isrc_with_fuzzy_fallback"
    case fuzzySearchOnly = "fuzzy_search_only"
    case hydrateSourceThenResolve = "hydrate_source_then_resolve"
}

/// Planned lazy resolution action proving `0` external network calls on passive message receipt.
public struct LazyResolutionPlan: Equatable, Hashable, Sendable {
    public let strategy: LazyResolutionStrategy
    public let estimatedMaxNetworkCalls: Int
    public let hydrateSourceViaKeylessEndpoint: Bool
    public let normalizedIsrcQuery: String?
    public let resolvedTrackId: String?

    public init(
        strategy: LazyResolutionStrategy,
        estimatedMaxNetworkCalls: Int,
        hydrateSourceViaKeylessEndpoint: Bool,
        normalizedIsrcQuery: String?,
        resolvedTrackId: String?
    ) {
        self.strategy = strategy
        self.estimatedMaxNetworkCalls = estimatedMaxNetworkCalls
        self.hydrateSourceViaKeylessEndpoint = hydrateSourceViaKeylessEndpoint
        self.normalizedIsrcQuery = normalizedIsrcQuery
        self.resolvedTrackId = resolvedTrackId
    }
}

/// Protected version qualifiers whose presence MUST match between source and candidate (`Layer 4`).
public enum TrackVersionQualifier: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case live = "live"
    case karaoke = "karaoke"
    case remix = "remix"
    case spedUp = "sped_up"
    case slowed = "slowed"
    case cover = "cover"
    case instrumental = "instrumental"
}

/// Descriptor for either the source track or a target-catalog candidate track (`Layer 4`).
public struct TrackMatchDescriptor: Codable, Equatable, Hashable, Sendable {
    public let trackId: String
    public let isrc: String?
    public let title: String
    public let artist: String
    public let durationMs: Int64?

    public init(
        trackId: String,
        isrc: String? = nil,
        title: String,
        artist: String,
        durationMs: Int64? = nil
    ) {
        self.trackId = trackId
        self.isrc = isrc
        self.title = title
        self.artist = artist
        self.durationMs = durationMs
    }
}

/// How a cross-provider catalog track was matched.
public enum TrackMatchMethod: String, Codable, Equatable, Hashable, CaseIterable, Sendable {
    case exactIsrc = "exact_isrc"
    case fuzzyMetadata = "fuzzy_metadata"
}

/// Successful cross-provider match result or diagnostic rejection summary.
public struct TrackMatchOutcome: Equatable, Hashable, Sendable {
    public let matchedTrackId: String?
    public let method: TrackMatchMethod?
    public let durationDeltaMs: Int64?
    public let detectedSourceQualifiers: Set<TrackVersionQualifier>

    public init(
        matchedTrackId: String?,
        method: TrackMatchMethod?,
        durationDeltaMs: Int64?,
        detectedSourceQualifiers: Set<TrackVersionQualifier>
    ) {
        self.matchedTrackId = matchedTrackId
        self.method = method
        self.durationDeltaMs = durationDeltaMs
        self.detectedSourceQualifiers = detectedSourceQualifiers
    }
}

/// Pure Layer 4 cross-provider (`Apple Music ↔ Spotify`) lazy resolution planner and deterministic
/// ISRC + fuzzy track matcher.
public enum CrossProviderTrackMatcher: Sendable {
    public static let durationToleranceMs: Int64 = 3_000
    private static let artistStopwords: Set<String> = ["feat", "ft", "featuring", "with", "and", "x", "vs"]
    private static let clauseConnectors: Set<String> = ["version", "edit", "mix", "at", "on", "in", "from", "and"]
    private static let benignEditionWords: Set<String> = [
        "remaster", "remastered", "explicit", "clean", "deluxe", "edition", "mono", "stereo",
        "single", "album", "original"
    ]

    /// Normalizes an ISRC string to uppercase 12-char `[A-Z0-9]{12}` (stripping `-` and spaces).
    public static func normalizeIsrc(_ raw: String?) -> String? {
        guard let raw else { return nil }
        var out = ""
        out.reserveCapacity(12)
        for scalar in raw.unicodeScalars {
            if scalar == "-" || CharacterSet.whitespacesAndNewlines.contains(scalar) { continue }
            let v = scalar.value
            if (65...90).contains(v) || (48...57).contains(v) {
                out.unicodeScalars.append(scalar)
            } else if (97...122).contains(v), let upper = Unicode.Scalar(v - 32) {
                out.unicodeScalars.append(upper)
            } else {
                return nil
            }
        }
        return out.utf8.count == 12 ? out : nil
    }

    public static func planLazyResolution(
        trigger: ResolutionTrigger,
        receiverProvider: MusicProviderPreference,
        link: ExtractedMediaLink,
        e2eeMetadata: E2eeTrackMetadata? = nil,
        cachedTargetTrackId: String? = nil
    ) -> LazyResolutionPlan {
        if trigger == .onMessageReceipt { return zeroCallPlan(.noNetworkOnReceipt, resolvedId: nil) }
        if link.provider == .youtube {
            return zeroCallPlan(.youtubeSeparateQueue, resolvedId: link.providerTrackId)
        }
        if receiverProvider == .none { return zeroCallPlan(.openOriginalLink, resolvedId: nil) }
        let sameProvider =
            (receiverProvider == .spotify && link.provider == .spotify)
            || (receiverProvider == .appleMusic && link.provider == .appleMusic)
        if sameProvider {
            return zeroCallPlan(.sameProviderDirect, resolvedId: link.providerTrackId)
        }
        if let cached = cachedTargetTrackId?.trimmingCharacters(in: .whitespacesAndNewlines), !cached.isEmpty {
            return zeroCallPlan(.cacheHit, resolvedId: cached)
        }

        let cleanMeta = e2eeMetadata?.sanitized()
        if let normIsrc = cleanMeta?.isrc {
            return LazyResolutionPlan(
                strategy: .isrcWithFuzzyFallback,
                estimatedMaxNetworkCalls: 2,
                hydrateSourceViaKeylessEndpoint: false,
                normalizedIsrcQuery: normIsrc,
                resolvedTrackId: nil
            )
        }
        if let title = cleanMeta?.title, !title.isEmpty, let artist = cleanMeta?.artist, !artist.isEmpty {
            return LazyResolutionPlan(
                strategy: .fuzzySearchOnly,
                estimatedMaxNetworkCalls: 1,
                hydrateSourceViaKeylessEndpoint: false,
                normalizedIsrcQuery: nil,
                resolvedTrackId: nil
            )
        }
        return LazyResolutionPlan(
            strategy: .hydrateSourceThenResolve,
            estimatedMaxNetworkCalls: 2,
            hydrateSourceViaKeylessEndpoint: true,
            normalizedIsrcQuery: nil,
            resolvedTrackId: nil
        )
    }

    private static func zeroCallPlan(
        _ strategy: LazyResolutionStrategy,
        resolvedId: String?
    ) -> LazyResolutionPlan {
        LazyResolutionPlan(
            strategy: strategy,
            estimatedMaxNetworkCalls: 0,
            hydrateSourceViaKeylessEndpoint: false,
            normalizedIsrcQuery: nil,
            resolvedTrackId: resolvedId
        )
    }

    public static func matchBestCandidate(
        source: TrackMatchDescriptor,
        candidates: [TrackMatchDescriptor]
    ) -> TrackMatchOutcome {
        let analyzedSource = analyzeTrack(source)
        guard !candidates.isEmpty else {
            return emptyOutcome(qualifiers: analyzedSource.qualifiers)
        }
        if let srcIsrc = analyzedSource.normalizedIsrc {
            let isrcMatches = candidates.map(analyzeTrack).filter { $0.normalizedIsrc == srcIsrc }
            if let winner = isrcMatches.min(by: { lhs, rhs in
                let d1 = durationDeltaOrMax(analyzedSource.durationMs, lhs.durationMs)
                let d2 = durationDeltaOrMax(analyzedSource.durationMs, rhs.durationMs)
                if d1 != d2 { return d1 < d2 }
                return ThreadMediaQueueEngine.compareUnicodeScalars(lhs.trackId, rhs.trackId) < 0
            }) {
                return TrackMatchOutcome(
                    matchedTrackId: winner.trackId,
                    method: .exactIsrc,
                    durationDeltaMs: computeDelta(analyzedSource.durationMs, winner.durationMs),
                    detectedSourceQualifiers: analyzedSource.qualifiers
                )
            }
        }
        if analyzedSource.coreTitle.isEmpty || analyzedSource.allArtistTokens.isEmpty {
            return emptyOutcome(qualifiers: analyzedSource.qualifiers)
        }

        var bestCandidate: AnalyzedTrack?
        var bestArtistTier = -1
        var bestDelta = Int64.max

        for rawCandidate in candidates {
            let candidate = analyzeTrack(rawCandidate)
            if candidate.qualifiers != analyzedSource.qualifiers || candidate.coreTitle != analyzedSource.coreTitle {
                continue
            }
            let delta: Int64
            if let srcDur = analyzedSource.durationMs {
                guard let candDur = candidate.durationMs else { continue }
                delta = abs(srcDur - candDur)
                if delta > durationToleranceMs { continue }
            } else {
                delta = 0
            }
            let artistTier = scoreArtistOverlap(source: analyzedSource, candidate: candidate)
            if artistTier <= 0 { continue }

            let isBetter: Bool
            if artistTier != bestArtistTier {
                isBetter = artistTier > bestArtistTier
            } else if delta != bestDelta {
                isBetter = delta < bestDelta
            } else if let currentBest = bestCandidate {
                isBetter = ThreadMediaQueueEngine.compareUnicodeScalars(candidate.trackId, currentBest.trackId) < 0
            } else {
                isBetter = true
            }
            if isBetter {
                bestCandidate = candidate
                bestArtistTier = artistTier
                bestDelta = delta
            }
        }
        guard let bestCandidate else {
            return emptyOutcome(qualifiers: analyzedSource.qualifiers)
        }
        return TrackMatchOutcome(
            matchedTrackId: bestCandidate.trackId,
            method: .fuzzyMetadata,
            durationDeltaMs: computeDelta(analyzedSource.durationMs, bestCandidate.durationMs),
            detectedSourceQualifiers: analyzedSource.qualifiers
        )
    }

    /// Unicode NFKC + Latin diacritic fold + lowercase matching Kotlin `foldUnicodeText` identically.
    public static func foldUnicodeText(_ raw: String) -> String {
        guard !raw.isEmpty else { return "" }
        let nfd = raw.precomposedStringWithCompatibilityMapping.decomposedStringWithCanonicalMapping
        var stripped = ""
        stripped.reserveCapacity(nfd.count)
        for scalar in nfd.unicodeScalars where !isCombiningLatinDiacritic(scalar.value) {
            let lower = String(scalar).lowercased()
            switch lower {
            case "ß": stripped += "ss"
            case "æ": stripped += "ae"
            case "œ": stripped += "oe"
            case "ø": stripped += "o"
            case "ł": stripped += "l"
            case "đ", "ð": stripped += "d"
            case "þ": stripped += "th"
            default: stripped += lower
            }
        }
        return stripped.precomposedStringWithCanonicalMapping
    }

    public static func detectQualifiers(rawTitle: String, rawArtist: String) -> Set<TrackVersionQualifier> {
        let foldedTitle = foldUnicodeText(rawTitle)
        let titleWords = tokenizeAlnumWords(foldedTitle)
        let artistWords = tokenizeAlnumWords(foldUnicodeText(rawArtist))
        let zoneWords = extractQualifierZones(foldedTitle).flatMap(tokenizeAlnumWords)

        var out = Set<TrackVersionQualifier>()
        if titleWords.contains("karaoke") || artistWords.contains("karaoke") { out.insert(.karaoke) }
        if titleWords.contains("remix") || titleWords.contains("remixed") { out.insert(.remix) }
        if titleWords.contains("instrumental") { out.insert(.instrumental) }
        if titleWords.contains("slowed") { out.insert(.slowed) }
        if titleWords.contains("nightcore")
            || containsAdjacentPair(titleWords, "sped", "up")
            || containsAdjacentPair(titleWords, "speed", "up")
        {
            out.insert(.spedUp)
        }
        let liveTailWords = ["at", "from", "in", "version", "session"]
        if zoneWords.contains("live")
            || liveTailWords.contains(where: { containsAdjacentPair(titleWords, "live", $0) })
            || (titleWords.count >= 2 && titleWords.last == "live")
        {
            out.insert(.live)
        }
        if zoneWords.contains("cover")
            || containsAdjacentPair(titleWords, "cover", "version")
            || containsAdjacentPair(artistWords, "tribute", "to")
            || (titleWords.count >= 2 && titleWords.last == "cover")
        {
            out.insert(.cover)
        }
        return out
    }

    private struct AnalyzedTrack {
        let trackId: String
        let normalizedIsrc: String?
        let coreTitle: String
        let primaryArtistTokens: Set<String>
        let allArtistTokens: Set<String>
        let qualifiers: Set<TrackVersionQualifier>
        let durationMs: Int64?
    }

    private static func analyzeTrack(_ desc: TrackMatchDescriptor) -> AnalyzedTrack {
        let qualifiers = detectQualifiers(rawTitle: desc.title, rawArtist: desc.artist)
        let foldedTitle = foldUnicodeText(desc.title)
        let foldedArtist = foldUnicodeText(desc.artist)
        let (titleWithoutFeat, titleFeaturedTokens) = splitFeaturingFromTitle(foldedTitle)
        let stripped = stripBenignAndMatchedQualifierClauses(titleWithoutFeat, qualifiers: qualifiers)
        let strippedTokens = tokenizeAlnumWords(stripped)
        let coreTokens = strippedTokens.isEmpty ? tokenizeAlnumWords(titleWithoutFeat) : strippedTokens

        let artistSeparators: Set<Character> = [",", "&", ";", "/"]
        let firstChunk =
            foldedArtist.split(whereSeparator: { artistSeparators.contains($0) }).first
            .map(String.init) ?? ""
        let primarySegment = splitOnFeatKeyword(firstChunk).0
        let primaryTokens = Set(tokenizeAlnumWords(primarySegment).filter { !artistStopwords.contains($0) })
        let allTokens = Set(
            (tokenizeAlnumWords(foldedArtist) + titleFeaturedTokens).filter { !artistStopwords.contains($0) }
        )
        let validDuration = (desc.durationMs ?? 0) > 0 ? desc.durationMs : nil

        return AnalyzedTrack(
            trackId: desc.trackId,
            normalizedIsrc: normalizeIsrc(desc.isrc),
            coreTitle: coreTokens.joined(separator: " "),
            primaryArtistTokens: primaryTokens.isEmpty ? allTokens : primaryTokens,
            allArtistTokens: allTokens,
            qualifiers: qualifiers,
            durationMs: validDuration
        )
    }

    private static func scoreArtistOverlap(source: AnalyzedTrack, candidate: AnalyzedTrack) -> Int {
        if source.allArtistTokens.isEmpty || candidate.allArtistTokens.isEmpty { return 0 }
        if source.allArtistTokens == candidate.allArtistTokens { return 3 }
        if !source.primaryArtistTokens.isEmpty
            && (source.primaryArtistTokens == candidate.primaryArtistTokens
                || source.primaryArtistTokens.isSubset(of: candidate.allArtistTokens)
                || candidate.primaryArtistTokens.isSubset(of: source.allArtistTokens))
        {
            return 2
        }
        let intersection = source.allArtistTokens.intersection(candidate.allArtistTokens).count
        let minSize = min(source.allArtistTokens.count, candidate.allArtistTokens.count)
        return (minSize > 0 && intersection * 2 >= minSize && intersection >= 1) ? 1 : 0
    }

    private static func extractQualifierZones(_ foldedTitle: String) -> [String] {
        var zones: [String] = []
        var depth = 0
        var current = ""
        for ch in foldedTitle {
            if ch == "(" || ch == "[" {
                depth += 1
            } else if ch == ")" || ch == "]" {
                if depth > 0 {
                    depth -= 1
                    if depth == 0 && !current.isEmpty {
                        zones.append(current)
                        current = ""
                    }
                }
            } else if depth > 0 {
                current.append(ch)
            }
        }
        for sep in [" - ", " – ", " — "] {
            if let range = foldedTitle.range(of: sep) {
                zones.append(String(foldedTitle[range.upperBound...]))
            }
        }
        return zones
    }

    private static func splitFeaturingFromTitle(_ foldedTitle: String) -> (String, [String]) {
        var featuredTokens: [String] = []
        var withoutBrackets = ""
        let chars = Array(foldedTitle)
        var i = 0
        let featKeywords: Set<String> = ["feat", "ft", "featuring", "with"]
        while i < chars.count {
            let ch = chars[i]
            if ch == "(" || ch == "[",
                let closeIdx = chars[(i + 1)...].firstIndex(of: ch == "(" ? ")" : "]")
            {
                let insideWords = tokenizeAlnumWords(String(chars[(i + 1)..<closeIdx]))
                if let first = insideWords.first, featKeywords.contains(first) {
                    featuredTokens.append(contentsOf: insideWords.dropFirst())
                    i = closeIdx + 1
                    continue
                }
            }
            withoutBrackets.append(ch)
            i += 1
        }
        let (basePart, trailingFeat) = splitOnFeatKeyword(withoutBrackets)
        if !trailingFeat.isEmpty { featuredTokens.append(contentsOf: tokenizeAlnumWords(trailingFeat)) }
        return (basePart, featuredTokens)
    }

    private static func splitOnFeatKeyword(_ text: String) -> (String, String) {
        var earliest: Range<String.Index>?
        for pat in [" feat. ", " feat ", " ft. ", " ft ", " featuring "] {
            if let r = text.range(of: pat), earliest == nil || r.lowerBound < earliest!.lowerBound {
                earliest = r
            }
        }
        guard let earliest else { return (text, "") }
        return (String(text[..<earliest.lowerBound]), String(text[earliest.upperBound...]))
    }

    private static func stripBenignAndMatchedQualifierClauses(
        _ title: String,
        qualifiers: Set<TrackVersionQualifier>
    ) -> String {
        let qWords = qualifierKeywords(for: qualifiers)
        var base = title
        for sep in [" - ", " – ", " — "] {
            if let range = base.range(of: sep), range.lowerBound > base.startIndex {
                let suffixWords = tokenizeAlnumWords(String(base[range.upperBound...]))
                if isRemovableClause(suffixWords, qualifierWords: qWords) {
                    base = String(base[..<range.lowerBound])
                }
            }
        }
        let chars = Array(base)
        var out = ""
        var i = 0
        while i < chars.count {
            let ch = chars[i]
            if ch == "(" || ch == "[",
                let closeIdx = chars[(i + 1)...].firstIndex(of: ch == "(" ? ")" : "]"),
                isRemovableClause(tokenizeAlnumWords(String(chars[(i + 1)..<closeIdx])), qualifierWords: qWords)
            {
                i = closeIdx + 1
                continue
            }
            out.append(ch)
            i += 1
        }
        return out
    }

    private static func qualifierKeywords(for qualifiers: Set<TrackVersionQualifier>) -> Set<String> {
        var out = Set<String>()
        if qualifiers.contains(.live) { out.insert("live") }
        if qualifiers.contains(.karaoke) { out.insert("karaoke") }
        if qualifiers.contains(.remix) { out.formUnion(["remix", "remixed"]) }
        if qualifiers.contains(.spedUp) { out.formUnion(["sped", "speed", "up", "nightcore"]) }
        if qualifiers.contains(.slowed) { out.formUnion(["slowed", "reverb", "down"]) }
        if qualifiers.contains(.cover) { out.formUnion(["cover", "acoustic"]) }
        if qualifiers.contains(.instrumental) { out.insert("instrumental") }
        return out
    }

    private static func isRemovableClause(_ words: [String], qualifierWords: Set<String>) -> Bool {
        if words.isEmpty { return true }
        let hasQual = words.contains { qualifierWords.contains($0) }
        guard hasQual || words.contains(where: { benignEditionWords.contains($0) }) else { return false }
        return words.allSatisfy { w in
            hasQual
                || benignEditionWords.contains(w)
                || clauseConnectors.contains(w)
                || (w.utf8.count == 4 && w.utf8.allSatisfy { $0 >= 48 && $0 <= 57 })
        }
    }

    private static func tokenizeAlnumWords(_ folded: String) -> [String] {
        var tokens: [String] = []
        var buf = ""
        for scalar in folded.unicodeScalars {
            if CharacterSet.alphanumerics.contains(scalar) {
                buf.unicodeScalars.append(scalar)
            } else if scalar != "'" && scalar != "’" && !buf.isEmpty {
                tokens.append(buf)
                buf = ""
            }
        }
        if !buf.isEmpty { tokens.append(buf) }
        return tokens
    }

    private static func containsAdjacentPair(_ words: [String], _ first: String, _ second: String) -> Bool {
        guard words.count >= 2 else { return false }
        return (0..<(words.count - 1)).contains { words[$0] == first && words[$0 + 1] == second }
    }

    private static func isCombiningLatinDiacritic(_ v: UInt32) -> Bool {
        (0x0300...0x036F).contains(v)
            || (0x1AB0...0x1AFF).contains(v)
            || (0x1DC0...0x1DFF).contains(v)
            || (0x20D0...0x20FF).contains(v)
            || (0xFE20...0xFE2F).contains(v)
    }

    private static func emptyOutcome(qualifiers: Set<TrackVersionQualifier>) -> TrackMatchOutcome {
        TrackMatchOutcome(
            matchedTrackId: nil,
            method: nil,
            durationDeltaMs: nil,
            detectedSourceQualifiers: qualifiers
        )
    }

    private static func computeDelta(_ a: Int64?, _ b: Int64?) -> Int64? {
        guard let a, let b else { return nil }
        return abs(a - b)
    }

    private static func durationDeltaOrMax(_ a: Int64?, _ b: Int64?) -> Int64 {
        computeDelta(a, b) ?? Int64.max
    }
}
