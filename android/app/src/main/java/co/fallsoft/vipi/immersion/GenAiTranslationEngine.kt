package co.fallsoft.vipi.immersion

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.prompt.Candidate
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * Abstraction for Tier 0 on-device GenAI translation (zero extra app storage via Android AICore).
 *
 * Implementations MUST NEVER trigger an implicit model download when AICore reports
 * [FeatureStatus.DOWNLOADABLE] or [FeatureStatus.DOWNLOADING].
 */
internal interface GenAiTranslator : AutoCloseable {
    suspend fun isAvailableFor(source: String, target: String): Boolean

    suspend fun translateOrNull(text: String, source: String, target: String): String?

    suspend fun translateWordInContextOrNull(
        word: String,
        sentence: String,
        source: String,
        target: String,
    ): String?
}

internal data class GenAiGeneration(val text: String, val truncated: Boolean = false)

internal interface GenAiBackend : AutoCloseable {
    suspend fun checkStatus(): Int

    suspend fun generate(prompt: String, maxOutputTokens: Int): GenAiGeneration?
}

private class MlKitGenAiBackend : GenAiBackend {
    private val lock = Any()
    private var model: GenerativeModel? = null
    private var initFailed = false
    private var closed = false

    private fun clientOrNull(): GenerativeModel? =
        synchronized(lock) {
            if (closed || initFailed) return null
            model
                ?: try {
                    Generation.getClient().also { model = it }
                } catch (_: Throwable) {
                    initFailed = true
                    null
                }
        }

    override suspend fun checkStatus(): Int {
        val client = clientOrNull() ?: return FeatureStatus.UNAVAILABLE
        return try {
            client.checkStatus()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            FeatureStatus.UNAVAILABLE
        }
    }

    override suspend fun generate(prompt: String, maxOutputTokens: Int): GenAiGeneration? {
        val client = clientOrNull() ?: return null
        // Defense-in-depth: Generation.getClient() enables autoDownloadEnabled=true internally, so
        // re-verify FeatureStatus.AVAILABLE immediately before calling generateContent to guarantee
        // an AVAILABLE -> DOWNLOADABLE transition can NEVER trigger a silent AICore download.
        if (client.checkStatus() != FeatureStatus.AVAILABLE) return null
        val request =
            generateContentRequest(TextPart(prompt)) {
                temperature = 0.0f
                topK = 1
                candidateCount = 1
                this.maxOutputTokens = maxOutputTokens
                enableThinking = false
            }
        val response = client.generateContent(request)
        val candidate = response.candidates.firstOrNull() ?: return null
        return GenAiGeneration(
            text = candidate.text,
            truncated = candidate.finishReason == Candidate.FinishReason.MAX_TOKENS,
        )
    }

    override fun close() {
        val toClose =
            synchronized(lock) {
                closed = true
                val current = model
                model = null
                current
            }
        runCatching { toClose?.close() }
    }
}

/**
 * On-device ML Kit GenAI Prompt API translation engine backed by system AICore (Gemini Nano).
 *
 * Enforces:
 * - Explicit verified high-resource language allowlist
 *   ([GenAiTranslationPrompt.VERIFIED_LANGUAGES]).
 * - Strictly passive availability checks (`FeatureStatus.AVAILABLE` only; never invokes download).
 * - Negative-only TTL caching so unsupported devices avoid repeated IPC while positive availability
 *   is ALWAYS re-verified live immediately before every `generateContent` call.
 * - Rejection of `MAX_TOKENS`-truncated outputs.
 * - Bounded per-call inference timeout and serialized execution.
 * - Consecutive-failure circuit breaker with automatic cooldown recovery, never tripped by
 *   `BACKGROUND_USE_BLOCKED` (30) or a single transient `BUSY` (9).
 */
internal class GenAiTranslationEngine(
    private val backendFactory: () -> GenAiBackend = { MlKitGenAiBackend() },
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val statusCheckTimeoutMs: Long = 2_000L,
    private val inferenceTimeoutMs: Long = 9_000L,
    private val unavailableCacheTtlMs: Long = 60_000L,
    private val failureThreshold: Int = 3,
    private val circuitCooldownMs: Long = 120_000L,
) : GenAiTranslator {
    private val stateLock = Any()
    private val statusMutex = Mutex()
    private val inferenceMutex = Mutex()

    @Volatile private var closed = false
    private var backend: GenAiBackend? = null
    // Only negative statuses (UNAVAILABLE / DOWNLOADABLE / DOWNLOADING) are cached with TTL;
    // AVAILABLE is never served from stale cache before inference.
    private var cachedUnavailableStatus: Int? = null
    private var cachedUnavailableExpiryMs: Long = Long.MIN_VALUE
    private var consecutiveFailures: Int = 0
    private var consecutiveBusyCount: Int = 0
    private var circuitOpenUntilMs: Long = Long.MIN_VALUE

    private fun activeBackend(): GenAiBackend? =
        synchronized(stateLock) {
            if (closed) return null
            backend ?: runCatching { backendFactory() }.getOrNull()?.also { backend = it }
        }

    private fun isCircuitOpen(): Boolean =
        synchronized(stateLock) {
            if (circuitOpenUntilMs == Long.MIN_VALUE) return false
            val now = nowMs()
            if (now < circuitOpenUntilMs) return true
            circuitOpenUntilMs = Long.MIN_VALUE
            consecutiveFailures = 0
            consecutiveBusyCount = 0
            false
        }

    private fun hasFreshNegativeCache(): Boolean =
        synchronized(stateLock) {
            cachedUnavailableStatus != null && nowMs() < cachedUnavailableExpiryMs
        }

    private fun cacheStatusIfNegative(observed: Int) {
        synchronized(stateLock) {
            if (closed) return
            if (observed == FeatureStatus.AVAILABLE) {
                cachedUnavailableStatus = null
                cachedUnavailableExpiryMs = Long.MIN_VALUE
            } else {
                cachedUnavailableStatus = observed
                cachedUnavailableExpiryMs = nowMs() + unavailableCacheTtlMs
            }
        }
    }

    private fun recordFailure() {
        synchronized(stateLock) {
            if (closed) return
            cachedUnavailableStatus = null
            cachedUnavailableExpiryMs = Long.MIN_VALUE
            consecutiveFailures++
            if (consecutiveFailures >= failureThreshold) {
                circuitOpenUntilMs = nowMs() + circuitCooldownMs
            }
        }
    }

    private fun recordSuccess() {
        synchronized(stateLock) {
            consecutiveFailures = 0
            consecutiveBusyCount = 0
            circuitOpenUntilMs = Long.MIN_VALUE
        }
    }

    private fun recordBackendException(error: Throwable) {
        if (error is GenAiException) {
            when (error.errorCode) {
                GenAiException.ErrorCode.BACKGROUND_USE_BLOCKED -> {
                    // Background push delivery cannot invoke AICore; never trip circuit breaker.
                    return
                }
                GenAiException.ErrorCode.BUSY -> {
                    val shouldCountAsFailure =
                        synchronized(stateLock) {
                            consecutiveBusyCount++
                            consecutiveBusyCount > 1
                        }
                    if (shouldCountAsFailure) recordFailure()
                    return
                }
            }
        }
        synchronized(stateLock) { consecutiveBusyCount = 0 }
        recordFailure()
    }

    private suspend fun probeStatusLive(client: GenAiBackend): Int {
        val observed =
            try {
                withTimeout(statusCheckTimeoutMs) { client.checkStatus() }
            } catch (_: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                FeatureStatus.UNAVAILABLE
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                FeatureStatus.UNAVAILABLE
            }
        cacheStatusIfNegative(observed)
        return observed
    }

    override suspend fun isAvailableFor(source: String, target: String): Boolean {
        if (closed) return false
        if (!GenAiTranslationPrompt.isVerifiedLanguagePair(source, target)) return false
        if (isCircuitOpen()) return false
        if (hasFreshNegativeCache()) return false

        return statusMutex.withLock {
            if (closed || isCircuitOpen() || hasFreshNegativeCache()) return@withLock false
            val client = activeBackend() ?: return@withLock false
            probeStatusLive(client) == FeatureStatus.AVAILABLE
        }
    }

    override suspend fun translateOrNull(text: String, source: String, target: String): String? {
        if (closed) return null
        if (!GenAiTranslationPrompt.isVerifiedLanguagePair(source, target)) return null
        if (!GenAiTranslationPrompt.isEligibleInput(text, source, target)) return null
        if (isCircuitOpen() || hasFreshNegativeCache()) return null

        val masked = GenAiTranslationPrompt.maskTechnicalLiterals(text)
        val prompt = GenAiTranslationPrompt.buildSentencePrompt(masked.masked, source, target)
        val maxTokens = GenAiTranslationPrompt.recommendedMaxOutputTokens(masked.masked)
        val generation = runInference(prompt, maxTokens) ?: return null
        if (generation.truncated) return null

        val validated =
            GenAiTranslationPrompt.validateAndRestoreSentence(
                rawOutput = generation.text,
                originalText = text,
                masked = masked,
                sourceLanguage = source,
                targetLanguage = target,
            )
        if (validated != null) recordSuccess()
        return validated
    }

    override suspend fun translateWordInContextOrNull(
        word: String,
        sentence: String,
        source: String,
        target: String,
    ): String? {
        if (closed) return null
        if (!GenAiTranslationPrompt.isVerifiedLanguagePair(source, target)) return null
        val sanitizedWord = GenAiTranslationPrompt.sanitizeWordForPrompt(word) ?: return null
        if (sentence.length > GenAiTranslationPrompt.MAX_INPUT_CHARS) return null
        if (isCircuitOpen() || hasFreshNegativeCache()) return null

        val maskedSentence = GenAiTranslationPrompt.maskTechnicalLiterals(sentence)
        val prompt =
            GenAiTranslationPrompt.buildWordInContextPrompt(
                word = sanitizedWord,
                maskedSentence = maskedSentence.masked,
                sourceLanguage = source,
                targetLanguage = target,
            )
        val generation =
            runInference(prompt, GenAiTranslationPrompt.WORD_MAX_OUTPUT_TOKENS) ?: return null
        if (generation.truncated) return null

        val validated =
            GenAiTranslationPrompt.validateWordInContext(
                rawOutput = generation.text,
                sourceWord = sanitizedWord,
                sourceLanguage = source,
                targetLanguage = target,
            )
        if (validated != null) recordSuccess()
        return validated
    }

    private suspend fun runInference(prompt: String, maxOutputTokens: Int): GenAiGeneration? =
        inferenceMutex.withLock {
            if (closed || isCircuitOpen() || hasFreshNegativeCache()) return@withLock null
            val client = activeBackend() ?: return@withLock null
            // Always verify FeatureStatus.AVAILABLE live immediately before calling generate so
            // AICore transitioning AVAILABLE -> DOWNLOADABLE can NEVER trigger an implicit
            // download.
            if (probeStatusLive(client) != FeatureStatus.AVAILABLE) return@withLock null
            try {
                val result =
                    withTimeout(inferenceTimeoutMs) { client.generate(prompt, maxOutputTokens) }
                if (result == null) {
                    recordFailure()
                } else {
                    synchronized(stateLock) { consecutiveBusyCount = 0 }
                }
                result
            } catch (_: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                synchronized(stateLock) { consecutiveBusyCount = 0 }
                recordFailure()
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                recordBackendException(error)
                null
            }
        }

    override fun close() {
        val toClose =
            synchronized(stateLock) {
                closed = true
                cachedUnavailableStatus = null
                cachedUnavailableExpiryMs = Long.MIN_VALUE
                val current = backend
                backend = null
                current
            }
        runCatching { toClose?.close() }
    }

    companion object {
        fun createDefault(): GenAiTranslator = GenAiTranslationEngine()
    }
}
