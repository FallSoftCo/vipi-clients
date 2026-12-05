package co.fallsoft.vipi

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

@Composable
internal fun ReauthenticationCard(
    chat: ChatSession,
    busy: Boolean,
    error: String?,
    signIn: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.reauth_reconnect_detail))
        PrimaryButton(stringResource(R.string.auth_sign_in_again), busy = busy) {
            signIn(chat.userID)
        }
        error?.let { Text(it) }
    }
}
