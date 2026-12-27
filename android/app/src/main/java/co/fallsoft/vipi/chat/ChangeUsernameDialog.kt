package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.HandleGenerator
import co.fallsoft.vipi.auth.UsernameAvailabilityReason
import co.fallsoft.vipi.auth.UsernameAvailabilityResult
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

private val USERNAME_PATTERN = Regex("[a-zA-Z][a-zA-Z0-9_]{2,23}")

@Composable
internal fun ChangeUsernameDialog(chat: ChatSession, onDismiss: () -> Unit) {
    val current = chat.profile?.username.orEmpty()
    var username by rememberSaveable(current) { mutableStateOf(current) }
    var availability by remember { mutableStateOf<UsernameAvailabilityResult?>(null) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val nextAllowed = chat.nextUsernameChangeAt
    val inCooldown = nextAllowed != null && nextAllowed.isAfter(Instant.now())
    val normalized = username.trim().lowercase()
    val isChanged = normalized != current
    val formatValid = USERNAME_PATTERN.matches(normalized) && isChanged
    ProfileUsernameAvailabilityEffect(
        chat = chat,
        username = if (isChanged && !inCooldown) normalized else "",
    ) {
        availability = it
    }
    val valid = formatValid && availability?.available != false
    val noticeError = chat.notice
    var lastNoticeError by remember { mutableStateOf(noticeError) }
    if (noticeError != null) lastNoticeError = noticeError
    LaunchedEffect(noticeError) { if (noticeError != null) VipiHaptics.actionReject(view) }
    val formattedDate = nextAllowed?.let {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            .withZone(ZoneId.systemDefault())
            .format(it)
    }

    AlertDialog(
        onDismissRequest = {
            if (!chat.busy) {
                chat.clearProfileNotice()
                onDismiss()
            }
        },
        title = { Text(stringResource(R.string.change_username_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.change_username_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (inCooldown && formattedDate != null) {
                    Text(
                        stringResource(R.string.profile_username_cooldown_until, formattedDate),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("change-username-cooldown"),
                    )
                }
                OutlinedTextField(
                    value = username,
                    onValueChange = {
                        username = it
                        chat.clearProfileNotice()
                    },
                    enabled = !inCooldown && !chat.busy,
                    colors = vipiTextFieldColors(),
                    label = { Text(stringResource(R.string.profile_username_label)) },
                    prefix = { Text("@") },
                    trailingIcon = {
                        IconButton(
                            onClick = {
                                VipiHaptics.selectionTick(view)
                                username = HandleGenerator.generate(excluding = username)
                                chat.clearProfileNotice()
                            },
                            enabled = !inCooldown && !chat.busy,
                            modifier = Modifier.testTag("change-username-shuffle"),
                        ) {
                            Icon(
                                Icons.Outlined.Shuffle,
                                contentDescription =
                                    stringResource(R.string.profile_username_shuffle),
                            )
                        }
                    },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrectEnabled = false,
                        ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("change-username-input"),
                )
                val availabilityMessage =
                    if (formatValid && availability != null) {
                        if (availability?.available == true) {
                            stringResource(R.string.profile_username_available)
                        } else {
                            when (availability?.reason) {
                                UsernameAvailabilityReason.TAKEN ->
                                    stringResource(R.string.profile_username_taken_error)
                                UsernameAvailabilityReason.RESERVED ->
                                    stringResource(R.string.profile_username_reserved_error)
                                UsernameAvailabilityReason.INVALID,
                                UsernameAvailabilityReason.OK,
                                null -> stringResource(R.string.profile_username_chars_error)
                            }
                        }
                    } else null
                AnimatedVisibility(
                    visible = availabilityMessage != null && noticeError == null,
                    enter = VipiMotion.bannerEnter(motionEnabled),
                    exit = VipiMotion.bannerExit(motionEnabled),
                ) {
                    availabilityMessage?.let { msg ->
                        val isAvailable = availability?.available == true
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color =
                                if (isAvailable) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error,
                            modifier =
                                Modifier.testTag(
                                    if (isAvailable) "change-username-available"
                                    else "change-username-availability-error"
                                ),
                        )
                    }
                }
                AnimatedVisibility(
                    visible = noticeError != null,
                    enter = VipiMotion.bannerEnter(motionEnabled),
                    exit = VipiMotion.bannerExit(motionEnabled),
                ) {
                    lastNoticeError?.let { error ->
                        Text(
                            error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("change-username-error"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    scope.launch {
                        if (chat.changeUsername(normalized)) onDismiss()
                    }
                },
                enabled = valid && !inCooldown && !chat.busy,
                modifier = Modifier.testTag("change-username-save"),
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
            ) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}
