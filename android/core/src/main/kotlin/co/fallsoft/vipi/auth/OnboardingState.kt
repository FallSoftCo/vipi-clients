package co.fallsoft.vipi.auth

import java.util.Locale

/**
 * Canonical server-driven account onboarding state returned by `GET /v1/me`, `POST
 * /v1/guest/claim`, and `POST /v1/me/complete-identity`.
 *
 * Routing is driven strictly by this enum—never by display-name or username heuristics.
 */
enum class OnboardingState(val wire: String) {
    GUEST("GUEST"),
    IDENTITY_REQUIRED("IDENTITY_REQUIRED"),
    ACTIVE("ACTIVE");

    val requiresIdentitySetup: Boolean
        get() = this == IDENTITY_REQUIRED

    companion object {
        /**
         * Resolves the onboarding state from the wire field, with backward-compatible fallback for
         * older servers that omit `onboarding_state`: `if (isGuest) GUEST else ACTIVE`.
         */
        fun resolve(raw: String?, isGuest: Boolean): OnboardingState {
            val normalized = raw?.trim()
            return entries.firstOrNull { it.wire == normalized } ?: if (isGuest) GUEST else ACTIVE
        }
    }
}

/** Reasons returned by `GET /v1/me/username-availability?username=...`. */
enum class UsernameAvailabilityReason(val wire: String) {
    OK("ok"),
    INVALID("invalid"),
    RESERVED("reserved"),
    TAKEN("taken");

    companion object {
        fun fromWire(raw: String?): UsernameAvailabilityReason {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT)
            return entries.firstOrNull { it.wire == normalized } ?: INVALID
        }
    }
}

data class UsernameAvailabilityResult(
    val available: Boolean,
    val reason: UsernameAvailabilityReason,
)

sealed interface DisplayNameValidation {
    data class Valid(val normalized: String) : DisplayNameValidation

    data object Empty : DisplayNameValidation

    data class TooLong(val codePointCount: Int, val maxCodePoints: Int) : DisplayNameValidation
}

/**
 * Pure identity onboarding, display-name validation/prefill, and peer contact TTL policies shared
 * by Android app code and JVM unit tests.
 */
object IdentityOnboardingPolicy {
    const val MAX_DISPLAY_NAME_CODE_POINTS = 80
    const val DEFAULT_FALLBACK_DISPLAY_NAME = "Vipi Member"
    const val PEER_CONTACT_STALE_TTL_MS = 24L * 60L * 60L * 1000L

    /**
     * Sanitizes a display name for `/v1/me` and `/v1/me/complete-identity`: collapses whitespace to
     * single spaces, removes control/format/surrogate/private-use/unassigned code points, rejects
     * email-shaped strings, and caps at 80 Unicode code points without splitting surrogate pairs.
     */
    fun sanitizeDisplayName(raw: String?): String? {
        if (raw == null) return null
        val builder = StringBuilder(raw.length)
        var offset = 0
        while (offset < raw.length) {
            val cp = raw.codePointAt(offset)
            val charCount = Character.charCount(cp)
            val type = Character.getType(cp)
            when {
                Character.isWhitespace(cp) || cp == '\n'.code || cp == '\r'.code -> {
                    builder.append(' ')
                }
                type == Character.CONTROL.toInt() ||
                    type == Character.FORMAT.toInt() ||
                    type == Character.SURROGATE.toInt() ||
                    type == Character.PRIVATE_USE.toInt() ||
                    type == Character.UNASSIGNED.toInt() -> Unit
                else -> builder.appendCodePoint(cp)
            }
            offset += charCount
        }
        val collapsed = builder.toString().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        if (collapsed.isEmpty() || looksLikeEmailAddress(collapsed)) return null
        val total = collapsed.codePointCount(0, collapsed.length)
        if (total <= MAX_DISPLAY_NAME_CODE_POINTS) return collapsed
        val endIndex = collapsed.offsetByCodePoints(0, MAX_DISPLAY_NAME_CODE_POINTS)
        return collapsed.substring(0, endIndex).trim().takeIf { it.isNotEmpty() }
    }

    /**
     * Converts a suggested handle into a clean human-readable display name: `cedar_brook_48291` ->
     * `"Cedar Brook"`, `cedar_brook` -> `"Cedar Brook"`.
     */
    fun displayNameFromHandle(handle: String): String {
        val normalized = handle.trim().lowercase(Locale.ROOT).removePrefix("@")
        val words =
            normalized
                .split('_')
                .filter { part -> part.length >= 2 && part.all { it in 'a'..'z' } }
                .take(2)
        if (words.isNotEmpty()) {
            val candidate =
                words.joinToString(" ") { word ->
                    word.replaceFirstChar { ch -> ch.titlecase(Locale.ROOT) }
                }
            sanitizeDisplayName(candidate)?.let {
                return it
            }
        }
        return DEFAULT_FALLBACK_DISPLAY_NAME
    }

    /**
     * Exact prefill rule for unified Identity Setup:
     * 1. Provider-supplied display name (Apple / Google / WorkOS) if non-blank & sanitized, OR
     * 2. Suggested handle reformatted into a clean human name (`cedar_brook` -> `"Cedar Brook"`).
     */
    fun resolveIdentitySetupDisplayName(
        providerSuggestedName: String?,
        suggestedHandle: String,
    ): String = sanitizeDisplayName(providerSuggestedName) ?: displayNameFromHandle(suggestedHandle)

    /** Validates user-edited display names (1..80 trimmed code points, zero control chars). */
    fun validateDisplayName(raw: String): DisplayNameValidation {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return DisplayNameValidation.Empty
        val count = trimmed.codePointCount(0, trimmed.length)
        if (count > MAX_DISPLAY_NAME_CODE_POINTS) {
            return DisplayNameValidation.TooLong(count, MAX_DISPLAY_NAME_CODE_POINTS)
        }
        return DisplayNameValidation.Valid(trimmed)
    }

    /** Bounded 24-hour stale-while-revalidate predicate for cached peer contact records. */
    fun isPeerContactStale(
        lastFetchedAtMs: Long?,
        nowMs: Long,
        ttlMs: Long = PEER_CONTACT_STALE_TTL_MS,
    ): Boolean {
        if (lastFetchedAtMs == null || lastFetchedAtMs <= 0L) return true
        return (nowMs - lastFetchedAtMs) >= ttlMs
    }

    /** Whether a cached or freshly parsed contact profile has valid display metadata. */
    fun isValidPeerProfile(username: String, displayName: String): Boolean {
        if (!HandleGenerator.pattern.matches(username)) return false
        val trimmed = displayName.trim()
        if (trimmed.isEmpty()) return false
        val count = trimmed.codePointCount(0, trimmed.length)
        if (count > MAX_DISPLAY_NAME_CODE_POINTS) return false
        return trimmed.none { Character.isISOControl(it) }
    }

    private fun looksLikeEmailAddress(value: String): Boolean {
        if (' ' in value) return false
        val at = value.indexOf('@')
        if (at <= 0 || at != value.lastIndexOf('@')) return false
        val domain = value.substring(at + 1)
        return '.' in domain && !domain.startsWith('.') && !domain.endsWith('.')
    }
}
