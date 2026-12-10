package co.fallsoft.vipi.immersion

import com.google.mlkit.genai.common.FeatureStatus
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
 * Abstraction for Tier 0 on-device GenAI translation (zero app storage via Android AICore).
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

internal interface GenAiBackend : AutoCloseable {
    suspend fun checkStatus(): Int

    suspend fun generate(prompt: String, maxOutputTokens: Int): String?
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

    override suspend fun generate(prompt: String, maxOutputTokens: Int): String? {
        val client = clientOrNull() ?: return null
        val request =
            generateContentRequest(TextPart(prompt)) {
                temperature = 0.0f
                topK = 1
                candidateCount = 1
                this.maxOutputTokens = maxOutputTokens
                enableThinking = false
            }
        val response = client.generateContent(request)
        return response.candidates.firstOrNull()?.text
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
 * - Strictly passive availability checks (`FeatureStatus.AVAILABLE` only; never invokes download).
 * - Bounded TTL availability caching so unsupported devices pay zero repeated IPC overhead.
 * - Bounded per-call inference timeout and serialized execution.
 * - Consecutive-failure circuit breaker with automatic cooldown recovery.
 * - Hardened `<msg>...</msg>` framing, literal masking, and strict output validation via
 *   [GenAiTranslationPrompt].
 */
internal class GenAiTranslationEngine(
    private val backendFactory: () -> GenAiBackend = { MlKitGenAiBackend() },
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val statusCheckTimeoutMs: Long = 2_000L,
    private val inferenceTimeoutMs: Long = 9_000L,
    private val availableCacheTtlMs: Long = 300_000L,
    private val unavailableCacheTtlMs: Long = 60_000L,
    private val failureThreshold: Int = 3,
    private val circuitCooldownMs: Long = 120_000L,
) : GenAiTranslator {
    private val stateLock = Any()
    private val statusMutex = Mutex()
    private val inferenceMutex = Mutex()

    @Volatile private var closed = false
    private var backend: GenAiBackend? = null
    private var cachedStatus: Int? = null
    private var cachedStatusExpiryMs: Long = Long.MIN_VALUE
    private var consecutiveFailures: Int = 0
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
            false
        }

    private fun recordFailure() {
        synchronized(stateLock) {
            consecutiveFailures++
            if (consecutiveFailures >= failureThreshold) {
                circuitOpenUntilMs = nowMs() + circuitCooldownMs
            }
        }
    }

    private fun recordSuccess() {
        synchronized(stateLock) {
            consecutiveFailures = 0
            circuitOpenUntilMs = Long.MIN_VALUE
        }
    }

    override suspend fun isAvailableFor(source: String, target: String): Boolean {
        if (closed) return false
        val src = canonicalLanguageTag(source)
        val dst = canonicalLanguageTag(target)
        if (src.isBlank() || dst.isBlank() || src == dst) return false
        if (isCircuitOpen()) return false

        val now = nowMs()
        synchronized(stateLock) {
            val cached = cachedStatus
            if (cached != null && now < cachedStatusExpiryMs) {
                return cached == FeatureStatus.AVAILABLE
            }
        }

        return statusMutex.withLock {
            if (closed || isCircuitOpen()) return@withLock false
            val lockedNow = nowMs()
            synchronized(stateLock) {
                val cached = cachedStatus
                if (cached != null && lockedNow < cachedStatusExpiryMs) {
                    return@withLock cached == FeatureStatus.AVAILABLE
                }
            }
            val observed =
                try {
                    val client = activeBackend() ?: return@withLock false
                    withTimeout(statusCheckTimeoutMs) { client.checkStatus() }
                } catch (_: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    FeatureStatus.UNAVAILABLE
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    FeatureStatus.UNAVAILABLE
                }
            val ttl =
                if (observed == FeatureStatus.AVAILABLE) availableCacheTtlMs
                else unavailableCacheTtlMs
            synchronized(stateLock) {
                cachedStatus = observed
                cachedStatusExpiryMs = nowMs() + ttl
            }
            observed == FeatureStatus.AVAILABLE
        }
    }

    override suspend fun translateOrNull(text: String, source: String, target: String): String? {
        if (closed) return null
        if (!GenAiTranslationPrompt.isEligibleInput(text, source, target)) return null
        if (!isAvailableFor(source, target)) return null

        val masked = GenAiTranslationPrompt.maskTechnicalLiterals(text)
        val prompt = GenAiTranslationPrompt.buildSentencePrompt(masked.masked, source, target)
        val maxTokens = GenAiTranslationPrompt.recommendedMaxOutputTokens(masked.masked)
        val raw = runInference(prompt, maxTokens) ?: return null
        val validated =
            GenAiTranslationPrompt.validateAndRestoreSentence(
                rawOutput = raw,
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
        val trimmedWord = word.trim()
        if (trimmedWord.isEmpty() || sentence.length > GenAiTranslationPrompt.MAX_INPUT_CHARS) {
            return null
        }
        if (!isAvailableFor(source, target)) return null

        val maskedSentence = GenAiTranslationPrompt.maskTechnicalLiterals(sentence)
        val prompt =
            GenAiTranslationPrompt.buildWordInContextPrompt(
                word = trimmedWord,
                maskedSentence = maskedSentence.masked,
                sourceLanguage = source,
                targetLanguage = target,
            )
        val raw = runInference(prompt, GenAiTranslationPrompt.WORD_MAX_OUTPUT_TOKENS) ?: return null
        val validated =
            GenAiTranslationPrompt.validateWordInContext(
                rawOutput = raw,
                sourceWord = trimmedWord,
                sourceLanguage = source,
                targetLanguage = target,
            )
        if (validated != null) recordSuccess()
        return validated
    }

    private suspend fun runInference(prompt: String, maxOutputTokens: Int): String? =
        inferenceMutex.withLock {
            if (closed || isCircuitOpen()) return@withLock null
            val client = activeBackend() ?: return@withLock null
            try {
                val raw =
                    withTimeout(inferenceTimeoutMs) { client.generate(prompt, maxOutputTokens) }
                if (raw == null) {
                    recordFailure()
                }
                raw
            } catch (_: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                recordFailure()
                null
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                recordFailure()
                null
            }
        }

    override fun close() {
        val toClose =
            synchronized(stateLock) {
                closed = true
                cachedStatus = null
                cachedStatusExpiryMs = Long.MIN_VALUE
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
