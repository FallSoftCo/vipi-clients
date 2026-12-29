package co.fallsoft.vipi.immersion

import kotlin.math.exp

data class VocabEncounter(
    val count: Int,
    val lastEncounteredAtMs: Long,
    val producedCount: Int = 0,
    val lastProducedAtMs: Long? = null,
)

enum class VocabProductionStage(val wire: String) {
    LEARNING_RECEPTIVE("learning_receptive"),
    READY_TO_PRODUCE("ready_to_produce"),
    PRACTICING_PRODUCTION("practicing_production"),
    ACTIVE_MASTERED("active_mastered"),
}

/**
 * Pure JVM spaced-repetition & familiarity scorer.
 *
 * Boost peaks occur around `1 day`, `3 days`, and `7 days` after an encounter (`PhotoVision` label
 * or prior chat word) so Shallow mode quietly prioritizes timely re-exposure without any extra UI.
 * Words at or above [FAMILIARITY_THRESHOLD] (`5`) graduate off automatic training-wheel highlights
 * and readings, and enter [VocabProductionStage.READY_TO_PRODUCE] until actively used.
 */
object SpacedExposureScorer {
    const val DAY_MS = 86_400_000L
    const val DEFAULT_FAMILIARITY_THRESHOLD = 5
    const val DEFAULT_PRODUCTION_MASTERY_THRESHOLD = 3
    const val ACTIVE_HIGHLIGHT_ALPHA = 1.0f
    const val GRADUATED_HIGHLIGHT_ALPHA = 0.24f

    fun productionStage(
        receptiveCount: Int,
        producedCount: Int,
        familiarityThreshold: Int = DEFAULT_FAMILIARITY_THRESHOLD,
        masteryThreshold: Int = DEFAULT_PRODUCTION_MASTERY_THRESHOLD,
    ): VocabProductionStage =
        when {
            producedCount >= masteryThreshold -> VocabProductionStage.ACTIVE_MASTERED
            producedCount > 0 -> VocabProductionStage.PRACTICING_PRODUCTION
            isFamiliarityGraduated(receptiveCount, familiarityThreshold) ->
                VocabProductionStage.READY_TO_PRODUCE
            else -> VocabProductionStage.LEARNING_RECEPTIVE
        }

    fun needsProductionNudge(
        receptiveCount: Int,
        producedCount: Int,
        familiarityThreshold: Int = DEFAULT_FAMILIARITY_THRESHOLD,
    ): Boolean =
        productionStage(receptiveCount, producedCount, familiarityThreshold) ==
            VocabProductionStage.READY_TO_PRODUCE

    private const val PEAK_1_DAY = 1.0
    private const val PEAK_1_WEIGHT = 1.00
    private const val PEAK_1_SIGMA = 0.45

    private const val PEAK_3_DAYS = 3.0
    private const val PEAK_3_WEIGHT = 0.90
    private const val PEAK_3_SIGMA = 0.65

    private const val PEAK_7_DAYS = 7.0
    private const val PEAK_7_WEIGHT = 0.80
    private const val PEAK_7_SIGMA = 0.95

    private const val RECENT_BASE_WEIGHT = 0.22
    private const val RECENT_DECAY_DAYS = 0.45

    fun isFamiliarityGraduated(
        encounterCount: Int,
        familiarityThreshold: Int = DEFAULT_FAMILIARITY_THRESHOLD,
    ): Boolean = encounterCount >= familiarityThreshold

    fun shouldShowAutomaticReading(
        encounterCount: Int,
        familiarityThreshold: Int = DEFAULT_FAMILIARITY_THRESHOLD,
    ): Boolean = encounterCount < familiarityThreshold

    fun highlightAlpha(
        encounterCount: Int,
        familiarityThreshold: Int = DEFAULT_FAMILIARITY_THRESHOLD,
    ): Float =
        if (isFamiliarityGraduated(encounterCount, familiarityThreshold)) {
            GRADUATED_HIGHLIGHT_ALPHA
        } else {
            ACTIVE_HIGHLIGHT_ALPHA
        }

    fun exposureBoost(
        lastEncounteredAtMs: Long,
        nowMs: Long,
        encounterCount: Int = 1,
        familiarityThreshold: Int = DEFAULT_FAMILIARITY_THRESHOLD,
    ): Double {
        if (encounterCount <= 0 || lastEncounteredAtMs <= 0L) return 0.0
        val elapsedMs = nowMs - lastEncounteredAtMs
        if (elapsedMs < 0L) return 0.0
        val days = elapsedMs.toDouble() / DAY_MS.toDouble()

        val p1 = PEAK_1_WEIGHT * gaussian(days, PEAK_1_DAY, PEAK_1_SIGMA)
        val p3 = PEAK_3_WEIGHT * gaussian(days, PEAK_3_DAYS, PEAK_3_SIGMA)
        val p7 = PEAK_7_WEIGHT * gaussian(days, PEAK_7_DAYS, PEAK_7_SIGMA)
        val recent = RECENT_BASE_WEIGHT * exp(-days / RECENT_DECAY_DAYS)
        val rawBoost = maxOf(p1, p3, p7) + recent * 0.25
        val familiarityFactor =
            if (isFamiliarityGraduated(encounterCount, familiarityThreshold)) 0.1 else 1.0
        val score = rawBoost * familiarityFactor
        return if (score < 0.01) 0.0 else score
    }

    fun <T> prioritizeCandidates(
        candidates: List<T>,
        nowMs: Long,
        baseStartIndex: Int,
        encounterFor: (T) -> VocabEncounter?,
        familiarityThreshold: Int = DEFAULT_FAMILIARITY_THRESHOLD,
    ): List<T> {
        if (candidates.size <= 1) return candidates
        val safeStart = ((baseStartIndex % candidates.size) + candidates.size) % candidates.size
        val rotated =
            candidates.indices.map { offset -> candidates[(safeStart + offset) % candidates.size] }
        val scored = rotated.map { item ->
            val encounter = encounterFor(item)
            val boost =
                if (encounter == null) 0.0
                else
                    exposureBoost(
                        encounter.lastEncounteredAtMs,
                        nowMs,
                        encounter.count,
                        familiarityThreshold,
                    )
            item to boost
        }
        if (scored.none { it.second > 0.0 }) return rotated
        return scored.sortedByDescending { it.second }.map { it.first }
    }

    private fun gaussian(x: Double, center: Double, sigma: Double): Double {
        val z = (x - center) / sigma
        return exp(-0.5 * z * z)
    }
}
