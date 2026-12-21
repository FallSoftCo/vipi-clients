package co.fallsoft.vipi.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.ui.PrimaryButton

internal fun shouldShowReauthSignOut(
    hasChat: Boolean,
    needsReauthentication: Boolean,
    hasSignOutAction: Boolean,
): Boolean = hasChat && needsReauthentication && hasSignOutAction

@Composable
internal fun ReauthenticationCard(
    chat: ChatSession,
    busy: Boolean,
    error: String?,
    onSignOut: (() -> Unit)? = null,
    signOutEnabled: Boolean = !busy,
    signIn: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.reauth_reconnect_detail))
        PrimaryButton(stringResource(R.string.auth_sign_in_again), busy = busy) {
            signIn(chat.userID)
        }
        error?.let { Text(it) }
        if (
            shouldShowReauthSignOut(
                hasChat = true,
                needsReauthentication = chat.needsReauthentication,
                hasSignOutAction = onSignOut != null,
            )
        ) {
            TextButton(
                onClick = { onSignOut?.invoke() },
                enabled = signOutEnabled,
                modifier = Modifier.testTag("reauth-sign-out"),
            ) {
                Text(stringResource(R.string.auth_sign_out_action))
            }
        }
    }
}
