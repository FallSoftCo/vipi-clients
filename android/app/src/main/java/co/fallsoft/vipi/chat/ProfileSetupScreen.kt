package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.HandleGenerator
import co.fallsoft.vipi.auth.IdentityOnboardingPolicy
import co.fallsoft.vipi.auth.ReauthenticationCard
import co.fallsoft.vipi.auth.UsernameAvailabilityReason
import co.fallsoft.vipi.auth.UsernameAvailabilityResult
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPressScale
import co.fallsoft.vipi.ui.vipiPrimaryBusyButtonColors
import co.fallsoft.vipi.ui.vipiTextFieldColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PROFILE_NAME_MAX_LENGTH = 80
private const val PROFILE_USERNAME_MIN_LENGTH = 3
private const val PROFILE_USERNAME_MAX_LENGTH = 24
private val PROFILE_USERNAME_REGEX = Regex("[a-zA-Z][a-zA-Z0-9_]{2,23}")

private data class ProfileFieldFeedback(
    val message: String? = null,
    val isError: Boolean = false,
    val isValid: Boolean = false,
    val isServerError: Boolean = false,
)

private fun isAsciiLetter(ch: Char): Boolean = ch in 'a'..'z' || ch in 'A'..'Z'

private fun isAllowedUsernameChar(ch: Char): Boolean =
    isAsciiLetter(ch) || ch in '0'..'9' || ch == '_'

@Composable
private fun rememberProfileNameError(
    name: String,
    blurred: Boolean,
    serverCode: String?,
    serverNotice: String?,
): String? =
    when {
        name.length > PROFILE_NAME_MAX_LENGTH ->
            stringResource(
                R.string.profile_name_too_long_error,
                name.length,
                PROFILE_NAME_MAX_LENGTH,
            )
        blurred && name.isBlank() -> stringResource(R.string.profile_name_empty_error)
        serverCode in setOf("invalid_display_name", "display_name_too_long") &&
            serverNotice != null -> serverNotice
        else -> null
    }

@Composable
private fun rememberProfileUsernameFeedback(
    username: String,
    blurred: Boolean,
    serverErrorForSubmitted: Pair<String?, String?>,
    availability: UsernameAvailabilityResult? = null,
): ProfileFieldFeedback {
    val (serverCode, serverNotice) = serverErrorForSubmitted
    val isUsernameServerError =
        serverCode in setOf("username_unavailable", "username_taken", "invalid_username") &&
            serverNotice != null
    return when {
        username.startsWith("@") ->
            ProfileFieldFeedback(
                message = stringResource(R.string.profile_username_has_at_error),
                isError = true,
            )
        username.any { it.isWhitespace() } ->
            ProfileFieldFeedback(
                message = stringResource(R.string.profile_username_whitespace_error),
                isError = true,
            )
        username.any { !isAllowedUsernameChar(it) } ->
            ProfileFieldFeedback(
                message = stringResource(R.string.profile_username_chars_error),
                isError = true,
            )
        username.isNotEmpty() && !isAsciiLetter(username.first()) ->
            ProfileFieldFeedback(
                message = stringResource(R.string.profile_username_start_letter_error),
                isError = true,
            )
        username.length > PROFILE_USERNAME_MAX_LENGTH ->
            ProfileFieldFeedback(
                message =
                    stringResource(
                        R.string.profile_username_too_long_error,
                        username.length,
                        PROFILE_USERNAME_MAX_LENGTH,
                    ),
                isError = true,
            )
        isUsernameServerError ->
            ProfileFieldFeedback(
                message = serverNotice,
                isError = true,
                isServerError = true,
            )
        blurred && username.isEmpty() ->
            ProfileFieldFeedback(
                message = stringResource(R.string.profile_username_empty_error),
                isError = true,
            )
        username.length in 1 until PROFILE_USERNAME_MIN_LENGTH && blurred ->
            ProfileFieldFeedback(
                message =
                    stringResource(
                        R.string.profile_username_too_short_error,
                        PROFILE_USERNAME_MIN_LENGTH,
                        username.length,
                        PROFILE_USERNAME_MAX_LENGTH,
                    ),
                isError = true,
            )
        username.length in 1 until PROFILE_USERNAME_MIN_LENGTH ->
            ProfileFieldFeedback(
                message =
                    stringResource(
                        R.string.profile_username_short_hint,
                        PROFILE_USERNAME_MIN_LENGTH,
                        username.length,
                        PROFILE_USERNAME_MAX_LENGTH,
                    )
            )
        PROFILE_USERNAME_REGEX.matches(username) &&
            availability != null &&
            !availability.available ->
            ProfileFieldFeedback(
                message =
                    when (availability.reason) {
                        UsernameAvailabilityReason.TAKEN ->
                            stringResource(R.string.profile_username_taken_error)
                        UsernameAvailabilityReason.RESERVED ->
                            stringResource(R.string.profile_username_reserved_error)
                        UsernameAvailabilityReason.INVALID,
                        UsernameAvailabilityReason.OK ->
                            stringResource(R.string.profile_username_chars_error)
                    },
                isError = true,
                isServerError = true,
            )
        PROFILE_USERNAME_REGEX.matches(username) ->
            ProfileFieldFeedback(
                message =
                    if (availability?.available == true)
                        stringResource(R.string.profile_username_available)
                    else null,
                isValid = true,
            )
        else -> ProfileFieldFeedback()
    }
}

@Composable
internal fun ProfileSetupScreen(model: VipiModel) {
    val chat = model.chat
    if (chat == null) {
        ProfileSetupUnavailableState(model)
        return
    }
    val initialHandle = rememberSaveable { HandleGenerator.generate() }
    var username by rememberSaveable { mutableStateOf(initialHandle) }
    var name by rememberSaveable { mutableStateOf(initialSuggestedName(model, initialHandle)) }
    var availability by remember { mutableStateOf<UsernameAvailabilityResult?>(null) }
    var nameFocusedOnce by remember { mutableStateOf(false) }
    var nameBlurred by rememberSaveable { mutableStateOf(false) }
    var usernameFocusedOnce by remember { mutableStateOf(false) }
    var usernameBlurred by rememberSaveable { mutableStateOf(false) }
    var submittedUsername by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val isIdentityCompletion = chat.needsIdentitySetup
    ProfileUsernameAvailabilityEffect(chat = chat, username = username) { availability = it }
    val serverCode = chat.lastProfileErrorCode
    val serverNotice = chat.notice
    val serverAppliesToCurrentUsername =
        submittedUsername == null || username.trim().lowercase() == submittedUsername
    val nameError =
        rememberProfileNameError(
            name = name,
            blurred = nameBlurred,
            serverCode = serverCode,
            serverNotice = serverNotice,
        )
    val usernameFeedback =
        rememberProfileUsernameFeedback(
            username = username,
            blurred = usernameBlurred,
            serverErrorForSubmitted =
                if (serverAppliesToCurrentUsername) serverCode to serverNotice else null to null,
            availability = availability,
        )
    val serverErrorBanner =
        if (
            serverNotice != null &&
                (serverAppliesToCurrentUsername ||
                    serverCode !in
                        setOf("username_unavailable", "username_taken", "invalid_username"))
        ) {
            serverNotice
        } else {
            null
        }
    val formValid =
        name.isNotBlank() &&
            name.length <= PROFILE_NAME_MAX_LENGTH &&
            PROFILE_USERNAME_REGEX.matches(username) &&
            availability?.available != false

    var lastNameError by remember { mutableStateOf(nameError) }
    if (nameError != null) lastNameError = nameError
    LaunchedEffect(nameError) { if (nameError != null) VipiHaptics.actionReject(view) }

    var lastUsernameFeedback by remember { mutableStateOf(usernameFeedback) }
    if (usernameFeedback.message != null) lastUsernameFeedback = usernameFeedback
    LaunchedEffect(usernameFeedback.isError, usernameFeedback.message) {
        if (usernameFeedback.isError && usernameFeedback.message != null) {
            VipiHaptics.actionReject(view)
        }
    }

    var lastServerErrorBanner by remember { mutableStateOf(serverErrorBanner) }
    if (serverErrorBanner != null) lastServerErrorBanner = serverErrorBanner
    LaunchedEffect(serverErrorBanner) {
        if (serverErrorBanner != null) VipiHaptics.actionReject(view)
    }

    Text(
        stringResource(R.string.profile_setup_heading),
        fontSize = 34.sp,
        lineHeight = 40.sp,
        fontWeight = FontWeight.Bold,
    )
    Text(
        stringResource(R.string.profile_setup_subtitle),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        name,
        {
            name = it
            if (serverCode in setOf("invalid_display_name", "display_name_too_long")) {
                chat.clearProfileNotice()
            }
        },
        colors = vipiTextFieldColors(),
        label = { Text(stringResource(R.string.profile_name_label)) },
        isError = nameError != null,
        supportingText = {
            ProfileNameSupportingText(name, nameError, lastNameError, motionEnabled)
        },
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(
                capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words
            ),
        modifier =
            Modifier.fillMaxWidth()
                .onFocusChanged { focus ->
                    if (focus.isFocused) nameFocusedOnce = true
                    else if (nameFocusedOnce) nameBlurred = true
                }
                .testTag("profile-name"),
        shape = RoundedCornerShape(16.dp),
    )
    OutlinedTextField(
        username,
        {
            username = it
            if (serverCode in setOf("username_unavailable", "username_taken", "invalid_username")) {
                chat.clearProfileNotice()
            }
        },
        colors = vipiTextFieldColors(),
        label = { Text(stringResource(R.string.profile_username_label)) },
        prefix = { Text("@") },
        isError = usernameFeedback.isError,
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val statusState =
                    when {
                        usernameFeedback.isError -> "error"
                        usernameFeedback.isValid -> "valid"
                        else -> "none"
                    }
                AnimatedContent(
                    targetState = statusState,
                    transitionSpec = {
                        (scaleIn(
                            VipiMotion.bouncyMicroSpec(motionEnabled),
                            initialScale = 0.6f,
                        ) + fadeIn(VipiMotion.fadeSpec(motionEnabled))) togetherWith
                            (scaleOut(
                                VipiMotion.exitFastSpec(motionEnabled),
                                targetScale = 0.6f,
                            ) + fadeOut(VipiMotion.fadeSpec(motionEnabled)))
                    },
                    label = "profile-username-status-icon",
                ) { state ->
                    when (state) {
                        "error" ->
                            Icon(
                                Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                        "valid" ->
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                    }
                }
                IconButton(
                    onClick = {
                        VipiHaptics.selectionTick(view)
                        username = HandleGenerator.generate(excluding = username)
                        usernameBlurred = false
                        if (
                            serverCode in
                                setOf("username_unavailable", "username_taken", "invalid_username")
                        ) {
                            chat.clearProfileNotice()
                        }
                    },
                    modifier = Modifier.testTag("profile-username-shuffle"),
                ) {
                    Icon(
                        Icons.Outlined.Shuffle,
                        contentDescription = stringResource(R.string.profile_username_shuffle),
                    )
                }
            }
        },
        supportingText = {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = usernameFeedback.message != null,
                        enter = VipiMotion.bannerEnter(motionEnabled),
                        exit = VipiMotion.bannerExit(motionEnabled),
                    ) {
                        val shown =
                            if (usernameFeedback.message != null) usernameFeedback
                            else lastUsernameFeedback
                        shown.message?.let { message ->
                            Text(
                                message,
                                color =
                                    when {
                                        shown.isError -> MaterialTheme.colorScheme.error
                                        shown.isValid -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                modifier = Modifier.testTag("profile-username-error"),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(
                        R.string.profile_char_count,
                        username.length,
                        PROFILE_USERNAME_MAX_LENGTH,
                    ),
                    color =
                        if (username.length > PROFILE_USERNAME_MAX_LENGTH)
                            MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        singleLine = true,
        keyboardOptions =
            KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
        modifier =
            Modifier.fillMaxWidth()
                .onFocusChanged { focus ->
                    if (focus.isFocused) usernameFocusedOnce = true
                    else if (usernameFocusedOnce) usernameBlurred = true
                }
                .testTag("profile-username"),
        shape = RoundedCornerShape(16.dp),
    )
    val showUsernameRules =
        !PROFILE_USERNAME_REGEX.matches(username) && usernameFeedback.message == null
    AnimatedVisibility(
        visible = showUsernameRules,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        Text(
            stringResource(R.string.profile_username_guidance),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    AnimatedVisibility(
        visible = serverErrorBanner != null,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        val message = serverErrorBanner ?: lastServerErrorBanner
        if (message != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.testTag("profile-error"),
                    )
                }
            }
        }
    }
    ProfileSetupReauthSection(model = model, chat = chat)
    val submitEnabled = canSubmitProfileSetup(chat, formValid, model.signingOut)
    val submitInteraction = remember { MutableInteractionSource() }
    Button(
        onClick = {
            nameBlurred = true
            usernameBlurred = true
            submittedUsername = username.trim().lowercase()
            scope.launch {
                submitProfileIdentity(chat, model, isIdentityCompletion, username, name)
            }
        },
        enabled = submitEnabled,
        colors = vipiPrimaryBusyButtonColors(spinnerActive = chat.busy),
        interactionSource = submitInteraction,
        shape = RoundedCornerShape(18.dp),
        modifier =
            Modifier.fillMaxWidth()
                .vipiPressScale(
                    submitInteraction,
                    enabled = submitEnabled,
                    motionEnabled = motionEnabled,
                )
                .testTag("profile-submit"),
        contentPadding = PaddingValues(20.dp),
    ) {
        if (chat.busy)
            CircularProgressIndicator(
                Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
        else Text(stringResource(R.string.continue_action), fontWeight = FontWeight.SemiBold)
    }
    ProfileSetupAccountFooter(model, chat)
}

@Composable
private fun ProfileSetupUnavailableState(model: VipiModel) {
    val scope = rememberCoroutineScope()
    if (model.authentication.userID == null) {
        LaunchedEffect(Unit) { model.navigate(Screen.HOME) }
        return
    }
    val chatError = model.chatError
    if (chatError != null) {
        Text(chatError, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { scope.launch { model.activateChats() } }) {
            Text(stringResource(R.string.inbox_try_again))
        }
    } else {
        Text(
            stringResource(R.string.inbox_connecting),
            style = MaterialTheme.typography.titleMedium,
        )
        CircularProgressIndicator(Modifier.size(24.dp))
    }
    TextButton(
        onClick = { model.signOutFromOnboarding() },
        enabled = !model.authentication.busy && !model.signingOut,
        modifier = Modifier.testTag("profile-sign-out"),
    ) {
        Text(stringResource(R.string.auth_sign_out_action))
    }
}

private fun initialSuggestedName(model: VipiModel, suggestedHandle: String): String =
    IdentityOnboardingPolicy.resolveIdentitySetupDisplayName(
        providerSuggestedName = model.authentication.suggestedDisplayName,
        suggestedHandle = suggestedHandle,
    )

private suspend fun submitProfileIdentity(
    chat: ChatSession,
    model: VipiModel,
    isIdentityCompletion: Boolean,
    username: String,
    name: String,
) {
    if (isIdentityCompletion) {
        val ok = chat.completeIdentity(username, name)
        if (ok && !chat.needsIdentitySetup && chat.ready) model.finishIdentityOnboarding()
    } else {
        chat.createProfile(username, name)
        if (chat.ready && !chat.needsIdentitySetup) model.finishIdentityOnboarding()
    }
}

@Composable
internal fun ProfileUsernameAvailabilityEffect(
    chat: ChatSession,
    username: String,
    onResult: (UsernameAvailabilityResult?) -> Unit,
) {
    LaunchedEffect(username, chat) {
        val candidate = username.trim().lowercase()
        if (!PROFILE_USERNAME_REGEX.matches(candidate)) {
            onResult(null)
            return@LaunchedEffect
        }
        onResult(null)
        delay(300)
        val result = chat.checkUsernameAvailability(candidate)
        if (username.trim().lowercase() == candidate) {
            onResult(result)
        }
    }
}

@Composable
private fun ProfileNameSupportingText(
    name: String,
    nameError: String?,
    lastNameError: String?,
    motionEnabled: Boolean,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            androidx.compose.animation.AnimatedVisibility(
                visible = nameError != null,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                val message = nameError ?: lastNameError
                if (message != null) {
                    Text(
                        message,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("profile-name-error"),
                    )
                }
            }
        }
        if (name.isNotEmpty() || nameError != null) {
            Text(
                stringResource(
                    R.string.profile_char_count,
                    name.length,
                    PROFILE_NAME_MAX_LENGTH,
                ),
                color =
                    if (name.length > PROFILE_NAME_MAX_LENGTH) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ProfileSetupAccountFooter(model: VipiModel, chat: ChatSession) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(
            onClick = { model.signOutFromOnboarding() },
            enabled = !chat.busy && !model.authentication.busy && !model.signingOut,
            modifier = Modifier.testTag("profile-sign-out"),
        ) {
            Text(stringResource(R.string.auth_sign_out_action))
        }
        TextButton(
            onClick = { model.navigate(Screen.DELETE_ACCOUNT) },
            enabled = !chat.busy && !model.signingOut,
        ) {
            Text(
                stringResource(R.string.deletion_action),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private fun canSubmitProfileSetup(
    chat: ChatSession,
    formValid: Boolean,
    signingOut: Boolean = false,
): Boolean = !chat.busy && !chat.needsReauthentication && !signingOut && formValid

@Composable
private fun ProfileSetupReauthSection(
    model: VipiModel,
    chat: ChatSession,
) {
    if (!chat.needsReauthentication) return
    val context = LocalContext.current
    ReauthenticationCard(
        chat = chat,
        busy = model.authentication.busy,
        error = model.authentication.error,
        onSignOut = { model.signOutFromOnboarding() },
        signOutEnabled = !model.signingOut && !model.authentication.busy,
    ) { expected ->
        model.authentication.signIn(context, expectedUser = expected)
    }
}
