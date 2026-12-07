package co.fallsoft.vipi.auth

import co.fallsoft.vipi.R
import co.fallsoft.vipi.speech.PrivateSpeechCache
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException

internal enum class MagicAuthStartResult {
    CODE_SENT,
    FALLBACK_TO_BROWSER,
    FAILED,
}

private val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
private val CODE_PATTERN = Regex("^\\d{6}$")

internal suspend fun Authentication.requestMagicAuthCode(email: String): MagicAuthStartResult {
    if (busy) return MagicAuthStartResult.FAILED
    val normalized = email.trim().lowercase()
    if (!EMAIL_PATTERN.matches(normalized)) {
        error = appContext.getString(R.string.auth_invalid_email)
        return MagicAuthStartResult.FAILED
    }
    busy = true
    error = null
    return try {
        ServiceClient(this, "").startMagicAuth(normalized)
        MagicAuthStartResult.CODE_SENT
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: ServiceFailure) {
        when (failure.code) {
            "magic_auth_unavailable" -> MagicAuthStartResult.FALLBACK_TO_BROWSER
            "invalid_email" -> {
                error = appContext.getString(R.string.auth_invalid_email)
                MagicAuthStartResult.FAILED
            }
            "too_many_requests" -> {
                error = appContext.getString(R.string.auth_too_many_attempts)
                MagicAuthStartResult.FAILED
            }
            else -> {
                error = appContext.getString(R.string.auth_verify_failed)
                MagicAuthStartResult.FAILED
            }
        }
    } catch (_: Exception) {
        error = appContext.getString(R.string.auth_verify_failed)
        MagicAuthStartResult.FAILED
    } finally {
        busy = false
    }
}

internal suspend fun Authentication.verifyMagicAuthCode(
    email: String,
    code: String,
    expectedUser: String? = null,
): Boolean {
    if (busy) return false
    val normalizedEmail = email.trim().lowercase()
    val normalizedCode = code.trim()
    if (!EMAIL_PATTERN.matches(normalizedEmail)) {
        error = appContext.getString(R.string.auth_invalid_email)
        return false
    }
    if (!CODE_PATTERN.matches(normalizedCode)) {
        error = appContext.getString(R.string.auth_invalid_code)
        return false
    }
    busy = true
    error = null
    val started = generation
    return try {
        val result = ServiceClient(this, "").verifyMagicAuth(normalizedEmail, normalizedCode)
        val resultUser = result.getString("user_id")
        val authority = IdentityAuthority.configured(result.getString("client_id"))
        if (started != generation) throw Authentication.SignInRequired()
        val boundUser = expectedUser ?: userID
        if (boundUser != null && boundUser != resultUser) {
            error = appContext.getString(R.string.auth_same_account_required)
            return false
        }
        val existing = records.read("session")
        if (
            existing != null &&
                (IdentityAuthority.read(existing) != authority ||
                    existing.getString("userID") != resultUser)
        ) {
            error = appContext.getString(R.string.auth_same_account_required)
            return false
        }
        if (userID != resultUser) PrivateSpeechCache.erase(application)
        records.write("session", sessionRecord(result, resultUser, authority))
        generation = UUID.randomUUID()
        userID = resultUser
        signInRevision++
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: ServiceFailure) {
        error =
            when (failure.code) {
                "invalid_magic_code",
                "invalid_request" -> appContext.getString(R.string.auth_invalid_code)
                "too_many_requests" -> appContext.getString(R.string.auth_too_many_attempts)
                else -> appContext.getString(R.string.auth_verify_failed)
            }
        false
    } catch (_: Exception) {
        error = appContext.getString(R.string.auth_verify_failed)
        false
    } finally {
        busy = false
    }
}
