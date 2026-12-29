package co.fallsoft.vipi.pronunciation

import co.fallsoft.vipi.chat.CollabJsonValue

/**
 * Pure cross-platform Wave 3 `voices.vipi.app` dialect-calibrated native-clip signature codec and
 * clean-room ONNX pronunciation pack lifecycle policy (`$0` marginal cost, zero NSE loading, 60s
 * idle session eviction, atomic erasure).
 *
 * Mirrored 1:1 in Swift (`VipiCore.NativeClipSignatureCore`) and pinned to canonical golden vectors
 * in `qa/protocol/native-clip-signature-v1.json`.
 */
object NativeClipSignatureCore {
    const val CURRENT_VERSION = 1
    const val MAX_SIGNATURE_BYTES = 4096
    const val MAX_PHONES = 128
    const val DEFAULT_IDLE_EVICTION_MS = 60_000L
    const val DEFAULT_CALIBRATION_TOLERANCE = 2.2
    const val CONSUMES_IMMERSION_QUOTA = false

    private val LANG_REGEX = Regex("^[a-z]{2,3}(-[a-z0-9]{2,8}){0,2}$")

    enum class PhonationClass(val wire: String) {
        MODAL("modal"),
        CREAKY("creaky"),
        BREATHY("breathy");

        companion object {
            fun fromWire(raw: String): PhonationClass? = entries.firstOrNull { it.wire == raw }
        }
    }

    data class Signature(
        val version: Int = CURRENT_VERSION,
        val language: String,
        val dialect: String,
        val phraseKey: String,
        val ipaTokens: List<String>,
        val phoneBaselineLogProbs: List<Double>,
        val relativeDurationRatios: List<Double>,
        val syllablePitchChao: List<Double>,
        val phonationFlags: List<PhonationClass>,
    ) {
        val hasCreakyPhonation: Boolean
            get() = PhonationClass.CREAKY in phonationFlags

        val hasBreathyPhonation: Boolean
            get() = PhonationClass.BREATHY in phonationFlags
    }

    fun decodeValidated(json: String): Signature? {
        val bytes = json.toByteArray(Charsets.UTF_8)
        if (bytes.isEmpty() || bytes.size > MAX_SIGNATURE_BYTES) return null
        val obj = CollabJsonValue.parse(json) as? CollabJsonValue.Obj ?: return null
        val e = obj.entries
        if (e["version"]?.asLongOrNull()?.toInt() != CURRENT_VERSION) return null
        val lang = normalizeCode(e["language"]?.asStringOrNull()) ?: return null
        val dialect = normalizeCode(e["dialect"]?.asStringOrNull()) ?: return null
        val phraseKey =
            e["phrase_key"]?.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val tokens = parseTokens(e["ipa_tokens"]) ?: return null
        val baselines = parseDoubleList(e["phone_baseline_log_probs"]) ?: return null
        val ratios = parseDoubleList(e["relative_duration_ratios"]) ?: return null
        val pitch = parseDoubleList(e["syllable_pitch_chao"]) ?: return null
        val flags = parsePhonationFlags(e["phonation_flags"]) ?: return null
        if (!areMetricsValid(tokens.size, baselines, ratios, pitch, flags)) return null

        return Signature(
            version = CURRENT_VERSION,
            language = lang,
            dialect = dialect,
            phraseKey = phraseKey,
            ipaTokens = tokens,
            phoneBaselineLogProbs = baselines,
            relativeDurationRatios = ratios,
            syllablePitchChao = pitch,
            phonationFlags = flags,
        )
    }

    private fun parseTokens(raw: CollabJsonValue?): List<String>? {
        val arr = raw as? CollabJsonValue.Arr ?: return null
        if (arr.items.size !in 1..MAX_PHONES) return null
        return arr.items.map { item ->
            item.asStringOrNull()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        }
    }

    private fun parsePhonationFlags(raw: CollabJsonValue?): List<PhonationClass>? {
        val arr = raw as? CollabJsonValue.Arr ?: return null
        return arr.items.map { item ->
            val wire = item.asStringOrNull() ?: return null
            PhonationClass.fromWire(wire) ?: return null
        }
    }

    private fun areMetricsValid(
        count: Int,
        baselines: List<Double>,
        ratios: List<Double>,
        pitch: List<Double>,
        flags: List<PhonationClass>,
    ): Boolean {
        if (baselines.size != count || ratios.size != count || flags.size != count) return false
        if (baselines.any { !it.isFinite() || it > 0.0 }) return false
        if (ratios.any { !it.isFinite() || it <= 0.0 || it > 20.0 }) return false
        return pitch.all { it.isFinite() && it in 0.5..5.5 }
    }

    /**
     * Cross-speaker clip-calibrated margin: positive or zero means native-like within tolerance.
     */
    fun calibratedMargin(
        learnerLogProb: Double,
        nativeBaselineLogProb: Double,
        tolerance: Double = DEFAULT_CALIBRATION_TOLERANCE,
    ): Double = (learnerLogProb - nativeBaselineLogProb) + tolerance

    fun passesCalibratedPhone(
        learnerLogProb: Double,
        nativeBaselineLogProb: Double,
        tolerance: Double = DEFAULT_CALIBRATION_TOLERANCE,
    ): Boolean = calibratedMargin(learnerLogProb, nativeBaselineLogProb, tolerance) >= 0.0

    /**
     * Strict lifecycle guard: never loads ONNX inside iOS NSE (24 MB limit) or unverified packs.
     */
    fun shouldAllowModelLoad(
        isNotificationServiceExtension: Boolean,
        packInstalled: Boolean,
        sha256Verified: Boolean,
    ): Boolean = !isNotificationServiceExtension && packInstalled && sha256Verified

    /** Idle session eviction guard (default 60s) to keep resident RAM low after practice closes. */
    fun shouldEvictIdleSession(
        lastUsedAtMs: Long,
        nowMs: Long,
        idleTimeoutMs: Long = DEFAULT_IDLE_EVICTION_MS,
    ): Boolean {
        if (nowMs < lastUsedAtMs) return false
        return (nowMs - lastUsedAtMs) >= idleTimeoutMs.coerceAtLeast(1L)
    }

    private fun normalizeCode(raw: String?): String? {
        val clean = raw?.trim()?.replace('_', '-')?.lowercase() ?: return null
        return if (clean.length in 2..16 && LANG_REGEX.matches(clean)) clean else null
    }

    private fun parseDoubleList(raw: CollabJsonValue?): List<Double>? {
        val arr = raw as? CollabJsonValue.Arr ?: return null
        return arr.items.map { item ->
            when (item) {
                is CollabJsonValue.DoubleNum -> item.value
                is CollabJsonValue.IntNum -> item.value.toDouble()
                else -> return null
            }
        }
    }
}
