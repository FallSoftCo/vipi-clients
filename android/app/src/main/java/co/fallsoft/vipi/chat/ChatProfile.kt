package co.fallsoft.vipi.chat

import co.fallsoft.vipi.auth.OnboardingState
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import org.json.JSONObject

internal data class ChatProfile(
    val id: UUID,
    val username: String,
    val displayName: String,
    val isGuest: Boolean = false,
    val onboardingState: OnboardingState = OnboardingState.resolve(null, isGuest),
) {
    fun json(): JSONObject {
        val obj =
            JSONObject()
                .put("id", id)
                .put("username", username)
                .put("display_name", displayName)
                .put("onboarding_state", onboardingState.wire)
        if (isGuest) obj.put("is_guest", true)
        return obj
    }

    companion object {
        fun parse(value: JSONObject): ChatProfile {
            val isGuest = value.optBoolean("is_guest", false)
            val rawState =
                if (value.has("onboarding_state") && !value.isNull("onboarding_state")) {
                    value.optString("onboarding_state", "")
                } else null
            return ChatProfile(
                id = UUID.fromString(value.getString("id")),
                username = value.getString("username"),
                displayName = value.getString("display_name"),
                isGuest = isGuest,
                onboardingState = OnboardingState.resolve(rawState, isGuest),
            )
        }
    }
}

/** A displayed @ prefix is accepted for lookup only; the stored username stays canonical. */
internal fun normalizeLookupUsername(input: String): String {
    val normalized = input.trim().lowercase().removePrefix("@")
    if (!normalized.matches(Regex("[a-z][a-z0-9_]{2,23}")))
        throw ServiceFailure(0, "invalid_username")
    return normalized
}
