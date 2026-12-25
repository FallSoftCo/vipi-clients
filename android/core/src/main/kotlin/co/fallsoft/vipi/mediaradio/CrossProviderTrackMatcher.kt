package co.fallsoft.vipi.mediaradio

import java.text.Normalizer
import kotlin.math.abs

/**
 * Trigger event for cross-provider resolution (`ON_MESSAGE_RECEIPT` MUST emit `0` network calls).
 */
enum class ResolutionTrigger(val wireName: String) {
    ON_MESSAGE_RECEIPT("on_message_receipt"),
    ON_USER_TAP("on_user_tap");

    companion object {
        fun fromWire(raw: String?): ResolutionTrigger? = entries.firstOrNull { it.wireName == raw }
    }
}

/** Strategy decided by [CrossProviderTrackMatcher.planLazyResolution] (`Layer 4`). */
enum class LazyResolutionStrategy(val wireName: String) {
    NO_NETWORK_ON_RECEIPT("no_network_on_receipt"),
    YOUTUBE_SEPARATE_QUEUE("youtube_separate_queue"),
    OPEN_ORIGINAL_LINK("open_original_link"),
    SAME_PROVIDER_DIRECT("same_provider_direct"),
    CACHE_HIT("cache_hit"),
    ISRC_WITH_FUZZY_FALLBACK("isrc_with_fuzzy_fallback"),
    FUZZY_SEARCH_ONLY("fuzzy_search_only"),
    HYDRATE_SOURCE_THEN_RESOLVE("hydrate_source_then_resolve"),
}

/** Planned lazy resolution action proving `0` external network calls on passive message receipt. */
data class LazyResolutionPlan(
    val strategy: LazyResolutionStrategy,
    val estimatedMaxNetworkCalls: Int,
    val hydrateSourceViaKeylessEndpoint: Boolean,
    val normalizedIsrcQuery: String?,
    val resolvedTrackId: String?,
)

/**
 * Protected version qualifiers whose presence MUST match between source and candidate (`Layer 4`).
 */
enum class TrackVersionQualifier(val wireName: String) {
    LIVE("live"),
    KARAOKE("karaoke"),
    REMIX("remix"),
    SPED_UP("sped_up"),
    SLOWED("slowed"),
    COVER("cover"),
    INSTRUMENTAL("instrumental"),
}

/** Descriptor for either the source track or a target-catalog candidate track (`Layer 4`). */
data class TrackMatchDescriptor(
    val trackId: String,
    val isrc: String? = null,
    val title: String,
    val artist: String,
    val durationMs: Long? = null,
)

/** How a cross-provider catalog track was matched. */
enum class TrackMatchMethod(val wireName: String) {
    EXACT_ISRC("exact_isrc"),
    FUZZY_METADATA("fuzzy_metadata"),
}

/** Successful cross-provider match result or diagnostic rejection summary. */
data class TrackMatchOutcome(
    val matchedTrackId: String?,
    val method: TrackMatchMethod?,
    val durationDeltaMs: Long?,
    val detectedSourceQualifiers: Set<TrackVersionQualifier>,
)

/**
 * Pure Layer 4 cross-provider (`Apple Music ↔ Spotify`) lazy resolution planner and deterministic
 * ISRC + fuzzy track matcher.
 */
object CrossProviderTrackMatcher {
    const val DURATION_TOLERANCE_MS = 3_000L
    private val ARTIST_STOPWORDS = setOf("feat", "ft", "featuring", "with", "and", "x", "vs")
    private val CLAUSE_CONNECTORS = setOf("version", "edit", "mix", "at", "on", "in", "from", "and")
    private val BENIGN_EDITION_WORDS =
        setOf(
            "remaster",
            "remastered",
            "explicit",
            "clean",
            "deluxe",
            "edition",
            "mono",
            "stereo",
            "single",
            "album",
            "original",
        )

    /** Normalizes an ISRC string to uppercase 12-char `[A-Z0-9]{12}` (stripping `-` and spaces). */
    fun normalizeIsrc(raw: String?): String? {
        if (raw == null) return null
        val sb = StringBuilder(12)
        for (ch in raw) {
            if (ch == '-' || ch.isWhitespace()) continue
            val upper = ch.uppercaseChar()
            if (upper in 'A'..'Z' || upper in '0'..'9') sb.append(upper) else return null
        }
        return if (sb.length == 12) sb.toString() else null
    }

    /**
     * Guarantees `0` network calls on message receipt, `none` preference, YouTube, or cache hit.
     */
    fun planLazyResolution(
        trigger: ResolutionTrigger,
        receiverProvider: MusicProviderPreference,
        link: ExtractedMediaLink,
        e2eeMetadata: E2eeTrackMetadata? = null,
        cachedTargetTrackId: String? = null,
    ): LazyResolutionPlan {
        if (trigger == ResolutionTrigger.ON_MESSAGE_RECEIPT) {
            return zeroCallPlan(LazyResolutionStrategy.NO_NETWORK_ON_RECEIPT, null)
        }
        if (link.provider == MediaLinkProvider.YOUTUBE) {
            return zeroCallPlan(LazyResolutionStrategy.YOUTUBE_SEPARATE_QUEUE, link.providerTrackId)
        }
        if (receiverProvider == MusicProviderPreference.NONE) {
            return zeroCallPlan(LazyResolutionStrategy.OPEN_ORIGINAL_LINK, null)
        }
        val sameProvider =
            (receiverProvider == MusicProviderPreference.SPOTIFY &&
                link.provider == MediaLinkProvider.SPOTIFY) ||
                (receiverProvider == MusicProviderPreference.APPLE_MUSIC &&
                    link.provider == MediaLinkProvider.APPLE_MUSIC)
        if (sameProvider) {
            return zeroCallPlan(LazyResolutionStrategy.SAME_PROVIDER_DIRECT, link.providerTrackId)
        }
        val cleanCache = cachedTargetTrackId?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanCache != null) {
            return zeroCallPlan(LazyResolutionStrategy.CACHE_HIT, cleanCache)
        }

        val cleanMeta = e2eeMetadata?.sanitized()
        if (cleanMeta?.isrc != null) {
            return LazyResolutionPlan(
                strategy = LazyResolutionStrategy.ISRC_WITH_FUZZY_FALLBACK,
                estimatedMaxNetworkCalls = 2,
                hydrateSourceViaKeylessEndpoint = false,
                normalizedIsrcQuery = cleanMeta.isrc,
                resolvedTrackId = null,
            )
        }
        if (!cleanMeta?.title.isNullOrBlank() && !cleanMeta.artist.isNullOrBlank()) {
            return LazyResolutionPlan(
                strategy = LazyResolutionStrategy.FUZZY_SEARCH_ONLY,
                estimatedMaxNetworkCalls = 1,
                hydrateSourceViaKeylessEndpoint = false,
                normalizedIsrcQuery = null,
                resolvedTrackId = null,
            )
        }
        return LazyResolutionPlan(
            strategy = LazyResolutionStrategy.HYDRATE_SOURCE_THEN_RESOLVE,
            estimatedMaxNetworkCalls = 2,
            hydrateSourceViaKeylessEndpoint = true,
            normalizedIsrcQuery = null,
            resolvedTrackId = null,
        )
    }

    private fun zeroCallPlan(strategy: LazyResolutionStrategy, resolvedId: String?) =
        LazyResolutionPlan(strategy, 0, false, null, resolvedId)

    /**
     * Matches [source] against [candidates] via exact normalized ISRC first, then fuzzy fallback.
     */
    fun matchBestCandidate(
        source: TrackMatchDescriptor,
        candidates: List<TrackMatchDescriptor>,
    ): TrackMatchOutcome {
        val analyzedSource = analyzeTrack(source)
        if (candidates.isEmpty()) {
            return TrackMatchOutcome(null, null, null, analyzedSource.qualifiers)
        }
        if (analyzedSource.normalizedIsrc != null) {
            val isrcMatches =
                candidates.map(::analyzeTrack).filter {
                    it.normalizedIsrc == analyzedSource.normalizedIsrc
                }
            if (isrcMatches.isNotEmpty()) {
                val winner =
                    isrcMatches.minWith(
                        compareBy<AnalyzedTrack> {
                                durationDeltaOrMax(analyzedSource.durationMs, it.durationMs)
                            }
                            .thenBy(ThreadMediaQueueEngine.UNICODE_SCALAR_ORDER) { it.trackId }
                    )
                return TrackMatchOutcome(
                    matchedTrackId = winner.trackId,
                    method = TrackMatchMethod.EXACT_ISRC,
                    durationDeltaMs = computeDelta(analyzedSource.durationMs, winner.durationMs),
                    detectedSourceQualifiers = analyzedSource.qualifiers,
                )
            }
        }
        if (analyzedSource.coreTitle.isEmpty() || analyzedSource.allArtistTokens.isEmpty()) {
            return TrackMatchOutcome(null, null, null, analyzedSource.qualifiers)
        }

        var bestCandidate: AnalyzedTrack? = null
        var bestArtistTier = -1
        var bestDelta = Long.MAX_VALUE

        for (rawCandidate in candidates) {
            val candidate = analyzeTrack(rawCandidate)
            if (
                candidate.qualifiers != analyzedSource.qualifiers ||
                    candidate.coreTitle != analyzedSource.coreTitle
            ) {
                continue
            }
            val delta =
                if (analyzedSource.durationMs != null) {
                    val candDur = candidate.durationMs ?: continue
                    abs(analyzedSource.durationMs - candDur).also {
                        if (it > DURATION_TOLERANCE_MS) continue
                    }
                } else {
                    0L
                }
            val artistTier = scoreArtistOverlap(analyzedSource, candidate)
            if (artistTier <= 0) continue

            val isBetter =
                when {
                    artistTier != bestArtistTier -> artistTier > bestArtistTier
                    delta != bestDelta -> delta < bestDelta
                    bestCandidate == null -> true
                    else ->
                        ThreadMediaQueueEngine.compareUnicodeScalars(
                            candidate.trackId,
                            bestCandidate.trackId,
                        ) < 0
                }
            if (isBetter) {
                bestCandidate = candidate
                bestArtistTier = artistTier
                bestDelta = delta
            }
        }
        val winner =
            bestCandidate ?: return TrackMatchOutcome(null, null, null, analyzedSource.qualifiers)
        return TrackMatchOutcome(
            matchedTrackId = winner.trackId,
            method = TrackMatchMethod.FUZZY_METADATA,
            durationDeltaMs = computeDelta(analyzedSource.durationMs, winner.durationMs),
            detectedSourceQualifiers = analyzedSource.qualifiers,
        )
    }

    /** Unicode NFKC + Latin diacritic fold + lowercase. */
    fun foldUnicodeText(raw: String): String {
        if (raw.isEmpty()) return ""
        val nfd =
            Normalizer.normalize(
                Normalizer.normalize(raw, Normalizer.Form.NFKC),
                Normalizer.Form.NFD,
            )
        val stripped = StringBuilder(nfd.length)
        var idx = 0
        while (idx < nfd.length) {
            val cp = nfd.codePointAt(idx)
            if (!isCombiningLatinDiacritic(cp)) {
                when (val lower = Character.toLowerCase(cp)) {
                    'ß'.code -> stripped.append("ss")
                    'æ'.code -> stripped.append("ae")
                    'œ'.code -> stripped.append("oe")
                    'ø'.code -> stripped.append('o')
                    'ł'.code -> stripped.append('l')
                    'đ'.code,
                    'ð'.code -> stripped.append('d')
                    'þ'.code -> stripped.append("th")
                    else -> stripped.appendCodePoint(lower)
                }
            }
            idx += Character.charCount(cp)
        }
        return Normalizer.normalize(stripped.toString(), Normalizer.Form.NFC)
    }

    /** Detects all 7 protected version qualifiers (`live`, `karaoke`, `remix`, `sped_up`, etc.). */
    fun detectQualifiers(rawTitle: String, rawArtist: String): Set<TrackVersionQualifier> {
        val foldedTitle = foldUnicodeText(rawTitle)
        val titleWords = tokenizeAlnumWords(foldedTitle)
        val artistWords = tokenizeAlnumWords(foldUnicodeText(rawArtist))
        val zoneWords = extractQualifierZones(foldedTitle).flatMap(::tokenizeAlnumWords)

        val out = LinkedHashSet<TrackVersionQualifier>()
        if ("karaoke" in titleWords || "karaoke" in artistWords)
            out.add(TrackVersionQualifier.KARAOKE)
        if ("remix" in titleWords || "remixed" in titleWords) out.add(TrackVersionQualifier.REMIX)
        if ("instrumental" in titleWords) out.add(TrackVersionQualifier.INSTRUMENTAL)
        if ("slowed" in titleWords) out.add(TrackVersionQualifier.SLOWED)
        if (
            "nightcore" in titleWords ||
                containsAdjacentPair(titleWords, "sped", "up") ||
                containsAdjacentPair(titleWords, "speed", "up")
        ) {
            out.add(TrackVersionQualifier.SPED_UP)
        }
        if (
            "live" in zoneWords ||
                listOf("at", "from", "in", "version", "session").any {
                    containsAdjacentPair(titleWords, "live", it)
                } ||
                (titleWords.size >= 2 && titleWords.last() == "live")
        ) {
            out.add(TrackVersionQualifier.LIVE)
        }
        if (
            "cover" in zoneWords ||
                containsAdjacentPair(titleWords, "cover", "version") ||
                containsAdjacentPair(artistWords, "tribute", "to") ||
                (titleWords.size >= 2 && titleWords.last() == "cover")
        ) {
            out.add(TrackVersionQualifier.COVER)
        }
        return out
    }

    private data class AnalyzedTrack(
        val trackId: String,
        val normalizedIsrc: String?,
        val coreTitle: String,
        val primaryArtistTokens: Set<String>,
        val allArtistTokens: Set<String>,
        val qualifiers: Set<TrackVersionQualifier>,
        val durationMs: Long?,
    )

    private fun analyzeTrack(desc: TrackMatchDescriptor): AnalyzedTrack {
        val qualifiers = detectQualifiers(desc.title, desc.artist)
        val foldedTitle = foldUnicodeText(desc.title)
        val foldedArtist = foldUnicodeText(desc.artist)
        val (titleWithoutFeat, titleFeaturedTokens) = splitFeaturingFromTitle(foldedTitle)
        val stripped = stripBenignAndMatchedQualifierClauses(titleWithoutFeat, qualifiers)
        val coreTokens =
            tokenizeAlnumWords(stripped).ifEmpty { tokenizeAlnumWords(titleWithoutFeat) }

        val primaryChunk =
            splitOnFeatKeyword(foldedArtist.split(',', '&', ';', '/').firstOrNull().orEmpty()).first
        val primaryTokens =
            tokenizeAlnumWords(primaryChunk).filterNot { it in ARTIST_STOPWORDS }.toSet()
        val allTokens =
            (tokenizeAlnumWords(foldedArtist) + titleFeaturedTokens)
                .filterNot { it in ARTIST_STOPWORDS }
                .toSet()

        return AnalyzedTrack(
            trackId = desc.trackId,
            normalizedIsrc = normalizeIsrc(desc.isrc),
            coreTitle = coreTokens.joinToString(" "),
            primaryArtistTokens = primaryTokens.ifEmpty { allTokens },
            allArtistTokens = allTokens,
            qualifiers = qualifiers,
            durationMs = desc.durationMs?.takeIf { it > 0L },
        )
    }

    private fun scoreArtistOverlap(source: AnalyzedTrack, candidate: AnalyzedTrack): Int {
        if (source.allArtistTokens.isEmpty() || candidate.allArtistTokens.isEmpty()) return 0
        if (source.allArtistTokens == candidate.allArtistTokens) return 3
        if (
            source.primaryArtistTokens.isNotEmpty() &&
                (source.primaryArtistTokens == candidate.primaryArtistTokens ||
                    candidate.allArtistTokens.containsAll(source.primaryArtistTokens) ||
                    source.allArtistTokens.containsAll(candidate.primaryArtistTokens))
        ) {
            return 2
        }
        val intersection = source.allArtistTokens.intersect(candidate.allArtistTokens).size
        val minSize = minOf(source.allArtistTokens.size, candidate.allArtistTokens.size)
        return if (minSize > 0 && intersection * 2 >= minSize && intersection >= 1) 1 else 0
    }

    private fun extractQualifierZones(foldedTitle: String): List<String> {
        val zones = ArrayList<String>()
        var depth = 0
        val buf = StringBuilder()
        for (ch in foldedTitle) {
            when {
                ch == '(' || ch == '[' -> depth++
                ch == ')' || ch == ']' ->
                    if (depth > 0 && --depth == 0 && buf.isNotEmpty()) {
                        zones.add(buf.toString())
                        buf.setLength(0)
                    }
                depth > 0 -> buf.append(ch)
            }
        }
        for (sep in listOf(" - ", " – ", " — ")) {
            val idx = foldedTitle.indexOf(sep)
            if (idx >= 0) zones.add(foldedTitle.substring(idx + sep.length))
        }
        return zones
    }

    private fun splitFeaturingFromTitle(foldedTitle: String): Pair<String, List<String>> {
        val featuredTokens = ArrayList<String>()
        val withoutBrackets = StringBuilder(foldedTitle.length)
        var i = 0
        while (i < foldedTitle.length) {
            val ch = foldedTitle[i]
            if (ch == '(' || ch == '[') {
                val closeIdx = foldedTitle.indexOf(if (ch == '(') ')' else ']', i + 1)
                if (closeIdx > i) {
                    val words = tokenizeAlnumWords(foldedTitle.substring(i + 1, closeIdx))
                    if (words.firstOrNull() in setOf("feat", "ft", "featuring", "with")) {
                        featuredTokens.addAll(words.drop(1))
                        i = closeIdx + 1
                        continue
                    }
                }
            }
            withoutBrackets.append(ch)
            i++
        }
        val (basePart, trailingFeat) = splitOnFeatKeyword(withoutBrackets.toString())
        if (trailingFeat.isNotEmpty()) featuredTokens.addAll(tokenizeAlnumWords(trailingFeat))
        return basePart to featuredTokens
    }

    private fun splitOnFeatKeyword(text: String): Pair<String, String> {
        var earliest = -1
        var matchedLen = 0
        for (pat in listOf(" feat. ", " feat ", " ft. ", " ft ", " featuring ")) {
            val idx = text.indexOf(pat)
            if (idx >= 0 && (earliest < 0 || idx < earliest)) {
                earliest = idx
                matchedLen = pat.length
            }
        }
        return if (earliest >= 0) {
            text.substring(0, earliest) to text.substring(earliest + matchedLen)
        } else {
            text to ""
        }
    }

    private fun stripBenignAndMatchedQualifierClauses(
        title: String,
        qualifiers: Set<TrackVersionQualifier>,
    ): String {
        val qWords = qualifierKeywordsFor(qualifiers)
        var base = title
        for (sep in listOf(" - ", " – ", " — ")) {
            val idx = base.indexOf(sep)
            if (
                idx > 0 &&
                    isRemovableClause(tokenizeAlnumWords(base.substring(idx + sep.length)), qWords)
            ) {
                base = base.substring(0, idx)
            }
        }
        val out = StringBuilder(base.length)
        var i = 0
        while (i < base.length) {
            val ch = base[i]
            if (ch == '(' || ch == '[') {
                val closeIdx = base.indexOf(if (ch == '(') ')' else ']', i + 1)
                if (
                    closeIdx > i &&
                        isRemovableClause(
                            tokenizeAlnumWords(base.substring(i + 1, closeIdx)),
                            qWords,
                        )
                ) {
                    i = closeIdx + 1
                    continue
                }
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    private fun qualifierKeywordsFor(qualifiers: Set<TrackVersionQualifier>): Set<String> {
        val out = HashSet<String>()
        if (TrackVersionQualifier.LIVE in qualifiers) out.add("live")
        if (TrackVersionQualifier.KARAOKE in qualifiers) out.add("karaoke")
        if (TrackVersionQualifier.REMIX in qualifiers) out.addAll(listOf("remix", "remixed"))
        if (TrackVersionQualifier.SPED_UP in qualifiers) {
            out.addAll(listOf("sped", "speed", "up", "nightcore"))
        }
        if (TrackVersionQualifier.SLOWED in qualifiers)
            out.addAll(listOf("slowed", "reverb", "down"))
        if (TrackVersionQualifier.COVER in qualifiers) out.addAll(listOf("cover", "acoustic"))
        if (TrackVersionQualifier.INSTRUMENTAL in qualifiers) out.add("instrumental")
        return out
    }

    private fun isRemovableClause(words: List<String>, qualifierWords: Set<String>): Boolean {
        if (words.isEmpty()) return true
        val hasQual = words.any { it in qualifierWords }
        if (!hasQual && words.none { it in BENIGN_EDITION_WORDS }) return false
        return words.all { w ->
            hasQual ||
                w in BENIGN_EDITION_WORDS ||
                w in CLAUSE_CONNECTORS ||
                (w.length == 4 && w.all { it in '0'..'9' })
        }
    }

    private fun tokenizeAlnumWords(folded: String): List<String> {
        val tokens = ArrayList<String>()
        val buf = StringBuilder()
        var i = 0
        while (i < folded.length) {
            val cp = folded.codePointAt(i)
            if (Character.isLetterOrDigit(cp)) {
                buf.appendCodePoint(cp)
            } else if (cp != '\''.code && cp != '’'.code && buf.isNotEmpty()) {
                tokens.add(buf.toString())
                buf.setLength(0)
            }
            i += Character.charCount(cp)
        }
        if (buf.isNotEmpty()) tokens.add(buf.toString())
        return tokens
    }

    private fun containsAdjacentPair(words: List<String>, first: String, second: String): Boolean =
        (0 until (words.size - 1)).any { words[it] == first && words[it + 1] == second }

    private fun isCombiningLatinDiacritic(cp: Int): Boolean =
        cp in 0x0300..0x036F ||
            cp in 0x1AB0..0x1AFF ||
            cp in 0x1DC0..0x1DFF ||
            cp in 0x20D0..0x20FF ||
            cp in 0xFE20..0xFE2F

    private fun computeDelta(a: Long?, b: Long?): Long? =
        if (a != null && b != null) abs(a - b) else null

    private fun durationDeltaOrMax(a: Long?, b: Long?): Long = computeDelta(a, b) ?: Long.MAX_VALUE
}
