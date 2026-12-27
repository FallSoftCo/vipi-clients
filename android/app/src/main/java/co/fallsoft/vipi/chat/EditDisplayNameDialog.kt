package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.DisplayNameValidation
import co.fallsoft.vipi.auth.IdentityOnboardingPolicy
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiTextFieldColors
import kotlinx.coroutines.launch

/**
 * Clean warm-paper modal dialog triggered directly by tapping the user's own display name header
 * (Settings or `VipiProfileShell(.self)`). Zero redundant "Display name" Settings row!
 */
@Composable
internal fun EditDisplayNameDialog(
    chat: ChatSession,
    onDismiss: () -> Unit,
) {
    val current = chat.profile?.displayName.orEmpty()
    var name by rememberSaveable(current) { mutableStateOf(current) }
    var attemptedSave by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val validation = IdentityOnboardingPolicy.validateDisplayName(name)
    val charCount = name.codePointCount(0, name.length)
    val localError =
        when (validation) {
            is DisplayNameValidation.Valid -> null
            DisplayNameValidation.Empty ->
                if (attemptedSave) stringResource(R.string.profile_name_empty_error) else null
            is DisplayNameValidation.TooLong ->
                stringResource(
                    R.string.profile_name_too_long_error,
                    validation.codePointCount,
                    validation.maxCodePoints,
                )
        }
    val serverError =
        chat.notice?.takeIf {
            chat.lastProfileErrorCode in setOf("invalid_display_name", "display_name_too_long") ||
                chat.lastProfileErrorCode != null
        }
    val shownError = localError ?: serverError
    val canSave =
        validation is DisplayNameValidation.Valid &&
            validation.normalized != current.trim() &&
            !chat.busy

    LaunchedEffect(shownError) {
        if (shownError != null) VipiHaptics.actionReject(view)
    }

    AlertDialog(
        onDismissRequest = {
            if (!chat.busy) {
                chat.clearProfileNotice()
                onDismiss()
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text(stringResource(R.string.edit_display_name_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.edit_display_name_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        chat.clearProfileNotice()
                    },
                    enabled = !chat.busy,
                    colors = vipiTextFieldColors(),
                    label = { Text(stringResource(R.string.profile_name_label)) },
                    isError = shownError != null,
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                    supportingText = {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                stringResource(
                                    R.string.profile_char_count,
                                    charCount,
                                    IdentityOnboardingPolicy.MAX_DISPLAY_NAME_CODE_POINTS,
                                ),
                                color =
                                    if (
                                        charCount >
                                            IdentityOnboardingPolicy.MAX_DISPLAY_NAME_CODE_POINTS
                                    )
                                        MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("edit-display-name-input"),
                )
                AnimatedVisibility(
                    visible = shownError != null,
                    enter = VipiMotion.bannerEnter(motionEnabled),
                    exit = VipiMotion.bannerExit(motionEnabled),
                ) {
                    shownError?.let { error ->
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("edit-display-name-error"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    attemptedSave = true
                    if (validation is DisplayNameValidation.Valid) {
                        scope.launch {
                            if (chat.changeDisplayName(validation.normalized)) {
                                VipiHaptics.selectionTick(view)
                                onDismiss()
                            }
                        }
                    } else {
                        VipiHaptics.actionReject(view)
                    }
                },
                enabled = canSave,
                modifier = Modifier.testTag("edit-display-name-save"),
            ) {
                if (chat.busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                else Text(stringResource(R.string.change_username_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    chat.clearProfileNotice()
                    onDismiss()
                },
                enabled = !chat.busy,
                modifier = Modifier.testTag("edit-display-name-cancel"),
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
