package co.fallsoft.vipi.auth

import android.content.Context
import co.fallsoft.vipi.chat.ChatProfile
import com.android.installreferrer.api.InstallReferrerClient
import com.android.installreferrer.api.InstallReferrerStateListener
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

internal data class PendingInvitation(
    val token: String,
    val owner: String?,
    val inviter: ChatProfile? = null,
    val isGroup: Boolean = false,
    val inviterName: String? = null,
) {
    fun json() =
        JSONObject()
            .put("token", token)
            .put("owner", owner)
            .put("inviter", inviter?.json())
            .put("is_group", isGroup)
            .put("inviter_name", inviterName)

    companion object {
        fun from(json: JSONObject) =
            PendingInvitation(
                json.getString("token"),
                json.optString("owner").takeIf(String::isNotEmpty),
                json.optJSONObject("inviter")?.let(ChatProfile::parse),
                json.optBoolean("is_group", false),
                json.optString("inviter_name").takeIf(String::isNotEmpty),
            )
    }
}

/**
 * Null leaves temporary Play Store failures eligible for the next launch. An empty result is final.
 */
internal suspend fun playInstallReferrer(context: Context): String? {
    val client = InstallReferrerClient.newBuilder(context.applicationContext).build()
    try {
        val status =
            withTimeoutOrNull(5_000) {
                suspendCancellableCoroutine<Int> { continuation ->
                    client.startConnection(
                        object : InstallReferrerStateListener {
                            override fun onInstallReferrerSetupFinished(responseCode: Int) {
                                if (continuation.isActive) continuation.resume(responseCode)
                            }

                            override fun onInstallReferrerServiceDisconnected() = Unit
                        }
                    )
                }
            }
        return when (status) {
            InstallReferrerClient.InstallReferrerResponse.OK ->
                withContext(Dispatchers.IO) { client.installReferrer.installReferrer }
            InstallReferrerClient.InstallReferrerResponse.FEATURE_NOT_SUPPORTED -> ""
            else -> null
        }
    } finally {
        client.endConnection()
    }
}
