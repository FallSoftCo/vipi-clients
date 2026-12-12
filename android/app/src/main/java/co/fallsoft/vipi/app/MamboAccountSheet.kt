package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.MagicAuthStartResult
import co.fallsoft.vipi.auth.SignInProvider
import co.fallsoft.vipi.auth.requestMagicAuthCode
import co.fallsoft.vipi.auth.verifyMagicAuthCode
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPressScale
import co.fallsoft.vipi.ui.vipiStepTransition
import co.fallsoft.vipi.ui.vipiTextFieldColors
import kotlinx.coroutines.launch

private enum class MagicAuthStep {
    CHOOSER,
    EMAIL,
    CODE,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MamboAccountSheet(
    model: VipiModel,
    signIn: Boolean,
    onDismiss: () -> Unit,
    onContinueWithoutAccount: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val sheetState =
        rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        )
    var accepted by rememberSaveable { mutableStateOf(false) }
    var step by rememberSaveable { mutableStateOf(MagicAuthStep.CHOOSER) }
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(model.authentication.userID) {
        if (model.authentication.userID != null) onDismiss()
    }
    val authError = model.authentication.error
    var lastAuthError by remember { mutableStateOf(authError) }
    if (authError != null) lastAuthError = authError
    LaunchedEffect(authError) {
        if (authError != null) VipiHaptics.actionReject(view)
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                stringResource(
                    if (signIn) R.string.inbox_sign_in else R.string.mambo_account_title
                ),
                fontSize = 27.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                stringResource(R.string.mambo_account_detail),
                fontSize = 17.sp,
                lineHeight = 25.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Outlined.Lock,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    stringResource(R.string.auth_privacy_short),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(
                Modifier.fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = accepted,
                        role = Role.Checkbox,
                        onValueChange = {
                            VipiHaptics.selectionTick(view)
                            accepted = it
                        },
                    )
                    .testTag("mambo-terms"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = accepted, onCheckedChange = null)
                Text(
                    stringResource(R.string.mambo_terms_agree),
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(
                    onClick = { openExternalUrl(context, "https://mambovipi.app/terms.html") }
                ) {
                    Text(stringResource(R.string.terms_service))
                }
                TextButton(
                    onClick = { openExternalUrl(context, "https://mambovipi.app/privacy.html") }
                ) {
                    Text(stringResource(R.string.privacy_policy))
                }
            }
            AnimatedVisibility(
                visible = authError != null,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                lastAuthError?.let { errorText ->
                    Text(
                        errorText,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("mambo-auth-error"),
                    )
                }
            }

            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    vipiStepTransition(
                        fromStep = initialState.ordinal,
                        toStep = targetState.ordinal,
                        rtl = rtl,
                        motionEnabled = motionEnabled,
                        gentle = true,
                    )
                },
                label = "mambo-account-step",
            ) { activeStep ->
                Column(
                    Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    when (activeStep) {
                        MagicAuthStep.CHOOSER -> {
                            val googleEnabled = accepted && !model.authentication.busy
                            val googleInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = {
                                    model.authentication.signIn(
                                        context,
                                        provider = SignInProvider.GOOGLE,
                                    )
                                },
                                enabled = googleEnabled,
                                interactionSource = googleInteraction,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 54.dp)
                                        .vipiPressScale(
                                            googleInteraction,
                                            enabled = googleEnabled,
                                            motionEnabled = motionEnabled,
                                        )
                                        .testTag("mambo-sign-in-google"),
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                if (model.authentication.busy)
                                    CircularProgressIndicator(
                                        Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                else
                                    Text(
                                        stringResource(R.string.auth_continue_google),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                            }
                            val appleInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    model.authentication.signIn(
                                        context,
                                        provider = SignInProvider.APPLE,
                                    )
                                },
                                enabled = googleEnabled,
                                interactionSource = appleInteraction,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 54.dp)
                                        .vipiPressScale(
                                            appleInteraction,
                                            enabled = googleEnabled,
                                            motionEnabled = motionEnabled,
                                        )
                                        .testTag("mambo-sign-in-apple"),
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                Text(
                                    stringResource(R.string.auth_continue_apple),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            val emailInteraction = remember { MutableInteractionSource() }
                            OutlinedButton(
                                onClick = {
                                    model.authentication.error = null
                                    step = MagicAuthStep.EMAIL
                                },
                                enabled = googleEnabled,
                                interactionSource = emailInteraction,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 54.dp)
                                        .vipiPressScale(
                                            emailInteraction,
                                            enabled = googleEnabled,
                                            motionEnabled = motionEnabled,
                                        )
                                        .testTag("mambo-create-account"),
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Email,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.auth_continue_email),
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        MagicAuthStep.EMAIL -> {
                            OutlinedTextField(
                                value = email,
                                onValueChange = {
                                    email = it
                                    model.authentication.error = null
                                },
                                enabled = !model.authentication.busy,
                                colors = vipiTextFieldColors(),
                                label = { Text(stringResource(R.string.auth_email_label)) },
                                singleLine = true,
                                keyboardOptions =
                                    KeyboardOptions(
                                        keyboardType = KeyboardType.Email,
                                        capitalization = KeyboardCapitalization.None,
                                        autoCorrectEnabled = false,
                                    ),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().testTag("mambo-magic-email"),
                            )
                            val sendEnabled =
                                accepted && email.isNotBlank() && !model.authentication.busy
                            val sendInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = {
                                    scope.launch {
                                        when (model.authentication.requestMagicAuthCode(email)) {
                                            MagicAuthStartResult.CODE_SENT -> {
                                                code = ""
                                                step = MagicAuthStep.CODE
                                            }
                                            MagicAuthStartResult.FALLBACK_TO_BROWSER ->
                                                model.authentication.signIn(
                                                    context,
                                                    provider = SignInProvider.EMAIL,
                                                )
                                            MagicAuthStartResult.FAILED -> Unit
                                        }
                                    }
                                },
                                enabled = sendEnabled,
                                interactionSource = sendInteraction,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 54.dp)
                                        .vipiPressScale(
                                            sendInteraction,
                                            enabled = sendEnabled,
                                            motionEnabled = motionEnabled,
                                        )
                                        .testTag("mambo-magic-send"),
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                if (model.authentication.busy)
                                    CircularProgressIndicator(
                                        Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                else
                                    Text(
                                        stringResource(R.string.auth_send_code),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                            }
                            TextButton(
                                onClick = {
                                    model.authentication.error = null
                                    step = MagicAuthStep.CHOOSER
                                },
                                enabled = !model.authentication.busy,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.nav_back))
                            }
                        }
                        MagicAuthStep.CODE -> {
                            Text(
                                stringResource(R.string.auth_code_sent, email.trim()),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = code,
                                onValueChange = { input ->
                                    code = input.filter(Char::isDigit).take(6)
                                    model.authentication.error = null
                                },
                                enabled = !model.authentication.busy,
                                colors = vipiTextFieldColors(),
                                label = { Text(stringResource(R.string.auth_code_label)) },
                                singleLine = true,
                                keyboardOptions =
                                    KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth().testTag("mambo-magic-code"),
                            )
                            val verifyEnabled =
                                accepted && code.length == 6 && !model.authentication.busy
                            val verifyInteraction = remember { MutableInteractionSource() }
                            Button(
                                onClick = {
                                    scope.launch {
                                        if (model.authentication.verifyMagicAuthCode(email, code)) {
                                            onDismiss()
                                        }
                                    }
                                },
                                enabled = verifyEnabled,
                                interactionSource = verifyInteraction,
                                modifier =
                                    Modifier.fillMaxWidth()
                                        .heightIn(min = 54.dp)
                                        .vipiPressScale(
                                            verifyInteraction,
                                            enabled = verifyEnabled,
                                            motionEnabled = motionEnabled,
                                        )
                                        .testTag("mambo-magic-verify"),
                                shape = RoundedCornerShape(18.dp),
                            ) {
                                if (model.authentication.busy)
                                    CircularProgressIndicator(
                                        Modifier.size(20.dp),
                                        strokeWidth = 2.dp,
                                    )
                                else
                                    Text(
                                        stringResource(R.string.auth_verify_code),
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                            }
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                TextButton(
                                    onClick = {
                                        model.authentication.error = null
                                        step = MagicAuthStep.EMAIL
                                    },
                                    enabled = !model.authentication.busy,
                                ) {
                                    Text(stringResource(R.string.auth_change_email))
                                }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            model.authentication.requestMagicAuthCode(email)
                                        }
                                    },
                                    enabled = !model.authentication.busy,
                                ) {
                                    Text(stringResource(R.string.auth_resend_code))
                                }
                            }
                        }
                    }
                }
            }

            TextButton(
                onClick = onContinueWithoutAccount,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("mambo-not-now"),
            ) {
                Text(
                    stringResource(R.string.mambo_not_now),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
