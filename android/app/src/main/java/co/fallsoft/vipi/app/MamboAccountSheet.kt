package co.fallsoft.vipi.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import co.fallsoft.vipi.ui.VipiBrandText
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPressScale
import co.fallsoft.vipi.ui.vipiPrimaryBusyButtonColors
import co.fallsoft.vipi.ui.vipiStepTransition
import co.fallsoft.vipi.ui.vipiTextFieldColors
import kotlinx.coroutines.launch

internal enum class MagicAuthStep {
    CHOOSER,
    EMAIL,
    CODE,
}

private fun shouldCloseAccountSheet(
    userID: String?,
    isGuest: Boolean,
    saveGuestAccount: Boolean,
): Boolean = userID != null && (!saveGuestAccount || !isGuest)

private fun accountSheetCopyRes(saveGuestAccount: Boolean, signIn: Boolean): Pair<Int, Int> =
    when {
        saveGuestAccount -> R.string.guest_save_account to R.string.guest_save_account_detail
        signIn -> R.string.inbox_sign_in to R.string.mambo_account_detail
        else -> R.string.mambo_account_title to R.string.mambo_account_detail
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MamboAccountSheet(
    model: VipiModel,
    signIn: Boolean,
    saveGuestAccount: Boolean = false,
    initialStep: MagicAuthStep = MagicAuthStep.CHOOSER,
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
    var termsPromptVisible by rememberSaveable { mutableStateOf(false) }
    var activeProvider by remember { mutableStateOf<SignInProvider?>(null) }
    var step by rememberSaveable(saveGuestAccount, initialStep) { mutableStateOf(initialStep) }
    var email by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var resendCooldownSec by remember { mutableIntStateOf(0) }
    var codeResentNotice by remember { mutableStateOf(false) }

    LaunchedEffect(model.authentication.busy) {
        if (!model.authentication.busy) activeProvider = null
    }
    LaunchedEffect(step, resendCooldownSec) {
        if (step == MagicAuthStep.CODE && resendCooldownSec > 0) {
            kotlinx.coroutines.delay(1_000L)
            resendCooldownSec--
        }
    }

    LaunchedEffect(model.authentication.userID, model.authentication.isGuest) {
        if (
            shouldCloseAccountSheet(
                model.authentication.userID,
                model.authentication.isGuest,
                saveGuestAccount,
            )
        ) {
            onDismiss()
        }
    }
    val authError = model.authentication.error
    val claimCollision = model.pendingClaimCollision
    var lastAuthError by remember { mutableStateOf(authError) }
    if (authError != null) lastAuthError = authError
    LaunchedEffect(authError, claimCollision) {
        if (authError != null || claimCollision != null) VipiHaptics.actionReject(view)
    }
    LaunchedEffect(claimCollision) {
        if (claimCollision != null) {
            step = MagicAuthStep.EMAIL
        }
    }

    fun ensureTermsAccepted(): Boolean {
        if (accepted) return true
        termsPromptVisible = true
        VipiHaptics.actionReject(view)
        return false
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val (titleRes, detailRes) = accountSheetCopyRes(saveGuestAccount, signIn)
            Text(
                stringResource(titleRes),
                fontSize = 27.sp,
                lineHeight = 33.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            VipiBrandText(
                stringResource(detailRes),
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
            MamboAccountTermsSection(
                context = context,
                view = view,
                accepted = accepted,
                termsPromptVisible = termsPromptVisible,
                motionEnabled = motionEnabled,
                onAcceptedChange = {
                    accepted = it
                    if (it) termsPromptVisible = false
                },
            )
            AnimatedVisibility(
                visible = authError != null && claimCollision == null,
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
                MamboAccountStepContent(
                    state =
                        MamboAccountStepState(
                            activeStep = activeStep,
                            model = model,
                            context = context,
                            scope = scope,
                            email = email,
                            code = code,
                            activeProvider = activeProvider,
                            resendCooldownSec = resendCooldownSec,
                            codeResentNotice = codeResentNotice,
                            claimCollision = claimCollision,
                            motionEnabled = motionEnabled,
                        ),
                    callbacks =
                        MamboAccountStepCallbacks(
                            ensureTermsAccepted = ::ensureTermsAccepted,
                            onStepChange = { step = it },
                            onActiveProviderChange = { activeProvider = it },
                            onEmailChange = { email = it },
                            onCodeChange = { code = it },
                            onResendCooldownChange = { resendCooldownSec = it },
                            onCodeResentNoticeChange = { codeResentNotice = it },
                            onDismiss = onDismiss,
                        ),
                )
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

private data class MamboAccountStepCallbacks(
    val ensureTermsAccepted: () -> Boolean,
    val onStepChange: (MagicAuthStep) -> Unit,
    val onActiveProviderChange: (SignInProvider?) -> Unit,
    val onEmailChange: (String) -> Unit,
    val onCodeChange: (String) -> Unit,
    val onResendCooldownChange: (Int) -> Unit,
    val onCodeResentNoticeChange: (Boolean) -> Unit,
    val onDismiss: () -> Unit,
)

private data class MamboAccountStepState(
    val activeStep: MagicAuthStep,
    val model: VipiModel,
    val context: Context,
    val scope: kotlinx.coroutines.CoroutineScope,
    val email: String,
    val code: String,
    val activeProvider: SignInProvider?,
    val resendCooldownSec: Int,
    val codeResentNotice: Boolean,
    val claimCollision: co.fallsoft.vipi.auth.GuestClaimCollision?,
    val motionEnabled: Boolean,
)

@Composable
private fun MamboAccountStepContent(
    state: MamboAccountStepState,
    callbacks: MamboAccountStepCallbacks,
) {
    val activeStep = state.activeStep
    val model = state.model
    val context = state.context
    val scope = state.scope
    val email = state.email
    val code = state.code
    val activeProvider = state.activeProvider
    val resendCooldownSec = state.resendCooldownSec
    val codeResentNotice = state.codeResentNotice
    val claimCollision = state.claimCollision
    val motionEnabled = state.motionEnabled
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (activeStep) {
            MagicAuthStep.CHOOSER ->
                AccountChooserStep(
                    busy = model.authentication.busy,
                    activeProvider = activeProvider,
                    motionEnabled = motionEnabled,
                    onSelectProvider = { provider ->
                        if (!callbacks.ensureTermsAccepted()) return@AccountChooserStep
                        if (provider == SignInProvider.EMAIL) {
                            model.authentication.error = null
                            callbacks.onStepChange(MagicAuthStep.EMAIL)
                        } else {
                            callbacks.onActiveProviderChange(provider)
                            model.authentication.signIn(context, provider = provider)
                        }
                    },
                )
            MagicAuthStep.EMAIL ->
                AccountEmailStep(
                    email = email,
                    onEmailChange = {
                        callbacks.onEmailChange(it)
                        model.authentication.error = null
                        if (model.pendingClaimCollision != null) {
                            model.pendingClaimCollision = null
                            model.authentication.clearPendingClaimAuthState()
                        }
                    },
                    busy = model.authentication.busy,
                    collisionVisible = claimCollision != null,
                    motionEnabled = motionEnabled,
                    onUseExistingAccount = {
                        scope.launch { resolveGuestCollisionUseExisting(model) }
                    },
                    onUseAnotherEmail = {
                        callbacks.onEmailChange("")
                        callbacks.onCodeChange("")
                        callbacks.onCodeResentNoticeChange(false)
                        callbacks.onStepChange(MagicAuthStep.EMAIL)
                        resolveGuestCollisionUseAnotherEmail(model)
                    },
                    onSend = {
                        if (!callbacks.ensureTermsAccepted()) return@AccountEmailStep
                        scope.launch {
                            if (sendMagicCodeOrFallback(context, model, email)) {
                                callbacks.onCodeChange("")
                                callbacks.onCodeResentNoticeChange(false)
                                callbacks.onResendCooldownChange(RESEND_COOLDOWN_SECONDS)
                                callbacks.onStepChange(MagicAuthStep.CODE)
                            }
                        }
                    },
                    onBack = {
                        model.authentication.error = null
                        if (model.pendingClaimCollision != null) {
                            model.pendingClaimCollision = null
                            model.authentication.clearPendingClaimAuthState()
                        }
                        callbacks.onStepChange(MagicAuthStep.CHOOSER)
                    },
                )
            MagicAuthStep.CODE ->
                AccountCodeStep(
                    email = email,
                    code = code,
                    onCodeChange = {
                        callbacks.onCodeChange(it)
                        model.authentication.error = null
                    },
                    busy = model.authentication.busy,
                    resendCooldownSec = resendCooldownSec,
                    codeResentNotice = codeResentNotice,
                    motionEnabled = motionEnabled,
                    onVerify = {
                        if (!callbacks.ensureTermsAccepted()) return@AccountCodeStep
                        scope.launch {
                            if (model.authentication.verifyMagicAuthCode(email, code)) {
                                callbacks.onDismiss()
                            }
                        }
                    },
                    onChangeEmail = {
                        model.authentication.error = null
                        callbacks.onCodeResentNoticeChange(false)
                        callbacks.onStepChange(MagicAuthStep.EMAIL)
                    },
                    onResend = {
                        scope.launch {
                            if (
                                model.authentication.requestMagicAuthCode(email) ==
                                    MagicAuthStartResult.CODE_SENT
                            ) {
                                callbacks.onResendCooldownChange(RESEND_COOLDOWN_SECONDS)
                                callbacks.onCodeResentNoticeChange(true)
                            }
                        }
                    },
                )
        }
    }
}

private const val RESEND_COOLDOWN_SECONDS = 30

private suspend fun sendMagicCodeOrFallback(
    context: Context,
    model: VipiModel,
    email: String,
): Boolean =
    when (model.authentication.requestMagicAuthCode(email)) {
        MagicAuthStartResult.CODE_SENT -> true
        MagicAuthStartResult.FALLBACK_TO_BROWSER -> {
            model.authentication.signIn(
                context,
                provider = SignInProvider.EMAIL,
                loginHint = email,
            )
            false
        }
        MagicAuthStartResult.FAILED -> false
    }

@Composable
private fun MamboAccountTermsSection(
    context: Context,
    view: android.view.View,
    accepted: Boolean,
    termsPromptVisible: Boolean,
    motionEnabled: Boolean,
    onAcceptedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = accepted,
                role = Role.Checkbox,
                onValueChange = { checked ->
                    VipiHaptics.selectionTick(view)
                    onAcceptedChange(checked)
                },
            )
            .testTag("mambo-terms"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = accepted,
            onCheckedChange = null,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            stringResource(R.string.mambo_terms_agree),
            fontSize = 15.sp,
            lineHeight = 22.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    AnimatedVisibility(
        visible = termsPromptVisible && !accepted,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        Text(
            stringResource(R.string.auth_terms_required_prompt),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("mambo-terms-required"),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = { openExternalUrl(context, "https://mambovipi.app/terms.html") }) {
            Text(stringResource(R.string.terms_service))
        }
        TextButton(onClick = { openExternalUrl(context, "https://mambovipi.app/privacy.html") }) {
            Text(stringResource(R.string.privacy_policy))
        }
    }
}

@Composable
private fun AccountChooserStep(
    busy: Boolean,
    activeProvider: SignInProvider?,
    motionEnabled: Boolean,
    onSelectProvider: (SignInProvider) -> Unit,
) {
    val enabled = !busy
    val googleBusy = busy && activeProvider == SignInProvider.GOOGLE
    val googleInteraction = remember { MutableInteractionSource() }
    Button(
        onClick = { onSelectProvider(SignInProvider.GOOGLE) },
        enabled = enabled,
        colors = vipiPrimaryBusyButtonColors(spinnerActive = googleBusy),
        interactionSource = googleInteraction,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .vipiPressScale(
                    googleInteraction,
                    enabled = enabled,
                    motionEnabled = motionEnabled,
                )
                .testTag("mambo-sign-in-google"),
        shape = RoundedCornerShape(18.dp),
    ) {
        if (googleBusy) {
            CircularProgressIndicator(
                Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                stringResource(R.string.auth_continue_google),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    val appleInteraction = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = { onSelectProvider(SignInProvider.APPLE) },
        enabled = enabled,
        interactionSource = appleInteraction,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .vipiPressScale(
                    appleInteraction,
                    enabled = enabled,
                    motionEnabled = motionEnabled,
                )
                .testTag("mambo-sign-in-apple"),
        shape = RoundedCornerShape(18.dp),
    ) {
        if (busy && activeProvider == SignInProvider.APPLE) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        } else {
            Text(
                stringResource(R.string.auth_continue_apple),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
    val emailInteraction = remember { MutableInteractionSource() }
    OutlinedButton(
        onClick = { onSelectProvider(SignInProvider.EMAIL) },
        enabled = enabled,
        interactionSource = emailInteraction,
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 54.dp)
                .vipiPressScale(
                    emailInteraction,
                    enabled = enabled,
                    motionEnabled = motionEnabled,
                )
                .testTag("mambo-create-account"),
        shape = RoundedCornerShape(18.dp),
    ) {
        Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.auth_continue_email),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun AccountEmailStep(
    email: String,
    onEmailChange: (String) -> Unit,
    busy: Boolean,
    collisionVisible: Boolean,
    motionEnabled: Boolean,
    onUseExistingAccount: () -> Unit,
    onUseAnotherEmail: () -> Unit,
    onSend: () -> Unit,
    onBack: () -> Unit,
) {
    OutlinedTextField(
        value = email,
        onValueChange = onEmailChange,
        enabled = !busy,
        isError = collisionVisible,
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
    AnimatedVisibility(
        visible = collisionVisible,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth().testTag("guest-collision-inline"),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.guest_collision_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                VipiBrandText(
                    text = stringResource(R.string.guest_collision_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    useBrandTint = false,
                )
                Button(
                    onClick = onUseExistingAccount,
                    enabled = !busy,
                    shape = RoundedCornerShape(14.dp),
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("guest-collision-existing"),
                ) {
                    Text(
                        stringResource(R.string.guest_collision_use_existing),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                TextButton(
                    onClick = onUseAnotherEmail,
                    enabled = !busy,
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("guest-collision-another-email"),
                ) {
                    Text(stringResource(R.string.guest_collision_use_another))
                }
            }
        }
    }
    if (!collisionVisible) {
        val sendEnabled = email.isNotBlank() && !busy
        val sendInteraction = remember { MutableInteractionSource() }
        Button(
            onClick = onSend,
            enabled = sendEnabled,
            colors = vipiPrimaryBusyButtonColors(spinnerActive = busy),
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
            if (busy)
                CircularProgressIndicator(
                    Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.onPrimary,
                    strokeWidth = 2.dp,
                )
            else
                Text(
                    stringResource(R.string.auth_send_code),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                )
        }
    }
    TextButton(onClick = onBack, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.nav_back))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountCodeStep(
    email: String,
    code: String,
    onCodeChange: (String) -> Unit,
    busy: Boolean,
    resendCooldownSec: Int,
    codeResentNotice: Boolean,
    motionEnabled: Boolean,
    onVerify: () -> Unit,
    onChangeEmail: () -> Unit,
    onResend: () -> Unit,
) {
    Text(
        stringResource(R.string.auth_code_sent, email.trim()),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedTextField(
        value = code,
        onValueChange = { input -> onCodeChange(input.filter(Char::isDigit).take(6)) },
        enabled = !busy,
        colors = vipiTextFieldColors(),
        label = { Text(stringResource(R.string.auth_code_label)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("mambo-magic-code"),
    )
    if (codeResentNotice) {
        Text(
            stringResource(R.string.auth_code_resent_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("mambo-code-resent"),
        )
    }
    val verifyEnabled = code.length == 6 && !busy
    val verifyInteraction = remember { MutableInteractionSource() }
    Button(
        onClick = onVerify,
        enabled = verifyEnabled,
        colors = vipiPrimaryBusyButtonColors(spinnerActive = busy),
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
        if (busy)
            CircularProgressIndicator(
                Modifier.size(20.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp,
            )
        else
            Text(
                stringResource(R.string.auth_verify_code),
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TextButton(onClick = onChangeEmail, enabled = !busy) {
            Text(stringResource(R.string.auth_change_email))
        }
        TextButton(
            onClick = onResend,
            enabled = !busy && resendCooldownSec == 0,
            modifier = Modifier.testTag("mambo-resend-code"),
        ) {
            Text(
                if (resendCooldownSec > 0)
                    stringResource(R.string.auth_resend_code_cooldown, resendCooldownSec)
                else stringResource(R.string.auth_resend_code)
            )
        }
    }
}

private fun openExternalUrl(context: Context, url: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}
