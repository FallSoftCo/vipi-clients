package co.fallsoft.vipi.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.LanguageChoiceMenu
import co.fallsoft.vipi.immersion.LanguageDownloadsScreen
import co.fallsoft.vipi.immersion.NativePronunciationStore
import co.fallsoft.vipi.immersion.rememberPracticeOptions
import co.fallsoft.vipi.immersion.translationLanguages
import co.fallsoft.vipi.ui.PrimaryButton
import co.fallsoft.vipi.ui.VipiBrandText
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.Locale

@Composable
private fun Heading(title: String, detail: String) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        VipiBrandText(title, fontSize = 34.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold)
        if (detail.isNotBlank())
            VipiBrandText(
                detail,
                fontSize = 18.sp,
                lineHeight = 27.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
    }
}

@Composable
internal fun LanguageSelection(model: VipiModel) {
    var targetMenu by remember { mutableStateOf(false) }
    var knownMenu by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val uiLocale = LocalConfiguration.current.locales[0]
    LaunchedEffect(
        model.targetLanguage,
        model.tourDownloads.selected,
        model.tourDownloads.cellular,
    ) {
        if (model.tourDownloads.selected != null && model.translationFactory == null) {
            NativePronunciationStore.autoDownloadIfNeeded(
                context,
                model.targetLanguage,
                allowCellular = model.tourDownloads.cellular,
            )
        }
    }
    fun displayLanguage(code: String): String =
        Locale.forLanguageTag(code).getDisplayLanguage(uiLocale).replaceFirstChar {
            it.titlecase(uiLocale)
        }
    Heading(
        stringResource(R.string.languages_title_concise),
        stringResource(R.string.mambo_download_selection),
    )
    TourDownloadNetwork(model)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.speak_concise),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
        Box {
            Row(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                    .clickable { knownMenu = true }
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(displayLanguage(model.knownLanguage))
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Outlined.ExpandMore,
                    stringResource(R.string.onboarding_choose_known_language),
                )
            }
            LanguageChoiceMenu(
                knownMenu,
                model.knownLanguage,
                translationLanguages,
                { knownMenu = false },
                {
                    model.selectKnown(it)
                    if (model.tourDownloads.selected != null) model.confirmTourLanguages()
                },
            ) {
                displayLanguage(it.code)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.learn_concise),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
        Box {
            Row(
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
                    .clickable { targetMenu = true }
                    .padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(displayLanguage(model.targetLanguage))
                Spacer(Modifier.weight(1f))
                Icon(
                    Icons.Outlined.ExpandMore,
                    stringResource(R.string.onboarding_choose_target_language),
                )
            }
            if (targetMenu)
                LanguageChoiceMenu(
                    true,
                    model.targetLanguage,
                    rememberPracticeOptions().targets(model.knownLanguage, model.targetLanguage),
                    { targetMenu = false },
                    {
                        model.selectTarget(it)
                        model.confirmTourLanguages()
                    },
                    confirmCurrent = true,
                )
        }
    }
    TourDownloadStatus(model)
}

@Composable
internal fun AccountView() {
    Heading(
        stringResource(R.string.account_title_concise),
        stringResource(R.string.account_detail_concise),
    )
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.account_private_title), fontWeight = FontWeight.SemiBold)
        }
        Text(
            stringResource(R.string.account_private_detail),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(R.string.account_trial_concise), fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun OnboardingAction(model: VipiModel, inScroll: Boolean = false) {
    var accepted by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val view = LocalView.current
    val motionEnabled = rememberVipiMotionEnabled()
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val authError = if (model.screen == Screen.ACCOUNT) model.authentication.error else null
    var lastAuthError by remember { mutableStateOf(authError) }
    if (authError != null) lastAuthError = authError
    LaunchedEffect(authError) { if (authError != null) VipiHaptics.actionReject(view) }
    Box(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 680.dp)
                .fillMaxWidth()
                .then(if (inScroll) Modifier else Modifier.navigationBarsPadding())
                .padding(horizontal = if (inScroll) 0.dp else 26.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (model.screen == Screen.ACCOUNT) {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = accepted,
                            role = Role.Checkbox,
                            onValueChange = { checked ->
                                VipiHaptics.selectionTick(view)
                                accepted = checked
                            },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = accepted,
                        onCheckedChange = null,
                    )
                    Text(
                        stringResource(R.string.onboarding_terms_consent),
                        fontSize = 16.sp,
                        lineHeight = 24.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                var legalLinkError by remember { mutableStateOf<String?>(null) }
                val openLegal: (String) -> Unit = { url ->
                    val opened = launchOnboardingLegalUrl(context, url)
                    legalLinkError =
                        if (opened) null else context.getString(R.string.settings_page_open_failed)
                }
                val legalLinks: @Composable () -> Unit = {
                    TextButton(onClick = { openLegal("https://mambovipi.app/terms.html") }) {
                        Text(stringResource(R.string.terms_service), fontSize = 15.sp)
                    }
                    TextButton(onClick = { openLegal("https://mambovipi.app/privacy.html") }) {
                        Text(stringResource(R.string.privacy_policy), fontSize = 15.sp)
                    }
                }
                if (largeText)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { legalLinks() }
                else Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { legalLinks() }
                legalLinkError?.let { errorText ->
                    Text(
                        errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                AnimatedVisibility(
                    visible = authError != null,
                    enter = VipiMotion.bannerEnter(motionEnabled),
                    exit = VipiMotion.bannerExit(motionEnabled),
                ) {
                    lastAuthError?.let { errorText ->
                        Text(
                            errorText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            PrimaryButton(
                when (model.screen) {
                    Screen.LANGUAGE,
                    Screen.TUTORIAL -> stringResource(R.string.continue_action)
                    else -> stringResource(R.string.continue_signin)
                },
                enabled = model.screen != Screen.ACCOUNT || accepted,
                busy = model.authentication.busy,
            ) {
                when (model.screen) {
                    Screen.LANGUAGE -> model.openTutorial()
                    Screen.TUTORIAL -> model.finishTutorial()
                    else -> model.authentication.signIn(context)
                }
            }
        }
    }
}

@Composable
internal fun DownloadView(model: VipiModel) {
    LanguageDownloadsScreen(
        knownLanguage = model.knownLanguage,
        targetLanguage = model.targetLanguage,
        immersionMode = model.immersionMode,
        downloads = model.languageDownloads,
        onSelectImmersionMode = model::selectImmersionMode,
        onSelectKnown = model::selectKnown,
        onOpenAudioCredits = model::openAudioCredits,
    )
}

internal fun dispatchActivitySafely(intent: Intent, starter: (Intent) -> Unit): Boolean =
    try {
        starter(intent)
        true
    } catch (_: Exception) {
        false
    }

internal fun launchOnboardingLegalUrl(
    context: Context,
    url: String,
    starter: (Intent) -> Unit = context::startActivity,
): Boolean {
    val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
    val intent =
        Intent(Intent.ACTION_VIEW, uri).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    return dispatchActivitySafely(intent, starter)
}
