package co.fallsoft.vipi.auth

import co.fallsoft.vipi.R
import co.fallsoft.vipi.transport.ServiceClient
import co.fallsoft.vipi.transport.ServiceFailure
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

internal enum class MagicAuthStartResult {
    CODE_SENT,
    FALLBACK_TO_BROWSER,
    FAILED,
}

private val EMAIL_PATTERN = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
private val CODE_PATTERN = Regex("^\\d{6}$")

internal suspend fun Authentication.requestMagicAuthCode(
    email: String,
    serviceClientFactory: () -> ServiceClient = { ServiceClient(this, "") },
): MagicAuthStartResult {
    if (busy) return MagicAuthStartResult.FAILED
    val normalized = email.trim().lowercase()
    if (!EMAIL_PATTERN.matches(normalized)) {
        error = appContextOrNull?.getString(R.string.auth_invalid_email) ?: "Invalid email"
        return MagicAuthStartResult.FAILED
    }
    busy = true
    error = null
    return try {
        serviceClientFactory().startMagicAuth(normalized)
        MagicAuthStartResult.CODE_SENT
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: ServiceFailure) {
        when (failure.code) {
            "magic_auth_unavailable" -> MagicAuthStartResult.FALLBACK_TO_BROWSER
            "invalid_email" -> {
                error = appContextOrNull?.getString(R.string.auth_invalid_email) ?: "Invalid email"
                MagicAuthStartResult.FAILED
            }
            "too_many_requests" -> {
                error =
                    appContextOrNull?.getString(R.string.auth_too_many_attempts)
                        ?: "Too many attempts"
                MagicAuthStartResult.FAILED
            }
            else -> {
                error =
                    appContextOrNull?.getString(R.string.auth_verify_failed)
                        ?: "Verification failed"
                MagicAuthStartResult.FAILED
            }
        }
    } catch (_: Exception) {
        error = appContextOrNull?.getString(R.string.auth_verify_failed) ?: "Verification failed"
        MagicAuthStartResult.FAILED
    } finally {
        busy = false
    }
}

private suspend fun dispatchMagicGuestClaim(
    auth: Authentication,
    result: JSONObject,
    resultUser: String,
    authority: IdentityAuthority,
): Boolean {
    val handler = auth.guestClaimHandler
    if (handler == null) {
        auth.error =
            auth.appContextOrNull?.getString(R.string.auth_verify_failed) ?: "Verification failed"
        return false
    }
    return handler(result, resultUser, authority)
}

internal suspend fun Authentication.verifyMagicAuthCode(
    email: String,
    code: String,
    expectedUser: String? = null,
    serviceClientFactory: () -> ServiceClient = { ServiceClient(this, "") },
): Boolean {
    if (busy) return false
    val normalizedEmail = email.trim().lowercase()
    val normalizedCode = code.trim()
    if (!EMAIL_PATTERN.matches(normalizedEmail)) {
        error = appContextOrNull?.getString(R.string.auth_invalid_email) ?: "Invalid email"
        return false
    }
    if (!CODE_PATTERN.matches(normalizedCode)) {
        error = appContextOrNull?.getString(R.string.auth_invalid_code) ?: "Invalid code"
        return false
    }
    busy = true
    error = null
    val started = generation
    return try {
        val result = serviceClientFactory().verifyMagicAuth(normalizedEmail, normalizedCode)
        val resultUser = result.getString("user_id")
        val authority = IdentityAuthority.configured(result.getString("client_id"))
        if (isGuest && expectedUser == null) {
            return dispatchMagicGuestClaim(this, result, resultUser, authority)
        }
        val boundUser = expectedUser ?: userID
        if (boundUser != null && boundUser != resultUser) {
            error =
                appContextOrNull?.getString(R.string.auth_same_account_required)
                    ?: "Same account required"
            return false
        }
        val nextRecord = sessionRecord(result, resultUser, authority)
        if (!commitInteractiveSession(started, resultUser, authority, nextRecord)) {
            error =
                appContextOrNull?.getString(R.string.auth_same_account_required)
                    ?: "Same account required"
            return false
        }
        true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: ServiceFailure) {
        error =
            when (failure.code) {
                "invalid_magic_code",
                "invalid_request" ->
                    appContextOrNull?.getString(R.string.auth_invalid_code) ?: "Invalid code"
                "too_many_requests" ->
                    appContextOrNull?.getString(R.string.auth_too_many_attempts)
                        ?: "Too many attempts"
                else ->
                    appContextOrNull?.getString(R.string.auth_verify_failed)
                        ?: "Verification failed"
            }
        false
    } catch (_: Exception) {
        error = appContextOrNull?.getString(R.string.auth_verify_failed) ?: "Verification failed"
        false
    } finally {
        busy = false
    }
}
